package io.github.sceneview.demo.common.placement

import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.demo.demos.shadowContactRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeaturePlacementGroundShadowsTest {
    private class TestPlane(
        private val tracking: Boolean = true,
        private val parent: TestPlane? = null,
        private val height: Float = 0f,
    ) : Plane() {
        override fun getTrackingState() = if (tracking) TrackingState.TRACKING else TrackingState.PAUSED
        override fun getSubsumedBy() = parent
        override fun getType() = Type.HORIZONTAL_UPWARD_FACING
        override fun getCenterPose(): Pose = Pose.makeTranslation(0f, height, 0f)
        override fun isPoseInPolygon(pose: Pose) = true
    }

    private fun receiver(
        plane: TestPlane?,
        enabled: Boolean = true,
        phase: PlacementPhase = PlacementPhase.PLACED,
        preview: Plane? = null,
    ) = selectGroundShadowPlane(enabled, phase, plane, preview)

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
    fun `only accepted poses switch support during a drag and cancellation restores the anchor`() {
        val floor = TestPlane()
        val table = TestPlane()
        val drag = GroundShadowDrag()
        var pose = Pose.IDENTITY
        fun movingReceiver() = receiver(
            floor, phase = PlacementPhase.ADJUSTING,
            preview = drag.previewPlane { error("No new pose to resolve") },
        )

        drag.begin { pose }
        assertSame(floor, movingReceiver())
        pose = Pose.makeTranslation(1f, 0f, 0f)
        val preview = drag.previewPlane { listOf(table) }
        assertSame(table, movingReceiver())
        assertSame(floor, receiver(floor, preview = preview))
        drag.end()
        // A pinch can keep the placement adjusting after cancelling the drag.
        assertSame(floor, movingReceiver())
    }

    @Test
    fun `a new anchor pose during inertia switches support without a scene move event`() {
        val floor = TestPlane()
        val table = TestPlane(height = 0.8f)
        var anchorPose = Pose.IDENTITY
        val drag = GroundShadowDrag()
        fun frame() = receiver(
            floor, phase = PlacementPhase.ADJUSTING,
            preview = drag.previewPlane { listOf(floor, table) },
        )

        drag.begin { anchorPose }
        anchorPose = Pose.makeTranslation(1f, 0f, 0f)
        assertSame(floor, frame())
        // After release only the SDK moves the anchor, until its deferred move end.
        anchorPose = Pose.makeTranslation(2f, 0.8f, 0f)
        assertSame(table, frame())
        drag.end()
        assertSame(table, receiver(table))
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
        assertTrue(source.contains("state.showsContactShadow = true"))
    }

    @Test
    fun `the scene mounts only the receiver selected from the current placement`() {
        val source = File(
            "src/main/java/io/github/sceneview/demo/common/placement/FeaturePlacementScene.kt",
        ).readText()
        assertTrue(source.contains("supportingPlane = placement?.planeOrNull"))
        assertTrue(source.substringAfter("onSessionUpdated = { session, frame ->")
            .contains("previewPlane = drag.previewPlane"))
        assertTrue(source.contains("shadowPlane?.let { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }"))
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
