package com.tingchieh.runnote.ui.medications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSegmentedSelector
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.daily.dailyDateLabel
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.BatchField
import com.tingchieh.runnote.wellbeing.DoseField
import com.tingchieh.runnote.wellbeing.MedicationField
import com.tingchieh.runnote.wellbeing.MedicationLimits
import com.tingchieh.runnote.wellbeing.MedicationText
import com.tingchieh.runnote.wellbeing.MedicationValidation
import com.tingchieh.runnote.wellbeing.QuantityMode
import com.tingchieh.runnote.wellbeing.Regimen
import com.tingchieh.runnote.wellbeing.SideEffects
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockField
import com.tingchieh.runnote.wellbeing.SymptomLimits

@Composable
internal fun MedicationEditorPane(state: MedicationsUiState, editor: MedicationEditor, actions: MedicationsActions) {
    when (editor) {
        is MedicationEditor.EditMedication -> MedicineEditor(state, editor, actions)
        is MedicationEditor.EditDose -> DoseEditor(state, editor, actions)
        is MedicationEditor.Stock -> StockEditor(state, editor, actions)
        is MedicationEditor.Batch -> BatchEditor(state, editor, actions)
    }
}

/** The editor's save outcome and its two buttons; a failed save leaves the form as typed. */
@Composable
private fun EditorFooter(
    error: String?,
    saveLabel: String,
    busy: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    error?.let {
        RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Error, modifier = Modifier.testTag("medication_editor_error"))
    }
    RunNoteButton(
        text = saveLabel,
        onClick = onSave,
        loading = busy,
        fullWidth = true,
        modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("medication_editor_save"),
    )
    RunNoteButton(
        text = "取消",
        onClick = onCancel,
        emphasis = RunNoteButtonEmphasis.Text,
        enabled = !busy,
        fullWidth = true,
        modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("medication_editor_cancel"),
    )
}

/** A full-page editor: its title, then the form at the app's form rhythm. */
@Composable
private fun EditorSheet(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        subtitle?.let { Caption(it) }
        content()
    }
}

@Composable
private fun FieldError(message: String?, tag: String) {
    if (message == null) return
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = RunNoteTheme.fixed.error,
        modifier = Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun Label(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
}

/** Quick choices under a free-text field (units); the field stays the source of truth. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(
    choices: List<String>,
    selected: String?,
    enabled: Boolean,
    tag: String,
    spoken: (String) -> String,
    onPick: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        choices.forEach { choice ->
            val chosen = choice == selected
            RunNoteFilterChip(
                label = choice,
                selected = chosen,
                enabled = enabled,
                onClick = { onPick(choice) },
                modifier = Modifier
                    .testTag("${tag}_$choice")
                    .semantics { contentDescription = spoken(choice) + if (chosen) "，已选" else "" },
            )
        }
    }
}

@Composable
private fun RegimenSelector(value: Regimen, enabled: Boolean, onSelect: (Regimen) -> Unit, tag: String) {
    Label("类型")
    RunNoteSegmentedSelector(
        options = Regimen.entries.map { RunNoteSegmentOption(it, it.longLabel, "${tag}_${it.wire}") },
        selectedValue = value,
        onSelect = onSelect,
        enabled = enabled,
        modifier = Modifier.testTag(tag),
    )
}

// region Medicine

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicineEditor(state: MedicationsUiState, editor: MedicationEditor.EditMedication, actions: MedicationsActions) {
    val form = editor.form
    val enabled = !state.busy
    val unit = form.unit
    val errors = editor.errors
    EditorSheet(
        title = if (editor.original == null) "添加药物" else "编辑药物",
        modifier = Modifier.testTag("medication_form"),
    ) {
        RunNoteTextField(
            value = form.name,
            onValueChange = { actions.onMedicationForm(form.copy(name = it)) },
            label = "药物名称",
            supportingText = "最多 ${MedicationLimits.NAME_MAX} 字，同名药物（不区分大小写）只能有一个",
            errorText = errors[MedicationField.NAME],
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("medication_form_name"),
        )
        Label("计量单位")
        ChoiceChips(MedicationLimits.COUNT_UNITS, form.countUnit, enabled, "medication_form_unit", { "按$it 计" }) {
            actions.onMedicationForm(form.copy(countUnit = it))
        }
        FieldError(errors[MedicationField.COUNT_UNIT], "medication_form_unit_error")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            RunNoteTextField(
                value = form.pillsPerBox,
                onValueChange = { actions.onMedicationForm(form.copy(pillsPerBox = it)) },
                label = "每盒几$unit",
                placeholder = "28",
                errorText = errors[MedicationField.PILLS_PER_BOX],
                keyboardType = KeyboardType.Number,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("medication_form_box"),
            )
            RunNoteTextField(
                value = form.defaultPills,
                onValueChange = { actions.onMedicationForm(form.copy(defaultPills = it)) },
                label = "每次默认几$unit",
                placeholder = "1",
                errorText = errors[MedicationField.DEFAULT_PILLS],
                keyboardType = KeyboardType.Decimal,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("medication_form_usual"),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            RunNoteTextField(
                value = form.strength,
                onValueChange = { actions.onMedicationForm(form.copy(strength = it)) },
                label = "每${unit}规格（可选）",
                placeholder = "12.5",
                keyboardType = KeyboardType.Decimal,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("medication_form_strength"),
            )
            RunNoteTextField(
                value = form.strengthUnit,
                onValueChange = { actions.onMedicationForm(form.copy(strengthUnit = it)) },
                label = "规格单位",
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("medication_form_strength_unit"),
            )
        }
        ChoiceChips(MedicationLimits.COMMON_UNITS, form.strengthUnit, enabled, "medication_form_strength_unit", { "规格单位 $it" }) {
            actions.onMedicationForm(form.copy(strengthUnit = it))
        }
        FieldError(errors[MedicationField.STRENGTH], "medication_form_strength_error")
        RegimenSelector(form.regimen, enabled, { actions.onMedicationForm(form.copy(regimen = it)) }, "medication_form_regimen")
        if (editor.original == null) {
            Label("现有库存（可选）")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                RunNoteTextField(
                    value = form.initialBoxes,
                    onValueChange = { actions.onMedicationForm(form.copy(initialBoxes = it)) },
                    label = "现有几盒",
                    placeholder = "0",
                    keyboardType = KeyboardType.Number,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).testTag("medication_form_boxes"),
                )
                RunNoteTextField(
                    value = form.initialLoose,
                    onValueChange = { actions.onMedicationForm(form.copy(initialLoose = it)) },
                    label = "另外几$unit",
                    placeholder = "0",
                    keyboardType = KeyboardType.Decimal,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).testTag("medication_form_loose"),
                )
            }
            FieldError(errors[MedicationField.INITIAL_STOCK], "medication_form_stock_error")
        }

        Label("常见副作用（可选，最多 ${MedicationLimits.SIDE_EFFECTS_MAX} 个）")
        if (form.sideEffects.isNotEmpty()) {
            val scheme = MaterialTheme.colorScheme
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag("medication_form_effects"),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                form.sideEffects.forEach { effect ->
                    InputChip(
                        selected = true,
                        onClick = { actions.onRemoveSideEffect(effect) },
                        enabled = enabled,
                        shape = RunNoteTheme.androidShapes.small,
                        label = { Text(text = effect, style = MaterialTheme.typography.titleSmall) },
                        trailingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_rn_close),
                                contentDescription = null,
                                modifier = Modifier.size(InputChipDefaults.IconSize),
                            )
                        },
                        colors = InputChipDefaults.inputChipColors(
                            selectedContainerColor = scheme.secondaryContainer,
                            selectedLabelColor = scheme.onSecondaryContainer,
                            selectedTrailingIconColor = scheme.onSecondaryContainer,
                        ),
                        border = InputChipDefaults.inputChipBorder(
                            enabled = enabled,
                            selected = true,
                            borderColor = scheme.outline,
                            selectedBorderColor = scheme.secondaryContainer,
                        ),
                        modifier = Modifier.semantics { contentDescription = "去掉副作用 $effect" },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            RunNoteTextField(
                value = form.sideEffectText,
                onValueChange = { actions.onMedicationForm(form.copy(sideEffectText = it)) },
                label = "添加副作用",
                enabled = enabled,
                onDone = { actions.onAddSideEffect(null) },
                modifier = Modifier.weight(1f).testTag("medication_form_effect_input"),
            )
            RunNoteButton(
                emphasis = RunNoteButtonEmphasis.Outlined,
                text = "添加",
                onClick = { actions.onAddSideEffect(null) },
                enabled = enabled && form.sideEffectText.isNotBlank(),
                modifier = Modifier
                    .defaultMinSize(minWidth = RunNoteTheme.dimens.touchMin, minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("medication_form_effect_add"),
            )
        }
        val suggestions = MedicationLimits.COMMON_SYMPTOMS.filter { name -> form.sideEffects.none { it.equals(name, ignoreCase = true) } }
        if (suggestions.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                suggestions.forEach { name ->
                    RunNoteFilterChip(
                        label = "+ $name",
                        selected = false,
                        enabled = enabled,
                        onClick = { actions.onAddSideEffect(name) },
                        modifier = Modifier.semantics { contentDescription = "添加常见副作用 $name" },
                    )
                }
            }
        }
        FieldError(errors[MedicationField.SIDE_EFFECTS], "medication_form_effects_error")
        EditorFooter(
            error = editor.error,
            saveLabel = if (editor.original == null) "保存药物" else "保存修改",
            busy = state.busy,
            onSave = actions.onSubmitMedication,
            onCancel = actions.onCloseEditor,
        )
    }
}

// endregion

// region Dose

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoseEditor(state: MedicationsUiState, editor: MedicationEditor.EditDose, actions: MedicationsActions) {
    val form = editor.form
    val enabled = !state.busy
    val med = state.items.firstOrNull { !form.custom && it.id == form.medicationId }
    val unit = med?.countUnit ?: MedicationLimits.DEFAULT_COUNT_UNIT
    EditorSheet(
        title = if (editor.original == null) "记录服药" else "编辑服药记录",
        subtitle = "${dailyDateLabel(state.date, state.today)} · 按账号时区 ${state.zone.id}",
        modifier = Modifier.testTag("dose_form"),
    ) {
        if (state.items.isNotEmpty()) {
            Label("选择药物")
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag("dose_form_medications"),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                state.items.forEach { item ->
                    val chosen = !form.custom && form.medicationId == item.id
                    RunNoteFilterChip(
                        label = item.name,
                        selected = chosen,
                        enabled = enabled,
                        onClick = { actions.onPickDoseMedication(item.id) },
                        modifier = Modifier
                            .testTag("dose_form_med_${item.id}")
                            .semantics { contentDescription = "选择药物 ${item.name}" + if (chosen) "，已选" else "" },
                    )
                }
                RunNoteFilterChip(
                    label = "其他药物",
                    selected = form.custom,
                    enabled = enabled,
                    onClick = { actions.onPickDoseMedication(null) },
                    modifier = Modifier.testTag("dose_form_med_other"),
                )
            }
        }
        if (!form.custom && form.medicationId != null && med == null) {
            // Linked to a medicine the list does not show (not loaded, or removed meanwhile): keep the link as is.
            Text(
                text = "药物：${form.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("dose_form_linked_name"),
            )
            Caption("药物清单暂未加载，保存时保持原来关联的药物")
            FieldError(editor.errors[DoseField.MEDICATION], "dose_form_medication_error")
        } else if (form.custom || state.items.isEmpty()) {
            RunNoteTextField(
                value = form.name,
                onValueChange = { actions.onDoseForm(form.copy(name = it)) },
                label = "药物名称",
                supportingText = if (editor.original == null) "不在清单里的药会自动加入“我的药物”" else null,
                errorText = editor.errors[DoseField.MEDICATION],
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().testTag("dose_form_name"),
            )
        } else {
            FieldError(editor.errors[DoseField.MEDICATION], "dose_form_medication_error")
        }

        // A saved dose keeps its quantity form: the server cannot clear a pill count once set.
        if (editor.original == null) {
            Label("记录方式")
            RunNoteSegmentedSelector(
                options = listOf(
                    RunNoteSegmentOption(QuantityMode.PILLS, "按${unit}数", "dose_form_mode_pills"),
                    RunNoteSegmentOption(QuantityMode.AMOUNT, "按剂量", "dose_form_mode_amount"),
                ),
                selectedValue = form.mode,
                onSelect = { actions.onDoseForm(form.copy(mode = it)) },
                enabled = enabled,
                modifier = Modifier.testTag("dose_form_mode"),
            )
        }
        when (form.mode) {
            QuantityMode.PILLS -> {
                val converted = med?.strengthAmount?.let { strength ->
                    MedicationValidation.pills(form.pills)?.let { "约合 ${MedicationText.number(it.multiply(strength))} ${med.strengthUnit}" }
                }
                RunNoteTextField(
                    value = form.pills,
                    onValueChange = { actions.onDoseForm(form.copy(pills = it)) },
                    label = "吃了几$unit",
                    placeholder = "半${unit}填 0.5",
                    supportingText = converted,
                    errorText = editor.errors[DoseField.QUANTITY],
                    keyboardType = KeyboardType.Decimal,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().testTag("dose_form_pills"),
                )
            }
            QuantityMode.AMOUNT -> {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    RunNoteTextField(
                        value = form.amount,
                        onValueChange = { actions.onDoseForm(form.copy(amount = it)) },
                        label = "剂量",
                        placeholder = "10",
                        keyboardType = KeyboardType.Decimal,
                        enabled = enabled,
                        modifier = Modifier.weight(1f).testTag("dose_form_amount"),
                    )
                    RunNoteTextField(
                        value = form.amountUnit,
                        onValueChange = { actions.onDoseForm(form.copy(amountUnit = it)) },
                        label = "单位",
                        enabled = enabled,
                        modifier = Modifier.weight(1f).testTag("dose_form_amount_unit"),
                    )
                }
                ChoiceChips(MedicationLimits.COMMON_UNITS, form.amountUnit, enabled, "dose_form_amount_unit", { "剂量单位 $it" }) {
                    actions.onDoseForm(form.copy(amountUnit = it))
                }
                FieldError(editor.errors[DoseField.QUANTITY], "dose_form_quantity_error")
            }
        }
        RunNoteTextField(
            value = form.time,
            onValueChange = { actions.onDoseForm(form.copy(time = it)) },
            label = "实际服药时间",
            placeholder = "08:30",
            supportingText = "24 小时制，可直接输入 0830，按账号时区 ${state.zone.id}",
            errorText = editor.errors[DoseField.TIME],
            keyboardType = KeyboardType.Number,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("dose_form_time"),
        )
        RegimenSelector(form.regimen, enabled, { actions.onDoseForm(form.copy(regimen = it)) }, "dose_form_regimen")
        DoseEffectsSection(state, editor, actions)
        RunNoteTextField(
            value = form.note,
            onValueChange = { actions.onDoseForm(form.copy(note = it)) },
            label = "备注（可选）",
            placeholder = "例如：饭后服用",
            supportingText = "${MedicationValidation.length(form.note.trim())} / ${MedicationLimits.NOTE_MAX}",
            errorText = editor.errors[DoseField.NOTE],
            singleLine = false,
            maxLines = 4,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("dose_form_note"),
        )
        EditorFooter(
            error = editor.error,
            saveLabel = if (editor.original == null) "保存服药" else "保存修改",
            busy = state.busy,
            onSave = actions.onSubmitDose,
            onCancel = actions.onCloseEditor,
        )
    }
}

/**
 * "副作用（可选，点选）" as on the Web: the chosen medicine's own side effects first, then the
 * built-in common ones, the owner's earlier names and anything already ticked, each once. A ticked
 * choice is filled with a check mark and announced as selected; "其他副作用" adds a typed name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoseEffectsSection(state: MedicationsUiState, editor: MedicationEditor.EditDose, actions: MedicationsActions) {
    val form = editor.form
    val enabled = !state.busy
    // A typed name that matches a listed medicine still offers that medicine's side effects.
    val med = state.items.firstOrNull { !form.custom && it.id == form.medicationId }
        ?: state.items.firstOrNull { it.name.equals(form.name.trim(), ignoreCase = true) }
    val choices = SideEffects.choices(med?.sideEffects.orEmpty(), state.symptomNames.map { it.name }, form.effects)
    Label("副作用（可选，点选）")
    FlowRow(
        modifier = Modifier.fillMaxWidth().testTag("dose_form_effects"),
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        choices.forEach { name ->
            val chosen = form.effects.any { SideEffects.same(it, name) }
            RunNoteFilterChip(
                label = name,
                selected = chosen,
                enabled = enabled,
                onClick = { actions.onToggleDoseEffect(name) },
                modifier = Modifier
                    .testTag("dose_form_effect_$name")
                    .semantics { contentDescription = "副作用 $name" + if (chosen) "，已选" else "" },
            )
        }
    }
    RunNoteTextField(
        value = form.otherEffect,
        onValueChange = { actions.onDoseForm(form.copy(otherEffect = it)) },
        label = "其他副作用（可选）",
        supportingText = "最多 ${SymptomLimits.NAME_MAX} 字，保存时一起记下",
        errorText = editor.errors[DoseField.EFFECTS],
        enabled = enabled,
        imeAction = ImeAction.Done,
        onDone = actions.onAddOtherDoseEffect,
        modifier = Modifier.fillMaxWidth().testTag("dose_form_other_effect"),
    )
}

// endregion

// region Stock

@Composable
private fun StockEditor(state: MedicationsUiState, editor: MedicationEditor.Stock, actions: MedicationsActions) {
    val med = state.items.firstOrNull { it.id == editor.medication.id } ?: editor.medication
    val restock = editor.action == StockAction.RESTOCK
    val enabled = !state.busy
    EditorSheet(
        title = "${med.name} · ${if (restock) "补货" else "盘点"}",
        modifier = Modifier.testTag("stock_form"),
    ) {
        Text(
            text = "现有 ${MedicationText.stock(med)}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("stock_form_current"),
        )
        Caption(if (restock) "这次新买了多少：" else "现在实际还有多少（按这个数校正库存）：")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            RunNoteTextField(
                value = editor.form.boxes,
                onValueChange = { actions.onStockForm(editor.form.copy(boxes = it)) },
                label = "盒数",
                placeholder = "0",
                supportingText = if (med.pillsPerBox == null) "未设置每盒几${med.countUnit}" else "每盒 ${med.pillsPerBox} ${med.countUnit}",
                errorText = editor.errors[StockField.BOXES],
                keyboardType = KeyboardType.Number,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("stock_form_boxes"),
            )
            RunNoteTextField(
                value = editor.form.pills,
                onValueChange = { actions.onStockForm(editor.form.copy(pills = it)) },
                label = "另外几${med.countUnit}",
                placeholder = "0",
                errorText = editor.errors[StockField.PILLS],
                keyboardType = KeyboardType.Decimal,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("stock_form_pills"),
            )
        }
        EditorFooter(
            error = editor.error,
            saveLabel = if (restock) "确认补货" else "确认盘点",
            busy = state.busy,
            onSave = actions.onSubmitStock,
            onCancel = actions.onCloseEditor,
        )
    }
}

// endregion

// region Batch

@Composable
private fun BatchEditor(state: MedicationsUiState, editor: MedicationEditor.Batch, actions: MedicationsActions) {
    val med = editor.medication
    val form = editor.form
    val enabled = !state.busy
    EditorSheet(
        title = "${med.name} · 补录多天",
        subtitle = "按账号时区 ${state.zone.id}",
        modifier = Modifier.testTag("batch_form"),
    ) {
        Caption("日期范围内每天按所填时间点各记一条；同一时刻已有的不会重复，还没到的时间会跳过。")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            RunNoteTextField(
                value = form.start,
                onValueChange = { actions.onBatchForm(form.copy(start = it)) },
                label = "开始日期",
                placeholder = "YYYY-MM-DD",
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("batch_form_start"),
            )
            RunNoteTextField(
                value = form.end,
                onValueChange = { actions.onBatchForm(form.copy(end = it)) },
                label = "结束日期",
                placeholder = "YYYY-MM-DD",
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("batch_form_end"),
            )
        }
        FieldError(editor.errors[BatchField.DATES], "batch_form_dates_error")
        Label("每天的时间点（最多 ${MedicationLimits.BATCH_TIMES_MAX} 个，可直接输入 0800）")
        form.times.forEachIndexed { index, time ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteTextField(
                    value = time,
                    onValueChange = { text -> actions.onBatchForm(form.copy(times = form.times.toMutableList().also { it[index] = text })) },
                    label = "第 ${index + 1} 个时间点",
                    placeholder = "08:00",
                    keyboardType = KeyboardType.Number,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).testTag("batch_form_time_$index"),
                )
                if (form.times.size > 1) {
                    RunNoteButton(
                        emphasis = RunNoteButtonEmphasis.Outlined,
                        text = "删除",
                        onClick = { actions.onBatchForm(form.copy(times = form.times.filterIndexed { i, _ -> i != index })) },
                        enabled = enabled,
                        modifier = Modifier
                            .defaultMinSize(minWidth = RunNoteTheme.dimens.touchMin, minHeight = RunNoteTheme.dimens.touchMin)
                            .testTag("batch_form_time_remove_$index")
                            .semantics { contentDescription = "删除第 ${index + 1} 个时间点" },
                    )
                }
            }
        }
        if (form.times.size < MedicationLimits.BATCH_TIMES_MAX) {
            RunNoteButton(
                emphasis = RunNoteButtonEmphasis.Outlined,
                text = "加时间点",
                onClick = { actions.onBatchForm(form.copy(times = form.times + "12:00")) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().testTag("batch_form_add_time"),
            )
        }
        FieldError(editor.errors[BatchField.TIMES], "batch_form_times_error")
        RunNoteTextField(
            value = form.perDose,
            onValueChange = { actions.onBatchForm(form.copy(perDose = it)) },
            label = "每次几${med.countUnit}",
            placeholder = med.defaultPills?.let { MedicationText.number(it, 2) } ?: "必填",
            errorText = editor.errors[BatchField.PILLS],
            keyboardType = KeyboardType.Decimal,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("batch_form_pills"),
        )
        RunNoteTextField(
            value = form.note,
            onValueChange = { actions.onBatchForm(form.copy(note = it)) },
            label = "备注（可选）",
            errorText = editor.errors[BatchField.NOTE],
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("batch_form_note"),
        )
        val preview = MedicationValidation.preview(form)
        if (preview != null) {
            val (days, times) = preview
            val total = days * times
            Caption(
                "将生成最多 $total 条（$days 天 × $times 次）" +
                    if (total > MedicationLimits.BATCH_RECORDS_MAX) "，超过一次 ${MedicationLimits.BATCH_RECORDS_MAX} 条的上限" else "",
                modifier = Modifier.testTag("batch_form_preview"),
            )
        }
        EditorFooter(
            error = editor.error,
            saveLabel = "生成记录",
            busy = state.busy,
            onSave = actions.onSubmitBatch,
            onCancel = actions.onCloseEditor,
        )
    }
}

// endregion
