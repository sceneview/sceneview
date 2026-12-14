package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #4957: the depth, people and stabilisation comparisons drew a large jagged dark patch on the
 * floor around the helmet — its hard cast shadow, from a low estimated light, caught by a
 * [ShadowReceiverPlane][io.github.sceneview.ar.ARSceneScope.ShadowReceiverPlane] spread over each
 * plane's whole rectangle. The comparisons keep the contact shadow only. Every placement
 * screen now runs on `AutoPlacementScene`, which mounts those catchers unless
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
        assertFalse(
            "The subject keeps the soft contact shadow that grounds it",
            source.contains("showsContactShadow = false"),
        )
    }

    @Test
    fun `AR Placement keeps only the model's contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/common/placement/TapToPlaceArSession.kt").readText()
        // AutoPlacementScene mounts plane-wide catchers unless told not to (#5262).
        assertTrue(source.contains("groundShadows = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertFalse(source.contains("showsContactShadow = false"))
    }

    @Test
    fun `Collaborative disables plane-wide cast shadows`() {
        // Quick place (PlacementSceneDemo) is gone: AR Placement is one screen (#5262).
        listOf("ARCloudAnchorDemo.kt").forEach { file ->
            val source = File("src/main/java/io/github/sceneview/demo/demos/$file").readText()
            assertTrue(file, source.contains("groundShadows = false"))
            assertFalse(file, source.contains("showsContactShadow = false"))
        }
    }

}
