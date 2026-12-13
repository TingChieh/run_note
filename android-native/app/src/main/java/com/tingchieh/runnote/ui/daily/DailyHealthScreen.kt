package com.tingchieh.runnote.ui.daily

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.tingchieh.runnote.R
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.health.HEALTH_PRIVACY_LINE
import com.tingchieh.runnote.ui.health.HealthContent
import com.tingchieh.runnote.ui.health.HealthContentActions
import com.tingchieh.runnote.ui.health.HealthDateBar
import com.tingchieh.runnote.ui.health.HealthPrivacyLine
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
        val sectionSpacing = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space6)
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
            HealthPrivacyLine(
                text = "$HEALTH_PRIVACY_LINE；身心记录仅你可见",
                onInfo = { showPrivacy = true },
                tag = "daily_privacy",
                modifier = column,
            )
            val sleepHint = (health as? HealthUiState.Ready)?.rows?.get(HealthMetric.SLEEP)
                ?.let { (it as? HealthRowState.Value)?.reading as? HealthReading.Sleep }
            if (expanded) {
                Row(
                    modifier = column,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.layout.gridGutterMedium),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = sectionSpacing) {
                        HealthConnectSection(health, actions, zone)
                        CloudHealthSection(state, health, actions)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = sectionSpacing) {
                        WellbeingSection(state, sleepHint, actions)
                        JournalEntryRows(state, actions)
                    }
                }
            } else {
                // Without Health Connect on this device the section is only a notice; the check-in leads.
                val healthLeads = health != HealthUiState.Unsupported
                Column(modifier = column, verticalArrangement = sectionSpacing) {
                    if (healthLeads) HealthConnectSection(health, actions, zone)
                    WellbeingSection(state, sleepHint, actions)
                    JournalEntryRows(state, actions)
                    if (!healthLeads) HealthConnectSection(health, actions, zone)
                    CloudHealthSection(state, health, actions)
                }
            }
        }
    }
    if (showPrivacy) {
        HealthPrivacySheet(onDismiss = { showPrivacy = false }, wellbeingNote = DAILY_PRIVACY_SUMMARY)
    }
}

@Composable
private fun HealthConnectSection(health: HealthUiState, actions: DailyHealthActions, zone: ZoneId) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("daily_hc_card"),
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
    ) {
        RunNoteSectionHeader(title = "本机 Health Connect")
        HealthContent(
            state = health,
            actions = HealthContentActions(
                actions.onRequestHealthPermissions,
                actions.onManageHealthPermissions,
                actions.onInstallHealthProvider,
                actions.onRetryHealth,
            ),
            zone = zone,
            keyTagPrefix = "daily_hc",
        )
    }
}

/** The medications, trends and report screens, each only where the shell offers it. */
@Composable
private fun JournalEntryRows(state: DailyUiState, actions: DailyHealthActions) {
    val entries = listOfNotNull(
        actions.onOpenMedications?.let {
            JournalEntry(
                key = "medications",
                title = "用药",
                status = state.doseCount?.let { count -> "这一天 $count 条服药记录" } ?: "服药记录 · 药物 · 库存",
                onOpen = it,
            )
        },
        actions.onOpenTrends?.let { JournalEntry("trends", "趋势", "近 7 / 14 / 30 天 · 身心与睡眠 · 副作用", it) },
        actions.onOpenReport?.let { JournalEntry("report", "总结", "阶段总结 · 对比上一段 · 导出 CSV", it) },
    )
    if (entries.isEmpty()) return
    RunNoteCard(level = RunNoteSurfaceLevel.Low, contentPadding = PaddingValues()) {
        entries.forEachIndexed { index, entry ->
            RunNoteListRow(
                headline = entry.title,
                supportingText = entry.status,
                onClick = entry.onOpen,
                trailingContent = {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_rn_chevron_right),
                        contentDescription = null,
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                    )
                },
                showDivider = index < entries.lastIndex,
                modifier = Modifier.testTag("daily_${entry.key}_card"),
                itemModifier = Modifier.testTag("daily_open_${entry.key}"),
            )
        }
    }
}

private class JournalEntry(val key: String, val title: String, val status: String, val onOpen: () -> Unit)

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
    val colors = RunNoteTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = RunNoteTheme.typography.cardTitle) },
        text = { Text(text, style = RunNoteTheme.typography.body, modifier = Modifier.testTag("${tag}_text")) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("${tag}_confirm")) {
                Text(
                    confirmLabel,
                    style = RunNoteTheme.typography.labelSemibold,
                    color = if (danger) colors.statusError else colors.brandPrimary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("${tag}_cancel")) {
                Text("取消", style = RunNoteTheme.typography.labelSemibold, color = colors.textDefault)
            }
        },
        containerColor = colors.surfacePaper,
        modifier = Modifier.testTag(tag),
    )
}
