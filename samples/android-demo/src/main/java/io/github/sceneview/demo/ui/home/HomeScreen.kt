@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.RequestLightStatusBarIcons
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.telemetry.SearchTerm
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.motionFade
import io.github.sceneview.demo.teamcard.HomeTeamCard
import io.github.sceneview.demo.ui.ContainerRole
import io.github.sceneview.demo.ui.DemoContainerTransform
import io.github.sceneview.demo.ui.demoContainerTransform
import io.github.sceneview.demo.ui.cascadeIn
import io.github.sceneview.demo.ui.pressScale
import io.github.sceneview.demo.ui.rememberCascade
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Test tags for the home screen. */
object HomeTestTags {
    const val GRID = "home-grid"
    const val SEARCH_FIELD = "home-search-field"
    const val HERO = "home-hero"
    const val SEARCH_CLOSE = "home-search-close"
    const val SUPPORT_ENTRY = "home-support-entry"
    const val TEAM_CARD = "home-team-card"
    const val MENU = "home-menu"
    const val MENU_SUPPORT = "home-menu-support"

    /** Test tag of the full-span header drawn above [category]'s first card (#2239). */
    fun sectionHeader(category: String): String =
        "home-section-" + category.lowercase().replace(Regex("[^a-z0-9]+"), "-")

    /** Retained to assert that the former home entry is absent. */
    const val WHATS_NEW_ROW = "home-whats-new-row"

    /** Test tag of the catalogue's first section. */
    const val FEATURED_SECTION = "home-section-featured"

    /** Test tag of the section chip that scrolls to [category]. */
    fun sectionChip(category: String): String = "home-chip-" + category.lowercase().replace(Regex("[^a-z0-9]+"), "-")

    /** Test tag of one demo's row in the home list. */
    fun row(demoId: String): String = "home-row-$demoId"

    /** Test tag of one demo's Featured shortcut, separate from its catalogue row. */
    fun featured(demoId: String): String = "home-featured-$demoId"
}

/**
 * Samples: Featured, online models, section chips, every demo, then Support and the team card.
 * Search spans both 3D and AR. The grid and its pinned header keep their saved scroll/search
 * state when a demo or the online gallery opens. The home scene lives in [HomeScene].
 */
@Composable
fun HomeScreen(
    demos: List<DemoEntry>,
    query: String,
    onQueryChange: (String) -> Unit,
    onDemoClick: (String) -> Unit,
    onBrowseOnlineClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSupportClick: () -> Unit = {},
    onMenuSupportClick: () -> Unit = {},
    /**
     * Whether the "Your team ships SceneView?" card shows under the hero. Owned by
     * [io.github.sceneview.demo.teamcard.TeamCard], which shows it once ever; defaulted off so
     * previews and snapshots render the Home they pinned.
     */
    showTeamCard: Boolean = false,
    onTeamCardMail: () -> Unit = {},
    onTeamCardDismiss: () -> Unit = {},
    /**
     * A non-blank [query] the user settled on, with how many samples it shows — fired once the
     * field has been still for [SearchTerm.SETTLE_MS], or straight away when a sample is tapped
     * before that. Feeds the `search` event; defaulted so previews and snapshots ignore it.
     */
    onSearchSettled: (query: String, resultCount: Int) -> Unit = { _, _ -> },
    /**
     * The ids this tab lists when nothing is searched: the 3D tab hands its own demos and
     * leaves the AR ones to the AR tab, so no demo is filed in two tabs (QA 29/11: "Showcase,
     * AR View, ça a pas de sens"). A search still covers every demo in [demos]: the field is
     * the one place to find anything. `null` lists them all, as previews and snapshots do.
     */
    catalogueIds: Set<String>? = null,
    onBack: (() -> Unit)? = null,
) {
    val home = SceneViewTokens.Home
    val gridState = rememberLazyGridState()

    // Resolve every demo's strings once per composition so the filter below
    // stays a pure function (see HomeFilter.kt / HomeFilterTest).
    val searchEntries = demos.map { demo ->
        HomeSearchEntry(
            id = demo.id,
            title = stringResource(demo.titleRes),
            subtitle = stringResource(demo.subtitleRes),
            category = demo.category,
            categoryLabel = stringResource(categoryDisplayNameRes(demo.category)),
            tags = demo.tags,
            order = demo.order,
        )
    }
    val byId = remember(demos) { demos.associateBy { it.id } }
    val searching = query.isNotBlank()
    val visible = remember(searchEntries, query, catalogueIds) {
        filterDemos(searchEntries, query).mapNotNull { byId[it.id] }
            .filter { searching || catalogueIds == null || it.id in catalogueIds }
    }
    val currentOnSearchSettled by rememberUpdatedState(onSearchSettled)
    val currentVisibleCount by rememberUpdatedState(visible.size)
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        delay(SearchTerm.SETTLE_MS)
        currentOnSearchSettled(query, currentVisibleCount)
    }
    // A sample tapped from a search counts that search even if the field never sat still.
    val openDemo: (String) -> Unit = { id ->
        if (searching) currentOnSearchSettled(query, visible.size)
        onDemoClick(id)
    }
    // A catalogue card grows into its demo (container transform, `motion-container`): the
    // tap arms the morph for that one id before navigating, and the card carries the
    // shared bounds the demo screen is matched against.
    val openDemoFromCard: (String) -> Unit = { id ->
        // Cosmos renders on a separate surface; use the sequential navigation fade.
        DemoContainerTransform.armedId = id.takeUnless { it == "cosmos" }
        openDemo(id)
    }
    // Keep every category row; vary Featured so its shortcuts do not repeat the first card.
    val firstCatalogueId = visible.firstOrNull()?.id
    val top = remember(byId, catalogueIds, firstCatalogueId) {
        homeTopSections(
            featured = FEATURED_IDS.filter { it in byId && (catalogueIds == null || it in catalogueIds) },
            firstCatalogueId = firstCatalogueId,
        )
    }
    val featuredShelf = remember(top, byId) { top.featured.mapNotNull { byId[it] } }
    val rows = top.catalogue(visible.map { it.id }).mapNotNull { byId[it] }
    // A header earns its row only when it separates something: a search whose results
    // all sit in one category does not get a lone header above them.
    val showSections = remember(rows) { rows.map { it.category }.distinct().size > 1 }
    val scrolled by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 }
    }

    // The catalogue's one-shot entrance, played on arrival and never again under a thumb.
    val cascade = rememberCascade()
    var cascadeIndex = 0

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val columns = homeListColumns(LocalConfiguration.current.screenWidthDp)

    // Where each section chip scrolls to. The grid items above the catalogue are counted
    // here, in the order the grid below declares them — a full-span item added above the
    // chips must be counted here too, or every chip lands one item off.
    val chipsShown = !searching && rows.map { it.category }.distinct().size > 1
    val headItemCount = 1 + // header spacer
        (if (!searching && featuredShelf.isNotEmpty()) 1 + featuredShelf.size else 0) +
        (if (searching) 0 else 1) + // browse online
        (if (chipsShown) 1 else 0)
    val sectionStarts = remember(rows, headItemCount, showSections) {
        homeSectionStarts(headItemCount, rows.map { it.category }, showSections)
    }
    val scope = rememberCoroutineScope()
    // The pinned header covers the grid's top band: a section lands just under it.
    val headerHeightPx = with(LocalDensity.current) { home.headerHeight.roundToPx() }

    // The header's glass: the page under it, recorded once per frame and drawn again,
    // blurred, behind the header (API 31+, where `RenderEffect` exists).
    val backdrop = rememberGraphicsLayer()
    val glass = HEADER_GLASS_SUPPORTED

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The pinned header owns this band from the very first scroll pixel,
                // including while its glass is still fading in.
                .drawWithContent {
                    clipRect(top = home.headerHeight.toPx()) { this@drawWithContent.drawContent() }
                }
                .then(
                    if (glass) {
                        Modifier.drawWithContent {
                            backdrop.record { this@drawWithContent.drawContent() }
                            drawLayer(backdrop)
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(
                    start = home.contentPadding,
                    end = home.contentPadding,
                    bottom = home.gridBottomInset,
                ),
                // Rows of one group sit `home-row-gap` apart, so a group reads as one grey
                // block; every full-span item below carries its own spacing minus this gap.
                verticalArrangement = Arrangement.spacedBy(home.rowGap),
                horizontalArrangement = Arrangement.spacedBy(home.rowGap),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(HomeTestTags.GRID),
            ) {
                // The pinned header overlay covers this band; the spacer keeps the
                // first section from starting underneath it.
                item(key = "header-spacer", span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(Modifier.height(home.headerHeight + home.heroTopGap - home.rowGap))
                }
                // Featured opens the catalogue immediately below its header.
                if (!searching && featuredShelf.isNotEmpty()) {
                    item(key = "section-featured", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(
                            title = stringResource(R.string.home_section_featured),
                            testTag = HomeTestTags.FEATURED_SECTION,
                            modifier = Modifier
                                .animateItem()
                                .cascadeIn(cascade.delayFor(cascadeIndex++)),
                        )
                    }
                    featuredShelf.forEach { demo ->
                        val rowDelay = cascade.delayFor(cascadeIndex++)
                        item(key = "featured-${demo.id}") {
                            DemoListRow(
                                demo = demo,
                                onClick = { openDemoFromCard(demo.id) },
                                style = HomeRowStyle.Banner,
                                testTag = HomeTestTags.featured(demo.id),
                                modifier = Modifier
                                    .animateItem()
                                    .cascadeIn(rowDelay)
                                    .demoContainerTransform(demo.id, ContainerRole.Card),
                            )
                        }
                    }
                }
                if (!searching) {
                    item(key = "browse-online", span = { GridItemSpan(maxLineSpan) }) {
                        BrowseOnlineRow(
                            onClick = onBrowseOnlineClick,
                            modifier = Modifier
                                .animateItem()
                                .cascadeIn(cascade.delayFor(cascadeIndex++))
                                .padding(top = home.groupGap - home.rowGap),
                        )
                    }
                }
                // The section chips: a table of contents, not a filter. A tap scrolls the
                // catalogue so that section's header sits under the pinned header; the
                // whole catalogue stays listed. Gone while searching — results are short,
                // and the query already narrows them.
                if (chipsShown) {
                    item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                        SectionChipRow(
                            categories = sectionStarts.keys.toList(),
                            onSelect = { category ->
                                val index = sectionStarts[category] ?: return@SectionChipRow
                                scope.launch {
                                    gridState.animateScrollToItem(index, scrollOffset = -headerHeightPx)
                                }
                            },
                            modifier = Modifier.padding(
                                top = home.chipRowTopGap - home.rowGap,
                                bottom = home.gridTopGap - home.rowGap,
                            ),
                        )
                    }
                }
                if (visible.isEmpty() && searching) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        EmptySearchState(query = query, onClear = { onQueryChange("") })
                    }
                }
                // Sections. `rows` is already in editorial order, and the registry
                // keeps a category's demos contiguous within it (asserted by
                // DemoRegistryIntegrityTest), so a section boundary is simply "the
                // category changed" — no grouping pass, no re-sort, and the cards keep
                // the exact order the collator emitted.
                var previousCategory: String? = null
                rows.forEach { demo ->
                    if (showSections && demo.category != previousCategory) {
                        // The first header sits right under the chip row, which already
                        // carries its own gap.
                        val first = previousCategory == null
                        item(
                            key = "section-${demo.category}",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            SectionHeader(
                                title = stringResource(categoryDisplayNameRes(demo.category)),
                                testTag = HomeTestTags.sectionHeader(demo.category),
                                topGap = if (first) SceneViewTokens.Space.sm else home.sectionHeaderTopGap,
                                modifier = Modifier
                                    .animateItem()
                                    .cascadeIn(cascade.delayFor(cascadeIndex++)),
                            )
                        }
                    }
                    previousCategory = demo.category
                    val cardDelay = cascade.delayFor(cascadeIndex++)
                    item(key = "demo-${demo.id}") {
                        DemoListRow(
                            demo = demo,
                            onClick = { openDemoFromCard(demo.id) },
                            style = HomeRowStyle.Fused,
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = tween(SceneViewTokens.Duration.fadeMillis),
                                    placementSpec = spring(
                                        dampingRatio = SceneViewTokens.Spring.dampingRatio,
                                        stiffness = SceneViewTokens.Spring.stiffness,
                                    ),
                                )
                                .cascadeIn(cardDelay)
                                .demoContainerTransform(demo.id, ContainerRole.Card),
                        )
                    }
                }
                // "Your team ships SceneView?", once ever (teamcard/TeamCardPolicy.kt). An ask,
                // so it waits after the last demo like Support: nothing stands between the hero
                // and Featured (regard-neuf n° 5, 04/12).
                if (!searching && showTeamCard) {
                    item(key = TEAM_CARD_ITEM_KEY, span = { GridItemSpan(maxLineSpan) }) {
                        HomeTeamCard(
                            onMail = onTeamCardMail,
                            onDismiss = onTeamCardDismiss,
                            modifier = Modifier
                                .testTag(HomeTestTags.TEAM_CARD)
                                .animateItem()
                                .padding(top = home.groupGap - home.rowGap),
                        )
                    }
                }
                if (!searching) {
                    item(key = "support", span = { GridItemSpan(maxLineSpan) }) {
                        HomeSupportEntry(
                            onClick = onSupportClick,
                            modifier = Modifier
                                .testTag(HomeTestTags.SUPPORT_ENTRY)
                                .padding(top = home.groupGap - home.rowGap),
                        )
                    }
                }
            }
        }

        if (glass) {
            HeaderGlass(
                backdrop = backdrop,
                visible = scrolled,
                height = statusBarTop + home.headerHeight + home.cardOutlineWidth,
                topInset = statusBarTop,
            )
        }

        HomeHeader(
            glass = glass,
            scrolled = scrolled,
            overStage = false,
            query = query,
            onQueryChange = onQueryChange,
            onMenuSupportClick = onMenuSupportClick,
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/**
 * A full-span catalogue section header (#2239).
 *
 * The catalogue shipped as one flat run of cards, which is what made 53 demos
 * unnavigable: nothing told a scrolling thumb where one subject ended and the
 * next began, so "features that belong together" read as scattered even when
 * they were adjacent. This is the landmark — the section's display name, at
 * title weight, spanning the grid.
 *
 * Type and spacing come from [SceneViewTokens.Home]; nothing here hardcodes a
 * colour (see DESIGN.md).
 */
@Composable
private fun SectionHeader(
    title: String,
    testTag: String,
    modifier: Modifier = Modifier,
    topGap: Dp = SceneViewTokens.Home.sectionHeaderTopGap,
) {
    val home = SceneViewTokens.Home
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                // The first header's gap (`space-sm`) is under a row gap: never negative.
                top = (topGap - home.rowGap).coerceAtLeast(0.dp),
                bottom = (home.sectionHeaderBottomGap - home.rowGap).coerceAtLeast(0.dp),
            )
            .testTag(testTag),
    )
}

private const val TEAM_CARD_ITEM_KEY = "team-card"

const val HERO_DEMO_ID = "model-viewer"

/**
 * The common Featured list, identical on Android and iOS (samples audit § 5): the five cards
 * present and current on both platforms, in rank order.
 *
 * 3D Scan leads it: a room scanned on the phone and rebuilt in 3D is the most striking thing
 * the SDK does, and the first banner is the one card under the hero seen on first open. Its
 * landing plays the bundled example scan without a camera, so the card works for everyone.
 */
internal val FEATURED_IDS = listOf("ar-rerun", "cosmos", "ar-placement", "model-viewer", "materials")

/** Former carousel pages. Retained as a reachability contract, never rendered as a pager. */
internal val LEGACY_FEATURED_DEMO_IDS = listOf(HERO_DEMO_ID, "cosmos", "splat-preview", "rolling-balls")

@Composable
private fun HomeHeader(
    /** A blurred copy of the page is drawn under the header: its fill is `header-glass`. */
    glass: Boolean,
    scrolled: Boolean,
    /** The stage's sky is behind the row: white type, light status-bar icons. */
    overStage: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onMenuSupportClick: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val home = SceneViewTokens.Home
    var searchOpen by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val motionEnabled = LocalMotionEnabled.current
    val headerSwapSpec = remember(motionEnabled) {
        if (motionEnabled) tween<Float>(SceneViewTokens.Duration.shortMillis) else snap()
    }
    val keyboard = LocalSoftwareKeyboardController.current
    // Status-bar icons follow the row's type: light over the sky, the theme's own
    // otherwise — requested, not written, so leaving the screen or scrolling the sky
    // away cannot race a demo's own request (#3984).
    RequestLightStatusBarIcons(active = overStage)
    val overlay by animateColorAsState(
        targetValue = if (scrolled) {
            val alpha = if (glass) headerGlassAlpha() else SceneViewTokens.HomeColor.headerOverlayAlpha
            MaterialTheme.colorScheme.surface.copy(alpha = alpha)
        } else {
            Color.Transparent
        },
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "headerOverlay",
    )
    // The stage runs up under the status bar (see `HomeHeroStage`), so once the page has
    // scrolled the overlay has to cover that strip too: painted only behind the row, it left
    // the strip showing the stage — the top of the sun disc peeking above a white bar (#4066).
    val statusBarPx = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    // The wordmark row and the search row are not the same height, so the swap used to
    // step the grid underneath it. `animateContentSize` makes the header carry that
    // difference itself, on the same `motion-fade` the content crossfade uses.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = overlay,
                    topLeft = Offset(0f, -statusBarPx),
                    size = Size(size.width, size.height + statusBarPx),
                )
            }
            .animateContentSize(animationSpec = motionFade()),
    ) {
        AnimatedContent(
            targetState = searchOpen,
            transitionSpec = {
                fadeIn(headerSwapSpec) togetherWith fadeOut(headerSwapSpec)
            },
            label = "headerContent",
        ) { open ->
            if (open) {
                SearchRow(
                    query = query,
                    onQueryChange = onQueryChange,
                    // One tap closes search: query cleared, field collapsed, keyboard
                    // hidden (#3308). Clearing the text alone is the field's own
                    // trailing icon.
                    onClose = {
                        keyboard?.hide()
                        onQueryChange("")
                        searchOpen = false
                    },
                )
            } else {
                TitleRow(
                    overStage = overStage,
                    onSearchClick = { searchOpen = true },
                    onMenuSupportClick = onMenuSupportClick,
                    onBack = onBack,
                )
            }
        }
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(home.cardOutlineWidth)
                .alpha(if (scrolled) 1f else 0f)
                .background(outlineSubtle()),
        )
    }
}

@Composable
private fun TitleRow(
    overStage: Boolean,
    onSearchClick: () -> Unit,
    onMenuSupportClick: () -> Unit,
    onBack: (() -> Unit)?,
) {
    val home = SceneViewTokens.Home
    // Over the stage the row uses the hero's own fixed whites (DESIGN.md: the hero
    // stays dark in both themes); on the page it uses the scheme's roles.
    val titleColor by animateColorAsState(
        targetValue = if (overStage) SceneViewTokens.HomeColor.heroTitle else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "headerTitle",
    )
    val iconTint by animateColorAsState(
        targetValue = if (overStage) {
            SceneViewTokens.HomeColor.heroSubtitle
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "headerIcons",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(home.headerHeight)
            .padding(horizontal = home.contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back_button))
        }
        Image(
            painter = painterResource(R.drawable.ic_sceneview_mark),
            contentDescription = null,
            modifier = Modifier.size(home.markSize),
        )
        Spacer(Modifier.width(home.markGap))
        Text(
            text = stringResource(if (onBack != null) R.string.home_samples else R.string.app_name),
            style = SceneViewTokens.Type.title,
            color = titleColor,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onSearchClick) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = stringResource(R.string.home_search),
                tint = iconTint,
            )
        }
        Box {
            var menuExpanded by remember { mutableStateOf(false) }
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag(HomeTestTags.MENU),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.home_more_options),
                    tint = iconTint,
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.support_entry_title)) },
                    leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onMenuSupportClick()
                    },
                    modifier = Modifier.testTag(HomeTestTags.MENU_SUPPORT),
                )
            }
        }
    }
}

@Composable
private fun SearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val home = SceneViewTokens.Home
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(home.headerHeight)
            .padding(start = home.contentPadding, end = home.contentPadding - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .height(home.searchFieldHeight)
                .focusRequester(focus)
                .testTag(HomeTestTags.SEARCH_FIELD),
            placeholder = {
                Text(
                    stringResource(R.string.home_search_placeholder),
                    style = SceneViewTokens.Type.body,
                )
            },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            Icons.Filled.Cancel,
                            contentDescription = stringResource(R.string.home_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            singleLine = true,
            textStyle = SceneViewTokens.Type.body,
            shape = RoundedCornerShape(SceneViewTokens.Radius.full),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.outline,
                unfocusedBorderColor = outlineSubtle(),
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        IconButton(onClick = onClose, modifier = Modifier.testTag(HomeTestTags.SEARCH_CLOSE)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.home_search_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The section chips' short labels, one per category. Short, because the chip row is one
 * horizontal scroll and the long form is the section header the chip scrolls to.
 * [io.github.sceneview.demo.DemoRegistryIntegrityTest] asserts this map covers every
 * registered category, so a new category can never ship without a chip.
 */
private val CHIP_LABELS: Map<String, Int> = mapOf(
    DemoCategory.VIEW_3D to R.string.category_short_view_3d,
    DemoCategory.CREATE to R.string.category_short_create,
    DemoCategory.PLAY to R.string.category_short_play,
    DemoCategory.PLACE_AR to R.string.category_short_place_ar,
    DemoCategory.UNDERSTAND to R.string.category_short_understand,
    DemoCategory.DEV_TOOLS to R.string.category_short_dev_tools,
)

/** The categories a section chip exists for. */
internal val CHIP_CATEGORY_KEYS: List<String> = CHIP_LABELS.keys.toList()

/**
 * One chip per catalogue section, in the order the sections appear. Nothing is ever
 * selected: a chip is a shortcut to a place in the list, and the list stays whole.
 */
@Composable
private fun SectionChipRow(
    categories: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = categories.mapNotNull { category -> CHIP_LABELS[category]?.let { category to it } }
    val home = SceneViewTokens.Home
    // The row bleeds out of the grid's side inset and carries it as content
    // padding instead, so chips scroll to the screen edge and the last one keeps
    // the same gap on the right as the first one on the left (#3308).
    LazyRow(
        modifier = modifier.bleedHorizontal(home.contentPadding),
        contentPadding = PaddingValues(horizontal = home.contentPadding),
        horizontalArrangement = Arrangement.spacedBy(home.chipGap),
    ) {
        rowItems(chips, key = { it.first }) { (category, labelRes) ->
            SectionChip(
                label = stringResource(labelRes),
                onClick = { onSelect(category) },
                modifier = Modifier.testTag(HomeTestTags.sectionChip(category)),
            )
        }
    }
}

/**
 * Widens the node by [inset] on each side and shifts it so it lines up with
 * the parent's outer edge — an edge-to-edge row inside a padded column.
 */
internal fun Modifier.bleedHorizontal(inset: Dp): Modifier = layout { measurable, constraints ->
    val px = inset.roundToPx()
    val width = constraints.maxWidth + 2 * px
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-px, 0) }
}

@Composable
private fun SectionChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val dark = isSystemInDarkTheme()
    val colors = SceneViewTokens.HomeColor
    val home = SceneViewTokens.Home
    val background = if (dark) colors.chipBackgroundDark else colors.chipBackgroundLight
    val content = if (dark) colors.chipTextDark else colors.chipTextLight
    Surface(
        modifier = modifier
            .height(home.chipRowHeight)
            .pressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = background,
        contentColor = content,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = home.chipPaddingHorizontal),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = SceneViewTokens.Type.body,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EmptySearchState(query: String, onClear: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SceneViewTokens.Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        Text(
            text = stringResource(R.string.home_empty_query, query),
            style = SceneViewTokens.Type.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onClear) {
            Text(stringResource(R.string.home_clear))
        }
    }
}

/**
 * The header's backdrop: the page under the header — list, and the stage while it is
 * still there — drawn again from [backdrop] and blurred `header-glass-blur`, from the top
 * of the display to the header's hairline. The header's own `header-glass` fill sits on it.
 */
@Composable
private fun HeaderGlass(
    backdrop: GraphicsLayer,
    visible: Boolean,
    height: Dp,
    topInset: Dp,
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "headerGlass",
    )
    val density = LocalDensity.current
    val blurPx = with(density) { SceneViewTokens.Home.headerGlassBlur.toPx() }
    val topInsetPx = with(density) { topInset.toPx() }
    // The grid is transparent over the page, so the recorded copy is too: the page goes
    // under it first, or the sharp list would show through the blurred one's thin spots.
    val page = MaterialTheme.colorScheme.surface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .offset(y = -topInset)
            .graphicsLayer {
                this.alpha = alpha
                clip = true
                renderEffect = if (alpha > 0f) BlurEffect(blurPx, blurPx, TileMode.Clamp) else null
            }
            .drawBehind {
                if (alpha > 0f) {
                    drawRect(page)
                    translate(top = topInsetPx) { drawLayer(backdrop) }
                }
            }
            .clearAndSetSemantics { },
    )
}

/** `header-glass` for the current scheme. */
@Composable
private fun headerGlassAlpha(): Float =
    if (isSystemInDarkTheme()) SceneViewTokens.HomeColor.headerGlassAlphaDark
    else SceneViewTokens.HomeColor.headerGlassAlphaLight

/** `RenderEffect` blur exists from API 31; below it the header stays opaque `surface`. */
private val HEADER_GLASS_SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
