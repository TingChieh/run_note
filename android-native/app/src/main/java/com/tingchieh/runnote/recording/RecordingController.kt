package com.tingchieh.runnote.recording

import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

interface RecordingClock {
    fun wallMs(): Long
    fun elapsedMs(): Long

    object System : RecordingClock {
        override fun wallMs(): Long = java.lang.System.currentTimeMillis()
        override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
    }
}

sealed interface FinishOutcome {
    data class Saved(val item: UploadItem) : FinishOutcome
    /** Fewer than two accepted points: nothing the server could import, so nothing was kept. */
    data object NotEnoughPoints : FinishOutcome
}

data class RecordingSnapshot(
    val loaded: Boolean = false,
    val session: RecordingSession? = null,
    val lastFinish: FinishOutcome? = null,
    val error: String? = null,
)

/**
 * The single owner of the recording session in this process. The foreground service feeds it
 * fixes and follows its phase; the UI sends commands and renders [state]. Every change is written
 * to [store] before it is published, so what the screen shows is what survives a process kill.
 *
 * [state] holds one session: the signed-in account's ([bindAccount]). Until an account is bound
 * (a sticky service restart in a fresh process) it is the most recently written session.
 */
class RecordingController(
    private val store: RecordingStore,
    private val clock: RecordingClock = RecordingClock.System,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val newSessionId: () -> String = { UUID.randomUUID().toString() },
    private val creatorVersion: String = "",
) {
    private val mutex = Mutex()

    /** The signed-in account, once the UI has bound one; null in a process started by a sticky restart. */
    private var boundAccountKey: String? = null
    private val _state = MutableStateFlow(RecordingSnapshot())
    val state: StateFlow<RecordingSnapshot> = _state.asStateFlow()

    private val _gps = MutableStateFlow<GpsSignal>(GpsSignal.Unknown)
    val gps: StateFlow<GpsSignal> = _gps.asStateFlow()

    /** Loads the session once per process; anything RECORDING on disk was interrupted. */
    suspend fun ensureLoaded(): RecordingSnapshot = locked {
        current()
    }

    /**
     * [accountKey] is the signed-in account. An unfinished session of any other account (its
     * sign-in expired, then someone else signed in) is parked as RECOVERED with every point kept
     * ([RecordingStateMachine.park]); this account's own unfinished session, if any, becomes the
     * current one. The parked session is never shown to, uploaded for or resumed by this account,
     * and is offered again (继续 / 结束) when its own account signs in.
     */
    suspend fun bindAccount(accountKey: String): RecordingSnapshot = locked {
        bind(accountKey)
    }

    suspend fun start(accountKey: String, timezone: String): RecordingSnapshot = locked {
        val existing = bind(accountKey).session
        if (existing != null) return@locked _state.value
        val session = RecordingStateMachine.start(
            sessionId = newSessionId(),
            accountKey = accountKey,
            timezone = timezone,
            nowWallMs = clock.wallMs(),
            nowElapsedMs = clock.elapsedMs(),
        )
        persist(session, lastFinish = null)
    }

    suspend fun pause(): RecordingSnapshot = transition { RecordingStateMachine.pause(it, clock.wallMs(), clock.elapsedMs()) }

    /**
     * A parked session (set aside for another account's sign-in) resumes only once its own account
     * is bound: never from the notification of a process no one has signed in to.
     */
    suspend fun resume(): RecordingSnapshot = transition {
        if (it.isParked && it.accountKey != boundAccountKey) it else RecordingStateMachine.resume(it, clock.wallMs(), clock.elapsedMs())
    }

    /**
     * Called by the service on a sticky restart: a session it was recording continues on its own.
     * A session parked for another account's sign-in never does; it waits for its own account.
     */
    suspend fun resumeAfterRestart(): RecordingSnapshot = transition {
        if (it.phase == RecordingPhase.RECOVERED && !it.isParked) {
            RecordingStateMachine.resume(it, clock.wallMs(), clock.elapsedMs())
        } else {
            it
        }
    }

    /** The foreground service was refused: stop counting time and offer 继续 (see [RecordingStateMachine.interrupt]). */
    suspend fun interrupt(): RecordingSnapshot = transition { RecordingStateMachine.interrupt(it, clock.wallMs(), clock.elapsedMs()) }

    suspend fun heartbeat(): RecordingSnapshot = transition { RecordingStateMachine.heartbeat(it, clock.wallMs()) }

    suspend fun onFix(fix: LocationFix): RecordingSnapshot = locked {
        val session = current().session ?: return@locked _state.value
        val (next, point) = RecordingStateMachine.acceptFix(session, fix, clock.wallMs())
        if (point == null) {
            if (next != session) persist(next) else _state.value
        } else if (store.appendPoint(next, point)) {
            publish(next)
        } else {
            // Already stored (a replay after restart): keep the persisted view authoritative.
            publish(store.loadSession(session.sessionId) ?: session)
        }
    }

    suspend fun finish(): RecordingSnapshot = locked {
        val session = current().session ?: return@locked _state.value
        // A session already FINISHING is one whose save failed (e.g. storage full): try again.
        if (session.phase == RecordingPhase.FINISHING) return@locked complete(session)
        val finishing = RecordingStateMachine.beginFinish(session, clock.wallMs(), clock.elapsedMs())
        if (finishing.phase != RecordingPhase.FINISHING) return@locked _state.value
        store.saveSession(finishing)
        publish(finishing)
        complete(finishing)
    }

    suspend fun discard(): RecordingSnapshot = locked {
        val session = current().session ?: return@locked _state.value
        store.discard(session.sessionId)
        _state.update { it.copy(session = null, lastFinish = null, error = null) }
        _state.value
    }

    /** The finished summary has been seen; back to the pre-run screen. */
    fun acknowledgeFinish() {
        _state.update { it.copy(lastFinish = null) }
    }

    fun updateGps(signal: GpsSignal) {
        _gps.value = signal
    }

    private suspend fun complete(finishing: RecordingSession): RecordingSnapshot {
        val points = store.points(finishing.sessionId)
        if (points.size < 2) {
            store.discard(finishing.sessionId)
            _state.update { it.copy(session = null, lastFinish = FinishOutcome.NotEnoughPoints, error = null) }
            return _state.value
        }
        val gpx = GpxWriter.write(points, finishing.startedAtWallMs, creatorVersion)
        val withDistance = finishing.copy(distanceM = TrackMath.distanceMeters(points), lastPoint = points.last())
        val item = store.finalize(withDistance, gpx, clock.wallMs())
        _state.update { it.copy(session = null, lastFinish = FinishOutcome.Saved(item), error = null) }
        return _state.value
    }

    private suspend fun transition(change: (RecordingSession) -> RecordingSession): RecordingSnapshot = locked {
        val session = current().session ?: return@locked _state.value
        val next = change(session)
        if (next == session) _state.value else persist(next)
    }

    /** Must run under [mutex]. */
    private suspend fun bind(accountKey: String): RecordingSnapshot {
        val session = current().session
        boundAccountKey = accountKey
        if (session?.accountKey == accountKey) return _state.value
        if (session != null) {
            val parked = RecordingStateMachine.park(session, clock.wallMs(), clock.elapsedMs())
            if (parked != session) store.saveSession(parked)
        }
        // With no current session this account may still have one set aside while another was bound.
        val loaded = store.loadActiveSession(accountKey)
        val own = loaded?.let { RecordingStateMachine.recover(it, clock.wallMs()) }
        if (own != null && own != loaded) store.saveSession(own)
        val finish = _state.value.lastFinish?.takeUnless { it is FinishOutcome.Saved && it.item.accountKey != accountKey }
        _state.update { it.copy(session = own, lastFinish = finish) }
        if (own?.phase == RecordingPhase.FINISHING) complete(own)
        return _state.value
    }

    /** Must run under [mutex]. */
    private suspend fun current(): RecordingSnapshot {
        if (_state.value.loaded) return _state.value
        val loaded = store.loadActiveSession()
        val session = loaded?.let { RecordingStateMachine.recover(it, clock.wallMs()) }
        if (session != null && session != loaded) store.saveSession(session)
        store.resetInterruptedUploads()
        _state.value = RecordingSnapshot(loaded = true, session = session)
        if (session?.phase == RecordingPhase.FINISHING) complete(session)
        return _state.value
    }

    private fun persist(session: RecordingSession, lastFinish: FinishOutcome? = _state.value.lastFinish): RecordingSnapshot {
        store.saveSession(session)
        _state.update { it.copy(session = session, lastFinish = lastFinish, error = null) }
        return _state.value
    }

    private fun publish(session: RecordingSession): RecordingSnapshot {
        _state.update { it.copy(session = session, error = null) }
        return _state.value
    }

    private suspend fun locked(block: suspend () -> RecordingSnapshot): RecordingSnapshot = withContext(io) {
        mutex.withLock {
            try {
                block()
            } catch (_: android.database.SQLException) {
                // Disk full or unreadable: keep the last good state on screen and say why.
                _state.update { it.copy(error = STORAGE_ERROR) }
                _state.value
            }
        }
    }

    companion object {
        const val STORAGE_ERROR = "无法写入本机存储，请检查存储空间"
    }
}
