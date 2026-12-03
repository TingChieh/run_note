package com.tingchieh.runnote.ui.health

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
) {
    val context = LocalContext.current
    // Scoped to this navigation entry: popping the screen discards every health value.
    val healthViewModel: HealthViewModel = viewModel(factory = HealthViewModel.factory(source))
    val state by healthViewModel.uiState.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted -> healthViewModel.onPermissionResult(granted) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { healthViewModel.onVisible() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { healthViewModel.onHidden() }

    HealthScreen(
        state = state,
        onBack = onBack,
        showBackButton = showBackButton,
        onRequestPermissions = {
            runCatching { permissionLauncher.launch(HealthMetric.allPermissions) }
                .onFailure { openHealthSettings(context) }
        },
        onManagePermissions = { openHealthSettings(context) },
        onInstallProvider = {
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
        onRetry = healthViewModel::refresh,
        onPreviousDay = healthViewModel::previousDay,
        onNextDay = healthViewModel::nextDay,
    )
}

private fun openHealthSettings(context: Context) {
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
