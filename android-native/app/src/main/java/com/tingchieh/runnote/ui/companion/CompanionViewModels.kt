package com.tingchieh.runnote.ui.companion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Content<T>(val data: T) : Loadable<T>
    data class Error(val message: String) : Loadable<Nothing>
}

// --- Dashboard ---

data class DashboardUiState(
    val selectedYear: Int,
    val minYear: Int = 1900,
    val maxYear: Int = 2100,
    val isRefreshing: Boolean = false,
    val yearSummary: Loadable<SummaryData> = Loadable.Loading,
    val allTimeSummary: Loadable<SummaryData> = Loadable.Loading,
    val monthlyTrends: Loadable<TrendsData> = Loadable.Loading,
    val recentActivities: Loadable<List<ActivityItem>> = Loadable.Loading,
) {
    val canDecrementYear: Boolean get() = selectedYear > minYear
    val canIncrementYear: Boolean get() = selectedYear < maxYear
}

class DashboardViewModel(
    private val repository: CompanionRepository,
    initialYear: Int = LocalDate.now().year.coerceIn(1900, 2100),
    autoLoad: Boolean = true,
) : ViewModel() {

    private val yearSummaryToken = AtomicLong(0L)
    private val allTimeToken = AtomicLong(0L)
    private val trendsToken = AtomicLong(0L)
    private val recentToken = AtomicLong(0L)

    private val _uiState = MutableStateFlow(DashboardUiState(selectedYear = initialYear))
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        if (autoLoad) {
            loadAll(showSkeleton = true)
        }
    }

    fun selectYear(year: Int) {
        val clamped = year.coerceIn(_uiState.value.minYear, _uiState.value.maxYear)
        if (clamped == _uiState.value.selectedYear) return
        _uiState.update {
            it.copy(
                selectedYear = clamped,
                yearSummary = Loadable.Loading,
                monthlyTrends = Loadable.Loading,
            )
        }
        viewModelScope.launch {
            listOf(
                launch { fetchYearSummary(clamped) },
                launch { fetchMonthlyTrends(clamped) },
            ).joinAll()
        }
    }

    fun previousYear() = selectYear(_uiState.value.selectedYear - 1)
    fun nextYear() = selectYear(_uiState.value.selectedYear + 1)

    fun refresh() {
        loadAll(showSkeleton = false)
    }

    fun retryYearSummary() {
        val year = _uiState.value.selectedYear
        _uiState.update { it.copy(yearSummary = Loadable.Loading) }
        viewModelScope.launch { fetchYearSummary(year) }
    }

    fun retryAllTimeSummary() {
        _uiState.update { it.copy(allTimeSummary = Loadable.Loading) }
        viewModelScope.launch { fetchAllTimeSummary() }
    }

    fun retryMonthlyTrends() {
        val year = _uiState.value.selectedYear
        _uiState.update { it.copy(monthlyTrends = Loadable.Loading) }
        viewModelScope.launch { fetchMonthlyTrends(year) }
    }

    fun retryRecentActivities() {
        _uiState.update { it.copy(recentActivities = Loadable.Loading) }
        viewModelScope.launch { fetchRecentActivities() }
    }

    private fun loadAll(showSkeleton: Boolean) {
        val year = _uiState.value.selectedYear
        _uiState.update { state ->
            if (showSkeleton) {
                state.copy(
                    isRefreshing = false,
                    yearSummary = Loadable.Loading,
                    allTimeSummary = Loadable.Loading,
                    monthlyTrends = Loadable.Loading,
                    recentActivities = Loadable.Loading,
                )
            } else {
                state.copy(isRefreshing = true)
            }
        }
        viewModelScope.launch {
            listOf(
                launch { fetchYearSummary(year) },
                launch { fetchAllTimeSummary() },
                launch { fetchMonthlyTrends(year) },
                launch { fetchRecentActivities() },
            ).joinAll()
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun fetchYearSummary(year: Int) {
        val token = yearSummaryToken.incrementAndGet()
        val result = runCatching {
            repository.getSummary(
                dateFrom = isoYearStart(year),
                dateTo = isoYearStart(year + 1),
            )
        }
        if (yearSummaryToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                yearSummary = result.fold(
                    onSuccess = { Loadable.Content(it) },
                    onFailure = { Loadable.Error(errorMessage(it)) },
                ),
            )
        }
    }

    private suspend fun fetchAllTimeSummary() {
        val token = allTimeToken.incrementAndGet()
        val result = runCatching { repository.getSummary() }
        if (allTimeToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                allTimeSummary = result.fold(
                    onSuccess = { Loadable.Content(it) },
                    onFailure = { Loadable.Error(errorMessage(it)) },
                ),
            )
        }
    }

    private suspend fun fetchMonthlyTrends(year: Int) {
        val token = trendsToken.incrementAndGet()
        val result = runCatching {
            repository.getTrends(
                dateFrom = isoYearStart(year),
                dateTo = isoYearStart(year + 1),
                period = "month",
            )
        }
        if (trendsToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                monthlyTrends = result.fold(
                    onSuccess = { Loadable.Content(it) },
                    onFailure = { Loadable.Error(errorMessage(it)) },
                ),
            )
        }
    }

    private suspend fun fetchRecentActivities() {
        val token = recentToken.incrementAndGet()
        val result = runCatching { repository.getActivities(limit = RECENT_LIMIT, offset = 0) }
        if (recentToken.get() != token) return
        _uiState.update { state ->
            state.copy(
                recentActivities = result.fold(
                    onSuccess = { Loadable.Content(it.items) },
                    onFailure = { Loadable.Error(errorMessage(it)) },
                ),
            )
        }
    }

    companion object {
        const val RECENT_LIMIT = 5

        fun factory(repository: CompanionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DashboardViewModel(repository) as T
            }
    }
}

// --- Activities List ---

data class ActivitiesUiState(
    val items: List<ActivityItem> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
    val categories: List<String> = emptyList(),
    val selectedCategory: String? = null,
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val refreshError: String? = null,
    val loadMoreError: String? = null,
) {
    val isEmpty: Boolean
        get() = !isInitialLoading && errorMessage == null && items.isEmpty()
}

class ActivitiesViewModel(
    private val repository: CompanionRepository,
    autoLoad: Boolean = true,
) : ViewModel() {

    private val listToken = AtomicLong(0L)
    private val _uiState = MutableStateFlow(ActivitiesUiState())
    val uiState: StateFlow<ActivitiesUiState> = _uiState.asStateFlow()

    init {
        if (autoLoad) {
            loadInitial()
        }
    }

    fun loadInitial() {
        val category = _uiState.value.selectedCategory
        _uiState.update {
            it.copy(
                isInitialLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                errorMessage = null,
                refreshError = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            launch { fetchCategories() }
            fetchFirstPage(category = category, refreshing = false)
        }
    }

    fun refresh() {
        val category = _uiState.value.selectedCategory
        _uiState.update {
            it.copy(
                isRefreshing = true,
                isLoadingMore = false,
                refreshError = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            launch { fetchCategories() }
            fetchFirstPage(category = category, refreshing = true)
        }
    }

    fun selectCategory(category: String?) {
        if (category == _uiState.value.selectedCategory) return
        _uiState.update {
            it.copy(
                selectedCategory = category,
                items = emptyList(),
                total = 0,
                hasMore = false,
                isInitialLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                errorMessage = null,
                refreshError = null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            fetchFirstPage(category = category, refreshing = false)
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
        _uiState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        viewModelScope.launch {
            val result = runCatching {
                repository.getActivities(
                    limit = PAGE_SIZE,
                    offset = nextOffset,
                    category = category,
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
                            hasMore = page.offset + page.items.size < page.total,
                            isLoadingMore = false,
                            loadMoreError = null,
                        )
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

    private suspend fun fetchFirstPage(category: String?, refreshing: Boolean) {
        val token = listToken.incrementAndGet()
        val result = runCatching {
            repository.getActivities(
                limit = PAGE_SIZE,
                offset = 0,
                category = category,
            )
        }
        if (listToken.get() != token) return
        result.fold(
            onSuccess = { page ->
                _uiState.update { state ->
                    state.copy(
                        items = page.items,
                        total = page.total,
                        hasMore = page.hasMore,
                        isInitialLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        refreshError = null,
                        loadMoreError = null,
                    )
                }
            },
            onFailure = { err ->
                _uiState.update { state ->
                    val keepExisting = refreshing && state.items.isNotEmpty()
                    state.copy(
                        isInitialLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = if (keepExisting) null else errorMessage(err),
                        refreshError = if (keepExisting) errorMessage(err) else null,
                    )
                }
            },
        )
    }

    companion object {
        const val PAGE_SIZE = 20

        fun factory(repository: CompanionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ActivitiesViewModel(repository) as T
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

data class ActivityDetailUiState(
    val activityId: String,
    val activity: Loadable<ActivityItem> = Loadable.Loading,
    val route: RouteLoadState = RouteLoadState.Idle,
)

class ActivityDetailViewModel(
    private val activityId: String,
    private val repository: CompanionRepository,
    autoLoad: Boolean = true,
) : ViewModel() {

    private val detailToken = AtomicLong(0L)
    private val routeToken = AtomicLong(0L)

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
        _uiState.update {
            it.copy(
                activity = Loadable.Loading,
                route = RouteLoadState.Idle,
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
                        )
                    }
                    if (item.hasRoute) {
                        fetchRoute()
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            activity = Loadable.Error(errorMessage(err)),
                            route = RouteLoadState.Idle,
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
