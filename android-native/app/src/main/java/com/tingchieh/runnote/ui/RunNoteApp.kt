package com.tingchieh.runnote.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.screens.LoginScreen
import com.tingchieh.runnote.ui.screens.RestoringSessionScreen
import com.tingchieh.runnote.ui.screens.SignedInPlaceholderScreen

@Composable
fun RunNoteApp(
    viewModel: AuthViewModel,
    companionRepository: CompanionRepository? = null,
    offlineSupport: OfflineSupport? = null,
    healthDataSource: HealthDataSource? = null,
    recordingSupport: RecordingSupport? = null,
    openRecordingRequest: Int = 0,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RunNoteAppContent(
        uiState = uiState,
        companionRepository = companionRepository,
        sessionViewModelStoreOwner = viewModel.companionViewModelStoreOwner,
        onServerUrlChange = viewModel::onServerUrlChange,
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
    )
}

@Composable
fun RunNoteAppContent(
    uiState: AuthUiState,
    onServerUrlChange: (String) -> Unit,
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
            LoginScreen(
                state = uiState,
                onServerUrlChange = onServerUrlChange,
                onEmailChange = onEmailChange,
                onPasswordChange = onPasswordChange,
                onTogglePasswordVisibility = onTogglePasswordVisibility,
                onSubmit = onSubmitLogin,
            )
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
