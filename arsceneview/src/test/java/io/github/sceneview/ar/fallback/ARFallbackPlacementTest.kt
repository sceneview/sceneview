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
import kotlin.math.hypot
import kotlin.math.tan
import kotlin.random.Random

/** Where a touch lands on the assumed floor of a [ARFallbackSceneView], and where the model starts. */
class ARFallbackPlacementTest {

    private val x = Float3(1f, 0f, 0f)
    private val level = Quaternion()
    private fun aimedDown(degrees: Float) = Quaternion.fromAxisAngle(x, -degrees)

    private fun assertVector(expected: Float3, actual: Float3, tolerance: Float = 1e-3f) {
        assertEquals("x of $actual", expected.x, actual.x, tolerance)
        assertEquals("y of $actual", expected.y, actual.y, tolerance)
        assertEquals("z of $actual", expected.z, actual.z, tolerance)
    }

    @Test
    fun `the center of the screen is where the camera looks`() {
        assertVector(Float3(0f, 0f, -1f), pixelRay(540f, 1200f, 1080, 2400, 60f, level))
        assertVector(Float3(1f, 0f, 0f), pixelRay(540f, 1200f, 1080, 2400, 60f, Quaternion.fromAxisAngle(Float3(0f, 1f, 0f), -90f)))
    }

    @Test
    fun `the edges of the screen are half a field of view away`() {
        // 60° top to bottom: the top edge is 30° above the axis.
        val top = pixelRay(540f, 0f, 1080, 2400, 60f, level)
        assertEquals(tan(Math.toRadians(30.0)).toFloat(), top.y / -top.z, 1e-4f)
        assertEquals(0f, top.x, 1e-5f)
        // The width covers less: the same focal length over 1080 of 2400 pixels.
        val right = pixelRay(1080f, 1200f, 1080, 2400, 60f, level)
        assertEquals(tan(Math.toRadians(30.0)).toFloat() * 1080 / 2400, right.x / -right.z, 1e-4f)
    }

    @Test
    fun `a ray 45 degrees down meets the floor as far as the phone is high`() {
        assertVector(Float3(0f, 0f, -1.4f), floorPoint(aimedDown(45f) * Float3(0f, 0f, -1f), 1.4f)!!)
        // A lower phone, a nearer point: the assumed height sets every distance.
        assertVector(Float3(0f, 0f, -1.0f), floorPoint(aimedDown(45f) * Float3(0f, 0f, -1f), 1.0f)!!)
    }

    @Test
    fun `a ray at or above the horizon meets no floor`() {
        assertNull(floorPoint(Float3(0f, 0f, -1f), 1.4f))
        assertNull(floorPoint(normalize(Float3(0f, 0.2f, -1f)), 1.4f))
    }

    @Test
    fun `a grazing ray is brought back to the farthest reach, on the same bearing`() {
        val point = floorPoint(normalize(Float3(0.3f, -0.01f, -1f)), 1.4f)!!
        assertEquals(FALLBACK_MAX_DISTANCE, hypot(point.x, point.z), 1e-3f)
        assertEquals(0.3f, point.x / -point.z, 1e-4f)
        assertEquals(0f, point.y, 0f)
    }

    @Test
    fun `a touch on a floor point gives that point back`() {
        val random = Random(11)
        val width = 1080
        val height = 2400
        val fov = 64f
        val eye = 1.4f
        repeat(200) {
            val camera = Quaternion.fromAxisAngle(Float3(0f, 1f, 0f), random.nextFloat() * 360f) *
                aimedDown(20f + random.nextFloat() * 50f) *
                Quaternion.fromAxisAngle(Float3(0f, 0f, 1f), -10f + random.nextFloat() * 20f)
            // A floor point in front of the camera, drawn the way Filament draws it.
            val inCamera = normalize(Float3(-0.2f + random.nextFloat() * 0.4f, -0.3f + random.nextFloat() * 0.6f, -1f))
            val point = floorPoint(camera * inCamera, eye, Float.MAX_VALUE) ?: return@repeat
            val seen = inverse(camera) * (point - Float3(0f, eye, 0f))
            val halfHeight = tan(Math.toRadians(fov / 2.0)).toFloat()
            val px = (seen.x / -seen.z / (halfHeight * width / height) + 1f) / 2f * width
            val py = (1f - seen.y / -seen.z / halfHeight) / 2f * height
            assertVector(point, floorPoint(pixelRay(px, py, width, height, fov, camera), eye, Float.MAX_VALUE)!!, 2e-2f)
        }
    }

    @Test
    fun `the model starts where the phone aims, when that is a sensible distance`() {
        // Aimed 35° down from 1.4 m: the center of the screen meets the floor 2 m away.
        val start = startFloorPoint(aimedDown(35f), 1.4f)
        assertVector(Float3(0f, 0f, -1.4f / tan(Math.toRadians(35.0)).toFloat()), start)
    }

    @Test
    fun `the model starts in the picture when the phone is held up or aimed at the feet`() {
        // Held level, or at the ceiling: as far as the far limit, still below the horizon.
        assertVector(Float3(0f, 0f, -FALLBACK_MAX_START_DISTANCE), startFloorPoint(level, 1.4f))
        assertVector(Float3(0f, 0f, -FALLBACK_MAX_START_DISTANCE), startFloorPoint(aimedDown(-40f), 1.4f))
        // Aimed at the feet: not under the person.
        assertVector(Float3(0f, 0f, -FALLBACK_MIN_START_DISTANCE), startFloorPoint(aimedDown(85f), 1.4f))
        assertVector(Float3(0f, 0f, -FALLBACK_MIN_START_DISTANCE), startFloorPoint(aimedDown(90f), 1.4f))
    }

    @Test
    fun `the model starts in front of the phone whichever way it is turned`() {
        val east = Quaternion.fromAxisAngle(Float3(0f, 1f, 0f), -90f) * aimedDown(35f)
        val start = startFloorPoint(east, 1.4f)
        assertVector(Float3(1.4f / tan(Math.toRadians(35.0)).toFloat(), 0f, 0f), start)
    }

    @Test
    fun `a placed model shows its front to the phone`() {
        // glTF's front is +Z. Straight ahead it needs no turn; to the right it turns to face -X.
        assertEquals(0f, facingPhoneDegrees(Float3(0f, 0f, -2f)), 1e-3f)
        assertEquals(-90f, facingPhoneDegrees(Float3(2f, 0f, 0f)), 1e-3f)
        assertEquals(90f, facingPhoneDegrees(Float3(-2f, 0f, 0f)), 1e-3f)
        assertEquals(0f, facingPhoneDegrees(Float3(0f, 0f, 0f)), 0f)
        for (position in listOf(Float3(1f, 0f, -2f), Float3(-3f, 0f, 1f))) {
            val front = yaw(facingPhoneDegrees(position)) * Float3(0f, 0f, 1f)
            assertVector(normalize(-position), front)
        }
    }

    // ── The state a touch writes to ─────────────────────────────────────────────────────────

    private fun state() = ARFallbackState(1.4f).apply {
        cameraRotation = aimedDown(35f)
        verticalFovDegrees = 64f
        viewSize = androidx.compose.ui.unit.IntSize(1080, 2400)
    }

    @Test
    fun `a touch places the model on the floor under the finger and keeps the way it faces`() {
        val state = state()
        assertNull(state.position)
        state.tap(540f, 1200f)
        val position = state.position
        assertNotNull(position)
        assertVector(Float3(0f, 0f, -1.4f / tan(Math.toRadians(35.0)).toFloat()), position!!)
        assertEquals(0f, state.rotationDegrees, 1e-3f)
        // Lower on the screen is nearer, to the right is to the right. The person had turned
        // the model: moving it does not undo that.
        state.rotationDegrees = 40f
        state.tap(900f, 2000f)
        assertTrue(state.position!!.x > 0f)
        assertTrue(-state.position!!.z < 1.9f)
        assertEquals(40f, state.rotationDegrees, 0f)
    }

    @Test
    fun `a touch on the sky changes nothing`() {
        val state = state().apply { cameraRotation = level }
        state.tap(540f, 100f)
        assertNull(state.position)
    }

    @Test
    fun `a touch before the view has a size changes nothing`() {
        val state = ARFallbackState(1.4f)
        state.tap(10f, 10f)
        assertNull(state.position)
    }

    @Test
    fun `the assumed height and the scale stay within what makes sense`() {
        val state = ARFallbackState(9f)
        assertEquals(3f, state.phoneHeight, 0f)
        state.phoneHeight = 0f
        assertEquals(0.3f, state.phoneHeight, 0f)
        state.phoneHeight = Float.NaN
        assertEquals(0.3f, state.phoneHeight, 0f)
        state.scale = 1000f
        assertEquals(FALLBACK_MAX_SCALE, state.scale, 0f)
        state.scale = 0f
        assertEquals(FALLBACK_MIN_SCALE, state.scale, 0f)
        state.scale = Float.NaN
        assertEquals(FALLBACK_MIN_SCALE, state.scale, 0f)
    }

    @Test
    fun `recentering forgets the place, keeps the size, and re-aims the tracker`() {
        val state = state()
        val tracker = ARFallbackOrientationTracker(ARFallbackTracking.Rotation, imageDelayNanos = 0)
        state.tracker = tracker
        val north = Quaternion.fromAxisAngle(x, 90f)
        // The accelerometer of an upright phone: the rotation is believed once it agrees with it.
        tracker.onAcceleration(0f, 9.81f, 0f, 0)
        tracker.onRotationVector(north.x, north.y, north.z, north.w, 0)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        val turned = Quaternion.fromAxisAngle(Float3(0f, 0f, 1f), 50f) * north
        tracker.onRotationVector(turned.x, turned.y, turned.z, turned.w, 20_000_000)
        assertEquals(50f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
        state.tap(540f, 1200f)
        state.scale = 2f
        state.recenter()
        assertNull(state.position)
        assertEquals("a size the person chose is not theirs to lose", 2f, state.scale, 0f)
        assertEquals(0f, headingDegrees(tracker.camera(0)!!)!!, 1e-2f)
    }
}
