package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.room.Floats
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/*
 * A space measured from its scan: a shelf, a niche, the cupboard under a sink, a car boot. What
 * someone needs to know to put something in it: how wide, how high and how deep it is inside,
 * what is in the way, and the biggest box that still slides in. Read off the scan's dense points
 * and their normals only. Pure Kotlin, off the main thread.
 *
 * Everything is in the space's own frame, the one its answer is written in ([SpaceAnswer]):
 * right-handed, Y up, metres, the origin at the back-left-bottom corner, +X to the right as seen
 * from the opening, +Z from the back towards the opening.
 */

/** A face of a space, named as seen from its opening. */
enum class SpaceFace(val key: String) {
    Front("front"),
    Back("back"),
    Left("left"),
    Right("right"),
    Bottom("bottom"),
    Top("top"),
}

/** A box in a space's frame: its lowest corner and its [width] (X), [height] (Y) and [depth] (Z), metres. */
data class SpaceBox(val x: Float, val y: Float, val z: Float, val width: Float, val height: Float, val depth: Float) {
    val volume: Float get() = width * height * depth
}

/**
 * A space as measured: its inside [width], [height] and [depth]; the faces no surface closes
 * ([open], the front always); what stands inside ([obstacles], the biggest first); and the biggest
 * box that rests on the bottom and slides in from the opening clear of all of it ([fits], `null`
 * when nothing of a useful size does, or when no bottom was seen for it to rest on).
 *
 * [originX], [originY], [originZ] and [yawDegrees] place the frame in the scan's world: the
 * back-left-bottom corner, and the turn about Y that brings world +Z onto the frame's +Z.
 * [resolution] is the grid the measure was read on, in metres: the scan's voxel, or the cell
 * its inside was sorted into when that is coarser. [share] is how much of the scan's surface
 * the space holds, on its faces and inside, from 0 to 1: the scan of one cupboard is mostly
 * that cupboard, a walk round a room is not ([SpaceFitter.isOneSpace]). [spread] is how thick the
 * scan's surfaces are, in metres: how far behind the back nearly all of its own points lie. What
 * stands nearer a face than that is not told from the face.
 */
class SpaceFit(
    val width: Float,
    val height: Float,
    val depth: Float,
    val open: Set<SpaceFace>,
    val obstacles: List<SpaceBox>,
    val fits: SpaceBox?,
    val originX: Float,
    val originY: Float,
    val originZ: Float,
    val yawDegrees: Float,
    val resolution: Float = SpaceFitter.DEFAULT_VOXEL_M,
    val share: Float = 1f,
    val spread: Float = 0f,
) {
    /** The world position of the frame's point ([x], [y], [z]). */
    fun world(x: Float, y: Float, z: Float): Vec3 {
        val yaw = Math.toRadians(yawDegrees.toDouble())
        val c = cos(yaw).toFloat()
        val s = sin(yaw).toFloat()
        return Vec3(originX + x * c + z * s, originY + y, originZ - x * s + z * c)
    }
}

/**
 * How a space was filmed, read off its capture's path ([SpaceFitter.viewOf]): where the phone
 * stood on average ([eye]), the space opening towards it; which way it looked on average
 * ([forward], a unit vector), what it aimed at being inside the space; and how far from where it
 * started it went across the ground, nine poses in ten within it ([strayM]), one space being
 * filmed from one spot. `null` for what is not known: a phone that looked all round aimed at
 * nothing.
 */
class SpaceView(val eye: Vec3, val forward: Vec3? = null, val strayM: Float? = null)

/** Measures a [SpaceFit] off a scan's dense points. */
object SpaceFitter {
    /** The dense cloud's own voxel ([DenseFusion]): a level-0 point stands for a square this wide. */
    const val DEFAULT_VOXEL_M = 0.02f

    /** The cell obstacles and the fitting box are worked out on. */
    const val CELL_M = 0.02f

    /** What a fitting box keeps from the walls and the top. From what stands inside it keeps a cell. */
    const val CLEARANCE_M = 0.01f

    /** Obstacles reported, the biggest; smaller ones still keep the fitting box away. */
    const val MAX_OBSTACLES = 8

    /**
     * The least of a scan's surface a space holds for the scan to be of that space
     * ([SpaceFit.share]). Hand-built cupboards hold 53 to 67 % of theirs, what frames them
     * included; three hand-held scans of rooms held 6, 9 and 27 % (2026-11-14).
     */
    const val ONE_SPACE_SHARE = 0.33f

    /** The widest and the highest a space filmed from one spot is: a wardrobe, not a wall of a room. */
    const val ONE_SPOT_SIDE_M = 2.6f

    /**
     * The least of a scan's surface a space holds when its capture is known to have stayed on
     * one spot ([SpaceView.strayM]). A cupboard among kitchen units, the wall over the worktop
     * and the floor before it in the scan too, holds 30 % of it ([RerunSyntheticCupboard]).
     */
    const val FILMED_SHARE = 0.15f

    /**
     * Whether [fit]'s scan is of that one space, not a walk round more than it: it is no wider
     * or higher than one spot films, its opening was found short of how far a space is looked
     * for, and it was filmed from one spot. [view] says so when it knows how far the phone went
     * ([SpaceStay.REACH_M], what the capture itself holds it to; three hand-held scans of rooms
     * went 1.5 to 1.7 m, 2026-11-14); without it, the space has to hold most of the scan. A room
     * walked round fails, and its figures would mean nothing.
     */
    fun isOneSpace(fit: SpaceFit, view: SpaceView? = null): Boolean {
        val sized = fit.width <= ONE_SPOT_SIDE_M && fit.height <= ONE_SPOT_SIDE_M && fit.depth < MAX_DEPTH_M - WALL_MARGIN_M
        val stray = view?.strayM ?: return sized && fit.share >= ONE_SPACE_SHARE
        return sized && stray <= SpaceStay.REACH_M && fit.share >= FILMED_SHARE
    }

    /** A surface smaller than this (about 12 cm × 12 cm) closes no face. */
    private const val MIN_WALL_M2 = 0.015f

    /** A normal within about 37° of a direction faces it. */
    private const val FACING = 0.8f

    /** A normal this far from the vertical belongs to a wall. */
    private const val WALL_MAX_NY = 0.35f

    /** Among the surfaces facing the opening, the back is the deepest worth this share of the largest. */
    private const val BACK_SHARE = 0.25f

    /** A face is closed by the nearest surface worth this share of the largest on its side. */
    private const val STRONG_SHARE = 0.35f

    /** Points this close to a face's plane lie on it. */
    private const val ON_PLANE_M = 0.015f

    /** Points this close to a face are that face's noise, not an obstacle: at least, on the cleanest scan. */
    private const val WALL_MARGIN_M = 0.03f

    /**
     * On a real one, a surface is a slab: a phone's depth leaves its points 3 cm off it (RMS,
     * three hand-held scans, 2026-11-14). A face's noise reaches as far in as the scan's own
     * surfaces are thick ([SpaceFit.spread]), up to this.
     */
    private const val MAX_WALL_MARGIN_M = 0.1f

    /** How far behind the back its own points are looked for, and the share of them [SpaceFit.spread] covers. */
    private const val SLAB_M = 0.1f
    private const val SPREAD_SHARE = 0.99f

    /** The back's middle is the middle of its points within this of it, looked for this many times over. */
    private const val SLAB_HALF_M = 0.05f
    private const val SLAB_PASSES = 3

    /** No face is looked for nearer the point aimed at than this. */
    private const val CENTRE_GAP_M = 0.03f

    /** The phone looked one way when its looks, averaged, still make this much of one. */
    private const val MIN_STEADY = 0.5f

    /** The share of a capture's poses [SpaceView.strayM] holds: a step aside and back is not a walk. */
    private const val STRAY_SHARE = 0.9f

    /**
     * The look meets the scan where [AIM_POINTS] points within [AIM_RAY_M] of it gather within
     * [AIM_GATHER_M] along it, further than [AIM_NEAR_M] from the phone. What was aimed at is
     * [AIM_BACK_M] short of there, and the back is looked for within [AIM_REACH_M] of it, across
     * and upright: under half the narrowest cupboard, so the wall round a wider one stays out.
     */
    private const val AIM_RAY_M = 0.05f
    private const val AIM_NEAR_M = 0.15f
    private const val AIM_POINTS = 6
    private const val AIM_GATHER_M = 0.06f
    private const val AIM_BACK_M = 0.1f
    private const val AIM_REACH_M = 0.25f

    /** How far in front of the back a space is looked for: past the arm's-length capture. */
    private const val MAX_DEPTH_M = 1.5f
    private const val MIN_SIDE_M = 0.05f
    private const val MAX_SIDE_M = 4f
    private const val MIN_POINTS = 200
    private const val MAX_CELLS = 4_000_000
    private const val BIN_M = 0.01f

    /** The share of a face's area its far end is read at, before [Histogram.edge] carries it on. */
    private const val REACH_SHARE = 0.97f

    /** The same for the two ends of what was seen of a face left open. */
    private const val EXTENT_SHARE = 0.98f
    private const val YAW_BINS = 90
    private const val YAW_SMOOTH = 2
    private const val YAW_REFINE_DEGREES = 5f
    private const val QUARTER_TURN = 90f

    /**
     * How [trace]'s capture was filmed ([SpaceView]), `null` with no pose: where the phone stood
     * on average, which way it looked when it looked one way more than all round, and how far
     * from its first pose nine in ten of the others are, across the ground.
     */
    fun viewOf(trace: ArDebugTrace): SpaceView? {
        val count = trace.poseCount
        if (count == 0) return null
        val first = trace.pose(0)
        val strays = FloatArray(count)
        var stood = Vec3.Zero
        var looked = Vec3.Zero
        for (i in 0 until count) {
            val pose = trace.pose(i)
            stood += pose.position
            looked += pose.forward
            strays[i] = hypot(pose.x - first.x, pose.z - first.z)
        }
        strays.sort()
        return SpaceView(
            eye = Vec3(stood.x / count, stood.y / count, stood.z / count),
            forward = if (looked.length() >= count * MIN_STEADY) looked.normalized() else null,
            strayM = strays[((count - 1) * STRAY_SHARE).toInt()],
        )
    }

    /**
     * The space [cloud] shows, `null` when it shows none: no normals, too few points, no wall to
     * square it on, or no surface behind what was aimed at with a bottom or a side to give it a
     * depth. [view] is how it was filmed: the opening faces where the phone stood, and the space
     * is the one it aimed at. Without it the opening is the side most surfaces face, and the space
     * is round the middle of what was seen of the back.
     */
    fun of(cloud: DenseCloud, voxelM: Float = DEFAULT_VOXEL_M, view: SpaceView? = null): SpaceFit? =
        walls(cloud, voxelM, view)?.let { measure(it, voxelM) }

    /**
     * The faces [cloud] closes so far, filmed as [view] says: its back, and each of the two sides,
     * the bottom and the top a surface stands on. Empty while it shows no back, or one wider or
     * higher than one spot films ([ONE_SPOT_SIDE_M]). A capture reads it as it goes, to say which
     * face is still to film ([SpaceFaceGuide]): unlike [of], a back alone is enough for it.
     */
    fun closed(cloud: DenseCloud, voxelM: Float = DEFAULT_VOXEL_M, view: SpaceView? = null): Set<SpaceFace> {
        val walls = walls(cloud, voxelM, view) ?: return emptySet()
        if (walls.across.size > ONE_SPOT_SIDE_M || walls.upright.size > ONE_SPOT_SIDE_M) return emptySet()
        return walls.closed
    }

    /** A cloud in a space's frame before its origin is known: [u] to the right, [v] up, [w] towards the opening. */
    private class Frame(cloud: DenseCloud, normals: FloatArray, val area: FloatArray, val yaw: Float) {
        val n = cloud.count
        private val c = cos(yaw)
        private val s = sin(yaw)
        private val p = cloud.positions
        val u = FloatArray(n) { p[it * 3] * c - p[it * 3 + 2] * s }
        val v = FloatArray(n) { p[it * 3 + 1] }
        val w = FloatArray(n) { p[it * 3] * s + p[it * 3 + 2] * c }
        val nu = FloatArray(n) { normals[it * 3] * c - normals[it * 3 + 2] * s }
        val nv = FloatArray(n) { normals[it * 3 + 1] }
        val nw = FloatArray(n) { normals[it * 3] * s + normals[it * 3 + 2] * c }

        /** The world point or direction [at], in the frame: ([Vec3.x] = u, [Vec3.y] = v, [Vec3.z] = w). */
        fun framed(at: Vec3) = Vec3(at.x * c - at.z * s, at.y, at.x * s + at.z * c)

        /** Where the points [keep] holds lie along an axis, [at] being each one's place on it; `null` with none. */
        inline fun along(at: FloatArray, keep: (Int) -> Boolean): Histogram? {
            var min = Float.MAX_VALUE
            var max = -Float.MAX_VALUE
            for (i in 0 until n) {
                if (!keep(i)) continue
                if (at[i] < min) min = at[i]
                if (at[i] > max) max = at[i]
            }
            if (min > max) return null
            val histogram = Histogram(min, max)
            for (i in 0 until n) if (keep(i)) histogram.add(at[i], area[i])
            return histogram
        }

        /**
         * The space's two faces along an axis, [normal] being how far each point's normal turns
         * along it: the nearest strong surface each way from [centre] among the points [beside]
         * holds, or with none where the back's own points ([back]) stop. `null` with neither.
         */
        inline fun span(
            at: FloatArray,
            normal: FloatArray,
            centre: Float,
            beside: (Int) -> Boolean,
            back: (Int) -> Boolean,
        ): Span? {
            val from = along(at) { normal[it] > FACING && at[it] < centre - CENTRE_GAP_M && beside(it) }
                ?.strong(STRONG_SHARE)?.maxByOrNull { it.at }?.at
            val to = along(at) { normal[it] < -FACING && at[it] > centre + CENTRE_GAP_M && beside(it) }
                ?.strong(STRONG_SHARE)?.minByOrNull { it.at }?.at
            return Span(
                at, normal,
                from = from ?: along(at, back)?.edge(EXTENT_SHARE, far = false) ?: return null,
                to = to ?: along(at, back)?.edge(EXTENT_SHARE, far = true) ?: return null,
                fromClosed = from != null,
                toClosed = to != null,
            )
        }

        /** How far towards the opening the points [on] a face go, before the back at [wBack]; `null` with none. */
        inline fun reach(wBack: Float, on: (Int) -> Boolean): Float? =
            along(w) { on(it) && inFront(w[it], wBack) }?.edge(REACH_SHARE, far = true)
    }

    /**
     * A space along one axis, [from] one face [to] the other, and whether a surface closes each;
     * [at] and [normal] are its points' places and normals along that axis ([Frame.span]).
     */
    private class Span(
        private val at: FloatArray,
        private val normal: FloatArray,
        val from: Float,
        val to: Float,
        val fromClosed: Boolean,
        val toClosed: Boolean,
    ) {
        val size: Float get() = to - from

        /** Whether point [i] lies between the two faces. */
        fun holds(i: Int) = between(at[i], from, to)

        /** Whether point [i] is of the surface that closes [from]: never, when none does. */
        fun onFrom(i: Int) = fromClosed && normal[i] > FACING && abs(at[i] - from) <= ON_PLANE_M

        /** Whether point [i] is of the surface that closes [to]: never, when none does. */
        fun onTo(i: Int) = toClosed && normal[i] < -FACING && abs(at[i] - to) <= ON_PLANE_M
    }

    /**
     * A space's back at [wBack], and its faces [across] (left to right) and [upright] (bottom to
     * top). [spread] is how thick the scan's surfaces are: how far behind the back nearly all
     * of its own points lie.
     */
    private class Walls(val frame: Frame, val wBack: Float, val spread: Float, val across: Span, val upright: Span) {
        val closed: Set<SpaceFace> = setOfNotNull(
            SpaceFace.Back,
            SpaceFace.Left.takeIf { across.fromClosed },
            SpaceFace.Right.takeIf { across.toClosed },
            SpaceFace.Bottom.takeIf { upright.fromClosed },
            SpaceFace.Top.takeIf { upright.toClosed },
        )
    }

    /** The back [cloud] shows and the faces round it, `null` with no back to speak of. */
    private fun walls(cloud: DenseCloud, voxelM: Float, view: SpaceView?): Walls? {
        val normals = cloud.normals ?: return null
        val n = cloud.count
        if (n < MIN_POINTS) return null
        // What each point stands for: a square of its voxel, wider at a coarser level.
        val area = FloatArray(n) {
            val side = voxelM * (1 shl cloud.levelOf(it))
            side * side
        }
        val squared = wallYaw(normals, area, n) ?: return null
        val frame = Frame(cloud, normals, area, opening(cloud.positions, normals, area, n, squared, view?.eye))
        val u = frame.u
        val v = frame.v
        val w = frame.w
        val nw = frame.nw

        // What was aimed at, when the phone looked one way: a point inside the space.
        val aim = view?.forward?.let { aimed(frame, view.eye, it) }
        // The back: of the surfaces facing the opening, the deepest that is a wall. Behind what
        // was aimed at when that is known: the wall a cupboard stands against carries on over
        // its worktop and beside it, and is not its back there.
        val backward = BooleanArray(n) {
            nw[it] > FACING && (
                aim == null ||
                    w[it] < aim.z && (u[it] - aim.x) * (u[it] - aim.x) + (v[it] - aim.y) * (v[it] - aim.y) <= AIM_REACH_M * AIM_REACH_M
                )
        }
        var wBack = frame.along(w) { backward[it] }?.strong(BACK_SHARE)?.minByOrNull { it.at }?.at ?: return null
        // The middle of that surface, not its deepest layer: a phone's depth makes a slab of a
        // wall, and its nearer half would stand in the space as a thing in the way.
        repeat(SLAB_PASSES) {
            val around = wBack
            wBack = frame.along(w) { backward[it] && abs(w[it] - around) <= SLAB_HALF_M }?.quantile(0.5f) ?: around
        }
        val onBack = BooleanArray(n) { nw[it] > FACING && abs(w[it] - wBack) <= ON_PLANE_M }
        // The space is round what was aimed at; that not known, round the middle of what was seen of the back.
        val uc = aim?.x ?: frame.along(u) { onBack[it] }?.quantile(0.5f) ?: return null
        val vc = aim?.y ?: frame.along(v) { onBack[it] }?.quantile(0.5f) ?: return null

        // The sides: the first wall each way from there, in front of the back.
        val across = frame.span(u, frame.nu, uc, beside = { inFront(w[it], wBack) }, back = { onBack[it] }) ?: return null
        // How far the sides come forward bounds where a bottom and a top are looked for.
        val sideReach = listOfNotNull(frame.reach(wBack, across::onFrom), frame.reach(wBack, across::onTo)).maxOrNull()
            ?: (wBack + MAX_DEPTH_M)
        val upright = frame.span(
            v, frame.nv, vc,
            beside = { across.holds(it) && between(w[it], wBack, sideReach) },
            back = { onBack[it] && across.holds(it) },
        ) ?: return null
        // How thick this scan's surfaces are, read where only the back's own points can be:
        // behind it, between the space's own faces. Before it, a thing standing against it is there too.
        val behind = FloatArray(n) { wBack - w[it] }
        val spread = frame.along(behind) { nw[it] > FACING && behind[it] in 0f..SLAB_M && across.holds(it) && upright.holds(it) }
            ?.quantile(SPREAD_SHARE) ?: 0f
        return Walls(frame, wBack, spread, across, upright)
    }

    /**
     * Where the look [forward] from [eye] first meets the scan, [AIM_BACK_M] short of it, in
     * [frame]: a point inside the space filmed, whether the look ends on its back, on its bottom
     * from above or on a thing standing in it. `null` when the look meets nothing.
     */
    private fun aimed(frame: Frame, eye: Vec3, forward: Vec3): Vec3? {
        val from = frame.framed(eye)
        val look = frame.framed(forward)
        // How far along the look each point within [AIM_RAY_M] of it lies.
        val near = Floats(AIM_POINTS * 2)
        for (i in 0 until frame.n) {
            val du = frame.u[i] - from.x
            val dv = frame.v[i] - from.y
            val dw = frame.w[i] - from.z
            val t = du * look.x + dv * look.y + dw * look.z
            if (t < AIM_NEAR_M || du * du + dv * dv + dw * dw - t * t > AIM_RAY_M * AIM_RAY_M) continue
            near += t
        }
        val along = near.toArray().also { it.sort() }
        // The first place enough of them gather: a stray point is no surface.
        val hit = (0..along.size - AIM_POINTS).firstOrNull { along[it + AIM_POINTS - 1] - along[it] <= AIM_GATHER_M } ?: return null
        val t = along[hit] - AIM_BACK_M
        return Vec3(from.x + look.x * t, from.y + look.y * t, from.z + look.z * t)
    }

    /** [walls] measured: how deep the space is, what stands in it and what fits, `null` with no depth to read. */
    private fun measure(walls: Walls, voxelM: Float): SpaceFit? {
        val frame = walls.frame
        val across = walls.across
        val upright = walls.upright
        val wBack = walls.wBack

        // The opening: where the first of the bottom and the sides stops, inside the space's own
        // height and width. An open door carries a side on, a floor carries a bottom on; the
        // other stops at the edge.
        val wFront = listOfNotNull(
            frame.reach(wBack) { upright.onFrom(it) && across.holds(it) },
            frame.reach(wBack) { across.onFrom(it) && upright.holds(it) },
            frame.reach(wBack) { across.onTo(it) && upright.holds(it) },
        ).minOrNull() ?: return null

        val width = across.size
        val height = upright.size
        val depth = wFront - wBack
        if (listOf(width, height, depth).any { it < MIN_SIDE_M || it > MAX_SIDE_M }) return null

        // What stands inside, on a grid of the space.
        var cell = CELL_M
        while (cells(width, cell).toLong() * cells(height, cell) * cells(depth, cell) > MAX_CELLS) cell *= 2f
        val grid = SpaceGrid(cells(width, cell), cells(height, cell), cells(depth, cell), cell)
        // A face's own points reach as far in as this scan's surfaces are thick: no obstacle.
        val margin = (walls.spread + CLEARANCE_M).coerceIn(WALL_MARGIN_M, MAX_WALL_MARGIN_M)
        var held = 0f
        var whole = 0f
        for (i in 0 until frame.n) {
            val x = frame.u[i] - across.from
            val y = frame.v[i] - upright.from
            val z = frame.w[i] - wBack
            whole += frame.area[i]
            // Held to the plane, not to the slab: the share [isOneSpace] was set on (a slab's
            // outer half counted too, a room filmed from one spot passed for a shelf).
            if (between(x, 0f, width) && between(y, 0f, height) && between(z, 0f, depth)) held += frame.area[i]
            // A face that is closed has its own points near it; an open one has none to mistake.
            val inside = x > margin && x < width - margin && y > margin && y < height - margin && z > margin && z < depth
            if (inside) grid.fill(x, y, z)
        }
        // What never leaves a closed face's own noise is that face, however much of it gathers:
        // as far again past the margin as its points spread.
        val obstacles = grid.obstacles(skin = margin + walls.spread, walls.closed)
        // The frame's origin, back in the scan's world.
        val c = cos(frame.yaw)
        val s = sin(frame.yaw)
        return SpaceFit(
            width = width,
            height = height,
            depth = depth,
            open = SpaceFace.entries.toSet() - walls.closed,
            obstacles = obstacles.sortedByDescending { it.volume }.take(MAX_OBSTACLES),
            // A box rests on a bottom that was seen: a height read off the back alone carries nothing.
            fits = if (upright.fromClosed) grid.biggestBox(width, height, depth, topOpen = !upright.toClosed) else null,
            originX = across.from * c + wBack * s,
            originY = upright.from,
            originZ = -across.from * s + wBack * c,
            yawDegrees = Math.toDegrees(frame.yaw.toDouble()).toFloat(),
            resolution = maxOf(voxelM, cell),
            share = if (whole > 0f) held / whole else 0f,
            spread = walls.spread,
        )
    }

    private fun cells(sizeM: Float, cell: Float): Int = ceil(sizeM / cell).toInt().coerceAtLeast(1)

    private fun inFront(w: Float, wBack: Float) = w >= wBack - ON_PLANE_M && w <= wBack + MAX_DEPTH_M

    private fun between(value: Float, from: Float, to: Float) = value >= from - ON_PLANE_M && value <= to + ON_PLANE_M

    /**
     * The turn about Y, in `[0, 90°)` as radians, that squares the walls with the axes: where most
     * of the walls' normals point, folded on a quarter turn. `null` with no wall to speak of.
     */
    private fun wallYaw(normals: FloatArray, area: FloatArray, n: Int): Float? {
        val bins = FloatArray(YAW_BINS)
        var walls = 0f
        for (i in 0 until n) {
            if (abs(normals[i * 3 + 1]) > WALL_MAX_NY) continue
            bins[folded(normals, i).toInt().coerceIn(0, YAW_BINS - 1)] += area[i]
            walls += area[i]
        }
        if (walls < MIN_WALL_M2) return null
        var best = 0
        var bestSum = -1f
        for (b in 0 until YAW_BINS) {
            var sum = 0f
            for (d in -YAW_SMOOTH..YAW_SMOOTH) sum += bins[(b + d + YAW_BINS) % YAW_BINS]
            if (sum > bestSum) {
                bestSum = sum
                best = b
            }
        }
        // The mean about that peak, to a fraction of a degree.
        val centre = best + 0.5f
        var offsets = 0f
        var weight = 0f
        for (i in 0 until n) {
            if (abs(normals[i * 3 + 1]) > WALL_MAX_NY) continue
            val d = ((folded(normals, i) - centre + QUARTER_TURN * 1.5f) % QUARTER_TURN) - QUARTER_TURN / 2f
            if (abs(d) <= YAW_REFINE_DEGREES) {
                offsets += d * area[i]
                weight += area[i]
            }
        }
        val degrees = ((centre + if (weight > 0f) offsets / weight else 0f) + QUARTER_TURN) % QUARTER_TURN
        return Math.toRadians(degrees.toDouble()).toFloat()
    }

    /** The direction of point [i]'s normal about Y, in degrees folded into `[0, 90)`. */
    private fun folded(normals: FloatArray, i: Int): Float {
        val degrees = Math.toDegrees(atan2(normals[i * 3], normals[i * 3 + 2]).toDouble()).toFloat()
        return ((degrees % QUARTER_TURN) + QUARTER_TURN) % QUARTER_TURN
    }

    /**
     * The turn about Y, in radians, of the side the space opens on, among the four [squared]
     * gives: the one facing [eye], or without it the one whose walls face it most, less those
     * that face away. A space shows its back and what frames its opening, never their other side.
     */
    private fun opening(p: FloatArray, normals: FloatArray, area: FloatArray, n: Int, squared: Float, eye: Vec3?): Float {
        val turns = FloatArray(QUARTERS) { squared + it * (Math.PI / 2).toFloat() }
        val scores = FloatArray(QUARTERS)
        if (eye != null) {
            var cx = 0f
            var cz = 0f
            var total = 0f
            for (i in 0 until n) {
                cx += p[i * 3] * area[i]
                cz += p[i * 3 + 2] * area[i]
                total += area[i]
            }
            for (k in 0 until QUARTERS) scores[k] = (eye.x - cx / total) * sin(turns[k]) + (eye.z - cz / total) * cos(turns[k])
        } else {
            val faced = FloatArray(QUARTERS)
            for (i in 0 until n) {
                if (abs(normals[i * 3 + 1]) > WALL_MAX_NY) continue
                for (k in 0 until QUARTERS) {
                    if (normals[i * 3] * sin(turns[k]) + normals[i * 3 + 2] * cos(turns[k]) > FACING) faced[k] += area[i]
                }
            }
            for (k in 0 until QUARTERS) scores[k] = faced[k] - faced[(k + 2) % QUARTERS]
        }
        return turns[scores.indices.maxByOrNull { scores[it] } ?: 0]
    }

    private const val QUARTERS = 4

    /** A surface found along an axis: where it is, and the area of the points on it. */
    private class Peak(val at: Float, val area: Float)

    /** The area of a scan's points along an axis, in bins of [BIN_M] from the [min] to the [max] of them. */
    private class Histogram(private val min: Float, private val max: Float) {
        private val sums = FloatArray(((max - min) / BIN_M).toInt() + 1)
        private val moments = FloatArray(sums.size)
        private var total = 0f

        fun add(at: Float, area: Float) {
            val bin = ((at - min) / BIN_M).toInt().coerceIn(0, sums.size - 1)
            sums[bin] += area
            moments[bin] += area * at
            total += area
        }

        /**
         * The surfaces worth a wall, and [share] of the largest. A surface is a place more area
         * gathers within [ON_PLANE_M] than just beside: a local maximum of the bins taken three
         * at a time, at the mean of what they hold.
         */
        fun strong(share: Float): List<Peak> {
            fun around(of: FloatArray, b: Int) = of.getOrElse(b - 1) { 0f } + of[b] + of.getOrElse(b + 1) { 0f }
            val found = ArrayList<Peak>()
            for (b in sums.indices) {
                val here = around(sums, b)
                if (here <= 0f) continue
                val before = if (b > 0) around(sums, b - 1) else 0f
                val after = if (b < sums.size - 1) around(sums, b + 1) else 0f
                if (here > before && here >= after) found += Peak(around(moments, b) / here, here)
            }
            val largest = found.maxOfOrNull { it.area } ?: return emptyList()
            return found.filter { it.area >= maxOf(MIN_WALL_M2, largest * share) }
        }

        /** The value under which [share] of the area lies, to a centimetre. */
        fun quantile(share: Float): Float {
            var running = 0f
            for (b in sums.indices) {
                running += sums[b]
                if (running >= total * share) return (min + (b + 0.5f) * BIN_M).coerceAtMost(max)
            }
            return max
        }

        /**
         * Where the points stop, at their [far] end or their near one: their [share] quantile,
         * carried on by as much as that quantile leaves out of a face seen evenly. The quantile
         * alone is deaf to a few stray points and stops short by its own share, 3 % of an 80 cm
         * niche's depth.
         */
        fun edge(share: Float, far: Boolean): Float {
            val low = quantile(1f - share)
            val high = quantile(share)
            val beyond = (high - low) * (1f - share) / (2f * share - 1f)
            return if (far) high + beyond else low - beyond
        }
    }
}

/**
 * The inside of a space as cells of [cell] metres, [nx] × [ny] × [nz] of them from the
 * back-left-bottom corner: which hold a scanned point.
 */
internal class SpaceGrid(private val nx: Int, private val ny: Int, private val nz: Int, private val cell: Float) {
    private val filled = BooleanArray(nx * ny * nz)

    private fun index(x: Int, y: Int, z: Int) = (z * ny + y) * nx + x

    fun fill(x: Float, y: Float, z: Float) {
        val ix = floor(x / cell).toInt()
        val iy = floor(y / cell).toInt()
        val iz = floor(z / cell).toInt()
        if (ix in 0 until nx && iy in 0 until ny && iz in 0 until nz) filled[index(ix, iy, iz)] = true
    }

    /**
     * What stands in the space: each group of touching cells of at least [MIN_OBSTACLE_CELLS], as
     * its box. Smaller groups are the depth's noise, and so is a group that nowhere stands further
     * than [skin] metres off the [closed] faces: they are emptied, and keep nothing away.
     */
    fun obstacles(skin: Float, closed: Set<SpaceFace>): List<SpaceBox> {
        val layers = floor((skin + SKIN_SLACK_M) / cell).toInt()
        fun off(face: SpaceFace) = if (face in closed) layers else 0
        val clearX = off(SpaceFace.Left) until nx - off(SpaceFace.Right)
        val clearY = off(SpaceFace.Bottom) until ny - off(SpaceFace.Top)
        val clearZ = off(SpaceFace.Back) until nz
        val seen = BooleanArray(filled.size)
        val found = ArrayList<SpaceBox>()
        val queue = IntArray(filled.size)
        for (start in filled.indices) {
            if (!filled[start] || seen[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            val low = intArrayOf(nx, ny, nz)
            val high = intArrayOf(-1, -1, -1)
            var stands = false
            while (head < tail) {
                val at = queue[head++]
                val x = at % nx
                val y = at / nx % ny
                val z = at / (nx * ny)
                if (x in clearX && y in clearY && z in clearZ) stands = true
                val here = intArrayOf(x, y, z)
                for (a in 0 until AXES) {
                    if (here[a] < low[a]) low[a] = here[a]
                    if (here[a] > high[a]) high[a] = here[a]
                }
                for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
                    val tx = x + dx
                    val ty = y + dy
                    val tz = z + dz
                    if (tx !in 0 until nx || ty !in 0 until ny || tz !in 0 until nz) continue
                    val next = index(tx, ty, tz)
                    if (filled[next] && !seen[next]) {
                        seen[next] = true
                        queue[tail++] = next
                    }
                }
            }
            if (tail < MIN_OBSTACLE_CELLS || !stands) {
                for (i in 0 until tail) filled[queue[i]] = false
            } else {
                found += SpaceBox(
                    x = low[0] * cell,
                    y = low[1] * cell,
                    z = low[2] * cell,
                    width = (high[0] - low[0] + 1) * cell,
                    height = (high[1] - low[1] + 1) * cell,
                    depth = (high[2] - low[2] + 1) * cell,
                )
            }
        }
        return found
    }

    /**
     * The biggest box, by volume, that rests on the bottom of a space [width] × [height] × [depth]
     * and slides in from the opening: nothing over it, beside it within a cell, or in its way to
     * the front; [SpaceFitter.CLEARANCE_M] from the walls and, unless [topOpen], the top. `null`
     * when no box of [MIN_BOX_M] a side does. Call after [obstacles], which clears the noise.
     */
    fun biggestBox(width: Float, height: Float, depth: Float, topOpen: Boolean): SpaceBox? {
        // How high each column is free from the bottom, in cells.
        val clear = IntArray(nx * nz) { ny }
        for (z in 0 until nz) for (y in 0 until ny) for (x in 0 until nx) {
            if (filled[index(x, y, z)] && y < clear[z * nx + x]) clear[z * nx + x] = y
        }
        // …keeping a cell away from whatever stands beside…
        val apart = IntArray(nx * nz) { at ->
            val x = at % nx
            val z = at / nx
            var least = clear[at]
            for (dz in -1..1) for (dx in -1..1) {
                val tx = x + dx
                val tz = z + dz
                if (tx in 0 until nx && tz in 0 until nz) least = minOf(least, clear[tz * nx + tx])
            }
            least
        }
        // …and on the way in from the opening, the last row.
        for (z in nz - 2 downTo 0) for (x in 0 until nx) {
            apart[z * nx + x] = minOf(apart[z * nx + x], apart[(z + 1) * nx + x])
        }
        var best: SpaceBox? = null
        val heights = IntArray(nx)
        val stack = IntArray(nx + 1)
        for (cellsHigh in apart.toSet().sortedDescending()) {
            if (cellsHigh <= 0) continue
            val high = minOf(cellsHigh * cell, height - if (topOpen) 0f else SpaceFitter.CLEARANCE_M)
            heights.fill(0)
            // The largest rectangle of columns free that high: a histogram per row, back to front.
            for (z in 0 until nz) {
                for (x in 0 until nx) heights[x] = if (apart[z * nx + x] >= cellsHigh) heights[x] + 1 else 0
                var top = 0
                for (x in 0..nx) {
                    val h = if (x < nx) heights[x] else 0
                    while (top > 0 && heights[stack[top - 1]] >= h) {
                        val column = stack[--top]
                        val rows = heights[column]
                        val from = if (top == 0) 0 else stack[top - 1] + 1
                        val box = boxOf(from, x, z - rows + 1, z + 1, high, width, depth)
                        if (box != null && box.volume > (best?.volume ?: 0f)) best = box
                    }
                    if (x < nx) stack[top++] = x
                }
            }
        }
        return best
    }

    /** The box over columns `[x0, x1)` and rows `[z0, z1)`, [high] metres, clear of the walls; `null` when too small. */
    private fun boxOf(x0: Int, x1: Int, z0: Int, z1: Int, high: Float, width: Float, depth: Float): SpaceBox? {
        val left = maxOf(x0 * cell, SpaceFitter.CLEARANCE_M)
        val right = minOf(x1 * cell, width - SpaceFitter.CLEARANCE_M)
        val back = maxOf(z0 * cell, SpaceFitter.CLEARANCE_M)
        val front = minOf(z1 * cell, depth)
        if (right - left < MIN_BOX_M || front - back < MIN_BOX_M || high < MIN_BOX_M) return null
        return SpaceBox(left, 0f, back, right - left, high, front - back)
    }

    private companion object {
        const val AXES = 3
        const val MIN_OBSTACLE_CELLS = 6

        /** A skin that ends on a cell's edge takes that cell, whatever the rounding. */
        const val SKIN_SLACK_M = 1e-4f

        /** A box under 5 cm a side holds nothing worth fitting. */
        const val MIN_BOX_M = 0.05f
    }
}
