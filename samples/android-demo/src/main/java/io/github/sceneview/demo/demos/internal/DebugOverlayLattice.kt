package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import kotlin.math.ceil
import kotlin.math.cbrt

/**
 * Symmetric volumetric 3D lattice layout for [io.github.sceneview.demo.demos.DebugOverlayDemo].
 *
 * Keeps any preset (1, 27, 125, 500, 1 000) packed as a compact 3D block centred on the origin
 * rather than stretching small counts into a thin 1D line.
 */
internal object DebugOverlayLattice {

    const val DEFAULT_NODE_COUNT: Int = 27
    const val STRESS_TARGET: Int = 1_000
    const val NODE_SPACING: Float = 0.19f
    const val NODE_RADIUS: Float = 0.044f

    val PRESETS: List<Int> = listOf(1, 27, 125, 500, 1_000)

    data class Dimensions(val cols: Int, val rows: Int, val layers: Int)

    fun dimensionsFor(count: Int): Dimensions {
        if (count <= 1) return Dimensions(1, 1, 1)
        val side = ceil(cbrt(count.toDouble())).toInt().coerceIn(1, 10)
        val cols = minOf(side, count)
        val rows = minOf(side, (count + cols - 1) / cols).coerceAtLeast(1)
        val layers = ((count + cols * rows - 1) / (cols * rows)).coerceAtLeast(1)
        return Dimensions(cols, rows, layers)
    }

    /** World-space position of node [index] inside a centred [count]-node lattice. */
    fun positionOf(index: Int, count: Int): Position {
        val dims = dimensionsFor(count)
        val col = index % dims.cols
        val row = (index / dims.cols) % dims.rows
        val layer = index / (dims.cols * dims.rows)
        val xOffset = -(dims.cols - 1) / 2f * NODE_SPACING
        val yOffset = -(dims.rows - 1) / 2f * NODE_SPACING
        val zOffset = (dims.layers - 1) / 2f * NODE_SPACING
        return Position(
            x = col * NODE_SPACING + xOffset,
            y = row * NODE_SPACING + yOffset,
            z = -(layer * NODE_SPACING) + zOffset,
        )
    }

    /** Checkerboard parity across all three lattice axes so shared PBR finishes alternate cleanly. */
    fun isAccentCell(index: Int, count: Int): Boolean {
        val dims = dimensionsFor(count)
        val col = index % dims.cols
        val row = (index / dims.cols) % dims.rows
        val layer = index / (dims.cols * dims.rows)
        return (col + row + layer) % 2 == 0
    }
}
