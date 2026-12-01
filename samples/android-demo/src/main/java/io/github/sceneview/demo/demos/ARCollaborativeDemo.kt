package io.github.sceneview.demo.demos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material.icons.outlined.Light
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import io.github.sceneview.node.ContactShadowContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.google.android.filament.Engine
import com.google.ar.core.Pose
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.collaborative.CollaborativeSession
import io.github.sceneview.ar.collaborative.LoopbackCollaborativeTransport
import io.github.sceneview.ar.collaborative.rememberCollaborativeSession
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.FirstFrameState
import io.github.sceneview.demo.LocalDemoSceneCover
import io.github.sceneview.demo.LocalDemoSceneRestingCover
import io.github.sceneview.demo.LocalDemoSheetCover
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.StageSkyFog
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.common.rememberStageSkybox
import io.github.sceneview.demo.common.themedStageSky
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.StageChrome
import io.github.sceneview.demo.theme.themedStageChrome
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.utils.screenToRay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/**
 * Real PBR furniture allow-list for the collaborative living-room co-design session.
 * Peer-supplied `modelKey` values resolve strictly through this enum, never raw asset paths.
 */
internal enum class CollaborativePiece(
    val key: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val assetPath: String,
    val extentMeters: Float,
    val shadowFootprint: Float,
) {
    Sofa(
        key = "sofa",
        labelRes = R.string.demo_ar_collaborative_sofa,
        icon = Icons.Outlined.Weekend,
        assetPath = "models/rivet_sloane_sofa.glb",
        extentMeters = 0.86f,
        shadowFootprint = 1.05f,
    ),
    Armchair(
        key = "armchair",
        labelRes = R.string.demo_ar_collaborative_armchair,
        icon = Icons.Outlined.Chair,
        assetPath = "models/rivet_aiden_armchair.glb",
        extentMeters = 0.42f,
        shadowFootprint = 0.58f,
    ),
    FloorLamp(
        key = "lamp",
        labelRes = R.string.demo_ar_collaborative_lamp,
        icon = Icons.Outlined.Light,
        assetPath = "models/rivet_arc_floor_lamp.glb",
        extentMeters = 0.78f,
        shadowFootprint = 0.44f,
    ),
    Stool(
        key = "stool",
        labelRes = R.string.demo_ar_collaborative_stool,
        icon = Icons.Outlined.EventSeat,
        assetPath = "models/polyhaven_metal_stool_02.glb",
        extentMeters = 0.26f,
        shadowFootprint = 0.36f,
    ),
    ;

    companion object {
        fun fromKey(key: String): CollaborativePiece? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Two independently orbitable views of one shared living room, backed by two real sessions.
 * A single LoopbackHub joins Designer (Alice) and Client (Bob); rememberCollaborativeSession
 * constructs each CollaborativeSession and owns start/stop in a DisposableEffect. Each view
 * renders only its own session's received state, using real PBR furniture models instead of
 * test primitives.
 */
@Composable
fun ARCollaborativeDemo(onBack: () -> Unit) {
    val title = stringResource(R.string.demo_ar_collaborative_title)
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = title, onBack = onBack)
        return
    }
    val hub = remember { LoopbackCollaborativeTransport.LoopbackHub() }
    val aliceTransport = remember(hub) { hub.join("alice") }
    val bobTransport = remember(hub) { hub.join("bob") }
    val aliceName = stringResource(R.string.demo_ar_collaborative_alice)
    val bobName = stringResource(R.string.demo_ar_collaborative_bob)
    val alice = rememberCollaborativeSession(aliceTransport, displayName = aliceName)
    val bob = rememberCollaborativeSession(bobTransport, displayName = bobName)
    // Each viewer's own objects, oldest first, and how many it has placed so far.
    val ownKeys = remember(alice, bob) { List(2) { ArrayDeque<String>() } }
    val placedCount = remember(alice, bob) { IntArray(2) }
    var selectedPiece by remember { mutableStateOf(CollaborativePiece.Armchair) }

    fun seedLivingRoom() {
        ownKeys[0].forEach { alice.removeNode(it) }
        ownKeys[0].clear()
        ownKeys[1].forEach { bob.removeNode(it) }
        ownKeys[1].clear()
        val sofaKey = "alice-${placedCount[0]++}"
        alice.placeNode(
            nodeKey = sofaKey,
            modelKey = CollaborativePiece.Sofa.key,
            translation = floatArrayOf(-0.22f, 0f, -0.34f),
            quaternion = yawQuaternion(18f),
        )
        ownKeys[0].addLast(sofaKey)
        val chairKey = "bob-${placedCount[1]++}"
        bob.placeNode(
            nodeKey = chairKey,
            modelKey = CollaborativePiece.Armchair.key,
            translation = floatArrayOf(0.42f, 0f, 0.24f),
            quaternion = yawQuaternion(-140f),
        )
        ownKeys[1].addLast(chairKey)
    }

    LaunchedEffect(alice, bob) {
        if (alice.placedNodes.isEmpty() && bob.placedNodes.isEmpty()) {
            seedLivingRoom()
        }
    }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materials = rememberMaterialLoader(engine)
    val environments = rememberEnvironmentLoader(engine)
    val firstFrames = listOf(rememberFirstFrameState(engine), rememberFirstFrameState(engine))
    val environment = rememberModelDemoEnvironment(environments, firstFrames[0])
    val bothRendered = remember { derivedStateOf { firstFrames.all { it.rendered.value } } }
    val bothReady = remember {
        derivedStateOf { firstFrames.all { it.rendered.value && it.sceneReady.value } }
    }
    val syncedCount = maxOf(alice.placedNodes.size, bob.placedNodes.size)
    DemoScaffold(
        title = title, onBack = onBack, themedStage = true,
        firstFrameRendered = bothRendered, sceneReady = bothReady,
        // The HDR both views are lit by is held on the first view's state.
        contentIssue = firstFrames[0].contentIssue,
        peekHeader = if (syncedCount == 0) {
            stringResource(R.string.demo_ar_collaborative_hint)
        } else {
            stringResource(R.string.demo_ar_collaborative_synced, syncedCount)
        },
        dock = CollaborativePiece.entries.map { piece ->
            val label = stringResource(piece.labelRes)
            DockItem(
                icon = piece.icon,
                label = label,
                caption = label,
                onClick = { selectedPiece = piece },
                selected = selectedPiece == piece,
            )
        },
        controls = {
            Text(stringResource(R.string.demo_ar_collaborative_local), style = SceneViewTokens.Type.body)
            Spacer(Modifier.height(SceneViewTokens.Space.sm))
            Text(stringResource(R.string.demo_ar_collaborative_devices), style = SceneViewTokens.Type.body)
            Spacer(Modifier.height(SceneViewTokens.Space.md))
            OutlinedButton(onClick = ::seedLivingRoom) {
                Text(stringResource(R.string.demo_ar_collaborative_reset))
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight
            // What the scaffold's chrome covers of the slot: identity row and status bar on top;
            // hint, mode pill, dock and navigation bar at the bottom, or the settings sheet.
            val top = LocalDemoSceneCover.current.calculateTopPadding()
            // Eased: the hint leaving the band does not make the view above it jump.
            val band by animateDpAsState(
                LocalDemoSceneRestingCover.current.calculateBottomPadding(),
                SceneViewTokens.Motion.fade(), label = "band",
            )
            val sheet by animateDpAsState(
                LocalDemoSheetCover.current, SceneViewTokens.Motion.fade(), label = "sheet",
            )
            val bottom = max(band, sheet)
            val pane: @Composable (Int, Modifier) -> Unit = { index, modifier ->
                SharedSpacePane(
                    modifier = modifier,
                    engine = engine,
                    modelLoader = modelLoader,
                    materials = materials,
                    environments = environments,
                    baseEnvironment = environment,
                    session = if (index == 0) alice else bob,
                    peerId = if (index == 0) "alice" else "bob",
                    name = if (index == 0) aliceName else bobName,
                    index = index,
                    wide = wide,
                    firstFrame = firstFrames[index],
                    chromePadding = PaddingValues(
                        top = if (wide || index == 0) top else 0.dp,
                        bottom = if (wide || index == 1) bottom else 0.dp,
                    ),
                ) { point ->
                    val session = if (index == 0) alice else bob
                    val peerId = if (index == 0) "alice" else "bob"
                    val keys = ownKeys[index]
                    // Face the new piece gently towards the centre of the living room.
                    val yawDeg = Math.toDegrees(atan2(-point.x.toDouble(), -point.z.toDouble())).toFloat()
                    val nodeKey = "$peerId-${placedCount[index]++}"
                    session.placeNode(
                        nodeKey = nodeKey, modelKey = selectedPiece.key,
                        translation = floatArrayOf(point.x, 0f, point.z),
                        quaternion = yawQuaternion(yawDeg),
                    )
                    keys.addLast(nodeKey)
                    // The fifth object takes the place of this viewer's oldest, for everyone.
                    if (keys.size > OBJECTS_PER_PEER) session.removeNode(keys.removeFirst())
                }
            }
            val seam = Modifier.background(MaterialTheme.colorScheme.outlineVariant)
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    pane(0, Modifier.weight(1f).fillMaxHeight())
                    Spacer(seam.width(SceneViewTokens.Layout.hairlineWidth).fillMaxHeight())
                    pane(1, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    pane(0, Modifier.weight(1f).fillMaxWidth())
                    Spacer(seam.height(SceneViewTokens.Layout.hairlineWidth).fillMaxWidth())
                    pane(1, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SharedSpacePane(
    modifier: Modifier,
    engine: Engine,
    modelLoader: ModelLoader,
    materials: MaterialLoader,
    environments: EnvironmentLoader,
    baseEnvironment: Environment,
    session: CollaborativeSession,
    peerId: String,
    name: String,
    index: Int,
    wide: Boolean,
    firstFrame: FirstFrameState,
    chromePadding: PaddingValues,
    onPlace: (Position) -> Unit,
) {
    val view = rememberView(engine)
    val invalidator = rememberRenderInvalidator()
    val sky = themedStageSky()
    val skybox = rememberStageSkybox(engine, sky, invalidator::requestRender)
    StageSkyFog(view, sky, invalidator::requestRender)
    val environment = remember(baseEnvironment, skybox) { baseEnvironment.copy(skybox = skybox) }
    val dark = themedStageChrome() !== StageChrome.Light
    // On the dark stage the `surface-dim` floor is the sky's own tone: one container step up.
    val floorColor = if (dark) MaterialTheme.colorScheme.surfaceContainerHighest else sky.floor
    val floor = rememberMaterialInstance(materials, floorColor, metallic = 0f, roughness = 0.7f)
    val aliceMaterial = rememberMaterialInstance(materials, peerColor(0, dark))
    val bobMaterial = rememberMaterialInstance(materials, peerColor(1, dark))
    // Each pane loads one GPU model per furniture type. Its pool covers the four local and four
    // remote pieces that can coexist; every ModelNode receives a distinct resource-sharing
    // instance instead of uploading the same GLB again for every placement.
    val modelInstances = Array<List<ModelInstance>>(CollaborativePiece.entries.size) { emptyList() }
    for (piece in CollaborativePiece.entries) {
        modelInstances[piece.ordinal] = rememberCollaborativeInstances(modelLoader, piece)
    }
    // Keep an instance attached to the same collaborative node while older pieces are removed.
    val instanceSlots = remember { Array(CollaborativePiece.entries.size) { mutableMapOf<String, Int>() } }
    for (piece in CollaborativePiece.entries) {
        val activeKeys = session.placedNodes
            .filter { it.modelKey == piece.key }
            .mapTo(mutableSetOf()) { it.nodeKey }
        val slots = instanceSlots[piece.ordinal]
        slots.keys.retainAll(activeKeys)
        for (nodeKey in activeKeys) {
            slots.getOrPut(nodeKey) {
                (0 until MAX_SHARED_OBJECTS).first { candidate -> candidate !in slots.values }
            }
        }
    }
    // A low orbit and a wide lens: the viewer across the floor is inside the frame from the start.
    // Side by side the chrome leaves each view a strip: a lower orbit and a longer lens fill it.
    val home = remember(index, wide) {
        val side = if (index == 0) 1f else -1f
        Position(1.45f * side, if (wide) STRIP_ORBIT_HEIGHT else ORBIT_HEIGHT, 1.9f * side)
    }
    val focalLength = if (wide) STRIP_FOCAL_LENGTH_MM else WIDE_FOCAL_LENGTH_MM
    val camera = rememberCameraNode(engine) {
        position = home
        lookAt(Position(0f))
        this.focalLength = focalLength
    }
    // A rotation keeps both sessions and this camera: aim it again for the new frame.
    LaunchedEffect(camera, home, focalLength) {
        camera.position = home
        camera.lookAt(Position(0f))
        camera.focalLength = focalLength
    }
    // The session rate-limits poses and always sends the one a viewer stops on: hand it the
    // camera on each frame that moved it. An unchanged pose is not sent again, so a view that
    // only redraws for the other viewer's cone does not answer with its own.
    val sentPose = remember(session, camera) { FloatArray(POSE_COMPONENTS) { Float.NaN } }
    val broadcastPose = {
        val p = camera.worldPosition
        val q = camera.worldQuaternion
        val pose = floatArrayOf(p.x, p.y, p.z, q.x, q.y, q.z, q.w)
        if (!pose.contentEquals(sentPose)) {
            pose.copyInto(sentPose)
            session.broadcastLocalPose(Pose(pose.copyOfRange(0, 3), pose.copyOfRange(3, POSE_COMPONENTS)))
        }
    }
    Box(modifier) {
        SceneView(
            modifier = Modifier.fillMaxSize(), surfaceType = SurfaceType.TextureSurface,
            engine = engine, modelLoader = modelLoader, materialLoader = materials,
            environmentLoader = environments, environment = environment,
            view = view, renderInvalidator = invalidator, cameraNode = camera,
            cameraManipulator = rememberCameraManipulator(home, Position(0f)),
            autoCenterContent = false, contentPadding = chromePadding,
            onFrame = { frameTimeNanos ->
                firstFrame.onFrame(frameTimeNanos)
                broadcastPose()
            },
            onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, _ ->
                // The tapped view supplies its own ray; intersect the round floor at y = 0.
                val ray = view.screenToRay(event.x, event.y)
                if (ray != null && ray.direction.y < -1e-4f) {
                    val distance = -ray.origin.y / ray.direction.y
                    val point = ray.origin + ray.direction * distance
                    if (distance >= 0f && point.x * point.x + point.z * point.z <= FLOOR_RADIUS * FLOOR_RADIUS) {
                        onPlace(point)
                    }
                }
            }),
        ) {
            CylinderNode(radius = FLOOR_RADIUS, height = 0.08f, sideCount = FLOOR_SIDES,
                position = Position(y = -0.04f), materialInstance = floor)
            // Owner ids arrive from a peer: an unknown one draws nothing.
            val materialOf = { id: String ->
                when (id) {
                    "alice" -> aliceMaterial
                    "bob" -> bobMaterial
                    else -> null
                }
            }
            session.placedNodes.forEach { placed ->
                val material = materialOf(placed.ownerPeerId)
                val piece = CollaborativePiece.fromKey(placed.modelKey)
                if (material != null && piece != null) key(placed.nodeKey, placed.modelKey) {
                    val slot = instanceSlots[piece.ordinal][placed.nodeKey]
                    val instance = slot?.let(modelInstances[piece.ordinal]::getOrNull)
                    val t = placed.translation
                    val q = placed.quaternion
                    val s = placed.scale
                    Node(
                        position = Position(t[0], t[1], t[2]),
                        rotation = Quaternion(q[0], q[1], q[2], q[3]).toEulerAngles(),
                        scale = Scale(s[0], s[1], s[2]),
                    ) {
                        // Subtle owner halo on the floor so both viewers immediately see who placed what.
                        CylinderNode(
                            radius = piece.shadowFootprint * 0.42f,
                            height = 0.004f,
                            sideCount = 48,
                            position = Position(y = 0.002f),
                            materialInstance = material,
                        )
                        ContactShadow(
                            size = Size(piece.shadowFootprint, 0f, piece.shadowFootprint),
                            context = ContactShadowContext.Floor,
                        )
                        if (instance != null) {
                            ModelNode(
                                modelInstance = instance,
                                scaleToUnits = piece.extentMeters,
                                centerOrigin = Position(0f, -1f, 0f),
                                autoAnimate = false,
                            )
                        }
                    }
                }
            }
            session.participants.forEach { participant ->
                val t = participant.translation
                val q = participant.quaternion
                val material = materialOf(participant.id)
                if (t != null && q != null && material != null) key(participant.id) {
                    Node(position = Position(t[0], t[1], t[2]),
                        rotation = Quaternion(q[0], q[1], q[2], q[3]).toEulerAngles()) {
                        // Camera forward is -Z; a cone's apex is +Y. Rotate it into -Z.
                        ConeNode(radius = MARKER_RADIUS, height = MARKER_HEIGHT,
                            rotation = Rotation(x = -90f), materialInstance = material)
                    }
                }
            }
        }
        // Compact height leaves the scene a strip, and a tag under the title row sat on the floor:
        // there it joins the title row, at the far end of its half, above the scene band.
        val tagModifier = if (isDemoCompactHeight()) {
            Modifier.align(Alignment.TopEnd)
                .height(chromePadding.calculateTopPadding())
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                )
                .wrapContentHeight(Alignment.CenterVertically)
                .padding(horizontal = SceneViewTokens.Space.md)
        } else {
            Modifier.align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(top = chromePadding.calculateTopPadding())
                .padding(SceneViewTokens.Space.md)
        }
        PeerTag(name, peerColor(index, dark), session, peerId, tagModifier)
    }
}

/** One GLB load and [MAX_SHARED_OBJECTS] resource-sharing instances for a furniture type. */
@Composable
private fun rememberCollaborativeInstances(
    modelLoader: ModelLoader,
    piece: CollaborativePiece,
): List<ModelInstance> {
    val instances = produceState(
        initialValue = emptyList<ModelInstance>(),
        key1 = modelLoader,
        key2 = piece,
    ) {
        value = modelLoader.loadInstancedModel(piece.assetPath, MAX_SHARED_OBJECTS)
    }.value
    DisposableEffect(instances) {
        val model = instances.firstOrNull()?.model
        onDispose { model?.let(modelLoader::destroyModel) }
    }
    return instances
}

@Composable
private fun PeerTag(
    name: String, color: Color, session: CollaborativeSession, peerId: String, modifier: Modifier,
) {
    val pulse = remember(session) { Animatable(0f) }
    LaunchedEffect(session, peerId) {
        // The other viewer's camera pose arrives too: pulse on its objects only.
        snapshotFlow { session.placedNodes.filter { it.ownerPeerId != peerId } }
            .drop(1).collectLatest {
                pulse.snapTo(1f)
                pulse.animateTo(0f, SceneViewTokens.Motion.fade())
            }
    }
    GlassPill(
        modifier
            .background(Color(0xCC121419), RoundedCornerShape(SceneViewTokens.Radius.full))
            .border(
                width = if (pulse.value > 0.05f) SceneViewTokens.Layout.selectedOutlineWidth else 1.dp,
                color = if (pulse.value > 0.05f) color.copy(alpha = pulse.value.coerceAtLeast(0.45f)) else Color(0x5CFFFFFF),
                shape = RoundedCornerShape(SceneViewTokens.Radius.full),
            ),
    ) {
        Box(Modifier.size(SceneViewTokens.Space.sm).background(color, CircleShape))
        Spacer(Modifier.width(SceneViewTokens.Space.sm))
        Text(
            name,
            style = SceneViewTokens.Type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
        )
    }
}

/**
 * Distinct, purple-free studio colours for Designer (Cobalt) and Client (Warm Copper), legible
 * in both light and dark modes on the floor ring, camera cone and smoked-glass peer tag.
 */
private fun peerColor(index: Int, dark: Boolean): Color = when (index) {
    0 -> if (dark) Color(0xFF6EA8FF) else Color(0xFF005BC1)
    else -> if (dark) Color(0xFFE5A978) else Color(0xFFC2592B)
}

private fun yawQuaternion(degrees: Float): FloatArray {
    val halfRad = Math.toRadians(degrees.toDouble()) * 0.5
    return floatArrayOf(0f, sin(halfRad).toFloat(), 0f, cos(halfRad).toFloat())
}

private const val OBJECTS_PER_PEER = 4
private const val MAX_SHARED_OBJECTS = OBJECTS_PER_PEER * 2
private const val POSE_COMPONENTS = 7
private const val FLOOR_RADIUS = 1.45f
private const val FLOOR_SIDES = 72
private const val MARKER_RADIUS = 0.16f
private const val MARKER_HEIGHT = 0.42f
private const val ORBIT_HEIGHT = 1.15f
private const val STRIP_ORBIT_HEIGHT = 0.72f
private const val WIDE_FOCAL_LENGTH_MM = 22.0
private const val STRIP_FOCAL_LENGTH_MM = 45.0
