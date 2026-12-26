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
import io.github.sceneview.demo.demos.internal.MeshyCaptureFrame
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import kotlin.math.roundToInt

@Composable
internal fun MeshyCreditCard() {
    Surface(shape = CircleShape, color = Color(0x940E1016), contentColor = Atelier.Surface,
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
        Surface(color = Color(0xCC0E1016), contentColor = Atelier.Surface, shape = CircleShape) {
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
                    containerColor = Color.Transparent, contentColor = Atelier.Surface,
                    checkedContainerColor = Color(0xFF7AD7FF), checkedContentColor = Color(0xFF07090F)))
        }
    }
}

/** One caption centred at the capture frame's safe-area height. */
@Composable
internal fun MeshyCaptureCaption(frame: MeshyCaptureFrame, caption: Int, card: Boolean) {
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Surface(shape = CircleShape, color = Color(0x940E1016), contentColor = Atelier.Surface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
                Text(stringResource(caption),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    style = if (card) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    maxLines = 1, textAlign = TextAlign.Center)
            }
        },
    ) { measurables, constraints ->
        val caption = measurables.single().measure(Constraints(maxWidth = frame.width, maxHeight = frame.height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            caption.place(
                (frame.x(0.5f) - caption.width / 2f).roundToInt(),
                (frame.y(MeshyVoyage.CAPTION_Y) - caption.height / 2f).roundToInt(),
            )
        }
    }
}
