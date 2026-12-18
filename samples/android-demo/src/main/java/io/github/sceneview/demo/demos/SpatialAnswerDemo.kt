package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.METERS_PER_INCH
import io.github.sceneview.demo.demos.internal.MeasureUnitSystem
import java.util.Locale
import io.github.sceneview.demo.common.demoStrings
import io.github.sceneview.demo.common.DemoStrings
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import androidx.compose.ui.platform.LocalLocale
import io.github.sceneview.demo.demos.internal.DemoSubjects
import android.content.Intent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Share
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import com.google.ar.core.Config
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.ar.PlacementController
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.node.AnchorNode as ARAnchorNode
import io.github.sceneview.createDefaultCameraManipulator
import io.github.sceneview.demo.R
import io.github.sceneview.node.ContactShadowContext
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.internal.spatial.*
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpatialAnswerDemo(onBack: () -> Unit, initialAnswer: String? = null) {
    val context = LocalContext.current
    val strings = demoStrings()
    val example = remember(strings) { spatialExample(strings) }
    val initialResult = remember(initialAnswer, example) {
        initialAnswer?.let(SpatialLink::decode) ?: spatialDeskExample(strings)
    }
    var sentence by rememberSaveable(initialAnswer, example) {
        mutableStateOf(if (initialAnswer != null) (initialResult as? SpatialResult.Success)?.spec?.label.orEmpty() else example)
    }
    var result by remember(initialAnswer, example) { mutableStateOf(initialResult) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.demo_spatial_answer)) }, navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.spatial_back))
            }
        }, actions = {
            // The payload is a developer view, so it lives behind an icon rather than in the
            // answer itself (2026 walkthrough: "no developer copy on the screen").
            IconButton(enabled = result is SpatialResult.Success, onClick = { expanded = !expanded }) {
                Icon(Icons.Filled.DataObject,
                    stringResource(if (expanded) R.string.spatial_hide_json else R.string.spatial_show_json))
            }
            val spec = (result as? SpatialResult.Success)?.spec
            IconButton(enabled = spec != null, onClick = {
                spec?.let {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, SpatialLink.httpsUri(it))
                    }, null))
                }
            }) {
                Icon(Icons.Filled.Share, stringResource(R.string.spatial_share_link))
            }
        })
    }) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState())
                .padding(SceneViewTokens.Space.md),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            OutlinedTextField(
                value = sentence, onValueChange = { sentence = it },
                label = { Text(stringResource(R.string.spatial_prompt)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                result = if (sentence == example) spatialDeskExample(strings) else SpatialSentenceParser.parse(sentence)
            }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.spatial_show))
            }
            when (val current = result) {
                is SpatialResult.Error -> Text(spatialErrorMessage(current.reason, example), color = MaterialTheme.colorScheme.error)
                is SpatialResult.Success -> {
                    key(current.spec) { SpatialAnswer(current.spec, Modifier.fillMaxWidth()) }
                    if (expanded) {
                        Text(SpatialPayload.encode(current.spec),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

sealed interface SpatialAnswerEvent {
    data object OpenedAR : SpatialAnswerEvent
    data object ReturnedToCard : SpatialAnswerEvent
    data object Placed : SpatialAnswerEvent
    data class InvalidSpec(val reason: SpatialError) : SpatialAnswerEvent
}

/** Reusable inline answer. Only the AR host switches to a full-screen dialog. No service integration. */
@Composable
fun SpatialAnswer(
    spec: SpatialAnswerSpec,
    modifier: Modifier = Modifier,
    onEvent: (SpatialAnswerEvent) -> Unit = {},
) {
    val invalid = spec.validate()
    if (invalid != null) {
        LaunchedEffect(spec) { onEvent(SpatialAnswerEvent.InvalidSpec(invalid)) }
        Text(spatialErrorMessage(invalid, spatialExample(demoStrings())), modifier, color = MaterialTheme.colorScheme.error)
        return
    }
    var inAR by rememberSaveable(spec) { mutableStateOf(false) }
    fun returnToCard() { inAR = false; onEvent(SpatialAnswerEvent.ReturnedToCard) }
    // The viewport stays outside a scrolling SurfaceView: Texture supports card clipping and scrolling.
    val locale = LocalConfiguration.current.locales[0]
    Card(modifier) {
        Column(Modifier.padding(SceneViewTokens.Space.md), verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
            Text(spec.label.replaceFirstChar { it.titlecase(locale) },
                style = MaterialTheme.typography.titleLarge)
            Text(stringResource(when (spec.dimensionSource) {
                DimensionSource.USER -> R.string.spatial_source_user
                DimensionSource.ESTIMATED -> R.string.spatial_source_estimated
                DimensionSource.MEASURED -> R.string.spatial_source_measured
            }), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SpatialViewport(spec, Modifier.fillMaxWidth().aspectRatio(1f), ar = false, onEvent = onEvent)
            Button(
                onClick = { inAR = true; onEvent(SpatialAnswerEvent.OpenedAR) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Filled.ViewInAr, contentDescription = null)
                Spacer(Modifier.width(SceneViewTokens.Space.sm))
                Text(stringResource(R.string.spatial_view_ar))
            }
        }
    }
    if (inAR) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = ::returnToCard,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false),
        ) {
            BackHandler { returnToCard() }
            // Full-bleed camera; the instructions float over it on a surface, like the other AR demos.
            Box(Modifier.fillMaxSize()) {
                SpatialViewport(spec, Modifier.fillMaxSize(), ar = true, onEvent = onEvent)
                Column(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().safeDrawingPadding()
                        .padding(SceneViewTokens.Space.md),
                    verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                ) {
                    FilledTonalButton(onClick = ::returnToCard) { Text(stringResource(R.string.spatial_back_to_card)) }
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(SceneViewTokens.Space.md)) {
                            Text(stringResource(if (spec.placement == SpatialPlacement.FLOOR) R.string.spatial_place_floor else R.string.spatial_place_table),
                                style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.spatial_ar_note), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// Spatial Answer moves to AutoPlacementScene with its device proof.
@Suppress("DEPRECATION")
@Composable
private fun SpatialViewport(spec: SpatialAnswerSpec, modifier: Modifier, ar: Boolean, onEvent: (SpatialAnswerEvent) -> Unit) {
    val engine = rememberEngine()
    val loader = rememberModelLoader(engine)
    val materials = rememberMaterialLoader(engine)
    val asset = spec.subject as? SpatialObject.Asset
    val instance = asset?.let { rememberModelInstance(loader, SpatialAssets.paths.getValue(it.assetId)) }
    val size = when (val subject = spec.subject) {
        is SpatialObject.Box -> Size(subject.sizeM[0], subject.sizeM[1], subject.sizeM[2])
        is SpatialObject.Asset -> instance?.asset?.restPoseBoundingBox?.halfExtent?.let { maxOf(it[0], it[1], it[2]).let { longest -> Size(it[0] / longest * DemoSubjects.spatialAnswer.realSizeMetres, it[1] / longest * DemoSubjects.spatialAnswer.realSizeMetres, it[2] / longest * DemoSubjects.spatialAnswer.realSizeMetres) } }
    }
    val colors = MaterialTheme.colorScheme
    // MaterialLoader owns these instances; all creation occurs in composition on the main thread.
    // A matte, warm-white silhouette reads as "an object of this size" — the old saturated
    // primary cube read as a debug volume. In AR it stays a light, see-through ghost.
    val fill = remember(materials, ar) {
        materials.createColorInstance(
            if (ar) SILHOUETTE_COLOR.copy(alpha = 0.35f) else SILHOUETTE_COLOR,
            metallic = 0f, roughness = 0.55f, reflectance = 0.3f,
        )
    }
    val edge = remember(materials, colors.primary) { materials.createUnlitColorInstance(colors.primary) }
    if (ar) {
        var placement by remember { mutableStateOf<PlacementController?>(null) }
        Box(modifier) {
            PlacementScene(
                modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = loader, materialLoader = materials,
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL, instantPlacement = false,
                groundShadows = false, reticleColor = colors.primary,
                onPlaced = { anchor ->
                    LaunchedEffect(anchor) { onEvent(SpatialAnswerEvent.Placed) }
                    // One answer at a time, including for assets whose instance has one scene parent.
                    if (anchor == placement?.anchors?.lastOrNull()) {
                        var node by remember(anchor) { mutableStateOf<ARAnchorNode?>(null) }
                        AnchorNode(anchor, apply = { node = this }) {
                            if (size != null) DimensionedObject(size, instance, fill, edge,
                                { node?.frame?.camera?.pose?.position ?: Position(z = 1f) }, ar = true, label = spec.label)
                        }
                    }
                },
                content = { controller -> SideEffect { placement = controller } },
            )
            FilledTonalButton(
                onClick = { placement?.clear() }, enabled = (placement?.count ?: 0) > 0,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(SceneViewTokens.Space.md),
            ) { Text(stringResource(R.string.spatial_clear)) }
        }
    } else {
        val dimensions = size ?: Size(1f)
        val radius = maxOf(dimensions.x, dimensions.y, dimensions.z) * 1.9f
        val camera = rememberCameraNode(engine)
        // A three-quarter view from slightly above, so the three dimension lines never cross.
        val manipulator = remember(radius) {
            createDefaultCameraManipulator(eyePosition = Position(radius * 0.95f, radius * 0.7f, radius * 1.15f),
                targetPosition = Position(y = dimensions.y * 0.42f))
        }
        SceneView(modifier = modifier, surfaceType = SurfaceType.TextureSurface, engine = engine,
            modelLoader = loader, materialLoader = materials, cameraNode = camera,
            cameraManipulator = manipulator, autoCenterContent = false, isOpaque = false) {
            // The object stands on the card, grounded by a soft contact shadow — no floor slab.
            ContactShadow(
                size = Size(x = dimensions.x * 1.6f, y = 0f, z = dimensions.z * 1.6f),
                context = ContactShadowContext.Floor,
            )
            if (size != null) DimensionedObject(size, instance, fill, edge, { camera.worldPosition }, ar = false, label = spec.label)
        }
        if (asset != null && instance == null) Text(stringResource(R.string.spatial_asset_loading))
    }
}

@Composable
private fun SceneScope.DimensionedObject(
    size: Size, instance: ModelInstance?, fill: com.google.android.filament.MaterialInstance,
    edge: com.google.android.filament.MaterialInstance, camera: (() -> Position)?, ar: Boolean,
    label: String,
) {
    val colors = MaterialTheme.colorScheme
    val w = size.x; val h = size.y; val d = size.z
    val annotationScale = maxOf(w, h, d)
    if (instance != null) {
        ModelNode(instance, scaleToUnits = DemoSubjects.spatialAnswer.realSizeMetres, autoAnimate = false, centerOrigin = Position(0f, -1f, 0f),
            apply = { if (ar) materialInstances = materialInstances.map { slots -> slots.map { fill } } })
    } else {
        // The object's own silhouette at the given size, not a bounding cube.
        silhouetteParts(spatialSilhouetteOf(label), w, h, d).forEach { part ->
            CubeNode(size = part.size, center = part.center, materialInstance = fill)
        }
    }
    // Architectural dimension lines: offset outside the object, with end ticks, so they read
    // as measurements rather than as the object's edges.
    val gap = annotationScale * 0.07f
    val tick = annotationScale * 0.035f
    val r = annotationScale * 0.0035f
    @Composable
    fun line(a: Position, b: Position, tickAxis: Position) {
        TubeNode(points = listOf(a, b), radius = r, materialInstance = edge)
        listOf(a, b).forEach { end ->
            TubeNode(points = listOf(end - tickAxis * tick, end + tickAxis * tick), radius = r, materialInstance = edge)
        }
    }
    // Width, along the front at floor level; depth, along the right side; height, front-left.
    line(Position(-w/2, 0f, d/2 + gap), Position(w/2, 0f, d/2 + gap), Position(z = 1f))
    line(Position(w/2 + gap, 0f, d/2), Position(w/2 + gap, 0f, -d/2), Position(x = 1f))
    line(Position(-w/2 - gap, 0f, d/2), Position(-w/2 - gap, h, d/2), Position(x = 1f))
    val labels = listOf(
        w to Position(0f, annotationScale * 0.06f, d/2 + gap * 2.2f),
        d to Position(w/2 + gap * 2.6f, annotationScale * 0.06f, 0f),
        h to Position(-w/2 - gap * 3.2f, h/2, d/2),
    )
    labels.forEach { (value, position) ->
        // 4:1 like TextNode's 512×128 bitmap, with a font that fills it: legible at card size.
        val labelText = formatMeasureLength(value, LocalLocale.current.platformLocale)
        val labelFontSize = if (labelText.length > 8) 68f else 84f
        TextNode(text = labelText, fontSize = labelFontSize, position = position,
            widthMeters = annotationScale * 0.32f, heightMeters = annotationScale * 0.08f,
            textColor = colors.onPrimary.toArgb(), backgroundColor = colors.primary.toArgb(), cameraPositionProvider = camera)
    }
}

/** Warm, matte off-white: the silhouette reads as a material, in light and dark themes alike. */
private val SILHOUETTE_COLOR = androidx.compose.ui.graphics.Color(0xFFE9E4DA)

// Keep the sample at its exact scale when the editable tape labels round to whole inches.
private const val DESK_WIDTH = 0.8f
private const val DESK_DEPTH = 0.4f
private const val DESK_HEIGHT = 0.75f

internal fun spatialExample(strings: DemoStrings): String = strings.get(
    R.string.spatial_sentence,
    formatMeasureLength(DESK_WIDTH, strings.locale),
    formatMeasureLength(DESK_DEPTH, strings.locale),
    formatMeasureLength(DESK_HEIGHT, strings.locale),
)

internal fun spatialDeskExample(strings: DemoStrings) = SpatialResult.Success(
    SpatialAnswerSpec(
        v = 1,
        subject = SpatialObject.Box(listOf(DESK_WIDTH, DESK_HEIGHT, DESK_DEPTH)),
        dimensionSource = DimensionSource.USER,
        placement = SpatialPlacement.FLOOR,
        label = strings.get(R.string.spatial_desk),
    ),
)

// The closest whole inch to 10 m is already outside the accepted range.
internal fun spatialMaximum(locale: Locale): String {
    val limit = SpatialAnswerSpec.MAX_SIZE_M
    val maximum = when (MeasureUnitSystem.forLocale(locale)) {
        MeasureUnitSystem.Metric -> limit
        MeasureUnitSystem.Imperial -> (limit / METERS_PER_INCH).toInt() * METERS_PER_INCH
    }
    return formatMeasureLength(maximum, locale)
}

@Composable
private fun spatialErrorMessage(error: SpatialError, example: String): String = when (error) {
    SpatialError.InvalidSize -> {
        val locale = LocalLocale.current.platformLocale
        val minimum = formatMeasureLength(0.01f, locale)
        stringResource(R.string.spatial_error_size, minimum, spatialMaximum(locale))
    }
    SpatialError.UnknownSentence -> stringResource(R.string.spatial_error_sentence, example)
    SpatialError.UnknownAsset -> stringResource(R.string.spatial_error_asset)
    SpatialError.InvalidLabel -> stringResource(R.string.spatial_error_label)
    SpatialError.UnsupportedVersion -> stringResource(R.string.spatial_error_version)
    SpatialError.MalformedPayload -> stringResource(R.string.spatial_error_payload)
}
