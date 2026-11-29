package io.github.sceneview.demo.demos.internal.feel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeelPulseTest {

    @Test
    fun `pulse indents soft material and releases into recovery`() {
        val sim = FeelSimulation(openingEnabled = false)
        val effect = sim.triggerPulse(FeelMaterial.Gel, now = 1_000L)
        assertNotNull(effect)
        assertTrue(sim.isPulsing)
        assertTrue(sim.needsFrames(FeelMaterial.Gel, now = 1_000L, motion = true))

        var t = 1_000L
        repeat(14) {
            t += 16L
            sim.advance(t, startOpening = false)
        }
        val peakDepth = sim.pads[FeelMaterial.Gel.ordinal].depthMm
        assertTrue("Expected gel to indent under drop test, got $peakDepth", peakDepth > 2f)

        // Advance past PULSE_HOLD_MILLIS so the pulse releases and fires the gel wave.
        sim.advance(1_000L + FeelSimulation.PULSE_HOLD_MILLIS + 16L, startOpening = false)
        assertFalse(sim.isPulsing)
        assertTrue(sim.gelReleasedAt >= 1_000L + FeelSimulation.PULSE_HOLD_MILLIS)
    }

    @Test
    fun `pulse on rigid material fires click haptic and ripple without holding`() {
        val sim = FeelSimulation(openingEnabled = false)
        val effect = sim.triggerPulse(FeelMaterial.BrushedSteel, now = 2_000L)
        assertEquals(FeelPrimitive.Click, effect?.pulses?.firstOrNull()?.kind)
        assertFalse(sim.isPulsing)
        assertEquals(2_000L, sim.contactMillis[FeelMaterial.BrushedSteel.ordinal])
    }
}
