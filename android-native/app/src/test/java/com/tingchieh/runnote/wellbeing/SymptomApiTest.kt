package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/** Side effects (item 272 phase 2B): exact bodies, strict parsing, and the day's symptom list. */
class SymptomApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpMedicationApi
    private lateinit var wellbeing: OkHttpWellbeingApi
    private val day = LocalDate.parse("2026-12-03")
    private val doseId = "5f0c2d6e-1111-4c3a-8b2e-6f7a9d0c1b22"
    private val symptomId = "7a1d3e5f-2222-4b6c-9d8e-0f1a2b3c4d55"

    private val symptomJson = """
        {"id":"$symptomId","entry_date":"2026-12-03","dose_id":"$doseId","symptom":"头晕","severity":null,
         "onset_at":null,"duration_minutes":null,"affects_daily_life":null}
    """.trimIndent()

    private val detailedJson = """
        {"id":"$symptomId","entry_date":"2026-12-03","dose_id":null,"symptom":"困倦、嗜睡","severity":4,
         "onset_at":"2026-12-03T09:15:00+08:00","duration_minutes":90,"affects_daily_life":true}
    """.trimIndent()

    private val doseJson = """
        {"id":"$doseId","entry_date":"2026-12-03","medication_name":"合成药A","medication_id":null,"pills":1,
         "dose_amount":null,"dose_unit":null,"taken_at":"2026-12-03T00:30:00Z","regimen":"scheduled","note":null}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build()
        api = OkHttpMedicationApi(client)
        wellbeing = OkHttpWellbeingApi(client)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun url() = server.url("/").toString().trimEnd('/')

    private fun ok(data: String, status: Int = 200) =
        MockResponse().setResponseCode(status).setBody("""{"data":$data,"error":null,"meta":{"request_id":"r"}}""")

    private fun error(status: Int, code: String, message: String) =
        MockResponse().setResponseCode(status).setBody("""{"data":null,"error":{"code":"$code","message":"$message","details":[]}}""")

    private fun dayJson(symptoms: String, doses: String = "[$doseJson]") =
        """{"date":"2026-12-03","today":"2026-12-03","timezone":"Asia/Shanghai","entry":null,"doses":$doses,"symptoms":$symptoms}"""

    @Test
    fun createSendsExactlyTheSymptomFieldsWithNullsAndTheDose() = runTest {
        server.enqueue(ok(symptomJson, status = 201))

        val saved = api.createSymptom(url(), "token-a", SymptomPayload(day, doseId, "头晕"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/me/wellbeing/symptoms", request.path)
        assertEquals("Bearer token-a", request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(
            listOf("entry_date", "dose_id", "symptom", "severity", "onset_at", "duration_minutes", "affects_daily_life"),
            body.keys.toList(),
        )
        assertEquals(JsonPrimitive("2026-12-03"), body["entry_date"])
        assertEquals(JsonPrimitive(doseId), body["dose_id"])
        assertEquals(JsonPrimitive("头晕"), body["symptom"])
        listOf("severity", "onset_at", "duration_minutes", "affects_daily_life").forEach { assertEquals(JsonNull, body[it]) }
        assertEquals(Symptom(symptomId, day, doseId, "头晕", null, null, null, null), saved)
    }

    @Test
    fun aCreatedSymptomForAnotherDoseOrDayIsRejected() = runTest {
        listOf(
            symptomJson.replace("2026-12-03", "2026-12-02"),
            symptomJson.replace("\"dose_id\":\"$doseId\"", "\"dose_id\":null"),
        ).forEach { json ->
            server.enqueue(ok(json, status = 201))
            val failure = runCatching { api.createSymptom(url(), "t", SymptomPayload(day, doseId, "头晕")) }.exceptionOrNull()
            assertTrue(failure is CompanionApiException.InvalidResponse)
        }
    }

    @Test
    fun aMalformedDoseIdIsRefusedBeforeAnyRequest() = runTest {
        listOf("not-a-uuid", "../doses", "${doseId}x").forEach { bad ->
            val failure = runCatching { api.createSymptom(url(), "t", SymptomPayload(day, bad, "头晕")) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertTrue(runCatching { api.deleteSymptom(url(), "t", bad) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun deleteUsesTheCanonicalIdAndChecksTheAnswer() = runTest {
        server.enqueue(ok("""{"deleted":true}"""))
        api.deleteSymptom(url(), "t", symptomId)
        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/me/wellbeing/symptoms/$symptomId", request.path)
        assertEquals(0L, request.bodySize)

        server.enqueue(ok("""{"deleted":false}"""))
        assertTrue(runCatching { api.deleteSymptom(url(), "t", symptomId) }.exceptionOrNull() is CompanionApiException.InvalidResponse)

        server.enqueue(error(404, "RESOURCE_NOT_FOUND", "记录不存在"))
        assertTrue(runCatching { api.deleteSymptom(url(), "t", symptomId) }.exceptionOrNull() is CompanionApiException.NotFound)
    }

    @Test
    fun symptomNamesAreReadStrictly() = runTest {
        server.enqueue(ok("""[{"id":"$symptomId","name":"手抖","event_count":3},{"id":"$doseId","name":"困倦、嗜睡","event_count":0}]"""))

        val names = api.listSymptomNames(url(), "t")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/me/wellbeing/symptom-names", request.path)
        assertEquals(listOf(SymptomName(symptomId, "手抖", 3), SymptomName(doseId, "困倦、嗜睡", 0)), names)

        val broken = listOf(
            """[{"id":"x","name":"手抖","event_count":3}]""",
            """[{"id":"${symptomId.uppercase()}","name":"手抖","event_count":3}]""",
            """[{"id":"$symptomId","name":"","event_count":3}]""",
            """[{"id":"$symptomId","name":"${"长".repeat(41)}","event_count":3}]""",
            """[{"id":"$symptomId","name":"a\nb","event_count":3}]""",
            """[{"id":"$symptomId","name":"手抖","event_count":-1}]""",
            """[{"id":"$symptomId","name":"手抖"}]""",
            """{"items":[]}""",
        )
        broken.forEach { json ->
            server.enqueue(ok(json))
            assertTrue(json, runCatching { api.listSymptomNames(url(), "t") }.exceptionOrNull() is CompanionApiException.InvalidResponse)
        }
    }

    @Test
    fun fortyCodePointsIsTheLongestName() {
        val forty = "😀".repeat(40) // 80 UTF-16 units, 40 code points
        val parsed = OkHttpMedicationApi.parseSymptom(Json.parseToJsonElement(symptomJson.replace("头晕", forty)))
        assertEquals(forty, parsed.symptom)
        val failure = runCatching { OkHttpMedicationApi.parseSymptom(Json.parseToJsonElement(symptomJson.replace("头晕", "😀".repeat(41)))) }
        assertTrue(failure.exceptionOrNull() is CompanionApiException.InvalidResponse)
    }

    @Test
    fun theDayCarriesItsSymptomsWithEveryDetail() = runTest {
        server.enqueue(ok(dayJson("[$symptomJson,${detailedJson.replace(symptomId, "7a1d3e5f-2222-4b6c-9d8e-0f1a2b3c4d56")}]")))

        val result = wellbeing.getDay(url(), "t", day)

        assertEquals(2, result.symptoms.size)
        assertEquals(doseId, result.symptoms[0].doseId)
        val detailed = result.symptoms[1]
        assertNull(detailed.doseId)
        assertEquals(4, detailed.severity)
        assertEquals(OffsetDateTime.parse("2026-12-03T09:15:00+08:00"), detailed.onsetAt)
        assertEquals(90, detailed.durationMinutes)
        assertEquals(true, detailed.affectsDailyLife)
    }

    @Test
    fun aDayWithAnyBadSymptomIsRejectedWhole() = runTest {
        val broken = listOf(
            symptomJson.replace("2026-12-03", "2026-12-04"),
            symptomJson.replace("\"id\":\"$symptomId\"", "\"id\":\"not-a-uuid\""),
            symptomJson.replace("\"id\":\"$symptomId\"", "\"id\":\"${symptomId.uppercase()}\""),
            symptomJson.replace("\"dose_id\":\"$doseId\"", "\"dose_id\":\"dose-1\""),
            symptomJson.replace("\"头晕\"", "\"\""),
            symptomJson.replace("\"头晕\"", "\"头\\u0000晕\""),
            symptomJson.replace("\"头晕\"", "\"头\\n晕\""),
            symptomJson.replace("\"severity\":null", "\"severity\":11"),
            symptomJson.replace("\"severity\":null", "\"severity\":-1"),
            symptomJson.replace("\"severity\":null", "\"severity\":2.5"),
            symptomJson.replace("\"severity\":null", "\"severity\":\"3\""),
            symptomJson.replace("\"onset_at\":null", "\"onset_at\":\"2026-12-03T09:15:00\""),
            symptomJson.replace("\"onset_at\":null", "\"onset_at\":\"yesterday\""),
            symptomJson.replace("\"duration_minutes\":null", "\"duration_minutes\":0"),
            symptomJson.replace("\"duration_minutes\":null", "\"duration_minutes\":10081"),
            symptomJson.replace("\"affects_daily_life\":null", "\"affects_daily_life\":\"true\""),
            symptomJson.replace("\"affects_daily_life\":null", "\"affects_daily_life\":1"),
            symptomJson.replace(",\"affects_daily_life\":null", ""),
        )
        broken.forEach { json ->
            server.enqueue(ok(dayJson("[$json]")))
            val failure = runCatching { wellbeing.getDay(url(), "t", day) }.exceptionOrNull()
            assertTrue(json, failure is CompanionApiException.InvalidResponse)
        }
        server.enqueue(ok("""{"date":"2026-12-03","today":"2026-12-03","timezone":"UTC","entry":null,"doses":[]}"""))
        assertTrue(runCatching { wellbeing.getDay(url(), "t", day) }.exceptionOrNull() is CompanionApiException.InvalidResponse)
    }

    @Test
    fun theBoundsThemselvesAreAccepted() {
        val edges = symptomJson
            .replace("\"severity\":null", "\"severity\":10")
            .replace("\"duration_minutes\":null", "\"duration_minutes\":10080")
            .replace("\"onset_at\":null", "\"onset_at\":\"2026-12-03T01:00:00Z\"")
            .replace("\"affects_daily_life\":null", "\"affects_daily_life\":false")
        val parsed = OkHttpMedicationApi.parseSymptom(Json.parseToJsonElement(edges))
        assertEquals(10, parsed.severity)
        assertEquals(10080, parsed.durationMinutes)
        assertEquals(false, parsed.affectsDailyLife)
        val low = OkHttpMedicationApi.parseSymptom(
            Json.parseToJsonElement(symptomJson.replace("\"severity\":null", "\"severity\":0").replace("\"duration_minutes\":null", "\"duration_minutes\":1")),
        )
        assertEquals(0, low.severity)
        assertEquals(1, low.durationMinutes)
    }

    @Test
    fun serverErrorsKeepTheirKind() = runTest {
        server.enqueue(error(422, "SYMPTOM_DOSE_DAY", "副作用需记在对应服药的当天"))
        val validation = runCatching { api.createSymptom(url(), "t", SymptomPayload(day, doseId, "头晕")) }.exceptionOrNull()
        assertTrue(validation is CompanionApiException.Validation)
        assertEquals("副作用需记在对应服药的当天", validation!!.message)

        server.enqueue(error(401, "AUTH_REQUIRED", "登录已过期"))
        assertTrue(runCatching { api.listSymptomNames(url(), "t") }.exceptionOrNull() is CompanionApiException.Unauthorized)
    }
}
