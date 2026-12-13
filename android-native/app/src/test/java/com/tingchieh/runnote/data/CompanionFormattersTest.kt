package com.tingchieh.runnote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompanionFormattersTest {

    @Test
    fun formatsDistanceDurationAndPaceMatchingWebRules() {
        assertEquals("10.2", CompanionFormatters.formatDistanceValue(10_200.0))
        assertEquals("10.2 km", CompanionFormatters.formatDistanceKm(10_200.0))
        // Always one decimal, as on the Web, so a column of distances lines up.
        assertEquals("5.0 km", CompanionFormatters.formatDistanceKm(5_000.0))
        assertEquals("8.0 km", CompanionFormatters.formatDistanceKm(8_040.0))
        assertEquals("1,234.5 km", CompanionFormatters.formatDistanceKm(1_234_500.0))
        assertEquals("0.0 km", CompanionFormatters.formatDistanceKm(0.0))
        // Goal targets are shown as typed.
        assertEquals("30", CompanionFormatters.formatKilometresValue(30.0))
        assertEquals("—", CompanionFormatters.formatDistanceKm(null))
        assertEquals("—", CompanionFormatters.formatDistanceKm(Double.NaN))

        assertEquals("30:00", CompanionFormatters.formatDuration(1_800.0))
        assertEquals("1:05:09", CompanionFormatters.formatDuration(3_909.0))
        assertEquals("0:45", CompanionFormatters.formatDuration(45.0))
        assertEquals("—", CompanionFormatters.formatDuration(null))

        assertEquals("5:51 /km", CompanionFormatters.formatPace(351.0))
        assertEquals("—", CompanionFormatters.formatPace(null))
    }

    @Test
    fun formatsDatesWeekdaysMonthHeadersAndTimeRanges() {
        assertEquals("10.13", CompanionFormatters.formatMonthDay("2026-10-13"))
        assertEquals("周二", CompanionFormatters.formatWeekdayZh("2026-10-13"))
        assertEquals("2026-10-13 周二", CompanionFormatters.formatDateWithWeekday("2026-10-13"))
        assertEquals("2026-10", CompanionFormatters.monthKey("2026-10-13"))
        assertEquals("2026 年 10 月", CompanionFormatters.formatMonthHeader("2026-10"))
        assertEquals("10月", CompanionFormatters.formatMonthLabelShort("2026-10-01"))

        assertEquals(
            "08:00 — 08:30",
            CompanionFormatters.formatTimeRange(
                startedAt = "2026-10-13T00:00:00Z",
                endedAt = "2026-10-13T00:30:00Z",
                timezoneId = "Asia/Shanghai",
            ),
        )
        assertNull(CompanionFormatters.formatTimeRange(null, null, "Asia/Shanghai"))
    }

    @Test
    fun formatsTalkBackMissingValuesAndLabels() {
        assertEquals(
            "平均配速：缺失或无法可靠计算",
            CompanionFormatters.talkBackMetric("平均配速", CompanionFormatters.MISSING_VALUE, "/km"),
        )
        assertEquals(
            "距离：5.1 公里",
            CompanionFormatters.talkBackMetric("距离", "5.1", "公里"),
        )
        assertEquals("时间不完整", CompanionFormatters.qualityLabel(TemporalQuality.INCOMPLETE))
        assertEquals("手动补录日期", CompanionFormatters.qualityLabel(TemporalQuality.MANUAL))
        assertEquals("私密", CompanionFormatters.visibilityLabel(ActivityVisibility.PRIVATE))
        assertEquals("2/3 条有可靠耗时", CompanionFormatters.formatDurationCoverage(2, 3))
        assertEquals("相邻点时间间隔超过 300 秒，已分段", CompanionFormatters.warningLabel("TIME_GAP"))
    }
}
