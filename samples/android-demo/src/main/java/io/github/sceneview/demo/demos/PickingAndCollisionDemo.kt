package io.github.sceneview.demo.demos

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.PickingArenaSimulation
import io.github.sceneview.demo.demos.internal.PickingConcept
import io.github.sceneview.demo.demos.internal.PickingConceptComparisonStage
import io.github.sceneview.demo.demos.internal.PickingDragState
import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.PickingSubjectId
import io.github.sceneview.demo.demos.internal.SelectedModelPart
import io.github.sceneview.demo.demos.internal.applyPartGlow
import io.github.sceneview.demo.demos.internal.detectCollisionSystemOverlaps
import io.github.sceneview.demo.demos.internal.handleArenaTouch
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
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ConeNode as ConeNodeObj
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ContactShadowNode as ContactShadowNodeObj
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.TorusNode as TorusNodeObj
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
import kotlin.math.PI
import kotlin.math.sin

private val ARENA_TARGET = Position(0f, 0.14f, 0f)
private const val SHOCKWAVE_POOL_SIZE = 2
private const val DEFAULT_FOV_FOCAL_MM = 28f

/**
 * Interactive 3D part-picking and collision arena staged on SceneView's showroom cyclorama.
 *
 * Uses `ModelNode.onPartTap` (`ModelPartHit` -> part illumination + sculpted 3D surface marker +
 * spring hop) alongside floor dragging and `CollisionSystem` impact waves with elastic recoil.
 * Bundled trademark-free assets are credited in `CREDITS.md`.
 */
@Composable
fun PickingAndCollisionDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_picking_collision_title), onBack = onBack)
        return
    }
    val qaConcept = remember(DemoSettings.qaDemoState) {
        if (qaStateOverridesAllowed()) PickingConcept.fromQaState(DemoSettings.qaDemoState) else null
    }
    if (qaConcept != null) {
        PickingConceptComparisonStage(
            concept = qaConcept,
            onBack = onBack,
            statusPill = { text, spoken -> PickingSingleLineStatusPill(text, spoken) },
        )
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

    val hdrPath = ShowroomMath.hdrPath(showroomDark)
    val firstFrame = rememberFirstFrameState(engine)
    val baseEnvironment = rememberModelDemoEnvironment(
        environmentLoader = environmentLoader,
        firstFrame = firstFrame,
        assetPath = hdrPath,
        requestRender = renderInvalidator::requestRender,
    )
    val environment = remember(baseEnvironment, showroom) { baseEnvironment.copy(skybox = showroom.skybox) }
    val instances = PickingSubjectId.entries.associateWith { rememberModelInstance(modelLoader, it.assetPath) }
    val allLoaded = instances.values.all { it != null }
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = allLoaded)

    ShowroomToneMapping(engine, view, neutral = true, requestRender = renderInvalidator::requestRender)
    ShowroomViewOptions(
        view = view,
        isDark = showroomDark,
        staged = true,
        showroomLit = true,
        radius = PickingStageMath.STAGE_VIEW_RADIUS,
        requestRender = renderInvalidator::requestRender,
    )

    val simulation = remember(qaMode) { PickingArenaSimulation(qaMode = qaMode) }
    val touchState = remember { PickingDragState() }
    val refs = remember { ArenaNodeRefs() }
    var selectedPart by remember { mutableStateOf<SelectedModelPart?>(null) }
    var activeLitPart by remember { mutableStateOf<ModelPart?>(null) }
    var spokenStatusOverride by remember { mutableStateOf<String?>(null) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }
    var resetCounter by remember { mutableIntStateOf(0) }

    val pickColor = PickingStageMath.pickHighlightColor(showroomDark)
    val flashColor = PickingStageMath.collisionFlashColor(showroomDark)
    val mats = rememberArenaMaterials(materialLoader, showroomDark, pickColor, flashColor)

    fun selectPartHit(id: PickingSubjectId, hit: ModelPartHit) {
        val part = hit.part
        if (activeLitPart !== part) {
            activeLitPart?.reset()
            activeLitPart = part
        }
        applyPartGlow(part, pickColor, intensity = 0.95f)
        simulation.triggerTap(id, hit.worldPosition)
        selectedPart = SelectedModelPart(id, part.name ?: part.materialName, part.primitiveIndex, hit.worldPosition, hit.isExact)
        spokenStatusOverride = null
        haptic.selection()
        renderInvalidator.requestRender()
    }

    LaunchedEffect(allLoaded, qaMode, resetCounter, showroomDark) {
        if (!allLoaded) return@LaunchedEffect
        PickingSubjectId.entries.forEach { id ->
            instances.getValue(id)?.model?.restPoseBoundingBox?.halfExtent?.let { he ->
                simulation.updateRestingCenterY(id, Size(he[0], he[1], he[2]), maxOf(he[0], he[1], he[2]) * 2f)
            }
        }
        if (qaMode) {
            simulation.seedQaShowcase()
            val clockNode = refs.subjects[PickingSubjectId.Clock]
            val targetPart = clockNode?.parts?.firstOrNull { it.name == "wall_clock_minute_hand" } ?: clockNode?.parts?.firstOrNull()
            if (targetPart != null) {
                activeLitPart?.reset()
                activeLitPart = targetPart
                selectedPart = SelectedModelPart(
                    PickingSubjectId.Clock, targetPart.name ?: targetPart.materialName,
                    targetPart.primitiveIndex, simulation.markerPosition ?: Position(0.32f, 0.28f, 0.09f), true,
                )
            }
        }
        syncSceneNodes(simulation, refs, mats, selectedPart, activeLitPart, pickColor, flashColor, forceMaterialSync = true)
        renderInvalidator.requestRender()
    }

    val resetDemo: () -> Unit = {
        touchState.clear(); activeLitPart?.reset(); activeLitPart = null
        refs.subjects.values.forEach { node -> if (!node.isModelDestroyed) node.parts.forEach { it.reset() } }
        refs.lastFlashedIds.clear(); selectedPart = null; spokenStatusOverride = null; lastFrameNanos = 0L
        simulation.reset(qaMode = qaMode); recenter.recenter(); resetCounter++
        renderInvalidator.requestRender()
    }

    val statusText = resolveStatusLine(selectedPart)
    DemoScaffold(
        title = stringResource(R.string.demo_picking_collision_title), onBack = onBack,
        firstFrameRendered = firstFrame.rendered, sceneReady = firstFrame.sceneReady, contentIssue = firstFrame.contentIssue,
        loadingLabel = stringResource(R.string.demo_picking_collision_loading), themedStage = true, actionsMenu = true,
        onReset = resetDemo, dock = listOf(recenterDockItem(recenter)),
        bottomOverlay = { PickingSingleLineStatusPill(statusText, spokenStatusOverride ?: statusText) },
    ) {
        val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
        BoxWithConstraints(Modifier.fillMaxSize().background(showroomPalette.horizon)) {
            val frame = demoSceneFrame()
            val orbitRadius = remember(frame.restingAspect, frame.compactHeight) {
                PickingStageMath.fitArenaOrbitRadius(frame.restingAspect, frame.compactHeight)
            }
            val homeEye = remember(orbitRadius) { PickingStageMath.homeCameraEye(orbitRadius, ARENA_TARGET) }
            val cameraNode = rememberCameraNode(engine) { focalLength = DEFAULT_FOV_FOCAL_MM.toDouble() }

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
                    center = ARENA_TARGET,
                    floorY = PickingStageMath.FLOOR_Y,
                    radius = PickingStageMath.STAGE_VIEW_RADIUS,
                )
                if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
            }

            val cameraManipulator = rememberCameraManipulator(orbitHomePosition = homeEye, targetPosition = ARENA_TARGET, key = recenter.generation)
            val currentOnFrame = rememberUpdatedState { nanos: Long ->
                firstFrame.onFrame(nanos)
                if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                if (!qaMode && allLoaded) {
                    val dt = if (lastFrameNanos == 0L) 0.016f else (nanos - lastFrameNanos) * 1e-9f
                    lastFrameNanos = nanos
                    simulation.step(dt, detectCollisionSystemOverlaps(collisionSystem, refs.subjects))?.let { event ->
                        haptic.heavy()
                        spokenStatusOverride = context.getString(
                            R.string.demo_picking_collision_collision_announcement,
                            context.getString(event.first.titleRes), context.getString(event.second.titleRes),
                        )
                    }
                    syncSceneNodes(simulation, refs, mats, selectedPart, activeLitPart, pickColor, flashColor, forceMaterialSync = false)
                }
                if (!allLoaded || modelLoader.isLoading || !firstFrame.sceneReady.value || (!qaMode && simulation.needsFrames)) {
                    renderInvalidator.requestRender()
                }
            }

            SceneView(
                modifier = Modifier.fillMaxSize(), renderInvalidator = renderInvalidator, onFrame = { currentOnFrame.value(it) },
                engine = engine, view = view, collisionSystem = collisionSystem, modelLoader = modelLoader,
                materialLoader = materialLoader, environmentLoader = environmentLoader, environment = environment,
                mainLightNode = null, fillLightNode = null, autoCenterContent = false, contentPadding = frame.contentPadding,
                cameraNode = cameraNode, cameraManipulator = cameraManipulator,
                onTouchEvent = { event, hit ->
                    handleArenaTouch(event, hit?.node, touchState, touchSlop, view, collisionSystem, refs.subjects, simulation, qaMode, ::selectPartHit, renderInvalidator::requestRender)
                },
            ) {
                ShowroomFloor(
                    stage = showroom,
                    center = ARENA_TARGET,
                    floorY = PickingStageMath.FLOOR_Y,
                    radius = PickingStageMath.STAGE_VIEW_RADIUS,
                    halfWidth = PickingStageMath.ARENA_RADIUS,
                    halfDepth = PickingStageMath.ARENA_RADIUS,
                    yawDegrees = 0f,
                    showFloor = true,
                    shadowAlpha = 0f,
                    contactCore = false,
                )
                TorusNode(
                    majorRadius = PickingStageMath.ARENA_RADIUS, minorRadius = 0.0045f, majorSegments = 72, minorSegments = 12,
                    materialInstance = mats.arenaRing, position = Position(0f, 0.003f, 0f),
                    apply = { isTouchable = false; isShadowCaster = false; collisionShape = null },
                )
                for (id in PickingSubjectId.entries) {
                    val instance = instances.getValue(id) ?: continue
                    val body = simulation.bodies.getValue(id)
                    ModelNode(
                        modelInstance = instance, autoAnimate = false,
                        animationName = if (id == PickingSubjectId.Butterfly && !qaMode) "Flutter" else null,
                        animationLoop = true, animationSpeed = 0.45f, scaleToUnits = id.scaleToUnits,
                        centerOrigin = Position(0f, 0f, 0f), position = Position(body.x, body.restingCenterY, body.z),
                        rotation = Rotation(x = id.restingPitchDegrees, y = id.restingYawDegrees),
                        onPartTap = { hit -> selectPartHit(id, hit) }, apply = { name = id.name; refs.subjects[id] = this },
                    )
                    var broad: ContactShadowNodeObj? = null
                    ContactShadow(
                        size = Size(1f, 0f, 1f),
                        context = ContactShadowContext.Floor,
                        intensity = ShowroomMath.FLOOR_SHADOW_INTENSITY,
                        position = Position(body.x, PickingStageMath.FLOOR_Y, body.z),
                        scale = Scale(id.collisionRadius * 2.2f, 0.02f, id.collisionRadius * 2.2f),
                        apply = { broad = this },
                    )
                    ContactShadow(
                        size = Size(1f, 0f, 1f),
                        context = ContactShadowContext.TableTop,
                        intensity = ShowroomMath.CONTACT_SHADOW_INTENSITY,
                        position = Position(body.x, PickingStageMath.FLOOR_Y, body.z),
                        scale = Scale(id.collisionRadius * 1.55f, 0.02f, id.collisionRadius * 1.55f),
                        apply = { broad?.let { refs.shadows[id] = it to this } },
                    )
                }
                TorusNode(
                    majorRadius = 0.028f, minorRadius = 0.004f, majorSegments = 40, minorSegments = 14, materialInstance = mats.marker,
                    apply = { isVisible = false; isTouchable = false; isShadowCaster = false; collisionShape = null; refs.markerRing = this },
                )
                ConeNode(
                    radius = 0.012f, height = 0.036f, sideCount = 24, materialInstance = mats.marker, rotation = Rotation(x = 180f),
                    apply = { isVisible = false; isTouchable = false; isShadowCaster = false; collisionShape = null; refs.markerPin = this },
                )
                for (i in 0 until SHOCKWAVE_POOL_SIZE) {
                    var inner: TorusNodeObj? = null
                    TorusNode(
                        majorRadius = 0.13f, minorRadius = 0.011f, majorSegments = 48, minorSegments = 14, materialInstance = mats.waveInner[i],
                        rotation = Rotation(x = 64f, y = -18f),
                        apply = { isVisible = false; isTouchable = false; isShadowCaster = false; collisionShape = null; inner = this },
                    )
                    TorusNode(
                        majorRadius = 0.21f, minorRadius = 0.008f, majorSegments = 48, minorSegments = 12, materialInstance = mats.waveOuter[i],
                        apply = { isVisible = false; isTouchable = false; isShadowCaster = false; collisionShape = null; inner?.let { refs.waves[i] = it to this } },
                    )
                }
            }
        }
    }
}

private class ArenaNodeRefs {
    val subjects = mutableMapOf<PickingSubjectId, ModelNode>()
    val shadows = mutableMapOf<PickingSubjectId, Pair<ContactShadowNodeObj, ContactShadowNodeObj>>()
    val waves = Array<Pair<TorusNodeObj, TorusNodeObj>?>(SHOCKWAVE_POOL_SIZE) { null }
    val lastFlashedIds = mutableSetOf<PickingSubjectId>()
    var markerRing: TorusNodeObj? = null
    var markerPin: ConeNodeObj? = null
}

private class ArenaMaterials(
    val arenaRing: MaterialInstance, val marker: MaterialInstance,
    val waveInner: List<MaterialInstance>, val waveOuter: List<MaterialInstance>,
)

@Composable
private fun rememberArenaMaterials(
    materialLoader: MaterialLoader, isDark: Boolean, pickColor: Color, flashColor: Color,
): ArenaMaterials {
    val arenaRing = remember(materialLoader, isDark) { materialLoader.createUnlitColorInstance(if (isDark) Color(0x99A4C1FF) else Color(0x88334155)) }
    val marker = remember(materialLoader, pickColor) { materialLoader.createUnlitColorInstance(pickColor.copy(alpha = 0.94f)) }
    val waveInner = remember(materialLoader, flashColor) { List(SHOCKWAVE_POOL_SIZE) { materialLoader.createUnlitColorInstance(flashColor.copy(alpha = 0.94f)) } }
    val waveOuter = remember(materialLoader, isDark) {
        val rim = if (isDark) Color(0xFFFFB703) else Color(0xFFE11D48)
        List(SHOCKWAVE_POOL_SIZE) { materialLoader.createUnlitColorInstance(rim.copy(alpha = 0.85f)) }
    }
    DisposableEffect(arenaRing, marker, waveInner, waveOuter) {
        onDispose {
            materialLoader.destroyMaterialInstance(arenaRing); materialLoader.destroyMaterialInstance(marker)
            waveInner.forEach(materialLoader::destroyMaterialInstance); waveOuter.forEach(materialLoader::destroyMaterialInstance)
        }
    }
    return remember(arenaRing, marker, waveInner, waveOuter) { ArenaMaterials(arenaRing, marker, waveInner, waveOuter) }
}

@Composable
private fun PickingSingleLineStatusPill(text: String, spokenDescription: String) {
    val chrome = LocalStageChrome.current
    val maxLines = if (LocalDensity.current.fontScale > 1.35f) 2 else 1
    GlassSurface(
        modifier = Modifier.widthIn(max = 560.dp)
            .pointerInput(Unit) { awaitEachGesture { do { val ev = awaitPointerEvent(); ev.changes.forEach { it.consume() } } while (ev.changes.any { it.pressed }) } }
            .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = spokenDescription },
    ) {
        Text(
            text = text, style = MaterialTheme.typography.labelLarge, color = chrome.onGlass, maxLines = maxLines,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.xs + 2.dp),
        )
    }
}

@Composable
private fun resolveStatusLine(selected: SelectedModelPart?): String {
    if (selected == null) return stringResource(R.string.demo_picking_collision_prompt)
    val objectLabel = stringResource(selected.subject.titleRes)
    val mappedRes = PickingStageMath.knownPartLabelRes(selected.subject, selected.rawPartName)
    val partLabel = if (mappedRes != null) stringResource(mappedRes) else PickingStageMath.formatFallbackPartName(selected.rawPartName).ifEmpty { objectLabel }
    return if (partLabel == objectLabel) objectLabel else stringResource(R.string.demo_picking_collision_part_format, objectLabel, partLabel)
}

@Suppress("LongParameterList")
private fun syncSceneNodes(
    simulation: PickingArenaSimulation, refs: ArenaNodeRefs, mats: ArenaMaterials, selectedPart: SelectedModelPart?,
    activeLitPart: ModelPart?, pickColor: Color, flashColor: Color, forceMaterialSync: Boolean,
) {
    for (id in PickingSubjectId.entries) {
        val body = simulation.bodies.getValue(id); val node = refs.subjects[id] ?: continue
        node.position = Position(body.x, body.restingCenterY + body.hopOffset, body.z)
        node.rotation = Rotation(id.restingPitchDegrees + body.recoilPitch, id.restingYawDegrees, body.recoilRoll)
        refs.shadows[id]?.let { (broad, core) ->
            val liftScale = (1f + body.hopOffset * 1.6f).coerceIn(1f, 1.45f)
            broad.position = Position(body.x, PickingStageMath.FLOOR_Y, body.z)
            broad.scale = Scale(id.collisionRadius * 2.2f * liftScale, 0.02f, id.collisionRadius * 2.2f * liftScale)
            core.position = Position(body.x, PickingStageMath.FLOOR_Y, body.z)
            core.scale = Scale(id.collisionRadius * 1.55f, 0.02f, id.collisionRadius * 1.55f)
        }
        val isFlashing = body.flash > 0.04f
        if ((forceMaterialSync || isFlashing || id in refs.lastFlashedIds) && !node.isModelDestroyed) {
            val flashStrength = if (id == PickingSubjectId.Butterfly) 0.28f else 0.42f
            for (part in node.parts) {
                val isSelected = selectedPart?.subject == id && part === activeLitPart
                when {
                    isFlashing && isSelected -> applyPartGlow(part, flashColor, flashStrength * body.flash + 0.55f)
                    isFlashing -> applyPartGlow(part, flashColor, flashStrength * body.flash)
                    isSelected -> applyPartGlow(part, pickColor, 1.05f)
                    else -> part.reset()
                }
            }
            if (isFlashing) refs.lastFlashedIds.add(id) else refs.lastFlashedIds.remove(id)
        }
    }

    val markerPos = simulation.markerPosition.takeIf { selectedPart != null }
    refs.markerRing?.isVisible = markerPos != null
    refs.markerPin?.isVisible = markerPos != null
    if (markerPos != null) {
        val pulse = 1f + 0.22f * sin((simulation.markerPulseAge / PickingStageMath.MARKER_SETTLE_SEC) * PI).toFloat()
        refs.markerRing?.position = Position(markerPos.x, markerPos.y + 0.004f, markerPos.z)
        refs.markerRing?.scale = Scale(pulse)
        refs.markerPin?.position = Position(markerPos.x, markerPos.y + 0.036f, markerPos.z)
    }

    for (i in 0 until SHOCKWAVE_POOL_SIZE) {
        val pair = refs.waves[i] ?: continue
        val wave = simulation.waves.getOrNull(i)?.takeIf { it.isAlive }
        pair.first.isVisible = wave != null
        pair.second.isVisible = wave != null
        if (wave != null) {
            val t = wave.progress; val fade = 1f - t * t
            val innerScale = 0.55f + t * 2.0f; val outerScale = 0.45f + t * 2.4f
            pair.first.position = wave.center; pair.first.scale = Scale(innerScale)
            pair.second.position = Position(wave.center.x, 0.012f, wave.center.z)
            pair.second.scale = Scale(outerScale, 1f, outerScale)
            mats.waveInner[i].setColor(flashColor.copy(alpha = (0.96f * fade).coerceIn(0f, 0.96f)))
            val outerTone = if (flashColor == Color(0xFFFF6D1F)) Color(0xFFFFB703) else Color(0xFFE11D48)
            mats.waveOuter[i].setColor(outerTone.copy(alpha = (0.92f * fade).coerceIn(0f, 0.95f)))
        }
    }
}
