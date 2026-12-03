package com.tingchieh.runnote.ui.recording

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.InterruptReason
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.ui.theme.RunNoteTheme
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
import kotlin.math.abs
import java.time.ZoneId

/**
 * Layout coverage for the recording flow across widths (320 dp phone, 768 dp tablet, 1440 dp
 * desktop window), light and dark, and font scales 1.0 / 1.5 / 2.0 (applied through
 * [LocalDensity], the same value the system font size setting changes).
 *
 * Assertions are structural, not pixel comparisons: every key element and action exists, can be
 * reached (scrolled to where the page scrolls) and then lies fully inside the window; actions keep
 * the 48 dp touch target; no node runs past the window's left or right edge; and no text is
 * clipped or ellipsized. Each rendered case is also written to
 * `build/outputs/compose-screenshots/matrix/` (synthetic data) for review; those images are not
 * compared.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordLayoutMatrixTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Case(val state: State, val dark: Boolean, val fontScale: Float) {
        val name get() = "${state.name.lowercase()}_${if (dark) "dark" else "light"}_fs$fontScale"
    }

    enum class State { PRE_RUN, RECORDING, PAUSED, RECOVERED, SAVED_OFFLINE }

    /** Tags that must be visible (after scrolling, where the page scrolls); actions also get a size check. */
    private fun expected(state: State): Pair<List<String>, List<String>> = when (state) {
        State.PRE_RUN -> listOf("record_back", "record_gps_headline", "record_network_row", "record_upload_queue") to listOf("record_start")
        State.RECORDING -> listOf("record_back", "record_status_line", "record_distance", "record_elapsed", "record_pace") to listOf("record_pause")
        State.PAUSED -> listOf("record_status_line", "record_distance", "record_elapsed") to
            listOf("record_resume", "record_finish", "record_discard")
        State.RECOVERED -> listOf("record_status_line", "record_recovered_notice", "record_storage_error", "record_distance") to
            listOf("record_resume", "record_finish", "record_discard")
        State.SAVED_OFFLINE -> listOf("record_saved_distance", "record_saved_upload_status") to listOf("record_done")
    }

    private fun uiState(state: State): RecordUiState = when (state) {
        State.PRE_RUN -> RecordUiState(
            RecordScreenState.PreRun(readiness(), GpsSignal.Fix(6f, 300)),
            online = false,
            queue = listOf(syntheticItem(UploadStatus.FAILED, error = "无法连接服务器", retryAt = NOW_WALL + 45_000)),
        )
        State.RECORDING -> RecordUiState(
            RecordScreenState.Active(syntheticSession(RecordingPhase.RECORDING, distanceM = 42_195.0), readiness(), GpsSignal.Fix(6f, 400)),
            online = false,
        )
        State.PAUSED -> RecordUiState(
            RecordScreenState.Active(syntheticSession(RecordingPhase.PAUSED, distanceM = 42_195.0), readiness(), GpsSignal.Unknown),
            online = true,
        )
        // The longest active page: the account-switch notice plus a storage error.
        State.RECOVERED -> RecordUiState(
            RecordScreenState.Active(
                syntheticSession(RecordingPhase.RECOVERED, distanceM = 42_195.0, recoveredAt = NOW_WALL - 60_000)
                    .copy(interruptReason = InterruptReason.ACCOUNT_SWITCH),
                readiness(),
                GpsSignal.Unknown,
            ),
            online = false,
            error = RecordingController.STORAGE_ERROR,
        )
        State.SAVED_OFFLINE -> syntheticItem(UploadStatus.PENDING).let { item ->
            RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = false)
        }
    }

    private fun runMatrix(width: String, cases: List<Case>) {
        var current by mutableStateOf(cases.first())
        compose.setContent {
            val case = current
            key(case) {
                val base = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(base.density, case.fontScale)) {
                    RunNoteTheme(darkTheme = case.dark) {
                        RecordScreen(uiState(case.state), 1_230_000, NOW_WALL, RecordActions(), zone = ZoneId.of("Asia/Shanghai"))
                    }
                }
            }
        }
        val failures = mutableListOf<String>()
        for (case in cases) {
            compose.runOnIdle { current = case }
            compose.waitForIdle()
            val label = "$width/${case.name}"
            runCatching { check(case) }.onFailure { failures += "$label: ${it.message}" }
            capture("${width}_${case.name}", case.dark)
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    private fun check(case: Case) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val minTouchPx = with(compose.density) { 48f * density } - 1f
        val (elements, actions) = expected(case.state)
        for (tag in elements + actions) {
            val node = compose.onNodeWithTag(tag, useUnmergedTree = true)
            if (node.fetchSemanticsNode().hasScrollableAncestor()) node.performScrollTo()
            compose.waitForIdle()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            if (!root.containsRect(bounds)) error("$tag is outside the window: $bounds not in $root")
            if (tag in actions && bounds.height < minTouchPx) error("$tag is ${bounds.height}px high, below the 48 dp touch target")
        }
        val all = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode().allDescendants()
        for (node in all) {
            val b = node.boundsInRoot
            if (b.width <= 0f) continue
            if (b.left < root.left - 1f || b.right > root.right + 1f) error("node ${node.describe()} runs past the window edge: $b")
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            layouts.firstOrNull()?.let { layout -> clippedText(layout)?.let { error("text '${layout.layoutInput.text}' is $it") } }
        }
    }

    /**
     * Ellipsized, cut at the bottom, or glyphs running past the text's box. A negative letter
     * spacing (the record figures and page titles use one) can put the last glyph's advance up to
     * one spacing past the box without anything being cut, so that much is tolerated.
     */
    private fun clippedText(layout: TextLayoutResult): String? {
        if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) return "ellipsized"
        if (layout.didOverflowHeight) return "cut at the bottom (${layout.lineCount} lines)"
        val style = layout.layoutInput.style
        val slackPx = with(layout.layoutInput.density) {
            val spacing = style.letterSpacing
            when {
                spacing.isEm && style.fontSize.isSp -> abs(spacing.value) * style.fontSize.toPx()
                spacing.isSp -> abs(spacing.toPx())
                else -> 0f
            }
        } + 1f
        // The paragraph may be laid out wider than the text's box; what matters is where the glyphs end.
        val over = (0 until layout.lineCount).maxOf { maxOf(layout.getLineRight(it) - layout.size.width, -layout.getLineLeft(it)) }
        return if (over > slackPx) "wider than its box by ${over}px" else null
    }

    private fun SemanticsNode.hasScrollableAncestor(): Boolean {
        var parent = parent
        while (parent != null) {
            if (parent.config.getOrNull(SemanticsActions.ScrollBy) != null) return true
            parent = parent.parent
        }
        return false
    }

    private fun SemanticsNode.allDescendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.allDescendants() }

    private fun SemanticsNode.describe(): String =
        "tag=${config.getOrNull(SemanticsProperties.TestTag)} text=${config.getOrNull(SemanticsProperties.Text)}"

    private fun Rect.containsRect(other: Rect) =
        other.left >= left - 1f && other.top >= top - 1f && other.right <= right + 1f && other.bottom <= bottom + 1f

    private fun capture(name: String, dark: Boolean) {
        var bitmap: Bitmap? = null
        compose.runOnUiThread {
            val view = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                .also { view.draw(Canvas(it)) }
        }
        val shot = requireNotNull(bitmap)
        val pixel = shot.getPixel(4, 4)
        val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
        if (dark) assertTrue("$name should be dark, luma=$luma", luma < 90) else assertTrue("$name should be light, luma=$luma", luma > 180)
        val out = File("build/outputs/compose-screenshots/matrix").apply { mkdirs() }.resolve("$name.png")
        FileOutputStream(out).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun allStates(dark: Boolean, fontScale: Float) = State.entries.map { Case(it, dark, fontScale) }

    /** Smallest supported phone width: both themes, then the two largest font scales. */
    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun phone320() = runMatrix(
        "w320",
        allStates(dark = false, 1f) + allStates(dark = true, 1f) + allStates(dark = false, 1.5f) + allStates(dark = true, 2f),
    )

    /** Tablet portrait. */
    @Test
    @Config(qualifiers = "w768dp-h1024dp-xhdpi")
    fun tablet768() = runMatrix("w768", allStates(dark = false, 1f) + allStates(dark = true, 1f) + allStates(dark = false, 2f))

    /** Wide desktop / landscape window: short and very wide. */
    @Test
    @Config(qualifiers = "w1440dp-h900dp-mdpi")
    fun wide1440() = runMatrix("w1440", allStates(dark = false, 1f) + allStates(dark = true, 1f) + allStates(dark = true, 1.5f))
}
