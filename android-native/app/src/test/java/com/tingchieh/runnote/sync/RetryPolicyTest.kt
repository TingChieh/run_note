package com.tingchieh.runnote.sync

import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {

    @Test
    fun backsOffExponentiallyUpToTheCapAndGivesUp() = runTest {
        val sleeps = mutableListOf<Long>()
        val policy = RetryPolicy(maxAttempts = 5, initialDelayMs = 500, maxDelayMs = 2_000, sleep = { sleeps += it })
        var attempts = 0
        val result = runCatching {
            policy.run {
                attempts++
                throw CompanionApiException.NetworkError("断网")
            }
        }
        assertTrue(result.exceptionOrNull() is CompanionApiException.NetworkError)
        assertEquals(5, attempts)
        assertEquals(listOf(500L, 1_000L, 2_000L, 2_000L), sleeps)
    }

    @Test
    fun honoursShortRetryAfterAndFailsFastOnLongOnes() = runTest {
        val sleeps = mutableListOf<Long>()
        val policy = RetryPolicy(sleep = { sleeps += it })
        var calls = 0
        assertEquals("ok", policy.run {
            if (calls++ == 0) throw CompanionApiException.RateLimited("限流", retryAfterSeconds = 3)
            "ok"
        })
        assertEquals(listOf(3_000L), sleeps)

        val long = runCatching {
            policy.run<Unit> { throw CompanionApiException.RateLimited("限流", retryAfterSeconds = 600) }
        }
        assertTrue(long.exceptionOrNull() is CompanionApiException.RateLimited)
        assertEquals(1, sleeps.size)
    }

    @Test
    fun neverRetriesAuthOrValidationErrors() = runTest {
        var calls = 0
        val policy = RetryPolicy(sleep = { error("must not sleep") })
        listOf(
            CompanionApiException.Unauthorized(),
            CompanionApiException.Validation(message = "bad"),
            CompanionApiException.NotFound(),
            CompanionApiException.ServerError(409, null, "conflict"),
        ).forEach { failure ->
            runCatching { policy.run<Unit> { calls++; throw failure } }
        }
        assertEquals(4, calls)
    }
}
