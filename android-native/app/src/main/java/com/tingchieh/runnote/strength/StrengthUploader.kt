package com.tingchieh.runnote.strength

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.FlushResult
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.UploadBackoff
import com.tingchieh.runnote.recording.UploadStatus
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
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class StrengthQueueState(
    val accountKey: String? = null,
    val items: List<StrengthUploadItem> = emptyList(),
    val flushing: Boolean = false,
    val storageError: Boolean = false,
) {
    val waiting: List<StrengthUploadItem> get() = items.filter { it.status != UploadStatus.UPLOADED }

    /** Earliest automatic retry deadline, or null when nothing is waiting on a backoff timer. */
    val nextRetryAtMs: Long?
        get() = items.filter { it.status == UploadStatus.FAILED && !it.permanentError }
            .mapNotNull { it.nextRetryAtMs }
            .minOrNull()
}

/**
 * Process-wide coordination gate shared across Activity recreations so a recreated [StrengthUploader]
 * never resets a live upload, drops a queued flush, resurrects a discarded item, or decouples UI state.
 */
class StrengthFlushGate {
    val lock = Mutex()
    val recovered = AtomicBoolean(false)
    val rerunRequested = AtomicBoolean(false)
    val forcedRetries: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()
    val discardedKeys: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()
    val state = MutableStateFlow(StrengthQueueState())
    val uploadedEvents = MutableStateFlow(0L)

    companion object {
        val process = StrengthFlushGate()
    }
}

/**
 * Foreground upload queue for strength workouts saved on the phone. A workout is written to disk
 * before any network call, so a crash, sign-out or lost connection never drops it; the same
 * idempotency key is reused on every retry.
 */
class StrengthUploader(
    private val store: StrengthStore,
    private val remote: StrengthRemote,
    private val isOnline: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val gate: StrengthFlushGate = StrengthFlushGate.process,
) {
    val state: StateFlow<StrengthQueueState> = gate.state.asStateFlow()
    val uploadedEvents: StateFlow<Long> = gate.uploadedEvents.asStateFlow()

    suspend fun enqueue(accountKey: String, draft: StrengthWorkoutDraft): Boolean = withContext(io) {
        val now = clock()
        gate.discardedKeys.remove(accountKey to draft.idempotencyKey)
        guarded(accountKey) {
            store.upsertQueueItem(
                StrengthUploadItem(
                    accountKey = accountKey,
                    idempotencyKey = draft.idempotencyKey,
                    draft = draft,
                    createdAtMs = now,
                    updatedAtMs = now,
                ),
            )
            publish(accountKey, flushing = gate.state.value.flushing && gate.state.value.accountKey == accountKey)
        } != null
    }

    suspend fun refresh(accountKey: String) = withContext(io) {
        guarded(accountKey) {
            publish(accountKey, flushing = gate.state.value.flushing && gate.state.value.accountKey == accountKey)
        }
        Unit
    }

    suspend fun discard(accountKey: String, key: String) = withContext(io) {
        gate.discardedKeys.add(accountKey to key)
        guarded(accountKey) {
            store.deleteQueueItem(accountKey, key)
            publish(accountKey, flushing = gate.state.value.flushing && gate.state.value.accountKey == accountKey)
        }
        Unit
    }

    /** Sends due items oldest first. [force] retries now, ignoring backoff; [onlyKey] limits to one item. */
    suspend fun flush(accountKey: String, force: Boolean = false, onlyKey: String? = null): FlushResult = withContext(io) {
        if (!gate.lock.tryLock()) {
            if (force && onlyKey != null) gate.forcedRetries.add(accountKey to onlyKey)
            gate.rerunRequested.set(true)
            return@withContext FlushResult.BUSY
        }
        var result: FlushResult? = null
        try {
            result = guarded(accountKey) {
                if (gate.recovered.compareAndSet(false, true)) {
                    store.resetInterruptedUploads()
                }
                flushLocked(accountKey, force, onlyKey)
            } ?: FlushResult.STORAGE_ERROR
            result
        } finally {
            // Publish final non-flushing state while still holding gate.lock so no concurrent flush
            // can race between unlock() and state publication, and keep storageError visible.
            if (result == FlushResult.STORAGE_ERROR || guarded(accountKey) { publish(accountKey, flushing = false) } == null) {
                gate.state.update { it.copy(flushing = false) }
            }
            gate.lock.unlock()
        }
    }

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

    private suspend fun runFlush(accountKey: String, force: Boolean, onlyKey: String?): FlushResult {
        val now = clock()
        val due = store.queue(accountKey).asReversed().filter { item ->
            (onlyKey == null || item.idempotencyKey == onlyKey) &&
                item.status != UploadStatus.UPLOADED &&
                (!item.permanentError || (force && onlyKey != null)) &&
                (force || item.nextRetryAtMs == null || item.nextRetryAtMs <= now)
        }
        if (due.isEmpty()) return FlushResult.IDLE
        if (!isOnline()) return FlushResult.OFFLINE
        var uploaded = 0
        var failed = 0
        for (item in due) {
            val pair = accountKey to item.idempotencyKey
            if (pair in gate.discardedKeys) continue
            store.upsertQueueItem(item.copy(status = UploadStatus.UPLOADING, updatedAtMs = clock()))
            publish(accountKey, flushing = true)
            try {
                val result = remote.createStrengthWorkout(accountKey, item.draft)
                if (gate.discardedKeys.remove(pair)) {
                    store.deleteQueueItem(accountKey, item.idempotencyKey)
                } else {
                    store.upsertQueueItem(
                        item.copy(
                            status = UploadStatus.UPLOADED,
                            attemptCount = item.attemptCount + 1,
                            nextRetryAtMs = null,
                            lastError = null,
                            permanentError = false,
                            uploadedWorkoutId = result.workoutId,
                            updatedAtMs = clock(),
                        ),
                    )
                }
                uploaded++
                gate.uploadedEvents.update { it + 1 }
            } catch (ex: CancellationException) {
                withContext(NonCancellable) {
                    runCatching {
                        if (pair in gate.discardedKeys) {
                            store.deleteQueueItem(accountKey, item.idempotencyKey)
                        } else {
                            store.upsertQueueItem(item.copy(updatedAtMs = clock()))
                        }
                    }
                }
                throw ex
            } catch (_: CompanionApiException.Unauthorized) {
                if (!gate.discardedKeys.remove(pair)) {
                    store.upsertQueueItem(item.failed("登录已过期，重新登录后继续上传", permanent = false, retryAt = null))
                }
                return FlushResult.AUTH_REQUIRED
            } catch (ex: RecordingUploadException.AccountMismatch) {
                if (!gate.discardedKeys.remove(pair)) {
                    store.upsertQueueItem(item.failed(ex.message ?: "账号不一致，未上传", permanent = false, retryAt = null))
                }
                return FlushResult.ACCOUNT_MISMATCH
            } catch (ex: RecordingUploadException.Rejected) {
                if (!gate.discardedKeys.remove(pair)) {
                    store.upsertQueueItem(item.failed(ex.message ?: "服务器拒绝了这次训练", permanent = true))
                }
                failed++
            } catch (ex: Exception) {
                if (!gate.discardedKeys.remove(pair)) {
                    val attempt = item.attemptCount + 1
                    val retryAfter = (ex as? RecordingUploadException.RateLimited)?.retryAfterSeconds
                    store.upsertQueueItem(
                        item.failed(
                            message = ex.message ?: "上传失败，稍后自动重试",
                            permanent = false,
                            retryAt = clock() + UploadBackoff.delayMs(attempt, retryAfter),
                            attempt = attempt,
                        ),
                    )
                }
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

    private fun StrengthUploadItem.failed(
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
        updatedAtMs = clock(),
    )

    private inline fun <T> guarded(accountKey: String, block: () -> T): T? = try {
        block()
    } catch (_: IOException) {
        gate.state.update { it.copy(accountKey = accountKey, storageError = true) }
        null
    }

    private fun publish(accountKey: String, flushing: Boolean) {
        val next = StrengthQueueState(accountKey, store.queue(accountKey), flushing, storageError = false)
        gate.state.update { next }
    }
}
