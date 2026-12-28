package io.github.sceneview.node

import io.github.sceneview.Aabb
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShadowGroundFitTest {
    @Test
    fun fitsTheLowestPointAndKeepsA45DegreeShadowInsideTheFade() {
        val box = Aabb(Position(12f, -2f, -3f), Position(1f, 2f, 3f))
        val (floor, size) = checkNotNull(shadowGroundFit(box, null))
        assertEquals(Position(12f, -4f, -3f), floor)
        assertEquals(1f + 4f, size.x * 0.375f, 1e-5f)
        assertEquals(3f + 4f, size.z * 0.375f, 1e-5f)
        assertEquals(1f, size.y, 0f)
    }

    @Test
    fun aPinnedFloorAccountsForTheHorizontalOffsetAndHeightOfAJump() {
        val fixed = Position(0f)
        val box = Aabb(Position(-8f, 4f, 3f), Position(1f))
        val (floor, size) = checkNotNull(shadowGroundFit(box, fixed))
        assertEquals(fixed, floor)
        assertEquals(8f + 1f + 5f, size.x * 0.375f, 1e-5f)
        assertEquals(3f + 1f + 5f, size.z * 0.375f, 1e-5f)
    }

    @Test
    fun emptyOrInvalidBoxesNeverScaleTheGround() {
        assertNull(shadowGroundFit(Aabb(), null))
        assertNull(shadowGroundFit(Aabb(Position(Float.NaN), Position(1f)), null))
    }
}
