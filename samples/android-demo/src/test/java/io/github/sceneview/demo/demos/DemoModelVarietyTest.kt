package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.RigSubject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026 walkthrough: the same motorcycle helmet and green toy car showed up in Quick place, the
 * camera-gestures stage and the lighting demo. Each of those now shows its own model, and none
 * of them falls back to the two that dominated the demo.
 */
class DemoModelVarietyTest {

    private val retired = setOf("models/moto_helmet_v2.glb", "models/khronos_toy_car.glb")

    private val stage = RigSubject.entries.map { it.assetPath }

    @Test
    fun `quick place, the camera stage and the lighting stage do not use the helmet or the toy car`() {
        (stage + LightingStage.HERO_MODEL + QUICK_PLACE_ASSET).forEach { asset ->
            assertFalse("$asset is one of the retired models", asset in retired)
        }
    }

    @Test
    fun `no model is the subject of two of those demos`() {
        assertFalse(LightingStage.HERO_MODEL in stage)
        assertFalse(QUICK_PLACE_ASSET in stage)
        assertTrue(QUICK_PLACE_ASSET != LightingStage.HERO_MODEL)
        assertTrue("the camera stage's three subjects are three models", stage.toSet().size == stage.size)
    }

    @Test
    fun `camera paths, lighting and the model viewer each open on their own chair`() {
        // 2026-11-29 review: the mid-century lounge chair headed all three, which read as "the
        // same model every time". Each now opens on a different piece.
        val heroes = listOf(CAMERA_PATH_SUBJECT_ASSET, LightingStage.HERO_MODEL, BUNDLED_VIEWER_MODELS.first().assetPath)
        assertTrue(heroes.toString(), heroes.toSet().size == heroes.size)
    }
}
