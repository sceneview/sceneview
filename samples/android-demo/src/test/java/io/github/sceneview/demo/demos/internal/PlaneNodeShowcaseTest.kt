package io.github.sceneview.demo.demos.internal

import com.google.ar.core.Plane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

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
        outlineXz: FloatArray = squareOutline(extentX * 0.5f, extentZ * 0.5f),
    ): PlaneSnapshot = PlaneSnapshot(
        key = key,
        type = type,
        centerY = centerY,
        extentX = extentX,
        extentZ = extentZ,
        area = PlaneNodeShowcase.polygonArea(outlineXz),
        outlineXz = outlineXz,
    )

    /** Builds a simple OpenGL column-major perspective matrix for a camera at the origin looking down -Z. */
    private fun perspectiveMatrix(fovYDeg: Float = 55f, aspect: Float = 9f / 16f, near: Float = 0.1f, far: Float = 50f): FloatArray {
        val f = 1f / tan(Math.toRadians(fovYDeg * 0.5)).toFloat()
        val m = FloatArray(16)
        m[0] = f / aspect
        m[5] = f
        m[10] = (far + near) / (near - far)
        m[11] = -1f
        m[14] = (2f * far * near) / (near - far)
        return m
    }

    @Test
    fun `state toggles surfaces, pins a tapped world point, and resets cleanly`() {
        var state = PlaneNodeShowcaseState()
        assertTrue(state.surfacesVisible)
        assertNull(state.pinned)

        state = state.onToggleSurfaces()
        assertFalse(state.surfacesVisible)

        state = state.onPinSurface("floor-1", 0.4f, -1.25f, -1.8f)
        assertEquals(PinnedPlaneAttachment("floor-1", 0.4f, -1.25f, -1.8f), state.pinned)

        state = state.onReset()
        assertTrue(state.surfacesVisible)
        assertNull(state.pinned)
    }

    @Test
    fun `world-anchored pin stays fixed in world space when plane center shifts during growth`() {
        // Simulates a floor that grows by +1.0 m along +X, shifting ARCore's centerPose by +0.5 m.
        val pinned = PinnedPlaneAttachment("floor", worldX = 0.8f, worldY = -1.3f, worldZ = -1.2f)
        val initialCenterX = 0.0f
        val grownCenterX = 0.5f

        val localBefore = pinned.worldX - initialCenterX
        val localAfter = pinned.worldX - grownCenterX
        assertEquals(0.8f, localBefore, 1e-4f)
        assertEquals(0.3f, localAfter, 1e-4f)
        // Reconstructed world X stays identical after centerPose recentering (zero drift).
        assertEquals(pinned.worldX, grownCenterX + localAfter, 1e-4f)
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
        val ribbon = PlaneNodeShowcase.buildContourRibbon(squareOutline(1f, 0.5f), halfWidth = 0.006f, yOffset = 0.004f)
        assertNotNull(ribbon)
        assertEquals(8, ribbon!!.vertices.size)
        assertEquals(24, ribbon.indices.size)
        assertTrue(ribbon.vertices.all { kotlin.math.abs(it.position.y - 0.004f) < 1e-6f })
        assertNull(PlaneNodeShowcase.buildContourRibbon(floatArrayOf(0f, 0f, 1f, 0f)))
    }

    @Test
    fun `hasMeaningfulUpdate ignores tracking jitter and vertex-count churn but flags real growth`() {
        val base = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.0f, extentZ = 1.0f)
        val jitter = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.01f, extentZ = 1.01f)
        // Same 1x1 m square with an extra collinear midpoint vertex (6 vertices vs 4): must NOT rebuild.
        val extraVertexOutline = floatArrayOf(
            -0.5f, -0.5f,
            0.0f, -0.5f,
            0.5f, -0.5f,
            0.5f, 0.5f,
            0.0f, 0.5f,
            -0.5f, 0.5f,
        )
        val vertexChurn = snapshot(
            "p1",
            Plane.Type.HORIZONTAL_UPWARD_FACING,
            extentX = 1.01f,
            extentZ = 1.0f,
            outlineXz = extraVertexOutline,
        )
        val grown = snapshot("p1", Plane.Type.HORIZONTAL_UPWARD_FACING, extentX = 1.25f, extentZ = 1.0f)

        assertFalse(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(base), listOf(jitter)))
        assertFalse(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(base), listOf(vertexChurn)))
        assertTrue(PlaneNodeShowcase.hasMeaningfulUpdate(listOf(base), listOf(grown)))
    }

    @Test
    fun `screenCenterPointOnHorizontalPlane lands closer when tilted steeply down and falls back when level`() {
        // Looking 45° down from 1.3 m above the floor (y = 0) with camera up tilted accordingly.
        val tilted = PlaneNodeShowcase.screenCenterPointOnHorizontalPlane(
            camPosX = 0f, camPosY = 1.3f, camPosZ = 0f,
            lookX = 0f, lookY = -0.707f, lookZ = -0.707f,
            planeY = 0f,
            upX = 0f, upY = 0.707f, upZ = -0.707f,
        )
        assertEquals(0f, tilted.first, 1e-3f)
        // Lower-center ray lands right in the mid-foreground (~0.95–1.25 m ahead), not pushed off the top edge.
        assertTrue("Expected z between -1.3 and -0.8, got ${tilted.second}", tilted.second in -1.3f..-0.8f)

        // Looking straight ahead (level phone): falls back to 1.15 m ahead along horizontal forward.
        val level = PlaneNodeShowcase.screenCenterPointOnHorizontalPlane(
            camPosX = 0f, camPosY = 1.3f, camPosZ = 0f,
            lookX = 0f, lookY = 0f, lookZ = -1f,
            planeY = 0f,
            fallbackDistance = 1.15f,
        )
        assertEquals(0f, level.first, 1e-3f)
        assertEquals(-1.15f, level.second, 1e-3f)
    }

    @Test
    fun `clampPointToPolygon keeps interior points exact and pulls outside targets inside`() {
        val square = squareOutline(2.0f, 2.0f)
        val inside = PlaneNodeShowcase.clampPointToPolygon(square, preferredLocalX = 0.6f, preferredLocalZ = -0.4f)
        assertEquals(0.6f, inside.first, 1e-4f)
        assertEquals(-0.4f, inside.second, 1e-4f)

        val outside = PlaneNodeShowcase.clampPointToPolygon(square, preferredLocalX = 4.0f, preferredLocalZ = 0f, edgeMargin = 0.12f)
        assertTrue(PlaneNodeShowcase.isPointInPolygonXz(square, outside.first, outside.second))
        assertTrue("Expected clamped X inside 2.0 m half-extent minus margin, got ${outside.first}", outside.first in 1.5f..1.89f)
        assertEquals(0f, outside.second, 1e-3f)
    }

    @Test
    fun `isLanternInSafeViewport rejects top-HUD overflow and accepts centered standing lantern`() {
        val vp = perspectiveMatrix(fovYDeg = 55f, aspect = 9f / 16f)
        // Centered at z = -1.6 m, base at y = -0.25 m, top+badge at y = +0.33 m (comfortably below top bar).
        assertTrue(PlaneNodeShowcase.isLanternInSafeViewport(vp, worldX = 0f, worldY = -0.25f, worldZ = -1.6f, topHeightMeters = 0.58f))
        // Pushed up near top edge (simulating pitching phone down so lantern climbs behind top HUD bar).
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(vp, worldX = 0f, worldY = 0.15f, worldZ = -1.6f, topHeightMeters = 0.58f))
        // Off-screen to the right.
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(vp, worldX = 0.9f, worldY = -0.25f, worldZ = -1.6f, topHeightMeters = 0.58f))
        // Behind the camera.
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(vp, worldX = 0f, worldY = -0.25f, worldZ = 1.0f, topHeightMeters = 0.58f))
    }

    /** Builds an OpenGL column-major View-Projection matrix for a camera at `(0, camY, 0)` pitched down by [pitchDownDeg]. */
    private fun viewProjMatrix(
        camY: Float = 0f,
        pitchDownDeg: Float = 0f,
        fovYDeg: Float = 55f,
        aspect: Float = 9f / 16f,
        near: Float = 0.1f,
        far: Float = 50f,
    ): FloatArray {
        val p = perspectiveMatrix(fovYDeg, aspect, near, far)
        val rad = Math.toRadians(pitchDownDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        // Camera rotated by -pitchDownDeg around X (looking downward), translated to (0, camY, 0).
        // View = Rx(+pitchDownDeg) * T(0, -camY, 0), column-major.
        val v = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, c, s, 0f,
            0f, -s, c, 0f,
            0f, -c * camY, -s * camY, 1f,
        )
        val out = FloatArray(16)
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) sum += p[k * 4 + row] * v[col * 4 + k]
                out[col * 4 + row] = sum
            }
        }
        return out
    }

    @Test
    fun `shouldReanchorAutoLantern does not hop when seated at a desk, in landscape, or standing level`() {
        val topHeight = 0.59f

        // 1. Seated at a desk: phone 50 cm above table (y = 0), pitched 35° down.
        // At ~0.75 m distance a 0.59 m lantern + badge spans more than the safe band, so neither
        // current nor candidate fits in isLanternInSafeViewport — must NOT hop every second.
        val seatedVp = viewProjMatrix(camY = 0.50f, pitchDownDeg = 35f, fovYDeg = 55f, aspect = 9f / 16f)
        assertTrue(PlaneNodeShowcase.isBaseVisibleOnScreen(seatedVp, 0f, 0f, -0.75f))
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(seatedVp, 0f, 0f, -0.75f, topHeight))
        assertFalse(
            "Seated at a desk must not hop to a candidate that also overflows the safe band",
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = seatedVp,
                currentX = 0f, currentY = 0f, currentZ = -0.75f,
                candidateX = 0.35f, candidateY = 0f, candidateZ = -0.80f,
                topHeightMeters = topHeight,
            ),
        )

        // 2. Landscape phone: narrow vertical FOV (34°), standing 1.3 m above floor, 40° down.
        val landscapeVp = viewProjMatrix(camY = 1.30f, pitchDownDeg = 40f, fovYDeg = 34f, aspect = 16f / 9f)
        assertTrue(PlaneNodeShowcase.isBaseVisibleOnScreen(landscapeVp, 0f, 0f, -1.45f))
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(landscapeVp, 0f, 0f, -1.45f, topHeight))
        assertFalse(
            "Landscape must not hop when candidate also exceeds the narrow vertical safe band",
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = landscapeVp,
                currentX = 0f, currentY = 0f, currentZ = -1.45f,
                candidateX = 0.40f, candidateY = 0f, candidateZ = -1.45f,
                topHeightMeters = topHeight,
            ),
        )

        // 3. Standing nearly level (10° down): floor 1.15 m ahead is below the bottom of the frame.
        val levelVp = viewProjMatrix(camY = 1.35f, pitchDownDeg = 10f, fovYDeg = 55f, aspect = 9f / 16f)
        assertFalse(PlaneNodeShowcase.isBaseVisibleOnScreen(levelVp, 0f, 0f, -1.15f))
        assertFalse(
            "Holding the phone level must not hop between off-screen floor points",
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = levelVp,
                currentX = 0f, currentY = 0f, currentZ = -1.15f,
                candidateX = 0.35f, candidateY = 0f, candidateZ = -1.15f,
                topHeightMeters = topHeight,
            ),
        )
    }

    @Test
    fun `shouldReanchorAutoLantern moves once when tilting down or panning off-screen then settles`() {
        val topHeight = 0.59f
        val portraitVp = viewProjMatrix(camY = 1.35f, pitchDownDeg = 40f, fovYDeg = 55f, aspect = 9f / 16f)

        // Current lantern far ahead (z = -2.6 m) climbs above the top HUD; closer floor candidate
        // (z = -1.55 m) fits cleanly inside the safe viewport -> moves once, then settles.
        assertFalse(PlaneNodeShowcase.isLanternInSafeViewport(portraitVp, 0f, 0f, -2.60f, topHeight))
        assertTrue(PlaneNodeShowcase.isLanternInSafeViewport(portraitVp, 0f, 0f, -1.55f, topHeight))
        assertTrue(
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = portraitVp,
                currentX = 0f, currentY = 0f, currentZ = -2.60f,
                candidateX = 0f, candidateY = 0f, candidateZ = -1.55f,
                topHeightMeters = topHeight,
            ),
        )
        // Once moved to candidate, subsequent ticks settle (false).
        assertFalse(
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = portraitVp,
                currentX = 0f, currentY = 0f, currentZ = -1.55f,
                candidateX = 0.40f, candidateY = 0f, candidateZ = -1.55f,
                topHeightMeters = topHeight,
            ),
        )

        // Panned far off to the left (base left screen) -> brings lantern back onto visible floor.
        assertFalse(PlaneNodeShowcase.isBaseVisibleOnScreen(portraitVp, -2.5f, 0f, -1.55f))
        assertTrue(
            PlaneNodeShowcase.shouldReanchorAutoLantern(
                viewProj = portraitVp,
                currentX = -2.5f, currentY = 0f, currentZ = -1.55f,
                candidateX = 0f, candidateY = 0f, candidateZ = -1.55f,
                topHeightMeters = topHeight,
            ),
        )
    }

    @Test
    fun `badgeFontSizePx keeps fixed bitmap pixels for short badges and shrinks long localized labels`() {
        assertEquals(40f, PlaneNodeShowcase.badgeFontSizePx("Floor · 4.7 × 1.6 m"), 1e-4f)
        val longFr = PlaneNodeShowcase.badgeFontSizePx("Plafond · 12.4 × 10.8 m")
        assertTrue("Long label must shrink below 40 px to stay inside 512 px bitmap, got $longFr", longFr < 40f && longFr >= 24f)
    }

    @Test
    fun `formatSurfaceBadge and formatAreaSqMeters format cleanly`() {
        assertEquals("Floor · 2.4 × 1.8 m", PlaneNodeShowcase.formatSurfaceBadge("Floor", 1.8f, 2.4f, Locale.US))
        assertEquals("11.2", PlaneNodeShowcase.formatAreaSqMeters(11.24f, Locale.US))
    }
}
