package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #4957: the depth, people and stabilisation comparisons drew a large jagged dark patch on the
 * floor around the subject — its hard cast shadow, from a low estimated light, caught by a
 * [ShadowReceiverPlane][io.github.sceneview.ar.ARSceneScope.ShadowReceiverPlane] spread over each
 * plane's whole rectangle. The comparisons keep the contact shadow only.
 * `AutoPlacementScene` mounts those catchers unless
 * `groundShadows = false` (#5262).
 */
class ARFeatureComparisonGroundShadowsTest {

    @Test
    fun `the feature comparisons mount no plane-wide shadow catcher`() {
        val source = File(
            "src/main/java/io/github/sceneview/demo/common/placement/ARFeatureComparison.kt",
        ).readText()
        assertTrue(source.contains("groundShadows = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertTrue(source.contains("state.showsContactShadow = true"))
    }

    @Test
    fun `AR Placement keeps only the model's contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/common/placement/TapToPlaceArSession.kt").readText()
        // AutoPlacementScene mounts plane-wide catchers unless told not to (#5262).
        assertTrue(source.contains("groundShadows = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertTrue(source.contains("state.controller.showsContactShadow = true"))
    }

    @Test
    fun `Cloud Anchors keeps only the local model's contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARCloudAnchorDemo.kt").readText()
        assertTrue(source.contains("groundShadows = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertTrue(source.contains("placementState.showsContactShadow = true"))
    }
}
