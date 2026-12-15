package io.github.sceneview.demo.demos

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ViewerDecisionsTest {
    @Test fun `a skybox survives the rebind and a later swap gets its own two frames`() = runTest {
        val retired = mutableListOf("garden")
        val events = mutableListOf<String>()
        var bound = "garden"
        var frame = 0
        val release: (String) -> Unit = {
            assertNotEquals(bound, it)
            events += "release $it at $frame"
        }
        releaseRetiredLighting(retired, awaitFrame = {
            frame++
            if (frame == 1) {
                bound = "studio"
                events += "bind $bound"
                retired += bound
            }
        }, release)
        assertEquals(listOf("bind studio", "release garden at 2"), events)
        assertEquals(listOf("studio"), retired)

        releaseRetiredLighting(retired, awaitFrame = {
            frame++
            bound = "night"
        }, release)
        assertEquals("release studio at 4", events.last())
        assertTrue(retired.isEmpty())
    }

    @Test fun `a pending or rejected file has no stand-in even if the watch is ready`() {
        assertNull(viewerModelInstance("file", null, null, "watch"))
        assertNull(viewerModelInstance("file", "previous", "stale", "watch"))
        assertEquals("decoded", viewerModelInstance("file", "file", "decoded", "watch"))
        assertEquals("watch", viewerModelInstance(null, null, null, "watch"))
        assertEquals("stream", viewerModelInstance(null, "url", "stream", "watch"))
    }

    @Test fun `home offers recovery on a failed model or capture and on a stalled first frame`() {
        assertEquals(HomeStage.Loading, resolveHomeStage(ready = false, failed = false, timedOut = false))
        assertEquals(HomeStage.Error, resolveHomeStage(ready = false, failed = true, timedOut = false))
        assertEquals(HomeStage.Error, resolveHomeStage(ready = false, failed = false, timedOut = true))
        assertEquals(HomeStage.Ready, resolveHomeStage(ready = true, failed = false, timedOut = true))
    }

    @Test fun `AR needs the visible model a handoff and confirmed support`() {
        assertFalse(canViewInAr(false, true, true))
        assertFalse(canViewInAr(true, null, true))
        assertFalse(canViewInAr(true, false, true))
        assertFalse(canViewInAr(true, true, false))
        assertTrue(canViewInAr(true, true, true))
    }

    @Test fun `idle Back belongs to navigation and only standalone Back restores a model`() {
        assertFalse(viewerBackEnabled(false, false, standalone = true, modelSwapped = false))
        assertTrue(viewerBackEnabled(false, false, standalone = true, modelSwapped = true))
        assertFalse(viewerBackEnabled(false, false, standalone = false, modelSwapped = false))
        assertFalse(viewerBackEnabled(false, false, standalone = false, modelSwapped = true))
    }

    @Test fun `either kind of sheet takes Back on Home and in the standalone viewer`() {
        for (standalone in listOf(false, true)) {
            assertTrue(viewerBackEnabled(true, false, standalone, modelSwapped = false))
            assertTrue(viewerBackEnabled(false, true, standalone, modelSwapped = false))
        }
    }

    @Test fun `Back closes the panel before stepping out of Park or restoring the default model`() {
        val actions = mutableListOf<String>()
        val close = { actions += "panel" }
        val exit = { actions += "exit" }
        for (step in listOf("single", "default")) {
            val previous = { actions += step }
            viewerBackAction(close, previous, exit)()
            viewerBackAction(null, previous, exit)()
        }
        viewerBackAction(null, null, exit)()
        assertEquals(listOf("panel", "single", "panel", "default", "exit"), actions)
    }
}
