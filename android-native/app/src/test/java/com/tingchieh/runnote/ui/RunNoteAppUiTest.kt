package com.tingchieh.runnote.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.ui.screens.LoginScreen
import com.tingchieh.runnote.ui.screens.RestoringSessionScreen
import com.tingchieh.runnote.ui.screens.SignedInPlaceholderScreen
import com.tingchieh.runnote.ui.screens.formatSessionExpiry
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RunNoteAppUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loginScreenLightModeRendersDisabledStateAnd48dpTouchTargets() {
        var changeServerClicks = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                LoginScreen(
                    state = AuthUiState.Unauthenticated(serverUrl = "https://run.example.test"),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmit = {},
                    onChangeServer = { changeServerClicks++ },
                )
            }
        }

        composeRule.onNodeWithText("RunNote").assertIsDisplayed()
        composeRule.onNodeWithText("RUNNOTE · 账号登录").assertDoesNotExist()
        composeRule.onNodeWithText("RUNNOTE · BEARER AUTH").assertDoesNotExist()
        // The server is read-only here: it is changed (validated, checked, confirmed) in server settings.
        composeRule.onNodeWithTag("server_url_input").assertDoesNotExist()
        composeRule.onNodeWithTag("login_server_url").performScrollTo().assertIsDisplayed().assertTextContains("https://run.example.test")
        composeRule.onNodeWithTag("login_change_server")
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, changeServerClicks)
        composeRule.onNodeWithTag("email_input").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("password_input").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("password_visibility_toggle")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("显示密码")
        composeRule.onNodeWithTag("login_submit_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun loginScreenErrorStateDisplaysAssertiveBannerAndKeepsInputs() {
        var submitted = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                LoginScreen(
                    state = AuthUiState.Unauthenticated(
                        serverUrl = "https://run.example.test",
                        email = "runner@example.test",
                        password = "wrong-password-12345",
                        errorMessage = "邮箱或密码不正确",
                    ),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmit = { submitted = true },
                )
            }
        }

        composeRule.onNodeWithTag("login_error_banner")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText("邮箱或密码不正确").assertIsDisplayed()
        composeRule.onNodeWithTag("email_input").assertTextContains("runner@example.test")
        composeRule.onNodeWithTag("login_submit_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertTrue(submitted)
    }

    @Test
    fun loginScreenWarningStateDisplaysAssertiveWarningBannerInsteadOfSuccessNotice() {
        val warningText = "已在本机退出登录，但暂未确认服务器完成退出"
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                LoginScreen(
                    state = AuthUiState.Unauthenticated(
                        serverUrl = "https://run.example.test",
                        warningMessage = warningText,
                    ),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmit = {},
                )
            }
        }

        composeRule.onNodeWithTag("login_warning_banner")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText(warningText).assertIsDisplayed()
        composeRule.onNodeWithTag("login_notice_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("login_error_banner").assertDoesNotExist()
    }

    @Test
    fun loginScreenDarkModeSubmittingStateDisablesControls() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = true) {
                LoginScreen(
                    state = AuthUiState.Unauthenticated(
                        serverUrl = "https://run.example.test",
                        email = "runner@example.test",
                        password = "valid-password-12345",
                        passwordVisible = true,
                        isSubmitting = true,
                    ),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onTogglePasswordVisibility = {},
                    onSubmit = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("login_submit_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText("正在登录…").assertIsDisplayed()
        composeRule.onNodeWithTag("email_input").assertIsNotEnabled()
        composeRule.onNodeWithTag("password_input").assertIsNotEnabled()
        composeRule.onNodeWithTag("password_visibility_toggle").assertContentDescriptionEquals("隐藏密码")
    }

    @Test
    fun signedInPlaceholderScreenDarkModeShowsAccountAndActionsWith48dpTargets() {
        var refreshed = false
        var loggedOut = false
        val session = StoredAuthSession(
            serverUrl = "https://run.example.test",
            accessToken = "tok-a",
            accessExpiresAt = "2026-12-02T14:30:00Z",
            refreshToken = "tok-r",
            refreshExpiresAt = "2027-03-02T14:00:00Z",
            user = MobileUser(
                id = "11111111-1111-1111-1111-111111111111",
                email = "runner@example.test",
                username = "runner1",
                displayName = "测试跑者",
            ),
        )

        composeRule.setContent {
            RunNoteTheme(darkTheme = true) {
                SignedInPlaceholderScreen(
                    state = AuthUiState.Authenticated(
                        session = session,
                        statusMessage = "会话令牌已刷新",
                    ),
                    onRefreshSession = { refreshed = true },
                    onLogout = { loggedOut = true },
                )
            }
        }

        composeRule.onNodeWithText("测试跑者").assertIsDisplayed()
        composeRule.onNodeWithText("@runner1 · 已登录").assertIsDisplayed()
        composeRule.onNodeWithText("切片 1 占位页").assertDoesNotExist()
        composeRule.onNodeWithText("runner@example.test").assertIsDisplayed()
        composeRule.onNodeWithTag("placeholder_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("refresh_session_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("logout_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertTrue(refreshed)
        assertTrue(loggedOut)
    }

    @Test
    fun formatSessionExpiryConvertsUtcToLocalZonedTimeWithOffset() {
        assertEquals(
            "2026-12-02 22:30 +08:00",
            formatSessionExpiry("2026-12-02T14:30:00Z", ZoneId.of("Asia/Shanghai")),
        )
        assertEquals(
            "2026-12-02 14:30 +00:00",
            formatSessionExpiry("2026-12-02T14:30:00Z", ZoneId.of("UTC")),
        )
        assertEquals(
            "2026-12-02 20:30 +08:00",
            formatSessionExpiry("2026-12-02T14:30:00+02:00", ZoneId.of("Asia/Shanghai")),
        )
    }

    @Test
    fun restoringSessionErrorOffersRetryAndReturnToLogin() {
        var retried = false
        var cancelled = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                RestoringSessionScreen(
                    state = AuthUiState.Restoring(errorMessage = "无法连接服务器"),
                    onRetry = { retried = true },
                    onCancelToLogin = { cancelled = true },
                )
            }
        }

        composeRule.onNodeWithTag("restore_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_retry_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("restore_sign_out_button").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(retried)
        assertTrue(cancelled)
    }
}
