package com.tingchieh.runnote.recording

/**
 * Lifecycle of the one local recording session.
 *
 * ```
 * IDLE ──start──▶ RECORDING ──pause──▶ PAUSED ──resume──▶ RECORDING
 *                  │   ▲                 │
 *     process dies │   │ resume          │ finish
 *                  ▼   │                 ▼
 *               RECOVERED ──finish──▶ FINISHING ──committed to upload queue──▶ IDLE
 * ```
 *
 * RECOVERED is what a RECORDING session becomes when it is loaded from disk with no live engine:
 * the process died while recording. Its open interval is closed at the last persisted heartbeat,
 * so the timer never counts time nothing was measured. FINISHING found on disk is completed
 * without asking (the user already chose to finish).
 *
 * Sessions are kept per account: when another account signs in, a session of the previous account
 * is parked as RECOVERED ([InterruptReason.ACCOUNT_SWITCH]) with its points kept, and waits for
 * that account to sign in again. The engine works only on the signed-in account's session.
 */
enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
    RECOVERED,
    FINISHING,
}

/** Why a session is RECOVERED, for the notice the original account sees. */
enum class InterruptReason {
    /** The process died while recording (or a legacy row with no reason). */
    PROCESS_DEATH,

    /** The foreground service could not start, so no GPS could arrive. */
    SERVICE_REFUSED,

    /** Another account signed in (e.g. after this account's sign-in expired) while it was unfinished. */
    ACCOUNT_SWITCH,
}

/** One fix as the location provider delivered it, before any filtering. */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val timeMs: Long,
    val accuracyM: Float?,
    val altitudeM: Double?,
)

/** An accepted, persisted track point. [seq] is unique and dense within the session. */
data class TrackPoint(
    val seq: Long,
    val segment: Int,
    val latitude: Double,
    val longitude: Double,
    val timeMs: Long,
    val accuracyM: Float?,
    val altitudeM: Double?,
)

/**
 * The persisted state of the active session. Elapsed time is the sum of closed recording
 * intervals ([accumulatedActiveMs]) plus the open one, measured on the monotonic clock while the
 * process lives ([activeSinceElapsedMs]) and on the wall clock when recovering from a dead process
 * ([activeSinceWallMs] against [lastHeartbeatWallMs]).
 */
data class RecordingSession(
    val sessionId: String,
    val accountKey: String,
    val timezone: String,
    val phase: RecordingPhase,
    val startedAtWallMs: Long,
    val accumulatedActiveMs: Long,
    val activeSinceWallMs: Long?,
    val activeSinceElapsedMs: Long?,
    val lastHeartbeatWallMs: Long,
    val segment: Int,
    val pointCount: Long,
    val distanceM: Double,
    val lastPoint: TrackPoint?,
    /** Wall time the session was last recovered from a dead process, for the UI notice. */
    val recoveredAtWallMs: Long? = null,
    val rejectedFixCount: Long = 0,
    val pointLimitReached: Boolean = false,
    /** Set with [recoveredAtWallMs]; null on rows written before it existed (treated as a process death). */
    val interruptReason: InterruptReason? = null,
) {
    fun elapsedMs(nowElapsedMs: Long): Long {
        val open = activeSinceElapsedMs?.let { (nowElapsedMs - it).coerceAtLeast(0) } ?: 0L
        return accumulatedActiveMs + open
    }

    /**
     * The last segment the server accepts ([RecordingStateMachine.MAX_SEGMENTS]) already holds
     * points, so the run cannot be resumed without measuring across the gap: it can only be
     * finished (or discarded). Nothing recorded is lost.
     */
    val segmentLimitReached: Boolean
        get() = segment >= RecordingStateMachine.MAX_SEGMENTS - 1 && lastPoint?.segment == segment

    /** Set aside for another account's sign-in ([RecordingStateMachine.park]); only its own account may resume it. */
    val isParked: Boolean
        get() = phase == RecordingPhase.RECOVERED && interruptReason == InterruptReason.ACCOUNT_SWITCH

    val isActive: Boolean
        get() = phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED ||
            phase == RecordingPhase.RECOVERED || phase == RecordingPhase.FINISHING
}

/** Signal quality for the status line. Never derived from anything but real fixes. */
sealed interface GpsSignal {
    data object Unknown : GpsSignal
    data object LocationDisabled : GpsSignal
    data object Searching : GpsSignal
    data class Fix(val accuracyM: Float?, val ageMs: Long) : GpsSignal
    data class Weak(val accuracyM: Float?) : GpsSignal
}

const val GPS_FIX_STALE_MS = 10_000L
const val MAX_ACCEPTED_ACCURACY_M = 50f

fun gpsSignalOf(
    locationEnabled: Boolean,
    lastFix: LocationFix?,
    lastFixElapsedMs: Long?,
    nowElapsedMs: Long,
): GpsSignal {
    if (!locationEnabled) return GpsSignal.LocationDisabled
    if (lastFix == null || lastFixElapsedMs == null) return GpsSignal.Searching
    val age = (nowElapsedMs - lastFixElapsedMs).coerceAtLeast(0)
    if (age > GPS_FIX_STALE_MS) return GpsSignal.Searching
    val accuracy = lastFix.accuracyM
    if (accuracy != null && accuracy > MAX_ACCEPTED_ACCURACY_M) return GpsSignal.Weak(accuracy)
    return GpsSignal.Fix(accuracy, age)
}
