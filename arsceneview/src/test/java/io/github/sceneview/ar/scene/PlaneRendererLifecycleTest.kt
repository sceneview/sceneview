package io.github.sceneview.ar.scene

import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lifecycle of [PlaneRenderer]'s per-plane visualizers, without a Filament Engine:
 *
 *  1. Only a tracked, unmerged plane has a visualizer ([isPlaneRenderable]).
 *  2. [OwnedVisualizers] destroys a visualizer's MaterialInstances with it: live instances stay
 *     at 2 × live visualizers.
 */
class PlaneRendererLifecycleTest {

    @Test
    fun `only tracking non subsumed planes are drawable`() {
        for (state in TrackingState.values()) for (subsumed in listOf(false, true)) {
            assertEquals(state == TrackingState.TRACKING && !subsumed, isPlaneRenderable(state, subsumed))
        }
    }

    @Test
    fun `paused plane is removed and recreated when tracking resumes`() {
        val fakes = Fakes()
        val plane = FakePlane()
        fakes.gatedUpdate(listOf(plane))
        plane.trackingState = TrackingState.PAUSED
        fakes.gatedUpdate(emptyList())
        assertEquals(0, fakes.registry.size)
        fakes.assertInstancesMatchVisualizers()
        plane.trackingState = TrackingState.TRACKING
        fakes.gatedUpdate(listOf(plane))
        assertEquals(1, fakes.registry.size)
        assertEquals(2, fakes.visualizersBuilt)
    }

    private class FakePlane {
        var trackingState = TrackingState.TRACKING
        var isSubsumed = false
    }

    private class Fakes {
        var visualizersBuilt = 0
        var visualizersDestroyed = 0
        val liveInstances = mutableSetOf<String>()
        val destroyedInstances = mutableListOf<String>()

        val registry = OwnedVisualizers<FakePlane, String, String>(
            destroyVisualizer = { visualizersDestroyed++ },
            destroyInstance = {
                assertTrue("instance $it destroyed twice", liveInstances.remove(it))
                destroyedInstances += it
            },
        )

        /** Mirrors `PlaneRenderer.update`: ensureVisualizer on each updated plane, then cleanup. */
        fun gatedUpdate(updatedPlanes: List<FakePlane>) {
            for (plane in updatedPlanes) {
                val isRenderable = isPlaneRenderable(plane.trackingState, plane.isSubsumed)
                if (registry[plane] == null && isRenderable) {
                    val id = visualizersBuilt++
                    val instances = listOf("plane-$id", "shadow-$id")
                    liveInstances += instances
                    registry.put(plane, "visualizer-$id", instances)
                }
            }
            registry.removeIf { plane, _ ->
                !isPlaneRenderable(plane.trackingState, plane.isSubsumed)
            }
        }

        fun assertInstancesMatchVisualizers() {
            assertEquals(2 * registry.size, registry.instanceCount)
            assertEquals(registry.instanceCount, liveInstances.size)
            assertEquals(registry.size, registry.visualizerList.size)
        }
    }

    @Test
    fun `instance count stays at two per live visualizer through merges and loss`() {
        val fakes = Fakes()
        val floor = FakePlane()
        val table = FakePlane()
        val wall = FakePlane()
        val all = listOf(floor, table, wall)

        fakes.gatedUpdate(all)
        assertEquals(3, fakes.registry.size)
        fakes.assertInstancesMatchVisualizers()

        // ARCore merges the table into the floor; the table stays in getUpdatedPlanes.
        table.isSubsumed = true
        // 10 gated updates = 1 s at the default maxUpdatesPerSecond.
        repeat(10) {
            fakes.gatedUpdate(all)
            fakes.assertInstancesMatchVisualizers()
        }
        assertEquals(2, fakes.registry.size)
        assertEquals("no visualizer built for the subsumed plane", 3, fakes.visualizersBuilt)
        assertEquals(listOf("plane-1", "shadow-1"), fakes.destroyedInstances)

        wall.trackingState = TrackingState.STOPPED
        fakes.gatedUpdate(all)
        fakes.assertInstancesMatchVisualizers()
        assertEquals(1, fakes.registry.size)
        assertEquals(2, fakes.visualizersDestroyed)

        // Renderer destroy.
        fakes.registry.clear()
        fakes.assertInstancesMatchVisualizers()
        assertEquals(0, fakes.registry.size)
        assertTrue(fakes.liveInstances.isEmpty())
        assertEquals(3, fakes.visualizersDestroyed)
    }

    @Test
    fun `replacing a plane's visualizer releases the previous one and its instances`() {
        val fakes = Fakes()
        val plane = FakePlane()
        fakes.liveInstances += listOf("a", "b", "c", "d")
        fakes.registry.put(plane, "first", listOf("a", "b"))
        fakes.registry.put(plane, "second", listOf("c", "d"))

        assertEquals(1, fakes.registry.size)
        assertEquals(listOf("second"), fakes.registry.visualizerList)
        assertEquals(listOf("a", "b"), fakes.destroyedInstances)
        fakes.assertInstancesMatchVisualizers()
    }

}
