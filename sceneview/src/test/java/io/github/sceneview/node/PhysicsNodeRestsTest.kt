package io.github.sceneview.node

import com.google.android.filament.Engine
import com.google.android.filament.Scene
import io.github.sceneview.FrameRateGate
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The top-level `PhysicsNode(node, …, gravity = …)` lets its scene rest once the body rests.
 *
 * `SceneScope.PhysicsNode` got this in #3718. The top-level overload, the one that takes `gravity`
 * and `floorProvider`, still stepped from the public `node.onFrame`, which the scene reads as a
 * standing request for frames: a ball lying on the floor kept the scene drawing at full rate.
 *
 * Robolectric instruments the Filament package, so a real [Node] can be built and asked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class PhysicsNodeRestsTest {

    @Test
    fun `a sliding body keeps advancing after a flat landing`() {
        val node = Node(engine, 1)
        val body = PhysicsBody(node, restitution = 0f, initialVelocity = Position(1f, 0f, 0f))
        val detach = attachPhysicsStep(node, body)
        node.runFrames(10)
        assertFalse(body.isAsleep)
        assertTrue(node.position.x > 0.1f)
        detach()
    }

    private lateinit var engine: Engine

    @Before
    fun createEngineWithoutJni() {
        val constructor = Engine::class.java.getDeclaredConstructor(
            Long::class.javaPrimitiveType,
            Engine.Config::class.java
        )
        constructor.isAccessible = true
        engine = constructor.newInstance(1L, null)
    }

    private fun Node.runFrames(count: Int) {
        var time = 0L
        repeat(count) {
            time += 16_000_000L
            onFrame(time)
        }
    }

    @Test
    fun `a body at rest no longer asks for frames`() {
        val node = Node(engine, 1)
        val body = PhysicsBody(node = node, gravity = Position(0f, -1.62f, 0f))
        val detach = attachPhysicsStep(node, body)

        assertTrue("a falling body keeps the scene drawing", node.isFrameActive)

        node.runFrames(600)

        assertTrue(body.isAsleep)
        assertFalse("a body at rest lets the scene rest", node.isFrameActive)
        detach()
    }

    @Test
    fun `tilting gravity under a body at rest asks its scene for a frame`() {
        val node = Node(engine, 3)
        val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(7L)
        val gate = FrameRateGate()
        SceneRenderInvalidators.register(scene, RenderInvalidator().also { it.attach(gate) })
        node.attachedScene = scene
        val body = PhysicsBody(node = node)
        val detach = attachPhysicsStep(node, body)
        node.runFrames(600)
        assertTrue(body.isAsleep)
        // The view draws its last frames and parks.
        var now = 0L
        repeat(600) {
            now += 16_000_000L
            if (gate.shouldRender(node.isFrameActive, now)) gate.didRender(now)
        }
        assertTrue(gate.isSettled)

        // A device-orientation reading, or a slider above the scene: nothing touches the scene.
        body.gravity = Position(3f, -9f, 0f)

        assertTrue("the parked view is asked for a frame", gate.isDirty)
        assertTrue(node.isFrameActive)
        val before = node.position
        node.runFrames(10)
        assertTrue("the body slides", node.position.x > before.x)
        detach()
        SceneRenderInvalidators.unregister(scene)
    }

    @Test
    fun `physics and an animation observer on one node leave in either order`() {
        for (physicsLeavesFirst in listOf(true, false)) {
            val node = Node(engine, if (physicsLeavesFirst) 4 else 5)
            var observed = 0
            // What `rememberModelAnimationState` installs, before the physics.
            val removeObserver = node.addInternalFrameStep { observed++ }
            val body = PhysicsBody(node = node, initialVelocity = Position(1f, 5f, 0f))
            val detachPhysics = attachPhysicsStep(node, body)
            node.runFrames(2)
            assertEquals(2, observed)

            if (physicsLeavesFirst) detachPhysics() else removeObserver()
            val x = node.position.x
            node.runFrames(2)

            if (physicsLeavesFirst) {
                assertEquals("the observer still runs", 4, observed)
                assertEquals("the body no longer moves", x, node.position.x, 0f)
                removeObserver()
            } else {
                assertEquals("the observer has left", 2, observed)
                assertTrue("the body still moves", node.position.x > x)
                detachPhysics()
            }
            assertNull("nothing is left in the slot", node.internalOnFrame)
        }
    }

    @Test
    fun `the caller's onFrame is left alone and detaching restores the node`() {
        val node = Node(engine, 2)
        var callerFrames = 0
        val callerOnFrame: (Long) -> Unit = { callerFrames++ }
        node.onFrame = callerOnFrame
        val body = PhysicsBody(node = node)

        val detach = attachPhysicsStep(node, body)
        node.runFrames(3)
        detach()

        assertEquals(3, callerFrames)
        assertTrue(node.onFrame === callerOnFrame)
        assertNull(node.internalOnFrame)
    }
}
