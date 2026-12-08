package io.github.sceneview.demo.ui.viewer

import android.animation.ValueAnimator
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.lookAt
import io.github.sceneview.collision.HitResult
import io.github.sceneview.demo.offsetBy
import io.github.sceneview.demo.orbitFramingOf
import io.github.sceneview.demo.orbitFramingOffset
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform

/** Sample-only camera policy. The SDK still supplies orbit, pan and pinch. */
internal class ViewerDoubleTapCamera(
    private val source: () -> CameraGestureDetector.CameraManipulator,
    private val homeEye: () -> Position,
    private val homeTarget: () -> Position,
    private val modelCenter: () -> Position = homeTarget,
    private val distanceOverride: () -> Float? = { null },
    private val onDistanceChange: (Float?) -> Unit = {},
    private val constrainEye: (Position, Position) -> Position = { eye, target ->
        io.github.sceneview.demo.clampOrbitEyePitch(eye, target)
    },
    private val onInteraction: () -> Unit = {},
    private val onGesture: () -> Unit = {},
    private val onDecision: (Boolean, Float, Float, Position) -> Unit = { _, _, _, _ -> },
    private val animationsEnabled: () -> Boolean = { ValueAnimator.areAnimatorsEnabled() },
    private val minZoomFactor: Float = 0.15f,
    private val maxZoomFactor: Float = 8f,
    private val userFactory: (Position, Position, Float) -> CameraGestureDetector.CameraManipulator = { eye, target, fit ->
        val distance = length(eye - target).coerceAtLeast(1e-4f)
        CameraGestureDetector.DefaultCameraManipulator(eyePosition = eye, targetPosition = target).also {
            it.minZoomDistanceFactor = minZoomFactor * fit / distance
            it.maxZoomDistanceFactor = maxZoomFactor * fit / distance
        }
    },
) : CameraGestureDetector.CameraManipulator {
    private var user: CameraGestureDetector.CameraManipulator? = null
    private var shown: Transform? = null
    private var pivot: Position? = null
    private var hit: Position? = null
    internal val isFlying: Boolean get() = fromEye != null
    private var touching = false
    private var userDistance = 1f
    private var rawDistance = 1f
    private var distanceScale = 1f
    private var previousRaw: Transform? = null
    private var userHomeTarget = Position(0f)
    private var lastDistanceOverride: Float? = null
    private var width = 1
    private var height = 1
    private var elapsed = 0f
    private var returningToSource = false
    private var returningHome = false
    private var holdingHome = false
    private var nativeHomeDistance = 1f
    private var userFitDistance = 1f
    private var fromEye: Position? = null
    private var fromTarget = Position(0f)
    private var toEye = Position(0f)
    private var toTarget = Position(0f)

    /** Called before the SDK dispatches the same touch, including its double-tap callback. */
    fun touch(event: MotionEvent, result: HitResult?): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val point = result?.getPoint()
            down(point?.let { Position(it.x, it.y, it.z) })
        } else if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            up()
        }
        return false
    }

    private fun makeUser(eye: Position, target: Position): CameraGestureDetector.CameraManipulator {
        userDistance = length(eye - target).coerceAtLeast(1e-4f)
        rawDistance = userDistance
        nativeHomeDistance = userDistance
        distanceScale = 1f
        previousRaw = Transform(lookAt(eye, target, Float3(0f, 1f, 0f)))
        userHomeTarget = homeTarget()
        userFitDistance = length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
        return userFactory(eye, target, length(homeEye() - homeTarget()).coerceAtLeast(1e-4f))
            .also { it.setViewport(width, height) }
    }

    /** Stops presentation on DOWN; only a recognised drag or pinch interrupts a flight. */
    internal fun down(point: Position? = null) {
        onInteraction()
        touching = true
        hit = point
        stopInertia()
    }

    internal fun up() { touching = false }

    /** A new subject delegates to its opening move without replacing this SDK-facing instance. */
    fun resetContent() {
        user = null
        holdingHome = false
        shown = null
        pivot = null
        hit = null
        fromEye = null
        returningToSource = false
        touching = false
        lastDistanceOverride = distanceOverride()
    }

    /** Explicitly selecting a scripted shot hands back from the current picture through an ease. */
    fun resumeSource() {
        if (refitUserContent()) return
        val pose = shown ?: source().getTransform()
        // This controller owns the handover; discard any picture retained before home was held.
        (source() as? io.github.sceneview.demo.ContinuousCameraManipulator)?.forget()
        returningToSource = true
        returningHome = false
        holdingHome = false
        fromEye = pose.position
        fromTarget = pivot ?: homeTarget()
        toEye = pose.position
        toTarget = fromTarget
        elapsed = 0f
        onDistanceChange(null)
        lastDistanceOverride = distanceOverride()
        if (!animationsEnabled()) finish()
    }

    fun recenter() = resumeScriptedSource()

    /** Explicit shot selection ignores content-fit preservation. */
    fun resumeScriptedSource() {
        userFitDistance = length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
        userHomeTarget = homeTarget()
        resumeSource()
    }

    private fun refitUserContent(): Boolean {
        val pose = shown ?: return false
        if (user == null || returningToSource) return false
        val fit = length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
        if (kotlin.math.abs(fit - userFitDistance) < 1e-4f && homeTarget() == userHomeTarget) return false
        val center = pivot ?: userHomeTarget
        val ray = (pose.position - center) / length(pose.position - center).coerceAtLeast(1e-4f)
        userFitDistance = fit
        userHomeTarget = homeTarget()
        fly(pose.position, center, homeTarget() + ray * fit, homeTarget())
        return true
    }

    private fun fly(eye: Position, target: Position, destination: Position, destinationTarget: Position, returnHome: Boolean = false) {
        holdingHome = false
        returningToSource = returnHome
        returningHome = returnHome
        if (returnHome) {
            onDistanceChange(null)
            lastDistanceOverride = distanceOverride()
        }
        fromEye = eye
        fromTarget = target
        toEye = destination
        toTarget = destinationTarget
        elapsed = 0f
        if (!animationsEnabled()) finish()
    }

    private fun takeControl() {
        onGesture()
        holdingHome = false
        if (user != null && fromEye == null) return
        val pose = shown ?: source().getTransform()
        val eye = pose.position
        val distance = length(eye - (pivot ?: homeTarget()))
        val target = eye - Position(pose.z.x, pose.z.y, pose.z.z) * distance
        fromEye = null
        returningToSource = false
        pivot = target
        user = makeUser(eye, target)
    }

    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
        onGesture()
        val pose = shown ?: source().getTransform()
        val eye = pose.position
        val home = homeEye()
        val center = homeTarget()
        val target = pivot ?: (eye - Position(pose.z.x, pose.z.y, pose.z.z) * length(eye - center))
        // Orbit angle never changes the decision, whether the orbit was scripted or manual.
        val close = zoomIn && shouldCloseUp(length(eye - target), length(home - center), length(target - center))
        toTarget = if (close) hit ?: modelCenter() else center
        toEye = if (close) constrainEye(toTarget + (eye - toTarget) * 0.5f, toTarget) else home
        onDecision(close, length(eye - target), length(toEye - toTarget), toTarget)
        fly(eye, target, toEye, toTarget, returnHome = !close)
    }

    private fun finish() {
        if (returningToSource) {
            returningToSource = false
            fromEye = null
            user = null
            pivot = null
            shown = if (returningHome) Transform(lookAt(homeEye(), homeTarget(), Float3(0f, 1f, 0f))) else null
            onDistanceChange(null)
            lastDistanceOverride = distanceOverride()
            // The source may still be easing from Tracking or an opening shot. Its next
            // reads must never move a camera that has already landed at the live home framing.
            holdingHome = returningHome
            returningHome = false
            return
        }
        pivot = toTarget
        user = makeUser(toEye, toTarget)
        fromEye = null
        shown = Transform(lookAt(toEye, toTarget, Float3(0f, 1f, 0f)))
        lastDistanceOverride = distanceOverride()
        onDistanceChange(userDistance)
    }

    /** Exact look-at pair retained while the home scene releases its native resources. */
    fun currentTarget(): Position = pivot ?: homeTarget()

    fun restorePose(eye: Position, target: Position) {
        returningToSource = false
        holdingHome = false
        fromEye = null
        pivot = target
        user = makeUser(eye, target)
        shown = Transform(lookAt(eye, target, Float3(0f, 1f, 0f)))
        lastDistanceOverride = distanceOverride()
    }

    override val isFrameActive: Boolean get() = fromEye != null || (user?.isFrameActive ?: (!holdingHome && source().isFrameActive))
    override fun setViewport(width: Int, height: Int) {
        this.width = width
        this.height = height
        source().setViewport(width, height)
        user?.setViewport(width, height)
    }
    override fun getTransform(): Transform {
        val external = distanceOverride()
        if (!touching && external != lastDistanceOverride) {
            lastDistanceOverride = external
            if (fromEye != null && external != null && external > 0f) {
                // The slider edits the destination of the move already on screen. Seed the
                // revised flight from this frame, including its partially translated pivot.
                val pose = shown
                if (pose != null) {
                    val ray = (toEye - toTarget) / length(toEye - toTarget).coerceAtLeast(1e-4f)
                    fly(pose.position, pivot ?: fromTarget, toTarget + ray * external, toTarget)
                }
            } else if (holdingHome && external != null && external > 0f) {
                val eye = homeEye()
                val center = homeTarget()
                user = makeUser(eye, center)
                shown = Transform(lookAt(eye, center, Float3(0f, 1f, 0f)))
                holdingHome = false
            }
            val pose = shown
            if (fromEye == null && user != null && external != null && external > 0f && pose != null &&
                kotlin.math.abs(external - userDistance) > userDistance * 1e-4f) {
                // Reuse the native orbit. Scale its radius without allocating another Manipulator.
                returningToSource = false
                fromEye = null
                distanceScale = external / (rawDistance * length(homeEye() - homeTarget()).coerceAtLeast(1e-4f) / userFitDistance)
                userDistance = external
            }
        }
        val start = fromEye
        val transform = if (start != null) {
            if (returningToSource) {
                toEye = if (returningHome) homeEye() else source().getTransform().position
                toTarget = homeTarget()
            }
            val t = ViewerOpeningMove.easing.transform((elapsed / 0.45f).coerceIn(0f, 1f))
            val home = orbitFramingOf(toEye, toTarget)
            val offset = orbitFramingOffset(orbitFramingOf(start, fromTarget), home)
            val frame = home.offsetBy(offset, 1f - t)
            pivot = frame.pivot
            userDistance = frame.distance
            Transform(lookAt(frame.eye(), frame.pivot, Float3(0f, 1f, 0f)))
        } else user?.getTransform() ?: if (holdingHome) {
            Transform(lookAt(homeEye(), homeTarget(), Float3(0f, 1f, 0f)))
        } else source().getTransform()
        if (user != null && start == null) {
            // Infer dolly distance from the native camera's translation, including its pinch coast.
            // Pan has no component along the view ray; orbit changes that ray and keeps its radius.
            val previous = previousRaw
            if (previous != null && length(Position(transform.z.x - previous.z.x,
                    transform.z.y - previous.z.y, transform.z.z - previous.z.z)) < 1e-5f) {
                val delta = transform.position - previous.position
                val dolly = delta.x * transform.z.x + delta.y * transform.z.y + delta.z * transform.z.z
                rawDistance = (rawDistance + dolly).coerceAtLeast(1e-4f)
            }
            previousRaw = transform
            val fit = length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
            (user as? CameraGestureDetector.DefaultCameraManipulator)?.let {
                it.minZoomDistanceFactor = minZoomFactor * userFitDistance / (nativeHomeDistance * distanceScale)
                it.maxZoomDistanceFactor = maxZoomFactor * userFitDistance / (nativeHomeDistance * distanceScale)
            }
            val nextDistance = (rawDistance * distanceScale * fit / userFitDistance).coerceIn(fit * minZoomFactor, fit * maxZoomFactor)
            if (kotlin.math.abs(nextDistance - userDistance) > 1e-6f) {
                userDistance = nextDistance
                onDistanceChange(userDistance)
                lastDistanceOverride = distanceOverride()
            }
            val ray = Position(transform.z.x, transform.z.y, transform.z.z)
            // Native orbit/pan remains relative to the framing at takeover. The screen's live
            // framing (sheet, fullscreen, aspect) translates both eye and pivot afterwards.
            val center = transform.position - ray * rawDistance + homeTarget() - userHomeTarget
            pivot = center
            val eye = constrainEye(center + ray * userDistance, center)
            shown = Transform(lookAt(eye, center, Float3(0f, 1f, 0f)))
            return shown!!
        }
        shown = transform
        return transform
    }
    override fun update(deltaTime: Float) {
        if (fromEye != null) {
            if (returningToSource) source().update(deltaTime)
            elapsed += ViewerOpeningMove.step(deltaTime)
            if (elapsed >= 0.45f) finish()
        } else if (user != null) user?.update(deltaTime) else if (!holdingHome) source().update(deltaTime)
    }
    override fun stopInertia() {
        onInteraction()
        user?.stopInertia()
    }
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
        takeControl()
        user?.grabBegin(x, y, strafe)
    }
    override fun grabUpdate(x: Int, y: Int) {
        user?.grabUpdate(x, y)
    }
    override fun grabEnd() { user?.grabEnd() }
    override fun scrollBegin(x: Int, y: Int, separation: Float) { takeControl(); user?.scrollBegin(x, y, separation) }
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        user?.scrollUpdate(x, y, prevSeparation, currSeparation)
    }
    override fun scrollEnd() { user?.scrollEnd() }
}

@Composable
internal fun rememberViewerDoubleTap(
    screen: String,
    source: CameraGestureDetector.CameraManipulator,
    homeEye: () -> Position,
    homeTarget: () -> Position,
    key: Any?,
    recenterGeneration: Int = 0,
    easeContentChanges: Boolean = false,
    modelCenter: Position? = null,
    distanceOverride: Float? = null,
    onDistanceChange: (Float?) -> Unit = {},
    onInteraction: () -> Unit = {},
    onGesture: () -> Unit = {},
    minZoomFactor: Float = 0.15f,
    maxZoomFactor: Float = 8f,
    constrainEye: (Position, Position) -> Position = { eye, target ->
        io.github.sceneview.demo.clampOrbitEyePitch(eye, target)
    },
): ViewerDoubleTapCamera {
    val liveSource = rememberUpdatedState(source)
    val eye = rememberUpdatedState(homeEye)
    val target = rememberUpdatedState(homeTarget)
    val center = rememberUpdatedState(modelCenter)
    val distance = rememberUpdatedState(distanceOverride)
    val changed = rememberUpdatedState(onDistanceChange)
    val interaction = rememberUpdatedState(onInteraction)
    val gesture = rememberUpdatedState(onGesture)
    val screenName = rememberUpdatedState(screen)
    val constrain = rememberUpdatedState(constrainEye)
    val camera = remember {
        ViewerDoubleTapCamera({ liveSource.value }, { eye.value() }, { target.value() },
            { center.value ?: target.value() }, { distance.value }, { changed.value(it) }, { e, t -> constrain.value(e, t) },
            onInteraction = { interaction.value() },
            onGesture = { gesture.value() },
            minZoomFactor = minZoomFactor, maxZoomFactor = maxZoomFactor,
            onDecision = { close, before, after, pivot ->
                traceDoubleTap(screenName.value, close, before, after, pivot)
            })
    }
    val content = remember { arrayOf(key) }
    val generation = remember { intArrayOf(recenterGeneration) }
    SideEffect {
        if (content[0] != key) {
            content[0] = key
            generation[0] = recenterGeneration
            if (easeContentChanges) camera.resumeSource() else camera.resetContent()
        } else if (generation[0] != recenterGeneration) {
            generation[0] = recenterGeneration
            camera.recenter()
        }
    }
    return camera
}
