package io.github.sceneview.demo.ui.viewer

import com.google.android.filament.utils.Manipulator
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.lookAt
import io.github.sceneview.demo.*
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.zoomedDistanceForPinch
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import kotlin.math.*

internal const val REV12_DT = 1f / 60f
private fun rev12NativeHandle(): Manipulator {
    val type = Class.forName("sun.misc.Unsafe")
    val f = type.getDeclaredField("theUnsafe").also { it.isAccessible = true }
    return type.getMethod("allocateInstance", Class::class.java).invoke(f.get(null), Manipulator::class.java) as Manipulator
}
/** Orbit/pan/dolly leaf with the SDK clamp; pitch limited like Filament near the poles. */
internal class Rev12Native(eye: Position, var pivot: Position) : CameraGestureDetector.DefaultCameraManipulator(rev12NativeHandle()), ViewerCanonicalPose {
    override fun canonicalPose() = ViewerDoubleTapCamera.Pose(pivot + dir() * dist, pivot)
    val homeD = length(eye - pivot)
    var dist = homeD
    var yaw = atan2(eye.x - pivot.x, eye.z - pivot.z)
    var pitch = asin(((eye.y - pivot.y) / homeD).coerceIn(-1f, 1f))
    var gx = 0; var gy = 0; var strafe = false
    fun dir() = Position(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch))
    override fun setViewport(width: Int, height: Int) = Unit
    override fun getTransform() = Transform(lookAt(pivot + dir() * dist, pivot, Float3(0f, 1f, 0f)))
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) { gx = x; gy = y; this.strafe = strafe }
    override fun grabUpdate(x: Int, y: Int) {
        val dx = x - gx; val dy = y - gy; gx = x; gy = y
        if (strafe) {
            val right = Position(cos(yaw), 0f, -sin(yaw))
            pivot = pivot + right * (-dx * dist * 0.001f) + Position(0f, dy * dist * 0.001f, 0f)
        } else { yaw -= dx * 0.003f; pitch = (pitch + dy * 0.003f).coerceIn(-1.5f, 1.5f) }
    }
    override fun grabEnd() = Unit
    override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
    override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
        dist = zoomedDistanceForPinch(dist, prevSeparation, currSeparation, homeD * minZoomDistanceFactor, homeD * maxZoomDistanceFactor)
    }
    override fun scrollEnd() = Unit
    override fun update(deltaTime: Float) = Unit
    override fun stopInertia() = Unit
    override val isFrameActive: Boolean get() = false
}
internal fun rev12NativeFactory(min: Float, max: Float): (Position, Position, Float) -> CameraGestureDetector.CameraManipulator = { eye, pivot, _ ->
    // Same bounds as production CanonicalNativeCamera: min / k0, max / k0.
    Rev12Native(eye, pivot).also { val d = length(eye - pivot); it.minZoomDistanceFactor = min / d; it.maxZoomDistanceFactor = max / d }
}
internal class Rev12Frame(val eye: Position, val fwd: Position, val pivot: Position, val ev: String, val state: String, val sourceEye: Position? = null)
internal fun rev12Format(p: Position) = "(%.3f, %.3f, %.3f)".format(p.x, p.y, p.z)
private fun rev12Float(v: Float) = "%.4f".format(v)

internal abstract class Rev12Replay {
    val recs = ArrayList<Rev12Frame>()
    val log = ArrayList<String>()
    var pendingEv = ""
    val post = ArrayList<() -> Unit>()
    abstract val camera: ViewerDoubleTapCamera
    abstract fun pre()
    abstract fun recompose()
    /** The screen source's own eye this frame, read after the controller (side-effect free), to tell its authored motion from a controller cut. */
    open fun sourceEye(): Position? = null
    fun ev(s: String) { pendingEv += "$s;"; log += "t=${recs.size} $s" }
    fun st() = when (val s = camera.state) { is ViewerDoubleTapCamera.State.Flying -> "Flying(${s.kind})"; is ViewerDoubleTapCamera.State.Free -> "Free"; is ViewerDoubleTapCamera.State.AtHome -> "AtHome"; else -> s.toString() }
    open fun tick() {
        pre()
        camera.update(REV12_DT)
        val t = camera.getTransform()
        recs += Rev12Frame(t.position, Position(-t.z.x, -t.z.y, -t.z.z), camera.currentTarget(), pendingEv, st(), sourceEye())
        pendingEv = ""
        recompose()
        val p = ArrayList(post); post.clear(); p.forEach { it() }
    }
    fun run(n: Int) = repeat(n) { tick() }
    fun eye() = recs.last().eye
    fun pivot() = recs.last().pivot
    fun radius() = length(recs.last().eye - recs.last().pivot)
    fun tap() { ev("tap"); camera.down(); camera.stopInertia(); tick(); camera.up(); tick() }
    fun doubleTap(hit: Position? = null, gap: Int = 4) {
        ev("doubleTap(hit=$hit)")
        camera.down(hit); camera.stopInertia(); tick(); camera.up(); run(gap)
        camera.down(hit); camera.stopInertia(); camera.doubleTapZoom(20, 20, true); tick(); camera.up()
    }
    fun twoFinger() { ev("twoFingerTap"); camera.down(); tick(); camera.doubleTapZoom(20, 20, false); camera.up(); tick() }
    fun drag(steps: Int, dx: Int, dy: Int, strafe: Boolean = false) {
        ev("drag($steps,$dx,$dy,strafe=$strafe)")
        camera.down(); camera.stopInertia(); tick()
        camera.grabBegin(500, 500, strafe)
        repeat(steps) { camera.grabUpdate(500 + (it + 1) * dx, 500 + (it + 1) * dy); tick() }
        camera.grabEnd(); camera.up(); tick()
    }
    fun pinch(steps: Int, out: Boolean, rate: Float = 1f) {
        ev("pinch($steps,out=$out)")
        camera.down(); camera.stopInertia(); tick()
        camera.scrollBegin(0, 0, 100f)
        repeat(steps) { camera.scrollUpdate(0, 0, 100f, if (out) 100f - rate else 100f + rate); tick() }
        camera.scrollEnd(); camera.up(); tick()
    }

}


/** One catalogue subject, framed like viewerHomeFraming: fit proportional to size, pitched home. */
internal class Rev12Subject(val name: String, val size: Float, val pitchDeg: Float = 12f, val fitPerSize: Float = 2.4f) {
    val center get() = Position(0f, size / 2f, 0f)
    val fit get() = size * fitPerSize
    val target get() = center + Position(0f, size * 0.03f, 0f)
    val home: Position get() { val p = Math.toRadians(pitchDeg.toDouble()); return target + Position(0f, (fit * sin(p)).toFloat(), (fit * cos(p)).toFloat()) }
    val eyeFloor get() = 0.02f * size
}
/** Section 12a baseline (313da28) wiring of SingleModelSection: the entrance has no distance override, progress is
 *  owner-gated (1 on the home stage), key SideEffect = contentChanged(previous), then the screen SideEffect. */
internal class Rev12ModelReplay(val homeStage: Boolean = false, first: Rev12Subject? = Rev12Subject("chair", 1f), deepLink: Float? = null,
                   val showroom: Boolean = true, val steadyFrames: Int = 5, val preFrames: Int = 3, val qa: Boolean = false) : Rev12Replay() {
    val min = VIEWER_MIN_ZOOM_FACTOR; val max = VIEWER_MAX_ZOOM_FACTOR
    // composed values (what the lambdas read after the last composition)
    var subject: Rev12Subject? = null
    var instance: Any? = null
    var bounds: Any? = null
    var center = Position(0f); var target = Position(0f); var home = Position(0f, 0f, 1.4f)
    var eyeFloor: Float? = null
    var live: Float? = deepLink; var composed: Float? = deepLink
    var ready = false
    var eased = false
    // screen refs
    val keyChanges = mutableListOf<Any?>()
    var composedKey: Any? = null
    var manipulatorInstance: Any? = null; var manipulatorContent: Any? = null; var owner: Any? = null
    var stageHadModel = false
    var entranceProgress = if (homeStage) 1f else 0f
    var modelPresented = false
    var effectWait = -1; var clock = -1f
    var pendingLoad: Rev12Subject? = null; var loadIn = -1
    var framing: (() -> Unit)? = null
    override fun sourceEye(): Position = entrance.getTransform().position
    val entrance = EntranceCameraManipulator(eye = { home }, target = { target },
        progress = { if (homeStage) 1f else if (owner === manipulatorContent) entranceProgress else 0f },
        fitDistance = { subject?.fit ?: 1.4f }, minEyeHeight = { eyeFloor }, minEyeElevationDegrees = 8f)
    val constrain: (Position, Position) -> Position = { eye, pivot ->
        val pitched = clampOrbitEyePitch(eye, pivot)
        eyeFloor?.let { clampOrbitEyeHeight(pitched, pivot, it, 8f) } ?: pitched
    }
    override val camera = ViewerDoubleTapCamera(
        source = { entrance }, homeEye = { home }, homeTarget = { target }, modelCenter = { center },
        distanceOverride = { composed }, onDistanceChange = { if (live == composed) live = it }, animationsEnabled = { true },
        minZoomFactor = min, maxZoomFactor = max, constrainEye = constrain,
        framingAlreadyEased = { eased }, contentReady = { ready },
        onAuthoredEntrance = { eye -> seedViewerEntrance(entrance, eye) },
        userFactory = rev12NativeFactory(min, max),
    )
    init {
        camera.setViewport(1080, 1920); run(preFrames)
        if (first != null) { land(first); tick(); present(); run(120) }
    }
    fun fit() = length(home - target)
    /** The composition in which the loaded instance arrives: framing, key SideEffect, screen SideEffect, effect launch. */
    fun land(s: Rev12Subject) {
        ev("loaded(${s.name})")
        val previousKey = composedKey
        subject = s; instance = Any(); bounds = Any(); center = s.center; target = s.target; home = s.home
        eyeFloor = if (showroom) s.eyeFloor else null; ready = true
        composedKey = instance; keyChanges += composedKey
        camera.contentChanged(previousKey)                       // rememberViewerDoubleTap SideEffect
        if (manipulatorInstance !== instance) {                  // screen SideEffect
            val had = stageHadModel; stageHadModel = true
            if (had) live = null
            manipulatorInstance = instance; manipulatorContent = bounds
            seedViewerEntrance(entrance, camera.snapshot().shown?.position)
        }
        startEffect()
    }
    /** LaunchedEffect(bounds, recenterGeneration, modelPresented, qaMode). */
    fun startEffect() {
        if (bounds == null) return
        if (homeStage || qa) { entranceProgress = 1f; owner = bounds; return }
        entranceProgress = 0f; owner = bounds; clock = -1f; effectWait = -1
        if (!modelPresented) return
        effectWait = steadyFrames
    }
    fun present() { ev("presented"); modelPresented = true; startEffect() }
    override fun pre() {
        framing?.invoke()
        if (effectWait > 0 && --effectWait == 0) clock = 0f
        else if (clock >= 0f) { clock += REV12_DT; entranceProgress = ViewerOpeningMove.progressAt(clock); if (clock >= 0.7f) clock = -1f }
    }
    override fun recompose() {
        composed = live
        if (loadIn >= 0 && loadIn-- == 0) { val s = pendingLoad!!; pendingLoad = null; land(s) }
    }
    fun slider(v: Float?) { ev("slider($v)"); live = v }
    /** Picker row onClick: synchronous intent, then the bundled file lands [loadTicks] compositions later (previous stays up). */
    fun pick(s: Rev12Subject, loadTicks: Int) { ev("pick(${s.name})"); camera.modelChanged(ViewerModelPolicy.AuthoredEntrance); pendingLoad = s; loadIn = loadTicks }
    fun recenter() { ev("Recenter"); camera.recenter(); if (!homeStage) startEffect() }
    /** HD-only entry / HD->HD swap: the stage empties (key -> null) one composition after the pick, the file lands later. */
    fun pickThroughNull(s: Rev12Subject, loadTicks: Int) {
        ev("pickNull(${s.name})"); camera.modelChanged(ViewerModelPolicy.AuthoredEntrance)
        post += {
            val previousKey = composedKey
            subject = null; instance = null; bounds = null; center = Position(0f); target = Position(0f); home = Position(0f, 0f, 1.4f); eyeFloor = null; ready = false
            composedKey = null; keyChanges += composedKey; camera.contentChanged(previousKey)
            if (manipulatorInstance != null) { live = null; manipulatorInstance = null; manipulatorContent = null; seedViewerEntrance(entrance, camera.snapshot().shown?.position) }
            pendingLoad = s; loadIn = loadTicks
        }
    }
    fun k() = radius() / fit()
}
/** Explore wiring (KeepAngle): turntable -> continuity -> opening move. */
internal class Rev12ExploreReplay(var measuredR: Float, var measuredLookAt: Float) : Rev12Replay() {
    var now = 0L
    var R = 2.2f; var lookAtY = 0f; var off = 2.2f * 0.06f
    var instance = false; var touched = false
    var progress = 0f; var clock = -1f; var startIn = -1
    val spin = OrbitSpin().apply { reset(45f) }
    fun tgt() = Position(0f, lookAtY, 0f)
    fun mkOrbit() = HeroOrbitCameraManipulator(yawProvider = { spin.yawDegrees }, radius = R, yHeight = lookAtY + off, target = tgt(),
        spin = spin, spinDegreesPerSecond = { if (instance && !touched) 18f else 0f }, nanoTime = { now })
    var orbit = mkOrbit()
    val continuity = ContinuousCameraManipulator(pivot = { tgt() }, nanoTime = { now }).also { it.contentShown = false; it.drive(orbit) }
    val opening = OpeningMoveCameraManipulator(continuity, { tgt() }, { progress })
    fun homeEye(): Position { val y = Math.toRadians(45.0); return tgt() + Position(sin(y).toFloat() * R, lookAtY + off, cos(y).toFloat() * R) }
    fun fit() = length(homeEye() - tgt())
    override val camera = ViewerDoubleTapCamera(source = { opening }, homeEye = { homeEye() }, homeTarget = { tgt() }, modelCenter = { Position(0f) },
        contentReady = { instance }, presentsStartingView = { true }, onInteraction = { touched = true; spin.reset(spin.yawDegrees) }, animationsEnabled = { true }, userFactory = rev12NativeFactory(0.15f, 8f))
    init { camera.setViewport(1080, 1920); run(3) }
    override fun pre() {
        now += 16_666_667L
        if (startIn > 0 && --startIn == 0) clock = 0f
        if (clock >= 0f) { clock += REV12_DT; progress = ViewerOpeningMove.progressAt(clock); if (progress >= 1f) clock = -1f }
    }
    override fun recompose() = Unit
    fun load(startTicks: Int = 4) { ev("loaded"); instance = true; R = measuredR; lookAtY = measuredLookAt; off = R * 0.06f
        orbit = mkOrbit(); continuity.contentShown = true; continuity.drive(orbit); opening.startOver(); progress = 0f; startIn = startTicks }
    fun reframe(newR: Float) { ev("reframe($newR)"); R = newR; off = R * 0.06f; orbit = mkOrbit(); continuity.drive(orbit) }
}

internal fun rev12Elevation(eye: Position, pivot: Position) = Math.toDegrees(asin(((eye.y - pivot.y) / length(eye - pivot)).toDouble())).toFloat()
