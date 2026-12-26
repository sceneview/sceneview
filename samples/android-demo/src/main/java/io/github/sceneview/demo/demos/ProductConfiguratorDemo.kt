@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.app.ActivityManager
import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import dev.romainguy.kotlin.math.length
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.BundledModelCredit
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_MODEL_PATH
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_QA_CUSTOMIZED
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_SWATCHES
import io.github.sceneview.demo.demos.internal.ConfiguratorFinish
import io.github.sceneview.demo.demos.internal.ConfiguratorLighting
import io.github.sceneview.demo.demos.internal.ConfiguratorPartRole
import io.github.sceneview.demo.demos.internal.ConfiguratorSwatch
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.PartStyleOverride
import io.github.sceneview.demo.demos.internal.configuratorBundledCredit
import io.github.sceneview.demo.demos.internal.configuratorEffectiveEnamelColor
import io.github.sceneview.demo.demos.internal.configuratorPartKey
import io.github.sceneview.demo.demos.internal.configuratorPartLabelRes
import io.github.sceneview.demo.demos.internal.configuratorQaSeed
import io.github.sceneview.demo.demos.internal.configuratorShouldKeepTexture
import io.github.sceneview.demo.demos.internal.matchingConfiguratorParts
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberBackendDrainWait
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.rememberHeroOrbitCameraManipulator
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomReflection
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.rememberShowroomReflection
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.haptic.rememberHapticFeedback
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.material.setClearCoatFactor
import io.github.sceneview.material.setEmissiveFactor
import io.github.sceneview.material.setMetallicFactor
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberFillLightNode
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.toAabb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ConfiguratorTrayTab {
    Parts,
    Editions,
}

private const val HERO_SPIN_MILLIS: Int = 36_000
private const val COVER_FRAMES: Int = 2
private const val PART_PULSE_DURATION_MS: Int = 420
private const val CONFIGURATOR_FILL: Float = 0.88f

/**
 * Studio **Product Configurator** showcasing per-part glTF picking (`ModelNode.onPartTap`),
 * material cloning & customization (`copyMaterialInstance`, `setMaterialInstance`, `setColor`,
 * `reset`), `KHR_materials_variants` factory editions, and 360° IBL lighting (`rememberEnvironment`).
 */
@Composable
fun ProductConfiguratorDemo(onBack: () -> Unit) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val scope = rememberCoroutineScope()

    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val showroomDark = showroomIsDark()
    val showroom = rememberShowroomStage(engine, view, materialLoader)
    val showroomReflection = rememberShowroomReflection(engine, view)
    val recenter = rememberCameraRecenter()

    val credit by produceState(initialValue = configuratorBundledCredit(null), context) {
        value = withContext(Dispatchers.IO) {
            val md = runCatching {
                context.assets.open("CREDITS.md").bufferedReader().use { it.readText() }
            }.getOrNull()
            configuratorBundledCredit(md)
        }
    }

    var activeLighting by rememberSaveable { mutableStateOf(ConfiguratorLighting.Showroom) }
    val lightingPath = activeLighting.assetPath(showroomDark)
    val lightingEnvironment = rememberEnvironment(environmentLoader, lightingPath)
    val showBackdrop = activeLighting.showEnvironmentBackdrop && lightingEnvironment.skybox != null
    val showroomStaged = !showBackdrop
    val showroomLit = ShowroomMath.isShowroom(lightingPath)

    LaunchedEffect(lightingEnvironment, lightingPath) {
        lightingEnvironment.indirectLight?.intensity = ShowroomMath.baseIntensity(lightingPath)
        renderInvalidator.requestRender()
    }
    val stagedEnvironment = remember(lightingEnvironment, showroomStaged, showroom) {
        if (showroomStaged) lightingEnvironment.copy(skybox = showroom.skybox) else lightingEnvironment
    }
    ShowroomToneMapping(engine, view, neutral = showroomLit, requestRender = renderInvalidator::requestRender)

    val modelInstance = rememberModelInstance(modelLoader, CONFIGURATOR_MODEL_PATH)
    var watchNode by remember { mutableStateOf<ModelNode?>(null) }
    var selectedPartKey by rememberSaveable { mutableStateOf<String?>(null) }
    var applyToMatchingMaterial by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable { mutableStateOf(ConfiguratorTrayTab.Parts) }
    var selectedVariantIndex by rememberSaveable { mutableIntStateOf(0) }
    var autoOrbit by rememberSaveable { mutableStateOf(true) }
    var userPausedOrbit by remember { mutableStateOf(false) }

    val partOverrides = remember { mutableStateMapOf<String, PartStyleOverride>() }
    val ownedMaterials = remember(modelInstance) { mutableMapOf<String, MaterialInstance>() }
    val pulseHighlight = remember { Animatable(0f) }
    var pulseTargetKey by remember { mutableStateOf<String?>(null) }
    var pulseGeneration by remember { mutableIntStateOf(0) }

    DisposableEffect(modelInstance, materialLoader) {
        onDispose {
            ownedMaterials.values.forEach { instance ->
                runCatching { materialLoader.destroyMaterialInstance(instance) }
            }
            ownedMaterials.clear()
        }
    }

    val variantNames = remember(modelInstance) {
        modelInstance?.materialVariantNames?.toList().orEmpty()
    }

    val firstFrame = rememberFirstFrameState(engine)
    val modelDrain = rememberBackendDrainWait(engine)
    val modelFramesSeen = remember { mutableIntStateOf(0) }
    val hasModelRef = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    hasModelRef.set(modelInstance != null)
    val firstFrameReady = remember {
        derivedStateOf { firstFrame.rendered.value && modelFramesSeen.intValue >= COVER_FRAMES }
    }
    val onFrame: (Long) -> Unit = remember(firstFrame, modelLoader, modelDrain, renderInvalidator) {
        { nanos ->
            firstFrame.onFrame(nanos)
            if (hasModelRef.get() && modelFramesSeen.intValue < COVER_FRAMES &&
                runCatching { modelLoader.progress >= 1f }.getOrDefault(true)
            ) {
                if (modelFramesSeen.intValue < COVER_FRAMES - 1) {
                    modelFramesSeen.intValue++
                    renderInvalidator.requestRender()
                } else {
                    modelDrain.start { modelFramesSeen.intValue = COVER_FRAMES }
                }
            }
        }
    }

    val rawExtents = remember(modelInstance) {
        modelInstance?.model?.restPoseBoundingBox?.toAabb()?.takeUnless { it.isEmpty }?.extents
    }
    val worldExtents = remember(rawExtents) {
        val raw = rawExtents ?: return@remember Size(0.75f, 0.92f, 1.0f)
        val longest = maxOf(raw.x, raw.y, raw.z)
        val scale = if (longest > 0f) LightingStage.HERO_UNITS / longest else 1f
        Size(raw.x * scale, raw.y * scale, raw.z * scale)
    }
    val modelHalfExtent = remember(worldExtents) {
        Position(worldExtents.x * 0.5f, worldExtents.y * 0.5f, worldExtents.z * 0.5f)
    }
    val modelCenter = remember(modelHalfExtent) { Position(0f, modelHalfExtent.y, 0f) }
    val stageRadius = remember(modelHalfExtent) { length(modelHalfExtent).coerceAtLeast(0.5f) }

    val activeParts = watchNode?.parts.orEmpty()
    val selectedPart = remember(activeParts, selectedPartKey) {
        selectedPartKey?.let { key -> activeParts.firstOrNull { configuratorPartKey(it) == key } }
    }
    val matchingGroupSize = remember(activeParts, selectedPart) {
        val matName = selectedPart?.materialName
        if (matName.isNullOrBlank()) 1 else activeParts.count { it.materialName == matName }.coerceAtLeast(1)
    }

    // Apply debug QA seed (`--es qa_state customized`) once the node & parts exist.
    val qaStateId = DemoSettings.qaDemoState?.takeIf { qaStateOverridesAllowed() }
    // Temporary capture run override so preview.yml renders the customized ("after") showcase.
    val qaSeed = remember(qaStateId) { configuratorQaSeed(qaStateId ?: CONFIGURATOR_QA_CUSTOMIZED) }
    LaunchedEffect(watchNode, qaSeed, showroomDark) {
        val node = watchNode ?: return@LaunchedEffect
        val seed = qaSeed ?: return@LaunchedEffect
        resetAllPartOverrides(node, partOverrides, ownedMaterials, materialLoader)
        for ((nodeName, override) in seed.overridesByNodeName) {
            for (part in node.parts.filter { it.name == nodeName }) {
                val key = configuratorPartKey(part)
                partOverrides[key] = override
                applyPartStyleOverride(part, override, showroomDark, materialLoader, ownedMaterials)
            }
        }
        selectedPartKey = seed.selectedNodeName?.let { targetName ->
            node.parts.firstOrNull { it.name == targetName }?.let(::configuratorPartKey)
        }
        renderInvalidator.requestRender()
    }

    // Transient luminous highlight pulse so a newly tapped part stands out visually in 3D.
    LaunchedEffect(pulseTargetKey, pulseGeneration, watchNode) {
        val targetKey = pulseTargetKey ?: return@LaunchedEffect
        if (pulseGeneration == 0 || DemoSettings.qaMode) return@LaunchedEffect
        val node = watchNode ?: return@LaunchedEffect
        val part = node.parts.firstOrNull { configuratorPartKey(it) == targetKey } ?: return@LaunchedEffect
        val currentOverride = partOverrides[targetKey]
        if (currentOverride?.finish?.usesCustomMaterial == true) return@LaunchedEffect

        val pulseTint = if (showroomDark) Color(0xFF7D9BFF) else Color(0xFF1346D1)
        val instance = runCatching { part.copyMaterialInstance() }.getOrNull() ?: return@LaunchedEffect
        if (instance.materialOrNull?.hasParameter("emissiveFactor") != true) return@LaunchedEffect

        pulseHighlight.snapTo(0.75f)
        pulseHighlight.animateTo(0f, animationSpec = tween(PART_PULSE_DURATION_MS)) {
            val linearGlow = colorOf(pulseTint).toLinearSpace() * value
            instance.setEmissiveFactor(linearGlow)
            renderInvalidator.requestRender()
        }
        // Only clear temporary copy if the user hasn't customized this part permanently yet.
        if (partOverrides[targetKey]?.isDefault != false) {
            part.reset()
            renderInvalidator.requestRender()
        }
    }

    val selectPart: (ModelPart) -> Unit = { part ->
        haptic.selection()
        val key = configuratorPartKey(part)
        selectedPartKey = key
        applyToMatchingMaterial = false
        userPausedOrbit = true
        pulseTargetKey = key
        pulseGeneration++
        renderInvalidator.requestRender()
    }

    val applyStyleToSelection: ((PartStyleOverride) -> PartStyleOverride) -> Unit = { transform ->
        val node = watchNode
        val part = selectedPart ?: node?.parts?.firstOrNull { it.name == "Bezel Frame" }
        if (node != null && part != null) {
            haptic.selection()
            val selectedKey = configuratorPartKey(part)
            if (selectedPartKey == null) selectedPartKey = selectedKey
            val targets = matchingConfiguratorParts(node.parts, part, applyToMatchingMaterial)
            targets.forEach { target ->
                val targetKey = configuratorPartKey(target)
                val next = transform(partOverrides[targetKey] ?: PartStyleOverride())
                if (next.isDefault) {
                    partOverrides.remove(targetKey)
                } else {
                    partOverrides[targetKey] = next
                }
                applyPartStyleOverride(target, next, showroomDark, materialLoader, ownedMaterials)
            }
            userPausedOrbit = true
            renderInvalidator.requestRender()
        }
    }

    val selectEdition: (Int) -> Unit = { index ->
        val node = watchNode
        val instance = modelInstance
        if (node != null && instance != null && index in variantNames.indices) {
            haptic.medium()
            resetAllPartOverrides(node, partOverrides, ownedMaterials, materialLoader)
            instance.applyMaterialVariant(index)
            selectedVariantIndex = index
            userPausedOrbit = true
            renderInvalidator.requestRender()
        }
    }

    val resetAll: () -> Unit = {
        val node = watchNode
        val instance = modelInstance
        if (node != null) {
            resetAllPartOverrides(node, partOverrides, ownedMaterials, materialLoader)
        }
        if (instance != null && variantNames.isNotEmpty()) {
            instance.applyMaterialVariant(0)
            selectedVariantIndex = 0
        }
        selectedPartKey = null
        applyToMatchingMaterial = false
        activeLighting = ConfiguratorLighting.Showroom
        userPausedOrbit = false
        autoOrbit = true
        renderInvalidator.requestRender()
    }

    val resetSelectedPart: () -> Unit = {
        val node = watchNode
        val part = selectedPart
        if (node != null && part != null) {
            haptic.selection()
            val targets = matchingConfiguratorParts(node.parts, part, applyToMatchingMaterial)
            targets.forEach { target ->
                val key = configuratorPartKey(target)
                partOverrides.remove(key)
                applyPartStyleOverride(target, PartStyleOverride(), showroomDark, materialLoader, ownedMaterials)
            }
            renderInvalidator.requestRender()
        }
    }

    val activeOverride = remember(selectedPartKey, partOverrides.toMap()) {
        selectedPartKey?.let { partOverrides[it] } ?: PartStyleOverride()
    }
    val hasAnyOverride by remember { derivedStateOf { partOverrides.isNotEmpty() || selectedVariantIndex != 0 } }
    val selectedPartDisplay = selectedPart?.let { part ->
        configuratorPartLabelRes(part.name, part.materialName)?.let { stringResource(it) }
            ?: part.name?.takeIf { it.isNotBlank() }
            ?: part.materialName
    }
    val activeRole = remember(selectedPart) {
        val name = selectedPart?.name
        ConfiguratorPartRole.entries.firstOrNull { name in it.nodeNames }
    }

    val reflectionAllowed = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true
    }

    DemoScaffold(
        title = stringResource(R.string.demo_product_configurator_title),
        onBack = onBack,
        firstFrameRendered = firstFrameReady,
        sceneReady = firstFrameReady,
        loadingLabel = stringResource(R.string.product_configurator_loading),
        themedStage = true,
        onReset = resetAll,
        dock = listOf(
            DockItem(
                icon = if (autoOrbit && !userPausedOrbit) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(
                    if (autoOrbit && !userPausedOrbit) R.string.product_configurator_pause_spin
                    else R.string.product_configurator_play_spin,
                ),
                onClick = {
                    val running = autoOrbit && !userPausedOrbit
                    autoOrbit = !running
                    userPausedOrbit = false
                    renderInvalidator.requestRender()
                },
                selected = autoOrbit && !userPausedOrbit,
            ),
            recenterDockItem {
                recenter.recenter()
                userPausedOrbit = false
                renderInvalidator.requestRender()
            },
        ),
        controls = {
            ConfiguratorSettingsContent(
                variantNames = variantNames,
                selectedVariantIndex = selectedVariantIndex,
                onSelectEdition = selectEdition,
                activeLighting = activeLighting,
                onSelectLighting = {
                    activeLighting = it
                    renderInvalidator.requestRender()
                },
                hasOverrides = hasAnyOverride,
                onResetAll = resetAll,
            )
        },
        bottomOverlay = {
            ConfiguratorBottomPanel(
                selectedPartLabel = selectedPartDisplay,
                selectedOverride = activeOverride,
                activeRole = activeRole,
                matchingGroupSize = matchingGroupSize,
                applyToMatchingMaterial = applyToMatchingMaterial,
                onToggleMatchingMaterial = { applyToMatchingMaterial = !applyToMatchingMaterial },
                activeTab = activeTab,
                onSelectTab = { activeTab = it },
                variantNames = variantNames,
                selectedVariantIndex = selectedVariantIndex,
                onSelectEdition = selectEdition,
                activeLighting = activeLighting,
                onSelectLighting = {
                    activeLighting = it
                    renderInvalidator.requestRender()
                },
                onSelectRole = { role ->
                    val target = watchNode?.parts?.firstOrNull { it.name in role.nodeNames }
                    if (target != null) selectPart(target)
                },
                onSelectFinish = { finish ->
                    applyStyleToSelection { it.copy(finish = finish) }
                },
                onSelectSwatch = { swatch ->
                    applyStyleToSelection {
                        it.copy(swatchKey = swatch.key.takeUnless { k -> k == "original" })
                    }
                },
                canResetSelected = selectedPart != null && !activeOverride.isDefault,
                onResetSelected = resetSelectedPart,
                credit = credit,
            )
        },
    ) {
        val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(showroomPalette.horizon),
        ) {
            val frame = demoSceneFrame()
            val orbitRadius = remember(worldExtents, frame.restingAspect) {
                fitOrbitRadius(
                    extentX = worldExtents.x,
                    extentY = worldExtents.y,
                    extentZ = worldExtents.z,
                    aspect = frame.restingAspect,
                    elevationDegrees = 18f,
                    fill = CONFIGURATOR_FILL,
                    focalLengthMm = VIEWER_FOCAL_LENGTH_MM,
                )
            }
            val cameraNode = rememberCameraNode(engine) { focalLength = VIEWER_FOCAL_LENGTH_MM }
            val mainLight = rememberMainLightNode(engine)
            val fillLight = rememberFillLightNode(engine)
            val watchNodeHolder = remember { arrayOfNulls<ModelNode>(1) }
            SideEffect {
                val near = (orbitRadius * 0.05f).coerceIn(0.005f, 0.08f)
                if (cameraNode.near != near) cameraNode.near = near
            }
            SideEffect {
                val look = ShowroomStage.Look(
                    palette = showroomPalette,
                    isDark = showroomDark,
                    neutral = showroomLit,
                    irradiance = ShowroomMath.upwardIrradiance(lightingPath),
                    baseIntensity = ShowroomMath.baseIntensity(lightingPath),
                    slider = 1f,
                    exposure = ShowroomMath.exposure(
                        cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity,
                    ),
                    lights = !showroomLit,
                    staged = showroomStaged,
                    center = modelCenter,
                    floorY = 0f,
                    radius = stageRadius,
                )
                if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
            }

            val cameraManipulator = rememberHeroOrbitCameraManipulator(
                trigger = autoOrbit && !userPausedOrbit && modelInstance != null,
                radius = orbitRadius,
                yHeight = LightingStage.orbitHeight(orbitRadius),
                recenterGeneration = recenter.generation,
                requestRender = renderInvalidator::requestRender,
                durationMillis = HERO_SPIN_MILLIS,
                staticYaw = LightingStage.STATIC_YAW,
                target = modelCenter,
                maxPolarDegrees = LightingStage.maxOrbitPolarDegrees(orbitRadius, modelCenter.y),
            )
            val stageOnFrame: (Long) -> Unit = remember(onFrame, showroom, showroomReflection, cameraNode, renderInvalidator) {
                { nanos ->
                    onFrame(nanos)
                    if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                    if (showroomReflection.onFrame()) renderInvalidator.requestRender()
                }
            }

            SceneView(
                modifier = Modifier.fillMaxSize(),
                renderInvalidator = renderInvalidator,
                onFrame = stageOnFrame,
                engine = engine,
                view = view,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = stagedEnvironment,
                mainLightNode = mainLight.takeUnless { showroomLit },
                fillLightNode = fillLight.takeUnless { showroomLit },
                autoCenterContent = false,
                contentPadding = frame.contentPadding,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                onTouchEvent = { event, _ ->
                    if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                        userPausedOrbit = true
                    }
                    false
                },
            ) {
                SideEffect {
                    val pose = if (reflectionAllowed && showroomStaged && modelInstance != null) {
                        ShowroomReflection.Pose(
                            center = modelCenter,
                            floorY = -ShowroomMath.FLOOR_DROP_RADII * stageRadius,
                            radius = stageRadius,
                            halfWidth = modelHalfExtent.x,
                            halfDepth = modelHalfExtent.z,
                            height = worldExtents.y,
                            yawDegrees = LightingStage.HERO_YAW_DEGREES,
                            lift = 0f,
                            isDark = showroomDark,
                        )
                    } else null
                    if (showroomReflection.set(showroom.floorMaterial, pose)) renderInvalidator.requestRender()
                }

                if (modelInstance != null) {
                    ShowroomFloor(
                        stage = showroom,
                        center = modelCenter,
                        floorY = 0f,
                        radius = stageRadius,
                        halfWidth = modelHalfExtent.x,
                        halfDepth = modelHalfExtent.z,
                        yawDegrees = LightingStage.HERO_YAW_DEGREES,
                        showFloor = showroomStaged,
                        shadowAlpha = 1f,
                    )
                    // Center the off-origin watch at its own bounds before yawing so it turns in place.
                    Node(
                        position = Position(y = modelCenter.y),
                        rotation = Rotation(y = LightingStage.HERO_YAW_DEGREES),
                    ) {
                        ModelNode(
                            modelInstance = modelInstance,
                            scaleToUnits = LightingStage.HERO_UNITS,
                            centerOrigin = Position(),
                            autoAnimate = false,
                            onPartTap = { part, _ ->
                                watchNodeHolder[0] = part.node
                                scope.launch { selectPart(part) }
                            },
                            apply = {
                                renderableNodes.forEach { renderable ->
                                    renderable.setLayerMask(
                                        ShowroomReflection.MIRROR_LAYER,
                                        ShowroomReflection.MIRROR_LAYER,
                                    )
                                }
                                watchNodeHolder[0] = this
                            },
                        )
                    }
                    SideEffect {
                        watchNodeHolder[0]?.let { captured ->
                            if (watchNode !== captured) watchNode = captured
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfiguratorBottomPanel(
    selectedPartLabel: String?,
    selectedOverride: PartStyleOverride,
    activeRole: ConfiguratorPartRole?,
    matchingGroupSize: Int,
    applyToMatchingMaterial: Boolean,
    onToggleMatchingMaterial: () -> Unit,
    activeTab: ConfiguratorTrayTab,
    onSelectTab: (ConfiguratorTrayTab) -> Unit,
    variantNames: List<String>,
    selectedVariantIndex: Int,
    onSelectEdition: (Int) -> Unit,
    activeLighting: ConfiguratorLighting,
    onSelectLighting: (ConfiguratorLighting) -> Unit,
    onSelectRole: (ConfiguratorPartRole) -> Unit,
    onSelectFinish: (ConfiguratorFinish) -> Unit,
    onSelectSwatch: (ConfiguratorSwatch) -> Unit,
    canResetSelected: Boolean,
    onResetSelected: () -> Unit,
    credit: BundledModelCredit,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val finishLabel = stringResource(selectedOverride.finish.labelRes)
    val colorLabel = selectedOverride.swatch?.let { stringResource(it.labelRes) }
    val summaryText = when {
        selectedPartLabel == null -> stringResource(R.string.product_configurator_tap_hint)
        colorLabel != null && selectedOverride.finish != ConfiguratorFinish.Original ->
            stringResource(R.string.product_configurator_part_summary_both, selectedPartLabel, finishLabel, colorLabel)
        colorLabel != null ->
            stringResource(R.string.product_configurator_part_summary_one, selectedPartLabel, colorLabel)
        selectedOverride.finish != ConfiguratorFinish.Original ->
            stringResource(R.string.product_configurator_part_summary_one, selectedPartLabel, finishLabel)
        else -> stringResource(R.string.product_configurator_part_selected, selectedPartLabel)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SceneViewTokens.Space.md),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .testTag("configurator-panel"),
            shape = RoundedCornerShape(SceneViewTokens.Radius.xl),
            color = surfaceColor,
            border = BorderStroke(SceneViewTokens.Glass.borderWidth, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = SceneViewTokens.Space.md,
                    vertical = SceneViewTokens.Space.sm + SceneViewTokens.Space.xs,
                ),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs + 2.dp),
            ) {
                // Header: live tapped-part indicator + mode switcher (Parts vs Editions).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                    ) {
                        val indicatorColor = selectedOverride.swatch?.previewColor ?: MaterialTheme.colorScheme.primary
                        if (selectedPartLabel == null) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(indicatorColor),
                            )
                        }
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("configurator-selected-label"),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                    ) {
                        if (matchingGroupSize > 1 && activeTab == ConfiguratorTrayTab.Parts) {
                            val groupLabel = stringResource(
                                if (applyToMatchingMaterial) R.string.product_configurator_scope_all
                                else R.string.product_configurator_scope_single,
                                matchingGroupSize,
                            )
                            ConfiguratorMiniPill(
                                label = groupLabel,
                                selected = applyToMatchingMaterial,
                                onClick = onToggleMatchingMaterial,
                            )
                        }
                        if (canResetSelected && activeTab == ConfiguratorTrayTab.Parts) {
                            Surface(
                                shape = RoundedCornerShape(SceneViewTokens.Radius.full),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
                                    .clickable(onClick = onResetSelected)
                                    .testTag("configurator-reset-part"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.product_configurator_reset_part),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.product_configurator_reset_part),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        ConfiguratorTabPill(
                            activeTab = activeTab,
                            onSelectTab = onSelectTab,
                        )
                    }
                }

                when (activeTab) {
                    ConfiguratorTrayTab.Parts -> {
                        // Row 1: Quick part selector pills synced 1:1 with 3D picking.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            ConfiguratorPartRole.entries.forEach { role ->
                                ConfiguratorOptionPill(
                                    label = stringResource(role.labelRes),
                                    selected = activeRole == role,
                                    accentSelected = true,
                                    onClick = { onSelectRole(role) },
                                    modifier = Modifier.testTag("configurator-part-${role.name.lowercase()}"),
                                )
                            }
                        }

                        // Row 2: PBR Finishes (`copyMaterialInstance` / `setMaterialInstance` / `reset`).
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            ConfiguratorFinish.entries.forEach { finish ->
                                ConfiguratorOptionPill(
                                    label = stringResource(finish.labelRes),
                                    selected = selectedOverride.finish == finish,
                                    accentSelected = false,
                                    onClick = { onSelectFinish(finish) },
                                    modifier = Modifier.testTag("configurator-finish-${finish.name.lowercase()}"),
                                )
                            }
                        }

                        // Row 3: Studio Color Swatches.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs + 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val activeSwatchKey = selectedOverride.swatchKey ?: "original"
                            CONFIGURATOR_SWATCHES.forEach { swatch ->
                                ConfiguratorColorSwatchButton(
                                    swatch = swatch,
                                    selected = activeSwatchKey == swatch.key,
                                    onClick = { onSelectSwatch(swatch) },
                                )
                            }
                        }
                    }

                    ConfiguratorTrayTab.Editions -> {
                        if (variantNames.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.product_configurator_editions_heading),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                            ) {
                                variantNames.forEachIndexed { index, name ->
                                    FilterChip(
                                        selected = selectedVariantIndex == index,
                                        onClick = { onSelectEdition(index) },
                                        label = {
                                            Text(
                                                text = name,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                            )
                                        },
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("configurator-edition-$index"),
                                        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.product_configurator_lighting_heading),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                        ) {
                            ConfiguratorLighting.entries.forEach { env ->
                                FilterChip(
                                    selected = activeLighting == env,
                                    onClick = { onSelectLighting(env) },
                                    label = {
                                        Text(
                                            text = stringResource(env.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                        )
                                    },
                                    modifier = Modifier.height(32.dp),
                                    shape = RoundedCornerShape(SceneViewTokens.Radius.full),
                                )
                            }
                        }
                    }
                }

                // Offline CC-BY-4.0 credit line: author left-ellipsized so the license is always intact.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("configurator-credit"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                ) {
                    Text(
                        text = stringResource(
                            R.string.product_configurator_credit_owner,
                            credit.title,
                            credit.author,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = credit.license,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfiguratorOptionPill(
    label: String,
    selected: Boolean,
    accentSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = when {
        selected && accentSelected -> MaterialTheme.colorScheme.primaryContainer
        selected -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    }
    val content = when {
        selected && accentSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (selected) null else BorderStroke(
        width = SceneViewTokens.Glass.borderWidth,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    )
    Surface(
        modifier = modifier
            .height(29.dp)
            .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = container,
        border = border,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ConfiguratorTabPill(
    activeTab: ConfiguratorTrayTab,
    onSelectTab: (ConfiguratorTrayTab) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
    ) {
        Row(
            modifier = Modifier
                .padding(2.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ConfiguratorTabItem(
                label = stringResource(R.string.product_configurator_tab_parts),
                selected = activeTab == ConfiguratorTrayTab.Parts,
                onClick = { onSelectTab(ConfiguratorTrayTab.Parts) },
                tag = "configurator-mode-parts",
            )
            ConfiguratorTabItem(
                label = stringResource(R.string.product_configurator_tab_editions),
                selected = activeTab == ConfiguratorTrayTab.Editions,
                onClick = { onSelectTab(ConfiguratorTrayTab.Editions) },
                tag = "configurator-mode-editions",
            )
        }
    }
}

@Composable
private fun ConfiguratorTabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Surface(
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier
            .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .testTag(tag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun ConfiguratorMiniPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ConfiguratorColorSwatchButton(
    swatch: ConfiguratorSwatch,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(swatch.labelRes)
    val ringColor = MaterialTheme.colorScheme.primary
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("configurator-swatch-${swatch.key}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (selected) Modifier.border(2.dp, ringColor, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (swatch.color == null) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        )
                        .border(1.dp, borderColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Filled.Check else Icons.Filled.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(swatch.previewColor)
                        .border(1.dp, borderColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        val iconTint = if (swatch.key == "titanium" || swatch.key == "gold") {
                            Color(0xFF1A1D24)
                        } else {
                            Color.White
                        }
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfiguratorSettingsContent(
    variantNames: List<String>,
    selectedVariantIndex: Int,
    onSelectEdition: (Int) -> Unit,
    activeLighting: ConfiguratorLighting,
    onSelectLighting: (ConfiguratorLighting) -> Unit,
    hasOverrides: Boolean,
    onResetAll: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SceneViewTokens.Space.xs),
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        if (variantNames.isNotEmpty()) {
            Text(
                text = stringResource(R.string.product_configurator_editions_heading),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                variantNames.forEachIndexed { index, name ->
                    FilterChip(
                        selected = selectedVariantIndex == index,
                        onClick = { onSelectEdition(index) },
                        label = { Text(name) },
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.product_configurator_lighting_heading),
            style = MaterialTheme.typography.titleSmall,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            ConfiguratorLighting.entries.forEach { env ->
                FilterChip(
                    selected = activeLighting == env,
                    onClick = { onSelectLighting(env) },
                    label = { Text(stringResource(env.labelRes)) },
                )
            }
        }
        if (hasOverrides) {
            FilterChip(
                selected = false,
                onClick = onResetAll,
                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                label = { Text(stringResource(R.string.product_configurator_reset_all)) },
            )
        }
    }
}

private fun resetAllPartOverrides(
    node: ModelNode,
    overrides: MutableMap<String, PartStyleOverride>,
    ownedMaterials: MutableMap<String, MaterialInstance>,
    materialLoader: MaterialLoader,
) {
    node.parts.forEach { part ->
        val key = configuratorPartKey(part)
        runCatching { part.reset() }
        ownedMaterials.remove(key)?.let { instance ->
            runCatching { materialLoader.destroyMaterialInstance(instance) }
        }
    }
    overrides.clear()
}

private fun applyPartStyleOverride(
    part: ModelPart,
    override: PartStyleOverride,
    isDark: Boolean,
    materialLoader: MaterialLoader,
    ownedMaterials: MutableMap<String, MaterialInstance>,
) {
    val key = configuratorPartKey(part)
    // Start cleanly from the original glTF / active-variant material before building the new style.
    runCatching { part.reset() }
    ownedMaterials.remove(key)?.let { old ->
        runCatching { materialLoader.destroyMaterialInstance(old) }
    }
    if (override.isDefault) return

    val finish = override.finish
    val chosenColor = override.swatch?.color
    if (finish.usesCustomMaterial) {
        val color = configuratorEffectiveEnamelColor(override.swatch, isDark)
        val instance = materialLoader.createColorInstance(
            color = color,
            metallic = finish.metallic ?: 0.04f,
            roughness = finish.roughness ?: 0.09f,
            reflectance = finish.reflectance,
        )
        part.setMaterialInstance(instance)
        ownedMaterials[key] = instance
        return
    }

    if (chosenColor != null) {
        part.setColor(chosenColor, keepTexture = configuratorShouldKeepTexture(part.name))
    }
    if (finish != ConfiguratorFinish.Original) {
        val copied = part.copyMaterialInstance()
        finish.metallic?.let { copied.setMetallicFactor(it) }
        finish.roughness?.let { copied.setRoughnessFactor(it) }
        finish.clearCoat?.let { cc ->
            if (copied.materialOrNull?.hasParameter("clearCoatFactor") == true) {
                copied.setClearCoatFactor(cc)
            }
        }
    }
}

@Preview(name = "Configurator panel (light)", showBackground = true)
@Composable
private fun ProductConfiguratorPanelPreviewLight() {
    SceneViewDemoTheme(darkTheme = false) {
        Box(Modifier.padding(PaddingValues(12.dp))) {
            ConfiguratorBottomPanel(
                selectedPartLabel = stringResource(R.string.product_configurator_part_bezel),
                selectedOverride = PartStyleOverride(swatchKey = "cobalt", finish = ConfiguratorFinish.Brushed),
                activeRole = ConfiguratorPartRole.Bezel,
                matchingGroupSize = 1,
                applyToMatchingMaterial = false,
                onToggleMatchingMaterial = {},
                activeTab = ConfiguratorTrayTab.Parts,
                onSelectTab = {},
                variantNames = listOf("Surgical White", "Midnight Gold", "Commerce Green", "Khronos Red"),
                selectedVariantIndex = 0,
                onSelectEdition = {},
                activeLighting = ConfiguratorLighting.Showroom,
                onSelectLighting = {},
                onSelectRole = {},
                onSelectFinish = {},
                onSelectSwatch = {},
                canResetSelected = true,
                onResetSelected = {},
                credit = configuratorBundledCredit(null),
            )
        }
    }
}
