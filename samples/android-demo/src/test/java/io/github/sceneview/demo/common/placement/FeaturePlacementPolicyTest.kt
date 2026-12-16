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
    fun `Cloud Anchors checks the current plane for both the Host button and upload`() {
        assertTrue(cloud.contains("placementState.estimatedFallbackMillis = null"))
        assertTrue(cloud.contains("config.instantPlacementMode = Config.InstantPlacementMode.DISABLED"))
        assertTrue(cloud.contains("canHostPlacement("))
        assertTrue(cloud.contains("isSettled = placementState.isSettled"))
        assertTrue(cloud.contains("hasMeasuredPlane = placement.planeOrNull != null"))
        assertTrue(cloud.contains("anchorPlaced = detectedAnchor() != null"))
        assertTrue(cloud.contains("val anchor = detectedAnchor() ?: return@onHost"))
    }

    @Test
    fun `Cloud Anchors shows the plane guide only in an unblocked Host step`() {
        assertTrue(
            cloud.contains("placementState.showsPlaneGuide = flow.step == CloudAnchorStep.Host && flow.blocker == null")
        )
    }

    @Test
    fun `both occlusion comparisons wait for a plane`() {
        val occlusion = comparison.substringAfter(
            "if (feature == PlacementFeature.DEPTH || feature == PlacementFeature.PEOPLE) {", "",
        ).substringBefore("}")
        assertTrue(occlusion.contains("state.estimatedFallbackMillis = null"))
    }

    @Test
    fun `Pool waits for a plane and hides its marks once placed`() {
        assertTrue(pool.contains("estimatedFallbackMillis = null"))
        assertTrue(pool.contains("state.showsPlaneGuide = !hasPool"))
    }

    @Test
    fun `Pool leaves depth to the marks and keeps its hull as the occluder`() {
        assertTrue(pool.contains("isOccluderMeshEnabled = true"))
        assertFalse(pool.contains("isDepthOcclusionEnabled = true"))
        assertFalse(pool.contains("sessionConfiguration ="))
    }

    @Test
    fun `feature demos use AutoPlacementScene without opting into off-polygon floor drags`() {
        for (source in listOf(cloud, pool, comparison)) {
            assertTrue(source.contains("AutoPlacementScene("))
            assertFalse(source.contains("allowsOffPolygonFloorDrag = true"))
        }
    }
}
