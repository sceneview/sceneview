package io.github.sceneview.demo.demos.internal

import io.github.sceneview.Aabb
import io.github.sceneview.math.Position
import kotlin.math.cbrt
import kotlin.math.ceil

/**
 * A block of [capacity] spheres centred on the origin, as close to a cube as they pack, for
 * [io.github.sceneview.demo.demos.DebugOverlayDemo].
 *
 * It is filled from the floor up, and a cell keeps its place whatever the number of spheres already
 * there: during the stress test nothing but the new spheres changes, and the camera has one box to
 * frame, [bounds].
 */
internal class DebugOverlayLattice(capacity: Int) {

    val columns: Int = ceil(cbrt(capacity.toDouble())).toInt().coerceIn(1, MAX_SIDE)
    val depth: Int = ceilDiv(capacity, columns).coerceIn(1, columns)
    val rows: Int = ceilDiv(capacity, columns * depth).coerceAtLeast(1)

    /** The whole block, spheres included. */
    val bounds: Aabb = Aabb(halfExtent = Position(halfSize(columns), halfSize(rows), halfSize(depth)))

    /** Centre of sphere [index]. */
    fun positionOf(index: Int): Position = Position(
        x = (column(index) - (columns - 1) / 2f) * NODE_SPACING,
        y = (row(index) - (rows - 1) / 2f) * NODE_SPACING,
        z = ((depth - 1) / 2f - layer(index)) * NODE_SPACING,
    )

    /** Checkerboard along the three axes, so that the two finishes alternate. */
    fun isAccent(index: Int): Boolean = (column(index) + row(index) + layer(index)) % 2 == 0

    /** The box on the floor that the first [count] spheres stand on: what their shadow lies under. */
    fun footprintOf(count: Int): Aabb {
        val usedColumns = count.coerceIn(1, columns)
        val usedDepth = ceilDiv(count, columns).coerceIn(1, depth)
        return Aabb(
            center = Position(
                x = (usedColumns - columns) / 2f * NODE_SPACING,
                y = bounds.min.y,
                z = (depth - usedDepth) / 2f * NODE_SPACING,
            ),
            halfExtent = Position(x = halfSize(usedColumns), y = 0f, z = halfSize(usedDepth)),
        )
    }

    private fun column(index: Int) = index % columns
    private fun layer(index: Int) = index / columns % depth
    private fun row(index: Int) = index / (columns * depth)

    private fun halfSize(cells: Int) = (cells - 1) / 2f * NODE_SPACING + NODE_RADIUS
    private fun ceilDiv(value: Int, by: Int) = (value + by - 1) / by

    companion object {
        const val DEFAULT_NODE_COUNT: Int = 27
        const val STRESS_TARGET: Int = 1_000
        const val NODE_SPACING: Float = 0.19f
        const val NODE_RADIUS: Float = 0.044f
        val PRESETS: List<Int> = listOf(1, DEFAULT_NODE_COUNT, 125, 500, STRESS_TARGET)
        private const val MAX_SIDE = 10
    }
}
