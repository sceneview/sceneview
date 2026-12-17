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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.StageChrome
import io.github.sceneview.demo.theme.demoColorScheme
import io.github.sceneview.demo.ui.GlassSurface
import io.github.sceneview.demo.ui.LocalGlassGround
import kotlin.math.ceil

internal fun compactHomeDock(widthDp: Int): Boolean = widthDp < 380

@Composable
internal fun homeAnimateCaption(): String = stringResource(
    if (compactHomeDock(LocalConfiguration.current.screenWidthDp)) R.string.home_dock_anim else R.string.viewer_dock_animate,
)

private val LightDock by lazy { StageChrome.light(demoColorScheme(false)) }

@Composable
internal fun dockColor(role: (StageChrome) -> Color): Color {
    val fraction = LocalHomeChromeFade.current?.value ?: return role(LocalStageChrome.current)
    return lerp(role(LightDock), role(StageChrome.Media), fraction)
}

@Composable
internal fun dockContentChrome(): StageChrome {
    val fraction = LocalHomeChromeFade.current?.value ?: return LocalStageChrome.current
    return if (fraction >= 0.5f) StageChrome.Media else LightDock
}

@Composable
internal fun dockAccentContentColor(background: Color): Color {
    val content = dockContentChrome().onAccent
    return if (LocalHomeChromeFade.current == null) content else content.readableOn(background, LightDock.onGlass)
}

// Fade the finished glass stack. At the palette switch, block the scene underneath
// so even a white studio cannot wash out the newly white tool captions.
private val LightGlass by lazy { LightDock.glass.compositeOver(LightDock.scrimDock) }
private val DarkGlass by lazy { StageChrome.Media.glass.compositeOver(StageChrome.Media.scrimDock) }
private val MidGlass by lazy { lerp(LightGlass, DarkGlass, 0.5f).copy(alpha = 1f) }

internal fun dockGlass(fraction: Float): Color = if (fraction < 0.5f) {
    lerp(LightGlass, MidGlass, fraction * 2f)
} else {
    lerp(MidGlass, DarkGlass, fraction * 2f - 1f)
}

/** Keep the primary action inline and let the tools use two rows at large font sizes. */
@Composable
internal fun HomeViewerDock(items: List<DockItem>, accent: DockItem) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        val measurer = rememberTextMeasurer()
        val toolStyle = MaterialTheme.typography.labelSmall
        val accentStyle = MaterialTheme.typography.labelLarge
        val dockPadding = 4.dp
        val iconSize = 18.dp
        val gap = 4.dp
        val buttonPadding = 12.dp
        val shortLabel = stringResource(R.string.demo_mode_ar)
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
                else -> shortLabel to twoRows
            }
            // Round the button's equal share up so even the widest tool is no wider.
            val share = (usableWidth(count) + count) / (count + 1)
            Triple(text, count, share.toDp())
        }
        HomeDockGlass(singleRow = columns == singleRow) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = dockPadding),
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
                val defaults = ButtonDefaults.buttonColors()
                val accentColor = dockColor { it.accent }
                Button(
                    onClick = accent.onClick,
                    enabled = accent.enabled,
                    modifier = Modifier.widthIn(min = minButtonWidth).heightIn(min = 48.dp)
                        .semantics { contentDescription = accent.label }.testTag(DemoScaffoldTestTags.DOCK_ACCENT),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = buttonPadding),
                    colors = defaults.copy(
                        containerColor = accentColor,
                        contentColor = dockAccentContentColor(accentColor),
                        disabledContainerColor = homeChromeColor { it.onSurface }
                            .copy(alpha = defaults.disabledContainerColor.alpha),
                        disabledContentColor = homeChromeContentColor { it.onSurfaceVariant }
                            .copy(alpha = defaults.disabledContentColor.alpha),
                    ),
                ) {
                    Icon(accent.icon, contentDescription = null, modifier = Modifier.size(iconSize))
                    Spacer(Modifier.size(gap))
                    Text(label, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// Keep the fade reads below BoxWithConstraints so each tick skips measuring the captions.
@Composable
private fun HomeDockGlass(singleRow: Boolean, content: @Composable () -> Unit) {
    val fraction = LocalHomeChromeFade.current?.value
    GlassSurface(
        modifier = Modifier.fillMaxWidth().testTag(DemoScaffoldTestTags.DOCK),
        shape = RoundedCornerShape(if (singleRow) SceneViewTokens.Radius.full else SceneViewTokens.Radius.lg),
        ground = if (fraction == null) LocalGlassGround.current else Color.Transparent,
        glass = if (fraction == null) LocalStageChrome.current.glass else dockGlass(fraction),
        onGlass = dockContentChrome().onGlass,
        edgeRing = dockColor { it.edgeRing },
        edgeHalo = dockColor { it.edgeHalo },
        content = content,
    )
}

@Composable
private fun HomeDockTool(item: DockItem, modifier: Modifier) {
    val accent = if (item.selected && item.enabled) dockColor { it.accent } else null
    val color = when {
        !item.enabled || item.dimmed -> LocalContentColor.current.copy(alpha = 0.38f)
        accent != null -> dockAccentContentColor(accent)
        else -> LocalContentColor.current
    }
    Column(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (accent != null) Modifier.background(accent) else Modifier)
            .clickable(enabled = item.enabled, role = Role.Button, onClick = item.onClick)
            .semantics(mergeDescendants = true) { contentDescription = item.label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(item.caption, color = color, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, softWrap = false)
    }
}
