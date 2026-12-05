package com.tingchieh.runnote.ui.daily

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/**
 * Sends wellbeing entries the owner saved while offline: when the app comes to the front and when a
 * network appears, only while signed in (the shell hosting this exists only then) and online. A
 * round still running when the app leaves the front is cancelled with it; the draft stays queued
 * and the next round resends it (saves are idempotent). Health Connect data is never queued.
 */
@Composable
internal fun WellbeingRetryEffects(support: DailyHealthSupport, accountKey: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(support, accountKey, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val requestFlush = {
                if (support.isOnline()) launch { support.saver.flushPending(accountKey) }
            }
            requestFlush()
            support.networkAvailable.collect { requestFlush() }
        }
    }
}
