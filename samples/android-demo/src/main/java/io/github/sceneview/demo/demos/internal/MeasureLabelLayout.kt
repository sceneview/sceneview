package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import kotlin.math.abs

/*
 * Where Measure's AR labels go, so they never pile up (2026 walkthrough, "Measure your space":
 * "too many overlapping labels, unreadable"). Every label used to be drawn at its own anchor —
 * a segment's midpoint, a corner's half height, the floor's centre — whatever else was there.
 * Two short walls meeting at a corner, a wall's length under its own area, the live length over
 * the last segment: the pills stacked into one illegible block.
 *
 * Labels are sized by their distance so they keep one size on screen ([measureLabelScale]), which
 * makes the collision test a plain rectangle test in the camera's image plane. The layout is
 * greedy, by rank: the label being measured right now first, then the room's area, the height,
 * a wall's area, then the segments from the longest down. Each label tries its anchor, then a
 * slot above it, below it, and two above; a label moved off its anchor is tied back to it by a
 * leader line. A label no slot can hold is left out this frame — one length fewer on screen
 * beats two that cannot be read — and comes back as soon as the camera moves to where it fits.
 *
 * Pure, so every rule runs in a JVM test.
 */

/** Which label wins a place when two would cover each other: the earlier rank. */
enum class MeasureLabelRank { Live, Area, Height, WallArea, Segment }

/**
 * One label Measure wants on screen: its [text] at [anchor], the point it measures. [key] is
 * stable across frames (it keys the node); [length] orders segments, longest first.
 */
data class MeasureLabelSpot(
    val key: String,
    val text: String,
    val anchor: Position,
    val rank: MeasureLabelRank,
    val length: Float = 0f,
)

/**
 * A label given a place: its centre at [position]. [leader] when it was moved off its anchor
 * and needs a line back to it.
 */
data class MeasureLabelPlaced(val spot: MeasureLabelSpot, val position: Position, val leader: Boolean)

/** The slots a label tries, in label heights along the screen's up: on its anchor, above, below, higher. */
internal val MEASURE_LABEL_SLOTS = floatArrayOf(0f, 1.3f, -1.3f, 2.6f)

/**
 * Places [spots] seen from [eye], whose screen axes are [right] and [up] (unit vectors, world
 * space), so that no two labels cover each other. A label is [labelWidth] x [labelHeight] metres
 * at scale 1, drawn at [scaleAt] of its distance and lifted [lift] (at scale 1) above its anchor,
 * as the AR nodes draw it. Labels behind the camera are left out. The live label is always placed,
 * on its anchor: it is the number the user is aiming for.
 */
fun measureLabelLayout(
    spots: List<MeasureLabelSpot>,
    eye: Position,
    right: Float3,
    up: Float3,
    labelWidth: Float,
    labelHeight: Float,
    lift: Float,
    scaleAt: (Float) -> Float = ::measureLabelScale,
): List<MeasureLabelPlaced> {
    // The camera looks down -Z: up x right is the line of sight.
    val axis = cross(up, right)
    if (!(length(axis) > 1e-6f)) return emptyList()
    val forward = normalize(axis)
    val taken = ArrayList<Rect>(spots.size)
    val placed = ArrayList<MeasureLabelPlaced>(spots.size)
    val ordered = spots.sortedWith(compareBy<MeasureLabelSpot> { it.rank }.thenByDescending { it.length })
    for (spot in ordered) {
        val toAnchor = spot.anchor - eye
        val depth = dot(toAnchor, forward)
        if (depth < MIN_DEPTH) continue
        val scale = scaleAt(length(toAnchor))
        val height = labelHeight * scale
        val halfW = labelWidth * scale / 2f / depth + PADDING
        val halfH = height / 2f / depth + PADDING
        val centre = spot.anchor + up * (lift * scale)
        val x = dot(centre - eye, right) / depth
        val y = dot(centre - eye, up) / depth
        val slots = if (spot.rank == MeasureLabelRank.Live) floatArrayOf(0f) else MEASURE_LABEL_SLOTS
        for (slot in slots) {
            val rect = Rect(x, y + slot * height / depth, halfW, halfH)
            if (spot.rank != MeasureLabelRank.Live && taken.any { it.overlaps(rect) }) continue
            taken += rect
            placed += MeasureLabelPlaced(spot, centre + up * (slot * height), leader = slot != 0f)
            break
        }
    }
    return placed
}

/**
 * The labels of one measured figure, before layout: one per segment (its length at its
 * midpoint), the wall labels ([measureWallLabels]: the height, and on a wall its area), and a
 * closed room's floor area at its centre. [index] keeps keys apart between figures; the walls'
 * labels sit at [wallHeight], the height read or set.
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
    val segments = if (figure.closed && outline.size > 2) outline.size else outline.size - 1
    for (i in 0 until segments) {
        val a = outline[i]
        val b = outline[(i + 1) % outline.size]
        val d = measureDistanceMeters(a, b)
        spots += MeasureLabelSpot("f$index-segment-$i", len(d), measureMidpoint(a, b), MeasureLabelRank.Segment, d)
    }
    if (figure.hasWalls) {
        measureWallLabels(figure, outline, numbers, wallHeight, len, area).forEachIndexed { i, label ->
            val rank = if (i == 0) MeasureLabelRank.Height else MeasureLabelRank.WallArea
            spots += MeasureLabelSpot("f$index-wall-$i", label.text, label.position, rank)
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

private data class Rect(val x: Float, val y: Float, val halfW: Float, val halfH: Float) {
    fun overlaps(o: Rect): Boolean = abs(x - o.x) < halfW + o.halfW && abs(y - o.y) < halfH + o.halfH
}

/** Nearer than this along the line of sight, metres, a label is behind or inside the camera. */
private const val MIN_DEPTH = 0.05f

/** Air kept between two labels, in image-plane units (about a quarter of a degree). */
private const val PADDING = 0.004f
