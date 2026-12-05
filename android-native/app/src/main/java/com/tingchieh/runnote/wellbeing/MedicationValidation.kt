package com.tingchieh.runnote.wellbeing

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Either the validated value, or one message per field. */
sealed interface FormCheck<out T, out F> {
    data class Valid<T>(val value: T) : FormCheck<T, Nothing>
    data class Invalid<F>(val errors: Map<F, String>) : FormCheck<Nothing, F>
}

enum class MedicationField { NAME, COUNT_UNIT, PILLS_PER_BOX, STRENGTH, DEFAULT_PILLS, SIDE_EFFECTS, INITIAL_STOCK }

/** The medicine editor as typed. [initialBoxes]/[initialLoose] are a first stocktake, only when adding. */
data class MedicationForm(
    val name: String = "",
    val countUnit: String = MedicationLimits.DEFAULT_COUNT_UNIT,
    val pillsPerBox: String = "",
    val strength: String = "",
    val strengthUnit: String = "mg",
    val defaultPills: String = "1",
    val regimen: Regimen = Regimen.SCHEDULED,
    val sideEffects: List<String> = emptyList(),
    val sideEffectText: String = "",
    val initialBoxes: String = "",
    val initialLoose: String = "",
) {
    val unit: String get() = countUnit.trim().ifEmpty { MedicationLimits.DEFAULT_COUNT_UNIT }

    companion object {
        fun of(med: Medication) = MedicationForm(
            name = med.name,
            countUnit = med.countUnit,
            pillsPerBox = med.pillsPerBox?.toString().orEmpty(),
            strength = med.strengthAmount?.let { MedicationText.number(it) }.orEmpty(),
            strengthUnit = med.strengthUnit ?: "mg",
            defaultPills = med.defaultPills?.let { MedicationText.number(it, 2) }.orEmpty(),
            regimen = med.regimen,
            sideEffects = med.sideEffects,
        )
    }
}

data class NewMedication(val payload: MedicationPayload, val initialStock: StockPayload?)

enum class DoseField { MEDICATION, QUANTITY, TIME, NOTE, EFFECTS }

enum class QuantityMode { PILLS, AMOUNT }

/**
 * The dose editor as typed. The dose belongs to the day on screen, so only its time of day is asked
 * for, read in the account's time zone.
 */
data class DoseForm(
    val medicationId: String? = null,
    val name: String = "",
    /** A name typed by hand instead of a listed medicine. */
    val custom: Boolean = false,
    val mode: QuantityMode = QuantityMode.PILLS,
    val pills: String = "",
    val amount: String = "",
    val amountUnit: String = "mg",
    val time: String = "",
    val regimen: Regimen = Regimen.SCHEDULED,
    val note: String = "",
    /** Side effects ticked for this dose, in the order they were ticked. */
    val effects: List<String> = emptyList(),
    /** "其他副作用": a name typed by hand, added to [effects] when the dose is saved. */
    val otherEffect: String = "",
)

enum class BatchField { DATES, TIMES, PILLS, NOTE }

data class BatchForm(
    val start: String,
    val end: String,
    val times: List<String> = listOf("08:00", "20:00"),
    val perDose: String = "",
    val note: String = "",
)

enum class StockField { BOXES, PILLS }

data class StockForm(val boxes: String = "", val pills: String = "")

/**
 * Mirrors the server's medication, dose, batch and stock schemas so a request it would refuse is
 * caught on the device: single-line names without control characters, the same length limits in
 * code points, the same numeric bounds and decimal places, aware times, ordered ranges and distinct
 * times. The server stays authoritative and its 4xx messages are shown as they come.
 */
object MedicationValidation {

    // The server's _CONTROL; names and units additionally refuse line breaks and tabs.
    private val CONTROL = Regex("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]")
    private val LINE_BREAK = Regex("[\\n\\r\\t]")

    // Plain decimals only: no sign, exponent or grouping, so "-1" or "1e3" never reach the server.
    private val DECIMAL = Regex("\\d+(\\.\\d*)?|\\.\\d+")
    private val INTEGER = Regex("\\d+")
    /**
     * `8:30`, `08:30`, `08：30`, `8.30`, or bare digits `830` / `0830`: a digits-only number pad has
     * no colon, so the separator is optional.
     */
    private val CLOCK_TEXT = Regex("(\\d{1,2})(?:[:：.．]?)(\\d{2})")
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun length(text: String): Int = text.codePointCount(0, text.length)

    private fun singleLineProblem(text: String): Boolean = CONTROL.containsMatchIn(text) || LINE_BREAK.containsMatchIn(text)

    private fun normalized(text: String) = text.trim().replace('，', '.').replace('。', '.')

    /** The number in [text], or null when it is not a plain non-negative decimal. */
    fun decimal(text: String): BigDecimal? {
        val trimmed = normalized(text)
        if (!DECIMAL.matches(trimmed)) return null
        val value = BigDecimal(trimmed).stripTrailingZeros()
        return if (value.scale() < 0) value.setScale(0) else value
    }

    private fun integer(text: String): Int? {
        val trimmed = text.trim()
        if (!INTEGER.matches(trimmed) || trimmed.length > 9) return null
        return trimmed.toInt()
    }

    /** A positive pill count with at most two decimals, up to 1000. */
    fun pills(text: String): BigDecimal? = decimal(text)?.takeIf {
        it.signum() > 0 && it <= MedicationLimits.PILLS_MAX && it.scale() <= MedicationLimits.PILLS_SCALE
    }

    fun clock(text: String): LocalTime? {
        val match = CLOCK_TEXT.matchEntire(text.trim()) ?: return null
        val hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].toInt()
        return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
    }

    fun clockText(time: LocalTime): String = CLOCK.format(time)

    private fun noteProblem(note: String): String? = when {
        CONTROL.containsMatchIn(note) -> "备注包含不允许的控制字符"
        length(note) > MedicationLimits.NOTE_MAX -> "备注最多 ${MedicationLimits.NOTE_MAX} 字（当前 ${length(note)} 字）"
        else -> null
    }

    // region Medicines

    /** Adds the typed side effect once (repeats in any case are ignored); returns the form or why not. */
    fun addSideEffect(form: MedicationForm, name: String = form.sideEffectText): Pair<MedicationForm, String?> {
        val text = name.trim()
        if (text.isEmpty()) return form.copy(sideEffectText = "") to null
        sideEffectProblem(text)?.let { return form to it }
        if (form.sideEffects.any { it.equals(text, ignoreCase = true) }) return form.copy(sideEffectText = "") to null
        if (form.sideEffects.size >= MedicationLimits.SIDE_EFFECTS_MAX) {
            return form to "每种药最多 ${MedicationLimits.SIDE_EFFECTS_MAX} 个副作用"
        }
        return form.copy(sideEffects = form.sideEffects + text, sideEffectText = "") to null
    }

    /** A name the server accepts as `Symptom`: 1–40 code points on one line, no control characters, no outer spaces. */
    fun isSymptomName(text: String): Boolean =
        text.isNotEmpty() && text == text.trim() && !singleLineProblem(text) && length(text) <= MedicationLimits.SYMPTOM_MAX

    private fun sideEffectProblem(text: String): String? = when {
        singleLineProblem(text) -> "副作用名称包含不允许的字符"
        length(text) > MedicationLimits.SYMPTOM_MAX -> "副作用名称最多 ${MedicationLimits.SYMPTOM_MAX} 字"
        else -> null
    }

    private fun payloadOf(form: MedicationForm, errors: MutableMap<MedicationField, String>): MedicationPayload? {
        val withPending = addSideEffect(form)
        withPending.second?.let { errors[MedicationField.SIDE_EFFECTS] = it }
        val effects = withPending.first.sideEffects

        val name = form.name.trim()
        when {
            name.isEmpty() -> errors[MedicationField.NAME] = "请填写药物名称"
            singleLineProblem(name) -> errors[MedicationField.NAME] = "药物名称包含不允许的字符"
            length(name) > MedicationLimits.NAME_MAX -> errors[MedicationField.NAME] = "药物名称最多 ${MedicationLimits.NAME_MAX} 字"
        }
        val countUnit = form.countUnit.trim()
        if (countUnit.isEmpty() || singleLineProblem(countUnit) || length(countUnit) > MedicationLimits.COUNT_UNIT_MAX) {
            errors[MedicationField.COUNT_UNIT] = "计量单位需为 1 到 ${MedicationLimits.COUNT_UNIT_MAX} 个字"
        }
        val box = if (form.pillsPerBox.isBlank()) null else integer(form.pillsPerBox)
        if (form.pillsPerBox.isNotBlank() && (box == null || box !in MedicationLimits.BOX_MIN..MedicationLimits.BOX_MAX)) {
            errors[MedicationField.PILLS_PER_BOX] = "每盒${form.unit}数需是 1 到 ${MedicationLimits.BOX_MAX} 的整数"
        }
        var strength: BigDecimal? = null
        var strengthUnit: String? = null
        if (form.strength.isNotBlank()) {
            strength = decimal(form.strength)?.takeIf {
                it.signum() > 0 && it <= MedicationLimits.AMOUNT_MAX && it.scale() <= MedicationLimits.AMOUNT_SCALE
            }
            strengthUnit = form.strengthUnit.trim()
            if (strength == null || strengthUnit.isEmpty() || singleLineProblem(strengthUnit) || length(strengthUnit) > MedicationLimits.UNIT_MAX) {
                errors[MedicationField.STRENGTH] = "每${form.unit}规格需大于 0（最多 3 位小数），并填写单位（最多 ${MedicationLimits.UNIT_MAX} 字）"
            }
        }
        val usual = if (form.defaultPills.isBlank()) null else pills(form.defaultPills)
        if (form.defaultPills.isNotBlank() && usual == null) {
            errors[MedicationField.DEFAULT_PILLS] = "每次默认${form.unit}数需大于 0、不超过 1000，最多 2 位小数"
        }
        if (errors.isNotEmpty()) return null
        return MedicationPayload(
            name = name,
            countUnit = countUnit,
            pillsPerBox = box,
            strengthAmount = strength,
            strengthUnit = strengthUnit.takeIf { strength != null },
            defaultPills = usual,
            regimen = form.regimen,
            sideEffects = effects,
        )
    }

    fun validateNew(form: MedicationForm): FormCheck<NewMedication, MedicationField> {
        val errors = LinkedHashMap<MedicationField, String>()
        val payload = payloadOf(form, errors)
        val stock = stockOf(
            StockForm(form.initialBoxes, form.initialLoose),
            StockAction.COUNT,
            pillsPerBox = if (form.pillsPerBox.isBlank()) null else integer(form.pillsPerBox),
            unit = form.unit,
            boxHint = "按盒数填写库存，需要先填“每盒几${form.unit}”",
        )
        if (stock is FormCheck.Invalid) errors[MedicationField.INITIAL_STOCK] = stock.errors.values.first()
        if (payload == null || errors.isNotEmpty()) return FormCheck.Invalid(errors)
        val initial = (stock as FormCheck.Valid).value.takeIf { it.boxes > 0 || it.pills.signum() > 0 }
        return FormCheck.Valid(NewMedication(payload, initial))
    }

    /** Only what differs from [original]; an empty patch means nothing to save. */
    fun validateEdit(form: MedicationForm, original: Medication): FormCheck<MedicationPatch, MedicationField> {
        val errors = LinkedHashMap<MedicationField, String>()
        val payload = payloadOf(form, errors) ?: return FormCheck.Invalid(errors)
        val strength = payload.strengthAmount?.let { it to payload.strengthUnit.orEmpty() }
        val strengthSame = (strength == null && original.strengthAmount == null) ||
            (strength != null && original.strengthAmount != null && strength.first.compareTo(original.strengthAmount) == 0 && strength.second == original.strengthUnit)
        return FormCheck.Valid(
            MedicationPatch(
                name = payload.name.takeIf { it != original.name },
                countUnit = payload.countUnit.takeIf { it != original.countUnit },
                pillsPerBox = Change(payload.pillsPerBox).takeIf { payload.pillsPerBox != original.pillsPerBox },
                strength = Change(strength).takeIf { !strengthSame },
                defaultPills = Change(payload.defaultPills).takeIf { !sameNumber(payload.defaultPills, original.defaultPills) },
                regimen = payload.regimen.takeIf { it != original.regimen },
                sideEffects = payload.sideEffects.takeIf { it != original.sideEffects },
            ),
        )
    }

    // endregion

    // region Stock

    fun validateStock(form: StockForm, action: StockAction, med: Medication): FormCheck<StockPayload, StockField> =
        stockOf(form, action, med.pillsPerBox, med.countUnit, "按盒数计算需要先在“编辑”里填写每盒几${med.countUnit}")

    private fun stockOf(
        form: StockForm,
        action: StockAction,
        pillsPerBox: Int?,
        unit: String,
        boxHint: String,
    ): FormCheck<StockPayload, StockField> {
        val errors = LinkedHashMap<StockField, String>()
        val boxes = if (form.boxes.isBlank()) 0 else integer(form.boxes)
        if (boxes == null || boxes > MedicationLimits.STOCK_BOXES_MAX) {
            errors[StockField.BOXES] = "盒数请填写 0 到 ${MedicationLimits.STOCK_BOXES_MAX} 的整数"
        } else if (boxes > 0 && pillsPerBox == null) {
            errors[StockField.BOXES] = boxHint
        }
        val pills = if (form.pills.isBlank()) BigDecimal.ZERO else decimal(form.pills)
        if (pills == null || pills > MedicationLimits.STOCK_PILLS_MAX || pills.scale() > MedicationLimits.PILLS_SCALE) {
            errors[StockField.PILLS] = "${unit}数请填写 0 到 100000 的数字，最多 2 位小数"
        }
        if (errors.isNotEmpty()) return FormCheck.Invalid(errors)
        if (action == StockAction.RESTOCK && boxes == 0 && pills!!.signum() == 0) {
            return FormCheck.Invalid(mapOf(StockField.PILLS to "请填写补了几盒或几$unit"))
        }
        return FormCheck.Valid(StockPayload(boxes!!, pills!!))
    }

    // endregion

    // region Doses

    /** The validated new dose for [day], in [zone]; a time later than [now] is refused. */
    fun validateNewDose(form: DoseForm, day: LocalDate, zone: ZoneId, now: Instant, unit: String): FormCheck<DosePayload, DoseField> {
        val errors = LinkedHashMap<DoseField, String>()
        val name = form.name.trim()
        when {
            name.isEmpty() -> errors[DoseField.MEDICATION] = "请选择药物或填写药物名称"
            singleLineProblem(name) -> errors[DoseField.MEDICATION] = "药物名称包含不允许的字符"
            length(name) > MedicationLimits.NAME_MAX -> errors[DoseField.MEDICATION] = "药物名称最多 ${MedicationLimits.NAME_MAX} 字"
        }
        val quantity = quantityOf(form, unit, errors)
        val takenAt = takenAtOf(form.time, day, zone, now, errors)
        val note = form.note.trim()
        noteProblem(note)?.let { errors[DoseField.NOTE] = it }
        if (errors.isNotEmpty() || quantity == null || takenAt == null) return FormCheck.Invalid(errors)
        return FormCheck.Valid(
            DosePayload(
                medicationName = name,
                medicationId = form.medicationId.takeIf { !form.custom },
                quantity = quantity,
                takenAt = takenAt.toOffsetDateTime(),
                regimen = form.regimen,
                note = note.ifEmpty { null },
            ),
        )
    }

    /** Only what differs from [original]. The time is compared as shown (minutes), so seconds are never rewritten. */
    fun validateDoseEdit(
        form: DoseForm,
        original: Dose,
        zone: ZoneId,
        now: Instant,
        unit: String,
    ): FormCheck<DosePatch, DoseField> {
        val shown = original.takenAt.atZoneSameInstant(zone)
        val timeSame = clock(form.time)?.let(::clockText) == clockText(shown.toLocalTime())
        // An unchanged time stays valid even if it was saved a little ahead (within the server's clock skew).
        val effectiveNow = if (timeSame && original.takenAt.toInstant().isAfter(now)) original.takenAt.toInstant() else now
        val payload = when (val check = validateNewDose(form, shown.toLocalDate(), zone, effectiveNow, unit)) {
            is FormCheck.Invalid -> return check
            is FormCheck.Valid -> check.value
        }
        val quantity = when (val q = payload.quantity) {
            is DoseQuantity.Pills -> q.takeIf { original.pills == null || original.pills.compareTo(q.pills) != 0 }
            is DoseQuantity.Amount -> q.takeIf {
                original.pills != null || original.doseAmount == null || original.doseAmount.compareTo(q.amount) != 0 || original.doseUnit != q.unit
            }
        }
        return FormCheck.Valid(
            DosePatch(
                medicationName = payload.medicationName.takeIf { it != original.medicationName },
                medicationId = Change(payload.medicationId).takeIf { payload.medicationId != original.medicationId },
                quantity = quantity,
                takenAt = payload.takenAt.takeIf { !timeSame },
                regimen = payload.regimen.takeIf { it != original.regimen },
                note = Change(payload.note).takeIf { payload.note != original.note },
            ),
        )
    }

    /**
     * The side effects this dose should carry: the ticked ones plus the typed "其他副作用" (trimmed),
     * unless it is already ticked in any case. A typed name that is too long or not one line is refused
     * and nothing is saved.
     */
    fun validateEffects(form: DoseForm): FormCheck<List<String>, DoseField> {
        val other = form.otherEffect.trim()
        if (other.isNotEmpty()) {
            sideEffectProblem(other)?.let { return FormCheck.Invalid(mapOf(DoseField.EFFECTS to it)) }
        }
        val names = if (other.isEmpty() || form.effects.any { it.equals(other, ignoreCase = true) }) form.effects else form.effects + other
        return FormCheck.Valid(SideEffects.distinct(names))
    }

    /** Moves the typed "其他副作用" into the ticked list (keyboard "done"); returns the form or why not. */
    fun addOtherEffect(form: DoseForm): Pair<DoseForm, String?> = when (val check = validateEffects(form)) {
        is FormCheck.Invalid -> form to check.errors.getValue(DoseField.EFFECTS)
        is FormCheck.Valid -> form.copy(effects = check.value, otherEffect = "") to null
    }

    private fun quantityOf(form: DoseForm, unit: String, errors: MutableMap<DoseField, String>): DoseQuantity? = when (form.mode) {
        QuantityMode.PILLS -> pills(form.pills)?.let { DoseQuantity.Pills(it) } ?: run {
            errors[DoseField.QUANTITY] = "请填写吃了几$unit（大于 0、不超过 1000，最多 2 位小数，半${unit}填 0.5）"
            null
        }
        QuantityMode.AMOUNT -> {
            val amount = decimal(form.amount)?.takeIf {
                it.signum() > 0 && it <= MedicationLimits.AMOUNT_MAX && it.scale() <= MedicationLimits.AMOUNT_SCALE
            }
            val doseUnit = form.amountUnit.trim()
            when {
                amount == null -> {
                    errors[DoseField.QUANTITY] = "剂量需大于 0、不超过 100000，最多 3 位小数"
                    null
                }
                doseUnit.isEmpty() || singleLineProblem(doseUnit) || length(doseUnit) > MedicationLimits.UNIT_MAX -> {
                    errors[DoseField.QUANTITY] = "请填写剂量单位（最多 ${MedicationLimits.UNIT_MAX} 字）"
                    null
                }
                else -> DoseQuantity.Amount(amount, doseUnit)
            }
        }
    }

    private fun takenAtOf(text: String, day: LocalDate, zone: ZoneId, now: Instant, errors: MutableMap<DoseField, String>): ZonedDateTime? {
        val time = clock(text)
        if (time == null) {
            errors[DoseField.TIME] = "请按 HH:mm 填写服药时间，例如 08:30 或 0830"
            return null
        }
        if (day.isBefore(MedicationLimits.EARLIEST)) {
            errors[DoseField.TIME] = "日期过早，请重新选择"
            return null
        }
        val takenAt = ZonedDateTime.of(day, time, zone)
        if (takenAt.toInstant().isAfter(now)) {
            errors[DoseField.TIME] = "服药时间不能晚于现在"
            return null
        }
        return takenAt
    }

    // endregion

    // region Batch

    /** Days and records the batch would cover, or null while the dates are not a valid range. */
    fun preview(form: BatchForm): Pair<Long, Int>? {
        val start = date(form.start) ?: return null
        val end = date(form.end) ?: return null
        if (end.isBefore(start)) return null
        return ChronoUnit.DAYS.between(start, end) + 1 to form.times.size
    }

    private fun date(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim()) }.getOrNull()

    fun validateBatch(form: BatchForm, med: Medication, today: LocalDate): FormCheck<BatchDosePayload, BatchField> {
        val errors = LinkedHashMap<BatchField, String>()
        val start = date(form.start)
        val end = date(form.end)
        when {
            start == null || end == null -> errors[BatchField.DATES] = "请按 YYYY-MM-DD 填写开始和结束日期"
            end.isBefore(start) -> errors[BatchField.DATES] = "结束日期不能早于开始日期"
            end.isAfter(today) -> errors[BatchField.DATES] = "结束日期不能晚于今天（$today）"
            start.isBefore(MedicationLimits.EARLIEST) -> errors[BatchField.DATES] = "日期过早，请重新选择"
            ChronoUnit.DAYS.between(start, end) + 1 > MedicationLimits.RANGE_DAYS_MAX ->
                errors[BatchField.DATES] = "日期范围最多 ${MedicationLimits.RANGE_DAYS_MAX} 天"
        }
        val times = form.times.map(::clock)
        when {
            times.isEmpty() -> errors[BatchField.TIMES] = "请至少填写一个时间点"
            times.size > MedicationLimits.BATCH_TIMES_MAX -> errors[BatchField.TIMES] = "最多 ${MedicationLimits.BATCH_TIMES_MAX} 个时间点"
            times.any { it == null } -> errors[BatchField.TIMES] = "时间点请按 HH:mm 填写，例如 08:00 或 0800"
            times.toSet().size != times.size -> errors[BatchField.TIMES] = "时间点不能重复"
        }
        if (start != null && end != null && BatchField.DATES !in errors && BatchField.TIMES !in errors) {
            val total = (ChronoUnit.DAYS.between(start, end) + 1) * times.size
            if (total > MedicationLimits.BATCH_RECORDS_MAX) {
                errors[BatchField.DATES] = "一次最多补录 ${MedicationLimits.BATCH_RECORDS_MAX} 条（当前 $total 条）"
            }
        }
        val perDose = if (form.perDose.isBlank()) null else pills(form.perDose)
        when {
            form.perDose.isBlank() && med.defaultPills == null -> errors[BatchField.PILLS] = "请填写每次几${med.countUnit}"
            form.perDose.isNotBlank() && perDose == null ->
                errors[BatchField.PILLS] = "每次${med.countUnit}数需大于 0、不超过 1000，最多 2 位小数"
        }
        val note = form.note.trim()
        noteProblem(note)?.let { errors[BatchField.NOTE] = it }
        if (errors.isNotEmpty()) return FormCheck.Invalid(errors)
        return FormCheck.Valid(
            BatchDosePayload(
                medicationId = med.id,
                pills = perDose,
                startDate = start!!,
                endDate = end!!,
                times = times.filterNotNull().sorted(),
                note = note.ifEmpty { null },
            ),
        )
    }

    // endregion

    private fun sameNumber(a: BigDecimal?, b: BigDecimal?): Boolean =
        if (a == null || b == null) a == b else a.compareTo(b) == 0
}
