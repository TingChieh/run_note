package com.tingchieh.runnote.recording

import java.time.Instant
import java.util.Locale

/**
 * Deterministic GPX 1.1 for a finished session: the same points always give the same bytes, so a
 * retried upload with the same Idempotency-Key replays on the server instead of conflicting.
 * Each pause starts a new `<trkseg>`, so the server never measures distance across a pause.
 *
 * No `<name>`: the server titles the activity itself ("跑步 · date", then a place title).
 */
object GpxWriter {
    data class Result(val xml: String, val pointCount: Int, val segmentCount: Int)

    fun write(points: List<TrackPoint>, startedAtWallMs: Long, creatorVersion: String): Result {
        require(points.isNotEmpty()) { "no points" }
        val ordered = points.sortedWith(compareBy<TrackPoint> { it.segment }.thenBy { it.timeMs }.thenBy { it.seq })
        val out = StringBuilder(ordered.size * 96 + 256)
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<gpx version=\"1.1\" creator=\"RunNote Android ")
            .append(escape(creatorVersion))
            .append("\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        out.append("  <metadata>\n    <time>").append(iso(startedAtWallMs)).append("</time>\n  </metadata>\n")
        out.append("  <trk>\n")
        var segments = 0
        var current: Int? = null
        for (point in ordered) {
            if (point.segment != current) {
                if (current != null) out.append("    </trkseg>\n")
                out.append("    <trkseg>\n")
                current = point.segment
                segments++
            }
            out.append("      <trkpt lat=\"").append(coord(point.latitude))
                .append("\" lon=\"").append(coord(point.longitude)).append("\">")
            point.altitudeM?.takeIf { it.isFinite() }?.let {
                out.append("<ele>").append(String.format(Locale.ROOT, "%.1f", it)).append("</ele>")
            }
            out.append("<time>").append(iso(point.timeMs)).append("</time></trkpt>\n")
        }
        out.append("    </trkseg>\n  </trk>\n</gpx>\n")
        return Result(out.toString(), ordered.size, segments)
    }

    private fun coord(value: Double): String {
        val fixed = String.format(Locale.ROOT, "%.7f", value)
        return if (fixed == "-0.0000000") "0.0000000" else fixed
    }

    private fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
