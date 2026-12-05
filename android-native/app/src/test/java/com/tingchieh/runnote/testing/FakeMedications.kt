package com.tingchieh.runnote.testing

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.MedicationRemote
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.wellbeing.BatchDosePayload
import com.tingchieh.runnote.wellbeing.BatchDoseResult
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DosePatch
import com.tingchieh.runnote.wellbeing.DosePayload
import com.tingchieh.runnote.wellbeing.DoseQuantity
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationPatch
import com.tingchieh.runnote.wellbeing.MedicationPayload
import com.tingchieh.runnote.wellbeing.MedicationStock
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockPayload
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomName
import com.tingchieh.runnote.wellbeing.SymptomPayload
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

fun recordId(n: Int): String = UUID(0, n.toLong()).toString()

fun medication(
    id: String = recordId(1),
    name: String = "合成药A",
    countUnit: String = "颗",
    pillsPerBox: Int? = 28,
    defaultPills: BigDecimal? = BigDecimal.ONE,
    strength: BigDecimal? = null,
    strengthUnit: String? = null,
    regimen: Regimen = Regimen.SCHEDULED,
    sideEffects: List<String> = emptyList(),
    stock: MedicationStock? = null,
    doseCount: Int = 0,
    lastTakenAt: OffsetDateTime? = null,
) = Medication(id, name, countUnit, pillsPerBox, strength, strengthUnit, defaultPills, regimen, sideEffects, doseCount, lastTakenAt, stock)

fun stock(pills: String, boxes: Int? = null, loose: String? = null, average: String? = null, daysLeft: String? = null) = MedicationStock(
    pills = BigDecimal(pills),
    boxes = boxes,
    loosePills = loose?.let(::BigDecimal),
    avgDailyPills = average?.let(::BigDecimal),
    avgDays = average?.let { 7 },
    avgTotalPills = null,
    avgFrom = null,
    avgTo = null,
    recentDays = emptyList(),
    daysLeft = daysLeft?.let(::BigDecimal),
)

/**
 * An in-memory medicine list for [signedIn] that keeps stock the way the server does: a ledger of
 * restocks and counts minus the pills of the doses linked to each medicine.
 */
class FakeMedicationRemote(var signedIn: String = ACCOUNT_A) : MedicationRemote {
    private val meds = LinkedHashMap<String, Medication>()
    val ledger = mutableMapOf<String, BigDecimal>()
    val doses = mutableListOf<Dose>()
    val symptoms = mutableListOf<Symptom>()
    val symptomNames = mutableListOf<SymptomName>()
    /** Thrown, in order, by the next side-effect writes only (dose calls are unaffected). */
    val symptomFailures = ArrayDeque<Exception>()
    /** Applied after the next side effect is stored: the server has it, the device never heard. */
    var loseNextSymptomResponse: Exception? = null
    /** Thrown by every symptom-name read while set. */
    var namesFailure: Exception? = null
    /** Thrown by every day read while set. */
    var dayFailure: Exception? = null
    /** Whether the day has state answers (they are not modelled further). */
    var entryDays = mutableSetOf<LocalDate>()
    /** Symptom write bodies in order, as the server would receive them. */
    val symptomPayloads = mutableListOf<SymptomPayload>()
    /** Thrown, in order, by the next calls of any kind. */
    val failures = ArrayDeque<Exception>()
    /** Applied after the next write is stored, simulating an answer lost on the way back. */
    var loseNextResponse: Exception? = null
    /** Thrown by every medicine-list read while set (the day's doses still load). */
    var listFailure: Exception? = null
    val calls = mutableListOf<String>()
    var today: LocalDate = LocalDate.parse("2026-12-03")
    var timezone = "Asia/Shanghai"
    private var sequence = 100

    private fun nextId() = recordId(++sequence)

    private fun zone() = ZoneId.of(timezone)

    private fun check(accountKey: String, call: String) {
        if (accountKey != signedIn) throw OwnerAccountMismatchException()
        calls += call
        failures.removeFirstOrNull()?.let { throw it }
    }

    private fun lose() {
        loseNextResponse?.let {
            loseNextResponse = null
            throw it
        }
    }

    fun add(med: Medication, stockPills: BigDecimal? = null) {
        meds[med.id] = med.copy(stock = null)
        if (stockPills != null) ledger[med.id] = stockPills
    }

    fun view(id: String): Medication {
        val med = meds[id] ?: throw CompanionApiException.NotFound(message = "记录不存在")
        val linked = doses.filter { it.medicationId == id }
        val stock = ledger[id]?.let { total ->
            val pills = total - linked.mapNotNull { it.pills }.fold(BigDecimal.ZERO, BigDecimal::add)
            val box = med.pillsPerBox
            val boxes = if (box != null && pills.signum() >= 0) pills.divideToIntegralValue(BigDecimal(box)).toInt() else null
            MedicationStock(
                pills = pills,
                boxes = boxes,
                loosePills = boxes?.let { pills - BigDecimal(it * box!!) },
                avgDailyPills = null,
                avgDays = null,
                avgTotalPills = null,
                avgFrom = null,
                avgTo = null,
                recentDays = emptyList(),
                daysLeft = null,
            )
        }
        return med.copy(
            stock = stock,
            doseCount = linked.size,
            lastTakenAt = linked.maxByOrNull { it.takenAt.toInstant() }?.takenAt,
        )
    }

    override suspend fun listMedications(accountKey: String): List<Medication> {
        check(accountKey, "list")
        listFailure?.let { throw it }
        return meds.keys.map(::view)
    }

    private fun taken(name: String, except: String? = null) =
        meds.values.any { it.id != except && it.name.equals(name, ignoreCase = true) }

    override suspend fun createMedication(accountKey: String, payload: MedicationPayload): Medication {
        check(accountKey, "create")
        if (taken(payload.name)) throw conflict("MEDICATION_EXISTS")
        val id = nextId()
        meds[id] = medication(
            id = id,
            name = payload.name,
            countUnit = payload.countUnit,
            pillsPerBox = payload.pillsPerBox,
            defaultPills = payload.defaultPills,
            strength = payload.strengthAmount,
            strengthUnit = payload.strengthUnit,
            regimen = payload.regimen,
            sideEffects = payload.sideEffects,
        )
        lose()
        return view(id)
    }

    override suspend fun updateMedication(accountKey: String, id: String, patch: MedicationPatch): Medication {
        check(accountKey, "update")
        val med = meds[id] ?: throw CompanionApiException.NotFound(message = "记录不存在")
        if (patch.name != null && taken(patch.name, except = id)) throw conflict("MEDICATION_EXISTS")
        meds[id] = med.copy(
            name = patch.name ?: med.name,
            countUnit = patch.countUnit ?: med.countUnit,
            pillsPerBox = if (patch.pillsPerBox != null) patch.pillsPerBox.value else med.pillsPerBox,
            strengthAmount = if (patch.strength != null) patch.strength.value?.first else med.strengthAmount,
            strengthUnit = if (patch.strength != null) patch.strength.value?.second else med.strengthUnit,
            defaultPills = if (patch.defaultPills != null) patch.defaultPills.value else med.defaultPills,
            regimen = patch.regimen ?: med.regimen,
            sideEffects = patch.sideEffects ?: med.sideEffects,
        )
        return view(id)
    }

    override suspend fun deleteMedication(accountKey: String, id: String) {
        check(accountKey, "delete")
        meds.remove(id) ?: throw CompanionApiException.NotFound(message = "记录不存在")
        ledger.remove(id)
        doses.replaceAll { if (it.medicationId == id) it.copy(medicationId = null) else it }
    }

    override suspend fun changeStock(accountKey: String, id: String, action: StockAction, payload: StockPayload): Medication {
        check(accountKey, action.name.lowercase())
        val med = meds[id] ?: throw CompanionApiException.NotFound(message = "记录不存在")
        if (payload.boxes > 0 && med.pillsPerBox == null) {
            throw CompanionApiException.Validation("NO_BOX_SIZE", "先在药物里填写“每盒几颗”，才能按盒数计算")
        }
        val added = BigDecimal(payload.boxes * (med.pillsPerBox ?: 0)) + payload.pills
        when (action) {
            StockAction.RESTOCK -> ledger[id] = (ledger[id] ?: BigDecimal.ZERO) + added
            StockAction.COUNT -> {
                val takenPills = doses.filter { it.medicationId == id }.mapNotNull { it.pills }.fold(BigDecimal.ZERO, BigDecimal::add)
                ledger[id] = added + takenPills
            }
        }
        lose()
        return view(id)
    }

    override suspend fun getDoseDay(accountKey: String, day: LocalDate): WellbeingDay {
        check(accountKey, "day:$day")
        dayFailure?.let { throw it }
        return WellbeingDay(
            day,
            today,
            timezone,
            entry = if (day in entryDays) WellbeingEntry(day, emptyMap(), null, null, "x", "2026-12-03T00:00:00Z") else null,
            doses = doses.filter { it.entryDate == day }.sortedBy { it.takenAt.toInstant() },
            symptoms = symptoms.filter { it.entryDate == day },
        )
    }

    override suspend fun createDose(accountKey: String, payload: DosePayload): Dose {
        check(accountKey, "dose")
        val med = payload.medicationId?.let { meds[it] ?: throw CompanionApiException.NotFound(message = "记录不存在") }
            ?: meds.values.firstOrNull { it.name.equals(payload.medicationName, ignoreCase = true) }
            ?: medication(id = nextId(), name = payload.medicationName, defaultPills = (payload.quantity as? DoseQuantity.Pills)?.pills)
                .also { meds[it.id] = it }
        val dose = Dose(
            id = nextId(),
            entryDate = payload.takenAt.atZoneSameInstant(zone()).toLocalDate(),
            medicationName = med.name,
            medicationId = med.id,
            pills = (payload.quantity as? DoseQuantity.Pills)?.pills,
            doseAmount = (payload.quantity as? DoseQuantity.Amount)?.amount,
            doseUnit = (payload.quantity as? DoseQuantity.Amount)?.unit,
            takenAt = payload.takenAt,
            regimen = payload.regimen,
            note = payload.note,
        )
        doses += dose
        lose()
        return dose
    }

    override suspend fun batchDoses(accountKey: String, payload: BatchDosePayload): BatchDoseResult {
        check(accountKey, "batch")
        val med = meds[payload.medicationId] ?: throw CompanionApiException.NotFound(message = "记录不存在")
        val pills = payload.pills ?: med.defaultPills
            ?: throw CompanionApiException.Validation("NO_PILL_COUNT", "请填写每次几颗，或先在药物里设置“每次默认颗数”")
        var created = 0
        var existing = 0
        var future = 0
        var day = payload.startDate
        while (!day.isAfter(payload.endDate)) {
            for (time in payload.times) {
                val takenAt = ZonedDateTime.of(day, time, zone()).toOffsetDateTime()
                when {
                    day.isAfter(today) -> future++
                    doses.any { it.medicationId == med.id && it.takenAt.isEqual(takenAt) } -> existing++
                    else -> {
                        doses += Dose(nextId(), day, med.name, med.id, pills, null, null, takenAt, med.regimen, payload.note)
                        created++
                    }
                }
            }
            day = day.plusDays(1)
        }
        return BatchDoseResult(created, existing, future)
    }

    override suspend fun updateDose(accountKey: String, id: String, patch: DosePatch): Dose {
        check(accountKey, "update_dose")
        val index = doses.indexOfFirst { it.id == id }
        if (index < 0) throw CompanionApiException.NotFound(message = "记录不存在")
        val dose = doses[index]
        val quantity = patch.quantity
        val takenAt = patch.takenAt ?: dose.takenAt
        val updated = dose.copy(
            medicationName = patch.medicationName ?: dose.medicationName,
            medicationId = if (patch.medicationId != null) patch.medicationId.value else dose.medicationId,
            pills = if (quantity is DoseQuantity.Pills) quantity.pills else dose.pills,
            doseAmount = if (quantity is DoseQuantity.Amount) quantity.amount else dose.doseAmount,
            doseUnit = if (quantity is DoseQuantity.Amount) quantity.unit else dose.doseUnit,
            takenAt = takenAt,
            entryDate = takenAt.atZoneSameInstant(zone()).toLocalDate(),
            regimen = patch.regimen ?: dose.regimen,
            note = if (patch.note != null) patch.note.value else dose.note,
        )
        doses[index] = updated
        // A dose's side effects move with it to its new day.
        symptoms.replaceAll { if (it.doseId == id) it.copy(entryDate = updated.entryDate) else it }
        return updated
    }

    override suspend fun deleteDose(accountKey: String, id: String) {
        check(accountKey, "delete_dose")
        if (!doses.removeIf { it.id == id }) throw CompanionApiException.NotFound(message = "记录不存在")
        symptoms.removeIf { it.doseId == id }
    }

    fun symptom(id: Int, name: String, doseId: String?, day: LocalDate = today) =
        Symptom(recordId(id), day, doseId, name, null, null, null, null).also { symptoms += it }

    /** Name reads are counted apart from [calls]: they are optional and run alongside every load. */
    var namesCalls = 0

    override suspend fun listSymptomNames(accountKey: String): List<SymptomName> {
        if (accountKey != signedIn) throw OwnerAccountMismatchException()
        namesCalls++
        namesFailure?.let { throw it }
        return symptomNames.toList()
    }

    override suspend fun createSymptom(accountKey: String, payload: SymptomPayload): Symptom {
        check(accountKey, "symptom:${payload.symptom}")
        symptomFailures.removeFirstOrNull()?.let { throw it }
        symptomPayloads += payload
        val dose = doses.firstOrNull { it.id == payload.doseId } ?: throw CompanionApiException.NotFound(message = "记录不存在")
        if (dose.entryDate != payload.entryDate) throw CompanionApiException.Validation("SYMPTOM_DOSE_DAY", "副作用需记在对应服药的当天")
        val row = Symptom(nextId(), payload.entryDate, payload.doseId, payload.symptom, null, null, null, null)
        symptoms += row
        if (symptomNames.none { it.name.equals(payload.symptom, ignoreCase = true) }) {
            symptomNames += SymptomName(nextId(), payload.symptom, 0)
        }
        loseNextSymptomResponse?.let {
            loseNextSymptomResponse = null
            throw it
        }
        return row
    }

    override suspend fun deleteSymptom(accountKey: String, id: String) {
        check(accountKey, "delete_symptom")
        symptomFailures.removeFirstOrNull()?.let { throw it }
        if (!symptoms.removeIf { it.id == id }) throw CompanionApiException.NotFound(message = "记录不存在")
    }
}
