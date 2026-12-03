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
import com.tingchieh.runnote.ui.RunNoteApp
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

            val companionRepository = remember(application, authViewModel) {
                val app = application as RunNoteApplication
                AuthorizedCompanionRepository(
                    api = app.companionApi,
                    authRepository = app.authRepository,
                    onSessionUpdated = authViewModel::onSessionUpdated,
                    onSessionExpired = authViewModel::onSessionExpired,
                )
            }

            RunNoteTheme(darkTheme = darkTheme) {
                RunNoteApp(
                    viewModel = authViewModel,
                    companionRepository = companionRepository,
                )
            }
        }
    }
}
