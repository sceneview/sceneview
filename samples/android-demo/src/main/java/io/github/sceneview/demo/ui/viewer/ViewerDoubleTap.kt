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
import io.github.sceneview.demo.ContinuousCameraManipulator

/** How long a source eases a cut: the turntable glides a framing change over this. */
private const val PRESENTED_GLIDE = ContinuousCameraManipulator.DEFAULT_CUT_BLEND_MILLIS / 1000f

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
    private val contentReady: () -> Boolean = { true },
    // True when the source's Presenting picture is always the screen's starting view (Explore's
    // turntable). Scripted shots (Animation) and authored entrances keep the table's decision.
    private val presentsStartingView: () -> Boolean = { false },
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
        data class Free(val pose: Pose, val previousNative: Pose? = null, val pendingDistance: Float? = null, val authoredDistance: Boolean = false) : State()
        data class Flying(val from: Pose, val to: Pose, val t: Float, val kind: Kind, val distanceEdited: Boolean = false, val awaitingContent: Boolean = false, val waitTime: Float = 0f) : State()
    }
    internal var state: State = State.Presenting
        private set
    internal val isFlying get() = (state as? State.Flying)?.t?.let { it < 0.45f } == true
    private var shown: Transform? = null
    private var shownTarget: Position? = null
    private var modelPicture: Pose? = null
    // The empty-stage callbacks return provisional values during an HD swap.
    private var lastModelCenter: Position? = null
    private var firstFramingApplied = contentReady()
    private var native: CameraGestureDetector.CameraManipulator? = null
    private data class Drag(val x: Int, val y: Int, val strafe: Boolean)
    private var drag: Drag? = null
    private var hit: Position? = null
    private var width = 1
    private var height = 1
    private var lastPublished: Float? = null
    private var lastExternal: Float? = null
    private var framing = Pose(homeEye(), homeTarget())
    private var framingFrom = framing
    private var framingGoal = framing
    private var framingTime = 0.45f
    private val fit get() = framing.k
    // In Presenting F takes a live framing change at once, but the source (Explore's turntable)
    // eases towards it on its own. For that glide the double-tap decision also reads the framing
    // the source is still showing (design, "Suite de #5486", point 4).
    // The window lasts as long as the source's own cut blend, and it opens only if the source was
    // showing its starting view when the framing changed (never from a scripted shot).
    private var presentedFraming: Pose? = null
    private var presentedAge = PRESENTED_GLIDE
    private fun canonical(p: Pose) = Pose((p.eye - framing.target) / fit, (p.target - framing.target) / fit)
    private fun world(p: Pose) = Pose(framing.target + p.eye * fit, framing.target + p.target * fit)
    // The starting view in canonical space, read from F: AtHome renders exactly F, and a change of
    // the live starting direction glides with F instead of cutting (design, AtHome row).
    private fun home() = Pose((framing.eye - framing.target) / fit, Position(0f))
    private fun transform(p: Pose) = Transform(lookAt(p.eye, p.target, Float3(0f, 1f, 0f)))
    private fun picture(): Pose {
        val t = shown ?: source().getTransform().also { shown = it }
        val pivot = shownTarget ?: (t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget()))
        return Pose(t.position, pivot)
    }
    private fun publish(value: Float?) {
        if (value != lastPublished && (value == null || lastPublished == null || kotlin.math.abs(value - lastPublished!!) > 1e-6f * fit)) {
            lastPublished = value
            onDistanceChange(value)
        }
    }
    private fun nativePose(leaf: CameraGestureDetector.CameraManipulator, k: Float): Pose =
        (leaf as? ViewerCanonicalPose)?.canonicalPose() ?: leaf.getTransform().let {
            Pose(it.position, it.position - Position(it.z.x, it.z.y, it.z.z) * k)
        }
    private fun makeNative(p: Pose) {
        state = State.Free(p, previousNative = p)
        native = userFactory(p.eye, p.target, 1f).also { it.setViewport(width, height) }
    }
    fun touch(event: MotionEvent, result: HitResult?): Boolean {
        applyFirstFraming()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> down(result?.getPoint()?.let { Position(it.x, it.y, it.z) })
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> up()
        }
        return false
    }
    internal fun down(point: Position? = null) { applyFirstFraming(); hit = point; stopInertia() }
    internal fun up() = Unit

    /** Called synchronously by the subject chip, before the screen changes its model. */
    fun modelChanged(policy: ViewerModelPolicy) {
        if (policy == ViewerModelPolicy.AuthoredEntrance) {
            (state as? State.Free)?.let { state = it.copy(pendingDistance = null) }
            resetContent()
            (state as? State.Flying)?.let { state = it.copy(awaitingContent = true) }
        }
    }
    /** The first loaded subject has no previous authored view to fly out of. */
    internal fun contentChanged(previousKey: Any?) {
        if (!contentReady()) {
            modelPicture?.let { last ->
                // A real null key must not hand the camera to an empty-stage source.
                shown = transform(last); shownTarget = last.target
                val pose = canonical(last)
                state = State.Flying(pose, pose, 0f, Kind.ToSource, awaitingContent = true)
                native = null
            }
            return
        }
        if (modelPicture == null) {
            // Provisional pictures are not an authored departure, even through a null key.
            shown = null; shownTarget = null
            onAuthoredEntrance(null)
        } else if (previousKey != null || state != State.Presenting) {
            resetContent()
        }
    }
    fun resetContent() {
        // A pre-load absolute distance belongs to the first real model, including its key change.
        if ((state as? State.Free)?.pendingDistance != null) return
        if (!contentReady()) return
        val start = picture()
        hit = null
        (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.startOver()
        onAuthoredEntrance(homeTarget() + start.eye - start.target)
        fly(canonical(start), Kind.ToSource)
    }

    fun resumeSource() {
        (source() as? io.github.sceneview.demo.ContinuousCameraManipulator)?.forget()
        fly(canonical(picture()), Kind.ToSource)
    }
    fun resumeScriptedSource() = resumeSource()
    fun recenter() {
        applyFirstFraming()
        onInteraction()
        onGesture()
        fly(home(), Kind.Home)
    }
    private fun boundedDestination(p: Pose): Pose {
        val sized = p.distance(p.k.coerceIn(minZoomFactor, maxZoomFactor))
        val w = world(sized)
        return canonical(Pose(constrainEye(w.eye, w.target), w.target))
            .distance(sized.k)
    }
    private fun fly(to: Pose, kind: Kind) {
        val destination = if (kind == Kind.ToSource) to else boundedDestination(to)
        state = State.Flying(canonical(picture()), destination, 0f, kind)
        native = null
        if (!animationsEnabled()) finish(destination, kind)
    }
    private fun finish(to: Pose, kind: Kind, distanceEdited: Boolean = false) {
        state = when (kind) {
            Kind.CloseUp -> State.Free(to)
            Kind.Home -> if (distanceEdited) State.Free(to) else State.AtHome
            Kind.ToSource -> if (distanceEdited) State.Free(to) else State.Presenting
        }
        val p = world(to)
        shown = transform(p); shownTarget = p.target
        publish(if (state is State.Free) to.k * fit else null)
    }
    private fun takeControl() {
        applyFirstFraming()
        val p = if (modelPicture == null && contentReady() && state !is State.Free) home() else canonical(picture())
        onGesture()
        if (state !is State.Free) state = State.Free(p)
        else state = (state as State.Free).copy(pendingDistance = null, authoredDistance = false)
        if (native == null) makeNative((state as State.Free).pose)
    }
    override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
        applyFirstFraming()
        val p = picture()
        onGesture()
        // Decide against the F that AtHome renders, not the live framing it is still gliding towards.
        // In Presenting, while the source still eases a framing change, the framing it shows counts too.
        val distance = length(p.eye - p.target)
        val shownFraming = presentedFraming?.takeIf { state == State.Presenting && presentedAge < PRESENTED_GLIDE }
        // Mid-glide the source sits between the two starting views: any distance between them,
        // within the usual 10 %, is still its starting view.
        val glide = shownFraming?.let {
                distance in minOf(it.k, fit) * 0.9f..maxOf(it.k, fit) * 1.1f &&
                    length(p.target - it.target) <= length(framing.target - it.target) + fit * 0.01f
            } == true
        val close = zoomIn && (shouldCloseUp(distance, fit, length(p.target - framing.target)) || glide)
        val empty = !contentReady() && modelPicture != null
        val target = hit ?: if (empty) (lastModelCenter ?: framing.target) else modelCenter()
        // CloseUp and Home are calculated destinations and respect the screen bounds.
        // ToSource follows the authored source without these constraints.
        // Mid-glide the distance in transit is not the starting view: aim at half of the new one.
        val ray = (if (empty) p.eye - p.target else p.eye - target).let {
            if (glide && close) it * (fit / length(it).coerceAtLeast(1e-4f)) else it
        }
        val to = boundedDestination(if (close) canonical(Pose(target + ray * 0.5f, target)) else home())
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
        val entrance: ViewerEntranceSeed?, val modelPicture: Pose?, val firstFramingApplied: Boolean,
        val modelCenter: Position?,
    )
    internal fun snapshot() = Snapshot(state, framing, framingFrom, framingGoal, framingTime, shown, shownTarget,
        lastPublished, lastExternal, (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.let(::captureViewerEntrance),
        modelPicture, firstFramingApplied, lastModelCenter)
    internal fun restore(snapshot: Snapshot) {
        framing = snapshot.framing; framingFrom = snapshot.from; framingGoal = snapshot.goal; framingTime = snapshot.time
        lastPublished = snapshot.published; lastExternal = snapshot.external
        onDistanceChange(snapshot.published)
        snapshot.entrance?.let { seed ->
            (source() as? io.github.sceneview.demo.EntranceCameraManipulator)?.let { restoreViewerEntrance(it, seed) }
        }
        modelPicture = snapshot.modelPicture; firstFramingApplied = snapshot.firstFramingApplied
        lastModelCenter = snapshot.modelCenter
        state = snapshot.state
        shown = snapshot.shown; shownTarget = snapshot.target
        native = null
    }
    private fun slideFraming(dt: Float) {
        if (!contentReady() && modelPicture != null) return
        val live = Pose(homeEye(), homeTarget())
        if (state == State.Presenting || framingAlreadyEased()) {
            if (state == State.Presenting && length(live.eye - framing.eye) + length(live.target - framing.target) > 1e-5f) {
                val open = presentedFraming != null && presentedAge < PRESENTED_GLIDE
                // A second change inside an open window keeps its origin: the source is still in transit.
                val atStart = presentsStartingView() && (open || picture().let {
                    shouldCloseUp(length(it.eye - it.target), framing.k, length(it.target - framing.target))
                })
                presentedFraming = if (!atStart) null else if (open) presentedFraming else framing
                presentedAge = if (atStart) 0f else PRESENTED_GLIDE
            } else presentedAge = (presentedAge + dt).coerceAtMost(PRESENTED_GLIDE)
            framing = live; framingFrom = live; framingGoal = live; framingTime = 0.45f
            return
        }
        presentedAge = PRESENTED_GLIDE
        if (length(live.eye - framingGoal.eye) + length(live.target - framingGoal.target) > 1e-5f) {
            framingFrom = framing; framingTime = 0f
            framingGoal = live

        }
        framingTime = (framingTime + dt).coerceAtMost(0.45f)
        val t = ViewerOpeningMove.easing.transform(framingTime / 0.45f)
        framing = Pose(framingFrom.eye + (live.eye - framingFrom.eye) * t,
            framingFrom.target + (live.target - framingFrom.target) * t)
    }
    /** The empty stage has no authored pose to leave: rebase once, before any new input. */
    private fun applyFirstFraming() {
        if (!contentReady() || firstFramingApplied) return
        val provisional = orbitFramingOf(framing.eye, framing.target)
        // A close-up decided on the empty stage had no subject: re-base it like Free, from the
        // pose the user tapped from, i.e. their gesture only (design, "Premier cadrage réel" 2;
        // review 13: 1.04 m under the floor).
        (state as? State.Flying)?.takeIf { it.kind == Kind.CloseUp }?.let {
            state = State.Free(it.from)
            native = null
        }
        val free = state as? State.Free
        // Home keeps its phase and destination; only its provisional departure is rebased.
        val homeFlight = (state as? State.Flying)?.takeIf { it.kind == Kind.Home }
        val departure = free?.pose ?: homeFlight?.from
        val offset = departure?.let { pose ->
            val current = orbitFramingOf(pose.eye, pose.target)
            val pending = native?.let { leaf ->
                val next = nativePose(leaf, pose.k)
                val previous = free?.previousNative ?: pose
                orbitFramingOffset(orbitFramingOf(next.eye, next.target), orbitFramingOf(previous.eye, previous.target))
            }
            orbitFramingOffset(if (pending == null) current else current.offsetBy(pending, 1f), provisional)
        }
        firstFramingApplied = true
        framing = Pose(homeEye(), homeTarget())
        framingFrom = framing; framingGoal = framing; framingTime = 0.45f
        if (free?.pendingDistance == null && offset != null) {
            val real = orbitFramingOf(home().eye, home().target).offsetBy(
                offset.copy(pivot = Position(0f), distanceScale = 1f), 1f,
            )
            val pose = boundedDestination(Pose(real.eye(), real.pivot))
            state = homeFlight?.copy(from = pose) ?: State.Free(pose)
            if (native != null) {
                makeNative(pose)
                drag?.let { native?.grabBegin(it.x, it.y, it.strafe) }
            }
            val p = world(pose)
            shown = transform(p); shownTarget = p.target
        }
    }
    override fun getTransform(): Transform {
        applyFirstFraming()
        val external = distanceOverride()
        if (external != lastExternal) {
            lastExternal = external
            if (external != null && external > 0f && external != lastPublished) {
                val distanceFit = if ((state as? State.Flying)?.awaitingContent == true) fit
                    else length(homeEye() - homeTarget()).coerceAtLeast(1e-4f)
                val k = (external / distanceFit).coerceIn(minZoomFactor, maxZoomFactor)
                when (val s = state) {
                    is State.Flying -> {
                        val edited = boundedDestination((if (s.awaitingContent) canonical(picture()) else s.to).distance(k))
                        state = s.copy(from = canonical(picture()), to = edited, t = 0f, distanceEdited = true)
                    }
                    else -> {
                        val p = (if (s is State.Free) s.pose else canonical(picture())).distance(k)
                        onGesture()
                        if (s is State.Free && native != null) {
                            // Feed the SDK its pinch algebra, retaining orbit, pan and allocation.
                            var lo = 0.0001f; var hi = 100000f
                            repeat(40) {
                                val mid = (lo + hi) * 0.5f
                                val value = io.github.sceneview.gesture.zoomedDistanceForPinch(s.pose.k, 100f, mid, minZoomFactor, maxZoomFactor)
                                if (value > k) lo = mid else hi = mid
                            }
                            native?.scrollBegin(0, 0, 100f)
                            native?.scrollUpdate(0, 0, 100f, (lo + hi) * 0.5f)
                            native?.scrollEnd(); native?.stopInertia()
                        }
                        state = State.Free(p, previousNative = native?.let { nativePose(it, p.k) },
                            pendingDistance = external.takeUnless { contentReady() },
                            authoredDistance = !contentReady())
                    }
                }
            }
        }
        val p = when (val s = state) {
            State.Presenting -> {
                val t = source().getTransform()
                val target = t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget())
                shown = t; shownTarget = target; publish(null)
                if (contentReady()) { modelPicture = Pose(t.position, target); lastModelCenter = modelCenter() }
                return t
            }
            is State.AtHome -> world(home())
            is State.Free -> {
                val leaf = native
                val next = leaf?.let { nativePose(it, s.pose.k) } ?: s.previousNative ?: s.pose
                // Accumulate the native orbit/pan/zoom delta on the bounded rendered pose.
                // The native leaf may continue past a screen bound for the whole drag.
                val previous = s.previousNative ?: next
                val delta = orbitFramingOffset(orbitFramingOf(next.eye, next.target), orbitFramingOf(previous.eye, previous.target))
                val accumulated = orbitFramingOf(s.pose.eye, s.pose.target).offsetBy(delta, 1f)
                val candidate = Pose(accumulated.eye(), accumulated.pivot)
                val w = world(candidate)
                val bounded = canonical(Pose(constrainEye(w.eye, w.target), w.target)).distance(candidate.k)
                val movement = length(next.eye - previous.eye) + length(next.target - previous.target)
                val oldWorld = world(s.pose)
                val wasBounded = length(constrainEye(oldWorld.eye, oldWorld.target) - oldWorld.eye) < 1e-5f
                // Leave an inherited pose outside the band until a gesture moves toward it.
                // A horizontal gesture must not add elevation, and moving away cannot worsen it.
                val previousElevation = orbitFramingOf(s.pose.eye, s.pose.target).elevation
                val boundedElevation = orbitFramingOf(bounded.eye, bounded.target).elevation
                val eye = when {
                    movement <= 1e-7f -> s.pose.eye
                    wasBounded -> bounded.eye
                    length(bounded.eye - candidate.eye) > 1e-7f -> accumulated.copy(
                        elevation = accumulated.elevation.coerceIn(
                            minOf(previousElevation, boundedElevation), maxOf(previousElevation, boundedElevation)),
                    ).eye()
                    else -> candidate.eye
                }
                val moved = if (movement <= 1e-7f) s.pose else Pose(eye, candidate.target)
                // An inherited source radius may be outside the user band. Only a zoom
                // delta towards the band can bring it back; orbit must retain that radius.
                val k = when {
                    s.pendingDistance != null -> (s.pendingDistance / fit).coerceIn(minZoomFactor, maxZoomFactor)
                    s.pose.k > maxZoomFactor + 1e-5f -> moved.k.coerceIn(maxZoomFactor, s.pose.k)
                    s.pose.k < minZoomFactor - 1e-5f -> moved.k.coerceIn(s.pose.k, minZoomFactor)
                    else -> moved.k.coerceIn(minZoomFactor, maxZoomFactor)
                }
                val pose = if (s.authoredDistance && contentReady()) {
                    val t = source().getTransform()
                    Pose((t.position - homeTarget()) / length(t.position - homeTarget()), Position(0f)).distance(k)
                } else moved.distance(k)
                val entering = s.authoredDistance && (!contentReady() || viewerEntranceProgress(source()) < 1f)
                state = s.copy(pose = pose, previousNative = if (leaf == null) s.previousNative else next,
                    pendingDistance = s.pendingDistance.takeUnless { contentReady() && framingTime >= 0.45f && !entering },
                    authoredDistance = entering)
                world(pose)
            }
            is State.Flying -> {
                if (s.awaitingContent && !s.distanceEdited) {
                    publish(length(picture().eye - picture().target))
                    return shown ?: transform(picture())
                }
                val to = when (s.kind) {
                    Kind.Home -> if (s.distanceEdited) s.to else boundedDestination(home())
                    Kind.ToSource -> if (s.awaitingContent) s.to else {
                        val t = source().getTransform()
                        val target = t.position - Position(t.z.x, t.z.y, t.z.z) * length(t.position - homeTarget())
                        val destination = canonical(Pose(t.position, target))
                        if (s.distanceEdited) destination.distance(s.to.k) else destination
                    }
                    Kind.CloseUp -> s.to
                }
                val goal = orbitFramingOf(to.eye, to.target)
                val offset = orbitFramingOffset(orbitFramingOf(s.from.eye, s.from.target), goal)
                val frame = goal.offsetBy(offset, 1f - ViewerOpeningMove.easing.transform((s.t / 0.45f).coerceIn(0f, 1f)))
                if (s.t >= 0.45f) finish(to, s.kind, s.distanceEdited)
                world(Pose(frame.eye(), frame.pivot))
            }
        }
        shown = transform(p); shownTarget = p.target
        if (contentReady()) { modelPicture = p; lastModelCenter = modelCenter() }
        publish(if (state is State.Free || state is State.Flying) length(p.eye - p.target) else null)
        return shown!!
    }
    override val isFrameActive: Boolean get() = isFlying || framingTime < 0.45f || when (state) {
        State.Presenting -> source().isFrameActive
        is State.Free -> native?.isFrameActive == true || ((state as State.Free).authoredDistance && contentReady())
        else -> false
    }
    override fun setViewport(width: Int, height: Int) {
        this.width = width; this.height = height
        source().setViewport(width, height); native?.setViewport(width, height)
    }
    override fun update(deltaTime: Float) {
        val dt = ViewerOpeningMove.step(deltaTime)
        applyFirstFraming()
        slideFraming(dt)
        when (val s = state) {
            is State.Flying -> {
                if (s.kind == Kind.ToSource) {
                    source().update(deltaTime)
                }
                if (s.awaitingContent && s.waitTime + dt >= 1.5f - 1e-6f) {
                    // A missing model must not keep the render loop awake indefinitely.
                    state = State.Free(canonical(picture()))
                    framingTime = 0.45f
                } else state = s.copy(t = if (s.awaitingContent && !s.distanceEdited) 0f else s.t + dt,
                    waitTime = if (s.awaitingContent) s.waitTime + dt else s.waitTime)
            }
            is State.Free -> {
                native?.update(deltaTime)
                if (s.authoredDistance) source().update(deltaTime)
            }
            State.Presenting -> source().update(deltaTime)
            is State.AtHome -> Unit
        }
    }
    override fun stopInertia() { onInteraction(); native?.stopInertia() }
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) { takeControl(); drag = Drag(x, y, strafe); native?.grabBegin(x, y, strafe) }
    override fun grabUpdate(x: Int, y: Int) { applyFirstFraming(); native?.grabUpdate(x, y); drag = drag?.copy(x = x, y = y) }
    override fun grabEnd() { native?.grabEnd(); drag = null }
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
    val progress = io.github.sceneview.demo.EntranceCameraManipulator::class.java
        .getDeclaredField("progress").also { it.isAccessible = true }
    val hold = io.github.sceneview.demo.EntranceCameraManipulator::class.java
        .getDeclaredField("recenterHoldProgress").also { it.isAccessible = true }
}
internal fun captureViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator) =
    ViewerEntranceSeed(ViewerEntranceFields.eye.get(source) as Position?, ViewerEntranceFields.hold.get(source) as Float?)

internal fun restoreViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator, seed: ViewerEntranceSeed) {
    ViewerEntranceFields.eye.set(source, seed.eye)
    ViewerEntranceFields.hold.set(source, seed.hold)
}
@Suppress("UNCHECKED_CAST")
private fun viewerEntranceProgress(source: CameraGestureDetector.CameraManipulator): Float =
    if (source is io.github.sceneview.demo.EntranceCameraManipulator)
        (ViewerEntranceFields.progress.get(source) as () -> Float)() else 1f

/** Seed only the authored source's eye; Flying owns continuity of both eye and gaze. */
internal fun seedViewerEntrance(source: io.github.sceneview.demo.EntranceCameraManipulator, eye: Position?) {
    if (eye != null && captureViewerEntrance(source).eye != null) return
    source.startOver()
    // Never wait for progress to drop: home and QA progress may stay at one forever.
    restoreViewerEntrance(source, ViewerEntranceSeed(eye, null))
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
    contentReady: Boolean = key != null,
    presentsStartingView: Boolean = false,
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
    val ready = rememberUpdatedState(contentReady)
    val startingView = rememberUpdatedState(presentsStartingView)
    // The controller can fly from the previous model even when the new source is at rest.
    val motionEnabled = rememberUpdatedState(viewerOpeningMoveEnabled())
    val camera = remember {
        ViewerDoubleTapCamera({ liveSource.value }, { eye.value() }, { target.value() },
            { center.value ?: target.value() }, { distance.value }, { changed.value(it) }, { e, t -> constrain.value(e, t) },
            onInteraction = { interaction.value() },
            onGesture = { gesture.value() },
            animationsEnabled = { motionEnabled.value && ValueAnimator.areAnimatorsEnabled() },
            minZoomFactor = minZoomFactor, maxZoomFactor = maxZoomFactor,
            framingAlreadyEased = { eased.value }, contentReady = { ready.value }, presentsStartingView = { startingView.value }, onAuthoredEntrance = { entrance.value(it) },
            onDecision = { close, before, after, pivot ->
                traceDoubleTap(screenName.value, close, before, after, pivot)
            })
    }
    val content = remember { arrayOf(key) }
    SideEffect {
        if (content[0] != key) {
            val previousKey = content[0]
            content[0] = key
            if (modelPolicy == ViewerModelPolicy.AuthoredEntrance) camera.contentChanged(previousKey)
        }
    }
    return camera
}
