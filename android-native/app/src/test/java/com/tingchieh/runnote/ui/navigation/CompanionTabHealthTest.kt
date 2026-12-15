package com.tingchieh.runnote.ui.navigation

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.cache.accountKeyOf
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
import com.tingchieh.runnote.testing.FakeHealthSyncRemote
import com.tingchieh.runnote.testing.FakeMedicationRemote
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.MemoryPrivateHealthStore
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.daily.DailyHealthSupport
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CompanionTabHealthTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val userId = "11111111-1111-4111-8111-111111111111"

    private fun sampleActivity(
        id: String = "act-01",
        title: String = "河畔晨跑",
        category: String = "有氧",
        activityDate: String = "2026-10-13",
    ) = ActivityItem(
        id = id,
        title = title,
        notes = "",
        category = category,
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
        activities: List<ActivityItem> = listOf(
            sampleActivity(id = "act-01", title = "河畔晨跑", category = "有氧", activityDate = "2026-10-13"),
            sampleActivity(id = "act-02", title = "周末长距离", category = "长距离", activityDate = "2026-10-12"),
        ),
        emptyFootprints: Boolean = false,
    ): CompanionRepository = object : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData = SummaryData(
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

        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String) =
            TrendsData(period, dateFrom, dateTo, emptyList())

        override suspend fun getCalendar(year: Int) =
            com.tingchieh.runnote.data.CalendarData(
                year = year,
                metric = "distance",
                days = listOf(
                    com.tingchieh.runnote.data.CalendarDayData(
                        date = "$year-10-13",
                        activityCount = activities.size,
                        distanceM = activities.sumOf { it.distanceM },
                        durationSumSeconds = activities.sumOf { it.elapsedSeconds ?: 0.0 },
                        knownDurationCount = activities.size,
                        missingDurationCount = 0,
                    ),
                ),
                activityCount = activities.size,
                distanceM = activities.sumOf { it.distanceM },
            )

        override suspend fun getStreaks() =
            com.tingchieh.runnote.data.StreaksData(
                today = "2026-10-13",
                currentDays = 2,
                longestDays = 5,
                currentWeeks = 3,
                longestWeeks = 4,
                week = emptyList(),
            )

        override suspend fun getGoals() =
            com.tingchieh.runnote.data.RunningGoalsData(week = 30.0)

        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
            val filtered = if (category == null) activities else activities.filter { it.category == category }
            return ActivityListData(filtered.drop(offset).take(limit), filtered.size, limit, offset)
        }

        override suspend fun getActivityCategories() = listOf("有氧", "长距离")

        override suspend fun getActivityDetail(activityId: String) =
            activities.firstOrNull { it.id == activityId } ?: activities.first()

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
                activityCount = if (emptyFootprints) 0 else activities.size,
                visibleActivityCount = if (emptyFootprints) 0 else activities.size,
                unsupportedSegmentCount = 0,
                gridSizeM = 100,
                gridCrs = "EPSG:3857",
                countBasis = "distinct_activity",
                maxCount = if (emptyFootprints) 0 else 1,
                tracks = if (emptyFootprints || activities.isEmpty()) {
                    emptyList()
                } else {
                    listOf(
                        FootprintTrackFeature(
                            activityId = activities.first().id,
                            segmentIndex = 0,
                            title = activities.first().title,
                            activityDate = activities.first().activityDate,
                            lines = listOf(listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24))),
                        ),
                    )
                },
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
                provinces = listOf(ProvinceCountData(code = 310000, name = "上海市", activityCount = activities.size)),
            )

        override suspend fun getProfile() = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar() = error("unused")
        override suspend fun changeUsername(username: String) = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }

    private fun fakeHealthSource(
        availability: HealthAvailability = HealthAvailability.UNSUPPORTED,
    ): HealthDataSource = object : HealthDataSource {
        override fun availability() = availability
        override suspend fun grantedPermissions() = emptySet<String>()
        override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
    }

    private fun fakeDailyHealthSupport(accountKey: String): DailyHealthSupport {
        val store = MemoryPrivateHealthStore()
        val wellbeing = FakeWellbeingRemote(signedIn = accountKey)
        val medications = FakeMedicationRemote(signedIn = accountKey)
        return DailyHealthSupport(
            wellbeing = wellbeing,
            healthSync = FakeHealthSyncRemote(signedIn = accountKey),
            saver = WellbeingSaver(wellbeing, store),
            drafts = store,
            settingsCache = store,
            isOnline = { true },
            networkAvailable = emptyFlow(),
            medications = medications,
        )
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
    fun healthUnavailableHidesHealthTabAndRemovesTodayAndAccountHealthEntries() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = null,
                        dailyHealthSupport = null,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Three-tab fallback: 今天 / 记录 / 我的 (no 健康 tab)
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_account").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_health").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_footprints").assertDoesNotExist()

        // Today must not show a health entry, while Today footprint card still works
        composeRule.onNodeWithTag("dashboard_open_health").assertDoesNotExist()
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("footprints_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

        // Account must not show a health entry either
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_open_health").assertDoesNotExist()
    }

    @Test
    fun healthTabIsTopLevelWithoutDuplicateBackAndPushedHealthSubpagesReturnToHealthTab() {
        val authSession = session(userId)
        val accountKey = accountKeyOf(authSession)
        val dailySupport = fakeDailyHealthSupport(accountKey)

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(authSession),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        dailyHealthSupport = dailySupport,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Four tabs with Health as top-level tab
        composeRule.onNodeWithTag("nav_tab_health")
            .assertIsDisplayed()
            .assertTextEquals("健康")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("健康")
        composeRule.onNodeWithTag("nav_tab_health").assertIsSelected()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onAllNodesWithTag("health_back").assertCountEquals(0)

        // Push medications -> hides bottom nav, keeps medications_back -> pops back to Health tab
        composeRule.onNodeWithTag("daily_open_medications").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("用药")
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("medications_back").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_health").assertIsSelected()

        // Push trends -> hides bottom nav, keeps trends_back -> pops back to Health tab
        composeRule.onNodeWithTag("daily_open_trends").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("趋势")
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("trends_back").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Push report -> hides bottom nav, keeps report_back -> pops back to Health tab
        composeRule.onNodeWithTag("daily_open_report").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("总结")
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("report_back").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Today's health card switches cleanly to the Health tab (still top-level, no back button)
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_open_health").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_health_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_health").assertIsSelected()
        composeRule.onAllNodesWithTag("health_back").assertCountEquals(0)
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
    }

    @Test
    fun healthOverflowOffersConnectSettingsAndTheExplanationOnlyOnTheHealthTab() {
        val authSession = session(userId)
        val dailySupport = fakeDailyHealthSupport(accountKeyOf(authSession))

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(authSession),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        dailyHealthSupport = dailySupport,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("health_more_button").assertDoesNotExist()

        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("health_more_button").performClick()
        composeRule.onNodeWithTag("health_action_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("health_action_explanation").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("health_privacy_sheet").assertExists()
    }

    @Test
    fun footprintsFromTodayAndRecordsRestoresSourceTabStateOnBack() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. From Today: select a 7-day bar, open Footprints, pop back -> Today keeps selected bar state
        composeRule.onNodeWithTag("today_7day_bar_2").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("today_7day_bar_2").assertIsSelected()

        composeRule.onNodeWithTag("today_footprint_card").performScrollTo()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("today_footprint_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsSelected()
        composeRule.onNodeWithTag("today_7day_bar_2").assertIsSelected()

        // 2. From Records: select category filter, open Footprints from top bar, pop back -> Records keeps filter
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_filter_action").performClick()
        composeRule.onNodeWithTag("filter_sheet_category_长距离").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("filter_sheet_done").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_act-02").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()

        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()
        composeRule.onNodeWithTag("activity_row_act-02").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun recordingPillRemainsVisibleAcrossFourTabsAndPushedFootprintsOnCompactAndMedium() {
        val repo = fakeRepository()
        val health = fakeHealthSource()
        val support = fakeRecordingSupport()
        var boxWidth by mutableStateOf(390.dp)
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    Box(modifier = Modifier.size(boxWidth, 844.dp)) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session(userId)),
                            repository = repo,
                            onRefreshSession = {},
                            onLogout = {},
                            healthDataSource = health,
                            recordingSupport = support,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Start recording and minimize back to shell
        composeRule.onNodeWithTag("nav_record").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_start").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()

        // Visible across all 4 top-level tabs on Compact
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()

        // Visible on pushed Footprints (Compact, bottom nav hidden)
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        // Scroll Dashboard past the fold so the footprint card clears the floating glass dock.
        repeat(2) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("today_footprint_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()

        // Also visible on pushed Footprints at Medium width (NavigationRail hidden)
        boxWidth = 768.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Tapping recording pill on Footprints opens Record; back returns to Footprints
        composeRule.onNodeWithTag("record_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("record_back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
    }

    @Test
    fun repeatedTapOnCurrentTabScrollsToTopWhileTabSwitchPreservesScrollPosition() {
        val multiActivities = (1..15).map { idx ->
            val day = (20 - idx).coerceAtLeast(1).toString().padStart(2, '0')
            sampleActivity(
                id = "act-${idx.toString().padStart(2, '0')}",
                title = "重复点击回顶测试 $idx",
                activityDate = "2026-10-$day",
            )
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(activities = multiActivities),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Activities: scroll down, switch away and back (preserved), then re-tap tab (scrolls to top)
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("activity_row_act-15"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()

        // Switch away to Account and return to Activities -> scroll position is restored, not reset
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_act-15").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_act-01").assertDoesNotExist()

        // Repeated tap on currently selected Activities tab scrolls to top
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_row_act-01").assertIsDisplayed()

        // 2. Dashboard: scroll down, re-tap Dashboard tab -> week card is back at top
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("today_yearly_total").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("today_week_card").assertIsDisplayed()
    }

    @Test
    fun emptyFootprintsOpenActivitiesWorksFromBothRecordsAndTodayWithoutBreakingTodayTab() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(emptyFootprints = true),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Path 1: Records -> Footprints (empty) -> 查看跑步记录 -> returns to Records cleanly
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_empty").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("查看跑步记录").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()

        // Path 2: Today -> Footprints (empty) -> 查看跑步记录 -> Records, and later tapping 今天 shows Today (not Footprints)
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("today_footprint_card").performScrollTo()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("today_footprint_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("footprints_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_empty").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("查看跑步记录").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_activities").assertIsSelected()

        // Switching back to 今天 must restore Today with bottom nav, never orphaned Footprints
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("footprints_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_dashboard").assertIsSelected()
    }

    @Test
    fun startRunShownOnlyOnTodayWhileHiddenOnRecordsHealthAccountAndFootprints() {
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_record").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNodeWithTag("records_filter_action").assertIsDisplayed()

        composeRule.onNodeWithTag("records_footprints_action").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        composeRule.onNodeWithTag("footprints_back").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()

        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
    }

    @Test
    fun healthConnectValuesClearedOnTabSwitchAndNotReadWhileAway() {
        val readCount = AtomicInteger(0)
        var currentSteps = 8_432L
        var readGate: CompletableDeferred<Unit>? = null
        val gatedSource = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = setOf(HealthMetric.STEPS.permission)
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                if (metric != HealthMetric.STEPS) return null
                readCount.incrementAndGet()
                readGate?.await()
                return HealthReading.Steps(currentSteps)
            }
        }
        val authSession = session(userId)
        val accountKey = accountKeyOf(authSession)
        val dailySupport = fakeDailyHealthSupport(accountKey)

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(authSession),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = gatedSource,
                        dailyHealthSupport = dailySupport,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Open Health tab -> Health Connect value loads and displays
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { readCount.get() >= 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("8432 步", useUnmergedTree = true).assertExists()

        // 2. Leave Health tab -> ON_STOP clears in-memory value and no reads happen while away
        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        val readsAfterLeave = readCount.get()
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        assertEquals("Health Connect must not be read while on non-health tabs", readsAfterLeave, readCount.get())

        // 3. Return to Health tab while fresh read is suspended: stale 8432 value must NOT appear
        val nextReadGate = CompletableDeferred<Unit>()
        readGate = nextReadGate
        currentSteps = 9_100L
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("8432 步", useUnmergedTree = true).assertDoesNotExist()

        // 4. Complete fresh read -> new value renders
        nextReadGate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000) { readCount.get() > readsAfterLeave }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9100 步", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h560dp-xxhdpi")
    fun repeatedTapOnHealthAndAccountTabsScrollsToTopWhilePreservingTabSwitchScroll() {
        val authSession = session(userId)
        val accountKey = accountKeyOf(authSession)
        val dailySupport = fakeDailyHealthSupport(accountKey)

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(authSession),
                        repository = fakeRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        dailyHealthSupport = dailySupport,
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Health tab: scroll to bottom -> switch away & back (preserved) -> re-tap Health (scrolls to top)
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        val healthTopBefore = composeRule.onNodeWithTag("daily_date").getBoundsInRoot().top
        repeat(6) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("daily_cloud_card").assertIsDisplayed()
        assertNotEquals(healthTopBefore, composeRule.onNodeWithTag("daily_date").getBoundsInRoot().top)

        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        assertNotEquals(healthTopBefore, composeRule.onNodeWithTag("daily_date").getBoundsInRoot().top)

        composeRule.onNodeWithTag("nav_tab_health").performClick()
        composeRule.waitForIdle()
        assertEquals(healthTopBefore.value, composeRule.onNodeWithTag("daily_date").getBoundsInRoot().top.value, 2f)

        // 2. Account tab: scroll to bottom -> switch away & back (preserved) -> re-tap Account (scrolls to top)
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        val accountTopBefore = composeRule.onNodeWithTag("account_screen_card").getBoundsInRoot().top
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("logout_button").assertIsDisplayed()
        assertNotEquals(accountTopBefore, composeRule.onNodeWithTag("account_screen_card").getBoundsInRoot().top)

        composeRule.onNodeWithTag("nav_tab_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        assertNotEquals(accountTopBefore, composeRule.onNodeWithTag("account_screen_card").getBoundsInRoot().top)

        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.waitForIdle()
        assertEquals(
            accountTopBefore.value,
            composeRule.onNodeWithTag("account_screen_card").getBoundsInRoot().top.value,
            2f,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w390dp-h720dp-mdpi")
    fun topBarHairlineResetsAfterRepeatedTapScrollToTop() {
        val multiActivities = (1..15).map { idx ->
            val day = (20 - idx).coerceAtLeast(1).toString().padStart(2, '0')
            sampleActivity(
                id = "act-${idx.toString().padStart(2, '0')}",
                title = "顶栏颜色复原测试 $idx",
                activityDate = "2026-10-$day",
            )
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, useSystemColor = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session(userId)),
                        repository = fakeRepository(activities = multiActivities),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = fakeHealthSource(HealthAvailability.AVAILABLE),
                        recordingSupport = fakeRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // The bar keeps the paper surface while scrolled; only its bottom hairline appears.
        // Sample in the open bar zone between the title and the Liquid Glass action pills.
        fun sampleTopBarPixel(): Int = samplePixelAt { it.width / 3 to 12 }
        fun sampleHairlinePixel(): Int {
            composeRule.waitForIdle()
            val divider = composeRule.onNodeWithTag("shell_top_bar_divider").fetchSemanticsNode().boundsInRoot
            return samplePixelAt { it.width / 3 to divider.center.y.toInt() }
        }

        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        val restingSurface = sampleTopBarPixel()
        val restingHairline = sampleHairlinePixel()
        assertEquals("Resting top bar shows no hairline", restingSurface, restingHairline)

        // Swipe up so nestedScroll updates pinnedScrollBehavior contentOffset and reveals the hairline
        repeat(3) {
            composeRule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        assertEquals("Top bar must keep the paper surface while scrolled", restingSurface, sampleTopBarPixel())
        assertNotEquals("Top bar hairline should appear after scrolling", restingHairline, sampleHairlinePixel())

        // Repeated tap scrolls to top AND resets pinnedScrollBehavior contentOffset (hairline hidden)
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.waitForIdle()
        assertEquals("Hairline should hide after repeated-tap scroll-to-top", restingHairline, sampleHairlinePixel())
    }

    private fun samplePixelAt(point: (android.view.View) -> Pair<Int, Int>): Int {
        composeRule.waitForIdle()
        var pixel = 0
        composeRule.runOnUiThread {
            val contentRoot = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val target = contentRoot.getChildAt(0) ?: contentRoot
            val bmp = Bitmap.createBitmap(target.width.coerceAtLeast(1), target.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            target.draw(Canvas(bmp))
            val (x, y) = point(target)
            pixel = bmp.getPixel(x, y)
            bmp.recycle()
        }
        return pixel
    }
}
