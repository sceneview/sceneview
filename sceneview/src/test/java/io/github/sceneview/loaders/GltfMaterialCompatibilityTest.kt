package io.github.sceneview.loaders

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class GltfMaterialCompatibilityTest {
    private val json = """{"asset":{"version":"2.0"},
        "extensionsUsed":["KHR_materials_volume","KHR_materials_transmission"],
        "extensionsRequired":["KHR_materials_volume"],
        "materials":[{"extensions":{"KHR_materials_volume":{"thicknessFactor":1},
        "KHR_materials_transmission":{"transmissionFactor":0.9},
        "KHR_materials_iridescence":{"iridescenceFactor":1},
        "KHR_materials_specular":{},"KHR_materials_dispersion":{}}}],
        "images":[{"mimeType":"image/png","uri":"a/b.png"}],
        "extras":{"KHR_materials_volume":"preserve metadata"}}""".trimIndent()

    @Test
    fun drops_only_unrepresentable_material_extensions_and_their_declarations() {
        // A read-only slice with a non-zero position must remain untouched.
        val source = ByteBuffer.wrap(("prefix" + json).toByteArray()).apply { position(6) }
            .asReadOnlyBuffer()
        val prepared = GltfMaterialCompatibility.prepare(source) as ByteBuffer
        assertEquals(6, source.position())
        assertEquals('K', source.get(6 + json.indexOf("KHR_materials_volume")).toInt().toChar())
        val text = GltfBufferUris.jsonText(prepared.duplicate().order(ByteOrder.LITTLE_ENDIAN))!!
        val result = JSONObject(text)
        val extensions = result.getJSONArray("materials").getJSONObject(0).getJSONObject("extensions")
        assertFalse(extensions.has("KHR_materials_volume"))
        assertFalse(extensions.has("KHR_materials_specular"))
        assertFalse(extensions.has("KHR_materials_dispersion"))
        assertEquals(0.9, extensions.getJSONObject("KHR_materials_transmission").getDouble("transmissionFactor"), 0.0)
        assertTrue(extensions.has("KHR_materials_iridescence"))
        assertEquals("preserve metadata", result.getJSONObject("extras").getString("KHR_materials_volume"))
        assertFalse(result.has("extensionsRequired"))
        assertEquals("KHR_materials_transmission", result.getJSONArray("extensionsUsed").getString(0))
        assertTrue("cgltf must see a literal slash in mimeType", text.contains("image/png"))
    }

    @Test
    fun glb_rewrite_preserves_all_trailing_chunks_and_updates_lengths() {
        val encoded = json.toByteArray()
        val padded = (encoded.size + 3) and -4
        val source = ByteBuffer.allocate(20 + padded + 12).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67); putInt(2); putInt(capacity())
            putInt(padded); putInt(0x4E4F534A); put(encoded)
            repeat(padded - encoded.size) { put(32.toByte()) }
            putInt(4); putInt(0x004E4942); putInt(0x12345678)
            flip()
        }
        val prepared = (GltfMaterialCompatibility.prepare(source) as ByteBuffer).order(ByteOrder.LITTLE_ENDIAN)
        assertTrue(prepared.isDirect)
        assertEquals(prepared.remaining(), prepared.getInt(8))
        val tail = 20 + prepared.getInt(12)
        assertEquals(0, tail % 4)
        assertEquals(4, prepared.getInt(tail))
        assertEquals(0x004E4942, prepared.getInt(tail + 4))
        assertEquals(0x12345678, prepared.getInt(tail + 8))
        assertEquals(0, source.position())
    }

    @Test
    fun escaped_extension_name_cannot_bypass_the_workaround() {
        val escaped = json.replace("KHR_materials_volume", "KHR_materials_" + "\\u0076olume")
        val source = ByteBuffer.wrap(escaped.toByteArray())
        val prepared = GltfMaterialCompatibility.prepare(source) as ByteBuffer
        val result = JSONObject(GltfBufferUris.jsonText(prepared.order(ByteOrder.LITTLE_ENDIAN))!!)
        assertFalse(result.getJSONArray("materials").getJSONObject(0)
            .getJSONObject("extensions").has("KHR_materials_volume"))
    }

    /** A GLB with [json] as its JSON chunk and a 12-byte BIN chunk, the way a file reads from disk. */
    private fun glb(json: String = this.json): ByteBuffer {
        val encoded = json.toByteArray()
        val padded = (encoded.size + 3) and -4
        return ByteBuffer.allocate(20 + padded + 20).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67); putInt(2); putInt(capacity())
            putInt(padded); putInt(0x4E4F534A); put(encoded)
            repeat(padded - encoded.size) { put(32.toByte()) }
            putInt(12); putInt(0x004E4942); putInt(0x12345678); putInt(0x0BADF00D); putInt(-1)
            flip()
        }
    }

    @Test
    fun an_owned_glb_is_rewritten_in_place_without_a_second_copy() {
        // A 5.8 MB GLB with KHR_materials_specular: the copy doubled the Java heap a load needed
        // (a direct buffer is a Java array on ART) and ran a 16 MiB heap out of memory (#5271).
        val source = glb()
        val before = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = before.getInt(12)
        val prepared = GltfMaterialCompatibility.prepare(source, ownsSource = true) as ByteBuffer
        assertSame(source, prepared)
        assertEquals(0, prepared.position())
        val glb = prepared.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        // Header, chunk lengths and the BIN chunk are untouched: only the JSON text changed.
        assertEquals(glb.capacity(), glb.getInt(8))
        assertEquals(jsonLength, glb.getInt(12))
        val bin = 20 + jsonLength
        assertEquals(12, glb.getInt(bin))
        assertEquals(0x004E4942, glb.getInt(bin + 4))
        assertEquals(0x12345678, glb.getInt(bin + 8))
        assertEquals(0x0BADF00D, glb.getInt(bin + 12))
        assertEquals(-1, glb.getInt(bin + 16))
        val text = GltfBufferUris.jsonText(glb)!!
        val result = JSONObject(text)
        val extensions = result.getJSONArray("materials").getJSONObject(0).getJSONObject("extensions")
        assertFalse(extensions.has("KHR_materials_volume"))
        assertFalse(extensions.has("KHR_materials_specular"))
        assertTrue(extensions.has("KHR_materials_transmission"))
        assertTrue("cgltf must see a literal slash in mimeType", text.contains("image/png"))
        // Idempotent: a second pass finds nothing to drop and returns the buffer as it is.
        assertSame(prepared, GltfMaterialCompatibility.prepare(prepared, ownsSource = true))
    }

    @Test
    fun an_owned_gltf_is_rewritten_in_place_and_padded_with_spaces() {
        val source = ByteBuffer.wrap(json.toByteArray())
        val prepared = GltfMaterialCompatibility.prepare(source, ownsSource = true) as ByteBuffer
        assertSame(source, prepared)
        assertEquals(json.toByteArray().size, prepared.remaining())
        val result = JSONObject(GltfBufferUris.jsonText(prepared.duplicate().order(ByteOrder.LITTLE_ENDIAN))!!)
        assertFalse(result.has("extensionsRequired"))
    }

    @Test
    fun a_buffer_the_caller_owns_is_never_written_to() {
        val source = glb()
        val original = ByteArray(source.remaining()).also { source.duplicate().get(it) }
        val prepared = GltfMaterialCompatibility.prepare(source) as ByteBuffer
        assertTrue(prepared !== source)
        val after = ByteArray(source.remaining()).also { source.duplicate().get(it) }
        assertTrue(original.contentEquals(after))
        // Read-only, even when the loader says it owns it: copied, not written.
        val readOnly = glb().asReadOnlyBuffer()
        assertTrue(GltfMaterialCompatibility.prepare(readOnly, ownsSource = true) !== readOnly)
    }

    @Test
    fun json_that_grows_past_its_chunk_falls_back_to_a_copy() {
        // Re-serialising can lengthen a number: 1e9 is written 1000000000. No room left in place.
        val numbers = List(40) { "1e9" }.joinToString(",")
        val grown = """{"asset":{"version":"2.0"},"extras":{"n":[$numbers]},""" +
            """"materials":[{"extensions":{"KHR_materials_specular":{}}}]}"""
        val source = glb(grown)
        val prepared = (GltfMaterialCompatibility.prepare(source, ownsSource = true) as ByteBuffer)
            .order(ByteOrder.LITTLE_ENDIAN)
        assertTrue(prepared !== source)
        assertTrue(prepared.isDirect)
        assertEquals(prepared.remaining(), prepared.getInt(8))
        val result = JSONObject(GltfBufferUris.jsonText(prepared.duplicate().order(ByteOrder.LITTLE_ENDIAN))!!)
        assertFalse(result.getJSONArray("materials").getJSONObject(0)
            .getJSONObject("extensions").has("KHR_materials_specular"))
    }

    @Test
    fun unaffected_payload_is_returned_without_copying() {
        val source = ByteBuffer.wrap("""{"asset":{"version":"2.0"}}""".toByteArray())
        assertSame(source, GltfMaterialCompatibility.prepare(source))
    }

    @Test
    fun a_model_that_needs_no_fix_is_decided_on_the_parse_the_limits_check_needs() {
        // What a search of the text would stop at: component types, numbers that hold their digits,
        // an escape, a sheen its shader supports.
        val healthy = GltfLimits.parse(glb("""{"asset":{"version":"2.0","generator":"\u0041"},
            "accessors":[{"componentType":5122,"type":"VEC4","count":3},{"componentType":5121,"type":"VEC4","count":3},
                         {"componentType":5126,"type":"VEC2","count":51225120}],
            "materials":[{"extensions":{"KHR_materials_sheen":{}}}],
            "meshes":[{"primitives":[{"material":0,"attributes":{"JOINTS_0":1,"WEIGHTS_0":0,"TEXCOORD_0":2}}]}]}"""))
        // These bytes need a fix. They come back as they are: nothing read them again.
        val bytes = glb()
        assertSame(bytes, GltfMaterialCompatibility.prepare(bytes, gltf = healthy))
        assertTrue(GltfMaterialCompatibility.prepare(bytes) !== bytes)
    }

    @Test
    fun trailing_commas_are_ignored_when_rewriting_a_model_with_embedded_data() {
        val uri = "data:application/octet-stream;base64,AQID"
        val source = ByteBuffer.wrap("""{"asset":{"version":"2.0",},
            "buffers":[{"byteLength":3,"uri":"$uri"}, ],
            "materials":[{"extensions":{"KHR_materials_specular":{}}}],}""".toByteArray())
        val parsed = GltfLimits.parse(source)
        parsed.check(0)
        val prepared = GltfMaterialCompatibility.prepare(source, gltf = parsed) as ByteBuffer
        val json = JSONObject(GltfBufferUris.jsonText(prepared)!!)
        assertEquals(1, json.getJSONArray("buffers").length())
        assertEquals(uri, json.getJSONArray("buffers").getJSONObject(0).getString("uri"))
        assertFalse(json.toString().contains("KHR_materials_specular"))
    }

    @Test
    fun embedded_data_is_whole_after_a_rewrite_and_the_shared_parse_follows_it() {
        // Longer than the head GltfLimits.parse keeps of a data: URI.
        val uri = "data:application/octet-stream;base64," + "AbCd".repeat(40_000)
        val text = json.replace("\"images\"", "\"buffers\":[{\"byteLength\":120000,\"uri\":\"$uri\"}],\"images\"")
        for (owned in listOf(true, false)) {
            val source = ByteBuffer.wrap(text.toByteArray())
            val gltf = GltfLimits.parse(source)
            val prepared = GltfMaterialCompatibility.prepare(source, owned, gltf) as ByteBuffer
            assertEquals(owned, prepared === source)
            val result = JSONObject(GltfBufferUris.jsonText(prepared.duplicate().order(ByteOrder.LITTLE_ENDIAN))!!)
            assertEquals(uri, result.getJSONArray("buffers").getJSONObject(0).getString("uri"))
            assertFalse(result.has("extensionsRequired"))
            assertEquals(GltfLimits.parse(prepared).json.toString(), gltf.json.toString())
        }
    }

    @Test
    fun keeps_the_features_the_selected_ubershader_can_receive() {
        fun check(
            names: String,
            kept: String,
            alpha: String = "OPAQUE",
            sheenTexture: String? = null,
        ) {
            val extensions = JSONObject()
            for (name in names.split(' ')) extensions.put("KHR_materials_$name", JSONObject())
            if (sheenTexture != null) {
                extensions.getJSONObject("KHR_materials_sheen").put(sheenTexture, JSONObject().put("index", 0))
            }
            val source = glb("""{"materials":[{"alphaMode":"$alpha","extensions":$extensions}]}""")
            val prepared = GltfMaterialCompatibility.prepare(source) as ByteBuffer
            if (names == kept) assertSame(source, prepared)
            val json = JSONObject(GltfBufferUris.jsonText(prepared.order(ByteOrder.LITTLE_ENDIAN))!!)
            val result = json.getJSONArray("materials").getJSONObject(0).getJSONObject("extensions")
            assertEquals("$alpha $names $sheenTexture", kept.split(' ').filter { it.isNotEmpty() }.toSet(),
                result.keys().asSequence().map { it.removePrefix("KHR_materials_") }.toSet())
        }

        check("sheen", "sheen")
        check("sheen ior", "sheen")
        check("sheen unlit", "unlit")
        check("pbrSpecularGlossiness ior sheen transmission", "pbrSpecularGlossiness")
        check("pbrSpecularGlossiness ior", "pbrSpecularGlossiness")
        check("pbrSpecularGlossiness transmission", "pbrSpecularGlossiness")
        check("clearcoat ior sheen transmission", "clearcoat ior sheen transmission", "BLEND")
        for (alpha in listOf("MASK", "BLEND")) {
            check("sheen", "", alpha)
            check("sheen ior", "ior", alpha)
            check("transmission sheen ior", "transmission sheen ior", alpha)
        }
        for (texture in listOf("sheenColorTexture", "sheenRoughnessTexture")) {
            check("sheen", "sheen", sheenTexture = texture)
            check("transmission sheen ior", "transmission ior", sheenTexture = texture)
        }
    }

    @Test
    fun one_blended_material_does_not_remove_sheen_from_an_opaque_sibling_or_the_file() {
        val source = glb("""{
            "extensionsUsed":["KHR_materials_sheen"],
            "extensionsRequired":["KHR_materials_sheen"],
            "materials":[
                {"extensions":{"KHR_materials_sheen":{"sheenRoughnessFactor":0.5}}},
                {"alphaMode":"BLEND","extensions":{"KHR_materials_sheen":{}}}
            ]}""")
        val refusal = assertThrows(UnsupportedGltfExtensionException::class.java) {
            GltfRequiredExtensions.check(source)
        }
        assertEquals(listOf("KHR_materials_sheen"), refusal.extensions)
        val prepared = GltfMaterialCompatibility.prepare(source, ownsSource = true) as ByteBuffer
        val result = JSONObject(GltfBufferUris.jsonText(prepared)!!)
        val materials = result.getJSONArray("materials")
        assertTrue(materials.getJSONObject(0).getJSONObject("extensions").has("KHR_materials_sheen"))
        assertFalse(materials.getJSONObject(1).getJSONObject("extensions").has("KHR_materials_sheen"))
        assertEquals("KHR_materials_sheen", result.getJSONArray("extensionsUsed").getString(0))
        assertSame(prepared, GltfMaterialCompatibility.prepare(prepared))
    }

    @Test
    fun strict_checks_report_only_required_losses_in_file_order() {
        val source = glb("""{
            "extensionsRequired":["KHR_materials_transmission","KHR_materials_volume","KHR_materials_ior"],
            "materials":[{"extensions":{
                "KHR_materials_pbrSpecularGlossiness":{}, "KHR_materials_ior":{},
                "KHR_materials_transmission":{}, "KHR_materials_sheen":{}
            }}]}""")
        assertEquals(listOf("KHR_materials_transmission", "KHR_materials_volume", "KHR_materials_ior"),
            GltfRequiredExtensions.unsupported(source))
        GltfRequiredExtensions.check(glb("""{"extensionsRequired":["KHR_materials_sheen"],
            "materials":[{"extensions":{"KHR_materials_sheen":{},"KHR_materials_ior":{}}}]}"""))
        GltfRequiredExtensions.check(glb("""{"extensionsUsed":["KHR_materials_sheen"],
            "materials":[{"alphaMode":"BLEND","extensions":{"KHR_materials_sheen":{}}}]}"""))
    }
}
