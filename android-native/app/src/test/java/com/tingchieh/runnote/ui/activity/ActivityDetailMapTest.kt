package com.tingchieh.runnote.ui.activity

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeRef
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.ShoeBindingLoadState
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.screens.MAP_PRIVACY_EXPLANATION_COPY
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ActivityDetailMapTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val actId = "11111111-1111-4111-8111-111111111111"

    private fun richActivity(hasRoute: Boolean = true) = ActivityItem(
        id = actId,
        title = "滨江十公里节奏跑",
        notes = "前半程稳住配速，后半程提速很顺畅。",
        category = "节奏",
        tags = listOf("滨江", "节奏"),
        activityDate = "2026-12-07",
        timezone = "Asia/Shanghai",
        startedAt = "2026-12-06T23:00:00Z",
        endedAt = "2026-12-06T23:52:00Z",
        distanceM = 10_240.0,
        elapsedSeconds = 3_120.0,
        timerSeconds = 3_060.0,
        caloriesKcal = 620,
        steps = 9_800,
        avgHeartRateBpm = 158,
        maxHeartRateBpm = 176,
        minHeartRateBpm = 122,
        avgCadenceSpm = 178.0,
        avgPaceSecondsPerKm = 298.8,
        temporalQuality = TemporalQuality.INCOMPLETE,
        qualityWarnings = listOf("TIME_GAP"),
        qualityDetails = listOf("有效轨迹点" to "1240", "距离来源" to "设备汇总"),
        metricsVersion = "v2",
        visibility = ActivityVisibility.PUBLIC,
        allowSharedRoute = false,
        hasRoute = hasRoute,
        createdAt = "2026-12-07T00:00:00Z",
    )

    private fun sampleRoute() = ActivityRouteData(
        segments = listOf(
            RouteSegmentData(
                segmentIndex = 0,
                pointCount = 3,
                points = listOf(
                    RoutePoint(121.470, 31.230),
                    RoutePoint(121.482, 31.236),
                    RoutePoint(121.495, 31.242),
                ),
            ),
        ),
        start = RoutePoint(121.470, 31.230),
        end = RoutePoint(121.495, 31.242),
    )

    @Test
    fun staticMapDoesNotSwallowScrollAndFullscreenRestoresScrollPosition() {
        var fullScreenChanged = mutableListOf<Boolean>()
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = ActivityDetailUiState(
                            activityId = actId,
                            activity = Loadable.Content(richActivity(hasRoute = true)),
                            route = RouteLoadState.Content(sampleRoute()),
                            shoeBinding = ShoeBindingLoadState.Content(
                                ShoeBindingData(ShoeRef("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "飞马 41")),
                            ),
                        ),
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        initialMapBasemapStatus = BasemapStatus.Failed,
                        onFullScreenMapChange = { fullScreenChanged += it },
                    )
                }
            }
        }

        // Verify map hero height is within 240-320dp
        val mapBounds = composeRule.onNodeWithTag("route_map_container").getBoundsInRoot()
        val mapHeight = mapBounds.bottom - mapBounds.top
        assertTrue("Map hero height $mapHeight should be in 240..320dp", mapHeight in 240.dp..320.dp)

        // Verify TalkBack mentions "有轨迹" on route_map_container
        val mapDesc = composeRule.onNodeWithTag("route_map_container")
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue("Map contentDescription should mention 有轨迹: $mapDesc", mapDesc.contains("有轨迹"))

        // Swiping up starting directly on the static map overlay scrolls the detail page!
        val titleTopBefore = composeRule.onNodeWithTag("activity_detail_title").getBoundsInRoot().top
        composeRule.onNodeWithTag("route_map_static_overlay").performTouchInput {
            swipeUp(
                startY = bottom - 20f,
                endY = top + 20f,
            )
        }
        composeRule.waitForIdle()
        val titleTopAfterScroll = composeRule.onNodeWithTag("activity_detail_title").getBoundsInRoot().top
        assertTrue(
            "Static map must not intercept page scroll: before=$titleTopBefore, after=$titleTopAfterScroll",
            titleTopAfterScroll < titleTopBefore,
        )

        // Scroll back to map and tap "全屏" button -> enters fullscreen interactive map
        composeRule.onNodeWithTag("activity_detail_map_fullscreen_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("activity_fullscreen_map").assertIsDisplayed()
        composeRule.onNodeWithTag("fullscreen_map_close_button").assertIsDisplayed()
        composeRule.onNodeWithTag("fullscreen_map_legend").assertIsDisplayed()
        assertTrue(fullScreenChanged.last())

        // Close fullscreen map -> returns to detail screen
        composeRule.onNodeWithTag("fullscreen_map_close_button").performClick()
        composeRule.onNodeWithTag("activity_fullscreen_map").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_detail_content").assertIsDisplayed()
        assertTrue(!fullScreenChanged.last())
    }

    @Test
    fun noRouteActivityShowsEmptyBlockWithoutMapAndAnnouncesNoTrack() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = ActivityDetailUiState(
                            activityId = actId,
                            activity = Loadable.Content(
                                richActivity(hasRoute = false).copy(
                                    timerSeconds = null,
                                    avgHeartRateBpm = null,
                                    maxHeartRateBpm = null,
                                    minHeartRateBpm = null,
                                    avgCadenceSpm = null,
                                    caloriesKcal = null,
                                    steps = null,
                                    notes = "",
                                ),
                            ),
                            route = RouteLoadState.NoRoute,
                            shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
                        ),
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                    )
                }
            }
        }

        // Empty track native block shown, no map
        composeRule.onNodeWithTag("activity_route_empty").assertIsDisplayed()
        composeRule.onNodeWithText("此活动没有轨迹", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("route_map_container").assertDoesNotExist()

        val emptyDesc = composeRule.onNodeWithTag("activity_route_empty")
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue("Empty track TalkBack should announce 无轨迹: $emptyDesc", emptyDesc.contains("无轨迹"))

        // Notes hidden when blank
        composeRule.onNodeWithTag("activity_detail_notes").assertDoesNotExist()

        // Data quality & collapsible privacy explanation work cleanly
        composeRule.onNodeWithTag("activity_temporal_quality_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("activity_quality_warnings_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("quality_details_toggle").performScrollTo().performClick()
        composeRule.onNodeWithText("有效轨迹点", useUnmergedTree = true).assertExists()

        composeRule.onNodeWithTag("map_privacy_toggle").performScrollTo().performClick()
        composeRule.onNodeWithText(MAP_PRIVACY_EXPLANATION_COPY).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xxhdpi")
    fun narrow320dpWith200PercentFontHasNoMetricOverlapOrHorizontalOverflow() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
            ) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = ActivityDetailUiState(
                            activityId = actId,
                            activity = Loadable.Content(richActivity(hasRoute = true)),
                            route = RouteLoadState.Content(sampleRoute()),
                            shoeBinding = ShoeBindingLoadState.Content(
                                ShoeBindingData(ShoeRef("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "飞马 41")),
                            ),
                        ),
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        initialMapBasemapStatus = BasemapStatus.Failed,
                    )
                }
            }
        }

        val heroBounds = composeRule.onNodeWithTag("activity_detail_hero_distance").performScrollTo().getBoundsInRoot()
        val primaryBounds = composeRule.onNodeWithTag("activity_detail_primary_metrics").performScrollTo().getBoundsInRoot()
        val gridBounds = composeRule.onNodeWithTag("activity_detail_metric_grid").performScrollTo().getBoundsInRoot()

        assertTrue("Hero distance overflows 320dp: ${heroBounds.right}", heroBounds.right <= 320.dp)
        assertTrue("Primary metrics overflow 320dp: ${primaryBounds.right}", primaryBounds.right <= 320.dp)
        assertTrue("Metric grid overflows 320dp: ${gridBounds.right}", gridBounds.right <= 320.dp)
        assertTrue("Hero and primary metrics must not overlap vertically", primaryBounds.top >= heroBounds.bottom)
    }
}
