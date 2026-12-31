@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.whatsnew

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.ui.ExpandableColumn
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet

/**
 * Modal sheet listing the latest releases' highlights, newest first, plus a
 * tappable "new in this build" row for every demo the registry flags as
 * [io.github.sceneview.demo.DemoStatus.InReview]. Nothing here is hand-maintained: the
 * releases come from the bundled `CHANGELOG.md` (see [loadWhatsNew]).
 */
@Composable
fun WhatsNewSheet(
    releases: List<WhatsNewRelease>,
    inReviewDemos: List<DemoEntry>,
    onDemoClick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val demoTitles = rememberNewsDemos()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    DemoModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.statusBarsPadding(),
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
                // #3716: the container now reaches the true bottom edge, so the
                // content itself must clear the navigation bar in both nav modes.
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.whats_new_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.whats_new_sheet_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (inReviewDemos.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.whats_new_in_review_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                inReviewDemos.forEach { demo ->
                    WhatsNewFeatureCard(
                        headline = stringResource(demo.titleRes) + ": " + stringResource(demo.subtitleRes), category = WhatsNewCategory.Added,
                        demoTitles = listOf(demo to stringResource(demo.titleRes)),
                        onDemoClick = onDemoClick,
                    )
                }
            }

            if (releases.isEmpty() && inReviewDemos.isEmpty()) WhatsNewEmptyState()
            releases.forEach { release ->
                ReleaseSection(release = release, demoTitles = demoTitles, onDemoClick = onDemoClick)
            }
        }
    }
}

@Composable
private fun ReleaseSection(
    release: WhatsNewRelease,
    demoTitles: List<Pair<DemoEntry, String>> = emptyList(),
    onDemoClick: (String) -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.whats_new_release_version, release.version),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            release.date?.let { date ->
                Text(
                    text = date,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        release.title?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        WhatsNewCategory.entries.forEach { category ->
            val group = release.highlights.filter { it.category == category }
            if (group.isNotEmpty()) {
                CategoryGroup(
                    category = category,
                    highlights = group,
                    stateKey = "${release.version}-$category",
                    demoTitles = demoTitles,
                    onDemoClick = onDemoClick,
                )
            }
        }
    }
}

@Composable
private fun CategoryGroup(
    category: WhatsNewCategory,
    highlights: List<WhatsNewHighlight>,
    stateKey: String,
    demoTitles: List<Pair<DemoEntry, String>>,
    onDemoClick: (String) -> Unit,
) {
    val accent = categoryAccent(category)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(categoryLabelRes(category)),
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            modifier = Modifier.padding(top = 4.dp),
        )
        // A release can list a dozen fixes: the first few say what kind of release it
        // was, the rest unfold on demand, so the sheet reads as several releases rather
        // than one long changelog.
        ExpandableColumn(
            items = highlights,
            collapsedCount = WHATS_NEW_COLLAPSED_HIGHLIGHTS,
            stateKey = stateKey,
            spacing = 6.dp,
        ) { highlight ->
            WhatsNewFeatureCard(
                headline = highlight.headline, category = category,
                demoTitles = demoTitles, onDemoClick = onDemoClick,
            )
        }
    }
}

/** Highlights a category shows before its "Show more". */
private const val WHATS_NEW_COLLAPSED_HIGHLIGHTS = 3

@Composable
private fun categoryAccent(category: WhatsNewCategory) = when (category) {
    WhatsNewCategory.Added -> MaterialTheme.colorScheme.primary
    WhatsNewCategory.Fixed -> MaterialTheme.colorScheme.secondary
    WhatsNewCategory.Changed -> MaterialTheme.colorScheme.secondary
    WhatsNewCategory.Performance -> MaterialTheme.colorScheme.secondary
    WhatsNewCategory.Removed -> MaterialTheme.colorScheme.error
}

private fun categoryLabelRes(category: WhatsNewCategory) = when (category) {
    WhatsNewCategory.Added -> R.string.whats_new_category_added
    WhatsNewCategory.Fixed -> R.string.whats_new_category_fixed
    WhatsNewCategory.Changed -> R.string.whats_new_category_changed
    WhatsNewCategory.Performance -> R.string.whats_new_category_performance
    WhatsNewCategory.Removed -> R.string.whats_new_category_removed
}
