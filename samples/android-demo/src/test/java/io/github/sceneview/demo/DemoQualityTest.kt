package io.github.sceneview.demo

import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalSceneViewApi::class)
class DemoQualityTest {
    @Test
    fun debugComparisonsCanIsolateOrCombineSettings() {
        assertEquals(DemoQuality.Default, DemoQuality.parse("default"))
        assertEquals(DemoQuality.Adaptive, DemoQuality.parse("adaptive"))
        assertEquals(AdaptiveSavings(hardShadows = true), DemoQuality.parse("shadows")?.savings)
        assertEquals(AdaptiveSavings(noAmbientOcclusion = true), DemoQuality.parse("ssao")?.savings)
        assertEquals(AdaptiveSavings(0.5f, true, true), DemoQuality.parse("50+shadows+ssao")?.savings)
        for (spec in listOf(null, "", "fast", "67+fast", "0", "400")) assertNull(DemoQuality.parse(spec))
    }
}
