package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Probe for #6169 at 2e973d2d7f: a piece pushed against its neighbor the way a phone delivers it,
 * one MOVE then one frame, 60 times a second. The emulator film runs at 2 frames a second: every
 * MOVE of a swipe lands between two frames there, the struck piece never steps aside under the
 * finger, and none of this shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemPushProbeTest {
    private val query = TotemShapeOverlapQuery
    private fun TotemKineticSimulation.frames(count: Int): Int =
        (1..count).count { step(0.016f, query) != null }

    /** Pushes [part] for [moves] frames; returns the contacts reported while pushing. */
    private fun TotemKineticSimulation.push(part: TotemPartId, right: Float, up: Float, moves: Int): Int {
        var contacts = 0
        repeat(moves) {
            if (updateDrag(part, right, up, query) != null) contacts++
            contacts += frames(1)
        }
        return contacts
    }

    /** Releases, then steps up to 12 s: the time it took to rest (or null) and the contacts meanwhile. */
    private fun TotemKineticSimulation.releaseAndSettle(part: TotemPartId): Pair<Float?, Int> {
        endDrag(part, cancelled = false)
        var contacts = 0
        for (i in 1..750) {
            contacts += frames(1)
            if (!needsFrames) return i * 0.016f to contacts
        }
        return null to contacts
    }

    private fun TotemKineticSimulation.overlaps(): String =
        TotemPartId.entries.mapNotNull { p -> query.overlappingParts(p, this).takeIf { it.isNotEmpty() }?.let { "$p>$it" } }
            .joinToString()

    @Test
    fun `vessel pushed down onto the base and held can be lifted back, then rests`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.TerracottaVessel, cameraYawRadians = 0f)
        sim.push(TotemPartId.TerracottaVessel, right = 0f, up = -0.002f, moves = 30)
        sim.frames(30) // finger still, half a second
        val vessel = sim.pieces.getValue(TotemPartId.TerracottaVessel)
        val heldAt = vessel.y
        val heldOverlaps = sim.overlaps()
        sim.push(TotemPartId.TerracottaVessel, right = 0f, up = 0.002f, moves = 10)
        val lifted = vessel.y - heldAt
        val (settledAt, contacts) = sim.releaseAndSettle(TotemPartId.TerracottaVessel)
        assertTrue(
            "held at y=$heldAt overlapping [$heldOverlaps]; asked +20 mm, lifted $lifted m; " +
                "after release settledAt=$settledAt contacts=$contacts overlaps=[${sim.overlaps()}]",
            lifted > 0.010f && settledAt != null && contacts <= 2 && sim.overlaps().isEmpty(),
        )
    }

    @Test
    fun `arch pushed into the spindle and held rests after release`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)
        sim.push(TotemPartId.CobaltArch, right = 0.004f, up = 0f, moves = 30)
        sim.frames(30)
        val (settledAt, contacts) = sim.releaseAndSettle(TotemPartId.CobaltArch)
        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        assertTrue(
            "settledAt=$settledAt contacts=$contacts arch x=${arch.x} z=${arch.z} overlaps=[${sim.overlaps()}]",
            settledAt != null && contacts <= 2 && sim.overlaps().isEmpty(),
        )
    }

    @Test
    fun `lens pushed up into the finial rests after release`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.EmeraldLens, cameraYawRadians = 0f)
        sim.push(TotemPartId.EmeraldLens, right = 0f, up = 0.002f, moves = 30)
        val (settledAt, contacts) = sim.releaseAndSettle(TotemPartId.EmeraldLens)
        val lens = sim.pieces.getValue(TotemPartId.EmeraldLens)
        assertTrue(
            "settledAt=$settledAt contacts=$contacts lens y=${lens.y} (pop pose is ${0.002f}) overlaps=[${sim.overlaps()}]",
            settledAt != null && contacts <= 2 && abs(lens.y - 0.002f) < 0.001f && sim.overlaps().isEmpty(),
        )
    }
}
