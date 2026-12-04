package com.tingchieh.runnote.server

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.auth.AeadCipherEngine
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.KeystoreTokenStore
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheDatabase
import com.tingchieh.runnote.cache.CacheGuardingTokenStore
import com.tingchieh.runnote.testing.synced
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress

private class XorTestCipher : AeadCipherEngine {
    override fun encrypt(plaintext: ByteArray) = ByteArray(plaintext.size) { (plaintext[it].toInt() xor 0x3C).toByte() }
    override fun decrypt(ciphertext: ByteArray) = encrypt(ciphertext)
}

/**
 * Fault injection for the switch clean-up: the on-disk Room cache is made write-protected with
 * `PRAGMA query_only = ON` (re-applied after every simulated process restart, i.e. a persistent
 * failure), with the real vault file, cache-guarding store, repository, ViewModel and two local fake
 * servers wired as in RunNoteApplication.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ServerSwitchCleanupFailureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val oldServer = MockWebServer()
    private val newServer = MockWebServer()
    private lateinit var oldUrl: String
    private lateinit var newUrl: String
    private lateinit var prefs: SharedPreferences
    private lateinit var vaultFile: File
    private lateinit var dbFile: File

    private var database: CacheDatabase? = null
    private lateinit var cache: AccountCacheStore
    private lateinit var store: ServerConfigStore
    private lateinit var repository: MobileAuthRepository
    private lateinit var switcher: ServerSwitcher

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        oldServer.start(InetAddress.getByName("127.0.0.1"), 0)
        newServer.start(InetAddress.getByName("127.0.0.1"), 0)
        oldUrl = "http://127.0.0.1:${oldServer.port}"
        newUrl = "http://127.0.0.1:${newServer.port}"
        prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("server_switch_cleanup_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        vaultFile = File(tempFolder.root, "vault.bin")
        dbFile = File(tempFolder.root, "cache.db")
        launch(writeProtected = false)
    }

    @After
    fun tearDown() {
        database?.close()
        Dispatchers.resetMain()
        oldServer.shutdown()
        newServer.shutdown()
    }

    /**
     * A (re)start of the process: the graph as RunNoteApplication builds it, then the
     * `finishPendingSwitch()` that `onCreate` runs. Returns that result.
     */
    private fun launch(writeProtected: Boolean): Boolean {
        database?.close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), CacheDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()
        database = db
        setWriteProtected(writeProtected)
        cache = AccountCacheStore(db)
        val config = SharedPreferencesServerConfigStore(prefs, officialUrl = oldUrl, allowLoopbackHttp = true)
        store = config
        val client = runNoteHttpClient { config.config.value.url }
        repository = MobileAuthRepository(
            api = OkHttpMobileAuthApi(client, Dispatchers.Unconfined),
            tokenStore = CacheGuardingTokenStore(KeystoreTokenStore(vaultFile, XorTestCipher()), cache),
            deviceLabel = "Test",
            clientVersion = "2.7.3",
            allowDebugLoopbackHttp = true,
            effectiveServerUrl = { config.config.value.url },
        )
        switcher = ServerSwitcher(config, listOf({ repository.clearAllLocalData() }, { cache.purgeOrThrow() }))
        return switcher.finishPendingSwitch()
    }

    /** SQLite write protection on the cache connection (per connection: re-applied after reopening). */
    private fun setWriteProtected(on: Boolean) {
        requireNotNull(database).openHelper.writableDatabase
            .query("PRAGMA query_only = ${if (on) "ON" else "OFF"}").use { it.moveToFirst() }
    }

    private fun cachedRows(): Int =
        requireNotNull(database).openHelper.readableDatabase.query(
            "SELECT (SELECT COUNT(*) FROM cached_activities) + (SELECT COUNT(*) FROM cached_snapshots) + " +
                "(SELECT COUNT(*) FROM sync_state)",
        ).use { it.moveToFirst(); it.getInt(0) }

    private fun cachedActivities(): Int =
        requireNotNull(database).openHelper.readableDatabase.query("SELECT COUNT(*) FROM cached_activities")
            .use { it.moveToFirst(); it.getInt(0) }

    private fun authBody(userId: String, access: String) = """
        {"data":{"token_type":"Bearer","access_token":"$access","access_expires_at":"2099-01-01T00:00:00Z",
        "refresh_token":"refresh-$access","refresh_expires_at":"2099-01-01T00:00:00Z",
        "user":{"id":"$userId","email":"$userId@example.test","username":"$userId","display_name":"U"}},
        "error":null,"meta":{"request_id":"r"}}
    """.trimIndent()

    private fun newViewModel() = AuthViewModel(
        repository = repository,
        defaultServerUrl = store.config.value.url,
        autoRestore = false,
        effectiveServerUrl = { store.config.value.url },
        serverSwitcher = switcher,
    )

    private fun AuthViewModel.login() {
        onEmailChange("runner@example.test")
        onPasswordChange("valid-password-12345")
        submitLogin()
    }

    /** Signs in to [server], then caches one activity for that account like a full sync would. */
    private fun signInAndCacheOneActivity(vm: AuthViewModel, server: MockWebServer, userId: String) {
        server.enqueue(MockResponse().setBody(authBody(userId, "$userId-access")))
        vm.login()
        assertTrue(vm.uiState.value is AuthUiState.Authenticated)
        assertEquals("/api/v1/mobile/auth/login", server.takeRequest().path)
        val lease = requireNotNull(cache.currentLease())
        assertTrue(cache.replaceActivities(lease, listOf(synced(1)), dataVersion = 1, serverTime = "2026-11-01T00:00:00Z"))
    }

    @Test
    fun purgeOrThrowRethrowsAWriteProtectedDeleteButStillKillsLeases() {
        signInAndCacheOneActivity(newViewModel(), oldServer, "old-user")
        val lease = requireNotNull(cache.currentLease())
        setWriteProtected(true)

        assertThrows(Exception::class.java) { cache.purgeOrThrow() }
        assertEquals("rows are still on disk", 1, cachedActivities())
        assertNull("no lease survives a failed purge", cache.currentLease())
        assertFalse(cache.isCurrent(lease))

        // The logout path keeps its contract: never throws, leases dead.
        cache.purge()

        setWriteProtected(false)
        cache.purgeOrThrow()
        assertEquals(0, cachedRows())
    }

    @Test
    fun failedCachePurgeKeepsTheSwitchPendingAndBlocksLoginAcrossRestartsUntilItSucceeds() {
        signInAndCacheOneActivity(newViewModel(), oldServer, "old-user")
        assertEquals(1, cachedActivities())
        setWriteProtected(true)

        // The switch is saved but not reported as clean, and the marker stays.
        val vm = newViewModel()
        assertTrue(vm.switchServer(newUrl))
        val afterSwitch = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals(newUrl, afterSwitch.serverUrl)
        assertEquals(AuthViewModel.SWITCH_CLEANUP_PENDING_WARNING, afterSwitch.warningMessage)
        assertNull(afterSwitch.noticeMessage)
        assertTrue(store.switchPending)
        assertEquals("old server's activity is still on disk", 1, cachedActivities())
        assertFalse("the vault is deleted even though the cache purge failed", vaultFile.exists())

        // Login against the new server is refused while the old data is on disk: no request is sent.
        vm.login()
        val blocked = vm.uiState.value as AuthUiState.Unauthenticated
        assertEquals(AuthViewModel.LOGIN_BLOCKED_BY_CLEANUP, blocked.errorMessage)
        assertFalse(blocked.isSubmitting)
        assertEquals(0, newServer.requestCount)
        assertFalse(vaultFile.exists())

        // Repeated failure across process restarts: still pending, still blocked, nothing new stored.
        repeat(2) {
            assertFalse(launch(writeProtected = true))
            assertTrue(store.switchPending)
            assertEquals(newUrl, store.config.value.url)
            assertEquals(1, cachedActivities())
            val restarted = newViewModel()
            restarted.login()
            assertEquals(AuthViewModel.LOGIN_BLOCKED_BY_CLEANUP, (restarted.uiState.value as AuthUiState.Unauthenticated).errorMessage)
        }
        assertEquals(0, newServer.requestCount)
        assertEquals("no request ever went to the old server after the switch", 1, oldServer.requestCount)

        // Storage recovers (no restart): the next login attempt finishes the clean-up first, then signs in.
        setWriteProtected(false)
        val recovered = newViewModel()
        signInAndCacheOneActivity(recovered, newServer, "new-user")
        assertFalse(store.switchPending)
        val newSession = (recovered.uiState.value as AuthUiState.Authenticated).session
        assertEquals(newUrl, newSession.serverUrl)
        assertEquals("only the new account's activity is cached", 1, cachedActivities())

        // A later restart has nothing to retry: the new session and its cache survive.
        assertTrue(launch(writeProtected = false))
        assertEquals(newUrl, repository.currentSessionWithEpoch().second?.serverUrl)
        assertNotNull(cache.currentLease())
        assertEquals(1, cachedActivities())
    }

    @Test
    fun failedPurgeRecoveredAtTheNextLaunchStartsClean() {
        signInAndCacheOneActivity(newViewModel(), oldServer, "old-user")
        setWriteProtected(true)
        assertEquals(SwitchOutcome.SWITCHED_CLEANUP_PENDING, switcher.switchTo(newUrl))
        assertTrue(store.switchPending)
        assertEquals(1, cachedActivities())

        assertTrue("the launch retry succeeds once storage is writable", launch(writeProtected = false))
        assertFalse(store.switchPending)
        assertEquals(0, cachedRows())
        assertNull(repository.currentSessionWithEpoch().second)

        newServer.enqueue(MockResponse().setBody(authBody("new-user", "new-access")))
        val vm = newViewModel()
        vm.login()
        assertEquals(newUrl, (vm.uiState.value as AuthUiState.Authenticated).session.serverUrl)
    }
}
