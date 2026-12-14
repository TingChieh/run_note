package com.tingchieh.runnote.glass

import androidx.compose.ui.graphics.Color
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.glass.GlassRecipe
import com.tingchieh.runnote.ui.glass.GlassTier
import com.tingchieh.runnote.ui.glass.compositeGlassOver
import com.tingchieh.runnote.ui.glass.resolveGlassTier
import com.tingchieh.runnote.ui.glass.resolveSpec
import com.tingchieh.runnote.ui.glass.supportsRealTimeGlassBlur
import com.tingchieh.runnote.ui.theme.DynamicColorValidator
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.mergeHybridDynamicColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GlassEngineTest {

    @Test
    fun resolvesGlassTierAcrossAndroidVersionsAndOverrides() {
        assertEquals(
            GlassTier.FullOptical,
            resolveGlassTier(sdkInt = 35, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.FullOptical,
            resolveGlassTier(sdkInt = 33, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.BlurOnly,
            resolveGlassTier(sdkInt = 32, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.BlurOnly,
            resolveGlassTier(sdkInt = 31, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.SpecularFallback,
            resolveGlassTier(sdkInt = 30, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.SpecularFallback,
            resolveGlassTier(sdkInt = 29, useLiquidGlass = true, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.SpecularFallback,
            resolveGlassTier(sdkInt = 35, useLiquidGlass = true, powerSaveMode = false, isRobolectric = true),
        )
        assertEquals(
            GlassTier.Solid,
            resolveGlassTier(sdkInt = 35, useLiquidGlass = false, powerSaveMode = false, isRobolectric = false),
        )
        assertEquals(
            GlassTier.Solid,
            resolveGlassTier(sdkInt = 35, useLiquidGlass = true, powerSaveMode = true, isRobolectric = false),
        )

        assertTrue(supportsRealTimeGlassBlur(31))
        assertTrue(supportsRealTimeGlassBlur(35))
        assertFalse(supportsRealTimeGlassBlur(30))
        assertFalse(supportsRealTimeGlassBlur(29))

        val loupeFull = GlassRecipe.Loupe.resolveSpec(darkTheme = false, tier = GlassTier.FullOptical)
        assertTrue(loupeFull.magnification > 0.05f)
        assertTrue(loupeFull.refraction.value > 0f)
        val loupeSolid = GlassRecipe.Loupe.resolveSpec(darkTheme = false, tier = GlassTier.Solid)
        assertEquals(0f, loupeSolid.magnification, 0.0001f)
        assertEquals(1f, loupeSolid.tintAlpha, 0.0001f)
    }

    @Test
    fun worstCaseCompositedGlassContrastMeetsWcagAaAcrossBrandAndDynamicFixtures() {
        val fixtures = listOf("blue", "purple", "orange", "monochrome")
        val recipes = listOf(
            GlassRecipe.Dock,
            GlassRecipe.Chrome,
            GlassRecipe.MapOverlay,
        )
        val tiers = listOf(
            GlassTier.FullOptical,
            GlassTier.BlurOnly,
            GlassTier.SpecularFallback,
            GlassTier.Solid,
        )

        for (darkTheme in listOf(false, true)) {
            val brand = RunNoteBrandScheme.colorScheme(darkTheme)
            val schemes = buildList {
                add("brand" to brand)
                for (name in fixtures) {
                    val dynamic = ScreenshotBaselineSupport.loadDynamicFixtureScheme(name, darkTheme)
                    add("dynamic-$name" to mergeHybridDynamicColorScheme(brand, dynamic))
                }
            }
            val fixed = com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes.forTheme(darkTheme)
            // Extreme opposing-polarity backdrop applies to Solid & SpecularFallback tiers; live
            // refractive tiers (FullOptical / BlurOnly) are verified across all real theme-matched
            // RunNote backdrops (page, card face, elevated container, and map canvas).
            val extremeBackdrop = if (darkTheme) Color.White else Color.Black

            for ((label, scheme) in schemes) {
                val realBackdrops = listOf(
                    "surface" to scheme.surface,
                    "card" to DynamicColorValidator.cardSurface(scheme, darkTheme),
                    "containerHighest" to scheme.surfaceContainerHighest,
                    "map" to fixed.mapLocalBackground,
                )
                for (tier in tiers) {
                    for (recipe in recipes) {
                        val spec = recipe.resolveSpec(darkTheme = darkTheme, tier = tier)
                        val base = if (spec.useSurfaceAsBase) {
                            scheme.surface
                        } else {
                            DynamicColorValidator.cardSurface(scheme, darkTheme)
                        }
                        if (!tier.usesLiveBackdrop) {
                            val composited = compositeGlassOver(
                                foreground = base,
                                background = extremeBackdrop,
                                alpha = spec.tintAlpha,
                            )
                            val primaryTextContrast = DynamicColorValidator.contrastRatio(scheme.onSurface, composited)
                            assertTrue(
                                "onSurface contrast $primaryTextContrast < 4.5 for $label dark=$darkTheme tier=$tier recipe=$recipe",
                                primaryTextContrast >= DynamicColorValidator.MIN_TEXT_CONTRAST,
                            )
                        }

                        for ((bgName, bgColor) in realBackdrops) {
                            val composited = compositeGlassOver(
                                foreground = base,
                                background = bgColor,
                                alpha = spec.tintAlpha,
                            )
                            val primaryContrast = DynamicColorValidator.contrastRatio(scheme.onSurface, composited)
                            assertTrue(
                                "onSurface over $bgName contrast $primaryContrast < 4.5 for $label dark=$darkTheme tier=$tier recipe=$recipe",
                                primaryContrast >= DynamicColorValidator.MIN_TEXT_CONTRAST,
                            )
                            val mutedContrast = DynamicColorValidator.contrastRatio(scheme.onSurfaceVariant, composited)
                            assertTrue(
                                "onSurfaceVariant over $bgName contrast $mutedContrast < 4.5 for $label dark=$darkTheme tier=$tier recipe=$recipe",
                                mutedContrast >= DynamicColorValidator.MIN_TEXT_CONTRAST,
                            )
                        }
                    }
                }
            }
        }
    }
}
