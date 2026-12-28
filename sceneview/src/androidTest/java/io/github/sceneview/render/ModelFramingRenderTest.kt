package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.DEFAULT_FRAMING_PADDING
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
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

    @Test
    fun theSameBeamEndOnAndBroadsideAsOneMeshFortyMeshesAndWithAnAnimatedPart() {
        StageScreen(dark = false).use { screen ->
            val before = screen.measure("beam_before", beam(), legacy = true)
            assertTrue(before.first.fill in 0.12f..0.17f && before.last.fill in 0.60f..0.66f)
            val after = screen.measure("beam_after", beam())
            assertTrue(after.first.fill in 0.21f..0.27f)
            assertTrue(after.last.fill in 0.94f..0.999f && after.last.margin > 0)
            // Same outer surface. The 40 meshes exceed the shape budget. The moving part
            // is inside the beam so its clip must not change the room left for a turn.
            after.assertSamePixels(screen.measure("beam_40", beam(parts = 40)))
            after.assertSamePixels(screen.measure("beam_animated", beam(animated = true)))
            val tangent = screen.measure("beam_tangent", beam(), Shot.Opening, padding = 0f)
            assertTrue(tangent.first.fill >= 0.98f)
        }
    }

    @Test
    fun aFloorAndAnEntranceAnimationKeepThePreviousPicture() {
        StageScreen(dark = false).use { screen ->
            for (shot in listOf(Shot.Floor, Shot.SizedFloor, Shot.Grow)) {
                val before = screen.measure("${shot}_before", beam(), shot, legacy = true)
                val after = screen.measure("${shot}_after", beam(), shot)
                before.assertSamePixels(after)
                if (shot == Shot.Grow) {
                    assertTrue(after.first.fill in 0.10f..0.15f)
                    assertTrue(after.last.fill in 0.60f..0.66f)
                    assertTrue(after.last.width > 4.8f * after.first.width)
                } else if (shot == Shot.SizedFloor) {
                    assertTrue(after.first.fill in 0.76f..0.83f)
                } else assertTrue(after.first.fill in 0.60f..0.66f)
            }
        }
    }

    @Test
    fun rememberModelInstanceUsesTheShapeAboveTheSynchronousBudget() {
        StageScreen(dark = false).use { screen ->
            // 37,632 positions. With only box corners the sphere would occupy under 70%.
            val before = screen.measure("dense_before", ball(56, 0.4f), Shot.Opening, legacy = true)
            val after = screen.measure("dense_after", ball(56, 0.4f), Shot.Opening)
            assertTrue(before.first.fill in 0.58f..0.65f)
            assertTrue(after.first.fill in 0.80f..0.93f)
        }
    }

    private enum class Shot { Turn, Grow, Floor, SizedFloor, Opening }
    private data class Span(val left: Int, val right: Int, val viewport: Int) {
        val width get() = right - left + 1
        val fill get() = width.toFloat() / viewport
        val margin get() = minOf(left, viewport - 1 - right)
    }
    private data class Frames(val first: Span, val last: Span) {
        fun assertSamePixels(other: Frames) {
            for ((a, b) in listOf(first to other.first, last to other.last)) {
                assertEquals("$a vs $b", a.left.toDouble(), b.left.toDouble(), 2.0)
                assertEquals("$a vs $b", a.right.toDouble(), b.right.toDouble(), 2.0)
            }
        }
    }

    /** Render the previous camera explicitly and the new default through the same loading path. */
    private fun StageScreen.measure(
        name: String,
        bytes: ByteBuffer,
        shot: Shot = Shot.Turn,
        legacy: Boolean = false,
        padding: Float = DEFAULT_FRAMING_PADDING,
    ): Frames {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("framing", ".glb", cache)
        val width = AtomicInteger()
        val height = AtomicInteger()
        val distances = CopyOnWriteArrayList<Float>()
        val grown = AtomicBoolean()
        val floor = shot == Shot.Floor || shot == Shot.SizedFloor
        var advance by mutableStateOf(false)
        try {
            file.outputStream().use { while (bytes.hasRemaining()) it.channel.write(bytes) }
            show {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val side = minOf(maxWidth, maxHeight)
                    val modifier = Modifier.size(side * 0.55f, side)
                        .onSizeChanged { width.set(it.width); height.set(it.height) }
                    val engine = rememberEngine()
                    val camera = rememberCameraNode(engine)
                    val subject = remember { arrayOfNulls<ModelNode>(1) }
                    val observe: (Long) -> Unit = {
                        val node = subject[0]
                        if (node?.parent != null) {
                            // Keep the first presentation and the first unexpected camera move,
                            // even if the second screenshot comes hundreds of frames later.
                            val z = camera.worldPosition.z
                            if (distances.isEmpty() || distances.size == 1 && abs(z - distances[0]) >= 0.001f) {
                                distances += z
                            }
                            if (shot == Shot.Grow && node.scale.x >= 1f) grown.set(true)
                        }
                    }
                    val content: @Composable SceneScope.() -> Unit = {
                        rememberModelInstance(modelLoader, file.absolutePath)?.let { instance ->
                            var scale by remember { mutableFloatStateOf(if (shot == Shot.Grow) 0.2f else 1f) }
                            if (shot == Shot.Grow && advance) LaunchedEffect(instance) {
                                for (i in 1..40) withFrameNanos { scale = 0.2f + i / 50f }
                            }
                            val sideways = floor || shot == Shot.Grow || advance
                            ModelNode(
                                instance, rotation = Rotation(y = if (sideways) 90f else 0f),
                                scale = Scale(scale), scaleToUnits = if (shot == Shot.SizedFloor) 1f else null,
                                apply = { subject[0] = this },
                            )
                            if (floor) {
                                val bottom = if (shot == Shot.SizedFloor) -0.075f else -0.06f
                                PlaneNode(size = Size(4f, 0f, 4f), position = Position(y = bottom))
                            }
                        }
                    }
                    if (legacy) {
                        SceneView(
                            modifier, engine = engine, cameraNode = camera, onFrame = observe,
                            cameraManipulator = rememberCameraManipulator(Position(0f, 0.4f, 2.75f)),
                            content = content,
                        )
                    } else {
                        SceneView(
                            modifier, engine = engine, cameraNode = camera, onFrame = observe,
                            framingPadding = padding, content = content,
                        )
                    }
                }
            }
            fun measureFrame(label: String): Span {
                val image = captureWhenStill(60_000) {
                    (shot != Shot.Grow || !advance || grown.get()) &&
                        distances.isNotEmpty() && width.get() > 0 && height.get() > 0 &&
                        isRed(capture().getPixel(width.get() / 2, height.get() / 2))
                }
                GoldenImageComparator().saveToDisk(image, label)
                val w = width.get()
                var left = w
                var right = -1
                for (y in 0 until height.get()) for (x in 0 until w) {
                    if (!isRed(image.getPixel(x, y))) continue
                    left = minOf(left, x)
                    right = maxOf(right, x)
                }
                assertTrue("$label has no red pixels", right >= left)
                return Span(left, right, w).also { println("$label: $it, ${it.width} px") }
            }
            val first = measureFrame("${name}_opening")
            val last = if (shot == Shot.Turn || shot == Shot.Grow) {
                advance = true
                measureFrame("${name}_end")
            } else first
            assertTrue("$name camera Z from first presentation: $distances",
                distances.size == 1)
            return Frames(first, last)
        } finally {
            file.delete()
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

    /** Red, unlit and double-sided. Neither an asset download nor the lighting sets the test. */
    private fun meshBuffer(
        count: Int,
        x: Float,
        y: Float,
        z: Float,
        parts: Int = 1,
        animated: Boolean = false,
    ): ByteBuffer {
        val positions = count * 12
        val bytes = positions + if (animated) 32 else 0
        val nodes = (0 until parts).map { part ->
            val offset = (2 * part + 1 - parts) * z
            """{"mesh":$part,"translation":[0,0,$offset]}"""
        }.toMutableList()
        val meshes = List(parts) { """{"primitives":[{"attributes":{"POSITION":0},"material":0}]}""" }
        val views = mutableListOf("""{"buffer":0,"byteLength":$positions}""")
        val accessors = mutableListOf("""{"bufferView":0,"componentType":5126,"count":$count,
            "type":"VEC3","min":[-$x,-$y,-$z],"max":[$x,$y,$z]}""")
        if (animated) {
            nodes += """{"mesh":0,"scale":[0.1,0.1,0.1]}"""
            views += """{"buffer":0,"byteOffset":$positions,"byteLength":8}"""
            views += """{"buffer":0,"byteOffset":${positions + 8},"byteLength":24}"""
            accessors += """{"bufferView":1,"componentType":5126,"count":2,"type":"SCALAR","min":[0],"max":[1]}"""
            accessors += """{"bufferView":2,"componentType":5126,"count":2,"type":"VEC3"}"""
        }
        val animation = if (!animated) "" else """
            "animations":[{"samplers":[{"input":1,"output":2}],
            "channels":[{"sampler":0,"target":{"node":$parts,"path":"translation"}}]}],
        """
        val json = """{
          "asset":{"version":"2.0"},"extensionsUsed":["KHR_materials_unlit"],
          "scene":0,"scenes":[{"nodes":[${nodes.indices.joinToString()}]}],"nodes":$nodes,
          "meshes":$meshes,$animation
          "materials":[{"doubleSided":true,"pbrMetallicRoughness":{"baseColorFactor":[1,0,0,1]},
            "extensions":{"KHR_materials_unlit":{}}}],
          "accessors":$accessors,"bufferViews":$views,"buffers":[{"byteLength":$bytes}]
        }""".let { it.padEnd(it.length + (-it.length and 3)) }.toByteArray()
        val size = 28 + json.size + bytes
        val buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0x46546C67).putInt(2).putInt(size)
        buffer.putInt(json.size).putInt(0x4E4F534A).put(json)
        buffer.putInt(bytes).putInt(0x004E4942)
        return buffer
    }

    /** A 16 × 12 × 80 cm beam, assembled from one or more adjacent boxes along Z. */
    private fun beam(parts: Int = 1, animated: Boolean = false): ByteBuffer {
        val z = 0.4f / parts
        val buffer = meshBuffer(36, 0.08f, 0.06f, z, parts, animated)
        for (face in listOf("0132", "4576", "0154", "2376", "0264", "1375")) {
            for (i in intArrayOf(0, 1, 2, 0, 2, 3)) {
                val corner = face[i] - '0'
                buffer.putFloat(if (corner and 1 == 0) -0.08f else 0.08f)
                buffer.putFloat(if (corner and 2 == 0) -0.06f else 0.06f)
                buffer.putFloat(if (corner and 4 == 0) -z else z)
            }
        }
        if (animated) {
            buffer.putFloat(0f).putFloat(1f)
            for (x in listOf(-0.02f, 0.02f)) buffer.putFloat(x).putFloat(0f).putFloat(0f)
        }
        return buffer.apply { rewind() }
    }

    private fun ball(rings: Int = 24, radius: Float = 10f): ByteBuffer {
        val buffer = meshBuffer(rings * rings * 2 * 6, radius, radius, radius)
        fun vertex(i: Int, j: Int) {
            val a = i * PI / rings
            val b = j * PI / rings
            buffer.putFloat((radius * sin(a) * cos(b)).toFloat())
            buffer.putFloat((radius * cos(a)).toFloat())
            buffer.putFloat((radius * sin(a) * sin(b)).toFloat())
        }
        for (i in 0 until rings) for (j in 0 until rings * 2) {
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
