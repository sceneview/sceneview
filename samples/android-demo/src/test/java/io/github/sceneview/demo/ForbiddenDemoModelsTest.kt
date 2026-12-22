package io.github.sceneview.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Approved showcase only: legacy test samples and every seat remain excluded from demo screens. */
class ForbiddenDemoModelsTest {

    private val sourceRoot = listOf(File("src/main/java"), File("samples/android-demo/src/main/java"))
        .first { it.isDirectory }

    /** Files that still name a banned model, each with the screen it feeds. Shrink only. */
    private val PENDING: Map<String, String> = mapOf(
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
        constantReferences(sources.map { it.readText() })
    }

    private fun constantReferences(texts: List<String>): List<Regex> =
        texts.flatMap { text ->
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
    fun `the ban recognises furniture and retired samples but allows the approved showcase`() {
        listOf(
            "models/khronos_toy_car.glb", "models/khronos_fox.glb",
            "models/quaternius_ranger.glb",
            "models/rivet_sloane_sofa.glb", "models/rivet_aiden_armchair.glb",
            "models/rivet_arc_floor_lamp.glb", "models/wishbone_chair.glb",
            "models/polyhaven_mid_century_lounge_chair.glb", "models/polyhaven_green_chair_01.glb",
            "models/polyhaven_modern_arm_chair_01.glb", "models/polyhaven_metal_stool_02.glb",
            "models/khronos_anisotropy_barn_lamp.glb",
            "models/polyhaven_fancy_picture_frame.glb",
        ).forEach { assertTrue(it, BANNED.containsMatchIn("\"$it\"")) }
        listOf(
            "models/khronos_car_concept.glb", "models/khronos_materials_variants_shoe.glb",
            "models/khronos_diffuse_transmission_plant.glb", "models/khronos_sunglasses.glb",
            "models/khronos_chronograph_watch.glb", "models/phoenix_bird.glb",
            "models/khronos_lantern.glb", "models/khronos_iridescent_dish.glb",
            "models/shiba.glb", "models/moto_helmet_v2.glb", "models/polyhaven_antique_ceramic_vase.glb",
            "models/polyhaven_gothic_statue.glb",
        ).forEach { assertTrue(it, !BANNED.containsMatchIn("\"$it\"")) }
    }

    @Test
    fun `a screen that loads a banned model through a constant is caught`() {
        val references = constantReferences(
            listOf(
                "internal object DemoMath {\n    const val HELMET_ASSET = \"models/khronos_fox.glb\"\n}",
                "internal const val QUICK_PLACE_ASSET = \"models/khronos_toy_car.glb\"",
                "private const val FOX_ASSET = \"models/khronos_fox.glb\"",
            ),
        )
        assertTrue(references.any { it.containsMatchIn("load(DemoMath.HELMET_ASSET)") })
        assertTrue(references.any { it.containsMatchIn("load(QUICK_PLACE_ASSET)") })
        // A private constant only matters in its own file, which already spells the path; and
        // A bare name never refers to the qualified constant inside DemoMath.
        assertTrue(references.none { it.containsMatchIn("readBuffer(HELMET_ASSET)") })
        assertTrue(references.none { it.containsMatchIn("load(FOX_ASSET)") })
    }

    private companion object {
        /** `const val NAME = "models/<banned>.glb"`, with its modifiers and indentation. */
        val BANNED_CONSTANT = Regex(
            "(?m)^([ \\t]*(?:(?:private|internal|public)\\s+)?)const\\s+val\\s+(\\w+)\\s*(?::\\s*String\\s*)?=\\s*" +
                "\"models/(?:khronos_(?!(?:car_concept|materials_variants_shoe|diffuse_transmission_plant|sunglasses|chronograph_watch|lantern|iridescent_dish)\\.glb)[a-z0-9_]+|quaternius_[a-z0-9_]+|" +
                "polyhaven_fancy_picture_frame|rivet_(?:aiden_armchair|sloane_sofa|arc_floor_lamp)|wishbone_chair|polyhaven_(?:mid_century_lounge_chair|modern_arm_chair_01|green_chair_01|metal_stool_02))\\.glb\"",
        )
        val OBJECT_DECLARATION = Regex("(?m)^[ \\t]*(?:(?:private|internal|public|data)\\s+)*object\\s+(\\w+)")

        val BANNED = Regex(
            "\"models/(khronos_(?!(?:car_concept|materials_variants_shoe|diffuse_transmission_plant|sunglasses|chronograph_watch|lantern|iridescent_dish)\\.glb)[a-z0-9_]+|quaternius_[a-z0-9_]+|" +
                "polyhaven_fancy_picture_frame|rivet_(?:aiden_armchair|sloane_sofa|arc_floor_lamp)|wishbone_chair|polyhaven_(?:mid_century_lounge_chair|modern_arm_chair_01|green_chair_01|metal_stool_02))\\.glb\"",
        )
    }
}
