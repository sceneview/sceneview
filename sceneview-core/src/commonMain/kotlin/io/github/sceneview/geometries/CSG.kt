package io.github.sceneview.geometries

/**
 * Basic Constructive Solid Geometry (CSG) operations on meshes.
 *
 * These are approximate operations that work by classifying triangles relative
 * to the other mesh's bounding volume. For production-quality CSG, a BSP-tree
 * approach would be needed, but these provide useful results for simple shapes
 * and procedural generation.
 *
 * Each operation takes two [GeometryData] inputs and produces a new [GeometryData].
 */
object CSG {

    /**
     * Union of two meshes: combines both geometries, keeping the outer surfaces.
     *
     * This is a simplified union that merges vertices and indices,
     * removing triangles from mesh A that are inside mesh B and vice versa.
     * For non-overlapping meshes, this is equivalent to concatenation.
     *
     * @param a First geometry.
     * @param b Second geometry.
     * @return Combined geometry.
     */
    fun union(a: GeometryData, b: GeometryData): GeometryData =
        merge(trianglesOf(a, inside = false, b), trianglesOf(b, inside = false, a))

    /**
     * Intersection of two meshes: keeps only the region where both overlap.
     *
     * @param a First geometry.
     * @param b Second geometry.
     * @return Geometry of the overlapping region.
     */
    fun intersection(a: GeometryData, b: GeometryData): GeometryData =
        merge(trianglesOf(a, inside = true, b), trianglesOf(b, inside = true, a))

    /**
     * Subtraction: removes geometry B from geometry A.
     *
     * Keeps triangles from A that are not inside B, and inverts triangles
     * from B that are inside A (to form the cavity wall).
     *
     * @param a Base geometry.
     * @param b Geometry to subtract.
     * @return A with B carved out.
     */
    fun subtract(a: GeometryData, b: GeometryData): GeometryData =
        merge(trianglesOf(a, inside = false, b), invertNormals(trianglesOf(b, inside = true, a)))

    /**
     * Simple mesh merge: concatenates vertices and adjusts indices.
     */
    fun merge(a: GeometryData, b: GeometryData): GeometryData {
        val offset = a.vertices.size
        val vertices = a.vertices + b.vertices
        val indices = a.indices + b.indices.map { it + offset }
        return GeometryData(vertices, indices)
    }

    /**
     * Inverts the winding order and normals of a geometry (flips it inside-out).
     */
    fun invertNormals(geometry: GeometryData): GeometryData {
        val vertices = geometry.vertices.map { v ->
            v.copy(normal = v.normal?.let { -it })
        }
        // Reverse triangle winding
        val indices = geometry.indices.chunked(3).flatMap { tri ->
            if (tri.size == 3) listOf(tri[0], tri[2], tri[1]) else tri
        }
        return GeometryData(vertices, indices)
    }

    /**
     * The triangles of [geometry] whose centroid is inside the bounding box of [other], or outside
     * it when [inside] is `false`, with only the vertices they use.
     */
    private fun trianglesOf(geometry: GeometryData, inside: Boolean, other: GeometryData): GeometryData {
        val box = other.boundingBox()
        val min = box.min
        val max = box.max
        val kept = geometry.indices.chunked(3).filter { triangle ->
            if (triangle.size < 3) return@filter false
            val (a, b, c) = triangle.map { geometry.vertices[it].position }
            val centroid = (a + b + c) / 3f
            val isInside = centroid.x >= min.x && centroid.x <= max.x &&
                centroid.y >= min.y && centroid.y <= max.y &&
                centroid.z >= min.z && centroid.z <= max.z
            isInside == inside
        }.flatten()

        val used = kept.distinct().sorted()
        val newIndices = used.withIndex().associate { (new, old) -> old to new }
        return GeometryData(used.map { geometry.vertices[it] }, kept.map { newIndices.getValue(it) })
    }
}
