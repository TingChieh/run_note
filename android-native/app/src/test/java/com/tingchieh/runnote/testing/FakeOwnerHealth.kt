package com.tingchieh.runnote.testing

import com.tingchieh.runnote.cache.HealthSyncSettingsCache
import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.cache.WellbeingDraftStore
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.HealthSyncRemote
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.WellbeingRemote
import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.healthsync.HealthSyncUploadResult
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseChangeKind
import com.tingchieh.runnote.wellbeing.PrecedingDose
import com.tingchieh.runnote.wellbeing.ReportCoverage
import com.tingchieh.runnote.wellbeing.ReportDoseChange
import com.tingchieh.runnote.wellbeing.ReportMedicationStat
import com.tingchieh.runnote.wellbeing.ReportNote
import com.tingchieh.runnote.wellbeing.ReportRatingStat
import com.tingchieh.runnote.wellbeing.ReportSleepStat
import com.tingchieh.runnote.wellbeing.ReportSymptomEvent
import com.tingchieh.runnote.wellbeing.ReportWeekStat
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import com.tingchieh.runnote.wellbeing.WellbeingTrendsLimits
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val ACCOUNT_A = "account-a"
const val ACCOUNT_B = "account-b"

fun conflict(code: String) = CompanionApiException.ServerError(409, code, "冲突：$code")

/** An in-memory journal for [signedIn] that mimics the server's `based_on` write guard. */
class FakeWellbeingRemote(var signedIn: String = ACCOUNT_A) : WellbeingRemote {
    val entries = mutableMapOf<LocalDate, WellbeingEntry>()
    val dosesByDay = mutableMapOf<LocalDate, List<Dose>>()
    val symptomsByDay = mutableMapOf<LocalDate, List<Symptom>>()
    var timezone: String = "Asia/Shanghai"
    val trendsReads = mutableListOf<Int>()
    val reportReads = mutableListOf<Pair<LocalDate, LocalDate>>()
    val csvReads = mutableListOf<Triple<LocalDate, LocalDate, WellbeingCsvKind>>()
    val dayReads = mutableListOf<LocalDate>()
    val dayFailures = ArrayDeque<Exception>()
    var onGetTrends: (suspend (Int) -> WellbeingTrends?)? = null
    var onGetReport: (suspend (LocalDate, LocalDate) -> WellbeingReport?)? = null
    var onDownloadCsv: (suspend (LocalDate, LocalDate, WellbeingCsvKind) -> WellbeingCsvExport?)? = null
    var onGetDay: (suspend (LocalDate) -> WellbeingDay?)? = null
    /** Thrown, in order, by the next calls of any kind. */
    val failures = ArrayDeque<Exception>()
    /** Applied after the next save is stored, simulating a response lost on the way back. */
    var loseNextResponse: Exception? = null
    val saves = mutableListOf<Pair<LocalDate, WellbeingBase?>>()
    var reads = 0
    /** "Today" in the account's timezone, as the server reports it. */
    var today: LocalDate = LocalDate.parse("2026-12-03")
    /** Runs while the next save is on the wire, before the server stores it. */
    var duringNextSave: (suspend () -> Unit)? = null
    private var version = 0

    private fun check(accountKey: String) {
        if (accountKey != signedIn) throw OwnerAccountMismatchException()
        failures.removeFirstOrNull()?.let { throw it }
    }

    override suspend fun getWellbeingDay(accountKey: String, day: LocalDate): WellbeingDay {
        check(accountKey)
        reads++
        dayFailures.removeFirstOrNull()?.let { throw it }
        dayReads += day
        onGetDay?.invoke(day)?.let { return it }
        return WellbeingDay(
            date = day,
            today = today,
            timezone = timezone,
            entry = entries[day],
            doses = dosesByDay[day].orEmpty(),
            symptoms = symptomsByDay[day].orEmpty(),
        )
    }

    override suspend fun saveWellbeingEntry(
        accountKey: String,
        day: LocalDate,
        payload: WellbeingPayload,
        base: WellbeingBase?,
    ): WellbeingEntry {
        check(accountKey)
        saves += day to base
        duringNextSave?.let {
            duringNextSave = null
            it()
        }
        val current = entries[day]
        val allowed = when (base) {
            null -> true
            WellbeingBase.EmptyDay -> current == null
            is WellbeingBase.Version -> current?.updatedAt == base.updatedAt
        }
        if (!allowed) throw conflict("ENTRY_CHANGED")
        val saved = store(day, payload)
        loseNextResponse?.let {
            loseNextResponse = null
            throw it
        }
        return saved
    }

    fun store(day: LocalDate, payload: WellbeingPayload): WellbeingEntry {
        version++
        val entry = WellbeingEntry(
            date = day,
            ratings = payload.ratings,
            sleepHours = payload.sleepHours,
            sleepWakeups = payload.sleepWakeups,
            note = payload.note,
            updatedAt = "2026-12-03T10:00:%02d.000001Z".format(version),
        )
        entries[day] = entry
        return entry
    }

    override suspend fun deleteWellbeingEntry(accountKey: String, day: LocalDate) {
        check(accountKey)
        entries.remove(day) ?: throw CompanionApiException.NotFound(message = "记录不存在")
    }

    override suspend fun getWellbeingTrends(accountKey: String, days: Int): WellbeingTrends {
        require(days in WellbeingTrendsLimits.VALID_DAYS) { "趋势范围只支持 7、14 或 30 天" }
        check(accountKey)
        trendsReads += days
        onGetTrends?.invoke(days)?.let { return it }
        val start = today.minusDays((days - 1).toLong())
        val series = (0 until days).map { offset ->
            val date = start.plusDays(offset.toLong())
            val entry = entries[date]
            val daySymptoms = symptomsByDay[date].orEmpty()
            val maxSev = daySymptoms.mapNotNull { it.severity }.maxOrNull()
            TrendDay(
                date = date,
                ratings = entry?.ratings ?: emptyMap(),
                sleepHours = entry?.sleepHours,
                sleepWakeups = entry?.sleepWakeups,
                doseCount = 0,
                symptomCount = daySymptoms.size,
                symptomMaxSeverity = maxSev,
            )
        }
        val recorded = series.count { entries.containsKey(it.date) }
        val grouped = series.flatMap { symptomsByDay[it.date].orEmpty() }.groupBy { it.symptom }
        val stats = grouped.map { (name, items) ->
            val scores = items.mapNotNull { it.severity }
            SymptomStat(
                symptom = name,
                count = items.size,
                days = items.mapTo(mutableSetOf()) { it.entryDate }.size,
                avgSeverity = if (scores.isEmpty()) null else scores.average(),
                maxSeverity = scores.maxOrNull(),
                affectsDailyLifeCount = items.count { it.affectsDailyLife == true },
            )
        }
        return WellbeingTrends(
            days = days,
            start = start,
            end = today,
            timezone = timezone,
            recordedDays = recorded,
            series = series,
            symptoms = stats,
        )
    }

    override suspend fun getWellbeingReport(accountKey: String, start: LocalDate, end: LocalDate): WellbeingReport {
        require(!start.isAfter(end)) { "结束日期不能早于开始日期" }
        require(WellbeingReportMath.spanDays(start, end) in 1..366) { "日期范围最多 366 天" }
        check(accountKey)
        reportReads += start to end
        onGetReport?.invoke(start, end)?.let { return it }

        val span = WellbeingReportMath.spanDays(start, end).toInt()
        val series = (0 until span).map { offset ->
            val date = start.plusDays(offset.toLong())
            val entry = entries[date]
            val dayDoses = dosesByDay[date].orEmpty()
            val daySymptoms = symptomsByDay[date].orEmpty()
            TrendDay(
                date = date,
                ratings = entry?.ratings ?: emptyMap(),
                sleepHours = entry?.sleepHours,
                sleepWakeups = entry?.sleepWakeups,
                doseCount = dayDoses.size,
                symptomCount = daySymptoms.size,
                symptomMaxSeverity = daySymptoms.mapNotNull { it.severity }.maxOrNull(),
            )
        }
        val rangeEntries = series.mapNotNull { entries[it.date] }
        val missing = series.filter { entries[it.date] == null }.map { it.date }
        val unanswered = buildMap {
            WellbeingRating.entries.forEach { r -> put(r.wire, rangeEntries.count { it.ratings[r] == null }) }
            put("sleep_hours", rangeEntries.count { it.sleepHours == null })
            put("sleep_wakeups", rangeEntries.count { it.sleepWakeups == null })
        }
        val ratingStats = WellbeingRating.entries.map { r ->
            val values = rangeEntries.mapNotNull { it.ratings[r] }
            ReportRatingStat(
                key = r,
                answeredDays = values.size,
                mean = if (values.isEmpty()) null else BigDecimal.valueOf(values.average()).setScale(1, RoundingMode.HALF_UP).toDouble(),
                min = values.minOrNull(),
                max = values.maxOrNull(),
                first = values.firstOrNull(),
                last = values.lastOrNull(),
            )
        }
        val hours = rangeEntries.mapNotNull { it.sleepHours?.toDouble() }
        val qualities = rangeEntries.mapNotNull { it.ratings[WellbeingRating.SLEEP_QUALITY] }
        val wakeups = rangeEntries.mapNotNull { it.sleepWakeups }
        val sleepStat = ReportSleepStat(
            answeredDays = hours.size,
            meanHours = if (hours.isEmpty()) null else BigDecimal.valueOf(hours.average()).setScale(2, RoundingMode.HALF_UP).toDouble(),
            minHours = hours.minOrNull(),
            maxHours = hours.maxOrNull(),
            qualityAnsweredDays = qualities.size,
            meanQuality = if (qualities.isEmpty()) null else BigDecimal.valueOf(qualities.average()).setScale(1, RoundingMode.HALF_UP).toDouble(),
            wakeupsAnsweredDays = wakeups.size,
            meanWakeups = if (wakeups.isEmpty()) null else BigDecimal.valueOf(wakeups.average()).setScale(1, RoundingMode.HALF_UP).toDouble(),
        )
        val rangeDoses = series.flatMap { dosesByDay[it.date].orEmpty() }.sortedBy { it.takenAt.toInstant() }
        val medStats = rangeDoses.groupBy { it.medicationName }.map { (name, items) ->
            val timeline = mutableListOf<ReportDoseChange>()
            var prev: Triple<BigDecimal?, BigDecimal?, String?>? = null
            items.forEach { d ->
                val cur = Triple(d.pills, d.doseAmount, d.doseUnit)
                if (cur != prev) {
                    timeline += ReportDoseChange(
                        date = d.entryDate,
                        takenAt = d.takenAt,
                        pills = d.pills?.toDouble(),
                        doseAmount = d.doseAmount?.toDouble(),
                        doseUnit = d.doseUnit,
                        kind = if (prev == null) DoseChangeKind.FIRST_IN_RANGE else DoseChangeKind.CHANGED,
                    )
                    prev = cur
                }
            }
            ReportMedicationStat(
                name = name,
                doseCount = items.size,
                scheduledCount = items.count { it.regimen.wire == "scheduled" },
                asNeededCount = items.count { it.regimen.wire == "as_needed" },
                totalPills = items.sumOf { it.pills?.toDouble() ?: 0.0 },
                firstTakenAt = items.first().takenAt,
                lastTakenAt = items.last().takenAt,
                timeline = timeline,
            )
        }
        val rangeSymptoms = series.flatMap { symptomsByDay[it.date].orEmpty() }
        val symptomStats = rangeSymptoms.groupBy { it.symptom }.map { (name, items) ->
            val scores = items.mapNotNull { it.severity }
            SymptomStat(
                symptom = name,
                count = items.size,
                days = items.mapTo(mutableSetOf()) { it.entryDate }.size,
                avgSeverity = if (scores.isEmpty()) null else scores.average(),
                maxSeverity = scores.maxOrNull(),
                affectsDailyLifeCount = items.count { it.affectsDailyLife == true },
            )
        }
        val events = rangeSymptoms.map { ev ->
            val onset = ev.onsetAt
            val preceding = if (onset == null) {
                null
            } else {
                rangeDoses
                    .filter { !it.takenAt.isAfter(onset) && ChronoUnit.MINUTES.between(it.takenAt, onset) in 0..1440 }
                    .maxByOrNull { it.takenAt }
                    ?.let { PrecedingDose(it.medicationName, ChronoUnit.MINUTES.between(it.takenAt, onset).toInt()) }
            }
            ReportSymptomEvent(ev, preceding)
        }
        val weekly = rangeEntries.groupBy { it.date.minusDays((it.date.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()) }
            .entries.sortedBy { it.key }
            .map { (weekStart, rows) ->
                val moods = rows.mapNotNull { it.ratings[WellbeingRating.MOOD] }
                val anxs = rows.mapNotNull { it.ratings[WellbeingRating.ANXIETY] }
                ReportWeekStat(
                    weekStart = weekStart,
                    entries = rows.size,
                    moodMean = if (moods.isEmpty()) null else moods.average(),
                    anxietyMean = if (anxs.isEmpty()) null else anxs.average(),
                )
            }
        return WellbeingReport(
            start = start,
            end = end,
            timezone = timezone,
            generatedOn = today,
            coverage = ReportCoverage(
                daysInRange = span,
                daysWithEntry = rangeEntries.size,
                daysWithoutEntry = missing.size,
                missingDates = missing,
                unanswered = unanswered,
            ),
            series = series,
            ratings = ratingStats,
            weekly = weekly,
            sleep = sleepStat,
            medications = medStats,
            doses = rangeDoses,
            symptoms = symptomStats,
            symptomEvents = events,
            notes = rangeEntries.mapNotNull { e -> e.note?.let { ReportNote(e.date, it) } },
        )
    }

    override suspend fun downloadWellbeingReportCsv(
        accountKey: String,
        start: LocalDate,
        end: LocalDate,
        kind: WellbeingCsvKind,
    ): WellbeingCsvExport {
        require(!start.isAfter(end)) { "结束日期不能早于开始日期" }
        require(WellbeingReportMath.spanDays(start, end) in 1..366) { "日期范围最多 366 天" }
        check(accountKey)
        csvReads += Triple(start, end, kind)
        onDownloadCsv?.invoke(start, end, kind)?.let { return it }
        return WellbeingCsvExport(
            kind = kind,
            start = start,
            end = end,
            suggestedFilename = WellbeingReportMath.sanitizeCsvFilename(kind, start, end),
            bytes = "\uFEFF日期\r\n$start\r\n".toByteArray(Charsets.UTF_8),
        )
    }
}

class FakeHealthSyncRemote(var signedIn: String = ACCOUNT_A) : HealthSyncRemote {
    var settings = HealthSyncSettings(enabled = false, storedDays = 0, latestDate = null, lastSyncedAt = null)
    val days = mutableMapOf<LocalDate, CloudHealthDay>()
    val uploads = mutableListOf<HealthDailyAggregate>()
    val failures = ArrayDeque<Exception>()
    var deleteAllCalls = mutableListOf<Boolean>()

    private fun check(accountKey: String) {
        if (accountKey != signedIn) throw OwnerAccountMismatchException()
        failures.removeFirstOrNull()?.let { throw it }
    }

    private fun recount() {
        settings = settings.copy(storedDays = days.size, latestDate = days.keys.maxOrNull()?.toString())
    }

    override suspend fun getHealthSyncSettings(accountKey: String): HealthSyncSettings {
        check(accountKey)
        return settings
    }

    override suspend fun setHealthSyncEnabled(accountKey: String, enabled: Boolean): HealthSyncSettings {
        check(accountKey)
        settings = settings.copy(enabled = enabled)
        return settings
    }

    override suspend fun getCloudHealthDay(accountKey: String, day: LocalDate): CloudHealthDay? {
        check(accountKey)
        return days[day]
    }

    override suspend fun uploadHealthDay(accountKey: String, aggregate: HealthDailyAggregate): HealthSyncUploadResult {
        check(accountKey)
        if (!settings.enabled) throw conflict("HEALTH_SYNC_DISABLED")
        val existing = days[aggregate.date]
        if (existing != null && existing.timezone != aggregate.timezone) throw conflict("HEALTH_SYNC_TIMEZONE_CONFLICT")
        uploads += aggregate
        val day = CloudHealthDay(
            id = existing?.id ?: "00000000-0000-4000-8000-%012d".format(days.size + 1),
            date = aggregate.date,
            timezone = aggregate.timezone,
            updatedAt = "2026-12-03T12:00:00Z",
        )
        days[aggregate.date] = day
        recount()
        return HealthSyncUploadResult(if (existing == null) 1 else 0, if (existing == null) 0 else 1, listOf(day))
    }

    override suspend fun deleteCloudHealthDay(accountKey: String, day: LocalDate, expectedId: String) {
        check(accountKey)
        val existing = days[day] ?: throw CompanionApiException.NotFound(message = "健康汇总记录不存在")
        if (existing.id != expectedId) throw conflict("HEALTH_SYNC_DAY_STALE")
        days.remove(day)
        recount()
    }

    override suspend fun deleteAllCloudHealth(accountKey: String, disable: Boolean): Int {
        check(accountKey)
        deleteAllCalls += disable
        val count = days.size
        days.clear()
        if (disable) settings = settings.copy(enabled = false)
        recount()
        return count
    }
}

/** Per-account memory store with the same contract as PrivateHealthLocalStore. */
class MemoryPrivateHealthStore : WellbeingDraftStore, HealthSyncSettingsCache {
    val drafts = mutableMapOf<String, MutableMap<LocalDate, WellbeingDraft>>()
    val settings = mutableMapOf<String, HealthSyncSettings>()

    override suspend fun read(accountKey: String, date: LocalDate) = drafts[accountKey]?.get(date)

    override suspend fun write(accountKey: String, date: LocalDate, draft: WellbeingDraft) {
        drafts.getOrPut(accountKey) { mutableMapOf() }[date] = draft
    }

    override suspend fun remove(accountKey: String, date: LocalDate) {
        drafts[accountKey]?.remove(date)
    }

    override suspend fun update(accountKey: String, date: LocalDate, transform: (WellbeingDraft?) -> WellbeingDraft?) {
        val book = drafts.getOrPut(accountKey) { mutableMapOf() }
        when (val next = transform(book[date])) {
            null -> book.remove(date)
            else -> book[date] = next
        }
    }

    override suspend fun retryable(accountKey: String) =
        drafts[accountKey].orEmpty().filterValues { it.pendingSave && it.blockedReason == null }

    override suspend fun readSettings(accountKey: String) = settings[accountKey]

    override suspend fun writeSettings(accountKey: String, settings: HealthSyncSettings) {
        this.settings[accountKey] = settings
    }
}
