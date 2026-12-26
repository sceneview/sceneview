package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import dev.romainguy.kotlin.math.rotation
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Labels the right way up, the height read while the walls rise, and the next action after Done (#4732). */
class MeasureLiveTest {
    private val floorY = -1.4f

    // ── Label orientation ──────────────────────────────────────────────────────────────────

    private fun front(q: Quaternion): Float3 = rotation(q).z.xyz
    private fun top(q: Quaternion): Float3 = rotation(q).y.xyz

    private fun assertNear(expected: Float3, actual: Float3) {
        assertEquals("x", expected.x, actual.x, 1e-4f)
        assertEquals("y", expected.y, actual.y, 1e-4f)
        assertEquals("z", expected.z, actual.z, 1e-4f)
    }

    @Test
    fun `seen straight from above, the top follows the phone, whichever way it is held`() {
        val label = Position(0f, floorY, 0f)
        val eye = Position(0f, 0f, 0f)
        // The phone's top towards -Z, then turned to face the other way: +Z, then +X.
        for (up in listOf(Float3(0f, 0f, -1f), Float3(0f, 0f, 1f), Float3(1f, 0f, 0f))) {
            val q = measureLabelQuaternion(label, eye, up)
            assertNotNull(q)
            assertNear(Float3(0f, 1f, 0f), front(q!!))
            // A world-up billboard picks a fixed top here; the label must read along the screen.
            assertNear(up, top(q))
        }
    }

    @Test
    fun `seen at an angle, the label faces the eye and keeps the screen's up`() {
        val label = Position(0.5f, floorY, -1f)
        val eye = Position(0f, 0f, 0f)
        val toEye = normalize(Float3(eye.x - label.x, eye.y - label.y, eye.z - label.z))
        val cameraUp = normalize(Float3(0f, 0.6f, -0.8f))
        val q = measureLabelQuaternion(label, eye, cameraUp)!!
        assertNear(toEye, front(q))
        // The top is the screen's up made square to the line of sight: in the up/eye plane, upward.
        assertEquals(0f, dot(top(q), front(q)), 1e-4f)
        assertTrue(dot(top(q), cameraUp) > 0.5f)
    }

    @Test
    fun `phone rolled upside down rolls the label with it`() {
        val label = Position(0f, 0f, -2f)
        val eye = Position(0f, 0f, 0f)
        val q = measureLabelQuaternion(label, eye, Float3(0f, -1f, 0f))!!
        assertNear(Float3(0f, -1f, 0f), top(q))
    }

    @Test
    fun `no orientation on the eye or with the up along the sight line`() {
        assertNull(measureLabelQuaternion(Position(1f, 1f, 1f), Position(1f, 1f, 1f), Float3(0f, 1f, 0f)))
        assertNull(measureLabelQuaternion(Position(0f, -1f, 0f), Position(0f, 0f, 0f), Float3(0f, 1f, 0f)))
    }

    // ── Raising height (#4751) ─────────────────────────────────────────────────────────────

    @Test
    fun `the raising height is dropped as soon as the aim leaves the wall`() {
        assertNull(measureRaisingHeight(read = null, shown = 2.4f, epsilon = 0.005f))
        assertNull(measureRaisingHeight(read = null, shown = null, epsilon = 0.005f))
    }

    @Test
    fun `the raising height follows the read, without jitter`() {
        assertEquals(2.4f, measureRaisingHeight(read = 2.402f, shown = 2.4f, epsilon = 0.005f)!!, 0f)
        assertEquals(2.5f, measureRaisingHeight(read = 2.5f, shown = 2.4f, epsilon = 0.005f)!!, 0f)
    }

    // ── The add button's action ────────────────────────────────────────────────────────────

    @Test
    fun `a distance chain ended with Done makes the next point a new measure`() {
        var board = MeasureBoard<Int>().tap(1, false).tap(2, false)
        assertEquals(MeasureAction.Continue, measureAction(board, closes = false))
        board = board.finish()
        assertEquals(MeasureAction.StartNew, measureAction(board, closes = false))
        // Another mode has no measure of its own yet: a plain start.
        assertEquals(MeasureAction.Start, measureAction(board.withMode(MeasureMode.Wall), closes = false))
    }
}
