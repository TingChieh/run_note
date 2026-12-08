package com.tingchieh.runnote.ui.recording

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/**
 * What a restyle of the recording screen must not move: the 1.5 s hold-to-finish timing, which
 * actions each state offers, and how notices and headings are exposed to screen readers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class RecordSafetyContractTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: RecordUiState) {
        compose.setContent {
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                RecordScreen(
                    state = state,
                    nowElapsedMs = 1_230_000,
                    nowWallMs = NOW_WALL,
                    zone = ZoneId.of("Asia/Shanghai"),
                    actions = RecordActions(
                        onFinish = { calls += "finish" },
                        onDiscard = { calls += "discard" },
                    ),
                )
            }
        }
    }

    private fun paused() = RecordUiState(
        RecordScreenState.Active(syntheticSession(RecordingPhase.PAUSED), readiness(), GpsSignal.Unknown),
        online = true,
    )

    /** Presses the finish button, lets [millis] of animation time pass, then releases. */
    private fun holdFinishFor(millis: Long) {
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("record_finish").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(millis)
        compose.onNodeWithTag("record_finish").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun releasingBeforeTheHoldCompletesAsksInsteadOfFinishing() {
        show(paused())
        holdFinishFor(1_300)
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithText("结束并保存？").assertExists()
    }

    @Test
    fun holdingThroughTheHoldTimeFinishesOnceWithoutADialog() {
        show(paused())
        holdFinishFor(1_700)
        assertEquals(listOf("finish"), calls)
        compose.onNodeWithText("结束并保存？").assertDoesNotExist()
    }

    @Test
    fun screenReaderActivationAsksBeforeFinishing() {
        show(paused())
        compose.onNodeWithTag("record_finish").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("结束并保存？").assertExists()
        assertEquals(emptyList<String>(), calls)
    }

    private val actionTags = listOf(
        "record_request_permission", "record_open_app_settings", "record_open_location_settings", "record_start",
        "record_pause", "record_resume", "record_finish", "record_discard", "record_save_retry", "record_done",
    )

    private fun assertOnlyActions(vararg expected: String) {
        val present = actionTags.filter { tag ->
            compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag)).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(expected.toList(), present)
    }

    @Test
    fun readyToStartOffersOnlyStart() {
        show(RecordUiState(RecordScreenState.PreRun(readiness(), GpsSignal.Fix(6f, 300)), online = true))
        assertOnlyActions("record_start")
    }

    @Test
    fun recordingOffersOnlyPause() {
        show(RecordUiState(RecordScreenState.Active(syntheticSession(RecordingPhase.RECORDING), readiness(), GpsSignal.Fix(6f, 400)), online = true))
        assertOnlyActions("record_pause")
    }

    @Test
    fun pausedOffersResumeFinishAndDiscard() {
        show(paused())
        assertOnlyActions("record_resume", "record_finish", "record_discard")
    }

    @Test
    fun savedOffersOnlyDone() {
        val item = syntheticItem(UploadStatus.PENDING)
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = false))
        assertOnlyActions("record_done")
    }

    private fun liveRegion(mode: LiveRegionMode) = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    @Test
    fun warningsAboutTheRunStayAssertive() {
        show(
            RecordUiState(
                RecordScreenState.PreRun(readiness(notifications = false, batterySaver = true), GpsSignal.Searching),
                online = true,
            ),
        )
        compose.onNodeWithTag("record_notifications_denied").assert(liveRegion(LiveRegionMode.Assertive))
        compose.onNodeWithTag("record_battery_saver").assert(liveRegion(LiveRegionMode.Assertive))
    }

    @Test
    fun firstPermissionExplanationIsPolite() {
        show(RecordUiState(RecordScreenState.PreRun(readiness(access = LocationAccess.NOT_REQUESTED), GpsSignal.Unknown), online = true))
        compose.onNodeWithTag("record_permission_notice").assert(liveRegion(LiveRegionMode.Polite))
    }

    @Test
    fun deniedPermissionIsAssertive() {
        show(RecordUiState(RecordScreenState.PreRun(readiness(access = LocationAccess.DENIED_PERMANENTLY), GpsSignal.Unknown), online = true))
        compose.onNodeWithTag("record_permission_notice").assert(liveRegion(LiveRegionMode.Assertive))
    }

    private fun assertHeading(text: String) {
        compose.onNodeWithText(text).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun preRunKeepsItsHeadings() {
        show(
            RecordUiState(
                RecordScreenState.PreRun(readiness(), GpsSignal.Fix(6f, 300)),
                online = true,
                queue = listOf(syntheticItem(UploadStatus.PENDING)),
            ),
        )
        assertHeading("开跑")
        assertHeading("GPS 记录")
        assertHeading("本机记录")
    }

    @Test
    fun savedPageKeepsItsHeadings() {
        val item = syntheticItem(UploadStatus.PENDING)
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = false))
        assertHeading("开跑")
        assertHeading("跑步已保存在本机")
    }
}
