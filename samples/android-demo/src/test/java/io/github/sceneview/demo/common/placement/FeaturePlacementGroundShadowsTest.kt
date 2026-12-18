package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.shadowContactRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// The feature comparisons place through AutoPlacementScene since #5775: its own contact shadow
// replaced the demo's per-plane receiver, so only the source checks of #5768 remain.
class FeaturePlacementGroundShadowsTest {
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
    fun `Collaborative disables plane-wide cast shadows`() {
        // Quick place (PlacementSceneDemo) is gone: AR Placement is one screen (#5262).
        listOf("ARCloudAnchorDemo.kt").forEach { file ->
            val source = File("src/main/java/io/github/sceneview/demo/demos/$file").readText()
            assertTrue(file, source.contains("groundShadows = false"))
            assertTrue(file, source.contains("showsContactShadow = true"))
        }
    }

    @Test
    fun `surface guides can stay visible with one anchor-local contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARSurfacesDemo.kt").readText()
        val anchorContent = source.substringAfter("placedAnchor?.let { anchor ->")
        assertTrue(source.contains("planeRenderer = showcase.planesVisible"))
        assertTrue(anchorContent.contains("applyContent = { isShadowCaster = false }"))
        assertEquals(1, Regex("""\bContactShadow\(""").findAll(anchorContent).count())
        assertEquals(1, Regex("""\bGroundContact\(""").findAll(anchorContent).count())
        assertTrue(anchorContent.contains("decal.takeIf { !it.isDestroyed && it.isVisible }?.worldPosition"))
        assertFalse(anchorContent.contains("onFrame ="))
        assertTrue(anchorContent.contains("mutableFloatStateOf(model.scale.x)"))
        assertTrue(anchorContent.contains("if (edit.applied) metresPerUnit = edit.scale.x"))
        assertTrue(anchorContent.contains("onDispose { model.removeEditingListener(listener) }"))
        assertTrue(anchorContent.contains("shadowContactRadius(size.x, size.z, metresPerUnit)"))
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
