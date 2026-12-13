package com.tingchieh.runnote.ui.health

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import com.tingchieh.runnote.health.SleepStageMinutes
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.SyncUiState
import com.tingchieh.runnote.ui.components.OfflineSyncBanner
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.screens.RestoringSessionScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun readyHealthState(): HealthUiState.Ready {
    val rows = HealthMetric.entries.associateWith<HealthMetric, HealthRowState> { HealthRowState.NotAuthorized }.toMutableMap()
    rows[HealthMetric.STEPS] = HealthRowState.Value(HealthReading.Steps(8_432))
    rows[HealthMetric.HEART_RATE] = HealthRowState.Value(HealthReading.HeartRate(72, 51, 158))
    rows[HealthMetric.RESTING_HEART_RATE] = HealthRowState.NoData
    rows[HealthMetric.SLEEP] = HealthRowState.Value(
        HealthReading.Sleep(
            SleepDaySummary(
                bedtime = Instant.parse("2026-12-02T15:10:00Z"),
                wakeTime = Instant.parse("2026-12-02T22:40:00Z"),
                inBedMinutes = 450,
                asleepMinutes = 412,
                stages = SleepStageMinutes(awake = 38, light = 210, deep = 92, rem = 110),
                nightWakeups = 1,
                estimatedQuality = 9,
            ),
        ),
    )
    rows[HealthMetric.WEIGHT] = HealthRowState.Failed
    return HealthUiState.Ready(LocalDate.parse("2026-12-03"), canGoPrevious = true, canGoNext = false, rows = rows)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HealthAndOfflineUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun showHealth(state: HealthUiState) {
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                HealthScreen(
                    state = state,
                    onBack = { calls += "back" },
                    onRequestPermissions = { calls += "request" },
                    onManagePermissions = { calls += "manage" },
                    onInstallProvider = { calls += "install" },
                    onRetry = { calls += "retry" },
                    onPreviousDay = { calls += "previous" },
                    onNextDay = { calls += "next" },
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
    }

    @Test
    fun firstUseExplainsScopeAndRequestsPermission() {
        showHealth(HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE))
        compose.onNodeWithTag("health_privacy").assertIsDisplayed()
        compose.onNodeWithTag("health_permission_explainer").assertIsDisplayed()
        compose.onNodeWithTag("health_request_permission").performClick()
        assertEquals(listOf("request"), calls)
    }

    @Test
    fun denialAndRevocationOfferSettings() {
        showHealth(HealthUiState.NeedsPermission(PermissionPrompt.REVOKED))
        compose.onNodeWithTag("health_revoked").assertIsDisplayed()
        compose.onNodeWithTag("health_manage_permission").performScrollTo().performClick()
        assertEquals(listOf("manage"), calls)
    }

    @Test
    fun unsupportedAndProviderStates() {
        showHealth(HealthUiState.ProviderRequired)
        compose.onNodeWithText("安装或更新").performClick()
        assertEquals(listOf("install"), calls)
    }

    @Test
    fun readyShowsValuesPerRowStateAndDayNavigation() {
        showHealth(readyHealthState())
        compose.onNodeWithTag("health_metric_steps").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("8432 步", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("6 小时 52 分", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("23:10–06:40", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("health_next_day").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("health_previous_day").performScrollTo().performClick()
        compose.onNodeWithTag("health_retry").performScrollTo().performClick()
        compose.onNodeWithTag("health_request_more").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("previous", "retry"), calls)
    }

    @Test
    fun fourKeyMetricsThenAllTwelveWithUnitsAndMissingExplanations() {
        showHealth(readyHealthState())
        val shown = { HealthMetric.entries.filter { metric ->
            compose.onAllNodesWithTag("health_metric_${metric.id}").fetchSemanticsNodes().isNotEmpty()
        } }
        assertEquals(KEY_HEALTH_METRICS.toSet(), shown().toSet())
        compose.onNodeWithTag("health_metric_show_all").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(HealthMetric.entries.toSet(), shown().toSet())
        HealthMetric.entries.forEach { metric ->
            compose.onNodeWithTag("health_metric_${metric.id}").assertTextContains(metric.label, substring = true)
        }
        compose.onNodeWithTag("health_metric_resting_heart_rate").assertTextContains("当天无记录 · 单位 bpm")
        compose.onNodeWithTag("health_metric_body_fat").assertTextContains("未授权 · 单位 %")
        compose.onNodeWithTag("health_metric_weight").assertTextContains("读取失败 · 单位 kg")
        // A screen reader hears the explanation, not a dash.
        compose.onNodeWithTag("health_metric_body_fat")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf("体脂率", "未授权 · 单位 %").map(::AnnotatedString)))
        compose.onNodeWithTag("health_sleep_stage_bar", useUnmergedTree = true).assertExists()
        listOf("深睡 1 小时 32 分", "浅睡 3 小时 30 分", "REM 1 小时 50 分", "清醒 38 分").forEach {
            compose.onNodeWithText(it, useUnmergedTree = true).assertExists()
        }
    }

    private fun showGrid(fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RunNoteTheme(darkTheme = false) {
                    HealthScreen(
                        state = readyHealthState(), onBack = {}, onRequestPermissions = {}, onManagePermissions = {},
                        onInstallProvider = {}, onRetry = {}, onPreviousDay = {}, onNextDay = {},
                        showBackButton = false,
                    )
                }
            }
        }
    }

    private fun boundsOf(metric: HealthMetric) = compose.onNodeWithTag("health_metric_${metric.id}").getUnclippedBoundsInRoot()

    @Test
    @Config(qualifiers = "w390dp-h844dp-mdpi")
    fun metricsSitInTwoColumnsAtTheDefaultFontSize() {
        showGrid(1f)
        val resting = boundsOf(HealthMetric.RESTING_HEART_RATE)
        val variability = boundsOf(HealthMetric.HEART_RATE_VARIABILITY)
        assertEquals(resting.top, variability.top)
        assertTrue(variability.left >= resting.right)
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp-mdpi")
    fun metricsReflowToOneColumnAtDoubleFontSize() {
        showGrid(2f)
        val resting = boundsOf(HealthMetric.RESTING_HEART_RATE)
        val variability = boundsOf(HealthMetric.HEART_RATE_VARIABILITY)
        assertTrue(variability.top >= resting.bottom)
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        listOf("health_metric_sleep", "health_metric_steps", "health_previous_day", "health_next_day").forEach {
            val bounds = compose.onNodeWithTag(it).getUnclippedBoundsInRoot()
            assertTrue("$it stays inside the width", bounds.left >= root.left && bounds.right <= root.right)
        }
    }

    @Test
    fun dateBarNamesTheDayAndOffersTodayOnlyFromAnEarlierOne() {
        showHealth(readyHealthState().copy(today = LocalDate.parse("2026-12-05"), canGoNext = true))
        compose.onNodeWithTag("health_date").assertTextContains("12月3日", substring = true)
        compose.onNodeWithContentDescription("前一天").assertExists()
        compose.onNodeWithContentDescription("后一天").assertExists()
        compose.onNodeWithTag("health_today").assertIsEnabled()
    }

    @Test
    fun todayJumpIsOnlyOfferedAwayFromToday() {
        showHealth(readyHealthState())
        compose.onNodeWithTag("health_today").assertDoesNotExist()
        compose.onNodeWithTag("health_date").assertTextContains("今天", substring = true)
    }

    @Test
    fun privacyIsOneLineWithTheDetailInASheet() {
        showHealth(readyHealthState())
        compose.onNodeWithTag("health_privacy").assertTextEquals("Health Connect 只读 · 仅本机")
        compose.onNodeWithTag("health_privacy_sheet").assertDoesNotExist()
        compose.onNodeWithContentDescription("隐私与权限说明").performClick()
        compose.onNodeWithText(HEALTH_PRIVACY_SUMMARY).assertExists()
        compose.onNodeWithTag("health_privacy_close").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithTag("health_privacy_sheet").assertDoesNotExist()
    }

    @Test
    fun unsupportedOffersExactlyOneAction() {
        showHealth(HealthUiState.Unsupported)
        compose.onNodeWithText("重新检查").performClick()
        compose.onAllNodes(hasClickAction()).assertCountEquals(3) // back, the privacy info button and the action
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun noDataState() {
        val rows = HealthMetric.entries.associateWith<HealthMetric, HealthRowState> { HealthRowState.NoData }
        showHealth(HealthUiState.Ready(LocalDate.parse("2026-12-03"), true, false, rows))
        compose.onNodeWithTag("health_no_data").assertIsDisplayed()
    }

    @Test
    fun healthDistanceUsesOneDecimalRule() {
        val zone = ZoneId.of("Asia/Shanghai")
        assertEquals("5.0 km", formatReading(HealthReading.Distance(5_000.0), zone).value)
        assertEquals("5.2 km", formatReading(HealthReading.Distance(5_230.0), zone).value)
    }

    @Test
    fun healthSleepIncludesNightWakeupsDetail() {
        val zone = ZoneId.of("Asia/Shanghai")
        val sleep = (readyHealthState().rows[HealthMetric.SLEEP] as HealthRowState.Value).reading
        val formatted = formatReading(sleep, zone)
        assertTrue(formatted.details.contains("夜醒" to "1 次"))
    }

    @Test
    fun offlineBannerShowsLastSyncAndRetries() {
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                OfflineSyncBanner(
                    state = SyncUiState(isOffline = true, lastSuccessAtMs = null),
                    servingCache = false,
                    onRetry = { calls += "sync" },
                )
            }
        }
        compose.onNodeWithText("离线模式 · 显示本机缓存（上次同步：尚未完成同步）").assertIsDisplayed()
        compose.onNodeWithTag("sync_retry").performClick()
        assertEquals(listOf("sync"), calls)
    }

    @Test
    fun offlineBannerHiddenWhenOnlineAndHealthy() {
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                OfflineSyncBanner(state = SyncUiState(), servingCache = false, onRetry = {})
            }
        }
        compose.onNodeWithTag("sync_banner").assertDoesNotExist()
    }

    @Test
    fun cachedFootprintsShowCountsButNoMap() {
        val metadata = FootprintCollectionData(
            mode = FootprintMode.TRACKS, scopeLabel = "全部年份", dateFrom = null, dateTo = null,
            activityCount = 4, visibleActivityCount = 3, unsupportedSegmentCount = 0, gridSizeM = 100,
            gridCrs = "EPSG:3857", countBasis = "x", maxCount = 0, tracks = emptyList(), heatmapCells = emptyList(),
            geometryOmitted = true,
        )
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                FootprintsScreen(
                    state = FootprintsUiState(
                        selectedYear = 2026,
                        scope = FootprintScope.All,
                        content = FootprintsContentState.Content(metadata),
                        provinces = Loadable.Loading,
                    ),
                    onSelectMode = {}, onSelectAllYears = {}, onSelectYear = {}, onPreviousYear = {},
                    onNextYear = {}, onRefresh = {}, onRetryFootprints = {}, onRetryProvinces = {},
                    onOpenActivitiesTab = {}, onActivityClick = {},
                )
            }
        }
        compose.onNodeWithTag("footprints_metadata_only").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("footprints_sheet_summary").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("全部 4 条运动记录，地图显示 3 条。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("footprints_empty").assertDoesNotExist()
    }

    @Test
    fun restoreFailureOffersOfflineAccessOnlyWhenAllowed() {
        var offline = false
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                RestoringSessionScreen(
                    state = AuthUiState.Restoring(errorMessage = "无法连接服务器", canContinueOffline = true),
                    onRetry = {},
                    onCancelToLogin = {},
                    onContinueOffline = { offline = true },
                )
            }
        }
        compose.onNodeWithTag("restore_continue_offline").performClick()
        assertTrue(offline)
    }
}
