package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SharedMemory
import android.util.Base64
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.sceneview.utils.withoutQueryOrFragment
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong

/**
 * Rewrites the WebP-encoded textures of a glTF/GLB payload to PNG before it reaches Filament.
 *
 * Filament's published Android artifacts are built with `FILAMENT_SUPPORTS_WEBP_TEXTURES=OFF`, so
 * `gltfio` registers no `image/webp` texture provider and any asset using
 * [`EXT_texture_webp`](https://github.com/KhronosGroup/glTF/tree/main/extensions/2.0/vendor/EXT_texture_webp)
 * — or a plain `image/webp` image — renders **untextured**, with only
 * `E Filament: Missing texture provider for image/webp` in logcat. There is no Java seam to plug a
 * decoder into `ResourceLoader` either: its three providers are wired in its constructor.
 *
 * Android decodes WebP once, at full size and with straight alpha. On API 27+ [StoredPng]
 * packages those RGBA bytes as a lossless PNG with filter 0 and stored DEFLATE blocks. In
 * Filament 1.77.3 stb can copy both instead of inflating compressed symbols and undoing filters.
 * Keep Android's PNG encoder for other color spaces (including wide-gamut ICC profiles), unusual
 * pixel layouts, older devices, allocation failures and images beyond the per-load byte budget.
 *
 * Embedded BIN views and data URIs become private image URIs backed by [Transcoded.embedded].
 * Only the JSON changes. The BIN is copied once, unchanged, and no PNG goes through the GLB,
 * base64 or the app's resolver. [ModelLoader] supplies these buffers to gltfio on the main thread.
 * External WebP images keep their names and are converted by [transcodeResource] when resolved.
 * Both paths share a [PlatformTranscoder] per load and the [MAX_TRANSCODED_IMAGES] limit.
 * Stored PNG mappings are capped at 33 MiB per load and 66 MiB across concurrent loads.
 * The per-load budget fits two 2048×2048 RGBA textures. The third and subsequent textures
 * of that size use compressed PNGs. Smaller images can still use the remaining bytes.
 * Serial decoding keeps only one bitmap alive per load at a time.
 * Non-WebP models pass through by identity, without parsing JSON or copying the BIN.
 */
internal object WebPTextureTranscoder {

    private val nextImageId = AtomicLong()
    private const val TAG = "SceneView"

    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942 // "BIN\0"
    private const val GLB_HEADER_SIZE = 12
    private const val CHUNK_HEADER_SIZE = 8

    private const val WEBP_MIME = "image/webp"

    /**
     * Cheap pre-parse gate. Deliberately just `webp`: it matches `image/webp`, the `image\/webp`
     * a slash-escaping JSON serializer emits, and `EXT_texture_webp` on an asset whose images
     * declare no `mimeType` at all — a narrower marker silently passes such files through.
     */
    private const val WEBP_MARKER = 0x70626577 // "webp" little-endian
    private const val PNG_MIME = "image/png"
    private const val WEBP_EXTENSION = "EXT_texture_webp"

    /** Decodes a WebP byte array and re-encodes it as PNG, or returns `null` if it cannot. */
    fun interface ImageTranscoder {
        fun webPToPng(webP: ByteArray): ByteBuffer?
    }

    /**
     * Largest texture edge this will decode. A few-KB WebP may declare a canvas up to 16383², which
     * would ask for ~1 GB of ARGB_8888 pixels; 8192 is the texture size GL implementations commonly
     * cap at anyway, so a legitimate model never trips this. An image above it is left untranscoded
     * and reported, exactly like one that fails to decode.
     */
    const val MAX_TEXTURE_EDGE = 8192

    /**
     * Most WebP images this will decode for one payload. Bounds a hostile asset's *count* the way
     * [MAX_TEXTURE_EDGE] bounds its size — the two together cap the work a crafted file can buy
     * with a few KB. Far above any real model (a texture-heavy glTF uses a few dozen images), and
     * anything past it is reported through [onUnsupported] rather than dropped in silence.
     *
     * Twin of `sceneview-web`'s `MAX_TRANSCODED_IMAGES` (#3136). It matters at least as much here:
     * the decodes run one after another on the **calling** thread, which for the `@MainThread`
     * `createModel` entry points is the main one — so an unbounded count is an ANR, not just a
     * busy worker.
     */
    private const val MAX_TRANSCODED_IMAGES = 256

    /**
     * Owned by one load until gltfio has copied the PNGs and dropped its URI cache. Android's
     * allocateDirect can still charge the Java heap. SharedMemory gives us an anonymous mapping
     * instead, closed explicitly even on a refused or cancelled load.
     */
    class PlatformTranscoder(
        private val onStoredForTest: ((StoredPng.Budget) -> Unit)? = null,
    ) : ImageTranscoder, Closeable {
        private val budget = StoredPng.Budget { buffer ->
            if (Build.VERSION.SDK_INT >= 27) SharedMemory.unmap(buffer)
        }

        override fun webPToPng(webP: ByteArray): ByteBuffer? = runCatching {
            val bitmap = decode(webP) ?: return@runCatching null
            try {
                encode(bitmap)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

        fun decode(webP: ByteArray): Bitmap? {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
                // Leave inPreferredColorSpace unset, just like the original PNG path. Forcing
                // sRGB would color-transform a profiled texture before stb sees its samples.
                inPremultiplied = false
            }
            BitmapFactory.decodeByteArray(webP, 0, webP.size, options)
            if (options.outWidth !in 1..MAX_TEXTURE_EDGE || options.outHeight !in 1..MAX_TEXTURE_EDGE) {
                return null
            }
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(webP, 0, webP.size, options)
        }

        fun encode(bitmap: Bitmap): ByteBuffer? {
            if (Build.VERSION.SDK_INT < 27 || bitmap.config != Bitmap.Config.ARGB_8888 ||
                bitmap.isPremultiplied || bitmap.rowBytes != bitmap.width * 4 ||
                bitmap.colorSpace?.isSrgb != true
            ) return compressed(bitmap)

            val size = StoredPng.size(bitmap.width, bitmap.height)
            val before = budget.used
            return budget.encode(size, { stored(bitmap, size) }, { compressed(bitmap) }).also {
                if (budget.used > before) onStoredForTest?.invoke(budget)
            }
        }

        @RequiresApi(27)
        private fun stored(bitmap: Bitmap, size: Int): ByteBuffer {
            // Closing the descriptor leaves the mapping valid until unmap.
            val out = SharedMemory.create(null, size).use { it.mapReadWrite() }
            try {
                return StoredPng.write(out, bitmap.width, bitmap.height, bitmap::copyPixelsToBuffer)
            } catch (failure: Throwable) {
                SharedMemory.unmap(out)
                throw failure
            }
        }

        private fun compressed(bitmap: Bitmap): ByteBuffer? {
            // Copy the stream straight to JNI's buffer, without toByteArray's extra PNG copy.
            val out = object : ByteArrayOutputStream() {
                fun direct() = ByteBuffer.allocateDirect(count).put(buf, 0, count).apply { flip() }
            }
            return if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) && out.size() > 0) {
                out.direct()
            } else null
        }

        fun reset() = budget.reset()

        override fun close() = reset()
    }

    private val logUntranscodable: (Int) -> Unit = { untranscodableCount ->
        Log.e(
            TAG,
            "$untranscodableCount WebP texture(s) of this glTF could not be decoded, so they " +
                    "will render untextured: Filament's Android build ships no image/webp " +
                    "decoder, and these could not be converted at load time. Re-encode the " +
                    "textures to PNG " +
                    "or JPEG, e.g. `npx @gltf-transform/cli optimize model.glb out.glb " +
                    "--texture-compress png`. " +
                    "See https://sceneview.dev/docs/troubleshooting/"
        )
    }

    /**
     * A payload ready for gltfio, and the external images a load must convert as it feeds them.
     *
     * @property externalWebP the `uri` of every external WebP image the payload now declares
     * `image/png` (JSON-decoded, as [GltfBufferUris.decodedUri] gives it): the only resources
     * [transcodeResource] may be applied to. Empty when the payload was passed through.
     */
    class Transcoded(
        val buffer: ByteBuffer,
        val externalWebP: Set<String>,
        val embedded: Map<String, ByteBuffer> = emptyMap(),
    )

    /**
     * Returns [buffer] with every embedded WebP texture re-encoded to PNG, plus the external images
     * still to convert (see [Transcoded]), or [buffer] itself when the payload uses no WebP texture
     * (the overwhelmingly common case) or cannot be rewritten.
     *
     * Never throws: a payload this function fails to understand is passed through untouched, so
     * Filament stays the single authority on whether a glTF is valid.
     *
     * @param onUnsupported called with the number of WebP images that could **not** be transcoded,
     * so the caller can report an actionable message instead of a silently untextured model.
     */
    fun transcodeModel(
        buffer: ByteBuffer,
        transcoder: ImageTranscoder,
        onUnsupported: (count: Int) -> Unit = logUntranscodable
    ): Transcoded = runCatching {
        rewrite(buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN), transcoder, onUnsupported)
    }.getOrElse { throwable ->
        Log.w(TAG, "WebP texture transcoding skipped: ${throwable.javaClass.simpleName}")
        null
    } ?: Transcoded(buffer, emptySet())

    /**
     * Replaces embedded WebP views and data URIs with private resource names, and drops the
     * WebP extension wherever it is no longer needed. Returns `null` if nothing was converted.
     */
    private fun rewrite(
        source: ByteBuffer,
        transcoder: ImageTranscoder,
        onUnsupported: (Int) -> Unit
    ): Transcoded? {
        val isGlb = source.remaining() >= GLB_HEADER_SIZE && source.getInt(source.position()) == GLB_MAGIC
        val chunks = if (isGlb) {
            readGlbChunks(source) ?: return null
        } else {
            GlbChunks(source.position(), source.remaining(), 0, 0)
        }
        // Scan only the JSON range, without allocating a copy even for a text glTF.
        val end = chunks.jsonOffset + chunks.jsonLength
        var at = chunks.jsonOffset
        while (at <= end - 4) {
            if ((source.get(at).toInt() or 0x20) == 'w'.code &&
                (source.getInt(at) or 0x20202020) == WEBP_MARKER
            ) break
            at++
        }
        if (at > end - 4) return null
        val bin = source.duplicate().apply {
            position(chunks.binOffset)
            limit(chunks.binOffset + chunks.binLength)
        }.slice()
        val gltf = JSONObject(String(source.bytes(chunks.jsonOffset, chunks.jsonLength), Charsets.UTF_8))
        val images = gltf.optJSONArray("images") ?: return null
        val textures = gltf.optJSONArray("textures") ?: JSONArray()
        val webPImages = collectWebPImages(images, textures)
        if (webPImages.isEmpty()) return null
        val embedded = mutableMapOf<String, ByteBuffer>()
        // A private key must never shadow a file or a percent-decoded cgltf buffer alias.
        val bufferKeys = mutableSetOf<String>()
        gltf.optJSONArray("buffers")?.let { buffers ->
            for (i in 0 until buffers.length()) {
                val uri = buffers.optJSONObject(i)?.optString("uri") ?: continue
                if (uri.isEmpty() || uri.startsWith("data:")) continue
                bufferKeys += uri
                GltfBufferUris.cgltfKey(uri)?.let { bufferKeys += it }
            }
        }
        val reserved = bufferKeys.toMutableSet()
        for (i in 0 until images.length()) {
            val image = images.optJSONObject(i) ?: continue
            val uri = image.optString("uri")
            if (uri.isNotEmpty() && !uri.startsWith("data:")) reserved += uri
        }
        val converted = mutableSetOf<Int>()
        val externalWebP = mutableSetOf<String>()
        // Everything past the budget is reported, not decoded. Per-image cost is already bounded
        // by MAX_TEXTURE_EDGE, but the image COUNT comes from the file: a few KB of crafted JSON
        // can declare thousands of images all pointing at one tiny WebP that inflates to 8192²,
        // and the decodes run sequentially on the calling thread. Same contract as an oversized
        // image — untranscoded, and named in the logcat error rather than silent. External images
        // draw on the same budget: one past it is not in `externalWebP`, so a load never decodes it.
        webPImages.take(MAX_TRANSCODED_IMAGES).forEach { index ->
            val image = images.optJSONObject(index) ?: return@forEach
            val bytes = if (isGlb) readEmbeddedImage(gltf, bin, image) else readDataUri(image)
            if (bytes == null && image.isExternal()) {
                // Its bytes come later, through the resolver: declared PNG here so gltfio picks a
                // provider for it, converted by transcodeResource before Filament reads them.
                val uri = image.optString("uri")
                // cgltf may also read this key as geometry. Never replace or unmap a buffer.
                if (uri in bufferKeys) return@forEach
                externalWebP += uri
            } else {
                val png = bytes?.let { runCatching { transcoder.webPToPng(it) }.getOrNull() }
                    ?: return@forEach
                var key: String
                do {
                    key = "sceneview-embedded-${nextImageId.getAndIncrement()}.png"
                } while (key in reserved)
                embedded[key] = png
                image.remove("bufferView")
                image.put("uri", key)
            }
            image.put("mimeType", PNG_MIME)
            converted += index
        }

        repointTextures(textures, converted)

        val untranscodable = webPImages.size - converted.size
        if (untranscodable > 0) {
            onUnsupported(untranscodable)
        } else {
            removeExtensionDeclaration(gltf, "extensionsUsed")
            removeExtensionDeclaration(gltf, "extensionsRequired")
        }
        if (converted.isEmpty()) return null

        val text = gltf.toGltfJson().toByteArray(Charsets.UTF_8)
        return Transcoded(if (isGlb) buildGlb(text, bin) else ByteBuffer.wrap(text), externalWebP, embedded)
    }

    private fun ByteBuffer.bytes(from: Int, length: Int): ByteArray =
        ByteArray(length).also { duplicate().apply { position(from) }.get(it) }

    /** Ranges only, so a non-WebP model needs no payload copy. */
    private class GlbChunks(val jsonOffset: Int, val jsonLength: Int, val binOffset: Int, val binLength: Int)

    /** Locates a GLB's JSON and BIN chunks, or returns `null` if its chunk table is not sane. */
    private fun readGlbChunks(source: ByteBuffer): GlbChunks? {
        val start = source.position()
        var offset = start + GLB_HEADER_SIZE
        var jsonOffset = -1
        var jsonLength = 0
        var binOffset = 0
        var binLength = 0
        while (offset + CHUNK_HEADER_SIZE <= start + source.remaining()) {
            val chunkLength = source.getInt(offset)
            val chunkType = source.getInt(offset + 4)
            val chunkStart = offset + CHUNK_HEADER_SIZE
            // Long arithmetic on purpose: a crafted chunkLength near Int.MAX_VALUE would overflow
            // an Int sum back to a negative value, sail past this guard and reach ByteArray().
            if (chunkLength < 0 ||
                chunkStart.toLong() + chunkLength > start.toLong() + source.remaining()
            ) {
                return null
            }
            when (chunkType) {
                CHUNK_JSON -> {
                    jsonOffset = chunkStart
                    jsonLength = chunkLength
                }
                // Only its bounds: the bytes are copied later, and only for a WebP-bearing model.
                CHUNK_BIN -> {
                    binOffset = chunkStart
                    binLength = chunkLength
                }
            }
            offset = chunkStart + chunkLength + (4 - chunkLength % 4) % 4
        }
        return if (jsonOffset < 0) null else GlbChunks(jsonOffset, jsonLength, binOffset, binLength)
    }

    /** The bytes of an image embedded in the BIN chunk or in a `data:` URI, if it is either. */
    private fun readEmbeddedImage(gltf: JSONObject, bin: ByteBuffer, image: JSONObject): ByteArray? =
        image.optInt("bufferView", -1)
            .takeIf { it >= 0 }
            ?.let { gltf.optJSONArray("bufferViews")?.optJSONObject(it) }
            ?.takeIf { it.optInt("buffer", 0) == 0 }
            ?.let { view ->
                val byteOffset = view.optInt("byteOffset", 0)
                val byteLength = view.optInt("byteLength", 0)
                if (byteOffset < 0 || byteLength < 0 ||
                    byteOffset.toLong() + byteLength > bin.remaining()
                ) {
                    null
                } else {
                    bin.bytes(byteOffset, byteLength)
                }
            }
            ?: readDataUri(image)

    /**
     * [data] converted to PNG when it holds a WebP image (sniffed from its `RIFF....WEBP` header),
     * otherwise [data] itself: the second half of the external-image path described on this
     * object. A load calls it only on a URI of [Transcoded.externalWebP]: never on a buffer, whose
     * bytes may well start with a WebP header of their own (a `bufferView` holding one).
     *
     * A WebP that cannot be converted is reported through [onFailure] and returned as-is: gltfio
     * then fails to decode it, logs it and leaves the material without that texture.
     */
    fun transcodeResource(
        uri: String,
        data: Buffer,
        transcoder: ImageTranscoder,
        onFailure: (uri: String) -> Unit = { failed ->
            Log.e(
                TAG,
                "The WebP texture ${failed.withoutQueryOrFragment()} could not be decoded. " +
                        "Filament's Android build ships no image/webp decoder. Re-encode it to " +
                        "PNG or JPEG. See https://sceneview.dev/docs/troubleshooting/"
            )
        }
    ): Buffer {
        val bytes = (data as? ByteBuffer)?.duplicate() ?: return data
        if (bytes.remaining() < 12 || !isWebP(bytes)) return data
        return runCatching {
            val webP = ByteArray(bytes.remaining()).also { bytes.get(it) }
            transcoder.webPToPng(webP)
        }.getOrNull() ?: run {
            runCatching { onFailure(uri) }
            data
        }
    }

    /** `RIFF` at 0 and `WEBP` at 8: the RIFF container header every WebP file starts with. */
    private fun isWebP(bytes: ByteBuffer): Boolean =
        bytes.hasAscii(bytes.position(), "RIFF") && bytes.hasAscii(bytes.position() + 8, "WEBP")

    private fun readDataUri(image: JSONObject): ByteArray? = runCatching {
        image.optString("uri").takeIf { it.startsWith("data:") }
            ?.let { Base64.decode(it.substringAfter("base64,"), Base64.DEFAULT) }
    }.getOrNull()

    /** Indices of the images that hold WebP bytes, whether declared by `mimeType` or by extension. */
    private fun collectWebPImages(images: JSONArray, textures: JSONArray): Set<Int> {
        val webPImages = mutableSetOf<Int>()
        for (i in 0 until textures.length()) {
            val texture = textures.optJSONObject(i)
            val webPSource = texture?.webPSource() ?: -1
            // A texture keeping a non-WebP `source` already has a usable fallback: its extension
            // can be dropped without decoding anything.
            if (webPSource >= 0 && !texture.has("source")) webPImages += webPSource
        }
        for (i in 0 until images.length()) {
            val image = images.optJSONObject(i) ?: continue
            val mimeType = image.optString("mimeType")
            // No mimeType: gltfio derives `image/webp` from a `.webp` URI, and has no provider.
            val uri = image.optString("uri")
            val webPUri = uri.startsWith("data:$WEBP_MIME;", ignoreCase = true) ||
                (image.isExternal() && uri.substringBefore('?').endsWith(".webp", ignoreCase = true))
            if (mimeType == WEBP_MIME || (mimeType.isEmpty() && webPUri)) webPImages += i
        }
        return webPImages
    }

    /** An image whose bytes live in a file of their own, resolved by URI at load time. */
    private fun JSONObject.isExternal(): Boolean =
        !has("bufferView") && optString("uri").let { it.isNotEmpty() && !it.startsWith("data:") }

    /** Points every texture at its now-PNG image and drops the extension it no longer needs. */
    private fun repointTextures(textures: JSONArray, converted: Set<Int>) {
        for (i in 0 until textures.length()) {
            val texture = textures.optJSONObject(i) ?: continue
            val webPSource = texture.webPSource()
            // Keep the extension only when its image is still WebP and no fallback exists.
            if (webPSource >= 0 && (webPSource in converted || texture.has("source"))) {
                if (!texture.has("source")) texture.put("source", webPSource)
                texture.optJSONObject("extensions")?.let { extensions ->
                    extensions.remove(WEBP_EXTENSION)
                    if (extensions.length() == 0) texture.remove("extensions")
                }
            }
        }
    }

    private fun JSONObject.webPSource(): Int =
        optJSONObject("extensions")?.optJSONObject(WEBP_EXTENSION)?.optInt("source", -1) ?: -1

    private fun removeExtensionDeclaration(gltf: JSONObject, key: String) {
        val declared = gltf.optJSONArray(key) ?: return
        val kept = JSONArray()
        for (i in 0 until declared.length()) {
            declared.optString(i).takeIf { it != WEBP_EXTENSION }?.let { kept.put(it) }
        }
        if (kept.length() == 0) gltf.remove(key) else gltf.put(key, kept)
    }

    /**
     * [JSONObject.toString] with every `\/` written back as `/`. Android's `org.json` escapes
     * slashes, and cgltf does not unescape `mimeType`: gltfio would look up `image\/png`, find no
     * provider for it and leave the texture out, which is the very failure this object exists to
     * prevent. Escape sequences are read two characters at a time, so an escaped backslash
     * followed by a slash (`\\/`) stays as it is.
     *
     * A second full copy of the JSON: the transient peak is about twice the JSON size.
     */
    private fun JSONObject.toGltfJson(): String {
        val escaped = toString()
        val out = StringBuilder(escaped.length)
        var i = 0
        while (i < escaped.length) {
            val c = escaped[i]
            if (c == '\\' && i + 1 < escaped.length) {
                val next = escaped[i + 1]
                if (next == '/') out.append('/') else out.append(c).append(next)
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun buildGlb(json: ByteArray, bin: ByteBuffer): ByteBuffer {
        val jsonPadding = (4 - json.size % 4) % 4
        val binPadding = (4 - bin.remaining() % 4) % 4
        val total = GLB_HEADER_SIZE +
                CHUNK_HEADER_SIZE + json.size + jsonPadding +
                if (!bin.hasRemaining()) 0 else CHUNK_HEADER_SIZE + bin.remaining() + binPadding
        return ByteBuffer.allocateDirect(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(GLB_MAGIC)
            putInt(2)
            putInt(total)
            putInt(json.size + jsonPadding)
            putInt(CHUNK_JSON)
            put(json)
            repeat(jsonPadding) { put(' '.code.toByte()) }
            if (bin.hasRemaining()) {
                putInt(bin.remaining() + binPadding)
                putInt(CHUNK_BIN)
                put(bin)
                repeat(binPadding) { put(0) }
            }
            rewind()
        }
    }
}
