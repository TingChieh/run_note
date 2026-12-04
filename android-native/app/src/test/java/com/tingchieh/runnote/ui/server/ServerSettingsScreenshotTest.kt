package com.tingchieh.runnote.ui.server

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.server.ServerConfig
import com.tingchieh.runnote.server.ServerSource
import com.tingchieh.runnote.ui.screens.LoginScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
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
 * Synthetic-data screenshots of server settings for docs/109 (build/outputs/compose-screenshots;
 * copied to docs/assets/2026-12-05-self-hosted-server-url by hand when the screen changes).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ServerSettingsScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String, dark: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent { RunNoteTheme(darkTheme = dark) { content() } }
        composeRule.waitForIdle()
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val root = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            bitmap = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                .also { root.draw(Canvas(it)) }
        }
        val shot = requireNotNull(bitmap)
        val pixel = shot.getPixel(4, 4)
        val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
        if (dark) assertTrue("$name should be dark, luma=$luma", luma < 90) else assertTrue("$name should be light, luma=$luma", luma > 180)
        val out = File("build/outputs/compose-screenshots").apply { mkdirs() }.resolve("$name.png")
        FileOutputStream(out).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 0)
    }

    private fun settings(state: ServerSettingsUiState): @Composable () -> Unit = {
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

    private val official = ServerConfig(OFFICIAL, ServerSource.OFFICIAL)

    @Test
    fun officialLight() = capture(
        "settings-official-light",
        false,
        settings(ServerSettingsUiState(current = official, officialUrl = OFFICIAL, input = "")),
    )

    @Test
    fun invalidUrlLight() = capture(
        "settings-invalid-url-light",
        false,
        settings(
            ServerSettingsUiState(
                current = official,
                officialUrl = OFFICIAL,
                input = "http://runnote.home.example",
                inputError = "必须使用 HTTPS；HTTP 仅限本机或模拟器调试地址",
            ),
        ),
    )

    @Test
    fun checkFailedDark() = capture(
        "settings-check-failed-dark",
        true,
        settings(
            ServerSettingsUiState(
                current = official,
                officialUrl = OFFICIAL,
                input = "https://runnote.home.example",
                step = ServerSettingsStep.CheckFailed(
                    target = "https://runnote.home.example",
                    message = "无法验证服务器证书。请使用受信任的证书（如 Let's Encrypt）；自签名证书需要其 CA 证书已在系统证书库中受信任",
                ),
            ),
        ),
    )

    @Test
    fun customHttpDark() = capture(
        "settings-custom-http-dark",
        true,
        settings(
            ServerSettingsUiState(
                current = ServerConfig("http://10.0.2.2:8000", ServerSource.CUSTOM),
                officialUrl = OFFICIAL,
                input = "http://10.0.2.2:8000",
            ),
        ),
    )

    /** Wider windows (tablet / desktop-class): the card keeps its max width, centred. Robolectric only. */
    @Test
    @Config(qualifiers = "w768dp-h1024dp-xhdpi")
    fun checkFailedLight768() = capture(
        "settings-check-failed-light-768",
        false,
        settings(
            ServerSettingsUiState(
                current = official,
                officialUrl = OFFICIAL,
                input = "https://runnote.home.example",
                step = ServerSettingsStep.CheckFailed(
                    target = "https://runnote.home.example",
                    message = "连接服务器超时",
                ),
            ),
        ),
    )

    @Test
    @Config(qualifiers = "w1440dp-h900dp-mdpi")
    fun customHttpDark1440() = capture(
        "settings-custom-http-dark-1440",
        true,
        settings(
            ServerSettingsUiState(
                current = ServerConfig("http://10.0.2.2:8000", ServerSource.CUSTOM),
                officialUrl = OFFICIAL,
                input = "http://10.0.2.2:8000",
            ),
        ),
    )

    @Test
    fun loginServerRowLight() = capture("login-server-row-light", false) {
        LoginScreen(
            state = AuthUiState.Unauthenticated(serverUrl = "https://runnote.home.example"),
            onEmailChange = {},
            onPasswordChange = {},
            onTogglePasswordVisibility = {},
            onSubmit = {},
            onChangeServer = {},
        )
    }

    private companion object {
        const val OFFICIAL = "https://run.example.com"
    }
}
