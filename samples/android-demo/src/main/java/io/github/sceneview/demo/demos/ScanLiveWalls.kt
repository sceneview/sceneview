package io.github.sceneview.demo.demos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.demos.internal.ArDebugFrame
import io.github.sceneview.demo.demos.internal.ArDebugTrace
import io.github.sceneview.demo.demos.internal.DebugPose
import io.github.sceneview.demo.demos.internal.GuideSpeech
import io.github.sceneview.demo.demos.internal.LiveWallMotion
import io.github.sceneview.demo.demos.internal.LiveWallSnapshot
import io.github.sceneview.demo.demos.internal.LiveWallSource
import io.github.sceneview.demo.demos.internal.PlaneWallSource
import io.github.sceneview.demo.demos.internal.ScanGuidance
import io.github.sceneview.demo.demos.internal.ScanGuide
import io.github.sceneview.demo.demos.internal.ScanGuideHint
import io.github.sceneview.demo.demos.internal.ScanTarget
import io.github.sceneview.demo.demos.internal.WallExtent
import io.github.sceneview.demo.demos.internal.lostBetween
import io.github.sceneview.demo.demos.internal.openFloorEdges
import io.github.sceneview.demo.demos.internal.update
import kotlin.math.max

/**
 * The walls 3D Scan recognises while it scans a room (#4540 live walls), fed frame by frame from
 * the live view's `observe` after [ScanCoverageState]: the [source]'s walls, eased by [motion], the
 * floor edges no wall stands on yet, and what the HUD reads off them — [wallCount], the
 * [completion] gauge, [done], and the [guidance] to the next gap, or to the part Fix now is
 * filling in ([fixTarget]): its [hint], its arrow ([headingDegrees], [arrowShown]), its tick
 * ([alignedTicks]) and its floor ribbon. Compose state changes only when its value does; the rest
 * is read once a frame. [clock] is in milliseconds.
 */
internal class ScanWallsState(
    private val source: LiveWallSource = PlaneWallSource(),
    private val clock: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    val motion = LiveWallMotion()

    /** The walls as drawn: the [source]'s, each cut back to the points seen on it ([WallExtent.clip]). */
    var snapshot: LiveWallSnapshot = LiveWallSnapshot.Empty
        private set

    /** The [source]'s walls as it found them, before [WallExtent.clip]: what the room's edges and gauge read. */
    private var found: LiveWallSnapshot = LiveWallSnapshot.Empty
    private var clippedFor: Any? = null
    private var clippedPoints = -1

    /** What the cut reads of the depth map ([depthOf]), and the snapshot it was read from. */
    private var read: FloatArray? = null
    private var readFor: ReplayDenseLayer? = null

    /** The floor edges seen with no wall on them: where the room still opens onto the unscanned. */
    var openEdges: List<FloatArray> = emptyList()
        private set

    /** The gap the cue points at, `null` without one. */
    var cueEdge: FloatArray? = null
        private set

    var wallCount by mutableIntStateOf(0)
        private set

    /** The room's scan done so far, `0..1` ([ScanGuide.completion]); it only grows. */
    var completion by mutableFloatStateOf(0f)
        private set

    /** The walls close the room, or the gauge is full: the HUD invites Finish. */
    var done by mutableStateOf(false)
        private set

    /** Where the scan goes next, frame by frame: the target, the heading to it, the ribbon. */
    val guidance = ScanGuidance()

    /** The part Fix now is filling in, `[x, z]` on the floor: the guide leads there instead of the next gap. */
    var fixTarget: FloatArray? = null

    /** Whether the guide shows at all: not while the view has left the phone (the review's flight, the save). */
    var guiding = true

    /** Whether the ribbon's chevrons flow towards the target: not under reduced motion. */
    var ribbonFlows = true

    /** What the coaching line says of the guide ([io.github.sceneview.demo.demos.internal.ScanCopy.guideHint]), `null` without a target. */
    var hint by mutableStateOf<ScanGuideHint?>(null)
        private set

    /** The arrow's heading to the target, degrees clockwise from where the phone faces. */
    var headingDegrees by mutableFloatStateOf(0f)
        private set

    /**
     * What a screen reader says of the guide ([GuideSpeech]): [hint], its distance said at most
     * every 3 s. The coaching line is a polite live region on it.
     */
    var spokenHint by mutableStateOf<ScanGuideHint?>(null)
        private set
    private val speech = GuideSpeech()

    /** The arrow shows while there is a target not reached that the phone is not lined up with. */
    var arrowShown by mutableStateOf(false)
        private set

    /** How many times the phone has lined up with its target ([io.github.sceneview.demo.demos.internal.AlignTick]): each one is a tick. */
    var alignedTicks by mutableIntStateOf(0)
        private set

    /**
     * The phone faces a wall the scan has seen only part of ([WallExtent.facingUnfinished]): the
     * HUD asks to move along it, which is how a wall gets finished.
     */
    var facingUnfinished by mutableStateOf(false)
        private set

    private var extentFor: List<Pair<Float, Float>>? = null
    private var gridVersion = -1

    /** The trace time of the last frame observed, seconds; `NaN` before the first. */
    private var observedAt = Float.NaN

    /**
     * [frame], the trace's latest, after [coverage] observed it. The recorder writes nothing while
     * ARCore has lost tracking: [record], the trace being recorded ([ScanCoverageState.recorded]),
     * has no camera pose for that long, and the first frame after the gap is not tracked
     * ([lostBetween]); the walls skip it. How long since the last frame observed says nothing.
     * [dense], the depth map's live snapshot, cuts the walls back with the frame's feature points
     * ([depthOf]).
     */
    @Suppress("LongParameterList") // the frame, its coverage, the phone, and the two point sources
    fun observe(
        frame: ArDebugFrame,
        coverage: ScanCoverageState,
        pose: DebugPose?,
        record: ArDebugTrace? = coverage.recorded,
        dense: ReplayDenseLayer? = null,
    ) {
        val tracking = record?.lostBetween(observedAt, frame.time) != true
        observedAt = frame.time
        val next = source.update(frame, tracking)
        val wallsChanged = next !== found
        found = next
        // Cut back to the points seen on each wall: again when the walls or the points change.
        val points = frame.mapPointCount
        if (dense !== readFor) {
            readFor = dense
            read = dense?.let(::depthOf)
        }
        val depth = read
        if (wallsChanged || depth !== clippedFor || points != clippedPoints) {
            clippedFor = depth
            clippedPoints = points
            val clouds = listOfNotNull(frame.mapPoints, depth)
            val walls = WallExtent.clip(next.walls, clouds, next.floorY, next.height)
            val drawn = if (walls === next.walls) next else next.copy(walls = walls)
            if (drawn.walls != snapshot.walls || drawn.floorY != snapshot.floorY || drawn.height != snapshot.height ||
                drawn.ceilingSeen != snapshot.ceilingSeen
            ) {
                snapshot = drawn
            }
        }
        val facing = WallExtent.facingUnfinished(pose, next.walls, snapshot.walls) != null
        if (facing != facingUnfinished) facingUnfinished = facing
        if (wallsChanged || coverage.extent !== extentFor || coverage.grid.version != gridVersion) {
            extentFor = coverage.extent
            gridVersion = coverage.grid.version
            openEdges = openFloorEdges(coverage.extent, next.walls)
            val closed = ScanGuide.closed(next.walls.size, openEdges)
            val share = coverage.grid.coveredShareOf(coverage.extent)
            completion = max(completion, ScanGuide.completion(next.walls.size, share, closed))
            if (next.walls.size != wallCount) wallCount = next.walls.size
            val finished = closed || completion >= 1f
            if (finished != done) done = finished
        }
        val cue = if (done) null else ScanGuide.cue(pose, openEdges, cueEdge)
        cueEdge = cue?.edge
        val fix = fixTarget
        val target = when {
            !guiding -> null
            fix != null -> ScanTarget(fix[0], fix[1], fix = true)
            cue != null -> ScanTarget(cue.x, cue.z)
            else -> null
        }
        if (guidance.update(pose, target, clock()) != null) alignedTicks++
        val nextHint = guidance.hint
        if (nextHint != hint) hint = nextHint
        val spoken = speech.update(nextHint, clock())
        if (spoken != spokenHint) spokenHint = spoken
        val arrow = guidance.arrow
        if (arrow != arrowShown) arrowShown = arrow
        guidance.heading?.let { if (it.degrees != headingDegrees) headingDegrees = it.degrees }
    }

    fun reset() {
        source.reset()
        motion.reset()
        snapshot = LiveWallSnapshot.Empty
        found = LiveWallSnapshot.Empty
        clippedFor = null
        clippedPoints = -1
        read = null
        readFor = null
        facingUnfinished = false
        openEdges = emptyList()
        cueEdge = null
        extentFor = null
        gridVersion = -1
        observedAt = Float.NaN
        wallCount = 0
        completion = 0f
        done = false
        guidance.clear()
        hint = null
        spokenHint = speech.update(null, clock())
        arrowShown = false
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L

        /**
         * What the cut reads of [layer], the depth map's live snapshot: the map's even stride
         * ([ReplayDenseLayer.whole]), thinned evenly to one read of the cut ([WallExtent.MAX_READ]),
         * so a wall's far end is cut where the map saw it and the cut costs no more than the cloud
         * drawn did. Not the cloud drawn: it merges the far surfels into coarse cells
         * ([io.github.sceneview.demo.demos.internal.DenseFusion.liveCloud]), dense by the eye and
         * sparse away from it, so a far wall lost the end the map had seen, and moved each time
         * the eye did. Once a snapshot, on the main thread.
         */
        fun depthOf(layer: ReplayDenseLayer): FloatArray {
            val whole = layer.whole
            val n = whole.size / 3
            val stride = (n + WallExtent.MAX_READ - 1) / WallExtent.MAX_READ
            if (stride <= 1) return whole
            val read = FloatArray((n + stride - 1) / stride * 3)
            for (k in 0 until read.size / 3) whole.copyInto(read, k * 3, k * stride * 3, k * stride * 3 + 3)
            return read
        }
    }
}
