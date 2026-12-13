package io.github.sceneview.demo.demos.internal

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ButterflyFlightTest {
    private val dt = 1f / 60f

    @Test
    fun seededRoutesStayInBoundsAndBelowTheSpeedLimitOnTableAndWallTargets() {
        for (seed in 0..12) {
            for (onWall in listOf(false, true)) {
                val flight = flyer(seed)
                var maxDepth = 0f
                repeat(600) {
                    val before = flight.position()
                    flight.advance(
                        dt, true, 3f, 3f, 3f,
                        upY = if (onWall) 0f else 1f,
                        upZ = if (onWall) 1f else 0f,
                    )
                    assertTrue(flight.x * flight.x + flight.z * flight.z <=
                        ButterflyFlight.ROOM_RADIUS * ButterflyFlight.ROOM_RADIUS + 0.0001f)
                    assertTrue(flight.y in 0f..ButterflyFlight.ROOM_DEPTH)
                    if (onWall) assertTrue(flight.z >= flight.perchZ - 0.00002f)
                    assertTrue(before.distanceTo(flight.position()) <= ButterflyFlight.MAX_SPEED * dt + 0.0001f)
                    maxDepth = maxOf(maxDepth, flight.y)
                }
                assertTrue("The butterfly should leave the picture", maxDepth > 0.55f)
                assertTrue(flight.isPerched)
            }
        }
    }

    @Test
    fun steersAroundACameraPlacedDirectlyOnTheRoute() {
        val nominal = flyer()
        repeat(245) { nominal.advance(dt, true, 3f, 3f, 3f) }
        val camera = nominal.position()
        assertTrue(camera.distanceTo(flyer().position()) > ButterflyFlight.CAMERA_DISTANCE)
        val flight = flyer()
        var closest = Float.POSITIVE_INFINITY
        var distanceFlown = 0f
        repeat(650) {
            val before = flight.position()
            flight.advance(dt, true, camera.x, camera.y, camera.z)
            val distance = camera.distanceTo(flight.position())
            closest = minOf(closest, distance)
            assertTrue("Camera clearance was ${distance}m", distance >= ButterflyFlight.CAMERA_DISTANCE - 0.00001f)
            assertTrue(flight.clearOfCamera)
            val step = before.distanceTo(flight.position())
            assertTrue(step <= ButterflyFlight.MAX_SPEED * dt + 0.0001f)
            distanceFlown += step
        }
        assertTrue("The test should exercise the avoidance zone", closest < 0.6f)
        assertTrue("Avoidance should keep the butterfly flying", distanceFlown > 1.5f)
        assertTrue(flight.isPerched)
    }

    @Test
    fun abruptCameraOverlapHidesTheButterflyWhileItEscapesAtFlightSpeed() {
        val flight = flyer()
        repeat(200) { flight.advance(dt, true, 3f, 3f, 3f) }
        val camera = flight.position()
        flight.advance(dt, true, camera.x, camera.y, camera.z)
        assertFalse(flight.clearOfCamera)
        assertTrue(camera.distanceTo(flight.position()) <= ButterflyFlight.MAX_SPEED * dt + 0.0001f)
        repeat(100) { flight.advance(dt, true, camera.x, camera.y, camera.z) }
        assertTrue(flight.clearOfCamera)
    }

    @Test
    fun takeoffIsStaggeredAndFlightReturnsToThePerchPose() {
        val first = flyer(delay = 1.2f)
        val later = flyer(delay = 4.2f)
        repeat(160) {
            first.advance(dt, true, 3f, 3f, 3f)
            later.advance(dt, true, 3f, 3f, 3f)
        }
        assertFalse(first.isPerched)
        assertTrue(later.isPerched)
        assertTrue(first.flapSpeed > later.flapSpeed)

        repeat(410) { first.advance(dt, true, 3f, 3f, 3f) }
        assertEquals(Point(first.perchX, first.perchY, first.perchZ), first.position())
        assertEquals(first.restYaw, first.yaw, 0.0001f)
        assertEquals(0f, first.pitch, 0.0001f)
        assertEquals(0f, first.bank, 0.0001f)
    }

    @Test
    fun losingTrackingReturnsToThePerchAndResetsTheTakeoffDelay() {
        val flight = flyer(delay = 1.2f)
        repeat(260) { flight.advance(dt, true, 3f, 3f, 3f) }
        assertFalse(flight.isPerched)
        repeat(120) {
            val before = flight.position()
            flight.advance(dt, false, 3f, 3f, 3f)
            assertTrue(before.distanceTo(flight.position()) <= ButterflyFlight.MAX_SPEED * dt + 0.0001f)
        }
        assertTrue(flight.isPerched)
        repeat(60) { flight.advance(dt, true, 3f, 3f, 3f) }
        assertTrue(flight.isPerched)
        repeat(60) { flight.advance(dt, true, 3f, 3f, 3f) }
        assertFalse(flight.isPerched)
    }

    @Test
    fun seedAndInputsReproduceTheFlightAcrossFrameCadences() {
        val first = flyer()
        val replay = flyer()
        val differentSeed = flyer(seed = 7)
        val fasterFrames = flyer()
        repeat(420) {
            first.advance(dt, true, 3f, 3f, 3f)
            replay.advance(dt, true, 3f, 3f, 3f)
            differentSeed.advance(dt, true, 3f, 3f, 3f)
            repeat(2) { fasterFrames.advance(dt / 2f, true, 3f, 3f, 3f) }
            assertEquals(first.position(), replay.position())
            assertTrue(first.position().distanceTo(fasterFrames.position()) < 0.0001f)
        }
        assertNotEquals(first.position(), differentSeed.position())
    }

    private fun flyer(seed: Int = 5761, delay: Float = 1.2f) =
        ButterflyFlight(seed, delay, perchX = 0.05f, perchY = 0.04f, perchZ = -0.02f)

    private fun ButterflyFlight.position() = Point(x, y, z)

    private data class Point(val x: Float, val y: Float, val z: Float) {
        fun distanceTo(other: Point): Float {
            val dx = x - other.x
            val dy = y - other.y
            val dz = z - other.z
            return sqrt(dx * dx + dy * dy + dz * dz)
        }
    }
}
