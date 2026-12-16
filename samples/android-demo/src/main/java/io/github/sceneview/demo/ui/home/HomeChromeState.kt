@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Home alone publishes its sheets to the root, whose bottom bar lives outside the scene. */
internal class HomeChromeState {
    // A request hides the rail and tabs even before layout, or without a motion observer
    // (ModelUnitSheet). Settings registers its motion only while settingsExpanded is true.
    var viewerRequested by mutableStateOf(false)
    var viewerSheet by mutableStateOf<HomeSheetMotion?>(null)
    var settingsSheet by mutableStateOf<HomeSheetMotion?>(null)
    val viewerSheetOpen get() = viewerRequested && viewerSheet?.dismissalDecided != true
    val settingsSheetOpen get() = settingsSheet?.dismissalDecided == false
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
    var hasShown by mutableStateOf(false)
    private var releaseOffset by mutableStateOf<Float?>(null)

    // Observe without consuming touches from the sheet, its scrollable content or the sliders.
    val modifier = Modifier.pointerInput(sheet) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            releaseOffset = null
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            releaseOffset = sheet.requireOffset()
        }
    }

    // Hidden is also the initial value. Once shown, keep the controls visible through
    // the final Hidden frame until the owner clears the request. A drag can predict
    // Hidden and still turn around, and a settling fling may not set isAnimationRunning.
    val dismissalDecided by derivedStateOf {
        when {
            sheet.targetValue != SheetValue.Hidden -> false
            sheet.currentValue == SheetValue.Hidden -> hasShown
            sheet.isAnimationRunning -> true
            else -> releaseOffset?.let { sheet.requireOffset() > it } == true
        }
    }
}

@Composable
private fun rememberHomeSheetMotion(sheet: SheetState): HomeSheetMotion {
    val motion = remember(sheet) { HomeSheetMotion(sheet) }
    // currentValue settles only at rest; isVisible flips mid-way through the opening slide.
    if (sheet.currentValue != SheetValue.Hidden) SideEffect { motion.hasShown = true }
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
internal fun rememberHomeSettingsMotion(sheet: SheetState): HomeSheetMotion? {
    val state = LocalHomeChromeState.current ?: return null
    val motion = rememberHomeSheetMotion(sheet)
    DisposableEffect(state, motion) {
        state.settingsSheet = motion
        onDispose { if (state.settingsSheet === motion) state.settingsSheet = null }
    }
    return motion
}
