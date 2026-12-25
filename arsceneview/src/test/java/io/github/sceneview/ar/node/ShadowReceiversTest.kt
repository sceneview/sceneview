package io.github.sceneview.ar.node

import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import com.google.ar.core.TrackingState.PAUSED
import com.google.ar.core.TrackingState.STOPPED
import com.google.ar.core.TrackingState.TRACKING
import io.github.sceneview.ar.scene.PlaneSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Exercise the scene's frame pass with ARCore's no-session constructors and no Filament engine. */
class ShadowReceiversTest {
    private val receivers = ShadowReceivers()
    private val large = Reading(0f, 3f)
    private val small = Reading(0.08f, 1f)

    private class Held(var state: TrackingState = TRACKING) : Anchor() {
        override fun getTrackingState() = state
    }

    private class Reading(y: Float, val width: Float) : Plane() {
        var pose = Pose.makeTranslation(0f, y, 0f)
        var state = TRACKING
        var parent: Plane? = null
        var anchor: Anchor? = null
        var reads = 0
        var measures = 0
        var enabled = true
        var closed = false
        var shaded: PlaneSurface? = null

        override fun getTrackingState() = state
        override fun getSubsumedBy() = parent
        override fun getAnchors(): Collection<Anchor> {
            check(!closed)
            reads++
            return listOfNotNull(anchor)
        }

        // No-session planes all have the same native handle.
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    private fun add(plane: Reading, showPaused: Boolean = false) = receivers.register(
        plane = { if (plane.closed) null else plane },
        visible = {
            plane.enabled && plane.parent == null &&
                (plane.state == TRACKING || showPaused && plane.state == PAUSED)
        },
        measure = {
            check(plane.state == TRACKING)
            plane.measures++
            PlaneSurface.rectangle(Plane.Type.HORIZONTAL_UPWARD_FACING, plane.pose, plane.width, plane.width)
        },
        shade = { plane.shaded = it },
    )

    private fun frame(ms: Int, expected: Reading, anchorsChanged: Boolean = false) {
        receivers.update(1_000_000L * ms, anchorsChanged)
        assertEquals("at $ms ms", listOf(expected), listOf(large, small).filter { it.shaded != null })
    }

    @Test fun `a paused receiver yields immediately and keeps its last reading if left alone`() {
        add(large, showPaused = true)
        val remove = add(small)
        frame(0, large)
        large.state = PAUSED
        large.pose = Pose.makeTranslation(0f, 1f, 0f)
        frame(33, small)
        frame(110, small)
        remove()
        receivers.update(120_000_000L, anchorsChanged = false)
        assertEquals(0f, checkNotNull(large.shaded).center.y, 0f)
        assertEquals(1, large.measures)
    }

    @Test fun `an explicitly visible paused plane drops the area borrowed from its neighbour`() {
        add(large)
        add(small, showPaused = true)
        small.anchor = Held()
        frame(0, small)
        assertEquals(1.5f, checkNotNull(small.shaded).outline[4], 0f)
        small.state = PAUSED
        large.state = STOPPED
        frame(33, small)
        assertEquals(0.5f, checkNotNull(small.shaded).outline[4], 0f)
    }

    @Test fun `crossing zero intensity in either direction needs no plane delta`() {
        large.enabled = false
        add(large)
        add(small)
        frame(1, small)
        large.enabled = true
        frame(17, large)
        large.enabled = false
        frame(33, small)
    }

    @Test fun `a drag takes priority over the old anchor until commit or cancellation`() {
        add(large)
        add(small)
        val anchor = Held()
        small.anchor = anchor
        var placedOn = small
        var pending: Plane? = null
        receivers.registerSupport {
            moving(pending)
            placed(placedOn, anchor)
        }
        frame(1, small)
        pending = large
        frame(17, large)
        pending = null
        frame(33, small)
        pending = large
        frame(49, large)
        placedOn = large
        pending = null
        frame(65, large)
    }

    @Test fun `detaching before the first valid hit keeps the tap height`() {
        add(large)
        add(small)
        val tap = Held()
        receivers.tapPlanes = mapOf(tap to small)
        var dragging = false
        var lastHit: Plane? = null
        receivers.registerSupport {
            if (dragging) moving(lastHit, tapPlanes[tap])
        }
        frame(1, small)
        tap.state = STOPPED
        dragging = true
        frame(17, small, anchorsChanged = true)
        frame(117, small)
        lastHit = large
        frame(133, large)
    }

    @Test fun `a detached drag follows the last accepted hit until a replacement anchor tracks`() {
        add(large)
        add(small)
        large.anchor = Held()
        var lastHit: Plane? = small
        receivers.registerSupport { moving(lastHit) }
        frame(1, small)
        lastHit = null
        frame(17, large)
        large.anchor = null
        small.anchor = Held()
        frame(33, small, anchorsChanged = true)
        small.anchor = null
        large.anchor = Held()
        frame(66, large, anchorsChanged = true)
    }

    @Test fun `only tracking anchors choose the height, including after a merge`() {
        val anchor = Held(PAUSED)
        large.anchor = anchor
        small.anchor = Held()
        add(large)
        add(small)
        frame(1, small)
        // The placement knows the original plane. Neither it nor its first parent still has a node.
        val parent = Reading(0f, 1f).apply { parent = large }
        val original = Reading(0f, 1f).apply { this.parent = parent }
        receivers.registerSupport { placed(original, anchor) }
        large.anchor = null
        frame(17, small)
        anchor.state = TRACKING
        frame(33, large)
        anchor.state = STOPPED
        frame(49, small)
    }

    @Test fun `a receiver absent from the initial delta hands off on the first frame of subsumption`() {
        add(large)
        add(small)
        frame(1, large)
        large.parent = small
        for (ms in listOf(34, 68, 102)) frame(ms, small)
        large.closed = true
        small.closed = true
        receivers.update(103_000_000L, anchorsChanged = false)
        assertNull(large.shaded)
        assertNull(small.shaded)
    }

    @Test fun `ten first updates read each anchor collection and measure each plane once`() {
        val planes = List(10) { Reading(0f, it + 1f) }
        planes.forEach { add(it) }
        receivers.update(1_000_000L, anchorsChanged = false)
        assertEquals(10, planes.sumOf { it.reads })
        assertEquals(10, planes.sumOf { it.measures })
        assertEquals(1, planes.count { it.shaded != null })
        receivers.update(34_000_000L, anchorsChanged = false)
        assertEquals(10, planes.sumOf { it.reads })
        assertEquals(10, planes.sumOf { it.measures })
    }
}
