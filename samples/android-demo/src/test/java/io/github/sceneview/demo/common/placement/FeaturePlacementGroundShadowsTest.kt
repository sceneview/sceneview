package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.shadowContactRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeaturePlacementGroundShadowsTest {
    /**
     * `AutoPlacementScene` spreads a shadow catcher over every plane unless told not to (#5262): the
     * low light ARCore estimates then draws large dark patches on the floor (#4957).
     */
    @Test
    fun `no placement screen mounts a plane-wide shadow catcher, each keeps the contact shadow`() {
        for (path in listOf(
            "common/placement/ARFeatureComparison.kt",
            "common/placement/TapToPlaceArSession.kt",
            "demos/ARCloudAnchorDemo.kt",
        )) {
            val source = File("src/main/java/io/github/sceneview/demo/$path").readText()
            assertTrue(path, source.contains("groundShadows = false"))
            assertFalse(path, source.contains("ShadowReceiverPlane("))
            assertTrue(path, source.contains("showsContactShadow = true"))
        }
    }

    @Test
    fun `surface marks stay depth-occluded and toggleable alongside local contact shadows`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        assertTrue(source.contains("planeRenderer = showcase.surfacesVisible"))
        assertTrue(source.contains("ContactShadowContext.Floor"))
        assertTrue(source.contains("ContactShadowContext.TableTop"))
        assertTrue(source.contains("ContactShadowContext.Wall"))
        assertTrue(source.contains("ContactShadow("))
        assertTrue(source.contains("GroundContact("))
        assertTrue(source.contains("shadowContactRadius("))
        assertTrue(source.contains("apply = { isShadowCaster = false }"))
    }

    @Test
    fun `the contact disc reaches the decal corners after fitting and pinching`() {
        assertEquals(0.25f, shadowContactRadius(3f, 4f, 0.1f), 1e-6f)
        assertEquals(0.5f, shadowContactRadius(3f, 4f, 0.2f), 1e-6f)
    }

    @Test
    fun `plane markers do not cast shadows onto tracked surfaces`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        assertTrue(source.substringAfter("PlaneNode(plane = plane)").contains("apply = { isShadowCaster = false }"))
    }

}
