package io.github.sceneview.demo.demos

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.google.android.filament.Engine
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneScope
import io.github.sceneview.ar.*
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.placement.PLACEMENT_GESTURE_HINT_MS
import io.github.sceneview.demo.common.placement.PlacementActionCard
import io.github.sceneview.demo.common.placement.PlacementCard
import io.github.sceneview.demo.common.placement.PlacementModel
import io.github.sceneview.demo.common.placement.PlacementPreviewSheet
import io.github.sceneview.demo.common.placement.PlacementStatusPill
import io.github.sceneview.demo.common.placement.ShowroomModelTitle
import io.github.sceneview.demo.common.placement.placementTitle
import io.github.sceneview.demo.common.placement.extentScaledTo
import io.github.sceneview.demo.common.placement.rememberPlacementModelLoadState
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.node.CubeNode as CubeNodeImpl
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay
import java.io.File

/** One TV, automatically placed on the first usable wall. The SDK owns all placement decisions. */
@Composable
fun WallPlacementDemo(onBack: () -> Unit, playbackDataset: File? = rememberArPlaybackDataset()) {
    RestartableWallPlacement(onBack, playbackDataset, model = null)
}

@Composable
internal fun WallPlacementForModel(model: PlacementModel, onBack: () -> Unit) {
    RestartableWallPlacement(onBack, rememberArPlaybackDataset(), model)
}

@Composable
private fun RestartableWallPlacement(onBack: () -> Unit, playbackDataset: File?, model: PlacementModel?) {
    var sessionKey by remember { mutableIntStateOf(0) }
    key(sessionKey) {
        WallPlacementExperience(onBack, playbackDataset, model, onRestart = { sessionKey++ })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WallPlacementExperience(
    onBack: () -> Unit,
    playbackDataset: File?,
    model: PlacementModel?,
    onRestart: () -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val state = rememberAutoPlacementState()
    val modelLoad = rememberPlacementModelLoadState(modelLoader, model)
    val instance = (modelLoad as? ModelLoadState.Ready)?.instance
    val assetReady = model == null || instance != null
    val scaleLabel = if (model?.sizeIsMeasured == true) {
        R.string.ar_scale_actual_size_percent
    } else {
        R.string.ar_scale_preview_size
    }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    // The scene draws the wall coaching card itself, and the card now says why no wall has
    // come up (a plain wall, too dark, too fast, or a long search: #4070). The pill only has to
    // know when to step aside, so it reads the same state with the same tracking reason.
    val guidance = rememberArGuidanceState(state, PlacementSurface.WALL, trackingFailureReason = trackingFailure)
    var invalidMove by remember { mutableStateOf(false) }
    var show3D by remember { mutableStateOf(false) }
    var hintShown by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }
    var hadPlacement by remember { mutableStateOf(false) }

    // Placement, selection, snap, limits, invalid moves and tracking: the SDK's opt-in haptics.
    ARHapticFeedback(state)
    LaunchedEffect(state.hasPlacement) {
        if (state.hasPlacement && !hadPlacement && !hintShown) { hintShown = true; showHint = true }
        hadPlacement = state.hasPlacement
    }
    LaunchedEffect(showHint) {
        if (showHint) { delay(PLACEMENT_GESTURE_HINT_MS); showHint = false }
    }
    LaunchedEffect(state.phase) {
        if (state.phase == PlacementPhase.ADJUSTING) showHint = false
        if (state.phase != PlacementPhase.PLACED && state.phase != PlacementPhase.ADJUSTING) invalidMove = false
    }
    LaunchedEffect(state.phase, availability) {
        if (state.phase == PlacementPhase.INITIALIZING && availability == null) {
            delay(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS)
            state.cameraFailed()
        }
    }
    fun reset() {
        invalidMove = false
        state.resetPlacement(SystemClock.uptimeMillis())
    }
    fun move(x: Float, y: Float) { state.moveBy(x, y) }
    val card = when (state.phase) {
        PlacementPhase.NO_SURFACE -> PlacementCard.NO_SURFACE
        PlacementPhase.RECOVERY_FAILED -> PlacementCard.RECOVERY_FAILED
        // CAMERA_ERROR is raised only when AR never started, which is exactly when the SDK
        // already shows its own full-screen "Couldn't start AR" retry. A second card here
        // stacked two competing "Try again" buttons. iOS leaves this to ARExperienceContainer.
        else -> null
    }
    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(if (model == null) R.string.wall_title else R.string.demo_ar_placement_title),
        onBack = onBack,
        controls = {
            if (model == null) {
                Text(stringResource(R.string.wall_preview_size), style = MaterialTheme.typography.bodyMedium)
            } else {
                ShowroomModelTitle(model)
            }
            Text(stringResource(scaleLabel, (state.scaleFactor * 100).toInt()))
            TextButton(onClick = ::reset, enabled = state.hasPlacement) {
                Text(stringResource(R.string.wall_reset))
            }
            TextButton(onClick = { show3D = true }, enabled = assetReady) {
                Text(stringResource(R.string.ar_place_show_in_3d))
            }
            if (state.hasPlacement && state.isSelected) {
                val enabled = state.phase == PlacementPhase.PLACED
                // Sheet-only accessibility alternatives; never a default D-pad over the camera.
                WallAdjustment(R.string.wall_dpad_left, R.string.wall_dpad_right, enabled,
                    { move(-0.02f, 0f) }, { move(0.02f, 0f) })
                WallAdjustment(R.string.wall_dpad_down, R.string.wall_dpad_up, enabled,
                    { move(0f, -0.02f) }, { move(0f, 0.02f) })
                // The pivot turns about its +Y, which on a wall is the normal facing the room
                // (#3741): a negative angle is clockwise as seen from the room, a positive one
                // counter-clockwise.
                WallAdjustment(R.string.wall_dpad_rotate_clockwise, R.string.wall_dpad_rotate_counterclockwise,
                    enabled, { state.rotateBy(-2f) }, { state.rotateBy(2f) })
                WallAdjustment(R.string.wall_scale_down, R.string.wall_scale_up, enabled,
                    { state.scaleTo(state.scaleFactor - 0.1f) }, { state.scaleTo(state.scaleFactor + 0.1f) })
            }
        },
        bottomOverlay = {
            val text = when {
                modelLoad is ModelLoadState.Failed -> stringResource(R.string.ar_place_model_failed)
                !assetReady -> stringResource(R.string.ar_place_loading_model)
                card != null -> null
                // One voice at a time: the coaching card names the reason and its fix itself.
                guidance.isCoaching -> null
                invalidMove -> stringResource(R.string.ar_place_keep_on_surface)
                else -> when (state.phase) {
                    PlacementPhase.SCANNING -> stringResource(R.string.wall_phase_scanning)
                    PlacementPhase.TRACKING_LOST -> stringResource(
                        if (trackingFailure == TrackingFailureReason.INSUFFICIENT_LIGHT) {
                            R.string.ar_place_tracking_paused_low_light
                        } else {
                            R.string.ar_place_tracking_paused
                        },
                    )
                    PlacementPhase.RECOVERING -> stringResource(R.string.ar_place_finding_placement)
                    PlacementPhase.PLACED -> if (showHint) stringResource(R.string.ar_place_gesture_hint) else null
                    PlacementPhase.ADJUSTING ->
                        stringResource(
                            scaleLabel,
                            (state.scaleFactor * 100).toInt(),
                        )
                    else -> null
                }
            }
            DemoStatusBanner(text, tone = DemoStatusTone.Guidance)
            if (model != null) {
                PlacementStatusPill(
                    model,
                    visible = card == null && assetReady && state.phase != PlacementPhase.CAMERA_ERROR,
                )
            }
            PlacementActionCard(card, { show3D = assetReady },
                { state.keepScanning(SystemClock.uptimeMillis()) }, ::reset, onRestart,
                surface = PlacementSurface.WALL)
        },
    ) {
        AutoPlacementScene(
            coaching = !LocalMotionSensorSilent.current,
            assetReady = assetReady,
            modifier = Modifier.fillMaxSize(),
            state = state,
            lifecycle = rememberHostLifecycle(),
            surface = PlacementSurface.WALL,
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            // No synthetic wall shadow. See the documented renderer parity limitation.
            groundShadows = false,
            coachingContentPadding = PaddingValues(bottom = LocalDemoChromeBottomInset.current),
            playbackDataset = playbackDataset,
            onARCoreAvailability = { availability = it },
            onTrackingFailureChanged = { trackingFailure = it },
        ) { placement ->
            if (model == null) {
                AutoPlacementNode(placement, state,
                    onInvalidMove = { invalidMove = it },
                ) { opacity -> WallTV(opacity) }
            } else if (instance != null) {
                AutoPlacementModel(
                    placement = placement,
                    state = state,
                    modelInstance = instance,
                    size = if (model.sizeIsMeasured) {
                        PlacementSize.RealWorld
                    } else {
                        PlacementSize.FitInto(model.realWorldSizeMeters)
                    },
                    assetRotation = DemoMath.placementRotationFor(model.assetLocation),
                    onInvalidMove = { invalidMove = it },
                )
            }
        }
        // Keyed on the first camera frame, not on INITIALIZING: untracked start-up frames
        // already show the camera, and the coaching overlay speaks over them.
        ARCameraInitScrim(state.phase == PlacementPhase.INITIALIZING && !state.hasCameraFrame, availability)
    }
    if (show3D) {
        if (model == null) {
            WallTvPreviewSheet(engine, modelLoader, materialLoader, onDismiss = { show3D = false })
        } else {
            // Each scene owns a different instance; the AR anchor still owns its model's entities.
            val previewLoad = rememberPlacementModelLoadState(modelLoader, model)
            val previewInstance = (previewLoad as? ModelLoadState.Ready)?.instance
            PlacementPreviewSheet(
                title = placementTitle(model),
                subjectExtent = remember(previewInstance) { previewInstance?.extentScaledTo(1f) },
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                onDismiss = { show3D = false },
            ) {
                previewInstance?.let {
                    Node(rotation = DemoMath.placementRotationFor(model.assetLocation)) {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = 1f,
                            centerOrigin = Position(0f),
                            autoAnimate = false,
                        )
                    }
                }
            }
        }
    }
}

/** Vertical button layout keeps every adjustment readable at large text sizes. */
@Composable
private fun WallAdjustment(decreaseLabel: Int, increaseLabel: Int, enabled: Boolean,
                           decrease: () -> Unit, increase: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs)) {
        OutlinedButton(onClick = decrease, enabled = enabled) { Text(stringResource(decreaseLabel)) }
        OutlinedButton(onClick = increase, enabled = enabled) { Text(stringResource(increaseLabel)) }
    }
}

/** The TV as authored, in metres, before [WALL_TV_SCALE]: same geometry as iOS `makeWallTV`. */
private val TV_BODY = Size(1.26f, 0.74f, 0.04f)
private val TV_SCREEN = Size(1.20f, 0.68f, 0.01f)

/** The screen's centre, proud of the body's front face (z = 0.04) by half its own depth. */
private const val TV_SCREEN_CENTER_Z = 0.045f

/** Brings the authored 1.26 m TV to the demo's 0.3 m preview size, not a 55-inch claim. */
private const val WALL_TV_SCALE = 0.3f / 1.26f

/** The TV as drawn: width, height and depth in metres, screen included. */
internal val wallTvExtent: Size = Size(
    TV_BODY.x * WALL_TV_SCALE,
    TV_BODY.y * WALL_TV_SCALE,
    (TV_SCREEN_CENTER_Z + TV_SCREEN.z / 2f) * WALL_TV_SCALE,
)

/**
 * "View in 3D": the TV in the shared studio preview (#3864, #3884).
 *
 * The TV is near-black on purpose, like a real one and like iOS: the studio room is the backdrop
 * it reads against and the reflection that makes the glossy screen look like a screen. It is not
 * selectable here, so a drag that starts on it orbits the camera.
 */
@Composable
internal fun WallTvPreviewSheet(
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    onDismiss: () -> Unit,
) {
    PlacementPreviewSheet(
        title = stringResource(R.string.wall_preview_size),
        subjectExtent = wallTvExtent,
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        onDismiss = onDismiss,
    ) { WallTV(selectable = false) }
}

/**
 * Same authored geometry/materials as iOS; the base size is a 0.3 m preview, not a 55-inch claim.
 *
 * [selectable] routes a touch on the TV to the placement: in AR its parts are editable so a drag
 * on them reaches `AutoPlacementNode`'s pivot. SceneView never hands a touch on an editable node
 * to the camera, so the orbit-only preview passes `false` (#3884).
 */
@Composable
private fun SceneScope.WallTV(opacity: Float = 1f, selectable: Boolean = true) {
    val body = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF20242A).copy(alpha = 0f), metallic = 0f, roughness = 0.8f)
    }
    val screen = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF06080C).copy(alpha = 0f), metallic = 0f, roughness = 0.15f)
    }
    SideEffect {
        body.setColor(Color(0xFF20242A).copy(alpha = opacity))
        screen.setColor(Color(0xFF06080C).copy(alpha = opacity))
    }
    Node(scale = Scale(WALL_TV_SCALE)) {
        // The whole TV moves and scales as one: only the parent node takes gestures.
        val fixedChild: CubeNodeImpl.() -> Unit = {
            isEditable = selectable
            isPositionEditable = false
            isRotationEditable = false
            isScaleEditable = false
        }
        CubeNode(
            size = TV_BODY,
            position = Position(0f, TV_BODY.y / 2f, TV_BODY.z / 2f),
            materialInstance = body,
            apply = fixedChild,
        )
        CubeNode(
            size = TV_SCREEN,
            position = Position(0f, TV_BODY.y / 2f, TV_SCREEN_CENTER_Z),
            materialInstance = screen,
            apply = fixedChild,
        )
    }
}
