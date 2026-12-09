package io.github.sceneview.demo.ui.viewer

import org.junit.Assert.*
import org.junit.Test

/** Standalone-only tests of production Compose bodies extracted by run_viewer_matrix.py.
 * Recording doubles execute the actual progress lambda and bounds/recenter effect;
 * this fixture does not simulate a Compose runtime or an animation clock.
 */
class HomeEntranceTest {
    @Test fun coldHomeNeverStartsAnEntrance() {
        val f = HomeEntranceFixture()
        assertEquals("cold home source progress before bounds effect", 1f, f.sourceProgress(), 0f)
        f.runEffect()
        assertEquals("cold home source progress after bounds effect", 1f, f.sourceProgress(), 0f)
        assertFalse("home has no authored entrance", f.entranceProgress.writes.contains(0f))
    }

    @Test fun resetDoesNotRestartHomeSettle() {
        val f = HomeEntranceFixture(); f.modelPresented = true
        f.recenterGeneration++
        f.runEffect()
        assertFalse("Reset must not restart home settle: writes=${f.fitProgress.writes}", f.fitProgress.writes.contains(0f))
        assertEquals(1f, f.sourceProgress(), 0f)
    }
}
