package io.github.sceneview.gesture

import dev.romainguy.kotlin.math.lookTowards
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure orbit state; angles are radians, with positive pitch above the horizon. */
internal data class CameraOrbitPose(
    val distance: Float,
    val pivot: Position,
    val yaw: Float,
    val pitch: Float,
)

internal fun clampOrbitPitch(pitch: Float, limit: OrbitPitchLimit, homePitch: Float? = null): Float {
    val degrees = (Math.PI / 180.0).toFloat()
    return pitch.coerceIn(
        minOf((if (limit == OrbitPitchLimit.AboveHorizon) 5f else -85f) * degrees, homePitch ?: Float.POSITIVE_INFINITY),
        maxOf(85f * degrees, homePitch ?: Float.NEGATIVE_INFINITY),
    )
}

private fun vectorLength(v: Position): Float = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)

/** Unit vector from the pivot to the eye. */
private fun orbitPoseBack(pose: CameraOrbitPose) = Position(
    sin(pose.yaw) * cos(pose.pitch), sin(pose.pitch), cos(pose.yaw) * cos(pose.pitch),
)

internal fun orbitPoseEye(pose: CameraOrbitPose): Position =
    pose.pivot + orbitPoseBack(pose) * pose.distance

/**
 * The camera transform of [pose]. The view direction comes from the angles, not from `pivot - eye`:
 * straight above a pivot away from the origin, that difference rounds to an exact vertical, which
 * has no upright image (NaN).
 */
internal fun orbitPoseTransform(pose: CameraOrbitPose): Transform = lookTowards(
    eye = orbitPoseEye(pose), forward = -orbitPoseBack(pose), up = Position(0f, 1f, 0f),
)

/**
 * The last float below a right angle. The next one is above it: its cosine is negative, which puts
 * the eye on the other side of the vertical axis and turns the image by 180 degrees.
 */
internal const val MAX_ORBIT_PITCH = 1.5707962f

/** Reconstruct the real pivot even when Filament reports a unit-length look-at target. */
internal fun orbitPoseFromLookAt(eye: Position, target: Position, distance: Float): CameraOrbitPose =
    orbitPoseFromBack(eye, eye - target, distance)

/** A path supplies the camera's +Z axis directly. A unit target can round to the eye far from zero. */
internal fun orbitPoseFromBack(eye: Position, back: Position, distance: Float): CameraOrbitPose {
    val direction = back / vectorLength(back)
    // Not asin(y): straight above the target y rounds to 1 and the offset from the axis is lost.
    val pitch = atan2(direction.y, sqrt(direction.x * direction.x + direction.z * direction.z))
    return CameraOrbitPose(
        distance, eye - direction * distance,
        atan2(direction.x, direction.z), pitch.coerceIn(-MAX_ORBIT_PITCH, MAX_ORBIT_PITCH),
    )
}

/** Recover native scroll along the viewing axis without interpreting lateral pan as zoom. */
internal fun nativeOrbitRadius(eye: Position, target: Position, previous: CameraOrbitPose?): Float {
    val offset = eye - target
    val measured = vectorLength(offset)
    if (previous == null || abs(measured - 1f) >= 1e-5f) return measured
    val direction = offset / measured
    val fromPivot = eye - previous.pivot
    return fromPivot.x * direction.x + fromPivot.y * direction.y + fromPivot.z * direction.z
}

/** Retain the native look-at in primitive buffers, including on motionless render frames. */
internal class NativeLookAtCache {
    private val eye = FloatArray(3)
    private val target = FloatArray(3)
    private val up = FloatArray(3)
    var hasSample = false
        private set

    fun update(newEye: FloatArray, newTarget: FloatArray, newUp: FloatArray): Boolean {
        if (hasSample && eye.contentEquals(newEye) && target.contentEquals(newTarget) &&
            up.contentEquals(newUp)) return false
        newEye.copyInto(eye)
        newTarget.copyInto(target)
        newUp.copyInto(up)
        hasSample = true
        return true
    }
}

internal fun shortestOrbitAngle(angle: Float): Float = atan2(sin(angle), cos(angle))

// Match the original 0.003 radians/px on a 1080-wide phone, upright or on its side: a model is
// framed by the shorter side of the view, so its surface follows the finger at any size. One scale
// for both axes keeps a diagonal a diagonal. Release velocities use the same reference pixels.
internal const val ORBIT_RADIANS_PER_PIXEL = 0.003f

internal fun orbitPixelScale(width: Int, height: Int): Float =
    minOf(width, height).let { if (it > 0) 1080f / it else 1f }

/** The pointer uses Filament's bottom-left origin. A rightward drag turns the eye left. */
internal fun orbitByDrag(
    pose: CameraOrbitPose, dx: Float, dy: Float, limit: OrbitPitchLimit, homePitch: Float,
): CameraOrbitPose = pose.copy(
    yaw = pose.yaw - dx * ORBIT_RADIANS_PER_PIXEL,
    pitch = clampOrbitPitch(pose.pitch - dy * ORBIT_RADIANS_PER_PIXEL, limit, homePitch),
)

/** Apply native pointer motion in the basis and scale of the visible camera. */
internal fun applyOrbitInput(
    pose: CameraOrbitPose,
    reference: CameraOrbitPose,
    moved: CameraOrbitPose,
    strafe: Boolean,
    limit: OrbitPitchLimit,
    homePitch: Float? = null,
): CameraOrbitPose {
    if (!strafe) return pose.copy(
        yaw = pose.yaw + shortestOrbitAngle(moved.yaw - reference.yaw),
        pitch = clampOrbitPitch(pose.pitch + (moved.pitch - reference.pitch), limit, homePitch),
    )
    fun right(p: CameraOrbitPose) = Position(cos(p.yaw), 0f, -sin(p.yaw))
    fun up(p: CameraOrbitPose) = Position(
        -sin(p.yaw) * sin(p.pitch), cos(p.pitch), -cos(p.yaw) * sin(p.pitch),
    )
    fun dot(a: Position, b: Position) = a.x * b.x + a.y * b.y + a.z * b.z
    val delta = orbitPoseEye(moved) - orbitPoseEye(reference)
    val referenceBack = (orbitPoseEye(reference) - reference.pivot) / reference.distance
    val visibleBack = (orbitPoseEye(pose) - pose.pivot) / pose.distance
    // Filament pans along vectors as long as the cosine of the elevation: take out the one of the
    // reference, put in the one on screen.
    val scale = pose.distance / reference.distance * (cos(pose.pitch) / cos(reference.pitch))
    val translation = (right(pose) * dot(delta, right(reference)) +
        up(pose) * dot(delta, up(reference)) + visibleBack * dot(delta, referenceBack)) * scale
    return pose.copy(pivot = pose.pivot + translation)
}

internal fun isNearCameraHome(
    pose: CameraOrbitPose, home: CameraOrbitPose, radius: Float?,
): Boolean {
    val scale = radius?.takeIf { it.isFinite() && it > 0f } ?: home.distance
    return abs(pose.distance - home.distance) <= 0.1f * home.distance &&
        vectorLength(pose.pivot - home.pivot) <= 0.1f * scale
}

internal fun isCameraHomeOrientation(pose: CameraOrbitPose, home: CameraOrbitPose): Boolean =
    abs(shortestOrbitAngle(pose.yaw - home.yaw)) <= HOME_ANGLE_TOLERANCE &&
        abs(pose.pitch - home.pitch) <= HOME_ANGLE_TOLERANCE

/** 3°, in radians: a finger that slipped has not left home, and the way back would not be seen. */
internal const val HOME_ANGLE_TOLERANCE = 0.0524f

/** A selected close-up remains distinct from home even when it falls within the home tolerance. */
internal class CameraDoubleTapState {
    private var closeUpSelected = false

    /** A manual pose change or a new home starts a fresh toggle. */
    fun reset() {
        closeUpSelected = false
    }

    fun target(
        pose: CameraOrbitPose,
        home: CameraOrbitPose,
        radius: Float?,
        policy: DoubleTapPolicy,
        zoomIn: Boolean,
        factor: Float,
        minFactor: Float,
        maxFactor: Float,
        hitTest: () -> Position?,
    ): CameraOrbitPose {
        if (policy == DoubleTapPolicy.ZoomByFactor) {
            reset()
            return pose.copy(distance = doubleTapZoomedDistance(
                pose.distance, home.distance, zoomIn, factor, minFactor, maxFactor,
            ))
        }
        if (!zoomIn) return pose
        // The spatial near-home test has no angular component. An orbit away still returns home.
        val selectCloseUp = !closeUpSelected && isNearCameraHome(pose, home, radius) &&
            isCameraHomeOrientation(pose, home)
        val target = if (!selectCloseUp) home else {
            val hit = hitTest()
            val r = radius?.takeIf { it.isFinite() && it > 0f } ?: 0f
            pose.copy(
                pivot = hit ?: pose.pivot,
                distance = if (hit == null) max(0.5f * home.distance, r)
                    else max(0.5f * pose.distance, 0.45f * r),
            )
        }
        val bounded = target.copy(distance = zoomedDistance(
            target.distance, 0f, home.distance * minFactor, home.distance * maxFactor,
        ))
        // Already as close as the close-up goes: a tap still has to do something.
        if (selectCloseUp && bounded == pose) return home
        closeUpSelected = selectCloseUp && bounded != home
        return bounded
    }
}

/** Invert x(t) by bisection, then evaluate y(t) for CubicBezier(0.22, 1, 0.36, 1). */
internal fun cameraToggleEasing(progress: Float): Float {
    if (!progress.isFinite() || progress <= 0f) return 0f
    if (progress >= 1f) return 1f
    fun cubic(t: Float, a: Float, b: Float): Float {
        val u = 1f - t
        return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
    }
    var low = 0f
    var high = 1f
    repeat(24) {
        val t = (low + high) * 0.5f
        if (cubic(t, 0.22f, 0.36f) < progress) low = t else high = t
    }
    val u = 1f - (low + high) * 0.5f
    return 1f - u * u * u
}

internal fun interpolateCameraPose(
    start: CameraOrbitPose, target: CameraOrbitPose, progress: Float,
): CameraOrbitPose {
    if (progress >= 1f) return target
    if (progress <= 0f) return start
    val t = cameraToggleEasing(progress)
    return CameraOrbitPose(
        exp(ln(start.distance) + (ln(target.distance) - ln(start.distance)) * t),
        start.pivot + (target.pivot - start.pivot) * t,
        start.yaw + shortestOrbitAngle(target.yaw - start.yaw) * t,
        start.pitch + (target.pitch - start.pitch) * t,
    )
}

/**
 * Only the default pinch coast changes; custom inertia and the opt-out stay intact. Compared by
 * identity on purpose: an explicit `Inertia()` asks for 0.35 s on the pinch too.
 */
internal fun pinchInertia(inertia: Inertia): Inertia =
    if (inertia === Inertia.Default) Inertia(timeConstantSeconds = 0.25f,
        velocityWindowSeconds = inertia.velocityWindowSeconds) else inertia

/** Coordinate the two detector dispatch orders without suppressing a later touch-down. */
internal class CameraTapDownState {
    private var doubleTapDownTime: Long? = null

    fun onDoubleTap(secondDownTime: Long) {
        doubleTapDownTime = secondDownTime
    }

    /** Whether this DOWN still needs to stop a previous animation. */
    fun onDown(downTime: Long): Boolean {
        val stop = doubleTapDownTime != downTime
        doubleTapDownTime = null
        return stop
    }
}
