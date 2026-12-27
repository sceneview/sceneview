package io.github.sceneview.web

import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.threemf.ThreeMfLoader
import io.github.sceneview.web.nodes.defaultMainLightConfig
import kotlinx.browser.document
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array
import org.w3c.dom.HTMLCanvasElement
import kotlin.js.Promise

/**
 * Entry point for the SceneView Web library.
 *
 * Registers the SceneView API on `window.sceneview` so it can be used
 * from plain JavaScript after loading via `<script>` tag. Filament.js is not
 * bundled. Load it before creating a viewer.
 *
 * Usage:
 * ```html
 * <script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
 * <script src="sceneview-web.js"></script>
 * <script>
 *   sceneview.createViewer("canvas").then(sv => sv.loadModel("model.glb"));
 * </script>
 * ```
 */
fun main() {
    // Register the API on the global window object
    val api: dynamic = js("{}")

    api["version"] = SCENEVIEW_VERSION
    api["createViewer"] = ::jsCreateViewer
    api["createViewerAutoRotate"] = ::jsCreateViewerAutoRotate
    api["createViewerFull"] = ::jsCreateViewerFull
    api["modelViewer"] = ::jsModelViewer
    api["modelViewerAutoRotate"] = ::jsModelViewerAutoRotate

    // #3482 — 3MF, the format ChatGPT and every slicer emit for a printable model.
    // `loadModel` / `modelViewer` already accept a `.3mf` URL with no extra call; these two
    // are for a page that holds the *bytes* (a dropped file, a fetch it made itself) and
    // wants the GLB — e.g. to hand it to another glTF viewer, or to a Blob URL.
    api["isThreeMf"] = ::jsIsThreeMf
    api["threeMfToGlb"] = ::jsThreeMfToGlb
    // The MCP widget needs the same conversion without starting a second renderer.
    api["convertMesh"] = ::jsConvertMesh

    // Cross-platform haptic facade (mirrors Android `SceneViewHaptic` and iOS
    // `SceneViewSwift.SceneViewHaptic`) — exposed as `sceneview.haptic.*` so
    // plain JS callsites match the Kotlin / Swift APIs 1:1.
    api["haptic"] = io.github.sceneview.web.haptic.SceneViewHaptic()

    // `globalThis`, not `window`: in a page they are the same object, but the npm entry
    // point (`npm/index.js`) also loads this bundle where there is no `window` — Node, a
    // bundler's server-side pass — and re-exports this registry as named exports.
    js("globalThis")["sceneview"] = api

    console.log("SceneView Web v$SCENEVIEW_VERSION loaded")
}

// --- JS-callable bridge functions ---
// These use explicit types that map cleanly to JavaScript

fun jsCreateViewer(canvasId: String): Promise<SceneViewJS> {
    return createViewerImpl(canvasId, autoRotate = true, cameraControls = true)
}

fun jsCreateViewerAutoRotate(canvasId: String, autoRotate: Boolean): Promise<SceneViewJS> {
    return createViewerImpl(canvasId, autoRotate = autoRotate, cameraControls = true)
}

fun jsCreateViewerFull(
    canvasId: String,
    autoRotate: Boolean,
    cameraControls: Boolean,
    cameraX: Double,
    cameraY: Double,
    cameraZ: Double,
    fov: Double,
    lightIntensity: Double
): Promise<SceneViewJS> {
    return createViewerImpl(canvasId, autoRotate, cameraControls, cameraX, cameraY, cameraZ, fov, lightIntensity)
}

/**
 * Resolves with the viewer once its initial model and resources have loaded.
 * A failed model load rejects with the same error as `loadModel`. Its `viewer` can retry or be disposed.
 */
fun jsModelViewer(canvasId: String, modelUrl: String): Promise<SceneViewJS> =
    jsModelViewerAutoRotate(canvasId, modelUrl, autoRotate = true)

/** Like [jsModelViewer], with explicit auto-rotation. */
fun jsModelViewerAutoRotate(canvasId: String, modelUrl: String, autoRotate: Boolean): Promise<SceneViewJS> {
    return createViewerImpl(canvasId, autoRotate = autoRotate, cameraControls = true).then { viewer ->
        viewer.loadModel(modelUrl).then(
            onFulfilled = { viewer },
            onRejected = { error ->
                error.asDynamic().viewer = viewer
                throw error
            },
        )
    }.unsafeCast<Promise<SceneViewJS>>() // JavaScript then adopts the load promise.
}

/**
 * `true` when [bytes] is a 3MF package — ZIP magic, then a `3D/3dmodel.model` part (#3482).
 *
 * Accepts an `ArrayBuffer` or any `ArrayBufferView` (`Uint8Array`, the `Int8Array` a
 * `File.arrayBuffer()` gives you once viewed, …). Returns `false` for anything else, never throws.
 * Detection only checks for the model part. [jsThreeMfToGlb] also checks its uncompressed size.
 */
fun jsIsThreeMf(bytes: dynamic): Boolean =
    asBytes(bytes)?.let(ThreeMfLoader::isThreeMf) ?: false

/**
 * Converts a 3MF to a self-contained GLB — metres, Y-up, flat-shaded, one material per 3MF colour
 * — and returns it as a `Uint8Array` (#3482).
 *
 * Accepts an `ArrayBuffer` or any `ArrayBufferView`. Throws for an unreadable 3MF or a model
 * part larger than 128 MiB after decompression, regardless of the downloaded archive size.
 * Handle conversion errors even if [jsIsThreeMf] returned `true`. It only detects the model part.
 */
fun jsThreeMfToGlb(bytes: dynamic): Uint8Array {
    val threeMf = asBytes(bytes)
        ?: throw IllegalArgumentException(
            "threeMfToGlb expects an ArrayBuffer or an ArrayBufferView (Uint8Array, …)",
        )
    return Uint8Array(ThreeMfLoader.toGlb(threeMf).toArrayBuffer())
}

/** Convert a print or mesh for a glTF-only renderer, including one running without WebAssembly. */
internal fun jsConvertMesh(bytes: dynamic, unit: String? = null): dynamic {
    val source = asBytes(bytes)
        ?: throw IllegalArgumentException("convertMesh expects an ArrayBuffer or an ArrayBufferView")
    val format = meshFormat(source)
    val result = js("({})")
    result.format = when (format) {
        ModelFormat.THREE_MF -> "3MF"
        ModelFormat.PLY_MESH -> "PLY"
        ModelFormat.STL, ModelFormat.OBJ -> format.name
        else -> throw IllegalArgumentException("Expected 3MF, STL, OBJ or a PLY mesh.")
    }
    result.glb = Uint8Array(ModelConverter.toGlb(source, format, meshUnit(unit)).toArrayBuffer())
    return result
}

/**
 * The bytes behind a JS value, or `null` when it is neither a buffer nor a view of one.
 *
 * Nothing is copied, and a view keeps the bytes it actually spans: `new Uint8Array(buf, 8, 4)` must
 * convert those four bytes, not the whole buffer.
 */
private fun asBytes(value: dynamic): ByteArray? = when {
    value == null || value == undefined -> null
    value is ArrayBuffer -> Int8Array(value as ArrayBuffer)
    js("ArrayBuffer.isView")(value) as Boolean ->
        Int8Array(value.buffer as ArrayBuffer, value.byteOffset as Int, value.byteLength as Int)
    else -> null
}?.unsafeCast<ByteArray>()

// --- Internal implementation ---

internal fun createViewerImpl(
    canvasId: String,
    autoRotate: Boolean,
    cameraControls: Boolean,
    cameraX: Double = 0.0,
    cameraY: Double = 1.5,
    cameraZ: Double = 5.0,
    fov: Double = 45.0,
    // Directional key-light intensity, in lux — read under the physically-based
    // default exposure (see CameraConfig). Lowered from 50_000: the previous
    // value paired with the broken `setExposureDirect(1.1)` blew models out to a
    // white blob (the /view Duck bug). Calibrated on the Khronos Duck.
    lightIntensity: Double = 15_000.0
): Promise<SceneViewJS> {
    val filament: dynamic = js("typeof Filament === 'undefined' ? null : Filament")
    if (jsTypeOf(filament?.init) != "function") {
        return Promise.reject(Throwable("Load filament.js before creating a viewer."))
    }
    val canvas = document.getElementById(canvasId) as? HTMLCanvasElement
        ?: return Promise.reject(Throwable("Canvas element '$canvasId' not found"))

    // Ensure canvas has physical pixel dimensions
    if (canvas.width == 0 || canvas.height == 0) {
        canvas.width = canvas.clientWidth
        canvas.height = canvas.clientHeight
    }

    return Promise { resolve, reject ->
        SceneView.create(
            canvas = canvas,
            configure = {
                camera {
                    eye(cameraX, cameraY, cameraZ)
                    target(0.0, 0.0, 0.0)
                    fov(fov)
                }
                light(defaultMainLightConfig(lightIntensity))
                autoRotate(autoRotate)
                cameraControls(cameraControls)
            },
            // Init runs async inside Filament's `init` callback, so a crash there never reaches
            // this executor: without this hook the Promise would hang.
            onError = reject,
            onReady = { sceneView ->
                sceneView.startRendering()

                // #2048: no `window` resize listener here. SceneView's render loop already
                // auto-resizes when the canvas CSS size changes (`autoResize = true`) and does it
                // correctly — it also updates the Filament viewport + projection, which a bare
                // `canvas.width/height` mutation does not. A `window`-scoped listener would also
                // leak: it captures `canvas` and is untracked, so `dispose()` cannot detach it
                // (same class of bug as #1698).

                val viewer = SceneViewJS()
                viewer.attach(sceneView)
                resolve(viewer)
            }
        )
    }
}
