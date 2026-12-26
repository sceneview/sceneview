package io.github.sceneview.ar.arcore

import com.google.ar.core.HitResult
import com.google.ar.core.Point
import com.google.ar.core.TrackingState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HitResultPredicateTest {
    private val hit = object : HitResult() {
        override fun getTrackable() = object : Point() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getOrientationMode() = OrientationMode.ESTIMATED_SURFACE_NORMAL
        }
    }

    @Test
    fun `a predicate can narrow but cannot override type and tracking filters`() {
        assertFalse(hit.isValid(point = false) { true })
        assertFalse(hit.isValid(trackingStates = emptySet()) { true })
        assertFalse(hit.isValid { false })
        assertTrue(hit.isValid { true })
    }
}
