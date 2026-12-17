package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.DemoSubjects
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARCoachingOverlay
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.demo.demos.internal.SurfaceSessionState
import io.github.sceneview.demo.demos.internal.onFailure
import io.github.sceneview.ar.ArGuidanceCue
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.createARCameraStream
import io.github.sceneview.ar.rememberARCameraStream
import io.github.sceneview.ar.rememberArGuidanceState
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ArAvailabilityStage
import io.github.sceneview.demo.common.arSessionFailedUnexplained
import io.github.sceneview.demo.common.CatalogueProductPill
import io.github.sceneview.demo.common.CatalogueProducts
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.placement.PivotedModelNode
import io.github.sceneview.demo.demos.internal.SurfaceShowcaseBanner
import io.github.sceneview.demo.demos.internal.SurfaceShowcaseState
import io.github.sceneview.demo.demos.internal.surfaceShowcaseBanner
import io.github.sceneview.demo.common.rememberCatalogueProduct
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.gesture.NodeEditingListener
import io.github.sceneview.gesture.NodeScaleEdit
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.Node
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.math.hypot

/**
 * AR showcase demo — **Surfaces** (#3507, #4307): what `ARSceneView` draws on the surfaces
 * the phone finds, and what happens to them once something stands on one.
 *
 * There is one plane renderer in the SDK and every AR screen gets it by default; this screen
 * only adds what makes it readable. Plane finding runs in `HORIZONTAL_AND_VERTICAL`, so the
 * three treatments are on screen at once — round dots on a floor or a table, upright dashes
 * on a wall, hollow rings on a ceiling — and the status sentence says what to do next:
 *
 * 1. **Scanning** — marks grow over each surface the phone finds.
 * 2. **Found** — tap the floor to place the subject.
 * 3. **Placed** — the surfaces fade out (`planeRenderer` follows
 *    [SurfaceShowcaseState.planesVisible]), the subject does **not**
 *    freeze: drag it along the floor, twist it, pinch it, or tap somewhere else to move it
 *    there. The surfaces come back for the length of a drag. The dock keeps **Surfaces**
 *    (show them again) and **Reset** (pick the subject up, scan again) on screen throughout.
 *
 * The rules of step 3 live in [SurfaceShowcaseState], which is pure and unit-tested.
 * The session requests `Config.DepthMode.AUTOMATIC` and the camera stream turns on its depth
 * pass (`isDepthOcclusionEnabled`), so nearer real furniture hides the marks (#4228). A phone
 * without the Depth API falls back to `DISABLED` and draws the marks unoccluded.
 */
@Composable
fun ARSurfacesDemo(onBack: () -> Unit) {
    var arSessionFailed by remember { mutableStateOf(false) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    // The camera's depth pass is switched on where the stream is made. The grouped
    // `sceneUnderstanding` knob would do it too; `planeRenderer` stays the one plane toggle
    // (planes draw only when it and `sceneUnderstanding.planeVisualization` agree, #5134).
    val cameraStream = rememberARCameraStream(materialLoader) {
        createARCameraStream(materialLoader).apply { isDepthOcclusionEnabled = true }
    }
    // Replay a recorded ARCore dataset when the device-QA harness deep-links this demo
    // with `--es ar_playback_file <path>` (#1576). `null` for every normal launch.
    val arPlaybackDataset = rememberArPlaybackDataset()
    // The bundled real-size Vespa stands on the detected floor.
    val subject = io.github.sceneview.demo.common.rememberBundledSubject(modelLoader, DemoSubjects.arSurfaces.assetPath, DemoSubjects.arSurfaces.realSizeMetres)

    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var planeDetected by remember { mutableStateOf(false) }
    var cameraReady by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var showcase by remember { mutableStateOf(SurfaceShowcaseState()) }
    // The anchor the subject was first placed on. It only keys the node: a drag or a tap
    // elsewhere gives the node a new anchor and detaches this one, and the node's current
    // anchor is never written back here — that would rebuild the node, whose teardown
    // detaches the very anchor it was just given.
    val sessionState = remember { SurfaceSessionState<Frame, AnchorNode, Anchor>() }
    var placedAnchor by sessionState::placedAnchor

    // #3341: non-null once ARCore has ruled this device out. The flag the scanning
    // banner waits on never flips then, so that banner has to read the verdict or
    // it promises a scan under the SDK's "AR unavailable" card, forever.
    var arCoreAvailability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    // The SDK coaching card: getting ready, the phone sweep until a surface comes up, "Surface
    // found", and the reason with its fix when tracking struggles. While it speaks the
    // banner steps aside — one voice at a time.
    val guidance = rememberArGuidanceState(
        cameraReady = cameraReady,
        isTracking = isTracking,
        surfaceFound = planeDetected,
        trackingFailureReason = trackingFailureReason,
    )

    DemoScaffold(
        monitorArMotionSensors = true,
        // The SDK's "Couldn't start AR" card keeps its in-place "Try again" (#4622); the
        // scaffold's card, which has none, is only for a failure the SDK does not explain.
        arSessionFailed = arSessionFailedUnexplained(arSessionFailed, arCoreAvailability),
        arOverlaysEnabled = arCoreAvailability == null,
        title = stringResource(R.string.demo_ar_surfaces_title),
        onBack = onBack,
        // A tap on the scene places the subject; it must never also hide the dock.
        chromeToggleOnTap = false,
        // Both actions stay in the dock before and after the subject is placed (#4307): the
        // surfaces fading must not take the controls with them. Reset is the same glyph and
        // the same words as AR Placement's — one action, one icon across the app.
        dock = listOf(
            DockItem(
                icon = Icons.Filled.Grain,
                label = stringResource(R.string.ar_surfaces_dock_surfaces_label),
                caption = stringResource(R.string.ar_surfaces_dock_surfaces_caption),
                onClick = { showcase = showcase.onSurfacesToggled() },
                selected = showcase.surfacesShown,
            ),
            DockItem(
                icon = Icons.Filled.Refresh,
                label = stringResource(R.string.ar_dock_reset_label),
                caption = stringResource(R.string.ar_dock_reset_caption),
                onClick = {
                    // Leaving the composition destroys the node, which detaches whichever
                    // anchor it holds by now.
                    sessionState.resetPlacement()
                    showcase = showcase.onRemoved()
                },
                enabled = showcase.removeEnabled,
            ),
        ),
        bottomOverlay = {
            val banner = surfaceShowcaseBanner(
                arUnavailable = arCoreAvailability != null,
                coaching = guidance.isCoaching,
                trackingLost = trackingFailureReason != null,
                surfaceFound = planeDetected,
                placed = showcase.placed,
            )
            // Until the subject is in, its pill names it and narrates the download.
            if (arCoreAvailability == null) CatalogueProductPill(subject)
            DemoStatusBanner(
                text = when (banner) {
                    null -> null
                    SurfaceShowcaseBanner.SCANNING -> stringResource(R.string.ar_surfaces_status_scanning)
                    // Surface found but the subject not in yet: its pill says why a tap waits.
                    SurfaceShowcaseBanner.FOUND ->
                        subject.instance?.let { stringResource(R.string.ar_surfaces_status_found, DemoSubjects.arSurfaces.displayName) }
                    SurfaceShowcaseBanner.PLACED -> stringResource(R.string.ar_surfaces_status_placed, DemoSubjects.arSurfaces.displayName)
                    SurfaceShowcaseBanner.MOVE_PHONE -> stringResource(R.string.ar_surfaces_status_move)
                },
                tone = if (banner == SurfaceShowcaseBanner.MOVE_PHONE) {
                    DemoStatusTone.Guidance
                } else {
                    DemoStatusTone.Progress
                },
                // A Progress pill spins unless it is handed an icon. Only the scan spins:
                // once a surface is found the phone is waiting for the user, not working.
                icon = when (banner) {
                    SurfaceShowcaseBanner.FOUND -> Icons.Filled.TouchApp
                    SurfaceShowcaseBanner.PLACED -> Icons.Filled.OpenWith
                    else -> null
                },
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                lifecycle = rememberHostLifecycle(),
                onSessionFailure = { failure ->
                    arSessionFailed = true
                    // A nonfatal resume failure keeps the subject's anchor valid.
                    if (sessionState.onFailure(failure)) {
                        showcase = showcase.onRemoved()
                        planeDetected = false
                        cameraReady = false
                        isTracking = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                playbackDataset = arPlaybackDataset,
                // Fading the surfaces only stops drawing them: detection, hit tests and
                // the gestures on the subject keep working.
                planeRenderer = showcase.planesVisible,
                // Real furniture hides the plane marks only with both halves (#4228): a
                // session that produces depth, and the camera stream's depth pass.
                depthMode = Config.DepthMode.AUTOMATIC,
                cameraStream = cameraStream,
                sessionConfiguration = { _: Session, config: Config ->
                    config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                },
                onARCoreAvailability = {
                    arCoreAvailability = it
                    // Back to null is a retry starting: a retry that works must not then land on
                    // the scaffold's failure card.
                    if (it == null) arSessionFailed = false
                },
                arCoreAvailabilityOverlay = { ArAvailabilityStage(it) },
                onTrackingFailureChanged = { reason -> trackingFailureReason = reason },
                onSessionUpdated = { _, frame ->
                    sessionState.latestFrame = frame
                    cameraReady = true
                    isTracking = frame.camera.trackingState == TrackingState.TRACKING
                    if (!planeDetected) {
                        planeDetected = frame.getUpdatedTrackables(Plane::class.java)
                            .any { it.trackingState == TrackingState.TRACKING }
                    }
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { event: MotionEvent, node ->
                        // A tap on the subject itself is not a request to move it.
                        // Nothing to place until the subject is in.
                        val canPlace = node == null && subject.instance != null
                        val anchor = if (canPlace) sessionState.latestFrame?.floorHit(event)?.createAnchor() else null
                        if (anchor != null) {
                            val placedNode = sessionState.anchorNode
                            if (placedNode != null) {
                                // The setter detaches the anchor the subject was standing on.
                                placedNode.anchor = anchor
                                showcase = showcase.onRePlaced()
                            } else {
                                placedAnchor?.detach()
                                placedAnchor = anchor
                                showcase = showcase.onPlaced()
                            }
                        }
                    },
                    onMoveBegin = { _, _, node -> if (node != null) showcase = showcase.onMoveBegin() },
                    onMoveEnd = { _, _, _ -> showcase = showcase.onMoveEnd() },
                ),
            ) {
                placedAnchor?.let { anchor ->
                    // The subject's longest bounding-box dimension at its real size sizes the contact disc.
                    val widthMetres = subject.realSizeMetres
                    AnchorNode(
                        anchor = anchor,
                        apply = {
                            // Without this the node ignores every gesture its children
                            // forward to it, and the subject is nailed to where it was placed.
                            isEditable = true
                            // The subject lands where it was placed from: on a floor or a table,
                            // inside what the phone has actually seen of it.
                            moveHitTest = { frame, event -> frame.floorHit(event) }
                            sessionState.anchorNode = this
                        },
                    ) {
                        subject.instance?.let {
                            val bounds = remember(it) { it.model.restPoseBoundingBox }
                            // Drag goes up to the anchor, the twist stops at the pivot, the
                            // pinch stays on the model (#3735).
                            PivotedModelNode(
                                modelInstance = it,
                                assetRotation = Rotation(),
                                scaleToUnits = widthMetres,
                                groundBase = true,
                                // The surface guides can overlap when they come back during a
                                // drag. Keep the shadow out of the plane renderer's shadow map.
                                applyContent = { isShadowCaster = false },
                            ) {
                                // One decal in model space follows the anchor, twist and pinch.
                                val half = bounds.halfExtent
                                val center = bounds.center
                                val size = Size(half[0] * 3f, 0f, half[2] * 3f)
                                val model = parentNode
                                // The anchor and yaw pivot are rigid. Only the model's uniform
                                // fit and pinch scale convert the decal's half-diagonal to metres.
                                var metresPerUnit by remember(model) { mutableFloatStateOf(model.scale.x) }
                                DisposableEffect(model) {
                                    val listener = object : NodeEditingListener {
                                        override fun onScaleEdited(node: Node, edit: NodeScaleEdit) {
                                            if (edit.applied) metresPerUnit = edit.scale.x
                                        }
                                    }
                                    model.addEditingListener(listener)
                                    onDispose { model.removeEditingListener(listener) }
                                }
                                ContactShadow(
                                    size = size,
                                    position = Position(center[0], center[1] - half[1], center[2]),
                                ) {
                                    val decal = parentNode
                                    this@ARSceneView.GroundContact(
                                        center = { decal.takeIf { !it.isDestroyed && it.isVisible }?.worldPosition },
                                        radius = shadowContactRadius(size.x, size.z, metresPerUnit),
                                    )
                                }
                            }
                        }
                    }
                    if (widthMetres != null) {
                        GroundContact(
                            center = { sessionState.anchorNode?.takeUnless { it.isDestroyed }?.worldPosition },
                            radius = widthMetres / 2f,
                        )
                    }
                }
            }
            // #3341: silent while the SDK's "AR unavailable" card carries the reason.
            ARCoachingOverlay(
                guidance = guidance,
                cue = if (!LocalMotionSensorSilent.current && arCoreAvailability == null) guidance.cue else ArGuidanceCue.NONE,
                contentPadding = PaddingValues(bottom = LocalDemoChromeBottomInset.current),
            )
        }
    }
}

/** Where [event] hits a tracked floor or table inside its polygon, or `null`. */
private fun Frame.floorHit(event: MotionEvent): HitResult? {
    if (camera.trackingState != TrackingState.TRACKING) return null
    return hitTest(event).firstOrNull { result ->
        val plane = result.trackable
        plane is Plane &&
            plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
            plane.trackingState == TrackingState.TRACKING &&
            plane.subsumedBy == null &&
            plane.isPoseInPolygon(result.hitPose) &&
            result.distance <= MAX_PLACE_DISTANCE_METERS
    }
}

internal fun shadowContactRadius(width: Float, depth: Float, scale: Float): Float =
    hypot(width, depth) * 0.5f * scale

private const val MAX_PLACE_DISTANCE_METERS = 5.0f
