package com.tingchieh.runnote.data

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.auth.MobileAuthApi
import com.tingchieh.runnote.auth.MobileAuthData
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.cache.accountKeyOf
import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.healthsync.HealthSyncApi
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.healthsync.HealthSyncUploadResult
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.wellbeing.BatchDosePayload
import com.tingchieh.runnote.wellbeing.BatchDoseResult
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DosePatch
import com.tingchieh.runnote.wellbeing.DosePayload
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationApi
import com.tingchieh.runnote.wellbeing.MedicationPatch
import com.tingchieh.runnote.wellbeing.MedicationPayload
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockPayload
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomName
import com.tingchieh.runnote.wellbeing.SymptomPayload
import com.tingchieh.runnote.wellbeing.WellbeingApi
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.ReportCoverage
import com.tingchieh.runnote.wellbeing.ReportSleepStat
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Wellbeing and health-sync calls use the Bearer session, refresh once on 401, and check the account. */
class OwnerHealthAuthTest {

    private class MemoryTokenStore(var stored: StoredAuthSession?) : TokenStore {
        override fun readSession() = stored
        override fun saveSession(session: StoredAuthSession) {
            stored = session
        }
        override fun clearSession() {
            stored = null
        }
        override fun readLastServerUrl(): String? = null
        override fun saveLastServerUrl(serverUrl: String) = Unit
    }

    private class RotatingAuthApi(private val user: StoredAuthSession) : MobileAuthApi {
        var refreshCalls = 0
        override suspend fun login(serverUrl: String, email: String, password: String, deviceLabel: String, clientVersion: String): MobileAuthData =
            error("unused")
        override suspend fun refresh(serverUrl: String, refreshToken: String, clientVersion: String?): MobileAuthData {
            refreshCalls++
            return MobileAuthData(
                accessToken = "access-fresh",
                accessExpiresAt = "2099-01-01T00:00:00Z",
                refreshToken = "refresh-fresh",
                refreshExpiresAt = "2099-01-01T00:00:00Z",
                user = user.user,
            )
        }
        override suspend fun logout(serverUrl: String, accessToken: String, revokeAllDevices: Boolean) = Unit
    }

    private class RecordingWellbeingApi : WellbeingApi {
        val tokens = mutableListOf<String>()
        override suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): WellbeingDay {
            tokens += accessToken
            if (accessToken != "access-fresh") throw CompanionApiException.Unauthorized()
            return WellbeingDay(day, day, "UTC", null)
        }
        override suspend fun putEntry(serverUrl: String, accessToken: String, day: LocalDate, payload: WellbeingPayload, base: WellbeingBase?): WellbeingEntry {
            tokens += accessToken
            error("unused")
        }
        override suspend fun deleteEntry(serverUrl: String, accessToken: String, day: LocalDate) {
            tokens += accessToken
        }
        override suspend fun getTrends(serverUrl: String, accessToken: String, days: Int): WellbeingTrends {
            tokens += accessToken
            if (accessToken != "access-fresh") throw CompanionApiException.Unauthorized()
            val end = LocalDate.parse("2026-12-03")
            return WellbeingTrends(days, end.minusDays((days - 1).toLong()), end, "UTC", 0, emptyList(), emptyList())
        }
        override suspend fun getReport(serverUrl: String, accessToken: String, start: LocalDate, end: LocalDate): WellbeingReport {
            tokens += accessToken
            if (accessToken != "access-fresh") throw CompanionApiException.Unauthorized()
            val span = WellbeingReportMath.spanDays(start, end).toInt()
            return WellbeingReport(
                start = start,
                end = end,
                timezone = "UTC",
                generatedOn = end,
                coverage = ReportCoverage(span, 0, span, emptyList(), emptyMap()),
                series = emptyList(),
                ratings = emptyList(),
                weekly = emptyList(),
                sleep = ReportSleepStat(0, null, null, null, 0, null, 0, null),
                medications = emptyList(),
                doses = emptyList(),
                symptoms = emptyList(),
                symptomEvents = emptyList(),
                notes = emptyList(),
            )
        }
        override suspend fun downloadReportCsv(
            serverUrl: String,
            accessToken: String,
            start: LocalDate,
            end: LocalDate,
            kind: WellbeingCsvKind,
        ): WellbeingCsvExport {
            tokens += accessToken
            if (accessToken != "access-fresh") throw CompanionApiException.Unauthorized()
            return WellbeingCsvExport(
                kind = kind,
                start = start,
                end = end,
                suggestedFilename = WellbeingReportMath.sanitizeCsvFilename(kind, start, end),
                bytes = "header\n".toByteArray(),
            )
        }
    }

    private class RecordingHealthSyncApi : HealthSyncApi {
        val calls = mutableListOf<String>()
        override suspend fun getSettings(serverUrl: String, accessToken: String): HealthSyncSettings {
            calls += "settings"
            return HealthSyncSettings(false, 0, null, null)
        }
        override suspend fun setEnabled(serverUrl: String, accessToken: String, enabled: Boolean): HealthSyncSettings = error("unused")
        override suspend fun getDay(serverUrl: String, accessToken: String, day: LocalDate): CloudHealthDay? = error("unused")
        override suspend fun uploadDay(serverUrl: String, accessToken: String, aggregate: HealthDailyAggregate): HealthSyncUploadResult {
            calls += "upload"
            error("unused")
        }
        override suspend fun deleteDay(serverUrl: String, accessToken: String, day: LocalDate, expectedId: String) = error("unused")
        override suspend fun deleteAll(serverUrl: String, accessToken: String, disable: Boolean): Int = error("unused")
    }

    private class RecordingMedicationApi : MedicationApi {
        val calls = mutableListOf<String>()
        private fun record(name: String, token: String) {
            calls += "$name:$token"
            if (token != "access-fresh") throw CompanionApiException.Unauthorized()
        }
        override suspend fun listMedications(serverUrl: String, accessToken: String): List<Medication> {
            record("list", accessToken)
            return emptyList()
        }
        override suspend fun createMedication(serverUrl: String, accessToken: String, payload: MedicationPayload): Medication = error("unused")
        override suspend fun updateMedication(serverUrl: String, accessToken: String, id: String, patch: MedicationPatch): Medication = error("unused")
        override suspend fun deleteMedication(serverUrl: String, accessToken: String, id: String) = record("delete", accessToken)
        override suspend fun changeStock(serverUrl: String, accessToken: String, id: String, action: StockAction, payload: StockPayload): Medication =
            error("unused")
        override suspend fun createDose(serverUrl: String, accessToken: String, payload: DosePayload): Dose = error("unused")
        override suspend fun batchDoses(serverUrl: String, accessToken: String, payload: BatchDosePayload): BatchDoseResult = error("unused")
        override suspend fun updateDose(serverUrl: String, accessToken: String, id: String, patch: DosePatch): Dose = error("unused")
        override suspend fun deleteDose(serverUrl: String, accessToken: String, id: String) = record("delete_dose", accessToken)
        override suspend fun listSymptomNames(serverUrl: String, accessToken: String): List<SymptomName> {
            record("names", accessToken)
            return emptyList()
        }
        override suspend fun createSymptom(serverUrl: String, accessToken: String, payload: SymptomPayload): Symptom {
            record("symptom", accessToken)
            return Symptom("0b7b7c3e-6a1f-4d2c-9a65-8f1d2a7c0e12", payload.entryDate, payload.doseId, payload.symptom, null, null, null, null)
        }
        override suspend fun deleteSymptom(serverUrl: String, accessToken: String, id: String) = record("delete_symptom", accessToken)
    }

    private val unusedReads = object : CompanionApi {
        override suspend fun getSummary(serverUrl: String, accessToken: String, dateFrom: String?, dateTo: String?) = error("unused")
        override suspend fun getTrends(serverUrl: String, accessToken: String, dateFrom: String, dateTo: String, period: String) = error("unused")
        override suspend fun getCalendar(serverUrl: String, accessToken: String, year: Int) = error("unused")
        override suspend fun getStreaks(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun getGoals(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun getActivities(serverUrl: String, accessToken: String, limit: Int, offset: Int, category: String?, activityMonth: String?) = error("unused")
        override suspend fun getActivityCategories(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun getActivityDetail(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun getActivityRoute(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun updateActivity(serverUrl: String, accessToken: String, activityId: String, payload: ActivityUpdatePayload) = error("unused")
        override suspend fun deleteActivity(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun getActivityShoe(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun bindActivityShoe(serverUrl: String, accessToken: String, activityId: String, shoeId: String?) = error("unused")
        override suspend fun putGoal(serverUrl: String, accessToken: String, period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(serverUrl: String, accessToken: String, status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(serverUrl: String, accessToken: String, shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(serverUrl: String, accessToken: String, draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(serverUrl: String, accessToken: String, shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(serverUrl: String, accessToken: String, shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(serverUrl: String, accessToken: String, limit: Int, offset: Int) = error("unused")
        override suspend fun getFootprints(serverUrl: String, accessToken: String, dateFrom: String, dateTo: String, mode: FootprintMode) = error("unused")
        override suspend fun getAllFootprints(serverUrl: String, accessToken: String, mode: FootprintMode) = error("unused")
        override suspend fun getFootprintProvinces(serverUrl: String, accessToken: String, year: Int?) = error("unused")
        override suspend fun getProfile(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun updateProfile(serverUrl: String, accessToken: String, displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(serverUrl: String, accessToken: String, bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun changeUsername(serverUrl: String, accessToken: String, username: String) = error("unused")
        override suspend fun changePassword(serverUrl: String, accessToken: String, currentPassword: String, newPassword: String) = error("unused")
    }

    private fun repository(
        signedIn: StoredAuthSession,
        auth: RotatingAuthApi,
        wellbeing: WellbeingApi,
        healthSync: HealthSyncApi,
        medications: MedicationApi = RecordingMedicationApi(),
    ) = AuthorizedCompanionRepository(
        api = unusedReads,
        authRepository = MobileAuthRepository(auth, MemoryTokenStore(signedIn), "Test", "2.7.4", allowDebugLoopbackHttp = false),
        wellbeingApi = wellbeing,
        healthSyncApi = healthSync,
        medicationApi = medications,
    )

    @Test
    fun medicationCallsRefreshOnceOn401() = runTest {
        val a = session("user-a", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val medications = RecordingMedicationApi()
        val repo = repository(a, auth, RecordingWellbeingApi(), RecordingHealthSyncApi(), medications)

        repo.listMedications(accountKeyOf(a))

        assertEquals(1, auth.refreshCalls)
        assertEquals(listOf("list:access-expired", "list:access-fresh"), medications.calls)
    }

    @Test
    fun symptomCallsRefreshOnceOn401() = runTest {
        val a = session("user-a", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val medications = RecordingMedicationApi()
        val repo = repository(a, auth, RecordingWellbeingApi(), RecordingHealthSyncApi(), medications)
        val doseId = "0b7b7c3e-6a1f-4d2c-9a65-8f1d2a7c0e11"

        val saved = repo.createSymptom(accountKeyOf(a), SymptomPayload(LocalDate.parse("2026-12-03"), doseId, "头晕"))
        repo.deleteSymptom(accountKeyOf(a), saved.id)
        repo.listSymptomNames(accountKeyOf(a))

        assertEquals(1, auth.refreshCalls)
        assertEquals(
            listOf("symptom:access-expired", "symptom:access-fresh", "delete_symptom:access-fresh", "names:access-fresh"),
            medications.calls,
        )
    }

    @Test
    fun anotherAccountsMedicationRequestIsRefusedBeforeAnythingIsSent() = runTest {
        val a = session("user-a")
        val b = session("user-b")
        val sameUserOtherServer = session("user-a", server = "https://other.example.test")
        val medications = RecordingMedicationApi()
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(b, RotatingAuthApi(b), wellbeing, RecordingHealthSyncApi(), medications)
        val id = "0b7b7c3e-6a1f-4d2c-9a65-8f1d2a7c0e11"

        listOf(accountKeyOf(a), accountKeyOf(sameUserOtherServer)).forEach { key ->
            expectMismatch { repo.listMedications(key) }
            expectMismatch { repo.deleteMedication(key, id) }
            expectMismatch { repo.deleteDose(key, id) }
            expectMismatch { repo.changeStock(key, id, StockAction.COUNT, StockPayload(0, BigDecimal.ZERO)) }
            expectMismatch { repo.getDoseDay(key, LocalDate.parse("2026-12-03")) }
            expectMismatch { repo.listSymptomNames(key) }
            expectMismatch { repo.createSymptom(key, SymptomPayload(LocalDate.parse("2026-12-03"), id, "头晕")) }
            expectMismatch { repo.deleteSymptom(key, id) }
        }
        assertTrue(medications.calls.isEmpty())
        assertTrue(wellbeing.tokens.isEmpty())
    }

    @Test
    fun refreshesOnceOn401() = runTest {
        val a = session("user-a", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(a, auth, wellbeing, RecordingHealthSyncApi())

        repo.getWellbeingDay(accountKeyOf(a), LocalDate.parse("2026-12-03"))

        assertEquals(1, auth.refreshCalls)
        assertEquals(listOf("access-expired", "access-fresh"), wellbeing.tokens)
    }

    @Test
    fun trendsCallsRefreshOnceOn401() = runTest {
        val a = session("user-a", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(a, auth, wellbeing, RecordingHealthSyncApi())

        val trends = repo.getWellbeingTrends(accountKeyOf(a), 7)

        assertEquals(7, trends.days)
        assertEquals(1, auth.refreshCalls)
        assertEquals(listOf("access-expired", "access-fresh"), wellbeing.tokens)
    }

    @Test
    fun anotherAccountsTrendsRequestIsRefusedBeforeAnythingIsSent() = runTest {
        val a = session("user-a")
        val b = session("user-b")
        val sameUserOtherServer = session("user-a", server = "https://other.example.test")
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(b, RotatingAuthApi(b), wellbeing, RecordingHealthSyncApi())

        listOf(accountKeyOf(a), accountKeyOf(sameUserOtherServer)).forEach { key ->
            expectMismatch { repo.getWellbeingTrends(key, 7) }
        }
        assertTrue(wellbeing.tokens.isEmpty())
    }

    @Test
    fun reportAndCsvCallsRefreshOnceOn401() = runTest {
        val a = session("user-a", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(a, auth, wellbeing, RecordingHealthSyncApi())
        val start = LocalDate.parse("2026-11-27")
        val end = LocalDate.parse("2026-12-03")

        val report = repo.getWellbeingReport(accountKeyOf(a), start, end)
        val csv = repo.downloadWellbeingReportCsv(accountKeyOf(a), start, end, WellbeingCsvKind.ENTRIES)

        assertEquals(start, report.start)
        assertEquals(WellbeingCsvKind.ENTRIES, csv.kind)
        assertEquals(1, auth.refreshCalls)
        assertEquals(listOf("access-expired", "access-fresh", "access-fresh"), wellbeing.tokens)
    }

    @Test
    fun anotherAccountsReportAndCsvRequestsAreRefusedBeforeAnythingIsSent() = runTest {
        val a = session("user-a")
        val b = session("user-b")
        val sameUserOtherServer = session("user-a", server = "https://other.example.test")
        val wellbeing = RecordingWellbeingApi()
        val repo = repository(b, RotatingAuthApi(b), wellbeing, RecordingHealthSyncApi())
        val start = LocalDate.parse("2026-11-27")
        val end = LocalDate.parse("2026-12-03")

        listOf(accountKeyOf(a), accountKeyOf(sameUserOtherServer)).forEach { key ->
            expectMismatch { repo.getWellbeingReport(key, start, end) }
            expectMismatch { repo.downloadWellbeingReportCsv(key, start, end, WellbeingCsvKind.DOSES) }
        }
        assertTrue(wellbeing.tokens.isEmpty())
    }

    @Test
    fun anotherAccountsRequestIsRefusedBeforeAnythingIsSent() = runTest {
        val a = session("user-a")
        val b = session("user-b")
        val sameUserOtherServer = session("user-a", server = "https://other.example.test")
        val wellbeing = RecordingWellbeingApi()
        val healthSync = RecordingHealthSyncApi()
        val repo = repository(b, RotatingAuthApi(b), wellbeing, healthSync)

        listOf(accountKeyOf(a), accountKeyOf(sameUserOtherServer)).forEach { key ->
            expectMismatch { repo.deleteWellbeingEntry(key, LocalDate.parse("2026-12-03")) }
            expectMismatch { repo.uploadHealthDay(key, HealthDailyAggregate(LocalDate.parse("2026-12-03"), "UTC", steps = 1)) }
            expectMismatch { repo.getHealthSyncSettings(key) }
        }
        assertTrue(wellbeing.tokens.isEmpty())
        assertTrue(healthSync.calls.isEmpty())

        repo.getHealthSyncSettings(accountKeyOf(b))
        assertEquals(listOf("settings"), healthSync.calls)
    }

    private suspend fun expectMismatch(block: suspend () -> Unit) {
        try {
            block()
            fail("expected an account mismatch")
        } catch (_: OwnerAccountMismatchException) {
        }
    }
}
