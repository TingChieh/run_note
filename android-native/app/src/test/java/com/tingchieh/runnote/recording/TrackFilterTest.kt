package com.tingchieh.runnote.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFilterTest {

    private fun fix(lat: Double, lon: Double, t: Long, acc: Float? = 5f) = LocationFix(lat, lon, t, acc, null)

    private fun point(seq: Long, lat: Double, lon: Double, t: Long, segment: Int = 0) =
        TrackPoint(seq, segment, lat, lon, t, 5f, null)

    @Test
    fun haversineMatchesKnownDistances() {
        // One degree of latitude is ~111.2 km on the mean-radius sphere.
        assertEquals(111_195.0, TrackMath.haversineMeters(0.0, 0.0, 1.0, 0.0), 5.0)
        // ~0.001° east at 31.23° N (Shanghai) is ~95 m.
        assertEquals(95.1, TrackMath.haversineMeters(31.23, 121.47, 31.23, 121.471), 0.5)
        assertEquals(0.0, TrackMath.haversineMeters(31.23, 121.47, 31.23, 121.47), 0.0)
    }

    @Test
    fun distanceIsSummedWithinSegmentsAndNeverAcrossAPause() {
        val points = listOf(
            point(0, 31.2300, 121.4700, 1_000),
            point(1, 31.2309, 121.4700, 21_000), // ~100 m north
            // Paused, then resumed 1 km away: the jump must not count.
            point(2, 31.2399, 121.4700, 600_000, segment = 1),
            point(3, 31.2408, 121.4700, 620_000, segment = 1),
        )
        val total = TrackMath.distanceMeters(points)
        assertEquals(200.0, total, 1.0)
    }

    @Test
    fun firstGoodFixIsAcceptedWithoutDistance() {
        val decision = TrackFilter.evaluate(fix(31.23, 121.47, 10_000), null, 0, 10_000)
        assertEquals(FixDecision.Accepted(0.0), decision)
    }

    @Test
    fun invalidFixesAreRejectedWithTheirReason() {
        val prev = point(0, 31.23, 121.47, 10_000)
        fun reason(f: LocationFix, start: Long? = 0) = (TrackFilter.evaluate(f, prev, 0, start) as FixDecision.Rejected).reason
        assertEquals(RejectReason.INVALID_COORDINATE, reason(fix(Double.NaN, 121.47, 11_000)))
        assertEquals(RejectReason.INVALID_COORDINATE, reason(fix(91.0, 121.47, 11_000)))
        assertEquals(RejectReason.INVALID_COORDINATE, reason(fix(0.0, 0.0, 11_000)))
        assertEquals(RejectReason.INVALID_TIMESTAMP, reason(fix(31.23, 121.47, 0)))
        assertEquals(RejectReason.POOR_ACCURACY, reason(fix(31.23, 121.47, 11_000, acc = 80f)))
        assertEquals(RejectReason.POOR_ACCURACY, reason(fix(31.23, 121.47, 11_000, acc = Float.NaN)))
        assertEquals(RejectReason.BEFORE_SEGMENT_START, reason(fix(31.23, 121.47, 11_000), start = 20_000))
    }

    @Test
    fun redeliveredAndOutOfOrderFixesAreDropped() {
        val prev = point(4, 31.23, 121.47, 10_000)
        assertEquals(
            FixDecision.Rejected(RejectReason.DUPLICATE),
            TrackFilter.evaluate(fix(31.23, 121.47, 10_000), prev, 0, 0),
        )
        // Same timestamp at another position is still the same instant: drop it.
        assertEquals(
            FixDecision.Rejected(RejectReason.DUPLICATE),
            TrackFilter.evaluate(fix(31.2301, 121.47, 10_000), prev, 0, 0),
        )
        assertEquals(
            FixDecision.Rejected(RejectReason.TIME_REVERSAL),
            TrackFilter.evaluate(fix(31.2301, 121.47, 9_000), prev, 0, 0),
        )
    }

    @Test
    fun aJumpFasterThanARunnerIsRejectedButARunIsKept() {
        val prev = point(0, 31.2300, 121.4700, 10_000)
        // ~111 m in 1 s = 111 m/s.
        assertEquals(
            FixDecision.Rejected(RejectReason.SPEED_JUMP),
            TrackFilter.evaluate(fix(31.2310, 121.4700, 11_000), prev, 0, 0),
        )
        // ~11 m in 3 s = 3.7 m/s, a normal run.
        val accepted = TrackFilter.evaluate(fix(31.2301, 121.4700, 13_000), prev, 0, 0)
        assertTrue(accepted is FixDecision.Accepted)
        assertEquals(11.1, (accepted as FixDecision.Accepted).distanceDeltaM, 0.2)
    }

    @Test
    fun theFirstFixOfANewSegmentAddsNoDistanceEvenIfFarAway() {
        val prev = point(9, 31.2300, 121.4700, 10_000, segment = 0)
        val decision = TrackFilter.evaluate(fix(31.2400, 121.4800, 70_000), prev, 1, 69_000)
        assertEquals(FixDecision.Accepted(0.0), decision)
    }
}
