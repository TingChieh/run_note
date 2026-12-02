package com.tingchieh.runnote.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeMobileAuthApi : MobileAuthApi {
    var nextLogin: Result<MobileAuthData>? = null
    var nextRefresh: Result<MobileAuthData>? = null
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
    ): MobileAuthData = nextRefresh!!.getOrThrow()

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

    private fun sampleAuthData(access: String = "a1", refresh: String = "r1") = MobileAuthData(
        accessToken = access,
        accessExpiresAt = "2026-12-02T14:30:00Z",
        refreshToken = refresh,
        refreshExpiresAt = "2027-03-02T14:00:00Z",
        user = MobileUser(
            id = "11111111-1111-1111-1111-111111111111",
            email = "runner@example.test",
            username = "runner1",
            displayName = "Runner One",
        ),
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
}
