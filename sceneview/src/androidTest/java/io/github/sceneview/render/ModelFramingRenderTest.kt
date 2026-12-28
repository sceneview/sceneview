package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.DEFAULT_FRAMING_PADDING
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Measure what the app shows, including the default orbit and the real Filament projection. */
@RunWith(AndroidJUnit4::class)
class ModelFramingRenderTest {
    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @Test
    fun theDefaultOrbitFramesTheFirstModelAndDoesNotBreatheAsItTurns() {
        StageScreen(dark = false).use { screen ->
            measure(screen, wide = false, studio = false)
            measure(screen, wide = true, studio = true)
            measure(screen, wide = false, studio = true, crop = true)
        }
    }

    private fun measure(screen: StageScreen, wide: Boolean, studio: Boolean, crop: Boolean = false) {
        val width = AtomicInteger()
        val height = AtomicInteger()
        val distances = CopyOnWriteArrayList<Float>()
        val file = ball()
        screen.show {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val side = minOf(maxWidth, maxHeight)
                val engine = rememberEngine()
                val camera = rememberCameraNode(engine)
                val subject = remember { arrayOfNulls<ModelNode>(1) }
                SceneView(
                    modifier = Modifier.size(
                        if (wide) side else side * 0.55f,
                        if (wide) side * 0.55f else side,
                    ).onSizeChanged { width.set(it.width); height.set(it.height) },
                    engine = engine,
                    cameraNode = camera,
                    framingPadding = if (crop) -0.2f else DEFAULT_FRAMING_PADDING,
                    stage = if (studio) SceneStage(groundShadow = false, transparentBackground = false)
                        else SceneStage.None,
                    onFrame = {
                        subject[0]?.let { node ->
                            // Start turning on the first presented frame, while the old
                            // diagonal gate would still have considered the model unsettled.
                            if (node.parent != null && distances.size < 5) {
                                distances += camera.worldPosition.z
                                node.rotation = Rotation(y = 9f * distances.size)
                            }
                        }
                    },
                ) {
                    val instance = remember(modelLoader) { modelLoader.createModelInstance(file) }
                    ModelNode(instance, apply = { subject[0] = this })
                }
            }
        }
        val shot = screen.captureWhenStill(120_000) {
            distances.size >= 5 && width.get() > 0 && height.get() > 0 &&
                isRed(screen.capture().getPixel(width.get() / 2, height.get() / 2))
        }
        GoldenImageComparator().saveToDisk(shot, "opening_ball_wide_${wide}_crop_$crop")
        assertTrue("camera Z on the first five frames: $distances",
            distances.size == 5 && distances.max() - distances.min() < 0.001f)
        assertCoverage(shot, width.get(), height.get(), crop)
    }

    private fun isRed(pixel: Int) = Color.red(pixel) > 60 && Color.red(pixel) > Color.green(pixel) * 2

    private fun assertCoverage(shot: Bitmap, w: Int, h: Int, crop: Boolean) {
        var left = w
        var right = -1
        var top = h
        var bottom = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (!isRed(shot.getPixel(x, y))) continue
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
        }
        val fill = maxOf((right - left + 1f) / w, (bottom - top + 1f) / h)
        val message = "red pixels ($left,$top)..($right,$bottom) in ${w}x$h, fill $fill"
        if (crop) {
            // At 125% fill, the ball crosses the portrait edges and its height exceeds
            // the width of the view. A tangent sphere cannot satisfy the latter.
            assertTrue(message, left == 0 && right == w - 1 && bottom - top > w * 1.1f)
            return
        }
        assertTrue(message, fill in 0.78f..0.94f)
        assertTrue(message, minOf(left, top, w - 1 - right, h - 1 - bottom) > minOf(w, h) * 0.02f)
    }

    /** Radius 10, unlit and double-sided. Neither an asset download nor the lighting sets the test. */
    private fun ball(): ByteBuffer {
        val count = 24 * 48 * 6
        val bytes = count * 12
        val json = """{
          "asset":{"version":"2.0"},"extensionsUsed":["KHR_materials_unlit"],
          "scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
          "meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]}],
          "materials":[{"doubleSided":true,"pbrMetallicRoughness":{"baseColorFactor":[1,0,0,1]},
            "extensions":{"KHR_materials_unlit":{}}}],
          "accessors":[{"bufferView":0,"componentType":5126,"count":$count,"type":"VEC3",
            "min":[-10,-10,-10],"max":[10,10,10]}],
          "bufferViews":[{"buffer":0,"byteLength":$bytes}],"buffers":[{"byteLength":$bytes}]
        }""".let { it.padEnd(it.length + (-it.length and 3)) }.toByteArray()
        val size = 28 + json.size + bytes
        val buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x46546C67).putInt(2).putInt(size)
        buffer.putInt(json.size).putInt(0x4E4F534A).put(json)
        buffer.putInt(bytes).putInt(0x004E4942)
        fun vertex(i: Int, j: Int) {
            val a = i * PI / 24
            val b = j * PI / 24
            buffer.putFloat((10 * sin(a) * cos(b)).toFloat())
            buffer.putFloat((10 * cos(a)).toFloat())
            buffer.putFloat((10 * sin(a) * sin(b)).toFloat())
        }
        for (i in 0 until 24) for (j in 0 until 48) {
            vertex(i, j)
            vertex(i + 1, j)
            vertex(i, j + 1)
            vertex(i, j + 1)
            vertex(i + 1, j)
            vertex(i + 1, j + 1)
        }
        return buffer.apply { rewind() }
    }
}
