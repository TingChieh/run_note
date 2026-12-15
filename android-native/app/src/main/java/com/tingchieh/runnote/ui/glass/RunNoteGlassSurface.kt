package com.tingchieh.runnote.ui.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.tingchieh.runnote.ui.components.RunNoteCardDefaults
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Unified Liquid Glass surface for RunNote Android floating chrome, live map overlays, and lenses.
 *
 * Automatically routes across [GlassTier.FullOptical] (API 33+ Snell's-law AGSL refraction +
 * chromatic dispersion + `-120°` double-rim specular + optical blur), [GlassTier.BlurOnly]
 * (API 31–32 native blur + specular rim), [GlassTier.SpecularFallback] (API 29–30 and Robolectric),
 * and [GlassTier.Solid] (power save or user-disabled glass).
 *
 * Callers in `map/` may pass explicit [baseColor], [contentColor], and [borderColor] so map code
 * never reads dynamic `MaterialTheme.colorScheme`.
 */
@Composable
fun RunNoteGlassSurface(
    recipe: GlassRecipe,
    shape: Shape,
    modifier: Modifier = Modifier,
    baseColor: Color? = null,
    contentColor: Color? = null,
    borderColor: Color? = null,
    tintAccent: Color? = null,
    shadowElevation: Dp = RunNoteTheme.androidElevation.level2,
    cornerRadiusHint: Dp = RunNoteTheme.dimens.glassDockHeight,
    opticalStrength: Float = 1f,
    lightShift: Float = 0f,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = RunNoteTheme.isDark
    val tier = RunNoteTheme.glassTier
    val glassTokens = RunNoteTheme.glass
    val backdropState = LocalGlassBackdropState.current
    val useBackdropPass = tier.usesLiveBackdrop && backdropState != null
    // Without an ancestor RunNoteGlassBackdropHost, live refraction has no opaque backdrop layer to
    // cover the container elevation shadow, so degrade cleanly to SpecularFallback opacity.
    val specTier = if (tier.usesLiveBackdrop && backdropState == null) GlassTier.SpecularFallback else tier
    val spec = recipe.resolveSpec(darkTheme = isDark, tier = specTier)
    val strength = opticalStrength.coerceIn(0f, 1.35f)
    val alphaScale = opticalStrength.coerceIn(0f, 1f)

    val resolvedBase = baseColor ?: if (spec.useSurfaceAsBase) {
        MaterialTheme.colorScheme.surface
    } else {
        RunNoteCardDefaults.containerColor()
    }
    val resolvedContent = contentColor ?: MaterialTheme.colorScheme.onSurface
    val resolvedBorder = borderColor ?: MaterialTheme.colorScheme.outlineVariant
    val density = LocalDensity.current
    val shaderHandle = remember { GlassShaderHandle() }

    var positionInWindow by remember { mutableStateOf(Offset.Zero) }
    var measuredSize by remember { mutableStateOf(IntSize.Zero) }

    val rimBrush = remember(isDark, tier, resolvedBorder, tintAccent, recipe, alphaScale) {
        if (tier == GlassTier.Solid) {
            null
        } else {
            val rimScale = if (recipe == GlassRecipe.Loupe) alphaScale else 1f
            val topAlpha = (if (recipe == GlassRecipe.Loupe) {
                if (isDark) 0.80f else 1.0f
            } else if (isDark) {
                glassTokens.rimTopAlphaDark
            } else {
                glassTokens.rimTopAlphaLight
            }) * rimScale
            val midAlpha = (if (isDark) glassTokens.rimMidAlphaDark else glassTokens.rimMidAlphaLight) * rimScale
            val botAlpha = (if (isDark) glassTokens.rimBottomAlphaDark else glassTokens.rimBottomAlphaLight) * rimScale
            val topColor = when {
                tintAccent != null && recipe == GlassRecipe.Loupe ->
                    compositeGlassOver(Color.White, tintAccent, if (isDark) 0.58f else 0.86f).copy(alpha = topAlpha)
                tintAccent != null && recipe == GlassRecipe.Lens ->
                    compositeGlassOver(Color.White, tintAccent, if (isDark) 0.45f else 0.78f).copy(alpha = topAlpha)
                else -> Color.White.copy(alpha = topAlpha)
            }
            // Crisp diagonal rim: bright top-left highlight -> soft neutral mid -> subtle glass edge bottom-right.
            val bottomColor = if (isDark) {
                Color.White.copy(alpha = botAlpha * if (recipe == GlassRecipe.Loupe) 0.65f else 0.55f)
            } else {
                resolvedBorder.copy(alpha = ((botAlpha + 0.52f) * rimScale).coerceAtMost(1f))
            }
            val tailFactor = if (recipe == GlassRecipe.Loupe) 0.56f else 0.42f
            Brush.linearGradient(
                colors = listOf(
                    topColor,
                    Color.White.copy(alpha = midAlpha),
                    bottomColor,
                    Color.White.copy(alpha = topAlpha * tailFactor),
                ),
            )
        }
    }

    val specularBrush = remember(isDark, tier, useBackdropPass, recipe, alphaScale) {
        if (tier == GlassTier.Solid) {
            null
        } else {
            // Keep overlay sheen whisper-thin on FullOptical when live AGSL is active because
            // AGSL already renders the physically accurate -120° double-rim specular light.
            val scale = when {
                recipe == GlassRecipe.Loupe && useBackdropPass && tier == GlassTier.FullOptical -> 0.30f * alphaScale
                recipe == GlassRecipe.Loupe -> alphaScale
                useBackdropPass && tier == GlassTier.FullOptical -> 0.45f
                else -> 1.0f
            }
            val peak = (if (isDark) glassTokens.specularPeakAlphaDark else glassTokens.specularPeakAlphaLight) * scale
            val tailSpec = if (recipe == GlassRecipe.Loupe) 0.44f else 0.38f
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = peak),
                    Color.Transparent,
                    Color.Transparent,
                    Color.White.copy(alpha = peak * tailSpec),
                ),
            )
        }
    }

    val renderEffect = if (
        useBackdropPass &&
        measuredSize.width > 0 &&
        measuredSize.height > 0
    ) {
        val blurPx = with(density) { spec.blur.toPx() }
        val bezelPx = with(density) { spec.bezel.toPx() }
        val refractionPx = with(density) { spec.refraction.toPx() } * strength
        val magnification = spec.magnification * strength
        val chroma = spec.chroma * strength
        val saturation = 1f + (spec.saturation - 1f) * alphaScale
        val specular = spec.specular * alphaScale
        val specularWidthPx = with(density) { RunNoteTheme.borders.rule.toPx() }
        val cornerPx = with(density) { cornerRadiusHint.toPx() }
            .coerceAtMost(minOf(measuredSize.width, measuredSize.height) / 2f)
        remember(
            tier,
            measuredSize,
            cornerPx,
            blurPx,
            bezelPx,
            refractionPx,
            magnification,
            chroma,
            saturation,
            specular,
            specularWidthPx,
            lightShift,
            isDark,
        ) {
            createGlassRenderEffect(
                tier = tier,
                shaderHandle = shaderHandle,
                widthPx = measuredSize.width.toFloat(),
                heightPx = measuredSize.height.toFloat(),
                cornerRadiusPx = cornerPx,
                blurPx = blurPx,
                bezelPx = bezelPx,
                refractionPx = refractionPx,
                magnification = magnification,
                chroma = chroma,
                saturation = saturation,
                specular = specular,
                specularWidthPx = specularWidthPx,
                isDark = isDark,
                lightShift = lightShift,
            )
        }
    } else {
        null
    }

    // A resting lens sits inside another glass surface, so a drop shadow would show through as a
    // grey cast; an active lifted Loupe scales its floating shadow smoothly with opticalStrength.
    val effectiveShadow = when (recipe) {
        GlassRecipe.Lens -> RunNoteTheme.androidElevation.level0
        GlassRecipe.Loupe -> shadowElevation * alphaScale
        else -> shadowElevation
    }

    val borderStrokeWidth = if (recipe == GlassRecipe.Loupe && tier != GlassTier.Solid) {
        RunNoteTheme.borders.hairline * 1.25f
    } else {
        RunNoteTheme.borders.hairline
    }

    val borderModifier = if (rimBrush != null) {
        Modifier.border(
            border = BorderStroke(borderStrokeWidth, rimBrush),
            shape = shape,
        )
    } else {
        Modifier.border(
            border = BorderStroke(RunNoteTheme.borders.hairline, resolvedBorder),
            shape = shape,
        )
    }

    val tintColor = if ((recipe == GlassRecipe.Lens || recipe == GlassRecipe.Loupe) && tintAccent != null) {
        val accentAlpha = if (recipe == GlassRecipe.Loupe) {
            if (isDark) 0.14f else 0.10f
        } else if (isDark) {
            glassTokens.lensAccentAlphaDark
        } else {
            glassTokens.lensAccentAlphaLight
        }
        val effectiveTintAlpha = if (recipe == GlassRecipe.Loupe) spec.tintAlpha * alphaScale else spec.tintAlpha
        if (tier == GlassTier.Solid) {
            tintAccent.copy(alpha = accentAlpha)
        } else {
            compositeGlassOver(tintAccent, resolvedBase, accentAlpha).copy(alpha = effectiveTintAlpha)
        }
    } else {
        resolvedBase.copy(alpha = spec.tintAlpha)
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                positionInWindow = coords.positionInWindow()
                measuredSize = coords.size
            }
            .shadow(
                elevation = effectiveShadow,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.24f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.30f),
            )
            .clip(shape),
        contentAlignment = contentAlignment,
    ) {
        // Layer 1 & 2: Live GPU backdrop slice with optical blur + API 33+ Snell's-law AGSL refraction.
        if (useBackdropPass) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        this.renderEffect = renderEffect
                        clip = true
                    }
                    .drawBehind {
                        // Subscribe draw pass to live scroll/camera changes without triggering recomposition.
                        backdropState.readInvalidation()
                        if (backdropState.recorded) {
                            val dx = backdropState.hostPositionInWindow.x - positionInWindow.x
                            val dy = backdropState.hostPositionInWindow.y - positionInWindow.y
                            translate(left = dx, top = dy) {
                                drawLayer(backdropState.graphicsLayer)
                            }
                        }
                    },
            )
        }

        // Layer 3 & 4: Translucent warm tint veil + subtle directional specular sheen + Fresnel rim.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(tintColor)
                .let { base ->
                    if (specularBrush != null) base.background(specularBrush) else base
                }
                .then(borderModifier),
        )

        CompositionLocalProvider(LocalContentColor provides resolvedContent) {
            content()
        }
    }
}
