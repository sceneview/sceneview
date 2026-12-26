package io.github.sceneview.model

import io.github.sceneview.collision.PickMesh
import io.github.sceneview.loaders.GltfPickGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** #4386: every model keeps the triangles a tap is matched against, so together they have a limit. */
class PickGeometryStoreTest {

    private fun geometry(): PickGeometry {
        val mesh = PickMesh.of(FloatArray(900) { it.toFloat() }, null)
        val node = GltfPickGeometry.Node(listOf(GltfPickGeometry.Shape(mesh, DoubleArray(6))), skin = -1)
        return PickGeometry(listOf(null, node, node), emptyList())
    }

    private val PickGeometry?.mesh get() = this!!.nodes[1]!!.shapes.single().mesh

    @Test
    fun `a mesh drawn by two nodes is counted once`() {
        val geometry = geometry()
        assertEquals(geometry.mesh!!.byteCount, geometry.byteCount)
        assertEquals(0L, geometry.withoutTriangles().byteCount)
    }

    @Test
    fun `past the limit a model keeps its boxes, until another one leaves`() {
        val store = PickGeometryStore<String>(maxBytes = geometry().byteCount * 5 / 2)
        val models = listOf("chair", "table", "lamp", "sofa")
        for (model in models.take(3)) store.record(model, inBackground = false) { geometry() }
        assertNotNull(store["chair"].mesh)
        assertNotNull(store["table"].mesh)
        assertNull(store["lamp"].mesh)
        assertNotNull(store["lamp"]!!.nodes[1]!!.shapes.single().box)

        store.forget("chair")
        assertNull(store["chair"])
        store.record("sofa", inBackground = false) { geometry() }
        assertNotNull(store["sofa"].mesh)
    }

    @Test
    fun `a tap that comes before the triangles are read waits for them`() {
        val store = PickGeometryStore<String>(maxBytes = Long.MAX_VALUE)
        val geometry = geometry()
        val begun = CountDownLatch(1)
        val tapped = CountDownLatch(1)
        store.record("chair", inBackground = true) { begun.countDown(); tapped.await(); geometry }
        begun.await()
        thread { Thread.sleep(50); tapped.countDown() }
        assertSame(geometry, store["chair"])
    }

    @Test
    fun `a model that could not be read has none`() {
        val store = PickGeometryStore<String>(maxBytes = Long.MAX_VALUE)
        store.record("chair", inBackground = true) { error("unreadable") }
        assertNull(store["chair"])
        assertNull(store["table"])
    }
}
