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
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CalendarDayData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import com.tingchieh.runnote.ui.health.HealthRowState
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class MutableClock(
        private var currentInstant: Instant,
        private val zoneId: ZoneId = ZoneId.of("UTC"),
    ) : Clock() {
        fun setInstant(instant: Instant) {
            currentInstant = instant
        }

        override fun getZone(): ZoneId = zoneId
        override fun withZone(zone: ZoneId): Clock = MutableClock(currentInstant, zone)
        override fun instant(): Instant = currentInstant
    }

    private fun sampleActivity(id: String = "11111111-1111-4111-8111-111111111111", title: String = "滨江晨跑") =
        ActivityItem(
            id = id,
            title = title,
            activityDate = "2026-12-07",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-06T23:00:00Z",
            endedAt = "2026-12-06T23:30:00Z",
            distanceM = 5_200.0,
            elapsedSeconds = 1_800.0,
            avgPaceSecondsPerKm = 346.1,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = true,
            createdAt = "2026-12-07T00:00:00Z",
        )

    private fun sampleSummary(distanceM: Double = 17_600.0, count: Int = 3) = SummaryData(
        activityCount = count,
        distanceM = distanceM,
        activityDays = count,
        durationSumSeconds = if (count > 0) 5_530.0 else null,
        knownDurationCount = count,
        missingDurationCount = 0,
        paceEligibleCount = count,
        paceEligibleDistanceM = distanceM,
        avgPaceSecondsPerKm = if (count > 0) 314.2 else null,
        qualityWarningCount = 0,
    )

    private open class StubRepo : CompanionRepository {
        val summaryRequests = mutableListOf<Pair<String?, String?>>()
        val calendarYears = mutableListOf<Int>()
        val recentLimits = mutableListOf<Int>()
        val provinceYears = mutableListOf<Int?>()

        var summaryResult: () -> SummaryData = {
            SummaryData(3, 17_600.0, 3, 5_530.0, 3, 0, 3, 17_600.0, 314.2, 0)
        }
        var calendarResult: (Int) -> CalendarData = { year ->
            CalendarData(
                year = year,
                metric = "distance",
                days = listOf(CalendarDayData("$year-12-07", 1, 5_200.0, 1_800.0, 1, 0)),
                activityCount = 132,
                distanceM = 812_400.0,
            )
        }
        var streaksResult: () -> StreaksData = {
            StreaksData("2026-12-07", 2, 10, 3, 8, emptyList())
        }
        var goalsResult: () -> RunningGoalsData = { RunningGoalsData(week = 30.0) }
        var recentResult: (Int) -> ActivityListData = { limit ->
            ActivityListData(emptyList(), 0, limit, 0)
        }
        var provincesResult: (Int?) -> ProvinceSummaryData = { year ->
            ProvinceSummaryData(year, 34, 10, 8, listOf(ProvinceCountData(310000, "上海市", 8)))
        }

        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
            summaryRequests += dateFrom to dateTo
            return summaryResult()
        }

        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = error("unused")

        override suspend fun getCalendar(year: Int): CalendarData {
            calendarYears += year
            return calendarResult(year)
        }

        override suspend fun getStreaks(): StreaksData = streaksResult()
        override suspend fun getGoals(): RunningGoalsData = goalsResult()

        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
            recentLimits += limit
            return recentResult(limit)
        }

        override suspend fun getActivityCategories(): List<String> = emptyList()
        override suspend fun getActivityDetail(activityId: String): ActivityItem = error("unused")
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = error("unused")
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = error("unused")
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = error("unused")
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = error("unused")
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData = error("unused")
        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData = error("unused")

        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData {
            provinceYears += year
            return provincesResult(year)
        }

        override suspend fun getProfile(): UserProfile = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = error("unused")
        override suspend fun deleteAvatar(): Avatar = error("unused")
        override suspend fun changeUsername(username: String): UserProfile = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }

    @Test
    fun mondayWeekStartHalfOpenAndSingleSummaryCallWithYearlyFromCalendar() = runTest {
        val repo = StubRepo()
        // 2026-12-06 is Sunday; Monday of that week is 2026-11-30, next Monday (exclusive) is 2026-12-07
        val sundayClock = Clock.fixed(Instant.parse("2026-12-06T08:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(
            repository = repo,
            timezoneId = "Asia/Shanghai",
            clock = sundayClock,
            autoLoad = true,
        )
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 12, 6), vm.uiState.value.today)
        assertEquals("12月6日 周日", vm.uiState.value.todaySubtitle)
        assertEquals(LocalDate.of(2026, 11, 30), vm.uiState.value.weekStart)
        assertEquals(LocalDate.of(2026, 12, 7), vm.uiState.value.weekEndExclusive)

        // Exactly ONE getSummary call for the week; yearly total comes from calendar (no extra yearly summary request)
        assertEquals(listOf("2026-11-30" to "2026-12-07"), repo.summaryRequests)
        assertEquals(listOf(2026), repo.calendarYears)
        assertEquals(listOf(3), repo.recentLimits)
        assertEquals(listOf(2026), repo.provinceYears)

        val yearly = (vm.uiState.value.yearlyTotal as Loadable.Content).data
        assertEquals(2026, yearly.year)
        assertEquals(812_400.0, yearly.distanceM, 0.01)
        assertEquals(132, yearly.activityCount)
    }

    @Test
    fun userTimezoneDeterminesTodayDateAndWeekBoundary() = runTest {
        // 2026-12-06T20:00:00Z -> Monday 2026-12-07 04:00 in Asia/Shanghai, Sunday 2026-12-06 20:00 in UTC
        val boundaryInstant = Instant.parse("2026-12-06T20:00:00Z")
        val utcClock = Clock.fixed(boundaryInstant, ZoneId.of("UTC"))

        val shanghaiRepo = StubRepo()
        val shanghaiVm = DashboardViewModel(
            repository = shanghaiRepo,
            timezoneId = "Asia/Shanghai",
            clock = utcClock,
        )
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 7), shanghaiVm.uiState.value.today)
        assertEquals("12月7日 周一", shanghaiVm.uiState.value.todaySubtitle)
        assertEquals(listOf("2026-12-07" to "2026-12-14"), shanghaiRepo.summaryRequests)

        val utcRepo = StubRepo()
        val utcVm = DashboardViewModel(
            repository = utcRepo,
            timezoneId = "UTC",
            clock = utcClock,
        )
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 6), utcVm.uiState.value.today)
        assertEquals("12月6日 周日", utcVm.uiState.value.todaySubtitle)
        assertEquals(listOf("2026-11-30" to "2026-12-07"), utcRepo.summaryRequests)

        // Updating timezone recalculates Today and week range
        utcVm.updateTimezone("Asia/Shanghai")
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 7), utcVm.uiState.value.today)
        assertEquals("2026-12-07" to "2026-12-14", utcRepo.summaryRequests.last())
    }

    @Test
    fun crossYearSevenDayBarsFetchesPreviousAndCurrentYearsAndMergesDays() = runTest {
        val repo = StubRepo().apply {
            calendarResult = { year ->
                when (year) {
                    2025 -> CalendarData(
                        year = 2025,
                        metric = "distance",
                        days = listOf(
                            CalendarDayData("2025-12-29", 1, 6_000.0, 2_000.0, 1, 0),
                            CalendarDayData("2025-12-31", 1, 10_000.0, 3_200.0, 1, 0),
                        ),
                        activityCount = 100,
                        distanceM = 700_000.0,
                    )
                    2026 -> CalendarData(
                        year = 2026,
                        metric = "distance",
                        days = listOf(
                            CalendarDayData("2026-01-01", 1, 5_000.0, 1_700.0, 1, 0),
                            CalendarDayData("2026-01-03", 1, 8_200.0, 2_700.0, 1, 0),
                        ),
                        activityCount = 2,
                        distanceM = 13_200.0,
                    )
                    else -> error("unexpected year $year")
                }
            }
        }
        // Saturday 2026-01-03: last 7 days span 2025-12-28 .. 2026-01-03; week starts Monday 2025-12-29
        val clock = Clock.fixed(Instant.parse("2026-01-03T04:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()

        assertEquals(setOf(2025, 2026), repo.calendarYears.toSet())
        assertEquals(listOf("2025-12-29" to "2026-01-05"), repo.summaryRequests)

        val bars = (vm.uiState.value.sevenDayBars as Loadable.Content).data
        assertEquals(7, bars.size)
        assertEquals(LocalDate.of(2025, 12, 28), bars[0].date)
        assertEquals(0.0, bars[0].distanceM, 0.01)
        assertEquals(LocalDate.of(2025, 12, 29), bars[1].date)
        assertEquals(6_000.0, bars[1].distanceM, 0.01)
        assertEquals(LocalDate.of(2025, 12, 31), bars[3].date)
        assertEquals(10_000.0, bars[3].distanceM, 0.01)
        assertEquals(LocalDate.of(2026, 1, 1), bars[4].date)
        assertEquals(5_000.0, bars[4].distanceM, 0.01)
        assertEquals(LocalDate.of(2026, 1, 3), bars[6].date)
        assertEquals(8_200.0, bars[6].distanceM, 0.01)
        assertTrue(bars[6].isToday)
        assertTrue(bars.dropLast(1).none { it.isToday })

        // Yearly total is strictly for current year (2026)
        val yearly = (vm.uiState.value.yearlyTotal as Loadable.Content).data
        assertEquals(2026, yearly.year)
        assertEquals(13_200.0, yearly.distanceM, 0.01)
        assertEquals(2, yearly.activityCount)
    }

    @Test
    fun emptyWeekAndMissingGoalStatesAreRepresentedCleanly() = runTest {
        val repo = StubRepo().apply {
            summaryResult = { sampleSummary(distanceM = 0.0, count = 0) }
            goalsResult = { RunningGoalsData(week = null, month = null, year = null) }
            streaksResult = { StreaksData("2026-12-07", 0, 0, 0, 0, emptyList()) }
        }
        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()

        val summary = (vm.uiState.value.weekSummary as Loadable.Content).data
        assertEquals(0, summary.activityCount)
        assertEquals(0.0, summary.distanceM, 0.001)
        assertNull((vm.uiState.value.weeklyGoalKm as Loadable.Content).data)
    }

    @Test
    fun healthConnectReadsFourMetricsInForegroundOnlyAndClearsImmediatelyOnHidden() = runTest {
        val readMetrics = mutableListOf<HealthMetric>()
        val source = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = setOf(
                HealthMetric.SLEEP.permission,
                HealthMetric.RESTING_HEART_RATE.permission,
                HealthMetric.STEPS.permission,
                // HEART_RATE_VARIABILITY intentionally omitted to verify partial authorization
            )

            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                readMetrics += metric
                return when (metric) {
                    HealthMetric.SLEEP -> HealthReading.Sleep(
                        SleepDaySummary(
                            bedtime = Instant.parse("2026-12-06T15:00:00Z"),
                            wakeTime = Instant.parse("2026-12-06T22:30:00Z"),
                            inBedMinutes = 450,
                            asleepMinutes = 420,
                            stages = null,
                        ),
                    )
                    HealthMetric.RESTING_HEART_RATE -> HealthReading.RestingHeartRate(54)
                    HealthMetric.STEPS -> HealthReading.Steps(7_654)
                    else -> null
                }
            }
        }
        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(
            repository = StubRepo(),
            timezoneId = "Asia/Shanghai",
            healthDataSource = source,
            healthAvailable = true,
            clock = clock,
        )
        // Before becoming visible, supported Health Connect shows Loading skeleton and reads nothing
        assertEquals(TodayHealthState.Loading, vm.uiState.value.health)
        advanceUntilIdle()
        assertTrue(readMetrics.isEmpty())

        // Foreground visible -> reads ONLY granted subset of the 4 Today metrics
        vm.onHealthVisible()
        advanceUntilIdle()
        assertEquals(
            listOf(HealthMetric.SLEEP, HealthMetric.RESTING_HEART_RATE, HealthMetric.STEPS),
            readMetrics,
        )
        val ready = vm.uiState.value.health as TodayHealthState.Ready
        assertTrue(ready.rows[HealthMetric.SLEEP] is HealthRowState.Value)
        assertTrue(ready.rows[HealthMetric.RESTING_HEART_RATE] is HealthRowState.Value)
        assertEquals(HealthRowState.NotAuthorized, ready.rows[HealthMetric.HEART_RATE_VARIABILITY])
        assertTrue(ready.rows[HealthMetric.STEPS] is HealthRowState.Value)

        // Leaving Today or backgrounding drops all readings immediately from state
        vm.onHealthHidden()
        assertEquals(TodayHealthState.Loading, vm.uiState.value.health)
    }

    @Test
    fun healthUnsupportedOrNullHidesCardWhileSupportedUnauthorizedShowsConnectCta() = runTest {
        var readCalls = 0
        val unsupported = object : HealthDataSource {
            override fun availability() = HealthAvailability.UNSUPPORTED
            override suspend fun grantedPermissions() = emptySet<String>()
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                readCalls++
                return null
            }
        }
        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val unsupportedVm = DashboardViewModel(
            repository = StubRepo(),
            timezoneId = "Asia/Shanghai",
            healthDataSource = unsupported,
            healthAvailable = true,
            clock = clock,
        )
        // Unsupported must hide the health card (no skeleton, no connect CTA, no reads)
        assertEquals(TodayHealthState.Hidden, unsupportedVm.uiState.value.health)
        unsupportedVm.onHealthVisible()
        advanceUntilIdle()
        assertEquals(TodayHealthState.Hidden, unsupportedVm.uiState.value.health)
        assertEquals(0, readCalls)

        // Null data source even when healthAvailable = true (e.g. wellbeing-only) must also hide Health Connect card
        val nullSourceVm = DashboardViewModel(
            repository = StubRepo(),
            timezoneId = "Asia/Shanghai",
            healthDataSource = null,
            healthAvailable = true,
            clock = clock,
        )
        assertEquals(TodayHealthState.Hidden, nullSourceVm.uiState.value.health)
        nullSourceVm.onHealthVisible()
        advanceUntilIdle()
        assertEquals(TodayHealthState.Hidden, nullSourceVm.uiState.value.health)

        // Supported (AVAILABLE) but unauthorized -> shows NeedsConnect CTA without reading or popping permissions
        val denied = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = emptySet<String>()
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                readCalls++
                return null
            }
        }
        val deniedVm = DashboardViewModel(
            repository = StubRepo(),
            timezoneId = "Asia/Shanghai",
            healthDataSource = denied,
            healthAvailable = true,
            clock = clock,
        )
        assertEquals(TodayHealthState.Loading, deniedVm.uiState.value.health)
        deniedVm.onHealthVisible()
        advanceUntilIdle()
        assertEquals(TodayHealthState.NeedsConnect, deniedVm.uiState.value.health)
        assertEquals(0, readCalls)

        // Health feature unavailable completely -> Hidden
        val hiddenVm = DashboardViewModel(
            repository = StubRepo(),
            timezoneId = "Asia/Shanghai",
            healthDataSource = null,
            healthAvailable = false,
            clock = clock,
        )
        hiddenVm.onHealthVisible()
        advanceUntilIdle()
        assertEquals(TodayHealthState.Hidden, hiddenVm.uiState.value.health)
    }

    @Test
    fun partialFailureIsolatesEachSectionAndRefreshFailureKeepsContentAndEmitsSnackbarEvent() = runTest {
        var failWeek = true
        var failRefreshAll = false
        val repo = StubRepo().apply {
            summaryResult = {
                if (failWeek || failRefreshAll) throw CompanionApiException.NetworkError("周汇总超时")
                sampleSummary(17_600.0, 3)
            }
            recentResult = { limit ->
                if (failRefreshAll) throw CompanionApiException.NetworkError("活动列表超时")
                ActivityListData(listOf(sampleActivity()), 1, limit, 0)
            }
        }
        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()

        // Week fails independently while 7-day bars, goals, streaks, recent, footprints all succeed
        assertTrue(vm.uiState.value.weekSummary is Loadable.Error)
        assertTrue(vm.uiState.value.sevenDayBars is Loadable.Content)
        assertTrue(vm.uiState.value.weeklyGoalKm is Loadable.Content)
        assertTrue(vm.uiState.value.streaks is Loadable.Content)
        assertTrue(vm.uiState.value.recentActivities is Loadable.Content)
        assertTrue(vm.uiState.value.footprintProvinces is Loadable.Content)

        // Retry recovers week summary
        failWeek = false
        vm.retryWeekSummary()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.weekSummary is Loadable.Content)

        // Pull-to-refresh fails -> keeps existing content AND emits RefreshErrorEvent
        failRefreshAll = true
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.weekSummary is Loadable.Content)
        assertTrue(vm.uiState.value.recentActivities is Loadable.Content)
        val event = vm.uiState.value.refreshErrorEvent
        assertNotNull(event)
        assertEquals("刷新失败", event!!.message)

        vm.dismissRefreshError(event.id)
        assertNull(vm.uiState.value.refreshErrorEvent)
    }

    @Test
    fun sameDayResumeKeepsStateWithoutReloadWhileSameWeekMidnightRolloverReloadsAndClearsSelection() = runTest {
        // Tuesday 2026-12-08 23:30 Asia/Shanghai (15:30Z)
        val clock = MutableClock(Instant.parse("2026-12-08T15:30:00Z"))
        val repo = StubRepo()
        val healthWindows = mutableListOf<LocalDate>()
        val health = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = setOf(HealthMetric.STEPS.permission)
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? {
                healthWindows += window.date
                return HealthReading.Steps(5_000)
            }
        }
        val vm = DashboardViewModel(
            repository = repo,
            timezoneId = "Asia/Shanghai",
            healthDataSource = health,
            healthAvailable = true,
            clock = clock,
        )
        advanceUntilIdle()
        vm.selectDayBar(4)
        assertEquals(4, vm.uiState.value.selectedBarIndex)
        val summaryCountBefore = repo.summaryRequests.size

        // Same-day resume (23:55 Asia/Shanghai): no reload, selection stays intact
        clock.setInstant(Instant.parse("2026-12-08T15:55:00Z"))
        vm.onTodayVisible()
        advanceUntilIdle()
        assertEquals(summaryCountBefore, repo.summaryRequests.size)
        assertEquals(4, vm.uiState.value.selectedBarIndex)
        assertEquals(LocalDate.of(2026, 12, 8), (vm.uiState.value.health as TodayHealthState.Ready).date)

        // Same-week midnight rollover -> Wednesday 2026-12-09 00:05 Asia/Shanghai (16:05Z)
        clock.setInstant(Instant.parse("2026-12-08T16:05:00Z"))
        vm.onTodayVisible()
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 12, 9), vm.uiState.value.today)
        assertEquals("12月9日 周三", vm.uiState.value.todaySubtitle)
        assertEquals(LocalDate.of(2026, 12, 7), vm.uiState.value.weekStart)
        assertEquals(LocalDate.of(2026, 12, 14), vm.uiState.value.weekEndExclusive)
        assertNull(vm.uiState.value.selectedBarIndex)
        assertEquals(summaryCountBefore + 1, repo.summaryRequests.size)
        val bars = (vm.uiState.value.sevenDayBars as Loadable.Content).data
        assertEquals(LocalDate.of(2026, 12, 9), bars.last().date)
        assertTrue(bars.last().isToday)
        assertEquals(LocalDate.of(2026, 12, 9), (vm.uiState.value.health as TodayHealthState.Ready).date)
        assertEquals(LocalDate.of(2026, 12, 9), healthWindows.last())
    }

    @Test
    fun sundayToMondayWeekRolloverOnResumeRecalculatesWeekBoundsBarsStreaksAndHealthDate() = runTest {
        // Sunday 2026-12-06 23:50 Asia/Shanghai (15:50Z)
        val clock = MutableClock(Instant.parse("2026-12-06T15:50:00Z"))
        var currentStreaks = StreaksData("2026-12-06", 2, 10, 3, 8, emptyList())
        val repo = StubRepo().apply {
            streaksResult = { currentStreaks }
        }
        val health = object : HealthDataSource {
            override fun availability() = HealthAvailability.AVAILABLE
            override suspend fun grantedPermissions() = setOf(HealthMetric.STEPS.permission)
            override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? =
                HealthReading.Steps(if (window.date == LocalDate.of(2026, 12, 7)) 1_200 else 8_000)
        }
        val vm = DashboardViewModel(
            repository = repo,
            timezoneId = "Asia/Shanghai",
            healthDataSource = health,
            healthAvailable = true,
            clock = clock,
        )
        vm.onTodayVisible()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 6), vm.uiState.value.today)
        assertEquals("12月6日 周日", vm.uiState.value.todaySubtitle)
        assertEquals(listOf("2026-11-30" to "2026-12-07"), repo.summaryRequests)

        // Advance past midnight into Monday 2026-12-07 00:10 Asia/Shanghai (16:10Z)
        currentStreaks = StreaksData("2026-12-07", 0, 10, 3, 8, emptyList())
        clock.setInstant(Instant.parse("2026-12-06T16:10:00Z"))
        vm.onTodayVisible()
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 12, 7), vm.uiState.value.today)
        assertEquals("12月7日 周一", vm.uiState.value.todaySubtitle)
        assertEquals(LocalDate.of(2026, 12, 7), vm.uiState.value.weekStart)
        assertEquals(LocalDate.of(2026, 12, 14), vm.uiState.value.weekEndExclusive)
        assertEquals("2026-12-07" to "2026-12-14", repo.summaryRequests.last())
        val bars = (vm.uiState.value.sevenDayBars as Loadable.Content).data
        assertEquals(LocalDate.of(2026, 12, 1), bars.first().date)
        assertEquals(LocalDate.of(2026, 12, 7), bars.last().date)
        assertTrue(bars.last().isToday)
        assertEquals("2026-12-07", (vm.uiState.value.streaks as Loadable.Content).data.today)
        assertEquals(LocalDate.of(2026, 12, 7), (vm.uiState.value.health as TodayHealthState.Ready).date)
    }

    @Test
    fun dec31ToJan1YearRolloverUpdatesCalendarYearYearlyTotalAndFootprintsYear() = runTest {
        // Thursday 2026-12-31 23:55 Asia/Shanghai (15:55Z)
        val clock = MutableClock(Instant.parse("2026-12-31T15:55:00Z"))
        val repo = StubRepo().apply {
            calendarResult = { year ->
                if (year == 2026) {
                    CalendarData(
                        year = 2026,
                        metric = "distance",
                        days = listOf(CalendarDayData("2026-12-31", 1, 6_000.0, 2_000.0, 1, 0)),
                        activityCount = 140,
                        distanceM = 900_000.0,
                    )
                } else {
                    CalendarData(
                        year = 2027,
                        metric = "distance",
                        days = listOf(CalendarDayData("2027-01-01", 1, 5_000.0, 1_700.0, 1, 0)),
                        activityCount = 1,
                        distanceM = 5_000.0,
                    )
                }
            }
        }
        val vm = DashboardViewModel(repository = repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()
        assertEquals(listOf(2026), repo.calendarYears)
        assertEquals(listOf(2026), repo.provinceYears)
        assertEquals(2026, (vm.uiState.value.yearlyTotal as Loadable.Content).data.year)

        // Roll over to Friday 2027-01-01 00:05 Asia/Shanghai (16:05Z)
        clock.setInstant(Instant.parse("2026-12-31T16:05:00Z"))
        vm.onTodayVisible()
        advanceUntilIdle()

        assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.today)
        assertEquals("1月1日 周五", vm.uiState.value.todaySubtitle)
        assertTrue(2027 in repo.calendarYears)
        assertEquals(2027, repo.provinceYears.last())
        val yearly = (vm.uiState.value.yearlyTotal as Loadable.Content).data
        assertEquals(2027, yearly.year)
        assertEquals(5_000.0, yearly.distanceM, 0.01)
        assertEquals(1, yearly.activityCount)
        val bars = (vm.uiState.value.sevenDayBars as Loadable.Content).data
        assertEquals(LocalDate.of(2026, 12, 26), bars.first().date)
        assertEquals(LocalDate.of(2026, 12, 31), bars[5].date)
        assertEquals(6_000.0, bars[5].distanceM, 0.01)
        assertEquals(LocalDate.of(2027, 1, 1), bars[6].date)
        assertEquals(5_000.0, bars[6].distanceM, 0.01)
        assertTrue(bars[6].isToday)
    }

    @Test
    fun rolloverReloadFailureDoesNotRetainStalePriorPeriodData() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-06T15:50:00Z"))
        var failNetwork = false
        val repo = StubRepo().apply {
            summaryResult = {
                if (failNetwork) throw CompanionApiException.NetworkError("离线")
                sampleSummary(17_600.0, 3)
            }
            calendarResult = { year ->
                if (failNetwork) throw CompanionApiException.NetworkError("离线")
                CalendarData(year, "distance", emptyList(), 132, 812_400.0)
            }
            streaksResult = {
                if (failNetwork) throw CompanionApiException.NetworkError("离线")
                StreaksData("2026-12-06", 2, 10, 3, 8, emptyList())
            }
            provincesResult = { year ->
                if (failNetwork) throw CompanionApiException.NetworkError("离线")
                ProvinceSummaryData(year, 34, 10, 8, listOf(ProvinceCountData(310000, "上海市", 8)))
            }
        }
        val vm = DashboardViewModel(repository = repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()
        vm.selectDayBar(2)
        assertTrue(vm.uiState.value.weekSummary is Loadable.Content)

        // Roll over to Monday while offline/failing -> resume MUST NOT retain Sunday's week/bars/streaks
        failNetwork = true
        clock.setInstant(Instant.parse("2026-12-06T16:10:00Z"))
        vm.onTodayVisible()
        advanceUntilIdle()

        assertEquals(LocalDate.of(2026, 12, 7), vm.uiState.value.today)
        assertNull(vm.uiState.value.selectedBarIndex)
        assertTrue(vm.uiState.value.weekSummary is Loadable.Error)
        assertTrue(vm.uiState.value.sevenDayBars is Loadable.Error)
        assertTrue(vm.uiState.value.yearlyTotal is Loadable.Error)
        assertTrue(vm.uiState.value.streaks is Loadable.Error)
        assertTrue(vm.uiState.value.footprintProvinces is Loadable.Error)

        // Also test pull-to-refresh across a rollover when prior day was loaded
        failNetwork = false
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.weekSummary is Loadable.Content)
        vm.selectDayBar(5)

        failNetwork = true
        clock.setInstant(Instant.parse("2026-12-07T16:10:00Z"))
        vm.refresh()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 12, 8), vm.uiState.value.today)
        assertNull(vm.uiState.value.selectedBarIndex)
        assertTrue(vm.uiState.value.weekSummary is Loadable.Error)
        assertTrue(vm.uiState.value.sevenDayBars is Loadable.Error)
    }

    @Test
    fun overlappingRefreshesFenceIsRefreshingAndIgnoreEarlierRefreshError() = runTest {
        val refresh1Gate = CompletableDeferred<SummaryData>()
        val refresh2Gate = CompletableDeferred<SummaryData>()
        var summaryAttempt = 0
        val repo = object : StubRepo() {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                summaryRequests += dateFrom to dateTo
                summaryAttempt++
                return when (summaryAttempt) {
                    1 -> sampleSummary(10_000.0, 2)
                    2 -> refresh1Gate.await()
                    else -> refresh2Gate.await()
                }
            }
        }
        val clock = Clock.fixed(Instant.parse("2026-12-07T02:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val vm = DashboardViewModel(repository = repo, timezoneId = "Asia/Shanghai", clock = clock)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isRefreshing)

        // Start refresh #1 (slow), then start refresh #2 while #1 is still in flight
        vm.refresh()
        runCurrent()
        assertTrue(vm.uiState.value.isRefreshing)

        vm.refresh()
        runCurrent()
        assertTrue(vm.uiState.value.isRefreshing)

        // Earlier refresh #1 fails before refresh #2 completes: must NOT clear isRefreshing or emit Snackbar
        refresh1Gate.completeExceptionally(CompanionApiException.NetworkError("旧刷新超时"))
        runCurrent()
        assertTrue("Earlier refresh must not clear isRefreshing while newer refresh is active", vm.uiState.value.isRefreshing)
        assertNull("Earlier refresh failure must not emit stale RefreshErrorEvent", vm.uiState.value.refreshErrorEvent)

        // Newer refresh #2 succeeds: clears isRefreshing and applies #2 data
        refresh2Gate.complete(sampleSummary(22_500.0, 4))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isRefreshing)
        assertNull(vm.uiState.value.refreshErrorEvent)
        assertEquals(22_500.0, (vm.uiState.value.weekSummary as Loadable.Content).data.distanceM, 0.01)
    }
}
