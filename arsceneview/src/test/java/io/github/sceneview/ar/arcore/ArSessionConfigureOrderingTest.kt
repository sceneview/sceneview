package io.github.sceneview.ar.arcore

import com.google.ar.core.Config.DepthMode.AUTOMATIC
import com.google.ar.core.Config.DepthMode.DISABLED
import com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source guards for two failures measured on a Pixel 4a: an `UnsupportedConfigurationException`
 * (2026-08-14), and ARCore dying when depth goes off under a running camera (#5931). The native
 * ARCore session cannot be exercised in a JVM test; the android-demo's `ARDepthSwitchTest` switches
 * a real one.
 */
class ArSessionConfigureOrderingTest {

    private val body = File("src/main/java/io/github/sceneview/ar/arcore/ArSession.kt")
        .readText()
        .replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "")
        .replace(Regex("""\s+"""), "")
        .substringAfter("overridefunconfigure(config:Config){")
        .substringBefore("onConfigChanged(this,config)")

    @Test
    fun `depth only goes off once the camera has been off for a second`() {
        for (running in listOf(AUTOMATIC, RAW_DEPTH_ONLY)) {
            assertTrue(keepsDepthRunning(running, DISABLED, cameraOffMillis = 0))
            assertTrue(keepsDepthRunning(running, DISABLED, DEPTH_DRAIN_MILLIS - 1))
            assertFalse(keepsDepthRunning(running, DISABLED, DEPTH_DRAIN_MILLIS))
        }
        assertFalse("depth was off", keepsDepthRunning(DISABLED, DISABLED, cameraOffMillis = 0))
        assertFalse("turned on", keepsDepthRunning(DISABLED, AUTOMATIC, cameraOffMillis = 0))
        assertFalse("another mode", keepsDepthRunning(AUTOMATIC, RAW_DEPTH_ONLY, cameraOffMillis = 0))
    }

    @Test
    fun `ARCore receives the kept depth and the app reads back its own request`() {
        val steps = listOf(
            // ARCore's getConfig() goes through our override, which reads DISABLED for a kept depth.
            "super.getConfig(running)",
            "if(keepDepth)config.depthMode=running.depthMode",
            "super.configure(config)",
            "isDepthKeptRunning=keepDepth",
            "if(keepDepth)config.depthMode=Config.DepthMode.DISABLED",
        )

        assertTrue("a step is missing in $body", steps.all { it in body })
        assertTrue("wrong order in $body", steps == steps.sortedBy { body.indexOf(it) })
    }

    @Test
    fun `no node reads a depth the app turned off`() {
        val readers = File("src/main/java/io/github/sceneview/ar/node").walk()
            .filter { it.extension == "kt" }
            .associate { it.name to it.readText().replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "") }
            .filterValues { Regex("""\b(acquire\w*Depth\w*|hitTestDepth)\(""") in it }
        assertTrue("no depth reader found: $readers", "DepthMeshNode.kt" in readers)
        val unguarded = readers.filterValues { "isDepthKeptRunning" !in it }.keys
        assertTrue("$unguarded read depth without checking isDepthKeptRunning", unguarded.isEmpty())
    }

    @Test
    fun `configuration fallbacks run before ARCore configure`() {
        val nativeConfigure = body.indexOf("super.configure(config)")
        assertTrue("ARSession.configure must delegate to ARCore", nativeConfigure >= 0)

        listOf(
            "config.depthMode=Config.DepthMode.DISABLED",
            "config.lightEstimationMode=Config.LightEstimationMode.DISABLED",
            "config.semanticMode=resolveSemanticMode(",
        ).forEach { fallback ->
            val fallbackIndex = body.indexOf(fallback)
            assertTrue("$fallback must run before super.configure(config)", fallbackIndex in 0 until nativeConfigure)
        }
    }
}
