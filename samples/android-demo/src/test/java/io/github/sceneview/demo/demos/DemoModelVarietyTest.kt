package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.DemoSubjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoModelVarietyTest {
    @Test
    fun `Gothic Statue opens the viewer while the watch and car remain selectable`() {
        assertEquals("models/polyhaven_gothic_statue.glb", DemoSubjects.modelViewer.assetPath)
        assertEquals(1.7f, DemoSubjects.modelViewer.realSizeMetres, 0f)
        assertEquals(-15f, DemoSubjects.modelViewer.presentationYawDegrees, 0f)
        assertEquals(DemoSubjects.modelViewer.assetPath, BUNDLED_VIEWER_MODELS.first().assetPath)
        assertEquals(-15f, BUNDLED_VIEWER_MODELS.first().frontYaw, 0f)
        assertTrue(BUNDLED_VIEWER_MODELS.drop(1).any { it.assetPath == "models/khronos_chronograph_watch.glb" })
        assertTrue(BUNDLED_VIEWER_MODELS.drop(1).any { it.assetPath == "models/khronos_car_concept.glb" })
        assertEquals(BUNDLED_VIEWER_MODELS.size, BUNDLED_VIEWER_MODELS.map { it.assetPath }.distinct().size)
    }
}
