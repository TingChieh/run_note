package com.tingchieh.runnote.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.UserProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class ProfileSection(val routeSegment: String, val title: String) {
    BASIC("basic", "个人资料"),
    USERNAME("username", "用户名"),
    PASSWORD("password", "修改密码"),
}

data class ProfileUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val profile: UserProfile? = null,
    val displayName: String = "",
    val bio: String = "",
    val timezone: String = "",
    val displayNameError: String? = null,
    val bioError: String? = null,
    val timezoneError: String? = null,
    val isSavingProfile: Boolean = false,
    val profileSuccess: String? = null,
    val profileError: String? = null,
    val isUpdatingAvatar: Boolean = false,
    val avatarSuccess: String? = null,
    val avatarError: String? = null,
    val usernameInput: String = "",
    val usernameError: String? = null,
    val isSavingUsername: Boolean = false,
    val usernameSuccess: String? = null,
    val usernameServerError: String? = null,
    val usernameCooldownUntil: String? = null,
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val currentPasswordVisible: Boolean = false,
    val newPasswordVisible: Boolean = false,
    val confirmPasswordVisible: Boolean = false,
    val currentPasswordError: String? = null,
    val newPasswordError: String? = null,
    val confirmPasswordError: String? = null,
    val isSavingPassword: Boolean = false,
    val passwordSuccess: String? = null,
    val passwordError: String? = null,
) {
    val hasBasicChanges: Boolean
        get() {
            val current = profile ?: return false
            return displayName.trim() != current.displayName ||
                bio != current.bio ||
                timezone.trim() != current.timezone
        }

    val hasUsernameChanges: Boolean
        get() {
            val current = profile ?: return false
            return usernameInput.trim() != current.username
        }
}

class ProfileViewModel(
    private val repository: CompanionRepository,
    private val onProfileUpdated: (MobileUser) -> Unit = {},
    private val onPasswordChanged: () -> Unit = {},
    private val clock: () -> Instant = Instant::now,
    private val displayZone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var loadSeq: Long = 0L
    private var basicMutationSeq: Long = 0L
    private var avatarMutationSeq: Long = 0L
    private var usernameMutationSeq: Long = 0L

    init {
        loadProfile()
    }

    fun loadProfile() {
        loadJob?.cancel()
        val seq = ++loadSeq
        _uiState.update { it.copy(isLoading = true, loadError = null) }
        loadJob = viewModelScope.launch {
            try {
                val profile = repository.getProfile()
                if (seq != loadSeq) return@launch
                applyLoadedProfile(profile)
            } catch (ex: CompanionApiException) {
                if (seq != loadSeq) return@launch
                _uiState.update { it.copy(isLoading = false, loadError = ex.message) }
            }
        }
    }

    /**
     * Clears transient status banners and unsaved password text when entering/leaving a profile
     * subpage while preserving unsaved basic-profile and username drafts.
     */
    fun clearTransientState(clearPasswordDraft: Boolean = true) {
        _uiState.update { state ->
            state.copy(
                profileSuccess = null,
                profileError = null,
                avatarSuccess = null,
                avatarError = null,
                usernameSuccess = null,
                usernameServerError = null,
                passwordSuccess = null,
                passwordError = null,
                currentPasswordError = if (clearPasswordDraft) null else state.currentPasswordError,
                newPasswordError = if (clearPasswordDraft) null else state.newPasswordError,
                confirmPasswordError = if (clearPasswordDraft) null else state.confirmPasswordError,
                currentPassword = if (clearPasswordDraft) "" else state.currentPassword,
                newPassword = if (clearPasswordDraft) "" else state.newPassword,
                confirmPassword = if (clearPasswordDraft) "" else state.confirmPassword,
                currentPasswordVisible = if (clearPasswordDraft) false else state.currentPasswordVisible,
                newPasswordVisible = if (clearPasswordDraft) false else state.newPasswordVisible,
                confirmPasswordVisible = if (clearPasswordDraft) false else state.confirmPasswordVisible,
            )
        }
    }

    private fun applyLoadedProfile(profile: UserProfile) {
        val cooldown = computeCooldownLabel(profile.usernameChangedAt)
        _uiState.update {
            it.copy(
                isLoading = false,
                loadError = null,
                profile = profile,
                displayName = profile.displayName,
                bio = profile.bio,
                timezone = profile.timezone,
                usernameInput = profile.username,
                usernameCooldownUntil = cooldown,
            )
        }
    }

    fun onDisplayNameChange(value: String) {
        _uiState.update {
            it.copy(
                displayName = value,
                displayNameError = null,
                profileError = null,
                profileSuccess = null,
            )
        }
    }

    fun onBioChange(value: String) {
        _uiState.update {
            it.copy(
                bio = value,
                bioError = null,
                profileError = null,
                profileSuccess = null,
            )
        }
    }

    fun onTimezoneChange(value: String) {
        _uiState.update {
            it.copy(
                timezone = value,
                timezoneError = null,
                profileError = null,
                profileSuccess = null,
            )
        }
    }

    /**
     * Applies the device's system timezone only when it is a valid IANA zone key accepted by the
     * backend. Fixed-offset IDs (such as `+08:00` or `GMT+08:00`) are rejected with an inline
     * error without overwriting the current valid timezone value.
     */
    fun useDeviceTimezone(deviceZone: ZoneId = displayZone()) {
        val id = deviceZone.id.trim()
        if (isValidIanaTimezone(id)) {
            onTimezoneChange(id)
        } else {
            _uiState.update {
                it.copy(
                    timezoneError = "当前设备时区（$id）不是标准 IANA 时区，请手动选择或输入（例如 Asia/Shanghai）",
                    profileError = null,
                    profileSuccess = null,
                )
            }
        }
    }

    fun saveProfile() {
        val state = _uiState.value
        val current = state.profile ?: return
        if (state.isSavingProfile) return

        val trimmedName = state.displayName.trim()
        val bio = state.bio
        val trimmedTz = state.timezone.trim()

        val nameLen = trimmedName.codePointCount(0, trimmedName.length)
        val bioLen = bio.codePointCount(0, bio.length)

        val nameErr = when {
            nameLen == 0 || nameLen > DISPLAY_NAME_MAX_LENGTH ->
                "显示名称需为 1–$DISPLAY_NAME_MAX_LENGTH 个字符"
            else -> null
        }
        val bioErr = if (bioLen > BIO_MAX_LENGTH) {
            "个人简介不能超过 $BIO_MAX_LENGTH 个字符"
        } else {
            null
        }
        val tzErr = if (trimmedTz.isEmpty() || trimmedTz.length > TIMEZONE_MAX_LENGTH || !isValidIanaTimezone(trimmedTz)) {
            "请输入有效的 IANA 时区，例如 Asia/Shanghai"
        } else {
            null
        }

        if (nameErr != null || bioErr != null || tzErr != null) {
            _uiState.update {
                it.copy(
                    displayNameError = nameErr,
                    bioError = bioErr,
                    timezoneError = tzErr,
                    profileError = null,
                    profileSuccess = null,
                )
            }
            return
        }

        val namePatch = trimmedName.takeIf { it != current.displayName }
        val bioPatch = bio.takeIf { it != current.bio }
        val tzPatch = trimmedTz.takeIf { it != current.timezone }
        if (namePatch == null && bioPatch == null && tzPatch == null) {
            _uiState.update {
                it.copy(
                    displayName = trimmedName,
                    timezone = trimmedTz,
                    profileError = null,
                    profileSuccess = "未做任何修改",
                )
            }
            return
        }

        val avatarSeqAtStart = avatarMutationSeq
        val usernameSeqAtStart = usernameMutationSeq
        _uiState.update {
            it.copy(
                isSavingProfile = true,
                displayNameError = null,
                bioError = null,
                timezoneError = null,
                profileError = null,
                profileSuccess = null,
            )
        }
        viewModelScope.launch {
            try {
                val updated = repository.updateProfile(
                    displayName = namePatch,
                    bio = bioPatch,
                    timezone = tzPatch,
                )
                var mergedProfile: UserProfile? = null
                _uiState.update { latest ->
                    basicMutationSeq++
                    val latestProfile = latest.profile
                    val merged = updated.copy(
                        avatarUrl = if (avatarMutationSeq != avatarSeqAtStart && latestProfile != null) {
                            latestProfile.avatarUrl
                        } else {
                            updated.avatarUrl
                        },
                        username = if (usernameMutationSeq != usernameSeqAtStart && latestProfile != null) {
                            latestProfile.username
                        } else {
                            updated.username
                        },
                        usernameChangedAt = if (usernameMutationSeq != usernameSeqAtStart && latestProfile != null) {
                            latestProfile.usernameChangedAt
                        } else {
                            updated.usernameChangedAt
                        },
                    )
                    mergedProfile = merged
                    latest.copy(
                        isSavingProfile = false,
                        profile = merged,
                        displayName = merged.displayName,
                        bio = merged.bio,
                        timezone = merged.timezone,
                        profileSuccess = "个人资料已保存",
                        profileError = null,
                    )
                }
                mergedProfile?.let { onProfileUpdated(it.toMobileUser()) }
            } catch (ex: CompanionApiException) {
                _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        profileError = ex.message,
                        profileSuccess = null,
                    )
                }
            }
        }
    }

    fun uploadAvatar(bytes: ByteArray, mime: String) {
        val state = _uiState.value
        val fallbackProfile = state.profile ?: return
        if (state.isUpdatingAvatar) return

        if (bytes.isEmpty()) {
            _uiState.update { it.copy(avatarError = "无法读取所选图片，请重新选择", avatarSuccess = null) }
            return
        }
        if (bytes.size > MAX_AVATAR_BYTES) {
            _uiState.update { it.copy(avatarError = "图片不能超过 5 MiB", avatarSuccess = null) }
            return
        }

        _uiState.update {
            it.copy(isUpdatingAvatar = true, avatarError = null, avatarSuccess = null)
        }
        viewModelScope.launch {
            try {
                val avatar = repository.uploadAvatar(bytes, mime)
                var mergedProfile: UserProfile? = null
                _uiState.update { latest ->
                    avatarMutationSeq++
                    val merged = (latest.profile ?: fallbackProfile).copy(avatarUrl = avatar.avatarUrl)
                    mergedProfile = merged
                    latest.copy(
                        isUpdatingAvatar = false,
                        profile = merged,
                        avatarSuccess = "头像已更新",
                        avatarError = null,
                    )
                }
                mergedProfile?.let { onProfileUpdated(it.toMobileUser()) }
            } catch (ex: CompanionApiException) {
                _uiState.update {
                    it.copy(
                        isUpdatingAvatar = false,
                        avatarError = ex.message,
                        avatarSuccess = null,
                    )
                }
            }
        }
    }

    fun onAvatarPickError(message: String) {
        _uiState.update { it.copy(avatarError = message, avatarSuccess = null) }
    }

    fun deleteAvatar() {
        val state = _uiState.value
        val fallbackProfile = state.profile ?: return
        if (state.isUpdatingAvatar || fallbackProfile.avatarUrl == null) return

        _uiState.update {
            it.copy(isUpdatingAvatar = true, avatarError = null, avatarSuccess = null)
        }
        viewModelScope.launch {
            try {
                val avatar = repository.deleteAvatar()
                var mergedProfile: UserProfile? = null
                _uiState.update { latest ->
                    avatarMutationSeq++
                    val merged = (latest.profile ?: fallbackProfile).copy(avatarUrl = avatar.avatarUrl)
                    mergedProfile = merged
                    latest.copy(
                        isUpdatingAvatar = false,
                        profile = merged,
                        avatarSuccess = "头像已移除",
                        avatarError = null,
                    )
                }
                mergedProfile?.let { onProfileUpdated(it.toMobileUser()) }
            } catch (ex: CompanionApiException) {
                _uiState.update {
                    it.copy(
                        isUpdatingAvatar = false,
                        avatarError = ex.message,
                        avatarSuccess = null,
                    )
                }
            }
        }
    }

    fun onUsernameChange(value: String) {
        _uiState.update {
            it.copy(
                usernameInput = value,
                usernameError = null,
                usernameServerError = null,
                usernameSuccess = null,
            )
        }
    }

    fun saveUsername() {
        val state = _uiState.value
        val current = state.profile ?: return
        if (state.isSavingUsername) return

        val trimmed = state.usernameInput.trim()
        if (trimmed == current.username) {
            _uiState.update {
                it.copy(
                    usernameInput = trimmed,
                    usernameError = null,
                    usernameServerError = null,
                    usernameSuccess = "新用户名与当前用户名相同",
                )
            }
            return
        }
        if (!USERNAME_PATTERN.matches(trimmed)) {
            _uiState.update {
                it.copy(
                    usernameError = "用户名需为 3–30 位小写字母、数字或下划线",
                    usernameServerError = null,
                    usernameSuccess = null,
                )
            }
            return
        }

        val basicSeqAtStart = basicMutationSeq
        val avatarSeqAtStart = avatarMutationSeq
        _uiState.update {
            it.copy(
                isSavingUsername = true,
                usernameError = null,
                usernameServerError = null,
                usernameSuccess = null,
            )
        }
        viewModelScope.launch {
            try {
                val updated = repository.changeUsername(trimmed)
                val cooldown = computeCooldownLabel(updated.usernameChangedAt)
                var mergedProfile: UserProfile? = null
                _uiState.update { latest ->
                    usernameMutationSeq++
                    val latestProfile = latest.profile
                    val merged = updated.copy(
                        displayName = if (basicMutationSeq != basicSeqAtStart && latestProfile != null) {
                            latestProfile.displayName
                        } else {
                            updated.displayName
                        },
                        bio = if (basicMutationSeq != basicSeqAtStart && latestProfile != null) {
                            latestProfile.bio
                        } else {
                            updated.bio
                        },
                        timezone = if (basicMutationSeq != basicSeqAtStart && latestProfile != null) {
                            latestProfile.timezone
                        } else {
                            updated.timezone
                        },
                        avatarUrl = if (avatarMutationSeq != avatarSeqAtStart && latestProfile != null) {
                            latestProfile.avatarUrl
                        } else {
                            updated.avatarUrl
                        },
                    )
                    mergedProfile = merged
                    latest.copy(
                        isSavingUsername = false,
                        profile = merged,
                        usernameInput = merged.username,
                        usernameCooldownUntil = cooldown,
                        usernameSuccess = "用户名已更新",
                        usernameServerError = null,
                    )
                }
                mergedProfile?.let { onProfileUpdated(it.toMobileUser()) }
            } catch (ex: CompanionApiException) {
                _uiState.update {
                    it.copy(
                        isSavingUsername = false,
                        usernameServerError = ex.message,
                        usernameSuccess = null,
                    )
                }
            }
        }
    }

    fun onCurrentPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                currentPassword = value,
                currentPasswordError = null,
                passwordError = null,
                passwordSuccess = null,
            )
        }
    }

    fun onNewPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                newPassword = value,
                newPasswordError = null,
                confirmPasswordError = null,
                passwordError = null,
                passwordSuccess = null,
            )
        }
    }

    fun onConfirmPasswordChange(value: String) {
        _uiState.update {
            it.copy(
                confirmPassword = value,
                confirmPasswordError = null,
                passwordError = null,
                passwordSuccess = null,
            )
        }
    }

    fun toggleCurrentPasswordVisibility() {
        _uiState.update { it.copy(currentPasswordVisible = !it.currentPasswordVisible) }
    }

    fun toggleNewPasswordVisibility() {
        _uiState.update { it.copy(newPasswordVisible = !it.newPasswordVisible) }
    }

    fun toggleConfirmPasswordVisibility() {
        _uiState.update { it.copy(confirmPasswordVisible = !it.confirmPasswordVisible) }
    }

    fun savePassword() {
        val state = _uiState.value
        if (state.isSavingPassword) return

        val currentLen = state.currentPassword.codePointCount(0, state.currentPassword.length)
        val newLen = state.newPassword.codePointCount(0, state.newPassword.length)
        val minLen = MobileAuthRepository.PASSWORD_MIN_LENGTH
        val maxLen = MobileAuthRepository.PASSWORD_MAX_LENGTH

        val curErr = if (currentLen !in minLen..maxLen) {
            "当前密码长度需为 $minLen–$maxLen 个字符"
        } else {
            null
        }
        val newErr = when {
            newLen !in minLen..maxLen -> "新密码长度需为 $minLen–$maxLen 个字符"
            state.newPassword == state.currentPassword && curErr == null -> "新密码不能与当前密码相同"
            else -> null
        }
        val confirmErr = if (state.confirmPassword != state.newPassword) {
            "两次输入的新密码不一致"
        } else {
            null
        }

        if (curErr != null || newErr != null || confirmErr != null) {
            _uiState.update {
                it.copy(
                    currentPasswordError = curErr,
                    newPasswordError = newErr,
                    confirmPasswordError = confirmErr,
                    passwordError = null,
                    passwordSuccess = null,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSavingPassword = true,
                currentPasswordError = null,
                newPasswordError = null,
                confirmPasswordError = null,
                passwordError = null,
                passwordSuccess = null,
            )
        }
        viewModelScope.launch {
            try {
                repository.changePassword(state.currentPassword, state.newPassword)
                _uiState.update {
                    it.copy(
                        isSavingPassword = false,
                        currentPassword = "",
                        newPassword = "",
                        confirmPassword = "",
                        passwordSuccess = "密码已修改",
                        passwordError = null,
                    )
                }
                onPasswordChanged()
            } catch (ex: CompanionApiException.Unauthorized) {
                val message = if (ex.code == "INVALID_CREDENTIALS") "当前密码不正确" else ex.message
                _uiState.update {
                    it.copy(
                        isSavingPassword = false,
                        passwordError = message,
                        passwordSuccess = null,
                    )
                }
            } catch (ex: CompanionApiException) {
                _uiState.update {
                    it.copy(
                        isSavingPassword = false,
                        passwordError = ex.message,
                        passwordSuccess = null,
                    )
                }
            }
        }
    }

    private fun computeCooldownLabel(usernameChangedAt: String?): String? {
        if (usernameChangedAt.isNullOrBlank()) return null
        val changedInstant = runCatching { OffsetDateTime.parse(usernameChangedAt).toInstant() }
            .getOrNull() ?: return null
        val availableAt = changedInstant.plus(USERNAME_COOLDOWN_DAYS, ChronoUnit.DAYS)
        if (!availableAt.isAfter(clock())) return null
        return COOLDOWN_FORMATTER.format(availableAt.atZone(displayZone()))
    }

    companion object {
        const val DISPLAY_NAME_MAX_LENGTH = 80
        const val BIO_MAX_LENGTH = 500
        const val TIMEZONE_MAX_LENGTH = 64
        const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
        private const val USERNAME_COOLDOWN_DAYS = 30L
        private val USERNAME_PATTERN = Regex("^[a-z0-9_]{3,30}$")
        private val COOLDOWN_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        val COMMON_TIMEZONES = listOf(
            "Asia/Shanghai",
            "Asia/Tokyo",
            "UTC",
            "America/Los_Angeles",
            "Europe/London",
        )

        fun isValidIanaTimezone(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.length > TIMEZONE_MAX_LENGTH) return false
            return trimmed in ZoneId.getAvailableZoneIds()
        }

        fun factory(
            repository: CompanionRepository,
            onProfileUpdated: (MobileUser) -> Unit = {},
            onPasswordChanged: () -> Unit = {},
            clock: () -> Instant = Instant::now,
            displayZone: () -> ZoneId = ZoneId::systemDefault,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProfileViewModel(
                    repository = repository,
                    onProfileUpdated = onProfileUpdated,
                    onPasswordChanged = onPasswordChanged,
                    clock = clock,
                    displayZone = displayZone,
                ) as T
        }
    }
}
