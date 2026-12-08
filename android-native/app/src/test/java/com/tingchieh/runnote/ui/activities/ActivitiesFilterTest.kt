package com.tingchieh.runnote.ui.activities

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
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CalendarDayData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.ui.companion.ActivitiesViewModel
import com.tingchieh.runnote.ui.companion.MonthTotalSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class ActivitiesFilterTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun monthFilterResolvesAllCurrentLastAndPickedWithTimezoneAndYearBoundaries() {
        // 2026-12-31T16:30:00Z is:
        // - 2027-01-01 00:30 in Asia/Shanghai (UTC+8) -> Current = 2027-01, Last = 2026-12
        // - 2026-12-31 08:30 in America/Los_Angeles (UTC-8) -> Current = 2026-12, Last = 2026-11
        val instant = Instant.parse("2026-12-31T16:30:00Z")
        val utcClock = Clock.fixed(instant, ZoneId.of("UTC"))
        val shanghai = ZoneId.of("Asia/Shanghai")
        val losAngeles = ZoneId.of("America/Los_Angeles")

        assertNull(ActivitiesFilterSupport.resolveYearMonth(ActivitiesMonthFilter.All, utcClock, shanghai))
        assertNull(ActivitiesFilterSupport.encodeActivityMonth(ActivitiesMonthFilter.All, utcClock, shanghai))

        assertEquals(
            YearMonth.of(2027, 1),
            ActivitiesFilterSupport.resolveYearMonth(ActivitiesMonthFilter.CurrentMonth, utcClock, shanghai),
        )
        assertEquals(
            "2027-01",
            ActivitiesFilterSupport.encodeActivityMonth(ActivitiesMonthFilter.CurrentMonth, utcClock, shanghai),
        )
        assertEquals(
            YearMonth.of(2026, 12),
            ActivitiesFilterSupport.resolveYearMonth(ActivitiesMonthFilter.LastMonth, utcClock, shanghai),
        )
        assertEquals(
            "2026-12",
            ActivitiesFilterSupport.encodeActivityMonth(ActivitiesMonthFilter.LastMonth, utcClock, shanghai),
        )

        assertEquals(
            YearMonth.of(2026, 12),
            ActivitiesFilterSupport.resolveYearMonth(ActivitiesMonthFilter.CurrentMonth, utcClock, losAngeles),
        )
        assertEquals(
            "2026-12",
            ActivitiesFilterSupport.encodeActivityMonth(ActivitiesMonthFilter.CurrentMonth, utcClock, losAngeles),
        )
        assertEquals(
            YearMonth.of(2026, 11),
            ActivitiesFilterSupport.resolveYearMonth(ActivitiesMonthFilter.LastMonth, utcClock, losAngeles),
        )
        assertEquals(
            "2026-11",
            ActivitiesFilterSupport.encodeActivityMonth(ActivitiesMonthFilter.LastMonth, utcClock, losAngeles),
        )

        // Picked month ignores timezone reference month
        val picked = ActivitiesMonthFilter.Picked(YearMonth.of(2024, 2))
        assertEquals(YearMonth.of(2024, 2), ActivitiesFilterSupport.resolveYearMonth(picked, utcClock, shanghai))
        assertEquals("2024-02", ActivitiesFilterSupport.encodeActivityMonth(picked, utcClock, shanghai))
    }

    @Test
    fun monthDateRangeHandlesYearBoundaryAndLeapYearCorrectly() {
        val decRange = ActivitiesFilterSupport.monthDateRange(YearMonth.of(2026, 12))
        assertEquals(LocalDate.of(2026, 12, 1), decRange.startInclusive)
        assertEquals(LocalDate.of(2027, 1, 1), decRange.endExclusive)

        val leapFeb = ActivitiesFilterSupport.monthDateRange(YearMonth.of(2024, 2))
        assertEquals(LocalDate.of(2024, 2, 1), leapFeb.startInclusive)
        assertEquals(LocalDate.of(2024, 3, 1), leapFeb.endExclusive)
        assertEquals(29, leapFeb.endExclusive.minusDays(1).dayOfMonth)

        val commonFeb = ActivitiesFilterSupport.monthDateRange(YearMonth.of(2026, 2))
        assertEquals(28, commonFeb.endExclusive.minusDays(1).dayOfMonth)
    }

    @Test
    fun activityMonthEncodingAlwaysUsesAsciiDigitsAndValidatesYearBounds() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("2026-03", ActivitiesFilterSupport.encodeActivityMonth(YearMonth.of(2026, 3)))
            assertEquals("1900-01", ActivitiesFilterSupport.encodeActivityMonth(YearMonth.of(1900, 1)))
            assertEquals("2100-12", ActivitiesFilterSupport.encodeActivityMonth(YearMonth.of(2100, 12)))
            assertNull(ActivitiesFilterSupport.encodeActivityMonth(YearMonth.of(1899, 12)))
            assertNull(ActivitiesFilterSupport.encodeActivityMonth(YearMonth.of(2101, 1)))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun categoryNormalizationTrimsAndDropsBlankValues() {
        assertNull(ActivitiesFilterSupport.normalizeCategory(null))
        assertNull(ActivitiesFilterSupport.normalizeCategory(""))
        assertNull(ActivitiesFilterSupport.normalizeCategory("   "))
        assertEquals("有氧", ActivitiesFilterSupport.normalizeCategory(" 有氧 "))
    }

    @Test
    fun viewModelEncodesMonthAndCategoryCachesCalendarPerYearAndFallsBackGracefully() = runTest {
        data class Request(val limit: Int, val offset: Int, val category: String?, val month: String?)
        val requests = mutableListOf<Request>()
        val calendarCalls = mutableListOf<Int>()
        var failCalendar2025 = true

        val decItem = sampleActivity("11111111-1111-4111-8111-111111111111", "2026-12-07", "有氧", 5_200.0)
        val dec2025Item = sampleActivity("22222222-2222-4222-8222-222222222222", "2025-12-20", "间歇", 8_000.0)

        val repo = object : StubRepository() {
            override suspend fun getActivityCategories(): List<String> = listOf("有氧", "间歇")
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                requests += Request(limit, offset, category, activityMonth)
                val all = listOf(decItem, dec2025Item)
                val filtered = all.filter {
                    (category == null || it.category == category) &&
                        (activityMonth == null || it.activityDate.startsWith("$activityMonth-"))
                }
                return ActivityListData(filtered.drop(offset).take(limit), filtered.size, limit, offset)
            }

            override suspend fun getCalendar(year: Int): CalendarData {
                calendarCalls += year
                if (year == 2025 && failCalendar2025) {
                    throw CompanionApiException.NetworkError("2025 日历不可用")
                }
                return CalendarData(
                    year = year,
                    metric = "distance",
                    days = listOf(
                        CalendarDayData("$year-12-01", 2, 12_000.0, 3_600.0, 2, 0),
                        CalendarDayData("$year-12-07", 1, 5_200.0, 1_800.0, 1, 0),
                    ),
                    activityCount = 3,
                    distanceM = 17_200.0,
                )
            }
        }

        // 2027-01-01 00:30 Asia/Shanghai (UTC 2026-12-31T16:30:00Z)
        val clock = Clock.fixed(Instant.parse("2026-12-31T16:30:00Z"), ZoneId.of("UTC"))
        val vm = ActivitiesViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock, autoLoad = true)
        advanceUntilIdle()

        // Initial load: unfiltered, fetched 2026 & 2025 calendars; 2026 succeeded, 2025 gracefully absent
        assertEquals(Request(20, 0, null, null), requests.last())
        assertEquals(MonthTotalSummary(count = 3, distanceM = 17_200.0), vm.uiState.value.calendarMonthTotals["2026-12"])
        assertNull("Unavailable calendar falls back to loaded count", vm.uiState.value.calendarMonthTotals["2025-12"])
        assertEquals(listOf(2026, 2025), calendarCalls)

        // Select LastMonth (in Asia/Shanghai on 2027-01-01 -> 2026-12)
        vm.selectMonth(ActivitiesMonthFilter.LastMonth)
        advanceUntilIdle()
        assertEquals(Request(20, 0, null, "2026-12"), requests.last())
        assertEquals(listOf(decItem.id), vm.uiState.value.items.map { it.id })
        // 2026 calendar already cached in ViewModel — no duplicate request!
        assertEquals(listOf(2026, 2025), calendarCalls)

        // Select category "有氧" while LastMonth is active -> both params sent
        vm.selectCategory("有氧")
        advanceUntilIdle()
        assertEquals(Request(20, 0, "有氧", "2026-12"), requests.last())
        assertEquals(1, vm.uiState.value.total)

        // Switching timezone to America/Los_Angeles (2026-12-31 -> LastMonth becomes 2026-11) triggers reload
        vm.updateTimezone("America/Los_Angeles")
        advanceUntilIdle()
        assertEquals(Request(20, 0, "有氧", "2026-11"), requests.last())
        assertTrue(vm.uiState.value.isEmpty)

        // Clear filters resets both category and month
        vm.clearFilters()
        advanceUntilIdle()
        assertEquals(Request(20, 0, null, null), requests.last())
        assertFalse(vm.uiState.value.hasActiveFilter)
    }

    @Test
    fun onActivityRemovedDropsRowRefreshesMonthTotalsAndAutoLoadsNextPageWhenPageEmpties() = runTest {
        val page1Item = sampleActivity("11111111-1111-4111-8111-111111111111", "2026-12-07", "有氧", 5_000.0)
        val page2Item = sampleActivity("22222222-2222-4222-8222-222222222222", "2026-12-03", "有氧", 6_000.0)
        var removed = false
        var calendarFetches = 0

        val repo = object : StubRepository() {
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                return if (!removed) {
                    ActivityListData(listOf(page1Item), total = 2, limit = limit, offset = 0)
                } else {
                    ActivityListData(listOf(page2Item), total = 1, limit = limit, offset = offset)
                }
            }

            override suspend fun getCalendar(year: Int): CalendarData {
                calendarFetches++
                val count = if (!removed) 2 else 1
                val dist = if (!removed) 11_000.0 else 6_000.0
                return CalendarData(
                    year = year,
                    metric = "distance",
                    days = listOf(CalendarDayData("$year-12-03", count, dist, 1_800.0, count, 0)),
                    activityCount = count,
                    distanceM = dist,
                )
            }
        }

        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("UTC"))
        val vm = ActivitiesViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock, autoLoad = true)
        advanceUntilIdle()
        assertEquals(listOf(page1Item.id), vm.uiState.value.items.map { it.id })
        assertEquals(2, vm.uiState.value.calendarMonthTotals["2026-12"]?.count)

        removed = true
        vm.onActivityRemoved(page1Item.id)
        advanceUntilIdle()

        assertEquals(listOf(page2Item.id), vm.uiState.value.items.map { it.id })
        assertEquals(1, vm.uiState.value.total)
        assertEquals(1, vm.uiState.value.calendarMonthTotals["2026-12"]?.count)
        assertEquals(2, calendarFetches)
    }

    @Test
    fun refreshFailureKeepsLoadedListAndEmitsRefreshErrorEvent() = runTest {
        val item = sampleActivity("11111111-1111-4111-8111-111111111111", "2026-12-07", "有氧", 5_000.0)
        var fail = false
        val repo = object : StubRepository() {
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                if (fail) throw CompanionApiException.NetworkError("网络不可用")
                return ActivityListData(listOf(item), total = 1, limit = limit, offset = offset)
            }
        }

        val vm = ActivitiesViewModel(repo, autoLoad = true)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.items.size)

        fail = true
        vm.refresh()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.items.size)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("网络不可用", vm.uiState.value.refreshError)
        val event = vm.uiState.value.refreshErrorEvent
        assertNotNull(event)
        assertEquals("刷新失败", event!!.message)

        vm.dismissRefreshError(event.id)
        assertNull(vm.uiState.value.refreshErrorEvent)
    }

    @Test
    fun refreshInvalidatesOlderYearCalendarsRefetchesOnPaginationAndFallsBackOnFailure() = runTest {
        val item2026 = sampleActivity("11111111-1111-4111-8111-111111111111", "2026-12-07", "有氧", 5_200.0)
        val item2025 = sampleActivity("22222222-2222-4222-8222-222222222222", "2025-12-20", "有氧", 8_000.0)
        var server2026Total = 5_200.0
        var server2025Total = 8_000.0
        var failActivities = false
        var failCalendar2025 = false
        val calendarCalls = mutableListOf<Int>()

        val repo = object : StubRepository() {
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData {
                if (failActivities) throw CompanionApiException.NetworkError("网络超时")
                return if (offset == 0) {
                    ActivityListData(listOf(item2026), total = 2, limit = limit, offset = 0)
                } else {
                    ActivityListData(listOf(item2025), total = 2, limit = limit, offset = offset)
                }
            }

            override suspend fun getCalendar(year: Int): CalendarData {
                calendarCalls += year
                if (year == 2025 && failCalendar2025) {
                    throw CompanionApiException.NetworkError("2025 日历失败")
                }
                val dist = if (year == 2026) server2026Total else server2025Total
                val count = if (dist > 10_000.0) 4 else 1
                return CalendarData(
                    year = year,
                    metric = "distance",
                    days = listOf(CalendarDayData("$year-12-07", count, dist, 1_800.0, count, 0)),
                    activityCount = count,
                    distanceM = dist,
                )
            }
        }

        val clock = Clock.fixed(Instant.parse("2026-12-08T02:00:00Z"), ZoneId.of("UTC"))
        val vm = ActivitiesViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock, autoLoad = true)
        advanceUntilIdle()
        // Paginate to page 2 so 2025 calendar total is loaded alongside 2026
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(MonthTotalSummary(1, 5_200.0), vm.uiState.value.calendarMonthTotals["2026-12"])
        assertEquals(MonthTotalSummary(1, 8_000.0), vm.uiState.value.calendarMonthTotals["2025-12"])

        // Mutate server totals; if refresh itself fails, keep existing rows and totals untouched
        server2026Total = 15_000.0
        server2025Total = 22_000.0
        failActivities = true
        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.items.size)
        assertEquals(MonthTotalSummary(1, 5_200.0), vm.uiState.value.calendarMonthTotals["2026-12"])
        assertEquals(MonthTotalSummary(1, 8_000.0), vm.uiState.value.calendarMonthTotals["2025-12"])

        // Successful refresh (page 1 has 2026 only): 2026 refetched fresh, 2025 evicted immediately
        failActivities = false
        vm.refresh()
        advanceUntilIdle()
        assertEquals(MonthTotalSummary(4, 15_000.0), vm.uiState.value.calendarMonthTotals["2026-12"])
        assertNull("Older year 2025 must be evicted on refresh", vm.uiState.value.calendarMonthTotals["2025-12"])

        // Paginate back to page 2 (2025): lazily refetches 2025 with fresh server totals
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(MonthTotalSummary(4, 22_000.0), vm.uiState.value.calendarMonthTotals["2025-12"])
        assertEquals(2, calendarCalls.count { it == 2025 })

        // Invalidate & refresh when 2025 calendar refetch fails: stays absent -> UI falls back to "已加载 N 次"
        failCalendar2025 = true
        vm.invalidateAndRefresh()
        advanceUntilIdle()
        assertNull(vm.uiState.value.calendarMonthTotals["2025-12"])
        vm.loadMore()
        advanceUntilIdle()
        assertNull(
            "Failed lazy calendar refetch must not leave stale totals behind",
            vm.uiState.value.calendarMonthTotals["2025-12"],
        )
    }

    @Test
    fun categoryFilteredRefreshInvalidatesCalendarsAndRefetchesWhenFilterCleared() = runTest {
        val item2026 = sampleActivity("11111111-1111-4111-8111-111111111111", "2026-12-07", "有氧", 5_200.0)
        var serverCount = 3
        var serverDist = 17_200.0
        var calendarCalls = 0

        val repo = object : StubRepository() {
            override suspend fun getActivityCategories(): List<String> = listOf("有氧")
            override suspend fun getActivities(
                limit: Int,
                offset: Int,
                category: String?,
                activityMonth: String?,
            ): ActivityListData = ActivityListData(listOf(item2026), total = 1, limit = limit, offset = 0)

            override suspend fun getCalendar(year: Int): CalendarData {
                calendarCalls++
                return CalendarData(
                    year = year,
                    metric = "distance",
                    days = listOf(CalendarDayData("$year-12-07", serverCount, serverDist, 1_800.0, serverCount, 0)),
                    activityCount = serverCount,
                    distanceM = serverDist,
                )
            }
        }

        val clock = Clock.fixed(Instant.parse("2026-12-08T02:00:00Z"), ZoneId.of("UTC"))
        val vm = ActivitiesViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock, autoLoad = true)
        advanceUntilIdle()
        assertEquals(MonthTotalSummary(3, 17_200.0), vm.uiState.value.calendarMonthTotals["2026-12"])
        assertEquals(1, calendarCalls)

        // Filter by category, mutate server calendar totals, then refresh (e.g. pull-to-refresh or sync)
        vm.selectCategory("有氧")
        advanceUntilIdle()
        serverCount = 5
        serverDist = 28_000.0
        vm.refresh()
        advanceUntilIdle()
        assertTrue(
            "Refresh while category-filtered must still clear cached calendarMonthTotals",
            vm.uiState.value.calendarMonthTotals.isEmpty(),
        )
        assertEquals(1, calendarCalls)

        // Clearing category filter refetches 2026 calendar and populates fresh totals
        vm.clearFilters()
        advanceUntilIdle()
        assertEquals(2, calendarCalls)
        assertEquals(MonthTotalSummary(5, 28_000.0), vm.uiState.value.calendarMonthTotals["2026-12"])
    }

    private fun sampleActivity(
        id: String,
        date: String,
        category: String,
        distanceM: Double,
    ) = ActivityItem(
        id = id,
        title = "测试跑步",
        category = category,
        activityDate = date,
        timezone = "Asia/Shanghai",
        startedAt = "${date}T00:00:00Z",
        endedAt = "${date}T00:30:00Z",
        distanceM = distanceM,
        elapsedSeconds = 1_800.0,
        avgPaceSecondsPerKm = 346.0,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = true,
        createdAt = "${date}T01:00:00Z",
    )

    private open class StubRepository : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData =
            SummaryData(0, 0.0, 0, null, 0, 0, 0, 0.0, null, 0)
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData =
            TrendsData(period, dateFrom, dateTo, emptyList())
        override suspend fun getCalendar(year: Int): CalendarData =
            CalendarData(year, "distance", emptyList(), 0, 0.0)
        override suspend fun getStreaks(): StreaksData =
            StreaksData("2026-12-07", 0, 0, 0, 0, emptyList())
        override suspend fun getGoals(): RunningGoalsData = RunningGoalsData()
        override suspend fun getActivities(
            limit: Int,
            offset: Int,
            category: String?,
            activityMonth: String?,
        ): ActivityListData = ActivityListData(emptyList(), 0, limit, offset)
        override suspend fun getActivityCategories(): List<String> = emptyList()
        override suspend fun getActivityDetail(activityId: String): ActivityItem = error("unused")
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData =
            ActivityRouteData(emptyList(), null, null)
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = error("unused")
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
            error("unused")
        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData = error("unused")
        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
            ProvinceSummaryData(year, 34, 0, 0, emptyList())
        override suspend fun getProfile(): UserProfile = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = error("unused")
        override suspend fun deleteAvatar(): Avatar = error("unused")
        override suspend fun changeUsername(username: String): UserProfile = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }
}
