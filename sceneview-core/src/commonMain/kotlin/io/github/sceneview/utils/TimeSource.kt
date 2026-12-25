package io.github.sceneview.utils

/**
 * Returns the current time in nanoseconds: monotonic on Android and iOS, the wall clock
 * (`Date.now()`) in the browser.
 *
 * Use this as the time source for physics simulation, animation playback,
 * and frame timing in cross-platform code.
 */
expect fun nanoTime(): Long
