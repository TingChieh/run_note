package com.tingchieh.runnote.ui.recording

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId

/** Synthetic-data screenshots of each recording state, light and dark (build/outputs/compose-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RecordScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String, dark: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent { RunNoteTheme(darkTheme = dark) { content() } }
        composeRule.waitForIdle()
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val root = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            bitmap = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                .also { root.draw(Canvas(it)) }
        }
        val shot = requireNotNull(bitmap)
        val pixel = shot.getPixel(4, 4)
        val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
        if (dark) assertTrue("$name should be dark, luma=$luma", luma < 90) else assertTrue("$name should be light, luma=$luma", luma > 180)
        val out = File("build/outputs/compose-screenshots").apply { mkdirs() }.resolve("$name.png")
        FileOutputStream(out).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 0)
    }

    private fun screen(state: RecordUiState, nowElapsed: Long = 1_230_000): @Composable () -> Unit = {
        RecordScreen(state, nowElapsed, NOW_WALL, RecordActions(), zone = ZoneId.of("Asia/Shanghai"))
    }

    private fun active(phase: RecordingPhase, online: Boolean = true, recoveredAt: Long? = null) = RecordUiState(
        RecordScreenState.Active(syntheticSession(phase, recoveredAt = recoveredAt), readiness(), GpsSignal.Fix(6f, 400)),
        online = online,
    )

    @Test
    fun preRunLight() = capture(
        "record_prerun_light",
        false,
        screen(
            RecordUiState(
                RecordScreenState.PreRun(readiness(), GpsSignal.Fix(6f, 300)),
                online = true,
                queue = listOf(syntheticItem(UploadStatus.FAILED, error = "网络不可用，联网后自动重试", retryAt = NOW_WALL + 45_000)),
            ),
        ),
    )

    @Test
    fun permissionLight() = capture(
        "record_permission_light",
        false,
        screen(RecordUiState(RecordScreenState.PreRun(readiness(access = LocationAccess.NOT_REQUESTED), GpsSignal.Unknown), online = true)),
    )

    @Test
    fun recordingLight() = capture("record_recording_light", false, screen(active(RecordingPhase.RECORDING, online = false)))

    @Test
    fun recordingDark() = capture("record_recording_dark", true, screen(active(RecordingPhase.RECORDING)))

    @Test
    fun pausedDark() = capture("record_paused_dark", true, screen(active(RecordingPhase.PAUSED)))

    @Test
    fun recoveredLight() = capture("record_recovered_light", false, screen(active(RecordingPhase.RECOVERED, recoveredAt = NOW_WALL - 60_000)))

    @Test
    fun savedOfflineLight() {
        val item = syntheticItem(UploadStatus.PENDING)
        capture("record_saved_offline_light", false, screen(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = false)))
    }

    @Test
    fun uploadErrorDark() {
        val item = syntheticItem(UploadStatus.FAILED, error = "服务器拒绝了这条记录（HTTP 422）", permanent = true)
        capture("record_upload_error_dark", true, screen(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = true)))
    }
}
