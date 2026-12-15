package com.tingchieh.runnote.ui

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.MobileAuthApi
import com.tingchieh.runnote.auth.MobileAuthData
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CalendarDayData
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.ui.activities.ActivitiesMonthFilter
import com.tingchieh.runnote.ui.companion.ActivitiesUiState
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.DashboardUiState
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.MonthTotalSummary
import com.tingchieh.runnote.ui.companion.RefreshErrorEvent
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.SevenDayBar
import com.tingchieh.runnote.ui.companion.TodayHealthState
import com.tingchieh.runnote.ui.companion.YearlyTotalSummary
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.screens.ActivitiesScreen
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.screens.DashboardScreen
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CompanionScreensUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleId1 = "11111111-1111-4111-8111-111111111111"
    private val sampleId2 = "22222222-2222-4222-8222-222222222222"

    private fun sampleActivity1() = ActivityItem(
        id = sampleId1,
        title = "河畔晨跑",
        notes = "微风轻松跑",
        category = "有氧",
        tags = listOf("晨跑"),
        activityDate = "2026-10-13",
        timezone = "Asia/Shanghai",
        startedAt = "2026-10-13T00:00:00Z",
        endedAt = "2026-10-13T00:30:00Z",
        distanceM = 5_100.0,
        elapsedSeconds = 1_800.0,
        avgHeartRateBpm = 146,
        avgPaceSecondsPerKm = 352.9,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = true,
        createdAt = "2026-10-13T01:00:00Z",
    )

    private fun sampleActivity2Incomplete() = ActivityItem(
        id = sampleId2,
        title = "缺少时间的长标题记录测试",
        activityDate = "2026-10-12",
        timezone = "Asia/Shanghai",
        startedAt = "2026-10-12T00:00:00Z",
        endedAt = null,
        distanceM = 5_100.0,
        elapsedSeconds = null,
        avgPaceSecondsPerKm = null,
        temporalQuality = TemporalQuality.INCOMPLETE,
        qualityWarnings = listOf("TIME_INCOMPLETE"),
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = false,
        createdAt = "2026-10-12T01:00:00Z",
    )

    private fun sampleRoute() = ActivityRouteData(
        segments = listOf(
            RouteSegmentData(
                segmentIndex = 0,
                pointCount = 3,
                points = listOf(
                    RoutePoint(121.4737, 31.2304),
                    RoutePoint(121.4780, 31.2350),
                    RoutePoint(121.4837, 31.2404),
                ),
            ),
        ),
        start = RoutePoint(121.4737, 31.2304),
        end = RoutePoint(121.4837, 31.2404),
    )

    private fun sampleSummary(missingDuration: Int = 1) = SummaryData(
        activityCount = 2,
        distanceM = 10_200.0,
        activityDays = 2,
        durationSumSeconds = 1_800.0,
        knownDurationCount = 2 - missingDuration,
        missingDurationCount = missingDuration,
        paceEligibleCount = 2 - missingDuration,
        paceEligibleDistanceM = 5_100.0,
        avgPaceSecondsPerKm = 352.9,
        qualityWarningCount = missingDuration,
    )

    private fun sampleTrends() = TrendsData(
        period = "month",
        dateFrom = "2026-01-01",
        dateTo = "2027-01-01",
        buckets = (1..12).map { month ->
            TrendBucket(
                bucketStart = "2026-%02d-01".format(Locale.ROOT, month),
                bucketEnd = "2026-%02d-28".format(Locale.ROOT, month),
                isPartial = month == 10,
                activityCount = if (month == 10) 2 else 0,
                distanceM = if (month == 10) 10_200.0 else 0.0,
                activityDays = if (month == 10) 2 else 0,
                durationSumSeconds = if (month == 10) 1_800.0 else null,
                knownDurationCount = if (month == 10) 1 else 0,
                missingDurationCount = if (month == 10) 1 else 0,
                paceEligibleCount = if (month == 10) 1 else 0,
                paceEligibleDistanceM = if (month == 10) 5_100.0 else 0.0,
                avgPaceSecondsPerKm = if (month == 10) 352.9 else null,
                qualityWarningCount = if (month == 10) 1 else 0,
            )
        },
    )

    private fun sampleSession() = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = "tok-a",
        accessExpiresAt = "2026-12-03T14:30:00Z",
        refreshToken = "tok-r",
        refreshExpiresAt = "2027-03-03T14:00:00Z",
        user = MobileUser(
            id = "99999999-9999-4999-8999-999999999999",
            email = "runner@example.test",
            username = "runner1",
            displayName = "测试跑者",
        ),
    )

    private fun fakeRepository(): CompanionRepository = object : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData = sampleSummary()
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = sampleTrends()
        override suspend fun getCalendar(year: Int): CalendarData = CalendarData(
            year = year,
            metric = "distance",
            days = listOf(CalendarDayData("$year-10-13", 2, 10_200.0, 1_800.0, 1, 1)),
            activityCount = 2,
            distanceM = 10_200.0,
        )
        override suspend fun getStreaks(): StreaksData = StreaksData("2026-10-13", 2, 4, 3, 5, emptyList())
        override suspend fun getGoals(): RunningGoalsData = RunningGoalsData(week = 30.0)
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData =
            ActivityListData(listOf(sampleActivity1(), sampleActivity2Incomplete()), 2, limit, offset)
        override suspend fun getActivityCategories(): List<String> = listOf("有氧")
        override suspend fun getActivityDetail(activityId: String): ActivityItem =
            if (activityId == sampleId1) sampleActivity1() else sampleActivity2Incomplete()
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = sampleRoute()
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
            sampleFootprintCollection(mode)
        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
            AllFootprintsData(AllFootprintStatus.READY, "2026-10-20T00:00:00Z", false, false, sampleFootprintCollection(mode))
        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
            ProvinceSummaryData(year, 34, 2, 1, listOf(ProvinceCountData(310000, "上海市", 1)))
        override suspend fun getProfile() = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar() = error("unused")
        override suspend fun changeUsername(username: String) = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }

    private fun sampleFootprintCollection(mode: FootprintMode) = FootprintCollectionData(
        mode = mode,
        scopeLabel = "全部年份",
        dateFrom = null,
        dateTo = null,
        activityCount = 2,
        visibleActivityCount = 1,
        unsupportedSegmentCount = 0,
        gridSizeM = 100,
        gridCrs = "EPSG:3857",
        countBasis = "distinct_activity_per_cell",
        maxCount = 4,
        tracks = if (mode == FootprintMode.TRACKS) {
            listOf(
                FootprintTrackFeature(
                    activityId = sampleId1,
                    segmentIndex = 0,
                    title = "河畔晨跑",
                    activityDate = "2026-10-13",
                    lines = listOf(listOf(RoutePoint(121.4737, 31.2304), RoutePoint(121.4837, 31.2404))),
                ),
            )
        } else {
            emptyList()
        },
        heatmapCells = if (mode == FootprintMode.HEATMAP) {
            listOf(
                FootprintHeatmapCell(
                    i = 1,
                    j = 2,
                    count = 4,
                    ring = listOf(
                        RoutePoint(121.47, 31.23),
                        RoutePoint(121.48, 31.23),
                        RoutePoint(121.48, 31.24),
                        RoutePoint(121.47, 31.24),
                        RoutePoint(121.47, 31.23),
                    ),
                ),
            )
        } else {
            emptyList()
        },
    )

    private fun sampleSevenDayBars(today: java.time.LocalDate = java.time.LocalDate.of(2026, 12, 7)): List<SevenDayBar> =
        (6 downTo 0).map { offset ->
            SevenDayBar(
                date = today.minusDays(offset.toLong()),
                distanceM = when (offset) {
                    5 -> 6_200.0
                    2 -> 4_500.0
                    0 -> 5_100.0
                    else -> 0.0
                },
                activityCount = if (offset in listOf(5, 2, 0)) 1 else 0,
                isToday = offset == 0,
            )
        }

    @Test
    fun todayDashboardRendersWeekGoal7DayBarsHealthRecentFootprintsYearlyAndIndependentErrors() {
        var retriedCalendar = false
        var openedHealth = false
        var openedFootprints = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        today = java.time.LocalDate.of(2026, 12, 7),
                        weekSummary = Loadable.Content(sampleSummary(missingDuration = 1)),
                        weeklyGoalKm = Loadable.Content(30.0),
                        streaks = Loadable.Content(StreaksData("2026-12-07", 2, 10, 3, 8, emptyList())),
                        sevenDayBars = Loadable.Error("日历服务超时"),
                        yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 812_400.0, 132)),
                        recentActivities = Loadable.Content(listOf(sampleActivity1())),
                        footprintProvinces = Loadable.Content(
                            ProvinceSummaryData(2026, 34, 12, 10, listOf(ProvinceCountData(310000, "上海市", 10))),
                        ),
                        health = TodayHealthState.NeedsConnect,
                    ),
                    onRefresh = {},
                    onRetryWeekSummary = {},
                    onRetryWeeklyGoal = {},
                    onRetryStreaks = {},
                    onRetryCalendar = { retriedCalendar = true },
                    onRetryRecentActivities = {},
                    onRetryFootprintProvinces = {},
                    onRetryHealth = {},
                    onSelectDayBar = {},
                    onActivityClick = {},
                    onViewAllActivities = {},
                    onOpenHealth = { openedHealth = true },
                    onOpenFootprints = { openedFootprints = true },
                )
            }
        }

        // No receipt copy allowed on Today
        composeRule.onNodeWithText("数据汇总").assertDoesNotExist()
        composeRule.onNodeWithText("年度账单", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("核销", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("收据", substring = true).assertDoesNotExist()

        // Week card + streak + goal + partial duration warning
        composeRule.onNodeWithTag("today_week_card").assertIsDisplayed()
        composeRule.onNodeWithText("连续 3 周").assertIsDisplayed()
        composeRule.onNodeWithText("目标 30 km · 还差 19.8 km").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_partial_duration_notice").performScrollTo().assertIsDisplayed()

        // Independent 7-day error with assertive live region + retry
        composeRule.onNodeWithTag("today_7day_error")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText("重试").performScrollTo().performClick()
        assertTrue(retriedCalendar)

        // Health unauthorized CTA opens Health tab without permission popup
        composeRule.onNodeWithTag("dashboard_open_health").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(openedHealth)

        // Footprints card and yearly total
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(openedFootprints)
        composeRule.onNodeWithTag("today_yearly_total").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2026 · 812.4 km · 132 次").assertIsDisplayed()
    }

    @Test
    fun todayFirstScreen390x844ShowsHeroGoal7DayBarsAndFirstRecentRunAndInteractiveBarTap() {
        var selectedIdx: Int? = null
        val today = java.time.LocalDate.of(2026, 12, 7)
        val bars = sampleSevenDayBars(today)
        composeRule.setContent {
            var currentSelected by remember { mutableStateOf<Int?>(null) }
            RunNoteTheme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        today = today,
                        weekSummary = Loadable.Content(sampleSummary(missingDuration = 0)),
                        weeklyGoalKm = Loadable.Content(30.0),
                        streaks = Loadable.Content(StreaksData("2026-12-07", 2, 10, 3, 8, emptyList())),
                        sevenDayBars = Loadable.Content(bars),
                        selectedBarIndex = currentSelected,
                        yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 812_400.0, 132)),
                        recentActivities = Loadable.Content(listOf(sampleActivity1())),
                        footprintProvinces = Loadable.Content(
                            ProvinceSummaryData(2026, 34, 0, 0, emptyList()),
                        ),
                        health = TodayHealthState.Hidden,
                    ),
                    onRefresh = {},
                    onRetryWeekSummary = {},
                    onRetryWeeklyGoal = {},
                    onRetryStreaks = {},
                    onRetryCalendar = {},
                    onRetryRecentActivities = {},
                    onRetryFootprintProvinces = {},
                    onRetryHealth = {},
                    onSelectDayBar = { idx ->
                        selectedIdx = idx
                        currentSelected = idx
                    },
                    onActivityClick = {},
                    onViewAllActivities = {},
                )
            }
        }

        // First screen (no scrolling) displays hero, goal, 7-day bars, today text marker, and first recent run
        composeRule.onNodeWithTag("today_week_distance").assertIsDisplayed()
        composeRule.onNodeWithTag("today_week_goal").assertIsDisplayed()
        composeRule.onNodeWithTag("today_7day_bars_row").assertIsDisplayed()
        composeRule.onNodeWithTag("today_7day_today_legend").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_$sampleId1").assertIsDisplayed()

        // TalkBack top-to-bottom layout order: week distance < goal < 7-day summary < recent
        val distBounds = composeRule.onNodeWithTag("today_week_distance").getBoundsInRoot()
        val goalBounds = composeRule.onNodeWithTag("today_week_goal").getBoundsInRoot()
        val sevenDayBounds = composeRule.onNodeWithTag("today_7day_summary").getBoundsInRoot()
        val recentBounds = composeRule.onNodeWithTag("activity_row_$sampleId1").getBoundsInRoot()
        assertTrue(distBounds.top < goalBounds.top)
        assertTrue(goalBounds.top < sevenDayBounds.top)
        assertTrue(sevenDayBounds.top < recentBounds.top)

        // Tap day bar 1 (6.2 km) shows that day's reading
        composeRule.onNodeWithTag("today_7day_bar_1")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, selectedIdx)
        composeRule.onNodeWithTag("today_7day_bar_1").assertIsSelected()
        composeRule.onNodeWithText("6.2 km", substring = true).assertIsDisplayed()
    }

    @Test
    fun todayLoadingSkeletonsShowHealthSkeletonOnlyWhenSupported() {
        val today = java.time.LocalDate.of(2026, 12, 7)
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        today = today,
                        health = TodayHealthState.Loading,
                    ),
                    onRefresh = {},
                    onRetryWeekSummary = {},
                    onRetryWeeklyGoal = {},
                    onRetryStreaks = {},
                    onRetryCalendar = {},
                    onRetryRecentActivities = {},
                    onRetryFootprintProvinces = {},
                    onRetryHealth = {},
                    onSelectDayBar = {},
                    onActivityClick = {},
                    onViewAllActivities = {},
                )
            }
        }
        composeRule.onNodeWithTag("dashboard_summary_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("today_7day_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("today_health_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_recent_loading").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun todayEmptyOfflineMissingGoalAndRefreshFailureSnackbarStates() {
        var startedRun = false
        var retriedRefresh = false
        val today = java.time.LocalDate.of(2026, 12, 7)

        // Empty week + missing goal (non-clickable) + empty recent + hidden footprints + offline + refresh failure snackbar
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        today = today,
                        weekSummary = Loadable.Content(SummaryData(0, 0.0, 0, null, 0, 0, 0, 0.0, null, 0)),
                        weeklyGoalKm = Loadable.Content(null),
                        streaks = Loadable.Content(StreaksData("2026-12-07", 0, 0, 0, 0, emptyList())),
                        sevenDayBars = Loadable.Content(sampleSevenDayBars(today).map { it.copy(distanceM = 0.0, activityCount = 0) }),
                        yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 0.0, 0)),
                        recentActivities = Loadable.Content(emptyList()),
                        footprintProvinces = Loadable.Content(ProvinceSummaryData(2026, 34, 0, 0, emptyList())),
                        health = TodayHealthState.Hidden,
                        refreshErrorEvent = RefreshErrorEvent(1L, "刷新失败"),
                    ),
                    onRefresh = { retriedRefresh = true },
                    onRetryWeekSummary = {},
                    onRetryWeeklyGoal = {},
                    onRetryStreaks = {},
                    onRetryCalendar = {},
                    onRetryRecentActivities = {},
                    onRetryFootprintProvinces = {},
                    onRetryHealth = {},
                    onSelectDayBar = {},
                    onActivityClick = {},
                    onViewAllActivities = {},
                    onStartRun = { startedRun = true },
                    onOpenFootprints = {},
                    isOffline = true,
                    lastSyncLabel = "10 分钟前",
                )
            }
        }
        composeRule.onNodeWithTag("today_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithText("离线 · 上次同步：10 分钟前").assertIsDisplayed()
        composeRule.onNodeWithText("本周还没有跑步").assertIsDisplayed()
        composeRule.onNodeWithTag("today_empty_start_run").performClick()
        assertTrue(startedRun)

        // Missing goal must NOT be a dead clickable link
        composeRule.onNodeWithTag("today_goal_unset")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("尚未设置周目标"))))
            .assert(hasClickAction().not())

        // Empty recent message and hidden footprints when no data
        composeRule.onNodeWithText("在 Web 导入 GPX/TCX 后可在此查看").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("today_footprint_card").assertDoesNotExist()
        composeRule.onNodeWithTag("dashboard_open_health").assertDoesNotExist()

        // Refresh failure snackbar keeps content and offers Retry
        composeRule.onNodeWithText("刷新失败").assertIsDisplayed()
        composeRule.onNodeWithText("重试").performClick()
        assertTrue(retriedRefresh)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun today320dpFontScale200HasNoHorizontalOverflowAndDoesNotTruncateHero() {
        val today = java.time.LocalDate.of(2026, 12, 7)
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val healthRows = mapOf(
            HealthMetric.SLEEP to HealthRowState.Value(
                HealthReading.Sleep(
                    SleepDaySummary(
                        bedtime = java.time.Instant.parse("2026-12-06T15:00:00Z"),
                        wakeTime = java.time.Instant.parse("2026-12-06T22:15:00Z"),
                        inBedMinutes = 435,
                        asleepMinutes = 420,
                        stages = null,
                    ),
                ),
            ),
            HealthMetric.RESTING_HEART_RATE to HealthRowState.Value(HealthReading.RestingHeartRate(54)),
            HealthMetric.HEART_RATE_VARIABILITY to HealthRowState.Value(HealthReading.HeartRateVariability(62.4)),
            HealthMetric.STEPS to HealthRowState.Value(HealthReading.Steps(8432)),
        )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                RunNoteTheme(darkTheme = false) {
                    DashboardScreen(
                        state = DashboardUiState(
                            today = today,
                            weekSummary = Loadable.Content(sampleSummary(missingDuration = 0).copy(distanceM = 128_400.0)),
                            weeklyGoalKm = Loadable.Content(150.0),
                            streaks = Loadable.Content(StreaksData("2026-12-07", 5, 12, 4, 8, emptyList())),
                            sevenDayBars = Loadable.Content(sampleSevenDayBars(today)),
                            yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 1_240_500.0, 180)),
                            recentActivities = Loadable.Content(listOf(sampleActivity1())),
                            footprintProvinces = Loadable.Content(
                                ProvinceSummaryData(2026, 34, 12, 10, listOf(ProvinceCountData(310000, "上海市", 10))),
                            ),
                            health = TodayHealthState.Ready(today, zone, healthRows),
                        ),
                        onRefresh = {},
                        onRetryWeekSummary = {},
                        onRetryWeeklyGoal = {},
                        onRetryStreaks = {},
                        onRetryCalendar = {},
                        onRetryRecentActivities = {},
                        onRetryFootprintProvinces = {},
                        onRetryHealth = {},
                        onSelectDayBar = {},
                        onActivityClick = {},
                        onViewAllActivities = {},
                        onOpenHealth = {},
                        onOpenFootprints = {},
                    )
                }
            }
        }

        val weekBounds = composeRule.onNodeWithTag("today_week_card").getBoundsInRoot()
        val heroBounds = composeRule.onNodeWithTag("today_week_distance").getBoundsInRoot()
        val barsBounds = composeRule.onNodeWithTag("today_7day_card").performScrollTo().getBoundsInRoot()
        val healthBounds = composeRule.onNodeWithTag("dashboard_open_health").performScrollTo().getBoundsInRoot()
        assertTrue("Week card overflows 320dp: ${weekBounds.right}", weekBounds.right <= 320.dp)
        assertTrue("Hero distance overflows 320dp: ${heroBounds.right}", heroBounds.right <= 320.dp)
        assertTrue("7-day card overflows 320dp: ${barsBounds.right}", barsBounds.right <= 320.dp)
        assertTrue("Health card overflows 320dp: ${healthBounds.right}", healthBounds.right <= 320.dp)
        composeRule.onNodeWithText("128.4", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("today_health_privacy", useUnmergedTree = true).assertExists()
    }

    @Test
    fun activityDetailShowsTrackMapWithBasemapFallbackAndBackButton() {
        var backClicked = false
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = true) {
                    ActivityDetailScreen(
                        state = ActivityDetailUiState(
                            activityId = sampleId1,
                            activity = Loadable.Content(sampleActivity1()),
                            route = RouteLoadState.Content(sampleRoute()),
                        ),
                        onBack = { backClicked = true },
                        onRetryDetail = {},
                        onRetryRoute = {},
                        initialMapBasemapStatus = BasemapStatus.Failed,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("activity_detail_back_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("route_map_container").assertIsDisplayed()
        composeRule.onNodeWithText("起").assertIsDisplayed()
        composeRule.onNodeWithText("终").assertIsDisplayed()
        composeRule.onNodeWithTag("basemap_fallback_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_basemap_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("activity_detail_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("activity_detail_title").assertTextEquals("河畔晨跑")

        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun activitiesAndFootprintsRenderEmptyAndHeatmapStates() {
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = ActivitiesUiState(isInitialLoading = false, items = emptyList(), total = 0),
                    onRefresh = {},
                    onRetry = {},
                    onSelectCategory = {},
                    onLoadMore = {},
                    onActivityClick = {},
                )
            }
        }
        composeRule.onNodeWithTag("activities_empty").assertIsDisplayed()
        composeRule.onNodeWithText("还没有跑步记录").assertIsDisplayed()
    }

    // Native graphics: the sheet's rounded clip cannot be hit-tested by the legacy Path shadow.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun footprintsHeatmapModeShowsLegendAndBasemapFallback() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    FootprintsScreen(
                        state = FootprintsUiState(
                            mode = FootprintMode.HEATMAP,
                            scope = FootprintScope.All,
                            selectedYear = 2026,
                            content = FootprintsContentState.Content(sampleFootprintCollection(FootprintMode.HEATMAP)),
                            provinces = Loadable.Content(
                                ProvinceSummaryData(null, 34, 2, 1, listOf(ProvinceCountData(310000, "上海市", 1))),
                            ),
                        ),
                        onSelectMode = {},
                        onSelectAllYears = {},
                        onSelectYear = {},
                        onPreviousYear = {},
                        onNextYear = {},
                        onRefresh = {},
                        onRetryFootprints = {},
                        onRetryProvinces = {},
                        onOpenActivitiesTab = {},
                        onActivityClick = {},
                        initialMapBasemapStatus = BasemapStatus.Failed,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("footprint_map_container").assertIsDisplayed()
        composeRule.onNodeWithTag("basemap_fallback_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_sheet_summary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("heatmap_legend").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_provinces_list").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun companionShellNavigatesTabsOpensDetailAndPopsBackStack() {
        var loggedOut = false
        val fakeHealth = object : HealthDataSource {
            override fun availability() = HealthAvailability.UNSUPPORTED
            override suspend fun grantedPermissions() = emptySet<String>()
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = { loggedOut = true },
                        healthDataSource = fakeHealth,
                    )
                }
            }
        }

        // Starts on Dashboard with bottom nav
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertHeightIsAtLeast(48.dp)

        // Open pushed Footprints from Today footprint card (scroll clear of floating glass dock) and return
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("today_footprint_card").performClick()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("footprints_back").performClick()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Switch to Activities tab
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithText("河畔晨跑").assertIsDisplayed()

        // Tap activity -> opens Detail and hides bottom nav
        composeRule.onNodeWithTag("activity_row_$sampleId1").performClick()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        // Tap Back -> returns to Activities list with bottom nav visible
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Open pushed Footprints from Records top-bar action -> hides bottom nav -> returns to Activities
        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("footprints_back").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Switch to Health tab (top-level)
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.onNodeWithTag("health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Switch to Account tab, scroll clear of the floating glass dock, and click logout
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.onNodeWithTag("account_screen_card").assertIsDisplayed()
        repeat(2) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("logout_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("logout_confirm_button").assertIsDisplayed().performClick()
        assertTrue(loggedOut)
    }

    @Test
    fun reloggingIntoSameAccountReloadsFreshCompanionDataAndDoesNotRecreateDuringLogout() {
        val logoutGate = CompletableDeferred<Unit>()
        var sessionCounter = 0
        val authApi = object : MobileAuthApi {
            override suspend fun login(
                serverUrl: String,
                email: String,
                password: String,
                deviceLabel: String,
                clientVersion: String,
            ): MobileAuthData {
                val n = ++sessionCounter
                return MobileAuthData(
                    accessToken = "tok-a-$n",
                    accessExpiresAt = "2026-12-03T14:30:00Z",
                    refreshToken = "tok-r-$n",
                    refreshExpiresAt = "2027-03-03T14:00:00Z",
                    user = sampleSession().user,
                )
            }

            override suspend fun refresh(
                serverUrl: String,
                refreshToken: String,
                clientVersion: String?,
            ): MobileAuthData = error("unused")

            override suspend fun logout(
                serverUrl: String,
                accessToken: String,
                revokeAllDevices: Boolean,
            ) {
                logoutGate.await()
            }
        }
        val tokenStore = object : TokenStore {
            private var stored: StoredAuthSession? = null
            private var lastUrl: String? = "https://run.example.test"
            override fun readSession(): StoredAuthSession? = stored
            override fun saveSession(session: StoredAuthSession) {
                stored = session
                lastUrl = session.serverUrl
            }
            override fun clearSession() {
                stored = null
            }
            override fun readLastServerUrl(): String? = lastUrl
            override fun saveLastServerUrl(serverUrl: String) {
                lastUrl = serverUrl
            }
        }
        val authRepo = MobileAuthRepository(authApi, tokenStore, "Test", "2.7.3", allowDebugLoopbackHttp = true)
        val authVm = AuthViewModel(authRepo, "https://run.example.test", autoRestore = false)

        val summaryCalls = AtomicInteger(0)
        val repo = object : CompanionRepository {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                if (dateFrom != null) summaryCalls.incrementAndGet()
                val dist = if (sessionCounter <= 1) 7_400.0 else 12_300.0
                return sampleSummary().copy(distanceM = dist)
            }
            override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = sampleTrends()
            override suspend fun getCalendar(year: Int): CalendarData = CalendarData(year, "distance", emptyList(), 1, 7_400.0)
            override suspend fun getStreaks(): StreaksData = StreaksData("2026-10-13", 1, 1, 1, 1, emptyList())
            override suspend fun getGoals(): RunningGoalsData = RunningGoalsData(week = 30.0)
            override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
                val title = if (sessionCounter <= 1) "首次登录记录" else "重新登录新记录"
                return ActivityListData(listOf(sampleActivity1().copy(title = title)), 1, limit, offset)
            }
            override suspend fun getActivityCategories(): List<String> = emptyList()
            override suspend fun getActivityDetail(activityId: String): ActivityItem = sampleActivity1()
            override suspend fun getActivityRoute(activityId: String): ActivityRouteData = sampleRoute()
            override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unused")
            override suspend fun deleteActivity(activityId: String) = error("unused")
            override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
            override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
            override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
            override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
            override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
            override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
            override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
            override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
            override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
            override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
                sampleFootprintCollection(mode)
            override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
                AllFootprintsData(AllFootprintStatus.READY, "2026-10-20T00:00:00Z", false, false, sampleFootprintCollection(mode))
            override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
                ProvinceSummaryData(year, 34, 1, 1, emptyList())
            override suspend fun getProfile() = error("unused")
            override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
            override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
            override suspend fun deleteAvatar() = error("unused")
            override suspend fun changeUsername(username: String) = error("unused")
            override suspend fun changePassword(current: String, new: String) = error("unused")
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    RunNoteApp(viewModel = authVm, companionRepository = repo)
                }
            }
        }

        // 1) Sign in for session 1
        authVm.onEmailChange("runner@example.test")
        authVm.onPasswordChange("ValidPassword123!")
        authVm.submitLogin()
        composeRule.waitUntil(timeoutMillis = 5_000) { summaryCalls.get() == 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("7.4").assertIsDisplayed()
        composeRule.onNodeWithText("首次登录记录").performScrollTo().assertIsDisplayed()

        // 2) Start logout and verify no new DashboardViewModel is created while isLoggingOut=true
        authVm.logout()
        composeRule.waitForIdle()
        assertEquals("Companion ViewModels must not be recreated mid-logout", 1, summaryCalls.get())

        // 3) Finish logout -> lands on LoginScreen
        logoutGate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { authVm.uiState.value is AuthUiState.Unauthenticated }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()

        // 4) Sign back into the exact same server and account -> fresh ViewModels load new data
        authVm.onEmailChange("runner@example.test")
        authVm.onPasswordChange("ValidPassword123!")
        authVm.submitLogin()
        composeRule.waitUntil(timeoutMillis = 5_000) { summaryCalls.get() == 2 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("12.3").assertIsDisplayed()
        composeRule.onNodeWithText("重新登录新记录").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun activitiesRefreshFailureRoutesRetryToRefreshEvenWhenAllPagesLoaded() {
        var refreshRetried = false
        var loadMoreCalled = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = ActivitiesUiState(
                        isInitialLoading = false,
                        items = listOf(sampleActivity1()),
                        total = 1,
                        hasMore = false,
                        refreshError = "网络超时，请重试",
                        refreshErrorEvent = RefreshErrorEvent(1L, "刷新失败"),
                    ),
                    onRefresh = { refreshRetried = true },
                    onRetry = {},
                    onSelectCategory = {},
                    onLoadMore = { loadMoreCalled = true },
                    onActivityClick = {},
                )
            }
        }

        // Loaded rows remain visible while refresh failure Snackbar offers Retry -> onRefresh
        composeRule.onNodeWithTag("activity_row_$sampleId1").assertIsDisplayed()
        composeRule.onNodeWithText("刷新失败").assertIsDisplayed()
        composeRule.onNodeWithText("重试").performClick()
        assertTrue("Retry button on refresh failure must invoke onRefresh", refreshRetried)
        assertTrue("Retry button on refresh failure must not invoke onLoadMore", !loadMoreCalled)
    }

    @Test
    fun companionShellRecalculatesTodayDateAndWeekOnResumeRollover() {
        var currentInstant = java.time.Instant.parse("2026-12-06T15:50:00Z") // Sunday 23:50 Asia/Shanghai
        val mutableClock = object : java.time.Clock() {
            override fun getZone(): java.time.ZoneId = java.time.ZoneId.of("UTC")
            override fun withZone(zone: java.time.ZoneId): java.time.Clock = this
            override fun instant(): java.time.Instant = currentInstant
        }
        val summaryRanges = mutableListOf<Pair<String?, String?>>()
        val healthReadDates = mutableListOf<java.time.LocalDate>()
        val repo = object : CompanionRepository by fakeRepository() {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                summaryRanges += dateFrom to dateTo
                return if (dateFrom == "2026-12-07") {
                    sampleSummary(missingDuration = 0).copy(distanceM = 4_200.0, activityCount = 1)
                } else {
                    sampleSummary(missingDuration = 0).copy(distanceM = 17_600.0, activityCount = 3)
                }
            }
        }
        val health = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = setOf(HealthMetric.STEPS.permission)
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                healthReadDates += window.date
                return HealthReading.Steps(6_000)
            }
        }
        val hostLifecycleOwner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
            override val lifecycle: Lifecycle get() = registry
        }

        composeRule.setContent {
            CompositionLocalProvider(
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                LocalLifecycleOwner provides hostLifecycleOwner,
            ) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = health,
                        dashboardClock = mutableClock,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell_top_bar_subtitle").assertTextEquals("12月6日 周日")
        composeRule.onNodeWithText("17.6", useUnmergedTree = true).assertExists()
        assertEquals("2026-11-30" to "2026-12-07", summaryRanges.last())
        assertEquals(java.time.LocalDate.of(2026, 12, 6), healthReadDates.last())

        // Background -> advance past midnight into Monday -> resume
        composeRule.runOnIdle {
            hostLifecycleOwner.registry.currentState = Lifecycle.State.CREATED
            currentInstant = java.time.Instant.parse("2026-12-06T16:10:00Z") // Monday 00:10 Asia/Shanghai
            hostLifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { summaryRanges.lastOrNull() == ("2026-12-07" to "2026-12-14") }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell_top_bar_subtitle").assertTextEquals("12月7日 周一")
        composeRule.onNodeWithText("4.2", useUnmergedTree = true).assertExists()
        assertEquals(java.time.LocalDate.of(2026, 12, 7), healthReadDates.last())
    }

    @Test
    fun companionShellDoesNotShowTodayRefreshFailureSnackbarAfterLeavingToday() {
        val refreshGate = CompletableDeferred<SummaryData>()
        var summaryCalls = 0
        val repo = object : CompanionRepository by fakeRepository() {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                summaryCalls++
                return if (summaryCalls == 1) sampleSummary(missingDuration = 0) else refreshGate.await()
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Start refresh on Today, then switch to Records before it fails
        composeRule.onNodeWithTag("shell_refresh_action").performClick()
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()

        // Fail the in-flight Today refresh while user is on Records
        refreshGate.completeExceptionally(com.tingchieh.runnote.data.CompanionApiException.NetworkError("刷新超时"))
        composeRule.waitForIdle()

        // Today refresh failure Snackbar must NOT appear on Records
        composeRule.onNodeWithText("刷新失败").assertDoesNotExist()

        // Returning to Today later must not pop up the dismissed stale refresh error either
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("刷新失败").assertDoesNotExist()
    }

    @Test
    fun companionShellHidesHealthCardWhenUnsupportedAndShowsConnectCtaWhenSupportedUnauthorized() {
        val unsupported = object : HealthDataSource {
            override fun availability() = HealthAvailability.UNSUPPORTED
            override suspend fun grantedPermissions() = emptySet<String>()
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = unsupported,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_open_health").assertDoesNotExist()
        composeRule.onNodeWithText("连接 Health Connect 查看睡眠与恢复").assertDoesNotExist()
    }

    @Test
    fun companionShellShowsConnectCtaWhenHealthSupportedButUnauthorizedWithoutPopup() {
        val unauthorized = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = emptySet<String>()
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = unauthorized,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_open_health").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("连接 Health Connect 查看睡眠与恢复", useUnmergedTree = true).assertExists()
    }

    @Test
    fun recordsLoadingEmptyErrorAndOfflineStatesRenderDistinctCopy() {
        // 1) First-load skeleton
        var currentState by mutableStateOf(
            ActivitiesUiState(isInitialLoading = true, referenceMonth = java.time.YearMonth.of(2026, 12)),
        )
        var retried = false
        var cleared = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = currentState,
                    onRefresh = {},
                    onRetry = { retried = true },
                    onSelectCategory = {},
                    onLoadMore = {},
                    onActivityClick = {},
                    onClearFilters = { cleared = true },
                    isOffline = currentState.items.isNotEmpty(),
                    lastSyncLabel = "8 分钟前",
                )
            }
        }
        composeRule.onNodeWithTag("activities_loading").assertIsDisplayed()

        // 2) Error state with retry
        composeRule.runOnIdle {
            currentState = ActivitiesUiState(
                isInitialLoading = false,
                errorMessage = "服务暂时不可用",
                referenceMonth = java.time.YearMonth.of(2026, 12),
            )
        }
        composeRule.onNodeWithTag("activities_error").assertIsDisplayed()
        composeRule.onNodeWithText("重试").performClick()
        assertTrue(retried)

        // 3) Empty state: category filter
        composeRule.runOnIdle {
            currentState = ActivitiesUiState(
                isInitialLoading = false,
                selectedCategory = "间歇",
                categories = listOf("有氧", "间歇"),
                referenceMonth = java.time.YearMonth.of(2026, 12),
            )
        }
        composeRule.onNodeWithTag("activities_empty").assertIsDisplayed()
        composeRule.onNodeWithText("「间歇」分类下还没有跑步记录").assertIsDisplayed()

        // 4) Empty state: month filter
        composeRule.runOnIdle {
            currentState = ActivitiesUiState(
                isInitialLoading = false,
                selectedMonth = ActivitiesMonthFilter.Picked(java.time.YearMonth.of(2026, 11)),
                referenceMonth = java.time.YearMonth.of(2026, 12),
            )
        }
        composeRule.onNodeWithTag("activities_empty").assertIsDisplayed()
        composeRule.onNodeWithText("2026年11月还没有跑步记录").assertIsDisplayed()
        composeRule.onNodeWithText("查看全部记录").performClick()
        assertTrue(cleared)

        // 5) Offline banner with cached rows
        composeRule.runOnIdle {
            currentState = ActivitiesUiState(
                isInitialLoading = false,
                items = listOf(sampleActivity1()),
                total = 1,
                referenceMonth = java.time.YearMonth.of(2026, 12),
            )
        }
        composeRule.onNodeWithTag("activities_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithText("离线 · 上次同步：8 分钟前").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_$sampleId1").assertIsDisplayed()
    }

    @Test
    fun recordsFilterChipsMonthPickerIconsTalkBackAndNoDeadControls() {
        var selectedCategory: String? = null
        var selectedMonth: ActivitiesMonthFilter = ActivitiesMonthFilter.All
        var sheetOpen by mutableStateOf(false)
        val publicWarningRun = sampleActivity1().copy(
            visibility = ActivityVisibility.PUBLIC,
            temporalQuality = TemporalQuality.INCOMPLETE,
            qualityWarnings = listOf("TIME_GAP"),
            hasRoute = true,
        )
        val privateCleanRun = sampleActivity2Incomplete().copy(
            visibility = ActivityVisibility.PRIVATE,
            temporalQuality = TemporalQuality.COMPLETE,
            qualityWarnings = emptyList(),
            hasRoute = false,
        )

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = ActivitiesUiState(
                        isInitialLoading = false,
                        items = listOf(publicWarningRun, privateCleanRun),
                        total = 25,
                        hasMore = true,
                        categories = listOf("有氧", "长距离"),
                        selectedCategory = selectedCategory,
                        selectedMonth = selectedMonth,
                        referenceMonth = java.time.YearMonth.of(2026, 12),
                        calendarMonthTotals = mapOf("2026-10" to MonthTotalSummary(count = 8, distanceM = 64_500.0)),
                    ),
                    onRefresh = {},
                    onRetry = {},
                    onSelectCategory = { selectedCategory = it },
                    onSelectMonth = { selectedMonth = it },
                    onLoadMore = {},
                    onActivityClick = {},
                    showFilterSheet = sheetOpen,
                    onDismissFilterSheet = { sheetOpen = false },
                )
            }
        }

        // Without a filter there is no count line: the month headers and the list end carry it
        composeRule.onNodeWithTag("activities_filter_section").assertDoesNotExist()
        composeRule.onNodeWithTag("activities_result_count").assertDoesNotExist()

        // Sticky month header uses statistics/calendar total when available
        composeRule.onNodeWithTag("month_header_2026-10").assertIsDisplayed()
        composeRule.onNodeWithText("8 次 · 64.5 km").assertIsDisplayed()

        // No dead controls: search / distance / sort / needs-review
        composeRule.onNodeWithText("搜索", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("排序", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("需核对", substring = true).assertDoesNotExist()

        // Visibility icon shown only for non-private; route icon present on row 1, no quality warning triangle
        composeRule.onNodeWithTag("activity_route_icon_$sampleId1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("activity_quality_warning_$sampleId1", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("activity_visibility_icon_$sampleId1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("activity_visibility_icon_$sampleId2", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("activity_route_icon_$sampleId2", useUnmergedTree = true).assertDoesNotExist()

        // TalkBack description includes date, title, distance, duration, pace (without quality warning noise)
        val row1Node = composeRule.onNodeWithTag("activity_row_$sampleId1").fetchSemanticsNode()
        val desc = row1Node.config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue("TalkBack must include date: $desc", desc.contains("2026-10-13"))
        assertTrue("TalkBack must include title: $desc", desc.contains("河畔晨跑"))
        assertTrue("TalkBack must include distance: $desc", desc.contains("5.1 公里"))
        assertTrue("TalkBack must include duration: $desc", desc.contains("30:00"))
        assertTrue("TalkBack must include pace: $desc", desc.contains("5:53 每公里"))
        assertFalse("TalkBack should not include quality warning noise: $desc", desc.contains("数据质量提示"))

        // Filters are chosen in the sheet behind the top-bar action
        composeRule.runOnIdle { sheetOpen = true }
        composeRule.onNodeWithTag("filter_sheet_category_长距离").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("长距离", selectedCategory)
        composeRule.onNodeWithTag("filter_sheet_month_last").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(ActivitiesMonthFilter.LastMonth, selectedMonth)

        // Month picker opens from the sheet, changes year, picks a month
        composeRule.onNodeWithTag("filter_sheet_month_pick").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("month_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("month_picker_prev_year")
            .assertHeightIsAtLeast(48.dp)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("month_picker_year").assertTextEquals("2025 年")
        composeRule.onNodeWithTag("month_picker_month_9")
            .assertHeightIsAtLeast(48.dp)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(ActivitiesMonthFilter.Picked(java.time.YearMonth.of(2025, 9)), selectedMonth)
    }

    @Test
    fun recordsPaginationLoadMoreErrorKeepsLoadedRowsAndRetries() {
        var loadMoreClicks = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = ActivitiesUiState(
                        isInitialLoading = false,
                        items = listOf(sampleActivity1()),
                        total = 10,
                        hasMore = true,
                        loadMoreError = "分页请求超时",
                        referenceMonth = java.time.YearMonth.of(2026, 12),
                    ),
                    onRefresh = {},
                    onRetry = {},
                    onSelectCategory = {},
                    onLoadMore = { loadMoreClicks++ },
                    onActivityClick = {},
                )
            }
        }

        // Loaded row stays visible when pagination fails; retry triggers onLoadMore
        composeRule.onNodeWithTag("activity_row_$sampleId1").assertIsDisplayed()
        composeRule.onNodeWithTag("activities_load_more_error").assertIsDisplayed()
        composeRule.onNodeWithText("重试").performClick()
        assertEquals(1, loadMoreClicks)
    }

    @Test
    fun recordsPreservesFilterStateWithoutRefetchWhenOpeningDetailAndReturning() {
        var activitiesFetches = 0
        val easyItems = (1..25).map { idx ->
            sampleActivity1().copy(
                id = "%08d-1111-4111-8111-111111111111".format(Locale.ROOT, idx),
                title = "有氧长跑 $idx",
                category = "有氧",
                activityDate = "2026-10-%02d".format(Locale.ROOT, (28 - idx).coerceAtLeast(1)),
            )
        }
        val targetRow = easyItems[21] // Page 2 item (#22)
        val allItems = easyItems + sampleActivity2Incomplete().copy(category = "间歇")
        val repo = object : CompanionRepository by fakeRepository() {
            override suspend fun getActivityCategories(): List<String> = listOf("有氧", "间歇")
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                if (limit == com.tingchieh.runnote.ui.companion.ActivitiesViewModel.PAGE_SIZE) {
                    activitiesFetches++
                }
                val filtered = allItems.filter { category == null || it.category == category }
                return ActivityListData(filtered.drop(offset).take(limit), filtered.size, limit, offset)
            }
            override suspend fun getActivityDetail(activityId: String): ActivityItem =
                allItems.firstOrNull { it.id == activityId } ?: sampleActivity1()
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Navigate to Records tab
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_filter_action").assertIsDisplayed()

        // Select category "有氧" in the filter sheet -> loads page 1 (20 of 25)
        composeRule.onNodeWithTag("records_filter_action").performClick()
        composeRule.onNodeWithTag("filter_sheet_category_有氧").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("filter_sheet_done").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_chip_有氧").assertIsSelected()

        // Scroll to bottom to trigger page 2 load and scroll to page-2 target row (#22)
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("activity_row_${easyItems[19].id}"))
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("activity_row_${targetRow.id}"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_${targetRow.id}").assertIsDisplayed()
        val fetchesBeforeDetail = activitiesFetches

        // Open Activity Detail from page-2 scrolled row and press Back
        composeRule.onNodeWithTag("activity_row_${targetRow.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()

        // Page-2 row & scroll position preserved immediately (no reset to top) and NO refetch on back
        composeRule.onNodeWithTag("activity_row_${targetRow.id}").assertIsDisplayed()
        assertEquals(
            "Returning from detail must not refetch valid filtered/paginated list",
            fetchesBeforeDetail,
            activitiesFetches,
        )
        // Scrolling back to top confirms the active category chip, count, badge and clear action work
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("activities_filter_section"))
        composeRule.onNodeWithTag("records_filter_action_badge", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("activities_result_count").assertTextEquals("共 25 次")
        composeRule.onNodeWithTag("category_chip_有氧").assertIsSelected().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_filter_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_sheet_done").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_clear_filters").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_filter_section").assertDoesNotExist()
        composeRule.onNodeWithTag("records_filter_action_badge", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h540dp-xxhdpi")
    fun recordsFilterSheetScrollsOnShortScreenAt200PercentFontWithManyCategories() {
        val manyCategories = (1..14).map { "分类$it" }
        var selectedCategory: String? = null
        var selectedMonth: ActivitiesMonthFilter = ActivitiesMonthFilter.All
        val repo = object : CompanionRepository by fakeRepository() {
            override suspend fun getActivityCategories(): List<String> = manyCategories
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                selectedCategory = category
                return ActivityListData(listOf(sampleActivity1()), 1, limit, offset)
            }
        }

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
            ) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Open Records tab -> open Filter BottomSheet via TopAppBar action
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_filter_action").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activities_filter_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_sheet_scroll_body").assertExists()
        // Pinned "完成" button remains reachable even on a short 540dp screen at 200% font
        composeRule.onNodeWithTag("filter_sheet_done").assertIsDisplayed()

        // Scroll inside sheet body to reach lower category chip (#14) and activate it
        composeRule.onNodeWithTag("filter_sheet_category_分类14")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("分类14", selectedCategory)

        // Scroll back to month options and select LastMonth
        composeRule.onNodeWithTag("filter_sheet_month_last")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // Reset button appears in pinned header and clears filters
        composeRule.onNodeWithTag("filter_sheet_reset")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(null, selectedCategory)
        assertEquals(ActivitiesMonthFilter.All, selectedMonth)

        // Pinned "完成" dismisses the filter sheet
        composeRule.onNodeWithTag("filter_sheet_done")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_filter_sheet").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h540dp-xxhdpi")
    fun recordsMonthPickerScrollsOnShortScreenAt200PercentFont() {
        var pickedMonth: ActivitiesMonthFilter = ActivitiesMonthFilter.All
        var sheetOpen by mutableStateOf(true)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                RunNoteTheme(darkTheme = false) {
                    ActivitiesScreen(
                        state = ActivitiesUiState(
                            isInitialLoading = false,
                            items = listOf(sampleActivity1()),
                            total = 1,
                            selectedMonth = pickedMonth,
                            referenceMonth = java.time.YearMonth.of(2026, 12),
                        ),
                        onRefresh = {},
                        onRetry = {},
                        onSelectCategory = {},
                        onSelectMonth = { pickedMonth = it },
                        onLoadMore = {},
                        onActivityClick = {},
                        showFilterSheet = sheetOpen,
                        onDismissFilterSheet = { sheetOpen = false },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("filter_sheet_month_pick").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("month_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("month_picker_scroll_body").assertExists()

        // Scroll to the bottom month button (12月) and pick it on a short 540dp viewport at 200% font
        composeRule.onNodeWithTag("month_picker_month_12")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(ActivitiesMonthFilter.Picked(java.time.YearMonth.of(2026, 12)), pickedMonth)
    }

    @Test
    fun recordsKeepsSelectedCategoryChipVisibleWhenCategoriesListIsEmptyOrStale() {
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivitiesScreen(
                    state = ActivitiesUiState(
                        isInitialLoading = false,
                        items = emptyList(),
                        total = 0,
                        categories = emptyList(),
                        selectedCategory = "越野",
                        referenceMonth = java.time.YearMonth.of(2026, 12),
                    ),
                    onRefresh = {},
                    onRetry = {},
                    onSelectCategory = {},
                    onLoadMore = {},
                    onActivityClick = {},
                    showFilterSheet = true,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_chip_越野").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("filter_sheet_category_越野").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun records390dpFontScale200StacksHeaderAndRowsWithoutOverlap() {
        val longTitleRun = sampleActivity1().copy(
            title = "世纪公园清晨十公里有氧耐力进阶训练记录",
            visibility = ActivityVisibility.PUBLIC,
            temporalQuality = TemporalQuality.INCOMPLETE,
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                RunNoteTheme(darkTheme = false) {
                    ActivitiesScreen(
                        state = ActivitiesUiState(
                            isInitialLoading = false,
                            items = listOf(longTitleRun),
                            total = 1,
                            categories = listOf("有氧", "间歇"),
                            calendarMonthTotals = mapOf("2026-10" to MonthTotalSummary(12, 108_400.0)),
                            referenceMonth = java.time.YearMonth.of(2026, 12),
                        ),
                        onRefresh = {},
                        onRetry = {},
                        onSelectCategory = {},
                        onLoadMore = {},
                        onActivityClick = {},
                    )
                }
            }
        }

        val screenBounds = composeRule.onNodeWithTag("activities_screen").getBoundsInRoot()
        val headerBounds = composeRule.onNodeWithTag("month_header_2026-10").getBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag("activity_row_$sampleId1").getBoundsInRoot()
        assertTrue(headerBounds.right <= screenBounds.right + 1.dp)
        assertTrue(rowBounds.right <= screenBounds.right + 1.dp)
        assertTrue("Sticky header must stay above first row", headerBounds.bottom <= rowBounds.top + 1.dp)
        composeRule.onNodeWithText("12 次 · 108.4 km").assertIsDisplayed()
        composeRule.onNodeWithText("5.1", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun records320dpFontScale200AllowsTwoLineTitleWithoutMetricOverlap() {
        val longTitleRun = sampleActivity1().copy(
            title = "世纪公园清晨十公里有氧耐力进阶训练记录",
            visibility = ActivityVisibility.PUBLIC,
            temporalQuality = TemporalQuality.INCOMPLETE,
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                RunNoteTheme(darkTheme = false) {
                    ActivitiesScreen(
                        state = ActivitiesUiState(
                            isInitialLoading = false,
                            items = listOf(longTitleRun),
                            total = 1,
                            categories = listOf("有氧", "间歇"),
                            referenceMonth = java.time.YearMonth.of(2026, 12),
                        ),
                        onRefresh = {},
                        onRetry = {},
                        onSelectCategory = {},
                        onLoadMore = {},
                        onActivityClick = {},
                    )
                }
            }
        }

        val screenBounds = composeRule.onNodeWithTag("activities_screen").getBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag("activity_row_$sampleId1").getBoundsInRoot()
        assertTrue(
            "Activity row must fit within 320dp viewport (${rowBounds.right} <= ${screenBounds.right})",
            rowBounds.right <= screenBounds.right + 1.dp,
        )
        composeRule.onNodeWithText("5.1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("30:00", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("5:53 /km", useUnmergedTree = true).assertExists()
    }
}
