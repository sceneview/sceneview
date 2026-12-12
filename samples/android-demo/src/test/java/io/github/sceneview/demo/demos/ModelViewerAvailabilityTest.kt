package io.github.sceneview.demo.demos

import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.initialDemoMode
import io.github.sceneview.demo.ui.viewer.ViewerScene
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelViewerAvailabilityTest {
    @After
    fun clearLaunchTab() {
        DemoSettings.initialTab = null
    }

    @Test
    fun `the selected viewer model survives a save and restore by its key`() {
        (BUNDLED_VIEWER_MODELS + HOME_PRISM_MODEL).forEach { model ->
            val saved = with(BundledViewerModelSaver) {
                androidx.compose.runtime.saveable.SaverScope { true }.save(model)
            }
            assertEquals(model, saved?.let { BundledViewerModelSaver.restore(it) })
        }
        assertNull(BundledViewerModelSaver.restore("not-a-bundled-model"))
    }

    @Test
    fun `the proxy picker offers Park without a client key`() {
        assertEquals(listOf(ViewerScene.Park), ViewerScene.available())
        assertEquals(R.drawable.model_picker_park_streamed, ViewerScene.Park.preview)
        assertEquals(ModelViewerMode.entries, ModelViewerMode.available())
    }

    @Test
    fun `legacy Park and explicit tab launches open Multi and consume the tab`() {
        // Both URI routing and the demo extra use resolveInitialTab before entering the viewer.
        for ((id, tab) in listOf("multi-model" to null, "model-viewer" to "1", "multi-model" to "1")) {
            DemoSettings.initialTab = DeepLinkRouter.resolveInitialTab(id, tab)
            assertEquals(1, DemoSettings.initialTab)
            assertEquals(
                ModelViewerMode.Multi,
                initialDemoMode(ModelViewerMode.available(), ModelViewerMode.Single),
            )
            assertNull("a later catalogue launch must not inherit the Park tab", DemoSettings.initialTab)
        }
    }

    @Test
    fun `a legacy Park launch opens Multi without a client key`() {
        DemoSettings.initialTab = DeepLinkRouter.resolveInitialTab("multi-model", null)
        assertEquals(
            ModelViewerMode.Multi,
            initialDemoMode(ModelViewerMode.available(), ModelViewerMode.Single),
        )
        assertNull(DemoSettings.initialTab)
    }

    @Test
    fun `catalogue launches and invalid tabs open a single model`() {
        for (tab in listOf(null, 0, 2, -1)) {
            DemoSettings.initialTab = tab
            assertEquals(
                ModelViewerMode.Single,
                initialDemoMode(ModelViewerMode.available(), ModelViewerMode.Single),
            )
            assertNull(DemoSettings.initialTab)
        }
    }
}
