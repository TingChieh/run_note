package com.tingchieh.runnote.data

import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Presentation-only formatters mirroring frontend/src/lib/api/activities.ts
 * and frontend/src/lib/api/dashboard-format.ts.
 *
 * Client formatting never alters or recomputes authoritative backend metrics.
 */
object CompanionFormatters {
    const val MISSING_VALUE = "—"
    const val MISSING_VALUE_TALKBACK = "缺失或无法可靠计算"

    private val TIME_HM_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val TIME_HMS_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    private val MONTH_DAY_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MM.dd", Locale.ROOT)

    private fun oneDecimalFormatter(): DecimalFormat =
        DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.CHINA))

    // Always one decimal ("8.0", not "8") and half-up like the Web's Intl formatter, so both
    // platforms print the same figure and distances in a column line up.
    private fun fixedOneDecimalFormatter(): DecimalFormat =
        DecimalFormat("#,##0.0", DecimalFormatSymbols(Locale.CHINA)).apply { roundingMode = RoundingMode.HALF_UP }

    /** A measured or stored distance in metres as kilometres with exactly one decimal. */
    fun formatDistanceValue(metres: Double?): String {
        if (metres == null || !metres.isFinite() || metres < 0.0) return MISSING_VALUE
        val km = metres / 1000.0
        return fixedOneDecimalFormatter().format(km)
    }

    fun formatDistanceKm(metres: Double?): String {
        val value = formatDistanceValue(metres)
        return if (value == MISSING_VALUE) MISSING_VALUE else "$value km"
    }

    /** A goal the owner typed in kilometres: shown as typed, so 30 stays "30". */
    fun formatKilometresValue(km: Double?): String {
        if (km == null || !km.isFinite() || km < 0.0) return MISSING_VALUE
        return oneDecimalFormatter().format(km)
    }

    fun formatMonthDayZh(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

    fun formatWeekdayZh(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    fun formatWeekdayShortZh(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }

    fun formatTodaySubtitle(date: LocalDate): String =
        "${formatMonthDayZh(date)} ${formatWeekdayZh(date)}"

    fun formatDuration(seconds: Double?): String {
        if (seconds == null || !seconds.isFinite() || seconds < 0.0) return MISSING_VALUE
        val total = seconds.roundToLong()
        val hours = total / 3600L
        val minutes = (total / 60L) % 60L
        val secs = total % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, secs)
        } else {
            "%d:%02d".format(Locale.ROOT, minutes, secs)
        }
    }

    fun formatPaceValue(secondsPerKm: Double?): String =
        formatDuration(secondsPerKm)

    fun formatPace(secondsPerKm: Double?): String {
        val value = formatPaceValue(secondsPerKm)
        return if (value == MISSING_VALUE) MISSING_VALUE else "$value /km"
    }

    fun formatMarathonEquivalent(metres: Double): String {
        if (!metres.isFinite() || metres <= 0.0) return "0"
        val marathons = metres / 42_195.0
        return oneDecimalFormatter().format(marathons)
    }

    fun formatDurationCoverage(knownCount: Int, totalCount: Int): String =
        if (totalCount <= 0) "暂无记录" else "$knownCount/$totalCount 条有可靠耗时"

    fun parseLocalDate(isoDate: String): LocalDate? =
        runCatching { LocalDate.parse(isoDate.trim()) }.getOrNull()

    fun formatMonthDay(isoDate: String): String {
        val date = parseLocalDate(isoDate) ?: return MISSING_VALUE
        return MONTH_DAY_FORMATTER.format(date)
    }

    fun formatWeekdayZh(isoDate: String): String {
        val date = parseLocalDate(isoDate) ?: return ""
        return when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
    }

    fun formatDateWithWeekday(isoDate: String): String {
        val weekday = formatWeekdayZh(isoDate)
        return if (weekday.isEmpty()) isoDate else "$isoDate $weekday"
    }

    fun monthKey(isoDate: String): String {
        val date = parseLocalDate(isoDate) ?: return isoDate.take(7)
        return "%04d-%02d".format(Locale.ROOT, date.year, date.monthValue)
    }

    fun formatMonthHeader(yearMonthKey: String): String {
        val ym = runCatching { YearMonth.parse(yearMonthKey) }.getOrNull() ?: return yearMonthKey
        return "${ym.year} 年 ${ym.monthValue} 月"
    }

    fun formatMonthLabelShort(bucketStart: String): String {
        val date = parseLocalDate(bucketStart) ?: return bucketStart
        return "${date.monthValue}月"
    }

    fun formatStartTime(isoTimestamp: String?, timezoneId: String, includeSeconds: Boolean = false): String {
        if (isoTimestamp.isNullOrBlank()) return MISSING_VALUE
        val instant = parseInstant(isoTimestamp) ?: return MISSING_VALUE
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.systemDefault())
        val formatter = if (includeSeconds) TIME_HMS_FORMATTER else TIME_HM_FORMATTER
        return formatter.format(instant.atZone(zone))
    }

    fun formatTimeRange(startedAt: String?, endedAt: String?, timezoneId: String): String? {
        val start = formatStartTime(startedAt, timezoneId, includeSeconds = false)
        if (start == MISSING_VALUE) return null
        val end = formatStartTime(endedAt, timezoneId, includeSeconds = false)
        return if (end == MISSING_VALUE) "$start 开始" else "$start — $end"
    }

    fun formatSnapshotTimestamp(isoTimestamp: String?, zoneId: ZoneId = ZoneId.systemDefault()): String? {
        if (isoTimestamp.isNullOrBlank()) return null
        val instant = parseInstant(isoTimestamp) ?: return null
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
        return fmt.format(instant.atZone(zoneId))
    }

    private fun parseInstant(raw: String): Instant? =
        runCatching { OffsetDateTime.parse(raw.trim()).toInstant() }
            .recoverCatching { Instant.parse(raw.trim()) }
            .getOrNull()

    fun qualityLabel(quality: TemporalQuality): String = when (quality) {
        TemporalQuality.COMPLETE -> "时间完整"
        TemporalQuality.INCOMPLETE -> "时间不完整"
        TemporalQuality.INVALID -> "时间无效"
        TemporalQuality.MANUAL -> "手动补录日期"
    }

    fun visibilityLabel(visibility: ActivityVisibility): String = when (visibility) {
        ActivityVisibility.PRIVATE -> "私密"
        ActivityVisibility.UNLISTED -> "不公开列表"
        ActivityVisibility.PUBLIC -> "公开"
    }

    fun warningLabel(code: String): String = WARNING_LABELS[code] ?: code

    fun qualityDetailLabel(key: String): String = QUALITY_LABELS[key] ?: key

    fun qualityDetailValue(value: String): String = QUALITY_VALUE_LABELS[value] ?: value

    fun talkBackMetric(label: String, formattedValue: String, unit: String = ""): String {
        val spokenValue = if (formattedValue == MISSING_VALUE) {
            MISSING_VALUE_TALKBACK
        } else if (unit.isNotBlank()) {
            "$formattedValue $unit"
        } else {
            formattedValue
        }
        return "$label：$spokenValue"
    }

    private val WARNING_LABELS: Map<String, String> = mapOf(
        "MIFITNESS_CALORIES_INVALID" to "设备热量异常，已留空",
        "MIFITNESS_STEPS_INVALID" to "设备步数异常，已留空",
        "MIFITNESS_AVG_HRM_INVALID" to "平均心率异常，已留空",
        "MIFITNESS_MAX_HRM_INVALID" to "最高心率异常，已留空",
        "MIFITNESS_MIN_HRM_INVALID" to "最低心率异常，已留空",
        "MIFITNESS_AVG_CADENCE_INVALID" to "平均步频异常，已留空",
        "MIFITNESS_MAX_CADENCE_INVALID" to "最大步频异常，已留空",
        "MIFITNESS_VO2_MAX_INVALID" to "设备估计最大摄氧量异常，已留空",
        "MIFITNESS_TRAIN_LOAD_INVALID" to "小米训练负荷异常，已留空",
        "MIFITNESS_TRAIN_EFFECT_INVALID" to "小米有氧训练效果异常，已留空",
        "MIFITNESS_ANAEROBIC_TRAIN_EFFECT_INVALID" to "小米无氧训练效果异常，已留空",
        "MIFITNESS_HEART_RATE_INCONSISTENT" to "心率指标相互矛盾，已留空",
        "MIFITNESS_CADENCE_INCONSISTENT" to "步频指标相互矛盾，已留空",
        "MIFITNESS_TIMER_EXCEEDS_ELAPSED" to "设备用时超过经过时间，请核对来源",
        "MIFITNESS_AVG_STRIDE_UNIT_UNVERIFIED" to "设备步幅单位尚未核实",
        "MIFITNESS_RECOVER_TIME_UNIT_UNVERIFIED" to "设备恢复时间单位尚未核实",
        "TRACK_TIME_INVALID" to "轨迹时间顺序无效，设备汇总已单独保留",
        "TRACK_TIME_INCOMPLETE" to "轨迹时间不完整，设备汇总已单独保留",
        "LOCAL_TIME_INTERPRETED" to "已按所选时区的当地时间解释文件时间",
        "DEVICE_TIMER_EXCEEDS_ELAPSED" to "设备用时超过轨迹经过时间，请核对原记录",
        "INVALID_COORDINATE" to "已跳过无效坐标，并保留断点",
        "SPEED_CHECK_UNAVAILABLE" to "部分点缺少时间，无法完整检查速度",
        "ELEVATION_UNAVAILABLE" to "部分点缺少海拔",
        "TIME_GAP" to "相邻点时间间隔超过 300 秒，已分段",
        "SPEED_JUMP" to "相邻点速度超过 12 m/s，已分段",
        "EMPTY_SEGMENT" to "已跳过空轨迹段",
        "TIME_INVALID" to "时间顺序无效，用时与配速不可用",
        "TIME_INCOMPLETE" to "时间不完整，用时与配速不可用",
        "ZERO_DISTANCE" to "有效轨迹距离为零",
        "PACE_UNAVAILABLE" to "无法计算可靠的平均配速",
    )

    private val QUALITY_LABELS: Map<String, String> = mapOf(
        "time_interpretation" to "时间解释",
        "distance_source" to "距离来源",
        "duration_source" to "用时来源",
        "route_distance_m" to "轨迹计算距离（米）",
        "input_point_count" to "源轨迹点",
        "input_segment_count" to "源轨迹段",
        "empty_segment_count" to "空轨迹段",
        "invalid_coordinate_count" to "无效坐标点",
        "missing_time_count" to "缺失时间点",
        "missing_elevation_count" to "缺失海拔点",
        "deduplicated_point_count" to "去除的重复点",
        "time_reversal_count" to "时间倒序断点",
        "zero_time_movement_count" to "零时间移动断点",
        "time_gap_count" to "时间间隔断点",
        "speed_jump_count" to "异常速度断点",
        "valid_point_count" to "有效轨迹点",
        "derived_segment_count" to "有效轨迹段",
        "mode" to "记录模式",
        "recording_method" to "录入方式",
        "incline_pct" to "坡度（%）",
    )

    private val QUALITY_VALUE_LABELS: Map<String, String> = mapOf(
        "local" to "按所选时区当地时间",
        "absolute" to "遵守文件时区",
        "device" to "设备汇总",
        "route" to "轨迹计算",
        "track_timestamps" to "轨迹时间差",
        "treadmill" to "室内跑步机",
        "manual" to "手动记录",
        "timer" to "实时计时",
        "quick_log" to "跑后补录",
    )
}
