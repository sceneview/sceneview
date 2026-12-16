@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.first

/** Home alone publishes its sheets to the root, whose bottom bar lives outside the scene. */
internal class HomeChromeState(val sceneFrame: (dark: Boolean) -> Bitmap? = { null }) {
    var windowHeightPx by mutableIntStateOf(0)
        private set
    // Measured inside AnimatedVisibility so the last real height survives the fade.
    var railAndTabsPx by mutableIntStateOf(0)

    // A request hides the rail and tabs even before layout, or without a motion observer
    // (ModelUnitSheet). Settings registers its motion only while settingsExpanded is true.
    var viewerRequested by mutableStateOf(false)
    var viewerSheet by mutableStateOf<HomeSheetMotion?>(null)
    var settingsSheet by mutableStateOf<HomeSheetMotion?>(null)

    // Retain the frame until disposal, including the last frame of an interrupted opening.
    // The rail can start fading back in as soon as the dismissal is committed.
    val holdSceneHeight get() = viewerRequested || settingsSheet != null

    fun bottomChromeVisible(homeVisible: Boolean): Boolean {
        if (!homeVisible || !holdSceneHeight) return true
        // Every active sheet must be on its way out. A viewer with no motion observer
        // keeps the rail hidden until its owner clears the request.
        if (viewerRequested && viewerSheet?.dismissalDecided != true) return false
        return settingsSheet?.dismissalDecided != false
    }

    fun onWindowHeightChanged(height: Int, railVisible: Boolean) {
        // On rotation with a sheet open, the hidden rail cannot remeasure. Let the scene
        // fill the window until the rail returns. Width-only changes keep its height.
        if (height != windowHeightPx && !railVisible) railAndTabsPx = 0
        windowHeightPx = height
    }
}

internal val LocalHomeChromeState = staticCompositionLocalOf<HomeChromeState?> { null }

@Composable
internal fun PublishHomeViewerSheet(requested: Boolean) {
    val state = LocalHomeChromeState.current ?: return
    if (requested) {
        DisposableEffect(state) {
            state.viewerRequested = true
            onDispose { state.viewerRequested = false }
        }
    }
}

internal class HomeSheetMotion(private val sheet: SheetState) {
    private data class Release(val anchor: SheetValue, val offset: Float)

    var hasShown by mutableStateOf(false)
    private var release by mutableStateOf<Release?>(null)

    // Observe without consuming touches from the sheet, its scrollable content or the sliders.
    val modifier = Modifier.pointerInput(sheet) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            release = null
            val downOffset = sheet.requireOffset()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            // Material can also drag from beside the clickable handle, outside both
            // observers. A tap must never supply a release for that later drag.
            val upOffset = sheet.requireOffset()
            if (upOffset != downOffset) release = Release(sheet.currentValue, upOffset)
        }
    }

    // A short fling can still target its starting anchor before it picks up speed.
    // Retire the release when the sheet moves back up or settles at another open detent.
    val returnedToOpen by derivedStateOf {
        val released = release ?: return@derivedStateOf false
        sheet.currentValue != SheetValue.Hidden && !sheet.isAnimationRunning &&
            (sheet.currentValue != released.anchor || sheet.requireOffset() < released.offset)
    }

    fun clearRelease() {
        release = null
    }

    fun openingDismissed(hiddenOffsetPx: Int): Boolean {
        return !hasShown && release != null && hiddenOffsetPx > 0 &&
            sheet.currentValue == SheetValue.Hidden && sheet.targetValue == SheetValue.Hidden &&
            !sheet.isAnimationRunning && sheet.requireOffset() >= hiddenOffsetPx
    }

    // Hidden is also the initial value. Once shown, keep the controls visible through
    // the final Hidden frame until the owner clears the request. A drag can predict
    // Hidden and still turn around, and a settling fling may not set isAnimationRunning.
    val dismissalDecided by derivedStateOf {
        when {
            sheet.targetValue != SheetValue.Hidden -> false
            sheet.currentValue == SheetValue.Hidden -> hasShown
            sheet.isAnimationRunning -> true
            else -> release?.let { sheet.requireOffset() > it.offset } == true
        }
    }
}

@Composable
private fun rememberHomeSheetMotion(sheet: SheetState): HomeSheetMotion {
    val motion = remember(sheet) { HomeSheetMotion(sheet) }
    // currentValue settles only at rest; isVisible flips mid-way through the opening slide.
    if (sheet.currentValue != SheetValue.Hidden) SideEffect { motion.hasShown = true }
    if (motion.returnedToOpen) SideEffect { motion.clearRelease() }
    return motion
}

@Composable
internal fun homeViewerSheetModifier(sheet: SheetState): Modifier {
    val state = LocalHomeChromeState.current ?: return Modifier
    val motion = rememberHomeSheetMotion(sheet)
    DisposableEffect(state, motion) {
        state.viewerSheet = motion
        onDispose { if (state.viewerSheet === motion) state.viewerSheet = null }
    }
    return motion.modifier
}

@Composable
internal fun rememberHomeSettingsMotion(
    sheet: SheetState,
    hiddenOffsetPx: Int,
    onOpeningDismissed: () -> Unit,
): HomeSheetMotion? {
    val state = LocalHomeChromeState.current ?: return null
    val motion = rememberHomeSheetMotion(sheet)
    // Unlike a modal sheet, BottomSheetScaffold has no dismiss callback. When a drag
    // interrupts opening, currentValue can stay Hidden throughout. Wait for release
    // and the actual bottom edge, never just a predicted Hidden while dragging.
    LaunchedEffect(motion, hiddenOffsetPx) {
        snapshotFlow { motion.openingDismissed(hiddenOffsetPx) }.first { it }
        onOpeningDismissed()
    }
    DisposableEffect(state, motion) {
        state.settingsSheet = motion
        onDispose { if (state.settingsSheet === motion) state.settingsSheet = null }
    }
    return motion
}
