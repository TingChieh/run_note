package com.tingchieh.runnote.ui.server

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FakeClock
import com.tingchieh.runnote.recording.FlushGate
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.inMemoryRecordingDb
import com.tingchieh.runnote.recording.inMemoryRecordingStateDb
import com.tingchieh.runnote.recording.sessionIds
import com.tingchieh.runnote.server.HealthCheckResult
import com.tingchieh.runnote.server.InMemoryServerConfigStore
import com.tingchieh.runnote.server.ServerConfig
import com.tingchieh.runnote.server.ServerHealthChecker
import com.tingchieh.runnote.server.ServerSource
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.RunNoteAppContent
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.AccountScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ServerSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val official = "https://official.runnote.test"

    private class Harness(
        val store: InMemoryServerConfigStore,
        var health: HealthCheckResult = HealthCheckResult.Healthy,
    ) {
        val checked = mutableListOf<String>()
        val switched = mutableListOf<String?>()
        var closed = 0
        val support = ServerSettingsSupport(
            store = store,
            healthChecker = ServerHealthChecker { url ->
                checked += url
                health
            },
            allowLoopbackHttp = true,
        )

        fun switch(url: String?): Boolean {
            switched += url
            store.beginSwitch(url)
            store.completeSwitch()
            return true
        }
    }

    private fun show(harness: Harness, recordingInProgress: Boolean = false) {
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ServerSettingsRoute(
                    support = harness.support,
                    switchServer = harness::switch,
                    onClose = { harness.closed++ },
                    recordingInProgress = recordingInProgress,
                )
            }
        }
    }

    private fun typeUrl(url: String) {
        composeRule.onNodeWithTag("server_url_field").performTextClearance()
        composeRule.onNodeWithTag("server_url_field").performTextInput(url)
        composeRule.onNodeWithTag("server_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun showsEffectiveUrlSourceAndTheSelfHostingAndDataClearingExplanation() {
        show(Harness(InMemoryServerConfigStore(official)))

        composeRule.onNodeWithTag("server_current_url").assertTextContains(official)
        composeRule.onNodeWithTag("server_current_source").assertTextContains("官方默认")
        composeRule.onNodeWithTag("server_settings_explanation")
            .assertTextContains("自己部署", substring = true)
            .assertTextContains("清除本机的登录状态和离线缓存", substring = true)
            .assertTextContains("HTTPS", substring = true)
            .assertTextContains("CA 证书", substring = true)
        composeRule.onNodeWithTag("server_restore_default_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("server_save_button").performScrollTo()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun invalidOrUnsafeUrlShowsTheReasonAndIsNeverCheckedOrSwitched() {
        val harness = Harness(InMemoryServerConfigStore(official))
        show(harness)

        typeUrl("http://run.example.test")
        composeRule.onNodeWithText("HTTP 仅限本机", substring = true, useUnmergedTree = true).assertExists()
        typeUrl("https://user:pw@run.example.test")
        composeRule.onNodeWithText("不能包含账号或密码", substring = true, useUnmergedTree = true).assertExists()
        typeUrl("https://run.example.test/#top")
        composeRule.onNodeWithText("锚点", substring = true, useUnmergedTree = true).assertExists()

        assertTrue(harness.checked.isEmpty())
        assertTrue(harness.switched.isEmpty())
        assertEquals(ServerSource.OFFICIAL, harness.store.config.value.source)
    }

    @Test
    fun failedConnectivityCheckIsVisibleDoesNotSwitchAndOffersRetryCancelAndSwitchAnyway() {
        val harness = Harness(
            InMemoryServerConfigStore(official),
            health = HealthCheckResult.Failed("连接服务器超时"),
        )
        show(harness)

        typeUrl("https://Self.Example.test/")
        composeRule.onNodeWithTag("server_check_failed")
            .assertTextContains("https://self.example.test", substring = true)
            .assertTextContains("连接服务器超时", substring = true)
            .assertTextContains("未更改", substring = true)
        assertEquals(listOf("https://self.example.test"), harness.checked)
        assertTrue(harness.switched.isEmpty())

        // Retry runs the check again; still failing, still not switched.
        composeRule.onNodeWithTag("server_retry_check").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(2, harness.checked.size)
        assertTrue(harness.switched.isEmpty())

        // Cancel returns to editing without changes.
        composeRule.onNodeWithTag("server_dismiss_failure").performScrollTo().performClick()
        composeRule.onNodeWithTag("server_check_failed").assertDoesNotExist()
        composeRule.onNodeWithTag("server_save_button").performScrollTo().assertIsEnabled()

        // "Switch anyway" is a separate action that still needs the destructive confirmation.
        composeRule.onNodeWithTag("server_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_switch_anyway").performScrollTo().performClick()
        composeRule.onNodeWithTag("server_confirm_text")
            .assertTextContains("未通过连接检查", substring = true)
        assertTrue(harness.switched.isEmpty())
        composeRule.onNodeWithTag("server_confirm_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<String?>("https://self.example.test"), harness.switched)
        assertEquals(1, harness.closed)
    }

    @Test
    fun healthyServerRequiresConfirmationThatNamesTheDataLossAndCancelKeepsEverything() {
        val harness = Harness(InMemoryServerConfigStore(official))
        show(harness)

        typeUrl("https://self.example.test")
        composeRule.onNodeWithTag("server_confirm_text")
            .assertTextContains("https://self.example.test", substring = true)
            .assertTextContains("登录状态、会话凭据和离线缓存将被清除", substring = true)
            .assertTextContains("重新登录", substring = true)
        composeRule.onNodeWithTag("server_confirm_cancel").performClick()
        composeRule.onNodeWithTag("server_confirm_text").assertDoesNotExist()
        assertTrue(harness.switched.isEmpty())
        assertEquals(ServerSource.OFFICIAL, harness.store.config.value.source)

        composeRule.onNodeWithTag("server_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_confirm_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<String?>("https://self.example.test"), harness.switched)
        assertEquals(1, harness.closed)
    }

    @Test
    fun restoreOfficialDefaultIsCheckedConfirmedAndSwitchesToNull() {
        val harness = Harness(InMemoryServerConfigStore(official, custom = "https://self.example.test"))
        show(harness)

        composeRule.onNodeWithTag("server_current_source").assertTextContains("自定义", substring = true)
        composeRule.onNodeWithTag("server_url_field").assertTextContains("https://self.example.test")
        composeRule.onNodeWithTag("server_restore_default_button").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(official), harness.checked)
        composeRule.onNodeWithTag("server_confirm_text").assertTextContains("官方服务器", substring = true)
        composeRule.onNodeWithTag("server_confirm_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<String?>(null), harness.switched)
        assertEquals(ServerSource.OFFICIAL, harness.store.config.value.source)
    }

    @Test
    fun cancelLeavesWithoutChangesAndSameUrlIsNotASwitch() {
        val harness = Harness(InMemoryServerConfigStore(official, custom = "https://self.example.test"))
        show(harness)

        typeUrl("https://self.example.test/")
        composeRule.onNodeWithText("已经是当前服务器", substring = true, useUnmergedTree = true).assertExists()
        assertTrue(harness.checked.isEmpty())

        composeRule.onNodeWithTag("server_cancel_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, harness.closed)
        assertTrue(harness.switched.isEmpty())
    }

    @Test
    fun httpLoopbackShowsAWarningAndRecordingBlocksSwitching() {
        val harness = Harness(InMemoryServerConfigStore(official, custom = "http://10.0.2.2:8000"))
        show(harness, recordingInProgress = true)

        composeRule.onNodeWithTag("server_current_http_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("server_input_http_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("server_switch_blocked").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("server_save_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("server_restore_default_button").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun accountScreenOffersTheServerSettingsEntry() {
        var opened = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                AccountScreen(
                    state = AuthUiState.Authenticated(session = session()),
                    onRefreshSession = {},
                    onLogout = {},
                    onOpenServerSettings = { opened++ },
                )
            }
        }
        composeRule.onNodeWithTag("account_open_server_settings").performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, opened)
    }

    @Test
    fun loginScreenOpensServerSettingsAndCancelReturnsToLogin() {
        val harness = Harness(InMemoryServerConfigStore(official))
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                RunNoteAppContent(
                    uiState = AuthUiState.Unauthenticated(serverUrl = official),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmitLogin = {},
                    onRetryRestore = {},
                    onCancelRestore = {},
                    onRefreshSession = {},
                    onLogout = {},
                    serverSettings = harness.support,
                    onSwitchServer = harness::switch,
                )
            }
        }
        composeRule.onNodeWithTag("login_server_url").assertTextContains(official)
        composeRule.onNodeWithTag("login_change_server").performClick()
        composeRule.onNodeWithTag("server_settings_card").assertIsDisplayed()
        composeRule.onNodeWithTag("server_cancel_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("server_settings_card").assertDoesNotExist()
        composeRule.onNodeWithTag("login_submit_button").assertExists()
    }

    @Test
    fun loginScreenServerSettingsIsLockedWhileARunIsStillRecordingAfterTheSessionExpired() {
        val harness = Harness(InMemoryServerConfigStore(official, custom = "https://self.example.test"))
        val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
        val clock = FakeClock()
        val controller = RecordingController(store, clock, Dispatchers.Unconfined, sessionIds(), "test")
        val noUploads = object : RecordingUploadSource {
            override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult =
                error("not uploading in this test")
        }
        val device = object : DeviceLocationStatus {
            override fun hasFineLocation() = true
            override fun hasCoarseLocation() = true
            override fun hasNotificationPermission() = true
            override fun isLocationEnabled() = true
            override fun gpsLimitedByBatterySaver() = false
        }
        val recording = RecordingSupport(
            controller = controller,
            uploader = RecordingUploader(store, noUploads, isOnline = { false }, clock = { clock.wall }, io = Dispatchers.Unconfined, gate = FlushGate()),
            device = device,
            isOnline = { false },
        )
        // Started while signed in; the sign-in then expired and the app is back on the login screen.
        runBlocking { controller.start("previous-server-account", "Asia/Shanghai") }

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                RunNoteAppContent(
                    uiState = AuthUiState.Unauthenticated(serverUrl = "https://self.example.test", errorMessage = "登录已过期，请重新登录"),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmitLogin = {},
                    onRetryRestore = {},
                    onCancelRestore = {},
                    onRefreshSession = {},
                    onLogout = {},
                    recordingSupport = recording,
                    serverSettings = harness.support,
                    onSwitchServer = harness::switch,
                )
            }
        }
        composeRule.onNodeWithTag("login_change_server").performClick()
        composeRule.onNodeWithTag("server_switch_blocked").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("server_url_field").assertIsNotEnabled()
        composeRule.onNodeWithTag("server_save_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("server_restore_default_button").performScrollTo().assertIsNotEnabled()
        assertTrue(harness.checked.isEmpty())
        assertTrue(harness.switched.isEmpty())

        // Once the run is ended, switching is available again.
        runBlocking { controller.discard() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_switch_blocked").assertDoesNotExist()
        composeRule.onNodeWithTag("server_restore_default_button").performScrollTo().assertIsEnabled()
    }

    @Test
    fun smartBareHostShowsNormalizedPreviewBeforeCheckAndSwitch() {
        val harness = Harness(InMemoryServerConfigStore(official))
        show(harness)

        composeRule.onNodeWithTag("server_url_field").performTextInput("Self.Example.test:8443/")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_normalized_preview")
            .assertIsDisplayed()
            .assertTextContains("https://self.example.test:8443", substring = true)

        composeRule.onNodeWithTag("server_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("https://self.example.test:8443"), harness.checked)
        composeRule.onNodeWithTag("server_confirm_text")
            .assertTextContains("https://self.example.test:8443", substring = true)
        composeRule.onNodeWithTag("server_confirm_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf<String?>("https://self.example.test:8443"), harness.switched)
    }

    @Test
    fun smartDebugLoopbackBareHostShowsHttpPreviewAndCleartextWarning() {
        val harness = Harness(InMemoryServerConfigStore(official))
        show(harness)

        composeRule.onNodeWithTag("server_url_field").performTextInput("10.0.2.2:8000")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_normalized_preview")
            .assertIsDisplayed()
            .assertTextContains("http://10.0.2.2:8000", substring = true)
        composeRule.onNodeWithTag("server_input_http_warning").assertIsDisplayed()
    }

    @Test
    fun recordingInProgressDisablesSwitchAnywayAndConfirmSwitchButtons() {
        var switchedAnyway = 0
        var confirmedSwitch = 0
        val current = ServerConfig(official, ServerSource.OFFICIAL)

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ServerSettingsScreen(
                    state = ServerSettingsUiState(
                        current = current,
                        officialUrl = official,
                        input = "https://self.example.test",
                        step = ServerSettingsStep.CheckFailed("https://self.example.test", "连接超时"),
                    ),
                    onInputChange = {},
                    onSave = {},
                    onCancel = {},
                    onRestoreOfficial = {},
                    onRetryCheck = {},
                    onSwitchWithoutCheck = { switchedAnyway++ },
                    onDismissStep = {},
                    onConfirmSwitch = { confirmedSwitch++ },
                    recordingInProgress = true,
                )
            }
        }

        composeRule.onNodeWithTag("server_switch_anyway").performScrollTo().assertIsNotEnabled()
        assertEquals(0, switchedAnyway)
        assertEquals(0, confirmedSwitch)
    }

    @Test
    fun recordingInProgressDisablesConfirmDialogSwitchButton() {
        var confirmedSwitch = 0
        val current = ServerConfig(official, ServerSource.OFFICIAL)

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ServerSettingsScreen(
                    state = ServerSettingsUiState(
                        current = current,
                        officialUrl = official,
                        input = "https://self.example.test",
                        step = ServerSettingsStep.Confirming("https://self.example.test", healthChecked = true),
                    ),
                    onInputChange = {},
                    onSave = {},
                    onCancel = {},
                    onRestoreOfficial = {},
                    onRetryCheck = {},
                    onSwitchWithoutCheck = {},
                    onDismissStep = {},
                    onConfirmSwitch = { confirmedSwitch++ },
                    recordingInProgress = true,
                )
            }
        }

        composeRule.onNodeWithTag("server_confirm_text")
            .assertTextContains("正在记录跑步", substring = true)
        composeRule.onNodeWithTag("server_confirm_switch").assertIsNotEnabled()
        assertEquals(0, confirmedSwitch)
    }
}
