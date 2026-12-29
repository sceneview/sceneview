package io.github.sceneview.render

import android.app.UiAutomation
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.SceneView
import io.github.sceneview.environment.Environment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * `cameraNode = model.cameraNodes.first()` shows what a camera of the app shows from the same place, on
 * an upright screen and on a wide one. In the file, that camera is under a node that is moved, turned
 * and scaled, and has the aspect ratio of another screen, or none.
 */
@RunWith(AndroidJUnit4::class)
class ModelCameraRenderTest {
    private val comparator = GoldenImageComparator()
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @After
    fun upright() {
        device.setRotation(UiAutomation.ROTATION_FREEZE_0)
    }

    @Test
    fun on_an_upright_screen() = compare(wide = false)

    @Test
    fun on_a_wide_screen() = compare(wide = true)

    private fun compare(wide: Boolean) {
        device.setRotation(if (wide) UiAutomation.ROTATION_FREEZE_90 else UiAutomation.ROTATION_FREEZE_0)
        StageScreen(dark = false).use { screen ->
            fun shoot(name: String, file: String, referenceAspect: Double? = null, scaling: Double? = null): Bitmap {
                val frames = AtomicInteger()
                screen.show { Rig(frames, file, referenceAspect, scaling) }
                return screen.captureWhenStill(120_000) { frames.get() >= 3 && isLit(screen.capture()) }
                    .also { comparator.saveToDisk(it, "model_camera_${name}_$wide") }
            }
            val wideLens = RIG.replace("0.7853982", "1.5707963")
            val withRatio = wideLens.replace(""""aspectRatio": 1,""", """"aspectRatio": 1.5,""")
            val withoutRatio = wideLens.replace(""""aspectRatio": 1,""", "")
            assertEquals("four files", 4, setOf(RIG, wideLens, withRatio, withoutRatio).size)

            val expected = shoot("app", withRatio, referenceAspect = 1.5)
            assertEquals(wide, expected.width > expected.height)
            assertTrue("with the ratio of a file", StageScreen.same(expected, shoot("ratio", withRatio)))
            val square = shoot("app_square", withoutRatio, referenceAspect = 1.0)
            assertTrue("with no ratio", StageScreen.same(square, shoot("no_ratio", withoutRatio)))

            // What the app writes there is its own.
            val narrowed = shoot("app_scaled", withRatio, referenceAspect = 1.5, scaling = 0.7)
            assertFalse(StageScreen.same(expected, narrowed))
            assertTrue("with the scaling of the app", StageScreen.same(narrowed, shoot("scaled", withRatio, scaling = 0.7)))
        }
    }

    @Composable
    private fun Rig(frames: AtomicInteger, file: String, referenceAspect: Double?, scaling: Double?) {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val model = remember {
            ModelNode(modelLoader.createModelInstance(ModelHierarchyRenderTest.rig(file)), autoAnimate = false)
        }
        val own = rememberCameraNode(engine) {
            near = 0.1f
            far = 100f
            transform = Transform(
                Position(4.6641016f, 5f, -1.6f),
                Quaternion(0f, 0.8660254f, 0f, 0.5f) * Quaternion(-0.4331855f, 0f, 0f, 0.9013073f),
            )
        }
        val shown = remember {
            (if (referenceAspect != null) own else model.cameraNodes.single()).apply {
                // A file says nothing of it, and `rememberCameraNode` is brighter than Filament.
                setExposure(16f, 1f / 125f, 100f)
                scaling?.let { camera.setScaling(it, 1.0) }
            }
        }
        SceneView(
            Modifier.fillMaxSize().onSizeChanged { size ->
                // A 90° vertical field spans 24 mm at 12 mm. Keep the width on a narrower screen.
                if (referenceAspect != null && size.width > 0 && size.height > 0) {
                    own.focalLength = 12.0 * minOf(1.0, size.width.toDouble() / size.height / referenceAspect)
                }
            },
            engine = engine,
            modelLoader = modelLoader,
            environment = remember { Environment() },
            mainLightNode = null,
            fillLightNode = null,
            cameraNode = shown,
            cameraManipulator = null,
            autoCenterContent = false,
            onFrame = { if (frames.get() > 0) frames.incrementAndGet() },
        ) {
            LaunchedEffect(Unit) { frames.incrementAndGet() }
            NodeLifecycle(model, null)
        }
    }

    private fun isLit(shot: Bitmap) = (0 until shot.height step 8).any { y ->
        (0 until shot.width step 8).any { x -> StageScreen.distance(shot.getPixel(x, y), Color.Black.toArgb()) > 60 }
    }

    private companion object {
        const val RIG = ModelHierarchyRenderTest.RIG
    }
}
