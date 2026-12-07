package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.BuildConfig
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptCardContainer
import com.tingchieh.runnote.ui.components.RunNoteBrandBar
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun AccountScreen(
    state: AuthUiState.Authenticated,
    onRefreshSession: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    lastSyncLabel: String? = null,
    onOpenHealth: (() -> Unit)? = null,
    recordingInProgress: Boolean = false,
    pendingUploadCount: Int? = null,
    onOpenServerSettings: (() -> Unit)? = null,
    scrollToTopTrigger: Int = 0,
) {
    val colors = RunNoteTheme.colors
    val user = state.session.user
    val title = user.displayName.ifBlank { user.username }
    val busy = state.isRefreshing || state.isLoggingOut
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .verticalScroll(scrollState)
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        RunNoteBrandBar(
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        )

        ReceiptCardContainer(
            title = title,
            meta = "@${user.username} · 已登录",
            modifier = Modifier
                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                .testTag("account_screen_card"),
        ) {
            if (!state.errorMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.errorMessage,
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("account_error_banner"),
                )
            } else if (!state.statusMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.statusMessage,
                    tone = StatusStripTone.Success,
                    modifier = Modifier.testTag("account_status_banner"),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                LedgerRow(label = "邮箱", value = user.email)
                LedgerRow(label = "时区", value = user.timezone)
                LedgerRow(label = "服务器", value = state.session.serverUrl)
                LedgerRow(
                    label = "会话有效期",
                    value = formatSessionExpiry(state.session.accessExpiresAt),
                )
                LedgerRow(label = "客户端版本", value = BuildConfig.VERSION_NAME)
                if (pendingUploadCount != null && pendingUploadCount > 0) {
                    LedgerRow(
                        label = "待上传记录",
                        value = "$pendingUploadCount 条（仅本机）",
                        modifier = Modifier.testTag("account_pending_uploads").semantics(mergeDescendants = true) {},
                    )
                }
                if (lastSyncLabel != null) {
                    LedgerRow(
                        label = "离线缓存同步",
                        value = lastSyncLabel,
                        modifier = Modifier.testTag("account_last_sync"),
                    )
                }
            }

            PerforatedDivider()

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3)) {
                if (onOpenHealth != null) {
                    RunNoteSecondaryButton(
                        text = "健康与身心",
                        onClick = onOpenHealth,
                        modifier = Modifier.testTag("account_open_health"),
                    )
                }
                if (onOpenServerSettings != null) {
                    RunNoteSecondaryButton(
                        text = "服务器设置",
                        onClick = onOpenServerSettings,
                        enabled = !busy,
                        modifier = Modifier.testTag("account_open_server_settings"),
                    )
                }
                RunNoteSecondaryButton(
                    text = if (state.isRefreshing) "正在刷新…" else "刷新会话",
                    onClick = onRefreshSession,
                    enabled = !busy,
                    modifier = Modifier.testTag("refresh_session_button"),
                )
                if (!recordingInProgress && pendingUploadCount != null && pendingUploadCount > 0) {
                    Text(
                        text = "退出后，未上传的记录仍只保存在本机；重新登录此账号会继续上传，其他账号看不到。",
                        style = RunNoteTheme.typography.label,
                        color = colors.textMuted,
                        modifier = Modifier.testTag("account_pending_uploads_note"),
                    )
                }
                if (recordingInProgress) {
                    Text(
                        text = "正在记录跑步，结束或放弃后才能退出登录。",
                        style = RunNoteTheme.typography.label,
                        color = colors.textMuted,
                        modifier = Modifier.testTag("account_logout_blocked"),
                    )
                }
                RunNoteSecondaryButton(
                    text = if (state.isLoggingOut) "正在退出…" else "退出登录",
                    onClick = onLogout,
                    enabled = !busy && !recordingInProgress,
                    danger = true,
                    modifier = Modifier.testTag("logout_button"),
                )
            }
        }
    }
}
