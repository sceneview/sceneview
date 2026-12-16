package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.BritishDemoStrings
import io.github.sceneview.demo.demos.internal.EnglishDemoStrings
import io.github.sceneview.demo.demos.internal.FrenchDemoStrings
import io.github.sceneview.demo.demos.internal.PoolPreset
import io.github.sceneview.demo.demos.internal.TorusKnot
import io.github.sceneview.demo.demos.internal.spatial.SpatialObject
import io.github.sceneview.demo.demos.internal.spatial.SpatialResult
import io.github.sceneview.demo.demos.internal.spatial.SpatialSentenceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class DemoReadoutsTest {
    @Test fun usEnglishUsesTheSameGroupingForTheCaptureAndTheKnot() {
        assertEquals("Phone capture · 233,808 points · 1.5 MB", splatHeader(233_808, 1_572_864, EnglishDemoStrings))
        assertEquals("2,197 vertices · 4,032 triangles", meshCountsLabel(TorusKnot.DEFAULT_SEGMENTS, EnglishDemoStrings))
    }

    @Test fun frenchTranslatesTheLabelsAndLocalizesBothSeparators() {
        val capture = splatHeader(233_808, 1_572_864, FrenchDemoStrings)
        val knot = meshCountsLabel(TorusKnot.DEFAULT_SEGMENTS, FrenchDemoStrings)
        assertEquals("Capture mobile · 233 808 points · 1,5 Mo", capture.plainSpaces())
        assertEquals("2 197 sommets · 4 032 triangles", knot.plainSpaces())
    }

    @Test fun theSpatialPromptCanBeEditedInTheUnitsOnTheDrawing() {
        val us = spatialExample(EnglishDemoStrings)
        assertEquals("Show a 2 ft 7 in × 1 ft 4 in desk, 2 ft 6 in high, here", us)
        val original = spatialDeskExample(EnglishDemoStrings).spec.subject as SpatialObject.Box
        assertEquals(listOf(0.8f, 0.75f, 0.4f), original.sizeM)
        val edited = SpatialSentenceParser.parse(us.replace("2 ft 7 in", "3 ft")) as SpatialResult.Success
        assertEquals(0.9144f, (edited.spec.subject as SpatialObject.Box).sizeM.first(), 0.00001f)
        val french = SpatialSentenceParser.parse(spatialExample(FrenchDemoStrings)) as SpatialResult.Success
        assertEquals(0.8f, (french.spec.subject as SpatialObject.Box).sizeM.first(), 0.00001f)
    }

    @Test fun poolsUseConsistentUnitsAndOmitTrailingMetricZeros() {
        val spec = PoolPreset.FAMILY.spec
        assertEquals("26 ft 3 in × 13 ft 1 in · 344 ft² · 1356 ft³", poolDimensions(spec, EnglishDemoStrings))
        assertEquals("8 m × 4 m · 32 m² · 38.4 m³", poolDimensions(spec, BritishDemoStrings))
        assertEquals("8 m × 4 m · 32 m² · 38,4 m³", poolDimensions(spec, FrenchDemoStrings))
        assertEquals("10 m × 5 m · 50 m² · 60 m³", poolDimensions(PoolPreset.LARGE.spec, FrenchDemoStrings))
    }

    @Test fun decimalCommasAndTheDisplayedMaximumAreValidInput() {
        val prompt = spatialExample(FrenchDemoStrings).replace("80 cm", "1,2 m").replace("75 cm", "0,75 m")
        val edited = SpatialSentenceParser.parse(prompt) as SpatialResult.Success
        assertEquals(1.2f, (edited.spec.subject as SpatialObject.Box).sizeM.first(), 0.00001f)
        assertEquals("32 ft 9 in", spatialMaximum(Locale.US))
        assertEquals("10 m", spatialMaximum(Locale.FRANCE))
        for (locale in listOf(Locale.US, Locale.UK, Locale.FRANCE)) {
            val result = SpatialSentenceParser.parse("Show a ${spatialMaximum(locale)} × 1 m desk, 1 m high")
            assertNull((result as SpatialResult.Success).spec.validate())
        }
    }

    private fun String.plainSpaces() = replace('\u202f', ' ').replace('\u00a0', ' ')
}
