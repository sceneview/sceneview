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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.DemoSubjects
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

/**
 * **Contact Shadows** — tactile gallery showcase proving how procedural contact shadows anchor
 * real 3D models to a Floor, Table, or Wall without a shadow-casting light.
 *
 * Directional shadows and Filament SSAO are deliberately disabled so `ContactShadow` carries 100%
 * of the grounding contrast. Dragging the inline Lift bar or tapping the stage lifts and drops
 * both twins together so the shadow's spread, drift, and touchdown lock can be felt directly.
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

    val qaPreset = if (qaStateOverridesAllowed()) {
        contactShadowQaPreset(DemoSettings.qaDemoState)
    } else {
        null
    }
    val demoState = remember { ContactShadowDemoState() }
    val compactHeight = isDemoCompactHeight()
    val isDark = showroomIsDark()
    val motionAllowed = LocalMotionEnabled.current
    val haptic = rememberHapticFeedback()

    // Apply debug `qa_state` pins deterministically (no-op on release builds or normal launches).
    LaunchedEffect(qaPreset) {
        if (qaPreset != null) {
            demoState.surfaceMode = qaPreset.surfaceMode
            demoState.manualHeightMeters = qaPreset.liftMeters
            demoState.motionEnabled = false
            demoState.shadowsEnabled = true
        }
    }

    var viewportAspect by remember(compactHeight) {
        mutableFloatStateOf(if (compactHeight) 2.22f else 0.45f)
    }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val cameraNode = rememberCameraNode(engine)

    // Calibrated depth bounds keep 1.4 mm shadow-layer separation crisp across GPUs.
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

    ContactShadowCameraSyncEffect(
        rig = cameraRig,
        mode = demoState.surfaceMode,
        cameraHomeGeneration = demoState.cameraHomeGeneration,
        strip = compactHeight,
        viewportAspect = viewportAspect,
        durationMillis = flightMillis,
        requestRender = renderInvalidator::requestRender,
    )

    // Motion state lives inside a dedicated holder so frame-by-frame elevation updates only
    // recompose the Lift readout and the comparison pair, never the outer DemoScaffold.
    val shouldPlayOpeningDrop = qaPreset == null &&
        motionAllowed &&
        !DemoSettings.qaMode &&
        ValueAnimator.areAnimatorsEnabled()
    val motionState = remember {
        ContactShadowMotionState(
            initialOpeningDrop = if (shouldPlayOpeningDrop) CONTACT_OPENING_DROP_METERS else 0f,
        )
    }

    // Wait for `firstFrame.sceneReady` so the opening drop plays in view rather than behind the
    // loading cover, starting cleanly from 12 cm with no 0 cm flash beforehand.
    val sceneReady = firstFrame.sceneReady.value
    LaunchedEffect(sceneReady, shouldPlayOpeningDrop) {
        if (motionState.openingDropPlayed || !shouldPlayOpeningDrop) {
            if (!shouldPlayOpeningDrop) motionState.openingDropHeightMeters = 0f
            return@LaunchedEffect
        }
        if (!sceneReady) return@LaunchedEffect
        motionState.openingDropPlayed = true
        var startNanos = -1L
        var landedOnce = false
        while (true) {
            var done = false
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                if (!landedOnce && elapsedSec >= CONTACT_DROP_FIRST_LANDING_SECONDS) {
                    landedOnce = true
                    if (demoState.manualHeightMeters <= MANUAL_GAP_EPSILON) haptic.medium()
                }
                val next = contactOpeningDropHeight(elapsedSec)
                if (next != motionState.openingDropHeightMeters) {
                    motionState.openingDropHeightMeters = next
                    renderInvalidator.requestRender()
                }
                if (elapsedSec >= CONTACT_DROP_TOTAL_SECONDS) done = true
            }
            if (done) break
        }
        motionState.openingDropHeightMeters = 0f
        renderInvalidator.requestRender()
    }

    // One-shot weighted gravity hop triggered by tapping the stage. Re-tapping mid-air launches
    // smoothly from the current elevation rather than snapping back to 0 first.
    LaunchedEffect(motionState.hopTriggerCount, motionAllowed, DemoSettings.qaMode) {
        if (motionState.hopTriggerCount == 0 || !motionAllowed || DemoSettings.qaMode) {
            motionState.hopHeightMeters = 0f
            return@LaunchedEffect
        }
        val launchHeight = motionState.hopStartHeightMeters
        val firstLandingSec = contactHopFirstLandingSeconds(launchHeight)
        val totalSec = contactHopTotalSeconds(launchHeight)
        var startNanos = -1L
        var landedOnce = false
        while (true) {
            var done = false
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                if (!landedOnce && elapsedSec >= firstLandingSec) {
                    landedOnce = true
                    haptic.medium()
                }
                val next = contactGravityHopHeight(elapsedSec, startHeightMeters = launchHeight)
                if (next != motionState.hopHeightMeters) {
                    motionState.hopHeightMeters = next
                    renderInvalidator.requestRender()
                }
                if (elapsedSec >= totalSec) done = true
            }
            if (done) break
        }
        motionState.hopHeightMeters = 0f
        renderInvalidator.requestRender()
    }

    // Continuous dwell-lift-drop loop when Bounce is toggled on in the dock.
    val animateBounce = demoState.motionEnabled &&
        motionAllowed &&
        !DemoSettings.qaMode &&
        demoState.manualHeightMeters <= MANUAL_GAP_EPSILON
    LaunchedEffect(animateBounce) {
        if (!animateBounce) {
            motionState.bounceHeightMeters = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val next = contactStudioLift(frameNanos - startNanos)
                if (next != motionState.bounceHeightMeters) {
                    motionState.bounceHeightMeters = next
                    renderInvalidator.requestRender()
                }
            }
        }
    }

    val readEffectiveGap = {
        motionState.effectiveGapMeters(demoState.manualHeightMeters)
    }

    val sceneOnFrame: (Long) -> Unit = remember(firstFrame, showroom, cameraNode, renderInvalidator) {
        { nanos ->
            firstFrame.onFrame(nanos)
            if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
        }
    }

    var wasElevatedBySlider by remember { mutableStateOf(false) }
    val bounceActive = demoState.motionEnabled && demoState.manualHeightMeters <= MANUAL_GAP_EPSILON
    val onLiftScrub: (Float) -> Unit = { rawGap ->
        val snapped = if (rawGap < TOUCHDOWN_SNAP_METERS) 0f else rawGap
        if (snapped == 0f && wasElevatedBySlider) {
            haptic.medium()
            wasElevatedBySlider = false
        } else if (snapped > 0f) {
            wasElevatedBySlider = true
        }
        demoState.motionEnabled = false
        motionState.clearTransientMotion()
        demoState.manualHeightMeters = snapped
    }

    DemoScaffold(
        title = stringResource(R.string.demo_contact_shadow_preview_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        onReset = {
            motionState.clearTransientMotion()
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
                        motionState.clearTransientMotion()
                        demoState.motionEnabled = true
                    }
                },
                selected = bounceActive,
            ),
            recenterDockItem(demoState::recenter),
        ),
        bottomOverlay = {
            if (compactHeight) {
                // Sideways landscape: place Lift and surface mode side by side in one row so
                // the vessels and their full contact shadow stay clear above the controls.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SceneViewTokens.Space.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                ) {
                    LiftScrubberBar(
                        gapMeters = readEffectiveGap,
                        onGapChange = onLiftScrub,
                        modifier = Modifier.weight(1.15f),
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
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SceneViewTokens.Space.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                ) {
                    LiftScrubberBar(
                        gapMeters = readEffectiveGap,
                        onGapChange = onLiftScrub,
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
            }
        },
        controls = {
            val locale = LocalLocale.current.platformLocale
            LabeledSlider(
                label = stringResource(R.string.contact_shadow_intensity_label),
                value = demoState.intensity,
                onValueChange = { demoState.intensity = it },
                valueRange = CONTACT_SHADOW_INTENSITY_RANGE,
                enabled = demoState.shadowsEnabled,
                valueText = formatShadowIntensityPercent(demoState.intensity, locale),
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
                        // Under reduced motion a tap must not silently reset the Lift bar.
                        if (!motionAllowed || DemoSettings.qaMode) return@rememberOnGestureListener
                        haptic.selection()
                        val currentHeight = readEffectiveGap()
                        demoState.motionEnabled = false
                        demoState.manualHeightMeters = 0f
                        wasElevatedBySlider = false
                        motionState.triggerHop(fromHeightMeters = currentHeight)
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
                            gapMeters = readEffectiveGap,
                            shadowsEnabled = demoState.shadowsEnabled,
                            shadowIntensity = demoState.intensity,
                        )
                    }

                    ContactShadowSurfaceMode.Wall -> {
                        WallComparisonPair(
                            groundedInstance = clockGrounded,
                            unshadowedInstance = clockUnshadowed,
                            grounding = clockGrounding,
                            gapMeters = readEffectiveGap,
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

/**
 * Extracted camera sync effect so Robolectric tests can verify that changing surface mode or
 * calling `recenter()` / `reset()` moves the rig and wakes the on-demand render loop (#4346).
 */
@Composable
internal fun ContactShadowCameraSyncEffect(
    rig: StudioCameraManipulator,
    mode: ContactShadowSurfaceMode,
    cameraHomeGeneration: Int,
    strip: Boolean,
    viewportAspect: Float,
    durationMillis: Int,
    requestRender: () -> Unit,
) {
    LaunchedEffect(mode, cameraHomeGeneration, strip, viewportAspect) {
        contactShadowRecenter(
            rig = rig,
            mode = mode,
            strip = strip,
            viewportAspect = viewportAspect,
            durationMillis = durationMillis,
            requestRender = requestRender,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiftScrubberBar(
    gapMeters: () -> Float,
    onGapChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalStageChrome.current
    val locale = LocalLocale.current.platformLocale
    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale >= LARGE_FONT_STACK_THRESHOLD
    val liftLabel = stringResource(R.string.contact_shadow_lift_label)
    val currentGap = gapMeters()
    val formattedGap = formatMeasureLength(currentGap, locale)

    val sliderColors = SliderDefaults.colors(
        thumbColor = chrome.accent,
        activeTrackColor = chrome.accent,
        inactiveTrackColor = chrome.onGlass.copy(alpha = 0.22f),
    )
    val clampedGap = currentGap.coerceIn(0f, CONTACT_MAX_MANUAL_GAP_METERS)
    val sliderState = remember {
        SliderState(clampedGap, 0, 0f..CONTACT_MAX_MANUAL_GAP_METERS)
    }
    if (abs(sliderState.value - clampedGap) > 1e-4f) {
        sliderState.value = clampedGap
    }

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            if (stacked) SceneViewTokens.Radius.xl else SceneViewTokens.Radius.full,
        ),
    ) {
        if (stacked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SceneViewTokens.Space.lg, vertical = SceneViewTokens.Space.sm),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Height,
                        contentDescription = null,
                        tint = chrome.onGlass,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(SceneViewTokens.Space.xs))
                    Text(
                        text = liftLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = chrome.onGlass,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formattedGap,
                        style = MaterialTheme.typography.labelMedium.withAtelierMono(),
                        color = chrome.onGlass.copy(alpha = 0.88f),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                LiftTrackSlider(
                    sliderState = sliderState,
                    sliderColors = sliderColors,
                    label = liftLabel,
                    valueText = formattedGap,
                    onGapChange = onGapChange,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SceneViewTokens.Space.lg, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
            ) {
                Row(
                    modifier = Modifier.clearAndSetSemantics {},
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
                        text = liftLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = chrome.onGlass,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                LiftTrackSlider(
                    sliderState = sliderState,
                    sliderColors = sliderColors,
                    label = liftLabel,
                    valueText = formattedGap,
                    onGapChange = onGapChange,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                )
                Text(
                    text = formattedGap,
                    style = MaterialTheme.typography.labelMedium.withAtelierMono(),
                    color = chrome.onGlass.copy(alpha = 0.88f),
                    modifier = Modifier
                        .width(56.dp)
                        .clearAndSetSemantics {},
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiftTrackSlider(
    sliderState: SliderState,
    sliderColors: androidx.compose.material3.SliderColors,
    label: String,
    valueText: String,
    onGapChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Slider(
        state = sliderState,
        onValueChange = { next ->
            sliderState.value = next
            onGapChange(next)
        },
        modifier = modifier.semantics {
            contentDescription = label
            stateDescription = valueText
        },
        colors = sliderColors,
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                colors = sliderColors,
                drawStopIndicator = {},
            )
        },
    )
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
            val depth = CONTACT_TABLE_HALF_DEPTH_METERS * 2f
            CubeNode(
                size = Size(1.80f, 0.044f, depth),
                center = Position(0f, -0.022f, 0f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(1.74f, 0.016f, depth - 0.06f),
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
    gapMeters: () -> Float,
    shadowsEnabled: Boolean,
    shadowIntensity: Float,
) {
    val isTable = mode == ContactShadowSurfaceMode.Table
    val currentGap = gapMeters()
    val subjectY = CONTACT_SURFACE_REST_CLEARANCE_METERS + currentGap
    val placement = contactShadowPlacement(mode, currentGap)

    // Keep `size` and `footprint` strictly constant per mode so `ContactShadow` never rebuilds
    // its Filament node during animation; planar growth is applied via GPU `scale`.
    val outerQuad = if (isTable) CONTACT_TABLE_OUTER_QUAD_METERS else CONTACT_FLOOR_OUTER_QUAD_METERS
    val outerFade = if (isTable) CONTACT_TABLE_OUTER_FADE_METERS else CONTACT_FLOOR_OUTER_FADE_METERS
    val outerFootprint = remember(isTable) {
        ContactShadowFootprint(
            halfU = 0.001f,
            halfV = 0.001f,
            fade = outerFade,
            cornerRadius = 0.001f,
        )
    }
    val coreFootprint = remember(isTable) {
        ContactShadowFootprint(
            halfU = 0.054f,
            halfV = 0.054f,
            fade = if (isTable) 0.070f else 0.082f,
            cornerRadius = 0.054f,
        )
    }

    val outerBase = when {
        isTable -> 0.82f
        isDark -> 0.92f
        else -> 0.90f
    }
    val outerIntensity = if (shadowsEnabled) {
        (shadowIntensity * DemoMath.groundingIntensityFactor(currentGap) * outerBase).coerceIn(0f, 1f)
    } else {
        0f
    }
    val coreIntensity = if (shadowsEnabled) {
        (shadowIntensity * contactCoreFactor(currentGap)).coerceIn(0f, 1f)
    } else {
        0f
    }

    // Layer 1: Zero-plateau radial ambient penumbra.
    ContactShadow(
        size = Size(outerQuad, 0f, outerQuad),
        context = mode.shadowContext,
        intensity = outerIntensity,
        footprint = outerFootprint,
        position = Position(placement.centerX, placement.centerY, placement.centerZ),
        scale = Scale(placement.spread, 1f, placement.spread),
    )

    // Layer 2: Ink-dark contact crevice hidden inside the solid 0.072 m porcelain foot.
    ContactShadow(
        size = Size(0.38f, 0f, 0.38f),
        context = mode.shadowContext,
        intensity = coreIntensity,
        footprint = coreFootprint,
        position = Position(
            x = -CONTACT_PAIR_HALF_X_METERS,
            y = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS,
            z = CONTACT_SUBJECT_Z_METERS,
        ),
    )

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
    gapMeters: () -> Float,
    shadowsEnabled: Boolean,
    shadowIntensity: Float,
) {
    val currentGap = gapMeters()
    val wallGap = currentGap * 0.65f
    val clockZ = CONTACT_SURFACE_REST_CLEARANCE_METERS + wallGap
    val placement = contactShadowPlacement(ContactShadowSurfaceMode.Wall, currentGap)

    val outerIntensity = if (shadowsEnabled) {
        (shadowIntensity * DemoMath.groundingIntensityFactor(wallGap) * 0.68f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val coreIntensity = if (shadowsEnabled) {
        (shadowIntensity * contactCoreFactor(wallGap) * 0.88f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val coreFootprint = remember {
        ContactShadowFootprint(
            halfU = 0.145f,
            halfV = 0.145f,
            fade = 0.036f,
            cornerRadius = 0.145f,
        )
    }

    // Layer 1: Uses the SDK's `ContactShadowContext.Wall` preset directly (`footprint = null`)
    // so the grazing ceiling-light haze pushed below the clock is driven by the context itself.
    ContactShadow(
        size = Size(CONTACT_WALL_OUTER_QUAD_METERS, CONTACT_WALL_OUTER_QUAD_METERS, 0f),
        context = ContactShadowContext.Wall,
        normal = Direction(z = 1f),
        intensity = outerIntensity,
        position = Position(placement.centerX, placement.centerY, placement.centerZ),
        scale = Scale(placement.spread, placement.spread, 1f),
    )

    // Layer 2: Tight wall-rim contact crease directly behind the clock casing when flush.
    ContactShadow(
        size = Size(0.40f, 0.40f, 0f),
        context = ContactShadowContext.Wall,
        normal = Direction(z = 1f),
        intensity = coreIntensity,
        footprint = coreFootprint,
        position = Position(
            x = -CONTACT_CLOCK_PAIR_HALF_X_METERS,
            y = CONTACT_CLOCK_Y_METERS - 0.010f,
            z = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS,
        ),
    )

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
        ShowroomPalette(
            top = Color(0xFF090C11),
            horizon = Color(0xFF171D26),
            floor = Color(0xFF1F2631),
            pool = Color(0xFF5A667A),
        )
    } else {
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
    viewportAspect: Float = if (strip) 2.22f else 0.45f,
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

/** Transient per-frame elevation state isolated from the outer scaffold composition scope. */
private class ContactShadowMotionState(initialOpeningDrop: Float) {
    var openingDropPlayed: Boolean = false
    var openingDropHeightMeters: Float by mutableFloatStateOf(initialOpeningDrop)
    var hopTriggerCount: Int by mutableIntStateOf(0)
        private set
    var hopStartHeightMeters: Float = 0f
        private set
    var hopHeightMeters: Float by mutableFloatStateOf(0f)
    var bounceHeightMeters: Float by mutableFloatStateOf(0f)

    fun triggerHop(fromHeightMeters: Float) {
        openingDropHeightMeters = 0f
        bounceHeightMeters = 0f
        hopStartHeightMeters = fromHeightMeters.coerceAtLeast(0f)
        hopTriggerCount++
    }

    fun clearTransientMotion() {
        openingDropHeightMeters = 0f
        hopHeightMeters = 0f
        bounceHeightMeters = 0f
    }

    fun effectiveGapMeters(manualHeightMeters: Float): Float = when {
        manualHeightMeters > MANUAL_GAP_EPSILON -> manualHeightMeters
        hopHeightMeters > MANUAL_GAP_EPSILON -> hopHeightMeters
        openingDropHeightMeters > MANUAL_GAP_EPSILON -> openingDropHeightMeters
        else -> bounceHeightMeters
    }
}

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
private const val LARGE_FONT_STACK_THRESHOLD: Float = 1.3f
