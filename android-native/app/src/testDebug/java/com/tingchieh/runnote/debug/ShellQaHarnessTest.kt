package com.tingchieh.runnote.debug

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h720dp-xxhdpi")
class ShellQaHarnessTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun harnessSupportsInShellTextInputBottomClearanceAndPushedBackStack() {
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ShellQaHarnessRoot(reduceMotion = true)
            }
        }

        composeRule.onNodeWithTag("qa_ime_root").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("qa_tab_ime").assertIsSelected()

        // Focus & type inside in-shell OutlinedTextField
        composeRule.onNodeWithTag("qa_ime_input").performClick()
        composeRule.onNodeWithTag("qa_ime_input").performTextInput("b3-ime")
        composeRule.onNodeWithText("6").assertIsDisplayed()

        // Compact StartRun sits in the top bar, so the scrolled bottom action only has to clear the
        // bottom navigation (nothing floats over idle content).
        val topBarBounds = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        val startRunBounds = composeRule.onNodeWithTag("nav_record").getBoundsInRoot()
        assertTrue(
            "Expected Compact StartRun ($startRunBounds) inside the top bar ($topBarBounds)",
            startRunBounds.top >= topBarBounds.top && startRunBounds.bottom <= topBarBounds.bottom,
        )
        val bottomNavBounds = composeRule.onNodeWithTag("companion_bottom_nav").getBoundsInRoot()
        repeat(2) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        val bottomActionBounds = composeRule.onNodeWithTag("qa_bottom_action_button").getBoundsInRoot()
        assertTrue(
            "Expected scrolled harness bottom action (${bottomActionBounds.bottom}) above bottom nav (${bottomNavBounds.top})",
            bottomActionBounds.bottom <= bottomNavBounds.top,
        )

        // Push detail route and pop via system back
        composeRule.onNodeWithTag("qa_push_detail_button").performScrollTo()
        composeRule.onNodeWithTag("qa_push_detail_button").performClick()
        composeRule.onNodeWithTag("qa_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qa_detail_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("qa_ime_root").assertIsDisplayed()
        composeRule.onNodeWithTag("qa_tab_ime").assertIsSelected()
    }
}
