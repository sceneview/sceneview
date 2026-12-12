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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARDefaultCameraNode
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.UsableSurfacePolicy
import io.github.sceneview.ar.ViewportProjection
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.node.ARCameraNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.ar.rememberAREnvironment
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.common.placement.PlacementAvailabilityOverlay
import io.github.sceneview.demo.demos.internal.MeshyCaptureFrame
import io.github.sceneview.demo.demos.internal.MeshyGlow
import io.github.sceneview.demo.demos.internal.MeshyGlowNode
import io.github.sceneview.demo.demos.internal.MeshyVoyage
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
import io.github.sceneview.utils.worldToScreen
import java.io.File
import java.util.Locale

/** Camera-only AR stage; usable horizontal planes first, then a persistent instant anchor. */
@Composable
internal fun MeshyFloorScene(
    engine: Engine, modelLoader: ModelLoader, materialLoader: MaterialLoader,
    models: List<ModelInstance>, glow: MeshyGlow?, sinceLanding: Float,
    landingDuration: Float, waveDuration: Float, capture: Boolean, captureFrame: MeshyCaptureFrame?,
    viewportWidth: Int, viewportHeight: Int, warpEnded: Boolean,
    playback: File?, replayClock: MeshyVoyage.ReplayClock?, onReplayReady: () -> Unit,
    stageStartedAtMillis: Long,
    onRevealFrame: (Long) -> Unit, onPlacement: (Boolean) -> Unit, onRunning: (Boolean) -> Unit,
    onUnavailable: (Boolean) -> Unit, onCameraResumed: () -> Unit,
) {
    val replayCapture = replayClock != null
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var layout by remember { mutableStateOf<MeshyVoyage.FloorLayout?>(null) }
    var beaconPlaced by remember { mutableStateOf(false) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var sessionFailed by remember { mutableStateOf(false) }
    var cameraTracking by remember { mutableStateOf(false) }
    var trackingLogged by remember { mutableStateOf(false) }
    var trackingMillis by remember { mutableStateOf(0L) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cameraImages = remember { MeshyVoyage.CameraImages() }
    val view = rememberARView(engine)
    val cameraNode = rememberARCameraNode(engine) {
        if (replayCapture) MeshyReplayCameraNode(engine) else ARDefaultCameraNode(engine)
    }
    // Voyage is a showcase: keep neutral reflections and a readable white suit even in an
    // evening room. A fixed IBL and key/fill below affect models, not the camera background.
    val environment = rememberAREnvironment(engine) { indirectLight?.intensity = 25_000f }
    val visibleAnchorStates = remember {
        setOf(TrackingState.TRACKING, TrackingState.PAUSED, TrackingState.STOPPED)
    }
    val renderer = rememberRenderer(engine)
    val renderedFrames = remember(renderer) { Array(3) { Renderer.FrameInfo() } }
    val explorer = models.getOrNull(0)
    val beacon = models.getOrNull(1)
    val explorerScale = remember(explorer) {
        explorer?.let { MeshyVoyage.heightScale(MeshyVoyage.EXPLORER_HEIGHT, it.model.restPoseBoundingBox.toAabb().extents.y) } ?: 1f
    }
    val beaconScale = remember(beacon) {
        beacon?.let { MeshyVoyage.heightScale(MeshyVoyage.BEACON_HEIGHT, it.model.restPoseBoundingBox.toAabb().extents.y) } ?: 1f
    }
    // Pose the first landing frame under the warp. The animation clock starts on the cut.
    val poseTime = if (capture && anchor != null) sinceLanding.coerceAtLeast(0f) else sinceLanding
    val walk = MeshyVoyage.walkDistance(poseTime, landingDuration)
    val clip = MeshyVoyage.animation(poseTime, landingDuration, waveDuration)
    val clipTime = MeshyVoyage.animationTime(poseTime, landingDuration, waveDuration)
    val clipIndex = remember(explorer, clip) {
        explorer?.animator?.let { animator ->
            (0 until animator.animationCount).firstOrNull { animator.getAnimationName(it) == clip }
        }
    }
    val assetsReady = explorer != null && beacon != null && glow != null
    fun logFloorEvent(event: String) {
        val replaySeconds = replayClock?.elapsedSeconds
        val message = if (replaySeconds != null) {
            String.format(Locale.ROOT, "%s at %.3f s into replay", event, replaySeconds)
        } else {
            val seconds = (SystemClock.elapsedRealtime() - stageStartedAtMillis) / 1_000.0
            String.format(Locale.ROOT, "%s at %.3f s since warp start", event, seconds)
        }
        Log.i("MeshyVoyage", message)
    }

    fun place(hit: HitResult, frame: Frame): Boolean {
        val cameraPose = frame.camera.displayOrientedPose
        val inverse = hit.hitPose.inverse()
        val back = inverse.rotateVector(cameraPose.zAxis)
        val right = inverse.rotateVector(cameraPose.xAxis)
        val camera = inverse.transformPoint(cameraPose.translation)
        val floor = MeshyVoyage.floorLayout(back[0], back[2], right[0], right[2], camera[0], camera[2], capture)
        val staged = if (capture && captureFrame != null) {
            framedBeacon(frame, hit.hitPose, floor, captureFrame, viewportWidth, viewportHeight)
                ?: if (replayCapture) floor else return false
        } else floor
        val placed = hit.createAnchorOrNull() ?: return false
        layout = staged
        anchor = placed
        logFloorEvent("AR anchor created")
        onPlacement(true)
        return true
    }

    fun floorHit(frame: Frame, x: Float, y: Float): HitResult? = frame.hitTest(x, y).firstOrNull { result ->
        val plane = result.trackable as? Plane
        plane != null && plane.subsumedBy == null && UsableSurfacePolicy.accept(
            plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING,
            plane.trackingState == TrackingState.TRACKING,
            plane.isPoseInPolygon(result.hitPose), result.distance,
        )
    }

    fun instantPlacement(frame: Frame, x: Float, y: Float): Boolean = runCatching {
        frame.hitTestInstantPlacement(x, y, MeshyVoyage.INSTANT_DISTANCE_METERS)
            .firstOrNull()?.let { place(it, frame) } == true
    }.getOrDefault(false)

    fun autoPlace(frame: Frame, crop: MeshyCaptureFrame, placement: MeshyVoyage.CapturePlacement) {
        val x = crop.x(MeshyVoyage.LANDING_SCREEN_X)
        val y = crop.y(MeshyVoyage.LANDING_SCREEN_Y)
        if (floorHit(frame, x, y)?.let { place(it, frame) } == true) return
        if (!replayCapture) {
            for ((dx, dy) in NEARBY_FLOOR_RAYS) {
                val hit = floorHit(frame, crop.x(MeshyVoyage.LANDING_SCREEN_X + dx),
                    crop.y(MeshyVoyage.LANDING_SCREEN_Y + dy))
                if (hit != null && place(hit, frame)) return
            }
        }
        if (placement == MeshyVoyage.CapturePlacement.PlaneOrInstant) {
            instantPlacement(frame, x, y)
        }
    }

    fun poseExplorer() {
        if (poseTime < 0f || explorer == null || clipIndex == null) return
        val animator = explorer.animator
        val duration = animator.getAnimationDuration(clipIndex).coerceAtLeast(0.1f)
        val localTime = if (clip == "Idle" || clip == "Casual_Walk") clipTime % duration else minOf(clipTime, duration)
        animator.applyAnimation(clipIndex, localTime)
        animator.updateBoneMatrices()
    }

    fun updateRing() {
        glow?.ringMaterial?.setParameter("intensity", if (anchor == null) 0f else
            (1f - (poseTime - landingDuration) / 1.2f).coerceIn(0f, 1f))
    }

    val onReplayPerformanceFrame by rememberUpdatedState<(Pose) -> Unit> { anchorPose ->
        poseExplorer()
        updateRing()
        val floor = layout
        if (!beaconPlaced && floor != null && captureFrame != null &&
            MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration)) {
            // Project through the rendered camera and anchor poses, which remain valid after EOF.
            layout = MeshyVoyage.captureBeacon(floor, captureFrame) { x, y, z ->
                val world = anchorPose.transformPoint(floatArrayOf(x, y, z))
                view.worldToScreen(Position(world[0], world[1], world[2]))?.let { it.x to it.y }
            } ?: floor
            beaconPlaced = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // AnchorNode detaches its anchor when it leaves composition.
            onPlacement(false)
            onRunning(false)
        }
    }
    LaunchedEffect(capture, assetsReady, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = SystemClock.uptimeMillis()
            var wasTracking = false
            while (true) {
                withFrameNanos {
                    val now = SystemClock.uptimeMillis()
                    val tracking = cameraTracking && cameraImages.isFresh(now)
                    if (capture && !replayCapture && anchor == null) {
                        trackingMillis = MeshyVoyage.trackingMillis(trackingMillis, now - previous, wasTracking && tracking)
                    }
                    previous = now
                    wasTracking = tracking
                    onRunning(assetsReady && tracking && anchor?.trackingState == TrackingState.TRACKING)
                }
            }
        }
    }
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        lifecycle = rememberHostLifecycle(), engine = engine, modelLoader = modelLoader,
        materialLoader = materialLoader, view = view, renderer = renderer, surfaceType = SurfaceType.TextureSurface,
        environment = environment, cameraNode = cameraNode, mainLightNode = null, fillLightNode = null,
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
            onCameraResumed()
        },
        onSessionUpdated = frameUpdate@{ session, frame ->
            val replayStatus = if (replayCapture) session.playbackStatus else null
            if (replayStatus == PlaybackStatus.NONE || replayStatus == PlaybackStatus.IO_ERROR) {
                if (!sessionFailed) Log.w("MeshyVoyage", "Replay camera unavailable ($replayStatus)")
                sessionFailed = true
                cameraTracking = false
                onUnavailable(true)
                return@frameUpdate
            }
            if (replayStatus == PlaybackStatus.OK && replayClock != null) {
                val wasReady = MeshyVoyage.replayOrbitReady(replayClock.elapsedSeconds)
                replayClock.observe(frame.timestamp)
                if (!wasReady && MeshyVoyage.replayOrbitReady(replayClock.elapsedSeconds)) onReplayReady()
            }
            if (!capture) latestFrame = frame
            cameraTracking = replayStatus != PlaybackStatus.FINISHED &&
                frame.camera.trackingState == TrackingState.TRACKING
            if (cameraTracking) {
                if (!trackingLogged) {
                    trackingLogged = true
                    val source = if (session.playbackStatus == PlaybackStatus.NONE) "live" else "replay"
                    logFloorEvent("AR camera reached TRACKING ($source)")
                }
                cameraImages.observe(frame.timestamp, SystemClock.uptimeMillis())
            }
            sessionFailed = false
            onUnavailable(false)
            // Hit-test only the current frame. The replay's warm-up never places an anchor.
            if (captureFrame != null && cameraTracking) {
                val placed = anchor
                val floor = layout
                if (placed == null) {
                    val placement = MeshyVoyage.capturePlacement(replayCapture, warpEnded, trackingMillis)
                    if (placement != MeshyVoyage.CapturePlacement.Wait) autoPlace(frame, captureFrame, placement)
                } else if (!replayCapture && floor != null && !beaconPlaced && placed.trackingState == TrackingState.TRACKING &&
                    MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration)) {
                    // Instant Placement may refine its pose during the performance. Check the
                    // current projection before the beacon first becomes visible.
                    framedBeacon(frame, placed.pose, floor, captureFrame, viewportWidth, viewportHeight)?.let {
                        layout = it
                        beaconPlaced = true
                    }
                }
            }
            if (!replayCapture) {
                if (cameraTracking && anchor?.trackingState == TrackingState.TRACKING) poseExplorer()
                updateRing()
            }
            // Session updates precede rendering and can run when beginFrame refuses a submit.
            // Only signal readiness after this AR renderer has actually submitted camera frames;
            // FirstFrameState then drains the backend before the warp can be removed.
            if (frame.timestamp > 0L) {
                if (!cameraReady) cameraReady = renderer.getFrameInfoHistory(renderedFrames) >= 3
                val landingComposed = poseTime >= 0f && anchor?.trackingState == TrackingState.TRACKING
                if (cameraReady && (!capture || (cameraTracking && landingComposed))) onRevealFrame(frame.timestamp)
            }
        },
        onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, _ ->
            if (!capture && warpEnded && assetsReady && !modelLoader.isLoading) {
                if (anchor != null) beaconPlaced = true
                else latestFrame?.takeIf { it.camera.trackingState == TrackingState.TRACKING }?.let { frame ->
                    if (floorHit(frame, event.x, event.y)?.let { place(it, frame) } != true &&
                        viewportWidth > 0 && viewportHeight > 0) {
                        instantPlacement(frame, viewportWidth * 0.5f, viewportHeight * 0.52f)
                    }
                }
            }
        }),
    ) {
        anchor?.let { placed ->
            val floor = layout ?: return@let
            AnchorNode(anchor = placed, visibleTrackingStates = visibleAnchorStates, apply = {
                if (replayCapture) {
                    visibleCameraTrackingStates = visibleAnchorStates
                    // This tick also keeps ARSceneView submitting over its last camera texture.
                    onFrame = { onReplayPerformanceFrame(pose) }
                }
            }) {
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

private class MeshyReplayCameraNode(engine: Engine) : ARCameraNode(engine) {
    init {
        setExposure(ARDefaultCameraNode.DEFAULT_APERTURE, ARDefaultCameraNode.DEFAULT_SHUTTER_SPEED,
            ARDefaultCameraNode.DEFAULT_ISO)
    }

    override fun onCameraUpdated(camera: Camera) {
        // ARCore's pose is undefined without tracking. The camera stream keeps its last image.
        if (camera.trackingState == TrackingState.TRACKING) super.onCameraUpdated(camera)
    }
}

private val NEARBY_FLOOR_RAYS = listOf(0.04f to 0f, -0.04f to 0f, 0f to 0.04f, 0f to -0.04f)

private fun framedBeacon(
    frame: Frame, anchorPose: Pose, floor: MeshyVoyage.FloorLayout, crop: MeshyCaptureFrame,
    width: Int, height: Int,
): MeshyVoyage.FloorLayout? {
    val projection = FloatArray(16).also { frame.camera.getProjectionMatrix(it, 0, 0.05f, 100f) }
    val view = FloatArray(16).also { frame.camera.getViewMatrix(it, 0) }
    val anchor = FloatArray(16).also { anchorPose.toMatrix(it, 0) }
    val matrix = ViewportProjection.multiply(projection, ViewportProjection.multiply(view, anchor))
    return MeshyVoyage.captureBeacon(floor, crop) { x, y, z ->
        ViewportProjection.project(matrix, x, y, z)?.let { ndc ->
            (ndc.x + 1f) * width / 2f to (1f - ndc.y) * height / 2f
        }
    }
}
