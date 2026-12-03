package com.tingchieh.runnote.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class GpxWriterTest {

    private val points = listOf(
        TrackPoint(0, 0, 31.2300001, 121.4700002, 1_796_000_000_000, 4f, 12.34),
        TrackPoint(1, 0, 31.2301, 121.4701, 1_796_000_003_000, 4f, null),
        TrackPoint(2, 1, 31.2310, 121.4710, 1_796_000_120_500, 4f, 13.0),
        TrackPoint(3, 1, -0.00000001, 121.4711, 1_796_000_123_500, 4f, Double.NaN),
    )

    @Test
    fun sameInputGivesTheSameBytes() {
        val a = GpxWriter.write(points, 1_796_000_000_000, "2.7.3")
        val b = GpxWriter.write(points.shuffled(), 1_796_000_000_000, "2.7.3")
        assertEquals(a.xml, b.xml)
        assertEquals(4, a.pointCount)
        assertEquals(2, a.segmentCount)
    }

    @Test
    fun eachPauseIsItsOwnTrackSegmentAndTheXmlParses() {
        val xml = GpxWriter.write(points, 1_796_000_000_000, "2.7.3 <beta>").xml
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(xml.byteInputStream())
        assertEquals("1.1", doc.documentElement.getAttribute("version"))
        assertEquals("RunNote Android 2.7.3 <beta>", doc.documentElement.getAttribute("creator"))
        assertEquals(2, doc.getElementsByTagName("trkseg").length)
        assertEquals(4, doc.getElementsByTagName("trkpt").length)
        assertFalse("the server titles the activity", xml.contains("<name>"))
    }

    @Test
    fun coordinatesTimesAndElevationAreFormattedStably() {
        val xml = GpxWriter.write(points, 1_796_000_000_000, "x").xml
        assertTrue(xml.contains("<trkpt lat=\"31.2300001\" lon=\"121.4700002\"><ele>12.3</ele><time>2026-11-30T00:53:20Z</time></trkpt>"))
        assertTrue(xml.contains("<time>2026-11-30T00:55:20.500Z</time>"))
        assertTrue("negative zero is normalised", xml.contains("lat=\"0.0000000\""))
        assertFalse("NaN elevation is omitted", xml.contains("NaN"))
        assertTrue(xml.contains("<metadata>\n    <time>2026-11-30T00:53:20Z</time>"))
    }
}
