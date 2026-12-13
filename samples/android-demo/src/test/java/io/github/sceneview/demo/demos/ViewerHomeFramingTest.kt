package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.math.Size
import io.github.sceneview.verticalFovDegreesForFocalLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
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
    fun `Explorer Idle fills the phone band and fits at every yaw`() {
        // Metres at the bundled 1.8 m scale, from the pinned GLB's 120-pose Idle envelope.
        val halfWidth = 0.55687f
        val halfHeight = 0.90150f
        val halfDepth = 0.71949f
        val width = 393f
        val height = 852f
        val topInset = 88f
        val bottomInset = 180f // Dock and Surprise me pill.
        val fov = verticalFovDegreesForFocalLength(VIEWER_FOCAL_LENGTH_MM)
        val pitch = ShowroomMath.pitchDegrees(2f * halfHeight)
        val frame = DemoMath.explorerFraming(
            halfWidth, halfHeight, halfDepth, width, height, topInset, bottomInset, fov, pitch,
        )
        val lens = tan(Math.toRadians(fov) / 2.0).toFloat()
        val radians = Math.toRadians(pitch.toDouble())
        val cosPitch = cos(radians).toFloat()
        val sinPitch = sin(radians).toFloat()

        fun project(x: Float, y: Float, z: Float, yaw: Float): Pair<Float, Float> {
            val (turnedX, turnedZ) = DemoMath.rotateAroundCentre(x, z, yaw)
            val dy = y - frame.eyeOffset.second
            val dz = turnedZ - frame.eyeOffset.third
            val depth = -(dy * sinPitch + dz * cosPitch)
            val focalPixels = height / (2f * lens)
            return (width / 2f + focalPixels * turnedX / depth) to
                (height / 2f - focalPixels * (dy * cosPitch - dz * sinPitch) / depth)
        }

        // Project the upper and lower silhouette vertices of the first Idle pose, relative to
        // the envelope centre. The clearance test below separately uses the whole envelope.
        val (_, helmet) = project(-0.02511f, 0.82649f, 0.20300f, EXPLORER_FRONT_YAW)
        val (_, sole) = project(0.04766f, -0.88812f, 0.46740f, EXPLORER_FRONT_YAW)
        val fill = (sole - helmet) / (height - topInset - bottomInset)
        assertTrue("Explorer opening fill = $fill", fill in 0.55f..0.62f)

        for (yaw in 0 until 360) {
            for (x in listOf(-halfWidth, halfWidth)) {
                for (y in listOf(-halfHeight, halfHeight)) {
                    for (z in listOf(-halfDepth, halfDepth)) {
                        val (px, py) = project(x, y, z, yaw.toFloat())
                        assertTrue("Idle envelope at yaw $yaw projects to ($px, $py)",
                            px in 0f..width && py in topInset..(height - bottomInset))
                    }
                }
            }
        }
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
