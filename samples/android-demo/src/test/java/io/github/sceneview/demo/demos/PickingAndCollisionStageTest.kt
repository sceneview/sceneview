package io.github.sceneview.demo.demos

import android.view.MotionEvent
import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.TOTEM_ASSET_PATH
import io.github.sceneview.demo.demos.internal.TOTEM_QA_DRAGGED
import io.github.sceneview.demo.demos.internal.TOTEM_QA_IDLE
import io.github.sceneview.demo.demos.internal.TOTEM_QA_IMPACT
import io.github.sceneview.demo.demos.internal.TOTEM_QA_TAPPED
import io.github.sceneview.demo.demos.internal.TotemCollisionEvent
import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import io.github.sceneview.demo.demos.internal.TotemTouchState
import io.github.sceneview.demo.demos.internal.handleTotemTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickingAndCollisionStageTest {

    private fun obtainEvent(action: Int, x: Float, y: Float, downTime: Long = 0L, eventTime: Long = 16L): MotionEvent =
        MotionEvent.obtain(downTime, eventTime, action, x, y, 0)

    private fun obtainSecondFingerDown(downTime: Long, eventTime: Long, x0: Float, y0: Float, x1: Float, y1: Float): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = x0; y = y0; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f },
        )
        val action = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        return MotionEvent.obtain(downTime, eventTime, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    // ── Real SceneView CollisionShape overlap & directional response ─────────

    @Test
    fun `tapping a piece pops it forward cleanly and tapping it again returns it home`() {
        val sim = TotemKineticSimulation(qaMode = false)
        assertTrue(sim.triggerTap(TotemPartId.CobaltArch))
        assertEquals(TotemPartId.CobaltArch, sim.selectedPart)

        var contacts = 0
        repeat(80) { if (sim.step(0.016f, TotemShapeOverlapQuery) != null) contacts++ }
        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        assertEquals("Selecting a piece must settle without rattling against neighbors", 0, contacts)
        assertTrue("Selected piece must slide forward cleanly (z=${arch.z})", arch.z > 0.06f)
        assertFalse("Simulation must stop requesting frames once settled", sim.needsFrames)

        assertFalse(sim.triggerTap(TotemPartId.CobaltArch))
        assertNull(sim.selectedPart)
        repeat(100) { if (sim.step(0.016f, TotemShapeOverlapQuery) != null) contacts++ }
        assertEquals("Deselecting must also settle with zero contacts", 0, contacts)
        assertEquals(0f, arch.z, 0.002f)
        assertFalse("Simulation must settle completely at rest", sim.needsFrames)
    }

    @Test
    fun `all six pieces are strictly non-overlapping at rest`() {
        val sim = TotemKineticSimulation(qaMode = false)
        for (part in TotemPartId.entries) {
            val overlaps = TotemShapeOverlapQuery.overlappingParts(part, sim)
            assertTrue("Rest pose must have zero overlaps for $part (got $overlaps)", overlaps.isEmpty())
        }
    }

    @Test
    fun `sliding cobalt arch rightward stops at the brass spindle and pushes brass bowl rightward`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)

        var collision: TotemCollisionEvent? = null
        repeat(16) {
            val hit = sim.updateDrag(TotemPartId.CobaltArch, deltaRight = 0.010f, deltaUp = 0f, overlapQuery = TotemShapeOverlapQuery)
            if (hit != null && collision == null) collision = hit
        }

        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        val brass = sim.pieces.getValue(TotemPartId.BrassCollar)
        assertNotNull("Arch leg must trigger a real CollisionShape hit on the brass spindle", collision)
        assertEquals(TotemPartId.CobaltArch, collision?.mover)
        assertEquals(TotemPartId.BrassCollar, collision?.neighbor)
        assertTrue("Arch must stop before passing through the brass spindle (x=${arch.x})", arch.x <= 0.082f)
        assertTrue("Struck brass bowl must be pushed rightward in the push direction (vx=${brass.vx})", brass.vx > 0.2f)
        assertTrue("Struck brass bowl must tilt rightward (vRoll=${brass.vRoll})", brass.vRoll < -10f)
        assertTrue("Both colliding parts must flash briefly", arch.contactGlow > 0.4f && brass.contactGlow > 0.4f)
    }

    @Test
    fun `pushing cobalt arch upward collides with emerald stone and chains upward into porcelain flame`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)

        var firstHit: TotemCollisionEvent? = null
        repeat(6) {
            val hit = sim.updateDrag(TotemPartId.CobaltArch, deltaRight = 0f, deltaUp = 0.006f, overlapQuery = TotemShapeOverlapQuery)
            if (hit != null && firstHit == null) firstHit = hit
        }
        assertEquals(TotemPartId.EmeraldLens, firstHit?.neighbor)
        assertTrue(
            "Emerald stone must be pushed upward in the exact push direction",
            sim.pieces.getValue(TotemPartId.EmeraldLens).vy > 0.2f,
        )

        sim.endDrag(TotemPartId.CobaltArch, cancelled = false)
        var chainHit: TotemCollisionEvent? = null
        var flameImpulseVy = 0f
        var maxFlameY = 0f
        repeat(12) {
            val hit = sim.step(0.016f, TotemShapeOverlapQuery)
            val flame = sim.pieces.getValue(TotemPartId.IvoryFinial)
            if (hit != null && hit.mover == TotemPartId.EmeraldLens && hit.neighbor == TotemPartId.IvoryFinial) {
                chainHit = hit
                flameImpulseVy = flame.vy
            }
            if (flame.y > maxFlameY) maxFlameY = flame.y
        }
        assertNotNull("Moving emerald stone must trigger a real CollisionShape hit on porcelain flame", chainHit)
        assertTrue(
            "Porcelain flame must receive an upward impulse from emerald stone (vy=$flameImpulseVy, maxY=$maxFlameY)",
            flameImpulseVy > 0.1f && maxFlameY > 0.005f,
        )
    }

    // ── Real MotionEvent gesture ownership (P1 & P2 regression tests) ────────

    @Test
    fun `two consecutive piece drags claim ACTION_DOWN through ACTION_UP so camera never sees a half stream`() {
        val sim = TotemKineticSimulation(qaMode = false)
        val touch = TotemTouchState()
        val selections = mutableListOf<TotemPartId?>()
        val taps = mutableListOf<TotemPartId>()
        val collisions = mutableListOf<TotemCollisionEvent>()

        fun send(ev: MotionEvent, picked: TotemPartId?): Boolean = try {
            handleTotemTouch(
                event = ev,
                touchState = touch,
                touchSlop = 16f,
                viewportWidthPx = 1080f,
                cameraYawRadians = 0f,
                pickPart = { picked },
                overlapQuery = TotemShapeOverlapQuery,
                simulation = sim,
                qaMode = false,
                onSelectionChanged = { selections.add(it) },
                onPartTapped = { taps.add(it) },
                onCollision = { collisions.add(it) },
                requestRender = {},
            )
        } finally {
            ev.recycle()
        }

        // First drag on Cobalt Arch: EVERY event from DOWN to UP must be consumed (true).
        assertTrue("ACTION_DOWN on piece must be claimed immediately", send(obtainEvent(MotionEvent.ACTION_DOWN, 540f, 900f, 0L, 0L), TotemPartId.CobaltArch))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 570f, 900f, 0L, 16L), TotemPartId.CobaltArch))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 640f, 900f, 0L, 32L), TotemPartId.CobaltArch))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_UP, 640f, 900f, 0L, 48L), TotemPartId.CobaltArch))
        assertFalse(sim.pieces.getValue(TotemPartId.CobaltArch).grabbed)

        // Second consecutive drag on Emerald Stone: again EVERY event from DOWN to UP is claimed.
        assertTrue("Second ACTION_DOWN on piece must also be claimed immediately", send(obtainEvent(MotionEvent.ACTION_DOWN, 540f, 700f, 100L, 100L), TotemPartId.EmeraldLens))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 500f, 700f, 100L, 116L), TotemPartId.EmeraldLens))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_UP, 500f, 700f, 100L, 132L), TotemPartId.EmeraldLens))
        assertFalse(sim.pieces.getValue(TotemPartId.EmeraldLens).grabbed)

        // Short drags must have updated the visible selection immediately (no silent selection).
        assertEquals(listOf(TotemPartId.CobaltArch, TotemPartId.EmeraldLens), selections)
        assertTrue("Drags must not fire tap callbacks", taps.isEmpty())

        // Background touch after two piece drags falls straight through to CameraManipulator.
        assertFalse(send(obtainEvent(MotionEvent.ACTION_DOWN, 60f, 200f, 200L, 200L), null))
        assertFalse(send(obtainEvent(MotionEvent.ACTION_MOVE, 160f, 200f, 200L, 216L), null))
        assertFalse(send(obtainEvent(MotionEvent.ACTION_UP, 160f, 200f, 200L, 232L), null))
    }

    @Test
    fun `tap on piece claims ACTION_DOWN and fires onPartTapped on ACTION_UP`() {
        val sim = TotemKineticSimulation(qaMode = false)
        val touch = TotemTouchState()
        val tapped = mutableListOf<TotemPartId>()

        fun send(ev: MotionEvent, picked: TotemPartId?): Boolean = try {
            handleTotemTouch(
                event = ev, touchState = touch, touchSlop = 20f, viewportWidthPx = 1080f, cameraYawRadians = 0f,
                pickPart = { picked }, overlapQuery = TotemShapeOverlapQuery, simulation = sim, qaMode = false,
                onSelectionChanged = {}, onPartTapped = { tapped.add(it); sim.triggerTap(it) }, onCollision = {}, requestRender = {},
            )
        } finally {
            ev.recycle()
        }

        assertTrue(send(obtainEvent(MotionEvent.ACTION_DOWN, 540f, 900f, 0L, 0L), TotemPartId.TerracottaVessel))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 545f, 904f, 0L, 16L), TotemPartId.TerracottaVessel))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_UP, 545f, 904f, 0L, 32L), TotemPartId.TerracottaVessel))

        assertEquals(listOf(TotemPartId.TerracottaVessel), tapped)
        assertEquals(TotemPartId.TerracottaVessel, sim.selectedPart)
    }

    @Test
    fun `second finger and ACTION_CANCEL release grabbed piece cleanly without leaking trailing events`() {
        val sim = TotemKineticSimulation(qaMode = false)
        val touch = TotemTouchState()

        fun send(ev: MotionEvent, picked: TotemPartId?): Boolean = try {
            handleTotemTouch(
                event = ev, touchState = touch, touchSlop = 16f, viewportWidthPx = 1080f, cameraYawRadians = 0f,
                pickPart = { picked }, overlapQuery = TotemShapeOverlapQuery, simulation = sim, qaMode = false,
                onSelectionChanged = {}, onPartTapped = {}, onCollision = {}, requestRender = {},
            )
        } finally {
            ev.recycle()
        }

        // Case 1: second finger arrives mid-drag.
        assertTrue(send(obtainEvent(MotionEvent.ACTION_DOWN, 540f, 900f, 0L, 0L), TotemPartId.CobaltArch))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 590f, 900f, 0L, 16L), TotemPartId.CobaltArch))
        assertTrue(sim.pieces.getValue(TotemPartId.CobaltArch).grabbed)
        assertTrue(send(obtainSecondFingerDown(0L, 32L, 590f, 900f, 300f, 900f), TotemPartId.CobaltArch))
        assertFalse("Second finger must release the piece immediately", sim.pieces.getValue(TotemPartId.CobaltArch).grabbed)
        assertTrue("Trailing MOVE stays consumed so camera gets no orphan events", send(obtainEvent(MotionEvent.ACTION_MOVE, 610f, 900f, 0L, 48L), TotemPartId.CobaltArch))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_UP, 610f, 900f, 0L, 64L), TotemPartId.CobaltArch))

        // Case 2: incoming call (ACTION_CANCEL) mid-drag.
        assertTrue(send(obtainEvent(MotionEvent.ACTION_DOWN, 540f, 700f, 100L, 100L), TotemPartId.EmeraldLens))
        assertTrue(send(obtainEvent(MotionEvent.ACTION_MOVE, 600f, 700f, 100L, 116L), TotemPartId.EmeraldLens))
        assertTrue(sim.pieces.getValue(TotemPartId.EmeraldLens).grabbed)
        assertTrue(send(obtainEvent(MotionEvent.ACTION_CANCEL, 600f, 700f, 100L, 132L), TotemPartId.EmeraldLens))
        assertFalse("ACTION_CANCEL must release the piece immediately", sim.pieces.getValue(TotemPartId.EmeraldLens).grabbed)
    }

    @Test
    fun `camera rotated 90 degrees drags symmetrically along screen right without hitting world X clamp`() {
        val sim = TotemKineticSimulation(qaMode = false)
        // Camera rotated +90 deg around Y -> camera right vector is (0, 0, -1).
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = (PI / 2.0).toFloat())
        repeat(10) { sim.updateDrag(TotemPartId.CobaltArch, deltaRight = 0.012f, deltaUp = 0f, overlapQuery = TotemShapeOverlapQuery) }

        val arch = sim.pieces.getValue(TotemPartId.CobaltArch)
        assertEquals("At 90 deg camera yaw, horizontal drag moves along world Z, not X", 0f, arch.x, 0.002f)
        assertTrue("Symmetric horizontal drag at 90 deg yaw should slide ~12 cm along -Z (got z=${arch.z})", arch.z < -0.10f)

        // Now drag back to +Z symmetrically: same reach on the opposite side.
        repeat(20) { sim.updateDrag(TotemPartId.CobaltArch, deltaRight = -0.012f, deltaUp = 0f, overlapQuery = TotemShapeOverlapQuery) }
        assertTrue("Opposite side must match symmetrically (got z=${arch.z})", arch.z > 0.10f)
    }

    @Test
    fun `held piece answers six alternating knocks left and right and stays quiet when held still`() {
        val sim = TotemKineticSimulation(qaMode = false)
        val bowl = sim.pieces.getValue(TotemPartId.BrassCollar)
        sim.beginDrag(TotemPartId.CobaltArch, cameraYawRadians = 0f)

        var knocks = 0
        for (i in 0 until 6) {
            val sign = if (i % 2 == 0) 1f else -1f
            var hitThisSwing = false
            for (stepIdx in 0 until 24) {
                val ev = sim.updateDrag(TotemPartId.CobaltArch, sign * 0.010f, 0f, TotemShapeOverlapQuery)
                sim.step(0.016f, TotemShapeOverlapQuery)
                if (ev != null) {
                    hitThisSwing = true
                    break
                }
            }
            if (hitThisSwing && bowl.contactGlow > 0.4f && bowl.vx * sign > 0.1f) {
                knocks++
            }
            // Wait past the 0.22 s pair cooldown before swinging back to the opposite side.
            repeat(18) { sim.step(0.016f, TotemShapeOverlapQuery) }
        }
        assertEquals("Holding a piece and knocking left/right 6 times must answer all 6 knocks", 6, knocks)

        // Hold the arch motionless against the spindle for 2.5 s: must not buzz in a loop.
        var holdContacts = 0
        var lateHoldContacts = 0
        for (frame in 1..150) {
            if (sim.step(0.016f, TotemShapeOverlapQuery) != null) {
                holdContacts++
                if (frame > 30) lateHoldContacts++
            }
        }
        assertTrue(
            "Holding a piece motionless against its neighbor must not buzz (holdContacts=$holdContacts, late=$lateHoldContacts)",
            holdContacts <= 1 && lateHoldContacts == 0,
        )

        // After releasing, the post-release contact cap and calm settle still apply.
        sim.endDrag(TotemPartId.CobaltArch, cancelled = false)
        var postReleaseContacts = 0
        var settled = false
        for (frame in 1..120) {
            if (sim.step(0.016f, TotemShapeOverlapQuery) != null) postReleaseContacts++
            if (!sim.needsFrames) {
                settled = true
                break
            }
        }
        assertTrue(
            "Must settle cleanly after release (settled=$settled, contacts=$postReleaseContacts)",
            settled && postReleaseContacts <= 3,
        )
    }

    @Test
    fun `qa states seed deterministic resting, tapped, dragged, and real-collision impact frames`() {
        val idle = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_IDLE)
        assertNull(idle.selectedPart)
        assertEquals(0f, idle.pieces.getValue(TotemPartId.CobaltArch).z, 0.0001f)

        val tapped = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_TAPPED)
        assertEquals(TotemPartId.CobaltArch, tapped.selectedPart)
        assertTrue(tapped.pieces.getValue(TotemPartId.CobaltArch).z > 0.07f)

        val dragged = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_DRAGGED)
        val draggedArch = dragged.pieces.getValue(TotemPartId.CobaltArch)
        assertTrue("Dragged arch must slide rightward without penetrating spindle (x=${draggedArch.x})", draggedArch.x in 0.06f..0.082f)

        val impact = TotemKineticSimulation(qaMode = true, qaState = TOTEM_QA_IMPACT)
        assertTrue("Impact frame must come from real spindle/neighbor collision", impact.pieces.getValue(TotemPartId.CobaltArch).contactGlow > 0.3f)
        assertTrue(
            "Impact frame must show real motion on a struck neighbor",
            abs(impact.pieces.getValue(TotemPartId.BrassCollar).roll) > 0.5f ||
                impact.pieces.getValue(TotemPartId.EmeraldLens).y > 0.005f,
        )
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
        assertEquals("procedural/atelier-totem.glb", TOTEM_ASSET_PATH)
    }
}
