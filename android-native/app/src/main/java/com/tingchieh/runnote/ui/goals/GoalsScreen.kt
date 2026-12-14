package com.tingchieh.runnote.ui.goals

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.components.RunNoteTintedStatusPill
import com.tingchieh.runnote.ui.components.runNotePressScale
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalCard(
    period: GoalPeriod,
    targetKm: Double?,
    state: GoalsUiState,
    onInput: (GoalPeriod, String) -> Unit,
    onSave: (GoalPeriod) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = RunNoteTheme.reduceMotion
    val haptic = LocalHapticFeedback.current
    val wrapPresets = LocalDensity.current.fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
    val key = period.wireValue
    val saving = period in state.saving
    val saveError = state.saveErrors[period]
    val presets = when (period) {
        GoalPeriod.WEEK -> listOf("15", "30", "45", "60")
        GoalPeriod.MONTH -> listOf("60", "100", "150", "200")
        GoalPeriod.YEAR -> listOf("500", "1000", "1500", "2000")
    }
    val currentInput = state.inputFor(period).trim()

    RunNoteCard(
        modifier = Modifier
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else tween(RunNoteTheme.motion.destinationFadeMs, easing = RunNoteMotionSpecs.emphasizedDecelerate),
            )
            .testTag("goal_card_$key"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = period.title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (targetKm != null) {
                RunNoteTintedStatusPill(
                    text = "当前 ${CompanionFormatters.formatKilometresValue(targetKm)} km",
                    tone = scheme.primary,
                    modifier = Modifier.testTag("goal_current_$key"),
                )
            } else {
                Text(
                    text = "未设置",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("goal_current_$key"),
                )
            }
        }
        if (wrapPresets) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                presets.forEach { km ->
                    GoalPresetChip(
                        label = "$km km",
                        selected = currentInput == km,
                        enabled = !saving,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onInput(period, km)
                        },
                        modifier = Modifier.testTag("goal_preset_${key}_$km"),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                presets.forEach { km ->
                    GoalPresetChip(
                        label = "$km km",
                        selected = currentInput == km,
                        enabled = !saving,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onInput(period, km)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("goal_preset_${key}_$km"),
                    )
                }
            }
        }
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
        AnimatedVisibility(
            visible = saveError != null,
            enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
            exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        ) {
            if (saveError != null) {
                RunNoteInlineBanner(
                    message = "保存失败：$saveError",
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("goal_save_error_$key"),
                )
            }
        }
        AnimatedVisibility(
            visible = period in state.saved,
            enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
            exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        ) {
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

@Composable
private fun GoalPresetChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val reduceMotion = RunNoteTheme.reduceMotion
    val animSpec = if (reduceMotion) snap<Color>() else tween(RunNoteTheme.motion.chartSelectionMs)
    val bg by animateColorAsState(
        targetValue = if (selected) {
            scheme.primary.copy(alpha = if (isDark) 0.22f else 0.13f)
        } else {
            RunNoteCardDefaults.wellColor()
        },
        animationSpec = animSpec,
        label = "goal_preset_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) {
            scheme.primary.copy(alpha = if (isDark) 0.65f else 0.55f)
        } else {
            scheme.outlineVariant
        },
        animationSpec = animSpec,
        label = "goal_preset_border",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) {
            lerp(scheme.primary, scheme.onSurface, if (isDark) 0.20f else 0.30f)
        } else {
            scheme.onSurfaceVariant
        },
        animationSpec = animSpec,
        label = "goal_preset_text",
    )
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RunNoteTheme.androidShapes.medium,
        color = bg,
        contentColor = textColor,
        border = BorderStroke(RunNoteTheme.borders.hairline, border),
        modifier = modifier
            .defaultMinSize(minHeight = RunNoteTheme.androidSpacing.space10)
            .runNotePressScale(interactionSource = interactionSource, enabled = enabled, pressedScale = 0.96f)
            .semantics { this.selected = selected },
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = RunNoteTheme.androidSpacing.space2,
                vertical = RunNoteTheme.androidSpacing.space2,
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
