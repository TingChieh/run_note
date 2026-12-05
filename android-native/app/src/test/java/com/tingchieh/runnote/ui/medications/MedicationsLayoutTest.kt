package com.tingchieh.runnote.ui.medications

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
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.DoseForm
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockForm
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

/**
 * The medications screen at the three reference viewports, light and dark, plus each editor on a
 * phone. Every laid-out node must stay inside the window horizontally (no clipped or overflowing
 * row); renders go to `build/outputs/compose-screenshots/medications/` for review. They are
 * Robolectric software renders, not device screenshots, and not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MedicationsLayoutTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/medications").apply { mkdirs() }
    private val darkTheme = mutableStateOf(false)
    private val screenState = mutableStateOf(readyState())
    private var mounted = false

    private fun show(state: MedicationsUiState, dark: Boolean) {
        darkTheme.value = dark
        screenState.value = state
        if (!mounted) {
            mounted = true
            compose.setContent {
                RunNoteTheme(darkTheme = darkTheme.value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MedicationsScreen(state = screenState.value, actions = MedicationsActions())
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

    /**
     * No node is wider than the window or pushed past its edges, and no control is squeezed to
     * nothing. Unclipped layout bounds are used, so content scrolled out of view still counts.
     */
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

    private fun assertStacked() {
        val doses = bounds("medications_doses_card")
        val list = bounds("medications_list_card")
        assertTrue("the medicine list sits below the day's doses", list.top >= doses.bottom)
        assertTrue("cards keep the single-column measure", doses.right - doses.left <= 640.dp)
    }

    private fun both(state: MedicationsUiState, name: String, check: () -> Unit = {}) {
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
    fun phoneStacksOneColumn() = both(readyState(), "medications_390x844", ::assertStacked)

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h4200dp-mdpi")
    fun phoneFullPageForReview() = both(
        readyState().copy(notice = "已补货：合成药A 原有 1 盒 2 颗（共 30 颗），现有 2 盒 4 颗（共 60 颗）"),
        "medications_390_fullpage",
    )

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun tabletKeepsAReadableColumn() = both(readyState(), "medications_768x1024") {
        assertStacked()
        assertTrue("the column is centred", bounds("medications_doses_card").left > 0.dp)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun desktopPutsTheListBesideTheDay() = both(readyState(), "medications_1440x900") {
        val doses = bounds("medications_doses_card")
        val list = bounds("medications_list_card")
        assertTrue("two columns", list.left >= doses.right)
        assertTrue("both start at the top", list.top < doses.bottom)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h2400dp-mdpi")
    fun phoneEditorsFitTheWindow() {
        val editors = listOf(
            "medication_form" to MedicationEditor.EditMedication(null, MedicationForm(name = "合成药A", sideEffects = listOf("头晕", "困倦、嗜睡"))),
            "dose_form" to MedicationEditor.EditDose(null, DoseForm(medicationId = fixtureMedA.id, name = fixtureMedA.name, pills = "1.5", time = "08:30")),
            "stock_form" to MedicationEditor.Stock(fixtureMedA, StockAction.COUNT, StockForm("1", "12.5")),
            "batch_form" to MedicationEditor.Batch(fixtureMedA, BatchForm("2026-11-27", "2026-12-03", listOf("08:00", "12:00", "20:00"), "1.5")),
        )
        editors.forEach { (tag, editor) ->
            both(readyState(editor = editor), "medications_editor_${tag}_390") {
                assertTrue(bounds(tag).right - bounds(tag).left <= 390.dp)
            }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h2400dp-mdpi")
    fun tabletEditorKeepsTheSingleColumn() = both(
        readyState(editor = MedicationEditor.EditDose(null, DoseForm(custom = true, time = "08:30"))),
        "medications_editor_dose_768",
    ) {
        assertTrue(bounds("dose_form").right - bounds("dose_form").left <= 640.dp)
    }
}
