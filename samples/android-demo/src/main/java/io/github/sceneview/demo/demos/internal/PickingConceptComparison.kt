package io.github.sceneview.demo.demos.internal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.ShowroomViewOptions
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ModelNode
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
import kotlin.math.cos
import kotlin.math.sin

internal enum class PickingConcept(val qaStateId: String, val assetPath: String) {
    KineticChime("concept_a", "procedural/kinetic-chime.glb"),
    AtelierTotem("concept_b", "procedural/atelier-totem.glb"),
    LuminousCloche("concept_c", "models/khronos_iridescent_dish.glb");

    companion object {
        fun fromQaState(qaState: String?): PickingConcept? = entries.firstOrNull { it.qaStateId == qaState }
    }
}

/** Temporary debug-only comparison stage used to evaluate three artistic directions on emulator. */
@Composable
internal fun PickingConceptComparisonStage(
    concept: PickingConcept,
    onBack: () -> Unit,
    statusPill: @Composable (text: String, spoken: String) -> Unit,
) {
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

    val hdrPath = ShowroomMath.hdrPath(showroomDark)
    val firstFrame = rememberFirstFrameState(engine)
    val baseEnvironment = rememberModelDemoEnvironment(
        environmentLoader = environmentLoader,
        firstFrame = firstFrame,
        assetPath = hdrPath,
        requestRender = renderInvalidator::requestRender,
    )
    val environment = remember(baseEnvironment, showroom) { baseEnvironment.copy(skybox = showroom.skybox) }
    val instance = rememberModelInstance(modelLoader, concept.assetPath)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = instance != null)

    val stageRadius = 1.6f
    ShowroomToneMapping(engine, view, neutral = true, requestRender = renderInvalidator::requestRender)
    ShowroomViewOptions(
        view = view,
        isDark = showroomDark,
        staged = true,
        showroomLit = true,
        radius = stageRadius,
        requestRender = renderInvalidator::requestRender,
    )

    val pedestalMat = remember(materialLoader, showroomDark) {
        materialLoader.createColorInstance(
            color = if (showroomDark) Color(0xFF1F232C) else Color(0xFF282C36),
            metallic = 0.16f,
            roughness = 0.34f,
        )
    }
    val brassRimMat = remember(materialLoader) {
        materialLoader.createColorInstance(color = Color(0xFFE3B860), metallic = 0.92f, roughness = 0.22f)
    }
    DisposableEffect(pedestalMat, brassRimMat) {
        onDispose {
            materialLoader.destroyMaterialInstance(pedestalMat)
            materialLoader.destroyMaterialInstance(brassRimMat)
        }
    }

    var heroNode by remember(concept) { mutableStateOf<ModelNode?>(null) }
    val restTransforms = remember(concept) { mutableMapOf<String, Transform>() }
    val pickColor = PickingStageMath.pickHighlightColor(showroomDark)
    val warmGlow = if (showroomDark) Color(0xFFFF9F43) else Color(0xFFFF6B35)

    LaunchedEffect(heroNode, instance, showroomDark, concept) {
        val node = heroNode ?: return@LaunchedEffect
        if (node.isModelDestroyed) return@LaunchedEffect
        node.parts.forEach { part ->
            val key = part.name ?: return@forEach
            restTransforms.putIfAbsent(key, Transform(part.renderableNode.transform))
            part.reset()
        }
        when (concept) {
            PickingConcept.KineticChime -> {
                posePart(node, restTransforms, "cobalt_tear", rot = Rotation(z = -18f))?.let {
                    applyPartGlow(it, pickColor, if (showroomDark) 0.68f else 0.82f)
                }
                posePart(node, restTransforms, "coral_crescent", rot = Rotation(z = 12f))?.let {
                    applyPartGlow(it, warmGlow, if (showroomDark) 0.34f else 0.42f)
                }
                posePart(node, restTransforms, "brass_bell", rot = Rotation(z = -3.5f))
            }
            PickingConcept.AtelierTotem -> {
                posePart(
                    node, restTransforms, "cobalt_arch",
                    offset = Position(0.055f, 0.032f, 0.095f),
                    rot = Rotation(x = 8f, y = -12f, z = 0f),
                )?.let { applyPartGlow(it, pickColor, if (showroomDark) 0.70f else 0.85f) }
                posePart(
                    node, restTransforms, "emerald_lens",
                    offset = Position(-0.018f, 0.010f, -0.012f),
                    rot = Rotation(x = -4f, y = 7f, z = -5f),
                )
            }
            PickingConcept.LuminousCloche -> {
                posePart(
                    node, restTransforms, "glassCover",
                    offset = Position(0.045f, 0.145f, 0.025f),
                    rot = Rotation(x = -12f, y = 0f, z = -11f),
                )?.let { applyPartGlow(it, pickColor, if (showroomDark) 0.55f else 0.65f) }
                node.parts.firstOrNull { it.name == "olives" }?.let {
                    applyPartGlow(it, warmGlow, if (showroomDark) 0.28f else 0.32f)
                }
            }
        }
        renderInvalidator.requestRender()
    }

    val statusText = when (concept) {
        PickingConcept.KineticChime -> "Kinetic Chime · Cobalt Tear"
        PickingConcept.AtelierTotem -> "Atelier Totem · Cobalt Arch"
        PickingConcept.LuminousCloche -> "Iridescent Dish · Glass cover"
    }

    DemoScaffold(
        title = stringResource(R.string.demo_picking_collision_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        loadingLabel = stringResource(R.string.demo_picking_collision_loading),
        themedStage = true,
        actionsMenu = true,
        onReset = recenter::recenter,
        dock = listOf(recenterDockItem(recenter)),
        bottomOverlay = { statusPill(statusText, statusText) },
    ) {
        val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
        BoxWithConstraints(Modifier.fillMaxSize().background(showroomPalette.horizon)) {
            val frame = demoSceneFrame()
            val (target, orbitRadius, azimuthDeg, elevationDeg) = remember(concept, frame.restingAspect) {
                when (concept) {
                    PickingConcept.KineticChime -> CameraSpec(
                        target = Position(0f, 0.53f, 0f),
                        radius = fitOrbitRadius(0.88f, 1.10f, 0.34f, frame.restingAspect, elevationDegrees = 7f, fill = 0.80f, azimuthInvariant = false, focalLengthMm = 30.0),
                        azimuthDeg = 16f,
                        elevationDeg = 7f,
                    )
                    PickingConcept.AtelierTotem -> CameraSpec(
                        target = Position(0f, 0.54f, 0f),
                        radius = fitOrbitRadius(0.56f, 1.10f, 0.56f, frame.restingAspect, elevationDegrees = 9f, fill = 0.74f, azimuthInvariant = true, focalLengthMm = 30.0),
                        azimuthDeg = 22f,
                        elevationDeg = 9f,
                    )
                    PickingConcept.LuminousCloche -> CameraSpec(
                        target = Position(0f, 0.41f, 0f),
                        radius = fitOrbitRadius(0.58f, 0.76f, 0.58f, frame.restingAspect, elevationDegrees = 19f, fill = 0.74f, azimuthInvariant = true, focalLengthMm = 30.0),
                        azimuthDeg = 22f,
                        elevationDeg = 19f,
                    )
                }
            }
            val homeEye = remember(target, orbitRadius, azimuthDeg, elevationDeg) {
                val az = azimuthDeg * (PI / 180.0)
                val el = elevationDeg * (PI / 180.0)
                val horiz = orbitRadius * cos(el).toFloat()
                Position(
                    x = target.x + horiz * sin(az).toFloat(),
                    y = target.y + orbitRadius * sin(el).toFloat(),
                    z = target.z + horiz * cos(az).toFloat(),
                )
            }
            val cameraNode = rememberCameraNode(engine) { focalLength = 30.0 }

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
                    center = target,
                    floorY = 0f,
                    radius = stageRadius,
                )
                if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
            }

            val cameraManipulator = rememberCameraManipulator(orbitHomePosition = homeEye, targetPosition = target, key = recenter.generation)
            SceneView(
                modifier = Modifier.fillMaxSize(),
                renderInvalidator = renderInvalidator,
                onFrame = { nanos ->
                    firstFrame.onFrame(nanos)
                    if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                    if (instance == null || modelLoader.isLoading || !firstFrame.sceneReady.value) renderInvalidator.requestRender()
                },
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
            ) {
                ShowroomFloor(
                    stage = showroom,
                    center = target,
                    floorY = 0f,
                    radius = stageRadius,
                    halfWidth = 0.65f,
                    halfDepth = 0.65f,
                    yawDegrees = 0f,
                    showFloor = true,
                    shadowAlpha = 0f,
                    contactCore = false,
                )
                val (shadowW, shadowD) = when (concept) {
                    PickingConcept.KineticChime -> 1.15f to 0.56f
                    PickingConcept.AtelierTotem -> 0.74f to 0.74f
                    PickingConcept.LuminousCloche -> 0.68f to 0.68f
                }
                ContactShadow(
                    size = Size(1f, 0f, 1f),
                    context = ContactShadowContext.Floor,
                    intensity = ShowroomMath.FLOOR_SHADOW_INTENSITY,
                    position = Position(0f, 0f, 0f),
                    scale = Scale(shadowW, 0.02f, shadowD),
                )
                ContactShadow(
                    size = Size(1f, 0f, 1f),
                    context = ContactShadowContext.TableTop,
                    intensity = ShowroomMath.CONTACT_SHADOW_INTENSITY,
                    position = Position(0f, 0f, 0f),
                    scale = Scale(shadowW * 0.72f, 0.02f, shadowD * 0.72f),
                )
                if (concept == PickingConcept.LuminousCloche) {
                    CylinderNode(
                        radius = 0.19f,
                        height = 0.34f,
                        materialInstance = pedestalMat,
                        position = Position(0f, 0.17f, 0f),
                        apply = { isTouchable = false },
                    )
                    CylinderNode(
                        radius = 0.205f,
                        height = 0.016f,
                        materialInstance = brassRimMat,
                        position = Position(0f, 0.346f, 0f),
                        apply = { isTouchable = false },
                    )
                }
                instance?.let { model ->
                    if (concept == PickingConcept.LuminousCloche) {
                        ModelNode(
                            modelInstance = model,
                            scaleToUnits = 0.56f,
                            centerOrigin = Position(0f, -1f, 0f),
                            position = Position(0f, 0.354f, 0f),
                            apply = { heroNode = this },
                        )
                    } else {
                        ModelNode(
                            modelInstance = model,
                            apply = { heroNode = this },
                        )
                    }
                }
            }
        }
    }
}

private data class CameraSpec(
    val target: Position,
    val radius: Float,
    val azimuthDeg: Float,
    val elevationDeg: Float,
)

private fun posePart(
    node: ModelNode,
    rest: Map<String, Transform>,
    partName: String,
    offset: Position = Position(0f, 0f, 0f),
    rot: Rotation = Rotation(0f, 0f, 0f),
) = node.parts.firstOrNull { it.name == partName }?.also { part ->
    val base = rest[partName] ?: return@also
    part.renderableNode.transform = Transform(
        position = Position(base.position.x + offset.x, base.position.y + offset.y, base.position.z + offset.z),
        quaternion = base.quaternion * Quaternion.fromEuler(rot),
        scale = base.scale,
    )
}
