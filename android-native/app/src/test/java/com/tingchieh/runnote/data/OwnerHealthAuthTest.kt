package com.tingchieh.runnote.data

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
import com.tingchieh.runnote.wellbeing.WellbeingApi
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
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

    private val unusedReads = object : CompanionApi {
        override suspend fun getSummary(serverUrl: String, accessToken: String, dateFrom: String?, dateTo: String?) = error("unused")
        override suspend fun getTrends(serverUrl: String, accessToken: String, dateFrom: String, dateTo: String, period: String) = error("unused")
        override suspend fun getActivities(serverUrl: String, accessToken: String, limit: Int, offset: Int, category: String?) = error("unused")
        override suspend fun getActivityCategories(serverUrl: String, accessToken: String) = error("unused")
        override suspend fun getActivityDetail(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun getActivityRoute(serverUrl: String, accessToken: String, activityId: String) = error("unused")
        override suspend fun getFootprints(serverUrl: String, accessToken: String, dateFrom: String, dateTo: String, mode: FootprintMode) = error("unused")
        override suspend fun getAllFootprints(serverUrl: String, accessToken: String, mode: FootprintMode) = error("unused")
        override suspend fun getFootprintProvinces(serverUrl: String, accessToken: String, year: Int?) = error("unused")
    }

    private fun repository(signedIn: StoredAuthSession, auth: RotatingAuthApi, wellbeing: WellbeingApi, healthSync: HealthSyncApi) =
        AuthorizedCompanionRepository(
            api = unusedReads,
            authRepository = MobileAuthRepository(auth, MemoryTokenStore(signedIn), "Test", "2.7.4", allowDebugLoopbackHttp = false),
            wellbeingApi = wellbeing,
            healthSyncApi = healthSync,
        )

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
