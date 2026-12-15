package com.tingchieh.runnote.recording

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
import java.io.IOException

data class TreadmillQueueState(
    val accountKey: String? = null,
    val items: List<TreadmillUploadItem> = emptyList(),
    val flushing: Boolean = false,
    val storageError: String? = null,
) {
    val waitingCount: Int get() = items.count { it.status != UploadStatus.UPLOADED }

    val nextRetryAtMs: Long?
        get() = items.filter { it.status == UploadStatus.FAILED && !it.permanentError }
            .mapNotNull { it.nextRetryAtMs }
            .minOrNull()
}

/**
 * Foreground-only idempotent upload queue for saved manual/treadmill activities.
 * Mirrors [RecordingUploader] backoff and account-isolation guarantees.
 */
class TreadmillUploader(
    private val store: TreadmillStore,
    private val source: TreadmillUploadSource,
    private val isOnline: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Mutex()
    private val _state = MutableStateFlow(TreadmillQueueState())
    val state: StateFlow<TreadmillQueueState> = _state.asStateFlow()

    suspend fun refresh(accountKey: String): TreadmillQueueState = withContext(io) {
        storageGuarded(accountKey) {
            publish(accountKey, flushing = _state.value.flushing && _state.value.accountKey == accountKey)
        } ?: _state.value
    }

    suspend fun flush(accountKey: String, force: Boolean = false, onlyKey: String? = null): FlushResult = withContext(io) {
        if (!lock.tryLock()) return@withContext FlushResult.BUSY
        var result: FlushResult? = null
        try {
            result = storageGuarded(accountKey) {
                publish(accountKey, flushing = true)
                runFlush(accountKey, force, onlyKey)
            } ?: FlushResult.STORAGE_ERROR
            result
        } finally {
            lock.unlock()
            if (result == FlushResult.STORAGE_ERROR || storageGuarded(accountKey) { publish(accountKey, flushing = false) } == null) {
                _state.update { it.copy(flushing = false) }
            }
        }
    }

    suspend fun discard(accountKey: String, key: String) = withContext(io) {
        storageGuarded(accountKey) {
            store.deleteQueueItem(accountKey, key)
            publish(accountKey, flushing = _state.value.flushing)
        }
        Unit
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
            store.upsertQueueItem(item.copy(status = UploadStatus.UPLOADING, updatedAtMs = clock()))
            publish(accountKey, flushing = true)
            try {
                val res = source.createManualActivity(accountKey, item.draft)
                store.upsertQueueItem(
                    item.copy(
                        status = UploadStatus.UPLOADED,
                        attemptCount = item.attemptCount + 1,
                        nextRetryAtMs = null,
                        lastError = null,
                        permanentError = false,
                        uploadedActivityId = res.activityId,
                        serverDistanceM = res.distanceM,
                        serverElapsedS = res.elapsedSeconds,
                        updatedAtMs = clock(),
                    ),
                )
                uploaded++
            } catch (ex: CancellationException) {
                withContext(NonCancellable) { runCatching { store.upsertQueueItem(item.copy(updatedAtMs = clock())) } }
                throw ex
            } catch (_: CompanionApiException.Unauthorized) {
                store.upsertQueueItem(item.failed(clock(), "登录已过期，重新登录后继续上传", permanent = false, retryAt = null))
                return FlushResult.AUTH_REQUIRED
            } catch (ex: RecordingUploadException.AccountMismatch) {
                store.upsertQueueItem(item.failed(clock(), ex.message ?: "账号不一致，未上传", permanent = false, retryAt = null))
                return FlushResult.ACCOUNT_MISMATCH
            } catch (ex: RecordingUploadException.Rejected) {
                store.upsertQueueItem(item.failed(clock(), ex.message ?: "服务器拒绝了这条记录", permanent = true))
                failed++
            } catch (ex: Exception) {
                val attempt = item.attemptCount + 1
                val retryAfter = (ex as? RecordingUploadException.RateLimited)?.retryAfterSeconds
                store.upsertQueueItem(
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

    private fun TreadmillUploadItem.failed(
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

    private inline fun <T> storageGuarded(accountKey: String, block: () -> T): T? = try {
        block()
    } catch (_: IOException) {
        _state.update { it.copy(accountKey = accountKey, storageError = TreadmillController.STORAGE_ERROR) }
        null
    }

    private fun publish(accountKey: String, flushing: Boolean): TreadmillQueueState {
        val next = TreadmillQueueState(accountKey, store.queue(accountKey), flushing, storageError = null)
        _state.update { next }
        return next
    }
}
