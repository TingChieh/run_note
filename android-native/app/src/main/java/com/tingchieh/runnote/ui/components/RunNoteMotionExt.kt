package com.tingchieh.runnote.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import com.tingchieh.runnote.ui.theme.RunNoteTheme

/**
 * Shared Editorial Bento motion curves and transition factories built strictly on [RunNoteTheme.motion]
 * tokens and honoring [RunNoteTheme.reduceMotion] everywhere.
 */
object RunNoteMotionSpecs {
    /** Material 3 emphasized decelerate curve for page and panel entrances. */
    val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

    /** Material 3 emphasized accelerate curve for crisp exits. */
    val emphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    /** Material 3 standard easing for balanced in-place transitions. */
    val standardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun <T> tactilePressSpring() = spring<T>(
        dampingRatio = 0.68f,
        stiffness = 560f,
    )

    fun <T> dataBarSpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 280f,
    )

    fun expandVerticalEnter(reduceMotion: Boolean, durationMs: Int = RunNoteTheme.motion.destinationFadeMs): EnterTransition =
        if (reduceMotion) {
            EnterTransition.None
        } else {
            expandVertically(
                animationSpec = tween(durationMillis = durationMs, easing = emphasizedDecelerate),
            ) + fadeIn(
                animationSpec = tween(durationMillis = durationMs, easing = standardEasing),
            )
        }

    fun shrinkVerticalExit(reduceMotion: Boolean, durationMs: Int = RunNoteTheme.motion.chartSelectionMs): ExitTransition =
        if (reduceMotion) {
            ExitTransition.None
        } else {
            shrinkVertically(
                animationSpec = tween(durationMillis = durationMs, easing = emphasizedAccelerate),
            ) + fadeOut(
                animationSpec = tween(durationMillis = durationMs, easing = standardEasing),
            )
        }

    fun floatingChromeEnter(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) {
            EnterTransition.None
        } else {
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = RunNoteTheme.motion.fabExpressiveDampingRatio,
                    stiffness = RunNoteTheme.motion.fabExpressiveStiffness,
                ),
            ) { it / 2 } + scaleIn(
                initialScale = 0.90f,
                animationSpec = spring(
                    dampingRatio = RunNoteTheme.motion.fabExpressiveDampingRatio,
                    stiffness = RunNoteTheme.motion.fabExpressiveStiffness,
                ),
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = RunNoteTheme.motion.destinationFadeMs,
                    easing = standardEasing,
                ),
            )
        }

    fun floatingChromeExit(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) {
            ExitTransition.None
        } else {
            slideOutVertically(
                animationSpec = tween(
                    durationMillis = RunNoteTheme.motion.chartSelectionMs,
                    easing = emphasizedAccelerate,
                ),
            ) { it / 2 } + scaleOut(
                targetScale = 0.90f,
                animationSpec = tween(
                    durationMillis = RunNoteTheme.motion.chartSelectionMs,
                    easing = emphasizedAccelerate,
                ),
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = RunNoteTheme.motion.chartSelectionMs,
                    easing = standardEasing,
                ),
            )
        }

    /** Horizontal slide + crossfade for temporal or step changes (direction > 0 advances forward). */
    fun <T> AnimatedContentTransitionScope<T>.directionalSlideFade(
        forward: Boolean,
        reduceMotion: Boolean,
        durationMs: Int = RunNoteTheme.motion.destinationFadeMs,
    ): ContentTransform {
        if (reduceMotion) return EnterTransition.None togetherWith ExitTransition.None
        val dir = if (forward) 1 else -1
        val enter = slideInHorizontally(
            animationSpec = tween(durationMillis = durationMs, easing = emphasizedDecelerate),
        ) { (it / 5) * dir } + fadeIn(
            animationSpec = tween(durationMillis = durationMs, easing = standardEasing),
        )
        val exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = (durationMs * 0.8f).toInt(), easing = emphasizedAccelerate),
        ) { -(it / 6) * dir } + fadeOut(
            animationSpec = tween(durationMillis = (durationMs * 0.8f).toInt(), easing = standardEasing),
        )
        return enter togetherWith exit
    }

    /** Subtle fade + micro-lift for in-place text/number readout changes. */
    fun <T> AnimatedContentTransitionScope<T>.readoutCrossfade(
        reduceMotion: Boolean,
        durationMs: Int = RunNoteTheme.motion.chartSelectionMs,
    ): ContentTransform {
        if (reduceMotion) return EnterTransition.None togetherWith ExitTransition.None
        return (fadeIn(tween(durationMs, easing = standardEasing)) +
            slideInVertically(tween(durationMs, easing = emphasizedDecelerate)) { it / 4 }) togetherWith
            fadeOut(tween((durationMs * 0.75f).toInt(), easing = standardEasing))
    }
}

/**
 * Restrained tactile press scale (`1.0 -> pressedScale -> 1.0`) for clickable cards, buttons, and
 * floating pills. At rest the scale is exactly `1f`, keeping screenshots pixel-identical.
 */
fun Modifier.runNotePressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.975f,
): Modifier = composed {
    val reduceMotion = RunNoteTheme.reduceMotion
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) pressedScale else 1f,
        animationSpec = if (reduceMotion) snap() else RunNoteMotionSpecs.tactilePressSpring(),
        label = "rn_press_scale",
    )
    if (scale == 1f) {
        this
    } else {
        this.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
}
