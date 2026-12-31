@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_SWATCHES
import io.github.sceneview.demo.demos.internal.ConfiguratorFinish
import io.github.sceneview.demo.demos.internal.ConfiguratorLighting
import io.github.sceneview.demo.demos.internal.ConfiguratorPartRole
import io.github.sceneview.demo.demos.internal.ConfiguratorSwatch
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.PartStyleOverride
import io.github.sceneview.demo.demos.internal.configuratorBundledCredit
import io.github.sceneview.demo.demos.internal.configuratorDefaultVariantIndex
import io.github.sceneview.demo.demos.internal.configuratorEffectiveEnamelColor
import io.github.sceneview.demo.demos.internal.configuratorPartKey
import io.github.sceneview.demo.demos.internal.configuratorPartLabelRes
import io.github.sceneview.demo.demos.internal.configuratorQaSeed
import io.github.sceneview.demo.demos.internal.configuratorShouldKeepTexture
import io.github.sceneview.demo.demos.internal.configuratorTargetParts
import io.github.sceneview.demo.demos.internal.resolveTappedConfiguratorPart
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.rememberHeroOrbitCameraManipulator
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.DemoChoiceChip
import io.github.sceneview.demo.ui.ScrollingChipRow
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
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
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.toAabb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ConfiguratorTrayTab { Parts, Editions }

private const val HERO_SPIN_MILLIS: Int = 36_000
private const val PART_PULSE_DURATION_MS: Int = 420
private const val CONFIGURATOR_FILL: Float = 0.88f

/**
 * Interactive 3D product configurator showcasing per-part glTF picking (`ModelNode.onPartTap`),
 * material cloning/swapping (`copyMaterialInstance`, `setMaterialInstance`, `setColor`, `reset`),
 * glTF `KHR_materials_variants` editions, and 360° studio lighting (`rememberEnvironment`).
 */
@Composable
fun ProductConfiguratorDemo(onBack: () -> Unit) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val scope = rememberCoroutineScope()

    val engine = rememberEngine()
    val view = rememberView(engine)
    // Declare materialLoader before modelLoader / rememberModelInstance so Compose destroys
    // the model (unbinding any custom enamel instances) before materialLoader frees them.
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val showroomDark = showroomIsDark()
    val showroom = rememberShowroomStage(engine, view, materialLoader)
    val recenter = rememberCameraRecenter()

    val credit by produceState(initialValue = configuratorBundledCredit(null), context) {
        value = withContext(Dispatchers.IO) {
            configuratorBundledCredit(
                runCatching { context.assets.open("CREDITS.md").bufferedReader().use { it.readText() } }.getOrNull(),
            )
        }
    }

    var activeLighting by rememberSaveable { mutableStateOf(ConfiguratorLighting.Showroom) }
    val lightingPath = activeLighting.assetPath(showroomDark)
    val lightingEnvironment = rememberEnvironment(environmentLoader, lightingPath)
    val showroomStaged = !(activeLighting.showEnvironmentBackdrop && lightingEnvironment.skybox != null)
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
    val firstFrame = rememberFirstFrameState(engine)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = modelInstance != null)

    val variantNames = remember(modelInstance) { modelInstance?.materialVariantNames?.toList().orEmpty() }
    val defaultVariantIndex = remember(variantNames) { configuratorDefaultVariantIndex(variantNames) }

    var watchNode by remember { mutableStateOf<ModelNode?>(null) }
    var selectedPartKey by rememberSaveable { mutableStateOf<String?>(null) }
    var activeTab by rememberSaveable { mutableStateOf(ConfiguratorTrayTab.Parts) }
    var selectedVariantIndex by rememberSaveable { mutableIntStateOf(-1) }
    var autoOrbit by rememberSaveable { mutableStateOf(true) }
    var userPausedOrbit by remember { mutableStateOf(false) }

    LaunchedEffect(defaultVariantIndex) {
        if (selectedVariantIndex < 0 && defaultVariantIndex >= 0) selectedVariantIndex = defaultVariantIndex
    }

    val partOverrides = remember { mutableStateMapOf<String, PartStyleOverride>() }
    val ownedMaterials = remember(modelInstance) { mutableMapOf<String, MaterialInstance>() }
    val pulseHighlight = remember { Animatable(0f) }
    var pulseJob by remember { mutableStateOf<Job?>(null) }
    var pulsingPart by remember { mutableStateOf<ModelPart?>(null) }

    fun clearPartEmissive(part: ModelPart) {
        val override = partOverrides[configuratorPartKey(part)]
        if (override?.isDefault != false) {
            runCatching { part.reset() }
        } else if (!override.finish.usesCustomMaterial) {
            runCatching {
                val inst = part.copyMaterialInstance()
                if (inst.materialOrNull?.hasParameter("emissiveFactor") == true) inst.setEmissiveFactor(colorOf(0f, 0f, 0f))
            }
        }
    }

    fun cancelPulse(restorePart: Boolean) {
        val activePart = pulsingPart
        pulseJob?.cancel()
        pulseJob = null
        pulsingPart = null
        if (activePart != null && restorePart) {
            clearPartEmissive(activePart)
            renderInvalidator.requestRender()
        }
    }

    // Cancel any running pulse before rememberModelInstance disposes the model on exit.
    DisposableEffect(modelInstance) { onDispose { cancelPulse(restorePart = false) } }

    fun startPulse(part: ModelPart) {
        cancelPulse(restorePart = true)
        if (DemoSettings.qaMode || partOverrides[configuratorPartKey(part)]?.finish?.usesCustomMaterial == true) return
        val pulseTint = if (showroomDark) Color(0xFF7D9BFF) else Color(0xFF1346D1)
        val instance = runCatching { part.copyMaterialInstance() }.getOrNull() ?: return
        if (instance.materialOrNull?.hasParameter("emissiveFactor") != true) return
        pulsingPart = part
        pulseJob = scope.launch {
            try {
                pulseHighlight.snapTo(0.75f)
                pulseHighlight.animateTo(0f, animationSpec = tween(PART_PULSE_DURATION_MS)) {
                    if (!isActive || pulsingPart !== part) return@animateTo
                    instance.setEmissiveFactor(colorOf(pulseTint).toLinearSpace() * value)
                    renderInvalidator.requestRender()
                }
            } finally {
                if (pulsingPart === part) {
                    pulsingPart = null
                    clearPartEmissive(part)
                    renderInvalidator.requestRender()
                }
            }
        }
    }

    val worldExtents = remember(modelInstance) {
        val raw = modelInstance?.model?.restPoseBoundingBox?.toAabb()?.takeUnless { it.isEmpty }?.extents
            ?: return@remember Size(0.75f, 0.92f, 1.0f)
        val longest = maxOf(raw.x, raw.y, raw.z)
        val scale = if (longest > 0f) LightingStage.HERO_UNITS / longest else 1f
        Size(raw.x * scale, raw.y * scale, raw.z * scale)
    }
    val modelHalfExtent = remember(worldExtents) { Position(worldExtents.x * 0.5f, worldExtents.y * 0.5f, worldExtents.z * 0.5f) }
    val modelCenter = remember(modelHalfExtent) { Position(0f, modelHalfExtent.y, 0f) }
    val stageRadius = remember(modelHalfExtent) { length(modelHalfExtent).coerceAtLeast(0.5f) }

    val activeParts = watchNode?.parts.orEmpty()
    val selectedPart = remember(activeParts, selectedPartKey) {
        selectedPartKey?.let { key -> activeParts.firstOrNull { configuratorPartKey(it) == key } }
    }

    val qaStateId = DemoSettings.qaDemoState?.takeIf { qaStateOverridesAllowed() }
    val qaSeed = remember(qaStateId) { configuratorQaSeed(qaStateId) }
    LaunchedEffect(watchNode, qaSeed, showroomDark) {
        val node = watchNode ?: return@LaunchedEffect
        val seed = qaSeed ?: return@LaunchedEffect
        cancelPulse(restorePart = false)
        resetAllPartOverrides(node, partOverrides, ownedMaterials, materialLoader)
        for ((nodeName, override) in seed.overridesByNodeName) {
            node.parts.filter { it.name == nodeName }.forEach { part ->
                partOverrides[configuratorPartKey(part)] = override
                applyPartStyleOverride(part, override, showroomDark, materialLoader, ownedMaterials)
            }
        }
        selectedPartKey = seed.selectedNodeName?.let { name ->
            node.parts.firstOrNull { it.name == name }?.let(::configuratorPartKey)
        }
        renderInvalidator.requestRender()
    }

    fun selectPart(part: ModelPart, playHaptic: Boolean = true) {
        if (playHaptic) haptic.selection()
        selectedPartKey = configuratorPartKey(part)
        userPausedOrbit = true
        startPulse(part)
        renderInvalidator.requestRender()
    }

    fun inspectPart(name: String) {
        activeTab = ConfiguratorTrayTab.Parts
        watchNode?.parts?.firstOrNull { it.name == name }?.let { selectPart(it) }
    }

    val applyStyleToSelection: ((PartStyleOverride) -> PartStyleOverride) -> Unit = { transform ->
        val node = watchNode
        val part = selectedPart ?: node?.parts?.firstOrNull { it.name == "Bezel Frame" }
        if (node != null && part != null) {
            haptic.selection()
            cancelPulse(restorePart = true)
            if (selectedPartKey == null) selectedPartKey = configuratorPartKey(part)
            configuratorTargetParts(node.parts, part).forEach { target ->
                val targetKey = configuratorPartKey(target)
                val next = transform(partOverrides[targetKey] ?: PartStyleOverride())
                if (next.isDefault) partOverrides.remove(targetKey) else partOverrides[targetKey] = next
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
            cancelPulse(restorePart = false)
            resetAllPartOverrides(node, partOverrides, ownedMaterials, materialLoader)
            instance.applyMaterialVariant(index)
            selectedVariantIndex = index
            userPausedOrbit = true
            renderInvalidator.requestRender()
        }
    }

    val resetAll: () -> Unit = {
        cancelPulse(restorePart = false)
        watchNode?.let { resetAllPartOverrides(it, partOverrides, ownedMaterials, materialLoader) }
        if (modelInstance != null && defaultVariantIndex in variantNames.indices) {
            modelInstance.applyMaterialVariant(defaultVariantIndex)
            selectedVariantIndex = defaultVariantIndex
        }
        selectedPartKey = null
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
            cancelPulse(restorePart = true)
            configuratorTargetParts(node.parts, part).forEach { target ->
                partOverrides.remove(configuratorPartKey(target))
                applyPartStyleOverride(target, PartStyleOverride(), showroomDark, materialLoader, ownedMaterials)
            }
            renderInvalidator.requestRender()
        }
    }

    val activeOverride = selectedPartKey?.let { partOverrides[it] } ?: PartStyleOverride()
    val selectedPartDisplay = selectedPart?.let { part ->
        configuratorPartLabelRes(part.name)?.let { stringResource(it) }
            ?: part.name?.takeIf { it.isNotBlank() }
            ?: part.materialName
    }
    val activeRole = remember(selectedPart) {
        val name = selectedPart?.name
        ConfiguratorPartRole.entries.firstOrNull { name in it.nodeNames }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_product_configurator_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        loadingLabel = stringResource(R.string.product_configurator_loading),
        themedStage = true,
        actionsMenu = true,
        onReset = resetAll,
        dock = listOf(
            DockItem(
                icon = if (autoOrbit && !userPausedOrbit) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(
                    if (autoOrbit && !userPausedOrbit) R.string.product_configurator_pause_spin
                    else R.string.product_configurator_play_spin,
                ),
                onClick = {
                    autoOrbit = !(autoOrbit && !userPausedOrbit)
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
        bottomOverlay = {
            ConfiguratorBottomPanel(
                selectedPartLabel = selectedPartDisplay,
                selectedOverride = activeOverride,
                activeRole = activeRole,
                activeTab = activeTab,
                onSelectTab = { activeTab = it },
                variantNames = variantNames,
                selectedVariantIndex = selectedVariantIndex,
                onSelectEdition = selectEdition,
                activeLighting = activeLighting,
                onSelectLighting = { activeLighting = it; renderInvalidator.requestRender() },
                onSelectRole = { role ->
                    watchNode?.parts?.firstOrNull { it.name in role.nodeNames }?.let { selectPart(it) }
                },
                onSelectFinish = { finish -> applyStyleToSelection { it.copy(finish = finish) } },
                onSelectSwatch = { swatch ->
                    applyStyleToSelection { it.copy(swatchKey = swatch.key.takeUnless { k -> k == "original" }) }
                },
                canResetSelected = selectedPart != null && !activeOverride.isDefault,
                onResetSelected = resetSelectedPart,
                credit = credit,
            )
        },
    ) {
        val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
        BoxWithConstraints(Modifier.fillMaxSize().background(showroomPalette.horizon)) {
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

            SideEffect {
                val near = (orbitRadius * 0.05f).coerceIn(0.005f, 0.08f)
                if (cameraNode.near != near) cameraNode.near = near
                val look = ShowroomStage.Look(
                    palette = showroomPalette,
                    isDark = showroomDark,
                    neutral = showroomLit,
                    irradiance = ShowroomMath.upwardIrradiance(lightingPath),
                    baseIntensity = ShowroomMath.baseIntensity(lightingPath),
                    slider = 1f,
                    exposure = ShowroomMath.exposure(cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity),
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
            val stageOnFrame: (Long) -> Unit = remember(firstFrame, showroom, cameraNode, renderInvalidator) {
                { nanos ->
                    firstFrame.onFrame(nanos)
                    if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                }
            }
            // The watch answers the finger at once, even when its triangles are still being read.
            val gestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { _, node ->
                    if (node != null) {
                        haptic.selection()
                        userPausedOrbit = true
                    }
                },
            )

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
                onGestureListener = gestureListener,
                onTouchEvent = { event, _ ->
                    if (event.actionMasked == MotionEvent.ACTION_MOVE) userPausedOrbit = true
                    false
                },
            ) {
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
                    Node(position = Position(y = modelCenter.y), rotation = Rotation(y = LightingStage.HERO_YAW_DEGREES)) {
                        ModelNode(
                            modelInstance = modelInstance,
                            scaleToUnits = LightingStage.HERO_UNITS,
                            centerOrigin = Position(),
                            autoAnimate = false,
                            onPartTap = { hit ->
                                // Bezel Frame's bounding box covers the whole watch; ignore non-exact box hits.
                                if (!hit.isExact) return@ModelNode
                                selectPart(resolveTappedConfiguratorPart(hit.part, hit.part.node.parts), playHaptic = false)
                            },
                            apply = { if (watchNode !== this) watchNode = this },
                        ) {
                            Hotspot(
                                position = Position(2.13f, 0f, 0.99221f),
                                text = stringResource(R.string.product_configurator_crown_note),
                                number = 1,
                                part = "Button Metal",
                                onOpenChange = { open -> if (open) inspectPart("Button Metal") },
                            )
                            Hotspot(
                                position = Position(-0.72f, 1.65f, 1.13335f),
                                text = stringResource(R.string.product_configurator_bezel_note),
                                number = 2,
                                part = "Bezel Frame",
                                onOpenChange = { open -> if (open) inspectPart("Bezel Frame") },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfiguratorBottomPanel(
    selectedPartLabel: String?,
    selectedOverride: PartStyleOverride,
    activeRole: ConfiguratorPartRole?,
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
    val finishLabel = stringResource(selectedOverride.finish.labelRes)
    val colorLabel = selectedOverride.swatch?.let { stringResource(it.labelRes) }
    val summaryText = when {
        selectedPartLabel == null -> stringResource(R.string.product_configurator_tap_hint)
        colorLabel != null && selectedOverride.finish != ConfiguratorFinish.Original ->
            stringResource(R.string.product_configurator_part_summary_both, selectedPartLabel, finishLabel, colorLabel)
        colorLabel != null -> stringResource(R.string.product_configurator_part_summary_one, selectedPartLabel, colorLabel)
        selectedOverride.finish != ConfiguratorFinish.Original ->
            stringResource(R.string.product_configurator_part_summary_one, selectedPartLabel, finishLabel)
        else -> stringResource(R.string.product_configurator_part_selected, selectedPartLabel)
    }

    val side = isDemoSideLayout()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (side) 0.dp else SceneViewTokens.Space.md),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().testTag("configurator-panel"),
            shape = RoundedCornerShape(SceneViewTokens.Radius.xl),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            border = BorderStroke(SceneViewTokens.Glass.borderWidth, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
            Column(
                Modifier.padding(vertical = if (side) SceneViewTokens.Space.xs else SceneViewTokens.Space.sm),
                verticalArrangement = Arrangement.spacedBy(if (side) 0.dp else SceneViewTokens.Space.xs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Space.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                ) {
                    when {
                        selectedPartLabel == null -> Icon(Icons.Filled.TouchApp, null, Modifier.size(16.dp), MaterialTheme.colorScheme.primary)
                        else -> Box(Modifier.size(10.dp).clip(CircleShape).background(selectedOverride.swatch?.previewColor ?: MaterialTheme.colorScheme.primary))
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (side) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("configurator-selected-label"),
                    )
                    if (canResetSelected && activeTab == ConfiguratorTrayTab.Parts) {
                        TextButton(
                            onClick = onResetSelected,
                            contentPadding = PaddingValues(horizontal = SceneViewTokens.Space.sm),
                            modifier = Modifier.testTag("configurator-reset-part"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.product_configurator_reset_part),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                modifier = Modifier.padding(start = SceneViewTokens.Space.xs),
                            )
                        }
                    }
                }

                ConnectedChoiceRow(
                    options = ConfiguratorTrayTab.entries,
                    selected = activeTab,
                    onSelect = onSelectTab,
                    label = { stringResource(if (it == ConfiguratorTrayTab.Parts) R.string.product_configurator_tab_parts else R.string.product_configurator_tab_editions) },
                    optionTestTag = { "configurator-mode-${it.name.lowercase()}" },
                    modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                )

                when (activeTab) {
                    ConfiguratorTrayTab.Parts -> Column {
                        ScrollingChipRow(
                            Modifier.selectableGroup(),
                            spacing = SceneViewTokens.Space.xs,
                            verticalSpacing = 0.dp,
                            wrapInSideLayout = false,
                        ) {
                            ConfiguratorPartRole.entries.forEach { role ->
                                DemoChoiceChip(
                                    label = stringResource(role.labelRes),
                                    selected = activeRole == role,
                                    onClick = { onSelectRole(role) },
                                    modifier = Modifier.testTag("configurator-part-${role.name.lowercase()}"),
                                )
                            }
                        }
                        ScrollingChipRow(
                            Modifier.selectableGroup(),
                            spacing = SceneViewTokens.Space.xs,
                            verticalSpacing = 0.dp,
                            wrapInSideLayout = false,
                        ) {
                            ConfiguratorFinish.entries.forEach { finish ->
                                DemoChoiceChip(
                                    label = stringResource(finish.labelRes),
                                    selected = selectedOverride.finish == finish,
                                    onClick = { onSelectFinish(finish) },
                                    modifier = Modifier.testTag("configurator-finish-${finish.name.lowercase()}"),
                                )
                            }
                        }
                        ScrollingChipRow(
                            Modifier.selectableGroup(),
                            spacing = 0.dp,
                            verticalSpacing = 0.dp,
                            wrapInSideLayout = false,
                        ) {
                            val activeSwatchKey = selectedOverride.swatchKey ?: "original"
                            CONFIGURATOR_SWATCHES.forEach { swatch ->
                                ConfiguratorColorSwatchButton(swatch, activeSwatchKey == swatch.key) { onSelectSwatch(swatch) }
                            }
                        }
                    }

                    ConfiguratorTrayTab.Editions -> Column(verticalArrangement = Arrangement.spacedBy(if (side) 0.dp else SceneViewTokens.Space.xs)) {
                        if (variantNames.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.product_configurator_editions_heading),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                            )
                            ScrollingChipRow(
                                Modifier.selectableGroup(),
                                spacing = SceneViewTokens.Space.xs,
                                verticalSpacing = 0.dp,
                                wrapInSideLayout = false,
                            ) {
                                variantNames.forEachIndexed { index, name ->
                                    DemoChoiceChip(
                                        label = name,
                                        selected = selectedVariantIndex == index,
                                        onClick = { onSelectEdition(index) },
                                        modifier = Modifier.testTag("configurator-edition-$index"),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.product_configurator_lighting_heading),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                        )
                        ScrollingChipRow(
                            Modifier.selectableGroup(),
                            spacing = SceneViewTokens.Space.xs,
                            verticalSpacing = 0.dp,
                            wrapInSideLayout = false,
                        ) {
                            ConfiguratorLighting.entries.forEach { env ->
                                DemoChoiceChip(
                                    label = stringResource(env.labelRes),
                                    selected = activeLighting == env,
                                    onClick = { onSelectLighting(env) },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Space.md).testTag("configurator-credit"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                ) {
                    Text(
                        text = stringResource(R.string.product_configurator_credit_owner, credit.title, credit.author),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(credit.license, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ConfiguratorColorSwatchButton(swatch: ConfiguratorSwatch, selected: Boolean, onClick: () -> Unit) {
    val label = stringResource(swatch.labelRes)
    Box(
        modifier = Modifier
            .size(SceneViewTokens.Layout.touchTarget)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("configurator-swatch-${swatch.key}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(34.dp).then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            val fill = if (swatch.color == null) {
                Modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface)))
            } else Modifier.background(swatch.previewColor)
            Box(
                modifier = Modifier.size(26.dp).clip(CircleShape).then(fill).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (swatch.color == null || selected) {
                    val tint = when {
                        swatch.color == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        swatch.key == "titanium" || swatch.key == "gold" -> Color(0xFF1A1D24)
                        else -> Color.White
                    }
                    Icon(if (selected) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(13.dp), tint)
                }
            }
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
        runCatching { part.reset() }
        ownedMaterials.remove(configuratorPartKey(part))?.let { runCatching { materialLoader.destroyMaterialInstance(it) } }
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
    runCatching { part.reset() }
    ownedMaterials.remove(key)?.let { runCatching { materialLoader.destroyMaterialInstance(it) } }
    if (override.isDefault) return

    val finish = override.finish
    if (finish.usesCustomMaterial) {
        val instance = materialLoader.createColorInstance(
            color = configuratorEffectiveEnamelColor(override.swatch, isDark),
            metallic = finish.metallic ?: 0.04f,
            roughness = finish.roughness ?: 0.09f,
            reflectance = finish.reflectance,
        )
        part.setMaterialInstance(instance)
        ownedMaterials[key] = instance
        return
    }
    override.swatch?.color?.let { part.setColor(it, keepTexture = configuratorShouldKeepTexture(part.name)) }
    if (finish != ConfiguratorFinish.Original) {
        val copied = part.copyMaterialInstance()
        finish.metallic?.let { copied.setMetallicFactor(it) }
        finish.roughness?.let { copied.setRoughnessFactor(it) }
        finish.clearCoat?.let { cc ->
            if (copied.materialOrNull?.hasParameter("clearCoatFactor") == true) copied.setClearCoatFactor(cc)
        }
    }
}
