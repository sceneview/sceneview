package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.PhoenixFlight
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.math.Size
import io.github.sceneview.verticalFovDegreesForFocalLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.tan

/**
 * The Model Viewer's two home framings (#4326): upright the camera aims past the model to lift it
 * into the band between the title and the dock; on a phone held sideways that band is handed to
 * the SDK as `contentPadding` and the model is framed for it alone.
 */
class ViewerHomeFramingTest {

    // The Fox, in glTF units.
    private val fox = Size(26f, 79f, 155f)

    private fun framing(restingAspect: Float?, bottomInset: Float = 300f) = viewerHomeFraming(
        extents = fox,
        viewportWidth = 914f,
        viewportHeight = 411f,
        topInset = 80f,
        bottomInset = bottomInset,
        restingAspect = restingAspect,
    )

    // Rest bounds of the bundled Phoenix in metres after its -135 degree turn.
    private val phoenix = Size(0.970633f, 0.673040f, 0.970633f)
    private val halfTan = tan(Math.toRadians(verticalFovDegreesForFocalLength(VIEWER_FOCAL_LENGTH_MM)) / 2).toFloat()

    @Test
    fun `the animated wings keep the full horizontal fit after the portrait poster`() {
        fun shot(scale: Float, poster: Boolean = false) = viewerHomeFraming(
            phoenix, 411f, 696f, 128f, 104f, null,
            fill = 0.76f, horizontalFill = 0.84f, restFill = scale, posterPose = poster, phoenix = scale < 1f,
        )
        val live = shot(0.84f)
        assertEquals(shot(1f).distance, live.distance, 0.0001f)
        val still = shot(0.84f, poster = true)
        assertEquals(live.distance * 0.84f, still.distance, 0.0001f)

        // Extremal visible wing tips from the skinned clip over one turn, in camera axes.
        fun projectedX(distance: Float, x: Float, depth: Float) =
            411f / 2 + x * 696f / (2 * halfTan * (distance - depth))
        assertTrue(projectedX(still.distance, 0.589f, 0.067f) > 411f)
        assertTrue(projectedX(live.distance, 0.589f, 0.067f) < 411f)
        assertTrue(projectedX(live.distance, -0.587f, 0.077f) > 0f)
    }

    @Test
    fun `a wide stage backs off from the folded poster for the full wingbeat`() {
        fun shot(poster: Boolean) = viewerHomeFraming(
            phoenix, 860f, 320f, 0f, 160f, restingAspect = 860f / 160f,
            fill = 0.76f, horizontalFill = 0.84f, restFill = 0.84f, posterPose = poster, phoenix = true,
        )
        val live = shot(poster = false)
        assertTrue(live.distance > shot(poster = true).distance)
        val pitch = Math.toRadians(ShowroomMath.pitchDegrees(phoenix.x).toDouble())
        val shift = live.targetOffset.second / kotlin.math.cos(pitch).toFloat()
        fun fits(up: Float, depth: Float) = abs(up - shift) < halfTan * (live.distance - depth)
        assertTrue(fits(0.2452f, 0.2536f))
        assertTrue(fits(-0.4446f, 0.4018f))
        // Opaque feathers at 5.10 and 23.1667 seconds projected to -3.03 and 164.62 dp
        // in a 160 dp band. The low stroke at 0.4 s also used to go through the floor.
        assertTrue(fits(0.262473f, 0.280733f))
        assertTrue(fits(-0.447311f, 0.482500f))
        assertTrue(fits(-0.622919f, -0.014757f))
    }

    @Test
    fun `the showroom floor clears the lowest feathers throughout the clip`() {
        val floor = PhoenixFlight.floorY(centerY = 0.262456f)
        assertTrue(floor < -0.345530f) // Opaque feather at 0.4 s.
        assertTrue(floor < -0.364535f) // Outer edge of its mesh.
    }

    @Test
    fun `the wingbeat fits a full turn even with unequal insets or a narrow window`() {
        val pitch = Math.toRadians(ShowroomMath.pitchDegrees(phoenix.x).toDouble())
        val c = kotlin.math.cos(pitch).toFloat()
        val s = kotlin.math.sin(pitch).toFloat()
        fun checkBand(width: Float, height: Float, top: Float, bottom: Float) {
            val live = viewerHomeFraming(
                phoenix, width, height, top, bottom, null,
                fill = 0.76f, horizontalFill = 0.84f, restFill = 0.84f, phoenix = true,
            )
            val shift = live.targetOffset.second / c
            // Measured extremes of the skinned mesh, independent of the fitting profile.
            for ((y, radius) in listOf(
                0.339356f to 0.202059f, 0.305602f to 0.374969f, -0.040720f to 0.633114f,
                -0.579164f to 0.370636f, -0.626991f to 0.224172f,
            )) {
                for (yaw in 0 until 360) {
                    val (x, z) = DemoMath.rotateAroundCentre(radius, 0f, yaw.toFloat())
                    val scale = height / (2f * halfTan * (live.distance - y * s - z * c))
                    val screenY = height / 2f - (y * c - z * s - shift) * scale
                    assertTrue(abs(x * scale) < width / 2f)
                    assertTrue(screenY in top..(height - bottom))
                }
            }
        }
        checkBand(411f, 696f, 128f, 104f)
        checkBand(320f, 900f, 80f, 104f)
        checkBand(600f, 600f, 128f, 104f)
        checkBand(411f, 696f, 80f, 470f)
    }

    @Test
    fun `rotation uses the portrait watch fit immediately even during an inset animation`() {
        val watch = Size(0.042f, 0.012f, 0.05f)
        val landscape = viewerHomeFraming(watch, 914f, 411f, 80f, 190f, 866f / 141f)
        val portrait = viewerHomeFraming(watch, 411f, 914f, 80f, 190f, null)
        assertTrue(portrait.distance > landscape.distance)

        val aim = EasedFraming()
        aim.retarget(landscape, watch, 1f)
        val wide = IntSize(914, 411)
        val tall = IntSize(411, 914)
        var state = FramingState(wide, wide, 80.dp, 24.dp)
        fun snap(size: IntSize): Boolean {
            state = framingMode(state, size, size, 80.dp, 24.dp)
            return state.mode == FramingMode.Snap
        }
        assertFalse(aim.retarget(portrait, watch, 1f, snap = snap(tall)))
        assertEquals(portrait, aim.current(0f))
        assertFalse(aim.isEasing(0f))

        // A sheet still eases within the same surface. Rotate back before it finishes.
        val sheet = viewerHomeFraming(watch, 411f, 914f, 80f, 700f, null)
        assertTrue(aim.retarget(sheet, watch, 1f, snap = snap(tall)))
        assertEquals(portrait, aim.current(1f))
        aim.release()
        assertTrue(aim.isEasing(0.4f))
        assertFalse(aim.retarget(landscape, watch, 0.4f, snap = snap(wide)))
        assertEquals(landscape, aim.current(0.4f))
        assertFalse(aim.isEasing(0.4f))
    }

    @Test
    fun `sideways the camera aims at the model itself`() {
        // The free area is the whole frame as far as the lens is concerned: nothing to aim around.
        framing(restingAspect = 866f / 141f).targetOffset.toList().forEach { assertEquals(0f, it, 0f) }
    }

    @Test
    fun `sideways the framing depends on the free area's aspect and on nothing a sheet moves`() {
        val atRest = framing(restingAspect = 866f / 141f, bottomInset = 190f)
        val underASheet = framing(restingAspect = 866f / 141f, bottomInset = 330f)
        assertEquals(atRest, underASheet)
    }

    @Test
    fun `sideways the model spans the viewer's fill of the band's height`() {
        val fov = verticalFovDegreesForFocalLength(VIEWER_FOCAL_LENGTH_MM)
        val distance = framing(restingAspect = 866f / 141f).distance
        val depthAllowance = fox.z * DemoMath.DEPTH_ALLOWANCE
        val spanned = (fox.y / 2f) / ((distance - depthAllowance) * tan(Math.toRadians(fov) / 2.0).toFloat())
        assertEquals(DemoMath.VIEWER_FILL, spanned, 0.001f)
    }

    @Test
    fun `a car is seen from lower than a watch`() {
        // The showroom's product-shot pitch: a low three-quarter for a car, a tabletop view for
        // something that fits in a hand. Sideways, nothing else lifts the eye.
        fun elevation(extents: Size) = viewerHomeFraming(
            extents = extents, viewportWidth = 0f, viewportHeight = 0f,
            topInset = 0f, bottomInset = 0f, restingAspect = 2f,
        ).let { Math.toDegrees(asin(it.eyeOffset.second / it.distance).toDouble()) }
        val carSize = Size(1.8f, 1.55f, 4.3f)
        val car = elevation(carSize)
        val watch = elevation(Size(0.042f, 0.012f, 0.05f))
        assertEquals(9.0, car, 0.01)
        assertEquals(ShowroomMath.pitchDegrees(4.3f).toDouble(), car, 0.01)
        assertTrue(car < watch)
    }

    @Test
    fun `a narrower free area puts the camera further back`() {
        // Width-limited: a long model in a band barely wider than tall.
        val long = Size(155f, 79f, 26f)
        fun distance(aspect: Float) = viewerHomeFraming(
            extents = long, viewportWidth = 0f, viewportHeight = 0f,
            topInset = 0f, bottomInset = 0f, restingAspect = aspect,
        ).distance
        assertTrue(distance(1.2f) > distance(6f))
    }

    @Test
    fun `upright the camera aims past the model to lift it above the dock`() {
        val framing = framing(restingAspect = null)
        // More covered at the bottom than at the top: the look-at point goes below the model's
        // centre, which draws the model above the window's.
        assertTrue(framing.targetOffset.second < 0f)
    }

    @Test
    fun `upright the camera backs away as the band between the insets shrinks`() {
        val underTheDock = framing(restingAspect = null, bottomInset = 120f)
        val underASheet = framing(restingAspect = null, bottomInset = 300f)
        assertTrue(underASheet.distance > underTheDock.distance)
    }

    @Test
    fun `rotating with Lighting open keeps the column and drops the old sheet height`() {
        val chrome = PaddingValues(top = 80.dp, end = 360.dp, bottom = 24.dp)
        assertEquals(chrome, viewerSceneCover(chrome, lightingCover = 205.dp))
    }

    @Test
    fun `the Lighting sheet covers the scene where it is taller than the dock`() {
        val chrome = PaddingValues(top = 24.dp, bottom = 96.dp)
        val closed = viewerSceneCover(chrome, lightingCover = 0.dp)
        assertEquals(24.dp, closed.calculateTopPadding())
        assertEquals(96.dp, closed.calculateBottomPadding())
        val open = viewerSceneCover(chrome, lightingCover = 205.dp)
        assertEquals(24.dp, open.calculateTopPadding())
        assertEquals(205.dp, open.calculateBottomPadding())
    }
}
