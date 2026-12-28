package io.github.sceneview

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.collision.PickMesh
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HotspotFrameTest {
    private val full = ViewportCoordinates(800, 600, 0, 0, 800, 600)
    // 90 degree field of view, looking down -Z from the origin. Near 1, far 5.
    private val perspective = Transform(
        x = Float4(1f, 0f, 0f, 0f),
        y = Float4(0f, 1f, 0f, 0f),
        z = Float4(0f, 0f, -1.5f, -1f),
        w = Float4(0f, 0f, -2.5f, 0f),
    )

    @Test
    fun `projection follows the point in surface pixels and inverts y`() {
        val frame = HotspotFrame(perspective, full, ViewportPadding.Zero)
        assertEquals(IntOffset(600, 150), frame.project(Position(1f, 1f, -2f), 1f) { _, _ -> false })
        assertEquals(IntOffset(500, 225), frame.project(Position(1f, 1f, -4f), 1f) { _, _ -> false })
    }

    @Test
    fun `padding gives the same anchor and note bounds with a clipped or a shifted lens`() {
        val padding = ViewportPadding(left = 100f, top = 120f, right = 300f, bottom = 80f)
        val shifted = paddedViewport(800, 600, padding).postProjectionTransform * perspective
        for (frame in listOf(
            HotspotFrame(shifted, full, padding),
            HotspotFrame(perspective, clippedViewport(800, 600, padding), padding),
        )) {
            assertEquals(IntRect(100, 120, 500, 520), frame.bounds)
            assertEquals(IntOffset(400, 220), frame.project(Position(1f, 1f, -2f), 1f) { _, _ -> false })
            assertNull(frame.project(Position(2.5f, 0f, -2f), 1f) { _, _ -> error("behind panel") })
        }
    }

    @Test
    fun `no mirrored button behind the eye or past the clipping planes`() {
        val frame = HotspotFrame(perspective, full, ViewportPadding.Zero)
        for (point in listOf(
            Position(z = 2f), Position(), Position(z = -0.5f), Position(z = -6f),
            Position(3f, 0f, -2f), Position(0f, -3f, -2f), Position(Float.NaN, 0f, -2f),
        )) {
            assertNull(frame.project(point, 1f) { _, _ -> error("outside the view") })
        }
    }

    @Test
    fun `a triangle hides the far side of the same mesh but neither itself nor the gap next to it`() {
        val frame = HotspotFrame(perspective, full, ViewportPadding.Zero)
        val mesh = requireNotNull(PickMesh.of(floatArrayOf(
            -1f, -1f, -2f, 1f, -1f, -2f, 0f, 1f, -2f,
        ), null))
        val world = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        fun pixel(point: Position) = frame.project(point, 2f) { ray, reach ->
            mesh.distance(ray, world, cullBackFaces = true, maxDistance = reach) != PickMesh.MISS
        }
        assertEquals(IntOffset(400, 300), pixel(Position(z = -2f)))
        // A position typed with two decimals lies slightly under the surface.
        assertEquals(IntOffset(400, 300), pixel(Position(z = -2.0035f)))
        assertNull(pixel(Position(z = -2.01f)))
        assertNull(pixel(Position(z = -4f)))
        assertEquals(IntOffset(500, 225), pixel(Position(1f, 1f, -4f)))
    }

    @Test
    fun `orthographic rays start at the projected near plane instead of the camera eye`() {
        val frame = HotspotFrame(Transform(), full, ViewportPadding.Zero)
        assertNull(frame.project(Position(0.5f, -0.25f, 0.5f), 1f) { ray, _ ->
            assertEquals(0.5, ray.originX, 0.0)
            assertEquals(-0.25, ray.originY, 0.0)
            assertEquals(-1.0, ray.originZ, 0.0)
            assertEquals(0.0, ray.directionX, 0.0)
            assertEquals(0.0, ray.directionY, 0.0)
            true
        })
    }
}
