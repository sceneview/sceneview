@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.home.HomeTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class ArLauncherFirstPageTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val demos get() = listedDemos(ALL_DEMOS, xrDevice = false)

    @Test
    fun `first two Featured rows are fully visible above navigation in dark`() = checkFirstPage(true)

    @Test
    @Config(qualifiers = "w393dp-h851dp-notnight-440dpi")
    fun `first two Featured rows are fully visible above navigation in light`() = checkFirstPage(false)

    private fun checkFirstPage(dark: Boolean) {
        showLauncher(dark = dark)
        rule.onAllNodes(hasScrollAction()).assertCountEquals(1)
        val viewport = rule.onNodeWithTag("launcher-viewport").getUnclippedBoundsInRoot()
        val featured = arLauncherSections(demos).featured
        assertTrue(featured.size >= 2)
        assertEquals("ar-placement", featured.first().id)
        val rows = featured.take(2).map { demo ->
            val row = rule.onNodeWithTag(HomeTestTags.row(demo.id)).assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("${demo.id} is clipped: $row in $viewport",
                row.left >= viewport.left && row.right <= viewport.right &&
                    row.top >= viewport.top && row.bottom <= viewport.bottom)
            row
        }
        assertEquals(rows[0].left.value, rows[1].left.value, 0.5f)
        assertEquals(rows[0].right.value, rows[1].right.value, 0.5f)
        assertTrue("Featured uses consecutive full-width rows", rows[1].top > rows[0].bottom)
        println("Pixel 4a first two Featured row heights (dp): ${rows.map { it.height.value }}; " +
            "clearance above navigation (dp): ${(viewport.bottom - rows.last().bottom).value}")
    }

    @Test
    fun `every AR demo uses the catalogue row tag and full width with Labs last`() {
        showLauncher()
        val sections = arLauncherSections(demos)
        // Verify the actual lazy item order, including section titles. ScrollToIndex
        // aligns each item to the top until the end of the list clamps scrolling.
        val order = buildList<String?> {
            add(null) // screen title
            add(null) // permission hint
            if (sections.featured.isNotEmpty()) {
                add(null) // Featured header
                sections.featured.forEach { add(HomeTestTags.row(it.id)) }
            }
            sections.categories.forEach { (_, entries) ->
                add(null)
                entries.forEach { add(HomeTestTags.row(it.id)) }
            }
            if (sections.labs.isNotEmpty()) {
                add(AR_LAUNCHER_LABS_TAG)
                sections.labs.forEach { add(HomeTestTags.row(it.id)) }
            }
        }
        val list = rule.onNodeWithTag(AR_LAUNCHER_LIST_TAG)
        val viewport = rule.onNodeWithTag("launcher-viewport").getUnclippedBoundsInRoot()
        order.forEachIndexed { index, tag ->
            if (tag != null) {
                list.performScrollToIndex(index)
                val bounds = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
                if (tag != AR_LAUNCHER_LABS_TAG) {
                    assertTrue("$tag must fill the list width", bounds.width > viewport.width * 0.85f)
                    assertTrue("$tag must be a horizontal row", bounds.width > bounds.height)
                }
            }
        }
        assertEquals(demos.count { it.isArDemo }, order.count { it?.startsWith("home-row-") == true })
        sections.labs.forEach { assertTrue(it.status != DemoStatus.Working) }
        rule.onNodeWithTag(HomeTestTags.GRID).assertDoesNotExist()
    }

    @Test
    fun `camera is only a muted hint and placement tap opens its demo`() {
        var opened: String? = null
        showLauncher(onDemoClick = { opened = it })
        rule.onNodeWithTag(AR_LAUNCHER_HINT_TAG).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.ar_tab_camera_hint)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.ar_cta_grant_camera)).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.ar_cta_start_camera)).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.ar_permission_required_title)).assertDoesNotExist()
        rule.onNodeWithTag(HomeTestTags.row("ar-placement")).performClick()
        assertEquals("ar-placement", opened)
    }

    @Test
    fun `granted camera has no permission hint`() {
        showLauncher(cameraGranted = true)
        rule.onNodeWithTag(AR_LAUNCHER_HINT_TAG).assertDoesNotExist()
    }

    @Test
    fun `unsupported ARCore keeps its explanation and every demo reachable`() {
        showLauncher(availability = ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE)
        rule.onNodeWithText(context.getString(R.string.ar_status_unsupported)).assertIsDisplayed()
        val last = arLauncherSections(demos).let { sections ->
            (sections.featured + sections.categories.flatMap { it.second } + sections.labs).last()
        }
        rule.onNodeWithTag(AR_LAUNCHER_LIST_TAG).performScrollToNode(hasTestTag(HomeTestTags.row(last.id)))
        rule.onNodeWithTag(HomeTestTags.row(last.id)).assertIsDisplayed()
    }

    @Test
    fun `ARCore installation message stays in the discreet hint`() {
        showLauncher(availability = ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED)
        rule.onNodeWithTag(AR_LAUNCHER_HINT_TAG).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.ar_status_not_installed)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.ar_cta_grant_camera)).assertDoesNotExist()
    }

    private fun showLauncher(
        dark: Boolean = true,
        cameraGranted: Boolean = false,
        availability: ArCoreApk.Availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
        onDemoClick: (String) -> Unit = {},
    ) {
        val pixel4aDensity = 440f / 160f
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                // Reserve 151 dp for system bars and app navigation on a Pixel 4a.
                Box(Modifier.size((1080 / pixel4aDensity).dp, (2340 / pixel4aDensity - 151).dp)
                    .testTag("launcher-viewport")) {
                    ArLauncherScreen(
                        availability = availability,
                        cameraGranted = cameraGranted,
                        cameraRecovery = ARCameraPermissionRecovery.Request,
                        onOpenSettings = {},
                        onArDemoClick = onDemoClick,
                    )
                }
            }
        }
        assertEquals(pixel4aDensity, rule.density.density, 0.001f)
    }
}
