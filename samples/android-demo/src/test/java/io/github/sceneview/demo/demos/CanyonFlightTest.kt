@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.buildCanyonMeshes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanyonFlightTest {
    private val terrain = CanyonTerrain()
    private val flight = CanyonFlight(terrain)

    @Test
    fun `the spline hits each keyframe with continuous velocity including at the seam`() {
        val step = 0.001f
        flight.keyframes.forEachIndexed { index, point ->
            val t = index * flight.keyframeSeconds
            val center = flight.positionAt(t)
            assertEquals(point, center)
            val incoming = (center - flight.positionAt(t - step)) / step
            val outgoing = (flight.positionAt(t + step) - center) / step
            assertTrue("velocity changes at keyframe ${index + 1}", length(incoming - outgoing) < 0.1f)
        }

        assertTrue(flight.loop)
        assertEquals(12f, flight.durationSeconds, 0f)
        assertEquals(flight.sample(0f), flight.sample(flight.durationSeconds))
        val before = flight.sample(flight.durationSeconds - step)
        val after = flight.sample(step)
        assertTrue(length(before.camera.position - after.camera.position) < 0.05f)
        assertTrue(dot(before.camera.forward, after.camera.forward) > 0.999f)
        assertTrue(dot(before.camera.right, after.camera.right) > 0.999f)
        assertEquals(0.25f, flight.leadTime(flight.durationSeconds - 0.125f, 0.125f), 1e-6f)
    }

    @Test
    fun `the chase camera clears both the height function and the rendered terrain`() {
        for (index in 0..6000) {
            val t = flight.durationSeconds * index / 6000f
            val frame = flight.sample(t)
            val eye = frame.camera.position
            val drone = frame.drone.position
            val surface = maxOf(terrain.height(eye.x, eye.z), terrain.surfaceHeight(eye.x, eye.z))
            assertTrue("camera clearance at ${t}s: ${eye.y - surface} m", eye.y - surface > 0.65f)
            assertTrue("drone clearance at ${t}s", drone.y - terrain.surfaceHeight(drone.x, drone.z) > 0.45f)
            assertTrue("drone outside chase framing at ${t}s",
                dot(frame.camera.forward, normalize(drone - eye)) > 0.95f)
        }
    }

    @Test
    fun `terrain and flight replay deterministically for the same seed`() {
        val a = CanyonTerrain(42)
        val b = CanyonTerrain(42)
        val c = CanyonTerrain(43)
        val firstFlight = CanyonFlight(a)
        val secondFlight = CanyonFlight(b)
        for (index in 0..100) {
            val t = index * 0.12f
            assertEquals(a.height(t, -t), b.height(t, -t), 0f)
            assertEquals(firstFlight.sample(t), secondFlight.sample(t))
        }
        assertNotEquals(a.height(3f, 3f), c.height(3f, 3f), 1e-4f)
        assertNotEquals(firstFlight.keyframes, CanyonFlight(c).keyframes)
    }

    @Test
    fun `playing and scrubbing to the same time give the same pose and bank`() {
        val player = CameraPathPlayer(flight)
        player.play()
        player.advanceFrame(1_000_000_000L)
        val played = player.advanceFrame(4_875_000_000L)
        val frame = flight.sample(player.seconds)
        player.pause()
        player.seekTo(11f)
        player.seekTo(3.875f)
        assertEquals(played, player.pose)
        assertEquals(frame, flight.sample(player.seconds))
    }

    @Test
    fun `sandstone bands share a phone-sized indexed heightfield`() {
        val meshes = buildCanyonMeshes(terrain)
        assertEquals(32_768, meshes.sumOf { it.indices.size / 3 })
        assertEquals(CanyonTerrain.TRIANGLE_COUNT, meshes.sumOf { it.indices.size / 3 })
        assertTrue(meshes.all { mesh -> mesh.indices.all { it in mesh.vertices.indices } })
    }
}
