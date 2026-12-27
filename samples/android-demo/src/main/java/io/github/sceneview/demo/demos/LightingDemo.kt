package io.github.sceneview.demo.demos

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Lens
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import com.google.android.filament.View
import com.google.android.filament.View.AntiAliasing
import com.google.android.filament.View.Dithering
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoModeCode
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LoadingScrim
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.placement.extentScaledTo
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.LightingStage
import io.github.sceneview.demo.demos.internal.LightingStageFloor
import io.github.sceneview.demo.demos.internal.formatSolarTime
import io.github.sceneview.demo.demos.internal.rememberCommittedLightingStage
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.initialDemoMode
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.rememberHeroOrbitCameraManipulator
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.environment.Environment
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.DynamicSkyNode
import io.github.sceneview.node.FogNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberView
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.demo.demos.internal.formatMeasureLength

/**
 * **Lighting**: one subject on one stage, lit three ways.
 *
 * Looking for how to light a scene with SceneView? Jump straight to the `SceneView { ... }` block
 * in [LightingDemo] (reflection probe, volumetric fog, floor shadows, three-point `LightNode`
 * studio rig and `DynamicSkyNode` sun); the Settings sheet controls live below it in
 * [LightingSettingsControls].
 *
 * - [LightingRig.Image]: an HDR environment and nothing else.
 * - [LightingRig.Studio]: three analytic lights — a shadow-casting directional key, a cool point
 *   fill opposite, and a cold spot rim behind.
 * - [LightingRig.Sun]: `DynamicSkyNode` opening on Golden Hour (`16:30`) with a matching sky HDR
 *   and cast shadow. Drag **Time of day** in Settings to scrub from starry night to midday.
 *
 * Every Filament call runs on the main thread; [rememberCommittedLightingStage] keeps the previous
 * stage intact until the next HDR is ready.
 */
// RenderQuality, ReflectionProbeNode, FogNode and DynamicSkyNode are currently @ExperimentalSceneViewApi.
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun LightingDemo(onBack: () -> Unit) {
    val lightingStrings = io.github.sceneview.demo.common.demoStrings()
    // Inspection mode (@Preview pane, Robolectric tests): bail out BEFORE rememberEngine(),
    // which needs Filament .so files LayoutLib does not have.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_lighting_title), onBack = onBack)
        return
    }

    var rig by remember {
        mutableStateOf(initialDemoMode(LightingRig.entries, LightingRig.Image))
    }
    val sampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current

    // ── Rig state ────────────────────────────────────────────────────────────────────────────
    var environmentOption by remember { mutableStateOf(LightingStage.defaultEnvironment) }
    var environmentRotation by remember { mutableFloatStateOf(0f) }
    var imageIblIntensity by remember { mutableFloatStateOf(LightingStage.IBL_INTENSITY_DEFAULT) }
    // Open on a clean infinity cyclorama so the HDR lights the watch cleanly and environment
    // rotation works immediately without showing a cropped room photograph behind the watch.
    var showSky by remember { mutableStateOf(false) }

    var keyAzimuth by remember { mutableFloatStateOf(DEFAULT_KEY_AZIMUTH) }
    var keyIntensity by remember { mutableFloatStateOf(LightingStage.KEY_INTENSITY_DEFAULT) }
    var keyColor by remember { mutableStateOf(LightingStage.keyColors.first()) }
    var fillEnabled by remember { mutableStateOf(true) }
    var rimEnabled by remember { mutableStateOf(true) }

    var hour by remember { mutableFloatStateOf(DEFAULT_HOUR) }
    var haze by remember { mutableFloatStateOf(DEFAULT_HAZE) }

    var exposure by remember { mutableFloatStateOf(LightingStage.EXPOSURE_DEFAULT) }
    var orbiting by remember { mutableStateOf(true) }

    // ── Reflections + frame state (the former Lighting Lab bench) ─────────────────────────────
    var probeEnabled by remember { mutableStateOf(false) }
    var probeZone by remember { mutableFloatStateOf(LightingStage.PROBE_ZONE_DEFAULT) }
    /**
     * Whether the probe's own HDR has ever been asked for — see [probeEnvironment] for why this
     * latch exists rather than a plain `remember(probeEnabled)`. Never reset: once built, the
     * environment stays so the next toggle is instant.
     */
    var probeEnvironmentRequested by remember { mutableStateOf(false) }
    val setProbeEnabled: (Boolean) -> Unit = { enabled ->
        probeEnabled = enabled
        if (enabled) probeEnvironmentRequested = true
    }
    // Defaults are what `RenderQuality.Cinematic` renders with: every option on. A switch flipped
    // off shows what that option buys on this frame.
    var ssaoEnabled by remember { mutableStateOf(true) }
    var msaaEnabled by remember { mutableStateOf(true) }
    var fxaaEnabled by remember { mutableStateOf(true) }
    var ditheringEnabled by remember { mutableStateOf(true) }
    var fogEnabled by remember { mutableStateOf(false) }
    var fogDensity by remember { mutableFloatStateOf(DEFAULT_FOG_DENSITY) }
    var fogColor by remember { mutableStateOf(LightingStage.fogColors.first()) }
    // Camera world position for the probe's enter/exit test. Written from `onFrame` and read only
    // inside the scene content, so a moving camera recomposes that scope and not the screen.
    var cameraPosition by remember { mutableStateOf(Position()) }

    // ── Engine + stage resources ─────────────────────────────────────────────────────────────
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val cameraNode = rememberCameraNode(engine)
    // Held here rather than left to `SceneView`'s default so shadow type, fog and post-processing
    // toggles can be configured directly on the Filament view.
    val view = rememberView(engine)
    // Held here because `ReflectionProbeNode` writes the probe's IBL into the Filament scene.
    val scene = rememberScene(engine)
    val heroInstance = rememberModelInstance(modelLoader, LightingStage.HERO_MODEL)
    val heroExtent = remember(heroInstance) {
        heroInstance?.extentScaledTo(LightingStage.HERO_UNITS) ?: Size(LightingStage.HERO_UNITS)
    }
    val heroFootprint = maxOf(heroExtent.x, heroExtent.z)
    val heroBaseY = LightingStage.FLOOR_TOP + 0.001f
    val heroCenterY = heroBaseY + heroExtent.y / 2f
    val stageHeight = maxOf(heroExtent.y, LightingStage.PROBE_RADIUS * 2f)
    val orbitTarget = Position(y = heroBaseY + stageHeight * 0.46f)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val compactHeight = isDemoCompactHeight()
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val timeFormat = remember(context, locale) { DateFormat.getTimeFormat(context) }

    val firstFrame = rememberFirstFrameState(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()

    var lightingFailed by remember(rig, environmentOption) { mutableStateOf(false) }
    val stage = rememberCommittedLightingStage(
        engine = engine,
        environmentLoader = environmentLoader,
        rig = rig,
        environmentOption = environmentOption,
        hour = hour,
        showSky = showSky,
        fogEnabled = fogEnabled,
        isDark = isDark,
        sceneReady = firstFrame.sceneReady.value,
        defaultSunHour = DEFAULT_HOUR,
        onLoadFailed = {
            lightingFailed = true
            firstFrame.reportContentFailed()
        },
    )
    val activeStage = stage.committed
    val lightingPending = !lightingFailed && (!stage.loaded || rig != activeStage.rig ||
        (rig == LightingRig.Image && environmentOption != activeStage.environmentOption))

    // "Scene ready" is the subject under the rig's own light, not the empty first frames (#4459).
    firstFrame.holdUntil(landed = stage.loaded)
    firstFrame.holdUntilModels(modelLoader, instancesLoaded = heroInstance != null)

    // Built the first time the probe is switched on: decoding and prefiltering an HDR is expensive
    // (#3554). No skybox: `ReflectionProbeNode` only reads the image-based light.
    val probeEnvironment: Environment? = if (probeEnvironmentRequested) {
        rememberHDREnvironment(
            environmentLoader,
            LightingStage.PROBE_ENVIRONMENT_FILE,
            createSkybox = false,
        )
    } else {
        null
    }
    LaunchedEffect(view) { view.setShadowType(View.ShadowType.DPCF) }

    // Filament rotates the *lighting* and leaves the skybox fixed, so rotation is disabled while
    // the sky is drawn. Analytic rigs dim the IBL so the key light or sun does the modelling.
    val effectiveRotation = if (stage.skyOnScreen) 0f else environmentRotation
    val iblIntensity = when (activeStage.rig) {
        LightingRig.Image -> imageIblIntensity
        LightingRig.Studio -> STUDIO_IBL_INTENSITY
        LightingRig.Sun -> SUN_IBL_INTENSITY
    }
    // Read here, not inside the `SideEffect` lambda (#3718).
    val cameraSensitivity = LightingStage.sensitivityFor(exposure)
    SideEffect {
        if (cameraNode.far != LightingStage.STAGE_FAR) cameraNode.far = LightingStage.STAGE_FAR
        if (!fogEnabled) view.fogOptions = view.fogOptions.also { it.enabled = false }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = ssaoEnabled }
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
            enabled = msaaEnabled
        }
        view.antiAliasing = if (fxaaEnabled) AntiAliasing.FXAA else AntiAliasing.NONE
        view.dithering = if (ditheringEnabled) Dithering.TEMPORAL else Dithering.NONE
        stage.environment.indirectLight?.let { light ->
            light.setRotation(LightingStage.iblRotation(effectiveRotation))
            light.intensity = iblIntensity
        }
        cameraNode.setExposure(
            aperture = LightingStage.CAMERA_APERTURE,
            shutterSpeed = LightingStage.CAMERA_SHUTTER_SPEED,
            sensitivity = cameraSensitivity,
        )
        // The SDK cannot see a raw `IndirectLight` change, so a parked scene has to be told (#3718).
        cameraNode.requestRender()
    }

    // ── Rig geometry ─────────────────────────────────────────────────────────────────────────
    val keyPosition = LightingStage.rigPosition(keyAzimuth, LightingStage.KEY_ELEVATION_DEGREES)
    val fillPosition = LightingStage.rigPosition(
        keyAzimuth + LightingStage.FILL_AZIMUTH_OFFSET_DEGREES,
        LightingStage.FILL_ELEVATION_DEGREES,
    )
    val rimPosition = LightingStage.rigPosition(
        keyAzimuth + LightingStage.RIM_AZIMUTH_OFFSET_DEGREES,
        LightingStage.RIM_ELEVATION_DEGREES,
    )

    val selectRig: (LightingRig) -> Unit = { next ->
        if (next != rig) {
            io.github.sceneview.demo.telemetry.logSampleModeChange(sampleId, next.analyticsMode)
            if (next == LightingRig.Sun) {
                // Always enter Sun on Golden Hour so switching back to Sun opens cleanly.
                hour = DEFAULT_HOUR
            }
            rig = next
        }
    }

    DemoScaffold(
        themedStage = true,
        title = stringResource(R.string.demo_lighting_title),
        modeCode = activeStage.rig.code,
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        loadingLabel = stringResource(R.string.demo_lighting_loading),
        peekHeader = if (compactHeight) null else when (activeStage.rig) {
            LightingRig.Image -> stringResource(
                R.string.demo_lighting_status_image,
                stringResource(activeStage.environmentOption.label),
                environmentRotation.toInt(),
            )
            LightingRig.Studio -> stringResource(
                R.string.demo_lighting_status_studio,
                stringResource(keyColor.label),
                (keyIntensity / 1000f).toInt(),
                1 + (if (fillEnabled) 1 else 0) + (if (rimEnabled) 1 else 0),
            )
            LightingRig.Sun -> stringResource(
                R.string.demo_lighting_status_sun,
                formatSolarTime(activeStage.hour, timeFormat),
                LightingStage.periodLabel(activeStage.hour, lightingStrings),
            )
        },
        bottomOverlay = if (compactHeight) null else {
            {
                OnStageRigPill(current = rig, loading = lightingPending, onSelect = selectRig)
            }
        },
        onResetSettings = {
            environmentOption = LightingStage.defaultEnvironment
            environmentRotation = 0f
            showSky = false
            keyAzimuth = DEFAULT_KEY_AZIMUTH
            keyIntensity = LightingStage.KEY_INTENSITY_DEFAULT
            keyColor = LightingStage.keyColors.first()
            fillEnabled = true
            rimEnabled = true
            hour = DEFAULT_HOUR
            haze = DEFAULT_HAZE
            exposure = LightingStage.EXPOSURE_DEFAULT
            orbiting = true
            imageIblIntensity = LightingStage.IBL_INTENSITY_DEFAULT
            probeEnabled = false
            probeZone = LightingStage.PROBE_ZONE_DEFAULT
            ssaoEnabled = true
            msaaEnabled = true
            fxaaEnabled = true
            ditheringEnabled = true
            fogEnabled = false
            fogDensity = DEFAULT_FOG_DENSITY
            fogColor = LightingStage.fogColors.first()
        },
        dock = listOf(
            DockItem(
                icon = if (orbiting) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(R.string.demo_geometry_animate),
                selected = orbiting,
                onClick = { orbiting = !orbiting },
            ),
            // The dock holds four, so Fog and Reflections are the two switches it shows.
            DockItem(
                icon = Icons.Filled.BlurOn,
                label = stringResource(R.string.demo_lighting_fog),
                selected = fogEnabled,
                onClick = { fogEnabled = !fogEnabled },
            ),
            DockItem(
                icon = Icons.Filled.Lens,
                label = stringResource(R.string.demo_lighting_section_reflections),
                selected = probeEnabled,
                onClick = { setProbeEnabled(!probeEnabled) },
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            LightingSettingsControls(
                rig = rig,
                onSelectRig = selectRig,
                environmentOption = environmentOption,
                lightingPending = lightingPending,
                lightingFailed = lightingFailed,
                onEnvironmentOptionChange = { environmentOption = it },
                imageIblIntensity = imageIblIntensity,
                onImageIblIntensityChange = { imageIblIntensity = it },
                environmentRotation = environmentRotation,
                onEnvironmentRotationChange = { environmentRotation = it },
                showSky = showSky,
                onShowSkyChange = { showSky = it },
                keyAzimuth = keyAzimuth,
                onKeyAzimuthChange = { keyAzimuth = it },
                keyIntensity = keyIntensity,
                onKeyIntensityChange = { keyIntensity = it },
                keyColor = keyColor,
                onKeyColorChange = { keyColor = it },
                fillEnabled = fillEnabled,
                onFillEnabledChange = { fillEnabled = it },
                rimEnabled = rimEnabled,
                onRimEnabledChange = { rimEnabled = it },
                hour = hour,
                onHourChange = { hour = it },
                haze = haze,
                onHazeChange = { haze = it },
                timeFormat = timeFormat,
                lightingStrings = lightingStrings,
                exposure = exposure,
                onExposureChange = { exposure = it },
                probeEnabled = probeEnabled,
                onProbeEnabledChange = setProbeEnabled,
                probeZone = probeZone,
                onProbeZoneChange = { probeZone = it },
                ssaoEnabled = ssaoEnabled,
                onSsaoEnabledChange = { ssaoEnabled = it },
                fogEnabled = fogEnabled,
                onFogEnabledChange = { fogEnabled = it },
                fogDensity = fogDensity,
                onFogDensityChange = { fogDensity = it },
                fogColor = fogColor,
                onFogColorChange = { fogColor = it },
                msaaEnabled = msaaEnabled,
                onMsaaEnabledChange = { msaaEnabled = it },
                fxaaEnabled = fxaaEnabled,
                onFxaaEnabledChange = { fxaaEnabled = it },
                ditheringEnabled = ditheringEnabled,
                onDitheringEnabledChange = { ditheringEnabled = it },
            )
        },
    ) {
        val ground = LocalStageChrome.current.ground
        // Seamless studio backdrop behind the transparent TextureSurface: light Atelier gallery
        // for Image, deeper theatrical contrast for Studio's three-point lights (hidden behind
        // the full-screen HDR skybox when Sun or Draw the sky is active). Driven by `activeStage`
        // so backdrop, skybox, IBL and lights always switch on the same frame.
        val stageBackdropBrush = remember(activeStage.rig, isDark, ground) {
            when (activeStage.rig) {
                LightingRig.Studio -> if (isDark) {
                    Brush.radialGradient(listOf(Color(0xFF222938), Color(0xFF0A0D14)))
                } else {
                    Brush.radialGradient(listOf(Color(0xFFFDFBF6), Color(0xFFD9DFEB)))
                }
                else -> Brush.radialGradient(
                    listOf(
                        if (isDark) Atelier.InkSurfaceHigh else Color.White,
                        ground,
                    ),
                )
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(stageBackdropBrush)) {
            val frame = demoSceneFrame()
            val orbitRadius = remember(heroFootprint, stageHeight, frame.restingAspect) {
                fitOrbitRadius(
                    extentX = maxOf(LightingStage.SUBJECT_EXTENT_X, heroFootprint),
                    extentY = stageHeight,
                    extentZ = maxOf(heroFootprint, (LightingStage.PROBE_OFFSET_Z + LightingStage.PROBE_RADIUS) * 2f),
                    aspect = frame.restingAspect,
                    elevationDegrees = LIGHTING_ORBIT_ELEVATION_DEGREES,
                    fill = LIGHTING_FRAME_FILL,
                    azimuthInvariant = true,
                )
            }
            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = frame.contentPadding,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                onFrame = { frameTimeNanos ->
                    firstFrame.onFrame(frameTimeNanos)
                    if (probeEnabled) cameraPosition = cameraNode.worldPosition
                },
                engine = engine,
                view = view,
                scene = scene,
                renderInvalidator = renderInvalidator,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = stage.environment,
                cameraNode = cameraNode,
                // Bloom, 4× MSAA and high-quality SSAO: one subject on a stage leaves room for them.
                renderQuality = RenderQuality.Cinematic,
                // Every rig brings its own light; the library's two would flatten the difference.
                mainLightNode = null,
                fillLightNode = null,
                // The stage is authored in world space: auto-centring would slide the subject off the
                // orbit's pivot.
                autoCenterContent = false,
                cameraManipulator = rememberHeroOrbitCameraManipulator(
                    recenterGeneration = recenter.generation,
                    requestRender = renderInvalidator::requestRender,
                    trigger = orbiting && heroInstance != null,
                    radius = orbitRadius,
                    yHeight = LightingStage.orbitHeight(orbitRadius, LIGHTING_ORBIT_ELEVATION_DEGREES),
                    durationMillis = LightingStage.ORBIT_DURATION_MILLIS,
                    staticYaw = LightingStage.STATIC_YAW,
                    target = orbitTarget,
                    // Keeps an upward drag from carrying the camera under the floor (#3794).
                    maxPolarDegrees = LightingStage.maxOrbitPolarDegrees(
                        orbitRadius,
                        orbitTarget.y,
                        LIGHTING_ORBIT_ELEVATION_DEGREES,
                    ),
                ),
            ) {
                // ── Reflections and fog, on whichever rig is up ──────────────────────────────
                if (probeEnabled && probeEnvironment != null) {
                    ReflectionProbeNode(
                        filamentScene = scene,
                        environment = probeEnvironment,
                        position = Position(0f, 0f, 0f),
                        radius = probeZone,
                        cameraPosition = cameraPosition,
                    )
                }
                if (fogEnabled) {
                    FogNode(
                        view = view,
                        enabled = true,
                        density = fogDensity,
                        color = fogColor.color,
                    )
                }

                // ── The stage ────────────────────────────────────────────────────────────────
                // Mount exactly one ground receiver at `FLOOR_TOP` so coplanar surfaces never
                // fight: a solid floor under volumetric fog, soft ContactShadow in Image mode, or
                // transparent ShadowGround catching the directional key / sun shadow.
                if (fogEnabled) {
                    LightingStageFloor(isDark = isDark, receiveShadows = activeStage.rig != LightingRig.Image)
                } else {
                    when (activeStage.rig) {
                        LightingRig.Image -> ContactShadow(
                            size = Size(x = heroFootprint * 1.15f, y = 0f, z = heroFootprint * 1.15f),
                            context = ContactShadowContext.Floor,
                            intensity = if (isDark) 0.44f else 0.34f,
                            position = Position(y = LightingStage.FLOOR_TOP + 0.001f),
                        )
                        LightingRig.Studio, LightingRig.Sun -> ShadowGround(
                            size = Size(x = 6f, y = 0f, z = 6f),
                            position = Position(y = LightingStage.FLOOR_TOP),
                            shadowIntensity = if (isDark) 0.44f else 0.40f,
                        )
                    }
                }
                heroInstance?.let { instance ->
                    // Centre before rotating: an off-origin GLB must turn about its own bounds,
                    // not swing out of frame around its authored pivot.
                    Node(
                        position = Position(y = heroCenterY),
                        rotation = Rotation(y = LightingStage.HERO_YAW_DEGREES),
                    ) {
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = LightingStage.HERO_UNITS,
                            centerOrigin = Position(),
                            apply = { isShadowCaster = true },
                        )
                    }
                }
                // ── The rig ──────────────────────────────────────────────────────────────────
                when (activeStage.rig) {
                    // The environment is the rig. It casts no shadow: the contact under the subject
                    // is ambient occlusion.
                    LightingRig.Image -> Unit

                    LightingRig.Studio -> {
                        // Directional key light casts a real DPCF shadow onto transparent
                        // ShadowGround (Filament's shadowMultiplier samples directional shadows)
                        // while raking dramatically across the watch bezel and dial.
                        LightNode(
                            type = LightManager.Type.DIRECTIONAL,
                            intensity = keyIntensity * STUDIO_KEY_LUX_PER_CD,
                            direction = LightingStage.aimAtStage(keyPosition),
                            color = colorOf(keyColor.r, keyColor.g, keyColor.b),
                            apply = {
                                // The only shadow caster: two would give two competing shadows.
                                castShadows(true)
                            },
                        )
                        if (fillEnabled) {
                            LightNode(
                                type = LightManager.Type.POINT,
                                intensity = keyIntensity * LightingStage.FILL_RATIO,
                                position = fillPosition,
                                color = FILL_COLOR,
                                apply = { falloff(RIG_FALLOFF) },
                            )
                        }
                        if (rimEnabled) {
                            LightNode(
                                type = LightManager.Type.FOCUSED_SPOT,
                                intensity = keyIntensity * LightingStage.RIM_RATIO,
                                direction = LightingStage.aimAtStage(rimPosition),
                                position = rimPosition,
                                color = RIM_COLOR,
                                apply = {
                                    spotLightCone(RIM_CONE_INNER, RIM_CONE_OUTER)
                                    falloff(RIG_FALLOFF)
                                },
                            )
                        }
                    }

                    LightingRig.Sun -> DynamicSkyNode(
                        timeOfDay = activeStage.hour,
                        turbidity = haze,
                        sunIntensity = LightingStage.SUN_INTENSITY,
                    )
                }
            }
            LoadingScrim(
                loading = heroInstance == null,
                label = stringResource(R.string.demo_lighting_loading),
            )
        }
    }
}

/**
 * Settings sheet controls for [LightingDemo], kept below the `SceneView` lighting block so readers
 * opening the file to learn SceneView lighting reach the stage and rigs first.
 */
@Composable
private fun LightingSettingsControls(
    rig: LightingRig,
    onSelectRig: (LightingRig) -> Unit,
    environmentOption: LightingStage.EnvironmentOption,
    lightingPending: Boolean,
    lightingFailed: Boolean,
    onEnvironmentOptionChange: (LightingStage.EnvironmentOption) -> Unit,
    imageIblIntensity: Float,
    onImageIblIntensityChange: (Float) -> Unit,
    environmentRotation: Float,
    onEnvironmentRotationChange: (Float) -> Unit,
    showSky: Boolean,
    onShowSkyChange: (Boolean) -> Unit,
    keyAzimuth: Float,
    onKeyAzimuthChange: (Float) -> Unit,
    keyIntensity: Float,
    onKeyIntensityChange: (Float) -> Unit,
    keyColor: LightingStage.LightColor,
    onKeyColorChange: (LightingStage.LightColor) -> Unit,
    fillEnabled: Boolean,
    onFillEnabledChange: (Boolean) -> Unit,
    rimEnabled: Boolean,
    onRimEnabledChange: (Boolean) -> Unit,
    hour: Float,
    onHourChange: (Float) -> Unit,
    haze: Float,
    onHazeChange: (Float) -> Unit,
    timeFormat: java.text.DateFormat,
    lightingStrings: io.github.sceneview.demo.common.DemoStrings,
    exposure: Float,
    onExposureChange: (Float) -> Unit,
    probeEnabled: Boolean,
    onProbeEnabledChange: (Boolean) -> Unit,
    probeZone: Float,
    onProbeZoneChange: (Float) -> Unit,
    ssaoEnabled: Boolean,
    onSsaoEnabledChange: (Boolean) -> Unit,
    fogEnabled: Boolean,
    onFogEnabledChange: (Boolean) -> Unit,
    fogDensity: Float,
    onFogDensityChange: (Float) -> Unit,
    fogColor: LightingStage.FogColor,
    onFogColorChange: (LightingStage.FogColor) -> Unit,
    msaaEnabled: Boolean,
    onMsaaEnabledChange: (Boolean) -> Unit,
    fxaaEnabled: Boolean,
    onFxaaEnabledChange: (Boolean) -> Unit,
    ditheringEnabled: Boolean,
    onDitheringEnabledChange: (Boolean) -> Unit,
) {
    RigSelector(rig, onSelectRig)
    Text(
        text = stringResource(rig.explainerRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))

    when (rig) {
        LightingRig.Image -> {
            Text(
                stringResource(R.string.demo_lighting_environment),
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            EnvironmentSwatches(
                selected = environmentOption,
                loading = lightingPending,
                onSelect = onEnvironmentOptionChange,
            )
            if (lightingFailed) Text(
                stringResource(R.string.demo_lighting_environment_failed), color = MaterialTheme.colorScheme.error,
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_ibl_intensity),
                value = imageIblIntensity,
                onValueChange = onImageIblIntensityChange,
                valueRange = LightingStage.IBL_INTENSITY_MIN..LightingStage.IBL_INTENSITY_MAX,
                decimals = 0,
                unit = "lux",
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_rotation),
                value = environmentRotation,
                onValueChange = onEnvironmentRotationChange,
                valueRange = 0f..360f,
                decimals = 0,
                unit = "°",
                enabled = !showSky,
            )
            HintText(stringResource(R.string.demo_lighting_rotation_hint))
            SwitchRow(
                label = stringResource(R.string.demo_lighting_sky),
                checked = showSky,
                onCheckedChange = onShowSkyChange,
            )
        }

        LightingRig.Studio -> {
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_key_angle),
                value = keyAzimuth,
                onValueChange = onKeyAzimuthChange,
                valueRange = 0f..360f,
                decimals = 0,
                unit = "°",
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_key_intensity),
                value = keyIntensity,
                onValueChange = onKeyIntensityChange,
                valueRange = LightingStage.KEY_INTENSITY_MIN..LightingStage.KEY_INTENSITY_MAX,
                decimals = 0,
                unit = "cd",
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            Text(
                stringResource(R.string.demo_lighting_key_color),
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            KeyColorSwatches(selected = keyColor, onSelect = onKeyColorChange)
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            SwitchRow(
                label = stringResource(R.string.demo_lighting_fill),
                checked = fillEnabled,
                onCheckedChange = onFillEnabledChange,
            )
            SwitchRow(
                label = stringResource(R.string.demo_lighting_rim),
                checked = rimEnabled,
                onCheckedChange = onRimEnabledChange,
            )
        }

        LightingRig.Sun -> {
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_time_of_day),
                value = hour,
                onValueChange = onHourChange,
                valueRange = 0f..24f,
                valueText = "${formatSolarTime(hour, timeFormat)} · ${LightingStage.periodLabel(hour, lightingStrings)}",
            )
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            LabeledSlider(
                label = stringResource(R.string.demo_lighting_haze),
                value = haze,
                onValueChange = onHazeChange,
                valueRange = 1f..10f,
                decimals = 1,
            )
        }
    }

    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
    LabeledSlider(
        label = stringResource(R.string.demo_lighting_exposure),
        value = exposure,
        onValueChange = onExposureChange,
        valueRange = LightingStage.EXPOSURE_MIN..LightingStage.EXPOSURE_MAX,
        decimals = 2,
    )

    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
    SectionHeader(stringResource(R.string.demo_lighting_section_reflections))
    HintText(stringResource(R.string.demo_lighting_probe_hint))
    SwitchRow(
        label = stringResource(R.string.demo_lighting_probe),
        checked = probeEnabled,
        onCheckedChange = onProbeEnabledChange,
    )
    LabeledSlider(
        label = stringResource(R.string.demo_lighting_probe_zone),
        value = probeZone,
        onValueChange = onProbeZoneChange,
        valueRange = LightingStage.PROBE_ZONE_MIN..LightingStage.PROBE_ZONE_MAX,
        valueText = formatMeasureLength(probeZone, LocalLocale.current.platformLocale),
        enabled = probeEnabled,
    )

    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
    SectionHeader(stringResource(R.string.demo_lighting_section_frame))
    HintText(stringResource(R.string.demo_lighting_ssao_hint))
    SwitchRow(
        label = stringResource(R.string.demo_lighting_ssao),
        checked = ssaoEnabled,
        onCheckedChange = onSsaoEnabledChange,
    )
    SwitchRow(
        label = stringResource(R.string.demo_lighting_fog),
        checked = fogEnabled,
        onCheckedChange = onFogEnabledChange,
    )
    LabeledSlider(
        label = stringResource(R.string.demo_lighting_fog_density),
        value = fogDensity,
        onValueChange = onFogDensityChange,
        valueRange = 0f..FOG_DENSITY_MAX,
        decimals = 2,
        enabled = fogEnabled,
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
        LightingStage.fogColors.forEach { option ->
            FilterChip(
                selected = fogColor == option,
                onClick = { onFogColorChange(option) },
                label = { Text(stringResource(option.label)) },
                enabled = fogEnabled,
            )
        }
    }
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    SwitchRow(
        label = stringResource(R.string.demo_lighting_msaa),
        checked = msaaEnabled,
        onCheckedChange = onMsaaEnabledChange,
    )
    SwitchRow(
        label = stringResource(R.string.demo_lighting_fxaa),
        checked = fxaaEnabled,
        onCheckedChange = onFxaaEnabledChange,
    )
    SwitchRow(
        label = stringResource(R.string.demo_lighting_dithering),
        checked = ditheringEnabled,
        onCheckedChange = onDitheringEnabledChange,
    )
}

/**
 * Declaration order is the segmented-button order, and
 * [io.github.sceneview.demo.DeepLinkRouter.ALIAS_INITIAL_TAB] indexes into it — `environment` = 0,
 * `movable-light` = 1, `dynamic-sky` = 2. Append, never reorder, or a retired deep link lands on
 * the wrong rig.
 */
internal enum class LightingRig(
    @StringRes val labelRes: Int,
    @StringRes val explainerRes: Int,
    val analyticsMode: String,
    /** The recipe lights with an HDR file: no recipe has the studio lights or the moving sun. */
    val code: DemoModeCode,
) {
    Image(
        R.string.demo_lighting_rig_image, R.string.demo_lighting_rig_image_explainer, "image",
        DemoModeCode("environment-lighting"),
    ),
    Studio(
        R.string.demo_lighting_rig_studio, R.string.demo_lighting_rig_studio_explainer, "studio",
        DemoModeCode(recipe = null),
    ),
    Sun(
        R.string.demo_lighting_rig_sun, R.string.demo_lighting_rig_sun_explainer, "sun",
        DemoModeCode(recipe = null),
    ),
}

@Composable
private fun RigSelector(current: LightingRig, onRigChange: (LightingRig) -> Unit) {
    ConnectedChoiceRow(
        options = LightingRig.entries,
        selected = current,
        onSelect = onRigChange,
        label = { stringResource(it.labelRes) },
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
}

/**
 * Direct on-stage rig switcher (`Image | Studio | Sun`) floating in frosted glass above the dock
 * so first-time visitors can compare all three lighting rigs in one tap without opening Settings.
 */
@Composable
private fun OnStageRigPill(current: LightingRig, loading: Boolean, onSelect: (LightingRig) -> Unit) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Row(
        modifier = Modifier
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(SceneViewTokens.Space.xs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightingRig.entries.forEach { option ->
            val selected = option == current
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(shape)
                    .then(
                        if (selected) Modifier.background(chrome.accent) else Modifier,
                    )
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    )
                    .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.xs),
                contentAlignment = Alignment.Center,
            ) {
                if (selected && loading) androidx.compose.material3.CircularProgressIndicator(
                    Modifier.size(16.dp), color = chrome.onAccent, strokeWidth = 2.dp,
                ) else Text(
                    text = stringResource(option.labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else chrome.onGlass,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The visual environment picker: a vertical sky-over-ground gradient per environment, which is
 * how the eye tells a sunset from an overcast without reading a word.
 */
@Composable
private fun EnvironmentSwatches(
    selected: LightingStage.EnvironmentOption,
    loading: Boolean,
    onSelect: (LightingStage.EnvironmentOption) -> Unit,
) {
    // Seven 34 dp circles plus gaps overflow the sheet on the narrowest phones, and a clipped
    // swatch is an environment the user cannot reach — so the row scrolls rather than truncates.
    ScrollingRow(Modifier.selectableGroup()) {
        LightingStage.environments.forEach { option ->
            val sky = Brush.verticalGradient(listOf(option.swatchTop, option.swatchBottom))
            Swatch(sky, stringResource(option.label), option == selected, loading) { onSelect(option) }
        }
    }
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
    HintText(stringResource(selected.label))
}

@Composable
private fun KeyColorSwatches(
    selected: LightingStage.LightColor,
    onSelect: (LightingStage.LightColor) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
    ) {
        LightingStage.keyColors.forEach { option ->
            Swatch(SolidColor(option.swatch), stringResource(option.label), option == selected) { onSelect(option) }
        }
    }
}

/** One round choice of a colour or a sky, ringed in the accent when it is the one [selected]. */
@Composable
private fun Swatch(fill: Brush, label: String, selected: Boolean, loading: Boolean = false, onClick: () -> Unit) {
    val ring = if (selected) {
        Modifier.border(SWATCH_SELECTED_BORDER, MaterialTheme.colorScheme.primary, CircleShape)
    } else {
        Modifier.border(SWATCH_BORDER, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    }
    Box(
        modifier = Modifier
            .size(SWATCH_SIZE)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .then(ring)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (selected && loading) androidx.compose.material3.CircularProgressIndicator(
            Modifier.size(20.dp), strokeWidth = 2.dp,
        )
    }
}

/**
 * A label + switch row that is toggleable as a whole — tapping the words flips the state, and
 * UiAutomator finds one clickable ancestor instead of hunting the thumb. [hint] is a second,
 * smaller line under the label.
 */
@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hint == null) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
        } else {
            Column(Modifier.weight(1f).padding(end = SceneViewTokens.Space.md)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                HintText(hint)
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
private fun SectionHeader(text: String) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
}

/** The small, quiet line that explains the controls around it. */
@Composable
internal fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A line of choices, chips or swatches, that scrolls sideways when they do not all fit. */
@Composable
internal fun ScrollingRow(modifier: Modifier = Modifier, choices: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).then(modifier),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        content = choices,
    )
}

/** Low hero elevation for Lighting's dial-forward framing (independent of ProductConfigurator). */
private const val LIGHTING_ORBIT_ELEVATION_DEGREES = 13f

/** Share of the free viewport the watch occupies in portrait, landscape and fullscreen. */
private const val LIGHTING_FRAME_FILL = 0.88f

/** Front-left 16° off camera: illuminates the -30° watch dial directly while casting a crisp shadow back-right. */
private const val DEFAULT_KEY_AZIMUTH = -16f

/**
 * The hour the Sun rig opens on: inside the Golden hour bucket, so the pill, the sky and the light
 * agree, and early enough for the sun to outshine the sunset HDR. An hour later it hardly stands out.
 */
private const val DEFAULT_HOUR = 16.5f

private const val DEFAULT_HAZE = 2.5f

private const val DEFAULT_FOG_DENSITY = 0.12f
private const val FOG_DENSITY_MAX = 0.6f

/** Ambient floor under the studio rig, lux. Low enough for crisp modelling while keeping dial hands legible. */
private const val STUDIO_IBL_INTENSITY = 3_400f

/** Converts the studio key slider (cd at RIG_RADIUS) to directional lux for crisp watch-face illumination. */
private const val STUDIO_KEY_LUX_PER_CD = 0.90f

/** The sun rig keeps a fuller ambient: an outdoor sky *is* a big source. */
private const val SUN_IBL_INTENSITY = 14_000f

private const val RIM_CONE_INNER = 0.20f    // ≈ 11°
private const val RIM_CONE_OUTER = 0.42f    // ≈ 24°

/** Attenuation radius for every rig light — comfortably past the far edge of the stage. */
private const val RIG_FALLOFF = 6f

// Fill is cool and rim is cold-white: the two conventions that keep a three-point rig readable
// whatever colour the key is gelled.
private val FILL_COLOR = colorOf(0.62f, 0.72f, 0.92f)
private val RIM_COLOR = colorOf(0.86f, 0.92f, 1f)

/** Swatch geometry. 34 dp inside a 48 dp row keeps the touch target legal without a grid. */
private val SWATCH_SIZE = 34.dp
private val SWATCH_BORDER = 1.dp
private val SWATCH_SELECTED_BORDER = 3.dp
