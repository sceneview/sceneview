package io.github.sceneview.demo.demos.internal

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The parts of a saved scan worth scanning again (#4736): a wall the scan never saw, a piece of
 * floor it never saw, a corner it only glimpsed. Each one is a box in the scan's own frame, so a
 * later scan can be aimed at it and its result merged back.
 *
 * The finder reads three plain inputs, whatever produced them:
 * - the room's walls, each flagged when it was inferred rather than seen, with the stretches of
 *   it the scan saw nothing on ([RescanWall]);
 * - the holes in the floor, as rectangles ([RescanHole]);
 * - how densely the scan covered each patch of the room's footprint ([RescanCoverage]).
 *
 * [RescanSources] builds these from what the app has today (the room survey, the ground under the
 * model, the dense cloud); a structure engine or a cleaned model can hand its own in their place.
 *
 * Frame: the scan's, metres, +Y up, the floor in the XZ plane.
 */

/** What a [RescanZone] is missing. */
enum class RescanKind {
    /** A wall, or a stretch of one, the scan saw nothing on: it is drawn from its neighbours. */
    MissingWall,

    /** A piece of floor the scan never saw, with nothing standing on it to explain it. */
    FloorHole,

    /** A part of the room the scan saw, but only sparsely. */
    LowDensity,
}

/**
 * A part of a scan worth scanning again.
 *
 * @property kind what it is missing.
 * @property box the axis-aligned box it spans in the scan frame: `[minX, minY, minZ, maxX, maxY, maxZ]`,
 *   metres. A wall's box stands from the floor to the room's height and is [RescanZones.WALL_HALF_M]
 *   thick on each side of the wall; a floor zone's box is a flat slab [RescanZones.FLOOR_ZONE_H_M] high.
 * @property size how much of it there is: metres of wall for [RescanKind.MissingWall], square
 *   metres of floor for the other two.
 * @property reason why it is listed, one English sentence, for logs and reports. The app words
 *   it from [kind] and [size] in its own strings.
 */
class RescanZone(
    val kind: RescanKind,
    val box: FloatArray,
    val size: Float,
    val reason: String,
    val inferred: Boolean = false,
    val densityPercent: Int = 0,
) {
    init {
        require(box.size == BOX_SIZE) { "a box is 6 floats" }
    }

    /** The middle of [box] on the floor plane, `[x, z]`. */
    val centre: FloatArray get() = floatArrayOf((box[0] + box[3]) / 2f, (box[2] + box[5]) / 2f)

    /** The part of [box]'s floor footprint that lies in [other]'s, in square metres. */
    fun overlapM2(other: FloatArray): Float {
        val w = min(box[3], other[3]) - max(box[0], other[0])
        val d = min(box[5], other[5]) - max(box[2], other[2])
        return if (w <= 0f || d <= 0f) 0f else w * d
    }

    /** [box]'s floor footprint, square metres. */
    val footprintM2: Float get() = (box[3] - box[0]) * (box[5] - box[2])

    override fun toString(): String = String.format(
        Locale.ROOT,
        "%s %.2f [%.2f %.2f %.2f .. %.2f %.2f %.2f] %s",
        kind, size, box[0], box[1], box[2], box[3], box[4], box[5], reason,
    )

    companion object {
        /** Floats in a [box]. */
        const val BOX_SIZE = 6
    }
}

/**
 * One wall of the room, from `(ax, az)` to `(bx, bz)` on the floor plane.
 *
 * @property inferred `true` when the scan saw no wall there and it was drawn to close the room:
 *   the whole wall is then a zone.
 * @property unseen the stretches of a seen wall the scan saw nothing on, in metres from `(ax, az)`
 *   toward `(bx, bz)`. Those of [RescanZones.MIN_WALL_RUN_M] or more are zones.
 */
class RescanWall(
    val ax: Float,
    val az: Float,
    val bx: Float,
    val bz: Float,
    val inferred: Boolean,
    val unseen: List<ClosedFloatingPointRange<Float>> = emptyList(),
) {
    /** Its length, metres. */
    val length: Float get() = sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az))
}

/**
 * A hole in the floor: the rectangle round it on the floor plane, [bounds] `[minX, minZ, maxX, maxZ]`
 * in metres, and its own [area] in square metres, less than the rectangle's when it is ragged.
 */
class RescanHole(val bounds: FloatArray, val area: Float) {
    /** Whether `(x, z)` lies inside [bounds]. */
    fun contains(x: Float, z: Float): Boolean = x >= bounds[0] && x < bounds[2] && z >= bounds[1] && z < bounds[3]
}

/**
 * How densely the scan covered the room's footprint: a grid of [columns] × [rows] square cells of
 * [cellM] on the floor plane, the first one's corner at `(originX, originZ)`, row-major (`row *
 * columns + column`, rows along +Z). [density] is in any unit that grows with what the scan saw
 * over a cell — surface seen per square metre, say — from the floor up to the furniture, ceiling
 * left out; `0` is a cell nothing was seen over. Only ratios to the room's median are read.
 */
class RescanCoverage(
    val cellM: Float,
    val originX: Float,
    val originZ: Float,
    val columns: Int,
    val rows: Int,
    val density: FloatArray,
) {
    init {
        require(cellM > 0f) { "cells have a size" }
        require(density.size == columns * rows) { "one density per cell" }
    }

    /** The cell `[column, row]` holding `(x, z)`, `null` off the grid. */
    fun cellOf(x: Float, z: Float): IntArray? {
        val c = floor((x - originX) / cellM).toInt()
        val r = floor((z - originZ) / cellM).toInt()
        return if (c in 0 until columns && r in 0 until rows) intArrayOf(c, r) else null
    }
}

/**
 * What [RescanZones.find] reads.
 *
 * @property floorY the floor's height in the scan frame.
 * @property height the room's height above it (the ceiling's, else [RescanZones.DEFAULT_HEIGHT_M]).
 * @property walls the room's walls. When they chain into a closed outline, only the coverage
 *   inside it is read; otherwise the covered area's own outline is.
 * @property holes the holes in the floor.
 * @property coverage how densely the scan covered the room; `null` when there is none to read:
 *   only walls and holes give zones then.
 */
class RescanInput(
    val floorY: Float,
    val height: Float = RescanZones.DEFAULT_HEIGHT_M,
    val walls: List<RescanWall> = emptyList(),
    val holes: List<RescanHole> = emptyList(),
    val coverage: RescanCoverage? = null,
)

/**
 * Finds the [RescanZone]s of a scan.
 *
 * - **Walls.** An inferred wall is a zone end to end; a seen wall gives one per unseen stretch of
 *   [MIN_WALL_RUN_M] or more.
 * - **Floor.** The coverage cells inside the room are compared to the room's median: under
 *   [LOW_SHARE] of it a cell is short, under [EMPTY_SHARE] it is empty. A hole marks the cells
 *   it covers as empty, unless they are covered at [LOW_SHARE] or more — something stands on it,
 *   so the scan could not have seen that floor and was not meant to, and none of its cells is
 *   short: the back of a tall cabinet, its top never seen, hides the floor as its front does.
 *   Short cells that touch make
 *   one zone: a [RescanKind.FloorHole] when [HOLE_EMPTY_SHARE] or more of it is empty (its box is
 *   then its holes' when it has any), a [RescanKind.LowDensity] otherwise. A floor hole needs
 *   [MIN_HOLE_M2], a sparse patch [MIN_LOW_M2]. A hole outside every patch (no coverage, or by a
 *   wall) is a zone of its own.
 * - A floor zone [ABSORB_SHARE] or more of whose footprint lies in a wall zone's is left to it:
 *   a missing wall also leaves its foot unseen.
 *
 * Walls come first in the result, then holes, then sparse patches, each the largest first.
 * Pure arithmetic: any thread.
 */
object RescanZones {
    /** The shortest unseen stretch of a seen wall that is a zone, metres. */
    const val MIN_WALL_RUN_M = 0.3f

    /** How far a wall zone's box reaches on each side of the wall, metres. */
    const val WALL_HALF_M = 0.15f

    /** A floor zone's box height, metres: a slab on the floor. */
    const val FLOOR_ZONE_H_M = 0.05f

    /** A cell under this share of the room's median density is short. */
    const val LOW_SHARE = 0.35f

    /** A cell under this share of the room's median density is empty. */
    const val EMPTY_SHARE = 0.05f

    /** The share of a patch's cells that have to be empty for it to be a hole. */
    const val HOLE_EMPTY_SHARE = 0.5f

    /** The smallest floor hole that is a zone, square metres (30 cm × 30 cm). */
    const val MIN_HOLE_M2 = 0.09f

    /** The smallest sparse patch that is a zone, square metres (50 cm × 50 cm). */
    const val MIN_LOW_M2 = 0.25f

    /** The share of a floor zone's footprint in a wall zone's that leaves it to the wall. */
    const val ABSORB_SHARE = 0.5f

    /** The room's height when the ceiling was not measured, metres. */
    const val DEFAULT_HEIGHT_M = 2.4f

    /** How far two wall ends may be apart and still close the outline, metres. */
    const val CHAIN_GAP_M = 0.05f

    /** How far inside the outline a cell's corners are tested, metres: a cell flush with a wall is inside. */
    const val EDGE_TOLERANCE_M = 0.02f

    /**
     * The density the floor is judged against: the median of the covered cells inside the room's
     * outline (the covered area's own when the walls do not close), `0` without coverage. A sparse
     * patch is a patch under [LOW_SHARE] of it.
     */
    fun median(input: RescanInput): Float {
        val coverage = input.coverage ?: return 0f
        return medianOf(coverage, insideMask(coverage, outlineOf(input.walls)))
    }

    private fun medianOf(coverage: RescanCoverage, inside: BooleanArray): Float {
        val covered = coverage.density.filterIndexed { at, density -> inside[at] && density > 0f }
        return if (covered.isEmpty()) 0f else covered.sorted()[covered.size / 2]
    }

    /** The zones of [input]. */
    fun find(input: RescanInput): List<RescanZone> {
        val walls = wallZones(input)
        val floor = floorZones(input)
        val kept = floor.filter { zone ->
            val area = zone.footprintM2
            area <= 0f || walls.none { zone.overlapM2(it.box) >= ABSORB_SHARE * area }
        }
        return walls.sortedByDescending { it.size } +
            kept.filter { it.kind == RescanKind.FloorHole }.sortedByDescending { it.size } +
            kept.filter { it.kind == RescanKind.LowDensity }.sortedByDescending { it.size }
    }

    private fun wallZones(input: RescanInput): List<RescanZone> = buildList {
        for (wall in input.walls) {
            val length = wall.length
            if (length < MIN_WALL_RUN_M) continue
            val runs = if (wall.inferred) {
                listOf(0f..length)
            } else {
                wall.unseen.map { it.start.coerceIn(0f, length)..it.endInclusive.coerceIn(0f, length) }
            }
            for (run in runs) {
                val span = run.endInclusive - run.start
                if (span < MIN_WALL_RUN_M) continue
                val ux = (wall.bx - wall.ax) / length
                val uz = (wall.bz - wall.az) / length
                val x0 = wall.ax + ux * run.start
                val z0 = wall.az + uz * run.start
                val x1 = wall.ax + ux * run.endInclusive
                val z1 = wall.az + uz * run.endInclusive
                val box = floatArrayOf(
                    min(x0, x1) - WALL_HALF_M, input.floorY, min(z0, z1) - WALL_HALF_M,
                    max(x0, x1) + WALL_HALF_M, input.floorY + input.height, max(z0, z1) + WALL_HALF_M,
                )
                val reason = if (wall.inferred) {
                    String.format(Locale.ROOT, "No wall was seen along these %.1f m: it is drawn from its neighbours.", span)
                } else {
                    String.format(Locale.ROOT, "%.1f m of this wall was never seen.", span)
                }
                add(RescanZone(RescanKind.MissingWall, box, span, reason, inferred = wall.inferred))
            }
        }
    }

    private fun floorZones(input: RescanInput): List<RescanZone> {
        val coverage = input.coverage
        val holes = input.holes.filter { it.area > 0f }
        if (coverage == null) return holes.filter { it.area >= MIN_HOLE_M2 }.map { holeZone(input, listOf(it)) }
        val columns = coverage.columns
        val rows = coverage.rows
        val inside = insideMask(coverage, outlineOf(input.walls))
        val median = medianOf(coverage, inside)
        if (median <= 0f) return holes.filter { it.area >= MIN_HOLE_M2 }.map { holeZone(input, listOf(it)) }
        val low = LOW_SHARE * median
        val empty = EMPTY_SHARE * median

        // The holes: the cells each covers, and whether something stands on it.
        val holeOf = IntArray(columns * rows) { -1 }
        val holeCells = holes.map { cellsOf(coverage, it) }
        val standing = BooleanArray(holes.size) { h ->
            val cells = holeCells[h]
            cells.isNotEmpty() && cells.map { coverage.density[it] }.sorted()[cells.size / 2] >= low
        }
        holes.indices.filter { !standing[it] }.forEach { h -> holeCells[h].forEach { holeOf[it] = h } }
        val held = BooleanArray(columns * rows)
        holes.indices.filter { standing[it] }.forEach { h -> holeCells[h].forEach { held[it] = true } }

        val short = BooleanArray(columns * rows) {
            inside[it] && (holeOf[it] >= 0 || (!held[it] && coverage.density[it] < low))
        }
        val used = BooleanArray(holes.size)
        val zones = ArrayList<RescanZone>()
        // One patch: the short cells that touch, side by side.
        for (patch in connectedPieces(columns, rows) { short[it] }) {
            val emptyCells = patch.filter { coverage.density[it] < empty || holeOf[it] >= 0 }
            val patchHoles = patch.map { holeOf[it] }.filter { it >= 0 }.distinct()
            // A hole whose cells fall in several patches is one part, given by the first of them.
            val freshHoles = patchHoles.filter { !used[it] }
            patchHoles.forEach { used[it] = true }
            if (emptyCells.size >= HOLE_EMPTY_SHARE * patch.size) {
                val zone = when {
                    freshHoles.isNotEmpty() -> holeZone(input, freshHoles.map { holes[it] })
                    patchHoles.isNotEmpty() -> null
                    else -> cellsZone(input, coverage, emptyCells, RescanKind.FloorHole, emptyCells.size * cellArea(coverage))
                }
                if (zone != null && zone.size >= MIN_HOLE_M2) zones += zone
            } else {
                val area = patch.size * cellArea(coverage)
                if (area >= MIN_LOW_M2) {
                    val share = patch.sumOf { coverage.density[it].toDouble() }.toFloat() / patch.size / median
                    zones += cellsZone(input, coverage, patch, RescanKind.LowDensity, area, share)
                }
            }
        }
        // A hole no patch took — by a wall, or where the coverage has no cell inside — stands alone.
        holes.indices.filter { !used[it] && !standing[it] && holes[it].area >= MIN_HOLE_M2 }
            .forEach { zones += holeZone(input, listOf(holes[it])) }
        return zones
    }

    private fun cellArea(coverage: RescanCoverage) = coverage.cellM * coverage.cellM

    /** A floor hole zone over [holes]: their bounds, their summed area. */
    private fun holeZone(input: RescanInput, holes: List<RescanHole>): RescanZone {
        val box = floatArrayOf(Float.MAX_VALUE, input.floorY, Float.MAX_VALUE, -Float.MAX_VALUE, input.floorY + FLOOR_ZONE_H_M, -Float.MAX_VALUE)
        for (hole in holes) {
            val b = hole.bounds
            box[0] = min(box[0], b[0])
            box[2] = min(box[2], b[1])
            box[3] = max(box[3], b[2])
            box[5] = max(box[5], b[3])
        }
        val area = holes.sumOf { it.area.toDouble() }.toFloat()
        return RescanZone(RescanKind.FloorHole, box, area, holeReason(area))
    }

    private fun holeReason(area: Float) =
        String.format(Locale.ROOT, "About %.1f m² of floor was never seen, and nothing stands on it.", area)

    /** A floor zone over the coverage [cells]. */
    private fun cellsZone(
        input: RescanInput,
        coverage: RescanCoverage,
        cells: List<Int>,
        kind: RescanKind,
        area: Float,
        share: Float = 0f,
    ): RescanZone {
        val b = cellBounds(cells, coverage.columns, coverage.cellM, coverage.originX, coverage.originZ)
        val box = floatArrayOf(b[0], input.floorY, b[1], b[2], input.floorY + FLOOR_ZONE_H_M, b[3])
        val reason = when (kind) {
            RescanKind.LowDensity -> String.format(
                Locale.ROOT,
                "Only sparsely seen: about %d %% of the room's usual density over %.1f m².",
                (share * PERCENT).roundToInt(),
                area,
            )
            else -> holeReason(area)
        }
        return RescanZone(kind, box, area, reason, densityPercent = (share * PERCENT).roundToInt())
    }

    /** The coverage cells whose centres lie in [hole], else the one under its middle. */
    private fun cellsOf(coverage: RescanCoverage, hole: RescanHole): List<Int> {
        val b = hole.bounds
        val c0 = floor((b[0] - coverage.originX) / coverage.cellM).toInt().coerceAtLeast(0)
        val c1 = floor((b[2] - coverage.originX) / coverage.cellM).toInt().coerceAtMost(coverage.columns - 1)
        val r0 = floor((b[1] - coverage.originZ) / coverage.cellM).toInt().coerceAtLeast(0)
        val r1 = floor((b[3] - coverage.originZ) / coverage.cellM).toInt().coerceAtMost(coverage.rows - 1)
        val cells = ArrayList<Int>()
        for (r in r0..r1) {
            for (c in c0..c1) {
                val x = coverage.originX + (c + HALF) * coverage.cellM
                val z = coverage.originZ + (r + HALF) * coverage.cellM
                if (hole.contains(x, z)) cells += r * coverage.columns + c
            }
        }
        if (cells.isEmpty()) {
            coverage.cellOf((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f)?.let { cells += it[1] * coverage.columns + it[0] }
        }
        return cells
    }

    /**
     * The room's outline from [walls] when they chain end to start into a closed loop
     * (`[x0, z0, x1, z1, …]`), `null` otherwise.
     */
    internal fun outlineOf(walls: List<RescanWall>): FloatArray? {
        if (walls.size < MIN_WALLS) return null
        val outline = FloatArray(walls.size * 2)
        for ((i, wall) in walls.withIndex()) {
            val next = walls[(i + 1) % walls.size]
            if (abs(wall.bx - next.ax) > CHAIN_GAP_M || abs(wall.bz - next.az) > CHAIN_GAP_M) return null
            outline[i * 2] = wall.ax
            outline[i * 2 + 1] = wall.az
        }
        return outline
    }

    /**
     * The cells inside the room: those whose corners, drawn [EDGE_TOLERANCE_M] in, all lie in
     * [outline]; without one, the covered cells' filled footprint less its rim of one cell.
     */
    private fun insideMask(coverage: RescanCoverage, outline: FloatArray?): BooleanArray {
        val columns = coverage.columns
        val rows = coverage.rows
        if (outline != null) {
            val t = EDGE_TOLERANCE_M
            val m = coverage.cellM
            return BooleanArray(columns * rows) { at ->
                val x0 = coverage.originX + (at % columns) * m
                val z0 = coverage.originZ + (at / columns) * m
                insidePolygon(outline, x0 + t, z0 + t) && insidePolygon(outline, x0 + m - t, z0 + t) &&
                    insidePolygon(outline, x0 + t, z0 + m - t) && insidePolygon(outline, x0 + m - t, z0 + m - t)
            }
        }
        val enclosed = ScanGround.filled(BooleanArray(columns * rows) { coverage.density[it] > 0f }, columns, rows)
        return BooleanArray(columns * rows) { at ->
            val c = at % columns
            val r = at / columns
            enclosed[at] && NEIGHBOURS.all { (dc, dr) ->
                val nc = c + dc
                val nr = r + dr
                nc in 0 until columns && nr in 0 until rows && enclosed[nr * columns + nc]
            }
        }
    }

    private const val HALF = 0.5f
    private const val PERCENT = 100f
    private const val MIN_WALLS = 3

    /** The steps, column then row, from a grid's cell to the four side by side with it. */
    internal val NEIGHBOURS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
}

/** Whether `(x, z)` lies inside the closed [polygon] `[x0, z0, x1, z1, …]` (even-odd rule). */
internal fun insidePolygon(polygon: FloatArray, x: Float, z: Float): Boolean {
    var inside = false
    val n = polygon.size / 2
    var j = n - 1
    for (i in 0 until n) {
        val xi = polygon[i * 2]
        val zi = polygon[i * 2 + 1]
        val xj = polygon[j * 2]
        val zj = polygon[j * 2 + 1]
        if ((zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / (zj - zi) + xi) inside = !inside
        j = i
    }
    return inside
}

/**
 * The cells of a [columns] × [rows] grid that [holds] keeps, grouped into connected pieces (cells
 * side by side), in the order of each piece's first cell. A cell is its row-major index,
 * `row * columns + column`.
 */
internal fun connectedPieces(columns: Int, rows: Int, holds: (Int) -> Boolean): List<List<Int>> {
    val seen = BooleanArray(columns * rows)
    val stack = ArrayDeque<Int>()
    val pieces = ArrayList<List<Int>>()
    for (start in seen.indices) {
        if (seen[start] || !holds(start)) continue
        val piece = ArrayList<Int>()
        seen[start] = true
        stack.addLast(start)
        while (stack.isNotEmpty()) {
            val at = stack.removeLast()
            piece += at
            for ((dc, dr) in RescanZones.NEIGHBOURS) {
                val c = at % columns + dc
                val r = at / columns + dr
                if (c !in 0 until columns || r !in 0 until rows) continue
                val next = r * columns + c
                if (!seen[next] && holds(next)) {
                    seen[next] = true
                    stack.addLast(next)
                }
            }
        }
        pieces.add(piece)
    }
    return pieces
}

/**
 * The rectangle round [cells] of a grid [columns] wide, `[minX, minZ, maxX, maxZ]` in metres, its
 * cells [cellM] wide and the first one's corner at ([originX], [originZ]).
 */
internal fun cellBounds(cells: List<Int>, columns: Int, cellM: Float, originX: Float, originZ: Float): FloatArray {
    val c0 = cells.minOf { it % columns }
    val r0 = cells.minOf { it / columns }
    val c1 = cells.maxOf { it % columns } + 1
    val r1 = cells.maxOf { it / columns } + 1
    return floatArrayOf(originX + c0 * cellM, originZ + r0 * cellM, originX + c1 * cellM, originZ + r1 * cellM)
}
