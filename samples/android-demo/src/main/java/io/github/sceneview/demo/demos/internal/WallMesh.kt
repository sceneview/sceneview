package io.github.sceneview.demo.demos.internal

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The walls Measure and 3D Scan raise on the walls ARCore recognises: the same translucent quad
 * standing on a floor line, the same look.
 *
 * Pure geometry, so both demos' walls run in a JVM test. World space is ARCore's: metres, `+Y` up.
 */
object WallMesh {

    /** The strength of a wall's tint: the room behind it, and the points on it, still read. */
    const val FILL_ALPHA = 0.32f

    /**
     * Emits the four corners of the wall standing on ([ax], [ay], [az]) → ([bx], [by], [bz]),
     * [height] metres tall, in the order bottom-start, bottom-end, top-end, top-start: the order
     * [quadIndices] triangulates.
     */
    inline fun quad(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        height: Float,
        emit: (x: Float, y: Float, z: Float) -> Unit,
    ) {
        emit(ax, ay, az)
        emit(bx, by, bz)
        emit(bx, by + height, bz)
        emit(ax, ay + height, az)
    }

    /** [angle] brought into `(-π/2, π/2]`: a line's direction, whichever way it is walked. */
    fun wrapHalfTurn(angle: Float): Float {
        var a = atan2(sin(angle * 2.0), cos(angle * 2.0)).toFloat() / 2f
        if (a <= -(PI / 2).toFloat()) a += PI.toFloat()
        return a
    }
}

/** Triangle indices of [count] quads, four vertices each: `0,1,2, 0,2,3` per quad. */
internal fun quadIndices(count: Int): IntArray {
    val indices = IntArray(count * 6)
    for (q in 0 until count) {
        val v = q * 4
        val o = q * 6
        indices[o] = v
        indices[o + 1] = v + 1
        indices[o + 2] = v + 2
        indices[o + 3] = v
        indices[o + 4] = v + 2
        indices[o + 5] = v + 3
    }
    return indices
}
