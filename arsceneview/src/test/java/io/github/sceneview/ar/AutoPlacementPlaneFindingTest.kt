package io.github.sceneview.ar

import com.google.ar.core.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The plane finding and depth each automatic-placement flow asks ARCore for (#4070). The wall
 * flow needs vertical planes, the floor (a wall is inferred from the floor's edge) and the depth
 * API (a plain wall yields depth hits but no plane). The surface flow leaves depth to the guide or callback.
 */
class AutoPlacementPlaneFindingTest {
    @Test fun `wall flow asks ARCore for vertical planes and the floor`() {
        assertEquals(
            Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
            autoPlacementPlaneFindingMode(PlacementSurface.WALL),
        )
    }

    @Test fun `surface flow asks ARCore for horizontal planes only`() {
        assertEquals(
            Config.PlaneFindingMode.HORIZONTAL,
            autoPlacementPlaneFindingMode(PlacementSurface.SURFACE),
        )
    }

    @Test fun `wall flow turns the depth API on where supported`() {
        assertEquals(Config.DepthMode.AUTOMATIC, autoPlacementDepthMode(PlacementSurface.WALL))
    }

    @Test fun `surface flow leaves depth implicit`() {
        assertEquals(null, autoPlacementDepthMode(PlacementSurface.SURFACE))
    }

    @Test fun `gesture visibility only affects drawing and never enters the session depth key`() {
        val root = File("src/main/java/io/github/sceneview/ar")
        val placement = root.resolve("AutoPlacementScene.kt").readText()
        assertTrue(placement.contains("planeRenderer = state.showsPlaneGuide,"))
        assertTrue(placement.contains("LocalPlacementGuideVisible provides state.guide.planes"))

        val scene = root.resolve("ARSceneView.kt").readText()
        val key = scene.substringAfter("val depthRequest = planeDepthConfigurationKey(").substringBefore(")")
        assertEquals("depthMode, planeDepthOcclusion, planesVisible, sessionConfiguration != null,", key.trim())
        assertTrue(scene.contains("val guideVisible = LocalPlacementGuideVisible.current"))
        assertTrue(scene.contains("arPlaneRenderer.isEnabled = planesVisible && guideVisible"))
    }
}
