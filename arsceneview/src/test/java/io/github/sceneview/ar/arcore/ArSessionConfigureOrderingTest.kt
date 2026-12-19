package io.github.sceneview.ar.arcore

import com.google.ar.core.Config.DepthMode.AUTOMATIC
import com.google.ar.core.Config.DepthMode.DISABLED
import com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source guards for two failures measured on a Pixel 4a: an `UnsupportedConfigurationException`
 * (2026-08-14), and ARCore dying when its depth mode changes under a running camera (#5931). The
 * native ARCore session cannot be exercised in a JVM test; the android-demo's `ARDepthSwitchTest`
 * switches a real one.
 */
class ArSessionConfigureOrderingTest {

    private val body = File("src/main/java/io/github/sceneview/ar/arcore/ArSession.kt")
        .readText()
        .replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "")
        .replace(Regex("""\s+"""), "")
        .substringAfter("overridefunconfigure(config:Config){")
        .substringBefore("onConfigChanged(this,config)")

    @Test
    fun `a running depth mode only changes once the camera has been off for a second`() {
        val modes = listOf(DISABLED, AUTOMATIC, RAW_DEPTH_ONLY)
        for (running in modes) for (requested in modes) {
            val kept = KeptDepth(running, requested)
            val changesRunningDepth = running != DISABLED && requested != running
            assertEquals("$kept, camera on", changesRunningDepth, kept.isNeeded(cameraOffMillis = 0))
            assertEquals("$kept, draining", changesRunningDepth, kept.isNeeded(DEPTH_DRAIN_MILLIS - 1))
            assertFalse("$kept, drained", kept.isNeeded(DEPTH_DRAIN_MILLIS))
        }
    }

    @Test
    fun `SceneView reads nothing once the app turned depth off, else the raw depth both modes have`() {
        assertEquals(DISABLED, KeptDepth(running = AUTOMATIC, requested = DISABLED).readable)
        assertEquals(DISABLED, KeptDepth(running = RAW_DEPTH_ONLY, requested = DISABLED).readable)
        assertEquals(RAW_DEPTH_ONLY, KeptDepth(running = AUTOMATIC, requested = RAW_DEPTH_ONLY).readable)
        assertEquals(RAW_DEPTH_ONLY, KeptDepth(running = RAW_DEPTH_ONLY, requested = AUTOMATIC).readable)
    }

    @Test
    fun `ARCore receives the kept depth and the app reads back its own request`() {
        val steps = listOf(
            // ARCore's getConfig() goes through our override, which hides the mode it really runs.
            "super.getConfig(running)",
            "if(kept!=null)config.depthMode=kept.running",
            "super.configure(config)",
            "keptDepth=kept",
            "if(kept!=null)config.depthMode=kept.requested",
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
        val unguarded = readers.filterValues { "isDepthTurnedOff" !in it }.keys
        assertTrue("$unguarded read depth without checking isDepthTurnedOff", unguarded.isEmpty())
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
