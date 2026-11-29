package io.github.sceneview.demo.demos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Contact Shadow Preview's subjects are real PBR furniture, not primitives: an industrial
 * metal stool on each side of the comparison and a modern wall clock on the wall, both from
 * Poly Haven (CC0). Pins that staging and that both files ship the way every demo model ships —
 * listed in `assets/manifest.json` (fetched at build time) and credited in the generated
 * `CREDITS.md`.
 */
class ContactShadowStagingTest {

    private val repoRoot = listOf(File("../.."), File("."))
        .first { File(it, "assets/manifest.json").isFile }

    private val assetsDir = "samples/android-demo/src/main/assets"

    @Test
    fun `both sides of the comparison are the same real object, and the wall holds a clock`() {
        assertEquals("models/polyhaven_metal_stool_02.glb", CONTACT_STOOL_ASSET)
        assertEquals("models/polyhaven_wall_clock.glb", CONTACT_CLOCK_ASSET)
    }

    @Test
    fun `the subjects ship through the asset manifest`() {
        val manifest = File(repoRoot, "assets/manifest.json").readText()
        listOf(CONTACT_STOOL_ASSET, CONTACT_CLOCK_ASSET).forEach { asset ->
            assertTrue("$asset is not in assets/manifest.json", manifest.contains("\"$assetsDir/$asset\""))
        }
    }

    @Test
    fun `the subjects are credited as CC0 Poly Haven scans`() {
        val credits = File(repoRoot, "$assetsDir/CREDITS.md").readText()
        listOf(CONTACT_STOOL_ASSET, CONTACT_CLOCK_ASSET).forEach { asset ->
            val line = credits.lines().firstOrNull { it.contains("`$asset`") }
                ?: throw AssertionError("$asset has no line in CREDITS.md")
            assertTrue(line, line.contains("polyhaven.com") && line.contains("CC0-1.0"))
        }
    }

    @Test
    fun `the stool and the clock are drawn at their real size`() {
        // Poly Haven's measurements of the scans: a 47.3 × 44.8 × 45.8 cm stool, a 32 cm clock.
        // 2026-11-29 review: the stool was drawn at 80 % and the clock at nearly twice its size.
        assertEquals(0.473f, STOOL_SIZE_METERS, 0.005f)
        assertEquals(0.458f, STOOL_HEIGHT_METERS, 0.005f)
        assertEquals(0.32f, FRAME_WIDTH_METERS, 0.005f)
    }

    @Test
    fun `the clock stays round`() {
        assertEquals(1f, FRAME_WIDTH_METERS / FRAME_HEIGHT_METERS, 0.001f)
    }

    @Test
    fun `the grounded stool's pool stays clear of its shadowless twin`() {
        // The pool quad, centred under the grounded stool, never reaches the twin's footprint
        // (STOOL_FOOTPRINT_METERS across) — the comparison needs the twin's floor bare.
        val twinNearEdge = 2f * STOOL_HALF_SPACING - STOOL_FOOTPRINT_METERS / 2f
        assertTrue(SHADOW_QUAD_METERS / 2f < twinNearEdge)
    }
}
