package io.github.sceneview.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.romainguy.kotlin.math.length
import io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator
import io.github.sceneview.gesture.CameraGestureDetector.DefaultCameraManipulator
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import kotlin.math.cos
import kotlin.math.sin

/**
 * Orbits the camera around [target] while idle, and lets the user drive it from the pose on
 * screen at the first gesture. The object stays fixed, so lights and reflections hit the same
 * surfaces: the "camera moves" counterpart of [rememberPausableHeroYaw].
 *
 * Three seconds after the last gesture the idle orbit gets the camera back **on the pose it
 * shows**: the user's framing is kept as an offset from the authored one ([OrbitFramingOffset])
 * and the turntable carries on underneath it.
 */
class HeroOrbitCameraManipulator(
    private val yawProvider: () -> Float,
    private val radius: Float,
    private val yHeight: Float,
    private val target: Position,
    /** Lowest the user can drag the eye, in degrees from straight up. */
    private val maxPolarDegrees: Float = DEFAULT_MAX_ORBIT_POLAR_DEGREES,
    /** Monotonic clock, in nanoseconds. The JVM tests drive it by hand. */
    private val nanoTime: () -> Long = System::nanoTime,
    /**
     * The turntable behind [yawProvider], when the manipulator drives it itself: [update] advances
     * it towards [spinDegreesPerSecond] once per frame, and only while the idle orbit has the
     * camera. `null` leaves the yaw to [yawProvider].
     */
    private val spin: OrbitSpin? = null,
    /** Goal speed of [spin], read every frame; `0` pauses it where it stands. */
    private val spinDegreesPerSecond: () -> Float = { 0f },
    /**
     * Builds the manipulator the user drives, from the eye and pivot on screen. Injectable
     * because the stock one owns a native Filament `Manipulator`, which a JVM test cannot load.
     */
    private val userControlFactory: (eye: Position, pivot: Position) -> CameraManipulator = { eye, pivot ->
        DefaultCameraManipulator(eyePosition = eye, targetPosition = pivot)
    },
) : CameraManipulator {
    private var fallback: CameraManipulator? = null

    /** The pivot [fallback] was built around: the stock manipulator does not publish its own. */
    private var fallbackPivot: Position = target
    private var viewportW = 1
    private var viewportH = 1

    /** When the last gesture ended ([nanoTime]); `0L` during one, and before the first. */
    private var grabEndTimeNanos: Long = 0L

    /** The user's framing, carried by the idle orbit since the hand-back; `null` on the authored path. */
    private var carried: OrbitFramingOffset? = null

    fun isPaused(): Boolean = fallback != null

    private fun authoredEye(): Position {
        val rad = Math.toRadians(yawProvider().toDouble()).toFloat()
        return Position(
            x = sin(rad) * radius + target.x,
            y = target.y + yHeight,
            z = cos(rad) * radius + target.z,
        )
    }

    private fun authoredFraming(): OrbitFraming =
        authoredOrbitFraming(yawDegrees = yawProvider(), radius = radius, height = yHeight, target = target)

    /** The authored pose with the user's framing on top, `null` on the bare authored path. */
    private fun carriedFraming(): OrbitFraming? = carried?.let { authoredFraming().offsetBy(it, 1f) }

    private fun orbitTransform(): Transform {
        // The authored path keeps its own eye formula: a round trip through OrbitFraming's atan2
        // and sqrt would move every golden by a float's last bit.
        val framing = carriedFraming()
        return lookingAt(framing?.eye() ?: authoredEye(), framing?.pivot ?: target)
    }

    /** Hands the camera to the user on the pose on screen. */
    private fun ensureFallback() {
        if (fallback == null) {
            val framing = carriedFraming()
            fallbackPivot = framing?.pivot ?: target
            fallback = userControlFactory(framing?.eye() ?: authoredEye(), fallbackPivot)
                .also { it.setViewport(viewportW, viewportH) }
            carried = null
        }
        // A gesture is starting: the countdown must not run out during it.
        grabEndTimeNanos = 0L
    }

    /**
     * Past [RESUME_AFTER_NANOS] without a gesture, gives the camera back to the idle orbit on the
     * pose it shows: the next frame draws the same picture.
     */
    private fun settle() {
        val user = fallback ?: return
        if (grabEndTimeNanos == 0L || nanoTime() - grabEndTimeNanos <= RESUME_AFTER_NANOS) return
        val transform = userControlTransform(user)
        val eye = transform.position
        // A camera looks down its own -Z.
        val shown = orbitFramingOf(eye, lookPoint(eye, -transform.z.xyz, length(eye - fallbackPivot)))
        carried = orbitFramingOffset(shown, authoredFraming())
        fallback = null
        grabEndTimeNanos = 0L
    }

    /**
     * `true` during the countdown to the hand-back. The camera is still then, so an on-demand
     * render loop would park, and [settle], which only runs while it runs, would never give the
     * orbit the camera back.
     */
    override val isFrameActive: Boolean
        get() = fallback != null && grabEndTimeNanos != 0L

    override fun setViewport(width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        fallback?.setViewport(viewportW, viewportH)
    }

    override fun getTransform(): Transform {
        settle()
        return fallback?.let(::userControlTransform) ?: orbitTransform()
    }

    /**
     * What the user drives, kept off the poles: the stock manipulator does not clamp its polar
     * angle, and an eye dragged over the top makes `lookAt`'s world-up collapse and flips the
     * model upside down. Clamped around the pivot [user] was built on, which is not the authored
     * target once the orbit carries the user's framing.
     */
    private fun userControlTransform(user: CameraManipulator): Transform {
        val transform = user.getTransform()
        val eye = transform.position
        val clamped = clampOrbitEyePitch(eye, fallbackPivot, maxPolarDegrees = maxPolarDegrees)
        return if (clamped == eye) transform else lookingAt(clamped, fallbackPivot)
    }

    override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
        ensureFallback()
        fallback?.grabBegin(x, y, strafe)
    }

    override fun grabUpdate(x: Int, y: Int) {
        fallback?.grabUpdate(x, y)
    }

    override fun grabEnd() {
        fallback?.grabEnd()
        // The detector also sends this for a plain tap, which never began a grab: nothing to time.
        if (fallback != null) grabEndTimeNanos = nanoTime()
    }

    override fun scrollBegin(x: Int, y: Int, separation: Float) {
        ensureFallback()
        fallback?.scrollBegin(x, y, separation)
    }

    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        fallback?.scrollUpdate(x, y, prevSeparation, currSeparation)
    }

    override fun scrollEnd() {
        fallback?.scrollEnd()
        if (fallback != null) grabEndTimeNanos = nanoTime()
    }

    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
        ensureFallback()
        fallback?.doubleTapZoom(x, y, zoomIn)
        grabEndTimeNanos = nanoTime()
    }

    override fun update(deltaTime: Float) {
        fallback?.update(deltaTime)
        settle()
        // While the user holds the camera the turntable winds down out of sight, so the orbit
        // that gets it back starts from rest instead of lurching off at full speed.
        spin?.advance(deltaTime, if (fallback == null) spinDegreesPerSecond() else 0f)
    }

    private companion object {
        const val RESUME_AFTER_NANOS = 3_000_000_000L
    }
}

/**
 * A [HeroOrbitCameraManipulator] for `SceneView(cameraManipulator = …)`, turning once every
 * [durationMillis] while [trigger] is `true` and frozen at [staticYaw] in [DemoSettings.qaMode].
 *
 * The yaw belongs to an [OrbitSpin] that outlives the manipulator: pausing keeps the angle, the
 * speed eases in and out, and a rebuild carries both on. A new framing ([radius], [yHeight],
 * [target]) builds a new orbit on its authored pose, and [recenterGeneration] also starts the yaw
 * over; `SceneView` never sees that swap, the [ContinuousCameraManipulator] it is given eases into it.
 *
 * [DemoSettings.cameraDistance], set by the `camera_distance` launch extra or
 * `sceneview://demo/<id>?cameraDistance=<f>`, replaces [radius]: device QA has no pinch gesture.
 *
 * @param maxPolarDegrees Lowest the user can drag the eye, in degrees from straight up. A demo
 *   whose floor is close to [target] lowers it, so that a drag cannot go under the floor.
 * @param recenterGeneration [CameraRecenter.generation] of the screen's Recenter control.
 * @param requestRender Wakes an on-demand loop for the ease home, which `SceneView` cannot see
 *   start.
 */
@Composable
fun rememberHeroOrbitCameraManipulator(
    trigger: Boolean,
    radius: Float,
    yHeight: Float,
    recenterGeneration: Int,
    requestRender: () -> Unit,
    durationMillis: Int = 20_000,
    staticYaw: Float = 45f,
    target: Position = Position(0f, 0f, 0f),
    maxPolarDegrees: Float = DEFAULT_MAX_ORBIT_POLAR_DEGREES,
): CameraManipulator {
    val continuity = rememberContinuousCameraManipulator(pivot = target)
    // Recenter turns back to the opening angle too: on a paused turntable, nothing else would move.
    val spin = remember(recenterGeneration) { OrbitSpin() }
    val running = rememberUpdatedState(trigger)
    val turnMillis = rememberUpdatedState(durationMillis)
    val effectiveRadius = DemoSettings.cameraDistance ?: radius
    val orbit = remember(effectiveRadius, yHeight, target, maxPolarDegrees, recenterGeneration) {
        HeroOrbitCameraManipulator(
            yawProvider = { if (DemoSettings.qaMode) staticYaw else spin.yawDegrees },
            radius = effectiveRadius,
            yHeight = yHeight,
            target = target,
            maxPolarDegrees = maxPolarDegrees,
            spin = spin,
            spinDegreesPerSecond = {
                if (running.value && !DemoSettings.qaMode) OrbitSpin.degreesPerSecond(turnMillis.value) else 0f
            },
        )
    }
    val wake = rememberUpdatedState(requestRender)
    LaunchedEffect(recenterGeneration) {
        if (recenterGeneration != 0) wake.value()
    }
    return continuity.driving(orbit)
}
