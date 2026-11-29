package io.github.sceneview.demo.demos

import android.os.SystemClock
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.ar.rememberArGuidanceState
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.common.CatalogueProductPill
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.LocalDemoChromeBottomWidth
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.common.placement.PlacementActionCard
import io.github.sceneview.demo.common.placement.PlacementCard
import io.github.sceneview.demo.common.placement.coachStackSlot
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberBundledSubject
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader

/**
 * The additive automatic-placement convenience API, placing a real object at its real size:
 * a photo-scanned antique ceramic vase (Poly Haven, CC0, 44 cm), at home on a table or on the
 * floor. It replaced the motorcycle helmet, which the other demos also showed (2026 walkthrough),
 * which itself replaced the KitchenAid stand mixer, whose lettering put a third-party trademark on
 * the demo's own screen (#5247).
 */
@Composable
fun PlacementSceneDemo(onBack: () -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val product = rememberBundledSubject(modelLoader, QUICK_PLACE_ASSET, QUICK_PLACE_SIZE_METRES)
    val state = rememberAutoPlacementState()
    // AutoPlacementScene draws the coaching card itself (coaching = true, the default); this
    // only tells the demo when to keep its own pill quiet, from the same tracking reason.
    var cameraDenied by remember { mutableStateOf(false) }
    var availability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var trackingFailure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    val guidance = rememberArGuidanceState(state, trackingFailureReason = trackingFailure)
    val startFailedForced = arStartFailedForced(DemoSettings.qaDemoState, qaStateOverridesAllowed())
    val recoveryCardShown = startFailedForced || autoPlacementRecoveryCardShown(cameraDenied, availability, state.phase)
    val playback = rememberArPlaybackDataset()
    ARHapticFeedback(state)
    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(R.string.demo_placement_scene_title),
        onBack = onBack,
        // The SDK explains coaching and recovery; leave the corner beside the dock free.
        bottomOverlay = if (guidance.isCoaching || recoveryCardShown) null else {
            {
                // Until the product is in, its pill names it and narrates the download.
                CatalogueProductPill(product)
                // No surface after 10 s, or a lost placement, is a decision: the same card as
                // Floor and Wall (why, what to try, one action), not a bare status line that left
                // the visitor with "No surface found." and the retry hidden in Settings.
                val card = quickPlaceCard(state.phase)
                val message = when {
                    card != null -> null
                    product.instance == null -> if (product.needsPill) null else R.string.ar_place_loading_model
                    state.phase == PlacementPhase.SCANNING -> R.string.ar_place_move_slowly
                    state.phase == PlacementPhase.TRACKING_LOST -> R.string.ar_place_tracking_paused
                    state.phase == PlacementPhase.RECOVERING -> R.string.ar_place_finding_placement
                    state.phase == PlacementPhase.CAMERA_ERROR -> R.string.ar_place_camera_error_title
                    else -> null
                }
                DemoStatusBanner(text = message?.let { stringResource(it) }, tone = DemoStatusTone.Guidance)
                PlacementActionCard(
                    card = card,
                    onViewIn3D = null,
                    onKeepScanning = { state.keepScanning(SystemClock.uptimeMillis()) },
                    onScanAgain = { state.resetPlacement(SystemClock.uptimeMillis()) },
                    onRestartSession = null,
                )
            }
        },
        controls = {
            Text(stringResource(R.string.ar_place_real_size))
            TextButton(onClick = { state.resetPlacement(SystemClock.uptimeMillis()) }) {
                Text(stringResource(R.string.ar_dock_reset_label))
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Recovery cards clear the title; coaching keeps its full band above the dock.
            val guidancePadding = autoPlacementGuidancePadding(
                bandWidth = maxWidth,
                recoveryCardShown = recoveryCardShown,
            )
            if (startFailedForced) {
                AutoPlacementStartFailedQaOverlay(guidancePadding)
                return@BoxWithConstraints
            }
            AutoPlacementScene(
                coaching = !LocalMotionSensorSilent.current,
                assetReady = product.instance != null,
                modifier = Modifier.fillMaxSize(),
                state = state,
                engine = engine,
                modelLoader = modelLoader,
                coachingContentPadding = guidancePadding,
                playbackDataset = playback,
                onARCoreAvailability = { availability = it },
                onCameraPermissionStateChanged = { cameraDenied = it != null },
                onTrackingFailureChanged = { trackingFailure = it },
            ) { placement ->
                product.instance?.let {
                    // Its own real size (44 cm), so it reads as a vase next to the user's own
                    // table or floor.
                    AutoPlacementModel(placement, state, it, scaleToUnits = product.realSizeMetres)
                }
            }
        }
    }
}

/** Gives recovery cards the free corner; animated coaching keeps the wider band above the dock. */
@Composable
internal fun autoPlacementGuidancePadding(bandWidth: Dp, recoveryCardShown: Boolean): PaddingValues {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safeInsets = WindowInsets.safeDrawing
    val safeWidth = (bandWidth - with(density) {
        (safeInsets.getLeft(density, direction) + safeInsets.getRight(density, direction)).toDp()
    }).coerceAtLeast(0.dp)
    val gutter = SceneViewTokens.Space.md
    val bottom = LocalDemoChromeBottomInset.current
    val slot = coachStackSlot(
        compactHeight = isDemoCompactHeight(),
        cardShown = recoveryCardShown,
        bandWidth = safeWidth,
        chromeWidth = LocalDemoChromeBottomWidth.current,
        chromeBottom = bottom,
        gutter = gutter,
        minWidth = SceneViewTokens.ArOverlay.sdkCardActionInsets +
            SceneViewTokens.ArOverlay.actionLabelMinWidth * LocalDensity.current.fontScale - gutter * 2,
        maxWidth = SceneViewTokens.ArOverlay.maxWidth,
    )
    return PaddingValues(
        start = if (slot.besideChrome) safeWidth - slot.width - gutter * 2 else 0.dp,
        // The coaching row cannot scroll: reserving the title as well as the dock clips its
        // instructions in landscape with large text. Only recovery cards need this top inset.
        top = if (recoveryCardShown) LocalDemoChromeTopInset.current else 0.dp,
        bottom = if (slot.besideChrome) 0.dp else bottom,
    )
}

/**
 * Quick place's help card: no surface after [io.github.sceneview.ar.AutoPlacementState.NO_SURFACE_TIMEOUT_MS],
 * or a placement that could not be recovered. A camera error is not here: the SDK's own
 * recovery card explains it ([autoPlacementRecoveryCardShown]).
 */
internal fun quickPlaceCard(phase: PlacementPhase): PlacementCard? = when (phase) {
    PlacementPhase.NO_SURFACE -> PlacementCard.NO_SURFACE
    PlacementPhase.RECOVERY_FAILED -> PlacementCard.RECOVERY_FAILED
    else -> null
}

/** The SDK can explain a refused camera before a session exists. */
internal fun autoPlacementRecoveryCardShown(
    cameraDenied: Boolean,
    availability: ARCoreAvailability?,
    phase: PlacementPhase,
): Boolean = cameraDenied || availability != null || phase == PlacementPhase.CAMERA_ERROR

/** Quick place's subject: the Contact shadows demo's photo-scanned vase, base at its origin. */
internal const val QUICK_PLACE_ASSET = "models/polyhaven_antique_ceramic_vase.glb"

/** The vase's real height, its longest side: the scan is 44 cm tall. */
private const val QUICK_PLACE_SIZE_METRES = 0.44f
