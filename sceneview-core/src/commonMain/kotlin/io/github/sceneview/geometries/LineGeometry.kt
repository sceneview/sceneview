package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float3

/**
 * Generates a single line segment between two 3D points.
 *
 * Produces two vertices and two indices (a single LINES primitive pair).
 * No normals or UVs are generated — line primitives typically don't need them.
 *
 * @param start The starting point of the line segment.
 * @param end The ending point of the line segment.
 */
fun generateLine(
    start: Float3 = Float3(0f),
    end: Float3 = Float3(x = 1f)
): GeometryData = generatePath(listOf(start, end))
