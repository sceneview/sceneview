package io.github.sceneview.compose

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLClassLoader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DesktopAssetTest {

    private val loader: ClassLoader = DesktopAssetTest::class.java.classLoader

    private fun resource(path: String): ByteArray =
        loader.getResourceAsStream(path)!!.use { it.readBytes() }

    /** Every `"uri"` of [gltf] that is a base64 data URI, as mime type to decoded bytes. */
    private fun embedded(gltf: ByteArray): List<Pair<String, ByteArray>> =
        Regex("\"uri\"\\s*:\\s*\"data:([^;\"]+);base64,([^\"]*)\"")
            .findAll(gltf.decodeToString())
            .map { it.groupValues[1] to Base64.getDecoder().decode(it.groupValues[2]) }
            .toList()

    @Test
    fun metadataUrisNeverTriggerAClasspathLookup() {
        val gltf = """
            {"asset":{"version":"2.0"},"extras":{"uri":"catalog/item","images":[{"uri":"icon"}]},
             "buffers":[{"uri":"data:application/octet-stream;base64,AA==","extras":{"uri":"catalog/buffer"}}],
             "extensions":{"VENDOR_catalog":{"buffers":[{"uri":"catalog/mesh"}]}}}
        """.trimIndent().encodeToByteArray()
        assertSame(gltf, prepareDesktopModel(gltf) { error("unexpected classpath lookup for '$it'") })
    }

    @Test
    fun anEmbeddedImageKeepsItsMimeType() {
        val png = resource("models/multifile/textures/checker.png")
        val gltf = """
            {"textures":[{"source":3}],
             "images":[{"uri":"checker%2Epng"},{"uri":"declared","mimeType":"image/jpeg"},
                       {"uri":"signature"},{"uri":"misnamed.webp"}]}
        """.trimIndent().encodeToByteArray()
        val names = mutableListOf<String>()
        val images = embedded(prepareDesktopModel(gltf) {
            names += it
            png
        })
        assertEquals(listOf("checker.png", "declared", "signature", "misnamed.webp"), names)
        assertEquals(listOf("image/png", "image/jpeg", "image/png", "image/png"), images.map { it.first })
        images.forEach { assertContentEquals(png, it.second) }
    }

    @Test
    fun aDiscardedImageIsReadOnlyIfAnotherTextureUsesIt() {
        val png = resource("models/multifile/textures/checker.png")
        val gltf = """
            {"extensionsUsed":["EXT_texture_webp"],
             "images":[{"uri":"missing.webp"},{"uri":"fallback.png"},{"uri":"shared.webp"}],
             "textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0}}},
                         {"source":1,"extensions":{"EXT_texture_webp":{"source":2}}},{"source":2}]}
        """.trimIndent().encodeToByteArray()
        val reads = mutableListOf<String>()
        val prepared = prepareDesktopModel(gltf) { path ->
            reads += path
            check(path in listOf("fallback.png", "shared.webp")) { "Unexpected lookup for $path" }
            png
        }
        assertEquals(listOf("fallback.png", "shared.webp"), reads)
        assertEquals(listOf("image/png", "image/png"), embedded(prepared).map { it.first })
        val textures = Json.parseToJsonElement(prepared.decodeToString()).jsonObject.getValue("textures").jsonArray
        assertEquals(listOf(1, 1, 2), textures.map { it.jsonObject.getValue("source").jsonPrimitive.int })
        assertTrue(textures.all { "extensions" !in it.jsonObject })
    }

    @Test
    fun aBasisTextureResolvesOnlyItsKtx2Source() {
        val gltf = """
            {"extensionsUsed":["EXT_texture_webp","KHR_texture_basisu"],
             "extensionsRequired":["EXT_texture_webp"],
             "buffers":[{"uri":"fallback.bin","byteLength":4}],"bufferViews":[{"buffer":0,"byteLength":4}],
             "images":[{"uri":"optional.webp"},{"mimeType":"image/png","bufferView":0},{"uri":"selected.ktx2"}],
             "textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0},"KHR_texture_basisu":{"source":2}}}]}
        """.trimIndent().encodeToByteArray()
        val prepared = prepareDesktopModel(gltf) { path ->
            assertEquals("selected.ktx2", path)
            byteArrayOf(1, 2, 3)
        }
        assertEquals("image/ktx2", embedded(prepared).single().first)
        val json = Json.parseToJsonElement(prepared.decodeToString()).jsonObject
        val required = json.getValue("extensionsRequired").jsonArray.single()
        assertEquals("KHR_texture_basisu", required.jsonPrimitive.content)
        val texture = json.getValue("textures").jsonArray.single().jsonObject
        assertFalse("source" in texture)
        val extensions = texture.getValue("extensions").jsonObject
        assertEquals(setOf("KHR_texture_basisu"), extensions.keys)
        assertEquals(1, extensions.getValue("KHR_texture_basisu").jsonObject.getValue("source").jsonPrimitive.int)
    }

    @Test
    fun aBufferPrivateToTheWebpAlternativeCanBeOmitted() {
        val gltf = """
            {"extensionsUsed":["EXT_texture_webp"],"buffers":[{"uri":"optional.bin"},{"uri":"mesh.bin"}],
             "bufferViews":[{"buffer":0,"byteLength":4},{"buffer":1,"byteLength":4}],
             "accessors":[{"bufferView":1,"extras":{"bufferView":1}}],
             "images":[{"bufferView":0,"mimeType":"image/webp"},{"uri":"checker.png"}],
             "textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0}}}]}
        """.trimIndent().encodeToByteArray()
        val png = resource("models/multifile/textures/checker.png")
        val reads = mutableListOf<String>()
        val prepared = prepareDesktopModel(gltf) { path ->
            reads += path
            when (path) {
                "checker.png" -> png
                "mesh.bin" -> byteArrayOf(1, 2, 3, 4)
                else -> error("Unexpected lookup for $path")
            }
        }
        assertEquals(listOf("checker.png", "mesh.bin"), reads)
        val json = Json.parseToJsonElement(prepared.decodeToString()).jsonObject
        assertEquals(1, json.getValue("buffers").jsonArray.size)
        assertEquals(1, json.getValue("images").jsonArray.size)
        assertEquals(0, json.getValue("textures").jsonArray.single().jsonObject.getValue("source").jsonPrimitive.int)
        assertEquals(0, json.getValue("bufferViews").jsonArray.single().jsonObject.getValue("buffer").jsonPrimitive.int)
        val accessor = json.getValue("accessors").jsonArray.single().jsonObject
        assertEquals(0, accessor.getValue("bufferView").jsonPrimitive.int)
        assertEquals(1, accessor.getValue("extras").jsonObject.getValue("bufferView").jsonPrimitive.int)
    }

    @Test
    fun aSparseAccessorKeepsTheBufferItSharesWithADiscardedImage() {
        val gltf = """
            {"buffers":[{"uri":"shared.bin"}],"bufferViews":[{"buffer":0,"byteLength":4}],
             "accessors":[{"sparse":{"indices":{"bufferView":0}}}],
             "images":[{"bufferView":0,"mimeType":"image/webp"},{"uri":"data:image/png;base64,AA=="}],
             "textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0}}}]}
        """.trimIndent().encodeToByteArray()
        val bin = byteArrayOf(1, 2, 3, 4)
        val prepared = prepareDesktopModel(gltf) { path ->
            assertEquals("shared.bin", path)
            bin
        }
        assertContentEquals(bin, embedded(prepared).single { it.first == "application/octet-stream" }.second)
    }

    @Test
    fun aWebpTextureRequiresASupportedSourceOnDesktop() {
        val gltf = """
            {"asset":{"version":"2.0"},"extensionsUsed":["EXT_texture_webp"],
             "textures":[{"extensions":{"EXT_texture_webp":{"source":0}}}],
             "images":[{"uri":"checker.webp"}]}
        """.trimIndent()
        val error = assertFailsWith<IllegalArgumentException> {
            prepareDesktopModel(gltf.encodeToByteArray()) { error("WebP-only texture was read") }
        }
        assertTrue("WebP" in error.message.orEmpty())
        assertTrue("PNG" in error.message.orEmpty())

        val bin = byteArrayOf(1, 2, 3, 4)
        val directWebp = """{"textures":[{"source":0}],"images":[{"mimeType":"image/webp","bufferView":0}]}"""
        assertFailsWith<IllegalArgumentException> { prepareDesktopModel(glb(directWebp, bin)) }

        val withFallback = """
            {"extensionsUsed":["EXT_texture_webp"],
             "textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0}}}],
             "images":[{"mimeType":"image/webp","bufferView":0},{"mimeType":"image/png","bufferView":1}]}
        """.trimIndent()
        val prepared = prepareDesktopModel(glb(withFallback, bin))
        val header = ByteBuffer.wrap(prepared).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = header.getInt(12)
        assertEquals(prepared.size, header.getInt(8))
        assertEquals(0, jsonLength % 4)
        val json = Json.parseToJsonElement(prepared.decodeToString(20, 20 + jsonLength)).jsonObject
        val texture = json.getValue("textures").jsonArray.single().jsonObject
        assertEquals(1, texture.getValue("source").jsonPrimitive.int)
        assertFalse("extensions" in texture)
        assertFalse("extensionsUsed" in json)
        assertEquals(bin.size, header.getInt(20 + jsonLength))
        assertEquals(0x004e4942, header.getInt(24 + jsonLength))
        assertContentEquals(bin, prepared.copyOfRange(28 + jsonLength, prepared.size))
    }

    @Test
    fun aMultiFileGltfAssetCarriesItsBufferAndItsTexture() {
        val gltf = loadDesktopAsset("models/multifile/triangle.gltf", loader)

        val (image, buffer) = embedded(gltf)
        assertEquals("image/png", image.first)
        assertContentEquals(resource("models/multifile/textures/checker.png"), image.second)
        assertEquals("application/octet-stream", buffer.first)
        assertContentEquals(resource("models/multifile/triangle.bin"), buffer.second)

        val json = gltf.decodeToString()
        assertFalse("triangle.bin" in json, "the external buffer URI is still there")
        assertFalse("textures/checker.png" in json, "the external texture URI is still there")
        val model = Json.parseToJsonElement(json).jsonObject
        val node = model.getValue("nodes").jsonArray.single().jsonObject
        assertEquals("a \"quoted\" triangle", node.getValue("name").jsonPrimitive.content)
        assertEquals(68, model.getValue("buffers").jsonArray.single().jsonObject.getValue("byteLength").jsonPrimitive.int)
    }

    /** The packaged case: `.gltf`, `.bin` and texture are entries of an application JAR. */
    @Test
    fun aMultiFileGltfLoadsFromAJar() {
        val bin = byteArrayOf(0, 1, 2, 3, -1, -2)
        val texture = resource("models/multifile/textures/checker.png")
        val gltf = """
            {"asset":{"version":"2.0"},
             "images":[{"uri":"..\/textures/base%20color.png"}],
             "buffers":[{"byteLength":6,"uri" : "./chair.bin"}]}
        """.trimIndent()
        val prepared = loadFromJar(
            "models/chair/chair.gltf",
            "models/chair/chair.gltf" to gltf.encodeToByteArray(),
            "models/chair/chair.bin" to bin,
            "models/textures/base color.png" to texture,
        )
        val (image, buffer) = embedded(prepared)
        assertEquals("image/png", image.first)
        assertContentEquals(texture, image.second)
        assertContentEquals(bin, buffer.second)
    }

    @Test
    fun aMissingSiblingFailsWithItsPath() {
        val gltf = """{"buffers":[{"uri":"absent.bin"}]}""".encodeToByteArray()
        val error = assertFailsWith<IllegalArgumentException> {
            prepareDesktopModel(gltf) { throw IllegalArgumentException("Classpath asset not found: $it") }
        }
        assertTrue("absent.bin" in error.message.orEmpty())
    }

    @Test
    fun aSelfContainedGltfIsReturnedUntouched() {
        val gltf = """
            {"buffers":[{"uri":"data:application/octet-stream;base64,AAEC"}],
             "images":[{"uri":"https://example.test/a.png"},{"bufferView":0,"mimeType":"image/png"}],
             "nodes":[{"name":"uri"},{"name":"\"uri\": \"not-a-key.bin\""}]}
        """.trimIndent().encodeToByteArray()

        assertSame(gltf, prepareDesktopModel(gltf) { error("nothing to read, asked for '$it'") })
    }

    @Test
    fun aGlbWithOnlyABinChunkNeedsNoRewrite() {
        val glb = glb("""{"buffers":[{"byteLength":4}]}""", byteArrayOf(0, 1, 2, 3))
        assertSame(glb, prepareDesktopModel(glb) { error("Unexpected lookup for $it") })
    }

    @Test
    fun onlyABundledGlbResolvesItsExternalFallback() {
        val png = resource("models/multifile/textures/checker.png")
        val bin = byteArrayOf(0, 1, 2, 3)
        val glb = glb(
            """{"asset":{"version":"2.0"},"buffers":[{"byteLength":4}],
                "extensionsUsed":["EXT_texture_webp"],"textures":[{"source":1,"extensions":{"EXT_texture_webp":{"source":0}}}],
                "images":[{"uri":"optional.webp"},{"uri":"textures/base%20color.png"}]}""",
            bin,
        )
        val bundled = loadFromJar("models/chair.glb", "models/chair.glb" to glb, "models/textures/base color.png" to png)
        val jsonLength = ByteBuffer.wrap(bundled).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val json = bundled.copyOfRange(20, 20 + jsonLength)
        val (mime, data) = embedded(json).single()
        assertEquals("image/png", mime)
        assertContentEquals(png, data)
        assertFalse("EXT_texture_webp" in json.decodeToString())
        assertContentEquals(bin, bundled.copyOfRange(28 + jsonLength, bundled.size))

        // Bytes and Url pass only the model payload, with no sibling resolver.
        val standalone = prepareDesktopModel(glb)
        val length = ByteBuffer.wrap(standalone).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val standaloneJson = Json.parseToJsonElement(standalone.decodeToString(20, 20 + length)).jsonObject
        val fallback = standaloneJson.getValue("images").jsonArray[1].jsonObject
        assertEquals("textures/base%20color.png", fallback.getValue("uri").jsonPrimitive.content)
    }

    private fun glb(json: String, bin: ByteArray): ByteArray {
        val bytes = json.encodeToByteArray()
        val padding = (4 - bytes.size % 4) % 4
        val size = 20 + bytes.size + padding + 8 + bin.size
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("glTF".encodeToByteArray())
            putInt(2)
            putInt(size)
            putInt(bytes.size + padding)
            putInt(0x4e4f534a)
            put(bytes)
            repeat(padding) { put(0x20.toByte()) }
            putInt(bin.size)
            putInt(0x004e4942)
            put(bin)
        }.array()
    }

    @Test
    fun aUriClimbingOutOfTheAssetsIsRefused() {
        assertFailsWith<IllegalArgumentException> {
            loadFromJar("model.gltf", "model.gltf" to """{"buffers":[{"uri":"../outside.bin"}]}""".encodeToByteArray())
        }
    }

    private fun loadFromJar(path: String, vararg entries: Pair<String, ByteArray>): ByteArray {
        val jar = File.createTempFile("sceneview-compose-assets", ".jar")
        try {
            JarOutputStream(jar.outputStream()).use { out ->
                for ((name, bytes) in entries) {
                    out.putNextEntry(JarEntry(name))
                    out.write(bytes)
                    out.closeEntry()
                }
            }
            return URLClassLoader(arrayOf(jar.toURI().toURL()), null).use { loadDesktopAsset(path, it) }
        } finally {
            jar.delete()
        }
    }
}
