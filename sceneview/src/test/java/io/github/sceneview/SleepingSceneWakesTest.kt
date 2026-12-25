package io.github.sceneview

import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import dev.romainguy.kotlin.math.Float2
import io.github.sceneview.material.MaterialWrites
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.material.setBaseColorIndex
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setParameter
import io.github.sceneview.material.setRoughness
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeFrameWorkTest
import io.github.sceneview.node.Node
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    shadows = [ModelNodeFrameWorkTest.SingleAnimation::class]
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

    private fun asleep(node: Node) = OnDemandScene(node).also {
        scenes += it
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
    fun `a colour changed on a sleeping scene is drawn, once`() {
        val gold = materialInstance()
        val changes = listOf<(MaterialInstance) -> Unit>(
            { it.setColor(Color.Red) },
            { it.setRoughness(0.1f) },
            { it.setBaseColorFactor(colorOf(1f, 0f, 0f)) },
            { it.setRoughnessFactor(0.1f) },
            { it.setBaseColorIndex(1) },
            { it.setParameter("uvScale", Float2(2f, 2f)) },
        )
        val scene = asleep(Node(engine))

        changes.forEachIndexed { index, change ->
            change(gold)
            assertTrue("change $index", scene.draw(ticks = 180) in 2..60)
            // What a `SideEffect` does when a screen recomposes: nothing to draw.
            change(gold)
            assertEquals("change $index written again", 0, scene.draw(ticks = 180))
        }
    }

    @Test
    fun `a colour written on every frame does not hold the scene awake`() {
        val material = materialInstance()
        val scene = OnDemandScene(Node(engine)).also { scenes += it }
        var frame = 0

        scene.draw(ticks = 180) { material.setRoughness(++frame / 1000f) }

        assertEquals(0, scene.draw(ticks = 180))
    }

    private fun materialInstance() = MaterialInstance::class.java
        .getDeclaredConstructor(Long::class.javaPrimitiveType)
        .apply { isAccessible = true }
        .newInstance(1L)

    /** An on-demand scene of one node on a virtual 60 Hz clock. */
    private inner class OnDemandScene(private val root: Node) {
        private val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .newInstance(1L)
        private val gate = FrameRateGate()
        private val invalidator = RenderInvalidator().apply { attach(gate) }
        private val activity = SceneFrameActivity()
        private val dispatch = SceneFrameDispatch()
        private val roots = listOf(root)

        /** Later than any `PlayingAnimation.startTime` taken during the test. */
        private var frameTimeNanos = System.nanoTime() + 1_000_000_000L

        init {
            SceneRenderInvalidators.register(scene, invalidator)
            MaterialWrites.watch(gate)
            root.attachedScene = scene
            activity.setRoots(roots)
        }

        /** Runs [ticks] display frames and returns how many of them the scene drew. */
        fun draw(ticks: Int, onFrame: () -> Unit = {}): Int = (1..ticks).count {
            frameTimeNanos += 16_666_667L
            if (gate.isSettled) return@count false // Parked: the loop does not run at all.
            dispatch.dispatch(roots, frameTimeNanos)
            gate.shouldRender(activity.hasActiveNode, frameTimeNanos).also { drawn ->
                if (drawn) {
                    onFrame()
                    gate.didRender(frameTimeNanos)
                }
            }
        }

        fun close() {
            activity.clear()
            root.attachedScene = null
            SceneRenderInvalidators.unregister(scene, invalidator)
            MaterialWrites.unwatch(gate)
        }
    }
}
