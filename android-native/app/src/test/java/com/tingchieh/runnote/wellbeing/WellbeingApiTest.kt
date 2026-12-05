package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.conflictCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class WellbeingApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpWellbeingApi
    private val day = LocalDate.parse("2026-12-03")

    private val entryJson = """
        {"entry_date":"2026-12-03","mood":7,"anxiety":2,"energy":null,"focus":5,"functioning":8,
         "sleep_hours":7.5,"sleep_quality":6,"sleep_wakeups":1,"note":"合成备注","updated_at":"2026-12-03T10:00:00.123456Z"}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = OkHttpWellbeingApi(OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun url() = server.url("/").toString().trimEnd('/')

    private fun ok(data: String) = MockResponse().setResponseCode(200).setBody("""{"data":$data,"error":null,"meta":{"request_id":"r"}}""")

    private fun error(status: Int, code: String, message: String) =
        MockResponse().setResponseCode(status).setBody("""{"data":null,"error":{"code":"$code","message":"$message","details":[]}}""")

    @Test
    fun getDayParsesTheEntryAndSendsOnlyBearerAuth() = runTest {
        server.enqueue(ok("""{"date":"2026-12-03","today":"2026-12-03","timezone":"Asia/Shanghai","entry":$entryJson,"doses":[],"symptoms":[]}"""))

        val result = api.getDay(url(), "token-a", day)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/me/wellbeing/days/2026-12-03", request.path)
        assertEquals("Bearer token-a", request.getHeader("Authorization"))
        assertNull("bearer sessions need no CSRF token", request.getHeader("X-CSRF-Token"))
        assertNull(request.getHeader("Cookie"))
        val entry = result.entry!!
        assertEquals(mapOf(WellbeingRating.MOOD to 7, WellbeingRating.ANXIETY to 2, WellbeingRating.FOCUS to 5, WellbeingRating.FUNCTIONING to 8, WellbeingRating.SLEEP_QUALITY to 6), entry.ratings)
        assertEquals(0, BigDecimal("7.5").compareTo(entry.sleepHours))
        assertEquals(1, entry.sleepWakeups)
        assertEquals("2026-12-03T10:00:00.123456Z", entry.updatedAt)
    }

    @Test
    fun emptyDayHasNoEntry() = runTest {
        server.enqueue(ok("""{"date":"2026-12-03","today":"2026-12-04","timezone":"UTC","entry":null,"doses":[],"symptoms":[]}"""))
        assertNull(api.getDay(url(), "t", day).entry)
    }

    @Test
    fun putSendsTheFullReplacementWithWriteGuard() = runTest {
        server.enqueue(ok(entryJson))
        val payload = WellbeingPayload(
            ratings = mapOf(WellbeingRating.MOOD to 7),
            sleepHours = BigDecimal("7.5"),
            sleepWakeups = 0,
            note = "合成备注",
        )

        api.putEntry(url(), "t", day, payload, WellbeingBase.Version("2026-12-03T09:00:00.5Z"))

        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/me/wellbeing/days/2026-12-03/entry", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(
            setOf("mood", "anxiety", "energy", "focus", "functioning", "sleep_quality", "sleep_hours", "sleep_wakeups", "note", "based_on"),
            body.keys,
        )
        assertEquals(JsonPrimitive(7), body["mood"])
        assertEquals(JsonNull, body["anxiety"])
        assertEquals("7.5", (body["sleep_hours"] as JsonPrimitive).content)
        assertFalse((body["sleep_hours"] as JsonPrimitive).isString)
        assertEquals(JsonPrimitive(0), body["sleep_wakeups"])
        assertEquals(JsonPrimitive("2026-12-03T09:00:00.5Z"), body["based_on"])
    }

    @Test
    fun writeGuardDistinguishesEmptyDayFromExplicitOverwrite() {
        val payload = WellbeingPayload(emptyMap(), null, null, "x")
        val empty: JsonObject = OkHttpWellbeingApi.encodeEntry(payload, WellbeingBase.EmptyDay)
        assertEquals(JsonNull, empty["based_on"])
        val overwrite = OkHttpWellbeingApi.encodeEntry(payload, null)
        assertFalse("overwrite omits based_on entirely", "based_on" in overwrite)
    }

    @Test
    fun responsesOutsideServerBoundsAreRejected() {
        val bad = listOf(
            entryJson.replace("\"mood\":7", "\"mood\":11"),
            entryJson.replace("\"mood\":7", "\"mood\":\"7\""),
            entryJson.replace("\"sleep_hours\":7.5", "\"sleep_hours\":25"),
            entryJson.replace("\"sleep_wakeups\":1", "\"sleep_wakeups\":11"),
            entryJson.replace("\"entry_date\":\"2026-12-03\"", "\"entry_date\":\"2026-12-02\""),
            entryJson.replace("\"updated_at\":\"2026-12-03T10:00:00.123456Z\"", "\"updated_at\":\"yesterday\""),
            entryJson.replace("\"note\":\"合成备注\"", "\"note\":\"${"字".repeat(2001)}\""),
        )
        bad.forEach { json ->
            try {
                OkHttpWellbeingApi.parseEntry(Json.parseToJsonElement(json), day)
                fail("accepted: ${json.take(80)}")
            } catch (_: CompanionApiException.InvalidResponse) {
            }
        }
    }

    @Test
    fun errorsKeepServerCodesForConflictValidationAndAuth() = runTest {
        server.enqueue(error(409, "ENTRY_CHANGED", "这一天的记录已在其他位置更新，请刷新后再保存"))
        server.enqueue(error(422, "FUTURE_DATE", "不能记录未来的日期"))
        server.enqueue(error(401, "AUTH_REQUIRED", "请先登录"))
        server.enqueue(error(404, "RESOURCE_NOT_FOUND", "资源不存在"))
        val payload = WellbeingPayload(emptyMap(), null, null, "x")

        val conflict = runCatching { api.putEntry(url(), "t", day, payload, WellbeingBase.EmptyDay) }.exceptionOrNull()
        assertEquals("ENTRY_CHANGED", (conflict as CompanionApiException).conflictCode())
        val invalid = runCatching { api.putEntry(url(), "t", day, payload, WellbeingBase.EmptyDay) }.exceptionOrNull()
        assertTrue(invalid is CompanionApiException.Validation)
        assertEquals("不能记录未来的日期", invalid!!.message)
        assertTrue(runCatching { api.getDay(url(), "t", day) }.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertTrue(runCatching { api.deleteEntry(url(), "t", day) }.exceptionOrNull() is CompanionApiException.NotFound)
    }

    @Test
    fun timeoutAndDisconnectAreNetworkErrorsInChinese() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val timeout = runCatching { api.getDay(url(), "t", day) }.exceptionOrNull()
        assertTrue(timeout is CompanionApiException.NetworkError)
        assertTrue(timeout!!.message!!.contains("超时"))

        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertTrue(runCatching { api.getDay(url(), "t", day) }.exceptionOrNull() is CompanionApiException.NetworkError)
    }

    @Test
    fun deleteRequiresTheDeletedFlag() = runTest {
        server.enqueue(ok("""{"deleted":true}"""))
        api.deleteEntry(url(), "t", day)
        assertEquals("DELETE", server.takeRequest().method)

        server.enqueue(ok("""{"deleted":false}"""))
        assertTrue(runCatching { api.deleteEntry(url(), "t", day) }.exceptionOrNull() is CompanionApiException.InvalidResponse)
    }
}
