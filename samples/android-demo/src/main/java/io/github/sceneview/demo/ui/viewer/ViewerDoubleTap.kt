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

/** Model changes either retain the canonical pose or replay the screen's entrance. */
internal enum class ViewerModelPolicy { KeepAngle, AuthoredEntrance }

/** A native input leaf reports its exact canonical orbit pair, including pan and pinch coast. */
internal interface ViewerCanonicalPose {
    fun canonicalPose(): ViewerDoubleTapCamera.Pose
}

/** Sample-only camera policy. The SDK still supplies orbit, pan, pinch and inertia. */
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
    private val userFactory: (Position, Position, Float) -> CameraGestureDetector.CameraManipulator = { eye, target, _ ->
        CanonicalNativeCamera(eye, target, minZoomFactor, maxZoomFactor)
    },
    private val framingAlreadyEased: () -> Boolean = { false },
    private val onAuthoredEntrance: (Position?) -> Unit = { eye ->
        (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.let { seedViewerEntrance(it, eye) }
    },
) : CameraGestureDetector.CameraManipulator {
    internal data class Pose(val eye: Position, val target: Position) {
        val k get() = length(eye - target).coerceAtLeast(1e-4f)
        fun distance(k: Float) = copy(eye = target + (eye - target) * (k / this.k))
    }
    internal enum class Kind { CloseUp, Home, ToSource }
    internal sealed class State {
        data object Presenting : State()
        data object AtHome : State()
        data class Free(val pose: Pose) : State()
        data class Flying(val from: Pose, val to: Pose, val t: Float, val kind: Kind) : State()
    }
    internal var state: State = State.Presenting
        private set
    internal val isFlying get() = (state as? State.Flying)?.t?.let { it < 0.45f } == true
    private var shown: Transform? = null
    private var shownTarget: Position? = null
    private var native: CameraGestureDetector.CameraManipulator? = null
    private var previousNative: Pose? = null
    private var hit: Position? = null
    private var width = 1
    private var height = 1
    private var lastPublished: Float? = null
    private var lastExternal: Float? = null
    private var framing = Pose(homeEye(), homeTarget())
    private var homeDirC = (homeEye() - homeTarget()) / length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
    private var framingFrom = framing
    private var framingGoal = framing
    private var framingTime = 0.45f
    private val fit get() = framing.k
    private fun canonical(p: Pose) = Pose((p.eye - framing.target) / fit, (p.target - framing.target) / fit)
    private fun world(p: Pose) = Pose(framing.target + p.eye * fit, framing.target + p.target * fit)
    private fun home() = Pose(homeDirC, Position(0f))
    private fun transform(p: Pose) = Transform(lookAt(p.eye, p.target, Float3(0f, 1f, 0f)))
    private fun picture(): Pose {
        val t = shown ?: source().getTransform().also { shown = it }
        val pivot = shownTarget ?: (t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget()))
        return Pose(t.position, pivot)
    }
    private fun publish(value: Float?) {
        if (value != lastPublished) {
            lastPublished = value
            onDistanceChange(value)
        }
    }
    private fun makeNative(p: Pose) {
        previousNative = p
        native = userFactory(p.eye, p.target, 1f).also { it.setViewport(width, height) }
    }
    fun touch(event: MotionEvent, result: HitResult?): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> down(result?.getPoint()?.let { Position(it.x, it.y, it.z) })
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> up()
        }
        return false
    }
    internal fun down(point: Position? = null) { hit = point; stopInertia() }
    internal fun up() = Unit

    /** Called synchronously by the subject chip, before the screen changes its model. */
    fun modelChanged(policy: ViewerModelPolicy) {
        if (policy == ViewerModelPolicy.AuthoredEntrance) resetContent()
    }
    fun resetContent() {
        val start = shown?.position
        native = null
        state = State.Presenting
        homeDirC = (homeEye() - homeTarget()) / length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
        hit = null
        onAuthoredEntrance(start)
        publish(null)
    }
    fun resumeSource() {
        (source() as? io.github.sceneview.demo.ContinuousCameraManipulator)?.forget()
        fly(canonical(picture()), Kind.ToSource)
    }
    fun resumeScriptedSource() = resumeSource()
    fun recenter() {
        onInteraction()
        onGesture()
        fly(home(), Kind.Home)
    }
    private fun fly(to: Pose, kind: Kind) {
        state = State.Flying(canonical(picture()), to, 0f, kind)
        native = null
        if (!animationsEnabled()) finish(to, kind)
    }
    private fun finish(to: Pose, kind: Kind) {
        state = when (kind) {
            Kind.CloseUp -> State.Free(to)
            Kind.Home -> State.AtHome
            Kind.ToSource -> State.Presenting
        }
        val p = world(to)
        shown = transform(p); shownTarget = p.target
        publish(if (state is State.Free) to.k * fit else null)
    }
    private fun takeControl() {
        val p = canonical(picture())
        onGesture()
        if (state !is State.Free) state = State.Free(p)
        if (native == null) makeNative((state as State.Free).pose)
    }
    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
        val p = picture()
        onGesture()
        val close = zoomIn && shouldCloseUp(length(p.eye - p.target), length(homeEye() - homeTarget()), length(p.target - homeTarget()))
        val target = hit ?: modelCenter()
        // A programmed destination respects the screen bounds (showroom roof, elevation floor); only the
        // pose inherited when entering Free is left unbounded.
        val to = if (close) canonical(Pose(constrainEye(target + (p.eye - target) * 0.5f, target), target)) else home()
        onDecision(close, length(p.eye - p.target), to.k * fit, world(to).target)
        fly(to, if (close) Kind.CloseUp else Kind.Home)
    }
    fun currentTarget(): Position = shownTarget ?: picture().target
    fun restorePose(eye: Position, target: Position) {
        val p = canonical(Pose(eye, target))
        state = State.Free(p); native = null
        shown = transform(Pose(eye, target)); shownTarget = target
    }
    internal data class Snapshot(
        val state: State, val framing: Pose, val from: Pose, val goal: Pose, val time: Float,
        val shown: Transform?, val target: Position?, val published: Float?, val external: Float?,
        val entrance: ViewerEntranceSeed?, val homeDirection: Position,
    )
    internal fun snapshot() = Snapshot(state, framing, framingFrom, framingGoal, framingTime, shown, shownTarget,
        lastPublished, lastExternal, (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.let(::captureViewerEntrance), homeDirC)
    internal fun restore(snapshot: Snapshot) {
        framing = snapshot.framing; framingFrom = snapshot.from; framingGoal = snapshot.goal; framingTime = snapshot.time
        homeDirC = snapshot.homeDirection
        lastPublished = snapshot.published; lastExternal = snapshot.external
        onDistanceChange(snapshot.published)
        snapshot.entrance?.let { seed ->
            (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.let { restoreViewerEntrance(it, seed) }
        }
        state = snapshot.state; shown = snapshot.shown; shownTarget = snapshot.target
        native = null
    }
    private fun slideFraming(dt: Float) {
        val live = Pose(homeEye(), homeTarget())
        if (state == State.Presenting) homeDirC = (live.eye - live.target) / live.k
        if (framingAlreadyEased() && framingTime >= 0.45f) {
            framing = live; framingFrom = live; framingGoal = live
            return
        }
        if (length(live.eye - framingGoal.eye) + length(live.target - framingGoal.target) > 1e-5f) {
            framingFrom = framing; framingTime = 0f
            framingGoal = live

        }
        framingTime = (framingTime + dt).coerceAtMost(0.45f)
        val t = ViewerOpeningMove.easing.transform(framingTime / 0.45f)
        framing = Pose(framingFrom.eye + (live.eye - framingFrom.eye) * t,
            framingFrom.target + (live.target - framingFrom.target) * t)
    }
    override fun getTransform(): Transform {
        val external = distanceOverride()
        if (external != lastExternal) {
            lastExternal = external
            if (external != null && external > 0f && external != lastPublished) {
                val k = (external / fit).coerceIn(minZoomFactor, maxZoomFactor)
                when (val s = state) {
                    is State.Flying -> state = s.copy(from = canonical(picture()), to = s.to.distance(k), t = 0f)
                    else -> {
                        val p = (if (s is State.Free) s.pose else canonical(picture())).distance(k)
                        onGesture()
                        if (s is State.Free && native != null) {
                            // Feed the SDK its own pinch algebra, retaining its native orbit/pan.
                            val before = s.pose.k
                            var lo = 0.0001f; var hi = 100000f
                            repeat(40) {
                                val mid = (lo + hi) * 0.5f
                                val value = io.github.sceneview.gesture.zoomedDistanceForPinch(before, 100f, mid, minZoomFactor, maxZoomFactor)
                                if (value > k) lo = mid else hi = mid
                            }
                            native?.scrollBegin(0, 0, 100f)
                            native?.scrollUpdate(0, 0, 100f, (lo + hi) * 0.5f)
                            native?.scrollEnd(); native?.stopInertia()
                            previousNative = null
                        } else native = null
                        state = State.Free(p)
                    }
                }
            }
        }
        val p = when (val s = state) {
            State.Presenting -> {
                val t = source().getTransform()
                val target = t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget())
                shown = t; shownTarget = target; publish(null)
                return t
            }
            State.AtHome -> world(home())
            is State.Free -> {
                val leaf = native
                val next = (leaf as? ViewerCanonicalPose)?.canonicalPose() ?: leaf?.getTransform()?.let {
                    Pose(it.position, it.position - Position(it.z.x, it.z.y, it.z.z) * s.pose.k)
                } ?: s.pose
                // Apply the bound correction only as far as the native gesture actually moved.
                // An inherited pose below the band remains continuous on its first tiny delta.
                val previous = previousNative ?: next
                val delta = length(next.eye - previous.eye) + length(next.target - previous.target)
                previousNative = next
                val worldPose = world(next)
                val bounded = (constrainEye(worldPose.eye, worldPose.target) - framing.target) / fit
                val correction = bounded - next.eye
                val amount = length(correction)
                val eye = if (delta <= 1e-7f) s.pose.eye else if (delta > 1e-7f && amount > 1e-7f) next.eye + correction * (delta / amount).coerceAtMost(1f) else next.eye
                val target = if (delta <= 1e-7f) s.pose.target else next.target
                val ray = eye - target
                val pose = Pose(target + ray * (next.k / length(ray).coerceAtLeast(1e-4f)), target)
                state = State.Free(pose)
                world(pose)
            }
            is State.Flying -> {
                val to = when (s.kind) {
                    Kind.Home -> home()
                    Kind.ToSource -> {
                        val t = source().getTransform()
                        canonical(Pose(t.position, t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget())))
                    }
                    Kind.CloseUp -> s.to
                }
                val goal = orbitFramingOf(to.eye, to.target)
                val offset = orbitFramingOffset(orbitFramingOf(s.from.eye, s.from.target), goal)
                val frame = goal.offsetBy(offset, 1f - ViewerOpeningMove.easing.transform((s.t / 0.45f).coerceIn(0f, 1f)))
                if (s.t >= 0.45f) finish(to, s.kind)
                world(Pose(frame.eye(), frame.pivot))
            }
        }
        shown = transform(p); shownTarget = p.target
        publish(if (state is State.Free || state is State.Flying) length(p.eye - p.target) else null)
        return shown!!
    }
    override val isFrameActive: Boolean get() = isFlying || framingTime < 0.45f || when (state) {
        State.Presenting -> source().isFrameActive
        is State.Free -> native?.isFrameActive == true
        else -> false
    }
    override fun setViewport(width: Int, height: Int) {
        this.width = width; this.height = height
        source().setViewport(width, height); native?.setViewport(width, height)
    }
    override fun update(deltaTime: Float) {
        val dt = ViewerOpeningMove.step(deltaTime)
        slideFraming(dt)
        when (val s = state) {
            is State.Flying -> { if (s.kind == Kind.ToSource) source().update(deltaTime); state = s.copy(t = s.t + dt) }
            is State.Free -> native?.update(deltaTime)
            State.Presenting -> source().update(deltaTime)
            State.AtHome -> Unit
        }
    }
    override fun stopInertia() { onInteraction(); native?.stopInertia() }
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) { takeControl(); native?.grabBegin(x, y, strafe) }
    override fun grabUpdate(x: Int, y: Int) { native?.grabUpdate(x, y) }
    override fun grabEnd() { native?.grabEnd() }
    override fun scrollBegin(x: Int, y: Int, separation: Float) { takeControl(); native?.scrollBegin(x, y, separation) }
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) { native?.scrollUpdate(x, y, prevSeparation, currSeparation) }
    override fun scrollEnd() { native?.scrollEnd() }
}

/** The SDK tracks the exact orbit radius, but does not expose it publicly yet.
 * Keep this compatibility bridge sample-local; never infer dolly from eye translation.
 */
private class CanonicalNativeCamera(eye: Position, target: Position, min: Float, max: Float) :
    CameraGestureDetector.DefaultCameraManipulator(eyePosition = eye, targetPosition = target), ViewerCanonicalPose {
    companion object {
        private val radius = CameraGestureDetector.DefaultCameraManipulator::class.java
            .getDeclaredField("orbitDistance").also { it.isAccessible = true }
    }
    init { minZoomDistanceFactor = min / length(eye - target); maxZoomDistanceFactor = max / length(eye - target) }
    override fun canonicalPose(): ViewerDoubleTapCamera.Pose {
        val t = getTransform()
        val k = radius.getFloat(this).coerceAtLeast(1e-4f)
        return ViewerDoubleTapCamera.Pose(t.position, t.position - Position(t.z.x, t.z.y, t.z.z) * k)
    }
}

/** Sample compatibility bridge until EntranceCameraManipulator accepts an explicit start pose. */
internal data class ViewerEntranceSeed(val eye: Position?, val hold: Float?)
private object ViewerEntranceFields {
    val eye = io.github.sceneview.demo.EntranceCameraManipulator::class.java
        .getDeclaredField("flightStartEye").also { it.isAccessible = true }
    val hold = io.github.sceneview.demo.EntranceCameraManipulator::class.java
        .getDeclaredField("recenterHoldProgress").also { it.isAccessible = true }
}
internal fun captureViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator) =
    ViewerEntranceSeed(ViewerEntranceFields.eye.get(source) as Position?, ViewerEntranceFields.hold.get(source) as Float?)

internal fun restoreViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator, seed: ViewerEntranceSeed) {
    ViewerEntranceFields.eye.set(source, seed.eye)
    ViewerEntranceFields.hold.set(source, seed.hold)
}
internal fun seedViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator, eye: Position?) {
    source.startOver()
    restoreViewerEntrance(source, ViewerEntranceSeed(eye, if (eye != null) 1f else null))
}

@Composable
internal fun rememberViewerDoubleTap(
    screen: String,
    source: CameraGestureDetector.CameraManipulator,
    homeEye: () -> Position,
    homeTarget: () -> Position,
    key: Any?,
    modelPolicy: ViewerModelPolicy = ViewerModelPolicy.AuthoredEntrance,
    framingAlreadyEased: Boolean = false,
    onAuthoredEntrance: (Position?) -> Unit = {},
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
    val entrance = rememberUpdatedState(onAuthoredEntrance)
    val eased = rememberUpdatedState(framingAlreadyEased)
    val camera = remember {
        ViewerDoubleTapCamera({ liveSource.value }, { eye.value() }, { target.value() },
            { center.value ?: target.value() }, { distance.value }, { changed.value(it) }, { e, t -> constrain.value(e, t) },
            onInteraction = { interaction.value() },
            onGesture = { gesture.value() },
            minZoomFactor = minZoomFactor, maxZoomFactor = maxZoomFactor,
            framingAlreadyEased = { eased.value }, onAuthoredEntrance = { entrance.value(it) },
            onDecision = { close, before, after, pivot ->
                traceDoubleTap(screenName.value, close, before, after, pivot)
            })
    }
    val content = remember { arrayOf(key) }
    SideEffect {
        if (content[0] != key) {
            content[0] = key
            if (modelPolicy == ViewerModelPolicy.AuthoredEntrance) camera.resetContent()
        }
    }
    return camera
}
