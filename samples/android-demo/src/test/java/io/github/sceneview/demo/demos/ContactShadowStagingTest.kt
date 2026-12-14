package io.github.sceneview.demo.demos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the lantern/clock comparison, release-manifest membership and each subject's attribution. */
class ContactShadowStagingTest {

    private val repoRoot = listOf(File("../.."), File("."))
        .first { File(it, "assets/manifest.json").isFile }

    private val assetsDir = "samples/android-demo/src/main/assets"

    @Test
    fun `both sides of the comparison are the same real object, and the wall holds a clock`() {
        assertEquals("models/khronos_lantern.glb", CONTACT_SUBJECT_ASSET)
        assertEquals("models/polyhaven_wall_clock.glb", CONTACT_CLOCK_ASSET)
    }

    @Test
    fun `the subjects ship through the asset manifest`() {
        val manifest = File(repoRoot, "assets/manifest.json").readText()
        listOf(CONTACT_SUBJECT_ASSET, CONTACT_CLOCK_ASSET).forEach { asset ->
            assertTrue("$asset is not in assets/manifest.json", manifest.contains("\"$assetsDir/$asset\""))
        }
    }

    @Test
    fun `the subjects carry their own attribution`() {
        val credits = File(repoRoot, "$assetsDir/CREDITS.md").readText()
        listOf(CONTACT_SUBJECT_ASSET, CONTACT_CLOCK_ASSET).forEach { asset ->
            val line = credits.lines().firstOrNull { it.contains("`$asset`") }
                ?: throw AssertionError("$asset has no line in CREDITS.md")
            if (asset == CONTACT_SUBJECT_ASSET) {
                assertTrue(line, line.contains("CC-BY-4.0") || line.contains("CC0-1.0"))
            } else assertTrue(line, line.contains("polyhaven.com") && line.contains("CC0-1.0"))
        }
    }

    @Test
    fun `the lantern preview and the clock keep their comparison dimensions`() {
        // The half-metre lantern fits a conservative cube; live labels use loaded bounds.
        assertEquals(0.5f, SUBJECT_SIZE_METERS, 0.005f)
        assertEquals(0.5f, SUBJECT_HEIGHT_METERS, 0.005f)
        assertEquals(0.32f, FRAME_WIDTH_METERS, 0.005f)
    }

    @Test
    fun `the clock stays round`() {
        assertEquals(1f, FRAME_WIDTH_METERS / FRAME_HEIGHT_METERS, 0.001f)
    }

    @Test
    fun `the grounded subject's pool stays clear of its shadowless twin`() {
        // The pool quad, centred under the grounded subject, never reaches the twin's footprint
        // (SUBJECT_FOOTPRINT_METERS across) — the comparison needs the twin's floor bare.
        val twinNearEdge = 2f * SUBJECT_HALF_SPACING - SUBJECT_FOOTPRINT_METERS / 2f
        assertTrue(SHADOW_QUAD_METERS / 2f < twinNearEdge)
    }
}
