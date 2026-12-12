package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.ui.GlassSurface

internal fun compactHomeDock(widthDp: Int): Boolean = widthDp < 380

@Composable
internal fun homeAnimateCaption(): String = stringResource(
    if (compactHomeDock(LocalConfiguration.current.screenWidthDp)) R.string.home_dock_anim else R.string.viewer_dock_animate,
)

/** Give the AR pill its preferred width and size the tool slots to their captions. */
@Composable
internal fun HomeViewerDock(items: List<DockItem>, accent: DockItem) {
    val chrome = LocalStageChrome.current
    GlassSurface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag(DemoScaffoldTestTags.DOCK),
    ) {
        Layout(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), content = {
            items.forEach { item ->
                val color = when {
                    !item.enabled || item.dimmed -> chrome.onGlass.copy(alpha = 0.38f)
                    item.selected -> chrome.onAccent
                    else -> chrome.onGlass
                }
                Column(
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .then(if (item.selected && item.enabled) Modifier.background(chrome.accent) else Modifier)
                        .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
                        .semantics(mergeDescendants = true) { contentDescription = item.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Text(item.caption, color = color, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(
                onClick = accent.onClick,
                enabled = accent.enabled,
                modifier = Modifier.heightIn(min = 48.dp)
                    .semantics { contentDescription = accent.label }.testTag(DemoScaffoldTestTags.DOCK_ACCENT),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = chrome.accent, contentColor = chrome.onAccent),
            ) {
                Icon(accent.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(accent.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }) { measurables, constraints ->
            val width = constraints.maxWidth
            val minSlot = minOf(48.dp.roundToPx(), width / measurables.size)
            val tools = measurables.dropLast(1)
            // Reserve a touch target for each tool before measuring the pill.
            val pill = measurables.last().measure(
                constraints.copy(minWidth = minSlot, maxWidth = width - minSlot * tools.size),
            )
            val available = width - pill.width
            val extra = available - minSlot * tools.size
            val needs = tools.map { (it.maxIntrinsicWidth(Constraints.Infinity) - minSlot).coerceAtLeast(0) }
            val totalNeed = needs.sum()
            val captionBudget = minOf(extra, totalNeed)
            // When space is tight, share it in proportion to the captions' extra width.
            val captionWidths = needs.map { need ->
                if (totalNeed == 0) 0 else (captionBudget.toLong() * need / totalNeed).toInt()
            }
            val spare = extra - captionWidths.sum()
            val buttons = tools.mapIndexed { index, tool ->
                val slot = minSlot + captionWidths[index] + spare / tools.size +
                    if (index < spare % tools.size) 1 else 0
                tool.measure(constraints.copy(minWidth = slot, maxWidth = slot))
            }
            val height = maxOf(pill.height, buttons.maxOfOrNull { it.height } ?: 0)
            layout(width, height) {
                var x = 0
                buttons.forEach { button ->
                    button.placeRelative(x, (height - button.height) / 2)
                    x += button.width
                }
                pill.placeRelative(x, (height - pill.height) / 2)
            }
        }
    }
}
