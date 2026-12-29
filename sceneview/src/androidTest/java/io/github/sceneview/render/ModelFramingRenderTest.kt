package io.github.sceneview.render

import android.graphics.Color
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.romainguy.kotlin.math.length
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FitMode
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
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
import java.util.concurrent.atomic.AtomicReference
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
    fun aNewPathUnderTheSamePivotGetsItsOwnViewAfterAnOrbit() {
        withModel(radius = 1f, offset = 40f) { path ->
            var selected by mutableStateOf("unit_cube_1m.glb")
            var displayed: Node? = null
            val eye = AtomicReference<Position>()
            show {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val engine = rememberEngine()
                    val camera = rememberCameraNode(engine)
                    SceneView(
                        Modifier.size(minOf(maxWidth, maxHeight)).onSizeChanged { width.set(it.width) },
                        engine = engine, cameraNode = camera, stage = SceneStage.Studio,
                        onFrame = { if (displayed?.attachedScene != null) eye.set(camera.worldPosition) },
                    ) {
                        Node(scale = Scale(2f)) { ModelNode(selected, apply = { displayed = this }) }
                    }
                }
            }
            captureWhenStill(90_000) { eye.get() != null }
            val home = checkNotNull(eye.get())
            touch(MotionEvent.ACTION_DOWN, 0.2f to 0.25f)
            drag(listOf(0.2f to 0.25f), dx = 0.15f)
            touch(MotionEvent.ACTION_UP, 0.35f to 0.25f)
            captureWhenStill(90_000) { length(eye.get() - home) > 0.1f }
            assertTrue("the finger must move the camera", length(eye.get() - home) > 0.1f)

            selected = path
            assertWidth("studio_replaced_under_pivot", 0.78f..0.92f)
        }
    }

    @Test
    fun aTurningBarStaysInsideASmallStudioCard() {
        StageScreen(dark = false).use { screen ->
            val presented = AtomicInteger(-1)
            screen.show {
                val angle = yaw
                Box(Modifier.fillMaxSize()) {
                    SceneView(
                        Modifier.size(140.dp).onSizeChanged { width.set(it.width) },
                        stage = SceneStage.Studio, cameraManipulator = null, fitMode = FitMode.Corners,
                        onFrame = { presented.set(angle.toInt()) },
                    ) {
                        val red = remember(materialLoader) {
                            materialLoader.createUnlitColorInstance(androidx.compose.ui.graphics.Color.Red)
                        }
                        CubeNode(size = Size(0.1f, 0.1f, 2f), materialInstance = red, rotation = Rotation(y = angle))
                    }
                }
            }
            screen.assertWidth("studio_card_end", 0.40f..0.60f) { presented.get() == 0 }
            yaw = 90f
            screen.assertWidth("studio_card_side", 0.75f..0.92f) { presented.get() == 90 }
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

    private fun StageScreen.assertWidth(
        label: String, expected: ClosedFloatingPointRange<Float>, ready: () -> Boolean = { true },
    ) {
        fun red(pixel: Int) = Color.red(pixel) > 60 && Color.red(pixel) > Color.green(pixel) * 2
        val shot = captureWhenStill(90_000) {
            ready() && width.get() > 0 && capture().let { image ->
                (0 until image.height step 3).any { red(image.getPixel(width.get() / 2, it)) }
            }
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
    private fun withModel(radius: Float, offset: Float = 0f, test: StageScreen.(String) -> Unit) {
        val rings = 56
        val count = rings * rings * 12
        val bytes = count * 12
        val json = """{
          "asset":{"version":"2.0"},"extensionsUsed":["KHR_materials_unlit"],
          "scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"translation":[$offset,0,0]}],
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
