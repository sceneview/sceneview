package com.google.android.filament

import io.github.sceneview.components.RenderableComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

/** In Filament's package to use the manager's package-private constructor without JNI. */
class RenderableMaterialLookupTest {
    private val reads = mutableListOf<Int>()
    private var current: MaterialInstance? = MaterialInstance.wrap(1L)
    private val component = object : RenderableComponent {
        override val engine: Engine get() = error("No engine needed")
        override val entity = 42
        override val renderableInstance = 2 // Slot before another component was removed.
        override val renderableManager = object : RenderableManager(1L) {
            override fun getInstance(entity: Int): Int {
                assertEquals(42, entity)
                return 1
            }

            override fun getPrimitiveCount(instance: Int) = 1

            override fun getMaterialInstanceAt(instance: Int, primitiveIndex: Int): MaterialInstance? {
                reads += instance
                return if (instance == 1) current else null
            }
        }
    }

    @Test
    fun nullMaterialRetriesByEntity() {
        assertSame(current, component.materialInstance)
        assertEquals(listOf(2, 1), reads)
    }

    @Test
    fun unboundPrimitiveStopsAfterOneRetry() {
        current = null
        assertThrows(IllegalStateException::class.java) { component.materialInstance }
        assertEquals(listOf(2, 1), reads)
    }
}
