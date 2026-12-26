package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Pins the shadow-intensity slider's value → readout mapping.
 *
 * The bug this guards (#3372): the readout was `"${(factor * 100).toInt()}%"` while the track ran
 * `0f..1.5f`, so the default `1f` printed a flat `100%` with the thumb two thirds along — a
 * percentage claiming to be full at the point the control is only two thirds open. Plain JVM, no
 * Robolectric: the mapping is arithmetic and string formatting, and it should fail in
 * milliseconds rather than behind a Compose renderer.
 */
class ShadowIntensityReadoutTest {

    @Test
    fun readout_is_a_multiplier_not_a_percentage() {
        // The demo opens on 1, two thirds along the track: a percentage would read full there.
        assertEquals(0f..1.5f, SHADOW_INTENSITY_RANGE)
        assertEquals("0.00×", formatShadowIntensityFactor(0f))
        assertEquals("1.00×", formatShadowIntensityFactor(1f))
        assertEquals("1.50×", formatShadowIntensityFactor(1.5f))
    }

    /** Monotonic: dragging right never prints a smaller number. */
    @Test
    fun readout_grows_with_the_value() {
        val printed = (0..100).map {
            formatShadowIntensityFactor(SHADOW_INTENSITY_RANGE.start + it * STEP).dropLast(1)
                .toFloat()
        }
        printed.zipWithNext { a, b ->
            assertTrue("Readout went backwards: $a then $b", b >= a)
        }
    }

    /**
     * Locale-independent, like every other slider readout in the samples: a decimal comma would
     * not round-trip through `toFloat()` for a reader copying the number into code.
     */
    @Test
    fun readout_uses_a_decimal_point_under_a_comma_locale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("1.00×", formatShadowIntensityFactor(1f))
        } finally {
            Locale.setDefault(previous)
        }
    }

    private companion object {
        /** One hundredth of the track, so the sweep lands exactly on both ends. */
        val STEP =
            (SHADOW_INTENSITY_RANGE.endInclusive - SHADOW_INTENSITY_RANGE.start) / 100f
    }
}
