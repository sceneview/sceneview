package io.github.sceneview.demo.demos

import android.animation.ValueAnimator
import android.view.MotionEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.OrbitPose
import io.github.sceneview.demo.demos.internal.StudioCameraManipulator
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.ShowroomPalette
import io.github.sceneview.demo.theme.withAtelierMono
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.haptic.rememberHapticFeedback
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setRoughness
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.node.LightNode as LightNodeImpl
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.toAabb
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * **Contact Shadows** — tactile gallery showcase proving how procedural contact shadows anchor
 * real 3D models to a Floor, Table, or Wall without a shadow-casting light.
 *
 * Directional shadows are intentionally disabled so `ContactShadow` carries 100% of the grounding
 * cue. Left and right twins share identical coordinates and lighting; dragging the inline Lift bar
 * or tapping the stage lets the user physically levitate and drop them with haptic touchdown.
 */
@Composable
fun ContactShadowPreviewDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(
            title = stringResource(R.string.demo_contact_shadow_preview_title),
            onBack = onBack,
        )
        return
    }

    val demoState = remember { ContactShadowDemoState() }
    val compactHeight = isDemoCompactHeight()
    val isDark = showroomIsDark()
    val motionAllowed = LocalMotionEnabled.current
    val haptic = rememberHapticFeedback()

    var viewportAspect by remember(compactHeight) {
        mutableFloatStateOf(if (compactHeight) 1.35f else 0.45f)
    }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val cameraNode = rememberCameraNode(engine)

    // Calibrated depth bounds keep 1.2 mm shadow-layer separation crisp across GPUs.
    SideEffect {
        if (cameraNode.near != CAMERA_NEAR_METERS) cameraNode.near = CAMERA_NEAR_METERS
        if (cameraNode.far != CAMERA_FAR_METERS) cameraNode.far = CAMERA_FAR_METERS
    }

    val firstFrame = rememberFirstFrameState(engine)
    val groundedSubject = rememberModelInstance(modelLoader, DemoSubjects.contactShadows.assetPath)
    val unshadowedSubject = rememberModelInstance(modelLoader, DemoSubjects.contactShadows.assetPath)
    val clockGrounded = rememberModelInstance(modelLoader, CONTACT_CLOCK_ASSET)
    val clockUnshadowed = rememberModelInstance(modelLoader, CONTACT_CLOCK_ASSET)
    val modelsLoaded = groundedSubject != null &&
        unshadowedSubject != null &&
        clockGrounded != null &&
        clockUnshadowed != null
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = modelsLoaded)

    val envPath = DemoSubjects.contactShadows.environmentPath(isDark)
    val environment = rememberModelDemoEnvironment(
        environmentLoader,
        firstFrame,
        envPath,
        requestRender = renderInvalidator::requestRender,
    )

    val groundedBounds = remember(groundedSubject) {
        groundedSubject?.model?.restPoseBoundingBox?.toAabb()
    }
    val subjectGrounding = remember(groundedBounds) {
        val center = groundedBounds?.center ?: Position()
        val halfExtent = groundedBounds?.halfExtent ?: Size(DemoSubjects.contactShadows.realSizeMetres * 0.5f)
        contactShadowGrounding(center, halfExtent, DemoSubjects.contactShadows.realSizeMetres)
    }

    val clockBounds = remember(clockGrounded) {
        clockGrounded?.model?.restPoseBoundingBox?.toAabb()
    }
    val clockGrounding = remember(clockBounds) {
        val center = clockBounds?.center ?: Position()
        val halfExtent = clockBounds?.halfExtent ?: Size(CONTACT_CLOCK_SIZE_METERS * 0.5f)
        contactWallGrounding(center, halfExtent, CONTACT_CLOCK_SIZE_METERS)
    }

    val showroom = rememberShowroomStage(engine, view, materialLoader)
    ShowroomToneMapping(engine, view, neutral = true, requestRender = renderInvalidator::requestRender)
    val stagedEnvironment = remember(environment, showroom) {
        environment.copy(skybox = showroom.skybox)
    }

    val stageFloorTargetY = stageFloorHeightFor(demoState.surfaceMode)
    val animateModeTransition = motionAllowed && !DemoSettings.qaMode && ValueAnimator.areAnimatorsEnabled()
    val stageFloorY by animateFloatAsState(
        targetValue = stageFloorTargetY,
        animationSpec = if (animateModeTransition) tween(CAMERA_FLIGHT_MS) else snap(),
        label = "contact-shadow-floor-y",
    )

    val surfaceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            Color(0.90f, 0.87f, 0.82f),
            metallic = 0f,
            roughness = 0.84f,
            reflectance = 0.18f,
        )
    }
    val pedestalMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            Color(0.18f, 0.18f, 0.20f),
            metallic = 0.18f,
            roughness = 0.54f,
            reflectance = 0.36f,
        )
    }
    LaunchedEffect(surfaceMaterial, pedestalMaterial, demoState.surfaceMode, isDark) {
        val look = stageSurfaceColors(demoState.surfaceMode, isDark)
        surfaceMaterial.setColor(look.surfaceAlbedo)
        surfaceMaterial.setRoughness(look.surfaceRoughness)
        pedestalMaterial.setColor(look.pedestalAlbedo)
        renderInvalidator.requestRender()
    }

    // Directional shadow casting is off so ContactShadow alone communicates surface contact.
    val mainLight = rememberMainLightNode(engine) { isShadowCaster = false }
    SideEffect {
        val keyDirection = if (demoState.surfaceMode == ContactShadowSurfaceMode.Wall) {
            CONTACT_WALL_LIGHT_DIRECTION
        } else {
            CONTACT_KEY_LIGHT_DIRECTION
        }
        val keyIntensity = if (isDark) KEY_LIGHT_LUX_DARK else KEY_LIGHT_LUX_LIGHT
        var lightChanged = false
        if (mainLight.lightDirection != keyDirection) {
            mainLight.lightDirection = keyDirection
            lightChanged = true
        }
        if (mainLight.intensity != keyIntensity) {
            mainLight.intensity = keyIntensity
            lightChanged = true
        }
        mainLight.color = colorOf(1.0f, 0.985f, 0.96f)
        if (lightChanged) renderInvalidator.requestRender()

        val palette = contactShowroomPalette(isDark)
        val showroomLook = ShowroomStage.Look(
            palette = palette,
            isDark = isDark,
            neutral = true,
            irradiance = ShowroomMath.upwardIrradiance(envPath),
            baseIntensity = ShowroomMath.baseIntensity(envPath),
            slider = 1f,
            exposure = ShowroomMath.exposure(
                cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity,
            ),
            lights = false,
            staged = true,
            center = Position(),
            floorY = stageFloorY,
            radius = STAGE_RADIUS_METERS,
        )
        if (showroom.dress(showroomLook, cameraNode.worldPosition)) {
            renderInvalidator.requestRender()
        }
    }

    val flightMillis = if (motionAllowed && !DemoSettings.qaMode && ValueAnimator.areAnimatorsEnabled()) {
        CAMERA_FLIGHT_MS
    } else {
        0
    }
    val initialPose = remember {
        contactShadowHomePose(demoState.surfaceMode, strip = compactHeight, viewportAspect = viewportAspect)
    }
    val modeRef = rememberUpdatedState(demoState.surfaceMode)
    val compactRef = rememberUpdatedState(compactHeight)
    val aspectRef = rememberUpdatedState(viewportAspect)
    val flightRef = rememberUpdatedState(flightMillis)

    lateinit var cameraRig: StudioCameraManipulator
    val triggerRecenter = {
        contactShadowRecenter(
            rig = cameraRig,
            mode = modeRef.value,
            strip = compactRef.value,
            viewportAspect = aspectRef.value,
            durationMillis = flightRef.value,
            requestRender = renderInvalidator::requestRender,
        )
    }
    cameraRig = remember {
        StudioCameraManipulator(
            initialPose = initialPose,
            fitDistance = { HOME_FIT_DISTANCE_METERS },
            inertiaEnabled = { true },
            requestRender = renderInvalidator::requestRender,
            onHomeRequested = { triggerRecenter() },
        )
    }

    LaunchedEffect(demoState.surfaceMode, demoState.cameraHomeGeneration, compactHeight, viewportAspect) {
        contactShadowRecenter(
            rig = cameraRig,
            mode = demoState.surfaceMode,
            strip = compactHeight,
            viewportAspect = viewportAspect,
            durationMillis = flightMillis,
            requestRender = renderInvalidator::requestRender,
        )
    }

    // One-shot tactile opening drop for live users (skipped in QA / reduced-motion mode so
    // automated screenshots land deterministically at 0 cm with the full contact crease).
    var openingDropHeightMeters by remember { mutableFloatStateOf(0f) }
    var openingDropPlayed by remember { mutableStateOf(false) }
    LaunchedEffect(modelsLoaded, motionAllowed, DemoSettings.qaMode) {
        if (openingDropPlayed || !modelsLoaded || !motionAllowed || DemoSettings.qaMode ||
            !ValueAnimator.areAnimatorsEnabled()
        ) {
            openingDropHeightMeters = 0f
            return@LaunchedEffect
        }
        openingDropPlayed = true
        var startNanos = -1L
        var landedOnce = false
        while (true) {
            var done = false
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                if (!landedOnce && elapsedSec >= CONTACT_DROP_FIRST_LANDING_SECONDS) {
                    landedOnce = true
                    haptic.medium()
                }
                val next = contactOpeningDropHeight(elapsedSec)
                if (next != openingDropHeightMeters) {
                    openingDropHeightMeters = next
                    renderInvalidator.requestRender()
                }
                if (elapsedSec >= CONTACT_DROP_TOTAL_SECONDS) done = true
            }
            if (done) break
        }
        openingDropHeightMeters = 0f
        renderInvalidator.requestRender()
    }

    // One-shot weighted gravity hop triggered by tapping the stage.
    var hopTriggerCount by remember { mutableIntStateOf(0) }
    var hopHeightMeters by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(hopTriggerCount, motionAllowed, DemoSettings.qaMode) {
        if (hopTriggerCount == 0 || !motionAllowed || DemoSettings.qaMode) {
            hopHeightMeters = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        var landedOnce = false
        while (true) {
            var done = false
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                if (!landedOnce && elapsedSec >= CONTACT_HOP_FIRST_LANDING_SECONDS) {
                    landedOnce = true
                    haptic.medium()
                }
                val next = contactGravityHopHeight(elapsedSec)
                if (next != hopHeightMeters) {
                    hopHeightMeters = next
                    renderInvalidator.requestRender()
                }
                if (elapsedSec >= CONTACT_HOP_TOTAL_SECONDS) done = true
            }
            if (done) break
        }
        hopHeightMeters = 0f
        renderInvalidator.requestRender()
    }

    // Continuous dwell-lift-drop loop when Bounce is toggled on in the dock.
    val animateBounce = demoState.motionEnabled &&
        motionAllowed &&
        !DemoSettings.qaMode &&
        demoState.manualHeightMeters <= MANUAL_GAP_EPSILON &&
        hopHeightMeters <= MANUAL_GAP_EPSILON &&
        openingDropHeightMeters <= MANUAL_GAP_EPSILON
    var bounceHeightMeters by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animateBounce) {
        if (!animateBounce) {
            bounceHeightMeters = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val next = contactStudioLift(frameNanos - startNanos)
                if (next != bounceHeightMeters) {
                    bounceHeightMeters = next
                    renderInvalidator.requestRender()
                }
            }
        }
    }

    val effectiveGapMeters = when {
        demoState.manualHeightMeters > MANUAL_GAP_EPSILON -> demoState.manualHeightMeters
        hopHeightMeters > MANUAL_GAP_EPSILON -> hopHeightMeters
        openingDropHeightMeters > MANUAL_GAP_EPSILON -> openingDropHeightMeters
        else -> bounceHeightMeters
    }

    val sceneOnFrame: (Long) -> Unit = remember(firstFrame, showroom, cameraNode, renderInvalidator) {
        { nanos ->
            firstFrame.onFrame(nanos)
            if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
        }
    }

    var wasElevatedBySlider by remember { mutableStateOf(false) }
    val bounceActive = demoState.motionEnabled && demoState.manualHeightMeters <= MANUAL_GAP_EPSILON

    DemoScaffold(
        title = stringResource(R.string.demo_contact_shadow_preview_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        onReset = {
            hopTriggerCount = 0
            hopHeightMeters = 0f
            openingDropHeightMeters = 0f
            demoState.reset()
        },
        dock = listOf(
            DockItem(
                icon = Icons.Outlined.Layers,
                label = stringResource(R.string.contact_shadow_dock_shadows),
                onClick = {
                    haptic.selection()
                    demoState.shadowsEnabled = !demoState.shadowsEnabled
                },
                selected = demoState.shadowsEnabled,
            ),
            DockItem(
                icon = if (bounceActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(R.string.contact_shadow_dock_bounce),
                onClick = {
                    haptic.selection()
                    if (bounceActive) {
                        demoState.motionEnabled = false
                    } else {
                        demoState.manualHeightMeters = 0f
                        hopHeightMeters = 0f
                        demoState.motionEnabled = true
                    }
                },
                selected = bounceActive,
            ),
            recenterDockItem(demoState::recenter),
        ),
        bottomOverlay = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SceneViewTokens.Space.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                LiftScrubberBar(
                    gapMeters = effectiveGapMeters,
                    onGapChange = { rawGap ->
                        val snapped = if (rawGap < TOUCHDOWN_SNAP_METERS) 0f else rawGap
                        if (snapped == 0f && wasElevatedBySlider) {
                            haptic.medium()
                            wasElevatedBySlider = false
                        } else if (snapped > 0f) {
                            wasElevatedBySlider = true
                        }
                        demoState.motionEnabled = false
                        hopHeightMeters = 0f
                        demoState.manualHeightMeters = snapped
                    },
                )
                ConnectedChoiceRow(
                    options = ContactShadowSurfaceMode.entries,
                    selected = demoState.surfaceMode,
                    onSelect = { nextMode ->
                        if (nextMode != demoState.surfaceMode) {
                            haptic.selection()
                            demoState.surfaceMode = nextMode
                        }
                    },
                    label = { stringResource(it.labelRes) },
                )
            }
        },
        controls = {
            SwitchRow(
                label = stringResource(R.string.contact_shadow_toggle),
                checked = demoState.shadowsEnabled,
                onCheckedChange = { demoState.shadowsEnabled = it },
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            SwitchRow(
                label = stringResource(R.string.contact_shadow_motion_toggle),
                checked = bounceActive,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        demoState.manualHeightMeters = 0f
                        hopHeightMeters = 0f
                    }
                    demoState.motionEnabled = enabled
                },
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            LabeledSlider(
                label = stringResource(R.string.contact_shadow_intensity_label),
                value = demoState.intensity,
                onValueChange = { demoState.intensity = it },
                valueRange = CONTACT_MIN_INTENSITY..CONTACT_MAX_INTENSITY,
                enabled = demoState.shadowsEnabled,
                valueText = "${(demoState.intensity * 100f).roundToInt()}%",
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            LabeledSlider(
                label = stringResource(R.string.contact_shadow_height_label),
                value = effectiveGapMeters,
                onValueChange = { gap ->
                    demoState.motionEnabled = false
                    hopHeightMeters = 0f
                    demoState.manualHeightMeters = gap
                },
                valueRange = 0f..CONTACT_MAX_MANUAL_GAP_METERS,
                valueText = formatMeasureLength(effectiveGapMeters, LocalLocale.current.platformLocale),
            )
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val nextAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 0.45f
            if (abs(nextAspect - viewportAspect) > 0.01f) {
                SideEffect { viewportAspect = nextAspect }
            }
            // No contentPadding on SceneView: post-projection scaling clips ViewerBackdrop's skybox
            // at the top title inset. We frame via target.y and live viewportAspect instead.
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                view = view,
                cameraNode = cameraNode,
                mainLightNode = mainLight,
                fillLightNode = null,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = stagedEnvironment,
                renderInvalidator = renderInvalidator,
                autoCenterContent = false,
                cameraManipulator = cameraRig,
                onFrame = sceneOnFrame,
                onTouchEvent = { event, _ ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        cameraRig.stopInertia()
                    }
                    false
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { _, _ ->
                        // Tap anywhere on the stage to launch a weighted gravity hop & drop.
                        haptic.selection()
                        demoState.motionEnabled = false
                        demoState.manualHeightMeters = 0f
                        wasElevatedBySlider = false
                        hopTriggerCount++
                    },
                    onDoubleTap = { _, _ ->
                        val home = contactShadowHomePose(
                            demoState.surfaceMode,
                            strip = compactHeight,
                            viewportAspect = viewportAspect,
                        )
                        cameraRig.doubleTap(home, hit = null, durationMillis = flightMillis)
                    },
                ),
            ) {
                StudioBackdropNodes(
                    mode = demoState.surfaceMode,
                    stageFloorY = stageFloorY,
                    showroomFloorMaterial = showroom.floorMaterial,
                    surfaceMaterial = surfaceMaterial,
                    pedestalMaterial = pedestalMaterial,
                )

                // Wall mode adds a grazing overhead gallery spot; Floor/Table use ShowroomStage's
                // physically modeled inverse-cube light pool directly on `showroom.floorMaterial`.
                if (demoState.surfaceMode == ContactShadowSurfaceMode.Wall) {
                    key(isDark) {
                        WallGallerySpotNode(isDark = isDark)
                    }
                }

                when (demoState.surfaceMode) {
                    ContactShadowSurfaceMode.Floor,
                    ContactShadowSurfaceMode.Table -> {
                        VesselComparisonPair(
                            mode = demoState.surfaceMode,
                            isDark = isDark,
                            groundedInstance = groundedSubject,
                            unshadowedInstance = unshadowedSubject,
                            grounding = subjectGrounding,
                            gapMeters = effectiveGapMeters,
                            shadowsEnabled = demoState.shadowsEnabled,
                            shadowIntensity = demoState.intensity,
                        )
                    }

                    ContactShadowSurfaceMode.Wall -> {
                        WallComparisonPair(
                            groundedInstance = clockGrounded,
                            unshadowedInstance = clockUnshadowed,
                            grounding = clockGrounding,
                            gapMeters = effectiveGapMeters,
                            shadowsEnabled = demoState.shadowsEnabled,
                            shadowIntensity = demoState.intensity,
                        )
                    }
                }
            }

            // Compose AFTER SceneView inside BoxWithConstraints so this runs after SceneView's
            // own `LaunchedEffect(view, renderQuality)` and keeps SSAO strictly off. That leaves
            // the unshadowed right twin with zero implicit floor crease.
            LaunchedEffect(view, isDark) {
                view.ambientOcclusionOptions = view.ambientOcclusionOptions.also {
                    it.enabled = false
                }
                view.bloomOptions = view.bloomOptions.also {
                    it.enabled = isDark
                    it.strength = ShowroomMath.BLOOM_STRENGTH
                }
                view.vignetteOptions = view.vignetteOptions.also {
                    val grey = ShowroomMath.vignetteGrey(isDark)
                    it.enabled = true
                    it.midPoint = ShowroomMath.vignetteMidPoint(isDark)
                    it.roundness = ShowroomMath.VIGNETTE_ROUNDNESS
                    it.feather = ShowroomMath.VIGNETTE_FEATHER
                    it.color = floatArrayOf(grey, grey, grey, 1f)
                }
                renderInvalidator.requestRender()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiftScrubberBar(
    gapMeters: Float,
    onGapChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalStageChrome.current
    val locale = LocalLocale.current.platformLocale
    val sliderColors = SliderDefaults.colors(
        thumbColor = chrome.accent,
        activeTrackColor = chrome.accent,
        inactiveTrackColor = chrome.onGlass.copy(alpha = 0.22f),
    )
    val clampedGap = gapMeters.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    val sliderState = remember {
        SliderState(clampedGap, 0, 0f..CONTACT_MAX_MANUAL_GAP_METERS)
    }
    if (abs(sliderState.value - clampedGap) > 1e-4f) {
        sliderState.value = clampedGap
    }
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SceneViewTokens.Space.lg, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Height,
                    contentDescription = null,
                    tint = chrome.onGlass,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.contact_shadow_lift_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = chrome.onGlass,
                )
            }
            Slider(
                state = sliderState,
                onValueChange = { next ->
                    sliderState.value = next
                    onGapChange(next)
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                colors = sliderColors,
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        colors = sliderColors,
                        drawStopIndicator = {},
                    )
                },
            )
            Text(
                text = formatMeasureLength(gapMeters, locale),
                style = MaterialTheme.typography.labelMedium.withAtelierMono(),
                color = chrome.onGlass.copy(alpha = 0.88f),
                modifier = Modifier.widthIn(min = 40.dp),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun SceneScope.StudioBackdropNodes(
    mode: ContactShadowSurfaceMode,
    stageFloorY: Float,
    showroomFloorMaterial: MaterialInstance,
    surfaceMaterial: MaterialInstance,
    pedestalMaterial: MaterialInstance,
) {
    // Seamless infinite ShowroomStage cyclorama floor with physically modeled inverse-cube light
    // pool dissolving into the matched horizon fog and skybox — zero seam, zero grid clutter.
    val floorSide = ShowroomMath.FLOOR_SIZE_RADII * STAGE_RADIUS_METERS
    PlaneNode(
        size = Size(1f, 0f, 1f),
        materialInstance = showroomFloorMaterial,
        position = Position(0f, stageFloorY - ShowroomMath.FLOOR_DROP_RADII * STAGE_RADIUS_METERS, 0f),
        scale = Scale(floorSide, STAGE_RADIUS_METERS, floorSide),
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
            isTouchable = false
            setCulling(false)
        },
    )

    when (mode) {
        ContactShadowSurfaceMode.Floor -> Unit

        ContactShadowSurfaceMode.Table -> {
            // Wide gallery travertine tabletop spanning smoothly past frame edges over recessed apron.
            CubeNode(
                size = Size(1.80f, 0.044f, 0.54f),
                center = Position(0f, -0.022f, 0f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(1.74f, 0.016f, 0.48f),
                center = Position(0f, -0.052f, 0f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(0.68f, 0.20f, 0.28f),
                center = Position(0f, -0.16f, 0f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            ContactShadow(
                size = Size(1.05f, 0f, 0.62f),
                context = ContactShadowContext.Floor,
                intensity = 0.68f,
                footprint = ContactShadowFootprint(
                    halfU = 0.34f,
                    halfV = 0.14f,
                    fade = 0.12f,
                    cornerRadius = 0.02f,
                ),
                position = Position(0f, stageFloorY + CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS, 0f),
            )
        }

        ContactShadowSurfaceMode.Wall -> {
            // Full-frame matte gallery plaster wall with architectural shadow-gap skirting below.
            CubeNode(
                size = Size(4.20f, 2.80f, 0.06f),
                center = Position(0f, 0.65f, -0.03f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(4.20f, 0.06f, 0.09f),
                center = Position(0f, -0.45f, -0.015f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
        }
    }
}

@Composable
private fun SceneScope.WallGallerySpotNode(isDark: Boolean) {
    val candela = if (isDark) 145_000f else 68_000f
    LightNode(
        type = LightManager.Type.SPOT,
        intensity = null,
        direction = Direction(0f, -0.90f, -0.43f),
        position = Position(0f, 1.55f, 0.65f),
        color = colorOf(1.0f, 0.985f, 0.96f),
        apply = {
            spotLightCone(0.30f, 0.72f)
            falloff(SPOT_FALLOFF_METERS)
            castShadows(false)
            intensityCandela(candela)
        },
        nodeApply = {
            setIntensityCandela(candela)
        },
    )
}

@Composable
private fun SceneScope.VesselComparisonPair(
    mode: ContactShadowSurfaceMode,
    isDark: Boolean,
    groundedInstance: ModelInstance?,
    unshadowedInstance: ModelInstance?,
    grounding: ContactShadowGrounding,
    gapMeters: Float,
    shadowsEnabled: Boolean,
    shadowIntensity: Float,
) {
    val isTable = mode == ContactShadowSurfaceMode.Table
    val subjectY = CONTACT_SURFACE_REST_CLEARANCE_METERS + gapMeters

    if (shadowsEnabled) {
        val spread = DemoMath.groundingSpread(gapMeters)
        val (dx, dz) = DemoMath.groundingShadowOffset(
            height = gapMeters,
            lightDirX = CONTACT_KEY_LIGHT_DIRECTION.x,
            lightDirY = CONTACT_KEY_LIGHT_DIRECTION.y,
            lightDirZ = CONTACT_KEY_LIGHT_DIRECTION.z,
        )

        // Layer 1: Zero-plateau radial ambient penumbra. Keeping halfU = halfV = 1 mm turns
        // `contact_shadow.mat`'s rounded-rect SDF into a single monotonic bell curve from centre
        // to edge — completely eliminating concentric Mach bands while delivering a lush, bold
        // dark shadow pool that extends visibly past the vessel's overhanging belly.
        val outerBase = when {
            isTable -> 0.82f
            isDark -> 0.92f
            else -> 0.90f
        }
        val outerIntensity = (shadowIntensity *
            DemoMath.groundingIntensityFactor(gapMeters) *
            outerBase).coerceIn(0f, 1f)
        ContactShadow(
            size = Size(0.70f * spread, 0f, 0.70f * spread),
            context = mode.shadowContext,
            intensity = outerIntensity,
            footprint = ContactShadowFootprint(
                halfU = 0.001f,
                halfV = 0.001f,
                fade = 0.258f * spread,
                cornerRadius = 0.001f,
            ),
            position = Position(
                x = -CONTACT_PAIR_HALF_X_METERS + dx,
                y = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                z = CONTACT_SUBJECT_Z_METERS + dz,
            ),
        )

        // Layer 2: Ink-dark contact crevice directly under the solid 0.072 m porcelain foot. Its
        // 0.054 m inner plateau stays completely hidden inside the foot ring so only the silky
        // outer decay emerges around the rim.
        val coreIntensity = (shadowIntensity *
            contactCoreFactor(gapMeters) *
            1.0f).coerceIn(0f, 1f)
        if (coreIntensity > 0.01f) {
            val coreRadius = 0.054f
            ContactShadow(
                size = Size(0.38f, 0f, 0.38f),
                context = mode.shadowContext,
                intensity = coreIntensity,
                footprint = ContactShadowFootprint(
                    halfU = coreRadius,
                    halfV = coreRadius,
                    fade = if (isTable) 0.070f else 0.082f,
                    cornerRadius = coreRadius,
                ),
                position = Position(
                    x = -CONTACT_PAIR_HALF_X_METERS,
                    y = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS,
                    z = CONTACT_SUBJECT_Z_METERS,
                ),
            )
        }
    }

    if (groundedInstance != null) {
        Node(
            position = Position(-CONTACT_PAIR_HALF_X_METERS, subjectY, CONTACT_SUBJECT_Z_METERS),
            rotation = Rotation(y = CONTACT_PAIR_YAW_DEGREES),
        ) {
            ModelNode(
                modelInstance = groundedInstance,
                autoAnimate = false,
                position = grounding.offset,
                scale = Scale(grounding.scale),
            )
        }
    }
    if (unshadowedInstance != null) {
        Node(
            position = Position(CONTACT_PAIR_HALF_X_METERS, subjectY, CONTACT_SUBJECT_Z_METERS),
            rotation = Rotation(y = CONTACT_PAIR_YAW_DEGREES),
        ) {
            ModelNode(
                modelInstance = unshadowedInstance,
                autoAnimate = false,
                position = grounding.offset,
                scale = Scale(grounding.scale),
            )
        }
    }
}

@Composable
private fun SceneScope.WallComparisonPair(
    groundedInstance: ModelInstance?,
    unshadowedInstance: ModelInstance?,
    grounding: ContactShadowGrounding,
    gapMeters: Float,
    shadowsEnabled: Boolean,
    shadowIntensity: Float,
) {
    val wallGap = gapMeters * 0.65f
    val clockZ = CONTACT_SURFACE_REST_CLEARANCE_METERS + wallGap

    if (shadowsEnabled) {
        val spread = DemoMath.groundingSpread(wallGap)
        val dx = wallGap * 0.16f
        val dy = -(0.028f * spread + wallGap * 0.45f)

        val outerIntensity = (shadowIntensity * DemoMath.groundingIntensityFactor(wallGap) * 0.48f)
            .coerceIn(0f, 1f)
        val outerR = 0.155f * spread
        ContactShadow(
            size = Size(0.62f * spread, 0.62f * spread, 0f),
            context = ContactShadowContext.Wall,
            normal = Direction(z = 1f),
            intensity = outerIntensity,
            footprint = ContactShadowFootprint(
                halfU = outerR,
                halfV = outerR,
                fade = 0.125f * spread,
                cornerRadius = outerR,
            ),
            position = Position(
                x = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx,
                y = CONTACT_CLOCK_Y_METERS + dy,
                z = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
            ),
        )

        val coreIntensity = (shadowIntensity * contactCoreFactor(wallGap) * 0.90f).coerceIn(0f, 1f)
        if (coreIntensity > 0.01f) {
            val coreR = 0.158f
            ContactShadow(
                size = Size(0.42f, 0.42f, 0f),
                context = ContactShadowContext.Wall,
                normal = Direction(z = 1f),
                intensity = coreIntensity,
                footprint = ContactShadowFootprint(
                    halfU = coreR,
                    halfV = coreR,
                    fade = 0.032f,
                    cornerRadius = coreR,
                ),
                position = Position(
                    x = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx * 0.3f,
                    y = CONTACT_CLOCK_Y_METERS - 0.012f,
                    z = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS,
                ),
            )
        }
    }

    if (groundedInstance != null) {
        Node(position = Position(-CONTACT_CLOCK_PAIR_HALF_X_METERS, CONTACT_CLOCK_Y_METERS, clockZ)) {
            ModelNode(
                modelInstance = groundedInstance,
                autoAnimate = false,
                position = grounding.offset,
                scale = Scale(grounding.scale),
            )
        }
    }
    if (unshadowedInstance != null) {
        Node(position = Position(CONTACT_CLOCK_PAIR_HALF_X_METERS, CONTACT_CLOCK_Y_METERS, clockZ)) {
            ModelNode(
                modelInstance = unshadowedInstance,
                autoAnimate = false,
                position = grounding.offset,
                scale = Scale(grounding.scale),
            )
        }
    }
}

private fun contactShowroomPalette(isDark: Boolean): ShowroomPalette =
    if (isDark) {
        // Deep obsidian studio with a luminous charcoal spotlight pool under the vessels so the
        // ink-black contact shadow pops with high contrast while the perimeter stays richly dark.
        ShowroomPalette(
            top = Color(0xFF090C11),
            horizon = Color(0xFF171D26),
            floor = Color(0xFF1F2631),
            pool = Color(0xFF5A667A),
        )
    } else {
        // High-key gallery studio cyclorama: pure white pool under the vessels fading into a cool
        // neutral horizon so the deep velvet contact shadow is the boldest graphic anchor on screen.
        ShowroomPalette(
            top = Color(0xFFCFD5DE),
            horizon = Color(0xFFE9ECF1),
            floor = Color(0xFFF3F5F8),
            pool = Color(0xFFFFFFFF),
        )
    }

private data class StageSurfaceColors(
    val surfaceAlbedo: Color,
    val surfaceRoughness: Float,
    val pedestalAlbedo: Color,
)

private fun stageSurfaceColors(mode: ContactShadowSurfaceMode, isDark: Boolean): StageSurfaceColors =
    if (isDark) {
        StageSurfaceColors(
            surfaceAlbedo = when (mode) {
                ContactShadowSurfaceMode.Table -> Color(0.24f, 0.23f, 0.22f)
                else -> Color(0.22f, 0.24f, 0.27f)
            },
            surfaceRoughness = if (mode == ContactShadowSurfaceMode.Table) 0.84f else 0.92f,
            pedestalAlbedo = Color(0.06f, 0.07f, 0.09f),
        )
    } else {
        StageSurfaceColors(
            surfaceAlbedo = when (mode) {
                ContactShadowSurfaceMode.Table -> Color(0.92f, 0.89f, 0.84f)
                else -> Color(0.95f, 0.945f, 0.93f)
            },
            surfaceRoughness = if (mode == ContactShadowSurfaceMode.Table) 0.82f else 0.92f,
            pedestalAlbedo = Color(0.20f, 0.19f, 0.18f),
        )
    }

private fun stageFloorHeightFor(mode: ContactShadowSurfaceMode): Float = when (mode) {
    ContactShadowSurfaceMode.Floor -> 0f
    ContactShadowSurfaceMode.Table -> -0.26f
    ContactShadowSurfaceMode.Wall -> -0.48f
}

internal fun contactShadowRecenter(
    rig: StudioCameraManipulator,
    mode: ContactShadowSurfaceMode,
    strip: Boolean,
    viewportAspect: Float = if (strip) 1.35f else 0.45f,
    durationMillis: Int,
    requestRender: () -> Unit,
) {
    rig.flyTo(
        contactShadowHomePose(mode, strip = strip, viewportAspect = viewportAspect),
        durationMillis = durationMillis,
    )
    requestRender()
}

/** Held state for [ContactShadowPreviewDemo] so tests can verify reset without UI instrumentation. */
internal class ContactShadowDemoState {
    var surfaceMode: ContactShadowSurfaceMode by mutableStateOf(ContactShadowSurfaceMode.Floor)
    var shadowsEnabled: Boolean by mutableStateOf(true)
    var motionEnabled: Boolean by mutableStateOf(false)
    var intensity: Float by mutableFloatStateOf(CONTACT_DEFAULT_INTENSITY)
    var manualHeightMeters: Float by mutableFloatStateOf(0f)
    var cameraHomeGeneration: Int by mutableIntStateOf(0)
        private set

    fun recenter() {
        cameraHomeGeneration++
    }

    fun reset() {
        surfaceMode = ContactShadowSurfaceMode.Floor
        shadowsEnabled = true
        motionEnabled = false
        intensity = CONTACT_DEFAULT_INTENSITY
        manualHeightMeters = 0f
        recenter()
    }
}

internal fun contactShadowHomeShot(strip: Boolean): OrbitPose =
    contactShadowHomePose(ContactShadowSurfaceMode.Floor, strip = strip)

private val stagePropFlags: io.github.sceneview.node.CubeNode.() -> Unit = {
    isShadowCaster = false
    isShadowReceiver = false
    isTouchable = false
}

// Compact stage radius concentrates `showroom_floor.mat`'s inverse-cube spotlight pool right
// beneath both vessels (`poolRadius = 1.5 * radius = 1.12 m`) before falling smoothly to the rim.
private const val STAGE_RADIUS_METERS: Float = 0.75f
private const val HOME_FIT_DISTANCE_METERS: Float = 1.75f
private const val CAMERA_NEAR_METERS: Float = 0.08f
private const val CAMERA_FAR_METERS: Float = 60f
private const val CAMERA_FLIGHT_MS: Int = 380
private const val KEY_LIGHT_LUX_LIGHT: Float = 16_000f
private const val KEY_LIGHT_LUX_DARK: Float = 8_000f
private const val SPOT_FALLOFF_METERS: Float = 5.0f
private const val MANUAL_GAP_EPSILON: Float = 0.0001f
private const val TOUCHDOWN_SNAP_METERS: Float = 0.004f
