package com.tingchieh.runnote.ui.report

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseChangeKind
import com.tingchieh.runnote.wellbeing.PrecedingDose
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.ReportCoverage
import com.tingchieh.runnote.wellbeing.ReportDoseChange
import com.tingchieh.runnote.wellbeing.ReportMedicationStat
import com.tingchieh.runnote.wellbeing.ReportNote
import com.tingchieh.runnote.wellbeing.ReportRatingStat
import com.tingchieh.runnote.wellbeing.ReportSleepStat
import com.tingchieh.runnote.wellbeing.ReportSymptomEvent
import com.tingchieh.runnote.wellbeing.ReportWeekStat
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportRangeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class WellbeingReportScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.parse("2026-12-03")
    private val start = today.minusDays(6)
    private val zone = ZoneId.of("Asia/Shanghai")

    private val screenState = mutableStateOf(baseState())
    private val screenActions = mutableStateOf(WellbeingReportActions())
    private var mounted = false

    private fun SemanticsNodeInteraction.assertShows(text: String) =
        assert(hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true)))

    private fun baseState(
        report: WellbeingReport? = sampleReport(),
        previousReport: WellbeingReport? = samplePreviousReport(),
        loading: Boolean = false,
    ) = WellbeingReportUiState(
        selectedMode = WellbeingReportRangeMode.SEVEN,
        today = today,
        zone = zone,
        customStartText = today.minusDays(29).toString(),
        customEndText = today.toString(),
        requestedStart = start,
        requestedEnd = today,
        loading = loading,
        report = report,
        previousReport = previousReport,
    )

    private fun sampleReport(empty: Boolean = false): WellbeingReport {
        val series = (0 until 7).map { i ->
            val d = start.plusDays(i.toLong())
            if (empty || i % 2 == 1) {
                TrendDay(d, emptyMap(), null, null, 0, 0, null)
            } else {
                TrendDay(
                    date = d,
                    ratings = mapOf(
                        WellbeingRating.MOOD to 6 + (i % 3),
                        WellbeingRating.ANXIETY to 2 + (i % 2),
                        WellbeingRating.ENERGY to 7,
                        WellbeingRating.FOCUS to 6,
                        WellbeingRating.SLEEP_QUALITY to 8,
                    ),
                    sleepHours = BigDecimal("7.50"),
                    sleepWakeups = if (i == 0) 0 else 1,
                    doseCount = if (i == 0) 2 else 1,
                    symptomCount = if (i == 2) 1 else 0,
                    symptomMaxSeverity = if (i == 2) 4 else null,
                )
            }
        }
        val ratings = if (empty) {
            WellbeingRating.entries.map { ReportRatingStat(it, 0, null, null, null, null, null) }
        } else {
            listOf(
                ReportRatingStat(WellbeingRating.MOOD, 4, 7.0, 6, 8, 6, 6),
                ReportRatingStat(WellbeingRating.ANXIETY, 4, 2.5, 2, 3, 2, 2),
                ReportRatingStat(WellbeingRating.ENERGY, 4, 7.0, 7, 7, 7, 7),
                ReportRatingStat(WellbeingRating.FOCUS, 4, 6.0, 6, 6, 6, 6),
                ReportRatingStat(WellbeingRating.FUNCTIONING, 0, null, null, null, null, null),
                ReportRatingStat(WellbeingRating.SLEEP_QUALITY, 4, 8.0, 8, 8, 8, 8),
            )
        }
        val doseId = "11111111-1111-4111-8111-111111111111"
        val t1 = OffsetDateTime.parse("2026-11-27T08:00:00+08:00")
        val t2 = OffsetDateTime.parse("2026-11-29T20:00:00+08:00")
        val longNote = "第一行：今天上午状态比较平稳，下午散步三十分钟之后专注力有回升。\n" +
            "第二行：晚上入睡比前几天快一些，没有因为杂事反复醒来。\n" +
            "第三行：整体上觉得比上个星期稍微轻松一点点。\n" +
            "第四行：继续按同样节奏记录睡眠和情绪变化。"
        return WellbeingReport(
            start = start,
            end = today,
            timezone = "Asia/Shanghai",
            generatedOn = today,
            coverage = ReportCoverage(
                daysInRange = 7,
                daysWithEntry = if (empty) 0 else 4,
                daysWithoutEntry = if (empty) 7 else 3,
                missingDates = emptyList(),
                unanswered = emptyMap(),
            ),
            series = series,
            ratings = ratings,
            weekly = listOf(ReportWeekStat(start, if (empty) 0 else 4, if (empty) null else 7.0, if (empty) null else 2.5)),
            sleep = if (empty) {
                ReportSleepStat(0, null, null, null, 0, null, 0, null)
            } else {
                ReportSleepStat(4, 7.5, 7.0, 8.0, 4, 8.0, 4, 0.8)
            },
            medications = if (empty) {
                emptyList()
            } else {
                listOf(
                    ReportMedicationStat(
                        name = "示例药物甲",
                        doseCount = 3,
                        scheduledCount = 2,
                        asNeededCount = 1,
                        totalPills = 4.0,
                        firstTakenAt = t1,
                        lastTakenAt = t2,
                        timeline = listOf(
                            ReportDoseChange(start, t1, 1.0, 10.0, "mg", DoseChangeKind.FIRST_IN_RANGE),
                            ReportDoseChange(start.plusDays(2), t2, 2.0, 20.0, "mg", DoseChangeKind.CHANGED),
                        ),
                    ),
                )
            },
            doses = if (empty) {
                emptyList()
            } else {
                listOf(
                    Dose(doseId, start, "示例药物甲", null, BigDecimal("1.0"), BigDecimal("10.0"), "mg", t1, Regimen.SCHEDULED, null),
                )
            },
            symptoms = if (empty) {
                emptyList()
            } else {
                listOf(SymptomStat("困倦", 2, 1, 4.0, 4, 1))
            },
            symptomEvents = if (empty) {
                emptyList()
            } else {
                listOf(
                    ReportSymptomEvent(
                        Symptom("22222222-2222-4222-8222-222222222222", start.plusDays(2), doseId, "困倦", 4, t2.plusMinutes(45), 30, true),
                        PrecedingDose("示例药物甲", 45),
                    ),
                )
            },
            notes = if (empty) {
                emptyList()
            } else {
                listOf(
                    ReportNote(today, longNote),
                    ReportNote(start, "短备注"),
                )
            },
        )
    }

    private fun samplePreviousReport(): WellbeingReport {
        val prevEnd = start.minusDays(1)
        val prevStart = prevEnd.minusDays(6)
        return sampleReport().copy(
            start = prevStart,
            end = prevEnd,
            coverage = ReportCoverage(7, 3, 4, emptyList(), emptyMap()),
            ratings = listOf(
                ReportRatingStat(WellbeingRating.MOOD, 3, 6.0, 5, 7, 5, 7),
                ReportRatingStat(WellbeingRating.ANXIETY, 3, 3.0, 3, 3, 3, 3),
                ReportRatingStat(WellbeingRating.ENERGY, 3, 6.0, 6, 6, 6, 6),
                ReportRatingStat(WellbeingRating.FOCUS, 3, 6.0, 6, 6, 6, 6),
                ReportRatingStat(WellbeingRating.FUNCTIONING, 0, null, null, null, null, null),
                ReportRatingStat(WellbeingRating.SLEEP_QUALITY, 3, 7.0, 7, 7, 7, 7),
            ),
            sleep = ReportSleepStat(3, 7.0, 6.5, 7.5, 3, 7.0, 3, 1.0),
        )
    }

    private fun show(
        state: WellbeingReportUiState,
        actions: WellbeingReportActions = WellbeingReportActions(),
    ) {
        screenState.value = state
        screenActions.value = actions
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme {
                    WellbeingReportScreen(state = screenState.value, actions = screenActions.value)
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun rendersAllReportSectionsCaveatsComparisonsAndLongNoteExpand() {
        show(baseState())

        compose.onNodeWithTag("report_range_7").assertIsSelected()
        compose.onNodeWithTag("report_caveat_disclaimer").assertShows("不构成医学诊断")
        compose.onNodeWithTag("report_summary")
            .assertShows("2026-11-27 至 2026-12-03（共 7 天，Asia/Shanghai）")
            .assertShows("4 天填写了状态")

        // Overview counts & deltas
        compose.onNodeWithTag("report_stat_days").performScrollTo().assertShows("4").assertShows("↑ 1")
        compose.onNodeWithTag("report_stat_doses").performScrollTo().assertShows("1")
        compose.onNodeWithTag("report_stat_effects").performScrollTo().assertShows("1")

        // Ratings: mean/min/max/first/last, direction, comparison, missing as —
        compose.onNodeWithTag("report_measure_mood").performScrollTo()
            .assertShows("7")
            .assertShows("↑ 1")
            .assertShows("最低 6 · 最高 8 · 首次 6 · 最近 6")
        compose.onNodeWithTag("report_measure_mood_direction").assertTextContains("越高越好")
        compose.onNodeWithTag("report_measure_anxiety_direction").performScrollTo().assertTextContains("越高越严重")
        compose.onNodeWithTag("report_measure_functioning").performScrollTo().assertShows("—").assertShows("没有日常功能记录")

        // Sleep includes quality & wakeups
        compose.onNodeWithTag("report_sleep_hours").performScrollTo().assertShows("7 小时 30 分")
        compose.onNodeWithTag("report_sleep_quality").performScrollTo().assertShows("8")
        compose.onNodeWithTag("report_sleep_wakeups").performScrollTo().assertShows("0.8")

        // Collapsible daily table
        compose.onNodeWithTag("report_daily_table").assertDoesNotExist()
        compose.onNodeWithTag("report_daily_table_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("report_daily_table").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026年11月28日 周六，开心 没有记录，焦虑 没有记录，睡眠 没有记录，服药 0 次，副作用 0 条")
            .performScrollTo()
            .assertIsDisplayed()

        // Medications & timeline
        compose.onNodeWithTag("report_medication_示例药物甲").performScrollTo()
            .assertShows("共 4 颗")
            .assertShows("常规 2")
            .assertShows("按需 1")
            .assertShows("剂量变化记录")

        // Symptoms & preceding dose + caveat
        compose.onNodeWithTag("report_symptom_困倦").performScrollTo()
            .assertShows("1 天 · 2 次")
            .assertShows("平均严重度 4/10")
            .assertShows("影响正常生活 1 次")
            .assertShows("此前最近服药：示例药物甲（45 分钟前）")
        compose.onNodeWithTag("report_symptom_caveat").performScrollTo().assertShows("不代表该药物导致了该症状")

        // Notes: long note expand/collapse, short note has no toggle
        compose.onNodeWithTag("report_note_toggle_$start").assertDoesNotExist()
        compose.onNodeWithTag("report_note_toggle_$today").performScrollTo().assertShows("展开").performClick()
        compose.onNodeWithTag("report_note_toggle_$today").performScrollTo().assertShows("收起")
    }

    @Test
    fun rangeSwitchingCustomValidationAndRegenerateWork() {
        val calls = mutableListOf<String>()
        show(
            state = baseState().copy(
                selectedMode = WellbeingReportRangeMode.CUSTOM,
                customStartError = "开始日期格式无效，请使用 YYYY-MM-DD",
                customRangeError = "开始日期不能晚于结束日期",
            ),
            actions = WellbeingReportActions(
                onSelectMode = { calls += "mode:${it.name}" },
                onCustomStartChange = {
                    screenState.value = screenState.value.copy(customStartText = it)
                    calls += "start:$it"
                },
                onCustomEndChange = {
                    screenState.value = screenState.value.copy(customEndText = it)
                    calls += "end:$it"
                },
                onApplyCustomRange = { calls += "apply" },
                onRegenerate = { calls += "regen" },
            ),
        )

        compose.onNodeWithTag("report_custom_start").performScrollTo().assertTextContains("开始日期格式无效", substring = true)
        compose.onNodeWithTag("report_custom_range_error").performScrollTo().assertTextContains("不能晚于结束日期", substring = true)
        compose.onNodeWithTag("report_custom_start").performScrollTo().performTextReplacement("2026-11-20")
        compose.onNodeWithTag("report_custom_end").performScrollTo().performTextReplacement("2026-12-02")
        compose.onNodeWithTag("report_custom_apply").performScrollTo().performClick()
        compose.onNodeWithTag("report_regenerate").performScrollTo().performClick()
        compose.onNodeWithTag("report_range_14").performScrollTo().performClick()

        assertEquals(
            listOf("start:2026-11-20", "end:2026-12-02", "apply", "regen", "mode:FOURTEEN"),
            calls,
        )
    }

    @Test
    fun loadingEmptyErrorAndExportStatesBehaveCorrectly() {
        var retried = 0
        var retriedExport = 0
        val exported = mutableListOf<WellbeingCsvKind>()

        // Loading without report
        show(baseState(report = null, previousReport = null, loading = true))
        compose.onNodeWithTag("report_loading").assertIsDisplayed()

        // Error without report
        show(
            baseState(report = null, previousReport = null, loading = false)
                .copy(errorMessage = "无法连接服务器", offline = true),
            actions = WellbeingReportActions(onRetry = { retried++ }),
        )
        compose.onNodeWithTag("report_error").assertShows("暂时无法连接服务器")
        compose.onNodeWithText("重试").performClick()
        assertEquals(1, retried)

        // Refresh error while an existing report is displayed stays inline and keeps the report visible
        show(
            baseState().copy(
                errorMessage = "网络超时",
                failedRangeLabel = "2026-10-01 至 2026-10-30",
            ),
            actions = WellbeingReportActions(onRetry = { retried++ }),
        )
        compose.onNodeWithTag("report_error").assertShows("网络超时")
        compose.onNodeWithTag("report_overview").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重试").performScrollTo().performClick()
        assertEquals(2, retried)

        // Empty report
        show(baseState(report = sampleReport(empty = true), previousReport = null))
        compose.onNodeWithTag("report_medications_card").performScrollTo().assertShows("这段时间没有服药记录")
        compose.onNodeWithTag("report_symptoms_card").performScrollTo().assertShows("没有记录不等于没有症状")
        compose.onNodeWithTag("report_notes_card").performScrollTo().assertShows("这段时间没有备注")

        // Exporting disables all 3 export buttons
        show(
            baseState().copy(exportingKind = WellbeingCsvKind.ENTRIES),
            actions = WellbeingReportActions(onExportCsv = { exported += it }),
        )
        compose.onNodeWithTag("report_export_entries").performScrollTo().assertIsNotEnabled().assertShows("导出中")
        compose.onNodeWithTag("report_export_doses").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("report_export_symptoms").performScrollTo().assertIsNotEnabled()

        // Export error + retry + idle enablement
        show(
            baseState().copy(
                exportingKind = null,
                exportError = "导出超时，请检查网络后重试",
                failedExportKind = WellbeingCsvKind.DOSES,
            ),
            actions = WellbeingReportActions(
                onExportCsv = { exported += it },
                onRetryExport = { retriedExport++ },
            ),
        )
        compose.onNodeWithTag("report_export_entries").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("report_export_error").performScrollTo().assertShows("导出超时")
        compose.onNodeWithText("重试导出服药 CSV").performScrollTo().performClick()
        assertEquals(listOf(WellbeingCsvKind.ENTRIES), exported)
        assertEquals(1, retriedExport)
    }
}
