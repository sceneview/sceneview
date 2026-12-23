package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Camera couldn't start" sat in the scene of Pool and of the feature comparisons, under the title
 * row that covered half of its "Try again". The scaffold's bottom band keeps every card clear of
 * the chrome.
 */
class CameraErrorCardPlaceTest {

    @Test
    fun `the camera error card belongs to the bottom band`() {
        val root = "src/main/java/io/github/sceneview/demo"
        for (path in listOf("demos/ARPoolDemo.kt", "common/placement/ARFeatureComparison.kt")) {
            val source = File("$root/$path").readText()
            val card = "PlacementActionCard(PlacementCard.CAMERA_ERROR"
            assertEquals(path, 2, source.split(card).size)
            val bottomBand = source.substringAfter("bottomOverlay = {").substringBefore("\n        },")
            assertTrue(path, bottomBand.contains(card))
        }
    }
}
