package com.tingchieh.runnote.wellbeing

import java.math.BigDecimal
import java.time.LocalDate

/** Allowed range options of `GET /api/v1/me/wellbeing/trends?days=...`. */
enum class WellbeingTrendRange(val days: Int, val label: String) {
    SEVEN(7, "近 7 天"),
    FOURTEEN(14, "近 14 天"),
    THIRTY(30, "近 30 天"),
    ;

    companion object {
        val VALID_DAYS: Set<Int> = entries.mapTo(mutableSetOf()) { it.days }
    }
}

/** Bounds of `Trends`, `TrendDay`, and `SymptomStat` (`backend/app/modules/wellbeing/schema.py`). */
object WellbeingTrendsLimits {
    val VALID_DAYS: Set<Int> = WellbeingTrendRange.VALID_DAYS
    const val AVG_SEVERITY_MIN = 0.0
    const val AVG_SEVERITY_MAX = 10.0
}

/** One account-local day in the trends series; missing answers stay null, never zero. */
data class TrendDay(
    val date: LocalDate,
    val ratings: Map<WellbeingRating, Int>,
    val sleepHours: BigDecimal?,
    val sleepWakeups: Int?,
    val doseCount: Int,
    val symptomCount: Int,
    val symptomMaxSeverity: Int?,
) {
    fun rating(rating: WellbeingRating): Int? = ratings[rating]
}

/** Summary of one recorded side-effect name within the requested range. */
data class SymptomStat(
    val symptom: String,
    val count: Int,
    val days: Int,
    val avgSeverity: Double?,
    val maxSeverity: Int?,
    val affectsDailyLifeCount: Int,
)

/** Private wellbeing trends response for the signed-in owner. */
data class WellbeingTrends(
    val days: Int,
    val start: LocalDate,
    val end: LocalDate,
    val timezone: String,
    val recordedDays: Int,
    val series: List<TrendDay>,
    val symptoms: List<SymptomStat>,
)
