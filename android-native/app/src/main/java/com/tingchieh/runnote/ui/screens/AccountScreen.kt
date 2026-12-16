package com.tingchieh.runnote.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.tingchieh.runnote.BuildConfig
import com.tingchieh.runnote.R
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.ui.components.RunNoteAvatar
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteDisclosure
import com.tingchieh.runnote.ui.components.RunNoteDivider
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteListRow
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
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
    onOpenProfile: (() -> Unit)? = null,
    onOpenUsername: (() -> Unit)? = null,
    onOpenPassword: (() -> Unit)? = null,
    onOpenAppearance: (() -> Unit)? = null,
    appearanceSummary: String? = null,
    preloadedAvatarBitmap: ImageBitmap? = null,
    loadAvatarBytes: (suspend (String) -> ByteArray?)? = null,
    onOpenShoes: (() -> Unit)? = null,
    shoesSummary: String? = null,
    onOpenGoals: (() -> Unit)? = null,
    onOpenStrength: (() -> Unit)? = null,
    strengthSummary: String? = null,
    goalsSummary: String? = null,
    strengthSessionActive: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    val user = state.session.user
    val displayTitle = user.displayName.ifBlank { user.username }
    val busy = state.isRefreshing || state.isLoggingOut
    val scrollState = rememberScrollState()
    val reduceMotion = RunNoteTheme.reduceMotion
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }
    var diagnosticsExpanded by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (reduceMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surface)
            .verticalScroll(scrollState)
            .padding(
                start = RunNoteTheme.dimens.pageMarginCompact,
                top = RunNoteTheme.androidSpacing.space4,
                end = RunNoteTheme.dimens.pageMarginCompact,
                bottom = runNoteScrollBottomPadding(),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            AnimatedVisibility(
                visible = !state.errorMessage.isNullOrBlank(),
                enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
            ) {
                state.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
                    RunNoteInlineBanner(
                        message = message,
                        tone = RunNoteBannerTone.Error,
                        modifier = Modifier.testTag("account_error_banner"),
                    )
                }
            }
            AnimatedVisibility(
                visible = state.errorMessage.isNullOrBlank() && !state.statusMessage.isNullOrBlank(),
                enter = RunNoteMotionSpecs.expandVerticalEnter(reduceMotion),
                exit = RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion),
            ) {
                state.statusMessage?.takeIf { it.isNotBlank() }?.let { message ->
                    RunNoteInlineBanner(
                        message = message,
                        tone = RunNoteBannerTone.Success,
                        modifier = Modifier.testTag("account_status_banner"),
                    )
                }
            }

            // Profile header
            RunNoteCard(
                modifier = Modifier.testTag("account_screen_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
                ) {
                    RunNoteAvatar(
                        displayName = user.displayName,
                        username = user.username,
                        avatarUrl = user.avatarUrl,
                        serverUrl = state.session.serverUrl,
                        size = RunNoteTheme.dimens.fabSize,
                        preloadedBitmap = preloadedAvatarBitmap,
                        loadAvatarBytes = loadAvatarBytes,
                        modifier = Modifier.testTag("account_avatar"),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "@${user.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        Text(
                            text = user.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (onOpenProfile != null) {
                    RunNoteButton(
                        text = "编辑资料",
                        onClick = onOpenProfile,
                        emphasis = RunNoteButtonEmphasis.Tonal,
                        enabled = !busy,
                        fullWidth = true,
                        modifier = Modifier
                            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                            .testTag("account_edit_profile"),
                    )
                }
            }

            // Account section
            if (onOpenProfile != null || onOpenUsername != null || onOpenPassword != null) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(title = "账户", compact = true)
                    RunNoteCard(
                        contentPadding = PaddingValues(),
                    ) {
                        if (onOpenProfile != null) {
                            RunNoteListRow(
                                headline = "个人资料",
                                supportingText = "头像、显示名、简介与时区",
                                trailingContent = { TrailingChevron() },
                                onClick = if (!busy) onOpenProfile else null,
                                showDivider = onOpenUsername != null || onOpenPassword != null,
                                modifier = Modifier.testTag("account_open_profile"),
                            )
                        }
                        if (onOpenUsername != null) {
                            RunNoteListRow(
                                headline = "用户名",
                                supportingText = "@${user.username}",
                                trailingContent = { TrailingChevron() },
                                onClick = if (!busy) onOpenUsername else null,
                                showDivider = onOpenPassword != null,
                                modifier = Modifier.testTag("account_open_username"),
                            )
                        }
                        if (onOpenPassword != null) {
                            RunNoteListRow(
                                headline = "密码",
                                supportingText = "修改登录密码",
                                trailingContent = { TrailingChevron() },
                                onClick = if (!busy) onOpenPassword else null,
                                modifier = Modifier.testTag("account_open_password"),
                            )
                        }
                    }
                }
            }

            // Appearance section
            if (onOpenAppearance != null) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(title = "外观", compact = true)
                    RunNoteCard(
                        contentPadding = PaddingValues(),
                    ) {
                        RunNoteListRow(
                            headline = "主题与配色",
                            supportingText = appearanceSummary ?: "跟随系统",
                            trailingContent = { TrailingChevron() },
                            onClick = onOpenAppearance,
                            modifier = Modifier.testTag("account_open_appearance"),
                        )
                    }
                }
            }

            if (onOpenStrength != null) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(title = "训练", compact = true)
                    RunNoteCard(contentPadding = PaddingValues()) {
                        RunNoteListRow(
                            headline = "力量训练",
                            supportingText = strengthSummary,
                            trailingContent = { TrailingChevron() },
                            onClick = onOpenStrength,
                            itemModifier = Modifier.testTag("account_open_strength"),
                        )
                    }
                }
            }

            // Running section
            if (onOpenShoes != null || onOpenGoals != null) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(title = "跑步", compact = true)
                    RunNoteCard(
                        contentPadding = PaddingValues(),
                    ) {
                        Column {
                            if (onOpenShoes != null) {
                                RunNoteListRow(
                                    headline = "跑鞋",
                                    supportingText = shoesSummary,
                                    trailingContent = { TrailingChevron() },
                                    onClick = onOpenShoes,
                                    showDivider = onOpenGoals != null,
                                    itemModifier = Modifier.testTag("account_open_shoes"),
                                )
                            }
                            if (onOpenGoals != null) {
                                RunNoteListRow(
                                    headline = "周/月/年目标",
                                    supportingText = goalsSummary,
                                    trailingContent = { TrailingChevron() },
                                    onClick = onOpenGoals,
                                    itemModifier = Modifier.testTag("account_open_goals"),
                                )
                            }
                        }
                    }
                }
            }

            // Health entry (only when supported on this device/build)
            if (onOpenHealth != null) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(title = "健康", compact = true)
                    RunNoteCard(
                        contentPadding = PaddingValues(),
                    ) {
                        RunNoteListRow(
                            headline = "健康与身心",
                            supportingText = "查看今日健康与身心记录",
                            trailingContent = { TrailingChevron() },
                            onClick = onOpenHealth,
                            modifier = Modifier.testTag("account_open_health"),
                        )
                    }
                }
            }

            // Data & Sync section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "数据与同步", compact = true)
                RunNoteCard(
                    contentPadding = PaddingValues(),
                ) {
                    val hasPending = pendingUploadCount != null && pendingUploadCount > 0
                    val hasLastSync = lastSyncLabel != null
                    if (hasLastSync) {
                        RunNoteListRow(
                            headline = "离线缓存同步",
                            supportingText = lastSyncLabel,
                            showDivider = hasPending || onOpenServerSettings != null,
                            itemModifier = Modifier.testTag("account_last_sync"),
                        )
                    }
                    if (hasPending) {
                        RunNoteListRow(
                            headline = "待上传记录",
                            supportingText = "$pendingUploadCount 条（仅本机）",
                            showDivider = onOpenServerSettings != null,
                            itemModifier = Modifier.testTag("account_pending_uploads"),
                        )
                    }
                    if (onOpenServerSettings != null) {
                        RunNoteListRow(
                            headline = "服务器",
                            supportingText = state.session.serverUrl,
                            trailingContent = { TrailingChevron() },
                            onClick = if (!busy) onOpenServerSettings else null,
                            itemModifier = Modifier.testTag("account_open_server_settings"),
                        )
                    } else if (!hasLastSync && !hasPending) {
                        RunNoteListRow(
                            headline = "服务器",
                            supportingText = state.session.serverUrl,
                        )
                    }
                }
            }

            // About & Diagnostics section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                RunNoteSectionHeader(title = "关于", compact = true)
                RunNoteCard(
                    contentPadding = PaddingValues(),
                ) {
                    RunNoteListRow(
                        headline = "客户端版本",
                        trailingText = BuildConfig.VERSION_NAME,
                        showDivider = true,
                        modifier = Modifier.testTag("account_app_version"),
                    )
                    RunNoteListRow(
                        headline = "时区",
                        supportingText = user.timezone,
                        showDivider = true,
                        modifier = Modifier.testTag("account_timezone"),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = RunNoteTheme.androidSpacing.space2,
                                vertical = RunNoteTheme.androidSpacing.space1,
                            ),
                    ) {
                        RunNoteDisclosure(
                            title = "会话与诊断",
                            expanded = diagnosticsExpanded,
                            onToggle = { diagnosticsExpanded = !diagnosticsExpanded },
                            modifier = Modifier.testTag("account_diagnostics_toggle"),
                        ) {
                            Text(
                                text = "服务器：${state.session.serverUrl}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Text(
                                text = "会话有效期：${formatSessionExpiry(state.session.accessExpiresAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            RunNoteDivider()
                            RunNoteButton(
                                text = if (state.isRefreshing) "正在刷新…" else "刷新会话",
                                onClick = onRefreshSession,
                                emphasis = RunNoteButtonEmphasis.Outlined,
                                enabled = !busy,
                                loading = state.isRefreshing,
                                fullWidth = true,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                                    .testTag("refresh_session_button"),
                            )
                        }
                    }
                }
            }

            // Logout section
            Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                if (!recordingInProgress && pendingUploadCount != null && pendingUploadCount > 0) {
                    RunNoteInlineBanner(
                        message = "退出后，未上传的记录仍只保存在本机；重新登录此账号会继续上传，其他账号看不到。",
                        tone = RunNoteBannerTone.Info,
                        modifier = Modifier.testTag("account_pending_uploads_note"),
                    )
                }
                if (recordingInProgress) {
                    RunNoteInlineBanner(
                        message = "正在记录跑步，结束或放弃后才能退出登录。",
                        tone = RunNoteBannerTone.Warning,
                        modifier = Modifier.testTag("account_logout_blocked"),
                    )
                }
                RunNoteButton(
                    text = if (state.isLoggingOut) "正在退出…" else "退出登录",
                    onClick = { showLogoutConfirm = true },
                    emphasis = RunNoteButtonEmphasis.Outlined,
                    enabled = !busy && !recordingInProgress,
                    loading = state.isLoggingOut,
                    danger = true,
                    fullWidth = true,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("logout_button"),
                )
            }
        }
    }

    if (showLogoutConfirm) {
        val pendingText = if (pendingUploadCount != null && pendingUploadCount > 0) {
            "\n\n尚未上传的 $pendingUploadCount 条跑步记录会保留在本机，重新登录此账号后可继续上传。"
        } else {
            ""
        } + if (strengthSessionActive) "\n\n进行中的力量训练会保留在本机，重新登录此账号后可继续。" else ""
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = {
                Text(
                    text = "退出登录？",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                )
            },
            text = {
                Text(
                    text = "将清除本机的登录凭据和离线缓存。$pendingText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.testTag("logout_confirm_text"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        onLogout()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("logout_confirm_button"),
                ) {
                    Text(
                        text = "退出登录",
                        style = MaterialTheme.typography.labelLarge,
                        color = fixed.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLogoutConfirm = false },
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("logout_cancel_button"),
                ) {
                    Text(
                        text = "取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                    )
                }
            },
            containerColor = scheme.surfaceContainerHigh,
        )
    }
}

@Composable
private fun TrailingChevron() {
    Icon(
        painter = painterResource(id = R.drawable.ic_rn_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(RunNoteTheme.iconSizes.control),
    )
}
