package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * "Your room, as a dollhouse" (#4075): a room recorded with the Rerun demo, cut open and stood on
 * a table as a miniature.
 *
 * Pure Kotlin, no ARCore and no Filament: which session opens, what of it is kept, how small it
 * is drawn and what the screen says are all decided here, so the tests pin what the screen draws.
 * The drawing itself reuses the replay's own layers (the plane photos, the points, the
 * path), fed the frame [RoomDollhouse.crop] returns.
 */

/**
 * How a room stands as a miniature: the [crop]ped content's footprint and height in the room's
 * own metres, and the scale it is drawn at — `1 : [denominator]`.
 *
 * The content is drawn offset by ([centerX], [floorY], [centerZ]) and scaled, so the middle of
 * the room's floor lands on the table where the anchor is.
 */
data class DollhouseFit(
    val centerX: Float,
    val floorY: Float,
    val centerZ: Float,
    val width: Float,
    val height: Float,
    val depth: Float,
    val denominator: Int,
) {
    /** The miniature's scale: `1 / denominator`. */
    val scale: Float get() = 1f / denominator

    /** `1:20`: the scale as a model maker writes it. */
    val label: String get() = "1:$denominator"

    /** The miniature's footprint, in centimetres on the table: `[width, depth]`. */
    fun footprintCentimetres(): IntArray = intArrayOf(
        Math.round(width * scale * 100f).coerceAtLeast(1),
        Math.round(depth * scale * 100f).coerceAtLeast(1),
    )
}

/**
 * A room ready to stand: what of it is drawn ([RoomDollhouse.crop]) and how ([RoomDollhouse.fit]),
 * with the scan's dense coloured cloud cut the same way ([RoomDollhouse.cropDense]) when it kept
 * one — the room itself, which then stands in for the planes and the points.
 */
class DollhouseRoom(val frame: ArDebugFrame, val fit: DollhouseFit, val dense: DenseCloud? = null)

object RoomDollhouse {
    /**
     * The longest side of the miniature is kept at or under this, in metres: a model you read from
     * arm's length, still on a table. At 35 cm a 4 m room came out a palm wide and its path a hair.
     */
    const val MAX_SIDE_M = 0.6f

    /**
     * The scales a miniature is drawn at: the model maker's ones, so the label reads as a scale
     * and not as a computed ratio. Close enough to each other that any room from 1 m to 30 m stands
     * between 40 and 60 cm: a room of 4 m opens at 1:8, one of 6 m at 1:10.
     */
    val SCALES = listOf(1, 2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32, 40, 50, 100)

    /** Points higher than this over the floor are the ceiling's: cut away, like a dollhouse's roof. */
    const val CUTAWAY_HEIGHT_M = 2.1f

    /** Points a little under the floor are still the floor's (ARCore's noise); deeper, they are dropped. */
    const val UNDER_FLOOR_M = 0.05f

    /** How far outside the room's planes and path a point may be and still belong to the room. */
    const val POINT_MARGIN_M = 0.5f

    /**
     * The radius of a point **on the table**, in metres: the replay sizes points by screen pixels,
     * the miniature by what reads from arm's length — a millimetre and a half.
     */
    const val MINIATURE_POINT_RADIUS_M = 0.0015f

    /** How much thicker than the points the path the phone walked is drawn: the line to follow. */
    const val MINIATURE_TRAIL_WEIGHT = 2f

    /** How far the plinth reaches past the room, in the room's metres, and how far under its floor. */
    const val BASE_MARGIN_M = 0.15f
    const val BASE_DROP_M = 0.02f

    /** How thick the plinth stands **on the table**, in metres: a model's base, not a sheet. */
    const val PLINTH_ON_TABLE_M = 0.008f

    /** How far the contact shadow reaches past the plinth **on the table**, in metres. */
    const val SHADOW_ON_TABLE_M = 0.012f

    /** Fewer points than this, with no plane, do not draw a room: they are ARCore's noise. */
    const val MIN_ROOM_POINTS = 30

    /** The height of one step of the floor search in a dense cloud ([floorOf]): a surfel's size. */
    const val FLOOR_BIN_M = 0.02f

    /**
     * The floor is the lowest height holding at least this share of the busiest one: a table or
     * a bed holds fewer up-facing surfels than the floor, the noise under the floor far fewer.
     */
    const val FLOOR_MIN_SHARE = 0.25f

    /** A surfel whose normal is at least this close to straight up lies on a floor or a table top. */
    const val UP_FACING = 0.8f

    /**
     * The share of a dense cloud's surfels, on each side, left out of the room's footprint
     * ([cropDense]): the far wall seen through a doorway or a window, not a wall of the room —
     * a wall holds far more of the cloud than this.
     */
    const val DENSE_OUTLIER_SHARE = 0.01f

    /** How far past that footprint a surfel is still the room's: a wall's thickness and its noise. */
    const val DENSE_MARGIN_M = 0.15f

    /**
     * The session to open: [requestedId] when it is still kept, else the newest room recorded on
     * this phone that kept a surface, else the newest session of any kind — preferring, again, one
     * with surfaces — else `null`: nothing recorded yet, and the screen offers to record one.
     * Never a stock asset.
     */
    fun pickSession(sessions: List<RerunStoredSession>, requestedId: String? = null): RerunStoredSession? {
        requestedId?.let { id -> sessions.firstOrNull { it.id == id }?.let { return it } }
        // A room to stand before a bare path: the newest recording that kept a surface.
        val candidates = sessions.filter { hasSurfaces(it) }.ifEmpty { sessions }
        return candidates.filter { it.source == RerunSessionSource.Recorded }.maxByOrNull { it.createdAt }
            ?: candidates.maxByOrNull { it.createdAt }
    }

    /** The recordings the dollhouse offers to stand instead of the one on the table, newest first. */
    fun choices(sessions: List<RerunStoredSession>): List<RerunStoredSession> =
        sessions.sortedByDescending { it.createdAt }

    /**
     * Whether a kept session holds any surface to stand, read from its `session.json` figures
     * without opening it: a recording with only the path walked and its photos has none.
     */
    fun hasSurfaces(session: RerunStoredSession): Boolean =
        session.planes > 0 || session.points >= MIN_ROOM_POINTS

    /**
     * Whether a [crop]ped room holds anything to stand as a room: a plane, or enough points to
     * show its shape. The path walked alone is not a room — a recording that only kept poses and
     * photos (#4075: the Record mode lost every plane and point on a real phone) says so, instead
     * of standing an empty plinth under a hair-thin line.
     */
    fun hasSurfaces(frame: ArDebugFrame): Boolean =
        frame.planes.any { it.vertexCount >= 3 } || frame.mapPointCount >= MIN_ROOM_POINTS

    /** Whether a [room] stands as one: [hasSurfaces] of its frame, or a dense cloud of its own. */
    fun hasSurfaces(room: DollhouseRoom): Boolean =
        hasSurfaces(room.frame) || (room.dense?.count ?: 0) >= MIN_ROOM_POINTS

    /**
     * The height of the room's floor: ARCore's floor plane when it found one; else the floor the
     * scan's dense cloud shows ([floorOf]); else the replay's guess, a little over a metre under
     * where the phone started. The guess put the whole room a hand too high or too low whenever
     * ARCore missed the floor, and the room then floated over, or sank into, the real one.
     */
    fun floorY(frame: ArDebugFrame, dense: DenseCloud? = null): Float {
        val hasFloorPlane = frame.planes.any { it.kind == DebugPlaneKind.Floor && it.vertexCount >= 3 }
        if (!hasFloorPlane) dense?.let(::floorOf)?.let { return it }
        return ArDebugGeometry.floorHeight(frame)
    }

    /**
     * The floor a dense [cloud] shows, `null` when too few of its surfels face up to tell: the
     * lowest [FLOOR_BIN_M] step of height holding at least [FLOOR_MIN_SHARE] of the busiest step's
     * up-facing surfels, averaged with its two neighbours. The floor is the largest horizontal
     * surface of a room, and the lowest: a table top is smaller, the noise under the floor sparse.
     */
    fun floorOf(cloud: DenseCloud): Float? {
        val normals = cloud.normals
        val heights = FloatArray(cloud.count)
        var n = 0
        for (i in 0 until cloud.count) {
            val y = cloud.positions[i * 3 + 1]
            val up = normals == null || normals[i * 3 + 1] >= UP_FACING
            if (y.isFinite() && up) heights[n++] = y
        }
        if (n < MIN_ROOM_POINTS) return null
        val sorted = heights.copyOf(n).also { it.sort() }
        // Between the first and the last percent: a stray surfel metres away never widens the search.
        val low = sorted[(n * DENSE_OUTLIER_SHARE).toInt()]
        val high = sorted[((n - 1) * (1f - DENSE_OUTLIER_SHARE)).toInt()]
        val bins = ((high - low) / FLOOR_BIN_M).toInt() + 1
        val counts = IntArray(bins)
        for (y in sorted) {
            if (y in low..high) counts[((y - low) / FLOOR_BIN_M).toInt().coerceIn(0, bins - 1)]++
        }
        val busiest = counts.max()
        val floorBin = counts.indexOfFirst { it >= busiest * FLOOR_MIN_SHARE }
        val from = low + (floorBin - 1) * FLOOR_BIN_M
        val to = low + (floorBin + 2) * FLOOR_BIN_M
        val near = sorted.filter { it >= from && it < to }
        return near.average().toFloat().takeIf { near.isNotEmpty() }
    }

    /**
     * The dense [cloud] cut open like the room ([crop]): its ceiling goes — everything higher than
     * [CUTAWAY_HEIGHT_M] over [floorY] — and so does what lies under the floor, or outside the
     * room's footprint: the cloud's own, from its first to its last percent ([DENSE_OUTLIER_SHARE])
     * along each axis, [DENSE_MARGIN_M] wider. A room seen from above, not its lid.
     */
    fun cropDense(cloud: DenseCloud, floorY: Float): DenseCloud {
        val top = floorY + CUTAWAY_HEIGHT_M
        val p = cloud.positions
        val band = (0 until cloud.count).filter { p[it * 3 + 1] in (floorY - UNDER_FLOOR_M)..top }
        if (band.isEmpty()) return DenseCloud.Empty
        val n = band.size
        val xs = FloatArray(n) { p[band[it] * 3] }.also { it.sort() }
        val zs = FloatArray(n) { p[band[it] * 3 + 2] }.also { it.sort() }
        val lo = (n * DENSE_OUTLIER_SHARE).toInt()
        val hi = ((n - 1) * (1f - DENSE_OUTLIER_SHARE)).toInt()
        val xRange = (xs[lo] - DENSE_MARGIN_M)..(xs[hi] + DENSE_MARGIN_M)
        val zRange = (zs[lo] - DENSE_MARGIN_M)..(zs[hi] + DENSE_MARGIN_M)
        val kept = band.filter { p[it * 3] in xRange && p[it * 3 + 2] in zRange }
        fun triples(all: FloatArray) = FloatArray(kept.size * 3).also { out ->
            kept.forEachIndexed { k, i -> all.copyInto(out, k * 3, i * 3, i * 3 + 3) }
        }
        return DenseCloud(
            positions = triples(p),
            colors = IntArray(kept.size) { cloud.colors[kept[it]] },
            normals = cloud.normals?.let(::triples),
            confidences = cloud.confidences?.let { all -> ByteArray(kept.size) { all[kept[it]] } },
            levels = cloud.levels?.let { all -> ByteArray(kept.size) { all[kept[it]] } },
        )
    }

    /**
     * The room cut open: the ceilings go, and so do the points above [CUTAWAY_HEIGHT_M], under the
     * floor, or more than [POINT_MARGIN_M] outside the room's planes and path (the far wall seen
     * through a doorway, a reflection). The photo frustums go too — a miniature has no camera.
     */
    fun crop(frame: ArDebugFrame, floorY: Float = ArDebugGeometry.floorHeight(frame)): ArDebugFrame {
        val top = floorY + CUTAWAY_HEIGHT_M
        val planes = frame.planes.filter { plane ->
            plane.kind != DebugPlaneKind.Ceiling && plane.vertexCount >= 3 && lowestY(plane) <= top
        }
        val box = ArDebugGeometry.contentBounds(
            ArDebugFrame(frame.time, frame.trail, null, FloatArray(0), FloatArray(0), planes, frame.anchors),
        )
        val kept = (0 until frame.mapPointCount).filter { i ->
            val y = frame.mapPoints[i * 3 + 1]
            y in (floorY - UNDER_FLOOR_M)..top &&
                (box == null || insideFootprint(box, frame.mapPoints[i * 3], frame.mapPoints[i * 3 + 2]))
        }
        val points = FloatArray(kept.size * 3)
        kept.forEachIndexed { k, i -> frame.mapPoints.copyInto(points, k * 3, i * 3, i * 3 + 3) }
        val colors = frame.mapPointColors?.let { all -> IntArray(kept.size) { all[kept[it]] } }
        return ArDebugFrame(
            time = frame.time,
            trail = frame.trail,
            camera = null,
            mapPoints = points,
            livePoints = FloatArray(0),
            planes = planes,
            anchors = frame.anchors,
            mapPointColors = colors,
        )
    }

    /** Whether ([x], [z]) lies within [POINT_MARGIN_M] of the room's footprint [box]. */
    private fun insideFootprint(box: FloatArray, x: Float, z: Float): Boolean =
        x in (box[0] - POINT_MARGIN_M)..(box[3] + POINT_MARGIN_M) &&
            z in (box[2] - POINT_MARGIN_M)..(box[5] + POINT_MARGIN_M)

    /**
     * How the [crop]ped [frame] — and its [cropDense]d cloud, when it kept one — stands as a
     * miniature, its floor at [floorY]; `null` when it holds nothing to stand — no path, plane,
     * point or surfel.
     */
    fun fit(
        frame: ArDebugFrame,
        floorY: Float = ArDebugGeometry.floorHeight(frame),
        dense: DenseCloud? = null,
    ): DollhouseFit? {
        val denseBounds = dense?.takeIf { it.count > 0 }?.bounds()
        val bounds = union(ArDebugGeometry.contentBounds(frame), denseBounds) ?: pointBounds(frame) ?: return null
        val pointTop = pointBounds(frame)?.get(4) ?: bounds[4]
        val width = bounds[3] - bounds[0]
        val depth = bounds[5] - bounds[2]
        return DollhouseFit(
            centerX = (bounds[0] + bounds[3]) / 2f,
            floorY = floorY,
            centerZ = (bounds[2] + bounds[5]) / 2f,
            width = width,
            height = (max(bounds[4], pointTop) - floorY).coerceAtLeast(MIN_HEIGHT_M),
            depth = depth,
            denominator = denominatorFor(max(width, depth)),
        )
    }

    /**
     * The room of [whole] (a session's last frame) and of its [dense] cloud, when the scan kept
     * one, [crop]ped and [fit] on one floor ([floorY]); `null` when it is empty.
     */
    fun room(whole: ArDebugFrame, dense: DenseCloud? = null): DollhouseRoom? {
        val floorY = floorY(whole, dense)
        val cropped = crop(whole, floorY)
        val keptDense = dense?.let { cropDense(it, floorY) }?.takeIf { it.count > 0 }
        return fit(cropped, floorY, keptDense)?.let { DollhouseRoom(cropped, it, keptDense) }
    }

    /** The box around [a] and [b] (`[minX, minY, minZ, maxX, maxY, maxZ]`); either may be missing. */
    private fun union(a: FloatArray?, b: FloatArray?): FloatArray? = when {
        a == null -> b
        b == null -> a
        else -> FloatArray(6) { if (it < 3) minOf(a[it], b[it]) else maxOf(a[it], b[it]) }
    }

    /** The smallest of [SCALES] that brings a room [longestSide] metres long under [MAX_SIDE_M]. */
    fun denominatorFor(longestSide: Float): Int {
        if (!longestSide.isFinite() || longestSide <= 0f) return SCALES.first()
        return SCALES.firstOrNull { longestSide / it <= MAX_SIDE_M } ?: SCALES.last()
    }

    /**
     * The replay's style, sized for a room drawn at [scale]: its points come out
     * [MINIATURE_POINT_RADIUS_M] wide on the table, and its path [MINIATURE_TRAIL_WEIGHT] times
     * thicker. At real size the style's own floor (4 mm) takes over.
     */
    fun styleFor(scale: Float): ArDebugStyle {
        val roomRadius = MINIATURE_POINT_RADIUS_M / scale.coerceAtLeast(MIN_SCALE)
        return ArDebugStyle(
            metresPerPixel = roomRadius / POINT_RADIUS_PIXELS,
            trailWeight = MINIATURE_TRAIL_WEIGHT,
        )
    }

    /**
     * The plinth under the room: the outline of its planes seen from above (their convex hull),
     * [BASE_MARGIN_M] wider all round, just under its floor, as a flat `[x,y,z, …]` polygon in the
     * room's own coordinates. A room scanned at an angle to the session's axes gets a plinth that
     * follows it, not the far larger box around it. With fewer than three corners to go on, the
     * [fit]'s rectangle.
     */
    fun basePolygon(frame: ArDebugFrame, fit: DollhouseFit): FloatArray {
        val corners = frame.planes.flatMap { plane ->
            (0 until plane.vertexCount).map { plane.polygon[it * 3] to plane.polygon[it * 3 + 2] }
        }
        val hull = convexHull(corners)
        if (hull.size < 3) return basePolygon(fit)
        val y = fit.floorY - BASE_DROP_M
        val cx = hull.map { it.first }.average().toFloat()
        val cz = hull.map { it.second }.average().toFloat()
        val out = FloatArray(hull.size * 3)
        hull.forEachIndexed { i, (x, z) ->
            val length = hypot(x - cx, z - cz).coerceAtLeast(MIN_HEIGHT_M)
            out[i * 3] = x + (x - cx) / length * BASE_MARGIN_M
            out[i * 3 + 1] = y
            out[i * 3 + 2] = z + (z - cz) / length * BASE_MARGIN_M
        }
        return out
    }

    /**
     * The plinth's thickness in the room's own metres, for a room drawn at [scale]: it stands
     * [PLINTH_ON_TABLE_M] thick on the table whatever the room's scale.
     */
    fun plinthThickness(scale: Float): Float = PLINTH_ON_TABLE_M / scale.coerceAtLeast(MIN_SCALE)

    /**
     * Everything the 3D view draws of a room, as `[minX, minY, minZ, maxX, maxY, maxZ]` with the
     * room centred on the origin and standing on its plinth's foot at 0: the [fit]'s own box and
     * the plinth under it, which runs [BASE_MARGIN_M] past the walls all round. The opening camera
     * frames this, not the walls alone — a plinth cut by the screen's edge reads as a room that
     * does not fit (#4492).
     */
    fun previewBounds(fit: DollhouseFit): FloatArray {
        val halfWidth = fit.width / 2f + BASE_MARGIN_M
        val halfDepth = fit.depth / 2f + BASE_MARGIN_M
        val top = BASE_DROP_M + plinthThickness(fit.scale) + fit.height
        return floatArrayOf(-halfWidth, 0f, -halfDepth, halfWidth, top, halfDepth)
    }

    /**
     * [polygon] (flat `[x,y,z, …]`, horizontal) pushed [margin] metres outwards from its centre,
     * at height [y]: the rings of the contact shadow around the plinth.
     */
    fun expand(polygon: FloatArray, margin: Float, y: Float): FloatArray {
        val n = polygon.size / 3
        if (n == 0) return FloatArray(0)
        var cx = 0f
        var cz = 0f
        for (i in 0 until n) {
            cx += polygon[i * 3]
            cz += polygon[i * 3 + 2]
        }
        cx /= n
        cz /= n
        val out = FloatArray(n * 3)
        for (i in 0 until n) {
            val x = polygon[i * 3]
            val z = polygon[i * 3 + 2]
            val length = hypot(x - cx, z - cz).coerceAtLeast(MIN_HEIGHT_M)
            out[i * 3] = x + (x - cx) / length * margin
            out[i * 3 + 1] = y
            out[i * 3 + 2] = z + (z - cz) / length * margin
        }
        return out
    }

    /** The [fit]'s own box, [BASE_MARGIN_M] wider all round: the plinth of a room without planes. */
    fun basePolygon(fit: DollhouseFit): FloatArray {
        val y = fit.floorY - BASE_DROP_M
        val hx = fit.width / 2f + BASE_MARGIN_M
        val hz = fit.depth / 2f + BASE_MARGIN_M
        val x0 = fit.centerX - hx
        val x1 = fit.centerX + hx
        val z0 = fit.centerZ - hz
        val z1 = fit.centerZ + hz
        return floatArrayOf(x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1)
    }

    /**
     * How far a room stood at real size drops, in its own units at [scaleFactor], from where it
     * was placed ([placedY]) to rest on the floor ARCore tracks ([floorY]) (#4720). The miniature
     * is placed on a table; switched to Real size it stayed there, its floor at the table's
     * height, and the room floated. Placed on the floor already — or no floor tracked yet — it
     * does not move.
     */
    fun floorDrop(floorY: Float?, placedY: Float, scaleFactor: Float): Float {
        val drop = (floorY ?: return 0f) - placedY
        if (drop > -MIN_FLOOR_DROP_M) return 0f
        return drop / scaleFactor.coerceAtLeast(MIN_DROP_SCALE)
    }

    /** A floor less than this under the placement is the plane it stands on, seen again. */
    const val MIN_FLOOR_DROP_M = 0.05f
    private const val MIN_DROP_SCALE = 0.05f

    /**
     * How the [room] is turned and where it stands around the anchor (see [DollhouseOrientation]).
     *
     * The side the recording started from — where the path walked begins, the doorway more often
     * than not — is turned towards +Z, the side of the anchor that faces the user (ARCore's hit
     * pose on a plane points +Z roughly at the device). A path that starts within
     * [ENTRANCE_MIN_M] of the room's middle names no side, and the room keeps its own axes.
     */
    fun orientation(room: DollhouseRoom): DollhouseOrientation {
        val fit = room.fit
        val trail = room.frame.trail
        val yaw = if (trail.size >= 3) {
            val dx = trail[0] - fit.centerX
            val dz = trail[2] - fit.centerZ
            // A turn of `yaw` about +Y takes (sin a, cos a) to (sin(a + yaw), cos(a + yaw)).
            if (hypot(dx, dz) >= ENTRANCE_MIN_M) -atan2(dx, dz) else 0f
        } else 0f
        // The fit's box, turned: how far its nearest side now reaches towards the user.
        val hw = fit.width / 2f
        val hd = fit.depth / 2f
        val front = listOf(-hw to -hd, hw to -hd, hw to hd, -hw to hd)
            .maxOf { (x, z) -> -x * sin(yaw) + z * cos(yaw) }
        return DollhouseOrientation(yawDegrees = Math.toDegrees(yaw.toDouble()).toFloat(), front = front)
    }

    /** The convex hull of [points] (x, z), counter-clockwise from the lowest x (monotone chain). */
    internal fun convexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val sorted = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        if (sorted.size < 3) return sorted
        fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>) =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
        fun chain(ordered: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
            val out = ArrayList<Pair<Float, Float>>()
            for (p in ordered) {
                while (out.size >= 2 && cross(out[out.size - 2], out.last(), p) <= 0f) out.removeAt(out.size - 1)
                out += p
            }
            return out.dropLast(1)
        }
        return chain(sorted) + chain(sorted.asReversed())
    }

    private fun lowestY(plane: DebugPlane): Float =
        (0 until plane.vertexCount).minOf { plane.polygon[it * 3 + 1] }

    private fun pointBounds(frame: ArDebugFrame): FloatArray? {
        if (frame.mapPointCount == 0) return null
        val b = FloatArray(6) { if (it < 3) Float.MAX_VALUE else -Float.MAX_VALUE }
        for (i in 0 until frame.mapPointCount) for (a in 0..2) {
            val v = frame.mapPoints[i * 3 + a]
            b[a] = minOf(b[a], v)
            b[a + 3] = maxOf(b[a + 3], v)
        }
        return b
    }

    /** `ArDebugStyle.mapPointRadius` is 2.4 px. */
    private const val POINT_RADIUS_PIXELS = 2.4f
    private const val MIN_SCALE = 0.001f
    private const val MIN_HEIGHT_M = 0.1f

    /** A path starting nearer the room's middle than this names no side to walk in from. */
    const val ENTRANCE_MIN_M = 0.3f
}

/**
 * How the room stands around the anchor, in the anchor's frame (+Y up, +Z towards the user): its
 * floor's middle turned [yawDegrees] about +Y, so the side the recording started from faces the
 * user. [front] is how far that side then reaches towards the user, in the room's metres.
 *
 * The miniature stands centred on the anchor, where the user aimed. At real size the room is
 * pushed back by [front] (see [offsetZ]): its near side sits on the anchor and the room reaches
 * away from the user, floor on the surface the miniature stood on — a room to look into, not one
 * centred on the anchor, half a metre away, whose walls and floor cut through the camera.
 */
data class DollhouseOrientation(val yawDegrees: Float, val front: Float) {
    /** How far along Z the turned room is drawn at [scale]: 0 for the miniature, `-front` at real size. */
    fun offsetZ(realSize: Boolean, scale: Float): Float = if (realSize) -front * scale else 0f
}

/**
 * How big the placed room may be pinched (#4731): one continuous range of absolute scales, from a
 * quarter of its tabletop scale up to its real size, whichever mode it stands in. The pinch used to
 * be the SDK's 25–400 % of each mode's own size: a 1:16 miniature stopped at 1:4, and only Real
 * size could be resized towards the miniature.
 *
 * The placement's pinch is a multiplier of the size the mode draws at ([base]): the tabletop scale
 * on the table, 1 at real size. [pinchRange] is the same absolute range in that multiplier.
 */
object DollhouseScale {
    /** The smallest a room is pinched to, as a share of its tabletop scale: Scene Viewer's 25 %. */
    const val MIN_OF_TABLETOP = 0.25f

    /** Real size: the largest a room is pinched to. A room bigger than itself reads as nothing. */
    const val REAL = 1f

    /** Within this share of real size, the room *is* at real size (the SDK's 100 % detent is 4 %). */
    const val REAL_WINDOW = 0.04f

    /** The scale the mode draws the room at, before any pinch. */
    fun base(fit: DollhouseFit, realSize: Boolean): Float = if (realSize) REAL else fit.scale

    /** The room's absolute scale once pinched by [factor]: `1/16` for a 1:16 miniature, 1 at real size. */
    fun absolute(fit: DollhouseFit, realSize: Boolean, factor: Float): Float = base(fit, realSize) * factor

    /** Every absolute scale the room may stand at: a quarter of the tabletop scale up to real size. */
    fun absoluteRange(fit: DollhouseFit): ClosedFloatingPointRange<Float> = fit.scale * MIN_OF_TABLETOP..REAL

    /** [absoluteRange] as a multiplier of [base]: what `AutoPlacementState.scaleRange` takes. */
    fun pinchRange(fit: DollhouseFit, realSize: Boolean): ClosedFloatingPointRange<Float> {
        val base = base(fit, realSize)
        val range = absoluteRange(fit)
        return range.start / base..range.endInclusive / base
    }

    /** Whether a room at [absolute] scale stands at its real size. */
    fun isReal(absolute: Float): Boolean = absolute >= REAL - REAL_WINDOW

    /** The model maker's denominator of [absolute]: 16 for `1:16`, at least 1. */
    fun denominator(absolute: Float): Int =
        if (absolute <= 0f || !absolute.isFinite()) 1 else max(1, (1f / absolute).roundToInt())
}

/** Where the placed room stands, as the recording's chip says it (#4731). */
enum class DollhousePlace { Table, Floor, RealSize }

/**
 * Where the placed room stands, from what ARCore tracks (#4731) — or `null` when that cannot be
 * told, so the chip says nothing rather than something wrong. It used to say "On the table"
 * whatever: on the floor, at real size, before anything was placed.
 *
 * [restY] is the height the room rests at — the anchor's, or the floor's once a room at real
 * size dropped to it ([RoomDollhouse.floorDrop]); [floorY] the lowest tracked plane
 * (`AutoPlacementState.floorHeight`), [cameraY] the camera's height
 * (`AutoPlacementState.cameraHeight`). A plane well above the tracked floor is a table; the lowest
 * one is the floor when the camera is a standing person's height above it. The lowest plane with
 * the camera close above it may be a table with no floor seen yet: unknown.
 */
@Suppress("ReturnCount", "LongParameterList") // one early answer per fact
fun dollhousePlace(
    placed: Boolean,
    realSize: Boolean,
    absoluteScale: Float,
    restY: Float?,
    floorY: Float?,
    cameraY: Float?,
): DollhousePlace? {
    if (!placed) return null
    if (realSize && DollhouseScale.isReal(absoluteScale)) return DollhousePlace.RealSize
    val y = restY ?: return null
    if (floorY != null && y - floorY > DollhousePlaceRule.TABLE_ABOVE_FLOOR_M) return DollhousePlace.Table
    if (cameraY != null && cameraY - y >= DollhousePlaceRule.CAMERA_ABOVE_FLOOR_M) return DollhousePlace.Floor
    return null
}

/** The thresholds [dollhousePlace] reads heights against. */
object DollhousePlaceRule {
    /** A surface this far above the tracked floor is furniture: the lowest coffee table is 0.3 m. */
    const val TABLE_ABOVE_FLOOR_M = 0.25f

    /**
     * The camera this far above the surface is held by someone standing on it: a phone at chest
     * height is 1.1–1.4 m over the floor, and 0.4–0.9 m over a 0.75 m table.
     */
    const val CAMERA_ABOVE_FLOOR_M = 1.0f
}

/** What the dollhouse screen shows, decided from what is known — see [dollhouseStage]. */
enum class DollhouseStage {
    /** The kept sessions are still being listed, or the chosen one is being read. */
    Loading,

    /** Nothing recorded yet: the screen offers to record a room. */
    Empty,

    /** The chosen session could not be read. */
    Failed,

    /**
     * The chosen session was read, but it holds no surface to stand, only the path walked and
     * its photos. The screen says so and offers to record again; it never stands a stand-in.
     */
    NoSurfaces,

    /** The miniature, on a table in AR. */
    InRoom,

    /** The miniature in a plain 3D view: this device has no AR, or the user asked for it. */
    Preview,
}

/**
 * The dollhouse screen's stage. [sessionsKnown] once the store has been listed, [hasSession] when
 * it holds one to open, [opened] / [openFailed] once it has been read, [hasSurfaces] `false` when
 * what was read holds no surface to stand ([RoomDollhouse.hasSurfaces]), [arAvailable] `false`
 * once ARCore said it cannot run here, and [previewChosen] when the user switched to the 3D view.
 */
@Suppress("LongParameterList") // one flag per fact the screen knows
fun dollhouseStage(
    sessionsKnown: Boolean,
    hasSession: Boolean,
    opened: Boolean,
    openFailed: Boolean,
    arAvailable: Boolean,
    previewChosen: Boolean,
    hasSurfaces: Boolean = true,
): DollhouseStage = when {
    !sessionsKnown -> DollhouseStage.Loading
    !hasSession -> DollhouseStage.Empty
    openFailed -> DollhouseStage.Failed
    !opened -> DollhouseStage.Loading
    !hasSurfaces -> DollhouseStage.NoSurfaces
    !arAvailable || previewChosen -> DollhouseStage.Preview
    else -> DollhouseStage.InRoom
}

/**
 * The dollhouse's AR placement, as the screen drives it (#4075). Pure: the screen keeps one and
 * replaces it on every action, and the tests pin each transition.
 *
 * [generation] names the `AutoPlacementState` in use: the screen remembers one state per
 * generation. A new one is needed whenever the AR view leaves the screen and comes back — its
 * `AutoPlacementScene` dismisses the state it was given on the way out, and a dismissed state
 * never places again, nor resets — and on Reset, so the room goes and nothing of the last
 * placement (anchor, twist, pinch) survives. [sceneKey] rebuilds the AR view itself (Restart,
 * when the anchor could not be found again). [realSize] is the Real size toggle. [holdUntil] is
 * the `uptimeMillis` before which nothing is placed: after Reset the table stays empty a beat,
 * long enough to see the room go and aim elsewhere. Without it the room came straight back where
 * it stood, on the very next frame, and Reset looked like it did nothing.
 */
data class DollhouseArControl(
    val generation: Int = 0,
    val sceneKey: Int = 0,
    val realSize: Boolean = false,
    val holdUntil: Long = 0L,
) {
    /** Whether a placement may be made at [nowMillis]. */
    fun armed(nowMillis: Long): Boolean = nowMillis >= holdUntil

    /** Reset: the room goes, back to its miniature scale, and stands again a beat later. */
    fun reset(nowMillis: Long): DollhouseArControl =
        copy(generation = generation + 1, realSize = false, holdUntil = nowMillis + RESET_HOLD_MS)

    /** The AR view left the screen: the 3D view, another recording, the camera closed. */
    fun leftAr(): DollhouseArControl = copy(generation = generation + 1, realSize = false, holdUntil = 0L)

    /** Restart: the AR view is rebuilt, and the room placed afresh. */
    fun restart(): DollhouseArControl =
        copy(generation = generation + 1, sceneKey = sceneKey + 1, realSize = false, holdUntil = 0L)

    fun toggleRealSize(): DollhouseArControl = copy(realSize = !realSize)

    companion object {
        /** How long the table stays empty after Reset. */
        const val RESET_HOLD_MS = 1_500L
    }
}

/** The dock's scale toggle as it reads: [label] on it, lit when [selected]. */
data class DollhouseScaleToggle(val label: String, val selected: Boolean)

/** The dollhouse screen's words, in one place (English, like the rest of the Rerun demo). */
class DollhouseCopy(private val strings: DemoStrings) {
    val OPENING: String get() = strings.get(R.string.ui_opening_your_room)
    val OPEN_FAILED: String get() = strings.get(R.string.ui_this_room_could_not_be_opened_scan_it_again_or_pick_another_scan)

    val NO_SURFACES_TITLE: String get() = strings.get(R.string.ui_this_recording_has_no_surfaces_yet_record_again)
    val NO_SURFACES_BODY: String get() = strings.get(R.string.ui_it_kept_the_path_you_walked_and_its_photos_but_no_floor_wall_or_t)
    val OTHER_RECORDINGS: String get() = strings.get(R.string.ui_or_stand_another_recording)
    val ON_THE_TABLE: String get() = strings.get(R.string.ui_on_the_table)
    val ON_THE_FLOOR: String get() = strings.get(R.string.ui_on_the_floor)
    val CHANGE_RECORDING: String get() = strings.get(R.string.ui_change_recording)
    val NO_SURFACES: String get() = strings.get(R.string.ui_no_surfaces)
    val RESET_HOLD: String get() = strings.get(R.string.ui_room_removed_point_at_a_table_it_stands_where_you_aim)

    val EMPTY_TITLE: String get() = strings.get(R.string.ui_no_room_recorded_yet)
    val EMPTY_BODY: String get() = strings.get(R.string.ui_scan_your_room_with_3d_scan_and_it_stands_on_your_table_as_a_mini)
    val RECORD: String get() = strings.get(R.string.ui_start_scanning)

    val REAL_SIZE: String get() = strings.get(R.string.ui_real_size)
    val RESET: String get() = strings.get(R.string.demo_rolling_balls_reset)
    val VIEW_3D: String get() = "3D"
    val VIEW_AR: String get() = strings.get(R.string.demo_mode_ar)
    val VIEW_3D_LABEL: String get() = strings.get(R.string.ar_place_show_in_3d)
    val VIEW_AR_LABEL: String get() = strings.get(R.string.ui_show_on_a_table_in_ar)

    val NO_AR: String get() = strings.get(R.string.ui_ar_isn_t_available_on_this_device_so_your_room_is_shown_in_3d)
    val PLACE_HINT: String get() = strings.get(R.string.ui_point_at_a_table_your_room_stands_on_it_as_a_miniature)
    val GESTURE_HINT: String get() = strings.get(R.string.ui_drag_to_move_twist_to_turn_pinch_to_resize)

    val INTRO: String get() = strings.get(R.string.ui_your_own_room_recorded_with_the_3d_scan_demo_cut_open_and_stood_o)

    /** The settings switch that draws the path the phone walked; off, so the room shows first. */
    val SHOW_PATH: String get() = strings.get(R.string.ui_show_the_path_you_walked)

    /**
     * What a miniature's scale is called: `Scale 1:40`. A bare `1:40` after a scan's title and
     * time read as the scan's duration — "1:40" for a 3:57 scan (#4720).
     */
    fun scale(fit: DollhouseFit): String = scale(fit.denominator)

    private fun scale(denominator: Int): String = strings.get(R.string.ui_scale_1_1_s , denominator)

    /**
     * The scale the room stands at now, pinch included (#4731): `Scale 1:7` for a 1:16 miniature
     * pinched to a bit more than twice its size, [REAL_SIZE] once it reaches its own size.
     */
    fun scaleAt(absolute: Float): String =
        if (DollhouseScale.isReal(absolute)) REAL_SIZE else scale(DollhouseScale.denominator(absolute))

    /** `Room · Sep 28, 2:32 PM · Scale 1:20`, the scale following the pinch. */
    fun peek(title: String, fit: DollhouseFit, realSize: Boolean, scaleFactor: Float = 1f): String =
        strings.get(R.string.demo_ar_rerun_plan_heading , title, scaleAt(DollhouseScale.absolute(fit, realSize, scaleFactor)))

    /** What the recording's chip says of where the room stands; `null` says nothing. */
    fun place(place: DollhousePlace?): String? = when (place) {
        DollhousePlace.Table -> ON_THE_TABLE
        DollhousePlace.Floor -> ON_THE_FLOOR
        DollhousePlace.RealSize -> REAL_SIZE
        null -> null
    }

    /**
     * The dock's scale toggle: always named [REAL_SIZE] and lit while the room stands at real
     * size, like every dock toggle — so the lit item and the pill above the dock ([peek]) always
     * name the same scale. It used to be named after the scale a tap would switch *to* yet lit
     * for the one shown, and read "Miniature", lit, under a pill saying "Real size".
     */
    fun scaleToggle(realSize: Boolean): DollhouseScaleToggle = DollhouseScaleToggle(REAL_SIZE, selected = realSize)

    /**
     * What a kept recording holds, read from its figures: `3 surfaces · 1,240 points`, or
     * [NO_SURFACES] when it kept only the path walked and its photos.
     */
    fun surfaces(planes: Int, points: Int): String {
        if (planes <= 0 && points < RoomDollhouse.MIN_ROOM_POINTS) return NO_SURFACES
        val parts = buildList {
            if (planes > 0) add(if (planes == 1) strings.get(R.string.ui_1_surface) else strings.get(R.string.ui_1_s_surfaces , planes))
            if (points > 0) add(if (points == 1) strings.get(R.string.ui_1_point) else String.format(Locale.US, strings.get(R.string.ui_d_points), points))
        }
        return parts.joinToString(" · ")
    }

    /**
     * `Scale 1:20 · 30 × 22 cm`, the footprint at the scale the room stands at now, or `Real size
     * · the room at its own size`. Where it stands is the chip's to say ([place]): "on the table"
     * here was wrong on the floor (#4731).
     */
    fun size(fit: DollhouseFit, realSize: Boolean, scaleFactor: Float = 1f): String {
        val absolute = DollhouseScale.absolute(fit, realSize, scaleFactor)
        if (DollhouseScale.isReal(absolute)) return strings.get(R.string.ui_1_s_the_room_at_its_own_size , REAL_SIZE)
        val w = Math.round(fit.width * absolute * 100f).coerceAtLeast(1)
        val d = Math.round(fit.depth * absolute * 100f).coerceAtLeast(1)
        return strings.get(R.string.ui_1_s_2_s_3_s_cm , scaleAt(absolute), w, d)
    }

    /**
     * The status pill while pinching: the scale the room now stands at, in every mode — `Scale 1:6`
     * once a 1:12 room is pinched to twice its size, `Scale 1:2` for a room at real size pinched
     * to half, [REAL_SIZE] when a miniature is pinched all the way up.
     */
    fun pinched(fit: DollhouseFit, scaleFactor: Float, realSize: Boolean): String =
        scaleAt(DollhouseScale.absolute(fit, realSize, scaleFactor))
}
