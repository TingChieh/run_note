package com.tingchieh.runnote.ui.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.auth.ServerUrlPolicy
import com.tingchieh.runnote.server.HealthCheckResult
import com.tingchieh.runnote.server.ServerConfig
import com.tingchieh.runnote.server.ServerConfigStore
import com.tingchieh.runnote.server.ServerHealthChecker
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What server settings needs from the app graph; null hides the feature (previews, tests). */
class ServerSettingsSupport(
    val store: ServerConfigStore,
    val healthChecker: ServerHealthChecker,
    val allowLoopbackHttp: Boolean,
)

sealed interface ServerSettingsStep {
    data object Editing : ServerSettingsStep

    data class Checking(val target: String) : ServerSettingsStep

    /** The health check failed; the user may retry, cancel, or explicitly switch anyway. */
    data class CheckFailed(val target: String, val message: String) : ServerSettingsStep

    /** Last stop before local data is cleared; [healthChecked] is false for "switch anyway". */
    data class Confirming(val target: String, val healthChecked: Boolean) : ServerSettingsStep

    /** Switched; the host closes the screen (the auth state already moved to login). */
    data object Done : ServerSettingsStep
}

data class ServerSettingsUiState(
    val current: ServerConfig,
    val officialUrl: String,
    val input: String,
    val inputError: String? = null,
    val errorMessage: String? = null,
    val step: ServerSettingsStep = ServerSettingsStep.Editing,
    val allowLoopbackHttp: Boolean = false,
) {
    val busy: Boolean get() = step is ServerSettingsStep.Checking

    private val inputValidation: ServerUrlPolicy.ValidationResult?
        get() = input.trim().takeIf { it.isNotEmpty() }?.let {
            ServerUrlPolicy.normalizeInput(it, allowLoopbackHttp)
        }

    /** Normalized target origin shown before saving when the input parses cleanly. */
    val normalizedPreview: String?
        get() = inputValidation?.takeIf { it.valid }?.normalizedUrl

    /** The typed URL would be unencrypted (accepted only for loopback in debug builds). */
    val inputCleartext: Boolean
        get() = input.trim().startsWith("http://", ignoreCase = true) ||
            (inputValidation?.cleartext == true)

    fun isOfficialTarget(target: String): Boolean = target == officialUrl
}

/**
 * Server settings flow: validate → health check → confirm the destructive switch → switch.
 * An invalid or unsafe URL never reaches the check; a failed check never switches on its own.
 */
class ServerSettingsViewModel(
    private val support: ServerSettingsSupport,
    private val switchServer: (String?) -> Boolean,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ServerSettingsUiState> = _uiState.asStateFlow()
    private var checkJob: Job? = null

    init {
        // The login-screen and signed-in instances live on; when the other one switches the server,
        // start over from the new configuration rather than showing the old one as current.
        viewModelScope.launch {
            support.store.config.collect { config ->
                if (_uiState.value.current != config && _uiState.value.step != ServerSettingsStep.Done) reset()
            }
        }
    }

    private fun initialState(): ServerSettingsUiState {
        val current = support.store.config.value
        return ServerSettingsUiState(
            current = current,
            officialUrl = support.store.officialUrl,
            input = if (current.isOfficial) "" else current.url,
            allowLoopbackHttp = support.allowLoopbackHttp,
        )
    }

    /** Back to the stored configuration, discarding edits (Cancel, or reopening the screen). */
    fun reset() {
        checkJob?.cancel()
        _uiState.value = initialState()
    }

    fun onInputChange(value: String) {
        _uiState.update {
            if (it.step != ServerSettingsStep.Editing) it else it.copy(input = value, inputError = null, errorMessage = null)
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.step != ServerSettingsStep.Editing) return
        val result = ServerUrlPolicy.normalizeInput(state.input, support.allowLoopbackHttp)
        val target = result.normalizedUrl
        if (!result.valid || target == null) {
            _uiState.update { it.copy(inputError = result.reason ?: "服务器地址无效") }
            return
        }
        if (target == state.current.url) {
            _uiState.update { it.copy(input = target, inputError = "这已经是当前服务器") }
            return
        }
        _uiState.update { it.copy(input = target, inputError = null) }
        check(target)
    }

    fun restoreOfficial() {
        val state = _uiState.value
        if (state.step != ServerSettingsStep.Editing || state.current.isOfficial) return
        check(state.officialUrl)
    }

    fun retryCheck() {
        val step = _uiState.value.step as? ServerSettingsStep.CheckFailed ?: return
        check(step.target)
    }

    /** Separate, explicit action after a failed check; the URL already passed validation. */
    fun switchWithoutCheck() {
        val step = _uiState.value.step as? ServerSettingsStep.CheckFailed ?: return
        _uiState.update { it.copy(step = ServerSettingsStep.Confirming(step.target, healthChecked = false)) }
    }

    /** Dismisses a failed check or the confirmation; nothing was changed. */
    fun dismissStep() {
        checkJob?.cancel()
        _uiState.update { it.copy(step = ServerSettingsStep.Editing) }
    }

    fun confirmSwitch() {
        val state = _uiState.value
        val step = state.step as? ServerSettingsStep.Confirming ?: return
        val switched = switchServer(step.target.takeUnless { state.isOfficialTarget(it) })
        _uiState.update {
            if (switched) {
                it.copy(current = support.store.config.value, step = ServerSettingsStep.Done)
            } else {
                it.copy(step = ServerSettingsStep.Editing, errorMessage = "无法保存服务器设置，未做任何更改")
            }
        }
    }

    private fun check(target: String) {
        checkJob?.cancel()
        _uiState.update { it.copy(step = ServerSettingsStep.Checking(target), errorMessage = null) }
        checkJob = viewModelScope.launch {
            val result = support.healthChecker.check(target)
            _uiState.update {
                if (it.step != ServerSettingsStep.Checking(target)) return@update it
                when (result) {
                    HealthCheckResult.Healthy -> it.copy(step = ServerSettingsStep.Confirming(target, healthChecked = true))
                    is HealthCheckResult.Failed -> it.copy(step = ServerSettingsStep.CheckFailed(target, result.message))
                }
            }
        }
    }

    companion object {
        fun factory(
            support: ServerSettingsSupport,
            switchServer: (String?) -> Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ServerSettingsViewModel(support, switchServer) as T
        }
    }
}
