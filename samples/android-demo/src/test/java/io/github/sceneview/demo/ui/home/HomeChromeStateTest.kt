@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.common.DemoSheetDefaults
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.HomeSceneFrame
import io.github.sceneview.demo.demos.posterFrame
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.viewer.ViewerModalBottomSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeChromeStateTest {
    @get:Rule val rule = createComposeRule()

    private val chrome = HomeChromeState()
    private var requested by mutableStateOf(true)
    private lateinit var sheet: SheetState
    private var heightPx = 0f
    private var controlsAppeared = false
    private val controlsVisible get() = chrome.bottomChromeVisible(homeVisible = true)

    @Test
    fun hiddenRailLosesItsMeasurementOnlyWhenWindowHeightChanges() {
        chrome.onWindowHeightChanged(890, railVisible = true)
        chrome.railAndTabsPx = 218
        chrome.onWindowHeightChanged(890, railVisible = false)
        assertEquals(218, chrome.railAndTabsPx)
        chrome.onWindowHeightChanged(400, railVisible = false)
        assertEquals(400, chrome.windowHeightPx)
        assertEquals(0, chrome.railAndTabsPx)
        // The visible rail can already have reported its new size before the root does.
        chrome.railAndTabsPx = 180
        chrome.onWindowHeightChanged(890, railVisible = true)
        assertEquals(180, chrome.railAndTabsPx)
    }

    @Test
    fun viewerRequestKeepsTheSceneHeightAndPaintsTheReleasedSpace() = checkHomeFrame(dark = false)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    fun sceneEdgeContinuesAcrossTheWideDarkWindow() = checkHomeFrame(dark = true)

    private fun checkHomeFrame(dark: Boolean) {
        requested = false
        val viewer = HomeModelViewerState()
        val frameChrome = HomeChromeState(viewer::posterFrame)
        // Each column darkens towards a different bottom pixel, as in a vignette or HDR.
        fun frame(blue: Int) = Bitmap.createBitmap(3, 8, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) {
                val light = (height - y) * 20
                setPixel(x, y, android.graphics.Color.rgb(light + 16 * x, light, blue + light))
            }
        }
        val initial = frame(blue = 8)
        viewer.lastFrame = HomeSceneFrame(viewer.posterKey(dark), initial)
        val rail = 160.dp
        val railPx = with(rule.density) { rail.roundToPx() }
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalHomeChromeState provides frameChrome) {
                    PublishHomeViewerSheet(requested)
                    val railVisible = frameChrome.bottomChromeVisible(homeVisible = true)
                    Box(
                        Modifier.fillMaxSize().background(Color.Magenta)
                            .onSizeChanged {
                                frameChrome.onWindowHeightChanged(it.height, railVisible)
                                if (railVisible) frameChrome.railAndTabsPx = railPx
                            }
                            .padding(bottom = if (railVisible) rail else 0.dp)
                    ) {
                        DemoScaffold(title = "Home", onBack = {}, onSamples = {}, themedStage = true) {
                            Image(
                                bitmap = (viewer.lastFrame?.bitmap ?: initial).asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().testTag("scene"),
                                contentScale = ContentScale.FillBounds,
                                filterQuality = FilterQuality.None,
                            )
                        }
                    }
                }
            }
        }
        val scene = rule.onNodeWithTag("scene")
        val resting = scene.fetchSemanticsNode().size.height
        rule.runOnIdle { requested = true }
        assertEquals(resting, scene.fetchSemanticsNode().size.height)
        fun assertBand(frame: Bitmap) {
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            assertEquals(railPx, image.height - resting)
            for ((column, x) in listOf(1, image.width / 2, image.width - 2).withIndex()) {
                val edge = frame.getPixel(column, frame.height - 1)
                assertEquals(edge, image.getPixel(x, resting - 1))
                assertEquals(edge, image.getPixel(x, resting))
                assertEquals(edge, image.getPixel(x, image.height - 2))
            }
        }
        assertBand(initial)
        val environment = frame(blue = 72)
        rule.runOnIdle {
            viewer.showEnvironment = true
            viewer.lastFrame = HomeSceneFrame(viewer.posterKey(dark), environment)
        }
        assertBand(environment)
        rule.runOnIdle { viewer.lastFrame = null }
        val fallback = if (dark) Color(0xFF151B25) else Color(0xFFE6E8E9)
        assertEquals(fallback.toArgb(), rule.onRoot().captureToImage().asAndroidBitmap().getPixel(1, resting))
    }

    @Test
    fun requestHidesControlsEvenWithoutAMotionObserver() {
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                PublishHomeViewerSheet(requested)
            }
        }
        rule.runOnIdle {
            assertFalse(controlsVisible)
            assertTrue("A parked Home cannot hide another tab's navigation", chrome.bottomChromeVisible(false))
            requested = false
        }
        rule.runOnIdle { assertTrue(controlsVisible) }
    }

    @Test
    fun tapNearTopOfDialogDismissesShortSheet() {
        showShortSheet()
        rule.onNode(isDialog()).performTouchInput { click(Offset(center.x, 48.dp.toPx())) }
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(controlsVisible)
    }

    @Test
    fun swipeFromHandleRestoresControlsBeforeHidden() {
        showShortSheet()
        startHandleDrag()
        assertEarlyDismissal()
    }

    @Test
    fun swipeFromContentRestoresControlsBeforeHidden() {
        showShortSheet()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("sheet-body").performTouchInput { down(Offset(center.x, 8f)) }
        assertEarlyDismissal()
    }

    @Test
    fun fastFlingBeforeHalfwayRestoresControlsBeforeHidden() {
        showShortSheet()
        startHandleDrag()
        rule.onNode(isDialog()).performTouchInput {
            repeat(3) { moveBy(Offset(0f, heightPx * 0.09f), delayMillis = 20) }
        }
        assertEquals(Expanded, sheet.targetValue)
        releaseAndAssertEarlyDismissal()
    }

    @Test
    fun draggingPastHalfwayAndBackNeverShowsControls() {
        showShortSheet()
        rule.onNodeWithTag("sheet-body").performTouchInput { click() }
        startHandleDrag()
        dragPastHalfway()
        rule.onNode(isDialog()).performTouchInput {
            moveBy(Offset(0f, -heightPx * 0.6f), delayMillis = 64)
            up()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(Expanded, sheet.currentValue)
        assertFalse("Controls flashed during a cancelled dismissal", controlsAppeared)
    }

    @Test
    fun tappingBesideHandleDoesNotDismissSheet() {
        showShortSheet()
        rule.onNode(isDialog()).performTouchInput {
            click(Offset(40.dp.toPx(), sheet.requireOffset() + 12.dp.toPx()))
        }
        rule.waitForIdle()
        assertEquals(Expanded, sheet.currentValue)
        assertFalse(controlsVisible)
        assertFalse(controlsAppeared)
    }

    @Test
    fun bodyTapThenDragBesideHandleKeepsControlsHiddenUntilRelease() {
        showShortSheet()
        rule.onNodeWithTag("sheet-body").performTouchInput { click() }
        dragBesideHandleAndAssertDismissal()
    }

    @Test
    fun cancelledDragDoesNotSupplyAReleaseForTheNextDragBesideHandle() {
        showShortSheet()
        rule.onNodeWithTag("sheet-body").performTouchInput {
            down(Offset(center.x, 8f))
            moveBy(Offset(0f, heightPx * 0.2f), delayMillis = 64)
            advanceEventTime(200)
            up()
        }
        rule.waitForIdle()
        assertEquals(Expanded, sheet.currentValue)
        dragBesideHandleAndAssertDismissal()
    }

    private fun dragBesideHandleAndAssertDismissal() {
        rule.mainClock.autoAdvance = false
        rule.onNode(isDialog()).performTouchInput {
            down(Offset(40.dp.toPx(), sheet.requireOffset() + 12.dp.toPx()))
        }
        dragPastHalfway()
        rule.onNode(isDialog()).performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(controlsVisible)
    }

    @Test
    fun draggingLightingDownDuringOpeningDismissesAfterRelease() {
        interruptViewerOpening(skipPartiallyExpanded = false)
    }

    @Test
    fun draggingModelsDownDuringOpeningDismissesAfterRelease() {
        interruptViewerOpening(skipPartiallyExpanded = true)
    }

    private fun interruptViewerOpening(skipPartiallyExpanded: Boolean) {
        rule.mainClock.autoAdvance = false
        composeShortSheet(scrollable = true, skipPartiallyExpanded = skipPartiallyExpanded)
        rule.mainClock.advanceTimeUntil(1_000) { ::sheet.isInitialized && sheet.isVisible }
        assertEquals(Hidden, sheet.currentValue)
        val top = sheet.requireOffset()
        // The modal surface's own drag is disabled until it settles. A scrollable
        // child can still hand a downward fling to Material during the opening slide.
        rule.onNodeWithTag("sheet-body").performTouchInput {
            down(Offset(center.x, 8f))
            repeat(3) { moveBy(Offset(0f, heightPx * 0.17f), delayMillis = 10) }
        }
        assertTrue(sheet.requireOffset() > top)
        assertEquals(Hidden, sheet.currentValue)
        assertFalse(controlsVisible)
        assertFalse(controlsAppeared)
        rule.onNode(isDialog()).performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(controlsVisible)
    }

    @Test
    fun draggingSettingsBackDownDuringOpeningRestoresControls() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                sheet = rememberStandardBottomSheetState(initialValue = Hidden, skipHiddenState = false)
                var rootHeightPx by remember { mutableIntStateOf(0) }
                val motion = if (requested) {
                    rememberHomeSettingsMotion(sheet, rootHeightPx) { requested = false }
                } else null
                BottomSheetScaffold(
                    scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheet),
                    sheetDragHandle = null,
                    sheetPeekHeight = 220.dp,
                    sheetContent = {
                        Box((motion?.modifier ?: Modifier).fillMaxWidth().height(420.dp))
                    },
                ) {
                    Box(Modifier.fillMaxSize().onSizeChanged { rootHeightPx = it.height })
                }
                LaunchedEffect(sheet) { sheet.partialExpand() }
                if (chrome.settingsSheet != null && controlsVisible) {
                    SideEffect { controlsAppeared = true }
                }
            }
        }
        rule.mainClock.advanceTimeUntil(1_000) { ::sheet.isInitialized && sheet.isVisible }
        assertEquals(Hidden, sheet.currentValue)
        val top = sheet.requireOffset()
        val windowHeight = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        rule.onRoot().performTouchInput { down(Offset(center.x, top + 8f)) }
        repeat(3) {
            rule.onRoot().performTouchInput {
                moveBy(Offset(0f, (windowHeight - top) * 0.25f), delayMillis = 48)
            }
            rule.mainClock.advanceTimeByFrame()
        }
        assertTrue(sheet.requireOffset() > top)
        assertEquals(Hidden, sheet.currentValue)
        assertEquals(Hidden, sheet.targetValue)
        assertFalse(controlsVisible)
        assertFalse("The finger is still down", controlsAppeared)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(windowHeight, sheet.requireOffset(), 0.5f)
        assertTrue(controlsVisible)
        assertFalse(requested)
    }

    private fun showShortSheet() {
        composeShortSheet()
        rule.runOnIdle {
            assertEquals(Expanded, sheet.currentValue)
            assertTrue(sheet.requireOffset() > heightPx)
            assertFalse(controlsVisible)
            assertFalse("Controls appeared during opening", controlsAppeared)
        }
    }

    private fun composeShortSheet(scrollable: Boolean = false, skipPartiallyExpanded: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                PublishHomeViewerSheet(requested)
                if (requested) {
                    sheet = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
                    ViewerModalBottomSheet(
                        onDismissRequest = { requested = false },
                        sheetState = sheet,
                        modifier = Modifier.onSizeChanged { heightPx = it.height.toFloat() },
                        scrimColor = DemoSheetDefaults.NoScrim,
                    ) {
                        val body = Modifier.fillMaxWidth().height(220.dp).testTag("sheet-body")
                        if (scrollable) {
                            Box(body.verticalScroll(rememberScrollState())) { Box(Modifier.height(440.dp)) }
                        } else {
                            Box(body)
                        }
                    }
                }
                // Record every composition that would show the rail, even a one-frame flash.
                if (chrome.viewerRequested && controlsVisible) {
                    SideEffect { controlsAppeared = true }
                }
            }
        }
    }

    private fun startHandleDrag() {
        val handleY = sheet.requireOffset() + 8f
        rule.mainClock.autoAdvance = false
        rule.onNode(isDialog()).performTouchInput { down(Offset(center.x, handleY)) }
    }

    private fun assertEarlyDismissal() {
        dragPastHalfway()
        releaseAndAssertEarlyDismissal()
    }

    private fun releaseAndAssertEarlyDismissal() {
        rule.onNode(isDialog()).performTouchInput { up() }
        rule.mainClock.advanceTimeUntil(1_000) { controlsAppeared || sheet.currentValue == Hidden }
        assertTrue("Controls must return during the slide", controlsAppeared)
        assertTrue("The scene must stay framed during dismissal", chrome.holdSceneHeight)
        assertEquals(Expanded, sheet.currentValue)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
    }

    private fun dragPastHalfway() {
        repeat(4) {
            rule.onNode(isDialog()).performTouchInput {
                moveBy(Offset(0f, heightPx * 0.17f), delayMillis = 48)
            }
            rule.mainClock.advanceTimeByFrame()
            rule.mainClock.advanceTimeByFrame()
        }
        assertEquals(Hidden, sheet.targetValue)
        assertFalse("The finger is still down", controlsAppeared)
    }
}
