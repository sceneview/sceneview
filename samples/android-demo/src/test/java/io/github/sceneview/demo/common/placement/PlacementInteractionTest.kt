package io.github.sceneview.demo.common.placement

import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.math.Rotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the placement screen says, and which node of a placed model takes which gesture. The emulator
 * never tracks, so these decisions are pure functions, pinned here
 * ([#3326](https://github.com/sceneview/sceneview/issues/3326)).
 *
 * That `PivotedModelNode` builds its two nodes from [PlacementHierarchy], and that gestures bubble
 * between them, needs a Filament engine: the device pass covers that half
 * ([#3735](https://github.com/sceneview/sceneview/issues/3735)).
 */
class PlacementInteractionTest {

    // ── PlacementHierarchy: who carries what (#3735) ─────────────────────────

    /**
     * Of the two nodes, the one the twist turns must be upright at rest: `quaternion *= delta` lands
     * in that node's own frame, so it is a yaw only while its local Y points up. An asset correction
     * put back on the rotating node fails here.
     */
    @Test
    fun `the node a twist turns is upright at rest, whatever the asset needed`() {
        val corrections = listOf(
            Rotation(),
            Rotation(x = -90f),
            Rotation(x = 90f, y = 45f),
            Rotation(y = 180f, z = 30f),
        )

        corrections.forEach { correction ->
            val roles = listOf(
                PlacementHierarchy.pivot(),
                PlacementHierarchy.content(correction),
            )

            // Exactly one node accepts rotation. Two would fight over the gesture; none
            // would make the model unturnable.
            val turning = roles.single { it.isEditable && it.isRotationEditable }

            assertEquals(
                "the node that rotates carries a rest tilt for asset correction " +
                    "$correction — a twist on it comes out as a pitch, which is #3735",
                0f,
                PlacementRotation.tiltDegrees(Quaternion.fromEuler(turning.restRotation)),
                1e-4f,
            )
        }
    }

    @Test
    fun `the asset correction rides the node that does not rotate`() {
        val correction = Rotation(x = -90f)
        val content = PlacementHierarchy.content(correction)

        assertEquals(correction, content.restRotation)
        assertFalse(
            "the correction and the twist must never share a node — that is the defect",
            content.isRotationEditable,
        )
        // It still has to be editable: it is the node with the collider, so it is the node
        // the finger touches, and `SceneView` leaks the gesture to the camera manipulator
        // unless the hit node counts as editable.
        assertTrue(content.isEditable)
        // The pinch does NOT live here: scaling the corrected child scales about the asset's
        // authored origin. It bubbles to the grounded pivot (§2.3).
        assertFalse(content.isScaleEditable)
    }

    @Test
    fun `the pinch and the twist share the grounded pivot`() {
        // §2.3 — both gestures act about the object's base, so the object grows up from the
        // floor and turns on it. One node owns both, and it is the upright one.
        val pivot = PlacementHierarchy.pivot()
        assertTrue(pivot.isScaleEditable)
        assertTrue(pivot.isRotationEditable)
    }

    @Test
    fun `neither node claims the drag, so it reaches the anchor`() {
        // The AnchorNode is the only node that can move in AR — it detaches its anchor,
        // follows a per-frame hit test and re-anchors. A `false` flag forwards the gesture
        // to the parent rather than swallowing it, so both nodes declining is what lets the
        // drag arrive there.
        assertFalse(PlacementHierarchy.pivot().isPositionEditable)
        assertFalse(PlacementHierarchy.content(Rotation()).isPositionEditable)
    }

    // ── Coaching: one line at a time (plan §2.2 copy) ───────────────────────

    private fun coaching(
        phase: PlacementPhase,
        hint: Boolean = false,
        dragOffSurface: Boolean = false,
        lowLight: Boolean = false,
    ) = placementCoaching(phase, gestureHintVisible = hint, dragOffSurface = dragOffSurface, lowLight = lowLight)

    @Test
    fun `the pill steps aside while the coaching overlay speaks, low light included`() {
        PlacementPhase.entries.forEach { phase ->
            // The coaching card names the reason itself ("Too dark"): one voice, no exception.
            assertNull(
                phase.name,
                placementCoaching(phase, gestureHintVisible = true, lowLight = true, coachingActive = true),
            )
            assertNull(placementCoaching(phase, gestureHintVisible = true, coachingActive = true))
        }
    }

    @Test
    fun `scanning says move slowly, and nothing about tapping`() {
        assertEquals(PlacementCoachingMessage.MOVE_SLOWLY, coaching(PlacementPhase.SCANNING))
    }

    @Test
    fun `the phases that show a card say nothing in the pill`() {
        // A card and a pill on the same phase is the duplication this layer exists to remove.
        listOf(
            PlacementPhase.NO_SURFACE,
            PlacementPhase.RECOVERY_FAILED,
            PlacementPhase.CAMERA_ERROR,
        ).forEach { phase ->
            assertNull("$phase belongs to the card", coaching(phase, hint = true))
            assertNotEquals(null, placementCard(phase))
        }
    }

    @Test
    fun `the init scrim owns the wait, so INITIALIZING says nothing`() {
        assertNull(coaching(PlacementPhase.INITIALIZING))
        assertNull(placementCard(PlacementPhase.INITIALIZING))
    }

    @Test
    fun `the phases with a pill have no card`() {
        listOf(
            PlacementPhase.SCANNING,
            PlacementPhase.PLACED,
            PlacementPhase.TRACKING_LOST,
            PlacementPhase.RECOVERING,
        ).forEach { phase -> assertNull("$phase has no card", placementCard(phase)) }
    }

    @Test
    fun `placed shows the gesture hint once, then goes quiet`() {
        assertEquals(PlacementCoachingMessage.GESTURE_HINT, coaching(PlacementPhase.PLACED, hint = true))
        assertNull(coaching(PlacementPhase.PLACED, hint = false))
    }

    @Test
    fun `a drag off every surface outranks the hint`() {
        assertEquals(
            PlacementCoachingMessage.KEEP_ON_SURFACE,
            coaching(PlacementPhase.PLACED, hint = true, dragOffSurface = true),
        )
    }

    @Test
    fun `tracking lost pauses, and adds the light line only in low light`() {
        assertEquals(PlacementCoachingMessage.TRACKING_PAUSED, coaching(PlacementPhase.TRACKING_LOST))
        assertEquals(
            PlacementCoachingMessage.TRACKING_PAUSED_LOW_LIGHT,
            coaching(PlacementPhase.TRACKING_LOST, lowLight = true),
        )
    }

    @Test
    fun `an open hint window cannot resurrect coaching over a lost camera`() {
        assertEquals(
            PlacementCoachingMessage.TRACKING_PAUSED,
            coaching(PlacementPhase.TRACKING_LOST, hint = true),
        )
    }

    @Test
    fun `recovering says it is finding the placement`() {
        assertEquals(PlacementCoachingMessage.FINDING_PLACEMENT, coaching(PlacementPhase.RECOVERING, hint = true))
    }

    @Test
    fun `every phase is either a pill, a card, or the scrim`() {
        // Exhaustive: no phase may be a black viewport with no words on it, except the one
        // the init scrim covers.
        PlacementPhase.entries.filter { it != PlacementPhase.INITIALIZING }.forEach { phase ->
            val speaks = coaching(phase, hint = true) != null || placementCard(phase) != null
            assertTrue("$phase says nothing", speaks)
        }
    }

    @Test
    fun `the camera-error fallback waits until after the init scrim has given up`() {
        // Derived, not restated: if the two were equal the scrim's exit and the card's
        // entrance would race on the same frame.
        assertTrue(PLACEMENT_STARTUP_STALL_MS > AR_CAMERA_INIT_SCRIM_TIMEOUT_MS)
    }
}
