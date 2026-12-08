package com.tingchieh.runnote.ui.activities

import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Month filter options for the Records (Activities) list.
 *
 * First-version Records filters intentionally support only category + month + pagination,
 * matching existing `GET /api/v1/activities` parameters (`category`, `activity_month`, `limit`, `offset`).
 */
sealed interface ActivitiesMonthFilter {
    data object All : ActivitiesMonthFilter
    data object CurrentMonth : ActivitiesMonthFilter
    data object LastMonth : ActivitiesMonthFilter
    data class Picked(val yearMonth: YearMonth) : ActivitiesMonthFilter
}

/**
 * Half-open `[startInclusive, endExclusive)` calendar date boundaries for a month.
 */
data class MonthDateRange(
    val startInclusive: LocalDate,
    val endExclusive: LocalDate,
)

object ActivitiesFilterSupport {
    const val MIN_YEAR: Int = 1900
    const val MAX_YEAR: Int = 2100

    fun resolveZone(timezoneId: String, fallback: ZoneId): ZoneId =
        runCatching { ZoneId.of(timezoneId.trim()) }.getOrDefault(fallback)

    fun currentYearMonth(clock: Clock, zone: ZoneId): YearMonth =
        YearMonth.from(clock.instant().atZone(zone).toLocalDate())

    fun resolveYearMonth(
        filter: ActivitiesMonthFilter,
        referenceMonth: YearMonth,
    ): YearMonth? = when (filter) {
        ActivitiesMonthFilter.All -> null
        ActivitiesMonthFilter.CurrentMonth -> referenceMonth
        ActivitiesMonthFilter.LastMonth -> referenceMonth.minusMonths(1)
        is ActivitiesMonthFilter.Picked -> filter.yearMonth
    }

    fun resolveYearMonth(
        filter: ActivitiesMonthFilter,
        clock: Clock,
        zone: ZoneId,
    ): YearMonth? = resolveYearMonth(filter, currentYearMonth(clock, zone))

    /** Always encodes with ASCII digits (`Locale.ROOT`) matching backend `activity_month` regex. */
    fun encodeActivityMonth(yearMonth: YearMonth?): String? {
        if (yearMonth == null) return null
        if (yearMonth.year !in MIN_YEAR..MAX_YEAR) return null
        return "%04d-%02d".format(Locale.ROOT, yearMonth.year, yearMonth.monthValue)
    }

    fun encodeActivityMonth(
        filter: ActivitiesMonthFilter,
        referenceMonth: YearMonth,
    ): String? = encodeActivityMonth(resolveYearMonth(filter, referenceMonth))

    fun encodeActivityMonth(
        filter: ActivitiesMonthFilter,
        clock: Clock,
        zone: ZoneId,
    ): String? = encodeActivityMonth(resolveYearMonth(filter, clock, zone))

    fun monthDateRange(yearMonth: YearMonth): MonthDateRange = MonthDateRange(
        startInclusive = yearMonth.atDay(1),
        endExclusive = yearMonth.plusMonths(1).atDay(1),
    )

    fun normalizeCategory(category: String?): String? =
        category?.trim()?.takeIf { it.isNotEmpty() }

    fun formatMonthLabel(yearMonth: YearMonth): String =
        "${yearMonth.year}年${yearMonth.monthValue}月"

    fun formatPickedChipLabel(filter: ActivitiesMonthFilter): String = when (filter) {
        is ActivitiesMonthFilter.Picked -> formatMonthLabel(filter.yearMonth)
        else -> "选择月份"
    }

    fun formatMonthSummaryLabel(
        filter: ActivitiesMonthFilter,
        referenceMonth: YearMonth,
    ): String? = when (filter) {
        ActivitiesMonthFilter.All -> null
        ActivitiesMonthFilter.CurrentMonth -> formatMonthLabel(referenceMonth)
        ActivitiesMonthFilter.LastMonth -> formatMonthLabel(referenceMonth.minusMonths(1))
        is ActivitiesMonthFilter.Picked -> formatMonthLabel(filter.yearMonth)
    }
}
