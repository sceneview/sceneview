// Derived from Google Sceneform (Apache-2.0), modified by the SceneView contributors.
package io.github.sceneview.collision

import kotlin.math.max
import kotlin.math.min

/** Implementation of common intersection tests used for collision detection. */
internal object Intersections {
    private const val NUM_VERTICES_PER_BOX = 8
    private const val NUM_TEST_AXES = 15

    /** Determine if two spheres intersect with each other. */
    fun sphereSphereIntersection(sphere1: Sphere, sphere2: Sphere): Boolean {
        val combinedRadius = sphere1.getRadius() + sphere2.getRadius()
        val combinedRadiusSquared = combinedRadius * combinedRadius
        val difference = Vector3.subtract(sphere2.getCenter(), sphere1.getCenter())
        val differenceLengthSquared = Vector3.dot(difference, difference)

        return differenceLengthSquared - combinedRadiusSquared <= 0.0f
                && differenceLengthSquared != 0.0f
    }

    /** Determine if two boxes intersect with each other. */
    fun boxBoxIntersection(box1: Box, box2: Box): Boolean {
        // Function-local scratch buffers (thread-safe — no shared mutable state).
        // Each box's 8 vertices packed as flat xyz triples (24 floats).
        val box1Vertices = FloatArray(NUM_VERTICES_PER_BOX * 3)
        val box2Vertices = FloatArray(NUM_VERTICES_PER_BOX * 3)
        writeBoxVertices(box1, box1Vertices)
        writeBoxVertices(box2, box2Vertices)

        val r1 = box1.getRawRotationMatrix().data
        val r2 = box2.getRawRotationMatrix().data

        // 15 SAT axes packed as flat xyz triples: box1's 3 axes, box2's 3 axes,
        // then the 9 cross products.
        val axes = FloatArray(NUM_TEST_AXES * 3)
        for (axis in 0..2) {
            for (component in 0..2) {
                axes[axis * 3 + component] = r1[axis + component * 4]
                axes[(3 + axis) * 3 + component] = r2[axis + component * 4]
            }
        }

        // Cross products: for i in 0..2 → cross(box1Axis[i], box2Axis[0..2]).
        var dst = 18
        for (i in 0..2) {
            val aOff = i * 3
            val aX = axes[aOff]; val aY = axes[aOff + 1]; val aZ = axes[aOff + 2]
            for (j in 0..2) {
                val bOff = (3 + j) * 3
                val bX = axes[bOff]; val bY = axes[bOff + 1]; val bZ = axes[bOff + 2]
                axes[dst] = aY * bZ - aZ * bY
                axes[dst + 1] = aZ * bX - aX * bZ
                axes[dst + 2] = aX * bY - aY * bX
                dst += 3
            }
        }

        for (i in 0 until NUM_TEST_AXES) {
            val off = i * 3
            if (!testSeparatingAxis(
                    box1Vertices, box2Vertices, axes[off], axes[off + 1], axes[off + 2]
                )
            ) {
                return false
            }
        }

        return true
    }

    /** Determine if a sphere and a box intersect with each other. */
    fun sphereBoxIntersection(sphere: Sphere, box: Box): Boolean {
        val c = sphere.getCenter()
        return pointWithinBoxDistance(c.x, c.y, c.z, sphere.getRadius(), box)
    }

    /**
     * Returns `true` if the point `(px, py, pz)` is within [radius] of [box]
     * (i.e. the squared distance from the point to the closest point on the oriented
     * box does not exceed `radius²`). Allocation-free — used by the sphere/box and
     * capsule/box tests. Mirrors the old `closestPointOnBox` + distance check exactly.
     */
    fun pointWithinBoxDistance(
        px: Float, py: Float, pz: Float, radius: Float, box: Box
    ): Boolean {
        val center = box.getCenter()
        val extents = box.getExtents()
        val rot = box.getRawRotationMatrix().data

        // diff = point - center
        val diffX = px - center.x
        val diffY = py - center.y
        val diffZ = pz - center.z

        // Accumulate the closest point starting from the box center, clamping the
        // projection onto each box axis to ±extent (read axes as scalars).
        var resX = center.x; var resY = center.y; var resZ = center.z
        for (axis in 0..2) {
            val axX = rot[axis]; val axY = rot[axis + 4]; val axZ = rot[axis + 8]
            val extent = extents[axis]
            var d = diffX * axX + diffY * axY + diffZ * axZ
            if (d > extent) d = extent else if (d < -extent) d = -extent
            resX += axX * d; resY += axY * d; resZ += axZ * d
        }

        val dx = resX - px; val dy = resY - py; val dz = resZ - pz
        val distSq = dx * dx + dy * dy + dz * dz
        return distSq <= radius * radius
    }

    private fun testSeparatingAxis(
        vertices1: FloatArray, vertices2: FloatArray, axX: Float, axY: Float, axZ: Float
    ): Boolean {
        var min1 = Float.MAX_VALUE
        var max1 = -Float.MAX_VALUE
        var i = 0
        while (i < vertices1.size) {
            val projection = axX * vertices1[i] + axY * vertices1[i + 1] + axZ * vertices1[i + 2]
            min1 = min(projection, min1)
            max1 = max(projection, max1)
            i += 3
        }

        var min2 = Float.MAX_VALUE
        var max2 = -Float.MAX_VALUE
        i = 0
        while (i < vertices2.size) {
            val projection = axX * vertices2[i] + axY * vertices2[i + 1] + axZ * vertices2[i + 2]
            min2 = min(projection, min2)
            max2 = max(projection, max2)
            i += 3
        }

        return min2 <= max1 && min1 <= max2
    }

    /**
     * Writes the box's 8 corner vertices into [out] as flat xyz triples (24 floats).
     * Allocation-free apart from the caller-supplied buffer.
     */
    private fun writeBoxVertices(box: Box, out: FloatArray) {
        val center = box.getCenter()
        val extents = box.getExtents()
        val rot = box.getRawRotationMatrix().data

        for (vertex in 0 until NUM_VERTICES_PER_BOX) {
            // Each bit of the vertex index picks the + or the - side of one axis.
            val ex = if (vertex and 1 == 0) extents.x else -extents.x
            val ey = if (vertex and 2 == 0) extents.y else -extents.y
            val ez = if (vertex and 4 == 0) extents.z else -extents.z
            val offset = vertex * 3
            out[offset] = center.x + rot[0] * ex + rot[1] * ey + rot[2] * ez
            out[offset + 1] = center.y + rot[4] * ex + rot[5] * ey + rot[6] * ez
            out[offset + 2] = center.z + rot[8] * ex + rot[9] * ey + rot[10] * ez
        }
    }
}
