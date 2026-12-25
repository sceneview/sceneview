package io.github.sceneview.demo.demos.internal.model

import kotlin.math.sqrt

/*
 * The mesh connectivity the model's clean-up works on: which triangles meet at a vertex, which
 * triangle lies across each edge, and the pieces the mesh falls into. Flat arrays only — a room is
 * hundreds of thousands of triangles, and this runs on a phone.
 */

/** Which triangles use each vertex, and which triangle lies across each triangle's edges. */
internal class MeshTopology(val vertexCount: Int, val indices: IntArray) {
    val triangleCount: Int = indices.size / 3

    /** Triangles of vertex `v`: [vertexTriangles] from `vertexStart[v]` until `vertexStart[v + 1]`. */
    val vertexStart = IntArray(vertexCount + 1)
    val vertexTriangles = IntArray(indices.size)

    /**
     * The triangle across edge `k` (corner `k` to corner `k + 1`) of triangle `t`, at `t * 3 + k`:
     * the one that runs that edge the other way. `-1` on a border, or where more than two
     * triangles share the edge.
     */
    val neighbours: IntArray by lazy(LazyThreadSafetyMode.NONE) {
        IntArray(indices.size) { c -> across(c / 3, indices[c], indices[c - c % 3 + (c % 3 + 1) % 3]) }
    }

    init {
        for (i in indices) vertexStart[i + 1]++
        for (v in 0 until vertexCount) vertexStart[v + 1] += vertexStart[v]
        val fill = vertexStart.copyOf(vertexCount)
        for (c in indices.indices) vertexTriangles[fill[indices[c]]++] = c / 3
    }

    /** The one triangle other than [t] that runs edge [a] → [b] the other way, `-1` for none or several. */
    private fun across(t: Int, a: Int, b: Int): Int {
        var found = -1
        for (i in vertexStart[b] until vertexStart[b + 1]) {
            val u = vertexTriangles[i]
            if (u == t) continue
            for (k in 0 until 3) {
                if (indices[u * 3 + k] == b && indices[u * 3 + (k + 1) % 3] == a) {
                    if (found >= 0 && found != u) return -1
                    found = u
                }
            }
        }
        return found
    }

    /**
     * The connected piece of each vertex (triangles sharing a vertex are connected, through the
     * ones [keep] marks alone when given), numbered from 0; vertices no triangle uses get -1.
     * Returns the piece of each vertex and the count.
     */
    fun components(keep: BooleanArray? = null): Pair<IntArray, Int> {
        val parent = IntArray(vertexCount) { it }
        fun find(v: Int): Int {
            var r = v
            while (parent[r] != r) r = parent[r]
            var x = v
            while (parent[x] != r) {
                val next = parent[x]
                parent[x] = r
                x = next
            }
            return r
        }
        for (t in 0 until triangleCount) {
            if (keep != null && !keep[t]) continue
            val a = find(indices[t * 3])
            val b = find(indices[t * 3 + 1])
            if (a != b) parent[a] = b
            val c = find(indices[t * 3 + 2])
            val ab = find(b)
            if (c != ab) parent[c] = ab
        }
        val label = IntArray(vertexCount) { -1 }
        val rootLabel = IntArray(vertexCount) { -1 }
        var count = 0
        for (v in 0 until vertexCount) {
            if (vertexStart[v + 1] == vertexStart[v]) continue
            val r = find(v)
            if (rootLabel[r] < 0) rootLabel[r] = count++
            label[v] = rootLabel[r]
        }
        return label to count
    }
}

/** Per-triangle geometry: unit normal, centroid and area, recomputed from [positions] on demand. */
internal class FaceGeometry(private val positions: FloatArray, private val indices: IntArray) {
    val count = indices.size / 3
    val normals = FloatArray(count * 3)
    val centroids = FloatArray(count * 3)
    val areas = FloatArray(count)

    init {
        update()
    }

    fun update() {
        for (t in 0 until count) {
            val a = indices[t * 3] * 3
            val b = indices[t * 3 + 1] * 3
            val c = indices[t * 3 + 2] * 3
            val ux = positions[b] - positions[a]
            val uy = positions[b + 1] - positions[a + 1]
            val uz = positions[b + 2] - positions[a + 2]
            val vx = positions[c] - positions[a]
            val vy = positions[c + 1] - positions[a + 1]
            val vz = positions[c + 2] - positions[a + 2]
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            val length = sqrt(nx * nx + ny * ny + nz * nz)
            areas[t] = length / 2f
            if (length > 0f) {
                normals[t * 3] = nx / length
                normals[t * 3 + 1] = ny / length
                normals[t * 3 + 2] = nz / length
            } else {
                normals[t * 3] = 0f
                normals[t * 3 + 1] = 0f
                normals[t * 3 + 2] = 0f
            }
            centroids[t * 3] = (positions[a] + positions[b] + positions[c]) / 3f
            centroids[t * 3 + 1] = (positions[a + 1] + positions[b + 1] + positions[c + 1]) / 3f
            centroids[t * 3 + 2] = (positions[a + 2] + positions[b + 2] + positions[c + 2]) / 3f
        }
    }

    fun dot(t: Int, u: Int): Float =
        normals[t * 3] * normals[u * 3] + normals[t * 3 + 1] * normals[u * 3 + 1] + normals[t * 3 + 2] * normals[u * 3 + 2]
}
