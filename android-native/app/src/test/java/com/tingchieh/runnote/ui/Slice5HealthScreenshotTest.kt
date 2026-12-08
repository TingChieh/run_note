package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.ui.daily.DailyHealthActions
import com.tingchieh.runnote.ui.daily.DailyHealthScreen
import com.tingchieh.runnote.ui.daily.DailyUiState
import com.tingchieh.runnote.ui.daily.WellbeingSectionState
import com.tingchieh.runnote.ui.daily.WellbeingStatus
import com.tingchieh.runnote.ui.daily.dailyState
import com.tingchieh.runnote.ui.daily.editedState
import com.tingchieh.runnote.ui.daily.emptyWellbeing
import com.tingchieh.runnote.ui.daily.fixtureHealth
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.PermissionPrompt
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId

/**
 * Synthetic-data renders for Slice 5 (健康), written to `build/outputs/compose-screenshots/slice5/`
 * for review. Robolectric software renders, not device screenshots and not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class Slice5HealthScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/slice5").apply { mkdirs() }

    private fun capture(
        name: String,
        state: DailyUiState = dailyState().copy(doseCount = 2),
        health: HealthUiState = fixtureHealth,
        dark: Boolean = false,
        fontScale: Float = 1f,
        expand: String? = null,
        scrollTo: String? = null,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RunNoteTheme(darkTheme = dark, reduceMotion = true) { Screen(state, health) }
            }
        }
        compose.waitForIdle()
        expand?.let { compose.onNodeWithTag(it).performScrollTo().performClick() }
        compose.waitForIdle()
        scrollTo?.let { compose.onNodeWithTag(it).performScrollTo() }
        compose.waitForIdle()
        var bitmap: Bitmap? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                .also { root.draw(Canvas(it)) }
        }
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    @Composable
    private fun Screen(state: DailyUiState, health: HealthUiState) {
        DailyHealthScreen(
            state = state,
            health = health,
            actions = DailyHealthActions(onOpenMedications = {}, onOpenTrends = {}, onOpenReport = {}),
            zone = ZoneId.of("Asia/Shanghai"),
        )
    }

    @Test
    fun healthLight() = capture("health_light")

    @Test
    fun healthDark() = capture("health_dark", dark = true)

    @Test
    fun healthAllMetrics() = capture("health_all_metrics", expand = "daily_hc_show_all")

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun healthDoubleFont() = capture("health_320_200", fontScale = 2f)

    @Test
    fun wellbeingFilled() = capture("wellbeing_filled", scrollTo = "wellbeing_functioning")

    @Test
    fun wellbeingSleepAndSave() = capture("wellbeing_sleep_save", scrollTo = "wellbeing_save")

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun wellbeingDoubleFont() = capture("wellbeing_320_200", fontScale = 2f, scrollTo = "wellbeing_sleep_hours_pick")

    @Test
    fun wellbeingEmpty() =
        capture("wellbeing_empty", state = dailyState(wellbeing = emptyWellbeing()), scrollTo = "wellbeing_functioning")

    @Test
    fun wellbeingConflict() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        val conflict = editing.copy(status = WellbeingStatus.Conflict("这一天的记录已在其他页面或设备更新，为避免覆盖，没有保存", null))
        capture("wellbeing_conflict", state = dailyState(wellbeing = conflict), scrollTo = "wellbeing_overwrite")
    }

    // The picker is a dialog window, which takes its font scale from the configuration, not from the
    // LocalDensity override that capture(fontScale = ...) installs.
    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun sleepPickerAtDoubleFontKeepsEveryButtonUsable() {
        compose.setContent { RunNoteTheme(reduceMotion = true) { Screen(dailyState(), fixtureHealth) } }
        compose.onNodeWithTag("wellbeing_sleep_hours_pick").performScrollTo().performClick()
        compose.waitForIdle()
        listOf(
            "sleep_picker_hours_minus", "sleep_picker_hours_plus",
            "sleep_picker_minutes_minus", "sleep_picker_minutes_plus",
        ).forEach { compose.onNodeWithTag(it).performScrollTo().assertIsDisplayed() }
        compose.onNodeWithTag("sleep_picker_confirm").assertIsDisplayed()
        compose.onNodeWithTag("sleep_picker_cancel").assertIsDisplayed()
        compose.runOnUiThread {
            val view = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File(outDir, "sleep_picker_320_200.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun cloudCopy() = capture(
        "cloud_copy",
        state = editedState(),
        expand = "cloud_disclosure",
        scrollTo = "cloud_delete_all",
    )

    @Test
    fun unsupported() = capture("state_unsupported", health = HealthUiState.Unsupported)

    @Test
    fun unauthorized() =
        capture("state_unauthorized", health = HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE))

    @Test
    fun readError() = capture("state_error", health = HealthUiState.Error("暂时无法访问 Health Connect，请稍后重试"))
}
