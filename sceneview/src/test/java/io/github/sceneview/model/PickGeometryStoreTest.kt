package io.github.sceneview.model

import io.github.sceneview.collision.PickMesh
import io.github.sceneview.loaders.GltfPickGeometry
import io.github.sceneview.loaders.UnreadablePartsException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/** #4386: a model costs nothing until one of its parts is asked for, and no tap waits on the main thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class PickGeometryStoreTest {

    /** A background that does nothing until it is told to. */
    private val background = object : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks += block }
        fun runNext() = tasks.removeFirst().run()
        fun runAll() { while (tasks.isNotEmpty()) runNext() }
    }

    private val warnings = mutableListOf<String>()

    private fun TestScope.store(maxBytes: Long = Long.MAX_VALUE) = PickGeometryStore<String>(
        maxBytes, main = TestScope(UnconfinedTestDispatcher(testScheduler)), background, warnings::add,
    )

    private fun geometry(): PickGeometry {
        val mesh = PickMesh.of(FloatArray(900) { it.toFloat() }, null)
        val node = GltfPickGeometry.Node(listOf(GltfPickGeometry.Shape(mesh, DoubleArray(6))), skin = -1)
        return PickGeometry(listOf(null, node, node), emptyList())
    }

    private val PickGeometry?.mesh get() = this!!.nodes[1]!!.shapes.single().mesh

    @Test
    fun `a parked hotspot waits past the tap timeout and shares the read with the other buttons`() = runTest {
        val store = store()
        val geometry = geometry()
        var reads = 0
        store.record("watch") { { reads++; geometry } }
        val first = async { store.await("watch") }
        val second = async { store.await("watch") }
        runCurrent()
        first.cancel()
        advanceTimeBy(3_000)
        assertTrue(store.isReading("watch"))
        assertFalse(second.isCompleted)
        background.runAll()
        assertSame(geometry, second.await())
        assertSame(geometry, store.await("watch"))
        assertEquals(1, reads)
    }

    @Test
    fun `a mesh drawn by two nodes is counted once`() {
        val geometry = geometry()
        assertEquals(geometry.mesh!!.byteCount, geometry.byteCount)
        assertEquals(0L, geometry.withoutTriangles().byteCount)
    }

    @Test
    fun `a model nobody asks about is never read`() = runTest {
        val store = store()
        store.record("chair") { error("opened") }
        background.runAll()
        assertNull(store["chair"])
        assertFalse(store.isReading("chair"))
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `a model is read once, in the background, the first time it is asked about`() = runTest {
        val store = store()
        val geometry = geometry()
        val steps = mutableListOf<String>()
        store.record("chair") { model -> steps += "open $model"; { steps += "read"; geometry } }
        store.request("chair")
        store.request("chair")
        assertEquals("the caller goes on", listOf("open chair"), steps)
        assertTrue(store.isReading("chair"))
        assertNull(store["chair"])

        background.runAll()
        runCurrent()
        store.request("chair")
        background.runAll()
        assertEquals(listOf("open chair", "read"), steps)
        assertFalse(store.isReading("chair"))
        assertSame(geometry, store["chair"])
    }

    @Test
    fun `a tap that comes while a model is read is answered once it is`() = runTest {
        val store = store()
        store.record("chair") { { geometry() } }
        store.record("table") { { geometry() } }
        val answers = mutableListOf<PickGeometry?>()
        store.whenRead({ listOf("chair", "table") }) { answers += store["chair"] }
        assertEquals("nobody asked: at once", listOf(null), answers)

        store.request("chair")
        store.request("table")
        store.whenRead({ listOf("chair", "table") }) { answers += store["chair"] }
        runCurrent()
        assertEquals(1, answers.size)
        background.runAll()
        runCurrent()
        assertEquals(2, answers.size)
        assertNotNull(answers[1])
        store.whenRead({ listOf("chair") }) { answers += store["chair"] }
        assertEquals("known: at once", 3, answers.size)
    }

    @Test
    fun `two instances of a model under a finger are one read`() = runTest {
        val store = store()
        store.record("chair") { { geometry() } }
        store.request("chair")
        var answers = 0
        store.whenRead({ listOf("chair", "chair") }) { answers++ }
        background.runAll()
        runCurrent()
        assertEquals(1, answers)
    }

    @Test
    fun `a tap is answered as soon as the models read so far settle it`() = runTest {
        val store = store()
        val models = listOf("chair", "table")
        for (model in models) {
            store.record(model) { { geometry() } }
            store.request(model)
        }
        var answers = 0
        store.whenRead({ if (store["chair"] == null) models else emptyList() }) { answers++ }
        background.runNext()
        runCurrent()
        assertEquals(1, answers)
        assertTrue(store.isReading("table"))
    }

    @Test
    fun `a tap is not held longer than two seconds`() = runTest {
        val store = store()
        store.record("chair") { { geometry() } }
        store.request("chair")
        var answers = 0
        store.whenRead({ listOf("chair") }) { answers++ }
        advanceTimeBy(1_999)
        assertEquals(0, answers)
        advanceTimeBy(2)
        assertEquals(1, answers)
        background.runAll()
        runCurrent()
        assertEquals(1, answers)
        assertNotNull("read all the same, for the next one", store["chair"])
    }

    @Test
    fun `a model destroyed while it is read keeps nothing, and a tap on another one is answered`() = runTest {
        val store = store()
        store.record("chair") { { geometry() } }
        store.request("chair")
        var answers = 0
        store.whenRead({ listOf("chair", "table") }) { answers++ }
        store.forget("chair")
        assertFalse(store.isReading("chair"))
        background.runAll()
        runCurrent()
        assertNull(store["chair"])
        assertEquals(1, answers)
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `past the limit a model keeps its boxes and the log says so, until another one leaves`() = runTest {
        val store = store(maxBytes = geometry().byteCount * 5 / 2)
        fun ask(model: String) {
            store.record(model) { { geometry() } }
            store.request(model)
            background.runAll()
            runCurrent()
        }
        store.record("never asked about") { { geometry() } }
        ask("chair")
        ask("table")
        assertEquals(emptyList<String>(), warnings)
        ask("lamp")
        assertNotNull(store["chair"].mesh)
        assertNotNull(store["table"].mesh)
        assertNull(store["lamp"].mesh)
        assertNotNull(store["lamp"]!!.nodes[1]!!.shapes.single().box)
        assertEquals(1, warnings.size)

        store.forget("chair")
        assertNull(store["chair"])
        ask("sofa")
        assertNotNull(store["sofa"].mesh)
    }

    @Test
    fun `the log says once why a model cannot be read`() = runTest {
        val store = store()
        store.record("chair") { { throw UnreadablePartsException("the app created it from a Buffer") } }
        repeat(2) {
            store.request("chair")
            background.runAll()
            runCurrent()
        }
        assertNull(store["chair"])
        assertFalse(store.isReading("chair"))
        val reason = "the app created it from a Buffer. Set ModelLoader.keepPartTriangles to true before loading this model"
        assertEquals(listOf(reason), warnings)
        // Any other says what it is, not the address it can quote.
        store.record("table") { { throw IOException("403 for https://example.com/table.glb?signature=key") } }
        store.request("table")
        background.runAll()
        runCurrent()
        assertEquals(listOf(reason, "IOException"), warnings)
    }

    @Test
    fun `a model read as it loads is known at once`() = runTest {
        val store = store()
        val geometry = geometry()
        store.read("chair") { geometry }
        assertSame(geometry, store["chair"])
        store.request("chair")
        assertFalse(store.isReading("chair"))
        store.read("table") { error("unreadable") }
        assertNull(store["table"])
    }
}
