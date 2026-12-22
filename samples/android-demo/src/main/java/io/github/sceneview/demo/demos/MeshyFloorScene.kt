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
import com.google.android.filament.View
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARDefaultCameraNode
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.UsableSurfacePolicy
import io.github.sceneview.ar.ViewportProjection
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.transform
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
import io.github.sceneview.math.toColumnsFloatArray
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderer
import io.github.sceneview.toAabb
import io.github.sceneview.utils.renderedCullingProjectionTransform
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.viewTransform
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
    isAwaitingCaptureCut: () -> Boolean, onRevealFrame: (Long) -> Unit,
    onLandingProjection: (MeshyVoyage.LandingProjection?) -> Unit,
    onPlacement: (Boolean) -> Unit, onPlacementReady: (Boolean) -> Unit, onRunning: (Boolean) -> Unit,
    onUnavailable: (Boolean) -> Unit, onCameraResumed: () -> Unit,
) {
    val replayCapture = replayClock != null
    var floorPlacement by remember { mutableStateOf<MeshyVoyage.FloorPlacement<Anchor>?>(null) }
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
    val composedPlacement = floorPlacement
    val poseTime = if (capture && composedPlacement != null) sinceLanding.coerceAtLeast(0f) else sinceLanding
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

    fun captureLandingProjection(
        pose: Pose, cameraPose: Pose, crop: MeshyCaptureFrame, floor: MeshyVoyage.FloorLayout,
        project: (Float, Float, Float) -> Pair<Float, Float>?,
    ): MeshyVoyage.LandingProjection? {
        val projected = landingProjection(pose, cameraPose, crop, project) ?: return null
        if (replayCapture && (!projected.fitsReplayCut() || !MeshyVoyage.captureExplorerFits(floor, crop, project))) {
            return null
        }
        return projected
    }

    fun place(pose: Pose, cameraPose: Pose, source: String, createAnchor: () -> Anchor?): Boolean {
        if (!assetsReady) return false
        val inverse = pose.inverse()
        val back = inverse.rotateVector(cameraPose.zAxis)
        val right = inverse.rotateVector(cameraPose.xAxis)
        val camera = inverse.transformPoint(cameraPose.translation)
        val floor = MeshyVoyage.floorLayout(back[0], back[2], right[0], right[2], camera[0], camera[2], capture)
        val staged = if (captureFrame != null) {
            val project = view.captureProjector(pose) ?: return false
            if (replayCapture && captureLandingProjection(pose, cameraPose, captureFrame, floor, project) == null) {
                return false
            }
            MeshyVoyage.captureBeacon(floor, captureFrame, project) ?: return false
        } else floor
        floorPlacement = MeshyVoyage.placeFloorOnce(floorPlacement, staged, createAnchor) ?: return false
        logFloorEvent("AR anchor created ($source)")
        onPlacement(true)
        return true
    }

    fun placeHit(hit: HitResult, frame: Frame, source: String): Boolean =
        place(hit.hitPose, frame.camera.displayOrientedPose, source, hit::createAnchorOrNull)

    fun usableFloor(result: HitResult): Boolean {
        val plane = result.trackable as? Plane
        return plane != null && plane.subsumedBy == null && UsableSurfacePolicy.accept(
            plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING,
            plane.trackingState == TrackingState.TRACKING,
            plane.isPoseInPolygon(result.hitPose), result.distance,
        )
    }

    fun floorHit(frame: Frame, x: Float, y: Float): HitResult? =
        frame.hitTest(x, y).firstOrNull(::usableFloor)

    fun instantPlacement(frame: Frame, x: Float, y: Float): Boolean = runCatching {
        frame.hitTestInstantPlacement(x, y, MeshyVoyage.INSTANT_DISTANCE_METERS)
            .firstOrNull()?.let { placeHit(it, frame, "instant") } == true
    }.getOrDefault(false)

    fun placeReplay(session: Session, frame: Frame, crop: MeshyCaptureFrame) {
        // The AR surface and capture overlay fill the same parent. Wait for the surface
        // viewport to catch up, then build the world ray from the camera that draws the scene.
        val viewport = view.viewport
        if (viewport.width != viewportWidth || viewport.height != viewportHeight) return
        val x = crop.x(MeshyVoyage.LANDING_SCREEN_X)
        val y = crop.y(MeshyVoyage.LANDING_SCREEN_Y)
        val ray = view.screenToRay(x, y) ?: return
        val direction = normalize(ray.direction)
        val cameraPose = frame.camera.displayOrientedPose
        val origin = cameraPose.translation
        val floor = frame.hitTest(origin, 0, floatArrayOf(direction.x, direction.y, direction.z), 0)
            .firstOrNull { MeshyVoyage.replayPlaneInRange(it.distance) && usableFloor(it) }
        if (floor != null && placeHit(floor, frame, "plane")) return

        // Keep the accepted estimated pose in world space. An anchor attached to the instant
        // point can jump to a farther depth when that point switches to full tracking.
        fun placeEstimate(pose: Pose, source: String): Boolean = place(pose, cameraPose, source) {
            runCatching { session.createAnchor(pose) }.getOrNull()
        }

        val distance = MeshyVoyage.REPLAY_INSTANT_DISTANCE_METERS
        val instant = runCatching {
            frame.hitTestInstantPlacement(x, y, distance).firstOrNull()?.hitPose
        }.getOrNull()
        if (instant != null && view.landingProjection(instant, cameraPose, crop)?.fitsReplayInstant() == true &&
            placeEstimate(instant, "instant")) return

        val estimate = Pose.makeTranslation(
            origin[0] + direction.x * distance,
            origin[1] + direction.y * distance,
            origin[2] + direction.z * distance,
        )
        placeEstimate(estimate, "estimated ray")
    }

    fun autoPlace(frame: Frame, crop: MeshyCaptureFrame, placement: MeshyVoyage.CapturePlacement) {
        val x = crop.x(MeshyVoyage.LANDING_SCREEN_X)
        val y = crop.y(MeshyVoyage.LANDING_SCREEN_Y)
        if (floorHit(frame, x, y)?.let { placeHit(it, frame, "plane") } == true) return
        for ((dx, dy) in NEARBY_FLOOR_RAYS) {
            val hit = floorHit(frame, crop.x(MeshyVoyage.LANDING_SCREEN_X + dx),
                crop.y(MeshyVoyage.LANDING_SCREEN_Y + dy))
            if (hit != null && placeHit(hit, frame, "plane")) return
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
        glow?.ringMaterial?.setParameter("intensity", if (floorPlacement == null) 0f else
            (1f - (poseTime - landingDuration) / 1.2f).coerceIn(0f, 1f))
    }

    fun stageBeaconAtCue(anchorPose: Pose) {
        val crop = captureFrame ?: return
        val placed = floorPlacement ?: return
        if (beaconPlaced || !MeshyVoyage.beaconDue(sinceLanding, landingDuration, waveDuration)) return
        // The rendered camera and anchor poses remain valid after replay EOF.
        val project = view.captureProjector(anchorPose) ?: return
        val staged = MeshyVoyage.captureBeacon(placed.layout, crop, project) ?: return
        floorPlacement = placed.copy(layout = staged)
        beaconPlaced = true
    }

    val onReplayPerformanceFrame by rememberUpdatedState<(Pose) -> Unit> { anchorPose ->
        poseExplorer()
        updateRing()
        stageBeaconAtCue(anchorPose)
    }

    DisposableEffect(Unit) {
        onDispose {
            // AnchorNode detaches its anchor when it leaves composition.
            onPlacement(false)
            onPlacementReady(false)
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
                    if (capture && !replayCapture && floorPlacement == null) {
                        trackingMillis = MeshyVoyage.trackingMillis(trackingMillis, now - previous, wasTracking && tracking)
                    }
                    previous = now
                    wasTracking = tracking
                    if (!capture) {
                        onPlacementReady(assetsReady && tracking && cameraReady && !modelLoader.isLoading)
                    }
                    onRunning(assetsReady && tracking && floorPlacement?.anchor?.trackingState == TrackingState.TRACKING)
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
        planeRenderer = !capture && composedPlacement == null,
        instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP,
        sessionConfiguration = { _, config ->
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.lightEstimationMode = Config.LightEstimationMode.DISABLED
        },
        onARCoreAvailability = { availability = it; onUnavailable(it != null) },
        arCoreAvailabilityOverlay = { PlacementAvailabilityOverlay(it) },
        onSessionFailed = {
            sessionFailed = true
            cameraTracking = false
            onLandingProjection(null)
            onRunning(false)
            onUnavailable(true)
        },
        onSessionResumed = {
            cameraTracking = false
            onLandingProjection(null)
            onCameraResumed()
        },
        onSessionUpdated = frameUpdate@{ session, frame ->
            val replayStatus = if (replayCapture) session.playbackStatus else null
            if (replayStatus == PlaybackStatus.NONE || replayStatus == PlaybackStatus.IO_ERROR) {
                if (!sessionFailed) Log.w("MeshyVoyage", "Replay camera unavailable ($replayStatus)")
                sessionFailed = true
                cameraTracking = false
                onLandingProjection(null)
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
            val awaitingCut = isAwaitingCaptureCut()
            var cutProjection: MeshyVoyage.LandingProjection? = null
            // Only search while unplaced. Keep the explorer's node attached through the cut.
            if (captureFrame != null && cameraTracking && assetsReady) {
                val placed = floorPlacement
                if (placed == null) {
                    val placement = MeshyVoyage.capturePlacement(replayCapture, warpEnded, trackingMillis)
                    if (awaitingCut && placement != MeshyVoyage.CapturePlacement.Wait) {
                        if (replayCapture) placeReplay(session, frame, captureFrame)
                        else autoPlace(frame, captureFrame, placement)
                    }
                } else if (placed === composedPlacement && placed.anchor.trackingState == TrackingState.TRACKING) {
                    val pose = placed.anchor.pose
                    if (awaitingCut) {
                        cutProjection = view.captureProjector(pose)?.let { project ->
                            captureLandingProjection(pose, frame.camera.displayOrientedPose, captureFrame, placed.layout, project)
                        }
                    } else if (!replayCapture) {
                        // Live Instant Placement can refine before the beacon cue.
                        stageBeaconAtCue(pose)
                    }
                }
            }
            if (awaitingCut) onLandingProjection(cutProjection)
            if (!replayCapture) {
                if (cameraTracking && floorPlacement?.anchor?.trackingState == TrackingState.TRACKING) poseExplorer()
                updateRing()
            }
            // Session updates precede rendering and can run when beginFrame refuses a submit.
            // Only signal readiness after this AR renderer has actually submitted camera frames;
            // FirstFrameState then drains the backend before the warp can be removed.
            if (frame.timestamp > 0L) {
                if (!cameraReady) cameraReady = renderer.getFrameInfoHistory(renderedFrames) >= 3
                val landingComposed = poseTime >= 0f && composedPlacement === floorPlacement &&
                    composedPlacement?.anchor?.trackingState == TrackingState.TRACKING
                if (cameraReady && (!capture || (cameraTracking && landingComposed))) onRevealFrame(frame.timestamp)
            }
        },
        onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, _ ->
            if (!capture && warpEnded && assetsReady && !modelLoader.isLoading) {
                if (floorPlacement != null) beaconPlaced = true
                else latestFrame?.takeIf { it.camera.trackingState == TrackingState.TRACKING }?.let { frame ->
                    MeshyVoyage.placeAtTap(
                        event.x, event.y,
                        placeOnFloor = { x, y ->
                            floorHit(frame, x, y)?.let { placeHit(it, frame, "plane") } == true
                        },
                        placeInstant = { x, y -> instantPlacement(frame, x, y) },
                    )
                }
            }
        }),
    ) {
        composedPlacement?.let { placed ->
            val placedExplorer = explorer ?: return@let
            val floor = placed.layout
            AnchorNode(anchor = placed.anchor, visibleTrackingStates = visibleAnchorStates, apply = {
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
                        ModelNode(modelInstance = placedExplorer, autoAnimate = false)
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

private fun View.captureProjector(anchorPose: Pose): ((Float, Float, Float) -> Pair<Float, Float>?)? {
    val renderedCamera = camera ?: return null
    val viewport = viewport
    if (viewport.width <= 0 || viewport.height <= 0) return null
    val matrix = (renderedCamera.renderedCullingProjectionTransform * renderedCamera.viewTransform *
        anchorPose.transform).toColumnsFloatArray()
    return { x, y, z ->
        ViewportProjection.project(matrix, x, y, z)?.let { ndc ->
            (ndc.x + 1f) * viewport.width / 2f to (1f - ndc.y) * viewport.height / 2f
        }
    }
}

private fun View.landingProjection(pose: Pose, cameraPose: Pose, crop: MeshyCaptureFrame) =
    captureProjector(pose)?.let { landingProjection(pose, cameraPose, crop, it) }

private fun landingProjection(
    pose: Pose, camera: Pose, crop: MeshyCaptureFrame, project: (Float, Float, Float) -> Pair<Float, Float>?,
): MeshyVoyage.LandingProjection? {
    val (x, y) = project(0f, 0f, 0f) ?: return null
    val distance = ViewportProjection.distance(pose.tx(), pose.ty(), pose.tz(), camera.tx(), camera.ty(), camera.tz())
    return MeshyVoyage.LandingProjection(crop.fractionX(x), crop.fractionY(y), distance)
}
