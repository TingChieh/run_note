package com.tingchieh.runnote.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.daily.DailyHealthSupport
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.screens.LoginScreen
import com.tingchieh.runnote.ui.screens.RestoringSessionScreen
import com.tingchieh.runnote.ui.screens.SignedInPlaceholderScreen
import com.tingchieh.runnote.ui.server.ServerSettingsRoute
import com.tingchieh.runnote.ui.server.ServerSettingsSupport
import com.tingchieh.runnote.ui.theme.AppearancePreferenceStore

@Composable
fun RunNoteApp(
    viewModel: AuthViewModel,
    companionRepository: CompanionRepository? = null,
    offlineSupport: OfflineSupport? = null,
    healthDataSource: HealthDataSource? = null,
    recordingSupport: RecordingSupport? = null,
    openRecordingRequest: Int = 0,
    serverSettings: ServerSettingsSupport? = null,
    dailyHealthSupport: DailyHealthSupport? = null,
    appearanceStore: AppearancePreferenceStore? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RunNoteAppContent(
        uiState = uiState,
        companionRepository = companionRepository,
        sessionViewModelStoreOwner = viewModel.companionViewModelStoreOwner,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onTogglePasswordVisibility = viewModel::onTogglePasswordVisibility,
        onSubmitLogin = viewModel::submitLogin,
        onRetryRestore = viewModel::restoreSession,
        onCancelRestore = viewModel::cancelRestoreAndSignOut,
        onContinueOffline = viewModel::continueOffline,
        offlineSupport = offlineSupport,
        healthDataSource = healthDataSource,
        recordingSupport = recordingSupport,
        openRecordingRequest = openRecordingRequest,
        onRefreshSession = viewModel::refreshSession,
        onLogout = viewModel::logout,
        onProfileUpdated = viewModel::onProfileUpdated,
        onPasswordChanged = viewModel::onPasswordChanged,
        serverSettings = serverSettings,
        onSwitchServer = viewModel::switchServer,
        dailyHealthSupport = dailyHealthSupport,
        appearanceStore = appearanceStore,
    )
}

@Composable
fun RunNoteAppContent(
    uiState: AuthUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmitLogin: () -> Unit,
    onRetryRestore: () -> Unit,
    onCancelRestore: () -> Unit,
    onRefreshSession: () -> Unit,
    onLogout: () -> Unit,
    companionRepository: CompanionRepository? = null,
    sessionViewModelStoreOwner: ViewModelStoreOwner? = null,
    onContinueOffline: () -> Unit = {},
    offlineSupport: OfflineSupport? = null,
    healthDataSource: HealthDataSource? = null,
    recordingSupport: RecordingSupport? = null,
    openRecordingRequest: Int = 0,
    serverSettings: ServerSettingsSupport? = null,
    onSwitchServer: (String?) -> Boolean = { false },
    dailyHealthSupport: DailyHealthSupport? = null,
    appearanceStore: AppearancePreferenceStore? = null,
    onProfileUpdated: (MobileUser) -> Unit = {},
    onPasswordChanged: () -> Unit = {},
) {
    when (uiState) {
        is AuthUiState.Restoring -> {
            RestoringSessionScreen(
                state = uiState,
                onRetry = onRetryRestore,
                onCancelToLogin = onCancelRestore,
                onContinueOffline = onContinueOffline,
            )
        }
        is AuthUiState.Unauthenticated -> {
            var showServerSettings by rememberSaveable { mutableStateOf(false) }
            if (serverSettings != null && showServerSettings) {
                // A sign-in can expire while a run is being recorded; the recording (keyed to the
                // previous server and account) keeps going, so switching is refused as it is when
                // signed in. A RECOVERED session (interrupted, no GPS running) does not block.
                val recordingSnapshot = recordingSupport?.controller?.state?.collectAsStateWithLifecycle()?.value
                val recordingRunning = recordingSnapshot?.session
                    ?.let { it.isActive && it.phase != RecordingPhase.RECOVERED } == true
                ServerSettingsRoute(
                    support = serverSettings,
                    switchServer = onSwitchServer,
                    onClose = { showServerSettings = false },
                    viewModelKey = "server_settings_login",
                    recordingInProgress = recordingRunning,
                    standalone = true,
                )
            } else {
                LoginScreen(
                    state = uiState,
                    onEmailChange = onEmailChange,
                    onPasswordChange = onPasswordChange,
                    onTogglePasswordVisibility = onTogglePasswordVisibility,
                    onSubmit = onSubmitLogin,
                    onChangeServer = serverSettings?.let { { showServerSettings = true } },
                )
            }
        }
        is AuthUiState.Authenticated -> {
            if (companionRepository != null) {
                key(uiState.authSessionEpoch, uiState.session.serverUrl, uiState.session.user.id) {
                    CompanionShell(
                        authState = uiState,
                        repository = companionRepository,
                        sessionViewModelStoreOwner = sessionViewModelStoreOwner,
                        onRefreshSession = onRefreshSession,
                        onLogout = onLogout,
                        offlineSupport = offlineSupport,
                        healthDataSource = healthDataSource,
                        recordingSupport = recordingSupport,
                        openRecordingRequest = openRecordingRequest,
                        serverSettings = serverSettings,
                        onSwitchServer = onSwitchServer,
                        dailyHealthSupport = dailyHealthSupport,
                        appearanceStore = appearanceStore,
                        onProfileUpdated = onProfileUpdated,
                        onPasswordChanged = onPasswordChanged,
                    )
                }
            } else {
                SignedInPlaceholderScreen(
                    state = uiState,
                    onRefreshSession = onRefreshSession,
                    onLogout = onLogout,
                )
            }
        }
    }
}
