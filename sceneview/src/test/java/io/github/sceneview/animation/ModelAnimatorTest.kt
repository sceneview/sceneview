package io.github.sceneview.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** [ModelAnimator] on a model that applies every change at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelAnimatorTest {

    private class Model : AnimatableModel {
        val walk = ModelAnimation(this, "walk", 0, 2f, 10)
        val run = ModelAnimation(this, "run", 1, 4f, 10)
        override fun getAnimation(animationIndex: Int) = listOf(walk, run)[animationIndex]
        override fun getAnimationCount() = 2
        override fun applyAnimationChange(animation: ModelAnimation) = true
    }

    private val model = Model()

    @Test
    fun `animate respects the requested repeat mode`() {
        assertEquals(0, shadowOf(model.animate(repeat = false)).actualRepeatCount)
        assertEquals(android.animation.ValueAnimator.INFINITE, shadowOf(model.animate(repeat = true)).actualRepeatCount)
    }

    @Test
    fun `several animations share the longest duration`() {
        val animator = ModelAnimator.ofAllAnimations(model)

        assertEquals(4000L, animator.duration)
        animator.setCurrentFraction(0.25f)
        assertEquals("a quarter of its own 2 s", 0.5f, model.walk.getTimePosition(), 0f)
        assertEquals("a quarter of its own 4 s", 1f, model.run.getTimePosition(), 0f)
    }

    @Test
    fun `seconds, frames and fractions reach the same position`() {
        ModelAnimator.ofAnimationTime(model, "walk", 0f, 1.5f).setCurrentFraction(1f)
        assertEquals(1.5f, model.walk.getTimePosition(), 0f)
        ModelAnimator.ofAnimationFrame(model, "walk", 0, 5).setCurrentFraction(1f)
        assertEquals(0.5f, model.walk.getTimePosition(), 0f)
        ModelAnimator.ofAnimationFraction(model, "walk", 0f, 0.75f).setCurrentFraction(1f)
        assertEquals(1.5f, model.walk.getTimePosition(), 0f)
    }

    @Test
    fun `cancelling puts the animation back to its start`() {
        val animator = ModelAnimator.ofAnimation(model, "walk")
        animator.start()
        animator.currentPlayTime = 500L
        assertEquals(0.5f, model.walk.getTimePosition(), 0f)

        animator.cancel()

        assertEquals(0f, model.walk.getTimePosition(), 0f)
    }

    @Test
    fun `starting an animator cancels the one that drives the same animation in the same unit`() {
        val walk = ModelAnimator.ofAnimation(model, "walk").apply { start() }
        val run = ModelAnimator.ofAnimation(model, "run").apply { start() }
        assertTrue(walk.isStarted)

        val walkAgain = ModelAnimator.ofAnimationTime(model, "walk", 0f, 1f).apply { start() }

        assertFalse(walk.isStarted)
        assertTrue(run.isStarted)
        run.cancel()
        walkAgain.cancel()
    }

    @Test
    fun `an unknown name fails with that name`() {
        val error = assertThrows(IllegalArgumentException::class.java) { ModelAnimator.ofAnimation(model, "swim") }
        assertEquals("Animation 'swim' not found in model", error.message)
    }
}
