package io.github.sceneview.demo.ui.viewer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapPolicyTest {
    @Test fun `home and within ten percent close in regardless of manual or automatic orbit angle`() {
        // Azimuth is deliberately absent: a manual orbit or automatic turntable retains its home framing.
        assertTrue(shouldCloseUp(4f, 4f, 0f, false))
        assertTrue(shouldCloseUp(4.39f, 4f, 0f, false))
        assertTrue(shouldCloseUp(3.61f, 4f, 0f, false))
    }
    @Test fun `pinch beyond ten percent or pan beyond one percent returns home`() {
        assertFalse(shouldCloseUp(4.401f, 4f, 0f, false))
        assertFalse(shouldCloseUp(3.599f, 4f, 0f, false))
        assertTrue(shouldCloseUp(4f, 4f, 0.04f, false))
        assertFalse(shouldCloseUp(4f, 4f, 0.041f, false))
    }
    @Test fun `second tap always returns home even if first flight was interrupted`() {
        assertFalse(shouldCloseUp(4f, 4f, 0f, true))
        assertFalse(shouldCloseUp(3.9f, 4f, 0f, true))
    }
    @Test fun `decision scales with model framing`() {
        assertTrue(shouldCloseUp(0.109f, 0.1f, 0.001f, false))
        assertFalse(shouldCloseUp(0.111f, 0.1f, 0f, false))
        assertTrue(shouldCloseUp(109f, 100f, 1f, false))
        assertFalse(shouldCloseUp(100f, 100f, 1.01f, false))
    }
    @Test fun `invalid framing never requests a close up`() {
        assertFalse(shouldCloseUp(0f, 0f, 0f, false))
        assertFalse(shouldCloseUp(4f, Float.NaN, 0f, false))
        assertFalse(shouldCloseUp(Float.NaN, 4f, 0f, false))
        assertFalse(shouldCloseUp(4f, Float.POSITIVE_INFINITY, 0f, false))
        assertFalse(shouldCloseUp(4f, 4f, Float.NaN, false))
    }
}
