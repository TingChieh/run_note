package com.tingchieh.runnote.healthsync

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.conflictCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class HealthSyncApiTest {

    private lateinit var server: MockWebServer
    private val api = OkHttpHealthSyncApi()
    private val day = LocalDate.parse("2026-12-03")
    private val id = "11111111-1111-4111-8111-111111111111"

    private val summaryJson = """
        {"id":"$id","summary_date":"2026-12-03","timezone":"Asia/Shanghai","steps":8432,"distance_m":"6123.500",
         "active_calories_kcal":313,"avg_heart_rate_bpm":72,"min_heart_rate_bpm":51,"max_heart_rate_bpm":158,
         "resting_heart_rate_bpm":54,"sleep_minutes":412,"sleep_awake_minutes":30,"sleep_awake_in_bed_minutes":8,
         "sleep_light_minutes":210,"sleep_deep_minutes":92,"sleep_rem_minutes":110,"hrv_rmssd_ms":"48.46",
         "oxygen_saturation_pct":"97.13","vo2_max_ml_kg_min":null,"weight_kg":null,"body_fat_pct":null,
         "updated_at":"2026-12-03T12:00:00Z"}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun url() = server.url("/").toString().trimEnd('/')

    private fun ok(data: String) = MockResponse().setResponseCode(200).setBody("""{"data":$data,"error":null}""")

    private fun error(status: Int, code: String) =
        MockResponse().setResponseCode(status).setBody("""{"data":null,"error":{"code":"$code","message":"服务器说明","details":[]}}""")

    @Test
    fun settingsAreReadAndPatched() = runTest {
        server.enqueue(ok("""{"enabled":false,"stored_days":0,"latest_date":null,"last_synced_at":null}"""))
        server.enqueue(ok("""{"enabled":true,"stored_days":3,"latest_date":"2026-12-02","last_synced_at":"2026-12-02T10:00:00Z"}"""))

        assertEquals(HealthSyncSettings(false, 0, null, null), api.getSettings(url(), "t"))
        val enabled = api.setEnabled(url(), "t", true)

        assertEquals(HealthSyncSettings(true, 3, "2026-12-02", "2026-12-02T10:00:00Z"), enabled)
        assertEquals("/api/v1/me/health-sync/settings", server.takeRequest().path)
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("Bearer t", patch.getHeader("Authorization"))
        assertEquals("""{"enabled":true}""", patch.body.readUtf8())
    }

    @Test
    fun uploadSendsExactlyOneDailyAggregate() = runTest {
        server.enqueue(ok("""{"synced_count":1,"created_count":1,"updated_count":0,"items":[$summaryJson]}"""))
        val aggregate = HealthDailyAggregate(date = day, timezone = "Asia/Shanghai", steps = 8432, sleepMinutes = 412)

        val result = api.uploadDay(url(), "t", aggregate)

        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/me/health-sync/days", request.path)
        val items = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["items"] as JsonArray
        assertEquals(1, items.size)
        val item = items.single() as JsonObject
        assertEquals(setOf("summary_date", "timezone", "steps", "sleep_minutes"), item.keys)
        assertEquals(JsonPrimitive(8432L), item["steps"])
        assertEquals(1, result.created)
        assertEquals(id, result.days.single().id)
    }

    @Test
    fun cloudDayIsFoundByDateAndDeletedByItsId() = runTest {
        server.enqueue(ok("""{"items":[$summaryJson],"total":1,"limit":1,"offset":0}"""))
        server.enqueue(ok("""{"items":[],"total":0,"limit":1,"offset":0}"""))
        server.enqueue(ok("""{"deleted":true}"""))
        server.enqueue(ok("""{"deleted":true,"deleted_count":4}"""))

        assertEquals(id, api.getDay(url(), "t", day)!!.id)
        assertNull(api.getDay(url(), "t", day))
        api.deleteDay(url(), "t", day, id)
        assertEquals(4, api.deleteAll(url(), "t", disable = true))

        assertEquals("/api/v1/me/health-sync/days?from=2026-12-03&to=2026-12-03&limit=1", server.takeRequest().path)
        server.takeRequest()
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals("/api/v1/me/health-sync/days/2026-12-03?expected_id=$id", delete.path)
        assertEquals("/api/v1/me/health-sync/days?disable=true", server.takeRequest().path)
    }

    @Test
    fun conflictCodesSurvive() = runTest {
        listOf("HEALTH_SYNC_DISABLED", "HEALTH_SYNC_TIMEZONE_CONFLICT", "HEALTH_SYNC_DAY_STALE").forEach { code ->
            server.enqueue(error(409, code))
            val failure = runCatching {
                api.uploadDay(url(), "t", HealthDailyAggregate(date = day, timezone = "UTC", steps = 1))
            }.exceptionOrNull() as CompanionApiException
            assertEquals(code, failure.conflictCode())
        }
    }

    @Test
    fun malformedSettingsAreRejected() {
        listOf(
            """{"enabled":"true","stored_days":0,"latest_date":null,"last_synced_at":null}""",
            """{"enabled":true,"stored_days":-1,"latest_date":null,"last_synced_at":null}""",
            """{"enabled":true,"stored_days":0,"latest_date":"soon","last_synced_at":null}""",
        ).forEach { json ->
            val failure = runCatching { OkHttpHealthSyncApi.parseSettings(Json.parseToJsonElement(json)) }.exceptionOrNull()
            assertTrue(json, failure is CompanionApiException.InvalidResponse)
        }
        assertFalse(runCatching { OkHttpHealthSyncApi.parseDay(Json.parseToJsonElement(summaryJson.replace(id, "not-a-uuid"))) }.isSuccess)
    }
}
