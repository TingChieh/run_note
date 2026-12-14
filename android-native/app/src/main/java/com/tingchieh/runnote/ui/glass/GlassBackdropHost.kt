package com.tingchieh.runnote.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/** Shared live-backdrop texture recorded once per frame by [RunNoteGlassBackdropHost]. */
@Stable
class GlassBackdropState internal constructor(
    internal val graphicsLayer: GraphicsLayer,
    private val invalidationReader: () -> Any?,
) {
    internal var hostPositionInWindow by mutableStateOf(Offset.Zero)
    internal var recorded by mutableStateOf(false)

    /** Reading inside a DrawScope subscribes that draw pass to scroll/camera changes without recomposition. */
    internal fun readInvalidation(): Any? = invalidationReader()
}

val LocalGlassBackdropState = compositionLocalOf<GlassBackdropState?> { null }

/**
 * Splits a screen into a live [backdropContent] layer and a sibling [overlayContent] layer so any
 * [RunNoteGlassSurface] in [overlayContent] can sample and refract [backdropContent] in a single
 * GPU pass with zero feedback loop. On [GlassTier.SpecularFallback] and [GlassTier.Solid], no
 * offscreen [GraphicsLayer] capture is performed.
 *
 * Pass [invalidationSignal] (for example, a scroll offset reader) so sibling GPU `RenderEffect`
 * layers redraw immediately on every scroll frame across all Android GPU drivers.
 */
@Composable
fun RunNoteGlassBackdropHost(
    modifier: Modifier = Modifier,
    invalidationSignal: () -> Any? = { null },
    captureEnabled: Boolean = true,
    backdropContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit,
) {
    val tier = RunNoteTheme.glassTier
    val graphicsLayer = rememberGraphicsLayer()
    val latestSignal by rememberUpdatedState(invalidationSignal)
    val backdropState = remember(graphicsLayer) {
        GlassBackdropState(graphicsLayer) { latestSignal() }
    }
    val activeCapture = tier.usesLiveBackdrop && captureEnabled

    Box(modifier = modifier, propagateMinConstraints = true) {
        val backdropModifier = if (activeCapture) {
            Modifier
                .onGloballyPositioned { coords ->
                    backdropState.hostPositionInWindow = coords.positionInWindow()
                }
                .drawWithContent {
                    // Subscribe backdrop recording to live scroll/camera invalidation too.
                    backdropState.readInvalidation()
                    if (size.width > 0f && size.height > 0f) {
                        graphicsLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        backdropState.recorded = true
                        drawLayer(graphicsLayer)
                    } else {
                        drawContent()
                    }
                }
        } else {
            Modifier
        }

        Box(modifier = backdropModifier, propagateMinConstraints = true, content = backdropContent)

        val provided = if (activeCapture) backdropState else null
        CompositionLocalProvider(LocalGlassBackdropState provides provided) {
            Box(modifier = Modifier.matchParentSize(), content = overlayContent)
        }
    }
}

/**
 * Paints the exact window-aligned slice of [parentBackdrop] inside a nested [RunNoteGlassBackdropHost]
 * so a swollen [GlassRecipe.Loupe] overhanging the control still refracts live page or map pixels
 * outside the control's rim with zero transparent gaps.
 */
@Composable
fun GlassParentBackdropSlice(
    parentBackdrop: GlassBackdropState?,
    modifier: Modifier = Modifier,
) {
    if (parentBackdrop == null) return
    var slicePos by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .clipToBounds()
            .onGloballyPositioned { slicePos = it.positionInWindow() }
            .drawBehind {
                parentBackdrop.readInvalidation()
                if (parentBackdrop.recorded) {
                    val dx = parentBackdrop.hostPositionInWindow.x - slicePos.x
                    val dy = parentBackdrop.hostPositionInWindow.y - slicePos.y
                    translate(left = dx, top = dy) {
                        drawLayer(parentBackdrop.graphicsLayer)
                    }
                }
            },
    )
}
