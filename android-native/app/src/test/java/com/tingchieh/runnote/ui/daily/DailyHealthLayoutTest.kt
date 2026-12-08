package com.tingchieh.runnote.ui.daily

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider

/**
 * The daily screen's responsive layout at the three reference viewports, light and dark.
 *
 * Renders are written to `build/outputs/compose-screenshots/daily/` for review; they are
 * Robolectric software renders, not device screenshots, and are not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DailyHealthLayoutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/daily").apply { mkdirs() }

    private val darkTheme = mutableStateOf(false)
    private var mounted = false

    private fun show(dark: Boolean) {
        darkTheme.value = dark
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(darkTheme = darkTheme.value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DailyHealthScreen(state = editedState(), health = fixtureHealth, actions = DailyHealthActions(), zone = ZoneId.of("Asia/Shanghai"))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun save(name: String) {
        val bitmap = ScreenshotBaselineSupport.captureComposeBitmap(compose)
        FileOutputStream(File(outDir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun assertStacked() {
        val health = bounds("daily_hc_card")
        val wellbeing = bounds("daily_wellbeing_card")
        assertTrue("check-in sits below the health summary", wellbeing.top >= health.bottom)
        assertTrue("cards are not wider than the single-column measure", health.right - health.left <= 640.dp)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
    fun phoneStacksOneColumn() {
        show(dark = false)
        assertStacked()
        save("daily_390x844_light")
        show(dark = true)
        assertStacked()
        save("daily_390x844_dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h3600dp-mdpi")
    fun phoneFullPageForReview() {
        show(dark = false)
        save("daily_390_fullpage_light")
        show(dark = true)
        save("daily_390_fullpage_dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-mdpi")
    fun doubleFontSizeKeepsEveryControlInsideTheWidth() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                RunNoteTheme {
                    DailyHealthScreen(state = editedState(), health = fixtureHealth, actions = DailyHealthActions(), zone = ZoneId.of("Asia/Shanghai"))
                }
            }
        }
        val width = compose.onRoot().getUnclippedBoundsInRoot().right
        val controls = listOf(
            "wellbeing_mood_slider", "wellbeing_mood_clear", "wellbeing_sleep_hours_pick", "wellbeing_sleep_hours_clear",
            "wellbeing_sleep_wakeups_minus", "wellbeing_sleep_wakeups_plus", "wellbeing_sleep_wakeups_clear",
            "wellbeing_note", "wellbeing_save",
        )
        controls.forEach { tag ->
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            val bounds = bounds(tag)
            assertTrue("$tag stays inside the width", bounds.left >= 0.dp && bounds.right <= width)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun tabletKeepsAReadableColumn() {
        show(dark = false)
        assertStacked()
        val health = bounds("daily_hc_card")
        assertTrue("the column is centred", health.left > 0.dp)
        save("daily_768x1024_light")
        show(dark = true)
        save("daily_768x1024_dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun desktopPutsTheCheckInBesideTheSummary() {
        show(dark = false)
        val health = bounds("daily_hc_card")
        val wellbeing = bounds("daily_wellbeing_card")
        assertTrue("two columns", wellbeing.left >= health.right)
        assertTrue("both columns start at the top", wellbeing.top < health.bottom)
        save("daily_1440x900_light")
        show(dark = true)
        save("daily_1440x900_dark")
    }
}
