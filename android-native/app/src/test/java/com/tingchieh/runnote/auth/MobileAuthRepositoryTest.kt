package com.tingchieh.runnote.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class InMemoryTokenStore(
    private var session: StoredAuthSession? = null,
    private var lastServerUrl: String? = null,
) : TokenStore {
    override fun readSession(): StoredAuthSession? = session
    override fun saveSession(session: StoredAuthSession) {
        this.session = session
        this.lastServerUrl = session.serverUrl
    }
    override fun clearSession() {
        this.session = null
    }
    override fun readLastServerUrl(): String? = lastServerUrl
    override fun saveLastServerUrl(serverUrl: String) {
        this.lastServerUrl = serverUrl
    }
}

class MobileAuthRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var serverUrl: String
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var repository: MobileAuthRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        serverUrl = "http://127.0.0.1:${server.port}"
        tokenStore = InMemoryTokenStore()
        repository = MobileAuthRepository(
            api = OkHttpMobileAuthApi(),
            tokenStore = tokenStore,
            deviceLabel = "Pixel 9",
            clientVersion = "2.7.2",
            allowDebugLoopbackHttp = true,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun authEnvelopeJson(
        accessToken: String = "access-1",
        refreshToken: String = "refresh-1",
        accessExpiresAt: String = "2026-12-02T14:30:00Z",
        refreshExpiresAt: String = "2027-03-02T14:00:00Z",
    ): String = """
        {
          "data": {
            "token_type": "Bearer",
            "access_token": "$accessToken",
            "access_expires_at": "$accessExpiresAt",
            "refresh_token": "$refreshToken",
            "refresh_expires_at": "$refreshExpiresAt",
            "user": {
              "id": "11111111-1111-1111-1111-111111111111",
              "email": "runner@example.test",
              "username": "runner1",
              "display_name": "Runner One",
              "timezone": "Asia/Shanghai",
              "is_admin": false
            }
          },
          "error": null,
          "meta": { "request_id": "req-1" }
        }
    """.trimIndent()

    @Test
    fun loginSuccessPersistsTokensAndSendsExpectedPayload() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(authEnvelopeJson()))

        val result = repository.login(serverUrl, "  runner@example.test ", "correct-horse-battery-staple")
        assertTrue(result is LoginResult.Success)
        val session = (result as LoginResult.Success).session
        assertEquals("access-1", session.accessToken)
        assertEquals("refresh-1", session.refreshToken)
        assertEquals("runner1", session.user.username)
        assertEquals(session, tokenStore.readSession())

        val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/login", recorded.path)
        assertEquals("POST", recorded.method)
        assertNull(recorded.getHeader("Authorization"))
        val payload = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("runner@example.test", payload["email"]!!.jsonPrimitive.content)
        assertEquals("correct-horse-battery-staple", payload["password"]!!.jsonPrimitive.content)
        assertEquals("Pixel 9", payload["device_label"]!!.jsonPrimitive.content)
        assertEquals("2.7.2", payload["client_version"]!!.jsonPrimitive.content)
    }

    @Test
    fun loginUnauthorized401ReturnsErrorAndDoesNotStoreSession() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody(
                    """
                    {
                      "data": null,
                      "error": { "code": "INVALID_CREDENTIALS", "message": "邮箱或密码不正确", "details": [] },
                      "meta": { "request_id": "req-401" }
                    }
                    """.trimIndent(),
                ),
        )

        val result = repository.login(serverUrl, "runner@example.test", "wrong-password-12345")
        assertTrue(result is LoginResult.Failure)
        val failure = result as LoginResult.Failure
        assertTrue(failure.isUnauthorized)
        assertEquals("邮箱或密码不正确", failure.message)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun loginRejectsInvalidInputsLocallyBeforeNetwork() = runTest {
        val badPassword = repository.login(serverUrl, "runner@example.test", "short")
        assertTrue(badPassword is LoginResult.Failure)
        assertEquals(0, server.requestCount)

        val badUrl = repository.login("http://public.example.com", "runner@example.test", "valid-password-123")
        assertTrue(badUrl is LoginResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun restoreSessionRefreshesAndRotatesTokens() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-old",
                refreshExpiresAt = "2027-03-02T13:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(authEnvelopeJson(accessToken = "access-new", refreshToken = "refresh-new")),
        )

        val restored = repository.restoreSession()
        assertTrue(restored is RestoreResult.Authenticated)
        val session = (restored as RestoreResult.Authenticated).session
        assertEquals("access-new", session.accessToken)
        assertEquals("refresh-new", session.refreshToken)
        assertEquals("refresh-new", tokenStore.readSession()?.refreshToken)

        val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/refresh", recorded.path)
        val payload = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("refresh-old", payload["refresh_token"]!!.jsonPrimitive.content)
        assertEquals("2.7.2", payload["client_version"]!!.jsonPrimitive.content)
    }

    @Test
    fun restoreSession401ClearsTokensAndSignalsSessionExpired() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-revoked",
                refreshExpiresAt = "2027-03-02T13:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody(
                    """
                    {
                      "data": null,
                      "error": { "code": "INVALID_REFRESH_TOKEN", "message": "登录已过期，请重新登录", "details": [] },
                      "meta": { "request_id": "req-expired" }
                    }
                    """.trimIndent(),
                ),
        )

        val restored = repository.restoreSession()
        assertTrue(restored is RestoreResult.SessionExpired)
        assertEquals("登录已过期，请重新登录", (restored as RestoreResult.SessionExpired).message)
        assertNull("Expired refresh must wipe stored session", tokenStore.readSession())
        assertEquals(serverUrl, restored.lastServerUrl)
    }

    @Test
    fun restoreSessionTransientServerErrorPreservesStoredSession() = runTest {
        val initial = StoredAuthSession(
            serverUrl = serverUrl,
            accessToken = "access-old",
            accessExpiresAt = "2026-12-02T13:00:00Z",
            refreshToken = "refresh-valid",
            refreshExpiresAt = "2027-03-02T13:00:00Z",
            user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
        )
        tokenStore.saveSession(initial)
        server.enqueue(MockResponse().setResponseCode(503).setBody(""))

        val restored = repository.restoreSession()
        assertTrue(restored is RestoreResult.TransientError)
        assertEquals(initial, tokenStore.readSession())
    }

    @Test
    fun concurrentRefreshCallsSerializeAndDoNotReplayRotatedToken() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-old",
                refreshExpiresAt = "2027-03-02T13:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBodyDelay(100, TimeUnit.MILLISECONDS)
                .setBody(authEnvelopeJson(accessToken = "access-rotated", refreshToken = "refresh-rotated")),
        )

        val results = listOf(
            async { repository.refreshSession() },
            async { repository.refreshSession() },
        ).awaitAll()

        assertEquals(1, server.requestCount)
        assertTrue(results.all { it is RefreshResult.Success && it.session.refreshToken == "refresh-rotated" })
    }

    @Test
    fun refreshPersistsRotatedTokensEvenWhenCallerScopeIsCancelled() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-old",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBodyDelay(150, TimeUnit.MILLISECONDS)
                .setBody(authEnvelopeJson(accessToken = "access-after-cancel", refreshToken = "refresh-after-cancel")),
        )

        val callerJob = launch(Dispatchers.Default) {
            repository.refreshSession()
        }
        delay(40)
        callerJob.cancel()
        callerJob.join()

        assertEquals("access-after-cancel", tokenStore.readSession()?.accessToken)
        assertEquals("refresh-after-cancel", tokenStore.readSession()?.refreshToken)
    }

    @Test
    fun logoutSendsBearerTokenAndClearsLocalStore() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"req-out"}}"""),
        )

        val result = repository.logout()
        assertTrue(result.serverRevoked)
        assertNull(result.warningMessage)
        assertNull(tokenStore.readSession())

        val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", recorded.path)
        assertEquals("Bearer access-live", recorded.getHeader("Authorization"))
    }

    @Test
    fun logoutRefreshesExpiredAccessTokenAndRetriesServerLogout() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-expired",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-still-valid",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"req-1"}}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(authEnvelopeJson(accessToken = "access-refreshed", refreshToken = "refresh-rotated")),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"req-out"}}"""),
        )

        val result = repository.logout()
        assertTrue(result.serverRevoked)
        assertNull(result.warningMessage)
        assertNull(tokenStore.readSession())

        val firstLogout = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", firstLogout.path)
        assertEquals("Bearer access-expired", firstLogout.getHeader("Authorization"))

        val refreshReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/refresh", refreshReq.path)

        val retryLogout = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", retryLogout.path)
        assertEquals("Bearer access-refreshed", retryLogout.getHeader("Authorization"))
    }

    @Test
    fun logoutReportsWarningWhenExpiredAccessTokenCannotBeRefreshedDueToServerError() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-expired",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-still-valid",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody(""))
        server.enqueue(MockResponse().setResponseCode(503).setBody(""))

        val result = repository.logout()
        assertEquals(false, result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutTreatsSessionAsRevokedWhenBothLogoutAndRefreshReturn401() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-revoked",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-revoked",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody(""))
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"INVALID_REFRESH_TOKEN","message":"登录已过期","details":[]},"meta":{"request_id":"req-2"}}"""),
        )

        val result = repository.logout()
        assertTrue(result.serverRevoked)
        assertNull(result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun loginValidatesPasswordByUnicodeCodePointsNotUtf16CodeUnits() = runTest {
        val runnerEmoji = "\uD83C\uDFC3" // U+1F3C3: 1 code point, 2 UTF-16 code units

        // 11 code points (22 UTF-16 code units): too short (< 12 code points).
        val tooShort = runnerEmoji.repeat(11)
        assertEquals(22, tooShort.length)
        assertEquals(11, tooShort.codePointCount(0, tooShort.length))
        val shortResult = repository.login(serverUrl, "runner@example.test", tooShort)
        assertTrue(shortResult is LoginResult.Failure)
        assertEquals(0, server.requestCount)

        // 129 code points (258 UTF-16 code units): too long (> 128 code points).
        val tooLong = runnerEmoji.repeat(129)
        assertEquals(258, tooLong.length)
        assertEquals(129, tooLong.codePointCount(0, tooLong.length))
        val longResult = repository.login(serverUrl, "runner@example.test", tooLong)
        assertTrue(longResult is LoginResult.Failure)
        assertEquals(0, server.requestCount)

        // 12, 65 (130 UTF-16 units), and 128 code points (256 UTF-16 units) must all be accepted
        // and transmitted verbatim to /api/v1/mobile/auth/login.
        for (count in listOf(12, 65, 128)) {
            val password = runnerEmoji.repeat(count)
            assertEquals(count * 2, password.length)
            assertEquals(count, password.codePointCount(0, password.length))
            server.enqueue(MockResponse().setResponseCode(200).setBody(authEnvelopeJson()))

            val result = repository.login(serverUrl, "runner@example.test", password)
            assertTrue("Expected login success for $count non-BMP code points", result is LoginResult.Success)
            val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("/api/v1/mobile/auth/login", recorded.path)
            val payload = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
            assertEquals(password, payload["password"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun delayedRefreshStartedBeforeLogout503CannotWriteCredentialsBack() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-initial",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-initial",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/mobile/auth/refresh" -> {
                    refreshInFlight.countDown()
                    assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(authEnvelopeJson(accessToken = "access-stale-rotated", refreshToken = "refresh-stale-rotated"))
                }
                "/api/v1/mobile/auth/logout" -> {
                    MockResponse().setResponseCode(503).setBody("")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val refreshDeferred = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue("Refresh request did not reach server", refreshInFlight.await(5, TimeUnit.SECONDS))

        // Logout runs and completes with 503 while refresh is still in flight.
        val logoutResult = repository.logout()
        assertFalse(logoutResult.serverRevoked)
        assertNull("Storage must be cleared immediately on logout", tokenStore.readSession())

        // Now allow the stale in-flight refresh to finish with a 200 rotated session.
        releaseRefresh.countDown()
        val refreshResult = refreshDeferred.await()

        assertTrue("Stale refresh must not succeed after logout", refreshResult is RefreshResult.SessionExpired)
        assertNull("Stale refresh must never write rotated credentials back after logout", tokenStore.readSession())
    }

    @Test
    fun delayedRefreshStartedBeforeSuccessfulLogoutCannotWriteCredentialsBack() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-initial",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-initial",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/mobile/auth/refresh" -> {
                    refreshInFlight.countDown()
                    assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(authEnvelopeJson(accessToken = "access-stale-rotated", refreshToken = "refresh-stale-rotated"))
                }
                "/api/v1/mobile/auth/logout" -> {
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"req-out"}}""")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val refreshDeferred = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue(refreshInFlight.await(5, TimeUnit.SECONDS))

        val logoutResult = repository.logout()
        assertTrue(logoutResult.serverRevoked)
        assertNull(tokenStore.readSession())

        releaseRefresh.countDown()
        val refreshResult = refreshDeferred.await()

        assertTrue(refreshResult is RefreshResult.SessionExpired)
        assertNull("Storage must remain cleared after delayed refresh settles", tokenStore.readSession())
    }

    @Test
    fun delayedRefreshRacingLogoutAllDevicesHandsOffRotatedTokenAndRevokesAllDevices() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-initial",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-initial",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val firstLogoutDone = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        val recordedLog = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                val auth = request.getHeader("Authorization")
                return when (request.path) {
                    "/api/v1/mobile/auth/refresh" -> {
                        val payload = Json.parseToJsonElement(body).jsonObject
                        recordedLog.add("refresh:${payload["refresh_token"]!!.jsonPrimitive.content}")
                        refreshInFlight.countDown()
                        assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(authEnvelopeJson(accessToken = "access-rotated", refreshToken = "refresh-rotated"))
                    }
                    "/api/v1/mobile/auth/logout" -> {
                        val payload = Json.parseToJsonElement(body).jsonObject
                        val revokeAll = payload["revoke_all_devices"]!!.jsonPrimitive.boolean
                        recordedLog.add("logout:$auth:$revokeAll")
                        if (auth == "Bearer access-initial") {
                            firstLogoutDone.countDown()
                            MockResponse()
                                .setResponseCode(401)
                                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"r1"}}""")
                        } else if (auth == "Bearer access-rotated" && revokeAll) {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r2"}}""")
                        } else {
                            MockResponse().setResponseCode(400)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val refreshDeferred = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue(refreshInFlight.await(5, TimeUnit.SECONDS))

        val logoutDeferred = async(Dispatchers.IO) { repository.logout(revokeAllDevices = true) }
        assertTrue(firstLogoutDone.await(5, TimeUnit.SECONDS))

        // Release the delayed refresh; it must hand off access-rotated to logout(true)
        // instead of issuing logout(false) or causing logout(true) to replay refresh-initial.
        releaseRefresh.countDown()

        val refreshResult = refreshDeferred.await()
        val logoutResult = logoutDeferred.await()

        assertTrue(refreshResult is RefreshResult.SessionExpired)
        assertTrue(logoutResult.serverRevoked)
        assertNull(logoutResult.warningMessage)
        assertNull(tokenStore.readSession())
        assertEquals(
            listOf(
                "refresh:refresh-initial",
                "logout:Bearer access-initial:true",
                "logout:Bearer access-rotated:true",
            ),
            recordedLog.toList(),
        )
    }

    @Test
    fun delayedRefreshRacingLogoutAllDevicesReportsFailureWhenRotatedLogoutReturns401() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-initial",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-initial",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val firstLogoutDone = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/mobile/auth/refresh" -> {
                    refreshInFlight.countDown()
                    assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(authEnvelopeJson(accessToken = "access-rotated", refreshToken = "refresh-rotated"))
                }
                "/api/v1/mobile/auth/logout" -> {
                    if (request.getHeader("Authorization") == "Bearer access-initial") {
                        firstLogoutDone.countDown()
                    }
                    MockResponse()
                        .setResponseCode(401)
                        .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"r1"}}""")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val refreshDeferred = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue(refreshInFlight.await(5, TimeUnit.SECONDS))

        val logoutDeferred = async(Dispatchers.IO) { repository.logout(revokeAllDevices = true) }
        assertTrue(firstLogoutDone.await(5, TimeUnit.SECONDS))
        releaseRefresh.countDown()

        val refreshResult = refreshDeferred.await()
        val logoutResult = logoutDeferred.await()

        assertTrue(refreshResult is RefreshResult.SessionExpired)
        assertFalse("Must not claim all devices revoked when rotated logout returns 401", logoutResult.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, logoutResult.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutAllDevicesDoesNotClaimSuccessWhenRefreshReturnsInvalidRefreshToken401() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-expired",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-revoked",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody(""))
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"INVALID_REFRESH_TOKEN","message":"登录已过期","details":[]},"meta":{"request_id":"r2"}}"""),
        )

        val result = repository.logout(revokeAllDevices = true)
        assertFalse("Current refresh 401 cannot confirm other devices were revoked", result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutCurrentDeviceDoesNotClaimSuccessOnGeneral401FromRefresh() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-expired",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody(""))
        // General 401 without INVALID_REFRESH_TOKEN (e.g., gateway/auth middleware 401).
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"未授权","details":[]},"meta":{"request_id":"r2"}}"""),
        )

        val result = repository.logout(revokeAllDevices = false)
        assertFalse("General 401 on refresh must not be misclassified as confirmed revocation", result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutDoesNotClaimSuccessWhenRetriedLogoutReturns401() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-expired",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody(""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(authEnvelopeJson(accessToken = "access-refreshed", refreshToken = "refresh-rotated")),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"未授权","details":[]},"meta":{"request_id":"r3"}}"""),
        )

        val result = repository.logout(revokeAllDevices = false)
        assertFalse("Retried logout 401 must not be misclassified as confirmed revocation", result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutCurrentDeviceFollowedByLogoutAllDevicesAttemptsHttpAndNeverFalselyClaimsSuccess() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        // 1) logout(false) succeeds and revokes current device token family on server.
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r1"}}"""),
        )
        // 2) Subsequent logout(true) MUST still attempt HTTP; server rejects revoked access + refresh tokens.
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"r2"}}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"data":null,"error":{"code":"INVALID_REFRESH_TOKEN","message":"登录已过期","details":[]},"meta":{"request_id":"r3"}}"""),
        )

        val currentDeviceResult = repository.logout(revokeAllDevices = false)
        assertTrue(currentDeviceResult.serverRevoked)
        assertNull(tokenStore.readSession())

        val allDevicesResult = repository.logout(revokeAllDevices = true)
        assertFalse(
            "All-device logout after current-device logout must not report serverRevoked=true without confirmation",
            allDevicesResult.serverRevoked,
        )
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, allDevicesResult.warningMessage)

        val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", req1.path)
        assertFalse(Json.parseToJsonElement(req1.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)

        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", req2.path)
        assertEquals("Bearer access-live", req2.getHeader("Authorization"))
        assertTrue(Json.parseToJsonElement(req2.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)

        val req3 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/refresh", req3.path)
    }

    @Test
    fun logoutCurrentDevice503FollowedByLogoutAllDevicesPreservesCredentialsAndConfirmsAllDevices() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(503).setBody(""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r2"}}"""),
        )

        val first = repository.logout(revokeAllDevices = false)
        assertFalse(first.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, first.warningMessage)
        assertNull("Local store must still be cleared immediately", tokenStore.readSession())

        val second = repository.logout(revokeAllDevices = true)
        assertTrue(second.serverRevoked)
        assertNull(second.warningMessage)

        val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertFalse(Json.parseToJsonElement(req1.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)
        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("Bearer access-live", req2.getHeader("Authorization"))
        assertTrue(Json.parseToJsonElement(req2.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)

        // Calling logout(true) again within the same confirmed epoch returns true without extra HTTP.
        val third = repository.logout(revokeAllDevices = true)
        assertTrue(third.serverRevoked)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun concurrentLogoutCurrentDeviceAndLogoutAllDevicesAttemptsHttpAndRespectsActualServerOutcome() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val currentLogoutInFlight = CountDownLatch(1)
        val allLogoutInFlight = CountDownLatch(1)
        val releaseCurrentLogout = CountDownLatch(1)
        val releaseAllLogout = CountDownLatch(1)
        val recordedLog = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when (request.path) {
                    "/api/v1/mobile/auth/logout" -> {
                        val revokeAll = Json.parseToJsonElement(body).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean
                        recordedLog.add("logout:$revokeAll")
                        if (!revokeAll) {
                            currentLogoutInFlight.countDown()
                            assertTrue(releaseCurrentLogout.await(5, TimeUnit.SECONDS))
                            MockResponse()
                                .setResponseCode(200)
                                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r1"}}""")
                        } else {
                            allLogoutInFlight.countDown()
                            assertTrue(releaseAllLogout.await(5, TimeUnit.SECONDS))
                            // Current-device logout already revoked this token family on server.
                            MockResponse()
                                .setResponseCode(401)
                                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"r2"}}""")
                        }
                    }
                    "/api/v1/mobile/auth/refresh" -> {
                        recordedLog.add("refresh")
                        MockResponse()
                            .setResponseCode(401)
                            .setBody("""{"data":null,"error":{"code":"INVALID_REFRESH_TOKEN","message":"登录已过期","details":[]},"meta":{"request_id":"r3"}}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val currentDeferred = async(Dispatchers.IO) { repository.logout(revokeAllDevices = false) }
        assertTrue(currentLogoutInFlight.await(5, TimeUnit.SECONDS))

        // Start concurrent logout(true) while logout(false) is still in flight; it must still send HTTP.
        val allDeferred = async(Dispatchers.IO) { repository.logout(revokeAllDevices = true) }
        assertTrue(allLogoutInFlight.await(5, TimeUnit.SECONDS))

        releaseCurrentLogout.countDown()
        val currentResult = currentDeferred.await()
        releaseAllLogout.countDown()
        val allResult = allDeferred.await()

        assertTrue(currentResult.serverRevoked)
        assertFalse("Concurrent logout(true) must not claim success when server rejected it", allResult.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, allResult.warningMessage)
        assertTrue(recordedLog.contains("logout:false"))
        assertTrue(recordedLog.contains("logout:true"))
        assertNull(tokenStore.readSession())
    }

    @Test
    fun concurrentLogoutAllDevicesCanConfirmWhileLogoutCurrentDeviceIsInFlight() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val currentLogoutInFlight = CountDownLatch(1)
        val releaseCurrentLogout = CountDownLatch(1)
        val recordedLog = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when (request.path) {
                    "/api/v1/mobile/auth/logout" -> {
                        val revokeAll = Json.parseToJsonElement(body).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean
                        recordedLog.add("logout:$revokeAll")
                        if (!revokeAll) {
                            currentLogoutInFlight.countDown()
                            assertTrue(releaseCurrentLogout.await(5, TimeUnit.SECONDS))
                            // All-device logout already revoked the session on server.
                            MockResponse()
                                .setResponseCode(401)
                                .setBody("""{"data":null,"error":{"code":"AUTH_REQUIRED","message":"登录已过期","details":[]},"meta":{"request_id":"r1"}}""")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r2"}}""")
                        }
                    }
                    "/api/v1/mobile/auth/refresh" -> {
                        recordedLog.add("refresh")
                        MockResponse().setResponseCode(500)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val currentDeferred = async(Dispatchers.IO) { repository.logout(revokeAllDevices = false) }
        assertTrue(currentLogoutInFlight.await(5, TimeUnit.SECONDS))

        val allResult = repository.logout(revokeAllDevices = true)
        assertTrue(allResult.serverRevoked)
        assertNull(allResult.warningMessage)

        releaseCurrentLogout.countDown()
        val currentResult = currentDeferred.await()

        assertTrue(currentResult.serverRevoked)
        assertEquals(listOf("logout:false", "logout:true"), recordedLog.toList())
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutAllDevicesWithNoSessionNeverClaimsSuccessWithoutServerConfirmation() = runTest {
        val result = repository.logout(revokeAllDevices = true)
        assertFalse(result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, result.warningMessage)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun delayedRefreshAfterUnconfirmedLogoutAllDevicesAndFreshLoginNeverRevokesNewSession() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-old",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        val recordedLog = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                val auth = request.getHeader("Authorization")
                return when (request.path) {
                    "/api/v1/mobile/auth/refresh" -> {
                        val token = Json.parseToJsonElement(body).jsonObject["refresh_token"]!!.jsonPrimitive.content
                        recordedLog.add("refresh:$token")
                        refreshInFlight.countDown()
                        assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(authEnvelopeJson(accessToken = "access-old-rotated", refreshToken = "refresh-old-rotated"))
                    }
                    "/api/v1/mobile/auth/logout" -> {
                        val revokeAll = Json.parseToJsonElement(body).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean
                        recordedLog.add("logout:$auth:$revokeAll")
                        MockResponse().setResponseCode(503).setBody("")
                    }
                    "/api/v1/mobile/auth/login" -> {
                        recordedLog.add("login")
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(authEnvelopeJson(accessToken = "access-fresh-login", refreshToken = "refresh-fresh-login"))
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // 1) Old refresh starts and blocks in flight.
        val delayedRefresh = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue(refreshInFlight.await(5, TimeUnit.SECONDS))

        // 2) logout(true) hits 503 and returns unconfirmed to the caller.
        val logoutResult = repository.logout(revokeAllDevices = true)
        assertFalse(logoutResult.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, logoutResult.warningMessage)
        assertNull(tokenStore.readSession())

        // 3) User signs in again and establishes a fresh session.
        val loginResult = repository.login(serverUrl, "runner@example.test", "correct-horse-battery-staple")
        assertTrue(loginResult is LoginResult.Success)
        val freshSession = (loginResult as LoginResult.Success).session
        assertEquals("access-fresh-login", freshSession.accessToken)
        assertEquals(freshSession, tokenStore.readSession())

        // 4) Delayed refresh from the old epoch now completes with 200.
        releaseRefresh.countDown()
        val refreshResult = delayedRefresh.await()

        assertTrue(refreshResult is RefreshResult.SessionExpired)
        assertEquals("Fresh login session must remain intact on disk", freshSession, tokenStore.readSession())
        assertEquals(
            "Delayed refresh after returned logout(true) must never fire a post-return logout that revokes the fresh login",
            listOf(
                "refresh:refresh-old",
                "logout:Bearer access-old:true",
                "login",
            ),
            recordedLog.toList(),
        )
    }

    @Test
    fun delayedRefreshAfterUnconfirmedLogoutAllDevicesDoesNotAutoLogoutAndFeedsExplicitRetry() = runBlocking {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-old",
                accessExpiresAt = "2026-12-02T13:00:00Z",
                refreshToken = "refresh-old",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )

        val refreshInFlight = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        val recordedLog = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                val auth = request.getHeader("Authorization")
                return when (request.path) {
                    "/api/v1/mobile/auth/refresh" -> {
                        recordedLog.add("refresh")
                        refreshInFlight.countDown()
                        assertTrue(releaseRefresh.await(5, TimeUnit.SECONDS))
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(authEnvelopeJson(accessToken = "access-rotated", refreshToken = "refresh-rotated"))
                    }
                    "/api/v1/mobile/auth/logout" -> {
                        val revokeAll = Json.parseToJsonElement(body).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean
                        recordedLog.add("logout:$auth:$revokeAll")
                        if (auth == "Bearer access-old") {
                            MockResponse().setResponseCode(503).setBody("")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"r2"}}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val delayedRefresh = async(Dispatchers.IO) { repository.refreshSession() }
        assertTrue(refreshInFlight.await(5, TimeUnit.SECONDS))

        val firstLogout = repository.logout(revokeAllDevices = true)
        assertFalse(firstLogout.serverRevoked)

        // Release delayed refresh; it must NOT send any background post-return /logout.
        releaseRefresh.countDown()
        val refreshResult = delayedRefresh.await()
        assertTrue(refreshResult is RefreshResult.SessionExpired)
        assertNull(tokenStore.readSession())
        assertEquals(
            listOf("refresh", "logout:Bearer access-old:true"),
            recordedLog.toList(),
        )

        // An explicit caller retry of logout(true) uses the rotated access token and succeeds.
        val retryLogout = repository.logout(revokeAllDevices = true)
        assertTrue(retryLogout.serverRevoked)
        assertNull(retryLogout.warningMessage)
        assertEquals(
            listOf(
                "refresh",
                "logout:Bearer access-old:true",
                "logout:Bearer access-rotated:true",
            ),
            recordedLog.toList(),
        )
    }

    @Test
    fun logoutClearsLocalStoreEvenWhenServerFails() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(MockResponse().setResponseCode(500).setBody(""))

        val result = repository.logout()
        assertNull(tokenStore.readSession())
        assertEquals(false, result.serverRevoked)
    }

    @Test
    fun logoutAllDevicesWithHttp200LoggedOutFalseReportsUnconfirmedAndDoesNotCacheConfirmation() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":false},"error":null,"meta":{"request_id":"req-false"}}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":true},"error":null,"meta":{"request_id":"req-true"}}"""),
        )

        val first = repository.logout(revokeAllDevices = true)
        assertFalse("HTTP 200 with logged_out=false must not report serverRevoked=true", first.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, first.warningMessage)
        assertNull(tokenStore.readSession())

        // Confirmation must NOT have been cached: a subsequent retry must issue HTTP and confirm on true.
        val retry = repository.logout(revokeAllDevices = true)
        assertTrue(retry.serverRevoked)
        assertNull(retry.warningMessage)
        assertEquals(2, server.requestCount)

        val req1 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", req1.path)
        assertTrue(Json.parseToJsonElement(req1.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)

        val req2 = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/mobile/auth/logout", req2.path)
        assertTrue(Json.parseToJsonElement(req2.body.readUtf8()).jsonObject["revoke_all_devices"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun logoutCurrentDeviceWithHttp200LoggedOutFalseReportsUnconfirmed() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"logged_out":false},"error":null,"meta":{"request_id":"req-false"}}"""),
        )

        val result = repository.logout(revokeAllDevices = false)
        assertFalse(result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_SERVER_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }

    @Test
    fun logoutWithHttp200MissingLoggedOutFieldReportsUnconfirmed() = runTest {
        tokenStore.saveSession(
            StoredAuthSession(
                serverUrl = serverUrl,
                accessToken = "access-live",
                accessExpiresAt = "2026-12-02T14:30:00Z",
                refreshToken = "refresh-live",
                refreshExpiresAt = "2027-03-02T14:00:00Z",
                user = MobileUser("11111111-1111-1111-1111-111111111111", "runner@example.test", "runner1", "Runner One"),
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{},"error":null,"meta":{"request_id":"req-missing"}}"""),
        )

        val result = repository.logout(revokeAllDevices = true)
        assertFalse("Missing logged_out field must not default to true", result.serverRevoked)
        assertEquals(MobileAuthRepository.LOGOUT_ALL_DEVICES_WARNING, result.warningMessage)
        assertNull(tokenStore.readSession())
    }
}
