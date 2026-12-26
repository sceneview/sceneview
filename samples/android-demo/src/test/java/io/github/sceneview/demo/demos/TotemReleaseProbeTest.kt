package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Probe for #6169 at c6ded03d06: a piece let go where the spring cannot bring it back.
 *
 * 1 to 3: a drag is not held inside the box `step` clamps to (z up to 0.16), so a popped piece
 * dragged sideways with the camera turned is let go at z = 0.22; the first frame throws it back to
 * 0.16, into its neighbor, the move is refused, and so is every frame after it.
 * 4: a refused move is refused whole, so a piece whose straight way home crosses the spindle
 * knocks on it for ever instead of sliding along it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemReleaseProbeTest {
    private val query = TotemShapeOverlapQuery

    private fun TotemKineticSimulation.frames(count: Int): Int =
        (1..count).count { step(0.016f, query) != null }

    private fun TotemKineticSimulation.overlaps(): String =
        TotemPartId.entries.mapNotNull { p -> query.overlappingParts(p, this).takeIf { it.isNotEmpty() }?.let { "$p>$it" } }
            .joinToString()

    /** Steps up to 12 s: when it rested (or null), the contacts meanwhile, the longest move of [part] in one frame. */
    private fun TotemKineticSimulation.settle(part: TotemPartId): Triple<Float?, Int, Float> {
        val piece = pieces.getValue(part)
        var contacts = 0
        var jump = 0f
        for (i in 1..750) {
            val x = piece.x; val y = piece.y; val z = piece.z
            contacts += frames(1)
            val dx = piece.x - x; val dy = piece.y - y; val dz = piece.z - z
            jump = maxOf(jump, sqrt(dx * dx + dy * dy + dz * dz))
            if (!needsFrames) return Triple(i * 0.016f, contacts, jump)
        }
        return Triple(null, contacts, jump)
    }

    private fun popped(part: TotemPartId): TotemKineticSimulation =
        TotemKineticSimulation(qaMode = false).apply {
            triggerTap(part)
            frames(75)
        }

    private fun TotemKineticSimulation.push(part: TotemPartId, right: Float, up: Float, moves: Int) =
        repeat(moves) {
            updateDrag(part, right, up, query)
            frames(1)
        }

    @Test
    fun `lens popped then dragged a quarter screen sideways and down, camera a quarter turn away, rests`() {
        val part = TotemPartId.EmeraldLens
        val sim = popped(part)
        sim.beginDrag(part, cameraYawRadians = (-PI / 2).toFloat())
        sim.push(part, right = 0.14f / 60, up = -0.020f / 60, moves = 60)
        val piece = sim.pieces.getValue(part)
        val letGoAt = "x=${piece.x} y=${piece.y} z=${piece.z}"
        sim.endDrag(part, cancelled = false)
        val (settledAt, contacts, _) = sim.settle(part)
        assertTrue(
            "let go at $letGoAt; settledAt=$settledAt contacts=$contacts now z=${piece.z} overlaps=[${sim.overlaps()}]",
            settledAt != null && contacts <= 2 && sim.overlaps().isEmpty(),
        )
    }

    @Test
    fun `finial popped then dragged out and down, camera an eighth of a turn away, rests`() {
        val part = TotemPartId.IvoryFinial
        val sim = popped(part)
        sim.beginDrag(part, cameraYawRadians = (-PI / 4).toFloat())
        sim.push(part, right = 0.0035f, up = 0f, moves = 40)
        sim.push(part, right = 0f, up = -0.0015f, moves = 20)
        val piece = sim.pieces.getValue(part)
        val letGoAt = "x=${piece.x} y=${piece.y} z=${piece.z}"
        sim.endDrag(part, cancelled = false)
        val (settledAt, contacts, _) = sim.settle(part)
        assertTrue(
            "let go at $letGoAt; settledAt=$settledAt contacts=$contacts overlaps=[${sim.overlaps()}]",
            settledAt != null && contacts <= 2 && sim.overlaps().isEmpty(),
        )
    }

    @Test
    fun `arch popped then dragged straight sideways does not jump when let go`() {
        val part = TotemPartId.CobaltArch
        val sim = popped(part)
        sim.beginDrag(part, cameraYawRadians = (-PI / 2).toFloat())
        sim.push(part, right = 0.14f / 60, up = 0f, moves = 60)
        sim.endDrag(part, cancelled = false)
        val (settledAt, contacts, jump) = sim.settle(part)
        assertTrue(
            "settledAt=$settledAt contacts=$contacts longest move in one frame=${jump * 1000} mm",
            settledAt != null && contacts <= 2 && jump < 0.020f,
        )
    }

    @Test
    fun `bowl dragged aside, let go, another piece tapped at once - the bowl still comes home`() {
        val part = TotemPartId.BrassCollar
        val sim = popped(part)
        sim.beginDrag(part, cameraYawRadians = 0f)
        sim.push(part, right = 0.004f, up = 0f, moves = 35)
        sim.endDrag(part, cancelled = false)
        sim.frames(3)
        sim.triggerTap(TotemPartId.TerracottaVessel)
        val (settledAt, contacts, _) = sim.settle(part)
        val piece = sim.pieces.getValue(part)
        assertTrue(
            "settledAt=$settledAt contacts=$contacts bowl x=${piece.x} z=${piece.z} overlaps=[${sim.overlaps()}]",
            settledAt != null && contacts <= 3 && sim.overlaps().isEmpty(),
        )
    }
}
