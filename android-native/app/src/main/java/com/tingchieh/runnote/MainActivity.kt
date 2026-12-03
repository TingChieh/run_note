package com.tingchieh.runnote

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.data.AuthorizedCompanionRepository
import com.tingchieh.runnote.data.CachingCompanionRepository
import com.tingchieh.runnote.health.HealthConnectDataSource
import com.tingchieh.runnote.sync.ActivitySyncEngine
import com.tingchieh.runnote.sync.networkAvailableEvents
import com.tingchieh.runnote.ui.RunNoteApp
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme

class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels {
        val app = application as RunNoteApplication
        AuthViewModel.factory(
            repository = app.authRepository,
            defaultServerUrl = BuildConfig.RUNNOTE_SERVER_URL,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val darkTheme = isSystemInDarkTheme()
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
                )
                val repository = CachingCompanionRepository(remote, app.cacheStore)
                val offline = OfflineSupport(
                    sync = ActivitySyncEngine(remote, app.cacheStore),
                    servingCache = repository.servingCache,
                    networkAvailable = networkAvailableEvents(app),
                )
                repository to offline
            }
            val healthDataSource = remember(application) { HealthConnectDataSource(application) }

            RunNoteTheme(darkTheme = darkTheme) {
                RunNoteApp(
                    viewModel = authViewModel,
                    companionRepository = services.first,
                    offlineSupport = services.second,
                    healthDataSource = healthDataSource,
                )
            }
        }
    }
}
