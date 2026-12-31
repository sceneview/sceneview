package io.github.sceneview.demo.demos.internal

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DemoUnitsTest {
    @Test fun usEnglishUsesTheSameTapeForShoesAndRooms() {
        assertEquals("1 ft", formatMeasureLength(0.30f, Locale.US))
        assertEquals("7 ft 2 in", formatMeasureLength(2.18f, Locale.US))
        assertEquals("233,808", ArDebugFormat.count(233_808, Locale.US))
        assertEquals("2,197", ArDebugFormat.count(2_197, Locale.US))
    }

    @Test fun britishEnglishKeepsMetricDimensionsAndCommaGrouping() {
        assertEquals("30 cm", formatMeasureLength(0.30f, Locale.UK))
        assertEquals("2.18 m", formatMeasureLength(2.18f, Locale.UK))
        assertEquals("233,808", ArDebugFormat.count(233_808, Locale.UK))
        assertEquals("2,197", ArDebugFormat.count(2_197, Locale.UK))
    }

    @Test fun frenchUsesDecimalCommasAndGroupsWithSpaces() {
        assertEquals("30 cm", formatMeasureLength(0.30f, Locale.FRANCE))
        assertEquals("2,18 m", formatMeasureLength(2.18f, Locale.FRANCE))
        assertEquals("233 808", ArDebugFormat.count(233_808, Locale.FRANCE).plainSpaces())
        assertEquals("2 197", ArDebugFormat.count(2_197L, Locale.FRANCE).plainSpaces())
    }

    @Test fun proseDropsTrailingZerosWithoutChangingTheTape() {
        assertEquals("330 m", formatMeasureLength(330f, Locale.UK))
        assertEquals("1.5 m", formatMeasureLength(1.5f, Locale.UK))
        assertEquals("1,5 m", formatMeasureLength(1.5f, Locale.FRANCE))
        assertEquals("2.00 m", formatMeasureLength(2f, MeasureUnitSystem.Metric, Locale.UK))
        assertEquals("2,00 m", formatMeasureLength(2f, MeasureUnitSystem.Metric, Locale.FRANCE))
    }

    @Test fun smallDimensionsDoNotRoundDownToZero() {
        assertEquals("0.39 in", formatMeasureLength(0.01f, Locale.US))
        assertEquals("2 mm", formatMeasureLength(0.002f, Locale.UK))
        assertEquals("0 cm", formatMeasureLength(Float.NaN, Locale.UK))
    }

    @Test fun aManualSwitchOverridesTheLocaleWithoutChangingTheDecimalSeparator() {
        assertEquals("2.18 m", formatMeasureLength(2.18f, MeasureUnitSystem.Metric, Locale.US))
        assertEquals("7 ft 2 in", formatMeasureLength(2.18f, MeasureUnitSystem.Imperial, Locale.FRANCE))
        assertEquals("0,08 in", formatMeasureLength(0.002f, MeasureUnitSystem.Imperial, Locale.FRANCE, millimeterPrecision = true))
    }

    private fun String.plainSpaces() = replace('\u202f', ' ').replace('\u00a0', ' ')
}
