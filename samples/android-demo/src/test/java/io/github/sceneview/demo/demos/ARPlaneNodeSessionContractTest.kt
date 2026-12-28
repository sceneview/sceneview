package io.github.sceneview.demo.demos

import io.github.sceneview.collision.Box
import io.github.sceneview.collision.Ray
import io.github.sceneview.collision.RayHit
import io.github.sceneview.collision.Vector3
import io.github.sceneview.demo.demos.internal.PinnedPlaneAttachment
import io.github.sceneview.demo.demos.internal.PlaneNodeShowcase
import io.github.sceneview.demo.demos.internal.PlaneNodeShowcaseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Configuration, touch-routing, and interaction contracts for Room Surfaces (`ar-plane-node`, #3959).
 */
class ARPlaneNodeSessionContractTest {

    /**
     * Minimal scene-hit mirror of `CollisionSystem.hitTest` + `ARSceneView` touchDispatcher:
     * a candidate intercepts `onSingleTapConfirmed` iff its bounding [Box] hits [ray] AND
     * both `isHittable` and `isTouchable` are `true`.
     */
    private data class TouchCandidate(
        val name: String,
        val box: Box,
        val isHittable: Boolean,
        val isTouchable: Boolean,
    )

    private fun resolveTouchBlocker(ray: Ray, candidates: List<TouchCandidate>): String? =
        candidates
            .filter { it.isHittable && it.isTouchable }
            .mapNotNull { candidate ->
                val hit = RayHit()
                if (candidate.box.rayIntersection(ray, hit)) candidate.name to hit.getDistance() else null
            }
            .minByOrNull { it.second }
            ?.first

    private fun boundingBoxOf(mesh: PlaneNodeShowcase.PlaneMeshData): Box {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (v in mesh.vertices) {
            minX = minOf(minX, v.position.x)
            minY = minOf(minY, v.position.y)
            minZ = minOf(minZ, v.position.z)
            maxX = maxOf(maxX, v.position.x)
            maxY = maxOf(maxY, v.position.y)
            maxZ = maxOf(maxZ, v.position.z)
        }
        return Box(
            Vector3(maxX - minX, maxY - minY, maxZ - minZ),
            Vector3((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f),
        )
    }

    @Test
    fun `floor tap passes through contour ribbon only when overlay disables touch and hit testing`() {
        // Exact P1 scenario: 4.7 x 1.6 m floor with a flat perimeter ribbon at y = 0.004 m.
        val floorOutline = floatArrayOf(
            -2.35f, -0.8f,
            2.35f, -0.8f,
            2.35f, 0.8f,
            -2.35f, 0.8f,
        )
        val ribbon = requireNotNull(
            PlaneNodeShowcase.buildContourRibbon(floorOutline, halfWidth = 0.006f, yOffset = 0.004f),
        )
        val contourBox = boundingBoxOf(ribbon)
        assertEquals("Contour ribbon bounding box is zero-thickness in Y", 0f, contourBox.getSize().y, 1e-6f)

        // Tap straight down onto the middle of the floor, away from the lantern at x = 0.8 m.
        val floorTapRay = Ray(Vector3(0f, 1.4f, 0f), Vector3(0f, -1f, 0f))
        assertTrue(
            "Regression guard: SceneView Box.rayIntersection hits a flat contour bounding box",
            contourBox.rayIntersection(floorTapRay, RayHit()),
        )

        val lanternBox = Box(Vector3(0.24f, 0.44f, 0.24f), Vector3(0.8f, 0.22f, 0f))
        val lantern = TouchCandidate("lantern", lanternBox, isHittable = true, isTouchable = true)

        // Without the P1 fix (default Node flags isTouchable = true, isHittable = true),
        // the contour's flat bounding box swallows the floor tap before onPinSurface can run.
        val brokenContour = TouchCandidate("contour", contourBox, isHittable = true, isTouchable = true)
        assertEquals("contour", resolveTouchBlocker(floorTapRay, listOf(brokenContour, lantern)))

        // With PLANE_OVERLAY_CONFIG applied by configurePlaneOverlayNode, the floor tap passes
        // cleanly through the contour and pins the lantern at the tapped world coordinate.
        assertFalse("Overlay config must disable isTouchable", PLANE_OVERLAY_CONFIG.isTouchable)
        assertFalse("Overlay config must disable isHittable", PLANE_OVERLAY_CONFIG.isHittable)
        val fixedContour = TouchCandidate(
            name = "contour",
            box = contourBox,
            isHittable = PLANE_OVERLAY_CONFIG.isHittable,
            isTouchable = PLANE_OVERLAY_CONFIG.isTouchable,
        )
        assertNull(resolveTouchBlocker(floorTapRay, listOf(fixedContour, lantern)))

        var state = PlaneNodeShowcaseState()
        if (resolveTouchBlocker(floorTapRay, listOf(fixedContour, lantern)) == null) {
            state = state.onPinSurface("floor", 0f, 0f, 0f)
        }
        assertEquals(PinnedPlaneAttachment("floor", 0f, 0f, 0f), state.pinned)

        // Tapping directly on the Lantern itself still returns the Lantern so it does not re-pin.
        val lanternTapRay = Ray(Vector3(0.8f, 1.4f, 0f), Vector3(0f, -1f, 0f))
        assertEquals("lantern", resolveTouchBlocker(lanternTapRay, listOf(fixedContour, lantern)))
    }

    @Test
    fun `contour mesh and surface badge both wire configurePlaneOverlayNode`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        val overlayFn = source.substringAfter("internal fun configurePlaneOverlayNode(").substringBefore("\n}")
        assertTrue(overlayFn.contains("node.isTouchable = config.isTouchable"))
        assertTrue(overlayFn.contains("node.isHittable = config.isHittable"))

        val outlineFn = source.substringAfter("private fun NodeScope.PlaneOutlineMesh(")
            .substringBefore("@Composable\nprivate fun NodeScope.LanternOnPlane")
        assertTrue(
            "PlaneOutlineMesh must apply configurePlaneOverlayNode so floor taps are not blocked",
            outlineFn.contains("configurePlaneOverlayNode(this, CONTOUR_PRIORITY)"),
        )

        val badgeFn = source.substringAfter("private fun NodeScope.SurfaceBadge(")
            .substringBefore("@Composable\nprivate fun RoomSurfacesHudPill")
        assertTrue(
            "SurfaceBadge must apply configurePlaneOverlayNode so taps behind the badge pass through",
            badgeFn.contains("configurePlaneOverlayNode(this, BADGE_PRIORITY)"),
        )
    }

    @Test
    fun `the showcase uses depth-aware marks, both plane orientations, and PlaneNode content`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        assertTrue(
            "ARCore depth supports PlaneRenderer depth occlusion without fragmenting floor contours",
            source.contains("depthMode = Config.DepthMode.AUTOMATIC"),
        )
        assertFalse(
            "Hardware camera-stream depth occlusion stays off so floor outlines remain unbroken",
            source.contains("isDepthOcclusionEnabled = true"),
        )
        assertTrue(
            "Both horizontal and vertical planes must be enabled",
            source.contains("Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL"),
        )
        assertTrue(
            "Surfaces dock toggle must drive planeRenderer",
            source.contains("planeRenderer = showcase.surfacesVisible"),
        )
        assertTrue(
            "Must attach content via PlaneNode per tracked plane",
            source.contains("PlaneNode(plane = plane)"),
        )
        assertFalse(
            "Must keep planeRenderer separate from sceneUnderstanding",
            source.contains("sceneUnderstanding ="),
        )
    }

    @Test
    fun `every dock control stays interactive with zero dead buttons while scanning`() {
        val source = File("src/main/java/io/github/sceneview/demo/demos/ARPlaneNodeDemo.kt").readText()
        val dockSection = source.substringAfter("dock = listOf(").substringBefore("controls =")
        assertFalse("No DockItem in Room Surfaces may disable itself while scanning", dockSection.contains("enabled ="))
        assertTrue("Surfaces button must toggle state immediately", dockSection.contains("showcase = showcase.onToggleSurfaces()"))
        assertTrue("Reset button must reset state and show feedback immediately", dockSection.contains("showcase = showcase.onReset()"))
        assertTrue("Reset button must trigger immediate feedback banner", dockSection.contains("resetFeedbackShown = true"))

        // Behavioural check with zero detected planes: both actions produce visible state changes.
        val emptySummary = PlaneNodeShowcase.summarize(emptyList(), cameraY = 0f)
        assertEquals(0, emptySummary.totalCount)
        var state = PlaneNodeShowcaseState()
        state = state.onToggleSurfaces()
        assertFalse(state.surfacesVisible)
        state = state.onReset()
        assertTrue(state.surfacesVisible)
        assertNotNull(state)
    }
}
