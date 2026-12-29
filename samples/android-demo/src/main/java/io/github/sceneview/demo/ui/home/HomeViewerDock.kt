package io.github.sceneview.demo.ui.home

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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DOCK_ITEM_GAP
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockIconButton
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

/** In landscape the action sits above the tools. In portrait they share the available width. */
@Composable
internal fun HomeViewerDock(items: List<DockItem>, accent: DockItem, landscape: Boolean = isLandscapeHome()) {
    val chrome = LocalStageChrome.current
    val dockWidth = if (landscape) Modifier else Modifier.fillMaxWidth()
    BoxWithConstraints(dockWidth.padding(horizontal = 14.dp)) {
        val measurer = rememberTextMeasurer()
        val toolStyle = MaterialTheme.typography.labelSmall
        val accentStyle = MaterialTheme.typography.labelLarge
        val dockPadding = if (landscape) 6.dp else 4.dp
        val toolPadding = if (landscape) 6.dp else 0.dp
        val iconSize = 18.dp
        val gap = if (landscape) 6.dp else 4.dp
        val buttonPadding = if (landscape) 16.dp else 12.dp
        val arLabel = stringResource(R.string.scan_result_view_ar)
        val shortLabel = if (accent.label == arLabel) stringResource(R.string.demo_mode_ar) else accent.caption
        val density = LocalDensity.current
        // The inline action leaves less room for tool captions on a narrow phone.
        val toolGap = if (landscape) DOCK_ITEM_GAP else with(density) { ceil(3.dp.toPx()).toInt().toDp() }
        val singleRow = items.size.coerceAtLeast(1)
        val twoRows = (singleRow + 1) / 2
        val slot = with(density) {
            val widest = items.maxOfOrNull {
                measurer.measure(it.caption, toolStyle, softWrap = false).size.width
            } ?: 0
            maxOf((if (landscape) 52.dp else 48.dp).roundToPx(), widest + 2 * toolPadding.roundToPx())
        }
        val (label, columns, minButtonWidth) = with(density) {
            fun usableWidth(columns: Int) =
                constraints.maxWidth - 2 * dockPadding.roundToPx() - (columns - 1) * toolGap.roundToPx()
            if (landscape) {
                val count = if (singleRow * slot <= usableWidth(singleRow)) singleRow else twoRows
                return@with Triple(accent.label, count, maxOf(ButtonDefaults.MinWidth, slot.toDp()))
            }
            val insets = 2 * buttonPadding.roundToPx() + iconSize.roundToPx() + gap.roundToPx()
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
        val action: @Composable () -> Unit = {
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
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            if (landscape) action()
            GlassSurface(
                modifier = dockWidth.testTag(DemoScaffoldTestTags.DOCK),
                shape = RoundedCornerShape(
                    if (columns == singleRow) SceneViewTokens.Radius.full else SceneViewTokens.Radius.lg,
                ),
            ) {
                Row(
                    dockWidth.padding(
                        horizontal = dockPadding,
                        vertical = if (landscape || columns == singleRow) 4.dp else SceneViewTokens.Space.sm,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = if (landscape) Modifier else Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(if (landscape) 4.dp else 0.dp),
                    ) {
                        items.chunked(columns).forEach { tools ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(toolGap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val tool = if (landscape) {
                                    Modifier.widthIn(min = with(density) { slot.toDp() })
                                } else {
                                    Modifier.weight(1f)
                                }
                                tools.forEach { item ->
                                    DockIconButton(item, tool, compact = true, horizontalPadding = toolPadding)
                                }
                                if (!landscape && tools.size < columns) Spacer(tool)
                            }
                        }
                    }
                    if (!landscape) action()
                }
            }
        }
    }
}
