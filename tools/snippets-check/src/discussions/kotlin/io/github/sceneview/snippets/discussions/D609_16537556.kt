package io.github.sceneview.snippets.discussions.d609c16537556

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView

// region snippet
@Composable
fun Discussion609_16537556() {
    var torchOn by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            // Recomposing with a new value reconfigures the running session
            flashMode = if (torchOn) Config.FlashMode.TORCH else Config.FlashMode.OFF
        )
        Button(
            onClick = { torchOn = !torchOn },
            modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp)
        ) {
            Text(if (torchOn) "Torch off" else "Torch on")
        }
    }
}
// endregion
