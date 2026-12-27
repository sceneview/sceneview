package io.github.sceneview.demo.demos


import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalLocale
import io.github.sceneview.demo.demos.internal.DemoSubjects
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.BackHandler
import io.github.sceneview.environment.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.createDefaultCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberFillLightNode
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberView
import io.github.sceneview.model.model
import io.github.sceneview.Aabb
import io.github.sceneview.toAabb
import io.github.sceneview.verticalFovDegreesForFocalLength
import io.github.sceneview.demo.AssetSourceState
import io.github.sceneview.demo.DemoModeCode
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.FIRST_FRAME_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.demos.internal.Presented
import io.github.sceneview.demo.demos.internal.ReleaseRetiredStudioResources
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.LocalDemoDockBand
import io.github.sceneview.demo.LocalDemoFullScreen
import io.github.sceneview.demo.LocalDemoOpenRecipe
import io.github.sceneview.demo.LocalDemoSceneCover
import io.github.sceneview.demo.LocalDemoSheetCover
import io.github.sceneview.demo.demoSceneSheetCover
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.SETTINGS_FAB_RESERVED_SPACE
import io.github.sceneview.demo.common.CatalogueProducts
import io.github.sceneview.demo.common.rememberFileModelInstance
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.LoadingScrim
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.ModelLoadFailure
import io.github.sceneview.demo.telemetry.logModelLoadFailed
import io.github.sceneview.demo.telemetry.logSampleInteraction
import io.github.sceneview.demo.R
import io.github.sceneview.demo.hdpack.HdPack
import io.github.sceneview.demo.hdpack.HdPackDownloadDialog
import io.github.sceneview.demo.hdpack.HdPackPerfProbe
import io.github.sceneview.demo.hdpack.HdPackStatus
import io.github.sceneview.demo.hdpack.hdPackSize
import io.github.sceneview.demo.hdpack.rememberHdAssetStatus
import io.github.sceneview.demo.hdpack.rememberHdPackStore
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.withAtelierMono
import io.github.sceneview.demo.ui.GlassActionPill
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import io.github.sceneview.demo.ui.viewer.CatalogueShelf
import io.github.sceneview.demo.ui.viewer.AnimationBar
import io.github.sceneview.demo.ui.viewer.humanizeAnimationClipName
import io.github.sceneview.demo.ui.home.LocalHomeChromeState
import io.github.sceneview.demo.ui.home.LocalHomeShowroomDark
import io.github.sceneview.demo.ui.home.PublishHomeViewerSheet
import io.github.sceneview.demo.ui.home.homeAnimateCaption
import io.github.sceneview.demo.ui.viewer.EnvironmentSheet
import io.github.sceneview.demo.ui.viewer.ModelPickerSheet
import io.github.sceneview.demo.ui.viewer.ModelThumbnails
import io.github.sceneview.demo.ui.viewer.ViewerScene
import io.github.sceneview.demo.ui.viewer.ModelUnitSheet
import io.github.sceneview.demo.OpenedModel
import io.github.sceneview.demo.OpenedModelIntent
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.threemf.ModelUnitGuess
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.demo.ui.viewer.ViewerEnvironment
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomReflection
import io.github.sceneview.demo.ui.viewer.rememberShowroomReflection
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ViewerGroundGrid
import io.github.sceneview.demo.ui.viewer.ViewerOpeningMove
import io.github.sceneview.demo.ui.viewer.viewerOpeningMoveEnabled
import io.github.sceneview.demo.ui.viewer.flyToOne
import io.github.sceneview.demo.ui.viewer.ShowroomToneMapping
import io.github.sceneview.demo.ui.viewer.ShowroomViewOptions
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import dev.romainguy.kotlin.math.length
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.PhoenixFlight
import io.github.sceneview.demo.demos.internal.SurpriseRolls
import io.github.sceneview.demo.demos.internal.drawFullyOpaqueMaskedMaterials
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.demo.demos.internal.PARK_HEIGHT
import io.github.sceneview.demo.demos.internal.PARK_LAWN_RADIUS
import io.github.sceneview.demo.demos.internal.PARK_SLOTS
import io.github.sceneview.demo.demos.internal.ParkSlot
import io.github.sceneview.demo.demos.internal.parkCamera
import io.github.sceneview.demo.initialDemoMode
import io.github.sceneview.demo.EntranceCameraManipulator
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.filamentBackendDrainWait
import io.github.sceneview.demo.rememberBackendDrainWait
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.VIEWER_MAX_ZOOM_FACTOR
import io.github.sceneview.demo.VIEWER_MIN_ZOOM_FACTOR
import io.github.sceneview.demo.rememberHeroYaw
import io.github.sceneview.demo.rememberHeroYawState
import io.github.sceneview.demo.sketchfab.AssetSourceProbe
import io.github.sceneview.demo.sketchfab.SampleAssets
import io.github.sceneview.demo.sketchfab.SketchfabConfig
import io.github.sceneview.demo.sketchfab.SketchfabAssetResolver
import io.github.sceneview.demo.sketchfab.SketchfabSlug
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.utils.readBuffer
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File
import com.google.ar.core.ArCoreApk
import com.google.android.filament.View
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.Animatable
import io.github.sceneview.model.restPoseBoundingBox

/**
 * Unified "Models" demo — consolidates the retired `multi-model` and
 * `scene-gallery` demos into the existing `model-viewer` entry behind a single
 * segmented-button toggle (#2239 Batch 5).
 *
 * Each sub-mode showcases one facet of loading + displaying glTF models:
 *
 * - **Single Model** (default) — the canonical full-screen 3D model viewer:
 *   Gothic Statue by default, auto-fit hero orbit and offline "Surprise me" picks. (The original `model-viewer` demo — the flagship example.)
 * - **Multi-Model** — a themed "Park" scene composed from three streamed glTF
 *   assets with per-model visibility chips and a spin toggle. (Formerly
 *   `multi-model`.)
 *
 * The third section, **Gallery** (formerly `scene-gallery`: one streamed Sketchfab
 * model at a time on a black stage), was removed by #4039 — it was not a scene, and
 * streamed single models are what "Surprise me" is for. Its deep link opens the
 * Single Model section.
 *
 * Each sub-mode keeps its own `SceneView` + its own [rememberEngine] / loaders,
 * so switching tabs tears down the inactive section completely — no engine is
 * hoisted above the `when`, which is what prevents resource leaks across tab
 * switches (Batch 1 review confirmed this pattern). Old deep links route
 * through [io.github.sceneview.demo.DeepLinkRouter.DEMO_ID_ALIASES]; the
 * `model-viewer` id itself stays a live registered demo (the flagship
 * umbrella — its id and `ModelViewerDemo.kt` file are referenced across docs
 * and kept verbatim).
 */
@Composable
fun ModelViewerDemo(
    onBack: () -> Unit,
    homeState: HomeModelViewerState? = null,
    onSamples: (() -> Unit)? = null,
    homeLifecycle: androidx.lifecycle.Lifecycle? = null,
) {
    val viewer = rememberModelViewerState(homeState)
    var mode by viewer.mode
    val selectedModel by viewer.selectedModel
    val sampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current
    // Switching section drops any camera-distance override (#2913). The Single-Model slider writes
    // to the process-global `DemoSettings.cameraDistance` — that is how it drives the live camera,
    // since `rememberHeroOrbitCameraManipulator` reads the override itself (#1571) — and the
    // Multi-Model section honours the same override. Without this reset, dragging the slider down
    // to 0.5 m and then tapping "Multi-Model" put the camera inside the formation, and that section
    // exposes no slider to undo it. A cold launch never passes through here, so the `--ef
    // camera_distance` / `?cameraDistance=` deep link keeps working for either section.
    val onModeChange: (ModelViewerMode) -> Unit = { requested ->
        val next = requested.takeIf { it in ModelViewerMode.available() } ?: ModelViewerMode.Single
        if (next != mode) {
            DemoSettings.cameraDistance = null
            io.github.sceneview.demo.telemetry.logSampleModeChange(sampleId, next.analyticsMode)
            mode = next
        }
    }
    // Picking a model replaces the Park section immediately. Keep its picker outside
    // that section so it can finish sliding down over the new stage.
    var parkPickerOpen by remember { mutableStateOf(false) }
    // A retry also replaces a stalled surface, its capture listener and pending backend fences.
    var homeAttempt by remember { mutableStateOf(0) }
    when (mode) {
        ModelViewerMode.Single -> key(homeAttempt) {
            SingleModelSection(
                onBack, viewer.file, onModeChange, selectedModel, homeState, onSamples, homeLifecycle,
                onRetryHome = { homeAttempt++ },
                onSelectModel = viewer::select,
            )
        }
        ModelViewerMode.Multi -> MultiModelSection(
            onBack = onBack,
            onModeChange = onModeChange,
            modelSheetOpen = parkPickerOpen,
            onModelSheetOpenChange = { parkPickerOpen = it },
        )
    }
    if (parkPickerOpen) ModelPickerSheet(
        models = BUNDLED_VIEWER_MODELS,
        selectedKey = selectedModel.key.takeIf { mode == ModelViewerMode.Single },
        currentScene = ViewerScene.Park.takeIf { mode == ModelViewerMode.Multi },
        onSelect = {
            viewer.select(it)
            onModeChange(ModelViewerMode.Single)
        },
        onScene = { parkPickerOpen = false; onModeChange(it.mode()) },
        onDismiss = { parkPickerOpen = false },
    )
}

/** Only the selection outlives a section. Each section still owns and releases its engine. */
internal class ModelViewerState(
    val mode: MutableState<ModelViewerMode>,
    val selectedModel: MutableState<BundledViewerModel>,
    val file: ViewerFileState,
) {
    // Both pickers can replace an opened file, even by picking the already selected bundled key.
    fun select(model: BundledViewerModel) {
        file.openedFile.value = null
        file.streamedFileUrl.value = null
        selectedModel.value = model
    }
}

internal class ViewerFileState(
    val openedFile: MutableState<OpenedModel?>,
    val streamedFileUrl: MutableState<String?>,
    val loadedUnit: MutableState<ThreeMfUnit>,
    val unitAnswered: MutableState<Boolean>,
    private val scope: CoroutineScope,
) {
    // Only the result is saveable. If recreation cancels the work, offer the choice again.
    var converting by mutableStateOf(false)
        private set

    fun reopenAt(unit: ThreeMfUnit, convert: suspend (String) -> OpenedModel?) {
        val original = openedFile.value ?: return
        if (converting) return
        converting = true
        scope.launch {
            try {
                val reopened = convert(original.displayName) ?: return@launch
                // A pick in either section supersedes this file, even while conversion runs.
                if (openedFile.value != original) return@launch
                loadedUnit.value = unit
                streamedFileUrl.value = reopened.location
                openedFile.value = reopened
                unitAnswered.value = true
            } finally {
                converting = false
            }
        }
    }
}

@Composable
internal fun rememberModelViewerState(homeState: HomeModelViewerState?): ModelViewerState {
    val mode = rememberSaveable {
        mutableStateOf(
            if (homeState != null) ModelViewerMode.Single
            else initialDemoMode(ModelViewerMode.available(), ModelViewerMode.Single)
        )
    }
    val selectedModel = rememberSaveable(stateSaver = BundledViewerModelSaver) {
        mutableStateOf(homeState?.selectedModel ?: BUNDLED_VIEWER_MODELS.first())
    }
    // "Open with SceneView" is delivered once. Keep the staged file and its unit answer
    // above the section switch, including while Park is the section saved for recreation.
    val openedFile = rememberSaveable(stateSaver = OpenedModelSaver) {
        val pending = if (homeState == null) DemoSettings.openedModel?.takeUnless { it.isSplat } else null
        if (pending != null) DemoSettings.openedModel = null
        mutableStateOf(pending)
    }
    val streamedFileUrl = rememberSaveable(stateSaver = ViewerStreamSaver) {
        mutableStateOf(homeState?.streamedFileUrl ?: openedFile.value?.location)
    }
    val loadedUnit = rememberSaveable(stateSaver = ModelUnitSaver) { mutableStateOf(ThreeMfUnit.Default) }
    val unitAnswered = rememberSaveable { mutableStateOf(openedFile.value == null) }
    if (homeState != null) {
        val selected = selectedModel.value
        val stream = streamedFileUrl.value
        SideEffect {
            homeState.selectedModel = selected
            homeState.streamedFileUrl = stream
        }
    }
    // Park disposes the single-model scene, but the viewer still owns the file conversion.
    val scope = rememberCoroutineScope()
    return remember {
        val file = ViewerFileState(openedFile, streamedFileUrl, loadedUnit, unitAnswered, scope)
        ModelViewerState(mode, selectedModel, file)
    }
}

/** Shared by Home and the standalone viewer. Only hand off the file behind the presented frame. */
internal fun viewerPlacementHandoff(
    selected: BundledViewerModel,
    presentedLocation: String?,
    opened: OpenedModel? = null,
    hdLocation: String? = null,
    longestSideMeters: Float? = null,
): PlacementHandoff? {
    val location = presentedLocation ?: return null
    if (opened != null) {
        if (opened.location != location) return null
        return PlacementHandoff(
            location, opened.displayName,
            openedDisplayName = opened.displayName,
            openedSizeMeters = opened.arMeasuredSizeMeters(location, longestSideMeters),
        )
    }
    if (hdLocation != null && hdLocation != location) return null
    if (location.startsWith("file://")) {
        // Bounds include the manifest's metres-per-unit conversion. Fit to that
        // length instead of interpreting a centimetre-authored scan as metres.
        return PlacementHandoff(
            location, selected.displayName,
            usesStandIn = SketchfabAssetResolver.isBundledFallback(File(location.removePrefix("file://"))),
            fitSizeMeters = longestSideMeters?.takeIf { it.isFinite() && it > 0f },
        )
    }
    if (location != selected.assetPath) return null
    val standIn = selected.hdAssetId != null
    val name = if (standIn) {
        BUNDLED_VIEWER_MODELS.firstOrNull { it.assetPath == location && it.hdAssetId == null }?.displayName
    } else {
        selected.displayName
    }
    return PlacementHandoff(
        location, name, usesStandIn = standIn,
        fitSizeMeters = DemoSubjects.modelViewer.realSizeMetres
            .takeIf { !standIn && location == DemoSubjects.modelViewer.assetPath },
    )
}

/** Saves a bundled viewer model by its picker [BundledViewerModel.key]; unknown keys restore nothing. */
internal val BundledViewerModelSaver = Saver<BundledViewerModel, String>(
    save = { it.key },
    restore = { key -> BUNDLED_VIEWER_MODELS.firstOrNull { it.key == key } },
)

/** The approved showcase, in picker order. Every model opens offline. */
internal val BUNDLED_VIEWER_MODELS = listOf(
    bundledSubject(
        DemoSubjects.modelViewer.assetPath,
        DemoSubjects.modelViewer.displayName,
        R.string.demo_model_desc_gothic_statue,
        frontYaw = DemoSubjects.modelViewer.presentationYawDegrees,
    ),
    bundledSubject("models/khronos_car_concept.glb", "Car Concept", R.string.demo_model_desc_car_concept),
    bundledSubject("models/khronos_chronograph_watch.glb", "Chronograph Watch", R.string.demo_model_desc_watch),
    bundledSubject("models/khronos_sunglasses.glb", "Sunglasses", R.string.demo_model_desc_sunglasses),
    bundledSubject("models/khronos_materials_variants_shoe.glb", "Materials Variants Shoe", R.string.demo_model_desc_shoe),
    bundledSubject("models/khronos_diffuse_transmission_plant.glb", "Diffuse Transmission Plant", R.string.demo_model_desc_plant),
    bundledSubject(
        PhoenixFlight.ASSET,
        "Phoenix",
        R.string.demo_model_desc_phoenix,
        frontYaw = -135f,
        scale = 0.001f,
        restFill = 0.84f,
        airborne = true,
    ),
) + DemoSubjects.surprise.filter { subject ->
    subject.assetPath !in setOf(
        DemoSubjects.modelViewer.assetPath, "models/khronos_chronograph_watch.glb",
        "models/khronos_sunglasses.glb", "models/khronos_materials_variants_shoe.glb",
        "models/khronos_diffuse_transmission_plant.glb", "models/phoenix_bird.glb",
    )
}.map { bundledSubject(it.assetPath, it.displayName, R.string.demo_model_desc_bundled) }

/**
 * The picker list without the Car Concept: only this screen's picker still offers the car, so the
 * thumbnail grid (and its preview card) opens on Gothic Statue and the other catalogue pieces.
 */
internal val CATALOGUE_MODELS_WITHOUT_CAR = BUNDLED_VIEWER_MODELS.filterNot { it.assetPath == "models/khronos_car_concept.glb" }

/**
 * An offline subject opened three-quarter like a catalogue product.
 * Attribution is resolved from the selected asset path by the bundled credits reader.
 */
private fun bundledSubject(
    assetPath: String,
    title: String,
    @StringRes description: Int,
    frontYaw: Float = CATALOGUE_FRONT_YAW,
    scale: Float = 1f,
    restFill: Float = 1f,
    airborne: Boolean = false,
) = BundledViewerModel(
    assetPath = assetPath,
    displayName = title,
    description = description,
    frontYaw = frontYaw,
    scale = scale,
    restFill = restFill,
    airborne = airborne,
)

/** Bundled subjects open three-quarter like their picker thumbnails. */
private const val CATALOGUE_FRONT_YAW = -30f

private val ALL_VIEWER_MODELS = BUNDLED_VIEWER_MODELS

/** The section a scene card of the Models sheet opens. */
private fun ViewerScene.mode(): ModelViewerMode = when (this) {
    ViewerScene.Park -> ModelViewerMode.Multi
}

/**
 * Frames queued with a fully loaded model instance before the cover-releasing backend fence.
 * Not 1: the scene parents DSL nodes through an async `snapshotFlow`, so the first frame after
 * the instance lands can be drawn without the `ModelNode`; the fence must follow a frame that
 * includes it.
 *
 * Not 3 either, since #3108: this counter is paid out of frames the scene presents *after* the
 * model is in, and a render-on-demand scene presents a settle tail and then parks — measured at
 * 3 frames in 10 s total on `emulator-5554`, of which fewer still land post-load. A threshold
 * the scene never reaches leaves the "Still loading…" card over a finished model for good. Two
 * is the smallest count that keeps the reason above intact, and the fence after the second is
 * what actually proves the backend drew it.
 */
private const val MODEL_COVER_FRAMES = 2

/**
 * Length of the camera fly-in when the model lands (#3406): the shared opening move's
 * `motion-entrance` (#4651). A touch cancels it outright.
 */
private const val CAMERA_ENTRANCE_MILLIS = ViewerOpeningMove.DURATION_MILLIS

/**
 * Settle time for chrome changes, including a sheet opening above the Home rail.
 * A window resize reframes immediately in both Model Viewer and the Home hero.
 */
private const val FRAMING_SETTLE_MILLIS = 350

/** An upright window frames with the camera's aim alone (see `SingleModelSection`). */
private val NoContentPadding = PaddingValues(0.dp)

/**
 * The clip a model opens on: the one named "Idle" when the model has one (Blender exports often
 * prefix the armature, `CharacterArmature|Idle`), otherwise the first.
 */
private fun defaultClipIndex(animator: com.google.android.filament.gltfio.Animator): Int =
    (0 until animator.animationCount).firstOrNull {
        animator.getAnimationName(it).substringAfterLast('|').equals("Idle", ignoreCase = true)
    } ?: 0

/**
 * The resting framing the camera is actually aimed with — the live [DemoMath.ViewerFraming],
 * eased for chrome changes while the model and window stay the same (#3404).
 *
 * The eye and pivot providers used to read the live framing, so the frame the identity row
 * measured itself moved the destination of a flight in progress, or the resting camera, by the
 * whole difference at once. A new model (a different `bounds` instance) or a first framing is
 * not eased: nothing on screen is framed by it yet.
 */
internal class EasedFraming {
    private var from: DemoMath.ViewerFraming? = null
    private var to: DemoMath.ViewerFraming? = null
    private var content: Any? = null

    /** `true` between [retarget] and the start of the ease: hold the pose on screen. */
    private var holding = false

    /** A pose fitted to the previous surface cannot be an endpoint of an inset animation. */
    private fun snapTo(framing: DemoMath.ViewerFraming?, forContent: Any?) {
        content = forContent
        from = null
        to = framing
        holding = false
    }

    /**
     * Points the framing at [framing] for [forContent]. Returns `true` when the change must be
     * eased — the caller then runs the blend from `0` to `1` and calls [release] once at `0`.
     */
    fun retarget(
        framing: DemoMath.ViewerFraming?,
        forContent: Any?,
        blend: Float,
        snap: Boolean = false,
    ): Boolean {
        // Even an unchanged target can still be mid-flight from the previous viewport.
        if (snap) {
            snapTo(framing, forContent)
            return false
        }
        if (framing == to && forContent === content) return false
        val shown = current(blend)
        val sameContent = forContent === content
        return if (shown == null || framing == null || !sameContent) {
            snapTo(framing, forContent)
            false
        } else {
            from = shown
            to = framing
            holding = true
            true
        }
    }

    fun isEasing(blend: Float): Boolean = from != null && (holding || blend < 1f)

    /** The ease has started from `0`: stop holding the captured pose. */
    fun release() {
        holding = false
    }

    /** The framing to aim with at [blend] (`0` = where the ease started, `1` = the target). */
    fun current(blend: Float): DemoMath.ViewerFraming? {
        val target = to ?: return null
        val start = from ?: return target
        if (holding) return start
        val t = blend.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * t
        fun mix(a: Triple<Float, Float, Float>, b: Triple<Float, Float, Float>) =
            Triple(mix(a.first, b.first), mix(a.second, b.second), mix(a.third, b.third))
        return DemoMath.ViewerFraming(
            distance = mix(start.distance, target.distance),
            targetOffset = mix(start.targetOffset, target.targetOffset),
            eyeOffset = mix(start.eyeOffset, target.eyeOffset),
        )
    }
}

internal enum class ModelViewerMode(
    @StringRes val label: Int,
    val analyticsMode: String,
    val code: DemoModeCode,
) {
    Single(R.string.ui_single_model, "single_model", DemoModeCode("model-viewer")),
    Multi(R.string.ui_multi_model, "multi_model", DemoModeCode("multi-model"));

    companion object {
        /** Keep launch-tab indices stable. All scenes are available through the proxy. */
        fun available(): List<ModelViewerMode> = entries
    }
}

@Composable
private fun ModeSelector(
    current: ModelViewerMode,
    onModeChange: (ModelViewerMode) -> Unit,
) {
    val modes = ModelViewerMode.available()
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, m ->
            SegmentedButton(
                selected = m == current,
                onClick = { onModeChange(m) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                label = { Text(stringResource(m.label)) },
            )
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
}

// ─── Single Model section ─────────────────────────────────────────────────────
// The original `model-viewer` demo — the flagship full-screen 3D model viewer.
//
// **Default state.** Opens the first bundled entry, Gothic Statue (Poly Haven, CC0):
// bundled, it renders at once, with or without a Sketchfab API key. The CAMERA
// orbits the model so lights, reflections and IBL hit the same surface every frame.
//
// **"Surprise me" button.** When the user taps the extended FAB at the
// bottom-start, the demo searches the Sketchfab API for a downloadable model
// tagged like the previous pick (or just downloadable PBR content on first
// tap), then routes the resulting URL through SceneView's `file://` model
// loader. The streamed pick replaces the helmet for the rest of the session
// (or until the next tap). When no API key is configured (App Store builds),
// the button is hidden — there is no plausible "Surprise me" without the
// Sketchfab catalogue, and showing a non-functional button would mislead.
//
// The moment the user touches the viewport the orbit hands off to the stock
// CameraGestureDetector.DefaultCameraManipulator at the exact same pose, so
// there's no snap — drag / pinch / zoom continue from where the automated
// orbit left off.

@Composable
private fun SingleModelSection(
    onBack: () -> Unit,
    file: ViewerFileState,
    onModeChange: (ModelViewerMode) -> Unit,
    selectedModel: BundledViewerModel,
    homeState: HomeModelViewerState?,
    onSamples: (() -> Unit)?,
    homeLifecycle: androidx.lifecycle.Lifecycle?,
    onRetryHome: () -> Unit,
    onSelectModel: (BundledViewerModel) -> Unit,
) {
    val sceneLifecycle = homeLifecycle ?: androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val lifecycleState by sceneLifecycle.currentStateFlow.collectAsState()
    val homeVisible = homeState == null || lifecycleState == androidx.lifecycle.Lifecycle.State.RESUMED
    var homeDistance by remember { mutableStateOf(homeState?.distance) }
    val setDistance: (Float?) -> Unit = {
        if (homeState == null) DemoSettings.cameraDistance = it else {
            homeDistance = it
            homeState.distance = it
        }
    }
    val homeCapture = rememberHomeSceneCapture(homeState)
    val homeStagePresented = remember { mutableStateOf(false) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    // The viewer owns its view, so the studio showroom can grade it and fog it (ShowroomStage).
    val view = rememberView(engine)
    val requestedDark = LocalHomeShowroomDark.current ?: showroomIsDark()
    val showroom = rememberShowroomStage(engine, view, materialLoader)
    val showroomReflection = rememberShowroomReflection(engine, view)
    val modelPicker = remember { SingleModelPicker() }
    var environmentSheetOpen by remember { mutableStateOf(false) }
    // Height the open Lighting sheet covers from the bottom edge, as it measures itself (#4053).
    var environmentSheetCover by remember(environmentSheetOpen) { mutableStateOf(0.dp) }
    // The studio showroom leads, and every model opens in it: a seamless cyclorama — a polished
    // floor with a pool of light under the subject, dissolving into a gradient backdrop with no
    // horizon line — lit by the matching studio map, white in light theme and charcoal in dark.
    // It replaces the flat near-black stage, on which a car mirrored a grey softbox studio that
    // nobody could see. Every other map stays one tap away, shown in that same showroom, and
    // "Reset lighting" brings the showroom back.
    //
    // #4052 — every name says what the HDR shows, and every tile is rendered from it. The
    // bundled `sunset_2k.hdr` is an overcast seascape, so "Sunset" is Poly Haven's "The Sky Is
    // On Fire" (CC0). `studio_warm_2k.hdr` is the grey softbox studio and `studio_2k.hdr` a
    // sunlit living room, so they read "Studio" and "Interior" — the names Material Studio
    // already gives the same two files.
    val viewerEnvironments = remember(requestedDark) { listOf(
        ViewerEnvironment(DemoSubjects.modelViewer.environmentPath(requestedDark), R.string.ui_showroom),
        ViewerEnvironment("environments/chinese_garden_2k.hdr", R.string.ui_chinese_garden),
        ViewerEnvironment("environments/sky_on_fire_2k.hdr", R.string.demo_environment_sunset),
        ViewerEnvironment("environments/studio_warm_2k.hdr", R.string.demo_environment_studio),
        ViewerEnvironment("environments/studio_2k.hdr", R.string.demo_environment_interior),
        ViewerEnvironment("environments/outdoor_cloudy_2k.hdr", R.string.ui_outdoor_cloudy),
        ViewerEnvironment("environments/night_sky_2k.hdr", R.string.ui_night_sky),
        ViewerEnvironment("environments/rooftop_night_2k.hdr", R.string.ui_rooftop_night),
    ) }
    // The lighting the user picked in the sheet; `null` = the showroom of the current theme.
    var userEnvironment by remember { mutableStateOf(homeState?.environment) }
    var iblIntensity by remember { mutableStateOf(homeState?.intensity ?: 1f) }
    var showEnvironment by remember { mutableStateOf(homeState?.showEnvironment ?: false) }
    var recenterGeneration by remember { mutableStateOf(0) }
    // Set once the scene block below creates the live manipulator, so the Recenter action —
    // declared here, ahead of that block in source order — can still reach it and capture the
    // pose actually on screen before the flight resets (#3622).
    val roundTripRef = remember { mutableStateOf<io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera?>(null) }
    var spinScene by remember { mutableStateOf(homeState?.spin ?: false) }
    var animationBarOpen by remember { mutableStateOf(false) }
    var animationPlaying by remember { mutableStateOf(homeState?.animationPlaying ?: true) }
    var selectedAnimation by remember { mutableStateOf(homeState?.selectedAnimation ?: 0) }
    var animationProgress by remember { mutableStateOf(homeState?.animationProgress ?: 0f) }
    // Reduced motion and QA mode hold the turntable and the clip that start by themselves. A tap on
    // Spin or Play still moves the model: the user asked for that motion.
    val motionEnabled = LocalMotionEnabled.current
    var spinAsked by remember(motionEnabled) { mutableStateOf(false) }
    var animationAsked by remember(motionEnabled) { mutableStateOf(false) }
    val spinning = spinScene && (motionEnabled || spinAsked)
    val clipPlaying = animationPlaying && (motionEnabled || animationAsked)
    val setSpin: (Boolean) -> Unit = {
        spinScene = it
        spinAsked = it
        homeState?.spinWanted = it
    }

    SideEffect {
        homeState?.let {
            it.environment = userEnvironment
            it.intensity = iblIntensity
            it.showEnvironment = showEnvironment
            it.spin = spinScene
            it.animationPlaying = animationPlaying
            it.selectedAnimation = selectedAnimation
        }
    }

    val openedFile by file.openedFile
    val streamedFileUrl by file.streamedFileUrl
    val loadedUnit by file.loadedUnit
    var unitAnswered by file.unitAnswered
    var fileAttempt by remember { mutableStateOf(0) }
    var fileRejected by remember(openedFile, fileAttempt) { mutableStateOf(false) }

    // `DemoSettings.cameraDistance` is process-global — Geometry, Camera & Gestures and the Park
    // section all read it. Until #3426 only the slider could write it, which is a deliberate act;
    // now a pinch does too, so the section has to clean up after itself or a two-finger gesture
    // here would silently re-frame an unrelated demo three taps later. A cold launch never passes
    // through the dispose, so the `--ef camera_distance` / `?cameraDistance=` deep link is intact.
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { if (homeState == null) DemoSettings.cameraDistance = null }
    }

    val context = LocalContext.current
    val resources = LocalResources.current
    val arSupported by produceState<Boolean?>(initialValue = homeState?.arSupported, context) {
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
    SideEffect { if (arSupported != null) homeState?.arSupported = arSupported }

    // The streamed model is loaded via the URL overload. This MUST be called
    // unconditionally — wrapping a @Composable in `streamedFileUrl?.let { }`
    // makes the composer group appear/disappear with `streamedFileUrl`, so the
    // `produceState` inside `rememberModelInstance` lands in an unstable slot.
    // The State it returns then fails to invalidate the scope that reads
    // `streamedModelInstance` when the load completes, leaving `assetSource`
    // pinned at `Streaming` for the whole session even though the model is
    // loaded and interactive (#1464). `rememberStreamedModelInstance` keeps the
    // call site stable and simply returns null while no stream is active. It hands a model
    // over only once its textures are in and its bounds are sane (#4034).
    val renderInvalidator = rememberRenderInvalidator()
    val streamedModel = key(fileAttempt) {
        rememberStreamedModelInstance(
            modelLoader,
            streamedFileUrl,
            wakeRenderLoop = renderInvalidator::requestRender,
        ) { rejected ->
            if (openedFile?.location == rejected) fileRejected = true
        }
    }
    val streamedModelInstance = streamedModel?.instance
    // The selected bundled model (the leather armchair at launch). Loaded
    // eagerly so the first frame after launch shows the hero shot.
    // A Museum & Space entry has no bundled stand-in: nothing to load until its HD file is in.
    // Called unconditionally, for the reason above (#1464): a null path is a value, not a
    // missing call.
    val bundledModel = rememberBundledModel(
        modelLoader,
        selectedModel.assetPath.takeIf { openedFile == null },
        wakeRenderLoop = renderInvalidator::requestRender,
    )
    val bundledModelInstance = bundledModel?.instance

    // HD pack (2026-09-29). An HD entry shows its bundled stand-in at once and swaps to the
    // downloaded file when it is on disk — read from `filesDir`, never re-fetched. It rides the
    // same loader as the streamed models, so the swap waits for its textures and the stand-in
    // stays up meanwhile: no untextured frame, no black stage.
    val hdStore = rememberHdPackStore()
    val hdReadyIds by remember(hdStore) {
        hdStore?.readyIds ?: kotlinx.coroutines.flow.MutableStateFlow(emptySet<String>())
    }.collectAsState()
    val hdAsset = selectedModel.hdAssetId
        ?.takeIf { streamedFileUrl == null }
        ?.let { hdStore?.manifest?.asset(it) }
    val hdAssetStatus by rememberHdAssetStatus(hdStore, hdAsset?.id)
    val hdFileLocation = hdAsset?.takeIf { it.id in hdReadyIds }
        ?.let { android.net.Uri.fromFile(hdStore?.fileFor(it)).toString() }
    // A file that times out or has no framable bounds is dropped: the stand-in stays and the
    // pill turns to "HD · download failed" (tap = retry) instead of spinning forever.
    var hdRejectedLocation by remember { mutableStateOf<String?>(null) }
    val hdLoadFailed = hdFileLocation != null && hdFileLocation == hdRejectedLocation
    // HD scans run to ~300 MB each once decoded: the previous one is released before the next
    // is read, never held alongside it. The stand-in (or the poster) covers the load.
    // Leaving a scan for a bundled model is the other way round: the scan stays up until that
    // model is ready. Released first, it left the stage empty through the whole decode and
    // material link — seconds of black on a slow GPU (Apollo 11 → Toy Car). The hold ends once
    // that model's load has finished either way: a bundled file that fails to load must not
    // leave the scan up under the new model's title.
    val hdModel = rememberStreamedModelInstance(
        modelLoader,
        hdFileLocation?.takeIf { !hdLoadFailed },
        wakeRenderLoop = renderInvalidator::requestRender,
        releasePreviousFirst = true,
        holdPrevious = selectedModel.assetPath != null && bundledModel?.assetPath != selectedModel.assetPath,
        onRejected = { hdRejectedLocation = it },
    )
    val hdShown = hdFileLocation != null && !hdLoadFailed && hdModel?.location == hdFileLocation
    val hdPillShown = hdAsset != null && !hdShown
    var hdDialogOpen by remember { mutableStateOf(false) }

    val activeModelInstance = viewerModelInstance(
        openedFile?.location, streamedModel?.location, streamedModelInstance,
        hdModel?.instance ?: bundledModelInstance,
    )
    // Use the loaded asset's identity: the selection can already name the next model.
    // Asset keys survive disposal/reloading of native instances on a tab round trip.
    val cameraModelKey = when {
        streamedModelInstance != null -> streamedModel?.location
        hdModel?.instance != null -> hdModel.location
        bundledModelInstance != null -> bundledModel?.assetPath
        else -> null
    }
    // The HD file on stage, when the instance presented is one. Read from the file actually
    // presented, not from the selection, which changes before its file is on screen.
    val hdAssetOnStage = remember(activeModelInstance, hdStore) {
        val location = hdModel?.location
            ?.takeIf { streamedModelInstance == null && activeModelInstance === hdModel?.instance }
        location?.let { loc ->
            hdStore?.manifest?.assets
                ?.firstOrNull { android.net.Uri.fromFile(hdStore.fileFor(it)).toString() == loc }
        }
    }
    // Every model opens in the showroom of the current theme — a car, a sneaker and the pale,
    // matte Museum scans alike (the neutral studio shows them as the museum does, as iOS does,
    // where the garden's canopy tinted them green). A lighting the user picked stays. One default
    // for every model also retires the per-model switch of #4171 and its "yellow flash".
    val requestedEnvironment = userEnvironment ?: viewerEnvironments.first()
    // Whether the instance on stage is the one the current selection asked for, rather than the
    // previous model kept up while the next one loads.
    val stageShowsSelection = when {
        activeModelInstance == null -> false
        streamedModelInstance != null -> streamedModel?.location == streamedFileUrl
        activeModelInstance === hdModel?.instance -> hdShown
        else -> streamedFileUrl == null && bundledModel?.assetPath == selectedModel.assetPath
    }
    // A model whose clips are a rig rather than a performance (Perseverance) opens still; every
    // other one plays its first clip, as before. Each new model starts from its first clip.
    // The reset waits for the new model to be on stage: run at the pick, the previous model's
    // play loop wrote its progress back on the next frame, and the next model opened mid-clip.
    // It runs once per selection: an HD file replacing its stand-in is the same model, so it
    // must not restart playback the user paused.
    var lastAnimationReset by remember { mutableStateOf(homeState?.animationSelection) }
    SideEffect { homeState?.animationSelection = lastAnimationReset }
    val animationSelection: Any = streamedFileUrl ?: selectedModel
    LaunchedEffect(activeModelInstance, animationSelection) {
        if (!stageShowsSelection || lastAnimationReset == animationSelection) return@LaunchedEffect
        lastAnimationReset = animationSelection
        selectedAnimation = activeModelInstance?.animator?.let(::defaultClipIndex) ?: 0
        animationProgress = 0f
        animationPlaying = streamedModelInstance != null || selectedModel.autoplayAnimations
    }
    // Debug builds log how long a pick takes to reach a finished frame (HD pack QA).
    val perfTargetReached = when {
        streamedFileUrl != null -> false
        hdFileLocation != null -> hdShown
        else -> bundledModelInstance != null
    }
    androidx.compose.runtime.SideEffect { if (perfTargetReached) HdPackPerfProbe.instanceReady() }
    // The dock's model actions (Animate and its bar) follow the model the user SEES (#4171). The
    // instance is handed over in composition, but its first frame can sit behind the backend's
    // material link for seconds on a slow GPU, and the screen keeps the previous model meanwhile:
    // keyed on the hand-over, "Animate" showed over the Apollo capsule, which has no clip. A
    // couple of frames with the new node, then a polled backend fence (the cover's own signal,
    // #3799 — never awaited), and only then does the dock switch. Until then it keeps the clips of
    // the model still on screen, so an HD file replacing its stand-in (same clips) never blinks
    // the Animate item out and back. The names are copied, never read back from an instance that
    // may have been destroyed since. `presentedInstance` is the same signal for the scan poster
    // below: it stays up until the scan's first frame is on screen, never leaving an empty stage
    // through the link. Compared by identity only.
    var animationNames by remember { mutableStateOf(homeState?.animationNames.orEmpty()) }
    var presentedInstance by remember { mutableStateOf<io.github.sceneview.model.ModelInstance?>(null) }
    val presentedDrain = remember(activeModelInstance, engine) { filamentBackendDrainWait(engine) }
    LaunchedEffect(presentedDrain) {
        val staged = activeModelInstance
        if (staged == null) {
            if (homeState == null) animationNames = emptyList()
            return@LaunchedEffect
        }
        repeat(MODEL_COVER_FRAMES) {
            renderInvalidator.requestRender()
            withFrameNanos { }
        }
        presentedDrain.start {
            presentedInstance = staged
            val animator = staged.animator
            animationNames = (0 until animator.animationCount).map {
                humanizeAnimationClipName(
                    animator.getAnimationName(it),
                    it,
                    fallback = resources.getString(R.string.viewer_animation_clip_fallback, it + 1),
                )
            }
            // A loading gap can also clear the clip list. Only close Animate on presentation.
            animationBarOpen = animationBarOpenAfterPresentation(animationBarOpen, animationNames)
            homeState?.animationNames = animationNames
        }
    }
    val stagePresented = activeModelInstance != null && activeModelInstance === presentedInstance
    LaunchedEffect(activeModelInstance, selectedAnimation, clipPlaying, homeVisible, homeStagePresented.value) {
        if (!homeVisible) return@LaunchedEffect
        val animator = activeModelInstance?.animator ?: return@LaunchedEffect
        // gltfio's Animator has no bounds check: querying a clip on a model
        // without animations is a native null dereference, not an exception.
        if (selectedAnimation !in 0 until animator.animationCount) return@LaunchedEffect
        val duration = animator.getAnimationDuration(selectedAnimation).takeIf { it > 0f } ?: return@LaunchedEffect
        // Paused: hold the clip's current pose (its first frame on a model that opens still).
        if (!clipPlaying || (homeState != null && !homeStagePresented.value)) {
            animator.applyAnimation(selectedAnimation, animationProgress * duration)
            animator.updateBoneMatrices()
            renderInvalidator.requestRender()
            return@LaunchedEffect
        }
        // This loop is the only thing animating the model (the node no longer auto-plays every
        // clip), and an animator write-back invalidates nothing under render-on-demand: each
        // pose asks for the frame that shows it.
        var start = 0L
        while (animationPlaying) {
            withFrameNanos { now ->
                if (start == 0L) start = now - (animationProgress * duration * 1_000_000_000L).toLong()
                val seconds = (now - start) / 1_000_000_000f
                animationProgress = (seconds % duration) / duration
                animator.applyAnimation(selectedAnimation, animationProgress * duration)
                animator.updateBoneMatrices()
                renderInvalidator.requestRender()
            }
        }
    }

    // Auto-fit camera framing (#1439, reworked after QA round 3). The model is rendered at its
    // true glTF size and is never moved: `DemoMath.viewerFraming` places the CAMERA from the
    // instance's real AABB so the model spans ~65 % of the band the chrome leaves visible
    // (identity row → dock), centred on its bounding-box centre, seen from the front (+Z), low
    // for a car and higher for a watch ([ShowroomMath.pitchDegrees]). The library's
    // `autoCenterContent` is OFF for this scene — it would translate the content root to the
    // origin while the camera aims at the measured centre, and that double offset is what put
    // the Fox's tail in the lens.
    // The ground behind the surface is the showroom's horizon band, the colour the scene's edges
    // meet, so a surface still attaching shows no dark frame.
    val ground = if (showroomIsDark()) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
    Box(Modifier.fillMaxSize().background(ground.horizon)) {
    // Every bundled model — the Damaged Helmet included — is framed at its loaded glTF pose.
    // The helmet's root node already carries the +90° X quaternion that stands it upright under
    // glTF +Y-up/+Z-front, so its world AABB is right as loaded; an extra -90° X here tipped it
    // crown-forward. The camera always looks from +Z, from above.
    // Measured in world units: an HD model shown at its real size (`modelScale`) is framed at it.
    // A bundled model turned by `frontYaw` is framed by the footprint of the TURNED box: at -30°
    // the mammoth's tusks reached past the screen edge when framed by its unturned AABB.
    // Read from the entry that owns the instance on stage, not from the pick: the model still up
    // while the next one loads keeps its own turn instead of taking the next model's (the helmet
    // spun 180° for Soldier's sake between a Surprise model and Soldier).
    val stageOwner = remember(activeModelInstance, hdAssetOnStage) {
        when {
            activeModelInstance == null || streamedModelInstance != null -> null
            hdAssetOnStage != null -> ALL_VIEWER_MODELS.firstOrNull { it.hdAssetId == hdAssetOnStage.id }
            else -> ALL_VIEWER_MODELS.firstOrNull { it.assetPath == bundledModel?.assetPath }
        }
    }
    val frontYaw = stageOwner?.frontYaw ?: 0f
    // Metres per model unit of the instance on screen: an HD file authored in centimetres (the
    // Apollo 11 scans) is shown at its real size, a bundled one by its entry's `scale`.
    val modelScale = hdAssetOnStage?.scale ?: stageOwner?.scale ?: 1f
    val bounds = remember(activeModelInstance, modelScale, frontYaw) {
        val instance = activeModelInstance ?: return@remember null
        runCatching { instance.model.restPoseBoundingBox.toAabb() }.getOrNull()?.takeUnless { it.isEmpty }
            ?.let { box ->
                val half = box.halfExtent * modelScale
                val yawRadians = Math.toRadians(frontYaw.toDouble())
                val cos = kotlin.math.abs(kotlin.math.cos(yawRadians)).toFloat()
                val sin = kotlin.math.abs(kotlin.math.sin(yawRadians)).toFloat()
                Aabb(
                    box.center * modelScale,
                    Position(cos * half.x + sin * half.z, half.y, sin * half.x + cos * half.z),
                )
            }
    }
    val restFill = stageOwner?.restFill ?: 1f
    val phoenix = stageOwner?.assetPath == PhoenixFlight.ASSET
    val modelCenter = bounds?.center ?: Position(0f, 0f, 0f)
    // Contact shadows use the unturned footprint because their quads turn with the model.
    val footprint = remember(activeModelInstance, modelScale) {
        val instance = activeModelInstance ?: return@remember null
        runCatching { instance.model.restPoseBoundingBox.toAabb() }.getOrNull()?.takeUnless { it.isEmpty }
            ?.let { it.halfExtent * modelScale }
    }
    // Wait for the first frame of the selected file. A ready HD file may still be
    // decoding behind its stand-in, and a previous pick can still be on screen.
    val presentedLocation = cameraModelKey?.takeIf { stageShowsSelection && stagePresented }
    val readyHdLocation = hdFileLocation?.takeUnless { hdLoadFailed }
    val placement = remember(selectedModel, presentedLocation, openedFile, readyHdLocation, footprint) {
        viewerPlacementHandoff(
            selected = selectedModel,
            presentedLocation = presentedLocation,
            opened = openedFile,
            hdLocation = readyHdLocation,
            longestSideMeters = footprint?.let { 2f * maxOf(it.x, it.y, it.z) },
        )
    }.takeUnless { openedFile != null && file.converting }

    // Both the opaque plane and the mirror use this height, including during a downstroke.
    val stageFloorY = bounds?.let {
        if (phoenix) PhoenixFlight.floorY(it.center.y) else it.center.y - it.halfExtent.y
    } ?: 0f
    val stageRadius = bounds?.let { length(it.halfExtent) } ?: 1f
    // Live auto-fit distance, written by the scene block (which knows the chrome insets) so the
    // "Camera distance" slider below can display it. 1.4 m until the bounds are measurable.
    var autoFitRadius by remember { mutableStateOf(1.4f) }
    // Settle drop — the model rises the last few centimetres into its resting pose.
    // Driven, with the camera entrance below, by one effect gated on the first frame
    // that actually shows the model.
    val animateEntrance = homeState == null && viewerOpeningMoveEnabled()
    val liveAnimateEntrance = androidx.compose.runtime.rememberUpdatedState(animateEntrance)
    val initialProgress = if (animateEntrance) 0f else 1f
    val fitProgress = remember { Animatable(homeState?.fitProgress ?: initialProgress) }
    // Camera entrance (#3406). One tween on `ease-expressive`: the camera starts wide,
    // swung off-axis and lifted, and flies to the resting framing while the model settles
    // under it. See [EntranceCameraManipulator] for the geometry.
    val entranceProgress = remember { Animatable(homeState?.entranceProgress ?: initialProgress) }
    // Which content `entranceProgress` currently belongs to (the `bounds` instance the entrance
    // effect last claimed it for). A manipulator rebuilt for a new model reads `0f` until the
    // effect below claims the progress for it: before, it read the PREVIOUS model's `1f` for the
    // frame(s) until `snapTo(0f)` ran, so the camera showed the resting pose, then jumped wide.
    val entranceOwner = remember { java.util.concurrent.atomic.AtomicReference<Any?>(null) }
    // A `State`, read only inside the scene: the turntable moves on every frame, and a read here would
    // recompose this whole screen with it.
    val modelYaw = rememberHeroYawState(
        trigger = spinning && activeModelInstance != null && homeVisible &&
            (homeState == null || homeStagePresented.value),
        durationMillis = 24_000,
        staticYaw = 0f,
        resumePhase = homeState != null,
        initialYaw = homeState?.yaw ?: 0f,
    )
    LaunchedEffect(homeState) {
        val home = homeState ?: return@LaunchedEffect
        snapshotFlow { modelYaw.value to animationProgress }.collect { (yaw, progress) ->
            home.yaw = yaw
            home.animationProgress = progress
        }
    }

    // Camera-distance slider state. Wired directly to [DemoSettings.cameraDistance]
    // — the SAME global override that `rememberHeroOrbitCameraManipulator` reads
    // for the `--ef camera_distance <f>` / `?cameraDistance=<f>` deep-link hook
    // (#1571). So a deep link launches this demo at the requested zoom AND the
    // slider reflects it; dragging the slider drives the live camera distance.
    // `null` ⇒ no override, the auto-fit distance is used. Maestro has no pinch
    // gesture, so this slider is the only way QA flows can exercise zoom.
    val sliderDistance = if (homeState != null) homeDistance else DemoSettings.cameraDistance

    // Bundled showcase picks need no source chip; user-opened files carry their own title.
    val assetSource = when {
        // The user's own file is neither streamed nor bundled: its origin is the title bar,
        // which names the file. A "Streamed" chip over a local file would simply be false.
        openedFile != null -> null
        streamedFileUrl == null -> null
        streamedModel?.location != streamedFileUrl -> AssetSourceState.Streaming
        else -> AssetSourceState.Streamed
    }

    val firstFrame = rememberFirstFrameState(engine)
    // The preview cover stays up until a Filament frame that actually SHOWS the model. Three
    // signals fire too early: the first frame lands before the GLB is decoded;
    // `rememberModelInstance` returns while gltfio is still uploading textures
    // (`ModelLoader.progress < 1`); and even with the resources in, Choreographer keeps ticking
    // at 60 Hz while Filament's backend thread is still linking the model's material programs —
    // measured on the emulator: ticks resume at +0.5 s, the helmet is first presented at +3.5 s,
    // black in between. So once the instance exists, the resources report complete and a couple
    // of frames have queued the node's draw, a backend fence confirms the backend has actually
    // executed that frame, and only then is the cover released. The cover is a static image,
    // so the wait is invisible (~100 ms on hardware, the full link time on a software GL).
    // The fence is polled, never awaited: an `Engine.flushAndWait()` here held the main thread
    // for that whole link time and a BACK press behind it raised an ANR (#3799).
    // Latched — a later model swap must not bring the helmet preview back.
    val modelFramesSeen = remember { mutableStateOf(0) }
    val liveFps = remember { mutableIntStateOf(0) }
    val fpsMeter = remember { LiveFpsMeter() }
    val hasModelRef = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    hasModelRef.set(activeModelInstance != null)
    val modelDrain = rememberBackendDrainWait(engine)
    val onFrame: (Long) -> Unit = remember(firstFrame, modelLoader, modelDrain, renderInvalidator, liveFps, fpsMeter) {
        { nanos ->
            firstFrame.onFrame(nanos)
            HdPackPerfProbe.onFrame { runCatching { modelLoader.progress >= 1f }.getOrDefault(true) }
            if (homeState != null && !DemoSettings.qaMode) {
                fpsMeter.onFrame(nanos)?.let { if (liveFps.intValue != it) liveFps.intValue = it }
            }
            if (hasModelRef.get() && modelFramesSeen.value < MODEL_COVER_FRAMES &&
                runCatching { modelLoader.progress >= 1f }.getOrDefault(true)
            ) {
                if (modelFramesSeen.value < MODEL_COVER_FRAMES - 1) {
                    modelFramesSeen.value++
                    // The count is owed a frame the scene may never present on its own (#3982):
                    // the load finishing is the last change, and on a slow GPU the one frame
                    // presented after it closes the settle window and parks the loop, leaving
                    // "Still loading…" over the finished model until the user orbits. Ask for
                    // the next one; `onFrame` alone cannot keep the loop awake.
                    renderInvalidator.requestRender()
                } else {
                    // The last count is paid by the backend, not by a frame. No-op while pending.
                    modelDrain.start { modelFramesSeen.value = MODEL_COVER_FRAMES }
                }
            }
        }
    }
    // The first HDR's Filament upload and prefilter run on the main thread and can stall for a
    // couple of seconds on a software GPU; releasing the cover before they land leaves a black
    // composite on screen for that whole stall. One-way latch: later swaps load in the background
    // but must not bring the preview back.
    var firstEnvironmentLoaded by remember { mutableStateOf(false) }
    val firstModelFrame = remember {
        derivedStateOf { firstFrame.rendered.value && firstEnvironmentLoaded && modelFramesSeen.value >= MODEL_COVER_FRAMES }
    }
    LaunchedEffect(firstModelFrame.value, stagePresented) {
        if (firstModelFrame.value && stagePresented) homeStagePresented.value = true
    }
    // The first load uses the neutral environment. Later selections keep the complete HDR already
    // on screen until the replacement's skybox and IBL are both ready; the helper also discards a
    // superseded result when the user taps through the list quickly.
    val fallbackEnvironment = rememberEnvironment(environmentLoader)
    var lightingFailed by remember(requestedEnvironment.assetPath, showEnvironment) { mutableStateOf(false) }
    val retiredLighting = remember(environmentLoader) { mutableListOf<Environment>() }
    val lighting = rememberViewerLighting(
        environmentLoader, requestedEnvironment.assetPath, showEnvironment, retiredLighting,
    ) {
        lightingFailed = true
    }
    val loadedEnvironment = lighting?.resource
    val litEnvironmentPath = lighting?.file
    val resolvedLighting = resolveViewerLighting(
        lighting, requestedEnvironment.assetPath, lightingFailed, fallbackEnvironment,
    )
    val showroomDark = homeState?.studioTheme?.studioDark(requestedDark, lightingReady = resolvedLighting.canCapture)
        ?: requestedDark
    val showroomPalette = if (showroomDark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light
    val viewerEnvironment = resolvedLighting.environment
    if (resolvedLighting.firstLoadComplete) firstEnvironmentLoaded = true

    // The backend can finish before TextureView acquires a usable buffer. Count only time
    // spent waiting on the visible home tab. A late good frame clears the retry state.
    val homeReady = homeStagePresented.value && homeCapture?.hasPresentedFrame == true &&
        stagePresented && stageShowsSelection
    val modelFailed = bundledModel != null && bundledModel.assetPath == selectedModel.assetPath &&
        bundledModel.instance == null && activeModelInstance == null
    var homeTimedOut by remember(selectedModel, homeVisible, homeReady) { mutableStateOf(false) }
    LaunchedEffect(homeState, selectedModel, homeVisible, homeReady) {
        homeTimedOut = awaitHomeTimeout(visible = homeState != null && homeVisible, ready = homeReady)
    }
    val homeStage = resolveHomeStage(homeReady, modelFailed || homeCapture?.readFailed == true, homeTimedOut)
    val homeError = homeState != null && homeStage == HomeStage.Error
    val renderReady = homeState == null || (homeVisible && homeStage == HomeStage.Ready)
    val homeSceneReady = remember(homeStage) { mutableStateOf(homeStage == HomeStage.Ready) }
    // No frame reports that the scene has come to rest, so the clock takes the rate off the badge.
    LaunchedEffect(liveFps, fpsMeter) {
        snapshotFlow { liveFps.intValue > 0 }.collectLatest { shown ->
            while (shown) {
                delay(LIVE_FPS_CHECK_MILLIS)
                if (fpsMeter.isStale(System.nanoTime())) liveFps.intValue = 0
            }
        }
    }
    // Lit by the showroom's own studio map: tone-mapped with PBR Neutral and without the SDK's
    // sun, whose hard overhead glint the studio's softbox replaces.
    val showroomLit = ShowroomMath.isShowroom(litEnvironmentPath)
    // The showroom is drawn unless the user shows the map itself as the background. Gated on the
    // skybox actually being there, not on the toggle alone: turning the environment on reloads
    // the HDR with its skybox, and the one still on screen meanwhile has none.
    val showroomStaged = !(showEnvironment && loadedEnvironment?.skybox != null)
    LaunchedEffect(viewerEnvironment, iblIntensity, litEnvironmentPath) {
        viewerEnvironment.indirectLight?.intensity = ShowroomMath.baseIntensity(litEnvironmentPath) * iblIntensity
        // `IndirectLight` is a raw Filament object — the SDK hands it out and never sees it
        // again — so dimming it reaches the engine and nothing else. Under `OnDemand` the new
        // ambient would sit there with no frame coming to show it (#3718).
        renderInvalidator.requestRender()
    }
    // With the environment hidden, the model stands in the showroom: its backdrop replaces the
    // map's skybox (`copy` shares the environment's Filament handles and is never itself
    // destroyed; the backdrop belongs to the stage).
    val stagedEnvironment = remember(viewerEnvironment, showroomStaged, showroom) {
        if (showroomStaged) viewerEnvironment.copy(skybox = showroom.skybox) else viewerEnvironment
    }
    ShowroomToneMapping(engine, view, neutral = showroomLit, requestRender = renderInvalidator::requestRender)
    // The arrival (#3406) — camera fly-in and model settle, started together and gated on
    // the frame that actually SHOWS the model. Keying these on `bounds` alone (what the
    // settle used to do) spent the whole animation behind the loading cover: the model was
    // measured seconds before the backend finished linking its materials, so by the time
    // anything was on screen the spring had long since come to rest. `firstModelFrame` is
    // the same latch the cover releases on, so the entrance plays *as* the scene appears.
    // Home, QA and reduced motion start at rest, including the frame before this effect runs.
    val modelPresented = firstModelFrame.value
    // #3543 — a unit-less mesh a couple of units across is metre-authored, not a 2 mm part. The
    // viewer frames it correctly either way now, so this is a question, asked once, about what the
    // file MEANT — never a silent rescale, and never a hidden setting.
    val suggestedUnit = remember(bounds, loadedUnit, openedFile) {
        val name = openedFile?.displayName ?: return@remember null
        if (OpenedModelIntent.unitLessFormat(name) == null) return@remember null
        val extents = bounds?.extents ?: return@remember null
        ModelUnitGuess.suggestFromLoaded(maxOf(extents.x, extents.y, extents.z), loadedUnit)
    }
    val unitSheetSuggestion = unitSheetSuggestion(
        suggestedUnit, modelPresented, unitAnswered || file.converting, qaMode = DemoSettings.qaMode,
    )
    LaunchedEffect(bounds, recenterGeneration, modelPresented, animateEntrance) {
        if (bounds == null) return@LaunchedEffect
        entranceProgress.snapTo(initialProgress)
        fitProgress.snapTo(initialProgress)
        entranceOwner.set(bounds)
        if (!animateEntrance) {
            renderInvalidator.requestRender()
            return@LaunchedEffect
        }
        if (!modelPresented) return@LaunchedEffect
        // The frame that shows the model is followed by the ones its upload drops. The flight
        // below advances by capped frame steps (see [flyToOne]) so those gaps cannot eat it,
        // and waiting for a steady pace first keeps it from starting inside them.
        io.github.sceneview.demo.awaitSteadyFrames()
        launch { fitProgress.animateTo(1f, SceneViewTokens.Motion.spring()) }
        // The flight is read by the camera manipulator from inside the render loop; wake it.
        renderInvalidator.requestRender()
        entranceProgress.flyToOne(CAMERA_ENTRANCE_MILLIS, ViewerOpeningMove.easing)
    }
    // Back closes transient chrome before leaving the demo.
    val panels = ViewerPanels(
        animationBarOpen, animationNames,
        sheetVisible = modelPicker.open || environmentSheetOpen || unitSheetSuggestion != null,
    )
    if (homeState != null) PublishHomeViewerSheet(panels.sheetVisible)
    // Register before DemoScaffold so its full-screen and settings handlers keep priority.
    // Home owns its root navigation. Only the standalone viewer steps back through model picks.
    val modelSwapped = openedFile == null && selectedModel != BUNDLED_VIEWER_MODELS.first()
    val navigateBack = viewerBackAction(
        closePanel = if (panels.handlesBack) ({
            animationBarOpen = false
            modelPicker.open = false
            environmentSheetOpen = false
            if (unitSheetSuggestion != null) unitAnswered = true
        }) else null,
        previousLevel = if (homeState == null && modelSwapped) ({
            onSelectModel(BUNDLED_VIEWER_MODELS.first())
        }) else null,
        exit = onBack,
    )
    // Leave an idle viewer to NavHost so the predictive gesture can seek its transition.
    BackHandler(
        enabled = panels.backEnabled(standalone = homeState == null, modelSwapped),
        onBack = navigateBack,
    )

    // Draw from the offline showcase models in shuffle-bag order, avoiding the current model.
    val rollSurprise: () -> Unit = {
        SurpriseRolls.next(selectedModel.assetPath)?.let { path ->
            onSelectModel(BUNDLED_VIEWER_MODELS.first { it.assetPath == path })
        }
    }

    // `sample_interaction.control` for the dock and the Surprise pill.
    val telemetrySampleId = LocalSampleId.current
    val logControl: (String) -> Unit = { logSampleInteraction(telemetrySampleId, it) }

    var gestureSeen by remember { mutableStateOf(homeState?.gestureSeen ?: true) }
    val gestureStart = remember { floatArrayOf(0f, 0f) }
    val touchSlop = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop
    var snippetShown by remember { mutableStateOf(!gestureSeen) }
    val hintFits = homeGestureHintFits()

    DemoScaffold(
        // An opened file is titled with its own name: the user came here from their file
        // manager or a share sheet, and "Model Viewer" would not tell them it worked.
        title = openedFile?.takeIf { modelPresented && it.location == presentedLocation }?.displayName
            ?: stringResource(R.string.demo_model_viewer_screen_title),
        onBack = navigateBack,
        assetSource = assetSource,
        firstFrameRendered = firstModelFrame.takeIf { homeState == null }.takeUnless { fileRejected },
        sceneReady = if (homeState != null) homeSceneReady else firstModelFrame,
        onSamples = onSamples,
        homeLiveFps = if (homeState != null) liveFps else null,
        homeCodePill = homeCodePillShown(snippetShown),
        modeSwitch = if (homeState != null) null else io.github.sceneview.demo.LocalDemoModeSwitch.current,
        topOverlay = if (homeState != null && homeLockupFits()) {
            {
                AnimatedVisibility(visible = !gestureSeen && !homeError, enter = fadeIn(), exit = fadeOut()) {
                    HomeComposeLockup(
                        modelName = codeNameOf(selectedModel.takeIf { streamedFileUrl == null }),
                        onSnippetShown = { snippetShown = it },
                    )
                }
            }
        } else null,
        // A demo keeps its existing loading cover. The home scene uses the supplied full-frame
        // model poster inside the scene slot, gated by the textured model's backend presentation.
        loadingLabel = stringResource(R.string.demo_model_viewer_loading),
        controls = {
            // Camera-distance slider — makes zoom discoverable without a pinch
            // gesture (and Maestro-testable, see #1571). The displayed value is
            // the slider override when set, otherwise the live auto-fit radius.
            // #3426 — the range used to be a fixed `0.5f..10f`, which is meaningless for a model
            // that auto-fits at 0.4 m (the slider could only ever push it away) or at 90 m (the
            // slider could not reach it at all). It is now the same bounds-relative window the
            // pinch is clamped to, so both controls span the subject rather than a guessed metre
            // range.
            // #3821 — `value` used to clamp into the valid window while `valueText` read the
            // raw, unclamped distance: whenever a re-frame shifted the window, the thumb
            // snapped to a bound but the label kept showing the stale unclamped number, so
            // the two visibly disagreed. Both now read the same clamped value.
            val clampedSliderDistance = (sliderDistance ?: autoFitRadius)
                .coerceIn(autoFitRadius * VIEWER_MIN_ZOOM_FACTOR, autoFitRadius * VIEWER_MAX_ZOOM_FACTOR)
            LabeledSlider(
                label = stringResource(R.string.viewer_camera_distance),
                value = clampedSliderDistance,
                onValueChange = {
                    setDistance(it)
                    // Like the IBL intensity fix above (#3718), this write reaches the camera
                    // manipulator through a plain state read, not a gesture the `OnDemand`
                    // render loop's own bookkeeping can see — without this the model's on-screen
                    // size only caught up once some unrelated touch invalidated a frame.
                    renderInvalidator.requestRender()
                },
                valueRange = (autoFitRadius * VIEWER_MIN_ZOOM_FACTOR)..(autoFitRadius * VIEWER_MAX_ZOOM_FACTOR),
                valueText = "%.1f×".format(LocalLocale.current.platformLocale, clampedSliderDistance / autoFitRadius.coerceAtLeast(0.001f)),
            )
            Row(Modifier.fillMaxWidth().toggleable(spinning) { setSpin(it) }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.viewer_spin_scene))
                Switch(spinning, null)
            }
        },
        dock = listOf(
            DockItem(Icons.Outlined.Category, stringResource(R.string.demo_model_picker_title), {
                modelPicker.open = true; logControl("models")
            }),
            DockItem(Icons.Outlined.WbSunny, stringResource(R.string.home_scene_light), {
                environmentSheetOpen = true; logControl("lighting")
            }),
        ) + (
            if (dockAnimates(animationNames, home = homeState != null, presented = presentedInstance != null)) listOf(
            DockItem(
                icon = Icons.Outlined.PlayCircle,
                label = stringResource(R.string.viewer_dock_animate),
                onClick = { animationBarOpen = !animationBarOpen; logControl("animate") },
                selected = panels.animationBarVisible,
                enabled = renderReady,
                caption = if (homeState != null) homeAnimateCaption() else stringResource(R.string.viewer_dock_animate),
            ),
        ) else if (homeState != null) listOf(
            DockItem(
                icon = Icons.Outlined.PlayCircle,
                label = stringResource(R.string.home_dock_spin),
                onClick = { setSpin(!spinning); logControl("spin") },
                selected = spinning,
                enabled = renderReady,
                caption = stringResource(R.string.home_dock_spin),
            ),
        ) else emptyList()) +
            listOf(DockItem(Icons.Outlined.RestartAlt, stringResource(R.string.viewer_dock_recenter), {
                logControl("recenter")
                roundTripRef.value?.recenter()
                recenterGeneration++
                // A drag pauses the turntable and Reset brings it back, unless the user turned it off.
                if (homeState?.spinWanted == true) spinScene = true
                // The controller's flight starts outside composition; wake the on-demand loop.
                renderInvalidator.requestRender()
            }, enabled = renderReady)),
        // The animation bar is always composed when the model has clips, so it can slide
        // in and out with the standard M3 enter/exit instead of appearing and vanishing
        // between frames (#3406). An `AnimatedVisibility` that is not visible measures
        // zero, so the scaffold's measured bottom band is unchanged while it is closed.
        bottomOverlay = {
            AnimatedVisibility(visible = !gestureSeen && !homeError && hintFits, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    stringResource(R.string.home_scene_gesture_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = io.github.sceneview.demo.theme.LocalStageChrome.current.onGlassMuted,
                    modifier = Modifier.testTag("home-scene-gesture-hint"),
                )
            }
            // #3585 — the six bundled showcase models are available to Surprise me in every build.
            // HD pack: while an HD entry shows its stand-in, the pill names the HD model and says
            // how far along it is ("Flight Helmet · downloading 34 %"). Tapping it when nothing is
            // running asks to download now, with the size stated first. It stays on "loading"
            // until the HD model is in the scene, and leaves then.
            if (hdPillShown && hdAsset != null) {
                // The pill narrates THIS model's file and job: each model downloads on its own tap,
                // one file at a time, so while another one is on the wire this one is queued.
                val status = hdAssetStatus
                val hdFailed = hdLoadFailed || (hdFileLocation == null && status == HdPackStatus.Failed)
                val hdPillBusy = !hdFailed && (
                    hdFileLocation != null || status is HdPackStatus.Downloading || status == HdPackStatus.Queued
                    )
                val ownFraction = (status as? HdPackStatus.Downloading)?.fraction
                val hdLabel = when {
                    hdFailed -> stringResource(R.string.hd_pill_failed)
                    hdFileLocation != null -> stringResource(R.string.hd_pill_loading)
                    status == HdPackStatus.Queued -> stringResource(R.string.hd_pill_queued)
                    status is HdPackStatus.Downloading ->
                        stringResource(R.string.hd_pill_downloading, ((ownFraction ?: 0f) * 100).toInt())
                    status == HdPackStatus.WaitingForWifi -> stringResource(R.string.hd_pill_waiting_wifi)
                    status == HdPackStatus.WaitingForNetwork -> stringResource(R.string.hd_pill_waiting_network)
                    // The size of this model's own file, not of the whole pack.
                    else -> stringResource(R.string.hd_pill_download, hdPackSize(context, hdAsset.bytes))
                }
                GlassActionPill(
                    icon = Icons.Outlined.HighQuality,
                    // Names what the tap gets — the stand-in on screen is another model.
                    subject = hdAsset.title,
                    label = hdLabel,
                    onClick = {
                        // A file on disk that failed to load retries the load; anything else
                        // asks to download now, size first.
                        if (hdLoadFailed) hdRejectedLocation = null else hdDialogOpen = true
                    },
                    loading = hdPillBusy,
                    progress = ownFraction?.takeIf { hdFileLocation == null },
                    // What the pill says, then what a tap does when it opens the download dialog.
                    contentDescription = stringResource(R.string.glass_pill_subject_label, hdAsset.title, hdLabel)
                        .let { if (hdPillBusy || hdLoadFailed) it else stringResource(R.string.hd_pill_hint, it) },
                )
            }
            if (homeState == null) {
                GlassActionPill(
                    icon = Icons.Filled.Shuffle,
                    label = stringResource(R.string.demo_model_viewer_surprise),
                    onClick = { logControl("surprise"); rollSurprise() },
                    contentDescription = stringResource(R.string.demo_model_viewer_surprise_hint),
                )
            }
            AnimatedVisibility(
                visible = panels.animationBarVisible,
                enter = fadeIn(SceneViewTokens.Motion.fade()) +
                    expandVertically(SceneViewTokens.Motion.spring(), expandFrom = Alignment.Bottom),
                exit = fadeOut(SceneViewTokens.Motion.fade()) +
                    shrinkVertically(SceneViewTokens.Motion.spring(), shrinkTowards = Alignment.Bottom),
            ) {
                AnimationBar(animationNames, selectedAnimation, clipPlaying, animationProgress,
                    onPlayingChange = { animationPlaying = it; animationAsked = it },
                    onClipChange = { selectedAnimation = it; animationProgress = 0f },
                    onProgressChange = {
                        animationProgress = it
                        activeModelInstance?.animator?.takeIf { selectedAnimation in 0 until it.animationCount }?.let { animator ->
                            animator.applyAnimation(selectedAnimation, it * animator.getAnimationDuration(selectedAnimation))
                            animator.updateBoneMatrices()
                            renderInvalidator.requestRender()
                        }
                    })
            }
        },
        dockAccent = if (homeState != null && arSupported == false) {
            DockItem(
                icon = Icons.Filled.Shuffle,
                label = stringResource(R.string.home_dock_surprise),
                onClick = { logControl("surprise"); rollSurprise() },
                enabled = renderReady,
                inlineLabel = true,
            )
        } else {
            DockItem(Icons.Filled.ViewInAr, stringResource(R.string.scan_result_view_ar), {
                val handoff = placement ?: return@DockItem
                logControl("view_in_ar")
                if (homeState != null) {
                    io.github.sceneview.demo.telemetry.Telemetry.nextOpenSource = io.github.sceneview.demo.telemetry.OpenSource.HomeScene
                }
                DemoSettings.requestPlacement(handoff)
            }, enabled = canViewInAr(renderReady, arSupported, placement != null),
                inlineLabel = homeState != null)
        },
        chromeToggleOnTap = homeState == null,
        qaCleanHomeFrame = homeState != null && DemoSettings.qaCleanHomeFrame,
        // The Lighting sheet is opaque (`surfaceContainer`) with no dimming scrim; on Home, Settings
        // is also opaque so the bottom navigation bar (`3D | AR | About`) cannot bleed behind it.
        dockHidden = environmentSheetOpen,
        opaqueSheet = homeState != null,
        themedStage = true,
    ) {
        // The scene fills the viewport edge to edge; the chrome floats over it. Framing
        // therefore needs the band the chrome leaves visible: the identity row at the top
        // (provided by the scaffold) and the dock band plus the navigation bar at the bottom.
        //
        // #4053 — or the glass sheet over the scene, when one is open and taller than the dock:
        // the Lighting sheet, or the scaffold's settings sheet at its peek. Both are glass so the
        // model can be watched while it changes, and the model used to lose its lower third
        // under them. The framing below fits the band above the sheet, and `EasedFraming` flies
        // the camera there and back as the sheet opens and closes — the model is never moved.
        //
        // #4326 — that is the upright window. On a phone held sideways the band is a strip:
        // aiming past the model to lift it there tilts the shot, and the model ended half behind
        // the dock. There the cover goes to the SDK as `contentPadding` instead — see below.
        val compactHeight = isDemoCompactHeight()
        val topInset = LocalDemoChromeTopInset.current
        val homeChrome = LocalHomeChromeState.current
        // Only a held scene ends above the rail and tabs. A scene that grew into
        // their space needs the full sheet cover, just like a standalone viewer.
        val railAndTabsPx = if (homeChrome?.holdSceneHeight == true) homeChrome.railAndTabsPx else 0
        val homeBar = with(LocalDensity.current) { railAndTabsPx.toDp() }
        val lightingOverlap = demoSceneSheetCover(environmentSheetCover, homeBar)
        val sheetCover = maxOf(lightingOverlap, demoSceneSheetCover(LocalDemoSheetCover.current, homeBar))
        // Full screen (#4558): no dock to keep the model above, and no sheet — the model takes the
        // whole window, and gets its band back on the way out.
        val fullScreen = LocalDemoFullScreen.current
        val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val modelBand = viewerModelBand(home = homeState != null)
        val bottomInset = if (fullScreen) {
            navigationBottom
        } else {
            maxOf(modelBand.bottom, sheetCover)
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // A phone held sideways (#4326): the lens projects into the area the chrome and the
            // sheets leave free, wherever they are right now, so the model is drawn — and picked —
            // there. The scaffold's sheet reports its real position; the Lighting sheet reports
            // where it settles, eased here over the same time the upright framing takes to follow
            // it. Read there only: an upright window must not recompose with a moving sheet.
            val lightingCover = animateDpAsState(
                targetValue = lightingOverlap,
                animationSpec = tween(FRAMING_SETTLE_MILLIS, easing = FastOutSlowInEasing),
                label = "lightingCover",
            )
            val sceneFrame = if (compactHeight) {
                demoSceneFrame(cover = viewerSceneCover(LocalDemoSceneCover.current, lightingCover.value))
            } else {
                null
            }
            val restingAspect = sceneFrame?.restingAspect
            // The bundled posters show the first, folded pose. Hold their exact shot while
            // it is still, then let the existing framing settle make room for the wingbeat.
            // A restored turn, clip position or sheet already needs the live framing.
            val posterPose = restFill < 1f && homeState != null && sheetCover == 0.dp &&
                (!homeStagePresented.value || (!spinning && !clipPlaying)) &&
                homeState.yaw == 0f && animationProgress == 0f
            val framing = remember(
                bounds, maxWidth, maxHeight, modelBand.top, bottomInset, restingAspect,
                homeState != null, restFill, posterPose, phoenix,
            ) {
                viewerHomeFraming(
                    extents = bounds?.extents ?: return@remember null,
                    viewportWidth = maxWidth.value,
                    viewportHeight = maxHeight.value,
                    topInset = modelBand.top.value,
                    bottomInset = bottomInset.value,
                    restingAspect = restingAspect,
                    restFill = restFill,
                    posterPose = posterPose,
                    phoenix = phoenix,
                    fill = if (homeState != null) HOME_VIEWER_FILL else DemoMath.VIEWER_FILL,
                    horizontalFill = if (homeState != null) HOME_VIEWER_HORIZONTAL_FILL else DemoMath.VIEWER_HORIZONTAL_FILL,
                )
            }
            // Published for the "Camera distance" slider. A `SideEffect`, not a
            // `LaunchedEffect`: the effect ran a frame after the framing it reported, so the
            // settle drop and the near plane below were sized for the previous model for a frame.
            SideEffect { framing?.let { if (autoFitRadius != it.distance) autoFitRadius = it.distance } }
            // Same frame as the framing itself, for the scene below.
            val fitRadius = framing?.distance ?: autoFitRadius
            val easedFraming = remember { EasedFraming() }
            val window = LocalWindowInfo.current.containerSize
            val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
            val lastLayout = remember { arrayOf(FramingState(window, viewport, topInset, navigationBottom)) }
            val layout = framingMode(lastLayout[0], window, viewport, topInset, navigationBottom)
            val snap = layout.mode == FramingMode.Snap
            LaunchedEffect(window) {
                // Count real frames even when no further measurement triggers composition.
                repeat(layout.framesLeft) {
                    withFrameNanos { lastLayout[0] = lastLayout[0].nextFrame() }
                }
            }
            // Keep the controller from starting a second glide after an orbit, even
            // if we recompose again before its next camera update.
            val snappedForFit = remember(window, viewport, framing, bounds) { snap }
            val framingBlend = remember { Animatable(1f) }
            var framingEaseGeneration by remember { mutableStateOf(0) }
            // A full-screen toggle (#4558) re-frames on `motion-focus`, the chrome's own move; an
            // inset settling or a sheet keeps the short settle.
            val framedFullScreen = remember { booleanArrayOf(fullScreen) }
            var framingEaseIsFocus by remember { mutableStateOf(false) }
            SideEffect {
                lastLayout[0] = layout
                val focusMove = framedFullScreen[0] != fullScreen
                framedFullScreen[0] = fullScreen
                if (easedFraming.retarget(framing, bounds, framingBlend.value, snap)) {
                    framingEaseIsFocus = focusMove
                    framingEaseGeneration++
                }
                if (snap) {
                    framingEaseGeneration = 0
                    renderInvalidator.requestRender()
                }
            }
            // Cancel an old ease on rotation. A sheet's layout pass alone must not restart it.
            LaunchedEffect(framingEaseGeneration) {
                if (snap || framingEaseGeneration == 0) return@LaunchedEffect
                framingBlend.snapTo(0f)
                easedFraming.release()
                renderInvalidator.requestRender()
                if (framingEaseIsFocus) {
                    framingBlend.flyToOne(SceneViewTokens.Motion.focusMillis, SceneViewTokens.Ease.expressive)
                } else {
                    framingBlend.flyToOne(
                        FRAMING_SETTLE_MILLIS,
                        androidx.compose.animation.core.FastOutSlowInEasing,
                    )
                }
            }
            // Camera orbits; the model stays fixed at its glTF pose. The resting pose is flown
            // to when the model lands (#3406) and then held live.
            //
            // #3403 / #3404 — the manipulator is deliberately reset on the CONTENT ONLY. A
            // Filament manipulator carries the whole camera pose, so rebuilding it discards the
            // user's orbit and snaps the camera back to the front view. The previous
            // `remember(framing, modelCenter, recenterGeneration, sliderDistance)` did exactly
            // that on every zoom-slider step (#3403), and again the first time the chrome measured
            // its identity row and moved the framing insets (#3404) — a visible "décroché" from a
            // control that must not touch the camera at all. Framing, pivot and zoom are read live
            // through providers now, so a settling inset or a zoom change moves the distance and
            // nothing else.
            val liveFraming = androidx.compose.runtime.rememberUpdatedState(framing)
            // Read by providers the manipulator captured at creation: everything it touches is
            // remembered or a state read, never this composition's `framing`.
            val aimFraming = { easedFraming.current(framingBlend.value) ?: liveFraming.value }
            val liveCenter = androidx.compose.runtime.rememberUpdatedState(modelCenter)
            val liveEyeFloor = androidx.compose.runtime.rememberUpdatedState(
                bounds?.takeIf { showroomStaged }?.halfExtent?.let {
                    stageFloorY + ShowroomMath.MIN_EYE_HEIGHT_EXTENTS * 2f * maxOf(it.x, it.y, it.z)
                },
            )
            val livePivot = {
                val f = aimFraming()
                val c = liveCenter.value
                if (f == null) c
                else Position(c.x, c.y + f.targetOffset.second, c.z + f.targetOffset.third)
            }
            // The controller owns Recenter. Only a new subject restarts this authored source;
            // its captured eye is held until the entrance effect starts its progress at zero.
            // ONE instance for the screen, started over for each model rather than rebuilt: since
            // #3932 `SceneView` glides the camera from the pose on screen to a NEW manipulator's
            // pose over 0.6 s. A manipulator rebuilt per model therefore framed the next model
            // from the previous one's distance while the entrance below was already flying: the
            // Apollo capsule (3.9 m, real size) arrived as one full-screen sepia close-up, then a
            // shrinking one, behind its poster; the next model after it arrived as a speck.
            // The content this manipulator frames; `entranceProgress` only counts for it once
            // the entrance effect has claimed it (see `entranceOwner`).
            val manipulatorContent = remember { java.util.concurrent.atomic.AtomicReference<Any?>(null) }
            val manipulatorInstance = remember { java.util.concurrent.atomic.AtomicReference<Any?>(null) }
            // Whether any model has been on stage yet (see the zoom reset below).
            val stageHadModel = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
            val restoredOrbit = remember { booleanArrayOf(false) }
            val cameraManipulator = remember {
                EntranceCameraManipulator(
                    eye = {
                        val f = aimFraming()
                        val c = liveCenter.value
                        if (f == null) Position(c.x, c.y, c.z + 1.4f)
                        else Position(c.x, c.y + f.eyeOffset.second, c.z + f.eyeOffset.third)
                    },
                    target = livePivot,
                    progress = {
                        if (!liveAnimateEntrance.value) 1f
                        else if (entranceOwner.get() === manipulatorContent.get()) entranceProgress.value else 0f
                    },
                    fitDistance = { liveFraming.value?.distance ?: 1.4f },
                    // The web viewer's floor: the eye stays 2 % of the subject's size above it.
                    minEyeHeight = { liveEyeFloor.value },
                    // ...and looks down at it by a few degrees at least: lower, the lit floor
                    // and the backdrop meet in a line (the web's unlit floor does not).
                    minEyeElevationDegrees = ShowroomMath.MIN_EYE_ELEVATION_DEGREES,
                )
            }
            val roundTripCamera = io.github.sceneview.demo.ui.viewer.rememberViewerDoubleTap(
                screen = if (homeState == null) "model-viewer" else "model-viewer-home",
                source = cameraManipulator,
                homeEye = { aimFraming()?.let { f ->
                    Position(modelCenter.x, modelCenter.y + f.eyeOffset.second, modelCenter.z + f.eyeOffset.third)
                } ?: Position(modelCenter.x, modelCenter.y, modelCenter.z + 1.4f) },
                homeTarget = livePivot,
                key = activeModelInstance,
                contentReady = activeModelInstance != null && framing != null,
                modelPolicy = io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.AuthoredEntrance,
                framingAlreadyEased = snappedForFit || easedFraming.isEasing(framingBlend.value),
                onAuthoredEntrance = { eye -> io.github.sceneview.demo.ui.viewer.seedViewerEntrance(cameraManipulator, eye) },
                modelCenter = modelCenter,
                distanceOverride = sliderDistance,
                minZoomFactor = VIEWER_MIN_ZOOM_FACTOR,
                maxZoomFactor = VIEWER_MAX_ZOOM_FACTOR,
                onDistanceChange = { value ->
                    val latest = if (homeState != null) homeDistance else DemoSettings.cameraDistance
                    if (latest == sliderDistance) setDistance(value)
                },
                onInteraction = { spinScene = false },
                constrainEye = { eye, target ->
                    val pitched = io.github.sceneview.demo.clampOrbitEyePitch(eye, target)
                    liveEyeFloor.value?.let { floor ->
                        io.github.sceneview.demo.clampOrbitEyeHeight(
                            pitched, target, floor, ShowroomMath.MIN_EYE_ELEVATION_DEGREES,
                        )
                    } ?: pitched
                },
            )
            // A new model on stage: what a rebuilt manipulator used to start from — no orbit, no
            // captured flight, the content it frames. Applied with the node, so the first frame
            // that draws the model is aimed for it.
            SideEffect {
                if (manipulatorInstance.get() !== activeModelInstance) {
                    // The zoom belongs to the model it was set on. `DemoSettings.cameraDistance` is
                    // one absolute distance in metres: carried over, a pinch-out on 6 cm earbuds
                    // left the next helmet a speck off to the side, and a pinch-in left it filling
                    // the screen (QA pass 2026-10-16). The first model keeps it — that is the
                    // `camera_distance` deep link, set before anything is on stage.
                    if (stageHadModel.getAndSet(activeModelInstance != null || stageHadModel.get())) {
                        setDistance(null)
                    }
                    manipulatorInstance.set(activeModelInstance)
                    manipulatorContent.set(bounds)
                    io.github.sceneview.demo.ui.viewer.seedViewerEntrance(cameraManipulator, roundTripRef.value?.snapshot()?.shown?.position)
                    if (shouldRestoreViewerOrbit(cameraModelKey, restoredOrbit[0], homeState?.cameraSnapshotModelKey)) {
                        homeState?.eye?.let { eye ->
                            entranceOwner.set(bounds)
                            homeState.cameraSnapshot?.let(roundTripCamera::restore)
                                ?: roundTripCamera.restorePose(eye, homeState.pivot ?: livePivot())
                        }
                        restoredOrbit[0] = true
                    }
                }
                roundTripRef.value = roundTripCamera
            }
            val liveInstance = androidx.compose.runtime.rememberUpdatedState(activeModelInstance)
            val liveCameraModelKey = androidx.compose.runtime.rememberUpdatedState(cameraModelKey)
            androidx.compose.runtime.DisposableEffect(cameraManipulator) {
                onDispose {
                    if (liveInstance.value != null && homeState != null) {
                        homeState.entranceProgress = entranceProgress.value
                        homeState.fitProgress = fitProgress.value
                        homeState.cameraSnapshot = roundTripCamera.snapshot()
                        homeState.cameraSnapshotModelKey = liveCameraModelKey.value
                        homeState.eye = roundTripCamera.snapshot().shown?.position
                        homeState.pivot = roundTripCamera.currentTarget()
                    }
                }
            }
            // #3543 — the near plane moves with the subject. The library default is 1 cm, which
            // is in front of a metre-scale model and *behind* a millimetre-scale one: a 2 mm mesh
            // frames at ~5 mm, so a fixed 1 cm near plane clips it away entirely and no amount of
            // recentring brings it back. `viewerNearPlane` keeps the default for everything that
            // already worked and only tightens it for a subject smaller than it.
            // The product-shot lens: a moderate telephoto flattens the bonnet a 28 mm wide angle
            // bulged towards the lens, as a car configurator or a product page frames it.
            val cameraNode = rememberCameraNode(engine) { focalLength = VIEWER_FOCAL_LENGTH_MM }
            // In the frame the radius changes, not one later (see `fitRadius`).
            SideEffect {
                val near = DemoMath.viewerNearPlane(fitRadius)
                if (cameraNode.near != near) cameraNode.near = near
            }
            // The showroom lights the subject with its own studio alone: the SDK's sun and fill
            // laid a second, unrelated glint on every car body. Every other map keeps them.
            val mainLight = rememberMainLightNode(engine)
            val fillLight = rememberFillLightNode(engine)
            // The stage follows the look in the composition that changes it, and the eye after
            // every presented frame: the fog's horizon band sits at the eye's height.
            SideEffect {
                val look = ShowroomStage.Look(
                    palette = showroomPalette,
                    isDark = showroomDark,
                    neutral = showroomLit,
                    irradiance = ShowroomMath.upwardIrradiance(litEnvironmentPath),
                    baseIntensity = ShowroomMath.baseIntensity(litEnvironmentPath),
                    slider = iblIntensity,
                    exposure = ShowroomMath.exposure(
                        cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity,
                    ),
                    lights = !showroomLit,
                    staged = showroomStaged,
                    center = modelCenter,
                    floorY = stageFloorY,
                    radius = stageRadius,
                )
                if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
            }
            // The subject mirrored in the showroom floor, as on the web viewer's /view. Not on a
            // low-RAM device, the bottom rung of the home hero's tiers: a second render of the
            // subject every other frame while the eye moves costs the Pixel 4a about 7 % of its
            // frames, a low-RAM GPU more than it has.
            val reflectionAllowed = remember(context) {
                context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice != true
            }
            val settleLift = fitRadius * 0.02f * (1f - fitProgress.value).coerceAtLeast(0f)
            val reflectionOn = reflectionAllowed && showroomStaged
            val stageOnFrame: (Long) -> Unit = remember(
                onFrame,
                homeCapture,
                showroomDark,
                showroom,
                showroomReflection,
                cameraNode,
                renderInvalidator,
            ) {
                { nanos ->
                    onFrame(nanos)
                    if (homeCapture?.onFrame(showroomDark) == true) renderInvalidator.requestRender()
                    if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                    // The floor's mirror image follows the eye one frame behind it.
                    if (showroomReflection.onFrame()) renderInvalidator.requestRender()
                }
            }
            SideEffect {
                // A model or HDR still loading must never label the previous pixels as the new pick.
                val captureKey = if (homeStagePresented.value && stageShowsSelection && stagePresented &&
                    resolvedLighting.canCapture
                ) homeState?.posterKey(showroomDark) else null
                if (homeCapture != null && homeCapture.key != captureKey) {
                    homeCapture.key = captureKey
                    // Seed the cover as soon as the first real image is available, before any exit.
                    if (captureKey != null) renderInvalidator.requestRender()
                }
            }
            // Both layers use this exact viewport, below the same root tabs and scene chrome.
            // Recapture posters from these bounds, rather than from the full device window.
            Box(
                modifier = Modifier.fillMaxSize().then(
                    if (homeState != null) Modifier
                        .testTag("home-scene-viewport")
                        .onGloballyPositioned { coordinates ->
                            val origin = coordinates.positionInWindow()
                            homeCapture?.bounds = android.graphics.Rect(
                                origin.x.toInt(), origin.y.toInt(),
                                origin.x.toInt() + coordinates.size.width, origin.y.toInt() + coordinates.size.height,
                            )
                            if (io.github.sceneview.demo.BuildConfig.DEBUG) {
                                android.util.Log.d("HomeSceneViewport",
                                    "sizePx=${coordinates.size.width}x${coordinates.size.height} originPx=${coordinates.positionInWindow()}")
                            }
                        }
                    else Modifier,
                ),
                propagateMinConstraints = true,
            ) {
                SceneView(
                    modifier = Modifier.matchParentSize(),
                    // The home texture can be read synchronously before its engine is released.
                    surfaceType = if (homeState != null) io.github.sceneview.SurfaceType.TextureSurface
                        else io.github.sceneview.SurfaceType.Surface,
                    renderInvalidator = renderInvalidator,
                    lifecycle = sceneLifecycle,
                    onFrame = stageOnFrame,
                    engine = engine,
                    modelLoader = modelLoader,
                    materialLoader = materialLoader,
                    environmentLoader = environmentLoader,
                    view = view,
                    environment = stagedEnvironment,
                    mainLightNode = mainLight.takeUnless { showroomLit },
                    fillLightNode = fillLight.takeUnless { showroomLit },
                    // OFF: the camera is aimed at the measured bbox centre, see the framing notes.
                    autoCenterContent = false,
                    contentPadding = sceneFrame?.contentPadding ?: NoContentPadding,
                    cameraNode = cameraNode,
                    cameraManipulator = roundTripCamera,
                    onTouchEvent = { event, hit ->
                        roundTripCamera.touch(event, hit)
                        if (event.actionMasked == android.view.MotionEvent.ACTION_UP ||
                            event.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                        ) homeCapture?.onGestureEnd()
                        if (homeState != null && !gestureSeen) {
                            when (event.actionMasked) {
                                android.view.MotionEvent.ACTION_DOWN -> {
                                    gestureStart[0] = event.x
                                    gestureStart[1] = event.y
                                }
                                android.view.MotionEvent.ACTION_POINTER_DOWN -> gestureSeen = true
                                android.view.MotionEvent.ACTION_MOVE -> if (
                                    kotlin.math.hypot(event.x - gestureStart[0], event.y - gestureStart[1]) > touchSlop
                                ) gestureSeen = true
                            }
                            homeState.gestureSeen = gestureSeen
                        }
                        false // Observe without consuming orbit/pinch input.
                    },
                ) {
                    // Read here and nowhere above: only the scene's content follows the turntable.
                    // A bundled asset authored facing -Z turns to face the camera first (#3828);
                    // a streamed or opened file is shown as authored.
                    val yaw = modelYaw.value + frontYaw
                    SideEffect {
                        val pose = if (reflectionOn && bounds != null && footprint != null) {
                            ShowroomReflection.Pose(
                                center = modelCenter,
                                floorY = stageFloorY - ShowroomMath.FLOOR_DROP_RADII * stageRadius,
                                radius = stageRadius,
                                halfWidth = footprint.x,
                                halfDepth = footprint.z,
                                height = 2f * bounds.halfExtent.y,
                                yawDegrees = yaw,
                                lift = settleLift,
                                isDark = showroomDark,
                            )
                        } else {
                            null
                        }
                        if (showroomReflection.set(showroom.floorMaterial, pose)) renderInvalidator.requestRender()
                    }
                    // The showroom floor and the contact shadows that ground the subject on it.
                    if (bounds != null && footprint != null) {
                        ShowroomFloor(
                            stage = showroom,
                            center = modelCenter,
                            floorY = stageFloorY,
                            radius = stageRadius,
                            halfWidth = footprint.x,
                            halfDepth = footprint.z,
                            yawDegrees = yaw,
                            showFloor = showroomStaged,
                            shadowAlpha = fitProgress.value,
                            contactCore = stageOwner?.airborne != true,
                        )
                    }
                    // The ground grid every viewer shares (#4651), on the floor the model settles onto.
                    if (bounds != null) {
                        ViewerGroundGrid(
                            floorY = stageFloorY,
                            target = modelCenter,
                            isDark = showroomDark,
                            requestRender = renderInvalidator::requestRender,
                        )
                    }
                    activeModelInstance?.let { instance ->
                        // "Spin scene" turns the model about its bounding-box centre, not the glTF
                        // origin: counter-translate the pivot so the centre stays put under the camera.
                        // #3821 — `rotateAroundCentre` and `Rotation(y = …)` share the same sign
                        // convention (both clockwise in (x, z) viewed from +Y down, see
                        // `DemoMath.rotateAroundCentre`'s KDoc). Holding a local point C fixed under a
                        // node rotation of `modelYaw` needs `position = C - Rotate(modelYaw)·C`, i.e.
                        // the SAME signed angle passed to both calls. Passing `-modelYaw` here mismatched
                        // that pairing: the pivot no longer cancelled out, so the whole model swam off
                        // its centre as it spun — at a glance this read as the environment orbiting
                        // rather than a clean model-only spin.
                        val (rx, rz) = DemoMath.rotateAroundCentre(modelCenter.x, modelCenter.z, yaw)
                        ModelNode(
                            modelInstance = instance,
                            // `autoAnimate` plays EVERY clip at once (documented SDK behaviour): on a
                            // character with Idle, Walk, Run… the clips blend into one broken pose,
                            // fists clenched and arms half raised. The viewer plays exactly one clip,
                            // the bar's, from its own loop above — so the node never auto-plays.
                            autoAnimate = false,
                            // No `scaleToUnits` — the model renders at its true glTF size and the
                            // camera adapts to it (#1439). The settle spring sets the model down on
                            // the showroom floor from just above it — never through it, so the
                            // spring's overshoot is held at the floor.
                            position = Position(modelCenter.x - rx, settleLift, modelCenter.z - rz),
                            rotation = Rotation(y = yaw),
                            // Real-world size of an HD file authored in other units (Apollo 11: cm).
                            // `modelCenter` is already scaled, so the spin pivot stays put.
                            scale = Scale(modelScale),
                            // The only renderables the floor's mirror view sees (ShowroomReflection).
                            apply = {
                                renderableNodes.forEach {
                                    it.setLayerMask(ShowroomReflection.MIRROR_LAYER, ShowroomReflection.MIRROR_LAYER)
                                }
                            },
                        )
                    }
                }
                // Only this BoxWithConstraints subcomposition has applied SceneView's new HDR.
                ReleaseRetiredViewerLighting(loadedEnvironment, retiredLighting, environmentLoader::destroyEnvironment)
                if (homeState != null) {
                    io.github.sceneview.demo.ui.home.HomeScenePoster(
                        presented = homeStagePresented.value && homeCapture?.hasPresentedFrame == true,
                        frame = homeState.posterFrame(showroomDark),
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            // After the scene: it re-applies the SDK's render-quality preset when it starts.
            ShowroomViewOptions(
                view = view,
                isDark = showroomDark,
                staged = showroomStaged,
                showroomLit = showroomLit,
                radius = stageRadius,
                requestRender = renderInvalidator::requestRender,
            )
            if (homeState != null) {
                // Even the watch's seconds hand redraws the entire showroom. Let Filament
                // scale its internal targets under load, then redraw at native size on pause.
                val hasClips = animationNames.isNotEmpty()
                LaunchedEffect(view, hasClips, clipPlaying, spinning) {
                    view.dynamicResolutionOptions = homeResolutionOptions(hasClips, clipPlaying, spinning)
                    renderInvalidator.requestRender()
                }
            }
            HomeSceneCaptureEffect(homeCapture, sceneLifecycle)

            // A Museum & Space scan with no model on the stage yet: its own render (the picker
            // card's image, made from the same GLB) stands in, under the pill that says how far
            // the download is — never a spinner over an empty stage, never another model. It stays
            // until the scan's first frame is presented, not merely handed to the scene (#4171).
            val poster = selectedModel.takeIf { !stagePresented && it.assetPath == null }
                ?.let { ModelThumbnails.resourceFor(it.thumbnailName) }
            if (homeError) {
                ViewerLoadError(
                    testTag = ModelViewerTestTags.HOME_STALLED,
                    title = stringResource(R.string.viewer_home_failed),
                    message = stringResource(R.string.demo_loading_stalled_body),
                    onRetry = onRetryHome,
                )
            } else if (fileRejected) {
                ViewerLoadError(
                    testTag = ModelViewerTestTags.FILE_REJECTED,
                    title = stringResource(R.string.viewer_file_failed),
                    message = stringResource(R.string.viewer_file_failed_body),
                    onRetry = { fileAttempt++ },
                    onChooseModel = { modelPicker.open = true },
                )
            } else if (poster != null) {
                Image(
                    painter = painterResource(poster),
                    contentDescription = selectedModel.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = SceneViewTokens.Space.lg)
                        .aspectRatio(SceneViewTokens.Layout.mediaAspect),
                )
            } else if (homeState == null) {
                LoadingScrim(
                    loading = activeModelInstance == null,
                    label = stringResource(R.string.demo_model_viewer_loading),
                )
            }
        }
    }
    modelPicker.Sheet(
        homeState = homeState,
        selectedKey = selectedModel.key.takeIf { streamedFileUrl == null },
        snapshotEngine = engine,
        onModeChange = onModeChange,
        onSelectModel = {
            HdPackPerfProbe.start(it.key)
            if (it.key != selectedModel.key || streamedFileUrl != null || openedFile != null) {
                roundTripRef.value?.modelChanged(io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.AuthoredEntrance)
            }
            onSelectModel(it)
            // A catalogue entry with no stand-in is only its card's still render until its file is
            // in: nothing a pinch or "Spin scene" can move. Fetch it on Wi-Fi now, not on a pill
            // tap the user has no reason to look for (see HdPack.fetchOnWifi).
            val hdId = it.hdAssetId
            if (it.assetPath == null && hdId != null) HdPack.fetchOnWifi(context, hdId)
        },
    )
    if (hdDialogOpen && hdStore != null) {
        HdPackDownloadDialog(
            // This model's own file: a Museum pill never downloads the rest of the pack.
            totalBytes = hdAsset?.bytes ?: hdStore.manifest.missingBytes(hdReadyIds),
            onConfirm = {
                hdDialogOpen = false
                HdPack.downloadNow(
                    context,
                    assetId = hdAsset?.id,
                    // A pick's Wi-Fi fetch parked on mobile data gives way to "now, any network".
                    replaceWifiWait = hdAssetStatus == HdPackStatus.WaitingForWifi,
                )
            },
            onDismiss = { hdDialogOpen = false },
        )
    }
    if (unitSheetSuggestion != null) {
        val extents = bounds?.extents
        ModelUnitSheet(
            loadedExtentMeters = extents?.let { maxOf(it.x, it.y, it.z) } ?: 0f,
            suggested = unitSheetSuggestion,
            loadedUnit = loadedUnit,
            onOpenAt = { unit ->
                file.reopenAt(unit) { name ->
                    withContext(Dispatchers.IO) {
                        OpenedModelIntent.reopenAt(context, name, unit)
                    }
                }
            },
            onDismiss = { unitAnswered = true },
        )
    }
    if (environmentSheetOpen) EnvironmentSheet(
        environments = viewerEnvironments,
        selectedPath = requestedEnvironment.assetPath, intensity = iblIntensity, showEnvironment = showEnvironment,
        // "Showroom" is the default rather than a pick: it follows the theme, white or charcoal.
        onSelect = { picked -> userEnvironment = picked.takeUnless { ShowroomMath.isShowroom(it.assetPath) } },
        onIntensity = { iblIntensity = it }, onShowEnvironment = { showEnvironment = it },
        // Back to the default: the showroom of the current theme.
        onReset = { userEnvironment = null; iblIntensity = 1f; showEnvironment = false },
        onDismiss = { environmentSheetOpen = false },
        onCoveredHeightChange = { environmentSheetCover = it },
    )
    }
}

/** The single-model section owns one picker across model swaps, including a repeat pick. */
internal class SingleModelPicker {
    var open by mutableStateOf(false)

    @Composable
    fun Sheet(
        homeState: HomeModelViewerState?,
        selectedKey: String?,
        snapshotEngine: com.google.android.filament.Engine?,
        onModeChange: (ModelViewerMode) -> Unit,
        onSelectModel: (BundledViewerModel) -> Unit,
    ) {
        if (!open) return
        ModelPickerSheet(
            models = BUNDLED_VIEWER_MODELS,
            selectedKey = selectedKey,
            currentScene = null,
            scenes = if (homeState != null) emptyList() else ViewerScene.available(),
            snapshotEngine = snapshotEngine,
            onSelect = {
                homeState?.eye = null
                homeState?.cameraSnapshot = null
                homeState?.cameraSnapshotModelKey = null
                homeState?.entranceProgress = null
                homeState?.fitProgress = null
                onSelectModel(it)
            },
            onScene = { open = false; onModeChange(it.mode()) },
            onDismiss = { open = false },
        )
    }
}

/**
 * Loads the streamed Sketchfab model for [streamedFileUrl], or returns `null`
 * when no stream is active (`streamedFileUrl == null`).
 *
 * Why a dedicated helper instead of `streamedFileUrl?.let { rememberModelInstance(...) }`:
 * a `@Composable` invoked inside `?.let` is a **conditional** call — the
 * composer group for `rememberModelInstance`'s internal `produceState` only
 * exists while `streamedFileUrl` is non-null. When the load finishes and
 * `produceState` emits the loaded instance, the snapshot State sits in that
 * conditionally-present group and does not reliably invalidate the caller that
 * reads the result. The `assetSource` chip therefore stayed stuck on
 * `Streaming` even after the model was fully loaded and interactive (#1464).
 *
 * Calling it unconditionally keeps its `produceState` in a fixed slot, so the State
 * invalidates the caller correctly and the chip transitions `Streaming → Streamed` the
 * moment the model is ready.
 *
 * Since #4034 it loads the model itself rather than through `rememberModelInstance`, to hand
 * it over only when it can be shown: textures uploaded, bounds finite and non-empty. Until
 * then the previous model stays on screen, and a file that fails either test is reported to
 * [onRejected] and never shown. The result carries the location it was loaded from, so the
 * caller can tell the new model from the previous one.
 *
 * With [holdPrevious], a null [streamedFileUrl] keeps the model presented until the flag drops
 * (the caller's replacement is ready) instead of releasing it at once.
 */
@Composable
private fun rememberStreamedModelInstance(
    modelLoader: io.github.sceneview.loaders.ModelLoader,
    streamedFileUrl: String?,
    wakeRenderLoop: () -> Unit,
    releasePreviousFirst: Boolean = false,
    holdPrevious: Boolean = false,
    onRejected: (location: String) -> Unit = {},
): StreamedModel? {
    val rejected = androidx.compose.runtime.rememberUpdatedState(onRejected)
    val telemetrySampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current
    // Only a key while there is no URL: flipping it must never re-read a file being shown.
    val holding = streamedFileUrl == null && holdPrevious
    // One `produceState` in a stable slot, whatever the URL (#1464). It keeps its last value
    // across a key change, so the model on screen stays there while the next one loads —
    // unless [releasePreviousFirst], for files too big to hold two of.
    val presented = produceState<StreamedModel?>(initialValue = null, modelLoader, streamedFileUrl, holding) {
        val location = streamedFileUrl ?: run {
            if (!holding) value = null
            return@produceState
        }
        if (releasePreviousFirst && value != null) {
            value = null
            // Two frames: the first recomposes without the model and runs the DisposableEffect
            // below, which destroys it; only then is the next file read.
            repeat(2) { withFrameNanos { } }
        }
        var loaded: io.github.sceneview.model.ModelInstance? = null
        try {
            loaded = runCatching { modelLoader.loadModelInstance(location) }.getOrNull()
            currentCoroutineContext().ensureActive()
            // #4103 — a masked material cut off at 1.0 is discarded whole by Filament: the
            // Fantasy Butterfly framed as an empty stage. See [drawFullyOpaqueMaskedMaterials].
            loaded?.drawFullyOpaqueMaskedMaterials()
            // #4034 — the model is handed over once gltfio has uploaded its textures, not
            // before: a streamed model shown mid-upload is untextured blocks on the default
            // material, which is the "garbled model" of the report. The previous model stays
            // on screen meanwhile. The frame loop keeps pumping the upload whether or not the
            // model is in the scene (`ModelLoader.updateLoad`), but only while it runs: a model
            // that is not in the scene yet does not wake an on-demand loop, which then parked with
            // the upload half done until the timeout. Asking for a frame wakes it, and
            // `isLoading` keeps it awake from there.
            if (loaded != null) {
                withTimeoutOrNull(STREAMED_TEXTURES_TIMEOUT_MS) {
                    while (modelLoader.isLoading) {
                        wakeRenderLoop()
                        delay(SURPRISE_POLL_MS)
                    }
                }
            }
            if (loaded != null && loaded.hasFramableBounds()) {
                value = StreamedModel(location, loaded)
                loaded = null
            } else {
                val reason = if (loaded == null) ModelLoadFailure.DecodeFailed else ModelLoadFailure.NoBounds
                logModelLoadFailed(telemetrySampleId, reason)
                rejected.value(location)
            }
        } finally {
            // Cancelled mid-load, or rejected: this instance never reached the screen.
            loaded?.let { modelLoader.destroyModel(it.model) }
        }
    }.value
    // `produceState` has no per-key disposal: destroy the previous model once it is replaced,
    // after the node that showed it has detached (#2459, #2424).
    androidx.compose.runtime.DisposableEffect(presented) {
        onDispose { presented?.let { modelLoader.destroyModel(it.instance.model) } }
    }
    return if (streamedFileUrl == null && !holding) null else presented
}

/**
 * The bundled model at [assetPath] (under `assets/`), or `null` for an entry with no bundled
 * file (Museum & Space). Same load as `rememberModelInstance`, but it takes a nullable path so
 * the call stays in one slot whatever the entry: switching from a Museum model to a bundled one
 * never makes the `produceState` appear or disappear (#1464). A new path keeps the previous
 * model until the next is ready; a null path releases it. The result names the path it was
 * loaded from, so the caller can tell the previous model from the next one; a load that failed
 * reports its path with no instance.
 *
 * A model is reported only once it can draw: gltfio has finished its texture upload and one
 * frame has gone by. A caller holding a previous model until this one is reported (the HD scan
 * held until the next bundled model is ready, #4171) therefore never leaves the stage empty —
 * reported straight after `createModelInstance`, the Soldier took over while its upload was still
 * running and the stage stayed black for seconds.
 */
@Composable
private fun rememberBundledModel(
    modelLoader: io.github.sceneview.loaders.ModelLoader,
    assetPath: String?,
    wakeRenderLoop: () -> Unit,
): BundledModel? {
    val context = LocalContext.current
    val telemetrySampleId = io.github.sceneview.demo.telemetry.LocalSampleId.current
    val loaded = produceState<BundledModel?>(null, modelLoader, assetPath) {
        val path = assetPath ?: run {
            value = null
            return@produceState
        }
        // File bytes on IO, Filament back on Main (produceState's context).
        val buffer = withContext(Dispatchers.IO) {
            runCatching { context.assets.readBuffer(path) }.getOrNull()
        }
        var created: io.github.sceneview.model.ModelInstance? = null
        try {
            created = buffer?.let { runCatching { modelLoader.createModelInstance(it) }.getOrNull() }
            if (created != null) {
                io.github.sceneview.demo.common.muteShowcasePlantLights(path, created)
                // The frame loop pumps the upload (`ModelLoader.updateLoad`) only while it runs,
                // and a model not in the scene yet does not wake an on-demand loop: ask for frames
                // until the upload is done, as the streamed loader does (#4034).
                withTimeoutOrNull(STREAMED_TEXTURES_TIMEOUT_MS) {
                    while (modelLoader.isLoading) {
                        wakeRenderLoop()
                        delay(SURPRISE_POLL_MS)
                    }
                }
                wakeRenderLoop()
                withFrameNanos { }
            }
            if (created == null) {
                val reason = if (buffer == null) ModelLoadFailure.AssetMissing else ModelLoadFailure.DecodeFailed
                logModelLoadFailed(telemetrySampleId, reason)
            }
            value = BundledModel(path, created)
            created = null
        } finally {
            // Cancelled before it was reported (the user picked again): it never reached the screen.
            created?.let { modelLoader.destroyModel(it.model) }
        }
    }.value
    // `produceState` has no per-key disposal: destroy the previous model once replaced (#2459).
    androidx.compose.runtime.DisposableEffect(loaded) {
        onDispose { loaded?.instance?.let { modelLoader.destroyModel(it.model) } }
    }
    return loaded
}

/** A bundled model and the asset path it was loaded from; [instance] is `null` when it failed. */
private class BundledModel(val assetPath: String, val instance: io.github.sceneview.model.ModelInstance?)

/** The toolbar arrow and Android Back use the same innermost action. */
internal fun viewerBackAction(
    closePanel: (() -> Unit)?,
    previousLevel: (() -> Unit)?,
    exit: () -> Unit,
): () -> Unit = closePanel ?: previousLevel ?: exit

internal fun animationBarOpenAfterPresentation(wasOpen: Boolean, animationNames: List<String>): Boolean =
    wasOpen && animationNames.isNotEmpty()

/**
 * Whether the dock offers Animate. The clips are only known once the model is on screen: until
 * then Home keeps the word of its poster, or the item reads Animate, Spin, then Animate again.
 */
internal fun dockAnimates(animationNames: List<String>, home: Boolean, presented: Boolean): Boolean =
    animationNames.isNotEmpty() || (home && !presented)

/** The question disappears with the suggestion, even if the user never dismissed it. */
internal fun unitSheetSuggestion(
    suggestedUnit: ThreeMfUnit?,
    modelPresented: Boolean,
    unitAnswered: Boolean,
    qaMode: Boolean,
): ThreeMfUnit? = suggestedUnit?.takeIf { modelPresented && !unitAnswered && !qaMode }

/** During loading, an open bar with no clips must still leave Back to navigation. */
internal class ViewerPanels(
    animationBarOpen: Boolean,
    animationNames: List<String>,
    val sheetVisible: Boolean,
) {
    val animationBarVisible = animationBarOpen && animationNames.isNotEmpty()
    val handlesBack = sheetVisible || animationBarVisible

    fun backEnabled(standalone: Boolean, modelSwapped: Boolean): Boolean =
        handlesBack || (standalone && modelSwapped)
}

internal fun canViewInAr(renderReady: Boolean, supported: Boolean?, hasPlacement: Boolean): Boolean =
    renderReady && supported == true && hasPlacement

internal data class ViewerLighting<T : Any>(
    val environment: T,
    val firstLoadComplete: Boolean,
    val canCapture: Boolean,
)

// Neutral light is provisional until the first request finishes. A failed replacement
// leaves the last working HDR on screen and must not block Home from capturing a frame.
internal fun <T : Any> resolveViewerLighting(
    loaded: Presented<T>?,
    requestedPath: String,
    failed: Boolean,
    neutral: T,
) = ViewerLighting(
    environment = loaded?.resource ?: neutral,
    firstLoadComplete = loaded != null || failed,
    canCapture = failed || loaded?.file == requestedPath,
)

// LaunchedEffect cancels this wait on a new selection, a visibility change or a usable frame.
internal suspend fun awaitHomeTimeout(visible: Boolean, ready: Boolean): Boolean {
    if (!visible || ready) return false
    delay(FIRST_FRAME_SCRIM_TIMEOUT_MS)
    return true
}

internal enum class HomeStage { Loading, Ready, Error }

internal fun resolveHomeStage(ready: Boolean, failed: Boolean, timedOut: Boolean): HomeStage = when {
    ready -> HomeStage.Ready
    failed || timedOut -> HomeStage.Error
    else -> HomeStage.Loading
}

/**
 * The SDK helper returns null for both a pending and a failed first HDR. Report failure so
 * neutral lighting can release the cover. Keep the previous map until a replacement lands.
 */
@Composable
private fun rememberViewerLighting(
    loader: io.github.sceneview.loaders.EnvironmentLoader,
    path: String,
    skybox: Boolean,
    retired: MutableList<Environment>,
    onFailure: () -> Unit,
): Presented<Environment>? {
    var current by remember(loader) { mutableStateOf<Presented<Environment>?>(null) }
    LaunchedEffect(loader, path, skybox) {
        val loaded = try {
            loader.loadHDREnvironment(path, createSkybox = skybox)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("ModelViewer", "Could not load HDR $path", error)
            null
        }
        if (loaded == null) {
            onFailure()
        } else {
            current?.resource?.let(retired::add)
            current = Presented(path, loaded)
        }
    }
    androidx.compose.runtime.DisposableEffect(loader) {
        onDispose {
            current?.resource?.let(loader::destroyEnvironment)
            retired.forEach(loader::destroyEnvironment)
        }
    }
    return current
}

@Composable
internal fun <T : Any> ReleaseRetiredViewerLighting(
    current: T?,
    retired: MutableList<T>,
    release: (T) -> Unit,
) {
    // A faster load may have retired this very HDR between parent composition and measurement.
    // In that case the next SceneView rebind owns the queue.
    if (current != null && current !in retired) {
        ReleaseRetiredStudioResources(current, retired, release)
    }
}

/** Only ordinary streams may use a stand-in. A file owns the stage even during decoding. */
internal fun <T> viewerModelInstance(
    openedLocation: String?,
    streamedLocation: String?,
    streamed: T?,
    fallback: T?,
): T? = if (openedLocation == null) streamed ?: fallback else streamed.takeIf { streamedLocation == openedLocation }

internal object ModelViewerTestTags {
    const val HOME_STALLED = "viewer-home-stalled"
    const val FILE_REJECTED = "viewer-file-rejected"
}

@Composable
private fun BoxScope.ViewerLoadError(
    testTag: String,
    title: String,
    message: String,
    onRetry: () -> Unit,
    onChooseModel: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier
            .align(Alignment.Center)
            .padding(SceneViewTokens.Space.lg)
            .testTag(testTag),
        shape = RoundedCornerShape(SceneViewTokens.Radius.lg),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(SceneViewTokens.Space.lg),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onChooseModel != null) {
                TextButton(onClick = onChooseModel, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.viewer_choose_bundled))
                }
            }
            TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.demo_loading_retry))
            }
        }
    }
}

/** A streamed model on screen and the location it was loaded from. */
private class StreamedModel(val location: String, val instance: io.github.sceneview.model.ModelInstance)

/** Whether the model measures a finite, non-empty box the viewer can frame. */
private fun io.github.sceneview.model.ModelInstance.hasFramableBounds(): Boolean = runCatching {
    val box = model.restPoseBoundingBox
    val half = box.halfExtent
    val center = box.center
    (half + center).all { it.isFinite() } && half.any { it > 0f }
}.getOrDefault(false)

/** Longest the viewer keeps the previous model up while a streamed one uploads its textures. */
private const val STREAMED_TEXTURES_TIMEOUT_MS = 20_000L

private const val SURPRISE_POLL_MS = 100L

/** The Park's garden: Poly Haven's "Chinese Garden" (CC0), the viewer's first environment too. */
private const val PARK_ENVIRONMENT = "environments/chinese_garden_2k.hdr"

/** The lawn is a disc this thick, in metres: enough to show an edge, too thin to read as a step. */
private const val PARK_LAWN_THICKNESS = 0.05f

/**
 * Mown grass. This is the base colour that RENDERS as a natural lawn green (about #587839 on
 * screen), not the lawn's colour: the garden's diffuse light is yellow-green with little blue in
 * it, and the Filmic tone mapper's toe crushes a dark channel further, so #335222 came out as a
 * saturated lime (#3B7208) with no blue left. The blue here is what survives that. iOS needs a
 * different value for the same on-screen green (RealityKit lights and tone-maps the same HDR
 * brighter and cooler): the two are matched on screen, not in code (#4103). A 3D material, not UI
 * chrome, so it is not a DESIGN.md token.
 */
private val PARK_LAWN_COLOR = Color(0xFF435646)

// ─── Multi-Model section ──────────────────────────────────────────────────────
// Formerly MultiModelDemo (id `multi-model`).
//
// Three streamed `park` models from SampleAssets: oaks, a street lamp and a fern, without the
// retired bench. PARK_SLOTS binds each registry uid to its layout, loader and visibility chip.
// The resolver supplies the registered per-slug fallback when streaming is unavailable, and the
// asset-source pill reports the resolved files. The Chinese Garden sky, lawn and camera fit
// remain shared across the formation; visibility and whole-scene rotation operate per slot.
@Composable
private fun MultiModelSection(
    onBack: () -> Unit,
    onModeChange: (ModelViewerMode) -> Unit,
    modelSheetOpen: Boolean,
    onModelSheetOpenChange: (Boolean) -> Unit,
) {
    val navigateBack = viewerBackAction(
        closePanel = if (modelSheetOpen) ({ onModelSheetOpenChange(false) }) else null,
        previousLevel = { onModeChange(ModelViewerMode.Single) },
        exit = onBack,
    )
    BackHandler(onBack = navigateBack)
    // One flag per SLOT, not per species — index i pairs with PARK_SLOTS[i] and
    // slugs[i]. A SnapshotStateList keeps the three flags in one stable `remember`
    // slot, so toggling a chip recomposes the scene content without re-running the
    // loaders. It carries a single state record for the whole list, so a toggle
    // invalidates every reader of it rather than just the chip that changed — three
    // booleans in a demo, so the extra recomposition is not worth three `remember`s.
    val visible = remember { List(PARK_SLOTS.size) { true }.toMutableStateList() }
    var spinScene by remember { mutableStateOf(true) }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val context = LocalContext.current
    // Mown grass: fully rough and non-metallic, so the garden's sky does not glint off it.
    val lawnMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(PARK_LAWN_COLOR, metallic = 0f, roughness = 1f, reflectance = 0.2f)
    }

    // Resolve each slot's slug by uid (stable across registry re-ordering). Falling
    // back to the slug at the same index in the category if an explicit uid is
    // somehow missing keeps the demo running at degraded fidelity rather than
    // crashing. Always exactly PARK_SLOTS.size entries, so every `slugs[i]` below is
    // a fixed composition slot even when an entry resolves to null.
    val parkSlugs = SampleAssets.byCategory["park"].orEmpty()
    val slugs = remember(parkSlugs) {
        PARK_SLOTS.mapIndexed { index, slot ->
            SampleAssets.byUid[slot.uid] ?: parkSlugs.getOrNull(index)
        }
    }

    // Warm-up the park category in parallel on first composition. The resolver
    // dedupes concurrent calls for the same slug so the per-node `resolve`
    // below picks up the cached file as soon as the prefetch lands.
    LaunchedEffect(Unit) {
        runCatching {
            SketchfabAssetResolver.getInstance(context).prefetchAll("park")
        }
    }

    // Each `produceState` flips from `null` (download / fallback-copy still
    // running on IO) to a real `File` once the resolver returns. ModelInstance
    // creation happens only after the file is on disk — `rememberFileModelInstance`
    // loads the `file://` URI via `ModelLoader.loadModelInstance`, which is
    // async-safe and keeps the Filament JNI work on the Main thread.
    //
    // Deliberately unrolled rather than looped. What these calls need is a STABLE
    // composition slot each, so the `produceState` inside them keeps invalidating
    // this caller when the load lands (#1464). An inline `map` over a fixed-size
    // list would give that too — the unrolling is a conservative choice, not a
    // language requirement, and #1464 cost enough to earn the caution. One call per
    // slot, in slot order; resizing PARK_SLOTS without matching it here is caught by
    // the size assertion in DemoMathTest — in the unit tests, not on screen.
    val files = listOf(
        rememberSlugFile(slugs[0]),
        rememberSlugFile(slugs[1]),
        rememberSlugFile(slugs[2]),
    )
    val instances = listOf(
        rememberFileModelInstance(modelLoader, files[0]),
        rememberFileModelInstance(modelLoader, files[1]),
        rememberFileModelInstance(modelLoader, files[2]),
    )

    // A garden, drawn as the skybox and lighting the models: the park reads as outdoors
    // because it is lit by an outdoor sky (#4103). It used to be `studio_warm_2k.hdr`, the
    // grey softbox studio, whose ceiling light hung over the trees. Falls back to the default
    // neutral environment while the HDR is still loading.
    val hdrEnvironment = rememberHDREnvironment(
        environmentLoader,
        PARK_ENVIRONMENT,
        createSkybox = true,
    )
    val fallbackEnvironment = rememberEnvironment(environmentLoader)
    val activeEnvironment = hdrEnvironment ?: fallbackEnvironment

    val allLoaded = instances.all { it != null }
    // Yaw drives the parent-scene rotation when "Spin scene" is on. Slow 30 s sweep
    // so the viewer can take in each face of the display before it cycles round.
    val sceneYaw = rememberHeroYaw(
        trigger = allLoaded && spinScene, durationMillis = 30_000, staticYaw = 0f,
    )

    // Same asset-source vocabulary as the other streamed demos, and what keeps the chip
    // labels honest: they name the catalogue entry, and a "Built-in model" pill says
    // the geometry under them is the bundled stand-in rather than the oak the label
    // names (#2933).
    //
    // The verdict is MEASURED from the resolved files, never inferred from the config
    // — [AssetSourceProbe] owns that rule and explains why. The evidence that earned it
    // came from THIS section: on the QA emulator (2026-07-28, key configured) all four
    // slots staged out of `cache/sketchfab/fallback/`, the download endpoint answering
    // 429, and this section's first cut inferred the origin from key configuration and
    // labelled that exact scene "Streamed (cached)" (#2933).
    //
    // `allLoaded` watches the INSTANCES while the probe's fallback branch watches the
    // FILES — two different signals on purpose, which is what makes this a MOVING
    // verdict during load: a slot that falls back last flips the pill Streaming →
    // Built-in after the fact. All three slots are streamed `park` slugs, so the whole
    // list is passed; none is a bundled-by-design slot.
    //
    // Whole-scene and pessimistic (see the probe): one fallen-back slot out of three
    // reads "Built-in model" for all of them, and the pill never says which one swapped.
    val assetSource = if (slugs.all { it == null }) {
        null
    } else {
        AssetSourceProbe.ofAll(
            resolvedFiles = files,
            hasApiKey = SketchfabConfig.isAvailable,
            loaded = allLoaded,
        )
    }

    val firstFrame = rememberFirstFrameState(engine)
    // "Scene ready" waits for the HDR: the fallback-lit frames are not the demo's picture (#4174).
    firstFrame.holdUntil(landed = hdrEnvironment != null)

    DemoScaffold(
        title = stringResource(R.string.demo_multi_model_title),
        modeCode = ModelViewerMode.Multi.code,
        onBack = navigateBack,
        assetSource = assetSource,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        dock = listOf(
            DockItem(
                Icons.Outlined.Category,
                stringResource(R.string.demo_model_picker_title),
                onClick = { onModelSheetOpenChange(true) },
            ),
        ),
        controls = {
            Text(stringResource(R.string.ui_visibility), style = MaterialTheme.typography.labelLarge)
            // Labels come from the resolved slug's curated-English `displayName`
            // (the registry's own name), never from a hardcoded noun — the
            // registry decides what stands in each slot, so it decides the label
            // too. Horizontally scrolling because
            // catalogue names run long ("Oak Trees") and three of them do not
            // fit a portrait phone width without clipping. `OverflowChipRow` fades
            // the overflowing edge so the off-screen chip is discoverable (#2944).
            OverflowChipRow {
                slugs.forEachIndexed { index, slug ->
                    FilterChip(
                        selected = visible[index],
                        onClick = { visible[index] = !visible[index] },
                        // Positional fallback for a slot the registry has no slug for —
                        // a chip with no model behind it still needs a stable, non-lying
                        // handle. DemoMathTest asserts every PARK_SLOTS uid resolves, so
                        // this branch is unreachable from THIS repo's registry; it is
                        // there for a build that edits SampleAssets without the tests.
                        label = { Text(slug?.displayName ?: stringResource(R.string.ui_model_1_s , index + 1)) },
                    )
                }
            }

            // Spin toggle — wrap the row in toggleable so taps anywhere flip the state
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = spinScene,
                        onValueChange = { spinScene = it },
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.viewer_spin_scene), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = spinScene, onCheckedChange = null)
            }
        },
    ) {
        // Same visible band as the single-model section: the identity row at the top, the dock
        // band plus the navigation bar at the bottom.
        val topInset = LocalDemoChromeTopInset.current
        val bottomInset = SETTINGS_FAB_RESERVED_SPACE +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // BoxWithConstraints, not Box: the framing below depends on the viewport (#2913).
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // The whole formation, fitted from its layout bounds before any model loads (#3923),
            // so nothing moves the camera when the models land. See [parkCamera].
            //
            // The insets are measured and can settle a frame or two after the first composition.
            // They are followed until the first frame is on screen, then held: once the scene is
            // visible only a new viewport size (rotation, fold, split screen) re-frames it — a new
            // manipulator, eased into by the section's one camera writer rather than cut to.
            //
            // `camera_distance` / `?cameraDistance=` still wins when a QA flow or a store capture
            // sets it — the same override every hero-orbit demo honours. Before #2913 this section
            // ignored it, so the store script's `--ef camera_distance 6.0` was a silent no-op.
            val insetsKey = if (firstFrame.rendered.value) null else topInset to bottomInset
            val distanceOverride = DemoSettings.cameraDistance
            val parkView = remember(maxWidth, maxHeight, insetsKey, distanceOverride) {
                parkCamera(
                    viewportWidth = maxWidth.value,
                    viewportHeight = maxHeight.value,
                    topInset = topInset.value,
                    bottomInset = bottomInset.value,
                    distanceOverride = distanceOverride,
                )
            }
            val parkManipulator = remember(parkView) {
                createDefaultCameraManipulator(
                    eyePosition = parkView.eye,
                    targetPosition = parkView.target,
                )
            }
            val cameraManipulator = rememberContinuousCameraManipulator().driving(parkManipulator)
            val roundTripCamera = io.github.sceneview.demo.ui.viewer.rememberViewerDoubleTap(
                screen = "model-viewer-park",
                source = cameraManipulator,
                homeEye = { parkView.eye },
                homeTarget = { parkView.target },
                key = Unit,
                modelPolicy = io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.AuthoredEntrance,
            )
            SceneView(
                modifier = Modifier.fillMaxSize(),
                onFrame = firstFrame.onFrame,
                engine = engine,
                modelLoader = modelLoader,
                environmentLoader = environmentLoader,
                environment = activeEnvironment,
                // OFF on purpose (#2913). The library's auto-centre pass translates the content
                // root so the union centroid lands on the orbit pivot, using whatever bounds have
                // materialised on the first non-empty frame — with three models streaming in
                // independently, WHICH bounds those are is a race. This scene places its own
                // models around the origin below, so the composition no longer depends on that
                // race, and the camera can be aimed at a centre that is known before load.
                autoCenterContent = false,
                cameraManipulator = roundTripCamera,
                onTouchEvent = { event, hit ->
                    if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) spinScene = false
                    roundTripCamera.touch(event, hit)
                },
            ) {
                // Grove arrangement, centred on the world origin: the hero model at the back of
                // the formation, the two smaller ones in a front row, every one of them
                // bottom-aligned onto a shared ground plane at y = -PARK_HEIGHT / 2.
                //
                // sceneYaw rotates each model AROUND that centre by treating its (x, z) as polar
                // coords, so the formation turns like a turntable. The hero sits 0.45 m off the
                // pivot, so it sweeps a small circle rather than staying put, and the framing
                // (PARK_BOUNDS, the formation at rest) lets its corners brush the edges mid-spin.
                // Per-model rotation cancels the yaw on its own Y so each piece keeps facing
                // the camera.
                //
                // Indexed off PARK_SLOTS rather than named locals, so visibility, loaded
                // instance and layout can only ever be read for the SAME slot (#2933).
                val displays = PARK_SLOTS.mapIndexed { index, slot ->
                    val isFallback = files[index]?.let(SketchfabAssetResolver::isBundledFallback) == true
                    Display(visible[index], instances[index], slot, if (isFallback) slot.fallbackYaw else 0f)
                }
                // The lawn: a flat disc whose top face is the ground plane every model stands
                // on. It is drawn from the first frame, so the scrim lifts onto a park that is
                // already laid out rather than onto models floating in the garden.
                CylinderNode(
                    radius = PARK_LAWN_RADIUS,
                    height = PARK_LAWN_THICKNESS,
                    sideCount = 72,
                    materialInstance = lawnMaterial,
                    position = Position(y = -PARK_HEIGHT / 2f - PARK_LAWN_THICKNESS / 2f),
                )
                // `key(index)` + `isVisible`, never a skipped call site (#2939). `ModelNode`
                // holds `remember(engine, modelInstance)`, and its `DisposableEffect(node)`
                // runs `node.destroy()`, which calls `engine.safeDestroyEntity` on entities
                // the ModelInstance only BORROWS — the ids survive, the renderable components
                // do not. Two ways that used to fire here:
                //   · dropping a hidden slot's call shifted every later ModelNode onto the
                //     preceding group with a DIFFERENT instance, re-keying the remember and
                //     destroying every instance;
                //   · unmounting a hidden slot destroyed its own renderables, so toggling the
                //     chip back on rendered nothing.
                // The instances come from a `produceState` whose keys never change again, so
                // they are never reloaded and there is no recovery — a silent black scene with
                // no scrim, because the instance is still non-null. Same defect the Materials
                // section shipped until #2939. Keep every slot mounted; hide with `isVisible`.
                displays.forEachIndexed { index, d ->
                    key(index) {
                        if (d.instance != null) {
                            // Rotation math lives in DemoMath.rotateAroundCentre so it can be
                            // JVM-unit-tested without firing up Filament / Compose.
                            val (rx, rz) = DemoMath.rotateAroundCentre(d.slot.x, d.slot.z, sceneYaw)
                            // Grounds the model on the lawn: a soft pool under its footprint,
                            // hidden with it. Just above the lawn so the two never z-fight.
                            if (d.show) {
                                ContactShadow(
                                    size = Size(x = d.slot.scale * 0.8f, y = 0f, z = d.slot.scale * 0.8f),
                                    context = ContactShadowContext.Floor,
                                    normal = Direction(y = 1f),
                                    position = Position(x = rx, y = -PARK_HEIGHT / 2f + 0.002f, z = rz),
                                )
                            }
                            ModelNode(
                                modelInstance = d.instance,
                                isVisible = d.show,
                                // Models with a skeletal animation auto-play it for "alive"
                                // scene reads; in qaMode we need the bind pose to render every
                                // frame so golden screenshots stay deterministic.
                                autoAnimate = !DemoSettings.qaMode,
                                scaleToUnits = d.slot.scale,
                                // Bottom-aligned (#2913): `Position(0, -1, 0)` puts each model's
                                // bounding-box FLOOR on its node origin, so `position.y` below
                                // stands them all on one ground plane. Without it a node keeps the
                                // asset's authored pivot, which differs per GLB — the formation's
                                // vertical placement was a property of whichever models the
                                // registry happened to point at, and the pulled-back framing this
                                // fix needs would have shown the smaller ones floating. (This
                                // parameter used to be a silent no-op; it was fixed library-side
                                // and is now honoured.)
                                centerOrigin = Position(0f, -1f, 0f),
                                position = Position(x = rx, y = -PARK_HEIGHT / 2f, z = rz),
                                rotation = Rotation(y = d.slot.yaw + d.extraYaw - sceneYaw),
                            )
                        }
                    }
                }
            }
            // Narrates the two real phases (#3825): the resolver fetching each slot's file
            // (network, cache or bundled stand-in), then gltfio parsing it. The counts are
            // read off the same lists the scene renders from.
            val filesReady = files.count { it != null }
            val modelsReady = instances.count { it != null }
            LoadingScrim(
                loading = !allLoaded,
                label = if (filesReady < PARK_SLOTS.size) {
                    stringResource(R.string.demo_multi_model_loading_fetching, filesReady, PARK_SLOTS.size)
                } else {
                    stringResource(R.string.demo_multi_model_loading_decoding, modelsReady, PARK_SLOTS.size)
                },
            )
        }
    }
}

/**
 * One model's visibility and loaded instance, bound to its fixed place in the formation.
 *
 * The layout itself ([PARK_SLOTS]) and the framing derived from it live in `internal/ParkFraming.kt`
 * so a JVM unit test can assert that the derivation follows the layout (#2913).
 */
private data class Display(
    val show: Boolean,
    val instance: io.github.sceneview.model.ModelInstance?,
    val slot: ParkSlot,
    /** [ParkSlot.fallbackYaw] when the slot shows its bundled stand-in, else 0. */
    val extraYaw: Float,
)

/**
 * Resolve a `SketchfabSlug` to a local `File` via [SketchfabAssetResolver].
 *
 * Returns `null` while the resolver is still downloading / staging the
 * bundled fallback. Once the resolver returns, the [File] is the streamed
 * GLB (or the bundled fallback if the network/key was unavailable).
 *
 * Wrapped in a helper so the Multi-Model section body stays focused on the
 * scene composition — the resolve plumbing is the same for every slug.
 */
@Composable
private fun rememberSlugFile(slug: SketchfabSlug?): File? {
    if (slug == null) return null
    val context = LocalContext.current
    return produceState<File?>(initialValue = null, key1 = slug.uid) {
        value = runCatching {
            SketchfabAssetResolver.getInstance(context).resolve(slug)
        }.getOrNull()
    }.value
}

/**
 * Horizontally scrolling chip row with an overflow affordance (#2944).
 *
 * A plain `Row.horizontalScroll` gives no hint that more chips exist past the edge —
 * with registry labels like "Skovfogedegen Oak" the fourth Multi-Model chip sat
 * entirely off-screen with nothing to say so. This row fades whichever edge still has
 * content beyond it into the sheet's own container colour, so the clipped chip reads
 * as "continues" rather than "ends". The fade is drawn over the row, tracks the scroll
 * state live, and animates in / out on `duration-short`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverflowChipRow(content: @Composable RowScope.() -> Unit) {
    val scrollState = rememberScrollState()
    // The controls live inside the scaffold's ModalBottomSheet — fade into exactly
    // the colour the sheet paints behind the chips, light and dark alike.
    val fadeColor = BottomSheetDefaults.ContainerColor
    val fadeWidth = SceneViewTokens.Space.xl
    val endAlpha by animateFloatAsState(
        targetValue = if (scrollState.canScrollForward) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "chipRowEndFade",
    )
    val startAlpha by animateFloatAsState(
        targetValue = if (scrollState.canScrollBackward) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "chipRowStartFade",
    )
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    val w = fadeWidth.toPx()
                    if (endAlpha > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, fadeColor),
                                startX = size.width - w,
                                endX = size.width,
                            ),
                            alpha = endAlpha,
                        )
                    }
                    if (startAlpha > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(fadeColor, Color.Transparent),
                                startX = 0f,
                                endX = w,
                            ),
                            alpha = startAlpha,
                        )
                    }
                }
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            content = content,
        )
        // A fade alone is easy to miss when the next chip barely peeks, so an explicit
        // chevron rides the trailing fade while there is more to scroll. Decorative:
        // the chips themselves are the accessible targets.
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer { alpha = endAlpha },
        )
    }
}

/** Use the same scale range as Feel. Autoplay can be set even on a model with no clips. */
internal fun homeResolutionOptions(hasClips: Boolean, playing: Boolean, spinning: Boolean) =
    View.DynamicResolutionOptions().apply {
        enabled = spinning || (hasClips && playing)
        homogeneousScaling = true
        minScale = 0.67f
        maxScale = 1f
        quality = View.QualityLevel.MEDIUM
    }

/**
 * What covers the viewer's scene on a phone held sideways: the scaffold's [chrome], and the
 * Lighting sheet where it is taller than the dock — a sheet the scaffold does not know about.
 */
internal fun viewerSceneCover(chrome: PaddingValues, lightingCover: Dp): PaddingValues =
    PaddingValues(
        top = chrome.calculateTopPadding(),
        bottom = maxOf(chrome.calculateBottomPadding(), lightingCover),
    )

/**
 * The viewer's home framing of a model of [extents].
 *
 * Upright ([restingAspect] is `null`) the lens covers the whole window: the model is fitted to
 * the band between [topInset] and [bottomInset] and the camera aims past it to lift it there.
 * On a phone held sideways the free area at rest is handed to the SDK as `contentPadding` and is
 * the whole frame as far as the lens is concerned — [restingAspect] is its width over its height:
 * no inset to aim around, and nothing to redo while a sheet moves.
 */
internal fun viewerHomeFraming(
    extents: Size,
    viewportWidth: Float,
    viewportHeight: Float,
    topInset: Float,
    bottomInset: Float,
    restingAspect: Float?,
    fill: Float = DemoMath.VIEWER_FILL,
    horizontalFill: Float = DemoMath.VIEWER_HORIZONTAL_FILL,
    restFill: Float = 1f,
    posterPose: Boolean = false,
    phoenix: Boolean = false,
): DemoMath.ViewerFraming {
    val box = if (posterPose) extents * restFill else extents
    return DemoMath.viewerFraming(
        extentX = box.x, extentY = box.y, extentZ = box.z,
        viewportWidth = restingAspect ?: viewportWidth,
        viewportHeight = if (restingAspect == null) viewportHeight else 1f,
        topInset = if (restingAspect == null) topInset else 0f,
        bottomInset = if (restingAspect == null) bottomInset else 0f,
        verticalFovDegrees = verticalFovDegreesForFocalLength(VIEWER_FOCAL_LENGTH_MM),
        fill = fill,
        horizontalFill = horizontalFill,
        pitchDegrees = ShowroomMath.pitchDegrees(maxOf(box.x, box.y, box.z)),
        verticalFitScale = if (posterPose) 1f else restFill,
        spinProfile = if (phoenix && !posterPose) PhoenixFlight.profile else emptyList(),
    )
}

/**
 * The variable a developer would hold [model] in: `phoenix`, `motoHelmet`, `airJordan1`. A name
 * too long for the pill keeps its last word: "Diffuse Transmission Plant" is `plant`. `model` for a
 * file that is not in the catalogue, and for a name Kotlin would not compile.
 */
internal fun codeNameOf(model: BundledViewerModel?): String {
    val words = model?.displayName.orEmpty().lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val wholeName = words.joinToString("") { it.replaceFirstChar(Char::uppercase) }.replaceFirstChar(Char::lowercase)
    val name = if (wholeName.length <= MAX_CODE_NAME_LENGTH) wholeName else words.last()
    return name.takeIf { it.firstOrNull() in 'a'..'z' && it !in KOTLIN_KEYWORDS } ?: "model"
}

/** The words Kotlin never takes as a name. */
private val KOTLIN_KEYWORDS = setOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null",
    "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var",
    "when", "while",
)

/** With ten letters, the whole snippet still shows on a 360 dp wide phone. */
private const val MAX_CODE_NAME_LENGTH = 10

private const val LIVE_FPS_CHECK_MILLIS = 250L
private val HOME_LOCKUP_TOP_RESERVE = 48.dp
private const val HOME_VIEWER_FILL = 0.76f
private const val HOME_VIEWER_HORIZONTAL_FILL = 0.84f

/** The heights the chrome covers at the [top] and [bottom] of an upright scene. */
internal data class ViewerModelBand(val top: Dp, val bottom: Dp) {
    /** How far below the middle of the scene the camera puts the model: in the middle of what is left. */
    val modelOffset: Dp get() = (top - bottom) / 2
}

/**
 * What the viewer's camera frames the model between, and [home]'s still is placed by. The navigation
 * bar is part of it: three buttons hold the model higher than a gesture bar does.
 */
@Composable
internal fun viewerModelBand(home: Boolean): ViewerModelBand = ViewerModelBand(
    top = LocalDemoChromeTopInset.current + if (home && homeLockupFits()) HOME_LOCKUP_TOP_RESERVE else 0.dp,
    bottom = maxOf(
        SETTINGS_FAB_RESERVED_SPACE + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        // On a narrow phone Home's tools take two rows: the dock covered the model's feet.
        LocalDemoDockBand.current,
    ),
)

/** Large text puts the gesture hint over the model: it leaves, and the scene stays clear. */
@Composable
internal fun homeGestureHintFits(): Boolean = homeLockupFits() && LocalDensity.current.fontScale < 1.5f

/**
 * Home's headline, dock, samples rail and tabs take about 460 dp. A window under 600 dp high — a
 * phone held sideways, half of a split screen — left the model a strip: there the headline, the
 * hint and the rail leave, "Code" opens the recipe, and Samples is one tab away.
 */
@Composable
internal fun homeLockupFits(): Boolean = LocalConfiguration.current.screenHeightDp >= HOME_LOCKUP_MIN_HEIGHT_DP

private const val HOME_LOCKUP_MIN_HEIGHT_DP = 600

/** The "Code" pill is there whenever the snippet that opens the same recipe is not. */
@Composable
internal fun homeCodePillShown(snippetShown: Boolean): Boolean = !snippetShown || !homeLockupFits()

/**
 * Compact editorial headline + tappable one-line Compose snippet floating cleanly above the model.
 * [modelName] is the model on stage, as code would name it ([codeNameOf]).
 * [onSnippetShown] says whether the snippet is there to open the code; the "Code" pill is, otherwise.
 */
@Composable
internal fun HomeComposeLockup(modelName: String, onSnippetShown: (Boolean) -> Unit = {}) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Large text on a narrow window: the headline wraps, and the snippet, a preview of the code
        // that it opens, leaves to the "Code" pill rather than being cut.
        // Asked again for every room it gets: while a phone turns back upright, the headline is first
        // measured in the sideways window, and "cut" has to end with that window.
        var snippetCut by remember(LocalDensity.current.fontScale, constraints) { mutableStateOf(false) }
        val openRecipe = LocalDemoOpenRecipe.current
        val snippetCd = stringResource(R.string.home_hero_compose_snippet_cd)
        val opensCode = !snippetCut && openRecipe != null
        val reportShown by rememberUpdatedState(onSnippetShown)
        DisposableEffect(opensCode) {
            reportShown(opensCode)
            onDispose { reportShown(false) }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SceneViewTokens.Space.md),
        ) {
            Text(
                text = stringResource(R.string.home_hero_headline),
                style = MaterialTheme.typography.titleLarge,
                color = LocalStageChrome.current.onGlass,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!snippetCut) GlassPill(
                modifier = Modifier
                    .heightIn(min = SceneViewTokens.Layout.touchTarget)
                    .clip(RoundedCornerShape(SceneViewTokens.Radius.full))
                    .then(
                        if (openRecipe != null) {
                            Modifier.clickable(role = Role.Button, onClick = openRecipe)
                        } else Modifier,
                    )
                    .semantics { contentDescription = snippetCd }
                    .testTag("home-compose-snippet-pill"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    tint = LocalStageChrome.current.liveAccent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.home_hero_compose_snippet, modelName),
                    style = MaterialTheme.typography.labelSmall.withAtelierMono(),
                    color = LocalStageChrome.current.onGlass,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (it.hasVisualOverflow || it.isLineEllipsized(0)) snippetCut = true },
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (openRecipe != null) Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = LocalStageChrome.current.onGlass,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * The viewer's lens: a moderate telephoto, the product-shot focal length — the SDK's 28 mm
 * default bulged a car's bonnet towards the lens.
 */
internal const val VIEWER_FOCAL_LENGTH_MM = 40.0

/** Whether the newly composed instance should restore the saved tab orbit. */
internal fun shouldRestoreViewerOrbit(modelKey: Any?, restored: Boolean, snapshotModelKey: Any?): Boolean =
    modelKey != null && !restored && modelKey == snapshotModelKey

/**
 * The opened file on stage, kept with the viewer's navigation entry: where its staged copy is and
 * the name it came with. Restored only while that copy is still in the cache — a cache cleared
 * behind a killed process brings the bundled model back, not a viewer that cannot load.
 */
internal val OpenedModelSaver: Saver<OpenedModel?, ArrayList<String>> = Saver(
    save = { opened -> opened?.let { arrayListOf(it.location, it.displayName, it.format?.name.orEmpty()) } },
    restore = { saved ->
        saved.takeIf { it.size in 2..3 }
            ?.let {
                val format = ModelFormat.entries.find { it.name == saved.getOrNull(2) }
                OpenedModel(location = saved[0], displayName = saved[1], format = format)
            }
            ?.takeIf { it.file()?.isFile == true }
    },
)

/** Keep cached selections on Back, without restoring an evicted file over the viewer. */
internal val ViewerStreamSaver = Saver<String?, String>(
    save = { it },
    restore = { location ->
        location.takeIf {
            !it.startsWith("file://") || android.net.Uri.parse(it).path?.let { path -> File(path).isFile } == true
        }
    },
)

/** The unit an opened STL, OBJ or PLY is read at, kept with the viewer's navigation entry. */
internal val ModelUnitSaver: Saver<ThreeMfUnit, String> = Saver(
    save = { it.id },
    restore = { id -> ThreeMfUnit.entries.firstOrNull { it.id == id } ?: ThreeMfUnit.Default },
)
