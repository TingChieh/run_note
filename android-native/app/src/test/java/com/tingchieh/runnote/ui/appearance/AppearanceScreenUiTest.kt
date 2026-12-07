package com.tingchieh.runnote.ui.appearance

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.theme.AppearancePreference
import com.tingchieh.runnote.ui.theme.InMemoryAppearanceStore
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.ThemeMode
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AppearanceScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun api31ShowsSystemColorSwitchDefaultOnAndAppliesChangesImmediately() {
        val store = InMemoryAppearanceStore()
        var observedDark = false
        var observedPrimary: Color? = null
        var observedFixedDataPrimary: Color? = null
        val blueDynamicLight = ScreenshotBaselineSupport.loadDynamicFixtureScheme("blue", darkTheme = false)
        val blueDynamicDark = ScreenshotBaselineSupport.loadDynamicFixtureScheme("blue", darkTheme = true)

        composeRule.setContent {
            val pref by store.preference.collectAsStateWithLifecycle()
            val dark = pref.resolveDarkTheme(systemDarkTheme = false)
            RunNoteTheme(
                darkTheme = dark,
                useSystemColor = pref.useSystemColor,
                sdkInt = 31,
                dynamicColorSchemeProvider = { isDark -> if (isDark) blueDynamicDark else blueDynamicLight },
            ) {
                observedDark = RunNoteTheme.isDark
                observedPrimary = MaterialTheme.colorScheme.primary
                observedFixedDataPrimary = RunNoteTheme.fixed.dataPrimary
                AppearanceRoute(store = store, sdkInt = 31)
            }
        }

        // Default: SYSTEM (resolves light here) + useSystemColor = true -> blue dynamic primary
        assertFalse(observedDark)
        assertEquals(blueDynamicLight.primary, observedPrimary)
        val fixedLightDataPrimary = observedFixedDataPrimary
        // Single TalkBack focus stop: exactly one toggleable Switch node containing headline + state.
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNodeWithTag("appearance_system_color_switch")
            .assertIsDisplayed()
            .assertIsOn()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        composeRule.onAllNodesWithText("使用系统取色").assertCountEquals(1)
        composeRule.onNodeWithTag("appearance_system_color_unavailable").assertDoesNotExist()

        // Toggle system color OFF -> immediately falls back to brand scheme, fixed color stays fixed
        composeRule.onNodeWithTag("appearance_system_color_switch").performClick()
        composeRule.waitForIdle()
        assertFalse(store.preference.value.useSystemColor)
        composeRule.onNodeWithTag("appearance_system_color_switch").assertIsOff()
        assertEquals(RunNoteBrandScheme.Light.primary, observedPrimary)
        assertEquals(fixedLightDataPrimary, observedFixedDataPrimary)

        // Switch theme mode to DARK -> immediately updates RunNoteTheme.isDark
        composeRule.onNodeWithTag("appearance_mode_dark").performClick()
        composeRule.waitForIdle()
        assertEquals(ThemeMode.DARK, store.preference.value.themeMode)
        assertTrue(observedDark)
        assertEquals(RunNoteBrandScheme.Dark.primary, observedPrimary)

        // Switch theme mode to LIGHT -> immediately returns to light
        composeRule.onNodeWithTag("appearance_mode_light").performClick()
        composeRule.waitForIdle()
        assertEquals(ThemeMode.LIGHT, store.preference.value.themeMode)
        assertFalse(observedDark)

        // Turn system color back ON -> dynamic primary returns while fixed color stays untouched
        composeRule.onNodeWithTag("appearance_system_color_switch").performClick()
        composeRule.waitForIdle()
        assertTrue(store.preference.value.useSystemColor)
        assertNotEquals(RunNoteBrandScheme.Light.primary, observedPrimary)
        assertEquals(blueDynamicLight.primary, observedPrimary)
        assertEquals(fixedLightDataPrimary, observedFixedDataPrimary)
    }

    @Test
    fun api30HidesSystemColorSwitchAndShowsExplanation() {
        val store = InMemoryAppearanceStore(AppearancePreference(themeMode = ThemeMode.SYSTEM, useSystemColor = true))
        var observedPrimary: Color? = null
        val blueDynamicLight = ScreenshotBaselineSupport.loadDynamicFixtureScheme("blue", darkTheme = false)

        composeRule.setContent {
            val pref by store.preference.collectAsStateWithLifecycle()
            RunNoteTheme(
                darkTheme = pref.resolveDarkTheme(systemDarkTheme = false),
                useSystemColor = pref.useSystemColor,
                sdkInt = 30,
                dynamicColorSchemeProvider = { blueDynamicLight },
            ) {
                observedPrimary = MaterialTheme.colorScheme.primary
                AppearanceRoute(store = store, sdkInt = 30)
            }
        }

        // API 30 always uses brand scheme and never shows the dynamic-color switch.
        assertEquals(RunNoteBrandScheme.Light.primary, observedPrimary)
        composeRule.onNodeWithTag("appearance_system_color_switch").assertDoesNotExist()
        composeRule.onNodeWithTag("appearance_system_color_unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Android 12", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun appearanceScreenUsableAt320dpAnd200PercentFont() {
        val store = InMemoryAppearanceStore()
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                AppearanceRoute(store = store, sdkInt = 31)
            }
        }

        composeRule.onNodeWithTag("appearance_mode_dark").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(ThemeMode.DARK, store.preference.value.themeMode)

        composeRule.onNodeWithTag("appearance_system_color_switch").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(store.preference.value.useSystemColor)
    }
}
