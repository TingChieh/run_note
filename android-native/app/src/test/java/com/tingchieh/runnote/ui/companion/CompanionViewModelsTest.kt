package com.tingchieh.runnote.ui.companion

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.Avatar
import com.tingchieh.runnote.data.CompanionApiException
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
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.map.BasemapChoice
import com.tingchieh.runnote.map.MapViewport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class CompanionViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleActivity(
        id: String = "11111111-1111-4111-8111-111111111111",
        title: String = "河畔晨跑",
        hasRoute: Boolean = true,
    ) = ActivityItem(
        id = id,
        title = title,
        activityDate = "2026-10-13",
        timezone = "Asia/Shanghai",
        startedAt = "2026-10-13T00:00:00Z",
        endedAt = "2026-10-13T00:30:00Z",
        distanceM = 5_100.0,
        elapsedSeconds = 1_800.0,
        avgPaceSecondsPerKm = 352.9,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = hasRoute,
        createdAt = "2026-10-13T01:00:00Z",
    )

    private fun sampleSummary(distanceM: Double = 10_200.0, count: Int = 2) = SummaryData(
        activityCount = count,
        distanceM = distanceM,
        activityDays = count,
        durationSumSeconds = 3_600.0,
        knownDurationCount = count,
        missingDurationCount = 0,
        paceEligibleCount = count,
        paceEligibleDistanceM = distanceM,
        avgPaceSecondsPerKm = 352.9,
        qualityWarningCount = 0,
    )

    private open class FakeCompanionRepository : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData = sampleSummaryStub()
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData =
            TrendsData(period, dateFrom, dateTo, emptyList())
        override suspend fun getCalendar(year: Int): com.tingchieh.runnote.data.CalendarData =
            com.tingchieh.runnote.data.CalendarData(year, "distance", emptyList(), 0, 0.0)
        override suspend fun getStreaks(): com.tingchieh.runnote.data.StreaksData =
            com.tingchieh.runnote.data.StreaksData("2026-10-13", 0, 0, 0, 0, emptyList())
        override suspend fun getGoals(): com.tingchieh.runnote.data.RunningGoalsData =
            com.tingchieh.runnote.data.RunningGoalsData()
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData =
            ActivityListData(emptyList(), 0, limit, offset)
        override suspend fun getActivityCategories(): List<String> = emptyList()
        override suspend fun getActivityDetail(activityId: String): ActivityItem = error("unimplemented")
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData =
            ActivityRouteData(emptyList(), null, null)
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unimplemented")
        override suspend fun deleteActivity(activityId: String) = error("unimplemented")
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData =
            com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData =
            error("unimplemented")
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData =
            com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
            FootprintCollectionData(mode, "2026", dateFrom, dateTo, 0, 0, 0, 100, "EPSG:3857", "distinct_activity_per_cell", 0, emptyList(), emptyList())
        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
            AllFootprintsData(AllFootprintStatus.READY, null, false, false, getFootprints("2026-01-01", "2027-01-01", mode))
        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
            ProvinceSummaryData(year, 34, 0, 0, emptyList())
        override suspend fun getProfile(): UserProfile = error("unimplemented")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile = error("unimplemented")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = error("unimplemented")
        override suspend fun deleteAvatar(): Avatar = error("unimplemented")
        override suspend fun changeUsername(username: String): UserProfile = error("unimplemented")
        override suspend fun changePassword(current: String, new: String) = error("unimplemented")

        private fun sampleSummaryStub() = SummaryData(0, 0.0, 0, null, 0, 0, 0, 0.0, null, 0)
    }

    @Test
    fun dashboardIsolatesSectionFailuresAndDiscardsStaleResponses() = runTest {
        val slowFirstSummary = CompletableDeferred<SummaryData>()
        var summaryCalls = 0
        val repo = object : FakeCompanionRepository() {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                summaryCalls += 1
                return if (summaryCalls == 1) {
                    slowFirstSummary.await()
                } else {
                    sampleSummary(distanceM = 4_000.0, count = 1)
                }
            }

            override suspend fun getCalendar(year: Int): com.tingchieh.runnote.data.CalendarData {
                throw CompanionApiException.NetworkError("日历接口超时")
            }

            override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData =
                ActivityListData(listOf(sampleActivity()), 1, limit, offset)
        }

        val clock = java.time.Clock.fixed(java.time.Instant.parse("2026-12-07T02:00:00Z"), java.time.ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock, autoLoad = true)
        runCurrent()
        // Trigger a retry before the first slow response finishes
        vm.retryWeekSummary()
        advanceUntilIdle()

        // Summary & recent succeed while calendar fails independently
        assertTrue(vm.uiState.value.weekSummary is Loadable.Content)
        assertTrue(vm.uiState.value.recentActivities is Loadable.Content)
        assertTrue(vm.uiState.value.sevenDayBars is Loadable.Error)
        assertEquals(4_000.0, (vm.uiState.value.weekSummary as Loadable.Content).data.distanceM, 0.01)

        // Completing stale first response must NOT overwrite newer data
        slowFirstSummary.complete(sampleSummary(distanceM = 99_999.0, count = 99))
        advanceUntilIdle()
        assertEquals(4_000.0, (vm.uiState.value.weekSummary as Loadable.Content).data.distanceM, 0.01)
    }

    @Test
    fun activitiesViewModelSupportsPaginationErrorRecoveryAndCategoryReset() = runTest {
        var failPage2 = true
        val repo = object : FakeCompanionRepository() {
            override suspend fun getActivityCategories(): List<String> = listOf("有氧", "间歇")
            override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
                if (category == "间歇") {
                    return ActivityListData(emptyList(), 0, limit, offset)
                }
                if (offset == 0) {
                    return ActivityListData(
                        items = listOf(sampleActivity("11111111-1111-4111-8111-111111111111", "第 1 条")),
                        total = 2,
                        limit = limit,
                        offset = 0,
                    )
                }
                if (failPage2) {
                    throw CompanionApiException.NetworkError("分页网络错误")
                }
                return ActivityListData(
                    items = listOf(sampleActivity("22222222-2222-4222-8222-222222222222", "第 2 条")),
                    total = 2,
                    limit = limit,
                    offset = offset,
                )
            }
        }

        val vm = ActivitiesViewModel(repo, autoLoad = true)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.hasMore)

        // Load more fails, keeping existing item
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.items.size)
        assertEquals("分页网络错误", vm.uiState.value.loadMoreError)

        // Retry load more succeeds
        failPage2 = false
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.hasMore)
        assertNull(vm.uiState.value.loadMoreError)

        // Switching to empty category resets list
        vm.selectCategory("间歇")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isEmpty)
    }

    @Test
    fun activityDetailHandlesPartialRouteFailureAndNoRouteActivities() = runTest {
        var failRoute = true
        var routeCalls = 0
        val repo = object : FakeCompanionRepository() {
            override suspend fun getActivityDetail(activityId: String): ActivityItem =
                sampleActivity(id = activityId, hasRoute = activityId.startsWith("1"))

            override suspend fun getActivityRoute(activityId: String): ActivityRouteData {
                routeCalls += 1
                if (failRoute) throw CompanionApiException.ServerError(503, null, "轨迹服务暂不可用")
                return ActivityRouteData(
                    segments = listOf(RouteSegmentData(0, 2, listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)))),
                    start = RoutePoint(121.47, 31.23),
                    end = RoutePoint(121.48, 31.24),
                )
            }
        }

        // Route-enabled activity: route fails while detail metrics stay loaded
        val vmWithRoute = ActivityDetailViewModel("11111111-1111-4111-8111-111111111111", repo)
        advanceUntilIdle()
        assertTrue(vmWithRoute.uiState.value.activity is Loadable.Content)
        assertTrue(vmWithRoute.uiState.value.route is RouteLoadState.Error)

        // Retry route recovers
        failRoute = false
        vmWithRoute.retryRoute()
        advanceUntilIdle()
        assertTrue(vmWithRoute.uiState.value.route is RouteLoadState.Content)

        // Manual activity (hasRoute = false): never calls /route
        val beforeCalls = routeCalls
        val vmNoRoute = ActivityDetailViewModel("22222222-2222-4222-8222-222222222222", repo)
        advanceUntilIdle()
        assertEquals(RouteLoadState.NoRoute, vmNoRoute.uiState.value.route)
        assertEquals(beforeCalls, routeCalls)
    }

    @Test
    fun footprintsViewModelHandlesPendingSnapshotModeSwitchAndProvincesError() = runTest {
        val repo = object : FakeCompanionRepository() {
            override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
                if (mode == FootprintMode.TRACKS) {
                    AllFootprintsData(AllFootprintStatus.PENDING, null, true, false, null)
                } else {
                    AllFootprintsData(
                        status = AllFootprintStatus.READY,
                        generatedAt = "2026-10-20T00:00:00Z",
                        refreshing = false,
                        refreshFailed = false,
                        result = FootprintCollectionData(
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
                            maxCount = 4,
                            tracks = emptyList(),
                            heatmapCells = emptyList(),
                        ),
                    )
                }

            override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
                FootprintCollectionData(
                    mode = mode,
                    scopeLabel = "2026",
                    dateFrom = dateFrom,
                    dateTo = dateTo,
                    activityCount = 1,
                    visibleActivityCount = 1,
                    unsupportedSegmentCount = 0,
                    gridSizeM = 100,
                    gridCrs = "EPSG:3857",
                    countBasis = "distinct_activity_per_cell",
                    maxCount = 1,
                    tracks = listOf(
                        FootprintTrackFeature(
                            activityId = "11111111-1111-4111-8111-111111111111",
                            segmentIndex = 0,
                            title = "河畔晨跑",
                            activityDate = "2026-10-13",
                            lines = listOf(listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24))),
                        ),
                    ),
                    heatmapCells = emptyList(),
                )

            override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData {
                if (year == null) throw CompanionApiException.NetworkError("省份统计失败")
                return ProvinceSummaryData(year, 34, 1, 1, listOf(ProvinceCountData(310000, "上海市", 1)))
            }
        }

        val vm = FootprintsViewModel(repo, initialYear = 2026)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.content is FootprintsContentState.PendingSnapshot)
        assertTrue(vm.uiState.value.provinces is Loadable.Error)

        // Switch to heatmap in All scope
        vm.selectMode(FootprintMode.HEATMAP)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.content is FootprintsContentState.Content)

        // Switch to specific year
        vm.selectYear(2026)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.provinces is Loadable.Content)
        assertEquals(1, (vm.uiState.value.provinces as Loadable.Content).data.provinces.size)
    }

    @Test
    fun footprintsViewStateOutlivesModeRangeAndRefresh() = runTest {
        val vm = FootprintsViewModel(FakeCompanionRepository(), initialYear = 2026)
        advanceUntilIdle()
        val chosen = MapViewport(latitude = 31.23, longitude = 121.47, zoom = 13.0)
        val viewState = vm.viewState
        viewState.camera.viewport = chosen
        viewState.sheetExpanded = true
        viewState.basemap = BasemapChoice.LIBERTY

        vm.selectMode(FootprintMode.HEATMAP)
        advanceUntilIdle()
        vm.selectYear(2025)
        advanceUntilIdle()
        vm.previousYear()
        vm.selectAllYears()
        vm.refresh()
        advanceUntilIdle()

        assertTrue(vm.viewState === viewState)
        assertEquals(chosen, viewState.camera.viewport)
        assertTrue(viewState.sheetExpanded)
        assertEquals(BasemapChoice.LIBERTY, viewState.basemap)
        // A new session gets a new ViewModel, so no camera position carries across accounts.
        assertNull(FootprintsViewModel(FakeCompanionRepository(), autoLoad = false).viewState.camera.viewport)
    }

    @Test
    fun apiDateParametersAlwaysUseAsciiDigitsRegardlessOfDeviceLocale() = runTest {
        val originalLocale = Locale.getDefault()
        val capturedRanges = mutableListOf<Pair<String?, String?>>()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val repo = object : FakeCompanionRepository() {
                override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                    if (dateFrom != null || dateTo != null) capturedRanges.add(dateFrom to dateTo)
                    return sampleSummary()
                }

                override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData {
                    capturedRanges.add(dateFrom to dateTo)
                    return TrendsData(period, dateFrom, dateTo, emptyList())
                }

                override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData {
                    capturedRanges.add(dateFrom to dateTo)
                    return super.getFootprints(dateFrom, dateTo, mode)
                }
            }

            val fixedClock = java.time.Clock.fixed(
                java.time.Instant.parse("2026-12-07T02:00:00Z"),
                java.time.ZoneId.of("Asia/Shanghai"),
            )
            DashboardViewModel(repo, timezoneId = "Asia/Shanghai", clock = fixedClock, autoLoad = true)
            val fpVm = FootprintsViewModel(repo, initialYear = 2026, autoLoad = false)
            fpVm.selectYear(2026)
            advanceUntilIdle()

            assertEquals(2, capturedRanges.size)
            assertEquals("2026-12-07" to "2026-12-14", capturedRanges[0])
            assertEquals("2026-01-01" to "2027-01-01", capturedRanges[1])
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun refreshFailureWhileLoadMoreInFlightClearsPaginationBusyState() = runTest(testDispatcher) {
        val loadMoreStarted = CompletableDeferred<Unit>()
        val releaseLoadMore = CompletableDeferred<Unit>()
        var failRefresh = false
        var loadMoreAttempts = 0

        val repo = object : FakeCompanionRepository() {
            override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
                if (offset == 0) {
                    if (failRefresh) {
                        throw CompanionApiException.NetworkError("刷新超时")
                    }
                    return ActivityListData(
                        items = listOf(sampleActivity("act-1")),
                        total = 2,
                        limit = limit,
                        offset = 0,
                    )
                }
                loadMoreAttempts += 1
                if (loadMoreAttempts == 1) {
                    loadMoreStarted.complete(Unit)
                    releaseLoadMore.await()
                }
                return ActivityListData(
                    items = listOf(sampleActivity("act-2")),
                    total = 2,
                    limit = limit,
                    offset = offset,
                )
            }
        }

        val vm = ActivitiesViewModel(repo, autoLoad = true)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.hasMore)

        // Start pagination and suspend it in flight
        vm.loadMore()
        runCurrent()
        loadMoreStarted.await()
        assertTrue(vm.uiState.value.isLoadingMore)

        // Pull-to-refresh supersedes pagination and fails
        failRefresh = true
        vm.refresh()
        runCurrent()

        assertFalse("Superseding refresh failure must clear isLoadingMore", vm.uiState.value.isLoadingMore)
        assertFalse(vm.uiState.value.isRefreshing)
        assertEquals("刷新超时", vm.uiState.value.refreshError)
        assertNull(vm.uiState.value.loadMoreError)

        // Release old loadMore: it is superseded and must not leave busy state stuck
        releaseLoadMore.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingMore)

        // Retrying the failed refresh calls offset=0 and clears refreshError
        failRefresh = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.refreshError)
        assertEquals(1, vm.uiState.value.items.size)

        // User can paginate cleanly afterwards
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.hasMore)
        assertNull(vm.uiState.value.loadMoreError)

        // When all records are already loaded (hasMore == false) and a refresh fails,
        // refreshError is surfaced separately and retrying via refresh() clears it.
        failRefresh = true
        vm.refresh()
        advanceUntilIdle()
        assertEquals("刷新超时", vm.uiState.value.refreshError)
        assertNull(vm.uiState.value.loadMoreError)

        failRefresh = false
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.refreshError)
    }
}
