package io.github.sceneview.demo.demos.internal

import kotlin.math.abs

/*
 * Measure's lengths are drawn flat on the screen, the way Google Measure and Apple Mesure draw
 * them (QA video 2026-11-29: "trop petit, on voit pas ce qu'on fait"): one size whatever the
 * distance, always level, never seen edge-on. The 3D labels they replace shrank to a few pixels
 * across a room and tilted with the floor.
 *
 * Each label's anchor is projected first; this lays the pills out in screen pixels so that none
 * covers another. Greedy, by rank like the 3D layout ([MeasureLabelRank]): the live length is
 * always drawn, on its anchor; every other label tries its anchor, then above, below and higher,
 * and is left out this frame if no slot holds it. Pure, so the rules run in a JVM test.
 */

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
        if (p.spot.rank == MeasureLabelRank.Live) {
            val x = p.x.coerceIn(halfW + gap, (viewWidth - halfW - gap).coerceAtLeast(halfW + gap))
            var y = p.y.coerceIn(top + halfH + gap, (bottom - halfH - gap).coerceAtLeast(top + halfH + gap))
            if (keepOut != null && covers(x, y, halfW, halfH)) y = keepOut.y - keepOut.halfHeight - halfH - gap
            placed += MeasureScreenLabel(p.spot, x, y, p.width, p.height, p.x, p.y)
            continue
        }
        if (p.x < 0f || p.x > viewWidth || p.y < top || p.y > bottom) continue
        for (slot in SCREEN_SLOTS) {
            val y = p.y + slot * (p.height + gap)
            // Pulled in from the side edges rather than dropped: a long line's length stays read.
            val x = p.x.coerceIn(halfW + gap, (viewWidth - halfW - gap).coerceAtLeast(halfW + gap))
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
