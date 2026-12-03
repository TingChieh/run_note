package com.tingchieh.runnote.recording

import android.database.SQLException
import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Sends a finished recording with the current session, provided it belongs to [accountKey]. */
interface RecordingUploadSource {
    suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult
}

/** Same steps as the Web recorder: 5 s, 15 s, 45 s, 2 min, then every 5 min. */
object UploadBackoff {
    val STEPS_MS = longArrayOf(5_000, 15_000, 45_000, 120_000, 300_000)
    private const val MAX_RETRY_AFTER_MS = 3_600_000L

    fun delayMs(attempt: Int, retryAfterSeconds: Int? = null): Long {
        val step = STEPS_MS[(attempt - 1).coerceIn(0, STEPS_MS.size - 1)]
        val hinted = retryAfterSeconds?.takeIf { it > 0 }?.let { it * 1_000L }?.coerceAtMost(MAX_RETRY_AFTER_MS) ?: 0L
        return maxOf(step, hinted)
    }
}

enum class FlushResult { IDLE, OFFLINE, UPLOADED, PARTIAL, FAILED, AUTH_REQUIRED, ACCOUNT_MISMATCH, BUSY, STORAGE_ERROR }

data class UploadQueueState(
    val accountKey: String? = null,
    val items: List<UploadItem> = emptyList(),
    val flushing: Boolean = false,
    /** Set when the local database could not be read or written (e.g. storage full). */
    val storageError: String? = null,
) {
    val waitingCount: Int get() = items.count { it.status != UploadStatus.UPLOADED }

    /** Earliest automatic retry, or null when nothing is waiting on a timer. */
    val nextRetryAtMs: Long?
        get() = items.filter { it.status == UploadStatus.FAILED && !it.permanentError }
            .mapNotNull { it.nextRetryAtMs }
            .minOrNull()
}

/**
 * Uploads the account's finished recordings, oldest first, one at a time and only one flush per
 * process. Each request carries the session id as Idempotency-Key and the stored GPX bytes, so
 * any resend (retry, crash mid-request, duplicate trigger) resolves to the same server activity.
 *
 * Runs in the foreground only (start, network back, finished run, retry timer); there is no
 * background job and therefore no extra permission.
 */
class RecordingUploader(
    private val store: RecordingStore,
    private val source: RecordingUploadSource,
    private val isOnline: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val gate: FlushGate = FlushGate.process,
) {
    private val _state = MutableStateFlow(UploadQueueState())
    val state: StateFlow<UploadQueueState> = _state.asStateFlow()

    suspend fun refresh(accountKey: String): UploadQueueState = withContext(io) {
        storageGuarded(accountKey) {
            publish(accountKey, flushing = _state.value.flushing && _state.value.accountKey == accountKey)
        } ?: _state.value
    }

    /**
     * Uploads every due item for [accountKey]. [force] ignores backoff (and, with [onlyKey], a
     * permanent error) for a manual retry.
     */
    suspend fun flush(accountKey: String, force: Boolean = false, onlyKey: String? = null): FlushResult = withContext(io) {
        if (!gate.lock.tryLock()) {
            // The running flush picks this up when it finishes (e.g. a run saved mid-flush, or a
            // manual retry of a rejected run, which must keep its force flag and key).
            if (force && onlyKey != null) gate.forcedRetries.add(accountKey to onlyKey)
            gate.rerunRequested.set(true)
            return@withContext FlushResult.BUSY
        }
        var result: FlushResult? = null
        try {
            result = storageGuarded(accountKey) { flushLocked(accountKey, force, onlyKey) } ?: FlushResult.STORAGE_ERROR
            result
        } finally {
            gate.lock.unlock()
            // After a storage failure keep its error visible: only the flushing flag changes.
            if (result == FlushResult.STORAGE_ERROR || storageGuarded(accountKey) { publish(accountKey, flushing = false) } == null) {
                _state.update { it.copy(flushing = false) }
            }
        }
    }

    /** The flush body; must run holding [FlushGate.lock]. */
    private suspend fun flushLocked(accountKey: String, force: Boolean, onlyKey: String?): FlushResult {
        publish(accountKey, flushing = true)
        var result = runFlush(accountKey, force, onlyKey)
        while (gate.rerunRequested.getAndSet(false) && result != FlushResult.OFFLINE &&
            result != FlushResult.AUTH_REQUIRED && result != FlushResult.ACCOUNT_MISMATCH
        ) {
            val forced = gate.forcedRetries.toList().also { gate.forcedRetries.removeAll(it.toSet()) }
            for ((account, key) in forced) {
                val retried = runFlush(account, force = true, onlyKey = key)
                if (account == accountKey && retried != FlushResult.IDLE) result = retried
            }
            val again = runFlush(accountKey, force = false, onlyKey = null)
            if (again != FlushResult.IDLE) result = again
        }
        return result
    }

    suspend fun discard(accountKey: String, key: String) = withContext(io) {
        storageGuarded(accountKey) {
            store.deleteQueueItem(accountKey, key)
            publish(accountKey, flushing = _state.value.flushing)
        }
        Unit
    }

    /**
     * Local database failures (storage full, I/O error) stop here instead of escaping into the UI
     * scope and crashing the app mid-run. Nothing is written on this path; the rows keep their
     * last state (an interrupted UPLOADING row is due again on next launch and the server dedups
     * it by key).
     */
    private inline fun <T> storageGuarded(accountKey: String, block: () -> T): T? = try {
        block()
    } catch (_: SQLException) {
        _state.update { it.copy(accountKey = accountKey, storageError = STORAGE_ERROR) }
        null
    }

    private suspend fun runFlush(accountKey: String, force: Boolean, onlyKey: String?): FlushResult {
        val now = clock()
        val candidates = store.queue(accountKey).asReversed().filter { item ->
            if (onlyKey != null && item.idempotencyKey != onlyKey) return@filter false
            item.status != UploadStatus.UPLOADED &&
                (!item.permanentError || (force && onlyKey != null)) &&
                (force || item.nextRetryAtMs == null || item.nextRetryAtMs <= now)
        }
        if (candidates.isEmpty()) return FlushResult.IDLE
        if (!isOnline()) return FlushResult.OFFLINE

        var uploaded = 0
        var failed = 0
        for (item in candidates) {
            val gpx = store.gpx(accountKey, item.idempotencyKey)
            if (gpx == null) {
                store.updateQueueItem(item.failed(clock(), "本机轨迹数据缺失，无法上传", permanent = true))
                failed++
                continue
            }
            store.updateQueueItem(item.copy(status = UploadStatus.UPLOADING, updatedAtMs = clock()))
            publish(accountKey, flushing = true)
            try {
                val result = source.uploadRecording(accountKey, RecordingUploadRequest(item.idempotencyKey, item.timezone, gpx))
                store.updateQueueItem(
                    item.copy(
                        status = UploadStatus.UPLOADED,
                        attemptCount = item.attemptCount + 1,
                        nextRetryAtMs = null,
                        lastError = null,
                        permanentError = false,
                        uploadedActivityId = result.activityId,
                        serverDistanceM = result.distanceM,
                        serverElapsedS = result.elapsedSeconds,
                        updatedAtMs = clock(),
                    ),
                )
                uploaded++
            } catch (ex: CancellationException) {
                // Interrupted mid-request (screen closed, app stopping): put the row back exactly as
                // it was, so its retry schedule and last error survive. The server dedups a request
                // that did land via the same Idempotency-Key.
                withContext(NonCancellable) { runCatching { store.updateQueueItem(item.copy(updatedAtMs = clock())) } }
                throw ex
            } catch (ex: RecordingUploadException.Duplicate) {
                store.updateQueueItem(
                    item.copy(
                        status = UploadStatus.UPLOADED,
                        attemptCount = item.attemptCount + 1,
                        nextRetryAtMs = null,
                        lastError = null,
                        permanentError = false,
                        uploadedActivityId = ex.existingActivityId,
                        updatedAtMs = clock(),
                    ),
                )
                uploaded++
            } catch (ex: CompanionApiException.Unauthorized) {
                store.updateQueueItem(item.failed(clock(), "登录已过期，重新登录后继续上传", permanent = false, retryAt = null))
                return FlushResult.AUTH_REQUIRED
            } catch (ex: RecordingUploadException.AccountMismatch) {
                store.updateQueueItem(item.failed(clock(), ex.message ?: "账号不一致，未上传", permanent = false, retryAt = null))
                return FlushResult.ACCOUNT_MISMATCH
            } catch (ex: RecordingUploadException.Rejected) {
                store.updateQueueItem(item.failed(clock(), ex.message ?: "服务器拒绝了这条记录", permanent = true))
                failed++
            } catch (ex: Exception) {
                val attempt = item.attemptCount + 1
                val retryAfter = (ex as? RecordingUploadException.RateLimited)?.retryAfterSeconds
                store.updateQueueItem(
                    item.failed(
                        now = clock(),
                        message = ex.message ?: "上传失败，稍后自动重试",
                        permanent = false,
                        retryAt = clock() + UploadBackoff.delayMs(attempt, retryAfter),
                        attempt = attempt,
                    ),
                )
                failed++
            }
        }
        store.pruneUploaded(accountKey)
        return when {
            failed == 0 -> FlushResult.UPLOADED
            uploaded > 0 -> FlushResult.PARTIAL
            else -> FlushResult.FAILED
        }
    }

    private fun UploadItem.failed(
        now: Long,
        message: String,
        permanent: Boolean,
        retryAt: Long? = null,
        attempt: Int = attemptCount + 1,
    ) = copy(
        status = UploadStatus.FAILED,
        attemptCount = attempt,
        nextRetryAtMs = if (permanent) null else retryAt,
        lastError = message,
        permanentError = permanent,
        updatedAtMs = now,
    )

    private fun publish(accountKey: String, flushing: Boolean): UploadQueueState {
        val next = UploadQueueState(accountKey, store.queue(accountKey), flushing, storageError = null)
        _state.update { next }
        return next
    }
}

/** One flush at a time per process, plus a note that another was asked for meanwhile. */
private const val STORAGE_ERROR = "无法读写本机存储，上传已暂停；请检查存储空间"

class FlushGate {
    val lock = Mutex()
    val rerunRequested = AtomicBoolean(false)

    /** Manual (forced) single-run retries asked for while a flush was running: (account, key). */
    val forcedRetries: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()

    companion object {
        val process = FlushGate()
    }
}
