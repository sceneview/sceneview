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
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private const val REV10_FRAME_SECONDS = 1f / 60f
private fun allocateRev10NativeHandle(): Manipulator {
    val type = Class.forName("sun.misc.Unsafe")
    val f = type.getDeclaredField("theUnsafe").also { it.isAccessible = true }
    return type.getMethod("allocateInstance", Class::class.java).invoke(f.get(null), Manipulator::class.java) as Manipulator
}
/** Native input deliberately has no screen elevation/floor bound: the controller owns it. */
private class Rev10NativeInput(eye: Position, var pivot: Position) : CameraGestureDetector.DefaultCameraManipulator(allocateRev10NativeHandle()), ViewerCanonicalPose {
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
        } else { yaw -= dx * 0.003f; pitch = pitch + dy * 0.003f }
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
private fun rev10NativeFactory(min: Float, max: Float): (Position, Position, Float) -> CameraGestureDetector.CameraManipulator = { eye, pivot, _ ->
    // Same bounds as production CanonicalNativeCamera: min / k0, max / k0.
    Rev10NativeInput(eye, pivot).also { val d = length(eye - pivot); it.minZoomDistanceFactor = min / d; it.maxZoomDistanceFactor = max / d }
}
private class Rev10Frame(val eye: Position, val fwd: Position, val pivot: Position, val ev: String, val state: String)

private abstract class Rev10Replay {
    val recs = ArrayList<Rev10Frame>()
    val log = ArrayList<String>()
    var pendingEv = ""
    val post = ArrayList<() -> Unit>()
    abstract val camera: ViewerDoubleTapCamera
    abstract fun pre()
    abstract fun recompose()
    fun ev(s: String) { pendingEv += "$s;"; log += "t=${recs.size} $s" }
    fun st() = when (val s = camera.state) { is ViewerDoubleTapCamera.State.Flying -> "Flying(${s.kind})"; is ViewerDoubleTapCamera.State.Free -> "Free"; is ViewerDoubleTapCamera.State.AtHome -> "AtHome"; else -> s.toString() }
    open fun tick() {
        pre()
        camera.update(REV10_FRAME_SECONDS)
        val t = camera.getTransform()
        recs += Rev10Frame(t.position, Position(-t.z.x, -t.z.y, -t.z.z), camera.currentTarget(), pendingEv, st())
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

/** Model Viewer / home stage wiring (AuthoredEntrance). */
private class Rev10ModelReplay(home0: Position = Position(0f, 1.1f, 4f), val eyeFloor: Float? = null, val min: Float = VIEWER_MIN_ZOOM_FACTOR, val max: Float = VIEWER_MAX_ZOOM_FACTOR) : Rev10Replay() {
    var center = Position(0f)
    var target = Position(0f)
    var home = home0
    var live: Float? = null       // the Compose state
    var composed: Float? = null   // what rememberUpdatedState shows the controller
    var progress = 1f
    var progressClock = -1f
    var startIn = -1
    var framing: (() -> Unit)? = null
    var eased = false
    var instance: Any? = Any(); var composedInstance: Any? = instance
    val entrance = EntranceCameraManipulator(eye = { home }, target = { target }, progress = { progress },
        fitDistance = { length(home - target) },
        minEyeHeight = { eyeFloor }, minEyeElevationDegrees = 8f)
    val constrain: (Position, Position) -> Position = { eye, pivot ->
        val pitched = clampOrbitEyePitch(eye, pivot)
        eyeFloor?.let { clampOrbitEyeHeight(pitched, pivot, it, 8f) } ?: pitched
    }
    override val camera = ViewerDoubleTapCamera(
        source = { entrance }, homeEye = { home }, homeTarget = { target }, modelCenter = { center },
        distanceOverride = { composed }, onDistanceChange = { if (live == composed) live = it }, animationsEnabled = { true },
        minZoomFactor = min, maxZoomFactor = max, constrainEye = constrain,
        framingAlreadyEased = { eased }, contentReady = { instance != null },
        userFactory = rev10NativeFactory(min, max),
    )
    init { camera.setViewport(1080, 1920); run(3) }
    fun fit() = length(home - target)
    override fun pre() {
        framing?.invoke()
        if (startIn > 0 && --startIn == 0) { progressClock = 0f }
        if (progressClock >= 0f) { progressClock += REV10_FRAME_SECONDS; progress = ViewerOpeningMove.progressAt(progressClock); if (progress >= 1f) progressClock = -1f }
    }
    override fun recompose() {
        composed = live
        if (composedInstance !== instance) { composedInstance = instance; camera.resetContent() // key SideEffect
            seedViewerEntrance(entrance, camera.snapshot().shown?.position) }
    }
    fun slider(v: Float?) { ev("slider($v)"); live = v }
    fun framingEase(scale: Float, dy: Float, frames: Int = 21, flag: Boolean = true) {
        ev("framing(x$scale,dy=$dy)")
        val h0 = home; val t0 = target; val t1 = t0 + Position(0f, dy, 0f); val h1 = t1 + (h0 - t0) * scale; var i = 0
        post += {
            if (flag) {
                eased = true
            }
            framing = { i++; val t = (i.toFloat() / frames).coerceAtMost(1f); val e = t * t * (3 - 2 * t)
            home = h0 + (h1 - h0) * e; target = t0 + (t1 - t0) * e; if (i >= frames) { framing = null; post += { eased = false } } } }
    }
    fun recenter() { ev("Recenter"); camera.recenter() }
    /** Model chip: synchronous intent, then the new bounds [loadTicks] later; entrance starts [startTicks] after that. */
    fun modelChip(newTarget: Position, newHome: Position, loadTicks: Int, startTicks: Int = 5) {
        ev("modelChip")
        camera.modelChanged(ViewerModelPolicy.AuthoredEntrance)
        var n = loadTicks
        val prevFraming = framing
        framing = { prevFraming?.invoke(); if (n-- == 0) { instance = Any(); target = newTarget; center = newTarget; home = newHome
            progress = 0f; progressClock = -1f; startIn = startTicks; framing = null; ev("loaded") } }
    }
}

/** Explore wiring (KeepAngle): turntable -> continuity -> opening move. */
private class Rev10ExploreReplay(val measuredR: Float, val measuredLookAt: Float) : Rev10Replay() {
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
        onInteraction = { touched = true; spin.reset(spin.yawDegrees) }, animationsEnabled = { true }, userFactory = rev10NativeFactory(0.15f, 8f))
    init { camera.setViewport(1080, 1920); run(3) }
    override fun pre() {
        now += 16_666_667L
        if (startIn > 0 && --startIn == 0) clock = 0f
        if (clock >= 0f) { clock += REV10_FRAME_SECONDS; progress = ViewerOpeningMove.progressAt(clock); if (progress >= 1f) clock = -1f }
    }
    override fun recompose() = Unit
    fun load(startTicks: Int = 4) { ev("loaded"); instance = true; R = measuredR; lookAtY = measuredLookAt; off = R * 0.06f
        orbit = mkOrbit(); continuity.contentShown = true; continuity.drive(orbit); opening.startOver(); progress = 0f; startIn = startTicks }
    fun reframe(newR: Float) { ev("reframe($newR)"); R = newR; off = R * 0.06f; orbit = mkOrbit(); continuity.drive(orbit) }
}

private fun elevDeg(eye: Position, pivot: Position) = Math.toDegrees(asin(((eye.y - pivot.y) / length(eye - pivot)).toDouble())).toFloat()


/** Reviewer rev10 numbers; every event picture is retained, including key SideEffects. */
@RunWith(Parameterized::class)
class ViewerDoubleTapRev10Test(private val scenario: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun cases() = listOf(
            "model-close-small", "model-close-large", "home-close-small", "home-close-large",
            "model-pan", "home-pan", "floor-during-drag", "floor-after-release",
            "explore-drag-2", "explore-drag-8", "explore-tap-2", "explore-tap-8",
            "close-min-k", "close-first-pinch", "slider-home-radius", "slider-home-state",
            "deep-link-late-fit", "deep-link-instance-key",
        ).map { arrayOf(it) }
    }

    private fun boundedFrames(r: Rev10Replay, from: Int, fit: Float) {
        for (i in max(1, from) until r.recs.size) {
            val a = r.recs[i - 1]; val b = r.recs[i]
            val dot = a.fwd.x * b.fwd.x + a.fwd.y * b.fwd.y + a.fwd.z * b.fwd.z
            val turn = acos((dot / (length(a.fwd) * length(b.fwd))).coerceIn(-1f, 1f))
            // Same 6 radii/s budget for the eye, and its angular equivalent for gaze.
            assertTrue("$scenario frame=$i eye step=${length(b.eye - a.eye)}", length(b.eye - a.eye) <= fit * 6f * REV10_FRAME_SECONDS)
            assertTrue("$scenario frame=$i gaze turn=${Math.toDegrees(turn.toDouble())} deg > 0.1 rad", turn <= 6f * REV10_FRAME_SECONDS)
        }
    }

    @Test fun replayReviewerCase() {
        when {
            scenario.startsWith("model-") || scenario.startsWith("home-close") || scenario == "home-pan" -> {
                val r = Rev10ModelReplay(); r.run(5)
                if (scenario.endsWith("pan")) { r.drag(10, 20, 0, strafe = true); r.run(10) }
                else { r.doubleTap(if (scenario.endsWith("small")) Position(0.5f, 0.6f, 0.4f) else Position(0.9f, 1f, 0.3f)); r.run(60) }
                val first = r.recs.size
                r.modelChip(Position(0f, 0.3f, 0f), Position(0f, 1.4f, 4.3f), 30, 6)
                r.run(3)
                boundedFrames(r, first, length(Position(0f, 1.1f, 4f)))
                assertEquals("author intent enters ToSource", "Flying(ToSource)", r.st())
                r.run(150); boundedFrames(r, first, length(Position(0f, 1.1f, 4f)))
                assertEquals("Presenting", r.st())
            }
            scenario.startsWith("floor-") -> {
                val r = Rev10ModelReplay(eyeFloor = 0.05f); r.run(5)
                r.camera.down(); r.tick(); r.camera.grabBegin(500, 500, false)
                val first = r.recs.size
                repeat(120) { r.camera.grabUpdate(500, 500 - (it + 1) * 4); r.tick() }
                r.camera.grabEnd(); r.camera.up(); r.run(10)
                val frames = if (scenario == "floor-during-drag") r.recs.subList(first, first + 120) else r.recs.takeLast(10)
                for ((i, f) in frames.withIndex()) {
                    val elevation = elevDeg(f.eye, f.pivot)
                    assertTrue("$scenario frame=$i elevation=$elevation < 8 deg; eye.y=${f.eye.y}", elevation >= 8f - 0.001f)
                    assertTrue("floor eye.y=${f.eye.y}", f.eye.y >= 0.05f - 0.0001f)
                }
                assertEquals("Free", r.st())
            }
            scenario.startsWith("explore-") -> {
                val r = Rev10ExploreReplay(11f, if (scenario.contains("tap")) 0f else 2.2f); r.run(20); r.load()
                if (scenario.contains("tap")) {
                    // Isolate F's lag while Presenting a source already at its live fit.
                    // An opening still far outside the 10% home band legitimately chooses Home.
                    r.progress = 1f; r.clock = -1f; r.startIn = -1; r.continuity.forget()
                }
                r.run(scenario.takeLast(1).toInt())
                assertEquals("Presenting", r.st())
                if (scenario.contains("drag")) {
                    r.drag(4, 3, 0)
                    val release = r.recs.last(); r.run(60)
                    assertTrue("$scenario idle eye drift=${length(r.eye() - release.eye)}", length(r.eye() - release.eye) < r.fit() * 0.0002f)
                    assertTrue("idle target drift", length(r.pivot() - release.pivot) < r.fit() * 0.0002f)
                } else {
                    r.doubleTap(); assertEquals("Flying(CloseUp)", r.st()); r.run(60)
                    assertEquals("close-up / live fit", 0.5f, r.radius() / r.fit(), 0.0002f)
                    val release = r.eye(); r.run(60)
                    assertTrue("close-up idle drift", length(r.eye() - release) < r.fit() * 0.0002f)
                }
                assertEquals("Free", r.st())
            }
            scenario.startsWith("close-") -> {
                val r = Rev10ModelReplay(); r.run(5); r.doubleTap(Position(0f, 0.5f, 2.3f)); r.run(40)
                if (scenario == "close-min-k") {
                    assertTrue("close-up k=${r.radius() / r.fit()} < 0.25", r.radius() / r.fit() >= 0.25f - 0.0001f)
                } else {
                    val before = r.eye(); val radius = r.radius()
                    r.camera.down(); r.tick(); r.camera.scrollBegin(0, 0, 100f)
                    r.camera.scrollUpdate(0, 0, 100f, 101f); r.tick()
                    // A 1px pinch must fit the existing 10% per-frame budget, even at the min.
                    assertTrue("1px pinch step=${length(r.eye() - before) / radius} radii", length(r.eye() - before) <= radius * 6f * REV10_FRAME_SECONDS)
                    r.camera.scrollEnd(); r.camera.up()
                }
                assertEquals("Free", r.st())
            }
            scenario.startsWith("slider-home-") -> {
                val r = Rev10ModelReplay(); r.doubleTap(); r.run(40); r.doubleTap(); r.run(5)
                assertEquals("Flying(Home)", r.st())
                val first = r.recs.size; val desired = r.fit() * 0.8f
                r.slider(desired); r.run(70)
                if (scenario.endsWith("radius")) assertEquals("Home flight slider radius", desired, r.radius(), r.fit() * 0.0002f)
                else assertEquals("edited Home destination belongs to user", "Free", r.st())
                boundedFrames(r, first, r.fit())
                assertEquals("Home flight slider publication", desired, r.live ?: -1f, r.fit() * 0.0002f)
            }
            scenario.startsWith("deep-link-") -> {
                val r = Rev10ModelReplay(home0 = Position(0f, 0f, 1.4f))
                r.instance = null; r.composedInstance = null
                r.slider(3f); r.run(5)
                // Loaded bounds and key are committed after the picture, as in Compose.
                r.post += { r.home = Position(0f, 0.8f, 2.4f); if (scenario.endsWith("key")) r.instance = Any() }
                r.run(80)
                assertEquals("camera_distance survives measured fit and null -> instance", 3f, r.radius(), 0.0006f)
                assertEquals("Free", r.st())
                assertEquals(3f, r.live ?: -1f, 0.0006f)
            }
        }
    }
}
