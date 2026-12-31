package io.github.sceneview.demo

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.lookAt
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** A camera at [eye] looking at [target], world +Y up. */
internal fun lookingAt(eye: Position, target: Position): Transform = lookAt(eye, target, Float3(0f, 1f, 0f))

/**
 * A camera on an orbit: the point it pivots around, and the arm from that pivot to the eye in
 * spherical terms. [yawDegrees] swings around world +Y from +Z, [elevation] is in radians above
 * the horizon — the convention [HeroOrbitCameraManipulator]'s authored pose already uses.
 */
internal data class OrbitFraming(
    val pivot: Position,
    val yawDegrees: Float,
    val elevation: Float,
    val distance: Float,
) {
    fun eye(): Position {
        val yaw = Math.toRadians(yawDegrees.toDouble()).toFloat()
        val horizontal = cos(elevation) * distance
        return Position(
            x = pivot.x + sin(yaw) * horizontal,
            y = pivot.y + sin(elevation) * distance,
            z = pivot.z + cos(yaw) * horizontal,
        )
    }
}

/**
 * The idle orbit's own pose: an eye [radius] away horizontally and [height] above [target], at
 * [yawDegrees] — the authored framing every demo passes to the manipulator, restated as an
 * [OrbitFraming] so the user's offset can be applied to it.
 */
internal fun authoredOrbitFraming(
    yawDegrees: Float,
    radius: Float,
    height: Float,
    target: Position,
): OrbitFraming = OrbitFraming(
    pivot = target,
    yawDegrees = yawDegrees,
    elevation = atan2(height, radius),
    distance = sqrt(radius * radius + height * height),
)

/** The orbit an [eye] looking at [pivot] is on — the inverse of [OrbitFraming.eye]. */
internal fun orbitFramingOf(eye: Position, pivot: Position): OrbitFraming {
    val arm = eye - pivot
    return OrbitFraming(
        pivot = pivot,
        yawDegrees = Math.toDegrees(atan2(arm.x, arm.z).toDouble()).toFloat(),
        elevation = atan2(arm.y, arm.horizontalLength()),
        distance = length(arm),
    )
}

/**
 * The point a camera at [eye] looking along [forward] is pivoting around, [distance] away.
 *
 * The stock manipulator does not publish its pivot, only its transform. For a camera that was
 * orbited and zoomed the pivot is exactly this point; for one that was also panned it is the point
 * on the view ray at the same depth, which keeps the hand-back just as continuous.
 */
internal fun lookPoint(eye: Position, forward: Position, distance: Float): Position {
    val norm = length(forward)
    if (!norm.isFinite() || norm <= 1e-6f || !distance.isFinite()) return eye
    return eye + forward * (distance / norm)
}

/**
 * What the user changed, measured against the authored framing **at the instant of the
 * hand-back**. Stored as offsets rather than as a pose so the orbit keeps living underneath them:
 * the yaw goes on turning, a demo that re-fits its radius keeps the user's zoom *ratio*.
 */
internal data class OrbitFramingOffset(
    val pivot: Position,
    val yawDegrees: Float,
    val elevation: Float,
    val distanceScale: Float,
)

/** The offset that turns [authored] into [user]. The yaw takes the short way round. */
internal fun orbitFramingOffset(user: OrbitFraming, authored: OrbitFraming): OrbitFramingOffset =
    OrbitFramingOffset(
        pivot = user.pivot - authored.pivot,
        yawDegrees = wrapDegrees(user.yawDegrees - authored.yawDegrees),
        elevation = user.elevation - authored.elevation,
        distanceScale = if (authored.distance > 1e-6f && user.distance.isFinite()) {
            user.distance / authored.distance
        } else {
            1f
        },
    )

/**
 * [this] authored framing with the user's [offset] applied at [weight]: `1` is the pose the user
 * left, `0` the authored pose, and everything between travels **around** the subject — the blend
 * is spherical, so easing back never cuts through the model the way a straight line between two
 * eyes on opposite sides would.
 */
internal fun OrbitFraming.offsetBy(offset: OrbitFramingOffset, weight: Float): OrbitFraming {
    val w = weight.coerceIn(0f, 1f)
    return OrbitFraming(
        pivot = pivot + offset.pivot * w,
        yawDegrees = yawDegrees + offset.yawDegrees * w,
        // Shy of the poles, like the user-control clamp: straight up or down, `lookAt`'s fixed
        // world-up has no horizon left to hold on to and the picture rolls over.
        elevation = (elevation + offset.elevation * w).coerceIn(-MAX_ELEVATION, MAX_ELEVATION),
        distance = distance * (1f + (offset.distanceScale - 1f) * w),
    )
}

/** Folds an angle into `(-180, 180]`, so a blend over it turns the short way. */
internal fun wrapDegrees(degrees: Float): Float {
    if (!degrees.isFinite()) return 0f
    val folded = ((degrees % 360f) + 360f) % 360f
    return if (folded > 180f) folded - 360f else folded
}

/**
 * How much of an offset is left, [elapsedSeconds] into an ease that lasts [durationSeconds]: `1`
 * at the start, `0` at the end, smoothstep between — zero velocity at both ends, so the camera
 * neither lurches off nor thuds onto its new pose.
 */
internal fun resumeBlendWeight(elapsedSeconds: Float, durationSeconds: Float): Float {
    if (durationSeconds <= 0f || !elapsedSeconds.isFinite()) return 0f
    val t = (elapsedSeconds / durationSeconds).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

private val MAX_ELEVATION: Float = Math.toRadians(89.0).toFloat()

/** Default polar-angle floor (degrees from world +Y) used by [clampOrbitEyePitch]. */
internal const val DEFAULT_MIN_ORBIT_POLAR_DEGREES: Float = 1f

/** Default polar-angle ceiling (degrees from world +Y) used by [clampOrbitEyePitch]. */
internal const val DEFAULT_MAX_ORBIT_POLAR_DEGREES: Float = 179f

/**
 * [eye] with its polar angle around [target] (0° = straight above) kept inside
 * `[minPolarDegrees, maxPolarDegrees]`, at the same distance and azimuth. [eye] itself when it is
 * already inside, on [target], or not finite.
 *
 * Filament's orbit manipulator has no such clamp: an eye dragged onto the pole makes
 * `lookAt(eye, target, +Y)` degenerate and the model snaps upside down.
 */
internal fun clampOrbitEyePitch(
    eye: Position,
    target: Position,
    minPolarDegrees: Float = DEFAULT_MIN_ORBIT_POLAR_DEGREES,
    maxPolarDegrees: Float = DEFAULT_MAX_ORBIT_POLAR_DEGREES,
): Position {
    val arm = eye - target
    val radius = length(arm)
    if (!radius.isFinite() || radius <= 1e-6f) return eye
    val polar = acos((arm.y / radius).coerceIn(-1f, 1f))
    val clamped = polar.coerceIn(
        Math.toRadians(minPolarDegrees.toDouble()).toFloat(),
        Math.toRadians(maxPolarDegrees.toDouble()).toFloat(),
    )
    if (clamped == polar) return eye
    return target + arm.atHeight(radius * cos(clamped), horizontal = radius * sin(clamped))
}

/**
 * Lifts an orbit [eye] around [target] so it never sinks under [minY] — nor under
 * [minElevationDegrees] of elevation above the target — keeping its distance to the target and
 * its azimuth: it slides up the orbit sphere. An eye already above [minY] is
 * returned untouched; a sphere too small to reach [minY] puts the eye just under the pole.
 */
internal fun clampOrbitEyeHeight(
    eye: Position,
    target: Position,
    minY: Float,
    minElevationDegrees: Float = 0f,
): Position {
    if (!minY.isFinite()) return eye
    val arm = eye - target
    val radius = length(arm)
    if (!radius.isFinite() || radius <= 1e-6f) return eye
    // An angle as well as a height: at a fixed height, a far eye still grazes the floor.
    val angleFloor = target.y + radius * sin(Math.toRadians(minElevationDegrees.toDouble()).toFloat())
    val limit = if (minElevationDegrees > 0f && angleFloor > minY) angleFloor else minY
    if (eye.y >= limit) return eye
    val height = (limit - target.y).coerceIn(-radius, ORBIT_HEIGHT_POLE_FRACTION * radius)
    return target + arm.atHeight(height, horizontal = sqrt((radius * radius - height * height).coerceAtLeast(0f)))
}

private const val ORBIT_HEIGHT_POLE_FRACTION = 0.99f

private fun Position.horizontalLength(): Float = sqrt(x * x + z * z)

/** [this] arm's azimuth at another height and horizontal reach; +Z when it stands on the pole. */
private fun Position.atHeight(height: Float, horizontal: Float): Position {
    val reach = horizontalLength()
    return if (reach <= 1e-6f) Position(0f, height, horizontal)
    else Position(x / reach * horizontal, height, z / reach * horizontal)
}

/**
 * Absolute yaw distance, in degrees, between an orbit [eye] around [target] and
 * [referenceYawDegrees] (`0` = on +Z). `0` for an eye straight above or below, or not finite.
 */
internal fun orbitYawDeviationDegrees(
    eye: Position,
    target: Position,
    referenceYawDegrees: Float,
): Float {
    val arm = eye - target
    val horizontal = arm.horizontalLength()
    if (!horizontal.isFinite() || horizontal <= 1e-6f) return 0f
    val yawDegrees = Math.toDegrees(atan2(arm.x.toDouble(), arm.z.toDouble())).toFloat()
    return abs(wrapDegrees(yawDegrees - referenceYawDegrees))
}

/**
 * Opacity of captions laid on a flat wall, by how far the camera has turned from facing it
 * ([orbitYawDeviationDegrees]): seen from the side, foreshortening runs neighbours together.
 */
internal fun orbitLabelFadeAlpha(deviationDegrees: Float): Float {
    if (deviationDegrees <= LABEL_FADE_START_DEGREES) return 1f
    if (deviationDegrees >= LABEL_FADE_END_DEGREES) return 0f
    val t = (deviationDegrees - LABEL_FADE_START_DEGREES) / (LABEL_FADE_END_DEGREES - LABEL_FADE_START_DEGREES)
    return 1f - t * t * (3f - 2f * t)
}

private const val LABEL_FADE_START_DEGREES = 25f
private const val LABEL_FADE_END_DEGREES = 45f

internal const val FULL_TURN_DEGREES: Float = 360f

/**
 * The idle turntable's yaw, integrated by the camera's own frame clock with an eased angular
 * speed: the orbit accelerates in, coasts to a stop on pause and keeps its angle. It is advanced
 * from the manipulator's `update(deltaTime)`, so the yaw is the one of the frame that draws it; a
 * tween in its own coroutine is read a frame late.
 */
class OrbitSpin {
    /** Current yaw, in degrees, folded into `[0, 360)`. */
    var yawDegrees: Float = 0f
        private set

    /** Current angular speed, in degrees per second. */
    var degreesPerSecond: Float = 0f
        private set

    /**
     * Move on by [deltaSeconds], easing the speed towards [goalDegreesPerSecond] (`0` to pause).
     * A frame longer than [MAX_STEP_SECONDS] (a model upload, the app coming back) counts as that
     * much and no more: a bigger step is what [ContinuousCameraManipulator] takes for a cut.
     */
    fun advance(deltaSeconds: Float, goalDegreesPerSecond: Float) {
        if (!deltaSeconds.isFinite() || deltaSeconds <= 0f) return
        val dt = deltaSeconds.coerceAtMost(MAX_STEP_SECONDS)
        val goal = if (goalDegreesPerSecond.isFinite()) goalDegreesPerSecond else 0f
        val before = degreesPerSecond
        // Exact solution of "the speed closes a fixed share of its gap per unit of time", and its
        // exact integral: the pose depends on the clock, not on how the frames sliced it.
        val decay = exp(-dt / DEFAULT_SPIN_EASE_SECONDS)
        degreesPerSecond = goal + (before - goal) * decay
        val turned = yawDegrees + goal * dt + (before - goal) * DEFAULT_SPIN_EASE_SECONDS * (1f - decay)
        yawDegrees = fold(turned)
    }

    /** Back to [yawDegrees], at rest. Only for a camera nobody is looking through. */
    fun reset(yawDegrees: Float) {
        this.yawDegrees = fold(yawDegrees)
        degreesPerSecond = 0f
    }

    private fun fold(degrees: Float) = ((degrees % FULL_TURN_DEGREES) + FULL_TURN_DEGREES) % FULL_TURN_DEGREES

    companion object {
        /** Time constant of the speed ease: ~95 % of the way to the goal after three of these. */
        const val DEFAULT_SPIN_EASE_SECONDS: Float = 0.45f

        const val MAX_STEP_SECONDS: Float = 0.1f

        /** Angular speed of one full turn per [fullTurnMillis]. */
        fun degreesPerSecond(fullTurnMillis: Int): Float =
            if (fullTurnMillis > 0) FULL_TURN_DEGREES * 1_000f / fullTurnMillis else 0f
    }
}
