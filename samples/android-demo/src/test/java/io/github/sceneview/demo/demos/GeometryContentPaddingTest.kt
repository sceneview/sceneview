package io.github.sceneview.demo.demos

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DemoSceneFrame
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.LocalDemoSceneCover
import io.github.sceneview.demo.LocalDemoSceneRestingCover
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.GeometryFinish
import io.github.sceneview.demo.demos.internal.GeometryShape
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real chips, dock, sheet and framing, with a probe in place of Filament (#4361). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w952dp-h426dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GeometryContentPaddingTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var live: PaddingValues
    private lateinit var resting: PaddingValues
    private lateinit var frame: DemoSceneFrame
    private lateinit var sceneIdentity: Any
    private val windowHeight = mutableStateOf<Int?>(null)

    private fun show(
        direction: LayoutDirection = LayoutDirection.Ltr,
        font: Float = 1f,
        bottomOverlayContent: @Composable () -> Unit = {
            GeometryShapeChips(GeometryShape.entries.toSet(), GeometryFinish.Studio, false, {})
        },
    ) {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalConfiguration provides Configuration(LocalConfiguration.current).apply {
                        windowHeight.value?.let { screenHeightDp = it }
                    },
                    LocalLayoutDirection provides direction,
                    LocalDensity provides Density(LocalDensity.current.density, font),
                ) {
                    DemoScaffold(
                        title = "Geometry",
                        onBack = {},
                        dock = listOf("Animate", "Recenter").map { DockItem(Icons.Filled.Refresh, it, {}) },
                        bottomOverlay = { bottomOverlayContent() },
                        controls = { Box(Modifier.fillMaxWidth().heightIn(min = 480.dp)) },
                    ) {
                        BoxWithConstraints(Modifier.fillMaxSize().testTag("stage")) {
                            sceneIdentity = remember { Any() }
                            live = LocalDemoSceneCover.current
                            resting = LocalDemoSceneRestingCover.current
                            frame = demoSceneFrame()
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()

    @Test
    fun settingsOccupyTheColumnWithoutResizingOrRefittingTheScene() {
        show()
        val scene = bounds("stage")
        val end = resting.calculateRightPadding(LayoutDirection.Ltr)
        val edge = scene.right - end
        assertTrue(end > 0.dp && end <= scene.width / 2)
        assertTrue(bounds(DemoScaffoldTestTags.BOTTOM_OVERLAY).left >= edge)
        assertTrue(bounds(DemoScaffoldTestTags.DOCK).left >= edge)
        assertTrue(scene.height - live.calculateTopPadding() - live.calculateBottomPadding() >= 238.dp)
        assertEquals(end, frame.contentPadding.calculateRightPadding(LayoutDirection.Ltr))
        val aspect = frame.restingAspect

        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        assertTrue(bounds(DemoScaffoldTestTags.SETTINGS_SHEET).left >= edge)
        rule.onNodeWithTag(DemoScaffoldTestTags.QA_MODE_ACTION).performScrollTo().assertIsDisplayed()
        assertEquals(scene, bounds("stage"))
        assertEquals(resting, live)
        assertEquals(aspect, frame.restingAspect, 0f)
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_CLOSE).performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.FULL_SCREEN).performClick()
        rule.waitForIdle()
        assertEquals(0.dp, live.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(resting, live)
    }

    @Test
    fun switchingHeightClassesKeepsTheSceneAndTheOpenSettings() {
        show()
        val identity = sceneIdentity
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        rule.runOnIdle { windowHeight.value = 480 }
        bounds(DemoScaffoldTestTags.SETTINGS_SHEET)
        assertEquals(0.dp, live.calculateRightPadding(LayoutDirection.Ltr))
        assertTrue(live.calculateBottomPadding() > 0.dp)
        rule.runOnIdle { windowHeight.value = 426 }
        assertTrue(bounds(DemoScaffoldTestTags.SETTINGS_SHEET).left >= bounds("stage").width / 2)
        assertEquals(360.dp, live.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(resting, live)
        assertSame(identity, sceneIdentity)
    }

    @Test
    @Config(qualifiers = "w952dp-h479dp-land-xhdpi")
    fun largeTextAndRtlKeepBothSlotsOnTheLeft() {
        show(LayoutDirection.Rtl, font = 2f)
        val edge = resting.calculateLeftPadding(LayoutDirection.Rtl)
        assertTrue(edge > 0.dp && edge <= bounds("stage").width / 2)
        assertTrue(bounds(DemoScaffoldTestTags.BOTTOM_OVERLAY).right <= edge)
        assertTrue(bounds(DemoScaffoldTestTags.DOCK).right <= edge)
        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        assertTrue(bounds(DemoScaffoldTestTags.SETTINGS_SHEET).right <= edge)
    }

    @Test
    @Config(qualifiers = "w952dp-h480dp-land-xhdpi")
    fun at480dpTheChipsStillSpanTheScreenAboveTheDock() {
        show()
        assertEquals(bounds("stage").width, bounds(DemoScaffoldTestTags.BOTTOM_OVERLAY).width)
        assertEquals(0.dp, resting.calculateRightPadding(LayoutDirection.Ltr))
        assertTrue(resting.calculateBottomPadding() >= bounds(DemoScaffoldTestTags.DOCK).height)
    }

    @Test
    fun allShapeChipsStayWithinTheSideColumnAndWrapIntoRows() {
        show()
        val overlay = bounds(DemoScaffoldTestTags.BOTTOM_OVERLAY)
        val rowTops = listOf("Cube", "Sphere", "Cylinder", "Cone", "Torus", "Capsule", "Plane").map { label ->
            val chip = rule.onNodeWithText(label).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label clipped on left", chip.left >= overlay.left)
            assertTrue("$label clipped on right", chip.right <= overlay.right)
            chip.top
        }.distinct()
        assertTrue("Expected shape chips to wrap onto multiple rows in landscape", rowTops.size >= 2)
    }

    @Test
    fun topEndButtonsAnchorToWindowRightAndSideColumnClearsThem() {
        show()
        val scene = bounds("stage")
        val edge = scene.right - resting.calculateRightPadding(LayoutDirection.Ltr)
        val identity = bounds(DemoScaffoldTestTags.IDENTITY_ROW)
        val fullScreen = bounds(DemoScaffoldTestTags.FULL_SCREEN)
        val menu = bounds(DemoScaffoldTestTags.ACTIONS_MENU)
        assertTrue(fullScreen.left >= edge)
        assertTrue(menu.left >= fullScreen.right)
        assertTrue(bounds(DemoScaffoldTestTags.BOTTOM_OVERLAY).top >= identity.bottom)

        rule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        assertTrue(bounds(DemoScaffoldTestTags.SETTINGS_SHEET).top >= identity.bottom)
    }

    @Test
    fun tallSideOverlayStartsAtTheTopBelowIdentityRow() {
        show {
            Column(Modifier.fillMaxWidth()) {
                Text("Top configurator header")
                Spacer(Modifier.height(480.dp))
                Text("Bottom configurator credit")
            }
        }
        val identity = bounds(DemoScaffoldTestTags.IDENTITY_ROW)
        val header = rule.onNodeWithText("Top configurator header").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(header.top >= identity.bottom)
    }
}
