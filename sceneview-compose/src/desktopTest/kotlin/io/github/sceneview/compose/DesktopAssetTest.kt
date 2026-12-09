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
            {"images":[{"uri":"checker%2Epng"},{"uri":"declared","mimeType":"image/png"},
                       {"uri":"signature"},{"mimeType":"image/png","uri":"misnamed.jpg"}]}
        """.trimIndent().encodeToByteArray()
        val names = mutableListOf<String>()
        val images = embedded(prepareDesktopModel(gltf) {
            names += it
            png
        })
        assertEquals(listOf("checker.png", "declared", "signature", "misnamed.jpg"), names)
        assertEquals(List(4) { "image/png" }, images.map { it.first })
        images.forEach { assertContentEquals(png, it.second) }
    }

    @Test
    fun aWebpTextureRequiresASupportedSourceOnDesktop() {
        val gltf = """
            {"asset":{"version":"2.0"},"extensionsUsed":["EXT_texture_webp"],
             "textures":[{"extensions":{"EXT_texture_webp":{"source":0}}}],
             "images":[{"uri":"checker.webp"}]}
        """.trimIndent()
        val error = assertFailsWith<IllegalArgumentException> {
            prepareDesktopModel(gltf.encodeToByteArray()) { byteArrayOf() }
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
        val jar = File.createTempFile("sceneview-compose-assets", ".jar")
        try {
            JarOutputStream(jar.outputStream()).use { out ->
                mapOf(
                    "models/chair/chair.gltf" to gltf.encodeToByteArray(),
                    "models/chair/chair.bin" to bin,
                    "models/textures/base color.png" to texture,
                ).forEach { (name, bytes) ->
                    out.putNextEntry(JarEntry(name))
                    out.write(bytes)
                    out.closeEntry()
                }
            }
            URLClassLoader(arrayOf(jar.toURI().toURL()), null).use { jarLoader ->
                val (image, buffer) = embedded(loadDesktopAsset("models/chair/chair.gltf", jarLoader))
                assertEquals("image/png", image.first)
                assertContentEquals(texture, image.second)
                assertContentEquals(bin, buffer.second)
            }
        } finally {
            jar.delete()
        }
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
    fun aGlbAssetIsReturnedAsIs() {
        val glb = glb("""{"buffers":[{"uri":"never-read.bin"}]}""", byteArrayOf(0, 1, 2, 3))
        val jar = File.createTempFile("sceneview-compose-glb", ".jar")
        try {
            JarOutputStream(jar.outputStream()).use { out ->
                out.putNextEntry(JarEntry("model.glb"))
                out.write(glb)
                out.closeEntry()
            }
            URLClassLoader(arrayOf(jar.toURI().toURL()), null).use { jarLoader ->
                assertContentEquals(glb, loadDesktopAsset("model.glb", jarLoader))
            }
        } finally {
            jar.delete()
        }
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
            val jar = File.createTempFile("sceneview-compose-escape", ".jar")
            try {
                JarOutputStream(jar.outputStream()).use { out ->
                    out.putNextEntry(JarEntry("model.gltf"))
                    out.write("""{"buffers":[{"uri":"../outside.bin"}]}""".encodeToByteArray())
                    out.closeEntry()
                }
                URLClassLoader(arrayOf(jar.toURI().toURL()), null).use { loadDesktopAsset("model.gltf", it) }
            } finally {
                jar.delete()
            }
        }
    }
}
