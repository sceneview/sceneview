package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Home alone publishes its sheets to the root, whose bottom bar lives outside the scene. */
internal class HomeChromeState {
    var viewerSheetOpen by mutableStateOf(false)
    var settingsSheetOpen by mutableStateOf(false)
}

internal val LocalHomeChromeState = staticCompositionLocalOf<HomeChromeState?> { null }

@Composable
internal fun PublishHomeViewerSheet(open: Boolean) {
    val state = LocalHomeChromeState.current ?: return
    SideEffect { state.viewerSheetOpen = open }
    DisposableEffect(state) { onDispose { state.viewerSheetOpen = false } }
}

@Composable
internal fun PublishHomeSettingsSheet(open: Boolean) {
    val state = LocalHomeChromeState.current ?: return
    SideEffect { state.settingsSheetOpen = open }
    DisposableEffect(state) { onDispose { state.settingsSheetOpen = false } }
}
