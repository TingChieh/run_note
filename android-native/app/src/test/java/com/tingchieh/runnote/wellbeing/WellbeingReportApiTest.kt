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
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** MockWebServer contract tests for `GET /api/v1/me/wellbeing/report` and `/report.csv`. */
class WellbeingReportApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpWellbeingApi

    private val start = LocalDate.parse("2026-11-27")
    private val end = LocalDate.parse("2026-12-03")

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
        sleepHours: String? = null,
        sleepQuality: Int? = null,
        sleepWakeups: Int? = null,
        doseCount: Int = 0,
        symptomCount: Int = 0,
    ): String = """
        {"date":"$date","mood":$mood,"anxiety":$anxiety,"energy":null,"focus":null,
         "functioning":null,"sleep_hours":$sleepHours,"sleep_quality":$sleepQuality,
         "sleep_wakeups":$sleepWakeups,"dose_count":$doseCount,"symptom_count":$symptomCount,
         "symptom_max_severity":null}
    """.trimIndent()

    private fun sampleReportJson(
        s: LocalDate = start,
        e: LocalDate = end,
        timezone: String = "Asia/Shanghai",
        ratingsOverride: String? = null,
        sleepOverride: String? = null,
        medsOverride: String? = null,
        dosesOverride: String? = null,
        symptomsOverride: String? = null,
        eventsOverride: String? = null,
        notesOverride: String? = null,
    ): String {
        val days = WellbeingReportMath.spanDays(s, e).toInt()
        val series = (0 until days).joinToString(",") { offset ->
            val d = s.plusDays(offset.toLong())
            when (offset) {
                0 -> dayJson(d, mood = 7, anxiety = 3, sleepHours = "7.50", sleepQuality = 8, sleepWakeups = 1, doseCount = 2, symptomCount = 1)
                days - 1 -> dayJson(d, mood = 5, anxiety = null, sleepHours = null, sleepQuality = null, sleepWakeups = null, doseCount = 1, symptomCount = 0)
                else -> dayJson(d)
            }
        }
        val missing = (1 until days - 1).joinToString(",") { "\"${s.plusDays(it.toLong())}\"" }
        val ratings = ratingsOverride ?: """
            [
              {"key":"mood","answered_days":2,"mean":6.0,"min":5,"max":7,"first":7,"last":5},
              {"key":"anxiety","answered_days":1,"mean":3.0,"min":3,"max":3,"first":3,"last":3},
              {"key":"energy","answered_days":0,"mean":null,"min":null,"max":null,"first":null,"last":null},
              {"key":"focus","answered_days":0,"mean":null,"min":null,"max":null,"first":null,"last":null},
              {"key":"functioning","answered_days":0,"mean":null,"min":null,"max":null,"first":null,"last":null},
              {"key":"sleep_quality","answered_days":1,"mean":8.0,"min":8,"max":8,"first":8,"last":8}
            ]
        """.trimIndent()
        val sleep = sleepOverride ?: """
            {"answered_days":1,"mean_hours":7.5,"min_hours":7.5,"max_hours":7.5,
             "quality_answered_days":1,"mean_quality":8.0,"wakeups_answered_days":1,"mean_wakeups":1.0}
        """.trimIndent()
        val dose1Id = "11111111-1111-4111-8111-111111111111"
        val meds = medsOverride ?: """
            [{
              "name":"药物A","dose_count":3,"scheduled_count":2,"as_needed_count":1,"total_pills":4.5,
              "first_taken_at":"${s}T08:00:00+08:00","last_taken_at":"${e}T20:00:00+08:00",
              "timeline":[
                {"date":"$s","taken_at":"${s}T08:00:00+08:00","pills":1.0,"dose_amount":10.0,"dose_unit":"mg","kind":"first_in_range"},
                {"date":"$e","taken_at":"${e}T20:00:00+08:00","pills":2.0,"dose_amount":20.0,"dose_unit":"mg","kind":"changed"}
              ]
            }]
        """.trimIndent()
        val doses = dosesOverride ?: """
            [{
              "id":"$dose1Id","entry_date":"$s","medication_name":"药物A",
              "medication_id":"22222222-2222-4222-8222-222222222222",
              "pills":1.0,"dose_amount":10.0,"dose_unit":"mg",
              "taken_at":"${s}T08:00:00+08:00","regimen":"scheduled","note":"饭后"
            }]
        """.trimIndent()
        val symptoms = symptomsOverride ?: """
            [{"symptom":"头晕","count":1,"days":1,"avg_severity":4.0,"max_severity":4,"affects_daily_life_count":1}]
        """.trimIndent()
        val events = eventsOverride ?: """
            [{
              "id":"33333333-3333-4333-8333-333333333333","entry_date":"$s","dose_id":"$dose1Id",
              "symptom":"头晕","severity":4,"onset_at":"${s}T09:30:00+08:00",
              "duration_minutes":30,"affects_daily_life":true,
              "preceding_dose":{"medication_name":"药物A","minutes_before":90}
            }]
        """.trimIndent()
        val notes = notesOverride ?: """[{"date":"$s","note":"入睡较慢"}]"""
        return """
            {
              "start":"$s","end":"$e","timezone":"$timezone","generated_on":"$e",
              "coverage":{
                "days_in_range":$days,"days_with_entry":2,"days_without_entry":${days - 2},
                "missing_dates":[$missing],
                "unanswered":{"mood":0,"anxiety":1,"energy":2,"focus":2,"functioning":2,"sleep_hours":1,"sleep_quality":1,"sleep_wakeups":1}
              },
              "series":[$series],
              "ratings":$ratings,
              "weekly":[{"week_start":"2026-11-23","entries":1,"mood_mean":7.0,"anxiety_mean":3.0}],
              "sleep":$sleep,
              "medications":$meds,
              "doses":$doses,
              "symptoms":$symptoms,
              "symptom_events":$events,
              "notes":$notes
            }
        """.trimIndent()
    }

    @Test
    fun fetchesReportWithExactFromToAndBearerAuthOnly() = runTest {
        server.enqueue(ok(sampleReportJson()))
        val report = api.getReport(url(), "token-123", start, end)
        val req = server.takeRequest()

        assertEquals("GET", req.method)
        assertEquals("/api/v1/me/wellbeing/report?from=2026-11-27&to=2026-12-03", req.path)
        assertEquals("Bearer token-123", req.getHeader("Authorization"))
        assertNull(req.getHeader("X-CSRF-Token"))
        assertNull(req.getHeader("Cookie"))

        assertEquals(start, report.start)
        assertEquals(end, report.end)
        assertEquals("Asia/Shanghai", report.timezone)
        assertEquals(7, report.coverage.daysInRange)
        assertEquals(2, report.coverage.daysWithEntry)
        assertEquals(7, report.series.size)
        assertEquals(6, report.ratings.size)
        assertNull(report.ratingStat(WellbeingRating.ENERGY)?.mean)
        assertEquals(7.5, report.sleep.meanHours!!, 0.001)
        assertEquals(1, report.medications.size)
        assertEquals(2, report.medications[0].timeline.size)
        assertEquals(1, report.doses.size)
        assertEquals(1, report.symptomEvents.size)
        assertEquals("药物A", report.symptomEvents[0].precedingDose?.medicationName)
        assertEquals(90, report.symptomEvents[0].precedingDose?.minutesBefore)
        assertEquals("入睡较慢", report.notes[0].note)
    }

    @Test
    fun rejectsInvertedOrOverlongRangesBeforeSendingRequest() = runTest {
        try {
            api.getReport(url(), "t", end, start)
            fail("expected failure for start > end")
        } catch (_: IllegalArgumentException) {
        }
        try {
            api.getReport(url(), "t", LocalDate.parse("2025-01-01"), LocalDate.parse("2026-01-02"))
            fail("expected failure for > 366 days")
        } catch (_: IllegalArgumentException) {
        }
        try {
            api.downloadReportCsv(url(), "t", end, start, WellbeingCsvKind.ENTRIES)
            fail("expected failure for CSV start > end")
        } catch (_: IllegalArgumentException) {
        }
        try {
            api.downloadReportCsv(url(), "t", LocalDate.parse("2025-01-01"), LocalDate.parse("2026-01-02"), WellbeingCsvKind.ENTRIES)
            fail("expected failure for CSV > 366 days")
        } catch (_: IllegalArgumentException) {
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun rejectsMalformedOrInconsistentReportResponsesStrictly() = runTest {
        val valid = sampleReportJson()
        val badPayloads = listOf(
            // wrong start / end
            valid.replace("\"start\":\"2026-11-27\"", "\"start\":\"2026-11-26\""),
            valid.replace("\"end\":\"2026-12-03\"", "\"end\":\"2026-12-02\""),
            // invalid date
            valid.replace("\"generated_on\":\"2026-12-03\"", "\"generated_on\":\"2026-02-30\""),
            // missing root key
            valid.replace(Regex(""""notes":\[.*?\]"""), "\"extra\":[]"),
            // non-consecutive series
            valid.replace("\"date\":\"2026-11-28\"", "\"date\":\"2026-11-29\""),
            // invalid rating key
            valid.replace("\"key\":\"mood\"", "\"key\":\"sadness\""),
            // null mean when answered_days > 0
            valid.replace("\"mean\":6.0", "\"mean\":null"),
            // non-finite / string / out-of-range rating mean
            valid.replace("\"mean\":6.0", "\"mean\":\"6.0\""),
            valid.replace("\"mean\":6.0", "\"mean\":10.5"),
            // invalid sleep hours > 24
            valid.replace("\"mean_hours\":7.5", "\"mean_hours\":24.5"),
            // invalid timeline kind
            valid.replace("\"kind\":\"changed\"", "\"kind\":\"unknown\""),
            // invalid severity (>10)
            valid.replace("\"severity\":4", "\"severity\":11"),
            // invalid onset time without timezone offset
            valid.replace("\"onset_at\":\"2026-11-27T09:30:00+08:00\"", "\"onset_at\":\"2026-11-27T09:30:00\""),
            // negative minutes_before
            valid.replace("\"minutes_before\":90", "\"minutes_before\":-1"),
            // missing preceding_dose key on symptom event
            valid.replace(Regex(""",\s*"preceding_dose":\s*\{[^}]*\}"""), "").also {
                assertTrue(it != valid)
            },
            // non-zero total_pills string coercion
            valid.replace("\"total_pills\":4.5", "\"total_pills\":\"4.5\""),
            // null note in notes array
            valid.replace("\"note\":\"入睡较慢\"", "\"note\":null"),
        )

        badPayloads.forEachIndexed { idx, json ->
            server.enqueue(ok(json))
            val ex = runCatching { api.getReport(url(), "t", start, end) }.exceptionOrNull()
            assertTrue("case #$idx should throw InvalidResponse but got $ex", ex is CompanionApiException.InvalidResponse)
        }
    }

    @Test
    fun downloadsCsvWithExactParamsBearerOnlyAndChecksMimeAndSize() = runTest {
        val csvBody = "\uFEFF日期,开心程度\r\n2026-11-27,7\r\n"
        WellbeingCsvKind.entries.forEach { kind ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/csv; charset=utf-8")
                    .setHeader("Content-Disposition", "attachment; filename=\"wellbeing-${kind.wire}-${start}_$end.csv\"")
                    .setBody(csvBody),
            )
            val export = api.downloadReportCsv(url(), "token-${kind.wire}", start, end, kind)
            val req = server.takeRequest()
            assertEquals("GET", req.method)
            assertEquals("/api/v1/me/wellbeing/report.csv?from=$start&to=$end&kind=${kind.wire}", req.path)
            assertEquals("Bearer token-${kind.wire}", req.getHeader("Authorization"))
            assertNull(req.getHeader("X-CSRF-Token"))
            assertNull(req.getHeader("Cookie"))
            assertEquals("wellbeing-${kind.wire}-${start}_$end.csv", export.suggestedFilename)
            assertEquals(csvBody, export.bytes.toString(Charsets.UTF_8))
        }

        // Rejects non-CSV MIME type
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>not csv</html>"),
        )
        val mimeErr = runCatching {
            api.downloadReportCsv(url(), "t", start, end, WellbeingCsvKind.ENTRIES)
        }.exceptionOrNull()
        assertTrue(mimeErr is CompanionApiException.InvalidResponse)

        // Rejects empty body
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/csv; charset=utf-8")
                .setBody(""),
        )
        val emptyErr = runCatching {
            api.downloadReportCsv(url(), "t", start, end, WellbeingCsvKind.ENTRIES)
        }.exceptionOrNull()
        assertTrue(emptyErr is CompanionApiException.InvalidResponse)
    }

    @Test
    fun maps401_404_422AndTimeoutsForReportAndCsv() = runTest {
        server.enqueue(error(401, "AUTH_REQUIRED", "请先登录"))
        server.enqueue(error(404, "RESOURCE_NOT_FOUND", "资源不存在"))
        server.enqueue(error(422, "RANGE_TOO_LARGE", "日期范围最多 366 天"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertTrue(runCatching { api.getReport(url(), "t", start, end) }.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertTrue(runCatching { api.getReport(url(), "t", start, end) }.exceptionOrNull() is CompanionApiException.NotFound)
        assertTrue(runCatching { api.getReport(url(), "t", start, end) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.getReport(url(), "t", start, end) }.exceptionOrNull() is CompanionApiException.NetworkError)

        server.enqueue(error(401, "AUTH_REQUIRED", "请先登录"))
        server.enqueue(error(422, "INVALID_RANGE", "日期无效"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertTrue(runCatching { api.downloadReportCsv(url(), "t", start, end, WellbeingCsvKind.DOSES) }.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertTrue(runCatching { api.downloadReportCsv(url(), "t", start, end, WellbeingCsvKind.DOSES) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.downloadReportCsv(url(), "t", start, end, WellbeingCsvKind.DOSES) }.exceptionOrNull() is CompanionApiException.NetworkError)
    }
}
