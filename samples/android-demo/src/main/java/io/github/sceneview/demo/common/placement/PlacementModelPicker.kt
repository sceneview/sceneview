@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.internal.DemoSubjects

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import io.github.sceneview.demo.ui.viewer.ModelThumbnails
import kotlinx.coroutines.launch

/**
 * Where a placeable model's bytes come from — the only distinction the canonical picker
 * draws between two catalogue rows.
 *
 * It is surfaced (as a caption on the streamed cards only) because it is the one thing a
 * user cannot infer from a model's name and which changes what happens next: a streamed
 * row may still be downloading, and until it lands nothing is placed — the session keeps
 * scanning and places the real file when it arrives.
 */
enum class PlacementModelSource { Bundled, Streamed }

/**
 * One row of the canonical placement model picker.
 *
 * Deliberately *flat* — a resolved [assetLocation] and a display name, never a slug plus
 * a resolver plus an index. Both hosts (the AR View tab and the `ar-placement` demo) build
 * the same list shape, so the picker and the placement itself read the **same** row, which
 * is what makes "what is being placed?" answerable with one lookup
 * ([#2476](https://github.com/sceneview/sceneview/issues/2476)).
 *
 * @param id Stable identity used for selection. Survives a list rebuild — an index does
 *   not, and a streamed row landing mid-session must not shift what is armed.
 * @param assetLocation `assets/`-relative path for a bundled GLB, or a `file://…` URI for
 *   a staged streamed one. NEVER null: a streamed row whose download is still in flight
 *   carries its own bundled fallback here, so a tap during the download is never a no-op.
 * @param pending `true` while a streamed row's download is in flight — drives the
 *   "Streaming …" wording on the card. A pending row is **not** offered to the session:
 *   the object appears when the real file has landed, never as a stand-in.
 */
@Immutable
data class PlacementModel(
    val id: String,
    val displayName: String,
    val assetLocation: String,
    /**
     * The object's **real-world size** in metres — its longest dimension as it would be if
     * you put the real thing in the room. Fed to `ModelNode(scaleToUnits = …)`, so this is
     * literally what 100 % means on the pinch readout (#3326).
     *
     * Every row used to carry the same `0.3f`, which is where "AR placement doesn't feel
     * right" starts: a soldier, a fox, a lantern and a toy car all arrived as 30 cm
     * objects, so nothing in the room was ever the size the room says it should be. The
     * numbers here are the physical objects' sizes, not a framing convenience — and they
     * are declared per row rather than trusted from the glTF because these assets are not
     * authored in metres (the Khronos Fox is ~140 units long).
     */
    val realWorldSizeMeters: Float = DEFAULT_REAL_WORLD_SIZE_METERS,
    /**
     * Whether [realWorldSizeMeters] is the asset's **measured** size (its own bounding box,
     * or the bounds of a file the user opened) rather than an estimate of what the real
     * object would be. Decides the pinch read-out's label: "Actual size" vs "Preview size"
     * (plan §2.3) — the number never claims more than the asset knows.
     */
    val sizeIsMeasured: Boolean = false,
    val source: PlacementModelSource = PlacementModelSource.Bundled,
    val pending: Boolean = false,
    /**
     * A streamed row's own Sketchfab thumbnail, or `null` until it is known (no API key,
     * offline, metadata still in flight). A streamed card shows this or the generic glyph —
     * never the picture of its bundled fallback, which is a different model (#3987).
     */
    val thumbnailUrl: String? = null,
    /** glTF variant from the 3D handoff, retained when the row is re-armed. */
    val materialVariant: String? = null,
    /** Only the substitute row carries the notice, including after Reset or a mode switch. */
    val usesStandIn: Boolean = false,
    /** A framing fallback has no physical meaning, even if a catalogue estimate happens to equal it. */
    val sizeIsFallback: Boolean = !sizeIsMeasured && realWorldSizeMeters == DEFAULT_REAL_WORLD_SIZE_METERS,
) {
    companion object {
        /**
         * Fallback real-world size, in metres, for a model whose true size nothing knows — a file
         * the user opened whose bounds have not been measured yet (#3482). Every catalogue row
         * declares its own; this is only ever the last resort.
         */
        const val DEFAULT_REAL_WORLD_SIZE_METERS: Float = 0.3f
    }
}

/** Offline subjects with estimated physical dimensions, in Floor catalogue order. */
val BUNDLED_PLACEMENT_MODELS: List<PlacementModel> = DemoSubjects.arPicker.map { subject ->
    PlacementModel(
        id = subject.id, displayName = subject.displayName, assetLocation = subject.assetPath,
        realWorldSizeMeters = subject.realSizeMetres, sizeIsFallback = false,
    )
}

/** `models/phoenix_bird.glb` → `phoenix_bird`. */
private fun String.assetStem(): String = substringAfterLast('/').substringBeforeLast('.')

/**
 * The row to arm for a model handed over by another screen ("View in AR", "Open with SceneView").
 *
 * A location the catalogue knows, by asset path or by bare file stem, keeps that row's name and size.
 * Any other location gets a row of its own: the catalogue is what a visitor is offered, not a veto on
 * a model the user asked to see in AR (#3493).
 */
internal fun PlacementHandoff.placementRow(
    catalogue: List<PlacementModel> = BUNDLED_PLACEMENT_MODELS,
): PlacementModel? {
    if (location.isBlank()) return null
    val row = catalogue.firstOrNull { it.assetLocation == location || it.assetLocation.assetStem() == location }
        ?: requestedRow()
    return row.copy(
        materialVariant = materialVariant,
        usesStandIn = usesStandIn,
        realWorldSizeMeters = fitSizeMeters ?: row.realWorldSizeMeters,
        sizeIsFallback = row.sizeIsFallback && fitSizeMeters == null,
    )
}

/**
 * The row of a model the catalogue does not carry. Only a `file://` location, a file the user opened,
 * takes its name and its measured size from the viewer: the staged copy's own file name says nothing,
 * and that measurement must never reach a bundled model.
 */
private fun PlacementHandoff.requestedRow(): PlacementModel {
    if (!location.startsWith("file://")) {
        return PlacementModel(
            id = REQUESTED_MODEL_PLACEMENT_ROW_ID,
            displayName = displayName ?: location.assetStem().ifBlank { "Your file" },
            assetLocation = location,
        )
    }
    val measuredSize = openedSizeMeters?.takeIf { it.isFinite() && it > 0f }
    return PlacementModel(
        id = OPENED_FILE_PLACEMENT_ROW_ID,
        displayName = openedDisplayName ?: displayName ?: location.substringAfterLast('/').ifBlank { "Your file" },
        assetLocation = location,
        realWorldSizeMeters = measuredSize ?: PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS,
        sizeIsMeasured = measuredSize != null,
    )
}

/**
 * Row id for a file the user opened ("Open with SceneView", #3482). Its bytes are neither
 * bundled nor streamed, so the origin chip must stay silent on it rather than claim either.
 */
const val OPENED_FILE_PLACEMENT_ROW_ID: String = "opened-file"

/**
 * Row id for a bundled model the handoff named but the curated catalogue does not carry —
 * the Model Viewer's Damaged Helmet (#3493). Bundled like any catalogue row, so the origin
 * chip reports it as such.
 */
const val REQUESTED_MODEL_PLACEMENT_ROW_ID: String = "requested-model"

/**
 * Selection + sheet visibility for the canonical picker, hoisted out of both hosts.
 *
 * Hoisted rather than kept inside [TapToPlaceExperience] because the hosts read the
 * selection for their own chrome (the `ar-placement` demo's asset-source chip has to know
 * whether the armed row is streamed) and because it must survive the AR View tab's Reset,
 * which recreates the whole AR subtree.
 */
@Stable
class PlacementPickerState internal constructor(
    selectedIdState: MutableState<String?>,
) {
    /** A handoff or a deliberate pick, including a tap on the current surface's default. */
    var selectedId: String? by selectedIdState

    /** Whether the picker sheet is open. */
    var isSheetOpen: Boolean by mutableStateOf(false)
        private set

    fun openSheet() {
        isSheetOpen = true
    }

    fun dismissSheet() {
        isSheetOpen = false
    }
}

/**
 * Remembers a [PlacementPickerState]. The selected id is `rememberSaveable`, so a rotation
 * or a process death does not silently re-arm the first model behind the user's back.
 */
@Composable
fun rememberPlacementPickerState(initialSelectedId: String? = null): PlacementPickerState {
    val selectedId = rememberSaveable { mutableStateOf(initialSelectedId) }
    return remember { PlacementPickerState(selectedId) }
}

fun List<PlacementModel>.armed(picker: PlacementPickerState, wallMode: Boolean = false): PlacementModel? =
    placementForSurface(picker.selectedId, wallMode)

/** Resolve against this surface's catalogue without saving a default over the user's choice. */
internal fun List<PlacementModel>.placementForSurface(selectedId: String?, wallMode: Boolean): PlacementModel? {
    firstOrNull { it.id == selectedId }?.let { return it }
    if (wallMode) {
        // A streamed row may borrow the lantern's path until its own file arrives.
        firstOrNull {
            it.source == PlacementModelSource.Bundled && it.assetLocation == DemoSubjects.arWallPlacement.assetPath
        }?.let { return it }
    }
    return firstOrNull()
}

/**
 * The name the picker and the status pill agree on — "Streaming X…" while X is downloading.
 *
 * It used to feed a `PlacementModelBar`, an extended FAB floated over the camera (AR View
 * tab) or handed to the scaffold's bottom band (`ar-placement` demo). That bar is gone: it
 * was a theme-coloured control over an untheme-able camera frame, it duplicated the dock's
 * job, and no other demo in the app puts its two main actions anywhere but the dock. The
 * label survives because the *sheet* and the coaching line still name the armed model.
 */
@Composable
fun placementModelLabel(model: PlacementModel): String =
    if (model.pending) {
        stringResource(R.string.ar_picker_streaming, model.displayName)
    } else {
        model.displayName
    }

/**
 * The canonical model picker sheet — one grid of cards, one selected state, applied the
 * moment it is tapped.
 *
 * This is the AR View tab's sheet (the richer of the two variants #2482 compared: a
 * scannable grid rather than a horizontally-scrolling chip strip), now shared, plus the
 * one thing the chip strip did better — saying which rows stream and which ship in the APK.
 */
@Composable
fun PlacementModelPickerSheet(
    models: List<PlacementModel>,
    picker: PlacementPickerState,
) {
    if (!picker.isSheetOpen) return

    val armedId = models.armed(picker)?.id
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    DemoModalBottomSheet(
        onDismissRequest = { picker.dismissSheet() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .padding(
                    horizontal = SceneViewTokens.Space.md,
                    vertical = SceneViewTokens.Space.sm,
                )
                // #3716: the container now reaches the true bottom edge — clear the
                // navigation bar explicitly instead of relying on the system inset.
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.ar_pick_a_model),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = SceneViewTokens.Space.sm),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = PICKER_CARD_MIN_SIZE),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = PICKER_GRID_MAX_HEIGHT),
            ) {
                items(models) { model ->
                    PlacementModelCard(
                        model = model,
                        selected = model.id == armedId,
                        onClick = {
                            picker.selectedId = model.id
                            scope.launch {
                                sheetState.hide()
                                picker.dismissSheet()
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(SceneViewTokens.Space.md))
        }
    }
}

/**
 * The picker card's bundled thumbnail resource for [model], or `null` when the card has no
 * bundled picture of **this** model ([#3830](https://github.com/sceneview/sceneview/issues/3830)).
 *
 * Only a bundled row has one. A streamed row's `assetLocation` is either a `file://` URI
 * (no generated thumbnail for the downloaded bytes) or its slug's bundled fallback while the
 * download is pending — and that fallback is a different model: the "Coffee Mug" row pointed
 * at the Olive Dish, "Potted Monstera" at the Shiba, "Picture Frame" at the Soldier. Showing
 * the fallback's picture under the streamed row's name told the user they would get one
 * model and then placed another (#3987). A streamed card shows its own Sketchfab thumbnail
 * ([PlacementModel.thumbnailUrl]) or the generic AR glyph instead.
 */
internal fun placementThumbnailResFor(model: PlacementModel): Int? =
    model.assetLocation
        .takeIf { model.source == PlacementModelSource.Bundled && !it.startsWith("file://") }
        ?.let { ModelThumbnails.resourceFor(it.assetStem()) }

/** Display-only compensation for extra whitespace in a bundled picker thumbnail. */
internal fun placementThumbnailScaleFor(assetSlug: String): Float =
    when (assetSlug) {
        "dji_mavic_3_v2" -> 1.6f
        else -> 1f
    }

@Composable
internal fun PlacementModelCard(
    model: PlacementModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(SceneViewTokens.Radius.md)
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
        modifier = Modifier.border(
            width = if (selected) PICKER_CARD_SELECTED_BORDER else 0.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            shape = shape,
        ),
        shape = shape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SceneViewTokens.Space.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PICKER_CARD_MEDIA_HEIGHT)
                    .clip(RoundedCornerShape(SceneViewTokens.Radius.sm))
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(SceneViewTokens.Radius.sm),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val thumbnail = placementThumbnailResFor(model)
                val streamedThumbnail = model.thumbnailUrl
                    ?.takeIf { model.source == PlacementModelSource.Streamed }
                if (streamedThumbnail != null) {
                    // A streamed row's own Sketchfab render (#3987). The glyph stays the
                    // fallback if the image itself fails, so a tile is never left empty.
                    AsyncNetworkImage(
                        url = streamedThumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PICKER_CARD_MEDIA_HEIGHT)
                            .clip(RoundedCornerShape(SceneViewTokens.Radius.sm)),
                        fallback = { PlacementGlyph() },
                    )
                } else if (thumbnail != null) {
                    Image(
                        painter = painterResource(thumbnail),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PICKER_CARD_MEDIA_HEIGHT)
                            .graphicsLayer {
                                val scale = placementThumbnailScaleFor(model.assetLocation.assetStem())
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                } else {
                    PlacementGlyph()
                }
            }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            Text(
                text = model.displayName,
                style = MaterialTheme.typography.labelLarge,
                // Explicit, because the inherited content colour resolved to
                // `onSurfaceVariant` — the caption's own colour — so name and "Streamed"
                // read as one two-line title instead of a name and its caption (#3987).
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // Only the streamed rows carry a caption: "bundled" is the unremarkable
            // default, and a caption on every card would be noise the eye has to filter
            // before it can compare two models.
            if (model.source == PlacementModelSource.Streamed) {
                Text(
                    text = stringResource(
                        if (model.pending) {
                            R.string.ar_picker_source_streaming
                        } else {
                            R.string.ar_picker_source_streamed
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The generic AR glyph a card shows when it has no picture of its own model. */
@Composable
private fun PlacementGlyph() {
    Icon(
        imageVector = Icons.Filled.ViewInAr,
        contentDescription = null,
        modifier = Modifier.size(PICKER_CARD_ICON_SIZE),
        tint = MaterialTheme.colorScheme.primary,
    )
}

// Picker-card geometry. Not `DESIGN.md` tokens, because none of these is one: they are the
// size of a model thumbnail and the height at which the grid stops growing and starts
// scrolling — component measurements, kept named and in one place rather than sprinkled as
// literals through the layout.
private val PICKER_CARD_MIN_SIZE = 110.dp
private val PICKER_CARD_MEDIA_HEIGHT = 80.dp
private val PICKER_CARD_ICON_SIZE = 36.dp
private val PICKER_CARD_SELECTED_BORDER = 2.dp
private val PICKER_GRID_MAX_HEIGHT = 480.dp
