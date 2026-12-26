package io.github.sceneview.demo.demos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Configuration & interaction contracts for Room Surfaces (`ar-plane-node`, #3959).
 */
class ARPlaneNodeSessionContractTest {

    @Test
    fun `the showcase uses depth-aware marks, both plane orientations, and PlaneNode content`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        assertTrue(
            "ARCore depth supports PlaneRenderer depth occlusion without fragmenting floor contours",
            source.contains("depthMode = Config.DepthMode.AUTOMATIC"),
        )
        assertFalse(
            "Hardware camera-stream depth occlusion stays off so floor outlines remain unbroken",
            source.contains("isDepthOcclusionEnabled = true"),
        )
        assertTrue(
            "Both horizontal and vertical planes must be enabled",
            source.contains("Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL"),
        )
        assertTrue(
            "Surfaces dock toggle must drive planeRenderer",
            source.contains("planeRenderer = showcase.surfacesVisible"),
        )
        assertTrue(
            "Must attach content via PlaneNode per tracked plane",
            source.contains("PlaneNode(plane = plane)"),
        )
        assertFalse(
            "Must keep planeRenderer separate from sceneUnderstanding",
            source.contains("sceneUnderstanding ="),
        )
    }

    @Test
    fun `every dock control stays interactive with zero dead buttons while scanning`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        val dockSection = source.substringAfter("dock = listOf(").substringBefore("controls =")
        assertFalse("No DockItem in Room Surfaces may disable itself while scanning", dockSection.contains("enabled ="))
    }
}
