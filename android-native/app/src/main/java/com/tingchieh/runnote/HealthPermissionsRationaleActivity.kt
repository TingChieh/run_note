package com.tingchieh.runnote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tingchieh.runnote.ui.health.HealthRationaleScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Entry point for Health Connect's "why does this app ask" link (provider app on Android 10-13,
 * system permission screens on 14+). Static text only.
 */
class HealthPermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RunNoteTheme {
                HealthRationaleScreen(onClose = ::finish)
            }
        }
    }
}
