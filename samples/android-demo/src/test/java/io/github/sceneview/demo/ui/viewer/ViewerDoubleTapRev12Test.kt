package io.github.sceneview.demo.ui.viewer

import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Position
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Section 12a: expectations come from the 2026-12-08 state-machine design.
 * Screen replay copied from the rev11 reviewer probes, not the obsolete rev10 home fixture.
 * Every picture is retained; Compose echoes and key changes follow the rendered picture.
 */
class ViewerDoubleTapRev12Test {
    private val watch = Rev12Subject("watch", 6.2f, 18f)
    private val car = Rev12Subject("car", 4.36f, 8f)
    private val shoe = Rev12Subject("shoe", 0.3f)
    private val plant = Rev12Subject("plant", 0.84f)

    private fun assertHome(r: Rev12ModelReplay) {
        assertEquals("source progress stays at 1", 1f, r.entranceProgress, 0f)
        assertEquals("eye must reach live home; eye=${rev12Format(r.eye())}, k=${r.k()}, elevation=${rev12Elevation(r.eye(), r.pivot())}",
            0f, length(r.eye() - r.home), r.fit() * 0.0002f)
        assertEquals("home pivot", 0f, length(r.pivot() - r.target), r.fit() * 0.0002f)
        assertEquals("Presenting", r.st())
    }

    @Test fun homeColdOpenWithConstantProgressReachesHome() {
        val r = Rev12ModelReplay(homeStage = true, first = null)
        r.land(watch); r.run(200)
        assertHome(r)
    }

    @Test fun homeResetThenShoeDoesNotHoldPreviousEyeForever() {
        val r = Rev12ModelReplay(homeStage = true, first = watch)
        r.recenter(); r.run(60)
        assertEquals("AtHome", r.st())
        assertEquals(0f, length(r.eye() - watch.home), watch.fit * 0.0002f)
        r.pick(shoe, 20)
        assertEquals("Flying(ToSource)", r.st())
        r.run(300)
        assertHome(r)
    }

    @Test fun homeResetThenWatchDoesNotHoldShoeEyeForever() {
        val r = Rev12ModelReplay(homeStage = true, first = shoe)
        r.recenter(); r.run(60)
        assertEquals("AtHome", r.st())
        r.pick(watch, 20); r.run(300)
        assertHome(r)
    }

    @Test fun standaloneQaConstantProgressReachesHome() {
        val r = Rev12ModelReplay(first = null, qa = true)
        r.land(watch); r.run(200)
        assertHome(r)
    }

    private fun radius(f: Rev12Frame) = length(f.eye - f.pivot)
    private fun yaw(f: Position) = atan2(f.x, f.z)
    private fun pitch(f: Position) = asin((f.y / length(f)).coerceIn(-1f, 1f))
    private fun wrap(a: Float): Float { var x = a; while (x > PI.toFloat()) x -= 2f * PI.toFloat(); while (x < -PI.toFloat()) x += 2f * PI.toFloat(); return x }
    private fun turn(a: Rev12Frame, b: Rev12Frame): Float {
        val dot = a.fwd.x * b.fwd.x + a.fwd.y * b.fwd.y + a.fwd.z * b.fwd.z
        return acos((dot / (length(a.fwd) * length(b.fwd))).coerceIn(-1f, 1f))
    }

    @Test fun maxZoomCarToShoeHasNoCutWhenSourceTakesOver() {
        val r = Rev12ModelReplay(first = car)
        r.pinch(300, true, 3f); r.run(10)
        assertEquals(4f, r.k(), 0.0002f)
        r.pick(shoe, 20)
        assertEquals("Flying(ToSource)", r.st())
        r.run(21)
        val landed = r.recs.size
        r.run(200)
        // The handoff itself: the last Flying(ToSource) picture, then the first Presenting one.
        // Presenting returns the source as it is (design, Presenting row), so the authored
        // entrance's own speed is not the controller's to budget. What the controller adds on top
        // of that motion at the handoff is: it must stay within the out-of-flight budget
        // (6 radii/s). The 313da28 bounded destination added a 2.88 -> 4.67 cut here.
        val h = (landed until r.recs.size).first { r.recs[it - 1].state == "Flying(ToSource)" && r.recs[it].state == "Presenting" }
        val a = r.recs[h - 1]; val b = r.recs[h]
        val sa = a.sourceEye!!; val sb = b.sourceEye!!
        assertEquals("Presenting shows the source as it is", 0f, length(b.eye - sb), radius(b) * 1e-4f)
        val added = length((b.eye - a.eye) - (sb - sa))
        assertTrue("source handoff radius ${radius(a)} -> ${radius(b)}; added step=${added / radius(a)} radii (source own step=${length(sb - sa) / radius(a)})",
            added <= radius(a) * 6f * REV12_DT)
        // Compare steps in radii, consistently with the per-frame motion budget.
        val previous = r.recs[h - 2]
        val previousStep = length(a.eye - previous.eye) / radius(previous)
        assertTrue("nonzero previous step", previousStep > 0f)
        val ratio = (length(b.eye - a.eye) / radius(a)) / previousStep
        println("source handoff / previous step=$ratio (budget 1.1)")
        assertTrue("handoff / previous step=$ratio (budget 1.1)", ratio <= 1.1f)
    }

    @Test fun nullableKeyAfterLongLoadKeepsGazeContinuous() {
        val r = Rev12ModelReplay(first = shoe)
        r.drag(6, 8, 0, strafe = true); r.run(20)
        val first = r.recs.size
        // 90 frames > 0.45s: a real null key, not resetContent() or a replacement token.
        r.pickThroughNull(car, 90); r.run(340)
        assertTrue("empty composition was replayed", r.keyChanges.any { it == null } && r.keyChanges.last() != null)
        val i = (first until r.recs.size).maxBy { turn(r.recs[it - 1], r.recs[it]) }
        val a = r.recs[i - 1]; val b = r.recs[i]
        assertTrue("null -> loaded gaze ${Math.toDegrees(turn(a, b).toDouble())} deg at frame=$i ${a.state}->${b.state}",
            turn(a, b) <= 6f * REV12_DT)
    }

    @Test fun standaloneColdOpenPlaysAuthoredDistanceAndYaw() {
        val r = Rev12ModelReplay(first = null)
        r.land(plant); r.run(20)
        // The cover has not lifted: source is still exactly at the authored start.
        val expected = ViewerOpeningMove.eye(plant.home, plant.target, 0f)
        assertEquals("first authored eye (1.65x, 24 degree swing); actual=${rev12Format(r.eye())}, expected=${rev12Format(expected)}",
            0f, length(r.eye() - expected), plant.fit * 0.0002f)
        assertEquals("Presenting", r.st())
        r.present(); r.run(120)
        assertEquals(0f, length(r.eye() - plant.home), plant.fit * 0.0002f)
    }

    @Test fun firstHorizontalDragOutsideMaxKeepsInheritedRadius() {
        val r = Rev12ModelReplay(first = car)
        r.pinch(300, true, 3f); r.run(10)
        r.pick(shoe, 20)
        // Catch the live source outside the band just after the ToSource handoff,
        // rather than waiting until its authored entrance has reached home.
        repeat(100) { if (r.st() != "Presenting") r.tick() }
        r.tick()
        assertEquals("Presenting", r.st())
        assertTrue("source fixture must start beyond max: k=${r.k()}", r.k() > 4f)
        r.camera.down(); r.tick()
        val before = r.radius()
        r.camera.grabBegin(500, 500, false)
        r.camera.grabUpdate(503, 500); r.tick()
        assertEquals("3px horizontal drag must retain inherited k: ${before / r.fit()} -> ${r.k()}", before, r.radius(), before * 0.0002f)
        assertEquals("Free", r.st())
    }

    @Test fun deepLinkDistanceAlsoUsesAuthoredStartingView() {
        val desired = 3f
        val r = Rev12ModelReplay(first = null, deepLink = desired)
        r.land(plant); r.run(20); r.present(); r.run(120)
        assertEquals("camera_distance radius is already correct", desired, r.radius(), 0.0006f)
        val expected = plant.target + (plant.home - plant.target) * (desired / plant.fit)
        assertEquals("camera_distance must finish on home ray after authored entrance; eye=${rev12Format(r.eye())}, expected=${rev12Format(expected)}",
            0f, length(r.eye() - expected), plant.fit * 0.0002f)
        assertEquals("Free", r.st())
    }

    @Test fun exploreGestureBeforeFirstRealFramingResetsProvisionalZoom() {
        val r = Rev12ExploreReplay(14.88f, 1.7f)
        // Eight seconds without a real framing; the first horizontal gesture takes
        // over the provisional source. The large watch bounds arrive afterwards.
        r.run(8 * 60)
        // Starting gaze directions, provisional then real (the turntable never ran: no instance,
        // then a touch stopped it).
        val provisional = r.tgt() - r.homeEye()
        r.drag(4, 3, 0)
        assertEquals("Free", r.st())
        val before = r.recs.last()
        r.load(); r.run(120)
        val end = r.recs.last()
        val realHome = r.tgt() - r.homeEye()
        assertEquals("first real fit must discard provisional k; actual=${r.radius() / r.fit()}", 1f, r.radius() / r.fit(), 0.0002f)
        // Design, "Premier cadrage réel" 2: the gesture is kept as an angle offset from the
        // provisional starting view, re-applied on the real starting direction (then bounded).
        val yawKept = wrap(yaw(end.fwd) - yaw(realHome)) - wrap(yaw(before.fwd) - yaw(provisional))
        val pitchKept = (pitch(end.fwd) - pitch(realHome)) - (pitch(before.fwd) - pitch(provisional))
        assertTrue("gesture yaw offset is retained: off by $yawKept rad", abs(yawKept) <= 0.0005f)
        assertTrue("gesture pitch offset is retained: off by $pitchKept rad", abs(pitchKept) <= 0.0005f)
        r.drag(4, 3, 0); r.run(60)
        assertEquals("next gesture stays at real fit", 1f, r.radius() / r.fit(), 0.0002f)
    }

    @Test fun exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom() {
        val r = Rev12ExploreReplay(14.88f, 1.7f)
        // A parked render loop: advance wall time, not 480 synthetic pictures.
        r.now += 8_000_000_000L
        r.load()
        // Live F has arrived, but no picture with the loaded model has been shown.
        // Input can arrive between update() and the next getTransform().
        r.camera.update(REV12_DT)
        r.camera.down(); r.camera.stopInertia()
        r.camera.grabBegin(500, 500, false)
        r.camera.grabUpdate(503, 500); r.tick()
        r.camera.grabEnd(); r.camera.up(); r.run(120)
        assertEquals("Free", r.st())
        assertEquals("stale provisional picture must not seed the real watch zoom; k=${r.radius() / r.fit()}, pivot=${rev12Format(r.pivot())}",
            1f, r.radius() / r.fit(), 0.0002f)
    }

}
