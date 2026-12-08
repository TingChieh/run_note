package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.testing.shoe
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.goals.GoalsScreen
import com.tingchieh.runnote.ui.goals.GoalsUiState
import com.tingchieh.runnote.ui.goals.goalsSummaryText
import com.tingchieh.runnote.ui.screens.AccountScreen
import com.tingchieh.runnote.ui.shoes.ShoeDetailScreen
import com.tingchieh.runnote.ui.shoes.ShoeDetailState
import com.tingchieh.runnote.ui.shoes.ShoeEditContent
import com.tingchieh.runnote.ui.shoes.ShoeEditorState
import com.tingchieh.runnote.ui.shoes.ShoeForm
import com.tingchieh.runnote.ui.shoes.ShoeLists
import com.tingchieh.runnote.ui.shoes.ShoesScreen
import com.tingchieh.runnote.ui.shoes.ShoesUiState
import com.tingchieh.runnote.ui.shoes.shoesSummaryText
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

/**
 * Synthetic-data renders for Slice 7 (目标/跑鞋), written to `build/outputs/compose-screenshots/slice7/`
 * for review. Robolectric software renders without the shell's bars: not device screenshots and not
 * checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class Slice7GearScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/slice7").apply { mkdirs() }

    private fun render(dark: Boolean, fontScale: Float, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RunNoteTheme(darkTheme = dark, reduceMotion = true) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        content()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun save(name: String) {
        var bitmap: Bitmap? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            root.draw(canvas)
            ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }?.window?.let { window ->
                val dialog = window.decorView
                val attributes = window.attributes
                if (attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                    canvas.drawColor(Color.argb((attributes.dimAmount * 255).toInt(), 0, 0, 0))
                }
                canvas.translate((root.width - dialog.width) / 2f, (root.height - dialog.height) / 2f)
                dialog.draw(canvas)
            }
            bitmap = image
        }
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private val filled = RunningGoalsData(week = 30.0, month = 120.0, year = 1500.0)
    private val lists = ShoeLists(
        active = listOf(
            shoe(1, name = "日常训练鞋", reminder = ShoeReminder.DUE, totalM = 812_300.0, activityCount = 42),
            shoe(
                2,
                name = "节奏跑鞋",
                reminder = ShoeReminder.NEAR,
                totalM = 742_000.0,
                remainingM = 58_000.0,
                activityCount = 37,
            ),
            shoe(3, name = "长距离缓震鞋", totalM = 186_400.0),
        ),
        retired = listOf(shoe(4, name = "旧跑鞋", retiredOn = "2026-05-01", totalM = 903_100.0)),
    )

    private fun goals(
        name: String,
        state: GoalsUiState,
        dark: Boolean = false,
        fontScale: Float = 1f,
    ) {
        render(dark, fontScale) { GoalsScreen(state, { _, _ -> }, {}, {}) }
        save(name)
    }

    @Test
    fun goalsEmpty() = goals("goals_empty_light", GoalsUiState(goals = Loadable.Content(RunningGoalsData())))

    @Test
    fun goalsFilledLight() = goals("goals_filled_light", GoalsUiState(goals = Loadable.Content(filled)))

    @Test
    fun goalsFilledDark() = goals("goals_filled_dark", GoalsUiState(goals = Loadable.Content(filled)), dark = true)

    @Test
    fun goalsError() = goals("goals_error_light", GoalsUiState(goals = Loadable.Error("无法连接服务器，请检查网络后重试")))

    @Test
    fun goalsDoubleFont() = goals(
        "goals_filled_200",
        GoalsUiState(
            goals = Loadable.Content(filled),
            drafts = mapOf(GoalPeriod.WEEK to "0"),
            inputErrors = mapOf(GoalPeriod.WEEK to "请输入大于 0、不超过 100000 的公里数，最多一位小数"),
        ),
        fontScale = 2f,
    )

    private fun shoes(name: String, dark: Boolean = false, fontScale: Float = 1f) {
        render(dark, fontScale) { ShoesScreen(ShoesUiState(lists = Loadable.Content(lists)), {}, {}, {}) }
        save(name)
    }

    @Test
    fun shoesLight() = shoes("shoes_list_light")

    @Test
    fun shoesDark() = shoes("shoes_list_dark", dark = true)

    @Test
    fun shoesDoubleFont() = shoes("shoes_list_200", fontScale = 2f)

    private fun detail(name: String, dark: Boolean = false, fontScale: Float = 1f) {
        render(dark, fontScale) {
            ShoeDetailScreen(
                ShoeDetailState(lists.active[1].id, Loadable.Content(lists.active[1])),
                {}, {}, {}, {},
            )
        }
        save(name)
    }

    @Test
    fun detailLight() = detail("shoe_detail_light")

    @Test
    fun detailDark() = detail("shoe_detail_dark", dark = true)

    @Test
    fun detailDoubleFont() = detail("shoe_detail_200", fontScale = 2f)

    private fun deleteDialog(name: String, activityCount: Int, dark: Boolean = false, fontScale: Float = 1f) {
        val target = lists.active[0].copy(activityCount = activityCount)
        // A dialog is its own window and follows the system font scale, not a composition override.
        RuntimeEnvironment.setFontScale(fontScale)
        render(dark, fontScale = 1f) {
            ShoeDetailScreen(ShoeDetailState(target.id, Loadable.Content(target)), {}, {}, {}, {})
        }
        compose.onNodeWithTag("shoe_detail_delete").performScrollTo().performClick()
        compose.waitForIdle()
        save(name)
    }

    @Test
    fun deleteConfirmLight() = deleteDialog("shoe_delete_confirm_light", activityCount = 0)

    @Test
    fun deleteBlockedDark() = deleteDialog("shoe_delete_in_use_dark", activityCount = 42, dark = true)

    @Test
    fun deleteBlockedDoubleFont() = deleteDialog("shoe_delete_in_use_200", activityCount = 42, fontScale = 2f)

    private fun edit(name: String, dark: Boolean = false, fontScale: Float = 1f, errors: Boolean = false) {
        val form = if (errors) ShoeForm(replacementKm = "0") else ShoeForm.from(lists.active[0])
        render(dark, fontScale) {
            ShoeEditContent(
                ShoeEditorState(
                    shoeId = if (errors) null else lists.active[0].id,
                    form = form,
                    original = ShoeForm(),
                    errors = if (errors) form.validate() else emptyMap(),
                ),
                {}, {}, {},
            )
        }
        save(name)
    }

    @Test
    fun editLight() = edit("shoe_edit_light")

    @Test
    fun editInvalidDark() = edit("shoe_edit_invalid_dark", dark = true, errors = true)

    @Test
    fun editDoubleFont() = edit("shoe_edit_200", fontScale = 2f)

    private fun account(name: String, dark: Boolean = false, fontScale: Float = 1f) {
        render(dark, fontScale) {
            AccountScreen(
                state = AuthUiState.Authenticated(session = session()),
                onRefreshSession = {},
                onLogout = {},
                onOpenProfile = {},
                onOpenAppearance = {},
                onOpenHealth = {},
                onOpenServerSettings = {},
                onOpenShoes = {},
                shoesSummary = shoesSummaryText(Loadable.Content(lists)),
                onOpenGoals = {},
                goalsSummary = goalsSummaryText(Loadable.Content(filled)),
            )
        }
        compose.onNodeWithTag("account_open_goals").performScrollTo()
        compose.waitForIdle()
        save(name)
    }

    @Test
    fun accountLight() = account("account_rows_light")

    @Test
    fun accountDark() = account("account_rows_dark", dark = true)

    @Test
    fun accountDoubleFont() = account("account_rows_200", fontScale = 2f)
}
