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

private suspend fun loadModelBytes(model: ModelSource): ByteArray = when (model) {
    is ModelSource.Asset -> withContext(Dispatchers.IO) { loadDesktopAsset(model.path) }
    is ModelSource.Bytes -> model.bytes
    is ModelSource.Url -> withContext(Dispatchers.IO) { fetchModelBytes(model.url) }
}

/**
 * Reads the classpath asset at [path], with the files it references.
 *
 * A GLB is returned as is. A `.gltf` is JSON that names its buffers and textures by
 * relative URI, and filament-kmp loads a model from one byte array: it has no resolver
 * for those names and refuses any that is not a `data:` URI. So the siblings are read
 * here, from the asset's own folder on the classpath, and embedded into the JSON — which
 * makes [ModelSource.Asset] resolve a multi-file model on desktop as it does on Android.
 */
internal fun loadDesktopAsset(
    path: String,
    loader: ClassLoader = DesktopAssets.classLoader(),
): ByteArray {
    val bytes = DesktopAssets.bytes(path, loader)
    if (bytes.isGlb()) return bytes
    val folder = path.removePrefix("/").substringBeforeLast('/', missingDelimiterValue = "")
    return inlineExternalResources(bytes) { uri ->
        DesktopAssets.bytes(resolveSibling(folder, uri), loader)
    }
}

/**
 * Replaces every relative `"uri"` of the glTF JSON [gltf] with a base64 `data:` URI of the
 * bytes [readSibling] returns for it (the URI is passed percent-decoded). `data:` URIs and
 * URIs with a scheme are left alone. Returns [gltf] itself when there is nothing to embed,
 * which is also what happens to bytes that are not JSON at all.
 */
internal fun inlineExternalResources(
    gltf: ByteArray,
    readSibling: (uri: String) -> ByteArray,
): ByteArray {
    val json = gltf.decodeToString()
    val out = StringBuilder()
    var copied = 0
    var index = 0
    while (index < json.length) {
        val value = nextUriValue(json, index) ?: break
        index = value.last + 1
        val uri = unescapeJson(json.substring(value.first, value.last))
        if (uri.isEmpty() || RESOURCE_URI_SCHEME.containsMatchIn(uri)) continue
        val encoded = Base64.getEncoder().encodeToString(readSibling(percentDecode(uri)))
        out.append(json, copied, value.first)
            .append("data:").append(mimeType(uri)).append(";base64,").append(encoded)
        copied = value.last
    }
    if (copied == 0) return gltf
    return out.append(json, copied, json.length).toString().encodeToByteArray()
}

/**
 * The next string value of a `"uri"` key at or after [from], as the range between its
 * quotes (`last` is the closing quote), or null when there is none. Walks the JSON string
 * by string, so a quote or the word `uri` inside another string cannot be mistaken for it.
 */
private fun nextUriValue(json: String, from: Int): IntRange? {
    var index = from
    while (index < json.length) {
        if (json[index] != '"') {
            index++
            continue
        }
        val end = stringEnd(json, index) ?: return null
        val isUriKey = end - index == URI_KEY.length + 1 && json.startsWith(URI_KEY, index + 1)
        index = end + 1
        if (!isUriKey) continue
        var cursor = skipWhitespace(json, index)
        if (json.getOrNull(cursor) != ':') continue
        cursor = skipWhitespace(json, cursor + 1)
        if (json.getOrNull(cursor) != '"') continue
        val valueEnd = stringEnd(json, cursor) ?: return null
        return cursor + 1..valueEnd
    }
    return null
}

/** Index of the quote closing the JSON string opened at [open], or null if unterminated. */
private fun stringEnd(json: String, open: Int): Int? {
    var index = open + 1
    while (index < json.length) {
        when (json[index]) {
            '\\' -> index += 2
            '"' -> return index
            else -> index++
        }
    }
    return null
}

private fun skipWhitespace(json: String, from: Int): Int {
    var index = from
    while (index < json.length && json[index].isWhitespace()) index++
    return index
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

/** gltfio picks its image decoder from this type, so a texture must carry the right one. */
private fun mimeType(uri: String): String =
    when (uri.substringAfterLast('.', missingDelimiterValue = "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "ktx2" -> "image/ktx2"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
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

private const val URI_KEY = "uri"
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
