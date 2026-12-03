package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.ReceiptCardContainer
import com.tingchieh.runnote.ui.components.RunNoteBrandBar
import com.tingchieh.runnote.ui.components.RunNotePrimaryButton
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.components.RunNoteStatusStrip
import com.tingchieh.runnote.ui.components.StatusStripTone
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun RestoringSessionScreen(
    state: AuthUiState.Restoring,
    onRetry: () -> Unit,
    onCancelToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onContinueOffline: () -> Unit = {},
) {
    val colors = RunNoteTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
            title = "会话检查",
            meta = "RUNNOTE · 会话恢复",
            modifier = Modifier
                .widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth)
                .testTag("restoring_session_screen"),
        ) {
            if (state.errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = RunNoteTheme.spacing.space4)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = colors.brandPrimary,
                    )
                    Text(
                        text = "正在恢复登录状态…",
                        style = RunNoteTheme.typography.body,
                        color = colors.textDefault,
                    )
                }
            } else {
                RunNoteStatusStrip(
                    message = state.errorMessage,
                    tone = StatusStripTone.Error,
                    modifier = Modifier.testTag("restore_error_banner"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space3)) {
                    RunNotePrimaryButton(
                        text = "重试",
                        onClick = onRetry,
                        modifier = Modifier.testTag("restore_retry_button"),
                    )
                    if (state.canContinueOffline) {
                        RunNoteSecondaryButton(
                            text = "离线查看本机缓存",
                            onClick = onContinueOffline,
                            modifier = Modifier.testTag("restore_continue_offline"),
                        )
                    }
                    RunNoteSecondaryButton(
                        text = "返回登录",
                        onClick = onCancelToLogin,
                        modifier = Modifier.testTag("restore_sign_out_button"),
                    )
                }
            }
        }
    }
}
