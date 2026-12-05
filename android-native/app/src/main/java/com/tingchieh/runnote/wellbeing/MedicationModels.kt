package com.tingchieh.runnote.wellbeing

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime

/** `Regimen` of the server: a medicine taken on a schedule or only when needed. */
enum class Regimen(val wire: String, val label: String, val longLabel: String) {
    SCHEDULED("scheduled", "常规", "常规用药"),
    AS_NEEDED("as_needed", "按需", "按需用药"),
    ;

    companion object {
        fun fromWire(value: String): Regimen? = entries.firstOrNull { it.wire == value }
    }
}

/** Bounds of the medication, dose and stock bodies (backend/app/modules/wellbeing/schema.py). */
object MedicationLimits {
    /** Text lengths count code points, as Python's `len` does. */
    const val NAME_MAX = 80
    const val UNIT_MAX = 16
    const val COUNT_UNIT_MAX = 8
    const val SYMPTOM_MAX = 40
    const val SIDE_EFFECTS_MAX = 20
    const val NOTE_MAX = 500

    val PILLS_MAX: BigDecimal = BigDecimal(1000)
    const val PILLS_SCALE = 2
    val AMOUNT_MAX: BigDecimal = BigDecimal(100000)
    const val AMOUNT_SCALE = 3
    const val BOX_MIN = 1
    const val BOX_MAX = 10000

    /** Restock and stocktake: whole boxes plus loose pills. */
    const val STOCK_BOXES_MAX = 10000
    val STOCK_PILLS_MAX: BigDecimal = BigDecimal(100000)

    const val BATCH_TIMES_MAX = 6
    const val BATCH_RECORDS_MAX = 1000
    const val RANGE_DAYS_MAX = 366

    /** The journal has no entries before this day (`EARLIEST` in service.py). */
    val EARLIEST: LocalDate = LocalDate.of(2000, 1, 1)

    /** The same choices as the Web journal (`frontend/src/lib/api/wellbeing.ts`). */
    val COUNT_UNITS = listOf("颗", "片", "粒", "袋", "支", "滴")
    val COMMON_UNITS = listOf("mg", "μg", "g", "ml")
    val COMMON_SYMPTOMS = listOf("困倦、嗜睡", "头晕", "恶心", "头痛", "心悸", "出汗", "失眠", "食欲变化", "坐立不安")
    const val DEFAULT_COUNT_UNIT = "颗"
}

data class RecentDoseDay(val date: LocalDate, val pills: BigDecimal)

/**
 * `StockView`: the server's ledger (counts and restocks minus logged pills). The client only shows
 * it; it never computes stock itself.
 */
data class MedicationStock(
    val pills: BigDecimal,
    val boxes: Int?,
    val loosePills: BigDecimal?,
    val avgDailyPills: BigDecimal?,
    val avgDays: Int?,
    val avgTotalPills: BigDecimal?,
    val avgFrom: LocalDate?,
    val avgTo: LocalDate?,
    val recentDays: List<RecentDoseDay>,
    val daysLeft: BigDecimal?,
)

/** `MedicationView`. [lastTakenAt] is the server's instant. */
data class Medication(
    val id: String,
    val name: String,
    val countUnit: String,
    val pillsPerBox: Int?,
    val strengthAmount: BigDecimal?,
    val strengthUnit: String?,
    val defaultPills: BigDecimal?,
    val regimen: Regimen,
    val sideEffects: List<String>,
    val doseCount: Int,
    val lastTakenAt: OffsetDateTime?,
    val stock: MedicationStock?,
)

/** How much one dose was: a pill count (converted by the medicine's strength), or an amount and unit. */
sealed interface DoseQuantity {
    data class Pills(val pills: BigDecimal) : DoseQuantity
    data class Amount(val amount: BigDecimal, val unit: String) : DoseQuantity
}

/** `DoseView`. A pill dose may also carry the amount the server derived from the strength. */
data class Dose(
    val id: String,
    val entryDate: LocalDate,
    val medicationName: String,
    val medicationId: String?,
    val pills: BigDecimal?,
    val doseAmount: BigDecimal?,
    val doseUnit: String?,
    val takenAt: OffsetDateTime,
    val regimen: Regimen,
    val note: String?,
)

data class BatchDoseResult(val created: Int, val skippedExisting: Int, val skippedFuture: Int)

/** A validated `MedicationInput`. */
data class MedicationPayload(
    val name: String,
    val countUnit: String,
    val pillsPerBox: Int?,
    val strengthAmount: BigDecimal?,
    val strengthUnit: String?,
    val defaultPills: BigDecimal?,
    val regimen: Regimen,
    val sideEffects: List<String>,
)

/** A PATCH field that is sent: [value] null clears it. A field left out stays as it is. */
data class Change<out T>(val value: T)

/** `MedicationPatch`: only the fields that differ from the loaded medicine. */
data class MedicationPatch(
    val name: String? = null,
    val countUnit: String? = null,
    val pillsPerBox: Change<Int?>? = null,
    /** Amount and unit travel together: the server rejects one without the other. */
    val strength: Change<Pair<BigDecimal, String>?>? = null,
    val defaultPills: Change<BigDecimal?>? = null,
    val regimen: Regimen? = null,
    val sideEffects: List<String>? = null,
) {
    val isEmpty: Boolean
        get() = name == null && countUnit == null && pillsPerBox == null && strength == null &&
            defaultPills == null && regimen == null && sideEffects == null
}

/** A validated `DoseInput`; [takenAt] always carries its offset. */
data class DosePayload(
    val medicationName: String,
    val medicationId: String?,
    val quantity: DoseQuantity,
    val takenAt: OffsetDateTime,
    val regimen: Regimen,
    val note: String?,
)

/** `DosePatch`: only the fields that differ from the loaded dose. */
data class DosePatch(
    val medicationName: String? = null,
    val medicationId: Change<String?>? = null,
    val quantity: DoseQuantity? = null,
    val takenAt: OffsetDateTime? = null,
    val regimen: Regimen? = null,
    val note: Change<String?>? = null,
) {
    val isEmpty: Boolean
        get() = medicationName == null && medicationId == null && quantity == null && takenAt == null &&
            regimen == null && note == null
}

/** A validated `BatchDoseInput`: [times] distinct and sorted; [pills] null uses the medicine's usual count. */
data class BatchDosePayload(
    val medicationId: String,
    val pills: BigDecimal?,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val times: List<LocalTime>,
    val note: String?,
)

/** A validated `RestockInput` or `CountInput`. */
data class StockPayload(val boxes: Int, val pills: BigDecimal)

enum class StockAction { RESTOCK, COUNT }

/** Number formatting shared by the medication screens (Web `trim`, `pillsText`, `stockText`, `supplyText`). */
object MedicationText {
    fun number(value: BigDecimal, digits: Int = 3): String {
        val rounded = value.setScale(digits, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (rounded.signum() == 0) "0" else rounded.toPlainString()
    }

    fun pills(value: BigDecimal, unit: String): String = "${number(value, 2)} $unit"

    fun stock(med: Medication): String {
        val stock = med.stock ?: return "还没有记录库存"
        val unit = med.countUnit
        if (stock.pills.signum() <= 0) {
            return if (stock.pills.signum() == 0) {
                "已用完（0 $unit）"
            } else {
                "库存不足：记录的比盘点的多 ${number(stock.pills.negate(), 2)} $unit，请盘点"
            }
        }
        val total = pills(stock.pills, unit)
        return if (stock.boxes != null && stock.loosePills != null) {
            "${stock.boxes} 盒 ${number(stock.loosePills, 2)} $unit（共 $total）"
        } else {
            total
        }
    }

    /** How long the stock lasts at the server's own pace figure; arithmetic on the user's log, not advice. */
    fun supply(med: Medication, today: LocalDate?): String? {
        val stock = med.stock ?: return null
        val average = stock.avgDailyPills ?: return null
        if (stock.daysLeft != null && stock.daysLeft.signum() == 0) return null
        val basis = when {
            stock.avgDays != null && stock.avgDays < 7 && stock.avgDays == 1 -> when {
                today != null && stock.avgTo == today -> "今天已吃的 1 天"
                today != null && stock.avgTo != null && stock.avgTo.isBefore(today) -> "昨天 1 天"
                else -> "已吃的 1 天"
            }
            stock.avgDays != null && stock.avgDays < 7 -> "截至昨天已吃的 ${stock.avgDays} 天"
            else -> "截至昨天近 7 天"
        }
        val detail = if (stock.avgFrom != null && stock.avgTo != null && stock.avgTotalPills != null) {
            val range = if (stock.avgFrom == stock.avgTo) shortDay(stock.avgFrom) else "${shortDay(stock.avgFrom)}–${shortDay(stock.avgTo)}"
            "（$range，共 ${pills(stock.avgTotalPills, med.countUnit)}）"
        } else {
            ""
        }
        val left = number(stock.daysLeft ?: BigDecimal.ZERO, 1)
        return "按$basis${detail}平均每天 ${number(average, 2)} ${med.countUnit}，约可吃 $left 天"
    }

    /** Stock running out: none left, or a week or less at the current pace. */
    fun isLow(med: Medication): Boolean {
        val stock = med.stock ?: return false
        return stock.pills.signum() <= 0 || (stock.daysLeft != null && stock.daysLeft <= BigDecimal(7))
    }

    fun spec(med: Medication): String = listOfNotNull(
        med.pillsPerBox?.let { "每盒 $it ${med.countUnit}" },
        med.strengthAmount?.let { "每${med.countUnit} ${number(it)} ${med.strengthUnit}" },
        med.defaultPills?.let { "每次 ${pills(it, med.countUnit)}" },
    ).joinToString(" · ")

    /** "1.5 颗（18.75 mg）", "2 颗", or "10 mg" for an amount-only dose. */
    fun dose(dose: Dose, countUnit: String): String {
        val amount = if (dose.doseAmount != null && !dose.doseUnit.isNullOrEmpty()) "${number(dose.doseAmount)} ${dose.doseUnit}" else ""
        val pills = dose.pills
        if (pills != null) return if (amount.isNotEmpty()) "${number(pills, 2)} $countUnit（$amount）" else "${number(pills, 2)} $countUnit"
        return amount.ifEmpty { "—" }
    }

    fun shortDay(day: LocalDate): String = "${day.monthValue}/${day.dayOfMonth}"
}
