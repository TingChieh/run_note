package com.tingchieh.runnote.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeMobileAuthApi : MobileAuthApi {
    var nextLogin: Result<MobileAuthData>? = null
    var nextRefresh: Result<MobileAuthData>? = null
    var refreshHandler: (suspend (String) -> MobileAuthData)? = null
    var nextLogout: Result<Unit> = Result.success(Unit)

    override suspend fun login(
        serverUrl: String,
        email: String,
        password: String,
        deviceLabel: String,
        clientVersion: String,
    ): MobileAuthData = nextLogin!!.getOrThrow()

    override suspend fun refresh(
        serverUrl: String,
        refreshToken: String,
        clientVersion: String?,
    ): MobileAuthData = refreshHandler?.invoke(refreshToken) ?: nextRefresh!!.getOrThrow()

    override suspend fun logout(
        serverUrl: String,
        accessToken: String,
        revokeAllDevices: Boolean,
    ) {
        nextLogout.getOrThrow()
    }
}

private class FakeTokenStore(
    private var session: StoredAuthSession? = null,
    private var lastUrl: String? = null,
) : TokenStore {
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

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleAuthData(
        access: String = "a1",
        refresh: String = "r1",
        user: MobileUser = MobileUser(
            id = "11111111-1111-1111-1111-111111111111",
            email = "runner@example.test",
            username = "runner1",
            displayName = "Runner One",
        ),
    ) = MobileAuthData(
        accessToken = access,
        accessExpiresAt = "2026-12-02T14:30:00Z",
        refreshToken = refresh,
        refreshExpiresAt = "2027-03-02T14:00:00Z",
        user = user,
    )

    @Test
    fun coldStartWithNoSessionLandsOnUnauthenticated() = runTest {
        val repo = MobileAuthRepository(FakeMobileAuthApi(), FakeTokenStore(), "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state is AuthUiState.Unauthenticated)
        assertEquals("http://10.0.2.2:8000", (state as AuthUiState.Unauthenticated).serverUrl)
    }

    @Test
    fun loginRefreshLogoutLifecycleWorksAndPreservesInputOnFailure() = runTest {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        advanceUntilIdle()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("wrong-password-12345")
        api.nextLogin = Result.failure(AuthApiException.Unauthorized("INVALID_CREDENTIALS", "邮箱或密码不正确"))
        vm.submitLogin()
        advanceUntilIdle()

        val failedState = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals("邮箱或密码不正确", failedState.errorMessage)
        assertEquals("runner@example.test", failedState.email)
        assertEquals("wrong-password-12345", failedState.password)
        assertFalse(failedState.isSubmitting)

        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        advanceUntilIdle()

        val authed = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-1", authed.session.accessToken)

        api.nextRefresh = Result.success(sampleAuthData("access-2", "refresh-2"))
        vm.refreshSession()
        advanceUntilIdle()

        val refreshed = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-2", refreshed.session.accessToken)
        assertEquals("会话令牌已刷新", refreshed.statusMessage)

        vm.logout()
        advanceUntilIdle()

        val signedOut = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals("已退出登录", signedOut.noticeMessage)
        assertNull(signedOut.warningMessage)
        assertNull(store.readSession())
    }

    @Test
    fun logoutServerFailureSetsWarningMessageInsteadOfSuccessNotice() = runTest {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        advanceUntilIdle()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        advanceUntilIdle()

        api.nextLogout = Result.failure(AuthApiException.ServerError(503, null, "服务暂不可用"))
        vm.logout()
        advanceUntilIdle()

        val signedOut = vm.uiState.value as AuthUiState.Unauthenticated
        assertNull(signedOut.noticeMessage)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, signedOut.warningMessage)
        assertNull(store.readSession())
    }

    @Test
    fun staleRefreshAfterLogout503AndSameUserReloginDoesNotOverwriteNewSession() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-old", "refresh-old"))
        vm.submitLogin()
        runCurrent()
        assertTrue(vm.uiState.value is AuthUiState.Authenticated)

        // 1) Start refresh and suspend it in flight.
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Result<MobileAuthData>>()
        api.refreshHandler = {
            refreshStarted.complete(Unit)
            releaseRefresh.await().getOrThrow()
        }
        vm.refreshSession()
        runCurrent()
        refreshStarted.await()
        assertTrue((vm.uiState.value as AuthUiState.Authenticated).isRefreshing)

        // 2) Single-device logout gets 503 and transitions to Unauthenticated with warning.
        api.nextLogout = Result.failure(AuthApiException.ServerError(503, null, "服务暂不可用"))
        vm.logout()
        runCurrent()
        val signedOut = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, signedOut.warningMessage)
        assertNull(store.readSession())

        // 3) Same user logs in again and establishes a new session.
        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-new", "refresh-new"))
        vm.submitLogin()
        runCurrent()
        val newAuthed = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-new", newAuthed.session.accessToken)
        assertEquals("access-new", store.readSession()?.accessToken)

        // 4) Old suspended refresh now finishes (repository returns SessionExpired due to epoch fence).
        releaseRefresh.complete(Result.success(sampleAuthData("access-stale-rotated", "refresh-stale-rotated")))
        runCurrent()

        val finalState = vm.uiState.value
        assertTrue(
            "Stale refresh callback must not kick new login back to Unauthenticated",
            finalState is AuthUiState.Authenticated,
        )
        finalState as AuthUiState.Authenticated
        assertEquals("access-new", finalState.session.accessToken)
        assertEquals("refresh-new", finalState.session.refreshToken)
        assertFalse(finalState.isRefreshing)
        assertNull(finalState.errorMessage)
        assertNull(finalState.statusMessage)
        assertEquals("access-new", store.readSession()?.accessToken)
    }

    @Test
    fun staleRefreshAfterLogout503AndDifferentUserReloginDoesNotOverwriteNewUser() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        val userA = MobileUser(
            id = "11111111-1111-1111-1111-111111111111",
            email = "alice@example.test",
            username = "alice",
            displayName = "Alice",
        )
        val userB = MobileUser(
            id = "22222222-2222-2222-2222-222222222222",
            email = "bob@example.test",
            username = "bob",
            displayName = "Bob",
        )

        vm.onEmailChange(userA.email)
        vm.onPasswordChange("alice-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-alice", "refresh-alice", userA))
        vm.submitLogin()
        runCurrent()

        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Result<MobileAuthData>>()
        api.refreshHandler = {
            refreshStarted.complete(Unit)
            releaseRefresh.await().getOrThrow()
        }
        vm.refreshSession()
        runCurrent()
        refreshStarted.await()

        api.nextLogout = Result.failure(AuthApiException.ServerError(503, null, "服务暂不可用"))
        vm.logout()
        runCurrent()
        assertTrue(vm.uiState.value is AuthUiState.Unauthenticated)

        vm.onEmailChange(userB.email)
        vm.onPasswordChange("bob-password-1234567")
        api.nextLogin = Result.success(sampleAuthData("access-bob", "refresh-bob", userB))
        vm.submitLogin()
        runCurrent()
        assertEquals("bob", (vm.uiState.value as AuthUiState.Authenticated).session.user.username)

        // Release Alice's stale refresh (returns SessionExpired from repository).
        releaseRefresh.complete(Result.success(sampleAuthData("access-alice-stale", "refresh-alice-stale", userA)))
        runCurrent()

        val finalState = vm.uiState.value
        assertTrue(
            "Stale refresh for user A must never overwrite user B's authenticated UI",
            finalState is AuthUiState.Authenticated,
        )
        finalState as AuthUiState.Authenticated
        assertEquals(userB, finalState.session.user)
        assertEquals("access-bob", finalState.session.accessToken)
        assertNull(finalState.errorMessage)
        assertEquals(userB, store.readSession()?.user)
    }

    @Test
    fun staleRefreshFailureAfterLogoutAndReloginDoesNotPolluteNewSessionWithError() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.2", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-old", "refresh-old"))
        vm.submitLogin()
        runCurrent()

        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Result<MobileAuthData>>()
        api.refreshHandler = {
            refreshStarted.complete(Unit)
            releaseRefresh.await().getOrThrow()
        }
        vm.refreshSession()
        runCurrent()
        refreshStarted.await()

        api.nextLogout = Result.failure(AuthApiException.ServerError(503, null, "服务暂不可用"))
        vm.logout()
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-new", "refresh-new"))
        vm.submitLogin()
        runCurrent()

        // Release old refresh with a transient server failure (RefreshResult.Failure).
        releaseRefresh.complete(Result.failure(AuthApiException.ServerError(503, null, "旧会话刷新失败")))
        runCurrent()

        val finalState = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-new", finalState.session.accessToken)
        assertNull("Stale refresh failure must not attach errorMessage to new session", finalState.errorMessage)
        assertFalse(finalState.isRefreshing)
    }

    @Test
    fun staleOnSessionExpiredWithOldOriginEpochIsIgnoredAndPreservesReplacementSessionStore() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.3", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        runCurrent()

        val firstAuthed = vm.uiState.value as AuthUiState.Authenticated
        val firstStoreOwner = vm.companionViewModelStoreOwner

        vm.logout()
        runCurrent()
        assertTrue(vm.uiState.value is AuthUiState.Unauthenticated)
        assertNotSame(firstStoreOwner, vm.companionViewModelStoreOwner)

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-2", "refresh-2"))
        vm.submitLogin()
        runCurrent()

        val secondAuthed = vm.uiState.value as AuthUiState.Authenticated
        val secondStoreOwner = vm.companionViewModelStoreOwner
        assertTrue(secondAuthed.authSessionEpoch > firstAuthed.authSessionEpoch)

        // Stale expiration callback from first session must be fenced out
        vm.onSessionExpired(firstAuthed.authSessionEpoch, "旧会话过期")
        runCurrent()

        val afterStale = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-2", afterStale.session.accessToken)
        assertEquals(secondAuthed.authSessionEpoch, afterStale.authSessionEpoch)
        assertSame(secondStoreOwner, vm.companionViewModelStoreOwner)

        // Matching epoch expiration must sign out and rotate the companion ViewModelStore
        vm.onSessionExpired(secondAuthed.authSessionEpoch, "当前会话已过期")
        runCurrent()

        val expired = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals("当前会话已过期", expired.errorMessage)
        assertNotSame(secondStoreOwner, vm.companionViewModelStoreOwner)
    }

    @Test
    fun manualRefreshCompletesAndClearsBusyStateWhenConcurrentAutomaticRefreshUpdatesSession() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.7.3", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        runCurrent()

        val initialAuthed = vm.uiState.value as AuthUiState.Authenticated
        val originEpoch = initialAuthed.authSessionEpoch

        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<MobileAuthData>()
        api.refreshHandler = {
            refreshStarted.complete(Unit)
            releaseRefresh.await()
        }

        // 1) Companion automatic refresh starts and holds refreshMutex.
        val autoRefreshJob = async {
            val result = repo.refreshSessionForAccessToken(
                failedAccessToken = "access-1",
                expectedEpoch = originEpoch,
            )
            if (result is RefreshResult.Success) {
                vm.onSessionUpdated(originEpoch, result.session)
            }
            result
        }
        runCurrent()
        refreshStarted.await()

        // 2) User taps manual "刷新会话" while automatic refresh is in-flight.
        vm.refreshSession()
        runCurrent()
        assertTrue((vm.uiState.value as AuthUiState.Authenticated).isRefreshing)

        // 3) Automatic refresh completes, updates session via onSessionUpdated, and releases mutex.
        releaseRefresh.complete(sampleAuthData("access-2", "refresh-2"))
        autoRefreshJob.await()
        runCurrent()

        // 4) Manual refresh must complete cleanly, clearing isRefreshing so logout/refresh stay usable.
        val settled = vm.uiState.value as AuthUiState.Authenticated
        assertFalse("Manual refresh must clear isRefreshing even after concurrent onSessionUpdated", settled.isRefreshing)
        assertEquals("access-2", settled.session.accessToken)
        assertEquals("会话令牌已刷新", settled.statusMessage)
    }

    @Test
    fun onProfileUpdatedUpdatesSessionImmediatelyAndSurvivesTransientRefreshFailure() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.8.0", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        runCurrent()

        api.nextRefresh = Result.failure(AuthApiException.NetworkError("网络波动"))
        val updatedUser = (vm.uiState.value as AuthUiState.Authenticated).session.user.copy(
            displayName = "新显示名",
            username = "runner_new",
            avatarUrl = "/api/v1/me/avatar?v=abc",
        )
        vm.onProfileUpdated(updatedUser)
        runCurrent()

        val authed = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("新显示名", authed.session.user.displayName)
        assertEquals("runner_new", authed.session.user.username)
        assertEquals("/api/v1/me/avatar?v=abc", authed.session.user.avatarUrl)
        assertEquals("新显示名", store.readSession()?.user?.displayName)
        assertNull(authed.errorMessage)
    }

    @Test
    fun onPasswordChangedMovesToLoginWithClearNoticeWhenServerRevokesSession() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.8.0", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        runCurrent()

        // Backend revokes all mobile sessions on PATCH /api/v1/me/password.
        api.nextRefresh = Result.failure(AuthApiException.Unauthorized("INVALID_REFRESH_TOKEN", "会话已失效"))
        vm.onPasswordChanged()
        runCurrent()

        val unauth = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals("密码已修改，请使用新密码重新登录", unauth.noticeMessage)
        assertNull(unauth.errorMessage)
        assertNull(store.readSession())
    }

    @Test
    fun overlappingOnProfileUpdatedCallsPreserveLatestUserMetadataAcrossRefreshRotation() = runTest(testDispatcher) {
        val api = FakeMobileAuthApi()
        val store = FakeTokenStore()
        val repo = MobileAuthRepository(api, store, "Test", "2.8.0", true)
        val vm = AuthViewModel(repo, "http://10.0.2.2:8000")
        runCurrent()

        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        api.nextLogin = Result.success(sampleAuthData("access-1", "refresh-1"))
        vm.submitLogin()
        runCurrent()

        val baseUser = (vm.uiState.value as AuthUiState.Authenticated).session.user
        val firstRefreshStarted = CompletableDeferred<Unit>()
        val releaseFirstRefresh = CompletableDeferred<MobileAuthData>()
        val secondRefreshStarted = CompletableDeferred<Unit>()
        val releaseSecondRefresh = CompletableDeferred<MobileAuthData>()
        var refreshCalls = 0
        api.refreshHandler = {
            refreshCalls++
            if (refreshCalls == 1) {
                firstRefreshStarted.complete(Unit)
                releaseFirstRefresh.await()
            } else {
                secondRefreshStarted.complete(Unit)
                releaseSecondRefresh.await()
            }
        }

        // 1) First profile edit (name changed, old avatar v1) starts refresh #1
        val userAfterSave = baseUser.copy(displayName = "新名字", avatarUrl = "/api/v1/me/avatar?v=v1")
        vm.onProfileUpdated(userAfterSave)
        runCurrent()
        firstRefreshStarted.await()

        // 2) Second profile edit (merged name + new avatar v2) arrives while refresh #1 is in flight
        val userAfterAvatar = userAfterSave.copy(avatarUrl = "/api/v1/me/avatar?v=v2")
        vm.onProfileUpdated(userAfterAvatar)
        runCurrent()

        // 3) Refresh #1 returns stale server user (v1); TokenStore and AuthViewModel must keep v2
        releaseFirstRefresh.complete(
            sampleAuthData("access-2", "refresh-2").copy(user = userAfterSave),
        )
        runCurrent()
        assertEquals("/api/v1/me/avatar?v=v2", store.readSession()?.user?.avatarUrl)
        assertEquals("/api/v1/me/avatar?v=v2", (vm.uiState.value as AuthUiState.Authenticated).session.user.avatarUrl)

        // 4) Refresh #2 must NOT short-circuit on refresh-1 rotation; it runs against refresh-2
        secondRefreshStarted.await()
        releaseSecondRefresh.complete(
            sampleAuthData("access-3", "refresh-3").copy(user = userAfterAvatar),
        )
        runCurrent()

        assertEquals(2, refreshCalls)
        val settled = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("access-3", settled.session.accessToken)
        assertEquals("新名字", settled.session.user.displayName)
        assertEquals("/api/v1/me/avatar?v=v2", settled.session.user.avatarUrl)
        assertEquals("/api/v1/me/avatar?v=v2", store.readSession()?.user?.avatarUrl)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelOfflineTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun stored(refreshExpiresAt: String) = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = "a",
        accessExpiresAt = "2026-12-02T14:30:00Z",
        refreshToken = "r",
        refreshExpiresAt = refreshExpiresAt,
        user = MobileUser("u", "u@example.test", "u", "U"),
    )

    @Test
    fun transientRestoreFailureCanOpenTheCachedSession() = runTest {
        val api = FakeMobileAuthApi().apply {
            nextRefresh = Result.failure(AuthApiException.NetworkError("无法连接服务器"))
        }
        val repo = MobileAuthRepository(api, FakeTokenStore(stored("2099-01-01T00:00:00Z")), "T", "2.7.3", false)
        val vm = AuthViewModel(repo, "https://run.example.test")
        advanceUntilIdle()
        val restoring = vm.uiState.value as AuthUiState.Restoring
        assertTrue(restoring.canContinueOffline)

        vm.continueOffline()
        val state = vm.uiState.value as AuthUiState.Authenticated
        assertEquals("u", state.session.user.id)
        assertEquals(repo.currentSessionEpoch(), state.authSessionEpoch)
    }

    @Test
    fun expiredRefreshTokenCannotBeUsedOffline() = runTest {
        val api = FakeMobileAuthApi().apply {
            nextRefresh = Result.failure(AuthApiException.NetworkError("无法连接服务器"))
        }
        val repo = MobileAuthRepository(api, FakeTokenStore(stored("2020-01-01T00:00:00Z")), "T", "2.7.3", false)
        val vm = AuthViewModel(repo, "https://run.example.test")
        advanceUntilIdle()
        assertFalse((vm.uiState.value as AuthUiState.Restoring).canContinueOffline)
        vm.continueOffline()
        assertTrue(vm.uiState.value is AuthUiState.Restoring)
    }
}
