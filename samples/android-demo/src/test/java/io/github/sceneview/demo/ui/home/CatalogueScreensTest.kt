package io.github.sceneview.demo.ui.home

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoScaffoldTestTags
import kotlinx.coroutines.runBlocking
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.support.DonationChannel
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.RootScreen
import io.github.sceneview.demo.ui.AboutTabContent
import io.github.sceneview.demo.ui.ArLauncherScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URI

/** Phone renders of every migrated screen; no Filament engine, camera or device is started. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogueScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun initialiseWorkManager() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
    }

    @Test fun light() = checkScreens(false)
    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun dark() = checkScreens(true)

    @Test
    fun aboutOffersThePlayPurchaseAndBothExternalDonationPages() {
        val published = mapOf(
            DonationChannel.GooglePlay to "https://play.google.com/store/apps/details?id=io.github.sceneview.demo",
            DonationChannel.OpenCollective to "https://opencollective.com/sceneview",
            DonationChannel.GitHubSponsors to "https://github.com/sponsors/sceneview",
        )
        for ((channel, url) in published) {
            assertEquals(url, URI(channel.url).parseServerAuthority().toASCIIString())
        }

        var playSheetOpens = 0
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme {
                    AboutTabContent(onSupportClick = { playSheetOpens++ }, onWhatsNewClick = {})
                }
            }
        }
        val activity = shadowOf(rule.activity)
        rule.onNodeWithText("Donate via Google Play").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, playSheetOpens)
        assertNull(activity.nextStartedActivity)

        for ((label, channel) in listOf(
            "Donate on Open Collective" to DonationChannel.OpenCollective,
            "Donate on GitHub Sponsors" to DonationChannel.GitHubSponsors,
        )) {
            rule.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
            val intent = requireNotNull(activity.nextStartedActivity)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(published.getValue(channel), intent.dataString)
        }
        assertEquals(1, playSheetOpens)
    }

    private fun checkScreens(dark: Boolean) {
        var screen by mutableStateOf(Screen.Scene)
        var team by mutableStateOf(false)
        var whatsNewOpens = 0
        val demos = ALL_DEMOS.filterNot { it.isArDemo }
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    Surface {
                        when (screen) {
                            Screen.Scene -> RootScreen(onDemoClick = {})
                            Screen.Home -> HomeScreen(
                                demos = demos, query = "", onQueryChange = {}, onDemoClick = {},
                                onBrowseOnlineClick = {}, showTeamCard = team,
                            )
                            Screen.About -> AboutTabContent(onSupportClick = {}, onWhatsNewClick = { whatsNewOpens++ })
                            Screen.Ar -> ArLauncherScreen(
                                availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
                                cameraGranted = true,
                                cameraRecovery = ARCameraPermissionRecovery.Request,
                                onRequestCamera = {}, onOpenSettings = {}, onStartArSession = {}, onArDemoClick = {},
                            )
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag(HomeTestTags.WHATS_NEW_ROW).assertDoesNotExist()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("home-scene-poster").assertIsDisplayed()
        rule.onNodeWithTag("home-scene-gesture-hint").assertIsDisplayed()
        rule.onNodeWithText("View in AR").assertIsDisplayed()
        rule.onNodeWithContentDescription("View in AR").assertIsDisplayed()
        rule.onNodeWithTag(DemoScaffoldTestTags.DOCK_ACCENT)
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        rule.onNodeWithText("Surprise me").assertDoesNotExist()
        rule.onNodeWithContentDescription("Surprise me: load another random model").assertDoesNotExist()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        capture("home-scene", dark)
        rule.onNodeWithTag("home-scene-samples").performClick()
        rule.onNodeWithTag(HomeTestTags.HERO).assertDoesNotExist()
        rule.onNodeWithTag("home-featured-pager").assertDoesNotExist()
        rule.onNodeWithTag(HomeTestTags.FEATURED_SECTION).assertIsDisplayed()
        capture("samples", dark)
        rule.onNodeWithContentDescription("Navigate back").performClick()
        rule.onNodeWithTag("home-model-viewer").assertIsDisplayed()
        rule.onNodeWithTag("root-tabs").assertIsDisplayed()
        capture("home-return", dark)
        rule.onNodeWithTag("home-scene-samples").performClick()
        rule.onNodeWithTag(HomeTestTags.GRID)
            .performScrollToNode(hasTestTag(HomeTestTags.sectionChip(DemoCategory.VIEW_3D)))
        rule.onNodeWithTag(HomeTestTags.sectionChip(DemoCategory.VIEW_3D)).performClick()
        capture("catalogue", dark)
        rule.onNodeWithTag(HomeTestTags.GRID)
            .performScrollToNode(hasTestTag(HomeTestTags.SUPPORT_ENTRY))
        capture("catalogue-support", dark)
        rule.runOnIdle { screen = Screen.About }
        rule.onNodeWithTag("about-whats-new").assertIsDisplayed().performClick()
        assertEquals(1, whatsNewOpens)
        capture("about", dark)
        // Decode the visible AR pictures before capture, so the render is not a loading frame.
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        runBlocking {
            listOf("ar-orbital", "ask-ar", "ar-rerun").forEach { id ->
                DemoPreviews.resourceFor(id, dark)?.let { DemoPreviews.bitmap(resources, it) }
            }
        }
        rule.runOnIdle { screen = Screen.Ar }
        capture("ar", dark)
        rule.runOnIdle { screen = Screen.Home; team = true }
        rule.onNodeWithTag(HomeTestTags.GRID).performScrollToNode(hasTestTag(HomeTestTags.TEAM_CARD))
        rule.onNodeWithTag(HomeTestTags.TEAM_CARD).assertIsDisplayed()
        capture("home-team", dark)
    }

    private fun capture(name: String, dark: Boolean) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        val output = File("build/catalogue-screen-renders/$name-${if (dark) "dark" else "light"}.png")
        requireNotNull(output.parentFile).mkdirs()
        output.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private enum class Screen { Scene, Home, About, Ar }
}
