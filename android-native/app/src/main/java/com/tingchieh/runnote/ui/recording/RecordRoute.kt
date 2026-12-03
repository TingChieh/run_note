package com.tingchieh.runnote.ui.recording

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.LocationFix
import com.tingchieh.runnote.recording.PlatformLocationSource
import com.tingchieh.runnote.recording.RecordingPermissionPolicy
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingService
import com.tingchieh.runnote.recording.gpsSignalOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PREFS = "runnote_recording"
private const val KEY_LOCATION_ASKED = "location_permission_requested"

/** Binds [RecordScreen] to the engine, the system permission dialogs and the foreground service. */
@Composable
fun RecordRoute(
    support: RecordingSupport,
    accountKey: String,
    timezone: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val controller = support.controller
    val snapshot by controller.state.collectAsStateWithLifecycle()
    val gps by controller.gps.collectAsStateWithLifecycle()
    val queue by support.uploader.state.collectAsStateWithLifecycle()
    val prefs = remember(context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    var readinessRevision by remember { mutableIntStateOf(0) }
    val readiness = remember(readinessRevision) { readReadiness(support.device, activity, prefs) }
    var online by remember { mutableStateOf(support.isOnline()) }
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var nowWall by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(accountKey) {
        controller.bindAccount(accountKey)
        support.uploader.refresh(accountKey)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        readinessRevision++
        online = support.isOnline()
    }

    // GPS readiness on the pre-run screen only: the service owns GPS once recording starts.
    val previewGps = snapshot.loaded && snapshot.session == null && snapshot.lastFinish == null &&
        readiness.access == LocationAccess.GRANTED && readiness.locationEnabled
    val preview = remember { PreviewGps() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(previewGps, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (previewGps) preview.start(context)
                Lifecycle.Event.ON_STOP -> preview.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            preview.stop()
            if (controller.state.value.session?.phase != RecordingPhase.RECORDING) controller.updateGps(GpsSignal.Unknown)
        }
    }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowElapsed = SystemClock.elapsedRealtime()
                nowWall = System.currentTimeMillis()
                online = support.isOnline()
                if (preview.running) {
                    controller.updateGps(
                        gpsSignalOf(support.device.isLocationEnabled(), preview.lastFix, preview.lastFixElapsedMs, nowElapsed),
                    )
                }
                delay(1_000 - (nowElapsed % 1_000).coerceIn(0, 999))
            }
        }
    }

    val startRecording: () -> Unit = {
        scope.launch {
            preview.stop()
            val started = controller.start(accountKey, timezone)
            if (started.session?.phase == RecordingPhase.RECORDING && !startService(context)) controller.interrupt()
        }
    }
    // The result only refreshes the screen; starting stays an explicit tap.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        prefs.edit().putBoolean(KEY_LOCATION_ASKED, true).apply()
        readinessRevision++
    }

    val state = recordUiStateOf(snapshot, queue, accountKey, readiness, gps, online)
    RecordScreen(
        state = state,
        nowElapsedMs = nowElapsed,
        nowWallMs = nowWall,
        actions = RecordActions(
            onBack = onBack,
            onRequestPermission = {
                permissionLauncher.launch(
                    RecordingPermissionPolicy.permissionsToRequest(notificationsGranted = support.device.hasNotificationPermission()),
                )
            },
            onOpenAppSettings = {
                startSafely(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
            onOpenLocationSettings = { startSafely(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            onStart = startRecording,
            onPause = { scope.launch { controller.pause() } },
            onResume = {
                scope.launch {
                    val resumed = controller.resume()
                    if (resumed.session?.phase == RecordingPhase.RECORDING && !startService(context)) controller.interrupt()
                }
            },
            onFinish = {
                scope.launch {
                    controller.finish()
                    support.uploader.flush(accountKey)
                }
            },
            onDiscard = { scope.launch { controller.discard() } },
            onDone = {
                controller.acknowledgeFinish()
                onBack()
            },
            onRetryUpload = { key -> scope.launch { support.uploader.flush(accountKey, force = true, onlyKey = key) } },
            onDeleteUpload = { key -> scope.launch { support.uploader.discard(accountKey, key) } },
        ),
    )
}

/** Foreground-only GPS for the "定位精度" readout before a run. */
private class PreviewGps {
    private var source: PlatformLocationSource? = null
    var lastFix: LocationFix? = null
        private set
    var lastFixElapsedMs: Long? = null
        private set
    val running: Boolean get() = source != null

    fun start(context: Context) {
        if (source != null) return
        val created = PlatformLocationSource(context)
        if (created.start { fix, elapsed ->
                lastFix = fix
                lastFixElapsedMs = elapsed
            }
        ) {
            source = created
        }
    }

    fun stop() {
        source?.stop()
        source = null
        lastFix = null
        lastFixElapsedMs = null
    }
}

private fun readReadiness(device: DeviceLocationStatus, activity: Activity?, prefs: SharedPreferences): RecordingReadiness {
    val rationale = activity?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
    } ?: false
    return RecordingReadiness(
        access = RecordingPermissionPolicy.locationAccess(
            fineGranted = device.hasFineLocation(),
            coarseGranted = device.hasCoarseLocation(),
            askedBefore = prefs.getBoolean(KEY_LOCATION_ASKED, false),
            shouldShowRationale = rationale,
        ),
        locationEnabled = device.isLocationEnabled(),
        notificationsGranted = device.hasNotificationPermission(),
        batterySaverLimitsGps = device.gpsLimitedByBatterySaver(),
    )
}

/**
 * Reached from a visible screen, so the start is normally allowed. It can still be refused if the
 * app went to the background while the session was being saved; the caller then interrupts the
 * session rather than show a recording that receives no GPS.
 */
private fun startService(context: Context): Boolean = try {
    RecordingService.start(context)
    true
} catch (_: IllegalStateException) {
    // ForegroundServiceStartNotAllowedException (Android 12+) is an IllegalStateException.
    false
} catch (_: SecurityException) {
    false
}

private fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Nothing to open on this device; the on-screen explanation still stands.
    } catch (_: SecurityException) {
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
