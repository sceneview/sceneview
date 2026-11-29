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

    @Test
    fun `no demo screen outside the pending list names a banned model`() {
        val offenders = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { BANNED.containsMatchIn(it.readText()) }
            .map { it.name }
            .toSortedSet()
        val unexpected = offenders - PENDING.keys
        assertTrue("banned models named by ${unexpected.joinToString()}", unexpected.isEmpty())
    }

    @Test
    fun `the pending list holds no file that has been cleaned`() {
        // A cleaned file must leave the list, so it cannot quietly take a banned model back.
        val stale = PENDING.keys.filter { name ->
            val file = sourceRoot.walkTopDown().firstOrNull { it.isFile && it.name == name }
                ?: return@filter true
            !BANNED.containsMatchIn(file.readText())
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

    private companion object {
        val BANNED = Regex(
            "\"models/(khronos_[a-z0-9_]+|quaternius_[a-z0-9_]+|shiba|moto_helmet[a-z0-9_]*|" +
                "polyhaven_antique_ceramic_vase|polyhaven_fancy_picture_frame)\\.glb\"",
        )
    }
}
