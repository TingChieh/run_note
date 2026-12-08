package com.tingchieh.runnote.ui.recording

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.cache.accountKeyOf
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FakeClock
import com.tingchieh.runnote.recording.FlushGate
import com.tingchieh.runnote.recording.InterruptReason
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.inMemoryRecordingDb
import com.tingchieh.runnote.recording.inMemoryRecordingStateDb
import com.tingchieh.runnote.recording.runFix
import com.tingchieh.runnote.recording.sessionIds
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.screens.CompanionShell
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

/** The recording flow inside the signed-in shell: entry point, return strip, logout guard, queue. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class RecordingShellUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val signedIn = session("11111111-1111-4111-8111-111111111111")
    private val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
    private val clock = FakeClock()
    private val controller = RecordingController(store, clock, Dispatchers.Unconfined, sessionIds(), "test")
    private val uploadAttempts = mutableListOf<String>()

    private val device = object : DeviceLocationStatus {
        override fun hasFineLocation() = true
        override fun hasCoarseLocation() = true
        override fun hasNotificationPermission() = true
        override fun isLocationEnabled() = true
        override fun gpsLimitedByBatterySaver() = false
    }

    private val offlineSource = object : RecordingUploadSource {
        override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult {
            uploadAttempts += request.idempotencyKey
            throw RecordingUploadException.Network()
        }
    }

    private val support = RecordingSupport(
        controller = controller,
        uploader = RecordingUploader(store, offlineSource, isOnline = { false }, clock = { clock.wall }, io = Dispatchers.Unconfined, gate = FlushGate()),
        device = device,
        isOnline = { false },
    )

    private val repository = object : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getCalendar(year: Int): com.tingchieh.runnote.data.CalendarData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getStreaks(): com.tingchieh.runnote.data.StreaksData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getGoals(): com.tingchieh.runnote.data.RunningGoalsData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData = ActivityListData(emptyList(), 0, limit, offset)
        override suspend fun getActivityCategories(): List<String> = emptyList()
        override suspend fun getActivityDetail(activityId: String): ActivityItem = throw CompanionApiException.NotFound()
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = throw CompanionApiException.NotFound()
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = throw CompanionApiException.NetworkError("offline")
        override suspend fun deleteActivity(activityId: String) = throw CompanionApiException.NetworkError("offline")
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = throw CompanionApiException.NetworkError("offline")
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = throw CompanionApiException.NetworkError("offline")
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
            throw CompanionApiException.NetworkError("offline")
        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData = throw CompanionApiException.NetworkError("offline")
        override suspend fun getProfile() = throw CompanionApiException.NetworkError("offline")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = throw CompanionApiException.NetworkError("offline")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = throw CompanionApiException.NetworkError("offline")
        override suspend fun deleteAvatar() = throw CompanionApiException.NetworkError("offline")
        override suspend fun changeUsername(username: String) = throw CompanionApiException.NetworkError("offline")
        override suspend fun changePassword(current: String, new: String) = throw CompanionApiException.NetworkError("offline")
    }

    @Test
    fun startFromTheCentreActionReturnViaTheStripAndLogoutIsGuardedWhileRecording() {
        compose.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = signedIn),
                        repository = repository,
                        onRefreshSession = {},
                        onLogout = {},
                        recordingSupport = support,
                    )
                }
            }
        }

        compose.onNodeWithTag("nav_record").assertIsDisplayed().performClick()
        compose.onNodeWithTag("record_screen").assertIsDisplayed()
        compose.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        compose.onNodeWithTag("record_network_row").assertTextContains("离线 · 联网后自动上传", substring = true)
        compose.onNodeWithTag("record_start").performClick()
        compose.waitForIdle()

        val session = controller.state.value.session!!
        assertEquals(RecordingPhase.RECORDING, session.phase)
        assertEquals(accountKeyOf(signedIn), session.accountKey)
        assertEquals(signedIn.user.timezone, session.timezone)
        compose.onNodeWithTag("record_pause").assertIsDisplayed()

        // Leaving the screen keeps the run; every tab offers the way back.
        compose.onNodeWithTag("record_back").performClick()
        compose.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        compose.onNodeWithTag("recording_return_strip").assertTextContains("● 记录中 · 0.00 km · 返回")
        compose.onNodeWithTag("nav_tab_account").performClick()
        compose.onNodeWithTag("logout_button").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("account_logout_blocked").assertIsDisplayed()

        compose.onNodeWithTag("recording_return_strip").performClick()
        compose.onNodeWithTag("record_pause").assertIsDisplayed()

        // Record two fixes, pause and finish offline: the run waits in this account's queue.
        runBlocking {
            controller.onFix(runFix(0.0, clock.wall + 1_000))
            controller.onFix(runFix(25.0, clock.wall + 8_000))
        }
        compose.onNodeWithTag("record_pause").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("record_finish").performClick()
        compose.onNodeWithTag("record_finish_confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("record_saved_upload_status").assertTextContains("已保存在本机，联网后自动上传")
        assertTrue("offline: nothing was sent", uploadAttempts.isEmpty())
        compose.onNodeWithTag("record_done").performClick()

        compose.onNodeWithTag("nav_tab_account").performClick()
        compose.onNodeWithTag("account_pending_uploads").performScrollTo().assertTextContains("1 条（仅本机）")
        compose.onNodeWithTag("account_pending_uploads_note").performScrollTo().assertIsDisplayed()
    }

    /**
     * P3 (PR #213 review): A's sign-in expires mid-run (forced logout) and B signs in on the same
     * phone. B's shell parks A's run, B sees no trace of it and can record; when A signs in again
     * the run is back with an account-switch notice and 继续 / 结束.
     */
    @Test
    fun aRunLeftByAnExpiredSignInIsParkedSoTheNextAccountCanRecord() {
        val other = session("22222222-2222-4222-8222-222222222222")
        var auth by mutableStateOf<AuthUiState.Authenticated?>(AuthUiState.Authenticated(session = signedIn))
        compose.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    val current = auth
                    // As in RunNoteApp: a fresh shell per signed-in account; null is the login screen.
                    if (current != null) {
                        key(current.session.user.id) {
                            CompanionShell(
                                authState = current,
                                repository = repository,
                                onRefreshSession = {},
                                onLogout = {},
                                recordingSupport = support,
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithTag("nav_record").performClick()
        compose.onNodeWithTag("record_start").performClick()
        compose.waitForIdle()
        runBlocking {
            controller.onFix(runFix(0.0, clock.wall + 1_000))
            controller.onFix(runFix(25.0, clock.wall + 8_000))
        }
        val runOfA = controller.state.value.session!!
        assertEquals(accountKeyOf(signedIn), runOfA.accountKey)

        // Forced logout (refresh failed), then B signs in.
        compose.runOnIdle { auth = null }
        compose.waitForIdle()
        clock.advance(30_000)
        compose.runOnIdle { auth = AuthUiState.Authenticated(session = other) }
        compose.waitForIdle()

        assertEquals("B's shell holds no session", null, controller.state.value.session)
        val parked = store.loadSession(runOfA.sessionId)!!
        assertEquals(RecordingPhase.RECOVERED, parked.phase)
        assertEquals(InterruptReason.ACCOUNT_SWITCH, parked.interruptReason)
        assertEquals(2, parked.pointCount)
        compose.onNodeWithTag("recording_return_strip").assertDoesNotExist()
        compose.onNodeWithTag("nav_record").performClick()
        compose.onNodeWithTag("record_foreign_session").assertDoesNotExist()
        compose.onNodeWithTag("record_start").assertIsDisplayed().performClick()
        compose.waitForIdle()
        val runOfB = controller.state.value.session!!
        assertEquals(accountKeyOf(other), runOfB.accountKey)
        assertEquals(RecordingPhase.RECORDING, runOfB.phase)
        compose.onNodeWithTag("record_pause").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("record_discard").performClick()
        compose.onNodeWithTag("record_discard_confirm").performClick()
        compose.waitForIdle()

        // A signs in again: the run is offered back, with the reason.
        compose.runOnIdle { auth = AuthUiState.Authenticated(session = signedIn) }
        compose.waitForIdle()
        compose.onNodeWithTag("recording_return_strip").assertTextContains("‖ 记录已暂停 · 0.02 km · 返回").performClick()
        compose.onNodeWithTag("record_recovered_notice")
            .assertTextContains("因登录失效、本机登录了其他账号而暂停保存", substring = true)
            .assertTextContains("已保留 2 个轨迹点", substring = true)
        compose.onNodeWithTag("record_resume").assertIsDisplayed()
        compose.onNodeWithTag("record_finish").assertIsDisplayed()
        assertEquals(runOfA.sessionId, controller.state.value.session!!.sessionId)
        assertTrue("nothing was uploaded for anyone", uploadAttempts.isEmpty())
    }
}
