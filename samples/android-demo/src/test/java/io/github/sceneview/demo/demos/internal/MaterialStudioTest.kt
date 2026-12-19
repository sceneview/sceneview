package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialStudioTest {
    @Test
    fun `every geometry finish has a stable unique id`() {
        val ids = MaterialStudio.library.map { it.id }
        assertTrue(ids.all { it.isNotBlank() })
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `geometry finish parameters remain in their shader ranges`() {
        MaterialStudio.library.forEach { material ->
            assertTrue(material.id, material.metallic in 0f..1f)
            assertTrue(material.id, material.roughness in 0f..1f)
            assertTrue(material.id, material.reflectance in 0f..1f)
            assertTrue(material.id, material.clearCoat in 0f..1f)
            assertTrue(material.id, material.clearCoatRoughness in 0f..1f)
        }
    }

    @Test
    fun `car paint keeps its clear coat`() {
        val coated = MaterialStudio.library.filter { it.clearCoat > 0f }
        assertEquals(listOf("car-paint"), coated.map { it.id })
        assertEquals(1f, coated.single().clearCoat, 0f)
    }
}
