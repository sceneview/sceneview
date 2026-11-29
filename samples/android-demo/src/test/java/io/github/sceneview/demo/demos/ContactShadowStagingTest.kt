package io.github.sceneview.demo.demos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Contact Shadow Preview's subjects are real PBR objects, not primitives: a photo-scanned
 * ceramic vase on each side of the comparison and a gilt-framed painting on the wall, both from
 * Poly Haven (CC0). Pins that staging and that both files ship the way every demo model ships —
 * listed in `assets/manifest.json` (fetched at build time) and credited in the generated
 * `CREDITS.md`.
 */
class ContactShadowStagingTest {

    private val repoRoot = listOf(File("../.."), File("."))
        .first { File(it, "assets/manifest.json").isFile }

    private val assetsDir = "samples/android-demo/src/main/assets"

    @Test
    fun `both sides of the comparison are the same real object, and the wall holds a painting`() {
        assertEquals("models/polyhaven_antique_ceramic_vase.glb", CONTACT_VASE_ASSET)
        assertEquals("models/polyhaven_fancy_picture_frame.glb", CONTACT_PAINTING_ASSET)
    }

    @Test
    fun `the subjects ship through the asset manifest`() {
        val manifest = File(repoRoot, "assets/manifest.json").readText()
        listOf(CONTACT_VASE_ASSET, CONTACT_PAINTING_ASSET).forEach { asset ->
            assertTrue("$asset is not in assets/manifest.json", manifest.contains("\"$assetsDir/$asset\""))
        }
    }

    @Test
    fun `the subjects are credited as CC0 Poly Haven scans`() {
        val credits = File(repoRoot, "$assetsDir/CREDITS.md").readText()
        listOf(CONTACT_VASE_ASSET, CONTACT_PAINTING_ASSET).forEach { asset ->
            val line = credits.lines().firstOrNull { it.contains("`$asset`") }
                ?: throw AssertionError("$asset has no line in CREDITS.md")
            assertTrue(line, line.contains("polyhaven.com") && line.contains("CC0-1.0"))
        }
    }

    @Test
    fun `the painting keeps the scan's proportions`() {
        assertEquals(603f / 464f, FRAME_WIDTH_METERS / FRAME_HEIGHT_METERS, 0.001f)
    }

    @Test
    fun `the grounded vase's pool stays clear of its shadowless twin`() {
        // The pool quad, centred under the grounded vase, never reaches the twin's footprint
        // (0.22 m across at VASE_HEIGHT_METERS) — the comparison needs the twin's floor bare.
        val twinNearEdge = 2f * VASE_HALF_SPACING - 0.11f
        assertTrue(SHADOW_QUAD_METERS / 2f < twinNearEdge)
    }
}
