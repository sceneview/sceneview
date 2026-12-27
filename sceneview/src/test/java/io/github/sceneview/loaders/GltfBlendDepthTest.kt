package io.github.sceneview.loaders

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GltfBlendDepthTest {
    // Texels per thousand, from the base color maps of the affected models.
    @Test fun camera() = bodyAndWindow(998)
    @Test fun elephant() = bodyAndWindow(990, holes = 5)
    @Test fun gameBoy() = bodyAndWindow(969)
    @Test fun vespa() = bodyAndWindow(973, holes = 13)
    @Test fun coffeeCartProps() = bodyAndWindow(943)
    @Test fun coffeeCartGrinder() = bodyAndWindow(813)
    @Test fun a_single_translucent_texel_survives_sampling() = bodyAndWindow(999, width = 1000)

    private fun bodyAndWindow(opaque: Int, holes: Int = 0, width: Int = 40) {
        val source = model(texture(opaque, holes, width))
        val before = source.array().clone()
        val parsed = GltfLimits.parse(source)
        val result = GltfMaterialCompatibility.prepare(source.asReadOnlyBuffer(), gltf = parsed) as ByteBuffer
        val out = GltfLimits.parse(result)
        out.check(4096)
        val json = out.json!!
        assertEquals("MASK", json.material.getString("alphaMode"))
        assertTrue(json.material.getDouble("alphaCutoff") in 0.99..0.999)
        assertEquals("Body", json.material.getString("name"))
        val blend = json.getJSONArray("materials").getJSONObject(1)
        assertEquals("BLEND", blend.getString("alphaMode"))
        assertEquals("__sceneview_blend_0", blend.getString("name"))
        assertTrue(blend.getBoolean("doubleSided"))
        assertEquals(json.material.pbr.toString(), blend.pbr.toString())
        assertEquals(2, json.primitives.length())
        assertEquals(0, json.primitive.getInt("material"))
        assertEquals(1, json.primitives.getJSONObject(1).getInt("material"))
        assertEquals(json.primitive.getJSONObject("attributes").toString(),
            json.primitives.getJSONObject(1).getJSONObject("attributes").toString())
        assertEquals(1, parsed.movedTo(result).pickGeometry()!!.nodes.single()!!.shapes.size)
        assertEquals(json.toString(), parsed.json.toString())
        assertArrayEquals(before, source.array())
        assertEquals(bin(source), bin(result))
        assertSame(result, GltfMaterialCompatibility.prepare(result))
    }

    @Test
    fun shared_material_and_mesh_keep_the_authored_slots() {
        val json = prepared(model {
            getJSONArray("materials").put(JSONObject("""{"name":"Strap"}"""))
            primitives.put(JSONObject(primitive.toString()).put("material", 1))
            primitives.put(JSONObject(primitive.toString()))
            getJSONArray("nodes").put(JSONObject().put("mesh", 0))
        })
        assertEquals(3, json.getJSONArray("materials").length())
        assertEquals(listOf(0, 1, 0, 2, 2), (0 until json.primitives.length()).map {
            json.primitives.getJSONObject(it).getInt("material")
        })
    }

    @Test
    fun an_embedded_image_survives_the_second_parse() {
        val uri = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(texture(990))
        val json = prepared(model {
            getJSONArray("images").put(0, JSONObject().put("uri", uri))
            material.pbr.put("baseColorFactor", JSONArray("[0.5,0.2,0.3,1]"))
        })
        assertEquals("MASK", json.material.getString("alphaMode"))
        assertEquals(uri, json.getJSONArray("images").getJSONObject(0).getString("uri"))
    }

    @Test
    fun no_alpha_source_needs_only_one_opaque_draw() {
        for (image in listOf(null, texture(1000), texture(1000, rgb = true), texture(1000, jpeg = true))) {
            val json = prepared(model(image))
            assertEquals("OPAQUE", json.material.optString("alphaMode", "OPAQUE"))
            assertEquals(1, json.primitives.length())
            assertEquals(1, json.getJSONArray("materials").length())
        }
    }

    @Test
    fun vertex_alpha_on_any_user_of_the_material_rules_out_promotion() {
        fun coloured(type: String) = model(null) {
            val accessors = getJSONArray("accessors")
            accessors.put(JSONObject("""{"componentType":5126,"type":"$type","count":3}"""))
            val second = JSONObject(primitive.toString())
            second.getJSONObject("attributes").put("COLOR_0", accessors.length() - 1)
            primitives.put(second)
        }
        assertEquals("OPAQUE", prepared(coloured("VEC3")).material.optString("alphaMode", "OPAQUE"))
        unchanged(coloured("VEC4"))
    }

    @Test
    fun no_pass_if_it_would_shift_or_shadow_an_original_material() {
        unchanged(model { primitives.put(JSONObject(primitive.toString()).apply { remove("material") }) })
        unchanged(model { material.put("name", "__sceneview_blend_0") })
        unchanged(model {
            getJSONArray("materials").put(JSONObject())
            val second = JSONObject(primitive.toString()).put("material", 1)
            second.getJSONObject("attributes").put("COLOR_0", 0)
            primitives.put(second)
        })
    }

    @Test
    fun feathers_hair_and_glass_stay_blended() {
        unchanged(model(texture(854, 72)))
        unchanged(model(texture(702, 148)))
        unchanged(model(texture(0)))
        unchanged(model(null) { material.pbr.put("baseColorFactor", JSONArray("[1,1,1,0.8]")) })
        for (extension in listOf("KHR_materials_transmission", "KHR_materials_pbrSpecularGlossiness")) {
            unchanged(model(null) { material.put("extensions", JSONObject().put(extension, JSONObject())) })
        }
    }

    @Test
    fun no_extra_pass_for_variants_draco_morphs_or_a_large_scan() {
        for (name in listOf("KHR_materials_variants", "KHR_draco_mesh_compression")) {
            unchanged(model { primitive.put("extensions", JSONObject().put(name, JSONObject())) })
        }
        unchanged(model { put("extensionsUsed", JSONArray("""["KHR_animation_pointer"]""")) })
        unchanged(model { primitive.put("targets", JSONArray("[{}]")) })
        unchanged(model { getJSONArray("accessors").getJSONObject(0).put("count", 1_000_000) })
        unchanged(model { repeat(512) { primitives.put(primitive) } })
        unchanged(model {
            getJSONArray("bufferViews").getJSONObject(0).put("byteStride", 252)
            getJSONArray("accessors").getJSONObject(0).put("count", 40_000)
        })
    }

    @Test
    fun no_guess_from_a_missing_image_an_alternate_source_or_a_truncated_png() {
        unchanged(model { getJSONArray("images").put(0, JSONObject().put("uri", "window.jpg")) })
        unchanged(model { getJSONArray("textures").getJSONObject(0).put("extensions",
            JSONObject("""{"KHR_texture_basisu":{"source":1}}""")) })
        unchanged(model(texture(1000).copyOf(36)))
        unchanged(model { material.put("alphaMode", "MASK") })
        unchanged(model { material.remove("alphaMode") })
    }

    private fun unchanged(source: ByteBuffer) {
        val before = source.array().clone()
        assertSame(source, GltfMaterialCompatibility.prepare(source, ownsSource = true))
        assertArrayEquals(before, source.array())
    }

    private fun prepared(source: ByteBuffer): JSONObject {
        val result = GltfMaterialCompatibility.prepare(source) as ByteBuffer
        return JSONObject(GltfBufferUris.jsonText(result.duplicate().order(ByteOrder.LITTLE_ENDIAN))!!)
    }

    private val JSONObject.material get() = getJSONArray("materials").getJSONObject(0)
    private val JSONObject.pbr get() = getJSONObject("pbrMetallicRoughness")
    private val JSONObject.primitives get() = getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
    private val JSONObject.primitive get() = primitives.getJSONObject(0)

    private fun bin(glb: ByteBuffer) = glb.duplicate().order(ByteOrder.LITTLE_ENDIAN).apply {
        position(20 + getInt(12))
    }

    private fun texture(
        opaque: Int,
        holes: Int = 0,
        width: Int = 40,
        rgb: Boolean = false,
        jpeg: Boolean = false,
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(width, 1000 / width, Bitmap.Config.ARGB_8888)
        bitmap.setHasAlpha(!rgb)
        val pixels = IntArray(1000) { if (it < opaque) -1 else if (it < opaque + holes) 0 else 0x660000ff }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, bitmap.height)
        val bytes = ByteArrayOutputStream()
        val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        check(bitmap.compress(format, 100, bytes))
        bitmap.recycle()
        return bytes.toByteArray()
    }

    private fun model(image: ByteArray? = texture(990), edit: JSONObject.() -> Unit = {}): ByteBuffer {
        val data = ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN).apply {
            asFloatBuffer().put(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f))
        }.array() + (image ?: byteArrayOf())
        val json = JSONObject("""{"asset":{"version":"2.0"},"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0,"TEXCOORD_0":1},"material":0}]}],
            "materials":[{"name":"Body","alphaMode":"BLEND","doubleSided":true,"pbrMetallicRoughness":{}}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                         {"bufferView":1,"componentType":5126,"count":3,"type":"VEC2"}],
            "bufferViews":[{"buffer":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":24}],
            "buffers":[{"byteLength":${data.size}}]}""")
        if (image != null) {
            val mime = if (image[0] == 0xff.toByte()) "image/jpeg" else "image/png"
            json.getJSONArray("bufferViews").put(
                JSONObject("""{"buffer":0,"byteOffset":60,"byteLength":${image.size}}""")
            )
            json.put("images", JSONArray("""[{"bufferView":2,"mimeType":"$mime"}]"""))
            json.put("textures", JSONArray("""[{"source":0}]"""))
            json.material.pbr.put("baseColorTexture", JSONObject().put("index", 0))
        }
        return glb(json.apply(edit).toString(), data)
    }
}
