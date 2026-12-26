package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowHomeShotTest {

    @Test
    fun floorHomeShotIsSymmetricAcrossComparisonPair() {
        val portrait = contactShadowHomeShot(strip = false)
        val strip = contactShadowHomeShot(strip = true)

        assertEquals(0f, portrait.azimuthDegrees, 1e-4f)
        assertEquals(0f, strip.azimuthDegrees, 1e-4f)
        assertTrue("Landscape strip camera frames tighter than portrait", strip.distance < portrait.distance)
        assertTrue("Camera elevation should keep floor shadow visible", portrait.elevationDegrees in 18f..35f)
    }

    @Test
    fun tableAndWallShotsFrameTheirSurfaceContextsCleanly() {
        val floor = contactShadowHomePose(ContactShadowSurfaceMode.Floor, strip = false)
        val table = contactShadowHomePose(ContactShadowSurfaceMode.Table, strip = false)
        val wall = contactShadowHomePose(ContactShadowSurfaceMode.Wall, strip = false)

        assertTrue("Table closeup frames closer than Floor", table.distance < floor.distance)
        assertTrue("Table looks down onto tabletop more than Floor", table.elevationDegrees > floor.elevationDegrees)
        assertTrue("Wall framing uses a shallow grazing yaw", wall.azimuthDegrees < 0f)
        assertTrue("Wall framing keeps near-eye elevation", wall.elevationDegrees in 0f..12f)
    }
}
