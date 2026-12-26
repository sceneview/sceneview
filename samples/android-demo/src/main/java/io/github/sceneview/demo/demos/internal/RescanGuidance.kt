package io.github.sceneview.demo.demos.internal

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * How much of a part found missing the capture has filled in since (#4736).
 *
 * Pure arithmetic, off the main thread.
 */
object RescanGuidance {
    /** A floor part's cell, metres a side. */
    const val FLOOR_CELL_M = 0.1f

    /** A wall part's cell along the wall, metres. */
    const val WALL_CELL_M = 0.1f

    /** A wall part's cell up the wall, metres. */
    const val WALL_ROW_M = 0.2f

    /** The band of a wall a re-scan must fill, from the floor up, metres: under a table and over a head stay out. */
    const val WALL_LOW_M = 0.2f

    /** …and its top. */
    const val WALL_HIGH_M = 2.0f

    /** How far off a part's surface a point still fills it, metres: a re-scan's own scatter. */
    const val REACH_M = 0.1f

    /** The share of a part's cells with a point in them from which it counts as covered. */
    const val COVERED_SHARE = 0.75f

    /** Whether [fill] covers a part. */
    fun covered(fill: Float): Boolean = fill >= COVERED_SHARE

    /**
     * The share of [kind]'s part in [box] (`[minX, minY, minZ, maxX, maxY, maxZ]`, the scan's
     * frame) that [cloud], already in the scan's frame, has points on: a floor part's
     * [FLOOR_CELL_M] cells, a wall's [WALL_CELL_M] × [WALL_ROW_M] cells between [WALL_LOW_M] and
     * [WALL_HIGH_M] over its foot. A coarse point fills the cells its surfel spans.
     */
    fun fill(kind: RescanKind, box: FloatArray, cloud: DenseCloud, voxelM: Float = DenseFusion.VOXEL_M): Float =
        if (kind == RescanKind.MissingWall) wallFill(box, cloud, voxelM) else floorFill(box, cloud, voxelM)

    private fun floorFill(box: FloatArray, cloud: DenseCloud, voxelM: Float): Float {
        val columns = max(1, ceil((box[3] - box[0]) / FLOOR_CELL_M).toInt())
        val rows = max(1, ceil((box[5] - box[2]) / FLOOR_CELL_M).toInt())
        val seen = BooleanArray(columns * rows)
        for (i in 0 until cloud.count) {
            val y = cloud.positions[i * 3 + 1]
            if (y < box[1] - REACH_M || y > box[4] + REACH_M) continue
            val half = surfelHalf(cloud, i, voxelM)
            val x = cloud.positions[i * 3]
            val z = cloud.positions[i * 3 + 2]
            mark(seen, columns, rows, (x - half - box[0]) / FLOOR_CELL_M, (x + half - box[0]) / FLOOR_CELL_M,
                (z - half - box[2]) / FLOOR_CELL_M, (z + half - box[2]) / FLOOR_CELL_M)
        }
        return seen.count { it }.toFloat() / seen.size
    }

    /**
     * A wall part's box is its foot's bounds grown by [RescanZones.WALL_HALF_M]: the foot runs
     * along one of the box's two diagonals, the one the points lie along.
     */
    private fun wallFill(box: FloatArray, cloud: DenseCloud, voxelM: Float): Float {
        val inset = RescanZones.WALL_HALF_M
        val x0 = box[0] + inset
        val x1 = box[3] - inset
        val z0 = box[2] + inset
        val z1 = box[5] - inset
        val low = box[1] + WALL_LOW_M
        val high = min(box[4], box[1] + WALL_HIGH_M)
        if (high <= low) return floorFill(box, cloud, voxelM)
        // The two feet the box may hold: rising and falling diagonals.
        val feet = arrayOf(floatArrayOf(x0, z0, x1, z1), floatArrayOf(x0, z1, x1, z0))
        val near = IntArray(2)
        for (i in 0 until cloud.count) {
            val y = cloud.positions[i * 3 + 1]
            if (y < low || y > high) continue
            for (f in 0..1) if (offFoot(feet[f], cloud.positions[i * 3], cloud.positions[i * 3 + 2]) <= REACH_M) near[f]++
        }
        val foot = if (near[1] > near[0]) feet[1] else feet[0]
        val length = max(sqrt((foot[2] - foot[0]) * (foot[2] - foot[0]) + (foot[3] - foot[1]) * (foot[3] - foot[1])), WALL_CELL_M)
        val ux = (foot[2] - foot[0]) / length
        val uz = (foot[3] - foot[1]) / length
        val columns = max(1, ceil(length / WALL_CELL_M).toInt())
        val rows = max(1, ceil((high - low) / WALL_ROW_M).toInt())
        val seen = BooleanArray(columns * rows)
        for (i in 0 until cloud.count) {
            val x = cloud.positions[i * 3]
            val y = cloud.positions[i * 3 + 1]
            val z = cloud.positions[i * 3 + 2]
            if (y < low - REACH_M || y > high + REACH_M) continue
            if (offFoot(foot, x, z) > REACH_M) continue
            val half = surfelHalf(cloud, i, voxelM)
            val along = (x - foot[0]) * ux + (z - foot[1]) * uz
            mark(seen, columns, rows, (along - half) / WALL_CELL_M, (along + half) / WALL_CELL_M,
                (y - half - low) / WALL_ROW_M, (y + half - low) / WALL_ROW_M)
        }
        return seen.count { it }.toFloat() / seen.size
    }

    /** How far ([x], [z]) lies off the segment [foot] (`x0, z0, x1, z1`), metres. */
    private fun offFoot(foot: FloatArray, x: Float, z: Float): Float {
        val dx = foot[2] - foot[0]
        val dz = foot[3] - foot[1]
        val length2 = dx * dx + dz * dz
        val t = if (length2 <= 0f) 0f else (((x - foot[0]) * dx + (z - foot[1]) * dz) / length2).coerceIn(0f, 1f)
        val px = foot[0] + t * dx - x
        val pz = foot[1] + t * dz - z
        return sqrt(px * px + pz * pz)
    }

    private fun surfelHalf(cloud: DenseCloud, i: Int, voxelM: Float): Float =
        (1 shl cloud.levelOf(i).coerceAtMost(MAX_LEVEL)) * voxelM / 2f

    /** Marks the cells of [seen] the span `[c0, c1] × [r0, r1]`, in cells, touches. */
    @Suppress("LongParameterList")
    private fun mark(seen: BooleanArray, columns: Int, rows: Int, c0: Float, c1: Float, r0: Float, r1: Float) {
        val ca = max(0, floor(c0).toInt())
        val cb = min(columns - 1, floor(c1).toInt())
        val ra = max(0, floor(r0).toInt())
        val rb = min(rows - 1, floor(r1).toInt())
        for (r in ra..rb) for (c in ca..cb) seen[r * columns + c] = true
    }

    private const val MAX_LEVEL = 3
}
