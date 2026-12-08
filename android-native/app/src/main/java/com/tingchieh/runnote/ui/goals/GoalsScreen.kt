package com.tingchieh.runnote.ui.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

val GoalPeriod.title: String
    get() = when (this) {
        GoalPeriod.WEEK -> "周目标"
        GoalPeriod.MONTH -> "月目标"
        GoalPeriod.YEAR -> "年目标"
    }

private val GoalPeriod.shortLabel: String
    get() = when (this) {
        GoalPeriod.WEEK -> "周"
        GoalPeriod.MONTH -> "月"
        GoalPeriod.YEAR -> "年"
    }

/** One-line status for the account page. */
fun goalsSummaryText(goals: Loadable<RunningGoalsData>): String = when (goals) {
    Loadable.Loading -> "正在读取…"
    is Loadable.Error -> "暂时无法读取"
    is Loadable.Content ->
        if (GoalPeriod.entries.all { goals.data.target(it) == null }) {
            "尚未设置"
        } else {
            GoalPeriod.entries.joinToString(" · ") { period ->
                val target = goals.data.target(period)
                if (target == null) {
                    "${period.shortLabel}未设置"
                } else {
                    "${period.shortLabel} ${CompanionFormatters.formatKilometresValue(target)} km"
                }
            }
        }
}

@Composable
fun GoalsScreen(
    state: GoalsUiState,
    onInput: (GoalPeriod, String) -> Unit,
    onSave: (GoalPeriod) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("goals_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
        ) {
            when (val goals = state.goals) {
                Loadable.Loading -> RunNoteSkeleton(
                    lineCount = 4,
                    contentDescription = "正在加载跑步目标",
                    modifier = Modifier.testTag("goals_loading"),
                )
                is Loadable.Error -> RunNoteErrorState(
                    title = "目标加载失败",
                    description = goals.message,
                    actionLabel = "重试",
                    onAction = onRetry,
                    modifier = Modifier.testTag("goals_error"),
                )
                is Loadable.Content -> {
                    if (state.refreshError != null) {
                        RunNoteInlineBanner(
                            message = "刷新失败：${state.refreshError}",
                            tone = RunNoteBannerTone.Error,
                            actionLabel = "重试",
                            onAction = onRetry,
                            modifier = Modifier.testTag("goals_refresh_error"),
                        )
                    }
                    if (GoalPeriod.entries.all { goals.data.target(it) == null }) {
                        RunNoteInlineBanner(
                            message = "还没有设置目标，填写任意一项后保存即可。",
                            tone = RunNoteBannerTone.Info,
                            modifier = Modifier.testTag("goals_empty"),
                        )
                    }
                    GoalPeriod.entries.forEach { period ->
                        GoalCard(
                            period = period,
                            targetKm = goals.data.target(period),
                            state = state,
                            onInput = onInput,
                            onSave = onSave,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalCard(
    period: GoalPeriod,
    targetKm: Double?,
    state: GoalsUiState,
    onInput: (GoalPeriod, String) -> Unit,
    onSave: (GoalPeriod) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val key = period.wireValue
    val saving = period in state.saving
    RunNoteCard(
        level = RunNoteSurfaceLevel.Low,
        modifier = Modifier.testTag("goal_card_$key"),
    ) {
        Text(
            text = period.title,
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = targetKm?.let { "当前 ${CompanionFormatters.formatKilometresValue(it)} km" } ?: "未设置",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.testTag("goal_current_$key"),
        )
        RunNoteTextField(
            value = state.inputFor(period),
            onValueChange = { onInput(period, it) },
            label = "距离（km）",
            enabled = !saving,
            errorText = state.inputErrors[period],
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
            modifier = Modifier.testTag("goal_input_$key"),
        )
        state.saveErrors[period]?.let { message ->
            RunNoteInlineBanner(
                message = "保存失败：$message",
                tone = RunNoteBannerTone.Error,
                modifier = Modifier.testTag("goal_save_error_$key"),
            )
        }
        if (period in state.saved) {
            RunNoteInlineBanner(
                message = "${period.title}已保存",
                tone = RunNoteBannerTone.Success,
                modifier = Modifier.testTag("goal_saved_$key"),
            )
        }
        RunNoteButton(
            text = if (saving) "正在保存…" else "保存${period.title}",
            onClick = { onSave(period) },
            enabled = period in state.drafts && !saving,
            loading = saving,
            fullWidth = true,
            leadingIconRes = R.drawable.ic_rn_check,
            modifier = Modifier
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .testTag("goal_save_$key"),
        )
    }
}
