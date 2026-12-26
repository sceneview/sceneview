package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for [PointCloudFeedback] (#3270). */
class PointCloudFeedbackTest {

    @Test
    fun `not stuck while not tracking`() {
        assertFalse(
            PointCloudFeedback.zeroPointsStuck(
                isTracking = false,
                pointCount = 0,
                zeroPointsSinceMs = 0L,
                nowMs = 10_000L,
            )
        )
    }

    @Test
    fun `not stuck once points are flowing`() {
        assertFalse(
            PointCloudFeedback.zeroPointsStuck(
                isTracking = true,
                pointCount = 42,
                zeroPointsSinceMs = 0L,
                nowMs = 10_000L,
            )
        )
    }

    @Test
    fun `not stuck when zeroPointsSinceMs has not been recorded yet`() {
        assertFalse(
            PointCloudFeedback.zeroPointsStuck(
                isTracking = true,
                pointCount = 0,
                zeroPointsSinceMs = null,
                nowMs = 10_000L,
            )
        )
    }

    @Test
    fun `stuck once the threshold has elapsed, not before`() {
        assertTrue(
            PointCloudFeedback.zeroPointsStuck(
                isTracking = true,
                pointCount = 0,
                zeroPointsSinceMs = 0L,
                nowMs = PointCloudFeedback.STUCK_AFTER_MS + 1,
            )
        )
        assertFalse(
            PointCloudFeedback.zeroPointsStuck(
                isTracking = true,
                pointCount = 0,
                zeroPointsSinceMs = 0L,
                nowMs = PointCloudFeedback.STUCK_AFTER_MS,
            )
        )
    }

    @Test
    fun `status pill reads empty, sparse, then built`() {
        assertEquals(PointCloudFeedback.Status.Empty, PointCloudFeedback.status(0))
        assertEquals(PointCloudFeedback.Status.Sparse, PointCloudFeedback.status(35))
        assertEquals(PointCloudFeedback.Status.Built, PointCloudFeedback.status(PointCloudFeedback.SPARSE_BELOW))
    }
}
