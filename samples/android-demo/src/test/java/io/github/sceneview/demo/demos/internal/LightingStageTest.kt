package io.github.sceneview.demo.demos.internal

import androidx.compose.ui.graphics.Color
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure stage geometry, sky buckets and time formatting of [LightingStage]. */
class LightingStageTest {

    @Test
    fun `shared orbit elevation and dark floor remain unchanged for ProductConfigurator and Rerun`() {
        assertEquals(20f, LightingStage.ORBIT_ELEVATION_DEGREES, 0f)
        assertEquals(Color(0xFF2A3346), LightingStage.FLOOR_COLOR)
        assertTrue(
            "custom lighting elevation must produce a lower eye height than shared 20° default",
            LightingStage.orbitHeight(2f, elevationDegrees = 13f) < LightingStage.orbitHeight(2f),
        )
    }

    @Test
    fun `light and dark themes supply distinct studio floor tones`() {
        val lightFloor = LightingStage.floorColor(isDark = false)
        val darkFloor = LightingStage.floorColor(isDark = true)
        assertTrue("light floor must be brighter than dark floor", lightFloor.red > darkFloor.red)
    }

    @Test
    fun `sun night bucket uses the starry night sky instead of the rooftop parking lot`() {
        assertEquals("night-sky", LightingStage.skyEnvironmentFor(22f).id)
        assertEquals("night-sky", LightingStage.skyEnvironmentFor(3f).id)
        assertEquals("sunset", LightingStage.skyEnvironmentFor(16.5f).id)
        assertEquals("cloudy", LightingStage.skyEnvironmentFor(12f).id)
        assertEquals(3, LightingStage.skyEnvironmentFiles.toSet().size)
    }

    @Test
    fun `solar hour formats cleanly in 24-hour and 12-hour clock formats`() {
        val format24 = SimpleDateFormat("HH:mm", Locale.FRANCE)
        val format12 = SimpleDateFormat("h:mm a", Locale.US)
        assertEquals("16:30", formatSolarTime(16.5f, format24))
        assertEquals("4:30 PM", formatSolarTime(16.5f, format12))
        assertEquals("00:00", formatSolarTime(0f, format24))
        assertEquals("00:00", formatSolarTime(24f, format24))
        assertEquals("05:30", formatSolarTime(5.5f, format24))
    }
}
