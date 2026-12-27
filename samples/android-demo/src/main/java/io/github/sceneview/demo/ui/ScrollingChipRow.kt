package io.github.sceneview.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Chips over a scene: centred on one scrolling row when stacked above a bottom dock, or wrapped
 * across rows inside a landscape side column so every option stays visible without clipping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScrollingChipRow(
    modifier: Modifier = Modifier,
    spacing: Dp = SceneViewTokens.Space.sm,
    verticalSpacing: Dp = spacing,
    content: @Composable RowScope.() -> Unit,
) {
    if (isDemoSideLayout()) {
        FlowRow(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = SceneViewTokens.Space.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
        return
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SceneViewTokens.Space.md),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * Glass pill bar over a scene: one horizontal row above a bottom dock, or a wrapped grid inside
 * a rounded card in a landscape side column so every option stays visible without clipping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassChipBar(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = SceneViewTokens.Space.sm,
        vertical = SceneViewTokens.Space.xs,
    ),
    spacing: Dp = SceneViewTokens.Space.xs,
    sideVerticalSpacing: Dp = spacing,
    scrollable: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val chrome = LocalStageChrome.current
    val side = isDemoSideLayout()
    val shape = RoundedCornerShape(if (side) SceneViewTokens.Radius.xl else SceneViewTokens.Radius.full)
    val barModifier = modifier
        .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
        .clip(shape)
        .background(LocalGlassGround.current)
        .background(chrome.glass)
    if (side) {
        FlowRow(
            modifier = barModifier.padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(sideVerticalSpacing),
            content = content,
        )
    } else {
        Row(
            modifier = barModifier
                .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                .padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
