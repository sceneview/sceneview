package io.github.sceneview.collision

import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class ColliderTest {
    @Test
    fun `a move invalidates the world shape once`() {
        val collider = Collider(Node(FilamentWithoutJni.engine(), 1))
        val sphere = Sphere()
        collider.setShape(sphere)
        fun revision() = collider.getTransformedShape()!!.getId().get()

        val initial = revision()
        collider.markWorldShapeDirty()
        val moved = revision()
        assertNotEquals(initial, moved)
        assertEquals(moved, revision())
        sphere.setRadius(2f)
        assertNotEquals(moved, revision())
    }
}
