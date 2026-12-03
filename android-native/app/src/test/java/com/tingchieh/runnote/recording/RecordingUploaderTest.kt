package com.tingchieh.runnote.recording

import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingUploaderTest {

    private val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
    private var now = 1_796_000_000_000
    private var online = true

    private class FakeSource : RecordingUploadSource {
        val calls = mutableListOf<Pair<String, RecordingUploadRequest>>()
        val outcomes = ArrayDeque<() -> RecordingUploadResult>()
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult {
            calls += accountKey to request
            gate?.await()
            val next = outcomes.removeFirstOrNull() ?: { ok(request.idempotencyKey) }
            return next()
        }

        fun ok(key: String) = RecordingUploadResult("aaaaaaaa-0000-4000-8000-${key.takeLast(12)}", 5_012.4, 1_830.0, replayed = false)
    }

    private val source = FakeSource()

    private fun TestScope.uploader() = RecordingUploader(
        store = store,
        source = source,
        isOnline = { online },
        clock = { now },
        io = UnconfinedTestDispatcher(testScheduler),
        gate = FlushGate(),
    )

    private fun enqueue(account: String, n: Int, createdAt: Long = now + n): UploadItem {
        val id = "%08d-0000-4000-8000-000000000000".format(n)
        val session = RecordingStateMachine.start(id, account, "Asia/Shanghai", createdAt, 0)
            .copy(phase = RecordingPhase.FINISHING, distanceM = 5_000.0, accumulatedActiveMs = 1_800_000)
        val points = listOf(
            TrackPoint(0, 0, 31.23, 121.47, createdAt + 1_000, 5f, null),
            TrackPoint(1, 0, 31.24, 121.47, createdAt + 400_000, 5f, null),
        )
        return store.finalize(session.copy(lastPoint = points.last()), GpxWriter.write(points, createdAt, "t"), createdAt)
    }

    @Test
    fun uploadsPendingItemsOldestFirstAndMarksThemUploaded() = runTest {
        val newer = enqueue("acct-a", 2, createdAt = now + 50)
        val older = enqueue("acct-a", 1, createdAt = now + 10)
        val result = uploader().flush("acct-a")
        assertEquals(FlushResult.UPLOADED, result)
        assertEquals(listOf(older.idempotencyKey, newer.idempotencyKey), source.calls.map { it.second.idempotencyKey })
        val stored = store.queueItem(older.idempotencyKey)!!
        assertEquals(UploadStatus.UPLOADED, stored.status)
        assertEquals(5_012.4, stored.serverDistanceM!!, 0.0)
        assertNull("GPX bytes are freed once the server has the run", store.gpx("acct-a", older.idempotencyKey))
        // A second flush has nothing to send.
        assertEquals(FlushResult.IDLE, uploader().flush("acct-a"))
        assertEquals(2, source.calls.size)
    }

    @Test
    fun retriesResendTheSameKeyAndBytesWithBackoff() = runTest {
        val item = enqueue("acct-a", 1)
        val u = uploader()
        source.outcomes += { throw RecordingUploadException.Network() }
        source.outcomes += { throw RecordingUploadException.Server(503, "维护中") }
        source.outcomes += { throw RecordingUploadException.InvalidResponse() }

        assertEquals(FlushResult.FAILED, u.flush("acct-a"))
        var stored = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.FAILED, stored.status)
        assertEquals(now + 5_000, stored.nextRetryAtMs)
        assertEquals(now + 5_000, u.state.value.nextRetryAtMs)

        assertEquals("not due yet", FlushResult.IDLE, u.flush("acct-a"))
        now += 5_000
        u.flush("acct-a")
        stored = store.queueItem(item.idempotencyKey)!!
        assertEquals(2, stored.attemptCount)
        assertEquals(now + 15_000, stored.nextRetryAtMs)
        assertEquals("维护中", stored.lastError)

        now += 15_000
        u.flush("acct-a")
        assertEquals(now + 45_000, store.queueItem(item.idempotencyKey)!!.nextRetryAtMs)

        now += 45_000
        assertEquals(FlushResult.UPLOADED, u.flush("acct-a"))
        assertEquals(4, source.calls.size)
        assertEquals(setOf(item.idempotencyKey), source.calls.map { it.second.idempotencyKey }.toSet())
        assertEquals(1, source.calls.map { it.second.gpx }.toSet().size)
        assertEquals(UploadStatus.UPLOADED, store.queueItem(item.idempotencyKey)!!.status)
    }

    @Test
    fun backoffStepsAndRetryAfter() {
        assertEquals(listOf(5_000L, 15_000L, 45_000L, 120_000L, 300_000L, 300_000L), (1..6).map { UploadBackoff.delayMs(it) })
        assertEquals(90_000L, UploadBackoff.delayMs(1, retryAfterSeconds = 90))
        assertEquals(15_000L, UploadBackoff.delayMs(2, retryAfterSeconds = 3))
        assertEquals(3_600_000L, UploadBackoff.delayMs(1, retryAfterSeconds = 999_999))
    }

    @Test
    fun rateLimitHonoursRetryAfter() = runTest {
        val item = enqueue("acct-a", 1)
        source.outcomes += { throw RecordingUploadException.RateLimited(120, "稍后") }
        uploader().flush("acct-a")
        assertEquals(now + 120_000, store.queueItem(item.idempotencyKey)!!.nextRetryAtMs)
    }

    @Test
    fun aServerDuplicateCountsAsUploaded() = runTest {
        val item = enqueue("acct-a", 1)
        source.outcomes += { throw RecordingUploadException.Duplicate("bbbbbbbb-0000-4000-8000-000000000001", "已导入") }
        assertEquals(FlushResult.UPLOADED, uploader().flush("acct-a"))
        val stored = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.UPLOADED, stored.status)
        assertEquals("bbbbbbbb-0000-4000-8000-000000000001", stored.uploadedActivityId)
    }

    @Test
    fun rejectedUploadsArePermanentUntilRetriedByHand() = runTest {
        val item = enqueue("acct-a", 1)
        val u = uploader()
        source.outcomes += { throw RecordingUploadException.Rejected("GPX_NO_VALID_POINTS", "GPX 不含有效轨迹点") }
        u.flush("acct-a")
        var stored = store.queueItem(item.idempotencyKey)!!
        assertTrue(stored.permanentError)
        assertNull(stored.nextRetryAtMs)
        assertNull(u.state.value.nextRetryAtMs)
        now += 3_600_000
        assertEquals("never retried automatically", FlushResult.IDLE, u.flush("acct-a"))
        assertEquals(FlushResult.UPLOADED, u.flush("acct-a", force = true, onlyKey = item.idempotencyKey))
        stored = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.UPLOADED, stored.status)
    }

    @Test
    fun anExpiredSessionStopsTheFlushWithoutBurningRetries() = runTest {
        val a = enqueue("acct-a", 1)
        val b = enqueue("acct-a", 2)
        source.outcomes += { throw CompanionApiException.Unauthorized() }
        assertEquals(FlushResult.AUTH_REQUIRED, uploader().flush("acct-a"))
        assertEquals(1, source.calls.size)
        val stored = store.queueItem(a.idempotencyKey)!!
        assertEquals(UploadStatus.FAILED, stored.status)
        assertTrue(!stored.permanentError)
        assertNull(stored.nextRetryAtMs)
        assertEquals(UploadStatus.PENDING, store.queueItem(b.idempotencyKey)!!.status)
        // Next sign-in: the flush picks both up again.
        assertEquals(FlushResult.UPLOADED, uploader().flush("acct-a"))
    }

    @Test
    fun accountMismatchStopsAndLeavesTheRunForItsOwner() = runTest {
        val item = enqueue("acct-a", 1)
        source.outcomes += { throw RecordingUploadException.AccountMismatch() }
        assertEquals(FlushResult.ACCOUNT_MISMATCH, uploader().flush("acct-a"))
        val stored = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.FAILED, stored.status)
        assertTrue(store.gpx("acct-a", item.idempotencyKey)!!.isNotEmpty())
    }

    @Test
    fun offlineSendsNothingAndKeepsItemsPending() = runTest {
        val item = enqueue("acct-a", 1)
        online = false
        assertEquals(FlushResult.OFFLINE, uploader().flush("acct-a"))
        assertTrue(source.calls.isEmpty())
        assertEquals(UploadStatus.PENDING, store.queueItem(item.idempotencyKey)!!.status)
        online = true
        assertEquals(FlushResult.UPLOADED, uploader().flush("acct-a"))
    }

    @Test
    fun eachAccountOnlySeesAndUploadsItsOwnRuns() = runTest {
        val mine = enqueue("acct-a", 1)
        val theirs = enqueue("acct-b", 2)
        val u = uploader()
        u.flush("acct-a")
        assertEquals(listOf("acct-a"), source.calls.map { it.first })
        assertEquals(listOf(mine.idempotencyKey), u.state.value.items.map { it.idempotencyKey })
        assertEquals(UploadStatus.PENDING, store.queueItem(theirs.idempotencyKey)!!.status)
        assertNull("another account cannot read the GPX", store.gpx("acct-a", theirs.idempotencyKey))
        u.discard("acct-a", theirs.idempotencyKey)
        assertEquals("nor delete it", UploadStatus.PENDING, store.queueItem(theirs.idempotencyKey)!!.status)
        store.updateQueueItem(store.queueItem(theirs.idempotencyKey)!!.copy(accountKey = "acct-a", status = UploadStatus.UPLOADED))
        assertEquals("nor rewrite it", UploadStatus.PENDING, store.queueItem(theirs.idempotencyKey)!!.status)
    }

    @Test
    fun onlyOneFlushRunsAndAQueuedRequestIsPickedUpAfterwards() = runTest {
        val gate = FlushGate()
        val u = RecordingUploader(store, source, { online }, { now }, UnconfinedTestDispatcher(testScheduler), gate)
        val first = enqueue("acct-a", 1)
        source.gate = CompletableDeferred()
        val running = async { u.flush("acct-a") }
        runCurrent()
        assertTrue(u.state.value.flushing)
        val second = enqueue("acct-a", 2) // saved while the first upload is in flight
        assertEquals(FlushResult.BUSY, u.flush("acct-a"))
        source.gate!!.complete(Unit)
        assertEquals(FlushResult.UPLOADED, running.await())
        assertEquals(listOf(first.idempotencyKey, second.idempotencyKey), source.calls.map { it.second.idempotencyKey })
        assertEquals(false, u.state.value.flushing)
    }

    @Test
    fun anUploadCancelledMidRequestKeepsItsRetryScheduleAndError() = runTest {
        val item = enqueue("acct-a", 1)
        val u = uploader()
        source.outcomes += { throw RecordingUploadException.Network() }
        u.flush("acct-a")
        val failed = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.FAILED, failed.status)

        now += 5_000
        source.gate = CompletableDeferred()
        val running = async { u.flush("acct-a") }
        runCurrent()
        assertEquals(UploadStatus.UPLOADING, store.queueItem(item.idempotencyKey)!!.status)
        running.cancel()
        runCurrent()
        val restored = store.queueItem(item.idempotencyKey)!!
        assertEquals(UploadStatus.FAILED, restored.status)
        assertEquals(failed.attemptCount, restored.attemptCount)
        assertEquals(failed.nextRetryAtMs, restored.nextRetryAtMs)
        assertEquals(failed.lastError, restored.lastError)
        assertEquals("the retry is still scheduled", failed.nextRetryAtMs, u.state.value.nextRetryAtMs)

        source.gate = null
        assertEquals(FlushResult.UPLOADED, u.flush("acct-a"))
    }

    @Test
    fun aManualRetryTappedDuringAnotherUploadIsStillHonoured() = runTest {
        val gate = FlushGate()
        val u = RecordingUploader(store, source, { online }, { now }, UnconfinedTestDispatcher(testScheduler), gate)
        val rejected = enqueue("acct-a", 1)
        source.outcomes += { throw RecordingUploadException.Rejected("GPX_NO_VALID_POINTS", "GPX 不含有效轨迹点") }
        u.flush("acct-a")
        assertTrue(store.queueItem(rejected.idempotencyKey)!!.permanentError)

        val inFlight = enqueue("acct-a", 2)
        source.gate = CompletableDeferred()
        val running = async { u.flush("acct-a") }
        runCurrent()
        assertEquals(FlushResult.BUSY, u.flush("acct-a", force = true, onlyKey = rejected.idempotencyKey))
        source.gate!!.complete(Unit)
        running.await()
        assertEquals(UploadStatus.UPLOADED, store.queueItem(inFlight.idempotencyKey)!!.status)
        assertEquals("the forced retry ran after the flush", UploadStatus.UPLOADED, store.queueItem(rejected.idempotencyKey)!!.status)
        assertTrue(gate.forcedRetries.isEmpty())
    }

    @Test
    fun aLocalStorageFailureDuringUploadIsContainedAndRecoverable() = runTest {
        val db = inMemoryRecordingDb()
        val store = RecordingStore(db, inMemoryRecordingStateDb())
        val u = RecordingUploader(store, source, { online }, { now }, UnconfinedTestDispatcher(testScheduler), FlushGate())
        val points = listOf(TrackPoint(0, 0, 31.23, 121.47, now + 1_000, 5f, null), TrackPoint(1, 0, 31.24, 121.47, now + 400_000, 5f, null))
        val session = RecordingStateMachine.start("00000001-0000-4000-8000-000000000000", "acct-a", "Asia/Shanghai", now, 0)
            .copy(phase = RecordingPhase.FINISHING, lastPoint = points.last())
        val item = store.finalize(session, GpxWriter.write(points, now, "t"), now)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER disk_full BEFORE INSERT ON upload_queue BEGIN SELECT RAISE(ABORT, 'disk full'); END")

        assertEquals(FlushResult.STORAGE_ERROR, u.flush("acct-a"))
        assertEquals(false, u.state.value.flushing)
        assertTrue(u.state.value.storageError!!.contains("存储"))
        assertEquals(UploadStatus.PENDING, store.queueItem(item.idempotencyKey)!!.status)

        sql.execSQL("DROP TRIGGER disk_full")
        assertEquals(FlushResult.UPLOADED, u.flush("acct-a"))
        assertNull(u.state.value.storageError)
        assertEquals(UploadStatus.UPLOADED, store.queueItem(item.idempotencyKey)!!.status)
    }

    @Test
    fun uploadedRowsArePrunedToTheMostRecentTen() = runTest {
        repeat(12) { enqueue("acct-a", it + 1) }
        uploader().flush("acct-a")
        assertEquals(RecordingStore.KEEP_UPLOADED, store.queue("acct-a").size)
    }
}
