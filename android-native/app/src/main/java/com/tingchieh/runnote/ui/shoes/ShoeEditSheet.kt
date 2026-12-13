package com.tingchieh.runnote.ui.shoes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.activity.rememberStableEditSheetState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoeEditSheet(
    editor: ShoeEditorState,
    onFormChange: (ShoeForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var showDiscard by rememberSaveable { mutableStateOf(false) }
    val latest by rememberUpdatedState(editor)
    val latestOnClose by rememberUpdatedState(onClose)
    val requestDismiss: () -> Unit = {
        when {
            latest.isSaving -> Unit
            latest.hasChanges -> showDiscard = true
            else -> latestOnClose()
        }
    }
    val sheetState = rememberStableEditSheetState(
        isSaving = editor.isSaving,
        hasUnsavedChanges = editor.hasChanges,
        onRequestDismiss = requestDismiss,
    )

    ModalBottomSheet(
        onDismissRequest = {
            // The sheet may already be animating away; bring it back while it must stay open.
            if (latest.isSaving || latest.hasChanges) scope.launch { sheetState.show() }
            requestDismiss()
        },
        sheetState = sheetState,
        shape = RunNoteSheetDefaults.shape,
        containerColor = RunNoteSheetDefaults.containerColor(),
        contentColor = scheme.onSurface,
        modifier = Modifier.testTag("shoe_edit_sheet"),
    ) {
        BackHandler(enabled = true, onBack = requestDismiss)
        ShoeEditContent(
            editor = editor,
            onFormChange = onFormChange,
            onSave = onSave,
            onCancel = requestDismiss,
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text(text = "放弃修改？", style = MaterialTheme.typography.titleLarge) },
            text = { Text(text = "尚未保存的内容会丢失。", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                RunNoteButton(
                    text = "放弃",
                    onClick = {
                        showDiscard = false
                        onClose()
                    },
                    emphasis = RunNoteButtonEmphasis.Text,
                    danger = true,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("shoe_edit_discard_confirm"),
                )
            },
            dismissButton = {
                RunNoteButton(
                    text = "继续编辑",
                    onClick = { showDiscard = false },
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("shoe_edit_discard_cancel"),
                )
            },
            containerColor = scheme.surfaceContainerHigh,
        )
    }
}

@Composable
internal fun ShoeEditContent(
    editor: ShoeEditorState,
    onFormChange: (ShoeForm) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val form = editor.form
    val enabled = !editor.isSaving

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .padding(
                start = RunNoteTheme.androidSpacing.space6,
                end = RunNoteTheme.androidSpacing.space6,
                bottom = RunNoteTheme.androidSpacing.space6,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = RunNoteTheme.androidSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (editor.shoeId == null) "添加跑鞋" else "编辑跑鞋",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_close,
                contentDescription = "关闭",
                onClick = onCancel,
                enabled = enabled,
                modifier = Modifier.testTag("shoe_edit_close"),
            )
        }

        if (editor.saveError != null) {
            RunNoteInlineBanner(
                message = "保存失败：${editor.saveError}",
                tone = RunNoteBannerTone.Error,
                modifier = Modifier
                    .padding(bottom = RunNoteTheme.androidSpacing.space3)
                    .testTag("shoe_edit_error"),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .testTag("shoe_edit_scroll_body"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            RunNoteTextField(
                value = form.name,
                onValueChange = { onFormChange(form.copy(name = it)) },
                label = "名称（必填）",
                enabled = enabled,
                errorText = editor.errors[ShoeField.NAME],
                modifier = Modifier.testTag("shoe_edit_name"),
            )
            RunNoteTextField(
                value = form.brand,
                onValueChange = { onFormChange(form.copy(brand = it)) },
                label = "品牌",
                enabled = enabled,
                errorText = editor.errors[ShoeField.BRAND],
                modifier = Modifier.testTag("shoe_edit_brand"),
            )
            RunNoteTextField(
                value = form.model,
                onValueChange = { onFormChange(form.copy(model = it)) },
                label = "型号",
                enabled = enabled,
                errorText = editor.errors[ShoeField.MODEL],
                modifier = Modifier.testTag("shoe_edit_model"),
            )
            PurchaseDateField(
                value = form.purchasedOn,
                enabled = enabled,
                onChange = { onFormChange(form.copy(purchasedOn = it)) },
            )
            RunNoteTextField(
                value = form.initialKm,
                onValueChange = { onFormChange(form.copy(initialKm = it)) },
                label = "初始里程（km）",
                supportingText = "开始记录前已经跑过的里程，留空为 0",
                enabled = enabled,
                errorText = editor.errors[ShoeField.INITIAL_KM],
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.testTag("shoe_edit_initial"),
            )
            RunNoteTextField(
                value = form.replacementKm,
                onValueChange = { onFormChange(form.copy(replacementKm = it)) },
                label = "更换提醒里程（km）",
                supportingText = "留空则不提醒",
                enabled = enabled,
                errorText = editor.errors[ShoeField.REPLACEMENT_KM],
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.testTag("shoe_edit_replacement"),
            )
            RunNoteTextField(
                value = form.notes,
                onValueChange = { onFormChange(form.copy(notes = it)) },
                label = "备注",
                enabled = enabled,
                errorText = editor.errors[ShoeField.NOTES],
                singleLine = false,
                imeAction = ImeAction.Default,
                modifier = Modifier.testTag("shoe_edit_notes"),
            )
        }

        RunNoteButton(
            text = if (editor.isSaving) "正在保存…" else "保存",
            onClick = onSave,
            enabled = enabled && (editor.shoeId == null || editor.hasChanges),
            loading = editor.isSaving,
            fullWidth = true,
            modifier = Modifier
                .padding(top = RunNoteTheme.androidSpacing.space4)
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .testTag("shoe_edit_save"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PurchaseDateField(
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showPicker by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
        Text(
            text = "购入日期：${value.ifEmpty { "未设置" }}",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurface,
            modifier = Modifier.testTag("shoe_edit_date_value"),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteButton(
                text = "选择日期",
                onClick = { showPicker = true },
                emphasis = RunNoteButtonEmphasis.Outlined,
                enabled = enabled,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("shoe_edit_date_pick"),
            )
            if (value.isNotEmpty()) {
                RunNoteButton(
                    text = "清除日期",
                    onClick = { onChange("") },
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = enabled,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("shoe_edit_date_clear"),
                )
            }
        }
    }

    if (showPicker) {
        // DatePicker works in UTC midnights.
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = parseShoeDate(value)
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                RunNoteButton(
                    text = "确定",
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onChange(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                        }
                        showPicker = false
                    },
                    emphasis = RunNoteButtonEmphasis.Text,
                    modifier = Modifier.testTag("shoe_edit_date_confirm"),
                )
            },
            dismissButton = {
                RunNoteButton(
                    text = "取消",
                    onClick = { showPicker = false },
                    emphasis = RunNoteButtonEmphasis.Text,
                )
            },
        ) {
            DatePicker(state = pickerState, modifier = Modifier.testTag("shoe_edit_date_picker"))
        }
    }
}
