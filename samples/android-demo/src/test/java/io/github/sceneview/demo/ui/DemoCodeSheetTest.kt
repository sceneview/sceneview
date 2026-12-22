package io.github.sceneview.demo.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class DemoCodeSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun everyRecipeTargetsARegisteredDemoWithValidDocsAndKotlinCode() {
        val registeredIds = ALL_DEMOS.map { it.id }.toSet()
        assertTrue("Expected at least 10 bundled recipes", DemoRecipes.all.size >= 10)
        assertEquals(
            "Duplicate demoId in DemoRecipes",
            DemoRecipes.all.size,
            DemoRecipes.all.map { it.demoId }.toSet().size,
        )
        for (recipe in DemoRecipes.all) {
            assertTrue("Unknown demoId: ${recipe.demoId}", recipe.demoId in registeredIds)
            assertTrue("Missing docs URL for ${recipe.slug}", recipe.docsUrl.startsWith("https://sceneview.dev/docs/recipes/"))
            assertTrue("Missing Kotlin snippet for ${recipe.slug}", recipe.kotlinCode.contains("@Composable"))
            assertTrue("Missing AI prompt for ${recipe.slug}", recipe.prompt.isNotBlank())
            assertTrue(
                "Invalid artifact for ${recipe.slug}: ${recipe.artifact}",
                recipe.artifact == "sceneview" || recipe.artifact == "arsceneview",
            )
            val dep = recipe.dependencyLine("4.82.1-debug")
            assertEquals("implementation(\"io.github.sceneview:${recipe.artifact}:4.82.1\")", dep)
        }
        assertNull(DemoRecipes.forDemo("nonexistent-demo"))
    }

    @Test
    fun demoScaffoldShowsCodeButtonForRecipeDemoAndCopiesKotlinSnippet() {
        val expectedRecipe = requireNotNull(DemoRecipes.forDemo("model-viewer"))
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
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET).assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_COPY).performScrollTo().performClick()
        rule.waitForIdle()

        val clipboard = rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertNotNull("Expected copied snippet on clipboard", copied)
        assertEquals(expectedRecipe.kotlinCode, copied)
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
