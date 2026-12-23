package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.LightManager
import io.github.sceneview.DefaultCameraNode
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ShadowReceiverPlaneNode
import io.github.sceneview.node.SphereNode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PanoramaRenderTest {
    @Test
    fun panoramaSkyLightAndShadow() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val harness = RenderTestHarness(256, 256)
        lateinit var loader: EnvironmentLoader
        lateinit var materials: MaterialLoader
        lateinit var camera: Camera
        lateinit var defaultCamera: DefaultCameraNode
        lateinit var defaultPose: DoubleArray
        var ball: SphereNode? = null
        var light: LightNode? = null
        var ground: ShadowReceiverPlaneNode? = null
        val image = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
        val base = Color.rgb(90, 110, 125)
        image.eraseColor(base)
        // Bright patch in the upper hemisphere, to the camera's right (+X).
        for (y in 65..85) for (x in 370..390) image.setPixel(x, y, Color.WHITE)
        try {
            harness.runOnMain {
                loader = EnvironmentLoader(harness.engine, context)
                materials = MaterialLoader(harness.engine, context)
                defaultCamera = DefaultCameraNode(harness.engine)
                camera = defaultCamera.camera
                defaultCamera.setView(harness.view)
                defaultPose = camera.getModelMatrix(DoubleArray(16))
                harness.view.camera = camera
            }
            val env = checkNotNull(runBlocking { loader.loadEquirectEnvironment(image) })
            val source = checkNotNull(env.panoramaLight)
            assertTrue(source.direction.x < 0f)
            assertTrue(source.direction.y < 0f)
            fun capture(name: String): Bitmap {
                harness.runOnMain { harness.renderFrames(8) }
                return harness.capturePixels().also { bitmap ->
                    val folder = File(checkNotNull(context.getExternalFilesDir(null)), "render-test-output")
                    folder.mkdirs()
                    File(folder, "$name.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            }
            harness.runOnMain {
                harness.scene.indirectLight = env.indirectLight
                harness.scene.skybox = env.skybox
            }
            val sky = capture("panorama-sky")
            val pixel = sky.getPixel(128, 128)
            harness.runOnMain {
                camera.lookAt(0.0, 0.0, 0.0, -source.direction.x.toDouble(),
                    -source.direction.y.toDouble(), -source.direction.z.toDouble(), 0.0, 1.0, 0.0)
            }
            val bright = capture("panorama-source")
            assertTrue("Source must be centred", brightness(bright.getPixel(128, 128)) > 200)
            harness.runOnMain {
                camera.setModelMatrix(defaultPose)
            }
            harness.runOnMain {
                ball = SphereNode(harness.engine, radius = 0.5f,
                    materialInstance = materials.createColorInstance(colorOf(1f, 1f, 1f))).apply {
                    position = Position(0f)
                }
                light = LightNode(harness.engine, type = LightManager.Type.DIRECTIONAL) {
                    direction(source.direction.x, source.direction.y, source.direction.z)
                    color(source.color.r, source.color.g, source.color.b)
                    intensity(source.intensity)
                    castShadows(true)
                }
                ground = ShadowReceiverPlaneNode(harness.engine, materials, Size(10f, 0f, 10f)).apply {
                    position = Position(0f, -0.5f, 0f)
                }
                harness.scene.addEntity(checkNotNull(ball).entity)
                harness.scene.addEntity(checkNotNull(light).entity)
            }
            val ballOnly = capture("panorama-ball")
            harness.runOnMain { harness.scene.addEntity(checkNotNull(ground).entity) }
            val shadow = capture("panorama-ground")
            assertTrue("Sky pixel: ${Integer.toHexString(pixel)}", distance(pixel, base) < 30)
            assertTrue("Bright side of ball", brightness(ballOnly.getPixel(145, 117)) >
                brightness(ballOnly.getPixel(111, 117)) + 5)
            var darkened = 0
            for (y in 145 until 245) for (x in 20 until 236) {
                if (brightness(ballOnly.getPixel(x, y)) - brightness(shadow.getPixel(x, y)) > 10) darkened++
            }
            assertTrue("Expected a visible received shadow", darkened > 30)
            assertTrue("Ground outside shadow must stay transparent",
                distance(ballOnly.getPixel(230, 230), shadow.getPixel(230, 230)) < 12)
        } finally {
            image.recycle()
            harness.runOnMain {
                listOfNotNull(ball, light, ground).forEach {
                    harness.scene.remove(it.entity)
                    it.destroy()
                }
                harness.scene.skybox = null
                harness.scene.indirectLight = null
                defaultCamera.destroy()
                loader.destroy()
                materials.destroy()
            }
            harness.destroy()
        }
    }

    private fun brightness(pixel: Int) = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3

    private fun distance(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))
}
