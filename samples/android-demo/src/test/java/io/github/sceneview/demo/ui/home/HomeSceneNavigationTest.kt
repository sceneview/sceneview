package io.github.sceneview.demo.ui.home

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.sponsors.SponsorsScreen
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.RootScreen
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-xhdpi")
class HomeSceneNavigationTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var back: OnBackPressedDispatcher

    @Before fun initialiseWorkManager() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
    }

    private fun setUp() {
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                    back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                    val nav = rememberNavController()
                    val state = remember { HomeModelViewerState() }
                    NavHost(nav, startDestination = "list") {
                        composable("list") {
                            RootScreen(
                                homeSceneState = state,
                                sceneActive = false,
                                onDemoClick = { nav.navigate("demo/$it") },
                                onSponsorsClick = { nav.navigate("sponsors") },
                            )
                        }
                        composable("sponsors") { SponsorsScreen(onBack = { nav.popBackStack() }) }
                        composable("demo/{id}") { entry ->
                            Column {
                                Text("Opened ${entry.arguments?.getString("id")}")
                                Button(onClick = { nav.popBackStack() }) { Text("Back to Samples") }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test fun `About opens the empty Sponsors screen and Back returns to its entry`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        File(context.cacheDir, "sponsors-v1.json").writeText("""{"version":1,"sponsors":[]}""")
        setUp()
        rule.onNodeWithText("About").performClick()
        rule.onNodeWithText("Sponsors").performScrollTo().performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Become a sponsor").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("SceneView has no Silver or Gold sponsor yet.").assertIsDisplayed()
        rule.onNodeWithText("Become a sponsor").assertIsDisplayed().performClick()
        assertEquals("https://opencollective.com/sceneview/contribute", shadowOf(context).nextStartedActivity.dataString)
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithText("Sponsors").performScrollTo().assertIsDisplayed()
    }

    @Test fun `Samples opens the catalogue and system Back returns to the scene with tabs`() {
        setUp()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        rule.onNodeWithTag("home-scene-samples").performClick()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag(HomeTestTags.GRID).assertDoesNotExist()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
    }

    @Test fun `a Featured shortcut returns to Samples then to the scene`() {
        setUp()
        rule.onNodeWithTag("home-scene-samples").performClick()
        rule.onNodeWithTag(HomeTestTags.featured("cosmos")).performClick()
        rule.onNodeWithText("Opened cosmos").assertIsDisplayed()
        rule.onNodeWithText("Back to Samples").performClick()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
    }
}
