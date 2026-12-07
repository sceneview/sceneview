package io.github.sceneview.demo.ui.viewer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapPolicyTest {
    @Test fun `home and within ten percent close in`() {
        assertTrue(shouldCloseUp(0f, 4f, false))
        assertTrue(shouldCloseUp(0.39f, 4f, false))
        assertTrue(shouldCloseUp(0.4f, 4f, false))
    }
    @Test fun `orbit pan or pinch beyond ten percent returns home`() {
        assertFalse(shouldCloseUp(0.401f, 4f, false))
        assertFalse(shouldCloseUp(2f, 4f, false))
        assertFalse(shouldCloseUp(8f, 4f, false))
    }
    @Test fun `second tap always returns home even if first flight was interrupted`() {
        assertFalse(shouldCloseUp(0f, 4f, true))
        assertFalse(shouldCloseUp(0.1f, 4f, true))
    }
    @Test fun `decision scales with model framing`() {
        assertTrue(shouldCloseUp(0.009f, 0.1f, false))
        assertFalse(shouldCloseUp(0.011f, 0.1f, false))
        assertTrue(shouldCloseUp(9f, 100f, false))
        assertFalse(shouldCloseUp(11f, 100f, false))
    }
    @Test fun `invalid framing never requests a close up`() {
        assertFalse(shouldCloseUp(0f, 0f, false))
        assertFalse(shouldCloseUp(0f, Float.NaN, false))
        assertFalse(shouldCloseUp(Float.NaN, 4f, false))
        assertFalse(shouldCloseUp(0f, Float.POSITIVE_INFINITY, false))
    }
}
