package io.github.sceneview.ar.room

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
 * The orientation of a [RoomSceneView] camera from the phone's sensors, on poses whose answer is
 * known without a phone: held upright, laid flat, turned east, turned on its side, tilted down.
 */
class RoomOrientationTest {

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
        val history = RoomOrientationHistory()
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
        val history = RoomOrientationHistory(capacity = 4)
        for (i in 1..10) history.add(i * 1_000L, yaw(i.toFloat()))
        // Only the last four are left: 7 to 10.
        assertEquals(7f, headingDegrees(history.at(0)!!)!!, 1e-2f)
        assertEquals(10f, headingDegrees(history.at(99_000)!!)!!, 1e-2f)
        history.add(500, yaw(50f))
        assertEquals(50f, headingDegrees(history.at(0)!!)!!, 1e-2f)
        assertEquals(500L, history.latestNanos)
    }

    // ── The tracker ─────────────────────────────────────────────────────────────────────────

    private fun RoomOrientationTracker.rotation(device: Quaternion, millis: Long) =
        onRotationVector(device.x, device.y, device.z, device.w, millis * 1_000_000)

    private fun RoomOrientationTracker.rest(millis: Long) = onAcceleration(0f, 9.81f, 0f, millis * 1_000_000)

    @Test
    fun `nothing is tracked before a sensor answers`() {
        val tracker = RoomOrientationTracker(RoomTracking.Rotation)
        assertEquals(RoomTracking.None, tracker.tracking)
        assertNull(tracker.camera(0))
    }

    @Test
    fun `the first pose faces forward whatever the compass says, and turns are kept after it`() {
        val tracker = RoomOrientationTracker(RoomTracking.Rotation, imageDelayNanos = 0)
        tracker.rotation(turned(uprightFacingNorth, 123f), 0)
        assertEquals(RoomTracking.Rotation, tracker.tracking)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // The person turns 30° to their left.
        tracker.rotation(turned(uprightFacingNorth, 153f), 20)
        assertEquals(30f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        tracker.recenter()
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }

    @Test
    fun `the camera is the one of the moment the picture on screen was taken`() {
        val tracker = RoomOrientationTracker(RoomTracking.Rotation, imageDelayNanos = 50_000_000)
        tracker.rotation(uprightFacingNorth, 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        // 20° in 100 ms: the picture on screen is 50 ms old, so it shows 10°.
        tracker.rotation(turned(uprightFacingNorth, 20f), 100)
        assertEquals(10f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }

    @Test
    fun `a rotation sensor that falls silent leaves the tilt, and says so`() {
        val tracker = RoomOrientationTracker(RoomTracking.Rotation, imageDelayNanos = 0)
        tracker.rotation(turned(uprightFacingNorth, 30f), 0)
        tracker.rest(0)
        assertEquals(RoomTracking.Rotation, tracker.tracking)
        // The accelerometer of the same phone keeps answering for more than a second.
        for (t in 20L..1_200L step 20) tracker.rest(t)
        assertEquals(RoomTracking.Tilt, tracker.tracking)
        assertSameRotation(Quaternion(), tracker.camera(0)!!)
        // It comes back.
        tracker.rotation(turned(uprightFacingNorth, 30f), 1_220)
        assertEquals(RoomTracking.Rotation, tracker.tracking)
    }

    @Test
    fun `a phone with an accelerometer only follows the tilt and never claims more`() {
        val tracker = RoomOrientationTracker(RoomTracking.None)
        tracker.rest(0)
        assertEquals(RoomTracking.Tilt, tracker.tracking)
        // A rotation sample nobody asked for is ignored.
        tracker.rotation(turned(uprightFacingNorth, 90f), 10)
        assertEquals(RoomTracking.Tilt, tracker.tracking)
        assertSameRotation(Quaternion(), tracker.camera(0)!!)
    }

    @Test
    fun `a jolt of the hand barely moves the tilt`() {
        val tracker = RoomOrientationTracker(RoomTracking.None)
        for (t in 0L..400L step 20) tracker.rest(t)
        // One 20 ms sample with 3 m/s² sideways, as when the phone is swung.
        tracker.onAcceleration(3f, 9.81f, 0f, 420 * 1_000_000L)
        val up = tracker.camera(0)!! * y
        val degrees = Math.toDegrees(kotlin.math.acos(up.y.coerceIn(-1f, 1f)).toDouble())
        // Unfiltered it would lean by 17°.
        assertTrue("leans by $degrees°", degrees < 2.5)
    }

    @Test
    fun `a compass is smoothed, a gyroscope is not`() {
        val compass = RoomOrientationTracker(RoomTracking.Compass, imageDelayNanos = 0)
        val gyroscope = RoomOrientationTracker(RoomTracking.Rotation, imageDelayNanos = 0)
        for (tracker in listOf(compass, gyroscope)) {
            tracker.rotation(uprightFacingNorth, 0)
            assertNotNull(tracker.camera(0))
            // A 10° jump in one 20 ms sample.
            tracker.rotation(turned(uprightFacingNorth, 10f), 20)
        }
        assertEquals(10f, headingDegrees(gyroscope.camera(0)!!)!!, 1e-2f)
        val smoothed = headingDegrees(compass.camera(0)!!)!!
        assertTrue("moved by $smoothed°", smoothed > 0.3f && smoothed < 1.5f)
        assertEquals(RoomTracking.Compass, compass.tracking)
    }

    @Test
    fun `samples that are not numbers are dropped`() {
        val tracker = RoomOrientationTracker(RoomTracking.Rotation)
        tracker.onRotationVector(Float.NaN, 0f, 0f, 1f, 0)
        tracker.onAcceleration(0f, Float.POSITIVE_INFINITY, 0f, 0)
        assertEquals(RoomTracking.None, tracker.tracking)
    }

    // ── Which sensor ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the best orientation source a phone lists is chosen, and named for what it is`() {
        val accelerometer = SENSOR_ACCELEROMETER
        fun choice(vararg types: Int) = chooseRoomSensor(types.toSet())?.let { it.type to it.tracking }

        // A phone with a gyroscope: the fusion without the compass.
        assertEquals(
            SENSOR_GAME_ROTATION_VECTOR to RoomTracking.Rotation,
            choice(accelerometer, SENSOR_GYROSCOPE, SENSOR_ROTATION_VECTOR, SENSOR_GAME_ROTATION_VECTOR, SENSOR_GEOMAGNETIC_ROTATION_VECTOR),
        )
        assertEquals(
            SENSOR_ROTATION_VECTOR to RoomTracking.Rotation,
            choice(accelerometer, SENSOR_GYROSCOPE, SENSOR_ROTATION_VECTOR),
        )
        // Accelerometer and compass, as on many entry phones.
        assertEquals(
            SENSOR_GEOMAGNETIC_ROTATION_VECTOR to RoomTracking.Compass,
            choice(accelerometer, SENSOR_ROTATION_VECTOR, SENSOR_GEOMAGNETIC_ROTATION_VECTOR),
        )
        // A rotation vector without a gyroscope is built on the compass: it is not called more.
        assertEquals(SENSOR_ROTATION_VECTOR to RoomTracking.Compass, choice(accelerometer, SENSOR_ROTATION_VECTOR))
        // An accelerometer alone, or nothing at all.
        assertNull(choice(accelerometer))
        assertNull(choice())
        // A gyroscope with no fused sensor is not integrated here.
        assertNull(choice(accelerometer, SENSOR_GYROSCOPE))
    }

    @Test
    fun `only the modes with a bearing say the model keeps its place while the phone turns`() {
        assertTrue(RoomTracking.Rotation.holdsBearing)
        assertTrue(RoomTracking.Compass.holdsBearing)
        assertTrue(!RoomTracking.Tilt.holdsBearing)
        assertTrue(!RoomTracking.None.holdsBearing)
        assertTrue(abs(1f) > 0f)
    }
}
