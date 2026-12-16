@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.demos.internal.productPageVariantLabel
import io.github.sceneview.demo.theme.DesignTokens
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoAccent
import kotlin.math.roundToInt

/**
 * The pre-camera showroom for the placement flow. The chooser and the in-AR picker
 * share [picker], and the availability check is hoisted by the host.
 */
@Composable
fun PlacementChooserScreen(
    models: List<PlacementModel>,
    picker: PlacementPickerState,
    flow: PlacementFlowState,
    arSupported: Boolean?,
    onBack: () -> Unit,
    title: String,
    teaches: String,
    modifier: Modifier = Modifier,
    wallMode: Boolean = false,
    onWallModeChange: (Boolean) -> Unit = {},
) {
    val armedModel = models.armed(picker, wallMode)
    val ctaState = placementCtaState(arSupported = arSupported, hasArmedModel = armedModel != null)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val accent = MaterialTheme.demoAccent
    var showInfo by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_button),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showInfo = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.ar_showroom_info),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    scrollBehavior = scrollBehavior,
                )
                ChooserDivider(PlacementChooserTestTags.TOP_BAR_EDGE)
            }
        },
        bottomBar = {
            PlacementChooserCta(ctaState, armedModel?.displayName, flow::enterAr)
        },
    ) { contentPadding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Let the preview shrink before the carousel scrolls behind the pinned CTA.
            val minStageHeight = 80.dp
            val verticalPadding = if (maxHeight <= 640.dp) SceneViewTokens.Space.sm else SceneViewTokens.Space.md
            // Leave room for three gaps and a quarter of the next tile at the trailing edge.
            val gutter = 10.dp
            val tileWidth = ((maxWidth - SceneViewTokens.Space.md - gutter * 3) / 3.25f)
                .coerceAtLeast(SceneViewTokens.Layout.touchTarget)

            Layout(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = verticalPadding),
                content = {
                    if (armedModel != null) {
                        PlacementShowroom(
                            model = armedModel,
                            wallMode = wallMode,
                            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
                        if (armedModel != null) {
                            ShowroomModelTitle(
                                model = armedModel,
                                modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                            )
                        }
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .padding(horizontal = SceneViewTokens.Space.md)
                                .fillMaxWidth()
                                .testTag(PlacementChooserTestTags.SURFACE_MODES),
                        ) {
                            listOf(R.string.ar_placement_floor, R.string.ar_placement_wall)
                                .forEachIndexed { index, label ->
                                    val isWall = index == 1
                                    val description = stringResource(
                                        if (isWall) R.string.ar_showroom_wall_cd else R.string.ar_showroom_floor_cd,
                                    )
                                    SegmentedButton(
                                        selected = wallMode == isWall,
                                        onClick = { onWallModeChange(isWall) },
                                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                                        modifier = Modifier
                                            .heightIn(min = SceneViewTokens.Layout.touchTarget)
                                            .semantics { contentDescription = description },
                                        colors = SegmentedButtonDefaults.colors(
                                            activeContainerColor = accent.copy(alpha = 0.12f),
                                            activeContentColor = accent,
                                            activeBorderColor = MaterialTheme.colorScheme.outline,
                                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                                            inactiveBorderColor = MaterialTheme.colorScheme.outline,
                                        ),
                                        label = { Text(stringResource(label)) },
                                    )
                                }
                        }
                        PlacementCarousel(models, armedModel?.id, wallMode, tileWidth, gutter) {
                            picker.selectedId = it
                        }
                    }
                },
            ) { measurables, constraints ->
                // Measure the controls at their natural height. The stage takes the remaining
                // space, with scrolling available when a short window or large text needs it.
                val controls = measurables.last().measure(constraints.copy(minHeight = 0))
                val gap = if (armedModel == null) 0 else SceneViewTokens.Space.sm.roundToPx()
                val stage = if (armedModel == null) null else {
                    val height = maxOf(minStageHeight.roundToPx(), constraints.minHeight - controls.height - gap)
                    measurables.first().measure(Constraints.fixed(constraints.maxWidth, height))
                }
                val controlsTop = (stage?.height ?: 0) + gap
                layout(constraints.maxWidth, maxOf(constraints.minHeight, controlsTop + controls.height)) {
                    stage?.placeRelative(0, 0)
                    controls.placeRelative(0, controlsTop)
                }
            }
        }
    }

    if (showInfo) {
        DemoModalBottomSheet(onDismissRequest = { showInfo = false }) {
            Text(
                text = teaches,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(SceneViewTokens.Space.lg),
            )
        }
    }
}

@Composable
internal fun placementTitle(model: PlacementModel): String {
    val meters = model.realWorldSizeMeters
    val size = if (meters >= 1f) {
        stringResource(R.string.ar_showroom_size_meters, meters)
    } else {
        stringResource(R.string.ar_showroom_size_centimeters, (meters * 100).roundToInt())
    }
    return model.placementTitleLine(size, placementModelLabel(model))
}

internal fun PlacementModel.placementTitleLine(localizedSize: String, name: String = displayName): String {
    val colourway = materialVariant?.takeIf { it.isNotBlank() }?.let(::productPageVariantLabel)
    return listOfNotNull(name, colourway, localizedSize.takeUnless { sizeIsFallback }).joinToString(" · ")
}

@Composable
internal fun ShowroomModelTitle(model: PlacementModel, modifier: Modifier = Modifier) {
    val sizeLabel = stringResource(
        if (model.sizeIsMeasured) R.string.ar_place_real_size else R.string.ar_place_preview_size,
    )
    Text(
        text = placementTitle(model),
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier
            .testTag(PlacementChooserTestTags.MODEL_TITLE)
            .semantics { if (!model.sizeIsFallback) stateDescription = sizeLabel },
    )
}

@Composable
private fun PlacementCarousel(
    models: List<PlacementModel>,
    selectedId: String?,
    wallMode: Boolean,
    tileWidth: Dp,
    gutter: Dp,
    onSelected: (String) -> Unit,
) {
    val selectedIndex = models.indexOfFirst { it.id == selectedId }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceAtLeast(0))
    // Reveal the surface default even if the catalogue arrives late. Taps keep the row still.
    var positionedOnEntry by rememberSaveable(wallMode) { mutableStateOf(false) }
    LaunchedEffect(wallMode, selectedIndex) {
        if (!positionedOnEntry && selectedIndex >= 0) {
            listState.scrollToItem(selectedIndex)
            positionedOnEntry = true
        }
    }

    // One horizontal viewport for the complete catalogue, including streamed and handed-off rows.
    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PlacementChooserTestTags.CATALOGUE)
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = SceneViewTokens.Space.md),
        horizontalArrangement = Arrangement.spacedBy(gutter),
    ) {
        items(models, key = { it.id }) { model ->
            ShowroomModelTile(model, model.id == selectedId, tileWidth) { onSelected(model.id) }
        }
    }
}

@Composable
private fun ShowroomModelTile(
    model: PlacementModel,
    selected: Boolean,
    width: Dp,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = MaterialTheme.demoAccent
    val shape = RoundedCornerShape(20.dp)
    val description = placementModelLabel(model)
    val selection = stringResource(
        if (selected) R.string.ar_showroom_selected else R.string.ar_showroom_unselected,
    )
    Column(
        modifier = Modifier
            .width(width)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(
                width = if (selected) 2.dp else SceneViewTokens.Layout.hairlineWidth,
                color = if (selected) accent else colors.outlineVariant,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = description
                stateDescription = selection
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            ShowroomThumbnail(model, Modifier.fillMaxSize().padding(6.dp))
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Text(
            text = model.displayName,
            // At large font scales a long word ("Chronograph") is wider than the tile:
            // hyphenate it instead of letting the line breaker cut it anywhere.
            style = MaterialTheme.typography.labelLarge.copy(
                hyphens = Hyphens.Auto,
                lineBreak = LineBreak.Paragraph,
            ),
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SceneViewTokens.Space.xs)
                .padding(bottom = SceneViewTokens.Space.md),
        )
    }
}

@Composable
private fun ChooserDivider(tag: String) {
    HorizontalDivider(
        thickness = SceneViewTokens.Layout.hairlineWidth,
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun PlacementChooserCta(
    state: PlacementCtaState,
    modelName: String?,
    onEnterAr: () -> Unit,
) {
    val label = if (modelName != null) {
        stringResource(R.string.ar_placement_cta_named, modelName)
    } else {
        stringResource(R.string.ar_placement_cta)
    }
    val description = if (modelName != null) {
        stringResource(R.string.ar_showroom_place_cd, modelName)
    } else {
        label
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ChooserDivider(PlacementChooserTestTags.CTA_BAR_EDGE)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Button(
                    onClick = onEnterAr,
                    enabled = state == PlacementCtaState.READY,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DesignTokens.Light.accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .semantics { contentDescription = description },
                ) {
                    Text(
                        text = label,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                placementCtaHelpRes(state)?.let { helpRes ->
                    Text(
                        text = stringResource(helpRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun placementCtaHelpRes(state: PlacementCtaState): Int? = when (state) {
    PlacementCtaState.READY -> null
    PlacementCtaState.CHECKING -> R.string.ar_placement_cta_checking
    PlacementCtaState.AR_UNSUPPORTED -> R.string.ar_placement_cta_unsupported
    PlacementCtaState.NO_MODEL -> R.string.ar_placement_cta_no_model
}

object PlacementChooserTestTags {
    const val TOP_BAR_EDGE = "placement-chooser-top-bar-edge"
    const val CTA_BAR_EDGE = "placement-chooser-cta-bar-edge"
    const val CATALOGUE = "placement-chooser-catalogue"
    const val SURFACE_MODES = "placement-chooser-surface-modes"
    const val MODEL_TITLE = "placement-chooser-model-title"
}
