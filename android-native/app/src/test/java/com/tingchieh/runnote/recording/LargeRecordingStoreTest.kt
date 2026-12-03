package com.tingchieh.runnote.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run at the server's 50 000-point limit makes a GPX of several MiB, more than Android's
 * default 2 MiB cursor window holds in one row. It must still be saved, listed, read for upload
 * and cleaned up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LargeRecordingStoreTest {

    private val db = inMemoryRecordingDb()
    private val store = RecordingStore(db, inMemoryRecordingStateDb())

    private fun maxRun(): Pair<RecordingSession, GpxWriter.Result> {
        val start = 1_796_000_000_000L
        val points = (0 until RecordingStateMachine.MAX_POINTS.toInt()).map { i ->
            TrackPoint(i.toLong(), i / 10_000, 31.2300 + i * 0.000027, 121.4700 + (i % 7) * 0.0000011, start + i * 1_000L, 4.5f, 12.0 + (i % 50))
        }
        val gpx = GpxWriter.write(points, start, "2.7.3")
        val session = RecordingStateMachine.start("00000001-0000-4000-8000-000000000000", "acct-a", "Asia/Shanghai", start, 0)
            .copy(phase = RecordingPhase.FINISHING, pointCount = points.size.toLong(), lastPoint = points.last(), distanceM = 150_000.0)
        return session to gpx
    }

    @Test
    fun aMaximumLengthRunIsSavedListedReadAndCleanedUp() {
        val (session, gpx) = maxRun()
        assertTrue("the payload is bigger than a cursor window", gpx.xml.toByteArray().size > 4 * 1024 * 1024)

        val item = store.finalize(session, gpx, session.startedAtWallMs)
        assertEquals(50_000, item.pointCount)
        assertEquals(listOf(item.idempotencyKey), store.queue("acct-a").map { it.idempotencyKey })
        assertEquals(gpx.xml, store.gpx("acct-a", item.idempotencyKey))
        assertNull("other accounts cannot read it", store.gpx("acct-b", item.idempotencyKey))

        store.updateQueueItem(item.copy(status = UploadStatus.UPLOADED))
        assertNull(store.gpx("acct-a", item.idempotencyKey))
        assertEquals(0, db.recordingDao().payloadChunkCount(item.idempotencyKey))
    }

    @Test
    fun deletingOrPruningARunDropsItsPayload() {
        val (session, gpx) = maxRun()
        val item = store.finalize(session, gpx, session.startedAtWallMs)
        assertTrue(db.recordingDao().payloadChunkCount(item.idempotencyKey) > 1)
        store.deleteQueueItem("acct-b", item.idempotencyKey)
        assertTrue("another account cannot delete it", db.recordingDao().payloadChunkCount(item.idempotencyKey) > 1)
        store.deleteQueueItem("acct-a", item.idempotencyKey)
        assertNull(store.queueItem(item.idempotencyKey))
        assertEquals(0, db.recordingDao().payloadChunkCount(item.idempotencyKey))
    }
}
