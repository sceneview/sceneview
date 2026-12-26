package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.PI
import dev.romainguy.kotlin.math.TWO_PI
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.rendering.Vertex
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates a capsule (cylinder with hemispherical caps) as vertices and triangle indices.
 *
 * The capsule is centered at [center] with its axis along Y.
 *
 * @param radius Radius of the capsule. Default 0.5.
 * @param height Full height including the hemispherical caps. Default 2.
 * @param center Offset applied to every vertex position.
 * @param slices Number of radial subdivisions. Default 24.
 * @param hemisphereStacks Number of stacks per hemisphere cap. Default 8.
 * @param cylinderStacks Number of stacks for the cylinder body. Default 1.
 */
fun generateCapsule(
    radius: Float = 0.5f,
    height: Float = 2f,
    center: Float3 = Float3(0f),
    slices: Int = 24,
    hemisphereStacks: Int = 8,
    cylinderStacks: Int = 1
): GeometryData {
    val cylinderHeight = (height - 2f * radius).coerceAtLeast(0f)
    val halfCylHeight = cylinderHeight / 2f

    val vertices = mutableListOf<Vertex>()

    /** One ring of vertices at height [y], narrowed by [cosPhi] towards a pole. */
    fun addRing(y: Float, cosPhi: Float, sinPhi: Float) {
        for (slice in 0..slices) {
            val theta = TWO_PI * slice.toFloat() / slices
            vertices.add(
                Vertex(
                    position = Float3(radius * cosPhi * cos(theta), y, radius * cosPhi * sin(theta)) + center,
                    normal = normalize(Float3(cosPhi * cos(theta), sinPhi, cosPhi * sin(theta))),
                    uvCoordinate = Float2(slice.toFloat() / slices, 0.5f - (y / height))
                )
            )
        }
    }

    /** Rings from the equator to the pole, upwards for a [direction] of 1 and downwards for -1. */
    fun addHemisphere(direction: Float) {
        for (stack in 0..hemisphereStacks) {
            val phi = PI / 2f * stack.toFloat() / hemisphereStacks
            addRing(direction * (radius * sin(phi) + halfCylHeight), cos(phi), direction * sin(phi))
        }
    }

    addHemisphere(1f)
    for (stack in 0..cylinderStacks) {
        addRing(halfCylHeight - cylinderHeight * stack.toFloat() / cylinderStacks, 1f, 0f)
    }
    addHemisphere(-1f)

    // The vertices of a pole ring are not exactly equal, because cos(PI / 2) is a tiny non-zero
    // float. The tolerance stays far below the spacing of any other ring.
    val collapseEps2 = (radius * 1e-4f).let { it * it } + 1e-12f
    fun collapsed(i: Int, j: Int): Boolean {
        val d = vertices[i].position - vertices[j].position
        return dot(d, d) <= collapseEps2
    }

    // The three blocks of rings above are stitched separately: their ends coincide, and joining them
    // would add a band of zero area. The quad pattern faces outward only where the rows climb, so
    // the two blocks that go down are [flipped].
    val indices = mutableListOf<Int>()
    fun stitch(startRow: Int, rowCount: Int, flipped: Boolean) {
        fun triangle(i: Int, j: Int, k: Int) {
            indices.add(i)
            indices.add(if (flipped) k else j)
            indices.add(if (flipped) j else k)
        }
        for (row in startRow until startRow + rowCount - 1) {
            for (col in 0 until slices) {
                val a = row * (slices + 1) + col
                val b = a + slices + 1
                val c = a + 1
                val d = b + 1

                // The two rows coincide: the cylinder body of a sphere (height == 2 * radius)
                if (collapsed(a, b) && collapsed(c, d)) continue
                when {
                    // A pole ring gives one triangle per quad: the other one would have no area
                    collapsed(b, d) -> triangle(a, b, c)
                    collapsed(a, c) -> triangle(a, b, d)
                    else -> {
                        triangle(a, b, d)
                        triangle(a, d, c)
                    }
                }
            }
        }
    }

    val hemisphereRows = hemisphereStacks + 1
    val cylinderRows = cylinderStacks + 1
    stitch(0, hemisphereRows, flipped = false)
    stitch(hemisphereRows, cylinderRows, flipped = true)
    stitch(hemisphereRows + cylinderRows, hemisphereRows, flipped = true)

    return GeometryData(vertices, indices)
}
