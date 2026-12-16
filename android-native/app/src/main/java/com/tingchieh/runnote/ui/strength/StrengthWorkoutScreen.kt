package com.tingchieh.runnote.ui.strength

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.strength.ExerciseInput
import com.tingchieh.runnote.strength.SetField
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthEditorState
import com.tingchieh.runnote.strength.StrengthEffort
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthLastPerformance
import com.tingchieh.runnote.strength.StrengthMath
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteIconAction
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteLiquidProgressBar
import com.tingchieh.runnote.ui.components.RunNoteLiquidSlider
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.LocalDate

/**
 * The workout in progress: one card per exercise, each set ticked off as it is done. Saving ("完成")
 * lives in the top bar; only ticked sets are kept.
 */
@Composable
fun StrengthEditorScreen(
    state: StrengthUiState,
    today: LocalDate,
    actions: StrengthEditorActions,
    modifier: Modifier = Modifier,
    onDiscard: () -> Unit = {},
) {
    if (state.sessionLoad != SessionLoad.READY) {
        StrengthPage(testTag = "strength_editor", modifier = modifier) {
            SessionLoadFeedback(state.sessionLoad, actions.onRetrySession)
        }
        return
    }
    val editor = state.editor ?: return
    val scroll = rememberScrollState()
    var confirmDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(editor.formError) {
        // A refused save scrolls back to the summary of what to fix.
        if (editor.formError != null) scroll.animateScrollTo(0)
    }
    StrengthPage(testTag = "strength_editor", modifier = modifier, scrollState = scroll) {
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            DateStepper(date = editor.date, today = today, actions = actions)
            ProgressLine(editor)
            editor.formError?.let {
                RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Error, modifier = Modifier.testTag("strength_form_error"))
            }
        }
        editor.exercises.forEachIndexed { index, exercise ->
            key(exercise.key) {
                ExerciseCard(
                    index = index,
                    count = editor.exercises.size,
                    exercise = exercise,
                    library = state.library,
                    last = exercise.exerciseId?.let { state.lastPerformance[it] },
                    today = today,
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
        EffortCard(effort = editor.effort, onEffort = actions.onEffort)
        RunNoteButton(
            text = "放弃这次训练",
            onClick = { confirmDiscard = true },
            emphasis = RunNoteButtonEmphasis.Text,
            danger = true,
            fullWidth = true,
            modifier = Modifier.testTag("strength_editor_discard"),
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "放弃这次训练？",
            text = "已打勾的组不会保存，无法恢复。",
            confirmLabel = "放弃",
            onConfirm = {
                confirmDiscard = false
                onDiscard()
            },
            onDismiss = { confirmDiscard = false },
            confirmTag = "strength_editor_discard_confirm",
        )
    }
}

@Composable
private fun ProgressLine(editor: StrengthEditorState) {
    val total = editor.totalSets.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        Text(
            text = progressText(editor),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("strength_progress"),
        )
        RunNoteLiquidProgressBar(
            progress = editor.doneSets.toFloat() / total,
            tone = MaterialTheme.colorScheme.primary,
            height = RunNoteTheme.androidSpacing.space2,
            animateReveal = false,
        )
    }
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
    count: Int,
    exercise: ExerciseInput,
    library: List<StrengthExerciseOption>,
    last: StrengthLastPerformance?,
    today: LocalDate,
    otherNames: Set<String>,
    errors: Map<String, String>,
    actions: StrengthEditorActions,
) {
    val number = index + 1
    val key = exercise.key
    val spacing = RunNoteTheme.androidSpacing
    val title = if (exercise.fromTemplate) exercise.name else "动作 $number"
    RunNoteCard(modifier = Modifier.testTag("strength_exercise_$index")) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = if (exercise.fromTemplate) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                        .testTag("strength_exercise_${index}_title"),
                )
                ExerciseMenu(index, count, title, exercise, actions)
            }
            if (!exercise.fromTemplate) {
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
                        horizontalArrangement = Arrangement.spacedBy(spacing.space2),
                        verticalArrangement = Arrangement.spacedBy(spacing.space2),
                        modifier = Modifier.testTag("strength_exercise_${index}_suggestions"),
                    ) {
                        suggestions.forEach { option ->
                            RunNoteFilterChip(label = option.name, selected = false, onClick = { actions.onName(key, option.name) })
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
                        horizontalArrangement = Arrangement.spacedBy(spacing.space2),
                        verticalArrangement = Arrangement.spacedBy(spacing.space2),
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
            }
            last?.let { LastTime(index = index, last = it, measure = exercise.measure, today = today, canFill = exercise.setsBlank) { actions.onFillFromLast(key) } }
            // Keep the weight field mounted when the user clears the final digit to type a new load.
            var editingLoad by remember(exercise.measure, exercise.exerciseId) { mutableStateOf(false) }
            val columns = fields(exercise.measure, editingLoad || exercise.sets.any { it.weight.isNotBlank() })
            SetHeader(columns)
            exercise.sets.forEachIndexed { setIndex, set ->
                key(setIndex) {
                    SetRow(
                        exerciseIndex = index,
                        setIndex = setIndex,
                        columns = columns,
                        set = set,
                        current = setIndex == exercise.currentSetIndex,
                        error = errors[StrengthEditor.setKey(key, setIndex)],
                        onChange = {
                            if (exercise.measure == StrengthMeasure.DURATION && set.weight != it.weight) editingLoad = true
                            actions.onSet(key, setIndex, it)
                        },
                        onStep = { field, steps -> actions.onStep(key, setIndex, field, steps) },
                        preview = { field, steps -> previewStep(exercise, setIndex, field, steps) },
                        onToggleDone = { actions.onToggleDone(key, setIndex) },
                        onToggleWarmup = { actions.onToggleWarmup(key, setIndex) },
                    )
                }
            }
            SetCountButtons(index = index, exercise = exercise, onAdd = { actions.onAddSet(key) }, onRemoveLast = {
                actions.onRemoveSet(key, exercise.sets.lastIndex)
            })
        }
    }
}

/** What the number would read after [steps] more steps, for the stack shown while dragging. */
private fun previewStep(exercise: ExerciseInput, setIndex: Int, field: SetField, steps: Int): String {
    val probe = StrengthEditorState(
        date = LocalDate.MIN,
        exercises = listOf(exercise),
        nextKey = exercise.key + 1,
        idempotencyKey = "",
    )
    val set = StrengthEditor.step(probe, exercise.key, setIndex, field, steps).exercises.single().sets[setIndex]
    return when (field) {
        SetField.WEIGHT -> set.weight
        SetField.REPS -> set.reps
        SetField.DURATION -> set.duration
    }.ifEmpty { "—" }
}

@Composable
private fun ExerciseMenu(index: Int, count: Int, title: String, exercise: ExerciseInput, actions: StrengthEditorActions) {
    val key = exercise.key
    val completed = exercise.sets.count { it.done }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        ConfirmDialog(
            title = "删除「${exercise.name.ifBlank { title }}」？",
            text = "已完成的 $completed 组也会删除。",
            confirmLabel = "确认删除",
            onConfirm = {
                confirm = false
                actions.onRemoveExercise(key)
            },
            onDismiss = { confirm = false },
            confirmTag = "strength_exercise_remove_confirm",
        )
    }
    var open by remember { mutableStateOf(false) }
    Box {
        RunNoteIconAction(
            iconRes = R.drawable.ic_rn_more_vert,
            contentDescription = "$title 的更多操作",
            onClick = { open = true },
            modifier = Modifier.testTag("strength_exercise_${index}_more"),
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            if (index > 0) {
                MenuItem("上移", R.drawable.ic_rn_chevron_down, "strength_exercise_${index}_up", flipped = true) {
                    open = false
                    actions.onMoveExercise(key, -1)
                }
            }
            if (index < count - 1) {
                MenuItem("下移", R.drawable.ic_rn_chevron_down, "strength_exercise_${index}_down") {
                    open = false
                    actions.onMoveExercise(key, 1)
                }
            }
            MenuItem("删除动作", R.drawable.ic_rn_delete, "strength_exercise_${index}_remove", danger = true) {
                open = false
                if (completed > 0) confirm = true else actions.onRemoveExercise(key)
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, iconRes: Int, tag: String, danger: Boolean = false, flipped: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) RunNoteTheme.fixed.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge, color = tint) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control).rotate(if (flipped) 180f else 0f),
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}

/** "上次 12月14日 · 60 kg × 8，60 kg × 8"; working sets only unless the session was all warm-up. */
@Composable
private fun LastTime(
    index: Int,
    last: StrengthLastPerformance,
    measure: StrengthMeasure,
    today: LocalDate,
    canFill: Boolean,
    onFill: () -> Unit,
) {
    val date = runCatching { LocalDate.parse(last.workoutDate) }.getOrNull()
    val working = last.sets.filterNot { it.isWarmup }
    val shown = working.ifEmpty { last.sets }
    val sets = shown.joinToString("，") { StrengthMath.formatSet(measure, it) } + if (working.isEmpty()) "（热身）" else ""
    val day = date?.let { if (it.year == today.year) CompanionFormatters.formatMonthDayZh(it) else "${it.year}年${CompanionFormatters.formatMonthDayZh(it)}" }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("strength_exercise_${index}_last")) {
        Text(
            text = listOfNotNull("上次", day).joinToString(" ") + " · " + sets,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (canFill) {
            RunNoteButton(
                text = "照上次",
                onClick = onFill,
                emphasis = RunNoteButtonEmphasis.Text,
                modifier = Modifier.testTag("strength_exercise_${index}_fill_last"),
            )
        }
    }
}

@Composable
private fun SetCountButtons(index: Int, exercise: ExerciseInput, onAdd: () -> Unit, onRemoveLast: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val last = exercise.sets.lastOrNull()
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        RunNoteButton(
            text = "减一组",
            onClick = { if (last?.done == true) confirm = true else onRemoveLast() },
            emphasis = RunNoteButtonEmphasis.Text,
            enabled = exercise.sets.size > 1 || last?.isBlank == false || last?.done == true,
            leadingIconRes = R.drawable.ic_rn_minus,
            modifier = Modifier.testTag("strength_exercise_${index}_remove_set"),
        )
        RunNoteButton(
            text = "加一组",
            onClick = onAdd,
            emphasis = RunNoteButtonEmphasis.Text,
            enabled = exercise.sets.size < StrengthMath.MAX_SETS_PER_EXERCISE,
            leadingIconRes = R.drawable.ic_rn_plus,
            modifier = Modifier.testTag("strength_exercise_${index}_add_set"),
        )
    }
    if (confirm) {
        ConfirmDialog(
            title = "删除已完成的第 ${exercise.sets.size} 组？",
            text = "这一组已打勾，删除后不会保存。",
            confirmLabel = "删除",
            onConfirm = {
                confirm = false
                onRemoveLast()
            },
            onDismiss = { confirm = false },
        )
    }
}

/**
 * Index (tap for warm-up) · number cells · tick. Side by side when there is room; on narrow screens or
 * large text the numbers move under a "第 N 组" line and gain − / + buttons.
 */
@Composable
private fun SetRow(
    exerciseIndex: Int,
    setIndex: Int,
    columns: List<SetField>,
    set: SetInput,
    current: Boolean,
    error: String?,
    onChange: (SetInput) -> Unit,
    onStep: (SetField, Int) -> Unit,
    preview: (SetField, Int) -> String,
    onToggleDone: () -> Unit,
    onToggleWarmup: () -> Unit,
) {
    val number = setIndex + 1
    val tag = "strength_set_${exerciseIndex}_$setIndex"
    val fontScale = LocalDensity.current.fontScale
    val spacing = RunNoteTheme.androidSpacing
    val touchMin = RunNoteTheme.dimens.touchMin
    val reduceMotion = RunNoteTheme.reduceMotion
    val muted = set.warmup || !set.done
    val fieldError = error?.let { "第 $number 组：$it" }
    val rowBackground by animateColorAsState(
        targetValue = if (current) RunNoteCardDefaults.wellColor() else RunNoteCardDefaults.wellColor().copy(alpha = 0f),
        animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.chartSelectionMs),
        label = "strength_current_set",
    )
    val cells: @Composable (Modifier, Boolean) -> Unit = { cellModifier, withSteppers ->
        columns.forEach { field ->
            NumberCell(
                field = field,
                set = set,
                number = number,
                muted = muted,
                error = fieldError,
                tag = tag,
                withSteppers = withSteppers,
                onChange = onChange,
                onStep = { onStep(field, it) },
                preview = { preview(field, it) },
                modifier = cellModifier,
            )
        }
    }
    val sideBySideWidth = sideBySideWidth(columns.size)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground, RunNoteTheme.androidShapes.medium)
            .semantics { if (current) stateDescription = "当前组" }
            .testTag(tag),
    ) {
        val stacked = maxWidth < sideBySideWidth || fontScale >= 1.3f
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.space1),
            modifier = Modifier.padding(vertical = spacing.space1),
        ) {
            if (stacked) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space2)) {
                    IndexChip(number, set.warmup, tag, onToggleWarmup)
                    Text(
                        text = "第 $number 组",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    DoneToggle(number, set.done, tag, onToggleDone)
                }
                Column(verticalArrangement = Arrangement.spacedBy(spacing.space2)) { cells(Modifier.fillMaxWidth(), true) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space2)) {
                    IndexChip(number, set.warmup, tag, onToggleWarmup)
                    cells(Modifier.weight(1f), false)
                    DoneToggle(number, set.done, tag, onToggleDone)
                }
            }
            error?.let {
                Text(
                    text = "第 $number 组：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .then(if (stacked) Modifier else Modifier.padding(start = touchMin + spacing.space2))
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("${tag}_error"),
                )
            }
        }
    }
}

/** Index, every cell at two touch targets wide, the tick and gaps; narrower than this stacks. */
@Composable
private fun sideBySideWidth(fieldCount: Int): Dp {
    val touchMin = RunNoteTheme.dimens.touchMin
    return touchMin + touchMin * 2 * fieldCount + touchMin + RunNoteTheme.androidSpacing.space2 * (fieldCount + 2)
}

/** Column labels over side-by-side rows; hidden from TalkBack, whose cells speak their own labels. */
@Composable
private fun SetHeader(fieldList: List<SetField>) {
    val needed = sideBySideWidth(fieldList.size)
    val fontScale = LocalDensity.current.fontScale
    val touchMin = RunNoteTheme.dimens.touchMin
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth < needed || fontScale >= 1.3f) return@BoxWithConstraints
        val style = MaterialTheme.typography.labelMedium
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Row(
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            modifier = Modifier.clearAndSetSemantics {},
        ) {
            Text("组", style = style, color = color, textAlign = TextAlign.Center, modifier = Modifier.width(touchMin))
            fieldList.forEach { field ->
                val label = when (field) {
                    SetField.WEIGHT -> "重量 kg"
                    SetField.REPS -> "次数"
                    SetField.DURATION -> "时长 秒"
                }
                Text(label, style = style, color = color, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
            Text("完成", style = style, color = color, textAlign = TextAlign.Center, modifier = Modifier.width(touchMin))
        }
    }
}

private fun fields(measure: StrengthMeasure, hasWeight: Boolean): List<SetField> = when (measure) {
    StrengthMeasure.WEIGHT_REPS -> listOf(SetField.WEIGHT, SetField.REPS)
    StrengthMeasure.REPS -> listOf(SetField.REPS)
    StrengthMeasure.DURATION -> if (hasWeight) {
        listOf(SetField.WEIGHT, SetField.DURATION)
    } else {
        listOf(SetField.DURATION)
    }
}

@Composable
private fun NumberCell(
    field: SetField,
    set: SetInput,
    number: Int,
    muted: Boolean,
    error: String?,
    tag: String,
    withSteppers: Boolean,
    onChange: (SetInput) -> Unit,
    onStep: (Int) -> Unit,
    preview: (Int) -> String,
    modifier: Modifier,
) {
    val (value, label, unit, step) = when (field) {
        SetField.WEIGHT -> CellSpec(set.weight, "重量", "kg", "2.5 kg")
        SetField.REPS -> CellSpec(set.reps, "次数", "次", "1 次")
        SetField.DURATION -> CellSpec(set.duration, "时长", "秒", "5 秒")
    }
    val suffix = when (field) {
        SetField.WEIGHT -> "weight"
        SetField.REPS -> "reps"
        SetField.DURATION -> "duration"
    }
    val update: (String) -> Unit = { text ->
        onChange(
            when (field) {
                SetField.WEIGHT -> set.copy(weight = text)
                SetField.REPS -> set.copy(reps = text)
                SetField.DURATION -> set.copy(duration = text)
            },
        )
    }
    val keyboard = if (field == SetField.WEIGHT) KeyboardType.Decimal else KeyboardType.Number
    val spacing = RunNoteTheme.androidSpacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.space1)) {
        if (withSteppers) {
            Text(text = "$label $unit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space1)) {
            if (withSteppers) {
                RunNoteIconAction(iconRes = R.drawable.ic_rn_minus, contentDescription = "第 $number 组$label 减少 $step", onClick = { onStep(-1) }, modifier = Modifier.testTag("${tag}_${suffix}_minus"))
            }
            ScrubNumberField(
                value = value,
                onValueChange = update,
                onStep = onStep,
                preview = preview,
                spokenLabel = "第 $number 组$label（$unit）",
                stepLabel = step,
                keyboardType = keyboard,
                muted = muted,
                error = error,
                testTag = "${tag}_$suffix",
                modifier = Modifier.weight(1f),
            )
            if (withSteppers) {
                RunNoteIconAction(iconRes = R.drawable.ic_rn_plus, contentDescription = "第 $number 组$label 增加 $step", onClick = { onStep(1) }, modifier = Modifier.testTag("${tag}_${suffix}_plus"))
            }
        }
    }
}

private data class CellSpec(val value: String, val label: String, val unit: String, val step: String)

/** The set number; tapping it marks a warm-up set, shown as "热" rather than by colour alone. */
@Composable
private fun IndexChip(number: Int, warmup: Boolean, tag: String, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(RunNoteTheme.dimens.touchMin)
            .background(if (warmup) scheme.tertiaryContainer else RunNoteCardDefaults.wellColor(), RunNoteTheme.androidShapes.full)
            .toggleable(value = warmup, role = Role.Switch, onValueChange = { onToggle() })
            .semantics {
                contentDescription = "第 $number 组"
                stateDescription = if (warmup) "热身组" else "正式组"
            }
            .testTag("${tag}_warmup"),
    ) {
        Text(
            text = if (warmup) "热" else "$number",
            style = RunNoteTheme.androidTypography.metricSmall,
            color = if (warmup) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** The check-off: an outlined ring until done, then a filled primary disc with a tick. */
@Composable
private fun DoneToggle(number: Int, done: Boolean, tag: String, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(RunNoteTheme.dimens.touchMin)
            .then(
                if (done) {
                    Modifier.background(scheme.primary, RunNoteTheme.androidShapes.full)
                } else {
                    Modifier.border(BorderStroke(RunNoteTheme.borders.rule, scheme.outline), RunNoteTheme.androidShapes.full)
                },
            )
            .toggleable(
                value = done,
                role = Role.Checkbox,
                onValueChange = { checked ->
                    val feedback = when {
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> if (checked) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
                        else -> HapticFeedbackConstants.CONTEXT_CLICK
                    }
                    view.performHapticFeedback(feedback)
                    onToggle()
                },
            )
            .semantics { contentDescription = "第 $number 组完成" }
            .testTag("${tag}_done"),
    ) {
        if (done) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_check),
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
        }
    }
}

/** Whole-workout perceived effort, 1–10 with the Web's words; untouched means not recorded. */
@Composable
private fun EffortCard(effort: Int?, onEffort: (Int?) -> Unit) {
    val spacing = RunNoteTheme.androidSpacing
    RunNoteCard(modifier = Modifier.testTag("strength_effort")) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.space2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "主观强度", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
                Text(
                    text = effort?.let { "$it · ${StrengthEffort.word(it)}" } ?: "未填写",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (effort == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("strength_effort_value"),
                )
                if (effort != null) {
                    RunNoteButton(
                        text = "清除",
                        onClick = { onEffort(null) },
                        emphasis = RunNoteButtonEmphasis.Text,
                        modifier = Modifier.testTag("strength_effort_clear"),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space1)) {
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_minus,
                    contentDescription = "降低主观强度",
                    onClick = { onEffort(nudgeEffort(effort, -1)) },
                    enabled = effort != StrengthEffort.MIN,
                    modifier = Modifier.testTag("strength_effort_minus"),
                )
                RunNoteLiquidSlider(
                    label = "主观强度",
                    value = effort,
                    min = StrengthEffort.MIN,
                    max = StrengthEffort.MAX,
                    middle = (StrengthEffort.MIN + StrengthEffort.MAX) / 2,
                    stateText = { "$it，${StrengthEffort.word(it)}" },
                    tone = MaterialTheme.colorScheme.primary,
                    enabled = true,
                    onValue = { onEffort(it) },
                    modifier = Modifier.weight(1f).testTag("strength_effort_slider"),
                )
                RunNoteIconAction(
                    iconRes = R.drawable.ic_rn_plus,
                    contentDescription = "提高主观强度",
                    onClick = { onEffort(nudgeEffort(effort, 1)) },
                    enabled = effort != StrengthEffort.MAX,
                    modifier = Modifier.testTag("strength_effort_plus"),
                )
            }
        }
    }
}

/** − / + from "未填写" lands on the middle (5), like the Web slider; otherwise one step, clamped. */
internal fun nudgeEffort(effort: Int?, by: Int): Int =
    if (effort == null) (StrengthEffort.MIN + StrengthEffort.MAX) / 2 else (effort + by).coerceIn(StrengthEffort.MIN, StrengthEffort.MAX)
