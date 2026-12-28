package io.github.sceneview.demo.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class DemoCodeSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun everyLinkedDemoHasItsRecipeInTheApp() {
        val linked = ALL_DEMOS.filter { it.recipe != null }
        assertTrue("Expected at least 10 linked demos", linked.size >= 10)
        // Park, wall placement and the points of the configurator are modes with their own recipe.
        val modeRecipes = setOf("multi-model", "ar-wall-placement", "hotspots")
        assertEquals(linked.map { it.recipe }.toSet() + modeRecipes, DemoRecipes.all.map { it.slug }.toSet())
        for (demo in linked) assertEquals(demo.recipe, DemoRecipes.forDemo(demo)?.slug)
        for (recipe in DemoRecipes.all) {
            assertTrue("Missing Kotlin snippet for ${recipe.slug}", recipe.kotlinCode.contains("@Composable"))
            assertTrue("Missing AI prompt for ${recipe.slug}", recipe.prompt.isNotBlank())
            assertTrue(
                "Invalid artifact for ${recipe.slug}: ${recipe.artifact}",
                recipe.artifact == "sceneview" || recipe.artifact == "arsceneview",
            )
            val dep = recipe.dependencyLine("4.82.1-debug")
            assertEquals("implementation(\"io.github.sceneview:${recipe.artifact}:4.82.1\")", dep)
        }
        val pointAndAsk = DemoRecipes.all.single { it.slug == "point-and-ask" }
        assertEquals(
            "implementation(\"io.github.sceneview:arsceneview:4.82.1\")\n" +
                "implementation(\"com.google.mlkit:genai-prompt:1.0.0\")",
            pointAndAsk.dependencyBlock("4.82.1-debug"),
        )
        val demo = linked.first()
        assertNull(DemoRecipes.forDemo(demo.copy(recipe = null)))
        assertNull("Get the code opens the page then", DemoRecipes.forDemo(demo.copy(recipe = "not-bundled")))
        assertNull(DemoRecipes.forDemo(null))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // measures text as a phone does
    fun demoScaffoldShowsCodeButtonForRecipeDemoAndCopiesKotlinSnippet() {
        val expectedRecipe = requireNotNull(DemoRecipes.forDemo(ALL_DEMOS.find { it.id == "model-viewer" }))
        rule.setContent {
            SceneViewDemoTheme(darkTheme = true) {
                CompositionLocalProvider(LocalSampleId provides "model-viewer") {
                    DemoScaffold(title = "Model Viewer", onBack = {}) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SHEET).assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_DEPENDENCY).assertIsDisplayed()
        // The dependency reads whole, and is copied without the breaks that the screen may use.
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_DEPENDENCY)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_COPY_DEPENDENCY).performClick()
        rule.waitForIdle()
        val dependency = (rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals(expectedRecipe.dependencyBlock(BuildConfig.VERSION_NAME), dependency)
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET).assertIsDisplayed()
        // The sheet opens on the code, its imports folded; they unfold on a tap.
        fun shownCode() = rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertFalse(shownCode().contains("import "))
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_IMPORTS).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(expectedRecipe.kotlinCode, shownCode())
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_IMPORTS).performClick()
        rule.waitForIdle()
        // Folded or not, everything is copied.
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_COPY).performScrollTo().performClick()
        rule.waitForIdle()

        val clipboard = rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertNotNull("Expected copied snippet on clipboard", copied)
        assertEquals(expectedRecipe.kotlinCode, copied)
    }

    @Test
    fun onlyTheImportsAreFolded() {
        for (recipe in DemoRecipes.all) {
            val imports = leadingImports(recipe.kotlinCode)
            val hidden = recipe.kotlinCode.take(imports.length).lines().filter { it.isNotBlank() }
            assertEquals(recipe.slug, imports.count, hidden.size)
            assertTrue(recipe.slug, hidden.all { it.startsWith("import ") })
            assertFalse(recipe.slug, recipe.kotlinCode.drop(imports.length).lines().any { it.startsWith("import ") })
        }
        val plain = "\n@Composable\nfun Scene() {}"
        assertEquals(0, leadingImports(plain).length)
        assertEquals(0, leadingImports("import a.B").length)
    }

    @Test
    fun demoScaffoldOmitsCodeButtonWhenDemoHasNoShortRecipe() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalSampleId provides "cosmos") {
                    DemoScaffold(title = "Cosmos", onBack = {}) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
    }
}
