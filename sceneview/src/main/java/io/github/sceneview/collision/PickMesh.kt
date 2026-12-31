package io.github.sceneview.collision

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A ray asked which part of a model it meets, in `Double`s: the inverse of a model's scale can be
 * large, and a part thin.
 *
 * Distances are counted in lengths of the direction, so they are the same in every space the ray is
 * moved [into].
 */
internal class PickRay(
    val originX: Double,
    val originY: Double,
    val originZ: Double,
    val directionX: Double,
    val directionY: Double,
    val directionZ: Double,
) {

    /**
     * This ray in the local space the column-major matrix [world] leads out of, or `null` when
     * nothing can be seen there: a scale of 0 on some axis.
     */
    fun into(world: FloatArray): PickRay? {
        val a = world[0].toDouble(); val b = world[4].toDouble(); val c = world[8].toDouble()
        val d = world[1].toDouble(); val e = world[5].toDouble(); val f = world[9].toDouble()
        val g = world[2].toDouble(); val h = world[6].toDouble(); val i = world[10].toDouble()
        val determinant = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        if (determinant == 0.0 || !determinant.isFinite()) return null
        val x = originX - world[12]
        val y = originY - world[13]
        val z = originZ - world[14]
        fun localX(x: Double, y: Double, z: Double) =
            ((e * i - f * h) * x + (c * h - b * i) * y + (b * f - c * e) * z) / determinant
        fun localY(x: Double, y: Double, z: Double) =
            ((f * g - d * i) * x + (a * i - c * g) * y + (c * d - a * f) * z) / determinant
        fun localZ(x: Double, y: Double, z: Double) =
            ((d * h - e * g) * x + (b * g - a * h) * y + (a * e - b * d) * z) / determinant
        return PickRay(
            localX(x, y, z), localY(x, y, z), localZ(x, y, z),
            localX(directionX, directionY, directionZ),
            localY(directionX, directionY, directionZ),
            localZ(directionX, directionY, directionZ),
        )
    }

    /** Where it enters [box] (`[minX, minY, minZ, maxX, maxY, maxZ]`): 0 from inside, [PickMesh.MISS] past it. */
    fun boxEntry(box: DoubleArray): Double {
        var from = 0.0
        var to = Double.POSITIVE_INFINITY
        for (axis in 0 until 3) {
            val origin = if (axis == 0) originX else if (axis == 1) originY else originZ
            val direction = if (axis == 0) directionX else if (axis == 1) directionY else directionZ
            if (direction == 0.0) {
                if (origin < box[axis] || origin > box[axis + 3]) return PickMesh.MISS
                continue
            }
            val one = (box[axis] - origin) / direction
            val other = (box[axis + 3] - origin) / direction
            from = max(from, min(one, other))
            to = min(to, max(one, other))
            if (from > to) return PickMesh.MISS
        }
        return from
    }
}

/**
 * The triangles of one piece of a model, small enough to be kept as long as the model is, and asked
 * where a ray meets them: how the tapped part of a model is told from its neighbours.
 *
 * A vertex takes 6 bytes, 16 bits per axis across the mesh's own box: 0.06 mm on a 4 m car. A skinned
 * one takes 8 more for its joints. Every [CHUNK] triangles in a row have a box, one per joint
 * that moves them, so that a ray reads the triangles of the few it crosses: the cost of a tap
 * follows what is under the finger, not the size of the model.
 */
internal class PickMesh private constructor(
    private val positions: ShortArray,
    private val low: DoubleArray,
    private val step: DoubleArray,
    private val indices16: ShortArray?,
    private val indices32: IntArray?,
    private val corners: Int,
    private val joints: ByteArray?,
    private val weights: ByteArray?,
) {
    /** The boxes of chunk `i` are those from `chunkStarts[i]` to `chunkStarts[i + 1]`, 6 values each. */
    private val chunkStarts: IntArray
    private val chunkBoxes: ShortArray

    /** The joint each box follows, in a skinned mesh. */
    private val chunkJoints: ByteArray?

    init {
        val chunks = (corners + CHUNK_CORNERS - 1) / CHUNK_CORNERS
        val starts = IntArray(chunks + 1)
        val boxes = Shorts(chunks * 6)
        val movedBy = if (joints != null) Bytes(chunks * 2) else null
        // Where each joint has its box within the chunk being read, or -1.
        val boxOf = IntArray(MAX_JOINTS) { -1 }
        for (chunk in 0 until chunks) {
            val first = boxes.size / 6
            starts[chunk] = first
            for (corner in chunk * CHUNK_CORNERS until min(corners, (chunk + 1) * CHUNK_CORNERS)) {
                val vertex = vertexAt(corner)
                if (joints == null) {
                    boxes.include(first, positions, vertex)
                } else {
                    for (k in vertex * 4 until vertex * 4 + 4) {
                        if (weights!![k].toInt() == 0) continue
                        val joint = joints[k].toInt() and 0xFF
                        if (boxOf[joint] < 0) {
                            boxOf[joint] = boxes.size / 6
                            movedBy!!.add(joints[k])
                        }
                        boxes.include(boxOf[joint], positions, vertex)
                    }
                }
            }
            if (movedBy != null) for (box in first until movedBy.size) boxOf[movedBy[box].toInt() and 0xFF] = -1
        }
        starts[chunks] = boxes.size / 6
        chunkStarts = starts
        chunkBoxes = boxes.toArray()
        chunkJoints = movedBy?.toArray()
    }

    /** Whether its vertices follow joints: see [distanceSkinned]. */
    val isSkinned: Boolean get() = joints != null

    val triangleCount: Int get() = corners / 3

    /** The memory it keeps. */
    val byteCount: Long
        get() = 2L * (positions.size + (indices16?.size ?: 0) + chunkBoxes.size) +
            4L * ((indices32?.size ?: 0) + chunkStarts.size) +
            (joints?.size ?: 0) + (weights?.size ?: 0) + (chunkJoints?.size ?: 0)

    private fun vertexAt(corner: Int): Int = when {
        indices16 != null -> indices16[corner].toInt() and 0xFFFF
        indices32 != null -> indices32[corner]
        else -> corner
    }

    private fun coordinate(quantized: Short, axis: Int): Double =
        low[axis] + (quantized.toInt() and 0xFFFF) * step[axis]

    /**
     * How far along [ray], in world space, it meets this mesh drawn with the column-major matrix
     * [world], or [MISS] when it does not before [maxDistance].
     *
     * @param cullBackFaces does not see a triangle from behind, as a single-sided material: its
     * front is where its corners turn counterclockwise, as in glTF. A mirroring matrix changes
     * nothing to it, as glTF asks.
     */
    fun distance(
        ray: PickRay,
        world: FloatArray,
        cullBackFaces: Boolean,
        maxDistance: Double = MISS,
    ): Double {
        val local = ray.into(world) ?: return MISS
        val triangle = DoubleArray(9)
        val box = DoubleArray(6)
        var nearest = maxDistance
        for (chunk in 0 until chunkStarts.size - 1) {
            box.empty()
            for (at in chunkStarts[chunk] until chunkStarts[chunk + 1]) {
                for (axis in 0 until 3) {
                    box[axis] = min(box[axis], coordinate(chunkBoxes[at * 6 + axis], axis))
                    box[axis + 3] = max(box[axis + 3], coordinate(chunkBoxes[at * 6 + axis + 3], axis))
                }
            }
            if (local.boxEntry(box) >= nearest) continue
            nearest = nearestInChunk(chunk, local, cullBackFaces, nearest, triangle) { vertex, into ->
                for (axis in 0 until 3) triangle[into + axis] = coordinate(positions[vertex * 3 + axis], axis)
            }
        }
        return if (nearest < maxDistance) nearest else MISS
    }

    /**
     * As [distance], with each vertex where its joints have moved it.
     *
     * @param matrices the column-major matrix of each joint, one after the other: its transform in
     * the world times its inverse bind matrix, see [jointMatrices].
     */
    fun distanceSkinned(ray: PickRay, matrices: FloatArray, maxDistance: Double = MISS): Double {
        val joints = joints ?: return MISS
        val weights = weights ?: return MISS
        val chunkJoints = chunkJoints ?: return MISS
        val jointCount = matrices.size / 16
        val triangle = DoubleArray(9)
        val box = DoubleArray(6)
        var nearest = maxDistance
        for (chunk in 0 until chunkStarts.size - 1) {
            box.empty()
            for (at in chunkStarts[chunk] until chunkStarts[chunk + 1]) {
                val joint = chunkJoints[at].toInt() and 0xFF
                if (joint < jointCount) box.include(
                    matrices, joint * 16,
                    coordinate(chunkBoxes[at * 6], 0),
                    coordinate(chunkBoxes[at * 6 + 1], 1),
                    coordinate(chunkBoxes[at * 6 + 2], 2),
                    coordinate(chunkBoxes[at * 6 + 3], 0),
                    coordinate(chunkBoxes[at * 6 + 4], 1),
                    coordinate(chunkBoxes[at * 6 + 5], 2),
                )
            }
            if (box[0] > box[3] || ray.boxEntry(box) >= nearest) continue
            nearest = nearestInChunk(chunk, ray, false, nearest, triangle) { vertex, into ->
                var total = 0.0
                for (axis in 0 until 3) triangle[into + axis] = 0.0
                for (k in vertex * 4 until vertex * 4 + 4) {
                    val joint = joints[k].toInt() and 0xFF
                    val weight = (weights[k].toInt() and 0xFF).toDouble()
                    if (weight == 0.0 || joint >= jointCount) continue
                    total += weight
                    val x = coordinate(positions[vertex * 3], 0)
                    val y = coordinate(positions[vertex * 3 + 1], 1)
                    val z = coordinate(positions[vertex * 3 + 2], 2)
                    for (axis in 0 until 3) {
                        triangle[into + axis] += weight * moved(matrices, joint * 16, axis, x, y, z)
                    }
                }
                for (axis in 0 until 3) triangle[into + axis] /= total
            }
        }
        return if (nearest < maxDistance) nearest else MISS
    }

    private inline fun nearestInChunk(
        chunk: Int,
        ray: PickRay,
        cullBackFaces: Boolean,
        maxDistance: Double,
        triangle: DoubleArray,
        readVertex: (vertex: Int, into: Int) -> Unit,
    ): Double {
        var nearest = maxDistance
        var corner = chunk * CHUNK_CORNERS
        val end = min(corners, corner + CHUNK_CORNERS)
        while (corner < end) {
            for (k in 0 until 3) readVertex(vertexAt(corner + k), k * 3)
            nearest = min(nearest, triangleDistance(ray, triangle, cullBackFaces))
            corner += 3
        }
        return nearest
    }

    /** A growing `ShortArray` of unsigned boxes. */
    private class Shorts(capacity: Int) {
        private var values = ShortArray(max(capacity, 6))
        var size = 0
            private set

        /** Widens box [index], the next one to add or one already there, to [vertex]. */
        fun include(index: Int, positions: ShortArray, vertex: Int) {
            val at = index * 6
            val isNew = at == size
            if (isNew) {
                size += 6
                if (size > values.size) values = values.copyOf(max(size, values.size * 2))
            }
            for (axis in 0 until 3) {
                val value = positions[vertex * 3 + axis]
                val unsigned = value.toInt() and 0xFFFF
                if (isNew || unsigned < (values[at + axis].toInt() and 0xFFFF)) values[at + axis] = value
                if (isNew || unsigned > (values[at + axis + 3].toInt() and 0xFFFF)) values[at + axis + 3] = value
            }
        }

        fun toArray() = values.copyOf(size)
    }

    private class Bytes(capacity: Int) {
        private var values = ByteArray(max(capacity, 1))
        var size = 0
            private set

        operator fun get(index: Int) = values[index]

        fun add(value: Byte) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray() = values.copyOf(size)
    }

    companion object {
        /** The distance to what a ray never meets. */
        const val MISS: Double = Double.POSITIVE_INFINITY

        private const val CHUNK = 64
        private const val CHUNK_CORNERS = CHUNK * 3
        private const val MAX_JOINTS = 256
        private const val STEPS = 65535

        // A ray through the seam of two triangles must not slip between them.
        private const val EDGE = 1e-9

        /**
         * The mesh of these triangles, or `null` when they cannot be read as one: no triangle, an
         * index past the vertices, a position that is not a number.
         *
         * @param positions `x, y, z` of each vertex, in the mesh's own space.
         * @param indices three vertices a triangle, or `null` when the vertices follow each other.
         * @param joints the 4 joints that move each vertex, for a skinned mesh.
         * @param weights how much each of [joints] counts.
         */
        fun of(
            positions: FloatArray,
            indices: IntArray?,
            joints: FloatArray? = null,
            weights: FloatArray? = null,
        ): PickMesh? {
            val vertices = positions.size / 3
            val corners = (indices?.size ?: vertices) / 3 * 3
            if (corners == 0 || positions.any { !it.isFinite() }) return null
            if (indices != null && indices.any { it !in 0 until vertices }) return null
            val low = DoubleArray(3) { MISS }
            val high = DoubleArray(3) { -MISS }
            for (at in 0 until vertices * 3) {
                low[at % 3] = min(low[at % 3], positions[at].toDouble())
                high[at % 3] = max(high[at % 3], positions[at].toDouble())
            }
            val step = DoubleArray(3) { (high[it] - low[it]) / STEPS }
            val quantized = ShortArray(vertices * 3) { at ->
                val axis = at % 3
                if (step[axis] == 0.0) 0 else ((positions[at] - low[axis]) / step[axis]).roundToInt().toShort()
            }
            val isSkinned = joints != null && weights != null &&
                joints.size >= vertices * 4 && weights.size >= vertices * 4 &&
                joints.all { it >= 0f && it < MAX_JOINTS }
            val fitsShorts = vertices <= STEPS + 1
            return PickMesh(
                positions = quantized,
                low = low,
                step = step,
                indices16 = indices?.takeIf { fitsShorts }?.let { i -> ShortArray(corners) { i[it].toShort() } },
                indices32 = indices?.takeUnless { fitsShorts },
                corners = corners,
                joints = joints?.takeIf { isSkinned }?.let { j -> ByteArray(vertices * 4) { j[it].toInt().toByte() } },
                weights = weights?.takeIf { isSkinned }?.let { w ->
                    ByteArray(vertices * 4) { (w[it].coerceIn(0f, 1f) * 255f).roundToInt().toByte() }
                },
            )
        }

        /**
         * What [distanceSkinned] moves a skin's vertices by: each of the column-major [worlds], the
         * transform of a joint in the world, times its matrix in [inverseBinds] (the identity
         * for a glTF skin without any).
         */
        fun jointMatrices(worlds: FloatArray, inverseBinds: FloatArray?): FloatArray {
            if (inverseBinds == null || inverseBinds.size < worlds.size) return worlds
            return FloatArray(worlds.size) { at ->
                val matrix = at / 16 * 16
                val column = matrix + at % 16 / 4 * 4
                val row = matrix + at % 4
                (0 until 4).sumOf { worlds[row + it * 4].toDouble() * inverseBinds[column + it] }.toFloat()
            }
        }

        /**
         * The box, in the world, that holds [box] (`[minX, minY, minZ, maxX, maxY, maxZ]`) wherever each
         * of the column-major [matrices] puts it: that of a part, or those of the joints that move it.
         */
        fun movedBox(box: DoubleArray, matrices: FloatArray): DoubleArray {
            val moved = DoubleArray(6)
            moved.empty()
            for (matrix in 0 until matrices.size / 16) {
                moved.include(matrices, matrix * 16, box[0], box[1], box[2], box[3], box[4], box[5])
            }
            return moved
        }

        /** Widens this box to the 8 corners of another, moved by the matrix at [matrix]. */
        @Suppress("LongParameterList")
        private fun DoubleArray.include(
            matrices: FloatArray, matrix: Int,
            minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double,
        ) {
            for (corner in 0 until 8) {
                val x = if (corner and 1 == 0) minX else maxX
                val y = if (corner and 2 == 0) minY else maxY
                val z = if (corner and 4 == 0) minZ else maxZ
                for (axis in 0 until 3) {
                    val value = moved(matrices, matrix, axis, x, y, z)
                    this[axis] = min(this[axis], value)
                    this[axis + 3] = max(this[axis + 3], value)
                }
            }
        }

        private fun DoubleArray.empty() {
            for (axis in 0 until 3) {
                this[axis] = MISS
                this[axis + 3] = -MISS
            }
        }

        private fun moved(matrices: FloatArray, at: Int, axis: Int, x: Double, y: Double, z: Double): Double =
            matrices[at + axis] * x + matrices[at + 4 + axis] * y + matrices[at + 8 + axis] * z + matrices[at + 12 + axis]

        /** Möller-Trumbore, on the three corners in [t]: the distance along [ray], or [MISS]. */
        private fun triangleDistance(ray: PickRay, t: DoubleArray, cullBackFaces: Boolean): Double {
            val e1x = t[3] - t[0]; val e1y = t[4] - t[1]; val e1z = t[5] - t[2]
            val e2x = t[6] - t[0]; val e2y = t[7] - t[1]; val e2z = t[8] - t[2]
            val px = ray.directionY * e2z - ray.directionZ * e2y
            val py = ray.directionZ * e2x - ray.directionX * e2z
            val pz = ray.directionX * e2y - ray.directionY * e2x
            // Positive when the ray comes from the side its corners turn counterclockwise on.
            val determinant = e1x * px + e1y * py + e1z * pz
            if (determinant == 0.0 || (cullBackFaces && determinant < 0.0)) return MISS
            val sx = ray.originX - t[0]; val sy = ray.originY - t[1]; val sz = ray.originZ - t[2]
            val u = (sx * px + sy * py + sz * pz) / determinant
            if (!(u >= -EDGE && u <= 1 + EDGE)) return MISS
            val qx = sy * e1z - sz * e1y
            val qy = sz * e1x - sx * e1z
            val qz = sx * e1y - sy * e1x
            val v = (ray.directionX * qx + ray.directionY * qy + ray.directionZ * qz) / determinant
            if (!(v >= -EDGE && u + v <= 1 + EDGE)) return MISS
            val distance = (e2x * qx + e2y * qy + e2z * qz) / determinant
            return if (distance > 0.0 && distance.isFinite()) distance else MISS
        }
    }
}

/**
 * Keeps the part of a model a ray picks among those it meets.
 *
 * The nearest triangle wins. A part whose triangles are not known stands in with its box, which is
 * larger than it: only when no triangle was met, and the smallest box crossed then wins, not the
 * nearest. A car's body has a box that holds its wheels; a finger on a wheel crosses both.
 *
 * @param maxDistance what is hidden behind something else: nothing past it is picked.
 */
internal class PartPicker<P : Any>(private val maxDistance: Double = PickMesh.MISS) {
    private var byTriangle: P? = null
    private var triangleDistance = maxDistance
    private var byBox: P? = null
    private var boxDistance = PickMesh.MISS
    private var boxSize = PickMesh.MISS

    /** The part picked so far. */
    val part: P? get() = byTriangle ?: byBox

    /** Whether it was picked on a triangle, not on its box. */
    val isExact: Boolean get() = byTriangle != null

    /** How far it is, [PickMesh.MISS] without one. */
    val distance: Double
        get() = if (byTriangle != null) triangleDistance else if (byBox != null) boxDistance else PickMesh.MISS

    /** The distance past which a triangle can no longer be picked. */
    val reach: Double get() = triangleDistance

    /** The ray meets a triangle of [part] at [distance]. */
    fun addTriangle(part: P, distance: Double) {
        if (distance >= triangleDistance) return
        byTriangle = part
        triangleDistance = distance
    }

    /** The ray enters the box of [part] at [distance], and [size] tells the box from a larger one. */
    fun addBox(part: P, distance: Double, size: Double) {
        if (distance >= maxDistance) return
        if (size > boxSize || (size == boxSize && distance >= boxDistance)) return
        byBox = part
        boxDistance = distance
        boxSize = size
    }
}
