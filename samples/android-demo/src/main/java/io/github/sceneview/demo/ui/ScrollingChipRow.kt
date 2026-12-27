package io.github.sceneview.demo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.theme.SceneViewTokens

/**
 * Chips over a scene: centred on one scrolling row with soft edge fades indicating horizontal
 * overflow, or wrapped across rows inside a landscape side column unless [wrapInSideLayout] is
 * disabled so compact stacked strips remain compact on landscape.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScrollingChipRow(
    modifier: Modifier = Modifier,
    spacing: Dp = SceneViewTokens.Space.sm,
    verticalSpacing: Dp = spacing,
    wrapInSideLayout: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    if (wrapInSideLayout && isDemoSideLayout()) {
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
    val scrollState = rememberScrollState()
    Box(
        modifier
            .fillMaxWidth()
            .horizontalScrollFade(scrollState),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.horizontalScroll(scrollState).padding(horizontal = SceneViewTokens.Space.md),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * Softly fades whichever horizontal edge of a scrolling strip still has overflowing content,
 * respecting RTL direction so clipped chips read as scrollable across stage and sheet UI alike.
 */
@Composable
internal fun Modifier.horizontalScrollFade(
    scrollState: ScrollState,
    fadeWidth: Dp = SceneViewTokens.Space.xl,
): Modifier {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val leftHasOverflow = if (isRtl) scrollState.canScrollForward else scrollState.canScrollBackward
    val rightHasOverflow = if (isRtl) scrollState.canScrollBackward else scrollState.canScrollForward
    val leftAlpha by animateFloatAsState(
        targetValue = if (leftHasOverflow) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "horizontalScrollLeftFade",
    )
    val rightAlpha by animateFloatAsState(
        targetValue = if (rightHasOverflow) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.shortMillis),
        label = "horizontalScrollRightFade",
    )
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val w = fadeWidth.toPx().coerceAtMost(size.width * 0.25f)
            if (w > 0f && rightAlpha > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - rightAlpha)),
                        startX = size.width - w,
                        endX = size.width,
                    ),
                    topLeft = Offset(size.width - w, 0f),
                    size = Size(w, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (w > 0f && leftAlpha > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black.copy(alpha = 1f - leftAlpha), Color.Black),
                        startX = 0f,
                        endX = w,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(w, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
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
    val side = isDemoSideLayout()
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(if (side) SceneViewTokens.Radius.xl else SceneViewTokens.Radius.full),
        ground = if (side) LocalGlassGround.current else Color.Transparent,
    ) {
        if (side) {
            FlowRow(
                modifier = Modifier.padding(contentPadding),
                horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(sideVerticalSpacing),
                content = content,
            )
        } else {
            Row(
                modifier = (if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
