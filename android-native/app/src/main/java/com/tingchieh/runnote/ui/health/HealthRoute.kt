package com.tingchieh.runnote.ui.health

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthMetric

private const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"

/** Binds the health panel to the system permission flow and the foreground lifecycle. */
@Composable
fun HealthRoute(
    source: HealthDataSource,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    scrollToTopTrigger: Int = 0,
) {
    // Scoped to this navigation entry; tab switches save the entry, so ON_STOP (onHidden) clears
    // every Health Connect value from memory whenever the Health tab leaves the foreground.
    val healthViewModel: HealthViewModel = viewModel(factory = HealthViewModel.factory(source))
    val state by healthViewModel.uiState.collectAsStateWithLifecycle()
    val system = rememberHealthSystemActions(healthViewModel)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { healthViewModel.onVisible() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { healthViewModel.onHidden() }

    HealthScreen(
        state = state,
        onBack = onBack,
        showBackButton = showBackButton,
        onRequestPermissions = system.requestPermissions,
        onManagePermissions = system.managePermissions,
        onInstallProvider = system.installProvider,
        onRetry = healthViewModel::refresh,
        onPreviousDay = healthViewModel::previousDay,
        onNextDay = healthViewModel::nextDay,
        onToday = healthViewModel::showToday,
        scrollToTopTrigger = scrollToTopTrigger,
    )
}

/** The three ways the health panel hands over to the system: permission sheet, settings, store. */
internal class HealthSystemActions(
    val requestPermissions: () -> Unit,
    val managePermissions: () -> Unit,
    val installProvider: () -> Unit,
)

@Composable
internal fun rememberHealthSystemActions(healthViewModel: HealthViewModel): HealthSystemActions {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted -> healthViewModel.onPermissionResult(granted) }
    return remember(context, permissionLauncher) {
        HealthSystemActions(
            requestPermissions = {
                runCatching { permissionLauncher.launch(HealthMetric.allPermissions) }
                    .onFailure { openHealthSettings(context) }
            },
            managePermissions = { openHealthSettings(context) },
            installProvider = {
                val opened = startSafely(
                    context,
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"),
                    ).setPackage("com.android.vending"),
                )
                // Devices without the Play Store (emulators, some regions) fall back to the web listing.
                if (!opened) {
                    startSafely(
                        context,
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://play.google.com/store/apps/details?id=$PROVIDER_PACKAGE"),
                        ),
                    )
                }
            },
        )
    }
}

internal fun openHealthSettings(context: Context) {
    val manage = runCatching { HealthConnectClient.getHealthConnectManageDataIntent(context) }.getOrNull()
    if (manage == null || !startSafely(context, manage)) {
        startSafely(context, Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
    }
}

private fun startSafely(context: Context, intent: Intent): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
