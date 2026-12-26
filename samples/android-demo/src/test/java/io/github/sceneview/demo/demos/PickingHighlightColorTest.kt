package io.github.sceneview.demo.demos

import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.demos.internal.PickingStageMath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Pins distinct visual channels for part picking vs collision flash (#4031, #3960):
 * neither light nor dark highlight tones overlap SceneView's default [SceneViewColors.Ramp4]
 * or the warm amber-coral collision flash colour.
 */
class PickingHighlightColorTest {

    @Test
    fun `pick highlight and collision flash colours are visually distinct`() {
        assertFalse(SceneViewColors.Highlight in SceneViewColors.Ramp4)
        for (isDark in listOf(false, true)) {
            assertNotEquals(
                PickingStageMath.pickHighlightColor(isDark),
                PickingStageMath.collisionFlashColor(isDark),
            )
        }
    }
}
