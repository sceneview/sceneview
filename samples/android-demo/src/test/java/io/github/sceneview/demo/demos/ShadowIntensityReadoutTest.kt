package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Pins the shadow-intensity slider's range and locale-aware percentage readout.
 */
class ShadowIntensityReadoutTest {

    @Test
    fun defaultIntensitySitsInsideSliderRangeAndFormatsAsPercent() {
        assertTrue(CONTACT_DEFAULT_INTENSITY in CONTACT_SHADOW_INTENSITY_RANGE)
        assertEquals("25%", formatShadowIntensityPercent(CONTACT_SHADOW_INTENSITY_RANGE.start, Locale.US))
        assertEquals("96%", formatShadowIntensityPercent(CONTACT_DEFAULT_INTENSITY, Locale.US))
        assertEquals("100%", formatShadowIntensityPercent(CONTACT_SHADOW_INTENSITY_RANGE.endInclusive, Locale.US))
    }

    @Test
    fun frenchLocaleInsertsNonBreakingSpaceBeforePercentSign() {
        val fr = formatShadowIntensityPercent(CONTACT_DEFAULT_INTENSITY, Locale.FRANCE)
        assertTrue("Expected French formatted percentage containing 96 and %: '$fr'", fr.startsWith("96") && fr.endsWith("%"))
        assertTrue("French percent must separate digits from %: '$fr'", fr.length > 3)
    }

    @Test
    fun readoutIsMonotonicAcrossRangeAndClampsOutOfBounds() {
        assertEquals("0%", formatShadowIntensityPercent(-0.5f, Locale.US))
        assertEquals("100%", formatShadowIntensityPercent(2.0f, Locale.US))
        assertEquals("0%", formatShadowIntensityPercent(Float.NaN, Locale.US))

        val step = (CONTACT_SHADOW_INTENSITY_RANGE.endInclusive - CONTACT_SHADOW_INTENSITY_RANGE.start) / 100f
        val values = (0..100).map {
            formatShadowIntensityPercent(CONTACT_SHADOW_INTENSITY_RANGE.start + it * step, Locale.US)
                .removeSuffix("%")
                .toInt()
        }
        values.zipWithNext { a, b ->
            assertTrue("Readout decreased: $a -> $b", b >= a)
        }
    }
}
