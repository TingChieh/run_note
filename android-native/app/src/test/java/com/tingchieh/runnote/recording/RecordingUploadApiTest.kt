package com.tingchieh.runnote.recording

import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class RecordingUploadApiTest {

    private lateinit var server: MockWebServer
    private val api = OkHttpRecordingUploadApi()
    private val key = "00000001-0000-4000-8000-000000000000"
    private val owner = "11111111-1111-4111-8111-111111111111"
    private val gpx = "<?xml version=\"1.0\"?><gpx version=\"1.1\"><trk><trkseg/></trk></gpx>\n"

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun upload() = api.uploadGpx(
        serverUrl = server.url("/").toString().trimEnd('/'),
        accessToken = "tok-synthetic",
        expectedOwnerId = owner,
        request = RecordingUploadRequest(key, "Asia/Shanghai", gpx),
    )

    private fun created(code: Int = 201) = MockResponse().setResponseCode(code).setBody(
        """
        {"data": {"activity": {"id": "22222222-2222-4222-8222-222222222222", "title": "跑步 · 2026-12-03",
          "distance_m": "5012.400", "elapsed_seconds": "1830.000"},
          "import_id": "33333333-3333-4333-8333-333333333333", "warnings": [], "point_count": 2,
          "segment_count": 1, "metrics_version": "v2"}, "error": null, "meta": {"request_id": "r"}}
        """.trimIndent(),
    )

    private fun error(code: Int, errorCode: String, details: String = "[]", retryAfter: String? = null) =
        MockResponse().setResponseCode(code).apply { retryAfter?.let { setHeader("Retry-After", it) } }.setBody(
            """{"data": null, "error": {"code": "$errorCode", "message": "服务端说明", "details": $details}, "meta": {"request_id": "r"}}""",
        )

    @Test
    fun postsTheExistingGpxImportContractWithBearerAndIdempotencyKey() = runTest {
        server.enqueue(created())
        val result = upload()
        assertEquals("22222222-2222-4222-8222-222222222222", result.activityId)
        assertEquals(5_012.4, result.distanceM!!, 0.0)
        assertEquals(1_830.0, result.elapsedSeconds!!, 0.0)
        assertFalse(result.replayed)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/gpx-imports", request.path)
        assertEquals("Bearer tok-synthetic", request.getHeader("Authorization"))
        assertEquals(key, request.getHeader("Idempotency-Key"))
        assertEquals(null, request.getHeader("X-CSRF-Token"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("name=\"file\"; filename=\"runnote-recording-$key.gpx\""))
        assertTrue(body.contains("Content-Type: application/gpx+xml"))
        assertTrue(body.contains(gpx))
        assertTrue(body.contains("name=\"time_mode\"\r\nContent-Length: 8\r\n\r\nabsolute"))
        assertTrue(body.contains("name=\"timezone\"\r\nContent-Length: 13\r\n\r\nAsia/Shanghai"))
        assertTrue(body.contains("name=\"expected_owner_id\"\r\nContent-Length: 36\r\n\r\n$owner"))
        assertFalse("the server titles the activity", body.contains("name=\"title\""))
    }

    @Test
    fun anIdempotentReplayIsA200() = runTest {
        server.enqueue(created(200))
        assertTrue(upload().replayed)
    }

    @Test
    fun errorsMapToRetryDecisions() = runTest {
        suspend fun failure(response: MockResponse): Exception {
            server.enqueue(response)
            try {
                upload()
            } catch (ex: Exception) {
                return ex
            }
            fail("expected a failure")
            error("unreachable")
        }
        assertTrue(failure(error(401, "AUTH_REQUIRED")) is CompanionApiException.Unauthorized)
        assertTrue(failure(error(409, "ACCOUNT_MISMATCH")) is RecordingUploadException.AccountMismatch)
        val dup = failure(
            error(409, "GPX_DUPLICATE", """[{"existing_activity_id": "44444444-4444-4444-8444-444444444444", "duplicate_kind": "canonical"}]"""),
        )
        assertEquals("44444444-4444-4444-8444-444444444444", (dup as RecordingUploadException.Duplicate).existingActivityId)
        assertTrue(failure(error(409, "IDEMPOTENCY_CONFLICT")) is RecordingUploadException.Rejected)
        assertTrue(failure(error(413, "GPX_TOO_LARGE")) is RecordingUploadException.Rejected)
        assertTrue(failure(error(422, "GPX_NO_VALID_POINTS")) is RecordingUploadException.Rejected)
        val limited = failure(error(429, "IMPORT_BUSY", retryAfter = "1"))
        assertEquals(1, (limited as RecordingUploadException.RateLimited).retryAfterSeconds)
        assertEquals(503, (failure(error(503, "DEPENDENCY_UNAVAILABLE")) as RecordingUploadException.Server).statusCode)
        assertTrue(failure(MockResponse().setBody("not json")) is RecordingUploadException.InvalidResponse)
    }

    @Test
    fun anUnreachableServerIsANetworkFailure() = runTest {
        server.shutdown()
        try {
            upload()
            fail("expected a network failure")
        } catch (_: RecordingUploadException.Network) {
        }
    }
}
