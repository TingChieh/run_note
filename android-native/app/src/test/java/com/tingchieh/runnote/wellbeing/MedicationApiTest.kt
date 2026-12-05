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
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

class MedicationApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpMedicationApi
    private lateinit var wellbeing: OkHttpWellbeingApi
    private val medId = "0b7b7c3e-6a1f-4d2c-9a65-8f1d2a7c0e11"
    private val doseId = "5f0c2d6e-1111-4c3a-8b2e-6f7a9d0c1b22"

    private val medJson = """
        {"id":"$medId","name":"合成药A","count_unit":"颗","pills_per_box":28,"strength_amount":12.5,"strength_unit":"mg",
         "default_pills":1.5,"regimen":"scheduled","side_effects":["头晕","恶心"],"dose_count":3,
         "last_taken_at":"2026-12-03T00:30:00Z",
         "stock":{"pills":40.5,"boxes":1,"loose_pills":12.5,"avg_daily_pills":1.5,"avg_days":7,"avg_total_pills":10.5,
                  "avg_from":"2026-11-26","avg_to":"2026-12-02","recent_days":[{"date":"2026-12-02","pills":1.5}],"days_left":27.0}}
    """.trimIndent()

    private val doseJson = """
        {"id":"$doseId","entry_date":"2026-12-03","medication_name":"合成药A","medication_id":"$medId","pills":1.5,
         "dose_amount":18.75,"dose_unit":"mg","taken_at":"2026-12-03T00:30:00Z","regimen":"scheduled","note":null}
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

    private fun body(): JsonObject = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject

    @Test
    fun listParsesStockPaceAndUsageWithBearerOnly() = runTest {
        server.enqueue(ok("[$medJson]"))

        val meds = api.listMedications(url(), "token-a")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/me/wellbeing/medications", request.path)
        assertEquals("Bearer token-a", request.getHeader("Authorization"))
        assertNull(request.getHeader("Cookie"))
        val med = meds.single()
        assertEquals("合成药A", med.name)
        assertEquals(28, med.pillsPerBox)
        assertEquals(0, BigDecimal("12.5").compareTo(med.strengthAmount))
        assertEquals(listOf("头晕", "恶心"), med.sideEffects)
        assertEquals(3, med.doseCount)
        assertEquals(OffsetDateTime.parse("2026-12-03T00:30:00Z"), med.lastTakenAt)
        val stock = med.stock!!
        assertEquals(1, stock.boxes)
        assertEquals(0, BigDecimal("27").compareTo(stock.daysLeft))
        assertEquals(LocalDate.parse("2026-12-02"), stock.recentDays.single().date)
        assertEquals("1 盒 12.5 颗（共 40.5 颗）", MedicationText.stock(med))
        assertEquals("按截至昨天近 7 天（11/26–12/2，共 10.5 颗）平均每天 1.5 颗，约可吃 27 天", MedicationText.supply(med, LocalDate.parse("2026-12-03")))
    }

    @Test
    fun malformedMedicationsAreRejectedWhole() = runTest {
        val broken = listOf(
            medJson.replace("\"scheduled\"", "\"daily\""),
            medJson.replace("\"strength_unit\":\"mg\"", "\"strength_unit\":null"),
            medJson.replace("\"pills_per_box\":28", "\"pills_per_box\":0"),
            medJson.replace("\"id\":\"$medId\"", "\"id\":\"not-a-uuid\""),
            medJson.replace("[\"头晕\",\"恶心\"]", (1..21).joinToString(",", "[", "]") { "\"s$it\"" }),
            medJson.replace("\"avg_days\":7", "\"avg_days\":8"),
            medJson.replace("\"default_pills\":1.5", "\"default_pills\":\"many\""),
        )
        broken.forEach { json ->
            server.enqueue(ok("[$json]"))
            try {
                api.listMedications(url(), "t")
                fail("expected an invalid response for $json")
            } catch (_: CompanionApiException.InvalidResponse) {
            }
        }
    }

    @Test
    fun aTinyPaceRoundedToZeroIsStillAValidList() = runTest {
        // The server decides the pace is active before rounding it to two decimals.
        server.enqueue(ok("[" + medJson.replace("\"avg_daily_pills\":1.5", "\"avg_daily_pills\":0.0") + "]"))
        val med = api.listMedications(url(), "t").single()
        assertEquals(0, med.stock!!.avgDailyPills!!.signum())
        server.enqueue(ok("[" + medJson.replace("\"avg_daily_pills\":1.5", "\"avg_daily_pills\":-0.5") + "]"))
        try {
            api.listMedications(url(), "t")
            fail("a negative pace is still invalid")
        } catch (_: CompanionApiException.InvalidResponse) {
        }
    }

    @Test
    fun createSendsEveryFieldOnce() = runTest {
        server.enqueue(ok(medJson, status = 201))
        val payload = MedicationPayload(
            name = "合成药A",
            countUnit = "颗",
            pillsPerBox = 28,
            strengthAmount = BigDecimal("12.5"),
            strengthUnit = "mg",
            defaultPills = BigDecimal("1.5"),
            regimen = Regimen.AS_NEEDED,
            sideEffects = listOf("头晕"),
        )

        api.createMedication(url(), "t", payload)

        val sent = body()
        assertEquals(
            setOf("name", "count_unit", "pills_per_box", "strength_amount", "strength_unit", "default_pills", "regimen", "side_effects"),
            sent.keys,
        )
        assertEquals("as_needed", (sent["regimen"] as JsonPrimitive).content)
        assertEquals("12.5", (sent["strength_amount"] as JsonPrimitive).content)
        assertFalse((sent["strength_amount"] as JsonPrimitive).isString)
    }

    @Test
    fun patchSendsOnlyChangedFieldsAndClearsWithNull() = runTest {
        server.enqueue(ok(medJson))

        api.updateMedication(url(), "t", medId, MedicationPatch(pillsPerBox = Change(null), strength = Change(null), regimen = Regimen.SCHEDULED))

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/me/wellbeing/medications/$medId", request.path)
        val sent = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("pills_per_box", "strength_amount", "strength_unit", "regimen"), sent.keys)
        assertEquals(JsonNull, sent["pills_per_box"])
        assertEquals(JsonNull, sent["strength_unit"])
    }

    @Test
    fun anEmptyPatchOrAForeignIdNeverLeavesTheDevice() = runTest {
        runCatching { api.updateMedication(url(), "t", medId, MedicationPatch()) }.onSuccess { fail("empty patch") }
        runCatching { api.deleteDose(url(), "t", "../../admin") }.onSuccess { fail("path id") }
        runCatching { api.deleteMedication(url(), "t", "1-1-1-1-1") }.onSuccess { fail("non-canonical id") }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun restockAndCountUseTheirRoutes() = runTest {
        server.enqueue(ok(medJson))
        server.enqueue(ok(medJson))

        api.changeStock(url(), "t", medId, StockAction.RESTOCK, StockPayload(2, BigDecimal("3.5")))
        val restock = server.takeRequest()
        assertEquals("/api/v1/me/wellbeing/medications/$medId/stock", restock.path)
        assertEquals("""{"boxes":2,"pills":3.5}""", restock.body.readUtf8())

        api.changeStock(url(), "t", medId, StockAction.COUNT, StockPayload(0, BigDecimal.ZERO))
        val count = server.takeRequest()
        assertEquals("/api/v1/me/wellbeing/medications/$medId/stock/count", count.path)
        assertEquals("""{"boxes":0,"pills":0}""", count.body.readUtf8())
    }

    @Test
    fun noBoxSizeAndDuplicateNamesKeepTheServerCodes() = runTest {
        server.enqueue(error(422, "NO_BOX_SIZE", "先在药物里填写“每盒几颗”，才能按盒数计算"))
        try {
            api.changeStock(url(), "t", medId, StockAction.RESTOCK, StockPayload(1, BigDecimal.ZERO))
            fail("expected 422")
        } catch (e: CompanionApiException.Validation) {
            assertEquals("NO_BOX_SIZE", e.code)
            assertTrue(e.message.contains("每盒几颗"))
        }
        server.enqueue(error(409, "MEDICATION_EXISTS", "已经有同名的药物（不区分大小写）"))
        try {
            api.createMedication(url(), "t", MedicationPayload("合成药a", "颗", null, null, null, null, Regimen.SCHEDULED, emptyList()))
            fail("expected 409")
        } catch (e: CompanionApiException) {
            assertEquals("MEDICATION_EXISTS", e.conflictCode())
        }
        server.enqueue(error(404, "RESOURCE_NOT_FOUND", "记录不存在"))
        try {
            api.deleteMedication(url(), "t", medId)
            fail("expected 404")
        } catch (e: CompanionApiException.NotFound) {
            assertEquals("记录不存在", e.message)
        }
        server.enqueue(error(401, "AUTH_REQUIRED", "登录已过期"))
        try {
            api.listMedications(url(), "t")
            fail("expected 401")
        } catch (_: CompanionApiException.Unauthorized) {
        }
    }

    @Test
    fun aPillDoseSendsPillsOnlyWithAnAwareTime() = runTest {
        server.enqueue(ok(doseJson, status = 201))
        val payload = DosePayload(
            medicationName = "合成药A",
            medicationId = medId,
            quantity = DoseQuantity.Pills(BigDecimal("1.5")),
            takenAt = OffsetDateTime.parse("2026-12-03T08:30:00+08:00"),
            regimen = Regimen.SCHEDULED,
            note = null,
        )

        val dose = api.createDose(url(), "t", payload)

        val sent = body()
        assertEquals(setOf("medication_name", "medication_id", "pills", "taken_at", "regimen", "note"), sent.keys)
        assertEquals("2026-12-03T08:30:00+08:00", (sent["taken_at"] as JsonPrimitive).content)
        assertEquals("1.5", (sent["pills"] as JsonPrimitive).content)
        assertEquals("1.5 颗（18.75 mg）", MedicationText.dose(dose, "颗"))
    }

    @Test
    fun anAmountDoseSendsAmountAndUnitOnly() = runTest {
        server.enqueue(ok(doseJson.replace("\"pills\":1.5", "\"pills\":null"), status = 201))
        val payload = DosePayload(
            medicationName = "合成药B",
            medicationId = null,
            quantity = DoseQuantity.Amount(BigDecimal("10"), "mg"),
            takenAt = OffsetDateTime.parse("2026-12-03T00:00:00Z"),
            regimen = Regimen.AS_NEEDED,
            note = "饭后",
        )

        api.createDose(url(), "t", payload)

        val sent = body()
        assertEquals(setOf("medication_name", "medication_id", "dose_amount", "dose_unit", "taken_at", "regimen", "note"), sent.keys)
        assertEquals(JsonNull, sent["medication_id"])
        assertEquals("2026-12-03T00:00:00Z", (sent["taken_at"] as JsonPrimitive).content)
    }

    @Test
    fun doseEditsSendOnlyTheChangedFields() = runTest {
        server.enqueue(ok(doseJson))

        api.updateDose(url(), "t", doseId, DosePatch(quantity = DoseQuantity.Pills(BigDecimal(2)), note = Change(null)))

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/me/wellbeing/doses/$doseId", request.path)
        assertEquals("""{"pills":2,"note":null}""", request.body.readUtf8())
    }

    @Test
    fun batchSendsDatesAndClockTimes() = runTest {
        server.enqueue(ok("""{"created":12,"skipped_existing":1,"skipped_future":1}""", status = 201))
        val payload = BatchDosePayload(medId, null, LocalDate.parse("2026-11-27"), LocalDate.parse("2026-12-03"), listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), null)

        val result = api.batchDoses(url(), "t", payload)

        val request = server.takeRequest()
        assertEquals("/api/v1/me/wellbeing/doses/batch", request.path)
        assertEquals(
            """{"medication_id":"$medId","pills":null,"start_date":"2026-11-27","end_date":"2026-12-03","times":["08:00","20:00"],"note":null}""",
            request.body.readUtf8(),
        )
        assertEquals(BatchDoseResult(12, 1, 1), result)
    }

    @Test
    fun deletesExpectTheDeletedFlag() = runTest {
        server.enqueue(ok("""{"deleted":true}"""))
        api.deleteDose(url(), "t", doseId)
        assertEquals("DELETE", server.takeRequest().method)

        server.enqueue(ok("""{"deleted":false}"""))
        try {
            api.deleteMedication(url(), "t", medId)
            fail("expected invalid response")
        } catch (_: CompanionApiException.InvalidResponse) {
        }
    }

    @Test
    fun theDayCarriesItsDosesInTimeOrder() = runTest {
        val later = doseJson.replace(doseId, "6f0c2d6e-1111-4c3a-8b2e-6f7a9d0c1b23").replace("00:30:00Z", "12:00:00Z")
        server.enqueue(ok("""{"date":"2026-12-03","today":"2026-12-03","timezone":"Asia/Shanghai","entry":null,"doses":[$later,$doseJson],"symptoms":[]}"""))

        val day = wellbeing.getDay(url(), "t", LocalDate.parse("2026-12-03"))

        assertEquals(listOf(doseId, "6f0c2d6e-1111-4c3a-8b2e-6f7a9d0c1b23"), day.doses.map { it.id })
    }

    @Test
    fun aDoseFromAnotherDayMakesTheDayInvalid() = runTest {
        val other = doseJson.replace("\"entry_date\":\"2026-12-03\"", "\"entry_date\":\"2026-12-02\"")
        server.enqueue(ok("""{"date":"2026-12-03","today":"2026-12-03","timezone":"UTC","entry":null,"doses":[$other],"symptoms":[]}"""))
        try {
            wellbeing.getDay(url(), "t", LocalDate.parse("2026-12-03"))
            fail("expected invalid response")
        } catch (_: CompanionApiException.InvalidResponse) {
        }
    }

    @Test
    fun aTimeoutIsANetworkErrorNotADataLoss() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        try {
            api.listMedications(url(), "t")
            fail("expected a network error")
        } catch (e: CompanionApiException.NetworkError) {
            assertTrue(e.message.contains("超时") || e.message.contains("连接"))
        }
    }
}
