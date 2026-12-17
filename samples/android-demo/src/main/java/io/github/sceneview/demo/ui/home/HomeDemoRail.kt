package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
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
import io.github.sceneview.demo.theme.demoColorScheme
import io.github.sceneview.demo.theme.demoDarkTheme
import kotlin.math.ceil

private val RailInset = 14.dp
private val CardSpacing = 10.dp
private val CardPeek = 24.dp
private val CardHeight = 84.dp
private val CardPadding = 8.dp

private val DemoEntry.railSubtitleRes: Int
    get() = when (id) {
        "cosmos" -> R.string.home_rail_cosmos_subtitle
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
    for (demo in demos) {
        widest = maxOf(
            widest,
            measurer.measure(stringResource(demo.titleRes), titleStyle, softWrap = false).size.width,
            measurer.measure(stringResource(demo.railSubtitleRes), subtitleStyle, softWrap = false).size.width,
        )
    }
    return with(LocalDensity.current) {
        // The third card starts after two gaps. Round down only after reserving the full peek.
        val available = railWidthPx - RailInset.roundToPx() -
            2 * CardSpacing.roundToPx() - ceil(CardPeek.toPx()).toInt()
        val preferred = (widest + 2 * CardPadding.roundToPx()).toDp().coerceIn(138.dp, 240.dp)
        preferred.coerceAtMost((available / 2).coerceAtLeast(1).toDp())
    }
}

private val LightRail = Color(0xFFF7F5F1).copy(alpha = 0.88f)
private val DarkRail = Color(0xFF191F2A).copy(alpha = 0.78f)

@Composable
private fun railBackground(dark: Boolean): Color {
    val fraction = LocalHomeChromeFade.current?.value ?: return if (dark) DarkRail else LightRail
    // Include the Scaffold behind the translucent rail so its theme release cannot flash through.
    return lerp(
        LightRail.compositeOver(demoColorScheme(false).background),
        DarkRail.compositeOver(demoColorScheme(true).background),
        fraction,
    )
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
    val rail = railBackground(dark)
    Column(
        modifier.fillMaxWidth().heightIn(min = 114.dp)
            .background(rail)
            .testTag("home-demo-rail"),
    ) {
        HorizontalDivider(thickness = 1.dp, color = homeChromeColor { it.outlineVariant })
        Row(
            Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = RailInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(R.plurals.home_rail_explore, catalogue.totalCount, catalogue.totalCount),
                color = homeChromeContentColor(rail) { it.onSurfaceVariant },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.home_rail_browse),
                color = homeChromeContentColor(rail) { it.primary },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(role = Role.Button, onClick = onSamples)
                    .padding(start = 8.dp).testTag("home-rail-browse"),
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
                        val surface = homeChromeColor { it.surfaceContainer }
                        Box(
                            Modifier.size(cardWidth, CardHeight).clip(RoundedCornerShape(14.dp))
                                .background(surface)
                                .clickable(role = Role.Button, onClick = onSamples)
                                .testTag("home-rail-more").padding(CardPadding),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                moreLabel,
                                color = homeChromeContentColor(surface) { it.primary },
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
    Box(
        Modifier.size(cardWidth, CardHeight).clip(RoundedCornerShape(14.dp))
            .background(homeChromeColor { it.surfaceContainer })
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home-rail-${demo.id}"),
    ) {
        demo.previewPainter(dark)?.let { painter ->
            Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        val titleStyle = MaterialTheme.typography.labelMedium
        val subtitleStyle = MaterialTheme.typography.labelSmall
        val titleLines = with(LocalDensity.current) {
            val threeLines = 2 * titleStyle.lineHeight.roundToPx() + subtitleStyle.lineHeight.roundToPx()
            if (threeLines <= CardHeight.roundToPx() - CardPadding.roundToPx()) 2 else 1
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .testTag("home-rail-${demo.id}-gradient")
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF080A0E).copy(alpha = 0.82f))),
                )
                .padding(start = CardPadding, end = CardPadding, bottom = CardPadding),
        ) {
            // Keep the original 15 dp of fade above a default-size title. Measure labels first
            // so only this space shrinks when the text grows or wraps.
            Spacer(Modifier.weight(1f, fill = false).height(15.dp))
            Text(
                stringResource(demo.titleRes), color = Color.White,
                style = titleStyle, fontWeight = FontWeight.Bold,
                maxLines = titleLines, overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(demo.railSubtitleRes), color = Color.White,
                style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
