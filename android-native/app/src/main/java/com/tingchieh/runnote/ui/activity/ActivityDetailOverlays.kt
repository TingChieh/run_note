package com.tingchieh.runnote.ui.activity

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeRef
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.RunNoteRouteMap
import com.tingchieh.runnote.ui.companion.ActiveShoesLoadState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSegmentOption
import com.tingchieh.runnote.ui.components.RunNoteSegmentedSelector
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.RunNoteGlassBackdropHost
import com.tingchieh.runnote.ui.glass.RunNoteGlassSurface
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberStableEditSheetState(
    isSaving: Boolean,
    hasUnsavedChanges: Boolean,
    onRequestDismiss: () -> Unit,
): SheetState {
    val latestIsSaving by rememberUpdatedState(isSaving)
    val latestHasUnsavedChanges by rememberUpdatedState(hasUnsavedChanges)
    val latestOnRequestDismiss by rememberUpdatedState(onRequestDismiss)
    val confirmValueChange = remember {
        { target: SheetValue ->
            if (target == SheetValue.Hidden && (latestIsSaving || latestHasUnsavedChanges)) {
                if (!latestIsSaving) latestOnRequestDismiss()
                false
            } else {
                true
            }
        }
    }
    return rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = confirmValueChange,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityEditBottomSheet(
    activity: ActivityItem,
    form: ActivityEditFormState,
    onFormChange: (ActivityEditFormState) -> Unit,
    categorySuggestions: List<String>,
    isSaving: Boolean,
    saveError: String?,
    hasUnsavedChanges: Boolean,
    onSubmit: () -> Unit,
    onRequestDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val latestIsSaving by rememberUpdatedState(isSaving)
    val latestHasUnsavedChanges by rememberUpdatedState(hasUnsavedChanges)
    val latestOnRequestDismiss by rememberUpdatedState(onRequestDismiss)
    val sheetState = rememberStableEditSheetState(
        isSaving = isSaving,
        hasUnsavedChanges = hasUnsavedChanges,
        onRequestDismiss = onRequestDismiss,
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (latestIsSaving || latestHasUnsavedChanges) {
                // Material 3's ModalBottomSheet back handler animates sheetState.hide() before
                // calling onDismissRequest without consulting confirmValueChange; re-show the sheet
                // so choosing "继续编辑" (or an in-flight save) never leaves a hidden sheet.
                scope.launch { sheetState.show() }
            }
            latestOnRequestDismiss()
        },
        sheetState = sheetState,
        shape = RunNoteSheetDefaults.shape,
        containerColor = RunNoteSheetDefaults.containerColor(),
        contentColor = scheme.onSurface,
        modifier = Modifier.testTag("activity_edit_sheet"),
    ) {
        BackHandler(enabled = true) {
            latestOnRequestDismiss()
        }
        ActivityEditFormContent(
            activity = activity,
            form = form,
            onFormChange = onFormChange,
            categorySuggestions = categorySuggestions,
            isSaving = isSaving,
            saveError = saveError,
            onSubmit = onSubmit,
            onCancel = onRequestDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityEditFormContent(
    activity: ActivityItem,
    form: ActivityEditFormState,
    onFormChange: (ActivityEditFormState) -> Unit,
    categorySuggestions: List<String>,
    isSaving: Boolean,
    saveError: String?,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var attemptedSubmit by remember(activity.id) { mutableStateOf(false) }
    val validation = remember(form) { ActivityEditSupport.validate(form) }
    val suggestions = remember(categorySuggestions, form.category) {
        ActivityEditSupport.categorySuggestions(categorySuggestions, form.category)
    }
    val visibilityOptions = remember {
        listOf(
            RunNoteSegmentOption(
                value = ActivityVisibility.PRIVATE,
                label = CompanionFormatters.visibilityLabel(ActivityVisibility.PRIVATE),
                testTag = "activity_edit_visibility_private",
            ),
            RunNoteSegmentOption(
                value = ActivityVisibility.UNLISTED,
                label = CompanionFormatters.visibilityLabel(ActivityVisibility.UNLISTED),
                testTag = "activity_edit_visibility_unlisted",
            ),
            RunNoteSegmentOption(
                value = ActivityVisibility.PUBLIC,
                label = CompanionFormatters.visibilityLabel(ActivityVisibility.PUBLIC),
                testTag = "activity_edit_visibility_public",
            ),
        )
    }

    val titleCodePoints = ActivityEditSupport.codePointLength(form.title.trim())
    val categoryCodePoints = ActivityEditSupport.codePointLength(form.category.trim())
    val notesCodePoints = ActivityEditSupport.codePointLength(form.notes)

    val titleError = if (attemptedSubmit || titleCodePoints > ActivityEditSupport.MAX_TITLE_LENGTH) {
        validation.titleError
    } else {
        null
    }
    val categoryError = if (attemptedSubmit || categoryCodePoints > ActivityEditSupport.MAX_CATEGORY_LENGTH) {
        validation.categoryError
    } else {
        null
    }
    val notesError = if (attemptedSubmit || notesCodePoints > ActivityEditSupport.MAX_NOTES_LENGTH) {
        validation.notesError
    } else {
        null
    }
    val tagsError = if (attemptedSubmit || form.tagsInput.isNotBlank()) {
        validation.tagsError
    } else {
        null
    }

    val handleSaveClick = {
        attemptedSubmit = true
        if (validation.isValid) {
            onSubmit()
        }
    }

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
        // Pinned header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = RunNoteTheme.androidSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "编辑活动",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_close,
                contentDescription = "关闭编辑",
                onClick = onCancel,
                enabled = !isSaving,
                modifier = Modifier.testTag("activity_edit_close_button"),
            )
        }

        // Pinned inline save error so it stays visible even when the form body is scrolled
        if (!saveError.isNullOrBlank()) {
            RunNoteInlineBanner(
                message = saveError,
                tone = RunNoteBannerTone.Error,
                modifier = Modifier
                    .padding(bottom = RunNoteTheme.androidSpacing.space3)
                    .testTag("activity_edit_error"),
            )
        }

        // Scrollable form body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .testTag("activity_edit_scroll_body"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            // Title (required 1-120)
            RunNoteTextField(
                value = form.title,
                onValueChange = { onFormChange(form.copy(title = it)) },
                label = "标题",
                enabled = !isSaving,
                supportingText = "$titleCodePoints/${ActivityEditSupport.MAX_TITLE_LENGTH}",
                errorText = titleError,
                singleLine = true,
                imeAction = ImeAction.Next,
                modifier = Modifier.testTag("activity_edit_title_input"),
            )

            // Manual / treadmill editable metrics (only for manual GPS-less runs)
            if (form.metricsEditable && activity.isManualEditable) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    Text(
                        text = "运动指标",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    RunNoteTextField(
                        value = form.distanceKmInput,
                        onValueChange = { onFormChange(form.copy(distanceKmInput = it)) },
                        label = "距离（km）",
                        enabled = !isSaving,
                        errorText = if (attemptedSubmit) validation.distanceError else null,
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.testTag("activity_edit_distance_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    ) {
                        RunNoteTextField(
                            value = form.durationMinutesInput,
                            onValueChange = { onFormChange(form.copy(durationMinutesInput = it.filter(Char::isDigit))) },
                            label = "用时（分）",
                            enabled = !isSaving,
                            errorText = if (attemptedSubmit) validation.durationError else null,
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                            modifier = Modifier.weight(1f).testTag("activity_edit_duration_min_input"),
                        )
                        RunNoteTextField(
                            value = form.durationSecondsInput,
                            onValueChange = { onFormChange(form.copy(durationSecondsInput = it.filter(Char::isDigit).take(2))) },
                            label = "秒（0–59）",
                            enabled = !isSaving,
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                            modifier = Modifier.weight(1f).testTag("activity_edit_duration_sec_input"),
                        )
                    }
                    RunNoteTextField(
                        value = form.inclineInput,
                        onValueChange = { onFormChange(form.copy(inclineInput = it)) },
                        label = "坡度（%，选填）",
                        enabled = !isSaving,
                        placeholder = "例如 1.0",
                        errorText = if (attemptedSubmit) validation.inclineError else null,
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                        modifier = Modifier.testTag("activity_edit_incline_input"),
                    )
                }
            }

            // Category + suggestion chips
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteTextField(
                    value = form.category,
                    onValueChange = { onFormChange(form.copy(category = it)) },
                    label = "分类（选填）",
                    enabled = !isSaving,
                    placeholder = "例如：有氧、长距离",
                    supportingText = "$categoryCodePoints/${ActivityEditSupport.MAX_CATEGORY_LENGTH}",
                    errorText = categoryError,
                    singleLine = true,
                    imeAction = ImeAction.Next,
                    modifier = Modifier.testTag("activity_edit_category_input"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
                    suggestions.forEach { suggestion ->
                        val selected = form.category.trim() == suggestion
                        RunNoteFilterChip(
                            label = suggestion,
                            selected = selected,
                            enabled = !isSaving,
                            onClick = {
                                val next = if (selected) "" else suggestion
                                onFormChange(form.copy(category = next))
                            },
                            modifier = Modifier.testTag("activity_edit_category_chip_$suggestion"),
                        )
                    }
                }
            }

            // Visibility
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                Text(
                    text = "可见性",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
                RunNoteSegmentedSelector(
                    options = visibilityOptions,
                    selectedValue = form.visibility,
                    onSelect = { onFormChange(form.copy(visibility = it)) },
                    enabled = !isSaving,
                )
            }

            // Tags (optional)
            RunNoteTextField(
                value = form.tagsInput,
                onValueChange = { onFormChange(form.copy(tagsInput = it)) },
                label = "标签（选填）",
                enabled = !isSaving,
                placeholder = "用逗号分隔，例如：夜跑，公园",
                supportingText = "最多 ${ActivityEditSupport.MAX_TAGS_COUNT} 个，单个不超过 ${ActivityEditSupport.MAX_TAG_LENGTH} 字",
                errorText = tagsError,
                singleLine = true,
                imeAction = ImeAction.Next,
                modifier = Modifier.testTag("activity_edit_tags_input"),
            )

            // Notes (<= 5000)
            RunNoteTextField(
                value = form.notes,
                onValueChange = { onFormChange(form.copy(notes = it)) },
                label = "备注（选填）",
                enabled = !isSaving,
                supportingText = "$notesCodePoints/${ActivityEditSupport.MAX_NOTES_LENGTH}",
                errorText = notesError,
                singleLine = false,
                maxLines = 6,
                imeAction = ImeAction.Default,
                modifier = Modifier.testTag("activity_edit_notes_input"),
            )

            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space2))
        }

        // Pinned footer actions
        RunNoteDivider()
        Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space3))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            RunNoteButton(
                text = "取消",
                onClick = onCancel,
                emphasis = RunNoteButtonEmphasis.Outlined,
                enabled = !isSaving,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_edit_cancel_button"),
            )
            RunNoteButton(
                text = if (isSaving) "保存中…" else "保存",
                onClick = handleSaveClick,
                emphasis = RunNoteButtonEmphasis.Filled,
                enabled = !isSaving,
                loading = isSaving,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_edit_save_button"),
            )
        }
    }
}

@Composable
fun ActivityEditDiscardDialog(
    onConfirmDiscard: () -> Unit,
    onContinueEditing: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onContinueEditing,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "放弃修改？",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Text(
                text = "当前编辑内容尚未保存，离开后将丢失这些修改。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            RunNoteButton(
                text = "放弃",
                onClick = onConfirmDiscard,
                emphasis = RunNoteButtonEmphasis.Filled,
                danger = true,
                modifier = Modifier.testTag("activity_edit_discard_confirm"),
            )
        },
        dismissButton = {
            RunNoteButton(
                text = "继续编辑",
                onClick = onContinueEditing,
                emphasis = RunNoteButtonEmphasis.Text,
                modifier = Modifier.testTag("activity_edit_discard_cancel"),
            )
        },
        modifier = Modifier.testTag("activity_edit_discard_dialog"),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDeleteConfirmDialog(
    activityTitle: String,
    isDeleting: Boolean,
    errorMessage: String?,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    BasicAlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        modifier = Modifier.testTag("activity_delete_dialog"),
    ) {
        ActivityDeleteConfirmDialogCard(
            activityTitle = activityTitle,
            isDeleting = isDeleting,
            errorMessage = errorMessage,
            onConfirmDelete = onConfirmDelete,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityDeleteConfirmDialogCard(
    activityTitle: String,
    isDeleting: Boolean,
    errorMessage: String?,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RunNoteTheme.androidShapes.extraLarge,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        tonalElevation = RunNoteTheme.androidElevation.level0,
        shadowElevation = RunNoteTheme.androidElevation.level3,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunNoteTheme.androidSpacing.space6),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            ) {
                Text(
                    text = "删除活动",
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    Text(
                        text = "确定要删除「$activityTitle」吗？此操作无法撤销。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    if (!errorMessage.isNullOrBlank()) {
                        RunNoteInlineBanner(
                            message = errorMessage,
                            tone = RunNoteBannerTone.Error,
                            modifier = Modifier.testTag("activity_delete_error"),
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    RunNoteTheme.androidSpacing.space2,
                    Alignment.End,
                ),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteButton(
                    text = "取消",
                    onClick = onDismiss,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = !isDeleting,
                    modifier = Modifier.testTag("activity_delete_cancel"),
                )
                RunNoteButton(
                    text = if (isDeleting) "删除中…" else "删除",
                    onClick = onConfirmDelete,
                    emphasis = RunNoteButtonEmphasis.Filled,
                    danger = true,
                    enabled = !isDeleting,
                    loading = isDeleting,
                    modifier = Modifier.testTag("activity_delete_confirm"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberStableShoePickerSheetState(
    isSaving: Boolean,
): SheetState {
    val latestIsSaving by rememberUpdatedState(isSaving)
    val confirmValueChange = remember {
        { target: SheetValue -> !(target == SheetValue.Hidden && latestIsSaving) }
    }
    return rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = confirmValueChange,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityShoePickerSheet(
    currentShoe: ShoeRef?,
    activeShoes: ActiveShoesLoadState,
    isSaving: Boolean,
    saveError: String?,
    onRetryLoadShoes: () -> Unit,
    onSelectShoe: (String) -> Unit,
    onUnbindShoe: () -> Unit,
    onRetryLastSave: (() -> Unit)?,
    onDismiss: () -> Unit,
    onManageShoes: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val latestIsSaving by rememberUpdatedState(isSaving)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val sheetState = rememberStableShoePickerSheetState(isSaving = isSaving)

    ModalBottomSheet(
        onDismissRequest = {
            if (latestIsSaving) {
                scope.launch { sheetState.show() }
            } else {
                latestOnDismiss()
            }
        },
        sheetState = sheetState,
        shape = RunNoteSheetDefaults.shape,
        containerColor = RunNoteSheetDefaults.containerColor(),
        contentColor = scheme.onSurface,
        modifier = Modifier.testTag("activity_shoe_picker_sheet"),
    ) {
        ActivityShoePickerContent(
            currentShoe = currentShoe,
            activeShoes = activeShoes,
            isSaving = isSaving,
            saveError = saveError,
            onRetryLoadShoes = onRetryLoadShoes,
            onSelectShoe = onSelectShoe,
            onUnbindShoe = onUnbindShoe,
            onClose = { if (!isSaving) onDismiss() },
            onRetryLastSave = onRetryLastSave,
            onManageShoes = onManageShoes,
        )
    }
}

@Composable
internal fun ActivityShoePickerContent(
    currentShoe: ShoeRef?,
    activeShoes: ActiveShoesLoadState,
    isSaving: Boolean,
    saveError: String?,
    onRetryLoadShoes: () -> Unit,
    onSelectShoe: (String) -> Unit,
    onUnbindShoe: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryLastSave: (() -> Unit)? = null,
    onManageShoes: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = RunNoteTheme.androidSpacing.space6,
                end = RunNoteTheme.androidSpacing.space6,
                bottom = RunNoteTheme.androidSpacing.space6,
            ),
    ) {
        // Pinned header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = RunNoteTheme.androidSpacing.space3),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "选择跑鞋",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    strokeWidth = RunNoteTheme.borders.rule,
                    color = scheme.primary,
                )
            } else {
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_close,
                    contentDescription = "关闭跑鞋选择",
                    onClick = onClose,
                    modifier = Modifier.testTag("shoe_picker_close_button"),
                )
            }
        }

        if (!saveError.isNullOrBlank()) {
            RunNoteInlineBanner(
                message = saveError,
                tone = RunNoteBannerTone.Error,
                actionLabel = if (onRetryLastSave != null && !isSaving) "重试" else null,
                onAction = onRetryLastSave,
                modifier = Modifier
                    .padding(bottom = RunNoteTheme.androidSpacing.space3)
                    .testTag("shoe_picker_save_error"),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
        ) {
            when (activeShoes) {
                ActiveShoesLoadState.Idle, ActiveShoesLoadState.Loading -> {
                    RunNoteSkeleton(
                        lineCount = 3,
                        delayMs = 0,
                        contentDescription = "正在加载跑鞋列表",
                        modifier = Modifier
                            .padding(vertical = RunNoteTheme.androidSpacing.space3)
                            .testTag("shoe_picker_loading"),
                    )
                }
                is ActiveShoesLoadState.Error -> {
                    RunNoteInlineBanner(
                        message = activeShoes.message,
                        tone = RunNoteBannerTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryLoadShoes,
                        modifier = Modifier.testTag("shoe_picker_error"),
                    )
                }
                is ActiveShoesLoadState.Content -> {
                    if (activeShoes.shoes.isEmpty()) {
                        RunNoteEmptyState(
                            title = "暂无使用中的跑鞋",
                            description = "添加跑鞋后可在此为活动绑定。",
                            iconRes = R.drawable.ic_rn_shoe,
                            modifier = Modifier.testTag("shoe_picker_empty"),
                        )
                    } else {
                        activeShoes.shoes.forEachIndexed { idx, shoe ->
                            val isBound = currentShoe?.id == shoe.id
                            RunNoteListRow(
                                headline = shoe.name,
                                supportingText = formatShoePickerSupporting(shoe),
                                leadingIconRes = R.drawable.ic_rn_shoe,
                                trailingContent = if (isBound) {
                                    {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_check),
                                            contentDescription = "已绑定",
                                            tint = scheme.primary,
                                            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = if (!isSaving) {
                                    { onSelectShoe(shoe.id) }
                                } else {
                                    null
                                },
                                showDivider = idx < activeShoes.shoes.lastIndex,
                                itemModifier = Modifier.testTag("shoe_picker_item_${shoe.id}"),
                            )
                        }
                    }
                }
            }
        }

        if (currentShoe != null) {
            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space3))
            RunNoteDivider()
            Spacer(modifier = Modifier.height(RunNoteTheme.androidSpacing.space3))
            RunNoteButton(
                text = if (isSaving) "处理中…" else "解除绑定",
                onClick = onUnbindShoe,
                emphasis = RunNoteButtonEmphasis.Outlined,
                danger = true,
                enabled = !isSaving,
                fullWidth = true,
                modifier = Modifier.testTag("shoe_picker_unbind_button"),
            )
        }

        if (onManageShoes != null) {
            RunNoteButton(
                text = "管理跑鞋 →",
                onClick = onManageShoes,
                emphasis = RunNoteButtonEmphasis.Text,
                enabled = !isSaving,
                fullWidth = true,
                modifier = Modifier.testTag("shoe_picker_manage_shoes"),
            )
        }
    }
}

private fun formatShoePickerSupporting(shoe: ShoeItem): String {
    val parts = buildList {
        val brandModel = listOfNotNull(
            shoe.brand?.takeIf { it.isNotBlank() },
            shoe.model?.takeIf { it.isNotBlank() },
        ).joinToString(" ")
        if (brandModel.isNotBlank()) add(brandModel)
        add("累计 ${CompanionFormatters.formatDistanceKm(shoe.totalDistanceM)}")
        when (shoe.reminder) {
            ShoeReminder.NEAR -> add("临近更换")
            ShoeReminder.DUE -> add("建议更换")
            null -> Unit
        }
    }
    return parts.joinToString(" · ")
}

@Composable
fun ActivityFullScreenMapOverlay(
    activityTitle: String,
    route: ActivityRouteData,
    initialBasemapStatus: BasemapStatus,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed

    BackHandler(enabled = true, onBack = onClose)

    RunNoteGlassBackdropHost(
        modifier = modifier
            .fillMaxSize()
            .background(fixed.mapLocalBackground)
            .testTag("activity_fullscreen_map"),
        backdropContent = {
            RunNoteRouteMap(
                route = route,
                interactive = true,
                fullScreen = true,
                initialBasemapStatus = initialBasemapStatus,
                modifier = Modifier.fillMaxSize(),
            )
        },
        overlayContent = {
            // Top floating Liquid Glass overlay bar: back/close button + activity title
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .padding(
                        horizontal = RunNoteTheme.androidSpacing.space3,
                        vertical = RunNoteTheme.androidSpacing.space2,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteGlassSurface(
                    recipe = GlassRecipe.MapOverlay,
                    shape = RunNoteTheme.androidShapes.full,
                    shadowElevation = RunNoteTheme.androidElevation.level2,
                    cornerRadiusHint = RunNoteTheme.dimens.touchMin,
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunNoteTheme.dimens.touchMin,
                                minHeight = RunNoteTheme.dimens.touchMin,
                            )
                            .testTag("fullscreen_map_close_button"),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_rn_chevron_left),
                            contentDescription = "关闭全屏地图",
                            modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
                        )
                    }
                }

                RunNoteGlassSurface(
                    recipe = GlassRecipe.MapOverlay,
                    shape = RunNoteTheme.androidShapes.full,
                    shadowElevation = RunNoteTheme.androidElevation.level2,
                    cornerRadiusHint = RunNoteTheme.dimens.touchMin,
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Text(
                        text = activityTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            horizontal = RunNoteTheme.androidSpacing.space4,
                            vertical = RunNoteTheme.androidSpacing.space3,
                        ),
                    )
                }
            }

            // Bottom endpoint legend using fixed map colors inside floating glass capsule
            if (route.start != null || route.end != null) {
                RunNoteGlassSurface(
                    recipe = GlassRecipe.MapOverlay,
                    shape = RunNoteTheme.androidShapes.full,
                    shadowElevation = RunNoteTheme.androidElevation.level2,
                    cornerRadiusHint = RunNoteTheme.dimens.touchMin,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .padding(RunNoteTheme.androidSpacing.space4)
                        .testTag("fullscreen_map_legend"),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = RunNoteTheme.androidSpacing.space3,
                            vertical = RunNoteTheme.androidSpacing.space2,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        if (route.start != null) {
                            LegendEndpointItem(
                                badge = "起",
                                label = "起点",
                                bg = fixed.mapRoute,
                                fg = fixed.onBrand,
                                border = fixed.mapMarkerBorder,
                            )
                        }
                        if (route.end != null) {
                            LegendEndpointItem(
                                badge = "终",
                                label = "终点",
                                bg = fixed.mapEndpointEnd,
                                fg = fixed.mapMarkerBorder,
                                border = fixed.mapMarkerBorder,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun LegendEndpointItem(
    badge: String,
    label: String,
    bg: Color,
    fg: Color,
    border: Color,
) {
    val currentDensity = LocalDensity.current
    val badgeDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale.coerceAtMost(1.25f),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
    ) {
        Box(
            modifier = Modifier
                .size(RunNoteTheme.iconSizes.nav)
                .clip(RunNoteTheme.androidShapes.full)
                .background(bg)
                .border(RunNoteTheme.borders.hairline, border, RunNoteTheme.androidShapes.full),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalDensity provides badgeDensity) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
