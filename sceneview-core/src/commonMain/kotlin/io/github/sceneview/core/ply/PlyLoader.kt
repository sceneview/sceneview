package io.github.sceneview.core.ply

import io.github.sceneview.core.model.WHITESPACE
import io.github.sceneview.core.splat.hasPrefix
import io.github.sceneview.core.threemf.FloatArrayBuilder
import io.github.sceneview.core.threemf.IntArrayBuilder
import io.github.sceneview.core.threemf.ThreeMfGlb
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.core.threemf.addAreaNormal
import io.github.sceneview.core.threemf.writeUnitNormal
import kotlin.math.sqrt

/** Pure-Kotlin ASCII and binary PLY reader for Android, Apple and web. */
object PlyLoader {
    const val DEFAULT_MAX_BYTES: Int = 32 * 1024 * 1024
    const val DEFAULT_MAX_VERTICES: Int = 1_000_000
    const val DEFAULT_MAX_TRIANGLES: Int = 1_000_000

    /** Cheap signature check. Validation is performed by [parse]. */
    fun isPly(bytes: ByteArray): Boolean =
        bytes.hasPrefix("ply\n") || bytes.hasPrefix("ply\r\n")

    /** Parse vertices and fan-triangulated faces, assuming millimetres when PLY declares no unit. */
    fun parse(
        bytes: ByteArray,
        unit: ThreeMfUnit = ThreeMfUnit.MILLIMETER,
        maxVertices: Int = DEFAULT_MAX_VERTICES,
        maxTriangles: Int = DEFAULT_MAX_TRIANGLES,
        maxBytes: Int = DEFAULT_MAX_BYTES
    ): PlyModel {
        if (maxVertices <= 0 || maxTriangles <= 0 || maxBytes <= 0) plyError("PLY limits must be positive")
        if (bytes.size > maxBytes) plyError("PLY input exceeds $maxBytes bytes")
        if (!isPly(bytes)) plyError("PLY header must start with ply")
        val header = readHeader(bytes)
        for (name in listOf("vertex", "face")) {
            if (header.elements.count { it.name == name } > 1) plyError("PLY declares $name more than once")
        }
        val vertexElement = header.elements.firstOrNull { it.name == "vertex" }
            ?: plyError("PLY has no vertex element")
        val faceElement = header.elements.firstOrNull { it.name == "face" }
            ?: plyError("PLY has no face element")
        if (vertexElement.count > maxVertices) plyError("PLY exceeds $maxVertices vertices")
        val builder = PlyBuilder(vertexElement.count, maxTriangles, unit)
        val reader = PlyDataReader(bytes, header.dataOffset, header.format)
        for (element in header.elements) {
            when (element.name) {
                "vertex" -> repeat(element.count) { builder.addVertex(element, reader) }
                "face" -> repeat(element.count) { builder.addFace(element, reader) }
                else -> reader.skip(element)
            }
        }
        reader.finish()
        if (faceElement.count == 0) plyError("PLY contains no faces")
        return builder.build()
    }

    /** Convert PLY to a self-contained GLB, scaling the caller-selected [unit] to metres. */
    fun toGlb(
        bytes: ByteArray,
        unit: ThreeMfUnit = ThreeMfUnit.MILLIMETER,
        maxVertices: Int = DEFAULT_MAX_VERTICES,
        maxTriangles: Int = DEFAULT_MAX_TRIANGLES,
        maxBytes: Int = DEFAULT_MAX_BYTES
    ): ByteArray {
        val model = parse(bytes, unit, maxVertices, maxTriangles, maxBytes)
        return ThreeMfGlb.encodeIndexed(
            model.positions,
            model.indices,
            model.normals,
            unit.meters,
            model.colors,
            "SceneView PLY loader",
            "ply"
        )
    }
}

private enum class PlyFormat { ASCII, LITTLE_ENDIAN, BIG_ENDIAN }

private enum class PlyType(val bytes: Int, val floating: Boolean = false) {
    INT8(1), UINT8(1), INT16(2), UINT16(2), INT32(4), UINT32(4), FLOAT32(4, true), FLOAT64(8, true)
}

private class PlyProperty(val name: String, val type: PlyType, val countType: PlyType? = null)
private class PlyElement(val name: String, val count: Int) {
    val properties = ArrayList<PlyProperty>()
}
private class PlyHeader(val format: PlyFormat, val elements: List<PlyElement>, val dataOffset: Int)

private fun readHeader(bytes: ByteArray): PlyHeader {
    var at = 0
    var format: PlyFormat? = null
    val elements = ArrayList<PlyElement>()
    while (at < bytes.size) {
        val end = bytes.lineEnd(at)
        val line = bytes.decodeToString(at, end).trimEnd('\r')
        at = if (end < bytes.size) end + 1 else end
        val words = line.splitWhitespace()
        when (words.firstOrNull()) {
            "ply", "comment", "obj_info" -> Unit
            "format" -> {
                if (words.size != 3 || words[2] != "1.0") plyError("Unsupported PLY format line")
                format = when (words[1]) {
                    "ascii" -> PlyFormat.ASCII
                    "binary_little_endian" -> PlyFormat.LITTLE_ENDIAN
                    "binary_big_endian" -> PlyFormat.BIG_ENDIAN
                    else -> plyError("Unsupported PLY encoding ${words[1]}")
                }
            }
            "element" -> {
                if (words.size != 3) plyError("Malformed PLY element")
                val count = words[2].toIntOrNull()?.takeIf { it >= 0 } ?: plyError("Invalid PLY element count")
                elements += PlyElement(words[1], count)
            }
            "property" -> parseProperty(words).let { elements.lastOrNull()?.properties?.add(it) }
            "end_header" -> return PlyHeader(format ?: plyError("PLY format is missing"), elements, at)
            else -> plyError("Unknown PLY header directive ${words.firstOrNull()}")
        }
    }
    plyError("PLY end_header is missing")
}

private fun parseProperty(words: List<String>): PlyProperty {
    if (words.getOrNull(1) == "list") {
        if (words.size != 5) plyError("Malformed PLY list property")
        return PlyProperty(words[4], plyType(words[3]), plyType(words[2]))
    }
    if (words.size != 3) plyError("Malformed PLY property")
    return PlyProperty(words[2], plyType(words[1]))
}

private fun plyType(name: String): PlyType = when (name) {
    "char", "int8" -> PlyType.INT8
    "uchar", "uint8" -> PlyType.UINT8
    "short", "int16" -> PlyType.INT16
    "ushort", "uint16" -> PlyType.UINT16
    "int", "int32" -> PlyType.INT32
    "uint", "uint32" -> PlyType.UINT32
    "float", "float32" -> PlyType.FLOAT32
    "double", "float64" -> PlyType.FLOAT64
    else -> plyError("Unsupported PLY property type $name")
}

private class PlyDataReader(
    private val bytes: ByteArray,
    private var at: Int,
    private val format: PlyFormat
) {
    fun scalar(type: PlyType): Double =
        if (format == PlyFormat.ASCII) token().toDoubleOrNull() ?: plyError("Invalid PLY number") else binary(type)

    fun integer(type: PlyType): Long {
        if (type.floating) plyError("PLY list count and indices must be integer")
        val value = scalar(type)
        if (value != value.toLong().toDouble()) plyError("Invalid PLY integer")
        return value.toLong()
    }

    /** How many values [property] has here: one, or the count a list starts with. */
    fun count(property: PlyProperty): Int {
        val count = integer(property.countType ?: return 1)
        if (count < 0) plyError("Invalid PLY list count")
        val itemBytes = if (format == PlyFormat.ASCII) 1 else property.type.bytes
        if (count > (bytes.size - at) / itemBytes) plyError("Truncated PLY body")
        return count.toInt()
    }

    fun skip(property: PlyProperty) = repeat(count(property)) { scalar(property.type) }

    fun skip(element: PlyElement) {
        if (element.properties.isEmpty()) return // No bytes to read, whatever the count says.
        repeat(element.count) { for (property in element.properties) skip(property) }
    }

    fun finish() {
        if (format == PlyFormat.ASCII) skipWhitespace()
        if (at != bytes.size) plyError("Unexpected data after PLY body")
    }

    private fun skipWhitespace() {
        while (at < bytes.size && bytes[at].toInt().toChar().isWhitespace()) at++
    }

    private fun token(): String {
        skipWhitespace()
        if (at == bytes.size) plyError("Truncated PLY body")
        val start = at
        while (at < bytes.size && !bytes[at].toInt().toChar().isWhitespace()) at++
        if (at - start > 128) plyError("PLY token is too long")
        return bytes.decodeToString(start, at)
    }

    private fun binary(type: PlyType): Double {
        if (at > bytes.size - type.bytes) plyError("Truncated PLY binary body")
        var bits = 0UL
        repeat(type.bytes) { index ->
            val source = if (format == PlyFormat.LITTLE_ENDIAN) at + index else at + type.bytes - 1 - index
            bits = bits or ((bytes[source].toULong() and 0xffUL) shl (index * 8))
        }
        at += type.bytes
        return when (type) {
            PlyType.INT8 -> bits.toByte().toDouble()
            PlyType.UINT8 -> bits.toUByte().toDouble()
            PlyType.INT16 -> bits.toShort().toDouble()
            PlyType.UINT16 -> bits.toUShort().toDouble()
            PlyType.INT32 -> bits.toInt().toDouble()
            PlyType.UINT32 -> bits.toUInt().toDouble()
            PlyType.FLOAT32 -> Float.fromBits(bits.toInt()).toDouble()
            PlyType.FLOAT64 -> Double.fromBits(bits.toLong())
        }
    }
}

private class PlyBuilder(
    private val declaredVertices: Int,
    private val maxTriangles: Int,
    private val unit: ThreeMfUnit
) {
    private val positions = FloatArrayBuilder(declaredVertices * 3)
    private val vertexNormals = FloatArrayBuilder(declaredVertices * 3)
    private val colors = FloatArrayBuilder(declaredVertices * 4)
    private val indices = IntArrayBuilder()
    private var hasNormals: Boolean? = null
    private var hasColors: Boolean? = null

    fun addVertex(element: PlyElement, reader: PlyDataReader) {
        val values = HashMap<String, Double>()
        for (property in element.properties) {
            if (property.countType != null) plyError("PLY vertex properties cannot be lists")
            values[property.name] = reader.scalar(property.type)
        }
        addPosition(values)
        addNormal(values)
        addColor(values)
    }

    fun addFace(element: PlyElement, reader: PlyDataReader) {
        var face: DoubleArray? = null
        for (property in element.properties) {
            if (property.name == "vertex_indices" || property.name == "vertex_index") {
                val count = reader.count(property)
                if (count - 2 > maxTriangles - indices.size / 3) plyError("PLY exceeds $maxTriangles triangles")
                face = DoubleArray(count) { reader.scalar(property.type) }
            } else {
                reader.skip(property)
            }
        }
        val vertices = face ?: plyError("PLY face has no vertex_indices property")
        if (vertices.size < 3) plyError("PLY face must contain at least three vertices")
        for (corner in 1 until vertices.lastIndex) {
            addIndex(vertices[0])
            addIndex(vertices[corner])
            addIndex(vertices[corner + 1])
        }
    }

    fun build(): PlyModel {
        if (positions.size / 3 != declaredVertices) plyError("PLY vertex count mismatch")
        val points = positions.toArray()
        val triangles = indices.toArray()
        val normals = if (hasNormals == true) {
            indexedNormals(vertexNormals.toArray(), triangles)
        } else {
            smoothNormals(points, triangles)
        }
        return PlyModel(points, triangles, normals, colors.toArray().takeIf { hasColors == true }, unit)
    }

    private fun addPosition(values: Map<String, Double>) {
        for (name in listOf("x", "y", "z")) {
            val value = values[name]?.toFloat() ?: plyError("PLY vertex is missing $name")
            if (!value.isFinite()) plyError("PLY position must be finite")
            if (!(value * unit.meters).isFinite()) plyError("PLY position overflows in metres")
            positions.add(if (value == 0f) 0f else value)
        }
    }

    private fun addNormal(values: Map<String, Double>) {
        hasNormals = values.supply(listOf("nx", "ny", "nz"), "normal", hasNormals)
        if (hasNormals == true) {
            val x = values.getValue("nx")
            val y = values.getValue("ny")
            val z = values.getValue("nz")
            val length = sqrt(x * x + y * y + z * z)
            if (length == 0.0 || !length.isFinite()) plyError("PLY normal must be finite and non-zero")
            vertexNormals.add((x / length).toFloat())
            vertexNormals.add((y / length).toFloat())
            vertexNormals.add((z / length).toFloat())
        }
    }

    private fun addColor(values: Map<String, Double>) {
        hasColors = values.supply(listOf("red", "green", "blue"), "colour", hasColors)
        if (hasColors == true) {
            for (name in listOf("red", "green", "blue", "alpha")) {
                val value = values[name] ?: 255.0
                if (value < 0.0 || value > 255.0) plyError("PLY colour must be in 0..255")
                colors.add((value / 255.0).toFloat())
            }
        }
    }

    /** True when all of [names] are here, false when none is; vertices must agree with [earlier] ones. */
    private fun Map<String, Double>.supply(names: List<String>, what: String, earlier: Boolean?): Boolean {
        val found = names.count { it in this }
        if (found != 0 && found != names.size) plyError("PLY vertex $what is incomplete")
        if (earlier != null && earlier != (found != 0)) plyError("Inconsistent PLY vertex ${what}s")
        return found != 0
    }

    private fun addIndex(value: Double) {
        if (value != value.toLong().toDouble()) plyError("Invalid PLY vertex index")
        val index = value.toLong()
        if (index < 0 || index >= declaredVertices) plyError("PLY vertex index out of range")
        indices.add(index.toInt())
    }

    private fun indexedNormals(normals: FloatArray, triangles: IntArray): FloatArray =
        FloatArray(triangles.size * 3) { at ->
            normals[triangles[at / 3] * 3 + at % 3]
        }

    private fun smoothNormals(points: FloatArray, triangles: IntArray): FloatArray {
        val sums = DoubleArray(points.size)
        for (at in triangles.indices step 3) {
            addAreaNormal(points, triangles[at] * 3, triangles[at + 1] * 3, triangles[at + 2] * 3, sums)
        }
        return FloatArray(triangles.size * 3).also { out ->
            for (corner in triangles.indices) {
                val sum = triangles[corner] * 3
                writeUnitNormal(out, corner * 3, sums[sum], sums[sum + 1], sums[sum + 2])
            }
        }
    }
}

private fun ByteArray.lineEnd(start: Int): Int {
    var at = start
    while (at < size && this[at] != '\n'.code.toByte()) at++
    return at
}

private fun String.splitWhitespace(): List<String> = trim().split(WHITESPACE).filter { it.isNotEmpty() }
