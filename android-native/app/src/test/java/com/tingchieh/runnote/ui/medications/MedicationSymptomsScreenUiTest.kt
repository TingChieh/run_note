package com.tingchieh.runnote.ui.medications

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.DoseForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Side effects on the medications screen (item 272 phase 2B): editor choices, dose tags, unlinked rows. */
@RunWith(RobolectricTestRunner::class)
// Real text measurement, so the one-line tags and their "+N" are laid out as on a device.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class MedicationSymptomsScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = MedicationsActions(
        onDoseForm = { calls += "dose_form:${it.otherEffect}" },
        onToggleDoseEffect = { calls += "toggle:$it" },
        onAddOtherDoseEffect = { calls += "add_other" },
        onDeleteSymptom = { calls += "delete_symptom:$it" },
        onSubmitDose = { calls += "submit_dose" },
        onConfirm = { calls += "confirm" },
    )

    private fun show(state: MedicationsUiState) {
        compose.setContent { RunNoteTheme { MedicationsScreen(state = state, actions = actions) } }
    }

    private fun doseEditor(form: DoseForm, errors: Map<DoseField, String> = emptyMap(), error: String? = null) =
        MedicationEditor.EditDose(null, form, errors, error)

    private val tagPrefix = "dose_form_effect_"

    private fun choiceTags(): List<String> = compose.onAllNodes(
        SemanticsMatcher("effect choice") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tagPrefix) == true },
    ).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].removePrefix(tagPrefix) }

    @Test
    fun choicesPutTheMedicineFirstThenCommonThenKnownThenSelectedOnceEach() {
        val form = DoseForm(medicationId = fixtureMedA.id, name = fixtureMedA.name, pills = "1", time = "08:30", effects = listOf("Rash", "恶心"))
        show(symptomState(doseEditor(form)))
        assertEquals(
            // 合成药A has 头晕, 恶心; the server names are 口干 and a repeated 头晕; Rash is only selected.
            listOf("头晕", "恶心", "困倦、嗜睡", "头痛", "心悸", "出汗", "失眠", "食欲变化", "坐立不安", "口干", "Rash"),
            choiceTags(),
        )
    }

    @Test
    fun withoutAMedicineTheCommonOnesLead() {
        show(readyState(editor = doseEditor(DoseForm(custom = true, time = "08:30"))))
        assertEquals(listOf("困倦、嗜睡", "头晕", "恶心", "头痛", "心悸", "出汗", "失眠", "食欲变化", "坐立不安"), choiceTags())
    }

    @Test
    fun aTickedChoiceIsSelectedForTalkBackAndSaysSo() {
        val form = DoseForm(medicationId = fixtureMedA.id, name = fixtureMedA.name, pills = "1", time = "08:30", effects = listOf("恶心"))
        show(symptomState(doseEditor(form)))
        compose.onNodeWithText("副作用（可选，点选）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("${tagPrefix}恶心").performScrollTo()
            .assertIsSelected()
            .assert(hasContentDescription("副作用 恶心，已选"))
        compose.onNodeWithTag("${tagPrefix}头晕").assertIsNotSelected().assert(hasContentDescription("副作用 头晕"))
        compose.onNodeWithTag("${tagPrefix}头晕").performClick()
        compose.onNodeWithTag("${tagPrefix}恶心").performClick()
        assertEquals(listOf("toggle:头晕", "toggle:恶心"), calls)
    }

    @Test
    fun theOtherFieldTypesAndAddsOnDone() {
        show(symptomState(doseEditor(DoseForm(custom = true, time = "08:30"))))
        compose.onNodeWithTag("dose_form_other_effect").performScrollTo().performTextInput("手抖")
        compose.onNodeWithTag("dose_form_other_effect").performImeAction()
        // The screen is stateless here, so the field may report its reset value too; what matters is the order.
        assertEquals("dose_form:手抖", calls.first())
        assertTrue(calls.indexOf("add_other") > 0)
        compose.onNodeWithText("最多 40 字，保存时一起记下").assertExists()
    }

    @Test
    fun aTooLongNameIsShownAtTheField() {
        show(symptomState(doseEditor(DoseForm(custom = true, time = "08:30", otherEffect = "长".repeat(41)), mapOf(DoseField.EFFECTS to "副作用名称最多 40 字"))))
        compose.onNodeWithText("副作用名称最多 40 字", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aSideEffectFailureIsShownInTheEditor() {
        val message = "服药记录已保存，但副作用没有全部保存（连接服务器超时）。${MedicationsViewModel.EFFECTS_REREAD_MESSAGE}"
        val editor = MedicationEditor.EditDose(fixtureDose, DoseForm(medicationId = fixtureMedA.id, name = fixtureMedA.name, effects = listOf("头晕")), error = message)
        show(symptomState(editor))
        compose.onNodeWithTag("medication_editor_error").performScrollTo()
            .assert(hasText("副作用没有全部保存", substring = true) or hasAnyDescendant(hasText("副作用没有全部保存", substring = true)))
        compose.onNodeWithText("编辑服药记录").assertExists()
    }

    @Test
    fun everyControlIsDisabledWhileSaving() {
        val form = DoseForm(medicationId = fixtureMedA.id, name = fixtureMedA.name, pills = "1", time = "08:30", effects = listOf("恶心"))
        show(symptomState(doseEditor(form)).copy(busy = true))
        compose.onNodeWithTag("${tagPrefix}恶心").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("${tagPrefix}口干").assertIsNotEnabled()
        compose.onNodeWithTag("dose_form_other_effect").assertIsNotEnabled()
    }

    @Test
    fun aDoseShowsItsSideEffectsOnOneLineWithACounterAndSpeaksThemAll() {
        show(symptomState())
        val all = fixtureSymptoms.filter { it.doseId == fixtureDose.id }.joinToString("、") { it.symptom }
        compose.onNodeWithContentDescription("合成药A，1.5 颗（18.75 mg），常规用药，08:30，备注：饭后，副作用：$all").assertExists()
        val more = compose.onNodeWithTag("medications_dose_effect_more", useUnmergedTree = true)
        more.assertExists()
        val shown = compose.onAllNodesWithTag("medications_dose_effect_tag", useUnmergedTree = true).fetchSemanticsNodes().size
        more.assertTextContains("+${6 - shown}")
        assertTrue("some tags fit, some are counted", shown in 1..5)

        // Tapping the line shows every name and offers to fold them again.
        val line = compose.onNode(hasTestTag("medications_dose_effects") and hasClickAction())
        line.assert(hasContentDescription("副作用：$all"))
        line.performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(6, compose.onAllNodesWithTag("medications_dose_effect_tag", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithTag("medications_dose_effect_fold", useUnmergedTree = true).assertExists()
        val label = compose.onNode(hasTestTag("medications_dose_effects") and hasClickAction()).fetchSemanticsNode()
            .config[SemanticsActions.OnClick].label
        assertEquals("收起副作用", label)
    }

    @Test
    fun aShortListNeedsNoCounterAndNoExtraControl() {
        val rows = fixtureSymptoms.take(1)
        show(readyState(doses = DoseListState.Ready(listOf(fixtureDose), rows)))
        compose.onNodeWithTag("medications_dose_effect_more", useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasTestTag("medications_dose_effects") and hasClickAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription("合成药A，1.5 颗（18.75 mg），常规用药，08:30，备注：饭后，副作用：头晕").assertExists()
    }

    @Test
    fun theDaySummaryCountsDosesAndSideEffects() {
        show(symptomState())
        compose.onNodeWithTag("medications_day_summary").assertTextContains("2 次服药 · 7 条副作用")
    }

    @Test
    fun onlyATrulyEmptyDayShowsTheEmptyState() {
        show(readyState(doses = DoseListState.Ready(emptyList())))
        compose.onNodeWithTag("medications_doses_empty").assertTextContains("这一天还没有服药或副作用记录。")
    }

    @Test
    fun aDayWithOnlyAnswersOrOnlySideEffectsIsNotEmpty() {
        show(readyState(doses = DoseListState.Ready(emptyList(), hasEntry = true)))
        compose.onNodeWithTag("medications_doses_empty").assertDoesNotExist()
        compose.onNodeWithTag("medications_day_summary").assertTextContains("0 次服药 · 0 条副作用")
    }

    @Test
    fun unlinkedSideEffectsAreListedAndDeletedThroughAConfirmation() {
        val loose = fixtureSymptoms.last()
        show(readyState(doses = DoseListState.Ready(emptyList(), listOf(loose))))
        compose.onNodeWithTag("medications_day_summary").assertTextContains("0 次服药 · 1 条副作用")
        compose.onNodeWithText("没有关联到某次服药的副作用").assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithContentDescription("删除副作用记录 旧的未关联副作用").performScrollTo().performClick()
        assertEquals(listOf("delete_symptom:${recordId(90)}"), calls)
    }

    @Test
    fun theConfirmationNamesTheSideEffect() {
        show(symptomState().copy(confirm = MedicationConfirm.DeleteSymptom(fixtureSymptoms.last())))
        compose.onNodeWithTag("medications_delete_dialog_text").assertTextContains("旧的未关联副作用", substring = true)
        compose.onNodeWithTag("medications_delete_dialog_confirm").performClick()
        assertEquals(listOf("confirm"), calls)
    }

    @Test
    fun unlinkedDeleteIsDisabledWhileBusy() {
        show(symptomState().copy(busy = true))
        compose.onNodeWithTag("medications_loose_symptom_delete").performScrollTo().assertIsNotEnabled()
    }
}
