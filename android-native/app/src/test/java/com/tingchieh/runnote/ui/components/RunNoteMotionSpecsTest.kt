package com.tingchieh.runnote.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunNoteMotionSpecsTest {

    @Test
    fun reduceMotionReturnsNoneTransitions() {
        assertEquals(EnterTransition.None, RunNoteMotionSpecs.expandVerticalEnter(reduceMotion = true))
        assertEquals(ExitTransition.None, RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion = true))
        assertEquals(EnterTransition.None, RunNoteMotionSpecs.floatingChromeEnter(reduceMotion = true))
        assertEquals(ExitTransition.None, RunNoteMotionSpecs.floatingChromeExit(reduceMotion = true))
    }

    @Test
    fun normalMotionReturnsActiveTransitions() {
        assertNotEquals(EnterTransition.None, RunNoteMotionSpecs.expandVerticalEnter(reduceMotion = false))
        assertNotEquals(ExitTransition.None, RunNoteMotionSpecs.shrinkVerticalExit(reduceMotion = false))
        assertNotEquals(EnterTransition.None, RunNoteMotionSpecs.floatingChromeEnter(reduceMotion = false))
        assertNotEquals(ExitTransition.None, RunNoteMotionSpecs.floatingChromeExit(reduceMotion = false))
    }

    @Test
    fun easingCurvesHaveExpectedBoundariesAndShape() {
        val curves = listOf(
            RunNoteMotionSpecs.emphasizedDecelerate,
            RunNoteMotionSpecs.emphasizedAccelerate,
            RunNoteMotionSpecs.standardEasing,
        )
        curves.forEach { easing ->
            assertEquals(0f, easing.transform(0f), 1e-4f)
            assertEquals(1f, easing.transform(1f), 1e-4f)
        }
        assertTrue(
            "emphasizedDecelerate should reach > 0.5 well before midpoint",
            RunNoteMotionSpecs.emphasizedDecelerate.transform(0.3f) > 0.5f,
        )
        assertTrue(
            "emphasizedAccelerate should start gradually (< 0.3 at t=0.3)",
            RunNoteMotionSpecs.emphasizedAccelerate.transform(0.3f) < 0.3f,
        )
    }

    @Test
    fun springSpecsStayWithinRestrainedDampingBounds() {
        val press = RunNoteMotionSpecs.tactilePressSpring<Float>()
        val bar = RunNoteMotionSpecs.dataBarSpring<Float>()
        assertTrue("tactilePressSpring dampingRatio should be restrained", press.dampingRatio in 0.6f..0.95f)
        assertTrue("tactilePressSpring stiffness should be responsive", press.stiffness >= 400f)
        assertTrue("dataBarSpring dampingRatio should avoid oscillation", bar.dampingRatio in 0.7f..1.0f)
        assertTrue("dataBarSpring stiffness should be smooth", bar.stiffness in 150f..450f)
    }
}
