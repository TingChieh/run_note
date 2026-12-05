package com.tingchieh.runnote.ui.daily

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tingchieh.runnote.cache.WellbeingDraft
import com.tingchieh.runnote.cache.WellbeingDraftStore
import com.tingchieh.runnote.testing.ACCOUNT_A
import com.tingchieh.runnote.testing.FakeHealthSyncRemote
import com.tingchieh.runnote.testing.FakeWellbeingRemote
import com.tingchieh.runnote.testing.MemoryPrivateHealthStore
import com.tingchieh.runnote.wellbeing.WellbeingSaver
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Queued wellbeing saves are retried only in the foreground, when online, on start and on network back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WellbeingRetryEffectsTest {

    @get:Rule
    val compose = createComposeRule()

    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    /** Counts retry rounds: every flush starts by listing the retryable drafts. */
    private class CountingDrafts(private val inner: MemoryPrivateHealthStore) : WellbeingDraftStore by inner {
        var rounds = 0
        override suspend fun retryable(accountKey: String): Map<LocalDate, WellbeingDraft> {
            rounds++
            return inner.retryable(accountKey)
        }
    }

    private val owner = TestOwner()
    private val drafts = CountingDrafts(MemoryPrivateHealthStore())
    private val network = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private var online = true

    private fun mount() {
        val remote = FakeWellbeingRemote()
        val store = MemoryPrivateHealthStore()
        val support = DailyHealthSupport(
            wellbeing = remote,
            healthSync = FakeHealthSyncRemote(),
            saver = WellbeingSaver(remote, drafts),
            drafts = drafts,
            settingsCache = store,
            isOnline = { online },
            networkAvailable = network,
        )
        owner.registry.currentState = Lifecycle.State.CREATED
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                WellbeingRetryEffects(support, ACCOUNT_A)
            }
        }
        compose.waitForIdle()
    }

    private fun moveTo(state: Lifecycle.State) {
        compose.runOnIdle { owner.registry.currentState = state }
        compose.waitForIdle()
    }

    private fun networkBack() {
        compose.runOnIdle { network.tryEmit(Unit) }
        compose.waitForIdle()
    }

    @Test
    fun retriesOnStartAndWhenTheNetworkReturnsWhileInFront() {
        mount()
        assertEquals("nothing runs before the app is in front", 0, drafts.rounds)

        moveTo(Lifecycle.State.STARTED)
        assertEquals(1, drafts.rounds)

        networkBack()
        assertEquals(2, drafts.rounds)
    }

    @Test
    fun neverRetriesInTheBackgroundOrOffline() {
        mount()
        moveTo(Lifecycle.State.STARTED)
        moveTo(Lifecycle.State.CREATED)
        networkBack()
        assertEquals("a network event in the background does nothing", 1, drafts.rounds)

        online = false
        moveTo(Lifecycle.State.STARTED)
        networkBack()
        assertEquals("offline: no attempt", 1, drafts.rounds)

        online = true
        moveTo(Lifecycle.State.CREATED)
        moveTo(Lifecycle.State.STARTED)
        assertEquals(2, drafts.rounds)
    }
}
