package com.tingchieh.runnote.ui.companion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.sync.ActivitySync
import com.tingchieh.runnote.sync.SyncOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SyncUiState(
    val isSyncing: Boolean = false,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    val lastSuccessAtMs: Long? = null,
    /** Bumped whenever the screens should reload: cached data changed, or we came back online. */
    val revision: Int = 0,
)

/** Runs foreground-only incremental sync for the signed-in session; at most one at a time. */
class SyncViewModel(private val engine: ActivitySync) : ViewModel() {

    private val _uiState = MutableStateFlow(SyncUiState())
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    private var job: Job? = null
    private var rerunRequested = false

    fun requestSync() {
        if (job?.isActive == true) {
            rerunRequested = true
            return
        }
        job = viewModelScope.launch {
            do {
                rerunRequested = false
                _uiState.update { it.copy(isSyncing = true) }
                val outcome = engine.sync()
                _uiState.update { apply(it, outcome) }
            } while (rerunRequested)
        }
    }

    /** Backgrounding cancels the run; the cache is only ever replaced atomically. */
    fun onBackground() {
        rerunRequested = false
        job?.cancel()
        _uiState.update { it.copy(isSyncing = false) }
    }

    private fun apply(state: SyncUiState, outcome: SyncOutcome): SyncUiState = when (outcome) {
        is SyncOutcome.Success -> {
            val reload = state.isOffline || (outcome.changed && !outcome.initial)
            state.copy(
                isSyncing = false,
                isOffline = false,
                errorMessage = null,
                lastSuccessAtMs = outcome.lastSuccessAtMs,
                revision = if (reload) state.revision + 1 else state.revision,
            )
        }
        is SyncOutcome.Offline -> state.copy(
            isSyncing = false,
            isOffline = true,
            errorMessage = null,
            lastSuccessAtMs = outcome.lastSuccessAtMs,
        )
        is SyncOutcome.Failed -> state.copy(
            isSyncing = false,
            isOffline = false,
            errorMessage = outcome.message,
            lastSuccessAtMs = outcome.lastSuccessAtMs,
        )
        SyncOutcome.Superseded -> state.copy(isSyncing = false)
    }

    companion object {
        fun factory(engine: ActivitySync): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = SyncViewModel(engine) as T
            }
    }
}
