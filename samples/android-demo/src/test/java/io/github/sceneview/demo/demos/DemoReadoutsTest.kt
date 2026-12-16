package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.EnglishDemoStrings
import io.github.sceneview.demo.demos.internal.FrenchDemoStrings
import io.github.sceneview.demo.demos.internal.TorusKnot
import io.github.sceneview.demo.demos.internal.spatial.SpatialObject
import io.github.sceneview.demo.demos.internal.spatial.SpatialResult
import io.github.sceneview.demo.demos.internal.spatial.SpatialSentenceParser
import org.junit.Assert.assertEquals
import org.junit.Test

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

    private fun String.plainSpaces() = replace('\u202f', ' ').replace('\u00a0', ' ')
}
