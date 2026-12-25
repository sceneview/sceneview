package io.github.sceneview.loaders

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
 * Android itself decodes WebP natively ([BitmapFactory], since API 14), so the fix is applied one
 * step earlier: decode each WebP image and re-encode it losslessly to PNG, then hand Filament a
 * glTF that no longer mentions WebP. See #2305.
 *
 * Scope and cost:
 * - **Embedded** images — those stored in a GLB `bufferView` or in a `data:` URI — are transcoded
 *   by [transcodeModel], on the model payload itself.
 * - Images referenced by an **external** URI (a `.gltf` next to its `.webp` files) have no bytes
 *   yet when the payload is rewritten: it declares them `image/png` so gltfio picks a
 *   provider for them and lists their URIs in [Transcoded.externalWebP], and the load converts
 *   their bytes with [transcodeResource] once its resolver has read them, before handing them to
 *   Filament. Only those URIs are converted, never a buffer, whatever its bytes look like. One
 *   that fails to convert is logged by name, never left silently untextured.
 * - Embedded and external images share one [MAX_TRANSCODED_IMAGES] budget. An external image past
 *   it keeps its WebP declaration, is never decoded, and is counted in the one `onUnsupported`
 *   report.
 * - A payload that contains no `image/webp` at all is returned **as-is** after a substring scan,
 *   with no JSON parsing and no copy of the binary payload. For a GLB the scan reads the JSON chunk
 *   alone, so a non-WebP model costs nothing beyond it; a plain `.gltf` is all JSON, so the scan
 *   necessarily reads the whole document — which for one with base64 textures means a full copy.
 */
internal object WebPTextureTranscoder {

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
    private const val WEBP_MARKER = "webp"
    private const val PNG_MIME = "image/png"
    private const val WEBP_EXTENSION = "EXT_texture_webp"

    /** Decodes a WebP byte array and re-encodes it as PNG, or returns `null` if it cannot. */
    fun interface ImageTranscoder {
        fun webPToPng(webP: ByteArray): ByteArray?
    }

    /**
     * Largest texture edge this will decode. A few-KB WebP may declare a canvas up to 16383², which
     * would ask for ~1 GB of ARGB_8888 pixels; 8192 is the texture size GL implementations commonly
     * cap at anyway, so a legitimate model never trips this. An image above it is left untranscoded
     * and reported, exactly like one that fails to decode.
     */
    private const val MAX_TEXTURE_EDGE = 8192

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

    /** Backed by [BitmapFactory]; PNG is lossless so no quality is lost beyond the source WebP. */
    val platformTranscoder = ImageTranscoder { webP ->
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(webP, 0, webP.size, bounds)
            if (bounds.outWidth !in 1..MAX_TEXTURE_EDGE || bounds.outHeight !in 1..MAX_TEXTURE_EDGE) {
                return@runCatching null
            }
            // Decode UNPREMULTIPLIED: the default premultiplies by alpha, and compress(PNG)
            // un-premultiplies again, so a texture with partial transparency would come back with
            // rounding error in its low-alpha texels — visible on base-color and emissive maps.
            val decode = BitmapFactory.Options().apply { inPremultiplied = false }
            BitmapFactory.decodeByteArray(webP, 0, webP.size, decode)?.let { bitmap ->
                val out = ByteArrayOutputStream(webP.size)
                val compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                bitmap.recycle()
                // A failed compress leaves an EMPTY stream, and an empty "PNG" would be counted as
                // a successful conversion — the silent untextured model this whole class exists to
                // prevent. Fall back to null so the image is reported instead.
                out.toByteArray().takeIf { compressed && it.isNotEmpty() }
            }
        }.getOrNull()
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
    class Transcoded(val buffer: ByteBuffer, val externalWebP: Set<String>)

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
        transcoder: ImageTranscoder = platformTranscoder,
        onUnsupported: (count: Int) -> Unit = logUntranscodable
    ): Transcoded = runCatching {
        rewrite(buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN), transcoder, onUnsupported)
    }.getOrElse { throwable ->
        Log.w(TAG, "WebP texture transcoding skipped: ${throwable.message}")
        null
    } ?: Transcoded(buffer, emptySet())

    /**
     * Walks `images`/`textures`, transcodes every WebP whose bytes are embedded, stores the PNG back
     * and drops every trace of the WebP extension that is no longer needed. `null` when no image was
     * converted.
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
            GlbChunks(String(source.bytes(source.position(), source.remaining()), Charsets.UTF_8), 0, 0)
        }
        // Gate BEFORE touching the BIN chunk: a non-WebP model must not pay a full-model-size copy,
        // least of all on the main thread through the @MainThread createModel entry points.
        if (!chunks.json.contains(WEBP_MARKER, ignoreCase = true)) return null
        val bin = source.bytes(chunks.binOffset, chunks.binLength)
        val gltf = JSONObject(chunks.json)
        val images = gltf.optJSONArray("images") ?: return null
        val textures = gltf.optJSONArray("textures") ?: JSONArray()
        val appended = ByteArrayOutputStream().apply { write(bin) }
        // `buffers[0]` when the BIN chunk backs it. A GLB may legitimately carry no BIN chunk or a
        // URI-backed buffer 0: a `buffer: 0` view appended there would describe bytes that do not
        // exist, so its PNGs go back as `data:` URIs, like those of a text glTF.
        val binBuffer = gltf.optJSONArray("buffers")?.optJSONObject(0)
            ?.takeIf { bin.isNotEmpty() && !it.has("uri") }

        val converted = mutableSetOf<Int>()
        val externalWebP = mutableSetOf<String>()
        val webPImages = collectWebPImages(images, textures)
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
                externalWebP += image.optString("uri")
            } else {
                val png = bytes?.let { transcoder.webPToPng(it) } ?: return@forEach
                if (binBuffer != null) appendPngView(gltf, appended, image, png) else storeAsDataUri(image, png)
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

        val newBin = appended.toByteArray()
        binBuffer?.put("byteLength", newBin.size)
        val text = gltf.toGltfJson().toByteArray(Charsets.UTF_8)
        return Transcoded(if (isGlb) buildGlb(text, newBin) else ByteBuffer.wrap(text), externalWebP)
    }

    private fun ByteBuffer.bytes(from: Int, length: Int): ByteArray =
        ByteArray(length).also { duplicate().apply { position(from) }.get(it) }

    /** The JSON of a payload, plus **where** a GLB's BIN chunk is — deliberately not its bytes. */
    private class GlbChunks(val json: String, val binOffset: Int, val binLength: Int)

    /** Locates a GLB's JSON and BIN chunks, or returns `null` if its chunk table is not sane. */
    private fun readGlbChunks(source: ByteBuffer): GlbChunks? {
        val start = source.position()
        var offset = start + GLB_HEADER_SIZE
        var json: String? = null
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
                CHUNK_JSON -> json = String(source.bytes(chunkStart, chunkLength), Charsets.UTF_8)
                // Only its bounds: the bytes are copied later, and only for a WebP-bearing model.
                CHUNK_BIN -> {
                    binOffset = chunkStart
                    binLength = chunkLength
                }
            }
            offset = chunkStart + chunkLength + (4 - chunkLength % 4) % 4
        }
        return json?.let { GlbChunks(it, binOffset, binLength) }
    }

    /** The bytes of an image embedded in the BIN chunk or in a `data:` URI, if it is either. */
    private fun readEmbeddedImage(gltf: JSONObject, bin: ByteArray, image: JSONObject): ByteArray? =
        image.optInt("bufferView", -1)
            .takeIf { it >= 0 }
            ?.let { gltf.optJSONArray("bufferViews")?.optJSONObject(it) }
            ?.takeIf { it.optInt("buffer", 0) == 0 }
            ?.let { view ->
                val byteOffset = view.optInt("byteOffset", 0)
                val byteLength = view.optInt("byteLength", 0)
                if (byteOffset < 0 || byteLength < 0 ||
                    byteOffset.toLong() + byteLength > bin.size
                ) {
                    null
                } else {
                    bin.copyOfRange(byteOffset, byteOffset + byteLength)
                }
            }
            ?: readDataUri(image)

    /** Appends the PNG to the BIN chunk under a fresh, 4-byte-aligned buffer view. */
    private fun appendPngView(
        gltf: JSONObject,
        appended: ByteArrayOutputStream,
        image: JSONObject,
        png: ByteArray
    ) {
        // Pad to the 4-byte alignment glTF requires of a buffer view holding image data.
        repeat((4 - appended.size() % 4) % 4) { appended.write(0) }
        val bufferViews = gltf.optJSONArray("bufferViews") ?: JSONArray().also {
            gltf.put("bufferViews", it)
        }
        bufferViews.put(
            JSONObject()
                .put("buffer", 0)
                .put("byteOffset", appended.size())
                .put("byteLength", png.size)
        )
        appended.write(png)
        image.put("bufferView", bufferViews.length() - 1)
        image.remove("uri")
    }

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
        transcoder: ImageTranscoder = platformTranscoder,
        onFailure: (uri: String) -> Unit = { failed ->
            Log.e(
                TAG,
                "The WebP texture $failed could not be decoded, so it will render untextured: " +
                        "Filament's Android build ships no image/webp decoder. Re-encode it to " +
                        "PNG or JPEG. See https://sceneview.dev/docs/troubleshooting/"
            )
        }
    ): Buffer {
        val bytes = (data as? ByteBuffer)?.duplicate() ?: return data
        if (!isWebP(bytes)) return data
        val webP = ByteArray(bytes.remaining()).also { bytes.get(it) }
        val png = runCatching { transcoder.webPToPng(webP) }.getOrNull() ?: run {
            onFailure(uri)
            return data
        }
        return ByteBuffer.allocateDirect(png.size).put(png).apply { flip() }
    }

    /** `RIFF` at 0 and `WEBP` at 8: the RIFF container header every WebP file starts with. */
    private fun isWebP(bytes: ByteBuffer): Boolean {
        val start = bytes.position()
        if (bytes.remaining() < 12) return false
        fun at(offset: Int, tag: String) =
            tag.indices.all { bytes.get(start + offset + it) == tag[it].code.toByte() }
        return at(0, "RIFF") && at(8, "WEBP")
    }

    private fun readDataUri(image: JSONObject): ByteArray? = runCatching {
        image.optString("uri").takeIf { it.startsWith("data:") }
            ?.let { Base64.decode(it.substringAfter("base64,"), Base64.DEFAULT) }
    }.getOrNull()

    private fun storeAsDataUri(image: JSONObject, png: ByteArray) {
        image.put("uri", "data:$PNG_MIME;base64," + Base64.encodeToString(png, Base64.NO_WRAP))
        image.remove("bufferView")
    }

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
            if (mimeType == WEBP_MIME ||
                (mimeType.isEmpty() && image.isExternal() &&
                    image.optString("uri").substringBefore('?').endsWith(".webp", ignoreCase = true))
            ) {
                webPImages += i
            }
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

    private fun buildGlb(json: ByteArray, bin: ByteArray): ByteBuffer {
        val jsonPadding = (4 - json.size % 4) % 4
        val binPadding = (4 - bin.size % 4) % 4
        val total = GLB_HEADER_SIZE +
                CHUNK_HEADER_SIZE + json.size + jsonPadding +
                if (bin.isEmpty()) 0 else CHUNK_HEADER_SIZE + bin.size + binPadding
        return ByteBuffer.allocateDirect(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(GLB_MAGIC)
            putInt(2)
            putInt(total)
            putInt(json.size + jsonPadding)
            putInt(CHUNK_JSON)
            put(json)
            repeat(jsonPadding) { put(' '.code.toByte()) }
            if (bin.isNotEmpty()) {
                putInt(bin.size + binPadding)
                putInt(CHUNK_BIN)
                put(bin)
                repeat(binPadding) { put(0) }
            }
            rewind()
        }
    }
}
