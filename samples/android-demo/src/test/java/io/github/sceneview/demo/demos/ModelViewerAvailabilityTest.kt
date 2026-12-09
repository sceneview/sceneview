package io.github.sceneview.demo.demos

import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.initialDemoMode
import io.github.sceneview.demo.ui.viewer.ViewerScene
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelViewerAvailabilityTest {
    @After
    fun clearLaunchTab() {
        DemoSettings.initialTab = null
    }

    @Test
    fun `the selected viewer model survives a save and restore by its key`() {
        BUNDLED_VIEWER_MODELS.forEach { model ->
            val saved = with(BundledViewerModelSaver) {
                androidx.compose.runtime.saveable.SaverScope { true }.save(model)
            }
            assertEquals(model, saved?.let { BundledViewerModelSaver.restore(it) })
        }
        assertNull(BundledViewerModelSaver.restore("not-a-bundled-model"))
    }

    @Test
    fun `a keyless picker offers no scenes`() {
        assertTrue(ViewerScene.available(apiKey = null).isEmpty())
        assertEquals(listOf(ModelViewerMode.Single), ModelViewerMode.available(apiKey = null))
    }

    @Test
    fun `a keyed picker offers the Park with its streamed capture`() {
        assertEquals(listOf(ViewerScene.Park), ViewerScene.available(apiKey = "test-key"))
        assertEquals(R.drawable.model_picker_park_streamed, ViewerScene.Park.preview)
        assertEquals(ModelViewerMode.entries, ModelViewerMode.available(apiKey = "test-key"))
    }

    @Test
    fun `keyless legacy Park and explicit tab launches open a single model and consume the tab`() {
        // Both URI routing and the demo extra use resolveInitialTab before entering the viewer.
        for ((id, tab) in listOf("multi-model" to null, "model-viewer" to "1", "multi-model" to "1")) {
            DemoSettings.initialTab = DeepLinkRouter.resolveInitialTab(id, tab)
            assertEquals(1, DemoSettings.initialTab)
            assertEquals(
                ModelViewerMode.Single,
                initialDemoMode(ModelViewerMode.available(apiKey = null), ModelViewerMode.Single),
            )
            assertNull("a later catalogue launch must not inherit the Park tab", DemoSettings.initialTab)
        }
    }

    @Test
    fun `a keyed legacy Park launch still opens Multi`() {
        DemoSettings.initialTab = DeepLinkRouter.resolveInitialTab("multi-model", null)
        assertEquals(
            ModelViewerMode.Multi,
            initialDemoMode(ModelViewerMode.available(apiKey = "test-key"), ModelViewerMode.Single),
        )
        assertNull(DemoSettings.initialTab)
    }

    @Test
    fun `keyless catalogue launches and invalid tabs open a single model`() {
        for (tab in listOf(null, 0, 1, 2, -1)) {
            DemoSettings.initialTab = tab
            assertEquals(
                ModelViewerMode.Single,
                initialDemoMode(ModelViewerMode.available(apiKey = null), ModelViewerMode.Single),
            )
            assertNull(DemoSettings.initialTab)
        }
    }
}
