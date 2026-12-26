package io.github.sceneview.core.splat

import io.github.sceneview.core.model.WHITESPACE
import kotlin.math.exp

/**
 * Parser for INRIA-style 3D Gaussian Splatting **PLY** files (graphdeco-inria/gaussian-splatting).
 *
 * The vertex element carries `x y z` (position), optional `nx ny nz` (normals, ignored), `f_dc_0..2`
 * (SH degree-0 DC color), optional `f_rest_*` (higher SH bands, ignored), `opacity`,
 * `scale_0..2` (log-scale) and `rot_0..3` (quaternion, **scalar-first `w, x, y, z`**).
 *
 * Only `format binary_little_endian 1.0` is supported. Property byte offsets are computed from the
 * header, so reordered properties and extra properties are handled without hardcoded offsets.
 * Activations applied to match [SplatCloud]: `scale = exp(log-scale)`, `color = 0.5 + SH_C0 * f_dc`
 * (clamped), `opacity = sigmoid(raw)`, quaternion reordered to `x, y, z, w` and normalized.
 */
internal object PlyParser {

    private class Property(val type: String, val offset: Int)

    fun parse(bytes: ByteArray): SplatCloud {
        val header = parseHeader(bytes)
        val position = listOf("x", "y", "z").map { header.require(it) }
        val dc = List(3) { header.require("f_dc_$it") }
        val opacity = header.require("opacity")
        val scale = List(3) { header.require("scale_$it") }
        // INRIA stores the quaternion scalar-first: rot_0 = w, rot_1 = x, rot_2 = y, rot_3 = z.
        val rotation = List(4) { header.require("rot_$it") }

        val count = header.vertexCount
        val stride = header.stride
        val needed = header.dataStart.toLong() + count.toLong() * stride
        if (needed > bytes.size) {
            splatError("PLY: binary data truncated (need $needed bytes, have ${bytes.size})")
        }

        val positions = FloatArray(count * 3)
        val scales = FloatArray(count * 3)
        val rotations = FloatArray(count * 4)
        val colors = FloatArray(count * 3)
        val opacities = FloatArray(count)

        for (i in 0 until count) {
            val base = header.dataStart + i * stride
            for (axis in 0 until 3) {
                positions[i * 3 + axis] = readProperty(bytes, base, position[axis])
                scales[i * 3 + axis] = exp(readProperty(bytes, base, scale[axis]))
                colors[i * 3 + axis] = SplatMath.dcToLinearColor(readProperty(bytes, base, dc[axis]))
            }
            for (axis in 0 until 4) rotations[i * 4 + axis] = readProperty(bytes, base, rotation[(axis + 1) % 4])
            SplatMath.normalizeQuaternion(rotations, i * 4)
            opacities[i] = SplatMath.sigmoid(readProperty(bytes, base, opacity))
        }
        return SplatCloud(count, positions, scales, rotations, colors, opacities)
    }

    private class Header(
        val vertexCount: Int,
        val stride: Int,
        val dataStart: Int,
        private val props: Map<String, Property>,
    ) {
        fun require(name: String): Property = props[name] ?: splatError("PLY: missing required property '$name'")
    }

    private fun parseHeader(bytes: ByteArray): Header {
        var pos = 0
        var sawPly = false
        var format: String? = null
        var vertexCount = -1
        var currentElement: String? = null
        val vertexProps = HashMap<String, Property>()
        var runningOffset = 0
        var sawEndHeader = false

        while (!sawEndHeader) {
            val lineStart = pos
            while (pos < bytes.size && bytes[pos].toInt() != '\n'.code) pos++
            if (pos >= bytes.size) splatError("PLY: header not terminated (no end_header)")
            var lineEnd = pos
            if (lineEnd > lineStart && bytes[lineEnd - 1].toInt() == '\r'.code) lineEnd--
            val line = bytes.decodeToString(lineStart, lineEnd).trim()
            pos++ // consume '\n'

            // A blank header line matches no case below and is simply skipped.
            val tokens = line.split(WHITESPACE)
            when (tokens[0]) {
                "ply" -> sawPly = true
                "format" -> format = tokens.getOrNull(1)
                "comment", "obj_info" -> Unit
                "element" -> {
                    currentElement = tokens.getOrNull(1)
                    if (currentElement == "vertex") {
                        vertexCount = tokens.getOrNull(2)?.toIntOrNull()
                            ?: splatError("PLY: invalid vertex count in '$line'")
                    }
                }
                "property" -> if (currentElement == "vertex") {
                    if (tokens.getOrNull(1) == "list") {
                        splatError("PLY: list properties are unsupported in the vertex element")
                    }
                    if (tokens.size < 3) splatError("PLY: malformed property line '$line'")
                    val (_, type, name) = tokens
                    vertexProps[name] = Property(type, runningOffset)
                    runningOffset += typeSize(type)
                }
                "end_header" -> sawEndHeader = true
            }
        }

        if (!sawPly) splatError("PLY: missing 'ply' magic")
        if (format == null) splatError("PLY: missing format line")
        if (format != "binary_little_endian") {
            splatError("PLY: only 'binary_little_endian' is supported, got '$format'")
        }
        if (vertexCount < 0) splatError("PLY: missing 'element vertex' declaration")
        return Header(vertexCount, runningOffset, pos, vertexProps)
    }

    private fun readProperty(bytes: ByteArray, base: Int, p: Property): Float {
        val at = base + p.offset
        return when (p.type) {
            "float", "float32" -> readLeFloat(bytes, at)
            "double", "float64" -> readLeDouble(bytes, at).toFloat()
            "char", "int8" -> bytes[at].toFloat()
            "uchar", "uint8" -> (bytes[at].toInt() and 0xFF).toFloat()
            "short", "int16" -> readLe16Signed(bytes, at).toFloat()
            "ushort", "uint16" -> readLe16(bytes, at).toFloat()
            "int", "int32" -> readLe32(bytes, at).toFloat()
            "uint", "uint32" -> (readLe32(bytes, at).toLong() and 0xFFFFFFFFL).toFloat()
            else -> splatError("PLY: unsupported property type '${p.type}'")
        }
    }

    private fun typeSize(type: String): Int = when (type) {
        "char", "int8", "uchar", "uint8" -> 1
        "short", "int16", "ushort", "uint16" -> 2
        "int", "int32", "uint", "uint32", "float", "float32" -> 4
        "double", "float64" -> 8
        else -> splatError("PLY: unsupported property type '$type'")
    }
}
