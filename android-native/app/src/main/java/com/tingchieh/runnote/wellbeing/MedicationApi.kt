package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerJsonClient
import com.tingchieh.runnote.data.StrictJson.array
import com.tingchieh.runnote.data.StrictJson.date
import com.tingchieh.runnote.data.StrictJson.long
import com.tingchieh.runnote.data.StrictJson.obj
import com.tingchieh.runnote.data.StrictJson.optionalDate
import com.tingchieh.runnote.data.StrictJson.optionalDecimal
import com.tingchieh.runnote.data.StrictJson.optionalInt
import com.tingchieh.runnote.data.StrictJson.optionalString
import com.tingchieh.runnote.data.StrictJson.optionalTimestamp
import com.tingchieh.runnote.data.StrictJson.string
import com.tingchieh.runnote.data.StrictJson.timestamp
import com.tingchieh.runnote.data.StrictJson.uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import okhttp3.OkHttpClient
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The medicine, dose and stock part of the owner-only journal (`/api/v1/me/wellbeing`). Stock is the
 * server's ledger: every call that changes it answers with the medicine's new stock.
 */
interface MedicationApi {
    suspend fun listMedications(serverUrl: String, accessToken: String): List<Medication>

    suspend fun createMedication(serverUrl: String, accessToken: String, payload: MedicationPayload): Medication

    suspend fun updateMedication(serverUrl: String, accessToken: String, id: String, patch: MedicationPatch): Medication

    suspend fun deleteMedication(serverUrl: String, accessToken: String, id: String)

    suspend fun changeStock(serverUrl: String, accessToken: String, id: String, action: StockAction, payload: StockPayload): Medication

    suspend fun createDose(serverUrl: String, accessToken: String, payload: DosePayload): Dose

    suspend fun batchDoses(serverUrl: String, accessToken: String, payload: BatchDosePayload): BatchDoseResult

    suspend fun updateDose(serverUrl: String, accessToken: String, id: String, patch: DosePatch): Dose

    suspend fun deleteDose(serverUrl: String, accessToken: String, id: String)

    /** The owner's earlier side-effect names (one-tap choices only). */
    suspend fun listSymptomNames(serverUrl: String, accessToken: String): List<SymptomName>

    /** A side effect on one dose; the server also remembers its name as a choice. */
    suspend fun createSymptom(serverUrl: String, accessToken: String, payload: SymptomPayload): Symptom

    suspend fun deleteSymptom(serverUrl: String, accessToken: String, id: String)
}

class OkHttpMedicationApi(
    httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : MedicationApi {
    private val client = OwnerJsonClient(httpClient, ioDispatcher)

    override suspend fun listMedications(serverUrl: String, accessToken: String): List<Medication> {
        val items = client.call(serverUrl, accessToken, "GET", MEDICATIONS) as? JsonArray
            ?: throw CompanionApiException.InvalidResponse()
        return items.map(::parseMedication)
    }

    override suspend fun createMedication(serverUrl: String, accessToken: String, payload: MedicationPayload): Medication =
        parseMedication(client.call(serverUrl, accessToken, "POST", MEDICATIONS, body = encodeMedication(payload)))

    override suspend fun updateMedication(serverUrl: String, accessToken: String, id: String, patch: MedicationPatch): Medication {
        require(!patch.isEmpty) { "A medication patch needs at least one field" }
        val saved = parseMedication(client.call(serverUrl, accessToken, "PATCH", "$MEDICATIONS/${checkId(id)}", body = encodeMedicationPatch(patch)))
        if (saved.id != id) throw CompanionApiException.InvalidResponse()
        return saved
    }

    override suspend fun deleteMedication(serverUrl: String, accessToken: String, id: String) =
        expectDeleted(client.call(serverUrl, accessToken, "DELETE", "$MEDICATIONS/${checkId(id)}"))

    override suspend fun changeStock(
        serverUrl: String,
        accessToken: String,
        id: String,
        action: StockAction,
        payload: StockPayload,
    ): Medication {
        val path = when (action) {
            StockAction.RESTOCK -> "$MEDICATIONS/${checkId(id)}/stock"
            StockAction.COUNT -> "$MEDICATIONS/${checkId(id)}/stock/count"
        }
        val saved = parseMedication(client.call(serverUrl, accessToken, "POST", path, body = encodeStock(payload)))
        if (saved.id != id) throw CompanionApiException.InvalidResponse()
        return saved
    }

    override suspend fun createDose(serverUrl: String, accessToken: String, payload: DosePayload): Dose =
        parseDose(client.call(serverUrl, accessToken, "POST", DOSES, body = encodeDose(payload)))

    override suspend fun batchDoses(serverUrl: String, accessToken: String, payload: BatchDosePayload): BatchDoseResult {
        checkId(payload.medicationId)
        return parseBatchResult(client.call(serverUrl, accessToken, "POST", "$DOSES/batch", body = encodeBatch(payload)))
    }

    override suspend fun updateDose(serverUrl: String, accessToken: String, id: String, patch: DosePatch): Dose {
        require(!patch.isEmpty) { "A dose patch needs at least one field" }
        val saved = parseDose(client.call(serverUrl, accessToken, "PATCH", "$DOSES/${checkId(id)}", body = encodeDosePatch(patch)))
        if (saved.id != id) throw CompanionApiException.InvalidResponse()
        return saved
    }

    override suspend fun deleteDose(serverUrl: String, accessToken: String, id: String) =
        expectDeleted(client.call(serverUrl, accessToken, "DELETE", "$DOSES/${checkId(id)}"))

    override suspend fun listSymptomNames(serverUrl: String, accessToken: String): List<SymptomName> {
        val items = client.call(serverUrl, accessToken, "GET", SYMPTOM_NAMES) as? JsonArray ?: invalid()
        return items.map(::parseSymptomName)
    }

    override suspend fun createSymptom(serverUrl: String, accessToken: String, payload: SymptomPayload): Symptom {
        checkId(payload.doseId)
        val saved = parseSymptom(client.call(serverUrl, accessToken, "POST", SYMPTOMS, body = encodeSymptom(payload)))
        if (saved.entryDate != payload.entryDate || saved.doseId != payload.doseId) invalid()
        return saved
    }

    override suspend fun deleteSymptom(serverUrl: String, accessToken: String, id: String) =
        expectDeleted(client.call(serverUrl, accessToken, "DELETE", "$SYMPTOMS/${checkId(id)}"))

    companion object {
        const val MEDICATIONS = "${OkHttpWellbeingApi.PATH}/medications"
        const val DOSES = "${OkHttpWellbeingApi.PATH}/doses"
        const val SYMPTOMS = "${OkHttpWellbeingApi.PATH}/symptoms"
        const val SYMPTOM_NAMES = "${OkHttpWellbeingApi.PATH}/symptom-names"

        /** Seconds and offset always written out; `Z` for UTC. The server refuses a time without a zone. */
        private val INSTANT = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX")
        private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

        /** Path segments are only ever server-issued UUIDs, never free text. */
        private fun checkId(id: String): String = runCatching { UUID.fromString(id) }
            .getOrNull()?.takeIf { it.toString() == id.lowercase() }
            ?.let { id }
            ?: throw IllegalArgumentException("Not a record id")

        private fun expectDeleted(data: JsonElement) {
            if ((data as? JsonObject)?.get("deleted") != JsonPrimitive(true)) throw CompanionApiException.InvalidResponse()
        }

        fun formatInstant(value: OffsetDateTime): String = INSTANT.format(value)

        private fun number(value: BigDecimal?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull

        private fun text(value: String?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull

        fun encodeMedication(payload: MedicationPayload): JsonObject = buildJsonObject {
            put("name", JsonPrimitive(payload.name))
            put("count_unit", JsonPrimitive(payload.countUnit))
            put("pills_per_box", payload.pillsPerBox?.let { JsonPrimitive(it) } ?: JsonNull)
            put("strength_amount", number(payload.strengthAmount))
            put("strength_unit", text(payload.strengthUnit))
            put("default_pills", number(payload.defaultPills))
            put("regimen", JsonPrimitive(payload.regimen.wire))
            put("side_effects", buildJsonArray { payload.sideEffects.forEach { add(JsonPrimitive(it)) } })
        }

        fun encodeMedicationPatch(patch: MedicationPatch): JsonObject = buildJsonObject {
            patch.name?.let { put("name", JsonPrimitive(it)) }
            patch.countUnit?.let { put("count_unit", JsonPrimitive(it)) }
            patch.pillsPerBox?.let { put("pills_per_box", it.value?.let { box -> JsonPrimitive(box) } ?: JsonNull) }
            patch.strength?.let {
                put("strength_amount", number(it.value?.first))
                put("strength_unit", text(it.value?.second))
            }
            patch.defaultPills?.let { put("default_pills", number(it.value)) }
            patch.regimen?.let { put("regimen", JsonPrimitive(it.wire)) }
            patch.sideEffects?.let { list -> put("side_effects", buildJsonArray { list.forEach { add(JsonPrimitive(it)) } }) }
        }

        fun encodeStock(payload: StockPayload): JsonObject = buildJsonObject {
            put("boxes", JsonPrimitive(payload.boxes))
            put("pills", JsonPrimitive(payload.pills))
        }

        private fun JsonObjectBuilder.putQuantity(quantity: DoseQuantity) {
            when (quantity) {
                is DoseQuantity.Pills -> put("pills", JsonPrimitive(quantity.pills))
                is DoseQuantity.Amount -> {
                    put("dose_amount", JsonPrimitive(quantity.amount))
                    put("dose_unit", JsonPrimitive(quantity.unit))
                }
            }
        }

        /** Exactly one quantity form is sent: pills, or amount with unit. */
        fun encodeDose(payload: DosePayload): JsonObject = buildJsonObject {
            put("medication_name", JsonPrimitive(payload.medicationName))
            put("medication_id", text(payload.medicationId))
            putQuantity(payload.quantity)
            put("taken_at", JsonPrimitive(formatInstant(payload.takenAt)))
            put("regimen", JsonPrimitive(payload.regimen.wire))
            put("note", text(payload.note))
        }

        fun encodeDosePatch(patch: DosePatch): JsonObject = buildJsonObject {
            patch.medicationName?.let { put("medication_name", JsonPrimitive(it)) }
            patch.medicationId?.let { put("medication_id", text(it.value)) }
            patch.quantity?.let { putQuantity(it) }
            patch.takenAt?.let { put("taken_at", JsonPrimitive(formatInstant(it))) }
            patch.regimen?.let { put("regimen", JsonPrimitive(it.wire)) }
            patch.note?.let { put("note", text(it.value)) }
        }

        /**
         * Exactly the `SymptomInput` fields, in order. The device records only which side effect and
         * on which dose; the optional details are always null, never guessed.
         */
        fun encodeSymptom(payload: SymptomPayload): JsonObject = buildJsonObject {
            put("entry_date", JsonPrimitive(payload.entryDate.toString()))
            put("dose_id", JsonPrimitive(payload.doseId))
            put("symptom", JsonPrimitive(payload.symptom))
            put("severity", JsonNull)
            put("onset_at", JsonNull)
            put("duration_minutes", JsonNull)
            put("affects_daily_life", JsonNull)
        }

        fun encodeBatch(payload: BatchDosePayload): JsonObject = buildJsonObject {
            put("medication_id", JsonPrimitive(payload.medicationId))
            put("pills", number(payload.pills))
            put("start_date", JsonPrimitive(payload.startDate.toString()))
            put("end_date", JsonPrimitive(payload.endDate.toString()))
            put("times", buildJsonArray { payload.times.forEach { add(JsonPrimitive(CLOCK.format(it))) } })
            put("note", text(payload.note))
        }

        // region Strict response parsing

        private fun invalid(): Nothing = throw CompanionApiException.InvalidResponse()

        private val UNBOUNDED = BigDecimal("1000000000000")

        /** A dose amount may be pills × strength: up to 1000 × 100000. */
        private val DERIVED_AMOUNT_MAX = MedicationLimits.PILLS_MAX.multiply(MedicationLimits.AMOUNT_MAX)
        private val TINY = BigDecimal("0.000001")

        private fun length(value: String) = value.codePointCount(0, value.length)

        private fun JsonObject.boundedText(key: String, max: Int): String =
            string(key).also { if (length(it) !in 1..max) invalid() }

        private fun JsonObject.optionalBoundedText(key: String, max: Int, min: Int = 1): String? =
            optionalString(key)?.also { if (length(it) !in min..max) invalid() }

        private fun JsonObject.optionalUuid(key: String): String? =
            if (optionalString(key) == null) null else uuid(key)

        private fun JsonObject.regimen(): Regimen = Regimen.fromWire(string("regimen")) ?: invalid()

        private fun JsonObject.instant(key: String): OffsetDateTime = OffsetDateTime.parse(timestamp(key))

        fun parseMedication(data: JsonElement): Medication {
            val obj = data.obj()
            val strengthAmount = obj.optionalDecimal("strength_amount", BigDecimal.ZERO, UNBOUNDED)
                ?.also { if (it.signum() <= 0) invalid() }
            val strengthUnit = obj.optionalBoundedText("strength_unit", MedicationLimits.UNIT_MAX)
            if ((strengthAmount == null) != (strengthUnit == null)) invalid()
            val effects = obj.array("side_effects").map { element ->
                val primitive = element as? JsonPrimitive ?: invalid()
                if (!primitive.isString || length(primitive.content) !in 1..MedicationLimits.SYMPTOM_MAX) invalid()
                primitive.content
            }
            if (effects.size > MedicationLimits.SIDE_EFFECTS_MAX) invalid()
            return Medication(
                id = obj.uuid("id"),
                name = obj.boundedText("name", MedicationLimits.NAME_MAX),
                countUnit = obj.boundedText("count_unit", MedicationLimits.COUNT_UNIT_MAX),
                pillsPerBox = obj.optionalInt("pills_per_box", MedicationLimits.BOX_MIN..MedicationLimits.BOX_MAX),
                strengthAmount = strengthAmount,
                strengthUnit = strengthUnit,
                defaultPills = obj.optionalDecimal("default_pills", BigDecimal.ZERO, MedicationLimits.PILLS_MAX)
                    ?.also { if (it.signum() <= 0) invalid() },
                regimen = obj.regimen(),
                sideEffects = effects,
                doseCount = obj.long("dose_count", 0L..Int.MAX_VALUE).toInt(),
                lastTakenAt = obj.optionalTimestamp("last_taken_at")?.let(OffsetDateTime::parse),
                stock = obj["stock"]?.takeIf { it !is JsonNull }?.let(::parseStock),
            )
        }

        private fun parseStock(data: JsonElement): MedicationStock {
            val obj = data.obj()
            val from = obj.optionalDate("avg_from")
            val to = obj.optionalDate("avg_to")
            if ((from == null) != (to == null) || (from != null && to != null && from.isAfter(to))) invalid()
            // Rounded to two decimals after the server decides the pace is active, so a tiny pace is 0.0.
            val average = obj.optionalDecimal("avg_daily_pills", BigDecimal.ZERO, UNBOUNDED)
            val recent = (obj["recent_days"] as? JsonArray ?: JsonArray(emptyList())).map { element ->
                val day = element.obj()
                RecentDoseDay(
                    date = day.date("date"),
                    pills = day.optionalDecimal("pills", BigDecimal.ZERO, UNBOUNDED) ?: invalid(),
                )
            }
            return MedicationStock(
                pills = obj.optionalDecimal("pills", UNBOUNDED.negate(), UNBOUNDED) ?: invalid(),
                boxes = obj.optionalInt("boxes", 0..Int.MAX_VALUE),
                loosePills = obj.optionalDecimal("loose_pills", BigDecimal.ZERO, UNBOUNDED),
                avgDailyPills = average,
                avgDays = obj.optionalInt("avg_days", 1..7),
                avgTotalPills = obj.optionalDecimal("avg_total_pills", BigDecimal.ZERO, UNBOUNDED),
                avgFrom = from,
                avgTo = to,
                recentDays = recent,
                daysLeft = obj.optionalDecimal("days_left", BigDecimal.ZERO, UNBOUNDED),
            )
        }

        fun parseDose(data: JsonElement): Dose {
            val obj = data.obj()
            val pills = obj.optionalDecimal("pills", BigDecimal.ZERO, MedicationLimits.PILLS_MAX)
            if (pills != null && pills.signum() <= 0) invalid()
            val amount = obj.optionalDecimal("dose_amount", BigDecimal.ZERO, DERIVED_AMOUNT_MAX.add(TINY))
            if (amount != null && amount.signum() <= 0) invalid()
            return Dose(
                id = obj.uuid("id"),
                entryDate = obj.date("entry_date"),
                medicationName = obj.boundedText("medication_name", MedicationLimits.NAME_MAX),
                medicationId = obj.optionalUuid("medication_id"),
                pills = pills,
                doseAmount = amount,
                doseUnit = obj.optionalBoundedText("dose_unit", MedicationLimits.UNIT_MAX),
                takenAt = obj.instant("taken_at"),
                regimen = obj.regimen(),
                note = obj.optionalBoundedText("note", MedicationLimits.NOTE_MAX),
            )
        }

        fun parseBatchResult(data: JsonElement): BatchDoseResult {
            val obj = data.obj()
            val range = 0L..MedicationLimits.BATCH_RECORDS_MAX
            return BatchDoseResult(
                created = obj.long("created", range).toInt(),
                skippedExisting = obj.long("skipped_existing", range).toInt(),
                skippedFuture = obj.long("skipped_future", range).toInt(),
            )
        }

        fun parseDoses(data: JsonArray, day: LocalDate): List<Dose> =
            data.map(::parseDose).onEach { if (it.entryDate != day) invalid() }

        /** Every field of `SymptomView` must be present (null where allowed). */
        private fun JsonObject.present(vararg keys: String): JsonObject = also { obj -> if (keys.any { it !in obj }) invalid() }

        /** The lower-case hyphenated form the server writes; anything else is not one of its ids. */
        private fun JsonObject.canonicalUuid(key: String): String =
            string(key).also { text -> if (runCatching { UUID.fromString(text).toString() }.getOrNull() != text) invalid() }

        private fun JsonObject.optionalCanonicalUuid(key: String): String? =
            if (optionalString(key) == null) null else canonicalUuid(key)

        /** A single-line name of 1–40 code points without control characters, as `Symptom` in schema.py. */
        private fun JsonObject.symptomName(key: String): String =
            string(key).also { if (!MedicationValidation.isSymptomName(it)) invalid() }

        private fun JsonObject.optionalBoolean(key: String): Boolean? {
            val element = this[key] ?: return null
            if (element is JsonNull) return null
            val primitive = element as? JsonPrimitive ?: invalid()
            if (primitive.isString) invalid()
            return primitive.booleanOrNull ?: invalid()
        }

        fun parseSymptom(data: JsonElement): Symptom {
            val obj = data.obj().present(
                "id", "entry_date", "dose_id", "symptom", "severity", "onset_at", "duration_minutes", "affects_daily_life",
            )
            return Symptom(
                id = obj.canonicalUuid("id"),
                entryDate = obj.date("entry_date"),
                doseId = obj.optionalCanonicalUuid("dose_id"),
                symptom = obj.symptomName("symptom"),
                severity = obj.optionalInt("severity", SymptomLimits.SEVERITY),
                // A time without an explicit offset is not an instant: OffsetDateTime refuses it.
                onsetAt = obj.optionalTimestamp("onset_at")?.let(OffsetDateTime::parse),
                durationMinutes = obj.optionalInt("duration_minutes", SymptomLimits.DURATION_MINUTES),
                affectsDailyLife = obj.optionalBoolean("affects_daily_life"),
            )
        }

        /** The day's side effects from `GET days/{day}`: one filed under another day makes the answer invalid. */
        fun parseSymptoms(data: JsonArray, day: LocalDate): List<Symptom> =
            data.map(::parseSymptom).onEach { if (it.entryDate != day) invalid() }

        fun parseSymptomName(data: JsonElement): SymptomName {
            val obj = data.obj().present("id", "name", "event_count")
            return SymptomName(
                id = obj.canonicalUuid("id"),
                name = obj.symptomName("name"),
                eventCount = obj.long("event_count", 0L..Int.MAX_VALUE).toInt(),
            )
        }

        // endregion
    }
}
