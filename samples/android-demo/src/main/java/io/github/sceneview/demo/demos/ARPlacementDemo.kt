package io.github.sceneview.demo.demos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.ar.core.ArCoreApk
import io.github.sceneview.demo.AssetSourceState
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoModeCode
import io.github.sceneview.demo.R
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.common.ArDemoPermissionGate
import io.github.sceneview.demo.common.ForceTrackingFailureMenu
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.common.placement.PlacementChooserScreen
import io.github.sceneview.demo.common.placement.OPENED_FILE_PLACEMENT_ROW_ID
import io.github.sceneview.demo.common.placement.PlacementFlowPhase
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.common.placement.PlacementModel
import io.github.sceneview.demo.common.placement.PlacementPhase
import io.github.sceneview.demo.common.placement.PlacementBackAction
import io.github.sceneview.demo.common.placement.TapToPlaceExperience
import io.github.sceneview.demo.common.placement.TapToPlaceState
import io.github.sceneview.demo.common.placement.WallPlacementCode
import io.github.sceneview.demo.common.placement.armed
import io.github.sceneview.demo.common.placement.placementBackAction
import io.github.sceneview.demo.common.placement.rememberPlacementFlowState
import io.github.sceneview.demo.common.placement.rememberPlacementPickerState
import io.github.sceneview.demo.common.placement.placementRow
import io.github.sceneview.demo.sketchfab.SketchfabAssetResolver
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay

/**
 * `ar-placement` — **the** AR placement flow of the demo app
 * ([#3405](https://github.com/sceneview/sceneview/issues/3405)).
 *
 * ## What changed, and what the issue actually said
 *
 * The report was filed from this screen: *"faut que tu revoies complètement l'ergonomie de
 * cet écran, il date pas mal… j'ai l'impression que tu as plein d'écrans pour placer des
 * objets en AR différents… il faut juste qu'il puisse avoir un input avant pour savoir quel
 * modèle."* Three things, in order of how much they mattered:
 *
 * 1. **An input up front.** You now choose the model in a live 3D showroom
 *    ([PlacementChooserScreen]) and *then* open the camera. Before this, every placement
 *    surface in the app dropped you into a viewfinder and asked afterwards, through a sheet
 *    floated over a camera that was still converging its first plane.
 * 2. **One flow, not many.** `ar-instant-placement` was a 701-line hand-rolled second
 *    implementation of this same screen (the exact defect class of
 *    [#2476](https://github.com/sceneview/sceneview/issues/2476)). It is gone, and so is
 *    the "placement accuracy" mode that briefly replaced it: placement with both a cursor
 *    and a tap "makes no sense, it must lose half the users" (owner decision, 2026-09-22).
 * 3. **The UX itself.** The AR half is [TapToPlaceExperience], shared with the AR View tab
 *    (#2482): the chosen object is placed **automatically** on the first usable floor
 *    surface — no reticle, no tap, no plane grid (plan §2.1/§2.6) — then one coaching line
 *    at a time (#3326), contact shadows (#2241), drag / twist / pinch about the grounded
 *    base with a real-world-size detent, a 10 s "No surface found." card and
 *    tracking-lost / recovering states.
 *
 * ## The two phases
 *
 * [PlacementFlowPhase.CHOOSING] previews the model in 3D without starting an ARCore session.
 * [PlacementFlowPhase.PLACING] is the camera, entered with a subject already chosen — the
 * rule AR Model Viewer ("Will It Fit") arrived at independently and wrote down.
 *
 * Back from the camera lands on the chooser with the same model still armed, not out of the
 * demo ([placementBackAction]).
 *
 * ## What this file still contributes over the AR View tab
 *
 *  - **The bundled catalogue** ([BUNDLED_PLACEMENT_MODELS]) and its asset-source chip.
 *  - **The QA override for the coaching reason** ([ForceTrackingFailureMenu], #1881).
 *
 * Model resolution happens in [TapToPlaceExperience], which offers the armed row to the
 * session with a generation ticket — the #2476 invariant, with a single call site.
 */
@Composable
internal fun ARPlacementDemo(onBack: () -> Unit, handoff: PlacementHandoff? = null) {
    val context = LocalContext.current
    val sampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current

    var wallMode by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(DemoSettings.consumeInitialTab() == 1)
    }

    // The shared session owns the placement, its anchor and the camera/plane signals. The
    // demo reads it for Reset placement; the session writes it on every frame. Keyed on
    // `sessionKey` so the camera-error card's *Try again* can recreate the ARCore session.
    var sessionKey by remember { mutableStateOf(0) }
    val state = remember(sessionKey) {
        // Let furniture slide beyond the detected floor. If ARCore sees only a low table,
        // it can look like the floor and the object can slide past its edge at table height.
        TapToPlaceState().apply { controller.allowsOffPolygonFloorDrag = true }
    }

    // A handoff can name a curated model, another bundled asset or a local file.
    // Replace a matching row in place so re-arming it keeps its original colourway.
    val firstTry = handoff != null
    val requestedRow = remember(handoff) { handoff?.placementRow() }
    val models = remember(requestedRow) {
        when {
            requestedRow == null -> BUNDLED_PLACEMENT_MODELS
            BUNDLED_PLACEMENT_MODELS.none { it.id == requestedRow.id } ->
                listOf(requestedRow) + BUNDLED_PLACEMENT_MODELS
            else -> BUNDLED_PLACEMENT_MODELS.map { if (it.id == requestedRow.id) requestedRow else it }
        }
    }
    // A resolved handoff goes straight to the camera. Otherwise the showroom opens
    // without an explicit choice so Floor and Wall can each show their own default.
    val flow = rememberPlacementFlowState(
        if (requestedRow != null) PlacementFlowPhase.PLACING else PlacementFlowPhase.CHOOSING,
    )
    val picker = rememberPlacementPickerState(requestedRow?.id)

    // ARCore availability, for the chooser's CTA. Resolved here rather than inside the
    // chooser so the probe is not restarted every time the user swaps a model.
    val arSupported by produceState<Boolean?>(initialValue = null, context) {
        var availability = ArCoreApk.getInstance().checkAvailability(context)
        repeat(20) {
            if (availability != ArCoreApk.Availability.UNKNOWN_CHECKING) return@repeat
            delay(100)
            availability = ArCoreApk.getInstance().checkAvailability(context)
        }
        value = availability == ArCoreApk.Availability.SUPPORTED_INSTALLED ||
            availability == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ||
            availability == ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD
    }

    // Fills the Sketchfab cache the app shares. No row of this screen reads it.
    LaunchedEffect(Unit) {
        runCatching {
            SketchfabAssetResolver.getInstance(context).prefetchAll("ar_placement")
        }
    }

    // A local file may be opened or cached: no chip rather than a wrong one.
    val assetSource =
        if (picker.selectedId == OPENED_FILE_PLACEMENT_ROW_ID) null else AssetSourceState.Bundled

    // One back ladder for both phases, so the camera can never be exited by accident and the
    // chooser can never trap the user in the demo. Pure rung, unit-tested.
    val onBackPressed: () -> Unit = {
        when (placementBackAction(flow.phase, handoff = firstTry)) {
            PlacementBackAction.RETURN_TO_CHOOSER -> {
                // Close this session generation AND recreate the holder: `state` lives
                // outside the phase branches, so the next camera entry would otherwise
                // inherit a dismissed controller and an old phase.
                state.clearAll()
                sessionKey++
                flow.backToChooser()
            }

            PlacementBackAction.LEAVE_DEMO -> onBack()
        }
    }
    BackHandler(onBack = onBackPressed)

    val title = stringResource(R.string.demo_ar_placement_title)
    if (flow.phase == PlacementFlowPhase.CHOOSING) {
        PlacementChooserScreen(
            models = models,
            picker = picker,
            flow = flow,
            arSupported = arSupported,
            onBack = onBack,
            title = title,
            teaches = stringResource(R.string.ar_placement_teaches),
            wallMode = wallMode,
            onWallModeChange = { next ->
                if (next != wallMode) {
                    io.github.sceneview.demo.telemetry.logSampleModeChange(
                        sampleId,
                        AR_PLACEMENT_SURFACE_MODES[if (next) 1 else 0],
                    )
                    wallMode = next
                }
            },
        )
        return
    }

    // Only the camera phase asks for the camera: the chooser above — and its "View in 3D"
    // way out — stays open to someone who refused it (#4139).
    if (wallMode) {
        CompositionLocalProvider(LocalDemoModeCode provides WallPlacementCode) {
            ArDemoPermissionGate(title, onBackPressed) {
                models.armed(picker, wallMode = true)?.let { WallPlacementForModel(it, onBackPressed) }
            }
        }
        return
    }

    ArDemoPermissionGate(title, onBackPressed) {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val materialLoader = rememberMaterialLoader(engine)

        ARPlacementScaffold(
            modelHandoff = firstTry,
            model = models.armed(picker),
            hasPlacement = state.placedCount > 0,
            onBack = onBackPressed,
            assetSource = assetSource,
            onModels = picker::openSheet,
            onReset = { state.resetPlacement() },
            canRecenter = state.controller.phase.canRecenter,
            onRecenter = { state.controller.recenter() },
            controls = {
                Text(
                    text = stringResource(R.string.ar_placement_teaches),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.ar_placement_catalogue_note),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = SceneViewTokens.Space.sm),
                )
                // Override the reason shown by coaching during a real tracking loss (#1881).
                ForceTrackingFailureMenu()
            },
        ) {
            key(sessionKey) {
                TapToPlaceExperience(
                    models = models,
                    picker = picker,
                    state = state,
                    engine = engine,
                    modelLoader = modelLoader,
                    materialLoader = materialLoader,
                    // A viewer handoff returns to that viewer with its model still selected;
                    // the catalogue flow returns to its still, themed chooser.
                    onViewIn3D = if (firstTry) onBack else onBackPressed,
                    modelHandoff = firstTry,
                    // "Try again" on the camera-error card: a fresh ARCore session.
                    onRestartSession = {
                        state.clearAll()
                        sessionKey++
                    },
                )
            }
        }
    }
}

internal val PlacementPhase.canRecenter: Boolean
    get() = this == PlacementPhase.PLACED || this == PlacementPhase.ADJUSTING

/** The camera chrome is also renderable in JVM tests without starting ARCore or Filament. */
@Composable
internal fun ARPlacementScaffold(
    modelHandoff: Boolean,
    model: PlacementModel?,
    hasPlacement: Boolean,
    onBack: () -> Unit,
    assetSource: AssetSourceState?,
    onModels: () -> Unit,
    onReset: () -> Unit,
    canRecenter: Boolean,
    onRecenter: () -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
    scene: @Composable BoxScope.() -> Unit,
) {
    DemoScaffold(
        title = if (modelHandoff && model != null) model.displayName
            else stringResource(R.string.demo_ar_placement_title),
        onBack = onBack,
        assetSource = assetSource.takeUnless { modelHandoff },
        modeSwitch = null,
        controls = controls,
        dock = listOfNotNull(
            DockItem(
                icon = Icons.Filled.Category,
                label = stringResource(R.string.ar_dock_models_label),
                caption = stringResource(R.string.ar_dock_models_caption),
                onClick = onModels,
            ),
            if (!modelHandoff || hasPlacement) DockItem(
                // Reset clears the placement and starts scanning again. Recenter keeps the model.
                icon = Icons.Outlined.Delete,
                label = stringResource(R.string.ar_dock_reset_label),
                caption = stringResource(R.string.ar_dock_reset_caption),
                onClick = onReset,
                enabled = hasPlacement,
            ) else null,
            if (hasPlacement) recenterDockItem(onClick = onRecenter).copy(
                label = stringResource(R.string.ar_dock_recenter_label),
                enabled = canRecenter,
            ) else null,
        ),
        scene = scene,
    )
}

internal val AR_PLACEMENT_SURFACE_MODES = listOf("place", "wall")
