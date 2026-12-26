package io.github.sceneview.demo.demos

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalDensity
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
import io.github.sceneview.SceneScope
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
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.safeDestroyGeometry
import io.github.sceneview.toAabb
import kotlin.math.abs
import kotlin.math.hypot

/**
 * AR showcase demo — **Room surfaces** (`ar-plane-node`, #3959): shows what `PlaneNode` and
 * ARCore understand about a room from the very first frame a plane appears:
 *
 * - **SDK surface marks** (`PlaneRenderer`: white dots on floors and tables, upright dashes on
 *   walls, hollow rings on ceilings) softly occluded behind nearer furniture via
 *   `DepthMode.AUTOMATIC` while keeping hardware camera-stream depth off so floor outlines stay unbroken.
 * - **Live growing polygon outlines & translucent fills** drawn in each [PlaneNode]'s own local
 *   XZ polygon as ARCore expands it while the phone moves.
 * - **Semantic role badges & real grounded 3D objects** automatically attached per detected role
 *   (`Floor` plant, `Table` ceramic vase, `Wall` clock with wall contact shadow) so a first-time
 *   visitor sees both plane boundaries and real anchored objects immediately, and can tap any
 *   outlined surface to move an object there.
 */
@Composable
fun ARPlaneNodeDemo(onBack: () -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val cameraNode = rememberARCameraNode(engine)

    val floorSubject = rememberBundledSubject(
        modelLoader,
        DemoSubjects.arPlaneNodeFloor.assetPath,
        DemoSubjects.arPlaneNodeFloor.realSizeMetres,
    )
    val tableSubject = rememberBundledSubject(
        modelLoader,
        DemoSubjects.arPlaneNodeTable.assetPath,
        DemoSubjects.arPlaneNodeTable.realSizeMetres,
    )
    val wallSubject = rememberBundledSubject(
        modelLoader,
        DemoSubjects.arPlaneNodeWall.assetPath,
        DemoSubjects.arPlaneNodeWall.realSizeMetres,
    )

    val materials = rememberRoleMaterials(materialLoader)
    val sessionState = remember { PlaneNodeSessionState<Session, Frame>() }
    var arSession by sessionState::arSession
    var totalDetected by remember { mutableIntStateOf(0) }
    var showcase by remember { mutableStateOf(PlaneNodeShowcaseState()) }
    var snapshots by remember { mutableStateOf<List<PlaneSnapshot>>(emptyList()) }
    var anchoredFloorWorld by remember { mutableStateOf<Position?>(null) }
    var cameraPosition by remember { mutableStateOf(Position()) }
    var cameraY by remember { mutableStateOf<Float?>(null) }
    val lastSnapshotSampleMs = remember { longArrayOf(0L) }
    val lastAutoFloorAnchorMs = remember { longArrayOf(0L) }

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

    val summary = remember(snapshots, cameraY) {
        PlaneNodeShowcase.summarize(snapshots, cameraY)
    }

    val locale = LocalLocale.current.platformLocale
    val labelsFontSize = with(LocalDensity.current) {
        SceneViewTokens.Type.card.fontSize.toPx()
    }
    val floorRoleLabel = stringResource(R.string.demo_ar_plane_node_role_floor)
    val tableRoleLabel = stringResource(R.string.demo_ar_plane_node_role_table)
    val wallRoleLabel = stringResource(R.string.demo_ar_plane_node_role_wall)
    val ceilingRoleLabel = stringResource(R.string.demo_ar_plane_node_role_ceiling)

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
                label = stringResource(R.string.demo_ar_plane_node_dock_marks_label),
                caption = stringResource(R.string.demo_ar_plane_node_dock_marks_caption),
                selected = showcase.marksVisible,
                onClick = { showcase = showcase.onToggleMarks() },
            ),
            DockItem(
                icon = Icons.Outlined.AspectRatio,
                label = stringResource(R.string.demo_ar_plane_node_dock_outlines_label),
                caption = stringResource(R.string.demo_ar_plane_node_dock_outlines_caption),
                selected = showcase.outlinesVisible,
                onClick = { showcase = showcase.onToggleOutlines() },
            ),
            DockItem(
                icon = Icons.Outlined.Category,
                label = stringResource(R.string.demo_ar_plane_node_dock_objects_label),
                caption = stringResource(R.string.demo_ar_plane_node_dock_objects_caption),
                selected = showcase.objectsVisible,
                onClick = { showcase = showcase.onToggleObjects() },
            ),
        ),
        controls = {
            Text(
                text = stringResource(R.string.demo_ar_plane_node_controls_about),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(SceneViewTokens.Space.md))
            SwitchRow(
                label = stringResource(R.string.demo_ar_plane_node_switch_marks),
                checked = showcase.marksVisible,
                hint = stringResource(R.string.demo_ar_plane_node_switch_marks_hint),
                onCheckedChange = { showcase = showcase.copy(marksVisible = it) },
            )
            SwitchRow(
                label = stringResource(R.string.demo_ar_plane_node_switch_outlines),
                checked = showcase.outlinesVisible,
                hint = stringResource(R.string.demo_ar_plane_node_switch_outlines_hint),
                onCheckedChange = { showcase = showcase.copy(outlinesVisible = it) },
            )
            SwitchRow(
                label = stringResource(R.string.demo_ar_plane_node_switch_labels),
                checked = showcase.labelsVisible,
                onCheckedChange = { showcase = showcase.copy(labelsVisible = it) },
            )
            SwitchRow(
                label = stringResource(R.string.demo_ar_plane_node_switch_objects),
                checked = showcase.objectsVisible,
                onCheckedChange = { showcase = showcase.copy(objectsVisible = it) },
            )
            Spacer(Modifier.height(SceneViewTokens.Space.sm))
            OutlinedButton(
                onClick = {
                    showcase = showcase.onReset()
                    anchoredFloorWorld = null
                    resetFeedbackShown = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.demo_ar_plane_node_reset_button))
            }
            if (DemoSettings.qaMode) {
                Spacer(Modifier.height(SceneViewTokens.Space.sm))
                ForceTrackingFailureMenu()
            }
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
            val statusText: String?
            val statusTone: DemoStatusTone
            val statusIcon: androidx.compose.ui.graphics.vector.ImageVector?
            when {
                coachingActive -> {
                    statusText = null
                    statusTone = DemoStatusTone.Progress
                    statusIcon = null
                }
                resetFeedbackShown -> {
                    statusText = stringResource(R.string.demo_ar_plane_node_reset_feedback)
                    statusTone = DemoStatusTone.Guidance
                    statusIcon = Icons.Outlined.Category
                }
                failureText != null -> {
                    statusText = failureText
                    statusTone = DemoStatusTone.Guidance
                    statusIcon = null
                }
                summary.totalCount == 0 -> {
                    statusText = stringResource(R.string.demo_ar_plane_node_scan_prompt)
                    statusTone = DemoStatusTone.Progress
                    statusIcon = null
                }
                !tapHintSeen -> {
                    statusText = stringResource(R.string.demo_ar_plane_node_tap_hint)
                    statusTone = DemoStatusTone.Guidance
                    statusIcon = Icons.Filled.TouchApp
                }
                else -> {
                    statusText = null
                    statusTone = DemoStatusTone.Progress
                    statusIcon = null
                }
            }
            AnimatedVisibility(
                visible = statusText != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                DemoStatusBanner(
                    text = statusText,
                    tone = statusTone,
                    icon = statusIcon,
                )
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
                        cameraReady = false
                        isTracking = false
                        anchoredFloorWorld = null
                        showcase = showcase.onReset()
                    }
                },
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                cameraNode = cameraNode,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                planeRenderer = showcase.marksVisible,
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
                    isTracking = frame.camera.trackingState == TrackingState.TRACKING
                    val camTrans = frame.camera.pose.translation
                    val camPos = Position(camTrans[0], camTrans[1], camTrans[2])
                    val nowMs = SystemClock.elapsedRealtime()
                    if (nowMs - lastSnapshotSampleMs[0] >= SNAPSHOT_INTERVAL_MS) {
                        lastSnapshotSampleMs[0] = nowMs
                        cameraPosition = camPos
                        val prevY = cameraY
                        if (prevY == null || abs(camTrans[1] - prevY) >= CAMERA_Y_STEP_METERS) {
                            cameraY = camTrans[1]
                        }
                        val nextSnapshots = capturePlaneSnapshots(session, camPos)
                        val forward = frame.camera.pose.getTransformedAxis(2, -1f)
                        val currentFloorAnchor = anchoredFloorWorld
                        val shouldSeedAutoFloor = showcase.pinnedFloor == null && (
                            currentFloorAnchor == null || (
                                nowMs - lastAutoFloorAnchorMs[0] >= AUTO_FLOOR_REANCHOR_COOLDOWN_MS &&
                                    PlaneNodeShowcase.isAutoPreviewOffscreen(
                                        camPosX = camPos.x,
                                        camPosZ = camPos.z,
                                        forwardX = forward[0],
                                        forwardZ = forward[2],
                                        targetX = currentFloorAnchor.x,
                                        targetZ = currentFloorAnchor.z,
                                    )
                                )
                            )
                        if (shouldSeedAutoFloor) {
                            computeInitialFloorWorldAnchor(
                                snapshots = nextSnapshots,
                                cameraPos = camPos,
                                cameraPose = frame.camera.pose,
                                cameraY = camTrans[1],
                            )?.let {
                                anchoredFloorWorld = it
                                lastAutoFloorAnchorMs[0] = nowMs
                            }
                        }
                        if (PlaneNodeShowcase.hasMeaningfulUpdate(snapshots, nextSnapshots)) {
                            snapshots = nextSnapshots
                        }
                    }
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { event: MotionEvent, _ ->
                        val frame = sessionState.latestFrame ?: return@rememberOnGestureListener
                        val hit = frame.planeSurfaceHit(event) ?: return@rememberOnGestureListener
                        val plane = hit.trackable as? Plane ?: return@rememberOnGestureListener
                        val localPos = plane.centerPose.inverse().transformPoint(hit.hitPose.translation)
                        val role = summary.rolesByKey[plane] ?: PlaneNodeShowcase.classifyRole(
                            plane = PlaneSnapshot(
                                key = plane,
                                type = plane.type,
                                centerX = plane.centerPose.tx(),
                                centerY = plane.centerPose.ty(),
                                centerZ = plane.centerPose.tz(),
                                extentX = plane.extentX,
                                extentZ = plane.extentZ,
                                area = 0f,
                                outlineXz = FloatArray(0),
                            ),
                            floorY = null,
                            cameraY = cameraY,
                        )
                        showcase = showcase.onPinSurface(role, plane, localPos[0], localPos[2])
                        tapHintSeen = true
                    },
                ),
            ) {
                val snapshotsByKey = remember(snapshots) { snapshots.associateBy { it.key } }
                val activeFloorPin = remember(
                    showcase.pinnedFloor,
                    anchoredFloorWorld,
                    summary.defaultFloorKey,
                    planes,
                    snapshotsByKey,
                ) {
                    resolveHorizontalAttachment(
                        pinned = showcase.pinnedFloor,
                        anchoredWorld = anchoredFloorWorld,
                        defaultKey = summary.defaultFloorKey,
                        planes = planes,
                        snapshotsByKey = snapshotsByKey,
                    )
                }
                val activeTablePin = remember(showcase.pinnedTable, summary.defaultTableKey, planes) {
                    resolveAttachment(showcase.pinnedTable, summary.defaultTableKey, planes)
                }
                val activeWallPin = remember(showcase.pinnedWall, summary.defaultWallKey, planes) {
                    resolveAttachment(showcase.pinnedWall, summary.defaultWallKey, planes)
                }

                planes.forEach { plane ->
                    if (plane.subsumedBy != null) return@forEach
                    val snapshot = snapshotsByKey[plane]
                    val role = summary.rolesByKey[plane] ?: fallbackRole(plane.type)
                    val roleLabel = when (role) {
                        PlaneSurfaceRole.Floor -> floorRoleLabel
                        PlaneSurfaceRole.Table -> tableRoleLabel
                        PlaneSurfaceRole.Wall -> wallRoleLabel
                        PlaneSurfaceRole.Ceiling -> ceilingRoleLabel
                    }
                    val hostsFloor = showcase.objectsVisible && activeFloorPin?.planeKey == plane
                    val hostsTable = showcase.objectsVisible && !hostsFloor && activeTablePin?.planeKey == plane
                    val hostsWall = showcase.objectsVisible && !hostsFloor && !hostsTable && activeWallPin?.planeKey == plane
                    val roleMaterials = materials.forRole(role)
                    val normalSign = snapshot?.normalSign ?: 1f

                    key(plane) {
                        PlaneNode(plane = plane) {
                            if (showcase.outlinesVisible && snapshot != null &&
                                PlaneNodeShowcase.isPlaneSubstantial(plane.type, snapshot.extentX, snapshot.extentZ)
                            ) {
                                val fillMesh = remember(snapshot) {
                                    PlaneNodeShowcase.buildConvexFill(
                                        outlineXz = snapshot.outlineXz,
                                        yOffset = FILL_OFFSET_METERS * normalSign,
                                    )
                                }
                                val ribbonMesh = remember(snapshot) {
                                    PlaneNodeShowcase.buildContourRibbon(
                                        outlineXz = snapshot.outlineXz,
                                        halfWidth = if (role == PlaneSurfaceRole.Wall) WALL_BORDER_HALF_WIDTH_METERS else FLOOR_BORDER_HALF_WIDTH_METERS,
                                        yOffset = CONTOUR_OFFSET_METERS * normalSign,
                                    )
                                }
                                fillMesh?.let { mesh ->
                                    PlanePolygonMesh(
                                        engine = engine,
                                        mesh = mesh,
                                        material = roleMaterials.fill,
                                        priority = FILL_PRIORITY,
                                    )
                                }
                                ribbonMesh?.let { mesh ->
                                    PlanePolygonMesh(
                                        engine = engine,
                                        mesh = mesh,
                                        material = roleMaterials.outline,
                                        priority = CONTOUR_PRIORITY,
                                    )
                                }
                            }

                            val floorAnchor = if (hostsFloor) activeFloorPin else null
                            val tableAnchor = if (hostsTable) activeTablePin else null
                            val wallAnchor = if (hostsWall) activeWallPin else null
                            val showBadge = showcase.labelsVisible && snapshot != null && plane in summary.labelKeys
                            val badgeText = if (showBadge && snapshot != null) {
                                PlaneNodeShowcase.formatSurfaceBadge(
                                    roleLabel = roleLabel,
                                    extentX = snapshot.extentX,
                                    extentZ = snapshot.extentZ,
                                    locale = locale,
                                )
                            } else {
                                null
                            }

                            if (floorAnchor != null) {
                                if (showcase.outlinesVisible) {
                                    val collarRing = remember(floorAnchor.localX, floorAnchor.localZ, normalSign) {
                                        PlaneNodeShowcase.buildSurfaceRing(
                                            centerX = floorAnchor.localX,
                                            centerZ = floorAnchor.localZ,
                                            innerRadius = 0.22f,
                                            outerRadius = 0.24f,
                                            yOffset = CONTOUR_OFFSET_METERS * normalSign,
                                        )
                                    }
                                    PlanePolygonMesh(
                                        engine = engine,
                                        mesh = collarRing,
                                        material = roleMaterials.outline,
                                        priority = CONTOUR_PRIORITY,
                                    )
                                }
                                HorizontalSubjectOnPlane(
                                    arScope = this@ARSceneView,
                                    plane = plane,
                                    localX = floorAnchor.localX,
                                    localZ = floorAnchor.localZ,
                                    cameraWorldPosition = cameraPosition,
                                    subject = floorSubject,
                                    sizeMeters = DemoSubjects.arPlaneNodeFloor.realSizeMetres,
                                    shadowContext = ContactShadowContext.Floor,
                                    badgeText = badgeText,
                                    labelsFontSize = labelsFontSize,
                                )
                            } else if (tableAnchor != null) {
                                if (showcase.outlinesVisible) {
                                    val collarRing = remember(tableAnchor.localX, tableAnchor.localZ, normalSign) {
                                        PlaneNodeShowcase.buildSurfaceRing(
                                            centerX = tableAnchor.localX,
                                            centerZ = tableAnchor.localZ,
                                            innerRadius = 0.14f,
                                            outerRadius = 0.156f,
                                            yOffset = CONTOUR_OFFSET_METERS * normalSign,
                                        )
                                    }
                                    PlanePolygonMesh(
                                        engine = engine,
                                        mesh = collarRing,
                                        material = roleMaterials.outline,
                                        priority = CONTOUR_PRIORITY,
                                    )
                                }
                                HorizontalSubjectOnPlane(
                                    arScope = this@ARSceneView,
                                    plane = plane,
                                    localX = tableAnchor.localX,
                                    localZ = tableAnchor.localZ,
                                    cameraWorldPosition = cameraPosition,
                                    subject = tableSubject,
                                    sizeMeters = DemoSubjects.arPlaneNodeTable.realSizeMetres,
                                    shadowContext = ContactShadowContext.TableTop,
                                    badgeText = badgeText,
                                    labelsFontSize = labelsFontSize,
                                )
                            } else if (wallAnchor != null) {
                                if (showcase.outlinesVisible) {
                                    val wallRing = remember(wallAnchor.localX, wallAnchor.localZ, normalSign) {
                                        PlaneNodeShowcase.buildSurfaceRing(
                                            centerX = wallAnchor.localX,
                                            centerZ = wallAnchor.localZ,
                                            innerRadius = 0.19f,
                                            outerRadius = 0.208f,
                                            yOffset = CONTOUR_OFFSET_METERS * normalSign,
                                        )
                                    }
                                    PlanePolygonMesh(
                                        engine = engine,
                                        mesh = wallRing,
                                        material = roleMaterials.outline,
                                        priority = CONTOUR_PRIORITY,
                                    )
                                }
                                WallClockOnPlane(
                                    plane = plane,
                                    normalSign = normalSign,
                                    localX = wallAnchor.localX,
                                    localZ = wallAnchor.localZ,
                                    cameraWorldPosition = cameraPosition,
                                    subject = wallSubject,
                                    sizeMeters = DemoSubjects.arPlaneNodeWall.realSizeMetres,
                                    badgeText = badgeText,
                                    labelsFontSize = labelsFontSize,
                                )
                            } else if (badgeText != null) {
                                SurfaceBadgeTextNode(
                                    text = badgeText,
                                    labelsFontSize = labelsFontSize,
                                    position = Position(x = 0f, y = UNOCCUPIED_BADGE_OFFSET_METERS * normalSign, z = 0f),
                                    cameraWorldPosition = cameraPosition,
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

@Composable
private fun RoomSurfacesHudPill(
    summary: PlaneDiscoverySummary,
    areaText: String,
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = Modifier.overMediaEdge(shape),
        color = SceneViewTokens.Glass.scrim,
        contentColor = SceneViewTokens.Glass.onGlass,
        shape = shape,
    ) {
        if (summary.totalCount == 0) {
            Column(
                modifier = Modifier.padding(
                    horizontal = SceneViewTokens.Space.md,
                    vertical = SceneViewTokens.Space.sm,
                ),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Text(
                    text = stringResource(R.string.demo_ar_plane_node_scanning_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoleLegendChip(FloorAccentColor, stringResource(R.string.demo_ar_plane_node_role_floor))
                    RoleLegendChip(TableAccentColor, stringResource(R.string.demo_ar_plane_node_role_table))
                    RoleLegendChip(WallAccentColor, stringResource(R.string.demo_ar_plane_node_role_wall))
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        horizontal = SceneViewTokens.Space.md,
                        vertical = SceneViewTokens.Space.sm,
                    ),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.floorCount > 0) {
                    RoleLegendChip(
                        FloorAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_floor, summary.floorCount, summary.floorCount),
                    )
                }
                if (summary.tableCount > 0) {
                    RoleLegendChip(
                        TableAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_table, summary.tableCount, summary.tableCount),
                    )
                }
                if (summary.wallCount > 0) {
                    RoleLegendChip(
                        WallAccentColor,
                        pluralStringResource(R.plurals.demo_ar_plane_node_count_wall, summary.wallCount, summary.wallCount),
                    )
                }
                if (summary.ceilingCount > 0) {
                    RoleLegendChip(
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
private fun RoleLegendChip(color: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color = color, shape = CircleShape),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = SceneViewTokens.Glass.onGlass,
        )
    }
}

@Composable
private fun SceneScope.PlanePolygonMesh(
    engine: Engine,
    mesh: PlaneNodeShowcase.PlaneMeshData,
    material: MaterialInstance,
    priority: Int,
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
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
            setPriority(priority)
        },
    )
}

@Composable
private fun NodeScope.HorizontalSubjectOnPlane(
    arScope: ARSceneScope,
    plane: Plane,
    localX: Float,
    localZ: Float,
    cameraWorldPosition: Position,
    subject: CatalogueProduct,
    sizeMeters: Float,
    shadowContext: ContactShadowContext,
    badgeText: String?,
    labelsFontSize: Float,
) {
    val localCam = plane.centerPose.inverse().transformPoint(
        floatArrayOf(cameraWorldPosition.x, cameraWorldPosition.y, cameraWorldPosition.z),
    )
    val yaw = PlaneNodeShowcase.facingYawDegrees(localCam[0] - localX, localCam[2] - localZ)
    val instance = subject.instance
    val grounding = remember(instance, sizeMeters) {
        val bounds = instance?.model?.restPoseBoundingBox?.toAabb()
        contactShadowGrounding(
            center = bounds?.center ?: Position(),
            halfExtent = bounds?.halfExtent ?: Size(0.5f),
            sizeMeters = sizeMeters,
        )
    }
    val shadowExtent = sizeMeters * HORIZONTAL_SHADOW_SPAN
    ContactShadow(
        size = Size(x = shadowExtent, y = 0f, z = shadowExtent),
        context = shadowContext,
        normal = Direction(y = 1f),
        intensity = shadowContext.intensity,
        position = Position(x = localX, y = PROP_SURFACE_LIFT_METERS - 0.001f, z = localZ),
    ) {
        val decal = parentNode
        arScope.GroundContact(
            center = { decal.takeIf { !it.isDestroyed && it.isVisible }?.worldPosition },
            radius = shadowContactRadius(shadowExtent, shadowExtent, 1f),
        )
    }
    if (instance != null) {
        Node(
            position = Position(x = localX, y = PROP_SURFACE_LIFT_METERS, z = localZ),
            rotation = Rotation(y = yaw),
        ) {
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
        SurfaceBadgeTextNode(
            text = badgeText,
            labelsFontSize = labelsFontSize,
            position = Position(x = localX, y = grounding.height + SUBJECT_BADGE_GAP_METERS, z = localZ),
            cameraWorldPosition = cameraWorldPosition,
        )
    }
}

@Composable
private fun NodeScope.WallClockOnPlane(
    plane: Plane,
    normalSign: Float,
    localX: Float,
    localZ: Float,
    cameraWorldPosition: Position,
    subject: CatalogueProduct,
    sizeMeters: Float,
    badgeText: String?,
    labelsFontSize: Float,
) {
    val wallEuler = wallClockLocalEuler(plane, normalSign)
    val shadowSize = sizeMeters * WALL_SHADOW_SPAN
    Node(
        position = Position(x = localX, y = WALL_CLOCK_LIFT_METERS * normalSign, z = localZ),
        rotation = wallEuler,
    ) {
        ContactShadow(
            size = Size(x = shadowSize, y = shadowSize, z = 0f),
            context = ContactShadowContext.Wall,
            normal = Direction(z = 1f),
            intensity = ContactShadowContext.Wall.intensity,
            position = Position(x = 0f, y = 0f, z = -0.005f),
        )
        subject.instance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = sizeMeters,
                centerOrigin = Position(z = -1f),
                autoAnimate = false,
                apply = { isShadowCaster = false },
            )
        }
        if (badgeText != null) {
            SurfaceBadgeTextNode(
                text = badgeText,
                labelsFontSize = labelsFontSize,
                position = Position(x = 0f, y = -(sizeMeters * 0.5f + SUBJECT_BADGE_GAP_METERS), z = 0.04f),
                cameraWorldPosition = cameraWorldPosition,
            )
        }
    }
}

@Composable
private fun SceneScope.SurfaceBadgeTextNode(
    text: String,
    labelsFontSize: Float,
    position: Position,
    cameraWorldPosition: Position,
) {
    TextNode(
        text = text,
        fontSize = labelsFontSize,
        textColor = SceneViewTokens.ArOverlay.onScrim.toArgb(),
        backgroundColor = SceneViewTokens.ArOverlay.scrimLight.toArgb(),
        widthMeters = 0.54f,
        heightMeters = 0.115f,
        position = position,
        cameraPositionProvider = { cameraWorldPosition },
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
        },
    )
}

private class RoleMaterialPair(val outline: MaterialInstance, val fill: MaterialInstance)

private class PlaneRoleMaterials(
    private val loader: MaterialLoader,
    val floor: RoleMaterialPair,
    val table: RoleMaterialPair,
    val wall: RoleMaterialPair,
    val ceiling: RoleMaterialPair,
) {
    fun forRole(role: PlaneSurfaceRole): RoleMaterialPair = when (role) {
        PlaneSurfaceRole.Floor -> floor
        PlaneSurfaceRole.Table -> table
        PlaneSurfaceRole.Wall -> wall
        PlaneSurfaceRole.Ceiling -> ceiling
    }

    fun destroyAll() {
        listOf(floor, table, wall, ceiling).forEach { pair ->
            loader.destroyMaterialInstance(pair.outline)
            loader.destroyMaterialInstance(pair.fill)
        }
    }
}

@Composable
private fun rememberRoleMaterials(materialLoader: MaterialLoader): PlaneRoleMaterials {
    val materials = remember(materialLoader) {
        PlaneRoleMaterials(
            loader = materialLoader,
            floor = materialPair(materialLoader, FloorAccentColor, fillAlpha = 0.12f),
            table = materialPair(materialLoader, TableAccentColor, fillAlpha = 0.14f),
            wall = materialPair(materialLoader, WallAccentColor, fillAlpha = 0.12f),
            ceiling = materialPair(materialLoader, CeilingAccentColor, fillAlpha = 0.10f),
        )
    }
    DisposableEffect(materials) { onDispose { materials.destroyAll() } }
    return materials
}

private fun materialPair(
    materialLoader: MaterialLoader,
    color: Color,
    fillAlpha: Float,
): RoleMaterialPair = RoleMaterialPair(
    outline = materialLoader.createUnlitColorInstance(color.copy(alpha = 0.96f))
        .also { it.setCullingMode(Material.CullingMode.NONE) },
    fill = materialLoader.createUnlitColorInstance(color.copy(alpha = fillAlpha))
        .also { it.setCullingMode(Material.CullingMode.NONE) },
)

private fun capturePlaneSnapshots(session: Session, cameraPos: Position): List<PlaneSnapshot> {
    val tracked = session.getAllTrackables(Plane::class.java)
    val result = ArrayList<PlaneSnapshot>(tracked.size)
    for (plane in tracked) {
        if (plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null) continue
        val polygonBuffer = plane.polygon
        val limit = polygonBuffer.limit()
        if (limit < 6) continue
        val outline = FloatArray(limit)
        polygonBuffer.duplicate().get(outline)
        val center = plane.centerPose.translation
        val axis = plane.centerPose.getTransformedAxis(1, 1f)
        val dot = axis[0] * (cameraPos.x - center[0]) +
            axis[1] * (cameraPos.y - center[1]) +
            axis[2] * (cameraPos.z - center[2])
        result += PlaneSnapshot(
            key = plane,
            type = plane.type,
            centerX = center[0],
            centerY = center[1],
            centerZ = center[2],
            extentX = plane.extentX,
            extentZ = plane.extentZ,
            area = PlaneNodeShowcase.polygonArea(outline),
            outlineXz = outline,
            normalSign = if (dot >= 0f) 1f else -1f,
        )
    }
    return result
}

private fun computeInitialFloorWorldAnchor(
    snapshots: List<PlaneSnapshot>,
    cameraPos: Position,
    cameraPose: Pose,
    cameraY: Float,
): Position? {
    val summary = PlaneNodeShowcase.summarize(snapshots, cameraY)
    val floorPlane = summary.defaultFloorKey as? Plane ?: return null
    val snapshot = snapshots.firstOrNull { it.key === floorPlane } ?: return null
    val look = cameraPose.getTransformedAxis(2, -1f)
    val horizLen = hypot(look[0], look[2]).coerceAtLeast(1e-3f)
    val worldTarget = floatArrayOf(
        cameraPos.x + (look[0] / horizLen) * FOREGROUND_ANCHOR_DISTANCE_METERS,
        floorPlane.centerPose.ty(),
        cameraPos.z + (look[2] / horizLen) * FOREGROUND_ANCHOR_DISTANCE_METERS,
    )
    val localTarget = floorPlane.centerPose.inverse().transformPoint(worldTarget)
    val (localX, localZ) = PlaneNodeShowcase.defaultAttachmentPoint(
        outlineXz = snapshot.outlineXz,
        preferredLocalX = localTarget[0],
        preferredLocalZ = localTarget[2],
    )
    val anchoredWorld = floorPlane.centerPose.transformPoint(floatArrayOf(localX, 0f, localZ))
    return Position(anchoredWorld[0], anchoredWorld[1], anchoredWorld[2])
}

private fun resolveHorizontalAttachment(
    pinned: PinnedPlaneAttachment?,
    anchoredWorld: Position?,
    defaultKey: Any?,
    planes: List<Plane>,
    snapshotsByKey: Map<Any, PlaneSnapshot>,
): PinnedPlaneAttachment? {
    if (pinned != null) return resolveAttachment(pinned, defaultKey, planes)
    val fallback = (defaultKey as? Plane)?.let { PlaneNodeShowcase.resolveSurvivingPlane(it) }
        ?.takeIf { it in planes && it.trackingState == TrackingState.TRACKING }
        ?: return null
    val snapshot = snapshotsByKey[fallback]
    val local = anchoredWorld?.let {
        fallback.centerPose.inverse().transformPoint(floatArrayOf(it.x, it.y, it.z))
    }
    if (local == null) return PinnedPlaneAttachment(fallback, 0f, 0f)
    val clamped = if (snapshot != null && !PlaneNodeShowcase.isPointInPolygonXz(snapshot.outlineXz, local[0], local[2])) {
        PlaneNodeShowcase.defaultAttachmentPoint(snapshot.outlineXz, local[0], local[2], edgeInsetFactor = 0.72f)
    } else {
        local[0] to local[2]
    }
    return PinnedPlaneAttachment(fallback, clamped.first, clamped.second)
}

private fun resolveAttachment(
    pinned: PinnedPlaneAttachment?,
    defaultKey: Any?,
    planes: List<Plane>,
): PinnedPlaneAttachment? {
    if (pinned != null) {
        val original = pinned.planeKey as? Plane
        val survivor = PlaneNodeShowcase.resolveSurvivingPlane(original)
        if (survivor != null && survivor in planes && survivor.trackingState == TrackingState.TRACKING) {
            return if (survivor === original) {
                pinned
            } else {
                val world = original!!.centerPose.transformPoint(floatArrayOf(pinned.localX, 0f, pinned.localZ))
                val migrated = survivor.centerPose.inverse().transformPoint(world)
                PinnedPlaneAttachment(survivor, migrated[0], migrated[2])
            }
        }
    }
    val fallback = (defaultKey as? Plane)?.let { PlaneNodeShowcase.resolveSurvivingPlane(it) }
        ?.takeIf { it in planes && it.trackingState == TrackingState.TRACKING }
        ?: return null
    return PinnedPlaneAttachment(fallback, 0f, 0f)
}

private fun wallClockLocalEuler(plane: Plane, normalSign: Float): Rotation {
    val axis = plane.centerPose.getTransformedAxis(1, 1f)
    val roomNormal = Direction(axis[0] * normalSign, axis[1] * normalSign, axis[2] * normalSign)
    val horizSq = roomNormal.x * roomNormal.x + roomNormal.z * roomNormal.z
    if (horizSq <= WALL_NORMAL_EPS_SQ) return Rotation()
    val forward = normalize(roomNormal)
    val right = normalize(cross(Direction(0f, 1f, 0f), forward))
    val up = normalize(cross(forward, right))
    val worldQuat = Mat4(right = right, up = up, forward = forward).toQuaternion()
    val worldWallRot = Pose.makeRotation(worldQuat.x, worldQuat.y, worldQuat.z, worldQuat.w)
    val localPose = plane.centerPose.extractRotation().inverse().compose(worldWallRot)
    val q = localPose.rotationQuaternion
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
        plane is Plane &&
            plane.trackingState == TrackingState.TRACKING &&
            plane.subsumedBy == null &&
            plane.type != Plane.Type.HORIZONTAL_DOWNWARD_FACING &&
            plane.isPoseInPolygon(result.hitPose) &&
            result.distance <= MAX_PLACE_DISTANCE_METERS
    }
}

internal fun shadowContactRadius(width: Float, depth: Float, scale: Float): Float =
    hypot(width, depth) * 0.5f * scale

private val FloorAccentColor = SceneViewTokens.ArOverlay.meshGround
private val TableAccentColor = Color(0xFF00D4B8)
private val WallAccentColor = SceneViewTokens.ArOverlay.meshStructure
private val CeilingAccentColor = Color(0xFFF5B942)

private const val SNAPSHOT_INTERVAL_MS = 120L
private const val CAMERA_Y_STEP_METERS = 0.03f
private const val TAP_HINT_DURATION_MS = 5_000L
private const val RESET_FEEDBACK_DURATION_MS = 2_000L
private const val FILL_OFFSET_METERS = 0.002f
private const val CONTOUR_OFFSET_METERS = 0.004f
private const val PROP_SURFACE_LIFT_METERS = 0.005f
private const val WALL_CLOCK_LIFT_METERS = 0.014f
private const val UNOCCUPIED_BADGE_OFFSET_METERS = 0.07f
private const val SUBJECT_BADGE_GAP_METERS = 0.08f
private const val FLOOR_BORDER_HALF_WIDTH_METERS = 0.015f
private const val WALL_BORDER_HALF_WIDTH_METERS = 0.012f
private const val FOREGROUND_ANCHOR_DISTANCE_METERS = 1.35f
private const val AUTO_FLOOR_REANCHOR_COOLDOWN_MS = 1_500L
private const val HORIZONTAL_SHADOW_SPAN = 1.45f
private const val WALL_SHADOW_SPAN = 1.45f
private const val FILL_PRIORITY = 3
private const val CONTOUR_PRIORITY = 5
private const val WALL_NORMAL_EPS_SQ = 1e-6f
private const val MAX_PLACE_DISTANCE_METERS = 5.0f
