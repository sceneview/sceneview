package io.github.sceneview.demo.demos.internal.room

import io.github.sceneview.demo.demos.internal.stopIfInterrupted
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The scan's cloud in the room's own frame: `u`, `v` across the floor (the room squared to them
 * by its yaw), `h` above the floor, and each surfel's normal in that frame.
 */
internal class FrameCloud(
    val u: FloatArray,
    val v: FloatArray,
    val h: FloatArray,
    val nu: FloatArray,
    val nv: FloatArray,
    val ny: FloatArray,
) {
    val count: Int = u.size

    /** What could stand behind a face seen low: surfels from [STANDING_FROM_M] to [STANDING_TO_M] above the floor. */
    val standing: IntArray by lazy { indicesOf { h[it] in STANDING_FROM_M..STANDING_TO_M } }

    /** The floor's surfels: level within [band] of it, facing up. */
    fun floor(band: Float): IntArray = indicesOf { abs(h[it]) <= band && ny[it] >= RoomLevels.UP }

    /** Where surfel [i] stands along a wall of normal ([wu], [wv])… */
    fun tOf(i: Int, wu: Float, wv: Float): Float = u[i] * -wv + v[i] * wu

    /** …and how far out along that normal. */
    fun oOf(i: Int, wu: Float, wv: Float): Float = u[i] * wu + v[i] * wv

    /** The surfels to [keep], by index. */
    inline fun indicesOf(keep: (Int) -> Boolean): IntArray {
        val kept = IntArrayList()
        for (i in 0 until count) if (keep(i)) kept.add(i)
        return kept.toArray()
    }

    companion object {
        private const val STANDING_FROM_M = 0.25f
        private const val STANDING_TO_M = 2f

        /** [positions] and [normals] turned by [yaw] about +Y, heights from [floorY]. */
        fun of(positions: FloatArray, normals: FloatArray, floorY: Float, yaw: Float): FrameCloud {
            val n = positions.size / 3
            val c = cos(yaw)
            val s = sin(yaw)
            val u = FloatArray(n)
            val v = FloatArray(n)
            val h = FloatArray(n)
            val nu = FloatArray(n)
            val nv = FloatArray(n)
            val ny = FloatArray(n)
            for (i in 0 until n) {
                stopIfInterrupted()
                val x = positions[i * 3]
                val z = positions[i * 3 + 2]
                u[i] = c * x + s * z
                v[i] = -s * x + c * z
                h[i] = positions[i * 3 + 1] - floorY
                nu[i] = c * normals[i * 3] + s * normals[i * 3 + 2]
                nv[i] = -s * normals[i * 3] + c * normals[i * 3 + 2]
                ny[i] = normals[i * 3 + 1]
            }
            return FrameCloud(u, v, h, nu, nv, ny)
        }
    }
}

/**
 * One wall line: a vertical plane in the room's frame, its normal ([nu], [nv]) pointing into
 * the room, at [offset] along it (`p · n`), its surfels spread by [spread]. Along it (`t = p · τ`,
 * τ = (−nv, nu)) it is cut into [column]-wide columns from [t0]; [seen] are those the scan saw a
 * wall on, [tops] how high each was seen.
 */
internal class WallLine(
    val family: Int,
    val nu: Float,
    val nv: Float,
    val offset: Float,
    val spread: Float,
    val t0: Float,
    val column: Float,
    val seen: BooleanArray,
    val tops: FloatArray,
    val top: Float,
    val members: IntArray,
) {
    val tu: Float get() = -nv
    val tv: Float get() = nu
    val from: Float = t0 + max(0, seen.indexOfFirst { it }) * column
    val to: Float = t0 + (seen.indexOfLast { it } + 1) * column

    /** The stretches of the line drawn as a barrier: seen pieces, bridged gaps and corner extensions. */
    var barrier: List<ClosedFloatingPointRange<Float>> = emptyList()

    /** The stretches of the line that are seen pieces, small gaps filled. */
    var pieces: List<ClosedFloatingPointRange<Float>> = emptyList()

    /** The stretches of the line hidden behind furniture standing against it: the wall goes on there. */
    var screened: List<ClosedFloatingPointRange<Float>> = emptyList()

    fun seenAt(t: Float): Boolean {
        val k = floor((t - t0) / column).toInt()
        return k in seen.indices && seen[k]
    }

    fun tOf(u: Float, v: Float): Float = u * tu + v * tv
    fun oOf(u: Float, v: Float): Float = u * nu + v * nv
    fun pointU(t: Float): Float = offset * nu + t * tu
    fun pointV(t: Float): Float = offset * nv + t * tv
    fun parallel(other: WallLine): Boolean = abs(nu * other.nv - nv * other.nu) < PARALLEL_SIN

    companion object {
        /** Lines whose directions differ by less than this (sine) are parallel. */
        const val PARALLEL_SIN = 0.34f
    }
}

/**
 * The walls of a scan, as lines: vertical surfels grouped by the way they face (a family per
 * direction, snapped square to the room when within a few degrees), then by how far along it
 * they stand. Two layers of one wall — a scan that drifted draws it twice — are one line; a face
 * seen lower than the wall behind it is furniture. A face seen only low, as a phone held towards
 * the floor sees walls, is a wall when nothing stands behind it.
 */
internal object WallLines {
    /** A vertical face reaching this high above the floor is a wall, not furniture, unless the wall is seen behind it. */
    const val WALL_MIN_TOP_M = 1.3f

    /**
     * A vertical face seen only this high — a phone held towards the floor sees walls up to about
     * 0.9 m — is a wall when nothing stands within [STRIP_M] behind it: a sofa's front has its
     * seat and back there, a wall has the other side nobody saw.
     */
    const val LOW_WALL_MIN_TOP_M = 0.6f

    /** A wall is a line seen on more than this much of its length. */
    const val MIN_WALL_SEEN_M = 0.6f

    /**
     * Layers of one wall are one wall within this: a scan that drifted draws a wall twice, and
     * 0.3 m is under the thinnest gap two real facing walls leave between them.
     */
    const val WALL_MERGE_M = 0.3f

    /** A vertical face is furniture when the same wall is seen this much higher, within [STRIP_M] behind it. */
    const val FURNITURE_UNDER_M = 0.2f

    /** A direction within this of square to the room is squared, when its surfels agree ([SQUARE_STACK_SHARE]). */
    const val SNAP_DEG = 7f

    /** A family is squared when its surfels stack along the square normal at least this tightly, against their own. */
    const val SQUARE_STACK_SHARE = 0.9f

    /** The columns a line is cut into: the cell a scan is read on. */
    private const val COLUMN_M = RoomReader.CELL_M

    /** A peak of offsets covering this many cells is a candidate line. */
    private const val MIN_SUPPORT = 30

    /** [MIN_WALL_SEEN_M] counted on whole columns: half a column over. */
    private const val MIN_SEEN_M = MIN_WALL_SEEN_M + COLUMN_M / 2

    private const val STRIP_M = 1f
    private const val BEHIND_MIN_M = 0.1f
    private const val BIN_M = 0.02f
    private const val SMOOTH_BINS = 2
    private const val PEAK_APART_M = 0.08f
    private const val BAND_M = 0.1f
    private const val H_CELL_M = 0.1f
    private const val DEGREES = 360
    private const val AZIMUTH_SMOOTH = 3
    private const val FAMILY_APART_DEG = 15
    private const val FAMILY_REFINE_DEG = 10f
    private const val FAMILY_REACH_DEG = 20f
    private const val FAMILY_MIN_SHARE = 0.03f

    /**
     * A square direction of the room is a family with this share of the vertical surfels: the
     * walls of a cluttered bedroom scanned with a phone made 1.4 to 3 % each.
     */
    private const val FAMILY_SQUARE_SHARE = 0.01f
    private const val FAMILY_MIN_SURFELS = 50

    /** How far apart two shards of a wall may face: the normals of a wall's shards in a real scan were 19° apart. */
    private const val SHARD_REACH_DEG = 25f

    /**
     * How far apart along the wall two shards of it may stand: further apart, they are the faces
     * of two things standing before a wall never seen, not one wall.
     */
    private const val SHARD_GAP_M = 1f

    /**
     * The floor runs on behind a line, between two pieces of it, when it was seen from
     * [LOW_BEHIND_FROM_M] to [STRIP_M] behind it on this share of the columns between them.
     */
    private const val FLOOR_BEHIND_SHARE = 0.5f
    private const val FLOOR_BAND_M = 0.1f
    private const val QUARTER = 90f
    private const val GAP_FILL_M = 0.15f
    private const val END_NEAR_M = 0.3f
    private const val EXTEND_M = 0.6f
    private const val MIN_COLUMN_SURFELS = 3
    private const val MAX_BINS = 4000
    private const val TOP_SHARE = 0.9f
    private const val OVERLAP_SHARE = 0.5f
    private const val MIN_HORIZONTAL = 0.5f
    private const val LOW_BEHIND_FROM_M = 0.15f
    private const val LOW_ALONG_M = 0.1f
    private const val BEHIND_SHARE = 4
    private const val FACING_ALONG = 0.5f
    private const val ASIDE_M = 0.3f

    /** The wall lines of [cloud], each with its pieces and its barrier. */
    fun of(cloud: FrameCloud): List<WallLine> {
        val vertical = cloud.indicesOf {
            abs(cloud.ny[it]) <= RoomLevels.VERTICAL && cloud.h[it] in RoomLevels.WALL_FROM_M..RoomLevels.CEILING_MAX_M &&
                hypot(cloud.nu[it], cloud.nv[it]) >= MIN_HORIZONTAL
        }
        if (vertical.isEmpty()) return emptyList()
        val facing = FloatArray(vertical.size) { degreesOf(cloud.nu[vertical[it]], cloud.nv[vertical[it]]) }
        val families = familiesOf(cloud, vertical, facing)
        // Each vertical surfel joins the family it faces, if any is near enough.
        val assigned = Array(families.size) { IntArrayList() }
        for ((k, i) in vertical.withIndex()) {
            var best = -1
            var bestDiff = FAMILY_REACH_DEG
            for (f in families.indices) {
                val d = angleDiff(facing[k], families[f])
                if (d < bestDiff) {
                    bestDiff = d
                    best = f
                }
            }
            if (best >= 0) assigned[best].add(i)
        }
        val candidates = families.flatMapIndexed { f, degrees ->
            val (nu, nv) = normalAt(degrees)
            linesOf(cloud, assigned[f].toArray(), f, nu, nv)
        }
        val joined = shardsJoined(cloud, mergeLayers(cloud, candidates), families)
        return withoutFurniture(cloud, withoutFarFronts(cloud, joined)).also { connect(it) }
    }

    /**
     * For each of [columns] columns of a line at [offset], how many of the cloud's
     * [FrameCloud.standing] surfels that are not its [members] stand from [LOW_BEHIND_FROM_M] to
     * [STRIP_M] behind it, within [LOW_ALONG_M] along. A face running away from the line — the
     * next wall at a corner — does not count: only a top, or a face turned the line's way.
     */
    private fun behindOf(
        cloud: FrameCloud,
        members: IntArray,
        nu: Float,
        nv: Float,
        offset: Float,
        t0: Float,
        columns: Int,
    ): IntArray {
        val behind = IntArray(columns)
        val own = members.copyOf().also { it.sort() }
        for (i in cloud.standing) {
            val o = cloud.oOf(i, nu, nv)
            if (o > offset - LOW_BEHIND_FROM_M || o < offset - STRIP_M) continue
            if (abs(cloud.ny[i]) <= RoomLevels.VERTICAL && abs(cloud.nu[i] * nu + cloud.nv[i] * nv) < FACING_ALONG) continue
            val t = cloud.tOf(i, nu, nv)
            val k0 = max(0, floor((t - LOW_ALONG_M - t0) / COLUMN_M).toInt())
            val k1 = min(columns - 1, floor((t + LOW_ALONG_M - t0) / COLUMN_M).toInt())
            if (k0 > k1 || own.binarySearch(i) >= 0) continue
            for (k in k0..k1) behind[k]++
        }
        return behind
    }

    /**
     * The directions the walls face, in degrees of the room's frame: the peaks of the azimuths
     * ([facing]) of the [vertical] surfels.
     */
    private fun familiesOf(cloud: FrameCloud, vertical: IntArray, facing: FloatArray): List<Float> {
        val n = vertical.size
        val hist = IntArray(DEGREES)
        for (a in facing) hist[a.toInt().coerceIn(0, DEGREES - 1)]++
        val smooth = IntArray(DEGREES)
        for (b in 0 until DEGREES) {
            var sum = 0
            for (d in -AZIMUTH_SMOOTH..AZIMUTH_SMOOTH) sum += hist[(b + d + DEGREES) % DEGREES]
            smooth[b] = sum
        }
        val need = max(FAMILY_MIN_SURFELS, (n * FAMILY_MIN_SHARE).toInt())
        val order = (0 until DEGREES).filter { smooth[it] >= need }.sortedWith(compareBy({ -smooth[it] }, { it }))
        val peaks = ArrayList<Int>()
        for (b in order) {
            if (peaks.none { angleDiff(it.toFloat(), b.toFloat()) <= FAMILY_APART_DEG }) peaks += b
        }
        val families = ArrayList<Float>()
        for (p in peaks) {
            // The peak's own direction: the mean of the surfels around it.
            var sx = 0.0
            var sy = 0.0
            val near = IntArrayList()
            for (k in 0 until n) {
                if (angleDiff(facing[k], p + HALF) > FAMILY_REFINE_DEG) continue
                val i = vertical[k]
                near.add(i)
                val len = hypot(cloud.nu[i], cloud.nv[i])
                sx += cloud.nu[i] / len
                sy += cloud.nv[i] / len
            }
            var a = degreesOf(sx.toFloat(), sy.toFloat())
            val square = round(a / QUARTER) * QUARTER
            // Squared only when the surfels say so: they stack along the square normal about as
            // tightly as along their own. A wall built a few degrees off square keeps its turn.
            if (abs(a - square) <= SNAP_DEG && stackOf(cloud, near, square) >= stackOf(cloud, near, a) * SQUARE_STACK_SHARE) {
                a = square % DEGREES
            }
            if (families.none { angleDiff(it, a) < FAMILY_APART_DEG }) families += a
        }
        // In a cluttered room a wall can make under [FAMILY_MIN_SHARE] of the vertical surfels,
        // its faces lost among things turned every way. The room's frame was squared on all the
        // walls together: each of its four directions no family covers is one when
        // [FAMILY_SQUARE_SHARE] of the surfels face it — whether a wall stands there, its lines say.
        val squareNeed = max(FAMILY_MIN_SURFELS, (n * FAMILY_SQUARE_SHARE).toInt())
        for (q in 0 until DEGREES step QUARTER.toInt()) {
            val a = q.toFloat()
            if (smooth[q] >= squareNeed && families.none { angleDiff(it, a) < FAMILY_APART_DEG }) families += a
        }
        return families.sorted()
    }

    /**
     * How tightly [members] stack along the normal at [degrees]: the chance that two of them fall
     * in the same [BIN_M] slice of offset, averaged over two placements of the slices.
     */
    private fun stackOf(cloud: FrameCloud, members: IntArrayList, degrees: Float): Double {
        if (members.size == 0) return 0.0
        val rad = degrees * PI.toFloat() / HALF_TURN
        val nu = cos(rad)
        val nv = sin(rad)
        val o = FloatArray(members.size) { cloud.oOf(members[it], nu, nv) }
        val lo = o.min()
        val bins = min(MAX_BINS, ((o.max() - lo) / BIN_M).toInt() + 2)
        var sum = 0.0
        for (shift in floatArrayOf(0f, HALF)) {
            val hist = IntArray(bins)
            for (x in o) hist[((x - lo) / BIN_M + shift).toInt().coerceIn(0, bins - 1)]++
            for (c in hist) sum += c.toDouble() * c
        }
        return sum / 2 / (members.size.toDouble() * members.size)
    }

    /** The candidate lines of one family: peaks of the surfels' offsets, weighed by the cells they cover. */
    private fun linesOf(cloud: FrameCloud, members: IntArray, family: Int, nu: Float, nv: Float): List<WallLine> {
        if (members.isEmpty()) return emptyList()
        val o = FloatArray(members.size) { cloud.oOf(members[it], nu, nv) }
        val oMin = o.min()
        val bins = min(MAX_BINS, ((o.max() - oMin) / BIN_M).toInt() + 1)
        // Support: how many (along, height) cells a bin's surfels cover — a wall seen closely
        // weighs no more than one seen from afar.
        val keys = LongArray(members.size) { k ->
            val ob = ((o[k] - oMin) / BIN_M).toInt().coerceIn(0, bins - 1)
            val tc = floor(cloud.tOf(members[k], nu, nv) / COLUMN_M).toInt() + KEY_SHIFT
            val hc = (cloud.h[members[k]] / H_CELL_M).toInt().coerceIn(0, KEY_H - 1)
            (ob.toLong() shl KEY_O_BITS) or (tc.toLong() shl KEY_T_BITS) or hc.toLong()
        }
        keys.sort()
        val support = IntArray(bins)
        for (k in keys.indices) {
            if (k > 0 && keys[k] == keys[k - 1]) continue
            support[(keys[k] ushr KEY_O_BITS).toInt()]++
        }
        val smooth = RoomLevels.windowsOf(support, SMOOTH_BINS)
        val order = (0 until bins).filter {
            smooth[it] >= MIN_SUPPORT && (it == 0 || smooth[it] >= smooth[it - 1]) &&
                (it == bins - 1 || smooth[it] >= smooth[it + 1])
        }.sortedWith(compareBy({ -smooth[it] }, { it }))
        val peaks = ArrayList<Float>()
        for (b in order) {
            val at = oMin + (b + HALF) * BIN_M
            if (peaks.none { abs(it - at) < PEAK_APART_M }) peaks += at
        }
        peaks.sort()
        val groups = Array(peaks.size) { IntArrayList() }
        for (k in members.indices) {
            var best = -1
            var bestD = Float.MAX_VALUE
            for (p in peaks.indices) {
                val d = abs(o[k] - peaks[p])
                val left = if (p > 0) (peaks[p] - peaks[p - 1]) / 2 else BAND_M
                val right = if (p < peaks.size - 1) (peaks[p + 1] - peaks[p]) / 2 else BAND_M
                val band = min(BAND_M, if (o[k] < peaks[p]) left else right)
                if (d <= band && d < bestD) {
                    bestD = d
                    best = p
                }
            }
            if (best >= 0) groups[best].add(members[k])
        }
        return groups.mapNotNull { lineOf(cloud, it.toArray(), family, nu, nv) }
    }

    /**
     * A line from its surfels: where they stand, how they spread, which columns they cover and how
     * high. A column is seen up to [WALL_MIN_TOP_M]; one seen only from [LOW_WALL_MIN_TOP_M] is
     * when less than a [BEHIND_SHARE]th of its own surfels stand behind it ([behindOf]). Only the
     * columns to [keep] count.
     */
    private fun lineOf(
        cloud: FrameCloud,
        members: IntArray,
        family: Int,
        nu: Float,
        nv: Float,
        keep: (Int) -> Boolean = { true },
    ): WallLine? {
        if (members.isEmpty()) return null
        val t0 = floor(members.minOf { cloud.tOf(it, nu, nv) } / COLUMN_M) * COLUMN_M
        val columns = ((members.maxOf { cloud.tOf(it, nu, nv) } - t0) / COLUMN_M).toInt() + 1
        fun columnOf(i: Int) = ((cloud.tOf(i, nu, nv) - t0) / COLUMN_M).toInt().coerceIn(0, columns - 1)
        val counts = IntArray(columns)
        val tops = FloatArray(columns)
        for (i in members) {
            val k = columnOf(i)
            counts[k]++
            tops[k] = max(tops[k], cloud.h[i])
        }
        val behind by lazy { behindOf(cloud, members, nu, nv, offsetOf(cloud, members, nu, nv), t0, columns) }
        val seen = BooleanArray(columns) {
            counts[it] >= MIN_COLUMN_SURFELS && keep(it) &&
                (tops[it] >= WALL_MIN_TOP_M ||
                    tops[it] >= LOW_WALL_MIN_TOP_M && behind[it] < max(MIN_COLUMN_SURFELS, counts[it] / BEHIND_SHARE))
        }
        val kept = IntArrayList()
        var sum = 0.0
        var squares = 0.0
        for (i in members) {
            if (!seen[columnOf(i)]) continue
            kept.add(i)
            val o = cloud.oOf(i, nu, nv).toDouble()
            sum += o
            squares += o * o
        }
        if (kept.size == 0) return null
        val mean = sum / kept.size
        val spread = sqrt(max(0.0, squares / kept.size - mean * mean)).toFloat()
        val seenTops = (0 until columns).filter { seen[it] }.map { tops[it] }.sorted()
        val top = seenTops[min(seenTops.size - 1, (seenTops.size * TOP_SHARE).toInt())]
        return WallLine(family, nu, nv, mean.toFloat(), spread, t0, COLUMN_M, seen, tops, top, kept.toArray())
    }

    /** How far out along the normal ([nu], [nv]) the [members] stand, on average. */
    private fun offsetOf(cloud: FrameCloud, members: IntArray, nu: Float, nv: Float): Float =
        (members.sumOf { cloud.oOf(it, nu, nv).toDouble() } / members.size).toFloat()

    /** Whether [line] was seen along a wall's length. */
    private fun longEnough(line: WallLine): Boolean = line.seen.count { it } * COLUMN_M > MIN_SEEN_M

    /** Two [layers] of one wall are one line. */
    private fun mergeLayers(cloud: FrameCloud, lines: List<WallLine>): List<WallLine> =
        linked(lines.size) { a, b -> layers(lines[a], lines[b]) }.mapNotNull { group ->
            val first = lines[group[0]]
            if (group.size == 1) return@mapNotNull first
            val members = group.flatMap { lines[it].members.asList() }.sorted().toIntArray()
            lineOf(cloud, members, first.family, first.nu, first.nv)
        }

    /**
     * Whether [a] and [b] are two layers of one wall, close and side by side and as high as each
     * other — but a face standing against a wall seen only low, the wall seen beside it and hardly
     * behind it, is furniture before the wall however near: a headboard is not a layer of its wall.
     */
    private fun layers(a: WallLine, b: WallLine): Boolean {
        if (a.family != b.family || abs(a.offset - b.offset) > WALL_MERGE_M) return false
        val overlap = min(a.to, b.to) - max(a.from, b.from)
        if (overlap < OVERLAP_SHARE * min(a.to - a.from, b.to - b.from)) return false
        if (abs(a.top - b.top) > FURNITURE_UNDER_M) return false
        val front = if (a.offset > b.offset) a else b
        val back = if (front === a) b else a
        return back.top >= WALL_MIN_TOP_M || front.offset - back.offset < BEHIND_MIN_M || !against(front, back)
    }

    /**
     * A wall the depth returned only in shards is one line: pieces each seen along too little to
     * be a wall, their normals turned up to [SHARD_REACH_DEG] apart — so in two families, which
     * [mergeLayers] never joins — and in layers up to [WALL_MERGE_M] out of line. Short lines are
     * chained two [shards] at a time. A chain is refitted on its pieces' mean normal, weighed by
     * their surfels — squared when within [SNAP_DEG] of the room's square, the frame the walls
     * together were squared to — when its pieces all stand within [WALL_MERGE_M] along it and no
     * line facing its way stands behind it: what has something behind it is clutter, not the
     * room's edge. The line keeps only the columns its pieces saw, and is kept when they make a
     * wall's length together.
     */
    private fun shardsJoined(cloud: FrameCloud, lines: List<WallLine>, families: List<Float>): List<WallLine> {
        val short = lines.filter { !longEnough(it) }
        val joined = ArrayList<WallLine>()
        val used = HashSet<WallLine>()
        for (group in linked(short.size) { a, b -> shards(short[a], short[b]) }) {
            if (group.size < 2) continue
            val pieces = group.map { short[it] }
            val members = pieces.flatMap { it.members.asList() }.toIntArray()
            var su = 0f
            var sv = 0f
            for (piece in pieces) {
                su += piece.nu * piece.members.size
                sv += piece.nv * piece.members.size
            }
            val mean = degreesOf(su, sv)
            val square = round(mean / QUARTER) * QUARTER % DEGREES
            val best = if (angleDiff(mean, square) <= SNAP_DEG) square else mean
            val (nu, nv) = normalAt(best)
            val out = pieces.map { middleOut(it, nu, nv) }
            if (out.max() - out.min() > WALL_MERGE_M) continue
            if (pieces.any { angleDiff(degreesOf(it.nu, it.nv), best) > SHARD_REACH_DEG }) continue
            val offset = offsetOf(cloud, members, nu, nv)
            val ends = pieces.flatMap { listOf(along(it, it.from, nu, nv), along(it, it.to, nu, nv)) }
            val behind = lines.any {
                val a = along(it, it.from, nu, nv)
                val b = along(it, it.to, nu, nv)
                it !in pieces && angleDiff(degreesOf(it.nu, it.nv), best) <= SHARD_REACH_DEG &&
                    middleOut(it, nu, nv) in (offset - STRIP_M)..(offset - BEHIND_MIN_M) &&
                    max(a, b) > ends.min() && min(a, b) < ends.max()
            }
            if (behind) continue
            val family = families.indices.minBy { angleDiff(families[it], best) }
            val t0 = floor(members.minOf { cloud.tOf(it, nu, nv) } / COLUMN_M) * COLUMN_M
            val line = lineOf(cloud, members, family, nu, nv) { k ->
                val t = t0 + (k + HALF) * COLUMN_M
                pieces.any { it.seenAt(it.tOf(offset * nu + t * -nv, offset * nv + t * nu)) }
            }
            if (line == null || !longEnough(line)) continue
            joined += line
            used += pieces
        }
        return lines.filter { it !in used } + joined
    }

    /**
     * Whether [a] and [b] can be two shards of one wall: facing within [SHARD_REACH_DEG] of each
     * other, within [WALL_MERGE_M] along the normal they share, at most [SHARD_GAP_M] between them
     * along it.
     */
    private fun shards(a: WallLine, b: WallLine): Boolean {
        if (a.nu * b.nu + a.nv * b.nv < cos(SHARD_REACH_DEG * PI.toFloat() / HALF_TURN)) return false
        val len = hypot(a.nu + b.nu, a.nv + b.nv)
        val nu = (a.nu + b.nu) / len
        val nv = (a.nv + b.nv) / len
        return abs(middleOut(a, nu, nv) - middleOut(b, nu, nv)) <= WALL_MERGE_M && gapAlong(a, b, nu, nv) <= SHARD_GAP_M
    }

    /** How far out along the normal ([nu], [nv]) the middle of [line] stands. */
    private fun middleOut(line: WallLine, nu: Float, nv: Float): Float {
        val t = (line.from + line.to) / 2
        return line.pointU(t) * nu + line.pointV(t) * nv
    }

    /** Where the point of [line] at [t] stands along the wall of normal ([nu], [nv]). */
    private fun along(line: WallLine, t: Float, nu: Float, nv: Float): Float = line.pointU(t) * -nv + line.pointV(t) * nu

    /** How far apart [a] and [b] stand along the wall of normal ([nu], [nv]): 0 when they overlap. */
    private fun gapAlong(a: WallLine, b: WallLine, nu: Float, nv: Float): Float {
        val a0 = along(a, a.from, nu, nv)
        val a1 = along(a, a.to, nu, nv)
        val b0 = along(b, b.from, nu, nv)
        val b1 = along(b, b.to, nu, nv)
        return max(0f, max(min(a0, a1), min(b0, b1)) - min(max(a0, a1), max(b0, b1)))
    }

    /**
     * Pieces in line are one wall only as far as shards out of line are: two stretches of a line
     * more than [SHARD_GAP_M] apart, the floor seen running on behind the line between them, are
     * the fronts of two things standing before a wall never seen — a wall has no floor seen behind
     * it. The line is cut there, and each part has to be seen along a wall's length on its own,
     * counted on its columns and measured on its surfels — a front 0.6 m wide can straddle
     * thirteen 5 cm columns: one that is not is dropped, its columns no longer seen. A line cut
     * nowhere is left as it is.
     */
    private fun withoutFarFronts(cloud: FrameCloud, lines: List<WallLine>): List<WallLine> {
        val gapColumns = (SHARD_GAP_M / COLUMN_M).toInt()
        val floor by lazy { cloud.floor(FLOOR_BAND_M) }
        return lines.mapNotNull { line ->
            // The parts the line is cut into, each from its first seen column to its last.
            val parts = ArrayList<IntRange>()
            var first = -1
            var last = -1
            for (k in line.seen.indices) {
                if (!line.seen[k]) continue
                if (first >= 0 && k - last - 1 > gapColumns && floorBehind(cloud, floor, line, last + 1, k)) {
                    parts += first..last
                    first = k
                }
                if (first < 0) first = k
                last = k
            }
            if (first >= 0) parts += first..last
            if (parts.size < 2) return@mapNotNull line
            val kept = parts.filter { part ->
                part.count { line.seen[it] } * COLUMN_M > MIN_SEEN_M && extentOf(cloud, line, part) > MIN_SEEN_M
            }
            if (kept.size == parts.size) return@mapNotNull line
            val stretches = kept.map { (line.t0 + it.first * COLUMN_M)..(line.t0 + (it.last + 1) * COLUMN_M) }
            // The line's surfels start in its first seen column: the new line's columns count from there.
            lineOf(cloud, line.members, line.family, line.nu, line.nv) { k ->
                val t = line.from + (k + HALF) * COLUMN_M
                stretches.any { t in it }
            }
        }
    }

    /** How far along [line] its surfels in [columns] reach, from the first of them to the last. */
    private fun extentOf(cloud: FrameCloud, line: WallLine, columns: IntRange): Float {
        val stretch = (line.t0 + columns.first * line.column)..(line.t0 + (columns.last + 1) * line.column)
        val at = line.members.map { cloud.tOf(it, line.nu, line.nv) }.filter { it in stretch }
        return if (at.isEmpty()) 0f else at.max() - at.min()
    }

    /**
     * Whether the [floor] was seen behind [line] — from [LOW_BEHIND_FROM_M] to [STRIP_M] behind
     * it — on [FLOOR_BEHIND_SHARE] of its columns from [from] until [until].
     */
    private fun floorBehind(cloud: FrameCloud, floor: IntArray, line: WallLine, from: Int, until: Int): Boolean {
        val behind = BooleanArray(until - from)
        for (i in floor) {
            val depth = line.offset - line.oOf(cloud.u[i], cloud.v[i])
            if (depth < LOW_BEHIND_FROM_M || depth > STRIP_M) continue
            val k = floor((line.tOf(cloud.u[i], cloud.v[i]) - line.t0) / line.column).toInt()
            if (k in from until until) behind[k - from] = true
        }
        return behind.count { it } >= behind.size * FLOOR_BEHIND_SHARE
    }

    /**
     * Drops what is furniture: a column seen lower than a line of the same family standing
     * behind it (within [STRIP_M]) by [FURNITURE_UNDER_M] — a wardrobe's front before the wall
     * seen over it. A line left with too little of it seen is no wall.
     *
     * A wall seen only low says nothing of what stands before it higher up, and a wardrobe
     * against it is seen no higher: a face in front of it (within [STRIP_M]) that the wall goes on
     * beside and is hardly seen behind is furniture too — dropped with its sides, the wall
     * [WallLine.screened] behind it. A chimney breast seen only low is taken for one: its
     * footprint is counted in the room.
     */
    private fun withoutFurniture(cloud: FrameCloud, lines: List<WallLine>): List<WallLine> {
        // [other] faces as [line] does and stands right behind it, within [STRIP_M].
        fun isBehind(other: WallLine, line: WallLine) = other !== line && other.family == line.family &&
            other.offset <= line.offset - BEHIND_MIN_M && other.offset >= line.offset - STRIP_M
        val dropped = HashSet<WallLine>()
        val screens = HashMap<WallLine, ArrayList<ClosedFloatingPointRange<Float>>>()
        for (front in lines) {
            val wall = lines.firstOrNull { isBehind(it, front) && it.top < WALL_MIN_TOP_M && against(front, it) } ?: continue
            dropped += front
            screens.getOrPut(wall) { ArrayList() } += front.from..front.to
            for (side in lines) if (!side.parallel(wall) && sideOf(side, front, wall)) dropped += side
        }
        val result = ArrayList<WallLine>()
        for (line in lines) {
            if (line in dropped) continue
            val behind = lines.filter { it !in dropped && isBehind(it, line) }
            val kept = if (behind.isEmpty()) {
                line
            } else {
                lineOf(cloud, line.members, line.family, line.nu, line.nv) { k ->
                    val t = line.t0 + (k + HALF) * COLUMN_M
                    behind.none { other ->
                        val j = floor((t - other.t0) / COLUMN_M).toInt()
                        j in other.seen.indices && other.seen[j] && other.tops[j] > line.tops[k] + FURNITURE_UNDER_M
                    }
                }
            } ?: continue
            if (longEnough(kept)) {
                screens[line]?.let { kept.screened = it }
                result += kept
            }
        }
        return result.sortedWith(compareBy({ it.family }, { it.offset }))
    }

    /** Whether [side] runs, end to end, between [front] and the [wall] it stands against: a side of that furniture. */
    private fun sideOf(side: WallLine, front: WallLine, wall: WallLine): Boolean =
        floatArrayOf(side.from, side.to).all { t ->
            val u = side.pointU(t)
            val v = side.pointV(t)
            val along = wall.tOf(u, v)
            val depth = wall.oOf(u, v)
            along in (front.from - ASIDE_M)..(front.to + ASIDE_M) &&
                depth in (wall.offset - BEHIND_MIN_M)..(front.offset + BEHIND_MIN_M)
        }

    /**
     * Whether [front] stands against [wall]: the wall is seen right beside it, within [ASIDE_M] of
     * one of its ends, and hardly behind it.
     */
    private fun against(front: WallLine, wall: WallLine): Boolean {
        fun seenOver(from: Float, to: Float): Int {
            var count = 0
            var t = from + wall.column / 2
            while (t < to) {
                if (wall.seenAt(t)) count++
                t += wall.column
            }
            return count
        }
        val beside = seenOver(front.from - ASIDE_M, front.from) > 0 || seenOver(front.to, front.to + ASIDE_M) > 0
        val columns = ((front.to - front.from) / wall.column).toInt()
        return beside && seenOver(front.from, front.to) * 2 < columns
    }

    /**
     * Each line's pieces (seen stretches, gaps under [GAP_FILL_M] filled) and its barrier: the
     * pieces, the gaps between them that are not a way into more of the room — a gap is one when
     * at both its ends another wall sets off away from the room, as the walls of a T's stem or
     * of an alcove do — and its ends carried to the next wall when that is within [EXTEND_M].
     */
    private fun connect(lines: List<WallLine>) {
        for (line in lines) {
            val pieces = ArrayList<ClosedFloatingPointRange<Float>>()
            var start = -1
            var lastSeen = -1
            for (k in line.seen.indices) {
                if (!line.seen[k]) continue
                if (start >= 0 && (k - lastSeen - 1) * line.column >= GAP_FILL_M) {
                    pieces += (line.t0 + start * line.column)..(line.t0 + (lastSeen + 1) * line.column)
                    start = k
                }
                if (start < 0) start = k
                lastSeen = k
            }
            if (start >= 0) pieces += (line.t0 + start * line.column)..(line.t0 + (lastSeen + 1) * line.column)
            line.pieces = pieces
        }
        for (line in lines) {
            val barrier = ArrayList<ClosedFloatingPointRange<Float>>()
            val pieces = joined(line.pieces, line.screened)
            if (pieces.isEmpty()) continue
            var from = pieces[0].start
            for (p in 0 until pieces.size - 1) {
                val a = pieces[p].endInclusive
                val b = pieces[p + 1].start
                val open = leavesRoom(line, a, lines, gapAhead = true) && leavesRoom(line, b, lines, gapAhead = false)
                if (open) {
                    barrier += from..a
                    from = b
                }
            }
            barrier += from..pieces.last().endInclusive
            // Ends carried to the nearest wall they meet, open gap ends included.
            val extended = barrier.map { range ->
                val lo = reachOf(line, range.start, lines, backward = true) ?: range.start
                val hi = reachOf(line, range.endInclusive, lines, backward = false) ?: range.endInclusive
                lo..hi
            }
            line.barrier = extended
        }
    }

    /** The seen [pieces] with the [screened] stretches beside them, one stretch where they are within [ASIDE_M]. */
    private fun joined(
        pieces: List<ClosedFloatingPointRange<Float>>,
        screened: List<ClosedFloatingPointRange<Float>>,
    ): List<ClosedFloatingPointRange<Float>> {
        if (screened.isEmpty() || pieces.isEmpty()) return pieces
        val all = (pieces + screened).sortedBy { it.start }
        val result = ArrayList<ClosedFloatingPointRange<Float>>()
        var from = all[0].start
        var to = all[0].endInclusive
        for (k in 1 until all.size) {
            val range = all[k]
            if (range.start <= to + ASIDE_M) {
                to = max(to, range.endInclusive)
            } else {
                result += from..to
                from = range.start
                to = range.endInclusive
            }
        }
        result += from..to
        return result
    }

    /** Another wall sets off from [t] of [line], away from the room, facing the gap ([gapAhead]: the gap runs on towards +t). */
    private fun leavesRoom(line: WallLine, t: Float, lines: List<WallLine>, gapAhead: Boolean): Boolean {
        val pu = line.pointU(t)
        val pv = line.pointV(t)
        for (other in lines) {
            if (other === line || other.parallel(line)) continue
            for (piece in other.pieces) {
                for (end in floatArrayOf(piece.start, piece.endInclusive)) {
                    val eu = other.pointU(end)
                    val ev = other.pointV(end)
                    if (hypot(eu - pu, ev - pv) > END_NEAR_M) continue
                    // The other wall runs from that end into the piece: which way is that?
                    val sign = if (end == piece.start) 1f else -1f
                    val du = other.tu * sign
                    val dv = other.tv * sign
                    // Away from the room is against the line's normal; its face looks into the gap.
                    val away = -(du * line.nu + dv * line.nv)
                    val facesGap = (other.nu * line.tu + other.nv * line.tv) * (if (gapAhead) 1f else -1f)
                    if (away > HALF && facesGap > -HALF) return true
                }
            }
        }
        return false
    }

    /**
     * How far the end [t] of [line] carries to meet another wall, within [EXTEND_M]; `null` when
     * none. The other wall's extent counts the stretches of it hidden behind furniture, and where
     * the crossing is behind furniture the end carries as far as furniture stands out from a wall
     * ([STRIP_M]): a wardrobe in a corner hides both walls' ends.
     */
    private fun reachOf(line: WallLine, t: Float, lines: List<WallLine>, backward: Boolean): Float? {
        var best: Float? = null
        for (other in lines) {
            if (other === line || other.parallel(line)) continue
            // Where the two lines cross, along this one.
            val denom = line.tu * other.nu + line.tv * other.nv
            if (abs(denom) < EPSILON) continue
            val cross = (other.offset - line.offset * (line.nu * other.nu + line.nv * other.nv)) / denom
            val beyond = if (backward) t - cross else cross - t
            if (beyond < 0f) continue
            // The crossing has to be near the other wall's own extent, what furniture hides of it included.
            val along = other.tOf(line.pointU(cross), line.pointV(cross))
            val from = other.screened.minOfOrNull { it.start }?.let { min(it, other.from) } ?: other.from
            val to = other.screened.maxOfOrNull { it.endInclusive }?.let { max(it, other.to) } ?: other.to
            if (along < from - EXTEND_M || along > to + EXTEND_M) continue
            val hidden = other.screened.any { along >= it.start - ASIDE_M && along <= it.endInclusive + ASIDE_M }
            if (beyond > if (hidden) STRIP_M else EXTEND_M) continue
            val reach = if (backward) min(t, cross) else max(t, cross)
            if (best == null || abs(reach - t) < abs(best - t)) best = reach
        }
        return best
    }

    /** The normal facing [degrees] of the room's frame, exactly along an axis when it is square to the room. */
    fun normalAt(degrees: Float): Pair<Float, Float> {
        fun snapped(x: Float) = if (abs(x) < EPSILON) 0f else x
        val rad = degrees * PI.toFloat() / HALF_TURN
        return snapped(cos(rad)) to snapped(sin(rad))
    }

    fun degreesOf(x: Float, y: Float): Float {
        var a = atan2(y, x) * HALF_TURN / PI.toFloat()
        if (a < 0f) a += DEGREES
        if (a >= DEGREES) a -= DEGREES
        return a
    }

    fun angleDiff(a: Float, b: Float): Float {
        val d = abs(a - b) % DEGREES
        return min(d, DEGREES - d)
    }

    private const val HALF = 0.5f
    private const val HALF_TURN = 180f
    private const val EPSILON = 1e-6f
    private const val KEY_O_BITS = 40
    private const val KEY_T_BITS = 20
    private const val KEY_H = 1 shl 20
    private const val KEY_SHIFT = 1 shl 19
}

/** The indices below [n] in groups, any two [joined] ones in the same: groups and members in index order. */
internal fun linked(n: Int, joined: (Int, Int) -> Boolean): Collection<List<Int>> {
    val parent = IntArray(n) { it }
    fun root(i: Int): Int {
        var r = i
        while (parent[r] != r) r = parent[r]
        return r
    }
    for (a in 0 until n) for (b in a + 1 until n) if (joined(a, b)) parent[root(b)] = root(a)
    return (0 until n).groupBy { root(it) }.values
}

/** A growable list of ints, without boxing. */
internal class IntArrayList(capacity: Int = 16) {
    private var data = IntArray(capacity)
    var size = 0
        private set

    fun add(value: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = value
    }

    operator fun get(index: Int): Int = data[index]

    fun toArray(): IntArray = data.copyOf(size)
}
