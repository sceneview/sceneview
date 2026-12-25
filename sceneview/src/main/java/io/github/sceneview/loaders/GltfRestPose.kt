package io.github.sceneview.loaders

import org.json.JSONArray
import org.json.JSONObject
import java.util.BitSet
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
 * such a primitive is measured from its vertices too. An indexed primitive contributes only the
 * vertices it draws. Both poses share a bounded [GltfLimits.PoseReader].
 *
 * Filament-free and JVM-testable, like [GltfLimits].
 */
internal class GltfRestPose(
    private val json: JSONObject,
    private val reader: GltfLimits.PoseReader,
) {
    // Translation does not change size. Keep each rigid primitive's most recent linear transform
    // and tight box so moving it at t=0 needs no second traversal, even at the vertex limit.
    private class RigidBounds(val linear: DoubleArray, val bounds: Bounds)
    private val rigid = mutableMapOf<JSONObject, RigidBounds>()

    var tipsComplete = true
        private set

    /**
     * The value every animation gives each node's `translation`, `rotation` or `scale` at time 0,
     * the last animation winning, as `ModelNode(autoAnimate = true)` applies them. A value equal to
     * the node's own is left out, as is a track of a single key, which gltfio does not play. Empty
     * when none is left, `null` when a value cannot be told.
     */
    fun startPose(): Map<Int, Map<String, FloatArray>>? {
        val nodes = json.optJSONArray("nodes") ?: return null
        val animations = json.optJSONArray("animations") ?: return emptyMap()
        val accessors = json.optJSONArray("accessors") ?: return null
        val outputs = LinkedHashMap<Pair<Int, String>, JSONObject>()
        for (a in 0 until animations.length()) {
            val animation = animations.optJSONObject(a) ?: continue
            val samplers = animation.optJSONArray("samplers") ?: return null
            // gltfio builds all samplers together, including unused and overwritten ones.
            if (!validSamplers(samplers, accessors)) return null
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
            val values = reader.first(sampler.optInt("output", -1), at + 1)
            if (values == null || values.size != (at + 1) * size || !values.all { it.isFinite() }) return null
            val value = values.copyOfRange(at * size, (at + 1) * size)
            // Even a tiny local difference can move metres under an ancestor's unit conversion.
            if (value.indices.all { value[it] == component(item, path, it).toFloat() }) continue
            pose.getOrPut(node) { HashMap() }[path] = value
        }
        return pose
    }

    /** Reject known unusable clips before doing a second geometry pass. The Animator has final say. */
    private fun validSamplers(samplers: JSONArray, accessors: JSONArray): Boolean {
        for (i in 0 until samplers.length()) {
            val sampler = samplers.optJSONObject(i) ?: return false
            val input = accessors.optJSONObject(sampler.optInt("input", -1)) ?: return false
            val output = accessors.optJSONObject(sampler.optInt("output", -1)) ?: return false
            if (input.has("sparse") || output.has("sparse") ||
                !input.has("bufferView") || !output.has("bufferView")
            ) return false
            val keys = input.optLong("count", 0)
            if (keys !in 1..Int.MAX_VALUE.toLong()) return false
            if (reader.timeline(sampler.optInt("input", -1), forEnvelope = false) == null) return false
            val expected = keys * if (sampler.optString("interpolation") == "CUBICSPLINE") 3 else 1
            val count = output.optLong("count", 0)
            // Morph weights have one scalar per target at each key.
            if (count <= 0 || count % expected != 0L) return false
            if (count != expected && output.optString("type") != "SCALAR") return false
        }
        return true
    }

    /**
     * `[minX, minY, minZ, maxX, maxY, maxZ]` in asset space. Keep gltfio's box when it is
     * equivalent or a primitive cannot be measured. A start pose needs readable skinning data:
     * moving the entire box by every joint can be several times too large once posed.
     */
    fun bounds(
        tips: MutableMap<Int, JointTip>? = null,
        pose: Map<Int, Map<String, FloatArray>> = emptyMap(),
    ): FloatArray? {
        val nodes = json.optJSONArray("nodes") ?: return null
        val meshes = json.optJSONArray("meshes") ?: return null
        val accessors = json.optJSONArray("accessors") ?: return null
        val skins = json.optJSONArray("skins")
        if (!reader.reserveParts(nodes.length())) return null
        val world = WorldTransforms(nodes, pose)
        val bounds = Bounds()
        val posed = pose.isNotEmpty()
        var measured = posed
        var skinned = false
        // An optional rigid pass must never displace a skin, whatever the node order.
        val instantiated = world.instantiated(json.optJSONArray("scenes"))
        val ordered = if (skins == null || posed) instantiated else {
            val (rigs, others) = instantiated.partition { nodes.optJSONObject(it)?.has("skin") == true }
            rigs + others
        }
        for (node in ordered) {
            val item = nodes.optJSONObject(node) ?: continue
            val mesh = meshes.optJSONObject(item.optInt("mesh", -1)) ?: continue
            val skin = skins?.optJSONObject(item.optInt("skin", -1))
            val joints = skin?.let { jointMatrices(it, world, tips) ?: return null }
            if (!joints.isNullOrEmpty()) skinned = true
            val primitives = mesh.optJSONArray("primitives") ?: continue
            if (!reader.reserveParts(primitives.length())) return null
            for (p in 0 until primitives.length()) {
                val primitive = primitives.optJSONObject(p) ?: continue
                val attributes = primitive.optJSONObject("attributes") ?: continue
                val position = attributes.optInt("POSITION", -1).takeIf { it >= 0 } ?: continue
                val accessor = accessors.optJSONObject(position) ?: return null
                val morphs = positionMorphs(primitive, item, mesh, skinned && !posed) ?: return null
                val count = accessor.optLong("count", 0)
                val mode = primitive.optInt("mode", 4)
                val indexed = primitive.has("indices")
                val indices = if (indexed) {
                    reader.indices(primitive.optInt("indices", -1), count, mode, !posed && !joints.isNullOrEmpty())
                } else null
                if (indices != null && indices.isEmpty) {
                    measured = true
                    continue
                }
                val displaced = if (morphs.isNotEmpty()) displace(position, count, morphs) else null
                val readable = (!indexed || indices != null) && (morphs.isEmpty() || displaced != null)
                val selected = indices?.cardinality()?.toLong() ?: count
                val subset = indices?.takeIf { selected < count }
                if (!joints.isNullOrEmpty()) {
                    if (readable && count in 1..GltfLimits.MAX_VERTICES.toLong() &&
                        accessor.optString("type") == "VEC3" && reader.visit(selected, restSkin = !posed) &&
                        addSkinned(primitive, count.toInt(), subset, joints, bounds, displaced)
                    ) continue
                    if (posed || !reader.reserveParts(joints.size)) return null
                    tipsComplete = false
                    // Every point lies in the box and moves by a weighted mean of these matrices.
                    val box = extent(accessor, morphs, accessors) ?: return null
                    joints.forEach { bounds.addBox(it.matrix, box) }
                    continue
                }

                val matrix = world[node]
                val flattened = mode in 4..6 && singular(matrix)
                if (flattened && !canSpanSurface(matrix, extent(accessor, morphs, accessors))) {
                    measured = true
                    continue
                }
                if (accessor.optBoolean("normalized")) measured = true
                val refine = displaced != null || subset != null || flattened || isTurned(matrix) ||
                    !accessor.has("min") || !accessor.has("max")
                // Even with distinct indices an isolated collinear face can own an extremum.
                // Keep the metadata path for a standalone triangle and large aligned meshes.
                val checkFaces = mode in 4..6 && count in 3..GltfLimits.SYNC_VERTICES.toLong() &&
                    (count > 3 || ordered.size > 1 || primitives.length() > 1) &&
                    (indexed || mode != 4 || count % 3 == 0L)
                if (readable && (refine || checkFaces)) {
                    val part = rigidBounds(primitive, position, accessor, subset, matrix, displaced)
                    if (part != null) {
                        bounds.add(part, matrix[12], matrix[13], matrix[14])
                        if (refine || part.trimmed) measured = true
                        continue
                    }
                }
                bounds.addBox(matrix, extent(accessor, morphs, accessors) ?: return null)
            }
        }
        return if (skinned || measured) bounds.result() else null
    }

    private class Morph(val position: Int, val weight: Float)

    /** Entirely rigid models keep Filament's box. Animated weights require a different pose. */
    private fun positionMorphs(
        primitive: JSONObject,
        node: JSONObject,
        mesh: JSONObject,
        measureInitial: Boolean,
    ): List<Morph>? {
        val targets = primitive.optJSONArray("targets") ?: return emptyList()
        if (!reader.reserveParts(targets.length())) return null
        val weights = node.optJSONArray("weights") ?: mesh.optJSONArray("weights")
        return buildList {
            for (t in 0 until targets.length()) {
                val target = targets.optJSONObject(t) ?: return null
                if (!target.has("POSITION")) continue
                if (!measureInitial) return null
                val weight = weights?.getDouble(t)?.toFloat() ?: 0f
                if (!weight.isFinite()) return null
                if (weight != 0f) add(Morph(target.getInt("POSITION"), weight))
            }
        }
    }

    /** Never write a node's initial weights into the shared POSITION cache. */
    private fun displace(position: Int, count: Long, morphs: List<Morph>): FloatArray? {
        if (count !in 1..GltfLimits.MAX_VERTICES.toLong() || !reader.visit(count * morphs.size)) return null
        val result = reader.floats(position)?.copyOf() ?: return null
        for (morph in morphs) {
            val delta = reader.floats(morph.position) ?: return null
            if (delta.size != result.size) return null
            for (i in result.indices) result[i] += delta[i] * morph.weight
        }
        return result
    }

    /** Bound unavailable displacements before transforming the primitive or its joint boxes. */
    private fun extent(accessor: JSONObject, morphs: List<Morph>, accessors: JSONArray): DoubleArray? {
        val box = extent(accessor) ?: return null
        for (morph in morphs) {
            val delta = extent(accessors.optJSONObject(morph.position) ?: return null) ?: return null
            for (axis in 0..2) {
                val a = delta[axis] * morph.weight
                val b = delta[axis + 3] * morph.weight
                box[axis] += minOf(a, b)
                box[axis + 3] += maxOf(a, b)
            }
        }
        return box
    }

    /** Draw each selected vertex once. Keep shared positions in their original order. */
    private class Vertices(val positions: FloatArray, val subset: BitSet?) {
        val count = subset?.cardinality() ?: (positions.size / 3)
    }

    private fun vertices(position: Int, accessor: JSONObject, subset: BitSet?, displaced: FloatArray?): Vertices? {
        val count = accessor.optLong("count", 0)
        if (accessor.optString("type") != "VEC3" || !reader.visit(subset?.cardinality()?.toLong() ?: count)) return null
        return Vertices(displaced ?: reader.floats(position) ?: return null, subset)
    }

    private fun rigidBounds(
        primitive: JSONObject,
        position: Int,
        accessor: JSONObject,
        indices: BitSet?,
        matrix: DoubleArray,
        displaced: FloatArray?,
    ): Bounds? {
        val previous = if (displaced == null) rigid[primitive] else null
        if (previous != null && (0 until 12).all { previous.linear[it] == matrix[it] }) return previous.bounds
        val vertices = vertices(position, accessor, indices, displaced) ?: return null
        val linear = matrix.copyOf().apply { fill(0.0, 12, 15) }
        val part = Bounds()
        part.addVertices(linear, vertices, reader.surface(primitive, vertices.positions.size / 3))
        if (displaced == null) rigid[primitive] = RigidBounds(linear, part)
        return part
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
        tips: MutableMap<Int, JointTip>?,
    ): List<Joint>? {
        val joints = skin.optJSONArray("joints") ?: return emptyList()
        if (joints.length() > GltfLimits.MAX_SKIN_JOINTS || !reader.reserveParts(joints.length())) return null
        val inverseBinds = skin.optInt("inverseBindMatrices", -1).takeIf { it >= 0 }?.let { reader.floats(it) ?: return null }
        if (inverseBinds != null && inverseBinds.size < joints.length() * 16) return null
        return List(joints.length()) { j ->
            val joint = joints.optInt(j, -1).takeIf { it in 0 until world.count } ?: return null
            val inverseBind = inverseBinds?.let { m -> DoubleArray(16) { m[j * 16 + it].toDouble() } } ?: IDENTITY
            Joint(multiply(world[joint], inverseBind), inverseBind, tips?.getOrPut(joint) { JointTip() })
        }
    }

    /** Returns false when the primitive needs the conservative joint-box fallback. */
    private fun addSkinned(
        primitive: JSONObject,
        count: Int,
        subset: BitSet?,
        joints: List<Joint>,
        bounds: Bounds,
        displaced: FloatArray?,
    ): Boolean {
        // The Android gltfio loader binds just one vec4 of joint indices and weights.
        val attributes = primitive.getJSONObject("attributes")
        val position = attributes.getInt("POSITION")
        val joint = attributes.optInt("JOINTS_0", -1)
        val weight = attributes.optInt("WEIGHTS_0", -1)
        val part = Bounds()
        if (reader.cacheSkin(count, position, joint, weight)) {
            val positions = displaced ?: reader.floats(position) ?: return false
            val indices = reader.floats(joint) ?: return false
            val weights = reader.floats(weight) ?: return false
            if (indices.size != count * 4 || weights.size != count * 4) return false
            val vertices = Vertices(positions, subset)
            val surface = reader.surface(primitive, count)
            if (!skin(vertices, vertices.count, indices, weights, joints, part, surface)) return false
        } else {
            // The input can dwarf the cache, even on a worker. Reuse one block and gather
            // sparse selections directly so a few indices cannot force a full mesh decode.
            val positions = if (displaced == null) reader.attribute(position, count, 3) else null
            val indices = reader.attribute(joint, count, 4) ?: return false
            val weights = reader.attribute(weight, count, 4) ?: return false
            val size = subset?.cardinality() ?: count
            val block = minOf(size, 4096)
            val selected = subset?.let { IntArray(block) }
            val vertices = Vertices(FloatArray(block * 3), null)
            val ids = FloatArray(block * 4)
            val factors = FloatArray(block * 4)
            var next = 0
            for (first in 0 until size step block) {
                val length = minOf(size - first, block)
                if (subset != null && selected != null) {
                    for (i in 0 until length) {
                        selected[i] = subset.nextSetBit(next)
                        next = selected[i] + 1
                    }
                }
                if (displaced == null) {
                    if (positions == null) return false
                    positions.read(vertices.positions, first, length, selected)
                } else if (selected == null) {
                    displaced.copyInto(vertices.positions, 0, first * 3, (first + length) * 3)
                } else {
                    for (i in 0 until length) {
                        val at = selected[i] * 3
                        displaced.copyInto(vertices.positions, i * 3, at, at + 3)
                    }
                }
                indices.read(ids, first, length, selected)
                weights.read(factors, first, length, selected)
                if (!skin(vertices, length, ids, factors, joints, part)) return false
            }
        }
        if (primitive.optInt("mode", 4) !in 4..6 || !part.isPoint) bounds.add(part)
        return true
    }

    private fun skin(
        vertices: Vertices,
        length: Int,
        joints: FloatArray,
        weights: FloatArray,
        jointMatrices: List<Joint>,
        part: Bounds,
        surface: GltfLimits.Surface? = null,
    ): Boolean {
        val positions = vertices.positions
        val tips = if (surface != null && jointMatrices.any { it.tip != null }) {
            arrayOfNulls<Joint>(positions.size / 3)
        } else null
        var next = 0
        for (i in 0 until length) {
            val v = vertices.subset?.nextSetBit(next) ?: i
            next = v + 1
            var total = 0.0
            var singleJoint: Joint? = null
            var used = 0
            var x = 0.0
            var y = 0.0
            var z = 0.0
            for (k in 0 until 4) {
                val weight = weights[v * 4 + k].toDouble()
                if (weight == 0.0) continue
                val joint = jointMatrices.getOrNull(joints[v * 4 + k].toInt()) ?: return false
                singleJoint = if (used++ == 0) joint else null
                total += weight
                x += weight * transform(joint.matrix, positions, v * 3, 0)
                y += weight * transform(joint.matrix, positions, v * 3, 1)
                z += weight * transform(joint.matrix, positions, v * 3, 2)
            }
            // gltfio divides float weights by their sum on load, whatever its sign or size.
            // A vertex without any weight cannot exclude its neighbours from the old rest box.
            if (!x.isFinite() || !y.isFinite() || !z.isFinite() || !total.isFinite()) return false
            if (total == 0.0) {
                surface?.set(v, Double.NaN, Double.NaN, Double.NaN)
                continue
            }
            if (surface == null) {
                singleJoint?.let { it.tip?.include(it.inverseBind, positions, v * 3) }
                part.add(x / total, y / total, z / total)
            } else {
                surface.set(v, x / total, y / total, z / total)
                if (tips != null) tips[v] = singleJoint
            }
        }
        surface?.let {
            part.addSurface(it) { v ->
                tips?.get(v)?.let { joint -> joint.tip?.include(joint.inverseBind, positions, v * 3) }
            }
        }
        return true
    }

    /** Only metadata here. All payload access goes through the bounded reader. */
    private fun extent(accessor: JSONObject): DoubleArray? {
        val min = accessor.optJSONArray("min") ?: return null
        val max = accessor.optJSONArray("max") ?: return null
        if (min.length() < 3 || max.length() < 3) return null
        val normalized = accessor.optBoolean("normalized")
        val type = accessor.optInt("componentType")
        return DoubleArray(6) {
            val value = if (it < 3) min.optDouble(it) else max.optDouble(it - 3)
            if (normalized) GltfLimits.normalize(value.toFloat(), type).toDouble() else value
        }.takeIf { box -> box.all { it.isFinite() } && (0..2).all { box[it] <= box[it + 3] } }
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
            box[0] = minOf(box[0], x); box[1] = minOf(box[1], y); box[2] = minOf(box[2], z)
            box[3] = maxOf(box[3], x); box[4] = maxOf(box[4], y); box[5] = maxOf(box[5], z)
        }

        val isPoint get() = (0..2).all { box[it] == box[it + 3] }

        fun add(part: Bounds, x: Double = 0.0, y: Double = 0.0, z: Double = 0.0) {
            if (part.box[0] > part.box[3]) return
            add(part.box[0] + x, part.box[1] + y, part.box[2] + z)
            add(part.box[3] + x, part.box[4] + y, part.box[5] + z)
        }

        var trimmed = false
            private set

        inline fun addSurface(surface: GltfLimits.Surface, include: (Int) -> Unit = {}): BitSet {
            val mask = surface.visible()
            val points = surface.points
            var v = mask.nextSetBit(0)
            while (v >= 0) {
                val at = v * 3
                if (!points[at].isNaN()) {
                    add(points[at], points[at + 1], points[at + 2])
                    include(v)
                }
                v = mask.nextSetBit(v + 1)
            }
            return mask
        }

        fun addVertices(matrix: DoubleArray, vertices: Vertices, surface: GltfLimits.Surface?) {
            val positions = vertices.positions
            var next = 0
            for (i in 0 until vertices.count) {
                val vertex = vertices.subset?.nextSetBit(next) ?: i
                next = vertex + 1
                val at = vertex * 3
                val x = transform(matrix, positions, at, 0)
                val y = transform(matrix, positions, at, 1)
                val z = transform(matrix, positions, at, 2)
                require(x.isFinite() && y.isFinite() && z.isFinite())
                if (surface == null) add(x, y, z) else surface.set(vertex, x, y, z)
            }
            if (surface == null) return
            val visible = addSurface(surface)
            if (vertices.subset != null) return
            // Do not replace the native box if the discarded vertices were inside it.
            var v = visible.nextClearBit(0)
            while (v < positions.size / 3) {
                for (axis in 0..2) {
                    val value = surface.points[v * 3 + axis]
                    if (value < box[axis] || value > box[axis + 3]) {
                        trimmed = true
                        return
                    }
                }
                v = visible.nextClearBit(v + 1)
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

        fun result(): FloatArray? = FloatArray(6) { box[it].toFloat() }.takeIf { it.all(Float::isFinite) }
    }

    private companion object {
        private val IDENTITY = DoubleArray(16) { if (it % 5 == 0) 1.0 else 0.0 }

        /** The components of each animated path that moves a node. */
        private val COMPONENTS = mapOf("translation" to 3, "rotation" to 4, "scale" to 3)

        // A triangle needs two independent directions even when vertex reads are over
        // budget. Test exact zeros only: tiny nonzero scales can still produce metre-high faces.
        private fun canSpanSurface(m: DoubleArray, box: DoubleArray?): Boolean {
            for (i in 0..1) for (j in i + 1..2) {
                if (box != null && (box[i] == box[i + 3] || box[j] == box[j + 3])) continue
                val a = i * 4
                val b = j * 4
                if (m[a] * m[b + 1] != m[a + 1] * m[b] ||
                    m[a] * m[b + 2] != m[a + 2] * m[b] ||
                    m[a + 1] * m[b + 2] != m[a + 2] * m[b + 1]
                ) return true
            }
            return false
        }

        /** Component [index] of [node]'s own `translation`, `rotation` or `scale`, or its default. */
        private fun component(node: JSONObject, path: String, index: Int): Double {
            val default = if (path == "scale" || (path == "rotation" && index == 3)) 1.0 else 0.0
            return node.optJSONArray(path)?.optDouble(index, default) ?: default
        }

        private fun singular(m: DoubleArray): Boolean =
            m[0] * (m[5] * m[10] - m[6] * m[9]) -
                m[4] * (m[1] * m[10] - m[2] * m[9]) +
                m[8] * (m[1] * m[6] - m[2] * m[5]) == 0.0

        // A very thin parent can align the columns while two local axes still contribute
        // equally to one output coordinate. Check rows as well as columns.
        private fun isTurned(m: DoubleArray): Boolean = (0..2).any { i ->
            mixed(m[4 * i], m[4 * i + 1], m[4 * i + 2]) || mixed(m[i], m[i + 4], m[i + 8])
        }

        private fun mixed(x: Double, y: Double, z: Double): Boolean {
            val threshold = maxOf(abs(x), abs(y), abs(z)) * 1e-4
            return if (abs(x) > threshold) abs(y) > threshold || abs(z) > threshold
            else abs(y) > threshold && abs(z) > threshold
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
}
