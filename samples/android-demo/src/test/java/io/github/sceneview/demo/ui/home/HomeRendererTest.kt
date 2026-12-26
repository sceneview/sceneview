package io.github.sceneview.demo.ui.home

import io.github.sceneview.utils.GlRenderer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Home starts no engine on the legacy SwiftShader (#4411). `HomeHeroEngineTest` proves that Home
 * makes no viewer when its scene is not live, `HomeScenePosterTest` that it shows its still.
 */
class HomeRendererTest {

    @Test fun `only the legacy SwiftShader keeps Home on its still`() {
        assertFalse(homeRendersOn(GlRenderer("Google Inc.", "Google SwiftShader", "OpenGL ES 3.0 SwiftShader 4.1.0.7")))
        // The emulator our CI runs on has SwiftShader in its name too, and renders Home.
        assertTrue(
            homeRendersOn(
                GlRenderer(
                    vendor = "Google (Google Inc.)",
                    renderer = "Android Emulator OpenGL ES Translator (Google SwiftShader)",
                    version = "OpenGL ES 3.0 (OpenGL ES 3.0 SwiftShader 4.0.0.1)",
                ),
            ),
        )
        assertTrue(homeRendersOn(GlRenderer("Qualcomm", "Adreno (TM) 740", "OpenGL ES 3.2")))
        assertTrue(homeRendersOn(null))
    }

    /** The first check stayed in the code but lost its only caller when Home was rebuilt (#5451). */
    @Test fun `the live Home scene waits for that answer`() {
        val path = "src/main/java/io/github/sceneview/demo/ui/RootScreen.kt"
        val root = (File(path).takeIf { it.isFile } ?: File("samples/android-demo/$path")).readText()
        assertTrue(root.contains("val canRender by HomeRenderer.canRender.collectAsState()"))
        assertTrue(root.contains("val liveScene = sceneActive && canRender &&"))
        assertTrue(root.contains("active = liveScene,"))
    }
}
