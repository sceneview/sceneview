package io.github.sceneview.web

import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.core.model.UnsupportedModelFormat
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array

/** A typed-array view of the download. No copy, even for a large GLB or binary STL. */
internal fun modelPayload(buffer: ArrayBuffer, unit: ModelUnit? = null): ArrayBuffer {
    val bytes = Int8Array(buffer).unsafeCast<ByteArray>()
    val format = meshFormat(bytes)
    // Keep JSON glTF intact, including the relative URIs its resource loader will resolve.
    if (format == ModelFormat.GLB || format == ModelFormat.GLTF) return buffer
    if (unit == null && format != ModelFormat.THREE_MF) {
        console.info(
            "SceneView: assuming millimeters for this mesh. " +
                "Pass \"cm\", \"m\" or \"in\" to loadModel or addModelNode to change units."
        )
    }
    return ModelConverter.toGlb(bytes, format, unit).toArrayBuffer()
}

internal fun meshFormat(bytes: ByteArray): ModelFormat {
    val format = try {
        ModelFormat.sniff(null, bytes)
    } catch (e: UnsupportedModelFormat) {
        throw IllegalArgumentException("Unrecognized or damaged model. Expected GLB, glTF, 3MF, STL, OBJ or a PLY mesh.", e)
    }
    require(format != ModelFormat.PLY_SPLAT && format != ModelFormat.SPZ) {
        "This is a Gaussian splat scan. Use viewer.addSplatNode(url) to open it."
    }
    return format
}

internal fun meshUnit(unit: String?): ModelUnit? = when (unit) {
    null -> null
    "mm" -> ModelUnit.Millimeters
    "cm" -> ModelUnit.Centimeters
    "m" -> ModelUnit.Meters
    "in" -> ModelUnit.Inches
    else -> throw IllegalArgumentException("Unknown model unit. Use mm, cm, m or in.")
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
