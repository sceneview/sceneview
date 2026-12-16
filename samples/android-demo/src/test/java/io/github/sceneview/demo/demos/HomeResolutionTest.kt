package io.github.sceneview.demo.demos

import com.google.android.filament.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeResolutionTest {
    @Test
    fun `the running watch can scale both axes together up to native resolution`() {
        val options = homeResolutionOptions(hasClips = true, playing = true, spinning = false)
        assertTrue(options.enabled)
        assertTrue(options.homogeneousScaling)
        assertEquals(0.67f, options.minScale, 0f)
        assertEquals(1f, options.maxScale, 0f)
        assertEquals(View.QualityLevel.MEDIUM, options.quality)
    }

    @Test
    fun `pausing or switching to a still model restores native rendering unless spinning`() {
        assertFalse(homeResolutionOptions(hasClips = true, playing = false, spinning = false).enabled)
        assertFalse(homeResolutionOptions(hasClips = false, playing = true, spinning = false).enabled)
        assertTrue(homeResolutionOptions(hasClips = false, playing = false, spinning = true).enabled)
        assertTrue(homeResolutionOptions(hasClips = true, playing = false, spinning = true).enabled)
    }
}
