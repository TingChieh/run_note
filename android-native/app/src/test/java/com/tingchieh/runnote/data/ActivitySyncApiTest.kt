package com.tingchieh.runnote.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActivitySyncApiTest {

    private lateinit var server: MockWebServer
    private val api = OkHttpCompanionApi()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val item = """
        {
          "id": "11111111-1111-4111-8111-111111111111",
          "title": "合成晨跑", "notes": "", "category": "有氧", "tags": [],
          "activity_date": "2026-10-13", "timezone": "Asia/Shanghai",
          "started_at": null, "ended_at": null,
          "distance_m": "5100.000", "elapsed_seconds": "1800.000", "avg_pace_seconds_per_km": "352.941",
          "temporal_quality": "complete", "quality_summary": {"warnings": []},
          "metrics_version": "v2", "visibility": "private", "allow_shared_route": false,
          "has_route": true, "created_at": "2026-10-13T01:00:00Z",
          "updated_at": "2026-11-02T08:00:00.123456Z"
        }
    """.trimIndent()

    @Test
    fun sendsTheIncrementalQueryAndParsesThePage() = runTest {
        server.enqueue(
            MockResponse().setHeader("ETag", "W/\"v42\"").setBody(
                """
                {"data": {
                  "data_version": 42, "unchanged": false, "server_time": "2026-11-02T08:00:01+00:00",
                  "total_count": 7, "items": [$item], "next_cursor": "abc_-", "has_more": true,
                  "active_ids": ["11111111-1111-4111-8111-111111111111"], "full_resync_required": false
                }, "error": null, "meta": {"request_id": "r"}}
                """.trimIndent(),
            ),
        )
        val page = api.getActivitySync(
            serverUrl = server.url("/").toString().trimEnd('/'),
            accessToken = "tok",
            limit = 100,
            sinceVersion = 41,
            updatedSince = "2026-11-01T00:00:00Z",
        )
        val request = server.takeRequest()
        assertEquals(
            "/api/v1/activities/sync?limit=100&since_version=41&updated_since=2026-11-01T00%3A00%3A00Z",
            request.path,
        )
        assertEquals("Bearer tok", request.getHeader("Authorization"))
        assertEquals(42L, page.dataVersion)
        assertEquals("abc_-", page.nextCursor)
        assertTrue(page.hasMore)
        assertEquals("合成晨跑", page.items.single().item.title)
        assertEquals("2026-11-02T08:00:00.123456Z", page.items.single().updatedAt)
        assertEquals(listOf("11111111-1111-4111-8111-111111111111"), page.activeIds)
    }

    @Test
    fun unchangedPageHasNoItemsAndNullActiveIds() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"data": {"data_version": 3, "unchanged": true, "server_time": "2026-11-02T08:00:01Z",
                "total_count": 2, "items": [], "next_cursor": null, "has_more": false,
                "active_ids": null, "full_resync_required": false}}""",
            ),
        )
        val page = api.getActivitySync(server.url("/").toString().trimEnd('/'), "tok", 100, sinceVersion = 3)
        assertTrue(page.unchanged)
        assertNull(page.activeIds)
    }

    @Test
    fun malformedPagesAreRejected() = runTest {
        val bad = listOf(
            """{"data_version": -1, "unchanged": false, "server_time": "2026-11-02T08:00:01Z", "total_count": 0, "items": [], "has_more": false, "full_resync_required": false}""",
            """{"data_version": 1, "unchanged": false, "server_time": "yesterday", "total_count": 0, "items": [], "has_more": false, "full_resync_required": false}""",
            """{"data_version": 1, "unchanged": false, "server_time": "2026-11-02T08:00:01Z", "total_count": 0, "items": [], "has_more": false, "active_ids": ["not-a-uuid"], "full_resync_required": false}""",
        )
        for (body in bad) {
            server.enqueue(MockResponse().setBody("""{"data": $body}"""))
            val result = runCatching { api.getActivitySync(server.url("/").toString().trimEnd('/'), "tok", 100) }
            assertTrue(body, result.exceptionOrNull() is CompanionApiException.InvalidResponse)
        }
    }
}
