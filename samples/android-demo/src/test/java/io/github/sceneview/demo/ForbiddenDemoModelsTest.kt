package io.github.sceneview.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The 2026 asset bar: the demo's own screens show real products in the scene of their real use,
 * never a glTF sample asset, a game character or an object set down for no reason. The Khronos
 * and Quaternius samples, the Shiba, the motorcycle helmet, and the antique vase and gilt painting
 * the Contact shadows demo briefly used are banned from every demo screen.
 *
 * The files stay in the APK (the TV app, the iOS demo and the Sketchfab fallbacks read them), so
 * this test reads the demo's Kotlin sources: a banned model may only be named by a file of
 * [PENDING], the screens still being moved off them. That list only shrinks — a new demo, or a
 * cleaned one, that names a banned model fails here.
 */
class ForbiddenDemoModelsTest {

    private val sourceRoot = listOf(File("src/main/java"), File("samples/android-demo/src/main/java"))
        .first { it.isDirectory }

    /** Files that still name a banned model, each with the screen it feeds. Shrink only. */
    private val PENDING: Map<String, String> = mapOf(
        "ARCloudAnchorDemo.kt" to "ar-cloud-anchor: the hosted anchor's model",
        "ARFeatureComparison.kt" to "AR feature comparison: DemoMath.HELMET_ASSET",
        "ARImageDemo.kt" to "ar-image: DemoMath.HELMET_ASSET on the tracked image",
        "ARDepthOfFieldDemo.kt" to "ar-depth-of-field: the subject",
        "ARGeospatialAnchorsDemo.kt" to "ar-geospatial-anchors: terrain and rooftop drops",
        "ARPoseDemo.kt" to "ar-placement Free pose (deep link only)",
        "ARRecordPlaybackDemo.kt" to "ar-rerun: the replayed model",
        "AnimationPhysicsDemo.kt" to "animation-physics: the animated characters",
        "ArDebugView.kt" to "AR debug overlay: the anchor marker",
        "PlacementSceneDemo.kt" to "ar-placement Quick place: the subject",
        "DemoMath.kt" to "HELMET_ASSET: AR image, depth / people occlusion, stabilization",
        "SampleAssets.kt" to "Sketchfab registry: offline fallbacks of streamed models",
    )

    private val sources: List<File> by lazy {
        sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    /**
     * References to a non-private constant that holds a banned path — `DemoMath.HELMET_ASSET`
     * for a constant inside an object, the bare name for a top-level one. A screen that loads
     * the helmet through `DemoMath.HELMET_ASSET` never spells its path, so matching the path
     * alone let ARImageDemo through (#5363 review).
     */
    private val bannedConstantReferences: List<Regex> by lazy {
        sources.flatMap { file ->
            val text = file.readText()
            BANNED_CONSTANT.findAll(text).mapNotNull { match ->
                if (match.groupValues[1].contains("private")) return@mapNotNull null
                val name = match.groupValues[2]
                val indented = match.groupValues[1].startsWith(" ") || match.groupValues[1].startsWith("\t")
                val owner = if (indented) {
                    OBJECT_DECLARATION.findAll(text.substring(0, match.range.first)).lastOrNull()
                        ?.groupValues?.get(1)
                } else {
                    null
                }
                Regex(if (owner != null) "\\b$owner\\.$name\\b" else "\\b$name\\b")
            }.toList()
        }
    }

    private fun namesBannedModel(text: String): Boolean =
        BANNED.containsMatchIn(text) || bannedConstantReferences.any { it.containsMatchIn(text) }

    @Test
    fun `no demo screen outside the pending list names a banned model`() {
        val offenders = sources
            .filter { namesBannedModel(it.readText()) }
            .map { it.name }
            .toSortedSet()
        val unexpected = offenders - PENDING.keys
        assertTrue("banned models named by ${unexpected.joinToString()}", unexpected.isEmpty())
    }

    @Test
    fun `the pending list holds no file that has been cleaned`() {
        // A cleaned file must leave the list, so it cannot quietly take a banned model back.
        val stale = PENDING.keys.filter { name ->
            val file = sources.firstOrNull { it.name == name } ?: return@filter true
            !namesBannedModel(file.readText())
        }
        assertEquals("cleaned files still listed as pending", emptyList<String>(), stale)
    }

    @Test
    fun `the ban recognises every banned family and spares the real products`() {
        listOf(
            "models/khronos_lantern.glb", "models/khronos_toy_car.glb", "models/khronos_fox.glb",
            "models/quaternius_ranger.glb", "models/shiba.glb", "models/moto_helmet_v2.glb",
            "models/polyhaven_antique_ceramic_vase.glb", "models/polyhaven_fancy_picture_frame.glb",
        ).forEach { assertTrue(it, BANNED.containsMatchIn("\"$it\"")) }
        listOf(
            "models/rivet_sloane_sofa.glb", "models/polyhaven_mid_century_lounge_chair.glb",
            "models/polyhaven_wall_clock.glb", "models/polyhaven_metal_stool_02.glb",
        ).forEach { assertTrue(it, !BANNED.containsMatchIn("\"$it\"")) }
    }

    @Test
    fun `a screen that loads a banned model through a constant is caught`() {
        assertTrue(bannedConstantReferences.any { it.containsMatchIn("load(DemoMath.HELMET_ASSET)") })
        // SecondaryCameraDemo's own private HELMET_ASSET is the armchair: not a reference.
        assertTrue(bannedConstantReferences.none { it.containsMatchIn("readBuffer(HELMET_ASSET)") })
    }

    private companion object {
        /** `const val NAME = "models/<banned>.glb"`, with its modifiers and indentation. */
        val BANNED_CONSTANT = Regex(
            "(?m)^([ \\t]*(?:(?:private|internal|public)\\s+)?)const\\s+val\\s+(\\w+)\\s*(?::\\s*String\\s*)?=\\s*" +
                "\"models/(?:khronos_[a-z0-9_]+|quaternius_[a-z0-9_]+|shiba|moto_helmet[a-z0-9_]*|" +
                "polyhaven_antique_ceramic_vase|polyhaven_fancy_picture_frame)\\.glb\"",
        )
        val OBJECT_DECLARATION = Regex("(?m)^[ \\t]*(?:(?:private|internal|public|data)\\s+)*object\\s+(\\w+)")

        val BANNED = Regex(
            "\"models/(khronos_[a-z0-9_]+|quaternius_[a-z0-9_]+|shiba|moto_helmet[a-z0-9_]*|" +
                "polyhaven_antique_ceramic_vase|polyhaven_fancy_picture_frame)\\.glb\"",
        )
    }
}
