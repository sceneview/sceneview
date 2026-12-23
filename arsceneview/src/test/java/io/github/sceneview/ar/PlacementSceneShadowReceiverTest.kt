package io.github.sceneview.ar

import io.github.sceneview.ar.scene.PlaneVisualDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** One receiver per plane, which then share the floors (#6001). Only the dedicated catcher receives shadows. */
class PlacementSceneShadowReceiverTest {
    @Test
    fun `dragging restores the discovery grid and release hides it`() {
        assertTrue(placementPlaneGuide(true, true, 0).visible)
        for (moving in listOf(false, true, false)) {
            assertEquals(moving, placementPlaneGuide(true, true, 1, moving).visible)
            assertTrue(placementPlaneGuide(true, false, 1, moving).visible)
            assertFalse(placementPlaneGuide(false, true, 1, moving).visible)
        }
    }

    @Test
    fun `only groundShadows controls dedicated receivers even with a permanent grid`() {
        assertFalse(PlaneVisualDefaults.SHADOW_RECEIVER)
        val source = File("src/main/java/io/github/sceneview/ar/PlacementScene.kt").readText()
        val catchers = source.substringAfter("if (groundShadows) {").substringBefore("controller.anchors.forEach")
        assertTrue(source.contains("if (groundShadows) {"))
        assertTrue(catchers.contains("ShadowReceiverPlane(plane = plane)"))
        assertFalse(catchers.contains("showPlaneRenderer"))
        assertFalse(catchers.contains("isDragging"))
    }
}
