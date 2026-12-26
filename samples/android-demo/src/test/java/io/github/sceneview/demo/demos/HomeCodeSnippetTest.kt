package io.github.sceneview.demo.demos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.home.HomeScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The snippet over Home's scene is a line of code: it names the model that is on stage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeCodeSnippetTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(state: HomeModelViewerState) = rule.setContent {
        SceneViewDemoTheme(darkTheme = false) { HomeScene(state, active = false, onSamples = {}) }
    }

    @Test
    fun `it names the Phoenix at launch`() {
        show(HomeModelViewerState())
        rule.onNodeWithText("SceneView { ModelNode(phoenix) }", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `it names the plant once the plant is chosen`() {
        show(HomeModelViewerState().apply { selectedModel = model("Diffuse Transmission Plant") })
        rule.onNodeWithText("SceneView { ModelNode(plant) }", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `it names no catalogue model over a file from elsewhere`() {
        show(HomeModelViewerState().apply { streamedFileUrl = "file:///cache/chair.glb" })
        rule.onNodeWithText("SceneView { ModelNode(model) }", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a name Kotlin would not compile is model`() {
        val phoenix = BUNDLED_VIEWER_MODELS.first()
        for (name in listOf("Object", "Fun", "When", "The Very Long Class", "3D Printer", "Studio Lamp 2000", "")) {
            assertEquals(name, "model", codeNameOf(phoenix.copy(displayName = name)))
        }
        assertEquals("classic", codeNameOf(phoenix.copy(displayName = "Classic")))
    }

    @Test
    fun `every catalogue model has a short name that compiles, and its own`() {
        val names = BUNDLED_VIEWER_MODELS.map { codeNameOf(it) }
        for (name in names) assertTrue(name, Regex("[a-z][A-Za-z0-9]{2,9}").matches(name))
        assertEquals(names.size, names.toSet().size)
        assertEquals("statue", codeNameOf(model("Gothic Statue")))
        assertEquals("airJordan1", codeNameOf(model("Air Jordan 1")))
        assertEquals("dish", codeNameOf(model("Iridescent Dish")))
        assertEquals("model", codeNameOf(null))
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun `the longest name still shows whole on a narrow phone`() {
        val longest = BUNDLED_VIEWER_MODELS.maxBy { codeNameOf(it).length }
        show(HomeModelViewerState().apply { selectedModel = longest })
        rule.onNodeWithText("SceneView { ModelNode(${codeNameOf(longest)}) }", useUnmergedTree = true).assertIsDisplayed()
    }

    private fun model(name: String) = BUNDLED_VIEWER_MODELS.first { it.displayName == name }
}
