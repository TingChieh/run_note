package com.tingchieh.runnote.strength

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.FlushResult
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.UploadStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StrengthUploaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val account = "https://run.example|user-1"
    private val other = "https://run.example|user-2"
    private var now = 1_000_000L
    private var online = true

    private class FakeRemote : StrengthRemote {
        val sent = mutableListOf<Pair<String, StrengthWorkoutDraft>>()
        val failures = ArrayDeque<Exception>()

        override suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult {
            sent += accountKey to draft
            failures.removeFirstOrNull()?.let { throw it }
            return StrengthUploadResult("w-${sent.size}", replayed = false)
        }

        override suspend fun listStrengthWorkouts(accountKey: String, limit: Int) = emptyList<StrengthWorkoutSummary>()
        override suspend fun strengthExerciseLibrary(accountKey: String) = emptyList<StrengthExerciseOption>()
    }

    private fun draft(key: String) = StrengthWorkoutDraft(
        idempotencyKey = key,
        workoutDate = "2026-12-16",
        timezone = "Asia/Shanghai",
        exercises = listOf(StrengthExerciseDraft("坐姿划船", StrengthMeasure.WEIGHT_REPS, listOf(StrengthSetDraft(50.0, 10)))),
    )

    private fun TestScope.uploader(
        store: StrengthStore,
        remote: StrengthRemote,
        gate: StrengthFlushGate = StrengthFlushGate(),
    ) = StrengthUploader(
        store = store,
        remote = remote,
        isOnline = { online },
        clock = { now },
        io = StandardTestDispatcher(testScheduler),
        gate = gate,
    )

    @Test
    fun offlineKeepsTheWorkoutQueuedAndOnlineSendsItOnce() = runTest {
        val store = InMemoryStrengthStore()
        val remote = FakeRemote()
        val uploader = uploader(store, remote)
        online = false
        assertTrue(uploader.enqueue(account, draft("k1")))
        assertEquals(FlushResult.OFFLINE, uploader.flush(account))
        assertEquals(UploadStatus.PENDING, store.queue(account).single().status)

        online = true
        assertEquals(FlushResult.UPLOADED, uploader.flush(account))
        val item = store.queue(account).single()
        assertEquals(UploadStatus.UPLOADED, item.status)
        assertEquals("w-1", item.uploadedWorkoutId)
        assertEquals(FlushResult.IDLE, uploader.flush(account))
        assertEquals(1, remote.sent.size)
        assertTrue(uploader.state.value.waiting.isEmpty())
    }

    @Test
    fun aTransientFailureRetriesWithTheSameKeyAfterBackoff() = runTest {
        val store = InMemoryStrengthStore()
        val remote = FakeRemote().apply { failures += RecordingUploadException.Server(503, "暂时不可用") }
        val uploader = uploader(store, remote)
        uploader.enqueue(account, draft("k1"))
        assertEquals(FlushResult.FAILED, uploader.flush(account))
        val failed = store.queue(account).single()
        assertEquals(UploadStatus.FAILED, failed.status)
        assertTrue(failed.nextRetryAtMs!! > now)
        assertEquals(FlushResult.IDLE, uploader.flush(account))

        now = failed.nextRetryAtMs!!
        assertEquals(FlushResult.UPLOADED, uploader.flush(account))
        assertEquals(listOf("k1", "k1"), remote.sent.map { it.second.idempotencyKey })
    }

    @Test
    fun aRejectedWorkoutWaitsForTheUserAndCanBeDiscarded() = runTest {
        val store = InMemoryStrengthStore()
        val remote = FakeRemote().apply { failures += RecordingUploadException.Rejected("STRENGTH_SET_INVALID", "第 1 组需要填写次数") }
        val uploader = uploader(store, remote)
        uploader.enqueue(account, draft("k1"))
        uploader.flush(account)
        val item = store.queue(account).single()
        assertTrue(item.permanentError)
        assertNull(item.nextRetryAtMs)
        assertEquals("第 1 组需要填写次数", item.lastError)
        now += 10 * 60_000
        assertEquals(FlushResult.IDLE, uploader.flush(account, force = true))

        uploader.discard(account, "k1")
        assertTrue(store.queue(account).isEmpty())
    }

    @Test
    fun anExpiredSessionStopsTheFlush() = runTest {
        val store = InMemoryStrengthStore()
        val remote = FakeRemote().apply { failures += CompanionApiException.Unauthorized() }
        val uploader = uploader(store, remote)
        uploader.enqueue(account, draft("k1"))
        uploader.enqueue(account, draft("k2"))
        assertEquals(FlushResult.AUTH_REQUIRED, uploader.flush(account))
        assertEquals(1, remote.sent.size)
        assertEquals(2, store.queue(account).count { it.status != UploadStatus.UPLOADED })
    }

    @Test
    fun accountsNeverSeeOrSendEachOthersWorkouts() = runTest {
        val store = InMemoryStrengthStore()
        val remote = FakeRemote()
        val uploader = uploader(store, remote)
        uploader.enqueue(account, draft("k1"))
        uploader.enqueue(other, draft("k2"))
        uploader.flush(other)
        assertEquals(listOf(other to "k2"), remote.sent.map { it.first to it.second.idempotencyKey })
        assertEquals(UploadStatus.PENDING, store.queue(account).single().status)
    }

    @Test
    fun anUploadInterruptedByProcessDeathIsRetriedFromDisk() = runTest {
        val file = File(folder.root, StrengthStore.FILE_NAME)
        val before = FileStrengthStore(file)
        before.upsertQueueItem(
            StrengthUploadItem(account, "k1", draft("k1"), createdAtMs = now, updatedAtMs = now, status = UploadStatus.UPLOADING),
        )
        before.saveLibrary(account, listOf(StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back")))

        val after = FileStrengthStore(file)
        val remote = FakeRemote()
        assertEquals(FlushResult.UPLOADED, uploader(after, remote).flush(account))
        assertEquals(listOf("k1"), remote.sent.map { it.second.idempotencyKey })
        assertEquals("坐姿划船", FileStrengthStore(file).library(account).single().name)
    }

    @Test
    fun onlyTheNewestUploadedItemsAreKept() = runTest {
        val store = InMemoryStrengthStore()
        val uploader = uploader(store, FakeRemote())
        repeat(StrengthStore.KEEP_UPLOADED + 3) { index ->
            now += 1
            uploader.enqueue(account, draft("k$index"))
        }
        uploader.flush(account)
        assertEquals(StrengthStore.KEEP_UPLOADED, store.queue(account).size)
        assertEquals("k${StrengthStore.KEEP_UPLOADED + 2}", store.queue(account).first().idempotencyKey)
    }

    @Test
    fun busyFlushCoalescesNewWorkoutAndSharedGatePreventsSplitBrainAndResurrectedDiscard() = runTest {
        val gate = StrengthFlushGate()
        val store = InMemoryStrengthStore()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val blockingRemote = object : StrengthRemote {
            override suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult {
                sent += draft.idempotencyKey
                if (draft.idempotencyKey == "k1") {
                    started.complete(Unit)
                    release.await()
                }
                return StrengthUploadResult("w-${sent.size}", replayed = false)
            }
            override suspend fun listStrengthWorkouts(accountKey: String, limit: Int) = emptyList<StrengthWorkoutSummary>()
            override suspend fun strengthExerciseLibrary(accountKey: String) = emptyList<StrengthExerciseOption>()
        }
        val firstUploader = uploader(store, blockingRemote, gate)
        val recreatedUploader = uploader(store, blockingRemote, gate)

        firstUploader.enqueue(account, draft("k1"))
        val inFlight = async { firstUploader.flush(account) }
        started.await()

        // A recreated uploader shares the same gate: it gets BUSY (never resets live UPLOADING) and schedules a rerun.
        recreatedUploader.enqueue(account, draft("k2"))
        assertEquals(FlushResult.BUSY, recreatedUploader.flush(account))
        // Discarding k1 while in flight must not resurrect k1 after upload finishes.
        recreatedUploader.discard(account, "k1")
        release.complete(Unit)
        inFlight.await()

        assertEquals(listOf("k1", "k2"), sent)
        assertFalse(store.queue(account).any { it.idempotencyKey == "k1" })
        assertEquals(UploadStatus.UPLOADED, store.queue(account).single().status)
        assertEquals("k2", store.queue(account).single().idempotencyKey)
        assertEquals(firstUploader.state.value, recreatedUploader.state.value)
    }

    @Test
    fun clearServerCacheKeepsPendingDraftsAndExposesNextRetryAndValidIanaZone() = runTest {
        val file = File(folder.root, StrengthStore.FILE_NAME)
        val store = FileStrengthStore(file)
        val remote = FakeRemote().apply { failures += RecordingUploadException.Server(503, "busy") }
        val u = uploader(store, remote)
        store.saveLibrary(account, listOf(StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back")))
        u.enqueue(account, draft("k1"))
        u.flush(account)
        assertNotNull(u.state.value.nextRetryAtMs)

        store.clearServerCache()
        assertTrue(store.library(account).isEmpty())
        assertEquals(listOf("k1"), store.queue(account).map { it.idempotencyKey })

        assertEquals("Asia/Shanghai", resolveIanaTimezone(ZoneId.of("+08:00"), "Asia/Shanghai"))
        assertEquals("Asia/Shanghai", resolveIanaTimezone(ZoneId.of("GMT+08:00"), "Asia/Shanghai"))
        assertEquals("America/New_York", resolveIanaTimezone(ZoneId.of("America/New_York"), "Asia/Shanghai"))
    }
}
