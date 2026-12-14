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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextLayoutResult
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo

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

    private val previewActions = DailyHealthActions(
        onOpenMedications = {},
        onOpenTrends = {},
        onOpenReport = {},
    )

    private fun show(dark: Boolean) {
        darkTheme.value = dark
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(darkTheme = darkTheme.value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DailyHealthScreen(
                            state = editedState().copy(doseCount = 2),
                            health = fixtureHealth,
                            actions = previewActions,
                            zone = ZoneId.of("Asia/Shanghai"),
                        )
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

    // The editor sheet is a dialog window: it takes its font scale from the configuration, so the
    // whole test runs at 200% through the qualifier instead of a LocalDensity override.
    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-mdpi", fontScale = 2.0f)
    fun doubleFontSizeKeepsEveryControlInsideTheWidth() {
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = editedState().copy(overview = WeekOverviewState.Ready(fixtureTrends())),
                    health = fixtureHealth,
                    actions = DailyHealthActions(),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        val width = compose.onRoot().getUnclippedBoundsInRoot().right
        val sleepLayouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText("7 小时 0 分"), useUnmergedTree = true)
            .performScrollTo()
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!.invoke(sleepLayouts)
        assertTrue("expected sleep average text layout", sleepLayouts.isNotEmpty())
        val sleepLayout = sleepLayouts.first()
        val lastLine = sleepLayout.lineCount - 1
        assertTrue("sleep average must not ellipsize at 320dp/200%", !sleepLayout.isLineEllipsized(lastLine))
        assertTrue(
            "full sleep average must remain visible at 320dp/200%",
            sleepLayout.getLineEnd(lastLine, visibleEnd = true) == "7 小时 0 分".length,
        )
        assertTrue(
            "sleep average fits within available width",
            sleepLayout.size.width <= sleepLayout.layoutInput.constraints.maxWidth,
        )
        compose.onNodeWithTag("wellbeing_open_editor").performScrollTo().assertIsDisplayed()
        assertTrue(bounds("wellbeing_open_editor").right <= width)
        compose.onNodeWithTag("wellbeing_open_editor").performClick()
        compose.waitForIdle()

        val sheetWidth = bounds("wellbeing_editor_sheet").right
        val close = bounds("wellbeing_editor_close")
        assertTrue("close stays inside the width: $close vs $sheetWidth", close.right <= sheetWidth)
        // 40dp visible icon container, 48dp touch target via minimumInteractiveComponentSize.
        compose.onNodeWithTag("wellbeing_editor_close").assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        // Sleep duration stacks label above value at 200% so "睡眠时长" never wraps awkwardly mid-word.
        val sleepLabelLayouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText("睡眠时长"), useUnmergedTree = true)
            .performScrollTo()
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!.invoke(sleepLabelLayouts)
        assertTrue("expected sleep duration label layout", sleepLabelLayouts.isNotEmpty())
        assertTrue(
            "睡眠时长 should stay on one line at 320dp/200% (got ${sleepLabelLayouts.first().lineCount} lines)",
            sleepLabelLayouts.first().lineCount == 1,
        )
        val controls = listOf(
            "wellbeing_sleep_apply", "wellbeing_sleep_hours_pick", "wellbeing_sleep_hours_clear",
            "wellbeing_sleep_wakeups", "wellbeing_sleep_wakeups_clear",
            "wellbeing_note", "wellbeing_save",
        )
        controls.forEach { tag ->
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            val bounds = bounds(tag)
            assertTrue("$tag stays inside the width", bounds.left >= 0.dp && bounds.right <= sheetWidth)
        }
        // Every slider, value and × stays inside the sheet at 200%.
        listOf("mood", "functioning").forEach { key ->
            listOf("", "_value", "_clear").filter { it != "_clear" || key == "mood" }.forEach { part ->
                val tag = "wellbeing_rating_$key$part"
                compose.onNodeWithTag(tag, useUnmergedTree = part == "_value").performScrollTo().assertIsDisplayed()
                val b = compose.onNodeWithTag(tag, useUnmergedTree = part == "_value").getUnclippedBoundsInRoot()
                assertTrue("$tag stays inside the width", b.left >= 0.dp && b.right <= sheetWidth)
            }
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
