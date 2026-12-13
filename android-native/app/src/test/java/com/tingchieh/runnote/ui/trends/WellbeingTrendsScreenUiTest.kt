package com.tingchieh.runnote.ui.trends

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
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
import com.tingchieh.runnote.ui.theme.LocalReduceMotion
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class WellbeingTrendsScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val end = LocalDate.parse("2026-12-03")

    private fun sampleTrends(days: Int = 7, allEmpty: Boolean = false, emptyFunctioning: Boolean = false): WellbeingTrends {
        val start = end.minusDays((days - 1).toLong())
        val series = (0 until days).map { offset ->
            val d = start.plusDays(offset.toLong())
            if (allEmpty) {
                TrendDay(d, emptyMap(), null, null, 0, 0, null)
            } else {
                val hasValues = offset % 2 == 0 || offset == days - 1
                val ratings = if (hasValues) {
                    buildMap {
                        put(WellbeingRating.MOOD, 5 + (offset % 5))
                        put(WellbeingRating.ANXIETY, 1 + (offset % 4))
                        put(WellbeingRating.ENERGY, 4 + (offset % 5))
                        if (offset != 2) put(WellbeingRating.FOCUS, 6 + (offset % 3))
                        if (!emptyFunctioning) put(WellbeingRating.FUNCTIONING, 7)
                        put(WellbeingRating.SLEEP_QUALITY, 6 + (offset % 3))
                    }
                } else {
                    emptyMap()
                }
                TrendDay(
                    date = d,
                    ratings = ratings,
                    sleepHours = if (hasValues) BigDecimal("7.5") else null,
                    sleepWakeups = if (hasValues) offset % 3 else null,
                    doseCount = if (hasValues) 1 else 0,
                    symptomCount = if (offset == 1 || offset == days - 1) 2 else 0,
                    symptomMaxSeverity = null,
                )
            }
        }
        return WellbeingTrends(
            days = days,
            start = start,
            end = end,
            timezone = "Asia/Shanghai",
            recordedDays = if (allEmpty) 0 else series.count { it.ratings.isNotEmpty() },
            series = series,
            symptoms = listOf(SymptomStat("头晕", 2, 1, null, null, 0)),
        )
    }

    private val screenState = mutableStateOf(WellbeingTrendsUiState())
    private val screenActions = mutableStateOf(WellbeingTrendsActions())
    private val reduceMotionState = mutableStateOf(false)
    private var mounted = false

    private fun SemanticsNodeInteraction.assertShows(text: String) =
        assert(hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true)))

    private fun show(
        state: WellbeingTrendsUiState,
        actions: WellbeingTrendsActions = WellbeingTrendsActions(),
        reduceMotion: Boolean = false,
    ) {
        screenState.value = state
        screenActions.value = actions
        reduceMotionState.value = reduceMotion
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(reduceMotion = reduceMotionState.value) {
                    CompositionLocalProvider(LocalReduceMotion provides reduceMotionState.value) {
                        WellbeingTrendsScreen(state = screenState.value, actions = screenActions.value)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun rendersSummaryRangeCardsDirectionsAndAccessibleCharts() {
        val trends = sampleTrends()
        var pickedRange: WellbeingTrendRange? = null
        show(
            state = WellbeingTrendsUiState(
                selectedRange = WellbeingTrendRange.SEVEN,
                loading = false,
                trends = trends,
                sideEffectDay = end,
                sideEffectNames = listOf("头晕", "恶心"),
            ),
            actions = WellbeingTrendsActions(onSelectRange = { pickedRange = it }),
        )

        compose.onNodeWithTag("trends_summary").assertTextContains("2026-11-27 至 2026-12-03（Asia/Shanghai）：7 天中有 4 天填写了状态。")
        compose.onNodeWithTag("trends_range_7").assertIsSelected()
        compose.onNodeWithTag("trends_range_14").performClick()
        assertEquals(WellbeingTrendRange.FOURTEEN, pickedRange)

        WellbeingChartSpec.CHARTS.forEach { spec ->
            compose.onNodeWithTag("trends_card_${spec.kind.wire}").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("trends_direction_${spec.kind.wire}").performScrollTo().assertTextContains(spec.direction)
            val expectedSummary = WellbeingChartSpec.chartSummary(spec.kind, trends.series)
            compose.onNodeWithContentDescription(expectedSummary).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun showsEmptyStatePerCardWithoutHidingOtherCharts() {
        val trends = sampleTrends(emptyFunctioning = true)
        show(
            WellbeingTrendsUiState(
                loading = false,
                trends = trends,
                sideEffectDay = end,
                sideEffectNames = emptyList(),
            ),
        )

        compose.onNodeWithTag("trends_chart_mood").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("trends_chart_functioning_empty").performScrollTo()
            .assertShows("这段时间还没有日常功能评分")
    }

    @Test
    fun togglesCollapsibleDataTableAndRendersMissingDash() {
        val trends = sampleTrends()
        show(
            WellbeingTrendsUiState(
                loading = false,
                trends = trends,
                sideEffectDay = end,
                sideEffectNames = emptyList(),
            ),
        )

        compose.onNodeWithTag("trends_chart_mood_table").assertDoesNotExist()
        compose.onNodeWithTag("trends_chart_mood_table_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("trends_chart_mood_table").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026年11月28日 周六，开心程度 没有记录").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sideEffectDaySelectionNamesEmptyStateAndReducedMotionWork() {
        val trends = sampleTrends()
        var pickedDay: LocalDate? = null
        val targetDay = end.minusDays(2)

        show(
            state = WellbeingTrendsUiState(
                loading = false,
                trends = trends,
                sideEffectDay = end,
                sideEffectNames = listOf("头晕", "乏力"),
            ),
            actions = WellbeingTrendsActions(onSelectSideEffectDay = { pickedDay = it }),
            reduceMotion = true,
        )

        compose.onNodeWithTag("trends_effect_day_$end").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag("trends_side_effects_list").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("已记录副作用：头晕、乏力")))
        compose.onNodeWithText("头晕").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("乏力").performScrollTo().assertIsDisplayed()

        compose.onNodeWithTag("trends_effect_day_$targetDay").performScrollTo().performClick()
        assertEquals(targetDay, pickedDay)

        show(
            state = WellbeingTrendsUiState(
                loading = false,
                trends = trends,
                sideEffectDay = targetDay,
                sideEffectNames = emptyList(),
            ),
            reduceMotion = true,
        )
        compose.onNodeWithTag("trends_side_effects_empty").performScrollTo()
        compose.onNodeWithText("没有记录副作用").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("没有记录不等于没有症状。").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rendersLoadingErrorAndRetryStates() {
        var retried = 0
        show(
            state = WellbeingTrendsUiState(loading = true, trends = null),
            actions = WellbeingTrendsActions(onRetry = { retried++ }),
        )
        compose.onNodeWithTag("trends_loading").assertIsDisplayed()

        show(
            state = WellbeingTrendsUiState(loading = false, trends = null, errorMessage = "连接超时", offline = true),
            actions = WellbeingTrendsActions(onRetry = { retried++ }),
        )
        compose.onNodeWithTag("trends_error").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        assertEquals(1, retried)

        // Refresh error while existing trends are displayed shows an inline banner and keeps charts visible
        show(
            state = WellbeingTrendsUiState(
                loading = false,
                trends = sampleTrends(),
                errorMessage = "读取 14 天失败",
                sideEffectDay = end,
                sideEffectNames = emptyList(),
            ),
            actions = WellbeingTrendsActions(onRetry = { retried++ }),
        )
        compose.onNodeWithTag("trends_error").assertIsDisplayed()
        compose.onNodeWithTag("trends_card_mood").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重试").performScrollTo().performClick()
        assertEquals(2, retried)
    }

    @Test
    fun switchingRangeKeepsOldTrendsVisibleWhileLoadingAndSleepTableFormatsHours() {
        val trends = sampleTrends()
        show(
            state = WellbeingTrendsUiState(
                selectedRange = WellbeingTrendRange.FOURTEEN,
                loading = true,
                trends = trends,
                sideEffectDay = end,
                sideEffectNames = emptyList(),
            ),
        )

        compose.onNodeWithTag("trends_refreshing").assertIsDisplayed()
        compose.onNodeWithTag("trends_card_mood").performScrollTo().assertIsDisplayed()

        compose.onNodeWithTag("trends_chart_sleep_table_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("trends_chart_sleep_table").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("2026年11月27日 周五，睡眠时长 7 小时 30 分，睡眠质量 6，夜间醒来 0 次")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun showsReportEntryWhenOffered() {
        var opened = 0
        show(
            state = WellbeingTrendsUiState(loading = false, trends = sampleTrends(), sideEffectDay = end, sideEffectNames = emptyList()),
            actions = WellbeingTrendsActions(onOpenReport = { opened++ }),
        )
        compose.onNodeWithTag("trends_open_report").performScrollTo().performClick()
        assertEquals(1, opened)
    }
}
