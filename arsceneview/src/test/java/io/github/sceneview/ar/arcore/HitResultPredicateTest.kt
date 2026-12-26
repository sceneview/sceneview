package io.github.sceneview.ar.arcore

import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HitResultPredicateTest {
    private val nearDistance = 0.1f
    private val hit = object : HitResult() {
        override fun getDistance() = nearDistance
        override fun getTrackable() = object : Point() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getOrientationMode() = OrientationMode.ESTIMATED_SURFACE_NORMAL
        }
    }

    @Test
    fun `a predicate alone accepts valid hits in each list extension`() {
        val plane = object : Plane() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getType() = Plane.Type.HORIZONTAL_UPWARD_FACING
            override fun isPoseInPolygon(pose: Pose) = pose == Pose.IDENTITY
        }
        val farDistance = 1f
        val far = object : HitResult() {
            override fun getTrackable() = plane
            override fun getHitPose(): Pose = Pose.IDENTITY
            override fun getDistance() = farDistance
        }
        val hits = listOf(hit, far)
        assertEquals(listOf(far), hits.filterTypes { it.distance > 0.3f })
        assertSame(far, hits.findByType { it.distance > 0.3f })
        assertSame(far, hits.firstByTypeOrNull { it.distance > 0.3f })
        assertEquals(hits, hits.filterTypes { true })
        assertEquals(listOf(hit), hits.filterTypes(point = true) { true })
        assertTrue(hits.filterTypes(planeTypes = emptySet()) { true }.isEmpty())
        assertNull(hits.findByType(planeTypes = setOf(Plane.Type.VERTICAL)) { true })
        assertNull(hits.firstByTypeOrNull(trackingStates = emptySet()) { true })
        assertTrue(hits.filterTypes().isEmpty())
    }

    @Test
    fun `a predicate can narrow but cannot override type and tracking filters`() {
        assertFalse(hit.isValid(point = false) { true })
        assertFalse(hit.isValid(trackingStates = emptySet()) { true })
        assertFalse(hit.isValid { false })
        assertTrue(hit.isValid { true })
    }
}
