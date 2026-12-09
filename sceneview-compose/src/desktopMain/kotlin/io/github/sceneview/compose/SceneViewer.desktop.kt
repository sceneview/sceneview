package io.github.sceneview.compose

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import dev.romainguy.kotlin.math.Float3
import io.github.erkko68.filament.View
import io.github.erkko68.filament.compose.FilamentSceneScope
import io.github.erkko68.filament.compose.FilamentSceneView
import io.github.erkko68.filament.compose.FilamentViewState
import io.github.erkko68.filament.compose.OnFrame
import io.github.erkko68.filament.compose.rememberFilamentEngine
import io.github.erkko68.filament.compose.rememberFilamentViewState
import io.github.erkko68.filament.compose.scene.Direction
import io.github.erkko68.filament.compose.scene.DirectionalLight
import io.github.erkko68.filament.compose.scene.Environment
import io.github.erkko68.filament.compose.scene.GltfInstance
import io.github.erkko68.filament.compose.scene.IndirectLight
import io.github.erkko68.filament.compose.scene.LightIntensity
import io.github.erkko68.filament.compose.scene.LinearColor
import io.github.erkko68.filament.compose.scene.Position
import io.github.erkko68.filament.compose.scene.ShadowConfig
import io.github.erkko68.filament.compose.scene.Shadows
import io.github.erkko68.filament.compose.scene.Skybox
import io.github.erkko68.filament.compose.scene.SphericalHarmonics
import io.github.erkko68.filament.compose.scene.rememberCameraState as rememberFilamentCameraState
import io.github.erkko68.filament.compose.scene.rememberGltfAsset
import io.github.erkko68.filament.compose.scene.rememberHdrEnvironment
import io.github.erkko68.filament.utils.Float4
import io.github.erkko68.filament.utils.inverse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.sqrt
import io.github.erkko68.filament.compose.scene.CameraState as FilamentCameraState

/**
 * Desktop implementation: Filament through filament-kmp (offscreen readback → Skia).
 *
 * filament-kmp types stay `implementation`. Nothing in this file is public except the
 * [SceneViewer] actual, whose signature is the common expect.
 */
@Composable
public actual fun SceneViewer(
    model: ModelSource,
    modifier: Modifier,
    camera: CameraState,
    lighting: Lighting,
    environment: EnvironmentSource,
    onTap: ((ModelHit?) -> Unit)?,
    onFrame: ((frameTimeNanos: Long) -> Unit)?,
    onError: ((SceneViewerError) -> Unit)?,
) {
    val engine = rememberFilamentEngine()
    val viewState = rememberFilamentViewState()
    val filamentCamera = rememberFilamentCameraState()
    val currentOnError by rememberUpdatedState(onError)
    val currentOnTap = rememberUpdatedState(onTap)
    val currentOnFrame by rememberUpdatedState(onFrame)
    val scope = rememberCoroutineScope()

    applyOrbit(camera, filamentCamera)

    val gltf = rememberGltfAsset(
        key = model,
        engine = engine,
        onError = { report(model.loadDescription(), it, currentOnError) },
    ) { loadModelBytes(model) }

    FilamentSceneView(
        modifier = modifier.viewerInput(
            camera = camera,
            filamentCamera = filamentCamera,
            viewState = viewState,
            onTap = currentOnTap.value,
            dispatchTap = { hit ->
                // scope is Compose's main context (rememberCoroutineScope); no explicit
                // dispatcher, so desktop does not require kotlinx-coroutines-swing.
                scope.launch { currentOnTap.value?.invoke(hit) }
            },
        ),
        engine = engine,
        cameraState = filamentCamera,
        viewState = viewState,
        shadows = if (lighting.castShadows) Shadows.Pcf else null,
        transparent = !environment.isOpaque,
    ) {
        SceneEnvironment(source = environment, lighting = lighting, onError = currentOnError)
        DirectionalLight(
            direction = Direction(lighting.direction.x, lighting.direction.y, lighting.direction.z),
            intensity = LightIntensity.LuminousPower(lighting.intensity),
            shadow = if (lighting.castShadows) ShadowConfig() else null,
        )
        GltfInstance(asset = gltf)
        currentOnFrame?.let { frame ->
            OnFrame { info -> frame(info.frameTimeNanos) }
        }
    }
}

/**
 * Background and image-based lighting of [source], declared as scene content. An HDR lights
 * the scene at [DEFAULT_IBL_INTENSITY] × [Lighting.ambientIntensity] and, when
 * [EnvironmentSource.Hdr.showSkybox], is also the background. Default is a solid background
 * lit by a neutral studio irradiance at the same intensity, as on Android: without it every face
 * turned away from the sun rendered pure black. Color is the flat background alone, with no
 * image-based lighting, as its contract says: the key light is the only light.
 */
@Composable
private fun FilamentSceneScope.SceneEnvironment(
    source: EnvironmentSource,
    lighting: Lighting,
    onError: ((SceneViewerError) -> Unit)?,
) {
    when (source) {
        is EnvironmentSource.Hdr -> {
            val hdr = rememberHdrEnvironment(
                key = source.path,
                onError = { report("loading HDR environment '${source.path}'", it, onError) },
            ) { DesktopAssets.bytes(source.path) }
            Environment(
                environment = hdr,
                intensity = DEFAULT_IBL_INTENSITY * lighting.ambientIntensity,
                skyboxEnabled = source.showSkybox,
            )
        }
        is EnvironmentSource.Color -> {
            Skybox(color = LinearColor(source.red, source.green, source.blue), alpha = source.alpha)
        }
        is EnvironmentSource.Default -> {
            Skybox(color = DEFAULT_BACKGROUND)
            StudioAmbient(lighting)
        }
    }
}

/** Diffuse-only ambient light: soft fill for the shaded side, no reflection map to load. */
@Composable
private fun FilamentSceneScope.StudioAmbient(lighting: Lighting) {
    IndirectLight(
        reflections = null,
        irradiance = SphericalHarmonics.NeutralStudio,
        intensity = DEFAULT_IBL_INTENSITY * lighting.ambientIntensity,
    )
}

@Composable
private fun applyOrbit(camera: CameraState, filament: FilamentCameraState) {
    val target = camera.target
    val distance = camera.distance
    val azimuth = camera.azimuth
    val elevation = camera.elevation
    SideEffect {
        val eye = orbitEyePosition(target, distance, azimuth, elevation)
        filament.eye = Position(eye.x, eye.y, eye.z)
        filament.target = Position(target.x, target.y, target.z)
    }
}

private fun Modifier.viewerInput(
    camera: CameraState,
    filamentCamera: FilamentCameraState,
    viewState: FilamentViewState,
    onTap: ((ModelHit?) -> Unit)?,
    dispatchTap: (ModelHit?) -> Unit,
): Modifier {
    var modifier = this
    if (camera.gesturesEnabled) {
        modifier = modifier
            .pointerInput(camera) {
                detectDragGestures { _, drag ->
                    camera.azimuth -= drag.x * ORBIT_DEGREES_PER_PIXEL
                    camera.elevation += drag.y * ORBIT_DEGREES_PER_PIXEL
                    pushOrbit(camera, filamentCamera)
                }
            }
            .pointerInput(camera) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val scroll = event.changes.firstOrNull()?.scrollDelta ?: continue
                        if (scroll.y != 0f) {
                            camera.distance *= 1f + scroll.y * SCROLL_ZOOM
                            pushOrbit(camera, filamentCamera)
                        }
                    }
                }
            }
    }
    if (onTap != null) {
        modifier = modifier.pointerInput(viewState) {
            detectTapGestures { offset ->
                viewState.pick(offset.x.toInt(), offset.y.toInt()) { result ->
                    dispatchTap(modelHit(result, filamentCamera, viewState.view))
                }
            }
        }
    }
    return modifier
}

private fun pushOrbit(camera: CameraState, filament: FilamentCameraState) {
    val eye = orbitEyePosition(camera.target, camera.distance, camera.azimuth, camera.elevation)
    filament.eye = Position(eye.x, eye.y, eye.z)
    filament.target = Position(camera.target.x, camera.target.y, camera.target.z)
}

/**
 * World hit from Filament color-picking. [View.PickingQueryResult.fragCoords] are the
 * coords passed to `View.pick` (bottom-left origin, already flipped by [FilamentViewState.pick]);
 * [View.PickingQueryResult.depth] is window depth in `0..1`.
 */
private fun modelHit(
    result: View.PickingQueryResult,
    camera: FilamentCameraState,
    view: View?,
): ModelHit? {
    if (result.renderable == 0) return null
    val world = unprojectPick(result, camera, view) ?: return ModelHit(
        position = Float3(camera.target.x, camera.target.y, camera.target.z),
        distance = length(camera.eye, camera.target),
    )
    return ModelHit(position = world, distance = length(camera.eye, world))
}

private fun unprojectPick(
    result: View.PickingQueryResult,
    camera: FilamentCameraState,
    view: View?,
): Float3? {
    val viewMatrix = camera.viewMatrix ?: return null
    val projection = camera.projectionMatrix ?: return null
    val viewport = view?.viewport?.takeIf { it.width > 0 && it.height > 0 } ?: return null

    val ndcX = 2f * result.fragCoords[0] / viewport.width - 1f
    val ndcY = 2f * result.fragCoords[1] / viewport.height - 1f
    val ndcZ = 2f * result.depth - 1f
    val worldH = inverse(projection * viewMatrix) * Float4(ndcX, ndcY, ndcZ, 1f)
    if (worldH.w == 0f) return null
    return Float3(worldH.x / worldH.w, worldH.y / worldH.w, worldH.z / worldH.w)
}

private fun length(a: Position, b: Position): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    val dz = a.z - b.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}

private fun length(eye: Position, world: Float3): Float {
    val dx = world.x - eye.x
    val dy = world.y - eye.y
    val dz = world.z - eye.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}

private fun ModelSource.loadDescription(): String = when (this) {
    is ModelSource.Asset -> "loading asset '$path'"
    is ModelSource.Bytes -> "parsing ${bytes.size} in-memory bytes"
    is ModelSource.Url -> "downloading $url"
}

private suspend fun loadModelBytes(model: ModelSource): ByteArray = withContext(Dispatchers.IO) {
    when (model) {
        is ModelSource.Asset -> loadDesktopAsset(model.path)
        is ModelSource.Bytes -> prepareDesktopModel(model.bytes)
        is ModelSource.Url -> prepareDesktopModel(fetchModelBytes(model.url))
    }
}

internal fun loadDesktopAsset(
    path: String,
    loader: ClassLoader = DesktopAssets.classLoader(),
): ByteArray {
    val bytes = DesktopAssets.bytes(path, loader)
    val folder = path.removePrefix("/").substringBeforeLast('/', missingDelimiterValue = "")
    return prepareDesktopModel(bytes) { uri -> DesktopAssets.bytes(resolveSibling(folder, uri), loader) }
}

/** Check material textures before handing the model to gltfio. Only bundled .gltf files embed siblings. */
internal fun prepareDesktopModel(bytes: ByteArray, readSibling: ((String) -> ByteArray)? = null): ByteArray {
    val glb = bytes.isGlb()
    val json = if (glb) glbJson(bytes) ?: return bytes else JsonValue(bytes, 0, bytes.size)
    val model = json.fields()
    val usedImages = materialImageSources(model)
    val resolve = if (glb) null else readSibling
    var copied = 0
    val output = ByteArrayOutputStream()
    // Visit the arrays in document order so only the URI values need to be spliced.
    for ((name, array) in model) {
        if (name != "images" && name != "buffers") continue
        if (resolve == null && (name == "buffers" || usedImages.isEmpty())) continue
        for ((index, entry) in array.elements().withIndex()) {
            val texture = if (name == "images") usedImages[index] else null
            if (texture == null && resolve == null) continue
            val fields = entry.fields()
            val value = fields["uri"]
            val uri = value?.uriHeaderOrPath()
            val declared = fields["mimeType"]?.string()
            if (texture != null && declared.equals("image/webp", ignoreCase = true)) unsupportedWebp(texture)
            if (uri.isNullOrEmpty()) continue
            val relative = !RESOURCE_URI_SCHEME.containsMatchIn(uri)
            val path = if (relative) percentDecode(uri) else uri
            val data = if (relative) resolve?.invoke(path) else null
            val type = when {
                name == "buffers" -> BINARY_MIME
                declared != null -> declared
                uri.startsWith("data:", ignoreCase = true) -> uri.substring(5).substringBefore(';').substringBefore(',')
                else -> imageType(path, data ?: byteArrayOf())
            }
            if (texture != null && type.equals("image/webp", ignoreCase = true)) unsupportedWebp(texture)
            if (data == null) continue
            output.write(bytes, copied, value.start + 1 - copied)
            output.write("data:$type;base64,".encodeToByteArray())
            Base64.getEncoder().wrap(output).use { it.write(data) }
            copied = value.end - 1
        }
    }
    if (copied == 0) return bytes
    output.write(bytes, copied, bytes.size - copied)
    return output.toByteArray()
}

private fun glbJson(bytes: ByteArray): JsonValue? {
    if (bytes.size < GLB_JSON_OFFSET) return null
    val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val length = header.getInt(12)
    if (header.getInt(4) != 2 || header.getInt(8) != bytes.size || header.getInt(16) != GLB_JSON_CHUNK ||
        length !in 0..(bytes.size - GLB_JSON_OFFSET)
    ) return null
    return JsonValue(bytes, GLB_JSON_OFFSET, GLB_JSON_OFFSET + length)
}

/** Map each image that a material needs to the texture index to report in onError. */
private fun materialImageSources(model: Map<String, JsonValue>): Map<Int, Int> = buildMap {
    val textures = model["textures"]?.elements().orEmpty()
    for (index in materialTextures(model["materials"])) {
        val texture = textures.getOrNull(index)?.fields() ?: continue
        val extensions = texture["extensions"]?.fields().orEmpty()
        if (extensions.any { (name, value) -> name != WEBP_EXTENSION && value.fields()["source"]?.index() != null }) {
            continue
        }
        val source = texture["source"]?.index()
        if (source != null) {
            putIfAbsent(source, index)
        } else if (extensions[WEBP_EXTENSION]?.fields()?.get("source")?.index() != null) {
            unsupportedWebp(index)
        }
    }
}

private fun materialTextures(materials: JsonValue?): Set<Int> = buildSet {
    fun collect(fields: Map<String, JsonValue>) {
        for ((name, value) in fields) {
            if (name.endsWith("Texture")) value.fields()["index"]?.index()?.let(::add)
        }
    }
    for (material in materials?.elements().orEmpty()) {
        val fields = material.fields()
        collect(fields)
        collect(fields["pbrMetallicRoughness"]?.fields().orEmpty())
        fields["extensions"]?.fields()?.values?.forEach { collect(it.fields()) }
    }
}

private fun unsupportedWebp(index: Int): Nothing =
    throw IllegalArgumentException("Desktop texture $index requires WebP. Export the texture as PNG or JPEG.")

private fun imageType(path: String, data: ByteArray): String =
    when {
        data.matches(0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
        data.matches(0, 0xff, 0xd8, 0xff) -> "image/jpeg"
        data.matches(0, 0xab, 0x4b, 0x54, 0x58, 0x20, 0x32, 0x30, 0xbb, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/ktx2"
        data.matches(0, 0x52, 0x49, 0x46, 0x46) && data.matches(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
        else -> when (path.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "ktx2" -> "image/ktx2"
            "webp" -> "image/webp"
            else -> BINARY_MIME
        }
    }

private fun ByteArray.matches(offset: Int, vararg signature: Int): Boolean =
    size >= offset + signature.size && signature.indices.all { this[offset + it] == signature[it].toByte() }

/** A slice of the original UTF-8 JSON. Children are scanned only for the glTF tables we inspect. */
private class JsonValue(val bytes: ByteArray, val start: Int, val end: Int) {
    fun fields(): Map<String, JsonValue> = children('{').toMap()
    fun elements(): List<JsonValue> = children('[').map { it.second }.toList()
    fun index(): Int? = bytes.decodeToString(start, end).toIntOrNull()
    fun string(limit: Int = end - start): String? =
        if (end > start + 1 && charAt(start) == '"') {
            unescapeJson(bytes.decodeToString(start + 1, start + 1 + minOf(limit, end - start - 2)))
        } else null

    // A JSON character can occupy six bytes as a Unicode escape. Even an escaped data
    // URI needs only this prefix to identify WebP, regardless of the embedded payload.
    fun uriHeaderOrPath(): String? {
        val prefix = string(limit = "data:image/webp;".length * 6) ?: return null
        return if (prefix.startsWith("data:", ignoreCase = true)) prefix else string()
    }

    private fun charAt(index: Int) = bytes[index].toInt().toChar()

    private fun skipWhitespace(from: Int): Int {
        var index = from
        while (index < end && charAt(index).isWhitespace()) index++
        return index
    }

    private fun children(open: Char): Sequence<Pair<String, JsonValue>> = sequence {
        var at = skipWhitespace(start)
        if (at >= end || charAt(at) != open) return@sequence
        at = skipWhitespace(at + 1)
        while (at < end && charAt(at) != '}' && charAt(at) != ']') {
            var name = ""
            if (open == '{') {
                if (charAt(at) != '"') return@sequence
                val quote = stringEnd(at)
                name = unescapeJson(bytes.decodeToString(at + 1, quote))
                at = skipWhitespace(quote + 1)
                if (at >= end || charAt(at) != ':') return@sequence
                at = skipWhitespace(at + 1)
            }
            val next = valueEnd(at)
            yield(name to JsonValue(bytes, at, next))
            at = skipWhitespace(next)
            if (at >= end || charAt(at) != ',') return@sequence
            at = skipWhitespace(at + 1)
        }
    }

    private fun stringEnd(open: Int): Int {
        var at = open + 1
        while (at < end) {
            when (charAt(at)) {
                '\\' -> at += 2
                '"' -> return at
                else -> at++
            }
        }
        throw IllegalArgumentException("Unterminated glTF JSON string")
    }

    private fun valueEnd(start: Int): Int {
        var at = start
        var depth = 0
        while (at < end) {
            when (charAt(at)) {
                '"' -> at = stringEnd(at)
                '{', '[' -> depth++
                '}', ']' -> {
                    if (depth == 0) return at
                    depth--
                }
                ',' -> if (depth == 0) return at
                else -> if (depth == 0 && charAt(at).isWhitespace()) return at
            }
            at++
        }
        return at
    }
}

private fun unescapeJson(raw: String): String {
    if ('\\' !in raw) return raw
    val out = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
        val char = raw[index++]
        if (char != '\\' || index >= raw.length) {
            out.append(char)
            continue
        }
        when (val escaped = raw[index++]) {
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'u' -> {
                val code = raw.substring(index, minOf(index + UNICODE_ESCAPE_DIGITS, raw.length))
                    .toIntOrNull(HEX_RADIX)
                if (code != null) out.append(code.toChar())
                index += UNICODE_ESCAPE_DIGITS
            }
            else -> out.append(escaped)
        }
    }
    return out.toString()
}

/** Decodes `%XX` escapes as UTF-8; a `%` that is not followed by two hex digits is kept. */
private fun percentDecode(uri: String): String {
    if ('%' !in uri) return uri
    val source = uri.encodeToByteArray()
    val out = ByteArrayOutputStream(source.size)
    var index = 0
    while (index < source.size) {
        val high = if (index + 2 < source.size) hexDigit(source[index + 1]) else -1
        val low = if (index + 2 < source.size) hexDigit(source[index + 2]) else -1
        if (source[index] == '%'.code.toByte() && high >= 0 && low >= 0) {
            out.write(high * HEX_RADIX + low)
            index += PERCENT_ESCAPE_LENGTH
        } else {
            out.write(source[index].toInt())
            index++
        }
    }
    return out.toByteArray().decodeToString()
}

private fun hexDigit(byte: Byte): Int = Character.digit(byte.toInt().toChar(), HEX_RADIX)

/**
 * Classpath path of the file [uri] names from [folder], with `.` and `..` resolved. A
 * leading `/` starts from the classpath root.
 */
private fun resolveSibling(folder: String, uri: String): String {
    val segments = ArrayList<String>()
    val full = if (uri.startsWith("/")) uri else "$folder/$uri"
    for (segment in full.split('/')) {
        when (segment) {
            "", "." -> Unit
            ".." -> {
                require(segments.isNotEmpty()) {
                    "glTF resource '$uri' points outside the bundled assets"
                }
                segments.removeAt(segments.lastIndex)
            }
            else -> segments.add(segment)
        }
    }
    return segments.joinToString("/")
}

private fun ByteArray.isGlb(): Boolean =
    size >= GLB_MAGIC.size && GLB_MAGIC.indices.all { this[it] == GLB_MAGIC[it] }

/**
 * Classpath lookup that is not named [SceneViewer] — a `SceneViewer::class` reference is
 * parsed as an invocation of the composable.
 */
private object DesktopAssets {
    fun classLoader(): ClassLoader =
        Thread.currentThread().contextClassLoader ?: DesktopAssets::class.java.classLoader

    fun bytes(path: String, loader: ClassLoader = classLoader()): ByteArray {
        val normalized = path.removePrefix("/")
        val stream = loader.getResourceAsStream(normalized)
            ?: loader.getResourceAsStream("/$normalized")
            ?: throw IllegalArgumentException("Classpath asset not found: $path")
        return stream.use { it.readBytes() }
    }
}

private fun report(what: String, cause: Throwable?, onError: ((SceneViewerError) -> Unit)?) {
    System.err.println("SceneViewer failed $what${cause?.let { ": $it" } ?: ""}")
    onError?.invoke(SceneViewerError(what, cause))
}

private const val GLB_JSON_OFFSET = 20
private const val GLB_JSON_CHUNK = 0x4e4f534a
private const val BINARY_MIME = "application/octet-stream"
private const val WEBP_EXTENSION = "EXT_texture_webp"
private const val HEX_RADIX = 16
private const val UNICODE_ESCAPE_DIGITS = 4
private const val PERCENT_ESCAPE_LENGTH = 3

// RFC 3986 scheme: `data:` (already embedded) and `https:` and the like, which are not files
// next to the asset.
private val RESOURCE_URI_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

// "glTF" — the first four bytes of every GLB.
private val GLB_MAGIC = byteArrayOf(0x67, 0x6C, 0x54, 0x46)

private const val SCROLL_ZOOM = 0.05f
private const val DEFAULT_IBL_INTENSITY = 30_000f
private val DEFAULT_BACKGROUND = LinearColor(0.08f, 0.10f, 0.14f)
