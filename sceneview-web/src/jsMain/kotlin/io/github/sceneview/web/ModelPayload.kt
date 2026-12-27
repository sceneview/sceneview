package io.github.sceneview.web

import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.core.ply.PlyLoader
import io.github.sceneview.core.stl.StlLoader
import io.github.sceneview.core.threemf.ThreeMfLoader
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array
import org.w3c.fetch.Response
import kotlin.coroutines.cancellation.CancellationException
import kotlin.js.Promise

// Webpack resolves the reader beside the script or lets the app's bundler split it out.
@JsModule("sceneview-mesh-loader")
@JsNonModule
private external fun loadMeshReader(): Promise<MeshReader>

private external interface MeshReader {
    fun convertMesh(bytes: ByteArray, format: String, unit: String): ByteArray
}

private fun modelPath(url: String) = url.substringBefore('?').substringBefore('#')

/** Skip an oversized download when the server identifies it. The readers still check the actual bytes. */
internal fun readModelBytes(response: Response, url: String, controller: dynamic): Promise<ArrayBuffer> {
    val size = response.headers.get("Content-Length")?.toDoubleOrNull() ?: return response.arrayBuffer()
    val type = response.headers.get("Content-Type")?.substringBefore(';')?.lowercase()
    val format = if (type?.startsWith("model/") == true) {
        type.removePrefix("model/")
    } else {
        modelPath(url).substringAfterLast('.', "").lowercase()
    }
    val limit = when (format) {
        "stl" -> StlLoader.DEFAULT_MAX_BYTES
        "ply" -> PlyLoader.DEFAULT_MAX_BYTES
        else -> return response.arrayBuffer()
    }
    if (size <= limit) return response.arrayBuffer()
    controller.abort()
    return Promise.reject(IllegalArgumentException("${format.uppercase()} input exceeds $limit bytes"))
}

/** Sniff the download through a view. Only the original glTF can have WebP or external resources. */
internal fun modelPayload(
    buffer: ArrayBuffer,
    url: String,
    unit: String? = null,
    signal: dynamic = null,
): Promise<ArrayBuffer> = Promise { resolve, reject ->
    checkActive(signal)
    val bytes = Int8Array(buffer).unsafeCast<ByteArray>()
    val format = modelFormat(bytes, modelPath(url))
    when (format) {
        ModelFormat.GLB, ModelFormat.GLTF -> WebPTextureTranscoder.transcode(buffer)
        else -> meshToGlb(bytes, format, unit, signal)
    }.then(resolve, reject)
}

/** Also usable without a Filament instance, for example in the MCP widget. */
internal fun jsConvertMesh(
    bytes: dynamic,
    unit: String? = null,
    signal: dynamic = null,
): Promise<dynamic> = Promise { resolve, reject ->
    checkActive(signal)
    val source = asBytes(bytes)
        ?: throw IllegalArgumentException("convertMesh expects an ArrayBuffer or an ArrayBufferView")
    val format = modelFormat(source, null)
    meshToGlb(source, format, unit, signal).then({ buffer ->
        val result = js("({})")
        result.format = format.meshName
        result.glb = Uint8Array(buffer)
        resolve(result)
    }, reject)
}

private fun modelFormat(bytes: ByteArray, fileName: String?): ModelFormat = try {
    ModelFormat.sniff(fileName, bytes)
} catch (e: UnsupportedModelFormat) {
    throw IllegalArgumentException(
        "Unrecognized or damaged model. Export it again as GLB, glTF, 3MF, STL, OBJ or a PLY mesh.", e,
    )
}

private fun checkActive(signal: dynamic) {
    if (signal?.aborted == true) throw CancellationException("Model load cancelled")
}

private fun meshToGlb(
    bytes: ByteArray,
    format: ModelFormat,
    unit: String?,
    signal: dynamic,
): Promise<ArrayBuffer> = Promise { resolve, reject ->
    when (format) {
        ModelFormat.THREE_MF -> resolve(ThreeMfLoader.toGlb(bytes).toArrayBuffer())
        ModelFormat.STL, ModelFormat.OBJ, ModelFormat.PLY_MESH -> loadMeshReader().then { reader ->
            // import() is shared across loads and can finish after this viewer is gone.
            checkActive(signal)
            reader.convertMesh(bytes, format.meshName, unit ?: "mm").toArrayBuffer()
        }.then(resolve, reject)
        ModelFormat.PLY_SPLAT, ModelFormat.SPZ, ModelFormat.SPLAT ->
            throw IllegalArgumentException("This is a Gaussian splat scan. Use viewer.addSplatNode(url) to open it.")
        else -> throw IllegalArgumentException("Expected 3MF, STL, OBJ or a PLY mesh.")
    }
}

private val ModelFormat.meshName: String
    get() = when (this) {
        ModelFormat.THREE_MF -> "3MF"
        ModelFormat.PLY_MESH -> "PLY"
        else -> name
    }

/** Kotlin/JS ByteArray is an Int8Array. Slice only if this view covers part of its backing buffer. */
internal fun ByteArray.toArrayBuffer(): ArrayBuffer {
    val view = unsafeCast<Int8Array>()
    return if (view.byteOffset == 0 && view.length == view.buffer.byteLength) {
        view.buffer
    } else {
        view.buffer.slice(view.byteOffset, view.byteOffset + view.length)
    }
}
