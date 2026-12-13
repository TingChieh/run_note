package com.tingchieh.runnote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.theme.RunNoteTheme

@Composable
fun RestoringSessionScreen(
    state: AuthUiState.Restoring,
    onRetry: () -> Unit,
    onCancelToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onContinueOffline: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = RunNoteTheme.dimens.pageMarginCompact,
                vertical = RunNoteTheme.androidSpacing.space6,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle)
                .testTag("restoring_session_screen"),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            RunNoteBrandRow()
            if (state.errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                        strokeWidth = RunNoteTheme.borders.rule,
                        color = scheme.primary,
                    )
                    Text(
                        text = "正在恢复登录状态…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurface,
                    )
                }
            } else {
                RunNoteInlineBanner(
                    message = state.errorMessage,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("restore_error_banner"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    RunNoteButton(
                        text = "重试",
                        onClick = onRetry,
                        fullWidth = true,
                        modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("restore_retry_button"),
                    )
                    if (state.canContinueOffline) {
                        RunNoteButton(
                            text = "离线查看本机缓存",
                            onClick = onContinueOffline,
                            emphasis = RunNoteButtonEmphasis.Outlined,
                            fullWidth = true,
                            modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("restore_continue_offline"),
                        )
                    }
                    RunNoteButton(
                        text = "返回登录",
                        onClick = onCancelToLogin,
                        emphasis = RunNoteButtonEmphasis.Text,
                        fullWidth = true,
                        modifier = Modifier.defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin).testTag("restore_sign_out_button"),
                    )
                }
            }
        }
    }
}
