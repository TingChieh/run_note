package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.server.ServerConfig
import com.tingchieh.runnote.server.ServerSource
import com.tingchieh.runnote.ui.appearance.AppearanceScreen
import com.tingchieh.runnote.ui.profile.ProfileScreen
import com.tingchieh.runnote.ui.profile.ProfileSection
import com.tingchieh.runnote.ui.profile.ProfileUiState
import com.tingchieh.runnote.ui.screens.AccountScreen
import com.tingchieh.runnote.ui.screens.LoginScreen
import com.tingchieh.runnote.ui.server.ServerSettingsScreen
import com.tingchieh.runnote.ui.server.ServerSettingsStep
import com.tingchieh.runnote.ui.server.ServerSettingsUiState
import com.tingchieh.runnote.ui.theme.AppearancePreference
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Synthetic-data screenshots for Slice 1 (Entry & Identity):
 * login, login error, server input/check/confirm, My hub, appearance API31/API30,
 * profile edit/avatar error, at 390dp light/dark and 320dp + 200% font scale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Slice1EntryIdentityScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File by lazy {
        File("build/outputs/compose-screenshots/slice1").apply { mkdirs() }
    }

    private fun capture(
        name: String,
        dark: Boolean,
        checkEdgeLuma: Boolean = true,
        animated: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        if (animated) {
            composeRule.mainClock.autoAdvance = false
        } else {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.setContent {
            RunNoteTheme(darkTheme = dark, useSystemColor = false) {
                content()
            }
        }
        if (animated) {
            composeRule.mainClock.advanceTimeByFrame()
        } else {
            composeRule.waitForIdle()
        }
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val root = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val width = root.width.coerceAtLeast(1)
            val height = root.height.coerceAtLeast(1)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                root.draw(Canvas(it))
            }
        }
        val shot = requireNotNull(bitmap)
        assertTrue(shot.width > 0 && shot.height > 0)
        if (checkEdgeLuma) {
            val pixel = shot.getPixel(4, 4)
            val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
            if (dark) {
                assertTrue("$name should be dark, luma=$luma", luma < 90)
            } else {
                assertTrue("$name should be light, luma=$luma", luma > 180)
            }
        }
        val outFile = File(outDir, "$name.png")
        FileOutputStream(outFile).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(outFile.length() > 0)
    }

    private val syntheticSession = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = "tok-synthetic",
        accessExpiresAt = "2026-12-07T14:30:00Z",
        refreshToken = "ref-synthetic",
        refreshExpiresAt = "2027-03-07T14:00:00Z",
        user = MobileUser(
            id = "99999999-9999-4999-8999-999999999999",
            email = "runner@example.test",
            username = "runner1",
            displayName = "合成跑者",
            timezone = "Asia/Shanghai",
        ),
    )

    private val syntheticProfile = UserProfile(
        id = "99999999-9999-4999-8999-999999999999",
        email = "runner@example.test",
        username = "runner1",
        displayName = "合成跑者",
        timezone = "Asia/Shanghai",
        bio = "每周四次轻松跑，周末长距离。",
        avatarUrl = null,
        createdAt = "2026-01-01T00:00:00Z",
    )

    private val officialConfig = ServerConfig("https://run.example.com", ServerSource.OFFICIAL)

    private fun loginContent(error: String? = null): @Composable () -> Unit = {
        LoginScreen(
            state = AuthUiState.Unauthenticated(
                serverUrl = "https://run.example.com",
                email = if (error != null) "runner@example.test" else "",
                password = if (error != null) "WrongPassword123!" else "",
                errorMessage = error,
            ),
            onEmailChange = {},
            onPasswordChange = {},
            onTogglePasswordVisibility = {},
            onSubmit = {},
            onChangeServer = {},
        )
    }

    private fun serverContent(state: ServerSettingsUiState): @Composable () -> Unit = {
        ServerSettingsScreen(
            state = state,
            onInputChange = {},
            onSave = {},
            onCancel = {},
            onRestoreOfficial = {},
            onRetryCheck = {},
            onSwitchWithoutCheck = {},
            onDismissStep = {},
            onConfirmSwitch = {},
            standalone = true,
        )
    }

    private fun myContent(): @Composable () -> Unit = {
        AccountScreen(
            state = AuthUiState.Authenticated(session = syntheticSession),
            onRefreshSession = {},
            onLogout = {},
            lastSyncLabel = "刚刚",
            pendingUploadCount = 1,
            onOpenServerSettings = {},
            onOpenProfile = {},
            onOpenUsername = {},
            onOpenPassword = {},
            onOpenAppearance = {},
            appearanceSummary = "跟随系统 · 系统取色",
        )
    }

    private fun appearanceContent(dynamicSupported: Boolean): @Composable () -> Unit = {
        AppearanceScreen(
            preference = AppearancePreference(themeMode = ThemeMode.SYSTEM, useSystemColor = true),
            onSelectThemeMode = {},
            onSetUseSystemColor = {},
            dynamicColorSupported = dynamicSupported,
        )
    }

    private fun profileContent(avatarError: String? = null): @Composable () -> Unit = {
        ProfileScreen(
            section = ProfileSection.BASIC,
            state = ProfileUiState(
                isLoading = false,
                profile = syntheticProfile,
                displayName = syntheticProfile.displayName,
                bio = syntheticProfile.bio,
                timezone = syntheticProfile.timezone,
                avatarError = avatarError,
            ),
            serverUrl = "https://run.example.com",
            onRetryLoad = {},
            onDisplayNameChange = {},
            onBioChange = {},
            onTimezoneChange = {},
            onUseDeviceTimezone = {},
            onSaveProfile = {},
            onPickAvatar = {},
            onDeleteAvatar = {},
            onUsernameChange = {},
            onSaveUsername = {},
            onCurrentPasswordChange = {},
            onNewPasswordChange = {},
            onConfirmPasswordChange = {},
            onToggleCurrentPasswordVisibility = {},
            onToggleNewPasswordVisibility = {},
            onToggleConfirmPasswordVisibility = {},
            onSavePassword = {},
        )
    }

    @Test fun login390Light() = capture("login_390_light", dark = false, content = loginContent())
    @Test fun login390Dark() = capture("login_390_dark", dark = true, content = loginContent())
    @Test fun loginError390Light() = capture("login_error_390_light", dark = false, content = loginContent("邮箱或密码不正确"))
    @Test fun loginError390Dark() = capture("login_error_390_dark", dark = true, content = loginContent("邮箱或密码不正确"))

    private fun serverInputState() = ServerSettingsUiState(
        current = officialConfig,
        officialUrl = officialConfig.url,
        input = "self.example.com",
        allowLoopbackHttp = true,
    )

    @Test fun serverInput390Light() = capture("server_input_390_light", dark = false, content = serverContent(serverInputState()))
    @Test fun serverInput390Dark() = capture("server_input_390_dark", dark = true, content = serverContent(serverInputState()))

    @Test
    fun serverCheck390Light() = capture(
        "server_check_390_light",
        dark = false,
        animated = true,
        content = serverContent(
            serverInputState().copy(
                input = "https://self.example.com",
                step = ServerSettingsStep.Checking("https://self.example.com"),
            ),
        ),
    )

    @Test
    fun serverCheck390Dark() = capture(
        "server_check_390_dark",
        dark = true,
        animated = true,
        content = serverContent(
            serverInputState().copy(
                input = "https://self.example.com",
                step = ServerSettingsStep.Checking("https://self.example.com"),
            ),
        ),
    )

    @Test
    fun serverConfirm390Light() = capture(
        "server_confirm_390_light",
        dark = false,
        checkEdgeLuma = false,
        content = serverContent(
            serverInputState().copy(
                input = "https://self.example.com",
                step = ServerSettingsStep.Confirming("https://self.example.com", healthChecked = true),
            ),
        ),
    )

    @Test
    fun serverConfirm390Dark() = capture(
        "server_confirm_390_dark",
        dark = true,
        checkEdgeLuma = false,
        content = serverContent(
            serverInputState().copy(
                input = "https://self.example.com",
                step = ServerSettingsStep.Confirming("https://self.example.com", healthChecked = true),
            ),
        ),
    )

    @Test fun myHub390Light() = capture("my_390_light", dark = false, content = myContent())
    @Test fun myHub390Dark() = capture("my_390_dark", dark = true, content = myContent())

    @Test fun appearanceApi31390Light() = capture("appearance_api31_390_light", dark = false, content = appearanceContent(dynamicSupported = true))
    @Test fun appearanceApi31390Dark() = capture("appearance_api31_390_dark", dark = true, content = appearanceContent(dynamicSupported = true))
    @Test fun appearanceApi30390Light() = capture("appearance_api30_390_light", dark = false, content = appearanceContent(dynamicSupported = false))
    @Test fun appearanceApi30390Dark() = capture("appearance_api30_390_dark", dark = true, content = appearanceContent(dynamicSupported = false))

    @Test fun profileEdit390Light() = capture("profile_edit_390_light", dark = false, content = profileContent())
    @Test fun profileEdit390Dark() = capture("profile_edit_390_dark", dark = true, content = profileContent())
    @Test fun profileAvatarError390Light() = capture("profile_avatar_error_390_light", dark = false, content = profileContent("图片不能超过 5 MiB"))
    @Test fun profileAvatarError390Dark() = capture("profile_avatar_error_390_dark", dark = true, content = profileContent("图片不能超过 5 MiB"))

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun login320Fs2Light() = capture("login_320_fs2_light", dark = false, content = loginContent("邮箱或密码不正确"))

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun serverInput320Fs2Light() = capture("server_input_320_fs2_light", dark = false, content = serverContent(serverInputState()))

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun my320Fs2Light() = capture("my_320_fs2_light", dark = false, content = myContent())

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun appearanceApi31320Fs2Light() = capture("appearance_api31_320_fs2_light", dark = false, content = appearanceContent(dynamicSupported = true))

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun profileEdit320Fs2Light() = capture("profile_edit_320_fs2_light", dark = false, content = profileContent("图片不能超过 5 MiB"))
}
