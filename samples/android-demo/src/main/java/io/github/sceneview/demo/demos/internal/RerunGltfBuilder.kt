package io.github.sceneview.demo.demos.internal

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.tan

/**
 * Accumulates the glTF document and its binary chunk for [RerunGlbWriter]: the iOS demo's
 * `GLTFBuilder`, entity for entity. Merged models live in `RerunGlbModel.kt`.
 */
internal class RerunGltfBuilder(private val codec: RerunImageCodec?) {
    val bin = ByteArrayOutputStream()
    val bufferViews = ArrayList<JsonMap>()
    val accessors = ArrayList<JsonMap>()
    val meshes = ArrayList<JsonMap>()
    val materials = ArrayList<JsonMap>()
    val textures = ArrayList<JsonMap>()
    val images = ArrayList<JsonMap>()
    val samplers = ArrayList<JsonMap>()
    val nodes = ArrayList<JsonMap>()
    val cameras = ArrayList<JsonMap>()
    val skins = ArrayList<JsonMap>()
    val animations = ArrayList<JsonMap>()
    val lights = ArrayList<JsonMap>()
    val extensionsUsed = sortedSetOf<String>()
    val extensionsRequired = sortedSetOf<String>()
    val credits = ArrayList<JsonMap>()
    private val namedMaterials = HashMap<String, Int>()
    private var textureSampler: Int? = null
    private var markerMesh: Int? = null

    // Buffers and accessors

    /** Appends [bytes] at the next 4-byte boundary of the binary chunk. */
    fun addBufferView(bytes: ByteArray, template: Map<String, Any?> = emptyMap()): Int {
        padBin()
        val view: JsonMap = LinkedHashMap(template)
        view["buffer"] = 0
        view["byteOffset"] = bin.size()
        view["byteLength"] = bytes.size
        bin.write(bytes)
        bufferViews += view
        return bufferViews.lastIndex
    }

    private fun padBin() {
        while (bin.size() % 4 != 0) bin.write(0)
    }

    /** The accessor over [bytes], a buffer view of its own for [target]; [extra] is what only some accessors carry. */
    private fun addAccessor(bytes: ByteArray, target: Int, componentType: Int, count: Int, type: String, vararg extra: Pair<String, Any?>): Int {
        val view = addBufferView(bytes, mapOf("target" to target))
        accessors += jsonOf("bufferView" to view, "componentType" to componentType, "count" to count, "type" to type, *extra)
        return accessors.lastIndex
    }

    /** A tightly packed float accessor; [bounds] adds the `min`/`max` glTF requires on `POSITION`. */
    fun addFloats(vectors: List<FloatArray>, type: String, bounds: Boolean): Int {
        val width = vectors[0].size
        val bytes = ByteBuffer.allocate(vectors.size * width * 4).order(ByteOrder.LITTLE_ENDIAN)
        vectors.forEach { vector -> vector.forEach { bytes.putFloat(it) } }
        if (!bounds) return addAccessor(bytes.array(), ARRAY_BUFFER, FLOAT_COMPONENT, vectors.size, type)
        return addAccessor(
            bytes.array(), ARRAY_BUFFER, FLOAT_COMPONENT, vectors.size, type,
            "min" to List(width) { axis -> vectors.minOf { it[axis] } },
            "max" to List(width) { axis -> vectors.maxOf { it[axis] } },
        )
    }

    fun addVec3(values: List<Vec3>, bounds: Boolean): Int =
        addFloats(values.map { floatArrayOf(it.x, it.y, it.z) }, "VEC3", bounds)

    /** Triangle indices, `UNSIGNED_SHORT` when they fit. */
    fun addIndices(indices: IntArray): Int {
        val short = (indices.maxOrNull() ?: 0) < USHORT_MAX
        val bytes = ByteBuffer.allocate(indices.size * if (short) 2 else 4).order(ByteOrder.LITTLE_ENDIAN)
        indices.forEach { if (short) bytes.putShort(it.toShort()) else bytes.putInt(it) }
        val componentType = if (short) UNSIGNED_SHORT else UNSIGNED_INT
        return addAccessor(bytes.array(), ELEMENT_ARRAY_BUFFER, componentType, indices.size, "SCALAR")
    }

    // Nodes, meshes, materials

    fun addNode(node: JsonMap): Int {
        if ((node["children"] as? List<*>)?.isEmpty() == true) node.remove("children")
        nodes += node
        return nodes.lastIndex
    }

    /** A mesh of one primitive; [extra] is what only some primitives carry. */
    private fun addMesh(name: String, attributes: JsonMap, mode: Int, material: Int, vararg extra: Pair<String, Any?>): Int {
        val primitive = jsonOf("attributes" to attributes, "mode" to mode, "material" to material, *extra)
        meshes += jsonOf("name" to name, "primitives" to listOf(primitive))
        return meshes.lastIndex
    }

    /** An unlit material, created once per name. */
    private fun unlitMaterial(name: String, color: FloatArray, blend: Boolean = false): Int =
        namedMaterials.getOrPut(name) { addUnlit(name, "baseColorFactor" to color.asList(), blend) }

    private fun addUnlit(name: String, baseColor: Pair<String, Any?>, blend: Boolean): Int {
        val material = jsonOf(
            "name" to name,
            "pbrMetallicRoughness" to jsonOf(baseColor, "metallicFactor" to 0, "roughnessFactor" to 1),
            "doubleSided" to true,
            "extensions" to jsonOf(UNLIT to jsonOf()),
        )
        if (blend) material["alphaMode"] = "BLEND"
        extensionsUsed += UNLIT
        materials += material
        return materials.lastIndex
    }

    // Capture entities

    fun addPoints(points: List<Vec3>, colors: List<RerunExportScene.Rgb>): Int? {
        val positions = ArrayList<Vec3>(points.size)
        val linear = ArrayList<Vec3>(points.size)
        points.forEachIndexed { index, point ->
            if (!point.isFinite()) return@forEachIndexed
            positions += point
            val color = colors.getOrNull(index) ?: RerunExportScene.Rgb.White
            linear += Vec3(SRGB_TO_LINEAR[color.r], SRGB_TO_LINEAR[color.g], SRGB_TO_LINEAR[color.b])
        }
        if (positions.isEmpty()) return null
        val position = addVec3(positions, bounds = true)
        val color = addVec3(linear, bounds = false)
        val material = unlitMaterial("points", floatArrayOf(1f, 1f, 1f, 1f))
        val mesh = addMesh("world/points", jsonOf("POSITION" to position, "COLOR_0" to color), MODE_POINTS, material)
        return addNode(jsonOf("name" to "world/points", "mesh" to mesh))
    }

    /**
     * A `.svscan` v2's dense cloud as `world/dense`: mode `POINTS`, `POSITION`, `COLOR_0` as
     * normalised `UNSIGNED_BYTE` `VEC4` (linear, as glTF defines vertex colours) and unit
     * `NORMAL`s — the layout MeshLab, Open3D and three.js read straight into a coloured cloud.
     */
    fun addDense(cloud: DenseCloud): Int? {
        val kept = (0 until cloud.count).filter { i -> (0 until 3).all { cloud.positions[i * 3 + it].isFinite() } }
        if (kept.isEmpty()) return null
        val positions = ByteBuffer.allocate(kept.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        val colors = ByteArray(kept.size * 4)
        val normals = ByteBuffer.allocate(kept.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        val low = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val high = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        kept.forEachIndexed { out, i ->
            for (axis in 0 until 3) {
                val v = cloud.positions[i * 3 + axis]
                positions.putFloat(v)
                low[axis] = minOf(low[axis], v)
                high[axis] = maxOf(high[axis], v)
            }
            val c = cloud.colors[i].takeIf { it != 0 } ?: -1
            colors[out * 4] = linearByte(c shr 16 and 0xFF)
            colors[out * 4 + 1] = linearByte(c shr 8 and 0xFF)
            colors[out * 4 + 2] = linearByte(c and 0xFF)
            colors[out * 4 + 3] = -1
            putUnitNormal(normals, cloud.normals, i)
        }
        val n = kept.size
        val attributes = jsonOf(
            "POSITION" to addAccessor(
                positions.array(), ARRAY_BUFFER, FLOAT_COMPONENT, n, "VEC3", "min" to low.asList(), "max" to high.asList(),
            ),
            "COLOR_0" to addAccessor(colors, ARRAY_BUFFER, UNSIGNED_BYTE, n, "VEC4", "normalized" to true),
            "NORMAL" to addAccessor(normals.array(), ARRAY_BUFFER, FLOAT_COMPONENT, n, "VEC3"),
        )
        val mesh = addMesh("world/dense", attributes, MODE_POINTS, unlitMaterial("points", floatArrayOf(1f, 1f, 1f, 1f)))
        return addNode(jsonOf("name" to "world/dense", "mesh" to mesh))
    }

    private fun linearByte(srgb: Int): Byte = (SRGB_TO_LINEAR[srgb] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()

    /** Writes point [i]'s normal as a unit vector; a missing or degenerate one becomes +Y. */
    private fun putUnitNormal(out: ByteBuffer, normals: FloatArray?, i: Int) {
        val nx = normals?.get(i * 3) ?: 0f
        val ny = normals?.get(i * 3 + 1) ?: 1f
        val nz = normals?.get(i * 3 + 2) ?: 0f
        val length = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
        if (length > 1e-6f && length.isFinite()) {
            out.putFloat(nx / length).putFloat(ny / length).putFloat(nz / length)
        } else {
            out.putFloat(0f).putFloat(1f).putFloat(0f)
        }
    }

    fun addCameraPath(path: List<RerunExportScene.CameraSample>): Int? {
        val positions = path.map { it.position }.filter { it.isFinite() }
        if (positions.size < 2) return null
        val position = addVec3(positions, bounds = true)
        val material = unlitMaterial("camera", CAMERA_COLOR)
        val mesh = addMesh("world/camera/path", jsonOf("POSITION" to position), MODE_LINE_STRIP, material)
        return addNode(jsonOf("name" to "world/camera/path", "mesh" to mesh))
    }

    /** One frustum per keyframe, [FRUSTUM_DEPTH] deep, shaped by the lens (3:4, 60° vertical without one). */
    fun addKeyframes(keyframes: List<RerunExportScene.Keyframe>, lens: RerunExportScene.Lens?): Int? {
        if (keyframes.isEmpty()) return null
        val corners = frustumCorners(lens ?: DEFAULT_LENS)
        val vertices = ArrayList<Vec3>()
        val entries = ArrayList<JsonMap>()
        for (keyframe in keyframes) {
            val pose = keyframe.pose
            val world = corners.map { pose.position + pose.orientation.act(it) }
            if (!pose.position.isFinite() || !world.all { it.isFinite() }) continue
            for (index in 0 until 4) {
                vertices += listOf(pose.position, world[index], world[index], world[(index + 1) % 4])
            }
            entries += jsonOf("time" to keyframe.time, "image" to keyframe.imagePath)
        }
        if (vertices.isEmpty()) return null
        val position = addVec3(vertices, bounds = true)
        val material = unlitMaterial("camera", CAMERA_COLOR)
        val mesh = addMesh("world/camera/keyframes", jsonOf("POSITION" to position), MODE_LINES, material)
        return addNode(
            jsonOf("name" to "world/camera/keyframes", "mesh" to mesh, "extras" to jsonOf("keyframes" to entries)),
        )
    }

    /** Image rows grow downwards, camera +Y is up, the camera looks down -Z. */
    private fun frustumCorners(lens: RerunExportScene.Lens): List<Vec3> {
        val w = lens.width.toFloat()
        val h = lens.height.toFloat()
        return listOf(0f to 0f, w to 0f, w to h, 0f to h).map { (px, py) ->
            Vec3(
                (px - lens.cx) / lens.fx * FRUSTUM_DEPTH,
                -(py - lens.cy) / lens.fy * FRUSTUM_DEPTH,
                -FRUSTUM_DEPTH,
            )
        }
    }

    /**
     * The polygon as a fan from its centroid, facing up for `horizontal_upward`, down for
     * `horizontal_downward`. Planes with fewer than three finite vertices are skipped.
     */
    fun addPlane(plane: RerunExportScene.Plane): Int? {
        val polygon = plane.polygon
        if (polygon.size < 3 || !polygon.all { it.isFinite() }) return null
        val sum = polygon.fold(Vec3.Zero) { acc, p -> acc + p }
        val n = polygon.size.toFloat()
        val centroid = Vec3(sum.x / n, sum.y / n, sum.z / n)
        val fan = PlaneFan.of(polygon, centroid, plane.kind)
        val positions = listOf(centroid) + polygon
        val attributes = jsonOf(
            "POSITION" to addVec3(positions, bounds = true),
            "NORMAL" to addVec3(List(positions.size) { fan.normal }, bounds = false),
        )
        val name = "world/planes/${plane.id}"
        val texture = plane.texture
        val uvs = texture?.let { textureCoordinates(positions, it) }
        val image = if (texture != null && uvs != null) codec?.transcode(texture.imageData) else null
        val material = if (uvs != null && image != null) {
            attributes["TEXCOORD_0"] = addFloats(uvs, "VEC2", bounds = false)
            texturedMaterial(name, image)
        } else {
            val (tintName, tint) = planeTint(plane.kind)
            unlitMaterial(tintName, tint, blend = true)
        }
        val mesh = addMesh(name, attributes, MODE_TRIANGLES, material, "indices" to addIndices(fan.indices))
        return addNode(jsonOf("name" to name, "mesh" to mesh, "extras" to jsonOf("kind" to plane.kind)))
    }

    private fun texturedMaterial(name: String, image: RerunImageCodec.Transcoded): Int {
        val view = addBufferView(image.data)
        images += jsonOf("name" to name, "mimeType" to image.mimeType, "bufferView" to view)
        val sampler = textureSampler ?: run {
            // Linear, mipmapped, clamped: the photo does not repeat past the plane.
            samplers += jsonOf("magFilter" to 9729, "minFilter" to 9987, "wrapS" to 33071, "wrapT" to 33071)
            samplers.lastIndex.also { textureSampler = it }
        }
        textures += jsonOf("source" to images.lastIndex, "sampler" to sampler)
        return addUnlit(name, "baseColorTexture" to jsonOf("index" to textures.lastIndex), image.isTranslucent)
    }

    // Anchors

    /**
     * The anchor's node: its pose, and the model named by [RerunExportScene.Anchor.modelName]
     * merged under it when [models] holds its GLB (merged once, cached in [merged]), a small axes
     * marker otherwise.
     */
    fun addAnchor(
        anchor: RerunExportScene.Anchor,
        models: Map<String, ByteArray>,
        merged: MutableMap<String, RerunMergedModel?>,
    ): Int {
        val node = jsonOf("name" to "world/anchors/${anchor.id}")
        if (anchor.position.isFinite()) {
            node["translation"] = listOf(anchor.position.x, anchor.position.y, anchor.position.z)
        }
        val q = anchor.orientation
        val length = q.length
        if (length.isFinite() && length > 0f) {
            node["rotation"] = listOf(q.x / length, q.y / length, q.z / length, q.w / length)
        }
        val extras = jsonOf()
        val modelName = anchor.modelName
        var model: RerunMergedModel? = null
        if (modelName != null) {
            extras["model"] = modelName
            model = mergedModel(modelName, models, merged)
            extras["modelEmbedded"] = model != null
        }
        if (model != null && modelName != null) {
            node["children"] = listOf(addNode(modelHolder(modelName, model)))
        } else {
            node["mesh"] = anchorMarker()
        }
        if (extras.isNotEmpty()) node["extras"] = extras
        return addNode(node)
    }

    private fun mergedModel(
        name: String,
        models: Map<String, ByteArray>,
        merged: MutableMap<String, RerunMergedModel?>,
    ): RerunMergedModel? {
        if (merged.containsKey(name)) return merged[name]
        val data = models[name] ?: return null
        return merge(RerunGlbFile.parse(data, name), name).also { merged[name] = it }
    }

    /** Placed the way the demo shows it: longest side [RerunGlbWriter.PLACED_MODEL_SIZE], centred, standing. */
    private fun modelHolder(name: String, model: RerunMergedModel): JsonMap {
        val holder = jsonOf("name" to name, "children" to instantiate(model))
        val bounds = model.bounds ?: return holder
        val (low, high) = bounds
        val extent = maxOf(high.x - low.x, high.y - low.y, high.z - low.z)
        val scale = RerunGlbWriter.PLACED_MODEL_SIZE / extent
        val centre = Vec3((low.x + high.x) / 2f, (low.y + high.y) / 2f, (low.z + high.z) / 2f)
        holder["scale"] = listOf(scale, scale, scale)
        holder["translation"] = listOf(-centre.x * scale, -low.y * scale, -centre.z * scale)
        return holder
    }

    /** RGB axes, [MARKER_SIZE] long: +X red, +Y green, +Z blue. */
    private fun anchorMarker(): Int {
        markerMesh?.let { return it }
        val axes = listOf(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f))
        val positions = axes.flatMap { listOf(Vec3.Zero, it * MARKER_SIZE) }
        val colors = axes.flatMap { listOf(it, it) }
        val material = unlitMaterial("anchor", floatArrayOf(1f, 1f, 1f, 1f))
        val attributes = jsonOf("POSITION" to addVec3(positions, bounds = true), "COLOR_0" to addVec3(colors, bounds = false))
        return addMesh("anchor", attributes, MODE_LINES, material).also { markerMesh = it }
    }

    // Container

    /** The whole `.glb`: the document and, when anything was drawn, its binary chunk. */
    fun glb(title: String, lens: RerunExportScene.Lens?, root: Int): ByteArray {
        padBin()
        val json = RerunJson.write(document(title, lens, root, bin.size())).toByteArray(Charsets.UTF_8)
        return RerunMeshGlb.glb(json, bin.size()) { put(bin.toByteArray()) }
    }

    private fun document(title: String, lens: RerunExportScene.Lens?, root: Int, binaryLength: Int): JsonMap {
        val assetExtras = jsonOf("title" to title, "upAxis" to "Y", "units" to "metres")
        if (lens != null) {
            assetExtras["lens"] = jsonOf(
                "width" to lens.width,
                "height" to lens.height,
                "fx" to lens.fx,
                "fy" to lens.fy,
                "cx" to lens.cx,
                "cy" to lens.cy,
            )
        }
        if (credits.isNotEmpty()) assetExtras["credits"] = credits
        val document = jsonOf(
            "asset" to jsonOf("version" to "2.0", "generator" to "SceneView", "extras" to assetExtras),
            "scene" to 0,
            "scenes" to listOf(jsonOf("name" to title, "nodes" to listOf(root))),
        )
        val arrays = listOf(
            "nodes" to nodes, "meshes" to meshes, "materials" to materials, "textures" to textures,
            "images" to images, "samplers" to samplers, "accessors" to accessors, "bufferViews" to bufferViews,
            "cameras" to cameras, "skins" to skins, "animations" to animations,
        )
        for ((key, value) in arrays) if (value.isNotEmpty()) document[key] = value
        if (binaryLength > 0) document["buffers"] = listOf(jsonOf("byteLength" to binaryLength))
        if (extensionsUsed.isNotEmpty()) document["extensionsUsed"] = extensionsUsed.toList()
        if (extensionsRequired.isNotEmpty()) document["extensionsRequired"] = extensionsRequired.toList()
        if (lights.isNotEmpty()) document["extensions"] = jsonOf("KHR_lights_punctual" to jsonOf("lights" to lights))
        return document
    }

    /** A plane's fan: its facing normal and triangle indices, wound to face it. */
    private class PlaneFan(val normal: Vec3, val indices: IntArray) {
        companion object {
            fun of(polygon: List<Vec3>, centroid: Vec3, kind: String): PlaneFan {
                // Newell's normal follows the polygon's winding.
                var newell = Vec3.Zero
                for (index in polygon.indices) {
                    val a = polygon[index] - centroid
                    val b = polygon[(index + 1) % polygon.size] - centroid
                    newell += a.cross(b)
                }
                val wanted = when (kind) {
                    "horizontal_upward" -> 1f
                    "horizontal_downward" -> -1f
                    else -> 0f
                }
                val flip = wanted != 0f && newell.y * wanted < 0f
                val length = newell.length()
                var normal = if (length > 0f) {
                    Vec3(newell.x / length, newell.y / length, newell.z / length)
                } else {
                    Vec3(0f, if (wanted < 0f) -1f else 1f, 0f)
                }
                if (flip) normal = normal * -1f
                val indices = IntArray(polygon.size * 3)
                for (index in polygon.indices) {
                    val b = index + 1
                    val c = (index + 1) % polygon.size + 1
                    indices[index * 3 + 1] = if (flip) c else b
                    indices[index * 3 + 2] = if (flip) b else c
                }
                return PlaneFan(normal, indices)
            }
        }
    }

    companion object {
        private const val ARRAY_BUFFER = 34962
        private const val ELEMENT_ARRAY_BUFFER = 34963
        private const val FLOAT_COMPONENT = 5126
        private const val UNSIGNED_BYTE = 5121
        private const val UNSIGNED_SHORT = 5123
        private const val UNSIGNED_INT = 5125
        private const val USHORT_MAX = 65535
        private const val MODE_POINTS = 0
        private const val MODE_LINES = 1
        private const val MODE_LINE_STRIP = 3
        private const val MODE_TRIANGLES = 4
        private const val UNLIT = "KHR_materials_unlit"
        private const val FRUSTUM_DEPTH = 0.12f
        private const val MARKER_SIZE = 0.1f
        private val CAMERA_COLOR = floatArrayOf(1f, 0.62f, 0.1f, 1f)

        /** 3:4 portrait, 60° vertical field of view. */
        private val DEFAULT_LENS = (2f / tan(Math.PI.toFloat() / 6f)).let { f ->
            RerunExportScene.Lens(width = 3, height = 4, fx = f, fy = f, cx = 1.5f, cy = 2f)
        }

        /** sRGB byte to linear float, glTF's `COLOR_0` space. */
        private val SRGB_TO_LINEAR = FloatArray(256) { byte ->
            val value = byte / 255f
            if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        }

        /** Untextured planes: a translucent tint per kind (linear RGBA). */
        private fun planeTint(kind: String): Pair<String, FloatArray> = when (kind) {
            "horizontal_upward" -> "plane-floor" to floatArrayOf(0.15f, 0.45f, 1f, 0.35f)
            "horizontal_downward" -> "plane-ceiling" to floatArrayOf(1f, 0.6f, 0.15f, 0.35f)
            "vertical" -> "plane-wall" to floatArrayOf(0.2f, 0.8f, 0.35f, 0.35f)
            else -> "plane-unknown" to floatArrayOf(0.6f, 0.6f, 0.6f, 0.35f)
        }

        /** [RerunExportScene.PlaneTexture]'s formula; `null` for a degenerate edge. */
        fun textureCoordinates(positions: List<Vec3>, texture: RerunExportScene.PlaneTexture): List<FloatArray>? {
            val uu = texture.u.dot(texture.u)
            val vv = texture.v.dot(texture.v)
            val valid = uu > 0f && vv > 0f && uu.isFinite() && vv.isFinite()
            if (!valid) return null
            return positions.map { point ->
                val offset = point - texture.origin
                floatArrayOf(offset.dot(texture.u) / uu, offset.dot(texture.v) / vv)
            }
        }
    }
}
