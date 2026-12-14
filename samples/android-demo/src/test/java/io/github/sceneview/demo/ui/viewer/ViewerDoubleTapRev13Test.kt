package io.github.sceneview.demo.ui.viewer

import dev.romainguy.kotlin.math.length
import kotlin.math.atan2
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

/** Section 13a: real screen wiring, provisional pictures included, production unchanged. */
class ViewerDoubleTapRev13Test {
    private val watch = Rev12Subject("watch", 6.2f, 18f)
    private val plant = Rev12Subject("plant", 0.84f, 12f)
    private val car = Rev12Subject("car", 4.36f, 8f)
    private val shoe = Rev12Subject("shoe", 0.3f)
    private fun yaw(f: Rev12Frame) = atan2(f.eye.x - f.pivot.x, f.eye.z - f.pivot.z)
    private fun elevation(f: Rev12Frame) = rev12Elevation(f.eye, f.pivot)

    private fun loadedAfterDrag(s: Rev12Subject, vertical: Boolean, afterHorizontal: Boolean) {
        val r = Rev12ModelReplay(homeStage = true, first = null)
        r.run(10); r.drag(4, if (vertical) 0 else 3, if (vertical) -25 else 0); r.run(20)
        val deltaYaw = yaw(r.recs.last())
        r.land(s)
        val first = r.recs.size
        r.run(3); r.present(); r.run(200)
        val start = if (afterHorizontal) {
            val next = r.recs.size
            r.drag(20, 4, 0); r.run(20)
            next
        } else first
        val frames = r.recs.drop(start)
        val low = frames.minOf(::elevation)
        val floor = frames.minOf { it.eye.y }
        assertTrue("${s.name} min elevation=$low, min eye.y=$floor, floor=${s.eyeFloor}",
            low >= 8f - 0.0002f && floor >= s.eyeFloor - 0.0002f)
        if (!vertical && !afterHorizontal) {
            assertEquals("real home pitch plus provisional pitch delta", s.pitchDeg, elevation(r.recs.last()), 0.0002f)
            assertEquals("provisional yaw delta retained", deltaYaw, yaw(r.recs.last()), 0.0002f)
        }
        assertEquals("Free", r.st())
    }

    private fun firstFit(recenter: Boolean, budget: Boolean) {
        val r = Rev12ModelReplay(homeStage = true, first = null)
        r.run(10)
        if (recenter) { r.recenter(); r.run(40) } else { r.drag(4, 3, 0); r.run(20) }
        r.land(watch)
        val first = r.recs.size
        r.run(120)
        if (budget) {
            // Start with two pictures WITH the model: the empty -> loaded boundary is exempt.
            val steps = (first + 1 until r.recs.size).filter {
                !r.recs[it - 1].state.startsWith("Flying") && !r.recs[it].state.startsWith("Flying")
            }.map { length(r.recs[it].eye - r.recs[it - 1].eye) / watch.fit }
            assertTrue("non-flight sample required", steps.isNotEmpty())
            val worst = steps.max()
            assertTrue("worst non-flight step=$worst fit, budget=0.1", worst <= 6f * REV12_DT)
        } else {
            val f = r.recs[first]
            val k = length(f.eye - f.pivot) / watch.fit
            assertEquals("first loaded picture k=$k, state=${f.state}", 1f, k, 0.0002f)
            assertEquals("real target on first loaded picture", 0f, length(f.pivot - watch.target), watch.fit * 0.0002f)
        }
    }

    private fun liveHome(s: Rev12Subject, doubleTap: Boolean, secondRecenter: Boolean) {
        val r = Rev12ModelReplay(first = null)
        r.run(10)
        if (doubleTap) r.doubleTap() else r.recenter()
        r.run(40)
        assertEquals("empty home", "AtHome", r.st())
        r.land(s); r.run(3); r.present(); r.run(200)
        assertEquals("loaded home", "AtHome", r.st())
        if (secondRecenter) {
            val before = r.eye()
            val start = r.recs.size
            r.recenter(); r.run(60)
            val moved = r.recs.drop(start).maxOf { length(it.eye - before) / s.fit }
            assertEquals("already AtHome: second Recenter moved $moved fit", 0f, moved, 0.0002f)
        } else {
            assertEquals("${s.name} live home elevation", s.pitchDeg, elevation(r.recs.last()), 0.0002f)
            assertEquals("live home eye", 0f, length(r.eye() - s.home), s.fit * 0.0002f)
        }
    }

    @Test fun homeWatchVerticalBeforeLoad() = loadedAfterDrag(watch, true, false)
    @Test fun homeWatchVerticalThenHorizontalBeforeLoad() = loadedAfterDrag(watch, true, true)
    @Test fun homeWatchHorizontalBeforeLoad() = loadedAfterDrag(watch, false, false)
    @Test fun homePlantVerticalBeforeLoad() = loadedAfterDrag(plant, true, false)
    @Test fun homePlantVerticalThenHorizontalBeforeLoad() = loadedAfterDrag(plant, true, true)
    @Test fun homePlantHorizontalBeforeLoad() = loadedAfterDrag(plant, false, false)
    @Test fun firstRealFitAfterGestureFirstPicture() = firstFit(false, false)
    @Test fun firstRealFitAfterGestureStepBudget() = firstFit(false, true)
    @Test fun firstRealFitAfterRecenterFirstPicture() = firstFit(true, false)
    @Test fun firstRealFitAfterRecenterStepBudget() = firstFit(true, true)
    @Test fun watchHomeAfterEmptyRecenterHasLivePitch() = liveHome(watch, false, false)
    @Test fun watchHomeAfterEmptyRecenterSecondRecenterIsStill() = liveHome(watch, false, true)
    @Test fun watchHomeAfterEmptyDoubleTapHasLivePitch() = liveHome(watch, true, false)
    @Test fun watchHomeAfterEmptyDoubleTapSecondRecenterIsStill() = liveHome(watch, true, true)
    @Test fun plantHomeAfterEmptyRecenterHasLivePitch() = liveHome(plant, false, false)
    @Test fun plantHomeAfterEmptyRecenterSecondRecenterIsStill() = liveHome(plant, false, true)
    @Test fun plantHomeAfterEmptyDoubleTapHasLivePitch() = liveHome(plant, true, false)
    @Test fun plantHomeAfterEmptyDoubleTapSecondRecenterIsStill() = liveHome(plant, true, true)
    @Test fun carHomeAfterEmptyRecenterHasLivePitch() = liveHome(car, false, false)
    @Test fun carHomeAfterEmptyRecenterSecondRecenterIsStill() = liveHome(car, false, true)
    @Test fun carHomeAfterEmptyDoubleTapHasLivePitch() = liveHome(car, true, false)
    @Test fun carHomeAfterEmptyDoubleTapSecondRecenterIsStill() = liveHome(car, true, true)

    @Test fun exploreRecenterDuringGlbLoadingUsesLiveHome() {
        val r = Rev12ExploreReplay(14.88f, 1.7f)
        r.camera.recenter(); r.load(); r.run(200)
        assertEquals("AtHome", r.st())
        val expected = rev12Elevation(r.homeEye(), r.tgt())
        assertEquals("fixture real home", 9.88f, expected, 0.01f)
        assertEquals("Explore live elevation", expected, elevation(r.recs.last()), 0.0002f)
    }

    @Test fun sliderWhileWaitingForNextContentAppliesRequestedDistance() {
        val r = Rev12ModelReplay(first = plant)
        r.run(5); r.pick(shoe, 90); r.run(5)
        val desired = plant.fit * 2f
        r.slider(desired); r.run(30)
        assertEquals("slider during load, state=${r.st()}", desired, r.radius(), 0.0006f)
    }

    @Test fun failedNextLoadStopsRequestingFramesWithinOnePointFiveSeconds() {
        val r = Rev12ModelReplay(first = plant)
        r.pick(shoe, 100000); r.run(90)
        assertFalse("after 1.5s: state=${r.st()}, active=${r.camera.isFrameActive}", r.camera.isFrameActive)
        assertFalse("waiting flight ended", r.camera.isFlying)
    }

    @Test fun nonNullInstanceWithoutBoundsDoesNotBlockSourceFlight() {
        val r = Rev12ModelReplay(first = plant)
        val previous = r.composedKey
        r.instance = Any(); r.composedKey = r.instance; r.bounds = null; r.ready = false
        r.camera.contentChanged(previous)
        assertEquals("Flying(ToSource)", r.st())
        r.run(90)
        assertFalse("empty bounds must terminate flight: ${r.st()}", r.camera.isFlying)
        assertFalse("empty bounds must park", r.camera.isFrameActive)
    }

    @Test fun ongoingDragContinuesAcrossFirstRealFraming() {
        val r = Rev12ModelReplay(homeStage = true, first = null)
        r.run(60); r.camera.down(); r.camera.stopInertia(); r.tick()
        r.camera.grabBegin(500, 500, false)
        repeat(10) { r.camera.grabUpdate(500 + (it + 1) * 6, 500); r.tick() }
        val before = yaw(r.recs.last())
        r.land(watch)
        repeat(30) { r.camera.grabUpdate(560 + (it + 1) * 6, 500); r.tick() }
        val moved = abs(yaw(r.recs.last()) - before)
        r.camera.grabEnd(); r.camera.up()
        assertEquals("Free", r.st())
        assertEquals("30 ongoing moves after load: ${Math.toDegrees(moved.toDouble())} degrees", 30 * 6 * 0.003f, moved, 0.0002f)
    }

    @Test fun exploreOngoingDragContinuesAcrossFirstRealFraming() {
        val r = Rev12ExploreReplay(14.88f, 1.7f)
        r.run(60); r.camera.down(); r.camera.stopInertia(); r.tick()
        r.camera.grabBegin(500, 500, false)
        repeat(10) { r.camera.grabUpdate(500 + (it + 1) * 6, 500); r.tick() }
        val before = yaw(r.recs.last())
        r.load()
        repeat(30) { r.camera.grabUpdate(560 + (it + 1) * 6, 500); r.tick() }
        val moved = abs(yaw(r.recs.last()) - before)
        r.camera.grabEnd(); r.camera.up()
        assertEquals("Free", r.st())
        assertEquals("Explore ongoing drag: ${Math.toDegrees(moved.toDouble())} degrees", 30 * 6 * 0.003f, moved, 0.0002f)
    }


    // Review 13, P2: a double tap on the still-empty home stage, the model landing during the
    // close-up flight. The close-up was decided against the provisional framing (no subject):
    // at the first real framing it is re-based like Free (angle offset kept, k of the starting
    // view, bounded), so the camera never ends under the floor (was 1.04 m under it).
    private fun closeUpThroughFirstFraming(s: Rev12Subject, swipe: Boolean, landingAfter: Int, homeStage: Boolean = true) {
        val r = Rev12ModelReplay(homeStage = homeStage, first = null)
        r.run(10)
        if (swipe) { r.drag(8, 0, -25); r.run(10) }
        val deltaYaw = yaw(r.recs.last())
        // The standalone authored source starts farther away; reach the home radius so
        // this scenario actually exercises CloseUp rather than a Home flight.
        if (!homeStage) {
            var guard = 0
            while (r.radius() / r.fit() > 1.02f && guard++ < 800) r.pinch(1, false, 1f)
        }
        r.doubleTap()
        assertEquals("Flying(CloseUp)", r.st())
        r.run(landingAfter)
        val first = r.recs.size
        r.land(s); r.run(3); r.present(); r.run(200)
        val frames = r.recs.drop(first)
        val low = frames.minOf(::elevation)
        val floor = frames.minOf { it.eye.y }
        assertTrue("${s.name} swipe=$swipe n=$landingAfter: min elevation=$low, min eye.y=$floor, floor=${s.eyeFloor}",
            low >= 8f - 0.0002f && floor >= s.eyeFloor - 0.0002f)
        assertEquals("yaw offset retained", deltaYaw, yaw(r.recs.last()), 0.0002f)
        assertEquals("Free", r.st())
        assertEquals("k of the starting view", 1f, r.k(), 0.0002f)
        if (!swipe) assertEquals("no gesture offset: the real starting pitch", s.pitchDeg, elevation(r.recs.last()), 0.0002f)
    }

    @Test fun closeUpThroughFirstFramingWatchSwipe2() = closeUpThroughFirstFraming(watch, true, 2)
    @Test fun closeUpThroughFirstFramingWatchSwipe10() = closeUpThroughFirstFraming(watch, true, 10)
    @Test fun closeUpThroughFirstFramingWatchSwipe20() = closeUpThroughFirstFraming(watch, true, 20)
    @Test fun closeUpThroughFirstFramingPlantSwipe10() = closeUpThroughFirstFraming(plant, true, 10)
    @Test fun closeUpThroughFirstFramingWatchNoSwipe() = closeUpThroughFirstFraming(watch, false, 10)

    @Test fun closeUpThroughFirstFramingCarSwipe() = closeUpThroughFirstFraming(car, true, 10)
    @Test fun closeUpThroughFirstFramingSoloCarSwipe() = closeUpThroughFirstFraming(car, true, 10, false)
    @Test fun closeUpThroughFirstFramingSoloWatchSwipe() = closeUpThroughFirstFraming(watch, true, 10, false)
    @Test fun closeUpThroughFirstFramingSoloPlantSwipe() = closeUpThroughFirstFraming(plant, true, 10, false)

    // Review 13, P3: AtHome renders F, so the double-tap decision must read F too. Explore at
    // home, the framing grows x1.3, a double tap six pictures later (the double-tap helper advances six frames) is a close-up (was: "home",
    // ignored).
    @Test fun doubleTapRightAfterReframeAtHomeIsACloseUp() {
        val r = Rev12ExploreReplay(14.88f, 1.7f)
        r.load(); r.run(120)
        r.twoFinger(); r.run(60)
        assertEquals("AtHome", r.st())
        r.reframe(14.88f * 1.3f); r.run(1)
        r.doubleTap(); r.run(2)
        assertEquals("Flying(CloseUp)", r.st())
    }
}
