package io.github.sceneview.ar

import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Walking into the placed object hides it, looking at it closely does not (#5272). */
class PlacementPresenceTest {
    @Test fun `content that loads only above 0 is never told 0 between loading and its entrance`() {
        val placed = PlacementPhase.PLACED
        assertEquals("loading", 1f, placedContentOpacity(placed, pending = true, opacity = 0f), 0f)
        assertEquals("just loaded", 1f, placedContentOpacity(placed, pending = false, opacity = 0f), 0f)
        assertEquals("entering", 0.2f, placedContentOpacity(placed, pending = false, opacity = 0.2f), 0f)
        assertEquals(
            "tracking lost", 0f,
            placedContentOpacity(PlacementPhase.SCANNING, pending = false, opacity = 0f), 0f,
        )
    }

    private val washer = PlacementBounds(sizedContentCorners(Size(0.6f, 0.85f, 0.6f), Rotation()))
    private val mug = PlacementBounds(sizedContentCorners(Size(0.08f, 0.1f, 0.08f), Rotation()))

    @Test
    fun `the gap is measured to the nearest face, and is zero inside`() {
        assertEquals(0f, washer.gap(Position(0.1f, 0.4f, -0.2f)), 1e-6f)
        assertEquals(0.7f, washer.gap(Position(1f, 0.4f, 0f)), 1e-6f)
        assertEquals(0.5f, washer.gap(Position(0f, 1.35f, 0f)), 1e-6f)
        assertEquals(0.5f, washer.gap(Position(0.6f, 0.4f, 0.7f)), 1e-6f)
    }

    @Test
    fun `furniture hides at 15 cm and returns past 30 cm`() {
        val hide = PlacementProximity.hideDistance(washer)
        assertEquals(0.15f, hide, 1e-6f)
        var inside = false
        fun at(gap: Float): Boolean = PlacementProximity.isTooClose(inside, gap, hide).also { inside = it }
        assertFalse(at(0.16f))
        assertTrue(at(0.14f))
        assertTrue("no flicker at the limit", at(0.16f))
        assertTrue(at(0.29f))
        assertFalse(at(0.31f))
        assertFalse(at(0.16f))
    }

    @Test
    fun `a mug can be looked at from 5 cm`() {
        val hide = PlacementProximity.hideDistance(mug)
        assertEquals(0.03f, hide, 1e-6f)
        assertFalse(PlacementProximity.isTooClose(false, 0.05f, hide))
        assertTrue(PlacementProximity.isTooClose(false, 0f, hide))
    }

    @Test
    fun `a phone above the seat is inside the sofa's box, so nothing hides unless asked`() {
        val sofa = PlacementBounds(sizedContentCorners(Size(2f, 0.85f, 0.9f), Rotation()))
        // 80 cm from the floor, 40 cm above the fabric.
        val gap = sofa.gap(Position(0f, 0.8f, 0.1f))
        assertTrue(PlacementProximity.isTooClose(false, gap, PlacementProximity.hideDistance(sofa)))
        assertFalse(AutoPlacementState().hidesWhenTooClose)
    }

    @Test
    fun `an object made to be entered never hides, a corner sofa does`() {
        fun hides(w: Float, h: Float, d: Float, scale: Float = 1f) = PlacementProximity.isTooClose(
            false, 0f, PlacementProximity.hideDistance(
                PlacementBounds(sizedContentCorners(Size(w, h, d), Rotation())), scale,
            ),
        )
        assertFalse("car", hides(1.8f, 1.45f, 4.4f))
        assertFalse("room", hides(4f, 2.5f, 5f))
        assertTrue("room shrunk to a table-top model", hides(4f, 2.5f, 5f, scale = 0.1f))
        assertTrue("corner sofa", hides(2.6f, 0.85f, 2.1f))
        assertTrue("wardrobe", hides(2f, 2.2f, 0.6f))
    }

    @Test
    fun `the camera reaches the object's probe on tracked frames only`() {
        val state = AutoPlacementState()
        val seen = mutableListOf<Position>()
        state.contentProbe = { seen += it }
        state.onCamera(null)
        state.onCamera(Position(1f, 1.5f, 2f))
        state.onCamera(Position(1f, 1.501f, 2f))
        assertEquals(listOf(Position(1f, 1.5f, 2f), Position(1f, 1.501f, 2f)), seen)
        assertEquals("the height still moves in steps", 1.5f, state.cameraHeight!!, 0f)
    }
}
