package io.github.sceneview.node

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import io.github.sceneview.FrameRateGate
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.math.Position
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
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
    fun `the PhysicsNode example rolls to a stop and lets the scene park`() {
        val node = Node(engine, 1)
        val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val gate = FrameRateGate()
        SceneRenderInvalidators.register(scene, RenderInvalidator().also { it.attach(gate) })
        node.attachedScene = scene
        val body = PhysicsBody(node, restitution = 0.7f, initialVelocity = Position(0.5f, 2f, 0f))
        val detach = attachPhysicsStep(node, body)
        var sleepFrame = 0
        for (frame in 1..180) {
            val now = frame * 1_000_000_000L / 60
            node.onFrame(now)
            if (gate.shouldRender(node.isFrameActive, now)) gate.didRender(now)
            if (body.isAsleep && sleepFrame == 0) sleepFrame = frame
            if (frame == 90) {
                assertTrue(body.velocity.x > 0f && body.velocity.x < 0.5f)
                assertTrue(node.isFrameActive)
            }
        }
        assertTrue("Slept at frame $sleepFrame", sleepFrame in 108..120)
        assertEquals(0.74f, node.position.x, 0.03f)
        assertEquals(Position(), body.velocity)
        assertFalse(node.isFrameActive)
        assertTrue(gate.isSettled)
        detach()
        SceneRenderInvalidators.unregister(scene)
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
    fun `pushing a body at rest asks its scene for a frame and it rolls to rest again`() {
        val node = Node(engine, 6)
        val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(8L)
        val gate = FrameRateGate()
        SceneRenderInvalidators.register(scene, RenderInvalidator().also { it.attach(gate) })
        node.attachedScene = scene
        val body = PhysicsBody(node = node)
        val detach = attachPhysicsStep(node, body)
        node.runFrames(600)
        var now = 0L
        repeat(2) { push ->
            assertTrue(body.isAsleep)
            // The view draws its last frames and parks.
            repeat(600) {
                now += 16_000_000L
                if (gate.shouldRender(node.isFrameActive, now)) gate.didRender(now)
            }
            assertTrue(gate.isSettled)
            body.velocity = Position()
            assertTrue("a velocity of zero is not a push", body.isAsleep)
            assertFalse(gate.isDirty)

            // The same button, the same push, twice.
            body.velocity = Position(x = 1f)

            assertTrue("the parked view is asked for a frame", gate.isDirty)
            assertTrue(node.isFrameActive)
            node.runFrames(600)
            assertEquals("about 1 m a push", push + 1f, node.position.x, 0.1f * (push + 1))
        }
        assertTrue("it rests again", body.isAsleep)
        assertFalse(node.isFrameActive)
        detach()
        SceneRenderInvalidators.unregister(scene)
    }

    @Test
    fun `a recomposition never relaunches a body at rest`() = runTest {
        val node = Node(engine, 9)
        var revision by mutableStateOf(0)
        var observed = -1
        val composition = HeadlessComposition(this) {
            observed = revision
            // A new instance each time, as `linearVelocity = Position(x = 1f)` in an app gives.
            PhysicsNode(node = node, linearVelocity = Position(x = 1f))
        }
        node.runFrames(600)
        assertFalse(node.isFrameActive)
        val rest = node.position

        revision++
        composition.frame()

        assertEquals(1, observed)
        assertFalse(node.isFrameActive)
        node.runFrames(60)
        assertEquals(rest, node.position)
        composition.dispose()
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
