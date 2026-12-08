package com.tingchieh.runnote.wellbeing

import java.math.BigDecimal
import java.math.RoundingMode

enum class WellbeingField { RATINGS, SLEEP_HOURS, SLEEP_WAKEUPS, NOTE, FORM }

sealed interface WellbeingValidationResult {
    data class Valid(val payload: WellbeingPayload) : WellbeingValidationResult
    data class Invalid(val errors: Map<WellbeingField, String>) : WellbeingValidationResult
}

/**
 * Mirrors `EntryInput` so a save the server would reject is caught before it leaves the device:
 * ratings and wake-ups 0–10, sleep 0–24 h with at most two decimals, a note of at most 2000
 * characters without control characters, and at least one answer.
 */
object WellbeingValidation {

    // Same set as the server's _CONTROL: newlines and tabs stay valid in the note.
    private val CONTROL = Regex("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]")

    fun validate(form: WellbeingForm): WellbeingValidationResult {
        val errors = LinkedHashMap<WellbeingField, String>()
        if (form.ratings.values.any { it !in WellbeingLimits.RATING_MIN..WellbeingLimits.RATING_MAX }) {
            errors[WellbeingField.RATINGS] = "评分需在 0 到 10 之间"
        }
        val sleepHours = parseSleepHours(form.sleepHours)
        if (sleepHours is SleepHours.Invalid) errors[WellbeingField.SLEEP_HOURS] = sleepHours.message
        val wakeups = form.sleepWakeups
        if (wakeups != null && wakeups !in WellbeingLimits.WAKEUPS_MIN..WellbeingLimits.WAKEUPS_MAX) {
            errors[WellbeingField.SLEEP_WAKEUPS] = "夜间醒来次数需在 0 到 10 之间"
        }
        val note = form.note.trim()
        when {
            CONTROL.containsMatchIn(note) -> errors[WellbeingField.NOTE] = "备注包含不允许的控制字符"
            noteLength(note) > WellbeingLimits.NOTE_MAX ->
                errors[WellbeingField.NOTE] = "备注最多 ${WellbeingLimits.NOTE_MAX} 字（当前 ${noteLength(note)} 字）"
        }
        if (errors.isNotEmpty()) return WellbeingValidationResult.Invalid(errors)

        val payload = WellbeingPayload(
            ratings = form.ratings.toMap(),
            sleepHours = (sleepHours as? SleepHours.Value)?.hours,
            sleepWakeups = wakeups,
            note = note.ifEmpty { null },
        )
        if (payload.ratings.isEmpty() && payload.sleepHours == null && payload.sleepWakeups == null && payload.note == null) {
            return WellbeingValidationResult.Invalid(
                mapOf(WellbeingField.FORM to "请至少填写一项再保存；要清空这一天请使用“删除当天记录”"),
            )
        }
        return WellbeingValidationResult.Valid(payload)
    }

    /** What the hour / minute picker shows for stored text; null when blank or not a valid duration. */
    fun sleepMinutes(text: String): Int? = (parseSleepHours(text) as? SleepHours.Value)?.hours
        ?.multiply(MINUTES_PER_HOUR)?.setScale(0, RoundingMode.HALF_UP)?.toInt()

    /** The decimal hours submitted for a picked duration; two decimals round-trip every minute. */
    fun sleepHoursText(minutes: Int): String = BigDecimal(minutes)
        .divide(MINUTES_PER_HOUR, WellbeingLimits.SLEEP_HOURS_SCALE, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()

    private val MINUTES_PER_HOUR = BigDecimal(60)

    fun noteLength(note: String): Int = note.codePointCount(0, note.length)

    fun hasDisallowedControlChars(note: String): Boolean = CONTROL.containsMatchIn(note)

    private sealed interface SleepHours {
        data object Blank : SleepHours
        data class Value(val hours: BigDecimal) : SleepHours
        data class Invalid(val message: String) : SleepHours
    }

    private fun parseSleepHours(text: String): SleepHours {
        val trimmed = text.trim().replace('，', '.').replace('。', '.')
        if (trimmed.isEmpty()) return SleepHours.Blank
        // Plain decimals only: no exponent, sign or grouping, so "1e1" or "-0" never reach the server.
        if (!Regex("\\d{1,2}(\\.\\d*)?|\\.\\d+").matches(trimmed)) {
            return SleepHours.Invalid("睡眠时长请填写数字，例如 7.5")
        }
        val value = BigDecimal(trimmed).stripTrailingZeros()
        if (value < WellbeingLimits.SLEEP_HOURS_MIN || value > WellbeingLimits.SLEEP_HOURS_MAX) {
            return SleepHours.Invalid("睡眠时长需在 0 到 24 小时之间")
        }
        if (value.scale() > WellbeingLimits.SLEEP_HOURS_SCALE) {
            return SleepHours.Invalid("睡眠时长最多保留两位小数")
        }
        return SleepHours.Value(if (value.scale() < 0) value.setScale(0) else value)
    }
}
