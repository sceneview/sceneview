@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.demos.internal.meshyCaptureFrame
import io.github.sceneview.demo.ui.ConnectedChoiceRow

@Composable
internal fun MeshyCreditCard() {
    Surface(shape = CircleShape, color = Color(0x940E1016), contentColor = Color(0xFFF7F5F1),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
        Text(stringResource(R.string.demo_meshy_voyage_credit), modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** Cosmos's measured bottom band: status over selector, with the dock below both. */
@Composable
internal fun MeshyControls(status: String, focus: Int, canFocus: Boolean, onFocus: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(color = Color(0xCC0E1016), contentColor = Color(0xFFF7F5F1), shape = CircleShape) {
            Text(status, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        if (canFocus) Surface(shape = CircleShape, color = Color(0xCC121419),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
            ConnectedChoiceRow(options = listOf(0, 1, 2), selected = focus,
                onSelect = onFocus, label = { stringResource(listOf(
                    R.string.demo_meshy_voyage_focus_explorer,
                    R.string.demo_meshy_voyage_focus_beacon,
                    R.string.demo_meshy_voyage_focus_rover,
                )[it]) },
                fillWidth = false, colors = ToggleButtonDefaults.colors(
                    containerColor = Color.Transparent, contentColor = Color(0xFFF7F5F1),
                    checkedContainerColor = Color(0xFF7AD7FF), checkedContentColor = Color(0xFF07090F)))
        }
    }
}

/** One caption in a centred 9:16 frame, clear of the top 12% and bottom 18% social chrome. */
@Composable
internal fun MeshyCaptureCaption(seconds: Float, sinceLanding: Float, cardStart: Float, forceCard: Boolean) {
    val card = forceCard || MeshyVoyage.showCard(sinceLanding, cardStart)
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Surface(shape = CircleShape, color = Color(0x940E1016), contentColor = Color(0xFFF7F5F1),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
                Text(stringResource(if (card) R.string.demo_meshy_voyage_credit
                    else MeshyVoyage.captionRes(seconds, sinceLanding)),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    style = if (card) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    maxLines = 1, textAlign = TextAlign.Center)
            }
        },
    ) { measurables, constraints ->
        // The capture stage fills the edge-to-edge window. Measure and place in its pixels.
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val frame = meshyCaptureFrame(width, height)
        val caption = measurables.single().measure(
            Constraints(maxWidth = frame.width, maxHeight = (frame.safeBottom - frame.safeTop).coerceAtLeast(0))
        )
        layout(width, height) {
            caption.place((width - caption.width) / 2, frame.safeBottom - caption.height)
        }
    }
}
