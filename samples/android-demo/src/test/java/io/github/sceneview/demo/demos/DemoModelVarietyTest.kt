package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.RigSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoModelVarietyTest {
    @Test
    fun `the watch opens the viewer and the car remains selectable`() {
        assertEquals(DemoSubjects.modelViewer.assetPath, BUNDLED_VIEWER_MODELS.first().assetPath)
        assertTrue(BUNDLED_VIEWER_MODELS.drop(1).any { it.assetPath == "models/khronos_car_concept.glb" })
        assertTrue(BUNDLED_VIEWER_MODELS.any { it.assetPath == DemoSubjects.modelViewer.assetPath })
    }

    @Test
    fun `each stage uses its own casting entry`() {
        assertEquals(DemoSubjects.cameraGestures.assetPath, RigSubject.entries.single().assetPath)
        assertEquals(DemoSubjects.lighting.assetPath, LightingStage.HERO_MODEL)
        assertEquals(DemoSubjects.cameraPath.assetPath, CAMERA_PATH_SUBJECT_ASSET)
        assertEquals(DemoSubjects.arPlacement.assetPath, QUICK_PLACE_ASSET)
        assertEquals(1.8f, DemoSubjects.arPlacement.realSizeMetres, 0f)
    }
}
