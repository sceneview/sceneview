package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowDemoResetTest {

    @Test
    fun resetRestoresDefaultStageModeAndSliders() {
        val state = ContactShadowDemoState()
        assertEquals(ContactShadowSurfaceMode.Floor, state.surfaceMode)
        assertTrue(state.shadowsEnabled)
        assertFalse(state.motionEnabled)
        assertEquals(CONTACT_DEFAULT_INTENSITY, state.intensity, 1e-6f)
        assertEquals(0f, state.manualHeightMeters, 1e-6f)

        state.surfaceMode = ContactShadowSurfaceMode.Wall
        state.shadowsEnabled = false
        state.motionEnabled = true
        state.intensity = 0.42f
        state.manualHeightMeters = 0.11f

        state.recenter()
        assertEquals(1, state.cameraHomeGeneration)
        assertEquals(ContactShadowSurfaceMode.Wall, state.surfaceMode)
        assertFalse(state.shadowsEnabled)
        assertTrue(state.motionEnabled)

        state.reset()

        assertEquals(ContactShadowSurfaceMode.Floor, state.surfaceMode)
        assertTrue(state.shadowsEnabled)
        assertFalse(state.motionEnabled)
        assertEquals(CONTACT_DEFAULT_INTENSITY, state.intensity, 1e-6f)
        assertEquals(0f, state.manualHeightMeters, 1e-6f)
        assertEquals(2, state.cameraHomeGeneration)
    }
}
