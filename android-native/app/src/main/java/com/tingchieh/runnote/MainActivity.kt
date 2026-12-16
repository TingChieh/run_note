package com.tingchieh.runnote

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.data.AuthorizedCompanionRepository
import com.tingchieh.runnote.data.CachingCompanionRepository
import com.tingchieh.runnote.health.HealthConnectDataSource
import com.tingchieh.runnote.recording.PlatformLocationSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.TreadmillUploader
import com.tingchieh.runnote.strength.StrengthUploader
import com.tingchieh.runnote.ui.strength.StrengthSupport
import com.tingchieh.runnote.sync.isNetworkAvailable
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.recording.TreadmillSupport
import com.tingchieh.runnote.ui.server.ServerSettingsSupport
import com.tingchieh.runnote.sync.ActivitySyncEngine
import com.tingchieh.runnote.sync.networkAvailableEvents
import com.tingchieh.runnote.ui.RunNoteApp
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.daily.DailyHealthSupport
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import com.tingchieh.runnote.ui.theme.RunNoteTheme

private class AppServices(
    val repository: CachingCompanionRepository,
    val offline: OfflineSupport,
    val recording: RecordingSupport,
    val daily: DailyHealthSupport,
    val strength: StrengthSupport,
)

class MainActivity : ComponentActivity() {

    /** Bumped by the recording notification so the shell opens the recording screen. */
    private val openRecordingRequest = mutableIntStateOf(0)

    private val authViewModel: AuthViewModel by viewModels {
        val app = application as RunNoteApplication
        AuthViewModel.factory(
            repository = app.authRepository,
            effectiveServerUrl = { app.serverConfigStore.config.value.url },
            serverSwitcher = app.serverSwitcher,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val app = application as RunNoteApplication
            val appearance by app.appearanceStore.preference.collectAsStateWithLifecycle()
            val darkTheme = appearance.resolveDarkTheme(systemDarkTheme = isSystemInDarkTheme())
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        lightScrim = AndroidColor.TRANSPARENT,
                        darkScrim = AndroidColor.TRANSPARENT,
                        detectDarkMode = { darkTheme },
                    ),
                    navigationBarStyle = SystemBarStyle.auto(
                        lightScrim = AndroidColor.TRANSPARENT,
                        darkScrim = AndroidColor.TRANSPARENT,
                        detectDarkMode = { darkTheme },
                    ),
                )
                onDispose {}
            }

            val services = remember(application, authViewModel) {
                val app = application as RunNoteApplication
                val remote = AuthorizedCompanionRepository(
                    api = app.companionApi,
                    authRepository = app.authRepository,
                    onSessionUpdated = authViewModel::onSessionUpdated,
                    onSessionExpired = authViewModel::onSessionExpired,
                    uploadApi = app.recordingUploadApi,
                    treadmillUploadApi = app.treadmillUploadApi,
                    wellbeingApi = app.wellbeingApi,
                    healthSyncApi = app.healthSyncApi,
                    medicationApi = app.medicationApi,
                    strengthApi = app.strengthApi,
                )
                val repository = CachingCompanionRepository(remote, app.cacheStore)
                val offline = OfflineSupport(
                    sync = ActivitySyncEngine(remote, app.cacheStore),
                    servingCache = repository.servingCache,
                    networkAvailable = networkAvailableEvents(app),
                )
                val location = PlatformLocationSource(app)
                val recording = RecordingSupport(
                    controller = app.recordingController,
                    uploader = RecordingUploader(
                        store = app.recordingStore,
                        source = remote,
                        isOnline = { isNetworkAvailable(app) },
                    ),
                    device = location,
                    isOnline = { isNetworkAvailable(app) },
                    networkAvailable = networkAvailableEvents(app),
                    treadmill = TreadmillSupport(
                        controller = app.treadmillController,
                        uploader = TreadmillUploader(
                            store = app.treadmillStore,
                            source = remote,
                            isOnline = { isNetworkAvailable(app) },
                        ),
                    ),
                    loadActiveShoes = {
                        runCatching { repository.getActiveShoes(limit = 50).items }.getOrDefault(emptyList())
                    },
                )
                val daily = DailyHealthSupport(
                    wellbeing = remote,
                    healthSync = remote,
                    medications = remote,
                    saver = WellbeingSaver(remote, app.privateHealthStore),
                    drafts = app.privateHealthStore,
                    settingsCache = app.privateHealthStore,
                    isOnline = { isNetworkAvailable(app) },
                    networkAvailable = networkAvailableEvents(app),
                )
                val strength = StrengthSupport(
                    remote = remote,
                    uploader = StrengthUploader(
                        store = app.strengthStore,
                        remote = remote,
                        isOnline = { isNetworkAvailable(app) },
                    ),
                    store = app.strengthStore,
                    sessions = app.strengthSessions,
                    isOnline = { isNetworkAvailable(app) },
                    networkAvailable = networkAvailableEvents(app, includeLoss = true),
                )
                AppServices(repository, offline, recording, daily, strength)
            }
            val healthDataSource = remember(application) { HealthConnectDataSource(application) }
            val serverSettings = remember(application) {
                val app = application as RunNoteApplication
                ServerSettingsSupport(
                    store = app.serverConfigStore,
                    healthChecker = app.serverHealthChecker,
                    allowLoopbackHttp = BuildConfig.DEBUG,
                )
            }

            RunNoteTheme(
                darkTheme = darkTheme,
                useSystemColor = appearance.useSystemColor,
                useLiquidGlass = appearance.useLiquidGlass,
            ) {
                RunNoteApp(
                    viewModel = authViewModel,
                    companionRepository = services.repository,
                    offlineSupport = services.offline,
                    healthDataSource = healthDataSource,
                    recordingSupport = services.recording,
                    dailyHealthSupport = services.daily,
                    strengthSupport = services.strength,
                    openRecordingRequest = openRecordingRequest.intValue,
                    serverSettings = serverSettings,
                    appearanceStore = app.appearanceStore,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_RECORDING) openRecordingRequest.intValue++
    }

    companion object {
        const val ACTION_OPEN_RECORDING = "com.tingchieh.runnote.OPEN_RECORDING"
    }
}
