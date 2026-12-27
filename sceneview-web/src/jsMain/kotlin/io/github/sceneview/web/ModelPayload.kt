package io.github.sceneview.web

import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.UnsupportedModelFormat
import io.github.sceneview.core.threemf.ThreeMfLoader
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array
import kotlin.js.Promise

// The published script retains a relative import(), cached by the browser or bundler.
@JsModule("sceneview-mesh-loader")
@JsNonModule
private external fun loadMeshReader(): Promise<MeshReader>

private external interface MeshReader {
    fun convertMesh(bytes: ByteArray, format: String, unit: String): ByteArray
}

/** Sniff the download through a view. Only the original glTF can have WebP or external resources. */
internal fun modelPayload(buffer: ArrayBuffer, url: String, unit: String? = null): Promise<ArrayBuffer> {
    val bytes = Int8Array(buffer).unsafeCast<ByteArray>()
    val format = modelFormat(bytes, url.substringBefore('?').substringBefore('#'))
    return when (format) {
        ModelFormat.GLB, ModelFormat.GLTF -> WebPTextureTranscoder.transcode(buffer)
        else -> meshToGlb(bytes, format, unit)
    }
}

/** Also usable without a Filament instance, for example in the MCP widget. */
internal fun jsConvertMesh(bytes: dynamic, unit: String? = null): Promise<dynamic> = Promise { resolve, reject ->
    val source = asBytes(bytes)
        ?: throw IllegalArgumentException("convertMesh expects an ArrayBuffer or an ArrayBufferView")
    val format = modelFormat(source, null)
    meshToGlb(source, format, unit).then({ buffer ->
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

private fun meshToGlb(bytes: ByteArray, format: ModelFormat, unit: String?): Promise<ArrayBuffer> =
    when (format) {
        ModelFormat.THREE_MF -> Promise.resolve(ThreeMfLoader.toGlb(bytes).toArrayBuffer())
        ModelFormat.STL, ModelFormat.OBJ, ModelFormat.PLY_MESH -> loadMeshReader().then { reader ->
            reader.convertMesh(bytes, format.meshName, unit ?: "mm").toArrayBuffer()
        }
        ModelFormat.PLY_SPLAT, ModelFormat.SPZ, ModelFormat.SPLAT ->
            throw IllegalArgumentException("This is a Gaussian splat scan. Use viewer.addSplatNode(url) to open it.")
        else -> throw IllegalArgumentException("Expected 3MF, STL, OBJ or a PLY mesh.")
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
