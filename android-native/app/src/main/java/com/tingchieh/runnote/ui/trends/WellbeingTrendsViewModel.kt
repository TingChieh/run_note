package com.tingchieh.runnote.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OwnerAccountMismatchException
import com.tingchieh.runnote.data.WellbeingRemote
import com.tingchieh.runnote.data.isTransient
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Loads the owner's 7 / 14 / 30-day wellbeing trends and the selected day's recorded side-effect
 * names from `GET /days/{date}`. Stale responses from superseded range switches or day picks are
 * discarded via monotonic tokens and cancelled jobs so an older slow response never overwrites a
 * newer selection.
 */
class WellbeingTrendsViewModel(
    private val accountKey: String,
    private val remote: WellbeingRemote,
    private val isOnline: () -> Boolean,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WellbeingTrendsUiState())
    val uiState: StateFlow<WellbeingTrendsUiState> = _uiState.asStateFlow()

    private var trendsJob: Job? = null
    private var dayJob: Job? = null
    private var trendsToken = 0L
    private var dayToken = 0L
    private val sideEffectCache = HashMap<LocalDate, List<String>>()

    init {
        loadRange(WellbeingTrendRange.SEVEN)
    }

    fun selectRange(range: WellbeingTrendRange) {
        val current = _uiState.value
        if (range == current.selectedRange && current.trends != null && current.errorMessage == null && !current.loading) {
            return
        }
        loadRange(range)
    }

    fun retry() {
        loadRange(_uiState.value.selectedRange)
    }

    fun selectSideEffectDay(date: LocalDate) {
        val current = _uiState.value
        val series = current.trends?.series ?: return
        if (series.none { it.date == date }) return
        if (current.sideEffectDay == date && current.sideEffectError == null &&
            (current.sideEffectNames != null || current.sideEffectLoading)
        ) {
            return
        }
        fetchSideEffectDay(date, useCache = true)
    }

    fun retrySideEffectDay() {
        val current = _uiState.value
        val date = current.sideEffectDay ?: return
        if (current.trends?.series?.none { it.date == date } != false) return
        fetchSideEffectDay(date, useCache = false)
    }

    private fun loadRange(range: WellbeingTrendRange) {
        trendsJob?.cancel()
        val requestId = ++trendsToken
        _uiState.update {
            it.copy(
                selectedRange = range,
                loading = true,
                unavailableMessage = null,
                errorMessage = null,
                offline = false,
            )
        }
        trendsJob = viewModelScope.launch {
            try {
                val result = remote.getWellbeingTrends(accountKey, range.days)
                if (requestId != trendsToken) return@launch
                sideEffectCache.clear()
                dayJob?.cancel()
                val currentChosen = _uiState.value.sideEffectDay
                val selectedDay = currentChosen?.takeIf { d -> result.series.any { it.date == d } }
                    ?: result.series.lastOrNull()?.date
                _uiState.update {
                    it.copy(
                        selectedRange = range,
                        loading = false,
                        trends = result,
                        unavailableMessage = null,
                        errorMessage = null,
                        offline = false,
                        sideEffectDay = selectedDay,
                        sideEffectLoading = selectedDay != null,
                        sideEffectNames = null,
                        sideEffectError = null,
                    )
                }
                if (selectedDay != null) {
                    fetchSideEffectDay(selectedDay, useCache = false)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: CompanionApiException.NotFound) {
                if (requestId != trendsToken) return@launch
                dayJob?.cancel()
                sideEffectCache.clear()
                _uiState.update {
                    it.copy(
                        selectedRange = range,
                        loading = false,
                        trends = null,
                        unavailableMessage = WellbeingSaver.UNAVAILABLE_MESSAGE,
                        errorMessage = null,
                        offline = false,
                        sideEffectDay = null,
                        sideEffectLoading = false,
                        sideEffectNames = null,
                        sideEffectError = null,
                    )
                }
            } catch (error: Exception) {
                if (requestId != trendsToken) return@launch
                _uiState.update {
                    it.copy(
                        selectedRange = range,
                        loading = false,
                        errorMessage = messageFor(error),
                        offline = !isOnline() || (error as? CompanionApiException)?.isTransient == true,
                    )
                }
            }
        }
    }

    private fun fetchSideEffectDay(date: LocalDate, useCache: Boolean) {
        dayJob?.cancel()
        val requestId = ++dayToken
        if (useCache) {
            sideEffectCache[date]?.let { cached ->
                _uiState.update {
                    it.copy(
                        sideEffectDay = date,
                        sideEffectLoading = false,
                        sideEffectNames = cached,
                        sideEffectError = null,
                    )
                }
                return
            }
        }
        _uiState.update {
            it.copy(
                sideEffectDay = date,
                sideEffectLoading = true,
                sideEffectNames = null,
                sideEffectError = null,
            )
        }
        dayJob = viewModelScope.launch {
            try {
                val day = remote.getWellbeingDay(accountKey, date)
                if (requestId != dayToken || _uiState.value.sideEffectDay != date) return@launch
                val uniqueNames = day.symptoms.map { it.symptom }.distinct()
                sideEffectCache[date] = uniqueNames
                _uiState.update {
                    it.copy(
                        sideEffectLoading = false,
                        sideEffectNames = uniqueNames,
                        sideEffectError = null,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (requestId != dayToken || _uiState.value.sideEffectDay != date) return@launch
                _uiState.update {
                    it.copy(
                        sideEffectLoading = false,
                        sideEffectNames = null,
                        sideEffectError = messageFor(error),
                    )
                }
            }
        }
    }

    private fun messageFor(error: Exception): String = when (error) {
        is CompanionApiException -> error.message
        is OwnerAccountMismatchException -> error.message.orEmpty()
        else -> "读取失败，请稍后重试"
    }

    companion object {
        fun factory(
            accountKey: String,
            remote: WellbeingRemote,
            isOnline: () -> Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                WellbeingTrendsViewModel(accountKey, remote, isOnline) as T
        }
    }
}
