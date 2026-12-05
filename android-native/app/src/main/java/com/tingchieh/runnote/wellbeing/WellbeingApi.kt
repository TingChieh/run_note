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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import okhttp3.OkHttpClient
import java.time.LocalDate

/** The daily-entry part of the owner-only journal API (`/api/v1/me/wellbeing`). */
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
}

class OkHttpWellbeingApi(
    httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WellbeingApi {
    private val client = OwnerJsonClient(httpClient, ioDispatcher)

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

    companion object {
        const val PATH = "/api/v1/me/wellbeing"

        private fun dayPath(day: LocalDate) = "$PATH/days/$day"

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
