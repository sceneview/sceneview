package io.github.sceneview.demo.demos

import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Mat4
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.NodeScope
import io.github.sceneview.ar.ARCoachingOverlay
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.ArGuidanceCue
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.ar.rememberArGuidanceState
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ArAvailabilityStage
import io.github.sceneview.demo.common.CatalogueProduct
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.ForceTrackingFailureMenu
import io.github.sceneview.demo.common.ForcedTrackingFailure
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.common.arSessionFailedUnexplained
import io.github.sceneview.demo.common.rememberBundledSubject
import io.github.sceneview.demo.common.trackingFailureMessage
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.PinnedPlaneAttachment
import io.github.sceneview.demo.demos.internal.PlaneDiscoverySummary
import io.github.sceneview.demo.demos.internal.PlaneNodeSessionState
import io.github.sceneview.demo.demos.internal.PlaneNodeShowcase
import io.github.sceneview.demo.demos.internal.PlaneNodeShowcaseState
import io.github.sceneview.demo.demos.internal.PlaneSnapshot
import io.github.sceneview.demo.demos.internal.PlaneSurfaceRole
import io.github.sceneview.demo.demos.internal.ResolvedPlaneAttachment
import io.github.sceneview.demo.demos.internal.onFailure
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.toQuaternion
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.safeDestroyGeometry
import io.github.sceneview.toAabb
import kotlin.math.abs
import kotlin.math.hypot

/**
 * AR showcase demo — **Room surfaces** (`ar-plane-node`, #3959): one unified look at what
 * ARCore and `PlaneNode` understand about a room.
 *
 * - SDK surface marks (`PlaneRenderer`: dots on floors/tables, upright dashes on walls, rings on
 *   ceilings) paired with one crisp non-touchable perimeter outline per substantial [PlaneNode].
 * - One grounded Lantern (`khronos_lantern.glb`) automatically rests at the screen-center floor
 *   point (never auto-spawned onto noisy wall guesses) and stays world-anchored wherever you tap.
 * - Live HUD pill counts floors, tables, walls, and mapped m² as you move around the room.
 */
@Composable
fun ARPlaneNodeDemo(onBack: () -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val cameraNode = rememberARCameraNode(engine)

    val subject = rememberBundledSubject(
        modelLoader,
        DemoSubjects.arPlaneNode.assetPath,
        DemoSubjects.arPlaneNode.realSizeMetres,
    )
    val outlineMaterials = rememberRoleOutlineMaterials(materialLoader)

    val sessionState = remember { PlaneNodeSessionState<Session, Frame>() }
    var arSession by sessionState::arSession
    var totalDetected by remember { mutableIntStateOf(0) }
    var showcase by remember { mutableStateOf(PlaneNodeShowcaseState()) }
    var snapshots by remember { mutableStateOf<List<PlaneSnapshot>>(emptyList()) }
    var autoHostWorld by remember { mutableStateOf<Position?>(null) }
    var cameraY by remember { mutableStateOf<Float?>(null) }
    val lastSampleMs = remember { longArrayOf(0L) }
    val lastAutoSeedMs = remember { longArrayOf(0L) }
    val lastBootstrappedDetected = remember { intArrayOf(0) }
    val projMatrix = remember { FloatArray(16) }
    val viewMatrix = remember { FloatArray(16) }
    val viewProjMatrix = remember { FloatArray(16) }

    val planes by rememberDetectedPlanes(
        session = arSession,
        onAdded = { added -> totalDetected += added.size },
    )

    var arCoreAvailability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var arSessionFailed by remember { mutableStateOf(false) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var tapHintSeen by remember { mutableStateOf(false) }
    var resetFeedbackShown by remember { mutableStateOf(false) }

    val summary = remember(snapshots, cameraY) { PlaneNodeShowcase.summarize(snapshots, cameraY) }
    val locale = LocalLocale.current.platformLocale
    val roleLabels = mapOf(
        PlaneSurfaceRole.Floor to stringResource(R.string.demo_ar_plane_node_role_floor),
        PlaneSurfaceRole.Table to stringResource(R.string.demo_ar_plane_node_role_table),
        PlaneSurfaceRole.Wall to stringResource(R.string.demo_ar_plane_node_role_wall),
        PlaneSurfaceRole.Ceiling to stringResource(R.string.demo_ar_plane_node_role_ceiling),
    )

    LaunchedEffect(summary.totalCount > 0) {
        if (summary.totalCount > 0 && !tapHintSeen) {
            kotlinx.coroutines.delay(TAP_HINT_DURATION_MS)
            tapHintSeen = true
        }
    }
    LaunchedEffect(resetFeedbackShown) {
        if (resetFeedbackShown) {
            kotlinx.coroutines.delay(RESET_FEEDBACK_DURATION_MS)
            resetFeedbackShown = false
        }
    }

    val failure = ForcedTrackingFailure.override ?: trackingFailureReason
    val guidance = rememberArGuidanceState(
        cameraReady = cameraReady,
        isTracking = isTracking && failure == null,
        surfaceFound = totalDetected > 0 || summary.totalCount > 0,
        trackingFailureReason = failure,
    )

    DemoScaffold(
        monitorArMotionSensors = true,
        arSessionFailed = arSessionFailedUnexplained(arSessionFailed, arCoreAvailability),
        arOverlaysEnabled = arCoreAvailability == null,
        title = stringResource(R.string.demo_ar_plane_node_title),
        onBack = onBack,
        chromeToggleOnTap = false,
        dock = listOf(
            DockItem(
                icon = Icons.Filled.Grain,
                label = stringResource(R.string.demo_ar_plane_node_dock_surfaces_label),
                caption = stringResource(R.string.demo_ar_plane_node_dock_surfaces_caption),
                selected = showcase.surfacesVisible,
                onClick = { showcase = showcase.onToggleSurfaces() },
            ),
            DockItem(
                icon = Icons.Filled.Refresh,
                label = stringResource(R.string.ar_dock_reset_label),
                caption = stringResource(R.string.ar_dock_reset_caption),
                onClick = {
                    showcase = showcase.onReset()
                    val latestPose = sessionState.latestFrame?.camera?.pose
                    autoHostWorld = latestPose?.let { pose ->
                        val t = pose.translation
                        computeInitialHostWorldAnchor(snapshots, Position(t[0], t[1], t[2]), pose, t[1])
                    }
                    lastAutoSeedMs[0] = SystemClock.elapsedRealtime()
                    resetFeedbackShown = true
                },
            ),
        ),
        controls = if (DemoSettings.qaMode) {
            { ForceTrackingFailureMenu() }
        } else {
            null
        },
        topOverlay = {
            RoomSurfacesHudPill(
                summary = summary,
                areaText = PlaneNodeShowcase.formatAreaSqMeters(summary.totalAreaSqMeters, locale),
            )
        },
        bottomOverlay = {
            val coachingActive = arCoreAvailability != null || arSessionFailed || guidance.isCoaching
            val failureText = trackingFailureMessage(failure)
            val (text, tone, icon) = when {
                coachingActive -> Triple(null, DemoStatusTone.Progress, null)
                resetFeedbackShown -> Triple(
                    stringResource(R.string.demo_ar_plane_node_reset_feedback),
                    DemoStatusTone.Guidance,
                    Icons.Filled.Refresh,
                )
                failureText != null -> Triple(failureText, DemoStatusTone.Guidance, null)
                summary.totalCount == 0 -> Triple(
                    stringResource(R.string.demo_ar_plane_node_scan_prompt),
                    DemoStatusTone.Progress,
                    null,
                )
                !tapHintSeen -> Triple(
                    stringResource(R.string.demo_ar_plane_node_tap_hint),
                    DemoStatusTone.Guidance,
                    Icons.Filled.TouchApp,
                )
                else -> Triple(null, DemoStatusTone.Progress, null)
            }
            AnimatedVisibility(visible = text != null, enter = fadeIn(), exit = fadeOut()) {
                DemoStatusBanner(text = text, tone = tone, icon = icon)
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                lifecycle = rememberHostLifecycle(),
                onSessionFailure = { failure ->
                    arSessionFailed = true
                    if (sessionState.onFailure(failure)) {
                        snapshots = emptyList()
                        totalDetected = 0
                        lastBootstrappedDetected[0] = 0
                        cameraReady = false
                        isTracking = false
                        autoHostWorld = null
                        showcase = showcase.onReset()
                    }
                },
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                cameraNode = cameraNode,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                planeRenderer = showcase.surfacesVisible,
                depthMode = Config.DepthMode.AUTOMATIC,
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
                onSessionCreated = { session -> arSession = session },
                onARCoreAvailability = {
                    arCoreAvailability = it
                    if (it == null) arSessionFailed = false
                },
                arCoreAvailabilityOverlay = { ArAvailabilityStage(it) },
                onTrackingFailureChanged = { reason -> trackingFailureReason = reason },
                onSessionUpdated = { session, frame ->
                    sessionState.latestFrame = frame
                    cameraReady = true
                    val trackingNow = frame.camera.trackingState == TrackingState.TRACKING
                    isTracking = trackingNow
                    val nowMs = SystemClock.elapsedRealtime()
                    val detectedNow = totalDetected
                    val needsInitialPlacement = trackingNow &&
                        showcase.pinned == null &&
                        autoHostWorld == null &&
                        detectedNow > lastBootstrappedDetected[0]
                    if (!needsInitialPlacement && nowMs - lastSampleMs[0] < SNAPSHOT_INTERVAL_MS) return@ARSceneView
                    lastSampleMs[0] = nowMs
                    if (needsInitialPlacement) lastBootstrappedDetected[0] = detectedNow
                    val camPose = frame.camera.pose
                    val camTrans = camPose.translation
                    val camPos = Position(camTrans[0], camTrans[1], camTrans[2])
                    val prevY = cameraY
                    if (prevY == null || abs(camTrans[1] - prevY) >= CAMERA_Y_STEP_METERS) {
                        cameraY = camTrans[1]
                    }
                    val nextSnapshots = capturePlaneSnapshots(session, camPos)
                    val currentWorld = autoHostWorld
                    if (showcase.pinned == null) {
                        if (currentWorld == null) {
                            computeInitialHostWorldAnchor(nextSnapshots, camPos, camPose, camTrans[1])?.let {
                                autoHostWorld = it
                                lastAutoSeedMs[0] = nowMs
                            }
                        } else if (nowMs - lastAutoSeedMs[0] >= AUTO_REANCHOR_COOLDOWN_MS) {
                            frame.camera.getProjectionMatrix(projMatrix, 0, NEAR_CLIP_METERS, FAR_CLIP_METERS)
                            frame.camera.getViewMatrix(viewMatrix, 0)
                            Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
                            val topHeight = DemoSubjects.arPlaneNode.realSizeMetres + BADGE_GAP_METERS + BADGE_HEIGHT_METERS
                            if (!PlaneNodeShowcase.isLanternInSafeViewport(
                                    viewProj = viewProjMatrix,
                                    worldX = currentWorld.x,
                                    worldY = currentWorld.y,
                                    worldZ = currentWorld.z,
                                    topHeightMeters = topHeight,
                                )
                            ) {
                                val candidate = computeInitialHostWorldAnchor(nextSnapshots, camPos, camPose, camTrans[1])
                                if (candidate != null && PlaneNodeShowcase.shouldReanchorAutoLantern(
                                        viewProj = viewProjMatrix,
                                        currentX = currentWorld.x,
                                        currentY = currentWorld.y,
                                        currentZ = currentWorld.z,
                                        candidateX = candidate.x,
                                        candidateY = candidate.y,
                                        candidateZ = candidate.z,
                                        topHeightMeters = topHeight,
                                    )
                                ) {
                                    autoHostWorld = candidate
                                    lastAutoSeedMs[0] = nowMs
                                }
                            }
                        }
                    }
                    if (PlaneNodeShowcase.hasMeaningfulUpdate(snapshots, nextSnapshots)) {
                        snapshots = nextSnapshots
                    }
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { event: MotionEvent, node ->
                        // Outlines, badges, and contact shadows set isTouchable = false, so only
                        // the Lantern itself produces a non-null node here.
                        if (node != null) return@rememberOnGestureListener
                        val frame = sessionState.latestFrame ?: return@rememberOnGestureListener
                        val hit = frame.planeSurfaceHit(event) ?: return@rememberOnGestureListener
                        val plane = hit.trackable as? Plane ?: return@rememberOnGestureListener
                        val world = hit.hitPose.translation
                        showcase = showcase.onPinSurface(plane, world[0], world[1], world[2])
                        tapHintSeen = true
                    },
                ),
            ) {
                if (arSession == null) return@ARSceneView
                val snapshotsByKey = remember(snapshots) { snapshots.associateBy { it.key } }
                val activeHost = remember(showcase.pinned, autoHostWorld, summary.defaultHostKey, planes, snapshotsByKey) {
                    resolveHostAttachment(showcase.pinned, autoHostWorld, summary.defaultHostKey, planes, snapshotsByKey)
                }

                planes.forEach { plane ->
                    if (plane.subsumedBy != null) return@forEach
                    val snapshot = snapshotsByKey[plane]
                    val role = summary.rolesByKey[plane] ?: fallbackRole(plane.type)
                    val normalSign = snapshot?.normalSign ?: 1f

                    key(plane) {
                        PlaneNode(plane = plane) {
                            if (showcase.surfacesVisible && snapshot != null &&
                                PlaneNodeShowcase.isPlaneSubstantial(plane.type, snapshot.extentX, snapshot.extentZ, snapshot.area)
                            ) {
                                val ribbon = remember(snapshot) {
                                    PlaneNodeShowcase.buildContourRibbon(
                                        outlineXz = snapshot.outlineXz,
                                        halfWidth = CONTOUR_HALF_WIDTH_METERS,
                                        yOffset = CONTOUR_OFFSET_METERS * normalSign,
                                    )
                                }
                                ribbon?.let {
                                    PlaneOutlineMesh(
                                        engine = engine,
                                        mesh = it,
                                        material = outlineMaterials.forRole(role),
                                    )
                                }
                            }

                            if (activeHost?.planeKey == plane) {
                                val badge = snapshot?.let {
                                    PlaneNodeShowcase.formatSurfaceBadge(
                                        roleLabel = roleLabels.getValue(role),
                                        extentX = it.extentX,
                                        extentZ = it.extentZ,
                                        locale = locale,
                                    )
                                }
                                LanternOnPlane(
                                    arScope = this@ARSceneView,
                                    plane = plane,
                                    role = role,
                                    normalSign = normalSign,
                                    localX = activeHost.localX,
                                    localZ = activeHost.localZ,
                                    subject = subject,
                                    sizeMeters = DemoSubjects.arPlaneNode.realSizeMetres,
                                    badgeText = badge,
                                    cameraPositionProvider = { cameraNode.worldPosition },
                                )
                            }
                        }
                    }
                }
            }
            ARCoachingOverlay(
                guidance = guidance,
                cue = if (!LocalMotionSensorSilent.current && arCoreAvailability == null) guidance.cue else ArGuidanceCue.NONE,
                contentPadding = PaddingValues(bottom = LocalDemoChromeBottomInset.current),
            )
        }
    }
}

/** Visual-only render flags applied to plane contours and badges so floor taps reach the surface. */
internal data class PlaneOverlayConfig(
    val isShadowCaster: Boolean = false,
    val isShadowReceiver: Boolean = false,
    val isTouchable: Boolean = false,
    val isHittable: Boolean = false,
)

internal val PLANE_OVERLAY_CONFIG = PlaneOverlayConfig()

/**
 * Configures non-interactive visual overlays (contours and badges) so they never cast/receive
 * shadows and never intercept surface taps meant for moving the Lantern.
 */
internal fun configurePlaneOverlayNode(
    node: RenderableNode,
    priority: Int,
    config: PlaneOverlayConfig = PLANE_OVERLAY_CONFIG,
) {
    node.isShadowCaster = config.isShadowCaster
    node.isShadowReceiver = config.isShadowReceiver
    node.isTouchable = config.isTouchable
    node.isHittable = config.isHittable
    node.setPriority(priority)
}

@Composable
private fun NodeScope.PlaneOutlineMesh(
    engine: Engine,
    mesh: PlaneNodeShowcase.PlaneMeshData,
    material: MaterialInstance,
) {
    val geometry = remember(engine, mesh) {
        Geometry.Builder(PrimitiveType.TRIANGLES)
            .vertices(mesh.vertices)
            .indices(mesh.indices)
            .build(engine)
    }
    DisposableEffect(geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }
    MeshNode(
        primitiveType = PrimitiveType.TRIANGLES,
        vertexBuffer = geometry.vertexBuffer,
        indexBuffer = geometry.indexBuffer,
        boundingBox = geometry.boundingBox,
        materialInstance = material,
        apply = { configurePlaneOverlayNode(this, CONTOUR_PRIORITY) },
    )
}

@Composable
private fun NodeScope.LanternOnPlane(
    arScope: ARSceneScope,
    plane: Plane,
    role: PlaneSurfaceRole,
    normalSign: Float,
    localX: Float,
    localZ: Float,
    subject: CatalogueProduct,
    sizeMeters: Float,
    badgeText: String?,
    cameraPositionProvider: () -> Position,
) {
    val instance = subject.instance
    val grounding = remember(instance, sizeMeters) {
        val bounds = instance?.model?.restPoseBoundingBox?.toAabb()
        contactShadowGrounding(
            center = bounds?.center ?: Position(),
            halfExtent = bounds?.halfExtent ?: Size(0.5f),
            sizeMeters = sizeMeters,
        )
    }
    val shadowSpan = sizeMeters * SHADOW_SPAN_RATIO

    if (role == PlaneSurfaceRole.Wall) {
        Node(
            position = Position(x = localX, y = WALL_LIFT_METERS * normalSign, z = localZ),
            rotation = wallLocalEuler(plane, normalSign),
        ) {
            ContactShadow(
                size = Size(x = shadowSpan, y = shadowSpan, z = 0f),
                context = ContactShadowContext.Wall,
                normal = Direction(z = 1f),
                intensity = ContactShadowContext.Wall.intensity,
                position = Position(z = -0.004f),
            )
            if (instance != null) {
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = sizeMeters,
                    centerOrigin = Position(z = -1f),
                    autoAnimate = false,
                    apply = { isShadowCaster = false },
                )
            }
            if (badgeText != null) {
                SurfaceBadge(
                    text = badgeText,
                    position = Position(y = -(sizeMeters * 0.5f + BADGE_GAP_METERS), z = 0.04f),
                    cameraPositionProvider = cameraPositionProvider,
                )
            }
        }
    } else {
        val shadowContext = if (role == PlaneSurfaceRole.Table) ContactShadowContext.TableTop else ContactShadowContext.Floor
        ContactShadow(
            size = Size(x = shadowSpan, y = 0f, z = shadowSpan),
            context = shadowContext,
            normal = Direction(y = 1f),
            intensity = shadowContext.intensity,
            position = Position(x = localX, y = HORIZ_LIFT_METERS - 0.001f, z = localZ),
        ) {
            val decal = parentNode
            arScope.GroundContact(
                center = { decal.takeIf { !it.isDestroyed && it.isVisible }?.worldPosition },
                radius = shadowContactRadius(shadowSpan, shadowSpan, 1f),
            )
        }
        if (instance != null) {
            Node(position = Position(x = localX, y = HORIZ_LIFT_METERS, z = localZ)) {
                ModelNode(
                    modelInstance = instance,
                    scale = Scale(grounding.scale),
                    position = grounding.offset,
                    autoAnimate = false,
                    apply = { isShadowCaster = false },
                )
            }
        }
        if (badgeText != null) {
            SurfaceBadge(
                text = badgeText,
                position = Position(x = localX, y = grounding.height + BADGE_GAP_METERS, z = localZ),
                cameraPositionProvider = cameraPositionProvider,
            )
        }
    }
}

@Composable
private fun NodeScope.SurfaceBadge(
    text: String,
    position: Position,
    cameraPositionProvider: () -> Position,
) {
    val badgeFontSize = PlaneNodeShowcase.badgeFontSizePx(text)
    TextNode(
        text = text,
        fontSize = badgeFontSize,
        textColor = SceneViewTokens.ArOverlay.onScrim.toArgb(),
        backgroundColor = SceneViewTokens.ArOverlay.scrimLight.toArgb(),
        widthMeters = BADGE_WIDTH_METERS,
        heightMeters = BADGE_HEIGHT_METERS,
        position = position,
        cameraPositionProvider = cameraPositionProvider,
        apply = { configurePlaneOverlayNode(this, BADGE_PRIORITY) },
    )
}

@Composable
private fun RoomSurfacesHudPill(summary: PlaneDiscoverySummary, areaText: String) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = Modifier.overMediaEdge(shape),
        color = SceneViewTokens.Glass.scrim,
        contentColor = SceneViewTokens.Glass.onGlass,
        shape = shape,
    ) {
        if (summary.totalCount == 0) {
            Column(
                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Text(
                    text = stringResource(R.string.demo_ar_plane_node_scanning_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
                    RoleDotChip(FloorAccentColor, stringResource(R.string.demo_ar_plane_node_role_floor))
                    RoleDotChip(TableAccentColor, stringResource(R.string.demo_ar_plane_node_role_table))
                    RoleDotChip(WallAccentColor, stringResource(R.string.demo_ar_plane_node_role_wall))
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.floorCount > 0) {
                    RoleDotChip(
                        FloorAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_floor, summary.floorCount, summary.floorCount),
                    )
                }
                if (summary.tableCount > 0) {
                    RoleDotChip(
                        TableAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_table, summary.tableCount, summary.tableCount),
                    )
                }
                if (summary.wallCount > 0) {
                    RoleDotChip(
                        WallAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_wall, summary.wallCount, summary.wallCount),
                    )
                }
                if (summary.ceilingCount > 0) {
                    RoleDotChip(
                        CeilingAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_ceiling, summary.ceilingCount, summary.ceilingCount),
                    )
                }
                Text(
                    text = stringResource(R.string.demo_ar_plane_node_area_mapped_inline, areaText),
                    style = MaterialTheme.typography.labelMedium,
                    color = SceneViewTokens.Glass.onGlassMuted,
                )
            }
        }
    }
}

@Composable
private fun RoleDotChip(color: Color, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).background(color = color, shape = CircleShape))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = SceneViewTokens.Glass.onGlass)
    }
}

private class RoleOutlineMaterials(
    private val loader: MaterialLoader,
    val floor: MaterialInstance,
    val table: MaterialInstance,
    val wall: MaterialInstance,
    val ceiling: MaterialInstance,
) {
    fun forRole(role: PlaneSurfaceRole): MaterialInstance = when (role) {
        PlaneSurfaceRole.Floor -> floor
        PlaneSurfaceRole.Table -> table
        PlaneSurfaceRole.Wall -> wall
        PlaneSurfaceRole.Ceiling -> ceiling
    }

    fun destroyAll() {
        listOf(floor, table, wall, ceiling).forEach { loader.destroyMaterialInstance(it) }
    }
}

@Composable
private fun rememberRoleOutlineMaterials(loader: MaterialLoader): RoleOutlineMaterials {
    val materials = remember(loader) {
        fun line(color: Color, alpha: Float) = loader.createUnlitColorInstance(color.copy(alpha = alpha))
            .also { it.setCullingMode(Material.CullingMode.NONE) }
        RoleOutlineMaterials(
            loader = loader,
            floor = line(FloorAccentColor, 0.84f),
            table = line(TableAccentColor, 0.84f),
            wall = line(WallAccentColor, 0.78f),
            ceiling = line(CeilingAccentColor, 0.72f),
        )
    }
    DisposableEffect(materials) { onDispose { materials.destroyAll() } }
    return materials
}

private fun capturePlaneSnapshots(session: Session, cameraPos: Position): List<PlaneSnapshot> {
    val tracked = session.getAllTrackables(Plane::class.java)
    val result = ArrayList<PlaneSnapshot>(tracked.size)
    for (plane in tracked) {
        if (plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null) continue
        val limit = plane.polygon.limit()
        if (limit < 6) continue
        val outline = FloatArray(limit)
        plane.polygon.duplicate().get(outline)
        val center = plane.centerPose.translation
        val axis = plane.centerPose.getTransformedAxis(1, 1f)
        val dot = axis[0] * (cameraPos.x - center[0]) +
            axis[1] * (cameraPos.y - center[1]) +
            axis[2] * (cameraPos.z - center[2])
        result += PlaneSnapshot(
            key = plane,
            type = plane.type,
            centerY = center[1],
            extentX = plane.extentX,
            extentZ = plane.extentZ,
            area = PlaneNodeShowcase.polygonArea(outline),
            outlineXz = outline,
            normalSign = if (dot >= 0f) 1f else -1f,
        )
    }
    return result
}

private fun computeInitialHostWorldAnchor(
    snapshots: List<PlaneSnapshot>,
    cameraPos: Position,
    cameraPose: Pose,
    cameraY: Float,
): Position? {
    val summary = PlaneNodeShowcase.summarize(snapshots, cameraY)
    val hostPlane = summary.defaultHostKey as? Plane ?: return null
    val snapshot = snapshots.firstOrNull { it.key == hostPlane } ?: return null
    val look = cameraPose.getTransformedAxis(2, -1f)
    val up = cameraPose.getTransformedAxis(1, 1f)
    val planeY = hostPlane.centerPose.ty()
    val (wx, wz) = PlaneNodeShowcase.screenCenterPointOnHorizontalPlane(
        camPosX = cameraPos.x,
        camPosY = cameraPos.y,
        camPosZ = cameraPos.z,
        lookX = look[0],
        lookY = look[1],
        lookZ = look[2],
        planeY = planeY,
        upX = up[0],
        upY = up[1],
        upZ = up[2],
        fallbackDistance = FOREGROUND_DISTANCE_METERS,
    )
    val localTarget = hostPlane.centerPose.inverse().transformPoint(floatArrayOf(wx, planeY, wz))
    val (lx, lz) = PlaneNodeShowcase.clampPointToPolygon(snapshot.outlineXz, localTarget[0], localTarget[2])
    val world = hostPlane.centerPose.transformPoint(floatArrayOf(lx, 0f, lz))
    return Position(world[0], world[1], world[2])
}

private fun resolveHostAttachment(
    pinned: PinnedPlaneAttachment?,
    autoWorld: Position?,
    defaultKey: Any?,
    planes: List<Plane>,
    snapshotsByKey: Map<Any, PlaneSnapshot>,
): ResolvedPlaneAttachment? {
    if (pinned != null) {
        val survivor = PlaneNodeShowcase.resolveSurvivingPlane(pinned.planeKey as? Plane)
        if (survivor != null && survivor in planes && survivor.trackingState == TrackingState.TRACKING) {
            val local = survivor.centerPose.inverse()
                .transformPoint(floatArrayOf(pinned.worldX, pinned.worldY, pinned.worldZ))
            return ResolvedPlaneAttachment(survivor, local[0], local[2])
        }
    }
    val host = (defaultKey as? Plane)?.let { PlaneNodeShowcase.resolveSurvivingPlane(it) }
        ?.takeIf { it in planes && it.trackingState == TrackingState.TRACKING }
        ?: return null
    val world = autoWorld ?: return null
    val local = host.centerPose.inverse().transformPoint(floatArrayOf(world.x, world.y, world.z))
    val snapshot = snapshotsByKey[host]
    val (lx, lz) = if (snapshot != null && !PlaneNodeShowcase.isPointInPolygonXz(snapshot.outlineXz, local[0], local[2])) {
        PlaneNodeShowcase.clampPointToPolygon(snapshot.outlineXz, local[0], local[2])
    } else {
        local[0] to local[2]
    }
    return ResolvedPlaneAttachment(host, lx, lz)
}

private fun wallLocalEuler(plane: Plane, normalSign: Float): Rotation {
    val axis = plane.centerPose.getTransformedAxis(1, 1f)
    val roomNormal = Direction(axis[0] * normalSign, axis[1] * normalSign, axis[2] * normalSign)
    if (roomNormal.x * roomNormal.x + roomNormal.z * roomNormal.z <= 1e-6f) return Rotation()
    val forward = normalize(roomNormal)
    val right = normalize(cross(Direction(0f, 1f, 0f), forward))
    val up = normalize(cross(forward, right))
    val worldQuat = Mat4(right = right, up = up, forward = forward).toQuaternion()
    val worldWallRot = Pose.makeRotation(worldQuat.x, worldQuat.y, worldQuat.z, worldQuat.w)
    val q = plane.centerPose.extractRotation().inverse().compose(worldWallRot).rotationQuaternion
    return Quaternion(q[0], q[1], q[2], q[3]).toEulerAngles()
}

private fun fallbackRole(type: Plane.Type): PlaneSurfaceRole = when (type) {
    Plane.Type.VERTICAL -> PlaneSurfaceRole.Wall
    Plane.Type.HORIZONTAL_DOWNWARD_FACING -> PlaneSurfaceRole.Ceiling
    else -> PlaneSurfaceRole.Floor
}

private fun Frame.planeSurfaceHit(event: MotionEvent): HitResult? {
    if (camera.trackingState != TrackingState.TRACKING) return null
    return hitTest(event).firstOrNull { result ->
        val plane = result.trackable
        if (plane !is Plane ||
            plane.trackingState != TrackingState.TRACKING ||
            plane.subsumedBy != null ||
            plane.type == Plane.Type.HORIZONTAL_DOWNWARD_FACING ||
            !plane.isPoseInPolygon(result.hitPose) ||
            result.distance > MAX_PLACE_DISTANCE_METERS
        ) {
            return@firstOrNull false
        }
        val limit = plane.polygon.limit()
        if (limit < 6) return@firstOrNull false
        val outline = FloatArray(limit)
        plane.polygon.duplicate().get(outline)
        PlaneNodeShowcase.isPlaneSubstantial(
            type = plane.type,
            extentX = plane.extentX,
            extentZ = plane.extentZ,
            area = PlaneNodeShowcase.polygonArea(outline),
        )
    }
}

internal fun shadowContactRadius(width: Float, depth: Float, scale: Float): Float =
    hypot(width, depth) * 0.5f * scale

private val FloorAccentColor = SceneViewTokens.ArOverlay.meshGround
private val TableAccentColor = Color(0xFF00D4B8)
private val WallAccentColor = SceneViewTokens.ArOverlay.meshStructure
private val CeilingAccentColor = Color(0xFFF5B942)

private const val SNAPSHOT_INTERVAL_MS = 300L
private const val CAMERA_Y_STEP_METERS = 0.04f
private const val TAP_HINT_DURATION_MS = 5_000L
private const val RESET_FEEDBACK_DURATION_MS = 2_000L
private const val AUTO_REANCHOR_COOLDOWN_MS = 1_000L
private const val NEAR_CLIP_METERS = 0.1f
private const val FAR_CLIP_METERS = 50f
private const val CONTOUR_HALF_WIDTH_METERS = 0.006f
private const val CONTOUR_OFFSET_METERS = 0.004f
private const val HORIZ_LIFT_METERS = 0.005f
private const val WALL_LIFT_METERS = 0.012f
/** Exact 4:1 ratio matching `TextNode`'s default 512×128 bitmap so text never stretches. */
private const val BADGE_WIDTH_METERS = 0.32f
private const val BADGE_HEIGHT_METERS = 0.08f
private const val BADGE_GAP_METERS = 0.06f
private const val FOREGROUND_DISTANCE_METERS = 1.15f
private const val SHADOW_SPAN_RATIO = 1.45f
private const val CONTOUR_PRIORITY = 5
private const val BADGE_PRIORITY = 7
private const val MAX_PLACE_DISTANCE_METERS = 5.0f
