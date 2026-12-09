package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026 walkthrough, 03:24: after measuring a room, switching to another mode left the room's
 * labels and its "Wall 6 · 0 cm" readout on screen, piling up under the new mode's. Only the mode
 * on screen draws its figures and fills the card; the others stay on the board for undo.
 */
class MeasureModeSwitchLabelsTest {

    private fun room(): MeasureBoard<Int> = MeasureBoard<Int>(mode = MeasureMode.Room)
        .tap(1, false).tap(2, false).tap(3, false).tap(4, false).tap(5, false).tap(6, false)

    @Test
    fun `a room left behind leaves the camera view and the card`() {
        val distance = room().withMode(MeasureMode.Distance)
        assertFalse(distance.isOnScreen(0))
        assertNull(distance.readoutIndex)
        // Still on the board: undo and the plan see it.
        assertEquals(6, distance.allPoints.size)
    }

    @Test
    fun `each mode reads its own figure, and coming back shows the room again`() {
        val board = room().withMode(MeasureMode.Distance).tap(10, false).tap(11, false)
        assertFalse(board.isOnScreen(0))
        assertTrue(board.isOnScreen(1))
        assertEquals(1, board.readoutIndex)

        val back = board.withMode(MeasureMode.Room)
        assertTrue(back.isOnScreen(0))
        assertFalse(back.isOnScreen(1))
        assertEquals(0, back.readoutIndex)
    }

    @Test
    fun `nothing is on screen in Object mode, whose dimensions live elsewhere`() {
        val board = room().withMode(MeasureMode.Object)
        assertFalse(board.isOnScreen(0))
        assertNull(board.readoutIndex)
    }
}
