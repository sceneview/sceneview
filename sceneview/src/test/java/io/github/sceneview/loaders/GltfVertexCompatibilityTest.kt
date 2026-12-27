package io.github.sceneview.loaders

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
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
class GltfVertexCompatibilityTest {
    @Test
    fun a_gap_in_the_colour_sets_still_costs_a_buffer_per_colour() {
        val source = text("""{"asset":{"version":"2.0"},"nodes":[{"mesh":0}],"accessors":[
            {"componentType":5126,"type":"VEC3","count":3,"min":[0,0,0],"max":[0,0,0]},
            {"componentType":5126,"type":"VEC2","count":3},{"componentType":5121,"type":"VEC4","count":3},
            {"componentType":5126,"type":"VEC4","count":3}],"meshes":[{"primitives":[{"attributes":{
            "POSITION":0,"NORMAL":0,"TEXCOORD_0":1,"TEXCOORD_1":1,"JOINTS_0":2,"WEIGHTS_0":3,
            "COLOR_3":3,"COLOR_1":3,"COLOR_0":3}}]}]}""")
        val attributes = preparedJson(source).getJSONArray("meshes").getJSONObject(0)
            .getJSONArray("primitives").getJSONObject(0).getJSONObject("attributes")
        assertEquals(8, attributes.length())
        assertTrue(attributes.has("COLOR_0"))
        assertTrue(attributes.has("COLOR_1"))
        assertFalse(attributes.has("COLOR_3"))
    }

    @Test
    fun bare_texcoord_is_set_zero_and_its_packed_bytes_are_realigned() {
        assertPackedUvIsAligned("TEXCOORD")
    }

    @Test
    fun cgltf_reads_the_numeric_prefix_of_a_uv_suffix_or_defaults_to_zero() {
        for (name in listOf("TEXCOORD_LM", "TEXCOORD_", "TEXCOORD_0_1")) {
            assertPackedUvIsAligned(name)
        }
        assertPackedUvIsAligned("TEXCOORD_1a", set = 1)
        val duplicate = text("""{"nodes":[{"mesh":0}],"meshes":[{"primitives":[
            {"attributes":{"TEXCOORD_LM":0,"TEXCOORD_0":1}}]}]}""")
        val error = assertThrows(GltfLimitException::class.java) { GltfMaterialCompatibility.prepare(duplicate) }
        assertTrue(error.message!!, "more than once" in error.message!!)
    }

    private fun assertPackedUvIsAligned(name: String, set: Int = 0) {
        val source = glb("""{"asset":{"version":"2.0"},"nodes":[{"mesh":0}],
            "buffers":[{"byteLength":6}],"bufferViews":[{"buffer":0,"byteLength":6}],
            "accessors":[{"bufferView":0,"componentType":5121,"normalized":true,"type":"VEC2","count":3},
                         {"componentType":5126,"type":"VEC3","count":3,"min":[0,0,0],"max":[0,0,0]}],
            "materials":[{"normalTexture":{"index":0,"texCoord":$set}}],"textures":[{}],
            "meshes":[{"primitives":[{"material":0,"attributes":{"POSITION":1,"$name":0}}]}]}""", ByteArray(8))
        val json = preparedJson(source)
        val view = json.getJSONArray("accessors").getJSONObject(0).getInt("bufferView")
        assertEquals(name, 4, json.getJSONArray("bufferViews").getJSONObject(view).optInt("byteStride"))
    }

    @Test
    fun an_unreferenced_mesh_does_not_need_a_vertex_buffer() {
        fun source(mesh: String) = text("""{"asset":{"version":"2.0"},"nodes":[{"mesh":$mesh}],
            "accessors":[{"componentType":5126,"type":"VEC3","count":3},
                         {"componentType":5126,"type":"VEC4","count":3}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0,"JOINTS_0":1}}]},
                      {"primitives":[{"attributes":{"POSITION":0}}]}]}""")
        val orphan = source("1")
        assertSame(orphan, GltfMaterialCompatibility.prepare(orphan))
        GltfLimits.check(orphan, 0)
        // cgltf uses atoi("null") and builds mesh 0.
        assertThrows(GltfLimitException::class.java) { GltfMaterialCompatibility.prepare(source("null")) }
    }

    @Test
    fun custom_vertex_attributes_are_removed_from_the_primitive_and_its_draco_mapping_only() {
        val source = text("""{"asset":{"version":"2.0"},"nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"_BATCHID":1,"POSITION":0,"_FOO":2},
            "extensions":{"KHR_draco_mesh_compression":{"bufferView":0,
            "attributes":{"POSITION":2,"_BATCHID":0,"_FOO":1}}},"extras":{"_BATCHID":7}}]}]}""")
        val primitive = preparedJson(source).getJSONArray("meshes").getJSONObject(0)
            .getJSONArray("primitives").getJSONObject(0)
        val draco = primitive.getJSONObject("extensions").getJSONObject("KHR_draco_mesh_compression")
        assertEquals("""{"POSITION":0}""", primitive.getJSONObject("attributes").toString())
        assertEquals("""{"POSITION":2}""", draco.getJSONObject("attributes").toString())
        assertEquals(7, primitive.getJSONObject("extras").getInt("_BATCHID"))
    }

    @Test
    fun two_names_for_one_vertex_binding_leave_a_buffer_unused() {
        val source = text("""{"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0,"POSITION_1":1}}]}]}""")
        assertThrows(GltfLimitException::class.java) { GltfMaterialCompatibility.prepare(source) }
    }

    @Test
    fun floating_point_joints_without_readable_bytes_are_refused() {
        val source = text("""{"accessors":[{"componentType":5126,"type":"VEC4","count":3}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"JOINTS":0}}]}]}""")
        assertThrows(GltfLimitException::class.java) { GltfMaterialCompatibility.prepare(source) }
    }

    @Test
    fun float_joints_get_one_integer_copy_without_changing_other_uses_of_the_accessor() {
        val values = intArrayOf(0, 1, 2, 3, 5, 7, 11, 13, 17, 19, 23, 255)
        val bin = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(42)
            repeat(3) { vertex ->
                putFloat(-1f)
                repeat(4) { putFloat(values[vertex * 4 + it].toFloat()) }
            }
        }.array()
        val source = glb("""{"asset":{"version":"2.0"},"nodes":[{"mesh":0}],
            "buffers":[{"byteLength":64}],
            "bufferViews":[{"buffer":0,"byteOffset":4,"byteLength":60,"byteStride":20}],
            "accessors":[{"bufferView":0,"byteOffset":4,"componentType":5126,"type":"VEC4","count":3},
                         {"componentType":5126,"type":"VEC3","count":3}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":1,"JOINTS_0":0,"COLOR_0":0}},
                                     {"attributes":{"POSITION":1,"JOINTS":0}}]}]}""", bin)
        val shared = GltfLimits.parse(source)
        val result = (GltfMaterialCompatibility.prepare(source, gltf = shared) as ByteBuffer).order(ByteOrder.LITTLE_ENDIAN)
        val json = JSONObject(GltfBufferUris.jsonText(result)!!)
        assertEquals(json.toString(), shared.json.toString())
        val primitives = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
        val attributes = primitives.getJSONObject(0).getJSONObject("attributes")
        val index = attributes.getInt("JOINTS_0")
        assertEquals(index, primitives.getJSONObject(1).getJSONObject("attributes").getInt("JOINTS"))
        assertEquals(0, attributes.getInt("COLOR_0"))
        assertEquals(5126, json.getJSONArray("accessors").getJSONObject(0).getInt("componentType"))
        val joints = json.getJSONArray("accessors").getJSONObject(index)
        assertEquals(5123, joints.getInt("componentType"))
        assertEquals("VEC4", joints.getString("type"))
        assertFalse(joints.optBoolean("normalized"))
        val view = json.getJSONArray("bufferViews").getJSONObject(joints.getInt("bufferView"))
        assertEquals(8, view.getInt("byteStride"))
        val header = 20 + result.getInt(12)
        assertEquals(bin.size + 24, result.getInt(header))
        val start = header + 8 + view.getInt("byteOffset")
        values.forEachIndexed { i, value -> assertEquals(value, result.getShort(start + i * 2).toInt()) }
        GltfLimits.check(result, 0)
        assertSame(result, GltfMaterialCompatibility.prepare(result))
    }

    @Test
    fun invalid_joint_numbers_are_not_rounded_or_wrapped() {
        val json = """{"nodes":[{"mesh":0}],"buffers":[{"byteLength":16}],
            "bufferViews":[{"buffer":0,"byteLength":16}],
            "accessors":[{"bufferView":0,"componentType":5126,"type":"VEC4","count":1}],
            "meshes":[{"primitives":[{"attributes":{"JOINTS_0":0}}]}]}"""
        for (value in listOf(-1f, 0.5f, 256f, 65536f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val bin = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putFloat(12, value).array()
            val error = assertThrows("$value", GltfLimitException::class.java) {
                GltfMaterialCompatibility.prepare(glb(json, bin))
            }
            assertTrue(error.message!!, "vertex 0" in error.message!!)
        }
    }

    @Test
    fun a_stride_that_wraps_to_zero_in_filament_is_realigned() {
        val source = glb("""{"buffers":[{"byteLength":258}],
            "bufferViews":[{"buffer":0,"byteLength":258,"byteStride":256}],
            "accessors":[{"bufferView":0,"componentType":5121,"type":"VEC2","count":2}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"TEXCOORD_0":0}}]}]}""", ByteArray(260))
        assertEquals(4, preparedJson(source).getJSONArray("bufferViews").getJSONObject(1).getInt("byteStride"))
    }

    @Test
    fun an_extra_uv_set_is_skipped_but_a_texture_cannot_index_it() {
        val source = text("""{"accessors":[{"componentType":5121,"type":"VEC2","count":3}],
            "meshes":[{"primitives":[{"attributes":{"TEXCOORD_8":0},"material":0}]}],
            "nodes":[{"mesh":0}],"materials":[{"normalTexture":{"index":0,"texCoord":8}}],"textures":[{}]}""")
        assertSame(source, GltfMaterialCompatibility.prepare(source))
        assertThrows(GltfLimitException::class.java) { GltfLimits.check(source, 0) }
    }

    @Test
    fun only_colours_over_the_per_primitive_budget_are_removed() {
        fun source(colours: Int, unlit: Boolean, skin: Boolean = false): ByteBuffer {
            val attributes = JSONObject().put("POSITION", 0)
            for (i in colours - 1 downTo 0) attributes.put("COLOR_$i", i + 1)
            if (skin) {
                attributes.put("JOINTS_0", 10).put("WEIGHTS_0", 11).put("TEXCOORD_0", 12)
                    .put("JOINTS_1", 13).put("WEIGHTS_1", 14).put("TANGENT", 15).put("NORMAL", 16)
            }
            val extensions = if (unlit) """{"KHR_materials_unlit":{}}""" else "{}"
            return text("""{"materials":[{"extensions":$extensions}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[
                {"material":0,"attributes":$attributes},{"attributes":{"POSITION":0,"COLOR_0":2}}
            ]}]}""")
        }

        // Lit adds a normal frame. With no UVs both dummy UV attributes share one buffer.
        for (unlit in listOf(true, false)) {
            val budget = if (unlit) 6 else 5
            val eight = source(budget, unlit)
            assertSame(eight, GltfMaterialCompatibility.prepare(eight))
            val primitives = preparedJson(source(budget + 1, unlit))
                .getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
            val attributes = primitives.getJSONObject(0).getJSONObject("attributes")
            assertEquals("COLOR_0", attributes.keys().asSequence().first { it.startsWith("COLOR_") })
            assertEquals(1, attributes.getInt("COLOR_0"))
            assertEquals(budget, attributes.getInt("COLOR_${budget - 1}"))
            assertFalse(attributes.has("COLOR_$budget"))
            assertEquals(2, primitives.getJSONObject(1).getJSONObject("attributes").getInt("COLOR_0"))
        }
        val skinned = source(2, unlit = false, skin = true)
        assertSame(skinned, GltfMaterialCompatibility.prepare(skinned))
        val attributes = preparedJson(source(3, unlit = false, skin = true))
            .getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
            .getJSONObject(0).getJSONObject("attributes")
        assertFalse(attributes.has("COLOR_2"))
        assertTrue(attributes.has("COLOR_1"))
        assertEquals(10, attributes.getInt("JOINTS_0"))
        assertEquals(11, attributes.getInt("WEIGHTS_0"))
        assertEquals(12, attributes.getInt("TEXCOORD_0"))
    }

    @Test
    fun a_second_uv_set_alone_takes_two_slots_like_the_first() {
        fun colours(count: Int, skin: Boolean): Int {
            val attributes = JSONObject().put("POSITION", 0).put("TEXCOORD_1", 1)
            repeat(count) { attributes.put("COLOR_$it", 2) }
            if (skin) attributes.put("JOINTS_0", 3).put("WEIGHTS_0", 4)
            return preparedJson(text("""{"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":$attributes}]}]}"""))
                .getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0)
                .getJSONObject("attributes").keys().asSequence().count { it.startsWith("COLOR_") }
        }
        // POSITION, the generated normal frame, UV0 read from TEXCOORD_1 and a dummy UV1: four left.
        assertEquals(4, colours(4, skin = false))
        assertEquals(4, colours(5, skin = false))
        assertEquals(2, colours(3, skin = true))
    }

    @Test
    fun a_uv_set_gltfio_skips_is_neither_realigned_nor_refused() {
        // Two-byte UVs in an external file cannot be realigned. FLOAT2 ones need nothing.
        fun source(material: String, packedSet: Int) = text("""{
            "buffers":[{"byteLength":30,"uri":"mesh.bin"}],
            "bufferViews":[{"buffer":0,"byteLength":24},{"buffer":0,"byteOffset":24,"byteLength":6}],
            "accessors":[{"bufferView":0,"componentType":5126,"type":"VEC2","count":3},
                         {"bufferView":1,"componentType":5121,"normalized":true,"type":"VEC2","count":3}],
            "materials":[$material],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"material":0,"attributes":{
                "TEXCOORD_0":${1 - packedSet},"TEXCOORD_1":$packedSet}}]}]}""")

        val readsNone = "{}"
        val readsFirst = """{"normalTexture":{"index":0}}"""
        val readsSecond = """{"occlusionTexture":{"index":0,"texCoord":1}}"""
        val extensionReadsSecond =
            """{"extensions":{"KHR_materials_clearcoat":{"clearcoatTexture":{"index":0,"texCoord":1}}}}"""
        for ((material, packedSet) in listOf(readsNone to 1, readsFirst to 1, readsSecond to 0)) {
            val source = source(material, packedSet)
            assertSame("$material $packedSet", source, GltfMaterialCompatibility.prepare(source))
        }
        for ((material, packedSet) in listOf(readsNone to 0, readsFirst to 0, readsSecond to 1, extensionReadsSecond to 1)) {
            assertThrows("$material $packedSet", GltfLimitException::class.java) {
                GltfMaterialCompatibility.prepare(source(material, packedSet))
            }
        }
    }

    @Test
    fun realignment_copies_every_vertex_of_a_mesh_larger_than_one_block() {
        // Tightly packed, then interleaved with four other bytes. The data ends with the last vertex.
        for ((stride, count) in listOf(6 to 10_000, 10 to 4_000)) {
            val bin = ByteArray((count - 1) * stride + 6) { (it * 31 + it / 251).toByte() }
            val source = glb("""{"buffers":[{"byteLength":${bin.size}}],
                "bufferViews":[{"buffer":0,"byteLength":${bin.size},"byteStride":$stride}],
                "accessors":[{"bufferView":0,"componentType":5122,"type":"VEC3","count":$count}],
                "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}""", bin)
            val result = (GltfMaterialCompatibility.prepare(source) as ByteBuffer).order(ByteOrder.LITTLE_ENDIAN)
            val data = result.duplicate().apply { position(20 + result.getInt(12) + 8 + bin.size) }
            val expected = ByteArray(count * 8) { if (it % 8 < 6) bin[it / 8 * stride + it % 8] else 0 }
            assertArrayEquals("stride $stride", expected, ByteArray(expected.size).also { data.get(it) })
        }
    }

    @Test
    fun realignment_preserves_values_other_views_and_trailing_chunks() {
        // Two primitives share the accessor. Both the view and the accessor have an offset.
        val bin = ByteArray(28) { (it + 1).toByte() }
        val source = glb("""{
            "buffers":[{"byteLength":26}],
            "bufferViews":[{"buffer":0,"byteOffset":4,"byteLength":22},{"buffer":0,"byteLength":4}],
            "accessors":[{"bufferView":0,"byteOffset":4,"componentType":5122,"normalized":true,
                          "type":"VEC3","count":3}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}},{"attributes":{"POSITION":0}}]}]
        }""", bin)
        val original = source.array().clone()
        val result = (GltfMaterialCompatibility.prepare(source, ownsSource = true) as ByteBuffer)
            .order(ByteOrder.LITTLE_ENDIAN)
        assertArrayEquals(original, source.array())
        assertEquals(4, source.position())
        // The loader checks the copy with the parse it already has: it must be that of the copy.
        val shared = GltfLimits.parse(source)
        val copy = GltfMaterialCompatibility.prepare(source, gltf = shared)
        assertEquals(GltfLimits.parse(copy).json.toString(), shared.json.toString())
        assertEquals(emptyList<String>(), shared.movedTo(copy).violations(0))
        assertEquals(result.remaining(), result.getInt(8))
        val json = JSONObject(GltfBufferUris.jsonText(result)!!)
        val accessor = json.getJSONArray("accessors").getJSONObject(0)
        assertTrue(accessor.getBoolean("normalized"))
        assertEquals(2, accessor.getInt("bufferView"))
        assertEquals(0, accessor.optInt("byteOffset"))
        val views = json.getJSONArray("bufferViews")
        assertEquals(3, views.length())
        assertEquals(8, views.getJSONObject(2).getInt("byteStride"))
        assertEquals(28, views.getJSONObject(2).getInt("byteOffset"))
        assertEquals(52, json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
        val header = 20 + result.getInt(12)
        assertEquals(52, result.getInt(header))
        val data = result.duplicate().order(ByteOrder.LITTLE_ENDIAN).apply { position(header + 8) }
        assertArrayEquals(bin, ByteArray(28).also { data.get(it) })
        repeat(3) { vertex ->
            val at = 8 + vertex * 6
            assertArrayEquals(bin.copyOfRange(at, at + 6), ByteArray(6).also { data.get(it) })
            assertEquals(0, data.short.toInt())
        }
        assertEquals(4, data.int)
        assertEquals(0x12345678, data.int)
        assertEquals(42, data.int)
        GltfLimits.check(result, 0)
        assertSame(result, GltfMaterialCompatibility.prepare(result))
    }

    @Test
    fun converted_colours_generated_frames_and_indices_do_not_need_padding() {
        val source = text("""{"accessors":[
            {"componentType":5121,"type":"VEC3","count":3},
            {"componentType":5123,"type":"VEC3","count":3},
            {"componentType":5122,"type":"VEC3","count":3},
            {"componentType":5123,"type":"SCALAR","count":3}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"indices":3,"attributes":{"POSITION":1,"NORMAL":2,"COLOR_0":0},
            "targets":[{"POSITION":2}]}]}]}""")
        assertSame(source, GltfMaterialCompatibility.prepare(source))
    }

    @Test
    fun only_an_implicit_zero_attribute_can_be_widened_without_its_bytes() {
        fun source(extra: String = "") = text("""{
            "accessors":[{"componentType":5121,"normalized":true,"type":"VEC2","count":3$extra}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"TEXCOORD_0":0}}]}]}""")
        val uv = preparedJson(source()).getJSONArray("accessors").getJSONObject(0)
        assertEquals(5126, uv.getInt("componentType"))
        assertFalse(uv.has("normalized"))
        assertThrows(GltfLimitException::class.java) {
            GltfMaterialCompatibility.prepare(source(""","sparse":{"count":1}"""))
        }
    }

    @Test
    fun appending_to_the_bin_cannot_hide_a_truncated_sibling_view() {
        val source = glb("""{"buffers":[{"byteLength":20}],
            "bufferViews":[{"buffer":0,"byteLength":18},{"buffer":0,"byteOffset":20,"byteLength":4}],
            "accessors":[{"componentType":5122,"type":"VEC3","count":3,"bufferView":0}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}""", ByteArray(20))
        val error = assertThrows(GltfLimitException::class.java) {
            GltfMaterialCompatibility.prepare(source)
        }
        assertTrue(error.message!!, "buffer view 1" in error.message!!)
    }

    @Test
    fun external_or_truncated_data_is_refused_instead_of_changing_only_the_stride() {
        val json = """{"buffers":[{"byteLength":18}],
            "bufferViews":[{"buffer":0,"byteLength":18,"byteStride":6}],
            "accessors":[{"componentType":5122,"type":"VEC3","count":3,"bufferView":0}],
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}"""
        val external = text(json.replace("""{"byteLength":18}""", """{"byteLength":18,"uri":"mesh.bin"}"""))
        for (source in listOf(external, glb(json, ByteArray(16)))) {
            val error = assertThrows(GltfLimitException::class.java) {
                GltfMaterialCompatibility.prepare(source)
            }
            assertTrue(error.message!!, "vertex accessor 0" in error.message!!)
        }
    }

    private fun text(json: String) = ByteBuffer.wrap(json.toByteArray())

    private fun preparedJson(source: ByteBuffer): JSONObject {
        val prepared = GltfMaterialCompatibility.prepare(source) as ByteBuffer
        return JSONObject(GltfBufferUris.jsonText(prepared.order(ByteOrder.LITTLE_ENDIAN))!!)
    }

    /** A non-zero buffer position and an extra chunk after BIN. */
    private fun glb(json: String, bin: ByteArray): ByteBuffer {
        val chunk = json.padEnd((json.length + 3) and -4).toByteArray()
        val size = 20 + chunk.size + 8 + bin.size + 12
        return ByteBuffer.allocate(4 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0)
            putInt(0x46546C67)
            putInt(2)
            putInt(size)
            putInt(chunk.size)
            putInt(0x4E4F534A)
            put(chunk)
            putInt(bin.size)
            putInt(0x004E4942)
            put(bin)
            putInt(4)
            putInt(0x12345678)
            putInt(42)
            position(4)
        }
    }
}
