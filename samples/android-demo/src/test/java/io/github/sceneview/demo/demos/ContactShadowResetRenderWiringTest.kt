package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source-level wiring contracts for [ContactShadowPreviewDemo]:
 * - Reset and mode changes must wake the parked render-on-demand scene (#4346).
 * - Only `SceneView(onFrame = ...)` may register `onFrame`, never a `Node` (#4450).
 * - Every `ContactShadow` must pass a constant `size` so animation scales the node on GPU instead
 *   of reconstructing its Filament material and vertex buffer 60 times a second.
 * - The labels are made again when their size changes: a `TextNode` keeps the one it was made with.
 */
class ContactShadowResetRenderWiringTest {

    private val source: String = listOf(
        File("src/main/java/io/github/sceneview/demo/demos/ContactShadowPreviewDemo.kt"),
        File("samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ContactShadowPreviewDemo.kt"),
    ).first { it.exists() }.readText()

    private val demoBody: String = source
        .substringAfter("fun ContactShadowPreviewDemo(", missingDelimiterValue = "")
        .substringBefore("\n/**\n * Extracted camera sync effect")

    @Test
    fun demoBodyIsLocated() {
        assertTrue(
            "ContactShadowPreviewDemo was renamed or moved — update this contract.",
            demoBody.contains("SceneView("),
        )
    }

    @Test
    fun demoWiresCameraSyncEffectToSceneRenderInvalidator() {
        val syncCall = Regex(
            """ContactShadowCameraSyncEffect\([^)]*cameraHomeGeneration\s*=\s*demoState\.cameraHomeGeneration[^)]*requestRender\s*=\s*renderInvalidator::requestRender""",
            RegexOption.DOT_MATCHES_ALL,
        )
        assertEquals(
            "ContactShadowPreviewDemo must call ContactShadowCameraSyncEffect wired to demoState.cameraHomeGeneration and renderInvalidator::requestRender (#4346).",
            1,
            syncCall.findAll(demoBody).count(),
        )
        assertTrue(
            "The renderInvalidator woken by camera sync must be the one handed to SceneView.",
            demoBody.contains("val renderInvalidator = rememberRenderInvalidator()") &&
                Regex("""SceneView\([^{]*?renderInvalidator = renderInvalidator,""", RegexOption.DOT_MATCHES_ALL)
                    .containsMatchIn(demoBody),
        )
    }

    @Test
    fun noNodeHoldsTheRenderLoopAwake() {
        assertEquals(
            "Only SceneView may set onFrame; a Node.onFrame keeps the scene from parking (#4450).",
            1,
            Regex("""\bonFrame\s*=""").findAll(source).count(),
        )
        assertTrue(
            "The sole onFrame must belong to SceneView.",
            Regex("""SceneView\([^{]*?onFrame = sceneOnFrame,""", RegexOption.DOT_MATCHES_ALL)
                .containsMatchIn(demoBody),
        )
    }

    @Test
    fun contactShadowNodesNeverPassDynamicSpreadInSize() {
        val shadowCalls = Regex("""ContactShadow\((.*?)\)""", RegexOption.DOT_MATCHES_ALL)
            .findAll(source)
            .map { it.groupValues[1] }
            .toList()
        assertTrue("Expected ContactShadow calls in ContactShadowPreviewDemo.kt", shadowCalls.size >= 4)
        shadowCalls.forEach { args ->
            val sizeLine = args.lines().firstOrNull { it.contains("size =") }.orEmpty()
            assertFalse(
                "ContactShadow size must stay constant (use scale for spread) to avoid rebuilding the node per frame: $sizeLine",
                sizeLine.contains("spread") || sizeLine.contains("gap"),
            )
        }
    }

    @Test
    fun comparisonLabelsAreMadeAgainAtTheSizeOfTheSurface() {
        val labels = source.substringAfter("private fun SceneScope.ComparisonLabels(").substringBefore("\n}\n")
        assertTrue("The label's size must come from `width`.", labels.contains("widthMeters = width,"))
        assertTrue(
            "From the floor to the wall the labels grow: `width` belongs in their key.",
            Regex("""key\(width, [^)]*\) \{\s*TextNode\(""").containsMatchIn(labels),
        )
    }
}
