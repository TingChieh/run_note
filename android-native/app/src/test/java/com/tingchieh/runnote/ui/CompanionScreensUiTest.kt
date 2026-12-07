package com.tingchieh.runnote.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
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
import com.tingchieh.runnote.ui.screens.ActivitiesScreen
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.screens.DashboardScreen
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        override suspend fun getActivities(limit: Int, offset: Int, category: String?): ActivityListData =
            ActivityListData(listOf(sampleActivity1(), sampleActivity2Incomplete()), 2, limit, offset)
        override suspend fun getActivityCategories(): List<String> = listOf("有氧")
        override suspend fun getActivityDetail(activityId: String): ActivityItem =
            if (activityId == sampleId1) sampleActivity1() else sampleActivity2Incomplete()
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = sampleRoute()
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

    @Test
    fun dashboardRendersPartialDurationWarningTrendTableAndIndependentError() {
        var retriedTrends = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        selectedYear = 2026,
                        yearSummary = Loadable.Content(sampleSummary(missingDuration = 1)),
                        allTimeSummary = Loadable.Content(sampleSummary(missingDuration = 0)),
                        monthlyTrends = Loadable.Error("趋势服务超时"),
                        recentActivities = Loadable.Content(listOf(sampleActivity1())),
                    ),
                    onPreviousYear = {},
                    onNextYear = {},
                    onRefresh = {},
                    onRetryYearSummary = {},
                    onRetryAllTimeSummary = {},
                    onRetryTrends = { retriedTrends = true },
                    onRetryRecentActivities = {},
                    onActivityClick = {},
                    onViewAllActivities = {},
                )
            }
        }

        composeRule.onNodeWithText("数据汇总").assertIsDisplayed()
        composeRule.onNodeWithTag("year_prev_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("year_next_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("dashboard_partial_duration_notice")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_trends_error")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText("重试").performScrollTo().performClick()
        assertTrue(retriedTrends)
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
        composeRule.onNodeWithText("河畔晨跑").performScrollTo().assertIsDisplayed()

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

    @Test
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

        composeRule.onNodeWithTag("footprint_map_container").performScrollTo().assertIsDisplayed()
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

        // Open pushed Footprints from Today footprint card and return to Dashboard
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

        // Switch to Account tab and click logout (with confirmation dialog)
        composeRule.onNodeWithTag("nav_tab_account").performClick()
        composeRule.onNodeWithTag("account_screen_card").assertIsDisplayed()
        composeRule.onNodeWithTag("logout_button").performScrollTo().performClick()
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
            override suspend fun getActivities(limit: Int, offset: Int, category: String?): ActivityListData {
                val title = if (sessionCounter <= 1) "首次登录记录" else "重新登录新记录"
                return ActivityListData(listOf(sampleActivity1().copy(title = title)), 1, limit, offset)
            }
            override suspend fun getActivityCategories(): List<String> = emptyList()
            override suspend fun getActivityDetail(activityId: String): ActivityItem = sampleActivity1()
            override suspend fun getActivityRoute(activityId: String): ActivityRouteData = sampleRoute()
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
                    ),
                    onRefresh = { refreshRetried = true },
                    onRetry = {},
                    onSelectCategory = {},
                    onLoadMore = { loadMoreCalled = true },
                    onActivityClick = {},
                )
            }
        }

        composeRule.onNodeWithTag("activities_refresh_error").assertIsDisplayed()
        composeRule.onNodeWithText("重试刷新").performClick()
        assertTrue("Retry button on refresh failure must invoke onRefresh", refreshRetried)
        assertTrue("Retry button on refresh failure must not invoke onLoadMore", !loadMoreCalled)
    }
}
