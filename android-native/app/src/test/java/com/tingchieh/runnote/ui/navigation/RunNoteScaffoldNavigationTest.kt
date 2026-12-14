package com.tingchieh.runnote.ui.navigation

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets as AndroidXInsets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FakeClock
import com.tingchieh.runnote.recording.FlushGate
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.inMemoryRecordingDb
import com.tingchieh.runnote.recording.inMemoryRecordingStateDb
import com.tingchieh.runnote.recording.sessionIds
import com.tingchieh.runnote.sync.ActivitySync
import com.tingchieh.runnote.sync.SyncOutcome
import com.tingchieh.runnote.testing.FakeHealthSyncRemote
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.MemoryPrivateHealthStore
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.daily.DailyHealthSupport
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RunNoteScaffoldNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val activityId1 = "11111111-1111-4111-8111-111111111111"

    private fun sampleActivity(
        id: String = activityId1,
        title: String = "河畔晨跑",
        activityDate: String = "2026-10-13",
    ) = ActivityItem(
        id = id,
        title = title,
        notes = "",
        category = "有氧",
        activityDate = activityDate,
        timezone = "Asia/Shanghai",
        startedAt = "${activityDate}T00:00:00Z",
        endedAt = "${activityDate}T00:30:00Z",
        distanceM = 5_100.0,
        elapsedSeconds = 1_800.0,
        avgPaceSecondsPerKm = 352.9,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = true,
        createdAt = "${activityDate}T01:00:00Z",
    )

    private fun fakeRepository(
        activities: List<ActivityItem> = listOf(sampleActivity()),
        onSummaryCall: () -> Unit = {},
    ): CompanionRepository = object : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
            onSummaryCall()
            return SummaryData(
                activityCount = activities.size,
                distanceM = activities.sumOf { it.distanceM },
                activityDays = activities.size,
                durationSumSeconds = activities.sumOf { it.elapsedSeconds ?: 0.0 },
                knownDurationCount = activities.size,
                missingDurationCount = 0,
                paceEligibleCount = activities.size,
                paceEligibleDistanceM = activities.sumOf { it.distanceM },
                avgPaceSecondsPerKm = 352.9,
                qualityWarningCount = 0,
            )
        }
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String) =
            TrendsData(period, dateFrom, dateTo, emptyList())
        override suspend fun getCalendar(year: Int) = com.tingchieh.runnote.data.CalendarData(
            year = year,
            metric = "distance",
            days = emptyList(),
            activityCount = activities.size,
            distanceM = activities.sumOf { it.distanceM },
        )
        override suspend fun getStreaks() = com.tingchieh.runnote.data.StreaksData(
            today = "2026-10-13",
            currentDays = 1,
            longestDays = 2,
            currentWeeks = 2,
            longestWeeks = 3,
            week = emptyList(),
        )
        override suspend fun getGoals() = com.tingchieh.runnote.data.RunningGoalsData(week = 25.0)
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
            val filtered = if (category == null) activities else activities.filter { it.category == category }
            val slice = filtered.drop(offset).take(limit)
            return ActivityListData(slice, filtered.size, limit, offset)
        }
        override suspend fun getActivityCategories() = listOf("有氧")
        override suspend fun getActivityDetail(activityId: String) =
            activities.firstOrNull { it.id == activityId } ?: sampleActivity(id = activityId)
        override suspend fun getActivityRoute(activityId: String) = ActivityRouteData(
            segments = listOf(RouteSegmentData(0, 2, listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)))),
            start = RoutePoint(121.47, 31.23),
            end = RoutePoint(121.48, 31.24),
        )
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload) = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String) = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?) = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int) = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode) =
            FootprintCollectionData(
                mode = mode,
                scopeLabel = "全部年份",
                dateFrom = null,
                dateTo = null,
                activityCount = activities.size,
                visibleActivityCount = activities.size,
                unsupportedSegmentCount = 0,
                gridSizeM = 100,
                gridCrs = "EPSG:3857",
                countBasis = "distinct_activity",
                maxCount = 1,
                tracks = listOf(
                    FootprintTrackFeature(
                        activityId = activities.first().id,
                        segmentIndex = 0,
                        title = activities.first().title,
                        activityDate = activities.first().activityDate,
                        lines = listOf(listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24))),
                    ),
                ),
                heatmapCells = emptyList(),
            )
        override suspend fun getAllFootprints(mode: FootprintMode) =
            AllFootprintsData(AllFootprintStatus.READY, "2026-10-20T00:00:00Z", false, false, getFootprints("", "", mode))
        override suspend fun getFootprintProvinces(year: Int?) =
            ProvinceSummaryData(
                year = year,
                total = 34,
                activityCount = activities.size,
                locatedActivityCount = activities.size,
                provinces = listOf(
                    ProvinceCountData(code = 310000, name = "上海市", activityCount = activities.size - 1),
                    ProvinceCountData(code = 330000, name = "浙江省", activityCount = 1),
                ),
            )
        override suspend fun getProfile() = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar() = error("unused")
        override suspend fun changeUsername(username: String) = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }

    private fun fakeHealthSource(): HealthDataSource = object : HealthDataSource {
        override fun availability() = HealthAvailability.UNSUPPORTED
        override suspend fun grantedPermissions() = emptySet<String>()
        override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
    }

    private fun fakeRecordingSupport(): RecordingSupport {
        val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
        val clock = FakeClock()
        val controller = RecordingController(store, clock, Dispatchers.Unconfined, sessionIds(), "test")
        val uploader = RecordingUploader(
            store,
            object : RecordingUploadSource {
                override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult =
                    error("unused")
            },
            isOnline = { true },
            clock = { clock.wall },
            io = Dispatchers.Unconfined,
            gate = FlushGate(),
        )
        val device = object : DeviceLocationStatus {
            override fun hasFineLocation() = true
            override fun hasCoarseLocation() = true
            override fun hasNotificationPermission() = true
            override fun isLocationEnabled() = true
            override fun gpsLimitedByBatterySaver() = false
        }
        return RecordingSupport(controller, uploader, device, isOnline = { true })
    }

    @Test
    fun windowWidthClassBreakpointsMatchDesignSpec() {
        assertEquals(RunNoteWindowWidthClass.Compact, resolveWindowWidthClass(320.dp))
        assertEquals(RunNoteWindowWidthClass.Compact, resolveWindowWidthClass(390.dp))
        assertEquals(RunNoteWindowWidthClass.Compact, resolveWindowWidthClass(599.dp))
        assertEquals(RunNoteWindowWidthClass.Medium, resolveWindowWidthClass(600.dp))
        assertEquals(RunNoteWindowWidthClass.Medium, resolveWindowWidthClass(768.dp))
        assertEquals(RunNoteWindowWidthClass.Medium, resolveWindowWidthClass(839.dp))
        assertEquals(RunNoteWindowWidthClass.Expanded, resolveWindowWidthClass(840.dp))
        assertEquals(RunNoteWindowWidthClass.Expanded, resolveWindowWidthClass(1440.dp))
    }

    @Test
    fun destinationsReachableWithSelectedStateTopBarTitleAndFabOnCompact() {
        val summaryCalls = mutableIntStateOf(0)
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository { summaryCalls.intValue++ },
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }

        // Compact: NavigationBar shown, NavigationRail absent, TopAppBar heading + FAB shown
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("shell_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_top_bar_title")
            .assertTextEquals("今天")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithTag("nav_record")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开跑")))
        // Compact StartRun lives inside the top app bar; nothing floats over idle content.
        assertNodeInside("nav_record", "shell_top_bar")
        composeRule.onNodeWithTag("recording_return_strip").assertDoesNotExist()

        // Selected state on initial destination
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("nav_tab_activities").assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("nav_tab_health").assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("nav_tab_account").assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        // TopBar refresh action is wired and >=48dp
        val beforeRefresh = summaryCalls.intValue
        composeRule.onNodeWithTag("shell_refresh_action")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        assertTrue(summaryCalls.intValue > beforeRefresh)

        // Navigate across all 4 top-level destinations
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("记录")
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsNotSelected()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNodeWithTag("records_footprints_action")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("足迹地图")))
        composeRule.onNodeWithTag("records_filter_action")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("筛选")))

        // Push Footprints from Records top bar, verify bottom nav hidden, and pop back to Records
        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_title").assertTextEquals("足迹")
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("footprints_back")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()

        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("健康")
        composeRule.onNodeWithTag("nav_tab_health").assertIsSelected()
        composeRule.onNodeWithTag("health_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("health_back").assertCountEquals(0)
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNodeWithTag("shell_refresh_action").assertDoesNotExist()

        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("我的")
        composeRule.onNodeWithTag("nav_tab_account").assertIsSelected()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNodeWithTag("shell_refresh_action").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun mediumWidthSelectsNavigationRailWithLabelsAndHeaderFab() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_record").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsDisplayed().assertTextEquals("今天")
        composeRule.onNodeWithTag("nav_tab_activities").assertIsDisplayed().assertTextEquals("记录")
        composeRule.onNodeWithTag("nav_tab_health").assertIsDisplayed().assertTextEquals("健康")
        composeRule.onNodeWithTag("nav_tab_account").assertIsDisplayed().assertTextEquals("我的")

        // Content is placed to the right of NavigationRail (no overlap)
        val railBounds = composeRule.onNodeWithTag("companion_nav_rail").getBoundsInRoot()
        val topBarBounds = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        assertTrue(railBounds.right <= topBarBounds.left + 1.dp)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun expandedWidthSelectsPermanentNavigationRailWithLabels() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_record").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsDisplayed().assertTextEquals("今天")
        composeRule.onNodeWithTag("nav_tab_activities").assertIsDisplayed().assertTextEquals("记录")
        composeRule.onNodeWithTag("nav_tab_health").assertIsDisplayed().assertTextEquals("健康")
        composeRule.onNodeWithTag("nav_tab_account").assertIsDisplayed().assertTextEquals("我的")
    }

    @Test
    fun predictiveBackNotInterceptedAtRootAndPopsOnceOnPushedRoutes() {
        val manifestInfo = composeRule.activity.packageManager.getApplicationInfo(
            composeRule.activity.packageName,
            PackageManager.GET_META_DATA,
        )
        assertTrue(manifestInfo.flags != 0) // App info resolved in Robolectric

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }

        // At start destination (dashboard), shell must not intercept predictive back
        assertFalse(
            "Start destination must allow system predictive back without interception",
            composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks(),
        )

        // Push Footprints from Today: only ONE footprints_back button (in TopAppBar), back pops once
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo().performClick()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("footprints_back").assertCountEquals(1)
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        assertTrue(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        assertFalse(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())

        // Health is a top-level tab: no back button, bottom nav stays visible, StartRun FAB hidden
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.onNodeWithTag("health_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("health_back").assertCountEquals(0)
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()

        // Navigate to Activities -> Detail -> system back pops once to Activities (not straight to Dashboard)
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activity_row_$activityId1").performClick()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        composeRule.onAllNodesWithTag("activity_detail_back_button").assertCountEquals(1)
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("河畔晨跑")

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun resizingAcrossBreakpointsPreservesScrolledPositionPushedRouteAndBackStack() {
        val multiActivities = (1..15).map { idx ->
            val day = (20 - idx).coerceAtLeast(1).toString().padStart(2, '0')
            sampleActivity(
                id = "act-${idx.toString().padStart(2, '0')}",
                title = "跑步测试 $idx",
                activityDate = "2026-10-$day",
            )
        }
        var boxWidth by mutableStateOf(390.dp)
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    Box(modifier = Modifier.size(boxWidth, 900.dp)) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                            repository = fakeRepository(activities = multiActivities),
                            onRefreshSession = {},
                            onLogout = {},
                            recordingSupport = fakeRecordingSupport(),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertIsDisplayed()

        // Scroll past the top rows before resizing across Compact -> Medium -> Expanded.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("activity_row_act-15"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()

        // Resize Compact -> Medium while scrolled on Activities
        boxWidth = 768.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()

        // Resize Medium -> Expanded, then push detail route from the scrolled row
        boxWidth = 1440.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-15").performClick()

        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("跑步测试 15")
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()

        // Resize Expanded -> Compact while pushed detail sits on top of the back stack
        boxWidth = 390.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        // System back pops detail and restores the scrolled Activities tab
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activity_detail_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()
    }

    @Test
    fun notificationEntryOpensRecordingFullScreenWithoutDuplicateBackStackOrDoubleTopBar() {
        var openRecordingTrigger by mutableIntStateOf(0)
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        recordingSupport = fakeRecordingSupport(),
                        openRecordingRequest = openRecordingTrigger,
                    )
                }
            }
        }

        openRecordingTrigger = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_top_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()

        // Triggering again while already on Record must launchSingleTop (1 back press still returns to Dashboard)
        openRecordingTrigger = 2
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
    }

    @Test
    fun systemBarInsetsAreAppliedOnceWithoutDoublePadding() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }

        // Dispatch realistic status bar (24dp -> 72px at xxhdpi) & nav bar (48dp -> 144px at xxhdpi) insets
        composeRule.runOnUiThread {
            val contentView = composeRule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val rootView = contentView.getChildAt(0) ?: contentView
            val compat = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), AndroidXInsets.of(0, 72, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), AndroidXInsets.of(0, 0, 0, 144))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, compat)
        }
        composeRule.waitForIdle()

        val topBarBounds = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag("dashboard_screen").getBoundsInRoot()
        val bottomNavBounds = composeRule.onNodeWithTag("companion_bottom_nav").getBoundsInRoot()

        val shellBounds = composeRule.onNodeWithTag("companion_shell").getBoundsInRoot()
        // TopAppBar absorbs the 24dp status bar inset (total height ~ 24 + 64 = 88dp) and content starts right below TopAppBar.
        // At the bottom, content extends behind the floating glass dock while the dock itself hovers above the 48dp navigation bar inset.
        assertEquals(0.dp.value, topBarBounds.top.value, 1f)
        assertTrue("TopAppBar should include status bar height", topBarBounds.bottom >= 80.dp)
        assertEquals(topBarBounds.bottom.value, contentBounds.top.value, 1f)
        assertTrue(
            "Content should extend behind floating dock (${contentBounds.bottom} >= ${bottomNavBounds.bottom})",
            contentBounds.bottom >= bottomNavBounds.bottom,
        )
        assertTrue(
            "Floating dock should clear 48dp navigation bar inset (${bottomNavBounds.bottom} <= ${shellBounds.bottom - 48.dp})",
            bottomNavBounds.bottom <= shellBounds.bottom - 48.dp,
        )

        // Open ActivityDetail under shell and verify it does NOT add a second 24dp status-bar inset below TopAppBar
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activity_row_$activityId1").performClick()
        composeRule.waitForIdle()
        val detailTopBar = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        val detailContent = composeRule.onNodeWithTag("activity_detail_screen").getBoundsInRoot()
        assertEquals(detailTopBar.bottom.value, detailContent.top.value, 1f)
    }

    @Test
    fun dynamicColorAppliesToNavigationIndicatorWhileRecordingPillStaysFixedYellow() {
        val support = fakeRecordingSupport()
        val blueLight = lightColorScheme(
            primary = Color(0xFF2855B8),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD9E2FF),
            onPrimaryContainer = Color(0xFF001849),
            secondary = Color(0xFF575E71),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFDCE1FF),
            onSecondaryContainer = Color(0xFF00164F),
            surface = Color(0xFFFAF8FF),
            onSurface = Color(0xFF1A1B21),
            onSurfaceVariant = Color(0xFF44464F),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF4F3FA),
            surfaceContainer = Color(0xFFEEEDF7),
            surfaceContainerHigh = Color(0xFFE8E7EF),
            surfaceContainerHighest = Color(0xFFE2E2EA),
            outline = Color(0xFF757780),
            inverseSurface = Color(0xFF2F3036),
            inverseOnSurface = Color(0xFFF1F0F7),
        )
        var capturedSchemeColor: Color? = null
        var capturedFixedPillColor: Color? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(
                    darkTheme = false,
                    useSystemColor = true,
                    sdkInt = 35,
                    dynamicColorSchemeProvider = { blueLight },
                ) {
                    capturedSchemeColor = MaterialTheme.colorScheme.secondaryContainer
                    capturedFixedPillColor = RunNoteTheme.fixed.recordingPill
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        recordingSupport = support,
                    )
                }
            }
        }

        // Dynamic scheme governs M3 navigation surfaces/indicator while fixed recording pill stays yellow
        assertEquals(Color(0xFFDCE1FF), capturedSchemeColor)
        assertEquals(Color(0xFFF5C519), capturedFixedPillColor)
        composeRule.onNodeWithTag("nav_record").performClick()
        composeRule.onNodeWithTag("record_start").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
    }

    @Test
    fun offlineSyncSurfacesCompactTopBarActionInsteadOfContentBanner() {
        val offlineSupport = OfflineSupport(
            sync = object : ActivitySync {
                override suspend fun sync() = SyncOutcome.Offline(lastSuccessAtMs = 1_796_000_000_000L)
            },
            servingCache = MutableStateFlow(true),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        offlineSupport = offlineSupport,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sync_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("shell_sync_action")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithContentDescription("离线模式", substring = true).assertIsDisplayed()
    }

    @Test
    fun syncFailureSnackbarNeverCoversRecordStartOnFullScreenRecordRoute() {
        val offlineSupport = OfflineSupport(
            sync = object : ActivitySync {
                override suspend fun sync() = SyncOutcome.Failed(
                    message = "网络超时",
                    lastSuccessAtMs = null,
                )
            },
            servingCache = MutableStateFlow(false),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        offlineSupport = offlineSupport,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Failure snackbar surfaces on tabs while shell chrome is visible
        composeRule.onNodeWithTag("shell_snackbar_host").assertIsDisplayed()
        composeRule.onNodeWithText("同步失败：网络超时").assertIsDisplayed()

        // Enter full-screen record route: snackbar must not render over record_start
        composeRule.onNodeWithTag("nav_record").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_start").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("shell_snackbar_host").assertDoesNotExist()
        composeRule.onNodeWithText("同步失败：网络超时").assertDoesNotExist()

        // Starting recording remains unobstructed by shell snackbars
        composeRule.onNodeWithTag("record_start").performClick()
        composeRule.waitForIdle()

        // Leaving full-screen record keeps failure feedback available on shell
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_sync_action").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithContentDescription("同步失败", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("shell_snackbar_host").assertIsDisplayed()
    }

    @Test
    fun offlineAndSyncingTopBarActionExposesPoliteLiveRegionAndSyncingFeedback() {
        val gate = CompletableDeferred<SyncOutcome>()
        val offlineSupport = OfflineSupport(
            sync = object : ActivitySync {
                override suspend fun sync() = gate.await()
            },
            servingCache = MutableStateFlow(true),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        offlineSupport = offlineSupport,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // While sync is in flight, TopAppBar surfaces polite live-region syncing state
        composeRule.onNodeWithTag("shell_sync_action")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithContentDescription("正在同步…").assertIsDisplayed()

        // Completing offline restores interactive retry action with polite live region
        gate.complete(SyncOutcome.Offline(lastSuccessAtMs = 1_796_000_000_000L))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_sync_action")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithContentDescription("离线模式", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun compactAndRailRecordingPillsExposeSingleAccessibleLabelAndClickableRailAction() {
        val support = fakeRecordingSupport()
        var boxWidth by mutableStateOf(390.dp)

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    Box(modifier = Modifier.size(boxWidth, 900.dp)) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                            repository = fakeRepository(),
                            onRefreshSession = {},
                            onLogout = {},
                            recordingSupport = support,
                        )
                    }
                }
            }
        }

        // Start a live recording, then return to shell
        composeRule.onNodeWithTag("nav_record").performClick()
        composeRule.onNodeWithTag("record_start").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()

        // Compact pill reads its Text once without duplicate ContentDescription on parent and
        // responds to semantic OnClick (TalkBack / Switch Access)
        composeRule.onNodeWithTag("recording_return_strip")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertTextContains("● 记录中 · 0.00 km · 返回")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Medium Rail pill exposes a single leaf node with semantic OnClick + Role.Button +
        // ContentDescription (no empty clickable parent or duplicate children) and navigates via OnClick
        boxWidth = 768.dp
        composeRule.waitForIdle()
        val railStrip = composeRule.onNodeWithTag("recording_return_strip")
        assertTrue(
            "Expected Rail recording pill to expose zero child semantics nodes, found ${railStrip.fetchSemanticsNode().children.size}",
            railStrip.fetchSemanticsNode().children.isEmpty(),
        )
        railStrip
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .assert(
                SemanticsMatcher("ContentDescription contains 记录中") { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it.contains("● 记录中 · 0.00 km · 返回") } == true
                },
            )
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
    }

    // Native graphics: the footprints sheet's rounded clip cannot be hit-tested by the legacy shadow.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w390dp-h720dp-xxhdpi")
    fun compactIdlePagesHaveNoFloatingFabAndRecordingPillClearsScrollableTabs() {
        val multiActivities = (1..15).map { idx ->
            val day = (20 - idx).coerceAtLeast(1).toString().padStart(2, '0')
            sampleActivity(
                id = "act-${idx.toString().padStart(2, '0')}",
                title = "清场验证 $idx",
                activityDate = "2026-10-$day",
            )
        }
        val store = MemoryPrivateHealthStore()
        val wellbeing = FakeWellbeingRemote()
        val dailySupport = DailyHealthSupport(
            wellbeing = wellbeing,
            healthSync = FakeHealthSyncRemote(),
            saver = WellbeingSaver(wellbeing, store),
            drafts = store,
            settingsCache = store,
            isOnline = { true },
            networkAvailable = emptyFlow(),
            medications = null,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(activities = multiActivities),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        dailyHealthSupport = dailySupport,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Idle Compact pages: StartRun sits in the top bar, nothing floats, and the last rows end
        // right above the bottom navigation (no FAB dead zone).
        assertNodeInside("nav_record", "shell_top_bar")
        composeRule.onNodeWithTag("recording_return_strip").assertDoesNotExist()
        val bottomNavTop = composeRule.onNodeWithTag("companion_bottom_nav").getBoundsInRoot().top

        // 1. Dashboard bottom-most content scrolls fully into view above the bottom navigation
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        val dashBottomRow = composeRule.onNodeWithTag("today_yearly_total").getBoundsInRoot()
        assertTrue(
            "Expected scrolled Dashboard bottom row (${dashBottomRow.bottom}) above bottom nav ($bottomNavTop)",
            dashBottomRow.bottom <= bottomNavTop,
        )
        assertTrue(
            "Idle Dashboard must not reserve the old FAB clearance (gap ${bottomNavTop - dashBottomRow.bottom})",
            bottomNavTop - dashBottomRow.bottom < 56.dp,
        )

        // 2. Activities last row scrolls fully into view and nav_record is absent on Records
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("activities_all_loaded"))
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        val actLastRow = composeRule.onNodeWithTag("activity_row_act-15").getBoundsInRoot()
        assertTrue(
            "Expected scrolled Activities last row (${actLastRow.bottom}) above bottom nav ($bottomNavTop)",
            actLastRow.bottom <= bottomNavTop,
        )

        // Start a live recording from Today so the pill floats on every top-level tab and Footprints
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_start").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        val pillBoundsOnTabs = composeRule.onNodeWithTag("recording_return_strip").getBoundsInRoot()

        // 2b. While recording, Dashboard and Activities bottom rows clear the floating pill again
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        val dashBottomWhileRecording = composeRule.onNodeWithTag("today_yearly_total").getBoundsInRoot()
        assertTrue(
            "Expected Dashboard bottom row (${dashBottomWhileRecording.bottom}) above recording pill (${pillBoundsOnTabs.top})",
            dashBottomWhileRecording.bottom <= pillBoundsOnTabs.top,
        )
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("activities_all_loaded"))
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        val actLastWhileRecording = composeRule.onNodeWithTag("activity_row_act-15").getBoundsInRoot()
        assertTrue(
            "Expected Activities last row (${actLastWhileRecording.bottom}) above recording pill (${pillBoundsOnTabs.top})",
            actLastWhileRecording.bottom <= pillBoundsOnTabs.top,
        )

        // 3. Health tab bottom card clears above the Compact recording pill when scrolled to bottom
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        repeat(6) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("daily_cloud_card").assertIsDisplayed()
        val healthBottomBounds = composeRule.onNodeWithTag("daily_cloud_card").getBoundsInRoot()
        assertTrue(
            "Expected scrolled Health bottom card (${healthBottomBounds.bottom}) above recording pill (${pillBoundsOnTabs.top})",
            healthBottomBounds.bottom <= pillBoundsOnTabs.top,
        )

        // 4. Account logout button clears above the Compact recording pill when scrolled to bottom
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        repeat(2) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        val logoutBounds = composeRule.onNodeWithTag("logout_button").getBoundsInRoot()
        assertTrue(
            "Expected scrolled Account logout button (${logoutBounds.bottom}) above recording pill (${pillBoundsOnTabs.top})",
            logoutBounds.bottom <= pillBoundsOnTabs.top,
        )

        // 5. Pushed Footprints bottom control clears above the Compact recording pill when scrolled to bottom
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.waitForIdle()
        val pillBoundsOnFootprints = composeRule.onNodeWithTag("recording_return_strip").getBoundsInRoot()
        composeRule.onNodeWithTag("footprints_sheet_summary").performClick()
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("footprints_notes_toggle").assertIsDisplayed()
        val footprintsNotesBounds = composeRule.onNodeWithTag("footprints_notes_toggle").getBoundsInRoot()
        assertTrue(
            "Expected scrolled Footprints notes toggle (${footprintsNotesBounds.bottom}) above recording pill (${pillBoundsOnFootprints.top})",
            footprintsNotesBounds.bottom <= pillBoundsOnFootprints.top,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun compactAndMediumRenderExactlyOneStartRunNodeOnToday() {
        var boxWidth by mutableStateOf(390.dp)
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    Box(modifier = Modifier.size(boxWidth, 900.dp)) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                            repository = fakeRepository(),
                            onRefreshSession = {},
                            onLogout = {},
                            healthDataSource = fakeHealthSource(),
                            recordingSupport = fakeRecordingSupport(),
                        )
                    }
                }
            }
        }

        fun assertSingleStartRunInTopBar() {
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("nav_record").assertCountEquals(1)
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
            assertNodeInside("nav_record", "shell_top_bar")
        }

        assertSingleStartRunInTopBar()

        for (width in listOf(768.dp, 1440.dp)) {
            boxWidth = width
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("nav_record").assertCountEquals(1)
            val rail = composeRule.onNodeWithTag("companion_nav_rail").getBoundsInRoot()
            val record = composeRule.onNodeWithTag("nav_record").assertIsDisplayed().getBoundsInRoot()
            assertTrue(
                "Rail StartRun ($record) must sit inside the rail ($rail) at $width",
                record.left >= rail.left && record.right <= rail.right,
            )
            val topBar = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
            assertTrue("Top bar must start right of the rail at $width", topBar.left >= rail.right - 1.dp)
        }

        boxWidth = 390.dp
        assertSingleStartRunInTopBar()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xxhdpi")
    fun narrowHighFontScaleTopBarsCollapseToIconActionsWithoutOverlap() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = base.density, fontScale = 2.0f),
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
            ) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        fun assertNoOverlap(tags: List<String>) {
            val bounds = tags.map { tag ->
                tag to composeRule.onNodeWithTag(tag)
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                    .getBoundsInRoot()
            }
            val topBar = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
            bounds.forEach { (tag, b) ->
                assertTrue("$tag ($b) must stay inside the top bar ($topBar)", b.right <= topBar.right + 1.dp && b.left >= topBar.left)
            }
            bounds.zipWithNext().forEach { (a, b) ->
                assertTrue("${a.first} (${a.second}) overlaps ${b.first} (${b.second})", a.second.right <= b.second.left + 1.dp)
            }
        }

        // Today: StartRun collapses to an icon pill that keeps its accessible name.
        composeRule.onNodeWithTag("nav_record")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开跑")))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        assertNoOverlap(listOf("shell_refresh_action", "nav_record"))

        // Records: 足迹 / 筛选 fall back to icon buttons with full descriptions.
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_footprints_action")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        composeRule.onNodeWithContentDescription("足迹地图").assertExists()
        composeRule.onNodeWithContentDescription("筛选").assertExists()
        assertNoOverlap(listOf("records_footprints_action", "records_filter_action", "shell_refresh_action"))
    }

    private fun assertNodeInside(childTag: String, parentTag: String) {
        val child = composeRule.onNodeWithTag(childTag).getBoundsInRoot()
        val parent = composeRule.onNodeWithTag(parentTag).getBoundsInRoot()
        assertTrue(
            "$childTag ($child) should be inside $parentTag ($parent)",
            child.top >= parent.top - 1.dp && child.bottom <= parent.bottom + 1.dp &&
                child.left >= parent.left - 1.dp && child.right <= parent.right + 1.dp,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun wellbeingTrendsRouteOpensFromDailyHealthWithoutMedicationsAndReturns() {
        val store = MemoryPrivateHealthStore()
        val wellbeing = FakeWellbeingRemote()
        val dailySupport = DailyHealthSupport(
            wellbeing = wellbeing,
            healthSync = FakeHealthSyncRemote(),
            saver = WellbeingSaver(wellbeing, store),
            drafts = store,
            settingsCache = store,
            isOnline = { true },
            networkAvailable = emptyFlow(),
            medications = null,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        dailyHealthSupport = dailySupport,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("健康")
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onAllNodesWithTag("health_back").assertCountEquals(0)
        composeRule.onNodeWithTag("daily_medications_card").assertDoesNotExist()
        composeRule.onNodeWithTag("daily_open_trends").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("趋势")
        composeRule.onNodeWithTag("wellbeing_trends_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        composeRule.onNodeWithTag("trends_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun wellbeingReportRouteOpensFromDailyAndTrendsAndReturns() {
        val store = MemoryPrivateHealthStore()
        val wellbeing = FakeWellbeingRemote()
        val dailySupport = DailyHealthSupport(
            wellbeing = wellbeing,
            healthSync = FakeHealthSyncRemote(),
            saver = WellbeingSaver(wellbeing, store),
            drafts = store,
            settingsCache = store,
            isOnline = { true },
            networkAvailable = emptyFlow(),
            medications = null,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        dailyHealthSupport = dailySupport,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Open from Health tab (daily screen)
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_open_report").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("总结")
        composeRule.onNodeWithTag("wellbeing_report_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        composeRule.onNodeWithTag("report_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // 2. Open from trends screen and return via system back
        composeRule.onNodeWithTag("daily_open_trends").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trends_open_report").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("总结")
        composeRule.onNodeWithTag("wellbeing_report_screen").assertIsDisplayed()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wellbeing_trends_screen").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun floatingDockPressAndDragSwitchesTabOnRelease() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("今天")

        composeRule.onNodeWithTag("companion_bottom_nav").performTouchInput {
            swipe(
                start = Offset(width * 0.15f, height * 0.5f),
                end = Offset(width * 0.85f, height * 0.5f),
                durationMillis = 320L,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("我的")
    }
}
