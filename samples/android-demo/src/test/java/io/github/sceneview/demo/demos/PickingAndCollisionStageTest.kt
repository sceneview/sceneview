package io.github.sceneview.demo.demos

import android.view.MotionEvent
import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.TOTEM_ASSET_PATH
import io.github.sceneview.demo.demos.internal.TOTEM_QA_DRAGGED
import io.github.sceneview.demo.demos.internal.TOTEM_QA_IDLE
import io.github.sceneview.demo.demos.internal.TOTEM_QA_IMPACT
import io.github.sceneview.demo.demos.internal.TOTEM_QA_TAPPED
import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemTouchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PickingAndCollisionStageTest {

    @Test
    fun `tapping a piece pops it forward and tapping it again returns it home`() {
        val sim = TotemKineticSimulation(qaMode = false)
        assertTrue(sim.triggerTap(TotemPartId.CobaltArch))
        assertEquals(TotemPartId.CobaltArch, sim.selectedPart)

        repeat(40) { sim.step(0.016f) }
        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        assertTrue("Selected piece should pop forward toward the viewer (z=${arch.z})", arch.z > 0.05f)
        assertTrue("Selected piece should lift slightly (y=${arch.y})", arch.y > 0.01f)

        // Tapping the same piece again deselects it and returns it smoothly to rest.
        assertFalse(sim.triggerTap(TotemPartId.CobaltArch))
        assertNull(sim.selectedPart)
        repeat(160) { sim.step(0.016f) }
        assertEquals(0f, arch.z, 0.002f)
        assertFalse("Simulation should stop requesting frames once settled", sim.needsFrames)
    }

    @Test
    fun `rapid repeated taps across every piece stay finite and bounded`() {
        val sim = TotemKineticSimulation(qaMode = false)
        repeat(24) { step ->
            val part = TotemPartId.entries[step % TotemPartId.entries.size]
            sim.triggerTap(part)
            sim.step(0.016f)
        }
        repeat(120) { sim.step(0.016f) }

        for (piece in sim.pieces.values) {
            assertTrue(piece.x.isFinite() && abs(piece.x) <= 0.22f)
            assertTrue(piece.y.isFinite() && piece.y in -0.02f..0.08f)
            assertTrue(piece.z.isFinite() && piece.z in -0.06f..0.14f)
            assertTrue(piece.pitch.isFinite() && abs(piece.pitch) <= 24f)
            assertTrue(piece.yaw.isFinite() && abs(piece.yaw) <= 28f)
            assertTrue(piece.roll.isFinite() && abs(piece.roll) <= 26f)
        }
    }

    @Test
    fun `sliding a piece sideways and releasing knocks neighboring pieces with contact glow`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.CobaltArch)
        assertTrue(sim.pieces.getValue(TotemPartId.CobaltArch).grabbed)

        // Slide smoothly sideways into the pull zone, then let go to snap back into the stack.
        repeat(4) { sim.updateDrag(TotemPartId.CobaltArch, deltaWorldX = 0.018f, deltaWorldZ = 0.005f) }
        val collision = sim.endDrag(TotemPartId.CobaltArch, cancelled = false)

        assertNotNull("Releasing a pulled piece should knock its neighbor", collision)
        assertEquals(TotemPartId.CobaltArch, collision?.mover)
        assertEquals(TotemPartId.EmeraldLens, collision?.neighbor)
        assertFalse("Piece must not stay grabbed after release", sim.pieces.getValue(TotemPartId.CobaltArch).grabbed)
        assertTrue("Struck neighbor should receive contact glow", sim.pieces.getValue(TotemPartId.EmeraldLens).contactGlow > 0.4f)

        sim.step(0.032f)
        assertTrue(
            "Struck neighbor should visibly recoil after knock",
            abs(sim.pieces.getValue(TotemPartId.EmeraldLens).roll) > 0.5f,
        )

        repeat(220) { sim.step(0.016f) }
        assertEquals("Contact glow must decay cleanly to zero", 0f, sim.pieces.getValue(TotemPartId.EmeraldLens).contactGlow, 0.01f)
    }

    @Test
    fun `cancelled drag from incoming call or second finger never leaves a piece stuck`() {
        val sim = TotemKineticSimulation(qaMode = false)
        val touch = TotemTouchState()
        touch.activePointerId = 0
        touch.candidatePart = TotemPartId.TerracottaVessel
        touch.dragging = true
        sim.beginDrag(TotemPartId.TerracottaVessel)
        sim.updateDrag(TotemPartId.TerracottaVessel, 0.07f, 0.02f)

        val event = sim.endDrag(TotemPartId.TerracottaVessel, cancelled = true)
        touch.clear()

        assertNull("Cancelled drag should not fire a synthetic knock", event)
        assertFalse(sim.pieces.getValue(TotemPartId.TerracottaVessel).grabbed)
        assertEquals(MotionEvent.INVALID_POINTER_ID, touch.activePointerId)
        assertFalse(touch.dragging)
    }

    @Test
    fun `qa states seed deterministic resting, tapped, dragged, and impact frames`() {
        val idle = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_IDLE)
        assertNull(idle.selectedPart)
        assertEquals(0f, idle.pieces.getValue(TotemPartId.CobaltArch).z, 0.0001f)

        val tapped = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_TAPPED)
        assertEquals(TotemPartId.CobaltArch, tapped.selectedPart)
        assertTrue(tapped.pieces.getValue(TotemPartId.CobaltArch).z > 0.07f)

        val dragged = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_DRAGGED)
        assertTrue(dragged.pieces.getValue(TotemPartId.CobaltArch).x > 0.10f)

        val impact = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_IMPACT)
        assertTrue(impact.pieces.getValue(TotemPartId.EmeraldLens).contactGlow > 0.8f)
        assertTrue(abs(impact.pieces.getValue(TotemPartId.IvoryFinial).roll) > 10f)
    }

    @Test
    fun `camera framing fits full totem across portrait, landscape, and tablet aspect ratios`() {
        val portrait = PickingStageMath.fitTotemOrbitRadius(aspect = 1080f / 2400f, compactHeight = false)
        val landscape = PickingStageMath.fitTotemOrbitRadius(aspect = 2400f / 1080f, compactHeight = true)
        val tablet = PickingStageMath.fitTotemOrbitRadius(aspect = 1600f / 2000f, compactHeight = false)

        for (radius in listOf(portrait, landscape, tablet)) {
            assertTrue("Orbit radius must be finite and positive (got $radius)", radius.isFinite() && radius > 1.0f && radius < 6.0f)
            val eye = PickingStageMath.homeCameraEye(radius)
            assertTrue(eye.z > 0f && eye.y > PickingStageMath.TOTEM_TARGET.y)
        }
    }

    @Test
    fun `all six gltf part names resolve cleanly and fallback formatter humanizes unknown names`() {
        assertEquals("procedural/atelier-totem.glb", TOTEM_ASSET_PATH)
        for (part in TotemPartId.entries) {
            assertEquals(part, TotemPartId.fromGltfName(part.gltfName))
        }
        assertNull(TotemPartId.fromGltfName("unknown_mesh"))
        assertEquals("Upper Rim", PickingStageMath.formatFallbackPartName("upper_rim"))
        assertEquals("Glass Dome", PickingStageMath.formatFallbackPartName("glassDome"))
    }
}
