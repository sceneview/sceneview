@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.common.DemoSheetDefaults
import io.github.sceneview.demo.demos.BUNDLED_VIEWER_MODELS
import io.github.sceneview.demo.demos.BundledViewerModelSaver
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.SingleModelPicker
import io.github.sceneview.demo.demos.ViewerPanels
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import io.github.sceneview.demo.ui.viewer.ModelPickerSheet
import io.github.sceneview.demo.ui.viewer.ViewerModalBottomSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
        chrome.onWindowSizeChanged(IntSize(400, 890), railVisible = true)
        chrome.railAndTabsPx = 218
        chrome.onWindowSizeChanged(IntSize(410, 890), railVisible = false)
        assertEquals(218, chrome.railAndTabsPx)
        chrome.onWindowSizeChanged(IntSize(890, 400), railVisible = false)
        assertEquals(400, chrome.windowHeightPx)
        assertEquals(0, chrome.railAndTabsPx)
        // The visible rail can already have reported its new size before the root does.
        chrome.railAndTabsPx = 180
        chrome.onWindowSizeChanged(IntSize(400, 890), railVisible = true)
        assertEquals(180, chrome.railAndTabsPx)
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
    fun homeSlidesTheFullPickerOverBothANewAndAnAlreadySelectedCar() {
        val home = HomeModelViewerState()
        val car = BUNDLED_VIEWER_MODELS.single { it.assetName == "khronos_car_concept" }
        lateinit var picker: SingleModelPicker
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                // RootScreen remeasures the live Home as soon as the bottom bar starts returning.
                Scaffold(bottomBar = {
                    AnimatedVisibility(controlsVisible, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
                        Box(Modifier.fillMaxWidth().height(218.dp).onSizeChanged { chrome.railAndTabsPx = it.height })
                    }
                }) { padding ->
                    Box(Modifier.fillMaxSize().onSizeChanged {
                        chrome.onWindowSizeChanged(it, railVisible = controlsVisible)
                    }.padding(padding)) {
                        HomeScene(home, active = true, onSamples = {}, chromeState = chrome) {
                            // No Filament on Robolectric. Keep ModelViewerDemo's saveable choice,
                            // Home handoff, Back handling and complete offline catalogue.
                            var selected by rememberSaveable(stateSaver = BundledViewerModelSaver) {
                                mutableStateOf(home.selectedModel)
                            }
                            SideEffect { home.selectedModel = selected }
                            picker = remember { SingleModelPicker() }
                            val panels = ViewerPanels(false, emptyList(), sheetVisible = picker.open)
                            PublishHomeViewerSheet(panels.sheetVisible)
                            BackHandler(enabled = panels.handlesBack) { picker.open = false }
                            picker.Sheet(
                                homeState = home,
                                selectedKey = selected.key,
                                snapshotEngine = null,
                                onModeChange = { error("Home has no scenes") },
                                onSelectModel = { selected = it },
                            )
                        }
                    }
                }
            }
        }

        repeat(2) {
            rule.runOnIdle { picker.open = true }
            val window = rule.onNode(isDialog()).fetchSemanticsNode().size
            val motion = checkNotNull(chrome.viewerSheet)
            assertEquals("The real catalogue must fill the dialog", window.height, motion.size.height)
            assertPickerSlide(car, window, motion) { home.selectedModel }
            assertFalse(picker.open)
        }
    }

    @Test
    fun pickingCarStartsTheSwapAndSlidesModelsDownBeforeRemoval() {
        val watch = BUNDLED_VIEWER_MODELS.first()
        val car = BUNDLED_VIEWER_MODELS.single { it.assetName == "khronos_car_concept" }
        var selected by mutableStateOf(watch)
        rule.setContent {
            CompositionLocalProvider(LocalHomeChromeState provides chrome) {
                PublishHomeViewerSheet(requested)
                if (requested) ModelPickerSheet(
                    models = listOf(watch, car),
                    selectedKey = selected.key,
                    currentScene = null,
                    scenes = emptyList(),
                    onSelect = { selected = it },
                    onScene = { error("Home has no scenes") },
                    onDismiss = { requested = false },
                )
            }
        }
        val window = rule.onNode(isDialog()).fetchSemanticsNode().size
        val motion = checkNotNull(chrome.viewerSheet)
        rule.runOnIdle {
            chrome.onWindowSizeChanged(window, railVisible = true)
            chrome.railAndTabsPx = motion.size.height / 4
        }
        assertPickerSlide(car, window, motion) { selected }
        assertFalse(requested)
    }

    private fun assertPickerSlide(
        car: BundledViewerModel,
        window: IntSize,
        motion: HomeSheetMotion,
        selected: () -> BundledViewerModel,
    ) {
        assertTrue(chrome.holdSceneHeight)
        assertFalse(controlsVisible)
        val card = rule.onNodeWithText(car.displayName)
        val openTop = motion.offsetPx
        var previousTop = openTop
        var previousCardTop = card.getUnclippedBoundsInRoot().top
        var visibleSteps = 0
        var releasedWhileRequested = false
        rule.mainClock.autoAdvance = false
        card.performTouchInput { click() }
        // Bound a stalled dismissal, but let the sheet's position determine when the rail clears.
        for (frame in 1..120) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            if (!chrome.viewerRequested) break
            assertSame("The picker was replaced on frame $frame", motion, chrome.viewerSheet)

            val top = motion.offsetPx
            val cardTop = card.getUnclippedBoundsInRoot().top
            assertTrue("Models moved up on frame $frame", top >= previousTop)
            if (top > previousTop) {
                assertEquals(car, selected())
                assertTrue("Controls must return during dismissal", controlsVisible)
                // Count real card movement through the middle of the slide. A fast spring
                // can move for many more frames with only a sliver of sheet still visible.
                val progress = (top - openTop) / motion.size.height
                if (progress in 0.1f..0.75f && cardTop > previousCardTop) visibleSteps++
            }
            previousTop = top
            previousCardTop = cardTop

            val coversRail = chrome.windowHeightPx - top >= chrome.railAndTabsPx
            assertEquals("Rail coverage on frame $frame", coversRail, chrome.holdSceneHeight)
            if (!coversRail) releasedWhileRequested = true
        }
        assertTrue("Only $visibleSteps moving frames across the visible slide", visibleSteps >= 5)
        assertTrue("Scene height must release before dismissal", releasedWhileRequested)
        assertFalse("Models never dismissed", chrome.viewerRequested)
        // The last frame can dispose the dialog. Its motion still exposes the final offset.
        assertFalse(
            "The Models sheet was dismissed with at least one pixel still visible",
            motion.coversRail(window, railAndTabsPx = 1, peekFraction = 0.5f),
        )

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertFalse(chrome.holdSceneHeight)
        assertTrue(controlsVisible)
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
    fun handleDragReleasesTheSceneBeforeItRestoresControls() {
        showShortSheet()
        val window = rule.onNode(isDialog()).fetchSemanticsNode().size
        rule.runOnIdle {
            chrome.onWindowSizeChanged(window, railVisible = true)
            chrome.railAndTabsPx = (heightPx * 0.75f).toInt()
            assertTrue(chrome.holdSceneHeight)
        }
        startHandleDrag()
        dragPastHalfway()
        assertFalse(chrome.holdSceneHeight)
        assertFalse(controlsVisible)
        releaseAndAssertEarlyDismissal()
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
