@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
    // Both layers observe the same decision in the same frame, including during dismissal.
    var viewerSheet by mutableStateOf<HomeSheetMotion?>(null)
    var settingsSheet by mutableStateOf<HomeSheetMotion?>(null)
    val viewerSheetOpen get() = viewerSheet?.hidesChrome == true
    val settingsSheetOpen get() = settingsSheet?.hidesChrome == true
}

internal val LocalHomeChromeState = staticCompositionLocalOf<HomeChromeState?> { null }

/**
 * An explicit hide commits immediately. A drag can predict Hidden and still turn around.
 * Material can settle a fling without setting isAnimationRunning, so also accept downward
 * travel after release. A null distance means there has been no release yet.
 */
internal fun homeSheetHidesChrome(
    current: SheetValue,
    target: SheetValue,
    animating: Boolean,
    travelAfterRelease: Float?,
): Boolean = when {
    target != SheetValue.Hidden -> true
    current == SheetValue.Hidden || animating -> false
    else -> travelAfterRelease == null || travelAfterRelease <= 0f
}

internal class HomeSheetMotion(private val sheet: SheetState) {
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

    // Only invalidate the viewer when the decision changes, never on every pixel of a slide.
    val hidesChrome by derivedStateOf {
        homeSheetHidesChrome(
            sheet.currentValue, sheet.targetValue, sheet.isAnimationRunning,
            releaseOffset?.let { sheet.requireOffset() - it },
        )
    }
}

@Composable
internal fun homeViewerSheetModifier(sheet: SheetState): Modifier {
    val state = LocalHomeChromeState.current ?: return Modifier
    val motion = remember(sheet) { HomeSheetMotion(sheet) }
    DisposableEffect(state, motion) {
        state.viewerSheet = motion
        onDispose { state.viewerSheet = null }
    }
    return motion.modifier
}

@Composable
internal fun rememberHomeSettingsMotion(sheet: SheetState): HomeSheetMotion? {
    val state = LocalHomeChromeState.current ?: return null
    val motion = remember(sheet) { HomeSheetMotion(sheet) }
    DisposableEffect(state, motion) {
        state.settingsSheet = motion
        onDispose { state.settingsSheet = null }
    }
    return motion
}
