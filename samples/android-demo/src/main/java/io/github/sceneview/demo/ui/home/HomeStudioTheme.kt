package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A theme request, an accepted Filament frame and a TextureView update are separate events. */
internal class HomeStudioTheme {
    var renderedDark: Boolean? = null
        private set
    private var presentedDark by mutableStateOf<Boolean?>(null)

    // Keep the floor, fog and sky with the old HDR until its replacement (or fallback) is ready.
    fun studioDark(requestedDark: Boolean, lightingReady: Boolean): Boolean =
        if (lightingReady) requestedDark else presentedDark ?: requestedDark

    // A poster follows Compose immediately. A parked texture cannot hold another tab's theme.
    fun chromeDark(requestedDark: Boolean, liveHome: Boolean): Boolean =
        if (liveHome) presentedDark ?: requestedDark else requestedDark

    fun onFrame(dark: Boolean) {
        renderedDark = dark
    }

    fun onTextureUpdated() {
        presentedDark = renderedDark
    }

    fun clear() {
        renderedDark = null
        presentedDark = null
    }
}
