package com.tingchieh.runnote.sync

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.isTransient
import kotlinx.coroutines.delay

/** Bounded exponential backoff for safe (read-only) requests. */
class RetryPolicy(
    private val maxAttempts: Int = 4,
    private val initialDelayMs: Long = 500L,
    private val maxDelayMs: Long = 8_000L,
    private val maxRetryAfterSeconds: Int = 30,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun <T> run(block: suspend () -> T): T {
        var backoffMs = initialDelayMs
        var attempt = 1
        while (true) {
            try {
                return block()
            } catch (ex: CompanionApiException) {
                if (!ex.isTransient || attempt >= maxAttempts) throw ex
                val retryAfter = (ex as? CompanionApiException.RateLimited)?.retryAfterSeconds
                // A long server cool-down is not worth waiting for in the foreground.
                if (retryAfter != null && retryAfter > maxRetryAfterSeconds) throw ex
                sleep(maxOf(backoffMs, (retryAfter ?: 0) * 1_000L))
                backoffMs = (backoffMs * 2).coerceAtMost(maxDelayMs)
                attempt++
            }
        }
    }
}
