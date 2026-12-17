@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoColorScheme
import io.github.sceneview.demo.theme.demoDarkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

// The viewer must receive the request even while the dock, rail and tabs still match the texture.
internal val LocalHomeShowroomDark = compositionLocalOf<Boolean?> { null }

@Composable
internal fun HomeChromeTheme(theme: HomeStudioTheme, liveHome: Boolean, content: @Composable () -> Unit) {
    val requestedDark = MaterialTheme.demoDarkTheme
    SideEffect { theme.onRequest(requestedDark) }
    // Start the fallback at the first accepted frame. Further submissions keep the same
    // switch ID, so only a texture update or a reversal cancels this wait.
    LaunchedEffect(theme) {
        snapshotFlow { theme.pendingSwitch }.collectLatest { switch ->
            if (switch != null) {
                delay(CHROME_SWITCH_TIMEOUT_MS)
                theme.onSwitchTimeout(switch)
            }
        }
    }
    CompositionLocalProvider(LocalHomeShowroomDark provides requestedDark) {
        SceneViewDemoTheme(darkTheme = theme.chromeDark(requestedDark, liveHome)) {
            HomeChromeFade(theme, liveHome, content)
        }
    }
}

// Provide the clock, not its value. Only the dock, rail and tabs read it on each frame.
internal val LocalHomeChromeFade = compositionLocalOf<State<Float>?> { null }

@Composable
private fun HomeChromeFade(theme: HomeStudioTheme, liveHome: Boolean, content: @Composable () -> Unit) {
    val target = if (liveHome && LocalMotionEnabled.current) theme.fadeTargetDark else null
    // No clock until the first frame establishes a baseline. Leaving live Home or
    // disabling motion drops any in-flight fade and uses the released colours immediately.
    val fade = if (target == null) null else animateFloatAsState(
        targetValue = if (target) 1f else 0f,
        animationSpec = tween(SceneViewTokens.Duration.handoverMillis, easing = LinearEasing),
        label = "home-chrome-dark",
    )
    CompositionLocalProvider(LocalHomeChromeFade provides fade, content = content)
}

@Composable
internal fun homeChromeColor(role: (ColorScheme) -> Color): Color {
    val fraction = LocalHomeChromeFade.current?.value ?: return role(MaterialTheme.colorScheme)
    return lerp(role(demoColorScheme(false)), role(demoColorScheme(true)), fraction)
}

// Switching palettes avoids blending text into its background. Muted and accent roles
// can still be too close to the fading surface, so use the same palette's ink there.
@Composable
internal fun homeChromeContentColor(background: Color? = null, role: (ColorScheme) -> Color): Color {
    val fraction = LocalHomeChromeFade.current?.value ?: return role(MaterialTheme.colorScheme)
    val scheme = demoColorScheme(fraction >= 0.5f)
    val content = role(scheme)
    return if (background == null) content else content.readableOn(background, scheme.onSurface)
}

internal fun Color.readableOn(background: Color, fallback: Color): Color {
    val fg = luminance() + 0.05f
    val bg = background.luminance() + 0.05f
    return if (maxOf(fg, bg) >= 3f * minOf(fg, bg)) this else fallback
}

/** Home alone publishes its sheets to the root, whose bottom bar lives outside the scene. */
internal class HomeChromeState {
    private var window by mutableStateOf(IntSize.Zero)
    val windowHeightPx get() = window.height

    // Measured inside AnimatedVisibility so the last real height survives the fade.
    var railAndTabsPx by mutableIntStateOf(0)

    // A request hides the rail and tabs even before the sheet has measured.
    // Settings registers its motion only while settingsExpanded is true.
    var viewerRequested by mutableStateOf(false)
    var viewerSheet by mutableStateOf<HomeSheetMotion?>(null)
    var settingsSheet by mutableStateOf<HomeSheetMotion?>(null)

    // Resize only when a sheet crosses the rail, without recomposing the viewer on
    // every drag frame. Either sheet can cover the space while both are present.
    val holdSceneHeight by derivedStateOf {
        val settingsPeek = SceneViewTokens.Glass.sheetPeekFraction
        (viewerRequested && viewerSheet?.coversRail(window, railAndTabsPx, peekFraction = 0.5f) == true) ||
            settingsSheet?.coversRail(window, railAndTabsPx, settingsPeek) == true
    }

    fun bottomChromeVisible(homeVisible: Boolean): Boolean {
        if (!homeVisible) return true
        // Every active sheet must be on its way out. A viewer with no motion observer
        // keeps the rail hidden until its owner clears the request.
        if (viewerRequested && viewerSheet?.dismissalDecided != true) return false
        return settingsSheet?.dismissalDecided != false
    }

    fun onWindowSizeChanged(size: IntSize, railVisible: Boolean) {
        // On rotation with a sheet open, the hidden rail cannot remeasure. Let the scene
        // fill the window until the rail returns. Width-only changes keep its height.
        if (size.height != windowHeightPx && !railVisible) railAndTabsPx = 0
        window = size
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

    // The top edge of the surface, before content insets or scrolling move its children.
    val offsetPx get() = sheet.requireOffset()
    var size by mutableStateOf(IntSize.Zero)
    var hasShown by mutableStateOf(false)
    private var touchedDuringOpening by mutableStateOf(false)
    private var release by mutableStateOf<Release?>(null)

    fun coversRail(window: IntSize, railAndTabsPx: Int, peekFraction: Float): Boolean {
        if (size == IntSize.Zero) return false
        // Aim at the requested detent during the opening slide. After that, even a
        // drag that still targets Expanded can already have uncovered the rail.
        val opening = !hasShown && sheet.currentValue == SheetValue.Hidden && !touchedDuringOpening
        val partial = opening && sheet.hasPartiallyExpandedState && sheet.targetValue != SheetValue.Expanded
        val height = size.height.toFloat()
        return homeSheetCoversRail(
            windowWidthPx = window.width,
            windowHeightPx = window.height,
            railAndTabsPx = railAndTabsPx,
            sheetWidthPx = size.width,
            settledHeightPx = if (partial) minOf(height, window.height * peekFraction) else height,
            visibleTopPx = if (opening) null else offsetPx,
        )
    }

    // Observe without consuming touches from the sheet, its scrollable content or the sliders.
    val modifier = Modifier.pointerInput(sheet) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!hasShown) touchedDuringOpening = true
            release = null
            val downOffset = offsetPx
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            // Material can also drag from beside the clickable handle, outside both
            // observers. A tap must never supply a release for that later drag.
            val upOffset = offsetPx
            if (upOffset != downOffset) release = Release(sheet.currentValue, upOffset)
        }
    }

    // A short fling can still target its starting anchor before it picks up speed.
    // Retire the release when the sheet moves back up or settles at another open detent.
    val returnedToOpen by derivedStateOf {
        val released = release ?: return@derivedStateOf false
        sheet.currentValue != SheetValue.Hidden && !sheet.isAnimationRunning &&
            (sheet.currentValue != released.anchor || offsetPx < released.offset)
    }

    fun clearRelease() {
        release = null
    }

    fun openingDismissed(hiddenOffsetPx: Int): Boolean {
        return !hasShown && release != null && hiddenOffsetPx > 0 &&
            sheet.currentValue == SheetValue.Hidden && sheet.targetValue == SheetValue.Hidden &&
            !sheet.isAnimationRunning && offsetPx >= hiddenOffsetPx
    }

    // Hidden is also the initial value. Once shown, keep the controls visible through
    // the final Hidden frame until the owner clears the request. A drag can predict
    // Hidden and still turn around, and a settling fling may not set isAnimationRunning.
    val dismissalDecided by derivedStateOf {
        when {
            sheet.targetValue != SheetValue.Hidden -> false
            sheet.currentValue == SheetValue.Hidden -> hasShown
            sheet.isAnimationRunning -> true
            else -> release?.let { offsetPx > it.offset } == true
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
internal fun rememberHomeViewerMotion(sheet: SheetState): HomeSheetMotion? {
    val state = LocalHomeChromeState.current ?: return null
    val motion = rememberHomeSheetMotion(sheet)
    DisposableEffect(state, motion) {
        state.viewerSheet = motion
        onDispose { if (state.viewerSheet === motion) state.viewerSheet = null }
    }
    return motion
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
