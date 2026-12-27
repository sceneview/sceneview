package io.github.sceneview.loaders

import io.github.sceneview.collision.PickMesh
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * What tells the tapped part of a glTF model (#4386): the triangles of each mesh primitive and the
 * skin that moves them, read from its file. Filament gives neither back.
 *
 * A primitive whose triangles cannot be read (Draco, meshopt, sparse or `data:` buffers), and
 * every one of a model of more than [MAX_TRIANGLES], keeps the min / max box of its positions
 * instead. Morph targets are ignored, as they are by every box of the model.
 *
 * Filament-free and JVM-testable, like [GltfRestPose].
 */
internal class GltfPickGeometry private constructor(
    /** The mesh of each glTF node, `null` for a node without one. */
    val nodes: List<Node?>,
    /** The inverse bind matrices of each skin, one after the other, `null` where it has none. */
    val inverseBinds: List<FloatArray?>,
    private val roots: List<Tree>,
) {
    /**
     * One mesh primitive.
     *
     * @property mesh its triangles, or `null` when they are not known.
     * @property box its `[minX, minY, minZ, maxX, maxY, maxZ]`, or `null` when the glTF leaves it out.
     * @property isSurface `false` when it draws points or lines: no finger can aim at it.
     */
    class Shape(val mesh: PickMesh?, val box: DoubleArray?, val isSurface: Boolean = true)

    /** A node with a mesh. @property skin the index of its skin, or -1. */
    class Node(val shapes: List<Shape>, val skin: Int)

    /**
     * A root and all that is under it, parents before children, as gltfio creates the entities.
     *
     * @property nodes the glTF node, or the position among the entities, of each.
     * @property structure how many children and how many primitives each has.
     * @property places the matrix of each, then the center and the half extent of its box as
     * Filament keeps them, `NaN` where they are not known.
     * @property name the name of the root, or `null`.
     */
    class Tree(val nodes: IntArray, val structure: IntArray, val name: String? = null, places: () -> FloatArray) {
        val places by lazy(LazyThreadSafetyMode.NONE, places)

        /** What gltfio copies as it is: where each node stands and its box, not how it is turned. */
        val landmarks: List<Float> get() = valuesFrom(12)

        /** What stays once the app moves the nodes. */
        val boxes: List<Float> get() = valuesFrom(MATRIX_SIZE)

        /** Whether the box of all it draws is known, as a valid glTF has it. */
        val hasBoxes: Boolean
            get() = nodes.indices.all { structure[it * 2 + 1] == 0 || !places[it * PLACE_SIZE + MATRIX_SIZE].isNaN() }

        // + 0: a list tells -0 from 0.
        val position: List<Float> get() = (12..14).map { places[it] + 0f }

        private fun valuesFrom(first: Int) = places.indices.filter { it % PLACE_SIZE >= first }.map { places[it] + 0f }

        /** Whether every node has the matrix it has in [other], to the rounding of a float. */
        fun isPlacedLike(other: Tree): Boolean = places.indices.all {
            it % PLACE_SIZE >= MATRIX_SIZE || abs(places[it] - other.places[it]) <= 1e-3f * maxOf(1f, abs(places[it]))
        }

        fun distanceTo(other: Tree): Float {
            var sum = 0f
            for (i in 0 until minOf(places.size, other.places.size)) {
                val difference = abs(places[i] - other.places[i])
                if (!difference.isNaN()) sum += difference
            }
            return sum
        }
    }

    /**
     * The glTF node of each entity, from the trees the entities of an instance make, or `null` when
     * they are not those of this glTF.
     *
     * gltfio creates the entities root by root, but takes the roots out of a hash map: a model with
     * several is told apart by the shape of each tree, then by where it stands and its boxes. The
     * order is the asset's: every instance has it.
     *
     * A part is asked for long after the load, and the app may have moved the nodes since. The
     * triangles are in the space of their node, so two roots that draw the same mesh can take each
     * other's place. Two with the same boxes and other triangles cannot: one may stand where the file
     * has the other, and only their names tell. Anything less sure is `null`.
     *
     * @param mayHaveMoved `false` while the model loads, when each still stands where the file has it.
     */
    fun nodesInEntityOrder(entities: List<Tree>, mayHaveMoved: Boolean = true): IntArray? {
        if (entities.size != roots.size) return null
        val order = IntArray(entities.sumOf { it.nodes.size }) { -1 }
        val rootsByStructure = roots.groupBy { it.structure.asList() }
        for ((structure, alike) in entities.groupBy { it.structure.asList() }) {
            val pairs = pair(alike, rootsByStructure[structure].orEmpty(), mayHaveMoved) ?: return null
            for ((tree, root) in pairs) for (i in tree.nodes.indices) order[tree.nodes[i]] = root.nodes[i]
        }
        return order.takeIf { -1 !in it }
    }

    /**
     * Each of [entities] with one of [roots], all of the same structure. A scene can have thousands:
     * they are looked up by what gltfio copies, and compared only with those that share it.
     */
    private fun pair(entities: List<Tree>, roots: List<Tree>, mayHaveMoved: Boolean): List<Pair<Tree, Tree>>? {
        if (entities.size != roots.size) return null
        if (areAlike(roots)) return entities.zip(roots)
        val pairs = ArrayList<Pair<Tree, Tree>>(roots.size)
        val rootsLeft = LinkedHashSet(roots)
        var entitiesLeft = entities
        if (mayHaveMoved) {
            val named = entities.groupBy { it.name }
            for (lookalikes in roots.groupBy(Tree::boxes).values) {
                if (!canBeMistaken(lookalikes)) continue
                for (root in lookalikes) pairs += (named[root.name ?: return null]?.singleOrNull() ?: return null) to root
            }
            rootsLeft -= pairs.mapTo(HashSet()) { it.second }
            entitiesLeft = entities - pairs.mapTo(HashSet()) { it.first }
        }
        var compared = 0L
        val keys = listOf(Tree::landmarks, Tree::boxes, Tree::position)
        for ((step, key) in keys.withIndex()) {
            val rootsByKey = rootsLeft.groupByTo(HashMap(), key)
            entitiesLeft = entitiesLeft.filter { tree ->
                val candidates = rootsByKey[key(tree)]
                if (candidates.isNullOrEmpty()) return@filter true
                var nearest = candidates.lastIndex
                var distance = Float.POSITIVE_INFINITY
                for (i in candidates.indices.reversed()) {
                    if (candidates.size == 1 || distance == 0f) break
                    compared += tree.nodes.size
                    val other = tree.distanceTo(candidates[i])
                    if (other < distance) { distance = other; nearest = i }
                }
                if (compared > MAX_COMPARED) return null
                // Without the same boxes, only a root that has not moved is known.
                if (step == keys.lastIndex && !tree.isPlacedLike(candidates[nearest])) return@filter true
                val root = candidates.removeAt(nearest)
                rootsLeft -= root
                pairs += tree to root
                false
            }
        }
        return if (areAlike(rootsLeft)) pairs + entitiesLeft.zip(rootsLeft) else null
    }

    /** Whether one of [roots], which have the same boxes, could be given the triangles of another. */
    private fun canBeMistaken(roots: List<Tree>): Boolean = !areAlike(roots) && roots.first().hasBoxes &&
        roots.any { root -> root.nodes.any { index -> nodes[index]?.shapes.orEmpty().any { it.mesh != null } } }

    /** Whether all of [roots] draw the same meshes with the same skins, or there is none. */
    private fun areAlike(roots: Collection<Tree>): Boolean =
        roots.mapTo(HashSet()) { root -> root.nodes.map { index -> nodes[index]?.let { it.shapes to it.skin } } }.size <= 1

    companion object {
        /** Past this many, the boxes: 16 MB of heap, 23 MB with a skin, for as long as the model lives. */
        const val MAX_TRIANGLES = 1_000_000L

        /** How many values [Tree.places] has for each node: a matrix, then a box. */
        const val PLACE_SIZE = 16 + 6
        private const val MATRIX_SIZE = 16

        /** How many nodes [pair] compares before it gives up, and the model keeps its boxes. */
        private const val MAX_COMPARED = 1_000_000L

        private const val TRIANGLES = 4
        private const val TRIANGLE_STRIP = 5

        /** `null` for a glTF without a mesh. [read] is `GltfLimits`' reader of an accessor. */
        fun read(json: JSONObject, read: (index: Int) -> FloatArray?): GltfPickGeometry? {
            val nodes = json.optJSONArray("nodes") ?: return null
            val meshes = json.optJSONArray("meshes") ?: return null
            val accessors = json.optJSONArray("accessors") ?: return null
            val roots = roots(nodes, json.optJSONArray("scenes") ?: return null)
            val skinned = nodes.objects().filter { it.has("skin") }.mapTo(HashSet()) { it.optInt("mesh", -1) }
            val used = nodes.objects().map { it.optInt("mesh", -1) }.filter { it in 0 until meshes.length() }.toSet()
            val primitives = used.associateWith { mesh ->
                meshes.optJSONObject(mesh)?.optJSONArray("primitives").objects().filterNot { GltfBlendDepth.isPass(json, it) }
            }
            val isLight = primitives.values.sumOf { triangles(it, accessors) } <= MAX_TRIANGLES
            val shapes = primitives.mapValues { (mesh, items) ->
                items.map { primitive ->
                    shape(primitive, accessors, isSkinned = mesh in skinned, read.takeIf { isLight } ?: { null })
                }
            }
            if (shapes.isEmpty()) return null
            val withMesh = List(nodes.length()) { index ->
                val node = nodes.optJSONObject(index)
                shapes[node?.optInt("mesh", -1) ?: -1]?.let { Node(it, node!!.optInt("skin", -1)) }
            }
            return GltfPickGeometry(
                nodes = withMesh,
                roots = roots.map { tree(it, nodes, withMesh) },
                inverseBinds = json.optJSONArray("skins").objects().map { skin ->
                    skin.optInt("inverseBindMatrices", -1).takeIf { it >= 0 }?.let(read)
                },
            )
        }

        /**
         * The roots gltfio instantiates, the nodes of every scene and those no scene lists, and the cameras
         * and lights: `ModelNode` takes these out of their tree.
         */
        private fun roots(nodes: JSONArray, scenes: JSONArray): Set<Int> {
            val children = nodes.objects().flatMap { it.optJSONArray("children").ints() }.toSet()
            val listed = scenes.objects().flatMap { it.optJSONArray("nodes").ints() }
            return (listed + (0 until nodes.length()).filter { it !in children || isCameraOrLight(nodes, it) })
                .filterTo(LinkedHashSet()) { it in 0 until nodes.length() }
        }

        private fun isCameraOrLight(nodes: JSONArray, index: Int): Boolean = nodes.optJSONObject(index)?.let {
            it.has("camera") || it.optJSONObject("extensions")?.optJSONObject("KHR_lights_punctual")?.has("light") == true
        } == true

        private fun tree(root: Int, nodes: JSONArray, withMesh: List<Node?>): Tree {
            fun children(index: Int) =
                nodes.optJSONObject(index)?.optJSONArray("children").ints().filterNot { isCameraOrLight(nodes, it) }
            val order = ArrayList<Int>()
            fun add(index: Int) {
                check(order.size <= nodes.length()) { "the glTF nodes form a cycle" }
                order += index
                children(index).forEach(::add)
            }
            add(root)
            val structure = order.flatMap { index ->
                listOf(
                    children(index).size,
                    withMesh.getOrNull(index)?.shapes?.size ?: 0,
                )
            }
            return Tree(order.toIntArray(), structure.toIntArray(), nodes.optJSONObject(root)?.opt("name") as? String) {
                FloatArray(order.size * PLACE_SIZE) { Float.NaN }.also { places ->
                    order.forEachIndexed { i, index ->
                        val matrix = GltfRestPose.local(nodes.optJSONObject(index))
                        for (k in 0 until 16) places[i * PLACE_SIZE + k] = matrix[k].toFloat()
                        val boxes = withMesh.getOrNull(index)?.shapes?.mapNotNull { it.box }.orEmpty()
                        if (boxes.isNotEmpty()) for (axis in 0 until 3) {
                            val min = boxes.minOf { it[axis] }.toFloat()
                            val max = boxes.maxOf { it[axis + 3] }.toFloat()
                            places[i * PLACE_SIZE + 16 + axis] = (max + min) * 0.5f
                            places[i * PLACE_SIZE + 19 + axis] = (max - min) * 0.5f
                        }
                    }
                }
            }
        }

        private fun triangles(primitives: List<JSONObject>, accessors: JSONArray): Long =
            primitives.sumOf { primitive ->
                fun count(accessor: Int) = accessors.optJSONObject(accessor)?.optLong("count", 0) ?: 0
                val vertices = count(primitive.optJSONObject("attributes")?.optInt("POSITION", -1) ?: -1)
                maxOf(vertices, count(primitive.optInt("indices", -1))) / 3
            }

        private fun shape(
            primitive: JSONObject,
            accessors: JSONArray,
            isSkinned: Boolean,
            read: (index: Int) -> FloatArray?,
        ): Shape {
            val mode = primitive.optInt("mode", TRIANGLES)
            val attributes = primitive.optJSONObject("attributes")
            fun attribute(name: String) = attributes?.optInt(name, -1)?.takeIf { it >= 0 }
            val position = attribute("POSITION") ?: return Shape(null, null, isSurface = false)
            val box = box(accessors.optJSONObject(position))
            if (mode != TRIANGLES && mode != TRIANGLE_STRIP) return Shape(null, box, isSurface = false)
            val positions = read(position)
            // Exact as floats: a mesh under the limit has fewer than 2^24 vertices.
            val indices = primitive.optInt("indices", -1).takeIf { it >= 0 }?.let(read)
                ?.let { i -> IntArray(i.size) { i[it].toInt() } }
            val mesh = if (positions == null || (indices == null && primitive.has("indices"))) null else PickMesh.of(
                positions,
                if (mode == TRIANGLES) indices else stripTriangles(indices ?: IntArray(positions.size / 3) { it }),
                if (isSkinned) attribute("JOINTS_0")?.let(read) else null,
                if (isSkinned) attribute("WEIGHTS_0")?.let(read) else null,
            )?.takeIf { it.isSkinned || !isSkinned }
            return Shape(mesh, box)
        }

        /** The corners of each triangle of a strip, every other one turned back to face the same way. */
        private fun stripTriangles(strip: IntArray): IntArray {
            val count = maxOf(strip.size - 2, 0)
            return IntArray(count * 3) { at ->
                val triangle = at / 3
                val corner = at % 3
                strip[triangle + if (triangle % 2 == 1 && corner > 0) 3 - corner else corner]
            }
        }

        /** A POSITION accessor's min / max, which glTF gives as stored, before it is normalised. */
        private fun box(accessor: JSONObject?): DoubleArray? {
            val min = accessor?.optJSONArray("min")?.takeIf { it.length() >= 3 } ?: return null
            val max = accessor.optJSONArray("max")?.takeIf { it.length() >= 3 } ?: return null
            val unit = if (!accessor.optBoolean("normalized", false)) 1.0 else when (accessor.optInt("componentType", 0)) {
                5120 -> 127.0
                5121 -> 255.0
                5122 -> 32767.0
                5123 -> 65535.0
                else -> 1.0
            }
            return DoubleArray(6) { (if (it < 3) min.optDouble(it) else max.optDouble(it - 3)) / unit }
                .takeIf { box -> box.all { it.isFinite() } }
        }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).map { optJSONObject(it) ?: JSONObject() }

        private fun JSONArray?.ints(): List<Int> =
            if (this == null) emptyList() else (0 until length()).map { optInt(it, -1) }
    }
}
