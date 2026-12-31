package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import kotlin.math.abs

/*
 * Measure's lengths, drawn flat on the screen: one size whatever the distance, always level, never
 * seen edge-on. Each label's anchor is projected first; the layout then places the pills in screen
 * pixels so that none covers another: two short walls meeting at a corner, or a wall's length under
 * its own area, would stack into one illegible block.
 *
 * Greedy, by rank ([MeasureLabelRank]), the segments from the longest down. The live length is
 * always drawn, on its anchor; every other label tries its anchor, then above, below and higher,
 * tied back to it by a leader line once it moves, and is left out this frame if no slot holds it:
 * one length fewer on screen beats two that cannot be read. Pure, so the rules run in a JVM test.
 */

/** Which label wins a place when two would cover each other: the earlier rank. */
enum class MeasureLabelRank { Live, Area, Height, WallArea, Segment }

/**
 * One label Measure wants on screen: its [text] at [anchor], the point it measures. [key] is
 * unique on the board and stable across frames; [length] orders segments, longest first.
 */
data class MeasureLabelSpot(
    val key: String,
    val text: String,
    val anchor: Position,
    val rank: MeasureLabelRank,
    val length: Float = 0f,
)

/**
 * The labels of one measured figure, before layout: one per segment (its length at its midpoint),
 * the walls' height halfway up the first corner and, on a wall, its area halfway up the wall — net
 * of the doors and windows marked on it — then a closed room's floor area at its centre. The walls'
 * words are the readout card's ([measureWallText], #4765): none before a height reads. [wallHeight]
 * is the height read or set; [index] keeps keys apart between figures.
 */
fun measureFigureLabelSpots(
    index: Int,
    figure: MeasureFigure<*>,
    outline: List<Position>,
    numbers: MeasureFigureNumbers,
    wallHeight: Float,
    len: (Float) -> String,
    area: (Float) -> String,
): List<MeasureLabelSpot> {
    if (outline.size < 2) return emptyList()
    val spots = ArrayList<MeasureLabelSpot>()
    measureOutlineEdges(outline, figure.closed).forEachIndexed { i, (a, b) ->
        val d = measureDistanceMeters(a, b)
        spots += MeasureLabelSpot("f$index-segment-$i", len(d), measureMidpoint(a, b), MeasureLabelRank.Segment, d)
    }
    val wall = measureWallText(numbers, len, area)
    if (wall.height != null) {
        val first = outline.first()
        spots += MeasureLabelSpot("f$index-wall-0", wall.height, Position(first.x, first.y + wallHeight / 2f, first.z), MeasureLabelRank.Height)
        val wallArea = wall.net ?: wall.area
        if (figure.mode == MeasureMode.Wall && wallArea != null) {
            val mid = measureMidpoint(outline[0], outline[1])
            spots += MeasureLabelSpot("f$index-wall-1", wallArea, Position(mid.x, mid.y + wallHeight / 2f, mid.z), MeasureLabelRank.WallArea)
        }
    }
    if (figure.mode == MeasureMode.Room && figure.closed && outline.size >= MeasureBoard.MIN_OUTLINE_POINTS) {
        numbers.outlineArea?.let {
            val centre = Position(
                outline.map { p -> p.x }.average().toFloat(),
                outline.first().y,
                outline.map { p -> p.z }.average().toFloat(),
            )
            spots += MeasureLabelSpot("f$index-area", area(it), centre, MeasureLabelRank.Area)
        }
    }
    return spots
}

/** A label whose anchor is at ([x], [y]) on screen, drawn [width] x [height] pixels. */
data class MeasureProjectedSpot(
    val spot: MeasureLabelSpot,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

/** A label given its place: centred on ([x], [y]); [leader] when it left its anchor. */
data class MeasureScreenLabel(
    val spot: MeasureLabelSpot,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val anchorX: Float,
    val anchorY: Float,
) {
    val leader: Boolean get() = abs(x - anchorX) > 0.5f || abs(y - anchorY) > 0.5f
}

/** A screen area no label may cover, centred on ([x], [y]): the reticle, where the point goes. */
data class MeasureKeepOut(val x: Float, val y: Float, val halfWidth: Float, val halfHeight: Float)

/** The slots a label tries, in label heights (plus the gap) down the screen. */
private val SCREEN_SLOTS = floatArrayOf(0f, -1f, 1f, -2f)

/**
 * Places [spots] inside a [viewWidth] x [viewHeight] view, keeping [gap] pixels between pills.
 * Labels stay between [top] and [bottom], clear of the screen's own controls. A label whose
 * anchor is out of that band is left out, except the live one, which is pulled back in. No label
 * covers [keepOut] (the reticle: you must see where the point goes); the live one steps above it.
 */
fun measureScreenLabelLayout(
    spots: List<MeasureProjectedSpot>,
    viewWidth: Float,
    viewHeight: Float,
    gap: Float,
    top: Float = 0f,
    bottom: Float = viewHeight,
    keepOut: MeasureKeepOut? = null,
): List<MeasureScreenLabel> {
    fun covers(x: Float, y: Float, halfW: Float, halfH: Float) = keepOut != null &&
        abs(keepOut.x - x) < keepOut.halfWidth + halfW + gap && abs(keepOut.y - y) < keepOut.halfHeight + halfH + gap
    val ordered = spots.sortedWith(compareBy<MeasureProjectedSpot> { it.spot.rank }.thenByDescending { it.spot.length })
    val placed = ArrayList<MeasureScreenLabel>(spots.size)
    for (p in ordered) {
        val halfW = p.width / 2f
        val halfH = p.height / 2f
        // Pulled in from the side edges rather than dropped: a long line's length stays read.
        val x = p.x.coerceIn(halfW + gap, (viewWidth - halfW - gap).coerceAtLeast(halfW + gap))
        if (p.spot.rank == MeasureLabelRank.Live) {
            var y = p.y.coerceIn(top + halfH + gap, (bottom - halfH - gap).coerceAtLeast(top + halfH + gap))
            if (keepOut != null && covers(x, y, halfW, halfH)) y = keepOut.y - keepOut.halfHeight - halfH - gap
            placed += MeasureScreenLabel(p.spot, x, y, p.width, p.height, p.x, p.y)
            continue
        }
        if (p.x < 0f || p.x > viewWidth || p.y < top || p.y > bottom) continue
        for (slot in SCREEN_SLOTS) {
            val y = p.y + slot * (p.height + gap)
            if (x - halfW < 0f || x + halfW > viewWidth || y - halfH < top || y + halfH > bottom) continue
            if (covers(x, y, halfW, halfH)) continue
            val free = placed.none { o ->
                abs(o.x - x) < (o.width + p.width) / 2f + gap && abs(o.y - y) < (o.height + p.height) / 2f + gap
            }
            if (free) {
                placed += MeasureScreenLabel(p.spot, x, y, p.width, p.height, p.x, p.y)
                break
            }
        }
    }
    return placed
}
