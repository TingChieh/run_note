package com.tingchieh.runnote.ui.trends

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.SymptomStat
import com.tingchieh.runnote.wellbeing.TrendDay
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingTrendRange
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Verifies the wellbeing trends screen across the 390×844, 768×1024 and 1440×900 reference
 * viewports in both light and dark modes with zero horizontal overflow or zero-width controls.
 * Robolectric renders go to `build/outputs/compose-screenshots/trends/` and are not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WellbeingTrendsLayoutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/trends").apply { mkdirs() }
    private val darkTheme = mutableStateOf(false)
    private val screenState = mutableStateOf(readyState(WellbeingTrendRange.SEVEN))
    private var mounted = false

    private fun readyState(range: WellbeingTrendRange): WellbeingTrendsUiState {
        val end = LocalDate.parse("2026-12-03")
        val start = end.minusDays((range.days - 1).toLong())
        val series = (0 until range.days).map { idx ->
            val day = start.plusDays(idx.toLong())
            val hasData = idx % 3 != 1
            TrendDay(
                date = day,
                ratings = if (hasData) {
                    mapOf(
                        WellbeingRating.MOOD to 5 + (idx % 5),
                        WellbeingRating.ANXIETY to 2 + (idx % 4),
                        WellbeingRating.ENERGY to 4 + (idx % 5),
                        WellbeingRating.FOCUS to 6 + (idx % 4),
                        WellbeingRating.FUNCTIONING to 7,
                        WellbeingRating.SLEEP_QUALITY to 6 + (idx % 3),
                    )
                } else {
                    emptyMap()
                },
                sleepHours = if (hasData) BigDecimal("7.25") else null,
                sleepWakeups = if (hasData) idx % 4 else null,
                doseCount = if (hasData) 1 else 0,
                symptomCount = if (idx % 4 == 0) 2 else 0,
                symptomMaxSeverity = null,
            )
        }
        return WellbeingTrendsUiState(
            selectedRange = range,
            loading = false,
            trends = WellbeingTrends(
                days = range.days,
                start = start,
                end = end,
                timezone = "Asia/Shanghai",
                recordedDays = series.count { it.ratings.isNotEmpty() },
                series = series,
                symptoms = listOf(SymptomStat("头晕", 2, 2, null, null, 0)),
            ),
            sideEffectDay = end,
            sideEffectNames = listOf("头晕", "轻微恶心", "困倦、嗜睡"),
        )
    }

    private fun show(state: WellbeingTrendsUiState, dark: Boolean) {
        darkTheme.value = dark
        screenState.value = state
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(darkTheme = darkTheme.value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        WellbeingTrendsScreen(state = screenState.value, actions = WellbeingTrendsActions())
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

    private fun assertNothingOverflows() {
        val root = compose.onRoot().fetchSemanticsNode()
        val width = root.size.width.toFloat()
        fun visit(node: SemanticsNode) {
            val left = node.positionInRoot.x
            val right = left + node.size.width
            val label = node.config.getOrNull(SemanticsProperties.TestTag)
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            assertTrue("$label overflows: $left..$right (window $width)", left >= -0.5f && right <= width + 0.5f)
            if (SemanticsActions.OnClick in node.config && node.size.width <= 0) {
                fail("$label: a control was squeezed to zero width")
            }
            node.children.forEach(::visit)
        }
        visit(root)
    }

    private fun assertSingleColumn() {
        val mood = bounds("trends_card_mood")
        val anxiety = bounds("trends_card_anxiety")
        assertTrue("anxiety card sits below mood card", anxiety.top >= mood.bottom)
        assertTrue("cards keep single-column measure", mood.right - mood.left <= 640.dp)
    }

    private fun both(state: WellbeingTrendsUiState, name: String, check: () -> Unit) {
        show(state, dark = false)
        check()
        assertNothingOverflows()
        save("${name}_light")
        show(state, dark = true)
        check()
        assertNothingOverflows()
        save("${name}_dark")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
    fun phone390x844SingleColumn7And30Days() {
        both(readyState(WellbeingTrendRange.SEVEN), "trends_390x844_7d") {
            assertSingleColumn()
        }
        both(readyState(WellbeingTrendRange.THIRTY), "trends_390x844_30d") {
            assertSingleColumn()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun tablet768x1024SingleColumn() {
        both(readyState(WellbeingTrendRange.FOURTEEN), "trends_768x1024_14d") {
            assertSingleColumn()
            val mood = bounds("trends_card_mood")
            assertTrue("column is centered", mood.left > 0.dp)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun desktop1440x900TwoColumns() {
        both(readyState(WellbeingTrendRange.THIRTY), "trends_1440x900_30d") {
            val mood = bounds("trends_card_mood")
            val anxiety = bounds("trends_card_anxiety")
            assertTrue("two columns", anxiety.left >= mood.right)
            assertTrue("first pair shares the top", anxiety.top < mood.bottom)
            val sleep = bounds("trends_card_sleep")
            val effects = bounds("trends_side_effects_card")
            assertTrue("side effects sits beside sleep", effects.left >= sleep.right)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h3000dp-mdpi")
    fun phoneFullPageForReview() {
        both(readyState(WellbeingTrendRange.SEVEN), "trends_390_full_7d") {
            assertSingleColumn()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h1400dp-mdpi")
    fun desktopFullPageForReview() {
        both(readyState(WellbeingTrendRange.THIRTY), "trends_1440_full_30d") {
            val sleep = bounds("trends_card_sleep")
            val effects = bounds("trends_side_effects_card")
            assertTrue("side effects sits beside sleep", effects.left >= sleep.right)
        }
    }
}
