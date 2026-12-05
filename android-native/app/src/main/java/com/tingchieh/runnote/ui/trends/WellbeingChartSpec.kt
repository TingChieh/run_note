package com.tingchieh.runnote.ui.trends

import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max

enum class WellbeingTrendChartKind(val wire: String) {
    MOOD("mood"),
    ANXIETY("anxiety"),
    ENERGY_FOCUS("energy_focus"),
    FUNCTIONING("functioning"),
    SLEEP("sleep"),
}

data class ChartColumnSpec(
    val label: String,
    val format: (TrendDay) -> String,
)

data class ChartMetaSpec(
    val kind: WellbeingTrendChartKind,
    val title: String,
    val direction: String,
    val emptyMessage: String,
    val columns: List<ChartColumnSpec>,
)

object WellbeingChartSpec {
    private const val MISSING = CompanionFormatters.MISSING_VALUE

    private fun score(value: Int?): String = value?.toString() ?: MISSING

    val CHARTS: List<ChartMetaSpec> = listOf(
        ChartMetaSpec(
            kind = WellbeingTrendChartKind.MOOD,
            title = "开心程度",
            direction = "0–10，越高越开心（线向上＝更开心）",
            emptyMessage = "这段时间还没有开心程度评分",
            columns = listOf(ChartColumnSpec("开心程度") { score(it.rating(WellbeingRating.MOOD)) }),
        ),
        ChartMetaSpec(
            kind = WellbeingTrendChartKind.ANXIETY,
            title = "焦虑",
            direction = "0–10，越高越严重（线向上＝更焦虑）",
            emptyMessage = "这段时间还没有焦虑评分",
            columns = listOf(ChartColumnSpec("焦虑") { score(it.rating(WellbeingRating.ANXIETY)) }),
        ),
        ChartMetaSpec(
            kind = WellbeingTrendChartKind.ENERGY_FOCUS,
            title = "精力与注意力",
            direction = "0–10，越高越好（线向上＝精力或注意力更好）",
            emptyMessage = "这段时间还没有精力或注意力评分",
            columns = listOf(
                ChartColumnSpec("精力") { score(it.rating(WellbeingRating.ENERGY)) },
                ChartColumnSpec("注意力") { score(it.rating(WellbeingRating.FOCUS)) },
            ),
        ),
        ChartMetaSpec(
            kind = WellbeingTrendChartKind.FUNCTIONING,
            title = "日常功能",
            direction = "0–10，越高越好（线向上＝日常事务更能应对）",
            emptyMessage = "这段时间还没有日常功能评分",
            columns = listOf(ChartColumnSpec("日常功能") { score(it.rating(WellbeingRating.FUNCTIONING)) }),
        ),
        ChartMetaSpec(
            kind = WellbeingTrendChartKind.SLEEP,
            title = "睡眠",
            direction = "基线以上：睡眠时长（柱）与质量（虚线，0–10）；基线以下：夜间醒来次数，向下越长醒得越多",
            emptyMessage = "这段时间还没有睡眠记录",
            columns = listOf(
                ChartColumnSpec("睡眠时长") { formatSleepHours(it.sleepHours) },
                ChartColumnSpec("睡眠质量") { score(it.rating(WellbeingRating.SLEEP_QUALITY)) },
                ChartColumnSpec("夜间醒来") { it.sleepWakeups?.let { count -> "$count 次" } ?: MISSING },
            ),
        ),
    )

    private val BY_KIND = CHARTS.associateBy { it.kind }

    fun meta(kind: WellbeingTrendChartKind): ChartMetaSpec = BY_KIND.getValue(kind)

    fun recordedDays(kind: WellbeingTrendChartKind, series: List<TrendDay>): Int = when (kind) {
        WellbeingTrendChartKind.MOOD -> series.count { it.rating(WellbeingRating.MOOD) != null }
        WellbeingTrendChartKind.ANXIETY -> series.count { it.rating(WellbeingRating.ANXIETY) != null }
        WellbeingTrendChartKind.ENERGY_FOCUS ->
            series.count { it.rating(WellbeingRating.ENERGY) != null || it.rating(WellbeingRating.FOCUS) != null }
        WellbeingTrendChartKind.FUNCTIONING -> series.count { it.rating(WellbeingRating.FUNCTIONING) != null }
        WellbeingTrendChartKind.SLEEP -> series.count {
            it.sleepHours != null || it.rating(WellbeingRating.SLEEP_QUALITY) != null || it.sleepWakeups != null
        }
    }

    fun chartSummary(kind: WellbeingTrendChartKind, series: List<TrendDay>): String {
        val spec = meta(kind)
        val recorded = recordedDays(kind, series)
        return "${spec.title}，近 ${series.size} 天中有 $recorded 天有记录。${spec.direction}。下方提供完整数据表。"
    }

    fun formatTrendsSummary(trends: WellbeingTrends): String =
        "${trends.start} 至 ${trends.end}（${trends.timezone}）：${trends.days} 天中有 ${trends.recordedDays} 天填写了状态。"

    fun formatSleepHours(hours: BigDecimal?): String {
        if (hours == null) return MISSING
        val totalMinutes = hours.multiply(BigDecimal(60)).setScale(0, RoundingMode.HALF_UP).toInt()
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return when {
            h == 0 -> "$m 分"
            m == 0 -> "$h 小时"
            else -> "$h 小时 $m 分"
        }
    }

    fun formatSleepHoursShort(hours: BigDecimal): String {
        val stripped = hours.stripTrailingZeros()
        val plain = if (stripped.scale() < 0) stripped.setScale(0).toPlainString() else stripped.toPlainString()
        return "$plain h"
    }

    fun shortDate(date: LocalDate): String = "${date.monthValue}/${date.dayOfMonth}"

    fun fullDateLabel(date: LocalDate): String =
        "${date.year}年${date.monthValue}月${date.dayOfMonth}日 周${weekdayChar(date.dayOfWeek)}"

    fun weekdayChar(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }

    fun relativeDayLabel(date: LocalDate, endDate: LocalDate): String {
        val diff = ChronoUnit.DAYS.between(date, endDate)
        return when {
            diff <= 0 -> "今天"
            diff == 1L -> "昨天"
            else -> "$diff 天前"
        }
    }

    /** Monday = 0 .. Sunday = 6, matching Web's `(getUTCDay() + 6) % 7`. */
    fun mondayBasedLeadSlots(firstDate: LocalDate): Int = firstDate.dayOfWeek.value - 1

    fun sleepAxisTopHours(series: List<TrendDay>): Int {
        val maxHours = series.mapNotNull { it.sleepHours?.toDouble() }.maxOrNull() ?: 0.0
        return max(12, (ceil(maxHours / 6.0) * 6.0).toInt())
    }

    fun sleepWakeupsTop(series: List<TrendDay>): Int {
        val maxWake = series.mapNotNull { it.sleepWakeups }.maxOrNull() ?: 0
        return max(4, maxWake)
    }

    fun dayReadout(kind: WellbeingTrendChartKind, day: TrendDay): String {
        val spec = meta(kind)
        val values = spec.columns.joinToString(" · ") { "${it.label} ${it.format(day)}" }
        return "${shortDate(day.date)} · $values"
    }
}
