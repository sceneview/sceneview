@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.home.rememberHomeViewerMotion

/** Viewer panels share the same opaque sheet and Home dismissal gesture. */
@Composable
internal fun ViewerModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Material applies its outer modifier before draggableAnchors moves the surface.
    // Observe both slots inside that offset, leaving the scrim free to receive taps.
    val motion = rememberHomeViewerMotion(sheetState)
    val observer = motion?.modifier ?: Modifier
    DemoModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = if (motion == null) modifier else modifier.onSizeChanged { motion.size = it },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = SceneViewTokens.Radius.xl, topEnd = SceneViewTokens.Radius.xl),
        scrimColor = scrimColor,
        dragHandle = {
            // Wrap the handle at its own size: Material makes this slot clickable, and a
            // full-width wrapper would turn the whole handle band into a dismiss target.
            Box(observer) { BottomSheetDefaults.DragHandle() }
        },
    ) {
        Column(observer.fillMaxWidth(), content = content)
    }
}
