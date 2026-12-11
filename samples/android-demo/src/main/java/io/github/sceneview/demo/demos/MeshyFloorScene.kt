@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.FrameEffect
import io.github.sceneview.ar.FrameInput
import io.github.sceneview.ar.UsableSurfacePolicy
import io.github.sceneview.ar.findAutoPlacementSurface
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.common.placement.PlacementAvailabilityOverlay
import io.github.sceneview.demo.demos.internal.MeshyGlow
import io.github.sceneview.demo.demos.internal.MeshyGlowNode
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.toAabb

/** Camera-only AR stage; real horizontal hits, no instant placement or studio backdrop. */
@Composable
internal fun MeshyFloorScene(
    engine: Engine, modelLoader: ModelLoader, materialLoader: MaterialLoader,
    models: List<ModelInstance>, glow: MeshyGlow?, seconds: Float, sinceLanding: Float,
    landingDuration: Float, waveDuration: Float, capture: Boolean, active: Boolean,
    onFrame: (Long) -> Unit, onPlacement: (Boolean) -> Unit, onRunning: (Boolean) -> Unit,
    onUnavailable: (Boolean) -> Unit,
) {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var beaconPlaced by remember { mutableStateOf(false) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var cameraReady by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var sessionFailed by remember { mutableStateOf(false) }
    val placement = remember { AutoPlacementState() }
    val view = rememberARView(engine)
    // Debug builds replay a recorded room (`--es ar_playback_file <path>`) for a phone on a stand.
    val playback = rememberArPlaybackDataset()
    val explorer = models.getOrNull(0)
    val beacon = models.getOrNull(1)
    val explorerScale = remember(explorer) {
        explorer?.let { MeshyVoyage.heightScale(MeshyVoyage.EXPLORER_HEIGHT, it.model.restPoseBoundingBox.toAabb().extents.y) } ?: 1f
    }
    val beaconScale = remember(beacon) {
        beacon?.let { MeshyVoyage.heightScale(MeshyVoyage.BEACON_HEIGHT, it.model.restPoseBoundingBox.toAabb().extents.y) } ?: 1f
    }
    val walk = MeshyVoyage.walkDistance(sinceLanding, landingDuration)
    val clip = MeshyVoyage.animation(sinceLanding, landingDuration, waveDuration)
    val clipTime = MeshyVoyage.animationTime(sinceLanding, landingDuration, waveDuration)
    val clipIndex = remember(explorer, clip) {
        explorer?.animator?.let { animator ->
            (0 until animator.animationCount).firstOrNull { animator.getAnimationName(it) == clip }
        }
    }
    val assetsReady = explorer != null && beacon != null && glow != null && !modelLoader.isLoading
    fun place(frame: Frame, x: Float, y: Float) {
        if (!active || !assetsReady || anchor != null) return
        if (frame.camera.trackingState != TrackingState.TRACKING) return
        val hit = frame.hitTest(x, y).firstOrNull { result ->
            val plane = result.trackable as? Plane
            plane != null && plane.subsumedBy == null && UsableSurfacePolicy.accept(
                plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING,
                plane.trackingState == TrackingState.TRACKING,
                plane.isPoseInPolygon(result.hitPose), result.distance,
            )
        }
        hit?.createAnchorOrNull()?.let { anchor = it; onPlacement(true) }
    }

    LaunchedEffect(capture, active, assetsReady) {
        if (capture && active && assetsReady) placement.requestPlacement()
        else placement.withdrawRequest()
    }
    DisposableEffect(Unit) {
        onDispose {
            placement.dismiss()
            // AnchorNode detaches its anchor when it leaves composition; do not detach it twice.
            onPlacement(false)
            onRunning(false)
        }
    }
    LaunchedEffect(capture, anchor, MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration)) {
        if (capture && anchor != null && MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration))
            beaconPlaced = true
    }
    ARSceneView(
        modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it },
        lifecycle = rememberHostLifecycle(), engine = engine, modelLoader = modelLoader,
        materialLoader = materialLoader, view = view, surfaceType = SurfaceType.TextureSurface,
        playbackDataset = playback,
        planeRenderer = !capture && anchor == null,
        instantPlacementMode = Config.InstantPlacementMode.DISABLED,
        sessionConfiguration = { _, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onARCoreAvailability = { availability = it; onUnavailable(it != null) },
        arCoreAvailabilityOverlay = { PlacementAvailabilityOverlay(it) },
        onSessionFailed = { sessionFailed = true; onRunning(false); onUnavailable(true) },
        onSessionResumed = { placement.cameraResumed() },
        onSessionUpdated = { session, frame ->
            latestFrame = frame
            cameraReady = true
            sessionFailed = false
            onUnavailable(false)
            onFrame(frame.timestamp)
            if (active && capture && assetsReady) {
                val candidate = if (placement.wantsSurface) {
                    val tracked = session.getAllTrackables(Plane::class.java)
                        .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                    findAutoPlacementSurface(frame, tracked, viewport.width, viewport.height)
                } else null
                val effect = placement.onFrame(
                    FrameInput(SystemClock.uptimeMillis(), frame.camera.trackingState == TrackingState.TRACKING,
                        candidate != null, anchor?.trackingState?.let { it == TrackingState.TRACKING }),
                    commit = { candidate?.createAnchor()?.let { anchor = it.anchor; true } ?: false },
                )
                if (effect == FrameEffect.PLACE) onPlacement(true)
            }
            onRunning(active && anchor?.trackingState == TrackingState.TRACKING &&
                frame.camera.trackingState == TrackingState.TRACKING && explorer != null && glow != null)
            if (anchor != null && sinceLanding >= 0f && explorer != null && clipIndex != null) {
                val animator = explorer.animator
                val duration = animator.getAnimationDuration(clipIndex).coerceAtLeast(0.1f)
                val localTime = if (clip == "Idle" || clip == "Casual_Walk") clipTime % duration else minOf(clipTime, duration)
                // AnimationPhysicsDemo's manual posing pattern; one clock drives bones and walk.
                animator.applyAnimation(clipIndex, localTime)
                animator.updateBoneMatrices()
            }
            if (active) glow?.update(seconds, 0f, if (anchor == null) 0f else
                (1f - (sinceLanding - landingDuration) / 1.2f).coerceIn(0f, 1f))
        },
        onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, _ ->
            if (!capture) {
                if (anchor == null) latestFrame?.let { place(it, event.x, event.y) }
                else beaconPlaced = true
            }
        }),
    ) {
        anchor?.let { placed ->
            AnchorNode(anchor = placed) {
                // The landing marker stays at the hit point while the explorer walks away.
                if (glow != null) MeshyGlowNode(glow.ring, glow.ringMaterial)
                Node(position = Position(0f, 0f, walk)) {
                    ContactShadow(size = Size(0.22f, 0f, 0.22f), intensity = 0.35f,
                        context = ContactShadowContext.Floor, position = Position(0f, 0.002f, 0f))
                    // This parent owns scale; the model retains its authored foot origin.
                    Node(scale = Scale(explorerScale)) {
                        explorer?.let {
                            ModelNode(modelInstance = it, autoAnimate = false)
                        }
                        if (glow != null) MeshyGlowNode(glow.chest, glow.glowMaterial)
                    }
                }
                if (beaconPlaced && beacon != null) {
                    Node(position = Position(0.22f, 0f, MeshyVoyage.WALK_METERS)) {
                        ContactShadow(size = Size(0.18f, 0f, 0.18f), intensity = 0.35f)
                        Node(scale = Scale(beaconScale)) {
                            ModelNode(modelInstance = beacon, autoAnimate = false,
                                centerOrigin = Position(0f, -1f, 0f))
                            if (glow != null) MeshyGlowNode(glow.core, glow.glowMaterial)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(view) {
        view.bloomOptions = view.bloomOptions.also {
            it.enabled = true; it.threshold = true; it.strength = 0.10f
            it.levels = 5; it.resolution = 256; it.lensFlare = false
        }
    }
    ARCameraInitScrim(initializing = !cameraReady && !sessionFailed, arCoreAvailability = availability)
}
