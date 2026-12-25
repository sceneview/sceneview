package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.math.Rotation

// What the placement screen decides without Compose, Filament or an ARCore session, so plain JVM
// tests can pin it: which node of a placed model takes which gesture, and the one sentence or card
// the screen shows.

/**
 * Which of the two nodes `PivotedModelNode` builds takes which gesture, and which one carries the
 * asset's own rotation ([#3735](https://github.com/sceneview/sceneview/issues/3735)).
 *
 * `NodeGestureDelegate` applies a twist with `node.quaternion *= delta`: the delta is in the node's
 * own frame, so it is a yaw only while that node's local Y points up. The node the twist turns must
 * therefore rest upright, and an asset correction, which may tilt, belongs to the other one.
 */
object PlacementHierarchy {

    /**
     * The node a twist and a pinch act on. It has no geometry, so a touch never lands on it: the
     * gesture bubbles up from [content]. It rests upright at the anchor, the object's base, so a
     * pinch grows the object up from the floor. It declines the drag, which goes on to the
     * `AnchorNode`, the only node that can move in AR.
     */
    fun pivot(): PlacementNodeRole = PlacementNodeRole(
        isEditable = true,
        isPositionEditable = false,
        isRotationEditable = true,
        isScaleEditable = true,
        restRotation = Rotation(),
    )

    /**
     * The node that renders and that the finger touches. It stays `isEditable`, or `SceneView` would
     * give the touch to the camera manipulator, and declines every axis so each gesture bubbles up.
     * It carries [assetCorrection]: no twist is ever applied to it.
     */
    fun content(assetCorrection: Rotation): PlacementNodeRole = PlacementNodeRole(
        isEditable = true,
        isPositionEditable = false,
        isRotationEditable = false,
        isScaleEditable = false,
        restRotation = assetCorrection,
    )
}

/**
 * One node's editing rights and rest rotation, as properties of the SDK's `Node`. [isEditable] gates
 * the other three flags. A `false` flag does not swallow the gesture, it forwards it to the parent:
 * that is how a node can take the touch and edit nothing.
 */
data class PlacementNodeRole(
    val isEditable: Boolean,
    val isPositionEditable: Boolean,
    val isRotationEditable: Boolean,
    val isScaleEditable: Boolean,
    val restRotation: Rotation,
)

// ── Coaching ─────────────────────────────────────────────────────────────────────────────

/**
 * The one sentence the placement screen may show in its pill, as a value rather than a
 * string — so *which* one is unit-testable and the wording stays in `strings.xml`.
 *
 * Exact copy per plan §2.2; nothing here asks the user to tap anything.
 */
enum class PlacementCoachingMessage {
    /** Scanning: "Move slowly to find a surface." */
    MOVE_SLOWLY,

    /** Tracking lost: "Tracking paused. Move slowly." */
    TRACKING_PAUSED,

    /** Tracking lost in the dark: "Try a brighter area." */
    TRACKING_PAUSED_LOW_LIGHT,

    /** Camera back, anchor not yet: "Finding your placement…" */
    FINDING_PLACEMENT,

    /** Just placed: "Drag to move. Pinch to resize. Twist to turn." — once. */
    GESTURE_HINT,

    /** A drag left every usable surface: "Keep the object on a surface." */
    KEEP_ON_SURFACE,
}

/** The help cards — the three phases that need a button, not a sentence (plan §2.2). */
enum class PlacementCard {
    /** "No surface found." — *View in 3D* / *Keep scanning*. */
    NO_SURFACE,

    /** Model handoff: a patient floor search, with Keep scanning as the main action. */
    STILL_LOOKING_FOR_FLOOR,

    /** "Couldn't recover this placement." — *Scan again*. */
    RECOVERY_FAILED,

    /** "Camera couldn't start." — *Try again*. */
    CAMERA_ERROR,

    /**
     * "Restart your phone" — "Its motion sensor isn't responding, and AR can't start without
     * it." No button: nothing the app can do starts a session whose gyroscope is silent (#4522).
     */
    MOTION_SENSOR_SILENT,
}

/**
 * How long the flow may sit in [PlacementPhase.INITIALIZING] before it concedes that AR is
 * not going to start, milliseconds. Derived from the init scrim's own timeout, so the scrim
 * owns the wait and this owns the second after it gives up.
 */
const val PLACEMENT_STARTUP_STALL_MS = AR_CAMERA_INIT_SCRIM_TIMEOUT_MS + 1_000L

/**
 * How long the post-placement gesture hint stays on screen, milliseconds — unless the user
 * starts a gesture first, which dismisses it. Six seconds, as the 3D AR Model Viewer app
 * holds its "Drag to move" line: three short sentences need the time to be read.
 */
const val PLACEMENT_GESTURE_HINT_MS = 6_000L

/**
 * How long the resize read-out lingers after a pinch ends while the model is **not** at
 * real-world size — a window to tap it back to 100 % instead of pinching back through the
 * detent by hand ([#3830](https://github.com/sceneview/sceneview/issues/3830), matching AR
 * Quick Look's persistent "100 %" affordance) — a "the window closes, try the gesture
 * again if you missed it" timing.
 */
const val PLACEMENT_SCALE_RESET_WINDOW_MS = 3_500L

/**
 * How long the read-out lingers once the model **is** at real-world size — nothing left to
 * tap, so this is only a brief confirmation blip rather than a lingering affordance.
 */
const val PLACEMENT_SCALE_CONFIRM_MS = 900L

/**
 * Picks the single coaching sentence for the current moment, or `null` for "say nothing".
 *
 * A card phase ([placementCard]) never also speaks in the pill; the placed phase speaks
 * only for the one-shot hint or while a drag is off-surface. Scanning speaks the whole
 * time: it is the one instruction the flow needs, because moving the phone *is* the input.
 *
 * While the SDK's animated coaching overlay is up ([coachingActive], i.e.
 * `ArGuidanceState.isCoaching`) the pill steps aside — one voice at a time, Apple's HIG rule
 * for coaching. The coaching card names the reason itself ("Too dark" and its fix), so low
 * light has no exception any more.
 */
fun placementCoaching(
    phase: PlacementPhase,
    gestureHintVisible: Boolean,
    dragOffSurface: Boolean = false,
    lowLight: Boolean = false,
    coachingActive: Boolean = false,
): PlacementCoachingMessage? = if (coachingActive) {
    null
} else when (phase) {
    PlacementPhase.INITIALIZING,
    PlacementPhase.NO_SURFACE,
    PlacementPhase.RECOVERY_FAILED,
    PlacementPhase.CAMERA_ERROR -> null

    PlacementPhase.SCANNING -> PlacementCoachingMessage.MOVE_SLOWLY

    PlacementPhase.TRACKING_LOST ->
        if (lowLight) {
            PlacementCoachingMessage.TRACKING_PAUSED_LOW_LIGHT
        } else {
            PlacementCoachingMessage.TRACKING_PAUSED
        }

    PlacementPhase.RECOVERING -> PlacementCoachingMessage.FINDING_PLACEMENT

    PlacementPhase.PLACED, PlacementPhase.ADJUSTING -> when {
        dragOffSurface -> PlacementCoachingMessage.KEEP_ON_SURFACE
        gestureHintVisible -> PlacementCoachingMessage.GESTURE_HINT
        else -> null
    }
}

/** Demo-only patience for a model handed over by View in AR; the SDK keeps its timeout. */
const val MODEL_HANDOFF_SEARCH_PATIENCE_MS = 20_000L

/**
 * Which help card the phase shows, or `null` — the pill and the card never coexist.
 *
 * [motionSensorSilent] outranks the phase: the session it describes never leaves
 * [PlacementPhase.INITIALIZING], and no other card's action can help it.
 */
fun placementCard(
    phase: PlacementPhase,
    motionSensorSilent: Boolean = false,
    modelHandoff: Boolean = false,
    searchElapsedMillis: Long = 0L,
): PlacementCard? = when {
    motionSensorSilent -> PlacementCard.MOTION_SENSOR_SILENT
    modelHandoff && phase == PlacementPhase.NO_SURFACE ->
        if (searchElapsedMillis >= MODEL_HANDOFF_SEARCH_PATIENCE_MS) {
            PlacementCard.STILL_LOOKING_FOR_FLOOR
        } else null
    else -> phaseCard(phase)
}

private fun phaseCard(phase: PlacementPhase): PlacementCard? = when (phase) {
    PlacementPhase.NO_SURFACE -> PlacementCard.NO_SURFACE
    PlacementPhase.RECOVERY_FAILED -> PlacementCard.RECOVERY_FAILED
    PlacementPhase.CAMERA_ERROR -> PlacementCard.CAMERA_ERROR
    else -> null
}
