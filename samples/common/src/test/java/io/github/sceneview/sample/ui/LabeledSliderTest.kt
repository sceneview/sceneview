package io.github.sceneview.sample.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The readout of [LabeledSlider]; its layout is covered by its `@Preview`s and by device QA. */
class LabeledSliderTest {

    @Test
    fun `slider readout formats to the requested precision`() {
        assertEquals("0.42", formatSliderValue(0.4157f, 2, null))
        assertEquals("0.4", formatSliderValue(0.4157f, 1, null))
        assertEquals("120000", formatSliderValue(120_000f, 0, null))
    }

    @Test
    fun `slider readout appends a unit after a thin space`() {
        // `\u2009` written as an escape, not typed: an invisible character in a test literal
        // reads as a plain space and fails with `expected:<3.5[ ]m> but was:<3.5[ ]m>`.
        assertEquals("3.5\u2009m", formatSliderValue(3.5f, 1, "m"))
        assertEquals("9.8\u2009m/s²", formatSliderValue(9.81f, 1, "m/s²"))
        assertEquals("0.50", formatSliderValue(0.5f, 2, ""))
        assertEquals("0.50", formatSliderValue(0.5f, 2, null))
    }

    @Test
    fun `slider readout uses a dot regardless of the default locale`() {
        // These readouts sit next to API values a reader copies into code; a decimal comma
        // would not round-trip through `toFloat()`.
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.FRANCE)
            assertEquals("0.42", formatSliderValue(0.4157f, 2, null))
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }

    @Test
    fun `a negative decimal count is clamped rather than crashing`() {
        assertEquals("3", formatSliderValue(3.4f, -1, null))
    }
}
