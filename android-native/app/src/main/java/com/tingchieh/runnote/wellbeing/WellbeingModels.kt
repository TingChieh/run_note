package com.tingchieh.runnote.wellbeing

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.LocalDate

/** The five daily ratings plus sleep quality, in the Web journal's order and wording. */
enum class WellbeingRating(val wire: String, val label: String, val low: String, val high: String) {
    MOOD("mood", "开心程度", "很不开心", "非常开心"),
    ANXIETY("anxiety", "焦虑", "没有焦虑", "极度焦虑"),
    ENERGY("energy", "精力", "几乎没有", "精力充沛"),
    FOCUS("focus", "注意力", "难以集中", "很容易集中"),
    FUNCTIONING("functioning", "日常功能", "几乎无法应对日常事务", "日常事务都能应对"),
    SLEEP_QUALITY("sleep_quality", "睡眠质量", "很差", "很好"),
    ;

    companion object {
        fun fromWire(value: String): WellbeingRating? = entries.firstOrNull { it.wire == value }
    }
}

/** Server bounds of `EntryInput` (backend/app/modules/wellbeing/schema.py). */
object WellbeingLimits {
    const val RATING_MIN = 0
    const val RATING_MAX = 10
    const val WAKEUPS_MIN = 0
    const val WAKEUPS_MAX = 10
    val SLEEP_HOURS_MIN: BigDecimal = BigDecimal.ZERO
    val SLEEP_HOURS_MAX: BigDecimal = BigDecimal(24)
    const val SLEEP_HOURS_SCALE = 2

    /** Counted in code points, as Python's `len` does. */
    const val NOTE_MAX = 2000
}

/**
 * What the form holds: exactly what the owner typed, so a restored draft looks the same. Sleep
 * hours stay text until [WellbeingValidation] turns them into a number.
 */
@Serializable
data class WellbeingForm(
    val ratings: Map<WellbeingRating, Int> = emptyMap(),
    val sleepHours: String = "",
    val sleepWakeups: Int? = null,
    val note: String = "",
) {
    fun rating(rating: WellbeingRating): Int? = ratings[rating]

    fun withRating(rating: WellbeingRating, value: Int?): WellbeingForm =
        copy(ratings = if (value == null) ratings - rating else ratings + (rating to value))

    val isBlank: Boolean
        get() = ratings.isEmpty() && sleepHours.isBlank() && sleepWakeups == null && note.isBlank()
}

/** One validated `PUT /days/{day}/entry` body (without the write guard). */
data class WellbeingPayload(
    val ratings: Map<WellbeingRating, Int>,
    val sleepHours: BigDecimal?,
    val sleepWakeups: Int?,
    val note: String?,
)

/** `EntryView`: the saved state of one day. [updatedAt] is kept verbatim for the write guard. */
data class WellbeingEntry(
    val date: LocalDate,
    val ratings: Map<WellbeingRating, Int>,
    val sleepHours: BigDecimal?,
    val sleepWakeups: Int?,
    val note: String?,
    val updatedAt: String,
) {
    fun toForm(): WellbeingForm = WellbeingForm(
        ratings = ratings,
        sleepHours = sleepHours?.stripTrailingZeros()?.toPlainString().orEmpty(),
        sleepWakeups = sleepWakeups,
        note = note.orEmpty(),
    )

    /** Whether saving [payload] would leave the server row unchanged. */
    fun matches(payload: WellbeingPayload): Boolean =
        ratings == payload.ratings &&
            sameNumber(sleepHours, payload.sleepHours) &&
            sleepWakeups == payload.sleepWakeups &&
            note == payload.note

    private fun sameNumber(a: BigDecimal?, b: BigDecimal?): Boolean =
        if (a == null || b == null) a == b else a.compareTo(b) == 0
}

/** `DayView`: the day's answers, doses and side effects. */
data class WellbeingDay(
    val date: LocalDate,
    val today: LocalDate,
    val timezone: String,
    val entry: WellbeingEntry?,
    /** The day's doses in time order (account-local day). */
    val doses: List<Dose> = emptyList(),
    /** The day's side effects in the server's order; each names its dose, or none for old data. */
    val symptoms: List<Symptom> = emptyList(),
)

/**
 * The version the editor started from, sent as `based_on` so a save never silently replaces a
 * newer one from another device: [EmptyDay] sends `null`, [Version] the loaded `updated_at`.
 */
@Serializable
sealed interface WellbeingBase {
    @Serializable
    data object EmptyDay : WellbeingBase

    @Serializable
    data class Version(val updatedAt: String) : WellbeingBase
}

fun WellbeingEntry?.toBase(): WellbeingBase = this?.let { WellbeingBase.Version(it.updatedAt) } ?: WellbeingBase.EmptyDay
