package io.github.sceneview.ar

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import android.view.MotionEvent
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Scene
import com.google.ar.core.Anchor
import com.google.ar.core.HostCloudAnchorFuture
import com.google.ar.core.Pose
import com.google.ar.core.ResolveCloudAnchorFuture
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.ar.collaborative.CollaborativeSession
import io.github.sceneview.ar.collaborative.LoopbackCollaborativeTransport
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.node.CloudAnchorNode
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.math.Scale
import io.github.sceneview.node.Node
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.util.ReflectionHelpers
import java.util.function.BiConsumer

/**
 * The AR screen anyone writes first: an anchor in Compose state, replaced by a tap or by a drag,
 * and a model declared under it.
 *
 * The model used to be placed by the first tap and gone for good after the second: the composable
 * built a node for the new anchor, and the old node took the model along. A drag reported back
 * through `onAnchorChanged` lost it too, by detaching the very anchor the drag had just made.
 *
 * Real nodes and the real Compose runtime; ARCore's and Filament's native calls are replaced.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.ar.core", "com.google.android.filament"],
    shadows = [
        AnchorChangedAtRuntimeTest.NativeAnchor::class,
        AnchorChangedAtRuntimeTest.SceneEntities::class,
        SessionDependencyShadows.EngineHandles::class,
        AnchorChangedAtRuntimeTest.OwnEntities::class,
    ],
)
class AnchorChangedAtRuntimeTest {

    private val engine = Engine::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)

    @Before
    fun forgetAnchors() = detached.clear()

    /** What `hitResult.createAnchor()` returns. Two anchors are equal when their handles are. */
    private fun newAnchor(): Anchor = Anchor::class.java.getDeclaredConstructor()
        .apply { isAccessible = true }.newInstance()
        .also { ReflectionHelpers.setField(it, "nativeHandle", ++lastHandle) }

    private val Anchor.isDetached get() = trackingState == TrackingState.STOPPED

    /** What a drag of the node does: `onMoveBegin`, then the anchor made at release. */
    private fun AnchorNode.drag(): Anchor {
        detachAnchor()
        return newAnchor().also { anchor = it }
    }

    @Test
    fun `the model is still there after three taps`() = runTest {
        var anchor by mutableStateOf<Anchor?>(null)
        lateinit var model: Node
        val host = Host(this, engine) {
            anchor?.let { AnchorNode(anchor = it) { Node(apply = { model = this }) } }
        }

        val taps = List(3) { newAnchor() }
        lateinit var placed: Node
        taps.forEachIndexed { index, tap ->
            anchor = tap
            host.settle()

            if (index == 0) placed = model
            val node = host.nodes.single() as AnchorNode
            assertEquals(tap, node.anchor)
            assertTrue("tap ${index + 1}", node.isVisible)
            assertSame("tap ${index + 1} must keep the model, not rebuild it", placed, model)
            assertFalse("tap ${index + 1}", model.isDestroyed)
            assertSame("tap ${index + 1}", node, model.parent)
            assertTrue("tap ${index + 1}", model.isVisible)
            assertEquals("tap ${index + 1}, drawn by Filament", setOf(node.entity, model.entity), host.drawn)
        }
        assertEquals("replaced anchors stop costing tracking", taps.dropLast(1), detached.distinct())
    }

    @Test
    fun `a drag reported to the state keeps the anchor, the node and its size`() = runTest {
        var anchor by mutableStateOf(newAnchor())
        var configured = 0
        lateinit var model: Node
        val host = Host(this, engine) {
            AnchorNode(anchor = anchor, onAnchorChanged = { anchor = it }, apply = { configured++ }) {
                Node(apply = { model = this })
            }
        }
        val node = host.nodes.single() as AnchorNode
        node.scale = Scale(2f) // A pinch on the anchored node.

        repeat(2) {
            val dragged = node.drag()
            host.settle()

            assertEquals(dragged, anchor)
            assertFalse(dragged.isDetached)
            assertSame(node, host.nodes.single())
        }
        assertTrue(node.isVisible)
        assertSame(node, model.parent)
        assertTrue(model.isVisible)
        assertEquals(2f, node.scale.x, 1e-3f)
        assertEquals("apply configures the node once, on creation", 1, configured)

        assertEquals(setOf(node.entity, model.entity), host.drawn)

        // And a tap elsewhere after the drag.
        val tapped = newAnchor()
        val dragged = anchor
        anchor = tapped
        host.settle()
        assertTrue(dragged.isDetached)
        assertFalse(tapped.isDetached)
        assertSame(host.nodes.single(), model.parent)
        assertTrue(model.isVisible)
        assertEquals(setOf(host.nodes.single().entity, model.entity), host.drawn)
    }

    @Test
    fun `a drag the state is not told about survives a recomposition`() = runTest {
        val first = newAnchor()
        var poseUpdates by mutableStateOf(true)
        val host = Host(this, engine) {
            AnchorNode(anchor = first, updateAnchorPose = poseUpdates) { Node() }
        }
        val node = host.nodes.single() as AnchorNode

        val dragged = node.drag()
        poseUpdates = false
        host.settle()

        assertSame(node, host.nodes.single())
        assertEquals(dragged, node.anchor)
        assertFalse(dragged.isDetached)
    }

    @Test
    fun `a drag under key(anchor) does not lose the anchor it made`() = runTest {
        var anchor by mutableStateOf(newAnchor())
        lateinit var model: Node
        val host = Host(this, engine) {
            key(anchor) {
                AnchorNode(anchor = anchor, onAnchorChanged = { anchor = it }) {
                    Node(apply = { model = this })
                }
            }
        }
        val first = host.nodes.single() as AnchorNode

        val dragged = first.drag()
        host.settle()

        val node = host.nodes.single() as AnchorNode
        assertNotSame(first, node)
        assertTrue(first.isDestroyed)
        assertEquals(dragged, node.anchor)
        assertFalse("the leaving node must not detach what the new one holds", dragged.isDetached)
        assertTrue(model.isVisible)
        assertEquals(setOf(node.entity, model.entity), host.drawn)

        node.destroy()
        assertTrue("the last node that holds an anchor detaches it", dragged.isDetached)
    }

    @Test
    fun `a drag of the app's own node in an AutoPlacementScene builds nothing again`() = runTest {
        val result = AutoPlacementResult(newAnchor(), null, Pose.IDENTITY, null)
        val placement = OwnNodePlacement(result, AutoPlacementState())
        var product by mutableStateOf("chair")
        val host = Host(this, engine) {
            CompositionLocalProvider(LocalOwnNodePlacement provides placement) {
                key(result.anchor, product) { AnchorNode(anchor = result.anchor) { Node() } }
            }
        }
        val node = host.nodes.single() as AnchorNode
        assertSame(placement, node.ownNodePlacement)

        placement.onMoveBegin(node)
        val dragged = node.drag()
        placement.onMoveEnd(node, hasMoved = false, plane = null)
        host.settle()
        assertSame(node, host.nodes.single())

        product = "lamp"
        repeat(2) { host.settle() }
        val next = host.nodes.single() as AnchorNode
        assertTrue(node.isDestroyed)
        assertEquals("The lamp stands where the chair was left", dragged, next.anchor)
        assertFalse(dragged.isDetached)
        assertTrue(next.isVisible)
    }

    @Test
    fun `a placed object keeps the size it has when fingers in motion lift`() = runTest {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(FrameInput(0L, tracking = true, surfaceAvailable = true))
        val result = AutoPlacementResult(newAnchor(), null, Pose.IDENTITY, null)
        lateinit var content: Node
        val host = Host(this, engine) {
            AutoPlacementNode(result, state) { content = checkNotNull(parentNode) }
        }
        val gestures = GestureDetector(RuntimeEnvironment.getApplication(), null)
        var clock = 1_000L
        fun send(action: Int, span: Float, fingers: Int = 2) {
            val event = MotionEvent.obtain(
                1_000L, clock, action, fingers,
                Array(fingers) { MotionEvent.PointerProperties().apply { id = it } },
                Array(fingers) {
                    MotionEvent.PointerCoords().apply { x = 100f + it * span; y = 500f; pressure = 1f }
                },
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            gestures.onTouchEvent(event, HitResult(content))
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT

        send(MotionEvent.ACTION_DOWN, 400f, fingers = 1)
        send(MotionEvent.ACTION_POINTER_DOWN or second, 400f)
        for (span in 410..700 step 10) {
            clock += 16L
            send(MotionEvent.ACTION_MOVE, span.toFloat())
        }
        val held = state.scaleFactor
        assertTrue("$held", held > 1.4f)
        clock += 2L
        send(MotionEvent.ACTION_POINTER_UP or second, 700f)
        send(MotionEvent.ACTION_UP, 700f, fingers = 1)
        assertTrue("released in motion", gestures.isCoasting)
        repeat(60) { gestures.advanceInertia(1f / 60f) }
        host.settle()

        assertEquals(held, state.scaleFactor, 0f)
        assertFalse("the pinch is over", state.isAdjusting)
    }

    @Test
    fun `a resolved cloud anchor takes over the content of the local one`() = runTest {
        val local = newAnchor()
        val resolved = newAnchor()
        var anchor by mutableStateOf(local)
        lateinit var model: Node
        val host = Host(this, engine) {
            CloudAnchorNode(anchor = anchor) { Node(apply = { model = this }) }
        }
        val placed = model

        anchor = resolved
        host.settle()

        val node = host.nodes.single() as CloudAnchorNode
        assertEquals(resolved, node.anchor)
        assertSame(placed, model)
        assertSame(node, model.parent)
        assertTrue(model.isVisible)
        assertTrue(local.isDetached)
        assertFalse(resolved.isDetached)
        assertEquals(setOf(node.entity, model.entity), host.drawn)
    }

    @Test
    fun `an anchor that leaves the state takes the node and the model with it`() = runTest {
        val first = newAnchor()
        var anchor by mutableStateOf<Anchor?>(first)
        lateinit var model: Node
        val host = Host(this, engine) {
            anchor?.let { AnchorNode(anchor = it) { Node(apply = { model = this }) } }
        }

        anchor = null
        host.settle()

        assertTrue(host.nodes.isEmpty())
        assertTrue(model.isDestroyed)
        assertTrue(first.isDetached)
        assertEquals(emptySet<Int>(), host.drawn)
    }

    /** Keep ARCore completions so the test can deliver one even after cancel(). */
    private class Resolver : Session() {
        val hosts = ArrayDeque<BiConsumer<String?, Anchor.CloudAnchorState>>()

        override fun hostCloudAnchorAsync(
            anchor: Anchor,
            ttlDays: Int,
            callback: BiConsumer<String?, Anchor.CloudAnchorState>?,
        ): HostCloudAnchorFuture {
            hosts.addLast(checkNotNull(callback))
            return HostCloudAnchorFuture::class.java.getDeclaredConstructor(
                Session::class.java, Long::class.javaPrimitiveType, Long::class.javaPrimitiveType,
            ).apply { isAccessible = true }.newInstance(this, 0L, 0L)
        }

        val pending = ArrayDeque<BiConsumer<Anchor?, Anchor.CloudAnchorState>>()

        override fun resolveCloudAnchorAsync(
            cloudAnchorId: String,
            callback: BiConsumer<Anchor?, Anchor.CloudAnchorState>?,
        ): ResolveCloudAnchorFuture {
            pending.addLast(checkNotNull(callback))
            return ResolveCloudAnchorFuture::class.java.getDeclaredConstructor(
                Session::class.java, Long::class.javaPrimitiveType, Long::class.javaPrimitiveType,
            ).apply { isAccessible = true }.newInstance(this, 0L, 0L)
        }
    }

    @Test
    fun `crossed announcements keep both hosted frames until a replacement resolves`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val alice = CollaborativeSession(hub.join("alice"), ioDispatcher = dispatcher)
        val bob = CollaborativeSession(hub.join("bob"), ioDispatcher = dispatcher)
        val ar = Resolver()
        try {
            alice.start()
            bob.start()
            runCurrent()
            alice.host(ar, newAnchor(), engine)
            bob.host(ar, newAnchor(), engine)
            assertNull(alice.sharedAnchorNode)
            assertNull(bob.sharedAnchorNode)
            ar.hosts.removeFirst().accept("a", Anchor.CloudAnchorState.SUCCESS)
            ar.hosts.removeFirst().accept("b", Anchor.CloudAnchorState.SUCCESS)
            val first = checkNotNull(alice.sharedAnchorNode)
            val second = checkNotNull(bob.sharedAnchorNode)
            runCurrent()
            assertEquals("b", alice.sharedCloudAnchorId)
            assertEquals("a", bob.sharedCloudAnchorId)
            assertSame(first, alice.sharedAnchorNode)
            assertSame(second, bob.sharedAnchorNode)

            alice.resolve(engine, ar, "b")
            assertSame(first, alice.sharedAnchorNode)
            val replacement = newAnchor()
            ar.pending.removeFirst().accept(replacement, Anchor.CloudAnchorState.SUCCESS)
            assertSame(replacement, alice.sharedAnchorNode?.anchor)
            assertSame(second, bob.sharedAnchorNode)
        } finally {
            alice.stop()
            bob.stop()
        }
    }

    @Test
    fun `a joiner keeps the working frame through a failed replacement`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val alice = CollaborativeSession(hub.join("alice"), ioDispatcher = dispatcher)
        val bob = CollaborativeSession(hub.join("bob"), ioDispatcher = dispatcher)
        val carol = CollaborativeSession(hub.join("carol"), ioDispatcher = dispatcher)
        val ar = Resolver()
        val results = mutableListOf<CloudAnchorNode?>()
        try {
            alice.start()
            alice.testOnlyCaptureHostedCompletion()("room")
            alice.placeNode("lamp", "lamp", FloatArray(3), floatArrayOf(0f, 0f, 0f, 1f))
            runCurrent()
            bob.start()
            runCurrent()
            var shown: CloudAnchorNode? = null
            val screen = Host(this, engine) { shown = bob.sharedAnchorNode }
            val id = checkNotNull(bob.sharedCloudAnchorId)
            bob.resolve(engine, ar, id, results::add)

            // Bob is the only remaining holder. Even if his resolve never
            // finishes, Carol gets the entire room and can keep editing it.
            alice.stop()
            carol.start()
            screen.settle()
            assertNull(shown)
            assertEquals("room", carol.sharedCloudAnchorId)
            assertEquals("lamp", carol.placedNodes.single().nodeKey)
            carol.removeNode("lamp")
            screen.settle()
            assertTrue(bob.placedNodes.isEmpty())

            bob.resolve(engine, ar, id, results::add) // Retry a stalled resolve.
            val stale = newAnchor()
            ar.pending.removeFirst().accept(stale, Anchor.CloudAnchorState.SUCCESS)
            assertTrue(stale.isDetached)
            assertTrue(results.isEmpty())
            ar.pending.removeFirst().accept(null, Anchor.CloudAnchorState.ERROR_CLOUD_ID_NOT_FOUND)
            screen.settle()
            assertNull(results.single())
            assertNull(shown)
            assertEquals(id, bob.sharedCloudAnchorId)

            bob.resolve(engine, ar, id, results::add)
            val resolved = newAnchor()
            ar.pending.removeFirst().accept(resolved, Anchor.CloudAnchorState.SUCCESS)
            screen.settle()
            assertSame(resolved, shown?.anchor)
            assertSame(shown, results.last())

            bob.resolve(engine, ar, id, results::add)
            carol.testOnlyCaptureHostedCompletion()("other-room")
            screen.settle()
            assertSame(resolved, shown?.anchor)
            val superseded = newAnchor()
            ar.pending.removeFirst().accept(superseded, Anchor.CloudAnchorState.SUCCESS)
            assertTrue(superseded.isDetached)
            assertNull(results.last())
            bob.resolve(engine, ar, "other-room", results::add)
            ar.pending.removeFirst().accept(null, Anchor.CloudAnchorState.ERROR_RESOLVING_LOCALIZATION_NO_MATCH)
            screen.settle()
            assertSame(resolved, shown?.anchor)
            assertNull(results.last())
        } finally {
            bob.stop()
            carol.stop()
            alice.stop()
        }
        assertEquals(3, detached.size)
    }

    private class Host(
        private val test: TestScope,
        engine: Engine,
        content: @Composable ARSceneScope.() -> Unit,
    ) {
        private val clock = BroadcastFrameClock()
        private var frameTime = 0L
        val nodes = mutableStateListOf<Node>()

        private val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(++lastScene)
        private val manager = SceneNodeManager(scene, CollisionSystem(withoutJni()))

        /** The entities in the Filament scene. */
        val drawn: Set<Int> get() = entities[scene.nativeObject].orEmpty()

        init {
            val scope = ARSceneScope(
                engine = engine,
                modelLoader = withoutJni(),
                materialLoader = withoutJni(),
                environmentLoader = withoutJni(),
                _nodes = nodes,
                nodeRemover = manager::removeNode,
            )
            // `ARSceneView`'s own sync of its nodes with the Filament scene.
            test.backgroundScope.launch {
                var shown = emptyList<Node>()
                snapshotFlow { nodes.toList() }.collect { now ->
                    (shown - now.toSet()).forEach { manager.removeNode(it) }
                    (now - shown.toSet()).forEach { manager.addNode(it) }
                    shown = now
                }
            }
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

    /** An anchor tracks until it is detached; it never tracks again after that. */
    @Implements(Anchor::class)
    class NativeAnchor {
        @RealObject private lateinit var anchor: Anchor

        @Implementation fun getPose(): Pose = Pose.IDENTITY

        @Implementation fun getTrackingState(): TrackingState =
            if (anchor in detached) TrackingState.STOPPED else TrackingState.TRACKING

        @Implementation fun detach() {
            detached += anchor
        }

        @Implementation protected fun finalize() = Unit
    }

    /** Another entity for every node, or a scene could not tell them apart. */
    @Implements(EntityManager::class)
    class OwnEntities : SessionDependencyShadows.EntityHandles() {
        @Implementation fun create(): Int = ++lastEntity
    }

    /** The entities a [Scene] was given and not asked to remove. */
    @Implements(Scene::class)
    class SceneEntities {
        @RealObject private lateinit var scene: Scene

        @Implementation fun addEntities(added: IntArray) {
            entities[scene.nativeObject] = entities[scene.nativeObject].orEmpty() + added.toSet()
        }

        @Implementation fun removeEntities(removed: IntArray) {
            entities[scene.nativeObject] = entities[scene.nativeObject].orEmpty() - removed.toSet()
        }
    }

    private companion object {
        val entities = mutableMapOf<Long, Set<Int>>()
        var lastScene = 0L
        var lastEntity = 0
        val detached = mutableListOf<Anchor>()

        /** Never reset: the nodes of an earlier test may still hold theirs. */
        var lastHandle = 0L
    }
}

/** A loader the composables under test never call: only its type is needed. */
private inline fun <reified T> withoutJni(): T {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafeClass.getMethod("allocateInstance", Class::class.java)
        .invoke(unsafe, T::class.java) as T
}
