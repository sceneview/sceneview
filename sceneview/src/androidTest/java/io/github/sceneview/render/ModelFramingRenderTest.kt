package io.github.sceneview.render

import android.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.snapshot.ModelThumbnail
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Check the mesh lookup against real gltfio boxes, the lens and the pixels shown by Compose. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalSceneViewApi::class)
class ModelFramingRenderTest {
    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @Test
    fun aRoundModelFillsStudioAndItsThumbnail() {
        withModel(radius = 1f) { path ->
            showModel(path, studio = true)
            assertWidth("studio_ball", 0.80f..0.90f)
            width.set(0)
            show {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val side = minOf(maxWidth, maxHeight)
                    ModelThumbnail(path, "Ball", Modifier.size(side).onSizeChanged { width.set(it.width) })
                }
            }
            assertWidth("thumbnail_ball", 0.78f..0.87f)
        }
    }

    @Test
    fun aModelCanTurnInFrontOfAFixedCamera() {
        withModel(radius = 0.2f) { path ->
            showModel(path, studio = false)
            assertWidth("auto_fit_end", 0.15f..0.21f)
            yaw = 90f
            assertWidth("auto_fit_side", 0.80f..0.90f)
        }
    }

    private val width = AtomicInteger()
    private var yaw by mutableFloatStateOf(0f)

    private fun StageScreen.showModel(path: String, studio: Boolean) = show {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = minOf(maxWidth, maxHeight)
            SceneView(
                Modifier.size(side * 0.55f, side).onSizeChanged { width.set(it.width) },
                stage = if (studio) SceneStage.Studio else SceneStage.None,
                autoFitContent = !studio,
                cameraManipulator = null,
            ) {
                rememberModelInstance(modelLoader, path)?.let {
                    ModelNode(it, scaleToUnits = 1f, rotation = Rotation(y = yaw))
                }
            }
        }
    }

    private fun StageScreen.assertWidth(label: String, expected: ClosedFloatingPointRange<Float>) {
        fun red(pixel: Int) = Color.red(pixel) > 60 && Color.red(pixel) > Color.green(pixel) * 2
        val shot = captureWhenStill(90_000) {
            width.get() > 0 && capture().let { red(it.getPixel(width.get() / 2, minOf(it.width, it.height) / 2)) }
        }
        GoldenImageComparator().saveToDisk(shot, label)
        val w = width.get()
        var left = w
        var right = -1
        for (y in 0 until shot.height) for (x in 0 until w) {
            if (red(shot.getPixel(x, y))) {
                left = minOf(left, x)
                right = maxOf(right, x)
            }
        }
        val fill = (right - left + 1f) / w
        assertTrue("$label spans $left..$right of $w", left > 0 && right < w - 1 && fill in expected)
    }

    /** Red, unlit ellipsoid with 37,632 positions, above the synchronous loader's budget. */
    private fun withModel(radius: Float, test: StageScreen.(String) -> Unit) {
        val rings = 56
        val count = rings * rings * 12
        val bytes = count * 12
        val json = """{
          "asset":{"version":"2.0"},"extensionsUsed":["KHR_materials_unlit"],
          "scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
          "meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]}],
          "materials":[{"doubleSided":true,"pbrMetallicRoughness":{"baseColorFactor":[1,0,0,1]},
            "extensions":{"KHR_materials_unlit":{}}}],
          "accessors":[{"bufferView":0,"componentType":5126,"count":$count,"type":"VEC3",
            "min":[-$radius,-$radius,-1],"max":[$radius,$radius,1]}],
          "bufferViews":[{"buffer":0,"byteLength":$bytes}],"buffers":[{"byteLength":$bytes}]
        }""".let { it.padEnd(it.length + (-it.length and 3)) }.toByteArray()
        val size = 28 + json.size + bytes
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x46546C67).putInt(2).putInt(size)
        buffer.putInt(json.size).putInt(0x4E4F534A).put(json)
        buffer.putInt(bytes).putInt(0x004E4942)
        fun vertex(i: Int, j: Int) {
            val a = i * PI / rings
            val b = j * PI / rings
            buffer.putFloat((radius * sin(a) * cos(b)).toFloat())
            buffer.putFloat((radius * cos(a)).toFloat())
            buffer.putFloat((sin(a) * sin(b)).toFloat())
        }
        for (i in 0 until rings) for (j in 0 until rings * 2) {
            vertex(i, j)
            vertex(i + 1, j)
            vertex(i, j + 1)
            vertex(i, j + 1)
            vertex(i + 1, j)
            vertex(i + 1, j + 1)
        }
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("framing", ".glb", cache)
        try {
            file.writeBytes(buffer.array())
            StageScreen(dark = false).use { it.test(file.absolutePath) }
        } finally {
            file.delete()
        }
    }
}
