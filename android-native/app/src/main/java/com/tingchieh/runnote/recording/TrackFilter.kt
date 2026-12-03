package com.tingchieh.runnote.recording

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Live-preview track math, matching the Web recorder (frontend/src/lib/gpx-serializer.ts) so both
 * clients accept the same fixes. Distance, duration and pace shown after upload always come from
 * the server's PostGIS pipeline; these numbers are only for the screen while running.
 */
object TrackMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }

    /** Sum of point-to-point distances inside each segment; pauses are never bridged. */
    fun distanceMeters(points: List<TrackPoint>): Double {
        var total = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val cur = points[i]
            if (prev.segment == cur.segment) {
                total += haversineMeters(prev.latitude, prev.longitude, cur.latitude, cur.longitude)
            }
        }
        return total
    }
}

enum class RejectReason {
    INVALID_COORDINATE,
    INVALID_TIMESTAMP,
    POOR_ACCURACY,
    BEFORE_SEGMENT_START,
    DUPLICATE,
    TIME_REVERSAL,
    SPEED_JUMP,
}

sealed interface FixDecision {
    data class Accepted(val distanceDeltaM: Double) : FixDecision
    data class Rejected(val reason: RejectReason) : FixDecision
}

object TrackFilter {
    /** Faster than any runner; a jump above it is a multipath or cell-tower fix. */
    const val MAX_REALISTIC_SPEED_MPS = 12.0
    /** A fix taken this long before the segment began is a cached, pre-resume position. */
    const val SEGMENT_START_TOLERANCE_MS = 2_000L

    /**
     * Decides whether [fix] extends the track after [previous] (the last accepted point, which may
     * belong to an earlier segment) in [segment] that opened at [segmentStartWallMs].
     *
     * Redelivery after a service or process restart is rejected here (same or older timestamp)
     * and again by the store's unique (session, time) index.
     */
    fun evaluate(
        fix: LocationFix,
        previous: TrackPoint?,
        segment: Int,
        segmentStartWallMs: Long?,
    ): FixDecision {
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0 ||
            (fix.latitude == 0.0 && fix.longitude == 0.0)
        ) {
            return FixDecision.Rejected(RejectReason.INVALID_COORDINATE)
        }
        if (fix.timeMs <= 0) return FixDecision.Rejected(RejectReason.INVALID_TIMESTAMP)
        val accuracy = fix.accuracyM
        if (accuracy != null && (!accuracy.isFinite() || accuracy < 0f || accuracy > MAX_ACCEPTED_ACCURACY_M)) {
            return FixDecision.Rejected(RejectReason.POOR_ACCURACY)
        }
        if (segmentStartWallMs != null && fix.timeMs < segmentStartWallMs - SEGMENT_START_TOLERANCE_MS) {
            return FixDecision.Rejected(RejectReason.BEFORE_SEGMENT_START)
        }
        if (previous == null) return FixDecision.Accepted(0.0)
        if (fix.timeMs == previous.timeMs) return FixDecision.Rejected(RejectReason.DUPLICATE)
        if (fix.timeMs < previous.timeMs) return FixDecision.Rejected(RejectReason.TIME_REVERSAL)
        if (previous.segment != segment) return FixDecision.Accepted(0.0)
        val delta = TrackMath.haversineMeters(previous.latitude, previous.longitude, fix.latitude, fix.longitude)
        val seconds = (fix.timeMs - previous.timeMs) / 1000.0
        if (delta / seconds > MAX_REALISTIC_SPEED_MPS) return FixDecision.Rejected(RejectReason.SPEED_JUMP)
        return FixDecision.Accepted(delta)
    }
}
