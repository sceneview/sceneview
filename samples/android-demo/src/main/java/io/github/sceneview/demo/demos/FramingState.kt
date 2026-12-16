package io.github.sceneview.demo.demos

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize

internal enum class FramingMode { Snap, Ease }

private val IntSize.isLandscape get() = width > height

internal data class FramingState(
    val window: IntSize,
    val viewport: IntSize,
    val topInset: Dp,
    val navigationBottom: Dp,
    val framesLeft: Int = 0,
    val mode: FramingMode = FramingMode.Ease,
) {
    fun nextFrame() = if (framesLeft == 0) this else copy(framesLeft = framesLeft - 1)
}

/**
 * Configuration, measurement and system bars can arrive in separate compositions.
 * Only a window change starts the countdown. Recomposition cannot extend it.
 */
internal fun framingMode(
    previous: FramingState,
    window: IntSize,
    viewport: IntSize,
    topInset: Dp,
    navigationBottom: Dp,
): FramingState {
    val resized = window != previous.window
    val layoutChanged = viewport != previous.viewport ||
        topInset != previous.topInset || navigationBottom != previous.navigationBottom
    // Measurement can lead configuration. Look for an orientation flip away from
    // the still-current window, allowing for Home padding on either axis. A height
    // change alone can cross square when a sheet opens, so require both axes.
    val viewportFirst = viewport.width != previous.viewport.width &&
        viewport.height != previous.viewport.height &&
        previous.viewport.isLandscape == window.isLandscape &&
        viewport.isLandscape != window.isLandscape
    val snap = resized || viewportFirst || (previous.framesLeft > 0 && layoutChanged)
    return FramingState(
        window, viewport, topInset, navigationBottom,
        framesLeft = if (resized) 3 else previous.framesLeft,
        mode = if (snap) FramingMode.Snap else FramingMode.Ease,
    )
}
