package com.tingchieh.runnote.ui.recording

import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingPermissionPolicy
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingSession
import com.tingchieh.runnote.recording.RecordingSnapshot
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.TreadmillController
import com.tingchieh.runnote.recording.TreadmillSession
import com.tingchieh.runnote.recording.TreadmillSnapshot
import com.tingchieh.runnote.recording.TreadmillUploader
import com.tingchieh.runnote.recording.UploadItem
import com.tingchieh.runnote.recording.UploadQueueState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Optional indoor treadmill engine and manual-activity upload queue attached to [RecordingSupport]. */
class TreadmillSupport(
    val controller: TreadmillController,
    val uploader: TreadmillUploader,
)

/** What the shell needs for recording: the process-wide engine and the account's upload queue. */
class RecordingSupport(
    val controller: RecordingController,
    val uploader: RecordingUploader,
    val device: DeviceLocationStatus,
    val isOnline: () -> Boolean,
    val networkAvailable: Flow<Unit> = emptyFlow(),
    /** Wall clock used to schedule upload retries; must match the uploader's clock. */
    val wallClock: () -> Long = System::currentTimeMillis,
    val treadmill: TreadmillSupport? = null,
    val loadActiveShoes: (suspend () -> List<ShoeItem>)? = null,
)

/** Permission and device facts, read on every resume and after each permission result. */
data class RecordingReadiness(
    val access: LocationAccess,
    val locationEnabled: Boolean,
    val notificationsGranted: Boolean,
    val batterySaverLimitsGps: Boolean,
) {
    val canStart: Boolean get() = RecordingPermissionPolicy.canStart(access, locationEnabled)
}

sealed interface RecordScreenState {
    data object Loading : RecordScreenState

    data class PreRun(val readiness: RecordingReadiness, val gps: GpsSignal) : RecordScreenState

    /** RECORDING, PAUSED, RECOVERED or FINISHING for the signed-in account. */
    data class Active(
        val session: RecordingSession,
        val readiness: RecordingReadiness,
        val gps: GpsSignal,
    ) : RecordScreenState

    data class Finished(val outcome: FinishOutcome, val item: UploadItem?) : RecordScreenState

    /** The unfinished session on this device belongs to another account; it is never shown. */
    data object ForeignSession : RecordScreenState
}

data class RecordUiState(
    val screen: RecordScreenState,
    val online: Boolean,
    val queue: List<UploadItem> = emptyList(),
    val flushing: Boolean = false,
    val error: String? = null,
)

/**
 * Pure mapping from engine, queue and device facts to the screen. A session or queue row of any
 * other account never reaches the UI.
 */
fun recordUiStateOf(
    snapshot: RecordingSnapshot,
    queue: UploadQueueState,
    accountKey: String,
    readiness: RecordingReadiness,
    gps: GpsSignal,
    online: Boolean,
): RecordUiState {
    val items = if (queue.accountKey == accountKey) queue.items.filter { it.accountKey == accountKey } else emptyList()
    val session = snapshot.session
    val finish = snapshot.lastFinish
    val screen = when {
        !snapshot.loaded -> RecordScreenState.Loading
        session != null && session.accountKey != accountKey -> RecordScreenState.ForeignSession
        session != null && session.phase != RecordingPhase.IDLE -> RecordScreenState.Active(session, readiness, gps)
        finish is FinishOutcome.Saved && finish.item.accountKey == accountKey ->
            RecordScreenState.Finished(finish, items.firstOrNull { it.idempotencyKey == finish.item.idempotencyKey } ?: finish.item)
        finish is FinishOutcome.NotEnoughPoints -> RecordScreenState.Finished(finish, null)
        else -> RecordScreenState.PreRun(readiness, gps)
    }
    return RecordUiState(
        screen = screen,
        online = online,
        queue = items,
        flushing = queue.flushing && queue.accountKey == accountKey,
        // The queue's storage error belongs on the pre-run/queue page, not over a live run.
        error = snapshot.error ?: queue.storageError?.takeIf { queue.accountKey == accountKey && screen !is RecordScreenState.Active },
    )
}

/** Shell strip "● 记录中 · 3.42 km": only for this account's live or paused session. */
fun activeSessionFor(snapshot: RecordingSnapshot, accountKey: String): RecordingSession? =
    snapshot.session?.takeIf { it.accountKey == accountKey && it.isActive }

/** Shell strip "● 跑步机 · 12:34": only for this account's active or paused treadmill session. */
fun activeTreadmillSessionFor(snapshot: TreadmillSnapshot, accountKey: String): TreadmillSession? =
    snapshot.session?.takeIf { it.accountKey == accountKey && it.isActive }
