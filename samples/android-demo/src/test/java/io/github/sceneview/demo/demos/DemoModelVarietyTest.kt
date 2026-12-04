package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.RigSubject
import org.junit.Assert.assertEquals
import org.junit.Test

class DemoModelVarietyTest {
    @Test
    fun `approved six models appear in order with graphite car first`() {
        assertEquals(listOf("khronos_car_concept", "khronos_sunglasses", "khronos_materials_variants_shoe",
            "khronos_diffuse_transmission_plant", "khronos_chronograph_watch", "phoenix_bird"),
            BUNDLED_VIEWER_MODELS.map { it.assetPath!!.removePrefix("models/").removeSuffix(".glb") })
    }

    @Test
    fun `camera lighting paths and quick place all use the approved car`() {
        val car = "models/khronos_car_concept.glb"
        assertEquals(listOf(car), RigSubject.entries.map { it.assetPath })
        assertEquals(car, LightingStage.HERO_MODEL)
        assertEquals(car, CAMERA_PATH_SUBJECT_ASSET)
        assertEquals(car, QUICK_PLACE_ASSET)
        assertEquals(1f, RigSubject.entries.single().extent, 0f)
    }
}
