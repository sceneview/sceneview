package io.github.sceneview.demo.demos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.ar.core.ArCoreApk
import io.github.sceneview.demo.AssetSourceState
import io.github.sceneview.demo.DemoModePill
import io.github.sceneview.demo.LocalDemoModeSwitch
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ArDemoPermissionGate
import io.github.sceneview.demo.common.ForceTrackingFailureMenu
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.common.placement.PlacementChooserScreen
import io.github.sceneview.demo.common.placement.OPENED_FILE_PLACEMENT_ROW_ID
import io.github.sceneview.demo.common.placement.PlaceModeMemory
import io.github.sceneview.demo.common.placement.PlacementFlowPhase
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.common.placement.PlacementModel
import io.github.sceneview.demo.common.placement.PlacementModelSource
import io.github.sceneview.demo.common.placement.PlacementBackAction
import io.github.sceneview.demo.common.placement.TapToPlaceExperience
import io.github.sceneview.demo.common.placement.armed
import io.github.sceneview.demo.common.placement.placeModeChoiceId
import io.github.sceneview.demo.common.placement.placementBackAction
import io.github.sceneview.demo.common.placement.rememberPlacementFlowState
import io.github.sceneview.demo.common.placement.rememberPlacementPickerState
import io.github.sceneview.demo.common.placement.rememberTapToPlaceState
import io.github.sceneview.demo.common.placement.placementRow
import io.github.sceneview.demo.sketchfab.AssetSourceProbe
import io.github.sceneview.demo.sketchfab.SampleAssets
import io.github.sceneview.demo.sketchfab.SketchfabAssetResolver
import io.github.sceneview.demo.sketchfab.SketchfabConfig
import io.github.sceneview.demo.sketchfab.SketchfabService
import io.github.sceneview.demo.sketchfab.SketchfabSlug
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.ConcurrentHashMap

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
 * 1. **An input up front.** You now choose the model on a still, themed screen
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
 * [PlacementFlowPhase.CHOOSING] renders no AR at all — no ARCore session, no Filament
 * viewport. That is what makes the front half of this demo reviewable on `emulator-5554`,
 * where ARCore has no camera HAL
 * ([#2754](https://github.com/sceneview/sceneview/issues/2754)).
 * [PlacementFlowPhase.PLACING] is the camera, entered with a subject already chosen — the
 * rule AR Model Viewer ("Will It Fit") arrived at independently and wrote down.
 *
 * Back from the camera lands on the chooser with the same model still armed, not out of the
 * demo ([placementBackAction]).
 *
 * ## What this file still contributes over the AR View tab
 *
 *  - **A richer catalogue** — the four bundled models of [BUNDLED_PLACEMENT_MODELS] plus the
 *    streamed CC-BY Sketchfab rows of `SampleAssets.byCategory["ar_placement"]` (#1152) whose
 *    own thumbnail is known — a row with no picture yet stays out of the grid rather than
 *    showing a placeholder tile.
 *  - **The asset-source chip**, reporting where the *armed* row's bytes came from (#2953).
 *  - **The QA tracking-failure shim** ([ForceTrackingFailureMenu], #1881).
 *
 * Model resolution happens in [TapToPlaceExperience], which offers the armed row to the
 * session with a generation ticket — the #2476 invariant, with a single call site.
 */
@Composable
internal fun ARPlacementDemo(
    onBack: () -> Unit,
    placeMemory: PlaceModeMemory? = null,
    hostWallMode: Boolean? = null,
    onWallModeChange: ((Boolean) -> Unit)? = null,
    handoff: PlacementHandoff? = null,
) {
    val context = LocalContext.current
    val sampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current

    // The surface is the card's Floor | Wall mode when a host passes it ([hostWallMode]); a
    // standalone call keeps its own, read from the launch tab (`?tab=wall`).
    var ownWallMode by androidx.compose.runtime.saveable.rememberSaveable {
        val launchedOnWall = hostWallMode == null && DemoSettings.consumeInitialTab() == 1
        mutableStateOf(if (placeMemory?.visitedOtherMode == true) placeMemory.wallMode else launchedOnWall)
    }
    val wallMode = hostWallMode ?: ownWallMode

    // The shared session owns the placement, its anchor and the camera/plane signals. The
    // demo reads it for Reset placement; the session writes it on every frame. Keyed on
    // `sessionKey` so the camera-error card's *Try again* can recreate the ARCore session.
    var sessionKey by remember { mutableStateOf(0) }
    val state = key(sessionKey) { rememberTapToPlaceState() }

    // A handoff can name a curated model, another bundled asset or a local file.
    // Replace a matching row in place so re-arming it keeps its original colourway.
    val firstTry = handoff != null
    val requestedRow = remember(handoff) { handoff?.placementRow() }
    val bundledModels = remember(requestedRow) {
        when {
            requestedRow == null -> BUNDLED_PLACEMENT_MODELS
            BUNDLED_PLACEMENT_MODELS.none { it.id == requestedRow.id } ->
                listOf(requestedRow) + BUNDLED_PLACEMENT_MODELS
            else -> BUNDLED_PLACEMENT_MODELS.map { if (it.id == requestedRow.id) requestedRow else it }
        }
    }
    // A fresh handoff skips the chooser. A remounted mode keeps its last selection and phase.
    val rememberedModelId = placeMemory?.modelId
    val flow = rememberPlacementFlowState(
        when {
            requestedRow != null && rememberedModelId == null -> PlacementFlowPhase.PLACING
            else -> placeMemory?.openingPhase() ?: PlacementFlowPhase.CHOOSING
        },
    )
    val picker = rememberPlacementPickerState(
        placeModeChoiceId(
            handoffId = requestedRow?.id?.takeIf { rememberedModelId == null },
            rememberedId = rememberedModelId,
        ),
    )
    SideEffect {
        placeMemory?.modelId = picker.selectedId
        placeMemory?.wallMode = wallMode
        placeMemory?.surfacePhase = flow.phase
    }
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

    // Streamed `ar_placement` slugs from SampleAssets (#1152 Stage 2).
    val placementSlugs = remember { emptyList<SketchfabSlug>() }

    // Warm the `ar_placement` cache so taps land instantly once the user picks a row. The
    // resolver dedupes concurrent calls, so when the per-selection resolve fires below it
    // picks up the already-staged file. Now that the chooser precedes the camera, this has a
    // whole screen's worth of dwell time to land in.
    LaunchedEffect(Unit) {
        runCatching {
            SketchfabAssetResolver.getInstance(context).prefetchAll("ar_placement")
        }
    }

    // Which streamed slug (if any) the picker currently has armed.
    val armedSlug: SketchfabSlug? = remember(placementSlugs, picker.selectedId) {
        placementSlugs.firstOrNull { streamedModelId(it) == picker.selectedId }
    }

    // Resolve the armed slug to a local file — `null` while downloading / staging. Only
    // the armed one is resolved: the other five have no bytes to fetch until they are
    // picked, and prefetch above already warmed the cache for them.
    val armedFile: File? = armedSlug?.let { slug ->
        produceState<File?>(initialValue = null, key1 = slug.uid) {
            value = runCatching {
                SketchfabAssetResolver.getInstance(context).resolve(slug)
            }.getOrNull()
        }.value
    }

    // Each streamed row's OWN Sketchfab thumbnail (#3987), keyed by uid. Until a row's URL is
    // known — no API key, offline, metadata in flight — its card shows the generic glyph,
    // never the picture of its bundled fallback, which is a different model.
    val streamedThumbnails: Map<String, String> by produceState(
        initialValue = StreamedPlacementThumbnails.known(),
        key1 = placementSlugs,
    ) {
        value = StreamedPlacementThumbnails.resolve(SketchfabService.getInstance(context), placementSlugs)
    }

    // Pending rows wait for resolution. The resolver can itself return a staged
    // substitute when offline, so mark that file even after the download finishes.
    val models: List<PlacementModel> = remember(
        placementSlugs,
        armedSlug,
        armedFile,
        bundledModels,
        streamedThumbnails,
    ) {
        // A streamed row joins the catalogue once its own picture is known (or it is the armed
        // one): a tile with a placeholder glyph and a "Streamed" caption read as a hole in the
        // catalogue (2026 walkthrough), and offline or keyless the bundled rows suffice.
        val shownSlugs = placementSlugs.filter { slug ->
            streamedThumbnails[slug.uid] != null || slug.uid == armedSlug?.uid
        }
        bundledModels + shownSlugs.map { slug ->
            val isArmed = slug.uid == armedSlug?.uid
            PlacementModel(
                id = streamedModelId(slug),
                displayName = slug.displayName,
                assetLocation = if (isArmed && armedFile != null) {
                    "file://${armedFile.absolutePath}"
                } else {
                    slug.fallbackBundledPath
                },
                // Real-world size for the pinch read-out's 100 % (#3326). The registry
                // already records each slug's expected post-load bounding-**sphere radius**
                // in metres (it is what `boundsAreSane` validates a download against), so the
                // object's extent is twice it. That is a measured number about the actual
                // asset, which is exactly what a flat 0.3 m for every row was not.
                realWorldSizeMeters = slug.scaleToUnits * 2f,
                source = PlacementModelSource.Streamed,
                pending = isArmed && armedFile == null,
                usesStandIn = isArmed && armedFile != null && SketchfabAssetResolver.isBundledFallback(armedFile),
                thumbnailUrl = streamedThumbnails[slug.uid],
            )
        }
    }

    // Per-demo offline indicator chip (#1152 Stage 3), reporting the ARMED row.
    //
    // For a streamed row the origin is MEASURED from the file the resolver handed back,
    // never inferred from proxy configuration (#2953): the proxy can be configured and the
    // resolve still land on the bundled fallback — no network, aeroplane mode, a 4xx, the
    // WAF — and this chip would then claim "Streamed (cached)" over the stand-in the next
    // tap actually places. `loaded` is the FILE here, not a parsed `ModelInstance`: a tap
    // places whatever `armedFile` holds, so that is the moment the chip has something true
    // to say. See [AssetSourceProbe].
    val assetSource = if (picker.selectedId == OPENED_FILE_PLACEMENT_ROW_ID
    ) {
        // A local file may be opened or cached. No chip rather than a wrong one.
        null
    } else if (armedSlug == null) {
        AssetSourceState.Bundled
    } else {
        AssetSourceProbe.of(
            resolvedFile = armedFile,
            hasApiKey = SketchfabConfig.isAvailable,
            loaded = armedFile != null,
        )
    }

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

    if (flow.phase == PlacementFlowPhase.CHOOSING) {
        PlacementChooserScreen(
            models = models,
            picker = picker,
            flow = flow,
            arSupported = arSupported,
            onBack = onBack,
            title = stringResource(R.string.demo_ar_placement_title),
            teaches = stringResource(R.string.ar_placement_teaches),
            wallMode = wallMode,
            onWallModeChange = { next ->
                if (next != wallMode) {
                    if (onWallModeChange != null) {
                        // The host's mode switch logs the change itself.
                        onWallModeChange(next)
                    } else {
                        io.github.sceneview.demo.telemetry.logSampleModeChange(
                            sampleId,
                            AR_PLACEMENT_SURFACE_MODES[if (next) 1 else 0],
                        )
                        ownWallMode = next
                    }
                }
            },
        )
        return
    }

    // Only the camera phase asks for the camera: the chooser above — and its "View in 3D"
    // way out — stays open to someone who refused it (#4139).
    ArDemoPermissionGate(
        title = stringResource(R.string.demo_ar_placement_title),
        onBack = onBackPressed,
    ) {
        if (wallMode) {
            models.armed(picker, wallMode = true)?.let { WallPlacementForModel(it, onBackPressed) }
            return@ArDemoPermissionGate
        }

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
                // The QA tracking-failure shim: a debug affordance for a failure you can only
                // stage while a session is running (#1881). It drives the tracking-lost state.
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
    controls: @Composable ColumnScope.() -> Unit,
    scene: @Composable BoxScope.() -> Unit,
) {
    val modeSwitch = LocalDemoModeSwitch.current
    DemoScaffold(
        title = if (modelHandoff && model != null) model.displayName
            else stringResource(R.string.demo_ar_placement_title),
        onBack = onBack,
        assetSource = assetSource.takeUnless { modelHandoff },
        modeSwitch = modeSwitch.takeUnless { modelHandoff },
        controls = {
            if (modelHandoff && modeSwitch != null) DemoModePill(modeSwitch)
            controls()
        },
        dock = listOfNotNull(
            DockItem(
                icon = Icons.Filled.Category,
                label = stringResource(R.string.ar_dock_models_label),
                caption = stringResource(R.string.ar_dock_models_caption),
                onClick = onModels,
            ),
            if (!modelHandoff || hasPlacement) DockItem(
                icon = Icons.Filled.Refresh,
                label = stringResource(R.string.ar_dock_reset_label),
                caption = stringResource(R.string.ar_dock_reset_caption),
                onClick = onReset,
                enabled = hasPlacement,
            ) else null,
        ),
        scene = scene,
    )
}

/**
 * Picker id for a streamed slug. Prefixed so a Sketchfab uid can never collide with a
 * bundled row's id, and stable across catalogue rebuilds.
 */
private fun streamedModelId(slug: SketchfabSlug): String = "streamed:${slug.uid}"

internal val AR_PLACEMENT_SURFACE_MODES = listOf("place", "wall")

/**
 * Process-wide memo of the streamed `ar_placement` rows' Sketchfab thumbnail URLs (#3987), so
 * reopening the demo does not re-ask the API for six pictures it already knows. A uid whose
 * lookup failed is simply absent and is retried on the next open.
 */
private object StreamedPlacementThumbnails {
    /** Smallest render width that stays sharp in an 80 dp picker tile at xxhdpi. */
    private const val MIN_WIDTH_PX = 256

    private val urls = ConcurrentHashMap<String, String>()

    fun known(): Map<String, String> = urls.toMap()

    suspend fun resolve(service: SketchfabService, slugs: List<SketchfabSlug>): Map<String, String> {
        coroutineScope {
            slugs.filter { !urls.containsKey(it.uid) }.map { slug ->
                async {
                    runCatching { service.model(slug.uid).thumbnailUrl(MIN_WIDTH_PX) }
                        .getOrNull()
                        ?.let { urls[slug.uid] = it }
                }
            }.awaitAll()
        }
        return urls.toMap()
    }
}
