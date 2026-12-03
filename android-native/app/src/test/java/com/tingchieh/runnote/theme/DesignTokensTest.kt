package com.tingchieh.runnote.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tingchieh.runnote.ui.theme.RUNNOTE_DYNAMIC_COLOR_ENABLED
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_SEMANTIC_COLOR_COUNT
import com.tingchieh.runnote.ui.theme.generated.RUNNOTE_TOKENS_VERSION
import com.tingchieh.runnote.ui.theme.generated.RunNoteBorders
import com.tingchieh.runnote.ui.theme.generated.RunNoteColors
import com.tingchieh.runnote.ui.theme.generated.RunNoteElevation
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DesignTokensTest {

    private val json = Json { ignoreUnknownKeys = true }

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

    @Test
    fun tokensVersionAndCountsMatchJsonSource() {
        val root = repoRoot()
        val tokensObj = json.parseToJsonElement(
            File(root, "design/tokens/tokens.json").readText(),
        ).jsonObject
        val runnoteExt = tokensObj["\$extensions"]!!.jsonObject["runnote"]!!.jsonObject
        val version = runnoteExt["version"]!!.jsonPrimitive.content
        val expectedColorCount = runnoteExt["counts"]!!.jsonObject["color"]!!.jsonPrimitive.content.toInt()

        assertEquals(version, RUNNOTE_TOKENS_VERSION)
        assertEquals(expectedColorCount, RUNNOTE_SEMANTIC_COLOR_COUNT)
        assertEquals(158, RUNNOTE_SEMANTIC_COLOR_COUNT)
    }

    @Test
    fun all158LightAndDarkSemanticColorsMatchThemesJsonExactly() {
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
    fun material3ColorSchemeMapsSemanticTokensAndDisablesDynamicColor() {
        assertFalse(RUNNOTE_DYNAMIC_COLOR_ENABLED)

        for (dark in listOf(false, true)) {
            val semantic = if (dark) RunNoteColors.Dark else RunNoteColors.Light
            val m3 = RunNoteColors.toMaterial3ColorScheme(darkTheme = dark)

            assertEquals(semantic.brandPrimary, m3.primary)
            assertEquals(semantic.brandOnPrimary, m3.onPrimary)
            assertEquals(semantic.brandPrimarySoft, m3.primaryContainer)
            assertEquals(semantic.surfaceBackground, m3.background)
            assertEquals(semantic.textDefault, m3.onBackground)
            assertEquals(semantic.surfaceDefault, m3.surface)
            assertEquals(semantic.textDefault, m3.onSurface)
            assertEquals(semantic.textMuted, m3.onSurfaceVariant)
            assertEquals(semantic.borderControl, m3.outline)
            assertEquals(semantic.borderDefault, m3.outlineVariant)
            assertEquals(semantic.statusError, m3.error)
            assertEquals(semantic.statusErrorSoft, m3.errorContainer)
            assertEquals(semantic.overlayScrim, m3.scrim)
            assertEquals(Color.Transparent, m3.surfaceTint)
        }
    }

    @Test
    fun typographyRolesAndTabularNumeralsMatchSpec() {
        assertEquals(28.sp, RunNoteTypography.pageTitle.fontSize)
        assertEquals(FontWeight(700), RunNoteTypography.pageTitle.fontWeight)
        assertEquals(35.sp, RunNoteTypography.pageTitle.lineHeight)

        assertEquals(20.sp, RunNoteTypography.sectionTitle.fontSize)
        assertEquals(FontWeight(600), RunNoteTypography.sectionTitle.fontWeight)

        assertEquals(16.sp, RunNoteTypography.body.fontSize)
        assertEquals(FontWeight(400), RunNoteTypography.body.fontWeight)
        assertEquals(26.4.sp, RunNoteTypography.body.lineHeight)

        assertEquals(14.sp, RunNoteTypography.label.fontSize)
        assertEquals(FontWeight(500), RunNoteTypography.label.fontWeight)
        assertEquals(FontWeight(600), RunNoteTypography.labelSemibold.fontWeight)

        assertEquals(12.sp, RunNoteTypography.caption.fontSize)

        assertEquals(FontFamily.Monospace, RunNoteTypography.metaMono.fontFamily)
        assertEquals("tnum", RunNoteTypography.metaMono.fontFeatureSettings)

        assertEquals(FontFamily.Monospace, RunNoteTypography.eyebrowMono.fontFamily)
        assertEquals(0.12.em, RunNoteTypography.eyebrowMono.letterSpacing)

        assertEquals("tnum", RunNoteTypography.figure.fontFeatureSettings)
        assertEquals((-0.03).em, RunNoteTypography.figure.letterSpacing)

        assertEquals("tnum", RunNoteTypography.periodHero.fontFeatureSettings)
        assertEquals("tnum", RunNoteTypography.unitMono.fontFeatureSettings)
    }

    @Test
    fun shapesSpacingTouchTargetsAndOpacityMatchSpec() {
        assertEquals(10.dp, RunNoteRadius.controlEditorial)
        assertEquals(10.dp, RunNoteRadius.field)
        assertEquals(4.dp, RunNoteRadius.sheet)
        assertEquals(12.dp, RunNoteRadius.well)
        assertEquals(16.dp, RunNoteRadius.header)
        assertEquals(16.dp, RunNoteRadius.receiptSheet)
        assertEquals(24.dp, RunNoteRadius.card)
        assertEquals(RunNoteShapes.controlEditorial, RunNoteShapes.Material3Shapes.small)
        assertEquals(RunNoteShapes.header, RunNoteShapes.Material3Shapes.large)

        assertEquals(4.dp, RunNoteSpacing.space1)
        assertEquals(8.dp, RunNoteSpacing.space2)
        assertEquals(12.dp, RunNoteSpacing.space3)
        assertEquals(16.dp, RunNoteSpacing.space4)
        assertEquals(24.dp, RunNoteSpacing.space6)
        assertEquals(32.dp, RunNoteSpacing.space8)
        assertEquals(48.dp, RunNoteSpacing.space12)

        assertEquals(1.dp, RunNoteBorders.hairline)
        assertEquals(2.dp, RunNoteBorders.rule)
        assertEquals(3.dp, RunNoteBorders.statusStrip)

        assertTrue(RunNoteTouchTargets.minAndroid >= 48.dp)
        assertEquals(48.dp, RunNoteTouchTargets.minAndroid)
        assertEquals(48.dp, RunNoteTouchTargets.fieldTouch)

        assertEquals(0.45f, RunNoteOpacity.disabledButton, 0.0001f)
        assertEquals(0.55f, RunNoteOpacity.disabled, 0.0001f)
        assertEquals(0.dp, RunNoteElevation.level0)
    }
}
