package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.components.runNotePressScale
import com.tingchieh.runnote.ui.health.DailyHealthSummaryCard
import com.tingchieh.runnote.ui.health.HealthContentActions
import com.tingchieh.runnote.ui.health.HealthDateBar
import com.tingchieh.runnote.ui.health.HealthPrivacySheet
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.healthDateLabel
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingRating
import java.time.LocalDate
import java.time.ZoneId

const val DAILY_PRIVACY_SUMMARY =
    "Health Connect 数据只读、只在本机显示；身心记录只保存到你自己的账号，仅你可见，" +
        "不会进入分享、展示页、一起跑或 AI 助手。"

/** Every user action of the daily screen, so the screen itself stays a pure function of state. */
data class DailyHealthActions(
    val onPreviousDay: () -> Unit = {},
    val onNextDay: () -> Unit = {},
    val onToday: () -> Unit = {},
    val onRequestHealthPermissions: () -> Unit = {},
    val onManageHealthPermissions: () -> Unit = {},
    val onInstallHealthProvider: () -> Unit = {},
    val onRetryHealth: () -> Unit = {},
    val onRating: (WellbeingRating, Int?) -> Unit = { _, _ -> },
    val onSleepHours: (String) -> Unit = {},
    val onSleepWakeups: (Int?) -> Unit = {},
    val onApplyHealthSleep: (sleepHours: String?, sleepQuality: Int?, sleepWakeups: Int?) -> Unit = { _, _, _ -> },
    val onNote: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onRequestDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onOverwrite: () -> Unit = {},
    val onUseServerVersion: () -> Unit = {},
    val onRetryWellbeing: () -> Unit = {},
    val onRequestEnableUpload: () -> Unit = {},
    val onConfirmEnableUpload: () -> Unit = {},
    val onDisableUpload: () -> Unit = {},
    val onUpload: () -> Unit = {},
    val onRequestDeleteCloudDay: () -> Unit = {},
    val onConfirmDeleteCloudDay: () -> Unit = {},
    val onRequestDeleteAllCloud: () -> Unit = {},
    val onConfirmDeleteAllCloud: () -> Unit = {},
    val onDismissCloudConfirm: () -> Unit = {},
    val onRetryCloud: () -> Unit = {},
    /** Opens the medications screen for the selected day; null where it is not offered. */
    val onOpenMedications: (() -> Unit)? = null,
    /** Opens the wellbeing trends screen; null where it is not offered. */
    val onOpenTrends: (() -> Unit)? = null,
    /** Opens the wellbeing report & CSV export screen; null where it is not offered. */
    val onOpenReport: (() -> Unit)? = null,
)

/**
 * One local day: the Health Connect summary (read-only, in memory), the owner's wellbeing check-in
 * and the optional cloud copy of the day's health summary. One column on phones; on expanded widths
 * Health Connect and the cloud copy sit beside the check-in.
 */
@Composable
fun DailyHealthScreen(
    state: DailyUiState,
    health: HealthUiState,
    actions: DailyHealthActions,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    scrollToTopTrigger: Int = 0,
) {
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    // Right after a day change Health Connect may still hold the previous day: never show (or offer
    // to upload) those values under the newly selected date.
    val health = health.forDay(state.date)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("daily_health_screen"),
    ) {
        val expanded = maxWidth >= RunNoteTheme.dimens.windowWidthExpandedMin
        val margin = if (maxWidth >= RunNoteTheme.dimens.windowWidthMediumMin) {
            RunNoteTheme.dimens.pageMarginMedium
        } else {
            RunNoteTheme.dimens.pageMarginCompact
        }
        val maxContent = if (expanded) RunNoteTheme.layout.contentMaxWidth else RunNoteTheme.dimens.contentMaxWidthSingle
        val sectionSpacing = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = margin,
                    top = RunNoteTheme.androidSpacing.space2,
                    end = margin,
                    bottom = runNoteScrollBottomPadding(),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
        ) {
            val column = Modifier.widthIn(max = maxContent).fillMaxWidth()
            WeekOverviewCard(state = state.overview, onOpenTrends = actions.onOpenTrends, modifier = column)
            HealthDateBar(
                label = dailyDateLabel(state.date, state.today),
                canGoPrevious = state.canGoPrevious,
                canGoNext = state.canGoNext,
                isToday = state.isToday,
                onPrevious = actions.onPreviousDay,
                onNext = actions.onNextDay,
                onToday = actions.onToday,
                tagPrefix = "daily",
                modifier = column,
            )
            JournalQuickStrip(state = state, actions = actions, modifier = column)
            val sleepHint = (health as? HealthUiState.Ready)?.rows?.get(HealthMetric.SLEEP)
                ?.let { (it as? HealthRowState.Value)?.reading as? HealthReading.Sleep }
            val hcActions = HealthContentActions(
                actions.onRequestHealthPermissions,
                actions.onManageHealthPermissions,
                actions.onInstallHealthProvider,
                actions.onRetryHealth,
            )
            if (expanded) {
                Row(
                    modifier = column,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = sectionSpacing) {
                        DailyHealthSummaryCard(health, hcActions, zone)
                        CloudHealthSection(state, health, actions, onOpenPrivacy = { showPrivacy = true })
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = sectionSpacing) {
                        WellbeingSection(state, sleepHint, actions)
                    }
                }
            } else {
                // Without Health Connect on this device the notice stays quiet below the check-in.
                val healthLeads = health != HealthUiState.Unsupported
                Column(modifier = column, verticalArrangement = sectionSpacing) {
                    if (healthLeads) DailyHealthSummaryCard(health, hcActions, zone)
                    WellbeingSection(state, sleepHint, actions)
                    if (!healthLeads) DailyHealthSummaryCard(health, hcActions, zone)
                    CloudHealthSection(state, health, actions, onOpenPrivacy = { showPrivacy = true })
                }
            }
        }
    }
    if (showPrivacy) {
        HealthPrivacySheet(onDismiss = { showPrivacy = false }, wellbeingNote = DAILY_PRIVACY_SUMMARY)
    }
}

/**
 * Compact one-row quick entry strip for Medications, Trends, and Report directly below the date
 * bar so high-frequency destinations never hide behind the daily form.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JournalQuickStrip(
    state: DailyUiState,
    actions: DailyHealthActions,
    modifier: Modifier = Modifier,
) {
    val fixed = RunNoteTheme.fixed
    val entries = listOfNotNull(
        actions.onOpenMedications?.let {
            JournalEntry(
                key = "medications",
                title = "用药",
                status = state.doseCount?.let { count -> "这一天 $count 条服药记录" } ?: "服药记录",
                shortStatus = state.doseCount?.let { count -> "$count 条" } ?: "服药",
                tone = fixed.wellbeingWakeups,
                onOpen = it,
            )
        },
        actions.onOpenTrends?.let {
            JournalEntry("trends", "趋势", "近 7 / 14 / 30 天趋势", "7/14/30天", fixed.dataPrimary, it)
        },
        actions.onOpenReport?.let {
            JournalEntry("report", "总结", "阶段总结与 CSV 导出", "报告/CSV", fixed.wellbeingEnergy, it)
        },
    )
    if (entries.isEmpty()) return

    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale >= RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE
    if (stacked) {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            entries.forEach { entry ->
                QuickEntryTile(entry = entry, horizontalLayout = true, modifier = Modifier.fillMaxWidth())
            }
        }
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            entries.forEach { entry ->
                QuickEntryTile(entry = entry, horizontalLayout = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickEntryTile(
    entry: JournalEntry,
    horizontalLayout: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = RunNoteTheme.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val badgeBg = entry.tone.copy(alpha = if (isDark) 0.20f else 0.13f)
    Box(modifier = modifier.testTag("daily_${entry.key}_card")) {
        Surface(
            onClick = entry.onOpen,
            interactionSource = interactionSource,
            shape = RunNoteCardDefaults.shape,
            color = RunNoteCardDefaults.containerColor(),
            contentColor = scheme.onSurface,
            border = BorderStroke(RunNoteTheme.borders.hairline, scheme.outlineVariant),
            tonalElevation = RunNoteTheme.androidElevation.level0,
            shadowElevation = RunNoteTheme.androidElevation.level0,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                .runNotePressScale(interactionSource = interactionSource, pressedScale = 0.97f)
                .testTag("daily_open_${entry.key}")
                .semantics(mergeDescendants = true) {
                    contentDescription = "${entry.title}，${entry.status}"
                },
        ) {
            val glyphBox: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .size(RunNoteTheme.androidSpacing.space8)
                        .background(badgeBg, RunNoteTheme.androidShapes.small)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    JournalQuickGlyph(key = entry.key, tone = entry.tone)
                }
            }
            if (horizontalLayout) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = RunNoteTheme.androidSpacing.space3,
                        vertical = RunNoteTheme.androidSpacing.space3,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                ) {
                    glyphBox()
                    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.shortStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = RunNoteTheme.androidSpacing.space2,
                            vertical = RunNoteTheme.androidSpacing.space3,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    glyphBox()
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.shortStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun JournalQuickGlyph(key: String, tone: Color) {
    Canvas(modifier = Modifier.size(RunNoteTheme.androidSpacing.space4 + RunNoteTheme.borders.rule)) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.11f
        when (key) {
            "medications" -> {
                val pillH = h * 0.42f
                val top = (h - pillH) / 2f
                val r = CornerRadius(pillH / 2f, pillH / 2f)
                drawRoundRect(
                    color = tone.copy(alpha = 0.22f),
                    topLeft = Offset(w * 0.10f, top),
                    size = Size(w * 0.40f, pillH),
                    cornerRadius = r,
                )
                drawRoundRect(
                    color = tone,
                    topLeft = Offset(w * 0.10f, top),
                    size = Size(w * 0.80f, pillH),
                    cornerRadius = r,
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = tone,
                    start = Offset(w * 0.50f, top),
                    end = Offset(w * 0.50f, top + pillH),
                    strokeWidth = stroke,
                )
            }
            "trends" -> {
                val path = Path().apply {
                    moveTo(w * 0.12f, h * 0.76f)
                    lineTo(w * 0.38f, h * 0.48f)
                    lineTo(w * 0.62f, h * 0.60f)
                    lineTo(w * 0.88f, h * 0.24f)
                }
                drawPath(
                    path = path,
                    color = tone,
                    style = Stroke(width = stroke * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(color = tone, radius = stroke * 0.9f, center = Offset(w * 0.88f, h * 0.24f))
            }
            else -> {
                val r = CornerRadius(w * 0.14f, w * 0.14f)
                drawRoundRect(
                    color = tone,
                    topLeft = Offset(w * 0.18f, h * 0.12f),
                    size = Size(w * 0.64f, h * 0.76f),
                    cornerRadius = r,
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = tone,
                    start = Offset(w * 0.34f, h * 0.38f),
                    end = Offset(w * 0.66f, h * 0.38f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = tone,
                    start = Offset(w * 0.34f, h * 0.60f),
                    end = Offset(w * 0.56f, h * 0.60f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private class JournalEntry(
    val key: String,
    val title: String,
    val status: String,
    val shortStatus: String,
    val tone: Color,
    val onOpen: () -> Unit,
)

/** [this] for [date]: a summary of any other day reads as still loading. */
internal fun HealthUiState.forDay(date: LocalDate): HealthUiState =
    if (this is HealthUiState.Ready && this.date != date) {
        copy(date = date, rows = rows.mapValues { HealthRowState.Loading }, permissionsRevoked = false)
    } else {
        this
    }

fun dailyDateLabel(date: LocalDate, today: LocalDate): String = healthDateLabel(date, today)

/** A two-button confirmation in the app's dialog style (see the server switch dialog). */
@Composable
internal fun DailyConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    danger: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    tag: String,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface) },
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.testTag("${tag}_text"),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("${tag}_confirm")) {
                Text(
                    confirmLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (danger) fixed.error else scheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("${tag}_cancel")) {
                Text("取消", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            }
        },
        containerColor = scheme.surfaceContainerHigh,
        modifier = Modifier.testTag(tag),
    )
}
