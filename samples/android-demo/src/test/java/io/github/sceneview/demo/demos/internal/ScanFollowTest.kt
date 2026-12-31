package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.length
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The heading read off the phone's pose and the centre a drag orbits ([ScanFollow]), and the
 * following state of the orbit camera a drag leaves and Recenter restores (#4628).
 */
class ScanFollowTest {

    /** A phone at [position], turned [yawDegrees] about the vertical, pitched [pitchDegrees]. */
    private fun phone(yawDegrees: Float, pitchDegrees: Float = 0f, position: Float3 = Float3()): DebugPose {
        // q = yaw(Y) * pitch(X): ARCore's world is Y-up, the camera looks down its −Z.
        val yaw = Math.toRadians(yawDegrees.toDouble()) / 2
        val pitch = Math.toRadians(pitchDegrees.toDouble()) / 2
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        return DebugPose(
            position.x, position.y, position.z,
            qx = cy * sp, qy = sy * cp, qz = -sy * sp, qw = cy * cp,
        )
    }

    /** An orbit view a little behind and above [target]. */
    private fun behind(target: Float3, azimuth: Float) =
        OrbitPose(target = target, azimuthDegrees = azimuth, elevationDegrees = 38f, distance = 2.6f)

    private fun assertAngle(expected: Float, actual: Float?) {
        assertNotNull(actual)
        assertEquals(0f, CameraRig.shortestDelta(expected, actual!!), 1e-3f)
    }

    @Test
    fun `a phone facing down -Z has heading 0, the azimuth an orbit camera looks down -Z at`() {
        assertAngle(0f, ScanFollow.headingOf(phone(0f)))
    }

    @Test
    fun `turning the phone left by 90 degrees turns the heading by 90 degrees`() {
        // Yaw +90° about Y turns −Z onto −X: the phone now faces −X.
        val (fx, _, fz) = ScanFollow.forwardOf(phone(90f))
        assertEquals(-1f, fx, 1e-4f)
        assertEquals(0f, fz, 1e-4f)
        assertAngle(90f, ScanFollow.headingOf(phone(90f)))
        assertAngle(-135f, ScanFollow.headingOf(phone(-135f)))
    }

    @Test
    fun `the heading ignores pitch, the phone tilted down at the floor still has its yaw`() {
        assertAngle(30f, ScanFollow.headingOf(phone(30f, pitchDegrees = -60f)))
        assertAngle(30f, ScanFollow.headingOf(phone(30f, pitchDegrees = 45f)))
    }

    @Test
    fun `a phone pointing straight down keeps the last heading instead of a noisy one`() {
        val down = phone(170f, pitchDegrees = -89f)
        assertEquals(42f, ScanFollow.headingOf(down, previous = 42f)!!, 0f)
        assertNull(ScanFollow.headingOf(down, previous = null))
    }

    @Test
    fun `a drag leaves the follow view, Recenter returns to it`() {
        val orbit = ArDebugOrbitCamera(drift = false)
        val changes = mutableListOf<Boolean>()
        orbit.onFollowingChange = { changes += it }
        assertTrue(orbit.following)

        orbit.grabBegin(10, 10, strafe = false)
        orbit.grabUpdate(80, 10)
        orbit.grabEnd()
        assertFalse(orbit.following)

        // Free, it no longer eases onto the phone.
        val before = orbit.pose
        orbit.followTo(behind(Float3(), azimuth = 90f))
        orbit.update(0.1f)
        assertEquals(before, orbit.pose)

        orbit.recenter()
        assertTrue(orbit.following)
        orbit.update(0.1f)
        assertTrue(abs(CameraRig.shortestDelta(before.azimuthDegrees, orbit.pose.azimuthDegrees)) > 0f)
        assertEquals(listOf(false, true), changes)
    }

    @Test
    fun `a pinch leaves the follow view too, and only a change is reported`() {
        val orbit = ArDebugOrbitCamera(drift = false)
        val changes = mutableListOf<Boolean>()
        orbit.onFollowingChange = { changes += it }
        orbit.recenter()
        orbit.scrollBegin(0, 0, 100f)
        orbit.scrollBegin(0, 0, 100f)
        assertEquals(listOf(false), changes)
    }

    @Test
    fun `taking the view over moves its pivot onto the cloud without moving the picture`() {
        val phoneAt = Float3(0f, 1.4f, 0f)
        val orbit = ArDebugOrbitCamera(drift = false).apply { setViewport(1280, 2856) }
        orbit.snapTo(behind(phoneAt, azimuth = 0f))
        // The cloud lies ahead of the phone, down its -Z.
        val cloud = Float3(0.3f, 0.6f, -2.5f)
        orbit.pivot = cloud
        val before = orbit.getTransform()

        orbit.grabBegin(400, 1400, strafe = false)
        val after = orbit.getTransform()
        for ((b, a) in listOf(before.x to after.x, before.y to after.y, before.z to after.z, before.w to after.w)) {
            assertEquals(b.x, a.x, 1e-3f)
            assertEquals(b.y, a.y, 1e-3f)
            assertEquals(b.z, a.z, 1e-3f)
        }
        // The orbit now turns round a point at the cloud's depth, no longer round the phone.
        assertTrue(length(orbit.pose.target - cloud) < length(phoneAt - cloud))
        orbit.grabEnd()
    }

    @Test
    fun `the orbit's centre is the scanned cloud's own, sampled on a large cloud`() {
        assertNull(ScanFollow.cloudCentre(FloatArray(0)))
        val two = ScanFollow.cloudCentre(floatArrayOf(0f, 0f, 0f, 2f, 4f, -6f))!!
        assertEquals(1f, two.x, 1e-6f)
        assertEquals(2f, two.y, 1e-6f)
        assertEquals(-3f, two.z, 1e-6f)
        val big = room(points = 500_000)
        val centre = ScanFollow.cloudCentre(big)!!
        // 25 times the sample: every 25th point is averaged, within a few cm of the true mean.
        for (axis in 0..2) {
            var sum = 0.0
            for (i in 0 until big.size / 3) sum += big[i * 3 + axis]
            val exact = (sum / (big.size / 3)).toFloat()
            assertEquals("axis $axis", exact, floatArrayOf(centre.x, centre.y, centre.z)[axis], 0.1f)
        }
    }

    /**
     * [points] spread on the far and side walls of a 4 m square room centred on (0, −2.5): what a
     * phone at its near edge has scanned ahead of it, the wall behind it not yet.
     */
    private fun room(points: Int): FloatArray {
        val out = FloatArray(points * 3)
        for (i in 0 until points) {
            val t = (i % 1000) / 1000f * 4f - 2f
            val h = (i / 1000 % 25) / 25f * 2.4f
            val (x, z) = when (i % 3) {
                0 -> t to -4.5f
                1 -> -2f to t - 2.5f
                else -> 2f to t - 2.5f
            }
            out[i * 3] = x
            out[i * 3 + 1] = h
            out[i * 3 + 2] = z
        }
        return out
    }
}
