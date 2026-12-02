package com.tingchieh.runnote.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data class Restoring(
        val errorMessage: String? = null,
    ) : AuthUiState

    data class Unauthenticated(
        val serverUrl: String,
        val email: String = "",
        val password: String = "",
        val passwordVisible: Boolean = false,
        val isSubmitting: Boolean = false,
        val errorMessage: String? = null,
        val warningMessage: String? = null,
        val noticeMessage: String? = null,
    ) : AuthUiState {
        val canSubmit: Boolean
            get() = !isSubmitting &&
                serverUrl.isNotBlank() &&
                email.isNotBlank() &&
                password.isNotEmpty()
    }

    data class Authenticated(
        val session: StoredAuthSession,
        val isRefreshing: Boolean = false,
        val isLoggingOut: Boolean = false,
        val statusMessage: String? = null,
        val errorMessage: String? = null,
    ) : AuthUiState
}

class AuthViewModel(
    private val repository: MobileAuthRepository,
    private val defaultServerUrl: String,
    autoRestore: Boolean = true,
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Restoring())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        if (autoRestore) {
            restoreSession()
        } else {
            _uiState.value = AuthUiState.Unauthenticated(
                serverUrl = repository.defaultServerUrl(defaultServerUrl),
            )
        }
    }

    fun restoreSession() {
        _uiState.value = AuthUiState.Restoring(errorMessage = null)
        viewModelScope.launch {
            val result = repository.restoreSession()
            _uiState.update { state ->
                if (state !is AuthUiState.Restoring) return@update state
                when (result) {
                    is RestoreResult.Authenticated -> {
                        AuthUiState.Authenticated(session = result.session)
                    }
                    is RestoreResult.Unauthenticated -> {
                        AuthUiState.Unauthenticated(
                            serverUrl = result.lastServerUrl?.takeIf { it.isNotBlank() } ?: defaultServerUrl,
                        )
                    }
                    is RestoreResult.SessionExpired -> {
                        AuthUiState.Unauthenticated(
                            serverUrl = result.lastServerUrl?.takeIf { it.isNotBlank() } ?: defaultServerUrl,
                            errorMessage = result.message,
                        )
                    }
                    is RestoreResult.TransientError -> {
                        AuthUiState.Restoring(errorMessage = result.message)
                    }
                }
            }
        }
    }

    fun cancelRestoreAndSignOut() {
        repository.clearLocalSession()
        _uiState.value = AuthUiState.Unauthenticated(
            serverUrl = repository.defaultServerUrl(defaultServerUrl),
        )
    }

    fun onServerUrlChange(value: String) {
        _uiState.update { state ->
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                state.copy(serverUrl = value, errorMessage = null, warningMessage = null, noticeMessage = null)
            } else {
                state
            }
        }
    }

    fun onEmailChange(value: String) {
        _uiState.update { state ->
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                state.copy(email = value, errorMessage = null, warningMessage = null, noticeMessage = null)
            } else {
                state
            }
        }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { state ->
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                state.copy(password = value, errorMessage = null, warningMessage = null, noticeMessage = null)
            } else {
                state
            }
        }
    }

    fun onTogglePasswordVisibility() {
        _uiState.update { state ->
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                state.copy(passwordVisible = !state.passwordVisible)
            } else {
                state
            }
        }
    }

    fun submitLogin() {
        val current = _uiState.value as? AuthUiState.Unauthenticated ?: return
        if (!current.canSubmit) return

        _uiState.value = current.copy(
            isSubmitting = true,
            errorMessage = null,
            warningMessage = null,
            noticeMessage = null,
        )
        viewModelScope.launch {
            when (val result = repository.login(current.serverUrl, current.email, current.password)) {
                is LoginResult.Success -> {
                    _uiState.value = AuthUiState.Authenticated(session = result.session)
                }
                is LoginResult.Failure -> {
                    // Keep typed inputs on failure per design/specs/components.md section 4.
                    _uiState.value = current.copy(
                        isSubmitting = false,
                        errorMessage = result.message,
                        warningMessage = null,
                        noticeMessage = null,
                    )
                }
            }
        }
    }

    fun refreshSession() {
        val current = _uiState.value as? AuthUiState.Authenticated ?: return
        if (current.isRefreshing || current.isLoggingOut) return

        _uiState.value = current.copy(
            isRefreshing = true,
            statusMessage = null,
            errorMessage = null,
        )
        viewModelScope.launch {
            val result = repository.refreshSession()
            _uiState.update { state ->
                if (state !is AuthUiState.Authenticated || state.isLoggingOut) return@update state
                when (result) {
                    is RefreshResult.Success -> {
                        AuthUiState.Authenticated(
                            session = result.session,
                            statusMessage = "会话令牌已刷新",
                        )
                    }
                    is RefreshResult.SessionExpired -> {
                        AuthUiState.Unauthenticated(
                            serverUrl = state.session.serverUrl,
                            errorMessage = result.message,
                        )
                    }
                    is RefreshResult.Failure -> {
                        state.copy(
                            isRefreshing = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    fun logout() {
        val current = _uiState.value as? AuthUiState.Authenticated ?: return
        if (current.isLoggingOut) return

        _uiState.value = current.copy(
            isLoggingOut = true,
            statusMessage = null,
            errorMessage = null,
        )
        viewModelScope.launch {
            val result = repository.logout(revokeAllDevices = false)
            _uiState.value = AuthUiState.Unauthenticated(
                serverUrl = current.session.serverUrl,
                warningMessage = if (!result.serverRevoked) {
                    result.warningMessage ?: MobileAuthRepository.LOGOUT_SERVER_WARNING
                } else {
                    null
                },
                noticeMessage = if (result.serverRevoked) "已退出登录" else null,
            )
        }
    }

    companion object {
        fun factory(
            repository: MobileAuthRepository,
            defaultServerUrl: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AuthViewModel(
                    repository = repository,
                    defaultServerUrl = defaultServerUrl,
                ) as T
            }
        }
    }
}
