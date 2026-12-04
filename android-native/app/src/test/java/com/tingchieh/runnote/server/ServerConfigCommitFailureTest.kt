package com.tingchieh.runnote.server

import android.content.SharedPreferences
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.MobileAuthApi
import com.tingchieh.runnote.auth.MobileAuthData
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * SharedPreferences as Android implements commit(): the change is applied in memory first, then
 * written; a failed write (full or read-only storage) returns false with memory already changed.
 * [restart] is a new process reading what actually reached the disk.
 */
private class DiskBackedPrefs(private val disk: MutableMap<String, Any?> = mutableMapOf()) : SharedPreferences {
    var failWrites = false
    private val memory: MutableMap<String, Any?> = disk.toMutableMap()

    fun restart() = DiskBackedPrefs(disk)
    fun onDisk(key: String): Any? = disk[key]

    override fun getAll(): Map<String, *> = memory.toMap()
    override fun getString(key: String, defValue: String?) = memory[key] as? String ?: defValue
    override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
    override fun getInt(key: String, defValue: Int) = memory[key] as? Int ?: defValue
    override fun getLong(key: String, defValue: Long) = memory[key] as? Long ?: defValue
    override fun getFloat(key: String, defValue: Float) = memory[key] as? Float ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = memory[key] as? Boolean ?: defValue
    override fun contains(key: String) = memory.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val puts = mutableMapOf<String, Any?>()
        private val removes = mutableSetOf<String>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { puts[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { puts[key] = values }
        override fun putInt(key: String, value: Int) = apply { puts[key] = value }
        override fun putLong(key: String, value: Long) = apply { puts[key] = value }
        override fun putFloat(key: String, value: Float) = apply { puts[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
        override fun remove(key: String) = apply { removes += key }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) memory.clear()
            removes.forEach { memory.remove(it) }
            memory.putAll(puts)
            if (failWrites) return false
            disk.clear()
            disk.putAll(memory)
            return true
        }
        override fun apply() {
            commit()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ServerConfigCommitFailureTest {

    private val official = "https://official.runnote.test"
    private val custom = "https://self.example.test"

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun storeOn(prefs: SharedPreferences) =
        SharedPreferencesServerConfigStore(prefs, officialUrl = official, allowLoopbackHttp = false)

    @Test
    fun failedMarkerRemovalKeepsTheSwitchPendingInMemoryAndOnDisk() {
        val prefs = DiskBackedPrefs()
        val store = storeOn(prefs)
        store.beginSwitch(custom)
        assertTrue(store.switchPending)

        prefs.failWrites = true
        assertThrows(IOException::class.java) { store.completeSwitch() }
        assertTrue("memory rolled back to match the disk", store.switchPending)
        assertEquals(true, prefs.onDisk(SharedPreferencesServerConfigStore.KEY_SWITCH_PENDING))
        assertTrue("a restart still sees the pending switch", storeOn(prefs.restart()).switchPending)

        prefs.failWrites = false
        store.completeSwitch()
        assertFalse(store.switchPending)
        assertFalse(storeOn(prefs.restart()).switchPending)
    }

    @Test
    fun failedBeginLeavesNoHalfWrittenSwitchInMemory() {
        val prefs = DiskBackedPrefs()
        val store = storeOn(prefs)
        prefs.failWrites = true
        val switcher = ServerSwitcher(store, listOf { error("must not clear anything") })

        assertEquals(SwitchOutcome.NOT_SAVED, switcher.switchTo(custom))
        assertEquals(official, store.config.value.url)
        assertFalse("no marker in memory, so nothing is cleared later", store.switchPending)
        assertNull(prefs.getString(SharedPreferencesServerConfigStore.KEY_CUSTOM_URL, null))
        assertEquals(official, storeOn(prefs.restart()).config.value.url)
    }

    @Test
    fun loginStaysBlockedUntilTheMarkerRemovalIsPersistedSoARestartCannotWipeTheNewSession() {
        var prefs = DiskBackedPrefs()
        var store = storeOn(prefs)
        val tokens = MemoryTokenStore()
        val api = CountingApi()
        fun graph(): Triple<MobileAuthRepository, ServerSwitcher, AuthViewModel> {
            val s = store
            val repo = MobileAuthRepository(api, tokens, "T", "2.7.3", false, effectiveServerUrl = { s.config.value.url })
            val switcher = ServerSwitcher(s, listOf { repo.clearAllLocalData() })
            val vm = AuthViewModel(repo, s.config.value.url, autoRestore = false, effectiveServerUrl = { s.config.value.url }, serverSwitcher = switcher)
            return Triple(repo, switcher, vm)
        }
        fun AuthViewModel.login() {
            onEmailChange("runner@example.test")
            onPasswordChange("valid-password-12345")
            submitLogin()
        }

        var vm: AuthViewModel

        // Now a switch whose clean-up succeeds but whose marker removal fails.
        val second = "https://second.example.test"
        val switcher = ServerSwitcher(store, listOf {
            prefs.failWrites = true // storage fills up during the clean-up
        })
        assertEquals(SwitchOutcome.SWITCHED_CLEANUP_PENDING, switcher.switchTo(second))
        assertTrue(store.switchPending)

        // Login is refused while the marker cannot be cleared: nothing is sent, nothing stored.
        vm = graph().third
        vm.login()
        assertEquals(AuthViewModel.LOGIN_BLOCKED_BY_CLEANUP, (vm.uiState.value as AuthUiState.Unauthenticated).errorMessage)
        assertEquals(0, api.logins)
        assertNull(tokens.session)

        // Restart while storage is still full: still pending, still blocked.
        prefs = prefs.restart().also { it.failWrites = true }
        store = storeOn(prefs)
        assertTrue(store.switchPending)
        assertEquals(second, store.config.value.url)
        assertFalse(graph().second.finishPendingSwitch())
        vm = graph().third
        vm.login()
        assertEquals(0, api.logins)

        // Storage recovers: the login finishes the clean-up, then signs in to the new server.
        prefs.failWrites = false
        vm.login()
        assertEquals(1, api.logins)
        assertEquals(second, (vm.uiState.value as AuthUiState.Authenticated).session.serverUrl)
        assertFalse(store.switchPending)

        // The next launch has nothing pending, so the new session survives.
        prefs = prefs.restart()
        store = storeOn(prefs)
        assertTrue(graph().second.finishPendingSwitch())
        assertEquals(second, tokens.session?.serverUrl)
    }

    private class CountingApi : MobileAuthApi {
        var logins = 0
        override suspend fun login(serverUrl: String, email: String, password: String, deviceLabel: String, clientVersion: String): MobileAuthData {
            logins++
            return MobileAuthData(
                tokenType = "Bearer",
                accessToken = "access",
                accessExpiresAt = "2099-01-01T00:00:00Z",
                refreshToken = "refresh",
                refreshExpiresAt = "2099-01-01T00:00:00Z",
                user = MobileUser(id = "u1", email = "u1@example.test", username = "u1", displayName = "U"),
            )
        }
        override suspend fun refresh(serverUrl: String, refreshToken: String, clientVersion: String?): MobileAuthData = error("unused")
        override suspend fun logout(serverUrl: String, accessToken: String, revokeAllDevices: Boolean) = Unit
    }

    private class MemoryTokenStore : TokenStore {
        var session: StoredAuthSession? = null
        override fun readSession(): StoredAuthSession? = session
        override fun saveSession(session: StoredAuthSession) {
            this.session = session
        }
        override fun clearSession() {
            session = null
        }
        override fun readLastServerUrl(): String? = session?.serverUrl
        override fun saveLastServerUrl(serverUrl: String) = Unit
    }
}
