package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.PickingArenaSimulation
import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.PickingSubjectId
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PickingAndCollisionStageTest {

    @Test
    fun `objects colliding emit feedback spawn a shockwave and recoil apart`() {
        val sim = PickingArenaSimulation(qaMode = false)
        sim.attractCuePlayed = true

        val dish = sim.bodies.getValue(PickingSubjectId.Dish)
        val butterfly = sim.bodies.getValue(PickingSubjectId.Butterfly)
        val clock = sim.bodies.getValue(PickingSubjectId.Clock)
        butterfly.x = 0f
        butterfly.z = -0.45f
        dish.x = -0.18f
        dish.z = 0f
        dish.vx = 1.1f
        clock.x = 0.18f
        clock.z = 0f
        clock.vx = -1.1f

        val event = sim.step(0.016f)
        assertNotNull(event)
        assertEquals(PickingSubjectId.Dish, event?.first)
        assertEquals(PickingSubjectId.Clock, event?.second)
        assertEquals(1, sim.waves.size)
        assertTrue(dish.flash > 0.9f)
        assertTrue(clock.flash > 0.9f)
        assertTrue(dish.vx < 0f)
        assertTrue(clock.vx > 0f)
    }

    @Test
    fun `dragging respects circular arena bounds and rapid release leaves no stuck grab`() {
        val sim = PickingArenaSimulation(qaMode = false)
        sim.beginDrag(PickingSubjectId.Butterfly)
        sim.moveDrag(PickingSubjectId.Butterfly, rawX = 4.0f, rawZ = 4.0f, dt = 0.016f)

        val butterfly = sim.bodies.getValue(PickingSubjectId.Butterfly)
        val maxR = PickingStageMath.ARENA_RADIUS - PickingSubjectId.Butterfly.collisionRadius
        assertTrue(hypot(butterfly.x, butterfly.z) <= maxR + 1e-4f)
        assertTrue(butterfly.grabbed)

        sim.releaseGrab(vx = 0f, vz = 0f)
        assertFalse(butterfly.grabbed)
        assertEquals(0f, butterfly.vx, 1e-5f)
    }

    @Test
    fun `tapping a part hops the object and pins the 3D hit marker`() {
        val sim = PickingArenaSimulation(qaMode = false)
        val targetHit = Position(0.32f, 0.24f, 0.08f)
        sim.triggerTap(PickingSubjectId.Clock, targetHit)

        val clock = sim.bodies.getValue(PickingSubjectId.Clock)
        assertEquals(targetHit, sim.markerPosition)
        assertTrue(sim.attractCuePlayed)
        assertTrue(clock.hopVelocity > 0f)

        sim.step(0.02f)
        assertTrue(clock.hopOffset > 0f)
    }

    @Test
    fun `collider overlaps trigger separation and wave even at zero relative velocity`() {
        val sim = PickingArenaSimulation(qaMode = false)
        sim.attractCuePlayed = true

        val event = sim.step(
            dtSeconds = 0.016f,
            colliderOverlaps = setOf(PickingSubjectId.Dish to PickingSubjectId.Butterfly),
        )
        assertNotNull(event)
        assertEquals(1, sim.waves.size)
        assertTrue(sim.bodies.getValue(PickingSubjectId.Dish).flash > 0.9f)
        assertTrue(sim.bodies.getValue(PickingSubjectId.Butterfly).flash > 0.9f)
    }

    @Test
    fun `qa showcase seeds deterministic contact wave and clears cleanly on reset`() {
        val sim = PickingArenaSimulation(qaMode = true)
        assertEquals(1, sim.waves.size)
        assertNotNull(sim.markerPosition)
        assertTrue(sim.bodies.getValue(PickingSubjectId.Dish).flash > 0.8f)

        sim.reset(qaMode = false)
        assertTrue(sim.waves.isEmpty())
        assertNull(sim.markerPosition)
        assertEquals(0f, sim.bodies.getValue(PickingSubjectId.Dish).flash, 1e-5f)
    }

    @Test
    fun `orbit radius scales for portrait tablet and landscape without collapsing`() {
        val portrait = PickingStageMath.fitArenaOrbitRadius(restingAspect = 0.45f, compactHeight = false)
        val tablet = PickingStageMath.fitArenaOrbitRadius(restingAspect = 1.33f, compactHeight = false)
        val landscape = PickingStageMath.fitArenaOrbitRadius(restingAspect = 2.15f, compactHeight = true)

        assertTrue(portrait > tablet)
        assertTrue(landscape >= 0.8f)
        assertTrue(PickingStageMath.rayFloorIntersection(Position(0f, 1f, 0f), Position(0f, -1f, 0f), 0f) != null)
    }

    @Test
    fun `tilted model center height stays above floor plane`() {
        for (id in PickingSubjectId.entries) {
            val y = PickingStageMath.restingCenterY(id, Size(0.5f, 0.5f, 0.1f), longestRawExtent = 1f)
            assertTrue("${id.name} clipped floor: y=$y", y > 0.05f)
        }
    }

    @Test
    fun `all expected bundled glTF part names map to string resources`() {
        val expected = listOf(
            PickingSubjectId.Dish to "glassCover",
            PickingSubjectId.Dish to "glassDish",
            PickingSubjectId.Dish to "olives",
            PickingSubjectId.Dish to "goldLeaf",
            PickingSubjectId.Butterfly to "Left wing",
            PickingSubjectId.Butterfly to "Right wing",
            PickingSubjectId.Butterfly to "Body",
            PickingSubjectId.Clock to "wall_clock",
            PickingSubjectId.Clock to "wall_clock_hours_hand",
            PickingSubjectId.Clock to "wall_clock_minute_hand",
            PickingSubjectId.Clock to "wall_clock_second_hand",
        )
        for ((subject, part) in expected) {
            assertNotNull("Missing mapping for $subject::$part", PickingStageMath.knownPartLabelRes(subject, part))
        }
    }
}
