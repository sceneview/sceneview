package io.github.sceneview.loaders

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * The bounds of a glTF as it is drawn, skinning included (#4949): in its rest pose, and at the
 * start of its animations.
 *
 * gltfio's `FilamentAsset.getBoundingBox()` is the POSITION accessors' min / max moved by each mesh
 * node's world transform alone: a skinned mesh is drawn through its joints instead, so a rig whose
 * mesh is authored in centimetres under an armature scaled by 0.01 (the usual Mixamo or Blender
 * export) gets bounds a hundred times too large. `FilamentInstance.recomputeBoundingBoxes()` is
 * not bound in gltfio's Java API, and would need the source data SceneView releases once loaded.
 *
 * This walks the glTF itself: each vertex of a skinned primitive is moved by
 * `Σ weightₖ · world(jointₖ) · inverseBindMatrixₖ`, the matrix Filament's skinning applies. Where
 * the vertices cannot be read (Draco, sparse or meshopt data), the primitive's min / max box moved
 * by each of its skin's joint matrices stands in, which still contains it. A primitive without a
 * skin is moved by its node's world transform. gltfio moves the corners of its min / max box, which
 * reach past the mesh once turned off the axes — a wheel at 45° measures 1.4 times its size — so
 * such a primitive is measured from its vertices too, up to [MAX_TURNED_VERTICES] in all. Morph
 * targets are ignored; gltfio's box holds them, so a model without skins that has some keeps it,
 * unless its positions are normalised: gltfio reads their min / max as the stored integers.
 *
 * Filament-free and JVM-testable, like [GltfLimits].
 */
internal object GltfRestPose {

    /** The most vertices of turned primitives moved one by one; the next ones use their corners. */
    private const val MAX_TURNED_VERTICES = 2_000_000

    /**
     * The value every animation gives each node's `translation`, `rotation` or `scale` at time 0,
     * the last animation winning, as `ModelNode(autoAnimate = true)` applies them. A value equal to
     * the node's own is left out, as is a track of a single key, which gltfio does not play. Empty
     * when none is left, `null` when a value cannot be told.
     *
     * @param readFirst accessor `index`'s first `elements`, as [bounds]'s `read`.
     */
    fun startPose(
        json: JSONObject,
        readFirst: (index: Int, elements: Int) -> FloatArray?,
    ): Map<Int, Map<String, FloatArray>>? {
        val nodes = json.optJSONArray("nodes") ?: return null
        val animations = json.optJSONArray("animations") ?: return emptyMap()
        val accessors = json.optJSONArray("accessors") ?: return null
        val outputs = LinkedHashMap<Pair<Int, String>, JSONObject>()
        for (a in 0 until animations.length()) {
            val animation = animations.optJSONObject(a) ?: continue
            val samplers = animation.optJSONArray("samplers") ?: continue
            val channels = animation.optJSONArray("channels") ?: continue
            for (c in 0 until channels.length()) {
                val channel = channels.optJSONObject(c) ?: continue
                val target = channel.optJSONObject("target") ?: continue
                val node = target.optInt("node", -1)
                val path = target.optString("path")
                if (node !in 0 until nodes.length() || path !in COMPONENTS) continue
                val sampler = samplers.optJSONObject(channel.optInt("sampler", -1)) ?: return null
                val keys = accessors.optJSONObject(sampler.optInt("input", -1))?.optInt("count", 0) ?: 0
                if (keys >= 2) outputs[node to path] = sampler
            }
        }
        val pose = HashMap<Int, MutableMap<String, FloatArray>>()
        for ((target, sampler) in outputs) {
            val (node, path) = target
            val item = nodes.optJSONObject(node) ?: return null
            // glTF forbids animating a node that has a matrix.
            if (item.has("matrix")) return null
            val size = COMPONENTS.getValue(path)
            // A cubic spline stores an in-tangent before each value.
            val at = if (sampler.optString("interpolation") == "CUBICSPLINE") 1 else 0
            val values = readFirst(sampler.optInt("output", -1), at + 1)
            if (values == null || values.size != (at + 1) * size || !values.all { it.isFinite() }) return null
            val value = values.copyOfRange(at * size, (at + 1) * size)
            if (value.indices.all { abs(value[it] - component(item, path, it)) < 1e-6 }) continue
            pose.getOrPut(node) { HashMap() }[path] = value
        }
        return pose
    }

    /**
     * `[minX, minY, minZ, maxX, maxY, maxZ]` in the asset's space, or `null` when gltfio's box is
     * the same (no skinned mesh, none turned off the axes, none with normalised positions) or some
     * primitive's extent cannot be told.
     *
     * @param read accessor `index`'s components as floats, normalised when it says so; `null` when
     * its data is not at hand.
     * @param pose the `translation`, `rotation` and `scale` that replace each node's own, from
     * [startPose]; the bounds are then never `null` for being gltfio's, but they are when a skinned
     * primitive cannot be read: its box moved by every joint is several times too large once posed.
     * @param turnedVertices the most vertices of turned primitives to move one by one.
     */
    fun bounds(
        json: JSONObject,
        read: (index: Int) -> FloatArray?,
        tips: MutableMap<Int, JointTip>? = null,
        pose: Map<Int, Map<String, FloatArray>> = emptyMap(),
        turnedVertices: Int = MAX_TURNED_VERTICES,
    ): FloatArray? {
        val nodes = json.optJSONArray("nodes") ?: return null
        val meshes = json.optJSONArray("meshes") ?: return null
        val accessors = json.optJSONArray("accessors") ?: return null
        val skins = json.optJSONArray("skins")
        val world = WorldTransforms(nodes, pose)
        val bounds = Bounds()
        val posed = pose.isNotEmpty()
        var exact = posed
        var skinned = false
        var morphed = false
        var normalized = false
        var turnedBudget = turnedVertices
        for (node in world.instantiated(json.optJSONArray("scenes"))) {
            val item = nodes.optJSONObject(node) ?: continue
            val mesh = meshes.optJSONObject(item.optInt("mesh", -1)) ?: continue
            val skin = skins?.optJSONObject(item.optInt("skin", -1))
            val jointMatrices = skin?.let { jointMatrices(it, world, read, tips) ?: return null }
            if (jointMatrices != null && jointMatrices.isNotEmpty()) skinned = true
            val primitives = mesh.optJSONArray("primitives") ?: continue
            for (p in 0 until primitives.length()) {
                val primitive = primitives.optJSONObject(p) ?: continue
                val attributes = primitive.optJSONObject("attributes") ?: continue
                val position = attributes.optInt("POSITION", -1).takeIf { it >= 0 } ?: continue
                val included = if (jointMatrices.isNullOrEmpty()) {
                    val accessor = accessors.optJSONObject(position)
                    val matrix = world[node]
                    if (isCollapsed(matrix)) { // Hidden by a scale of 0.
                        exact = true
                        continue
                    }
                    val targets = primitive.optJSONArray("targets")
                    if ((0 until (targets?.length() ?: 0)).any { targets!!.optJSONObject(it)?.has("POSITION") == true }) {
                        morphed = true
                    }
                    if (accessor?.optBoolean("normalized") == true) normalized = true
                    val count = accessor?.optInt("count", 0) ?: 0
                    val vertices = if (isTurned(matrix) && count <= turnedBudget) read(position) else null
                    if (vertices != null) {
                        turnedBudget -= count
                        exact = true
                        bounds.addVertices(matrix, vertices)
                    } else {
                        bounds.addBox(matrix, extent(accessor, position, read) ?: return null)
                    }
                    true
                } else {
                    addSkinned(attributes, position, jointMatrices, accessors, read, bounds, posed)
                }
                if (!included) return null
            }
        }
        // gltfio's box holds the morph targets, but takes normalised positions for metres.
        return if (skinned || normalized || (exact && !morphed)) bounds.result() else null
    }

    /**
     * A rotating wing can carry a feather far beyond the last joint. During the existing
     * skinning pass keep the furthest singly weighted point in each joint's local space.
     * Blended vertices cannot reliably follow one joint and still use the rest margins.
     */
    class JointTip {
        private var radiusSquared = 0.0
        private val coordinates = FloatArray(3)
        val point: FloatArray? get() = coordinates.takeIf { radiusSquared > 0.0 }

        fun include(inverseBind: DoubleArray, vertices: FloatArray, at: Int) {
            val x = transform(inverseBind, vertices, at, 0)
            val y = transform(inverseBind, vertices, at, 1)
            val z = transform(inverseBind, vertices, at, 2)
            val squared = x * x + y * y + z * z
            if (squared > radiusSquared && squared.isFinite()) {
                radiusSquared = squared
                coordinates[0] = x.toFloat()
                coordinates[1] = y.toFloat()
                coordinates[2] = z.toFloat()
            }
        }
    }

    private class Joint(val matrix: DoubleArray, val inverseBind: DoubleArray, val tip: JointTip?)

    private fun jointMatrices(
        skin: JSONObject,
        world: WorldTransforms,
        read: (Int) -> FloatArray?,
        tips: MutableMap<Int, JointTip>?,
    ): List<Joint>? {
        val joints = skin.optJSONArray("joints") ?: return emptyList()
        val inverseBinds = skin.optInt("inverseBindMatrices", -1).takeIf { it >= 0 }?.let { read(it) ?: return null }
        if (inverseBinds != null && inverseBinds.size < joints.length() * 16) return null
        return List(joints.length()) { j ->
            val joint = joints.optInt(j, -1).takeIf { it in 0 until world.count } ?: return null
            val inverseBind = inverseBinds?.let { m -> DoubleArray(16) { m[j * 16 + it].toDouble() } } ?: IDENTITY
            Joint(multiply(world[joint], inverseBind), inverseBind, tips?.getOrPut(joint) { JointTip() })
        }
    }

    /**
     * Adds the skinned primitive's vertices to [bounds], or its min / max box moved by each joint
     * matrix when they cannot be read. `false` when neither is known, or when the box would be all
     * there is with [exactOnly].
     */
    @Suppress("LongParameterList")
    private fun addSkinned(
        attributes: JSONObject,
        position: Int,
        jointMatrices: List<Joint>,
        accessors: JSONArray,
        read: (Int) -> FloatArray?,
        bounds: Bounds,
        exactOnly: Boolean,
    ): Boolean {
        val sets = generateSequence(0) { it + 1 }
            .takeWhile { attributes.has("JOINTS_$it") }
            .map { attributes.optInt("JOINTS_$it", -1) to attributes.optInt("WEIGHTS_$it", -1) }
            .toList()
        val vertices = read(position)
        val influences = sets.map { (joints, weights) -> (read(joints) ?: return@map null) to (read(weights) ?: return@map null) }
        val count = vertices?.size?.div(3) ?: 0
        val readable = vertices != null && sets.isNotEmpty() &&
            influences.all { it != null && it.first.size >= count * 4 && it.second.size >= count * 4 }
        if (!readable) {
            if (exactOnly) return false
            // Every vertex lies in the box, and is moved by a weighted mean of these matrices.
            val box = extent(accessors.optJSONObject(position), position, read) ?: return false
            jointMatrices.forEach { bounds.addBox(it.matrix, box) }
            return true
        }
        val point = DoubleArray(3)
        for (v in 0 until count) {
            var total = 0.0
            var singleJoint: Joint? = null
            var used = 0
            point.fill(0.0)
            for (influence in influences) {
                val (joints, weights) = influence!!
                for (k in 0 until 4) {
                    val weight = weights[v * 4 + k].toDouble()
                    val joint = jointMatrices.getOrNull(joints[v * 4 + k].toInt())
                    if (weight == 0.0 || joint == null) continue
                    singleJoint = if (used++ == 0) joint else null
                    total += weight
                    for (axis in 0 until 3) {
                        point[axis] += weight * transform(joint.matrix, vertices, v * 3, axis)
                    }
                }
            }
            singleJoint?.let { it.tip?.include(it.inverseBind, vertices, v * 3) }
            // gltfio divides float weights by their sum on load, whatever its sign or size; a vertex
            // whose weights add up to nothing draws nothing.
            if (total != 0.0) bounds.add(point[0] / total, point[1] / total, point[2] / total)
        }
        return true
    }

    /** POSITION accessor [index]'s min / max, read from its data when the JSON omits them. */
    private fun extent(accessor: JSONObject?, index: Int, read: (Int) -> FloatArray?): DoubleArray? {
        val min = accessor?.optJSONArray("min")
        val max = accessor?.optJSONArray("max")
        if (min != null && max != null && min.length() >= 3 && max.length() >= 3) {
            // A normalised accessor's min / max are the stored integers.
            val unit = if (accessor.optBoolean("normalized")) NORMALIZED[accessor.optInt("componentType")] ?: 1.0 else 1.0
            return DoubleArray(6) { (if (it < 3) min.optDouble(it) else max.optDouble(it - 3)) / unit }
                .takeIf { box -> box.all { it.isFinite() } }
        }
        val vertices = read(index)?.takeIf { it.size >= 3 } ?: return null
        val box = Bounds()
        for (v in 0 until vertices.size / 3) {
            box.add(vertices[v * 3].toDouble(), vertices[v * 3 + 1].toDouble(), vertices[v * 3 + 2].toDouble())
        }
        return box.result()?.let { r -> DoubleArray(6) { r[it].toDouble() } }
    }

    /** Each node's world transform, from its `matrix` or its TRS and its parents', [pose] applied. */
    private class WorldTransforms(
        private val nodes: JSONArray,
        private val pose: Map<Int, Map<String, FloatArray>>,
    ) {
        val count = nodes.length()
        private val parents = IntArray(count) { -1 }.also { parents ->
            for (node in 0 until count) {
                val children = nodes.optJSONObject(node)?.optJSONArray("children") ?: continue
                for (c in 0 until children.length()) {
                    val child = children.optInt(c, -1)
                    if (child in 0 until count && child != node) parents[child] = node
                }
            }
        }
        private val cache = arrayOfNulls<DoubleArray>(count)

        operator fun get(node: Int): DoubleArray {
            cache[node]?.let { return it }
            // Walked up iteratively: a malformed parent cycle stops after `count` steps.
            val chain = ArrayList<Int>()
            var at = node
            while (at >= 0 && cache[at] == null && chain.size <= count) {
                chain += at
                at = parents[at]
            }
            check(chain.size <= count) { "the glTF nodes form a cycle" }
            var matrix = if (at >= 0) cache[at]!! else IDENTITY
            for (n in chain.asReversed()) {
                matrix = multiply(matrix, local(nodes.optJSONObject(n), pose[n]))
                cache[n] = matrix
            }
            return matrix
        }

        /** The nodes gltfio instantiates: those of every scene, and every root's tree. */
        fun instantiated(scenes: JSONArray?): Set<Int> {
            val roots = buildList {
                for (s in 0 until (scenes?.length() ?: 0)) {
                    val sceneNodes = scenes?.optJSONObject(s)?.optJSONArray("nodes") ?: continue
                    for (n in 0 until sceneNodes.length()) add(sceneNodes.optInt(n, -1))
                }
                for (n in 0 until count) if (parents[n] < 0) add(n)
            }
            val visited = LinkedHashSet<Int>()
            val stack = ArrayDeque(roots.filter { it in 0 until count })
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (!visited.add(node)) continue
                val children = nodes.optJSONObject(node)?.optJSONArray("children") ?: continue
                for (c in 0 until children.length()) children.optInt(c, -1).takeIf { it in 0 until count }?.let(stack::addLast)
            }
            return visited
        }
    }

    /** A running axis-aligned box. */
    private class Bounds {
        private val box = doubleArrayOf(
            Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
        )

        fun add(x: Double, y: Double, z: Double) {
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return
            box[0] = minOf(box[0], x); box[1] = minOf(box[1], y); box[2] = minOf(box[2], z)
            box[3] = maxOf(box[3], x); box[4] = maxOf(box[4], y); box[5] = maxOf(box[5], z)
        }

        /** Each point of [vertices] (`x, y, z, x…`) moved by [matrix]. */
        fun addVertices(matrix: DoubleArray, vertices: FloatArray) {
            for (at in 0..vertices.size - 3 step 3) {
                add(transform(matrix, vertices, at, 0), transform(matrix, vertices, at, 1), transform(matrix, vertices, at, 2))
            }
        }

        /** The 8 corners of [extent] (`[min, max]`) moved by [matrix]. */
        fun addBox(matrix: DoubleArray, extent: DoubleArray) {
            val corner = DoubleArray(3)
            for (i in 0 until 8) {
                corner[0] = if (i and 1 == 0) extent[0] else extent[3]
                corner[1] = if (i and 2 == 0) extent[1] else extent[4]
                corner[2] = if (i and 4 == 0) extent[2] else extent[5]
                add(transform(matrix, corner, 0, 0), transform(matrix, corner, 0, 1), transform(matrix, corner, 0, 2))
            }
        }

        fun result(): FloatArray? = if (box[0] <= box[3]) FloatArray(6) { box[it].toFloat() } else null
    }

    private val IDENTITY = DoubleArray(16) { if (it % 5 == 0) 1.0 else 0.0 }

    /** The components of each animated path that moves a node. */
    private val COMPONENTS = mapOf("translation" to 3, "rotation" to 4, "scale" to 3)

    /** What a normalised component type divides by. */
    private val NORMALIZED = mapOf(5120 to 127.0, 5121 to 255.0, 5122 to 32767.0, 5123 to 65535.0)

    /** Whether [m] draws nothing: every axis is scaled to 0. */
    private fun isCollapsed(m: DoubleArray): Boolean = (0 until 12).all { it % 4 == 3 || abs(m[it]) < 1e-12 }

    /** Component [index] of [node]'s own `translation`, `rotation` or `scale`, or its default. */
    private fun component(node: JSONObject, path: String, index: Int): Double {
        val default = if (path == "scale" || (path == "rotation" && index == 3)) 1.0 else 0.0
        return node.optJSONArray(path)?.optDouble(index, default) ?: default
    }

    /** Whether [m] turns a box off the axes: some column has more than one component that counts. */
    private fun isTurned(m: DoubleArray): Boolean = (0 until 3).any { column ->
        val sizes = DoubleArray(3) { abs(m[column * 4 + it]) }.apply { sort() }
        sizes[1] > sizes[2] * 1e-4
    }

    /** [node]'s local matrix, column-major: its `matrix`, else `T · R · S`, each from [pose] first. */
    private fun local(node: JSONObject?, pose: Map<String, FloatArray>?): DoubleArray {
        node ?: return IDENTITY
        node.optJSONArray("matrix")?.takeIf { it.length() == 16 }?.let { m -> return DoubleArray(16) { m.optDouble(it, 0.0) } }
        fun value(path: String, index: Int) = pose?.get(path)?.get(index)?.toDouble() ?: component(node, path, index)
        val (tx, ty, tz) = List(3) { value("translation", it) }
        val (sx, sy, sz) = List(3) { value("scale", it) }
        val (x, y, z, w) = List(4) { value("rotation", it) }
        return doubleArrayOf(
            (1 - 2 * (y * y + z * z)) * sx, 2 * (x * y + z * w) * sx, 2 * (x * z - y * w) * sx, 0.0,
            2 * (x * y - z * w) * sy, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z + x * w) * sy, 0.0,
            2 * (x * z + y * w) * sz, 2 * (y * z - x * w) * sz, (1 - 2 * (x * x + y * y)) * sz, 0.0,
            tx, ty, tz, 1.0,
        )
    }

    /** `a · b`, both column-major. */
    private fun multiply(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { i ->
        val column = i / 4
        val row = i % 4
        (0 until 4).sumOf { k -> a[k * 4 + row] * b[column * 4 + k] }
    }

    /** Component [axis] of point `p[at..at+2]` moved by column-major [m]. */
    private fun transform(m: DoubleArray, p: FloatArray, at: Int, axis: Int) =
        m[axis] * p[at] + m[4 + axis] * p[at + 1] + m[8 + axis] * p[at + 2] + m[12 + axis]

    private fun transform(m: DoubleArray, p: DoubleArray, at: Int, axis: Int) =
        m[axis] * p[at] + m[4 + axis] * p[at + 1] + m[8 + axis] * p[at + 2] + m[12 + axis]
}
