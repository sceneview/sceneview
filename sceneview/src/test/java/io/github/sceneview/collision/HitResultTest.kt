package io.github.sceneview.collision

import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What [HitResult] adds to [RayHit], which sceneview-core tests: the node it holds. */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class HitResultTest {

    private val node = Node(FilamentWithoutJni.engine(), entity = 1)

    @Test
    fun `an empty hit has no node, and says so`() {
        assertNull(HitResult().nodeOrNull)
        assertThrows(IllegalStateException::class.java) { HitResult().node }
    }

    @Test
    fun `reset forgets the node and the distance`() {
        val hit = HitResult(node).apply { setDistance(1f) }
        assertSame(node, hit.node)

        hit.reset()

        assertNull(hit.nodeOrNull)
        assertThrows(IllegalStateException::class.java) { hit.node }
        assertEquals(Float.MAX_VALUE, hit.getDistance(), 0f)
    }

    @Test
    fun `a copy carries the node and the ray hit`() {
        val hit = HitResult(node).apply { setDistance(2f) }
        val copy = HitResult().apply { set(hit) }

        assertSame(node, copy.node)
        assertEquals(2f, copy.getDistance(), 0f)
    }
}
