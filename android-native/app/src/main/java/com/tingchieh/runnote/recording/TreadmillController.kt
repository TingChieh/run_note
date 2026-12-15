package com.tingchieh.runnote.recording

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

data class TreadmillSnapshot(
    val loaded: Boolean = false,
    val accountKey: String? = null,
    val session: TreadmillSession? = null,
    val prefs: TreadmillPrefs = TreadmillPrefs(),
    val pendingReview: TreadmillReviewSeed? = null,
    val lastSaved: TreadmillUploadItem? = null,
    val error: String? = null,
)

/**
 * Single process-wide owner of indoor treadmill timer state and saved-draft submission.
 * Always writes to [store] before publishing so background kills never drop elapsed duration.
 */
class TreadmillController(
    private val store: TreadmillStore,
    private val clock: RecordingClock = RecordingClock.System,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(TreadmillSnapshot())
    val state: StateFlow<TreadmillSnapshot> = _state.asStateFlow()
    private var uploadsReset = false

    suspend fun bindAccount(accountKey: String): TreadmillSnapshot = locked {
        if (!uploadsReset) {
            store.resetInterruptedUploads()
            uploadsReset = true
        }
        val current = _state.value
        if (current.loaded && current.accountKey == accountKey) return@locked current
        val loaded = store.loadSession(accountKey)
        val recovered = loaded?.let { TreadmillStateMachine.recover(it, clock.wallMs(), clock.elapsedMs()) }
        if (recovered != null && recovered != loaded) store.saveSession(recovered)
        val prefs = store.loadPrefs(accountKey)
        val next = TreadmillSnapshot(
            loaded = true,
            accountKey = accountKey,
            session = recovered,
            prefs = prefs,
            pendingReview = null,
            lastSaved = null,
            error = null,
        )
        _state.value = next
        next
    }

    suspend fun start(
        accountKey: String,
        timezone: String,
        initialSpeedKmh: Double? = null,
        initialInclinePct: Double? = null,
    ): TreadmillSnapshot = locked {
        val current = bindUnlocked(accountKey)
        if (current.session != null) return@locked current
        val session = TreadmillStateMachine.start(
            sessionId = newId(),
            accountKey = accountKey,
            timezone = timezone,
            nowWallMs = clock.wallMs(),
            nowElapsedMs = clock.elapsedMs(),
            initialSpeedKmh = initialSpeedKmh,
            initialInclinePct = initialInclinePct ?: current.prefs.lastInclinePct,
        )
        store.saveSession(session)
        val next = current.copy(session = session, pendingReview = null, lastSaved = null, error = null)
        _state.value = next
        next
    }

    suspend fun pause(): TreadmillSnapshot = transitionSession {
        TreadmillStateMachine.pause(it, clock.wallMs(), clock.elapsedMs())
    }

    suspend fun resume(): TreadmillSnapshot = transitionSession {
        TreadmillStateMachine.resume(it, clock.wallMs(), clock.elapsedMs())
    }

    suspend fun setSpeed(speedKmh: Double?): TreadmillSnapshot = transitionSession {
        TreadmillStateMachine.updateSpeed(it, speedKmh, clock.wallMs(), clock.elapsedMs())
    }

    suspend fun setIncline(inclinePct: Double?): TreadmillSnapshot = transitionSession {
        TreadmillStateMachine.updateIncline(it, inclinePct)
    }

    suspend fun heartbeat(): TreadmillSnapshot = transitionSession {
        TreadmillStateMachine.heartbeat(it, clock.wallMs(), clock.elapsedMs())
    }

    /**
     * Pauses the live session and opens the calibration/review screen without discarding the
     * session yet, so navigating back returns cleanly to the paused timer.
     */
    suspend fun beginReviewFromSession(): TreadmillSnapshot = locked {
        val current = _state.value
        val session = current.session ?: return@locked current
        val nowWall = clock.wallMs()
        val nowElapsed = clock.elapsedMs()
        val paused = TreadmillStateMachine.pause(session, nowWall, nowElapsed)
        if (paused != session) store.saveSession(paused)
        val timerSec = (paused.accumulatedActiveMs / 1000.0).roundToInt().coerceAtLeast(1)
        val elapsedSec = ((nowWall - paused.startedAtWallMs) / 1000.0).roundToInt().coerceAtLeast(timerSec)
        val estM = paused.estimatedDistanceM(nowElapsed)
        val estKm = estM?.takeIf { it >= 10.0 }?.let { TreadmillMath.roundDistanceKm(it / 1000.0) }
        val seed = TreadmillReviewSeed(
            sessionId = paused.sessionId,
            recordingMethod = ManualActivityDraft.METHOD_TIMER,
            startedAtWallMs = paused.startedAtWallMs,
            endedAtWallMs = nowWall,
            timerSeconds = timerSec,
            elapsedSeconds = elapsedSec,
            initialDistanceKm = estKm,
            inclinePct = paused.currentInclinePct,
            shoeId = current.prefs.lastShoeId,
            speedKmhHint = paused.currentSpeedKmh,
            wasEstimated = estKm != null,
        )
        val next = current.copy(session = paused, pendingReview = seed, error = null)
        _state.value = next
        next
    }

    suspend fun beginQuickLog(accountKey: String): TreadmillSnapshot = locked {
        val current = bindUnlocked(accountKey)
        val seed = TreadmillReviewSeed(
            sessionId = null,
            recordingMethod = ManualActivityDraft.METHOD_QUICK_LOG,
            startedAtWallMs = null,
            endedAtWallMs = null,
            timerSeconds = 1800,
            elapsedSeconds = 1800,
            initialDistanceKm = 5.0,
            inclinePct = current.prefs.lastInclinePct ?: 1.0,
            shoeId = current.prefs.lastShoeId,
            speedKmhHint = null,
            wasEstimated = false,
        )
        val next = current.copy(pendingReview = seed, lastSaved = null, error = null)
        _state.value = next
        next
    }

    fun cancelReview() {
        _state.update { it.copy(pendingReview = null, error = null) }
    }

    suspend fun discardSession(): TreadmillSnapshot = locked {
        val current = _state.value
        val accountKey = current.session?.accountKey ?: current.accountKey ?: return@locked current
        store.deleteSession(accountKey)
        val next = current.copy(session = null, pendingReview = null, error = null)
        _state.value = next
        next
    }

    suspend fun submitReview(accountKey: String, draft: ManualActivityDraft): TreadmillUploadItem? = withContext(io) {
        mutex.withLock {
            try {
                val now = clock.wallMs()
                val item = TreadmillUploadItem(
                    idempotencyKey = draft.idempotencyKey,
                    accountKey = accountKey,
                    draft = draft,
                    status = UploadStatus.PENDING,
                    createdAtMs = now,
                    updatedAtMs = now,
                )
                store.upsertQueueItem(item)
                val current = _state.value
                val nextPrefs = TreadmillPrefs(
                    lastSpeedKmh = draft.avgSpeedKmhHint?.let { TreadmillMath.clampSpeedKmh(it) }
                        ?: current.prefs.lastSpeedKmh,
                    lastInclinePct = draft.inclinePct ?: current.prefs.lastInclinePct,
                    lastShoeId = draft.shoeId,
                )
                store.savePrefs(accountKey, nextPrefs)
                if (current.pendingReview?.sessionId != null) {
                    store.deleteSession(accountKey)
                }
                _state.value = current.copy(
                    session = if (current.pendingReview?.sessionId != null) null else current.session,
                    prefs = nextPrefs,
                    pendingReview = null,
                    lastSaved = item,
                    error = null,
                )
                item
            } catch (_: IOException) {
                _state.update { it.copy(error = STORAGE_ERROR) }
                null
            }
        }
    }

    fun acknowledgeSaved() {
        _state.update { it.copy(lastSaved = null) }
    }

    fun newDraftId(): String = newId()

    private fun bindUnlocked(accountKey: String): TreadmillSnapshot {
        val current = _state.value
        if (current.loaded && current.accountKey == accountKey) return current
        val loaded = store.loadSession(accountKey)
        val recovered = loaded?.let { TreadmillStateMachine.recover(it, clock.wallMs(), clock.elapsedMs()) }
        if (recovered != null && recovered != loaded) store.saveSession(recovered)
        val next = TreadmillSnapshot(
            loaded = true,
            accountKey = accountKey,
            session = recovered,
            prefs = store.loadPrefs(accountKey),
        )
        _state.value = next
        return next
    }

    private suspend fun transitionSession(change: (TreadmillSession) -> TreadmillSession): TreadmillSnapshot = locked {
        val current = _state.value
        val session = current.session ?: return@locked current
        val nextSession = change(session)
        if (nextSession == session) return@locked current
        store.saveSession(nextSession)
        val next = current.copy(session = nextSession, error = null)
        _state.value = next
        next
    }

    private suspend fun locked(block: () -> TreadmillSnapshot): TreadmillSnapshot = withContext(io) {
        mutex.withLock {
            try {
                block()
            } catch (_: IOException) {
                val updated = _state.value.copy(error = STORAGE_ERROR)
                _state.value = updated
                updated
            }
        }
    }

    companion object {
        const val STORAGE_ERROR = "无法写入本机存储，请检查存储空间"
    }
}
