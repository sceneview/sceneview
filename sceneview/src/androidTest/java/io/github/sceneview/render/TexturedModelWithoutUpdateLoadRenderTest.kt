package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.DefaultCameraNode
import io.github.sceneview.SceneView
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.texturedGlb
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.model.renderableEntities
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ShadowGroundNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * PROOF, not for merge as is: why the Khronos fox came out black in a bare [RenderTestHarness].
 *
 * The fox (no normals in the file, one base colour texture) stands next to a quad that has its
 * normals and one base colour texture too. Both are drawn before and after
 * [ModelLoader.updateLoad] has run, then the fox alone in an everyday `SceneView`.
 */
@RunWith(AndroidJUnit4::class)
class TexturedModelWithoutUpdateLoadRenderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun save(bitmap: Bitmap, name: String) =
        File(GoldenImageComparator.outputDir(), "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

    /** Mean red, green and blue of a rectangle given in fractions of the picture. */
    private fun Bitmap.mean(left: Float, top: Float, right: Float, bottom: Float): IntArray {
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (y in (top * height).toInt() until (bottom * height).toInt()) {
            for (x in (left * width).toInt() until (right * width).toInt()) {
                val c = getPixel(x, y)
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
            }
        }
        return intArrayOf((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    private class Setup(
        val name: String, val quad: ByteArray? = null, val centred: Boolean = false, val ibl: Boolean = false,
        val sun: String = "plain", val ground: Boolean = false, val turned: Boolean = false
    )

    /** Each setup with a loader of its own, drawn before and after [ModelLoader.updateLoad] ran. */
    @Test
    fun inABareHarness_whatMakesTheFoxBlack() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val harness = RenderTestHarness(480, 360)
        val setups = listOf(
            Setup("1-fox"),
            Setup("2-quad-png-normals", quad = quad(png = true, normals = true, sampler = false)),
            Setup("3-quad-jpeg-normals", quad = quad(png = false, normals = true, sampler = false)),
            Setup("4-quad-png-no-normals", quad = quad(png = true, normals = false, sampler = false)),
            Setup("5-quad-png-normals-sampler", quad = quad(png = true, normals = true, sampler = true)),
            Setup("6-quad-of-the-other-tests", quad = texturedGlb(textures = 1, size = 64)),
            Setup("7-fox-as-the-judge", centred = true, ibl = true, sun = "shadow", ground = true, turned = true),
        )
        val report = StringBuilder()
        lateinit var environments: EnvironmentLoader
        lateinit var materials: MaterialLoader
        lateinit var camera: DefaultCameraNode
        lateinit var sky: Skybox
        lateinit var environment: Environment
        try {
            harness.runOnMain {
                environments = EnvironmentLoader(harness.engine, instrumentation.context)
                materials = MaterialLoader(harness.engine, instrumentation.targetContext)
                camera = DefaultCameraNode(harness.engine)
                camera.setView(harness.view)
                harness.view.camera = camera.camera
                camera.camera.setExposure(16f, 1f / 125f, 100f)
                camera.camera.lookAt(1.6, 1.25, 3.2, 0.0, 0.4, 0.0, 0.0, 1.0, 0.0)
                sky = Skybox.Builder().color(0.35f, 0.4f, 0.5f, 1f).build(harness.engine)
            }
            val panorama = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
            panorama.eraseColor(Color.rgb(120, 130, 150))
            environment = checkNotNull(runBlocking { environments.loadEquirectEnvironment(panorama) })
            for (setup in setups) {
                lateinit var models: ModelLoader
                lateinit var model: ModelNode
                val lights = mutableListOf<LightNode>()
                var ground: ShadowGroundNode? = null
                harness.runOnMain {
                    models = ModelLoader(harness.engine, instrumentation.context)
                    harness.scene.skybox = if (setup.ibl) environment.skybox else sky
                    harness.scene.indirectLight = if (setup.ibl) environment.indirectLight else null
                    if (setup.sun != "none") {
                        lights += LightNode(harness.engine, type = LightManager.Type.DIRECTIONAL) {
                            direction(-0.5f, -0.6f, -0.6f)
                            intensity(100_000f)
                            castShadows(setup.sun == "shadow")
                        }
                    }
                    if (setup.sun == "plain") {
                        lights += LightNode(harness.engine, type = LightManager.Type.DIRECTIONAL) {
                            direction(0.6f, -0.2f, -0.5f)
                            intensity(30_000f)
                        }
                    }
                    lights.forEach { harness.scene.addEntity(it.entity) }
                    if (setup.ground) {
                        ground = ShadowGroundNode(harness.engine, materials, Size(20f, 0f, 20f))
                            .also { harness.scene.addEntity(it.entity) }
                    }
                    val instance = if (setup.quad != null) {
                        models.createModelInstance(
                            ByteBuffer.allocateDirect(setup.quad.size).order(ByteOrder.nativeOrder()).put(setup.quad)
                                .apply { rewind() }
                        )
                    } else {
                        models.createModelInstance("khronos_fox.glb")
                    }
                    model = if (setup.centred) {
                        ModelNode(instance, autoAnimate = false, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
                    } else {
                        ModelNode(instance, autoAnimate = false, scaleToUnits = 1f).apply { position = Position(y = 0.4f) }
                    }
                    if (setup.turned) model.rotation = Rotation(y = 200f)
                    harness.scene.addEntities(model.modelInstance.renderableEntities.toIntArray())
                    report.append("${setup.name}: created, isLoading=${models.isLoading} progress=${models.progress}\n")
                    // Frames, but no updateLoad: what the judge of #6120 did.
                    harness.renderFrames(8)
                }
                SystemClock.sleep(1000)
                harness.runOnMain { harness.renderFrames(8) }
                fun shoot(step: String) {
                    val bitmap = harness.capturePixels()
                    save(bitmap, "fox-${setup.name}-$step")
                    var orange = 0
                    var black = 0
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                        val c = bitmap.getPixel(x, y)
                        if (Color.red(c) > 150 && Color.red(c) > Color.blue(c) + 70) orange++
                        if (Color.red(c) + Color.green(c) + Color.blue(c) < 40) black++
                    }
                    report.append("${setup.name} $step: orange=$orange black=$black\n")
                }
                shoot("a-without-updateLoad")
                // What SceneView's frame loop does on every frame.
                var polls = 0
                val loading = AtomicBoolean(true)
                while ((loading.get() || polls < 30) && polls < 600) {
                    harness.runOnMain {
                        models.updateLoad()
                        loading.set(models.isLoading)
                    }
                    polls++
                    SystemClock.sleep(16)
                }
                harness.runOnMain {
                    report.append("${setup.name}: after $polls polls isLoading=${models.isLoading} progress=${models.progress}\n")
                    harness.renderFrames(8)
                }
                shoot("b-after-updateLoad")
                harness.runOnMain {
                    harness.scene.removeEntities(model.modelInstance.renderableEntities.toIntArray())
                    model.destroy()
                    lights.forEach {
                        harness.scene.remove(it.entity)
                        it.destroy()
                    }
                    ground?.let {
                        harness.scene.remove(it.entity)
                        it.destroy()
                    }
                    harness.scene.skybox = null
                    harness.scene.indirectLight = null
                    models.destroy()
                }
            }
        } finally {
            File(GoldenImageComparator.outputDir(), "fox-harness.txt").writeText(report.toString())
            harness.runOnMain {
                harness.scene.skybox = null
                harness.scene.indirectLight = null
                environments.destroyEnvironment(environment)
                harness.engine.destroySkybox(sky)
                camera.destroy()
                materials.destroy()
                environments.destroy()
            }
            harness.destroy()
        }
    }

    @Test
    fun inAnEverydaySceneView_theFoxHasItsColours() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        val shown = AtomicBoolean(false)
        compose.setContent {
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
                rememberModelInstance(modelLoader, "khronos_fox.glb")?.let { instance ->
                    ModelNode(modelInstance = instance, autoAnimate = false, scaleToUnits = 1f)
                    SideEffect { shown.set(true) }
                }
            }
        }
        compose.waitUntil(60_000) { shown.get() }
        SystemClock.sleep(3000)

        fun surface(view: View): SurfaceView? = when (view) {
            is SurfaceView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { surface(view.getChildAt(it)) }
            else -> null
        }
        val surfaceView = checkNotNull(surface(compose.activity.window.decorView)) { "no SurfaceView" }
        val bitmap = Bitmap.createBitmap(surfaceView.width / 2, surfaceView.height / 2, Bitmap.Config.ARGB_8888)
        val thread = HandlerThread("copy").apply { start() }
        val done = CountDownLatch(1)
        var result = -1
        PixelCopy.request(surfaceView, bitmap, { result = it; done.countDown() }, Handler(thread.looper))
        assertTrue("PixelCopy never answered", done.await(20, TimeUnit.SECONDS))
        thread.quitSafely()
        assertTrue("PixelCopy failed: $result", result == PixelCopy.SUCCESS)
        save(bitmap, "fox-3-everyday-sceneview")

        // The orange of the coat: some pixels clearly redder than blue, and bright.
        var orange = 0
        for (y in 0 until bitmap.height step 4) for (x in 0 until bitmap.width step 4) {
            val c = bitmap.getPixel(x, y)
            if (Color.red(c) > 150 && Color.red(c) > Color.blue(c) + 70) orange++
        }
        assertTrue("no orange fox in the SceneView: $orange samples", orange > 5)
    }

    /** A GLB: one quad facing +Z, with its normals, sampling a plain orange PNG. */
    private fun quad(png: Boolean, normals: Boolean, sampler: Boolean): ByteArray {
        val bin = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        fun view(bytes: ByteArray, target: Int?): Int {
            while (bin.size() % 4 != 0) bin.write(0)
            bufferViews.put(JSONObject().apply {
                put("buffer", 0)
                put("byteOffset", bin.size())
                put("byteLength", bytes.size)
                target?.let { put("target", it) }
            })
            bin.write(bytes)
            return bufferViews.length() - 1
        }
        fun floats(vararg values: Float) = ByteBuffer.allocate(values.size * 4)
            .order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putFloat(it) } }.array()

        val positions = view(floats(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f), 34962)
        val normalsView = view(floats(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), 34962)
        val uvs = view(floats(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f), 34962)
        val indices = view(
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .apply { shortArrayOf(0, 1, 2, 0, 2, 3).forEach { putShort(it) } }.array(),
            34963,
        )
        val picture = ByteArrayOutputStream().also { out ->
            Bitmap.createBitmap(IntArray(64 * 64) { Color.rgb(240, 120, 20) }, 64, 64, Bitmap.Config.ARGB_8888)
                .compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 100, out)
        }.toByteArray()
        val image = view(picture, null)
        while (bin.size() % 4 != 0) bin.write(0)

        fun accessor(view: Int, component: Int, count: Int, type: String) =
            JSONObject().put("bufferView", view).put("componentType", component).put("count", count).put("type", type)
        val json = JSONObject().apply {
            put("asset", JSONObject().put("version", "2.0"))
            put("scene", 0)
            put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
            put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
            put("meshes", JSONArray().put(JSONObject().put("primitives", JSONArray().put(JSONObject().apply {
                put("attributes", JSONObject().put("POSITION", 0).put("TEXCOORD_0", 2).apply { if (normals) put("NORMAL", 1) })
                put("indices", 3)
                put("material", 0)
            }))))
            put("materials", JSONArray().put(JSONObject().put("doubleSided", true).put("pbrMetallicRoughness",
                JSONObject().put("baseColorTexture", JSONObject().put("index", 0)).put("metallicFactor", 0)
                    .put("roughnessFactor", 0.6))))
            put("textures", JSONArray().put(JSONObject().put("source", 0).apply { if (sampler) put("sampler", 0) }))
            if (sampler) put("samplers", JSONArray().put(JSONObject().put("magFilter", 9729).put("minFilter", 9729)))
            put("images", JSONArray().put(JSONObject().put("bufferView", image)
                .put("mimeType", if (png) "image/png" else "image/jpeg")))
            put("accessors", JSONArray().apply {
                put(accessor(positions, 5126, 4, "VEC3")
                    .put("min", JSONArray(listOf(0, 0, 0))).put("max", JSONArray(listOf(1, 1, 0))))
                put(accessor(normalsView, 5126, 4, "VEC3"))
                put(accessor(uvs, 5126, 4, "VEC2"))
                put(accessor(indices, 5123, 6, "SCALAR"))
            })
            put("bufferViews", bufferViews)
            put("buffers", JSONArray().put(JSONObject().put("byteLength", bin.size())))
        }.toString().toByteArray().let { raw -> raw + ByteArray((4 - raw.size % 4) % 4) { ' '.code.toByte() } }

        val total = 12 + 8 + json.size + 8 + bin.size()
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67); putInt(2); putInt(total)
            putInt(json.size); putInt(0x4E4F534A); put(json)
            putInt(bin.size()); putInt(0x004E4942); put(bin.toByteArray())
        }.array()
    }
}
