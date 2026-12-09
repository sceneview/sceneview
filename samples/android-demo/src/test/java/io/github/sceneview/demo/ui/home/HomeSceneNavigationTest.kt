package io.github.sceneview.demo.ui.home

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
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
import io.github.sceneview.demo.sponsors.SponsorsFeed
import io.github.sceneview.demo.sponsors.SponsorsScreen
import io.github.sceneview.demo.sponsors.parseSponsorsFeed
import io.github.sceneview.demo.sponsors.rememberSponsorsFeed
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.RootScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    private fun setUp(feed: StateFlow<SponsorsFeed>? = null) {
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                    back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                    val nav = rememberNavController()
                    val sponsorsFeed = feed ?: rememberSponsorsFeed()
                    val state = remember { HomeModelViewerState() }
                    NavHost(nav, startDestination = "list") {
                        composable("list") {
                            RootScreen(
                                sponsorsFeed = sponsorsFeed,
                                homeSceneState = state,
                                sceneActive = false,
                                onDemoClick = { nav.navigate("demo/$it") },
                                onSponsorsClick = { nav.navigate("sponsors") },
                            )
                        }
                        composable("sponsors") {
                            SponsorsScreen(feed = sponsorsFeed.collectAsState().value, onBack = { nav.popBackStack() })
                        }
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

    @Test fun `About opens cached sponsors and Back returns to the entry`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val website = "https://example.org/north"
        File(context.cacheDir, "sponsors-v1.json").writeText(
            """{"version":1,"sponsors":[{"name":"North","tier":"gold","url":"$website"}]}""",
        )
        setUp()
        rule.onNodeWithText("About").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Sponsors").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Sponsors").performScrollTo().performClick()
        rule.onNodeWithText("Gold").assertIsDisplayed()
        rule.onNodeWithText("Become a sponsor").assertDoesNotExist()
        rule.onNodeWithText("North").assertIsDisplayed().performClick()
        assertEquals(website, shadowOf(context).nextStartedActivity.dataString)
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithText("Sponsors").performScrollTo().assertIsDisplayed()
    }

    @Test fun `an empty feed hides the entry and an empty refresh clears an open screen`() {
        val feed = MutableStateFlow(SponsorsFeed())
        setUp(feed)
        rule.onNodeWithText("About").performClick()
        rule.onNodeWithTag("about-whats-new").assertExists()
        rule.onNodeWithText("Sponsors").assertDoesNotExist()

        rule.runOnIdle {
            feed.value = requireNotNull(parseSponsorsFeed(
                """{"version":1,"sponsors":[{"name":"South","tier":"silver"}]}""",
            ))
        }
        rule.onNodeWithText("Sponsors").performScrollTo().performClick()
        rule.onNodeWithText("Silver").assertIsDisplayed()
        rule.onNodeWithText("South").assertIsDisplayed()
        rule.runOnIdle { feed.value = SponsorsFeed() }
        rule.onNodeWithText("South").assertDoesNotExist()
        rule.onNodeWithText("Silver").assertDoesNotExist()
        rule.onNodeWithText("Become a sponsor").assertDoesNotExist()
        rule.onNodeWithText("SceneView has no Silver or Gold sponsor yet.").assertDoesNotExist()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("about-whats-new").assertExists()
        rule.onNodeWithText("Sponsors").assertDoesNotExist()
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
