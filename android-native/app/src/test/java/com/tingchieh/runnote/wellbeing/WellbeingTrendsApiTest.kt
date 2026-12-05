package com.tingchieh.runnote.wellbeing

import com.tingchieh.runnote.data.CompanionApiException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** MockWebServer contract tests for `GET /api/v1/me/wellbeing/trends?days=7|14|30`. */
class WellbeingTrendsApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpWellbeingApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = OkHttpWellbeingApi(OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun url() = server.url("/").toString().trimEnd('/')

    private fun ok(data: String) =
        MockResponse().setResponseCode(200).setBody("""{"data":$data,"error":null,"meta":{"request_id":"r"}}""")

    private fun error(status: Int, code: String, message: String) =
        MockResponse().setResponseCode(status).setBody("""{"data":null,"error":{"code":"$code","message":"$message","details":[]}}""")

    private fun dayJson(
        date: LocalDate,
        mood: Int? = null,
        anxiety: Int? = null,
        energy: Int? = null,
        focus: Int? = null,
        functioning: Int? = null,
        sleepHours: String? = null,
        sleepQuality: Int? = null,
        sleepWakeups: Int? = null,
        doseCount: Int = 0,
        symptomCount: Int = 0,
        symptomMaxSeverity: Int? = null,
    ): String = """
        {"date":"$date","mood":$mood,"anxiety":$anxiety,"energy":$energy,"focus":$focus,
         "functioning":$functioning,"sleep_hours":$sleepHours,"sleep_quality":$sleepQuality,
         "sleep_wakeups":$sleepWakeups,"dose_count":$doseCount,"symptom_count":$symptomCount,
         "symptom_max_severity":$symptomMaxSeverity}
    """.trimIndent()

    private fun trendsJson(
        days: Int = 7,
        end: LocalDate = LocalDate.parse("2026-12-03"),
        recordedDays: Int = 2,
        timezone: String = "Asia/Shanghai",
        symptoms: String = """[{"symptom":"头晕","count":2,"days":1,"avg_severity":3.5,"max_severity":4,"affects_daily_life_count":1}]""",
        seriesOverride: String? = null,
    ): String {
        val start = end.minusDays((days - 1).toLong())
        val series = seriesOverride ?: (0 until days).joinToString(",") { offset ->
            val d = start.plusDays(offset.toLong())
            if (offset == 0) {
                dayJson(d, mood = 7, anxiety = 2, energy = 6, focus = 8, functioning = 7, sleepHours = "7.25", sleepQuality = 8, sleepWakeups = 0, doseCount = 1, symptomCount = 2, symptomMaxSeverity = 4)
            } else if (offset == days - 1) {
                dayJson(d, mood = 8, anxiety = null, energy = 7, focus = null, functioning = 8, sleepHours = "8.0", sleepQuality = 7, sleepWakeups = 2, doseCount = 2, symptomCount = 0, symptomMaxSeverity = null)
            } else {
                dayJson(d)
            }
        }
        return """
            {"days":$days,"start":"$start","end":"$end","timezone":"$timezone","recorded_days":$recordedDays,
             "series":[$series],"symptoms":$symptoms}
        """.trimIndent()
    }

    @Test
    fun fetches7_14And30DaysWithBearerAuthOnly() = runTest {
        listOf(7, 14, 30).forEach { days ->
            server.enqueue(ok(trendsJson(days = days)))
            val result = api.getTrends(url(), "token-$days", days)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/me/wellbeing/trends?days=$days", request.path)
            assertEquals("Bearer token-$days", request.getHeader("Authorization"))
            assertNull(request.getHeader("X-CSRF-Token"))
            assertNull(request.getHeader("Cookie"))
            assertEquals(days, result.days)
            assertEquals(days, result.series.size)
            assertEquals(LocalDate.parse("2026-12-03"), result.end)
            assertEquals(LocalDate.parse("2026-12-03").minusDays((days - 1).toLong()), result.start)
        }
    }

    @Test
    fun rejectsInvalidRangesBeforeSendingAnyRequest() = runTest {
        listOf(0, -1, 1, 6, 8, 15, 29, 31, 90, 365).forEach { bad ->
            try {
                api.getTrends(url(), "token-a", bad)
                fail("accepted days=$bad")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun parsesAllFieldsAndSymptomStatsStrictly() = runTest {
        val stat = """
            [{"symptom":"${"😀".repeat(40)}","count":3,"days":2,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0},
             {"symptom":"恶心","count":1,"days":1,"avg_severity":0,"max_severity":10,"affects_daily_life_count":1}]
        """.trimIndent()
        server.enqueue(ok(trendsJson(days = 7, symptoms = stat)))

        val parsed = api.getTrends(url(), "t", 7)

        assertEquals(2, parsed.recordedDays)
        assertEquals("Asia/Shanghai", parsed.timezone)
        val first = parsed.series.first()
        assertEquals(7, first.rating(WellbeingRating.MOOD))
        assertEquals(0, BigDecimal("7.25").compareTo(first.sleepHours))
        assertEquals(0, first.sleepWakeups)
        assertEquals(1, first.doseCount)
        assertEquals(2, first.symptomCount)
        assertEquals(4, first.symptomMaxSeverity)

        val middle = parsed.series[1]
        assertNull(middle.rating(WellbeingRating.MOOD))
        assertNull(middle.sleepHours)
        assertNull(middle.sleepWakeups)

        assertEquals(2, parsed.symptoms.size)
        assertEquals("😀".repeat(40), parsed.symptoms[0].symptom)
        assertNull(parsed.symptoms[0].avgSeverity)
        assertEquals(0.0, parsed.symptoms[1].avgSeverity!!, 0.0001)
        assertEquals(10, parsed.symptoms[1].maxSeverity)
    }

    @Test
    fun rejectsMalformedOrOutOfBoundsResponses() = runTest {
        val start = LocalDate.parse("2026-11-27")
        val seven = (0 until 7).map { start.plusDays(it.toLong()) }
        val nonConsecutive = seven.mapIndexed { idx, d ->
            dayJson(if (idx == 3) d.plusDays(1) else d)
        }.joinToString(",")
        val sixDays = seven.take(6).joinToString(",") { dayJson(it) }
        val eightDays = (seven + LocalDate.parse("2026-12-04")).joinToString(",") { dayJson(it) }

        val badPayloads = listOf(
            // wrong days / string days
            trendsJson(days = 7).replace("\"days\":7", "\"days\":14"),
            trendsJson(days = 7).replace("\"days\":7", "\"days\":\"7\""),
            // start + days - 1 != end
            trendsJson(days = 7).replace("\"start\":\"2026-11-27\"", "\"start\":\"2026-11-26\""),
            // blank timezone
            trendsJson(days = 7, timezone = "   "),
            // bad recorded_days
            trendsJson(days = 7, recordedDays = -1),
            trendsJson(days = 7, recordedDays = 8),
            // series gaps / extra / non-consecutive
            trendsJson(days = 7, seriesOverride = sixDays),
            trendsJson(days = 7, seriesOverride = eightDays),
            trendsJson(days = 7, seriesOverride = nonConsecutive),
            // rating boundaries and types
            trendsJson(days = 7).replace("\"mood\":7", "\"mood\":11"),
            trendsJson(days = 7).replace("\"mood\":7", "\"mood\":-1"),
            trendsJson(days = 7).replace("\"mood\":7", "\"mood\":\"7\""),
            trendsJson(days = 7).replace("\"anxiety\":2", "\"anxiety\":2.5"),
            // sleep_hours boundaries and > 2 decimals
            trendsJson(days = 7).replace("\"sleep_hours\":7.25", "\"sleep_hours\":24.01"),
            trendsJson(days = 7).replace("\"sleep_hours\":7.25", "\"sleep_hours\":-0.1"),
            trendsJson(days = 7).replace("\"sleep_hours\":7.25", "\"sleep_hours\":7.125"),
            // sleep_wakeups boundaries
            trendsJson(days = 7).replace("\"sleep_wakeups\":0", "\"sleep_wakeups\":11"),
            trendsJson(days = 7).replace("\"sleep_wakeups\":0", "\"sleep_wakeups\":-1"),
            // dose_count / symptom_count / severity boundaries
            trendsJson(days = 7).replace("\"dose_count\":1", "\"dose_count\":-1"),
            trendsJson(days = 7).replace("\"symptom_count\":2", "\"symptom_count\":-1"),
            trendsJson(days = 7).replace("\"symptom_max_severity\":4", "\"symptom_max_severity\":11"),
            // symptom stats validation
            trendsJson(days = 7, symptoms = """[{"symptom":"","count":1,"days":1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"${"长".repeat(41)}","count":1,"days":1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"a\nb","count":1,"days":1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":-1,"days":1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":1,"days":-1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":1,"days":1,"avg_severity":"3.5","max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":1,"days":1,"avg_severity":10.5,"max_severity":null,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":1,"days":1,"avg_severity":null,"max_severity":11,"affects_daily_life_count":0}]"""),
            trendsJson(days = 7, symptoms = """[{"symptom":"头晕","count":1,"days":1,"avg_severity":null,"max_severity":null,"affects_daily_life_count":-1}]"""),
            // missing required key
            trendsJson(days = 7).replace(",\n         \"symptom_max_severity\":4", "")
                .replace("\"symptom_max_severity\":4", "")
                .let { trendsJson(days = 7).replace(",\"symptom_max_severity\":4", "") },
        )

        // Ensure the missing-key fixture actually removes the key even with whitespace before it.
        val missingKeyFixture = trendsJson(days = 7).replace(Regex(""",\s*"symptom_max_severity":4"""), "")
        assertTrue(missingKeyFixture != trendsJson(days = 7))
        val allBad = badPayloads.dropLast(1) + listOf(missingKeyFixture)

        allBad.forEachIndexed { idx, json ->
            server.enqueue(ok(json))
            val ex = runCatching { api.getTrends(url(), "t", 7) }.exceptionOrNull()
            assertTrue("case #$idx should reject: ${json.take(120)}", ex is CompanionApiException.InvalidResponse)
        }
    }

    @Test
    fun maps401_404AndTimeouts() = runTest {
        server.enqueue(error(401, "AUTH_REQUIRED", "请先登录"))
        server.enqueue(error(404, "RESOURCE_NOT_FOUND", "资源不存在"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertTrue(runCatching { api.getTrends(url(), "t", 7) }.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertTrue(runCatching { api.getTrends(url(), "t", 7) }.exceptionOrNull() is CompanionApiException.NotFound)
        assertTrue(runCatching { api.getTrends(url(), "t", 7) }.exceptionOrNull() is CompanionApiException.NetworkError)
    }
}
