package com.tingchieh.runnote.theme

import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tingchieh.runnote.ui.theme.DynamicColorValidator
import com.tingchieh.runnote.ui.theme.LocalReduceMotion
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Theme resolution tests covering API 30 vs API 31+, preference on/off, deterministic
 * Material You fixtures, runtime contrast validation fallback, fixed color invariance,
 * and LocalReduceMotion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RunNoteThemeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val json = Json { ignoreUnknownKeys = true }

    private fun repoRoot(): File {
        val prop = System.getProperty("runnote.repoRoot")
        if (!prop.isNullOrBlank()) {
            val dir = File(prop)
            if (File(dir, "design/tokens/android/dynamic-fixtures.json").exists()) return dir
        }
        var cur = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(cur, "design/tokens/android/dynamic-fixtures.json").exists()) return cur
            cur = cur.parentFile ?: return@repeat
        }
        error("Could not locate design/tokens/android/dynamic-fixtures.json")
    }

    private fun parseHex(hex: String): Color {
        val clean = hex.removePrefix("#")
        val argb = when (clean.length) {
            6 -> "FF$clean".toLong(16)
            8 -> (clean.substring(6, 8) + clean.substring(0, 6)).toLong(16)
            else -> error("Unsupported hex: $hex")
        }
        return Color(argb)
    }

    private fun loadFixturePalettes(): JsonObject =
        json.parseToJsonElement(
            File(repoRoot(), "design/tokens/android/dynamic-fixtures.json").readText(),
        ).jsonObject["palettes"]!!.jsonObject

    private fun buildSchemeFromFixture(paletteName: String, darkTheme: Boolean): ColorScheme {
        val pal = loadFixturePalettes()[paletteName]!!.jsonObject
        val mode = pal[if (darkTheme) "dark" else "light"]!!.jsonObject
        fun c(name: String) = parseHex(mode[name]!!.jsonPrimitive.content)
        return if (darkTheme) {
            darkColorScheme(
                primary = c("primary"),
                onPrimary = c("onPrimary"),
                primaryContainer = c("primaryContainer"),
                onPrimaryContainer = c("onPrimaryContainer"),
                secondary = c("secondary"),
                onSecondary = c("onSecondary"),
                secondaryContainer = c("secondaryContainer"),
                onSecondaryContainer = c("onSecondaryContainer"),
                tertiary = c("tertiary"),
                onTertiary = c("onTertiary"),
                tertiaryContainer = c("tertiaryContainer"),
                onTertiaryContainer = c("onTertiaryContainer"),
                background = c("background"),
                onBackground = c("onBackground"),
                surface = c("surface"),
                onSurface = c("onSurface"),
                surfaceVariant = c("surfaceVariant"),
                onSurfaceVariant = c("onSurfaceVariant"),
                surfaceContainerLowest = c("surfaceContainerLowest"),
                surfaceContainerLow = c("surfaceContainerLow"),
                surfaceContainer = c("surfaceContainer"),
                surfaceContainerHigh = c("surfaceContainerHigh"),
                surfaceContainerHighest = c("surfaceContainerHighest"),
                outline = c("outline"),
                outlineVariant = c("outlineVariant"),
                error = c("error"),
                onError = c("onError"),
                errorContainer = c("errorContainer"),
                onErrorContainer = c("onErrorContainer"),
                inverseSurface = c("inverseSurface"),
                inverseOnSurface = c("inverseOnSurface"),
                inversePrimary = c("inversePrimary"),
                scrim = c("scrim"),
            )
        } else {
            lightColorScheme(
                primary = c("primary"),
                onPrimary = c("onPrimary"),
                primaryContainer = c("primaryContainer"),
                onPrimaryContainer = c("onPrimaryContainer"),
                secondary = c("secondary"),
                onSecondary = c("onSecondary"),
                secondaryContainer = c("secondaryContainer"),
                onSecondaryContainer = c("onSecondaryContainer"),
                tertiary = c("tertiary"),
                onTertiary = c("onTertiary"),
                tertiaryContainer = c("tertiaryContainer"),
                onTertiaryContainer = c("onTertiaryContainer"),
                background = c("background"),
                onBackground = c("onBackground"),
                surface = c("surface"),
                onSurface = c("onSurface"),
                surfaceVariant = c("surfaceVariant"),
                onSurfaceVariant = c("onSurfaceVariant"),
                surfaceContainerLowest = c("surfaceContainerLowest"),
                surfaceContainerLow = c("surfaceContainerLow"),
                surfaceContainer = c("surfaceContainer"),
                surfaceContainerHigh = c("surfaceContainerHigh"),
                surfaceContainerHighest = c("surfaceContainerHighest"),
                outline = c("outline"),
                outlineVariant = c("outlineVariant"),
                error = c("error"),
                onError = c("onError"),
                errorContainer = c("errorContainer"),
                onErrorContainer = c("onErrorContainer"),
                inverseSurface = c("inverseSurface"),
                inverseOnSurface = c("inverseOnSurface"),
                inversePrimary = c("inversePrimary"),
                scrim = c("scrim"),
            )
        }
    }

    @Test
    fun api30AlwaysUsesBrandSchemeEvenWhenPreferenceEnabled() {
        val blueLight = buildSchemeFromFixture("blue", darkTheme = false)
        val blueDark = buildSchemeFromFixture("blue", darkTheme = true)
        var darkState by mutableStateOf(false)
        var capturedScheme: ColorScheme? = null
        var capturedFixed: RunNoteFixedColors? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = darkState,
                useSystemColor = true,
                sdkInt = Build.VERSION_CODES.R, // API 30
                dynamicColorSchemeProvider = { if (it) blueDark else blueLight },
            ) {
                capturedScheme = MaterialTheme.colorScheme
                capturedFixed = RunNoteTheme.fixed
            }
        }
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Light, capturedScheme)
        assertEquals(RunNoteFixedColorSchemes.Light, capturedFixed)

        darkState = true
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Dark, capturedScheme)
        assertEquals(RunNoteFixedColorSchemes.Dark, capturedFixed)
    }

    @Test
    fun api31WithPreferenceOffUsesBrandSchemeAndReactsToToggle() {
        val blueDark = buildSchemeFromFixture("blue", darkTheme = true)
        var useSystem by mutableStateOf(false)
        var capturedScheme: ColorScheme? = null
        var capturedIsDark: Boolean? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = true,
                useSystemColor = useSystem,
                sdkInt = Build.VERSION_CODES.S, // API 31
                dynamicColorSchemeProvider = { blueDark },
            ) {
                capturedScheme = MaterialTheme.colorScheme
                capturedIsDark = RunNoteTheme.isDark
            }
        }
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Dark, capturedScheme)
        assertEquals(true, capturedIsDark)

        useSystem = true
        composeRule.waitForIdle()
        assertColorSchemeEquals(blueDark.copy(surfaceTint = Color.Transparent), capturedScheme!!)

        useSystem = false
        composeRule.waitForIdle()
        assertColorSchemeEquals(RunNoteBrandScheme.Dark, capturedScheme!!)
    }

    @Test
    fun api31WithPreferenceOnAppliesValidatedDynamicFixturesAndKeepsFixedColorsIdentical() {
        val palettes = loadFixturePalettes()
        val validNames = palettes.entries
            .filter { it.value.jsonObject["expectedValid"]!!.jsonPrimitive.boolean }
            .map { it.key }
        assertTrue("Expected at least 4 valid dynamic fixtures", validNames.size >= 4)

        var darkState by mutableStateOf(false)
        var currentDynamic by mutableStateOf(buildSchemeFromFixture(validNames.first(), darkTheme = false))
        var capturedScheme: ColorScheme? = null
        var capturedFixed: RunNoteFixedColors? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = darkState,
                useSystemColor = true,
                sdkInt = Build.VERSION_CODES.S,
                dynamicColorSchemeProvider = { currentDynamic },
            ) {
                capturedScheme = MaterialTheme.colorScheme
                capturedFixed = RunNoteTheme.fixed
            }
        }

        for (dark in listOf(false, true)) {
            val expectedFixed = RunNoteFixedColorSchemes.forTheme(darkTheme = dark)
            val brand = RunNoteBrandScheme.colorScheme(darkTheme = dark)

            for (name in validNames) {
                val fixtureScheme = buildSchemeFromFixture(name, darkTheme = dark)
                assertNotNull(
                    "Fixture $name (dark=$dark) must pass runtime validation",
                    DynamicColorValidator.validatedOrNull(fixtureScheme),
                )
                darkState = dark
                currentDynamic = fixtureScheme
                composeRule.waitForIdle()

                assertColorSchemeEquals(
                    fixtureScheme.copy(surfaceTint = Color.Transparent),
                    capturedScheme!!,
                    context = "dynamic fixture $name (dark=$dark)",
                )
                assertNotEquals(
                    "Fixture $name (dark=$dark) primary should differ from brand primary",
                    brand.primary,
                    capturedScheme!!.primary,
                )
                assertEquals(Color.Transparent, capturedScheme!!.surfaceTint)
                assertEquals(
                    "RunNoteTheme.fixed must be identical between brand and dynamic fixture $name (dark=$dark)",
                    expectedFixed,
                    capturedFixed,
                )
            }
        }
    }

    @Test
    fun invalidDynamicPaletteFallsBackToEntireBrandScheme() {
        val invalidLight = buildSchemeFromFixture("invalidLowContrast", darkTheme = false)
        val invalidDark = buildSchemeFromFixture("invalidLowContrast", darkTheme = true)
        assertNull(DynamicColorValidator.validatedOrNull(invalidLight))
        assertNull(DynamicColorValidator.validatedOrNull(invalidDark))

        var darkState by mutableStateOf(false)
        var capturedScheme: ColorScheme? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = darkState,
                useSystemColor = true,
                sdkInt = Build.VERSION_CODES.S,
                dynamicColorSchemeProvider = { if (it) invalidDark else invalidLight },
            ) {
                capturedScheme = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Light, capturedScheme)

        darkState = true
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Dark, capturedScheme)
    }

    @Test
    fun singleRoleContrastViolationTriggersFullBrandFallback() {
        val blueLight = buildSchemeFromFixture("blue", darkTheme = false)
        assertTrue(DynamicColorValidator.isValid(blueLight))

        val badOutline = blueLight.copy(outline = blueLight.surface)
        assertFalse(DynamicColorValidator.isValid(badOutline))

        val badOnSurfaceVariantHighest = blueLight.copy(
            onSurfaceVariant = blueLight.surfaceContainerHighest,
        )
        assertFalse(DynamicColorValidator.isValid(badOnSurfaceVariantHighest))

        val badInverse = blueLight.copy(inverseOnSurface = blueLight.inverseSurface)
        assertFalse(DynamicColorValidator.isValid(badInverse))

        var capturedScheme: ColorScheme? = null
        composeRule.setContent {
            RunNoteTheme(
                darkTheme = false,
                useSystemColor = true,
                sdkInt = Build.VERSION_CODES.S,
                dynamicColorSchemeProvider = { badOutline },
            ) {
                capturedScheme = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()
        assertEquals(RunNoteBrandScheme.Light, capturedScheme)
    }

    @Test
    fun localReduceMotionReadsSystemAnimatorDurationScaleZero() {
        Settings.Global.putFloat(
            composeRule.activity.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        var capturedReduced: Boolean? = null
        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                capturedReduced = LocalReduceMotion.current
            }
        }
        composeRule.waitForIdle()
        assertEquals(true, capturedReduced)
    }

    @Test
    fun localReduceMotionReadsNormalScaleAndSupportsOverride() {
        Settings.Global.putFloat(
            composeRule.activity.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        var overrideReduced by mutableStateOf<Boolean?>(null)
        var capturedReduced: Boolean? = null
        composeRule.setContent {
            RunNoteTheme(
                darkTheme = false,
                useSystemColor = false,
                reduceMotion = overrideReduced,
            ) {
                capturedReduced = RunNoteTheme.reduceMotion
            }
        }
        composeRule.waitForIdle()
        assertEquals(false, capturedReduced)

        overrideReduced = true
        composeRule.waitForIdle()
        assertEquals(true, capturedReduced)
    }

    private fun assertColorSchemeEquals(
        expected: ColorScheme,
        actual: ColorScheme,
        context: String = "ColorScheme",
    ) {
        assertEquals("$context.primary", expected.primary, actual.primary)
        assertEquals("$context.onPrimary", expected.onPrimary, actual.onPrimary)
        assertEquals("$context.primaryContainer", expected.primaryContainer, actual.primaryContainer)
        assertEquals("$context.onPrimaryContainer", expected.onPrimaryContainer, actual.onPrimaryContainer)
        assertEquals("$context.secondary", expected.secondary, actual.secondary)
        assertEquals("$context.onSecondary", expected.onSecondary, actual.onSecondary)
        assertEquals("$context.secondaryContainer", expected.secondaryContainer, actual.secondaryContainer)
        assertEquals("$context.onSecondaryContainer", expected.onSecondaryContainer, actual.onSecondaryContainer)
        assertEquals("$context.tertiary", expected.tertiary, actual.tertiary)
        assertEquals("$context.onTertiary", expected.onTertiary, actual.onTertiary)
        assertEquals("$context.tertiaryContainer", expected.tertiaryContainer, actual.tertiaryContainer)
        assertEquals("$context.onTertiaryContainer", expected.onTertiaryContainer, actual.onTertiaryContainer)
        assertEquals("$context.background", expected.background, actual.background)
        assertEquals("$context.onBackground", expected.onBackground, actual.onBackground)
        assertEquals("$context.surface", expected.surface, actual.surface)
        assertEquals("$context.onSurface", expected.onSurface, actual.onSurface)
        assertEquals("$context.surfaceVariant", expected.surfaceVariant, actual.surfaceVariant)
        assertEquals("$context.onSurfaceVariant", expected.onSurfaceVariant, actual.onSurfaceVariant)
        assertEquals("$context.surfaceTint", expected.surfaceTint, actual.surfaceTint)
        assertEquals("$context.surfaceContainerLowest", expected.surfaceContainerLowest, actual.surfaceContainerLowest)
        assertEquals("$context.surfaceContainerLow", expected.surfaceContainerLow, actual.surfaceContainerLow)
        assertEquals("$context.surfaceContainer", expected.surfaceContainer, actual.surfaceContainer)
        assertEquals("$context.surfaceContainerHigh", expected.surfaceContainerHigh, actual.surfaceContainerHigh)
        assertEquals("$context.surfaceContainerHighest", expected.surfaceContainerHighest, actual.surfaceContainerHighest)
        assertEquals("$context.outline", expected.outline, actual.outline)
        assertEquals("$context.outlineVariant", expected.outlineVariant, actual.outlineVariant)
        assertEquals("$context.error", expected.error, actual.error)
        assertEquals("$context.onError", expected.onError, actual.onError)
        assertEquals("$context.errorContainer", expected.errorContainer, actual.errorContainer)
        assertEquals("$context.onErrorContainer", expected.onErrorContainer, actual.onErrorContainer)
        assertEquals("$context.inverseSurface", expected.inverseSurface, actual.inverseSurface)
        assertEquals("$context.inverseOnSurface", expected.inverseOnSurface, actual.inverseOnSurface)
        assertEquals("$context.inversePrimary", expected.inversePrimary, actual.inversePrimary)
        assertEquals("$context.scrim", expected.scrim, actual.scrim)
    }
}
