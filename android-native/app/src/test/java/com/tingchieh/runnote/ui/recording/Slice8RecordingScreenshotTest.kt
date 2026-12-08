package com.tingchieh.runnote.ui.recording

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId

/**
 * Slice 8 renders of start / recording / paused / finish in light, dark and 200% font, written to
 * `build/outputs/compose-screenshots/slice8/` for review (synthetic data, not device screenshots,
 * not compared). It also asserts that wallpaper colour never reaches the recording safety surfaces.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class Slice8RecordingScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/slice8").apply { mkdirs() }

    private data class Look(val dark: Boolean, val fontScale: Float, val palette: String? = null)

    private var look by mutableStateOf(Look(false, 1f))

    private fun show(state: RecordUiState, initial: Look) {
        look = initial
        compose.setContent {
            val current = look
            key(current) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, current.fontScale)) {
                    RunNoteTheme(
                        darkTheme = current.dark,
                        useSystemColor = current.palette != null,
                        reduceMotion = true,
                        sdkInt = Build.VERSION_CODES.S,
                        dynamicColorSchemeProvider = { dark ->
                            current.palette?.let { ScreenshotBaselineSupport.loadDynamicFixtureScheme(it, dark) }
                        },
                    ) {
                        RecordScreen(state, 1_230_000, NOW_WALL, RecordActions(), zone = ZoneId.of("Asia/Shanghai"))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bitmap(): Bitmap {
        var result: Bitmap? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            root.draw(canvas)
            ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }?.window?.let { window ->
                val dialog = window.decorView
                if (window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                    canvas.drawColor(Color.argb((window.attributes.dimAmount * 255).toInt(), 0, 0, 0))
                }
                canvas.translate((root.width - dialog.width) / 2f, (root.height - dialog.height) / 2f)
                dialog.draw(canvas)
            }
            result = image
        }
        return requireNotNull(result)
    }

    private fun save(name: String) {
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { bitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private fun matrix(name: String, state: RecordUiState) {
        show(state, Look(false, 1f))
        for ((suffix, next) in listOf("light" to Look(false, 1f), "dark" to Look(true, 1f), "200" to Look(false, 2f))) {
            compose.runOnIdle { look = next }
            compose.waitForIdle()
            save("${name}_$suffix")
        }
    }

    private fun active(phase: RecordingPhase) = RecordUiState(
        RecordScreenState.Active(syntheticSession(phase), readiness(), GpsSignal.Fix(6f, 400)),
        online = true,
    )

    private fun finished(): RecordUiState {
        val item = syntheticItem(UploadStatus.UPLOADED)
        return RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = true)
    }

    @Test
    fun start() = matrix("start", RecordUiState(RecordScreenState.PreRun(readiness(), GpsSignal.Fix(6f, 300)), online = true))

    @Test
    fun recording() = matrix("recording", active(RecordingPhase.RECORDING))

    @Test
    fun paused() = matrix("paused", active(RecordingPhase.PAUSED))

    @Test
    fun finish() = matrix("finished", finished())

    private fun dialog(name: String, button: String, dark: Boolean, fontScale: Float) {
        // A dialog is its own window and follows the system font scale, not a composition override.
        RuntimeEnvironment.setFontScale(fontScale)
        show(active(RecordingPhase.PAUSED), Look(dark, 1f))
        compose.onNodeWithTag(button).performScrollTo().performClick()
        compose.waitForIdle()
        save(name)
    }

    @Test
    fun finishConfirmLight() = dialog("finish_confirm_light", "record_finish", dark = false, fontScale = 1f)

    @Test
    fun finishConfirmDark() = dialog("finish_confirm_dark", "record_finish", dark = true, fontScale = 1f)

    @Test
    fun finishConfirmDoubleFont() = dialog("finish_confirm_200", "record_finish", dark = false, fontScale = 2f)

    @Test
    fun discardConfirmLight() = dialog("discard_confirm_light", "record_discard", dark = false, fontScale = 1f)

    @Test
    fun discardConfirmDark() = dialog("discard_confirm_dark", "record_discard", dark = true, fontScale = 1f)

    /** Renders the same state under the brand scheme and a wallpaper scheme; the pixels must match. */
    private fun assertWallpaperIndependent(dark: Boolean, phase: RecordingPhase, open: String? = null) {
        show(active(phase), Look(dark, 1f))
        fun render(palette: String?): Bitmap {
            compose.runOnIdle { look = Look(dark, 1f, palette) }
            compose.waitForIdle()
            if (open != null) {
                compose.onNodeWithTag(open).performClick()
                compose.waitForIdle()
            }
            return bitmap()
        }
        val brand = render(null)
        val wallpaper = render("orange")
        assertTrue("$phase dark=$dark open=$open changed with the wallpaper scheme", brand.sameAs(wallpaper))
    }

    @Test
    fun recordingSurfaceIgnoresWallpaperLight() = assertWallpaperIndependent(false, RecordingPhase.RECORDING)

    @Test
    fun pausedSurfaceIgnoresWallpaperDark() = assertWallpaperIndependent(true, RecordingPhase.PAUSED)

    @Test
    fun discardConfirmationIgnoresWallpaper() = assertWallpaperIndependent(false, RecordingPhase.PAUSED, open = "record_discard")
}
