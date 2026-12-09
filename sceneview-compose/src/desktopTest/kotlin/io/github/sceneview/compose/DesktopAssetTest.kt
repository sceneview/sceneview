package io.github.sceneview.compose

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
             "buffers":[{"uri":"mesh.bin","extras":{"uri":"catalog/buffer"}}],
             "extensions":{"VENDOR_catalog":{"buffers":[{"uri":"catalog/mesh"}]}}}
        """.trimIndent()
        val prepared = prepareDesktopModel(gltf.encodeToByteArray()) { path ->
            assertEquals("mesh.bin", path)
            byteArrayOf(0)
        }
        assertEquals(gltf.replace("mesh.bin", "data:application/octet-stream;base64,AA=="), prepared.decodeToString())
    }

    @Test
    fun anEmbeddedImageKeepsItsMimeType() {
        val png = resource("models/multifile/textures/checker.png")
        val gltf = """
            {"images":[{"uri":"checker%2Epng"},{"uri":"declared","mimeType":"IMAGE/JPEG"},
                       {"uri":"signature"},{"uri":"misnamed.webp","mimeType":"image/bad\"name"},
                       {"uri":"unknown.JPG","mimeType":"image/"}]}
        """.trimIndent().encodeToByteArray()
        val names = mutableListOf<String>()
        val images = embedded(prepareDesktopModel(gltf) {
            names += it
            if (it == "unknown.JPG") byteArrayOf(0) else png
        })
        assertEquals(listOf("checker.png", "declared", "signature", "misnamed.webp", "unknown.JPG"), names)
        assertEquals(listOf("image/png", "image/jpeg", "image/png", "image/png", "image/jpeg"), images.map { it.first })
        assertContentEquals(png, images[3].second)
    }

    @Test
    fun aQuotedMimeParameterStaysOutOfTheDataUri() {
        val gltf = """{"images":[{"uri":"pixel.jpg","mimeType":"image/png; profile=\"sRGB\""}]}"""
        val prepared = prepareDesktopModel(gltf.encodeToByteArray()) { byteArrayOf(0) }
        assertEquals(gltf.replace("pixel.jpg", "data:image/png;base64,AA=="), prepared.decodeToString())
    }

    @Test
    fun aHashInAMediaTypeIsEscapedInTheDataUri() {
        val gltf = """{"images":[{"uri":"pixel","mimeType":"image/x#test"}]}"""
        val prepared = prepareDesktopModel(gltf.encodeToByteArray()) { byteArrayOf(0) }
        assertEquals(gltf.replace("\"pixel\"", "\"data:image/x%23test;base64,AA==\""), prepared.decodeToString())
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
        assertTrue("\"name\": \"a \\\"quoted\\\" triangle\"" in json)
        assertTrue("\"byteLength\": 68" in json)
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
    fun aBundledGlbIsPassedThrough() {
        val glb = glb("""{"buffers":[{"byteLength":4}],"images":[{"uri":"external.png"}]}""", byteArrayOf(0, 1, 2, 3))
        assertSame(glb, prepareDesktopModel(glb) { error("Unexpected lookup for $it") })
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
