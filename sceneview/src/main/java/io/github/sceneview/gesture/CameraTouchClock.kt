package io.github.sceneview.gesture

import android.view.MotionEvent

/**
 * The time a camera gesture is made, not the time it is handled: one event brings several positions,
 * and a main thread that was busy handles several events at once. Measured by its handling, a slow
 * finger would throw the camera, and one that rested before it lifted would too.
 *
 * Shared, because a manipulator of the app's own may stand between the detector and ours, and its
 * methods carry no time. Main thread only, like the touches.
 */
internal object CameraTouchClock {
    private var eventNanos: Long? = null

    /** `MotionEvent.getEventTime` counts from the same origin as [System.nanoTime]. */
    fun nanoTime(): Long = eventNanos ?: System.nanoTime()

    fun during(event: MotionEvent, block: () -> Unit) {
        val outer = eventNanos
        eventNanos = event.eventTime * 1_000_000L
        try {
            block()
        } finally {
            eventNanos = outer
        }
    }
}
