package io.github.sceneview.demo.demos

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.TOTEM_ASSET_PATH
import io.github.sceneview.demo.demos.internal.TOTEM_QA_IDLE
import io.github.sceneview.demo.demos.internal.TotemColliderLayout
import io.github.sceneview.demo.demos.internal.TotemCollisionEvent
import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemOverlapQuery
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemTouchState
import io.github.sceneview.demo.demos.internal.applyPartGlow
import io.github.sceneview.demo.demos.internal.handleTotemTouch
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.ShowroomViewOptions
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.haptic.rememberHapticFeedback
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import kotlin.math.atan2

/**
 * Interactive 3D part-picking and `CollisionSystem` contact showcase on SceneView's showroom stage.
 *
 * Uses `ModelNode.onPartTap` / `CollisionSystem.nearestPart` to pick individual glTF pieces of the
 * procedural CC0 **Atelier Totem** (`tools/generate-atelier-totem.py`), and attaches compound
 * `Box` / `Sphere` `CollisionShape` collider nodes to each piece so `Node.overlapTestAll()` drives
 * real physical contact against the central brass spindle and stacked neighbors.
 */
@Composable
fun PickingAndCollisionDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_picking_collision_title), onBack = onBack)
        return
    }
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val engine = rememberEngine()
    val view = rememberView(engine)
    val collisionSystem = rememberCollisionSystem(view)
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine).apply { keepPartTriangles = true }
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val showroomDark = showroomIsDark()
    val showroom = rememberShowroomStage(engine, view, materialLoader)
    val recenter = rememberCameraRecenter()
    val qaMode = DemoSettings.qaMode
    val qaState = remember(DemoSettings.qaDemoState) {
        DemoSettings.qaDemoState?.takeIf { qaStateOverridesAllowed() }
    }

    val hdrPath = ShowroomMath.hdrPath(showroomDark)
    val firstFrame = rememberFirstFrameState(engine)
    val baseEnvironment = rememberModelDemoEnvironment(
        environmentLoader = environmentLoader,
        firstFrame = firstFrame,
        assetPath = hdrPath,
        requestRender = renderInvalidator::requestRender,
    )
    val environment = remember(baseEnvironment, showroom) { baseEnvironment.copy(skybox = showroom.skybox) }
    val totemInstance = rememberModelInstance(modelLoader, TOTEM_ASSET_PATH)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = totemInstance != null)

    ShowroomToneMapping(engine, view, neutral = true, requestRender = renderInvalidator::requestRender)
    ShowroomViewOptions(
        view = view,
        isDark = showroomDark,
        staged = true,
        showroomLit = true,
        radius = PickingStageMath.STAGE_VIEW_RADIUS,
        requestRender = renderInvalidator::requestRender,
    )

    val simulation = remember(qaMode, qaState) { TotemKineticSimulation(qaMode = qaMode, qaState = qaState) }
    val touchState = remember { TotemTouchState() }
    val restTransforms = remember { mutableMapOf<String, Transform>() }
    val lastLitParts = remember { mutableSetOf<TotemPartId>() }
    val colliderNodesByPart = remember { TotemPartId.entries.associateWith { mutableListOf<Node>() } }
    val partByColliderNode = remember { mutableMapOf<Node, TotemPartId>() }
    var heroNode by remember { mutableStateOf<ModelNode?>(null) }
    var selectedPart by remember { mutableStateOf<TotemPartId?>(null) }
    var spokenStatusOverride by remember { mutableStateOf<String?>(null) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }
    var resetCounter by remember { mutableIntStateOf(0) }

    val sceneOverlapQuery = remember(colliderNodesByPart, partByColliderNode) {
        TotemOverlapQuery { part, sim ->
            syncColliderNodes(colliderNodesByPart, sim)
            buildSet {
                for (colliderNode in colliderNodesByPart.getValue(part)) {
                    for (otherNode in colliderNode.overlapTestAll()) {
                        val otherPart = partByColliderNode[otherNode]
                        if (otherPart != null && otherPart != part) add(otherPart)
                    }
                }
            }
        }
    }

    fun selectOrTogglePart(partId: TotemPartId) {
        val nowSelected = simulation.triggerTap(partId)
        selectedPart = if (nowSelected) partId else null
        spokenStatusOverride = null
        haptic.selection()
        heroNode?.let { node ->
            syncTotemNodes(node, restTransforms, colliderNodesByPart, simulation, lastLitParts, showroomDark, forceGlow = true)
        }
        renderInvalidator.requestRender()
    }

    fun announceCollision(collision: TotemCollisionEvent) {
        haptic.heavy()
        selectedPart = collision.mover
        spokenStatusOverride = context.getString(
            R.string.demo_picking_collision_collision_announcement,
            context.getString(collision.mover.labelRes),
            context.getString(collision.neighbor.labelRes),
        )
    }

    LaunchedEffect(heroNode, totemInstance, qaMode, qaState, resetCounter, showroomDark) {
        val node = heroNode ?: return@LaunchedEffect
        if (node.isModelDestroyed) return@LaunchedEffect
        node.parts.forEach { part ->
            val key = part.name ?: return@forEach
            restTransforms.putIfAbsent(key, Transform(part.renderableNode.transform))
        }
        if (qaMode) {
            simulation.seedQaState(qaState)
            selectedPart = if (qaState == TOTEM_QA_IDLE) null else TotemPartId.CobaltArch
        }
        syncTotemNodes(node, restTransforms, colliderNodesByPart, simulation, lastLitParts, showroomDark, forceGlow = true)
        renderInvalidator.requestRender()
    }

    val resetDemo: () -> Unit = {
        touchState.clear()
        lastLitParts.clear()
        heroNode?.let { node -> if (!node.isModelDestroyed) node.parts.forEach { it.reset() } }
        selectedPart = null
        spokenStatusOverride = null
        lastFrameNanos = 0L
        simulation.reset(qaMode = qaMode, qaState = qaState)
        recenter.recenter()
        resetCounter++
        renderInvalidator.requestRender()
    }

    val statusText = resolveTotemStatusLine(selectedPart)
    DemoScaffold(
        title = stringResource(R.string.demo_picking_collision_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        loadingLabel = stringResource(R.string.demo_picking_collision_loading),
        themedStage = true,
        actionsMenu = true,
        onReset = resetDemo,
        dock = listOf(recenterDockItem(recenter)),
        bottomOverlay = { PickingSingleLineStatusPill(statusText, spokenStatusOverride ?: statusText) },
    ) {
        val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(showroomPalette.horizon)
                .totemAccessibilityActions(
                    actionLabelFor = { part ->
                        context.getString(R.string.demo_picking_action_select_part, context.getString(part.labelRes))
                    },
                    onSelectPart = ::selectOrTogglePart,
                ),
        ) {
            val frame = demoSceneFrame()
            val viewportWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
            val orbitRadius = remember(frame.restingAspect, frame.compactHeight) {
                PickingStageMath.fitTotemOrbitRadius(frame.restingAspect, frame.compactHeight)
            }
            val homeEye = remember(orbitRadius) { PickingStageMath.homeCameraEye(orbitRadius) }
            val cameraNode = rememberCameraNode(engine) { focalLength = PickingStageMath.CAMERA_FOCAL_MM }

            SideEffect {
                val near = (orbitRadius * 0.05f).coerceIn(0.01f, 0.1f)
                if (cameraNode.near != near) cameraNode.near = near
                val look = ShowroomStage.Look(
                    palette = showroomPalette,
                    isDark = showroomDark,
                    neutral = true,
                    irradiance = ShowroomMath.upwardIrradiance(hdrPath),
                    baseIntensity = ShowroomMath.baseIntensity(hdrPath),
                    slider = 1f,
                    exposure = ShowroomMath.exposure(cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity),
                    lights = false,
                    staged = true,
                    center = PickingStageMath.TOTEM_TARGET,
                    floorY = PickingStageMath.FLOOR_Y,
                    radius = PickingStageMath.STAGE_VIEW_RADIUS,
                )
                if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
            }

            val cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = homeEye,
                targetPosition = PickingStageMath.TOTEM_TARGET,
                key = recenter.generation,
            )
            val currentOnFrame = rememberUpdatedState { nanos: Long ->
                firstFrame.onFrame(nanos)
                if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                val node = heroNode
                if (!qaMode && node != null && !node.isModelDestroyed) {
                    val dt = if (lastFrameNanos == 0L) 0.016f else (nanos - lastFrameNanos) * 1e-9f
                    lastFrameNanos = nanos
                    simulation.step(dt, sceneOverlapQuery)?.let(::announceCollision)
                    syncTotemNodes(node, restTransforms, colliderNodesByPart, simulation, lastLitParts, showroomDark, forceGlow = false)
                }
                if (totemInstance == null || modelLoader.isLoading || !firstFrame.sceneReady.value || (!qaMode && simulation.needsFrames)) {
                    renderInvalidator.requestRender()
                }
            }

            SceneView(
                modifier = Modifier.fillMaxSize(),
                renderInvalidator = renderInvalidator,
                onFrame = { currentOnFrame.value(it) },
                engine = engine,
                view = view,
                collisionSystem = collisionSystem,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = environment,
                mainLightNode = null,
                fillLightNode = null,
                autoCenterContent = false,
                contentPadding = frame.contentPadding,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                onTouchEvent = { event, _ ->
                    val eye = cameraNode.worldPosition
                    val cameraYaw = atan2(eye.x - PickingStageMath.TOTEM_TARGET.x, eye.z - PickingStageMath.TOTEM_TARGET.z)
                    handleTotemTouch(
                        event = event,
                        touchState = touchState,
                        touchSlop = touchSlop,
                        viewportWidthPx = viewportWidthPx,
                        cameraYawRadians = cameraYaw,
                        pickPart = { ev ->
                            val node = heroNode
                            if (node == null || node.isModelDestroyed) null
                            else TotemPartId.fromGltfName(collisionSystem.nearestPart(ev)?.part?.name)
                        },
                        overlapQuery = sceneOverlapQuery,
                        simulation = simulation,
                        qaMode = qaMode,
                        onSelectionChanged = { part ->
                            selectedPart = part
                            spokenStatusOverride = null
                        },
                        onPartTapped = ::selectOrTogglePart,
                        onCollision = ::announceCollision,
                        requestRender = renderInvalidator::requestRender,
                    )
                },
            ) {
                ShowroomFloor(
                    stage = showroom,
                    center = PickingStageMath.TOTEM_TARGET,
                    floorY = PickingStageMath.FLOOR_Y,
                    radius = PickingStageMath.STAGE_VIEW_RADIUS,
                    halfWidth = 0.56f,
                    halfDepth = 0.56f,
                    yawDegrees = 0f,
                    showFloor = true,
                    shadowAlpha = 0f,
                    contactCore = false,
                )
                ContactShadow(
                    size = Size(1f, 0f, 1f),
                    context = ContactShadowContext.Floor,
                    intensity = ShowroomMath.FLOOR_SHADOW_INTENSITY,
                    position = Position(0f, PickingStageMath.FLOOR_Y, 0f),
                    scale = Scale(0.76f, 0.02f, 0.76f),
                )
                ContactShadow(
                    size = Size(1f, 0f, 1f),
                    context = ContactShadowContext.TableTop,
                    intensity = ShowroomMath.CONTACT_SHADOW_INTENSITY,
                    position = Position(0f, PickingStageMath.FLOOR_Y, 0f),
                    scale = Scale(0.54f, 0.02f, 0.54f),
                )
                for (volume in TotemColliderLayout.volumes) {
                    Node(
                        position = Position(0f, volume.part.restY, 0f),
                        apply = {
                            name = "${volume.part.gltfName}:${volume.id}"
                            isTouchable = false
                            isHittable = false
                            collisionShape = volume.makeShape()
                            val list = colliderNodesByPart.getValue(volume.part)
                            if (this !in list) list.add(this)
                            partByColliderNode[this] = volume.part
                        },
                    )
                }
                totemInstance?.let { instance ->
                    ModelNode(
                        modelInstance = instance,
                        onPartTap = { hit -> TotemPartId.fromGltfName(hit.part.name)?.let(::selectOrTogglePart) },
                        apply = {
                            name = "AtelierTotem"
                            heroNode = this
                        },
                    )
                }
            }
        }
    }
}

/** Keeps unhandled taps inside an overlay from leaking to the 3D scene without cancelling child drags. */
internal fun Modifier.absorbOverlayTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/** Exposes TalkBack custom actions so screen-reader users can select every piece of the totem. */
internal fun Modifier.totemAccessibilityActions(
    actionLabelFor: (TotemPartId) -> String,
    onSelectPart: (TotemPartId) -> Unit,
): Modifier = semantics {
    customActions = TotemPartId.entries.map { part ->
        CustomAccessibilityAction(label = actionLabelFor(part)) {
            onSelectPart(part)
            true
        }
    }
}

@Composable
internal fun PickingSingleLineStatusPill(
    text: String,
    spokenDescription: String,
    modifier: Modifier = Modifier,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val chrome = LocalStageChrome.current
    val largeFont = LocalDensity.current.fontScale > 1.15f
    GlassSurface(
        modifier = modifier
            .widthIn(max = 560.dp)
            .absorbOverlayTaps()
            .clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = spokenDescription
            },
        shape = RoundedCornerShape(if (largeFont) SceneViewTokens.Radius.xl else SceneViewTokens.Radius.full),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = chrome.onGlass,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            onTextLayout = onTextLayout,
            modifier = Modifier.padding(
                horizontal = SceneViewTokens.Space.md,
                vertical = SceneViewTokens.Space.xs + 2.dp,
            ),
        )
    }
}

@Composable
private fun resolveTotemStatusLine(selected: TotemPartId?): String {
    if (selected == null) return stringResource(R.string.demo_picking_collision_prompt)
    return stringResource(
        R.string.demo_picking_collision_part_format,
        stringResource(R.string.demo_picking_subject_totem),
        stringResource(selected.labelRes),
    )
}

private fun syncColliderNodes(
    colliderNodesByPart: Map<TotemPartId, List<Node>>,
    simulation: TotemKineticSimulation,
) {
    for (partId in TotemPartId.entries) {
        val world = simulation.worldTransformOf(partId)
        for (node in colliderNodesByPart.getValue(partId)) {
            node.transform = world
        }
    }
}

private fun syncTotemNodes(
    node: ModelNode,
    restTransforms: MutableMap<String, Transform>,
    colliderNodesByPart: Map<TotemPartId, List<Node>>,
    simulation: TotemKineticSimulation,
    lastLitParts: MutableSet<TotemPartId>,
    showroomDark: Boolean,
    forceGlow: Boolean,
) {
    if (node.isModelDestroyed) return
    syncColliderNodes(colliderNodesByPart, simulation)
    val pickIntensity = if (showroomDark) 0.34f else 0.44f
    val contactIntensity = if (showroomDark) 0.56f else 0.68f
    for (part in node.parts) {
        val partId = TotemPartId.fromGltfName(part.name) ?: continue
        val state = simulation.pieces.getValue(partId)
        val base = restTransforms.getOrPut(partId.gltfName) { Transform(part.renderableNode.transform) }
        part.renderableNode.transform = Transform(
            position = Position(base.position.x + state.x, base.position.y + state.y, base.position.z + state.z),
            quaternion = base.quaternion * Quaternion.fromEuler(Rotation(state.pitch, state.yaw, state.roll)),
            scale = base.scale,
        )
        val isSelected = simulation.selectedPart == partId
        val isContactLit = state.contactGlow > PickingStageMath.GLOW_EPS
        if (forceGlow || isSelected || isContactLit || partId in lastLitParts) {
            when {
                isContactLit -> {
                    val glowColor = PickingStageMath.selfGlowColor(partId, lighten = 0.45f)
                    applyPartGlow(part, glowColor, contactIntensity * state.contactGlow)
                    lastLitParts.add(partId)
                }
                isSelected -> {
                    val glowColor = PickingStageMath.selfGlowColor(partId, lighten = 0.32f)
                    applyPartGlow(part, glowColor, pickIntensity)
                    lastLitParts.add(partId)
                }
                else -> {
                    part.reset()
                    lastLitParts.remove(partId)
                }
            }
        }
    }
}
