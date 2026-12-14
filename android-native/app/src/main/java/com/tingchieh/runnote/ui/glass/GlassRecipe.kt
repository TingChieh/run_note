package com.tingchieh.runnote.ui.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.ui.theme.generated.RunNoteAndroidElevation
import com.tingchieh.runnote.ui.theme.generated.RunNoteDimens
import com.tingchieh.runnote.ui.theme.generated.RunNoteGlassTokens

/**
 * Optical recipe chosen per floating surface role, porting RunNote Web's crystal Liquid Glass
 * optics (`frontend/src/lib/styles/liquid-glass-settings.ts`):
 * - [Dock]: floating bottom navigation dock (crystal clarity, light optical blur, bold Snell bezel refraction).
 * - [Chrome]: menus & snackbars (higher frost and tint for long text legibility with gentle edge refraction).
 * - [MapOverlay]: floating controls over live TextureView maps (rich bezel refraction + chromatic rim).
 * - [Lens]: resting active nav capsule / segment indicator (soft frost + subtle rim glint so labels stay sharp).
 * - [Loupe]: active press-and-drag magnifying glass droplet floating over controls (crystal clear,
 *   strong Snell bezel bend, central dome magnification, vivid RGB chromatic rim, and bright double-rim specular).
 */
enum class GlassRecipe {
    Dock,
    Chrome,
    MapOverlay,
    Lens,
    Loupe,
}

@Immutable
data class GlassRecipeSpec(
    val blur: Dp,
    val bezel: Dp,
    val refraction: Dp,
    val magnification: Float,
    val chroma: Float,
    val saturation: Float,
    val specular: Float,
    val tintAlpha: Float,
    val useSurfaceAsBase: Boolean,
)

fun GlassRecipe.resolveSpec(darkTheme: Boolean, tier: GlassTier): GlassRecipeSpec {
    val zeroDp = RunNoteAndroidElevation.level0
    if (tier == GlassTier.Solid) {
        return GlassRecipeSpec(
            blur = zeroDp,
            bezel = zeroDp,
            refraction = zeroDp,
            magnification = 0f,
            chroma = 0f,
            saturation = 1f,
            specular = 0f,
            tintAlpha = 1f,
            useSurfaceAsBase = this == GlassRecipe.Chrome,
        )
    }
    val fallbackAlpha = if (darkTheme) {
        RunNoteGlassTokens.fallbackTintAlphaDark
    } else {
        RunNoteGlassTokens.fallbackTintAlphaLight
    }
    return when (this) {
        GlassRecipe.Dock -> GlassRecipeSpec(
            blur = RunNoteDimens.glassBlurDock,
            bezel = RunNoteDimens.glassBezelDock,
            refraction = RunNoteDimens.glassRefractionDock,
            magnification = 0.035f,
            chroma = RunNoteGlassTokens.chromaLens * 0.85f,
            saturation = RunNoteGlassTokens.saturationDock,
            specular = 0.82f,
            tintAlpha = if (tier == GlassTier.SpecularFallback) {
                fallbackAlpha
            } else if (darkTheme) {
                RunNoteGlassTokens.dockTintAlphaDark
            } else {
                RunNoteGlassTokens.dockTintAlphaLight
            },
            useSurfaceAsBase = false,
        )
        GlassRecipe.Chrome -> GlassRecipeSpec(
            blur = RunNoteDimens.glassBlurChrome,
            bezel = RunNoteDimens.glassBezelLens,
            refraction = RunNoteDimens.glassRefractionLens * 0.55f,
            magnification = 0.02f,
            chroma = RunNoteGlassTokens.chromaLens * 0.40f,
            saturation = RunNoteGlassTokens.saturationChrome,
            specular = 0.55f,
            tintAlpha = if (tier == GlassTier.SpecularFallback) {
                fallbackAlpha
            } else if (darkTheme) {
                RunNoteGlassTokens.chromeTintAlphaDark
            } else {
                RunNoteGlassTokens.chromeTintAlphaLight
            },
            useSurfaceAsBase = true,
        )
        GlassRecipe.MapOverlay -> GlassRecipeSpec(
            blur = RunNoteDimens.glassBlurMap,
            bezel = RunNoteDimens.glassBezelMap,
            refraction = RunNoteDimens.glassRefractionMap,
            magnification = 0.04f,
            chroma = RunNoteGlassTokens.chromaMap,
            saturation = RunNoteGlassTokens.saturationMap,
            specular = 0.88f,
            tintAlpha = if (tier == GlassTier.SpecularFallback) {
                fallbackAlpha
            } else if (darkTheme) {
                RunNoteGlassTokens.mapTintAlphaDark
            } else {
                RunNoteGlassTokens.mapTintAlphaLight
            },
            useSurfaceAsBase = false,
        )
        GlassRecipe.Lens -> GlassRecipeSpec(
            blur = RunNoteDimens.glassBlurMap,
            bezel = RunNoteDimens.glassBezelLens,
            refraction = RunNoteDimens.glassRefractionLens,
            magnification = 0.035f,
            chroma = RunNoteGlassTokens.chromaLens,
            saturation = RunNoteGlassTokens.saturationLens,
            specular = 0.88f,
            tintAlpha = if (darkTheme) {
                RunNoteGlassTokens.lensSurfaceAlphaDark
            } else {
                RunNoteGlassTokens.lensSurfaceAlphaLight
            },
            useSurfaceAsBase = false,
        )
        GlassRecipe.Loupe -> GlassRecipeSpec(
            blur = zeroDp,
            bezel = RunNoteDimens.glassBezelLens * 0.72f,
            refraction = RunNoteDimens.glassRefractionLens * 1.15f,
            magnification = 0.10f,
            chroma = RunNoteGlassTokens.chromaLens * 1.15f,
            saturation = RunNoteGlassTokens.saturationMap,
            specular = 1.0f,
            tintAlpha = if (tier == GlassTier.SpecularFallback) {
                if (darkTheme) 0.24f else 0.22f
            } else if (darkTheme) {
                0.08f
            } else {
                0.06f
            },
            useSurfaceAsBase = false,
        )
    }
}

/** Alpha-composites an opaque [foreground] at [alpha] over an opaque [background]. */
fun compositeGlassOver(foreground: Color, background: Color, alpha: Float): Color {
    val a = alpha.coerceIn(0f, 1f)
    val inv = 1f - a
    return Color(
        red = foreground.red * a + background.red * inv,
        green = foreground.green * a + background.green * inv,
        blue = foreground.blue * a + background.blue * inv,
        alpha = 1f,
    )
}
