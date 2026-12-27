package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.isLandscapeHome
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassSurface
import kotlin.math.ceil

internal fun compactHomeDock(widthDp: Int): Boolean = widthDp < 380

@Composable
internal fun homeAnimateCaption(): String = stringResource(
    if (compactHomeDock(LocalConfiguration.current.screenWidthDp)) R.string.home_dock_anim else R.string.viewer_dock_animate,
)

/** Keep the primary action inline and let the tools use two rows at large font sizes. */
@Composable
internal fun HomeViewerDock(items: List<DockItem>, accent: DockItem) {
    if (isLandscapeHome()) {
        HomeLandscapeViewerDock(items, accent)
        return
    }
    val chrome = LocalStageChrome.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        val measurer = rememberTextMeasurer()
        val toolStyle = MaterialTheme.typography.labelSmall
        val accentStyle = MaterialTheme.typography.labelLarge
        val dockPadding = 4.dp
        val iconSize = 18.dp
        val gap = 4.dp
        val buttonPadding = 12.dp
        val arLabel = stringResource(R.string.scan_result_view_ar)
        val shortLabel = if (accent.label == arLabel) stringResource(R.string.demo_mode_ar) else accent.caption
        val toolGap = with(LocalDensity.current) { ceil(3.dp.toPx()).toInt().toDp() }
        val singleRow = items.size.coerceAtLeast(1)
        val twoRows = (singleRow + 1) / 2
        val (label, columns, minButtonWidth) = with(LocalDensity.current) {
            val widest = items.maxOfOrNull {
                measurer.measure(it.caption, toolStyle, softWrap = false).size.width
            } ?: 0
            val slot = maxOf(48.dp.roundToPx(), widest)
            val insets = 2 * buttonPadding.roundToPx() + iconSize.roundToPx() + gap.roundToPx()
            fun usableWidth(columns: Int) =
                constraints.maxWidth - 2 * dockPadding.roundToPx() - (columns - 1) * toolGap.roundToPx()
            fun fits(text: String, columns: Int): Boolean {
                val width = measurer.measure(text, accentStyle, softWrap = false).size.width
                val buttonWidth = maxOf(slot, insets + width, ButtonDefaults.MinWidth.roundToPx())
                return columns * slot + buttonWidth <= usableWidth(columns)
            }
            val (text, count) = when {
                fits(accent.label, singleRow) -> accent.label to singleRow
                fits(shortLabel, singleRow) -> shortLabel to singleRow
                fits(accent.label, twoRows) -> accent.label to twoRows
                accent.label == arLabel -> shortLabel to twoRows
                // "Surprise" has no shorter word: its icon alone leaves the tools their room.
                fits(shortLabel, twoRows) -> shortLabel to twoRows
                else -> "" to twoRows
            }
            // Round the button's equal share up so even the widest tool is no wider.
            val share = (usableWidth(count) + count) / (count + 1)
            Triple(text, count, share.toDp())
        }
        GlassSurface(
            modifier = Modifier.fillMaxWidth().testTag(DemoScaffoldTestTags.DOCK),
            shape = RoundedCornerShape(
                if (columns == singleRow) SceneViewTokens.Radius.full else SceneViewTokens.Radius.lg,
            ),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(
                    horizontal = dockPadding,
                    vertical = if (columns == singleRow) 4.dp else SceneViewTokens.Space.sm,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    items.chunked(columns).forEach { tools ->
                        Row(horizontalArrangement = Arrangement.spacedBy(toolGap)) {
                            tools.forEach { item ->
                                HomeDockTool(item, Modifier.weight(1f))
                            }
                            if (tools.size < columns) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Button(
                    onClick = accent.onClick,
                    enabled = accent.enabled,
                    modifier = Modifier.widthIn(min = minButtonWidth).heightIn(min = 48.dp)
                        .semantics { contentDescription = accent.label }.testTag(DemoScaffoldTestTags.DOCK_ACCENT),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = buttonPadding),
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent, contentColor = chrome.onAccent),
                ) {
                    Icon(accent.icon, contentDescription = null, modifier = Modifier.size(iconSize))
                    if (label.isNotEmpty()) {
                        Spacer(Modifier.size(gap))
                        Text(label, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/**
 * Compact landscape Home dock: places the primary CTA pill above a wrap-content glass dock in the
 * bottom-end corner so the 3D scene keeps full vertical center stage.
 */
@Composable
private fun HomeLandscapeViewerDock(items: List<DockItem>, accent: DockItem) {
    val chrome = LocalStageChrome.current
    BoxWithConstraints(
        modifier = Modifier.padding(horizontal = 14.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val measurer = rememberTextMeasurer()
        val toolStyle = MaterialTheme.typography.labelSmall
        val toolGap = 6.dp
        val dockHorizontalPadding = 6.dp
        val dockVerticalPadding = 4.dp
        val toolInnerPadding = 6.dp
        val singleRow = items.size.coerceAtLeast(1)
        val (columns, slotWidth, minButtonWidth) = with(LocalDensity.current) {
            val widestCaption = items.maxOfOrNull {
                measurer.measure(it.caption, toolStyle, softWrap = false).size.width
            } ?: 0
            val slotPx = maxOf(52.dp.roundToPx(), widestCaption + 2 * toolInnerPadding.roundToPx())
            val singleRowWidth =
                singleRow * slotPx + (singleRow - 1) * toolGap.roundToPx() + 2 * dockHorizontalPadding.roundToPx()
            val count = if (singleRowWidth <= constraints.maxWidth) singleRow else (singleRow + 1) / 2
            Triple(count, slotPx.toDp(), maxOf(ButtonDefaults.MinWidth, slotPx.toDp()))
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Button(
                onClick = accent.onClick,
                enabled = accent.enabled,
                modifier = Modifier
                    .widthIn(min = minButtonWidth)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = accent.label }
                    .testTag(DemoScaffoldTestTags.DOCK_ACCENT),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = chrome.accent, contentColor = chrome.onAccent),
            ) {
                Icon(accent.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(accent.label, maxLines = 1, softWrap = false)
            }
            GlassSurface(
                modifier = Modifier.testTag(DemoScaffoldTestTags.DOCK),
                shape = RoundedCornerShape(
                    if (columns == singleRow) SceneViewTokens.Radius.full else SceneViewTokens.Radius.lg,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = dockHorizontalPadding, vertical = dockVerticalPadding),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items.chunked(columns).forEach { tools ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(toolGap),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tools.forEach { item ->
                                HomeDockTool(
                                    item = item,
                                    modifier = Modifier.widthIn(min = slotWidth),
                                    horizontalPadding = toolInnerPadding,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDockTool(item: DockItem, modifier: Modifier, horizontalPadding: Dp = 0.dp) {
    val chrome = LocalStageChrome.current
    val color = when {
        !item.enabled || item.dimmed -> chrome.onGlass.copy(alpha = 0.38f)
        item.selected -> chrome.onAccent
        else -> chrome.onGlass
    }
    Column(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (item.selected && item.enabled) Modifier.background(chrome.accent) else Modifier)
            .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
            .padding(horizontal = horizontalPadding)
            .semantics(mergeDescendants = true) { contentDescription = item.label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (item.loading) androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(18.dp), color = color, strokeWidth = 2.dp,
        ) else Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(item.caption, color = color, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, softWrap = false)
    }
}
