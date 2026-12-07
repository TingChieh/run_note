package com.tingchieh.runnote.ui.profile

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.ui.components.RunNoteAvatar
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteButton
import com.tingchieh.runnote.ui.components.RunNoteButtonEmphasis
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteErrorState
import com.tingchieh.runnote.ui.components.RunNoteFilterChip
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteSectionHeader
import com.tingchieh.runnote.ui.components.RunNoteSkeleton
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.components.RunNoteTextField
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun ProfileRoute(
    section: ProfileSection,
    repository: CompanionRepository,
    serverUrl: String,
    sessionKey: String,
    viewModelStoreOwner: ViewModelStoreOwner,
    onProfileUpdated: (MobileUser) -> Unit,
    onPasswordChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: ProfileViewModel = viewModel(
        viewModelStoreOwner = viewModelStoreOwner,
        key = "profile_$sessionKey",
        factory = ProfileViewModel.factory(
            repository = repository,
            onProfileUpdated = onProfileUpdated,
            onPasswordChanged = onPasswordChanged,
        ),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    DisposableEffect(vm, section) {
        vm.clearTransientState(clearPasswordDraft = section == ProfileSection.PASSWORD)
        onDispose {
            vm.clearTransientState(clearPasswordDraft = true)
        }
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            when (val read = readAvatarUriCapped(context, uri, ProfileViewModel.MAX_AVATAR_BYTES)) {
                is AvatarReadResult.Success -> vm.uploadAvatar(read.bytes, read.mime)
                is AvatarReadResult.TooLarge -> vm.onAvatarPickError("图片不能超过 5 MiB")
                is AvatarReadResult.Failed -> vm.onAvatarPickError("无法读取所选图片，请重新选择")
            }
        }
    }

    ProfileScreen(
        section = section,
        state = state,
        serverUrl = serverUrl,
        onRetryLoad = vm::loadProfile,
        onDisplayNameChange = vm::onDisplayNameChange,
        onBioChange = vm::onBioChange,
        onTimezoneChange = vm::onTimezoneChange,
        onUseDeviceTimezone = vm::useDeviceTimezone,
        onSaveProfile = vm::saveProfile,
        onPickAvatar = {
            pickPhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        },
        onDeleteAvatar = vm::deleteAvatar,
        onUsernameChange = vm::onUsernameChange,
        onSaveUsername = vm::saveUsername,
        onCurrentPasswordChange = vm::onCurrentPasswordChange,
        onNewPasswordChange = vm::onNewPasswordChange,
        onConfirmPasswordChange = vm::onConfirmPasswordChange,
        onToggleCurrentPasswordVisibility = vm::toggleCurrentPasswordVisibility,
        onToggleNewPasswordVisibility = vm::toggleNewPasswordVisibility,
        onToggleConfirmPasswordVisibility = vm::toggleConfirmPasswordVisibility,
        onSavePassword = vm::savePassword,
        loadAvatarBytes = { url -> repository.getAvatarBytes(url) },
        modifier = modifier,
    )
}

private sealed interface AvatarReadResult {
    data class Success(val bytes: ByteArray, val mime: String) : AvatarReadResult
    data object TooLarge : AvatarReadResult
    data object Failed : AvatarReadResult
}

private suspend fun readAvatarUriCapped(
    context: Context,
    uri: Uri,
    maxBytes: Int,
): AvatarReadResult = withContext(Dispatchers.IO) {
    runCatching {
        val mime = context.contentResolver.getType(uri) ?: "image/png"
        val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching AvatarReadResult.Failed
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return@runCatching AvatarReadResult.TooLarge
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) AvatarReadResult.Failed else AvatarReadResult.Success(bytes, mime)
        }
    }.getOrElse { AvatarReadResult.Failed }
}

@Composable
fun ProfileScreen(
    section: ProfileSection,
    state: ProfileUiState,
    serverUrl: String,
    onRetryLoad: () -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onTimezoneChange: (String) -> Unit,
    onUseDeviceTimezone: () -> Unit,
    onSaveProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onDeleteAvatar: () -> Unit,
    onUsernameChange: (String) -> Unit,
    onSaveUsername: () -> Unit,
    onCurrentPasswordChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleCurrentPasswordVisibility: () -> Unit,
    onToggleNewPasswordVisibility: () -> Unit,
    onToggleConfirmPasswordVisibility: () -> Unit,
    onSavePassword: () -> Unit,
    modifier: Modifier = Modifier,
    preloadedAvatarBitmap: ImageBitmap? = null,
    loadAvatarBytes: (suspend (String) -> ByteArray?)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fixed = RunNoteTheme.fixed
    var showDeleteAvatarConfirm by remember { mutableStateOf(false) }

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
            .testTag("profile_screen_${section.routeSegment}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = RunNoteTheme.dimens.contentMaxWidthSingle),
            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space5),
        ) {
            when {
                state.isLoading && state.profile == null -> {
                    RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                        RunNoteSkeleton(
                            lineCount = 4,
                            delayMs = 0,
                            contentDescription = "正在加载个人资料",
                            modifier = Modifier.testTag("profile_loading"),
                        )
                    }
                }
                state.profile == null && state.loadError != null -> {
                    RunNoteErrorState(
                        title = "无法加载个人资料",
                        description = state.loadError,
                        actionLabel = "重试",
                        onAction = onRetryLoad,
                        modifier = Modifier.testTag("profile_load_error"),
                    )
                }
                else -> {
                    when (section) {
                        ProfileSection.BASIC -> BasicProfileSection(
                            state = state,
                            serverUrl = serverUrl,
                            preloadedAvatarBitmap = preloadedAvatarBitmap,
                            loadAvatarBytes = loadAvatarBytes,
                            onPickAvatar = onPickAvatar,
                            onRequestDeleteAvatar = { showDeleteAvatarConfirm = true },
                            onDisplayNameChange = onDisplayNameChange,
                            onBioChange = onBioChange,
                            onTimezoneChange = onTimezoneChange,
                            onUseDeviceTimezone = onUseDeviceTimezone,
                            onSaveProfile = onSaveProfile,
                        )
                        ProfileSection.USERNAME -> UsernameSection(
                            state = state,
                            onUsernameChange = onUsernameChange,
                            onSaveUsername = onSaveUsername,
                        )
                        ProfileSection.PASSWORD -> PasswordSection(
                            state = state,
                            onCurrentPasswordChange = onCurrentPasswordChange,
                            onNewPasswordChange = onNewPasswordChange,
                            onConfirmPasswordChange = onConfirmPasswordChange,
                            onToggleCurrentPasswordVisibility = onToggleCurrentPasswordVisibility,
                            onToggleNewPasswordVisibility = onToggleNewPasswordVisibility,
                            onToggleConfirmPasswordVisibility = onToggleConfirmPasswordVisibility,
                            onSavePassword = onSavePassword,
                        )
                    }
                }
            }
        }
    }

    if (showDeleteAvatarConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAvatarConfirm = false },
            title = {
                Text(
                    text = "移除头像？",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                )
            },
            text = {
                Text(
                    text = "移除后将改用姓名首字母显示头像。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAvatarConfirm = false
                        onDeleteAvatar()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("profile_delete_avatar_confirm"),
                ) {
                    Text(
                        text = "移除",
                        style = MaterialTheme.typography.labelLarge,
                        color = fixed.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAvatarConfirm = false },
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("profile_delete_avatar_cancel"),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasicProfileSection(
    state: ProfileUiState,
    serverUrl: String,
    preloadedAvatarBitmap: ImageBitmap?,
    loadAvatarBytes: (suspend (String) -> ByteArray?)?,
    onPickAvatar: () -> Unit,
    onRequestDeleteAvatar: () -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onTimezoneChange: (String) -> Unit,
    onUseDeviceTimezone: () -> Unit,
    onSaveProfile: () -> Unit,
) {
    val profile = state.profile ?: return
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current

    // Avatar card
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        RunNoteSectionHeader(title = "头像", compact = true)
        RunNoteCard(
            level = RunNoteSurfaceLevel.Low,
            modifier = Modifier.testTag("profile_avatar_section"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space4),
            ) {
                RunNoteAvatar(
                    displayName = profile.displayName,
                    username = profile.username,
                    avatarUrl = profile.avatarUrl,
                    serverUrl = serverUrl,
                    size = RunNoteTheme.dimens.fabSize,
                    preloadedBitmap = preloadedAvatarBitmap,
                    loadAvatarBytes = loadAvatarBytes,
                    modifier = Modifier.testTag("profile_avatar_preview"),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
                ) {
                    Text(
                        text = profile.displayName.ifBlank { profile.username },
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "支持 PNG、JPEG 或 WebP，不超过 5 MiB",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            if (!state.avatarError.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.avatarError,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("profile_avatar_error"),
                )
            } else if (!state.avatarSuccess.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.avatarSuccess,
                    tone = RunNoteBannerTone.Success,
                    modifier = Modifier.testTag("profile_avatar_success"),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
            ) {
                RunNoteButton(
                    text = if (state.isUpdatingAvatar) "正在处理…" else "更换头像",
                    onClick = onPickAvatar,
                    emphasis = RunNoteButtonEmphasis.Tonal,
                    enabled = !state.isUpdatingAvatar,
                    loading = state.isUpdatingAvatar,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                        .testTag("profile_pick_avatar"),
                )
                if (profile.avatarUrl != null) {
                    RunNoteButton(
                        text = "移除头像",
                        onClick = onRequestDeleteAvatar,
                        emphasis = RunNoteButtonEmphasis.Text,
                        danger = true,
                        enabled = !state.isUpdatingAvatar,
                        modifier = Modifier
                            .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                            .testTag("profile_delete_avatar"),
                    )
                }
            }
        }
    }

    // Basic info form
    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        RunNoteSectionHeader(title = "基本信息", compact = true)
        RunNoteCard(
            level = RunNoteSurfaceLevel.Low,
            modifier = Modifier.testTag("profile_basic_form"),
        ) {
            if (!state.profileError.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.profileError,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("profile_error_banner"),
                )
            } else if (!state.profileSuccess.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.profileSuccess,
                    tone = RunNoteBannerTone.Success,
                    modifier = Modifier.testTag("profile_success_banner"),
                )
            }

            RunNoteTextField(
                value = state.displayName,
                onValueChange = onDisplayNameChange,
                label = "显示名称",
                supportingText = "1–${ProfileViewModel.DISPLAY_NAME_MAX_LENGTH} 个字符",
                errorText = state.displayNameError,
                enabled = !state.isSavingProfile,
                imeAction = ImeAction.Next,
                modifier = Modifier.testTag("profile_display_name_input"),
            )

            val bioCodePointCount = state.bio.codePointCount(0, state.bio.length)
            RunNoteTextField(
                value = state.bio,
                onValueChange = onBioChange,
                label = "个人简介",
                supportingText = "$bioCodePointCount/${ProfileViewModel.BIO_MAX_LENGTH}",
                errorText = state.bioError,
                enabled = !state.isSavingProfile,
                singleLine = false,
                maxLines = 4,
                imeAction = ImeAction.Default,
                modifier = Modifier.testTag("profile_bio_input"),
            )

            RunNoteTextField(
                value = state.timezone,
                onValueChange = onTimezoneChange,
                label = "时区（IANA）",
                placeholder = "Asia/Shanghai",
                supportingText = "用于统计跑步日期与周/月汇总",
                errorText = state.timezoneError,
                enabled = !state.isSavingProfile,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
                onDone = onSaveProfile,
                modifier = Modifier.testTag("profile_timezone_input"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space1),
            ) {
                ProfileViewModel.COMMON_TIMEZONES.forEach { tz ->
                    RunNoteFilterChip(
                        label = tz,
                        selected = state.timezone.trim() == tz,
                        onClick = { onTimezoneChange(tz) },
                        enabled = !state.isSavingProfile,
                    )
                }
            }

            RunNoteButton(
                text = "使用本机时区",
                onClick = onUseDeviceTimezone,
                emphasis = RunNoteButtonEmphasis.Text,
                enabled = !state.isSavingProfile,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("profile_use_device_timezone"),
            )

            RunNoteButton(
                text = if (state.isSavingProfile) "正在保存…" else "保存资料",
                onClick = {
                    focusManager.clearFocus()
                    onSaveProfile()
                },
                emphasis = RunNoteButtonEmphasis.Filled,
                enabled = !state.isSavingProfile,
                loading = state.isSavingProfile,
                fullWidth = true,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("profile_save_button"),
            )
        }
    }
}

@Composable
private fun UsernameSection(
    state: ProfileUiState,
    onUsernameChange: (String) -> Unit,
    onSaveUsername: () -> Unit,
) {
    val profile = state.profile ?: return
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current

    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        RunNoteSectionHeader(title = "修改用户名", compact = true)
        RunNoteCard(level = RunNoteSurfaceLevel.Low) {
            Text(
                text = "当前用户名：@${profile.username}",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
                modifier = Modifier.testTag("profile_current_username"),
            )

            if (!state.usernameCooldownUntil.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = "用户名每 30 天可修改一次，下次可修改时间：${state.usernameCooldownUntil}",
                    tone = RunNoteBannerTone.Info,
                    modifier = Modifier.testTag("profile_username_cooldown"),
                )
            }

            if (!state.usernameServerError.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.usernameServerError,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("profile_username_error"),
                )
            } else if (!state.usernameSuccess.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.usernameSuccess,
                    tone = RunNoteBannerTone.Success,
                    modifier = Modifier.testTag("profile_username_success"),
                )
            }

            RunNoteTextField(
                value = state.usernameInput,
                onValueChange = onUsernameChange,
                label = "新用户名",
                supportingText = "3–30 位小写字母、数字或下划线；修改后 30 天内不可再次修改",
                errorText = state.usernameError,
                enabled = !state.isSavingUsername,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
                onDone = onSaveUsername,
                modifier = Modifier.testTag("profile_username_input"),
            )

            RunNoteButton(
                text = if (state.isSavingUsername) "正在更新…" else "保存用户名",
                onClick = {
                    focusManager.clearFocus()
                    onSaveUsername()
                },
                emphasis = RunNoteButtonEmphasis.Filled,
                enabled = !state.isSavingUsername,
                loading = state.isSavingUsername,
                fullWidth = true,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("profile_username_save"),
            )
        }
    }
}

@Composable
private fun PasswordSection(
    state: ProfileUiState,
    onCurrentPasswordChange: (String) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleCurrentPasswordVisibility: () -> Unit,
    onToggleNewPasswordVisibility: () -> Unit,
    onToggleConfirmPasswordVisibility: () -> Unit,
    onSavePassword: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val newPasswordFocus = remember { FocusRequester() }
    val confirmPasswordFocus = remember { FocusRequester() }

    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
        RunNoteSectionHeader(title = "修改密码", compact = true)
        RunNoteInlineBanner(
            message = "修改密码后，所有设备的登录状态将失效，需要使用新密码重新登录。",
            tone = RunNoteBannerTone.Info,
            modifier = Modifier.testTag("profile_password_notice"),
        )
        RunNoteCard(level = RunNoteSurfaceLevel.Low) {
            if (!state.passwordError.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.passwordError,
                    tone = RunNoteBannerTone.Error,
                    modifier = Modifier.testTag("profile_password_error"),
                )
            } else if (!state.passwordSuccess.isNullOrBlank()) {
                RunNoteInlineBanner(
                    message = state.passwordSuccess,
                    tone = RunNoteBannerTone.Success,
                    modifier = Modifier.testTag("profile_password_success"),
                )
            }

            PasswordField(
                value = state.currentPassword,
                onValueChange = onCurrentPasswordChange,
                label = "当前密码",
                supportingText = null,
                errorText = state.currentPasswordError,
                visible = state.currentPasswordVisible,
                onToggleVisible = onToggleCurrentPasswordVisibility,
                enabled = !state.isSavingPassword,
                imeAction = ImeAction.Next,
                onNext = { newPasswordFocus.requestFocus() },
                onDone = null,
                fieldTag = "profile_current_password_input",
                toggleTag = "profile_current_password_toggle",
                contentType = ContentType.Password,
                toggleShowDesc = "显示当前密码",
                toggleHideDesc = "隐藏当前密码",
            )

            PasswordField(
                value = state.newPassword,
                onValueChange = onNewPasswordChange,
                label = "新密码",
                supportingText = "12–128 个字符",
                errorText = state.newPasswordError,
                visible = state.newPasswordVisible,
                onToggleVisible = onToggleNewPasswordVisibility,
                enabled = !state.isSavingPassword,
                imeAction = ImeAction.Next,
                onNext = { confirmPasswordFocus.requestFocus() },
                onDone = null,
                fieldTag = "profile_new_password_input",
                toggleTag = "profile_new_password_toggle",
                contentType = ContentType.NewPassword,
                toggleShowDesc = "显示新密码",
                toggleHideDesc = "隐藏新密码",
                modifier = Modifier.focusRequester(newPasswordFocus),
            )

            PasswordField(
                value = state.confirmPassword,
                onValueChange = onConfirmPasswordChange,
                label = "确认新密码",
                supportingText = null,
                errorText = state.confirmPasswordError,
                visible = state.confirmPasswordVisible,
                onToggleVisible = onToggleConfirmPasswordVisibility,
                enabled = !state.isSavingPassword,
                imeAction = ImeAction.Done,
                onNext = null,
                onDone = onSavePassword,
                fieldTag = "profile_confirm_password_input",
                toggleTag = "profile_confirm_password_toggle",
                contentType = ContentType.NewPassword,
                toggleShowDesc = "显示确认新密码",
                toggleHideDesc = "隐藏确认新密码",
                modifier = Modifier.focusRequester(confirmPasswordFocus),
            )

            RunNoteButton(
                text = if (state.isSavingPassword) "正在修改…" else "更新密码",
                onClick = {
                    focusManager.clearFocus()
                    onSavePassword()
                },
                emphasis = RunNoteButtonEmphasis.Filled,
                enabled = !state.isSavingPassword,
                loading = state.isSavingPassword,
                fullWidth = true,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunNoteTheme.dimens.touchMin)
                    .testTag("profile_password_save"),
            )
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    supportingText: String?,
    errorText: String?,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    enabled: Boolean,
    imeAction: ImeAction,
    onNext: (() -> Unit)?,
    onDone: (() -> Unit)?,
    fieldTag: String,
    toggleTag: String,
    contentType: ContentType,
    toggleShowDesc: String,
    toggleHideDesc: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    RunNoteTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        supportingText = supportingText,
        errorText = errorText,
        enabled = enabled,
        singleLine = true,
        keyboardType = KeyboardType.Password,
        imeAction = imeAction,
        autoCorrectEnabled = false,
        contentType = contentType,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        onNext = onNext,
        onDone = onDone,
        trailingIcon = {
            TextButton(
                onClick = onToggleVisible,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = RunNoteTheme.androidSpacing.space2),
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = RunNoteTheme.dimens.touchMin,
                        minHeight = RunNoteTheme.dimens.touchMin,
                    )
                    .testTag(toggleTag)
                    .semantics {
                        contentDescription = if (visible) toggleHideDesc else toggleShowDesc
                    },
            ) {
                Text(
                    text = if (visible) "隐藏" else "显示",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
            }
        },
        modifier = modifier.testTag(fieldTag),
    )
}
