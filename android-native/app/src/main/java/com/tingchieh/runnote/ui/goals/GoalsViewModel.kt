package com.tingchieh.runnote.ui.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.ui.companion.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.concurrent.atomic.AtomicLong

data class GoalsUiState(
    val goals: Loadable<RunningGoalsData> = Loadable.Loading,
    /** A reload failed while older values are still shown. */
    val refreshError: String? = null,
    /** Only the periods the user has typed into; the others show the server value. */
    val drafts: Map<GoalPeriod, String> = emptyMap(),
    val inputErrors: Map<GoalPeriod, String> = emptyMap(),
    val saveErrors: Map<GoalPeriod, String> = emptyMap(),
    val saving: Set<GoalPeriod> = emptySet(),
    val saved: Set<GoalPeriod> = emptySet(),
) {
    fun inputFor(period: GoalPeriod): String =
        drafts[period]
            ?: (goals as? Loadable.Content)?.data?.target(period)?.let(::goalInputText)
            ?: ""
}

private val GOAL_PATTERN = Regex("""^[0-9]+(\.[0-9])?$""")

/** Same rule as the backend `GoalUpdate`: more than 0, at most 100000 km, one decimal place. */
internal fun parseGoalKm(input: String): Double? {
    val text = input.trim()
    if (!GOAL_PATTERN.matches(text)) return null
    return text.toDouble().takeIf { it > 0.0 && it <= 100_000.0 }
}

internal fun goalInputText(km: Double): String =
    BigDecimal.valueOf(km).stripTrailingZeros().toPlainString()

internal const val GOAL_INPUT_ERROR = "请输入大于 0、不超过 100000 的公里数，最多一位小数"

class GoalsViewModel(
    private val repository: CompanionRepository,
    private val onWeeklyGoalSaved: (Double) -> Unit = {},
) : ViewModel() {

    private val loadToken = AtomicLong(0L)
    private val _uiState = MutableStateFlow(GoalsUiState())
    val uiState: StateFlow<GoalsUiState> = _uiState.asStateFlow()

    fun load() {
        val token = loadToken.incrementAndGet()
        _uiState.update {
            it.copy(
                goals = if (it.goals is Loadable.Content) it.goals else Loadable.Loading,
                refreshError = null,
            )
        }
        viewModelScope.launch {
            val result = runCatching { repository.getGoals() }
            if (loadToken.get() != token) return@launch
            _uiState.update { state ->
                result.fold(
                    onSuccess = { state.copy(goals = Loadable.Content(it)) },
                    onFailure = { error ->
                        if (state.goals is Loadable.Content) {
                            state.copy(refreshError = error.userMessage())
                        } else {
                            state.copy(goals = Loadable.Error(error.userMessage()))
                        }
                    },
                )
            }
        }
    }

    /** Drops unsaved typing and old messages when the page is opened again. */
    fun resetForm() {
        _uiState.update {
            it.copy(drafts = emptyMap(), inputErrors = emptyMap(), saveErrors = emptyMap(), saved = emptySet())
        }
    }

    fun onInput(period: GoalPeriod, value: String) {
        _uiState.update {
            it.copy(
                drafts = it.drafts + (period to value),
                inputErrors = it.inputErrors - period,
                saveErrors = it.saveErrors - period,
                saved = it.saved - period,
            )
        }
    }

    fun save(period: GoalPeriod) {
        val state = _uiState.value
        if (state.goals !is Loadable.Content || period in state.saving) return
        val target = parseGoalKm(state.inputFor(period))
        if (target == null) {
            _uiState.update { it.copy(inputErrors = it.inputErrors + (period to GOAL_INPUT_ERROR)) }
            return
        }
        _uiState.update {
            it.copy(
                saving = it.saving + period,
                inputErrors = it.inputErrors - period,
                saveErrors = it.saveErrors - period,
                saved = it.saved - period,
            )
        }
        viewModelScope.launch {
            runCatching { repository.putGoal(period, target) }.fold(
                onSuccess = { stored ->
                    // A read that started before the save would bring the old target back.
                    loadToken.incrementAndGet()
                    _uiState.update {
                        val current = (it.goals as? Loadable.Content)?.data ?: RunningGoalsData()
                        it.copy(
                            goals = Loadable.Content(current.with(period, stored)),
                            refreshError = null,
                            drafts = it.drafts - period,
                            saving = it.saving - period,
                            saved = it.saved + period,
                        )
                    }
                    if (period == GoalPeriod.WEEK) onWeeklyGoalSaved(stored)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            saving = it.saving - period,
                            saveErrors = it.saveErrors + (period to error.userMessage()),
                        )
                    }
                },
            )
        }
    }

    companion object {
        fun factory(
            repository: CompanionRepository,
            onWeeklyGoalSaved: (Double) -> Unit,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                GoalsViewModel(repository, onWeeklyGoalSaved) as T
        }
    }
}

private fun Throwable.userMessage(): String =
    (this as? CompanionApiException)?.message ?: "操作失败，请重试"
