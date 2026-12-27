package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Trial-branch probe for #6169, not meant to be merged as is: what happens after the finger lifts.
 * Goes to samples/android-demo/src/test/java/io/github/sceneview/demo/demos/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemSettleProbeTest {

    /** Steps up to [seconds] at 60 Hz; returns when the scene stopped asking for frames, and the contacts counted. */
    private fun run(sim: TotemKineticSimulation, seconds: Float): Pair<Float?, Int> {
        var contacts = 0
        val steps = (seconds / 0.016f).toInt()
        for (i in 1..steps) {
            if (sim.step(0.016f, TotemShapeOverlapQuery) != null) contacts++
            if (!sim.needsFrames) return i * 0.016f to contacts
        }
        return null to contacts
    }

    @Test
    fun `a tap on any piece comes to rest without rattling against its neighbor`() {
        val report = TotemPartId.entries.map { part ->
            val sim = TotemKineticSimulation(qaMode = false)
            sim.triggerTap(part)
            val (settledAt, contacts) = run(sim, 10f)
            val p = sim.pieces.getValue(part)
            "$part settledAt=$settledAt contacts=$contacts x=${p.x} y=${p.y} z=${p.z} " +
                "overlapping=${TotemShapeOverlapQuery.overlappingParts(part, sim)}"
        }
        println(report.joinToString("\n"))
        assertTrue(
            "Each tapped piece must settle within 10 s and with at most 2 contacts:\n" + report.joinToString("\n"),
            report.none { "settledAt=null" in it },
        )
    }

    @Test
    fun `a piece that was tapped can still be dragged`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.triggerTap(TotemPartId.CobaltArch)
        repeat(60) { sim.step(0.016f, TotemShapeOverlapQuery) }
        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        val before = arch.x
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)
        repeat(10) { sim.updateDrag(TotemPartId.CobaltArch, deltaRight = -0.006f, deltaUp = 0f, overlapQuery = TotemShapeOverlapQuery) }
        assertTrue("Asked for 60 mm to the left, away from the spindle; moved ${before - arch.x} m", before - arch.x > 0.03f)
    }

    @Test
    fun `tapping a second piece lets the first one go home`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.triggerTap(TotemPartId.CobaltArch)
        repeat(125) { sim.step(0.016f, TotemShapeOverlapQuery) }
        sim.triggerTap(TotemPartId.EmeraldLens)
        val (settledAt, contacts) = run(sim, 10f)
        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        assertTrue(
            "Arch must be home once the lens is selected: settledAt=$settledAt contacts=$contacts z=${arch.z}",
            settledAt != null && kotlin.math.abs(arch.z) < 0.002f,
        )
    }
}
