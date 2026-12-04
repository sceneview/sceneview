package io.github.sceneview.demo.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundledModelCreditsTest {
    @Test
    fun `visible credits come from generated bundled rows and include all six models`() {
        val file = listOf(File("src/main/assets/CREDITS.md"), File("samples/android-demo/src/main/assets/CREDITS.md"))
            .first { it.isFile }
        val rows = bundledModelCredits(file.readText())
        for (name in listOf("khronos_car_concept", "khronos_sunglasses", "khronos_materials_variants_shoe",
            "khronos_diffuse_transmission_plant", "khronos_chronograph_watch", "phoenix_bird")) {
            assertTrue("$name attribution must be visible offline", rows.any { it.path == "models/$name.glb" })
        }
        assertFalse(rows.any { Regex("chair|sofa|stool|barn", RegexOption.IGNORE_CASE).containsMatchIn(it.path) })
        val car = rows.first { it.path == "models/khronos_car_concept.glb" }
        assertEquals("Car Concept", car.title)
        assertEquals("Khronos Group (CC0) and Darmstadt Graphics Group (CC BY 4.0)", car.author)
        assertTrue(car.source.endsWith("/CarConcept"))
    }
}
