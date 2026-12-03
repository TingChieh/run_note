package com.tingchieh.runnote.recording

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tingchieh.runnote.RunNoteApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service of type `location` that keeps GPS running while a session is RECORDING,
 * screen off or app in the background. It holds no state of its own: it follows
 * [RecordingController.state], feeds fixes back, and stops itself once no session is active.
 *
 * Started only from the visible app (start or resume), which is what grants while-in-use location
 * to the service; no background location permission is involved. After a process kill the system
 * may restart it (START_STICKY): if it may still go foreground it continues the session in a new
 * segment, otherwise the session stays RECOVERED until the user resumes it from the app.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: RecordingController
    private lateinit var location: PlatformLocationSource
    private var observer: Job? = null
    private var locationOn = false
    private var lastFix: LocationFix? = null
    private var lastFixElapsedMs: Long? = null
    private var lastNotified: String? = null

    override fun onCreate() {
        super.onCreate()
        controller = (application as RunNoteApplication).recordingController
        location = PlatformLocationSource(this)
        RecordingNotifications.ensureChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val restartedBySystem = intent == null
        if (!location.hasFineLocation() || !goForeground()) {
            // No while-in-use access, or the system refused the foreground start (e.g. the app
            // went to the background meanwhile): no GPS will arrive, so a RECORDING session must
            // not keep counting. It becomes RECOVERED and the app offers 继续. Stop right after
            // that single write.
            scope.launch {
                controller.ensureLoaded()
                controller.interrupt()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE -> scope.launch { controller.pause() }
            ACTION_RESUME -> scope.launch { controller.resume() }
        }
        if (observer == null) {
            observer = scope.launch {
                controller.ensureLoaded()
                if (restartedBySystem) controller.resumeAfterRestart()
                launch { tick() }
                controller.state.collect { reconcile(it.session) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopLocation()
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            RecordingNotifications.NOTIFICATION_ID,
            RecordingNotifications.build(this, controller.state.value.session, controller.gps.value, wallNow(), elapsedNow()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        true
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException (Android 12+) is an IllegalStateException.
        false
    }

    private fun reconcile(session: RecordingSession?) {
        when {
            !keepsServiceRunning(session) -> {
                stopLocation()
                controller.updateGps(GpsSignal.Unknown)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            session?.phase == RecordingPhase.RECORDING -> startLocation()
            else -> stopLocation()
        }
        publishGps()
        notifyIfChanged(session)
    }

    private fun startLocation() {
        if (locationOn) return
        locationOn = location.start { fix, fixElapsedMs ->
            lastFix = fix
            lastFixElapsedMs = fixElapsedMs
            publishGps()
            scope.launch { controller.onFix(fix) }
        }
    }

    private fun stopLocation() {
        if (!locationOn) return
        location.stop()
        locationOn = false
        lastFix = null
        lastFixElapsedMs = null
    }

    /** Once a second: GPS freshness and location-services state; every 5 s a persisted heartbeat. */
    private suspend fun tick() {
        var seconds = 0
        while (scope.isActive) {
            delay(1_000)
            seconds++
            val session = controller.state.value.session
            if (session?.phase == RecordingPhase.RECORDING) {
                publishGps()
                if (seconds % HEARTBEAT_SECONDS == 0) controller.heartbeat()
            }
            notifyIfChanged(controller.state.value.session)
        }
    }

    private fun publishGps() {
        val session = controller.state.value.session
        if (session?.phase != RecordingPhase.RECORDING) return
        controller.updateGps(gpsSignalOf(location.isLocationEnabled(), lastFix, lastFixElapsedMs, elapsedNow()))
    }

    /** The chronometer ticks by itself; the text only changes with distance, phase or GPS. */
    private fun notifyIfChanged(session: RecordingSession?) {
        if (session == null) return
        // Android 13+: without POST_NOTIFICATIONS the update would be dropped anyway (recording
        // goes on; the screen says notifications are off). Checked before the change key, so the
        // first update after the user grants it is posted.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val gps = controller.gps.value
        val key = "${session.phase}|${formatKey(session.distanceM)}|${gps::class.simpleName}|" +
            "${(gps as? GpsSignal.Fix)?.accuracyM?.toInt()}|${session.accumulatedActiveMs / 1000}"
        if (key == lastNotified) return
        lastNotified = key
        runCatching {
            NotificationManagerCompat.from(this).notify(
                RecordingNotifications.NOTIFICATION_ID,
                RecordingNotifications.build(this, session, gps, wallNow(), elapsedNow()),
            )
        }
    }

    private fun formatKey(distanceM: Double) = (distanceM / 10).toLong()

    private fun wallNow() = System.currentTimeMillis()

    private fun elapsedNow() = SystemClock.elapsedRealtime()

    companion object {
        /**
         * Recording, paused or recovered for its own account keeps the service (and its notification
         * with 暂停 / 继续). A run parked for another account's sign-in does not: after a sticky
         * restart nobody is signed in to resume it, so there is nothing to show.
         */
        internal fun keepsServiceRunning(session: RecordingSession?): Boolean = session != null && when (session.phase) {
            RecordingPhase.RECORDING, RecordingPhase.PAUSED -> true
            RecordingPhase.RECOVERED -> !session.isParked
            RecordingPhase.IDLE, RecordingPhase.FINISHING -> false
        }

        const val ACTION_START = "com.tingchieh.runnote.recording.START"
        const val ACTION_PAUSE = "com.tingchieh.runnote.recording.PAUSE"
        const val ACTION_RESUME = "com.tingchieh.runnote.recording.RESUME"
        private const val HEARTBEAT_SECONDS = 5

        /** Call only from the visible app, after the controller is RECORDING. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java).setAction(ACTION_START),
            )
        }
    }
}
