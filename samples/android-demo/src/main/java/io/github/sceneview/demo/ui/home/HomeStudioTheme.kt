package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Allow for triple buffering. TextureView can skip buffers, so count submissions, not callbacks.
private const val THEME_SWITCH_FRAMES = 3

/** A theme request, an accepted Filament frame and a TextureView update are separate events. */
internal class HomeStudioTheme {
    private var submittedDark: Boolean? = null
    private var framesRemaining = 0
    var bufferDark: Boolean? = null
        private set
    private var presentedDark by mutableStateOf<Boolean?>(null)

    // Keep the floor, fog and sky with the old HDR until its replacement (or fallback) is ready.
    fun studioDark(requestedDark: Boolean, lightingReady: Boolean): Boolean =
        if (lightingReady) requestedDark else presentedDark ?: requestedDark

    // A poster follows Compose immediately. A parked texture cannot hold another tab's theme.
    fun chromeDark(requestedDark: Boolean, liveHome: Boolean): Boolean =
        if (liveHome) presentedDark ?: requestedDark else requestedDark

    /** Returns true while the on-demand renderer needs to keep submitting frames. */
    fun onFrame(dark: Boolean): Boolean {
        if (submittedDark == null) {
            // A fresh surface has no previous palette to drain.
            bufferDark = dark
        } else if (dark != submittedDark) {
            bufferDark = null
            framesRemaining = THEME_SWITCH_FRAMES
        }
        submittedDark = dark
        if (framesRemaining > 0) framesRemaining--
        return framesRemaining > 0
    }

    fun onTextureUpdated() {
        // Even after the last submission, a synchronous pause snapshot can still see old pixels
        // until TextureView actually acquires a buffer.
        if (framesRemaining == 0) bufferDark = submittedDark
    }

    fun onPresented() {
        presentedDark = bufferDark ?: return
    }

    fun clear() {
        submittedDark = null
        framesRemaining = 0
        bufferDark = null
        presentedDark = null
    }
}
