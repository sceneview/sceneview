package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Allow for a slow showroom frame and a queued texture update on the Pixel 4a.
// Only a stalled TextureView should need this fallback.
internal const val CHROME_SWITCH_TIMEOUT_MS = 250L

// A poster must never label a stale buffer: allow for triple buffering, and TextureView can skip
// buffers, so count submissions, not callbacks.
private const val BUFFER_DRAIN_FRAMES = 3

/**
 * A theme request, an accepted Filament frame and a TextureView update are separate events.
 *
 * - The studio keeps the palette it last rendered until its lighting for the new theme is ready.
 * - Live chrome colours start fading on submission. The theme switches on the first texture update.
 * - A poster is captured only once the buffer queue has drained to the new palette.
 */
internal class HomeStudioTheme {
    private var requestedDark: Boolean? = null
    private var submittedDark: Boolean? = null
    private var framesInPalette = 0
    private var switches = 0
    var bufferDark: Boolean? = null
        private set
    private var shownDark by mutableStateOf<Boolean?>(null)

    /** The switch waiting for a texture update; [HomeChromeTheme] times it out. */
    var pendingSwitch by mutableStateOf<Int?>(null)
        private set

    // Only an accepted switch can lead the released theme. Cancelling it retargets the
    // fade to the shown palette, even while the old lighting still produces frames.
    val fadeTargetDark: Boolean?
        get() = if (pendingSwitch != null) submittedDark else shownDark

    // A request can reverse while the old HDR is still rendering, before another frame arrives.
    fun onRequest(dark: Boolean) {
        requestedDark = dark
        if (dark != submittedDark) pendingSwitch = null
    }

    // Keep the floor, fog and sky in the palette the studio last rendered, with the old HDR,
    // until its replacement (or fallback) is ready.
    fun studioDark(requestedDark: Boolean, lightingReady: Boolean): Boolean =
        if (lightingReady) requestedDark else submittedDark ?: requestedDark

    // A poster follows Compose immediately. A parked texture cannot hold another tab's theme.
    fun chromeDark(requestedDark: Boolean, liveHome: Boolean): Boolean =
        if (liveHome) shownDark ?: requestedDark else requestedDark

    /**
     * Called for every frame Filament accepted, with the palette it was rendered in. Returns true
     * while the on-demand renderer needs to keep submitting frames.
     */
    fun onFrame(dark: Boolean): Boolean {
        if (submittedDark == null) {
            // A fresh surface has no previous palette to drain or to hold the chrome on.
            submittedDark = dark
            bufferDark = dark
            framesInPalette = BUFFER_DRAIN_FRAMES
            showSubmittedPalette()
            return false
        }
        if (dark != submittedDark) {
            submittedDark = dark
            bufferDark = null
            framesInPalette = 0
            pendingSwitch = null
        }
        // Arm once, even if several submissions precede the next texture update. After a
        // reversal, ignore frames in the cancelled palette while the lighting catches up.
        val matchesRequest = requestedDark == null || requestedDark == dark
        if (matchesRequest && shownDark != dark && pendingSwitch == null) {
            switches++
            pendingSwitch = switches
        }
        if (framesInPalette < BUFFER_DRAIN_FRAMES) framesInPalette++
        return framesInPalette < BUFFER_DRAIN_FRAMES
    }

    /** Releases the chrome for [switch] if no texture update came in time. Main thread. */
    fun onSwitchTimeout(switch: Int) {
        if (pendingSwitch == switch) showSubmittedPalette()
    }

    fun onTextureUpdated() {
        // Filament can accept several frames before TextureView acquires a buffer.
        // Release the chrome here, independently of the stricter poster check below.
        if (pendingSwitch != null) showSubmittedPalette()

        // Even after the last submission, a synchronous pause snapshot can still see old pixels
        // until TextureView actually acquires a buffer.
        if (framesInPalette >= BUFFER_DRAIN_FRAMES) bufferDark = submittedDark
    }

    private fun showSubmittedPalette() {
        shownDark = submittedDark
        pendingSwitch = null
    }

    fun clear() {
        submittedDark = null
        framesInPalette = 0
        bufferDark = null
        shownDark = null
        pendingSwitch = null
    }
}
