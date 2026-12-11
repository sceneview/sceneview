package io.github.sceneview.demo.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.listedDemos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeDemoRailPreviewTest {
    @Test fun `every rail shortcut is registered with a real preview in both themes`() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        for (xr in listOf(false, true)) {
            homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = xr)).demos.forEach { demo ->
                assertEquals(demo, ALL_DEMOS.single { it.id == demo.id })
                for (dark in listOf(false, true)) {
                    val preview = DemoPreviews.resourceFor(demo.id, dark)
                    assertNotNull("${demo.id} has no preview (dark=$dark)", preview)
                    assertEquals("drawable", resources.getResourceTypeName(requireNotNull(preview)))
                }
            }
        }
    }
}
