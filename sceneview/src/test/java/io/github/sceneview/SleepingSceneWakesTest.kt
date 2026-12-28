package io.github.sceneview

import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.utils.Manipulator
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.animation.LightCues
import io.github.sceneview.camera.CameraAnimator
import io.github.sceneview.camera.CameraShot
import io.github.sceneview.camera.CinematicCameraManipulator
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.wakeOnMoves
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.setBaseColorMap
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setEmissiveStrength
import io.github.sceneview.material.setParameter
import io.github.sceneview.material.setRoughness
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeFrameWorkTest
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject

/**
 * An animation, a move or a colour changed on a scene that has gone to sleep has to wake it.
 *
 * An idle scene is parked: its loop runs no frame, so it asks no node whether it is moving. A
 * button that starts an animation half a second after the last change used to do nothing on
 * screen until something else, a touch for instance, woke the scene.
 *
 * Real nodes, gate, activity set and per-frame plan, over a Filament without JNI (Robolectric).
 * Only the loop around them is the test's: it runs a tick when the gate says so, as `SceneView`
 * does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        ModelNodeFrameWorkTest.SingleAnimation::class,
        SleepingSceneWakesTest.SceneEntities::class,
        SleepingSceneWakesTest.OneMaterialEach::class,
        SleepingSceneWakesTest.OrbitHome::class,
    ]
)
class SleepingSceneWakesTest {

    private lateinit var engine: Engine
    private val scenes = mutableListOf<OnDemandScene>()

    @Before
    fun createEngineWithoutJni() {
        engine = FilamentWithoutJni.engine()
    }

    @After
    fun releaseScenes() = scenes.forEach { it.close() }

    private fun model() = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)

    private fun asleep(node: Node) = sceneOf(node).also {
        it.draw(ticks = 180)
        assertEquals("the scene has to be asleep before the change", 0, it.draw(ticks = 180))
    }

    @Test
    fun `playAnimation on a sleeping scene is drawn from the next frame on`() {
        val model = model()
        val scene = asleep(model)

        model.playAnimation(0)

        assertEquals(180, scene.draw(ticks = 180))
    }

    @Test
    fun `a paused clip lets the scene sleep and reverse playback wakes it`() {
        val model = model()
        val scene = asleep(model)
        model.playAnimation(0)
        scene.draw(60)
        model.setAnimationSpeed(0, 0f)
        scene.draw(60)
        assertEquals(0, scene.draw(180))

        model.setAnimationSpeed(0, -1f)
        assertEquals(180, scene.draw(180))
    }

    @Test
    fun `editing a paused clip in the public map wakes the scene`() {
        val model = model()
        val clip = ModelNode.PlayingAnimation(speed = 0f)
        model.playingAnimations = mutableMapOf(0 to clip)
        val scene = asleep(model)
        clip.speed = 1f
        assertEquals(180, scene.draw(180))
        clip.speed = 0f
        scene.draw(180)
        assertEquals(0, scene.draw(180))

        val replacement = clip.copy()
        model.playingAnimations.entries.single().setValue(replacement)
        scene.draw(180)
        clip.speed = 1f
        assertEquals(0, scene.draw(180))
        replacement.speed = 1f
        assertEquals(180, scene.draw(180))
    }

    @Test
    fun `removing the last paused clip gives framing and shadows a frame then rests`() {
        val stops = listOf<(ModelNode) -> Unit>(
            { it.stopAnimation(0) },
            { it.playingAnimations.clear() },
            { it.playingAnimations.keys.remove(0) },
            { it.playingAnimations.entries.removeAll { entry -> entry.key == 0 } },
            { it.playingAnimations = mutableMapOf() },
        )
        for ((index, stop) in stops.withIndex()) {
            val model = model()
            model.playAnimation(0, speed = 0f)
            val scene = asleep(model)
            stop(model)
            assertTrue("stop $index", scene.draw(1) > 0)
            assertTrue(autoFramingPlaybackSignature(listOf(model)).single().pausedClips.isEmpty())
            scene.draw(180)
            assertEquals(0, scene.draw(180))
        }
    }

    @Test
    fun `hiding a parent parks its animated model but never silences an app driver`() {
        val parent = Node(engine)
        val model = model().apply { this.parent = parent }
        val scene = asleep(parent)
        model.playAnimation(0)
        scene.draw(60)
        parent.isVisible = false
        scene.draw(60)
        assertEquals(0, scene.draw(180))

        var calls = 0
        model.onFrame = { calls++ }
        assertEquals(180, scene.draw(180))
        assertEquals(180, calls)
        model.onFrame = null
        scene.draw(60)
        assertEquals(0, scene.draw(180))

        parent.isVisible = true
        assertEquals(180, scene.draw(180))
    }

    @Test
    fun `play, stop, wait, play again`() {
        val model = model()
        val scene = asleep(model)
        model.playAnimation(0)
        scene.draw(ticks = 60)

        model.stopAnimation(0)
        scene.draw(ticks = 180)
        assertEquals("a stopped model lets the scene sleep", 0, scene.draw(ticks = 180))
        model.playAnimation(0)

        assertEquals(180, scene.draw(ticks = 180))
    }

    @Test
    fun `a map of animations assigned to a sleeping model is played`() {
        val model = model()
        val scene = asleep(model)

        model.playingAnimations = mutableMapOf(0 to ModelNode.PlayingAnimation())

        assertEquals(180, scene.draw(ticks = 180))
    }

    @Test
    fun `an onFrame driver set on a sleeping node runs`() {
        val node = Node(engine)
        val scene = asleep(node)
        var calls = 0

        node.onFrame = { calls++ }

        assertEquals(180, scene.draw(ticks = 180))
        assertEquals(180, calls)

        node.onFrame = null
        scene.draw(ticks = 180)
        assertEquals("a cleared driver lets the scene sleep", 0, scene.draw(ticks = 180))
    }

    @Test
    fun `a smooth move started on a sleeping node reaches its target, then the scene sleeps`() {
        val node = Node(engine)
        val scene = asleep(node)
        var arrived = false
        node.onSmoothEnd = { arrived = true }

        node.transform(Transform(position = Position(x = 1f)), smooth = true)
        scene.draw(ticks = 600)

        assertTrue(arrived)
        assertEquals(1f, node.position.x, 1e-3f)
        assertEquals(0, scene.draw(ticks = 180))
    }

    @Test
    fun `repeating a small model's target every frame finishes once and lets the scene sleep`() {
        val node = Node(engine).apply { scale = Scale(0.001f) }
        val scene = asleep(node)
        var ends = 0
        node.onSmoothEnd = { ends++ }
        val target = Transform(scale = Scale(0.002f))
        val recompose = { node.smoothTransform = Transform(target) }

        recompose()
        scene.draw(ticks = 1, onPresented = recompose)
        assertTrue(node.scale.x > 0.001f && node.scale.x < 0.002f)
        scene.draw(ticks = 240, onPresented = recompose)

        assertEquals(1, ends)
        assertEquals(target, node.transform)
        assertNull(node.smoothTransform)
        assertEquals(0, scene.draw(ticks = 180))
    }

    @Test
    fun `half a percent more of a model shown small is a change like another`() {
        val node = Node(engine).apply { scale = Scale(0.001f) }
        val scene = asleep(node)

        node.transform(scale = Scale(0.001005f), smooth = true)
        scene.draw(ticks = 180)

        assertEquals(0.001005f, node.scale.x, 1e-8f)
        assertEquals(0, scene.draw(ticks = 180))
    }

    @Test
    fun `a component that starts driving a sleeping node gets its frames`() {
        // What `PhysicsNode` does to the node it is given.
        val node = Node(engine)
        val scene = asleep(node)
        var falling = true

        val remove = node.addFrameActivityProvider { falling }
        assertEquals(180, scene.draw(ticks = 180))

        falling = false
        scene.draw(ticks = 180)
        assertEquals("a body at rest lets the scene sleep", 0, scene.draw(ticks = 180))
        remove()
        assertEquals("nothing moves when a component at rest leaves", 0, scene.draw(ticks = 180))
    }

    @Test
    fun `a smooth move to where the node already is draws nothing`() {
        val node = Node(engine)
        node.transform(Position(0.1f, 2.3f, -4.5f), Rotation(12f, 34f, 56f), Scale(0.37f))
        val scene = asleep(node)

        repeat(20) {
            // The matrix is rebuilt from the node's own rotation and scale: equal, but for rounding.
            node.transform(position = Position(0.1f, 2.3f, -4.5f), smooth = true)
            assertEquals("call ${it + 1}", 0, scene.draw(ticks = 60))
        }

        node.transform(position = Position(0.1f, 2.4f, -4.5f), smooth = true)
        assertTrue("another target is a move", scene.draw(ticks = 180) > 0)
        assertEquals(2.4f, node.position.y, 1e-3f)
    }

    @Test
    fun `a colour changed on a sleeping scene is drawn, once`() {
        val node = colouredNode()
        val scene = asleep(node)
        val changes = listOf<(MaterialInstance) -> Unit>(
            { it.setColor(Color.Red) },
            { it.setRoughness(0.1f) },
            { it.setBaseColorFactor(colorOf(1f, 0f, 0f)) },
            { it.setRoughnessFactor(0.1f) },
            { it.setBaseColorIndex(1) },
            { it.setParameter("uvScale", Float2(2f, 2f)) },
        )

        changes.forEachIndexed { index, change ->
            // The node returns a new Java object for the same material on every read.
            change(node.materialInstance)
            assertTrue("change $index", scene.draw(ticks = 180) in 2..60)
            change(node.materialInstance)
            assertEquals("change $index written again", 0, scene.draw(ticks = 180))
        }
    }

    @Test
    fun `a screen that recomposes on every frame and writes the same colour lets the scene sleep`() {
        val node = colouredNode()
        val scene = asleep(node)
        // `SideEffect { … }` in a screen that counts frames from `onFrame`.
        val recompose = { node.materialInstance.setBaseColorFactor(colorOf(1f, 0f, 0f)) }

        recompose()
        val drawn = scene.draw(ticks = 1_800, onPresented = recompose)

        assertTrue("$drawn frames in 30 s", drawn in 2..60)
    }

    @Test
    fun `a colour animated by the screen misses no frame, then lets the scene sleep`() {
        val node = colouredNode()
        val scene = asleep(node)
        val other = asleep(colouredNode(material = 2L))
        var frame = 0
        // `LaunchedEffect(Unit) { while (true) withFrameNanos { … } }` above `SceneView`.
        val animate = { node.materialInstance.setRoughness(++frame / 10_000f) }

        animate()
        other.requestRender()

        // Whichever of the two frame callbacks comes first.
        assertEquals(1_800, scene.draw(ticks = 1_800, onFrameStart = animate))
        assertEquals(1_800, scene.draw(ticks = 1_800, onFrameEnd = animate))
        assertTrue(scene.draw(ticks = 180) in 1..60)
        // A view that is awake for another reason, and does not draw this material.
        assertTrue(other.draw(ticks = 1_800, onFrameStart = animate) in 2..60)
    }

    @Test
    fun `a material animated in a scene leaves the others asleep`() {
        val animated = colouredNode(material = 1L)
        val still = colouredNode(material = 2L)
        val scene = asleep(animated)
        val other = asleep(still)
        var drawnByOther = 0

        repeat(600) {
            animated.materialInstance.setRoughness(it / 600f)
            scene.draw(ticks = 1)
            drawnByOther += other.draw(ticks = 1)
        }

        assertEquals(0, drawnByOther)
        still.materialInstance.setRoughness(0.5f)
        assertTrue(other.draw(ticks = 180) > 0)
    }

    @Test
    fun `a colour that onFrame animates keeps drawing, one that it repeats does not`() {
        val node = colouredNode()
        val scene = sceneOf(node)
        var frame = 0

        val animated = scene.draw(ticks = 1_800) { node.materialInstance.setRoughness(++frame / 10_000f) }
        val repeated = scene.draw(ticks = 1_800) { node.materialInstance.setRoughness(frame / 10_000f) }

        assertEquals(1_800, animated)
        assertTrue("$repeated frames in 30 s", repeated in 1..60)
    }

    @Test
    fun `an onFrame that pauses its animation for longer than the settle window ends it`() {
        val node = colouredNode()
        val scene = sceneOf(node)
        var frame = 0

        // On for a second, off for a second: why the docs send motion to `onAnimationFrame`.
        val drawn = scene.draw(ticks = 1_800) {
            node.materialInstance.setEmissiveStrength(LightCues.blink(++frame / 60f, periodSeconds = 2f))
        }

        assertTrue("$drawn frames in 30 s", drawn < 180)
    }

    @Test
    fun `an onFrame that animates another view's material does not hold its own awake`() {
        val scene = sceneOf(colouredNode(material = 1L))
        val shown = colouredNode(material = 2L)
        val other = asleep(shown)
        var frame = 0

        val drawn = scene.draw(ticks = 1_800) { shown.materialInstance.setRoughness(++frame / 10_000f) }

        assertTrue("$drawn frames in 30 s", drawn in 2..60)
        assertTrue("the last value is drawn", other.draw(ticks = 180) in 2..60)
    }

    @Test
    fun `a texture that onFrame repeats lets the scene sleep, another one is drawn`() {
        val node = colouredNode()
        val scene = sceneOf(node)
        val photos = List(2) { texture(it + 1L) }
        var frame = 0

        val repeated = scene.draw(ticks = 1_800) { node.materialInstance.setBaseColorMap(photos[0]) }
        node.requestRender()
        val alternated = scene.draw(ticks = 1_800) { node.materialInstance.setBaseColorMap(photos[++frame % 2]) }

        assertTrue("$repeated frames in 30 s", repeated in 2..60)
        assertEquals(1_800, alternated)
    }

    @Test
    fun `a texture written again is drawn again, its image may have changed`() {
        val node = colouredNode()
        val scene = asleep(node)
        val photo = texture(1L)

        repeat(2) {
            node.materialInstance.setBaseColorMap(photo)
            assertTrue("write ${it + 1}", scene.draw(ticks = 180) in 2..60)
        }
    }

    @Test
    fun `a value is forgotten when the picture changed in another way`() {
        val node = colouredNode()
        val scene = asleep(node)
        node.materialInstance.setRoughness(0.1f)
        scene.draw(ticks = 180)

        // Filament's own setter, which nobody sees, or another material at the same address.
        node.requestRender()
        scene.draw(ticks = 180)
        node.materialInstance.setRoughness(0.1f)

        assertTrue(scene.draw(ticks = 180) > 0)
    }

    @Test
    fun `another material at the address of a destroyed one is not taken for it`() {
        val node = Node(engine)
        val scene = asleep(node)
        val first = colouredNode(material = 7L).also { node.addChildNode(it) }
        scene.draw(ticks = 180)
        first.materialInstance.setRoughness(0.1f)
        scene.draw(ticks = 180)

        first.destroy()
        val second = colouredNode(material = 7L).also { node.addChildNode(it) }
        scene.draw(ticks = 180)
        second.materialInstance.setRoughness(0.1f)

        assertTrue(scene.draw(ticks = 180) > 0)
    }

    @Test
    fun `a button that moves the camera manipulator wakes the scene`() {
        val manipulator = CameraGestureDetector.DefaultCameraManipulator(
            Manipulator::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
                .apply { isAccessible = true }.newInstance(1L)
        )
        manipulator.setViewport(1080, 1920)
        val moves = mapOf<String, (CameraGestureDetector.CameraManipulator) -> Unit>(
            "zoom" to { it.scrollUpdate(0, 0, prevSeparation = 100f, currSeparation = 150f) },
            "double tap" to { it.doubleTapZoom(0, 0, zoomIn = true) },
        )
        val wrappers = listOf(
            manipulator,
            CinematicCameraManipulator(CameraAnimator(CameraShot(Position(0f), 35f, 32f, 3f)), manipulator),
        )
        for (wrapper in wrappers) for ((name, move) in moves) {
            val scene = asleep(Node(engine))
            val stop = scene.follow(wrapper)

            move(wrapper)
            assertTrue(name, scene.draw(ticks = 180) > 0)
            manipulator.stopInertia()

            wrapper.scrollUpdate(0, 0, prevSeparation = 100f, currSeparation = 100f)
            assertEquals("no pinch, no move", 0, scene.draw(ticks = 180))
            stop()
        }
    }

    /** A node that draws [material], a native address. */
    private fun colouredNode(material: Long = 1L) =
        RenderableNode(engine, entity = ++lastEntity).also { Drawn.materials[it.entity] = material }

    private fun texture(handle: Long) =
        Texture::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(handle)

    private fun sceneOf(node: Node) = OnDemandScene(node).also { scenes += it }

    /** What Filament answers about the entities of a scene and their materials. */
    private object Drawn {
        val entities = mutableMapOf<Long, Set<Int>>()
        val materials = mutableMapOf<Int, Long>()
    }

    @Implements(Scene::class)
    class SceneEntities {
        @RealObject private lateinit var scene: Scene

        private var entities
            get() = Drawn.entities[scene.nativeObject].orEmpty()
            set(value) = Drawn.entities.set(scene.nativeObject, value)

        @Implementation
        fun addEntities(added: IntArray) {
            entities += added.toSet()
        }

        @Implementation
        fun removeEntities(removed: IntArray) {
            entities -= removed.toSet()
        }

        @Implementation
        fun forEach(callback: Scene.ForEachCallback) =
            entities.forEach { callback.accept(it) }
    }

    @Implements(RenderableManager::class)
    class OneMaterialEach {
        @Implementation
        fun getInstance(entity: Int): Int = if (entity in Drawn.materials) entity else 0

        @Implementation
        fun getPrimitiveCount(instance: Int): Int = if (instance in Drawn.materials) 1 else 0

        @Implementation
        fun getMaterialInstanceAt(instance: Int, primitive: Int): MaterialInstance? =
            Drawn.materials[instance]?.let { MaterialInstance.wrap(it) }
    }

    /** A camera three metres away from the origin. */
    @Implements(Manipulator::class)
    class OrbitHome {
        @Implementation
        fun getLookAt(eye: FloatArray, target: FloatArray, up: FloatArray) {
            floatArrayOf(0f, 0f, 3f).copyInto(eye)
            FloatArray(3).copyInto(target)
            floatArrayOf(0f, 1f, 0f).copyInto(up)
        }
    }

    /** An on-demand scene of one node on a virtual 60 Hz clock. */
    private inner class OnDemandScene(private val root: Node) {
        private val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .newInstance(++lastScene)
        private val manager = SceneNodeManager(scene, CollisionSystem(View::class.java
            .getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)))
        private val gate = FrameRateGate()
        private val invalidator = RenderInvalidator().apply { attach(gate) }
        private val activity = SceneFrameActivity()
        private val dispatch = SceneFrameDispatch()
        private val roots = listOf(root)

        /** Later than any `PlayingAnimation.startTime` taken during the test. */
        private var frameTimeNanos = System.nanoTime() + 1_000_000_000L

        init {
            SceneRenderInvalidators.register(scene, invalidator)
            EngineRenderInvalidators.register(engine, invalidator)
            manager.addNode(root)
            activity.setRoots(roots)
        }

        fun requestRender() = gate.requestRender()

        /** Wakes on the moves of [manipulator], as `SceneView` does with its own. */
        fun follow(manipulator: CameraGestureDetector.CameraManipulator) =
            manipulator.wakeOnMoves(invalidator)

        /**
         * Runs [ticks] display frames and returns how many of them the scene drew. [onFrame] is
         * `SceneView(onFrame = …)`; [onPresented] is what it caused once the frame was over, and
         * [onFrameStart] or [onFrameEnd] another `withFrameNanos` of the screen, which runs before the
         * view's or after it.
         */
        fun draw(
            ticks: Int,
            onFrameStart: () -> Unit = {},
            onFrameEnd: () -> Unit = {},
            onPresented: () -> Unit = {},
            onFrame: () -> Unit = {},
        ): Int = (1..ticks).count {
            frameTimeNanos += 16_666_667L
            val parked = gate.isSettled
            onFrameStart()
            // The loop only joins the frames that start after it woke.
            (!parked && tick(onPresented, onFrame)).also { onFrameEnd() }
        }

        private fun tick(onPresented: () -> Unit, onFrame: () -> Unit): Boolean {
            dispatch.dispatch(roots, frameTimeNanos)
            return gate.shouldRender(activity.hasActiveNode, frameTimeNanos).also { drawn ->
                if (drawn) {
                    gate.observe({ onFrame() }, frameTimeNanos)
                    gate.didRender(frameTimeNanos)
                    onPresented()
                }
            }
        }

        fun close() {
            activity.clear()
            manager.removeNode(root)
            SceneRenderInvalidators.unregister(scene, invalidator)
            EngineRenderInvalidators.unregister(engine, invalidator)
        }
    }

    private companion object {
        var lastScene = 0L
        var lastEntity = 1_000
    }
}
