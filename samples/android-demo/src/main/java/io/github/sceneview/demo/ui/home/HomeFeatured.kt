package io.github.sceneview.demo.ui.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.previewPainter
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.pressScale
import kotlin.math.abs

/**
 * One page of the Showcase's featured pager.
 *
 * [WhatsNew] is not a demo: it is the "What's new in 4.x" entry the maintainer
 * asked for at the top of the Showcase (#3566). Modelling it as a page rather
 * than as one more full-span card in the grid keeps the promise the grid makes —
 * the grid is demos — and puts the answer to "which feature can I test?" in the
 * one slot the eye already lands on.
 */
sealed interface FeaturedPage {
    /** Stable pager key. */
    val key: String

    /**
     * A demo, opened by tapping the page.
     *
     * [heroArt] overrides the demo's grid capture for pages that have bespoke
     * editorial artwork. The Model Viewer page no longer passes one: it is the window
     * onto the live stage (#3948). Its old artwork, `preview_hero_model_viewer`, drew the
     * CC-BY-NC Damaged Helmet and was removed unused (#4951).
     *
     * [titleRes] overrides the demo's catalogue title on its page. The flagship passes the
     * screen it opens, "Model Viewer" (#4622): titled "Models", its page read as a section
     * and the Model Viewer was never seen on the home.
     */
    data class Demo(
        val entry: DemoEntry,
        @DrawableRes val heroArt: Int? = null,
        @StringRes val titleRes: Int? = null,
    ) : FeaturedPage {
        override val key: String get() = keyFor(entry.id)

        companion object {
            /** The pager key a demo page carries — the handle the live hero is matched on. */
            fun keyFor(demoId: String): String = "demo-$demoId"
        }
    }

    /**
     * "New in [version] — [count] samples". Opens the What's new sheet.
     * Only ever built when [count] is greater than zero — an empty
     * "nothing changed" page is worse than no page.
     */
    data class WhatsNew(val version: String, val count: Int) : FeaturedPage {
        override val key: String get() = "whats-new"
    }
}

/** Test tags for the featured pager. */
object FeaturedTestTags {
    const val PAGER = "home-featured-pager"
    const val INDICATOR = "home-featured-indicator"
}

/**
 * The Showcase's featured banner — now a **horizontal pager** (#3567).
 *
 * It has always looked like a carousel: full-bleed image, scrim, display title,
 * "Open" pill — the exact shape every store app uses for a swipeable featured
 * row. It had no horizontal gesture, no second page and no indicator, so the
 * affordance the layout promised was not there and one slot out of 51 demos was
 * permanently spent on the same card.
 *
 * Each page keeps the hero's visual contract unchanged (design spec §2):
 * `radius-xl` clip, media cropped to fill, a vertical scrim from transparent at
 * 50 % to `stage-scrim-end`, bottom-left copy — `type-display` title,
 * `type-body` subtitle at 80 % white, one 44 dp pill. Light: `shadow-md`; dark:
 * 1 dp `outline-subtle`. Pages stay dark in both themes by design, which is why
 * their text colours are fixed [SceneViewTokens.HomeColor] tokens rather than
 * `colorScheme` roles.
 *
 * The whole pager is one grid item, so the Showcase's vertical scroll is
 * untouched; each page is one merged semantics node, so a screen reader
 * announces a page rather than four fragments.
 *
 * The first page is a **window, not a card** (#3948, #3949): the flagship demo's
 * page draws no field, no still and no shadow — only its scrim, copy and pill — over
 * the live flight [HomeScreen] keeps composed *under* the grid. The scene is not this
 * page's child, so neither the grid recycling this item nor the pager recycling the
 * page can dispose it; it does not flash on the way back because nothing reloads.
 */
@Composable
fun HomeFeaturedPager(
    pages: List<FeaturedPage>,
    height: Dp,
    onDemoClick: (String) -> Unit,
    onWhatsNewClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Hoisted by [HomeScreen] (#3949): this pager lives in a lazy item, and a state
     * remembered here left with the item — scroll past the band, come back, page one
     * again. Owned by the screen it keeps the page the user chose.
     */
    pagerState: PagerState = rememberPagerState(pageCount = { pages.size }),
) {
    if (pages.isEmpty()) return
    val windowKey = FeaturedPage.Demo.keyFor(HERO_DEMO_ID)
    Box(modifier = modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = SceneViewTokens.Space.md,
            key = { pages[it].key },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(FeaturedTestTags.PAGER),
        ) { index ->
            val pageOffset = abs(pagerState.getOffsetDistanceInPages(index)).coerceIn(0f, 1f)
            when (val page = pages[index]) {
                is FeaturedPage.Demo -> {
                    val isWindow = page.key == windowKey
                    FeaturedCard(
                        height = height,
                        eyebrow = stringResource(categoryDisplayNameRes(page.entry.category)),
                        liveStageBadge = isWindow,
                        title = stringResource(page.titleRes ?: page.entry.titleRes),
                        subtitle = stringResource(page.entry.subtitleRes),
                        actionLabel = stringResource(R.string.home_hero_open),
                        media = if (isWindow) {
                            null
                        } else {
                            // The band is the dark stage in both themes, so its pages take the
                            // dark capture: a light-theme still put the white copy on pale wood
                            // (Rolling Balls, #4622).
                            page.heroArt?.let { painterResource(it) } ?: page.entry.previewPainter(dark = true)
                        },
                        onClick = { onDemoClick(page.entry.id) },
                        window = isWindow,
                        pageOffset = if (isWindow) 0f else pageOffset,
                    )
                }
                is FeaturedPage.WhatsNew -> FeaturedCard(
                    height = height,
                    eyebrow = page.version,
                    liveStageBadge = false,
                    title = stringResource(R.string.home_featured_whats_new_title, page.version),
                    subtitle = pluralStringResource(
                        R.plurals.home_featured_whats_new_subtitle,
                        page.count,
                        page.count,
                    ),
                    actionLabel = stringResource(R.string.home_featured_whats_new_action),
                    media = null,
                    glyph = true,
                    onClick = onWhatsNewClick,
                    pageOffset = pageOffset,
                )
            }
        }
        if (pages.size > 1) {
            PageIndicator(
                count = pages.size,
                selected = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(SceneViewTokens.Home.heroPadding)
                    .testTag(FeaturedTestTags.INDICATOR),
            )
        }
    }
}

/**
 * One featured page. [media] is the demo's own capture — the same
 * `preview_<id>_{light,dark}.webp` pair the grid cards use, so adding a featured
 * entry needs no new artwork. When it is absent the page falls back to the flat
 * `hero-field` stage colour, optionally carrying [glyph] — which is what the
 * What's new page uses, deliberately, so it does not masquerade as a demo.
 *
 * A [window] page draws no field, no still, no scrim, no shadow, no outline and no
 * rounded corners, and does not shrink under the thumb: it is copy over the live stage
 * behind the grid, and a card that scaled would slide against a scene that does not.
 * The legibility scrim is the stage's own, painted full-bleed under the whole band
 * (see `HomeHeroStage`), so no card edge cuts through the landscape.
 */
@Composable
private fun FeaturedCard(
    height: Dp,
    eyebrow: String,
    liveStageBadge: Boolean,
    title: String,
    subtitle: String,
    actionLabel: String,
    media: Painter?,
    onClick: () -> Unit,
    glyph: Boolean = false,
    window: Boolean = false,
    pageOffset: Float = 0f,
) {
    val dark = isSystemInDarkTheme()
    val colors = SceneViewTokens.HomeColor
    val home = SceneViewTokens.Home
    val interaction = remember { MutableInteractionSource() }
    val scale = 1f - 0.035f * pageOffset
    val cardAlpha = 1f - 0.18f * pageOffset
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                if (!window && pageOffset > 0f) {
                    scaleX = scale
                    scaleY = scale
                    alpha = cardAlpha
                }
            }
            .semantics(mergeDescendants = true) {}
            .then(if (window) Modifier else Modifier.pressScale(interaction))
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            ),
        shape = if (window) RectangleShape else RoundedCornerShape(SceneViewTokens.Radius.xl),
        color = if (window) Color.Transparent else heroField(),
        shadowElevation = if (dark || window) 0.dp else SceneViewTokens.Elevation.md,
        border = if (!window) BorderStroke(1.dp, Color(0x38FFFFFF)) else null,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (media != null) {
                Image(
                    painter = media,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (!window) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.32f to Color.Transparent,
                                0.72f to Color(0x990B0F17),
                                1f to Color(0xE80B0F17),
                            ),
                        ),
                )
            }
            if (glyph) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = colors.heroSubtitle,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(home.heroPadding)
                        .size(featuredGlyphSize),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(home.heroPadding),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                // Over-Media smoked-glass category badge for clear editorial hierarchy.
                Row(
                    modifier = Modifier
                        .background(Color(0xB8121419), CircleShape)
                        .border(1.dp, Color(0x4DFFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (liveStageBadge) Color(0xFF34D399) else Color(0xFF6EA8FF)),
                    )
                    Text(
                        text = eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xEBFFFFFF),
                    )
                }
                Text(
                    text = title,
                    style = SceneViewTokens.Type.display,
                    color = colors.heroTitle,
                )
                Text(
                    text = subtitle,
                    style = SceneViewTokens.Type.body,
                    color = colors.heroSubtitle,
                    maxLines = 2,
                    modifier = Modifier.widthIn(max = home.heroSubtitleMaxWidth),
                )
                Surface(
                    modifier = Modifier
                        .padding(top = SceneViewTokens.Space.xs)
                        .height(home.heroPillHeight),
                    shape = RoundedCornerShape(SceneViewTokens.Radius.full),
                    color = colors.heroPillBackground,
                    contentColor = colors.heroPillText,
                ) {
                    // Label then arrow (#4622): a bare "Open" over the live stage read as a
                    // caption. The arrow is decorative — the page is one merged button node.
                    Row(
                        modifier = Modifier.padding(horizontal = home.heroPillPaddingHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(home.heroPillIconGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = actionLabel,
                            style = SceneViewTokens.Type.body,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.heroPillText,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = colors.heroPillText,
                            modifier = Modifier.size(home.heroPillIconSize),
                        )
                    }
                }
            }
        }
    }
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
)

/** 28 dp — the What's new page's corner glyph, matched to `type-display`'s cap height. */
private val featuredGlyphSize = 28.dp

/** Dot diameter and gap for [PageIndicator] — the carousel convention, unscaled. */
private val indicatorDot = 6.dp

/**
 * Smoked-glass capsule page indicator over the scrim, bottom-right, with an animated expanding
 * active capsule so it reads crisply over any 3D capture in light or dark mode.
 */
@Composable
private fun PageIndicator(count: Int, selected: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color(0xA6121419), CircleShape)
            .border(1.dp, Color(0x45FFFFFF), CircleShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val isSelected = index == selected
            val width by animateDpAsState(
                targetValue = if (isSelected) 18.dp else indicatorDot,
                label = "indicator-width",
            )
            Box(
                modifier = Modifier
                    .height(indicatorDot)
                    .width(width)
                    .background(
                        color = if (isSelected) Color(0xFF6EA8FF) else Color(0x73FFFFFF),
                        shape = CircleShape,
                    ),
            )
        }
    }
}
