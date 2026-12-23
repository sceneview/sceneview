package io.github.sceneview.demo.demos

import kotlin.math.roundToInt

/**
 * Frame rate of a scene that draws on demand, over half-second windows of frames that follow each
 * other. A scene at rest presents nothing, so a pause must neither enter the average nor leave the
 * last rate on screen: a gap opens a new window, and [isStale] says when to stop showing a rate.
 */
internal class LiveFpsMeter {
    private var windowStart = 0L
    private var frames = 0
    private var lastFrame = 0L
    private var lastMeasure = 0L

    /** Takes the frame presented at [nanos]. Returns a rate when a window closes, else null. */
    fun onFrame(nanos: Long): Int? {
        val afterGap = lastFrame == 0L || nanos - lastFrame > GAP_NANOS
        lastFrame = nanos
        if (afterGap) {
            windowStart = nanos
            frames = 0
            return null
        }
        frames++
        val elapsed = nanos - windowStart
        if (elapsed < WINDOW_NANOS) return null
        val fps = (frames * NANOS_PER_SECOND / elapsed).roundToInt()
        windowStart = nanos
        frames = 0
        lastMeasure = nanos
        return fps
    }

    /** At [nanos], the last rate no longer describes the screen: no frame, or no full window since. */
    fun isStale(nanos: Long): Boolean =
        nanos - lastFrame >= STALE_NANOS || nanos - lastMeasure >= WINDOW_NANOS + 2 * STALE_NANOS

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000.0
        const val WINDOW_NANOS = 500_000_000L
        const val GAP_NANOS = 100_000_000L
        const val STALE_NANOS = 500_000_000L
    }
}
