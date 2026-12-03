package com.tingchieh.runnote.recording

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Persistence and recovery: a "process restart" is a new [RecordingController] over the same
 * database, exactly what a kill and relaunch gives the app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingControllerTest {

    private val db = inMemoryRecordingDb()
    private val store = RecordingStore(db)
    private val clock = FakeClock()
    private val ids = sessionIds()

    private fun kotlinx.coroutines.test.TestScope.controller() =
        RecordingController(store, clock, UnconfinedTestDispatcher(testScheduler), ids, creatorVersion = "test")

    @Test
    fun recordPauseResumeFinishEndsInTheUploadQueueWithSegments() = runTest {
        val c = controller()
        c.start("acct-a", "Asia/Shanghai")
        val t0 = clock.wall
        c.onFix(runFix(0.0, t0 + 1_000))
        clock.advance(10_000)
        c.onFix(runFix(30.0, t0 + 10_000))
        c.pause()
        clock.advance(60_000) // paused: not counted
        c.resume()
        clock.advance(1_000)
        c.onFix(runFix(500.0, clock.wall)) // first fix after resume: new segment, no bridge
        clock.advance(10_000)
        c.onFix(runFix(530.0, clock.wall))
        val beforeFinish = c.state.value.session!!
        assertEquals(4, beforeFinish.pointCount)
        assertEquals(60.0, beforeFinish.distanceM, 0.5)
        assertEquals(21_000, beforeFinish.elapsedMs(clock.elapsed))

        val done = c.finish()
        assertNull(done.session)
        val saved = done.lastFinish as FinishOutcome.Saved
        assertEquals("00000001-0000-4000-8000-000000000000", saved.item.idempotencyKey)
        assertEquals(UploadStatus.PENDING, saved.item.status)
        assertEquals(4, saved.item.pointCount)
        assertEquals(2, saved.item.segmentCount)
        assertEquals(21_000, saved.item.activeMs)
        val gpx = store.gpx("acct-a", saved.item.idempotencyKey)!!
        assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
        // The live session and its points are gone; only the queue row remains.
        assertNull(store.loadActiveSession())
        assertEquals(0, db.recordingDao().pointCount(saved.item.idempotencyKey))
    }

    @Test
    fun aProcessKillWhileRecordingRestoresTimeAndGeometryAsRecovered() = runTest {
        val first = controller()
        first.start("acct-a", "Asia/Shanghai")
        val t0 = clock.wall
        repeat(5) { i ->
            clock.advance(3_000)
            first.onFix(runFix(i * 10.0, t0 + 3_000L * (i + 1)))
        }
        clock.advance(4_000)
        first.heartbeat() // last write before the kill: 19 s of recording
        val beforeKill = first.state.value.session!!

        // Killed. Relaunched 10 minutes later, after a reboot (monotonic clock restarted).
        clock.wall += 600_000
        clock.elapsed = 5_000
        val second = controller()
        val restored = second.ensureLoaded().session!!
        assertEquals(RecordingPhase.RECOVERED, restored.phase)
        assertEquals(beforeKill.sessionId, restored.sessionId)
        assertEquals(19_000, restored.elapsedMs(clock.elapsed))
        assertEquals(5, restored.pointCount)
        assertEquals(40.0, restored.distanceM, 0.3)
        assertEquals(beforeKill.lastPoint, restored.lastPoint)
        assertEquals(clock.wall, restored.recoveredAtWallMs)
        // Recovery is persisted, so a second relaunch shows the same thing.
        assertEquals(RecordingPhase.RECOVERED, store.loadActiveSession()!!.phase)

        val resumed = second.resume().session!!
        assertEquals(RecordingPhase.RECORDING, resumed.phase)
        assertEquals(1, resumed.segment)
        clock.advance(2_000)
        second.onFix(runFix(500.0, clock.wall))
        assertEquals(6, second.state.value.session!!.pointCount)
        assertEquals(21_000, second.state.value.session!!.elapsedMs(clock.elapsed))
    }

    @Test
    fun aFixRedeliveredAfterRestartIsNotStoredTwice() = runTest {
        val first = controller()
        first.start("acct-a", "Asia/Shanghai")
        val t0 = clock.wall
        first.onFix(runFix(0.0, t0 + 1_000))
        first.onFix(runFix(10.0, t0 + 4_000))

        val second = controller()
        second.ensureLoaded()
        second.resumeAfterRestart() // the service's sticky restart path
        // The provider replays the last fix it had, then a fresh one.
        second.onFix(runFix(10.0, t0 + 4_000))
        second.onFix(runFix(10.0, t0 + 3_000))
        clock.advance(10_000)
        second.onFix(runFix(40.0, clock.wall))
        val session = second.state.value.session!!
        assertEquals(3, session.pointCount)
        assertEquals(listOf(0L, 1L, 2L), store.points(session.sessionId).map { it.seq })
        assertEquals(listOf(0, 0, 1), store.points(session.sessionId).map { it.segment })
    }

    @Test
    fun theStoreRefusesADuplicatePointEvenIfTheFilterWereBypassed() {
        val session = RecordingStateMachine.start("00000000-0000-4000-8000-0000000000aa", "acct", "UTC", 1_000, 1)
        val point = TrackPoint(0, 0, 31.23, 121.47, 2_000, 5f, null)
        assertTrue(store.appendPoint(session.copy(pointCount = 1, lastPoint = point), point))
        val sameTimeOtherSeq = point.copy(seq = 1, latitude = 31.24)
        assertEquals(false, store.appendPoint(session.copy(pointCount = 2, lastPoint = sameTimeOtherSeq), sameTimeOtherSeq))
        assertEquals(1, db.recordingDao().pointCount(session.sessionId))
        assertEquals(1, store.loadActiveSession()!!.pointCount)
    }

    @Test
    fun aKillDuringFinishingCompletesTheSaveOnNextLaunchExactlyOnce() = runTest {
        val first = controller()
        first.start("acct-a", "Asia/Shanghai")
        val t0 = clock.wall
        first.onFix(runFix(0.0, t0 + 1_000))
        first.onFix(runFix(20.0, t0 + 6_000))
        // Simulate dying between "FINISHING persisted" and the queue transaction.
        val finishing = RecordingStateMachine.beginFinish(first.state.value.session!!, clock.wall, clock.elapsed)
        store.saveSession(finishing)

        val second = controller()
        val state = second.ensureLoaded()
        assertNull(state.session)
        val saved = state.lastFinish as FinishOutcome.Saved
        assertEquals(finishing.sessionId, saved.item.idempotencyKey)
        assertEquals(1, store.queue("acct-a").size)

        // Even replaying finalize with the same session cannot create a second row.
        store.finalize(finishing, GpxWriter.write(listOf(TrackPoint(0, 0, 31.0, 121.0, 1, null, null)), 1, "x"), clock.wall)
        assertEquals(1, store.queue("acct-a").size)
        assertTrue(store.gpx("acct-a", finishing.sessionId)!!.contains("31.2300000"))
    }

    @Test
    fun aSaveThatFailsForLackOfStorageCanBeRetriedWithoutRestarting() = runTest {
        val c = controller()
        c.start("acct-a", "Asia/Shanghai")
        c.onFix(runFix(0.0, clock.wall + 1_000))
        c.onFix(runFix(20.0, clock.wall + 6_000))
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER disk_full BEFORE INSERT ON upload_queue BEGIN SELECT RAISE(ABORT, 'disk full'); END")

        val failed = c.finish()
        assertEquals(RecordingPhase.FINISHING, failed.session!!.phase)
        assertEquals(RecordingController.STORAGE_ERROR, failed.error)
        assertEquals("points are kept", 2, store.points(failed.session!!.sessionId).size)
        assertTrue(store.queue("acct-a").isEmpty())

        sql.execSQL("DROP TRIGGER disk_full")
        val retried = c.finish()
        assertNull(retried.session)
        assertNull(retried.error)
        assertEquals(failed.session!!.sessionId, (retried.lastFinish as FinishOutcome.Saved).item.idempotencyKey)
        assertEquals(1, store.queue("acct-a").size)
    }

    @Test
    fun aRefusedForegroundServiceLeavesARecoverableSessionNotARunningClock() = runTest {
        val c = controller()
        c.start("acct-a", "Asia/Shanghai")
        clock.advance(3_000)
        val interrupted = c.interrupt().session!!
        assertEquals(RecordingPhase.RECOVERED, interrupted.phase)
        clock.advance(60_000)
        assertEquals(3_000, interrupted.elapsedMs(clock.elapsed))
        assertEquals(RecordingPhase.RECOVERED, store.loadActiveSession()!!.phase)
        assertEquals(RecordingPhase.RECORDING, c.resume().session!!.phase)
    }

    @Test
    fun finishingWithFewerThanTwoPointsKeepsNothing() = runTest {
        val c = controller()
        c.start("acct-a", "Asia/Shanghai")
        c.onFix(runFix(0.0, clock.wall + 1_000))
        val done = c.finish()
        assertEquals(FinishOutcome.NotEnoughPoints, done.lastFinish)
        assertNull(store.loadActiveSession())
        assertTrue(store.queue("acct-a").isEmpty())
        c.acknowledgeFinish()
        assertNull(c.state.value.lastFinish)
    }

    @Test
    fun discardDeletesTheSessionAndItsPoints() = runTest {
        val c = controller()
        val id = c.start("acct-a", "Asia/Shanghai").session!!.sessionId
        c.onFix(runFix(0.0, clock.wall + 1_000))
        c.pause()
        c.discard()
        assertNull(c.state.value.session)
        assertNull(store.loadActiveSession())
        assertEquals(0, db.recordingDao().pointCount(id))
    }

    @Test
    fun startIsIgnoredWhileASessionExistsAndPausedSurvivesARestartAsPaused() = runTest {
        val c = controller()
        val first = c.start("acct-a", "Asia/Shanghai").session!!
        assertEquals(first.sessionId, c.start("acct-b", "UTC").session!!.sessionId)
        c.pause()
        val restored = controller().ensureLoaded().session!!
        assertEquals(RecordingPhase.PAUSED, restored.phase)
        assertEquals("acct-a", restored.accountKey)
        assertNull(restored.recoveredAtWallMs)
    }

    @Test
    fun interruptedUploadsBecomePendingAgainOnLaunch() = runTest {
        val c = controller()
        c.start("acct-a", "Asia/Shanghai")
        c.onFix(runFix(0.0, clock.wall + 1_000))
        c.onFix(runFix(20.0, clock.wall + 6_000))
        val item = (c.finish().lastFinish as FinishOutcome.Saved).item
        store.updateQueueItem(item.copy(status = UploadStatus.UPLOADING, nextRetryAtMs = clock.wall + 60_000))

        controller().ensureLoaded()
        assertEquals(UploadStatus.PENDING, store.queueItem(item.idempotencyKey)!!.status)
        assertNull("due at once on the next flush", store.queueItem(item.idempotencyKey)!!.nextRetryAtMs)
        assertNotNull(store.gpx("acct-a", item.idempotencyKey))
    }

    @Test
    fun theGpsSignalReflectsFreshnessAccuracyAndLocationServices() {
        val good = LocationFix(31.23, 121.47, 1, 6f, null)
        assertEquals(GpsSignal.LocationDisabled, gpsSignalOf(false, good, 100, 200))
        assertEquals(GpsSignal.Searching, gpsSignalOf(true, null, null, 200))
        assertEquals(GpsSignal.Fix(6f, 100), gpsSignalOf(true, good, 100, 200))
        assertEquals(GpsSignal.Searching, gpsSignalOf(true, good, 100, 100 + GPS_FIX_STALE_MS + 1))
        assertEquals(GpsSignal.Weak(80f), gpsSignalOf(true, good.copy(accuracyM = 80f), 100, 200))
    }
}
