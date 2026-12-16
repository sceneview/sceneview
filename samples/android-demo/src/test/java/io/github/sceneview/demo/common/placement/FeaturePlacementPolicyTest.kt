package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Session and placement choices at the boundary between the demos and AutoPlacementScene. */
class FeaturePlacementPolicyTest {
    private val demo = File("src/main/java/io/github/sceneview/demo")
    private val cloud = demo.resolve("demos/ARCloudAnchorDemo.kt").readText()
    private val pool = demo.resolve("demos/ARPoolDemo.kt").readText()
    private val comparison = demo.resolve("common/placement/ARFeatureComparison.kt").readText()

    @Test
    fun `Cloud Anchors requires a detected surface even if an estimate has settled`() {
        assertTrue(cloud.contains("placementState.estimatedFallbackMillis = null"))
        assertTrue(cloud.contains("config.instantPlacementMode = Config.InstantPlacementMode.DISABLED"))
        assertTrue(cloud.contains("placementState.isSettled && !placementState.isEstimated"))
        assertTrue(cloud.contains("anchorPlaced = detectedAnchor() != null"))
        assertTrue(cloud.contains("val anchor = detectedAnchor() ?: return@onHost"))
    }

    @Test
    fun `both occlusion comparisons wait for a plane`() {
        val occlusion = comparison.substringAfter(
            "if (feature == PlacementFeature.DEPTH || feature == PlacementFeature.PEOPLE) {", "",
        ).substringBefore("}")
        assertTrue(occlusion.contains("state.estimatedFallbackMillis = null"))
    }

    @Test
    fun `Pool leaves depth to the marks and keeps its hull as the occluder`() {
        assertTrue(pool.contains("isOccluderMeshEnabled = true"))
        assertFalse(pool.contains("isDepthOcclusionEnabled = true"))
        assertFalse(pool.contains("sessionConfiguration ="))
    }

    @Test
    fun `feature demos keep drags on detected surfaces inside their polygons`() {
        for (source in listOf(cloud, pool, comparison)) {
            assertTrue(source.contains("AutoPlacementScene("))
            assertFalse(source.contains("allowsOffPolygonFloorDrag = true"))
        }
    }
}
