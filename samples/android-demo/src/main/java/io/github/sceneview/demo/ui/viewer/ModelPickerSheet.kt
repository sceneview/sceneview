@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    io.github.sceneview.ExperimentalSceneViewApi::class,
)

package io.github.sceneview.demo.ui.viewer

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.home.outlineSubtle
import io.github.sceneview.rememberEngine
import io.github.sceneview.snapshot.ModelSnapshot
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.rememberModelSnapshot
import io.github.sceneview.snapshot.rememberModelThumbnail
import kotlinx.coroutines.launch

/**
 * A model the viewer ships in its APK.
 *
 * @param description one line saying what the model shows, under its name in the picker.
 * @param frontYaw yaw, in degrees, that turns the asset's front toward the viewer's camera. The
 *   viewer looks from +Z (the glTF front); an asset authored facing -Z needs 180 or the picker's
 *   thumbnail and the viewer disagree about which side of the model is shown (#3828).
 * @param hdAssetId id of an HD pack asset (`assets/hd-pack/android.json`). The entry then opens
 *   that model once it is on the device, and [assetPath] is only its bundled stand-in, shown
 *   instantly while the HD file downloads or loads.
 *   `null` for an HD entry the APK has nothing close to (the Museum & Space shelf): the stage then
 *   shows its [thumbnailStem] render, never an unrelated model, until the HD file is in.
 * @param thumbnailStem [ModelThumbnails] key when it is not the stem of [assetPath].
 * @param autoplayAnimations `false` for a model whose clips are not a performance but a rig —
 *   Perseverance's 23 mechanism clips: it opens still, and the animation bar still plays them.
 * @param scale metres per model unit, for a bundled file not authored in metres. The viewer
 *   frames the model at its glTF size, and its camera stops at 900 m: the Phoenix Bird, ~960
 *   units long, put the eye inside the bird until it was shown at a bird's size.
 * @param restFill framing scale for the still opening pose. Once the Phoenix moves it keeps
 *   the closer vertical fit, with the full width reserved for its outstretched wings.
 * @param airborne `true` for a model that never touches the floor: it drops the tight contact
 *   core, which is the shadow of something standing there, and keeps the broad one.
 */
data class BundledViewerModel(
    val assetPath: String?,
    val displayName: String,
    @StringRes val description: Int? = null,
    val frontYaw: Float = 0f,
    val hdAssetId: String? = null,
    val thumbnailStem: String? = null,
    val autoplayAnimations: Boolean = true,
    val scale: Float = 1f,
    val restFill: Float = 1f,
    val airborne: Boolean = false,
) {
    init {
        require(assetPath != null || (hdAssetId != null && thumbnailStem != null)) {
            "$displayName: an entry with no bundled model must be an HD entry with a thumbnail"
        }
    }

    val assetName: String? get() = assetPath?.substringAfterLast('/')?.substringBeforeLast('.')

    /** Identity in the picker: an HD entry shares its stand-in's [assetPath] with another card. */
    val key: String get() = hdAssetId?.let { "hd:$it" } ?: assetPath.orEmpty()

    /**
     * Thumbnail stem ([ModelThumbnails]): [thumbnailStem] when set — an HD card pictures its HD
     * model, not the stand-in at [assetPath] — else the asset's own stem.
     */
    val thumbnailName: String get() = thumbnailStem ?: assetName.orEmpty()
}

/** One shelf of the Models sheet's real-product catalogue (#4560): a category and its models. */
data class CatalogueShelf(
    @StringRes val title: Int,
    val models: List<BundledViewerModel>,
)

/**
 * The scenes the picker opens, besides a single model.
 *
 * Scenes stream through the Sketchfab proxy. Each card captures the streamed scene; bundled stand-ins
 * remain available only as runtime fallbacks when the proxy cannot stream their models.
 *
 * #4039 also removed the Scene Gallery: one streamed model at a time on a black stage, not a
 * scene. Streamed single models are what "Surprise me" is for.
 */
enum class ViewerScene(
    @StringRes val title: Int,
    @StringRes val description: Int,
    @DrawableRes val preview: Int,
) {
    Park(
        title = R.string.demo_multi_model_title,
        description = R.string.demo_model_picker_park_desc,
        preview = R.drawable.model_picker_park_streamed,
    );

    companion object {
        fun available(): List<ViewerScene> = entries
    }
}

/**
 * The Models sheet — one picker for the whole viewer, opened from the Models dock item of all
 * sections (#3828).
 *
 * Two sections, both made of the same card: **Scenes** first, so a destination that is not a
 * single model is seen before anything else (scenes used to be text rows under the grid that
 * nobody scrolled to), then the **single models**. Every card is a picture of what it opens: a
 * render of the exact bundled GLB (see `tools/demo-previews/README.md`) or a capture of the scene.
 *
 * There is no "Surprise me" here any more. The viewer's floating pill is the one entry point — two
 * copies of the same action, one of them inside a sheet, was the confusion the issue reports.
 *
 * @param selectedKey [BundledViewerModel.key] of the model on screen, outlined; `null` outside
 *   the single-model section.
 * @param currentScene the scene on screen, outlined; `null` in the single-model section.
 * @param onSelect Start loading the model immediately. Keep the picker composed until [onDismiss].
 * @param catalogueShelves the real-product shelves (#4560) — HD pack files, downloaded per model —
 *   shown after [models], one titled grid each; empty hides them.
 * @param museumModels the "Museum & Space" shelf — HD pack scans, downloaded after install —
 *   shown last; empty hides the section.
 */
@Composable
fun ModelPickerSheet(
    models: List<BundledViewerModel>,
    selectedKey: String?,
    currentScene: ViewerScene?,
    onSelect: (BundledViewerModel) -> Unit,
    onScene: (ViewerScene) -> Unit,
    onDismiss: () -> Unit,
    museumModels: List<BundledViewerModel> = emptyList(),
    catalogueShelves: List<CatalogueShelf> = emptyList(),
    scenes: List<ViewerScene> = ViewerScene.available(),
    snapshotEngine: com.google.android.filament.Engine? = null,
    loading: Boolean = false,
) {
    // As in the AR picker, a grid of packaged thumbnails needs no Filament renderer.
    val needsSnapshot = remember(models, catalogueShelves, museumModels) {
        models.any { it.snapshotPath != null } || museumModels.any { it.snapshotPath != null } ||
            catalogueShelves.any { shelf -> shelf.models.any { it.snapshotPath != null } }
    }
    val snapshot = if (needsSnapshot) rememberModelSnapshot(snapshotEngine ?: rememberEngine()) else null
    // Fully expanded from the start (`skipPartiallyExpanded`). The grid is a plain Column of
    // Rows rather than a LazyVerticalGrid: a lazy grid inside a sheet needs a bounded height, and
    // the `heightIn(max = …)` cap it had cut the last row's captions (QA round 3). The whole sheet
    // scrolls on short screens instead of a grid scrolling inside it.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val selectModel: (BundledViewerModel) -> Unit = { model ->
        onSelect(model)
        val clock = checkNotNull(scope.coroutineContext[MonotonicFrameClock])
        scope.launch(PickerExitClock(clock)) {
            sheetState.hide()
            if (!sheetState.isVisible) onDismiss()
        }
    }
    ModelPickerModal(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SceneViewTokens.Space.md),
        ) {
            Text(
                stringResource(R.string.demo_model_picker_title),
                style = SceneViewTokens.Type.title,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (scenes.isNotEmpty()) {
                PickerSectionHeader(R.string.demo_model_picker_scenes, top = SceneViewTokens.Space.md)
                CardRow(scenes) { scene ->
                    PickerCard(
                        title = stringResource(scene.title),
                        subtitle = stringResource(scene.description),
                        selected = scene == currentScene,
                        onClick = { onScene(scene) },
                    ) {
                        // A capture of the scene itself — its own stage, and the models this build
                        // loads into it.
                        Image(
                            painter = painterResource(scene.preview),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            PickerSectionHeader(R.string.demo_model_picker_models, top = SceneViewTokens.Space.lg)
            ModelGrid(models, selectedKey, selectModel, snapshot, loading)
            // HD pack (2026-09-29): museum scans downloaded after install. Their own shelf, after
            // the bundled models, so a card that needs a download is never mistaken for one that
            // opens at once — each card's caption says so.
            // Real products (#4560), everyday first — after the bundled models for the same
            // reason as the museum shelf: every card here downloads before it opens.
            catalogueShelves.forEach { shelf ->
                PickerSectionHeader(shelf.title, top = SceneViewTokens.Space.lg)
                ModelGrid(shelf.models, selectedKey, selectModel, snapshot, loading)
            }
            if (museumModels.isNotEmpty()) {
                PickerSectionHeader(R.string.demo_model_picker_museum, top = SceneViewTokens.Space.lg)
                ModelGrid(museumModels, selectedKey, selectModel, snapshot, loading)
            }
            Spacer(Modifier.navigationBarsPadding().height(SceneViewTokens.Space.md))
        }
    }
}

// Material 3 uses fastEffectsSpec for hide(), even for a full window of travel. Its
// expressive spring covers 90% in about 64 ms. Give Models a longer slide while
// Material still owns the offset and dismissal target observed by Home.
@Composable
private fun ModelPickerModal(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inherited = MaterialTheme.motionScheme
    // QA mode, inspection and a zeroed transition scale hold the chrome still (Motion.kt).
    val motionEnabled = LocalMotionEnabled.current
    val motion = remember(inherited, motionEnabled) {
        object : MotionScheme by inherited {
            override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
                if (motionEnabled) tween(SceneViewTokens.Duration.shortMillis, easing = FastOutLinearInEasing)
                else snap()
        }
    }
    MaterialTheme(motionScheme = motion) {
        ViewerModalBottomSheet(onDismissRequest, sheetState, content = content)
    }
}

// As with the viewer's opening move, an upload can take several vsyncs. Limit the
// time spent per delivered frame for this hide only, preserving Compose's duration scale.
private class PickerExitClock(private val parent: MonotonicFrameClock) : MonotonicFrameClock {
    private var previous: Long? = null
    private var elapsed = 0L

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
        parent.withFrameNanos { now ->
            previous?.let { elapsed += (now - it).coerceAtMost(32_000_000L) }
            previous = now
            onFrame(elapsed)
        }
}

private val BundledViewerModel.snapshotPath: String?
    get() = assetPath?.takeIf { hdAssetId == null && ModelThumbnails.resourceFor(thumbnailName) == null }

/** Model cards, two per row; the card showing on screen is outlined. */
@Composable
private fun ModelGrid(
    models: List<BundledViewerModel>,
    selectedKey: String?,
    onSelect: (BundledViewerModel) -> Unit,
    snapshot: ModelSnapshot?,
    loading: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
        models.chunked(2).forEach { row ->
            CardRow(row) { model ->
                PickerCard(
                    title = model.displayName,
                    subtitle = model.description?.let { stringResource(it) },
                    selected = model.key == selectedKey,
                    onClick = { onSelect(model) },
                ) {
                    // A transparent render of the exact GLB this card opens, on the card's
                    // own fill — so it sits right in both themes.
                    val resource = ModelThumbnails.resourceFor(model.thumbnailName)
                    val thumbnail = if (snapshot != null) model.snapshotPath?.let {
                        rememberModelThumbnail(
                            snapshot, it, size = 160.dp,
                            options = ModelSnapshotOptions(
                                yawDegrees = ModelSnapshotOptions.DEFAULT_YAW_DEGREES + model.frontYaw,
                            ),
                        )
                    } else null
                    if (resource != null) {
                        Image(
                            painter = painterResource(resource),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (thumbnail is ModelThumbnailState.Ready) {
                        Image(
                            bitmap = thumbnail.bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else Icon(
                        Icons.Outlined.ViewInAr,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    if (loading && model.key == selectedKey) {
                        androidx.compose.material3.CircularProgressIndicator(
                            Modifier.align(Alignment.TopEnd).size(20.dp), strokeWidth = 2.dp,
                        )
                    }
                }
            }
        }
    }
}

/** A section label, styled like the home catalogue's section headers (`DESIGN.md`). */
@Composable
private fun PickerSectionHeader(@StringRes text: Int, top: Dp) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = top, bottom = SceneViewTokens.Space.sm),
    )
}

/**
 * Two equal columns of equal height; a lone last item keeps its column width.
 *
 * A caption that wraps to a second line grows both cards of the row. The height is asked of each
 * card at its exact column width, gap included. A `Row` with `IntrinsicSize.Min` measured the
 * cards as if there were no gap, so a caption that only wraps at the real width was given one
 * line and ellipsized ("Wooden post, metal lante…", #3828 QA).
 */
@Composable
private fun <T> CardRow(items: List<T>, card: @Composable (T) -> Unit) {
    Layout(
        content = { items.forEach { card(it) } },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val gap = SceneViewTokens.Space.sm.roundToPx()
        val width = (constraints.maxWidth - gap) / 2
        val height = measurables.maxOf { it.maxIntrinsicHeight(width) }
        val placeables = measurables.map { it.measure(Constraints.fixed(width, height)) }
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { index, placeable -> placeable.placeRelative(index * (width + gap), 0) }
        }
    }
}

/**
 * The home catalogue's card anatomy (5:4 media over a `type-card` title and a `type-caption`
 * line), on `surface-container-high` — the `DESIGN.md` role for a tile on a container. The card
 * showing on screen gets the 2dp `primary` outline instead of the hairline.
 */
@Composable
private fun PickerCard(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    media: @Composable BoxScope.() -> Unit,
) {
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(SceneViewTokens.Radius.md),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) {
            BorderStroke(SceneViewTokens.Layout.selectedOutlineWidth, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(SceneViewTokens.Layout.hairlineWidth, outlineSubtle())
        },
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(SceneViewTokens.Layout.mediaAspect),
                content = media,
            )
            Column(
                Modifier.fillMaxWidth().padding(
                    top = SceneViewTokens.Home.cardTextPaddingTop,
                    start = SceneViewTokens.Home.cardTextPaddingHorizontal,
                    end = SceneViewTokens.Home.cardTextPaddingHorizontal,
                    bottom = SceneViewTokens.Home.cardTextPaddingBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Text(
                    title,
                    style = SceneViewTokens.Type.card,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Two lines, as on iOS: "Apollo 11 Command Module" read "Apollo 11 Comman…"
                    // on one. [CardRow] grows the whole row, so the two cards stay level.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = SceneViewTokens.Type.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
