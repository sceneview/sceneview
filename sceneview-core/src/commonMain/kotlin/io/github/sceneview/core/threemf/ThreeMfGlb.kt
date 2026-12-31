package io.github.sceneview.core.threemf

import io.github.sceneview.math.srgbToLinear
import kotlin.math.pow

/**
 * Encodes a parsed [ThreeMfModel] as a self-contained **GLB** (binary glTF 2.0) byte array.
 *
 * Three conversions happen here, and each is a correctness requirement, not a preference:
 * - **Units.** 3MF is a manufacturing format carrying real-world size; glTF is metres. The root
 *   node scales by [ThreeMfUnit.meters], so a 60 mm print is 0.06 units — the size AR placement
 *   needs to be believable.
 * - **Axes.** 3MF is Z-up (the printer's build plate); glTF is Y-up. The root node rotates −90°
 *   about X, so the print stands upright instead of lying on its back.
 * - **Normals.** 3MF stores none. Faces are de-indexed and given per-face normals: flat shading is
 *   the honest look for a print — a smoothed normal would round over the facets the slicer will
 *   actually extrude.
 */
internal object ThreeMfGlb {

    fun encode(model: ThreeMfModel): ByteArray {
        val builder = GltfBuilder()
        builder.addRootNode(model)
        return builder.toGlb()
    }

    /**
     * Indexed path for STL and PLY: vertices are split only at (position, normal) seams, for glTF's
     * single index stream. Units are baked into positions and axes kept (neither declares an up axis).
     */
    fun encodeIndexed(
        positions: FloatArray,
        indices: IntArray,
        cornerNormals: FloatArray,
        meters: Float,
        colors: FloatArray?,
        generator: String,
        nodeName: String
    ): ByteArray {
        val builder = GltfBuilder(generator)
        builder.addIndexedMesh(positions, indices, cornerNormals, meters, colors, nodeName)
        return builder.toGlb()
    }

    private data class NormalVertex(val position: Int, val x: Float, val y: Float, val z: Float)

    internal class GltfBuilder(private val generator: String = Generator) {
        private val bin = ByteArrayBuilder()
        private val bufferViews = ArrayList<String>()
        private val accessors = ArrayList<String>()
        private val meshes = ArrayList<String>()
        private val nodes = ArrayList<String>()
        private val materials = ArrayList<String>()

        /** 3MF object id → glTF mesh index, so an object instanced twice is stored once. */
        private val meshIndexByObject = HashMap<Int, Int>()

        /** Packed colour → glTF material index. */
        private val materialIndexByColor = HashMap<Int, Int>()

        /** Shared assembly for Y-up formats: one named mesh/node per group, then a scaled root. */
        fun addMesh(name: String, primitives: List<String>) {
            meshes += """{"name":${name.toJsonString()},"primitives":${primitives.joinToString(",", "[", "]")}}"""
            nodes += """{"name":${name.toJsonString()},"mesh":${meshes.size - 1}}"""
        }

        fun addScaledRoot(name: String, scale: Float) {
            val children = nodes.indices.joinToString(",", "[", "]")
            val scaleJson = floatArrayOf(scale, scale, scale).toJsonArray()
            nodes += """{"name":${name.toJsonString()},"scale":$scaleJson,"children":$children}"""
        }

        /** Positions and supplied normals are already de-indexed; UVs are optional VEC2 values. */
        fun addPrimitive(positions: FloatArray, normals: FloatArray, uv: FloatArray?, material: Int): String {
            val position = addFloatAccessor(positions, withBounds = true)
            val normal = addFloatAccessor(normals, withBounds = false)
            val texture = uv?.let { ",\"TEXCOORD_0\":" + addFloatAccessor(it, false, 2) }.orEmpty()
            return """{"attributes":{"POSITION":$position,"NORMAL":$normal$texture},"material":$material}"""
        }

        fun addRootNode(model: ThreeMfModel) {
            val children = model.items.mapNotNull { item ->
                model.objectsById[item.objectId]?.let { addNode(model, it, item.transform) }
            }
            if (children.isEmpty()) threeMfError("3MF <build> references no printable object")
            val scale = model.unit.meters
            // Column-major: X keeps its axis, 3MF's Y becomes glTF's −Z, 3MF's Z becomes glTF's Y.
            val root = floatArrayOf(
                scale, 0f, 0f, 0f,
                0f, 0f, -scale, 0f,
                0f, scale, 0f, 0f,
                0f, 0f, 0f, 1f
            )
            nodes += """{"name":"3mf","matrix":${root.toJsonArray()},""" +
                """"children":${children.joinToString(",", "[", "]")}}"""
        }

        fun addIndexedMesh(
            source: FloatArray,
            indices: IntArray,
            cornerNormals: FloatArray,
            meters: Float,
            sourceColors: FloatArray?,
            nodeName: String
        ) {
            val vertices = HashMap<NormalVertex, Int>()
            val positions = FloatArrayBuilder()
            val normals = FloatArrayBuilder()
            val colors = FloatArrayBuilder()
            val renderIndices = IntArray(indices.size)
            for (corner in indices.indices) {
                val at = corner * 3
                val key = NormalVertex(
                    indices[corner], cornerNormals[at], cornerNormals[at + 1], cornerNormals[at + 2]
                )
                renderIndices[corner] = vertices.getOrPut(key) {
                    val index = positions.size / 3
                    repeat(3) { axis ->
                        positions.add(source[key.position * 3 + axis] * meters)
                        normals.add(cornerNormals[at + axis])
                    }
                    if (sourceColors != null) repeat(4) { colors.add(sourceColors[key.position * 4 + it]) }
                    index
                }
            }
            val positionAccessor = addFloatAccessor(positions.toArray(), withBounds = true)
            val normalAccessor = addFloatAccessor(normals.toArray(), withBounds = false)
            val colorAttribute =
                if (sourceColors == null) "" else ",\"COLOR_0\":" + addFloatAccessor(colors.toArray(), false, 4)
            val indexAccessor = addIndexAccessor(renderIndices)
            meshes += """{"primitives":[{"attributes":{"POSITION":$positionAccessor,""" +
                """"NORMAL":$normalAccessor$colorAttribute},""" +
                """"indices":$indexAccessor,"material":${materialIndex(NoColor)}}]}"""
            nodes += """{"name":${nodeName.toJsonString()},"mesh":0}"""
        }

        private fun addIndexAccessor(indices: IntArray): Int {
            val byteOffset = bin.size
            for (index in indices) bin.addIntLe(index)
            return addAccessor(byteOffset, ELEMENT_ARRAY_BUFFER, UNSIGNED_INT, indices.size, "SCALAR")
        }

        /** The bytes written to [bin] since [byteOffset], as one buffer view and its accessor. */
        private fun addAccessor(
            byteOffset: Int, target: Int, componentType: Int, count: Int, type: String, bounds: String = ""
        ): Int {
            bufferViews += """{"buffer":0,"byteOffset":$byteOffset,""" +
                """"byteLength":${bin.size - byteOffset},"target":$target}"""
            accessors += """{"bufferView":${bufferViews.size - 1},"componentType":$componentType,""" +
                """"count":$count,"type":"$type"$bounds}"""
            return accessors.size - 1
        }

        /** Emits the node for [object3mf] placed by [transform], recursing into its components. */
        private fun addNode(
            model: ThreeMfModel,
            object3mf: ThreeMfObject,
            transform: FloatArray,
            depth: Int = 0
        ): Int? {
            if (depth > MAX_COMPONENT_DEPTH) {
                threeMfError("3MF component nesting exceeds $MAX_COMPONENT_DEPTH levels (cycle?)")
            }
            val meshIndex = object3mf.mesh?.let { meshIndex(object3mf, it) }
            val children = object3mf.components.mapNotNull { component ->
                model.objectsById[component.objectId]
                    ?.let { addNode(model, it, component.transform, depth + 1) }
            }
            if (meshIndex == null && children.isEmpty()) return null
            val fields = ArrayList<String>(4)
            object3mf.name?.let { fields += """"name":${it.toJsonString()}""" }
            fields += """"matrix":${transform.toJsonArray()}"""
            meshIndex?.let { fields += """"mesh":$it""" }
            if (children.isNotEmpty()) {
                fields += """"children":${children.joinToString(",", "[", "]")}"""
            }
            nodes += fields.joinToString(",", "{", "}")
            return nodes.size - 1
        }

        private fun meshIndex(object3mf: ThreeMfObject, mesh: ThreeMfMesh): Int =
            meshIndexByObject.getOrPut(object3mf.id) {
                val primitives = groupByColor(mesh, object3mf.color).map { (color, triangles) ->
                    primitive(mesh, triangles, color)
                }
                meshes += """{"primitives":${primitives.joinToString(",", "[", "]")}}"""
                meshes.size - 1
            }

        /**
         * Split a mesh's triangles by resolved colour. glTF carries colour on the material, and a
         * primitive has exactly one material — so one primitive per distinct colour is the whole of
         * 3MF's per-triangle colouring, expressed natively.
         */
        private fun groupByColor(mesh: ThreeMfMesh, objectColor: Int): List<Pair<Int, IntArray>> {
            val colors = mesh.triangleColors
                ?: return listOf(objectColor to IntArray(mesh.triangleCount) { it })
            val groups = LinkedHashMap<Int, IntArrayBuilder>()
            for (triangle in 0 until mesh.triangleCount) {
                val color = colors.getOrElse(triangle) { objectColor }
                groups.getOrPut(color) { IntArrayBuilder() }.add(triangle)
            }
            return groups.map { (color, triangles) -> color to triangles.toArray() }
        }

        /** One glTF primitive: de-indexed positions + flat normals for [triangles]. */
        private fun primitive(mesh: ThreeMfMesh, triangles: IntArray, color: Int): String {
            val positions = FloatArray(triangles.size * 9)
            val normals = FloatArray(triangles.size * 9)
            fillFlatShaded(mesh, triangles, positions, normals)
            return addPrimitive(positions, normals, uv = null, materialIndex(color))
        }

        private fun addFloatAccessor(values: FloatArray, withBounds: Boolean, components: Int = 3): Int {
            val byteOffset = bin.size
            for (value in values) bin.addFloatLe(value)
            val bounds = if (withBounds) boundsJson(values) else ""
            return addAccessor(byteOffset, ARRAY_BUFFER, FLOAT, values.size / components, "VEC$components", bounds)
        }

        private fun materialIndex(color: Int): Int = materialIndexByColor.getOrPut(color) {
            val factor = if (color == NoColor) defaultBaseColor() else color.toLinearRgba()
            addMaterial(factor)
        }

        /** Linear RGBA factors also support OBJ's floating-point Kd and fully transparent black. */
        fun addMaterial(factor: FloatArray): Int {
            materials += """{"pbrMetallicRoughness":{"baseColorFactor":${factor.toJsonArray()},""" +
                """"metallicFactor":0,"roughnessFactor":$PrintRoughness},""" +
                // 3MF requires outward-facing counter-clockwise winding, but generated files often
                // get it wrong; a one-sided material would then render the print inside-out.
                """"doubleSided":true${alphaMode(factor[3])}}"""
            return materials.size - 1
        }

        private fun alphaMode(alpha: Float) = if (alpha < 1f) ""","alphaMode":"BLEND"""" else ""

        fun toGlb(): ByteArray = packGlb(buildJson().encodeToByteArray(), bin.toArray())

        private fun buildJson(): String = buildString {
            append("""{"asset":{"version":"2.0","generator":${generator.toJsonString()}},""")
            append(""""scene":0,"scenes":[{"nodes":[${nodes.size - 1}]}],""")
            append(""""nodes":${nodes.joinToString(",", "[", "]")},""")
            append(""""meshes":${meshes.joinToString(",", "[", "]")},""")
            append(""""materials":${materials.joinToString(",", "[", "]")},""")
            append(""""accessors":${accessors.joinToString(",", "[", "]")},""")
            append(""""bufferViews":${bufferViews.joinToString(",", "[", "]")},""")
            append(""""buffers":[{"byteLength":${bin.size}}]}""")
        }
    }

    /**
     * De-index [triangles] of [mesh] into [positions] and give each face its own normal.
     *
     * A degenerate triangle (zero-area, which slicers do emit) gets a `+Y` normal instead of a
     * `NaN` one — a single NaN vertex would otherwise blow up the whole primitive's bounding box
     * and make the model invisible.
     */
    private fun fillFlatShaded(
        mesh: ThreeMfMesh,
        triangles: IntArray,
        positions: FloatArray,
        normals: FloatArray
    ) {
        var out = 0
        for (triangle in triangles) {
            val base = triangle * 3
            val a = mesh.indices[base] * 3
            val b = mesh.indices[base + 1] * 3
            val c = mesh.indices[base + 2] * 3
            copyVertex(mesh.positions, a, positions, out)
            copyVertex(mesh.positions, b, positions, out + 3)
            copyVertex(mesh.positions, c, positions, out + 6)
            writeFaceNormal(mesh.positions, a, b, c, normals, out)
            out += 9
        }
    }

    private fun copyVertex(source: FloatArray, from: Int, target: FloatArray, to: Int) {
        target[to] = source[from]
        target[to + 1] = source[from + 1]
        target[to + 2] = source[from + 2]
    }

    private fun writeFaceNormal(
        source: FloatArray,
        a: Int,
        b: Int,
        c: Int,
        normals: FloatArray,
        at: Int
    ) {
        val ux = source[b] - source[a]
        val uy = source[b + 1] - source[a + 1]
        val uz = source[b + 2] - source[a + 2]
        val vx = source[c] - source[a]
        val vy = source[c + 1] - source[a + 1]
        val vz = source[c + 2] - source[a + 2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val length = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
        if (length > 0f && length.isFinite()) {
            nx /= length
            ny /= length
            nz /= length
        } else {
            nx = 0f
            ny = 1f
            nz = 0f
        }
        for (corner in 0 until 3) {
            normals[at + corner * 3] = nx
            normals[at + corner * 3 + 1] = ny
            normals[at + corner * 3 + 2] = nz
        }
    }

    /** The GLB container: 12-byte header, JSON chunk padded with spaces, then an optional BIN chunk. */
    fun packGlb(json: ByteArray, bin: ByteArray? = null): ByteArray {
        val binStart = 20 + padTo4(json.size)
        val out = ByteArray(if (bin == null) binStart else binStart + 8 + padTo4(bin.size))
        out.putIntLe(0, GLB_MAGIC)
        out.putIntLe(4, GLB_VERSION)
        out.putIntLe(8, out.size)
        out.putIntLe(12, padTo4(json.size))
        out.putIntLe(16, CHUNK_JSON)
        json.copyInto(out, 20)
        out.fill(' '.code.toByte(), 20 + json.size, binStart)
        if (bin != null) {
            out.putIntLe(binStart, padTo4(bin.size))
            out.putIntLe(binStart + 4, CHUNK_BIN)
            bin.copyInto(out, binStart + 8)
        }
        return out
    }

    private fun padTo4(size: Int) = (size + 3) and -4

    /** The `min` and `max` that glTF requires of the VEC3 POSITION accessor holding [values]. */
    private fun boundsJson(values: FloatArray): String {
        val low = FloatArray(3) { values.getOrElse(it) { 0f } }
        val high = low.copyOf()
        for (i in values.indices) {
            low[i % 3] = minOf(low[i % 3], values[i])
            high[i % 3] = maxOf(high[i % 3], values[i])
        }
        return ""","min":${low.toJsonArray()},"max":${high.toJsonArray()}"""
    }

    /** sRGB `0xRRGGBBAA` → linear RGBA, the space a glTF `baseColorFactor` is defined in. */
    private fun Int.toLinearRgba(): FloatArray {
        val r = ((this ushr 24) and 0xFF) / 255f
        val g = ((this ushr 16) and 0xFF) / 255f
        val b = ((this ushr 8) and 0xFF) / 255f
        val a = (this and 0xFF) / 255f
        return floatArrayOf(srgbToLinear(r), srgbToLinear(g), srgbToLinear(b), a)
    }

    private fun FloatArray.toJsonArray(): String =
        joinToString(",", "[", "]") { it.toJsonNumber() }

    /**
     * Format a float as a JSON number, identically on every target.
     *
     * `Float.toString()` cannot be used: Kotlin/JS backs a `Float` with a JS double, so `0.001f`
     * prints as `0.001000000047497451` there and `0.001` on the JVM — the same 3MF would produce
     * two different GLBs, and a JSON six times larger in the browser. This rounds to float32's
     * ~7 significant digits and trims, so the output is both stable and compact.
     */
    private fun Float.toJsonNumber(): String {
        if (!isFinite() || this == 0f) return "0"
        val magnitude = kotlin.math.abs(toDouble())
        val exponent = kotlin.math.floor(kotlin.math.log10(magnitude)).toInt()
        if (exponent < -MAX_DECIMALS || exponent > 9) {
            val mantissa = (toDouble() / 10.0.pow(exponent)).toFloat()
            return "${mantissa.toJsonNumber()}e$exponent"
        }
        val decimals = (SIGNIFICANT_DIGITS - 1 - exponent).coerceIn(0, MAX_DECIMALS)
        val scale = POWERS_OF_TEN[decimals]
        val scaled = kotlin.math.round(magnitude * scale.toDouble()).toLong()
        val whole = scaled / scale
        val fraction = (scaled % scale).toString().padStart(decimals, '0').trimEnd('0')
        val sign = if (this < 0f) "-" else ""
        return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
    }

    private fun String.toJsonString(): String = buildString {
        append('"')
        for (char in this@toJsonString) {
            when {
                char == '"' -> append("\\\"")
                char == '\\' -> append("\\\\")
                char < ' ' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> append(char)
            }
        }
        append('"')
    }

    private const val Generator = "SceneView 3MF loader"

    /**
     * The albedo every loader here falls back to when its file declares no colour at all: a 3MF
     * with no `<basematerials>`, a plain STL, a PLY without `red`/`green`/`blue`, an OBJ whose MTL
     * omits `Kd`.
     *
     * **18% neutral grey, in linear space** — the photographic mid-grey a light meter is calibrated
     * to, and the reference clay every 3D print viewer falls back to. It is written linear because
     * that is the space glTF defines `baseColorFactor` in.
     *
     * An sRGB triple written here reads as near-white and clips under the default exposure (#3548).
     */
    private const val DefaultGrey = 0.18f

    /**
     * The neutral fallback as glTF wants it: linear RGB, opaque alpha.
     *
     * A fresh array every call — `ObjMtl` mutates its copy in place as it reads `Kd`, `d` and `Tr`.
     */
    internal fun defaultBaseColor(): FloatArray =
        floatArrayOf(DefaultGrey, DefaultGrey, DefaultGrey, 1f)

    /** A printed part is matte, never a mirror — written literally so no float formatting applies. */
    private const val PrintRoughness = "0.55"

    private const val SIGNIFICANT_DIGITS = 7
    private const val MAX_DECIMALS = 9
    private val POWERS_OF_TEN = LongArray(MAX_DECIMALS + 1) { exponent ->
        var value = 1L
        repeat(exponent) { value *= 10 }
        value
    }
    private const val MAX_COMPONENT_DEPTH = 32
    private const val FLOAT = 5126
    private const val UNSIGNED_INT = 5125
    private const val ARRAY_BUFFER = 34962
    private const val ELEMENT_ARRAY_BUFFER = 34963
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val GLB_VERSION = 2
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942 // "BIN\0"
}

/** Growable little-endian byte sink for the GLB payload. */
internal class ByteArrayBuilder(initialCapacity: Int = 4096) {
    private var data = ByteArray(maxOf(initialCapacity, 16))
    var size = 0
        private set

    fun addIntLe(value: Int) {
        ensure(4)
        data.putIntLe(size, value)
        size += 4
    }

    fun addFloatLe(value: Float) = addIntLe(value.toRawBits())

    fun addBytes(bytes: ByteArray) {
        ensure(bytes.size)
        bytes.copyInto(data, size)
        size += bytes.size
    }

    private fun ensure(extra: Int) {
        if (size + extra <= data.size) return
        var capacity = data.size
        while (size + extra > capacity) capacity = capacity shl 1
        data = data.copyOf(capacity)
    }

    fun toArray(): ByteArray = data.copyOf(size)
}

private fun ByteArray.putIntLe(at: Int, value: Int) {
    this[at] = value.toByte()
    this[at + 1] = (value ushr 8).toByte()
    this[at + 2] = (value ushr 16).toByte()
    this[at + 3] = (value ushr 24).toByte()
}
