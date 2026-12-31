package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.render.RenderTestHarness
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * On-device proof for #2305: a GLB whose textures are WebP-encoded loads **with** its textures.
 *
 * The JVM suite ([WebPTextureTranscoderTest]) covers the container surgery with a fake codec. What
 * only a device can show is the other half of the fix — that Android's [BitmapFactory] really
 * decodes the `EXT_texture_webp` payload, that the PNG it re-encodes is a genuine image, and that
 * Filament's `gltfio` then consumes the rewritten GLB and resolves every texture instead of
 * logging `Missing texture provider for image/webp`.
 *
 * `webp_quad.glb` is a 2.6 KB textured quad using `EXT_texture_webp` (declared in
 * `extensionsRequired`), validated with `gltf-transform validate`.
 */
@RunWith(AndroidJUnit4::class)
class WebPTextureLoadTest {

    companion object {
        private const val MISSING_PROVIDER = "Missing texture provider"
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

    private fun fixture(): ByteBuffer = context.assets.open("webp_quad.glb").use { input ->
        val bytes = input.readBytes()
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
            put(bytes)
            rewind()
        }
    }

    @Test
    fun bitmapFactory_decodes_the_embedded_webp_and_the_png_it_produces_is_a_real_image() {
        val glb = fixture()
        val (sourceJson, sourceBin) = parseGlb(glb)
        val webPView = sourceJson.getJSONArray("bufferViews").getJSONObject(
            sourceJson.getJSONArray("images").getJSONObject(0).getInt("bufferView")
        )
        val webP = sourceBin.copyOfRange(
            webPView.getInt("byteOffset"),
            webPView.getInt("byteOffset") + webPView.getInt("byteLength")
        )
        val decoded = BitmapFactory.decodeByteArray(webP, 0, webP.size)
        assertNotNull("BitmapFactory must decode the WebP texture", decoded)

        val png = transcode(webP)
        val reDecoded = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertNotNull("the produced PNG must decode back", reDecoded)
        assertEquals(decoded!!.width, reDecoded!!.width)
        assertEquals(decoded.height, reDecoded.height)

        // Positive cue: the PNG carries the actual texture, not a blank placeholder that would
        // still "decode" fine — the source texture has more than one colour, and so must the copy.
        val colors = buildSet {
            for (y in 0 until reDecoded.height step 4) {
                for (x in 0 until reDecoded.width step 4) add(reDecoded.getPixel(x, y))
            }
        }
        assertTrue("the transcoded texture must not be flat (got ${colors.size} colours)", colors.size > 1)
    }

    @Test
    fun filament_loads_every_texture_of_the_transcoded_model() {
        lateinit var modelLoader: ModelLoader
        harness.runOnMain { modelLoader = ModelLoader(harness.engine, context) }
        try {
            val skippedBefore = logcatCount(MISSING_PROVIDER)
            var model: io.github.sceneview.model.Model? = null
            val requested = mutableListOf<String>()
            var queued = false
            harness.runOnMain {
                model = modelLoader.createModel(fixture(), releaseSourceData = false) { uri ->
                    requested += uri
                    null
                }
                queued = modelLoader.isLoading
            }
            assertTrue("internal image sent to app resolver: $requested", requested.isEmpty())
            assertTrue("gltfio never queued the texture", queued)
            val loaded = requireNotNull(model)

            // The PNG really decodes, which takes a few frames: pump them like the render loop.
            var progress = 0f
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (progress < 1f && SystemClock.uptimeMillis() < deadline) {
                harness.runOnMain {
                    modelLoader.updateLoad()
                    progress = modelLoader.progress
                }
                if (progress < 1f) SystemClock.sleep(20)
            }
            assertEquals(1.0f, progress, 0.0001f)
            // A texture gltfio has no provider for is skipped and still counts as done, so the
            // progress alone cannot tell: the decoder must not have been missing. On an untranscoded
            // asset (`image/webp`), or a mimeType written `image\/png`, it is.
            SystemClock.sleep(300) // logcat lags the native log
            assertEquals("a texture was skipped", skippedBefore, logcatCount(MISSING_PROVIDER))
            harness.runOnMain {
                assertTrue("the model must expose renderable entities", loaded.entities.isNotEmpty())
            }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun the_buffer_handed_to_filament_no_longer_mentions_webp() {
        val (json, _) = WebPTextureTranscoder.PlatformTranscoder().use {
            parseGlb(WebPTextureTranscoder.transcodeModel(fixture(), it).buffer)
        }

        assertFalse(json.toString().contains("webp", ignoreCase = true))
        assertEquals("image/png", json.getJSONArray("images").getJSONObject(0).getString("mimeType"))
        assertEquals(0, json.getJSONArray("textures").getJSONObject(0).getInt("source"))
    }

    private fun transcode(webP: ByteArray): ByteArray =
        WebPTextureTranscoder.PlatformTranscoder().use { transcoder ->
            val png = requireNotNull(transcoder.webPToPng(webP))
            ByteArray(png.remaining()).also { png.get(it) }
        }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun odd_width_straight_rgba_matches_android_png_for_lossless_and_lossy_webp() {
        for (format in listOf(Bitmap.CompressFormat.WEBP_LOSSY, Bitmap.CompressFormat.WEBP_LOSSLESS)) {
            compareWithAndroidPng(format, alpha = false, wide = false)
            compareWithAndroidPng(format, alpha = true, wide = false)
            compareWithAndroidPng(format, alpha = true, wide = true)
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun compareWithAndroidPng(format: Bitmap.CompressFormat, alpha: Boolean, wide: Boolean) {
        val width = 113
        val height = 151
        val space = ColorSpace.get(if (wide) ColorSpace.Named.DISPLAY_P3 else ColorSpace.Named.SRGB)
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, alpha, space)
        val alphas = intArrayOf(0, 1, 2, 7, 29, 128, 177, 253, 255)
        val pixels = ByteBuffer.allocate(width * height * 4)
        repeat(width * height) { i ->
            pixels.put((i * 13).toByte()).put((i * 73).toByte()).put((i * 103).toByte())
            pixels.put((if (alpha) alphas[i % alphas.size] else 255).toByte())
        }
        pixels.flip()
        source.setPremultiplied(false)
        source.copyPixelsFromBuffer(pixels)
        val webP = try {
            source.encoded(format)
        } finally {
            source.recycle()
        }
        if (wide) assertTrue("missing ICC profile", String(webP, Charsets.ISO_8859_1).contains("ICCP"))

        // Independent reference, including the old default config and color space.
        val decoded = webP.decodeStraight()
        val old = try {
            decoded.encoded(Bitmap.CompressFormat.PNG)
        } finally {
            decoded.recycle()
        }
        val png = transcode(webP)
        if (!wide) assertEquals("expected stored PNG", StoredPng.size(width, height), png.size)
        val expected = old.decodeStraight()
        val actual = png.decodeStraight()
        try {
            assertEquals(Bitmap.Config.ARGB_8888, actual.config)
            assertFalse(actual.isPremultiplied)
            assertEquals(width, actual.width)
            assertEquals(height, actual.height)
            assertEquals(expected.colorSpace, actual.colorSpace)
            val reference = expected.rgba()
            if (alpha) assertTrue("low alpha missing", (3 until reference.size step 4).any { reference[it] == 1.toByte() })
            assertArrayEquals("$format alpha=$alpha wide=$wide", reference, actual.rgba())
        } finally {
            expected.recycle()
            actual.recycle()
        }
    }

    private fun Bitmap.encoded(format: Bitmap.CompressFormat): ByteArray =
        ByteArrayOutputStream().also { check(compress(format, 100, it)) }.toByteArray()

    private fun ByteArray.decodeStraight(): Bitmap = requireNotNull(
        BitmapFactory.decodeByteArray(this, 0, size, BitmapFactory.Options().apply { inPremultiplied = false })
    )

    private fun Bitmap.rgba(): ByteArray =
        ByteBuffer.allocate(byteCount).also { copyPixelsToBuffer(it) }.array()

    private fun logcatCount(marker: String): Int =
        ProcessBuilder("logcat", "-d", "--pid=${android.os.Process.myPid()}").redirectErrorStream(true).start()
            .inputStream.bufferedReader().useLines { lines -> lines.count { marker in it } }

    private fun parseGlb(buffer: ByteBuffer): Pair<JSONObject, ByteArray> {
        val glb = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        var offset = glb.position() + 12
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
        return requireNotNull(json) to bin
    }
}
