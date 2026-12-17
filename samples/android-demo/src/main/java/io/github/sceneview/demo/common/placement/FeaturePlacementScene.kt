package io.github.sceneview.demo.common.placement

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Engine
import com.google.ar.core.*
import io.github.sceneview.ar.*
import io.github.sceneview.ar.arcore.distanceTo
import io.github.sceneview.ar.camera.ARCameraStream
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.demo.demos.internal.FeaturePlacementSessionState
import io.github.sceneview.demo.demos.internal.onFailure
import io.github.sceneview.node.Node
import io.github.sceneview.rememberOnGestureListener
import java.io.File
import kotlin.math.abs

/** App adapter for feature sessions that need configuration hooks unavailable on AutoPlacementScene.
 * The SDK still owns candidate validation, state transitions and manipulation; no tap places content.
 *
 * [groundShadows] catches cast shadows on the object's supporting plane. Models with a
 * procedural contact shadow disable this receiver (#4957).
 */
@Composable
internal fun FeaturePlacementScene(
    assetReady: Boolean,
    state: AutoPlacementState,
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    modifier: Modifier = Modifier,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    playbackDataset: File? = null,
    sessionConfiguration: (Session, Config) -> Unit = { _, _ -> },
    onSessionCreated: (Session) -> Unit = {},
    onSessionResumed: (Session) -> Unit = {},
    onSessionUpdated: (Session, Frame) -> Unit = { _, _ -> },
    onSessionFailed: (Exception) -> Unit = {},
    onSessionFailure: (ARSessionFailure) -> Unit = {},
    onARCoreAvailability: (ARCoreAvailability?) -> Unit = {},
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? =
        { ARCoreAvailabilityOverlay(it) },
    onTrackingFailureChanged: (TrackingFailureReason?) -> Unit = {},
    onPlaced: (AutoPlacementResult) -> Unit = {},
    groundShadows: Boolean = true,
    content: @Composable ARSceneScope.(AutoPlacementResult?) -> Unit,
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val sessionState = remember(state) { FeaturePlacementSessionState<AutoPlacementResult, Plane>() }
    var placement by sessionState::placement
    var shadowPlane by sessionState::shadowPlane
    val drag = remember(placement) { GroundShadowDrag() }
    val ready by rememberUpdatedState(assetReady)
    LaunchedEffect(state, assetReady) {
        if (assetReady) state.requestPlacement() else state.withdrawRequest()
    }
    LaunchedEffect(state, state.hasPlacement) {
        // Feature sessions own their anchors too: Reset must work while AR frames are paused.
        if (!state.hasPlacement) {
            placement?.anchor?.detach()
            placement = null
            shadowPlane = null
        }
    }
    DisposableEffect(state) {
        onDispose {
            sessionState.placement?.anchor?.detach()
            state.dismiss()
        }
    }
    ARSceneView(
        lifecycle = rememberHostLifecycle(),
        modifier = modifier.onSizeChanged { viewport = it },
        engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
        cameraStream = cameraStream, playbackDataset = playbackDataset,
        planeRenderer = false,
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
        instantPlacementMode = Config.InstantPlacementMode.DISABLED,
        sessionConfiguration = sessionConfiguration,
        onSessionCreated = onSessionCreated,
        onSessionResumed = { session ->
            state.cameraResumed()
            onSessionResumed(session)
        },
        onSessionFailed = { state.cameraFailed(); onSessionFailed(it) },
        onSessionFailure = { failure ->
            if (sessionState.onFailure(failure)) state.resetPlacement(SystemClock.uptimeMillis())
            onSessionFailure(failure)
        },
        onARCoreAvailability = onARCoreAvailability,
        arCoreAvailabilityOverlay = arCoreAvailabilityOverlay,
        onTrackingFailureChanged = onTrackingFailureChanged,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node ->
                if (node == null) state.deselectPlacement() else state.selectPlacement()
            },
            onDoubleTap = { _, node -> if (node != null) state.toggleBaseScale() },
            onMoveBegin = { _, _, node ->
                if (groundShadows) {
                    val anchor = node.placementAnchor(placement)
                    drag.begin { anchor?.takeIf { !it.isDestroyed && !it.updateAnchorPose }?.pose }
                }
            },
            onMoveEnd = { _, _, _ -> drag.end() },
        ),
        onSessionUpdated = { session, frame ->
            onSessionUpdated(session, frame)
            if (!state.hasPlacement && placement != null) {
                placement?.anchor?.detach()
                placement = null
            }
            val candidate = if (ready && state.wantsSurface) {
                val tracked = session.getAllTrackables(Plane::class.java)
                    .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                findAutoPlacementSurface(frame, tracked, viewport.width, viewport.height)
            } else null
            val effect = state.onFrame(
                FrameInput(SystemClock.uptimeMillis(), frame.camera.trackingState == TrackingState.TRACKING,
                    candidate != null, placement?.anchor?.trackingState?.let { it == TrackingState.TRACKING }),
                commit = { candidate?.createAnchor()?.let { placement = it; true } ?: false },
            )
            if (!state.isAdjusting) drag.end()
            shadowPlane = selectGroundShadowPlane(
                groundShadows = groundShadows,
                phase = state.phase,
                supportingPlane = placement?.planeOrNull,
                previewPlane = drag.previewPlane { session.getAllTrackables(Plane::class.java) },
            )
            if (effect == FrameEffect.PLACE) placement?.let(onPlaced)
        },
    ) {
        // Reset may replace an anchor in a single frame; recreate the whole node subtree
        // so remembered model nodes attach to the new pivot, as in AutoPlacementScene.
        key(placement) { content(placement) }
        if (groundShadows) {
            shadowPlane?.let { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }
        }
    }
}

private fun Node?.placementAnchor(placement: AutoPlacementResult?): AnchorNode? =
    generateSequence(this) { it.parent }.filterIsInstance<AnchorNode>().firstOrNull()
        ?.takeIf { it.anchor === placement?.anchor }

// AutomaticAnchorNode accepts only targets inside the support polygon. A table and the
// floor can both contain the projected point, so use the plane nearest the accepted pose.
private fun Collection<Plane>.supportAt(pose: Pose): Plane? =
    asSequence()
        .filter {
            it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
                it.type == Plane.Type.HORIZONTAL_UPWARD_FACING && it.isPoseInPolygon(pose)
        }
        .minByOrNull { abs(it.centerPose.distanceTo(pose)) }

/**
 * Both touch and inertia write the accepted pose to the anchor node. Only touch dispatches
 * scene move events, so sample the node until the SDK delivers the deferred move end.
 */
internal class GroundShadowDrag {
    private var readPose: (() -> Pose?)? = null
    private var lastPose: Pose? = null
    private var plane: Plane? = null

    fun begin(readPose: () -> Pose?) {
        this.readPose = readPose
        lastPose = readPose()
        plane = null
    }

    fun previewPlane(planes: () -> Collection<Plane>): Plane? {
        val pose = readPose?.invoke() ?: return null
        // A rejected move leaves the pose unchanged. Avoid another plane query in that case.
        if (pose !== lastPose) {
            lastPose = pose
            plane = planes().supportAt(pose)
        }
        return plane
    }

    fun end() {
        readPose = null
        lastPose = null
        plane = null
    }
}

/** Follow ARCore's subsumption chain so only the current supporting plane catches a shadow. */
internal fun selectGroundShadowPlane(
    groundShadows: Boolean,
    phase: PlacementPhase,
    supportingPlane: Plane?,
    previewPlane: Plane?,
): Plane? {
    if (!groundShadows || (phase != PlacementPhase.PLACED && phase != PlacementPhase.ADJUSTING)) {
        return null
    }
    val plane = previewPlane?.takeIf { phase == PlacementPhase.ADJUSTING } ?: supportingPlane ?: return null
    return generateSequence(plane) { it.subsumedBy }.last().takeIf { it.trackingState == TrackingState.TRACKING }
}
