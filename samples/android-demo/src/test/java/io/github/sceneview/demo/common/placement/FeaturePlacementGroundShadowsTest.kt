package io.github.sceneview.demo.common.placement

import io.github.sceneview.ar.PlacementPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeaturePlacementGroundShadowsTest {
    private class TestPlane(val tracking: Boolean = true, val parent: TestPlane? = null)

    private fun receiver(
        plane: TestPlane?,
        enabled: Boolean = true,
        phase: PlacementPhase = PlacementPhase.PLACED,
    ) = selectGroundShadowPlane(enabled, phase, plane, TestPlane::parent, TestPlane::tracking)

    @Test
    fun `only a standing or moving placement receives a cast shadow when enabled`() {
        val floor = TestPlane()
        PlacementPhase.entries.forEach { phase ->
            val standing = phase == PlacementPhase.PLACED || phase == PlacementPhase.ADJUSTING
            assertEquals("$phase", floor.takeIf { standing }, receiver(floor, phase = phase))
            assertNull("$phase", receiver(floor, enabled = false, phase = phase))
        }
    }

    @Test
    fun `the supporting plane owns the receiver and a moved placement changes its owner`() {
        val floor = TestPlane()
        val table = TestPlane()
        assertSame(floor, receiver(floor))
        assertSame(table, receiver(table, phase = PlacementPhase.ADJUSTING))
    }

    @Test
    fun `a merged support uses only the last tracking plane in the chain`() {
        val floor = TestPlane()
        val middle = TestPlane(parent = floor)
        val original = TestPlane(tracking = false, parent = middle)
        assertSame(floor, receiver(original))
    }

    @Test
    fun `missing or untracked support has no receiver`() {
        val paused = TestPlane(tracking = false)
        assertNull(receiver(null))
        assertNull(receiver(paused))
        assertNull(receiver(TestPlane(parent = paused)))
    }

    @Test
    fun `the feature comparisons mount no plane-wide shadow catcher`() {
        val source = File(
            "src/main/java/io/github/sceneview/demo/common/placement/ARFeatureComparison.kt",
        ).readText()
        assertTrue(source.contains("groundShadows = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertFalse(
            "The car keeps the soft contact shadow that grounds it",
            source.contains("showsContactShadow = false"),
        )
    }

    @Test
    fun `the scene mounts only the receiver selected from the current placement`() {
        val source = File(
            "src/main/java/io/github/sceneview/demo/common/placement/FeaturePlacementScene.kt",
        ).readText()
        assertTrue(source.contains("supportingPlane = placement?.planeOrNull"))
        assertTrue(source.contains("shadowPlane?.let { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }"))
    }

    @Test
    fun `AR Placement keeps only the model's contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/common/placement/TapToPlaceArSession.kt").readText()
        assertTrue(source.contains("planeRenderer = false"))
        assertFalse(source.contains("ShadowReceiverPlane("))
        assertFalse(source.contains("showsContactShadow = false"))
    }

    @Test
    fun `Quick Place and Collaborative disable plane-wide cast shadows`() {
        listOf("PlacementSceneDemo.kt", "ARCloudAnchorDemo.kt").forEach { file ->
            val source = File("src/main/java/io/github/sceneview/demo/demos/$file").readText()
            assertTrue(file, source.contains("groundShadows = false"))
            assertFalse(file, source.contains("showsContactShadow = false"))
        }
    }

    @Test
    fun `surface guides can stay visible with one anchor-local contact shadow`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARSurfacesDemo.kt").readText()
        val anchorContent = source.substringAfter("placedAnchor?.let { anchor ->")
        assertTrue(source.contains("planeRenderer = showcase.planesVisible"))
        assertTrue(anchorContent.contains("applyContent = { isShadowCaster = false }"))
        assertEquals(1, Regex("""\bContactShadow\(""").findAll(anchorContent).count())
    }

    @Test
    fun `plane markers do not cast shadows onto tracked surfaces`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        assertTrue(source.substringAfter("PlaneNode(plane = plane)").contains("apply = { isShadowCaster = false }"))
    }

}
