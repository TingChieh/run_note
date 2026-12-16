package com.tingchieh.runnote.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.strength.StrengthDetailSet
import com.tingchieh.runnote.strength.StrengthEffort
import com.tingchieh.runnote.strength.StrengthMath
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthUploadItem
import com.tingchieh.runnote.strength.StrengthWorkoutDetail
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSheetDefaults
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.LocalDate

/** A saved workout: totals, then each exercise's sets with the server's estimated 1RM and new-record mark. */
@Composable
fun StrengthDetailScreen(
    detail: StrengthDetailState,
    isOnline: Boolean,
    onRetry: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StrengthPage(testTag = "strength_detail", modifier = modifier) {
        when (val content = detail.content) {
            Loadable.Loading -> RunNoteSkeleton(lineCount = 6, contentDescription = "正在加载训练详情")
            is Loadable.Error -> RunNoteErrorState(
                title = content.message,
                actionLabel = if (isOnline) "重试" else null,
                onAction = if (isOnline) onRetry else null,
                modifier = Modifier.testTag("strength_detail_error"),
            )
            is Loadable.Content -> {
                detail.actionError?.let {
                    RunNoteInlineBanner(message = it, tone = RunNoteBannerTone.Error, modifier = Modifier.testTag("strength_detail_action_error"))
                }
                DetailBody(content.data)
            }
        }
    }
    if (detail.confirmingDelete) {
        ConfirmDialog(
            title = "删除这次训练？",
            text = "删除后无法恢复，这次的纪录也会重新计算。",
            confirmLabel = "删除",
            onConfirm = onConfirmDelete,
            onDismiss = onCancelDelete,
            confirmTag = "strength_detail_delete_confirm",
        )
    }
}

@Composable
private fun DetailBody(workout: StrengthWorkoutDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
        Text(
            text = listOfNotNull(
                "${CompanionFormatters.formatMonthDayZh(workout.workoutDate)} ${CompanionFormatters.formatWeekdayZh(workout.workoutDate)}",
                workout.perceivedEffort?.let { "${StrengthEffort.word(it)}（$it）" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("strength_detail_meta"),
        )
        Totals(
            volumeKg = workout.volumeKg,
            sets = workout.workingSetCount,
            exercises = workout.exercises.size,
        )
    }
    workout.exercises.forEachIndexed { index, exercise ->
        RunNoteCard(modifier = Modifier.testTag("strength_detail_exercise_$index")) {
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    Text(
                        text = exercise.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (exercise.newRecords.isNotEmpty()) {
                        RunNoteTintedStatusPill(
                            text = "新纪录",
                            tone = RunNoteTheme.fixed.success,
                            modifier = Modifier.testTag("strength_detail_exercise_${index}_record"),
                        )
                    }
                }
                SetLines(exercise.measure, exercise.sets.map { it.asLine() })
            }
        }
    }
}

/** A set as shown in a detail list, from the server's numbers or a local draft. */
internal data class SetLine(val weightKg: Double?, val reps: Int?, val durationSeconds: Int?, val warmup: Boolean, val e1rmKg: Double?)

private fun StrengthDetailSet.asLine() = SetLine(weightKg, reps, durationSeconds, isWarmup, estimated1rmKg)

@Composable
private fun SetLines(measure: StrengthMeasure, sets: List<SetLine>) {
    Column {
        sets.forEachIndexed { index, set ->
            val label = if (set.warmup) "热" else "${index + 1}"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = RunNoteTheme.androidSpacing.space1)
                    .semantics(mergeDescendants = true) {
                        contentDescription = buildString {
                            append(if (set.warmup) "热身组，" else "第 $label 组，")
                            append(setText(measure, set))
                            set.e1rmKg?.let { append("，估算 1RM ${StrengthMath.formatWeight(it)} 公斤") }
                        }
                    },
            ) {
                Text(
                    text = label,
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(RunNoteTheme.dimens.touchMin),
                )
                Text(
                    text = setText(measure, set),
                    style = RunNoteTheme.androidTypography.metricSmall,
                    color = if (set.warmup) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                set.e1rmKg?.let {
                    Text(
                        text = "1RM ${StrengthMath.formatWeight(it)} kg",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (index < sets.lastIndex) RunNoteDivider()
        }
    }
}

private fun setText(measure: StrengthMeasure, set: SetLine): String = when (measure) {
    StrengthMeasure.WEIGHT_REPS -> "${set.weightKg?.let(StrengthMath::formatWeight) ?: "0"} kg × ${set.reps ?: 0}"
    StrengthMeasure.REPS -> "${set.reps ?: 0} 次"
    StrengthMeasure.DURATION -> StrengthMath.formatDuration(set.weightKg, set.durationSeconds)
}

@Composable
private fun Totals(volumeKg: Double, sets: Int, exercises: Int) {
    val spacing = RunNoteTheme.androidSpacing
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.space6),
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .testTag("strength_detail_totals"),
    ) {
        if (volumeKg > 0) {
            val volume = StrengthMath.formatVolume(volumeKg)
            Figure(volume.substringBefore(' '), volume.substringAfter(' '))
        }
        Figure("$sets", "组")
        Figure("$exercises", "个动作")
    }
}

@Composable
private fun Figure(value: String, unit: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
        Text(text = value, style = RunNoteTheme.androidTypography.metricLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = unit,
            style = RunNoteTheme.androidTypography.unit,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = RunNoteTheme.androidSpacing.space1),
        )
    }
}

/** A workout still in the phone's upload queue, rendered from the local draft (no server figures yet). */
@Composable
fun StrengthPendingScreen(
    item: StrengthUploadItem?,
    modifier: Modifier = Modifier,
    onOpenWorkout: ((String) -> Unit)? = null,
) {
    StrengthPage(testTag = "strength_pending", modifier = modifier) {
        if (item == null) {
            RunNoteErrorState(title = "这次训练已上传或已从本机移除", modifier = Modifier.testTag("strength_pending_missing"))
            return@StrengthPage
        }
        val draft = item.draft
        val date = runCatching { LocalDate.parse(draft.workoutDate) }.getOrNull()
        val (message, tone) = when (item.status) {
            UploadStatus.PENDING -> "尚未上传，以下为本机记录" to RunNoteBannerTone.Info
            UploadStatus.UPLOADING -> "正在上传…" to RunNoteBannerTone.Info
            UploadStatus.FAILED -> (item.lastError ?: "上传失败") to RunNoteBannerTone.Error
            UploadStatus.UPLOADED -> "已上传" to RunNoteBannerTone.Success
        }
        val workoutId = item.uploadedWorkoutId?.takeIf { item.status == UploadStatus.UPLOADED }
        val open = if (workoutId != null && onOpenWorkout != null) {
            { onOpenWorkout(workoutId) }
        } else null
        RunNoteInlineBanner(
            message = message,
            tone = tone,
            actionLabel = if (open != null) "查看训练" else null,
            onAction = open,
            modifier = Modifier.testTag("strength_pending_banner"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
            Text(
                text = listOfNotNull(
                    date?.let { "${CompanionFormatters.formatMonthDayZh(it)} ${CompanionFormatters.formatWeekdayZh(it)}" },
                    draft.perceivedEffort?.let { "${StrengthEffort.word(it)}（$it）" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Totals(
                volumeKg = draft.volumeKg,
                sets = draft.exercises.sumOf { exercise -> exercise.sets.count { !it.isWarmup } },
                exercises = draft.exercises.size,
            )
        }
        draft.exercises.forEach { exercise ->
            RunNoteCard {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    Text(text = exercise.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    SetLines(exercise.measure, exercise.sets.map { SetLine(it.weightKg, it.reps, it.durationSeconds, it.isWarmup, null) })
                }
            }
        }
    }
}

/** "存为模板": the name (prefilled from the workout's title); a taken name turns the button into "覆盖模板". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrengthTemplateSheet(
    sheet: TemplateSheetState,
    onName: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunNoteSheetDefaults.shape,
        containerColor = RunNoteSheetDefaults.containerColor(),
        contentColor = RunNoteSheetDefaults.contentColor(),
    ) {
        val spacing = RunNoteTheme.androidSpacing
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.space4),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(start = spacing.space5, end = spacing.space5, bottom = spacing.space6)
                .testTag("strength_template_sheet"),
        ) {
            Text(text = "存为模板", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            RunNoteTextField(
                value = sheet.name,
                onValueChange = onName,
                label = "模板名称",
                errorText = sheet.error,
                enabled = !sheet.saving,
                onDone = onSave,
                modifier = Modifier.fillMaxWidth().testTag("strength_template_name"),
            )
            RunNoteButton(
                text = if (sheet.overwriteId != null) "覆盖模板" else "保存",
                onClick = onSave,
                loading = sheet.saving,
                danger = sheet.overwriteId != null,
                fullWidth = true,
                leadingIconRes = if (sheet.overwriteId != null) null else R.drawable.ic_rn_check,
                modifier = Modifier.testTag("strength_template_save"),
            )
        }
    }
}
