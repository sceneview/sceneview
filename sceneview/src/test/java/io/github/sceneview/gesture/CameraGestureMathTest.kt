package io.github.sceneview.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class CameraGestureMathTest {

    @Test fun pinchZoomDelta_zeroSeparationDelta_returnsZero() {
        assertEquals(0f, pinchZoomDelta(100f, 100f, sensitivity = 1f), 1e-6f)
    }

    @Test fun pinchZoomDelta_isTheLogOfTheFingerRatio() {
        assertEquals(ln(2f), pinchZoomDelta(300f, 150f, sensitivity = 1f), 1e-6f)
        assertEquals(-ln(2f), pinchZoomDelta(150f, 300f, sensitivity = 1f), 1e-6f)
    }

    @Test fun pinchZoomDelta_signPreserved_pinchIn() {
        val d = pinchZoomDelta(300f, 100f, sensitivity = 1f)
        assertTrue("expected positive delta for pinch-in (prev > curr)", d > 0f)
    }

    @Test fun pinchZoomDelta_signPreserved_pinchOut() {
        val d = pinchZoomDelta(100f, 300f, sensitivity = 1f)
        assertTrue("expected negative delta for pinch-out (prev < curr)", d < 0f)
    }

    @Test fun pinchZoomDelta_sensitivityScalesOutput() {
        val baseline = pinchZoomDelta(300f, 100f, sensitivity = 1f)
        val scaled = pinchZoomDelta(300f, 100f, sensitivity = 0.5f)
        assertEquals(baseline * 0.5f, scaled, 1e-4f)
    }

    @Test fun pinchZoomDelta_manySmallStepsAddUpToOneLargeStep() {
        // What the per-event pixel curve lacked: 120 events a second or 30, the pinch is the same.
        var separation = 100f
        var steps = 0f
        repeat(72) {
            val next = separation + 100f / 72f
            steps += pinchZoomDelta(separation, next, sensitivity = 1f)
            separation = next
        }
        assertEquals(pinchZoomDelta(100f, 200f, sensitivity = 1f), steps, 1e-4f)
    }

    @Test fun pinchZoomDelta_onlyTheRatioCounts_notThePixels() {
        assertEquals(
            pinchZoomDelta(126f, 176.4f, sensitivity = 1f), pinchZoomDelta(504f, 705.6f, sensitivity = 1f), 1e-5f,
        )
    }

    @Test fun pinchZoomDelta_fingersOnTheSamePoint_moveNothing() {
        assertEquals(0f, pinchZoomDelta(0f, 100f, sensitivity = 1f), 0f)
        assertEquals(0f, pinchZoomDelta(100f, 0f, sensitivity = 1f), 0f)
        assertEquals(0f, pinchZoomDelta(Float.NaN, 100f, sensitivity = 1f), 0f)
    }

    @Test fun pinchZoomDelta_defaultConstants_haveExpectedValues() {
        // 1: the subject follows the fingers. Until 4.84 a gain per damped pixel, 1/60, made the
        // zoom depend on the screen. See PinchFollowsTheFingersTest.
        assertEquals(1f, CameraGestureDetector.DefaultCameraManipulator.DEFAULT_PINCH_ZOOM_SENSITIVITY, 0f)
        assertEquals(pinchZoomDelta(100f, 140f, sensitivity = 1f), pinchZoomDelta(100f, 140f), 0f)
    }

    @Test fun nextFov_pinchOut_decreasesFov() {
        val out = nextFov(currentFov = 60.0, prevSeparation = 100f, currSeparation = 300f,
            range = 10f..120f, speed = 0.05f)
        assertTrue("pinch-out (zoom in) should decrease FOV", out < 60.0)
    }

    @Test fun nextFov_pinchIn_increasesFov() {
        val out = nextFov(currentFov = 60.0, prevSeparation = 300f, currSeparation = 100f,
            range = 10f..120f, speed = 0.05f)
        assertTrue("pinch-in (zoom out) should increase FOV", out > 60.0)
    }

    @Test fun nextFov_clampsToMinimum() {
        val out = nextFov(currentFov = 11.0, prevSeparation = 0f, currSeparation = 1000f,
            range = 10f..120f, speed = 0.05f)
        assertEquals(10.0, out, 1e-9)
    }

    @Test fun nextFov_clampsToMaximum() {
        val out = nextFov(currentFov = 119.0, prevSeparation = 1000f, currSeparation = 0f,
            range = 10f..120f, speed = 0.05f)
        assertEquals(120.0, out, 1e-9)
    }

    @Test fun nextFov_zeroSeparationDelta_isNoOp() {
        val out = nextFov(currentFov = 60.0, prevSeparation = 200f, currSeparation = 200f,
            range = 10f..120f, speed = 0.05f)
        assertEquals(60.0, out, 1e-9)
    }
}
