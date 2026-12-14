package io.github.sceneview.demo.ui.viewer

import dev.romainguy.kotlin.math.length
import io.github.sceneview.demo.demos.shouldRestoreViewerOrbit
import org.junit.Assert.*
import org.junit.Test

/** Section 14a: desired behavior, deliberately red against d309522. */
class ViewerDoubleTapRev14Test {
    private val subjects = listOf(
        Rev12Subject("watch", 6.2f, 18f),
        Rev12Subject("car", 4.36f, 8f),
        Rev12Subject("plant", 0.84f, 12f),
    )

    @Test fun homeFlightThroughFirstRealFraming() {
        val failures = mutableListOf<String>()
        for (home in listOf(true, false)) for (s in subjects)
            for (action in listOf("recenter", "twoFinger", "doubleTap")) for (landing in 1..4) {
                val r = Rev12ModelReplay(homeStage = home, first = null)
                r.run(10)
                // A lone double tap chooses Home only away from the starting radius.
                if (action == "doubleTap") r.pinch(80, true, 3f)
                r.drag(8, 0, -25); r.run(10)
                if (action == "doubleTap") {
                    r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(4)
                }
                if (action == "recenter") r.recenter() else {
                    r.camera.down(); r.camera.stopInertia()
                    r.camera.doubleTapZoom(20, 20, action == "doubleTap"); r.camera.up()
                }
                assertEquals("Flying(Home)", r.st())
                // Landing at 1 means before the first update of the flight.
                r.run(landing - 1)
                val first = r.recs.size
                r.land(s); r.run(3); r.present(); r.run(200)
                val frames = r.recs.drop(first)
                val low = frames.minOf { rev12Elevation(it.eye, it.pivot) }
                val floor = frames.minOf { it.eye.y }
                if (low < 8f - 0.0002f || floor < s.eyeFloor - 0.0002f)
                    failures += "home=$home ${s.name} $action landing=$landing elevation=$low floorDepth=${s.eyeFloor - floor}"
                assertEquals("AtHome", r.st())
                assertEquals(0f, length(r.eye() - s.home), s.fit * 0.0002f)
            }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun landingIntent(doubleTap: Boolean) {
        val failures = mutableListOf<String>()
        for (home in listOf(true, false)) {
            val s = subjects.first()
            val r = Rev12ModelReplay(homeStage = home, first = null)
            r.run(10); r.drag(8, 0, -25); r.run(10)
            // First tap precedes composition; the second intent is dispatched after land(),
            // before update(), exactly in the first loaded frame. Compose echoes at tick end.
            r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(3)
            val first = r.recs.size
            r.land(s)
            if (doubleTap) {
                r.camera.down(); r.camera.stopInertia(); r.camera.doubleTapZoom(20, 20, true)
            } else r.recenter()
            r.tick(); r.camera.up(); r.run(2); r.present(); r.run(200)
            val f = r.recs[first]
            // Design, "Premier cadrage réel" point 2 and P3 point 2: the intent starts from the pose the
            // first real framing gives without it, i.e. the pre-load gesture kept as an angle offset on
            // the real home direction (yaw included), at home k, bounded. A twin without the intent gives
            // that pose; the first loaded picture may differ from it by one flight step at most.
            val twin = Rev12ModelReplay(homeStage = home, first = null)
            twin.run(10); twin.drag(8, 0, -25); twin.run(10)
            twin.camera.down(); twin.camera.stopInertia(); twin.tick(); twin.camera.up(); twin.run(3)
            val twinFirst = twin.recs.size
            twin.land(s); twin.tick()
            val expected = twin.recs[twinFirst].eye
            val error = length(f.eye - expected) / s.fit
            val worst = (first + 1 until r.recs.size).filter {
                !r.recs[it].state.startsWith("Flying") && !r.recs[it - 1].state.startsWith("Flying")
            }.maxOf { length(r.recs[it].eye - r.recs[it - 1].eye) / s.fit }
            if (error >= 0.1f || worst > 6f * REV12_DT)
                failures += "home=$home firstError=$error fit firstK=${length(f.eye-f.pivot)/s.fit} nonFlightStep=$worst"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
    @Test fun recenterInFirstLoadedFrame() = landingIntent(false)
    @Test fun doubleTapInFirstLoadedFrame() = landingIntent(true)

    @Test fun emptyHdSwapKeepsLastRealFraming() {
        val s = subjects.first()
        val r = Rev12ModelReplay(homeStage = true, first = s)
        r.pickThroughNull(s, 1000); r.run(120)
        r.recenter(); r.run(60)
        assertEquals("AtHome", r.st())
        r.doubleTap(); r.run(60)
        assertEquals("Free", r.st())
        val pivotError = length(r.pivot() - s.center) / s.fit
        val k = r.radius() / s.fit
        val first = r.recs.size
        r.land(s); r.run(3); r.present(); r.run(200)
        val worst = (first until r.recs.size).filter {
            !r.recs[it].state.startsWith("Flying") && !r.recs[it-1].state.startsWith("Flying")
        }.maxOf { length(r.recs[it].eye - r.recs[it-1].eye) / s.fit }
        assertTrue("empty pivotError=$pivotError k=$k reloadStep=$worst", pivotError < 0.0002f && kotlin.math.abs(k-0.5f) < 0.0002f && worst <= 6f * REV12_DT)
    }

    @Test fun presentingChoosesCloseUpThroughReframeGlide() {
        val failures = mutableListOf<String>()
        for (frame in 1..30) {
            val r = Rev12ExploreReplay(14.88f, 1.7f)
            r.load(); r.run(120)
            r.camera.down(); r.camera.stopInertia(); r.tick(); r.camera.up(); r.run(2)
            r.reframe(14.88f * 1.3f); r.run(frame)
            assertEquals("Presenting", r.st())
            r.camera.down(); r.camera.stopInertia(); r.camera.doubleTapZoom(20, 20, true)
            if (r.st() != "Flying(CloseUp)") failures += "frame=$frame: ${r.st()}"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun tabSnapshotMustBelongToModelBeingRestored() {
        val r = Rev12ModelReplay(first = subjects.first())
        r.drag(8, 5, 0)
        val saved = r.camera.snapshot()
        val savedModel = r.composedKey
        r.pick(subjects[1], 0); r.run(3)
        val newModel = r.composedKey
        assertNotSame(savedModel, newModel)
        // onSelect clears the saved state; disposal of the old composition writes it again.
        // On return restoredOrbit is fresh. The production predicate must reject that stale save.
        val assetKey = "models/watch.glb"
        val reloadedKey = String(assetKey.toCharArray())
        assertNotSame(assetKey, reloadedKey)
        assertTrue("asset identity survives native reload", shouldRestoreViewerOrbit(reloadedKey, false, assetKey))
        assertTrue("same model restores its snapshot", shouldRestoreViewerOrbit(savedModel, false, savedModel))
        assertFalse("restore only once", shouldRestoreViewerOrbit(savedModel, true, savedModel))
        assertFalse("empty scene cannot restore", shouldRestoreViewerOrbit(null, false, savedModel))
        val restore = shouldRestoreViewerOrbit(newModel, false, savedModel)
        if (restore) r.camera.restore(saved)
        assertFalse("snapshot owner matches=${savedModel === newModel}; old snapshot restored=$restore", restore)
    }
}
