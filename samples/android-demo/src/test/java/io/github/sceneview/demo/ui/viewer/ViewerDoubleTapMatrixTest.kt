package io.github.sceneview.demo.ui.viewer

import com.google.android.filament.utils.Manipulator
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.lookAt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.*
import io.github.sceneview.demo.demos.animationContentKey
import io.github.sceneview.demo.demos.FramingMode
import io.github.sceneview.demo.demos.FramingState
import io.github.sceneview.demo.demos.framingMode
import io.github.sceneview.demo.demos.internal.*
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.zoomedDistanceForPinch
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/**
 * Section 1 of #5486: frame-by-frame contract, deliberately red before the next fixes.
 * Sources are production manipulators. Only Filament's native input leaf is substituted.
 * Studio has its own double-tap path; it is exercised directly, never through the viewer wrapper.
 */
@RunWith(Parameterized::class)
class ViewerDoubleTapMatrixTest(private val surface: String, private val scenario: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}/{1}")
        fun cases(): List<Array<String>> = buildList {
            for (surface in listOf("ModelViewer", "Home", "Animation", "Explore", "Studio")) {
                for (case in listOf("03-repeat-round-trip", "04-recenter-close", "07-off-center", "08-pinch-bounds", "08-pitch-return"))
                    add(arrayOf(surface, case))
            }
            for (surface in listOf("ModelViewer", "Home")) {
                for (case in listOf(
                    "01-tap-lighting", "01-tap-fullscreen", "02-orbit-lighting",
                    "window-rotation", "window-before-constraints",
                )) add(arrayOf(surface, case))
            }
            add(arrayOf("Home", "sheet-height-change"))
            add(arrayOf("Animation", "05-tracking-round-trip-hero"))
            add(arrayOf("Home", "06-close-reset"))
            add(arrayOf("Home", "06-close-tab-return"))
            add(arrayOf("Studio", "09-moving-focus"))
            for (surface in listOf("ModelViewer", "Home")) {
                for (case in listOf("08-framing-wide-pinch", "08-framing-near-pinch", "10-model-change"))
                    add(arrayOf(surface, case))
            }
            for (surface in listOf("Animation", "Explore")) {
                for (case in listOf("10-delayed-fit", "11-slider-flight", "11-slider-flight-live-framing", "12-model-during-return"))
                    if (case != "10-delayed-fit" || surface == "Animation") add(arrayOf(surface, case))
            }
            add(arrayOf("Animation", "10-delayed-fit-early"))
            add(arrayOf("Animation", "10-model-change"))
            add(arrayOf("Explore", "10-model-change"))
            add(arrayOf("Explore", "13-recenter-same-home"))
        }
        private const val DT = 1f / 60f
        private const val EPS = 0.0002f
        // Bound the production easing's peak slope independently of any recorded camera step.
        private val peakEaseSlope = (0 until 10_000).maxOf { i ->
            (ViewerOpeningMove.easing.transform((i + 1) / 10_000f) -
                ViewerOpeningMove.easing.transform(i / 10_000f)) * 10_000f
        } * 1.05f
    }

    private data class Frame(val eye: Position, val pivot: Position)

    /** Replay the production helper, including older revisions where it was private. */
    private class FramingBridge {
        private val type = Class.forName("io.github.sceneview.demo.demos.EasedFraming")
        private val instance = type.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
        private fun invoke(name: String, vararg args: Any?): Any? = type.declaredMethods.single { it.name == name }
            .also { it.isAccessible = true }.invoke(instance, *args)
        fun retarget(frame: DemoMath.ViewerFraming, content: Any, blend: Float, snap: Boolean = false): Boolean {
            // Before #5808 a resize took exactly the same path as an inset change.
            return if (type.declaredMethods.single { it.name == "retarget" }.parameterCount == 3) {
                invoke("retarget", frame, content, blend)
            } else {
                invoke("retarget", frame, content, blend, snap)
            } as Boolean
        }
        fun release() { invoke("release") }
        fun current(blend: Float) = invoke("current", blend) as DemoMath.ViewerFraming
    }

    /** Native input seam, not a replacement source or flight controller.
     * Orbit uses the real Studio rig; dolly uses the SDK pinch algebra and the native
     * bounds written by the production controller. No JNI methods are invoked.
     */
    private class NativeInput(eye: Position, private val pivot: Position) : CameraGestureDetector.DefaultCameraManipulator(fakeNative()), ViewerCanonicalPose {
        companion object {
            private fun fakeNative(): Manipulator {
                val type = Class.forName("sun.misc.Unsafe")
                val field = type.getDeclaredField("theUnsafe").also { it.isAccessible = true }
                return type.getMethod("allocateInstance", Class::class.java)
                    .invoke(field.get(null), Manipulator::class.java) as Manipulator
            }
        }
        override fun canonicalPose() = ViewerDoubleTapCamera.Pose(shown, pivot)
        private val nativeFit = length(eye - pivot)
        override fun stopInertia() = Unit
        override val isFrameActive: Boolean get() = false
        private val rig = StudioCameraManipulator(CameraRig.poseOf(eye, pivot), { length(eye - pivot) }, inertiaEnabled = { false })
        private var shown = eye
        override fun setViewport(width: Int, height: Int) = rig.setViewport(width, height)
        override fun getTransform() = Transform(lookAt(shown, pivot, Float3(0f, 1f, 0f)))
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) = rig.grabBegin(x, y, strafe)
        override fun grabUpdate(x: Int, y: Int) { rig.grabUpdate(x, y); shown = rig.getTransform().position }
        override fun grabEnd() = rig.grabEnd()
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            val distance = length(shown - pivot)
            val next = zoomedDistanceForPinch(distance, prevSeparation, currSeparation, nativeFit * minZoomDistanceFactor, nativeFit * maxZoomDistanceFactor)
            shown = pivot + (shown - pivot) * (next / distance)
        }
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }

    private inner class Replay {
        var modelInstance: Any? = Any()
        var modelKey: Any = "first"
        var contentKey: Any? = animationContentKey(modelKey, modelInstance)
        var target = Position(0f)
        var home = Position(0f, 1.1f, 4f)
        var sourceEye = home
        var now = 0L
        val expectedState = ViewerStateOracle()
        var published: Float? = null
        var distance: Float? = null
        var composedDistance: Float? = null
        var touched = false
        var yaw = 0f
        var scriptedOrbit = false
        var openingProgress = 1f
        var framingStep: (() -> Unit)? = null
        val afterFrame = mutableListOf<() -> Unit>()
        var checkBounds = false
        val frames = mutableListOf<Frame>()
        val fit = length(home - target)
        // 10% of the starting radius per 60 Hz frame: rejects the former 13% event
        // discontinuity. Flights retain their independent endpoint/easing derivative bound.
        var frameBudget = fit * 6f * DT
        val minFactor = when (surface) { "Studio" -> CameraRig.MIN_DISTANCE_SCALE; "ModelViewer", "Home" -> VIEWER_MIN_ZOOM_FACTOR; else -> 0.15f }
        val maxFactor = when (surface) { "Studio" -> CameraRig.MAX_DISTANCE_SCALE; "ModelViewer", "Home" -> VIEWER_MAX_ZOOM_FACTOR; else -> 8f }
        var entranceProgress = 1f
        val entrance = EntranceCameraManipulator({ sourceEye }, { target }, { entranceProgress })
        // The script is private in AnimationPhysicsDemo.kt; keep its visibility intact.
        val scripted = if (surface == "Animation") {
            Class.forName("io.github.sceneview.demo.demos.ScriptedCameraManipulator")
                .declaredConstructors.single { it.parameterCount == 5 }.also { it.isAccessible = true }
                .newInstance(target, { yaw }, { sourceEye.z }, { sourceEye.y }, { if (scriptedOrbit) null else sourceEye }) as CameraGestureDetector.CameraManipulator
        } else entrance
        val spin = OrbitSpin()
        // The controller above it takes every gesture, so what is left of Explore's orbit is its
        // turntable around the framing of the moment.
        val orbit = object : CameraGestureDetector.CameraManipulator by scripted {
            override val isFrameActive get() = false
            override fun update(deltaTime: Float) = spin.advance(deltaTime, if (touched) 0f else 18f)
            override fun getTransform() = HeroOrbitCameraManipulator(
                yawProvider = { spin.yawDegrees + yaw }, radius = length(Position(sourceEye.x, 0f, sourceEye.z)),
                yHeight = sourceEye.y - target.y, target = target,
            ).getTransform()
        }
        val continuity = ContinuousCameraManipulator(pivot = { target }, nanoTime = { now }).also {
            it.drive(if (surface == "Explore") orbit else scripted)
        }
        val opening = OpeningMoveCameraManipulator(continuity, { target }, { openingProgress })
        val studio = StudioCameraManipulator(CameraRig.poseOf(home, target), { fit }, inertiaEnabled = { false })
        val camera = ViewerDoubleTapCamera(
            source = { when (surface) { "Explore" -> opening; "Animation" -> continuity; else -> entrance } },
            homeEye = { home }, homeTarget = { target }, modelCenter = { target },
            distanceOverride = { composedDistance }, onDistanceChange = { distance = it; published = it },
            onInteraction = { touched = true; spin.reset(spin.yawDegrees) },
            onGesture = { if (surface == "Animation") { scriptedOrbit = false; sourceEye = home } },
            animationsEnabled = { true }, minZoomFactor = minFactor, maxZoomFactor = maxFactor,
            userFactory = { eye, pivot, fit -> NativeInput(eye, pivot).also {
                it.minZoomDistanceFactor = minFactor * fit / length(eye - pivot)
                it.maxZoomDistanceFactor = maxFactor * fit / length(eye - pivot)
            } },
        )
        val input: CameraGestureDetector.CameraManipulator get() = if (surface == "Studio") studio else camera
        var label = "initial"

        init { input.setViewport(1080, 1920); tick() }

        fun tick() {
            now += 16_666_667L
            framingStep?.invoke()
            expectedState.frame(composedDistance, published)
            input.update(DT)
            val eye = input.getTransform().position // exactly one read per presented frame
            if (surface != "Studio") expectedState.check(camera, "$label frame=${frames.size}")
            else expectedState.checkStudio(studio.isFlying, "$label frame=${frames.size}")
            val pivot = if (surface == "Studio") studio.pose.target else camera.currentTarget()
            val frame = Frame(eye, pivot)
            val previous = frames.lastOrNull()
            frames += frame // retain even the failing frame for debugger inspection
            // Compose commits external values and key effects after this picture.
            // A publication reaches distanceOverride on the next presented frame.
            val effects = afterFrame.toList(); afterFrame.clear(); effects.forEach { it() }
            composedDistance = distance
            if (surface == "Animation") {
                val key = animationContentKey(modelKey, modelInstance)
                if (contentKey != key) { contentKey = key; camera.modelChanged(ViewerModelPolicy.KeepAngle) }
            }

            previous?.let {
                for ((name, step) in listOf("eye" to length(eye - previous.eye), "pivot" to length(pivot - previous.pivot)))
                    assertTrue("$label frame=${frames.lastIndex} $name jump=$step > budget=$frameBudget", step <= frameBudget)
            }
            assertTrue("$label non-finite frame", listOf(eye.x, eye.y, eye.z, pivot.x, pivot.y, pivot.z).all { it.isFinite() })
            if (checkBounds) {
                val radius = length(eye - pivot)
                assertTrue("$label radius=$radius outside slider bounds", radius >= length(home - target) * minFactor - EPS && radius <= length(home - target) * maxFactor + EPS)
            }
        }
        fun waitFrames(count: Int = 90) { repeat(count) { tick() } }
        fun event(name: String, action: () -> Unit) {
            label = name
            when (name) {
                "drag begin", "pinch begin", "reverse pinch begin", "tab release and restore" -> expectedState.free()
                "Hero chip" -> expectedState.fly("ToSource")
                "Recenter" -> expectedState.fly("Home")
            }
            action(); tick()
        }
        fun external(name: String, action: () -> Unit) { label = name; afterFrame += action; tick() }
        fun down() {
            if (surface == "Studio") studio.stopInertia() else {
                val before = camera.state
                camera.down()
                assertEquals("DOWN preserves state", before, camera.state)
            }
        }
        fun up() {
            if (surface != "Studio") {
                val before = camera.state
                camera.up()
                assertEquals("UP preserves state", before, camera.state)
            }
        }
        fun tap() = event("single tap") { down(); input.stopInertia(); up() }
        fun flightBudget(eye: Position, pivot: Position) {
            val before = frames.last()
            val from = orbitFramingOf(before.eye, before.pivot)
            val to = orbitFramingOf(eye, pivot)
            val offset = orbitFramingOffset(from, to)
            // Bound the derivative of the spherical/log-radius path: pivot translation plus
            // max radius times angular and log-distance travel. Add half a starting radius/s.
            // The bound uses the intended endpoints, never the observed steps or a failing run.
            val path = length(pivot - before.pivot) + max(from.distance, to.distance) *
                (abs(Math.toRadians(offset.yawDegrees.toDouble()).toFloat()) + abs(offset.elevation) + abs(ln(offset.distanceScale)))
            frameBudget = (peakEaseSlope * path / 0.45f + fit * 0.5f) * DT
        }
        fun doubleTap(hit: Position? = null) {
            val before = frames.last()
            val close = shouldCloseUp(length(before.eye - before.pivot), length(home - target), length(before.pivot - target))
            val aim = if (close) hit ?: target else target
            flightBudget(if (close) aim + (before.eye - aim) * 0.5f else home, aim)
            expectedState.fly(if (close) "CloseUp" else "Home")
            event("double tap") {
                if (surface == "Studio") {
                    studio.stopInertia()
                    studio.doubleTap(CameraRig.poseOf(home, target), hit, 450)
                } else {
                    camera.down(hit); camera.doubleTapZoom(20, 20, true); camera.stopInertia(); camera.up()
                }
            }
            waitFrames(36)
            assertFalse("double tap flight exceeds 0.6s", if (surface == "Studio") studio.isFlying else camera.isFlying)
            frameBudget = fit * 6f * DT
        }
        // Design: an authored entrance is entered through Flying(ToSource) from the shown pose, never by a direct cut.
        fun resetContent() { expectedState.fly("ToSource"); camera.resetContent() }
        fun recenter() {
            flightBudget(home, target)
            event("Recenter") { if (surface == "Studio") studio.flyTo(CameraRig.poseOf(home, target), 450) else camera.recenter() }
            waitFrames(36)
            frameBudget = fit * 6f * DT
        }
        fun pose(eye: Position, pivot: Position, reason: String) {
            val actual = frames.last()
            assertTrue("$reason eye expected=$eye actual=${actual.eye}", length(actual.eye - eye) < EPS * fit)
            assertTrue("$reason pivot expected=$pivot actual=${actual.pivot}", length(actual.pivot - pivot) < EPS * fit)
        }
        fun rest() {
            label = "30 idle frames"
            val before = frames.last()
            repeat(30) { tick(); pose(before.eye, before.pivot, "idle frame $it") }
        }
        fun close(hit: Position? = null) {
            val before = frames.last().eye
            val aim = hit ?: target
            doubleTap(hit)
            pose(aim + (before - aim) * 0.5f, aim, "close-up x0.5")
            rest()
        }
        fun home() { doubleTap(); pose(home, target, "exact live home including angle"); rest() }
        fun drag(pitchLimit: Boolean = false) {
            event("drag begin") { down(); input.grabBegin(100, 100, false) }
            repeat(if (pitchLimit) 100 else 18) { i ->
                event("drag step") { input.grabUpdate(100 + if (pitchLimit) 0 else (i + 1) * 2, 100 + if (pitchLimit) (i + 1) * 5 else 0) }
            }
            event("drag end") { input.grabEnd(); up() }
            rest()
        }
        fun framing(fullscreen: Boolean) {
            val offset = Position(0f, if (fullscreen) -0.9f else 0.9f, 0f)
            val before = frames.last()
            val initialHome = home
            val initialTarget = target
            val distanceScale = if (fullscreen) 0.8f else 1.25f
            val content = Any()
            val eased = FramingBridge()
            fun framing(translation: Position, scale: Float): DemoMath.ViewerFraming {
                val eye = initialTarget + (initialHome - initialTarget) * scale + translation
                return DemoMath.ViewerFraming(
                    fit * scale, Triple(0f, translation.y, translation.z), Triple(eye.x, eye.y, eye.z),
                )
            }
            eased.retarget(framing(Position(0f), 1f), content, 1f)
            // Same content, new insets: retarget holds until the animation resets its progress.
            eased.retarget(framing(offset, distanceScale), content, 1f)
            val duration = if (fullscreen) 0.6f else 0.35f
            var elapsed = 0f
            external(if (fullscreen) "fullscreen framing" else "Lighting framing") {
                eased.release()
                framingStep = {
                    elapsed += DT
                    val raw = (elapsed / duration).coerceAtMost(1f)
                    val blend = if (fullscreen) ViewerOpeningMove.easing.transform(raw) else FastOutSlowInEasing.transform(raw)
                    val frame = eased.current(blend)
                    target = initialTarget + Position(0f, frame.targetOffset.second, frame.targetOffset.third)
                    home = Position(frame.eyeOffset.first, frame.eyeOffset.second, frame.eyeOffset.third)
                    sourceEye = home
                }
            }
            waitFrames()
            framingStep = null
            pose(before.pivot + offset + (before.eye - before.pivot) * distanceScale,
                before.pivot + offset, "live framing preserves orbit and refits radius")
            rest()
        }
        fun pinch(out: Boolean) {
            checkBounds = true
            event("pinch begin") { down(); input.scrollBegin(0, 0, 100f) }
            // Smaller input steps keep even the far-bound pinch below the tighter frame budget.
            repeat(2400) { event("pinch step") { input.scrollUpdate(0, 0, 100f, if (out) 99.5f else 100.5f) } }
            event("pinch end") { input.scrollEnd(); up() }
            val expected = length(home - target) * if (out) maxFactor else minFactor
            assertEquals("pinch reaches slider bound", expected, length(frames.last().eye - frames.last().pivot), EPS * fit)
            rest()
            event("reverse pinch begin") { down(); input.scrollBegin(0, 0, 100f) }
            val bound = length(frames.last().eye - frames.last().pivot)
            event("first reverse pinch step") { input.scrollUpdate(0, 0, 100f, if (out) 100.5f else 99.5f) }
            val reversed = length(frames.last().eye - frames.last().pivot)
            assertTrue("no dead step at pinch bound", if (out) reversed < bound - EPS else reversed > bound + EPS)
            event("reverse pinch end") { input.scrollEnd(); up() }
            // Same callback/state as the distance slider; explicit user steps have their own speed.
            if (surface == "Studio") studio.setDistance(expected) else distance = expected
            tick(); tick()
            assertEquals("slider and pinch agree", expected, length(frames.last().eye - frames.last().pivot), EPS * fit)
        }
    }

    @Test fun replayMatrixCase() {
        val r = Replay()
        with(r) {
            when (scenario) {
                "13-recenter-same-home" -> {
                    // Explore's rotating source can be at any azimuth when touched.
                    repeat(60) { event("source rotates before touch") { yaw += 1f } }
                    waitFrames(120); tap()
                    recenter()
                    val recentered = frames.last()
                    doubleTap(); doubleTap()
                    pose(recentered.eye, recentered.pivot, "Recenter and double-tap return share one home")
                }
                "sheet-height-change" -> {
                    val window = IntSize(411, 914)
                    val content = Any()
                    val aim = FramingBridge()
                    fun fit(height: Float) = DemoMath.viewerFraming(
                        0.042f, 0.012f, 0.05f, 411f, height, topInset = 80f, bottomInset = 480f,
                    )
                    // The sheet is already open when the rail and tabs finish fading out.
                    val before = fit(760f)
                    val after = fit(914f)
                    assertNotEquals(before, after)
                    aim.retarget(before, content, 1f)
                    val home = FramingState(window, IntSize(411, 760), 80.dp, 24.dp)
                    val next = framingMode(home, window, window, 80.dp, 24.dp)
                    val ease = aim.retarget(after, content, 1f, snap = next.mode == FramingMode.Snap)
                    assertTrue("Releasing Home's bottom padding must ease", ease)
                    assertEquals(before, aim.current(1f))
                    aim.release()
                    assertNotEquals(before, aim.current(0.5f))
                    assertNotEquals(after, aim.current(0.5f))
                }
                "window-rotation", "window-before-constraints" -> {
                    val content = Any()
                    val aim = FramingBridge()
                    val previousWindow = IntSize(914, 411)
                    val window = IntSize(411, 914)
                    fun fit(size: IntSize, bottom: Float = 190f) = DemoMath.viewerFraming(
                        0.042f, 0.012f, 0.05f, size.width.toFloat(), size.height.toFloat(),
                        topInset = 80f, bottomInset = bottom,
                    )
                    val landscape = fit(previousWindow)
                    val portrait = fit(window)
                    assertNotEquals(landscape, portrait)
                    aim.retarget(landscape, content, 1f)
                    // Exercise a settled viewer and a Home hero still following its dock.
                    val blend = if (surface == "Home") {
                        assertTrue(aim.retarget(fit(previousWindow, bottom = 150f), content, 1f))
                        aim.release()
                        0.4f
                    } else 1f
                    var state = FramingState(previousWindow, previousWindow, 80.dp, 24.dp)
                    if (scenario == "window-before-constraints") {
                        // Configuration arrives first, with the old constraints and unchanged bars.
                        state = framingMode(state, window, previousWindow, 80.dp, 24.dp)
                        assertFalse(
                            "Configuration must cancel any pending inset ease before measurement",
                            aim.retarget(landscape, content, blend, snap = state.mode == FramingMode.Snap),
                        )
                        assertEquals(landscape, aim.current(blend))
                        state = state.nextFrame()
                    }
                    val measured = framingMode(state, window, window, 80.dp, 24.dp)
                    val ease = aim.retarget(portrait, content, blend, snap = measured.mode == FramingMode.Snap)
                    assertFalse("Rotation must apply the portrait fit immediately", ease)
                    assertEquals(portrait, aim.current(blend))
                }
                "01-tap-lighting" -> { tap(); framing(false) }
                "01-tap-fullscreen" -> { tap(); framing(true) }
                "02-orbit-lighting" -> { drag(); framing(false) }
                "03-repeat-round-trip" -> repeat(2) { close(); home() }
                "04-recenter-close" -> { close(); recenter(); pose(home, target, "Recenter"); rest(); close() }
                "07-off-center" -> { close(); home(); close(Position(0.7f, 0.25f, 0.2f)) }
                "08-framing-wide-pinch" -> { drag(); framing(false); pinch(false); pinch(true) }
                "08-framing-near-pinch" -> { drag(); framing(true); pinch(false); pinch(true) }
                "08-pinch-bounds" -> { pinch(false); pinch(true); pinch(false) }
                "08-pitch-return" -> { drag(true); pinch(false); home() }
                "05-tracking-round-trip-hero" -> {
                    event("Tracking") { continuity.easeNextCut(); sourceEye = Position(4f, 1.1f, 4f) }
                    waitFrames()
                    // Tracking is outside home tolerance: first tap returns; then a full round trip.
                    home(); close(); home()
                    event("Hero chip") {
                        sourceEye = home; scriptedOrbit = true
                        continuity.easeNextCut(); camera.resumeSource()
                        framingStep = { yaw += 0.25f }
                    }
                    waitFrames()
                    // Hero explicitly requests a moving camera: follow the live turntable, rather
                    // than assert idle against this intentional script (15 degrees per second).
                    val start = frames.last().eye
                    repeat(120) {
                        tick()
                        pose(scripted.getTransform().position, target, "Hero follows rotating plateau")
                    }
                    assertTrue("Hero chip must release the held home", length(frames.last().eye - start) > fit * 0.1f)
                }
                "06-close-reset" -> {
                    close()
                    recenter(); pose(home, target, "Reset"); rest(); close()
                }
                "06-close-tab-return" -> {
                    close(Position(0.6f, 0.25f, 0f))
                    val retained = frames.last()
                    event("tab release and restore") { resetContent(); entrance.startOver(); camera.restorePose(retained.eye, retained.pivot); expectedState.free() }
                    pose(retained.eye, retained.pivot, "tab restores retained rendered pose"); rest(); home()
                }
                "09-moving-focus" -> {
                    target = Position(0.6f, 0.4f, 0f)
                    home = CameraRig.eye(CameraRig.poseFor(CameraView.Hero, target, fit))
                    recenter(); rest()
                    target += Position(0.8f, 0f, 0.2f)
                    home = CameraRig.eye(CameraRig.poseFor(CameraView.Hero, target, fit))
                    recenter(); pose(home, target, "moved focus Recenter"); rest(); close()
                }
                "11-slider-flight-live-framing" -> {
                    drag()
                    val direction = (frames.last().eye - frames.last().pivot) / length(frames.last().eye - frames.last().pivot)
                    val nextHome = Position(0f, 3.6f, 10.7f)
                    val nextTarget = Position(0f, 1f, 0f)
                    flightBudget(nextHome, nextTarget)
                    external("live framing changes") {
                        home = nextHome; target = nextTarget; sourceEye = home
                        camera.modelChanged(ViewerModelPolicy.KeepAngle)
                    }
                    waitFrames(8) // F is still gliding: retain this original slider scenario.
                    val desiredK = 0.8f
                    val desired = length(home - target) * desiredK
                    external("slider during live framing glide") { distance = desired }
                    waitFrames(60)
                    assertEquals("slider k uses live framing", desiredK, length(frames.last().eye - frames.last().pivot) / length(home - target), EPS)
                    pose(target + direction * desired, target, "slider keeps orbit through live framing glide")
                    assertTrue("slider owns Free", camera.state is ViewerDoubleTapCamera.State.Free)
                }
                "11-slider-flight" -> {
                    drag()
                    val before = frames.last()
                    flightBudget(Position(0f, 3.6f, 10.7f), Position(0f, 1f, 0f))
                    external("new fit") {
                        home = Position(0f, 3.6f, 10.7f); target = Position(0f, 1f, 0f); sourceEye = home
                        camera.modelChanged(ViewerModelPolicy.KeepAngle)
                    }
                    waitFrames(60)
                    // Framing is now independent of the camera state. Exercise the distance
                    // edit during an actual close-up flight, after the new framing has landed.
                    val start = frames.last()
                    flightBudget(target + (start.eye - target) * 0.5f, target)
                    expectedState.fly("CloseUp")
                    event("close-up before slider") { camera.doubleTapZoom(20, 20, true) }
                    waitFrames(10)
                    val flightLimit = frameBudget
                    frameBudget = fit * 6f * DT
                    external("slider during flight") { distance = 9f }
                    frameBudget = flightLimit
                    waitFrames(60)
                    assertEquals("slider destination radius", 9f, length(frames.last().eye - frames.last().pivot), EPS * fit)
                    pose(target + (before.eye - before.pivot) / length(before.eye - before.pivot) * 9f, target, "slider keeps new model pivot")
                }
                "12-model-during-return" -> {
                    drag()
                    flightBudget(home, target)
                    event("Hero chip") { camera.resumeScriptedSource() }
                    waitFrames(8)
                    flightBudget(Position(0f, 1.6f, 6f), target)
                    external("model chip during Hero flight") {
                        home = Position(0f, 1.6f, 6f); sourceEye = home
                        // The screen's mode driver announces its new scripted pose.
                        continuity.easeNextCut()
                        camera.modelChanged(ViewerModelPolicy.KeepAngle)
                    }
                    waitFrames(90)
                    pose(home, target, "latest chip owns destination"); rest()
                }
                "10-model-change", "10-delayed-fit", "10-delayed-fit-early" -> {
                    drag()
                    val before = frames.last()
                    if (surface in listOf("ModelViewer", "Home")) {
                        // No subject is drawn between the two instances. Retain the last shown
                        // eye and gaze as the departure for the new authored entrance.
                        home = Position(0f, 0f, 1.4f); sourceEye = home
                        resetContent()
                        home = Position(0f, 1.6f, 6f); sourceEye = home
                        entranceProgress = 0f
                        resetContent()
                        // Design: the new model's authored entrance is joined through Flying(ToSource) from the
                        // shown pose (gaze and eye glide); the source owns the camera once that flight lands.
                        assertTrue("new model glides into the authored entrance from the shown pose", camera.isFlying)
                        // Retain the model-change frame: clearing history here hid the cut.
                        tick(); flightBudget(home, target)
                        repeat(90) { i ->
                            entranceProgress = ViewerOpeningMove.progressAt((i + 1) * DT)
                            tick()
                            if ((i + 2) * DT > 0.45f + DT) pose(entrance.getTransform().position, target, "authored entrance frame $i")
                        }
                        pose(home, target, "authored entrance landed")
                        return
                    }
                    flightBudget(Position(0f, 1.6f, 6f), target)
                    external("model change") {
                        modelKey = "second"; modelInstance = null
                        home = Position(0f, 1.6f, 6f); sourceEye = home
                        if (surface != "Animation") {
                            // Explore recreates its orbit and restarts the opening on a new key.
                            continuity.drive(HeroOrbitCameraManipulator({ 0f }, 6f, 1.6f, target, nanoTime = { now }))
                            openingProgress = 0f
                            var elapsed = 0f
                            framingStep = { elapsed += DT; openingProgress = ViewerOpeningMove.progressAt(elapsed) }
                            camera.modelChanged(ViewerModelPolicy.KeepAngle)
                        }
                    }
                    waitFrames(if (scenario == "10-delayed-fit-early") 4 else 90)
                    if (scenario.startsWith("10-delayed-fit")) {
                        // Same model key: only its real measured framing becomes available now.
                        frameBudget = fit * 6f * DT
                        external("measured bounds arrive after key") {
                            home = Position(0f, 0.9f, 3.2f); target = Position(0f, 0.2f, 0f); sourceEye = home
                            modelInstance = Any()
                            continuity.easeNextCut()
                        }
                        flightBudget(target + (before.eye - before.pivot) *
                            (length(home - target) / length(before.eye - before.pivot)), target)
                        waitFrames(90)
                    }
                    // Content re-fit preserves the user's azimuth and elevation, not the authored angle.
                    val expected = target + (before.eye - before.pivot) * (length(home - target) / length(before.eye - before.pivot))
                    pose(expected, target, "new model preserves user angle")
                    rest()
                }
                else -> error(scenario)
            }
        }
    }
}

/** Independent event oracle: no expected state is read from the controller under test. */
internal class ViewerStateOracle {
    private var expected = "Presenting"
    private var elapsed = 0f
    private var observedExternal: Float? = null
    fun snapshot() = Triple(expected, elapsed, observedExternal)
    fun restore(saved: Triple<String, Float, Float?>) {
        expected = saved.first; elapsed = saved.second; observedExternal = saved.third
    }
    fun free() { expected = "Free" }
    fun present() { expected = "Presenting" }
    fun fly(kind: String) { expected = "Flying($kind)"; elapsed = 0f }
    fun frame(external: Float? = null, published: Float? = null) {
        var restartedBySlider = false
        if (external != observedExternal) {
            observedExternal = external
            if (external != null && external != published) {
                if (expected.startsWith("Flying")) { elapsed = 0f; restartedBySlider = true } else free()
            }
        }
        if (expected.startsWith("Flying") && !restartedBySlider) {
            elapsed += 1f / 60f
            if (elapsed >= 0.45f) expected = when (expected) {
                "Flying(Home)" -> "AtHome"
                "Flying(ToSource)" -> "Presenting"
                else -> "Free"
            }
        }
    }
    fun checkStudio(flying: Boolean, event: String) {
        assertEquals("Studio flight state after $event", expected.startsWith("Flying"), flying)
    }
    fun check(camera: ViewerDoubleTapCamera, event: String) {
        val actual = when (val state = camera.state) {
            ViewerDoubleTapCamera.State.Presenting -> "Presenting"
            is ViewerDoubleTapCamera.State.AtHome -> "AtHome"
            is ViewerDoubleTapCamera.State.Free -> "Free"
            is ViewerDoubleTapCamera.State.Flying -> "Flying(${state.kind})"
        }
        assertEquals("state after $event", expected, actual)
    }
}
