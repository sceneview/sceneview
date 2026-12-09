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

// Replay wiring and numerical fixtures from the rev9 Scen.kt / Ver.kt reviewer probes.

private const val FRAME_SECONDS = 1f / 60f
private fun allocateNativeHandle(): Manipulator {
    val type = Class.forName("sun.misc.Unsafe")
    val f = type.getDeclaredField("theUnsafe").also { it.isAccessible = true }
    return type.getMethod("allocateInstance", Class::class.java).invoke(f.get(null), Manipulator::class.java) as Manipulator
}
/** Orbit/pan/dolly leaf with the SDK clamp [home*minFactor, home*maxFactor]; no JNI. */
private class NativeProbe(eye: Position, var pivot: Position) : CameraGestureDetector.DefaultCameraManipulator(allocateNativeHandle()), ViewerCanonicalPose {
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
        } else { yaw -= dx * 0.005f; pitch = (pitch + dy * 0.005f).coerceIn(-1.5f, 1.5f) }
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

private class RecordedFrame(val eye: Position, val fwd: Position, val pivot: Position, val ev: String)

private abstract class ProbeReplay {
    val expectedState = ViewerStateOracle()
    val recs = ArrayList<RecordedFrame>()
    val log = ArrayList<String>()
    var pendingEv = ""
    val post = ArrayList<() -> Unit>()   // recomposition side effects, end of tick
    abstract val camera: ViewerDoubleTapCamera
    abstract fun pre()
    abstract fun homeFit(): Float
    abstract fun homePivot(): Position
    abstract fun recompose()
    open fun externalDistance(): Float? = null
    open fun publishedDistance(): Float? = null
    fun ev(s: String) { pendingEv += "$s;"; log += "t=${recs.size} $s" }
    fun tick() {
        pre()
        expectedState.frame(externalDistance(), publishedDistance())
        camera.update(FRAME_SECONDS)
        val t = camera.getTransform()
        expectedState.check(camera, "$pendingEv frame=${recs.size}")
        val f = Position(-t.z.x, -t.z.y, -t.z.z)
        recs += RecordedFrame(t.position, f, camera.currentTarget(), pendingEv)
        pendingEv = ""
        recompose()
        val p = ArrayList(post); post.clear(); p.forEach { it() }
    }
    fun run(n: Int) = repeat(n) { tick() }
    fun eye() = recs.last().eye
    fun radius() = length(recs.last().eye - recs.last().pivot)
    fun tap() { ev("tap"); camera.down(); camera.stopInertia(); tick(); camera.up(); tick() }
    fun doubleTap(hit: Position? = null, gap: Int = 4) {
        ev("doubleTap(hit=$hit)")
        camera.down(hit); camera.stopInertia(); tick(); camera.up(); run(gap)
        camera.down(hit); camera.stopInertia(); expectedState.fly(if (shouldCloseUp(radius(), homeFit(), length(recs.last().pivot - homePivot()))) "CloseUp" else "Home")
        camera.doubleTapZoom(20, 20, true); tick(); camera.up()
    }
    fun twoFinger() { ev("twoFingerTap"); camera.down(); tick(); expectedState.fly("Home"); camera.doubleTapZoom(20, 20, false); camera.up(); tick() }
    fun drag(steps: Int, dx: Int, dy: Int, strafe: Boolean = false) {
        ev("drag($steps,$dx,$dy,strafe=$strafe)")
        camera.down(); camera.stopInertia(); tick()
        expectedState.free(); camera.grabBegin(500, 500, strafe);
        repeat(steps) { camera.grabUpdate(500 + (it + 1) * dx, 500 + (it + 1) * dy); tick() }
        camera.grabEnd(); camera.up(); tick()
    }
    fun pinch(steps: Int, out: Boolean, rate: Float = 1f) {
        ev("pinch($steps,out=$out)")
        camera.down(); camera.stopInertia(); tick()
        expectedState.free(); camera.scrollBegin(0, 0, 100f)
        repeat(steps) { camera.scrollUpdate(0, 0, 100f, if (out) 100f - rate else 100f + rate); tick() }
        camera.scrollEnd(); camera.up(); tick()
    }
    fun context(t: Int) = log.filter { it.substringAfter("t=").substringBefore(" ").toInt() <= t }.takeLast(6).joinToString(" | ")
}

/** Model Viewer wiring: the entrance reads the slider state live, the wrapper one recomposition later. */
private class ModelViewerReplay(val home0: Position = Position(0f, 1.1f, 4f), val isHome: Boolean = false, val eyeFloor: Float? = null) : ProbeReplay() {
    var center = Position(0f)
    var target = Position(0f)
    var home = home0
    var live: Float? = null
    var composed: Float? = null
    var published: Float? = null
    override fun externalDistance() = composed
    override fun publishedDistance() = published
    override fun homeFit() = fit()
    override fun homePivot() = target
    var progress = 1f
    var progressClock = -1f
    var framing: (() -> Unit)? = null
    val entrance = EntranceCameraManipulator(eye = { home }, target = { target }, progress = { progress },
        fitDistance = { length(home - target) })
    override val camera = ViewerDoubleTapCamera(
        source = { entrance }, homeEye = { home }, homeTarget = { target }, modelCenter = { center },
        distanceOverride = { composed }, onDistanceChange = {
            if (live == composed) {
                live = it
            }
            published = it
        }, animationsEnabled = { true },
        minZoomFactor = VIEWER_MIN_ZOOM_FACTOR, maxZoomFactor = VIEWER_MAX_ZOOM_FACTOR,
        constrainEye = { eye, pivot ->
            val pitched = clampOrbitEyePitch(eye, pivot)
            eyeFloor?.let { clampOrbitEyeHeight(pitched, pivot, it, 8f) } ?: pitched
        },
        userFactory = { eye, pivot, fit -> NativeProbe(eye, pivot).also {
            val d = length(eye - pivot).coerceAtLeast(1e-4f)
            it.minZoomDistanceFactor = VIEWER_MIN_ZOOM_FACTOR * fit / d; it.maxZoomDistanceFactor = VIEWER_MAX_ZOOM_FACTOR * fit / d } },
    )
    init { camera.setViewport(1080, 1920); run(3) }
    fun fit() = length(home - target)
    override fun pre() {
        framing?.invoke()
        if (progressClock >= 0f) { progressClock += FRAME_SECONDS; progress = ViewerOpeningMove.progressAt(progressClock); if (progress >= 1f) progressClock = -1f }
    }
    override fun recompose() { composed = live }
    fun slider(v: Float?) { ev("slider($v)"); live = v }
    fun framingEase(scale: Float, dy: Float, frames: Int = 21) {
        ev("framing(x$scale,dy=$dy)")
        val h0 = home; val t0 = target; val t1 = t0 + Position(0f, dy, 0f); val h1 = t1 + (h0 - t0) * scale; var i = 0
        post += { framing = { i++; val t = (i.toFloat() / frames).coerceAtMost(1f); val e = t * t * (3 - 2 * t)
            home = h0 + (h1 - h0) * e; target = t0 + (t1 - t0) * e; if (i >= frames) framing = null } }
    }
    fun recenter() {
        ev("Recenter")
        expectedState.fly("Home"); camera.recenter()
    }
}




/** Animation wiring: the scripted source keeps its last Animatable values in FREE, as in production. */
private class AnimationReplay : ProbeReplay() {
    data class Subject(val height: Float, val base: Float)
    val elev = Math.toRadians(14.0)
    var modelKey = "A"; var instance: Any? = Any()
    val fallback = mapOf("A" to Subject(1.6f, 4.5f), "B" to Subject(1.2f, 3.6f), "C" to Subject(2.0f, 5.5f))
    val measured = mapOf("A" to Subject(1.0f, 3.0f), "B" to Subject(0.7f, 2.2f), "C" to Subject(1.9f, 6.4f))
    // composed values
    var subject = measured.getValue("A")
    var target = Position(0f, subject.height * 0.5f, 0f)
    var composedKey: Any? = io.github.sceneview.demo.demos.animationContentKey(modelKey, instance)
    var mode = "HERO"; var effectMode = "HERO"; var effectKey: Any = Triple("A", subject.base, subject.height)
    var yawAnim = 60f; var radiusAnim = subject.base; var yAnim = baseY(); var trackingEye: Position? = null
    var staged = 0; var trackX = 0f; var trackDir = 1f
    var now = 0L
    fun baseY() = subject.base * tan(elev).toFloat()
    fun homeEye(): Position { val y = Math.toRadians(60.0); return target + Position(sin(y).toFloat() * subject.base, baseY(), cos(y).toFloat() * subject.base) }
    fun fit() = length(homeEye() - target)
    override fun homeFit() = fit()
    override fun homePivot() = target
    fun newScript(t: Position) = Class.forName("io.github.sceneview.demo.demos.ScriptedCameraManipulator")
        .declaredConstructors.single { it.parameterCount == 5 }.also { it.isAccessible = true }
        .newInstance(t, { yawAnim }, { radiusAnim }, { yAnim }, { trackingEye }) as CameraGestureDetector.CameraManipulator
    var scripted = newScript(target); var scriptKey: Any = "A" to target
    val continuity = ContinuousCameraManipulator(pivot = { target }, nanoTime = { now }).also { it.drive(scripted) }
    override val camera = ViewerDoubleTapCamera(source = { continuity }, homeEye = { homeEye() }, homeTarget = { target },
        onInteraction = { mode = "FREE" }, onGesture = { mode = "FREE" }, animationsEnabled = { true }, minZoomFactor = 0.15f, maxZoomFactor = 8f,
        userFactory = { eye, pivot, fit -> NativeProbe(eye, pivot).also { val d = length(eye - pivot).coerceAtLeast(1e-4f)
            it.minZoomDistanceFactor = 0.15f * fit / d; it.maxZoomDistanceFactor = 8f * fit / d } })
    init { camera.setViewport(1080, 1920); run(3) }
    override fun pre() {
        now += 16_666_667L
        if (effectMode == "HERO" && instance != null) { if (staged < 3) staged++ else yawAnim += 360f / 40f * FRAME_SECONDS }
        if (effectMode == "TRACKING" && instance != null) { if (staged < 3) staged++ else { trackX += trackDir * subject.base * 0.01f
            if (abs(trackX) > subject.base * 1.3f) trackDir = -trackDir
            trackingEye = Position(trackX, subject.height + subject.base * 0.15f, subject.base * 0.9f) } }
    }
    override fun recompose() {
        subject = (if (instance != null) measured else fallback).getValue(modelKey)
        target = Position(0f, subject.height * 0.5f, 0f)
        val sk = modelKey to target
        if (sk != scriptKey) { scriptKey = sk; scripted = newScript(target) }
        continuity.drive(scripted)                                   // driving()'s SideEffect
        val key = io.github.sceneview.demo.demos.animationContentKey(modelKey, instance)
        if (key != composedKey) { composedKey = key; camera.modelChanged(ViewerModelPolicy.KeepAngle) }   // rememberViewerDoubleTap's SideEffect
        val ek = Triple(modelKey, subject.base, subject.height)
        if (mode != effectMode || ek != effectKey) {                 // the mode driver restarts
            effectMode = mode; effectKey = ek; staged = 0
            continuity.easeNextCut(); trackingEye = null
            when (mode) {
                "HERO" -> { radiusAnim = subject.base; yAnim = baseY(); yawAnim = 60f }
                "TRACKING" -> { trackX = -subject.base * 1.3f; trackDir = 1f; trackingEye = Position(trackX, subject.height + subject.base * 0.15f, subject.base * 0.9f) }
            }
        }
    }
    var loadIn = -1
    fun modelChip(next: String, loadTicks: Int) { camera.modelChanged(ViewerModelPolicy.KeepAngle); ev("modelChip($next,load=$loadTicks)"); modelKey = next; instance = if (loadTicks == 0) Any() else null; loadIn = loadTicks }
    fun chip(m: String) {
        ev("chip($m)")
        if (m != mode && m != "FREE") {
            expectedState.fly("ToSource")
            camera.resumeScriptedSource()
        }
        mode = m
    }
    fun step() { tick(); if (loadIn > 0 && --loadIn == 0) { instance = Any(); ev("loaded") } }
    fun steps(n: Int) = repeat(n) { step() }
}

/** Deterministic rev9 probes, with the source reading live state and the wrapper
 * receiving it at the end of the frame (rememberUpdatedState/SideEffect).
 * No event frame is removed, including the first frame of a new model.
 */
class ViewerDoubleTapRev9Test {
    private fun step(a: RecordedFrame, b: RecordedFrame, fit: Float, reason: String) {
        val budget = fit * 6f * FRAME_SECONDS
        for ((name, value) in listOf("eye" to length(b.eye - a.eye), "pivot" to length(b.pivot - a.pivot)))
            assertTrue("$reason $name step=$value > budget=$budget", value <= budget)
    }

    private fun firstDrag(fullscreen: Boolean, home: Boolean) {
        val r = ModelViewerReplay(isHome = home)
        val fit = r.fit()
        if (!fullscreen) { r.framingEase(1.25f, 0.5f); r.run(40) }
        val max = r.fit() * VIEWER_MAX_ZOOM_FACTOR
        for (i in 1..10) { r.slider(r.fit() + (max - r.fit()) * i / 10f); r.tick() }
        r.run(20)
        r.framingEase(0.8f, if (fullscreen) -0.9f else -0.5f, if (fullscreen) 36 else 21)
        r.run(50)
        r.camera.down(); r.tick()
        val before = r.recs.last()
        r.expectedState.free(); r.camera.grabBegin(500, 500, false)
        r.camera.grabUpdate(502, 500); r.tick()
        step(before, r.recs.last(), fit, "first 2px drag after max slider/framing")
    }

    @Test fun modelViewerFirstTouchAfterSheetCloses() = firstDrag(false, false)
    @Test fun homeFirstTouchAfterSheetCloses() = firstDrag(false, true)
    @Test fun modelViewerFirstTouchAfterFullscreen() = firstDrag(true, false)

    @Test fun untouchedHomeResetAfterSliderKeepsTapFrame() {
        val r = ModelViewerReplay(isHome = true)
        r.slider(r.fit() * 2f); r.run(30)
        val before = r.recs.last()
        r.recenter(); r.tick()
        step(before, r.recs.last(), r.fit(), "Reset tap frame")
        r.run(80)
        assertEquals("Reset lands at home", r.fit(), r.radius(), 0.0002f * r.fit())
    }

    private fun animationModelChange(duringReturn: Boolean) {
        val r = AnimationReplay(); r.steps(400)
        if (duringReturn) {
            r.drag(10, 5, 0); r.steps(10); r.twoFinger(); r.steps(8)
        } else {
            r.doubleTap(); r.steps(45); r.doubleTap(); r.steps(60)
        }
        val ray = (if (duringReturn) r.homeEye() else r.eye()) - r.target
        val direction = ray / length(ray)
        r.modelChip("C", 20); r.steps(200)
        assertEquals("model C retains home fit", r.fit(), r.radius(), r.fit() * 0.0002f)
        val actual = (r.eye() - r.recs.last().pivot) / r.radius()
        assertTrue("model C retains angle: expected=$direction actual=$actual", length(actual - direction) < 0.0002f)
    }
    @Test fun animationRoundTripThenModelChip() = animationModelChange(false)
    @Test fun animationModelChipDuringTwoFingerReturn() = animationModelChange(true)

    @Test fun interruptedFlightThenOnePercentSliderHasNoLargeStep() {
        val r = ModelViewerReplay(); r.drag(6, 4, 0); r.run(5); r.doubleTap(); r.run(8)
        r.drag(4, 3, 0); r.run(10)
        val first = r.recs.size
        r.slider((r.live ?: r.fit()) * 1.01f); r.run(3)
        for (i in first until r.recs.size)
            step(r.recs[i - 1], r.recs[i], r.fit(), "1% slider after interrupted flight frame=$i")
        assertEquals("published slider matches rendered radius", r.radius(), r.live ?: r.fit(), r.fit() * 0.0002f)
    }

    @Test fun untouchedAuthoredEntranceSliderAppliesOnFirstComposedFrame() {
        val r = ModelViewerReplay(); r.progress = 0.35f; r.tick()
        val desired = r.fit() * 1.7f
        r.slider(desired); r.tick(); r.tick()
        assertEquals("untouched entrance slider applies immediately", desired, r.radius(), r.fit() * 0.0002f)
        assertEquals("slider value is not replaced by publication echo", desired, r.live ?: r.fit(), r.fit() * 0.0002f)
        val direction = (r.eye() - r.target) / r.radius()
        // A slider is a user takeover, so the authored opening cannot keep
        // swinging the camera after that first composed frame.
        repeat(40) { i ->
            r.progress = 0.35f + 0.65f * (i + 1) / 40f; r.tick()
            val actual = (r.eye() - r.target) / r.radius()
            assertTrue("slider owns authored entrance angle: drift=${length(actual - direction)}", length(actual - direction) < 0.0002f)
        }
    }

    @Test fun modelViewerModelChangeRetainsFirstVisibleFrame() {
        val r = ModelViewerReplay(); r.drag(10, 5, 0); r.run(30)
        val before = r.recs.last()
        // Same SideEffect ordering as key/content changes in the screen. The
        // previous matrix cleared its history here and hid this exact frame.
        r.post += {
            r.home = Position(0f, 1.6f, 6f)
            r.progress = 0f
            r.expectedState.fly("ToSource"); r.camera.resetContent()
        }
        r.tick(); r.tick()
        step(before, r.recs.last(), length(Position(0f, 1.1f, 4f)), "first visible model frame")
    }

    @Test fun lookDirectionAndPivotRemainContinuousOnTakeover() {
        // The inherited source is below the showroom elevation band; takeover must not
        // clamp the inherited pose before applying the first 2px gesture delta.
        val r = ModelViewerReplay(home0 = Position(0f, 0.01f, 4f), eyeFloor = 0.02f)
        val before = r.recs.last()
        r.camera.down(); r.tick(); r.expectedState.free(); r.camera.grabBegin(500, 500, false)
        r.camera.grabUpdate(502, 500); r.tick()
        val after = r.recs.last()
        val turn = acos((before.fwd.x * after.fwd.x + before.fwd.y * after.fwd.y + before.fwd.z * after.fwd.z).coerceIn(-1f, 1f))
        assertTrue("first 2px drag look-direction turn=$turn > 0.1 radians", turn <= 0.1f)
        step(before, after, r.fit(), "takeover eye and pivot")
    }
    @Test fun authoredModelIntentHoldsRenderedEyeBeforeProgressRestart() {
        val r = ModelViewerReplay()
        r.drag(10, 5, 0); r.run(30)
        val before = r.recs.last()
        r.expectedState.fly("ToSource")
        r.camera.modelChanged(ViewerModelPolicy.AuthoredEntrance)
        repeat(3) { r.tick(); step(before, r.recs.last(), r.fit(), "chip before entrance effect") }
        r.home = Position(0f, 1.6f, 6f); r.progress = 0f
        // The loaded content restarts Flying(ToSource) from the shown pose (design), never a cut.
        r.expectedState.fly("ToSource"); r.camera.resetContent(); r.tick()
        step(before, r.recs.last(), r.fit(), "entrance starts from shown")
        repeat(60) { r.progress = (it + 1) / 60f; r.tick() }
        assertTrue(length(r.eye() - r.home) < r.fit() * 0.0002f)
    }

    private fun restoredSequence(kind: String) {
        val r = ModelViewerReplay()
        val reference = ModelViewerReplay()
        for (replay in listOf(r, reference)) {
            when (kind) {
                "Presenting" -> { replay.progress = 0.35f; replay.tick() }
                "Free" -> { replay.drag(4, 4, 2, strafe = true); replay.run(10) }
                "AtHome" -> { replay.doubleTap(); replay.run(40); replay.twoFinger(); replay.run(40) }
                "CloseUp" -> { replay.doubleTap(); replay.run(8) }
                "Home" -> { replay.drag(6, 4, 0); replay.twoFinger(); replay.run(8) }
            }
        }
        val saved = r.camera.snapshot()
        val expected = r.expectedState.snapshot()
        r.camera.resetContent()
        r.camera.restore(saved)
        r.expectedState.restore(expected)
        assertEquals("restored sealed state and canonical coordinates", saved.state, r.camera.state)
        repeat(60) {
            r.tick(); reference.tick()
            assertTrue("restored $kind eye frame=$it", length(r.eye() - reference.eye()) < r.fit() * 0.0002f)
            assertTrue("restored $kind pivot frame=$it", length(r.recs.last().pivot - reference.recs.last().pivot) < r.fit() * 0.0002f)
            assertEquals(reference.camera.state::class, r.camera.state::class)
        }
    }
    @Test fun tabRestoreKeepsPresentingSourceSeed() = restoredSequence("Presenting")
    @Test fun tabRestoreKeepsCanonicalFreePoseAndPan() = restoredSequence("Free")
    @Test fun tabRestoreKeepsAtHomeState() = restoredSequence("AtHome")
    @Test fun tabRestoreKeepsCloseUpFlightPhase() = restoredSequence("CloseUp")
    @Test fun tabRestoreKeepsHomeFlightPhase() = restoredSequence("Home")

    @Test fun sampleCompatibilityBridgeFindsExactSdkRadiusAndEntranceFields() {
        assertEquals(java.lang.Float.TYPE, CameraGestureDetector.DefaultCameraManipulator::class.java
            .getDeclaredField("orbitDistance").type)
        assertEquals(Position::class.java, EntranceCameraManipulator::class.java
            .getDeclaredField("flightStartEye").type)
        assertEquals(java.lang.Float::class.java, EntranceCameraManipulator::class.java
            .getDeclaredField("recenterHoldProgress").type)
    }

    @Test fun keepAngleAtHomeFollowsTheLiveStartingViewAcrossModelFraming() {
        val r = ModelViewerReplay()
        r.twoFinger(); r.run(40)
        val first = r.recs.size
        r.camera.modelChanged(ViewerModelPolicy.KeepAngle)
        r.post += { r.home = Position(3f, 2f, 6f); r.target = Position(0.2f, 0.3f, 0.1f) }
        r.run(90)
        // Design (AtHome row, precised after review 12): AtHome renders the live starting view,
        // never a pose captured at flight time, so a later Recenter does not move the camera.
        // F glides there over 0.45 s, within the per-picture budget.
        assertTrue(r.camera.state is ViewerDoubleTapCamera.State.AtHome)
        assertEquals(r.fit(), r.radius(), r.fit() * 0.0002f)
        assertTrue("AtHome shows the live starting view: eye off by ${length(r.eye() - r.home)}", length(r.eye() - r.home) < r.fit() * 0.0002f)
        for (i in first + 1 until r.recs.size)
            assertTrue("picture $i steps ${length(r.recs[i].eye - r.recs[i - 1].eye) / r.fit()} fit", length(r.recs[i].eye - r.recs[i - 1].eye) <= r.fit() * 0.1f)
    }

}
