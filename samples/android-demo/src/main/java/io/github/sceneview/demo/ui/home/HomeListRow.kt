package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.previewPainterFor
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.ui.AboutActionRow
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoDarkTheme
import kotlin.math.PI
import kotlin.math.cos

/**
 * One demo on the Home list (`home-row` / `home-banner` in `DESIGN.md`).
 *
 * The picture is the row. It runs to the row's own edges — no inset, no frame, no radius
 * of its own — and dissolves into the same theme surface as every other demo card.
 *
 * [HomeRowStyle.Fused] puts the picture on the leading half, full height, dissolving
 * sideways under the start of the text: the catalogue stays a list you scan by title.
 * [HomeRowStyle.Banner] gives the picture the full width and lets it dissolve down into
 * its caption — the Featured group, where the pictures are the point.
 */
@Composable
fun DemoListRow(
    demo: DemoEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: HomeRowStyle = HomeRowStyle.Fused,
    testTag: String = HomeTestTags.row(demo.id),
    motionActive: Boolean = false,
) {
    val dark = MaterialTheme.demoDarkTheme
    val res = DemoPreviews.resourceFor(demo.id, dark)
    val cutout = DemoPreviews.isCutout(demo.id)
    val tint = MaterialTheme.colorScheme.surfaceContainer
    val alignment = FEATURED_MEDIA_ALIGNMENT[demo.id] ?: Alignment.Center
    val painter = if (cutout) previewPainterFor(demo.id, dark) else res?.let { painterResource(it) }
    val media: (@Composable (Modifier) -> Unit)? = if (painter != null) {
        { mediaModifier -> RowPicture(painter, alignment, mediaModifier, demoId = demo.id, motionActive = motionActive) }
    } else null
    val badges: @Composable RowScope.() -> Unit = {
        if (demo.status != DemoStatus.Working) StatusChip(status = demo.status)
    }
    val rowModifier = modifier.testTag(testTag)
    when (style) {
        HomeRowStyle.Fused -> FusedRow(
            title = stringResource(demo.titleRes),
            subtitle = stringResource(demo.subtitleRes),
            tint = tint,
            onClick = onClick,
            media = media,
            wholeSubject = cutout,
            badges = badges,
            modifier = rowModifier,
        )
        HomeRowStyle.Banner -> BannerRow(
            title = stringResource(demo.titleRes),
            subtitle = stringResource(demo.subtitleRes),
            tint = tint,
            onClick = onClick,
            media = media,
            wholeSubject = cutout,
            badges = badges,
            modifier = rowModifier,
        )
    }
}

/** The gallery entry uses the same outlined action row as About and catalogue support. */
@Composable
fun BrowseOnlineRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    AboutActionRow(
        title = stringResource(R.string.home_browse_title),
        subtitle = stringResource(R.string.home_browse_subtitle),
        external = false,
        outlined = true,
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * `home-row`: the picture fills the leading [SceneViewTokens.Home.rowMediaFraction] of the
 * row, top to bottom, and dissolves into [tint] from `home-row-dissolve` on; the text
 * starts where the picture has all but gone.
 */
@Composable
private fun FusedRow(
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    media: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
    wholeSubject: Boolean = false,
    badges: @Composable RowScope.() -> Unit = {},
) {
    val home = SceneViewTokens.Home
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(home.rowRadius),
        color = tint,
        modifier = modifier
            .fillMaxWidth()
            // Title, subtitle and chips announce as one node.
            .semantics(mergeDescendants = true) {},
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = home.rowHeight)) {
            if (media != null) Box(modifier = Modifier.matchParentSize()) {
                media(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(home.rowMediaFraction)
                        .then(if (wholeSubject) Modifier else Modifier.dissolve(DissolveEdge.End, home.rowDissolveStart)),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart)) {
                if (media != null) Spacer(Modifier.weight(home.rowTextStartFraction))
                RowCaption(
                    title = title,
                    subtitle = subtitle,
                    badges = badges,
                    modifier = Modifier
                        .weight(if (media == null) 1f else 1f - home.rowTextStartFraction)
                        .padding(start = if (media == null) home.rowTextPaddingEnd else 0.dp, end = home.rowTextPaddingEnd)
                        .padding(vertical = home.rowTextPaddingVertical),
                )
            }
        }
    }
}

/**
 * `home-banner`: the picture across the row at `home-banner-aspect`, dissolving from
 * `home-banner-dissolve` down into [tint]; the caption is pulled up into the dissolve so
 * the title sits where the picture ends, not under an edge.
 */
@Composable
private fun BannerRow(
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    media: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
    wholeSubject: Boolean = false,
    badges: @Composable RowScope.() -> Unit = {},
) {
    val home = SceneViewTokens.Home
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(home.rowRadius),
        color = tint,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (media != null) media(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(home.bannerAspect)
                    .then(if (wholeSubject) Modifier else Modifier.dissolve(DissolveEdge.Bottom, home.bannerDissolveStart)),
            )
            RowCaption(
                title = title,
                subtitle = subtitle,
                badges = badges,
                modifier = Modifier
                    .then(if (media != null && !wholeSubject) Modifier.pullUp(home.bannerCaptionOverlap) else Modifier.padding(top = home.rowTextPaddingVertical))
                    .padding(horizontal = home.bannerTextPaddingHorizontal)
                    .padding(bottom = home.rowTextPaddingVertical),
            )
        }
    }
}

/**
 * The chips on their own line above the title, the title in `type-card`, the subtitle in
 * `type-caption` regular. The chips used to share the title's line, where a two-chip row
 * squeezed a long title into three lines and a pill sat in the middle of a wrapped one.
 */
@Composable
private fun RowCaption(
    title: String,
    subtitle: String,
    badges: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        BadgeLine(badges)
        Text(
            text = title,
            style = SceneViewTokens.Type.card,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(SceneViewTokens.Home.rowTextGap))
        Text(
            text = subtitle,
            style = SceneViewTokens.Type.caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The row's chips, then `home-row-text-gap` down to the title — or nothing at all when no
 * chip draws, so a caption without chips keeps the exact height it had before (a
 * `spacedBy` column would still spend the gap on an empty line).
 */
@Composable
private fun BadgeLine(badges: @Composable RowScope.() -> Unit) {
    val gap = SceneViewTokens.Home.rowTextGap
    Layout(
        content = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                content = badges,
            )
        },
    ) { measurables, constraints ->
        val row = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        if (row.width == 0 || row.height == 0) {
            layout(0, 0) {}
        } else {
            layout(row.width, row.height + gap.roundToPx()) { row.place(0, 0) }
        }
    }
}

/** A demo's capture, cropped to fill the row's box unless it must be shown whole. */
@Composable
private fun RowPicture(
    painter: Painter,
    alignment: Alignment,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    demoId: String = "",
    motionActive: Boolean = false,
) {
    if (demoId in ANIMATED_CARD_MOTIONS) {
        Box(modifier = modifier.clipToBounds().testTag("demo-media")) {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier
                    .fillMaxSize()
                    .demoCardMotion(demoId = demoId, active = motionActive),
            )
        }
    } else {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = contentScale,
            alignment = alignment,
            modifier = modifier.testTag("demo-media"),
        )
    }
}

private enum class DissolveEdge { End, Bottom }

/**
 * Fades the content out towards [edge], fully opaque up to [start] (a fraction of the
 * size along that axis) and gone at the edge, on a cosine ease so the fade has no band
 * where it starts or ends. Drawn in an offscreen layer and masked with `DstIn`, so what
 * shows through is the row's own tint.
 */
private fun Modifier.dissolve(edge: DissolveEdge, start: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val stops = dissolveStops(start)
        val brush = when (edge) {
            DissolveEdge.Bottom -> Brush.verticalGradient(*stops)
            DissolveEdge.End -> if (layoutDirection == LayoutDirection.Rtl) {
                Brush.horizontalGradient(*stops, startX = size.width, endX = 0f)
            } else {
                Brush.horizontalGradient(*stops)
            }
        }
        drawRect(brush, blendMode = BlendMode.DstIn)
    }

/** Opaque to [start], then a cosine ease to transparent at 1. */
private fun dissolveStops(start: Float): Array<Pair<Float, Color>> {
    val steps = 8
    return Array(steps + 2) { i ->
        if (i == 0) {
            0f to Color.Black
        } else {
            val u = (i - 1) / steps.toFloat()
            val alpha = (0.5 * (1 + cos(PI * u))).toFloat()
            (start + (1f - start) * u) to Color.Black.copy(alpha = alpha)
        }
    }
}

/** Lays the content out [by] higher than it would sit, and takes that much off its height. */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = by.roundToPx()
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) {
        placeable.place(0, -shift)
    }
}

/**
 * Columns of the home list for a window [widthDp] wide: one on a phone, then as many
 * `home-row-min-width` columns as fit between the side insets.
 */
internal fun homeListColumns(widthDp: Int): Int {
    val home = SceneViewTokens.Home
    val available = widthDp - 2 * home.contentPadding.value
    val columns = ((available + home.rowGap.value) / (home.rowMinWidth.value + home.rowGap.value)).toInt()
    return columns.coerceAtLeast(1)
}

/**
 * Where a demo's picture is anchored when the 5:4 preview is cropped narrower — to a
 * home row's square thumb ([DemoListRow]). Centred by default; a preview listed here
 * carries something at one edge that must stay out of frame.
 *
 * `ar-rerun`: the preview is a capture of the demo, whose top-right corner holds the
 * demo's own "Camera" picture-in-picture (source x ≥ 525 of 800). Centred, the crop keeps
 * half of it and it reads as a second picture stuck on the first. Anchored left, the
 * crop keeps the camera path and the rebuilt room, no inset.
 */
internal val FEATURED_MEDIA_ALIGNMENT: Map<String, Alignment> = mapOf(
    "ar-rerun" to Alignment.CenterStart,
    // Keep the portrait's eyes, sculpted translucent emerald AR mask, and smile centered in both 5:4 and 2:1 banner crops.
    "ar-face" to BiasAlignment(0f, -0.04f),
)
