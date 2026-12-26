package io.github.sceneview.demo.demos.internal

/**
 * The empty areas of the live model's floor worth a line of guidance: a piece of missing floor
 * (cells side by side) [MIN_M2] at least that the scan already surrounds, [ENCLOSED] of its edge
 * bordering floor it has seen.
 *
 * What merely notches the model's outline is not one. The floor counted as missing is what the
 * model's hull spans, and a ragged outline leaves slivers and bays all along it: the scan fills
 * them by going on, or they lie behind a wall. Naming them told nothing (2026-11-14, the first
 * hand-held scan of a room: the line named one for 55 s on end and changed twelve times).
 */
internal object ScanLiveGaps {

    /** One such area: its [bounds] `[minX, minZ, maxX, maxZ]`, the point to [aim] at, its [area] in m². */
    class Gap(val bounds: FloatArray, val aim: Pair<Float, Float>, val area: Float)

    /** The least floor worth going back for: a step's worth, eight cells of 25 cm. */
    const val MIN_M2 = 0.5f

    /** The share of an area's edge that borders scanned floor, at least: a bay deeper than wide. */
    const val ENCLOSED = 0.7f

    /**
     * [ground]'s gaps. Each aims at the centre of its missing cell nearest their mean, so always
     * at the gap itself: the middle of an L-shaped gap's bounds lies on floor already scanned.
     */
    fun of(ground: ScanGround): List<Gap> {
        val columns = ground.columns
        return connectedPieces(columns, ground.rows) { ground.at(it % columns, it / columns) == ScanGround.MISSING }
            .mapNotNull { piece ->
                var scanned = 0
                var open = 0
                for (at in piece) for ((dc, dr) in RescanZones.NEIGHBOURS) {
                    when (ground.at(at % columns + dc, at / columns + dr)) {
                        ScanGround.MISSING -> Unit
                        ScanGround.OUTSIDE -> open++
                        else -> scanned++
                    }
                }
                val area = piece.size * ground.cellM * ground.cellM
                if (area >= MIN_M2 && scanned >= ENCLOSED * (scanned + open)) gap(ground, piece, area) else null
            }
    }

    private fun gap(ground: ScanGround, piece: List<Int>, area: Float): Gap {
        val m = ground.cellM
        var sumC = 0f
        var sumR = 0f
        for (at in piece) {
            sumC += at % ground.columns
            sumR += at / ground.columns
        }
        val meanC = sumC / piece.size
        val meanR = sumR / piece.size
        val nearest = piece.minBy { at ->
            val dc = at % ground.columns - meanC
            val dr = at / ground.columns - meanR
            dc * dc + dr * dr
        }
        return Gap(
            bounds = cellBounds(piece, ground.columns, m, ground.originX, ground.originZ),
            aim = (ground.originX + (nearest % ground.columns + HALF) * m) to
                (ground.originZ + (nearest / ground.columns + HALF) * m),
            area = area,
        )
    }

    private const val HALF = 0.5f
}
