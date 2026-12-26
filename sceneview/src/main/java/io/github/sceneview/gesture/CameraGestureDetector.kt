package io.github.sceneview.gesture

import io.github.sceneview.RenderInvalidator
import io.github.sceneview.ViewportCoordinates
import io.github.sceneview.camera.CinematicCameraManipulator
import android.animation.ValueAnimator
import android.os.Build
import android.content.res.Resources
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.google.android.filament.Camera
import com.google.android.filament.utils.Bookmark
import com.google.android.filament.utils.Float2
import com.google.android.filament.utils.Manipulator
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
    var cameraManipulator: CameraManipulator?,
) {
    /** SceneView supplies this only when it clips; AR and standalone detectors keep their inputs. */
    internal var viewportCoordinates: () -> ViewportCoordinates? = { null }

    private fun touchPair(event: MotionEvent): TouchPair {
        val coordinates = viewportCoordinates()
        return if (coordinates == null) TouchPair.of(event, viewHeight())
        else TouchPair.of(event, coordinates.surfaceHeight, coordinates.left, coordinates.bottom)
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
         * The camera transform for the frame being drawn.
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
     * @param pinchZoomSpeed     Per-pixel zoom multiplier applied to the inter-finger separation
     *                           delta during a pinch gesture. Lower values = smoother zoom. The
     *                           default `1/18` (≈ 0.056) was re-tuned in #1427: the v4.0.x `1/30`
     *                           value felt too sluggish on-device ("hyper lent"), while the
     *                           pre-v4.0.x `1/10` lurched the camera through the target during
     *                           fast pinches. `1/18` sits between the two. Set to a higher value
     *                           (e.g. `1/5`) to restore the legacy fast-zoom feel.
     * @param pinchZoomDamping   Non-linear damping exponent applied to the zoom delta. Values < 1
     *                           soften large pinches without sacrificing small-pinch precision
     *                           (sqrt-style curve). The default `0.7` is a gentle knee; set to
     *                           `1.0` to disable damping (linear response).
     */
    open class DefaultCameraManipulator @JvmOverloads constructor(
        protected val manipulator: Manipulator,
        protected val pinchZoomSpeed: Float = DEFAULT_PINCH_ZOOM_SPEED,
        protected val pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
        /**
         * The `zoomSpeed` the wrapped [manipulator] was built with — Filament does not expose a
         * getter, so it has to be repeated here. Retained for subclass compatibility; the default
         * orbit pose now applies relative zoom directly in Kotlin.
         * @deprecated Unused by Kotlin dolly; configure [pinchZoomSpeed] instead.
         */
        @Deprecated("Relative Kotlin dolly no longer uses this value; configure pinchZoomSpeed instead.")
        protected val manipulatorZoomSpeed: Float = DEFAULT_ORBIT_ZOOM_SPEED,
    ): CameraManipulator {

        /**
         * Camera-to-orbit-pivot distance, tracked in Kotlin because Filament will not tell us.
         *
         * `Manipulator.getLookAt` is only usable for this **before the first orbit drag**: the
         * moment `grabUpdate` runs, `OrbitManipulator::jumpToBookmark` re-plants `mTarget` exactly
         * one unit in front of the eye, so the reported eye→target distance is a constant `1` from
         * then on and says nothing about the orbit radius. Orbit preserves that radius and pan
         * translates eye and pivot together, so seeding it before gestures and updating it by
         * our requested zoom steps keeps it exact.
         * The visible orbit pose lives in Kotlin; Filament measures relative pointer input.
         * `-1` means "not measured yet".
         */
        private var orbitDistance: Float = -1f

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

        /** The distance the manipulator was homed at — the reference for the zoom clamps. */
        private var homeDistance: Float = -1f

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

        /** Whether double taps affect this camera. Disabling cancels an animation in flight. */
        var isDoubleTapZoomEnabled: Boolean = true
            set(value) {
                field = value
                if (!value) cancelDoubleTapZoom()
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
        internal var nanoTime: () -> Long = System::nanoTime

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
            cancelDoubleTapZoom()
            if (grabCoasting) {
                grabCoasting = false
                manipulator.grabEnd()
            }
            grabInertia.stop()
            zoomInertia.stop()
        }

        /**
         * In-flight double-tap zoom: where it started, where it lands, and how far along it is.
         * Advanced from [update] (the render loop already ticks that every frame), so the SDK
         * needs neither a coroutine nor a second frame callback for it. `animationDuration <= 0`
         * means "no animation running".
         */
        private var orbitPose: CameraOrbitPose? = null
        private var homePose: CameraOrbitPose? = null
        private var inputHome: Bookmark? = null
        private var inputHomePose: CameraOrbitPose? = null
        private var grabX = 0
        private var grabY = 0
        private var grabStrafe = false
        private var animationStartPose: CameraOrbitPose? = null
        private var animationTargetPose: CameraOrbitPose? = null
        private var animationPolicy = DoubleTapPolicy.CloseUpAndHome
        private var animationStartDistance: Float = 0f
        private var animationTargetDistance: Float = 0f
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
         * Reads the orbit radius, seeding it from the manipulator's own pose the first time (which
         * is only correct before any orbit drag — see [orbitDistance]).
         */
        private fun currentOrbitDistance(): Float {
            if (!isOrbitMode()) return -1f
            syncNativePose()
            if (orbitDistance > 0f) return orbitDistance
            val eye = FloatArray(3)
            val target = FloatArray(3)
            val upward = FloatArray(3)
            runCatching { manipulator.getLookAt(eye, target, upward) }.getOrElse { return -1f }
            val dx = eye[0] - target[0]
            val dy = eye[1] - target[1]
            val dz = eye[2] - target[2]
            val measured = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
            if (!measured.isFinite() || measured <= 0f) return -1f
            orbitDistance = measured
            if (homeDistance <= 0f) homeDistance = measured
            val initial = orbitPoseFromLookAt(
                Position(eye[0], eye[1], eye[2]), Position(target[0], target[1], target[2]),
                measured,
            )
            inputHome = manipulator.currentBookmark
            inputHomePose = initial
            orbitPose = initial
            homePose = initial
            cacheNativeLookAt()
            nativePose = initial
            return measured
        }

        private val cachedNativeLookAt = NativeLookAtCache()
        private var nativePose: CameraOrbitPose? = null

        private fun cacheNativeLookAt() {
            manipulator.getLookAt(inputEye, inputTarget, inputUp)
            cachedNativeLookAt.update(inputEye, inputTarget, inputUp)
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
            cancelDoubleTapZoom()
            stopInertia()
            // Native grabs report a unit target; lateral pan must preserve the orbit radius.
            val eye = Position(inputEye[0], inputEye[1], inputEye[2])
            val target = Position(inputTarget[0], inputTarget[1], inputTarget[2])
            val radius = nativeOrbitRadius(eye, target, nativePose)
            if (radius.isFinite() && radius > 0f) {
                doubleTapState.reset()
                orbitPose = orbitPoseFromLookAt(eye, target, radius)
                nativePose = orbitPose
                orbitDistance = radius
            }
        }

        /**
         * Makes the view on screen the new home: double tap comes back to it, and the zoom
         * bounds are measured from it. The camera does not move.
         */
        fun resetHome() {
            cancelDoubleTapZoom()
            stopInertia()
            currentOrbitDistance()
            val pose = orbitPose ?: return
            doubleTapState.reset()
            homePose = pose
            homeDistance = pose.distance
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
            pinchZoomSpeed: Float = DEFAULT_PINCH_ZOOM_SPEED,
            pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
        ) : this(
            Manipulator.Builder()
                .apply {
                    eyePosition?.let { orbitHomePosition(it) }
                    targetPosition?.let { targetPosition(it) }
                }
                // Re-tuned in #1427: orbit/pan felt "beaucoup trop vite" on-device
                // (2026-05-16 Pixel 9 QA). 0.005 → 0.003 makes finger drag track the
                // model more calmly without feeling sluggish.
                .orbitSpeed(0.003f, 0.003f)
                .zoomSpeed(DEFAULT_ORBIT_ZOOM_SPEED)
                .build(Manipulator.Mode.ORBIT),
            pinchZoomSpeed,
            pinchZoomDamping,
            DEFAULT_ORBIT_ZOOM_SPEED,
        )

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
            pinchZoomSpeed: Float = DEFAULT_PINCH_ZOOM_SPEED,
            pinchZoomDamping: Float = DEFAULT_PINCH_ZOOM_DAMPING,
        ) : this(
            eyePosition = orbitEyePosition(orbitRadius, targetPosition ?: Position(0f)),
            targetPosition = targetPosition,
            pinchZoomSpeed = pinchZoomSpeed,
            pinchZoomDamping = pinchZoomDamping,
        )

        override fun setViewport(width: Int, height: Int) {
            manipulator.setViewport(width, height)
            // First chance to read a still-truthful pose, and it always runs before any gesture —
            // `getLookAt` stops reporting the orbit radius after the first drag (see
            // [orbitDistance]), so the seed has to happen here rather than on the first pinch.
            currentOrbitDistance()
        }

        override fun getTransform(): Transform {
            currentOrbitDistance()
            val pose = orbitPose ?: return manipulator.transform
            if (pose == renderedPose) renderedTransform?.let { return it }
            return orbitPoseTransform(pose).also {
                renderedPose = pose
                renderedTransform = it
            }
        }

        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            // The user's own gesture always wins over an animation still playing.
            cancelDoubleTapZoom()
            stopInertia()
            // Last moment the pose is still readable — `grabUpdate` is what re-plants the target.
            currentOrbitDistance()
            grabX = x
            grabY = y
            grabStrafe = strafe
            if (orbitPose == null) manipulator.grabBegin(x, y, strafe)
            grabbing = true
            coastX = x.toFloat()
            coastY = y.toFloat()
            grabInertia.reset()
            grabInertia.addSample(nowSeconds(), coastX, coastY)
        }

        override fun grabUpdate(x: Int, y: Int) = announcing {
            applyGrab(x, y)
            if (grabbing) {
                coastX = x.toFloat()
                coastY = y.toFloat()
                grabInertia.addSample(nowSeconds(), coastX, coastY)
            }
        }

        private fun applyGrab(x: Int, y: Int) {
            currentOrbitDistance()
            val pose = orbitPose
            val referenceHome = inputHomePose
            val bookmark = inputHome
            if (pose == null || referenceHome == null || bookmark == null) {
                manipulator.grabUpdate(x, y)
                return
            }
            if (x == grabX && y == grabY) return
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
            cacheNativeLookAt()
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
            coastX += coastStep[0]
            coastY += coastStep[1]
            applyGrab(coastX.roundToInt(), coastY.roundToInt())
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
            cancelDoubleTapZoom()
            stopInertia()
            zoomInertia.reset()
            zoomCumulative = 0f
            zoomX = x
            zoomY = y
            zoomInertia.addSample(nowSeconds(), zoomCumulative)
            // Seed the tracked radius from the manipulator while its reported target is still the
            // orbit pivot (see [orbitDistance]) — cheap, and a no-op once measured.
            currentOrbitDistance()
        }

        override fun scrollUpdate(
            x: Int, y: Int, prevSeparation: Float, currSeparation: Float,
        ) = announcing {
            // The damping curve lives in [pinchZoomDelta] so it can be unit-tested on the JVM (no
            // Filament Manipulator instance needed).
            val zoomDelta =
                pinchZoomDelta(prevSeparation, currSeparation, pinchZoomSpeed, pinchZoomDamping)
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
            val distance = if (isOrbitMode()) currentOrbitDistance() else -1f
            if (distance <= 0f) {
                // Either no usable pose to scale against, or a mode where "distance" is not what
                // scroll means: `MapManipulator` scrolls the map extent and `FreeFlightManipulator`
                // scrolls its move *speed*, neither of which is a dolly. Hand those Filament's own
                // step rather than a dolly conversion that does not apply to them.
                manipulator.scroll(x, y, zoomDelta)
                return true
            }
            val home = if (homeDistance > 0f) homeDistance else distance
            // Relative dolly: the same pinch covers the same *fraction* of the distance whatever
            // the subject's scale, and the clamp keeps the eye off (and never past) the pivot.
            val next = zoomedDistance(
                distance = distance,
                zoomDelta = zoomDelta,
                minDistance = home * minZoomDistanceFactor,
                maxDistance = home * maxZoomDistanceFactor,
            )
            if (next == distance) return false
            doubleTapState.reset()
            orbitPose = orbitPose?.copy(distance = next)
            orbitDistance = next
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
            val distance = if (isOrbitMode()) currentOrbitDistance() else -1f
            // Non-orbit modes (MAP scrolls an extent, FREE_FLIGHT a move speed): a
            // camera-to-target distance is not what their scroll means, so there is nothing
            // meaningful to animate. Leave them alone rather than invent a step.
            if (distance <= 0f) return
            val pose = orbitPose ?: return
            val homeTarget = homePose ?: return
            if (!zoomIn && doubleTapPolicy == DoubleTapPolicy.CloseUpAndHome) return
            val targetPose = doubleTapState.target(
                pose, homeTarget, modelBoundingRadius, doubleTapPolicy, zoomIn,
                doubleTapZoomFactor, minZoomDistanceFactor, maxZoomDistanceFactor,
            ) { doubleTapHitTest?.invoke(x, y) }
            if (targetPose == pose) return
            stopInertia()
            animationPolicy = doubleTapPolicy
            animationStartPose = pose
            animationTargetPose = targetPose
            animationStartDistance = distance
            animationTargetDistance = targetPose.distance
            animationElapsed = 0f
            animationDuration = doubleTapZoomDurationSeconds.takeIf { it.isFinite() && it > 0f }
                ?: 0f
            if (!cameraAnimationsEnabled()) {
                animationDuration = 0f
            }
            if (animationDuration <= 0f) applyPose(targetPose)
        }

        /** Drops any double-tap zoom in flight, leaving the camera exactly where it is. */
        private fun cancelDoubleTapZoom() {
            animationDuration = 0f
        }

        override fun update(deltaTime: Float) {
            advanceDoubleTapZoom(deltaTime)
            advanceGrabCoast(deltaTime)
            advanceZoomCoast(deltaTime)
            manipulator.update(deltaTime)
        }

        /**
         * Advances an in-flight double-tap zoom by one frame. No-op — and no allocation, no JNI
         * call — when nothing is animating, which is every frame outside a tap transition.
         */
        private fun advanceDoubleTapZoom(deltaTime: Float) {
            if (animationDuration <= 0f) return
            if (!deltaTime.isFinite() || deltaTime < 0f) return
            animationElapsed += deltaTime
            val progress = (animationElapsed / animationDuration).coerceIn(0f, 1f)
            if (animationPolicy == DoubleTapPolicy.CloseUpAndHome) {
                val start = animationStartPose ?: return
                val target = animationTargetPose ?: return
                applyPose(interpolateCameraPose(start, target, progress))
            } else {
                applyDistance(if (progress >= 1f) animationTargetDistance else animatedZoomDistance(
                    animationStartDistance, animationTargetDistance, progress,
                ))
            }
            if (progress >= 1f) cancelDoubleTapZoom()
        }

        /** Set the tracked orbit distance without changing pivot or orientation. */
        private fun applyDistance(distance: Float) {
            orbitPose = orbitPose?.copy(distance = distance)
            orbitDistance = distance
        }

        private fun applyPose(pose: CameraOrbitPose) {
            orbitPose = pose
            orbitDistance = pose.distance
        }

        companion object {
            /**
             * Default pinch gain. **The unit changed in #3426**: the pinch is now a *ratio* of the
             * current camera-to-target distance, not a number of world units, so this constant is
             * "natural-log of the distance ratio per damped pixel" rather than "metres per damped
             * pixel" (see [zoomedDistance]).
             *
             * `1/60` puts a full-screen 200 px pinch at ~ln2 (`200^0.7 / 60 ≈ 0.69`), i.e. **one
             * comfortable pinch halves or doubles the distance** — the response Maps / Sketchfab
             * train users to expect. The old `1/18` under the absolute-translation model moved the
             * camera ~11 cm per pinch regardless of scale, which read as "many gestures for very
             * little zoom" on anything framed further than a metre away (#3426) and punched
             * straight through the pivot on anything closer (#3403).
             */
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
             * Default damping exponent for pinch deltas. Sub-1 values create a sqrt-like response
             * curve: small pinches stay 1:1, large pinches are progressively softened.
             */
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

    private enum class Gesture { NONE, ORBIT, PAN, ZOOM }

    // Simplified memento of MotionEvent, minimal but sufficient for our purposes.
    private data class TouchPair(var pt0: Float2, var pt1: Float2, var count: Int) {
        constructor() : this(Float2(0f), Float2(0f), 0)

        val separation get() = distance(pt0, pt1)
        val midpoint get() = mix(pt0, pt1, 0.5f)
        val x: Int get() = midpoint.x.toInt()
        val y: Int get() = midpoint.y.toInt()

        companion object {
            /**
             * Builds a [TouchPair] directly from a [MotionEvent], allocating only the [Float2]
             * point(s) that are actually present. The previous secondary constructor delegated
             * to the no-arg `this()` ctor, which allocated two throwaway `Float2(0f)` instances
             * that were immediately overwritten whenever a pointer was down — pure waste on every
             * touch event (#2328 SV10). For the common 1-2 pointer case this now allocates 1-2
             * `Float2` instead of 3-4. Geometry is byte-identical to the old constructor (a
             * single pointer leaves `pt1 == pt0`; zero pointers yields the same `Float2(0f)`
             * pair and `count == 0`).
             */
            fun of(me: MotionEvent, height: Int, left: Int = 0, bottom: Int = 0): TouchPair = when {
                me.pointerCount >= 2 -> {
                    val p0 = Float2(me.getX(0) - left, height - me.getY(0) - bottom)
                    TouchPair(p0, Float2(me.getX(1) - left, height - me.getY(1) - bottom), 2)
                }

                me.pointerCount >= 1 -> {
                    val p0 = Float2(me.getX(0) - left, height - me.getY(0) - bottom)
                    TouchPair(p0, p0, 1)
                }

                else -> TouchPair(Float2(0f), Float2(0f), 0)
            }
        }
    }

    private var currentGesture = Gesture.NONE
    private var previousTouch = TouchPair()
    private val tentativePanEvents = ArrayList<TouchPair>()
    private val tentativeOrbitEvents = ArrayList<TouchPair>()
    private val tentativeZoomEvents = ArrayList<TouchPair>()

    private val kGestureConfidenceCount = 2
    private val kPanConfidenceDistance = 10
    private val kZoomConfidenceDistance = 10

    /**
     * How far, in pixels, the two-finger midpoint or the inter-finger separation may drift and
     * still count as a tap. Matches [kPanConfidenceDistance] / [kZoomConfidenceDistance] on
     * purpose: past that drift the stream is already being promoted to PAN or ZOOM, so the tap and
     * the drag gestures can never both claim the same movement.
     */
    private val kTwoFingerTapSlop = 10f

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
     * Before this guard an orbit began on the third `ACTION_MOVE`, whatever the distance. A real
     * fingertip reports several sub-slop moves during a plain tap, so every tap — including each
     * half of a double-tap — started an orbit: `grabBegin` cancelled the double-tap zoom a few
     * milliseconds after it started (the gesture looked dead on a device while
     * `adb shell input tap`, which emits no move, passed), and any manipulator that hands an idle
     * animation over to the user on `grabBegin` froze on a mere touch. Pan and zoom already
     * required a confidence distance; this is the same guard for the one-finger gesture.
     *
     * Defaults to the platform's 8 dp touch slop — the very distance under which
     * [android.view.GestureDetector] still calls a touch a tap, so a tap and an orbit can never
     * both claim the same finger. `SceneView` overrides it with the device's own
     * [ViewConfiguration.getScaledTouchSlop]. `0f` restores the previous behaviour.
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
        twoFingerTapCandidate = false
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
    private var twoFingerTapCandidate = false
    private var twoFingerTapDownTimeMs = 0L
    private var twoFingerTapDownMidpoint = Float2(0f)
    private var twoFingerTapDownSeparation = 0f

    fun onTouchEvent(event: MotionEvent) {
        val touch = touchPair(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                twoFingerTapCandidate = false
                // GestureDetector reports a double tap before this detector sees its second
                // DOWN. Stop the previous move, without cancelling the move just requested by
                // that same DOWN. The double-tap path already stopped the previous animation.
                if (tapDownState.onDown(event.downTime)) stopInertia()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                stopInertia()
                beginTwoFingerTap(event, touch)
            }

            MotionEvent.ACTION_MOVE -> {

                // A tap that travels is not a tap. Checked before the gesture logic below so a
                // stream promoted to PAN/ZOOM on this very event is already disqualified.
                invalidateTwoFingerTapIfMoved(touch)

                // CANCEL GESTURE DUE TO UNEXPECTED POINTER COUNT

                if ((event.pointerCount != 1 && currentGesture == Gesture.ORBIT) ||
                    (event.pointerCount != 2 && currentGesture == Gesture.PAN) ||
                    (event.pointerCount != 2 && currentGesture == Gesture.ZOOM)
                ) {
                    endGesture()
                    return
                }

                // UPDATE EXISTING GESTURE

                if (currentGesture == Gesture.ZOOM) {
                    val d0 = previousTouch.separation
                    val d1 = touch.separation
                    cameraManipulator?.scrollUpdate(touch.x, touch.y, d0, d1)
                    previousTouch = touch
                    return
                }

                if (currentGesture != Gesture.NONE) {
                    cameraManipulator?.grabUpdate(touch.x, touch.y)
                    return
                }

                // DETECT NEW GESTURE

                if (event.pointerCount == 1) {
                    tentativeOrbitEvents.add(touch)
                }

                if (event.pointerCount == 2) {
                    tentativePanEvents.add(touch)
                    tentativeZoomEvents.add(touch)
                }

                if (isOrbitGesture()) {
                    cameraManipulator?.grabBegin(touch.x, touch.y, false)
                    currentGesture = Gesture.ORBIT
                    return
                }

                if (isZoomGesture()) {
                    cameraManipulator?.scrollBegin(touch.x, touch.y, touch.separation)
                    currentGesture = Gesture.ZOOM
                    previousTouch = touch
                    return
                }

                if (isPanGesture()) {
                    cameraManipulator?.grabBegin(touch.x, touch.y, true)
                    currentGesture = Gesture.PAN
                    return
                }
            }

            MotionEvent.ACTION_POINTER_UP -> endTwoFingerTap(event)

            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                twoFingerTapCandidate = false
                endGesture()
                // A cancelled stream (a parent intercepted it) is not a release: nothing coasts.
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) stopInertia()
            }
        }
    }

    /**
     * Arms the two-finger tap on the second finger going down: exactly two fingers, nothing else
     * in flight. A third pointer, or a pointer arriving mid-orbit, disqualifies the whole stream.
     */
    private fun beginTwoFingerTap(event: MotionEvent, touch: TouchPair) {
        twoFingerTapCandidate = isDoubleTapZoomEnabled &&
                (cameraManipulator as? DefaultCameraManipulator)?.doubleTapPolicy !=
                    DoubleTapPolicy.CloseUpAndHome &&
                event.pointerCount == 2 &&
                currentGesture == Gesture.NONE
        if (twoFingerTapCandidate) {
            twoFingerTapDownTimeMs = event.eventTime
            twoFingerTapDownMidpoint = touch.midpoint
            twoFingerTapDownSeparation = touch.separation
        }
    }

    /** Disarms the two-finger tap once either finger has travelled past the tap slop. */
    private fun invalidateTwoFingerTapIfMoved(touch: TouchPair) {
        if (!twoFingerTapCandidate) return
        val drifted = distance(touch.midpoint, twoFingerTapDownMidpoint) > kTwoFingerTapSlop
        val pinched =
            abs(touch.separation - twoFingerTapDownSeparation) > kTwoFingerTapSlop
        if (drifted || pinched) {
            twoFingerTapCandidate = false
        }
    }

    /**
     * Fires the zoom-out when the first of the two fingers lifts inside the tap window.
     *
     * `event.eventTime` rather than `System.currentTimeMillis()`: the event's own clock is what
     * the platform's tap timeouts are expressed in, and it does not drift with dispatch latency.
     */
    private fun endTwoFingerTap(event: MotionEvent) {
        val tapped = twoFingerTapCandidate &&
                currentGesture == Gesture.NONE &&
                event.eventTime - twoFingerTapDownTimeMs <= kTwoFingerTapTimeoutMs
        twoFingerTapCandidate = false
        if (!tapped) return
        requestZoom(
            twoFingerTapDownMidpoint.x.toInt(),
            twoFingerTapDownMidpoint.y.toInt(),
            zoomIn = false,
        )
    }

    /**
     * Stops whatever the camera is still coasting from the previous gesture. Called on every
     * touch-down; `SceneView` also calls it when the touch lands on an editable node, which this
     * detector then never sees.
     */
    fun stopInertia() {
        val manipulator = cameraManipulator ?: return
        // Same tolerance as [requestZoom]: a Java manipulator compiled before the default method
        // existed must not crash on it.
        runCatching { manipulator.stopInertia() }
    }

    private fun endGesture() {
        tentativePanEvents.clear()
        tentativeOrbitEvents.clear()
        tentativeZoomEvents.clear()
        val ended = currentGesture
        currentGesture = Gesture.NONE
        // A pinch ends with scrollEnd — which is what starts its coast — then the grabEnd every
        // gesture has always received.
        if (ended == Gesture.ZOOM) cameraManipulator?.scrollEnd()
        cameraManipulator?.grabEnd()
    }

    private fun isOrbitGesture(): Boolean {
        if (tentativeOrbitEvents.isEmpty()) return false
        return isOrbitDrag(
            moveCount = tentativeOrbitEvents.size,
            travel = distance(
                tentativeOrbitEvents.first().midpoint,
                tentativeOrbitEvents.last().midpoint,
            ),
            touchSlop = orbitTouchSlop,
        )
    }

    private fun isPanGesture(): Boolean {
        if (!isPanEnabled || tentativePanEvents.size <= kGestureConfidenceCount) {
            return false
        }
        val oldest = tentativePanEvents.first().midpoint
        val newest = tentativePanEvents.last().midpoint
        return distance(oldest, newest) > kPanConfidenceDistance
    }

    private fun isZoomGesture(): Boolean {
        if (tentativeZoomEvents.size <= kGestureConfidenceCount) {
            return false
        }
        val oldest = tentativeZoomEvents.first().separation
        val newest = tentativeZoomEvents.last().separation
        return kotlin.math.abs(newest - oldest) > kZoomConfidenceDistance
    }

    companion object {
        /** The platform's default touch slop, in dp — `ViewConfiguration`'s own constant. */
        private const val PLATFORM_TOUCH_SLOP_DP = 8f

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
 * @param cameraNode     The camera whose FOV is mutated by pinch gestures.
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
    internal var nanoTime: () -> Long = System::nanoTime

    private fun nowSeconds(): Double = nanoTime() / 1_000_000_000.0

    private fun scaledZoomThreshold(threshold: Float): Float {
        val fovSpeed = pinchFovSpeed.takeIf { it.isFinite() && it > 0f } ?: DEFAULT_PINCH_FOV_SPEED
        return threshold * fovSpeed /
            CameraGestureDetector.DefaultCameraManipulator.DEFAULT_PINCH_ZOOM_SPEED
    }

    override fun setViewport(width: Int, height: Int) = inner.setViewport(width, height)
    override fun getTransform(): Transform = inner.getTransform()
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) = inner.grabBegin(x, y, strafe)
    override fun grabUpdate(x: Int, y: Int) = inner.grabUpdate(x, y)
    override fun grabEnd() = inner.grabEnd()

    override fun scrollBegin(x: Int, y: Int, separation: Float) {
        stopInertia()
        fovCumulative = 0f
        fovInertia.reset()
        fovInertia.addSample(nowSeconds(), fovCumulative)
    }

    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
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
    override fun stopInertia() {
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
