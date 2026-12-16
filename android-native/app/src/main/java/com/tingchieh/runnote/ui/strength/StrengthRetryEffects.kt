package com.tingchieh.runnote.ui.strength

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sends strength workouts saved offline when the app comes to the front, when a network appears,
 * and when a backoff deadline elapses — only while signed in (the shell hosting this exists only
 * then). Nothing runs in the background: a round cut off when the app leaves the front is resent
 * later with the same idempotency key.
 */
@Composable
internal fun StrengthRetryEffects(support: StrengthSupport, accountKey: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val queue by support.uploader.state.collectAsStateWithLifecycle()
    LaunchedEffect(support, accountKey, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val requestFlush = {
                if (support.isOnline()) launch { support.uploader.flush(accountKey) }
            }
            support.uploader.refresh(accountKey)
            requestFlush()
            support.networkAvailable.collect { requestFlush() }
        }
    }
    val nextRetry = queue.takeIf { it.accountKey == accountKey && !it.flushing }?.nextRetryAtMs
    LaunchedEffect(nextRetry, accountKey, lifecycle) {
        if (nextRetry == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay((nextRetry - support.wallClock()).coerceAtLeast(0))
            if (support.isOnline()) support.uploader.flush(accountKey)
        }
    }
}
