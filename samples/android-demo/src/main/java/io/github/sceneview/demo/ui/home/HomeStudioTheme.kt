package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The chrome switches on the second accepted frame in the new palette.
 *
 * `SceneView` calls `onFrame` inside Compose's frame callback, before that frame's recomposition,
 * so a state written there is drawn in the same Choreographer frame. The first new frame is still
 * in Filament's queue at that point; TextureView latches it in the next traversal, the one the
 * chrome is recomposed for when the second frame arrives. Both reach the same display frame.
 *
 * Waiting for a TextureView update after a three-frame drain (the previous rule) put the
 * chrome 100 to 300 ms behind the studio on a Pixel 4a: three heavy showroom frames, then the
 * next texture update, then a synchronous poster read-back, then a whole-app recomposition.
 */
internal const val CHROME_SWITCH_FRAMES = 2

/**
 * If the renderer stops after the first frame in the new palette, the chrome does not wait for a
 * second one. A slow showroom frame on a Pixel 4a takes about 40 ms.
 */
internal const val CHROME_SWITCH_TIMEOUT_MS = 100L

// A poster must never label a stale buffer: allow for triple buffering, and TextureView can skip
// buffers, so count submissions, not callbacks.
private const val BUFFER_DRAIN_FRAMES = 3

/**
 * A theme request, an accepted Filament frame and a TextureView update are separate events.
 *
 * - The studio keeps the palette it last rendered until its lighting for the new theme is ready.
 * - The chrome (dock, rail, navigation bar) follows the frames the studio submits, a frame late.
 * - A poster is captured only once the buffer queue has drained to the new palette.
 */
internal class HomeStudioTheme {
    private var submittedDark: Boolean? = null
    private var framesInPalette = 0
    private var switches = 0
    var bufferDark: Boolean? = null
        private set
    private var shownDark by mutableStateOf<Boolean?>(null)

    /** The switch still waiting for its second frame; [HomeChromeTheme] times it out. */
    var pendingSwitch by mutableStateOf<Int?>(null)
        private set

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
            show(dark)
            return false
        }
        if (dark != submittedDark) {
            submittedDark = dark
            bufferDark = null
            framesInPalette = 0
            switches++
            // A reversal before the chrome moved leaves nothing to wait for.
            pendingSwitch = if (shownDark != dark) switches else null
        }
        if (framesInPalette < BUFFER_DRAIN_FRAMES) framesInPalette++
        if (framesInPalette >= CHROME_SWITCH_FRAMES) show(dark)
        return framesInPalette < BUFFER_DRAIN_FRAMES
    }

    /** Releases the chrome for [switch] if no second frame came in time. Main thread. */
    fun onSwitchTimeout(switch: Int) {
        if (pendingSwitch == switch) show(submittedDark ?: return)
    }

    fun onTextureUpdated() {
        // Even after the last submission, a synchronous pause snapshot can still see old pixels
        // until TextureView actually acquires a buffer.
        if (framesInPalette >= BUFFER_DRAIN_FRAMES) bufferDark = submittedDark
    }

    private fun show(dark: Boolean) {
        // Equal writes are no-ops for snapshot state, so this costs nothing on steady frames.
        shownDark = dark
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
