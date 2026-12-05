package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerJsonClient
import com.tingchieh.runnote.data.StrictJson.array
import com.tingchieh.runnote.data.StrictJson.date
import com.tingchieh.runnote.data.StrictJson.long
import com.tingchieh.runnote.data.StrictJson.obj
import com.tingchieh.runnote.data.StrictJson.optionalDecimal
import com.tingchieh.runnote.data.StrictJson.optionalInt
import com.tingchieh.runnote.data.StrictJson.optionalString
import com.tingchieh.runnote.data.StrictJson.string
import com.tingchieh.runnote.data.StrictJson.timestamp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/** The daily-entry, trends, report, and CSV export part of `/api/v1/me/wellbeing`. */
interface WellbeingApi {
    suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): WellbeingDay

    /** Full replacement of the day's answers, guarded by [base] (`based_on`). */
    suspend fun putEntry(
        serverUrl: String,
        accessToken: String,
        day: LocalDate,
        payload: WellbeingPayload,
        base: WellbeingBase?,
    ): WellbeingEntry

    suspend fun deleteEntry(serverUrl: String, accessToken: String, day: LocalDate)

    suspend fun getTrends(serverUrl: String, accessToken: String, days: Int): WellbeingTrends

    suspend fun getReport(serverUrl: String, accessToken: String, start: LocalDate, end: LocalDate): WellbeingReport

    suspend fun downloadReportCsv(
        serverUrl: String,
        accessToken: String,
        start: LocalDate,
        end: LocalDate,
        kind: WellbeingCsvKind,
    ): WellbeingCsvExport
}

class OkHttpWellbeingApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WellbeingApi {
    private val client = OwnerJsonClient(httpClient, ioDispatcher)
    private val csvHttpClient by lazy {
        httpClient.newBuilder()
            .callTimeout(WellbeingReportLimits.CSV_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
    private val errorJson = Json { ignoreUnknownKeys = true }

    override suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): WellbeingDay =
        parseDay(client.call(serverUrl, accessToken, "GET", dayPath(day)), day)

    override suspend fun putEntry(
        serverUrl: String,
        accessToken: String,
        day: LocalDate,
        payload: WellbeingPayload,
        base: WellbeingBase?,
    ): WellbeingEntry = parseEntry(
        client.call(serverUrl, accessToken, "PUT", "${dayPath(day)}/entry", body = encodeEntry(payload, base)),
        day,
    )

    override suspend fun deleteEntry(serverUrl: String, accessToken: String, day: LocalDate) {
        val data = client.call(serverUrl, accessToken, "DELETE", "${dayPath(day)}/entry")
        if ((data as? JsonObject)?.get("deleted") != JsonPrimitive(true)) throw CompanionApiException.InvalidResponse()
    }

    override suspend fun getTrends(serverUrl: String, accessToken: String, days: Int): WellbeingTrends {
        require(days in WellbeingTrendsLimits.VALID_DAYS) { "趋势范围只支持 7、14 或 30 天" }
        val data = client.call(serverUrl, accessToken, "GET", "$PATH/trends", query = mapOf("days" to days.toString()))
        return parseTrends(data, days)
    }

    override suspend fun getReport(
        serverUrl: String,
        accessToken: String,
        start: LocalDate,
        end: LocalDate,
    ): WellbeingReport {
        requireReportRange(start, end)
        val data = client.call(
            serverUrl = serverUrl,
            accessToken = accessToken,
            method = "GET",
            path = "$PATH/report",
            query = mapOf("from" to start.toString(), "to" to end.toString()),
        )
        return parseReport(data, start, end)
    }

    override suspend fun downloadReportCsv(
        serverUrl: String,
        accessToken: String,
        start: LocalDate,
        end: LocalDate,
        kind: WellbeingCsvKind,
    ): WellbeingCsvExport = withContext(ioDispatcher) {
        requireReportRange(start, end)
        val base = "${serverUrl.trimEnd('/')}$PATH/report.csv".toHttpUrlOrNull()
            ?: throw CompanionApiException.Validation(code = "INVALID_SERVER", message = "服务器地址无效")
        val url = base.newBuilder()
            .addQueryParameter("from", start.toString())
            .addQueryParameter("to", end.toString())
            .addQueryParameter("kind", kind.wire)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/csv, application/json")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val response = try {
            csvHttpClient.newCall(request).execute()
        } catch (timeout: InterruptedIOException) {
            throw CompanionApiException.NetworkError("导出超时，请检查网络后重试", timeout)
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试", ex)
        }
        response.use { res ->
            if (res.code != 200) {
                val errorBytes = runCatching { readBoundedBytes(res.body?.byteStream(), ERROR_BODY_LIMIT) }.getOrNull()
                val rawError = errorBytes?.toString(Charsets.UTF_8).orEmpty()
                val root = runCatching { errorJson.parseToJsonElement(rawError) as? JsonObject }.getOrNull()
                val retryAfter = res.header("Retry-After")?.trim()?.toIntOrNull()
                throw OwnerJsonClient.mapError(res.code, root, retryAfter)
            }
            val contentType = (res.header("Content-Type") ?: res.body?.contentType()?.toString()).orEmpty()
            val mediaType = contentType.toMediaTypeOrNull()
            if (mediaType == null ||
                !mediaType.type.equals("text", ignoreCase = true) ||
                !mediaType.subtype.equals("csv", ignoreCase = true)
            ) {
                throw CompanionApiException.InvalidResponse("导出失败：服务器未返回 CSV 文件")
            }
            val declaredLength = res.header("Content-Length")?.trim()?.toLongOrNull()
            if (declaredLength != null && declaredLength > WellbeingReportLimits.MAX_CSV_BYTES) {
                throw CompanionApiException.InvalidResponse("导出文件过大，无法处理")
            }
            val stream = res.body?.byteStream() ?: throw CompanionApiException.InvalidResponse("导出文件为空")
            val bytes = try {
                readBoundedBytes(stream, WellbeingReportLimits.MAX_CSV_BYTES)
                    ?: throw CompanionApiException.InvalidResponse("导出文件过大，无法处理")
            } catch (timeout: InterruptedIOException) {
                throw CompanionApiException.NetworkError("导出超时，请检查网络后重试", timeout)
            } catch (ex: IOException) {
                throw CompanionApiException.NetworkError("读取导出文件失败，请重试", ex)
            }
            if (bytes.isEmpty()) {
                throw CompanionApiException.InvalidResponse("导出文件为空")
            }
            val filename = WellbeingReportMath.sanitizeCsvFilename(
                kind = kind,
                start = start,
                end = end,
                contentDisposition = res.header("Content-Disposition"),
            )
            WellbeingCsvExport(
                kind = kind,
                start = start,
                end = end,
                suggestedFilename = filename,
                bytes = bytes,
            )
        }
    }

    companion object {
        const val PATH = "/api/v1/me/wellbeing"
        private const val ERROR_BODY_LIMIT = 64 * 1024

        private fun dayPath(day: LocalDate) = "$PATH/days/$day"

        private fun requireReportRange(start: LocalDate, end: LocalDate) {
            require(!start.isAfter(end)) { "结束日期不能早于开始日期" }
            val span = WellbeingReportMath.spanDays(start, end)
            require(span in 1..WellbeingReportLimits.MAX_RANGE_DAYS) {
                "日期范围最多 ${WellbeingReportLimits.MAX_RANGE_DAYS} 天"
            }
        }

        private fun readBoundedBytes(stream: java.io.InputStream?, maxBytes: Int): ByteArray? {
            if (stream == null) return ByteArray(0)
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }

        /**
         * Every field is sent, unanswered ones as null (the server replaces the whole day). `based_on`
         * is omitted only for an explicit overwrite; null means "I loaded an empty day".
         */
        fun encodeEntry(payload: WellbeingPayload, base: WellbeingBase?): JsonObject = buildJsonObject {
            WellbeingRating.entries.forEach { rating ->
                put(rating.wire, payload.ratings[rating]?.let { JsonPrimitive(it) } ?: JsonNull)
            }
            put("sleep_hours", payload.sleepHours?.let { JsonPrimitive(it) } ?: JsonNull)
            put("sleep_wakeups", payload.sleepWakeups?.let { JsonPrimitive(it) } ?: JsonNull)
            put("note", payload.note?.let { JsonPrimitive(it) } ?: JsonNull)
            when (base) {
                null -> Unit
                WellbeingBase.EmptyDay -> put("based_on", JsonNull)
                is WellbeingBase.Version -> put("based_on", JsonPrimitive(base.updatedAt))
            }
        }

        fun parseDay(data: JsonElement, requested: LocalDate): WellbeingDay {
            val obj = data.obj()
            val date = obj.date("date")
            if (date != requested) throw CompanionApiException.InvalidResponse()
            val entry = obj["entry"]?.takeIf { it !is JsonNull }?.let { parseEntry(it, requested) }
            val doses = obj["doses"]?.let { it as? JsonArray ?: throw CompanionApiException.InvalidResponse() }
                ?.let { OkHttpMedicationApi.parseDoses(it, requested) }
                .orEmpty()
                .sortedBy { it.takenAt.toInstant() }
            val symptoms = OkHttpMedicationApi.parseSymptoms(
                obj["symptoms"] as? JsonArray ?: throw CompanionApiException.InvalidResponse(),
                requested,
            )
            return WellbeingDay(
                date = date,
                today = obj.date("today"),
                timezone = obj.string("timezone"),
                entry = entry,
                doses = doses,
                symptoms = symptoms,
            )
        }

        fun parseEntry(data: JsonElement, requested: LocalDate): WellbeingEntry {
            val obj = data.obj()
            val date = obj.date("entry_date")
            if (date != requested) throw CompanionApiException.InvalidResponse()
            val ratings = LinkedHashMap<WellbeingRating, Int>()
            WellbeingRating.entries.forEach { rating ->
                obj.optionalInt(rating.wire, WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                    ?.let { ratings[rating] = it }
            }
            val note = obj.optionalString("note")
            if (note != null && WellbeingValidation.noteLength(note) > WellbeingLimits.NOTE_MAX) {
                throw CompanionApiException.InvalidResponse()
            }
            return WellbeingEntry(
                date = date,
                ratings = ratings,
                sleepHours = obj.optionalDecimal("sleep_hours", WellbeingLimits.SLEEP_HOURS_MIN, WellbeingLimits.SLEEP_HOURS_MAX),
                sleepWakeups = obj.optionalInt("sleep_wakeups", WellbeingLimits.WAKEUPS_MIN..WellbeingLimits.WAKEUPS_MAX),
                note = note,
                updatedAt = obj.timestamp("updated_at"),
            )
        }

        private fun invalid(): Nothing = throw CompanionApiException.InvalidResponse()

        private fun JsonObject.present(vararg keys: String): JsonObject =
            also { obj -> if (keys.any { it !in obj }) invalid() }

        private fun JsonObject.optionalFiniteDouble(key: String, min: Double, max: Double): Double? {
            val element = this[key] ?: return null
            if (element is JsonNull) return null
            val primitive = element as? JsonPrimitive ?: invalid()
            if (primitive.isString || primitive.booleanOrNull != null) invalid()
            val value = primitive.content.toDoubleOrNull() ?: invalid()
            if (!value.isFinite() || value < min || value > max) invalid()
            return value
        }

        private fun JsonObject.finiteDouble(key: String, min: Double, max: Double): Double =
            optionalFiniteDouble(key, min, max) ?: invalid()

        private fun isSingleLineText(value: String, maxCodePoints: Int): Boolean =
            value.isNotEmpty() &&
                value.isNotBlank() &&
                value.codePointCount(0, value.length) <= maxCodePoints &&
                !WellbeingValidation.hasDisallowedControlChars(value) &&
                !value.contains('\n') &&
                !value.contains('\r') &&
                !value.contains('\t')

        fun parseTrends(data: JsonElement, requestedDays: Int): WellbeingTrends {
            if (requestedDays !in WellbeingTrendsLimits.VALID_DAYS) invalid()
            val obj = data.obj().present(
                "days", "start", "end", "timezone", "recorded_days", "series", "symptoms",
            )
            val days = obj.long("days", 1L..366L).toInt()
            if (days != requestedDays) invalid()
            val start = obj.date("start")
            val end = obj.date("end")
            if (start.plusDays((requestedDays - 1).toLong()) != end) invalid()
            val timezone = obj.string("timezone").also { if (it.isBlank()) invalid() }
            val recordedDays = obj.long("recorded_days", 0L..requestedDays.toLong()).toInt()
            val seriesArray = obj.array("series")
            if (seriesArray.size != requestedDays) invalid()
            val series = seriesArray.mapIndexed { index, element ->
                parseTrendDay(element, expectedDate = start.plusDays(index.toLong()))
            }
            val symptoms = obj.array("symptoms").map(::parseSymptomStat)
            return WellbeingTrends(
                days = days,
                start = start,
                end = end,
                timezone = timezone,
                recordedDays = recordedDays,
                series = series,
                symptoms = symptoms,
            )
        }

        fun parseReport(
            data: JsonElement,
            requestedStart: LocalDate,
            requestedEnd: LocalDate,
        ): WellbeingReport {
            if (requestedStart.isAfter(requestedEnd)) invalid()
            val span = WellbeingReportMath.spanDays(requestedStart, requestedEnd)
            if (span !in 1..WellbeingReportLimits.MAX_RANGE_DAYS) invalid()

            val obj = data.obj().present(
                "start",
                "end",
                "timezone",
                "generated_on",
                "coverage",
                "series",
                "ratings",
                "weekly",
                "sleep",
                "medications",
                "doses",
                "symptoms",
                "symptom_events",
                "notes",
            )
            val start = obj.date("start")
            val end = obj.date("end")
            if (start != requestedStart || end != requestedEnd) invalid()

            val timezone = obj.string("timezone").also {
                if (!isSingleLineText(it, MedicationLimits.NAME_MAX)) invalid()
            }
            val generatedOn = obj.date("generated_on")
            val coverage = parseCoverage(obj["coverage"] ?: invalid(), start, end, span.toInt())

            val seriesArray = obj.array("series")
            if (seriesArray.size != span.toInt()) invalid()
            val series = seriesArray.mapIndexed { index, element ->
                parseTrendDay(element, expectedDate = start.plusDays(index.toLong()))
            }

            val ratings = parseRatings(obj.array("ratings"), coverage.daysWithEntry)
            val weekly = obj.array("weekly").map(::parseWeekStat)
            val sleep = parseSleepStat(obj["sleep"] ?: invalid(), coverage.daysWithEntry)
            val medications = obj.array("medications").map { parseMedicationStat(it, start, end) }

            val doses = obj.array("doses").map { element ->
                val doseObj = element.obj().present(
                    "id",
                    "entry_date",
                    "medication_name",
                    "medication_id",
                    "pills",
                    "dose_amount",
                    "dose_unit",
                    "taken_at",
                    "regimen",
                    "note",
                )
                OkHttpMedicationApi.parseDose(doseObj).also { dose ->
                    if (dose.entryDate.isBefore(start) || dose.entryDate.isAfter(end)) invalid()
                    if ((dose.doseAmount == null) != (dose.doseUnit == null)) invalid()
                    if (dose.pills == null && dose.doseAmount == null) invalid()
                }
            }

            val symptoms = obj.array("symptoms").map { element ->
                parseSymptomStat(element).also { stat ->
                    if (stat.days > span.toInt()) invalid()
                }
            }

            val symptomEvents = obj.array("symptom_events").map { element ->
                parseSymptomEvent(element, start, end)
            }

            val notes = obj.array("notes").map { element ->
                parseReportNote(element, start, end)
            }

            return WellbeingReport(
                start = start,
                end = end,
                timezone = timezone,
                generatedOn = generatedOn,
                coverage = coverage,
                series = series,
                ratings = ratings,
                weekly = weekly,
                sleep = sleep,
                medications = medications,
                doses = doses,
                symptoms = symptoms,
                symptomEvents = symptomEvents,
                notes = notes,
            )
        }

        private fun parseCoverage(
            data: JsonElement,
            start: LocalDate,
            end: LocalDate,
            spanDays: Int,
        ): ReportCoverage {
            val obj = data.obj().present(
                "days_in_range",
                "days_with_entry",
                "days_without_entry",
                "missing_dates",
                "unanswered",
            )
            val daysInRange = obj.long("days_in_range", 1L..WellbeingReportLimits.MAX_RANGE_DAYS.toLong()).toInt()
            if (daysInRange != spanDays) invalid()
            val daysWithEntry = obj.long("days_with_entry", 0L..spanDays.toLong()).toInt()
            val daysWithoutEntry = obj.long("days_without_entry", 0L..spanDays.toLong()).toInt()
            if (daysWithEntry + daysWithoutEntry != spanDays) invalid()

            val missingDates = obj.array("missing_dates").map { element ->
                val primitive = element as? JsonPrimitive ?: invalid()
                if (!primitive.isString) invalid()
                val parsed = runCatching { LocalDate.parse(primitive.content) }.getOrElse { invalid() }
                if (parsed.isBefore(start) || parsed.isAfter(end)) invalid()
                parsed
            }
            if (missingDates.size != daysWithoutEntry || missingDates.toSet().size != missingDates.size) invalid()

            val unansweredObj = obj["unanswered"] as? JsonObject ?: invalid()
            val unanswered = LinkedHashMap<String, Int>(unansweredObj.size)
            for ((k, v) in unansweredObj) {
                val primitive = v as? JsonPrimitive ?: invalid()
                if (primitive.isString || primitive.booleanOrNull != null) invalid()
                val count = primitive.content.toLongOrNull() ?: invalid()
                if (count < 0L || count > daysWithEntry.toLong()) invalid()
                unanswered[k] = count.toInt()
            }

            return ReportCoverage(
                daysInRange = daysInRange,
                daysWithEntry = daysWithEntry,
                daysWithoutEntry = daysWithoutEntry,
                missingDates = missingDates,
                unanswered = unanswered,
            )
        }

        private fun parseRatings(array: JsonArray, daysWithEntry: Int): List<ReportRatingStat> {
            if (array.size != WellbeingRating.entries.size) invalid()
            val seen = HashSet<WellbeingRating>()
            return array.map { element ->
                val obj = element.obj().present("key", "answered_days", "mean", "min", "max", "first", "last")
                val key = WellbeingRating.fromWire(obj.string("key")) ?: invalid()
                if (!seen.add(key)) invalid()
                val answeredDays = obj.long("answered_days", 0L..daysWithEntry.toLong()).toInt()
                val mean = obj.optionalFiniteDouble(
                    "mean",
                    WellbeingLimits.RATING_MIN.toDouble(),
                    WellbeingLimits.RATING_MAX.toDouble(),
                )
                val min = obj.optionalInt("min", WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                val max = obj.optionalInt("max", WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                val first = obj.optionalInt("first", WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                val last = obj.optionalInt("last", WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                if (answeredDays == 0) {
                    if (mean != null || min != null || max != null || first != null || last != null) invalid()
                } else {
                    if (mean == null || min == null || max == null || first == null || last == null) invalid()
                    if (min > max || first !in min..max || last !in min..max) invalid()
                    if (mean < min.toDouble() || mean > max.toDouble()) invalid()
                }
                ReportRatingStat(
                    key = key,
                    answeredDays = answeredDays,
                    mean = mean,
                    min = min,
                    max = max,
                    first = first,
                    last = last,
                )
            }
        }

        private fun parseWeekStat(data: JsonElement): ReportWeekStat {
            val obj = data.obj().present("week_start", "entries", "mood_mean", "anxiety_mean")
            return ReportWeekStat(
                weekStart = obj.date("week_start"),
                entries = obj.long("entries", 0L..7L).toInt(),
                moodMean = obj.optionalFiniteDouble("mood_mean", 0.0, 10.0),
                anxietyMean = obj.optionalFiniteDouble("anxiety_mean", 0.0, 10.0),
            )
        }

        private fun parseSleepStat(data: JsonElement, daysWithEntry: Int): ReportSleepStat {
            val obj = data.obj().present(
                "answered_days",
                "mean_hours",
                "min_hours",
                "max_hours",
                "quality_answered_days",
                "mean_quality",
                "wakeups_answered_days",
                "mean_wakeups",
            )
            val answeredDays = obj.long("answered_days", 0L..daysWithEntry.toLong()).toInt()
            val meanHours = obj.optionalFiniteDouble("mean_hours", 0.0, 24.0)
            val minHours = obj.optionalFiniteDouble("min_hours", 0.0, 24.0)
            val maxHours = obj.optionalFiniteDouble("max_hours", 0.0, 24.0)
            if (answeredDays == 0) {
                if (meanHours != null || minHours != null || maxHours != null) invalid()
            } else {
                if (meanHours == null || minHours == null || maxHours == null) invalid()
                if (minHours > maxHours || meanHours < minHours || meanHours > maxHours) invalid()
            }
            val qualityAnsweredDays = obj.long("quality_answered_days", 0L..daysWithEntry.toLong()).toInt()
            val meanQuality = obj.optionalFiniteDouble("mean_quality", 0.0, 10.0)
            if ((qualityAnsweredDays == 0) != (meanQuality == null)) invalid()

            val wakeupsAnsweredDays = obj.long("wakeups_answered_days", 0L..daysWithEntry.toLong()).toInt()
            val meanWakeups = obj.optionalFiniteDouble("mean_wakeups", 0.0, 10.0)
            if ((wakeupsAnsweredDays == 0) != (meanWakeups == null)) invalid()

            return ReportSleepStat(
                answeredDays = answeredDays,
                meanHours = meanHours,
                minHours = minHours,
                maxHours = maxHours,
                qualityAnsweredDays = qualityAnsweredDays,
                meanQuality = meanQuality,
                wakeupsAnsweredDays = wakeupsAnsweredDays,
                meanWakeups = meanWakeups,
            )
        }

        private fun parseMedicationStat(data: JsonElement, start: LocalDate, end: LocalDate): ReportMedicationStat {
            val obj = data.obj().present(
                "name",
                "dose_count",
                "scheduled_count",
                "as_needed_count",
                "total_pills",
                "first_taken_at",
                "last_taken_at",
                "timeline",
            )
            val name = obj.string("name").also {
                if (!isSingleLineText(it, MedicationLimits.NAME_MAX)) invalid()
            }
            val doseCount = obj.long("dose_count", 0L..Int.MAX_VALUE.toLong()).toInt()
            val scheduledCount = obj.long("scheduled_count", 0L..Int.MAX_VALUE.toLong()).toInt()
            val asNeededCount = obj.long("as_needed_count", 0L..Int.MAX_VALUE.toLong()).toInt()
            if (scheduledCount + asNeededCount != doseCount) invalid()
            val totalPills = obj.finiteDouble("total_pills", 0.0, WellbeingReportLimits.MAX_PILLS_TOTAL)
            val firstTakenAt = OffsetDateTime.parse(obj.timestamp("first_taken_at"))
            val lastTakenAt = OffsetDateTime.parse(obj.timestamp("last_taken_at"))
            if (lastTakenAt.isBefore(firstTakenAt)) invalid()
            val timeline = obj.array("timeline").map { parseDoseChange(it, start, end) }
            return ReportMedicationStat(
                name = name,
                doseCount = doseCount,
                scheduledCount = scheduledCount,
                asNeededCount = asNeededCount,
                totalPills = totalPills,
                firstTakenAt = firstTakenAt,
                lastTakenAt = lastTakenAt,
                timeline = timeline,
            )
        }

        private fun parseDoseChange(data: JsonElement, start: LocalDate, end: LocalDate): ReportDoseChange {
            val obj = data.obj().present("date", "taken_at", "pills", "dose_amount", "dose_unit", "kind")
            val date = obj.date("date")
            if (date.isBefore(start) || date.isAfter(end)) invalid()
            val takenAt = OffsetDateTime.parse(obj.timestamp("taken_at"))
            val pills = obj.optionalFiniteDouble("pills", 0.0, MedicationLimits.PILLS_MAX.toDouble())?.also {
                if (it <= 0.0) invalid()
            }
            val doseAmount = obj.optionalFiniteDouble(
                "dose_amount",
                0.0,
                MedicationLimits.PILLS_MAX.toDouble() * MedicationLimits.AMOUNT_MAX.toDouble() + 1.0,
            )?.also {
                if (it <= 0.0) invalid()
            }
            val doseUnit = obj.optionalString("dose_unit")?.also {
                if (!isSingleLineText(it, MedicationLimits.UNIT_MAX)) invalid()
            }
            if ((doseAmount == null) != (doseUnit == null)) invalid()
            if (pills == null && doseAmount == null) invalid()
            val kind = DoseChangeKind.fromWire(obj.string("kind")) ?: invalid()
            return ReportDoseChange(
                date = date,
                takenAt = takenAt,
                pills = pills,
                doseAmount = doseAmount,
                doseUnit = doseUnit,
                kind = kind,
            )
        }

        private fun parseSymptomEvent(data: JsonElement, start: LocalDate, end: LocalDate): ReportSymptomEvent {
            val obj = data.obj().present("preceding_dose")
            val symptom = OkHttpMedicationApi.parseSymptom(obj)
            if (symptom.entryDate.isBefore(start) || symptom.entryDate.isAfter(end)) invalid()
            val preceding = obj["preceding_dose"]?.takeIf { it !is JsonNull }?.let { raw ->
                val pObj = raw.obj().present("medication_name", "minutes_before")
                val medName = pObj.string("medication_name").also {
                    if (!isSingleLineText(it, MedicationLimits.NAME_MAX)) invalid()
                }
                val minutes = pObj.long("minutes_before", 0L..WellbeingReportLimits.MAX_MINUTES_BEFORE.toLong()).toInt()
                PrecedingDose(medicationName = medName, minutesBefore = minutes)
            }
            return ReportSymptomEvent(symptom = symptom, precedingDose = preceding)
        }

        private fun parseReportNote(data: JsonElement, start: LocalDate, end: LocalDate): ReportNote {
            val obj = data.obj().present("date", "note")
            val date = obj.date("date")
            if (date.isBefore(start) || date.isAfter(end)) invalid()
            val note = obj.string("note")
            if (note.isEmpty() ||
                WellbeingValidation.hasDisallowedControlChars(note) ||
                WellbeingValidation.noteLength(note) > WellbeingLimits.NOTE_MAX
            ) {
                invalid()
            }
            return ReportNote(date = date, note = note)
        }

        private fun parseTrendDay(data: JsonElement, expectedDate: LocalDate): TrendDay {
            val obj = data.obj().present(
                "date",
                "mood",
                "anxiety",
                "energy",
                "focus",
                "functioning",
                "sleep_hours",
                "sleep_quality",
                "sleep_wakeups",
                "dose_count",
                "symptom_count",
                "symptom_max_severity",
            )
            val date = obj.date("date")
            if (date != expectedDate) invalid()
            val ratings = LinkedHashMap<WellbeingRating, Int>()
            WellbeingRating.entries.forEach { rating ->
                obj.optionalInt(rating.wire, WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX)
                    ?.let { ratings[rating] = it }
            }
            val sleepHours = obj.optionalDecimal(
                "sleep_hours",
                WellbeingLimits.SLEEP_HOURS_MIN,
                WellbeingLimits.SLEEP_HOURS_MAX,
            )?.also {
                if (it.stripTrailingZeros().scale() > WellbeingLimits.SLEEP_HOURS_SCALE) invalid()
            }
            return TrendDay(
                date = date,
                ratings = ratings,
                sleepHours = sleepHours,
                sleepWakeups = obj.optionalInt("sleep_wakeups", WellbeingLimits.WAKEUPS_MIN..WellbeingLimits.WAKEUPS_MAX),
                doseCount = obj.long("dose_count", 0L..Int.MAX_VALUE.toLong()).toInt(),
                symptomCount = obj.long("symptom_count", 0L..Int.MAX_VALUE.toLong()).toInt(),
                symptomMaxSeverity = obj.optionalInt("symptom_max_severity", SymptomLimits.SEVERITY),
            )
        }

        private fun parseSymptomStat(data: JsonElement): SymptomStat {
            val obj = data.obj().present(
                "symptom", "count", "days", "avg_severity", "max_severity", "affects_daily_life_count",
            )
            val symptom = obj.string("symptom").also { if (!MedicationValidation.isSymptomName(it)) invalid() }
            return SymptomStat(
                symptom = symptom,
                count = obj.long("count", 0L..Int.MAX_VALUE.toLong()).toInt(),
                days = obj.long("days", 0L..Int.MAX_VALUE.toLong()).toInt(),
                avgSeverity = obj.optionalFiniteDouble(
                    "avg_severity",
                    WellbeingTrendsLimits.AVG_SEVERITY_MIN,
                    WellbeingTrendsLimits.AVG_SEVERITY_MAX,
                ),
                maxSeverity = obj.optionalInt("max_severity", SymptomLimits.SEVERITY),
                affectsDailyLifeCount = obj.long("affects_daily_life_count", 0L..Int.MAX_VALUE.toLong()).toInt(),
            )
        }
    }
}
