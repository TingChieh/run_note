package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.ui.companion.ActivitiesUiState
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.DashboardUiState
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.SevenDayBar
import com.tingchieh.runnote.ui.companion.TodayHealthState
import com.tingchieh.runnote.ui.companion.YearlyTotalSummary
import com.tingchieh.runnote.ui.screens.AccountScreen
import com.tingchieh.runnote.ui.screens.ActivitiesScreen
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.screens.DashboardScreen
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.io.FileOutputStream

/**
 * Compose native-graphics screenshot tests for key Companion screens and states
 * in light and dark themes using synthetic data only (no personal/real tracks).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CompanionScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val screenshotOutDir: File by lazy {
        File("build/outputs/compose-screenshots").apply { mkdirs() }
    }

    private fun syntheticActivity() = ActivityItem(
        id = "11111111-1111-4111-8111-111111111111",
        title = "河畔晨跑",
        notes = "合成示例路线",
        category = "有氧",
        activityDate = "2026-10-13",
        timezone = "Asia/Shanghai",
        startedAt = "2026-10-13T00:00:00Z",
        endedAt = "2026-10-13T00:30:00Z",
        distanceM = 5_100.0,
        elapsedSeconds = 1_800.0,
        avgHeartRateBpm = 148,
        avgPaceSecondsPerKm = 352.9,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = true,
        createdAt = "2026-10-13T01:00:00Z",
    )

    private fun syntheticRoute() = ActivityRouteData(
        segments = listOf(
            RouteSegmentData(
                segmentIndex = 0,
                pointCount = 4,
                points = listOf(
                    RoutePoint(121.4700, 31.2300),
                    RoutePoint(121.4750, 31.2360),
                    RoutePoint(121.4820, 31.2380),
                    RoutePoint(121.4880, 31.2420),
                ),
            ),
        ),
        start = RoutePoint(121.4700, 31.2300),
        end = RoutePoint(121.4880, 31.2420),
    )

    private fun syntheticSummary() = SummaryData(
        activityCount = 2,
        distanceM = 10_200.0,
        activityDays = 2,
        durationSumSeconds = 1_800.0,
        knownDurationCount = 1,
        missingDurationCount = 1,
        paceEligibleCount = 1,
        paceEligibleDistanceM = 5_100.0,
        avgPaceSecondsPerKm = 352.9,
        qualityWarningCount = 1,
    )

    private fun syntheticTrends() = TrendsData(
        period = "month",
        dateFrom = "2026-01-01",
        dateTo = "2027-01-01",
        buckets = (1..12).map { m ->
            TrendBucket(
                bucketStart = "2026-%02d-01".format(Locale.ROOT, m),
                bucketEnd = "2026-%02d-28".format(Locale.ROOT, m),
                isPartial = m == 10,
                activityCount = if (m in listOf(8, 9, 10)) m - 7 else 0,
                distanceM = when (m) {
                    8 -> 4_000.0
                    9 -> 7_500.0
                    10 -> 10_200.0
                    else -> 0.0
                },
                activityDays = if (m in listOf(8, 9, 10)) 2 else 0,
                durationSumSeconds = if (m == 10) 1_800.0 else null,
                knownDurationCount = if (m == 10) 1 else 0,
                missingDurationCount = 0,
                paceEligibleCount = 1,
                paceEligibleDistanceM = 5_100.0,
                avgPaceSecondsPerKm = 352.9,
                qualityWarningCount = 0,
            )
        },
    )

    private fun captureAndAssertSurface(
        name: String,
        darkTheme: Boolean,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = darkTheme) {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
        var captured: Bitmap? = null
        composeRule.runOnUiThread {
            val contentRoot = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val width = contentRoot.width.coerceAtLeast(1)
            val height = contentRoot.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            contentRoot.draw(Canvas(bmp))
            captured = bmp
        }
        val bitmap = requireNotNull(captured) { "Failed to render screenshot $name" }
        assertTrue("Screenshot $name width must be > 0", bitmap.width > 0)
        assertTrue("Screenshot $name height must be > 0", bitmap.height > 0)

        // Verify distinct semantic theme luminance (light surface > 180, dark surface < 90)
        val cornerPixel = bitmap.getPixel(4, 4)
        val r = (cornerPixel shr 16) and 0xFF
        val g = (cornerPixel shr 8) and 0xFF
        val b = cornerPixel and 0xFF
        val luma = (r + g + b) / 3
        if (darkTheme) {
            assertTrue("Expected dark background in $name, got rgb($r,$g,$b)", luma < 90)
        } else {
            assertTrue("Expected light background in $name, got rgb($r,$g,$b)", luma > 180)
        }

        val outFile = File(screenshotOutDir, "$name.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        assertTrue("Saved screenshot file $outFile must exist", outFile.length() > 0)
    }

    private fun syntheticDashboardState(): DashboardUiState {
        val today = java.time.LocalDate.of(2026, 12, 7)
        val bars = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            SevenDayBar(
                date = date,
                distanceM = when (offset) {
                    6 -> 5_100.0
                    4 -> 7_400.0
                    2 -> 0.0
                    0 -> 5_100.0
                    else -> 0.0
                },
                activityCount = if (offset in listOf(6, 4, 0)) 1 else 0,
                isToday = offset == 0,
            )
        }
        return DashboardUiState(
            today = today,
            weekSummary = Loadable.Content(syntheticSummary()),
            weeklyGoalKm = Loadable.Content(30.0),
            streaks = Loadable.Content(StreaksData("2026-12-07", 2, 10, 3, 6, emptyList())),
            sevenDayBars = Loadable.Content(bars),
            yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 812_400.0, 132)),
            recentActivities = Loadable.Content(listOf(syntheticActivity())),
            footprintProvinces = Loadable.Content(
                ProvinceSummaryData(2026, 34, 12, 10, listOf(ProvinceCountData(310000, "上海市", 10))),
            ),
            health = TodayHealthState.NeedsConnect,
        )
    }

    @Test
    fun dashboardLightAndDarkScreenshots() {
        val state = syntheticDashboardState()
        captureAndAssertSurface("dashboard-light", darkTheme = false) {
            DashboardScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onOpenHealth = {}, onOpenFootprints = {})
        }
    }

    @Test
    fun dashboardDarkScreenshot() {
        val state = syntheticDashboardState()
        captureAndAssertSurface("dashboard-dark", darkTheme = true) {
            DashboardScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onOpenHealth = {}, onOpenFootprints = {})
        }
    }

    @Test
    fun activitiesLightAndEmptyScreenshots() {
        val state = ActivitiesUiState(
            isInitialLoading = false,
            items = listOf(syntheticActivity()),
            total = 1,
            categories = listOf("有氧", "长距离"),
        )
        captureAndAssertSurface("activities-light", darkTheme = false) {
            ActivitiesScreen(state, {}, {}, {}, {}, {})
        }
    }

    @Test
    fun activityDetailTrackMapLightScreenshot() {
        val state = ActivityDetailUiState(
            activityId = syntheticActivity().id,
            activity = Loadable.Content(syntheticActivity()),
            route = RouteLoadState.Content(syntheticRoute()),
        )
        captureAndAssertSurface("activity-detail-light", darkTheme = false) {
            ActivityDetailScreen(state, {}, {}, {}, initialMapBasemapStatus = BasemapStatus.Failed)
        }
    }

    @Test
    fun activityDetailTrackMapDarkScreenshot() {
        val state = ActivityDetailUiState(
            activityId = syntheticActivity().id,
            activity = Loadable.Content(syntheticActivity()),
            route = RouteLoadState.Content(syntheticRoute()),
        )
        captureAndAssertSurface("activity-detail-dark", darkTheme = true) {
            ActivityDetailScreen(state, {}, {}, {}, initialMapBasemapStatus = BasemapStatus.Failed)
        }
    }

    @Test
    fun footprintsHeatmapLightScreenshot() {
        val collection = FootprintCollectionData(
            mode = FootprintMode.HEATMAP,
            scopeLabel = "全部年份",
            dateFrom = null,
            dateTo = null,
            activityCount = 2,
            visibleActivityCount = 2,
            unsupportedSegmentCount = 0,
            gridSizeM = 100,
            gridCrs = "EPSG:3857",
            countBasis = "distinct_activity_per_cell",
            maxCount = 8,
            tracks = emptyList(),
            heatmapCells = listOf(
                FootprintHeatmapCell(
                    i = 1,
                    j = 1,
                    count = 8,
                    ring = listOf(
                        RoutePoint(121.47, 31.23),
                        RoutePoint(121.48, 31.23),
                        RoutePoint(121.48, 31.24),
                        RoutePoint(121.47, 31.24),
                        RoutePoint(121.47, 31.23),
                    ),
                ),
            ),
        )
        val state = FootprintsUiState(
            mode = FootprintMode.HEATMAP,
            scope = FootprintScope.All,
            selectedYear = 2026,
            content = FootprintsContentState.Content(collection),
            provinces = Loadable.Content(
                ProvinceSummaryData(null, 34, 2, 2, listOf(ProvinceCountData(310000, "上海市", 2))),
            ),
        )
        captureAndAssertSurface("footprints-heatmap-light", darkTheme = false) {
            FootprintsScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, initialMapBasemapStatus = BasemapStatus.Failed)
        }
    }

    @Test
    fun accountDarkScreenshot() {
        val session = StoredAuthSession(
            serverUrl = "https://run.example.test",
            accessToken = "tok-synthetic",
            accessExpiresAt = "2026-12-03T14:30:00Z",
            refreshToken = "ref-synthetic",
            refreshExpiresAt = "2027-03-03T14:00:00Z",
            user = MobileUser(
                id = "99999999-9999-4999-8999-999999999999",
                email = "synthetic@example.test",
                username = "runner1",
                displayName = "合成跑者",
            ),
        )
        captureAndAssertSurface("account-dark", darkTheme = true) {
            AccountScreen(AuthUiState.Authenticated(session = session), {}, {})
        }
    }

    private fun healthScreen(state: com.tingchieh.runnote.ui.health.HealthUiState): @Composable () -> Unit = {
        com.tingchieh.runnote.ui.health.HealthScreen(
            state = state,
            onBack = {}, onRequestPermissions = {}, onManagePermissions = {}, onInstallProvider = {},
            onRetry = {}, onPreviousDay = {}, onNextDay = {},
            zone = java.time.ZoneId.of("Asia/Shanghai"),
        )
    }

    @Test
    fun healthReadyLightScreenshot() =
        captureAndAssertSurface("health_ready_light", false, healthScreen(com.tingchieh.runnote.ui.health.readyHealthState()))

    @Test
    fun healthReadyDarkScreenshot() =
        captureAndAssertSurface("health_ready_dark", true, healthScreen(com.tingchieh.runnote.ui.health.readyHealthState()))

    @Test
    fun healthPermissionLightScreenshot() = captureAndAssertSurface(
        "health_permission_light",
        false,
        healthScreen(
            com.tingchieh.runnote.ui.health.HealthUiState.NeedsPermission(
                com.tingchieh.runnote.ui.health.PermissionPrompt.FIRST_USE,
            ),
        ),
    )

    @Test
    fun offlineActivitiesDarkScreenshot() = captureAndAssertSurface("offline_activities_dark", true) {
        androidx.compose.foundation.layout.Column {
            com.tingchieh.runnote.ui.components.OfflineSyncBanner(
                state = com.tingchieh.runnote.ui.companion.SyncUiState(isOffline = true, lastSuccessAtMs = 1_796_000_000_000L),
                servingCache = true,
                onRetry = {},
            )
            ActivitiesScreen(
                state = ActivitiesUiState(isInitialLoading = false, items = listOf(syntheticActivity()), total = 1),
                onRefresh = {}, onRetry = {}, onSelectCategory = {}, onLoadMore = {}, onActivityClick = {},
            )
        }
    }
}
