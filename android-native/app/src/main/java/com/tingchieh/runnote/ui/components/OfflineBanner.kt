package com.tingchieh.runnote.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tingchieh.runnote.ui.companion.SyncUiState
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatSyncTime(epochMs: Long?, zone: ZoneId = ZoneId.systemDefault()): String =
    if (epochMs == null) {
        "尚未完成同步"
    } else {
        DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US).format(Instant.ofEpochMilli(epochMs).atZone(zone))
    }

/** Shown only when what is on screen may be out of date. */
@Composable
fun OfflineSyncBanner(
    state: SyncUiState,
    servingCache: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offline = state.isOffline || servingCache
    val error = state.errorMessage
    val reduceMotion = RunNoteTheme.reduceMotion
    val lastSync = formatSyncTime(state.lastSuccessAtMs)
    AnimatedVisibility(
        visible = offline || error != null,
        enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
        exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(RunNoteTheme.colors.surfaceBackground)
                .padding(
                    horizontal = RunNoteTheme.layout.appPageMarginPhone,
                    vertical = RunNoteTheme.spacing.space2,
                )
                .testTag("sync_banner"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2),
        ) {
            RunNoteStatusStrip(
                message = if (offline) {
                    "离线模式 · 显示本机缓存（上次同步：$lastSync）"
                } else {
                    "同步失败：$error（上次同步：$lastSync）"
                },
                tone = if (offline) StatusStripTone.Warning else StatusStripTone.Error,
            )
            RunNoteSecondaryButton(
                text = if (state.isSyncing) "正在同步…" else "重新同步",
                onClick = onRetry,
                enabled = !state.isSyncing,
                modifier = Modifier.testTag("sync_retry"),
            )
        }
    }
}
