@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package io.github.sceneview.demo.common.placement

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

/**
 * The one bundled catalogue both placement entry points offer.
 *
 * Before this list existed the AR View tab carried `AR_MODELS` (6 entries, helmet first)
 * and `ARPlacementDemo` carried `MODEL_CYCLE` (5 entries) — two hand-maintained lists for
 * one feature, which is the divergence #2482 is about. The surviving content is
 * `MODEL_CYCLE`'s, because it is the audited one: #2023 removed the Damaged Helmet from it
 * on the grounds that a helmet hovering over a floor reads as a test payload rather than
 * as content someone meant to put in the room. That audit never reached the AR View tab's
 * own list. It does now.
 *
 * Every entry is a grounded object — a piece of furniture or a household item — with a distinct
 * silhouette and material, so cycling the picker visibly changes the room.
 *
 * **What the catalogue offers, and why (2026-11-09).** Real products at their real size, as an
 * IKEA Place would show them: a sofa arrives 2.1 m long, a dining chair 74 cm tall. The rows used to
 * be Khronos glTF sample assets (Toy Car, Lantern, Velvet Sofa, Sheen Chair, Olive Dish) and the
 * Quaternius Ranger, all fitted into the same 0.3 m preview — material tests at toy size, which
 * is what "the demo models look bad" describes. These files are the HD pack's, bundled byte for
 * byte ([io.github.sceneview.demo.common.CatalogueProducts.BUNDLED]), authored in metres: the
 * sizes below are their own bounding boxes, so the read-out says "Actual size". The old GLBs
 * stay in the APK — `SampleAssets` fallbacks and other demos still load them.
 *
 * **Lettering and logos stay out of the first screen (#5247).** The picker is the demo's own
 * screen, so its first rows may end up in a store screenshot. Every Model Viewer model needs a
 * row here for "View in AR" at real size ([PlacementCatalogueCoverageTest]), so the Nike Air
 * Jordan 1 (its swoosh) and the SMEG toaster (its lettering) stay, below the fold; the first row
 * is the default selection, so it is never one of them.
 */
val BUNDLED_PLACEMENT_MODELS: List<PlacementModel> = listOf(
    PlacementModel(
        id = "porsche-911",
        displayName = "Porsche 911 Turbo (1975)",
        assetLocation = "models/porsche_911.glb",
        realWorldSizeMeters = 4.290f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "ferrari-f40",
        displayName = "Ferrari F40",
        assetLocation = "models/ferrari_f40.glb",
        realWorldSizeMeters = 4.530f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "dji-mavic-3-v2",
        displayName = "DJI Mavic 3 Cine",
        assetLocation = "models/dji_mavic_3_v2.glb",
        realWorldSizeMeters = 0.350f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "canon-eos-rp-v2",
        displayName = "Canon EOS RP",
        assetLocation = "models/canon_eos_rp_v2.glb",
        realWorldSizeMeters = 0.133f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "apple-watch-series-7",
        displayName = "Apple Watch Series 7",
        assetLocation = "models/apple_watch_series_7.glb",
        realWorldSizeMeters = 0.058f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "chess-set",
        displayName = "Marble chess set",
        assetLocation = "models/chess_set.glb",
        realWorldSizeMeters = 0.553f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "sony-mdr-7506",
        displayName = "Sony MDR-7506 headphones",
        assetLocation = "models/sony_mdr_7506.glb",
        realWorldSizeMeters = 0.220f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "air-jordan-1",
        displayName = "Nike Air Jordan 1",
        assetLocation = "models/air_jordan_1.glb",
        realWorldSizeMeters = 0.310f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "nintendo-switch-oled",
        displayName = "Nintendo Switch OLED",
        assetLocation = "models/nintendo_switch_oled.glb",
        realWorldSizeMeters = 0.248f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "xbox-wireless-controller",
        displayName = "Xbox Wireless Controller",
        assetLocation = "models/xbox_wireless_controller.glb",
        realWorldSizeMeters = 0.155f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "airpods-pro",
        displayName = "AirPods Pro",
        assetLocation = "models/airpods_pro.glb",
        realWorldSizeMeters = 0.088f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "gopro-hero-8",
        displayName = "GoPro HERO8",
        assetLocation = "models/gopro_hero_8.glb",
        realWorldSizeMeters = 0.066f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "kitchenaid-stand-mixer",
        displayName = "KitchenAid stand mixer",
        assetLocation = "models/kitchenaid_stand_mixer.glb",
        realWorldSizeMeters = 0.400f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "smeg-toaster",
        displayName = "SMEG toaster",
        assetLocation = "models/smeg_toaster.glb",
        realWorldSizeMeters = 0.310f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "rivet-sloane-sofa",
        displayName = "Rivet Sloane sofa",
        assetLocation = "models/rivet_sloane_sofa.glb",
        realWorldSizeMeters = 2.14f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "rivet-aiden-armchair",
        displayName = "Rivet Aiden armchair",
        assetLocation = "models/rivet_aiden_armchair.glb",
        realWorldSizeMeters = 0.93f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "rivet-arc-floor-lamp",
        displayName = "Rivet arc floor lamp",
        assetLocation = "models/rivet_arc_floor_lamp.glb",
        realWorldSizeMeters = 1.93f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "wishbone-chair",
        displayName = "Wishbone dining chair",
        assetLocation = "models/wishbone_chair.glb",
        realWorldSizeMeters = 0.74f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "polyhaven-lounge-chair",
        displayName = "Lounge chair",
        assetLocation = "models/polyhaven_mid_century_lounge_chair.glb",
        realWorldSizeMeters = 1.19f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "polyhaven-wall-clock",
        displayName = "Wall clock",
        assetLocation = "models/polyhaven_wall_clock.glb",
        realWorldSizeMeters = 0.32f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "marble-bust",
        displayName = "Roman marble bust",
        assetLocation = "models/marble_bust.glb",
        realWorldSizeMeters = 0.480f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "leica-m3",
        displayName = "Leica M3",
        assetLocation = "models/leica_m3.glb",
        realWorldSizeMeters = 0.240f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "boombox",
        displayName = "Retro Boombox",
        assetLocation = "models/boombox.glb",
        realWorldSizeMeters = 0.560f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "architect-lamp",
        displayName = "Architect desk lamp",
        assetLocation = "models/architect_lamp.glb",
        realWorldSizeMeters = 0.580f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "bell-x1",
        displayName = "Bell X-1 (1947)",
        assetLocation = "models/bell_x1.glb",
        realWorldSizeMeters = 10.410f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "triceratops-skeleton",
        displayName = "Triceratops skeleton",
        assetLocation = "models/triceratops_skeleton.glb",
        realWorldSizeMeters = 5.880f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "mech-drone",
        displayName = "Mech drone (sci-fi)",
        assetLocation = "models/mech_drone.glb",
        realWorldSizeMeters = 0.600f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "perseverance-rover",
        displayName = "Perseverance Mars Rover",
        assetLocation = "models/perseverance_rover.glb",
        realWorldSizeMeters = 3.110f,
        sizeIsMeasured = true,
    ),
    PlacementModel(
        id = "nasa-ingenuity",
        displayName = "Ingenuity Mars Helicopter",
        assetLocation = "models/nasa_ingenuity.glb",
        realWorldSizeMeters = 1.200f,
        sizeIsMeasured = true,
    ),
)

/**
 * Resolves the Model Viewer's "View in AR" handoff (#3493) — and "Open with SceneView"'s
 * (#3482) — into the extra picker row AR must arm immediately when the model it names is NOT
 * already in [catalogue]. Returns `null` when there is nothing to add: either no model was
 * handed off, or it already matches a catalogue row by full asset path or bare file stem (that
 * row's own curated name and size win instead).
 *
 * Before this existed, an uncatalogued handoff — the Model Viewer's Damaged Helmet, deliberately
 * left out of [BUNDLED_PLACEMENT_MODELS] by #2023 ("a helmet hovering over a floor reads as a
 * test payload") — silently produced no armed row at all: the caller's `requestedRow` stayed
 * `null`, `flow.enterAr()` never fired, and the user landed on the chooser instead of the camera
 * they explicitly asked for by tapping "View in AR" on a model they were already looking at. The
 * catalogue's curation is a rule about what the chooser offers a fresh visitor; it must never be
 * read as a veto over an explicit "take me to AR with THIS model" request.
 *
 * [requestedModel] is the raw route argument: a bundled asset path, its bare file stem, or a
 * `file://` location for an opened/streamed file (recognised by the scheme, not a flag). A
 * `file://` location prefers [openedDisplayName] for its label — the location's own basename is
 * the staged copy's fixed name (`opened-model`), which would tell the user nothing — and carries
 * whatever real-world size the viewer measured, in [openedSizeMeters] (the whole point for a
 * 3MF, which carries true manufacturing size). Any other unmatched location falls back to
 * [requestedDisplayName] (the viewer's own name for the model it was showing), then to a name
 * derived from the location itself — the full basename for a user's file (extension included,
 * because that is how they named it) and the bare stem for a bundled asset path (whose
 * extension is an implementation detail).
 *
 * [openedSizeMeters] is honoured for a `file://` location only: it is a measurement of the
 * file the viewer had loaded, and must never leak onto a bundled row whose catalogue size —
 * or the default — is the truthful one.
 */
fun resolveRequestedExtraPlacementRow(
    requestedModel: String?,
    catalogue: List<PlacementModel> = BUNDLED_PLACEMENT_MODELS,
    requestedDisplayName: String? = null,
    openedDisplayName: String? = null,
    openedSizeMeters: Float? = null,
): PlacementModel? {
    val location = requestedModel?.takeIf { it.isNotBlank() } ?: return null
    val matchesCatalogue = catalogue.any { model ->
        model.assetLocation == location ||
            model.assetLocation.substringAfterLast('/').substringBeforeLast('.') == location
    }
    if (matchesCatalogue) return null
    val isOpenedFile = location.startsWith("file://")
    val basename = location.substringAfterLast('/')
    val measuredSize = openedSizeMeters?.takeIf { isOpenedFile && it.isFinite() && it > 0f }
    return PlacementModel(
        id = if (isOpenedFile) OPENED_FILE_PLACEMENT_ROW_ID else REQUESTED_MODEL_PLACEMENT_ROW_ID,
        displayName = (if (isOpenedFile) openedDisplayName else null)
            ?: requestedDisplayName
            ?: (if (isOpenedFile) basename else basename.substringBeforeLast('.'))
                .ifBlank { "Your file" },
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
    private val selectedIdState: MutableState<String>,
) {
    /** Id of the armed row — what the NEXT tap places. Read at tap time, never captured. */
    var selectedId: String
        get() = selectedIdState.value
        set(value) {
            selectedIdState.value = value
        }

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
fun rememberPlacementPickerState(initialSelectedId: String): PlacementPickerState {
    val selectedId = rememberSaveable { mutableStateOf(initialSelectedId) }
    return remember { PlacementPickerState(selectedId) }
}

/**
 * The armed row, or the first row when the saved selection is not in this catalogue (an id
 * can outlive a catalogue edit across a process death). Never throws, and never returns a
 * row the user cannot see in the sheet.
 */
fun List<PlacementModel>.armed(picker: PlacementPickerState): PlacementModel? =
    firstOrNull { it.id == picker.selectedId } ?: firstOrNull()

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
                fontWeight = FontWeight.Bold,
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
                items(models.size) { index ->
                    val model = models[index]
                    PlacementModelCard(
                        model = model,
                        selected = model.id == picker.selectedId,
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
        ?.substringAfterLast('/')?.substringBeforeLast('.')
        // A catalogue product bundled byte for byte from the HD pack keeps its card render under
        // the pack's `hd_` key, as the Model Viewer looks it up (`thumbnailStem`): #5376 renamed
        // the hero files to bare stems, and the DJI, Canon, Watch, Sony… cards lost their picture.
        ?.let { stem -> ModelThumbnails.resourceFor(stem) ?: ModelThumbnails.resourceFor("hd_$stem") }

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
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(SceneViewTokens.Radius.sm),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // The generated thumbnail of what this card's `assetLocation` currently
                // resolves to, the generic AR glyph otherwise. Before #3324 every card
                // rendered the same glyph, so the grid was six identical tiles under six
                // labels and the only way to know what a row looked like was to place it.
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
                            .clip(RoundedCornerShape(SceneViewTokens.Radius.sm)),
                    )
                } else {
                    PlacementGlyph()
                }
            }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            Text(
                text = model.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                // Explicit, because the inherited content colour resolved to
                // `onSurfaceVariant` — the caption's own colour — so name and "Streamed"
                // read as one two-line title instead of a name and its caption (#3987).
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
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
