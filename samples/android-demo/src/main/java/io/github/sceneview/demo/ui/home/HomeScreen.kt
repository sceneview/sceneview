@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.telemetry.SearchTerm
import io.github.sceneview.demo.teamcard.HomeTeamCard
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ContainerRole
import io.github.sceneview.demo.ui.DemoContainerTransform
import io.github.sceneview.demo.ui.SamplesArStatus
import io.github.sceneview.demo.ui.demoContainerTransform
import kotlinx.coroutines.delay

/** Test tags for the home screen. */
object HomeTestTags {
    const val GRID = "home-grid"
    const val SEARCH_FIELD = "home-search-field"
    const val HERO = "home-hero"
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

    const val FILTERS = "samples-filters"
    const val COUNT = "samples-count"
    const val LABS = "samples-labs"
    const val ONLINE = "samples-online"
    fun filter(filter: SamplesFilter): String = "samples-filter-${filter.name}"

    /** Test tag of one demo's row in the home list. */
    fun row(demoId: String): String = "home-row-$demoId"


}

/** Unified Samples catalogue; its title, search and filters stay visible while scrolling. */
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
    showTeamCard: Boolean = false,
    onTeamCardMail: () -> Unit = {},
    onTeamCardDismiss: () -> Unit = {},
    onSearchSettled: (query: String, resultCount: Int) -> Unit = { _, _ -> },
    filter: SamplesFilter = SamplesFilter.All,
    onFilterChange: (SamplesFilter) -> Unit = {},
    arHint: @Composable () -> Unit = { SamplesArStatus() },
) {
    val home = SceneViewTokens.Home
    val gridState = rememberLazyGridState()
    val isScrolling by remember(gridState) { derivedStateOf { gridState.isScrollInProgress } }
    val lifecycleResumed = rememberLifecycleResumed()
    val motionEnabled = LocalMotionEnabled.current
    val isInspectionMode = LocalInspectionMode.current
    val visibleKeys by remember(gridState) {
        derivedStateOf { gridState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key } }
    }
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
    val visible = samplesResults(demos, searchEntries, query, filter)
    val sections = remember(visible) { samplesSections(visible) }
    val searching = query.isNotBlank()
    val galleryEntry = HomeSearchEntry(
        id = "online-gallery",
        title = stringResource(R.string.home_browse_title),
        subtitle = stringResource(R.string.home_browse_subtitle),
        category = "online models",
        categoryLabel = "",
        tags = setOf("online", "models", "sketchfab", "meshy", "cloud"),
        order = 0,
    )
    val showGallery = filter == SamplesFilter.All &&
        filterDemos(listOf(galleryEntry), query).isNotEmpty()
    val resultCount = visible.size + if (showGallery) 1 else 0
    val currentOnSearchSettled by rememberUpdatedState(onSearchSettled)
    val currentResultCount by rememberUpdatedState(resultCount)
    LaunchedEffect(query, filter) {
        if (query.isBlank()) return@LaunchedEffect
        delay(SearchTerm.SETTLE_MS)
        currentOnSearchSettled(query, currentResultCount)
    }
    var appliedQuery by rememberSaveable { mutableStateOf(query) }
    var appliedFilter by rememberSaveable { mutableStateOf(filter) }
    LaunchedEffect(query, filter) {
        if (query != appliedQuery || filter != appliedFilter) {
            gridState.scrollToItem(0)
            appliedQuery = query
            appliedFilter = filter
        }
    }
    val openDemo: (String) -> Unit = { id ->
        if (searching) currentOnSearchSettled(query, resultCount)
        DemoContainerTransform.armedId = id.takeUnless { it == "cosmos" }
        onDemoClick(id)
    }
    val focusManager = LocalFocusManager.current
    // Let the field, buttons and cards handle their own taps. The empty space
    // below the last grid item belongs to the catalogue too.
    Column(modifier.fillMaxSize().pointerInput(focusManager) {
        detectTapGestures { focusManager.clearFocus() }
    }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = home.contentPadding, vertical = SceneViewTokens.Space.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Text(
                stringResource(R.string.samples_tab_title),
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                when {
                    !searching -> pluralStringResource(R.plurals.samples_demo_count, visible.size, visible.size)
                    resultCount == 0 -> stringResource(R.string.samples_no_results)
                    else -> pluralStringResource(R.plurals.samples_result_count, resultCount, resultCount)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(HomeTestTags.COUNT),
            )
            SamplesMenu(onMenuSupportClick)
        }
        SearchRow(query, onQueryChange, visible.size)
        LazyRow(
            modifier = Modifier.testTag(HomeTestTags.FILTERS),
            contentPadding = PaddingValues(horizontal = home.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(home.chipGap),
        ) {
            rowItems(SamplesFilter.entries, key = { it.name }) { choice ->
                FilterChip(
                    selected = filter == choice,
                    onClick = { onFilterChange(choice) },
                    label = {
                        Text(when (choice) {
                            SamplesFilter.All -> pluralStringResource(R.plurals.samples_filter_all, demos.size, demos.size)
                            SamplesFilter.ThreeD -> stringResource(R.string.samples_filter_3d)
                            SamplesFilter.Ar -> stringResource(R.string.samples_filter_ar)
                        })
                    },
                    modifier = Modifier.testTag(HomeTestTags.filter(choice)),
                )
            }
        }
        if (filter == SamplesFilter.Ar) {
            Box(Modifier.padding(horizontal = home.contentPadding, vertical = SceneViewTokens.Space.sm)) {
                arHint()
            }
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(homeListColumns(LocalConfiguration.current.screenWidthDp)),
            contentPadding = PaddingValues(
                start = home.contentPadding, end = home.contentPadding,
                bottom = home.gridBottomInset,
            ),
            verticalArrangement = Arrangement.spacedBy(home.rowGap),
            horizontalArrangement = Arrangement.spacedBy(home.rowGap),
            modifier = Modifier.weight(1f).testTag(HomeTestTags.GRID),
        ) {
            if (sections.featured.isNotEmpty()) {
                item(key = "section-featured", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(stringResource(R.string.home_section_featured), HomeTestTags.FEATURED_SECTION)
                }
                sections.featured.forEach { demo ->
                    val spotlight = !searching && demo.id == AR_SPOTLIGHT_DEMO_ID
                    val itemKey = "demo-${demo.id}"
                    item(
                        key = itemKey,
                        span = if (spotlight) ({ GridItemSpan(maxLineSpan) }) else null,
                    ) {
                        DemoListRow(
                            demo,
                            onClick = { openDemo(demo.id) },
                            style = if (spotlight) HomeRowStyle.Banner else HomeRowStyle.Fused,
                            motionActive = shouldAnimateDemoCard(
                                demoId = demo.id,
                                motionEnabled = motionEnabled,
                                isVisible = itemKey in visibleKeys,
                                isScrolling = isScrolling,
                                isLifecycleResumed = lifecycleResumed,
                                isInspectionMode = isInspectionMode,
                            ),
                            modifier = Modifier.demoContainerTransform(demo.id, ContainerRole.Card),
                        )
                    }
                }
            }
            if (showGallery) {
                item(key = "browse-online", span = { GridItemSpan(maxLineSpan) }) {
                    BrowseOnlineRow(onClick = onBrowseOnlineClick, modifier = Modifier.testTag(HomeTestTags.ONLINE))
                }
            }
            if (resultCount == 0) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    EmptySearchState(query = query, onClear = { onQueryChange("") })
                }
            }
            sections.categories.forEach { (category, rows) ->
                item(key = "section-$category", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(stringResource(categoryDisplayNameRes(category)), HomeTestTags.sectionHeader(category))
                }
                rows.forEach { demo ->
                    val itemKey = "demo-${demo.id}"
                    item(key = itemKey) {
                        DemoListRow(
                            demo,
                            onClick = { openDemo(demo.id) },
                            style = HomeRowStyle.Fused,
                            motionActive = shouldAnimateDemoCard(
                                demoId = demo.id,
                                motionEnabled = motionEnabled,
                                isVisible = itemKey in visibleKeys,
                                isScrolling = isScrolling,
                                isLifecycleResumed = lifecycleResumed,
                                isInspectionMode = isInspectionMode,
                            ),
                            modifier = Modifier.demoContainerTransform(demo.id, ContainerRole.Card),
                        )
                    }
                }
            }
            if (!searching && showTeamCard) {
                item(key = "team-card", span = { GridItemSpan(maxLineSpan) }) {
                    HomeTeamCard(onMail = onTeamCardMail, onDismiss = onTeamCardDismiss,
                        modifier = Modifier.testTag(HomeTestTags.TEAM_CARD))
                }
            }
            if (!searching) {
                item(key = "support", span = { GridItemSpan(maxLineSpan) }) {
                    HomeSupportEntry(onClick = onSupportClick, modifier = Modifier.testTag(HomeTestTags.SUPPORT_ENTRY))
                }
            }
            if (sections.labs.isNotEmpty()) {
                item(key = "labs", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(stringResource(R.string.samples_labs), HomeTestTags.LABS)
                }
                sections.labs.forEach { demo ->
                    val itemKey = "demo-${demo.id}"
                    item(key = itemKey) {
                        DemoListRow(
                            demo,
                            onClick = { openDemo(demo.id) },
                            style = HomeRowStyle.Fused,
                            motionActive = shouldAnimateDemoCard(
                                demoId = demo.id,
                                motionEnabled = motionEnabled,
                                isVisible = itemKey in visibleKeys,
                                isScrolling = isScrolling,
                                isLifecycleResumed = lifecycleResumed,
                                isInspectionMode = isInspectionMode,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, testTag: String) {
    val home = SceneViewTokens.Home
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(
            top = (home.sectionHeaderTopGap - home.rowGap).coerceAtLeast(0.dp),
            bottom = (home.sectionHeaderBottomGap - home.rowGap).coerceAtLeast(0.dp),
        ).testTag(testTag).semantics { heading() },
    )
}

@Composable
private fun SamplesMenu(onSupportClick: () -> Unit) {
    Box {
        var expanded by rememberSaveable { mutableStateOf(false) }
        IconButton(onClick = { expanded = true }, modifier = Modifier.testTag(HomeTestTags.MENU)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.home_more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.support_entry_title)) },
                leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, contentDescription = null) },
                onClick = { expanded = false; onSupportClick() },
                modifier = Modifier.testTag(HomeTestTags.MENU_SUPPORT),
            )
        }
    }
}

/** Always visible; opening Samples never focuses the keyboard automatically. */
@Composable
private fun SearchRow(query: String, onQueryChange: (String) -> Unit, count: Int) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = SceneViewTokens.Home.contentPadding)
            .testTag(HomeTestTags.SEARCH_FIELD)
            // Search queries do not need autofill, including the floating toolbar action.
            .semantics { contentDataType = ContentDataType.None }
            .filterTextContextMenuComponents { it.key !== TextContextMenuKeys.AutofillKey },
        placeholder = {
            Text(pluralStringResource(R.plurals.samples_search_placeholder, count, count),
                style = MaterialTheme.typography.bodyMedium)
        },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Cancel, contentDescription = stringResource(R.string.home_clear))
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
    )
}

@Composable
private fun EmptySearchState(query: String, onClear: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = SceneViewTokens.Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.home_empty_query, query), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onClear) { Text(stringResource(R.string.home_clear)) }
    }
}

const val HERO_DEMO_ID = "model-viewer"
internal const val AR_SPOTLIGHT_DEMO_ID = "ar-face"
internal val FEATURED_IDS = listOf(AR_SPOTLIGHT_DEMO_ID, "ar-rerun", "cosmos", "ar-placement", "model-viewer", "product-page")
internal val LEGACY_FEATURED_DEMO_IDS = listOf(HERO_DEMO_ID, "cosmos", "splat-preview", "rolling-balls")
