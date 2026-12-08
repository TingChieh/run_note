package com.tingchieh.runnote.ui.medications

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.FeedbackTone
import com.tingchieh.runnote.ui.components.LedgerMetricRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteFeedbackState
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.daily.DailyConfirmDialog
import com.tingchieh.runnote.ui.daily.dailyDateLabel
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.BatchForm
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DoseForm
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationForm
import com.tingchieh.runnote.wellbeing.MedicationText
import com.tingchieh.runnote.wellbeing.MedicationValidation
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockForm
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.util.Locale

const val MEDICATIONS_PRIVACY_SUMMARY = "用药记录只保存到你自己的账号，仅你可见，不进入分享、展示页、一起跑或 AI 助手；修改需要联网。"

/** Every user action of the medications screen, so the screen stays a pure function of its state. */
data class MedicationsActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
    val onAddMedication: () -> Unit = {},
    val onEditMedication: (String) -> Unit = {},
    val onDeleteMedication: (String) -> Unit = {},
    val onQuickLog: (String) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDismissUndo: () -> Unit = {},
    val onOpenStock: (String, StockAction) -> Unit = { _, _ -> },
    val onOpenBatch: (String) -> Unit = {},
    val onAddDose: () -> Unit = {},
    val onEditDose: (String) -> Unit = {},
    val onDeleteDose: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancelConfirm: () -> Unit = {},
    val onCloseEditor: () -> Unit = {},
    val onMedicationForm: (MedicationForm) -> Unit = {},
    val onAddSideEffect: (String?) -> Unit = {},
    val onRemoveSideEffect: (String) -> Unit = {},
    val onSubmitMedication: () -> Unit = {},
    val onDoseForm: (DoseForm) -> Unit = {},
    val onPickDoseMedication: (String?) -> Unit = {},
    val onSubmitDose: () -> Unit = {},
    val onToggleDoseEffect: (String) -> Unit = {},
    val onAddOtherDoseEffect: () -> Unit = {},
    val onDeleteSymptom: (String) -> Unit = {},
    val onStockForm: (StockForm) -> Unit = {},
    val onSubmitStock: () -> Unit = {},
    val onBatchForm: (BatchForm) -> Unit = {},
    val onSubmitBatch: () -> Unit = {},
)

/**
 * The day's doses and the owner's medicines with their stock. One column on phones; on expanded
 * widths the day's doses sit beside the medicine list. An open editor takes the page (system back
 * closes it), so a long form is never squeezed into a dialog.
 */
@Composable
fun MedicationsScreen(
    state: MedicationsUiState,
    actions: MedicationsActions,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    // Stays enabled while a save is in flight: back is then swallowed (closeEditor ignores it)
    // instead of falling through to the NavHost and leaving the page mid-save.
    BackHandler(enabled = state.editor != null, onBack = actions.onCloseEditor)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .testTag("medications_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.layout.appPageMarginTablet
        } else {
            RunNoteTheme.layout.appPageMarginPhone
        }
        val editor = state.editor
        val maxContent = if (expanded && editor == null) RunNoteTheme.layout.contentMaxWidth else RunNoteTheme.dimens.contentMaxWidthSingle
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = margin, vertical = RunNoteTheme.spacing.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()
            if (editor != null) {
                Column(modifier = column) { MedicationEditorPane(state, editor, actions) }
                return@Column
            }
            Text(
                text = MEDICATIONS_PRIVACY_SUMMARY,
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
                modifier = column.testTag("medications_privacy"),
            )
            Messages(state, actions, column)
            val unavailable = state.medications as? MedicationListState.Unavailable
            if (unavailable != null) {
                RunNoteFeedbackState(
                    title = "用药记录不可用",
                    detail = unavailable.message,
                    tone = FeedbackTone.Info,
                    actionLabel = "重新检查",
                    onAction = actions.onRetry,
                    modifier = column.testTag("medications_unavailable"),
                )
                return@Column
            }
            if (expanded) {
                Row(modifier = column, horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium)) {
                    Column(modifier = Modifier.weight(1f)) { DosesCard(state, actions) }
                    Column(modifier = Modifier.weight(1f)) { MedicineListCard(state, actions) }
                }
            } else {
                Column(modifier = column, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4)) {
                    DosesCard(state, actions)
                    MedicineListCard(state, actions)
                }
            }
        }
    }
    ConfirmDialogs(state, actions)
}

@Composable
private fun Messages(state: MedicationsUiState, actions: MedicationsActions, modifier: Modifier) {
    state.notice?.let {
        RunNoteStatusStrip(message = it, tone = StatusStripTone.Success, modifier = modifier.testTag("medications_notice"))
    }
    state.error?.let {
        RunNoteStatusStrip(message = it, tone = StatusStripTone.Error, modifier = modifier.testTag("medications_error"))
    }
    state.undo?.let { undo ->
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
            RunNoteStatusStrip(message = undo.text, tone = StatusStripTone.Success, modifier = Modifier.testTag("medications_undo"))
            RunNoteSecondaryButton(
                text = "撤销这条记录",
                onClick = actions.onUndo,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("medications_undo_button"),
            )
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val LAST_TAKEN = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.ROOT)

// region Doses of the day

@Composable
private fun DosesCard(state: MedicationsUiState, actions: MedicationsActions) {
    val colors = RunNoteTheme.colors
    ReceiptSheetSurface(
        title = if (state.isToday) "今天的服药" else "这一天的服药",
        meta = "按账号时区 · ${state.zone.id}",
        modifier = Modifier.testTag("medications_doses_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
        ) {
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_left,
                contentDescription = "前一天",
                onClick = actions.onPreviousDay,
                enabled = state.canGoPrevious && !state.busy,
                modifier = Modifier.testTag("medications_previous_day"),
            )
            Text(
                text = dailyDateLabel(state.date, state.today),
                style = RunNoteTheme.typography.sectionTitle,
                color = colors.textDefault,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .testTag("medications_date")
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_right,
                contentDescription = "后一天",
                onClick = actions.onNextDay,
                enabled = state.canGoNext && !state.busy,
                modifier = Modifier.testTag("medications_next_day"),
            )
        }
        when (val doses = state.doses) {
            DoseListState.Loading -> RunNoteSkeletonBlock(lineCount = 3, modifier = Modifier.testTag("medications_doses_loading"))
            is DoseListState.Failed -> RunNoteFeedbackState(
                title = if (doses.offline) "暂时无法连接服务器" else "读取这一天的服药记录失败",
                detail = doses.message,
                tone = FeedbackTone.Error,
                actionLabel = "重试",
                onAction = actions.onRetry,
                modifier = Modifier.testTag("medications_doses_failed"),
            )
            is DoseListState.Ready -> {
                if (doses.isEmpty) {
                    Text(
                        text = "这一天还没有服药或副作用记录。",
                        style = RunNoteTheme.typography.body,
                        color = colors.textMuted,
                        modifier = Modifier.testTag("medications_doses_empty"),
                    )
                } else {
                    Text(
                        text = "${doses.doses.size} 次服药 · ${doses.symptoms.size} 条副作用",
                        style = RunNoteTheme.typography.caption,
                        color = colors.textMuted,
                        modifier = Modifier.testTag("medications_day_summary"),
                    )
                }
                if (doses.doses.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().testTag("medications_dose_list")) {
                        doses.doses.forEachIndexed { index, dose ->
                            if (index > 0) PerforatedDivider()
                            DoseRow(state, dose, doses.symptomsOf(dose.id).map { it.symptom }, actions)
                        }
                    }
                }
                LooseSymptoms(doses.loose, state.busy, actions.onDeleteSymptom)
            }
        }
        RunNotePrimaryButton(
            text = "记录服药",
            onClick = actions.onAddDose,
            enabled = !state.busy && state.doses is DoseListState.Ready,
            modifier = Modifier.fillMaxWidth().testTag("medications_add_dose"),
        )
    }
}

@Composable
private fun DoseRow(state: MedicationsUiState, dose: Dose, effects: List<String>, actions: MedicationsActions) {
    val colors = RunNoteTheme.colors
    val unit = state.countUnitOf(dose.medicationId)
    val time = TIME.format(dose.takenAt.atZoneSameInstant(state.zone))
    val amount = MedicationText.dose(dose, unit)
    val details = listOfNotNull(time, dose.regimen.label, dose.note).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RunNoteTheme.spacing.space2)
            .testTag("medications_dose_${dose.id}"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space1),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    contentDescription = "${dose.medicationName}，$amount，${dose.regimen.longLabel}，$time" +
                        (dose.note?.let { "，备注：$it" } ?: "") +
                        (if (effects.isEmpty()) "" else "，副作用：${effects.joinToString("、")}")
                },
        ) {
            Text(text = "${dose.medicationName}  $amount", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
            Text(text = details, style = RunNoteTheme.typography.caption, color = colors.textMuted)
        }
        DoseEffectTags(dose.id, effects, enabled = !state.busy)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
            RunNoteSecondaryButton(
                text = "编辑",
                onClick = { actions.onEditDose(dose.id) },
                enabled = !state.busy,
                modifier = Modifier
                    .weight(1f)
                    .testTag("medications_dose_edit")
                    .semantics { contentDescription = "编辑 ${dose.medicationName} $time 的服药记录" },
            )
            RunNoteSecondaryButton(
                text = "删除",
                onClick = { actions.onDeleteDose(dose.id) },
                enabled = !state.busy,
                danger = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("medications_dose_delete")
                    .semantics { contentDescription = "删除 ${dose.medicationName} $time 的服药记录" },
            )
        }
    }
}

// endregion

// region Medicines

@Composable
private fun MedicineListCard(state: MedicationsUiState, actions: MedicationsActions) {
    val colors = RunNoteTheme.colors
    ReceiptSheetSurface(
        title = "我的药物",
        meta = "库存以服务器记录为准",
        modifier = Modifier.testTag("medications_list_card"),
    ) {
        Text(
            text = "“约可吃几天”只按你自己的记录计算，不是用药建议。",
            style = RunNoteTheme.typography.caption,
            color = colors.textMuted,
        )
        RunNotePrimaryButton(
            text = "添加药物",
            onClick = actions.onAddMedication,
            enabled = !state.busy && state.medications is MedicationListState.Ready,
            modifier = Modifier.fillMaxWidth().testTag("medications_add"),
        )
        when (val list = state.medications) {
            MedicationListState.Loading -> RunNoteSkeletonBlock(lineCount = 5, modifier = Modifier.testTag("medications_loading"))
            is MedicationListState.Failed -> RunNoteFeedbackState(
                title = if (list.offline) "暂时无法连接服务器" else "读取药物失败",
                detail = list.message,
                tone = FeedbackTone.Error,
                actionLabel = "重试",
                onAction = actions.onRetry,
                modifier = Modifier.testTag("medications_failed"),
            )
            is MedicationListState.Unavailable -> Unit
            is MedicationListState.Ready -> if (list.items.isEmpty()) {
                RunNoteFeedbackState(
                    title = "还没有药物",
                    detail = "点“添加药物”，填一次每盒几颗和每次吃几颗，以后记录只需一点。",
                    tone = FeedbackTone.Empty,
                    modifier = Modifier.testTag("medications_empty"),
                )
            } else {
                list.items.forEachIndexed { index, med ->
                    if (index > 0) PerforatedDivider()
                    MedicineItem(state, med, actions)
                }
            }
        }
    }
}

@Composable
private fun MedicineItem(state: MedicationsUiState, med: Medication, actions: MedicationsActions) {
    val colors = RunNoteTheme.colors
    val low = MedicationText.isLow(med)
    val usual = MedicationText.pills(med.defaultPills ?: BigDecimal.ONE, med.countUnit)
    val enabled = !state.busy
    Column(
        modifier = Modifier.fillMaxWidth().testTag("medication_${med.id}"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
    ) {
        Text(
            text = med.name,
            style = RunNoteTheme.typography.cardTitle,
            color = colors.textDefault,
            modifier = Modifier.semantics { heading() },
        )
        val stock = MedicationText.stock(med)
        Text(
            text = "库存  $stock",
            style = RunNoteTheme.typography.label,
            color = if (low) colors.statusWarning else colors.textDefault,
            modifier = Modifier
                .testTag("medication_stock")
                .semantics { contentDescription = "${med.name} 库存：$stock" + if (low) "，即将用完" else "" },
        )
        MedicationText.supply(med, state.today)?.let {
            Text(text = it, style = RunNoteTheme.typography.caption, color = if (low) colors.statusWarning else colors.textMuted, modifier = Modifier.testTag("medication_supply"))
        }
        PaceDetails(med)
        val meta = listOf(med.regimen.label, MedicationText.spec(med)).filter { it.isNotEmpty() }.joinToString(" · ")
        Text(text = meta, style = RunNoteTheme.typography.caption, color = colors.textMuted)
        if (med.sideEffects.isNotEmpty()) {
            Text(
                text = "常见副作用  ${med.sideEffects.joinToString("、")}",
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
                modifier = Modifier.testTag("medication_side_effects"),
            )
        }
        val usage = buildString {
            append("已记录 ${med.doseCount} 次")
            med.lastTakenAt?.let { append(" · 最近 ${LAST_TAKEN.format(it.atZoneSameInstant(state.zone))}") }
        }
        Text(text = usage, style = RunNoteTheme.typography.caption, color = colors.textMuted, modifier = Modifier.testTag("medication_usage"))
        RunNotePrimaryButton(
            text = "吃了 $usual",
            onClick = { actions.onQuickLog(med.id) },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("medication_quick_log")
                .semantics { contentDescription = "记录现在吃了 $usual ${med.name}" },
        )
        // Two to a row: the shared secondary button always fills its slot.
        val gap = Arrangement.spacedBy(RunNoteTheme.spacing.space2)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            ItemButton("补货", "给 ${med.name} 补货", "medication_restock", enabled) { actions.onOpenStock(med.id, StockAction.RESTOCK) }
            ItemButton("盘点", "盘点 ${med.name}", "medication_count", enabled) { actions.onOpenStock(med.id, StockAction.COUNT) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            ItemButton("补录多天", "补录 ${med.name} 多天记录", "medication_batch", enabled) { actions.onOpenBatch(med.id) }
            ItemButton("编辑", "编辑药物 ${med.name}", "medication_edit", enabled) { actions.onEditMedication(med.id) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            ItemButton("移除", "移除药物 ${med.name}", "medication_delete", enabled, danger = true) { actions.onDeleteMedication(med.id) }
        }
    }
}

@Composable
private fun RowScope.ItemButton(text: String, spoken: String, tag: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    RunNoteSecondaryButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        danger = danger,
        modifier = Modifier.weight(1f).testTag(tag).semantics { contentDescription = spoken },
    )
}

/** The days behind the pace figure, one tap away (Web "查看这 N 天每天颗数"). */
@Composable
private fun PaceDetails(med: Medication) {
    val stock = med.stock ?: return
    val average = stock.avgDailyPills ?: return
    if (stock.recentDays.isEmpty() || (stock.daysLeft != null && stock.daysLeft.signum() == 0)) return
    var open by rememberSaveable(med.id) { mutableStateOf(false) }
    RunNoteDisclosure(
        title = "查看这 ${stock.recentDays.size} 天每天${med.countUnit}数",
        expanded = open,
        onToggle = { open = !open },
        modifier = Modifier.testTag("medication_pace"),
    ) {
        stock.recentDays.forEach { day ->
            LedgerMetricRow(label = MedicationText.shortDay(day.date), value = MedicationText.pills(day.pills, med.countUnit))
        }
        val total = stock.avgTotalPills ?: BigDecimal.ZERO
        val span = stock.avgDays ?: stock.recentDays.size
        Text(
            text = "共 ${MedicationText.pills(total, med.countUnit)} ÷ $span 天 ≈ 每天 ${MedicationText.pills(average, med.countUnit)}",
            style = RunNoteTheme.typography.caption,
            color = RunNoteTheme.colors.textMuted,
        )
    }
}

// endregion

@Composable
private fun ConfirmDialogs(state: MedicationsUiState, actions: MedicationsActions) {
    when (val confirm = state.confirm) {
        is MedicationConfirm.DeleteMedication -> DailyConfirmDialog(
            title = "移除 ${confirm.medication.name}？",
            text = "会同时清掉它的库存记录；已记录的服药保留。此操作无法撤销。",
            confirmLabel = "移除",
            danger = true,
            onConfirm = actions.onConfirm,
            onDismiss = actions.onCancelConfirm,
            tag = "medications_delete_dialog",
        )
        is MedicationConfirm.DeleteDose -> {
            val dose = confirm.dose
            val time = MedicationValidation.clockText(dose.takenAt.atZoneSameInstant(state.zone).toLocalTime())
            DailyConfirmDialog(
                title = "删除这条服药记录？",
                text = "将删除 ${dose.entryDate} $time 的 ${dose.medicationName}（${MedicationText.dose(dose, state.countUnitOf(dose.medicationId))}），" +
                    "库存会按服务器记录恢复。此操作无法撤销。",
                confirmLabel = "删除",
                danger = true,
                onConfirm = actions.onConfirm,
                onDismiss = actions.onCancelConfirm,
                tag = "medications_delete_dialog",
            )
        }
        is MedicationConfirm.DeleteSymptom -> DailyConfirmDialog(
            title = "删除这条副作用记录？",
            text = "将删除 ${confirm.symptom.entryDate} 记下的“${confirm.symptom.symptom}”。此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = actions.onConfirm,
            onDismiss = actions.onCancelConfirm,
            tag = "medications_delete_dialog",
        )
        null -> Unit
    }
}
