package com.tingchieh.runnote.data

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.auth.AuthApiException
import com.tingchieh.runnote.auth.MobileAuthApi
import com.tingchieh.runnote.auth.MobileAuthData
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorizedCompanionRepositoryTest {

    private class MemoryTokenStore(
        private var session: StoredAuthSession? = null,
    ) : TokenStore {
        private var lastUrl: String? = session?.serverUrl
        override fun readSession(): StoredAuthSession? = session
        override fun saveSession(session: StoredAuthSession) {
            this.session = session
            this.lastUrl = session.serverUrl
        }
        override fun clearSession() {
            this.session = null
        }
        override fun readLastServerUrl(): String? = lastUrl
        override fun saveLastServerUrl(serverUrl: String) {
            this.lastUrl = serverUrl
        }
    }

    private class FakeAuthApi(
        private val onLogin: () -> MobileAuthData = { error("unused") },
        private val onRefresh: suspend (String) -> MobileAuthData,
    ) : MobileAuthApi {
        var refreshCalls = 0
        override suspend fun login(
            serverUrl: String,
            email: String,
            password: String,
            deviceLabel: String,
            clientVersion: String,
        ): MobileAuthData = onLogin()

        override suspend fun refresh(
            serverUrl: String,
            refreshToken: String,
            clientVersion: String?,
        ): MobileAuthData {
            refreshCalls += 1
            return onRefresh(refreshToken)
        }

        override suspend fun logout(serverUrl: String, accessToken: String, revokeAllDevices: Boolean) = Unit
    }

    private open class StubCompanionApi(
        private val onSummary: (String) -> SummaryData,
    ) : CompanionApi {
        override suspend fun getSummary(
            serverUrl: String,
            accessToken: String,
            dateFrom: String?,
            dateTo: String?,
        ): SummaryData = onSummary(accessToken)

        override suspend fun getTrends(
            serverUrl: String,
            accessToken: String,
            dateFrom: String,
            dateTo: String,
            period: String,
        ): TrendsData = error("unused")

        override suspend fun getCalendar(serverUrl: String, accessToken: String, year: Int): CalendarData = error("unused")
        override suspend fun getStreaks(serverUrl: String, accessToken: String): StreaksData = error("unused")
        override suspend fun getGoals(serverUrl: String, accessToken: String): RunningGoalsData = error("unused")

        override suspend fun getActivities(
            serverUrl: String,
            accessToken: String,
            limit: Int,
            offset: Int,
            category: String?,
            activityMonth: String?,
        ): ActivityListData = error("unused")

        override suspend fun getActivityCategories(serverUrl: String, accessToken: String): List<String> = emptyList()
        override suspend fun getActivityDetail(serverUrl: String, accessToken: String, activityId: String): ActivityItem = error("unused")
        override suspend fun getActivityRoute(serverUrl: String, accessToken: String, activityId: String): ActivityRouteData = error("unused")
        override suspend fun updateActivity(serverUrl: String, accessToken: String, activityId: String, payload: ActivityUpdatePayload): ActivityItem = error("unused")
        override suspend fun deleteActivity(serverUrl: String, accessToken: String, activityId: String) {
            error("unused")
        }
        override suspend fun getActivityShoe(serverUrl: String, accessToken: String, activityId: String): ShoeBindingData = error("unused")
        override suspend fun bindActivityShoe(serverUrl: String, accessToken: String, activityId: String, shoeId: String?): ShoeBindingData = error("unused")
        override suspend fun putGoal(serverUrl: String, accessToken: String, period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(serverUrl: String, accessToken: String, status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(serverUrl: String, accessToken: String, shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(serverUrl: String, accessToken: String, draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(serverUrl: String, accessToken: String, shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(serverUrl: String, accessToken: String, shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(serverUrl: String, accessToken: String, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getFootprints(serverUrl: String, accessToken: String, dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData = error("unused")
        override suspend fun getAllFootprints(serverUrl: String, accessToken: String, mode: FootprintMode): AllFootprintsData = error("unused")
        override suspend fun getFootprintProvinces(serverUrl: String, accessToken: String, year: Int?): ProvinceSummaryData = error("unused")
        override suspend fun getProfile(serverUrl: String, accessToken: String): UserProfile = error("unused")
        override suspend fun updateProfile(serverUrl: String, accessToken: String, displayName: String?, bio: String?, timezone: String?): UserProfile = error("unused")
        override suspend fun uploadAvatar(serverUrl: String, accessToken: String, bytes: ByteArray, mime: String): Avatar = error("unused")
        override suspend fun deleteAvatar(serverUrl: String, accessToken: String): Avatar = error("unused")
        override suspend fun changeUsername(serverUrl: String, accessToken: String, username: String): UserProfile = error("unused")
        override suspend fun changePassword(serverUrl: String, accessToken: String, currentPassword: String, newPassword: String) {
            error("unused")
        }
    }

    private fun sampleUser() = MobileUser(
        id = "11111111-1111-4111-8111-111111111111",
        email = "runner@example.test",
        username = "runner1",
        displayName = "测试跑者",
    )

    private fun sampleSession(access: String = "acc-1", refresh: String = "ref-1") = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = access,
        accessExpiresAt = "2026-12-03T10:00:00Z",
        refreshToken = refresh,
        refreshExpiresAt = "2027-03-03T10:00:00Z",
        user = sampleUser(),
    )

    private fun sampleSummary() = SummaryData(
        activityCount = 2,
        distanceM = 10_200.0,
        activityDays = 2,
        durationSumSeconds = 3_600.0,
        knownDurationCount = 2,
        missingDurationCount = 0,
        paceEligibleCount = 2,
        paceEligibleDistanceM = 10_200.0,
        avgPaceSecondsPerKm = 352.9,
        qualityWarningCount = 0,
    )

    @Test
    fun retriesOnceAfter401UsingRotatedAccessToken() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-expired", refresh = "ref-1"))
        val authApi = FakeAuthApi {
            MobileAuthData(
                accessToken = "acc-fresh",
                accessExpiresAt = "2026-12-03T11:00:00Z",
                refreshToken = "ref-2",
                refreshExpiresAt = "2027-03-03T11:00:00Z",
                user = sampleUser(),
            )
        }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.7.3", allowDebugLoopbackHttp = false)
        var updatedSession: StoredAuthSession? = null
        var expiredMsg: String? = null

        val companionApi = StubCompanionApi { token ->
            if (token == "acc-expired") throw CompanionApiException.Unauthorized()
            assertEquals("acc-fresh", token)
            sampleSummary()
        }
        val repo = AuthorizedCompanionRepository(
            api = companionApi,
            authRepository = authRepo,
            onSessionUpdated = { _, session -> updatedSession = session },
            onSessionExpired = { _, msg -> expiredMsg = msg },
        )

        val summary = repo.getSummary()
        assertEquals(2, summary.activityCount)
        assertEquals(1, authApi.refreshCalls)
        assertEquals("acc-fresh", updatedSession?.accessToken)
        assertNull(expiredMsg)
    }

    @Test
    fun triggersSessionExpiredWhenRefreshReturns401() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-expired", refresh = "ref-revoked"))
        val authApi = FakeAuthApi {
            throw AuthApiException.Unauthorized("INVALID_REFRESH_TOKEN", "登录已过期，请重新登录")
        }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.7.3", allowDebugLoopbackHttp = false)
        var expiredMsg: String? = null

        val repo = AuthorizedCompanionRepository(
            api = StubCompanionApi { throw CompanionApiException.Unauthorized() },
            authRepository = authRepo,
            onSessionExpired = { _, msg -> expiredMsg = msg },
        )

        val err = runCatching { repo.getSummary() }.exceptionOrNull()
        assertTrue(err is CompanionApiException.Unauthorized)
        assertEquals("登录已过期，请重新登录", expiredMsg)
        assertNull(store.readSession())
    }

    @Test
    fun keepsSessionOnTransientNetworkFailureDuringRefresh() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-expired", refresh = "ref-1"))
        val authApi = FakeAuthApi {
            throw AuthApiException.NetworkError("无法连接服务器")
        }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.7.3", allowDebugLoopbackHttp = false)
        var expiredMsg: String? = null

        val repo = AuthorizedCompanionRepository(
            api = StubCompanionApi { throw CompanionApiException.Unauthorized() },
            authRepository = authRepo,
            onSessionExpired = { _, msg -> expiredMsg = msg },
        )

        val err = runCatching { repo.getSummary() }.exceptionOrNull()
        assertTrue(err is CompanionApiException.NetworkError)
        assertNull(expiredMsg)
        assertNotNull(store.readSession())
    }

    @Test
    fun staleRefreshSupersededByLogoutAndFreshLoginDoesNotExpireReplacementSession() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-old", refresh = "ref-old"))
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        val authApi = FakeAuthApi(
            onLogin = {
                MobileAuthData(
                    accessToken = "acc-new-login",
                    accessExpiresAt = "2026-12-03T12:00:00Z",
                    refreshToken = "ref-new-login",
                    refreshExpiresAt = "2027-03-03T12:00:00Z",
                    user = sampleUser(),
                )
            },
            onRefresh = {
                refreshStarted.complete(Unit)
                releaseRefresh.await()
                MobileAuthData(
                    accessToken = "acc-stale-rotated",
                    accessExpiresAt = "2026-12-03T11:00:00Z",
                    refreshToken = "ref-stale-rotated",
                    refreshExpiresAt = "2027-03-03T11:00:00Z",
                    user = sampleUser(),
                )
            },
        )
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.7.3", allowDebugLoopbackHttp = false)
        var expiredCalled = false

        val repo = AuthorizedCompanionRepository(
            api = StubCompanionApi { throw CompanionApiException.Unauthorized() },
            authRepository = authRepo,
            onSessionExpired = { _, _ -> expiredCalled = true },
        )

        // Start a companion request on old session that hits 401 and blocks inside /refresh
        val staleJob = async { runCatching { repo.getSummary() } }
        refreshStarted.await()

        // User logs out and logs in fresh while stale refresh is still in-flight
        authRepo.clearLocalSession()
        authRepo.login("https://run.example.test", "runner@example.test", "ValidPassword123!")

        // Unblock the stale refresh: it must see superseded=true and NOT expire the fresh login
        releaseRefresh.complete(Unit)
        val outcome = staleJob.await()
        assertTrue(outcome.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertFalse("Superseded refresh must not fire onSessionExpired", expiredCalled)
        assertEquals("acc-new-login", store.readSession()?.accessToken)
    }

    @Test
    fun staleRefreshUnauthorizedAfterLogoutAndFreshLoginDoesNotExpireReplacementSession() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-old", refresh = "ref-old"))
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        val authApi = FakeAuthApi(
            onLogin = {
                MobileAuthData(
                    accessToken = "acc-new-login",
                    accessExpiresAt = "2026-12-03T12:00:00Z",
                    refreshToken = "ref-new-login",
                    refreshExpiresAt = "2027-03-03T12:00:00Z",
                    user = sampleUser(),
                )
            },
            onRefresh = {
                refreshStarted.complete(Unit)
                releaseRefresh.await()
                throw AuthApiException.Unauthorized("INVALID_REFRESH_TOKEN", "旧令牌已吊销")
            },
        )
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.7.3", allowDebugLoopbackHttp = false)
        var expiredCalled = false

        val repo = AuthorizedCompanionRepository(
            api = StubCompanionApi { throw CompanionApiException.Unauthorized() },
            authRepository = authRepo,
            onSessionExpired = { _, _ -> expiredCalled = true },
        )

        val staleJob = async { runCatching { repo.getSummary() } }
        refreshStarted.await()

        authRepo.clearLocalSession()
        authRepo.login("https://run.example.test", "runner@example.test", "ValidPassword123!")

        releaseRefresh.complete(Unit)
        val outcome = staleJob.await()
        assertTrue(outcome.exceptionOrNull() is CompanionApiException.Unauthorized)
        assertFalse("Superseded 401 refresh must not fire onSessionExpired", expiredCalled)
        assertEquals("acc-new-login", store.readSession()?.accessToken)
    }

    @Test
    fun wrongCurrentPasswordInvalidCredentials401DoesNotRefreshOrExpireSession() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-valid", refresh = "ref-1"))
        val authApi = FakeAuthApi { error("refresh must not be called for INVALID_CREDENTIALS") }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.8.0", allowDebugLoopbackHttp = false)
        var expiredCalled = false

        val companionApi = object : StubCompanionApi({ sampleSummary() }) {
            override suspend fun changePassword(
                serverUrl: String,
                accessToken: String,
                currentPassword: String,
                newPassword: String,
            ) {
                throw CompanionApiException.Unauthorized(code = "INVALID_CREDENTIALS", message = "邮箱或密码不正确")
            }
        }
        val repo = AuthorizedCompanionRepository(
            api = companionApi,
            authRepository = authRepo,
            onSessionExpired = { _, _ -> expiredCalled = true },
        )

        val err = runCatching { repo.changePassword("WrongPassword12", "NewPassword1234") }.exceptionOrNull()
        assertTrue(err is CompanionApiException.Unauthorized)
        assertEquals("INVALID_CREDENTIALS", (err as CompanionApiException.Unauthorized).code)
        assertEquals(0, authApi.refreshCalls)
        assertFalse(expiredCalled)
        assertNotNull(store.readSession())
    }

    @Test
    fun changePasswordWithExpiredBearerTokenRefreshesAndRetries() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-expired", refresh = "ref-1"))
        val authApi = FakeAuthApi {
            MobileAuthData(
                accessToken = "acc-fresh",
                accessExpiresAt = "2026-12-03T11:00:00Z",
                refreshToken = "ref-2",
                refreshExpiresAt = "2027-03-03T11:00:00Z",
                user = sampleUser(),
            )
        }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.8.0", allowDebugLoopbackHttp = false)
        var attempts = 0

        val companionApi = object : StubCompanionApi({ sampleSummary() }) {
            override suspend fun changePassword(
                serverUrl: String,
                accessToken: String,
                currentPassword: String,
                newPassword: String,
            ) {
                attempts++
                if (accessToken == "acc-expired") {
                    throw CompanionApiException.Unauthorized(code = "AUTH_REQUIRED", message = "请先登录")
                }
                assertEquals("acc-fresh", accessToken)
            }
        }
        val repo = AuthorizedCompanionRepository(api = companionApi, authRepository = authRepo)

        repo.changePassword("CurrentPass1234", "NewPassword1234")
        assertEquals(2, attempts)
        assertEquals(1, authApi.refreshCalls)
    }

    @Test
    fun activityMutationsAndShoeCallsForwardBearerAndRefreshOn401() = runTest {
        val store = MemoryTokenStore(sampleSession(access = "acc-expired", refresh = "ref-1"))
        val authApi = FakeAuthApi {
            MobileAuthData(
                accessToken = "acc-fresh",
                accessExpiresAt = "2026-12-03T11:00:00Z",
                refreshToken = "ref-2",
                refreshExpiresAt = "2027-03-03T11:00:00Z",
                user = sampleUser(),
            )
        }
        val authRepo = MobileAuthRepository(authApi, store, "Test", "2.8.0", allowDebugLoopbackHttp = false)
        val actId = "11111111-1111-4111-8111-111111111111"
        val shoeId = "22222222-2222-4222-8222-222222222222"
        val updatedActivity = ActivityItem(
            id = actId,
            title = "更新后晨跑",
            activityDate = "2026-12-07",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-07T00:00:00Z",
            endedAt = "2026-12-07T00:30:00Z",
            distanceM = 5_000.0,
            elapsedSeconds = 1_800.0,
            avgPaceSecondsPerKm = 360.0,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PUBLIC,
            allowSharedRoute = false,
            hasRoute = true,
            createdAt = "2026-12-07T01:00:00Z",
        )
        val boundShoe = ShoeBindingData(ShoeRef(shoeId, "飞马 41", null))
        val tokensSeen = mutableListOf<String>()

        val companionApi = object : StubCompanionApi({ sampleSummary() }) {
            override suspend fun updateActivity(
                serverUrl: String,
                accessToken: String,
                activityId: String,
                payload: ActivityUpdatePayload,
            ): ActivityItem {
                tokensSeen += accessToken
                if (accessToken == "acc-expired") throw CompanionApiException.Unauthorized()
                assertEquals(actId, activityId)
                assertEquals("更新后晨跑", payload.title)
                return updatedActivity
            }

            override suspend fun deleteActivity(serverUrl: String, accessToken: String, activityId: String) {
                tokensSeen += accessToken
                assertEquals("acc-fresh", accessToken)
                assertEquals(actId, activityId)
            }

            override suspend fun getActivityShoe(serverUrl: String, accessToken: String, activityId: String): ShoeBindingData {
                assertEquals("acc-fresh", accessToken)
                return boundShoe
            }

            override suspend fun bindActivityShoe(
                serverUrl: String,
                accessToken: String,
                activityId: String,
                shoeId: String?,
            ): ShoeBindingData {
                assertEquals("acc-fresh", accessToken)
                return if (shoeId == null) ShoeBindingData(null) else boundShoe
            }

            override suspend fun putGoal(serverUrl: String, accessToken: String, period: GoalPeriod, targetKm: Double): Double = error("unused")
            override suspend fun getShoes(serverUrl: String, accessToken: String, status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
            override suspend fun getShoe(serverUrl: String, accessToken: String, shoeId: String): ShoeItem = error("unused")
            override suspend fun createShoe(serverUrl: String, accessToken: String, draft: ShoeDraft): ShoeItem = error("unused")
            override suspend fun updateShoe(serverUrl: String, accessToken: String, shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
            override suspend fun deleteShoe(serverUrl: String, accessToken: String, shoeId: String): Unit = error("unused")
            override suspend fun getActiveShoes(serverUrl: String, accessToken: String, limit: Int, offset: Int): ShoeListData {
                assertEquals("acc-fresh", accessToken)
                return ShoeListData(emptyList(), 0, limit, offset)
            }
        }
        val repo = AuthorizedCompanionRepository(api = companionApi, authRepository = authRepo)

        val edited = repo.updateActivity(actId, ActivityUpdatePayload(title = "更新后晨跑"))
        assertEquals("更新后晨跑", edited.title)
        assertEquals(1, authApi.refreshCalls)
        assertEquals(listOf("acc-expired", "acc-fresh"), tokensSeen)

        assertEquals(boundShoe, repo.getActivityShoe(actId))
        assertEquals(ShoeBindingData(null), repo.bindActivityShoe(actId, null))
        assertEquals(0, repo.getActiveShoes().total)
        repo.deleteActivity(actId)
    }
}
