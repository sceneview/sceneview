package io.github.sceneview.demo.demos.internal

import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM unit tests pinning the AR-placement visibility contract behind
 * [#1435](https://github.com/sceneview/sceneview/issues/1435).
 *
 * These guard the regression where placed AR content vanished the moment ARCore
 * demoted an anchor to [TrackingState.PAUSED]: [ArPlacement.ANCHORED_VISIBLE_STATES]
 * must keep the model rendered through transient loss and only drop it on a
 * permanent [TrackingState.STOPPED].
 */
class ArPlacementTest {

    @Test
    fun `an anchored model stays through a PAUSED loss and goes only once STOPPED`() {
        assertEquals(setOf(TrackingState.TRACKING, TrackingState.PAUSED), ArPlacement.ANCHORED_VISIBLE_STATES)
    }
}
