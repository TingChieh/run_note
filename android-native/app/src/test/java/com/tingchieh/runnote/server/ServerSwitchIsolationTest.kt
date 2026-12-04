package com.tingchieh.runnote.server

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.auth.AeadCipherEngine
import com.tingchieh.runnote.auth.AuthApiException
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.auth.RestoreResult
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.data.AuthorizedCompanionRepository
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.OkHttpCompanionApi
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.recording.OkHttpRecordingUploadApi
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.testing.inMemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.util.UUID

/** Reversible stand-in for the Android Keystore AEAD; the vault file itself is real. */
private class XorCipherEngine : AeadCipherEngine {
    override fun encrypt(plaintext: ByteArray) = ByteArray(plaintext.size) { (plaintext[it].toInt() xor 0x5A).toByte() }
    override fun decrypt(ciphertext: ByteArray) = encrypt(ciphertext)
}

/**
 * The whole switch with the production pieces wired as in RunNoteApplication — the real token
 * vault file, Room offline cache, cache-guarding store, auth repository, the shared guarded HTTP
 * client and every API client on it — against two local fake servers. No real network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ServerSwitchIsolationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val oldServer = MockWebServer()
    private val newServer = MockWebServer()
    private lateinit var oldUrl: String
    private lateinit var newUrl: String
    private lateinit var prefs: SharedPreferences
    private lateinit var vaultFile: File
    private lateinit var cache: AccountCacheStore

    private lateinit var store: ServerConfigStore
    private lateinit var client: OkHttpClient
    private lateinit var authRepository: MobileAuthRepository
    private lateinit var switcher: ServerSwitcher

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        oldServer.start(InetAddress.getByName("127.0.0.1"), 0)
        newServer.start(InetAddress.getByName("127.0.0.1"), 0)
        oldUrl = "http://127.0.0.1:${oldServer.port}"
        newUrl = "http://127.0.0.1:${newServer.port}"
        prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("server_switch_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        vaultFile = File(tempFolder.root, "vault.bin")
        cache = inMemoryCache().first
        buildGraph()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        oldServer.shutdown()
        newServer.shutdown()
    }

    /** The app graph as RunNoteApplication builds it; called again to simulate a process restart. */
    private fun buildGraph() {
        // The "official" build default is the old server here; the user switches to a self-hosted one.
        val config = SharedPreferencesServerConfigStore(prefs, officialUrl = oldUrl, allowLoopbackHttp = true)
        store = config
        client = runNoteHttpClient { config.config.value.url }
        authRepository = MobileAuthRepository(
            api = OkHttpMobileAuthApi(client, Dispatchers.Unconfined),
            tokenStore = CacheGuardingTokenStore(KeystoreTokenStore(vaultFile, XorCipherEngine()), cache),
            deviceLabel = "Test",
            clientVersion = "2.7.3",
            allowDebugLoopbackHttp = true,
            effectiveServerUrl = { config.config.value.url },
        )
        switcher = ServerSwitcher(config, listOf({ authRepository.clearAllLocalData() }, { cache.purge() }))
    }

    private fun authBody(userId: String, access: String) = """
        {"data":{"token_type":"Bearer","access_token":"$access","access_expires_at":"2099-01-01T00:00:00Z",
        "refresh_token":"refresh-$access","refresh_expires_at":"2099-01-01T00:00:00Z",
        "user":{"id":"$userId","email":"$userId@example.test","username":"$userId","display_name":"U"}},
        "error":null,"meta":{"request_id":"r"}}
    """.trimIndent()

    private val summaryBody = """
        {"data":{"activity_count":1,"distance_m":"5000.0","activity_days":1,"duration_sum_seconds":"1500.0",
        "known_duration_count":1,"missing_duration_count":0,"pace_eligible_count":1,
        "pace_eligible_distance_m":"5000.0","avg_pace_seconds_per_km":"300.0","quality_warning_count":0},
        "error":null,"meta":{"request_id":"r"}}
    """.trimIndent()

    private fun newViewModel() = AuthViewModel(
        repository = authRepository,
        defaultServerUrl = store.config.value.url,
        autoRestore = false,
        effectiveServerUrl = { store.config.value.url },
        serverSwitcher = switcher,
    )

    private fun signInToOldServerAndCacheData(vm: AuthViewModel): AuthUiState.Authenticated {
        oldServer.enqueue(MockResponse().setBody(authBody("old-user", "old-access")))
        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        vm.submitLogin()
        val signedIn = vm.uiState.value as AuthUiState.Authenticated
        assertEquals(oldUrl, signedIn.session.serverUrl)
        assertEquals("/api/v1/mobile/auth/login", oldServer.takeRequest().path)

        val lease = requireNotNull(cache.currentLease())
        cache.writeSnapshot(lease, "summary", SummaryData.serializer(), SummaryData(1, 5_000.0, 1, 1_500.0, 1, 0, 1, 5_000.0, 300.0, 0))
        assertTrue(vaultFile.exists())
        return signedIn
    }

    @Test
    fun switchingClearsSessionVaultAndOfflineCacheAndForcesLoginOnTheNewServer() {
        val vm = newViewModel()
        val signedIn = signInToOldServerAndCacheData(vm)
        val oldLease = requireNotNull(cache.currentLease())
        val oldStoreOwner = vm.companionViewModelStoreOwner

        assertTrue(vm.switchServer(newUrl))

        // Credentials: no session, and the vault file (incl. the remembered server) is gone.
        assertNull(authRepository.currentSession())
        assertFalse("vault file must be deleted", vaultFile.exists())
        assertNull(authRepository.offlineSessionWithEpoch())
        // Offline cache: the old account's lease is dead and nothing can be read back.
        assertFalse(cache.isCurrent(oldLease))
        assertNull(cache.currentLease())
        assertNull(cache.readSnapshot(oldLease, "summary", SummaryData.serializer()))
        // Session-scoped ViewModels are dropped, and the UI is on login for the new server.
        assertNotSame(oldStoreOwner, vm.companionViewModelStoreOwner)
        val login = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals(newUrl, login.serverUrl)
        assertEquals("已切换服务器，请重新登录", login.noticeMessage)
        assertEquals(ServerConfig(newUrl, ServerSource.CUSTOM), store.config.value)
        assertFalse(store.switchPending)

        // Every request layer that still holds the old URL or token is refused before the network.
        val requestsBefore = oldServer.requestCount
        val old = signedIn.session
        runBlocking {
            try {
                OkHttpCompanionApi(client).getSummary(old.serverUrl, old.accessToken)
                fail("companion read reached the old server")
            } catch (_: CompanionApiException.NetworkError) {
            }
            try {
                OkHttpRecordingUploadApi(client).uploadGpx(
                    old.serverUrl,
                    old.accessToken,
                    old.user.id,
                    RecordingUploadRequest(UUID.randomUUID().toString(), "Asia/Shanghai", "<gpx/>"),
                )
                fail("recording upload reached the old server")
            } catch (_: RecordingUploadException.Network) {
            }
            try {
                OkHttpMobileAuthApi(client).refresh(old.serverUrl, old.refreshToken, "2.7.3")
                fail("token refresh reached the old server")
            } catch (_: AuthApiException.NetworkError) {
            }
        }
        assertThrows(ServerMismatchException::class.java) {
            client.newCall(Request.Builder().url("$oldUrl/api/v1/me").build()).execute()
        }
        assertEquals("no request may reach the previous server", requestsBefore, oldServer.requestCount)

        // Login and data now go to the new server only.
        newServer.enqueue(MockResponse().setBody(authBody("new-user", "new-access")))
        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        vm.submitLogin()
        val relogged = vm.uiState.value as AuthUiState.Authenticated
        assertEquals(newUrl, relogged.session.serverUrl)
        assertEquals("/api/v1/mobile/auth/login", newServer.takeRequest().path)

        newServer.enqueue(MockResponse().setBody(summaryBody))
        val repository = AuthorizedCompanionRepository(OkHttpCompanionApi(client, Dispatchers.Unconfined), authRepository)
        runBlocking { assertEquals(1, repository.getSummary().activityCount) }
        val summaryRequest = newServer.takeRequest()
        assertTrue(summaryRequest.path!!.startsWith("/api/v1/statistics/summary"))
        assertEquals("Bearer new-access", summaryRequest.getHeader("Authorization"))
        assertEquals(requestsBefore, oldServer.requestCount)

        // After a restart the new server is still the effective one and nothing old comes back.
        buildGraph()
        assertEquals(newUrl, store.config.value.url)
        assertEquals(newUrl, authRepository.currentSession()?.serverUrl)
    }

    @Test
    fun restoringTheOfficialDefaultStartsCleanToo() {
        val vm = newViewModel()
        assertTrue(vm.switchServer(newUrl))
        newServer.enqueue(MockResponse().setBody(authBody("self-hosted-user", "custom-access")))
        vm.onEmailChange("runner@example.test")
        vm.onPasswordChange("valid-password-12345")
        vm.submitLogin()
        assertTrue(vm.uiState.value is AuthUiState.Authenticated)
        val customLease = requireNotNull(cache.currentLease())
        cache.writeSnapshot(customLease, "summary", SummaryData.serializer(), SummaryData(9, 1.0, 1, 1.0, 1, 0, 1, 1.0, 1.0, 0))

        assertTrue(vm.switchServer(null))

        assertEquals(ServerConfig(oldUrl, ServerSource.OFFICIAL), store.config.value)
        assertNull(authRepository.currentSession())
        assertFalse(vaultFile.exists())
        assertNull(cache.readSnapshot(customLease, "summary", SummaryData.serializer()))
        assertEquals(oldUrl, (vm.uiState.value as AuthUiState.Unauthenticated).serverUrl)

        buildGraph()
        assertEquals(ServerSource.OFFICIAL, store.config.value.source)
        assertNull(authRepository.currentSession())
        assertTrue(runBlocking { authRepository.restoreSession() } is RestoreResult.Unauthenticated)
    }

    @Test
    fun interruptedSwitchIsFinishedAtNextLaunchBeforeAnythingIsRead() {
        val vm = newViewModel()
        signInToOldServerAndCacheData(vm)
        val oldLease = requireNotNull(cache.currentLease())

        // The process dies right after the new URL and the marker were written.
        store.beginSwitch(newUrl)

        buildGraph()
        assertTrue(store.switchPending)
        assertTrue(switcher.finishPendingSwitch())
        assertFalse(store.switchPending)
        assertFalse(vaultFile.exists())
        assertFalse(cache.isCurrent(oldLease))
        assertNull(authRepository.currentSession())
    }

    @Test
    fun aSessionForAnotherServerIsNeverRestoredEvenWithoutTheMarker() {
        val vm = newViewModel()
        signInToOldServerAndCacheData(vm)
        // Config changed without the clean-up (e.g. cleared marker): the guard in the repository
        // still refuses the old credentials instead of refreshing them against any server.
        store.beginSwitch(newUrl)
        store.completeSwitch()
        buildGraph()

        val requests = oldServer.requestCount + newServer.requestCount
        assertTrue(runBlocking { authRepository.restoreSession() } is RestoreResult.Unauthenticated)
        assertNull(authRepository.currentSession())
        assertNull(authRepository.offlineSessionWithEpoch())
        assertEquals(requests, oldServer.requestCount + newServer.requestCount)
    }

    @Test
    fun loginInFlightAcrossASwitchDoesNotPersistTheOldServersSession() {
        val repository = authRepository
        // The switch lands while the old server is answering the login.
        oldServer.dispatcher = object : okhttp3.mockwebserver.QueueDispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                store.beginSwitch(newUrl)
                return super.dispatch(request)
            }
        }
        oldServer.enqueue(MockResponse().setBody(authBody("old-user", "late-access")))
        val result = runBlocking { repository.login(oldUrl, "runner@example.test", "valid-password-12345") }
        assertTrue(result is com.tingchieh.runnote.auth.LoginResult.Failure)
        assertNull(repository.currentSession())
    }

    @Test
    fun sharedClientKeepsNoCookiesOrHttpCacheToLeakAcrossServers() {
        assertEquals(CookieJar.NO_COOKIES, client.cookieJar)
        assertNull(client.cache)
        assertTrue(client.interceptors.any { it is ServerOriginGuard })
        assertFalse(client.followRedirects)
    }
}
