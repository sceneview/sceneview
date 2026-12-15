package io.github.sceneview.demo.demos

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Compose wiring that cannot be exercised by instantiating the native renderer on the JVM. */
class ViewerWiringTest {
    private val source = File("src/main/java/io/github/sceneview/demo").takeIf { it.isDirectory }
        ?: File("samples/android-demo/src/main/java/io/github/sceneview/demo")
    private val viewer = File(source, "demos/ModelViewerDemo.kt").readText()

    @Test fun `a rejected file cannot inherit a bundled render or title and offers both exits`() {
        assertFalse(viewer.contains("activeModelInstance = streamedModelInstance ?: hdModel?.instance ?: bundledModelInstance"))
        assertFalse(viewer.contains("title = openedFile?.displayName"))
        assertTrue(viewer.contains("it.location == presentedLocation"))
        assertTrue(viewer.contains("onRetry = { fileAttempt++ }"))
        assertTrue(viewer.contains("onChooseModel = { modelSheetOpen = true }"))
    }

    @Test fun `home waits for usable pixels with a visible retry and permits neutral lighting`() {
        assertTrue(viewer.contains("delay(FIRST_FRAME_SCRIM_TIMEOUT_MS)"))
        assertTrue(viewer.contains("onRetry = onRetryHome"))
        assertTrue(viewer.contains("key(homeAttempt)"))
        assertTrue(viewer.contains("homeCapture?.hasPresentedFrame == true"))
        assertTrue(viewer.contains("lightingFailed || litEnvironmentPath == requestedEnvironment.assetPath"))
    }

    @Test fun `home selectors open without a frame and unavailable controls are disabled at the dock`() {
        val dock = viewer.substringAfter("dock = listOf(").substringBefore("// The animation bar")
        assertFalse(dock.contains("return@DockItem"))
        assertTrue(dock.contains("enabled = renderReady"))
        assertTrue(viewer.contains("enabled = canViewInAr("))
        val inactive = File(source, "ui/home/HomeScene.kt").readText().substringAfter("dock = listOf(")
        assertEquals(5, Regex("enabled = false").findAll(inactive).count())
    }

    @Test fun `both viewer sections bind Android Back and the arrow to the same action before scaffold handlers`() {
        for (name in listOf("SingleModelSection", "MultiModelSection")) {
            val section = viewer.substringAfter("private fun $name(")
            val beforeScaffold = section.substringBefore("DemoScaffold(")
            assertTrue(beforeScaffold.contains("BackHandler("))
            assertTrue(beforeScaffold.contains("onBack = navigateBack"))
            assertTrue(section.substringAfter("DemoScaffold(").substringBefore("assetSource =")
                .contains("onBack = navigateBack"))
        }
    }
}
