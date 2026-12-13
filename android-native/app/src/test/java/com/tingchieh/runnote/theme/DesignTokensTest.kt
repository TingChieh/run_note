package com.tingchieh.runnote.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tingchieh.runnote.ui.theme.DynamicColorValidator
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_ANDROID_TOKENS_VERSION
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_SEMANTIC_COLOR_COUNT
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_SHARED_TOKENS_VERSION
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_TOKENS_VERSION
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidShapes
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidSpacing
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidTypography
import com.tingchieh.runnote.ui.theme.generated.RunNoteBorders
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import com.tingchieh.runnote.ui.theme.generated.RunNoteDimens
import com.tingchieh.runnote.ui.theme.generated.RunNoteElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes
import com.tingchieh.runnote.ui.theme.generated.RunNoteMotion
import com.tingchieh.runnote.ui.theme.generated.RunNoteOpacity
import com.tingchieh.runnote.ui.theme.generated.RunNoteRadius
import com.tingchieh.runnote.ui.theme.generated.RunNoteShapes
import com.tingchieh.runnote.ui.theme.generated.RunNoteSpacing
import com.tingchieh.runnote.ui.theme.generated.RunNoteTouchTargets
import com.tingchieh.runnote.ui.theme.generated.RunNoteTypography
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DesignTokensTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val sharedColorRefRegex = Regex("""^\{color\.(?:(light|dark)\.)?([a-z0-9-]+\.[a-z0-9-]+)\}$""")

    private fun repoRoot(): File {
        val prop = System.getProperty("runnote.repoRoot")
        if (!prop.isNullOrBlank()) {
            val dir = File(prop)
            if (File(dir, "design/tokens/tokens.json").exists()) return dir
        }
        var cur = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(cur, "design/tokens/tokens.json").exists()) return cur
            cur = cur.parentFile ?: return@repeat
        }
        error("Could not locate design/tokens/tokens.json from working directory")
    }

    private fun parseCssHexToComposeColor(hex: String): Color {
        val clean = hex.removePrefix("#")
        val argb = when (clean.length) {
            6 -> "FF$clean".toLong(16)
            8 -> (clean.substring(6, 8) + clean.substring(0, 6)).toLong(16)
            else -> error("Unsupported CSS hex: $hex")
        }
        return Color(argb)
    }

    private fun loadThemeColorMap(file: File): Map<String, String> {
        val obj = json.parseToJsonElement(file.readText()).jsonObject["color"]!!.jsonObject
        return obj.mapValues { (_, v) -> v.jsonObject["value"]!!.jsonPrimitive.content }
    }

    private fun resolveSharedColorRef(
        ref: String,
        mode: String,
        lightMap: Map<String, String>,
        darkMap: Map<String, String>,
    ): Color {
        val match = sharedColorRefRegex.matchEntire(ref)
            ?: error("Expected shared semantic color ref, got: $ref")
        val explicitMode = match.groupValues[1].ifEmpty { mode }
        val semanticKey = match.groupValues[2]
        val table = if (explicitMode == "dark") darkMap else lightMap
        val hex = table[semanticKey]
            ?: error("Shared semantic color $semanticKey missing from themes/$explicitMode.json")
        return parseCssHexToComposeColor(hex)
    }

    @Test
    fun tokensVersionAndCountsMatchJsonSources() {
        val root = repoRoot()
        val tokensObj = json.parseToJsonElement(
            File(root, "design/tokens/tokens.json").readText(),
        ).jsonObject
        val runnoteExt = tokensObj["\$extensions"]!!.jsonObject["runnote"]!!.jsonObject
        val version = runnoteExt["version"]!!.jsonPrimitive.content
        val expectedColorCount = runnoteExt["counts"]!!.jsonObject["color"]!!.jsonPrimitive.content.toInt()

        val androidObj = json.parseToJsonElement(
            File(root, "design/tokens/android/android.tokens.json").readText(),
        ).jsonObject
        val androidExt = androidObj["\$extensions"]!!.jsonObject["runnote"]!!.jsonObject

        assertEquals(version, RUNNOTE_TOKENS_VERSION)
        assertEquals(version, RUNNOTE_SHARED_TOKENS_VERSION)
        assertEquals(androidExt["version"]!!.jsonPrimitive.content, RUNNOTE_ANDROID_TOKENS_VERSION)
        assertEquals(expectedColorCount, RUNNOTE_SEMANTIC_COLOR_COUNT)
        assertEquals(158, RUNNOTE_SEMANTIC_COLOR_COUNT)
    }

    @Test
    fun sharedSemanticColorsAndPrimitivesEqualThemesJsonExactly() {
        val root = repoRoot()
        verifyThemeMode(
            themeFile = File(root, "design/tokens/themes/light.json"),
            actualMap = RunNoteColors.Light.toTokenMap(),
        )
        verifyThemeMode(
            themeFile = File(root, "design/tokens/themes/dark.json"),
            actualMap = RunNoteColors.Dark.toTokenMap(),
        )
    }

    private fun verifyThemeMode(themeFile: File, actualMap: Map<String, Color>) {
        val themeObj = json.parseToJsonElement(themeFile.readText()).jsonObject
        val colorEntries: JsonObject = themeObj["color"]!!.jsonObject

        assertEquals(colorEntries.size, actualMap.size)
        for ((tokenName, element) in colorEntries) {
            val expectedHex = element.jsonObject["value"]!!.jsonPrimitive.content
            val expectedColor = parseCssHexToComposeColor(expectedHex)
            val actualColor = actualMap[tokenName]
            assertNotNull("Missing generated token $tokenName", actualColor)
            assertEquals("Color mismatch for $tokenName (${themeFile.name})", expectedColor, actualColor)
        }
    }

    @Test
    fun androidBrandRolesMatchAndroidTokensSnapshot() {
        val root = repoRoot()
        val lightMap = loadThemeColorMap(File(root, "design/tokens/themes/light.json"))
        val darkMap = loadThemeColorMap(File(root, "design/tokens/themes/dark.json"))
        val androidObj = json.parseToJsonElement(
            File(root, "design/tokens/android/android.tokens.json").readText(),
        ).jsonObject
        val brandObj = androidObj["color"]!!.jsonObject["role"]!!.jsonObject["brand"]!!.jsonObject

        for (dark in listOf(false, true)) {
            val mode = if (dark) "dark" else "light"
            val expectedRoles = brandObj[mode]!!.jsonObject
            val actualRoles = RunNoteBrandScheme.roleMap(darkTheme = dark)
            val scheme = RunNoteBrandScheme.colorScheme(darkTheme = dark)

            assertEquals(expectedRoles.size, actualRoles.size)
            for ((roleName, elem) in expectedRoles) {
                val ref = elem.jsonObject["\$value"]!!.jsonPrimitive.content
                val expectedColor = resolveSharedColorRef(ref, mode, lightMap, darkMap)
                assertEquals(
                    "Brand role mismatch for $mode.$roleName",
                    expectedColor,
                    actualRoles[roleName],
                )
            }
            assertEquals(Color.Transparent, scheme.surfaceTint)
            assertEquals(scheme, RunNoteColors.toMaterial3ColorScheme(darkTheme = dark))
        }
    }

    @Test
    fun fixedColorsReferenceSharedSemanticsOnlyAndMatchSnapshot() {
        val root = repoRoot()
        val lightMap = loadThemeColorMap(File(root, "design/tokens/themes/light.json"))
        val darkMap = loadThemeColorMap(File(root, "design/tokens/themes/dark.json"))
        val androidObj = json.parseToJsonElement(
            File(root, "design/tokens/android/android.tokens.json").readText(),
        ).jsonObject
        val fixedObj = androidObj["color"]!!.jsonObject["fixed"]!!.jsonObject

        for (dark in listOf(false, true)) {
            val mode = if (dark) "dark" else "light"
            val expectedEntries = fixedObj[mode]!!.jsonObject
            val actualMap = RunNoteFixedColorSchemes.forTheme(darkTheme = dark).toTokenMap()

            assertEquals(expectedEntries.size, actualMap.size)
            for ((roleName, elem) in expectedEntries) {
                val ref = elem.jsonObject["\$value"]!!.jsonPrimitive.content
                assertTrue(
                    "Fixed color $mode.$roleName must reference shared semantic token, got $ref",
                    sharedColorRefRegex.matches(ref),
                )
                val expectedColor = resolveSharedColorRef(ref, mode, lightMap, darkMap)
                assertEquals(
                    "Fixed color mismatch for $mode.$roleName",
                    expectedColor,
                    actualMap[roleName],
                )
            }
        }

        // Owner decision: recording pill is fixed yellow in both light and dark.
        assertEquals(RunNoteFixedColorSchemes.Light.recordingPill, RunNoteFixedColorSchemes.Dark.recordingPill)
        assertEquals(RunNoteFixedColorSchemes.Light.onRecordingPill, RunNoteFixedColorSchemes.Dark.onRecordingPill)
        assertEquals(parseCssHexToComposeColor("#f5c519"), RunNoteFixedColorSchemes.Light.recordingPill)
        assertEquals(parseCssHexToComposeColor("#1e2c22"), RunNoteFixedColorSchemes.Light.onRecordingPill)
    }

    @Test
    fun surfaceContainerLuminanceIsMonotonicInLightAndDarkBrandSchemes() {
        val light = RunNoteBrandScheme.Light
        val lightLums = listOf(
            light.surfaceContainerLowest,
            light.surfaceContainerLow,
            light.surfaceContainer,
            light.surfaceContainerHigh,
            light.surfaceContainerHighest,
        ).map(DynamicColorValidator::relativeLuminance)
        for (i in 0 until lightLums.lastIndex) {
            assertTrue(
                "Light surfaceContainer[$i]=${lightLums[i]} must be lighter than [${i + 1}]=${lightLums[i + 1]}",
                lightLums[i] > lightLums[i + 1],
            )
        }

        // Fixes Phase A T1: dark surfaceContainer* luminance increases monotonically from Lowest to Highest.
        val dark = RunNoteBrandScheme.Dark
        val darkLums = listOf(
            dark.surfaceContainerLowest,
            dark.surfaceContainerLow,
            dark.surfaceContainer,
            dark.surfaceContainerHigh,
            dark.surfaceContainerHighest,
        ).map(DynamicColorValidator::relativeLuminance)
        for (i in 0 until darkLums.lastIndex) {
            assertTrue(
                "Dark surfaceContainer[$i]=${darkLums[i]} must be darker than [${i + 1}]=${darkLums[i + 1]}",
                darkLums[i] < darkLums[i + 1],
            )
        }
    }

    @Test
    fun brandAndFixedSchemesMeetContrastRequirements() {
        for (dark in listOf(false, true)) {
            val brand = RunNoteBrandScheme.colorScheme(darkTheme = dark)
            assertTrue("Brand scheme (dark=$dark) must pass runtime contrast validator", DynamicColorValidator.isValid(brand))
            assertTrue(DynamicColorValidator.contrastRatio(brand.onError, brand.error) >= 4.5)
            assertTrue(DynamicColorValidator.contrastRatio(brand.onErrorContainer, brand.errorContainer) >= 4.5)

            val fixed = RunNoteFixedColorSchemes.forTheme(darkTheme = dark)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onBrand, fixed.brand) >= 4.5)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onRecording, fixed.recordingSurface) >= 15.0)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onRecordingPill, fixed.recordingPill) >= 7.0)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onDataHighlightContainer, fixed.dataHighlightContainer) >= 4.5)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onErrorContainer, fixed.errorContainer) >= 4.5)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onWarningContainer, fixed.warningContainer) >= 4.5)
            assertTrue(DynamicColorValidator.contrastRatio(fixed.onSuccessContainer, fixed.successContainer) >= 4.5)
        }
    }

    @Test
    fun androidTypographyShapesDimensAndMotionMatchSpec() {
        assertEquals(36.sp, RunNoteAndroidTypography.displaySmall.fontSize)
        assertEquals(32.sp, RunNoteAndroidTypography.headlineLarge.fontSize)
        assertEquals(22.sp, RunNoteAndroidTypography.titleLarge.fontSize)
        assertEquals(16.sp, RunNoteAndroidTypography.bodyLarge.fontSize)
        assertEquals(12.sp, RunNoteAndroidTypography.bodySmall.fontSize)
        assertEquals(56.sp, RunNoteAndroidTypography.metricHero.fontSize)
        assertEquals(64.sp, RunNoteAndroidTypography.metricHeroExpanded.fontSize)
        assertEquals("tnum", RunNoteAndroidTypography.metricHero.fontFeatureSettings)
        assertEquals("tnum", RunNoteAndroidTypography.metricLarge.fontFeatureSettings)
        assertEquals("tnum", RunNoteAndroidTypography.metricMedium.fontFeatureSettings)
        assertEquals("tnum", RunNoteAndroidTypography.metricSmall.fontFeatureSettings)
        assertEquals("tnum", RunNoteAndroidTypography.recordHeroMax.fontFeatureSettings)
        assertEquals("tnum", RunNoteAndroidTypography.recordSecondaryMax.fontFeatureSettings)
        assertEquals(FontFamily.SansSerif, RunNoteAndroidTypography.metricHero.fontFamily)
        assertEquals(1.5f, RunNoteAndroidTypography.METRIC_MAX_FONT_SCALE, 0.0001f)

        assertEquals(4.dp, RunNoteAndroidRadius.extraSmall)
        assertEquals(8.dp, RunNoteAndroidRadius.small)
        assertEquals(12.dp, RunNoteAndroidRadius.medium)
        assertEquals(16.dp, RunNoteAndroidRadius.large)
        assertEquals(28.dp, RunNoteAndroidRadius.extraLarge)
        assertEquals(RunNoteAndroidShapes.small, RunNoteAndroidShapes.Material3Shapes.small)
        assertEquals(RunNoteAndroidShapes.large, RunNoteAndroidShapes.Material3Shapes.large)

        assertEquals(4.dp, RunNoteAndroidSpacing.space1)
        assertEquals(16.dp, RunNoteAndroidSpacing.space4)
        assertEquals(48.dp, RunNoteAndroidSpacing.space12)

        assertEquals(16.dp, RunNoteDimens.pageMarginCompact)
        assertEquals(24.dp, RunNoteDimens.pageMarginMedium)
        assertEquals(640.dp, RunNoteDimens.contentMaxWidthSingle)
        assertEquals(360.dp, RunNoteDimens.paneListWidth)
        assertEquals(56.dp, RunNoteDimens.listItemHeight1)
        assertEquals(72.dp, RunNoteDimens.listItemHeight2)
        assertEquals(88.dp, RunNoteDimens.listItemHeight3)
        assertEquals(160.dp, RunNoteDimens.chartHeightCompact)
        assertEquals(240.dp, RunNoteDimens.mapHeroHeightMin)
        assertEquals(420.dp, RunNoteDimens.mapHeroHeightMax)
        assertEquals(64.dp, RunNoteDimens.topAppBarSmallHeight)
        assertEquals(60.dp, RunNoteDimens.navigationBarHeight)
        assertEquals(24.dp, RunNoteDimens.navIndicatorLength)
        assertEquals(3.dp, RunNoteDimens.railIndicatorWidth)
        assertEquals(36.dp, RunNoteDimens.topBarPillHeight)
        assertEquals(80.dp, RunNoteDimens.navigationRailWidth)
        assertEquals(24.dp, RunNoteDimens.navigationIconSize)
        assertEquals(600.dp, RunNoteDimens.windowWidthMediumMin)
        assertEquals(840.dp, RunNoteDimens.windowWidthExpandedMin)
        assertEquals(56.dp, RunNoteDimens.fabSize)
        assertEquals(56.dp, RunNoteDimens.fabExtendedHeight)
        assertTrue(RunNoteDimens.touchMin >= 48.dp)
        assertEquals(48.dp, RunNoteDimens.touchMin)
        assertEquals(8.dp, RunNoteDimens.touchGapMin)

        assertEquals(0.dp, RunNoteAndroidElevation.level0)
        assertEquals(1.dp, RunNoteAndroidElevation.level1)
        assertEquals(3.dp, RunNoteAndroidElevation.level2)
        assertEquals(6.dp, RunNoteAndroidElevation.level3)

        assertEquals(200, RunNoteMotion.destinationFadeMs)
        assertEquals(300, RunNoteMotion.sharedAxisMs)
        assertEquals(400, RunNoteMotion.containerTransformMs)
        assertEquals(0.8f, RunNoteMotion.fabExpressiveDampingRatio, 0.0001f)
        assertEquals(380f, RunNoteMotion.fabExpressiveStiffness, 0.0001f)
    }

    @Test
    fun legacyCompatibilityTokensRemainIntactDuringPhaseBTransition() {
        assertEquals(28.sp, RunNoteTypography.pageTitle.fontSize)
        assertEquals(FontWeight(700), RunNoteTypography.pageTitle.fontWeight)
        assertEquals(FontFamily.Monospace, RunNoteTypography.metaMono.fontFamily)
        assertEquals("tnum", RunNoteTypography.metaMono.fontFeatureSettings)
        assertEquals((-0.03).em, RunNoteTypography.figure.letterSpacing)
        assertEquals(10.dp, RunNoteRadius.controlEditorial)
        assertEquals(RunNoteAndroidShapes.Material3Shapes, RunNoteShapes.Material3Shapes)
        assertEquals(4.dp, RunNoteSpacing.space1)
        assertEquals(1.dp, RunNoteBorders.hairline)
        assertEquals(48.dp, RunNoteTouchTargets.minAndroid)
        assertEquals(0.45f, RunNoteOpacity.disabledButton, 0.0001f)
        assertEquals(0.dp, RunNoteElevation.level0)
    }
}
