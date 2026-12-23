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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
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
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.R
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.telemetry.OpenSource
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.telemetry.TelemetryArCoreShadow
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
                            SponsorsScreen(feed = sponsorsFeed, onBack = { nav.popBackStack() })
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
        // The feed is read from the cache file off the main thread and the screen
        // enters with a NavHost transition: neither is Compose idling, so wait for
        // the content instead of asserting on the first idle frame (failed twice
        // on CI, on "Gold" and on the "Sponsors" entry after Back).
        waitForDisplayed("Gold")
        rule.onNodeWithText("Become a sponsor").assertDoesNotExist()
        rule.onNodeWithText("North").assertIsDisplayed().performClick()
        assertEquals(website, shadowOf(context).nextStartedActivity.dataString)
        rule.runOnIdle { back.onBackPressed() }
        waitForDisplayed("Sponsors", scroll = true)
    }

    private fun waitForDisplayed(text: String, scroll: Boolean = false) {
        rule.waitUntil(5_000) {
            runCatching {
                val node = rule.onNodeWithText(text)
                if (scroll) node.performScrollTo()
                node.assertIsDisplayed()
            }.isSuccess
        }
    }

    @Test fun `an empty refresh returns to About and hides the Sponsors entry`() {
        val feed = MutableStateFlow<SponsorsFeed>(SponsorsFeed.Loading)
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
        rule.runOnIdle { feed.value = SponsorsFeed.Loaded(emptyList()) }
        rule.onNodeWithText("South").assertDoesNotExist()
        rule.onNodeWithText("Silver").assertDoesNotExist()
        rule.onNodeWithText("Become a sponsor").assertDoesNotExist()
        rule.onNodeWithText("SceneView has no Silver or Gold sponsor yet.").assertDoesNotExist()
        rule.onNodeWithTag("about-whats-new").assertExists()
        rule.onNodeWithText("Sponsors").assertDoesNotExist()
    }

    @Test fun `Home shows live badge, code shortcut and Samples tab opens the catalogue`() {
        setUp()
        val count = listedDemos(ALL_DEMOS, xrDevice = false).size
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        rule.onNodeWithTag("home-live-badge").assertIsDisplayed()
        // One way to the code: the snippet under the headline, not a second pill above it.
        rule.onNodeWithTag("home-compose-snippet-pill").assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertDoesNotExist()
        rule.onNodeWithText(resources.getQuantityString(R.plurals.home_rail_explore, count, count)).assertIsDisplayed()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag(HomeTestTags.GRID).assertDoesNotExist()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
    }

    @Test fun `rail opens a demo directly and Back restores the home rail`() {
        val previous = Telemetry.nextOpenSource
        try {
            setUp()
            rule.onNodeWithTag("home-rail-cosmos").performClick()
            rule.onNodeWithText("Opened cosmos").assertIsDisplayed()
            assertEquals(OpenSource.HomeRail, Telemetry.nextOpenSource)
            rule.onNodeWithText("Back to Samples").performClick()
            rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
        } finally {
            Telemetry.nextOpenSource = previous
        }
    }

    // Exercise AR discovery through the Samples filter, without binding Play Services.
    @Test
    @Config(shadows = [TelemetryArCoreShadow::class])
    fun `rail more card opens Samples and AR is a filter in the same catalogue`() {
        setUp()
        rule.onNodeWithTag("home-demo-rail").let {
            rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction())
                .performScrollToNode(hasTestTag("home-rail-more"))
        }
        rule.onNodeWithTag("home-rail-more").performClick()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.onNodeWithTag(HomeTestTags.FILTERS).performScrollToNode(hasTestTag(HomeTestTags.filter(SamplesFilter.Ar)))
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.Ar)).performClick()
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.Ar)).assertIsSelected()
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
    }

    @Test fun `Settings hides rail and navigation until its sheet closes`() {
        setUp()
        // The inspection host uses the poster in the same slot as the live viewer.
        fun sceneSize() = rule.onNodeWithTag("home-scene-poster").fetchSemanticsNode().size
        val restingSize = sceneSize()
        rule.onNodeWithTag(DemoScaffoldTestTags.ACTIONS_MENU).performClick()
        rule.onNodeWithContentDescription("Demo settings").performClick()
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        rule.onNodeWithTag("root-tabs").assertDoesNotExist()
        assertEquals(restingSize, sceneSize())
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_CLOSE).performClick()
        rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        assertEquals(restingSize, sceneSize())
    }

    @Test fun `a Featured shortcut returns to Samples then to the scene`() {
        setUp()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.onNodeWithTag(HomeTestTags.GRID).performScrollToNode(hasTestTag(HomeTestTags.row("cosmos")))
        rule.onNodeWithTag(HomeTestTags.row("cosmos")).performClick()
        rule.onNodeWithText("Opened cosmos").assertIsDisplayed()
        rule.onNodeWithText("Back to Samples").performClick()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
    }
}
