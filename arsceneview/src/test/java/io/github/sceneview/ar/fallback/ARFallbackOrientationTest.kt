package io.github.sceneview.ar.fallback

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The orientation of a [ARFallbackSceneView] camera from the phone's sensors, on poses whose answer is
 * known without a phone: held upright, laid flat, turned east, turned on its side, tilted down.
 */
class ARFallbackOrientationTest {

    private val x = Float3(1f, 0f, 0f)
    private val y = Float3(0f, 1f, 0f)
    private val z = Float3(0f, 0f, 1f)
    private val forward = Float3(0f, 0f, -1f)

    // Android's sensor world: X east, Y north, Z up. A phone held upright in front of a person
    // who faces north has its X east, its Y up and its Z (out of the screen) south.
    private val uprightFacingNorth = Quaternion.fromAxisAngle(x, 90f)

    /** The rotation vector of [device] turned [degrees] about the vertical, counter-clockwise from above. */
    private fun turned(device: Quaternion, degrees: Float) = Quaternion.fromAxisAngle(z, degrees) * device

    private fun camera(sensor: Quaternion, display: Int = 0) =
        normalize(deviceToScene(sensor.x, sensor.y, sensor.z, sensor.w) * screenToDevice(display))

    private fun assertVector(expected: Float3, actual: Float3, tolerance: Float = 1e-4f) {
        assertEquals("x of $actual", expected.x, actual.x, tolerance)
        assertEquals("y of $actual", expected.y, actual.y, tolerance)
        assertEquals("z of $actual", expected.z, actual.z, tolerance)
    }

    private fun assertSameRotation(expected: Quaternion, actual: Quaternion, tolerance: Float = 1e-3f) {
        for (axis in listOf(x, y, z)) assertVector(expected * axis, actual * axis, tolerance)
    }

    @Test
    fun `a phone held upright facing north looks north with the sky up`() {
        val camera = camera(uprightFacingNorth)
        // The scene's -Z is north, +X east, +Y up.
        assertVector(forward, camera * forward)
        assertVector(y, camera * y)
        assertVector(x, camera * x)
        assertEquals(0f, headingDegrees(camera)!!, 1e-3f)
    }

    @Test
    fun `a phone turned to the east looks down the scene's +X`() {
        val camera = camera(turned(uprightFacingNorth, -90f))
        assertVector(x, camera * forward)
        assertVector(y, camera * y)
        // A bearing is a turn about +Y, positive counter-clockwise from above: east is -90.
        assertEquals(-90f, headingDegrees(camera)!!, 1e-3f)
    }

    @Test
    fun `a phone laid flat looks at the floor and takes its bearing from the top of the screen`() {
        // Device axes equal to the sensor world: X east, Y north, Z up, screen to the ceiling.
        val camera = camera(Quaternion())
        assertVector(Float3(0f, -1f, 0f), camera * forward)
        assertVector(forward, camera * y)
        assertEquals(0f, headingDegrees(camera)!!, 1e-3f)
    }

    @Test
    fun `the bearing does not move while the phone tilts from the horizon to the floor`() {
        for (pitch in 0..90 step 5) {
            // Tilting the top of the phone away turns it about its own X, downward.
            val device = turned(uprightFacingNorth, 40f) * Quaternion.fromAxisAngle(x, -pitch.toFloat())
            assertEquals("pitch $pitch", 40f, headingDegrees(camera(device))!!, 1e-2f)
        }
    }

    @Test
    fun `a phone turned on its side still draws an upright picture`() {
        // Display.getRotation() is 90 when the phone was turned a quarter turn counter-clockwise,
        // which is a +90 turn about the device's Z, the axis that leaves the screen.
        val onItsSide = uprightFacingNorth * Quaternion.fromAxisAngle(z, 90f)
        assertSameRotation(Quaternion(), camera(onItsSide, display = 90))
        val onItsOtherSide = uprightFacingNorth * Quaternion.fromAxisAngle(z, -90f)
        assertSameRotation(Quaternion(), camera(onItsOtherSide, display = 270))
        val upsideDown = uprightFacingNorth * Quaternion.fromAxisAngle(z, 180f)
        assertSameRotation(Quaternion(), camera(upsideDown, display = 180))
    }

    @Test
    fun `facing forward removes the bearing and keeps the tilt`() {
        val tilted = camera(turned(uprightFacingNorth, 70f) * Quaternion.fromAxisAngle(x, -30f))
        val level = facingForward(tilted)
        assertEquals(0f, headingDegrees(level)!!, 1e-3f)
        // 30° below the horizon, straight ahead.
        assertVector(Float3(0f, -sin(Math.toRadians(30.0)).toFloat(), -cos(Math.toRadians(30.0)).toFloat()), level * forward)
    }

    @Test
    fun `gravity alone gives an upright camera for an upright phone`() {
        // At rest an accelerometer reads +9.81 m/s² along the axis that points up.
        assertSameRotation(Quaternion(), tiltCamera(Float3(0f, 9.81f, 0f))!!)
    }

    @Test
    fun `gravity alone gives the tilt of a phone aimed at the floor`() {
        // Aimed 30° down, the screen partly faces the ceiling: +Z reads a share of gravity.
        val up = Float3(0f, 9.81f * cos(Math.toRadians(30.0)).toFloat(), 9.81f * sin(Math.toRadians(30.0)).toFloat())
        val camera = tiltCamera(up)!!
        assertVector(Float3(0f, -0.5f, -cos(Math.toRadians(30.0)).toFloat()), camera * forward)
        assertVector(x, camera * x)
    }

    @Test
    fun `gravity alone and the gyroscope agree on everything but the bearing`() {
        val random = Random(7)
        repeat(200) {
            val bearing = random.nextFloat() * 360f
            val pitch = -80f + random.nextFloat() * 110f
            val roll = -30f + random.nextFloat() * 60f
            val display = listOf(0, 90, 180, 270).random(random)
            val device = turned(uprightFacingNorth, bearing) *
                Quaternion.fromAxisAngle(x, pitch) * Quaternion.fromAxisAngle(z, roll)
            val full = camera(device, display)
            // What the accelerometer of that phone reads: the sky's direction in device axes.
            val deviceInScene = deviceToScene(device.x, device.y, device.z, device.w)
            val upInDevice = inverse(deviceInScene) * y * 9.81f
            val upInScreen = inverse(screenToDevice(display)) * upInDevice
            assertSameRotation(facingForward(full), tiltCamera(upInScreen)!!, 2e-3f)
        }
    }

    @Test
    fun `gravity too small to have a direction gives nothing`() {
        assertNull(tiltCamera(Float3(0f, 0f, 0f)))
    }

    @Test
    fun `a phone held upside down still has an orientation`() {
        val camera = tiltCamera(Float3(0f, -9.81f, 0f))!!
        assertVector(Float3(0f, -1f, 0f), camera * y)
    }

    @Test
    fun `the low-pass lets in nothing at once and everything in the end`() {
        assertEquals(0f, lowPass(0f, 0.15f), 0f)
        assertEquals(0.632f, lowPass(0.15f, 0.15f), 1e-3f)
        assertEquals(1f, lowPass(5f, 0.15f), 0f)
        assertEquals(1f, lowPass(0.02f, 0f), 0f)
        assertEquals(1f, lowPass(Float.NaN, 0.15f), 0f)
    }

    @Test
    fun `the history gives the orientation of a past moment`() {
        val history = ARFallbackOrientationHistory()
        assertNull(history.at(0))
        history.add(1_000, yaw(0f))
        history.add(2_000, yaw(10f))
        history.add(3_000, yaw(30f))
        assertEquals(5f, headingDegrees(history.at(1_500)!!)!!, 1e-2f)
        assertEquals(20f, headingDegrees(history.at(2_500)!!)!!, 1e-2f)
        assertEquals(0f, headingDegrees(history.at(0)!!)!!, 1e-2f)
        assertEquals(30f, headingDegrees(history.at(9_000)!!)!!, 1e-2f)
    }

    @Test
    fun `the history forgets what it held when it is full or when the clock steps back`() {
        val history = ARFallbackOrientationHistory(capacity = 4)
        for (i in 1..10) history.add(i * 1_000L, yaw(i.toFloat()))
        // Only the last four are left: 7 to 10.
        assertEquals(7f, headingDegrees(history.at(0)!!)!!, 1e-2f)
        assertEquals(10f, headingDegrees(history.at(99_000)!!)!!, 1e-2f)
        history.add(500, yaw(50f))
        assertEquals(50f, headingDegrees(history.at(0)!!)!!, 1e-2f)
        assertEquals(500L, history.latestNanos)
    }

    // ── The tracker ─────────────────────────────────────────────────────────────────────────

    /** A rotation sample, and by default the accelerometer sample of a phone at rest in that pose. */
    private fun ARFallbackOrientationTracker.rotation(device: Quaternion, millis: Long, atRest: Boolean = true) {
        if (atRest) {
            val up = inverse(deviceToScene(device.x, device.y, device.z, device.w)) * y
            onAcceleration(up.x * 9.81f, up.y * 9.81f, up.z * 9.81f, millis * 1_000_000)
        }
        onRotationVector(device.x, device.y, device.z, device.w, millis * 1_000_000)
    }

    private fun ARFallbackOrientationTracker.rest(millis: Long) = onAcceleration(0f, 9.81f, 0f, millis * 1_000_000)

    @Test
    fun `nothing is tracked before a sensor answers`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation)
        assertEquals(ARFallbackTracking.None, tracker.tracking)
        assertNull(tracker.camera(0))
    }

    @Test
    fun `the first pose faces forward whatever the compass says, and turns are kept after it`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        tracker.rotation(turned(uprightFacingNorth, 123f), 0)
        assertEquals(ARFallbackTracking.Rotation, tracker.tracking)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // The person turns 30° to their left.
        tracker.rotation(turned(uprightFacingNorth, 153f), 20)
        assertEquals(30f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        tracker.recenter()
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }

    @Test
    fun `the camera is the one of the moment the picture on screen was taken`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 50_000_000)
        tracker.rotation(uprightFacingNorth, 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // 20° in 100 ms: the picture on screen is 50 ms old, so it shows 10°.
        tracker.rotation(turned(uprightFacingNorth, 20f), 100)
        assertEquals(10f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }

    @Test
    fun `a rotation sensor that falls silent leaves the tilt, and says so`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        tracker.rotation(turned(uprightFacingNorth, 30f), 0)
        tracker.rest(0)
        assertEquals(ARFallbackTracking.Rotation, tracker.tracking)
        // The accelerometer of the same phone keeps answering for more than a second.
        for (t in 20L..1_200L step 20) tracker.rest(t)
        assertEquals(ARFallbackTracking.Tilt, tracker.tracking)
        assertSameRotation(Quaternion(), tracker.camera(0)!!)
        // It comes back.
        tracker.rotation(turned(uprightFacingNorth, 30f), 1_220)
        assertEquals(ARFallbackTracking.Rotation, tracker.tracking)
    }

    @Test
    fun `a phone with an accelerometer only follows the tilt and never claims more`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.None)
        tracker.rest(0)
        assertEquals(ARFallbackTracking.Tilt, tracker.tracking)
        // A rotation sample nobody asked for is ignored.
        tracker.rotation(turned(uprightFacingNorth, 90f), 10)
        assertEquals(ARFallbackTracking.Tilt, tracker.tracking)
        assertSameRotation(Quaternion(), tracker.camera(0)!!)
    }

    @Test
    fun `a jolt of the hand barely moves the tilt`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.None)
        for (t in 0L..400L step 20) tracker.rest(t)
        // One 20 ms sample with 3 m/s² sideways, as when the phone is swung.
        tracker.onAcceleration(3f, 9.81f, 0f, 420 * 1_000_000L)
        val up = tracker.camera(0)!! * y
        val degrees = Math.toDegrees(kotlin.math.acos(up.y.coerceIn(-1f, 1f)).toDouble())
        // Unfiltered it would lean by 17°.
        assertTrue("leans by $degrees°", degrees < 2.5)
    }

    @Test
    fun `samples that are not numbers are dropped`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation)
        tracker.onRotationVector(Float.NaN, 0f, 0f, 1f, 0)
        tracker.onAcceleration(0f, Float.POSITIVE_INFINITY, 0f, 0)
        assertEquals(ARFallbackTracking.None, tracker.tracking)
    }

    @Test
    fun `a fusion that has not found the vertical yet is not believed`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        // The phone is upright, and the accelerometer says so.
        tracker.rest(0)
        // The fusion starts as if the phone lay flat, turned 40° to the side.
        val lost = turned(Quaternion(), 40f)
        tracker.rotation(lost, 10, atRest = false)
        assertEquals(ARFallbackTracking.Tilt, tracker.tracking)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // It finds the vertical: believed from there, and that pose is the scene's forward.
        tracker.rotation(turned(uprightFacingNorth, 40f), 210)
        assertEquals(ARFallbackTracking.Rotation, tracker.tracking)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        tracker.rotation(turned(uprightFacingNorth, 55f), 310)
        assertEquals(15f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)

        // Two sensors that never agree: the rotation is believed after two seconds anyway.
        val odd = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        odd.rest(0)
        odd.rotation(lost, 10, atRest = false)
        odd.rest(2_100)
        odd.rotation(lost, 2_110, atRest = false)
        assertEquals(ARFallbackTracking.Rotation, odd.tracking)
    }

    // ── How old the picture is ──────────────────────────────────────────────────────────────

    @Test
    fun `the picture's age is measured from its timestamp, and the camera follows it`() {
        val delay = ARFallbackImageDelay()
        val ms = 1_000_000L
        // Nothing drawn yet: the default.
        assertEquals(ARFallbackImageDelay.DEFAULT_NANOS, delay.onFrame(1_000 * ms, 0))
        // A frame every 33 ms; each shows a picture taken 120 ms before it.
        var now = 1_000 * ms
        repeat(6) {
            val shown = now - 120 * ms
            now += 33 * ms
            delay.onFrame(now, shown)
        }
        assertEquals(120 * ms, delay.nanos)
        // The same picture drawn twice, then one frame that came late: the median holds.
        delay.onFrame(now + 16 * ms, now - 33 * ms - 120 * ms)
        now += 33 * ms
        delay.onFrame(now + 33 * ms, now - 300 * ms)
        assertEquals(120 * ms, delay.nanos)

        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = delay.nanos)
        tracker.rotation(uprightFacingNorth, 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // 24° in 240 ms: the picture on screen is 120 ms old, so it shows 12°.
        tracker.rotation(turned(uprightFacingNorth, 24f), 240)
        assertEquals(12f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // 60 ms after the last sample, the picture of 120 ms ago shows 18°.
        assertEquals(18f, headingDegrees(tracker.camera(0, nowNanos = 300 * ms)!!)!!, 1e-2f)
    }

    @Test
    fun `a camera on another clock keeps the default delay`() {
        val delay = ARFallbackImageDelay()
        val hour = 3_600_000_000_000L
        var now = 5 * hour
        repeat(6) {
            now += 33_000_000L
            // Picture timestamps that count from another origin: hours away, or in the future.
            delay.onFrame(now, now - 2 * hour)
            delay.onFrame(now, now + 2 * hour + it)
        }
        assertEquals(ARFallbackImageDelay.DEFAULT_NANOS, delay.nanos)
    }

    @Test
    fun `the model does not move between two pictures of the camera`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        // The first pose is the scene's forward. Then the person turns at 30 degrees a second,
        // a sample every 10 ms.
        tracker.rotation(uprightFacingNorth, 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        for (i in 1..10) tracker.rotation(turned(uprightFacingNorth, 0.3f * i), 10L * i)
        val ms = 1_000_000L
        // A picture arrived at 40 ms: the frames drawn at 50 ms and 66 ms both show it.
        val first = tracker.cameraForImage(0, imageArrivalNanos = 40 * ms, nowNanos = 50 * ms)!!
        assertEquals(1.2f, headingDegrees(first)!!, 1e-2f)
        for (i in 11..13) tracker.rotation(turned(uprightFacingNorth, 0.3f * i), 10L * i)
        val second = tracker.cameraForImage(0, imageArrivalNanos = 40 * ms, nowNanos = 66 * ms)!!
        assertSameRotation(first, second, 0f)
        // The next picture, 33 ms later: one degree further, in one step.
        val third = tracker.cameraForImage(0, imageArrivalNanos = 73 * ms, nowNanos = 83 * ms)!!
        assertEquals(2.19f, headingDegrees(third)!!, 1e-2f)
        // Before any picture the sensors are followed as they come.
        assertEquals(3.9f, headingDegrees(tracker.cameraForImage(0, 0, 130 * ms)!!)!!, 1e-2f)
    }

    @Test
    fun `back from a pause the view faces the way it did, whatever bearing the sensor restarts from`() {
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        tracker.rotation(turned(uprightFacingNorth, 10f), 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        tracker.rotation(turned(uprightFacingNorth, 40f), 20)
        assertEquals(30f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)

        tracker.restart()
        assertEquals("nothing of before the pause is believed", ARFallbackTracking.Tilt, tracker.tracking)
        assertEquals("and the bearing does not move meanwhile", 30f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // The fusion starts over 100 degrees away, and the person turns 5 degrees after that.
        tracker.rotation(turned(uprightFacingNorth, 140f), 5_000)
        assertEquals(ARFallbackTracking.Rotation, tracker.tracking)
        assertEquals(30f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        tracker.rotation(turned(uprightFacingNorth, 145f), 5_020)
        assertEquals(35f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)

        tracker.recenter()
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }

    @Test
    fun `without a gyroscope a hand that leans does not slide the model sideways`() {
        // Aimed 45 degrees down, then rolled about the line of sight: 5 degrees used to move
        // the model 2.9 degrees to the side (90 px), 10 degrees 5.8, 30 degrees 17.
        for (roll in listOf(-30f, -10f, -5f, 0f, 5f, 10f, 30f)) {
            val held = Quaternion.fromAxisAngle(x, -45f) * Quaternion.fromAxisAngle(z, roll)
            val camera = tiltCamera(inverse(held) * y)!!
            assertVector(Float3(0f, -0.7071f, -0.7071f), camera * forward, 1e-3f)
            assertEquals("roll $roll", 0f, headingDegrees(camera)!!, 0.05f)
        }
        // And with a gyroscope the same lean leaves the bearing alone.
        val level = camera(turned(uprightFacingNorth, 20f) * Quaternion.fromAxisAngle(x, -45f))
        val leaning = camera(turned(uprightFacingNorth, 20f) * Quaternion.fromAxisAngle(x, -45f) * Quaternion.fromAxisAngle(z, 5f))
        assertEquals(headingDegrees(level)!!, headingDegrees(leaning)!!, 0.05f)
    }

    @Test
    fun `the reported mode does not change for a frame or two`() {
        val report = ARFallbackTrackingReport()
        val ms = 1_000_000L
        // Start: nothing, the tilt for two frames, then the rotation. Only the rotation is said.
        assertEquals(ARFallbackTracking.None, report.update(ARFallbackTracking.None, 0))
        assertEquals(ARFallbackTracking.None, report.update(ARFallbackTracking.Tilt, 16 * ms))
        assertEquals(ARFallbackTracking.None, report.update(ARFallbackTracking.Rotation, 48 * ms))
        assertEquals(ARFallbackTracking.None, report.update(ARFallbackTracking.Rotation, 340 * ms))
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Rotation, 348 * ms))
        // Back from a pause: the tilt for 100 ms is not said.
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Tilt, 1_000 * ms))
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Tilt, 1_100 * ms))
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Rotation, 1_116 * ms))
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Rotation, 2_000 * ms))
        // A gyroscope that stays silent is said, 300 ms later.
        assertEquals(ARFallbackTracking.Rotation, report.update(ARFallbackTracking.Tilt, 3_000 * ms))
        assertEquals(ARFallbackTracking.Tilt, report.update(ARFallbackTracking.Tilt, 3_300 * ms))
    }
}
