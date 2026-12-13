package com.tingchieh.runnote.ui.medications

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.tingchieh.runnote.testing.recordId
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.BatchField
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.DoseForm
import com.tingchieh.runnote.wellbeing.MedicationField
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.QuantityMode
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockField
import com.tingchieh.runnote.wellbeing.StockForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class MedicationsScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = MedicationsActions(
        onPreviousDay = { calls += "previous" },
        onNextDay = { calls += "next" },
        onRetry = { calls += "retry" },
        onAddMedication = { calls += "add_med" },
        onEditMedication = { calls += "edit_med:$it" },
        onDeleteMedication = { calls += "delete_med:$it" },
        onQuickLog = { calls += "quick:$it" },
        onUndo = { calls += "undo" },
        onOpenStock = { id, action -> calls += "stock:$id:$action" },
        onOpenBatch = { calls += "batch:$it" },
        onAddDose = { calls += "add_dose" },
        onEditDose = { calls += "edit_dose:$it" },
        onDeleteDose = { calls += "delete_dose:$it" },
        onConfirm = { calls += "confirm" },
        onCancelConfirm = { calls += "cancel" },
        onCloseEditor = { calls += "close" },
        onMedicationForm = { calls += "med_form:${it.name}" },
        onAddSideEffect = { calls += "effect:$it" },
        onRemoveSideEffect = { calls += "remove_effect:$it" },
        onSubmitMedication = { calls += "submit_med" },
        onDoseForm = { calls += "dose_form:${it.mode}:${it.time}" },
        onPickDoseMedication = { calls += "pick:$it" },
        onSubmitDose = { calls += "submit_dose" },
        onStockForm = { calls += "stock_form:${it.boxes}/${it.pills}" },
        onSubmitStock = { calls += "submit_stock" },
        onBatchForm = { calls += "batch_form:${it.times.size}" },
        onSubmitBatch = { calls += "submit_batch" },
    )

    private fun SemanticsNodeInteraction.assertShows(text: String) =
        assert(hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true)))

    private fun show(state: MedicationsUiState, dark: Boolean = false) {
        compose.setContent {
            RunNoteTheme(darkTheme = dark) { MedicationsScreen(state = state, actions = actions) }
        }
    }

    @Test
    fun theDayListsItsDosesWithSpokenSummaries() {
        show(readyState())
        compose.onNodeWithTag("medications_date").assertTextContains("今天", substring = true)
        compose.onNodeWithTag("medications_next_day").assertIsNotEnabled()
        compose.onNodeWithTag("medications_privacy").assertTextContains("仅你可见", substring = true)
        compose.onNodeWithContentDescription("合成药A，1.5 颗（18.75 mg），常规用药，08:30，备注：饭后").assertIsDisplayed()
        compose.onNodeWithContentDescription("合成药C，10 mg，按需用药，09:15").assertExists()
        compose.onNodeWithContentDescription("编辑 合成药A 08:30 的服药记录").performScrollTo().performClick()
        compose.onNodeWithContentDescription("删除 合成药C 09:15 的服药记录").performScrollTo().performClick()
        compose.onNodeWithTag("medications_previous_day").performClick()
        compose.onNodeWithTag("medications_add_dose").performScrollTo().performClick()
        assertEquals(listOf("edit_dose:${recordId(50)}", "delete_dose:${recordId(51)}", "previous", "add_dose"), calls)
    }

    @Test
    fun eachMedicineShowsStockPaceUsageAndItsActions() {
        show(readyState())
        val a = recordId(1)
        compose.onNodeWithContentDescription("合成药A 库存：1 盒 12.5 颗（共 40.5 颗）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("按截至昨天近 7 天（11/26–12/2，共 10.5 颗）平均每天 1.5 颗，约可吃 27 天").assertExists()
        compose.onNodeWithText("常规 · 每盒 28 颗 · 每颗 12.5 mg · 每次 1.5 颗").assertExists()
        compose.onNodeWithText("常见副作用  头晕、恶心").assertExists()
        compose.onNodeWithText("已记录 12 次 · 最近 12/3 08:30").assertExists()
        // Low stock is announced, not only coloured.
        compose.onNodeWithContentDescription("${fixtureMedB.name} 库存：3 片，即将用完").performScrollTo().assertExists()

        compose.onNodeWithContentDescription("记录现在吃了 1.5 颗 合成药A").performScrollTo().performClick()
        compose.onNodeWithContentDescription("给 合成药A 补货").performScrollTo().performClick()
        compose.onNodeWithContentDescription("盘点 合成药A").performScrollTo().performClick()
        // The less frequent actions sit in the card's overflow menu.
        listOf("补录 合成药A 多天记录", "编辑药物 合成药A", "移除药物 合成药A").forEach { item ->
            compose.onNodeWithContentDescription("更多操作 合成药A").performScrollTo().performClick()
            compose.onNodeWithContentDescription(item).performClick()
        }
        // No usual pill count: one tap logs one.
        compose.onNodeWithContentDescription("记录现在吃了 1 片 ${fixtureMedB.name}").performScrollTo().assertExists()
        assertEquals(
            listOf("quick:$a", "stock:$a:RESTOCK", "stock:$a:COUNT", "batch:$a", "edit_med:$a", "delete_med:$a"),
            calls,
        )
    }

    @Test
    fun thePaceBehindDaysLeftIsOneTapAway() {
        show(readyState())
        compose.onNodeWithText("共 10.5 颗 ÷ 7 天 ≈ 每天 1.5 颗").assertDoesNotExist()
        compose.onNodeWithTag("medication_pace").performScrollTo().performClick()
        compose.onNodeWithText("共 10.5 颗 ÷ 7 天 ≈ 每天 1.5 颗").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun emptyListsSayWhatToDo() {
        show(readyState(medications = MedicationListState.Ready(emptyList()), doses = DoseListState.Ready(emptyList())))
        compose.onNodeWithTag("medications_doses_empty").assertIsDisplayed()
        compose.onNodeWithTag("medications_empty").performScrollTo().assertShows("添加药物")
        compose.onNodeWithTag("medications_add").performScrollTo().performClick()
        assertEquals(listOf("add_med"), calls)
    }

    @Test
    fun loadingAndFailuresOfferARetry() {
        show(readyState(medications = MedicationListState.Loading, doses = DoseListState.Failed("无法连接服务器，请检查网络后重试", offline = true)))
        compose.onNodeWithTag("medications_doses_failed").assertShows("暂时无法连接服务器")
        compose.onNodeWithTag("medications_loading").performScrollTo().assertExists()
        compose.onNodeWithTag("medications_add").assertIsNotEnabled()
        compose.onNodeWithTag("medications_add_dose").assertIsNotEnabled()
        compose.onNodeWithText("重试").performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun aDisabledJournalShowsOneExplanation() {
        show(readyState(medications = MedicationListState.Unavailable("身心记录未开启")))
        compose.onNodeWithTag("medications_unavailable").assertShows("身心记录未开启")
        compose.onNodeWithTag("medications_doses_card").assertDoesNotExist()
    }

    @Test
    fun outcomesAndTheUndoAreAnnounced() {
        show(readyState().copy(notice = "已补录 13 条", error = "请求参数不合法", undo = UndoDose(recordId(60), "已记录：合成药A 1.5 颗（10:00）")))
        compose.onNodeWithTag("medications_notice").assertShows("已补录 13 条")
        compose.onNodeWithTag("medications_error").assertShows("请求参数不合法")
        compose.onNodeWithTag("medications_undo").assertShows("10:00")
        compose.onNodeWithTag("medications_undo_button").performClick()
        assertEquals(listOf("undo"), calls)
    }

    @Test
    fun busyDisablesEveryChange() {
        show(readyState().copy(busy = true))
        compose.onNodeWithTag("medications_add").assertIsNotEnabled()
        compose.onNodeWithTag("medications_previous_day").assertIsNotEnabled()
        compose.onNodeWithContentDescription("记录现在吃了 1.5 颗 合成药A").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun theMedicineFormShowsServerBoundsErrorsAndSuggestions() {
        val editor = MedicationEditor.EditMedication(
            original = null,
            form = MedicationForm(name = "合成药a", sideEffects = listOf("头晕")),
            errors = mapOf(
                MedicationField.NAME to "已经有同名的药物（不区分大小写）",
                MedicationField.INITIAL_STOCK to "按盒数填写库存，需要先填“每盒几颗”",
            ),
            error = "已经有同名的药物（不区分大小写）",
        )
        show(readyState(editor = editor))
        compose.onNodeWithTag("medications_list_card").assertDoesNotExist()
        compose.onNodeWithTag("medication_form_name").assertShows("同名")
        compose.onNodeWithTag("medication_form_stock_error").performScrollTo().assertTextContains("每盒几颗", substring = true)
        compose.onNodeWithTag("medication_editor_error").performScrollTo().assertShows("同名")
        // Already chosen side effects are removable; the common ones are offered without repeats.
        compose.onNodeWithContentDescription("去掉副作用 头晕").performScrollTo().performClick()
        compose.onNodeWithContentDescription("添加常见副作用 头晕").assertDoesNotExist()
        compose.onNodeWithContentDescription("添加常见副作用 恶心").performScrollTo().performClick()
        compose.onNodeWithTag("medication_form_unit_片").performScrollTo().performClick()
        // Segmented options are activated through their semantics action (as TalkBack does): synthetic
        // touches do not reach the shared M3 segmented button under Robolectric.
        compose.onNodeWithTag("medication_form_regimen_as_needed").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("medication_editor_save").performScrollTo().performClick()
        compose.onNodeWithTag("medication_editor_cancel").performScrollTo().performClick()
        assertEquals(
            listOf("remove_effect:头晕", "effect:恶心", "med_form:合成药a", "med_form:合成药a", "submit_med", "close"),
            calls,
        )
    }

    @Test
    fun editingAMedicineHasNoInitialStockFields() {
        show(readyState(editor = MedicationEditor.EditMedication(fixtureMedA, MedicationForm.of(fixtureMedA))))
        compose.onNodeWithText("编辑药物").assertExists()
        compose.onNodeWithTag("medication_form_boxes").assertDoesNotExist()
        compose.onNodeWithText("保存修改").performScrollTo().assertExists()
    }

    @Test
    fun theDoseFormOffersListedMedicinesAndBothQuantityForms() {
        val form = DoseForm(medicationId = recordId(1), name = "合成药A", pills = "2", time = "08:00")
        show(readyState(editor = MedicationEditor.EditDose(null, form, errors = mapOf(DoseField.TIME to "服药时间不能晚于现在"))))
        compose.onNodeWithTag("dose_form_med_${recordId(1)}").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("选择药物 合成药A，已选").assertExists()
        compose.onNodeWithTag("dose_form_name").assertDoesNotExist()
        compose.onNodeWithTag("dose_form_pills").assertShows("约合 25 mg")
        compose.onNodeWithTag("dose_form_time").performScrollTo().assertShows("服药时间不能晚于现在")
        compose.onNodeWithText("Asia/Shanghai", substring = true).assertExists()
        compose.onNodeWithTag("dose_form_mode_amount").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("dose_form_med_other").performScrollTo().performClick()
        compose.onNodeWithTag("dose_form_time").performScrollTo().performTextInput("9")
        assertEquals("dose_form:AMOUNT:08:00", calls[0])
        assertEquals("pick:null", calls[1])
        assertTrue(calls[2].startsWith("dose_form:PILLS:"))
    }

    @Test
    fun anAmountDoseIsEditedAsAnAmount() {
        val form = DoseForm(name = "合成药C", custom = true, mode = QuantityMode.AMOUNT, amount = "10", amountUnit = "mg", time = "09:15")
        show(readyState(editor = MedicationEditor.EditDose(fixtureAmountDose, form)))
        compose.onNodeWithText("编辑服药记录").assertExists()
        compose.onNodeWithTag("dose_form_mode").assertDoesNotExist()
        compose.onNodeWithTag("dose_form_amount").assertShows("10")
        compose.onNodeWithTag("dose_form_name").assertShows("合成药C")
    }

    @Test
    fun aLinkedDoseKeepsItsMedicineWhileTheListIsUnavailable() {
        val form = DoseForm(medicationId = recordId(1), name = "合成药A", pills = "1.5", time = "08:30")
        show(readyState(medications = MedicationListState.Failed("无法连接服务器", offline = true), editor = MedicationEditor.EditDose(fixtureDose, form)))
        compose.onNodeWithTag("dose_form_linked_name").assertTextContains("药物：合成药A")
        compose.onNodeWithText("药物清单暂未加载，保存时保持原来关联的药物").assertExists()
        compose.onNodeWithTag("dose_form_name").assertDoesNotExist()
    }

    @Test
    fun theStockFormShowsWhatIsOnHandAndTheBoxRule() {
        show(readyState(editor = MedicationEditor.Stock(fixtureMedB, StockAction.RESTOCK, StockForm(boxes = "1"), errors = mapOf(StockField.BOXES to "按盒数计算需要先在“编辑”里填写每盒几片"))))
        compose.onNodeWithText("${fixtureMedB.name} · 补货").assertExists()
        compose.onNodeWithTag("stock_form_current").assertTextContains("现有 3 片")
        compose.onNodeWithTag("stock_form_boxes").assertShows("每盒几片")
        compose.onNodeWithTag("stock_form_pills").assertShows("另外几片")
        compose.onNodeWithText("确认补货").performScrollTo().performClick()
        assertEquals(listOf("submit_stock"), calls)
    }

    @Test
    fun theBatchFormPreviewsTheRecordsAndManagesTimes() {
        val form = BatchForm("2026-11-27", "2026-12-03", listOf("08:00", "20:00"), "1.5")
        show(readyState(editor = MedicationEditor.Batch(fixtureMedA, form, errors = mapOf(BatchField.TIMES to "时间点不能重复"))))
        compose.onNodeWithTag("batch_form_preview").performScrollTo().assertTextContains("将生成最多 14 条（7 天 × 2 次）")
        compose.onNodeWithTag("batch_form_times_error").performScrollTo().assertTextContains("时间点不能重复")
        compose.onNodeWithContentDescription("删除第 2 个时间点").performScrollTo().performClick()
        compose.onNodeWithTag("batch_form_add_time").performScrollTo().performClick()
        compose.onNodeWithText("生成记录").performScrollTo().performClick()
        assertEquals(listOf("batch_form:1", "batch_form:3", "submit_batch"), calls)
    }

    @Test
    fun deletingADoseIsConfirmedWithItsDateAndStockNote() {
        show(readyState().copy(confirm = MedicationConfirm.DeleteDose(fixtureDose)))
        compose.onNodeWithTag("medications_delete_dialog_text").assertTextContains("2026-12-03 08:30", substring = true)
        compose.onNodeWithTag("medications_delete_dialog_text").assertTextContains("库存会按服务器记录恢复", substring = true)
        compose.onNodeWithTag("medications_delete_dialog_confirm").performClick()
        compose.onNodeWithTag("medications_delete_dialog_cancel").performClick()
        assertEquals(listOf("confirm", "cancel"), calls)
    }

    @Test
    fun removingAMedicineSaysDosesStay() {
        show(readyState().copy(confirm = MedicationConfirm.DeleteMedication(fixtureMedA)))
        compose.onNodeWithText("移除 合成药A？").assertExists()
        compose.onNodeWithTag("medications_delete_dialog_text").assertTextContains("已记录的服药保留", substring = true)
    }

    @Test
    fun darkThemeRendersTheSameContent() {
        show(readyState(), dark = true)
        compose.onNode(hasContentDescription("合成药A 库存", substring = true)).performScrollTo().assertIsDisplayed()
    }
}
