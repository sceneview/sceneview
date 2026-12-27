package io.github.sceneview.gesture

import android.view.MotionEvent

/**
 * Give the detectors the same ordered points whether Android delivered them separately or
 * in a single MOVE. The raw touch callback keeps the original event, including its history.
 * [dispatch] may use the existing hit test for the last point.
 */
internal inline fun MotionEvent.forEachTouchSample(
    includeHistory: Boolean = true,
    dispatch: (sample: MotionEvent, current: Boolean) -> Unit,
) {
    if (actionMasked != MotionEvent.ACTION_MOVE || historySize == 0) {
        dispatch(this, true)
        return
    }

    if (includeHistory) {
        val properties = Array(pointerCount) { i ->
            MotionEvent.PointerProperties().also { getPointerProperties(i, it) }
        }
        val coords = Array(pointerCount) { MotionEvent.PointerCoords() }
        for (i in 0 until historySize) {
            for (p in coords.indices) getHistoricalPointerCoords(p, i, coords[p])
            val sample = MotionEvent.obtain(
                downTime, getHistoricalEventTime(i), action, pointerCount, properties, coords,
                metaState, buttonState, xPrecision, yPrecision, deviceId, edgeFlags, source, flags,
            )
            try {
                dispatch(sample, false)
            } finally {
                sample.recycle()
            }
        }
    }
    // Neither the platform gesture detector nor the standalone camera should see a point twice.
    val current = MotionEvent.obtainNoHistory(this)
    try {
        dispatch(current, true)
    } finally {
        current.recycle()
    }
}
