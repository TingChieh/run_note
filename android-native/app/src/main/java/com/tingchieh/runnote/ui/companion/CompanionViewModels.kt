package com.tingchieh.runnote.ui.companion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.ui.activities.ActivitiesFilterSupport
import com.tingchieh.runnote.ui.activities.ActivitiesMonthFilter
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.footprints.FootprintsViewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Content<T>(val data: T) : Loadable<T>
    data class Error(val message: String) : Loadable<Nothing>
}

// --- Dashboard (Today) ---

data class SevenDayBar(
    val date: LocalDate,
    val distanceM: Double,
    val activityCount: Int,
    val isToday: Boolean,
)

data class YearlyTotalSummary(
    val year: Int,
    val distanceM: Double,
    val activityCount: Int,
)

sealed interface TodayHealthState {
    /** Health feature is unavailable on this device/build (Health tab hidden). */
    data object Hidden : TodayHealthState

    /** Foreground Health Connect check/read in progress (only when supported). */
    data object Loading : TodayHealthState

    /** Unsupported, provider update required, or none of the 4 Today metrics authorized. */
    data object NeedsConnect : TodayHealthState

    /** Foreground-only live Health Connect readings for today's 4 metrics. Never cached. */
    data class Ready(
        val date: LocalDate,
        val zone: ZoneId,
        val rows: Map<HealthMetric, HealthRowState>,
    ) : TodayHealthState

    /** Transient foreground read error. */
    data class Error(val message: String) : TodayHealthState
}

data class RefreshErrorEvent(
    val id: Long,
    val message: String,
)

data class DashboardUiState(
    val today: LocalDate,
    val todaySubtitle: String = CompanionFormatters.formatTodaySubtitle(today),
    val weekStart: LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
    val weekEndExclusive: LocalDate = weekStart.plusDays(7),
    val isRefreshing: Boolean = false,
    val weekSummary: Loadable<SummaryData> = Loadable.Loading,
    val weeklyGoalKm: Loadable<Double?> = Loadable.Loading,
    val streaks: Loadable<StreaksData> = Loadable.Loading,
    val sevenDayBars: Loadable<List<SevenDayBar>> = Loadable.Loading,
    val selectedBarIndex: Int? = null,
    val yearlyTotal: Loadable<YearlyTotalSummary> = Loadable.Loading,
    val recentActivities: Loadable<List<ActivityItem>> = Loadable.Loading,
    val footprintProvinces: Loadable<ProvinceSummaryData> = Loadable.Loading,
    val health: TodayHealthState = TodayHealthState.Hidden,
    val refreshErrorEvent: RefreshErrorEvent? = null,
)

class DashboardViewModel(
    private val repository: CompanionRepository,
    timezoneId: String = ZoneId.systemDefault().id,
    private val healthDataSource: HealthDataSource? = null,
    private val healthAvailable: Boolean = healthDataSource != null,
    private val clock: Clock = Clock.systemDefaultZone(),
    autoLoad: Boolean = true,
) : ViewModel() {

    private var userZone: ZoneId = resolveZone(timezoneId, clock.zone)

    private val loadAllToken = AtomicLong(0L)
    private val weekSummaryToken = AtomicLong(0L)
    private val goalToken = AtomicLong(0L)
    private val streaksToken = AtomicLong(0L)
    private val calendarToken = AtomicLong(0L)
    private val recentToken = AtomicLong(0L)
    private val provincesToken = AtomicLong(0L)
    private val refreshErrorCounter = AtomicLong(0L)

    private var healthJob: Job? = null
    private var isHealthVisible: Boolean = false

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        if (autoLoad) {
            loadAll(showSkeleton = true)
        }
    }

    private fun initialState(): DashboardUiState {
        val today = currentToday()
        val (weekStart, weekEndExclusive) = weekBounds(today)
        return DashboardUiState(
            today = today,
            todaySubtitle = CompanionFormatters.formatTodaySubtitle(today),
            weekStart = weekStart,
            weekEndExclusive = weekEndExclusive,
            health = idleHealthState(),
        )
    }

    private fun currentToday(): LocalDate = clock.instant().atZone(userZone).toLocalDate()

    private fun weekBounds(today: LocalDate): Pair<LocalDate, LocalDate> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return monday to monday.plusDays(7)
    }

    private fun idleHealthState(): TodayHealthState {
        if (!healthAvailable) return TodayHealthState.Hidden
        val source = healthDataSource ?: return TodayHealthState.Hidden
        val supported = runCatching { source.availability() == HealthAvailability.AVAILABLE }
            .getOrDefault(false)
        return if (supported) TodayHealthState.Loading else TodayHealthState.Hidden
    }

    fun updateTimezone(timezoneId: String) {
        val resolved = resolveZone(timezoneId, clock.zone)
        if (resolved == userZone) return
        userZone = resolved
        loadAll(showSkeleton = true)
        if (isHealthVisible) {
            loadHealth()
        }
    }

    fun selectDayBar(index: Int) {
        val bars = (_uiState.value.sevenDayBars as? Loadable.Content)?.data ?: return
        if (index !in bars.indices) return
        _uiState.update { it.copy(selectedBarIndex = index) }
    }

    fun onTodayVisible() {
        syncDateIfChanged()
        onHealthVisible()
    }

    fun syncDateIfChanged(): Boolean {
        if (currentToday() == _uiState.value.today) return false
        loadAll(showSkeleton = true)
        return true
    }

    fun refresh() {
        val dateChanged = currentToday() != _uiState.value.today
        loadAll(showSkeleton = dateChanged)
        if (isHealthVisible) {
            loadHealth()
        }
    }

    fun dismissRefreshError(eventId: Long) {
        _uiState.update { state ->
            if (state.refreshErrorEvent?.id == eventId) {
                state.copy(refreshErrorEvent = null)
            } else {
                state
            }
        }
    }

    fun retryWeekSummary() {
        if (syncDateIfChanged()) return
        val today = currentToday()
        val (weekStart, weekEndExclusive) = weekBounds(today)
        _uiState.update {
            it.copy(
                today = today,
                todaySubtitle = CompanionFormatters.formatTodaySubtitle(today),
                weekStart = weekStart,
                weekEndExclusive = weekEndExclusive,
                weekSummary = Loadable.Loading,
            )
        }
        viewModelScope.launch {
            fetchWeekSummary(weekStart, weekEndExclusive, keepContentOnError = false)
        }
    }

    fun retryWeeklyGoal() {
        if (syncDateIfChanged()) return
        _uiState.update { it.copy(weeklyGoalKm = Loadable.Loading) }
        viewModelScope.launch { fetchWeeklyGoal(keepContentOnError = false) }
    }

    /**
     * Applies the server-confirmed weekly target at once, so Today never shows progress against the
     * old one, and discards any goal read still in flight from before the save.
     */
    fun applySavedWeeklyGoal(targetKm: Double) {
        goalToken.incrementAndGet()
        _uiState.update { it.copy(weeklyGoalKm = Loadable.Content(targetKm)) }
    }

    fun retryStreaks() {
        if (syncDateIfChanged()) return
        _uiState.update { it.copy(streaks = Loadable.Loading) }
        viewModelScope.launch { fetchStreaks(keepContentOnError = false) }
    }

    fun retryCalendar() {
        if (syncDateIfChanged()) return
        val today = currentToday()
        _uiState.update {
            it.copy(
                today = today,
                todaySubtitle = CompanionFormatters.formatTodaySubtitle(today),
                sevenDayBars = Loadable.Loading,
                yearlyTotal = Loadable.Loading,
            )
        }
        viewModelScope.launch { fetchCalendarAndSevenDays(today, keepContentOnError = false) }
    }

    fun retryRecentActivities() {
        if (syncDateIfChanged()) return
        _uiState.update { it.copy(recentActivities = Loadable.Loading) }
        viewModelScope.launch { fetchRecentActivities(keepContentOnError = false) }
    }

    fun retryFootprintProvinces() {
        if (syncDateIfChanged()) return
        val year = currentToday().year
        _uiState.update { it.copy(footprintProvinces = Loadable.Loading) }
        viewModelScope.launch { fetchFootprintProvinces(year, keepContentOnError = false) }
    }

    fun onHealthVisible() {
        isHealthVisible = true
        loadHealth()
    }

    fun onHealthHidden() {
        isHealthVisible = false
        healthJob?.cancel()
        healthJob = null
        // Drop all in-memory health values immediately on leaving Today or backgrounding.
        _uiState.update { it.copy(health = idleHealthState()) }
    }

    fun retryHealth() {
        if (!healthAvailable) return
        loadHealth()
    }

    private fun loadHealth() {
        healthJob?.cancel()
        if (!healthAvailable) {
            _uiState.update { it.copy(health = TodayHealthState.Hidden) }
            return
        }
        val source = healthDataSource
        if (source == null) {
            _uiState.update { it.copy(health = TodayHealthState.Hidden) }
            return
        }
        healthJob = viewModelScope.launch {
            try {
                if (source.availability() != HealthAvailability.AVAILABLE) {
                    _uiState.update { it.copy(health = TodayHealthState.Hidden) }
                    return@launch
                }
                _uiState.update { it.copy(health = TodayHealthState.Loading) }
                val granted = HealthMetric.grantedFrom(source.grantedPermissions())
                val grantedToday = TODAY_HEALTH_METRICS.filterTo(LinkedHashSet()) { it in granted }
                if (grantedToday.isEmpty()) {
                    _uiState.update { it.copy(health = TodayHealthState.NeedsConnect) }
                    return@launch
                }
                readTodayHealthMetrics(source, grantedToday)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(health = TodayHealthState.Error("暂时无法访问 Health Connect，请稍后重试"))
                }
            }
        }
    }

    private suspend fun readTodayHealthMetrics(
        source: HealthDataSource,
        grantedToday: Set<HealthMetric>,
    ) {
        val now = clock.instant()
        val zone = userZone
        val today = now.atZone(zone).toLocalDate()
        val window = HealthPolicy.dayWindow(today, zone, now)
        val rows = LinkedHashMap<HealthMetric, HealthRowState>()
        TODAY_HEALTH_METRICS.forEach { metric ->
            rows[metric] = if (metric in grantedToday) HealthRowState.Loading else HealthRowState.NotAuthorized
        }
        fun publish() {
            _uiState.update {
                it.copy(
                    health = TodayHealthState.Ready(
                        date = today,
                        zone = zone,
                        rows = LinkedHashMap(rows),
                    ),
                )
            }
        }
        publish()
        var securityFailure = false
        for (metric in TODAY_HEALTH_METRICS.filter { it in grantedToday }) {
            rows[metric] = try {
                source.read(metric, window)?.let { HealthRowState.Value(it) } ?: HealthRowState.NoData
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: SecurityException) {
                securityFailure = true
                HealthRowState.NotAuthorized
            } catch (_: Exception) {
                HealthRowState.Failed
            }
            coroutineContext.ensureActive()
            publish()
        }
        if (securityFailure) {
            val stillGranted = HealthMetric.grantedFrom(source.grantedPermissions())
                .filterTo(LinkedHashSet()) { it in TODAY_HEALTH_METRICS }
            if (stillGranted.isEmpty()) {
                _uiState.update { it.copy(health = TodayHealthState.NeedsConnect) }
            } else if (stillGranted != grantedToday) {
                readTodayHealthMetrics(source, stillGranted)
            }
        }
    }

    private fun loadAll(showSkeleton: Boolean) {
        val runToken = loadAllToken.incrementAndGet()
        val today = currentToday()
        val (weekStart, weekEndExclusive) = weekBounds(today)
        _uiState.update { state ->
            if (showSkeleton) {
                state.copy(
                    today = today,
                    todaySubtitle = CompanionFormatters.formatTodaySubtitle(today),
                    weekStart = weekStart,
                    weekEndExclusive = weekEndExclusive,
                    isRefreshing = false,
                    weekSummary = Loadable.Loading,
                    weeklyGoalKm = Loadable.Loading,
                    streaks = Loadable.Loading,
                    sevenDayBars = Loadable.Loading,
                    selectedBarIndex = null,
                    yearlyTotal = Loadable.Loading,
                    recentActivities = Loadable.Loading,
                    footprintProvinces = Loadable.Loading,
                    refreshErrorEvent = null,
                )
            } else {
                state.copy(
                    today = today,
                    todaySubtitle = CompanionFormatters.formatTodaySubtitle(today),
                    weekStart = weekStart,
                    weekEndExclusive = weekEndExclusive,
                    isRefreshing = true,
                )
            }
        }
        val keepContent = !showSkeleton
        viewModelScope.launch {
            val anyRefreshFailure = AtomicBoolean(false)
            listOf(
                launch {
                    if (fetchWeekSummary(weekStart, weekEndExclusive, keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
                launch {
                    if (fetchWeeklyGoal(keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
                launch {
                    if (fetchStreaks(keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
                launch {
                    if (fetchCalendarAndSevenDays(today, keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
                launch {
                    if (fetchRecentActivities(keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
                launch {
                    if (fetchFootprintProvinces(today.year, keepContent)) {
                        anyRefreshFailure.set(true)
                    }
                },
            ).joinAll()

            if (loadAllToken.get() != runToken) return@launch
            _uiState.update { state ->
                val errorEvent = if (keepContent && anyRefreshFailure.get()) {
                    RefreshErrorEvent(
                        id = refreshErrorCounter.incrementAndGet(),
                        message = "刷新失败",
                    )
                } else {
                    state.refreshErrorEvent
                }
                state.copy(
                    isRefreshing = false,
                    refreshErrorEvent = errorEvent,
                )
            }
        }
    }

    private suspend fun fetchWeekSummary(
        weekStart: LocalDate,
        weekEndExclusive: LocalDate,
        keepContentOnError: Boolean,
    ): Boolean {
        val token = weekSummaryToken.incrementAndGet()
        val result = runCatching {
            repository.getSummary(
                dateFrom = weekStart.toString(),
                dateTo = weekEndExclusive.toString(),
            )
        }
        if (weekSummaryToken.get() != token) return false
        var keptOnFailure = false
        _uiState.update { state ->
            val next = result.fold(
                onSuccess = { Loadable.Content(it) },
                onFailure = { err ->
                    if (keepContentOnError && state.weekSummary is Loadable.Content) {
                        keptOnFailure = true
                        state.weekSummary
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )
            state.copy(weekSummary = next)
        }
        return keptOnFailure
    }

    private suspend fun fetchWeeklyGoal(keepContentOnError: Boolean): Boolean {
        val token = goalToken.incrementAndGet()
        val result = runCatching { repository.getGoals() }
        if (goalToken.get() != token) return false
        var keptOnFailure = false
        _uiState.update { state ->
            val next = result.fold(
                onSuccess = { Loadable.Content(it.week) },
                onFailure = { err ->
                    if (keepContentOnError && state.weeklyGoalKm is Loadable.Content) {
                        keptOnFailure = true
                        state.weeklyGoalKm
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )
            state.copy(weeklyGoalKm = next)
        }
        return keptOnFailure
    }

    private suspend fun fetchStreaks(keepContentOnError: Boolean): Boolean {
        val token = streaksToken.incrementAndGet()
        val result = runCatching { repository.getStreaks() }
        if (streaksToken.get() != token) return false
        var keptOnFailure = false
        _uiState.update { state ->
            val next = result.fold(
                onSuccess = { Loadable.Content(it) },
                onFailure = { err ->
                    if (keepContentOnError && state.streaks is Loadable.Content) {
                        keptOnFailure = true
                        state.streaks
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )
            state.copy(streaks = next)
        }
        return keptOnFailure
    }

    private suspend fun fetchCalendarAndSevenDays(
        today: LocalDate,
        keepContentOnError: Boolean,
    ): Boolean {
        val token = calendarToken.incrementAndGet()
        val earliestDay = today.minusDays(SEVEN_DAYS_COUNT - 1L)
        val needsPrevYear = earliestDay.year < today.year && earliestDay.year >= 1900

        val (currentYearResult, prevYearResult) = coroutineScope {
            val curDeferred = async { runCatching { repository.getCalendar(today.year) } }
            val prevDeferred = if (needsPrevYear) {
                async { runCatching { repository.getCalendar(earliestDay.year) } }
            } else {
                null
            }
            curDeferred.await() to prevDeferred?.await()
        }
        if (calendarToken.get() != token) return false

        var keptOnFailure = false
        _uiState.update { state ->
            val nextYearly = currentYearResult.fold(
                onSuccess = { cal ->
                    Loadable.Content(
                        YearlyTotalSummary(
                            year = cal.year,
                            distanceM = cal.distanceM,
                            activityCount = cal.activityCount,
                        ),
                    )
                },
                onFailure = { err ->
                    if (keepContentOnError && state.yearlyTotal is Loadable.Content) {
                        keptOnFailure = true
                        state.yearlyTotal
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )

            val barsFailure: Throwable? = currentYearResult.exceptionOrNull()
                ?: prevYearResult?.exceptionOrNull()
            val nextBars = if (barsFailure != null) {
                if (keepContentOnError && state.sevenDayBars is Loadable.Content) {
                    keptOnFailure = true
                    state.sevenDayBars
                } else {
                    Loadable.Error(errorMessage(barsFailure))
                }
            } else {
                val calendars = listOfNotNull(
                    prevYearResult?.getOrNull(),
                    currentYearResult.getOrNull(),
                )
                Loadable.Content(buildSevenDayBars(today, calendars))
            }

            state.copy(
                sevenDayBars = nextBars,
                yearlyTotal = nextYearly,
            )
        }
        return keptOnFailure
    }

    private suspend fun fetchRecentActivities(keepContentOnError: Boolean): Boolean {
        val token = recentToken.incrementAndGet()
        val result = runCatching { repository.getActivities(limit = RECENT_LIMIT, offset = 0) }
        if (recentToken.get() != token) return false
        var keptOnFailure = false
        _uiState.update { state ->
            val next = result.fold(
                onSuccess = { Loadable.Content(it.items.take(RECENT_LIMIT)) },
                onFailure = { err ->
                    if (keepContentOnError && state.recentActivities is Loadable.Content) {
                        keptOnFailure = true
                        state.recentActivities
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )
            state.copy(recentActivities = next)
        }
        return keptOnFailure
    }

    private suspend fun fetchFootprintProvinces(
        year: Int,
        keepContentOnError: Boolean,
    ): Boolean {
        val token = provincesToken.incrementAndGet()
        val result = runCatching { repository.getFootprintProvinces(year = year) }
        if (provincesToken.get() != token) return false
        var keptOnFailure = false
        _uiState.update { state ->
            val next = result.fold(
                onSuccess = { Loadable.Content(it) },
                onFailure = { err ->
                    if (keepContentOnError && state.footprintProvinces is Loadable.Content) {
                        keptOnFailure = true
                        state.footprintProvinces
                    } else {
                        Loadable.Error(errorMessage(err))
                    }
                },
            )
            state.copy(footprintProvinces = next)
        }
        return keptOnFailure
    }

    companion object {
        const val RECENT_LIMIT = 3
        private const val SEVEN_DAYS_COUNT = 7

        val TODAY_HEALTH_METRICS: List<HealthMetric> = listOf(
            HealthMetric.SLEEP,
            HealthMetric.RESTING_HEART_RATE,
            HealthMetric.HEART_RATE_VARIABILITY,
            HealthMetric.STEPS,
        )

        fun buildSevenDayBars(
            today: LocalDate,
            calendars: List<CalendarData>,
        ): List<SevenDayBar> {
            val byDate = HashMap<String, Pair<Double, Int>>()
            calendars.forEach { cal ->
                cal.days.forEach { day ->
                    byDate[day.date] = day.distanceM to day.activityCount
                }
            }
            return (SEVEN_DAYS_COUNT - 1 downTo 0).map { offset ->
                val date = today.minusDays(offset.toLong())
                val entry = byDate[date.toString()]
                SevenDayBar(
                    date = date,
                    distanceM = entry?.first ?: 0.0,
                    activityCount = entry?.second ?: 0,
                    isToday = offset == 0,
                )
            }
        }

        private fun resolveZone(timezoneId: String, fallback: ZoneId): ZoneId =
            runCatching { ZoneId.of(timezoneId.trim()) }.getOrDefault(fallback)

        fun factory(
            repository: CompanionRepository,
            timezoneId: String = ZoneId.systemDefault().id,
            healthDataSource: HealthDataSource? = null,
            healthAvailable: Boolean = healthDataSource != null,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DashboardViewModel(
                        repository = repository,
                        timezoneId = timezoneId,
                        healthDataSource = healthDataSource,
                        healthAvailable = healthAvailable,
                        clock = clock,
                    ) as T
            }
    }
}

// --- Activities List ---

data class MonthTotalSummary(
    val count: Int,
    val distanceM: Double,
)

data class ActivitiesUiState(
    val items: List<ActivityItem> = emptyList(),
    val total: Int = 0,
    val hasExactTotal: Boolean = true,
    val hasMore: Boolean = false,
    val categories: List<String> = emptyList(),
    val selectedCategory: String? = null,
    val selectedMonth: ActivitiesMonthFilter = ActivitiesMonthFilter.All,
    val referenceMonth: YearMonth = YearMonth.now(),
    val calendarMonthTotals: Map<String, MonthTotalSummary> = emptyMap(),
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val refreshError: String? = null,
    val refreshErrorEvent: RefreshErrorEvent? = null,
    val loadMoreError: String? = null,
    val filterChangeGeneration: Int = 0,
) {
    val isEmpty: Boolean
        get() = !isInitialLoading && errorMessage == null && items.isEmpty()

    val activeActivityMonth: String?
        get() = ActivitiesFilterSupport.encodeActivityMonth(selectedMonth, referenceMonth)

    val hasActiveFilter: Boolean
        get() = selectedCategory != null || selectedMonth !is ActivitiesMonthFilter.All
}

class ActivitiesViewModel(
    private val repository: CompanionRepository,
    timezoneId: String = ZoneId.systemDefault().id,
    private val clock: Clock = Clock.systemDefaultZone(),
    autoLoad: Boolean = true,
) : ViewModel() {

    private var userZone: ZoneId = ActivitiesFilterSupport.resolveZone(timezoneId, clock.zone)

    private val listToken = AtomicLong(0L)
    private val calendarToken = AtomicLong(0L)
    private val refreshErrorCounter = AtomicLong(0L)
    private val cachedCalendarsByYear = mutableMapOf<Int, CalendarData>()
    private val inFlightCalendarYears = mutableSetOf<Int>()

    private val _uiState = MutableStateFlow(
        ActivitiesUiState(referenceMonth = currentReferenceMonth()),
    )
    val uiState: StateFlow<ActivitiesUiState> = _uiState.asStateFlow()

    init {
        if (autoLoad) {
            loadInitial()
        }
    }

    private fun currentReferenceMonth(): YearMonth =
        ActivitiesFilterSupport.currentYearMonth(clock, userZone)

    fun updateTimezone(timezoneId: String) {
        val resolved = ActivitiesFilterSupport.resolveZone(timezoneId, clock.zone)
        if (resolved == userZone) return
        userZone = resolved
        val nextRef = currentReferenceMonth()
        val prevState = _uiState.value
        val prevEncoded = prevState.activeActivityMonth
        val nextEncoded = ActivitiesFilterSupport.encodeActivityMonth(prevState.selectedMonth, nextRef)
        _uiState.update { it.copy(referenceMonth = nextRef) }
        if (prevEncoded != nextEncoded) {
            reloadForFilterChange()
        }
    }

    fun syncMonthIfChanged(): Boolean {
        val nextRef = currentReferenceMonth()
        val prevState = _uiState.value
        if (nextRef == prevState.referenceMonth) return false
        val prevEncoded = prevState.activeActivityMonth
        val nextEncoded = ActivitiesFilterSupport.encodeActivityMonth(prevState.selectedMonth, nextRef)
        _uiState.update { it.copy(referenceMonth = nextRef) }
        if (prevEncoded != nextEncoded) {
            reloadForFilterChange()
            return true
        }
        return false
    }

    fun loadInitial() {
        val refMonth = currentReferenceMonth()
        val category = _uiState.value.selectedCategory
        val activityMonth = ActivitiesFilterSupport.encodeActivityMonth(_uiState.value.selectedMonth, refMonth)
        _uiState.update {
            it.copy(
                referenceMonth = refMonth,
                isInitialLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                errorMessage = null,
                refreshError = null,
                refreshErrorEvent = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            launch { fetchCategories() }
            fetchFirstPage(
                category = category,
                activityMonth = activityMonth,
                refreshing = false,
                forceReloadCalendars = false,
            )
        }
    }

    fun refresh() {
        val refMonth = currentReferenceMonth()
        val category = _uiState.value.selectedCategory
        val activityMonth = ActivitiesFilterSupport.encodeActivityMonth(_uiState.value.selectedMonth, refMonth)
        _uiState.update {
            it.copy(
                referenceMonth = refMonth,
                isRefreshing = true,
                isLoadingMore = false,
                refreshError = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            launch { fetchCategories() }
            fetchFirstPage(
                category = category,
                activityMonth = activityMonth,
                refreshing = true,
                forceReloadCalendars = true,
            )
        }
    }

    /** Clean invalidation hook for future edit/delete slices and post-sync reloads. */
    fun invalidateAndRefresh() {
        refresh()
    }

    /**
     * Clean removal path prepared for activity deletion returns: drops the row, refreshes
     * affected month totals, and auto-loads the next page when the current list empties.
     */
    fun onActivityRemoved(activityId: String) {
        val current = _uiState.value
        val removed = current.items.firstOrNull { it.id == activityId }
        if (removed == null) {
            invalidateAndRefresh()
            return
        }
        val remaining = current.items.filterNot { it.id == activityId }
        val nextTotal = (current.total - 1).coerceAtLeast(remaining.size)
        val nextHasMore = current.hasMore && remaining.size < nextTotal
        val affectedYear = CompanionFormatters.parseLocalDate(removed.activityDate)?.year
        val nextCalendarTotals = if (affectedYear != null) {
            cachedCalendarsByYear.remove(affectedYear)
            inFlightCalendarYears.remove(affectedYear)
            val yearPrefix = "%04d-".format(java.util.Locale.ROOT, affectedYear)
            current.calendarMonthTotals.filterKeys { !it.startsWith(yearPrefix) }
        } else {
            current.calendarMonthTotals
        }
        _uiState.update {
            it.copy(
                items = remaining,
                total = nextTotal,
                hasMore = nextHasMore,
                calendarMonthTotals = nextCalendarTotals,
            )
        }
        if (current.selectedCategory == null && affectedYear != null) {
            ensureCalendarTotalsForYears(setOf(affectedYear), forceReload = true)
        }
        viewModelScope.launch { fetchCategories() }
        if (remaining.isEmpty() && nextHasMore) {
            loadMore()
        }
    }

    fun dismissRefreshError(eventId: Long) {
        _uiState.update { state ->
            if (state.refreshErrorEvent?.id == eventId) {
                state.copy(refreshErrorEvent = null)
            } else {
                state
            }
        }
    }

    fun selectCategory(category: String?) {
        val normalized = ActivitiesFilterSupport.normalizeCategory(category)
        if (normalized == _uiState.value.selectedCategory) return
        _uiState.update {
            it.copy(
                selectedCategory = normalized,
                filterChangeGeneration = it.filterChangeGeneration + 1,
            )
        }
        reloadForFilterChange()
    }

    fun selectMonth(month: ActivitiesMonthFilter) {
        if (month == _uiState.value.selectedMonth) return
        _uiState.update {
            it.copy(
                selectedMonth = month,
                referenceMonth = currentReferenceMonth(),
                filterChangeGeneration = it.filterChangeGeneration + 1,
            )
        }
        reloadForFilterChange()
    }

    fun clearFilters() {
        if (!_uiState.value.hasActiveFilter) return
        _uiState.update {
            it.copy(
                selectedCategory = null,
                selectedMonth = ActivitiesMonthFilter.All,
                referenceMonth = currentReferenceMonth(),
                filterChangeGeneration = it.filterChangeGeneration + 1,
            )
        }
        reloadForFilterChange()
    }

    private fun reloadForFilterChange() {
        val state = _uiState.value
        val category = state.selectedCategory
        val activityMonth = state.activeActivityMonth
        _uiState.update {
            it.copy(
                items = emptyList(),
                total = 0,
                hasMore = false,
                isInitialLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                errorMessage = null,
                refreshError = null,
                refreshErrorEvent = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            fetchFirstPage(
                category = category,
                activityMonth = activityMonth,
                refreshing = false,
                forceReloadCalendars = false,
            )
        }
    }

    fun loadMore() {
        val current = _uiState.value
        if (current.isInitialLoading || current.isRefreshing || current.isLoadingMore || !current.hasMore) {
            return
        }
        val token = listToken.get()
        val nextOffset = current.items.size
        val category = current.selectedCategory
        val activityMonth = current.activeActivityMonth
        _uiState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        viewModelScope.launch {
            val result = runCatching {
                repository.getActivities(
                    limit = PAGE_SIZE,
                    offset = nextOffset,
                    category = category,
                    activityMonth = activityMonth,
                )
            }
            if (listToken.get() != token) return@launch
            result.fold(
                onSuccess = { page ->
                    _uiState.update { state ->
                        val existingIds = state.items.asSequence().map { it.id }.toHashSet()
                        val merged = state.items + page.items.filter { it.id !in existingIds }
                        state.copy(
                            items = merged,
                            total = page.total,
                            hasExactTotal = true,
                            hasMore = page.items.isNotEmpty() && (page.offset + page.items.size < page.total),
                            isLoadingMore = false,
                            loadMoreError = null,
                        )
                    }
                    if (category == null) {
                        ensureCalendarTotalsForItems(page.items, forceReload = false)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            loadMoreError = errorMessage(err),
                        )
                    }
                },
            )
        }
    }

    private suspend fun fetchCategories() {
        val result = runCatching { repository.getActivityCategories() }
        result.onSuccess { cats ->
            val nonBlank = cats.filter { it.isNotBlank() }
            _uiState.update { it.copy(categories = nonBlank) }
        }
    }

    private suspend fun fetchFirstPage(
        category: String?,
        activityMonth: String?,
        refreshing: Boolean,
        forceReloadCalendars: Boolean,
    ) {
        val token = listToken.incrementAndGet()
        val result = runCatching {
            repository.getActivities(
                limit = PAGE_SIZE,
                offset = 0,
                category = category,
                activityMonth = activityMonth,
            )
        }
        if (listToken.get() != token) return
        result.fold(
            onSuccess = { page ->
                if (forceReloadCalendars) {
                    cachedCalendarsByYear.clear()
                    inFlightCalendarYears.clear()
                    calendarToken.incrementAndGet()
                }
                _uiState.update { state ->
                    state.copy(
                        items = page.items,
                        total = page.total,
                        hasExactTotal = true,
                        hasMore = page.items.isNotEmpty() && page.hasMore,
                        calendarMonthTotals = if (forceReloadCalendars) emptyMap() else state.calendarMonthTotals,
                        isInitialLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        refreshError = null,
                        refreshErrorEvent = null,
                        loadMoreError = null,
                    )
                }
                if (category == null) {
                    ensureCalendarTotalsForItems(page.items, forceReload = false)
                }
            },
            onFailure = { err ->
                val message = errorMessage(err)
                _uiState.update { state ->
                    val keepExisting = refreshing && state.items.isNotEmpty()
                    state.copy(
                        isInitialLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = if (keepExisting) null else message,
                        refreshError = if (keepExisting) message else null,
                        refreshErrorEvent = if (keepExisting) {
                            RefreshErrorEvent(
                                id = refreshErrorCounter.incrementAndGet(),
                                message = "刷新失败",
                            )
                        } else {
                            null
                        },
                    )
                }
            },
        )
    }

    private fun ensureCalendarTotalsForItems(items: List<ActivityItem>, forceReload: Boolean) {
        val years = items.mapNotNullTo(LinkedHashSet()) { item ->
            CompanionFormatters.parseLocalDate(item.activityDate)?.year
                ?.takeIf { it in ActivitiesFilterSupport.MIN_YEAR..ActivitiesFilterSupport.MAX_YEAR }
        }
        ensureCalendarTotalsForYears(years, forceReload = forceReload)
    }

    private fun ensureCalendarTotalsForYears(years: Set<Int>, forceReload: Boolean) {
        if (years.isEmpty()) return
        val token = if (forceReload) {
            years.forEach {
                cachedCalendarsByYear.remove(it)
                inFlightCalendarYears.remove(it)
            }
            calendarToken.incrementAndGet()
        } else {
            calendarToken.get()
        }
        val missingYears = years.filter { year ->
            year !in cachedCalendarsByYear && year !in inFlightCalendarYears
        }
        if (missingYears.isEmpty()) {
            val cachedUpdates = buildMonthTotalsFromCalendars(
                years.mapNotNull { cachedCalendarsByYear[it] },
            )
            if (cachedUpdates.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(calendarMonthTotals = state.calendarMonthTotals + cachedUpdates)
                }
            }
            return
        }
        missingYears.forEach { year ->
            inFlightCalendarYears.add(year)
            viewModelScope.launch {
                val result = runCatching { repository.getCalendar(year) }
                inFlightCalendarYears.remove(year)
                if (calendarToken.get() != token) return@launch
                result.fold(
                    onSuccess = { calendar ->
                        cachedCalendarsByYear[year] = calendar
                        val yearPrefix = "%04d-".format(java.util.Locale.ROOT, year)
                        val monthTotals = buildMonthTotalsFromCalendars(listOf(calendar))
                        _uiState.update { state ->
                            val withoutOldYear = state.calendarMonthTotals.filterKeys { !it.startsWith(yearPrefix) }
                            state.copy(calendarMonthTotals = withoutOldYear + monthTotals)
                        }
                    },
                    onFailure = {
                        if (forceReload) {
                            val yearPrefix = "%04d-".format(java.util.Locale.ROOT, year)
                            _uiState.update { state ->
                                state.copy(
                                    calendarMonthTotals = state.calendarMonthTotals.filterKeys {
                                        !it.startsWith(yearPrefix)
                                    },
                                )
                            }
                        }
                    },
                )
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 20

        internal fun buildMonthTotalsFromCalendars(
            calendars: List<CalendarData>,
        ): Map<String, MonthTotalSummary> {
            val counts = LinkedHashMap<String, Int>()
            val distances = LinkedHashMap<String, Double>()
            calendars.forEach { cal ->
                cal.days.forEach { day ->
                    val key = CompanionFormatters.monthKey(day.date)
                    counts[key] = (counts[key] ?: 0) + day.activityCount
                    distances[key] = (distances[key] ?: 0.0) + day.distanceM
                }
            }
            return counts.mapValues { (key, count) ->
                MonthTotalSummary(count = count, distanceM = distances[key] ?: 0.0)
            }
        }

        fun factory(
            repository: CompanionRepository,
            timezoneId: String = ZoneId.systemDefault().id,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ActivitiesViewModel(
                        repository = repository,
                        timezoneId = timezoneId,
                        clock = clock,
                    ) as T
            }
    }
}

// --- Activity Detail ---

sealed interface RouteLoadState {
    data object Idle : RouteLoadState
    data object NoRoute : RouteLoadState
    data object Loading : RouteLoadState
    data class Content(val route: ActivityRouteData) : RouteLoadState
    data class Error(val message: String) : RouteLoadState
}

sealed interface ShoeBindingLoadState {
    data object Idle : ShoeBindingLoadState
    data object Loading : ShoeBindingLoadState
    data class Content(val binding: ShoeBindingData) : ShoeBindingLoadState
    data class Error(val message: String) : ShoeBindingLoadState
}

sealed interface ActiveShoesLoadState {
    data object Idle : ActiveShoesLoadState
    data object Loading : ActiveShoesLoadState
    data class Content(val shoes: List<ShoeItem>) : ActiveShoesLoadState
    data class Error(val message: String) : ActiveShoesLoadState
}

data class ActivityDetailUiState(
    val activityId: String,
    val activity: Loadable<ActivityItem> = Loadable.Loading,
    val route: RouteLoadState = RouteLoadState.Idle,
    val shoeBinding: ShoeBindingLoadState = ShoeBindingLoadState.Idle,
    val activeShoes: ActiveShoesLoadState = ActiveShoesLoadState.Idle,
    val categorySuggestions: List<String> = emptyList(),
    val isSavingEdit: Boolean = false,
    val editError: String? = null,
    // One-shot success events: they outlive recreation and are consumed by the visible screen.
    val editSaved: Boolean = false,
    val isDeleting: Boolean = false,
    val deleteError: String? = null,
    val isDeleted: Boolean = false,
    val isSavingShoe: Boolean = false,
    val shoeSaveError: String? = null,
    val shoeSaved: Boolean = false,
)

class ActivityDetailViewModel(
    private val activityId: String,
    private val repository: CompanionRepository,
    autoLoad: Boolean = true,
) : ViewModel() {

    private val detailToken = AtomicLong(0L)
    private val routeToken = AtomicLong(0L)
    private val shoeToken = AtomicLong(0L)
    private val activeShoesToken = AtomicLong(0L)

    private val _uiState = MutableStateFlow(ActivityDetailUiState(activityId = activityId))
    val uiState: StateFlow<ActivityDetailUiState> = _uiState.asStateFlow()

    init {
        if (autoLoad) {
            load()
        }
    }

    fun load() {
        val token = detailToken.incrementAndGet()
        routeToken.incrementAndGet()
        shoeToken.incrementAndGet()
        _uiState.update {
            it.copy(
                activity = Loadable.Loading,
                route = RouteLoadState.Idle,
                shoeBinding = ShoeBindingLoadState.Idle,
                editError = null,
                deleteError = null,
                shoeSaveError = null,
            )
        }
        viewModelScope.launch {
            val result = runCatching { repository.getActivityDetail(activityId) }
            if (detailToken.get() != token) return@launch
            result.fold(
                onSuccess = { item ->
                    _uiState.update {
                        it.copy(
                            activity = Loadable.Content(item),
                            route = if (item.hasRoute) RouteLoadState.Loading else RouteLoadState.NoRoute,
                            shoeBinding = ShoeBindingLoadState.Loading,
                        )
                    }
                    if (item.hasRoute) {
                        launch { fetchRoute() }
                    }
                    launch { fetchShoeBinding() }
                    launch { fetchCategorySuggestions() }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            activity = Loadable.Error(errorMessage(err)),
                            route = RouteLoadState.Idle,
                            shoeBinding = ShoeBindingLoadState.Idle,
                        )
                    }
                },
            )
        }
    }

    fun retryRoute() {
        val current = (_uiState.value.activity as? Loadable.Content)?.data ?: return
        if (!current.hasRoute) return
        _uiState.update { it.copy(route = RouteLoadState.Loading) }
        viewModelScope.launch { fetchRoute() }
    }

    fun retryShoeBinding() {
        if (_uiState.value.activity !is Loadable.Content) return
        _uiState.update { it.copy(shoeBinding = ShoeBindingLoadState.Loading, shoeSaveError = null) }
        viewModelScope.launch { fetchShoeBinding() }
    }

    fun loadActiveShoes() {
        val token = activeShoesToken.incrementAndGet()
        _uiState.update { it.copy(activeShoes = ActiveShoesLoadState.Loading, shoeSaveError = null) }
        viewModelScope.launch {
            val result = runCatching { repository.getActiveShoes(limit = 100, offset = 0) }
            if (activeShoesToken.get() != token) return@launch
            _uiState.update { state ->
                state.copy(
                    activeShoes = result.fold(
                        onSuccess = { ActiveShoesLoadState.Content(it.items) },
                        onFailure = { err -> ActiveShoesLoadState.Error(errorMessage(err)) },
                    ),
                )
            }
        }
    }

    fun bindShoe(
        shoeId: String?,
        onSuccess: (ShoeBindingData) -> Unit = {},
    ) {
        if (_uiState.value.isSavingShoe) return
        _uiState.update { it.copy(isSavingShoe = true, shoeSaveError = null) }
        viewModelScope.launch {
            val result = runCatching { repository.bindActivityShoe(activityId, shoeId) }
            result.fold(
                onSuccess = { binding ->
                    shoeToken.incrementAndGet()
                    _uiState.update {
                        it.copy(
                            shoeBinding = ShoeBindingLoadState.Content(binding),
                            isSavingShoe = false,
                            shoeSaveError = null,
                            shoeSaved = true,
                        )
                    }
                    onSuccess(binding)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSavingShoe = false,
                            shoeSaveError = errorMessage(err),
                        )
                    }
                },
            )
        }
    }

    /**
     * Re-reads the binding after shoe management may have renamed, retired or deleted it. The row
     * keeps its current content while loading and if the read fails.
     */
    fun refreshShoeBinding() {
        if (_uiState.value.shoeBinding !is ShoeBindingLoadState.Content || _uiState.value.isSavingShoe) return
        val token = shoeToken.incrementAndGet()
        viewModelScope.launch {
            val binding = runCatching { repository.getActivityShoe(activityId) }.getOrNull() ?: return@launch
            if (shoeToken.get() != token) return@launch
            _uiState.update { it.copy(shoeBinding = ShoeBindingLoadState.Content(binding)) }
        }
    }

    fun consumeShoeSaved() {
        _uiState.update { it.copy(shoeSaved = false) }
    }

    fun clearShoeSaveError() {
        _uiState.update { it.copy(shoeSaveError = null) }
    }

    fun saveEdit(
        payload: ActivityUpdatePayload,
        onSuccess: (ActivityItem) -> Unit = {},
    ) {
        if (_uiState.value.isSavingEdit) return
        _uiState.update { it.copy(isSavingEdit = true, editError = null) }
        viewModelScope.launch {
            val result = runCatching { repository.updateActivity(activityId, payload) }
            result.fold(
                onSuccess = { updated ->
                    _uiState.update { state ->
                        val nextCats = if (updated.category.isNotBlank() && updated.category !in state.categorySuggestions) {
                            (state.categorySuggestions + updated.category).distinct()
                        } else {
                            state.categorySuggestions
                        }
                        state.copy(
                            activity = Loadable.Content(updated),
                            categorySuggestions = nextCats,
                            isSavingEdit = false,
                            editError = null,
                            editSaved = true,
                        )
                    }
                    onSuccess(updated)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSavingEdit = false,
                            editError = errorMessage(err),
                        )
                    }
                },
            )
        }
    }

    fun consumeEditSaved() {
        _uiState.update { it.copy(editSaved = false) }
    }

    fun clearEditError() {
        _uiState.update { it.copy(editError = null) }
    }

    fun deleteActivity(
        onSuccess: () -> Unit = {},
    ) {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(isDeleting = true, deleteError = null) }
        viewModelScope.launch {
            val result = runCatching { repository.deleteActivity(activityId) }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isDeleting = false, deleteError = null, isDeleted = true) }
                    onSuccess()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            deleteError = errorMessage(err),
                        )
                    }
                },
            )
        }
    }

    fun clearDeleteError() {
        _uiState.update { it.copy(deleteError = null) }
    }

    private suspend fun fetchRoute() {
        val token = routeToken.incrementAndGet()
        val result = runCatching { repository.getActivityRoute(activityId) }
        if (routeToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                route = result.fold(
                    onSuccess = { route ->
                        if (route.isEmpty) RouteLoadState.NoRoute else RouteLoadState.Content(route)
                    },
                    onFailure = { err -> RouteLoadState.Error(errorMessage(err)) },
                ),
            )
        }
    }

    private suspend fun fetchShoeBinding() {
        val token = shoeToken.incrementAndGet()
        val result = runCatching { repository.getActivityShoe(activityId) }
        if (shoeToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                shoeBinding = result.fold(
                    onSuccess = { ShoeBindingLoadState.Content(it) },
                    onFailure = { err -> ShoeBindingLoadState.Error(errorMessage(err)) },
                ),
            )
        }
    }

    private suspend fun fetchCategorySuggestions() {
        val result = runCatching { repository.getActivityCategories() }
        result.onSuccess { cats ->
            val nonBlank = cats.filter { it.isNotBlank() }
            _uiState.update { it.copy(categorySuggestions = nonBlank) }
        }
    }

    companion object {
        fun factory(
            activityId: String,
            repository: CompanionRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ActivityDetailViewModel(activityId, repository) as T
        }
    }
}

// --- Footprints ---

sealed interface FootprintScope {
    data object All : FootprintScope
    data class Year(val year: Int) : FootprintScope
}

sealed interface FootprintsContentState {
    data object Loading : FootprintsContentState
    data class PendingSnapshot(val message: String) : FootprintsContentState
    data class Content(
        val collection: FootprintCollectionData,
        val generatedAt: String? = null,
        val refreshing: Boolean = false,
        val refreshFailed: Boolean = false,
    ) : FootprintsContentState
    data class Error(val message: String) : FootprintsContentState
}

data class FootprintsUiState(
    val mode: FootprintMode = FootprintMode.TRACKS,
    val scope: FootprintScope = FootprintScope.All,
    val selectedYear: Int,
    val isRefreshing: Boolean = false,
    val content: FootprintsContentState = FootprintsContentState.Loading,
    val provinces: Loadable<ProvinceSummaryData> = Loadable.Loading,
)

class FootprintsViewModel(
    private val repository: CompanionRepository,
    initialYear: Int = LocalDate.now().year.coerceIn(1900, 2100),
    autoLoad: Boolean = true,
) : ViewModel() {

    private val footprintsToken = AtomicLong(0L)
    private val provincesToken = AtomicLong(0L)

    private val _uiState = MutableStateFlow(FootprintsUiState(selectedYear = initialYear))
    val uiState: StateFlow<FootprintsUiState> = _uiState.asStateFlow()

    /** Camera, sheet and basemap choice; held here so they outlive the pushed Footprints page. */
    val viewState = FootprintsViewState()

    init {
        if (autoLoad) {
            load(showSkeleton = true)
        }
    }

    fun selectMode(mode: FootprintMode) {
        if (mode == _uiState.value.mode) return
        _uiState.update {
            it.copy(
                mode = mode,
                content = FootprintsContentState.Loading,
            )
        }
        viewModelScope.launch { fetchFootprints(_uiState.value.scope, mode) }
    }

    fun selectAllYears() {
        if (_uiState.value.scope is FootprintScope.All) return
        _uiState.update {
            it.copy(
                scope = FootprintScope.All,
                content = FootprintsContentState.Loading,
                provinces = Loadable.Loading,
            )
        }
        load(showSkeleton = true)
    }

    fun selectYear(year: Int) {
        val clamped = year.coerceIn(1900, 2100)
        val nextScope = FootprintScope.Year(clamped)
        if (_uiState.value.scope == nextScope) return
        _uiState.update {
            it.copy(
                scope = nextScope,
                selectedYear = clamped,
                content = FootprintsContentState.Loading,
                provinces = Loadable.Loading,
            )
        }
        load(showSkeleton = true)
    }

    fun previousYear() = selectYear(_uiState.value.selectedYear - 1)
    fun nextYear() = selectYear(_uiState.value.selectedYear + 1)

    fun refresh() {
        load(showSkeleton = false)
    }

    fun retryFootprints() {
        _uiState.update { it.copy(content = FootprintsContentState.Loading) }
        viewModelScope.launch { fetchFootprints(_uiState.value.scope, _uiState.value.mode) }
    }

    fun retryProvinces() {
        _uiState.update { it.copy(provinces = Loadable.Loading) }
        viewModelScope.launch { fetchProvinces(_uiState.value.scope) }
    }

    private fun load(showSkeleton: Boolean) {
        val state = _uiState.value
        _uiState.update {
            if (showSkeleton) {
                it.copy(
                    isRefreshing = false,
                    content = FootprintsContentState.Loading,
                    provinces = Loadable.Loading,
                )
            } else {
                it.copy(isRefreshing = true)
            }
        }
        viewModelScope.launch {
            listOf(
                launch { fetchFootprints(state.scope, state.mode) },
                launch { fetchProvinces(state.scope) },
            ).joinAll()
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun fetchFootprints(scope: FootprintScope, mode: FootprintMode) {
        val token = footprintsToken.incrementAndGet()
        val result = when (scope) {
            FootprintScope.All -> runCatching { repository.getAllFootprints(mode) }
                .map { all ->
                    when (all.status) {
                        AllFootprintStatus.READY -> {
                            val collection = all.result
                            if (collection != null) {
                                FootprintsContentState.Content(
                                    collection = collection,
                                    generatedAt = all.generatedAt,
                                    refreshing = all.refreshing,
                                    refreshFailed = all.refreshFailed,
                                )
                            } else {
                                FootprintsContentState.Error("足迹快照数据缺失，请稍后重试")
                            }
                        }
                        AllFootprintStatus.PENDING -> FootprintsContentState.PendingSnapshot(
                            "正在生成全部足迹快照，请稍后点击刷新查看。",
                        )
                        AllFootprintStatus.FAILED -> FootprintsContentState.Error(
                            "全部足迹快照生成失败，可重试或切换单个年份查看。",
                        )
                    }
                }
            is FootprintScope.Year -> runCatching {
                repository.getFootprints(
                    dateFrom = isoYearStart(scope.year),
                    dateTo = isoYearStart(scope.year + 1),
                    mode = mode,
                )
            }.map { collection ->
                FootprintsContentState.Content(collection = collection)
            }
        }

        if (footprintsToken.get() != token) return
        _uiState.update { current ->
            current.copy(
                content = result.getOrElse { err ->
                    FootprintsContentState.Error(errorMessage(err))
                },
            )
        }
    }

    private suspend fun fetchProvinces(scope: FootprintScope) {
        val token = provincesToken.incrementAndGet()
        val year = (scope as? FootprintScope.Year)?.year
        val result = runCatching { repository.getFootprintProvinces(year = year) }
        if (provincesToken.get() != token) return
        _uiState.update { current ->
            current.copy(
                provinces = result.fold(
                    onSuccess = { Loadable.Content(it) },
                    onFailure = { Loadable.Error(errorMessage(it)) },
                ),
            )
        }
    }

    companion object {
        fun factory(repository: CompanionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    FootprintsViewModel(repository) as T
            }
    }
}

private fun isoYearStart(year: Int): String = LocalDate.of(year, 1, 1).toString()

private fun errorMessage(error: Throwable): String =
    (error as? CompanionApiException)?.message
        ?: error.message?.takeIf { it.isNotBlank() }
        ?: "加载失败，请重试"
