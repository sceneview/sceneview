package io.github.sceneview.compose

import java.io.File
import java.net.URLClassLoader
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
        // Nothing else moved: the name with escaped quotes is intact.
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
            inlineExternalResources(gltf) { throw IllegalArgumentException("Classpath asset not found: $it") }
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

        assertSame(gltf, inlineExternalResources(gltf) { error("nothing to read, asked for '$it'") })
    }

    @Test
    fun aGlbAssetIsReturnedAsIs() {
        // "glTF" magic, then a body that happens to contain a relative "uri".
        val glb = "glTF".encodeToByteArray() + byteArrayOf(2, 0, 0, 0) +
            """{"buffers":[{"uri":"never-read.bin"}]}""".encodeToByteArray()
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
