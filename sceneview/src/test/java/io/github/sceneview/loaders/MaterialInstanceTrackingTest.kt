package io.github.sceneview.loaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The lookup behind [MaterialLoader.destroyMaterialInstance]. A Filament `MaterialInstance` cannot
 * be built on the JVM: [Wrapper] has the two traits that matter, identity `equals` and a getter
 * that throws once the native object is destroyed.
 */
class MaterialInstanceTrackingTest {

    private class Wrapper(var pointer: Long) {
        val nativeObject: Long
            get() {
                check(pointer != 0L) { "Calling method on destroyed MaterialInstance" }
                return pointer
            }
    }

    private fun MutableList<Wrapper>.remove(target: Wrapper) = removeTracked(target) { it.nativeObject }

    @Test
    fun aReadBackWrapperFindsTheTrackedInstance() {
        val created = Wrapper(0x20)
        val list = mutableListOf(Wrapper(0x10), created, Wrapper(0x30))

        assertSame(created, list.remove(Wrapper(0x20)))
        assertEquals(listOf(0x10L, 0x30L), list.map { it.pointer })
    }

    @Test
    fun theCreatedWrapperIsFoundOnce() {
        val created = Wrapper(0x10)
        val list = mutableListOf(created)

        assertSame(created, list.remove(created))
        assertNull(list.remove(created))
    }

    @Test
    fun aDestroyedOrUnknownWrapperMatchesNothing() {
        val list = mutableListOf(Wrapper(0x10), Wrapper(0))

        assertNull(list.remove(Wrapper(0)))
        assertNull(list.remove(Wrapper(0x99)))
        assertEquals(2, list.size)
    }
}
