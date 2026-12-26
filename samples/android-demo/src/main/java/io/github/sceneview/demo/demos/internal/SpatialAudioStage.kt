package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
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
 * The two curves are picked together, for the distances this scene is heard from — about 1.5 to
 * 3.5 m. Far enough apart there that switching is heard at once, on a phone's own speaker:
 * `SpatialAudioStageTest` holds the gap.
 */
internal enum class FalloffMode(@StringRes val label: Int, val curve: AudioFalloff) {
    /** Physically realistic: fades fast up close, then lingers, never quite silent. */
    Inverse(R.string.demo_spatial_audio_inverse, AudioFalloff.Inverse(refDistance = 0.9f, maxDistance = 6.5f)),

    /** Full volume up to 1.5 m, then an even slope down to silence at 5 m. */
    Linear(R.string.demo_spatial_audio_linear, AudioFalloff.Linear(refDistance = 1.5f, maxDistance = 5f));

    val other: FalloffMode get() = if (this == Inverse) Linear else Inverse
}

/**
 * Pure geometry, framing and multi-touch drag mechanics for
 * [io.github.sceneview.demo.demos.SpatialAudioDemo].
 *
 * Kept engine-free so the framing, ray-to-floor dragging, multi-finger cancellation and
 * rotated-camera dragging can be pinned on the JVM.
 */
internal object SpatialAudioStage {

    const val FLOOR_Y: Float = -0.18f
    const val EMITTER_Y: Float = 0.0f
    const val ORBIT_RADIUS: Float = 0.22f
    const val MAX_DRAG_RADIUS: Float = 0.30f
    const val QA_ORBIT_ANGLE_RAD: Float = 1.05f
    const val TAU: Float = 2f * PI.toFloat()

    /** Radius of the speaker at its widest, the collar. */
    const val SPEAKER_RADIUS: Float = 0.164f

    /** The camera's lens, in millimeters. */
    const val FOCAL_LENGTH_MM: Double = 37.0

    /**
     * What the camera looks at and turns around: the center of the floor, at the height of the
     * speaker's middle. Not the speaker — see [io.github.sceneview.demo.demos.SpatialAudioDemo].
     */
    val CAMERA_TARGET: Position = Position(0f, 0.04f, 0f)

    private const val CAMERA_AZIMUTH_DEGREES = 24f
    private const val CAMERA_ELEVATION_DEGREES = 22f
    private const val FRAMING_EXTENT_XZ = 0.66f
    private const val FRAMING_EXTENT_Y = 0.44f
    private const val FRAMING_FILL = 0.90f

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

    /** [radius] after [seconds] of orbit: closer to [ORBIT_RADIUS], without a jump. */
    fun easeToOrbit(radius: Float, seconds: Float): Float =
        ORBIT_RADIUS + (radius - ORBIT_RADIUS) * exp(-ORBIT_EASE_RATE * seconds)

    /** Position on the circular studio orbit for [angleRad]. */
    fun orbitPosition(angleRad: Float, radius: Float = ORBIT_RADIUS): Position =
        Position(
            x = cos(angleRad) * radius,
            y = EMITTER_Y,
            z = sin(angleRad) * radius,
        )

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
     * Angle and radius, around the center of the floor, of a speaker whose finger is over [under] —
     * never farther than [SpatialAudioStage.MAX_DRAG_RADIUS].
     */
    fun follow(under: Position?): Pair<Float, Float>? {
        val held = under?.plus(grip) ?: return null
        return atan2(held.z, held.x) to minOf(hypot(held.x, held.z), SpatialAudioStage.MAX_DRAG_RADIUS)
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
