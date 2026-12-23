package io.github.sceneview.demo.common.placement

import android.os.SystemClock
import io.github.sceneview.demo.common.demoStrings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.google.android.filament.Engine
import com.google.ar.core.*
import com.google.ar.core.exceptions.FatalException
import com.google.ar.core.exceptions.NotYetAvailableException
import io.github.sceneview.ar.*
import io.github.sceneview.ar.arcore.configure
import io.github.sceneview.demo.ar.onCameraStartupTimeout
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.*
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStatusCard
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.demos.internal.DepthOcclusionCopy
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.PeopleOcclusion
import io.github.sceneview.demo.demos.internal.PeopleOcclusionStatus
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.haptic.rememberHapticFeedback
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** The comparison owns rendering controls; the SDK owns the single, grounded subject. */
@Composable
internal fun ARFeatureComparison(feature: PlacementFeature, onBack: () -> Unit) {
    var restart by remember { mutableIntStateOf(0) }
    key(restart) { FeatureComparisonSession(feature, onBack, onRestart = { restart++ }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeatureComparisonSession(feature: PlacementFeature, onBack: () -> Unit, onRestart: () -> Unit) {
    val depthOcclusionCopy = DepthOcclusionCopy(demoStrings())
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val stream = rememberARCameraStream(materialLoader)
    val state = rememberAutoPlacementState()
    // Occlusion can hide the entire subject behind real geometry on an estimated floor.
    if (feature == PlacementFeature.DEPTH || feature == PlacementFeature.PEOPLE) {
        SideEffect { state.estimatedFallbackMillis = null }
    }
    val control = remember { FeatureComparisonControl(feature != PlacementFeature.STABILIZATION) }
    val haptic = rememberHapticFeedback()
    val playback = rememberArPlaybackDataset()
    var session by remember { mutableStateOf<Session?>(null) }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var cameraFailed by remember { mutableStateOf(false) }
    var startupTimedOut by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf<ModelInstance?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var show3D by remember { mutableStateOf(false) }
    var effectFailed by remember { mutableStateOf(false) }
    var invalidMove by remember { mutableStateOf(false) }
    var hintShown by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }
    var hadPlacement by remember { mutableStateOf(false) }
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    // People: what the occlusion is doing right now (#4649). Written only when it changes.
    var peopleStatus by remember { mutableStateOf(PeopleOcclusionStatus.Starting) }
    val guidance = rememberArGuidanceState(state, trackingFailureReason = trackingFailure)

    LaunchedEffect(retry) {
        val ticket = state.selectModel()
        loadFailed = false
        val loaded = try { modelLoader.loadModelInstance(DemoMath.PLACEMENT_SUBJECT_ASSET) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        if (!state.acceptsAsset(ticket)) {
            loaded?.let { modelLoader.destroyModel(it.model) }
        } else {
            model = loaded
            loadFailed = loaded == null
        }
    }
    DisposableEffect(model) { val owned = model; onDispose { owned?.let { modelLoader.destroyModel(it.model) } } }
    // Placement, selection, snap, limits, invalid moves and tracking: the SDK's opt-in haptics.
    ARHapticFeedback(state, haptic)
    LaunchedEffect(state.hasPlacement) {
        if (state.hasPlacement && !hadPlacement && !hintShown) { hintShown = true; showHint = true }
        hadPlacement = state.hasPlacement
    }
    LaunchedEffect(showHint) { if (showHint) { delay(PLACEMENT_GESTURE_HINT_MS); showHint = false } }
    LaunchedEffect(state.phase) {
        if (state.phase == PlacementPhase.ADJUSTING) showHint = false
        if (state.phase != PlacementPhase.PLACED && state.phase != PlacementPhase.ADJUSTING) invalidMove = false
    }
    LaunchedEffect(cameraReady, cameraFailed, availability, control.supported, playback) {
        val awaitingFirstFrame = !cameraReady && !cameraFailed
        if (awaitingFirstFrame && control.supported != false && availability == null) {
            delay(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS)
            if (state.onCameraStartupTimeout(replaying = playback != null)) {
                startupTimedOut = true
                cameraFailed = true
            }
        }
    }
    // Depth/semantics acquisition remains configured. These setters safely swap the
    // existing Filament material, including while a depth upload is in flight.
    SideEffect {
        state.showsContactShadow = true
        val rendering = control.supported == true && control.enabled
        stream?.isDepthOcclusionEnabled = rendering && feature == PlacementFeature.DEPTH
        stream?.isPersonOcclusionEnabled = rendering && feature == PlacementFeature.PEOPLE
    }
    fun reset() { invalidMove = false; state.resetPlacement(SystemClock.uptimeMillis()) }
    fun toggle() {
        effectFailed = !control.toggle { enabled ->
            if (feature != PlacementFeature.STABILIZATION) true else {
                val active = session
                active != null && runCatching {
                    active.configure { config ->
                        config.imageStabilizationMode = if (enabled) {
                            Config.ImageStabilizationMode.EIS
                        } else {
                            Config.ImageStabilizationMode.OFF
                        }
                    }
                    (active.config.imageStabilizationMode == Config.ImageStabilizationMode.EIS) == enabled
                }.getOrDefault(false)
            }
        }
        if (effectFailed) haptic.error()
    }
    val supported = control.supported == true
    val card = when (state.phase) {
        PlacementPhase.NO_SURFACE -> PlacementCard.NO_SURFACE
        PlacementPhase.RECOVERY_FAILED -> PlacementCard.RECOVERY_FAILED
        else -> null
    }
    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(feature.title), onBack = onBack,
        chromeToggleOnTap = false,
        onReset = ::reset,
        controls = {
            Text(stringResource(feature.explanation))
            Text(stringResource(R.string.ar_scale_preview_size, (state.scaleFactor * 100).toInt()))
            TextButton(onClick = ::reset, enabled = state.hasPlacement) { Text(stringResource(R.string.wall_reset)) }
            if (state.hasPlacement && state.isSelected) {
                val editable = state.phase == PlacementPhase.PLACED
                fun move(x: Float, y: Float) { state.moveBy(x, y) }
                FeatureAdjustment(
                    R.string.wall_dpad_left, R.string.wall_dpad_right, editable,
                    { move(-0.02f, 0f) }, { move(0.02f, 0f) },
                )
                FeatureAdjustment(
                    R.string.ar_adjust_move_closer, R.string.ar_adjust_move_farther, editable,
                    { move(0f, 0.02f) }, { move(0f, -0.02f) },
                )
                FeatureAdjustment(
                    R.string.ar_adjust_rotate_left, R.string.ar_adjust_rotate_right, editable,
                    { state.rotateBy(-2f) }, { state.rotateBy(2f) },
                )
                FeatureAdjustment(
                    R.string.wall_scale_down, R.string.wall_scale_up, editable,
                    { state.scaleTo(state.scaleFactor - 0.1f) },
                    { state.scaleTo(state.scaleFactor + 0.1f) },
                )
            }
        },
        topOverlay = {
            if (supported && feature == PlacementFeature.DEPTH) {
                DemoStatusCard(
                    text = depthOcclusionCopy.stateTitle(control.enabled) + ". " +
                        depthOcclusionCopy.stateConsequence(control.enabled),
                    tone = DemoStatusTone.Guidance,
                    icon = if (control.enabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                )
            }
            val peopleLive = feature == PlacementFeature.PEOPLE && cameraReady && !cameraFailed
            if (supported && peopleLive) {
                PeopleOcclusionStatusCard(if (control.enabled) peopleStatus else PeopleOcclusionStatus.Off)
            }
        },
        bottomOverlay = {
            // Above the dock, like every AR card: in the scene itself the title row would cover it.
            if (startupTimedOut && availability == null) {
                PlacementActionCard(PlacementCard.CAMERA_ERROR, null, {}, ::reset, onRestart)
            }
            if (supported && !cameraFailed) {
                val message = when {
                    loadFailed -> stringResource(R.string.ar_place_model_failed)
                    model == null -> stringResource(R.string.ar_place_loading_model)
                    effectFailed -> stringResource(R.string.ar_comparison_failed)
                    card != null -> null
                    // The animated coaching speaks; the pill only adds what it cannot say.
                    guidance.isCoaching -> null
                    invalidMove -> stringResource(R.string.ar_place_keep_on_surface)
                    state.phase == PlacementPhase.SCANNING -> stringResource(R.string.ar_place_move_slowly)
                    state.phase == PlacementPhase.TRACKING_LOST -> stringResource(
                        if (trackingFailure == TrackingFailureReason.INSUFFICIENT_LIGHT) {
                            R.string.ar_place_tracking_paused_low_light
                        } else {
                            R.string.ar_place_tracking_paused
                        },
                    )
                    state.phase == PlacementPhase.RECOVERING -> stringResource(R.string.ar_place_finding_placement)
                    state.phase == PlacementPhase.ADJUSTING ->
                        stringResource(R.string.ar_scale_preview_size, (state.scaleFactor * 100).toInt())
                    showHint -> stringResource(R.string.ar_place_gesture_hint)
                    else -> null
                }
                DemoStatusBanner(message, tone = DemoStatusTone.Guidance)
                if (loadFailed) TextButton(onClick = { retry++ }) { Text(stringResource(R.string.ar_place_try_again)) }
                PlacementActionCard(
                    card,
                    { show3D = true },
                    { state.keepScanning(SystemClock.uptimeMillis()) },
                    ::reset,
                    onRestart,
                )
                val label = if (feature == PlacementFeature.STABILIZATION) {
                    if (control.enabled) R.string.ar_eis_turn_off else R.string.ar_eis_turn_on
                } else if (control.enabled) R.string.ar_occlusion_turn_off else R.string.ar_occlusion_turn_on
                Button(
                    onClick = ::toggle,
                    modifier = Modifier.testTag("ar-comparison-toggle")
                        .heightIn(min = SceneViewTokens.Layout.touchTarget),
                    shape = RoundedCornerShape(SceneViewTokens.Radius.md),
                    colors = ButtonDefaults.buttonColors(containerColor = SceneViewColors.Primary,
                        contentColor = SceneViewTokens.ArOverlay.onScrim),
                ) { Text(stringResource(label)) }
            }
        },
    ) {
        if (control.supported == false) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(SceneViewTokens.Space.lg), verticalArrangement = Arrangement.Center) {
                    Text(
                        stringResource(R.string.ar_comparison_unavailable),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(stringResource(feature.requirement), Modifier.padding(vertical = SceneViewTokens.Space.sm))
                    Button(onClick = { show3D = true }) { Text(stringResource(R.string.ar_place_show_in_3d)) }
                    TextButton(onClick = onBack) { Text(stringResource(R.string.samples_back)) }
                }
            }
        } else {
            AutoPlacementScene(
                assetReady = model != null && supported,
                // This screen draws the coaching below, with its own cue rules.
                coaching = false,
                state = state, engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
                modifier = Modifier.fillMaxSize(), cameraStream = stream, playbackDataset = playback,
                lifecycle = rememberHostLifecycle(),
                sessionConfiguration = { active, config ->
                    config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                    if (feature.isSupported(active)) {
                        when (feature) {
                            PlacementFeature.DEPTH -> config.depthMode = Config.DepthMode.AUTOMATIC
                            PlacementFeature.PEOPLE -> {
                                config.depthMode = Config.DepthMode.AUTOMATIC
                                config.semanticMode = Config.SemanticMode.ENABLED
                            }
                            PlacementFeature.STABILIZATION ->
                                config.imageStabilizationMode = Config.ImageStabilizationMode.OFF
                        }
                    }
                },
                onSessionCreated = { active ->
                    session = active
                    control.confirmSupport(feature.isSupported(active) && when (feature) {
                        PlacementFeature.DEPTH -> active.config.depthMode == Config.DepthMode.AUTOMATIC
                        PlacementFeature.PEOPLE ->
                            active.config.semanticMode == Config.SemanticMode.ENABLED &&
                                active.config.depthMode == Config.DepthMode.AUTOMATIC
                        PlacementFeature.STABILIZATION -> true
                    })
                },
                onSessionResumed = {
                    cameraFailed = false
                    startupTimedOut = false
                },
                onSessionUpdated = { _, frame ->
                    cameraReady = true
                    if (feature == PlacementFeature.PEOPLE && supported) {
                        peopleStatus = PeopleOcclusion.status(enabled = true, personFraction = frame.personFraction())
                    }
                },
                onSessionFailed = { cameraFailed = true },
                onSessionFailure = { failure ->
                    if (failure is ARSessionFailure.Fatal) session = null
                },
                onARCoreAvailability = { availability = it },
                onTrackingFailureChanged = { trackingFailure = it },
                // No plane-wide catchers (#4957): the estimated light is often low indoors, and
                // its hard cast shadow spread over each plane's whole rectangle as a jagged dark
                // patch, cut further by the floor's depth noise once occlusion is on. The
                // armchair's soft contact shadow grounds it; the occlusion's ground contact keeps
                // that one whole.
                groundShadows = false,
            ) { result ->
                model?.let { instance ->
                    AutoPlacementModel(result, state, instance,
                        scaleToUnits = DemoMath.PLACEMENT_SUBJECT_SIZE_METRES,
                        assetRotation = DemoMath.placementRotationFor(DemoMath.PLACEMENT_SUBJECT_ASSET),
                        onInvalidMove = { invalidMove = it })
                }
            }
            // Silent while a card explains that AR could not start (#3986).
            ARCoachingOverlay(
                guidance = guidance,
                cue = if (!LocalMotionSensorSilent.current && availability == null && !startupTimedOut) guidance.cue else ArGuidanceCue.NONE,
            )
            ARCameraInitScrim(!cameraReady && !cameraFailed, availability)
        }
    }
    if (show3D) {
        PlacementSubjectPreviewSheet(engine, modelLoader, materialLoader, onDismiss = { show3D = false })
    }
}

/**
 * ARCore's share of `PERSON` pixels in this frame, or `null` while Scene Semantics has not
 * produced a frame yet. Not the SDK's `semanticLabelFraction`, which answers 0 in both cases:
 * here "starting" and "nobody in view" are two different sentences.
 */
private fun Frame.personFraction(): Float? = try {
    getSemanticLabelFraction(SemanticLabel.PERSON)
} catch (_: NotYetAvailableException) {
    null
} catch (_: FatalException) {
    // AR_ERROR_FATAL when this session has no semantics: nothing to report but "not yet".
    null
}

/** The live People Occlusion status over the camera (#4649): never a silent armchair over a person. */
@Composable
private fun PeopleOcclusionStatusCard(status: PeopleOcclusionStatus) {
    val (text, tone, icon) = when (status) {
        PeopleOcclusionStatus.Off ->
            Triple(R.string.ar_people_status_off, DemoStatusTone.Guidance, Icons.Filled.VisibilityOff)
        PeopleOcclusionStatus.Starting ->
            Triple(R.string.ar_people_status_starting, DemoStatusTone.Progress, null)
        PeopleOcclusionStatus.Searching ->
            Triple(R.string.ar_people_status_searching, DemoStatusTone.Guidance, Icons.Filled.PersonSearch)
        PeopleOcclusionStatus.Detected ->
            Triple(R.string.ar_people_status_detected, DemoStatusTone.Progress, Icons.Filled.Person)
    }
    DemoStatusCard(stringResource(text), tone = tone, icon = icon)
}

/** "View in 3D" for the feature comparisons: the armchair in the shared studio preview (#3884). */
@Composable
internal fun PlacementSubjectPreviewSheet(
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    onDismiss: () -> Unit,
) {
    // Separate instance: one Filament entity must never belong to two scenes.
    val preview = rememberModelInstance(modelLoader, DemoMath.PLACEMENT_SUBJECT_ASSET)
    PlacementPreviewSheet(
        title = stringResource(R.string.ar_place_real_size),
        subjectExtent = remember(preview) { preview?.extentScaledTo(DemoMath.PLACEMENT_SUBJECT_SIZE_METRES) },
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        onDismiss = onDismiss,
    ) {
        preview?.let {
            ModelNode(
                it,
                scaleToUnits = DemoMath.PLACEMENT_SUBJECT_SIZE_METRES,
                rotation = DemoMath.placementRotationFor(DemoMath.PLACEMENT_SUBJECT_ASSET),
            )
        }
    }
}

@Composable
private fun FeatureAdjustment(
    decreaseLabel: Int,
    increaseLabel: Int,
    enabled: Boolean,
    decrease: () -> Unit,
    increase: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs)) {
        OutlinedButton(onClick = decrease, enabled = enabled) { Text(stringResource(decreaseLabel)) }
        OutlinedButton(onClick = increase, enabled = enabled) { Text(stringResource(increaseLabel)) }
    }
}
