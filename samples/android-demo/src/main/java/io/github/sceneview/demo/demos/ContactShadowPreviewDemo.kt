package io.github.sceneview.demo.demos

import android.animation.ValueAnimator
import android.view.MotionEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.LightManager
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
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.ShowroomViewOptions
import io.github.sceneview.demo.ui.viewer.ViewerGroundGrid
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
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
import kotlin.math.roundToInt

/**
 * **Contact Shadows** — side-by-side comparison of grounded vs unshadowed objects across three
 * surface contexts (`Floor`, `Table`, `Wall`).
 *
 * Directional shadow casting is intentionally off so contact shadows alone carry the depth cue:
 * the left twin rests with full visual weight on the illuminated studio surface while the right twin
 * shares the exact same coordinates and lighting without ambient occlusion.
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

    // Calibrated depth bounds keep 1.5 mm shadow-layer separation crisp across all GPUs.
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

    val stageFloorTargetY = stageFloorHeightFor(demoState.surfaceMode)
    val animateModeTransition = motionAllowed && !DemoSettings.qaMode && ValueAnimator.areAnimatorsEnabled()
    val stageFloorY by animateFloatAsState(
        targetValue = stageFloorTargetY,
        animationSpec = if (animateModeTransition) tween(CAMERA_FLIGHT_MS) else snap(),
        label = "contact-shadow-floor-y",
    )

    val surfaceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            Color(0.77f, 0.76f, 0.73f),
            metallic = 0f,
            roughness = 0.88f,
            reflectance = 0.24f,
        )
    }
    val pedestalMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            Color(0.24f, 0.25f, 0.27f),
            metallic = 0.16f,
            roughness = 0.56f,
            reflectance = 0.42f,
        )
    }
    LaunchedEffect(surfaceMaterial, pedestalMaterial, demoState.surfaceMode, isDark) {
        val look = stageSurfaceColors(demoState.surfaceMode, isDark)
        surfaceMaterial.setColor(look.surfaceAlbedo)
        surfaceMaterial.setRoughness(look.surfaceRoughness)
        pedestalMaterial.setColor(look.pedestalAlbedo)
        renderInvalidator.requestRender()
    }

    // Shadows disabled on directional light so contact shadows alone communicate grounding.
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
        mainLight.color = colorOf(1.0f, 0.98f, 0.95f)
        if (lightChanged) renderInvalidator.requestRender()

        val palette = if (isDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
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

    // Bounce stays grounded during QA captures and when the user sets an explicit gap.
    val animateBounce = demoState.motionEnabled &&
        motionAllowed &&
        !DemoSettings.qaMode &&
        demoState.manualHeightMeters <= MANUAL_GAP_EPSILON
    var animatedLiftMeters by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animateBounce) {
        if (!animateBounce) {
            animatedLiftMeters = 0f
            return@LaunchedEffect
        }
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val next = contactStudioLift(frameNanos - startNanos)
                if (next != animatedLiftMeters) {
                    animatedLiftMeters = next
                    renderInvalidator.requestRender()
                }
            }
        }
    }

    val effectiveGapMeters = if (demoState.manualHeightMeters > MANUAL_GAP_EPSILON) {
        demoState.manualHeightMeters
    } else {
        animatedLiftMeters
    }

    val sceneOnFrame: (Long) -> Unit = remember(firstFrame, showroom, cameraNode, renderInvalidator) {
        { nanos ->
            firstFrame.onFrame(nanos)
            if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
        }
    }

    var spotNode by remember { mutableStateOf<LightNodeImpl?>(null) }
    val spotCandela = gallerySpotCandela(demoState.surfaceMode, isDark)
    LaunchedEffect(spotNode, spotCandela) {
        spotNode?.setIntensityCandela(spotCandela)
        renderInvalidator.requestRender()
    }

    val bounceActive = demoState.motionEnabled && demoState.manualHeightMeters <= MANUAL_GAP_EPSILON
    val peekHeader = if (demoState.shadowsEnabled) {
        stringResource(demoState.surfaceMode.peekRes)
    } else {
        stringResource(R.string.contact_shadow_peek_off)
    }

    DemoScaffold(
        title = stringResource(R.string.demo_contact_shadow_preview_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        peekHeader = peekHeader,
        onReset = {
            demoState.reset()
        },
        dock = listOf(
            DockItem(
                icon = Icons.Outlined.Layers,
                label = stringResource(R.string.contact_shadow_dock_shadows),
                onClick = { demoState.shadowsEnabled = !demoState.shadowsEnabled },
                selected = demoState.shadowsEnabled,
            ),
            DockItem(
                icon = if (bounceActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(R.string.contact_shadow_dock_bounce),
                onClick = {
                    if (bounceActive) {
                        demoState.motionEnabled = false
                    } else {
                        demoState.manualHeightMeters = 0f
                        demoState.motionEnabled = true
                    }
                },
                selected = bounceActive,
            ),
            recenterDockItem(demoState::recenter),
        ),
        bottomOverlay = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SceneViewTokens.Space.lg),
                contentAlignment = Alignment.Center,
            ) {
                ConnectedChoiceRow(
                    options = ContactShadowSurfaceMode.entries,
                    selected = demoState.surfaceMode,
                    onSelect = { demoState.surfaceMode = it },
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
                    if (enabled) demoState.manualHeightMeters = 0f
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
                    demoState.manualHeightMeters = gap
                },
                valueRange = 0f..CONTACT_MAX_MANUAL_GAP_METERS,
                valueText = formatMeasureLength(effectiveGapMeters, LocalLocale.current.platformLocale),
            )
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val nextAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 0.45f
            if (kotlin.math.abs(nextAspect - viewportAspect) > 0.01f) {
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
                environment = environment,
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
                    isDark = isDark,
                    showroom = showroom,
                    surfaceMaterial = surfaceMaterial,
                    pedestalMaterial = pedestalMaterial,
                    requestRender = renderInvalidator::requestRender,
                )

                GallerySpotlightNode(
                    mode = demoState.surfaceMode,
                    candela = spotCandela,
                    onNodeCreated = { spotNode = it },
                )

                when (demoState.surfaceMode) {
                    ContactShadowSurfaceMode.Floor,
                    ContactShadowSurfaceMode.Table -> {
                        HorizontalComparisonPair(
                            mode = demoState.surfaceMode,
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
        }
    }

    ShowroomViewOptions(
        view = view,
        isDark = isDark,
        staged = true,
        showroomLit = true,
        radius = STAGE_RADIUS_METERS,
        requestRender = renderInvalidator::requestRender,
    )
}

@Composable
private fun SceneScope.StudioBackdropNodes(
    mode: ContactShadowSurfaceMode,
    stageFloorY: Float,
    isDark: Boolean,
    showroom: ShowroomStage,
    surfaceMaterial: com.google.android.filament.MaterialInstance,
    pedestalMaterial: com.google.android.filament.MaterialInstance,
    requestRender: () -> Unit,
) {
    val side = ShowroomMath.FLOOR_SIZE_RADII * STAGE_RADIUS_METERS
    PlaneNode(
        size = Size(1f, 0f, 1f),
        materialInstance = showroom.floorMaterial,
        position = Position(0f, stageFloorY - ShowroomMath.FLOOR_DROP_RADII * STAGE_RADIUS_METERS, 0f),
        scale = Scale(side, STAGE_RADIUS_METERS, side),
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
            isTouchable = false
            setCulling(false)
            axisAlignedBoundingBox = FilamentBox(0f, 1f, 0f, 0.5f, 1f, 0.5f)
        },
    )

    if (mode == ContactShadowSurfaceMode.Floor) {
        ViewerGroundGrid(
            floorY = stageFloorY,
            target = Position(),
            isDark = isDark,
            requestRender = requestRender,
        )
    }

    when (mode) {
        ContactShadowSurfaceMode.Floor -> {
            // Low-profile architectural floor pad sits directly on the gridded showroom floor.
            CubeNode(
                size = Size(0.80f, 0.008f, 0.42f),
                center = Position(0f, -0.004f, 0f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(0.77f, 0.006f, 0.39f),
                center = Position(0f, -0.011f, 0f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            ContactShadow(
                size = Size(0.98f, 0f, 0.60f),
                context = ContactShadowContext.Floor,
                intensity = 0.50f,
                footprint = ContactShadowFootprint(
                    halfU = 0.39f,
                    halfV = 0.20f,
                    fade = 0.065f,
                    cornerRadius = 0.014f,
                ),
                position = Position(0f, stageFloorY + CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS, 0f),
            )
        }

        ContactShadowSurfaceMode.Table -> {
            // Elevated travertine slab over a dark architectural pedestal column reads clearly as a table.
            CubeNode(
                size = Size(0.78f, 0.036f, 0.42f),
                center = Position(0f, -0.018f, 0f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(0.74f, 0.012f, 0.38f),
                center = Position(0f, -0.042f, 0f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(0.50f, 0.092f, 0.24f),
                center = Position(0f, -0.094f, 0f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            ContactShadow(
                size = Size(0.70f, 0f, 0.42f),
                context = ContactShadowContext.Floor,
                intensity = 0.60f,
                footprint = ContactShadowFootprint(
                    halfU = 0.25f,
                    halfV = 0.12f,
                    fade = 0.065f,
                    cornerRadius = 0.012f,
                ),
                position = Position(0f, stageFloorY + CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS, 0f),
            )
        }

        ContactShadowSurfaceMode.Wall -> {
            // Architectural plaster wall panel anchored to a dark skirting plinth on the showroom floor.
            CubeNode(
                size = Size(1.00f, 0.64f, 0.044f),
                center = Position(0f, CONTACT_CLOCK_Y_METERS, -0.022f),
                materialInstance = surfaceMaterial,
                apply = stagePropFlags,
            )
            CubeNode(
                size = Size(1.04f, 0.045f, 0.080f),
                center = Position(0f, -0.307f, -0.016f),
                materialInstance = pedestalMaterial,
                apply = stagePropFlags,
            )
            ContactShadow(
                size = Size(1.20f, 0f, 0.26f),
                context = ContactShadowContext.Floor,
                intensity = 0.54f,
                footprint = ContactShadowFootprint(
                    halfU = 0.52f,
                    halfV = 0.045f,
                    fade = 0.060f,
                    cornerRadius = 0.010f,
                ),
                position = Position(0f, stageFloorY + CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS, -0.016f),
            )
        }
    }
}

@Composable
private fun SceneScope.GallerySpotlightNode(
    mode: ContactShadowSurfaceMode,
    candela: Float,
    onNodeCreated: (LightNodeImpl) -> Unit,
) {
    val isWall = mode == ContactShadowSurfaceMode.Wall
    val position = if (isWall) Position(-0.14f, 0.92f, 1.32f) else Position(-0.06f, 1.38f, 0.30f)
    val direction = if (isWall) Direction(0.10f, -0.56f, -0.82f) else Direction(0.04f, -0.97f, -0.22f)

    LightNode(
        type = LightManager.Type.SPOT,
        intensity = null,
        direction = direction,
        position = position,
        color = colorOf(1.0f, 0.98f, 0.95f),
        apply = {
            spotLightCone(SPOT_INNER_CONE_RADIANS, SPOT_OUTER_CONE_RADIANS)
            falloff(SPOT_FALLOFF_METERS)
            castShadows(false)
            intensityCandela(candela)
        },
        nodeApply = {
            setIntensityCandela(candela)
            onNodeCreated(this)
        },
    )
}

@Composable
private fun SceneScope.HorizontalComparisonPair(
    mode: ContactShadowSurfaceMode,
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
        val outerIntensity = (shadowIntensity *
            DemoMath.groundingIntensityFactor(gapMeters) *
            if (isTable) 0.30f else 0.34f).coerceIn(0f, 1f)

        // Matching rounded-rectangle footprint eliminates the elliptical UV ring contour.
        ContactShadow(
            size = Size(0.58f * spread, 0f, 0.46f * spread),
            context = mode.shadowContext,
            intensity = outerIntensity,
            footprint = ContactShadowFootprint(
                halfU = 0.130f * spread,
                halfV = 0.072f * spread,
                fade = 0.095f * spread,
                cornerRadius = 0.036f,
            ),
            position = Position(
                x = -CONTACT_PAIR_HALF_X_METERS + dx,
                y = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
                z = CONTACT_SUBJECT_Z_METERS + dz,
            ),
            rotation = Rotation(y = CONTACT_PAIR_YAW_DEGREES),
        )

        val coreIntensity = (shadowIntensity *
            contactCoreFactor(gapMeters) *
            if (isTable) 0.92f else 0.86f).coerceIn(0f, 1f)
        if (coreIntensity > 0.01f) {
            ContactShadow(
                size = Size(0.42f, 0f, 0.30f),
                context = mode.shadowContext,
                intensity = coreIntensity,
                footprint = ContactShadowFootprint(
                    halfU = if (isTable) 0.140f else 0.144f,
                    halfV = if (isTable) 0.082f else 0.086f,
                    fade = if (isTable) 0.020f else 0.026f,
                    cornerRadius = 0.028f,
                ),
                position = Position(
                    x = -CONTACT_PAIR_HALF_X_METERS,
                    y = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS,
                    z = CONTACT_SUBJECT_Z_METERS,
                ),
                rotation = Rotation(y = CONTACT_PAIR_YAW_DEGREES),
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
        val dx = wallGap * 0.18f
        val dy = -(0.022f * spread + wallGap * 0.40f)
        val outerIntensity = (shadowIntensity * DemoMath.groundingIntensityFactor(wallGap) * 0.46f)
            .coerceIn(0f, 1f)

        ContactShadow(
            size = Size(0.38f * spread, 0.39f * spread, 0f),
            context = ContactShadowContext.Wall,
            normal = Direction(z = 1f),
            intensity = outerIntensity,
            position = Position(
                x = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx,
                y = CONTACT_CLOCK_Y_METERS + dy,
                z = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
            ),
        )

        val coreIntensity = (shadowIntensity * contactCoreFactor(wallGap) * 0.78f).coerceIn(0f, 1f)
        if (coreIntensity > 0.01f) {
            ContactShadow(
                size = Size(0.315f, 0.315f, 0f),
                context = ContactShadowContext.Wall,
                normal = Direction(z = 1f),
                intensity = coreIntensity,
                position = Position(
                    x = -CONTACT_CLOCK_PAIR_HALF_X_METERS + dx * 0.35f,
                    y = CONTACT_CLOCK_Y_METERS - 0.010f,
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

private data class StageSurfaceColors(
    val surfaceAlbedo: Color,
    val surfaceRoughness: Float,
    val pedestalAlbedo: Color,
)

private fun stageSurfaceColors(mode: ContactShadowSurfaceMode, isDark: Boolean): StageSurfaceColors =
    if (isDark) {
        // Spotlighted mid-tone stone reads authentically dark-studio while keeping 6:1+ black shadows.
        when (mode) {
            ContactShadowSurfaceMode.Floor -> StageSurfaceColors(
                surfaceAlbedo = Color(0.43f, 0.45f, 0.49f),
                surfaceRoughness = 0.90f,
                pedestalAlbedo = Color(0.08f, 0.09f, 0.11f),
            )
            ContactShadowSurfaceMode.Table -> StageSurfaceColors(
                surfaceAlbedo = Color(0.47f, 0.44f, 0.41f),
                surfaceRoughness = 0.84f,
                pedestalAlbedo = Color(0.08f, 0.09f, 0.11f),
            )
            ContactShadowSurfaceMode.Wall -> StageSurfaceColors(
                surfaceAlbedo = Color(0.45f, 0.46f, 0.49f),
                surfaceRoughness = 0.90f,
                pedestalAlbedo = Color(0.09f, 0.10f, 0.12f),
            )
        }
    } else {
        when (mode) {
            ContactShadowSurfaceMode.Floor -> StageSurfaceColors(
                surfaceAlbedo = Color(0.77f, 0.76f, 0.73f),
                surfaceRoughness = 0.88f,
                pedestalAlbedo = Color(0.24f, 0.25f, 0.27f),
            )
            ContactShadowSurfaceMode.Table -> StageSurfaceColors(
                surfaceAlbedo = Color(0.84f, 0.80f, 0.74f),
                surfaceRoughness = 0.82f,
                pedestalAlbedo = Color(0.22f, 0.20f, 0.19f),
            )
            ContactShadowSurfaceMode.Wall -> StageSurfaceColors(
                surfaceAlbedo = Color(0.85f, 0.84f, 0.81f),
                surfaceRoughness = 0.90f,
                pedestalAlbedo = Color(0.24f, 0.25f, 0.27f),
            )
        }
    }

private fun stageFloorHeightFor(mode: ContactShadowSurfaceMode): Float = when (mode) {
    ContactShadowSurfaceMode.Floor -> -0.014f
    ContactShadowSurfaceMode.Table -> -0.140f
    ContactShadowSurfaceMode.Wall -> -0.330f
}

private fun gallerySpotCandela(mode: ContactShadowSurfaceMode, isDark: Boolean): Float = when {
    isDark && mode == ContactShadowSurfaceMode.Wall -> 98_000f
    isDark -> 105_000f
    mode == ContactShadowSurfaceMode.Wall -> 62_000f
    else -> 68_000f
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
    var motionEnabled: Boolean by mutableStateOf(true)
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
        motionEnabled = true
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

private const val STAGE_RADIUS_METERS: Float = 1.2f
private const val HOME_FIT_DISTANCE_METERS: Float = 2.15f
private const val CAMERA_NEAR_METERS: Float = 0.08f
private const val CAMERA_FAR_METERS: Float = 60f
private const val CAMERA_FLIGHT_MS: Int = 380
private const val KEY_LIGHT_LUX_LIGHT: Float = 38_000f
private const val KEY_LIGHT_LUX_DARK: Float = 22_000f
private const val SPOT_INNER_CONE_RADIANS: Float = 0.24f
private const val SPOT_OUTER_CONE_RADIANS: Float = 0.54f
private const val SPOT_FALLOFF_METERS: Float = 5.5f
private const val MANUAL_GAP_EPSILON: Float = 0.0001f
