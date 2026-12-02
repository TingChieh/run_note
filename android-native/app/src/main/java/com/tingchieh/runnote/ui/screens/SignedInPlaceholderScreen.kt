package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptCardContainer
import com.tingchieh.runnote.ui.components.RunNoteBrandBar
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun SignedInPlaceholderScreen(
    state: AuthUiState.Authenticated,
    onRefreshSession: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RunNoteTheme.colors
    val user = state.session.user
    val title = user.displayName.ifBlank { user.username }
    val busy = state.isRefreshing || state.isLoggingOut

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = RunNoteTheme.layout.appPageMarginPhone,
                vertical = RunNoteTheme.spacing.space6,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space6),
    ) {
        RunNoteBrandBar(
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        )

        ReceiptCardContainer(
            title = title,
            meta = "@${user.username} · SIGNED IN",
            modifier = Modifier
                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                .testTag("signed_in_placeholder"),
        ) {
            if (!state.errorMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.errorMessage,
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("placeholder_error_banner"),
                )
            } else if (!state.statusMessage.isNullOrBlank()) {
                RunNoteStatusStrip(
                    message = state.statusMessage,
                    tone = StatusStripTone.Success,
                    modifier = Modifier.testTag("placeholder_status_banner"),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space2)) {
                LedgerRow(label = "邮箱", value = user.email)
                LedgerRow(label = "服务器", value = state.session.serverUrl)
                LedgerRow(
                    label = "令牌到期",
                    value = formatCompactIso(state.session.accessExpiresAt),
                )
            }

            PerforatedDivider()

            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3)) {
                RunNoteSecondaryButton(
                    text = if (state.isRefreshing) "正在刷新…" else "刷新会话",
                    onClick = onRefreshSession,
                    enabled = !busy,
                    modifier = Modifier.testTag("refresh_session_button"),
                )
                RunNoteSecondaryButton(
                    text = if (state.isLoggingOut) "正在退出…" else "退出登录",
                    onClick = onLogout,
                    enabled = !busy,
                    danger = true,
                    modifier = Modifier.testTag("logout_button"),
                )
            }

            Text(
                text = "切片 1 占位页",
                style = RunNoteTheme.typography.caption,
                color = colors.textMuted,
            )
        }
    }
}

private fun formatCompactIso(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.length >= 19) {
        return trimmed.substring(0, 19).replace('T', ' ')
    }
    return trimmed
}
