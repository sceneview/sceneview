package io.github.sceneview.demo.common

import io.github.sceneview.demo.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DemoStringsTest {
    @Test @Config(qualifiers = "en-rUS")
    fun `a format pattern can be read before its caller supplies the number`() {
        val strings = RuntimeEnvironment.getApplication().resources.demoStrings()
        assertEquals("%,d points", strings.get(R.string.ui_d_points))
    }

    @Test @Config(qualifiers = "fr")
    fun `presentation models read the Android French resources`() {
        val strings = RuntimeEnvironment.getApplication().resources.demoStrings()
        assertEquals("Lumière", strings.get(R.string.home_scene_light))
        assertEquals("Modèle 2", strings.get(R.string.ui_model_1_s, 2))
    }
}
