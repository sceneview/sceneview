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
        centerY: Float = 0f,
        extentX: Float = 1.0f,
        extentZ: Float = 1.0f,
    ): PlaneSnapshot {
        val outline = squareOutline(extentX * 0.5f, extentZ * 0.5f)
        return PlaneSnapshot(
            key = key,
            type = type,
            centerY = centerY,
            extentX = extentX,
            extentZ = extentZ,
            area = PlaneNodeShowcase.polygonArea(outline),
            outlineXz = outline,
        )
    }

    @Test
    fun `state toggles surfaces, pins a tapped plane, and resets cleanly`() {
        var state = PlaneNodeShowcaseState()
        assertTrue(state.surfacesVisible)
        assertNull(state.pinned)

        state = state.onToggleSurfaces()
        assertFalse(state.surfacesVisible)

        state = state.onPinSurface("wall-1", 0.3f, -0.2f)
        assertEquals(PinnedPlaneAttachment("wall-1", 0.3f, -0.2f), state.pinned)

        state = state.onReset()
        assertTrue(state.surfacesVisible)
        assertNull(state.pinned)
    }

    @Test
    fun `summarize filters stray wall slivers and never auto-hosts on a wall`() {
        val floor = snapshot("floor", Plane.Type.HORIZONTAL_UPWARD_FACING, centerY = -1.3f, extentX = 2.4f, extentZ = 1.8f)
        val table = snapshot("table", Plane.Type.HORIZONTAL_UPWARD_FACING, centerY = -0.55f, extentX = 1.1f, extentZ = 0.7f)
        val realWall = snapshot("wall", Plane.Type.VERTICAL, centerY = 0.2f, extentX = 1.6f, extentZ = 1.2f)
        val tinyPotWall = snapshot("sliver", Plane.Type.VERTICAL, centerY = -0.8f, extentX = 0.35f, extentZ = 0.30f)

        val summary = PlaneNodeShowcase.summarize(listOf(floor, table, realWall, tinyPotWall), cameraY = 0f)
        assertEquals(1, summary.floorCount)
        assertEquals(1, summary.tableCount)
        assertEquals(1, summary.wallCount)
        assertEquals(3, summary.totalCount)
        assertEquals("floor", summary.defaultHostKey)
        assertNull(summary.rolesByKey["sliver"])

        val wallOnly = PlaneNodeShowcase.summarize(listOf(realWall), cameraY = 0f)
        assertEquals(1, wallOnly.wallCount)
        assertNull(wallOnly.defaultHostKey)
    }

    @Test
    fun `table serves as fallback host when no floor is detected yet`() {
        val table = snapshot("table", Plane.Type.HORIZONTAL_UPWARD_FACING, centerY = -0.6f, extentX = 1.0f, extentZ = 0.7f)
        val summary = PlaneNodeShowcase.summarize(listOf(table), cameraY = 0f)
        assertEquals(0, summary.floorCount)
        assertEquals(1, summary.tableCount)
        assertEquals("table", summary.defaultHostKey)
    }

    @Test
    fun `buildContourRibbon generates closed mitered border and rejects degenerate polygons`() {
        val ribbon = PlaneNodeShowcase.buildContourRibbon(squareOutline(1f, 0.5f), halfWidth = 0.011f, yOffset = 0.004f)
        assertNotNull(ribbon)
        assertEquals(8, ribbon!!.vertices.size)
        assertEquals(24, ribbon.indices.size)
        assertTrue(ribbon.vertices.all { kotlin.math.abs(it.position.y - 0.004f) < 1e-6f })
        assertNull(PlaneNodeShowcase.buildContourRibbon(floatArrayOf(0f, 0f, 1f, 0f)))
    }

    @Test
    fun `hasMeaningfulUpdate ignores small tracking jitter and flags real growth`() {
        val a = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.0f, extentZ = 1.0f)
        val jitter = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.01f, extentZ = 1.01f)
        val grown = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.25f, extentZ = 1.0f)

        assertFalse(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(a), listOf(jitter)))
        assertTrue(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(a), listOf(grown)))
    }

    @Test
    fun `defaultAttachmentPoint biases toward foreground inside polygon and offscreen check works`() {
        val square = squareOutline(2.0f, 2.0f)
        val (x, z) = PlaneNodeShowcase.defaultAttachmentPoint(square, preferredLocalX = 4.0f, preferredLocalZ = 0f, edgeInsetFactor = 0.45f)
        assertEquals(0.90f, x, 0.05f)
        assertEquals(0f, z, 1e-3f)
        assertTrue(PlaneNodeShowcase.isPointInPolygonXz(square, x, z))

        assertFalse(PlaneNodeShowcase.isAutoPreviewOffscreen(0f, 0f, 0f, -1f, 0.15f, -1.2f))
        assertTrue(PlaneNodeShowcase.isAutoPreviewOffscreen(0f, 0f, 0f, -1f, 0.9f, -1.0f))
    }

    @Test
    fun `formatSurfaceBadge and formatAreaSqMeters format cleanly`() {
        assertEquals("Floor · 2.4 × 1.8 m", PlaneNodeShowcase.formatSurfaceBadge("Floor", 1.8f, 2.4f, Locale.US))
        assertEquals("11.2", PlaneNodeShowcase.formatAreaSqMeters(11.24f, Locale.US))
    }
}
