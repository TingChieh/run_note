package com.tingchieh.runnote.ui.navigation

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FakeClock
import com.tingchieh.runnote.recording.FlushGate
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingPhase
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
import com.tingchieh.runnote.server.ServerHealthChecker
import com.tingchieh.runnote.testing.FakeRunningRepository
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.testing.shoe
import com.tingchieh.runnote.testing.uuid
import com.tingchieh.runnote.ui.RunNoteAppContent
import com.tingchieh.runnote.ui.medications.MedicationEditor
import com.tingchieh.runnote.ui.medications.MedicationsActions
import com.tingchieh.runnote.ui.medications.MedicationsScreen
import com.tingchieh.runnote.ui.medications.fixtureMedA
import com.tingchieh.runnote.ui.medications.readyState
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.server.ServerSettingsSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.MedicationForm
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Android 14+ predictive back, driven through the activity's [androidx.activity.OnBackPressedDispatcher]
 * the way the platform drives it: gesture start, progress, then cancel or release. A plain
 * `onBackPressed()` without a start is the 3-button / Android 13-and-below path.
 *
 * These tests pin the routing and the safety gates. They do not prove what the preview looks like
 * on a device; that needs visual QA on Android 14+.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class PredictiveBackTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dispatcher get() = compose.activity.onBackPressedDispatcher

    private fun event(progress: Float) = BackEventCompat(
        touchX = 0f,
        touchY = 400f,
        progress = progress,
        swipeEdge = BackEventCompat.EDGE_LEFT,
    )

    /** Starts a system back gesture and holds it at [progress]. */
    private fun holdGesture(progress: Float = 0.5f) {
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(event(0f))
            dispatcher.dispatchOnBackProgressed(event(progress / 2))
            dispatcher.dispatchOnBackProgressed(event(progress))
        }
        compose.waitForIdle()
    }

    private fun cancelGesture() {
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
    }

    /** Releases a held gesture (commit), or presses back once when no gesture is held. */
    private fun releaseBack() {
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private val hasBackCallbacks: Boolean get() {
        var enabled = false
        compose.runOnUiThread { enabled = dispatcher.hasEnabledCallbacks() }
        return enabled
    }

    // --- Signed-in shell -------------------------------------------------------------------------

    private val signedIn = session("11111111-1111-4111-8111-111111111111")
    private val recordingStore = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
    private val clock = FakeClock()
    private val controller = RecordingController(recordingStore, clock, Dispatchers.Unconfined, sessionIds(), "test")
    private val uploadAttempts = mutableListOf<String>()

    private fun recordingSupport(): RecordingSupport {
        val uploader = RecordingUploader(
            recordingStore,
            object : RecordingUploadSource {
                override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult {
                    uploadAttempts += request.idempotencyKey
                    error("no uploads in this test")
                }
            },
            isOnline = { false },
            clock = { clock.wall },
            io = Dispatchers.Unconfined,
            gate = FlushGate(),
        )
        val device = object : DeviceLocationStatus {
            override fun hasFineLocation() = true
            override fun hasCoarseLocation() = true
            override fun hasNotificationPermission() = true
            override fun isLocationEnabled() = true
            override fun gpsLimitedByBatterySaver() = false
        }
        return RecordingSupport(controller, uploader, device, isOnline = { false })
    }

    private fun showShell(repository: FakeRunningRepository = FakeRunningRepository(shoes = listOf(shoe(1)))) {
        val support = recordingSupport()
        compose.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(signedIn),
                        repository = repository,
                        onRefreshSession = {},
                        onLogout = {},
                        recordingSupport = support,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun openActivityDetail() {
        compose.onNodeWithTag("nav_tab_activities").performClick()
        compose.onNodeWithTag("activity_row_${uuid(1)}").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
    }

    @Test
    fun todayLeavesBackToTheSystemAndOtherTabsPreviewThePopToToday() {
        showShell()

        // Root: nothing in the app claims back, so Android 14+ plays its back-to-home preview.
        compose.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        assertFalse("Today must not intercept the system back", hasBackCallbacks)

        compose.onNodeWithTag("nav_tab_activities").performClick()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()
        assertTrue(hasBackCallbacks)

        // Holding the gesture previews Today under the outgoing tab; nothing has navigated yet.
        holdGesture()
        compose.onNodeWithTag("dashboard_screen").assertExists()
        compose.onNodeWithTag("activities_screen").assertExists()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("记录")

        // Cancel: back exactly where it was, the preview is gone and back is still claimed.
        cancelGesture()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()
        compose.onNodeWithTag("dashboard_screen").assertDoesNotExist()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("记录")
        assertTrue(hasBackCallbacks)

        // Release: one pop to Today, after which back belongs to the system again.
        holdGesture(0.8f)
        releaseBack()
        compose.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        compose.onNodeWithTag("activities_screen").assertDoesNotExist()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("今天")
        assertFalse(hasBackCallbacks)
    }

    @Test
    fun pushedPagesPopExactlyOnceOnReleaseAndStayOnCancel() {
        showShell()
        openActivityDetail()

        holdGesture()
        compose.onNodeWithTag("activities_screen").assertExists()
        cancelGesture()
        compose.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        compose.onNodeWithTag("activities_screen").assertDoesNotExist()
        compose.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        // A second gesture after a cancel works from a clean state and pops one level only.
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()
        compose.onNodeWithTag("activity_detail_screen").assertDoesNotExist()
        compose.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()

        // Footprints (pushed from Records) pops back to Records, not to Today.
        compose.onNodeWithTag("records_footprints_action").performClick()
        compose.onNodeWithTag("footprints_screen").assertIsDisplayed()
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()

        // My -> 跑鞋 -> a shoe: each release leaves one level.
        compose.onNodeWithTag("nav_tab_account").performClick()
        compose.onNodeWithTag("account_open_shoes").performScrollTo().performClick()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("跑鞋")
        compose.onNodeWithTag("shoe_row_${shoe(1).id}").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("跑鞋详情")
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("跑鞋")
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("account_open_shoes").assertExists()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("我的")

        // My -> 跑步目标, pressed with the 3-button back (no gesture): same single pop.
        compose.onNodeWithTag("account_open_goals").performScrollTo().performClick()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("跑步目标")
        releaseBack()
        compose.onNodeWithTag("shell_top_bar_title").assertTextEquals("我的")

        // My is a tab: it pops to Today, and Today hands back to the system.
        releaseBack()
        compose.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        assertFalse(hasBackCallbacks)
    }

    @Test
    fun anUnsavedActivityEditClaimsTheGestureBeforeTheNavHost() {
        showShell()
        openActivityDetail()
        compose.onNodeWithTag("activity_detail_more_button").performClick()
        compose.onNodeWithTag("activity_detail_action_edit").performClick()
        compose.onNodeWithTag("activity_edit_title_input").performTextReplacement("未保存的标题")
        compose.waitForIdle()

        // The editor's handler is on top: no page preview, and a cancel changes nothing.
        holdGesture()
        compose.onNodeWithTag("activities_screen").assertDoesNotExist()
        cancelGesture()
        compose.onNodeWithTag("activity_edit_discard_dialog").assertDoesNotExist()
        compose.onNodeWithTag("activity_edit_sheet").assertIsDisplayed()

        // Release asks first; the page stays.
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        compose.onNodeWithTag("activity_detail_screen").assertExists()
        compose.onNodeWithTag("activities_screen").assertDoesNotExist()

        // Only after discarding does the next release leave the page, once.
        compose.onNodeWithTag("activity_edit_discard_confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()
    }

    @Test
    fun screenHandlersStayAboveTheNavHostAfterTheAppReturnsFromTheBackground() {
        showShell()
        openActivityDetail()
        compose.onNodeWithTag("activity_detail_more_button").performClick()
        compose.onNodeWithTag("activity_detail_action_edit").performClick()
        compose.onNodeWithTag("activity_edit_title_input").performTextReplacement("未保存的标题")
        compose.waitForIdle()

        // Stopping the activity removes every lifecycle-bound callback and starting it adds them
        // back; the NavHost's must not end up above the editor's.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()

        holdGesture()
        releaseBack()
        compose.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        compose.onNodeWithTag("activity_detail_screen").assertExists()
    }

    @Test
    fun theBackGestureOnlyLeavesTheRecordScreenAndNeverTouchesTheRun() {
        showShell()
        compose.onNodeWithTag("nav_record").performClick()
        compose.onNodeWithTag("record_start").performClick()
        compose.waitForIdle()
        val started = controller.state.value.session!!
        assertEquals(RecordingPhase.RECORDING, started.phase)

        // Cancelled gesture: still on the record screen, run untouched.
        holdGesture()
        cancelGesture()
        compose.onNodeWithTag("record_screen").assertIsDisplayed()
        compose.onNodeWithTag("record_pause").assertIsDisplayed()
        assertEquals(started, controller.state.value.session)

        // Released gesture: back in the shell, the run keeps recording and offers the way back.
        holdGesture(0.9f)
        releaseBack()
        compose.onNodeWithTag("record_screen").assertDoesNotExist()
        compose.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        compose.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        val afterLeaving = controller.state.value
        assertEquals(started.sessionId, afterLeaving.session?.sessionId)
        assertEquals(RecordingPhase.RECORDING, afterLeaving.session?.phase)
        assertNull(afterLeaving.lastFinish)

        // Paused run: leaving by gesture neither finishes, discards nor uploads it.
        compose.onNodeWithTag("recording_return_strip").performClick()
        compose.onNodeWithTag("record_pause").performClick()
        compose.waitForIdle()
        assertEquals(RecordingPhase.PAUSED, controller.state.value.session?.phase)
        holdGesture(0.9f)
        releaseBack()
        compose.onNodeWithTag("record_screen").assertDoesNotExist()
        val afterPausedLeave = controller.state.value
        assertEquals(started.sessionId, afterPausedLeave.session?.sessionId)
        assertEquals(RecordingPhase.PAUSED, afterPausedLeave.session?.phase)
        assertNull(afterPausedLeave.lastFinish)
        assertTrue(uploadAttempts.isEmpty())
    }

    // --- Medications editor ----------------------------------------------------------------------

    @Test
    fun aMedicationEditorKeepsBackWhileSavingInsteadOfLeavingThePage() {
        val calls = mutableListOf<String>()
        val editor = MedicationEditor.EditMedication(fixtureMedA, MedicationForm.of(fixtureMedA))
        val saving = readyState(editor = editor).copy(busy = true)
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                // Registered first, like the NavHost under a destination: it must not see this back.
                BackHandler { calls += "left_page" }
                MedicationsScreen(state = saving, actions = MedicationsActions(onCloseEditor = { calls += "close_editor" }))
            }
        }
        compose.waitForIdle()

        releaseBack()
        holdGesture()
        releaseBack()
        // closeEditor() ignores both while busy; the page itself is never left mid-save.
        assertEquals(listOf("close_editor", "close_editor"), calls)
    }

    // --- Login -> server settings ----------------------------------------------------------------

    private fun showLoginWithServerSettings(reduceMotion: Boolean = false) {
        val support = ServerSettingsSupport(
            store = InMemoryServerConfigStore("https://official.runnote.test"),
            healthChecker = ServerHealthChecker { HealthCheckResult.Healthy },
            allowLoopbackHttp = true,
        )
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = reduceMotion) {
                RunNoteAppContent(
                    uiState = AuthUiState.Unauthenticated(serverUrl = "https://official.runnote.test"),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmitLogin = {},
                    onRetryRestore = {},
                    onCancelRestore = {},
                    onRefreshSession = {},
                    onLogout = {},
                    serverSettings = support,
                    onSwitchServer = { false },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun openServerSettingsFromLogin() {
        compose.onNodeWithTag("login_change_server").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("server_settings_card").assertIsDisplayed()
    }

    @Test
    fun serverSettingsFromTheLoginScreenPreviewsTheLoginScreenAndClosesOnRelease() {
        showLoginWithServerSettings()
        assertFalse("the login screen leaves back to the system", hasBackCallbacks)

        openServerSettingsFromLogin()
        compose.onNodeWithTag("server_url_field").performTextClearance()
        compose.onNodeWithTag("server_url_field").performTextInput("https://typed.example.test")
        assertTrue(hasBackCallbacks)

        // Holding the gesture brings the login screen in underneath; cancel puts it away again.
        holdGesture()
        compose.onNodeWithTag("login_submit_button").assertExists()
        compose.onNodeWithTag("server_settings_card").assertExists()
        cancelGesture()
        compose.onNodeWithTag("login_submit_button").assertDoesNotExist()
        compose.onNodeWithTag("server_settings_card").assertIsDisplayed()
        compose.onNodeWithTag("server_url_field").assertTextContains("https://typed.example.test")

        // Release closes the page once, discarding the unsaved input as Cancel does.
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("server_settings_card").assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").assertExists()
        assertFalse(hasBackCallbacks)
        compose.onNodeWithTag("login_change_server").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("https://typed.example.test", substring = true).assertCountEquals(0)

        // The 3-button back still closes it at once.
        releaseBack()
        compose.onNodeWithTag("server_settings_card").assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").assertExists()
    }


    @Test
    fun serverSettingsClosedWhileTheGestureIsHeldStillSettlesOnTheLoginScreen() {
        showLoginWithServerSettings()
        openServerSettingsFromLogin()

        // The page closes by itself (here 取消, as a screen reader would press it; a completed
        // switch does the same) while the gesture is still held, and the gesture keeps moving.
        // The frame clock is held so the next progress event and the release land before the
        // 300 ms exit animation has finished, as they can on a device.
        holdGesture(0.4f)
        compose.onNodeWithTag("server_cancel_button").performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("server_cancel_button").performSemanticsAction(SemanticsActions.OnClick)
        // Run frames until the close has recomposed (the page gives up back) and its exit animation is under way.
        var frames = 0
        while (hasBackCallbacks && frames++ < 20) compose.mainClock.advanceTimeByFrame()
        assertFalse(hasBackCallbacks)
        compose.mainClock.advanceTimeBy(64)
        compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(0.55f)) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()

        compose.onNodeWithTag("server_settings_card").assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").assertIsDisplayed()
        assertFalse("nothing left claiming back on the login screen", hasBackCallbacks)

        // And the page still opens and closes normally afterwards.
        openServerSettingsFromLogin()
        holdGesture()
        releaseBack()
        compose.onNodeWithTag("server_settings_card").assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").assertIsDisplayed()
    }

    @Test
    fun withReducedMotionTheGestureDoesNotScrubAndReleaseStillCloses() {
        showLoginWithServerSettings(reduceMotion = true)
        openServerSettingsFromLogin()

        // No scrub: the login screen is not drawn in while the gesture is held, and cancel changes nothing.
        holdGesture()
        compose.onNodeWithTag("login_submit_button").assertDoesNotExist()
        compose.onNodeWithTag("server_settings_card").assertIsDisplayed()
        cancelGesture()
        compose.onNodeWithTag("login_submit_button").assertDoesNotExist()
        compose.onNodeWithTag("server_settings_card").assertIsDisplayed()
        assertTrue(hasBackCallbacks)

        holdGesture()
        releaseBack()
        compose.onNodeWithTag("server_settings_card").assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").assertIsDisplayed()
        assertFalse(hasBackCallbacks)
    }
}
