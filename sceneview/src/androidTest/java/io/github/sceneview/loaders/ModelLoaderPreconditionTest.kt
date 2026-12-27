package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.View
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.render.RenderTestCapabilities
import io.github.sceneview.render.RenderTestHarness
import io.github.sceneview.safeDestroy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * On-device reproductions of the Filament `PreconditionPanic`s seen in the field: each one aborted
 * the whole app from inside JNI, where no Java `try` reaches. `ModelLoader` repairs the
 * triangles from #6007 and refuses unsafe loads before the call.
 *
 * - The render loop running a frame after the loader was destroyed: `asyncUpdateLoad` on a freed
 *   `ResourceLoader` (gltfio's Java `destroy()` keeps the native handle).
 * - A model created on a destroyed loader, or on a destroyed engine.
 * - A skin of more than 256 joints, which `RenderableManager::Builder::build` panics on inside
 *   `AssetLoader.createAsset`.
 * - A texture larger than the GPU's largest, which `Texture::Builder::build` panics on inside
 *   `ResourceLoader.asyncBeginLoad`. Only its PNG header is real: that is all stb reads before the
 *   texture is built.
 */
@RunWith(AndroidJUnit4::class)
class ModelLoaderPreconditionTest {

    companion object {
        private lateinit var harness: RenderTestHarness

        @JvmStatic
        @BeforeClass
        fun setupClass() {
            harness = RenderTestHarness(width = 64, height = 64)
        }

        @JvmStatic
        @AfterClass
        fun teardownClass() {
            harness.destroy()
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().context

    @Test
    fun frames_after_the_loader_is_destroyed_touch_nothing() {
        lateinit var modelLoader: ModelLoader
        harness.runOnMain {
            modelLoader = ModelLoader(harness.engine, context)
            modelLoader.createModel(direct(glb(texturedQuad(png(64, 64)))))
            modelLoader.destroy()
        }
        repeat(30) {
            harness.runOnMain {
                modelLoader.updateLoad()
                assertFalse(modelLoader.isLoading)
                assertEquals(0f, modelLoader.progress, 0f)
            }
            SystemClock.sleep(16)
        }
        // A second destroy, as a DisposableEffect and an explicit call can both do.
        harness.runOnMain { modelLoader.destroy() }
    }

    @Test
    fun a_destroyed_loader_refuses_new_models() {
        var refused: Throwable? = null
        harness.runOnMain {
            val modelLoader = ModelLoader(harness.engine, context)
            modelLoader.destroy()
            refused = runCatching { modelLoader.createModel(direct(glb(texturedQuad(png(4, 4))))) }.exceptionOrNull()
        }
        assertTrue("got $refused", refused is IllegalStateException)
    }

    @Test
    fun a_loader_whose_engine_is_gone_refuses_new_models_and_destroys_quietly() {
        var refused: Throwable? = null
        harness.runOnMain {
            val engine = Engine.create()
            val modelLoader = ModelLoader(engine, context)
            engine.safeDestroy()
            refused = runCatching { modelLoader.createModel(direct(glb(texturedQuad(png(4, 4))))) }.exceptionOrNull()
            modelLoader.updateLoad()
            modelLoader.destroy()
        }
        assertTrue("got $refused", refused is IllegalStateException)
    }

    @Test
    fun a_skin_beyond_256_joints_is_refused() {
        var refused: Throwable? = null
        harness.runOnMain {
            val modelLoader = ModelLoader(harness.engine, context)
            refused = runCatching { modelLoader.createModel(direct(glb(skinnedTriangle(joints = 300)))) }.exceptionOrNull()
            modelLoader.destroy()
        }
        assertTrue("got $refused", refused is IllegalArgumentException)
    }

    @Test
    fun a_skin_of_256_joints_still_loads() {
        harness.runOnMain {
            val modelLoader = ModelLoader(harness.engine, context)
            modelLoader.createModel(direct(glb(skinnedTriangle(joints = 256))))
            modelLoader.destroy()
        }
    }

    @Test
    fun a_texture_larger_than_the_gpu_supports_is_refused() {
        var refused: Throwable? = null
        harness.runOnMain {
            val max = Texture.getMaxTextureSize(harness.engine, Texture.Sampler.SAMPLER_2D)
            val modelLoader = ModelLoader(harness.engine, context)
            refused = runCatching { modelLoader.createModel(direct(glb(texturedQuad(png(max + 1, 4))))) }.exceptionOrNull()
            modelLoader.destroy()
        }
        assertTrue("got $refused", refused is IllegalArgumentException)
    }

    @Test
    fun blended_sheen_keeps_the_blend_mode_instead_of_setting_a_missing_uniform() {
        harness.runOnMain {
            val loader = ModelLoader(harness.engine, context)
            try {
                val model = loader.createModel(direct(glb(triangle(blendedSheen = true))))
                val material = checkNotNull(model.instance.materialInstances.single().materialOrNull)
                assertTrue(material.blendingMode == Material.BlendingMode.FADE ||
                    material.blendingMode == Material.BlendingMode.TRANSPARENT)
                assertFalse(material.hasParameter("sheenColorIndex"))
            } finally {
                loader.destroy()
            }
        }
    }

    @Test
    fun nine_vertex_buffers_keep_the_primary_vertex_colour() {
        // POSITION, seven colours, and gltfio's shared dummy UV buffer.
        checkRedTriangle(triangle(colours = 7))
    }

    @Test
    fun a_second_uv_set_alone_leaves_room_for_the_primary_vertex_colour() {
        // POSITION, six colours, UV0 read from TEXCOORD_1, and gltfio's dummy UV1 buffer.
        checkRedTriangle(triangle(colours = 6, secondUvSet = true))
    }

    @Test
    fun a_skinned_triangle_with_only_a_second_uv_set_keeps_its_primary_vertex_colour() {
        // POSITION, joints, weights, four colours, UV0 read from TEXCOORD_1 and a dummy UV1.
        checkRedTriangle(triangle(colours = 4, secondUvSet = true, skinAttributes = true))
    }

    @Test
    fun tightly_packed_short_positions_keep_the_triangle() {
        checkRedTriangle(triangle(packed = true))
    }

    @Test
    fun zero_initialized_byte_uvs_load_without_a_two_byte_stride() {
        // Legal glTF, with no bufferView. cgltf still infers a stride of two bytes.
        checkRedTriangle(triangle(zeroUvs = true))
    }

    /** gltfio leaves these two-byte UVs out of the vertex buffer: there is nothing to fix or refuse. */
    @Test
    fun packed_uvs_that_no_texture_reads_load_as_they_are() {
        val untextured = glb(triangle(unreadPackedUvs = true))
        val textured = glb(texturedQuad(png(64, 64), unreadPackedUvs = true))
        for (bytes in listOf(untextured, textured)) {
            val source = direct(bytes)
            assertSame(source, GltfMaterialCompatibility.prepare(source))
            harness.runOnMain {
                val loader = ModelLoader(harness.engine, context)
                try {
                    assertEquals(1, loader.createModel(source).renderableEntities.size)
                } finally {
                    loader.destroy()
                }
            }
        }
    }

    /**
     * The other side of #6007: a healthy file goes to gltfio as it is, and renders what gltfio alone
     * renders from it. The Fox has unsigned byte joints next to its UVs and an animation.
     */
    @Test
    fun a_healthy_model_is_handed_over_untouched_and_renders_as_gltfio_alone_does() {
        val fox = context.assets.open("khronos_fox.glb").use { it.readBytes() }
        val source = direct(fox)
        assertSame(source, GltfMaterialCompatibility.prepare(source))
        assertArrayEquals(fox, ByteArray(source.remaining()).also { source.duplicate().get(it) })
        assumeTrue(RenderTestCapabilities.isGpuReadbackAvailable)

        val alone = pixels {
            val materials = UbershaderProvider(harness.engine)
            val assets = AssetLoader(harness.engine, materials, harness.engine.entityManager)
            val resources = ResourceLoader(harness.engine, true)
            val asset = checkNotNull(assets.createAsset(direct(fox)))
            resources.loadResources(asset)
            LoadedModel(asset) {
                assets.destroyAsset(asset)
                resources.destroy()
                assets.destroy()
                materials.destroyMaterials()
                materials.destroy()
            }
        }
        val loaded = pixels { load(fox) }
        assertTrue("the Fox is not in the picture", alone.toSet().size > 16)
        assertArrayEquals(alone, loaded)
    }

    @Test
    fun the_body_hides_the_inside_and_the_window_tints_it() {
        assumeTrue(RenderTestCapabilities.isGpuReadbackAvailable)
        val bytes = glb(bodyAndWindow())
        val frame = pixels {
            load(bytes) { model ->
                val materials = model.instance.materialInstances
                assertEquals("Body", materials[0].name)
                // Tint just the authored material. The glass pass must not repaint the body white.
                materials[0].setParameter("baseColorFactor", 1f, 1f, 0f, 1f)
                assertEquals(Material.BlendingMode.MASKED, materials[0].materialOrNull?.blendingMode)
                assertEquals(TextureSampler.CompareFunc.G, materials[1].depthFunc)
                assertEquals(Material.CullingMode.FRONT_AND_BACK, materials[1].shadowCullingMode)
                val manager = harness.engine.renderableManager
                assertEquals(1, manager.authoredPrimitiveCount(manager.getInstance(model.renderableEntities.single())))
            }
        }
        val body = frame[32 * 64 + 16]
        val glass = frame[32 * 64 + 48]
        assertTrue("Expected a yellow body, got ${body.toUInt().toString(16)}",
            Color.red(body) > 30 && Color.green(body) > 30 && Color.red(body) > 2 * Color.blue(body))
        assertTrue("Expected green through blue, got ${glass.toUInt().toString(16)}",
            Color.green(glass) > 30 && Color.blue(glass) > 30)
    }

    private fun load(bytes: ByteArray, check: (FilamentAsset) -> Unit = {}): LoadedModel {
        val loader = ModelLoader(harness.engine, context)
        try {
            val model = loader.createModel(direct(bytes))
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (loader.isLoading && SystemClock.uptimeMillis() < deadline) {
                loader.updateLoad()
                SystemClock.sleep(5)
            }
            assertFalse("the texture never finished loading", loader.isLoading)
            check(model)
            return LoadedModel(model) { loader.destroy() }
        } catch (failure: Throwable) {
            loader.destroy()
            throw failure
        }
    }

    private class LoadedModel(val asset: FilamentAsset, val destroy: () -> Unit)

    /** The frame of the model [load] returns, seen from its side under a white light. */
    private fun pixels(load: () -> LoadedModel): IntArray {
        lateinit var pixels: IntArray
        harness.runOnMain {
            val model = load()
            val sun = harness.engine.entityManager.create()
            val camera = harness.engine.entityManager.create()
            val dithering = harness.view.dithering
            try {
                LightManager.Builder(LightManager.Type.DIRECTIONAL)
                    .color(1f, 1f, 1f).intensity(100_000f).direction(-1f, -0.5f, 0f).build(harness.engine, sun)
                val (x, y, z) = model.asset.boundingBox.center
                val half = model.asset.boundingBox.halfExtent.max().toDouble()
                harness.view.camera = harness.engine.createCamera(camera).apply {
                    setProjection(Camera.Projection.ORTHO, -half, half, -half, half, 0.1, half * 8)
                    lookAt(x + half * 4, y.toDouble(), z.toDouble(), x.toDouble(), y.toDouble(), z.toDouble(), 0.0, 1.0, 0.0)
                    setExposure(16f, 1f / 125f, 100f)
                }
                // Its noise changes from one frame to the next.
                harness.view.dithering = View.Dithering.NONE
                harness.scene.addEntity(sun)
                harness.scene.addEntities(model.asset.entities)
                harness.renderFrames()
                pixels = harness.capturePixels().run {
                    IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
                }
            } finally {
                harness.scene.removeEntities(model.asset.entities)
                harness.scene.remove(sun)
                harness.view.dithering = dithering
                harness.view.camera = null
                harness.engine.destroyCameraComponent(camera)
                harness.engine.lightManager.destroy(sun)
                harness.engine.entityManager.destroy(camera)
                harness.engine.entityManager.destroy(sun)
                model.destroy()
            }
        }
        return pixels
    }

    private fun checkRedTriangle(triangle: Gltf) {
        harness.runOnMain {
            val loader = ModelLoader(harness.engine, context)
            try {
                val model = loader.createModel(direct(glb(triangle)))
                assertEquals(1, model.renderableEntities.size)
                if (!RenderTestCapabilities.isGpuReadbackAvailable) return@runOnMain

                val entity = harness.engine.entityManager.create()
                try {
                    harness.view.camera = harness.engine.createCamera(entity).apply {
                        setProjection(Camera.Projection.ORTHO, -0.25, 0.75, -0.25, 0.75, 0.1, 10.0)
                        lookAt(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
                    }
                    harness.scene.addEntities(model.renderableEntities)
                    harness.renderFrames()
                    val pixel = harness.capturePixels().getPixel(32, 32)
                    assertTrue("Expected red inside the triangle, got ${pixel.toUInt().toString(16)}",
                        Color.red(pixel) > 2 * Color.green(pixel) && Color.red(pixel) > 2 * Color.blue(pixel))
                } finally {
                    harness.scene.removeEntities(model.renderableEntities)
                    harness.view.camera = null
                    harness.engine.destroyCameraComponent(entity)
                    harness.engine.entityManager.destroy(entity)
                }
            } finally {
                loader.destroy()
            }
        }
    }

    private fun direct(bytes: ByteArray): ByteBuffer =
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }
}

/** A glTF document and its binary chunk. */
private class Gltf(val json: JSONObject, val bin: ByteArray)

/** A PNG with a real header and no pixels: stb sizes the texture from the header alone. */
private fun png(width: Int, height: Int): ByteArray = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN).apply {
    put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    putInt(13)
    put("IHDR".toByteArray())
    putInt(width)
    putInt(height)
    put(byteArrayOf(8, 6, 0, 0, 0))
    putInt(0)
}.array()

private class BinWriter {
    val bin = ByteArrayOutputStream()
    val bufferViews = JSONArray()
    val accessors = JSONArray()

    fun view(bytes: ByteArray, target: Int? = null): Int {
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

    fun accessor(bytes: ByteArray, componentType: Int, count: Int, type: String, target: Int?, bounds: Boolean = false): Int {
        accessors.put(JSONObject().apply {
            put("bufferView", view(bytes, target))
            put("componentType", componentType)
            put("count", count)
            put("type", type)
            if (bounds) {
                put("min", JSONArray(listOf(0, 0, 0)))
                put("max", JSONArray(listOf(1, 1, 0)))
            }
        })
        return accessors.length() - 1
    }

    fun gltf(extra: JSONObject.() -> Unit): Gltf {
        while (bin.size() % 4 != 0) bin.write(0)
        val json = JSONObject().apply {
            put("asset", JSONObject().put("version", "2.0"))
            put("scene", 0)
            extra()
            put("accessors", accessors)
            put("bufferViews", bufferViews)
            put("buffers", JSONArray().put(JSONObject().put("byteLength", bin.size())))
        }
        return Gltf(json, bin.toByteArray())
    }
}

private fun floats(vararg values: Float) =
    ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putFloat(it) } }.array()

private fun shorts(vararg values: Int) =
    ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putShort(it.toShort()) } }.array()

/** An unlit red triangle with green secondary colour sets, or a translucent lit one. */
private fun triangle(
    blendedSheen: Boolean = false,
    colours: Int = 1,
    packed: Boolean = false,
    zeroUvs: Boolean = false,
    secondUvSet: Boolean = false,
    skinAttributes: Boolean = false,
    unreadPackedUvs: Boolean = false,
): Gltf = BinWriter().run {
    val positions = if (packed) {
        accessor(shorts(0, 0, 0, 1, 0, 0, 0, 1, 0), 5122, 3, "VEC3", 34962, bounds = true)
    } else {
        accessor(floats(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), 5126, 3, "VEC3", 34962, bounds = true)
    }
    val attributes = JSONObject().put("POSITION", positions)
    repeat(colours) { i ->
        val rgb = if (i == 0) floats(1f, 0f, 0f) else floats(0f, 1f, 0f)
        attributes.put("COLOR_$i", accessor(rgb + rgb + rgb, 5126, 3, "VEC3", 34962))
    }
    if (zeroUvs) {
        attributes.put("TEXCOORD_0", accessors.length())
        accessors.put(JSONObject("""{"componentType":5121,"type":"VEC2","count":3,"normalized":true}"""))
    }
    if (secondUvSet) attributes.put("TEXCOORD_1", accessor(floats(0f, 0f, 1f, 0f, 0f, 1f), 5126, 3, "VEC2", 34962))
    if (unreadPackedUvs) {
        attributes.put("TEXCOORD_0", accessor(floats(0f, 0f, 1f, 0f, 0f, 1f), 5126, 3, "VEC2", 34962))
        attributes.put("TEXCOORD_1", accessor(ByteArray(6), 5121, 3, "VEC2", 34962))
    }
    if (skinAttributes) {
        attributes.put("JOINTS_0", accessor(ByteArray(12), 5121, 3, "VEC4", 34962))
        attributes.put("WEIGHTS_0", accessor(floats(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f), 5126, 3, "VEC4", 34962))
    }
    val extension = if (blendedSheen) "KHR_materials_sheen" else "KHR_materials_unlit"
    val material = JSONObject().put("extensions", JSONObject().put(extension, JSONObject()))
    if (blendedSheen) material.put("alphaMode", "BLEND")
    gltf {
        val used = JSONArray().put(extension)
        if (packed) {
            used.put("KHR_mesh_quantization")
            put("extensionsRequired", JSONArray().put("KHR_mesh_quantization"))
        }
        put("extensionsUsed", used)
        put("materials", JSONArray().put(material))
        val primitive = JSONObject().put("attributes", attributes).put("material", 0)
        put("meshes", JSONArray().put(JSONObject().put("primitives", JSONArray().put(primitive))))
        put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
        put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
    }
}

/** Viewed from +X. The green back is last in the same draw, so BLEND alone paints both halves green. */
private fun bodyAndWindow(): Gltf = BinWriter().run {
    val atlas = Bitmap.createBitmap(8, 1, Bitmap.Config.ARGB_8888)
    atlas.eraseColor(Color.GREEN)
    atlas.setPixel(0, 0, Color.WHITE)
    atlas.setPixel(1, 0, Color.argb(128, 0, 0, 255))
    val png = ByteArrayOutputStream()
    check(atlas.compress(Bitmap.CompressFormat.PNG, 100, png))
    atlas.recycle()
    val image = view(png.toByteArray())
    val positions = accessor(floats(
        1f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f,
        0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f,
    ), 5126, 8, "VEC3", 34962, bounds = true)
    accessors.getJSONObject(positions).put("max", JSONArray("[1,1,1]"))
    val uv = accessor(floats(
        0f, 0f, 0.25f, 0f, 0.25f, 1f, 0f, 1f,
        0.5f, 0f, 0.75f, 0f, 0.75f, 1f, 0.5f, 1f,
    ), 5126, 8, "VEC2", 34962)
    val indices = accessor(shorts(0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7), 5123, 12, "SCALAR", 34963)
    gltf {
        put("scenes", JSONArray("""[{"nodes":[0]}]"""))
        put("nodes", JSONArray("""[{"mesh":0}]"""))
        put("meshes", JSONArray("""[{"primitives":[{"attributes":{"POSITION":$positions,"TEXCOORD_0":$uv},
            "indices":$indices,"material":0}]}]"""))
        put("extensionsUsed", JSONArray("""["KHR_materials_unlit"]"""))
        put("materials", JSONArray("""[{"name":"Body","alphaMode":"BLEND","extensions":{"KHR_materials_unlit":{}},
            "pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}]"""))
        put("textures", JSONArray("""[{"source":0,"sampler":0}]"""))
        put("samplers", JSONArray("""[{"minFilter":9728,"magFilter":9728}]"""))
        put("images", JSONArray("""[{"bufferView":$image,"mimeType":"image/png"}]"""))
    }
}

/** One quad sampling [image], through its second UV set if the first one holds [unreadPackedUvs]. */
private fun texturedQuad(image: ByteArray, unreadPackedUvs: Boolean = false): Gltf = BinWriter().run {
    val positions = accessor(floats(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f), 5126, 4, "VEC3", 34962, bounds = true)
    val uvs = accessor(floats(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f), 5126, 4, "VEC2", 34962)
    val indices = accessor(shorts(0, 1, 2, 0, 2, 3), 5123, 6, "SCALAR", 34963)
    val imageView = view(image)
    val packedUvs = if (unreadPackedUvs) accessor(ByteArray(8), 5121, 4, "VEC2", 34962) else null
    val uvSet = if (unreadPackedUvs) 1 else 0
    gltf {
        put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
        put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
        put("meshes", JSONArray().put(JSONObject().put("primitives", JSONArray().put(JSONObject().apply {
            put("attributes", JSONObject().put("POSITION", positions).apply {
                packedUvs?.let { put("TEXCOORD_0", it) }
                put("TEXCOORD_$uvSet", uvs)
            })
            put("indices", indices)
            put("material", 0)
        }))))
        put("materials", JSONArray().put(JSONObject().put("pbrMetallicRoughness",
            JSONObject().put("baseColorTexture", JSONObject().put("index", 0).put("texCoord", uvSet)))))
        put("textures", JSONArray().put(JSONObject().put("source", 0)))
        put("images", JSONArray().put(JSONObject().put("bufferView", imageView).put("mimeType", "image/png")))
    }
}

/** One triangle skinned to the first joint of a skin of [joints] joints, all children of node 0. */
private fun skinnedTriangle(joints: Int): Gltf = BinWriter().run {
    val positions = accessor(floats(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), 5126, 3, "VEC3", 34962, bounds = true)
    val jointIndices = accessor(ByteArray(12), 5121, 3, "VEC4", 34962)
    val weights = accessor(floats(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f), 5126, 3, "VEC4", 34962)
    val indices = accessor(shorts(0, 1, 2), 5123, 3, "SCALAR", 34963)
    gltf {
        put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0).put(1))))
        put("nodes", JSONArray().apply {
            put(JSONObject().put("children", JSONArray((2 until joints + 2).toList())))
            put(JSONObject().put("mesh", 0).put("skin", 0))
            repeat(joints) { put(JSONObject().put("name", "joint$it")) }
        })
        put("skins", JSONArray().put(JSONObject().put("joints", JSONArray((2 until joints + 2).toList()))))
        put("meshes", JSONArray().put(JSONObject().put("primitives", JSONArray().put(JSONObject().apply {
            put("attributes", JSONObject().put("POSITION", positions).put("JOINTS_0", jointIndices).put("WEIGHTS_0", weights))
            put("indices", indices)
        }))))
    }
}

private fun glb(gltf: Gltf): ByteArray {
    val json = gltf.json.toString().toByteArray(Charsets.UTF_8).let { it + ByteArray((4 - it.size % 4) % 4) { ' '.code.toByte() } }
    val total = 12 + 8 + json.size + 8 + gltf.bin.size
    return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46546C67)
        putInt(2)
        putInt(total)
        putInt(json.size)
        putInt(0x4E4F534A)
        put(json)
        putInt(gltf.bin.size)
        putInt(0x004E4942)
        put(gltf.bin)
    }.array()
}
