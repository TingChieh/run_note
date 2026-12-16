package com.tingchieh.runnote.ui.strength

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.strength.ExerciseInput
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthMath
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthUploadItem
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.LocalDate

/** One-line status for the account page. */
fun strengthSummaryText(state: StrengthUiState): String {
    val waiting = state.queue.waiting.size
    if (waiting > 0) return "$waiting 次训练待上传"
    val recent = (state.recent as? Loadable.Content)?.data?.firstOrNull() ?: return "记录动作、组数与重量"
    return "最近 ${CompanionFormatters.formatMonthDayZh(recent.workoutDate)} · ${recent.title}"
}

@Composable
private fun StrengthPage(testTag: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space6),
            content = content,
        )
    }
}

@Composable
fun StrengthScreen(
    state: StrengthUiState,
    isOnline: Boolean,
    onNewWorkout: () -> Unit,
    onRetryList: () -> Unit,
    onRetryUpload: (String) -> Unit,
    onDiscardUpload: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDiscard by remember { mutableStateOf<StrengthUploadItem?>(null) }
    StrengthPage(testTag = "strength_screen", modifier = modifier) {
        RunNoteButton(
            text = "记录训练",
            onClick = onNewWorkout,
            fullWidth = true,
            leadingIconRes = R.drawable.ic_rn_plus,
            modifier = Modifier.testTag("strength_new"),
        )
        if (state.queue.storageError) {
            RunNoteInlineBanner(
                message = "无法读写本机存储，上传队列暂不可用；请检查存储空间",
                tone = RunNoteBannerTone.Error,
                modifier = Modifier.testTag("strength_storage_error"),
            )
        }
        val waiting = state.queue.waiting
        if (waiting.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "待上传", compact = true)
                RunNoteCard(contentPadding = PaddingValues(), modifier = Modifier.testTag("strength_queue")) {
                    waiting.forEachIndexed { index, item ->
                        key(item.idempotencyKey) {
                            QueueRow(
                                item = item,
                                isOnline = isOnline,
                                showDivider = index < waiting.lastIndex,
                                onRetry = { onRetryUpload(item.idempotencyKey) },
                                onDiscard = { pendingDiscard = item },
                            )
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteSectionHeader(title = "最近训练", compact = true)
            when (val recent = state.recent) {
                Loadable.Loading -> RunNoteSkeleton(lineCount = 4, contentDescription = "正在加载最近训练")
                is Loadable.Error -> RunNoteInlineBanner(
                    message = recent.message,
                    tone = if (isOnline) RunNoteBannerTone.Error else RunNoteBannerTone.Info,
                    actionLabel = if (isOnline) "重试" else null,
                    onAction = if (isOnline) onRetryList else null,
                    modifier = Modifier.testTag("strength_recent_error"),
                )
                is Loadable.Content -> if (recent.data.isEmpty()) {
                    RunNoteEmptyState(
                        title = "还没有力量训练",
                        iconRes = R.drawable.ic_rn_calendar_list,
                        modifier = Modifier.testTag("strength_empty"),
                    )
                } else {
                    RunNoteCard(contentPadding = PaddingValues(), modifier = Modifier.testTag("strength_recent")) {
                        recent.data.forEachIndexed { index, workout ->
                            RecentRow(workout = workout, showDivider = index < recent.data.lastIndex)
                        }
                    }
                }
            }
        }
    }
    pendingDiscard?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDiscard = null },
            title = { Text("放弃这次未上传的训练？") },
            text = { Text("放弃后会从本机队列永久移除，无法恢复。") },
            confirmButton = {
                RunNoteButton(
                    text = "放弃",
                    onClick = {
                        pendingDiscard = null
                        onDiscardUpload(item.idempotencyKey)
                    },
                    emphasis = RunNoteButtonEmphasis.Text,
                    danger = true,
                )
            },
            dismissButton = {
                RunNoteButton(
                    text = "取消",
                    onClick = { pendingDiscard = null },
                    emphasis = RunNoteButtonEmphasis.Text,
                )
            },
        )
    }
}

@Composable
private fun RecentRow(workout: StrengthWorkoutSummary, showDivider: Boolean) {
    val date = workout.workoutDate
    val names = workout.exerciseNames.joinToString("、")
    val volume = if (workout.volumeKg > 0) "训练量 ${StrengthMath.formatVolume(workout.volumeKg)}" else null
    RunNoteListRow(
        headline = workout.title,
        overlineText = "${CompanionFormatters.formatMonthDayZh(date)} ${CompanionFormatters.formatWeekdayZh(date)}",
        supportingText = listOfNotNull(names.takeIf { it.isNotEmpty() }, volume).joinToString(" · "),
        trailingText = "${workout.workingSetCount} 组",
        showDivider = showDivider,
        itemModifier = Modifier.testTag("strength_recent_${workout.id}"),
    )
}

/** Actions sit under the status, not trailing, so long error text keeps its width at any font size. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueueRow(
    item: StrengthUploadItem,
    isOnline: Boolean,
    showDivider: Boolean,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = RunNoteTheme.androidSpacing
    val date = runCatching { LocalDate.parse(item.draft.workoutDate) }.getOrNull()
    val failed = item.status == UploadStatus.FAILED
    val status = when (item.status) {
        UploadStatus.UPLOADING -> "正在上传…"
        UploadStatus.FAILED -> item.lastError ?: "上传失败"
        else -> if (isOnline) "等待上传" else "离线中，连网后自动上传"
    }
    Column(modifier = Modifier.fillMaxWidth().testTag("strength_queue_${item.idempotencyKey}")) {
        Column(
            modifier = Modifier.padding(start = spacing.space4, top = spacing.space3, end = spacing.space4, bottom = spacing.space2),
            verticalArrangement = Arrangement.spacedBy(spacing.space1),
        ) {
            Text(
                text = buildString {
                    date?.let { append(CompanionFormatters.formatMonthDayZh(it)).append(" · ") }
                    append("${item.draft.exercises.size} 个动作 · ${item.draft.setCount} 组")
                },
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) scheme.error else scheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (failed) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.space2)) {
                    RunNoteButton(
                        text = "重试",
                        onClick = onRetry,
                        emphasis = RunNoteButtonEmphasis.Text,
                        enabled = isOnline,
                        modifier = Modifier.testTag("strength_queue_retry"),
                    )
                    if (item.permanentError) {
                        RunNoteButton(
                            text = "放弃",
                            onClick = onDiscard,
                            emphasis = RunNoteButtonEmphasis.Text,
                            danger = true,
                            modifier = Modifier.testTag("strength_queue_discard"),
                        )
                    }
                }
            }
        }
        if (showDivider) RunNoteDivider()
    }
}

@Composable
fun StrengthEditorScreen(
    state: StrengthUiState,
    today: LocalDate,
    actions: StrengthEditorActions,
    modifier: Modifier = Modifier,
) {
    val editor = state.editor
    StrengthPage(testTag = "strength_editor", modifier = modifier) {
        DateStepper(date = editor.date, today = today, actions = actions)
        editor.exercises.forEachIndexed { index, exercise ->
            key(exercise.key) {
                ExerciseCard(
                    index = index,
                    exercise = exercise,
                    library = state.library,
                    otherNames = editor.exercises.filter { it.key != exercise.key }.mapTo(mutableSetOf()) { it.name },
                    errors = editor.errors,
                    actions = actions,
                )
            }
        }
        RunNoteButton(
            text = "添加动作",
            onClick = actions.onAddExercise,
            emphasis = RunNoteButtonEmphasis.Outlined,
            fullWidth = true,
            enabled = editor.canAddExercise,
            leadingIconRes = R.drawable.ic_rn_plus,
            modifier = Modifier.testTag("strength_add_exercise"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            editor.formError?.let {
                RunNoteInlineBanner(
                    message = it,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("strength_form_error"),
                )
            }
            editorTotals(editor.exercises)?.let { totals ->
                Text(
                    text = totals,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("strength_totals"),
                )
            }
            RunNoteButton(
                text = "保存",
                onClick = actions.onSave,
                fullWidth = true,
                loading = state.saving,
                modifier = Modifier.testTag("strength_save"),
            )
        }
    }
}

/** Live totals over the rows filled so far; the server's numbers replace these once uploaded. */
internal fun editorTotals(exercises: List<ExerciseInput>): String? {
    val filled = exercises.filter { it.name.isNotBlank() }
    if (filled.isEmpty()) return null
    val sets = filled.sumOf { exercise -> exercise.sets.count { !it.isBlank } }
    val volume = filled.sumOf { exercise ->
        if (exercise.measure != StrengthMeasure.WEIGHT_REPS) return@sumOf 0.0
        exercise.sets.sumOf { set ->
            val weight = StrengthMath.parseWeight(set.weight).getOrNull() ?: return@sumOf 0.0
            val reps = StrengthMath.parseCount(set.reps, StrengthMath.MAX_REPS, "次数").getOrNull() ?: return@sumOf 0.0
            weight * reps
        }
    }
    val base = "${filled.size} 个动作 · $sets 组"
    return if (volume > 0) "$base · 训练量 ${StrengthMath.formatVolume(volume)}" else base
}

@Composable
private fun DateStepper(date: LocalDate, today: LocalDate, actions: StrengthEditorActions) {
    val relative = when (date) {
        today -> " · 今天"
        today.minusDays(1) -> " · 昨天"
        else -> ""
    }
    RunNoteCard(contentPadding = PaddingValues(RunNoteTheme.androidSpacing.space2)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_left,
                contentDescription = "前一天",
                onClick = actions.onPreviousDay,
                modifier = Modifier.testTag("strength_date_prev"),
            )
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = CompanionFormatters.formatMonthDayZh(date),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .testTag("strength_date")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    text = CompanionFormatters.formatWeekdayZh(date) + relative,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RunNoteIconAction(
                iconRes = R.drawable.ic_rn_chevron_right,
                contentDescription = "后一天",
                onClick = actions.onNextDay,
                enabled = date < today,
                modifier = Modifier.testTag("strength_date_next"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseCard(
    index: Int,
    exercise: ExerciseInput,
    library: List<StrengthExerciseOption>,
    otherNames: Set<String>,
    errors: Map<String, String>,
    actions: StrengthEditorActions,
) {
    val number = index + 1
    val key = exercise.key
    RunNoteCard(modifier = Modifier.testTag("strength_exercise_$index")) {
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "动作 $number",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_delete,
                    contentDescription = "删除动作 $number",
                    onClick = { actions.onRemoveExercise(key) },
                    modifier = Modifier.testTag("strength_exercise_${index}_remove"),
                )
            }
            RunNoteTextField(
                value = exercise.name,
                onValueChange = { actions.onName(key, it) },
                label = "动作名称",
                placeholder = "如 坐姿划船",
                errorText = errors[StrengthEditor.nameKey(key)],
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("strength_exercise_${index}_name"),
            )
            val suggestions = if (exercise.measureLocked) emptyList() else StrengthEditor.suggestions(library, exercise.name, otherNames)
            if (suggestions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    modifier = Modifier.testTag("strength_exercise_${index}_suggestions"),
                ) {
                    suggestions.forEach { option ->
                        RunNoteFilterChip(
                            label = option.name,
                            selected = false,
                            onClick = { actions.onName(key, option.name) },
                        )
                    }
                }
            }
            if (exercise.measureLocked) {
                Text(
                    text = "按${exercise.measure.label}记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("strength_exercise_${index}_measure"),
                )
            } else if (exercise.name.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                    modifier = Modifier
                        .selectableGroup()
                        .semantics { contentDescription = "计量方式" }
                        .testTag("strength_exercise_${index}_measure"),
                ) {
                    StrengthMeasure.entries.forEach { measure ->
                        RunNoteFilterChip(
                            label = measure.label,
                            selected = exercise.measure == measure,
                            onClick = { actions.onMeasure(key, measure) },
                            modifier = Modifier.semantics { role = Role.RadioButton },
                        )
                    }
                }
            }
            exercise.sets.forEachIndexed { setIndex, set ->
                key(setIndex) {
                    SetRow(
                        exerciseIndex = index,
                        setIndex = setIndex,
                        measure = exercise.measure,
                        set = set,
                        canRemove = exercise.sets.size > 1 || !set.isBlank,
                        error = errors[StrengthEditor.setKey(key, setIndex)],
                        onChange = { actions.onSet(key, setIndex, it) },
                        onRemove = { actions.onRemoveSet(key, setIndex) },
                    )
                }
            }
            RunNoteButton(
                text = "加一组",
                onClick = { actions.onAddSet(key) },
                emphasis = RunNoteButtonEmphasis.Text,
                enabled = exercise.sets.size < StrengthMath.MAX_SETS_PER_EXERCISE,
                leadingIconRes = R.drawable.ic_rn_plus,
                modifier = Modifier.testTag("strength_exercise_${index}_add_set"),
            )
        }
    }
}

/** Side by side when there is room; stacked under a "第 N 组" header on narrow screens or large text. */
@Composable
private fun SetRow(
    exerciseIndex: Int,
    setIndex: Int,
    measure: StrengthMeasure,
    set: SetInput,
    canRemove: Boolean,
    error: String?,
    onChange: (SetInput) -> Unit,
    onRemove: () -> Unit,
) {
    val number = setIndex + 1
    val tag = "strength_set_${exerciseIndex}_$setIndex"
    val fontScale = LocalDensity.current.fontScale
    val spacing = RunNoteTheme.androidSpacing
    val remove: @Composable () -> Unit = {
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_close,
            contentDescription = "删除第 $number 组",
            onClick = onRemove,
            enabled = canRemove,
            modifier = Modifier.testTag("${tag}_remove"),
        )
    }
    val fieldError = error?.let { "第 $number 组：$it" }
    val fields: @Composable (Modifier) -> Unit = { fieldModifier ->
        when (measure) {
            StrengthMeasure.WEIGHT_REPS -> {
                NumberField(set.weight, { onChange(set.copy(weight = it)) }, "重量 kg", KeyboardType.Decimal, "${tag}_weight", fieldError, fieldModifier)
                NumberField(set.reps, { onChange(set.copy(reps = it)) }, "次数", KeyboardType.Number, "${tag}_reps", fieldError, fieldModifier)
            }
            StrengthMeasure.REPS ->
                NumberField(set.reps, { onChange(set.copy(reps = it)) }, "次数", KeyboardType.Number, "${tag}_reps", fieldError, fieldModifier)
            StrengthMeasure.DURATION ->
                NumberField(set.duration, { onChange(set.copy(duration = it)) }, "时长 秒", KeyboardType.Number, "${tag}_duration", fieldError, fieldModifier)
        }
    }
    val indexWidth = spacing.space6
    val touchMin = RunNoteTheme.dimens.touchMin
    val fieldCount = if (measure == StrengthMeasure.WEIGHT_REPS) 2 else 1
    // Side by side needs the index, every field at two touch targets wide, the remove target and gaps.
    val sideBySideWidth = indexWidth + touchMin * 2 * fieldCount + touchMin + spacing.space2 * (fieldCount + 2)
    BoxWithConstraints(modifier = Modifier.testTag(tag)) {
        val stacked = maxWidth < sideBySideWidth || fontScale >= 1.3f
        Column(verticalArrangement = Arrangement.spacedBy(spacing.space1)) {
            if (stacked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "第 $number 组",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    remove()
                }
                Column(verticalArrangement = Arrangement.spacedBy(spacing.space2)) { fields(Modifier.fillMaxWidth()) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space2)) {
                    Text(
                        text = "$number",
                        style = RunNoteTheme.androidTypography.metricSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .width(indexWidth)
                            .semantics { contentDescription = "第 $number 组" },
                    )
                    fields(Modifier.weight(1f))
                    remove()
                }
            }
            error?.let {
                Text(
                    text = "第 $number 组：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .then(if (stacked) Modifier else Modifier.padding(start = indexWidth + spacing.space2))
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("${tag}_error"),
                )
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    testTag: String,
    semanticError: String?,
    modifier: Modifier,
) {
    RunNoteTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        keyboardType = keyboardType,
        imeAction = ImeAction.Next,
        autoCorrectEnabled = false,
        modifier = modifier
            .semantics { if (semanticError != null) error(semanticError) }
            .testTag(testTag),
    )
}
