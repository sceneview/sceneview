package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.environment.Environment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberNode
import io.github.sceneview.utils.SurfaceMirrorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * A camera shows the same scene from the same place, whatever the scale of the node that carries it:
 * glTF leaves the scale out of the view ("View Matrix").
 */
@RunWith(AndroidJUnit4::class)
class ScaledCameraRenderTest {
    private val comparator = GoldenImageComparator()

    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @Test
    fun a_camera_under_a_scaled_node_shows_and_records_the_same_scene() {
        var carried by mutableFloatStateOf(1f)
        val recording = Recording()
        StageScreen(dark = false).use { screen ->
            val frames = AtomicInteger()
            screen.show {
                val engine = rememberEngine()
                val carrier = rememberNode(engine)
                val camera = rememberCameraNode(engine)
                remember(carried) {
                    carrier.scale = Scale(carried)
                    camera.parent = carrier
                    camera.worldPosition = Position(x = 1.5f, y = 1.6f, z = 2.4f)
                    camera.lookAt(Position())
                }
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    environment = remember { Environment() },
                    mainLightNode = null,
                    fillLightNode = null,
                    cameraNode = camera,
                    cameraManipulator = null,
                    autoCenterContent = false,
                    surfaceMirrorer = remember {
                        SurfaceMirrorer().apply { startMirroring(recording.surface, width = 180, height = 320) }
                    },
                    onFrame = { if (frames.get() > 0) frames.incrementAndGet() },
                ) {
                    LaunchedEffect(Unit) { frames.incrementAndGet() }
                    val paint = remember(materialLoader) { materialLoader.createColorInstance(Color.LightGray, roughness = 0.8f) }
                    CubeNode(size = Size(3f, 0.1f, 3f), position = Position(y = -0.35f), materialInstance = paint)
                    CubeNode(size = Size(0.5f), materialInstance = paint)
                    LightNode(
                        LightManager.Type.POINT, intensity = 120_000f, position = Position(x = 0.7f, y = 0.6f, z = 0.4f),
                        apply = { falloff(8f) },
                    )
                }
            }
            // A software GPU takes seconds to build the material: until then the view is still, and empty.
            val expected = screen.captureWhenStill(120_000) { frames.get() >= 3 && isLit(screen.capture()) }
            comparator.saveToDisk(expected, "carried_1.0")
            val recorded = recording.last().also { comparator.saveToDisk(it, "recorded_1.0") }
            assertTrue("nothing was recorded", isLit(recorded))
            val other = listOf(0.5f, 0.01f, 0.001f, 100f).filterNot { scale ->
                carried = scale
                Thread.sleep(1_000)
                val shot = screen.captureWhenStill { true }
                val video = recording.last()
                comparator.saveToDisk(shot, "carried_$scale")
                comparator.saveToDisk(video, "recorded_$scale")
                StageScreen.same(expected, shot) && StageScreen.same(recorded, video)
            }
            assertEquals("the scales that change a picture", emptyList<Float>(), other)
        }
        recording.close()
    }

    private fun isLit(shot: Bitmap) = (0 until shot.height step 8).any { y ->
        (0 until shot.width step 8).any { x -> (shot.getPixel(x, y) and 0xFF) > 60 }
    }

    /** What a video recorder would receive, frame after frame. */
    private class Recording : AutoCloseable {
        private val thread = HandlerThread("recording").apply { start() }
        private val reader = ImageReader.newInstance(180, 320, PixelFormat.RGBA_8888, 3)
        private val latest = AtomicReference<Bitmap>()
        val surface: Surface get() = reader.surface

        init {
            // Emptied as it fills: a full queue would hold the scene.
            reader.setOnImageAvailableListener({
                it.acquireLatestImage()?.use { image ->
                    val plane = image.planes[0]
                    val padded = Bitmap.createBitmap(plane.rowStride / 4, image.height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    latest.set(Bitmap.createBitmap(padded, 0, 0, image.width, image.height))
                }
            }, Handler(thread.looper))
        }

        fun last(): Bitmap = checkNotNull(latest.get()) { "no frame was recorded" }

        override fun close() {
            reader.close()
            thread.quitSafely()
        }
    }
}
