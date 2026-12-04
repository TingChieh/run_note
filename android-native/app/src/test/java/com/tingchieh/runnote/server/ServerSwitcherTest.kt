package com.tingchieh.runnote.server

import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.AuthViewModel
import com.tingchieh.runnote.auth.MobileAuthApi
import com.tingchieh.runnote.auth.MobileAuthData
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.auth.TokenStore
import com.tingchieh.runnote.ui.server.ServerSettingsStep
import com.tingchieh.runnote.ui.server.ServerSettingsSupport
import com.tingchieh.runnote.ui.server.ServerSettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ServerSwitcherTest {

    private val official = "https://official.runnote.test"

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun failedCleanupKeepsTheMarkerSoTheNextLaunchRetries() {
        val store = InMemoryServerConfigStore(official)
        var attempts = 0
        val switcher = ServerSwitcher(store, listOf({ attempts++; error("disk") }, { attempts++ }))

        assertEquals(SwitchOutcome.SWITCHED_CLEANUP_PENDING, switcher.switchTo("https://self.example.test"))
        assertEquals("every clearer runs even if one fails", 2, attempts)
        assertTrue(store.switchPending)
        assertEquals("https://self.example.test", store.config.value.url)

        val fixed = ServerSwitcher(store, listOf({ attempts++ }))
        assertTrue(fixed.finishPendingSwitch())
        assertFalse(store.switchPending)
        assertTrue("nothing pending: no-op", fixed.finishPendingSwitch())
        assertEquals(3, attempts)
    }

    @Test
    fun unsavedUrlChangesNothingAndClearsNothing() {
        val store = InMemoryServerConfigStore(official, failNextBegin = true)
        var cleared = false
        val switcher = ServerSwitcher(store, listOf({ cleared = true }))
        assertEquals(SwitchOutcome.NOT_SAVED, switcher.switchTo("https://self.example.test"))
        assertFalse(cleared)
        assertEquals(ServerSource.OFFICIAL, store.config.value.source)
    }

    @Test
    fun viewModelKeepsItsStateWhenTheSwitchCouldNotBeSaved() {
        val store = InMemoryServerConfigStore(official, failNextBegin = true)
        val repo = MobileAuthRepository(NoopApi, MemoryStore(), "T", "2.7.3", false, effectiveServerUrl = { store.config.value.url })
        val vm = AuthViewModel(
            repository = repo,
            defaultServerUrl = official,
            autoRestore = false,
            effectiveServerUrl = { store.config.value.url },
            serverSwitcher = ServerSwitcher(store, listOf { repo.clearAllLocalData() }),
        )
        val before = vm.uiState.value
        val owner = vm.companionViewModelStoreOwner
        assertFalse(vm.switchServer("https://self.example.test"))
        assertSame(before, vm.uiState.value)
        assertSame(owner, vm.companionViewModelStoreOwner)

        assertTrue(vm.switchServer("https://self.example.test"))
        assertEquals("https://self.example.test", (vm.uiState.value as AuthUiState.Unauthenticated).serverUrl)
    }

    @Test
    fun settingsViewModelFollowsASwitchMadeByAnotherInstance() {
        val store = InMemoryServerConfigStore(official)
        val support = ServerSettingsSupport(store, { HealthCheckResult.Healthy }, allowLoopbackHttp = false)
        val switcher = ServerSwitcher(store, emptyList())
        // Login-scoped instance, opened and cancelled while the official server was current.
        val loginVm = ServerSettingsViewModel(support) { url -> switcher.switchTo(url) != SwitchOutcome.NOT_SAVED }
        loginVm.onInputChange("https://typed.example.test")
        assertTrue(loginVm.uiState.value.current.isOfficial)

        // The signed-in instance switches to a self-hosted server.
        val accountVm = ServerSettingsViewModel(support) { url -> switcher.switchTo(url) != SwitchOutcome.NOT_SAVED }
        accountVm.onInputChange("https://self.example.test")
        accountVm.save()
        accountVm.confirmSwitch()
        assertEquals(ServerSettingsStep.Done, accountVm.uiState.value.step)

        val reopened = loginVm.uiState.value
        assertEquals("https://self.example.test", reopened.current.url)
        assertFalse(reopened.current.isOfficial)
        assertEquals("stale edits are dropped", "https://self.example.test", reopened.input)
        assertEquals(ServerSettingsStep.Editing, reopened.step)
        loginVm.restoreOfficial()
        assertEquals("restore default is available again", ServerSettingsStep.Confirming(official, healthChecked = true), loginVm.uiState.value.step)
    }

    private object NoopApi : MobileAuthApi {
        override suspend fun login(serverUrl: String, email: String, password: String, deviceLabel: String, clientVersion: String): MobileAuthData = error("unused")
        override suspend fun refresh(serverUrl: String, refreshToken: String, clientVersion: String?): MobileAuthData = error("unused")
        override suspend fun logout(serverUrl: String, accessToken: String, revokeAllDevices: Boolean) = Unit
    }

    private class MemoryStore : TokenStore {
        override fun readSession(): StoredAuthSession? = null
        override fun saveSession(session: StoredAuthSession) = Unit
        override fun clearSession() = Unit
        override fun readLastServerUrl(): String? = null
        override fun saveLastServerUrl(serverUrl: String) = Unit
    }
}
