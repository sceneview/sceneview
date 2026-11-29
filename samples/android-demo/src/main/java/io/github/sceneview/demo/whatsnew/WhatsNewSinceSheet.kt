@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package io.github.sceneview.demo.whatsnew

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.motionFade
import io.github.sceneview.demo.theme.motionSpring
import io.github.sceneview.demo.ui.ShowMoreToggle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.demo.rememberListedDemos
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.SceneViewDemoTheme

/**
 * The "What's new since you last tested" sheet.
 *
 * **Scrolling list, not a page.** The content is cumulative — skipping three
 * releases shows all three — so its length is unbounded by design. It is a
 * [LazyColumn] with a sticky version header per section, which keeps "which
 * release am I reading" answered while scrolling through a long backlog, and a
 * bottom action bar that stays pinned so the acknowledge button is reachable
 * without scrolling to the end.
 *
 * **Dismissing is not acknowledging.** [onDismiss] leaves the marker alone;
 * only [onMarkSeen] writes it. That asymmetry is the whole feature: this list
 * is a test plan, and losing it to a stray swipe would make it untrustworthy.
 *
 * All colours come from `MaterialTheme.colorScheme`, so both schemes follow the
 * theme (DESIGN.md: never hardcode a colour).
 */
@Composable
fun WhatsNewSinceSheet(
    sections: List<WhatsNewSection>,
    seenVersion: String?,
    onDemoClick: (String) -> Unit,
    onMarkSeen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val entryCount = remember(sections) { sections.sumOf { it.entries.size } }
    val demoTitles = rememberNewsDemos()

    DemoModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.statusBarsPadding(),
        sheetState = sheetState,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.whats_new_since_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (seenVersion != null) {
                        pluralStringResource(
                            R.plurals.whats_new_since_subtitle,
                            entryCount,
                            entryCount,
                            seenVersion,
                        )
                    } else {
                        stringResource(R.string.whats_new_since_subtitle_unknown)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // #3716: the sheet container now reaches the true bottom edge, so the list's
            // own bottom inset must fold in the navigation bar rather than a fixed 16.dp.
            val navigationBars = WindowInsets.navigationBars.asPaddingValues()
            var expandedGroups by rememberSaveable { mutableStateOf(listOf<String>()) }
            LazyColumn(
                // `fill = false` so a one-entry list keeps the sheet short
                // instead of stretching it to full height.
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = navigationBars.calculateBottomPadding() + 16.dp),
            ) {
                if (sections.isEmpty()) item { WhatsNewEmptyState() }
                sections.forEach { section ->
                    stickyHeader(key = "header-${section.version ?: "unreleased"}") {
                        SectionHeader(section)
                    }
                    val sectionKey = section.version ?: "unreleased"
                    section.entries.groupBy { it.category }.forEach { (category, entries) ->
                        item(key = "cat-$sectionKey-$category") {
                            CategoryLabel(category)
                        }
                        // Key on position as well as id. Ids are deduplicated
                        // upstream, but a list key that CAN collide is a crash,
                        // and a rendering path must not be the thing that
                        // enforces an invariant it does not own.
                        // Folded past a few entries: a "since 4.30" list can carry thirty
                        // fixes, and the button at the bottom of the sheet should not
                        // be thirty rows away. Unfolded rows arrive through the lazy
                        // list's own item animation, the rows below sliding down to
                        // make room on `motion-spring`.
                        val foldKey = "$sectionKey-$category"
                        val unfolded = foldKey in expandedGroups
                        val shown = if (unfolded) entries else entries.take(SINCE_COLLAPSED_ENTRIES)
                        itemsIndexed(
                            shown,
                            key = { index, entry -> "entry-$sectionKey-$category-$index-${entry.id}" },
                        ) { _, entry ->
                            EntryRow(
                                entry = entry,
                                category = category,
                                onDemoClick = onDemoClick,
                                demoTitles = demoTitles,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = motionFade(),
                                    placementSpec = motionSpring(),
                                    fadeOutSpec = motionFade(),
                                ),
                            )
                        }
                        if (entries.size > SINCE_COLLAPSED_ENTRIES) {
                            item(key = "more-$foldKey") {
                                ShowMoreToggle(
                                    expanded = unfolded,
                                    hiddenCount = entries.size - SINCE_COLLAPSED_ENTRIES,
                                    onToggle = {
                                        expandedGroups = if (unfolded) {
                                            expandedGroups - foldKey
                                        } else {
                                            expandedGroups + foldKey
                                        }
                                    },
                                    modifier = Modifier
                                        .padding(start = SceneViewTokens.Space.sm)
                                        .animateItem(placementSpec = motionSpring()),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(modifier = Modifier.padding(20.dp)) {
                Surface(
                    onClick = onMarkSeen,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = androidx.compose.ui.graphics.Color(0xFF245CFF),
                    contentColor = androidx.compose.ui.graphics.Color.White,
                ) {
                    Text(
                        text = stringResource(R.string.whats_new_since_mark_seen),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(18.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.whats_new_since_mark_seen_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                )
            }
        }
    }
}

/** Entries a category shows before its "Show more". */
private const val SINCE_COLLAPSED_ENTRIES = 3

/** Sticky per-version heading. Opaque — it scrolls over list content. */
@Composable
private fun SectionHeader(section: WhatsNewSection) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = section.version
                    ?.let { stringResource(R.string.whats_new_release_version, it) }
                    ?: stringResource(R.string.whats_new_since_unreleased),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            section.date?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CategoryLabel(category: WhatsNewCategory) {
    Text(
        text = stringResource(categoryLabel(category)),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = categoryAccentColor(category),
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun EntryRow(
    entry: WhatsNewEntry,
    category: WhatsNewCategory,
    onDemoClick: (String) -> Unit,
    demoTitles: List<Pair<DemoEntry, String>> = emptyList(),
    modifier: Modifier = Modifier,
) {
    WhatsNewFeatureCard(
        headline = entry.text, category = category, demoTitles = demoTitles,
        onDemoClick = onDemoClick,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun categoryAccentColor(category: WhatsNewCategory) = when (category) {
    WhatsNewCategory.Added -> MaterialTheme.colorScheme.primary
    WhatsNewCategory.Fixed -> androidx.compose.ui.graphics.Color(0xFF638AFF)
    WhatsNewCategory.Changed -> androidx.compose.ui.graphics.Color(0xFF638AFF)
    WhatsNewCategory.Performance -> androidx.compose.ui.graphics.Color(0xFF638AFF)
    WhatsNewCategory.Removed -> MaterialTheme.colorScheme.error
}

private fun categoryLabel(category: WhatsNewCategory) = when (category) {
    WhatsNewCategory.Added -> R.string.whats_new_category_added
    WhatsNewCategory.Fixed -> R.string.whats_new_category_fixed
    WhatsNewCategory.Changed -> R.string.whats_new_category_changed
    WhatsNewCategory.Performance -> R.string.whats_new_category_performance
    WhatsNewCategory.Removed -> R.string.whats_new_category_removed
}

// ── Previews ─────────────────────────────────────────────────────────────

private val previewSections = listOf(
    WhatsNewSection(
        version = null,
        date = null,
        title = null,
        entries = listOf(
            WhatsNewEntry("a", WhatsNewCategory.Fixed, "Point & Ask describes whatever you tap", 3187),
            WhatsNewEntry("b", WhatsNewCategory.Added, "`SplatNode` lands on Android", null),
        ),
    ),
    WhatsNewSection(
        version = "4.31.0",
        date = "2026-08-17",
        title = "The demo apps stop overlapping themselves",
        entries = listOf(
            WhatsNewEntry("c", WhatsNewCategory.Fixed, "A resized node picks at the size it renders at", 3194),
        ),
    ),
)

@Preview(showBackground = true, name = "WhatsNewSince - Light")
@Composable
private fun WhatsNewSincePreview() {
    SceneViewDemoTheme(dynamicColor = false) {
        Surface {
            Column {
                SectionHeader(previewSections[0])
                CategoryLabel(WhatsNewCategory.Fixed)
                EntryRow(previewSections[0].entries[0], WhatsNewCategory.Fixed, {})
                CategoryLabel(WhatsNewCategory.Added)
                EntryRow(previewSections[0].entries[1], WhatsNewCategory.Added, {})
                SectionHeader(previewSections[1])
            }
        }
    }
}

@Preview(
    showBackground = true,
    name = "WhatsNewSince - Dark",
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WhatsNewSinceDarkPreview() {
    SceneViewDemoTheme(dynamicColor = false) {
        Surface {
            Column {
                SectionHeader(previewSections[0])
                CategoryLabel(WhatsNewCategory.Fixed)
                EntryRow(previewSections[0].entries[0], WhatsNewCategory.Fixed, {})
                SectionHeader(previewSections[1])
            }
        }
    }
}
