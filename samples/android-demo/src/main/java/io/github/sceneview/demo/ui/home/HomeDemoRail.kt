package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.previewPainter
import io.github.sceneview.demo.theme.demoDarkTheme
import kotlin.math.ceil

private val RailInset = 14.dp
private val CardSpacing = 10.dp
private val CardPeek = 24.dp
private val CardHeight = 84.dp
private val CardPadding = 8.dp
private val RailTitleLift = 6.dp

/** How far the rail's rounded top covers the scene. Home's dock rests above it. */
internal val HomeRailLap = 24.dp

/** From this text size a card holds two lines: the whole title is worth more than half of each label. */
private const val TITLE_ONLY_FONT_SCALE = 1.5f

@Composable
private fun railShowsSubtitles(): Boolean = LocalDensity.current.fontScale < TITLE_ONLY_FONT_SCALE

private val DemoEntry.railSubtitleRes: Int
    get() = when (id) {
        "cosmos" -> R.string.home_rail_cosmos_subtitle
        "camera-path" -> R.string.home_rail_drone_subtitle
        "rolling-balls", "matter" -> R.string.home_rail_physics_subtitle
        "lighting" -> R.string.home_rail_lighting_subtitle
        "product-page" -> R.string.home_rail_product_subtitle
        else -> if (generates3d()) R.string.home_rail_ai_subtitle else subtitleRes
    }

@Composable
private fun railCardWidth(demos: List<DemoEntry>, moreLabel: String?, railWidthPx: Int): Dp {
    val measurer = rememberTextMeasurer(cacheSize = demos.size * 2 + 1)
    val titleStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    val subtitleStyle = MaterialTheme.typography.labelSmall
    var widest = moreLabel?.let { measurer.measure(it, titleStyle, softWrap = false).size.width } ?: 0
    val subtitles = railShowsSubtitles()
    for (demo in demos) {
        widest = maxOf(widest, measurer.measure(stringResource(demo.titleRes), titleStyle, softWrap = false).size.width)
        if (subtitles) {
            val subtitle = stringResource(demo.railSubtitleRes)
            widest = maxOf(widest, measurer.measure(subtitle, subtitleStyle, softWrap = false).size.width)
        }
    }
    return with(LocalDensity.current) {
        val preferred = (widest + 2 * CardPadding.roundToPx()).toDp().coerceIn(138.dp, 240.dp)
        // At large sizes even a single word can be wider than half the rail.
        if (!subtitles) {
            val oneCard = railWidthPx - 2 * RailInset.roundToPx()
            return@with preferred.coerceAtMost(oneCard.coerceAtLeast(1).toDp())
        }
        // The third card starts after two gaps. Round down only after reserving the full peek.
        val available = railWidthPx - RailInset.roundToPx() -
            2 * CardSpacing.roundToPx() - ceil(CardPeek.toPx()).toInt()
        preferred.coerceAtMost((available / 2).coerceAtLeast(1).toDp())
    }
}

/**
 * The rail's ground: a sheet whose rounded top laps over the scene. Drawn above the rail's own
 * bounds, so the scene keeps its size, its framing and its launch poster.
 */
private fun Modifier.railSheet(ground: Color, edge: Color): Modifier = drawBehind {
    val lap = HomeRailLap.toPx()
    val line = 1.dp.toPx()
    val corner = CornerRadius(lap)
    // Taller than the rail by its radius: the bottom corners fall outside, under the clip.
    clipRect(top = -lap) {
        drawRoundRect(edge, Offset(0f, -lap), Size(size.width, size.height + 2 * lap), corner)
        drawRoundRect(ground, Offset(0f, line - lap), Size(size.width, size.height + 2 * lap), corner)
    }
}

/** A separate root bottom-bar slot: a drag here can never reach the SceneView surface. */
@Composable
internal fun HomeDemoRail(
    catalogue: HomeDemoCatalogue,
    onDemoClick: (String) -> Unit,
    onSamples: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.demoDarkTheme
    Column(
        modifier.fillMaxWidth().heightIn(min = 114.dp)
            .railSheet(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.outlineVariant)
            .testTag("home-demo-rail"),
    ) {
        Row(
            Modifier.fillMaxWidth().offset(y = -RailTitleLift).heightIn(min = 25.dp).padding(horizontal = RailInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(R.plurals.home_rail_explore, catalogue.totalCount, catalogue.totalCount),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val moreLabel = if (catalogue.moreCount > 0) {
            pluralStringResource(R.plurals.home_rail_more, catalogue.moreCount, catalogue.moreCount)
        } else null
        BoxWithConstraints(Modifier.fillMaxWidth().height(CardHeight)) {
            val cardWidth = railCardWidth(catalogue.demos, moreLabel, constraints.maxWidth)
            LazyRow(
                contentPadding = PaddingValues(horizontal = RailInset),
                horizontalArrangement = Arrangement.spacedBy(CardSpacing),
            ) {
                items(catalogue.demos, key = { it.id }) { demo ->
                    HomeDemoRailCard(demo, dark, cardWidth, onClick = { onDemoClick(demo.id) })
                }
                if (moreLabel != null) {
                    item(key = "more") {
                        val cardShape = RoundedCornerShape(14.dp)
                        Box(
                            Modifier.size(cardWidth, CardHeight).clip(cardShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), cardShape)
                                .clickable(role = Role.Button, onClick = onSamples)
                                .testTag("home-rail-more").padding(CardPadding),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                moreLabel,
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDemoRailCard(demo: DemoEntry, dark: Boolean, cardWidth: Dp, onClick: () -> Unit) {
    val cardShape = RoundedCornerShape(14.dp)
    val rimColor = if (dark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    Box(
        Modifier.size(cardWidth, CardHeight).clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home-rail-${demo.id}"),
    ) {
        demo.previewPainter(dark)?.let { painter ->
            Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        val titleStyle = MaterialTheme.typography.labelMedium
        val subtitleStyle = MaterialTheme.typography.labelSmall
        val showSubtitle = railShowsSubtitles()
        val titleLines = if (!showSubtitle) 2 else with(LocalDensity.current) {
            val threeLines = 2 * titleStyle.lineHeight.roundToPx() + subtitleStyle.lineHeight.roundToPx()
            if (threeLines <= CardHeight.roundToPx() - CardPadding.roundToPx()) 2 else 1
        }
        val ink = Color(0xFF080A0E)
        val titleGround = ink.copy(alpha = 0.60f)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .testTag("home-rail-${demo.id}-gradient"),
        ) {
            // Only the fade may shrink. Even on a white preview the first line starts on
            // 60% ink, wherever the measured labels put it.
            Spacer(
                Modifier.weight(1f, fill = false).height(15.dp).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, titleGround))),
            )
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(titleGround, ink.copy(alpha = 0.86f))))
                    .padding(start = CardPadding, end = CardPadding, bottom = CardPadding),
            ) {
                Text(
                    stringResource(demo.titleRes), color = Color.White,
                    style = titleStyle, fontWeight = FontWeight.Bold,
                    maxLines = titleLines, overflow = TextOverflow.Ellipsis,
                )
                if (showSubtitle) {
                    Text(
                        stringResource(demo.railSubtitleRes), color = Color.White.copy(alpha = 0.9f),
                        style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(Modifier.matchParentSize().border(1.dp, rimColor, cardShape))
    }
}
