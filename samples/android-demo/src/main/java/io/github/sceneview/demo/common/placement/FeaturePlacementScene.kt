package io.github.sceneview.demo.common.placement

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Engine
import com.google.ar.core.*
import io.github.sceneview.ar.*
import io.github.sceneview.ar.camera.ARCameraStream
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.demo.demos.internal.FeaturePlacementSessionState
import io.github.sceneview.demo.demos.internal.onFailure
import io.github.sceneview.rememberOnGestureListener
import java.io.File

/** App adapter for feature sessions that need configuration hooks unavailable on AutoPlacementScene.
 * The SDK still owns candidate validation, state transitions and manipulation; no tap places content.
 *
 * [groundShadows] mounts a [ShadowReceiverPlane][ARSceneScope.ShadowReceiverPlane] on every
 * tracked plane once the object stands, as `AutoPlacementScene`'s flag of the same name does. Off,
 * the object's contact shadow alone grounds it (#4957).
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
    val replayTrace = remember(playbackDataset) {
        playbackDataset?.let { FeaturePlacementReplayTrace() }
    }
    var placement by sessionState::placement
    var planes by sessionState::planes
    val ready by rememberUpdatedState(assetReady)
    LaunchedEffect(state, assetReady) {
        if (assetReady) state.requestPlacement() else state.withdrawRequest()
    }
    LaunchedEffect(state, state.hasPlacement) {
        // Feature sessions own their anchors too: Reset must work while AR frames are paused.
        if (!state.hasPlacement) {
            if (placement != null) replayTrace?.event("detach: reset effect")
            placement?.anchor?.detach()
            placement = null
        }
    }
    DisposableEffect(state) {
        onDispose {
            replayTrace?.event("detach: scene disposed, hasPlacement=${state.hasPlacement}")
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
            replayTrace?.event("session resumed")
            state.cameraResumed()
            onSessionResumed(session)
        },
        onSessionFailed = {
            replayTrace?.event("session failed: ${it.javaClass.simpleName}")
            state.cameraFailed(); onSessionFailed(it)
        },
        onSessionFailure = { failure ->
            replayTrace?.event("session failure: $failure")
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
        ),
        onSessionUpdated = { session, frame ->
            onSessionUpdated(session, frame)
            if (!state.hasPlacement && placement != null) {
                replayTrace?.event("detach: frame reset")
                placement?.anchor?.detach()
                placement = null
            }
            val tracked = session.getAllTrackables(Plane::class.java)
                .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
            if (tracked != planes) planes = tracked
            val candidate = if (ready && state.wantsSurface) {
                findAutoPlacementSurface(frame, tracked, viewport.width, viewport.height)
            } else null
            val effect = state.onFrame(
                FrameInput(SystemClock.uptimeMillis(), frame.camera.trackingState == TrackingState.TRACKING,
                    candidate != null, placement?.anchor?.trackingState?.let { it == TrackingState.TRACKING }),
                commit = { candidate?.createAnchor()?.let {
                    replayTrace?.event("anchor created: ${it.anchor.trackingState}")
                    placement = it
                    true
                } ?: false },
            )
            replayTrace?.frame(state, ready, frame.camera.trackingState, placement?.anchor?.trackingState)
            if (effect == FrameEffect.PLACE) placement?.let(onPlaced)
        },
    ) {
        // Reset may replace an anchor in a single frame; recreate the whole node subtree
        // so remembered model nodes attach to the new pivot, as in AutoPlacementScene.
        key(placement) {
            if (replayTrace != null) {
                DisposableEffect(placement) {
                    replayTrace.event("content mounted: anchor=${placement?.anchor?.trackingState}")
                    onDispose { replayTrace.event("content disposed") }
                }
            }
            content(placement)
        }
        if (catchesGroundShadows(groundShadows, state.phase)) {
            planes.forEach { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }
        }
    }
}

/** Replay-only transition evidence; anchor tracking is not Compose state, so sample each frame. */
private class FeaturePlacementReplayTrace {
    private var frames = 0
    private var previous: String? = null

    fun event(message: String) { Log.i("ReplayPlacement", "frame=$frames $message") }

    fun frame(state: AutoPlacementState, ready: Boolean, camera: TrackingState, anchor: TrackingState?) {
        frames++
        val snapshot = "phase=${state.phase} assetReady=$ready requested=${state.placementRequested} " +
            "hasPlacement=${state.hasPlacement} created=${state.placementsCreated} camera=$camera anchor=$anchor"
        if (snapshot != previous) {
            event(snapshot)
            previous = snapshot
        }
    }
}

/**
 * Whether [FeaturePlacementScene] mounts its plane-wide shadow catchers: only with [groundShadows]
 * on, and only while the object stands or is being moved. Pure, pinned in
 * `FeaturePlacementGroundShadowsTest`.
 */
internal fun catchesGroundShadows(groundShadows: Boolean, phase: PlacementPhase): Boolean =
    groundShadows && (phase == PlacementPhase.PLACED || phase == PlacementPhase.ADJUSTING)
