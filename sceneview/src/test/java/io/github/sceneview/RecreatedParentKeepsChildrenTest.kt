package io.github.sceneview

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.Engine
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A node composable whose key changed (another model, another anchor, another bitmap) builds a new
 * node. The nodes declared inside it are still declared: they have to end up under the new one.
 *
 * They used to be destroyed with the old node and never come back, because nothing about *them*
 * had changed: `ModelNode(modelInstance = chosen) { TextNode("Price") }` lost its label on the
 * first change of model.
 *
 * Real nodes and the real Compose runtime, over a Filament without JNI (Robolectric).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class RecreatedParentKeepsChildrenTest {

    private lateinit var engine: Engine

    @Before
    fun createEngineWithoutJni() {
        engine = FilamentWithoutJni.engine()
    }

    private fun model() = FilamentWithoutJni.modelInstance(engine)

    @Test
    fun `a model changed at runtime keeps what is declared inside it`() = runTest {
        var model by mutableStateOf(model())
        lateinit var label: Node
        lateinit var icon: Node
        val states = mutableSetOf<Any>()
        val host = Host(this, engine) {
            ModelNode(modelInstance = model) {
                states += remember { Any() }
                Node(apply = { label = this }) { Node(apply = { icon = this }) }
            }
        }
        val first = host.nodes.single()
        val firstLabel = label
        val firstIcon = icon
        label.rotation = Rotation(y = 30f) // What a gesture or an animation wrote on the node.

        repeat(3) {
            model = model()
            host.settle()
        }

        val shown = host.nodes.single()
        assertNotSame(first, shown)
        assertTrue(first.isDestroyed)
        assertSame("the label must not be rebuilt", firstLabel, label)
        assertSame(firstIcon, icon)
        assertFalse(label.isDestroyed)
        assertFalse(icon.isDestroyed)
        assertSame(shown, label.parent)
        assertEquals(setOf<Node>(label), shown.childNodes)
        assertSame(label, icon.parent)
        assertEquals(30f, label.rotation.y, 1e-3f)
        assertEquals("what the content remembers is kept", 1, states.size)
    }

    @Test
    fun `a child declared after the model is kept too`() = runTest {
        var model by mutableStateOf(model())
        var selected by mutableStateOf(false)
        lateinit var mark: Node
        val host = Host(this, engine) {
            ModelNode(modelInstance = model) { if (selected) Node(apply = { mark = this }) }
        }
        selected = true
        host.settle()

        model = model()
        host.settle()

        assertFalse(mark.isDestroyed)
        assertSame(host.nodes.single(), mark.parent)
    }

    @Test
    fun `a child that leaves with the old model is destroyed, its sibling is kept`() = runTest {
        var model by mutableStateOf(model())
        var selected by mutableStateOf(true)
        lateinit var mark: Node
        lateinit var label: Node
        val host = Host(this, engine) {
            ModelNode(modelInstance = model) {
                if (selected) Node(apply = { mark = this })
                Node(apply = { label = this })
            }
        }

        model = model()
        selected = false
        host.settle()

        assertTrue(mark.isDestroyed)
        assertFalse(label.isDestroyed)
        assertEquals(setOf(label), host.nodes.single().childNodes)
    }

    @Test
    fun `nested models changed together keep the innermost node`() = runTest {
        var chair by mutableStateOf(model())
        var cushion by mutableStateOf(model())
        lateinit var label: Node
        val host = Host(this, engine) {
            ModelNode(modelInstance = chair) {
                ModelNode(modelInstance = cushion) { Node(apply = { label = this }) }
            }
        }

        chair = model()
        cushion = model()
        host.settle()

        val shownChair = host.nodes.single() as ModelNode
        val shownCushion = shownChair.childNodes.single() as ModelNode
        assertSame(chair, shownChair.modelInstance)
        assertSame(cushion, shownCushion.modelInstance)
        assertFalse(label.isDestroyed)
        assertSame(shownCushion, label.parent)
    }

    @Test
    fun `a node added by hand goes with the node it was added to`() = runTest {
        var model by mutableStateOf(model())
        val added = mutableListOf<Node>()
        val host = Host(this, engine) {
            ModelNode(
                modelInstance = model,
                apply = { added += Node(engine).also { addChildNode(it) } },
            ) { Node() }
        }

        model = model()
        host.settle()

        assertEquals(2, added.size)
        assertTrue(added[0].isDestroyed)
        assertFalse(added[1].isDestroyed)
        assertTrue(added[1] in host.nodes.single().childNodes)
    }

    @Test
    fun `content that leaves takes everything with it, out of the scene first`() = runTest {
        var shown by mutableStateOf(true)
        val all = mutableListOf<Node>()
        val host = Host(this, engine) {
            if (shown) {
                Node(apply = { all += this }) {
                    Node(apply = { all += this }) { Node(apply = { all += this }) }
                    Node(apply = { all += this })
                }
            }
        }
        assertEquals(4, all.size)

        shown = false
        host.settle()

        assertTrue(host.nodes.isEmpty())
        assertTrue(all.all { it.isDestroyed && it.parent == null })
        // A renderable still in the scene when its material goes is a native abort.
        assertEquals(all.toSet(), host.removedAlive)
    }

    private class Host(
        private val test: TestScope,
        engine: Engine,
        content: @Composable SceneScope.() -> Unit,
    ) {
        private val clock = BroadcastFrameClock()
        private var frameTime = 0L
        val nodes = mutableStateListOf<Node>()

        /** The nodes the scene was told to drop while they still had their components. */
        val removedAlive = mutableSetOf<Node>()

        init {
            val scope = SceneScope(
                engine = engine,
                modelLoader = withoutJni(),
                materialLoader = withoutJni(),
                environmentLoader = withoutJni(),
                _nodes = nodes,
                nodeRemover = { if (!it.isDestroyed) removedAlive += it },
            )
            val recomposer = Recomposer(test.backgroundScope.coroutineContext + clock)
            test.backgroundScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
            Composition(NoNodes(), recomposer).setContent { scope.content() }
            settle()
        }

        /** One frame: pending state writes are recomposed, and their effects applied. */
        fun settle() {
            flush()
            clock.sendFrame(frameTime++)
            flush()
        }

        private fun flush() = repeat(2) {
            Snapshot.sendApplyNotifications()
            test.runCurrent()
        }
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}

/** A loader the composables under test never call: only its type is needed. */
private inline fun <reified T> withoutJni(): T {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafeClass.getMethod("allocateInstance", Class::class.java)
        .invoke(unsafe, T::class.java) as T
}
