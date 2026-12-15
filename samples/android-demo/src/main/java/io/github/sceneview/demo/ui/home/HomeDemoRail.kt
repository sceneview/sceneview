package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.previewPainter

/** A separate root bottom-bar slot: a drag here can never reach the SceneView surface. */
@Composable
internal fun HomeDemoRail(
    catalogue: HomeDemoCatalogue,
    onDemoClick: (String) -> Unit,
    onSamples: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    Column(
        modifier.fillMaxWidth().height(114.dp)
            .background(if (dark) Color(0xFF191F2A).copy(alpha = 0.78f) else Color(0xFFF7F5F1).copy(alpha = 0.88f))
            .testTag("home-demo-rail"),
    ) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().height(24.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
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
            Text(
                stringResource(R.string.home_rail_browse),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.clickable(role = Role.Button, onClick = onSamples)
                    .padding(start = 8.dp).testTag("home-rail-browse"),
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.height(84.dp),
        ) {
            items(catalogue.demos, key = { it.id }) { demo ->
                HomeDemoRailCard(demo, dark, onClick = { onDemoClick(demo.id) })
            }
            if (catalogue.moreCount > 0) {
                item(key = "more") {
                    Box(
                        Modifier.size(138.dp, 84.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable(role = Role.Button, onClick = onSamples)
                            .padding(10.dp).testTag("home-rail-more"),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            pluralStringResource(R.plurals.home_rail_more, catalogue.moreCount, catalogue.moreCount),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDemoRailCard(demo: DemoEntry, dark: Boolean, onClick: () -> Unit) {
    // Let the captions set the width in the horizontally scrolling row, independent of the preview.
    Box(
        Modifier.widthIn(min = 138.dp).height(84.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("home-rail-${demo.id}"),
    ) {
        demo.previewPainter(dark)?.let { painter ->
            Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        Box(Modifier.matchParentSize().drawWithCache {
            val gradient = Brush.verticalGradient(
                0f to Color.Transparent,
                0.32f to Color.Transparent,
                1f to Color(0xFF080A0E).copy(alpha = 0.82f),
                endY = size.height,
            )
            onDrawBehind { drawRect(gradient) }
        })
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(
                stringResource(demo.titleRes), color = Color.White,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false,
            )
            val subtitle = when (demo.id) {
                "cosmos" -> R.string.home_rail_cosmos_subtitle
                "materials" -> R.string.home_rail_materials_subtitle
                "rolling-balls", "matter" -> R.string.home_rail_physics_subtitle
                "lighting" -> R.string.home_rail_lighting_subtitle
                else -> if (demo.generates3d()) R.string.home_rail_ai_subtitle else demo.subtitleRes
            }
            Text(
                stringResource(subtitle), color = Color.White,
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
