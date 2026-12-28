package io.github.sceneview.gesture

import io.github.sceneview.CameraFit
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.ViewportCoordinates
import io.github.sceneview.camera.CinematicCameraManipulator
import android.animation.ValueAnimator
import android.os.Build
import android.util.Log
import android.content.res.Resources
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.google.android.filament.Camera
import com.google.android.filament.utils.Bookmark
import com.google.android.filament.utils.Float2
import com.google.android.filament.utils.Manipulator
import dev.romainguy.kotlin.math.length
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.node.CameraNode

/** The default manipulator's response to a double tap. */
enum class DoubleTapPolicy {
    /** Toggle between a close-up and the initial camera pose. */
    CloseUpAndHome,
    /** Divide or multiply the distance by the zoom factor, as in previous releases. */
    ZoomByFactor,
}

/** Allowed camera elevation while orbiting the pivot. */
enum class OrbitPitchLimit {
    /** Keep the camera between 5 and 85 degrees above the horizon. */
    AboveHorizon,
    /** Allow elevations from -85 to 85 degrees. */
    FreeOrbit,
}

/**
 * Pan fixed version of the mostly duplicated com.google.android.filament.utils.GestureDetector
 *
 * Responds to Android touch events and manages a camera manipulator.
 * Supports one-touch orbit, two-touch pan, and pinch-to-zoom.
 *
 * Copied from
 * filament-utils-android/src/main/java/com/google/android/filament/utils/GestureDetector.kt
 */
open class CameraGestureDetector(
    private val viewHeight: () -> Int,
    cameraManipulator: CameraManipulator?,
) {
    private var activeManipulator = cameraManipulator

    /**
     * A new default orbit owns its own grab coordinates and pinch history, even on the same
     * camera. A custom controller may just wrap the same orbit again on each recomposition.
     */
    var cameraManipulator: CameraManipulator?
        get() = activeManipulator
        set(next) {
            if (next === activeManipulator) return
            if (next == null || activeManipulator == null ||
                next is DefaultCameraManipulator && activeManipulator is DefaultCameraManipulator
            ) {
                handOver(next)
            } else {
                activeManipulator = next
            }
        }

    /** SceneView supplies this only when it clips; AR and standalone detectors keep their inputs. */
    internal var viewportCoordinates: () -> ViewportCoordinates? = { null }

    private fun touchPair(event: MotionEvent): TouchPair {
        if (event.pointerCount == 0) return TouchPair(Float2(0f), Float2(0f))
        val coordinates = viewportCoordinates()
        val height = coordinates?.surfaceHeight ?: viewHeight()
        val left = coordinates?.left ?: 0
        val bottom = coordinates?.bottom ?: 0
        fun point(index: Int) =
            Float2(event.getX(index) - left, height - event.getY(index) - bottom)
        val first = point(0)
        return TouchPair(first, if (event.pointerCount >= 2) point(1) else first)
    }

    /**
     * ## Deprecated: Use CameraGestureDetector.CameraManipulator
     *
     * Replace `manipulator = Manipulator.Builder().build()` with
     * `cameraManipulator = CameraGestureDetector.DefaultCameraManipulator(manipulator =
     * Manipulator.Builder().build())`
     */
    @Deprecated(
        "Use CameraGestureDetector.CameraManipulator",
        ReplaceWith("CameraGestureDetector(viewHeight, createDefaultCameraManipulator(manipulator))")
    )
    constructor(
        viewHeight: () -> Int,
        manipulator: Manipulator?
    ): this(
        viewHeight,
        createDefaultCameraManipulator(manipulator)
    )

    interface CameraManipulator {
        fun setViewport(width: Int, height: Int)

        /**
         * The camera transform for the frame being drawn, in the world: `SceneView` converts it for a
         * camera under another node.
         *
         * **Called exactly once per frame, and only from the render loop.** Implementations are
         * allowed to advance state from here — an ease, a settle counter, a "what did we last
         * show" record — so a second call in the same frame would double that integration and
         * produce a visible discontinuity. Nothing else in the library calls it; in particular the
         * render-on-demand gate decides from the value the loop already obtained, never by asking
         * again (see [io.github.sceneview.FrameRatePolicy]).
         */
        fun getTransform(): Transform
        fun grabBegin(x: Int, y: Int, strafe: Boolean)
        fun grabUpdate(x: Int, y: Int)
        fun grabEnd()
        fun scrollBegin(x: Int, y: Int, separation: Float)
        fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float)
        fun scrollEnd()
        fun update(deltaTime: Float)

        /**
         * A double-tap (or two-finger tap) requested a camera move at screen point [x], [y].
         * The default manipulator toggles close-up/home on double tap and ignores two-finger
         * taps, unless [DoubleTapPolicy.ZoomByFactor] is selected.
         *
         * Called by [CameraGestureDetector] when [CameraGestureDetector.isDoubleTapZoomEnabled] is
         * on. Coordinates are in Filament's convention — origin bottom-left, i.e. already
         * y-flipped from [android.view.MotionEvent] — the same ones [grabBegin] and [scrollBegin]
         * receive.
         *
         * The step is expected to be *animated*: implementations start the move here and advance
         * it from [update], which the render loop already calls once per frame. The default
         * implementation does nothing, so existing manipulators keep compiling and behaving
         * exactly as before.
         *
         * @param x      Tap x, in pixels, origin bottom-left.
         * @param y      Tap y, in pixels, origin bottom-left.
         * @param zoomIn `true` for a double-tap, `false` for a two-finger tap. The manipulator's
         *               policy determines whether to approach, return home, move away or ignore it.
         */
        fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {}

        /**
         * Return to this camera's home when [io.github.sceneview.SceneCameraState.recenter]
         * is called on the main thread. Return `true` if handled, even when already home.
         * The default does nothing and returns `false`.
         *
         * For a glide, start it here, advance it in [update] and keep [isFrameActive] true
         * until it ends. A drag or pinch already in progress should be able to interrupt it.
         */
        fun recenter(): Boolean = false

        /**
         * A finger touched the scene: stop any movement still coasting from the previous gesture
         * (see [io.github.sceneview.gesture.Inertia]) right where it is.
         *
         * Called by [CameraGestureDetector] on every touch-down, before the new gesture is even
         * recognised — the way a scrolling list stops under the finger. The default
         * implementation does nothing, so a manipulator without inertia needs no change.
         */
        fun stopInertia() {}

        /**
         * Whether this manipulator still owes frames even though the camera is **not moving right
         * now**. Default `false`.
         *
         * The pendant of [io.github.sceneview.node.Node.isFrameActive], and the one thing
         * [io.github.sceneview.FrameRatePolicy.OnDemand] cannot work out on its own. The render
         * loop already notices motion: it compares the transform it just obtained against the
         * previous frame's, which covers a fling, a pinch and any manipulator that keeps moving —
         * with no API change and no second [getTransform] call.
         *
         * What it cannot notice is a manipulator that is *waiting*. A turntable that hands the
         * camera back three seconds after the last gesture advances that countdown from [update],
         * which only runs while the loop runs; the camera is motionless for those three seconds,
         * so the scene settles, the loop parks, [update] stops being called and the turntable
         * never resumes. Returning `true` for as long as the manipulator intends to move again —
         * an ease in flight, a hand-back countdown, a scripted path between two waypoints — is
         * what keeps the loop alive across that gap.
         *
         * Return `false` once the camera is genuinely at rest and nothing is pending; returning
         * `true` unconditionally makes a scene never settle, which is the pre-1.0 behaviour and
         * costs exactly what [io.github.sceneview.FrameRatePolicy] exists to save.
         *
         * A wake-up that must happen after the loop has already parked — a resume driven by a
         * wall clock rather than by frames — cannot be expressed here, because nothing polls this
         * while parked. Use [io.github.sceneview.RenderInvalidator] for that.
         */
        val isFrameActive: Boolean get() = false
    }

    /**
     * The first onTouch event will make the first manipulator build. So you can change the camera
     * position before any user gesture.
     *
     * Clients notify the camera manipulator of various mouse or touch events, then periodically
     * call its getLookAt() method so that they can adjust their camera(s). Three modes are
     * supported: ORBIT, MAP, and FREE_FLIGHT. To construct a manipulator instance, the desired mode
     * is passed into the create method.
     *
     * @param manipulator        Underlying Filament [Manipulator]. The factory ctor below builds
     *                           a sensible default ORBIT-mode manipulator. In ORBIT mode it only
     *                           measures pointer moves: read the camera from [getTransform], not
     *                           from it, and move the camera through this class, not through it.
     *
     * With the built-in orbit a drag across the shorter side of the viewport turns the camera
     * 3.24 radians, about half a turn. A supplied Filament [Manipulator] keeps its own orbit speed.
     * The pinch follows the fingers: see [pinchZoomSensitivity].
     */
    open class DefaultCameraManipulator(
        protected val manipulator: Manipulator,
    ) : CameraManipulator {

        /**
         * How far a pinch zooms, as an exponent on the ratio of the finger separations. At `1`,
         * the default, the subject follows the fingers as a photo or a map does: fingers spread
         * by 1.4, camera 1.4 times closer, on every screen. `2` zooms twice as far in ratio
         * (spread by 1.4, 1.96 times closer), `0.5` half as far. A value that is not a positive
         * number counts as `1`.
         */
        var pinchZoomSensitivity: Float = DEFAULT_PINCH_ZOOM_SENSITIVITY

        /** Ignored since 4.85. Holds what the deprecated constructors were given. */
        @Deprecated("Ignored since 4.85: the pinch follows the fingers. Set pinchZoomSensitivity instead (1 follows the fingers).")
        protected var pinchZoomSpeed: Float = 1f / 60f
            private set

        /** Ignored since 4.85. Holds what the deprecated constructors were given. */
        @Deprecated("Ignored since 4.85: the pinch follows the ratio of the finger separations.")
        protected var pinchZoomDamping: Float = 0.7f
            private set

        /**
         * The `zoomSpeed` the wrapped [manipulator] was built with. Unused: the orbit pose applies
         * relative zoom directly in Kotlin.
         */
        @Deprecated("Relative Kotlin dolly no longer uses this value; set pinchZoomSensitivity instead.")
        protected var manipulatorZoomSpeed: Float = DEFAULT_ORBIT_ZOOM_SPEED
            private set

        /**
         * The constructor of 4.84 and earlier. Its three numbers are ignored: the pinch no longer
         * counts pixels, it follows the ratio of the finger separations.
         */
        @Deprecated(
            "pinchZoomSpeed, pinchZoomDamping and manipulatorZoomSpeed are ignored since 4.85: " +
                "the pinch follows the fingers. Remove them; to zoom faster or slower, set " +
                "pinchZoomSensitivity (1 follows the fingers, an old speed of 1f / 30f is 2f).",
            ReplaceWith("DefaultCameraManipulator(manipulator)"),
        )
        @Suppress("DEPRECATION")
        @JvmOverloads
        constructor(
            manipulator: Manipulator,
            pinchZoomSpeed: Float,
            pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
            manipulatorZoomSpeed: Float = DEFAULT_ORBIT_ZOOM_SPEED,
        ) : this(manipulator) {
            this.pinchZoomSpeed = pinchZoomSpeed
            this.pinchZoomDamping = pinchZoomDamping
            this.manipulatorZoomSpeed = manipulatorZoomSpeed
        }

        /**
         * Closest / furthest the pinch may take the camera, as multiples of the distance the
         * manipulator was *homed* at. Bounds-relative in practice, since the home distance is
         * whatever auto-fit or the demo's framing computed for the subject. The lower bound is
         * what stops `scroll` from punching the eye through the orbit pivot and inverting the
         * camera (#3403).
         */
        var minZoomDistanceFactor: Float = DEFAULT_MIN_ZOOM_DISTANCE_FACTOR

        /** @see minZoomDistanceFactor */
        var maxZoomDistanceFactor: Float = DEFAULT_MAX_ZOOM_DISTANCE_FACTOR

        /** Double-tap behavior; two-finger taps are ignored under [DoubleTapPolicy.CloseUpAndHome]. */
        var doubleTapPolicy: DoubleTapPolicy = DoubleTapPolicy.CloseUpAndHome
            set(value) {
                if (field != value) doubleTapState.reset()
                field = value
            }

        // A close-up can itself be inside the near-home tolerance. Remember the selection
        // until another camera input changes the pose, including when a tap interrupts its ease.
        private val doubleTapState = CameraDoubleTapState()

        /** Optional world-space hit test, using bottom-left viewport pixel coordinates. */
        var doubleTapHitTest: ((x: Int, y: Int) -> Position?)? = null

        /** Model bounding radius in world units, if known. Invalid values are treated as unknown. */
        var modelBoundingRadius: Float? = null

        /** Allowed orbit elevation; defaults to keeping the camera above the horizon. */
        var orbitPitchLimit: OrbitPitchLimit = OrbitPitchLimit.AboveHorizon
            set(value) {
                field = value
                orbitPose = orbitPose?.let { it.copy(pitch = clampOrbitPitch(it.pitch, value,
                    homePose?.pitch ?: it.pitch)) }
            }

        /** Whether double taps affect this camera. Disabling cancels a tap animation in flight. */
        var isDoubleTapZoomEnabled: Boolean = true
            set(value) {
                field = value
                if (!value && !isRecentering) cancelAnimation()
            }

        /** Distance ratio per tap under [DoubleTapPolicy.ZoomByFactor]; must be greater than 1. */
        var doubleTapZoomFactor: Float = DEFAULT_DOUBLE_TAP_ZOOM_FACTOR

        /**
         * Animation duration in seconds; 0 jumps immediately. Defaults to 0.45 for
         * [DoubleTapPolicy.CloseUpAndHome] and 0.3 for [DoubleTapPolicy.ZoomByFactor].
         * Setting this property overrides either policy's default.
         */
        var doubleTapZoomDurationSeconds: Float
            get() = durationOverride ?: if (doubleTapPolicy == DoubleTapPolicy.CloseUpAndHome)
                DEFAULT_CLOSE_UP_HOME_DURATION_SECONDS else DEFAULT_DOUBLE_TAP_ZOOM_DURATION_SECONDS
            set(value) { durationOverride = value }

        private var durationOverride: Float? = null

        /**
         * How orbit, pan and pinch-zoom coast once the finger lifts. [Inertia.Default] uses a
         * 0.35 s time constant for orbit/pan and 0.25 s for pinch. With the default, a flick keeps turning the camera at the finger's speed and slows down to a
         * stop; [Inertia.None]: the camera stops dead on release. A new touch always stops a
         * coast. Changing it mid-coast applies from the next frame.
         *
         * ```kotlin
         * rememberCameraManipulator(orbitRadius = 3f, inertia = Inertia.None)
         * ```
         */
        var inertia: Inertia = Inertia.Default
            set(value) {
                field = value
                grabInertia.inertia = value
                zoomInertia.inertia = pinchInertia(value)
            }

        /** Clock the release velocity is measured against, in nanoseconds. Injectable for tests. */
        internal var nanoTime: () -> Long = CameraTouchClock::nanoTime

        /** Orbit / pan pointer velocity, in pixels. */
        private val grabInertia = InertiaTracker(
            dimensions = 2,
            minSpeed = GRAB_INERTIA_STOP_PX_PER_SECOND,
            maxSpeed = GRAB_INERTIA_MAX_PX_PER_SECOND,
            minReleaseSpeed = GRAB_INERTIA_RELEASE_PX_PER_SECOND,
        )

        /** Pinch velocity, in [pinchZoomDelta] units (natural log of the distance ratio). */
        private val zoomInertia = InertiaTracker(
            dimensions = 1,
            inertia = pinchInertia(Inertia.Default),
            minSpeed = ZOOM_INERTIA_STOP_PER_SECOND,
            maxSpeed = ZOOM_INERTIA_MAX_PER_SECOND,
            minReleaseSpeed = ZOOM_INERTIA_RELEASE_PER_SECOND,
        )

        /** A user grab (orbit or pan) is open on the Filament manipulator. */
        private var grabbing = false

        /** The Filament grab is held open after release, fed by a coasting virtual pointer. */
        private var grabCoasting = false
        private var coastX = 0f
        private var coastY = 0f
        private var zoomCumulative = 0f
        private var zoomX = 0
        private var zoomY = 0
        private val coastStep = FloatArray(2)

        private fun nowSeconds(): Double = nanoTime() / 1_000_000_000.0

        /** `true` while an orbit, pan or zoom is still coasting after release. */
        val isCoasting: Boolean get() = grabCoasting || zoomInertia.isCoasting

        override val isFrameActive: Boolean
            get() = isCoasting || animationDuration > 0f

        private var moveListeners: List<() -> Unit> = emptyList()

        /** Calls [listener] on every input that moves the camera; returns the call that stops it. */
        internal fun addMoveListener(listener: () -> Unit): () -> Unit {
            moveListeners = moveListeners + listener
            return { moveListeners = moveListeners - listener }
        }

        /**
         * Runs one [input] and announces the move it made or started: nobody else sees a button
         * that calls the manipulator while the scene is at rest.
         */
        private inline fun announcing(input: () -> Unit) {
            val before = orbitPose ?: manipulator.transform
            input()
            if (isFrameActive || before != (orbitPose ?: manipulator.transform)) {
                moveListeners.forEach { it() }
            }
        }

        override fun stopInertia() {
            cancelAnimation()
            if (grabCoasting) {
                grabCoasting = false
                manipulator.grabEnd()
            }
            // A finger can still be down. Its release must not revive the previous fling.
            grabInertia.reset()
            zoomInertia.reset()
        }

        /**
         * The visible orbit, tracked in Kotlin because Filament will not tell us; `null` means
         * "not measured yet".
         *
         * `Manipulator.getLookAt` is only usable for this **before the first orbit drag**: the
         * moment `grabUpdate` runs, `OrbitManipulator::jumpToBookmark` re-plants `mTarget` exactly
         * one unit in front of the eye, so the reported eye→target distance is a constant `1` from
         * then on and says nothing about the orbit radius. Seed the pose before gestures, then let
         * Filament measure only relative pointer input.
         */
        private var orbitPose: CameraOrbitPose? = null
            set(value) {
                field = value
                orbitDistance = value?.distance ?: -1f
            }

        /** [orbitPose]'s radius, `-1` before it is measured. The demo app reads it by reflection. */
        private var orbitDistance: Float = -1f

        /** The pose double tap returns to; its distance is the reference for the zoom clamps. */
        private var homePose: CameraOrbitPose? = null
        private var inputHome: Bookmark? = null
        private var inputHomePose: CameraOrbitPose? = null
        private var grabX = 0
        private var grabY = 0
        private var grabStrafe = false
        private var useViewportOrbit = false
        private var viewportScale = 1f
        private var orbitScale = 0f

        /**
         * In-flight tap or recenter move, its destination and progress.
         * Advanced from [update] (the render loop already ticks that every frame), so the SDK
         * needs neither a coroutine nor a second frame callback for it. `animationDuration <= 0`
         * means "no animation running".
         */
        private var animationStartPose: CameraOrbitPose? = null
        private var animationTargetPose: CameraOrbitPose? = null
        // An explicit return has no tap policy. Toggling tap zoom must leave it alone.
        private var animationPolicy: DoubleTapPolicy? = null
        internal val isRecentering: Boolean get() = animationPolicy == null && animationDuration > 0f
        private var animationElapsed: Float = 0f
        private var animationDuration: Float = 0f
        private var renderedPose: CameraOrbitPose? = null
        private var renderedTransform: Transform? = null
        private val inputEye = FloatArray(3)
        private val inputTarget = FloatArray(3)
        private val inputUp = FloatArray(3)

        /**
         * `true` when the wrapped manipulator is an `ORBIT` one, i.e. when `scroll` means "dolly
         * towards the pivot". `MAP` scrolls the map extent and `FREE_FLIGHT` scrolls its move
         * speed; converting a *distance* into a scroll delta is meaningless for both.
         */
        private fun isOrbitMode(): Boolean =
            runCatching { manipulator.mode == Manipulator.Mode.ORBIT }.getOrDefault(false)

        /**
         * Reads the orbit pose, seeding it from the manipulator's own the first time (which is
         * only correct before any orbit drag — see [orbitPose]). `null` when there is no usable
         * orbit: another mode, or a look-at that cannot be measured.
         */
        private fun currentPose(): CameraOrbitPose? {
            if (!isOrbitMode()) return null
            syncNativePose()
            orbitPose?.let { return it }
            runCatching { manipulator.getLookAt(inputEye, inputTarget, inputUp) }
                .getOrElse { return null }
            val initial = measuredPose() ?: return null
            inputHome = manipulator.currentBookmark
            inputHomePose = initial
            orbitPose = initial
            homePose = initial
            cachedNativeLookAt.update(inputEye, inputTarget, inputUp)
            nativePose = initial
            return initial
        }

        private val cachedNativeLookAt = NativeLookAtCache()
        private var nativePose: CameraOrbitPose? = null

        /** The orbit in the input buffers, or `null` when its radius is not usable. */
        private fun measuredPose(): CameraOrbitPose? {
            val eye = Position(inputEye[0], inputEye[1], inputEye[2])
            val target = Position(inputTarget[0], inputTarget[1], inputTarget[2])
            // Native grabs report a unit target; lateral pan must preserve the orbit radius.
            val radius = nativeOrbitRadius(eye, target, nativePose)
            if (!radius.isFinite() || radius <= 0f) return null
            return orbitPoseFromLookAt(eye, target, radius)
        }

        private fun readNativePose(distance: Float): CameraOrbitPose {
            manipulator.getLookAt(inputEye, inputTarget, inputUp)
            return orbitPoseFromLookAt(Position(inputEye[0], inputEye[1], inputEye[2]),
                Position(inputTarget[0], inputTarget[1], inputTarget[2]), distance)
        }

        /** Filament's level pose: an orbit measured from there has a right angle of room both ways. */
        private val levelBookmark by lazy(LazyThreadSafetyMode.NONE) { manipulator.homeBookmark }

        /**
         * `false` when Filament orbits with two fingers too (`Manipulator.Builder.panning`). The
         * option has no getter and Filament 1.77.3 garbles it between Java and C++, so watch what
         * it does: when it cannot pan, both grabs end on the very same look-at.
         */
        private val isNativePanEnabled by lazy(LazyThreadSafetyMode.NONE) {
            fun lookAtAfterGrab(strafe: Boolean): List<Float> {
                manipulator.jumpToBookmark(levelBookmark)
                nativeGrab(0, 0, PROBE_GRAB_PX, PROBE_GRAB_PX, strafe)
                manipulator.getLookAt(inputEye, inputTarget, inputUp)
                return inputEye.asList() + inputTarget.asList()
            }
            lookAtAfterGrab(strafe = true) != lookAtAfterGrab(strafe = false)
        }

        /**
         * Where pans are measured: the initial pose, or a few degrees off the vertical when it
         * starts there. Filament scales a pan by the cosine of the elevation, so straight above
         * the target only rounding is left to measure.
         */
        private val panBookmark by lazy(LazyThreadSafetyMode.NONE) {
            fun canPanFrom(bookmark: Bookmark): Boolean {
                manipulator.jumpToBookmark(bookmark)
                return cos(readNativePose(1f).pitch) >= MIN_PAN_REFERENCE_COSINE
            }
            val home = checkNotNull(inputHome)
            var tilted = home
            var dy = 1
            // The orbit speed has no getter and may be negative: drag further and further, both
            // ways, until the camera has left the vertical.
            while (!canPanFrom(tilted) && dy <= MAX_PROBE_GRAB_PX) {
                manipulator.jumpToBookmark(home)
                nativeGrab(0, 0, 0, dy, strafe = false)
                tilted = manipulator.currentBookmark
                dy = if (dy > 0) -dy else -2 * dy
            }
            if (canPanFrom(tilted)) tilted else home
        }

        private fun nativeGrab(fromX: Int, fromY: Int, toX: Int, toY: Int, strafe: Boolean) {
            manipulator.grabBegin(fromX, fromY, strafe)
            manipulator.grabUpdate(toX, toY)
            manipulator.grabEnd()
        }

        private fun syncNativePose() {
            if (!cachedNativeLookAt.hasSample) return
            manipulator.getLookAt(inputEye, inputTarget, inputUp)
            if (!cachedNativeLookAt.update(inputEye, inputTarget, inputUp)) return
            stopInertia()
            val pose = measuredPose() ?: return
            doubleTapState.reset()
            orbitPose = pose
            nativePose = pose
        }

        /**
         * Makes the view on screen the new home: double tap comes back to it, and the zoom
         * bounds are measured from it. The camera does not move.
         */
        fun resetHome() {
            stopInertia()
            val pose = currentPose() ?: return
            doubleTapState.reset()
            homePose = pose
        }

        /** Return the whole orbit, even with tap zoom disabled or set to zoom by a factor. */
        override fun recenter(): Boolean {
            val pose = currentPose() ?: return false
            val home = homePose ?: return false
            if (isRecentering && animationTargetPose == home) return true
            announcing {
                stopInertia()
                doubleTapState.reset()
                if (pose != home) animateTo(pose, home, DEFAULT_CLOSE_UP_HOME_DURATION_SECONDS)
            }
            return true
        }

        /** Only the stage changes home. Native bookmarks still measure relative pointer input. */
        internal fun recenter(fit: CameraFit) {
            homePose = orbitPoseFromLookAt(fit.eye, fit.target, fit.distance)
            recenter()
        }

        /** Return to the suspended orbit without changing where a later recenter takes it. */
        internal fun resumeFromPath(shown: Transform): Boolean {
            val destination = currentPose() ?: return false
            // An upright orbit cannot reproduce roll or a vertical shot. Let the usual
            // transform blend keep the full orientation in those cases.
            if (abs(shown.x.y) > 1e-4f || shown.y.y <= 1e-4f) return false
            val eye = shown.position
            val radius = length(eye - destination.pivot).takeIf { it.isFinite() && it > 1e-5f }
                ?: destination.distance
            val start = orbitPoseFromBack(eye, shown.z.xyz, radius)
            stopInertia()
            orbitPose = start
            animateTo(start, destination, DEFAULT_CLOSE_UP_HOME_DURATION_SECONDS)
            return true
        }

        /** A staged orbit reports input even between a return request and its first frame. */
        internal var onGestureMove: (() -> Unit)? = null

        private fun gestureMoved() {
            if (isRecentering) cancelAnimation()
            onGestureMove?.invoke()
        }

        /**
         * Builds a sensible default ORBIT-mode manipulator.
         *
         * @param eyePosition    Camera's initial eye position in **world space** (optional).
         *                       Filament's `orbitHomePosition`; double tap returns to this initial pose
         *                       under [DoubleTapPolicy.CloseUpAndHome]. `null` keeps Filament's
         *                       `(0, 0, 1)`. See `rememberCameraManipulator` for how this
         *                       interacts with `autoCenterContent`.
         * @param targetPosition Point in world space the camera orbits around and initially
         *                       looks at (optional; defaults to the origin).
         */
        @JvmOverloads
        constructor(
            eyePosition: Position? = null,
            targetPosition: Position? = null,
        ) : this(
            Manipulator.Builder()
                .apply {
                    eyePosition?.let { orbitHomePosition(it) }
                    targetPosition?.let { targetPosition(it) }
                }
                .orbitSpeed(ORBIT_RADIANS_PER_PIXEL, ORBIT_RADIANS_PER_PIXEL)
                .zoomSpeed(DEFAULT_ORBIT_ZOOM_SPEED)
                .build(Manipulator.Mode.ORBIT),
        ) {
            useViewportOrbit = true
        }

        /**
         * The eye-and-target constructor of 4.84 and earlier. [pinchZoomSpeed] and
         * [pinchZoomDamping] are ignored.
         */
        @Deprecated(
            "pinchZoomSpeed and pinchZoomDamping are ignored since 4.85: the pinch follows the " +
                "fingers. Remove them; to zoom faster or slower, set pinchZoomSensitivity " +
                "(1 follows the fingers, an old speed of 1f / 30f is 2f).",
            ReplaceWith("DefaultCameraManipulator(eyePosition, targetPosition)"),
        )
        @Suppress("DEPRECATION")
        @JvmOverloads
        constructor(
            eyePosition: Position?,
            targetPosition: Position?,
            pinchZoomSpeed: Float,
            pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
        ) : this(eyePosition, targetPosition) {
            this.pinchZoomSpeed = pinchZoomSpeed
            this.pinchZoomDamping = pinchZoomDamping
        }

        /**
         * Builds a default ORBIT-mode manipulator whose camera starts [orbitRadius] metres from
         * [targetPosition], along [DEFAULT_ORBIT_DIRECTION] — see [orbitEyePosition].
         *
         * @param orbitRadius    Camera-to-target distance in metres. Must be `> 0`.
         * @param targetPosition Point in world space the camera orbits around and initially
         *                       looks at (optional; defaults to the origin).
         */
        @JvmOverloads
        constructor(
            orbitRadius: Float,
            targetPosition: Position? = null,
        ) : this(
            eyePosition = orbitEyePosition(orbitRadius, targetPosition ?: Position(0f)),
            targetPosition = targetPosition,
        )

        /**
         * The orbit-radius constructor of 4.84 and earlier. [pinchZoomSpeed] and
         * [pinchZoomDamping] are ignored.
         */
        @Deprecated(
            "pinchZoomSpeed and pinchZoomDamping are ignored since 4.85: the pinch follows the " +
                "fingers. Remove them; to zoom faster or slower, set pinchZoomSensitivity " +
                "(1 follows the fingers, an old speed of 1f / 30f is 2f).",
            ReplaceWith("DefaultCameraManipulator(orbitRadius, targetPosition)"),
        )
        @Suppress("DEPRECATION")
        @JvmOverloads
        constructor(
            orbitRadius: Float,
            targetPosition: Position?,
            pinchZoomSpeed: Float,
            pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
        ) : this(orbitRadius, targetPosition) {
            this.pinchZoomSpeed = pinchZoomSpeed
            this.pinchZoomDamping = pinchZoomDamping
        }

        override fun setViewport(width: Int, height: Int) {
            viewportScale = orbitPixelScale(width, height)
            manipulator.setViewport(width, height)
            // First chance to read a still-truthful pose, and it always runs before any gesture —
            // `getLookAt` stops reporting the orbit radius after the first drag (see
            // [orbitPose]), so the seed has to happen here rather than on the first pinch.
            currentPose()
        }

        override fun getTransform(): Transform {
            val pose = currentPose() ?: return manipulator.transform
            if (pose == renderedPose) renderedTransform?.let { return it }
            return orbitPoseTransform(pose).also {
                renderedPose = pose
                renderedTransform = it
            }
        }

        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            // The user's own gesture always wins over an animation still playing.
            stopInertia()
            // Last moment the pose is still readable — `grabUpdate` is what re-plants the target.
            val pose = currentPose()
            grabX = x
            grabY = y
            grabStrafe = strafe
            // Freeze the units through release. Pan and caller-built manipulators take real pixels.
            orbitScale = if (useViewportOrbit && !strafe && pose != null) viewportScale else 0f
            if (pose == null) manipulator.grabBegin(x, y, strafe)
            grabbing = true
            coastX = x.toFloat()
            coastY = y.toFloat()
            // No sample here: the first grabUpdate catches up from the edge of the touch slop in the
            // same instant, a position and not a speed (as for a pinch).
        }

        override fun grabUpdate(x: Int, y: Int) = announcing {
            if (x != grabX || y != grabY) gestureMoved()
            applyGrab(x, y)
            if (grabbing) {
                coastX = x.toFloat()
                coastY = y.toFloat()
                val scale = if (orbitScale > 0f) orbitScale else 1f
                grabInertia.addSample(nowSeconds(), coastX * scale, coastY * scale)
            }
        }

        private fun turn(pose: CameraOrbitPose, dx: Float, dy: Float) {
            val next = orbitByDrag(pose, dx, dy, orbitPitchLimit, homePose?.pitch ?: pose.pitch)
            if (next != pose) doubleTapState.reset()
            orbitPose = next
        }

        private fun applyGrab(x: Int, y: Int) {
            val pose = currentPose()
            val referenceHome = inputHomePose
            val bookmark = inputHome
            if (pose == null || referenceHome == null || bookmark == null) {
                manipulator.grabUpdate(x, y)
                return
            }
            if (x == grabX && y == grabY) return
            if (orbitScale > 0f) {
                // We know the gain. No native probe, integer rounding or wrap at half a turn.
                turn(pose, (x - grabX) * orbitScale, (y - grabY) * orbitScale)
                grabX = x
                grabY = y
                return
            }
            // Filament's bookmarks are opaque: it cannot accept our animated pivot or pitch.
            // Use a short native grab to measure this pointer delta, then apply it in our current
            // camera basis. Every sample starts again from a pose where Filament can measure it:
            // a view from above starts at the native pole limit, where it cannot.
            fun measure(from: Bookmark): Pair<CameraOrbitPose, CameraOrbitPose> {
                manipulator.jumpToBookmark(from)
                val start = readNativePose(referenceHome.distance)
                nativeGrab(grabX, grabY, x, y, grabStrafe)
                return start to readNativePose(referenceHome.distance)
            }
            val pan = grabStrafe && isNativePanEnabled
            val (reference, moved) = measure(if (pan) panBookmark else levelBookmark)
            val next = applyOrbitInput(pose, reference, moved, pan, orbitPitchLimit, homePose?.pitch ?: pose.pitch)
            if (next != pose) doubleTapState.reset()
            orbitPose = next
            // Leave Filament next to the initial pose, wherever the measure started: a direct call
            // on the manipulator moves the camera from there.
            nativePose = measure(bookmark).second
            cachedNativeLookAt.update(inputEye, inputTarget, inputUp)
            grabX = x
            grabY = y
        }

        override fun grabEnd() {
            if (!grabbing) {
                // The detector ends every gesture with a grabEnd, a pinch or a tap included —
                // forward it as before, but it must not cut a coast that is not its own.
                if (!grabCoasting) manipulator.grabEnd()
                return
            }
            grabbing = false
            // Let `update` move a virtual pointer along the release velocity: orbit and pan
            // coast through the same input path as the finger (non-orbit native grabs stay open).
            grabCoasting = grabInertia.release(nowSeconds())
            if (!grabCoasting) manipulator.grabEnd()
        }

        private fun advanceGrabCoast(deltaTime: Float) {
            if (!grabCoasting) return
            val going = grabInertia.advance(deltaTime, coastStep)
            if (orbitScale > 0f) {
                orbitPose?.let { turn(it, coastStep[0], coastStep[1]) }
            } else {
                coastX += coastStep[0]
                coastY += coastStep[1]
                applyGrab(coastX.roundToInt(), coastY.roundToInt())
            }
            if (!going) {
                grabCoasting = false
                manipulator.grabEnd()
            }
        }

        private fun advanceZoomCoast(deltaTime: Float) {
            if (!zoomInertia.isCoasting) return
            zoomInertia.advance(deltaTime, coastStep)
            // A coast that runs into the zoom limit stops there instead of pressing on it.
            if (!applyZoomDelta(zoomX, zoomY, coastStep[0])) zoomInertia.stop()
        }

        override fun scrollBegin(x: Int, y: Int, separation: Float) {
            // A pinch takes over from a double-tap zoom still in flight.
            stopInertia()
            zoomCumulative = 0f
            zoomX = x
            zoomY = y
            // No inertia sample here: the speed of a pinch is measured between its moves. The first
            // scrollUpdate catches up from where the second finger landed, in the same instant as
            // this call — a position, which read as a speed would send the camera gliding.
            // Seed the tracked radius from the manipulator while its reported target is still the
            // orbit pivot (see [orbitPose]) — cheap, and a no-op once measured.
            currentPose()
        }

        override fun scrollUpdate(
            x: Int, y: Int, prevSeparation: Float, currSeparation: Float,
        ) = announcing {
            // The step lives in [pinchZoomDelta] so it can be unit-tested on the JVM (no Filament
            // Manipulator instance needed).
            val sensitivity = pinchZoomSensitivity.takeIf { it.isFinite() && it > 0f }
                ?: DEFAULT_PINCH_ZOOM_SENSITIVITY
            val zoomDelta = if (prevSeparation > 0f && currSeparation > 0f) {
                pinchZoomDelta(prevSeparation, currSeparation, sensitivity)
            } else {
                // No ratio in a separation of 0: a zoom button written before 4.85 passed pixels,
                // `scrollUpdate(0, 0, 0f, 100f)`. It keeps the step it had.
                Log.w(
                    "SceneView",
                    "scrollUpdate($prevSeparation, $currSeparation) is read as pixels, as before " +
                        "4.85: a pinch is the ratio of two separations above 0. Write " +
                        "scrollUpdate(x, y, 100f, 150f) to come 1.5 times closer.",
                )
                pixelPinchZoomDelta(prevSeparation, currSeparation)
            }
            if (zoomDelta != 0f) gestureMoved()
            zoomCumulative += zoomDelta
            zoomInertia.addSample(nowSeconds(), zoomCumulative)
            zoomX = x
            zoomY = y
            applyZoomDelta(x, y, zoomDelta)
        }

        /**
         * Dollies by [zoomDelta] ([pinchZoomDelta] units) — the pinch and its coast share it.
         * Returns `false` when the zoom limit left nothing to move.
         */
        private fun applyZoomDelta(x: Int, y: Int, zoomDelta: Float): Boolean {
            val pose = currentPose()
            if (pose == null) {
                // Either no usable pose to scale against, or a mode where "distance" is not what
                // scroll means: `MapManipulator` scrolls the map extent and `FreeFlightManipulator`
                // scrolls its move *speed*, neither of which is a dolly. Hand those Filament's own
                // step rather than a dolly conversion that does not apply to them.
                manipulator.scroll(x, y, zoomDelta)
                return true
            }
            val home = (homePose ?: pose).distance
            // Relative dolly: the same pinch covers the same *fraction* of the distance whatever
            // the subject's scale, and the clamp keeps the eye off (and never past) the pivot.
            val next = zoomedDistance(
                distance = pose.distance,
                zoomDelta = zoomDelta,
                minDistance = home * minZoomDistanceFactor,
                maxDistance = home * maxZoomDistanceFactor,
            )
            if (next == pose.distance) return false
            doubleTapState.reset()
            orbitPose = pose.copy(distance = next)
            return true
        }

        override fun scrollEnd() {
            zoomInertia.release(nowSeconds())
        }

        /** Animate the configured tap policy, optionally focusing the close-up on a hit point. */
        override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) =
            announcing { startDoubleTapZoom(x, y, zoomIn) }

        private fun startDoubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
            if (!isDoubleTapZoomEnabled) return
            // Non-orbit modes (MAP scrolls an extent, FREE_FLIGHT a move speed): a
            // camera-to-target distance is not what their scroll means, so there is nothing
            // meaningful to animate. Leave them alone rather than invent a step.
            val pose = currentPose() ?: return
            val homeTarget = homePose ?: return
            if (!zoomIn && doubleTapPolicy == DoubleTapPolicy.CloseUpAndHome) return
            val targetPose = doubleTapState.target(
                pose, homeTarget, modelBoundingRadius, doubleTapPolicy, zoomIn,
                doubleTapZoomFactor, minZoomDistanceFactor, maxZoomDistanceFactor,
            ) { doubleTapHitTest?.invoke(x, y) }
            if (targetPose == pose) return
            stopInertia()
            animateTo(pose, targetPose, doubleTapZoomDurationSeconds, doubleTapPolicy)
        }

        private fun animateTo(
            pose: CameraOrbitPose,
            targetPose: CameraOrbitPose,
            duration: Float,
            policy: DoubleTapPolicy? = null,
        ) {
            animationPolicy = policy
            animationStartPose = pose
            animationTargetPose = targetPose
            animationElapsed = 0f
            animationDuration = duration.takeIf { it.isFinite() && it > 0f && cameraAnimationsEnabled() } ?: 0f
            if (animationDuration <= 0f) orbitPose = targetPose
        }

        /** Stops the current move at the pose on screen. */
        private fun cancelAnimation() {
            animationDuration = 0f
        }

        override fun update(deltaTime: Float) {
            advanceAnimation(deltaTime)
            advanceGrabCoast(deltaTime)
            advanceZoomCoast(deltaTime)
            manipulator.update(deltaTime)
        }

        /**
         * Advances a tap or recenter move by one frame. No-op — and no allocation, no JNI
         * call — when nothing is animating, which is every frame outside a tap transition.
         */
        private fun advanceAnimation(deltaTime: Float) {
            if (animationDuration <= 0f) return
            if (!deltaTime.isFinite() || deltaTime < 0f) return
            animationElapsed += deltaTime
            val progress = (animationElapsed / animationDuration).coerceIn(0f, 1f)
            val start = animationStartPose ?: return
            val target = animationTargetPose ?: return
            orbitPose = if (animationPolicy != DoubleTapPolicy.ZoomByFactor) {
                interpolateCameraPose(start, target, progress)
            } else {
                orbitPose?.copy(distance = if (progress >= 1f) target.distance
                    else animatedZoomDistance(start.distance, target.distance, progress))
            }
            if (progress >= 1f) cancelAnimation()
        }

        companion object {
            /**
             * Default [pinchZoomSensitivity]: `1`, the subject follows the fingers. Spreading
             * them by 1.4 brings the camera 1.4 times closer, whatever the screen's density and
             * the rate of its touch events (see [pinchZoomDelta]). The pinch has been a *ratio* of
             * the camera-to-target distance since #3426 (see [zoomedDistance]); since 4.85 it is
             * a ratio of the finger separations as well.
             */
            const val DEFAULT_PINCH_ZOOM_SENSITIVITY: Float = 1f

            /** The gain per damped pixel of 4.84 and earlier. Ignored since 4.85. */
            @Deprecated("Ignored since 4.85: the pinch follows the fingers. See pinchZoomSensitivity.")
            const val DEFAULT_PINCH_ZOOM_SPEED: Float = 1f / 60f

            /**
             * The `zoomSpeed` the convenience constructors configure on the Filament
             * [Manipulator]. Relative orbit zoom is applied in Kotlin; this remains the native
             * scroll unit for other modes and for subclasses using [manipulatorZoomSpeed].
             */
            const val DEFAULT_ORBIT_ZOOM_SPEED: Float = 0.05f

            /**
             * Closest the pinch may take the camera, as a fraction of the distance it was homed
             * at. `0.20` lets the user get comfortably inside a subject's silhouette while keeping
             * the eye well clear of the orbit pivot — crossing it is what inverts the camera
             * (#3403).
             */
            const val DEFAULT_MIN_ZOOM_DISTANCE_FACTOR: Float = 0.20f

            /** Furthest the pinch may take the camera, as a multiple of the homed distance. */
            const val DEFAULT_MAX_ZOOM_DISTANCE_FACTOR: Float = 6f

            /**
             * Default distance ratio one double-tap covers — `2`, i.e. a double-tap halves the
             * camera-to-target distance and a two-finger tap doubles it back. The step every map
             * and photo viewer uses, and small enough that two taps in a row stay legible.
             */
            const val DEFAULT_DOUBLE_TAP_ZOOM_FACTOR: Float = 2f

            /**
             * Legacy factor-policy animation duration in seconds.
             */
            const val DEFAULT_DOUBLE_TAP_ZOOM_DURATION_SECONDS: Float = 0.3f

            /** Default close-up/home animation duration in seconds. */
            const val DEFAULT_CLOSE_UP_HOME_DURATION_SECONDS: Float = 0.45f

            /**
             * Ignored since 4.85, like `pinchZoomDamping`: it damped a step in pixels, and the
             * pinch is now a ratio of finger separations. Kept so existing code compiles.
             */
            @Deprecated("Ignored since 4.85: the pinch follows the ratio of the finger separations.")
            const val DEFAULT_PINCH_ZOOM_DAMPING: Float = 0.7f

            /** Pointer move, in pixels, that tells a native pan from a native orbit. */
            private const val PROBE_GRAB_PX = 64

            /** Longest drag tried to leave the vertical: enough at a 200th of the default speed. */
            private const val MAX_PROBE_GRAB_PX = 1 shl 13

            /** Pans are measured at least this far off the vertical (0.1: about 6 degrees). */
            private const val MIN_PAN_REFERENCE_COSINE = 0.1f

            /** Slowest orbit / pan release that coasts, in pixels per second (≈ a list fling). */
            internal const val GRAB_INERTIA_RELEASE_PX_PER_SECOND: Float = 150f

            /** Orbit / pan coast ends under this pointer speed, in pixels per second. */
            internal const val GRAB_INERTIA_STOP_PX_PER_SECOND: Float = 8f

            /** Fastest an orbit / pan may coast, so a frantic flick cannot blur the camera. */
            internal const val GRAB_INERTIA_MAX_PX_PER_SECOND: Float = 5000f

            /** Slowest pinch release that coasts, in ln(distance ratio) per second. */
            internal const val ZOOM_INERTIA_RELEASE_PER_SECOND: Float = 0.4f

            /** Pinch coast ends under this speed, in ln(distance ratio) per second. */
            internal const val ZOOM_INERTIA_STOP_PER_SECOND: Float = 0.02f

            /** Fastest a pinch may coast: at most ~2.9× the distance over a whole coast. */
            internal const val ZOOM_INERTIA_MAX_PER_SECOND: Float = 3f
        }
    }

    /** The camera gesture under way: an orbit takes one finger, a pan or a zoom two. */
    private enum class Gesture { NONE, ORBIT, PAN, ZOOM }

    /** The first two pointers of a [MotionEvent]; a single pointer counts as both. */
    private class TouchPair(private val pt0: Float2, private val pt1: Float2) {
        val separation get() = distance(pt0, pt1)
        val spread get() = Float2(pt1.x - pt0.x, pt1.y - pt0.y)
        val midpoint get() = mix(pt0, pt1, 0.5f)
        val x: Int get() = midpoint.x.toInt()
        val y: Int get() = midpoint.y.toInt()
    }

    private var currentGesture = Gesture.NONE

    /**
     * The fingers of the last gesture of this stream, one bit per pointer id; `0` when it has had
     * none. Counting them is not enough: the app may have kept the events in which one took the
     * place of another.
     */
    private var gestureFingers = 0

    /** Whether the fingers are orbiting, panning or zooming the camera now. */
    internal val isGestureUnderWay: Boolean
        get() = currentGesture != Gesture.NONE && cameraManipulator != null

    private var previousSeparation = 0f

    /**
     * Where [landingFingers] came to be the ones on the screen. A gesture is measured from there,
     * not from where it was recognized: what the fingers did meanwhile would be lost.
     */
    private var landing: TouchPair? = null
    private var landingFingers = 0
    private var landingTimeMs = 0L
    private var pinchTimeMs = 0L

    /**
     * How far, in pixels, the two-finger midpoint or the inter-finger separation may drift and
     * still count as a tap. Past it the stream is a PAN or a ZOOM: one value for both, so the tap
     * and the drag gestures can never both claim the same movement.
     */
    private val kTwoFingerSlop = 10f

    /**
     * How long, in milliseconds, two fingers may rest before lifting and still count as a tap.
     * [ViewConfiguration.getDoubleTapTimeout] is the platform's own answer to exactly this
     * question (300 ms), so the two-finger tap and the double-tap share one timing budget.
     */
    private val kTwoFingerTapTimeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong()

    var isPanEnabled: Boolean = true

    /**
     * How far, in pixels, one finger must travel before its stream becomes an orbit (#3641).
     *
     * A real fingertip reports several moves during a plain tap: an orbit that began with them
     * would cancel the double-tap zoom, and any idle animation that ends when the user grabs the
     * camera. Measured from where the finger landed; the camera follows what goes past it.
     *
     * Defaults to the platform's 8 dp touch slop — the very distance under which
     * [android.view.GestureDetector] still calls a touch a tap, so a tap and an orbit can never
     * both claim the same finger. `SceneView` overrides it with the device's own
     * [ViewConfiguration.getScaledTouchSlop]. With `0f` the first move begins an orbit.
     */
    var orbitTouchSlop: Float = defaultOrbitTouchSlop()

    /**
     * Forward camera taps, enabled by default. The default manipulator toggles close-up/home
     * on double tap and ignores two-finger taps; its legacy policy zooms by a factor.
     *
     * When on, [onDoubleTap] and the two-finger tap recognised below are forwarded to
     * [CameraManipulator.doubleTapZoom]. Consumer `onDoubleTap` callbacks are untouched either
     * way: they come from the separate [GestureDetector] and both run.
     */
    var isDoubleTapZoomEnabled: Boolean = true

    /**
     * A confirmed double-tap landed on the scene: request the camera policy’s animated move.
     *
     * Called by `SceneView` from the [GestureDetector] that already owns double-tap recognition,
     * so the camera and the consumer's own `onDoubleTap` see the same event and neither steals it
     * from the other. Not called when the touch was absorbed by an editable node — that node owns
     * the gesture.
     */
    fun onDoubleTap(event: MotionEvent) {
        if (!isDoubleTapZoomEnabled) return
        twoFingerTapDown = null
        // The tap's DOWN may reach this detector after its double tap: close what an earlier stream
        // left open now, so that DOWN finds nothing to stop and the zoom requested here survives.
        abandonGesture()
        stopInertia()
        tapDownState.onDoubleTap(event.downTime)
        val touch = touchPair(event)
        requestZoom(touch.x, touch.y, zoomIn = true)
    }

    /**
     * Asks the manipulator to zoom, tolerating a manipulator that predates the gesture.
     *
     * [CameraManipulator.doubleTapZoom] has a default implementation, so every Kotlin manipulator
     * — including one compiled against 4.35 — already answers it. A **Java** class implementing
     * the interface before 4.36 does not: Kotlin emits the default into a `DefaultImpls` bridge on
     * the implementor's side, which such a class never got, so the call would land on an abstract
     * method. Major version 4 is frozen, so that must not become a crash for a consumer who only
     * upgraded the SDK. Swallowing it here means the worst case is "double-tap does nothing",
     * which is exactly the 4.35 behaviour they already had.
     */
    private fun requestZoom(x: Int, y: Int, zoomIn: Boolean) {
        val manipulator = cameraManipulator ?: return
        runCatching { manipulator.doubleTapZoom(x, y, zoomIn) }
    }

    // ── Two-finger tap (zoom out) ────────────────────────────────────────────────────────────────
    //
    // Android's `GestureDetector` has no two-finger tap, but this class already tracks everything
    // needed to recognise one for free: a second pointer going down while no camera gesture has
    // started, both fingers lifting within the double-tap window, and the midpoint never
    // travelling past the pan slop. An aborted pinch fails all three — it either promotes itself
    // to ZOOM/PAN, or moves further than the slop — so it cannot be mistaken for a tap.
    private val tapDownState = CameraTapDownState()

    /** Where the two fingers of a possible tap went down; `null` when the stream cannot be one. */
    private var twoFingerTapDown: TouchPair? = null
    private var twoFingerTapDownTimeMs = 0L

    fun onTouchEvent(event: MotionEvent) = CameraTouchClock.during(event) { handleTouchEvent(event) }

    private fun handleTouchEvent(event: MotionEvent) {
        val touch = touchPair(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                twoFingerTapDown = null
                // A DOWN always starts a new gesture. The previous stream may never have ended
                // here: the app consumed its UP, a node took it, a parent stole it without a
                // CANCEL. Updating that old grab from this finger would throw the camera by the
                // distance between the two touches.
                val abandoned = abandonGesture()
                gestureFingers = 0
                land(event, touch)
                // An app that feeds both detectors itself may report a double tap before this
                // second DOWN. Stop the previous move, without cancelling the move just requested
                // by that same DOWN. The double-tap path already stopped the previous animation.
                if (tapDownState.onDown(event.downTime) || abandoned) stopInertia()
            }

            // A gesture is made by the fingers it began with. Carried on by others, or by one put back
            // elsewhere, it would throw the camera by the distance between the two places.
            MotionEvent.ACTION_POINTER_DOWN -> {
                beginTwoFingerTap(event, touch)
                abandonGesture()
                stopInertia()
                land(event, touch)
            }

            MotionEvent.ACTION_MOVE -> {

                // A tap that travels is not a tap. Checked before the gesture logic below so a
                // stream promoted to PAN/ZOOM on this very event is already disqualified.
                invalidateTwoFingerTapIfMoved(touch)

                // UPDATE THE GESTURE UNDER WAY, OR END IT WHEN ITS FINGERS ARE NO LONGER THE SAME

                if (isPanAfterAll(event, touch)) {
                    // As if it had never been a pinch: its zoom is undone, and leaves no coast.
                    cameraManipulator?.scrollUpdate(
                        touch.x, touch.y, previousSeparation, checkNotNull(landing).separation,
                    )
                    abandonGesture()
                    stopInertia()
                }
                if (currentGesture != Gesture.NONE) {
                    when {
                        fingersOf(event) != gestureFingers -> endGesture()
                        currentGesture == Gesture.ZOOM -> {
                            cameraManipulator?.scrollUpdate(
                                touch.x, touch.y, previousSeparation, touch.separation,
                            )
                            previousSeparation = touch.separation
                        }
                        else -> cameraManipulator?.grabUpdate(touch.x, touch.y)
                    }
                    return
                }

                // DETECT NEW GESTURE

                // A finger lifted, or the app kept the event in which they changed.
                if (fingersOf(event) != landingFingers) land(event, touch)
                detectGesture(event, checkNotNull(landing), touch)
                if (currentGesture != Gesture.NONE) gestureFingers = fingersOf(event)
            }

            // The gesture under way ends with the next move or the last finger, not here: a camera
            // that coasts would slide under the finger still resting on the screen.
            MotionEvent.ACTION_POINTER_UP -> {
                endTwoFingerTap(event)
            }

            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                twoFingerTapDown = null
                endGesture()
                gestureFingers = 0
                forgetLanding()
                // A cancelled stream (a parent intercepted it) is not a release: nothing coasts.
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) stopInertia()
            }
        }
    }

    /** The app or a node kept a `DOWN`: the next move is not measured from the touch before it. */
    internal fun forgetLanding() {
        landingFingers = 0
    }

    private fun land(event: MotionEvent, touch: TouchPair) {
        landing = touch
        landingFingers = fingersOf(event)
        landingTimeMs = event.eventTime
    }

    /**
     * Whether the pinch under way is a pan whose second finger set off late. Until that finger moves,
     * nothing tells one from a pinch around a resting thumb. Around a thumb, the fingers part twice as
     * fast as their midpoint travels; in a pan they go on together, and it soon travels further. Asked
     * only while the pinch is young: later, the camera would jump by all the fingers did since.
     */
    private fun isPanAfterAll(event: MotionEvent, touch: TouchPair): Boolean {
        if (currentGesture != Gesture.ZOOM || !isPanEnabled || fingersOf(event) != gestureFingers ||
            event.eventTime - pinchTimeMs > YOUNG_PINCH_MS
        ) return false
        val from = checkNotNull(landing)
        val travel = distance(from.midpoint, touch.midpoint)
        return travel > kTwoFingerSlop && travel > 1.5f * distance(from.spread, touch.spread)
    }

    private fun detectGesture(event: MotionEvent, from: TouchPair, touch: TouchPair) {
        val fingers = event.pointerCount
        // Two fingers never start together: too early, the late one makes a pinch of a pan.
        if (fingers > 2 || fingers == 2 && event.eventTime - landingTimeMs < PAIR_CONFIDENCE_MS) return
        val slop = if (fingers == 1) orbitTouchSlop else kTwoFingerSlop
        val travel = distance(from.midpoint, touch.midpoint)
        val stretch = if (from.separation > 0f) abs(touch.separation - from.separation) else 0f
        // A pan whose second finger stays a little behind stretches too, but travels further.
        if (fingers == 2 && stretch > slop && (stretch > travel || !isPanEnabled)) {
            cameraManipulator?.scrollBegin(touch.x, touch.y, from.separation)
            cameraManipulator?.scrollUpdate(touch.x, touch.y, from.separation, touch.separation)
            previousSeparation = touch.separation
            currentGesture = Gesture.ZOOM
            pinchTimeMs = event.eventTime
        } else if (travel > slop && (fingers == 1 || isPanEnabled)) {
            // From the edge of the slop: from the landing the camera would jump by the slop, from
            // the finger it would lose the way already done.
            val edge = mix(from.midpoint, touch.midpoint, slop / travel)
            cameraManipulator?.grabBegin(edge.x.toInt(), edge.y.toInt(), fingers == 2)
            cameraManipulator?.grabUpdate(touch.x, touch.y)
            currentGesture = if (fingers == 1) Gesture.ORBIT else Gesture.PAN
        }
    }

    private fun fingersOf(event: MotionEvent) =
        (0 until event.pointerCount).fold(0) { fingers, index -> fingers or (1 shl event.getPointerId(index)) }

    /**
     * Arms the two-finger tap on the second finger going down: exactly two fingers, nothing else
     * in flight. A third pointer, or a gesture before it, disqualifies the whole stream.
     */
    private fun beginTwoFingerTap(event: MotionEvent, touch: TouchPair) {
        val candidate = isDoubleTapZoomEnabled &&
                (cameraManipulator as? DefaultCameraManipulator)?.doubleTapPolicy !=
                    DoubleTapPolicy.CloseUpAndHome &&
                event.pointerCount == 2 &&
                gestureFingers == 0
        twoFingerTapDown = if (candidate) touch else null
        twoFingerTapDownTimeMs = event.eventTime
    }

    /** Disarms the two-finger tap once either finger has travelled past the tap slop. */
    private fun invalidateTwoFingerTapIfMoved(touch: TouchPair) {
        val down = twoFingerTapDown ?: return
        val drifted = distance(touch.midpoint, down.midpoint) > kTwoFingerSlop
        val pinched = abs(touch.separation - down.separation) > kTwoFingerSlop
        if (drifted || pinched) twoFingerTapDown = null
    }

    /**
     * Fires the zoom-out when the first of the two fingers lifts inside the tap window.
     *
     * `event.eventTime` rather than `System.currentTimeMillis()`: the event's own clock is what
     * the platform's tap timeouts are expressed in, and it does not drift with dispatch latency.
     */
    private fun endTwoFingerTap(event: MotionEvent) {
        val down = twoFingerTapDown ?: return
        twoFingerTapDown = null
        if (currentGesture == Gesture.NONE &&
            event.eventTime - twoFingerTapDownTimeMs <= kTwoFingerTapTimeoutMs
        ) requestZoom(down.x, down.y, zoomIn = false)
    }

    /**
     * Stops whatever the camera is still coasting from the previous gesture. Called on every
     * touch-down, one that lands on an editable node included.
     */
    fun stopInertia() {
        val manipulator = cameraManipulator ?: return
        // Same tolerance as [requestZoom]: a Java manipulator compiled before the default method
        // existed must not crash on it.
        runCatching { manipulator.stopInertia() }
    }

    /**
     * Closes the gesture under way before its stream ends, because its fingers changed or because
     * the stream never delivered its `UP` or `CANCEL`.
     * Returns whether the manipulator was holding a gesture: on a touch-down its end is not a
     * release, so the caller stops the coast it may have started. Without a gesture the
     * manipulator is told nothing: a plain `DOWN` stays silent.
     */
    private fun abandonGesture(): Boolean {
        if (currentGesture == Gesture.NONE) return false
        endGesture()
        return true
    }

    /**
     * End the gesture and any coast on the old manipulator. The next move establishes a fresh
     * starting point. Two cameras sharing one manipulator keep the gesture.
     */
    internal fun handOver(next: CameraManipulator?) {
        if (next === cameraManipulator) return
        // An app can have released it with the camera that it moved.
        runCatching { abandonGesture() }
        stopInertia()
        twoFingerTapDown = null
        forgetLanding()
        activeManipulator = next
    }

    private fun endGesture() {
        val ended = currentGesture
        currentGesture = Gesture.NONE
        // A pinch ends with scrollEnd — which is what starts its coast — then the grabEnd every
        // gesture has always received.
        if (ended == Gesture.ZOOM) cameraManipulator?.scrollEnd()
        cameraManipulator?.grabEnd()
    }

    companion object {
        /** The platform's default touch slop, in dp — `ViewConfiguration`'s own constant. */
        private const val PLATFORM_TOUCH_SLOP_DP = 8f

        /** How long two fingers are watched before they are a pan or a pinch: 3 moves at 120 Hz. */
        private const val PAIR_CONFIDENCE_MS = 24L

        /** How long a pinch may still turn out to be a pan: enough for a finger 60 ms late. */
        private const val YOUNG_PINCH_MS = 300L

        /**
         * The platform touch slop in pixels, without a `Context` — this class is built from a
         * surface callback that has none. `Resources.getSystem()` carries the display density,
         * which is all the 8 dp default needs; `SceneView` then substitutes the exact,
         * OEM-configurable [ViewConfiguration.getScaledTouchSlop].
         */
        private fun defaultOrbitTouchSlop(): Float =
            runCatching {
                PLATFORM_TOUCH_SLOP_DP * Resources.getSystem().displayMetrics.density
            }.getOrDefault(PLATFORM_TOUCH_SLOP_DP)

        fun createDefaultCameraManipulator(
            manipulator: Manipulator? = null,
        ): DefaultCameraManipulator? {
            if (manipulator == null) {
                return null
            }

            return DefaultCameraManipulator(manipulator)
        }
    }
}

/**
 * A [CameraGestureDetector.CameraManipulator] that maps pinch gestures to a **field-of-view
 * change** instead of a dolly translation. Useful for "cinematic zoom" demos where the camera
 * stays put and the world appears to come closer/farther — closer to the mental model of a
 * camera zoom lens than a physical dolly move.
 *
 * Wraps an inner manipulator (typically a [CameraGestureDetector.DefaultCameraManipulator])
 * which handles orbit/pan as usual. Pinch is intercepted: instead of forwarding the scroll
 * delta to the inner manipulator, this class adjusts the bound [CameraNode]'s vertical FOV
 * via [CameraNode.setProjection].
 *
 * @param inner          Underlying manipulator handling orbit/pan. Pinch events are NOT
 *                       forwarded — the FOV is mutated instead.
 * @param cameraNode     The camera whose FOV is mutated by pinch gestures, this one only: remember the
 *                       manipulator with `remember(cameraNode)`, as below. One kept for another camera
 *                       turns that one and still zooms the first, which may be destroyed.
 * @param fovRangeDegrees   Allowed FOV range. Pinch is clamped to stay inside.
 * @param pinchFovSpeed  Per-pixel FOV delta in degrees. Default `0.05` is a gentle response.
 *
 * Example:
 * ```kotlin
 * val cameraNode = rememberCameraNode(engine)
 * val manipulator = remember(cameraNode) {
 *     FovZoomCameraManipulator(
 *         inner = CameraGestureDetector.DefaultCameraManipulator(),
 *         cameraNode = cameraNode,
 *     )
 * }
 * SceneView(cameraNode = cameraNode, cameraManipulator = manipulator) { … }
 * ```
 */
class FovZoomCameraManipulator @JvmOverloads constructor(
    private val inner: CameraGestureDetector.CameraManipulator,
    private val cameraNode: CameraNode,
    private val fovRangeDegrees: ClosedFloatingPointRange<Float> = 10f..120f,
    private val pinchFovSpeed: Float = DEFAULT_PINCH_FOV_SPEED,
) : CameraGestureDetector.CameraManipulator {
    private var currentFov: Double = 60.0
    private var fovCumulative = 0f
    private var stopReturnOnPinch = false
    private val coastStep = FloatArray(1)
    private val fovInertia = InertiaTracker(
        dimensions = 1,
        inertia = pinchInertia(Inertia.Default),
        minSpeed = scaledZoomThreshold(
            CameraGestureDetector.DefaultCameraManipulator.ZOOM_INERTIA_STOP_PER_SECOND,
        ),
        maxSpeed = scaledZoomThreshold(
            CameraGestureDetector.DefaultCameraManipulator.ZOOM_INERTIA_MAX_PER_SECOND,
        ),
        minReleaseSpeed = scaledZoomThreshold(
            CameraGestureDetector.DefaultCameraManipulator.ZOOM_INERTIA_RELEASE_PER_SECOND,
        ),
    )

    /** Clock the release velocity is measured against, in nanoseconds. Injectable for tests. */
    internal var nanoTime: () -> Long = CameraTouchClock::nanoTime

    private fun nowSeconds(): Double = nanoTime() / 1_000_000_000.0

    private fun scaledZoomThreshold(threshold: Float): Float {
        val fovSpeed = pinchFovSpeed.takeIf { it.isFinite() && it > 0f } ?: DEFAULT_PINCH_FOV_SPEED
        // 60: the pixels-per-log-ratio gain the dolly thresholds were tuned with until 4.84.
        return threshold * fovSpeed * 60f
    }

    override fun setViewport(width: Int, height: Int) = inner.setViewport(width, height)
    override fun getTransform(): Transform = inner.getTransform()
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = inner.grabBegin(x, y, strafe)
    override fun grabUpdate(x: Int, y: Int) = inner.grabUpdate(x, y)
    override fun grabEnd() = inner.grabEnd()

    override fun scrollBegin(x: Int, y: Int, separation: Float) {
        stopInertia()
        fovCumulative = 0f
        // No sample here, as in DefaultCameraManipulator.scrollBegin: the first scrollUpdate is a
        // catch-up sent in the same instant, a position and not a speed.
        fovInertia.reset()
    }

    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        // The inner camera never sees this pinch. A button can start a return mid-gesture.
        if (stopReturnOnPinch && currSeparation != prevSeparation) stopInertia()
        // Pinch out (curr > prev) ⇒ user wants to zoom IN ⇒ smaller FOV.
        // Pure math is in [nextFov] for unit testability without a Filament Camera.
        val nextFov = nextFov(
            currentFov, prevSeparation, currSeparation, fovRangeDegrees, pinchFovSpeed,
        )
        fovCumulative += (nextFov - currentFov).toFloat()
        fovInertia.addSample(nowSeconds(), fovCumulative)
        applyFov(nextFov)
    }

    override fun scrollEnd() {
        fovInertia.release(nowSeconds())
    }

    override fun update(deltaTime: Float) {
        if (fovInertia.isCoasting) {
            fovInertia.advance(deltaTime, coastStep)
            val nextFov = (currentFov + coastStep[0]).coerceIn(
                fovRangeDegrees.start.toDouble(),
                fovRangeDegrees.endInclusive.toDouble(),
            )
            if (nextFov == currentFov) fovInertia.stop() else applyFov(nextFov)
        }
        inner.update(deltaTime)
    }

    private fun applyFov(fov: Double) {
        currentFov = fov
        cameraNode.setProjection(fovInDegrees = fov, direction = Camera.Fov.VERTICAL)
    }

    // Double-tap stays a dolly, handled by the inner manipulator: this class only re-maps the
    // *pinch* to a FOV change, and a double-tap that narrowed the lens instead of approaching the
    // subject would contradict the dolly the orbit/pan half of the camera still does.
    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) = inner.doubleTapZoom(x, y, zoomIn)

    /** Return the orbit while keeping the selected lens. Stop any ongoing lens coast. */
    override fun recenter(): Boolean {
        if (!inner.recenter()) return false
        fovInertia.reset()
        stopReturnOnPinch = true
        return true
    }

    override fun stopInertia() {
        stopReturnOnPinch = false
        fovInertia.stop()
        // Same tolerance as [CameraGestureDetector.stopInertia]: a Java manipulator compiled
        // before the default method existed throws `AbstractMethodError` on it — and
        // [scrollBegin] calls this on every pinch.
        runCatching { inner.stopInertia() }
    }

    override val isFrameActive: Boolean get() = fovInertia.isCoasting || inner.isFrameActive

    /** See the top-level [wakeOnMoves]. A pinch goes to [cameraNode], which asks for its frame. */
    internal fun wakeOnMoves(invalidator: RenderInvalidator) = inner.wakeOnMoves(invalidator)

    companion object {
        const val DEFAULT_PINCH_FOV_SPEED: Float = 0.05f
    }
}

/**
 * Wakes [invalidator] on every move of the library's manipulators that no touch and no frame shows,
 * a button that zooms for one; returns the call that stops it. `SceneView` wires its own render
 * invalidator here: a parked loop polls nothing, not even
 * [CameraGestureDetector.CameraManipulator.isFrameActive]. A manipulator class of the app's own
 * announces nothing, and its moves need a `requestRender()`.
 */
internal fun CameraGestureDetector.CameraManipulator.wakeOnMoves(
    invalidator: RenderInvalidator,
): () -> Unit = when (this) {
    is CameraGestureDetector.DefaultCameraManipulator -> addMoveListener(invalidator::requestRender)
    is FovZoomCameraManipulator -> wakeOnMoves(invalidator)
    is CinematicCameraManipulator -> wakeOnMoves(invalidator)
    else -> ({})
}

// Filament's Float2 helpers are inline and ship JVM 21 bytecode, which cannot be inlined into
// this module's JVM 11 target. These two are all this file needs.
private fun distance(a: Float2, b: Float2): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    return sqrt(dx * dx + dy * dy)
}

private fun mix(a: Float2, b: Float2, t: Float): Float2 =
    Float2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/** API 24–25 expose the same framework duration scale through the pre-O runtime method. */
internal fun cameraAnimationsEnabled(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        // This method exists on both supported pre-O releases, where hidden-API enforcement
        // does not exist. Using it also covers standalone manipulators without a Context.
        runCatching {
            (ValueAnimator::class.java.getMethod("getDurationScale").invoke(null) as Float) != 0f
        }.getOrDefault(true)
    }
