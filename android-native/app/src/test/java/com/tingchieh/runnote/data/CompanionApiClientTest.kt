package com.tingchieh.runnote.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CompanionApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpCompanionApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = OkHttpCompanionApi()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun getSummaryParsesDecimalStringsAndSendsBearerHeader() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "data": {
                        "activity_count": 3,
                        "distance_m": "15250.500",
                        "activity_days": 2,
                        "duration_sum_seconds": "3600.0",
                        "known_duration_count": 2,
                        "missing_duration_count": 1,
                        "pace_eligible_count": 2,
                        "pace_eligible_distance_m": "10150.500",
                        "avg_pace_seconds_per_km": "354.662",
                        "quality_warning_count": 1,
                        "date_assignment": "activity_local_date"
                      },
                      "error": null,
                      "meta": { "request_id": "req-1" }
                    }
                    """.trimIndent(),
                ),
        )

        val summary = api.getSummary(
            serverUrl = server.url("/").toString().trimEnd('/'),
            accessToken = "tok-secret-123",
            dateFrom = "2026-01-01",
            dateTo = "2027-01-01",
        )

        val req = server.takeRequest()
        assertEquals("Bearer tok-secret-123", req.getHeader("Authorization"))
        assertEquals("no-store", req.getHeader("Cache-Control"))
        assertEquals("/api/v1/statistics/summary?date_from=2026-01-01&date_to=2027-01-01", req.path)
        assertEquals(3, summary.activityCount)
        assertEquals(15250.5, summary.distanceM, 0.001)
        assertEquals(1, summary.missingDurationCount)
        assertEquals(354.662, summary.avgPaceSecondsPerKm!!, 0.001)
    }

    @Test
    fun getActivitiesAndDetailAndRouteParseValidPayloads() = runTest {
        val activityId = "11111111-1111-4111-8111-111111111111"
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "items": [
                      {
                        "id": "$activityId",
                        "title": "河畔晨跑",
                        "notes": "体感轻松",
                        "category": "有氧",
                        "tags": ["晨跑"],
                        "activity_date": "2026-10-13",
                        "timezone": "Asia/Shanghai",
                        "started_at": "2026-10-13T00:00:00Z",
                        "ended_at": "2026-10-13T00:30:00Z",
                        "distance_m": "5100.000",
                        "elapsed_seconds": "1800.000",
                        "timer_seconds": "1780.000",
                        "avg_heart_rate_bpm": 148,
                        "avg_pace_seconds_per_km": "352.941",
                        "temporal_quality": "complete",
                        "quality_summary": { "warnings": ["TIME_GAP"], "valid_point_count": 320 },
                        "metrics_version": "v2",
                        "visibility": "private",
                        "allow_shared_route": false,
                        "has_route": true,
                        "created_at": "2026-10-13T01:00:00Z"
                      }
                    ],
                    "total": 25,
                    "limit": 20,
                    "offset": 0
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": {
                          "type": "LineString",
                          "coordinates": [[121.4737, 31.2304], [121.4837, 31.2404]]
                        },
                        "properties": { "segment_index": 0, "point_count": 2 }
                      }
                    ],
                    "start": [121.4737, 31.2304],
                    "end": [121.4837, 31.2404]
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val list = api.getActivities(baseUrl, "tok-1", limit = 20, offset = 0, category = "有氧")
        assertEquals(25, list.total)
        assertTrue(list.hasMore)
        assertEquals(1, list.items.size)
        assertEquals("河畔晨跑", list.items.first().title)
        assertEquals(1780.0, list.items.first().primaryDurationSeconds!!, 0.001)
        assertEquals(listOf("TIME_GAP"), list.items.first().qualityWarnings)

        val route = api.getActivityRoute(baseUrl, "tok-1", activityId)
        assertFalse(route.isEmpty)
        assertEquals(1, route.segments.size)
        assertEquals(2, route.totalPointCount)
        assertEquals(121.4737, route.start!!.lon, 0.0001)
        assertEquals(31.2404, route.end!!.lat, 0.0001)
    }

    @Test
    fun getAllFootprintsHandlesPendingAndReadyHeatmapAndProvinces() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "status": "pending",
                    "generated_at": null,
                    "refreshing": true,
                    "refresh_failed": false,
                    "result": null
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "mode": "heatmap",
                    "date_from": "2026-01-01",
                    "date_to": "2027-01-01",
                    "activity_count": 2,
                    "visible_activity_count": 2,
                    "unsupported_segment_count": 0,
                    "grid_size_m": 100,
                    "grid_crs": "EPSG:3857",
                    "count_basis": "distinct_activity_per_cell",
                    "max_count": 4,
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": {
                          "type": "Polygon",
                          "coordinates": [[[121.47, 31.23], [121.48, 31.23], [121.48, 31.24], [121.47, 31.24], [121.47, 31.23]]]
                        },
                        "properties": { "i": 10, "j": 20, "count": 4 }
                      }
                    ]
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val pending = api.getAllFootprints(baseUrl, "tok-1", FootprintMode.TRACKS)
        assertEquals(AllFootprintStatus.PENDING, pending.status)
        assertNull(pending.result)

        val heatmap = api.getFootprints(baseUrl, "tok-1", "2026-01-01", "2027-01-01", FootprintMode.HEATMAP)
        assertEquals(FootprintMode.HEATMAP, heatmap.mode)
        assertEquals(1, heatmap.heatmapCells.size)
        assertEquals(4, heatmap.heatmapCells.first().count)
    }

    @Test
    fun maps401And429AndRejectsInvalidCoordinates() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')

        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"data":null,"error":{"code":"AUTH_REQUIRED","message":"请先登录"}}""",
            ),
        )
        val unauth = runCatching { api.getSummary(baseUrl, "expired") }.exceptionOrNull()
        assertTrue(unauth is CompanionApiException.Unauthorized)

        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "30")
                .setBody("""{"data":null,"error":{"code":"RATE_LIMITED","message":"请求过于频繁"}}"""),
        )
        val rateLimited = runCatching { api.getSummary(baseUrl, "tok") }.exceptionOrNull()
        assertTrue(rateLimited is CompanionApiException.RateLimited)
        assertTrue(rateLimited!!.message!!.contains("30"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": { "type": "Point", "coordinates": [999.0, 31.2] },
                        "properties": { "segment_index": 0, "point_count": 1 }
                      }
                    ],
                    "start": [999.0, 31.2],
                    "end": [999.0, 31.2]
                  }
                }
                """.trimIndent(),
            ),
        )
        val invalid = runCatching {
            api.getActivityRoute(baseUrl, "tok", "11111111-1111-4111-8111-111111111111")
        }.exceptionOrNull()
        assertTrue(invalid is CompanionApiException.InvalidResponse)
    }
}
