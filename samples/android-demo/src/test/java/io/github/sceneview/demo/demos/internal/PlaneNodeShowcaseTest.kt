package io.github.sceneview.demo.demos.internal

import com.google.ar.core.Plane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlaneNodeShowcaseTest {

    private fun squareOutline(halfX: Float, halfZ: Float): FloatArray = floatArrayOf(
        -halfX, -halfZ,
        halfX, -halfZ,
        halfX, halfZ,
        -halfX, halfZ,
    )

    private fun snapshot(
        key: String,
        type: Plane.Type,
        x: Float = 0f,
        y: Float = 0f,
        z: Float = 0f,
        extentX: Float = 2.0f,
        extentZ: Float = 1.5f,
    ): PlaneSnapshot {
        val outline = squareOutline(extentX * 0.5f, extentZ * 0.5f)
        return PlaneSnapshot(
            key = key,
            type = type,
            centerX = x,
            centerY = y,
            centerZ = z,
            extentX = extentX,
            extentZ = extentZ,
            area = PlaneNodeShowcase.polygonArea(outline),
            outlineXz = outline,
        )
    }

    @Test
    fun `empty room summary reports zero surfaces and no default hosts`() {
        val summary = PlaneNodeShowcase.summarize(emptyList(), cameraY = 1.4f)
        assertEquals(0, summary.totalCount)
        assertEquals(0f, summary.totalAreaSqMeters, 1e-6f)
        assertNull(summary.defaultFloorKey)
        assertNull(summary.defaultTableKey)
        assertNull(summary.defaultWallKey)
    }

    @Test
    fun `summarize distinguishes floor, table, wall, and ceiling and declutters coplanar duplicates`() {
        val planes = listOf(
            snapshot("floor-main", Plane.Type.HORIZONTAL_UPWARD_FACING, x = 0f, y = -1.3f, z = 0f, extentX = 2.4f, extentZ = 2.0f),
            snapshot("floor-near", Plane.Type.HORIZONTAL_UPWARD_FACING, x = 0.25f, y = -1.28f, z = 0.25f, extentX = 0.8f, extentZ = 0.6f),
            snapshot("table", Plane.Type.HORIZONTAL_UPWARD_FACING, x = 0.4f, y = -0.55f, z = -1.2f, extentX = 1.1f, extentZ = 0.7f),
            snapshot("wall", Plane.Type.VERTICAL, x = 0f, y = 0f, z = -2.2f, extentX = 2.2f, extentZ = 1.4f),
            snapshot("ceiling", Plane.Type.HORIZONTAL_DOWNWARD_FACING, x = 0f, y = 1.3f, z = 0f, extentX = 2.0f, extentZ = 1.6f),
        )
        val summary = PlaneNodeShowcase.summarize(planes, cameraY = 0f)

        assertEquals(PlaneSurfaceRole.Floor, summary.rolesByKey["floor-main"])
        assertEquals(PlaneSurfaceRole.Floor, summary.rolesByKey["floor-near"])
        assertEquals(PlaneSurfaceRole.Table, summary.rolesByKey["table"])
        assertEquals(PlaneSurfaceRole.Wall, summary.rolesByKey["wall"])
        assertEquals(PlaneSurfaceRole.Ceiling, summary.rolesByKey["ceiling"])

        assertEquals(1, summary.floorCount)
        assertEquals(1, summary.tableCount)
        assertEquals(1, summary.wallCount)
        assertEquals(1, summary.ceilingCount)
        assertEquals("floor-main", summary.defaultFloorKey)
        assertEquals("table", summary.defaultTableKey)
        assertEquals("wall", summary.defaultWallKey)
        assertTrue("floor-main" in summary.labelKeys)
        assertFalse("Coplanar overlapping sub-plane badge should declutter", "floor-near" in summary.labelKeys)
    }

    @Test
    fun `standalone waist-height plane classifies as table before floor is discovered`() {
        val tableOnly = snapshot(
            "desk",
            Plane.Type.HORIZONTAL_UPWARD_FACING,
            x = 0f,
            y = 0.75f,
            z = -1.0f,
            extentX = 1.0f,
            extentZ = 0.6f,
        )
        val summary = PlaneNodeShowcase.summarize(listOf(tableOnly), cameraY = 1.15f)
        assertEquals(PlaneSurfaceRole.Table, summary.rolesByKey["desk"])
        assertEquals(1, summary.tableCount)
        assertEquals("desk", summary.defaultTableKey)
    }

    @Test
    fun `sliver planes below minimum size are filtered from counts and badges`() {
        val tinyWall = snapshot("sliver-wall", Plane.Type.VERTICAL, extentX = 0.25f, extentZ = 0.12f)
        val tinyFloor = snapshot("sliver-floor", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 0.12f, extentZ = 0.08f)
        val summary = PlaneNodeShowcase.summarize(listOf(tinyWall, tinyFloor), cameraY = 1.2f)
        assertEquals(0, summary.totalCount)
        assertTrue(summary.labelKeys.isEmpty())
    }

    @Test
    fun `state toggles and tap-to-pin keep floor, table, and wall independent`() {
        val initial = PlaneNodeShowcaseState()
        assertTrue(initial.marksVisible && initial.outlinesVisible && initial.labelsVisible && initial.objectsVisible)
        assertFalse(initial.hasCustomAttachment)

        val hiddenObjects = initial.onToggleObjects()
        assertFalse(hiddenObjects.objectsVisible)

        val pinnedWall = hiddenObjects.onPinSurface(PlaneSurfaceRole.Wall, "wall-2", localX = 0.3f, localZ = -0.2f)
        assertTrue("Tapping a plane shows anchored objects automatically", pinnedWall.objectsVisible)
        assertEquals("wall-2", pinnedWall.pinnedWall?.planeKey)
        assertNull(pinnedWall.pinnedFloor)
        assertNull(pinnedWall.pinnedTable)

        val pinnedFloor = pinnedWall.onPinSurface(PlaneSurfaceRole.Floor, "floor-1", localX = 0.1f, localZ = 0.2f)
        assertEquals("floor-1", pinnedFloor.pinnedFloor?.planeKey)
        assertEquals("wall-2", pinnedFloor.pinnedWall?.planeKey)
        assertTrue(pinnedFloor.hasCustomAttachment)

        assertEquals(PlaneNodeShowcaseState(), pinnedFloor.onReset())
    }

    @Test
    fun `buildContourRibbon and buildConvexFill generate closed manifold triangles without overdraw`() {
        val square = squareOutline(1.0f, 0.5f)
        val ribbon = PlaneNodeShowcase.buildContourRibbon(square, halfWidth = 0.01f, yOffset = 0.004f)
        val fill = PlaneNodeShowcase.buildConvexFill(square, yOffset = 0.002f)

        assertNotNull(ribbon)
        assertNotNull(fill)
        assertEquals(8, ribbon!!.vertices.size)
        assertEquals(24, ribbon.indices.size)
        assertEquals(5, fill!!.vertices.size)
        assertEquals(12, fill.indices.size)
        assertTrue(ribbon.vertices.all { kotlin.math.abs(it.position.y - 0.004f) < 1e-6f })
        assertNull(PlaneNodeShowcase.buildContourRibbon(floatArrayOf(0f, 0f, 1f, 0f)))
    }

    @Test
    fun `hasMeaningfulUpdate ignores sub-5mm tracking jitter and flags real growth`() {
        val a = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.0f, extentZ = 1.0f)
        val jitter = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.002f, extentZ = 1.001f)
        val grown = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.25f, extentZ = 1.0f)

        assertFalse(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(a), listOf(jitter)))
        assertTrue(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(a), listOf(grown)))
    }

    @Test
    fun `formatSurfaceBadge and facingYawDegrees produce crisp localized text and camera headings`() {
        assertEquals("Floor · 2.4 × 1.8 m", PlaneNodeShowcase.formatSurfaceBadge("Floor", 1.8f, 2.4f, Locale.US))
        assertEquals(0f, PlaneNodeShowcase.facingYawDegrees(0f, 1f), 1e-4f)
        assertEquals(90f, PlaneNodeShowcase.facingYawDegrees(1f, 0f), 1e-4f)
    }

    @Test
    fun `defaultAttachmentPoint biases large polygons toward foreground without crossing boundary`() {
        val square = squareOutline(2.0f, 2.0f)
        assertTrue(PlaneNodeShowcase.isPointInPolygonXz(square, 0f, 0f))
        assertFalse(PlaneNodeShowcase.isPointInPolygonXz(square, 2.5f, 0f))

        val (x, z) = PlaneNodeShowcase.defaultAttachmentPoint(square, preferredLocalX = 4.0f, preferredLocalZ = 0f, edgeInsetFactor = 0.65f)
        assertEquals(1.30f, x, 0.05f)
        assertEquals(0f, z, 1e-3f)
        assertTrue(PlaneNodeShowcase.isPointInPolygonXz(square, x, z))
    }

    @Test
    fun `buildSurfaceRing produces a closed collar mesh around anchored props`() {
        val ring = PlaneNodeShowcase.buildSurfaceRing(0.5f, -0.3f, innerRadius = 0.2f, outerRadius = 0.22f, segments = 24, yOffset = 0.004f)
        assertEquals(48, ring.vertices.size)
        assertEquals(144, ring.indices.size)
        assertTrue(ring.vertices.all { kotlin.math.abs(it.position.y - 0.004f) < 1e-6f })
    }

    @Test
    fun `isAutoPreviewOffscreen only triggers beyond horizontal FOV and away from camera`() {
        assertFalse(
            PlaneNodeShowcase.isAutoPreviewOffscreen(
                camPosX = 0f,
                camPosZ = 0f,
                forwardX = 0f,
                forwardZ = -1f,
                targetX = 0.3f,
                targetZ = -1.2f,
            ),
        )
        assertTrue(
            PlaneNodeShowcase.isAutoPreviewOffscreen(
                camPosX = 0f,
                camPosZ = 0f,
                forwardX = 0f,
                forwardZ = -1f,
                targetX = 1.4f,
                targetZ = 0.2f,
            ),
        )
        assertFalse(
            PlaneNodeShowcase.isAutoPreviewOffscreen(
                camPosX = 0f,
                camPosZ = 0f,
                forwardX = 0f,
                forwardZ = -1f,
                targetX = 0.1f,
                targetZ = 0.1f,
            ),
        )
    }
}
