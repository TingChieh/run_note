package com.tingchieh.runnote.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.server.ServerSwitcher
import com.tingchieh.runnote.server.SwitchOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data class Restoring(
        val errorMessage: String? = null,
        /** Restore failed transiently but this account's cache may still be read. */
        val canContinueOffline: Boolean = false,
    ) : AuthUiState

    data class Unauthenticated(
        /** The effective server login goes to; read-only here, changed in server settings. */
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
        val authSessionEpoch: Long = 0L,
        val isRefreshing: Boolean = false,
        val isLoggingOut: Boolean = false,
        val statusMessage: String? = null,
        val errorMessage: String? = null,
    ) : AuthUiState
}

class AuthViewModel(
    private val repository: MobileAuthRepository,
    defaultServerUrl: String,
    autoRestore: Boolean = true,
    /** The effective server (ServerConfigStore); login always goes there. */
    private val effectiveServerUrl: () -> String = { defaultServerUrl },
    private val serverSwitcher: ServerSwitcher? = null,
) : ViewModel() {

    private val stateLock = Any()
    // Monotonic session/operation tokens fenced with stateLock so a stale async callback
    // (e.g. a refresh started before logout + fresh login) can never overwrite newer UI state.
    private var uiSessionEpoch = 0L
    private var activeRestoreOpId = 0L
    private var activeRefreshOpId = 0L

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Restoring())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    // Dedicated ViewModelStore scoped to the active authenticated session. Reset when
    // authentication ends or a new session starts so companion ViewModels, navigation-scoped
    // detail ViewModels, and their in-flight requests never outlive the session or leak stale
    // data across re-logins.
    private var companionViewModelStore = ViewModelStore()
    @Volatile
    private var companionStoreOwner: ViewModelStoreOwner = createStoreOwner(companionViewModelStore)
    val companionViewModelStoreOwner: ViewModelStoreOwner
        get() = companionStoreOwner

    private fun createStoreOwner(store: ViewModelStore): ViewModelStoreOwner =
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }

    private fun resetCompanionStore() {
        companionViewModelStore.clear()
        companionViewModelStore = ViewModelStore()
        companionStoreOwner = createStoreOwner(companionViewModelStore)
    }

    override fun onCleared() {
        synchronized(stateLock) {
            companionViewModelStore.clear()
        }
        super.onCleared()
    }

    init {
        if (autoRestore) {
            restoreSession()
        } else {
            synchronized(stateLock) {
                ++uiSessionEpoch
                _uiState.value = AuthUiState.Unauthenticated(serverUrl = effectiveServerUrl())
            }
        }
    }

    fun restoreSession() {
        val (startEpoch, opId) = synchronized(stateLock) {
            val epoch = ++uiSessionEpoch
            val op = ++activeRestoreOpId
            ++activeRefreshOpId
            resetCompanionStore()
            _uiState.value = AuthUiState.Restoring(errorMessage = null)
            epoch to op
        }
        viewModelScope.launch {
            val result = repository.restoreSession()
            synchronized(stateLock) {
                if (uiSessionEpoch != startEpoch || activeRestoreOpId != opId) return@synchronized
                if (_uiState.value !is AuthUiState.Restoring) return@synchronized
                when (result) {
                    is RestoreResult.Authenticated -> {
                        ++uiSessionEpoch
                        ++activeRefreshOpId
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Authenticated(
                            session = result.session,
                            authSessionEpoch = repository.currentSessionEpoch(),
                        )
                    }
                    is RestoreResult.Unauthenticated -> {
                        ++uiSessionEpoch
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Unauthenticated(serverUrl = effectiveServerUrl())
                    }
                    is RestoreResult.SessionExpired -> {
                        ++uiSessionEpoch
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Unauthenticated(
                            serverUrl = effectiveServerUrl(),
                            errorMessage = result.message,
                        )
                    }
                    is RestoreResult.TransientError -> {
                        _uiState.value = AuthUiState.Restoring(
                            errorMessage = result.message,
                            canContinueOffline = repository.offlineSessionWithEpoch() != null,
                        )
                    }
                }
            }
        }
    }

    /** Opens the signed-in shell on the stored session after a transient restore failure. */
    fun continueOffline() {
        synchronized(stateLock) {
            val state = _uiState.value as? AuthUiState.Restoring ?: return
            if (!state.canContinueOffline) return
            val (epoch, session) = repository.offlineSessionWithEpoch() ?: return
            ++uiSessionEpoch
            ++activeRestoreOpId
            ++activeRefreshOpId
            resetCompanionStore()
            _uiState.value = AuthUiState.Authenticated(session = session, authSessionEpoch = epoch)
        }
    }

    fun cancelRestoreAndSignOut() {
        repository.clearLocalSession()
        synchronized(stateLock) {
            ++uiSessionEpoch
            ++activeRestoreOpId
            ++activeRefreshOpId
            resetCompanionStore()
            _uiState.value = AuthUiState.Unauthenticated(serverUrl = effectiveServerUrl())
        }
    }

    /**
     * Switches the effective server to [normalizedUrl] (null = official default) after the user
     * confirmed it. Clears the previous server's credentials and local data, drops every
     * session-scoped ViewModel (and the coroutines they own) and lands on login for the new server.
     * Results of requests already in flight are discarded by the epochs; they are not cancelled.
     * Returns false (state untouched) if the new URL could not be saved.
     */
    fun switchServer(normalizedUrl: String?): Boolean {
        val switcher = serverSwitcher ?: return false
        synchronized(stateLock) {
            val outcome = switcher.switchTo(normalizedUrl)
            if (outcome == SwitchOutcome.NOT_SAVED) return false
            ++uiSessionEpoch
            ++activeRestoreOpId
            ++activeRefreshOpId
            resetCompanionStore()
            _uiState.value = AuthUiState.Unauthenticated(
                serverUrl = effectiveServerUrl(),
                noticeMessage = if (outcome == SwitchOutcome.SWITCHED) "已切换服务器，请重新登录" else null,
                warningMessage = if (outcome == SwitchOutcome.SWITCHED_CLEANUP_PENDING) {
                    SWITCH_CLEANUP_PENDING_WARNING
                } else {
                    null
                },
            )
            return true
        }
    }

    fun onEmailChange(value: String) {
        synchronized(stateLock) {
            val state = _uiState.value
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                _uiState.value = state.copy(
                    email = value,
                    errorMessage = null,
                    warningMessage = null,
                    noticeMessage = null,
                )
            }
        }
    }

    fun onPasswordChange(value: String) {
        synchronized(stateLock) {
            val state = _uiState.value
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                _uiState.value = state.copy(
                    password = value,
                    errorMessage = null,
                    warningMessage = null,
                    noticeMessage = null,
                )
            }
        }
    }

    fun onTogglePasswordVisibility() {
        synchronized(stateLock) {
            val state = _uiState.value
            if (state is AuthUiState.Unauthenticated && !state.isSubmitting) {
                _uiState.value = state.copy(passwordVisible = !state.passwordVisible)
            }
        }
    }

    fun submitLogin() {
        val (startEpoch, current) = synchronized(stateLock) {
            val state = _uiState.value as? AuthUiState.Unauthenticated ?: return
            if (!state.canSubmit) return
            // The previous server's data must be gone before a new session exists: otherwise the
            // retry at the next launch (which clears everything) would also wipe the new session.
            if (serverSwitcher?.finishPendingSwitch() == false) {
                _uiState.value = state.copy(
                    errorMessage = LOGIN_BLOCKED_BY_CLEANUP,
                    warningMessage = null,
                    noticeMessage = null,
                )
                return
            }
            val submitting = state.copy(
                isSubmitting = true,
                errorMessage = null,
                warningMessage = null,
                noticeMessage = null,
            )
            _uiState.value = submitting
            uiSessionEpoch to submitting
        }
        viewModelScope.launch {
            val result = repository.login(effectiveServerUrl(), current.email, current.password)
            synchronized(stateLock) {
                if (uiSessionEpoch != startEpoch) return@synchronized
                when (result) {
                    is LoginResult.Success -> {
                        ++uiSessionEpoch
                        ++activeRefreshOpId
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Authenticated(
                            session = result.session,
                            authSessionEpoch = repository.currentSessionEpoch(),
                        )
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
    }

    fun refreshSession() {
        val (startEpoch, opId, startAuthEpoch) = synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isRefreshing || current.isLoggingOut) return
            val op = ++activeRefreshOpId
            _uiState.value = current.copy(
                isRefreshing = true,
                statusMessage = null,
                errorMessage = null,
            )
            Triple(uiSessionEpoch, op, current.authSessionEpoch)
        }
        viewModelScope.launch {
            val result = repository.refreshSession()
            synchronized(stateLock) {
                if (uiSessionEpoch != startEpoch || activeRefreshOpId != opId) return@synchronized
                val state = _uiState.value as? AuthUiState.Authenticated ?: return@synchronized
                // Fence by authSessionEpoch rather than exact session token equality so that if a
                // concurrent automatic 401 refresh rotates tokens within the same session via
                // onSessionUpdated while this manual refresh waited on refreshMutex, we still
                // complete and clear isRefreshing.
                if (state.isLoggingOut || state.authSessionEpoch != startAuthEpoch) return@synchronized
                when (result) {
                    is RefreshResult.Success -> {
                        _uiState.value = AuthUiState.Authenticated(
                            session = result.session,
                            authSessionEpoch = state.authSessionEpoch,
                            statusMessage = "会话令牌已刷新",
                        )
                    }
                    is RefreshResult.SessionExpired -> {
                        ++uiSessionEpoch
                        ++activeRefreshOpId
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Unauthenticated(
                            serverUrl = effectiveServerUrl(),
                            errorMessage = result.message,
                        )
                    }
                    is RefreshResult.Failure -> {
                        _uiState.value = state.copy(
                            isRefreshing = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    fun logout() {
        val logoutEpoch = synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isLoggingOut) return
            val epoch = ++uiSessionEpoch
            ++activeRefreshOpId
            // Keep companionViewModelStore intact while Authenticated(isLoggingOut = true) is still
            // composed; clearing it early would cause CompanionShell recomposition to instantiate
            // brand-new ViewModels mid-logout. The store is cleared and replaced as soon as we
            // transition to Unauthenticated below.
            _uiState.value = current.copy(
                isLoggingOut = true,
                statusMessage = null,
                errorMessage = null,
            )
            epoch
        }
        viewModelScope.launch {
            val result = repository.logout(revokeAllDevices = false)
            synchronized(stateLock) {
                if (uiSessionEpoch != logoutEpoch) return@synchronized
                ++uiSessionEpoch
                resetCompanionStore()
                _uiState.value = AuthUiState.Unauthenticated(
                    serverUrl = effectiveServerUrl(),
                    warningMessage = if (!result.serverRevoked) {
                        result.warningMessage ?: MobileAuthRepository.LOGOUT_SERVER_WARNING
                    } else {
                        null
                    },
                    noticeMessage = if (result.serverRevoked) "已退出登录" else null,
                )
            }
        }
    }

    fun onSessionUpdated(originEpoch: Long, session: StoredAuthSession) {
        synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isLoggingOut || current.authSessionEpoch != originEpoch) return
            if (current.session.user.id != session.user.id || current.session.serverUrl != session.serverUrl) {
                return
            }
            _uiState.value = current.copy(session = session)
        }
    }

    /**
     * Applies updated profile metadata immediately to the active session and silently refreshes
     * tokens/user from the server so My/header stay in sync without dropping the user on transient
     * network errors.
     */
    fun onProfileUpdated(updatedUser: MobileUser) {
        val (startEpoch, opId, startAuthEpoch) = synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isLoggingOut || current.session.user.id != updatedUser.id) return
            val persisted = repository.updateStoredUser(updatedUser, expectedEpoch = current.authSessionEpoch)
                ?: current.session.copy(user = updatedUser)
            _uiState.value = current.copy(session = persisted)
            if (current.isRefreshing) return
            val op = ++activeRefreshOpId
            Triple(uiSessionEpoch, op, current.authSessionEpoch)
        }
        viewModelScope.launch {
            val result = repository.refreshSession(forceRefresh = true)
            synchronized(stateLock) {
                if (uiSessionEpoch != startEpoch || activeRefreshOpId != opId) return@synchronized
                val state = _uiState.value as? AuthUiState.Authenticated ?: return@synchronized
                if (state.isLoggingOut || state.authSessionEpoch != startAuthEpoch) return@synchronized
                when (result) {
                    is RefreshResult.Success -> {
                        _uiState.value = state.copy(session = result.session)
                    }
                    is RefreshResult.SessionExpired -> {
                        ++uiSessionEpoch
                        ++activeRefreshOpId
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Unauthenticated(
                            serverUrl = effectiveServerUrl(),
                            errorMessage = result.message,
                        )
                    }
                    is RefreshResult.Failure -> {
                        // Keep the locally updated user metadata without dropping the user.
                    }
                }
            }
        }
    }

    /**
     * Refreshes the authenticated session after a successful password change.
     *
     * The RunNote backend revokes all sessions on `PATCH /api/v1/me/password`, so refresh typically
     * returns [RefreshResult.SessionExpired]; in that case we land cleanly on Login with a clear
     * notice instead of an error or silent sign-out.
     */
    fun onPasswordChanged() {
        val (startEpoch, opId, startAuthEpoch) = synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isLoggingOut) return
            val op = ++activeRefreshOpId
            Triple(uiSessionEpoch, op, current.authSessionEpoch)
        }
        viewModelScope.launch {
            val result = repository.refreshSession(forceRefresh = true)
            synchronized(stateLock) {
                if (uiSessionEpoch != startEpoch || activeRefreshOpId != opId) return@synchronized
                val state = _uiState.value as? AuthUiState.Authenticated ?: return@synchronized
                if (state.isLoggingOut || state.authSessionEpoch != startAuthEpoch) return@synchronized
                when (result) {
                    is RefreshResult.Success -> {
                        _uiState.value = state.copy(
                            session = result.session,
                            isRefreshing = false,
                            statusMessage = "密码已修改",
                            errorMessage = null,
                        )
                    }
                    is RefreshResult.SessionExpired -> {
                        ++uiSessionEpoch
                        ++activeRefreshOpId
                        resetCompanionStore()
                        _uiState.value = AuthUiState.Unauthenticated(
                            serverUrl = effectiveServerUrl(),
                            noticeMessage = "密码已修改，请使用新密码重新登录",
                        )
                    }
                    is RefreshResult.Failure -> {
                        _uiState.value = state.copy(
                            isRefreshing = false,
                            statusMessage = "密码已修改，如提示登录过期请使用新密码重新登录",
                        )
                    }
                }
            }
        }
    }

    fun onSessionExpired(originEpoch: Long, message: String = "登录已过期，请重新登录") {
        synchronized(stateLock) {
            val current = _uiState.value as? AuthUiState.Authenticated ?: return
            if (current.isLoggingOut || current.authSessionEpoch != originEpoch) return
            ++uiSessionEpoch
            ++activeRefreshOpId
            resetCompanionStore()
            _uiState.value = AuthUiState.Unauthenticated(
                serverUrl = effectiveServerUrl(),
                errorMessage = message.ifBlank { "登录已过期，请重新登录" },
            )
        }
    }

    companion object {
        const val SWITCH_CLEANUP_PENDING_WARNING =
            "已切换服务器，但旧服务器的部分本机数据未能清除。清除完成前无法登录；登录时和下次启动时会自动重试"
        const val LOGIN_BLOCKED_BY_CLEANUP =
            "旧服务器的本机数据仍未能清除，暂时无法登录。请检查存储空间后重试"

        fun factory(
            repository: MobileAuthRepository,
            effectiveServerUrl: () -> String,
            serverSwitcher: ServerSwitcher?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AuthViewModel(
                    repository = repository,
                    defaultServerUrl = effectiveServerUrl(),
                    effectiveServerUrl = effectiveServerUrl,
                    serverSwitcher = serverSwitcher,
                ) as T
            }
        }
    }
}
