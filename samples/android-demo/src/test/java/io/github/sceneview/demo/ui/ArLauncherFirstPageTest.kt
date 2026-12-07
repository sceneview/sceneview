package io.github.sceneview.demo.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DEMO_CATEGORIES
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-notnight-xhdpi")
class ArLauncherFirstPageTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `first shelf captions fit and all four featured demos remain reachable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val featured = FEATURED_AR_IDS.map { id -> ALL_DEMOS.first { it.id == id } }
        rule.setContent {
            SceneViewDemoTheme(darkTheme = true, dynamicColor = false) {
                // Pixel 4a-sized viewport after status bar and bottom navigation.
                Box(Modifier.size(393.dp, 700.dp)) {
                    ArLauncherScreen(
                        availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
                        cameraGranted = false,
                        cameraRecovery = ARCameraPermissionRecovery.Request,
                        onRequestCamera = {}, onOpenSettings = {},
                        onStartArSession = {}, onArDemoClick = {},
                    )
                }
            }
        }
        featured.take(2).forEach { demo ->
            rule.onNodeWithText(context.getString(demo.subtitleRes)).assertIsDisplayed()
            val bounds = rule.onNodeWithText(context.getString(demo.subtitleRes)).fetchSemanticsNode().boundsInRoot
            val viewportBottom = with(rule.density) { 700.dp.toPx() }
            assertTrue("caption extends below navigation: $bounds", bounds.bottom < viewportBottom)
        }
        val firstRemainingCategory = DEMO_CATEGORIES.first { category ->
            ALL_DEMOS.any { it.isArDemo && it.id !in FEATURED_AR_IDS && it.category == category }
        }
        rule.onNodeWithText(context.getString(categoryDisplayNameRes(firstRemainingCategory)))
            .assertIsNotDisplayed()
        // The outer lazy list is first, the featured horizontal shelf second.
        rule.onAllNodes(hasScrollAction())[1]
            .performScrollToNode(hasText(context.getString(featured.last().titleRes)))
        rule.onNodeWithText(context.getString(featured.last().subtitleRes)).assertIsDisplayed()
    }
}
