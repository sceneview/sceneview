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
    private val onDistanceChange: (Float) -> Unit = {},
    private val constrainEye: (Position, Position) -> Position = { eye, target ->
        io.github.sceneview.demo.clampOrbitEyePitch(eye, target)
    },
    private val onInteraction: () -> Unit = {},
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
    private var lastDistanceOverride: Float? = null
    private var width = 1
    private var height = 1
    private var elapsed = 0f
    private var returningToSource = false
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
        val pose = shown ?: source().getTransform()
        returningToSource = true
        fromEye = pose.position
        fromTarget = pivot ?: homeTarget()
        toEye = pose.position
        toTarget = fromTarget
        elapsed = 0f
        if (!animationsEnabled()) finish()
    }

    fun recenter() {
        val pose = shown ?: source().getTransform()
        fly(pose.position, pivot ?: homeTarget(), homeEye(), homeTarget())
    }

    private fun fly(eye: Position, target: Position, destination: Position, destinationTarget: Position) {
        returningToSource = false
        fromEye = eye
        fromTarget = target
        toEye = destination
        toTarget = destinationTarget
        elapsed = 0f
        if (!animationsEnabled()) finish()
    }

    private fun takeControl() {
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
        val pose = shown ?: source().getTransform()
        val eye = pose.position
        val home = homeEye()
        val center = homeTarget()
        val target = pivot ?: (eye - Position(pose.z.x, pose.z.y, pose.z.z) * length(eye - center))
        // Orbit angle never changes the decision, whether the orbit was scripted or manual.
        val close = zoomIn && shouldCloseUp(length(eye - target), length(home - center), length(target - center))
        toTarget = if (close) hit ?: modelCenter() else center
        toEye = if (close) toTarget + (eye - toTarget) * 0.5f else home
        onDecision(close, length(eye - target), length(toEye - toTarget), toTarget)
        fly(eye, target, toEye, toTarget)
    }

    private fun finish() {
        if (returningToSource) {
            returningToSource = false
            fromEye = null
            user = null
            pivot = null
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
        fromEye = null
        pivot = target
        user = makeUser(eye, target)
        shown = Transform(lookAt(eye, target, Float3(0f, 1f, 0f)))
        lastDistanceOverride = distanceOverride()
    }

    override val isFrameActive: Boolean get() = fromEye != null || (user?.isFrameActive ?: source().isFrameActive)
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
            val pose = shown
            if (user != null && external != null && external > 0f && pose != null &&
                kotlin.math.abs(external - userDistance) > userDistance * 1e-4f) {
                val center = pivot ?: homeTarget()
                // Slider input is already continuous: apply each value in this frame.
                returningToSource = false
                fromEye = null
                toTarget = center
                toEye = center + (pose.position - center) * (external / userDistance)
                finish()
            }
        }
        val start = fromEye
        val transform = if (start != null) {
            if (returningToSource) {
                toEye = source().getTransform().position
                toTarget = homeTarget()
            }
            val t = ViewerOpeningMove.easing.transform((elapsed / 0.45f).coerceIn(0f, 1f))
            val home = orbitFramingOf(toEye, toTarget)
            val offset = orbitFramingOffset(orbitFramingOf(start, fromTarget), home)
            val frame = home.offsetBy(offset, 1f - t)
            pivot = frame.pivot
            userDistance = frame.distance
            Transform(lookAt(frame.eye(), frame.pivot, Float3(0f, 1f, 0f)))
        } else user?.getTransform() ?: source().getTransform()
        if (user != null && start == null) {
            // Infer dolly distance from the native camera's translation, including its pinch coast.
            // Pan has no component along the view ray; orbit changes that ray and keeps its radius.
            val previous = shown
            if (previous != null && length(Position(transform.z.x - previous.z.x,
                    transform.z.y - previous.z.y, transform.z.z - previous.z.z)) < 1e-5f) {
                val delta = transform.position - previous.position
                val dolly = delta.x * transform.z.x + delta.y * transform.z.y + delta.z * transform.z.z
                if (kotlin.math.abs(dolly) > 1e-6f) {
                    userDistance = (userDistance + dolly).coerceAtLeast(1e-4f)
                    lastDistanceOverride = distanceOverride()
                    onDistanceChange(userDistance)
                }
            }
            pivot = transform.position - Position(transform.z.x, transform.z.y, transform.z.z) * userDistance
            val center = pivot ?: homeTarget()
            val eye = constrainEye(transform.position, center)
            if (eye != transform.position) {
                shown = Transform(lookAt(eye, center, Float3(0f, 1f, 0f)))
                return shown!!
            }
        }
        shown = transform
        return transform
    }
    override fun update(deltaTime: Float) {
        if (fromEye != null) {
            if (returningToSource) source().update(deltaTime)
            elapsed += ViewerOpeningMove.step(deltaTime)
            if (elapsed >= 0.45f) finish()
        } else if (user != null) user?.update(deltaTime) else source().update(deltaTime)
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
    homeEye: Position,
    homeTarget: Position,
    key: Any?,
    recenterGeneration: Int = 0,
    modelCenter: Position = homeTarget,
    distanceOverride: Float? = null,
    onDistanceChange: (Float) -> Unit = {},
    onInteraction: () -> Unit = {},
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
    val screenName = rememberUpdatedState(screen)
    val constrain = rememberUpdatedState(constrainEye)
    val camera = remember {
        ViewerDoubleTapCamera({ liveSource.value }, { eye.value }, { target.value },
            { center.value }, { distance.value }, { changed.value(it) }, { e, t -> constrain.value(e, t) },
            onInteraction = { interaction.value() },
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
            camera.resetContent()
        } else if (generation[0] != recenterGeneration) {
            generation[0] = recenterGeneration
            camera.recenter()
        }
    }
    return camera
}
