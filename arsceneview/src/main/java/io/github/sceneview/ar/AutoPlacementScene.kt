package io.github.sceneview.ar

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Engine
import com.google.ar.core.*
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.AssetLoadState
import io.github.sceneview.ModelScope
import io.github.sceneview.SurfaceType
import dev.romainguy.kotlin.math.Ray
import dev.romainguy.kotlin.math.dot
import io.github.sceneview.ar.arcore.distanceTo
import io.github.sceneview.ar.arcore.getProjectionTransform
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.viewTransform
import io.github.sceneview.ar.arcore.yDirection
import io.github.sceneview.capture.rememberSceneRecorder
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.NodeEditingFeedbackState
import io.github.sceneview.gesture.NodeEditingOverlay
import io.github.sceneview.gesture.NodeScaleEdit
import io.github.sceneview.haptic.ARHapticEvent
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.toQuaternion
import io.github.sceneview.material.setColor
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.ar.camera.ARCameraStream
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.node.dragHits
import io.github.sceneview.ar.node.hasDepthAbove
import io.github.sceneview.ar.node.sharesSurfaceWith
import io.github.sceneview.ar.scene.PlaneSurfaceMerger
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberDisplayedAsset
import io.github.sceneview.rememberModelForNode
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.utils.SurfaceMirrorer
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.rememberOnGestureListener
import java.io.File

/** Supported automatic-placement alignment. Surface accepts tables, never ceilings. */
enum class PlacementSurface { SURFACE, WALL }

internal enum class EstimateTarget { SURFACE, FLOOR }

private const val NO_PLANE_MESSAGE = "This placement has no ARCore plane. Read planeOrNull instead."

/**
 * A placement and the ARCore identity of what it stands on. For a floor, a table or a wall
 * ARCore has grown a plane on, that is the [plane]. A plain painted wall often has no plane at
 * all (#4070): the placement then rides a depth hit or the tracked floor it was inferred from,
 * and [planeOrNull] is `null`. An estimated placement uses a world anchor. Its [anchor]
 * changes on resolution, drag, [AutoPlacementState.recenter] and when ARCore loses it right after
 * the placement. Read it at the point of use: the content of an `AnchorNode` of your own then moves
 * to the new anchor.
 *
 * The drag of an `AnchorNode` of your own leaves [anchor] as it was, detached, so that nothing is built
 * again under `key(result.anchor)`. The node has the new one, to host or to save: read its `anchor`, or
 * pass `onAnchorChanged`.
 */
class AutoPlacementResult internal constructor(
    anchor: Anchor,
    trackable: Trackable?,
    pose: Pose,
    kind: WallHitKind?,
) {
    internal constructor(anchor: Anchor, plane: Plane, pose: Pose) :
        this(anchor, plane, pose, plane.wallKindOrNull())

    private var currentAnchor by mutableStateOf(anchor)

    var anchor: Anchor
        get() = currentAnchor
        internal set(value) {
            currentAnchor = value
            isAnchorReleased = false
        }

    private var isAnchorReleased = false
    private val resolutionRetry = AnchorRetryPolicy()
    private val lostAnchor = LostAnchorWatch()

    /** Where the anchor stood the last time it tracked. A lost anchor's own pose can be stale. */
    private var trackedPose = pose
    private var lastRefinementFrame: Long? = null
    private var refinementMillis = 0L
    private var nextPlaneProbeAt = 0L
    internal var estimateTarget: EstimateTarget? = null
    internal val unresolved get() = estimateTarget != null
    internal var pendingPoint: InstantPlacementPoint? = null
    internal var instantPlacement: InstantPlacement? by mutableStateOf(null)
    internal var anchorNode: AutomaticAnchorNode? = null

    /** The app's own node, once dragged: the object is then on the anchor of that node. */
    internal var ownNode: AnchorNode? = null
    internal val objectAnchor: Anchor get() = ownNode?.anchor ?: anchor

    /** While a finger holds the app's own node, the object has no anchor, and is not lost. */
    internal val anchorTrackingState: TrackingState
        get() {
            val node = ownNode ?: return anchor.trackingState
            return if (node.isMoving) TrackingState.TRACKING else node.trackingState
        }

    internal fun releaseAnchor() {
        if (isAnchorReleased) return
        isAnchorReleased = true
        pendingPoint = null
        try {
            instantPlacement?.refinement?.close()
        } finally {
            anchor.detach()
        }
    }
    var pose: Pose = pose
        internal set

    /** A world anchor has no supporting trackable, even while a point estimates its depth. */
    internal var trackable: Trackable? = trackable

    /** How the wall holds, `null` for a floor or table placement. */
    internal var kind: WallHitKind? = kind

    internal val isWall: Boolean get() = kind != null

    /** Called only after anchor creation has validated tracking and rejected subsumed planes. */
    internal fun updateSupport(state: AutoPlacementState) {
        val plane = planeOrNull
        state.onSupport(
            pose.ty(),
            !isWall && plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING && plane.isPoseInPolygon(pose),
        )
    }

    internal fun replaceAnchor(next: AutoPlacementResult, state: AutoPlacementState) {
        anchor = next.anchor
        ownNode = null
        onNewAnchor(next, state)
    }

    internal fun followOwnNode(node: AnchorNode, hasMoved: Boolean, plane: Plane?, state: AutoPlacementState) {
        val next = AutoPlacementResult(
            anchor = node.anchor,
            trackable = if (hasMoved) plane else trackable,
            pose = node.pose,
            kind = if (hasMoved && plane != null) plane.wallKindOrNull() else kind,
        )
        if (next.trackable == null) next.estimateTarget = estimateTarget
        onNewAnchor(next, state)
    }

    /** Returns `false` when the node leaves without an anchor, or after this placement. */
    internal fun keepAnchorOfOwnNode(): Boolean {
        val node = ownNode ?: return false
        ownNode = null
        if (isAnchorReleased || node.trackingState == TrackingState.STOPPED) return false
        anchor = node.anchor
        return true
    }

    private fun onNewAnchor(next: AutoPlacementResult, state: AutoPlacementState) {
        trackable = next.trackable
        kind = next.kind
        pose = next.pose
        estimateTarget = next.estimateTarget
        pendingPoint = next.pendingPoint
        trackedPose = next.trackedPose
        lostAnchor.onNewAnchor()
        resolutionRetry.reset()
        lastRefinementFrame = null
        refinementMillis = 0L
        nextPlaneProbeAt = 0L
        instantPlacement = next.instantPlacement
        updateSupport(state)
        state.onPlacementAnchor(next.source, settled = !unresolved)
    }

    internal fun relocateTo(next: AutoPlacementResult, state: AutoPlacementState) {
        val node = anchorNode
        if (node != null) {
            node.recenter(next)
        } else {
            releaseAnchor()
            replaceAnchor(next, state)
        }
    }

    /** Keep time already spent searching, but never charge the gap across a pause. */
    internal fun pauseRefinement() {
        lastRefinementFrame = null
    }

    /** The camera stopped tracking or the session paused. */
    internal fun onCameraLost() {
        pauseRefinement()
        lostAnchor.onCameraLost()
    }

    /**
     * Puts the object back where it stood when its anchor died right after the placement, see
     * [LostAnchorWatch]. Returns `true` while it is too early to call the anchor lost.
     *
     * Without an [anchorNode], the app draws with a node of its own, which shares this anchor and
     * detaches it to move: a drag of an `AnchorNode` begins that way. ARCore then reports the
     * anchor stopped, as if it had lost it, but a new one would take the object from the finger.
     */
    internal fun replaceLostAnchor(session: Session, state: AutoPlacementState, now: Long): Boolean {
        if (isAnchorReleased) return false
        val anchorState = anchorTrackingState
        if (anchorNode == null && anchorState == TrackingState.STOPPED) return false
        if (anchorState == TrackingState.TRACKING) trackedPose = objectAnchor.pose
        val verdict = lostAnchor.check(now, anchorState)
        if (verdict != LostAnchorWatch.Verdict.REPLACE) return verdict == LostAnchorWatch.Verdict.WAIT
        val support = generateSequence(trackable) { (it as? Plane)?.subsumedBy }.lastOrNull()
        val stoppedPlane = (support as? Plane)?.takeIf { it.trackingState == TrackingState.STOPPED }
        val candidate = if (stoppedPlane != null) {
            // An inferred wall can be anchored to the floor. Never project it onto that floor.
            if (planeOrNull != null) replacementPlane(session, stoppedPlane.type) else null
        } else {
            AutoPlacementCandidate(support, trackedPose, kind, offPolygonFloor = kind == null)
        }
        val next = candidate?.createAnchor(session)
        if (next == null) {
            if (lostAnchor.onReplaceFailed(now)) {
                Log.i("SceneView", "Placement anchor lost ($anchorState), its surface is ${support?.trackingState}")
            }
            return false
        }
        val recovery = if (stoppedPlane == null) "replaced at tracked pose" else "projected onto a new plane"
        Log.i("SceneView", "Placement anchor lost ($anchorState), $recovery")
        // Same spot, so an estimate goes on refining where it was.
        next.estimateTarget = estimateTarget
        next.pendingPoint = pendingPoint
        val refined = refinementMillis
        val node = anchorNode
        if (node != null) node.reanchor(next) else relocateTo(next, state)
        refinementMillis = refined
        lostAnchor.onReplaced()
        return false
    }

    /** Prefer the closest reading of the same surface, measured at the object. */
    private fun replacementPlane(session: Session, type: Plane.Type): AutoPlacementCandidate? {
        var best: AutoPlacementCandidate? = null
        var distance = PlaneSurfaceMerger.MERGE_HEIGHT_M
        for (plane in session.getAllTrackables(Plane::class.java)) {
            if (plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null) continue
            if (plane.type != type) continue
            val center = plane.centerPose
            val offset = center.distanceTo(trackedPose)
            if (!offset.isFinite() || abs(offset) > distance) continue
            if (type == Plane.Type.VERTICAL &&
                dot(center.yDirection, trackedPose.yDirection) < PlaneSurfaceMerger.MIN_NORMAL_DOT
            ) continue
            val delta = center.getTransformedAxis(1, -offset)
            val point = trackedPose.translation
            for (i in point.indices) point[i] += delta[i]
            val projected = Pose(point, trackedPose.rotationQuaternion)
            if (!plane.isPoseInPolygon(projected)) continue
            best = AutoPlacementCandidate(plane, projected)
            distance = abs(offset)
        }
        return best
    }

    /** Resolve once, even without an AutoPlacementModel. A failed allocation keeps the estimate. */
    internal fun resolveEstimate(
        session: Session,
        state: AutoPlacementState,
        now: Long,
        planeUnder: (Pose) -> AutoPlacementCandidate?,
    ) {
        if (!unresolved || isAnchorReleased) return
        if (state.isAdjusting || anchorNode?.interruptedMove == true ||
            anchorTrackingState != TrackingState.TRACKING
        ) return pauseRefinement()
        lastRefinementFrame?.let { previous ->
            // Frames can also stop arriving without a session pause callback.
            val delta = now - previous
            if (delta in 1..PlacementFeel.MAX_REFINEMENT_FRAME_GAP_MS) refinementMillis += delta
        }
        lastRefinementFrame = now
        val deadline = refinementMillis >= PlacementFeel.ESTIMATE_SETTLE_TIMEOUT_MS
        if (!deadline && !resolutionRetry.isDue(now)) return
        val refined = pendingPoint?.takeIf { it.trackingState == TrackingState.TRACKING && isSettledOn(it) }
        if (!deadline && refined == null && now < nextPlaneProbeAt) return
        val held = objectAnchor.pose
        var next = refined?.let {
            AutoPlacementCandidate(null, Pose(it.pose.translation, held.rotationQuaternion), null).createAnchor(session)
        }
        // Give the last frame a fresh probe even during backoff or if the point's anchor failed.
        if (refined == null || (deadline && next == null)) {
            nextPlaneProbeAt = now + PlacementFeel.ESTIMATE_PROBE_INTERVAL_MS
            val plane = planeUnder(held)
            if (plane == null && !deadline) return
            next = plane?.createAnchor(session)
        }
        if (next != null) {
            next.instantPlacement = InstantPlacement.resolved(next.anchor, held)
            relocateTo(next, state)
        } else if (deadline) {
            pendingPoint = null
            estimateTarget = null
            state.onPlacementAnchor(PlacementSource.ESTIMATED, settled = true)
        } else {
            resolutionRetry.failed(now)
        }
    }

    /**
     * The ARCore plane the object stands on.
     *
     * @throws IllegalStateException when [planeOrNull] is `null`.
     */
    val plane: Plane get() = planeOrNull ?: error(NO_PLANE_MESSAGE)

    /**
     * The ARCore plane the object stands on, or `null` for a wall found through the depth API
     * or inferred from the floor↔wall seam (#4070), or for an estimated placement.
     */
    val planeOrNull: Plane? get() = planeOf(trackable, kind)
}

/** A validated, oriented surface candidate. Creating its anchor can still fail. */
class AutoPlacementCandidate internal constructor(
    internal val trackable: Trackable?,
    val pose: Pose,
    internal val kind: WallHitKind?,
    /**
     * A floor drag that left every tracked polygon: the object slides on the horizontal plane at
     * its own height (model-viewer's WebXR drag, ARMV's `floorUnder`), anchored to the floor plane
     * it stood on. This exception applies only to moves after placement.
     */
    internal val offPolygonFloor: Boolean = false,
    /** A measured floor can support a centre-ray move even outside the tracked polygon. */
    private val estimateTarget: EstimateTarget? = null,
) {
    internal constructor(plane: Plane, pose: Pose) : this(plane, pose, plane.wallKindOrNull())

    /**
     * The ARCore plane the candidate lies on.
     *
     * @throws IllegalStateException when [planeOrNull] is `null`.
     */
    val plane: Plane get() = planeOrNull ?: error(NO_PLANE_MESSAGE)

    /** The ARCore plane the candidate lies on, `null` for a wall without one or an estimated floor. */
    val planeOrNull: Plane? get() = planeOf(trackable, kind)

    fun createAnchor(): AutoPlacementResult? = createAnchor(null)

    internal fun createAnchor(session: Session?): AutoPlacementResult? =
        arSessionGuarded("AutoPlacement create anchor", null) {
            runCatching { anchorCandidate(session) }.getOrElse {
                if (isStaleArSessionError(it)) throw it
                null
            }
        }

    private fun anchorCandidate(session: Session?): AutoPlacementResult? {
        if (!accepts(pose)) return null
        // A point supplies depth only. Its tracking can pause as soon as the user pans away.
        val point = trackable as? InstantPlacementPoint
        val support = if (point == null) trackable else null
        val anchor = support?.createAnchor(pose) ?: session?.createAnchor(pose) ?: return null
        var keepAnchor = false
        try {
            if (anchor.trackingState != TrackingState.TRACKING) return null
            val result = AutoPlacementResult(anchor, support, pose, kind)
            result.pendingPoint = point?.takeUnless { isSettledOn(it) }
            result.estimateTarget = if (result.pendingPoint != null) EstimateTarget.SURFACE else estimateTarget
            keepAnchor = true
            return result
        } finally {
            if (!keepAnchor) anchor.detach()
        }
    }

    /**
     * A tracked floor needs a live, unsubsumed plane even when [offPolygonFloor] waives the
     * polygon check. Wall planes allow [UsableSurfacePolicy.WALL_POLYGON_TOLERANCE_M] beyond
     * the edge. An estimated floor or inferred wall has no polygon.
     */
    internal fun accepts(target: Pose): Boolean {
        if (trackable == null) return true
        if (trackable.trackingState != TrackingState.TRACKING) return false
        val plane = trackable as? Plane
        return when (kind) {
            null -> trackable is InstantPlacementPoint ||
                plane != null && plane.subsumedBy == null && (offPolygonFloor || plane.isPoseInPolygon(target))
            WallHitKind.PLANE, WallHitKind.EXTENDED_PLANE -> plane != null && plane.subsumedBy == null &&
                (plane.isPoseInPolygon(target) ||
                    plane.outsidePolygonDistance(target) <= UsableSurfacePolicy.WALL_POLYGON_TOLERANCE_M)
            WallHitKind.DEPTH_POINT, WallHitKind.FLOOR_SEAM -> true
        }
    }
}

private fun Plane.wallKindOrNull(): WallHitKind? = if (type == Plane.Type.VERTICAL) WallHitKind.PLANE else null

private fun planeOf(trackable: Trackable?, kind: WallHitKind?): Plane? = when (kind) {
    null, WallHitKind.PLANE, WallHitKind.EXTENDED_PLANE -> trackable as? Plane
    WallHitKind.DEPTH_POINT, WallHitKind.FLOOR_SEAM -> null
}

/**
 * Shared center-first policy for automatic placement and app adapters. Fallback centers
 * are ordered by screen-center proximity, and must lie inside the detected polygon.
 *
 * A [PlacementSurface.WALL] search also takes what ARKit's `.existingPlaneInfinite` and
 * `.estimatedPlane` would (#4070): a wall plane hit up to a metre outside its polygon, a depth
 * hit on a vertical surface (with the depth API on), and last a wall inferred from where the
 * tracked floor ends under the centre of the screen ([seamWallCandidate]). The last two must
 * show upright surface [WALL_MIN_RISE_M] above the floor ([wallRisesAboveFurniture]), or the
 * front of a bed or a cabinet passes for a wall.
 */
fun findAutoPlacementSurface(
    frame: Frame,
    planes: Collection<Plane>,
    width: Int,
    height: Int,
    surface: PlacementSurface = PlacementSurface.SURFACE,
): AutoPlacementCandidate? {
    if (width <= 0 || height <= 0 || frame.camera.trackingState != TrackingState.TRACKING) return null
    fun supported(plane: Plane) = plane.trackingState == TrackingState.TRACKING &&
        plane.subsumedBy == null && plane.type == when (surface) {
            PlacementSurface.SURFACE -> Plane.Type.HORIZONTAL_UPWARD_FACING
            PlacementSurface.WALL -> Plane.Type.VERTICAL
        }
    val camera = frame.camera.pose
    val hits = runCatching { frame.hitTest(width / 2f, height / 2f) }.getOrDefault(emptyList())
    val view = FloatArray(16).also { frame.camera.getViewMatrix(it, 0) }
    val projection = FloatArray(16).also { frame.camera.getProjectionMatrix(it, 0, 0.1f, 100f) }
    val viewProjection = ViewportProjection.multiply(projection, view)
    // Without a tracked floor, the wall must reach the camera's own height: a phone held standing
    // or seated is above a bed or a cabinet.
    val floorY = trackedFloorY(planes) ?: (camera.ty() - WALL_MIN_RISE_M)
    val risesAboveFurniture = { point: Position, normal: Float3 ->
        val probe = wallRiseProbe(point, floorY)?.let { probeHit(frame, viewProjection, it, width, height) }
        wallRisesAboveFurniture(point, normal, floorY, probe)
    }
    when (surface) {
        PlacementSurface.WALL -> wallRayCandidate(hits, camera, risesAboveFurniture)?.let { return it }
        PlacementSurface.SURFACE -> {
            val hit = hits.firstOrNull { it.isUsableSurfaceHit() }
            if (hit != null) return AutoPlacementCandidate(hit.trackable as Plane, hit.hitPose)
        }
    }
    val candidates = planes.filter { supported(it) && it.isPoseInPolygon(it.centerPose) }.map { plane ->
        val pose = plane.centerPose
        FallbackCandidate(
            AutoPlacementCandidate(plane, orientedPlacementPose(pose, planeWallNormal(plane), camera)),
            ViewportProjection.distance(pose.tx(), pose.ty(), pose.tz(), camera.tx(), camera.ty(), camera.tz()),
            ViewportProjection.project(viewProjection, pose.tx(), pose.ty(), pose.tz()),
        )
    }
    return UsableSurfacePolicy.rankFallback(candidates).firstOrNull()
        ?: if (surface == PlacementSurface.WALL) seamCandidate(hits, planes, camera, risesAboveFurniture) else null
}

/** Height of the lowest tracked upward-facing plane, the floor; `null` before one is tracked. */
internal fun trackedFloorY(planes: Collection<Plane>): Float? = planes.asSequence()
    .filter {
        it.type == Plane.Type.HORIZONTAL_UPWARD_FACING && it.trackingState == TrackingState.TRACKING &&
            it.subsumedBy == null
    }
    .minOfOrNull { it.centerPose.ty() }

/**
 * Where the camera ray toward [target] first meets tracked geometry (a depth point, a plane, a
 * feature point), or `null` when [target] is off screen or the ray meets nothing.
 */
private fun probeHit(frame: Frame, viewProjection: FloatArray, target: Position, width: Int, height: Int): Position? {
    val ndc = ViewportProjection.project(viewProjection, target.x, target.y, target.z)
        ?.takeIf { it.isInsideViewport } ?: return null
    val x = (ndc.x + 1f) / 2f * width
    val y = (1f - ndc.y) / 2f * height
    val hit = runCatching { frame.hitTest(x, y) }.getOrNull()?.firstOrNull() ?: return null
    return Position(hit.hitPose.tx(), hit.hitPose.ty(), hit.hitPose.tz())
}

/**
 * The most trusted wall among the centre ray's hits ([WallHitKind] order), nearest first. A
 * depth hit is a wall only if [risesAboveFurniture]: a vertical plane is ARCore's own call.
 */
private fun wallRayCandidate(
    hits: List<HitResult>,
    camera: Pose,
    risesAboveFurniture: (Position, Float3) -> Boolean,
): AutoPlacementCandidate? {
    var best: HitResult? = null
    var bestKind: WallHitKind? = null
    for (hit in hits) {
        val kind = wallHitKind(hit) ?: continue
        if (bestKind == null || kind < bestKind) {
            best = hit
            bestKind = kind
        }
    }
    val hit = best ?: return null
    val normal = wallNormalOf(hit)
    if (bestKind == WallHitKind.DEPTH_POINT && !risesAboveFurniture(
            Position(hit.hitPose.tx(), hit.hitPose.ty(), hit.hitPose.tz()), Float3(normal[0], normal[1], normal[2]),
        )
    ) return null
    val pose = orientedPlacementPose(hit.hitPose, normal, camera)
    return AutoPlacementCandidate(hit.trackable, pose, bestKind)
}

/** How far past the edge tolerance the "floor ends beyond" probe looks, metres. */
private const val SEAM_PROBE_MARGIN_M = 0.1f

/**
 * A wall inferred from the floor seam: the centre ray meets the tracked floor near where its
 * polygon ends ([seamWallCandidate]), and the wall rises above it ([risesAboveFurniture]): the
 * floor also ends at the foot of a bed. The anchor rides the floor plane, which is tracked.
 */
private fun seamCandidate(
    hits: List<HitResult>,
    planes: Collection<Plane>,
    camera: Pose,
    risesAboveFurniture: (Position, Float3) -> Boolean,
): AutoPlacementCandidate? {
    val floors = planes.filter {
        it.type == Plane.Type.HORIZONTAL_UPWARD_FACING && it.trackingState == TrackingState.TRACKING &&
            it.subsumedBy == null
    }
    val floorY = floors.minOfOrNull { it.centerPose.ty() } ?: return null
    val hit = hits.firstOrNull { hit ->
        val plane = hit.trackable as? Plane
        plane != null && plane in floors && plane.centerPose.ty() - floorY <= SEAM_FLOOR_TOLERANCE_M &&
            plane.isPoseInPolygon(hit.hitPose) &&
            hit.distance in UsableSurfacePolicy.MIN_DISTANCE_M..UsableSurfacePolicy.MAX_DISTANCE_M
    } ?: return null
    val floor = hit.trackable as Plane
    val local = floor.localXZ(hit.hitPose)
    val edge = nearestPolygonEdge(local[0], local[1], floor.polygonArray()) ?: return null
    val edgeWorld = floor.centerPose.rotateVector(floatArrayOf(edge.dx, 0f, edge.dz))
    // Probe past the aimed point, away from the camera: the floor must end there.
    val awayX = hit.hitPose.tx() - camera.tx()
    val awayZ = hit.hitPose.tz() - camera.tz()
    val away = kotlin.math.sqrt(awayX * awayX + awayZ * awayZ)
    val probeStep = (SEAM_EDGE_TOLERANCE_M + SEAM_PROBE_MARGIN_M) / away.coerceAtLeast(1e-3f)
    val probe = Pose.makeTranslation(
        hit.hitPose.tx() + awayX * probeStep, hit.hitPose.ty(), hit.hitPose.tz() + awayZ * probeStep,
    )
    val floorEndsBeyond = floor.outsidePolygonDistance(probe) > 0f
    val depthNormal = hits.firstOrNull { it.trackable is DepthPoint }
        ?.hitPose?.getTransformedAxis(1, 1f)?.let { Float3(it[0], it[1], it[2]) }
    val wall = seamWallCandidate(
        floorY = hit.hitPose.ty(),
        rayHitOnFloor = Position(hit.hitPose.tx(), hit.hitPose.ty(), hit.hitPose.tz()),
        cameraPosition = Position(camera.tx(), camera.ty(), camera.tz()),
        floorEdgeDistance = edge.distance,
        edgeDirection = Float3(edgeWorld[0], edgeWorld[1], edgeWorld[2]),
        depthNormal = depthNormal,
        floorEndsBeyond = floorEndsBeyond,
    )?.takeIf { risesAboveFurniture(it.point, it.normal) } ?: return null
    val point = Pose.makeTranslation(wall.point.x, wall.point.y, wall.point.z)
    val normal = floatArrayOf(wall.normal.x, wall.normal.y, wall.normal.z)
    return AutoPlacementCandidate(floor, orientedPlacementPose(point, normal, camera), WallHitKind.FLOOR_SEAM)
}

/**
 * The plane finding [AutoPlacementScene] asks ARCore for. A surface flow looks only for the
 * planes it can place on. A wall flow needs vertical planes (#4070) **and** the floor: a plain
 * wall often never grows a plane, and the floor's edge is where it is inferred from
 * ([seamWallCandidate]). Pure, so `AutoPlacementPlaneFindingTest` pins the contract on the JVM.
 */
internal fun autoPlacementPlaneFindingMode(surface: PlacementSurface): Config.PlaneFindingMode =
    when (surface) {
        PlacementSurface.SURFACE -> Config.PlaneFindingMode.HORIZONTAL
        PlacementSurface.WALL -> Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
    }

/**
 * The depth mode [AutoPlacementScene] asks ARCore for. A wall flow turns the depth API on: a
 * depth hit is the only hit ARCore returns on a plain painted wall (#4070). The session
 * downgrades it to `DISABLED` on a device without depth support. Surface placement leaves
 * depth to the guide setting or the session callback. Fading the marks keeps that request stable.
 */
internal fun autoPlacementDepthMode(surface: PlacementSurface): Config.DepthMode? =
    when (surface) {
        PlacementSurface.SURFACE -> null
        PlacementSurface.WALL -> Config.DepthMode.AUTOMATIC
    }

private fun facingPose(point: Position, eye: Position): Pose {
    val yaw = Rotation(y = PlacementMath.yawToward(point, eye)).toQuaternion()
    return Pose(floatArrayOf(point.x, point.y, point.z), floatArrayOf(yaw.x, yaw.y, yaw.z, yaw.w))
}

private fun HitResult.isUsableSurfaceHit(floorY: Float? = null): Boolean {
    val plane = trackable as? Plane ?: return false
    if (floorY != null && !PlacementMath.matchesFloor(hitPose.ty(), floorY)) return false
    return plane.subsumedBy == null && UsableSurfacePolicy.accept(
        plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING, plane.trackingState == TrackingState.TRACKING,
        plane.isPoseInPolygon(hitPose), distance,
    )
}

/** Re-test the object's pixel. A centre hit after a pan could be on an unrelated surface. */
internal fun AutoPlacementResult.planeUnderEstimate(
    frame: Frame,
    viewport: IntSize,
    held: Pose,
    confirmedFloorHeight: Float?,
): AutoPlacementCandidate? {
    if (viewport.width <= 0 || viewport.height <= 0) return null
    val camera = frame.camera
    val pixel = PlacementMath.projectToScreen(
        held.position, viewport.width, viewport.height, camera.viewTransform, camera.getProjectionTransform(0.1f, 100f),
    ) ?: return null
    val floorY = confirmedFloorHeight ?: held.ty().takeIf { estimateTarget == EstimateTarget.FLOOR }
    val hit = frame.hitTest(pixel.x, pixel.y).firstOrNull { it.isUsableSurfaceHit(floorY) } ?: return null
    return AutoPlacementCandidate(hit.trackable, Pose(hit.hitPose.translation, held.rotationQuaternion), null)
}

/** A non-null [recenterMode] requests a centre-ray move using the host's actual session mode. */
internal fun floorCandidate(
    frame: Frame,
    state: AutoPlacementState,
    viewport: IntSize,
    recenterMode: Config.InstantPlacementMode? = null,
    previous: AutoPlacementResult? = null,
): AutoPlacementCandidate? = arSessionGuarded("AutoPlacement estimated floor", null) {
    val width = viewport.width
    val height = viewport.height
    if (width <= 0 || height <= 0) return@arSessionGuarded null
    val camera = frame.camera
    val eye = camera.pose.position
    val floor = state.confirmedFloorHeight ?: state.trackedFloorHeight
    if (recenterMode != null && floor != null) {
        val hit = frame.hitTest(width / 2f, height / 2f).firstOrNull { it.isUsableSurfaceHit(floor) }
        if (hit != null) {
            return@arSessionGuarded AutoPlacementCandidate(hit.trackable, facingPose(hit.hitPose.position, eye), null)
        }
    }
    if (recenterMode == Config.InstantPlacementMode.DISABLED) return@arSessionGuarded null
    val view = camera.viewTransform
    val projection = camera.getProjectionTransform(0.1f, 100f)
    val screenRay = PlacementMath.screenRay(width / 2f, height / 2f, width, height, view, projection)
    val ray = Ray(eye, screenRay.direction)
    // A previous tabletop is a useful estimate, but cannot confirm a floor for a seated user.
    val floorY = floor ?: PlacementMath.estimateFloorHeight(
        eye.y, previous?.takeIf { it.planeOrNull != null }?.objectAnchor?.pose?.ty(),
    )
    val distance = PlacementFeel.DEFAULT_DISTANCE_M
    val minDistance = distance * PlacementFeel.NEAR_SHARE
    val preferred = PlacementMath.floorPointAlong(ray, floorY, distance, minDistance)
        ?: return@arSessionGuarded null
    // A wider floor distance keeps the estimate in view when the user holds the phone level.
    val pixel = PlacementMath.projectToScreen(preferred, width, height, view, projection)
    val point = if (pixel != null) preferred else {
        PlacementMath.floorPointAlong(ray, floorY, UsableSurfacePolicy.MAX_DISTANCE_M, minDistance)
            ?: return@arSessionGuarded null
    }
    val target = pixel ?: PlacementMath.projectToScreen(point, width, height, view, projection)
        ?: return@arSessionGuarded null
    if (recenterMode != null && floor != null) {
        // We already know the height. An instant point could pull the object onto furniture.
        return@arSessionGuarded AutoPlacementCandidate(
            null, facingPose(point, eye), null, estimateTarget = EstimateTarget.FLOOR,
        )
    }
    val reach = ViewportProjection.distance(point.x, point.y, point.z, eye.x, eye.y, eye.z)
        .coerceIn(PlacementFeel.MIN_INSTANT_DISTANCE_M, MAX_DRAG_DISTANCE_M)
    val hit = frame.hitTestInstantPlacement(target.x, target.y, reach)
        .firstOrNull { it.trackable is InstantPlacementPoint } ?: return@arSessionGuarded null
    val trackable = hit.trackable
    val contact = if (isSettledOn(trackable)) hit.hitPose.position else point
    AutoPlacementCandidate(trackable, facingPose(contact, eye), null)
}

/** A vertical plane's normal (centre-pose +Y), `null` for a floor or table. */
private fun planeWallNormal(plane: Plane): FloatArray? =
    if (plane.type == Plane.Type.VERTICAL) plane.centerPose.getTransformedAxis(1, 1f) else null

/**
 * ARCore's +Y is the surface normal; -Z is gravity-up for upright wall content. A `null`
 * [wallNormal] is a floor or table: the pose is kept as is.
 */
private fun orientedPlacementPose(pose: Pose, wallNormal: FloatArray?, camera: Pose): Pose {
    val axis = wallNormal ?: return pose
    val wall = directWallPose(
        Position(pose.tx(), pose.ty(), pose.tz()), Float3(axis[0], axis[1], axis[2]),
        Float3(camera.tx() - pose.tx(), camera.ty() - pose.ty(), camera.tz() - pose.tz()),
    )
    // Keep the existing automatic anchor convention: +Y normal, -Z wall-up.
    val rotation = wall.rotation * Rotation(x = 90f).toQuaternion()
    return Pose(pose.translation, floatArrayOf(rotation.x, rotation.y, rotation.z, rotation.w))
}

@Composable
fun rememberAutoPlacementState(): AutoPlacementState = remember { AutoPlacementState() }

/**
 * Put one model on a floor or table, with coaching, grounding, drag, twist and pinch.
 * The trailing [content] block adds children to the placed model in its own coordinates.
 * `AutoPlacementScene("chair.glb") { Hotspot(Position(y = 0.45f), "Seat") }`
 *
 * Automatic sizing (the default) keeps authored sizes up to 10 m and fits larger models
 * into 1 m. Pass [PlacementSize.RealWorld] as [size]
 * to trust even very large files, or [PlacementSize.FitInto] for a preview.
 *
 * [fileLocation] accepts the same asset paths, files, URIs and URLs as
 * [io.github.sceneview.SceneScope.ModelNode]. While a replacement loads or after it fails,
 * the placed model keeps its own [size]. Gestures and [state] still move, turn and scale it.
 * Its children, including hotspots, leave until the replacement succeeds.
 * If the first load fails, a retry card replaces the camera.
 * [onState] reports file loading. Removing the scene cancels a load without another callback.
 * Observe [state] for placement, or use the [AutoPlacementScene]
 * overload taking `assetReady` and [AutoPlacementModel] for custom AR sessions and wall placement.
 */
@Composable
fun AutoPlacementScene(
    fileLocation: String,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    size: PlacementSize? = null,
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable ModelScope.() -> Unit)? = null,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember(fileLocation, retry) { mutableStateOf(false) }
    // Key only an explicit retry. Keying by file would discard the placed model on every pick.
    val displayed = key(retry) {
        rememberDisplayedAsset(fileLocation, size, onState = {
            failed = it is AssetLoadState.Failed
            onState?.invoke(it)
        }) { rememberModelForNode(modelLoader, fileLocation, it) }
    }
    if (failed && displayed == null) {
        Box(modifier.fillMaxSize().background(CameraStartupCoverColor)) {
            AROverlayCard(
                title = stringResource(R.string.sceneview_model_failed_title),
                body = stringResource(R.string.sceneview_model_failed_body),
                action = stringResource(R.string.sceneview_arcore_retry),
                onAction = { retry++ },
                cardTag = "sceneview_model_failed",
                actionTag = "sceneview_model_retry",
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
        return
    }
    AutoPlacementScene(
        assetReady = displayed != null,
        modifier = modifier,
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        if (displayed != null) {
            val (instance, shownSize, current) = displayed
            PlacedModelContent(
                placement, state, instance, shownSize?.scaleToUnits, trustsAuthoredSize = shownSize != null,
                content = if (current) content else null,
            )
        }
    }
}

/**
 * Places once on the first usable detected plane after [assetReady]. After
 * [AutoPlacementState.estimatedFallbackMillis] of tracked search (600 ms by default), a surface
 * flow can place on the estimated floor. The model eases onto a detected plane or a refined
 * world anchor. After five seconds of active refinement it keeps the estimated height if
 * neither is available. Gestures, interrupted moves and tracking or session pauses stop the clock.
 * [InstantPlacementPoint] refinement does not require the Depth API. Gestures
 * and Recenter leave both the instant placement mode and the depth mode unchanged.
 * A wall flow waits for a wall. The detected surfaces show while the object looks for one and
 * while it moves, then fade once it stands still ([AutoPlacementState.guide], #5209).
 * Load the asset before setting [assetReady]. Keep the old asset until a replacement succeeds,
 * and gate asynchronous results using [AutoPlacementState.ticket].
 *
 * [state] exposes recovery, reset, [AutoPlacementState.recenter] and explicit request actions. Camera/capability events
 * are forwarded without imposing app copy. Haptics are opt-in: call [ARHapticFeedback] with the
 * same [state]. Content is composed on the main thread.
 * [AutoPlacementModel] supplies grounded, surface-constrained manipulation.
 *
 * @param coaching show the animated [ARCoachingOverlay] (phone sweep while scanning, a
 *   "surface found" pill on placement, the reason and its fix when tracking degrades). On by
 *   default. Pass `false` to draw your own from [rememberArGuidanceState], and hide your own
 *   status chrome while [ArGuidanceState.isCoaching] is true either way.
 * @param coachingContentPadding the room your own chrome takes over the scene — a dock, a
 *   toolbar, a sheet peek — forwarded to [ARCoachingOverlay], [ARCameraPermissionOverlay] and
 *   [ARCoreAvailabilityOverlay] as their `contentPadding`. These keep clear of the system bars
 *   and add their own margin. Permission and failure cards respect it even when [coaching]
 *   is `false`; only the animated coaching and "Surface found" pill depend on that flag.
 * @param onCameraPermissionStateChanged the same permission-recovery state the built-in card
 *   receives, or `null` after a grant. A denial can precede session creation without changing
 *   [AutoPlacementState.phase] or ARCore availability; use it when positioning host chrome.
 * @param cameraStream the camera feed, as in [ARSceneView]. Occluding models requires both
 *   an enabled occlusion flag on the stream and explicit depth. For surface placement,
 *   supplying [sessionConfiguration] disables the guide's implicit depth request.
 *   Set `config.depthMode` in that callback if needed. Wall placement requests depth by default.
 * @param surfaceType the backing surface, as [ARSceneView]'s parameter of the same name.
 * @param isOpaque whether the backing surface is opaque. Use `false` with
 *   [SurfaceType.TextureSurface] to compose a camera substitute behind the viewport.
 * @param sessionConfiguration runs after this scene has set plane finding, depth and instant
 *   placement for [surface], as [ARSceneView]'s does: enable cloud anchors, depth, light
 *   estimation or semantics here. Setting `config.instantPlacementMode` to `DISABLED` also
 *   disables estimated initial placement and the estimated floor fallback for Recenter.
 * @param onSessionCreated the ARCore [Session], once created.
 * @param onSessionResumed called after the scene's own resume handling.
 * @param onSessionPaused the session paused (the host went to the background).
 * @param onSessionUpdated every ARCore frame, after this scene has handled it (surface search,
 *   placement): an exception thrown here never stops the placement.
 * @param onSessionFailure a typed session failure; the scene has already reset its placement
 *   when the session closed.
 * @param lifecycle the lifecycle the AR session follows, as [ARSceneView]'s parameter of the
 *   same name. Pass [rememberHostLifecycle] for a `NavHost` destination with transitions, so
 *   the camera stays live while the screen animates out.
 * @param sceneContent nodes that do not wait for the placement — a resolved cloud anchor, a
 *   host's own markers — composed in the same scene whether or not the object stands.
 * @param surfaceMirrorer pass `recorder.surfaceMirrorer` from [rememberSceneRecorder] for photos
 *   or MP4 video. Capture includes the camera feed and any nodes [ARSceneView] renders, even
 *   before placement. Compose draws [ARCoachingOverlay] above the scene, so it never appears
 *   in the capture. The default `null` disables mirroring.
 * @param objectExposure makes the lit objects brighter or darker, in stops, as in [ARSceneView]:
 *   `0f` changes nothing, `1f` doubles their exposure, `-1f` halves it. The camera image stays the
 *   same.
 */
@Suppress("LongParameterList")
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    onCameraPermissionStateChanged: ((ARCameraPermissionState?) -> Unit)? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    surfaceType: SurfaceType = SurfaceType.Surface,
    isOpaque: Boolean = true,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    sceneContent: (@Composable ARSceneScope.() -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    objectExposure: Float = 0f,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val placementHolder = remember(state) { mutableStateOf<AutoPlacementResult?>(null) }
    var placement by placementHolder
    var planes by remember { mutableStateOf<List<Plane>>(emptyList()) }
    val ready by rememberUpdatedState(assetReady)
    val placedCallback by rememberUpdatedState(onPlaced)
    val recenter = remember(state, surface) {
        RecenterRequest(surface) { state.gestureHapticSink?.invoke(ARHapticEvent.InvalidMove) }
    }
    val currentRecenter by rememberUpdatedState(recenter)
    DisposableEffect(recenter) {
        state.recenterAction = { placement?.isWall == false && recenter.request(SystemClock.uptimeMillis()) }
        onDispose { state.recenterAction = null }
    }
    // Leaving dismisses the state (below). A state the app keeps above this scene comes back
    // dismissed: without this it refused the request just under, and the camera stayed on
    // "Getting ready" with nothing ever placed.
    DisposableEffect(state) {
        state.reopen()
        onDispose { }
    }
    LaunchedEffect(state, assetReady) {
        if (assetReady) state.requestPlacement() else state.withdrawRequest()
    }
    // The coaching card sits where ARSceneView draws its "Couldn't start AR" card, and the
    // old glyph kept sweeping over that card's copy and its Try again button (#3986).
    // DESIGN.md: the coaching is silent whenever a card explains the state.
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    // Same rule for the "Camera access needed" card: with the camera refused the session
    // never starts, so the coaching sat on "Getting ready" over that card for good (#4452).
    var cameraDenied by remember { mutableStateOf(false) }
    // The coaching card names the reason ("Too dark", "Too fast") while tracking struggles.
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    DisposableEffect(state) {
        val release: () -> Unit = {
            currentRecenter.cancel()
            val owned = placementHolder.value
            placementHolder.value = null
            owned?.releaseAnchor()
        }
        state.releasePlacement = release
        onDispose {
            state.releasePlacement = null
            release()
            state.dismiss()
        }
    }
    PlacementGuideClock(state)
    // The surfaces are a guide here; `groundShadows` owns the light-driven shadow catcher.
    Box(modifier = modifier) {
        CompositionLocalProvider(
            LocalPlaneShadowReceiver provides false,
            LocalPlacementGuideVisible provides state.guide.planes,
            // One finger drags the object, two turn and scale it, from anywhere on screen: the
            // user never has to aim at it (AR Quick Look, model-viewer, ARMV).
            LocalEmptySpaceEditTarget provides { state.editTarget },
        ) {
            ARSceneView(
                modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it },
                surfaceType = surfaceType,
                lifecycle = lifecycle,
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                playbackDataset = playbackDataset,
                cameraStream = cameraStream,
                isOpaque = isOpaque,
                sessionConfiguration = sessionConfiguration,
                surfaceMirrorer = surfaceMirrorer,
                objectExposure = objectExposure,
                // Keep ARCore depth stable across discovery, placement and adjustment (#5773).
                planeRenderer = state.showsPlaneGuide,
                planeFindingMode = autoPlacementPlaneFindingMode(surface),
                depthMode = autoPlacementDepthMode(surface),
                instantPlacementMode = autoPlacementInstantPlacementMode(surface),
                cameraPermissionOverlay = {
                    ARCameraPermissionOverlay(
                        state = it,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                        contentPadding = coachingContentPadding,
                    )
                },
                arCoreAvailabilityOverlay = {
                    ARCoreAvailabilityOverlay(
                        state = it,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                        contentPadding = coachingContentPadding,
                    )
                },
                onGestureListener = rememberOnGestureListener(
                    // Tap the object to select it and show its dimensions; tap empty space
                    // to deselect. The footprint ring appears only during adjustment.
                    onSingleTapConfirmed = { _, node ->
                        if (node == null) state.deselectPlacement() else state.selectPlacement()
                    },
                    // Double-tap anywhere: back to 100 %, or back to the user's size from 100 %.
                    onDoubleTap = { _, _ -> if (state.hasPlacement) state.toggleBaseScale() },
                ),
                onARCoreAvailability = {
                    availability = it
                    onARCoreAvailability?.invoke(it)
                },
                onCameraPermissionStateChanged = {
                    cameraDenied = it != null
                    onCameraPermissionStateChanged?.invoke(it)
                },
                onTrackingFailureChanged = {
                    trackingFailure = it
                    onTrackingFailureChanged?.invoke(it)
                },
                onSessionResumed = { resumed ->
                    state.cameraResumed()
                    onSessionResumed?.invoke(resumed)
                },
                onSessionPaused = { paused ->
                    recenter.onCameraTracking(false)
                    placement?.onCameraLost()
                    state.restartTrackedSearch()
                    onSessionPaused?.invoke(paused)
                },
                onSessionCreated = { created ->
                    state.onSessionCreated()
                    (created as? io.github.sceneview.ar.arcore.ARSession)?.onClosing {
                        currentRecenter.onCameraTracking(false)
                        val previous = placement
                        placement = null
                        planes = emptyList()
                        state.resetPlacement(SystemClock.uptimeMillis())
                        previous?.releaseAnchor()
                    }
                    onSessionCreated?.invoke(created)
                },
                onSessionFailure = onSessionFailure,
                onSessionFailed = { state.onSessionFailed(); onSessionFailed?.invoke(it) },
                onSessionUpdated = { session, frame ->
                    val tracking = frame.camera.trackingState == TrackingState.TRACKING
                    recenter.onCameraTracking(tracking)
                    if (!tracking) placement?.onCameraLost()
                    val tracked = session.getAllTrackables(Plane::class.java)
                        .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                    if (tracked != planes) planes = tracked
                    val camera = if (tracking) frame.camera.pose.position else null
                    state.onFloor(trackedFloorY(tracked), camera?.y)
                    state.onCamera(camera)
                    val searching = ready && tracking && state.wantsSurface
                    val candidate = if (searching) {
                        findAutoPlacementSurface(frame, tracked, viewport.width, viewport.height, surface)
                    } else null
                    val now = SystemClock.uptimeMillis()
                    val current = placement
                    if (tracking && current?.unresolved == true) {
                        arSessionGuarded("AutoPlacement resolve estimate", Unit) {
                            current.resolveEstimate(session, state, now) { held ->
                                if (tracked.isEmpty()) null else current.planeUnderEstimate(
                                    frame, viewport, held, state.confirmedFloorHeight,
                                )
                            }
                        }
                    }
                    val anchorPending = tracking && current != null &&
                        arSessionGuarded("AutoPlacement replace anchor", false) {
                            current.replaceLostAnchor(session, state, now)
                        }
                    val anchorState = placement?.anchorTrackingState
                    val effect = state.onFrame(
                        FrameInput(now, tracking, candidate != null, anchorState?.let { it == TrackingState.TRACKING }),
                        anchorPaused = anchorState == TrackingState.PAUSED,
                        anchorPending = anchorPending,
                        estimatedAvailable = searching && surface == PlacementSurface.SURFACE &&
                            candidate == null && state.estimatedFallbackMillis != null &&
                            session.config.instantPlacementMode != Config.InstantPlacementMode.DISABLED,
                        commit = { source ->
                            val target = when (source) {
                                PlacementSource.SURFACE -> candidate
                                PlacementSource.ESTIMATED -> floorCandidate(frame, state, viewport)
                            }
                            if (target == null) return@onFrame PlacementAttempt.UNAVAILABLE
                            val next = target.createAnchor(session) ?: return@onFrame PlacementAttempt.FAILED
                            next.updateSupport(state)
                            placement = next
                            if (next.unresolved) PlacementAttempt.APPROXIMATE else PlacementAttempt.SETTLED
                        },
                    )
                    recenter.onFrame(now, ready = effect != FrameEffect.PLACE && state.phase == PlacementPhase.PLACED) {
                        val previous = placement?.takeUnless { it.isWall } ?: return@onFrame false
                        val next = floorCandidate(
                            frame, state, viewport, recenterMode = session.config.instantPlacementMode,
                            previous = previous,
                        )?.createAnchor(session) ?: return@onFrame false
                        previous.relocateTo(next, state)
                        true
                    }
                    if (effect == FrameEffect.PLACE) placement?.let { placedCallback?.invoke(it) }
                    // Last, so a host callback that throws (ARSceneView catches and logs it) never
                    // costs this frame its placement work.
                    onSessionUpdated?.invoke(session, frame)
                },
            ) {
                sceneContent?.invoke(this)
                placement?.let { result ->
                    key(result) {
                        CompositionLocalProvider(
                            LocalInstantPlacement provides result.instantPlacement,
                            LocalOwnNodePlacement provides remember(state) { OwnNodePlacement(result, state) },
                        ) {
                            content(result)
                        }
                    }
                }
                // The plane renderer catches no shadow here, so these are the only receivers on the
                // planes even while the surfaces show: no double darkening (#2657).
                if (groundShadows &&
                    (state.phase == PlacementPhase.PLACED || state.phase == PlacementPhase.ADJUSTING)
                ) {
                    planes.forEach { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }
                }
            }
        }
        if (coaching) {
            val guidance = rememberArGuidanceState(state, surface, trackingFailureReason = trackingFailure)
            ARCoachingOverlay(
                guidance = guidance,
                cue = if (availability == null && !cameraDenied) guidance.cue else ArGuidanceCue.NONE,
                contentPadding = coachingContentPadding,
            )
        }
    }
}

/**
 * Places content as documented by the main [AutoPlacementScene] overload, with an explicit
 * permission-recovery observer. Existing placement callback positions are unchanged.
 *
 * @param onCameraPermissionStateChanged the same permission-recovery state the built-in card
 *   receives, or `null` after a grant. A denial can precede session creation without changing
 *   [AutoPlacementState.phase] or ARCore availability; use this callback when positioning host chrome.
 */
@Suppress("LongParameterList")
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    onCameraPermissionStateChanged: ((ARCameraPermissionState?) -> Unit)?,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = coaching,
    coachingContentPadding = coachingContentPadding,
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    onCameraPermissionStateChanged = onCameraPermissionStateChanged,
    // A parameter only the main overload has: with this overload's own arguments alone, Kotlin
    // resolves the call to this overload again (fewest defaults wins) and recurses forever.
    sceneContent = null,
    content = content,
)

/**
 * Places content as documented by the main [AutoPlacementScene] overload: the common case, with
 * every callback in its original position. Pass a session hook (`sessionConfiguration`,
 * `onSessionUpdated`, …) to reach the main overload.
 */
@Suppress("LongParameterList")
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = coaching,
    coachingContentPadding = coachingContentPadding,
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    // Only the main overload has it: without it this call resolves to this overload again.
    sceneContent = null,
    content = content,
)

/** Keep the JVM signature used by apps compiled against 4.85. */
@Deprecated(
    "Binary-compatibility overload. Use the overload that takes `objectExposure`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    onCameraPermissionStateChanged: ((ARCameraPermissionState?) -> Unit)? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    surfaceType: SurfaceType = SurfaceType.Surface,
    isOpaque: Boolean = true,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    sceneContent: (@Composable ARSceneScope.() -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = coaching,
    coachingContentPadding = coachingContentPadding,
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    onCameraPermissionStateChanged = onCameraPermissionStateChanged,
    cameraStream = cameraStream,
    surfaceType = surfaceType,
    isOpaque = isOpaque,
    sessionConfiguration = sessionConfiguration,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionUpdated = onSessionUpdated,
    onSessionFailure = onSessionFailure,
    lifecycle = lifecycle,
    sceneContent = sceneContent,
    surfaceMirrorer = surfaceMirrorer,
    objectExposure = 0f,
    content = content,
)

/** Keep the JVM signature used by apps compiled before 4.85. */
@Deprecated(
    "Binary-compatibility overload. Use the overload that takes `surfaceMirrorer`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    onCameraPermissionStateChanged: ((ARCameraPermissionState?) -> Unit)? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    surfaceType: SurfaceType = SurfaceType.Surface,
    isOpaque: Boolean = true,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    sceneContent: (@Composable ARSceneScope.() -> Unit)? = null,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = coaching,
    coachingContentPadding = coachingContentPadding,
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    onCameraPermissionStateChanged = onCameraPermissionStateChanged,
    cameraStream = cameraStream,
    surfaceType = surfaceType,
    isOpaque = isOpaque,
    sessionConfiguration = sessionConfiguration,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionUpdated = onSessionUpdated,
    onSessionFailure = onSessionFailure,
    lifecycle = lifecycle,
    sceneContent = sceneContent,
    surfaceMirrorer = null,
    content = content,
)

/**
 * Binary-compatibility shim for the pre-`coachingContentPadding` descriptor of
 * [AutoPlacementScene] (v4.51). Code compiled against it gets no extra coaching padding, which
 * is what it had.
 */
@Deprecated(
    "Binary-compatibility overload. Use the AutoPlacementScene overload that takes `coachingContentPadding`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    coaching: Boolean = true,
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = coaching,
    coachingContentPadding = PaddingValues(0.dp),
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    content = content,
)

/**
 * Binary-compatibility shim for the pre-`coaching` descriptor of [AutoPlacementScene]. The
 * Compose compiler puts every parameter in the JVM signature, so adding `coaching` retyped
 * the method (CONTRIBUTING.md — a retyped public symbol is a breaking change). Code compiled
 * against the old signature gets the coaching overlay, the new default.
 */
@Deprecated(
    "Binary-compatibility overload. Use the AutoPlacementScene overload that takes `coaching`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun AutoPlacementScene(
    assetReady: Boolean,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
): Unit = AutoPlacementScene(
    assetReady = assetReady,
    modifier = modifier,
    state = state,
    surface = surface,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    groundShadows = groundShadows,
    coaching = true,
    playbackDataset = playbackDataset,
    onARCoreAvailability = onARCoreAvailability,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onSessionFailed = onSessionFailed,
    onPlaced = onPlaced,
    content = content,
)

/**
 * Grounded model content for [AutoPlacementScene], at the asset's authored size by default:
 * glTF is in metres, so a 1.8 m figure stands 1.8 m tall, as in AR Quick Look and Scene Viewer.
 * Pass [scaleToUnits] (e.g. `0.3f`, the default up to 4.72) to fit the longest axis into that
 * many metres instead, for assets whose units are unknown — or use the overload taking a
 * [PlacementSize], which names the choice. Without [scaleToUnits], a model whose longest
 * authored side exceeds 10 m (a file authored in centimetres reads a hundred times too large)
 * first shows fitted into 1 m and does not report [AutoPlacementState.isAtRealWorldSize]: at
 * that size it would stand around the phone. An explicit `scaleToUnits = null` is the same as
 * leaving it out. `size = PlacementSize.RealWorld` trusts the
 * authored metres and never brings a model down. The model's complete bounding
 * volume is selectable, including nested meshes. [assetRotation] corrects authored axes
 * before the grounded bounds are calculated. The model's bottom-centre rests on the contact
 * point, and the pinch scales about it. Its dimensions are published on
 * [AutoPlacementState.baseSize] and [AutoPlacementState.placedSize].
 *
 * Gestures, as Scene Viewer and AR Quick Look:
 * - **Pinch** follows the fingers 1:1 relative to where they landed (spreading them twice as
 *   far doubles the object), limited to [AutoPlacementState.scaleRange] (25–400 % of the base by
 *   default), snapping to 100 % within ±4 %
 *   with a short elastic rebound.
 * - **Twist** turns the object about its base.
 * - **Double-tap** ([AutoPlacementState.toggleBaseScale]) animates back to 100 %; at 100 % it
 *   returns to the size last pinched to.
 * - **Selection** draws a thin ring around the footprint during adjustment. On a wall,
 *   [NodeEditingOverlay] also shows the twist angle and pinch percentage.
 *   Opt out with [AutoPlacementState.showsSelectionRing].
 *   [AutoPlacementNode]'s free-form content draws no ring — it has no bounds to encircle.
 * - **Shadow**: a soft contact shadow grounds the object on the surface; opt out with
 *   [AutoPlacementState.showsContactShadow]. `groundShadows = true` adds the light-driven shadow,
 *   which the edges of the detected surfaces cut.
 * - **Walking into it** can hide the object until the phone has left its bounding box: opt in
 *   with [AutoPlacementState.hidesWhenTooClose].
 */
@Composable
fun ARSceneScope.AutoPlacementModel(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    modelInstance: ModelInstance,
    scaleToUnits: Float? = null,
    assetRotation: Rotation = Rotation(0f),
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (percent: Int, atBaseSize: Boolean, enteredBaseSize: Boolean) -> Unit = { _, _, _ -> },
) = PlacedModelContent(
    placement, state, modelInstance, scaleToUnits, trustsAuthoredSize = false, assetRotation, onInvalidMove,
    onScaleChanged,
)

/**
 * Grounded model content for [AutoPlacementScene] at an explicit [size]:
 *
 * - [PlacementSize.RealWorld] keeps the asset's authored metres — a 1 m cube is 1 m, nothing
 *   is rescaled;
 * - [PlacementSize.FitInto] scales it so its longest authored axis, before [assetRotation],
 *   measures the given metres.
 *
 * Either way the model's bottom-centre rests on the surface (back and bottom against a wall),
 * 100 % is that size, and the pinch, [AutoPlacementState.scaleTo] and the double-tap resize it
 * from there. [AutoPlacementState.baseSize], [AutoPlacementState.placedSize] and
 * [AutoPlacementState.isAtRealWorldSize] report the result in metres:
 *
 * ```kotlin
 * AutoPlacementModel(placement, state, sofa, size = PlacementSize.RealWorld)
 * Text(state.placedSize?.let { "%.2f m tall".format(it.y) } ?: "")
 * ```
 *
 * [AutoPlacementState.baseSize] is the axis-aligned box after [assetRotation], published one
 * frame after the model appears. [AutoPlacementState.scaleTo] clamps to
 * [AutoPlacementState.scaleRange] (25–400 % by default): widen it for a target outside that.
 *
 * Gestures, selection and [assetRotation] behave as in the `scaleToUnits` overload.
 */
@Composable
fun ARSceneScope.AutoPlacementModel(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    modelInstance: ModelInstance,
    size: PlacementSize,
    assetRotation: Rotation = Rotation(0f),
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (percent: Int, atBaseSize: Boolean, enteredBaseSize: Boolean) -> Unit = { _, _, _ -> },
) = PlacedModelContent(
    placement, state, modelInstance, size.scaleToUnits, trustsAuthoredSize = true, assetRotation, onInvalidMove,
    onScaleChanged,
)

@Composable
private fun ARSceneScope.PlacedModelContent(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    modelInstance: ModelInstance,
    scaleToUnits: Float?,
    trustsAuthoredSize: Boolean,
    assetRotation: Rotation = Rotation(0f),
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (percent: Int, atBaseSize: Boolean, enteredBaseSize: Boolean) -> Unit = { _, _, _ -> },
    content: (@Composable ModelScope.() -> Unit)? = null,
) {
    val entrance = rememberPlacementEntrance(placement, state)
    AutomaticPlacementPivot(placement, state, onInvalidMove, onScaleChanged,
        visibleDuringFade = entrance.value > 0f, wallModel = placement.isWall) {
        // A model destroyed under the composition has nothing left to show, and building a node
        // over it (a re-key below) would throw: the pivot stays, the object leaves.
        if (modelInstance.isDestroyed) return@AutomaticPlacementPivot
        // Authored metres the caller did not vouch for, and too large to be metres (a file in
        // centimetres): brought down, or it would stand around the phone and show nothing.
        val authoredFit = remember(modelInstance, scaleToUnits, trustsAuthoredSize) {
            if (scaleToUnits != null || trustsAuthoredSize) null
            else implausibleAuthoredSizeFit(modelInstance.longestAuthoredSide())
        }
        val model = remember(modelInstance, scaleToUnits, authoredFit, assetRotation) {
            io.github.sceneview.node.ModelNode(modelInstance, scaleToUnits = scaleToUnits ?: authoredFit).apply {
                quaternion = if (placement.isWall) {
                    Rotation(x = -90f).toQuaternion() * assetRotation.toQuaternion()
                } else assetRotation.toQuaternion()
                // Transform all eight authored bounds corners after the axis correction.
                val corners = buildList<Position> {
                    for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) for (z in listOf(-1f, 1f)) {
                        val corner = center +
                            Position(x * halfExtent.x, y * halfExtent.y, z * halfExtent.z)
                        add(quaternion * (corner * scale))
                    }
                }
                position = automaticPlacementOffset(corners, placement.isWall)
                isEditable = true
                isPositionEditable = false
                isRotationEditable = false
                isScaleEditable = false
            }
        }
        DisposableEffect(model, state) {
            // Dimensions in the asset's corrected frame: the wall tilt is placement, not shape.
            state.publishBaseSize(
                owner = model,
                size = placementBaseSize(model.halfExtent, model.scale, assetRotation),
                realWorld = scaleToUnits == null && authoredFit == null,
            )
            onDispose { state.clearBaseSize(model) }
        }
        // The model's own bounds, already rotated and grounded — the ring hugs the object.
        val corners = remember(model) { model.groundedCorners() }
        PlacementProbe(engine, state, frame = parentNode, corners = corners)
        val presence = animatePlacementPresence(state)
        val groundContacts = this@PlacedModelContent.groundContacts
        // Opaque glTF materials cannot fade, so the model grows into place and shrinks away
        // on tracking loss instead. Scaling about the pivot keeps the contact point fixed.
        Node(
            scale = Scale(
                PlacementEntrance.scaleFraction(entrance.value) * PlacementEntrance.scaleFraction(presence.value)
            ),
            isVisible = presence.value > 0f,
        ) {
            ModelNodeLifecycle(model, content)
            PlacementFootprint(state, corners, placement.isWall, groundContacts, model) {
                model.parent?.takeIf { !model.isDestroyed }
            }
        }
    }
}

/**
 * What lies on the surface under a placed object whose bounds corners, in [surface]'s frame
 * (+Y the surface normal), are [corners]: the contact shadow (not on a wall), the selection ring,
 * and the ground contact that keeps the depth occlusion from cutting them on the floor's own depth
 * noise while a real object in front still hides them (rule 4 in camera_stream_depth.mat).
 * Shared by [AutoPlacementModel] and a sized [AutoPlacementNode] (#5209).
 */
@Composable
private fun io.github.sceneview.NodeScope.PlacementFootprint(
    state: AutoPlacementState,
    corners: List<Position>,
    isWall: Boolean,
    groundContacts: io.github.sceneview.ar.depth.GroundContacts,
    model: io.github.sceneview.node.ModelNode? = null,
    surface: () -> io.github.sceneview.node.Node?,
) {
    val footprint = remember(corners) { SelectionRing.footprint(corners) }
    // The contact shadow's fade keeps its floor width at any pinch, so its reach in the pivot's
    // units changes with the scale: read through an updated state, not a re-registration.
    val pinch = state.scaleFactor
    val groundRadius by rememberUpdatedState(
        remember(corners, footprint, pinch, state.showsContactShadow, model, isWall) {
            PlacementGroundContact.radius(
                footprint,
                if (state.showsContactShadow) PlacementContactShadow.quad(corners, pinch) else null,
                modelFootprint = model != null && !isWall,
            )
        }
    )
    val currentSurface by rememberUpdatedState(surface)
    DisposableEffect(corners, footprint, groundContacts) {
        val unregister = groundContacts.register {
            val placed = state.phase == PlacementPhase.PLACED || state.phase == PlacementPhase.ADJUSTING
            currentSurface().takeIf { placed }?.let {
                PlacementGroundContact.world(it.worldTransform, footprint.centerX, footprint.centerZ, groundRadius)
            }
        }
        onDispose { unregister() }
    }
    if (!isWall) PlacementContactShadowNode(state, corners, model)
    // The wall model's overlay owns the ring. A second torus would also inflate its bounds.
    if (!isWall || model == null) SelectionRingNode(state, footprint)
}

/**
 * Scene Viewer's selection affordance: a thin white ring lying on the surface around the
 * placed object's footprint, fading in during adjustment and out on release. A real node in
 * the anchor's frame — so it sits on the floor in true perspective,
 * is hidden behind the object where the object stands in front of it, and scales with the pinch
 * — rather than a screen-space overlay chasing the object one frame late. Never touchable, never
 * a shadow caster.
 */
@Composable
private fun io.github.sceneview.NodeScope.SelectionRingNode(
    state: AutoPlacementState,
    footprint: SelectionRing.Footprint,
) {
    if (footprint.radius <= 0f) return
    val stroke = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(io.github.sceneview.math.colorOf(1f, 1f, 1f, 0f))
    }
    // Declared before the rings' own lifecycles below: Compose disposes in reverse order, so
    // the renderables are gone before their material instances are.
    DisposableEffect(stroke) {
        onDispose {
            materialLoader.destroyMaterialInstance(stroke)
        }
    }
    val held = state.guide.held
    val rings = remember(engine, footprint) {
        SelectionRing.bands(footprint, held = false).map { band ->
            io.github.sceneview.node.TorusNode(
                engine = engine,
                majorRadius = band.radius,
                minorRadius = band.tube,
                // Lifted by its own thickness so it lies ON the surface instead of z-fighting the
                // shadow catcher that shares y = 0.
                center = Position(footprint.centerX, band.tube + SelectionRing.LIFT, footprint.centerZ),
                majorSegments = SelectionRing.MAJOR_SEGMENTS,
                minorSegments = SelectionRing.MINOR_SEGMENTS,
                materialInstance = stroke,
            ).apply {
                // Hidden until the fade below has run once: no one-frame flash when unselected.
                isVisible = false
                isTouchable = false
                isShadowCaster = false
                isShadowReceiver = false
            }
        }
    }
    val opacity = animateFloatAsState(
        targetValue = if (state.showsSelectionRing && state.guide.ring) 1f else 0f,
        animationSpec = tween(SelectionRing.FADE_MS),
        label = "selectionRing",
    )
    // Every animation frame goes straight to the materials, without recomposing: a read of
    // `opacity` inside a `SideEffect` is not tracked, so the fade would stop at its first frame
    // and a deselected ring would stay drawn.
    // Widen in place under the fingers: rebuilding the nodes would hide them for a frame.
    LaunchedEffect(rings, held) {
        SelectionRing.bands(footprint, held).zip(rings).forEach { (band, ring) ->
            ring.updateGeometry(
                majorRadius = band.radius,
                minorRadius = band.tube,
                center = Position(footprint.centerX, band.tube + SelectionRing.LIFT, footprint.centerZ),
            )
        }
        rings.firstOrNull()?.requestRender()
    }
    LaunchedEffect(rings, stroke) {
        snapshotFlow { opacity.value }.collect { value ->
            rings.forEach { it.isVisible = value > 0f }
            stroke.setColor(io.github.sceneview.math.colorOf(1f, 1f, 1f, SelectionRing.ALPHA * value))
        }
    }
    rings.forEach { key(it) { NodeLifecycle(it, null) } }
}

/** Geometry of the selection ring — pure, pinned in `ScaleSnapTest`. */
internal object SelectionRing {
    /** Peak opacity: present on any floor, never a solid white hoop. */
    const val ALPHA = 0.9f

    /** Fade in/out on (de)selection, milliseconds (`motion-fade` family). */
    const val FADE_MS = 180

    /** Clearance between the object's footprint and the ring, as a fraction of the radius. */
    const val MARGIN = 0.12f

    /** Lift above the surface, metres — clears the shadow catcher at y = 0. */
    const val LIFT = 0.001f

    const val MAJOR_SEGMENTS = 96
    const val MINOR_SEGMENTS = 8

    /** Ring centre on the surface plane (anchor X/Z) and radius, metres. */
    data class Footprint(val centerX: Float, val centerZ: Float, val radius: Float)

    /**
     * The circle on the surface plane (anchor X/Z — the floor, or the wall for a wall
     * placement, whose normal is the anchor's Y) that encloses every grounded bounds corner,
     * plus [MARGIN].
     */
    fun footprint(corners: List<Position>): Footprint {
        if (corners.isEmpty()) return Footprint(0f, 0f, 0f)
        val cx = (corners.minOf { it.x } + corners.maxOf { it.x }) / 2f
        val cz = (corners.minOf { it.z } + corners.maxOf { it.z }) / 2f
        val r = corners.maxOf { kotlin.math.hypot(it.x - cx, it.z - cz) }
        return Footprint(cx, cz, if (r.isFinite()) r * (1f + MARGIN) else 0f)
    }

    /** Tube radius: a hairline that stays visible on a mug and slim under a sofa. */
    fun tubeRadius(radius: Float): Float = (radius * 0.012f).coerceIn(0.0018f, 0.006f)

    /** The stroke under the fingers is this much wider (ARMV's held ring). */
    const val HELD_WIDTH = 1.4f

    /** A light stroke without a dark outline. */
    data class Band(val radius: Float, val tube: Float, val isStroke: Boolean)

    /** A white manipulation guide; no black edging that can read as a contact shadow. */
    fun bands(footprint: Footprint, held: Boolean): List<Band> {
        val tube = tubeRadius(footprint.radius) * if (held) HELD_WIDTH else 1f
        return listOf(Band(footprint.radius, tube, isStroke = true))
    }

}

/**
 * Surface-constrained procedural content using the same gestures and state as [AutoPlacementModel].
 * Author +Y up and +Z front. Put the bottom at y=0 and, for a wall, the back at z=0.
 * Size content before supplying it (demo preview: 0.3 m longest dimension). Each selectable
 * child must be editable with position/rotation/scale editing disabled so gestures reach the pivot.
 * [AutoPlacementState.moveBy], [AutoPlacementState.rotateBy] and [AutoPlacementState.scaleTo]
 * expose the same validated transforms to accessibility controls. Apply the content callback's
 * opacity to transparent materials: it fades from zero on placement and out on tracking loss
 * over 300 ms (it is 1 while the content is still loading, and hidden). The content also grows into place from 55 % (the same entrance as
 * [AutoPlacementModel]), scaled about the contact pivot so it never leaves the surface.
 */
@Composable
fun ARSceneScope.AutoPlacementNode(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (Int, Boolean, Boolean) -> Unit = { _, _, _ -> },
    content: @Composable io.github.sceneview.NodeScope.(opacity: Float) -> Unit,
) = PlacedNodeContent(placement, state, size = null, onInvalidMove, onScaleChanged, content)

/**
 * [AutoPlacementNode] for content of a known [size], in metres: width along X, height along Y,
 * depth along Z, the bottom at y = 0 and centred on X and Z (for a wall, the back at z = 0).
 * As with [AutoPlacementModel], SceneView draws the contact shadow
 * ([AutoPlacementState.showsContactShadow]) and the manipulation
 * ring ([AutoPlacementState.showsSelectionRing], shown when [AutoPlacementState.guide] says so),
 * and can hide the object while the phone is too close to its box, or inside ([AutoPlacementState.hidesWhenTooClose]).
 * Draw neither yourself. [content] may still be loading its model: shadow and dimensions wait
 * until it draws something. A node class of your own counts as drawn from the start.
 */
@Composable
fun ARSceneScope.AutoPlacementNode(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    size: Size,
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (Int, Boolean, Boolean) -> Unit = { _, _, _ -> },
    content: @Composable io.github.sceneview.NodeScope.(opacity: Float) -> Unit,
) = PlacedNodeContent(placement, state, size, onInvalidMove, onScaleChanged, content)

@Composable
private fun ARSceneScope.PlacedNodeContent(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    size: Size?,
    onInvalidMove: (Boolean) -> Unit,
    onScaleChanged: (Int, Boolean, Boolean) -> Unit,
    content: @Composable io.github.sceneview.NodeScope.(opacity: Float) -> Unit,
) {
    val opacity = rememberPlacementProgress(
        placement, state, tween(PlacementEntrance.EXIT_MS), tween(PlacementEntrance.EXIT_MS),
    )
    val presence = animatePlacementPresence(state)
    val entrance = rememberPlacementEntrance(placement, state)
    AutomaticPlacementPivot(placement, state, onInvalidMove, onScaleChanged,
        visibleDuringFade = opacity.value > 0f || entrance.value > 0f) {
        val rotation = if (placement.isWall) Rotation(x = -90f) else Rotation()
        val corners = remember(size, placement.isWall) { size?.let { sizedContentCorners(it, rotation) } }
        val pivot = parentNode
        Node(
            rotation = rotation,
            scale = Scale(PlacementEntrance.scaleFraction(entrance.value)),
            // Opaque content ignores the opacity it is given.
            isVisible = presence.value > 0f && !state.isContentPending,
        ) {
            content(placedContentOpacity(state.phase, state.isContentPending, opacity.value) * presence.value)
            PlacementProbe(engine, state, frame = pivot, corners = corners, content = parentNode)
        }
        if (corners != null && !state.isContentPending) {
            val groundContacts = this@PlacedNodeContent.groundContacts
            Node(
                scale = Scale(PlacementEntrance.scaleFraction(entrance.value)),
                isVisible = presence.value > 0f,
            ) {
                val surface = parentNode
                PlacementFootprint(state, corners, placement.isWall, groundContacts) { surface }
            }
        }
    }
}

/**
 * The eight corners of content of [size] (bottom at y = 0, centred on X and Z) turned by
 * [rotation], in the pivot's frame: the surface frame, +Y its normal.
 */
internal fun sizedContentCorners(size: Size, rotation: Rotation): List<Position> {
    val q = rotation.toQuaternion()
    return buildList {
        for (x in listOf(-0.5f, 0.5f)) for (y in listOf(0f, 1f)) for (z in listOf(-0.5f, 0.5f)) {
            add(q * Position(x * size.x, y * size.y, z * size.z))
        }
    }
}

@Composable
private fun ARSceneScope.AutomaticPlacementPivot(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    onInvalidMove: (Boolean) -> Unit,
    onScaleChanged: (Int, Boolean, Boolean) -> Unit,
    visibleDuringFade: Boolean? = null,
    wallModel: Boolean = false,
    content: @Composable io.github.sceneview.NodeScope.() -> Unit,
) {
    val invalidMove by rememberUpdatedState(onInvalidMove)
    val scaleChanged by rememberUpdatedState(onScaleChanged)
    val root = remember(engine, placement) {
        var wasInvalid = false
        AutomaticAnchorNode(engine, placement, state) { invalid ->
            // One tick when the move turns invalid, not one per rejected drag frame.
            if (invalid && !wasInvalid) state.gestureHapticSink?.invoke(ARHapticEvent.InvalidMove)
            wasInvalid = invalid
            invalidMove(invalid)
        }
    }
    val visible = state.phase == PlacementPhase.PLACED || state.phase == PlacementPhase.ADJUSTING
    SideEffect {
        root.visibleTrackingStates = if (visibleDuringFade != null) TrackingState.values().toSet()
            else setOf(TrackingState.TRACKING)
        root.isVisible = visibleDuringFade ?: visible
    }
    NodeLifecycle(root) {
        val pivot = remember(engine, placement) { object : io.github.sceneview.node.Node(engine) {
            // The pivot turns about the surface normal. The model below it has a fixed
            // quarter turn and never receives the edit.
            val feedback = if (wallModel) NodeEditingFeedbackState(this, scaleBaseline = 1f) else null

            /**
             * The logical scale; [scale] only differs from it during the 100 % rebound and
             * the animated double-tap resize.
             */
            var logicalScale = 1f
            private var rebound: Boolean? = null // fromAbove, while a rebound is pending or running
            private var reboundStartNanos = 0L

            /** The last size the user pinched to away from 100 % — what a double-tap restores. */
            var rememberedScale: Float? = null

            /**
             * This pinch opened an adjustment. The detector ends a pinch on the node it began
             * on even when the begin was refused, so only a pinch that opened one closes one.
             */
            var pinching = false

            /** This twist opened an adjustment — same rule as [pinching]. */
            var rotating = false

            /** Visual scale the double-tap animation started from, `null` when none runs. */
            private var tweenFrom: Float? = null
            private var tweenStartNanos = 0L

            fun startRebound(fromAbove: Boolean) {
                tweenFrom = null
                rebound = fromAbove
                reboundStartNanos = 0L
            }

            fun cancelRebound() {
                rebound = null
                // Any running double-tap tween lands where it was going, so a pinch that
                // starts mid-animation grabs the object at its logical size.
                if (tweenFrom != null) {
                    tweenFrom = null
                    scale = Scale(logicalScale)
                }
            }

            /** Animates the visual scale to [target] (already written to [logicalScale]). */
            fun animateTo(target: Float) {
                rebound = null
                tweenFrom = scale.x
                tweenStartNanos = 0L
                logicalScale = target
            }

            override val isFrameActive: Boolean
                get() = rebound != null || tweenFrom != null || super.isFrameActive

            override fun onFrame(frameTimeNanos: Long) {
                super.onFrame(frameTimeNanos)
                tweenFrom?.let { from ->
                    if (tweenStartNanos == 0L) tweenStartNanos = frameTimeNanos
                    val elapsedMs = (frameTimeNanos - tweenStartNanos) / 1_000_000f
                    scale = Scale(ScaleSnap.doubleTapProgress(from, logicalScale, elapsedMs))
                    if (elapsedMs >= ScaleSnap.DOUBLE_TAP_MS) tweenFrom = null
                    return
                }
                val fromAbove = rebound ?: return
                if (reboundStartNanos == 0L) reboundStartNanos = frameTimeNanos
                val elapsedMs = (frameTimeNanos - reboundStartNanos) / 1_000_000f
                if (elapsedMs >= ScaleSnap.REBOUND_MS) {
                    rebound = null
                    scale = Scale(logicalScale)
                } else {
                    scale = Scale(logicalScale * ScaleSnap.rebound(elapsedMs, fromAbove))
                }
            }

            override fun onRotateEnd(detector: RotateGestureDetector, e: MotionEvent) {
                super.onRotateEnd(detector, e)
                if (rotating) {
                    rotating = false
                    state.endAdjustment()
                }
            }
            override fun onScaleEnd(detector: ScaleGestureDetector, e: MotionEvent) {
                super.onScaleEnd(detector, e)
                if (pinching) {
                    pinching = false
                    state.endAdjustment()
                }
            }
        }.apply {
            isEditable = true
            isPositionEditable = false
            editableScaleRange = state.usableScaleRange
            onRotateBegin = { _, _ ->
                rotating = state.beginAdjustment()
                rotating
            }
            // The pinch is measured against the moment two fingers landed — the scale then,
            // times the span ratio since — never accumulated event by event: 1:1 with the
            // fingers (Scene Viewer / Quick Look / the iOS controller), path-independent, and
            // immune to whether the detector's factor is per-event or cumulative.
            var pinchStartScale = 1f
            var pinchStartSpan = 0f
            onScaleBegin = { detector, _ ->
                if (!state.allowsScaling) {
                    // Real size is locked: keep the pinch (refusing it would hand it to the
                    // anchor, which would resize instead) and do nothing with it.
                    pinching = false
                    true
                } else {
                    cancelRebound()
                    editableScaleRange = state.usableScaleRange
                    pinchStartScale = logicalScale
                    pinchStartSpan = detector.currentSpan
                    pinching = state.beginAdjustment()
                    pinching
                }
            }
            onRotate = { _, _, _ -> rotating && state.isAdjusting }
            onScale = { detector, _, _ ->
                // Locking real size mid-pinch stops it at once, not at the next pinch. Once the
                // fingers left, a glide has no span to measure: the object keeps the size they gave.
                if (pinching && detector.isInProgress && state.allowsScaling && state.isAdjusting) {
                    val previous = logicalScale
                    val range = state.usableScaleRange
                    val rawScale = ScaleSnap.pinchRaw(pinchStartScale, pinchStartSpan, detector.currentSpan)
                        .coerceIn(range.start, range.endInclusive)
                    val step = ScaleSnap.step(previous, rawScale, range)
                    logicalScale = step.displayed
                    if (step.enteredSnap) {
                        startRebound(fromAbove = previous > 1f)
                        state.gestureHapticSink?.invoke(ARHapticEvent.ScaleSnapped)
                    } else if (!step.snapped) {
                        cancelRebound()
                        scale = Scale(step.displayed)
                    }
                    if (step.enteredLimit) state.gestureHapticSink?.invoke(ARHapticEvent.LimitReached)
                    if (!step.snapped) rememberedScale = step.displayed
                    state.scaleFactor = step.displayed
                    // This handler applies the snapped scale itself and consumes the default edit.
                    feedback?.onScaleEdited(
                        this, NodeScaleEdit(step.displayed / previous, Scale(step.displayed), true, null),
                    )
                    scaleChanged((step.displayed * 100).roundToInt(), step.snapped, step.enteredSnap)
                }
                false
            }
        } }
        DisposableEffect(pivot, state) {
            pivot.feedback?.let(pivot::addEditingListener)
            placement.anchorNode = root
            state.moveAction = { x, y ->
                // Every refused button press is felt, not only the first one (throttled per event).
                root.moveBy(x, y).also { if (!it) state.gestureHapticSink?.invoke(ARHapticEvent.InvalidMove) }
            }
            state.rotateAction = { pivot.quaternion *= Rotation(y = it).toQuaternion() }
            state.scaleAction = {
                val previous = pivot.logicalScale
                pivot.cancelRebound()
                // Keep the double-tap toggle coherent with the read-out's tap-to-100 % and
                // the accessibility slider: the size left behind is the size a double-tap
                // brings back.
                if (it != 1f) pivot.rememberedScale = it else if (previous != 1f) pivot.rememberedScale = previous
                pivot.logicalScale = it
                pivot.scale = Scale(it)
                state.scaleFactor = it
                val crossed = (previous < 1f && it >= 1f) || (previous > 1f && it <= 1f)
                if (crossed) state.gestureHapticSink?.invoke(ARHapticEvent.ScaleSnapped)
                val range = state.usableScaleRange
                if (ScaleSnap.isAtLimit(it, range) && !ScaleSnap.isAtLimit(previous, range)) {
                    state.gestureHapticSink?.invoke(ARHapticEvent.LimitReached)
                }
                scaleChanged((it * 100).roundToInt(), it == 1f, crossed)
            }
            state.scaleToggleAction = {
                val previous = pivot.logicalScale
                val target = ScaleSnap.doubleTapTarget(previous, pivot.rememberedScale, state.usableScaleRange)
                if (target == null) {
                    // Nothing to toggle: acknowledge the tap with the 100 % rebound.
                    pivot.startRebound(fromAbove = false)
                } else {
                    if (target == 1f) pivot.rememberedScale = previous
                    pivot.animateTo(target)
                    state.scaleFactor = target
                    if (target == 1f) state.gestureHapticSink?.invoke(ARHapticEvent.ScaleSnapped)
                    scaleChanged((target * 100).roundToInt(), target == 1f, target == 1f)
                }
            }
            // Gestures begun on empty space edit this object (twist, pinch; a drag bubbles to the anchor).
            state.editTarget = pivot
            onDispose {
                pivot.feedback?.let(pivot::removeEditingListener)
                if (placement.anchorNode === root) placement.anchorNode = null
                if (state.editTarget === pivot) state.editTarget = null
                state.moveAction = null
                state.rotateAction = null
                state.scaleAction = null
                state.scaleToggleAction = null
            }
        }
        // Locking the size brings an already-resized object back to real size.
        LaunchedEffect(pivot, state.allowsScaling) {
            if (!state.allowsScaling && pivot.logicalScale != 1f) {
                pivot.rememberedScale = null
                pivot.animateTo(1f)
                state.scaleFactor = 1f
                scaleChanged(100, true, false)
            }
        }
        NodeLifecycle(pivot, content)
        pivot.feedback?.let { feedback ->
            if (visible && state.showsSelectionRing) {
                val selected = state.guide.ring
                pivot.collisionSystem?.view?.let { view ->
                    NodeEditingOverlay(feedback, view, Modifier.fillMaxSize(), selected = selected)
                }
            }
        }
    }
}

/**
 * Entrance progress (0 = hidden, 1 = settled) of a placement: runs up over
 * [PlacementEntrance.DURATION_MS] when the object becomes visible (placed, or re-tracked)
 * and back down over [PlacementEntrance.EXIT_MS] when tracking is lost.
 */
@Composable
private fun rememberPlacementEntrance(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
): Animatable<Float, *> = rememberPlacementProgress(
    placement, state,
    enter = tween(PlacementEntrance.DURATION_MS, easing = LinearEasing),
    exit = tween(PlacementEntrance.EXIT_MS, easing = LinearEasing),
)

/**
 * The opacity content receives. Content may compose its model only above 0, so it gets `1` while
 * the model loads and until its entrance starts: the pivot is hidden then, nothing shows early.
 * A single 0 in between would unload the model it has just loaded.
 */
internal fun placedContentOpacity(phase: PlacementPhase, pending: Boolean, opacity: Float): Float {
    val shown = phase == PlacementPhase.PLACED || phase == PlacementPhase.ADJUSTING
    return if (pending || (shown && opacity == 0f)) 1f else opacity
}

/** `0..1` with the object's visibility. Content that starts drawing late plays its entrance then. */
@Composable
private fun rememberPlacementProgress(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    enter: AnimationSpec<Float>,
    exit: AnimationSpec<Float>,
): Animatable<Float, *> {
    val progress = remember(placement) { Animatable(0f) }
    val visible = state.phase == PlacementPhase.PLACED || state.phase == PlacementPhase.ADJUSTING
    val pending = state.isContentPending
    LaunchedEffect(progress, visible, pending) {
        // Held at 0 while there is nothing to show, so a model that loads late never flashes at
        // full size before its entrance.
        if (pending) progress.snapTo(0f)
        else progress.animateTo(if (visible) 1f else 0f, if (visible) enter else exit)
    }
    return progress
}

/**
 * The "grows into place" entrance of a freshly placed object (`motion-placement-entrance`
 * in `DESIGN.md`). A model that appears at full size on the frame its anchor lands reads as
 * a glitch; Scene Viewer, IKEA Place and Reality Composer all ease it up from a smaller scale
 * over about a quarter of a second — short enough to feel instant, long enough to register.
 */
internal object PlacementEntrance {

    /** Duration of the scale-in, milliseconds. */
    const val DURATION_MS = 260

    /** Duration of the shrink/fade-out on tracking loss (`motion-fade`). */
    const val EXIT_MS = 300

    /** Scale fraction the object starts at — deliberately not 0, which reads as a flicker. */
    const val START_FRACTION = 0.55f

    /**
     * Eased scale fraction at animation [progress] (`0..1`). Cubic ease-out: fast out of the
     * gate, settling without overshoot — an overshoot on a *physical-scale* object reads as
     * the object being the wrong size, not as bounce.
     */
    fun scaleFraction(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
        return START_FRACTION + (1f - START_FRACTION) * eased
    }
}

/**
 * What a finished one-finger drag does to the placement (#4731). The move detector ends a drag
 * when the finger lifts, and also when a second finger lands — whether or not the drag had begun.
 */
internal enum class DragEnd {
    /** The drag never began: nothing to commit, no adjustment to close. */
    NONE,

    /** The object stays where it was dragged, on a new anchor. */
    COMMIT,

    /**
     * A second finger landed right after the first one started sliding: a pinch or twist is
     * starting, not a move, and the object goes back on its anchor.
     */
    REVERT;

    companion object {
        /** A drag at most this long when a second finger lands is the start of a pinch or twist. */
        const val SLIP_MAX_MS = 300L

        /** ...and one that carried the object at most this far, metres. */
        const val SLIP_MAX_M = 0.05f

        /**
         * [began]: the drag opened an adjustment. [pointerCount]: fingers down as it ends.
         * [elapsedMs] and [travelM]: how long it lasted and how far it carried the object. A real
         * move followed by a two-finger twist is committed like any other.
         */
        fun of(began: Boolean, pointerCount: Int, elapsedMs: Long, travelM: Float): DragEnd = when {
            !began -> NONE
            pointerCount > 1 && elapsedMs <= SLIP_MAX_MS && travelM <= SLIP_MAX_M -> REVERT
            else -> COMMIT
        }
    }
}

/** Bounds are already rotated into the anchor frame before grounding. */
internal fun automaticPlacementOffset(corners: List<Position>, wall: Boolean): Position = Position(
    -(corners.minOf { it.x } + corners.maxOf { it.x }) / 2f,
    -corners.minOf { it.y },
    if (wall) -corners.maxOf { it.z } else -(corners.minOf { it.z } + corners.maxOf { it.z }) / 2f,
)

private fun visiblePlacementPoint(
    frame: Frame,
    pose: Pose,
    maxDistance: Float = UsableSurfacePolicy.MAX_DISTANCE_M,
): Boolean {
    if (frame.camera.trackingState != TrackingState.TRACKING) return false
    val camera = frame.camera.pose
    val distance = ViewportProjection.distance(pose.tx(), pose.ty(), pose.tz(), camera.tx(), camera.ty(), camera.tz())
    if (distance !in UsableSurfacePolicy.MIN_DISTANCE_M..maxDistance) return false
    val view = FloatArray(16).also { frame.camera.getViewMatrix(it, 0) }
    val projection = FloatArray(16).also { frame.camera.getProjectionMatrix(it, 0, 0.1f, 100f) }
    return ViewportProjection.project(ViewportProjection.multiply(projection, view),
        pose.tx(), pose.ty(), pose.tz())?.isInsideViewport == true
}

/**
 * Height heuristic for a host that has explicitly enabled off-polygon floor dragging. The
 * object must sit on the lowest tracked upward-facing plane ([floorY]), and the camera
 * ([cameraY]) must be at least [FLOOR_BELOW_CAMERA_M] above it. Height alone cannot prove that
 * the plane is a floor, so [AutoPlacementState.allowsOffPolygonFloorDrag] remains the policy gate.
 */
internal fun standsOnFloor(objectY: Float, floorY: Float?, cameraY: Float?): Boolean =
    floorY != null && cameraY != null && objectY - floorY <= SEAM_FLOOR_TOLERANCE_M &&
        cameraY - objectY >= FLOOR_BELOW_CAMERA_M

/** Ambiguous floor inference stays polygon-bound unless the host explicitly accepts it. */
internal fun canDragOffPolygon(
    allowed: Boolean,
    objectY: Float,
    floorY: Float?,
    cameraY: Float?,
): Boolean = allowed && standsOnFloor(objectY, floorY, cameraY)

/**
 * A phone held by someone standing is 1.1–1.4 m above the floor and 0.4–0.9 m above a
 * 0.75 m table (the demo's room dollhouse uses the same split).
 */
internal const val FLOOR_BELOW_CAMERA_M = 1.0f

/**
 * How far a floor drag may carry the object: 5 m, as ARMV (model-viewer's WebXR drag allows 10).
 * The first automatic placement keeps [UsableSurfacePolicy.MAX_DISTANCE_M], where an error the
 * user cannot see is the risk; a drag is under the user's eye and finger.
 */
internal const val MAX_DRAG_DISTANCE_M = 5f

private val AutoPlacementResult.source: PlacementSource
    get() = if (trackable == null) PlacementSource.ESTIMATED else PlacementSource.SURFACE

/**
 * Freeze the height test for one drag, including a commit after tracking recovers. Crouching
 * cannot shorten the range mid-gesture. A move onto another surface still uses its own height.
 */
internal class DragRange(state: AutoPlacementState, isWall: Boolean) {
    private val allowed = !isWall && state.allowsOffPolygonFloorDrag
    private val floorY = state.floorHeight
    private val cameraY = state.cameraHeight

    fun allowsOffPolygon(y: Float) = canDragOffPolygon(allowed, y, floorY, cameraY)

    fun distanceLimit(y: Float) =
        if (allowsOffPolygon(y)) MAX_DRAG_DISTANCE_M else UsableSurfacePolicy.MAX_DISTANCE_M
}

/** Keeps the logical anchor alive while dragging; only a valid finished move replaces it. */
internal class AutomaticAnchorNode(
    engine: Engine,
    private val placement: AutoPlacementResult,
    private val state: AutoPlacementState,
    private val invalidMove: (Boolean) -> Unit,
) : AnchorNode(engine, placement.anchor) {
    private var offset: FloatArray? = null
    private var pending: AutoPlacementCandidate? = null
    var interruptedMove = false
        private set
    private val moveRetry = AnchorRetryPolicy(AnchorRetryPolicy.RELOCATION_ATTEMPTS)

    /** This drag opened an adjustment: only a drag that did closes one ([DragEnd]). */
    private var dragging = false

    /** When this drag began, `MotionEvent.eventTime`. */
    private var dragStartMs = 0L

    private var dragRange = DragRange(state, placement.isWall)

    init {
        isEditable = true
        instantPlacement = placement.instantPlacement
    }

    private fun cancelAutomaticMove() {
        val wasDragging = dragging
        pending = null
        offset = null
        dragging = false
        dragStartMs = 0L
        interruptedMove = false
        moveRetry.reset()
        updateAnchorPose = true
        if (wasDragging) state.endAdjustment()
        invalidMove(false)
    }

    internal override fun releaseSessionAnchor() {
        try {
            cancelAutomaticMove()
        } finally {
            super.releaseSessionAnchor()
        }
    }

    /** A new anchor at the same spot. Unlike [recenter], a drag waiting for an anchor still lands. */
    fun reanchor(next: AutoPlacementResult) {
        val held = pose
        adopt(next)
        if (interruptedMove) pose = held
    }

    fun recenter(next: AutoPlacementResult) {
        adopt(next)
        cancelAutomaticMove()
    }

    /** Accessibility moves obey the same polygon/range/anchor checks as a drag. */
    fun moveBy(x: Float, y: Float): Boolean {
        val frame = frame ?: return false
        if (!isTracking(frame)) return false
        val tangent = pose.rotateVector(floatArrayOf(x, 0f, if (placement.isWall) -y else y))
        val target = translated(pose, tangent)
        // Same floor policy as a drag: on the floor it may leave the polygon and reach 5 m.
        dragRange = DragRange(state, placement.isWall)
        val candidate = AutoPlacementCandidate(
            placement.trackable, target, placement.kind, dragRange.allowsOffPolygon(target.ty()),
        )
        if (!candidate.accepts(target) || !visiblePlacementPoint(frame, target, dragDistanceLimit(candidate))) {
            invalidMove(true)
            return false
        }
        pending = candidate
        val committed = commitMove()
        if (!committed) pending = null
        invalidMove(!committed)
        return committed
    }

    override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent): Boolean {
        val grab = grabOffset(e) ?: return false
        if (!state.beginAdjustment()) return false
        dragging = true
        dragStartMs = e.eventTime
        dragRange = DragRange(state, placement.isWall)
        offset = floatArrayOf(grab.x, grab.y, grab.z)
        pending = null
        interruptedMove = false
        moveRetry.reset()
        updateAnchorPose = false
        return true
    }

    internal override fun moveToHit(detector: MoveGestureDetector, e: MotionEvent, release: Pose?): Boolean {
        if (!state.isAdjusting) return false
        val frame = frame ?: return false
        // Same stale-frame case as PoseNode.onMove: a paused session throws from hitTest.
        val hits = arSessionGuarded("AutoPlacement onMove", null) { dragHits(frame, e) } ?: return false
        val candidate = if (placement.isWall) {
            // Nearest wall under the finger — plane, extended plane or depth hit — and, on a plain
            // wall with none of those, the wall the object already stands on (#4070).
            hits.firstNotNullOfOrNull { hit -> wallHitKind(hit)?.let { hit to it } }
                ?.let { (hit, kind) -> hitCandidate(frame, hit, kind, wallNormalOf(hit)) }
                ?: slideAlongWall(e)
        } else {
            // Every surface under the finger, nearest first: the grab offset can carry the object
            // past a table's edge while the finger is still on it, onto the floor hit behind.
            hits.asSequence().filter {
                val plane = it.trackable as? Plane
                plane != null && plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING && plane.subsumedBy == null &&
                    plane.trackingState == TrackingState.TRACKING && plane.isPoseInPolygon(it.hitPose) &&
                    it.distance in UsableSurfacePolicy.MIN_DISTANCE_M..dragDistanceLimit(it.hitPose)
            }.map { hitCandidate(frame, it, null, (it.trackable as Plane).centerPose.getTransformedAxis(1, 1f)) }
                .firstOrNull {
                    it.accepts(it.pose) && visiblePlacementPoint(frame, it.pose, dragDistanceLimit(it))
                }
                // An estimated floor has no polygon. A tracked support must still qualify as a floor.
                ?: slideAlongWall(e, offPolygonFloor = true)
                    ?.takeIf { it.trackable == null || dragRange.allowsOffPolygon(pose.ty()) }
        }
        if (candidate == null || !candidate.accepts(candidate.pose) ||
            !visiblePlacementPoint(frame, candidate.pose, dragDistanceLimit(candidate))
        ) {
            if (release == null) invalidMove(true)
            return false
        }
        if (release != null) {
            if (!release.sharesSurfaceWith(candidate.pose)) return false
            if (!placement.isWall && hits.hasDepthAbove(release.ty())) return false
        }
        if (!super.onMove(detector, e, candidate.pose)) return false
        pending = candidate
        invalidMove(false)
        return true
    }

    override fun onMoveEnd(detector: MoveGestureDetector, e: MotionEvent) {
        // Gesture delivery can outlive the session (or the node itself). Check Java-side
        // lifetime state before reading the anchor's native pose, even for a pending drag.
        if (isDestroyed || frame == null ||
            (session as? io.github.sceneview.ar.arcore.ARSession)?.isClosed == true
        ) {
            cancelAutomaticMove()
            return
        }
        if (!dragging) return
        val target = pending?.pose
        val origin = anchor.pose
        val travel = if (target == null) 0f else ViewportProjection.distance(
            target.tx(), target.ty(), target.tz(), origin.tx(), origin.ty(), origin.tz(),
        )
        when (DragEnd.of(dragging, e.pointerCount, e.eventTime - dragStartMs, travel)) {
            // The detector also ends a drag it never began — a second finger landing before the
            // first one travelled: that drag opened no adjustment, so it closes none (closing
            // one would end the pinch the two fingers are starting).
            DragEnd.NONE -> return
            DragEnd.COMMIT -> if (state.isAdjusting && !commitMove() && pending != null) {
                interruptedMove = true
                moveRetry.failed(SystemClock.uptimeMillis())
            }
            // A second finger landing right after the first started sliding is a pinch or a
            // twist starting (#4731): the few pixels the first finger slid are not a move.
            // Committed, each pinch walked the object a few centimetres away from where it was
            // set down. Back on its anchor instead.
            DragEnd.REVERT -> {
                pending = null
                interruptedMove = false
                if (trackingState == TrackingState.TRACKING) pose = anchor.pose
            }
        }
        dragging = false
        if (!interruptedMove) {
            updateAnchorPose = true
            pending = null
        }
        offset = null
        invalidMove(false)
        state.endAdjustment()
    }

    /**
     * The drag target on [hit]'s surface: the grab offset projected into the surface (so the
     * object never leaves it), oriented against the wall when [kind] is one.
     */
    private fun hitCandidate(
        frame: Frame,
        hit: HitResult,
        kind: WallHitKind?,
        normal: FloatArray,
    ): AutoPlacementCandidate {
        val delta = offset ?: floatArrayOf(
            pose.tx() - hit.hitPose.tx(),
            pose.ty() - hit.hitPose.ty(),
            pose.tz() - hit.hitPose.tz(),
        ).also { offset = it }
        val tangent = wallTangentOffset(
            Position(delta[0], delta[1], delta[2]),
            Float3(normal[0], normal[1], normal[2]),
        )
        val target = orientedPlacementPose(
            translated(hit.hitPose, floatArrayOf(tangent.x, tangent.y, tangent.z)),
            if (kind != null) normal else null, frame.camera.pose,
        )
        return AutoPlacementCandidate(hit.trackable, target, kind)
    }

    /**
     * The finger's ray against the wall the object stands on, treated as infinite — the only
     * drag target on a plain wall that yields no plane and no depth hit under the finger.
     */
    private fun slideAlongWall(e: MotionEvent, offPolygonFloor: Boolean = false): AutoPlacementCandidate? {
        val ray = collisionSystem?.view?.screenToRay(e.x, e.y) ?: return null
        val axis = pose.getTransformedAxis(1, 1f)
        val normal = Float3(axis[0], axis[1], axis[2])
        val contact = Position(pose.tx(), pose.ty(), pose.tz())
        // wallGrabOffset returns contact - rayHit: the ray's hit on the wall is contact - that.
        val toRay = wallGrabOffset(contact, normal, ray.origin, ray.direction) ?: return null
        // First drag frame: keep the finger's grab point under the finger, no jump.
        val grab = offset?.let { Position(it[0], it[1], it[2]) }
            ?: toRay.also { offset = floatArrayOf(it.x, it.y, it.z) }
        val tangent = wallTangentOffset(grab, normal)
        val target = contact - toRay + tangent
        // A floor slide anchors to the plane this drag last stood on (a drag from a table onto
        // the floor and past it belongs to the floor), not to the plane the gesture began on.
        val surface = pending?.takeIf { offPolygonFloor && it.kind == null }?.trackable ?: placement.trackable
        return AutoPlacementCandidate(
            surface,
            Pose(floatArrayOf(target.x, target.y, target.z), pose.rotationQuaternion),
            placement.kind,
            offPolygonFloor,
        )
    }

    /** Where the finger grabbed the node against its own contact plane, null when unusable. */
    private fun grabOffset(e: MotionEvent): Position? {
        val frame = frame ?: return null
        if (!isTracking(frame)) return null
        val ray = collisionSystem?.view?.screenToRay(e.x, e.y) ?: return null
        val axis = pose.getTransformedAxis(1, 1f)
        return wallGrabOffset(
            Position(pose.tx(), pose.ty(), pose.tz()),
            Float3(axis[0], axis[1], axis[2]), ray.origin, ray.direction,
        )
    }

    /** A tracked hit uses its own height, even when the drag began on an estimated floor. */
    private fun dragDistanceLimit(target: Pose) = dragRange.distanceLimit(target.ty())

    private fun dragDistanceLimit(candidate: AutoPlacementCandidate) =
        if (candidate.trackable == null && !placement.isWall) MAX_DRAG_DISTANCE_M else dragDistanceLimit(candidate.pose)

    private fun isTracking(frame: Frame) =
        frame.camera.trackingState == TrackingState.TRACKING &&
            trackingState == TrackingState.TRACKING

    /** [source] shifted by [delta] in world space, keeping this node's authored rotation. */
    private fun translated(source: Pose, delta: FloatArray) = Pose(
        floatArrayOf(source.tx() + delta[0], source.ty() + delta[1], source.tz() + delta[2]),
        pose.rotationQuaternion,
    )

    private fun commitMove(): Boolean {
        val candidate = pending ?: return false
        val frame = frame ?: return false
        if (trackingState != TrackingState.TRACKING ||
            !visiblePlacementPoint(frame, candidate.pose, dragDistanceLimit(candidate))
        ) return false
        val next = candidate.createAnchor(session) ?: return false
        // A world move keeps the guessed height, but the old point measures the old location.
        if (next.trackable == null) next.estimateTarget = placement.estimateTarget
        adopt(next)
        pending = null
        moveRetry.reset()
        return true
    }

    private fun adopt(next: AutoPlacementResult) {
        anchor = next.anchor
        instantPlacement = next.instantPlacement
        placement.replaceAnchor(next, state)
    }

    override fun update(session: Session, frame: Frame) {
        val anchorState = if (frame.camera.trackingState == TrackingState.TRACKING) trackingState else null
        if (anchorState != TrackingState.TRACKING) {
            if (!updateAnchorPose) {
                // Freeze the last valid drag pose without replacing the logical anchor.
                interruptedMove = pending != null
                dragging = false
                offset = null
                state.endAdjustment()
                if (!interruptedMove) updateAnchorPose = true
            }
            // A still-tracking anchor must not move the content while the camera is limited.
            // Keep the frozen pose available for the opacity fade, including anchor loss.
            val followAnchor = updateAnchorPose
            updateAnchorPose = false
            super.update(session, frame)
            updateAnchorPose = followAnchor
            return
        }
        super.update(session, frame)
        if (interruptedMove && !dragging) retryMove(SystemClock.uptimeMillis())
    }

    private fun retryMove(now: Long) {
        if (!moveRetry.isDue(now)) return
        if (commitMove()) {
            interruptedMove = false
            updateAnchorPose = true
        } else {
            moveRetry.failed(now)
            if (moveRetry.isExhausted) {
                interruptedMove = false
                pending = null
                updateAnchorPose = true
                pose = anchor.pose
            }
        }
    }
}
