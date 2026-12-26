package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SpatialAudioStageTest {

    @Test
    fun `floor projection clamps to stage bounds and works from ninety degree rotated camera`() {
        val center = SpatialAudioStage.projectRayToStageFloor(
            rayOrigin = Position(0f, 1f, 2f),
            rayDirection = Direction(0f, -0.57f, -1f),
        )
        assertNotNull(center)
        assertEquals(SpatialAudioStage.EMITTER_Y, center!!.y, 1e-5f)

        // Camera rotated 90 degrees (+X looking down -X): dragging toward -Z moves smoothly in Z.
        val sideDrag = SpatialAudioStage.projectRayToStageFloor(
            rayOrigin = Position(2f, 1f, 0f),
            rayDirection = Direction(-0.9f, -0.5f, -0.25f),
        )
        assertNotNull(sideDrag)
        assertTrue("rotated camera ray moves source along negative Z", sideDrag!!.z < -0.2f)
        assertTrue(
            "projected point stays inside drag radius",
            hypot(sideDrag.x, sideDrag.z) <= SpatialAudioStage.MAX_DRAG_RADIUS + 1e-5f,
        )

        // Far graze clamps smoothly onto MAX_DRAG_RADIUS instead of running off stage.
        val clamped = SpatialAudioStage.projectRayToStageFloor(
            rayOrigin = Position(0f, 1f, 2f),
            rayDirection = Direction(4f, -0.2f, -2f),
        )
        assertNotNull(clamped)
        assertEquals(SpatialAudioStage.MAX_DRAG_RADIUS, hypot(clamped!!.x, clamped.z), 1e-4f)

        // Horizontal/upward ray never hits the floor.
        assertNull(
            SpatialAudioStage.projectRayToStageFloor(
                rayOrigin = Position(0f, 1f, 2f),
                rayDirection = Direction(0f, 0.2f, -1f),
            )
        )
    }

    @Test
    fun `multi-touch drag session cancels cleanly on second finger and recovers on next drag`() {
        val session = SpatialAudioDragSession()
        assertTrue(session.onStartDrag())
        assertTrue(session.canMove(pointerCount = 1))

        assertTrue(session.onSecondaryOrCancel())
        assertFalse(session.canMove(pointerCount = 2))
        assertFalse(session.canMove(pointerCount = 1))
        assertFalse(session.onPrimaryUp())

        // Second consecutive drag works normally.
        assertTrue(session.onStartDrag())
        assertTrue(session.canMove(pointerCount = 1))
        assertTrue(session.onPrimaryUp())
        assertFalse(session.dragging)
    }
}
