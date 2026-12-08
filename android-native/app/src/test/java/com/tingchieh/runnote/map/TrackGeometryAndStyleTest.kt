package com.tingchieh.runnote.map

import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class TrackGeometryAndStyleTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun simplifyPolylineReducesLargeTrackWhilePreservingEndpoints() {
        val raw = (0 until 8_000).map { i ->
            val lon = 121.40 + i * 0.00002
            val lat = 31.20 + sin(i * 0.01) * 0.005
            RoutePoint(lon, lat)
        }
        val simplified = TrackGeometry.simplifyPolyline(raw, maxPoints = 500)
        assertTrue("Expected <= 500 points, got ${simplified.size}", simplified.size <= 500)
        assertTrue(simplified.size >= 2)
        assertEquals(raw.first(), simplified.first())
        assertEquals(raw.last(), simplified.last())
    }

    @Test
    fun simplifyPolylinePreservesCollinearOutAndBackTurnaround() {
        // Straight out-and-back route: 2,500 points east to (121.10, 31.00) and 2,500 points back
        // to (121.0001, 31.00), exceeding the 4,000-point simplification threshold.
        val outbound = (0..2_500).map { i ->
            RoutePoint(lon = 121.0 + (0.1 * i / 2_500.0), lat = 31.0)
        }
        val inbound = (1..2_499).map { i ->
            RoutePoint(lon = 121.1 - (0.0999 * i / 2_499.0), lat = 31.0)
        }
        val outAndBack = outbound + inbound
        assertTrue(outAndBack.size > TrackGeometry.DEFAULT_ROUTE_MAX_POINTS)

        val simplified = TrackGeometry.simplifyPolyline(outAndBack, maxPoints = 500)
        assertTrue("Expected <= 500 points, got ${simplified.size}", simplified.size <= 500)
        assertEquals(outAndBack.first(), simplified.first())
        assertEquals(outAndBack.last(), simplified.last())
        val maxLon = simplified.maxOf { it.lon }
        assertTrue(
            "Out-and-back turnaround at lon=121.1 must be preserved (got maxLon=$maxLon)",
            maxLon >= 121.099,
        )
    }

    @Test
    fun routeBoundsExpandsSinglePointAndIgnoresInvalidPoints() {
        val bounds = TrackGeometry.computeBounds(
            listOf(
                RoutePoint(Double.NaN, 31.2),
                RoutePoint(999.0, 31.2),
                RoutePoint(121.4737, 31.2304),
            ),
        )
        assertNotNull(bounds)
        assertTrue(bounds!!.east > bounds.west)
        assertTrue(bounds.north > bounds.south)
    }

    @Test
    fun localMapStyleUsesSemanticTokensForLightAndDark() {
        val route = ActivityRouteData(
            segments = listOf(
                RouteSegmentData(
                    segmentIndex = 0,
                    pointCount = 2,
                    points = listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)),
                ),
            ),
            start = RoutePoint(121.47, 31.23),
            end = RoutePoint(121.48, 31.24),
        )
        val routeJson = TrackGeometry.buildRouteGeoJson(route)
        val endpointsJson = TrackGeometry.buildRouteEndpointsGeoJson(route)

        val lightStyle = json.parseToJsonElement(
            RunNoteMapStyle.buildLocalStyleJson(
                colors = RunNoteColors.Light,
                darkTheme = false,
                routeGeoJson = routeJson,
                endpointsGeoJson = endpointsJson,
            ),
        ).jsonObject
        val darkStyle = json.parseToJsonElement(
            RunNoteMapStyle.buildLocalStyleJson(
                colors = RunNoteColors.Dark,
                darkTheme = true,
                routeGeoJson = routeJson,
                endpointsGeoJson = endpointsJson,
            ),
        ).jsonObject

        val lightBg = lightStyle["layers"]!!.jsonArray.first().jsonObject["paint"]!!.jsonObject["background-color"]!!.jsonPrimitive.content
        val darkBg = darkStyle["layers"]!!.jsonArray.first().jsonObject["paint"]!!.jsonObject["background-color"]!!.jsonPrimitive.content
        assertEquals(TrackGeometry.colorToCssHex(RunNoteColors.Light.mapLocalBackground), lightBg)
        assertEquals(TrackGeometry.colorToCssHex(RunNoteColors.Dark.mapLocalBackground), darkBg)
    }

    @Test
    fun mergeExternalBasemapAppendsLocalLayersOnTopAndRejectsUnsafeStyles() {
        val validExternal = """
            {
              "version": 8,
              "sources": {
                "openmaptiles": { "type": "vector", "url": "https://tiles.openfreemap.org/planet" }
              },
              "layers": [
                { "id": "bg", "type": "background" },
                { "id": "roads", "type": "line", "source": "openmaptiles" }
              ]
            }
        """.trimIndent()
        val tracks = TrackGeometry.buildFootprintTracksGeoJson(
            tracks = listOf(
                FootprintTrackFeature(
                    activityId = "a1",
                    segmentIndex = 0,
                    title = "Run 1",
                    activityDate = "2026-10-13",
                    lines = listOf(listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24))),
                ),
            ),
            paletteHex = RunNoteMapStyle.footprintPaletteHex(RunNoteColors.Light),
        )
        val mergedStr = RunNoteMapStyle.mergeExternalBasemapStyle(
            externalStyleJson = validExternal,
            colors = RunNoteColors.Light,
            darkTheme = false,
            footprintTracksGeoJson = tracks,
        )
        assertNotNull(mergedStr)
        val merged = json.parseToJsonElement(mergedStr!!).jsonObject
        val layerIds = merged["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals("bg", layerIds[0])
        assertEquals("roads", layerIds[1])
        assertTrue(layerIds.indexOf("runnote-footprint-lines") > layerIds.indexOf("roads"))

        // Reject external geojson source type
        val unsafeExternal = """
            {
              "version": 8,
              "sources": { "bad": { "type": "geojson", "data": {} } },
              "layers": []
            }
        """.trimIndent()
        assertNull(
            RunNoteMapStyle.mergeExternalBasemapStyle(
                externalStyleJson = unsafeExternal,
                colors = RunNoteColors.Light,
                darkTheme = false,
            ),
        )

        // Heatmap GeoJSON builds valid polygons
        val heatJson = TrackGeometry.buildFootprintHeatmapGeoJson(
            listOf(
                FootprintHeatmapCell(
                    i = 1,
                    j = 2,
                    count = 8,
                    ring = listOf(
                        RoutePoint(121.47, 31.23),
                        RoutePoint(121.48, 31.23),
                        RoutePoint(121.48, 31.24),
                        RoutePoint(121.47, 31.24),
                        RoutePoint(121.47, 31.23),
                    ),
                ),
            ),
        )
        assertEquals(1, heatJson["features"]!!.jsonArray.size)
    }

    @Test
    fun staticAndInteractiveRouteMapGesturePoliciesSeparateScrollAndPan() {
        val staticCfg = RouteMapInteractionPolicy.gestureConfig(interactive = false)
        assertEquals(false, staticCfg.scrollEnabled)
        assertEquals(false, staticCfg.zoomEnabled)
        assertEquals(false, staticCfg.doubleTapZoomEnabled)
        assertEquals(false, staticCfg.quickZoomEnabled)
        assertEquals(false, staticCfg.rotateEnabled)
        assertEquals(false, staticCfg.tiltEnabled)
        assertEquals(false, staticCfg.disallowParentScrollIntercept)

        val fullScreenCfg = RouteMapInteractionPolicy.gestureConfig(interactive = true)
        assertEquals(true, fullScreenCfg.scrollEnabled)
        assertEquals(true, fullScreenCfg.zoomEnabled)
        assertEquals(true, fullScreenCfg.doubleTapZoomEnabled)
        assertEquals(true, fullScreenCfg.quickZoomEnabled)
        assertEquals(false, fullScreenCfg.rotateEnabled)
        assertEquals(false, fullScreenCfg.tiltEnabled)
        assertEquals(true, fullScreenCfg.disallowParentScrollIntercept)
    }

    @Test
    fun fixedColorsStyleJsonNeverUsesDynamicPaletteAndKeepsRouteLocal() {
        val route = ActivityRouteData(
            segments = listOf(
                RouteSegmentData(
                    segmentIndex = 0,
                    pointCount = 2,
                    points = listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)),
                ),
            ),
            start = RoutePoint(121.47, 31.23),
            end = RoutePoint(121.48, 31.24),
        )
        val routeJson = TrackGeometry.buildRouteGeoJson(route)
        val endpointsJson = TrackGeometry.buildRouteEndpointsGeoJson(route)
        val fixedLight = com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes.Light
        val styleStr = RunNoteMapStyle.buildLocalStyleJson(
            colors = fixedLight,
            darkTheme = false,
            routeGeoJson = routeJson,
            endpointsGeoJson = endpointsJson,
        )
        val parsed = json.parseToJsonElement(styleStr).jsonObject
        val sources = parsed["sources"]!!.jsonObject
        assertEquals("geojson", sources[RunNoteMapStyle.SOURCE_ROUTE]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val layers = parsed["layers"]!!.jsonArray
        val routeLayer = layers.first { it.jsonObject["id"]!!.jsonPrimitive.content == "runnote-route-lines" }.jsonObject
        assertEquals(
            TrackGeometry.colorToCssHex(fixedLight.mapRoute),
            routeLayer["paint"]!!.jsonObject["line-color"]!!.jsonPrimitive.content,
        )
    }
}
