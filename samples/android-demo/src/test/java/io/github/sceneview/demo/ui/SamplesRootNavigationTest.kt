package io.github.sceneview.demo.ui

import android.content.Intent
import android.content.res.Configuration as AndroidConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.R
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.sponsors.SponsorsFeed
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.home.HomeTestTags
import io.github.sceneview.demo.ui.home.SamplesFilter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class SamplesRootNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var back: OnBackPressedDispatcher

    @Before fun initialiseWorkManager() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
    }

    @Test fun `three tabs, Home pill, gallery Back and Samples root Back in dark`() = checkNavigation(true)

    @Test @Config(qualifiers = "w393dp-h851dp-notnight-440dpi")
    fun `three tabs, Home pill, gallery Back and Samples root Back in light`() = checkNavigation(false)

    @Test @Config(qualifiers = "w851dp-h393dp-land-notnight-440dpi")
    fun `sideways the samples rail leaves and Samples stays one tab away`() {
        showRoot(false)
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        waitForDisplayed(hasTestTag(HomeTestTags.GRID))
    }

    @Test fun `About Documentation opens the documentation index`() {
        showRoot(true)
        rule.onNodeWithTag("root-tab-About").performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.about_card_docs_title))
            .performScrollTo().assertIsDisplayed().performClick()
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://sceneview.dev/docs/", intent.dataString)
    }

    @Test fun `About For companies opens support and Sceneform migrations with campaign attribution`() {
        showRoot(true)
        rule.onNodeWithTag("root-tab-About").performClick()
        val title = rule.activity.getString(R.string.about_companies_title)
        val subtitle = rule.activity.getString(R.string.about_companies_subtitle)
        rule.onNodeWithText(title).performScrollTo().assertIsDisplayed()
            .assertTextEquals(title, subtitle).performClick()
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(
            "https://sceneview.dev/teams.html?utm_source=android-demo&utm_medium=app&utm_campaign=about",
            intent.dataString,
        )
    }

    @Test
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-440dpi")
    fun `visible Home tabs and About title follow locale changes`() {
        showRoot(true)
        rule.onNodeWithTag("root-tab-Home").assertIsSelected().assertTextEquals("Home")
        rule.onNodeWithTag("root-tab-Samples").assertTextEquals("Samples")
        rule.onNodeWithTag("root-tab-About").assertTextEquals("About")

        changeLocale(Locale.FRANCE)

        rule.onNodeWithTag("root-tab-Home").assertIsSelected().assertTextEquals("Accueil")
        rule.onNodeWithTag("root-tab-Samples").assertTextEquals("Démos")
        rule.onNodeWithTag("root-tab-About").assertTextEquals("À propos")
        rule.onNodeWithText("Voir en AR").assertIsDisplayed()

        rule.onNodeWithTag("root-tab-About").performClick()
        val inTopBar = hasAnyAncestor(hasTestTag(ScrollAwareTopBarTestTags.BAR))
        rule.onNode(inTopBar.and(hasText("À propos"))).assertIsDisplayed()

        changeLocale(Locale.US)

        rule.onNodeWithTag("root-tab-About").assertIsSelected().assertTextEquals("About")
        rule.onNode(inTopBar.and(hasText("About"))).assertIsDisplayed()
    }

    @Suppress("DEPRECATION")
    private fun changeLocale(locale: Locale) {
        val activity = rule.activity
        rule.runOnIdle {
            // Apply and dispatch the configuration to the already displayed composition.
            val resources = activity.resources
            val configuration = AndroidConfiguration(resources.configuration).apply { setLocale(locale) }
            resources.updateConfiguration(configuration, resources.displayMetrics)
            activity.window.decorView.dispatchConfigurationChanged(configuration)
        }
    }

    private fun checkNavigation(dark: Boolean) {
        showRoot(dark)
        rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
            .and(hasAnyAncestor(hasTestTag("root-tabs")))).assertCountEquals(3)
        listOf("Home", "Samples", "About").forEach { label ->
            rule.onNodeWithText(label).assertIsDisplayed()
        }
        rule.onNodeWithTag("root-tab-Home").assertIsSelected()
        rule.onNodeWithTag("home-live-badge").assertIsDisplayed()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.onNodeWithTag("root-tab-Samples").assertIsSelected()
        rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).assertIsDisplayed()
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val count = listedDemos(ALL_DEMOS, xrDevice = false).size
        rule.onNodeWithTag(HomeTestTags.COUNT).assertIsDisplayed()
        rule.onNodeWithText(resources.getQuantityString(R.plurals.samples_demo_count, count, count)).assertIsDisplayed()
        rule.onNodeWithTag(HomeTestTags.GRID).performScrollToNode(hasTestTag(HomeTestTags.ONLINE))
        openGallery()
        // Both the toolbar and system Back return to the same Samples tab.
        rule.onNodeWithContentDescription(resources.getString(R.string.cd_back_button)).assertIsDisplayed().performClick()
        rule.onNodeWithTag("root-tab-Samples").assertIsSelected()
        waitForDisplayed(hasTestTag(HomeTestTags.GRID))
        waitForDisplayed(hasTestTag(HomeTestTags.ONLINE))
        openGallery()
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("root-tab-Samples").assertIsSelected()
        waitForDisplayed(hasTestTag(HomeTestTags.GRID))
        waitForDisplayed(hasTestTag(HomeTestTags.ONLINE))
        rule.runOnIdle { back.onBackPressed() }
        rule.onNodeWithTag("root-tab-Home").assertIsSelected()
        waitForDisplayed(hasTestTag("home-demo-rail"))
        waitForDisplayed(hasTestTag("home-model-viewer"))
    }

    @OptIn(ExperimentalTestApi::class)
    private fun openGallery() {
        rule.onNodeWithTag(HomeTestTags.ONLINE).performClick()
        // The loading page has its own Back button. The source picker appears only after
        // the gallery has replaced that page and finished entering, even with no feeds.
        rule.waitUntilExactlyOneExists(hasText(rule.activity.getString(R.string.explore_browse_by_source)), 5_000)
    }

    private fun waitForDisplayed(matcher: SemanticsMatcher) = rule.waitUntil(matcher.description, 5_000) {
        rule.onNode(matcher).isDisplayed()
    }

    @Test fun `legacy AR targets select Samples with AR without changing demo routes`() {
        listOf("ar", "ar-view", "ar_view").forEach { id ->
            val uri = android.net.Uri.parse("sceneview://demo/$id")
            assertTrue(DeepLinkRouter.isArTabTarget(DeepLinkRouter.extractCandidate(uri)))
        }
        ALL_DEMOS.forEach { demo -> assertFalse(DeepLinkRouter.isArTabTarget(demo.id)) }
        assertFalse(DeepLinkRouter.isArTabTarget(null))
        showRoot(true, arRequested = true)
        rule.onNodeWithTag("root-tab-Samples").assertIsSelected()
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.Ar)).assertIsSelected()
    }

    @Test fun `opaque backdrop shields HomeScene during Samples and About tabs`() {
        showRoot(dark = false)
        // Home is visible: no opaque backdrop should cover the 3D studio.
        rule.onNodeWithTag("root-tab-backdrop").assertDoesNotExist()

        // Switching to Samples mounts the opaque surface backdrop over the parked Home scene.
        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("root-tab-backdrop").assertIsDisplayed()

        // Switching Samples -> About keeps the opaque backdrop mounted so Home never bleeds through.
        rule.onNodeWithTag("root-tab-About").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("root-tab-backdrop").assertIsDisplayed()

        // Returning to Home removes the backdrop so the 3D studio is exposed again.
        rule.onNodeWithTag("root-tab-Home").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("root-tab-backdrop").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w851dp-h393dp-land-notnight-440dpi")
    fun `sideways Home floats root tabs in top bar and puts dock in bottom end corner`() {
        showRoot(dark = false)
        val identity = rule.onNodeWithTag(DemoScaffoldTestTags.IDENTITY_ROW).getUnclippedBoundsInRoot()
        val tabs = rule.onNodeWithTag("root-tabs").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Floating tabs $tabs should live inside top identity row $identity",
            tabs.top >= identity.top && tabs.bottom <= identity.bottom)

        val accent = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK_ACCENT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("CTA $accent should stack above compact dock $dock", accent.bottom <= dock.top)
        assertTrue("Corner dock $dock should sit on trailing half of landscape window", dock.left >= 400.dp)

        rule.onNodeWithTag("root-tab-Samples").performClick()
        waitForDisplayed(hasTestTag(HomeTestTags.GRID))
        val bottomTabs = rule.onNodeWithTag("root-tabs").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Samples tab keeps root NavigationBar at bottom", bottomTabs.top > identity.bottom)

        rule.onNodeWithTag("root-tab-Home").performClick()
        rule.waitForIdle()
        val restoredTabs = rule.onNodeWithTag("root-tabs").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Returning to Home restores floating top tabs", restoredTabs.bottom <= identity.bottom)
    }

    @Test
    @Config(qualifiers = "fr-w851dp-h393dp-land-notnight-440dpi")
    fun `sideways French Home floating tabs clear code pill at 2x font scale`() {
        showRoot(dark = false, fontScale = 2f)
        val tabs = rule.onNodeWithTag("root-tabs").assertIsDisplayed().getUnclippedBoundsInRoot()
        val codeButton = rule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Tabs $tabs must not overlap code button $codeButton at 2x text", tabs.right <= codeButton.left)
        listOf("root-tab-Home", "root-tab-Samples", "root-tab-About").forEach { tag ->
            rule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "fr-w600dp-h360dp-land-notnight-440dpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `narrow landscape Home keeps the complete French About label reachable at double text size`() {
        // A side navigation bar reduces the space left for the tabs and code button.
        showRoot(dark = false, fontScale = 2f, modifier = Modifier.padding(end = 48.dp))
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("À propos", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals("À propos".length, layout.getLineEnd(0))
        assertTrue(layout.getLineRight(0) <= layout.size.width + 1)
        val about = rule.onNodeWithTag("root-tab-About").performScrollTo().assertIsDisplayed()
        val tabs = rule.onNodeWithTag("root-tabs").getUnclippedBoundsInRoot()
        assertTrue(about.getUnclippedBoundsInRoot().right <= tabs.right)
        about.performClick()
        rule.onNodeWithTag("root-tab-About").assertIsSelected()
    }

    private fun showRoot(dark: Boolean, arRequested: Boolean = false, fontScale: Float = 1f, modifier: Modifier = Modifier) {
        val feed = MutableStateFlow<SponsorsFeed>(SponsorsFeed.Loaded(emptyList()))
        rule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalDensity provides Density(baseDensity.density, fontScale),
            ) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                    Box(modifier) {
                        RootScreen(onDemoClick = {}, onSponsorsClick = {}, sponsorsFeed = feed,
                            sceneActive = false, arCatalogueRequested = arRequested)
                    }
                }
            }
        }
    }
}
