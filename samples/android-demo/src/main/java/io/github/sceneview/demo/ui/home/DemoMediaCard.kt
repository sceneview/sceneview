package io.github.sceneview.demo.ui.home

import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.IN_REVIEW_BADGE_VISIBLE
import io.github.sceneview.demo.R
import io.github.sceneview.demo.previewPainter
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoDarkTheme

/**
 * One demo on the home grid (design spec §2, "Card").
 *
 * Anatomy, top to bottom: a square picture ([SceneViewTokens.Home.cardMediaAspect])
 * showing a neutral placeholder that fades into the captured preview when available
 * ([DemoEntry.previewPainter]) and the card background otherwise; then title (`type-card`)
 * and subtitle (`type-caption`, weight 400), unabridged by default. Compact launchers
 * can override the media aspect and subtitle line limit. Every demo card uses
 * `surfaceContainer`; the sharp picture dissolves into that opaque theme surface.
 *
 * A status chip sits on the media only for [DemoStatus.ComingSoon] /
 * [DemoStatus.KnownIssue], and [DemoStatus.InReview] behind
 * [IN_REVIEW_BADGE_VISIBLE]. Press scales the card to 0.98 on the one app spring.
 */
@Composable
fun DemoMediaCard(
    demo: DemoEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the picture is anchored when it is cropped — see [FEATURED_MEDIA_ALIGNMENT]. */
    mediaAlignment: Alignment = Alignment.Center,
    /**
     * The demos laid out beside this one — its grid row. Their
     * captions set this card's caption floor, so cards side by side end level. Read at
     * layout time.
     */
    rowPeers: () -> List<DemoEntry> = { emptyList() },
    /** Landscape media for compact launchers; catalogue cards keep their square picture. */
    mediaAspect: Float = SceneViewTokens.Home.cardMediaAspect,
    /** Compact launchers can cap subtitles; catalogue captions remain unabridged. */
    subtitleMaxLines: Int = Int.MAX_VALUE,
) {
    val dark = MaterialTheme.demoDarkTheme
    val resources = LocalContext.current.resources
    MediaCard(
        title = stringResource(demo.titleRes),
        subtitle = stringResource(demo.subtitleRes),
        preview = demo.previewPainter(),
        cutout = DemoPreviews.isCutout(demo.id),
        rowHasMedia = { rowPeers().any { DemoPreviews.resourceFor(it.id, dark) != null } },
        status = demo.status,
        onClick = onClick,
        modifier = modifier,
        mediaAlignment = mediaAlignment,
        mediaAspect = mediaAspect,
        subtitleMaxLines = subtitleMaxLines,
        captionPeers = {
            rowPeers().map { resources.getString(it.titleRes) to resources.getString(it.subtitleRes) }
        },
    )
}

@Composable
private fun MediaCard(
    title: String,
    subtitle: String,
    preview: Painter?,
    cutout: Boolean,
    rowHasMedia: () -> Boolean,
    status: DemoStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the picture is anchored when it is cropped to the card. */
    mediaAlignment: Alignment = Alignment.Center,
    /** Title and subtitle of the cards beside this one; see [DemoMediaCard]'s `rowPeers`. */
    captionPeers: () -> List<Pair<String, String>> = { emptyList() },
    mediaAspect: Float = SceneViewTokens.Home.cardMediaAspect,
    subtitleMaxLines: Int = Int.MAX_VALUE,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) SceneViewTokens.Spring.pressScale else 1f,
        animationSpec = spring(
            dampingRatio = SceneViewTokens.Spring.dampingRatio,
            stiffness = SceneViewTokens.Spring.stiffness,
        ),
        label = "cardPress",
    )
    val home = SceneViewTokens.Home
    val dark = MaterialTheme.demoDarkTheme
    val shape = RoundedCornerShape(home.cardRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            // Title + subtitle + chip announce as one node.
            .semantics(mergeDescendants = true) {}
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        // Light lifts the card off the page with `shadow-sm`; dark keeps the 1 dp
        // `outline-subtle` a shadow cannot draw on a dark page.
        shadowElevation = if (dark) 0.dp else SceneViewTokens.Elevation.sm,
        border = if (dark) BorderStroke(home.cardOutlineWidth, outlineSubtle()) else null,
    ) {
        // The image fades into the opaque card surface at the caption's measured position.
        var captionTop by remember { mutableFloatStateOf(Float.NaN) }
        val aspect = mediaAspect
        val melt = with(LocalDensity.current) { home.cardGlassMelt.toPx() }
        val surface = MaterialTheme.colorScheme.surfaceContainer
        val captionInset = home.cardTextPaddingHorizontal
        val titleStyle = SceneViewTokens.Type.card
        val subtitleStyle = SceneViewTokens.Type.caption
        val measurer = rememberTextMeasurer()
        val textGap = SceneViewTokens.Space.xs
        if (preview == null) {
            // Text starts at the top. Only an illustrated peer can impose a taller
            // grid cell; there is no media child, media spacer or overlay badge.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(captionInset)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val floor = captionPeers().maxOfOrNull { (peerTitle, peerSubtitle) ->
                            captionHeight(
                                CaptionKey(peerTitle, peerSubtitle, titleStyle, subtitleStyle,
                                    constraints.maxWidth, textGap.roundToPx(), density, fontScale, subtitleMaxLines),
                                measurer,
                            )
                        } ?: 0
                        val mediaHeight = if (rowHasMedia()) {
                            ((constraints.maxWidth + 2 * captionInset.roundToPx()) / aspect).roundToInt()
                        } else 0
                        val height = maxOf(placeable.height, floor + mediaHeight +
                            if (rowHasMedia()) home.cardTextPaddingBottom.roundToPx() - 2 * captionInset.roundToPx() else 0)
                            .coerceIn(constraints.minHeight, constraints.maxHeight)
                        layout(placeable.width, height) { placeable.place(0, 0) }
                    },
                verticalArrangement = Arrangement.spacedBy(textGap),
            ) {
                // Badges flow with the text, including at large font sizes.
                if (status != DemoStatus.Working) StatusChip(status)
                Text(title, style = titleStyle, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else Box(modifier = Modifier.fillMaxWidth()) {
            // 1. The picture, sharp, at the top of the card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightFromWidth(aspect)
                    .testTag("demo-media")
                    .clipToBounds(),
            ) {
                MediaImage(preview, mediaAlignment)
            }
            // Fade the picture into the same opaque theme surface on every card.
            if (!cutout) Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind { drawRect(meltBrush(captionTop, melt, surface)) },
            )
            // Sizing column: the picture's height, then the caption, pulled up over the
            // picture's melt band.
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.fillMaxWidth().heightFromWidth(aspect, minus = home.cardGlassMelt))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPlaced { captionTop = it.positionInParent().y }
                        .padding(
                            top = home.cardGlassMelt,
                            start = captionInset,
                            end = captionInset,
                            bottom = home.cardTextPaddingBottom,
                        )
                        // Cards side by side share one caption height, so a row lines up
                        // without cutting a word: the tallest peer's text sets the floor.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val floor = captionPeers().maxOfOrNull { (peerTitle, peerSubtitle) ->
                                captionHeight(
                                    CaptionKey(
                                        title = peerTitle,
                                        subtitle = peerSubtitle,
                                        titleStyle = titleStyle,
                                        subtitleStyle = subtitleStyle,
                                        width = constraints.maxWidth,
                                        gap = textGap.roundToPx(),
                                        density = density,
                                        fontScale = fontScale,
                                        subtitleMaxLines = subtitleMaxLines,
                                    ),
                                    measurer,
                                )
                            } ?: 0
                            val height = maxOf(placeable.height, floor)
                                .coerceIn(constraints.minHeight, constraints.maxHeight)
                            layout(placeable.width, height) { placeable.place(0, 0) }
                        },
                    verticalArrangement = Arrangement.spacedBy(textGap),
                ) {
                    Text(text = title, style = titleStyle, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        text = subtitle,
                        style = subtitleStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = subtitleMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (status != DemoStatus.Working) {
                StatusChip(
                    status = status,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(SceneViewTokens.Space.sm),
                )
            }
        }
    }
}

/** Everything the height of a caption depends on: its two texts, their styles, and the room it has. */
private data class CaptionKey(
    val title: String,
    val subtitle: String,
    val titleStyle: TextStyle,
    val subtitleStyle: TextStyle,
    val width: Int,
    val gap: Int,
    val density: Float,
    val fontScale: Float,
    val subtitleMaxLines: Int,
)

/**
 * Caption heights already measured (#4461). Every card of a row asks for the height of every
 * caption of that row, and a list is rebuilt from nothing each time a demo is closed: without
 * this, a row of two lays out eight paragraphs to learn two numbers, on the frame that starts
 * the exit transition. A height is a pure function of its [CaptionKey], so it is computed once.
 */
private val captionHeights = LruCache<CaptionKey, Int>(CAPTION_HEIGHTS_KEPT)

private const val CAPTION_HEIGHTS_KEPT = 256

/** Height of the caption [key] describes: title, gap, subtitle, each wrapped to the key's width. */
private fun captionHeight(key: CaptionKey, measurer: TextMeasurer): Int =
    captionHeights[key] ?: run {
        val width = Constraints(maxWidth = key.width)
        val title = measurer.measure(key.title, key.titleStyle, constraints = width)
        val subtitle = measurer.measure(
            key.subtitle, key.subtitleStyle, constraints = width,
            maxLines = key.subtitleMaxLines, overflow = TextOverflow.Ellipsis,
        )
        (title.size.height + key.gap + subtitle.size.height).also { captionHeights.put(key, it) }
    }

/** Exact height from the incoming width: `width / aspect`, less [minus]. */
private fun Modifier.heightFromWidth(aspect: Float, minus: Dp = 0.dp): Modifier =
    layout { measurable, constraints ->
        val height = (constraints.maxWidth / aspect - minus.toPx()).roundToInt()
            .coerceIn(0, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** The card's picture, cropped to fill. */
@Composable
private fun MediaImage(painter: Painter, alignment: Alignment) {
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * [color] from the caption's top edge down, fading in over the [melt] band above it — the
 * image dissolves into the card's theme surface. Draws
 * nothing before the caption has been placed.
 */
private fun DrawScope.meltBrush(top: Float, melt: Float, color: Color): Brush {
    if (top.isNaN() || size.height <= 0f) return SolidColor(Color.Transparent)
    val end = (top + melt).coerceIn(0f, size.height)
    val start = (top - melt).coerceIn(0f, end)
    return Brush.verticalGradient(
        0f to Color.Transparent,
        start / size.height to Color.Transparent,
        end / size.height to color,
        1f to color,
    )
}

@Composable
internal fun StatusChip(status: DemoStatus, modifier: Modifier = Modifier) {
    val label = when (status) {
        DemoStatus.KnownIssue -> stringResource(R.string.samples_chip_preview)
        DemoStatus.ComingSoon -> stringResource(R.string.samples_chip_soon)
        // Release builds draw no chip at all for InReview — see IN_REVIEW_BADGE_VISIBLE.
        DemoStatus.InReview ->
            if (IN_REVIEW_BADGE_VISIBLE) stringResource(R.string.samples_chip_in_review) else return
        DemoStatus.Working -> return
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
        border = BorderStroke(SceneViewTokens.Home.cardOutlineWidth, outlineSubtle()),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SceneViewTokens.Space.sm,
                vertical = SceneViewTokens.Home.badgePaddingVertical,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SceneViewTokens.Home.badgeIcon),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = Int.MAX_VALUE,
            )
        }
    }
}

/** `outline-subtle` for the current scheme (`DESIGN.md` Borders). */
@Composable
internal fun outlineSubtle(): Color =
    if (MaterialTheme.demoDarkTheme) SceneViewTokens.HomeColor.outlineSubtleDark
    else SceneViewTokens.HomeColor.outlineSubtleLight

/** `surface-container-high` as `DESIGN.md` defines it — chip + icon-tile fill. */
@Composable
internal fun chipBackground(): Color =
    if (MaterialTheme.demoDarkTheme) SceneViewTokens.HomeColor.chipBackgroundDark
    else SceneViewTokens.HomeColor.chipBackgroundLight

/**
 * The stage field of a stage that is **embedded in a card** — the home hero, a card's
 * preview art.
 *
 * `stage-background` (#0B0F16) is the viewer's clear colour, and a full-screen stage
 * keeps it. Painted inside a card it is a different job: measured on iOS first, the home
 * hero came out at **1.014:1** against the dark page, because the stage colour is drawn
 * *over* the card fill and no surface token underneath can rescue it. The card is then
 * the same colour as the page, whatever role it was given.
 *
 * So an embedded stage takes the elevated container tone in dark (1.32:1 against the
 * page) and keeps #0B0F16 in light, where the near-black field against a white page was
 * never the problem. Full-screen stages are untouched.
 */
@Composable
internal fun heroField(): Color =
    if (MaterialTheme.demoDarkTheme) SceneViewTokens.HomeColor.heroFieldEmbeddedDark
    else SceneViewTokens.HomeColor.heroField
