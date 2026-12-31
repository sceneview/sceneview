package io.github.sceneview.demo

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.demos.LightingRig
import io.github.sceneview.demo.demos.ModelViewerMode
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.DemoRecipes
import io.github.sceneview.demo.ui.leadingImports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** "Get the code" gives the code of the scene on screen, whichever mode of the demo it is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class DemoModeCodeTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** The demos that switch scenes without a [DemoModeHost], with the code of each scene. */
    private val ownModes: Map<String, List<Pair<String, DemoModeCode>>> = mapOf(
        "model-viewer" to ModelViewerMode.entries.map { it.name to it.code },
        "lighting" to LightingRig.entries.map { it.name to it.code },
    )

    private val hostModes: Map<String, List<Pair<String, DemoModeCode>>> =
        ALL_DEMOS.filter { it.modes.isNotEmpty() }
            .associate { demo -> demo.id to demo.modes.map { it.key to DemoModeCode(it.recipe, it.sourcePath) } }

    @Test
    fun `each mode of every demo has a decided recipe`() {
        // A new mode fails here until someone decides which recipe shows its scene, or none.
        val expected = mapOf(
            "ar-cloud-anchor" to mapOf("cloud-anchors" to null, "collaborative" to null),
            "ar-geospatial-anchors" to mapOf("terrain" to null, "streetscape" to null),
            "ar-rerun" to mapOf("rerun" to null, "session-mp4" to null),
            "ar-xr" to mapOf("hands" to null, "face" to null),
            "camera-gestures" to mapOf("camera" to "editable-model", "pip" to null),
            "finger-drawing" to mapOf("3d" to "finger-drawing", "ar" to null),
            "lighting" to mapOf("Image" to "environment-lighting", "Studio" to null, "Sun" to null),
            "model-viewer" to mapOf("Single" to "model-viewer", "Multi" to "multi-model"),
            "rolling-balls" to mapOf("balls" to "physics", "pendulum" to null, "table" to null),
            "two-d-in-three-d" to mapOf("inspect" to "two-d-in-three-d", "media" to "two-d-in-three-d"),
        )
        val actual = (hostModes + ownModes).mapValues { (_, modes) -> modes.associate { (key, code) -> key to code.recipe } }
        assertEquals(expected, actual)
    }

    @Test
    fun `a mode shows a recipe that the app has, and the card opens on its own`() {
        for ((id, modes) in hostModes + ownModes) {
            val demo = ALL_DEMOS.single { it.id == id }
            assertEquals("$id opens on the mode of its card's recipe", demo.recipe, modes.first().second.recipe)
            for ((key, code) in modes) {
                val shown = demo.showing(code)
                assertEquals("$id/$key", code.recipe, DemoRecipes.forDemo(shown)?.slug)
                assertTrue("$id/$key: no file ${shown.sourcePath}", File(checkNotNull(shown.sourcePath)).isFile)
            }
        }
    }

    @Test
    fun `no demo has modes that this test does not know`() {
        val main = File("src/main/java/io/github/sceneview/demo")
        val hosts = File(main, "fragments").listFiles().orEmpty()
            .filter { "DemoModeHost(" in it.readText() }
            .map { Regex("""\bid = "([^"]+)"""").find(it.readText())!!.groupValues[1] }
        assertEquals("each card with a DemoModeHost passes modes = modes", hosts.toSet(), hostModes.keys)
        // Demos with modes of their own open one from a deep link through `initialDemoMode`.
        val own = File(main, "demos").walk().filter { it.isFile && "initialDemoMode(" in it.readText() }.map { it.name }
        assertEquals(
            "a new demo with modes passes modeCode to its DemoScaffold and joins ownModes",
            // Cosmos has no recipe, and the modes of the geospatial anchors are its card's.
            setOf("ARGeospatialAnchorsDemo.kt", "CosmosDemo.kt", "LightingDemo.kt", "ModelViewerDemo.kt"),
            own.toSet(),
        )
    }

    @Test
    fun `the code button follows the mode of a card`() {
        val modes = ALL_DEMOS.single { it.id == "rolling-balls" }.modes
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSampleId provides "rolling-balls") {
                    DemoModeHost(modes = modes, tabToMode = emptyMap()) {
                        DemoScaffold(title = "Rolling balls", onBack = {}) { Box(Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
        for (mode in listOf("pendulum", "table")) {
            rule.onNodeWithTag("demo_mode_$mode").performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
        }
        rule.onNodeWithTag("demo_mode_balls").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed()
    }

    @Test
    fun `the code sheet follows the scene of a demo without a mode host`() {
        var code by mutableStateOf(ModelViewerMode.Multi.code)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSampleId provides "model-viewer") {
                    DemoScaffold(title = "Park", onBack = {}, modeCode = code) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).performClick()
        rule.waitForIdle()
        val park = DemoRecipes.all.single { it.slug == "multi-model" }
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET)
            .assertTextContains(park.kotlinCode.drop(leadingImports(park.kotlinCode).length))
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_CLOSE).performClick()
        rule.runOnIdle { code = LightingRig.Sun.code }
        rule.waitForIdle()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
    }
}
