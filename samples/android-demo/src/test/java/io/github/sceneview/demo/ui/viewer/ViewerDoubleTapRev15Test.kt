package io.github.sceneview.demo.ui.viewer

import dev.romainguy.kotlin.math.length
import io.github.sceneview.demo.ContinuousCameraManipulator
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Animation wiring on the Rev12 base (after the #5497 review probe), with a subject chip and scripted shots. */
internal class Rev15AnimationReplay(start: String = "A", startMode: String = "HERO") : Rev12Replay() {
    data class Subject(val height: Float, val base: Float)
    private val elev = Math.toRadians(14.0)
    var modelKey = start; var instance: Any? = Any()
    private val fallback = mapOf("A" to Subject(1.6f, 4.5f), "B" to Subject(1.2f, 3.6f), "C" to Subject(2.0f, 5.5f), "D" to Subject(0.5f, 1.4f))
    private val measured = mapOf("A" to Subject(1.0f, 3.0f), "B" to Subject(0.7f, 2.2f), "C" to Subject(1.9f, 6.4f), "D" to Subject(0.5f, 1.3f))
    var subject = measured.getValue(start)
    var target = Position(0f, subject.height * 0.5f, 0f)
    private var composedKey: Any? = io.github.sceneview.demo.demos.animationContentKey(modelKey, instance)
    var mode = startMode; private var effectMode = ""; private var effectKey: Any = Triple(start, subject.base, subject.height)
    private var yawAnim = 60f; private var radiusAnim = subject.base; private var yAnim = baseY(); private var trackingEye: Position? = null
    private var staged = 0; private var trackX = 0f; private var trackDir = 1f
    private var now = 0L
    private fun baseY() = subject.base * tan(elev).toFloat()
    fun homeEye(): Position { val y = Math.toRadians(60.0); return target + Position(sin(y).toFloat() * subject.base, baseY(), cos(y).toFloat() * subject.base) }
    fun fit() = length(homeEye() - target)
    private fun newScript(t: Position) = Class.forName("io.github.sceneview.demo.demos.ScriptedCameraManipulator")
        .declaredConstructors.single { it.parameterCount == 5 }.also { it.isAccessible = true }
        .newInstance(t, { yawAnim }, { radiusAnim }, { yAnim }, { trackingEye }) as CameraGestureDetector.CameraManipulator
    private var scripted = newScript(target); private var scriptKey: Any = start to target
    private val continuity = ContinuousCameraManipulator(pivot = { target }, nanoTime = { now }).also { it.drive(scripted) }
    override val camera = ViewerDoubleTapCamera(source = { continuity }, homeEye = { homeEye() }, homeTarget = { target },
        onInteraction = { mode = "FREE" }, onGesture = { mode = "FREE" }, animationsEnabled = { true }, minZoomFactor = 0.15f, maxZoomFactor = 8f,
        userFactory = rev12NativeFactory(0.15f, 8f))
    init { camera.setViewport(1080, 1920); recompose(); run(3) }
    override fun pre() {
        now += 16_666_667L
        if (effectMode == "HERO" && instance != null) { if (staged < 3) staged++ else yawAnim += 360f / 40f * REV12_DT }
        if (effectMode == "TRACKING" && instance != null) { if (staged < 3) staged++ else { trackX += trackDir * subject.base * 0.01f
            if (abs(trackX) > subject.base * 1.3f) trackDir = -trackDir
            trackingEye = Position(trackX, subject.height + subject.base * 0.15f, subject.base * 0.9f) } }
    }
    override fun recompose() {
        if (loadIn > 0 && --loadIn == 0) { instance = Any(); ev("loaded") }
        subject = (if (instance != null) measured else fallback).getValue(modelKey)
        target = Position(0f, subject.height * 0.5f, 0f)
        val sk = modelKey to target
        if (sk != scriptKey) { scriptKey = sk; scripted = newScript(target) }
        continuity.drive(scripted)
        val key = io.github.sceneview.demo.demos.animationContentKey(modelKey, instance)
        if (key != composedKey) { composedKey = key; camera.modelChanged(ViewerModelPolicy.KeepAngle) }
        val ek = Triple(modelKey, subject.base, subject.height)
        if (mode != effectMode || ek != effectKey) {
            effectMode = mode; effectKey = ek; staged = 0
            continuity.easeNextCut(); trackingEye = null
            when (mode) {
                "HERO" -> { radiusAnim = subject.base; yAnim = baseY(); yawAnim = 60f }
                "REVEAL" -> { radiusAnim = subject.base * 0.6f; yAnim = baseY(); yawAnim = 60f }
                "TRACKING" -> { trackX = -subject.base * 1.3f; trackDir = 1f; trackingEye = Position(trackX, subject.height + subject.base * 0.15f, subject.base * 0.9f) }
            }
        }
    }
    private var loadIn = -1
    fun modelChip(next: String, loadTicks: Int) {
        camera.modelChanged(ViewerModelPolicy.KeepAngle); ev("modelChip($next)")
        modelKey = next; instance = if (loadTicks == 0) Any() else null; loadIn = loadTicks
    }
}

/** Review of #5497 (d63ebb9): red cases first. */
class ViewerDoubleTapRev15Test {
    /**
     * P2: the glide window opened on any F jump in Presenting, so a subject chip on Animation turned the
     * double tap from a scripted shot (Tracking, the close end of Reveal) into a close-up. Those shots are
     * not the starting view: the table's decision, a return, holds at every picture.
     */
    @Test fun animationScriptedShotsStillReturnAfterSubjectChip() {
        val failures = mutableListOf<String>()
        for (mode in listOf("TRACKING", "REVEAL")) for ((from, to) in listOf("A" to "C", "C" to "B", "D" to "C"))
            for (landing in listOf(false, true)) for (n in 0..44 step 2) {
                val r = Rev15AnimationReplay(from, mode)
                r.run(150)
                r.modelChip(to, 30)
                r.run(if (landing) 30 + n else n)
                if (r.st() != "Presenting") continue
                r.doubleTap(gap = 4)
                if (r.st() != "Flying(Home)") failures += "$mode $from->$to ${if (landing) "landing" else "chip"} n=$n: ${r.st()}"
            }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** P3: the turntable eases a cut over 0.7 s (DEFAULT_CUT_BLEND_MILLIS), not 0.45 s; the window covers it all. */
    @Test fun exploreGlideWindowCoversTheSourceBlend() {
        val failures = mutableListOf<String>()
        for (ratio in listOf(0.3f, 0.5f, 0.77f, 1.3f, 1.5f, 2f, 3f)) for (frame in 1..70) {
            val r = Rev12ExploreReplay(14.88f, 1.7f)
            r.load(); r.run(120)
            r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(2)
            r.reframe(14.88f * ratio); r.run(frame)
            if (r.st() != "Presenting") continue
            r.camera.down(); r.camera.stopInertia(); r.camera.doubleTapZoom(20, 20, true)
            if (r.st() != "Flying(CloseUp)") failures += "x$ratio frame=$frame: ${r.st()}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** P3: a close-up taken mid-glide lands at half the starting view, not at half of the distance in transit. */
    @Test fun exploreGlideCloseUpLandsAtHalfTheStartingView() {
        val failures = mutableListOf<String>()
        for (ratio in listOf(0.3f, 0.5f, 2f)) for (frame in listOf(5, 15, 25)) {
            val r = Rev12ExploreReplay(14.88f, 1.7f)
            r.load(); r.run(120)
            r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(2)
            r.reframe(14.88f * ratio); r.run(frame)
            r.camera.down(); r.camera.stopInertia(); r.camera.doubleTapZoom(20, 20, true); r.tick(); r.camera.up()
            r.run(120)
            val k = length(r.recs.last().eye - r.recs.last().pivot) / r.fit()
            if (abs(k - 0.5f) > 0.002f) failures += "x$ratio frame=$frame: k=$k"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Review 15 delta, P3: a second framing change inside an open window keeps the window (and its origin). */
    @Test fun exploreSecondReframeInsideTheGlideKeepsTheWindow() {
        val failures = mutableListOf<String>()
        for (gap in listOf(1, 5, 10)) for (frame in 1..60) {
            val r = Rev12ExploreReplay(14.88f, 1.7f)
            r.load(); r.run(120)
            r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(2)
            r.reframe(14.88f * 1.3f); r.run(gap); r.reframe(14.88f * 1.3f * 1.3f); r.run(frame)
            if (r.st() != "Presenting") continue
            r.camera.down(); r.camera.stopInertia(); r.camera.doubleTapZoom(20, 20, true)
            if (r.st() != "Flying(CloseUp)") failures += "gap=$gap frame=$frame: ${r.st()}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
