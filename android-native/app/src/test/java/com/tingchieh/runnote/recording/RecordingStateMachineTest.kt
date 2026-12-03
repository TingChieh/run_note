package com.tingchieh.runnote.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingStateMachineTest {

    private val sm = RecordingStateMachine
    private fun started(wall: Long = 1_000_000, elapsed: Long = 50_000) =
        sm.start("00000000-0000-4000-8000-000000000001", "acct", "Asia/Shanghai", wall, elapsed)

    private fun fix(lat: Double, t: Long) = LocationFix(lat, 121.47, t, 5f, null)

    @Test
    fun timerCountsOnlyRecordingIntervals() {
        var s = started(wall = 1_000_000, elapsed = 50_000)
        assertEquals(RecordingPhase.RECORDING, s.phase)
        assertEquals(30_000, s.elapsedMs(80_000))

        s = sm.pause(s, nowWallMs = 1_060_000, nowElapsedMs = 110_000)
        assertEquals(RecordingPhase.PAUSED, s.phase)
        assertEquals(60_000, s.accumulatedActiveMs)
        // Paused time does not count, however long.
        assertEquals(60_000, s.elapsedMs(900_000))

        s = sm.resume(s, nowWallMs = 1_300_000, nowElapsedMs = 350_000)
        assertEquals(RecordingPhase.RECORDING, s.phase)
        assertEquals(60_000 + 15_000, s.elapsedMs(365_000))

        s = sm.beginFinish(s, nowWallMs = 1_330_000, nowElapsedMs = 380_000)
        assertEquals(RecordingPhase.FINISHING, s.phase)
        assertEquals(90_000, s.accumulatedActiveMs)
        assertEquals(90_000, s.elapsedMs(999_999))
    }

    @Test
    fun aClockGoingBackwardsNeverSubtractsTime() {
        val s = sm.pause(started(elapsed = 50_000), nowWallMs = 900_000, nowElapsedMs = 40_000)
        assertEquals(0, s.accumulatedActiveMs)
    }

    @Test
    fun transitionsThatDoNotApplyAreNoOps() {
        val recording = started()
        assertSame(recording, sm.resume(recording, 2, 2))
        val paused = sm.pause(recording, 1_010_000, 60_000)
        assertSame(paused, sm.pause(paused, 1_020_000, 70_000))
        val finishing = sm.beginFinish(paused, 1_030_000, 80_000)
        assertSame(finishing, sm.pause(finishing, 1, 1))
        assertSame(finishing, sm.resume(finishing, 1, 1))
        assertSame(finishing, sm.beginFinish(finishing, 1, 1))
        val (afterFix, point) = sm.acceptFix(paused, fix(31.23, 1_015_000), 1_015_000)
        assertSame(paused, afterFix)
        assertNull(point)
    }

    @Test
    fun resumeOpensANewSegmentOnlyWhenTheCurrentOneHasPoints() {
        var s = started(wall = 1_000_000)
        s = sm.pause(s, 1_005_000, 55_000)
        s = sm.resume(s, 1_006_000, 56_000)
        assertEquals("empty segment is reused", 0, s.segment)
        s = sm.acceptFix(s, fix(31.23, 1_007_000), 1_007_000).first
        s = sm.pause(s, 1_008_000, 58_000)
        s = sm.resume(s, 1_009_000, 59_000)
        assertEquals(1, s.segment)
    }

    @Test
    fun acceptedFixesAreNumberedDenselyAndAddDistance() {
        var s = started(wall = 1_000_000)
        var points = mutableListOf<TrackPoint>()
        listOf(31.2300 to 1_001_000L, 31.2301 to 1_004_000L, 31.2301 to 1_004_000L, 31.2302 to 1_007_000L)
            .forEach { (lat, t) ->
                val (next, p) = sm.acceptFix(s, fix(lat, t), t)
                s = next
                p?.let { points.add(it) }
            }
        assertEquals(listOf(0L, 1L, 2L), points.map { it.seq })
        assertEquals(3, s.pointCount)
        assertEquals(1, s.rejectedFixCount)
        assertEquals(22.2, s.distanceM, 0.3)
        assertEquals(1_007_000, s.lastHeartbeatWallMs)
    }

    @Test
    fun recoveryClosesTheOpenIntervalAtTheLastHeartbeat() {
        var s = started(wall = 1_000_000, elapsed = 50_000)
        s = sm.acceptFix(s, fix(31.23, 1_100_000), 1_100_000).first
        s = sm.heartbeat(s, 1_120_000)
        // Process dies; it is reopened much later (and the monotonic clock may have reset).
        val recovered = sm.recover(s, nowWallMs = 5_000_000)
        assertEquals(RecordingPhase.RECOVERED, recovered.phase)
        assertEquals(120_000, recovered.accumulatedActiveMs)
        assertNull(recovered.activeSinceElapsedMs)
        assertEquals(120_000, recovered.elapsedMs(1))
        assertEquals(5_000_000L, recovered.recoveredAtWallMs)
        assertEquals(1, recovered.pointCount)

        val resumed = sm.resume(recovered, 5_000_000, 10)
        assertEquals(RecordingPhase.RECORDING, resumed.phase)
        assertEquals(1, resumed.segment)
        assertEquals(120_000 + 5_000, resumed.elapsedMs(5_010))
    }

    @Test
    fun anInterruptionStopsTheClockAndWaitsForAnExplicitResume() {
        val s = started(wall = 1_000_000, elapsed = 50_000)
        val interrupted = sm.interrupt(s, nowWallMs = 1_020_000, nowElapsedMs = 70_000)
        assertEquals(RecordingPhase.RECOVERED, interrupted.phase)
        assertEquals(20_000, interrupted.elapsedMs(999_999))
        assertEquals(1_020_000L, interrupted.recoveredAtWallMs)
        val paused = sm.pause(s, 1_010_000, 60_000)
        assertSame("only a recording session is interrupted", paused, sm.interrupt(paused, 1_020_000, 70_000))
        assertEquals(RecordingPhase.RECORDING, sm.resume(interrupted, 1_030_000, 80_000).phase)
    }

    @Test
    fun recoveringAPausedSessionChangesNothingButTheClockBase() {
        val paused = sm.pause(started(), 1_030_000, 80_000)
        val recovered = sm.recover(paused, 9_000_000)
        assertEquals(RecordingPhase.PAUSED, recovered.phase)
        assertEquals(paused.accumulatedActiveMs, recovered.accumulatedActiveMs)
        assertNull(recovered.recoveredAtWallMs)
    }

    @Test
    fun pointsStopAtTheServerLimit() {
        val full = started().copy(pointCount = RecordingStateMachine.MAX_POINTS)
        val (next, point) = sm.acceptFix(full, fix(31.23, 1_001_000), 1_001_000)
        assertNull(point)
        assertTrue(next.pointLimitReached)
    }

    private fun pausedIn(segment: Int, pointInSegment: Int = segment) = started().copy(
        phase = RecordingPhase.PAUSED,
        segment = segment,
        pointCount = 1,
        lastPoint = TrackPoint(0, pointInSegment, 31.23, 121.47, 1_000, 5f, null),
        activeSinceWallMs = null,
        activeSinceElapsedMs = null,
    )

    @Test
    fun theLastAllowedSegmentIsOpenedNormally() {
        val beforeLast = pausedIn(RecordingStateMachine.MAX_SEGMENTS - 2)
        assertFalse(beforeLast.segmentLimitReached)
        val resumed = sm.resume(beforeLast, 2_000_000, 1)
        assertEquals(RecordingPhase.RECORDING, resumed.phase)
        assertEquals(RecordingStateMachine.MAX_SEGMENTS - 1, resumed.segment)
        assertFalse("the new last segment is still empty", resumed.segmentLimitReached)
    }

    /**
     * Regression: resuming in segment 999 used to coerce the next index back to 999, so points
     * after the pause joined the same trkseg and distance was measured across the gap.
     */
    @Test
    fun aUsedLastSegmentIsNeverReusedTheSessionCanOnlyBeFinished() {
        val paused = pausedIn(RecordingStateMachine.MAX_SEGMENTS - 1)
        assertTrue(paused.segmentLimitReached)
        assertSame("resume is refused, not folded into the used segment", paused, sm.resume(paused, 2_000_000, 1))
        val recovered = paused.copy(phase = RecordingPhase.RECOVERED)
        assertSame(recovered, sm.resume(recovered, 2_000_000, 1))
        // Finishing keeps everything.
        val finishing = sm.beginFinish(paused, 2_000_000, 1)
        assertEquals(RecordingPhase.FINISHING, finishing.phase)
        assertEquals(paused.pointCount, finishing.pointCount)
        assertNotNull(finishing.lastPoint)
    }

    @Test
    fun anEmptyLastSegmentIsReusedSoItIsNotALimit() {
        val paused = pausedIn(RecordingStateMachine.MAX_SEGMENTS - 1, pointInSegment = RecordingStateMachine.MAX_SEGMENTS - 2)
        assertFalse(paused.segmentLimitReached)
        val resumed = sm.resume(paused, 2_000_000, 1)
        assertEquals(RecordingPhase.RECORDING, resumed.phase)
        assertEquals(RecordingStateMachine.MAX_SEGMENTS - 1, resumed.segment)
    }

    @Test
    fun parkingForAnotherAccountStopsTheClockAndKeepsThePoints() {
        val recording = started(wall = 1_000_000, elapsed = 50_000)
            .copy(pointCount = 3, lastPoint = TrackPoint(2, 0, 31.23, 121.47, 1_010_000, 5f, null))
        val parked = sm.park(recording, nowWallMs = 1_030_000, nowElapsedMs = 80_000)
        assertEquals(RecordingPhase.RECOVERED, parked.phase)
        assertEquals(InterruptReason.ACCOUNT_SWITCH, parked.interruptReason)
        assertEquals(1_030_000L, parked.recoveredAtWallMs)
        assertEquals(30_000, parked.accumulatedActiveMs)
        assertEquals("no time counts while parked", 30_000, parked.elapsedMs(9_000_000))
        assertEquals(3, parked.pointCount)
        assertEquals(recording.lastPoint, parked.lastPoint)

        val paused = sm.park(sm.pause(recording, 1_020_000, 70_000), 1_030_000, 80_000)
        assertEquals(RecordingPhase.RECOVERED, paused.phase)
        assertEquals(20_000, paused.accumulatedActiveMs)
        assertEquals(InterruptReason.ACCOUNT_SWITCH, paused.interruptReason)

        // Already RECOVERED (process death) is marked parked too, keeping its points and time, so
        // a sticky restart cannot resume it; parking twice changes nothing.
        val recovered = sm.recover(recording, 2_000_000)
        assertEquals(InterruptReason.PROCESS_DEATH, recovered.interruptReason)
        val parkedAfterDeath = sm.park(recovered, 2_100_000, 1)
        assertEquals(RecordingPhase.RECOVERED, parkedAfterDeath.phase)
        assertEquals(InterruptReason.ACCOUNT_SWITCH, parkedAfterDeath.interruptReason)
        assertTrue(parkedAfterDeath.isParked)
        assertEquals(2_100_000L, parkedAfterDeath.recoveredAtWallMs)
        assertEquals(recovered.accumulatedActiveMs, parkedAfterDeath.accumulatedActiveMs)
        assertEquals(recovered.pointCount, parkedAfterDeath.pointCount)
        assertEquals(recovered.lastPoint, parkedAfterDeath.lastPoint)
        assertSame(parkedAfterDeath, sm.park(parkedAfterDeath, 2_200_000, 2))
        // FINISHING is completed on load, not parked.
        val finishing = sm.beginFinish(recording, 1_030_000, 80_000)
        assertSame(finishing, sm.park(finishing, 1_040_000, 90_000))
    }

    @Test
    fun interruptAndRecoverRecordWhy() {
        assertEquals(InterruptReason.SERVICE_REFUSED, sm.interrupt(started(), 1_010_000, 60_000).interruptReason)
        assertEquals(InterruptReason.PROCESS_DEATH, sm.recover(started(), 1_010_000).interruptReason)
    }
}
