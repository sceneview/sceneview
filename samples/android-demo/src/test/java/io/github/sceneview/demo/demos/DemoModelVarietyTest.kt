package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.RigSubject
import io.github.sceneview.demo.demos.internal.SURPRISE_POOL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.DataInputStream

@RunWith(RobolectricTestRunner::class)
class DemoModelVarietyTest {
    @Test
    fun `the bundled Explorer opens the viewer and appears first in the catalogue`() {
        val explorer = DemoSubjects.modelViewer
        val first = BUNDLED_VIEWER_MODELS.first()
        assertEquals("models/meshy-voyage-explorer-animated.glb", explorer.assetPath)
        assertEquals("Explorer", explorer.displayName)
        assertEquals(1.8f, explorer.realSizeMetres, 0f)
        assertEquals(explorer.assetPath, first.assetPath)
        assertEquals(explorer.displayName, first.displayName)
        assertTrue(first.autoplayAnimations)
        assertEquals(first, CATALOGUE_MODELS_WITHOUT_CAR.first())

        val magic = ByteArray(4)
        val assets = RuntimeEnvironment.getApplication().assets
        DataInputStream(assets.open(explorer.assetPath)).use { it.readFully(magic) }
        assertArrayEquals("glTF".toByteArray(), magic)
    }

    @Test
    fun `the watch and the car remain selectable and Surprise can pick the watch`() {
        assertTrue(BUNDLED_VIEWER_MODELS.drop(1).any { it.assetPath == "models/khronos_car_concept.glb" })
        assertTrue(BUNDLED_VIEWER_MODELS.drop(1).any { it.assetPath == DemoSubjects.chronograph.assetPath })
        assertTrue(DemoSubjects.chronograph.assetPath in SURPRISE_POOL)
    }

    @Test
    fun `each stage uses its own casting entry`() {
        assertEquals(DemoSubjects.cameraGestures.assetPath, RigSubject.entries.single().assetPath)
        assertEquals(DemoSubjects.lighting.assetPath, LightingStage.HERO_MODEL)
        assertEquals(DemoSubjects.cameraPath.assetPath, CAMERA_PATH_SUBJECT_ASSET)
        assertEquals(DemoSubjects.arPlacement.assetPath, QUICK_PLACE_ASSET)
        assertEquals(0.3f, DemoSubjects.arPlacement.realSizeMetres, 0f)
    }
}
