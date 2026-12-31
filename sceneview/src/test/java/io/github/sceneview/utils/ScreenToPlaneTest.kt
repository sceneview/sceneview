package io.github.sceneview.utils

import dev.romainguy.kotlin.math.Ray
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenToPlaneTest {
    @Test
    fun offCenterTouchesHaveTheSameDepthAlongTheCameraAxis() {
        val forward = Direction(x = -1f)
        val through = Position(1f, 4f, 2f)
        val origin = Position(3f, 0f, 0f)
        for (y in listOf(-2f, 0f, 2f)) {
            val ray = Ray(origin, Direction(-4f, y, 1f))
            val hit = checkNotNull(ray.onCameraPlane(through, forward))
            assertEquals(1f, hit.x, 1e-5f)
            assertEquals(y / 2f, hit.y, 1e-5f)
            assertEquals(0.5f, hit.z, 1e-5f)
        }
    }

    @Test
    fun aMissOrDegenerateProjectionNeverReturnsAnInvalidPoint() {
        val forward = Direction(z = -1f)
        val ray = Ray(Position(), forward)
        assertNull(ray.onCameraPlane(Position(z = 1f), forward))
        assertNull(ray.onCameraPlane(Position(z = -1f), Direction(x = 1f)))
        assertNull(ray.onCameraPlane(Position(z = Float.NaN), forward))
        assertNull(Ray(Position(), Direction(Float.NaN)).onCameraPlane(Position(), forward))
    }
}
