package com.tingchieh.runnote.ui.medications

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.daily.DailyConfirmDialog
import com.tingchieh.runnote.ui.daily.dailyDateLabel
import com.tingchieh.runnote.ui.health.HealthDateBar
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

const val MEDICATIONS_PRIVACY_SUMMARY = "仅你可见，不进入分享、展示页、一起跑或 AI 助手；修改需要联网。"

/** Every user action of the medications screen, so the screen stays a pure function of its state. */
data class MedicationsActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onToday: () -> Unit = {},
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
    val spacing = RunNoteTheme.androidSpacing
    // Stays enabled while a save is in flight: back is then swallowed (closeEditor ignores it)
    // instead of falling through to the NavHost and leaving the page mid-save.
    BackHandler(enabled = state.editor != null, onBack = actions.onCloseEditor)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("medications_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.dimens.pageMarginMedium
        } else {
            RunNoteTheme.dimens.pageMarginCompact
        }
        val editor = state.editor
        val maxContent = if (expanded && editor == null) RunNoteTheme.layout.contentMaxWidth else RunNoteTheme.dimens.contentMaxWidthSingle
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = margin, top = spacing.space2, end = margin, bottom = spacing.space6),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.space4),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()
            if (editor != null) {
                Column(modifier = column) { MedicationEditorPane(state, editor, actions) }
                return@Column
            }
            Messages(state, actions, column)
            val unavailable = state.medications as? MedicationListState.Unavailable
            if (unavailable != null) {
                RunNoteEmptyState(
                    title = "用药记录不可用",
                    description = unavailable.message,
                    actionLabel = "重新检查",
                    onAction = actions.onRetry,
                    modifier = column.testTag("medications_unavailable"),
                )
                return@Column
            }
            val sections = Arrangement.spacedBy(spacing.space6)
            if (expanded) {
                Row(modifier = column, horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium)) {
                    Column(modifier = Modifier.weight(1f)) { DosesSection(state, actions) }
                    Column(modifier = Modifier.weight(1f)) { MedicineListSection(state, actions) }
                }
            } else {
                Column(modifier = column, verticalArrangement = sections) {
                    DosesSection(state, actions)
                    MedicineListSection(state, actions)
                }
            }
            Text(
                text = MEDICATIONS_PRIVACY_SUMMARY,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = column.testTag("medications_privacy"),
            )
        }
    }
    ConfirmDialogs(state, actions)
}

@Composable
private fun Messages(state: MedicationsUiState, actions: MedicationsActions, modifier: Modifier) {
    val reduceMotion = RunNoteTheme.reduceMotion
    AnimatedVisibility(
        visible = state.notice != null,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        modifier = modifier,
    ) {
        state.notice?.let {
            RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Success, modifier = Modifier.fillMaxWidth().testTag("medications_notice"))
        }
    }
    AnimatedVisibility(
        visible = state.error != null,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        modifier = modifier,
    ) {
        state.error?.let {
            RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Error, modifier = Modifier.fillMaxWidth().testTag("medications_error"))
        }
    }
    AnimatedVisibility(
        visible = state.undo != null,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        modifier = modifier,
    ) {
        state.undo?.let { undo ->
            RunNoteInlineBanner(
                message = undo.text,
                tone = RunNoteBannerTone.Success,
                actionLabel = "撤销这条记录",
                onAction = actions.onUndo,
                actionEnabled = !state.busy,
                actionModifier = Modifier.testTag("medications_undo_button"),
                modifier = Modifier.fillMaxWidth().testTag("medications_undo"),
            )
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val LAST_TAKEN = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.ROOT)

// region Doses of the day

@Composable
private fun DosesSection(state: MedicationsUiState, actions: MedicationsActions) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = if (reduceMotion) {
                    snap()
                } else {
                    tween(
                        durationMillis = RunNoteTheme.motion.destinationFadeMs,
                        easing = RunNoteMotionSpecs.emphasizedDecelerate,
                    )
                },
            )
            .testTag("medications_doses_card"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        HealthDateBar(
            label = dailyDateLabel(state.date, state.today),
            canGoPrevious = state.canGoPrevious && !state.busy,
            canGoNext = state.canGoNext && !state.busy,
            isToday = state.isToday,
            onPrevious = actions.onPreviousDay,
            onNext = actions.onNextDay,
            onToday = actions.onToday,
            tagPrefix = "medications",
        )
        when (val doses = state.doses) {
            DoseListState.Loading -> RunNoteSkeletonBlock(lineCount = 3, modifier = Modifier.testTag("medications_doses_loading"))
            is DoseListState.Failed -> RunNoteInlineBanner(
                message = "${if (doses.offline) "暂时无法连接服务器" else "读取这一天的服药记录失败"}：${doses.message}",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重试",
                onAction = actions.onRetry,
                modifier = Modifier.testTag("medications_doses_failed"),
            )
            is DoseListState.Ready -> {
                if (doses.isEmpty) {
                    Text(
                        text = "这一天还没有服药或副作用记录。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.testTag("medications_doses_empty"),
                    )
                } else {
                    Text(
                        text = "${doses.doses.size} 次服药 · ${doses.symptoms.size} 条副作用",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.testTag("medications_day_summary"),
                    )
                }
                if (doses.doses.isNotEmpty()) {
                    RunNoteCard(
                        contentPadding = PaddingValues(),
                        modifier = Modifier.testTag("medications_dose_list"),
                    ) {
                        doses.doses.forEachIndexed { index, dose ->
                            if (index > 0) RunNoteDivider()
                            DoseRow(state, dose, doses.symptomsOf(dose.id).map { it.symptom }, actions)
                        }
                    }
                }
                LooseSymptoms(doses.loose, state.busy, actions.onDeleteSymptom)
            }
        }
        RunNoteButton(
            text = "记录服药",
            onClick = actions.onAddDose,
            enabled = !state.busy && state.doses is DoseListState.Ready,
            leadingIconRes = R.drawable.ic_rn_plus,
            fullWidth = true,
            modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("medications_add_dose"),
        )
    }
}

@Composable
private fun DoseRow(state: MedicationsUiState, dose: Dose, effects: List<String>, actions: MedicationsActions) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    val unit = state.countUnitOf(dose.medicationId)
    val time = TIME.format(dose.takenAt.atZoneSameInstant(state.zone))
    val amount = MedicationText.dose(dose, unit)
    val details = listOfNotNull(time, dose.regimen.label, dose.note).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.space4, top = spacing.space2, end = spacing.space1, bottom = spacing.space2)
            .testTag("medications_dose_${dose.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.space2),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.space1),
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
                Text(text = "${dose.medicationName}  $amount", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                Text(text = details, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            DoseEffectTags(dose.id, effects, enabled = !state.busy)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space2),
        ) {
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_edit,
                contentDescription = "编辑 ${dose.medicationName} $time 的服药记录",
                onClick = { actions.onEditDose(dose.id) },
                enabled = !state.busy,
                modifier = Modifier.testTag("medications_dose_edit"),
            )
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_delete,
                contentDescription = "删除 ${dose.medicationName} $time 的服药记录",
                onClick = { actions.onDeleteDose(dose.id) },
                enabled = !state.busy,
                tint = RunNoteTheme.fixed.error,
                modifier = Modifier.testTag("medications_dose_delete"),
            )
        }
    }
}

// endregion

// region Medicines

@Composable
private fun MedicineListSection(state: MedicationsUiState, actions: MedicationsActions) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("medications_list_card"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        RunNoteSectionHeader(
            title = "我的药物",
            actionLabel = "添加药物",
            onAction = actions.onAddMedication,
            actionEnabled = !state.busy && state.medications is MedicationListState.Ready,
            actionModifier = Modifier.testTag("medications_add"),
        )
        when (val list = state.medications) {
            MedicationListState.Loading -> RunNoteSkeletonBlock(lineCount = 5, modifier = Modifier.testTag("medications_loading"))
            is MedicationListState.Failed -> RunNoteInlineBanner(
                message = "${if (list.offline) "暂时无法连接服务器" else "读取药物失败"}：${list.message}",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重试",
                onAction = actions.onRetry,
                modifier = Modifier.testTag("medications_failed"),
            )
            is MedicationListState.Unavailable -> Unit
            is MedicationListState.Ready -> if (list.items.isEmpty()) {
                RunNoteEmptyState(
                    title = "还没有药物",
                    description = "点“添加药物”，填一次每盒几颗和每次吃几颗，以后记录只需一点。",
                    modifier = Modifier.testTag("medications_empty"),
                )
            } else {
                list.items.forEach { med -> MedicineItem(state, med, actions) }
                // Only where a supply estimate is actually shown.
                if (list.items.any { MedicationText.supply(it, state.today) != null }) {
                    Text(
                        text = "“约可吃几天”只按你自己的记录计算，不是用药建议。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicineItem(state: MedicationsUiState, med: Medication, actions: MedicationsActions) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    val low = MedicationText.isLow(med)
    val stockColor = if (low) RunNoteTheme.fixed.warning else scheme.onSurface
    val usual = MedicationText.pills(med.defaultPills ?: BigDecimal.ONE, med.countUnit)
    val enabled = !state.busy
    RunNoteCard(
        contentPadding = PaddingValues(start = spacing.space4, top = spacing.space2, end = spacing.space1, bottom = spacing.space4),
        modifier = Modifier.testTag("medication_${med.id}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = med.name,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            MedicineMenu(med, enabled, actions)
        }
        Column(
            modifier = Modifier.padding(end = spacing.space3),
            verticalArrangement = Arrangement.spacedBy(spacing.space1),
        ) {
            val stock = MedicationText.stock(med)
            Text(
                text = "库存  $stock",
                style = MaterialTheme.typography.bodyLarge,
                color = stockColor,
                modifier = Modifier
                    .testTag("medication_stock")
                    .semantics { contentDescription = "${med.name} 库存：$stock" + if (low) "，即将用完" else "" },
            )
            MedicationText.supply(med, state.today)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (low) stockColor else scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("medication_supply"),
                )
            }
            val meta = listOf(med.regimen.label, MedicationText.spec(med)).filter { it.isNotEmpty() }.joinToString(" · ")
            val usage = buildString {
                append("已记录 ${med.doseCount} 次")
                med.lastTakenAt?.let { append(" · 最近 ${LAST_TAKEN.format(it.atZoneSameInstant(state.zone))}") }
            }
            Text(text = meta, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (med.sideEffects.isNotEmpty()) {
                Text(
                    text = "常见副作用  ${med.sideEffects.joinToString("、")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("medication_side_effects"),
                )
            }
            Text(text = usage, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.testTag("medication_usage"))
            PaceDetails(med)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.space3, end = spacing.space3),
            horizontalArrangement = Arrangement.spacedBy(spacing.space2),
            verticalArrangement = Arrangement.spacedBy(spacing.space2),
        ) {
            RunNoteButton(
                text = "吃了 $usual",
                onClick = { actions.onQuickLog(med.id) },
                enabled = enabled,
                modifier = Modifier
                    .testTag("medication_quick_log")
                    .semantics { contentDescription = "记录现在吃了 $usual ${med.name}" },
            )
            ItemButton("补货", "给 ${med.name} 补货", "medication_restock", enabled) { actions.onOpenStock(med.id, StockAction.RESTOCK) }
            ItemButton("盘点", "盘点 ${med.name}", "medication_count", enabled) { actions.onOpenStock(med.id, StockAction.COUNT) }
        }
    }
}

@Composable
private fun ItemButton(text: String, spoken: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    RunNoteButton(
        text = text,
        onClick = onClick,
        emphasis = RunNoteButtonEmphasis.Outlined,
        enabled = enabled,
        modifier = Modifier.testTag(tag).semantics { contentDescription = spoken },
    )
}

/** The less frequent actions of a medicine, behind the card's overflow button. */
@Composable
private fun MedicineMenu(med: Medication, enabled: Boolean, actions: MedicationsActions) {
    var open by rememberSaveable(med.id) { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) open = false
    }
    Box {
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_more_vert,
            contentDescription = "更多操作 ${med.name}",
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.testTag("medication_more"),
        )
        DropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            MenuItem("补录多天", "补录 ${med.name} 多天记录", R.drawable.ic_rn_plus, "medication_batch") {
                open = false
                actions.onOpenBatch(med.id)
            }
            MenuItem("编辑", "编辑药物 ${med.name}", R.drawable.ic_rn_edit, "medication_edit") {
                open = false
                actions.onEditMedication(med.id)
            }
            MenuItem("移除", "移除药物 ${med.name}", R.drawable.ic_rn_delete, "medication_delete", RunNoteTheme.fixed.error) {
                open = false
                actions.onDeleteMedication(med.id)
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, spoken: String, iconRes: Int, tag: String, color: Color? = null, onClick: () -> Unit) {
    val tint = color ?: MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge, color = tint) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(tag).semantics { contentDescription = spoken },
    )
}

/** The days behind the pace figure, one tap away (Web "查看这 N 天每天颗数"). */
@Composable
private fun PaceDetails(med: Medication) {
    val stock = med.stock ?: return
    val average = stock.avgDailyPills ?: return
    if (stock.recentDays.isEmpty() || (stock.daysLeft != null && stock.daysLeft.signum() == 0)) return
    var open by rememberSaveable(med.id) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    RunNoteDisclosure(
        title = "查看这 ${stock.recentDays.size} 天每天${med.countUnit}数",
        expanded = open,
        onToggle = { open = !open },
        modifier = Modifier.testTag("medication_pace"),
    ) {
        stock.recentDays.forEach { day ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = MedicationText.shortDay(day.date),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = MedicationText.pills(day.pills, med.countUnit),
                    style = RunNoteTheme.androidTypography.metricSmall.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
                    color = scheme.onSurface,
                )
            }
        }
        val total = stock.avgTotalPills ?: BigDecimal.ZERO
        val span = stock.avgDays ?: stock.recentDays.size
        Text(
            text = "共 ${MedicationText.pills(total, med.countUnit)} ÷ $span 天 ≈ 每天 ${MedicationText.pills(average, med.countUnit)}",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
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
