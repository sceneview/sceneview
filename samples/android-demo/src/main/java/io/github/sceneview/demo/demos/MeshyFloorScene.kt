@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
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
import io.github.sceneview.ar.rememberAREnvironment
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.common.placement.PlacementAvailabilityOverlay
import io.github.sceneview.demo.demos.internal.MeshyGlow
import io.github.sceneview.demo.demos.internal.MeshyGlowNode
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderer
import io.github.sceneview.toAabb

/** Camera-only AR stage; usable horizontal planes first, then a persistent instant anchor. */
@Composable
internal fun MeshyFloorScene(
    engine: Engine, modelLoader: ModelLoader, materialLoader: MaterialLoader,
    models: List<ModelInstance>, glow: MeshyGlow?, sinceLanding: Float,
    landingDuration: Float, waveDuration: Float, capture: Boolean, active: Boolean,
    onFrame: (Long) -> Unit, onPlacement: (Boolean) -> Unit, onRunning: (Boolean) -> Unit,
    onUnavailable: (Boolean) -> Unit, onPlacementTimeout: () -> Unit, onCameraResumed: () -> Unit,
) {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var layout by remember { mutableStateOf<MeshyVoyage.FloorLayout?>(null) }
    var beaconPlaced by remember { mutableStateOf(false) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var cameraReady by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var sessionFailed by remember { mutableStateOf(false) }
    var cameraTracking by remember { mutableStateOf(false) }
    var wait by remember { mutableStateOf(MeshyVoyage.PlacementWait()) }
    var placementTimedOut by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val placement = remember { AutoPlacementState() }
    val cameraImages = remember { MeshyVoyage.CameraImages() }
    val view = rememberARView(engine)
    // Voyage is a showcase: keep neutral reflections and a readable white suit even in an
    // evening room. A fixed IBL and key/fill below affect models, not the camera background.
    val environment = rememberAREnvironment(engine) { indirectLight?.intensity = 25_000f }
    val visibleAnchorStates = remember {
        setOf(TrackingState.TRACKING, TrackingState.PAUSED, TrackingState.STOPPED)
    }
    val renderer = rememberRenderer(engine)
    val renderedFrames = remember(renderer) { Array(3) { Renderer.FrameInfo() } }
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
    fun acceptAnchor(placed: Anchor, frame: Frame) {
        // Convert the camera basis and position into this anchor once. Neither world Z nor
        // the hit pose's arbitrary yaw describes left/right on the captured screen.
        val inverse = placed.pose.inverse()
        val cameraPose = frame.camera.displayOrientedPose
        val back = inverse.rotateVector(cameraPose.zAxis)
        val right = inverse.rotateVector(cameraPose.xAxis)
        val camera = inverse.transformPoint(cameraPose.translation)
        layout = MeshyVoyage.floorLayout(back[0], back[2], right[0], right[2], camera[0], camera[2])
        anchor = placed
    }
    fun floorHit(frame: Frame, x: Float, y: Float): HitResult? = frame.hitTest(x, y).firstOrNull { result ->
        val plane = result.trackable as? Plane
        plane != null && plane.subsumedBy == null && UsableSurfacePolicy.accept(
            plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING,
            plane.trackingState == TrackingState.TRACKING,
            plane.isPoseInPolygon(result.hitPose), result.distance,
        )
    }
    fun instantAnchor(frame: Frame): Anchor? {
        if (viewport.width <= 0 || viewport.height <= 0) return null
        return runCatching {
            frame.hitTestInstantPlacement(viewport.width * MeshyVoyage.LANDING_SCREEN_X,
                viewport.height * MeshyVoyage.LANDING_SCREEN_Y,
                MeshyVoyage.INSTANT_DISTANCE_METERS).firstOrNull()?.createAnchorOrNull()
        }.getOrNull()
    }
    fun place(frame: Frame, x: Float, y: Float) {
        if (!active || !assetsReady || anchor != null) return
        if (frame.camera.trackingState != TrackingState.TRACKING) return
        val hit = floorHit(frame, x, y)
        val placed = hit?.createAnchorOrNull() ?: if (MeshyVoyage.instantPlacementDue(
            wait, capture = false, tapped = true, cameraTracking = true, hasAnchor = anchor != null,
        )) instantAnchor(frame) else null
        placed?.let { acceptAnchor(it, frame); onPlacement(true) }
    }

    LaunchedEffect(capture, active, assetsReady, lifecycle) {
        if (!capture || !active || !assetsReady) {
            placement.withdrawRequest()
            return@LaunchedEffect
        }
        placement.requestPlacement()
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = SystemClock.uptimeMillis()
            // This clock also runs if ARCore supplies no frames, but never in the background.
            while (anchor == null && !placementTimedOut) {
                withFrameNanos {
                    val now = SystemClock.uptimeMillis()
                    wait = MeshyVoyage.advancePlacementWait(wait, now - previous, cameraTracking)
                    previous = now
                    if (MeshyVoyage.placementExpired(wait, capture, anchor != null)) {
                        placementTimedOut = true
                        placement.withdrawRequest()
                        val reason = when {
                            !cameraTracking -> "camera_not_tracking"
                            wait.trackingMillis < MeshyVoyage.INSTANT_PLACEMENT_AFTER_MS -> "insufficient_tracking_time"
                            else -> "instant_placement_no_anchor"
                        }
                        Log.w("MeshyVoyage", "AR placement timed out after 8 s: $reason; showing end card")
                        onPlacementTimeout()
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            placement.dismiss()
            // AnchorNode detaches its anchor when it leaves composition; do not detach it twice.
            onPlacement(false)
            onRunning(false)
        }
    }
    LaunchedEffect(active, assetsReady, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                withFrameNanos {
                    // This still ticks when ARCore stops delivering frames. Pause the content
                    // clock without removing the anchor or changing its last rendered pose.
                    onRunning(active && assetsReady && cameraTracking &&
                        anchor?.trackingState == TrackingState.TRACKING &&
                        cameraImages.isFresh(SystemClock.uptimeMillis()))
                }
            }
        }
    }
    LaunchedEffect(capture, anchor, MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration)) {
        if (capture && anchor != null && MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration))
            beaconPlaced = true
    }
    ARSceneView(
        modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it },
        lifecycle = rememberHostLifecycle(), engine = engine, modelLoader = modelLoader,
        materialLoader = materialLoader, view = view, renderer = renderer, surfaceType = SurfaceType.TextureSurface,
        environment = environment, mainLightNode = null, fillLightNode = null,
        emissiveFollowsLightEstimate = false,
        playbackDataset = playback,
        planeRenderer = !capture && anchor == null,
        instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP,
        sessionConfiguration = { _, config ->
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.lightEstimationMode = Config.LightEstimationMode.DISABLED
        },
        onARCoreAvailability = { availability = it; onUnavailable(it != null) },
        arCoreAvailabilityOverlay = { PlacementAvailabilityOverlay(it) },
        onSessionFailed = { sessionFailed = true; cameraTracking = false; onRunning(false); onUnavailable(true) },
        onSessionResumed = {
            cameraTracking = false
            placement.cameraResumed()
            onCameraResumed()
        },
        onSessionUpdated = { session, frame ->
            latestFrame = frame
            cameraTracking = frame.camera.trackingState == TrackingState.TRACKING
            if (cameraTracking) cameraImages.observe(frame.timestamp, SystemClock.uptimeMillis())
            sessionFailed = false
            onUnavailable(false)
            // Session updates precede rendering and can run when beginFrame refuses a submit.
            // Only signal readiness after this AR renderer has actually submitted camera frames;
            // FirstFrameState then drains the backend before the warp can be removed.
            if (frame.timestamp != 0L) {
                if (!cameraReady) cameraReady = renderer.getFrameInfoHistory(renderedFrames) >= 3
                if (cameraReady) onFrame(frame.timestamp)
            }
            if (active && capture && assetsReady && anchor == null && !placementTimedOut) {
                val hit = if (cameraTracking && placement.wantsSurface && viewport != IntSize.Zero)
                    floorHit(frame, viewport.width * MeshyVoyage.LANDING_SCREEN_X,
                        viewport.height * MeshyVoyage.LANDING_SCREEN_Y) else null
                val candidate = if (hit == null && cameraTracking && placement.wantsSurface) {
                    val tracked = session.getAllTrackables(Plane::class.java)
                        .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                    findAutoPlacementSurface(frame, tracked, viewport.width, viewport.height)
                } else null
                val instantDue = MeshyVoyage.instantPlacementDue(wait, capture, tapped = false,
                    cameraTracking = cameraTracking, hasAnchor = anchor != null)
                val effect = placement.onFrame(
                    FrameInput(SystemClock.uptimeMillis(), cameraTracking,
                        hit != null || candidate != null || instantDue, anchor?.trackingState?.let { it == TrackingState.TRACKING }),
                    commit = {
                        val placed = hit?.createAnchorOrNull() ?: candidate?.createAnchor()?.anchor
                            ?: if (instantDue) instantAnchor(frame) else null
                        placed?.let { acceptAnchor(it, frame); true } ?: false
                    },
                )
                if (effect == FrameEffect.PLACE) onPlacement(true)
            }
            if (cameraTracking && anchor?.trackingState == TrackingState.TRACKING &&
                sinceLanding >= 0f && explorer != null && clipIndex != null) {
                val animator = explorer.animator
                val duration = animator.getAnimationDuration(clipIndex).coerceAtLeast(0.1f)
                val localTime = if (clip == "Idle" || clip == "Casual_Walk") clipTime % duration else minOf(clipTime, duration)
                // AnimationPhysicsDemo's manual posing pattern; one clock drives bones and walk.
                animator.applyAnimation(clipIndex, localTime)
                animator.updateBoneMatrices()
            }
            if (active) glow?.ringMaterial?.setParameter("intensity", if (anchor == null) 0f else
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
            val floor = layout ?: return@let
            // AnchorNode updates poses only while TRACKING; retain that pose when PAUSED or
            // STOPPED (including playback EOF), rather than hiding the whole performance.
            AnchorNode(anchor = placed, visibleTrackingStates = visibleAnchorStates) {
                LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 12_000f,
                    direction = Direction(-floor.backX, -0.6f, -floor.backZ))
                LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 5_000f,
                    direction = Direction(floor.backX, -0.8f, floor.backZ))
                // Both paths share the anchor's local Y=0, including instant-point refinement.
                // The landing marker stays at the hit point while the explorer walks away.
                if (glow != null) MeshyGlowNode(glow.ring, glow.ringMaterial)
                Node(position = Position(floor.walkX * walk, 0f, floor.walkZ * walk)) {
                    ContactShadow(size = Size(0.22f, 0f, 0.22f), intensity = 0.35f,
                        context = ContactShadowContext.Floor, position = Position(0f, 0f, 0f))
                    // This parent owns scale; the model retains its authored foot origin.
                    Node(scale = Scale(explorerScale), rotation = Rotation(y =
                        if (clip == "Casual_Walk") floor.walkYaw else floor.facingYaw(walk))) {
                        explorer?.let {
                            ModelNode(modelInstance = it, autoAnimate = false)
                        }
                        if (glow != null) MeshyGlowNode(glow.chest, glow.glowMaterial)
                    }
                }
                if (beaconPlaced && beacon != null) {
                    Node(position = Position(floor.beaconX, 0f, floor.beaconZ)) {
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
