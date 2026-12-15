package com.tingchieh.runnote.ui.recording

import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.ManualActivityDraft
import com.tingchieh.runnote.recording.TreadmillPhase
import com.tingchieh.runnote.recording.TreadmillPrefs
import com.tingchieh.runnote.recording.TreadmillReviewSeed
import com.tingchieh.runnote.recording.TreadmillStateMachine
import com.tingchieh.runnote.ui.activity.ActivityEditSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class TreadmillScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val shanghai = ZoneId.of("Asia/Shanghai")

    @Test
    fun switchToTreadmillStartsWithoutLocationPermission() {
        var started = false
        var quickLogged = false
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                var mode by remember { mutableStateOf(RecordMode.OUTDOOR) }
                RecordScreen(
                    state = RecordUiState(
                        screen = RecordScreenState.PreRun(
                            readiness = readiness(access = LocationAccess.NOT_REQUESTED, locationEnabled = false),
                            gps = GpsSignal.LocationDisabled,
                        ),
                        online = true,
                    ),
                    nowElapsedMs = 10_000L,
                    nowWallMs = NOW_WALL,
                    actions = RecordActions(),
                    zone = shanghai,
                    treadmillModeEnabled = true,
                    selectedMode = mode,
                    treadmillState = TreadmillUiState(prefs = TreadmillPrefs(lastSpeedKmh = 9.5, lastInclinePct = 1.0)),
                    treadmillActions = TreadmillActions(
                        onSelectMode = { mode = it },
                        onStartTimer = { started = true },
                        onQuickLog = { quickLogged = true },
                    ),
                )
            }
        }
        compose.onNodeWithTag("record_mode_treadmill").performClick()
        compose.onNodeWithTag("treadmill_no_gps_pill").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_start").performClick()
        compose.onNodeWithTag("treadmill_quick_log").performClick()
        assertTrue(started)
        assertTrue(quickLogged)
    }

    @Test
    fun activeTreadmillTimerControlsAndFinishFlow() {
        var session by mutableStateOf(
            TreadmillStateMachine.start(
                sessionId = "tm-1",
                accountKey = "acc",
                timezone = "Asia/Shanghai",
                nowWallMs = NOW_WALL - 600_000L,
                nowElapsedMs = 100_000L,
                initialSpeedKmh = 9.5,
                initialInclinePct = 1.0,
            ),
        )
        var finished = false
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                RecordScreen(
                    state = RecordUiState(RecordScreenState.PreRun(readiness(), GpsSignal.Unknown), online = true),
                    nowElapsedMs = 700_000L,
                    nowWallMs = NOW_WALL,
                    actions = RecordActions(),
                    zone = shanghai,
                    treadmillModeEnabled = true,
                    selectedMode = RecordMode.TREADMILL,
                    treadmillState = TreadmillUiState(session = session),
                    treadmillActions = TreadmillActions(
                        onSpeedChange = { speed -> session = TreadmillStateMachine.updateSpeed(session, speed, NOW_WALL, 700_000L) },
                        onInclineChange = { inc -> session = TreadmillStateMachine.updateIncline(session, inc) },
                        onPause = { session = TreadmillStateMachine.pause(session, NOW_WALL, 700_000L) },
                        onFinishToReview = { finished = true },
                    ),
                )
            }
        }
        compose.onNodeWithTag("treadmill_elapsed").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_speed_inc").performClick()
        assertEquals(10.0, session.currentSpeedKmh!!, 0.01)
        compose.onNodeWithTag("treadmill_incline_inc").performClick()
        assertEquals(1.5, session.currentInclinePct!!, 0.01)
        compose.onNodeWithTag("treadmill_pause").performClick()
        assertEquals(TreadmillPhase.PAUSED, session.phase)
        compose.onNodeWithTag("treadmill_finish").performScrollTo().performClick()
        compose.onNodeWithTag("treadmill_finish_confirm").performClick()
        assertTrue(finished)
    }

    @Test
    fun quickLogSubmitsCalibratedTreadmillDraftWithShoeAndIncline() {
        var submitted: ManualActivityDraft? = null
        val shoe = ShoeItem(
            id = "11111111-1111-1111-1111-111111111111",
            name = "Pegasus 41",
            initialDistanceM = 0.0,
            activityDistanceM = 120_000.0,
            totalDistanceM = 120_000.0,
            activityCount = 20,
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-12-01T00:00:00Z",
        )
        compose.setContent {
            RunNoteTheme(darkTheme = true, useLiquidGlass = false, reduceMotion = true) {
                RecordScreen(
                    state = RecordUiState(RecordScreenState.PreRun(readiness(), GpsSignal.Unknown), online = true),
                    nowElapsedMs = 0L,
                    nowWallMs = NOW_WALL,
                    actions = RecordActions(),
                    zone = shanghai,
                    treadmillModeEnabled = true,
                    selectedMode = RecordMode.TREADMILL,
                    accountKey = "acc-1",
                    timezone = "Asia/Shanghai",
                    treadmillState = TreadmillUiState(
                        pendingReview = TreadmillReviewSeed(
                            sessionId = null,
                            recordingMethod = ManualActivityDraft.METHOD_QUICK_LOG,
                            startedAtWallMs = null,
                            endedAtWallMs = null,
                            timerSeconds = 1800,
                            elapsedSeconds = 1800,
                            initialDistanceKm = 5.0,
                            inclinePct = 1.0,
                            shoeId = null,
                            speedKmhHint = null,
                            wasEstimated = false,
                        ),
                        activeShoes = listOf(shoe),
                    ),
                    treadmillActions = TreadmillActions(onSubmitReview = { submitted = it }),
                )
            }
        }
        compose.onNodeWithTag("treadmill_dist_inc").performClick()
        compose.onNodeWithTag("treadmill_dur_preset_45").performScrollTo().performClick()
        compose.onNodeWithTag("treadmill_review_scroll").performTouchInput { swipeUp() }
        compose.onNodeWithTag("treadmill_incline_2").performClick()
        compose.onNodeWithTag("treadmill_review_scroll").performTouchInput { swipeUp() }
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").performClick()
        compose.onNodeWithTag("treadmill_save").performClick()

        val draft = submitted
        assertNotNull(draft)
        assertEquals(5100.0, draft!!.distanceM, 0.1)
        assertEquals(2700.0, draft.timerSeconds, 0.1)
        assertEquals(2.0, draft.inclinePct!!, 0.01)
        assertEquals(shoe.id, draft.shoeId)
        assertEquals(ManualActivityDraft.MODE_TREADMILL, draft.mode)
        assertEquals("跑步机", draft.category)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp")
    fun reviewPageRendersCleanlyAt320dp200PercentFont() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2.0f)) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    TreadmillReviewPage(
                        seed = TreadmillReviewSeed(
                            sessionId = "s-narrow",
                            recordingMethod = ManualActivityDraft.METHOD_TIMER,
                            startedAtWallMs = NOW_WALL - 1_800_000L,
                            endedAtWallMs = NOW_WALL,
                            timerSeconds = 1800,
                            elapsedSeconds = 1800,
                            initialDistanceKm = 5.0,
                            inclinePct = 1.0,
                            shoeId = null,
                            speedKmhHint = 10.0,
                            wasEstimated = true,
                        ),
                        accountKey = "acc",
                        timezone = "Asia/Shanghai",
                        activeShoes = emptyList(),
                        nowWallMs = NOW_WALL,
                        newDraftId = { "id-1" },
                        onBack = {},
                        onSubmit = {},
                        zone = shanghai,
                    )
                }
            }
        }
        compose.onNodeWithTag("treadmill_save").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_distance_value").assertIsDisplayed()
    }

    @Test
    fun detailRulerCardAndManualEditSupportWorkForTreadmillActivity() {
        val manualRun = ActivityItem(
            id = "22222222-2222-2222-2222-222222222222",
            title = "午后跑步机",
            category = "跑步机",
            activityDate = "2026-12-15",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-15T08:02:00Z",
            endedAt = "2026-12-15T08:30:14Z",
            distanceM = 5240.0,
            elapsedSeconds = 1694.0,
            timerSeconds = 1694.0,
            avgPaceSecondsPerKm = 323.282,
            temporalQuality = TemporalQuality.MANUAL,
            metricsVersion = "manual-v1",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = false,
            createdAt = "2026-12-15T08:31:00Z",
            activityMode = "treadmill",
            recordingMethod = "timer",
            inclinePct = 1.0,
        )
        assertTrue(manualRun.isTreadmill)
        assertTrue(manualRun.isManualEditable)

        val form = ActivityEditSupport.fromActivity(manualRun)
        assertEquals("5.24", form.distanceKmInput)
        assertEquals("28", form.durationMinutesInput)
        assertEquals("14", form.durationSecondsInput)
        assertEquals("1.0", form.inclineInput)
        val patch = ActivityEditSupport.buildPatch(
            manualRun,
            form.copy(distanceKmInput = "6.00", durationMinutesInput = "30", durationSecondsInput = "0", inclineInput = ""),
        )
        assertEquals(6000.0, patch.distanceM!!, 0.1)
        assertEquals(1800.0, patch.timerSeconds!!, 0.1)
        assertTrue(patch.clearInclinePct)
        assertNull(patch.inclinePct)

        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                TreadmillDetailRulerCard(activity = manualRun, shoeName = "Pegasus 41")
            }
        }
        compose.onNodeWithTag("activity_treadmill_ruler_card").assertIsDisplayed()
        compose.onNodeWithText("室内里程标尺 · 无 GPS").assertIsDisplayed()
        compose.onNodeWithText("坡度 1.0%").assertIsDisplayed()
        compose.onNodeWithText("Pegasus 41").assertIsDisplayed()
    }

    @Test
    fun customInclineDoesNotHighlightPresetAndShoeCardTogglesCleanly() {
        var submitted: ManualActivityDraft? = null
        val shoe = ShoeItem(
            id = "33333333-3333-3333-3333-333333333333",
            name = "rebel 4",
            brand = "New Balance",
            model = "FuelCell",
            initialDistanceM = 0.0,
            activityDistanceM = 84_500.0,
            totalDistanceM = 84_500.0,
            activityCount = 12,
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-12-01T00:00:00Z",
        )
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                TreadmillReviewPage(
                    seed = TreadmillReviewSeed(
                        sessionId = "s-custom",
                        recordingMethod = ManualActivityDraft.METHOD_TIMER,
                        startedAtWallMs = NOW_WALL - 1_800_000L,
                        endedAtWallMs = NOW_WALL,
                        timerSeconds = 1800,
                        elapsedSeconds = 1800,
                        initialDistanceKm = 5.0,
                        inclinePct = 3.5,
                        shoeId = null,
                        speedKmhHint = 10.0,
                        wasEstimated = true,
                    ),
                    accountKey = "acc-1",
                    timezone = "Asia/Shanghai",
                    activeShoes = listOf(shoe),
                    nowWallMs = NOW_WALL,
                    newDraftId = { "id-custom" },
                    onBack = {},
                    onSubmit = { submitted = it },
                    zone = shanghai,
                )
            }
        }
        compose.onNodeWithTag("treadmill_review_scroll").performTouchInput { swipeUp() }
        compose.onNodeWithTag("treadmill_review_scroll").performTouchInput { swipeUp() }
        // 3.5% custom incline must NOT falsely select the 2.0% preset chip
        compose.onNodeWithTag("treadmill_incline_row").assertIsDisplayed()
        compose.onNodeWithText("3.5% ›").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_incline_2").assertIsNotSelected()
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").assertIsNotSelected()

        // Select the editorial shoe card tile, verify selected + clear link toggles cleanly
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").performClick()
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").assertIsSelected()
        compose.onNodeWithTag("treadmill_shoe_none").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_shoe_none").performClick()
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").assertIsNotSelected()
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").performClick()
        compose.onNodeWithTag("treadmill_shoe_${shoe.id}").assertIsSelected()

        compose.onNodeWithTag("treadmill_save").performClick()
        assertEquals(3.5, submitted!!.inclinePct!!, 0.01)
        assertEquals(shoe.id, submitted!!.shoeId)
    }

    @Test
    fun activeTreadmillPauseResumeMorphAndKeepAwakeToggleWorkCleanly() {
        var session by mutableStateOf(
            TreadmillStateMachine.start(
                sessionId = "tm-morph",
                accountKey = "acc",
                timezone = "Asia/Shanghai",
                nowWallMs = NOW_WALL - 60_000L,
                nowElapsedMs = 100_000L,
                initialSpeedKmh = 9.5,
                initialInclinePct = 1.0,
            ),
        )
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                TreadmillActivePage(
                    session = session,
                    online = true,
                    nowElapsedMs = 160_000L,
                    onBack = {},
                    actions = TreadmillActions(
                        onPause = { session = TreadmillStateMachine.pause(session, NOW_WALL, 160_000L) },
                        onResume = { session = TreadmillStateMachine.resume(session, NOW_WALL + 2_000L, 162_000L) },
                    ),
                )
            }
        }
        compose.onNodeWithTag("treadmill_keep_awake").performClick()
        compose.onNodeWithText("常亮关").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_pause").performClick()
        compose.onNodeWithTag("treadmill_resume").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_finish").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_discard").assertIsDisplayed()
        compose.onNodeWithTag("treadmill_resume").performClick()
        compose.onNodeWithTag("treadmill_pause").assertIsDisplayed()
    }

    @Test
    fun untouchedSubTenMeterDistanceIsPreservedOnTitleOnlyEdit() {
        val manualRun = ActivityItem(
            id = "44444444-4444-4444-4444-444444444444",
            title = "原标题",
            category = "跑步机",
            activityDate = "2026-12-15",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-15T08:02:00Z",
            endedAt = "2026-12-15T08:30:14Z",
            distanceM = 5244.0,
            elapsedSeconds = 1694.4,
            timerSeconds = 1694.4,
            avgPaceSecondsPerKm = 323.1,
            temporalQuality = TemporalQuality.MANUAL,
            metricsVersion = "manual-v1",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = false,
            createdAt = "2026-12-15T08:31:00Z",
            activityMode = "treadmill",
            recordingMethod = "manual",
            inclinePct = 1.25,
        )
        val initialForm = ActivityEditSupport.fromActivity(manualRun)
        assertEquals("5.24", initialForm.distanceKmInput)
        val titleOnlyPatch = ActivityEditSupport.buildPatch(
            manualRun,
            initialForm.copy(title = "新标题"),
        )
        assertEquals("新标题", titleOnlyPatch.title)
        assertNull(titleOnlyPatch.distanceM)
        assertNull(titleOnlyPatch.timerSeconds)
        assertNull(titleOnlyPatch.inclinePct)
        assertFalse(titleOnlyPatch.clearInclinePct)

        val distanceEditedPatch = ActivityEditSupport.buildPatch(
            manualRun,
            initialForm.copy(distanceKmInput = "5.25"),
        )
        assertEquals(5250.0, distanceEditedPatch.distanceM!!, 0.1)
    }

    @Test
    fun quickLogUsesAccountTimezoneForDefaultsAndRetainsSingleIdempotencyKey() {
        val submissions = mutableListOf<ManualActivityDraft>()
        var nextSeq = 0
        var submitting by mutableStateOf(false)
        // 2026-12-15 18:30Z = 2026-12-15 13:30 in New York, 2026-12-16 02:30 in Shanghai.
        val utcWallMs = Instant.parse("2026-12-15T18:30:00Z").toEpochMilli()
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                TreadmillReviewPage(
                    seed = TreadmillReviewSeed(
                        sessionId = null,
                        recordingMethod = ManualActivityDraft.METHOD_QUICK_LOG,
                        initialDistanceKm = 5.0,
                        wasEstimated = false,
                        timerSeconds = 1800,
                        elapsedSeconds = 1800,
                        inclinePct = 1.0,
                        speedKmhHint = null,
                        startedAtWallMs = null,
                        endedAtWallMs = null,
                        shoeId = null,
                    ),
                    accountKey = "acc",
                    timezone = "Asia/Shanghai",
                    activeShoes = emptyList(),
                    nowWallMs = utcWallMs,
                    newDraftId = { "quick-${++nextSeq}" },
                    onBack = {},
                    onSubmit = { submissions += it },
                    zone = ZoneId.of("America/New_York"),
                    isSubmitting = submitting,
                )
            }
        }
        compose.onNodeWithTag("treadmill_save").performClick()
        assertEquals(1, submissions.size)
        assertEquals("2026-12-16", submissions[0].activityDate)
        assertEquals("2026-12-16T02:30:00+08:00", submissions[0].startedAtIso)
        assertEquals("quick-1", submissions[0].idempotencyKey)

        // Concurrent tap while submitting is blocked
        compose.runOnIdle { submitting = true }
        compose.onNodeWithTag("treadmill_save").assertIsNotEnabled()
        compose.onNodeWithTag("treadmill_save").performClick()
        assertEquals(1, submissions.size)

        // Retry after persistence error reuses the exact same idempotency key
        compose.runOnIdle { submitting = false }
        compose.onNodeWithTag("treadmill_save").performClick()
        assertEquals(2, submissions.size)
        assertEquals("quick-1", submissions[1].idempotencyKey)
        assertEquals(1, nextSeq)
    }
}
