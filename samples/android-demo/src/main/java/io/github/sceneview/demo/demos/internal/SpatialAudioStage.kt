package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.audio.AudioFalloff
import io.github.sceneview.demo.R
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * How the bell fades with distance.
 *
 * The two curves are picked together, for the distances the bell is heard from — 0.3 to 0.5 m. Each
 * makes a clear step between near and far, and they are far enough apart for the switch to be heard
 * at once, on a phone's own speaker: `SpatialAudioStageTest` holds both.
 */
internal enum class FalloffMode(@StringRes val label: Int, val curve: AudioFalloff) {
    /** Fades fast up close, then lingers, never quite silent. A `rolloffFactor` of 1 is physical. */
    Inverse(
        R.string.demo_spatial_audio_inverse,
        AudioFalloff.Inverse(refDistance = 0.22f, maxDistance = 3f, rolloffFactor = 2.5f),
    ),

    /** Full volume up to 0.33 m, then an even slope down to silence at 0.62 m. */
    Linear(R.string.demo_spatial_audio_linear, AudioFalloff.Linear(refDistance = 0.33f, maxDistance = 0.62f));

    val other: FalloffMode get() = if (this == Inverse) Linear else Inverse
}

/**
 * Pure geometry, hearing, framing and multi-touch drag mechanics for
 * [io.github.sceneview.demo.demos.SpatialAudioDemo].
 *
 * Kept engine-free so what each ear receives, the framing, ray-to-floor dragging, multi-finger
 * cancellation and rotated-camera dragging can be pinned on the JVM.
 */
internal object SpatialAudioStage {

    const val FLOOR_Y: Float = -0.18f

    /** Height of the bell, in the middle of the speaker's cabinet. */
    const val EMITTER_Y: Float = -0.06f

    /**
     * The listener's ears: over the center of the floor, a head higher than the bell. That height is
     * why the far ear keeps a little of the sound, as a real one does, instead of falling silent.
     */
    val EARS: Position = Position(0f, 0.12f, 0f)

    /**
     * Half-lengths of the speaker's path, an ellipse around the listener: closer at the sides, where
     * the bell is in one ear, farther ahead and behind.
     */
    const val PATH_HALF_X: Float = 0.28f
    const val PATH_HALF_Z: Float = 0.38f

    /** How close to the listener, and how far, the speaker can be dragged. */
    const val MIN_DRAG_RADIUS: Float = 0.25f
    const val MAX_DRAG_RADIUS: Float = 0.46f

    /** Where the path starts, and stands still in QA mode: at the listener's left. */
    const val START_ANGLE_RAD: Float = 2.66f
    const val TAU: Float = 2f * PI.toFloat()

    /** Radius of the speaker at its widest, the collar. */
    const val SPEAKER_RADIUS: Float = 0.164f

    /** The camera's lens, in millimeters. */
    const val FOCAL_LENGTH_MM: Double = 37.0

    /** What the camera looks at and turns around: the listener, at mid-height of the scene. */
    val CAMERA_TARGET: Position = Position(0f, -0.06f, 0f)

    const val CAMERA_AZIMUTH_DEGREES: Float = 24f
    private const val CAMERA_ELEVATION_DEGREES = 30f
    private const val FRAMING_EXTENT_XZ = 0.80f
    private const val FRAMING_EXTENT_Y = 0.40f
    private const val FRAMING_FILL = 0.92f

    /** How quickly a speaker dragged off its circle returns to it once the orbit resumes, per second. */
    private const val ORBIT_EASE_RATE = 3f

    /** How far the camera stands, in meters, in a free area of this [aspect] (width over height). */
    fun cameraDistance(aspect: Float): Float = fitOrbitRadius(
        extentX = FRAMING_EXTENT_XZ,
        extentY = FRAMING_EXTENT_Y,
        extentZ = FRAMING_EXTENT_XZ,
        aspect = aspect,
        elevationDegrees = CAMERA_ELEVATION_DEGREES,
        fill = FRAMING_FILL,
        focalLengthMm = FOCAL_LENGTH_MM,
    )

    /** Where the camera opens, and where Recenter brings it back: [distance] from [CAMERA_TARGET]. */
    fun cameraHome(distance: Float): Position {
        val azimuth = CAMERA_AZIMUTH_DEGREES / 360f * TAU
        val elevation = CAMERA_ELEVATION_DEGREES / 360f * TAU
        return CAMERA_TARGET + Position(
            x = distance * sin(azimuth) * cos(elevation),
            y = distance * sin(elevation),
            z = distance * cos(azimuth) * cos(elevation),
        )
    }

    /** [reach] after [seconds] of orbit: closer to 1, the path itself, without a jump. */
    fun easeToPath(reach: Float, seconds: Float): Float = 1f + (reach - 1f) * exp(-ORBIT_EASE_RATE * seconds)

    /** Where the bell is at [angleRad] of the path, or of the same ellipse [reach] times as large. */
    fun pathPosition(angleRad: Float, reach: Float = 1f): Position =
        Position(
            x = cos(angleRad) * PATH_HALF_X * reach,
            y = EMITTER_Y,
            z = sin(angleRad) * PATH_HALF_Z * reach,
        )

    /**
     * The part of the bell that reaches the left ear, then the right one, for a listener turned by
     * [headingDegrees] around the vertical axis (0 faces -Z, as a camera does).
     *
     * `SpatialAudioNode` pans by itself, from the pose given to `setSpatialAudioListenerPose`. This is
     * the same equal-power law, written out to draw what is heard.
     */
    fun earShares(bell: Position, headingDegrees: Float): Pair<Float, Float> {
        val heading = headingDegrees / 360f * TAU
        val right = Direction(x = cos(heading), z = -sin(heading))
        // -1 is all the way to the left, 1 all the way to the right.
        val pan = dot(normalize(bell - EARS), right)
        val angle = (pan + 1f) * TAU / 8f
        return cos(angle) to sin(angle)
    }

    /**
     * Where a screen ray `(rayOrigin, rayDirection)` meets the plane the speaker slides on. `null`
     * when it points away from that plane or runs along it.
     */
    fun projectRayToStageFloor(rayOrigin: Position, rayDirection: Direction): Position? {
        if (abs(rayDirection.y) < 1e-4f) return null
        val t = (EMITTER_Y - rayOrigin.y) / rayDirection.y
        if (t <= 0f) return null
        return Position(
            x = rayOrigin.x + rayDirection.x * t,
            y = EMITTER_Y,
            z = rayOrigin.z + rayDirection.z * t,
        )
    }
}

/**
 * Multi-touch guard for dragging the spatial audio beacon directly in 3D: a second finger
 * (`ACTION_POINTER_DOWN`) or `ACTION_CANCEL` ends the drag cleanly until every finger lifts.
 */
internal class SpatialAudioDragSession {
    var dragging: Boolean = false
        private set
    private var waitForAllPointersUp: Boolean = false
    private var grip: Position = Position()

    /**
     * Takes hold of a speaker standing at [source], by the point [under] the finger. The gap between
     * the two is kept for the whole drag: grabbed by its dome, whose ray lands well behind it, the
     * speaker does not jump back to that point.
     */
    fun onStartDrag(source: Position, under: Position?): Boolean {
        waitForAllPointersUp = false
        dragging = true
        grip = if (under != null) source - under else Position()
        return true
    }

    /**
     * Angle and reach, for [SpatialAudioStage.pathPosition], of a speaker whose finger is over [under].
     * It stops at [SpatialAudioStage.MAX_DRAG_RADIUS], and goes round the listener rather than through.
     */
    fun follow(under: Position?): Pair<Float, Float>? {
        val held = under?.plus(grip) ?: return null
        val direction = atan2(held.z, held.x)
        val radius = hypot(held.x, held.z)
            .coerceIn(SpatialAudioStage.MIN_DRAG_RADIUS, SpatialAudioStage.MAX_DRAG_RADIUS)
        val x = cos(direction) * radius / SpatialAudioStage.PATH_HALF_X
        val z = sin(direction) * radius / SpatialAudioStage.PATH_HALF_Z
        return atan2(z, x) to hypot(x, z)
    }

    fun canMove(pointerCount: Int): Boolean =
        dragging && !waitForAllPointersUp && pointerCount == 1

    fun onSecondaryOrCancel(): Boolean {
        val wasDragging = dragging
        dragging = false
        waitForAllPointersUp = true
        return wasDragging
    }

    fun onPrimaryUp(): Boolean {
        val wasDragging = dragging && !waitForAllPointersUp
        dragging = false
        waitForAllPointersUp = false
        return wasDragging
    }
}
