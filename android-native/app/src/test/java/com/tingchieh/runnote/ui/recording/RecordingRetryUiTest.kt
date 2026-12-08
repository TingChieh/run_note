package com.tingchieh.runnote.ui.recording

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.tingchieh.runnote.recording.GpxWriter
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingStateMachine
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.TrackPoint
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.recording.inMemoryRecordingDb
import com.tingchieh.runnote.recording.inMemoryRecordingStateDb
import com.tingchieh.runnote.recording.sessionIds
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shell's retry timer: a failed upload is retried when its backoff elapses, and the retry is
 * not cancelled by the queue update it causes (found on the API 36 emulator).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class RecordingRetryUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val signedIn = session("11111111-1111-4111-8111-111111111111")
    private val account = accountKeyOf(signedIn)
    private val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
    private val clock = FakeClock()
    private val attempts = mutableListOf<String>()
    private var online = true
    private var uploaderConnectivityChecks = 0
    private val networkEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val flakySource = object : RecordingUploadSource {
        override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult {
            attempts += request.idempotencyKey
            if (attempts.size == 1) throw RecordingUploadException.Network()
            return RecordingUploadResult("22222222-2222-4222-8222-222222222222", 120.0, 60.0, replayed = false)
        }
    }

    private val device = object : DeviceLocationStatus {
        override fun hasFineLocation() = true
        override fun hasCoarseLocation() = true
        override fun hasNotificationPermission() = true
        override fun isLocationEnabled() = true
        override fun gpsLimitedByBatterySaver() = false
    }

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

    /** Saves one run, shows the shell, and lets the first (failing) attempt run. */
    private fun startWithOneFailedUpload(): String {
        val id = "00000001-0000-4000-8000-000000000000"
        val points = listOf(
            TrackPoint(0, 0, 31.2300, 121.47, clock.wall - 60_000, 5f, null),
            TrackPoint(1, 0, 31.2311, 121.47, clock.wall - 1_000, 5f, null),
        )
        val finishing = RecordingStateMachine.start(id, account, "Asia/Shanghai", clock.wall - 61_000, 0)
            .copy(phase = RecordingPhase.FINISHING, pointCount = 2, lastPoint = points.last())
        store.finalize(finishing, GpxWriter.write(points, finishing.startedAtWallMs, "t"), clock.wall)

        val support = RecordingSupport(
            controller = RecordingController(store, clock, Dispatchers.Unconfined, sessionIds(), "test"),
            uploader = RecordingUploader(store, flakySource, isOnline = { uploaderConnectivityChecks++; online }, clock = { clock.wall }, io = Dispatchers.Unconfined, gate = FlushGate()),
            device = device,
            isOnline = { online },
            networkAvailable = networkEvents,
            wallClock = { clock.wall },
        )
        compose.mainClock.autoAdvance = false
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
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals("the first attempt runs on start", 1, attempts.size)
        val failed = store.queueItem(id)!!
        assertEquals(UploadStatus.FAILED, failed.status)
        assertEquals(clock.wall + 5_000, failed.nextRetryAtMs)
        return id
    }

    @Test
    fun aFailedUploadIsRetriedWhenItsBackoffElapses() {
        val id = startWithOneFailedUpload()
        clock.advance(5_000)
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        assertEquals(listOf(id, id), attempts)
        assertEquals(UploadStatus.UPLOADED, store.queueItem(id)!!.status)
    }

    @Test
    fun aFailedUploadWaitsOutItsBackoffOfflineAndUploadsOnReconnect() {
        val id = startWithOneFailedUpload()

        // Offline when the deadline passes: the timer does not flush (or spin); it waits for the network.
        online = false
        val checksBefore = uploaderConnectivityChecks
        clock.advance(5_000)
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        assertEquals(1, attempts.size)
        assertEquals("no flush is started while offline", checksBefore, uploaderConnectivityChecks)
        assertEquals(UploadStatus.FAILED, store.queueItem(id)!!.status)

        // Back online: the network-available event starts the flush that uploads it.
        online = true
        networkEvents.tryEmit(Unit)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals(listOf(id, id), attempts)
        assertEquals(UploadStatus.UPLOADED, store.queueItem(id)!!.status)
    }
}
