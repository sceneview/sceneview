package io.github.sceneview.loaders

import android.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Contract of the `EXT_texture_webp` → PNG rewrite that makes WebP-textured glTF assets load on
 * Filament's Android build, which ships no `image/webp` texture provider (#2305).
 *
 * The rewrite itself is pure buffer/JSON surgery, so it is fully testable on the JVM with a fake
 * [WebPTextureTranscoder.ImageTranscoder] — the real [android.graphics.BitmapFactory] decode is
 * verified on device instead.
 */
@RunWith(RobolectricTestRunner::class)
class WebPTextureTranscoderTest {

    private val webPBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46) // "RIFF"
    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private var decodeCount = 0
    private val fakeTranscoder = WebPTextureTranscoder.ImageTranscoder {
        decodeCount++
        ByteBuffer.allocateDirect(pngBytes.size).put(pngBytes).apply { flip() }
    }
    private val failingTranscoder = WebPTextureTranscoder.ImageTranscoder { null }

    @Test
    fun `glb with embedded webp textures is rewritten to png`() {
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "extensionsRequired": ["EXT_texture_webp"],
              "buffers": [{"byteLength": 8}],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 4}],
              "images": [{"mimeType": "image/webp", "bufferView": 0}],
              "textures": [{"sampler": 0, "extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
            """.trimIndent()
        )
        val bin = webPBytes + byteArrayOf(0, 0, 0, 0)

        val source = glb(json, bin)
        val original = source.array().copyOf()
        val result = WebPTextureTranscoder.transcodeModel(source.asReadOnlyBuffer(), fakeTranscoder)

        assertArrayEquals(original, source.array())
        val (rewritten, newBin) = parseGlb(result.buffer)
        assertEquals(1, decodeCount)
        assertFalse(rewritten.toString().contains("image/webp"))
        assertFalse(rewritten.toString().contains("EXT_texture_webp"))
        assertNull(rewritten.optJSONArray("extensionsRequired"))

        val image = rewritten.getJSONArray("images").getJSONObject(0)
        assertEquals("image/png", image.getString("mimeType"))
        assertFalse(image.has("bufferView"))
        assertEquals(1, rewritten.getJSONArray("bufferViews").length())
        assertArrayEquals(bin, newBin)
        assertEmbeddedPng(result, image)

        // The texture now points at the image directly and the BIN is unchanged.
        val texture = rewritten.getJSONArray("textures").getJSONObject(0)
        assertEquals(0, texture.getInt("source"))
        assertFalse(texture.has("extensions"))
        assertEquals(newBin.size, rewritten.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
    }

    @Test
    fun `an image declaring no mimeType is still transcoded through its extension`() {
        // Neither `image/webp` nor an unescaped slash appears anywhere here: the WebP-ness of the
        // asset is carried only by the extension name, which the pre-parse gate must still catch.
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "buffers": [{"byteLength": 4}],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 4}],
              "images": [{"bufferView": 0}],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
            """.trimIndent()
        )
        val (rewritten, _) = parseGlb(transcode(glb(json, webPBytes)))

        assertEquals(1, decodeCount)
        assertEquals(0, rewritten.getJSONArray("textures").getJSONObject(0).getInt("source"))
        assertEquals(
            "image/png",
            rewritten.getJSONArray("images").getJSONObject(0).getString("mimeType")
        )
    }

    @Test
    fun `glb without webp textures is returned untouched`() {
        val json = JSONObject(
            """
            {
              "buffers": [{"byteLength": 4}],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 4}],
              "images": [{"mimeType": "image/png", "bufferView": 0}],
              "textures": [{"source": 0}]
            }
            """.trimIndent()
        )
        val source = glb(json, pngBytes.copyOfRange(0, 4))

        assertSame(source, transcode(source))
        assertEquals(0, decodeCount)
    }

    @Test
    fun `a texture keeping a png fallback drops the extension without decoding`() {
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "buffers": [{"byteLength": 8}],
              "bufferViews": [
                {"buffer": 0, "byteOffset": 0, "byteLength": 4},
                {"buffer": 0, "byteOffset": 4, "byteLength": 4}
              ],
              "images": [
                {"mimeType": "image/png", "bufferView": 0},
                {"mimeType": "image/webp", "bufferView": 1}
              ],
              "textures": [{"source": 0, "extensions": {"EXT_texture_webp": {"source": 1}}}]
            }
            """.trimIndent()
        )
        val result = transcode(glb(json, pngBytes))

        val (rewritten, _) = parseGlb(result)
        // Image 1 is still transcoded (it is declared image/webp) but the texture keeps its
        // original PNG source rather than being repointed.
        assertEquals(1, decodeCount)
        val texture = rewritten.getJSONArray("textures").getJSONObject(0)
        assertEquals(0, texture.getInt("source"))
        assertFalse(texture.has("extensions"))
    }

    @Test
    fun `an undecodable webp texture is reported instead of silently untextured`() {
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "extensionsRequired": ["EXT_texture_webp"],
              "images": [
                {"mimeType": "image/webp", "bufferView": 1},
                {"mimeType": "image/webp", "bufferView": 0}
              ],
              "buffers": [{"byteLength": 4}],
              "bufferViews": [
                {"buffer": 0, "byteOffset": 0, "byteLength": 4},
                {"buffer": 0, "byteOffset": 0, "byteLength": 64}
              ],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
            """.trimIndent()
        )
        var reported = -1
        val result = transcode(glb(json, webPBytes)) { reported = it }

        // The first image's view runs past the BIN chunk, so it cannot be read; the second can.
        assertEquals(1, reported)
        val (rewritten, _) = parseGlb(result)
        // The extension declaration must survive while an image still needs it.
        assertTrue(rewritten.getJSONArray("extensionsRequired").getString(0) == "EXT_texture_webp")
        assertEquals("image/webp", rewritten.getJSONArray("images").getJSONObject(0).getString("mimeType"))
        assertEquals("image/png", rewritten.getJSONArray("images").getJSONObject(1).getString("mimeType"))
    }

    @Test
    fun `nothing decodable means the payload is passed through, but still reported`() {
        val webPDataUri = "data:image/webp;base64," + Base64.encodeToString(webPBytes, Base64.NO_WRAP)
        val json = JSONObject(
            """
            {
              "images": [{"mimeType": "image/webp", "uri": "$webPDataUri"}],
              "textures": [{"source": 0}]
            }
            """.trimIndent()
        )
        var reported = -1
        val source = glb(json, ByteArray(0))
        val result = transcode(source, failingTranscoder) { reported = it }

        assertSame(source, result)
        assertEquals(1, reported)
    }

    @Test
    fun `an external webp image is declared png, its bytes converted when the resolver reads them`() {
        val json = """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "extensionsRequired": ["EXT_texture_webp"],
              "images": [{"mimeType": "image/webp", "uri": "albedo.webp"}],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
        """.trimIndent()
        var reported = -1

        val result = transcode(ByteBuffer.wrap(json.toByteArray())) {
            reported = it
        }

        val rewritten = JSONObject(String(ByteArray(result.remaining()).also { result.get(it) }))
        assertEquals(0, decodeCount)
        assertEquals(-1, reported)
        val image = rewritten.getJSONArray("images").getJSONObject(0)
        // Same URI, so the resolver still finds the file; gltfio now has a provider for it.
        assertEquals("albedo.webp", image.getString("uri"))
        assertEquals("image/png", image.getString("mimeType"))
        assertEquals(0, rewritten.getJSONArray("textures").getJSONObject(0).getInt("source"))
        assertNull(rewritten.optJSONArray("extensionsRequired"))
        assertNull(rewritten.optJSONArray("extensionsUsed"))
    }

    @Test
    fun `the rewritten JSON writes slashes unescaped, since gltfio reads mimeType verbatim`() {
        val json = """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "images": [{"mimeType": "image/webp", "uri": "tex/albedo.webp", "name": "a\\/b"}],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
        """.trimIndent()

        val result = transcode(ByteBuffer.wrap(json.toByteArray()))
        val text = String(ByteArray(result.remaining()).also { result.get(it) })

        // `image\/png` is a provider gltfio does not have: the texture would be left out.
        assertTrue(text, text.contains("\"image/png\""))
        assertTrue(text, text.contains("\"tex/albedo.webp\""))
        assertFalse(text, text.contains("\\/png"))
        // An escaped backslash before a slash keeps its meaning.
        assertEquals("a\\/b", JSONObject(text).getJSONArray("images").getJSONObject(0).getString("name"))
    }

    @Test
    fun `an external image with no mimeType is recognised as webp by its extension`() {
        // gltfio derives `image/webp` from the URI when no mimeType is declared.
        val json = JSONObject(
            """
            {
              "images": [{"uri": "albedo.WEBP"}, {"uri": "normal.png"}],
              "textures": [{"source": 0}, {"source": 1}]
            }
            """.trimIndent()
        )

        val (rewritten, _) = parseGlb(transcode(glb(json, ByteArray(0))))

        val images = rewritten.getJSONArray("images")
        assertEquals("image/png", images.getJSONObject(0).getString("mimeType"))
        assertFalse(images.getJSONObject(1).has("mimeType"))
    }

    @Test
    fun `a resource holding a webp is converted to png, anything else is returned as-is`() {
        val webP = ByteBuffer.wrap("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1))
        val png = ByteBuffer.wrap(pngBytes + ByteArray(8))
        val short = ByteBuffer.wrap(webPBytes)

        val converted = WebPTextureTranscoder.transcodeResource("a.webp", webP, fakeTranscoder) {}

        assertTrue((converted as ByteBuffer).isDirect)
        assertArrayEquals(pngBytes, ByteArray(converted.remaining()).also { converted.get(it) })
        assertSame(png, WebPTextureTranscoder.transcodeResource("b.png", png, fakeTranscoder) {})
        assertSame(short, WebPTextureTranscoder.transcodeResource("c.webp", short, fakeTranscoder) {})
        assertEquals(1, decodeCount)
    }

    @Test
    fun `a webp resource that cannot be converted is reported by name and passed through`() {
        val webP = ByteBuffer.wrap("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1))
        var reported: String? = null

        val result = WebPTextureTranscoder.transcodeResource("albedo.webp", webP, failingTranscoder) {
            reported = it
        }

        assertSame(webP, result)
        assertEquals("albedo.webp", reported)
    }

    /**
     * A hostile asset's *count* is bounded, not just each image's size: a few KB of JSON can
     * declare thousands of images all pointing at one tiny WebP that inflates to 8192², and the
     * decodes run one after another on the calling thread. Everything past the budget must be
     * reported through the same [WebPTextureTranscoder.transcodeModel] `onUnsupported` path as an
     * undecodable image, never dropped in silence.
     *
     * 256 is the documented `MAX_TRANSCODED_IMAGES`, written out here rather than read from the
     * production constant (which is private) so the oracle cannot move with the code. Twin of
     * `sceneview-web`'s `theNumberOfDecodesIsBoundedAndTheOverflowIsReported` (#3136).
     */
    @Test
    fun `the number of decodes is bounded and the overflow is reported`() {
        val budget = 256
        val declared = budget + 2
        val images = (0 until declared).joinToString(",") {
            """{"mimeType": "image/webp", "bufferView": 0}"""
        }
        val textures = (0 until declared).joinToString(",") {
            """{"extensions": {"EXT_texture_webp": {"source": $it}}}"""
        }
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "buffers": [{"byteLength": 4}],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 4}],
              "images": [$images],
              "textures": [$textures]
            }
            """.trimIndent()
        )

        var reported = -1
        val result = transcode(glb(json, webPBytes)) {
            reported = it
        }

        assertEquals(budget, decodeCount)
        assertEquals(declared - budget, reported)
        // The overflow images keep their WebP mime type, so the extension declaration must stay:
        // a payload that still contains WebP must not claim it no longer uses the extension.
        val rewritten = parseGlb(result).first
        assertEquals(
            "image/webp",
            rewritten.getJSONArray("images").getJSONObject(declared - 1).getString("mimeType")
        )
        assertEquals(
            "EXT_texture_webp",
            rewritten.getJSONArray("extensionsUsed").getString(0)
        )
    }

    @Test
    fun `gltf data URIs become private PNG resources without base64 expansion`() {
        val webPDataUri = "data:image/webp;base64," + Base64.encodeToString(webPBytes, Base64.NO_WRAP)
        val json = """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "images": [{"mimeType": "image/webp", "uri": "$webPDataUri"}],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
        """.trimIndent()

        val result = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), fakeTranscoder)
        val rewritten = JSONObject(String(ByteArray(result.buffer.remaining()).also { result.buffer.get(it) }))
        assertEmbeddedPng(result, rewritten.getJSONArray("images").getJSONObject(0))
        assertEquals(0, rewritten.getJSONArray("textures").getJSONObject(0).getInt("source"))
        assertNull(rewritten.optJSONArray("extensionsUsed"))
    }

    @Test
    fun `a glb with no binary buffer needs no new buffer or view`() {
        // Everything lives in `data:` URIs here, so appending a `buffer: 0` view would describe
        // bytes no BIN chunk holds — a glTF Filament would then reject outright.
        val webPDataUri = "data:image/webp;base64," + Base64.encodeToString(webPBytes, Base64.NO_WRAP)
        val json = JSONObject(
            """
            {
              "extensionsUsed": ["EXT_texture_webp"],
              "images": [{"mimeType": "image/webp", "uri": "$webPDataUri"}],
              "textures": [{"extensions": {"EXT_texture_webp": {"source": 0}}}]
            }
            """.trimIndent()
        )

        val result = WebPTextureTranscoder.transcodeModel(glb(json, ByteArray(0)), fakeTranscoder)
        val (rewritten, bin) = parseGlb(result.buffer)
        assertEquals(1, decodeCount)
        assertEquals(0, bin.size)
        assertNull(rewritten.optJSONArray("bufferViews"))
        assertEmbeddedPng(result, rewritten.getJSONArray("images").getJSONObject(0))
    }

    private fun assertEmbeddedPng(result: WebPTextureTranscoder.Transcoded, image: JSONObject) {
        val uri = image.getString("uri")
        assertFalse(uri.startsWith("data:"))
        assertFalse(image.has("bufferView"))
        assertEquals("image/png", image.getString("mimeType"))
        assertTrue(result.externalWebP.isEmpty())
        val png = result.embedded.getValue(uri)
        assertTrue(png.isDirect)
        assertArrayEquals(pngBytes, ByteArray(png.remaining()).also { png.get(it) })
    }

    @Test
    fun `the GPU size check still sees an embedded image through its private resource`() {
        val json = """{
            "nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{},"material":0}]}],
            "materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],
            "images":[{"uri":"data:image/webp;base64,UklGRg=="}],"textures":[{"source":0}]
        }"""
        val codec = WebPTextureTranscoder.ImageTranscoder {
            val width = 129
            val out = ByteBuffer.allocateDirect(StoredPng.size(width, 1))
            StoredPng.write(out, width, 1) { raw -> raw.put(ByteArray(width * 4)) }
        }
        val result = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), codec)
        val violations = GltfLimits.violations(result.buffer, 128, result.embedded::get)
        assertTrue(violations.single().contains("129x1"))
        assertTrue(GltfLimits.violations(result.buffer, 129, result.embedded::get).isEmpty())
    }

    @Test
    fun `private names avoid image buffer and decoded buffer keys`() {
        val json = """{
            "buffers":[{"uri":"sceneview-embedded-0.png"},{"uri":"sceneview-embedded-%31.png"}],
            "images":[{"uri":"sceneview-embedded-2.png"},
                {"uri":"data:image/webp;base64,UklGRg==","mimeType":"image/webp"},
                {"uri":"data:image/webp;base64,UklGRg==","mimeType":"image/webp"}]
        }"""
        val result = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), fakeTranscoder)
        val again = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), fakeTranscoder)
        val reserved = (0..2).map { "sceneview-embedded-$it.png" }
        assertEquals(4, (result.embedded.keys + again.embedded.keys).size)
        assertTrue(result.embedded.keys.none { it in reserved })
    }

    @Test
    fun `decoded buffer keys stay untouched alongside external and inline images`() {
        val json = """{
            "buffers":[{"uri":"a%2Ewebp","byteLength":4}],
            "images":[{"uri":"a.webp"},{"uri":"b.WEBP"},{"uri":"data:image/webp;base64,UklGRg=="}]
        }"""
        val bytes = ("prefix" + json + "suffix").toByteArray()
        val source = ByteBuffer.wrap(bytes, 6, json.length)
        var reported = 0
        val result = WebPTextureTranscoder.transcodeModel(source, fakeTranscoder) { reported += it }
        assertEquals(6, source.position())
        assertEquals(1, reported)
        assertEquals(setOf("b.WEBP"), result.externalWebP)
        assertEquals(1, result.embedded.size)
        assertEquals(1, decodeCount)
    }

    @Test
    fun `a text gltf slice with no marker passes through without reading outside its limits`() {
        val json = """{"images":[{"uri":"a.png"}]}"""
        val bytes = ("webp" + json + "webp").toByteArray()
        val source = ByteBuffer.wrap(bytes, 4, json.length).asReadOnlyBuffer()
        assertSame(source, transcode(source))
        assertEquals(4, source.position())
        assertEquals(0, decodeCount)
    }

    @Test
    fun `a throwing codec reports one failure and keeps the remaining images`() {
        val json = """{"images":[{"uri":"data:image/webp;base64,UklGRg==","mimeType":"image/webp"},
            {"uri":"data:image/webp;base64,UklGRg==","mimeType":"image/webp"}]}"""
        val codec = WebPTextureTranscoder.ImageTranscoder {
            if (decodeCount++ == 0) error("bad image")
            ByteBuffer.wrap(pngBytes)
        }
        var reported = 0
        val result = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), codec) {
            reported += it
        }
        assertEquals(1, reported)
        assertEquals(1, result.embedded.size)
    }

    @Test
    fun `a chunk length that would overflow the bounds check is passed through`() {
        val hostile = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67)
            putInt(2)
            putInt(20)
            putInt(Int.MAX_VALUE) // chunkLength: an Int sum would wrap negative and pass the guard
            putInt(0x4E4F534A)
            rewind()
        }
        assertSame(hostile, transcode(hostile))
    }

    @Test
    fun `a truncated glb is passed through rather than throwing`() {
        val truncated = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67)
            putInt(2)
            rewind()
        }
        assertSame(truncated, transcode(truncated))
    }

    @Test
    fun `only the external webp images are listed for conversion, never a buffer`() {
        val json = """
            {
              "buffers": [{"uri": "geo.bin", "byteLength": 16}],
              "images": [
                {"mimeType": "image/webp", "uri": "tex\/albedo.webp"},
                {"uri": "normal.png"},
                {"mimeType": "image/webp", "uri": "data:image/webp;base64,UklGRg=="}
              ],
              "textures": [{"source": 0}, {"source": 1}, {"source": 2}]
            }
        """.trimIndent()

        val result = WebPTextureTranscoder.transcodeModel(ByteBuffer.wrap(json.toByteArray()), fakeTranscoder) {}

        // JSON-decoded, as GltfBufferUris.decodedUri gives gltfio's raw `tex\/albedo.webp`.
        assertEquals(setOf("tex/albedo.webp"), result.externalWebP)
        // Only the embedded one was decoded here; the external one waits for its bytes.
        assertEquals(1, decodeCount)
    }

    @Test
    fun `a payload passed through lists nothing to convert`() {
        val json = """{"buffers": [{"uri": "geo.bin"}], "images": [{"uri": "a.png"}]}"""
        val source = ByteBuffer.wrap(json.toByteArray())

        val result = WebPTextureTranscoder.transcodeModel(source, fakeTranscoder) {}

        assertSame(source, result.buffer)
        assertEquals(emptySet<String>(), result.externalWebP)
    }

    /**
     * External images draw on the same 256-image budget as embedded ones: one past it keeps its WebP
     * declaration and is left out of `externalWebP`, so no load ever decodes it, and the overflow
     * is reported once, embedded and external together.
     */
    @Test
    fun `external webp images share the decode budget with embedded ones`() {
        val budget = 256
        val embedded = (0 until budget - 1).joinToString(",") {
            """{"mimeType": "image/webp", "bufferView": 0}"""
        }
        val external = (0 until 3).joinToString(",") { """{"mimeType": "image/webp", "uri": "ext$it.webp"}""" }
        val json = JSONObject(
            """
            {
              "buffers": [{"byteLength": 4}],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 4}],
              "images": [$embedded, $external]
            }
            """.trimIndent()
        )
        val reports = mutableListOf<Int>()

        val result = WebPTextureTranscoder.transcodeModel(glb(json, webPBytes), fakeTranscoder) { reports += it }

        assertEquals(budget - 1, decodeCount)
        assertEquals(setOf("ext0.webp"), result.externalWebP)
        assertEquals(listOf(2), reports)
        val images = parseGlb(result.buffer).first.getJSONArray("images")
        assertEquals("image/png", images.getJSONObject(budget - 1).getString("mimeType"))
        assertEquals("image/webp", images.getJSONObject(budget).getString("mimeType"))
        assertEquals("image/webp", images.getJSONObject(budget + 1).getString("mimeType"))
    }

    private fun transcode(
        buffer: ByteBuffer,
        transcoder: WebPTextureTranscoder.ImageTranscoder = fakeTranscoder,
        onUnsupported: (Int) -> Unit = {},
    ) = WebPTextureTranscoder.transcodeModel(buffer, transcoder, onUnsupported).buffer

    private fun glb(json: JSONObject, bin: ByteArray): ByteBuffer {
        val jsonBytes = json.toString().toByteArray()
        val jsonPadding = (4 - jsonBytes.size % 4) % 4
        val binPadding = (4 - bin.size % 4) % 4
        val total = 12 + 8 + jsonBytes.size + jsonPadding +
                if (bin.isEmpty()) 0 else 8 + bin.size + binPadding
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67)
            putInt(2)
            putInt(total)
            putInt(jsonBytes.size + jsonPadding)
            putInt(0x4E4F534A)
            put(jsonBytes)
            repeat(jsonPadding) { put(' '.code.toByte()) }
            if (bin.isNotEmpty()) {
                putInt(bin.size + binPadding)
                putInt(0x004E4942)
                put(bin)
                repeat(binPadding) { put(0) }
            }
            rewind()
        }
    }

    private fun parseGlb(buffer: ByteBuffer): Pair<JSONObject, ByteArray> {
        val glb = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var json: JSONObject? = null
        var bin = ByteArray(0)
        while (offset + 8 <= glb.limit()) {
            val length = glb.getInt(offset)
            val type = glb.getInt(offset + 4)
            val chunk = ByteArray(length)
            glb.duplicate().apply { position(offset + 8) }.get(chunk)
            when (type) {
                0x4E4F534A -> json = JSONObject(String(chunk).trim())
                0x004E4942 -> bin = chunk
            }
            offset += 8 + length + (4 - length % 4) % 4
        }
        return json!! to bin
    }
}
