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
import com.tingchieh.runnote.recording.RecordingUploadApi
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.testing.session
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The recording upload goes through the same Bearer session, refresh and account checks as reads. */
class RecordingUploadAuthTest {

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

    private class RecordingApi : RecordingUploadApi {
        val calls = mutableListOf<Triple<String, String, String>>()
        override suspend fun uploadGpx(serverUrl: String, accessToken: String, expectedOwnerId: String, request: RecordingUploadRequest): RecordingUploadResult {
            calls += Triple(accessToken, expectedOwnerId, request.idempotencyKey)
            if (accessToken != "access-fresh") throw CompanionApiException.Unauthorized()
            return RecordingUploadResult("22222222-2222-4222-8222-222222222222", 1.0, 1.0, false)
        }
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

    private val request = RecordingUploadRequest("00000001-0000-4000-8000-000000000000", "Asia/Shanghai", "<gpx/>")

    @Test
    fun refreshesOnceOn401AndSendsTheSignedInUserAsExpectedOwner() = runTest {
        val a = session("11111111-1111-4111-8111-111111111111", access = "access-expired")
        val auth = RotatingAuthApi(a)
        val uploads = RecordingApi()
        val repo = AuthorizedCompanionRepository(
            api = unusedReads,
            authRepository = MobileAuthRepository(auth, MemoryTokenStore(a), "Test", "2.7.3", allowDebugLoopbackHttp = false),
            uploadApi = uploads,
        )
        val result = repo.uploadRecording(accountKeyOf(a), request)
        assertEquals("22222222-2222-4222-8222-222222222222", result.activityId)
        assertEquals(1, auth.refreshCalls)
        assertEquals(
            listOf(
                Triple("access-expired", a.user.id, request.idempotencyKey),
                Triple("access-fresh", a.user.id, request.idempotencyKey),
            ),
            uploads.calls,
        )
    }

    @Test
    fun aRunRecordedByAnotherAccountIsNeverSent() = runTest {
        val a = session("user-a")
        val b = session("user-b", access = "access-fresh")
        val uploads = RecordingApi()
        val repo = AuthorizedCompanionRepository(
            api = unusedReads,
            authRepository = MobileAuthRepository(RotatingAuthApi(b), MemoryTokenStore(b), "Test", "2.7.3", allowDebugLoopbackHttp = false),
            uploadApi = uploads,
        )
        try {
            repo.uploadRecording(accountKeyOf(a), request)
            fail("expected an account mismatch")
        } catch (_: RecordingUploadException.AccountMismatch) {
        }
        assertTrue(uploads.calls.isEmpty())
    }

    @Test
    fun noSessionMeansSignInAgain() = runTest {
        val repo = AuthorizedCompanionRepository(
            api = unusedReads,
            authRepository = MobileAuthRepository(RotatingAuthApi(session()), MemoryTokenStore(null), "Test", "2.7.3", allowDebugLoopbackHttp = false),
            uploadApi = RecordingApi(),
        )
        try {
            repo.uploadRecording("anything", request)
            fail("expected unauthorized")
        } catch (_: CompanionApiException.Unauthorized) {
        }
    }
}
