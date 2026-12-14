@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.length
import io.github.sceneview.Aabb
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Camera paths demo's hero move: a seamless loop that keeps its subject framed. */
class CameraPathHeroTest {

    private val bounds = Aabb(center = Position(0f, 0.18f, 0f), halfExtent = Position(0.5f, 0.18f, 0.23f))
    private val fov = 46.4
    private val aspect = 0.47
    private val path = cinematicHeroPath(bounds, fov, aspect)

    @Test
    fun `the loop ends where it starts`() {
        val start = path.poseAt(0f).position
        val end = path.poseAt(HERO_PATH_SECONDS - 1e-4f).position
        assertTrue("seam gap ${length(end - start)}", length(end - start) < 1e-2f)
        assertTrue(path.loop)
    }

    @Test
    fun `the camera never comes closer than the push in, nor goes under the floor`() {
        val fit = fitDistanceForBounds(bounds, fov, aspect, elevationDegrees = 20.0)
        val nearest = HERO_BEATS.minOf { it.distanceScale } * fit
        (0..400).forEach { i ->
            val t = HERO_PATH_SECONDS * i / 400f
            val eye = path.poseAt(t).position
            assertTrue("eye under the floor at $t", eye.y > 0f)
            assertTrue("too close at $t", length(eye - bounds.center) > nearest * 0.95f)
        }
    }

    @Test
    fun `the move is the five beats over twenty seconds`() {
        assertEquals(5, HERO_BEATS.size)
        assertEquals(HERO_PATH_SECONDS, path.durationSeconds, 1e-4f)
        assertEquals(HERO_BEATS.first().azimuthDegrees + 360f, HERO_BEATS.last().azimuthDegrees, 1e-4f)
    }
}
