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
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import com.tingchieh.runnote.wellbeing.WellbeingTrendsLimits
import java.time.LocalDate

const val ACCOUNT_A = "account-a"
const val ACCOUNT_B = "account-b"

fun conflict(code: String) = CompanionApiException.ServerError(409, code, "冲突：$code")

/** An in-memory journal for [signedIn] that mimics the server's `based_on` write guard. */
class FakeWellbeingRemote(var signedIn: String = ACCOUNT_A) : WellbeingRemote {
    val entries = mutableMapOf<LocalDate, WellbeingEntry>()
    val symptomsByDay = mutableMapOf<LocalDate, List<Symptom>>()
    var timezone: String = "Asia/Shanghai"
    val trendsReads = mutableListOf<Int>()
    val dayReads = mutableListOf<LocalDate>()
    val dayFailures = ArrayDeque<Exception>()
    var onGetTrends: (suspend (Int) -> WellbeingTrends?)? = null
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
