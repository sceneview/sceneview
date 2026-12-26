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
import io.github.sceneview.node.ShadowGroundNode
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
        var ground: ShadowGroundNode? = null
        val image = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
        val base = Color.rgb(90, 110, 125)
        image.eraseColor(base)
        // Bright patch in the upper hemisphere, to the camera's right (+X): left of the image centre,
        // which is behind the camera.
        for (y in 65..85) for (x in 122..142) image.setPixel(x, y, Color.WHITE)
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
                    File(GoldenImageComparator.outputDir(), "$name.png").outputStream().use {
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
                ground = ShadowGroundNode(harness.engine, materials, Size(10f, 0f, 10f)).apply {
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

    /**
     * A panorama of marks, seen in the six directions: a red mark right of each view and a green
     * one above it would change side with a mirrored, turned or upside-down face.
     */
    @Test
    fun panoramaMarksAreNeitherMirroredNorTurnedAndCloseAtTheSeam() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val harness = RenderTestHarness(256, 256)
        val base = Color.rgb(90, 110, 125)
        val red = Color.rgb(200, 60, 50)
        val green = Color.rgb(50, 160, 70)
        val centres = mapOf(
            "front" to Color.rgb(190, 170, 60), "right" to Color.rgb(60, 80, 190),
            "back" to Color.rgb(150, 60, 170), "left" to Color.rgb(60, 170, 180),
            "up" to Color.rgb(190, 190, 190), "down" to Color.rgb(40, 40, 40),
        )
        val image = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        image.eraseColor(base)
        /** A mark at [longitude] (0 = image centre, 90 = to its right) and [latitude], in degrees. */
        fun mark(longitude: Int, latitude: Int, color: Int) {
            val cx = 512 + longitude * 1024 / 360
            val cy = 256 - latitude * 512 / 180
            for (y in cy - 14..cy + 14) for (x in cx - 14..cx + 14) image.setPixel((x + 1024) % 1024, y, color)
        }
        listOf("front" to 0, "right" to 90, "back" to 180, "left" to -90).forEach { (name, longitude) ->
            mark(longitude, 0, centres.getValue(name))
            mark(longitude + 30, 0, red)
            mark(longitude, 30, green)
        }
        for (x in 0 until 1024) for (y in 0 until 40) {
            image.setPixel(x, y, centres.getValue("up"))
            image.setPixel(x, 511 - y, centres.getValue("down"))
        }
        // Seen from inside, right of the view with +Z at the bottom (up) or at the top (down).
        mark(90, 60, red)
        mark(90, -60, red)
        // eye direction, then the direction at the top of the view
        val views = mapOf(
            // The image centre is at +Z, as Filament turns an HDR: "front" is the front of the image.
            "front" to (Position(z = 1f) to Position(y = 1f)), "right" to (Position(x = -1f) to Position(y = 1f)),
            "back" to (Position(z = -1f) to Position(y = 1f)), "left" to (Position(x = 1f) to Position(y = 1f)),
            "up" to (Position(y = 1f) to Position(z = -1f)), "down" to (Position(y = -1f) to Position(z = 1f)),
        )
        val hdr = File(context.cacheDir, "panorama-marks.hdr")
        lateinit var loader: EnvironmentLoader
        lateinit var defaultCamera: DefaultCameraNode
        try {
            harness.runOnMain {
                loader = EnvironmentLoader(harness.engine, context)
                defaultCamera = DefaultCameraNode(harness.engine)
                defaultCamera.setView(harness.view)
                harness.view.camera = defaultCamera.camera
            }
            val env = checkNotNull(runBlocking { loader.loadEquirectEnvironment(image) })
            harness.runOnMain { harness.scene.skybox = env.skybox }
            val seen = views.mapValues { (name, view) ->
                val (eye, top) = view
                harness.runOnMain {
                    defaultCamera.camera.setProjection(90.0, 1.0, 0.1, 100.0, Camera.Fov.VERTICAL)
                    defaultCamera.camera.lookAt(0.0, 0.0, 0.0, eye.x.toDouble(), eye.y.toDouble(), eye.z.toDouble(),
                        top.x.toDouble(), top.y.toDouble(), top.z.toDouble())
                    harness.renderFrames(8)
                }
                harness.capturePixels().also { bitmap ->
                    File(GoldenImageComparator.outputDir(), "panorama-marks-$name.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            }
            fun assertColor(view: String, what: String, x: Int, y: Int, expected: Int) {
                val pixel = seen.getValue(view).getPixel(x, y)
                assertTrue("$view, $what: ${Integer.toHexString(pixel)}, not ${Integer.toHexString(expected)}",
                    distance(pixel, expected) < 45)
            }
            seen.keys.forEach { view ->
                assertColor(view, "centre", 128, 128, centres.getValue(view))
                // 30 degrees off the axis in a 90 degree view: 128 * tan(30) = 74 pixels.
                assertColor(view, "right", 202, 128, red)
                assertColor(view, "left", 54, 128, base)
                if (view != "up" && view != "down") {
                    assertColor(view, "above", 128, 54, green)
                    assertColor(view, "below", 128, 202, base)
                }
            }
            // The left and right edges of the photo meet in the middle of the view towards -Z.
            for (x in 121..135) assertColor("back", "seam at $x", x, 128, centres.getValue("back"))
            for (x in 100..156) assertColor("back", "seam below at $x", x, 170, base)

            // The same panorama as a Radiance file lies the same way: a scene keeps its sun and
            // its view whether its environment is the HDR or the photo made from it.
            val pixels = IntArray(1024 * 512).also { image.getPixels(it, 0, 1024, 0, 0, 1024, 512) }
            hdr.outputStream().buffered().use { out ->
                out.write("#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 512 +X 1024\n".toByteArray(Charsets.US_ASCII))
                // Flat (not run-length encoded) pixels, sRGB to linear, all below 1: exponent 128.
                for (pixel in pixels) {
                    for (shift in intArrayOf(16, 8, 0)) {
                        out.write((Math.pow((pixel shr shift and 255) / 255.0, 2.2) * 255).toInt().coerceAtLeast(3))
                    }
                    out.write(128)
                }
            }
            val fromHdr = checkNotNull(runBlocking { loader.loadEnvironment(hdr.absolutePath) }) { "the HDR" }
            harness.runOnMain { harness.scene.skybox = fromHdr.skybox }
            fun hue(color: Int): FloatArray {
                val sum = (Color.red(color) + Color.green(color) + Color.blue(color)).coerceAtLeast(1).toFloat()
                return floatArrayOf(Color.red(color) / sum, Color.green(color) / sum, Color.blue(color) / sum)
            }
            fun nearest(pixel: Int): String = listOf("front", "right", "back", "left").minByOrNull { name ->
                val (r, g, b) = hue(centres.getValue(name))
                val (pr, pg, pb) = hue(pixel)
                abs(r - pr) + abs(g - pg) + abs(b - pb)
            }!!
            fun isRed(pixel: Int) =
                Color.red(pixel) > Color.green(pixel) + 40 && Color.red(pixel) > Color.blue(pixel) + 40
            // The sky of an HDR is not shown at the brightness of a photo: the exposure that shows
            // its marks is looked for, their place is what is checked.
            val readings = mutableListOf<String>()
            val found = listOf(100f, 400f, 25f, 1600f, 6f, 6400f, 1.5f).any { iso ->
                listOf("front", "right", "back", "left").all { name ->
                    val (eye, top) = views.getValue(name)
                    harness.runOnMain {
                        defaultCamera.camera.setExposure(16f, 1f / 125f, iso)
                        defaultCamera.camera.lookAt(0.0, 0.0, 0.0, eye.x.toDouble(), eye.y.toDouble(), eye.z.toDouble(),
                            top.x.toDouble(), top.y.toDouble(), top.z.toDouble())
                        harness.renderFrames(8)
                    }
                    val bitmap = harness.capturePixels()
                    File(GoldenImageComparator.outputDir(), "panorama-marks-hdr-$name-iso${iso.toInt()}.png")
                        .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val centre = bitmap.getPixel(128, 128)
                    readings += "iso $iso $name: centre ${Integer.toHexString(centre)} is ${nearest(centre)}, " +
                        "right ${Integer.toHexString(bitmap.getPixel(202, 128))}"
                    brightness(centre) in 25..235 && nearest(centre) == name &&
                        isRed(bitmap.getPixel(202, 128)) && !isRed(bitmap.getPixel(54, 128))
                }
            }
            harness.runOnMain { harness.scene.skybox = null }
            assertTrue("the HDR does not lie as the photo does: $readings", found)
        } finally {
            image.recycle()
            hdr.delete()
            harness.runOnMain {
                harness.scene.skybox = null
                defaultCamera.destroy()
                loader.destroy()
            }
            harness.destroy()
        }
    }

    /** One call reads a photo or an HDR: the content of the file decides, not its name. */
    @Test
    fun oneCallLoadsAPhotoOrAnHdrWhateverTheFileIsCalled() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val harness = RenderTestHarness(16, 16)
        val photo = File(context.cacheDir, "one-call-photo.bin")
        val hdr = File(context.cacheDir, "one-call-hdr.bin")
        lateinit var loader: EnvironmentLoader
        try {
            val image = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
            image.eraseColor(Color.rgb(90, 110, 125))
            photo.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
            // A flat (not run-length encoded) Radiance file of one colour.
            hdr.outputStream().use { out ->
                out.write("#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 32 +X 64\n".toByteArray(Charsets.US_ASCII))
                repeat(64 * 32) { out.write(byteArrayOf(200.toByte(), 150.toByte(), 100, 129.toByte())) }
            }
            harness.runOnMain { loader = EnvironmentLoader(harness.engine, context) }
            val fromPhoto = checkNotNull(runBlocking { loader.loadEnvironment(photo.absolutePath) }) { "the photo" }
            val fromHdr = checkNotNull(runBlocking { loader.loadEnvironment(hdr.absolutePath) }) { "the HDR" }
            assertTrue("a photo is a panorama", fromPhoto.isPanorama)
            assertTrue("an HDR keeps the default lights", !fromHdr.isPanorama)
            assertTrue(fromPhoto.skybox != null && fromHdr.skybox != null && fromHdr.indirectLight != null)
            assertTrue("a file that is neither gives null",
                runBlocking { loader.loadEnvironment(File(context.cacheDir, "one-call-missing.bin").absolutePath) } == null)
        } finally {
            photo.delete()
            hdr.delete()
            harness.runOnMain { loader.destroy() }
            harness.destroy()
        }
    }

    private fun brightness(pixel: Int) = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3

    private fun distance(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))
}
