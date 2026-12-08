package com.tingchieh.runnote.ui.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.health.HealthReading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

enum class PermissionPrompt { FIRST_USE, DENIED, REVOKED }

sealed interface HealthRowState {
    data class Value(val reading: HealthReading) : HealthRowState
    data object Loading : HealthRowState
    data object NoData : HealthRowState
    data object NotAuthorized : HealthRowState
    data object Failed : HealthRowState
}

sealed interface HealthUiState {
    data object Checking : HealthUiState
    data object Unsupported : HealthUiState
    data object ProviderRequired : HealthUiState
    data class NeedsPermission(val prompt: PermissionPrompt) : HealthUiState
    data class Ready(
        val date: LocalDate,
        val canGoPrevious: Boolean,
        val canGoNext: Boolean,
        val rows: Map<HealthMetric, HealthRowState>,
        val permissionsRevoked: Boolean = false,
        /** The time zone whose local [date] the rows were read for (the day window's zone). */
        val zone: ZoneId = ZoneId.systemDefault(),
        val today: LocalDate = date,
    ) : HealthUiState {
        val isLoading: Boolean get() = rows.values.any { it is HealthRowState.Loading }
        val hasNoData: Boolean
            get() = !isLoading && rows.values.all {
                it is HealthRowState.NoData || it is HealthRowState.NotAuthorized
            }
    }
    data class Error(val message: String) : HealthUiState
}

/**
 * Holds health values in memory only, and only while the panel is visible: leaving the screen or
 * backgrounding the app cancels reads and drops them. Nothing here reaches disk or the network.
 */
class HealthViewModel(
    private val source: HealthDataSource,
    /** Fixed clock for tests; null reads the device's current time zone on every use. */
    clock: Clock? = null,
) : ViewModel() {

    private val fixedClock = clock
    private val clock: Clock get() = fixedClock ?: Clock.systemDefaultZone()

    private val _uiState = MutableStateFlow<HealthUiState>(HealthUiState.Checking)
    val uiState: StateFlow<HealthUiState> = _uiState.asStateFlow()

    private var job: Job? = null
    private var selectedDate: LocalDate? = null
    private var lastGranted: Set<HealthMetric> = emptySet()
    private var requestDenied = false
    private val revoked = mutableSetOf<HealthMetric>()

    fun onVisible() = refresh()

    fun onHidden() {
        job?.cancel()
        _uiState.value = HealthUiState.Checking
    }

    fun onPermissionResult(granted: Set<String>) {
        requestDenied = HealthMetric.grantedFrom(granted).isEmpty()
        if (!requestDenied) revoked.clear()
        refresh()
    }

    /**
     * Follows a date chosen elsewhere (the daily screen's shared navigation). Dates outside the
     * readable window are ignored, as are repeats of the date already shown.
     */
    fun showDate(date: LocalDate) {
        val today = LocalDate.now(clock)
        if (date == (selectedDate ?: today)) return
        select(date)
    }

    fun showToday() = showDate(LocalDate.now(clock))

    fun previousDay() = moveDay(-1)

    fun nextDay() = moveDay(1)

    private fun moveDay(delta: Long) = select((selectedDate ?: LocalDate.now(clock)).plusDays(delta))

    private fun select(target: LocalDate) {
        val today = LocalDate.now(clock)
        val earliest = today.minusDays(HealthPolicy.HISTORY_DAYS)
        if (target.isAfter(today) || target.isBefore(earliest)) return
        selectedDate = target
        job?.cancel()
        // Switch to loading at once: the new date must never carry the previous day's values.
        (_uiState.value as? HealthUiState.Ready)?.let { shown ->
            _uiState.value = shown.copy(
                date = target,
                today = today,
                canGoPrevious = target.isAfter(earliest),
                canGoNext = target.isBefore(today),
                rows = shown.rows.mapValues { (_, row) ->
                    if (row == HealthRowState.NotAuthorized) row else HealthRowState.Loading
                },
            )
        }
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            try {
                load()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Provider messages can embed record contents; show a fixed sentence instead.
                _uiState.value = HealthUiState.Error("暂时无法访问 Health Connect，请稍后重试")
            }
        }
    }

    private suspend fun load() {
        when (source.availability()) {
            HealthAvailability.UNSUPPORTED -> {
                _uiState.value = HealthUiState.Unsupported
                return
            }
            HealthAvailability.PROVIDER_UPDATE_REQUIRED -> {
                _uiState.value = HealthUiState.ProviderRequired
                return
            }
            HealthAvailability.AVAILABLE -> Unit
        }
        val granted = HealthMetric.grantedFrom(source.grantedPermissions())
        // Access granted again (also from the settings app) is no longer reported as revoked.
        revoked += lastGranted - granted
        revoked -= granted
        lastGranted = granted
        if (granted.isEmpty()) {
            _uiState.value = HealthUiState.NeedsPermission(
                when {
                    revoked.isNotEmpty() -> PermissionPrompt.REVOKED
                    requestDenied -> PermissionPrompt.DENIED
                    else -> PermissionPrompt.FIRST_USE
                },
            )
            return
        }
        loadDay(granted)
    }

    private suspend fun loadDay(granted: Set<HealthMetric>) {
        // One zone for the whole read: the window and the zone reported with the rows always agree.
        val clock = this.clock
        val now = clock.instant()
        val today = LocalDate.now(clock)
        val earliest = today.minusDays(HealthPolicy.HISTORY_DAYS)
        val date = (selectedDate ?: today).coerceIn(earliest, today)
        val rows = LinkedHashMap<HealthMetric, HealthRowState>()
        HealthMetric.entries.forEach {
            rows[it] = if (it in granted) HealthRowState.Loading else HealthRowState.NotAuthorized
        }
        fun publish() {
            _uiState.value = HealthUiState.Ready(
                date = date,
                canGoPrevious = date.isAfter(earliest),
                canGoNext = date.isBefore(today),
                rows = LinkedHashMap(rows),
                permissionsRevoked = revoked.isNotEmpty(),
                zone = clock.zone,
                today = today,
            )
        }
        publish()
        val window = HealthPolicy.dayWindow(date, clock.zone, now)
        var securityFailure = false
        for (metric in HealthMetric.entries.filter { it in granted }) {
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
            kotlin.coroutines.coroutineContext.ensureActive()
            publish()
        }
        if (securityFailure) {
            // Permission was withdrawn mid-read: re-evaluate so nothing stale stays on screen.
            val stillGranted = HealthMetric.grantedFrom(source.grantedPermissions())
            if (stillGranted != granted) {
                revoked += granted - stillGranted
                lastGranted = stillGranted
                if (stillGranted.isEmpty()) {
                    _uiState.value = HealthUiState.NeedsPermission(PermissionPrompt.REVOKED)
                } else {
                    loadDay(stillGranted)
                }
            }
        }
    }

    companion object {
        fun factory(source: HealthDataSource): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HealthViewModel(source) as T
            }
    }
}
