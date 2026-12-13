package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteEmptyState
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeletonBlock
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingLimits
import com.tingchieh.runnote.wellbeing.WellbeingRating
import com.tingchieh.runnote.wellbeing.WellbeingValidation
import kotlin.math.roundToInt

private const val NOT_ANSWERED = "未填写"

@Composable
internal fun WellbeingSection(state: DailyUiState, sleepHint: HealthReading.Sleep?, actions: DailyHealthActions) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("daily_wellbeing_card"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        RunNoteSectionHeader(title = if (state.isToday) "今日身心" else "这一天的身心")
        when (val section = state.wellbeing) {
            WellbeingSectionState.Loading ->
                RunNoteSkeletonBlock(lineCount = 5, modifier = Modifier.testTag("wellbeing_loading"))
            is WellbeingSectionState.Unavailable -> RunNoteEmptyState(
                title = "身心记录不可用",
                description = section.message,
                actionLabel = "重新检查",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_unavailable"),
            )
            is WellbeingSectionState.LoadFailed -> RunNoteErrorState(
                title = if (section.offline) "暂时无法连接服务器" else "读取这一天的记录失败",
                description = section.message,
                actionLabel = "重试",
                onAction = actions.onRetryWellbeing,
                modifier = Modifier.testTag("wellbeing_load_failed"),
            )
            is WellbeingSectionState.Editing -> WellbeingFormFields(
                section,
                state.isToday,
                dailyDateLabel(state.date, state.today),
                sleepHint,
                actions,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WellbeingFormFields(
    state: WellbeingSectionState.Editing,
    isToday: Boolean,
    dateLabel: String,
    sleepHint: HealthReading.Sleep?,
    actions: DailyHealthActions,
) {
    val enabled = !state.busy
    state.notYet?.let { message ->
        RunNoteInlineBanner(
            message = message,
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("wellbeing_not_yet"),
        )
    }
    if (state.offline) {
        RunNoteInlineBanner(
            message = "离线：显示的是本机草稿，联网后再保存。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("wellbeing_offline"),
        )
    } else if (state.restoredDraft && state.status == WellbeingStatus.Unsaved) {
        RunNoteInlineBanner(
            message = "已恢复上次未保存的内容，确认后点保存。",
            tone = RunNoteBannerTone.Warning,
            modifier = Modifier.testTag("wellbeing_restored"),
        )
    }
    state.fieldErrors[WellbeingField.RATINGS]?.let { FieldError(it) }
    WellbeingRating.entries.filter { it != WellbeingRating.SLEEP_QUALITY }.forEach { rating ->
        RatingSlider(rating, state.form.rating(rating), enabled) { actions.onRating(rating, it) }
    }

    SleepDurationField(
        text = state.form.sleepHours,
        sleepHint = sleepHint,
        error = state.fieldErrors[WellbeingField.SLEEP_HOURS],
        enabled = enabled,
        onChange = actions.onSleepHours,
    )
    RatingSlider(WellbeingRating.SLEEP_QUALITY, state.form.rating(WellbeingRating.SLEEP_QUALITY), enabled) {
        actions.onRating(WellbeingRating.SLEEP_QUALITY, it)
    }
    WakeupsField(state.form.sleepWakeups, enabled, actions.onSleepWakeups)
    state.fieldErrors[WellbeingField.SLEEP_WAKEUPS]?.let { FieldError(it) }

    val noteLength = WellbeingValidation.noteLength(state.form.note.trim())
    RunNoteTextField(
        value = state.form.note,
        onValueChange = actions.onNote,
        label = "当日备注",
        placeholder = "写点什么……",
        supportingText = "$noteLength / ${WellbeingLimits.NOTE_MAX}",
        errorText = state.fieldErrors[WellbeingField.NOTE],
        singleLine = false,
        maxLines = 8,
        enabled = enabled,
        modifier = Modifier.testTag("wellbeing_note"),
    )

    StatusLine(state)
    val conflict = state.status as? WellbeingStatus.Conflict
    if (conflict != null) {
        RunNoteInlineBanner(
            message = "${conflict.message}。可以载入云端版本（放弃本机修改），或用当前内容覆盖云端版本。",
            tone = RunNoteBannerTone.Error,
            modifier = Modifier.testTag("wellbeing_conflict"),
        )
        RunNoteButton(
            text = "载入云端版本",
            onClick = actions.onUseServerVersion,
            emphasis = RunNoteButtonEmphasis.Outlined,
            enabled = enabled,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_use_server"),
        )
        RunNoteButton(
            text = "用我的版本覆盖",
            onClick = actions.onOverwrite,
            emphasis = RunNoteButtonEmphasis.Outlined,
            enabled = enabled,
            danger = true,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_overwrite"),
        )
    } else {
        val canSave = state.dirty || state.status is WellbeingStatus.Queued || state.status is WellbeingStatus.Error
        RunNoteButton(
            text = if (isToday) "保存今日状态" else "保存这一天",
            onClick = actions.onSave,
            enabled = enabled && canSave && state.notYet == null,
            loading = state.status == WellbeingStatus.Saving,
            fullWidth = true,
            modifier = Modifier.testTag("wellbeing_save"),
        )
    }
    // Shown only when there is something to undo or delete, never as a row of disabled actions.
    if (state.dirty || state.saved != null) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            if (state.dirty) {
                RunNoteButton(
                    text = "撤销修改",
                    onClick = actions.onDiscard,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = enabled,
                    modifier = Modifier.testTag("wellbeing_discard"),
                )
            }
            if (state.saved != null) {
                RunNoteButton(
                    text = "删除当天记录",
                    onClick = actions.onRequestDelete,
                    emphasis = RunNoteButtonEmphasis.Text,
                    enabled = enabled,
                    danger = true,
                    modifier = Modifier.testTag("wellbeing_delete"),
                )
            }
        }
    }
    if (state.confirmingDelete) {
        DailyConfirmDialog(
            title = "删除这一天的身心记录？",
            text = "将从你的账号中删除 $dateLabel 的评分、睡眠与备注。此操作无法撤销。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onCancelDelete,
            tag = "wellbeing_delete_dialog",
        )
    }
}

@Composable
private fun StatusLine(state: WellbeingSectionState.Editing) {
    val (message, tone) = when (val status = state.status) {
        WellbeingStatus.Synced -> (if (state.saved != null) "已保存到云端" else "这一天还没有记录") to null
        WellbeingStatus.Unsaved -> "有未保存的修改（已暂存在本机）" to RunNoteBannerTone.Warning
        WellbeingStatus.Saving -> "正在保存…" to null
        WellbeingStatus.Deleting -> "正在删除…" to null
        WellbeingStatus.JustSaved -> "已保存" to RunNoteBannerTone.Success
        WellbeingStatus.JustDeleted -> "已删除这一天的记录" to RunNoteBannerTone.Success
        is WellbeingStatus.Queued -> status.message to RunNoteBannerTone.Warning
        is WellbeingStatus.Error -> status.message to RunNoteBannerTone.Error
        is WellbeingStatus.Conflict -> return
    }
    if (tone == null) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .testTag("wellbeing_status")
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        RunNoteInlineBanner(message = message, tone = tone, modifier = Modifier.testTag("wellbeing_status"))
    }
}

@Composable
private fun FieldError(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = RunNoteTheme.fixed.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun FieldHeader(label: String, value: String, valueTag: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(valueTag),
        )
    }
}

@Composable
private fun ClearButton(label: String, enabled: Boolean, tag: String, onClear: () -> Unit) {
    RunNoteButton(
        text = "清除",
        onClick = onClear,
        emphasis = RunNoteButtonEmphasis.Text,
        enabled = enabled,
        modifier = Modifier.testTag(tag).semantics { contentDescription = "清除$label" },
    )
}

/**
 * A 0–10 answer. "Not answered" differs from 0: the slider rests at the start with a muted thumb
 * until the owner touches it, and "清除" goes back to that state.
 */
@Composable
private fun RatingSlider(rating: WellbeingRating, value: Int?, enabled: Boolean, onChange: (Int?) -> Unit) {
    val tag = "wellbeing_${rating.wire}"
    val max = WellbeingLimits.RATING_MAX
    val current = value?.let { "$it / $max" } ?: NOT_ANSWERED
    // Whether the running gesture already reported a value; a tap on the resting thumb reports none.
    var reported by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().testTag(tag)) {
        FieldHeader(rating.label, current, "${tag}_value")
        Slider(
            value = (value ?: WellbeingLimits.RATING_MIN).toFloat(),
            onValueChange = {
                reported = true
                onChange(it.roundToInt())
            },
            onValueChangeFinished = {
                if (!reported && value == null) onChange(WellbeingLimits.RATING_MIN)
                reported = false
            },
            valueRange = WellbeingLimits.RATING_MIN.toFloat()..max.toFloat(),
            steps = max - WellbeingLimits.RATING_MIN - 1,
            enabled = enabled,
            colors = if (value == null) {
                SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.outline)
            } else {
                SliderDefaults.colors()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${tag}_slider")
                .semantics {
                    contentDescription = "${rating.label}，0 为${rating.low}，$max 为${rating.high}"
                    stateDescription = current
                    // A screen reader cannot "adjust" to the value the thumb already rests on.
                    if (value == null && enabled) {
                        customActions = listOf(
                            CustomAccessibilityAction("记为 0 分") {
                                onChange(WellbeingLimits.RATING_MIN)
                                true
                            },
                        )
                    }
                },
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "0 = ${rating.low} · $max = ${rating.high}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            ClearButton(rating.label, enabled && value != null, "${tag}_clear") { onChange(null) }
        }
    }
}

@Composable
private fun StepButtons(
    label: String,
    tag: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    RunNoteButton(
        text = "−",
        onClick = onDecrease,
        emphasis = RunNoteButtonEmphasis.Outlined,
        enabled = canDecrease,
        modifier = Modifier.testTag("${tag}_minus").semantics { contentDescription = "减少$label" },
    )
    RunNoteButton(
        text = "+",
        onClick = onIncrease,
        emphasis = RunNoteButtonEmphasis.Outlined,
        enabled = canIncrease,
        modifier = Modifier.testTag("${tag}_plus").semantics { contentDescription = "增加$label" },
    )
}

/** Same wording as the Web journal (WellbeingWakeups.svelte); the server range is 0–10. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WakeupsField(value: Int?, enabled: Boolean, onChange: (Int?) -> Unit) {
    val tag = "wellbeing_sleep_wakeups"
    val label = "夜间醒来"
    Column(modifier = Modifier.fillMaxWidth().testTag(tag)) {
        FieldHeader(label, value?.let { "$it 次" } ?: NOT_ANSWERED, "${tag}_value")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            // From "not answered", minus records none and plus records one.
            StepButtons(
                label = label,
                tag = tag,
                canDecrease = enabled && value != WellbeingLimits.WAKEUPS_MIN,
                canIncrease = enabled && value != WellbeingLimits.WAKEUPS_MAX,
                onDecrease = { onChange(value?.minus(1) ?: WellbeingLimits.WAKEUPS_MIN) },
                onIncrease = { onChange(value?.plus(1) ?: 1) },
            )
            ClearButton(label, enabled && value != null, "${tag}_clear") { onChange(null) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepDurationField(
    text: String,
    sleepHint: HealthReading.Sleep?,
    error: String?,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val tag = "wellbeing_sleep_hours"
    val label = "睡眠时长"
    val minutes = WellbeingValidation.sleepMinutes(text)
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.testTag(tag).semantics(mergeDescendants = true) {}) {
            val shown = when {
                minutes != null -> durationLabel(minutes)
                text.isBlank() -> NOT_ANSWERED
                else -> "请重新选择"
            }
            FieldHeader(label, shown, "${tag}_value")
            error?.let { FieldError(it) }
        }
        if (sleepHint != null) {
            val summary = sleepHint.summary
            Text(
                text = "Health Connect 记录：睡着 ${minutesLabel(summary.asleepMinutes)}，" +
                    "卧床 ${minutesLabel(summary.inBedMinutes)}。仅供参考，不会自动填入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("wellbeing_sleep_hint"),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteButton(
                text = "选择时长",
                onClick = { picking = true },
                emphasis = RunNoteButtonEmphasis.Outlined,
                enabled = enabled,
                modifier = Modifier.testTag("${tag}_pick"),
            )
            ClearButton(label, enabled && text.isNotBlank(), "${tag}_clear") { onChange("") }
        }
    }
    if (picking && enabled) {
        SleepDurationPicker(
            initialMinutes = minutes,
            onDismiss = { picking = false },
            onConfirm = { picked ->
                picking = false
                // Re-picking the shown duration must not rewrite a finer value stored elsewhere.
                if (picked != minutes) onChange(WellbeingValidation.sleepHoursText(picked))
            },
        )
    }
}

private const val MINUTE_STEP = 5
private const val DEFAULT_SLEEP_HOURS = 7

/** Whole hours (0–24) and minutes; the owner never types a decimal. */
@Composable
private fun SleepDurationPicker(initialMinutes: Int?, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val maxHours = WellbeingLimits.SLEEP_HOURS_MAX.toInt()
    var hours by rememberSaveable { mutableIntStateOf(initialMinutes?.div(60) ?: DEFAULT_SLEEP_HOURS) }
    var minutes by rememberSaveable { mutableIntStateOf(initialMinutes?.rem(60) ?: 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("睡眠时长", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
            ) {
                PickerColumn(
                    label = "小时",
                    value = "$hours 小时",
                    tag = "sleep_picker_hours",
                    canDecrease = hours > 0,
                    canIncrease = hours < maxHours,
                    onDecrease = { hours -= 1 },
                    onIncrease = {
                        hours += 1
                        if (hours == maxHours) minutes = 0
                    },
                )
                PickerColumn(
                    label = "分钟",
                    value = "$minutes 分",
                    tag = "sleep_picker_minutes",
                    canDecrease = minutes > 0,
                    canIncrease = hours < maxHours && minutes < 60 - MINUTE_STEP,
                    // Steps land on multiples of five, also from a finer stored value.
                    onDecrease = { minutes = (minutes - 1) / MINUTE_STEP * MINUTE_STEP },
                    onIncrease = { minutes = (minutes / MINUTE_STEP + 1) * MINUTE_STEP },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hours * 60 + minutes) }, modifier = Modifier.testTag("sleep_picker_confirm")) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("sleep_picker_cancel")) { Text("取消") }
        },
        modifier = Modifier.testTag("sleep_picker"),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickerColumn(
    label: String,
    value: String,
    tag: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag("${tag}_value").semantics { liveRegion = LiveRegionMode.Polite },
        )
        StepButtons(label, tag, canDecrease, canIncrease, onDecrease, onIncrease)
    }
}

private fun durationLabel(minutes: Int): String = "${minutes / 60} 小时 ${minutes % 60} 分"

internal fun minutesLabel(minutes: Long): String =
    if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分"
