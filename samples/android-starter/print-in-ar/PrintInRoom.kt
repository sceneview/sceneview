package io.github.sceneview.sample.print

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementSize

@Composable
fun rememberPrintPlacement() = remember {
    AutoPlacementState().apply {
        allowsScaling = false
        estimatedFallbackMillis = null
    }
}

@Composable
fun PrintInRoom(
    file: String,
    state: AutoPlacementState = rememberPrintPlacement(),
) {
    key(file) {
        AutoPlacementScene(
            file, state = state,
            size = PlacementSize.RealWorld,
        )
    }
}
