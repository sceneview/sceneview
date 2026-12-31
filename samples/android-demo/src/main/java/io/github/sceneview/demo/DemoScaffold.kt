@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    io.github.sceneview.ExperimentalSceneViewApi::class,
)

package io.github.sceneview.demo


import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.replay.LocalARSessionProbe
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.common.DemoMotionSensors
import io.github.sceneview.demo.common.MotionSensorSessionProbe
import io.github.sceneview.demo.common.motionSensorSilentForced
import io.github.sceneview.demo.common.rememberDemoMotionSensorSilent
import io.github.sceneview.demo.common.placement.PlacementActionCard
import io.github.sceneview.demo.common.placement.PlacementCard
import io.github.sceneview.demo.common.DemoSheetDefaults
import io.github.sceneview.demo.common.RequestLightStatusBarIcons
import io.github.sceneview.capture.PhotoFormat
import io.github.sceneview.capture.SceneRecorder
import io.github.sceneview.capture.SceneRecording
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.demo.recording.VIDEO_MIME
import io.github.sceneview.demo.recording.formatElapsed
import io.github.sceneview.demo.recording.openCapture
import io.github.sceneview.demo.recording.shareCapture
import io.github.sceneview.demo.demos.homeLockupFits
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.logSampleInteraction
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.ui.home.HomeChromeOverlayTheme
import io.github.sceneview.demo.ui.home.HomeRailLap
import io.github.sceneview.demo.ui.home.HomeViewerDock
import io.github.sceneview.demo.ui.openAboutLink
import io.github.sceneview.demo.ui.home.LocalHomeChromeState
import io.github.sceneview.demo.ui.home.LocalHomeStudioTheme
import io.github.sceneview.demo.ui.home.homeFramingHeight
import io.github.sceneview.demo.ui.home.rememberHomeSettingsMotion
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.StageChrome
import io.github.sceneview.demo.theme.motionFade
import io.github.sceneview.demo.theme.themedStageChrome
import io.github.sceneview.demo.ui.DemoCodeSheet
import io.github.sceneview.demo.ui.DemoRecipes
import io.github.sceneview.demo.ui.GlassActionPill
import io.github.sceneview.demo.ui.GlassChipBar
import io.github.sceneview.demo.ui.GlassIconButton
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.demo.ui.LocalGlassGround
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.haptic.SceneViewHaptic
import io.github.sceneview.haptic.rememberHapticFeedback
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Asset source state surfaced as the suffix of the identity pill (#1152 Stage 3).
 *
 * Demos that load models via `SketchfabAssetResolver` expose this state to
 * advertise the offline / streaming / cached origin of the currently visible
 * asset.
 *
 * - [Streamed] — model came from the Sketchfab CDN and is now cached on disk
 *   (LRU). Subsequent launches are instant.
 * - [Streaming] — fetch in progress; the visual is the bundled fallback for
 *   the moment, swapping to the streamed model when [Streamed] is reached.
 * - [Bundled] — no API key or network → showing the offline fallback declared
 *   in the slug registry. Demos still render fully.
 *
 * Demos that never touch the resolver pass `null` so no suffix is shown.
 */
enum class AssetSourceState { Streamed, Streaming, Bundled }

/**
 * One item of the [DemoScaffold] bottom dock.
 *
 * Rendered inside the floating toolbar as an icon over a visible [caption], on a
 * 48 dp-minimum touch target; [label] is its content description. [selected] puts
 * icon and caption on a filled `dock-selected` pill so a toggle (wireframe on, grid on)
 * reads as active, and a screen reader says "selected". Set [toggle] on an item that is a switch,
 * so that it also says when it is off. At most four items are shown before the auto-appended
 * Controls item and the optional accent.
 *
 * **Why the caption (#3402).** Icon-only docks force the user to decode glyphs: the
 * viewer's Recenter reticle read as a zoom control, and "Models" and "View in AR"
 * were the same cube twice — once outlined, once filled. A one-word caption under
 * each icon is the M3 navigation-bar idiom and `DESIGN.md` already reserves
 * `type-caption` for "dock labels". [caption] defaults to [label] so a call site
 * only overrides it when the accessible name is longer than the visible one
 * ("Demo settings" → "Settings").
 */
data class DockItem(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val caption: String = label,
    /**
     * Greyed out like a disabled item, but still takes the tap: for an action that cannot run yet
     * and says why when tapped (Measure's Plan, #4765), where a disabled item would ignore the tap.
     */
    val dimmed: Boolean = false,
    /** Show the accent's label beside its icon; other dock items keep their captions. */
    val inlineLabel: Boolean = false,
    /**
     * The item is an on/off switch whose value is [selected]: a screen reader reads "on" or "off",
     * as it does for the switches of the settings sheet. Leave it off for one choice among several,
     * and for an action whose [label] already changes with the state ("Play", "Pause").
     */
    val toggle: Boolean = false,
    /** A replacement is loading. Keep the action tappable so another pick can supersede it. */
    val loading: Boolean = false,
)

/**
 * Shared scaffold for all demo screens — version 3 (edge-to-edge glass chrome).
 *
 * The 3D / AR scene fills the **whole window**. There is no top app bar: the
 * chrome is a glass layer floating over the media, padded by `safeDrawing`
 * insets, and it is theme-independent — white on media in light and dark alike
 * (`final-spec.md` §3, `DESIGN.md` Liquid Glass). The sheets, by contrast,
 * follow the app theme.
 *
 * **Top row** (16 dp margins): back glass button (contentDescription
 * "Navigate back" — Maestro's per-demo liveness gate taps it) · identity pill
 * with the demo [title] and the optional [assetSource] suffix · the QA pill
 * (`" QA ×"`, unchanged — the rendering suite keys on it). The overflow "⋮"
 * menu that used to end this row is gone (#3328): its actions moved into the
 * settings sheet, so there is one settings surface instead of two.
 *
 * **Dock**: up to four [dock]
 * items, the always-appended *Controls* item (it carries `SETTINGS_FAB` +
 * "Demo settings", so `DemoInteractionTest` opens the same sheet it always
 * did), and an optional [dockAccent] rendered as a filled primary button — the
 * AR action. Always present, since the Controls item is now the only way to
 * Reset, send feedback or toggle QA mode. [SETTINGS_FAB_RESERVED_SPACE] names
 * the band it occupies; the `bottomOverlay` slot stacks **above** that band,
 * measured from the real dock. In a wide, compact-height window the stack and dock
 * share a scrollable column at the end. Settings occupies that same column (#4361).
 *
 * **Chrome toggle**: a tap on the scene — observed in the `Initial` pointer
 * pass without consuming, so the 3D view keeps every drag, tap and pinch —
 * fades the whole chrome out and back (300 ms). Forced visible under
 * TalkBack (touch exploration) and in `DemoSettings.qaMode`, so automation
 * that taps the viewport and then asserts on the chrome keeps working.
 *
 * **Loading**: `firstFrameRendered != null` covers the viewport until the
 * first Filament frame is presented (#1022) — the stage colour, a progress
 * indicator and the optional [loadingLabel] — and crossfades it out over
 * 350 ms. It never shows the demo's preview image: that flashed a picture
 * framed and lit unlike the scene about to replace it (#3402). After 12 s
 * without a frame the cover gives way to an explicit "Still loading…" card
 * with a Retry action ([onReset]) instead of a blank viewport. AR demos pass
 * `null` on purpose: their viewport is the live camera feed (#1361).
 * [sceneReady], when given, names the viewport "Scene ready" instead of
 * `firstFrameRendered`: a demo whose HDR lands after the cover lifts passes
 * `FirstFrameState.sceneReady` so captures wait for it (#4174).
 *
 * **Settings sheet** (the single settings surface, #3328): a non-modal glass sheet
 * (#3827) — `surfaceContainer` at the `glass-sheet` opacity, 28 dp top radius, no
 * scrim. Beside the scene it replaces the controls. At the bottom it rests
 * at a third of the window and can be dragged up. Opened from the
 * dock's Controls item at the detent this demo was last left at (#2084,
 * persisted per demo via [DemoSheetDetentStore]). It stacks the demo's own
 * [controls], then — behind a divider — Reset ([onReset]), Send feedback and
 * the QA-mode toggle. [onResetSettings] adds a "Reset" text button pinned in
 * the sheet header. [peekHeader] — a short live status such as "3 anchors placed"
 * — is rendered as a glass status pill at the top of the bottom band; the old
 * peek chip it used to label is gone. While the sheet is open the dock fades out:
 * through a glass sheet it read as a ghost row of buttons that were not there, and
 * the sheet carries its own close button. A demo that opens a sheet of its own (the
 * Model Viewer's Lighting sheet) passes [dockHidden] for the same reason.
 *
 * **Overlays**: [topOverlay] and [bottomOverlay] are scaffold-owned,
 * collision-free slots (#2779, #3237). The top slot starts below the identity
 * row and the bottom slot ends above the dock, both from **measured** bounds,
 * so no demo constant can drift out of sync with the chrome. Both are Columns:
 * two children stack, they never overlap. [bottomOverlayReservesScene] insets
 * the scene by the measured bottom band so the hero object can never descend
 * under it (#2957) — as long as that leaves a scene: in a window too short for both bands
 * (a phone in landscape) the scene stays full-frame under the glass instead. Either way
 * [LocalDemoSceneCover] says what the chrome and the settings sheet cover of the slot, ready
 * to be passed to `SceneView(contentPadding = …)`.
 *
 * **Themed stage**: every stage is media by default, so the chrome over it is the
 * theme-independent glass of [StageChrome.Media]. A demo that draws its own stage (the Rerun
 * replay and landing, #4080) passes [themedStage]: in light theme the ground, the glass, the
 * chrome bands and the status-bar icons then follow [StageChrome.Light], and everything under
 * the scaffold reads them from [LocalStageChrome].
 */

/**
 * Height of the glass identity row (back button + title pill) plus its gutter,
 * provided to the `scene` slot so demos that draw their own top-centre status
 * (e.g. the AR "Scanning for surfaces…" pill) can start below the chrome.
 *
 * Zero outside a [DemoScaffold] — which today means previews only. This line used
 * to read "`ArViewTab` draws the same pill in a plain tab"; that stopped being true
 * when the tab and the `ar-placement` demo were unified onto one scaffold, and the
 * KDoc was never corrected.
 */
val LocalDemoChromeTopInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * The bottom mirror of [LocalDemoChromeTopInset]: how much room the scaffold's bottom chrome
 * takes over the `scene` slot, **excluding** the system bars, so a demo that anchors
 * something at the bottom of the camera — a coaching line, a decision card, the SDK's
 * coaching card — lands above that chrome instead of behind it.
 *
 * Zero with a side column. Use [demoCoachingPadding] for cards that need both edges.
 * The chrome is the dock band and, when there is one, everything the scaffold stacks above
 * it: the mode pill of a consolidated card, the Record pill, the demo's own `bottomOverlay`.
 * The scaffold draws all of it **after** the scene slot, so whatever the scene parks lower
 * than this is drawn behind it. Counting only the dock left the "No surface found" card's
 * buttons behind the mode pill (#4509, #4503). See [demoChromeBottomInset].
 *
 * The value is measured, not a token: the dock's height is `Layout.dockHeight` today,
 * but a chip that wraps at 200 % text makes the band taller, and a constant would not
 * know. A demo adds its own gutter (`Space.md`) on top of it.
 *
 * With nothing stacked above the dock this is the dock **band** — the toolbar and its
 * gutter, what you can see — and not the scaffold's own `dockClearance` reserve, which
 * floors at 104 dp against an 80 dp dock so the scene viewport and the bottom-overlay stack
 * keep extra room. A demo that published the reserve here would put its coaching line 40 dp
 * above the dock while believing it had asked for 16.
 *
 * Zero outside the scaffold or when the controls sit beside the scene.
 */
val LocalDemoChromeBottomInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * [LocalDemoChromeBottomInset]'s value: the top edge of whatever the scaffold draws over the
 * bottom of the scene, measured up from the safe area.
 *
 * @param dockBand           The dock band: toolbar plus gutter, system bar excluded.
 * @param overlayBand        The measured bottom band — its content, the dock reserve under it
 *   and the system bar. Zero when nothing is stacked above the dock.
 * @param overlayContent     Height of what is actually drawn in that band: the status pill,
 *   the demo's overlay, the mode and Record pills. Zero when the band is composed but empty —
 *   a `bottomOverlay` lambda that emits nothing at this step — and then the band's own dock
 *   reserve (104 dp against an 80 dp dock) is not chrome: the scene is told about the dock
 *   alone, exactly as on a screen with no band at all.
 * @param navigationBarInset The system bar that [overlayBand] includes.
 * @param sceneReserved      The scene slot is already inset by the band
 *   (`bottomOverlayReservesScene`): none of it is over the scene, so only the dock band is
 *   left to report.
 */
internal fun demoChromeBottomInset(
    dockBand: Dp,
    overlayBand: Dp,
    overlayContent: Dp,
    navigationBarInset: Dp,
    sceneReserved: Boolean,
): Dp = if (sceneReserved || overlayContent <= 0.dp) {
    dockBand
} else {
    maxOf(dockBand, overlayBand - navigationBarInset)
}

/**
 * Width of the scaffold's bottom chrome — the dock and the pills stacked above it, all
 * centred — or [Dp.Unspecified] when it leaves no known room beside it: outside a
 * [DemoScaffold], or while the demo's own `bottomOverlay` or status pill is up, which may
 * span the whole width.
 *
 * A side column has no centered bottom band. Its width is [demoChromeEndInset] and this
 * value is [Dp.Unspecified], so cards do not also reserve room for a dock below them.
 */
val LocalDemoChromeBottomWidth = androidx.compose.runtime.compositionLocalOf { Dp.Unspecified }

/**
 * How a demo tells the scaffold about what it anchors over the bottom of its own scene, one
 * gutter above the scaffold's chrome ([LocalDemoChromeBottomInset]): the placement screen's
 * decision card and coaching line. Each element reports its top edge in window pixels and
 * whether messages must wait for it, or null when it shows nothing. Keys keep registrations
 * independent, so removing one leaves the others intact. A no-op outside a [DemoScaffold].
 *
 * The scaffold cannot measure it — it lives in the `scene` slot — yet its snackbar lands
 * exactly there, one gutter above the same chrome. Reported, the snackbar rests above it
 * instead of across its buttons (#4483). Use [reportsDemoSceneBottomCard].
 */
internal val LocalDemoSceneBottomCard =
    androidx.compose.runtime.compositionLocalOf<(Any, DemoSceneBottomCard?) -> Unit> { { _, _ -> } }

/** A measured card; a corner card defers messages because they can span both columns. */
internal data class DemoSceneBottomCard(val topPx: Int, val deferSnackbar: Boolean)

/**
 * Reports this element to the scaffold as the demo's bottom-anchored card
 * ([LocalDemoSceneBottomCard]), so a snackbar rests above it. Goes after the paddings that
 * place the element, so the reported box is what is drawn. An element measured empty reports
 * nothing, as does one that has left the composition. Set [deferSnackbar] for a corner card:
 * even beside the chrome, it can overlap a wider snackbar at large font scales. The message
 * waits until the card leaves instead of being placed across its text or actions.
 */
@Composable
internal fun Modifier.reportsDemoSceneBottomCard(deferSnackbar: Boolean = false): Modifier {
    val report = LocalDemoSceneBottomCard.current
    val key = remember { Any() }
    DisposableEffect(report, key) { onDispose { report(key, null) } }
    return onGloballyPositioned { coordinates ->
        report(
            key,
            if (coordinates.size.height > 0) {
                DemoSceneBottomCard(coordinates.positionInWindow().y.roundToInt(), deferSnackbar)
            } else {
                null
            },
        )
    }
}

/**
 * How much of the scene the scaffold's settings sheet covers from the bottom edge, in dp — zero
 * while it is hidden (#4053).
 *
 * The sheet is glass over a live scene, so a demo that frames a subject can re-frame it into
 * the band above the sheet instead of leaving its lower part under the glass. The value follows
 * the sheet's **target** detent, so the change is known as the sheet starts to move and a demo
 * can ease its camera alongside it. Fully dragged up, the value stays at the peek height: the
 * band above an expanded sheet is too thin to frame anything in, and the user dragged up to
 * reach the controls, not to watch the model shrink to a sliver.
 */
val LocalDemoSheetCover = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * How much of the scene the scaffold's bottom chrome floats over, in dp above the bottom system
 * inset: the dock reserve, plus the pills stacked on it (status, record, mode switch) when there
 * are any.
 *
 * A scene that scrolls under the chrome ends its content this far up, or its last rows stay under
 * the mode pill and the settings button with nothing left to scroll: 3D Scan's landing hid its
 * fourth and fifth sessions that way. Unlike [LocalDemoChromeBottomInset] — the dock band alone,
 * for something that rests a gutter above it — this is the whole stack. Unlike
 * [LocalDemoSceneCover] — made for a `SceneView`'s `contentPadding` — it leaves out the system
 * inset, which a scrolling screen has already padded for, and the settings sheet, which must not
 * resize a list while it is dragged. Measured, so it lands one frame late; zero outside a
 * [DemoScaffold].
 */
val LocalDemoBottomChromeCover = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The dock and its gutter alone, measured: what a model stands above when the hint on the dock may cross it. */
internal val LocalDemoDockBand = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * What the scaffold draws **over the `scene` slot**, measured inwards from the slot's own top and
 * bottom edges and the logical end. The controls occupy the end on a sideways phone,
 * inside the safe area. Elsewhere the bottom cover is whichever reaches
 * higher of the controls band above the dock and the settings sheet (#4310).
 *
 * It is made to be handed to the SDK as is — `SceneView(contentPadding = LocalDemoSceneCover.current)`
 * — so a demo whose scene runs edge to edge under the glass still frames, and picks, its subject
 * in the band the chrome leaves free.
 *
 * Unlike [LocalDemoSheetCover] this is the sheet's **real position**, read every frame it moves:
 * dragged, flung or fully expanded, the value is where the glass is, and a camera fed with it
 * follows the sheet on the sheet's own curve. It is also relative to the slot rather than to the
 * window: under [DemoScaffold]'s `bottomOverlayReservesScene` the slot is already inset by the
 * bands, and only what the sheet covers beyond them is left to report.
 *
 * Full screen (#4558) eases the bands to zero on `motion-focus`, and back on the way out: a camera
 * fed with this value re-frames on that curve.
 *
 * Zero outside a [DemoScaffold].
 */
val LocalDemoSceneCover = androidx.compose.runtime.compositionLocalOf { PaddingValues(0.dp) }

/**
 * [LocalDemoSceneCover] with the settings sheet closed: the bands the chrome keeps over the
 * `scene` slot at rest (#4326).
 *
 * This is the area to **fit a camera distance for**. The SDK's `contentPadding` makes the band the
 * chrome leaves free the lens's whole field, so a subject fitted for the resting band keeps the
 * same share of whatever band a rising sheet leaves: the picture follows the sheet, smaller, with
 * nothing to recompute. Fitting for the live cover instead rebuilds the orbit on every frame of a
 * drag, and throws away the angle the user had set the moment Settings opens.
 *
 * In full screen (#4558) it is zero from the first frame: the state the screen settles in, while
 * [LocalDemoSceneCover] is still on its way there.
 *
 * Zero outside a [DemoScaffold].
 */
val LocalDemoSceneRestingCover = androidx.compose.runtime.compositionLocalOf { PaddingValues(0.dp) }

/** Space beside the scene for cards that already apply their own safe drawing insets. */
@Composable
internal fun demoChromeEndInset(): Dp =
    LocalDemoSceneRestingCover.current.calculateEndPadding(LocalLayoutDirection.current)

@Composable
internal fun demoCoachingPadding(top: Dp = 0.dp) =
    PaddingValues(top = top, end = demoChromeEndInset(), bottom = LocalDemoChromeBottomInset.current)

/**
 * How much of the `scene` slot the settings sheet covers right now, following every frame of a
 * drag, without the chrome's bands. Zero with the sheet closed and outside a [DemoScaffold].
 */
val LocalDemoSceneSheetCover = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** The sheet's cover inside the scene slot, excluding its bottom inset. */
internal fun demoSceneSheetCover(sheetCover: Dp, slotBottom: Dp): Dp =
    (sheetCover - slotBottom).coerceAtLeast(0.dp)

/**
 * Whether insetting the scene by the bands above and below it still leaves a scene worth the
 * name — `bottomOverlayReservesScene`'s own precondition.
 *
 * On a phone in landscape the two bands add up to more than the window is tall: the inset left a
 * zero-height viewport, no frame was ever drawn and the first-frame cover ended on "stalled".
 * Below [MIN_RESERVED_SCENE_HEIGHT] the scaffold keeps the scene full-frame under the glass
 * instead and reports the bands through [LocalDemoSceneCover].
 *
 * `true` while the window has not been measured yet, so the first composition lays out as before.
 */
internal fun demoSceneReserveFits(windowHeight: Dp, topBand: Dp, bottomBand: Dp): Boolean =
    windowHeight <= 0.dp || windowHeight - topBand - bottomBand >= MIN_RESERVED_SCENE_HEIGHT

/**
 * [LocalDemoSceneCover]'s value: the chrome's bands and the sheet, less what the slot is already
 * inset by. Never negative.
 *
 * @param chromeTop    Identity row and status bar (or the top overlay band when it is taller).
 * @param chromeBottom Controls band, dock and navigation bar.
 * @param sheetCover   Height of the settings sheet above the window's bottom edge, right now.
 * @param slotTop      Top inset the scaffold already applies to the slot.
 * @param slotBottom   Bottom inset the scaffold already applies to the slot.
 */
internal fun demoSceneCover(
    chromeTop: Dp,
    chromeBottom: Dp,
    sheetCover: Dp,
    slotTop: Dp,
    slotBottom: Dp,
    chromeEnd: Dp = 0.dp,
): PaddingValues = PaddingValues(
    end = chromeEnd,
    top = (chromeTop - slotTop).coerceAtLeast(0.dp),
    bottom = (maxOf(chromeBottom, sheetCover) - slotBottom).coerceAtLeast(0.dp),
)

/**
 * The least scene height `bottomOverlayReservesScene` may leave between its two bands. Under it
 * a model is a strip a finger covers whole; the scene is better off full-frame under the glass.
 */
internal val MIN_RESERVED_SCENE_HEIGHT = 160.dp

/**
 * Provides [LocalDemoSceneCover] to [content].
 *
 * A composable of its own because it reads the sheet's offset, which changes on every frame of a
 * drag: only this scope and the demos that read the local recompose with it, not the scaffold.
 */
@Composable
private fun ProvideDemoSceneCover(
    sheetState: SheetState,
    sceneHeightPx: Int,
    chromeTop: Dp,
    chromeBottom: Dp,
    chromeEnd: Dp,
    slotTop: Dp,
    slotBottom: Dp,
    focused: Boolean,
    focusProgress: androidx.compose.runtime.State<Float>,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    // Full screen (#4558): the live bands ease out on `motion-focus` and back in on the way out,
    // so a camera that follows them glides to the whole screen and home again. The resting bands
    // are where they settle — none in full screen — so a fit made for them is made once, for the
    // state the screen is going to, and eased by the demo that makes it.
    val chromeShare = 1f - focusProgress.value
    val easedTop = chromeTop * chromeShare
    val easedBottom = chromeBottom * chromeShare
    val sheetCoverPx by remember(sheetState, sceneHeightPx) {
        androidx.compose.runtime.derivedStateOf {
            // The scene and sheet share a top edge, even when Home keeps the scene shorter.
            // The offset has no value until the sheet has been laid out once.
            val top = try {
                sheetState.requireOffset()
            } catch (_: IllegalStateException) {
                Float.NaN
            }
            if (top.isNaN() || sceneHeightPx <= 0) 0f else (sceneHeightPx - top).coerceAtLeast(0f)
        }
    }
    val sheetCoverDp = if (chromeEnd > 0.dp) 0.dp else with(density) { sheetCoverPx.toDp() }
    val cover = demoSceneCover(
        chromeTop = easedTop,
        chromeBottom = easedBottom,
        chromeEnd = chromeEnd * chromeShare,
        sheetCover = sheetCoverDp,
        slotTop = slotTop,
        slotBottom = slotBottom,
    )
    // The same bands with the sheet closed. Remembered, so the demos that only read this one are
    // not recomposed by a sheet on the move, nor by full screen on its way.
    val restingCover = remember(chromeTop, chromeBottom, chromeEnd, slotTop, slotBottom, focused) {
        demoSceneCover(
            chromeTop = if (focused) 0.dp else chromeTop,
            chromeBottom = if (focused) 0.dp else chromeBottom,
            chromeEnd = if (focused) 0.dp else chromeEnd,
            sheetCover = 0.dp,
            slotTop = slotTop,
            slotBottom = slotBottom,
        )
    }
    CompositionLocalProvider(
        LocalDemoSceneCover provides cover,
        LocalDemoSceneRestingCover provides restingCover,
        LocalDemoSceneSheetCover provides demoSceneSheetCover(sheetCoverDp, slotBottom),
        LocalDemoFullScreen provides focused,
        content = content,
    )
}

/** "Get the code" of the current demo, for any scaffold slot or overlay; null without a recipe. */
internal val LocalDemoOpenRecipe = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun DemoScaffold(
    title: String,
    onBack: () -> Unit,
    controls: (@Composable ColumnScope.() -> Unit)? = null,
    assetSource: AssetSourceState? = null,
    firstFrameRendered: androidx.compose.runtime.State<Boolean>? = null,
    sceneReady: androidx.compose.runtime.State<Boolean>? = null,
    peekHeader: String? = null,
    onResetSettings: (() -> Unit)? = null,
    onReset: (() -> Unit)? = null,
    topOverlay: (@Composable DemoTopOverlayScope.() -> Unit)? = null,
    bottomOverlay: (@Composable DemoBottomOverlayScope.() -> Unit)? = null,
    bottomOverlayReservesScene: Boolean = false,
    arSessionFailed: Boolean = false,
    arOverlaysEnabled: Boolean = true,
    // Rear-camera hosts opt in; the AR tab / tap-to-place host already owns this watch.
    monitorArMotionSensors: Boolean = false,
    dock: List<DockItem> = emptyList(),
    dockAccent: DockItem? = null,
    // The app-level actions (Reset, Send feedback, QA mode) in a ⋮ menu at the end of the
    // identity row instead of a Settings item in the dock (#4807). For a screen with no
    // `controls` of its own, where that dock item opened a sheet of two rows: with no other
    // dock item either, no dock is drawn at all and the bottom band reaches down to the gutter.
    actionsMenu: Boolean = false,
    loadingLabel: String? = null,
    onSamples: (() -> Unit)? = null,
    homeLiveFps: androidx.compose.runtime.State<Int>? = null,
    // Home's "Code" pill: off while the snippet under the headline is the way to the code.
    homeCodePill: Boolean = true,
    chromeToggleOnTap: Boolean = false,
    // The demo's own overlays leave with the chrome on a scene tap (#4379). Off by default: a
    // status pill or a capture button is not chrome, and stays when the dock goes.
    overlaysFollowChrome: Boolean = false,
    dockHidden: Boolean = false,
    // Filming (a debug extra a demo reads): the identity row and the dock stay hidden whatever a
    // scene tap, TalkBack or QA mode says. The demo's own bands are its to keep or drop.
    chromeHidden: Boolean = false,
    // Debug home poster capture: suppress drawing, retaining all measured framing bands.
    qaCleanHomeFrame: Boolean = false,
    themedStage: Boolean = false,
    // The stage a themed demo draws in the same colours in both themes (3D Scan's result keeps
    // its capture's dark stage, 2026-11-13): the scene's ground, the ground under the status bar
    // and its icons take its colours, while the controls keep the theme's.
    sceneChrome: StageChrome? = null,
    // The settings sheet's glass lets a scene read through it. Over a stage of text — a table of
    // figures — the rows behind would read through the sheet's own: such a stage asks for the
    // opaque `surface-container` a browsing sheet has.
    opaqueSheet: Boolean = false,
    recorder: SceneRecorder? = null,
    // The consolidated card's mode pill. A demo with screens of its own passes `null` on the ones
    // past its landing: the pill switches the whole demo, which is not on offer mid-replay.
    modeSwitch: DemoModeSwitch? = LocalDemoModeSwitch.current,
    // The recipe of the mode on screen, for a demo that switches scenes without a `DemoModeHost`.
    modeCode: DemoModeCode? = LocalDemoModeCode.current,
    // `FirstFrameState.contentIssue`: a model or environment the scene is held for failed to
    // load, or is taking long. Said over the stage, so neither is just an empty one (#4459).
    contentIssue: androidx.compose.runtime.State<DemoContentIssue?>? = null,
    contentFailureLabel: String? = null,
    // `false` for a screen that stands in for a scene without drawing one (the camera
    // permission card): its viewport is never named "Scene ready" (#4460).
    hasScene: Boolean = true,
    scene: @Composable BoxScope.() -> Unit
) {
    val motionSensors = remember(monitorArMotionSensors) { DemoMotionSensors() }
    val motionSensorSilent = monitorArMotionSensors && rememberDemoMotionSensorSilent(motionSensors)
    val pinnedMotionSensorCard = monitorArMotionSensors && motionSensorSilentForced()
    val enclosingProbe = LocalARSessionProbe.current
    val sessionProbe = remember(motionSensors, enclosingProbe) {
        MotionSensorSessionProbe(motionSensors, enclosingProbe)
    }

    // The stage's ground and the chrome over it (#4080): media glass unless the demo draws a
    // themed stage of its own, which then follows the app theme.
    val chrome = if (themedStage) themedStageChrome() else StageChrome.Media
    val stage = sceneChrome ?: chrome
    val haptic = rememberHapticFeedback()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val resetScope = rememberCoroutineScope()
    val resetConfirmation = stringResource(R.string.demo_reset_done)

    // The shared capture actions (samples step 0). A demo that hands over the SDK's [recorder]
    // gets "Take photo" and "Record video" rows in its settings sheet; while a recording runs, a
    // Stop pill with the elapsed time sits in the bottom band, and a finished photo or video is
    // offered to Share (photo) or Play (video) in a snackbar. Opened through the retired
    // `video-recording` id, the Record pill shows in the band on arrival.
    val recordSampleId = LocalSampleId.current
    val recordOpenedByLink = remember { recorder != null && DemoSettings.consumeOpenRecordAction() }
    val recordPillShown = recorder != null && (recorder.isRecording || recordOpenedByLink)
    val recordSaved = stringResource(R.string.demo_record_saved)
    val recordPlay = stringResource(R.string.demo_record_play)
    val recordFailed = stringResource(R.string.demo_record_failed)
    val recordLimit = stringResource(R.string.demo_record_limit, formatElapsed(DEMO_RECORD_LIMIT_MILLIS))
    val photoSaved = stringResource(R.string.demo_photo_saved)
    val photoFailed = stringResource(R.string.demo_photo_failed)
    val captureShare = stringResource(R.string.demo_capture_share)
    // Every end of a recording lands here — the Stop pill, the sheet row, and the recorder
    // stopping by itself at the demo's limit.
    if (recorder != null) {
        DisposableEffect(recorder) {
            recorder.onRecordingFinished = { recording: SceneRecording? ->
                resetScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    if (recording == null) {
                        snackbarHostState.showSnackbar(recordFailed, duration = SnackbarDuration.Short)
                    } else {
                        val result = snackbarHostState.showSnackbar(
                            message = if (recording.reachedMaxDuration) recordLimit else recordSaved,
                            actionLabel = recordPlay,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed &&
                            !openCapture(context, recording.file, VIDEO_MIME)
                        ) {
                            snackbarHostState.showSnackbar(recordFailed, duration = SnackbarDuration.Short)
                        }
                    }
                }
            }
            onDispose { recorder.onRecordingFinished = null }
        }
    }
    val toggleRecording: () -> Unit = {
        if (recorder != null) {
            haptic.medium()
            if (recorder.isRecording) {
                recorder.stopRecording()
                logSampleInteraction(recordSampleId, "record_stop")
            } else if (
                recorder.startRecording(settings = VideoSettings(maxDurationMillis = DEMO_RECORD_LIMIT_MILLIS))
            ) {
                logSampleInteraction(recordSampleId, "record_start")
            } else {
                resetScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(recordFailed, duration = SnackbarDuration.Short)
                }
            }
        }
    }
    val takePhoto: () -> Unit = {
        if (recorder != null) {
            haptic.medium()
            logSampleInteraction(recordSampleId, "photo")
            resetScope.launch {
                val file = recorder.savePhoto(format = PhotoFormat.JPEG)
                snackbarHostState.currentSnackbarData?.dismiss()
                if (file == null) {
                    snackbarHostState.showSnackbar(photoFailed, duration = SnackbarDuration.Short)
                } else {
                    val result = snackbarHostState.showSnackbar(
                        message = photoSaved,
                        actionLabel = captureShare,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        shareCapture(context, file, PhotoFormat.JPEG.mimeType)
                    }
                }
            }
        }
    }

    // Chrome visibility. Starts visible; a scene tap toggles it. TalkBack users
    // explore by touch, so hiding controls behind a viewport tap would strand
    // them — and qa_mode automation taps the viewport then asserts the chrome.
    val touchExploration = remember(context) {
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
    }
    var chromeToggled by rememberSaveable { mutableStateOf(true) }

    // Full screen (#4558): the identity row's last button gives the scene the whole window —
    // the chrome, the demo's own top and bottom bands and the system bars step
    // aside, and the scene slot loses its reserve. The one way back sits where the button
    // was, and Back does the same. It wins over QA mode and TalkBack, which only keep the
    // chrome from a scene *tap*: this is an explicit request.
    var focused by rememberSaveable { mutableStateOf(false) }
    DemoFullScreenSystemBars(focused)
    val focusTelemetryId = LocalSampleId.current
    val setFocused: (Boolean) -> Unit = { on ->
        haptic.selection()
        focused = on
        if (on) logSampleInteraction(focusTelemetryId, "fullscreen")
    }
    val focusAlpha by animateFloatAsState(
        targetValue = if (focused) 0f else 1f,
        animationSpec = SceneViewTokens.Motion.fade(),
        label = "demo-full-screen",
    )
    // How far the scene has gone into full screen, 0 → 1 on `motion-focus`: the bands the chrome
    // leaves the scene ease out with it, so a camera framed by them re-frames on that curve
    // instead of jumping the frame the chrome leaves (#4558). Read only where the bands are
    // provided, so the scaffold itself does not recompose with it.
    val focusProgress = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = SceneViewTokens.Motion.focus(),
        label = "demo-full-screen-framing",
    )

    val chromeVisible = !focused && !chromeHidden && (chromeToggled || touchExploration || DemoSettings.qaMode)
    val cleanHomeFrame = resolveQaCleanHomeFrame(qaCleanHomeFrame)
    // A demo that opted in (#4379) loses its overlays with the chrome: the scene gets the window.
    val overlaysShown = !overlaysFollowChrome || chromeVisible

    val syncHomeChromeTheme = onSamples != null && themedStage && LocalHomeStudioTheme.current != null
    // The system bar keeps its own ground when a scene tap hides the controls. Its icon
    // request must live just as long; full screen hides the bar and releases both.
    // On Home, the request lives inside [HomeStageChromeOverlay] so status bar icons flip in
    // lockstep with the studio without recomposing the scene (#5867).
    if (!syncHomeChromeTheme) {
        RequestLightStatusBarIcons(active = !focused && stage.lightStatusIcons)
    }

    val hasOverlaySlot = bottomOverlay != null || modeSwitch != null
    val bottomStackShown = hasOverlaySlot || peekHeader != null || motionSensorSilent || recordPillShown
    val noDock = actionsMenu && dock.isEmpty() && dockAccent == null
    // Home has its own rail. A transient recording or sensor pill must never move the camera
    // or switch sheet hosts on a screen without a dock or an overlay slot.
    val sideWidth = if (onSamples == null && (!noDock || hasOverlaySlot)) demoSideWidth() else 0.dp
    val side = sideWidth > 0.dp

    // Height of the identity row (glass buttons + gutter, excluding the status-bar
    // inset) — the top band's mirror of the dock band. Floored at the token row for
    // the same reason `dockBandClearance` is: the measurement only lands after the
    // layout pass that produced it, one frame late. A demo whose main thread then
    // blocks on a model load keeps that first frame on screen for seconds, and with
    // a zero reserve its top overlay sat under the back button (#3801).
    var identityRowPx by remember(side) { mutableIntStateOf(0) }
    val identityRow = maxOf(
        IDENTITY_ROW_MIN_HEIGHT,
        with(LocalDensity.current) { identityRowPx.toDp() },
    )
    var settingsExpanded by rememberSaveable { mutableStateOf(false) }
    var codeSheetOpen by rememberSaveable { mutableStateOf(false) }
    // `sample_interaction` / `settings`: every sample's settings sheet, logged in one place.
    val telemetrySampleId = LocalSampleId.current
    val demoEntry = remember(telemetrySampleId, modeCode) {
        ALL_DEMOS.find { it.id == telemetrySampleId }?.showing(modeCode)
    }
    val onGetCode = demoCodeAction(demoEntry) {
        settingsExpanded = false
        codeSheetOpen = true
    }
    LaunchedEffect(settingsExpanded) {
        if (settingsExpanded) logSampleInteraction(telemetrySampleId, "settings")
    }

    // Reset + its snackbar confirmation, hoisted out of the chrome: the sheet is the
    // only caller since the overflow menu was folded into it.
    val onResetConfirmed: (() -> Unit)? = onReset?.let { reset ->
        {
            haptic.medium()
            reset()
            resetScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = resetConfirmation,
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    // The settings sheet is a standard (non-modal) sheet, not a modal one (#3827). A
    // `ModalBottomSheet` cannot rest lower than half the screen — its partial detent is
    // hard-wired to 50 % — and it dims everything around it with a scrim that also eats
    // every touch on the scene. Together they hid exactly what the sheet is for: you
    // dragged "Roll" or tapped "Release" and the result happened behind the sheet. As a
    // `BottomSheetScaffold` sheet it rests at `sheet-peek` (about a third of the window),
    // there is no scrim, the scene above it stays live and touchable, and dragging up
    // reveals the rest. Same model as iOS `presentationDetents` with background
    // interaction enabled.
    // Keep the open request across rotation, but never carry a bottom detent into a side sheet.
    val settingsSheetState = key(side) {
        rememberStandardBottomSheetState(initialValue = SheetValue.Hidden, skipHiddenState = false)
    }
    var rootHeightPx by remember { mutableIntStateOf(0) }
    val homeSettingsMotion = if (onSamples != null && settingsExpanded) {
        rememberHomeSettingsMotion(settingsSheetState, rootHeightPx) { settingsExpanded = false }
    } else null
    val settingsHideChrome = settingsExpanded && homeSettingsMotion?.dismissalDecided != true
    val homeChrome = LocalHomeChromeState.current
    val dockHiddenBySheet = dockHidden && homeChrome?.viewerSheet?.dismissalDecided != true
    val hideBottomChrome = settingsHideChrome || dockHiddenBySheet
    val settingsScaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = settingsSheetState,
    )
    // The controls are composed only while the sheet is open or animating, exactly as
    // they were under the modal sheet — a demo's controls may run effects of their own.
    val settingsSheetComposed = settingsExpanded ||
        settingsSheetState.currentValue != SheetValue.Hidden ||
        settingsSheetState.targetValue != SheetValue.Hidden
    var settingsContentPx by remember(side) { mutableIntStateOf(0) }
    val rootDensity = LocalDensity.current
    // Peek = a third of the window, or the whole sheet when its controls are shorter
    // than that — a detent taller than the sheet would leave an empty glass band.
    fun peekHeightPx(height: Int) =
        minOf(height * SceneViewTokens.Glass.sheetPeekFraction, settingsContentPx.toFloat())
    val settingsPeekPx = peekHeightPx(rootHeightPx)
    val settingsPeek = with(rootDensity) { settingsPeekPx.toDp() }
    // Aim at the final peek while the rail fades under a full-width Home sheet.
    val homeWindowHeight = homeChrome?.windowHeightPx ?: 0
    val holdSceneHeight = homeChrome?.holdSceneHeight == true
    val settingsSheetCover = when {
        settingsSheetState.targetValue == SheetValue.Hidden -> 0.dp
        holdSceneHeight -> with(rootDensity) { peekHeightPx(homeWindowHeight).toDp() }
        else -> settingsPeek
    }

    // Keep the native surface, poster and dock together. The sheet outside this box
    // always gets the full available height and shares the scene's top edge.
    fun sceneHeight(available: Int) = homeFramingHeight(
        available, homeWindowHeight, homeChrome?.railAndTabsPx ?: 0, holdSceneHeight,
    )
    val sceneBounds = if (homeChrome == null) Modifier else Modifier.layout { measurable, constraints ->
        val height = sceneHeight(constraints.maxHeight)
        val content = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(constraints.maxWidth, constraints.maxHeight) { content.place(0, 0) }
    }

    // Keep at least the top ~44% of the window open so tall portrait sheets never hide the
    // 3D scene while adjusting sliders; shorter sheets hug their own content below this cap.
    val settingsMaxHeight = if (rootHeightPx == 0) {
        Dp.Infinity
    } else {
        val available = with(rootDensity) {
            (rootHeightPx - WindowInsets.safeDrawing.getTop(rootDensity)).toDp()
        }
        minOf(
            available - SceneViewTokens.Space.x2l,
            maxOf(SETTINGS_SHEET_MIN_CAP, available * SETTINGS_SHEET_MAX_FRACTION),
        )
    }

    // `settingsExpanded` is the one driver: the dock and a restored instance state set
    // it, the close button, Back and a drag to the bottom clear it.
    LaunchedEffect(settingsExpanded, side) {
        if (side) return@LaunchedEffect
        if (settingsExpanded) {
            // Let the controls compose and measure first, so the peek detent exists.
            snapshotFlow { settingsContentPx }.filter { it > 0 }.first()
            withFrameNanos { }
            // #2084: reopen at the detent this demo was last left at.
            val restored = DemoSheetDetentStore.lastDetent(context, title)
            // Read the state, not the composition-time `settingsPeekPx`: this coroutine
            // outlives the composition that launched it.
            // On Home the rail and the tabs leave as the sheet opens, and the root grows with them.
            // Judge the detents at that final height: a sheet that only fits the peek once they are
            // gone would lose its PartiallyExpanded anchor on the way there, and Material 3 then
            // sets the offset to NaN, which crashes the next layout.
            val settledHeightPx = maxOf(rootHeightPx, homeChrome?.windowHeightPx ?: 0)
            val hasExpandedDetent =
                settingsContentPx > settledHeightPx * SceneViewTokens.Glass.sheetPeekFraction
            // #4539: a sheet no taller than the peek (a demo with no `controls`: Send
            // feedback and QA mode only) has ONE open detent. Material 3 drops the
            // PartiallyExpanded anchor when the peek equals the sheet height and keeps
            // Expanded, at the very same place — so `partialExpand()` targeted an anchor that
            // did not exist and left the sheet parked under the window's bottom edge:
            // Settings hid the dock and showed nothing (AR Surfaces, the AR View tab, AR Face…).
            if (!hasExpandedDetent || restored == SheetValue.Expanded) {
                settingsSheetState.expand()
            } else {
                settingsSheetState.partialExpand()
            }
        } else if (settingsSheetState.currentValue != SheetValue.Hidden ||
            settingsSheetState.targetValue != SheetValue.Hidden
        ) {
            settingsSheetState.hide()
        }
    }
    // The state starts `Hidden`, so this fires once before the sheet has ever shown —
    // only a `Hidden` reached after a shown detent is a dismissal (#1420).
    var settingsHasShown by remember(side) { mutableStateOf(false) }
    LaunchedEffect(settingsSheetState, settingsSheetState.currentValue) {
        when (val value = settingsSheetState.currentValue) {
            SheetValue.Expanded,
            SheetValue.PartiallyExpanded -> {
                settingsHasShown = true
                haptic.selection()
                // #2084: persist the detent the user just settled on.
                DemoSheetDetentStore.setLastDetent(context, title, value)
            }
            SheetValue.Hidden -> {
                if (settingsHasShown) {
                    settingsHasShown = false
                    if (settingsExpanded) {
                        // Dragged down to dismiss (#1154 Stage 3).
                        haptic.selection()
                        settingsExpanded = false
                    }
                }
            }
        }
    }
    BackHandler(enabled = settingsExpanded) { settingsExpanded = false }
    // Registered after the sheet's, so Back leaves full screen first.
    BackHandler(enabled = focused) { setFocused(false) }
    // The settings sheet is chrome too: full screen closes it.
    LaunchedEffect(focused) { if (focused) settingsExpanded = false }

    // Ground only the glass controls, inside their own outlines. Full-width gradients drawn
    // after `scene` darken its text too, even when a pill already has an opaque fill (#3733).
    CompositionLocalProvider(
        LocalARSessionProbe provides if (monitorArMotionSensors) sessionProbe else enclosingProbe,
        LocalMotionSensorSilent provides motionSensorSilent,
        LocalStageChrome provides chrome,
        LocalGlassGround provides chrome.scrimDock,
        LocalDemoOpenRecipe provides onGetCode,
        LocalDemoModeCode provides modeCode,
    ) {
        // Measured by the dock, read by the scene's bottom stack and by the snackbar.
        var dockBandPx by remember(side) { mutableIntStateOf(0) }
        // Whether the bottom band is composed at all. Its measurement outlives it — the
        // Record pill comes and goes, an AR session fails — so the scene and the snackbar are
        // only told about a band that is up.
        val bottomBandShown = if (pinnedMotionSensorCard) {
            true
        } else if (arSessionFailed) {
            modeSwitch != null
        } else {
            arOverlaysEnabled && bottomStackShown
        }
        // Height of the `bottomOverlay` band, measured (never assumed) so
        // `bottomOverlayReservesScene` can inset the viewport by exactly the room the
        // overlay takes — including the dock band it stacks on, the system-bar inset,
        // and whatever the font scale does to the chip text (#2957). The snackbar reads
        // it too, to rest above the stack instead of across it (#4483).
        var bottomOverlayBandPx by remember(side) { mutableIntStateOf(0) }
        // Height of what that band actually draws, apart from its dock reserve: zero for a
        // band that is composed but empty, which is then no stack for anyone.
        var bottomOverlayContentPx by remember(side) { mutableIntStateOf(0) }
        // Each scene card owns its edge in window pixels. The highest one holds the resting
        // line, and disposing another card cannot clear it ([reportsDemoSceneBottomCard]).
        val sceneBottomCards = remember { mutableStateMapOf<Any, DemoSceneBottomCard>() }
        val reportSceneBottomCard = remember {
            { key: Any, card: DemoSceneBottomCard? ->
                if (card == null) sceneBottomCards.remove(key) else sceneBottomCards[key] = card
                Unit
            }
        }
        var sdkOverlayCount by remember { mutableIntStateOf(0) }
        val reportSdkOverlay = remember { { visible: Boolean -> sdkOverlayCount += if (visible) 1 else -1 } }
        Box(Modifier.fillMaxSize()) {
            val sheetColor = if (opaqueSheet) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                DemoSheetDefaults.glassContainerColor()
            }
            val settings: @Composable (Modifier) -> Unit = { modifier ->
                DemoSettingsSheet(
                    controlsContent = controls,
                    haptic = haptic,
                    recording = recorder?.isRecording == true,
                    onRecord = if (recorder != null) {
                        {
                            toggleRecording()
                            settingsExpanded = false
                        }
                    } else {
                        null
                    },
                    // The sheet closes first so the photo shows the scene, not the sheet.
                    onPhoto = if (recorder != null && !recorder.isRecording) {
                        {
                            settingsExpanded = false
                            takePhoto()
                        }
                    } else {
                        null
                    },
                    onReset = onResetConfirmed,
                    onResetSettings = onResetSettings,
                    onGetCode = onGetCode,
                    onClose = {
                        haptic.selection()
                        settingsExpanded = false
                    },
                    modifier = modifier,
                    side = side,
                )
            }
            BottomSheetScaffold(
                sheetContent = {
                    if (!side && settingsSheetComposed) {
                        settings(
                            (homeSettingsMotion?.modifier ?: Modifier)
                                .heightIn(max = settingsMaxHeight)
                                .onSizeChanged {
                                    settingsContentPx = it.height
                                    homeSettingsMotion?.size = it
                                },
                        )
                    }
                },
                scaffoldState = settingsScaffoldState,
                sheetPeekHeight = settingsPeek,
                sheetShape = RoundedCornerShape(
                    topStart = SceneViewTokens.Radius.xl,
                    topEnd = SceneViewTokens.Radius.xl,
                ),
                sheetContainerColor = sheetColor,
                sheetContentColor = MaterialTheme.colorScheme.onSurface,
                // Tonal elevation would tint the glass towards primary and a shadow would draw a
                // dark band over the scene along the sheet's edge; the glass carries the edge.
                sheetTonalElevation = 0.dp,
                sheetShadowElevation = 0.dp,
                // The handle is drawn inside the measured content, so the peek clamp above
                // accounts for it.
                sheetDragHandle = null,
                // Edge-to-edge: the scene owns every pixel; the chrome applies the insets.
                containerColor = Color.Transparent,
                // No `snackbarHost` slot here on purpose (#3325): the scaffold would place it
                // flush with the window edge, where it covered the dock's buttons instead of
                // floating clear above them. [DemoSnackbarHost] places it by hand, after the
                // scaffold, from the same measured dock band as `bottomOverlay` and from that
                // overlay's own measured band.
            ) { _ ->
                val bottomOverlayBand = with(LocalDensity.current) { bottomOverlayBandPx.toDp() }
                // Width of the dock and of the scaffold's own pills above it (mode, Record),
                // for [LocalDemoChromeBottomWidth].
                var dockWidthPx by remember(side) { mutableIntStateOf(0) }
                var bandFooterWidthPx by remember(side) { mutableIntStateOf(0) }
                var topOverlayBandPx by remember(side) { mutableIntStateOf(0) }
                val density = LocalDensity.current
                val topOverlayBand = with(density) { topOverlayBandPx.toDp() }
                val statusBarInset = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }

                // Height of the dock band (toolbar + gutter, excluding the navigation-bar
                // inset), measured for the same reason: the toolbar height is a token, but a
                // measurement is what keeps the reserve honest under a future redesign. Kept
                // as a high-water mark so a chrome fade-out cannot reflow the overlay.
                val dockBand = with(LocalDensity.current) { dockBandPx.toDp() }

                // Room the dock band takes at the bottom — the same floor-or-measured
                // value `bottomOverlay` clears, shared with the snackbar below so both
                // float above the dock instead of behind or through it (#3325). The dock
                // always exists now (#3328): it carries the Controls item that opens the
                // one settings surface, even on a demo with no controls of its own, so
                // the clearance is unconditional.
                // Two different jobs, two values — conflating them is what put every bottom
                // overlay 40 dp above a dock it was supposed to clear by 16 dp.
                //
                // `dockClearance` is a RESERVE: room the scene viewport and the bottom-overlay
                // stack keep free. Its 104 dp floor is deliberately more than the dock is tall
                // (`SETTINGS_FAB_RESERVED_SPACE` budgets 64 + 16 + 24 dp of breathing room), so
                // an overlay reads as stacked above the dock rather than resting on it.
                //
                // `dockBandClearance` is the BAND you can see: the toolbar plus its gutter, and
                // nothing else. Anything that positions itself a gutter above the dock has to
                // measure from this one, or it inherits the reserve's 24 dp on top of its own
                // gutter and lands 40 dp up. Floored at the token band rather than 104 dp so the
                // first frame, before `onDockBandHeight` reports, is already the right height.
                // No dock at all (#4807): the band rests `space-lg` off the safe area, a camera's
                // shutter height above the gesture bar.
                val dockClearance = if (noDock) {
                    SceneViewTokens.Space.lg
                } else {
                    maxOf(SETTINGS_FAB_RESERVED_SPACE, dockBand)
                }
                val dockBandClearance = if (noDock) {
                    SceneViewTokens.Space.lg
                } else {
                    maxOf(
                        SceneViewTokens.Layout.dockHeight + SceneViewTokens.Space.md,
                        dockBand,
                    )
                }
                // What the chrome covers of the window, top and bottom. A demo that reserves the
                // scene gets its slot inset by exactly these — unless that would leave no scene at
                // all (a phone in landscape), in which case the slot stays full-frame and the bands
                // are only reported, through [LocalDemoSceneCover] (#4310).
                // In full screen nothing covers the scene: no bands to report, no reserve.
                // The bands at rest, focused or not: [ProvideDemoSceneCover] eases them out.
                val restChromeTop = maxOf(identityRow + statusBarInset, topOverlayBand)
                val chromeTop = if (focused) 0.dp else restChromeTop
                val navigationBarInset = with(density) {
                    WindowInsets.safeDrawing.getBottom(density).toDp()
                }
                val landscapeHomeCornerDock = dockAccent?.inlineLabel == true && isLandscapeHome()
                val restChromeBottom = if (side || landscapeHomeCornerDock) {
                    navigationBarInset
                } else {
                    maxOf(bottomOverlayBand, dockBandClearance + navigationBarInset)
                }
                val chromeBottom = if (focused) 0.dp else restChromeBottom
                // The whole bottom stack above the system inset, for a scene that scrolls under it.
                // The measured band counts the inset (see `DemoBottomOverlay`), so it comes off here.
                // In full screen nothing covers it.
                val bottomChromeCover = if (focused || side || landscapeHomeCornerDock) {
                    0.dp
                } else {
                    maxOf(dockClearance, bottomOverlayBand - navigationBarInset)
                }
                val reservesScene = !focused && !side && bottomOverlayReservesScene && demoSceneReserveFits(
                    windowHeight = with(density) { rootHeightPx.toDp() },
                    topBand = chromeTop,
                    bottomBand = bottomOverlayBand,
                )
                val slotTop = if (reservesScene) chromeTop else 0.dp
                val slotBottom = if (reservesScene) bottomOverlayBand else 0.dp

                // The sheet scaffold consumes no insets and its content padding (the peek
                // height) is ignored on purpose: the scene stays full-bleed under the sheet, and
                // every child that applies `safeDrawing` gets the real bars once (#3237).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Inset scenes otherwise expose the window background (#3983).
                        .then(if (bottomOverlayReservesScene) Modifier.background(stage.ground) else Modifier)
                        .onSizeChanged { rootHeightPx = it.height }
                        .then(sceneBounds),
                ) {
                    // The viewport names its own state (#3444): "Scene loading" while the cover
                    // is up, "Scene ready" once a frame has actually reached the surface.
                    // TalkBack gets a viewport that says whether there is anything to look at,
                    // and device QA gets a POSITIVE signal to wait on — waiting for the cover to
                    // be *absent* passes trivially in the instant between `launchApp` and the
                    // first composition, which is how a black `materials` frame was captured and
                    // shipped as a passing QA screenshot. A demo with no first-frame state (AR:
                    // the viewport is the camera feed) is ready as soon as it is composed.
                    val viewportReady = hasScene &&
                        demoSceneReady((sceneReady ?: firstFrameRendered)?.value)
                    val sceneReadyContentDescription = stringResource(R.string.demo_scene_ready_cd)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = slotTop, bottom = slotBottom)
                            // Observe taps without taking them: the 3D view keeps its drags.
                            .sceneTapToggle(enabled = chromeToggleOnTap && !touchExploration) {
                                chromeToggled = !chromeToggled
                            }
                            .then(
                                if (viewportReady) {
                                    Modifier.semantics {
                                        contentDescription = sceneReadyContentDescription
                                    }
                                } else {
                                    Modifier
                                }
                            ),
                        content = {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalDemoChromeTopInset provides if (focused) {
                                    0.dp
                                } else {
                                    identityRow + SceneViewTokens.Space.sm
                                },
                                LocalDemoChromeBottomInset provides if (focused || side || landscapeHomeCornerDock) {
                                    0.dp
                                } else demoChromeBottomInset(
                                    dockBand = dockBandClearance,
                                    overlayBand = if (bottomBandShown) bottomOverlayBand else 0.dp,
                                    overlayContent = if (bottomBandShown) {
                                        with(density) { bottomOverlayContentPx.toDp() }
                                    } else {
                                        0.dp
                                    },
                                    navigationBarInset = navigationBarInset,
                                    sceneReserved = reservesScene,
                                ),
                                LocalDemoChromeBottomWidth provides if (
                                    side || bottomOverlay != null || peekHeader != null || dockWidthPx == 0
                                ) {
                                    Dp.Unspecified
                                } else {
                                    with(density) {
                                        maxOf(
                                            dockWidthPx,
                                            if (bottomBandShown) bandFooterWidthPx else 0,
                                        ).toDp()
                                    }
                                },
                                LocalDemoBottomChromeCover provides bottomChromeCover,
                                LocalDemoDockBand provides dockBandClearance,
                                LocalDemoSheetCover provides settingsSheetCover,
                                LocalDemoSceneBottomCard provides reportSceneBottomCard,
                                io.github.sceneview.ar.LocalAROverlayVisibility provides reportSdkOverlay,
                            ) {
                                ProvideDemoSceneCover(
                                    sheetState = settingsSheetState,
                                    sceneHeightPx = sceneHeight(rootHeightPx),
                                    chromeTop = restChromeTop,
                                    chromeBottom = restChromeBottom,
                                    chromeEnd = sideWidth,
                                    slotTop = slotTop,
                                    slotBottom = slotBottom,
                                    focused = focused,
                                    focusProgress = focusProgress,
                                ) {
                                    if (pinnedMotionSensorCard && (arSessionFailed || !arOverlaysEnabled)) {
                                        // Capture the restart card even on an emulator that cannot
                                        // start AR. A working session keeps its live camera behind it.
                                        Box(Modifier.fillMaxSize().background(chrome.ground))
                                    } else if (arSessionFailed) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                // The viewport is still the stage when AR failed: the
                                                // glass chrome sits on it. `surface` painted it
                                                // white in light theme (#3990).
                                                .background(chrome.ground),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            io.github.sceneview.demo.common.DemoStatusCard(
                                                text = stringResource(R.string.demo_ar_session_failed),
                                                tone = io.github.sceneview.demo.common.DemoStatusTone.Blocked,
                                                modifier = Modifier.padding(SceneViewTokens.Space.lg),
                                            )
                                        }
                                    } else scene()
                                }
                            }
                        },
                    )

                    // A failed sky can coexist with a canyon still loading. Keep the loading
                    // indicator and its accessibility name until the scene finishes waiting.
                    val issue = contentIssue?.value?.takeUnless {
                        it == DemoContentIssue.Failed && sceneReady?.value == false
                    }
                    val cardPadding = PaddingValues(
                        top = slotTop, end = if (focused) 0.dp else sideWidth, bottom = slotBottom,
                    )
                    val cover = firstFrameRendered?.takeIf { !arSessionFailed && arOverlaysEnabled }
                    if (cover != null) {
                        FirstFrameCover(
                            firstFrameRendered = cover,
                            contentMessage = issue?.message(contentFailureLabel),
                            cardPadding = cardPadding,
                            loadingLabel = loadingLabel,
                            onRetry = onReset,
                        )
                    }

                    // While covered, the retry card owns the message, even before its timeout.
                    if (issue != null && !arSessionFailed && cover?.value != false) {
                        // Over the stage rather than instead of it: whatever did load stays visible.
                        // The box does the centring and takes no touches: the stage stays draggable.
                        // "Could not load" is only for a load the demo saw fail; one that is merely
                        // slow gets the neutral card, which leaves when the content lands.
                        val failed = issue == DemoContentIssue.Failed
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(cardPadding),
                            contentAlignment = Alignment.Center,
                        ) {
                            io.github.sceneview.demo.common.DemoStatusCard(
                                text = issue.message(contentFailureLabel),
                                tone = if (failed) {
                                    io.github.sceneview.demo.common.DemoStatusTone.Blocked
                                } else {
                                    io.github.sceneview.demo.common.DemoStatusTone.Progress
                                },
                                modifier = Modifier.padding(SceneViewTokens.Space.lg),
                            )
                        }
                    }

                    HomeStageChromeOverlay(
                        syncHomeTheme = syncHomeChromeTheme,
                        themedStage = themedStage,
                        sceneChrome = sceneChrome,
                        modifier = Modifier.matchParentSize(),
                    ) { overlayStage ->
                        if (syncHomeChromeTheme) {
                            RequestLightStatusBarIcons(active = !focused && overlayStage.lightStatusIcons)
                        }
                        // Protect only the actual status bar. Extending this ground into the
                        // scene darkens its overlay text; removing it leaves white icons on a
                        // bright camera. This stays independent of the controls' visibility, and
                        // fades with full screen rather than cutting in and out.
                        AnimatedVisibility(
                            visible = !focused,
                            enter = fadeIn(SceneViewTokens.Motion.fade()),
                            exit = fadeOut(SceneViewTokens.Motion.fade()),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .windowInsetsTopHeight(WindowInsets.statusBars)
                                    .background(overlayStage.scrim),
                            )
                        }

                        // Top band: the demo's own overlays below the identity row, then the
                        // chrome on top so scaffold controls always win the z-order.
                        if (topOverlay != null && !arSessionFailed && arOverlaysEnabled && !motionSensorSilent) {
                            Box(
                                Modifier.matchParentSize()
                                    .padding(end = sideWidth)
                                    .cleanHomeFrameOverlay(cleanHomeFrame)
                                    .hiddenInFullScreen { focusAlpha },
                            ) {
                                DemoTopOverlay(
                                    reservedTop = identityRow,
                                    reservedBottom = if (side) navigationBarInset else dockBandClearance + navigationBarInset,
                                    shown = overlaysShown,
                                    onBandHeightChanged = { topOverlayBandPx = it },
                                    content = topOverlay,
                                )
                            }
                        }

                        // Bottom band: status pill + demo overlays stacked above the dock.
                        // The record pill and the consolidated card's mode pill close the stack,
                        // in that order, so the mode pill always sits just above the dock.
                        val modePill: @Composable () -> Unit = {
                            if (modeSwitch != null) {
                                if (side) {
                                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                                        DemoModePill(modeSwitch, themedStage = themedStage)
                                    }
                                } else {
                                    DemoModePill(modeSwitch, themedStage = themedStage)
                                }
                            }
                        }
                        val hasOverlay = pinnedMotionSensorCard ||
                            (!arSessionFailed && arOverlaysEnabled && bottomStackShown) ||
                            (modeSwitch != null && arSessionFailed)
                        val overlay: (@Composable BoxScope.() -> Unit)? = if (!hasOverlay) null else {
                            {
                                if (pinnedMotionSensorCard || (!arSessionFailed && arOverlaysEnabled && bottomStackShown)) {
                                    DemoBottomOverlay(
                                        reservedBottom = if (side) 0.dp else dockClearance,
                                        dockGap = if (side) 0.dp else dockClearance - dockBandClearance,
                                        // Same rule as the dock (#3827): a floating pill seen through a glass
                                        // sheet reads as a live button inside it (#3985).
                                        faded = hideBottomChrome,
                                        shown = overlaysShown,
                                        onBandHeightChanged = { bottomOverlayBandPx = it },
                                        status = if (motionSensorSilent) null else peekHeader,
                                        content = if (motionSensorSilent) {
                                            {
                                                PlacementActionCard(
                                                    PlacementCard.MOTION_SENSOR_SILENT,
                                                    null, {}, {}, null,
                                                )
                                            }
                                        } else bottomOverlay,
                                        footer = if (modeSwitch != null || recordPillShown) {
                                            {
                                                if (recorder != null && recordPillShown) {
                                                    RecordPill(recorder, onClick = toggleRecording)
                                                }
                                                modePill()
                                            }
                                        } else {
                                            null
                                        },
                                        onFooterWidthChanged = { bandFooterWidthPx = it },
                                        onContentHeightChanged = { bottomOverlayContentPx = it },
                                    )
                                } else if (modeSwitch != null && arSessionFailed) {
                                    // An AR mode whose session failed still offers the way to the other mode.
                                    DemoBottomOverlay(
                                        reservedBottom = if (side) 0.dp else dockClearance,
                                        dockGap = if (side) 0.dp else dockClearance - dockBandClearance,
                                        faded = hideBottomChrome,
                                        shown = true,
                                        onBandHeightChanged = { bottomOverlayBandPx = it },
                                        status = null,
                                        content = null,
                                        footer = { modePill() },
                                        onFooterWidthChanged = { bandFooterWidthPx = it },
                                        onContentHeightChanged = { bottomOverlayContentPx = it },
                                    )
                                }
                            }
                        }

                        DemoChrome(
                            sideWidth = sideWidth,
                            identityRowHeight = identityRow,
                            overlay = overlay,
                            overlayModifier = Modifier.cleanHomeFrameOverlay(cleanHomeFrame)
                                .hiddenInFullScreen { if (side && hideBottomChrome) 0f else focusAlpha },
                            modifier = Modifier.cleanHomeFrameOverlay(cleanHomeFrame),
                            visible = chromeVisible,
                            dockVisible = !hideBottomChrome,
                            title = title,
                            assetSource = assetSource,
                            onBack = onBack,
                            onSamples = onSamples,
                            homeLiveFps = homeLiveFps,
                            haptic = haptic,
                            dock = dock,
                            dockAccent = dockAccent,
                            landscapeHomeCornerDock = landscapeHomeCornerDock,
                            menu = if (actionsMenu || onSamples != null) {
                                {
                                    DemoActionsMenu(
                                        haptic = haptic,
                                        onReset = onResetConfirmed,
                                        onRecord = recorder?.let { { toggleRecording() } },
                                        recording = recorder?.isRecording == true,
                                        onPhoto = recorder?.takeUnless { it.isRecording }?.let { { takePhoto() } },
                                        onSettings = if (onSamples != null) ({ settingsExpanded = true }) else null,
                                        onGetCode = onGetCode,
                                    )
                                }
                            } else {
                                null
                            },
                            controlsItem = if (actionsMenu || onSamples != null) null else DockItem(
                                icon = Icons.Outlined.Tune,
                                // The content description stays "Demo settings" verbatim —
                                // `DemoInteractionTest` and the band tests key on it. Only the
                                // visible caption is shortened, so the dock stays one word wide.
                                label = stringResource(R.string.demo_settings_fab_cd),
                                onClick = {
                                    haptic.selection()
                                    settingsExpanded = true
                                },
                                caption = stringResource(R.string.demo_settings_title),
                            ),
                            onCode = onGetCode.takeIf { onSamples == null || homeCodePill },
                            onFullScreen = { setFocused(true) },
                            onIdentityRowHeight = { identityRowPx = maxOf(identityRowPx, it) },
                            onDockBandHeight = { dockBandPx = maxOf(dockBandPx, it) },
                            onDockWidth = { dockWidthPx = it },
                        )

                        DemoFullScreenExit(visible = focused, onExit = { setFocused(false) })
                    }
                }
            }
            if (side && settingsExpanded) {
                DemoSideSheet(
                    width = sideWidth,
                    color = sheetColor,
                    topInset = (identityRow - SceneViewTokens.Space.md).coerceAtLeast(0.dp),
                ) { settings(Modifier) }
            }
            if (codeSheetOpen && demoEntry != null) {
                DemoCodeSheet(demoEntry, onDismiss = { codeSheetOpen = false })
            }
            // Above the sheet, not in the scaffold's content (#4019): the content is drawn
            // under the sheet, so a snackbar raised from it — "Demo reset" always is, its
            // row lives in the sheet — showed through the glass as a ghost nobody could read.
            // Removing the host pauses Material's timeout. Drop a message after ten seconds
            // behind any SDK or corner card: permission/availability cards can stay forever,
            // and an old reset or capture action is no longer useful when they finally leave.
            // Only a message that arrives under a card waits: one already on screen keeps its
            // host and its own timer (#5135), so flapping coaching cannot blink it.
            val pendingSnackbar = snackbarHostState.currentSnackbarData
            var snackbarOnScreen by remember {
                mutableStateOf<SnackbarData?>(null, referentialEqualityPolicy())
            }
            val snackbarDeferred = demoSnackbarDeferred(
                cardUp = sdkOverlayCount > 0 || sceneBottomCards.values.any { it.deferSnackbar },
                current = pendingSnackbar,
                onScreen = snackbarOnScreen,
            )
            if (!snackbarDeferred) SideEffect { snackbarOnScreen = pendingSnackbar }
            LaunchedEffect(snackbarDeferred, pendingSnackbar) {
                if (snackbarDeferred && pendingSnackbar != null) {
                    delay(SNACKBAR_DEFERRAL_TIMEOUT_MS)
                    pendingSnackbar.dismiss()
                }
            }
            if (!snackbarDeferred) DemoSnackbarHost(
                hostState = snackbarHostState,
                sheetState = settingsSheetState,
                sheetRestingTopPx = rootHeightPx - when (settingsSheetState.currentValue) {
                    SheetValue.Hidden -> 0f
                    SheetValue.PartiallyExpanded -> settingsPeekPx
                    SheetValue.Expanded -> settingsContentPx.toFloat()
                },
                sideWidth = if (focused) 0.dp else sideWidth,
                dockBand = if (side) 0.dp else maxOf(
                    SceneViewTokens.Layout.dockHeight + SceneViewTokens.Space.md,
                    with(rootDensity) { dockBandPx.toDp() },
                ),
                // The very test the scene's inset makes ([demoChromeBottomInset]): a band that
                // has left, or that draws nothing, must not lift the snackbar over nothing.
                bottomStackBandPx = if (!side && bottomBandShown && bottomOverlayContentPx > 0) {
                    bottomOverlayBandPx
                } else {
                    0
                },
                sceneBottomCardTopPx = sceneBottomCards.values.minOfOrNull { it.topPx },
                // The chrome a tap on the scene hides takes the band with it (the replay's
                // timeline): hidden, it is no more there to rest above than under a full sheet.
                bottomStackHidden = dockHiddenBySheet || !overlaysShown,
                sheetRequested = settingsExpanded,
            )
        }
    }
}

/**
 * The scaffold's snackbar: over the whole window and above the settings sheet in z-order,
 * so nothing a demo or the sheet draws can cover it (#4019). The caller defers this host for
 * a message that arrives while SDK or corner scene cards are present, so its full width cannot
 * cross their column; a message already on screen keeps it ([demoSnackbarDeferred]).
 *
 * At rest it floats `space-md` above whatever is highest at the bottom of the scene: the
 * card a demo anchors over its scene ([reportsDemoSceneBottomCard]), the demo's bottom stack
 * when it has one (#4483), the dock band otherwise — the measured band, not the 104 dp
 * reserve, which would add the reserve's breathing room to the gutter (#3325). That gutter
 * is kept by the snackbar's layout box; Material draws the container 12 dp inside it, so the
 * eye reads 28 dp from edge to edge — over a stack exactly as over the dock. While the settings sheet is up it rides `space-md` above the sheet's top edge
 * instead, over the scene the message is about. A sheet dragged all the way up leaves no
 * scene to float over: the snackbar then stops under the identity row and lies on the
 * sheet's header.
 *
 * The stack fades out under an open sheet, and only then may the snackbar come down over the
 * place it has left — which matters for a sheet whose peek ends lower than the stack. The
 * resting line is let down once the sheet has **settled** open, not while it travels: a sheet
 * on its way up meets a snackbar still above the stack and pushes it, and a sheet on its way
 * out ([sheetRequested] already false, or a drag aimed at hidden) finds the line back above
 * the stack at once, so the snackbar rides the sheet down and stops there. Either way it is
 * one travel, never a dip across the chips and back.
 *
 * The sheet's offset and the animated stack visibility are read while placing, so sheet
 * travel re-places the snackbar. Leaving a detent changes the derived settled flag in
 * composition; the measured band and card edges also arrive through composition, one frame
 * after their layout measurements.
 */
@Composable
private fun BoxScope.DemoSnackbarHost(
    hostState: SnackbarHostState,
    sheetState: SheetState,
    sheetRestingTopPx: Float,
    sideWidth: Dp,
    dockBand: Dp,
    bottomStackBandPx: Int,
    sceneBottomCardTopPx: Int?,
    bottomStackHidden: Boolean,
    sheetRequested: Boolean,
) {
    val density = LocalDensity.current
    val topInsetPx = WindowInsets.safeDrawing.getTop(density)
    val bottomInsetPx = WindowInsets.safeDrawing.getBottom(density)
    // `targetValue == currentValue` stays true during the first pixels of a hand drag.
    // Compare the real offset to the measured detent too, and only recompose when that
    // answer changes, rather than on every pixel of sheet travel.
    val sheetAtRest by remember(sheetState, sheetRestingTopPx) {
        derivedStateOf {
            try {
                abs(sheetState.requireOffset() - sheetRestingTopPx) < 0.5f
            } catch (_: IllegalStateException) {
                false
            }
        }
    }
    val stackGone = demoBottomStackGone(
        hidden = bottomStackHidden,
        sheetRequested = sheetRequested,
        sheetShown = sheetState.currentValue != SheetValue.Hidden,
        sheetSettled = sheetState.targetValue == sheetState.currentValue &&
            !sheetState.isAnimationRunning && sheetAtRest,
    )
    // Down at the pace of the stack's own fade; back up at once, ahead of a closing sheet.
    val bottomStackVisibility = animateFloatAsState(
        targetValue = if (stackGone) 0f else 1f,
        animationSpec = if (stackGone) SceneViewTokens.Motion.fade() else snap(),
        label = "snackbar-above-bottom-stack",
    )
    SnackbarHost(
        hostState = hostState,
        // Material's own snackbar, tagged. The tag is on its layout box, which is what is
        // placed below; the container is drawn 12 dp inside it.
        snackbar = { Snackbar(it, Modifier.testTag(DemoScaffoldTestTags.SNACKBAR)) },
        modifier = Modifier
            .matchParentSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(end = sideWidth)
            .padding(horizontal = SceneViewTokens.Space.md)
            .layout { measurable, constraints ->
                val snackbar = measurable.measure(constraints.copy(minHeight = 0))
                val windowHeight = constraints.maxHeight
                layout(constraints.maxWidth, windowHeight) {
                    // The sheet's top edge in the window; no value until it has been laid out.
                    val sheetTop = try {
                        sheetState.requireOffset()
                    } catch (_: IllegalStateException) {
                        Float.NaN
                    }
                    snackbar.place(
                        x = (constraints.maxWidth - snackbar.width) / 2,
                        y = demoSnackbarTop(
                            windowHeight = windowHeight,
                            snackbarHeight = snackbar.height,
                            dockBandTop = windowHeight - bottomInsetPx - dockBand.roundToPx(),
                            bottomStackTop = demoBottomStackTop(windowHeight, bottomStackBandPx),
                            bottomStackVisibility = bottomStackVisibility.value,
                            sceneCardTop = sceneBottomCardTopPx ?: windowHeight,
                            sheetTop = sheetTop,
                            identityRowBottom = topInsetPx + IDENTITY_ROW_MIN_HEIGHT.roundToPx(),
                            gap = SceneViewTokens.Space.md.roundToPx(),
                        ),
                    )
                }
            },
    )
}

/**
 * Whether the demo's bottom stack is out of the snackbar's way: the caller hides it
 * ([hidden]), or the settings sheet has **settled** open over it.
 *
 * A sheet that is only on its way does not count. On its way up ([sheetRequested], not yet
 * [sheetSettled]) it must meet a snackbar still above the stack and push it; on its way out —
 * [sheetRequested] already false, or a drag aimed at hidden, which un-settles it — the stack
 * is coming back and the snackbar has to be above it before the sheet lets go.
 */
internal fun demoBottomStackGone(
    hidden: Boolean,
    sheetRequested: Boolean,
    sheetShown: Boolean,
    sheetSettled: Boolean,
): Boolean = hidden || (sheetRequested && sheetShown && sheetSettled)

/**
 * Whether the scaffold holds its snackbar host back, given whether an SDK or corner scene
 * card is up ([cardUp]), the message the host state holds ([current]) and the one last shown
 * with the host present ([onScreen]), compared by identity.
 *
 * A card defers a message that arrives while it is up. It never takes the host from a message
 * already on screen: removing the host cut that message with no exit animation and showed it
 * again with a full timer once the card left, so coaching that flaps made it blink and TalkBack
 * repeat it (#5135). It finishes its own timer beside the card instead. No debounce of the card
 * leaving is added on top: the SDK keeps a coaching card reported through its exit fade and
 * lets it re-enter only on a steady signal, and a message a card has released is on screen
 * from then on, so the next flap cannot cut it either.
 */
internal fun demoSnackbarDeferred(cardUp: Boolean, current: SnackbarData?, onScreen: SnackbarData?): Boolean =
    cardUp && (current == null || current !== onScreen)

private const val SNACKBAR_DEFERRAL_TIMEOUT_MS = 10_000L

/**
 * Top edge, in window pixels, of what a demo stacks above the dock — or [windowHeight] when it
 * stacks nothing.
 *
 * [band] is the measured `bottomOverlay` band, which runs down to the window's bottom edge
 * (its content, the dock reserve under it and the system bar), or zero when the scaffold has
 * no band up or the band draws nothing.
 */
internal fun demoBottomStackTop(windowHeight: Int, band: Int): Int =
    if (band > 0) windowHeight - band else windowHeight

/**
 * Where [DemoSnackbarHost] puts the snackbar's top edge, in window pixels.
 *
 * At rest, [gap] above the highest of the dock band, the demo's bottom stack
 * ([bottomStackTop], from [demoBottomStackTop]) and the card the demo anchors over its scene
 * above that stack ([sceneCardTop], [windowHeight] when it shows none).
 * [bottomStackVisibility] is how much of the stack the snackbar still has to clear, 1 at rest
 * and 0 once it has faded out under a sheet that has settled open: the resting line slides
 * with it, down to the dock. The scene's card does not fade with the chrome, so it holds the
 * snackbar up whatever the stack does. [gap] above the settings sheet while that reaches
 * higher than the resting line.
 *
 * Never above [identityRowBottom], where it would cover the back button: a sheet dragged that
 * far up gets the snackbar on its header, and a stack or a card that leaves no room under the
 * identity row gets it across its topmost element. [sheetTop] is `NaN` before the sheet has
 * been laid out and [windowHeight] or more while it is hidden.
 */
@Suppress("LongParameterList") // Nine edges of one layout; a holder would only rename them.
internal fun demoSnackbarTop(
    windowHeight: Int,
    snackbarHeight: Int,
    dockBandTop: Int,
    bottomStackTop: Int,
    bottomStackVisibility: Float,
    sceneCardTop: Int,
    sheetTop: Float,
    identityRowBottom: Int,
    gap: Int,
): Int {
    val aboveDock = dockBandTop - gap - snackbarHeight
    // A stack that ends under the dock band's top edge lifts nothing.
    val aboveStack = minOf(aboveDock, bottomStackTop - gap - snackbarHeight)
    val lift = ((aboveDock - aboveStack) * bottomStackVisibility.coerceIn(0f, 1f)).roundToInt()
    val aboveCard = sceneCardTop - gap - snackbarHeight
    val resting = maxOf(minOf(aboveDock - lift, aboveCard), identityRowBottom)
    val sheetEdge = if (sheetTop.isNaN()) windowHeight else sheetTop.roundToInt()
    val aboveSheet = sheetEdge - gap - snackbarHeight
    return minOf(resting, maxOf(aboveSheet, identityRowBottom))
}

/**
 * Observes a tap on the scene without consuming anything, so the 3D view under
 * it keeps every gesture. Runs in [PointerEventPass.Initial]; a tap is a single
 * pointer going down and up within the touch slop and before the long-press
 * timeout. A second pointer, a drag, or a long press is not a tap.
 */
private fun Modifier.sceneTapToggle(enabled: Boolean, onTap: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        val longPress = viewConfiguration.longPressTimeoutMillis
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var isTap = true
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.size > 1) isTap = false
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > slop) isTap = false
                if (change.uptimeMillis - down.uptimeMillis > longPress) isTap = false
                if (!change.pressed) {
                    if (isTap) onTap()
                    break
                }
            }
        }
    }

/**
 * The whole glass layer — identity row on top, dock at the bottom — under one
 * fade so a scene tap hides and shows it as a unit. The two bands report their
 * measured heights so the overlay slots can clear them.
 */
@Composable
private fun BoxScope.DemoChrome(
    sideWidth: Dp,
    identityRowHeight: Dp,
    overlay: (@Composable BoxScope.() -> Unit)?,
    overlayModifier: Modifier,
    visible: Boolean,
    dockVisible: Boolean,
    title: String,
    assetSource: AssetSourceState?,
    onBack: () -> Unit,
    onSamples: (() -> Unit)?,
    homeLiveFps: androidx.compose.runtime.State<Int>? = null,
    haptic: SceneViewHaptic,
    dock: List<DockItem>,
    dockAccent: DockItem?,
    landscapeHomeCornerDock: Boolean,
    controlsItem: DockItem?,
    onCode: (() -> Unit)? = null,
    onFullScreen: () -> Unit,
    onIdentityRowHeight: (Int) -> Unit,
    menu: (@Composable () -> Unit)? = null,
    onDockBandHeight: (Int) -> Unit,
    onDockWidth: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val side = sideWidth > 0.dp
    val items = dock.take(DOCK_MAX_ITEMS) + listOfNotNull(controlsItem)
    val hasDock = items.isNotEmpty() || dockAccent != null
    val toolbar: @Composable BoxScope.() -> Unit = {
        DemoDock(items, dockAccent, controlsItem, onDockBandHeight, onDockWidth, side, landscapeHomeCornerDock)
    }
    if (side) {
        // Keep the dock reachable at the bottom while tall overlays scroll from their top below
        // the top-right identity actions so titles and tabs stay visible on open.
        Column(
            modifier = overlayModifier.align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .width(sideWidth)
                .padding(horizontal = SceneViewTokens.Space.sm)
                .padding(
                    top = (identityRowHeight - SceneViewTokens.Space.sm).coerceAtLeast(0.dp),
                    bottom = if (hasDock) 0.dp else SceneViewTokens.Space.md,
                )
                .semantics {
                    isTraversalGroup = true
                    traversalIndex = 1f
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                if (side) SceneViewTokens.Space.sm else SceneViewTokens.Space.md,
                Alignment.Bottom,
            ),
        ) {
            if (overlay != null) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.BottomCenter,
                    content = overlay,
                )
            }
            if (hasDock) {
                AnimatedVisibility(
                    visible = visible && dockVisible,
                    enter = fadeIn(SceneViewTokens.Motion.fade()),
                    exit = fadeOut(SceneViewTokens.Motion.fade()),
                ) { Box(content = toolbar) }
            }
        }
    } else if (overlay != null) {
        Box(overlayModifier.matchParentSize(), content = overlay)
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(SceneViewTokens.Motion.fade()),
        exit = fadeOut(SceneViewTokens.Motion.fade()),
        modifier = modifier.matchParentSize(),
    ) {
        val identity = if (side) Modifier.semantics {
            isTraversalGroup = true
            traversalIndex = -1f
        } else Modifier
        Box(Modifier.fillMaxSize().then(identity)) {
            DemoIdentityRow(
                title = title,
                assetSource = assetSource,
                onBack = onBack,
                onSamples = onSamples,
                homeLiveFps = homeLiveFps,
                haptic = haptic,
                onCode = onCode,
                onFullScreen = onFullScreen,
                onHeightChanged = onIdentityRowHeight,
                menu = menu,
            )
            if (!side && hasDock) {
                // Faded out under an open sheet (#3827): a glass sheet shows what is
                // behind it, and a dock seen through it reads as live buttons.
                AnimatedVisibility(
                    visible = dockVisible,
                    enter = fadeIn(SceneViewTokens.Motion.fade()),
                    exit = fadeOut(SceneViewTokens.Motion.fade()),
                    modifier = Modifier.matchParentSize(),
                ) {
                    Box(Modifier.fillMaxSize(), content = toolbar)
                }
            }
        }
    }
}

/** Floating root-navigation capsule provided by `RootScreen` on landscape Home. */
internal val LocalHomeFloatingTabs = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Maximum number of demo-supplied dock items before the Controls item and the accent. */
private const val DOCK_MAX_ITEMS = 4
private const val SETTINGS_SHEET_MAX_FRACTION = 0.56f
private val SETTINGS_SHEET_MIN_CAP = 340.dp

// The demo's recordings stop by themselves after a minute: a shareable clip, not a capture of a
// whole session left running.
private const val DEMO_RECORD_LIMIT_MILLIS = 60_000L

@Composable
private fun BoxScope.DemoIdentityRow(
    title: String,
    assetSource: AssetSourceState?,
    onBack: () -> Unit,
    onSamples: (() -> Unit)?,
    homeLiveFps: androidx.compose.runtime.State<Int>? = null,
    haptic: SceneViewHaptic,
    onCode: (() -> Unit)? = null,
    onFullScreen: () -> Unit,
    onHeightChanged: (Int) -> Unit,
    menu: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                )
            )
            // After the inset, before the gutter: the overlay slot applies the same
            // inset itself and must not count it twice, but the gutter is real pixels
            // it must stay clear of.
            .onSizeChanged { onHeightChanged(it.height) }
            .padding(SceneViewTokens.Space.md)
            .testTag(DemoScaffoldTestTags.IDENTITY_ROW),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        if (onSamples != null) {
            val floatingTabs = LocalHomeFloatingTabs.current
            if (floatingTabs == null) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeLiveBadge(liveFps = homeLiveFps)
                }
                if (onCode != null) {
                    GlassActionPill(
                        icon = Icons.Outlined.Code,
                        label = stringResource(R.string.home_code_pill),
                        onClick = onCode,
                        contentDescription = stringResource(R.string.demo_get_code),
                        modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_BUTTON),
                    )
                }
                menu?.invoke()
            } else {
                HomeIdentityWithTabs(
                    badge = { HomeLiveBadge(liveFps = homeLiveFps) },
                    tabs = floatingTabs,
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                        ) {
                            if (onCode != null) {
                                GlassActionPill(
                                    icon = Icons.Outlined.Code,
                                    label = stringResource(R.string.home_code_pill),
                                    onClick = onCode,
                                    contentDescription = stringResource(R.string.demo_get_code),
                                    modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_BUTTON),
                                )
                            }
                            menu?.invoke()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return@Row
        } else {
            GlassIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back_button),
                onClick = onBack,
            )
            // The title is the screen's name: when it needs the room of the code button (a 320 dp
            // window, 200 % text), the button goes and "Get the code" stays in the settings or the menu.
            var titleCut by remember(title, LocalDensity.current.fontScale, LocalWindowInfo.current.containerSize) {
                mutableStateOf(false)
            }
            // Title and QA pill share what the back and full-screen buttons leave, so the
            // full-screen button keeps the trailing corner on every demo (#4558).
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                // The identity pill: full title in the tree, one line on screen.
                val sourceLabel = assetSource?.let {
                    stringResource(
                        when (it) {
                            AssetSourceState.Streamed -> R.string.demo_source_streamed
                            AssetSourceState.Streaming -> R.string.demo_source_streaming
                            AssetSourceState.Bundled -> R.string.demo_source_bundled
                        }
                    )
                }
                val assetSourceDescription = stringResource(R.string.ui_asset_source_1_s, sourceLabel.orEmpty())
                GlassPill(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(
                            if (sourceLabel != null) {
                                Modifier
                                    .testTag(DemoScaffoldTestTags.ASSET_SOURCE_CHIP)
                                    .semantics { contentDescription = assetSourceDescription }
                            } else Modifier
                        ),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalStageChrome.current.onGlass,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (it.hasVisualOverflow || it.isLineEllipsized(0)) titleCut = true },
                        // Measured first, so the title — the screen's name — takes the room it needs
                        // and the source label gets what is left. The other way round, a 14-letter
                        // label at 200 % text left "AR …" for a title on a 320 dp window (#4503).
                        modifier = if (sourceLabel != null) Modifier else Modifier.weight(1f, fill = false),
                    )
                    if (sourceLabel != null) {
                        // A label that does not fit whole is not drawn at all: half a word next to
                        // the title says less than nothing. It stays in the pill's content description.
                        var sourceLabelCut by remember { mutableStateOf(false) }
                        Text(
                            text = sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalStageChrome.current.onGlassMuted,
                            maxLines = 1,
                            softWrap = false,
                            onTextLayout = { sourceLabelCut = it.hasVisualOverflow },
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    if (sourceLabelCut) {
                                        layout(0, 0) {}
                                    } else {
                                        layout(placeable.width, placeable.height) {
                                            placeable.place(0, 0)
                                        }
                                    }
                                }
                                // The gap to the title belongs to the label: it goes when the label does.
                                .padding(start = SceneViewTokens.Space.sm),
                        )
                    }
                }
                if (DemoSettings.qaMode) {
                    // Tappable QA pill: tap to disable — a single-tap escape hatch for a
                    // user who toggled QA mode from the settings sheet by accident (#951).
                    // Text is exactly `" QA ×"`: the rendering suite keys on it.
                    GlassPill(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptic.medium()
                                DemoSettings.qaMode = false
                            }
                            .testTag(DemoScaffoldTestTags.QA_PILL),
                    ) {
                        Text(
                            text = stringResource(R.string.ui_qa),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalStageChrome.current.onGlass,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (onCode != null && !titleCut) {
                GlassIconButton(
                    icon = Icons.Outlined.Code,
                    contentDescription = stringResource(R.string.demo_get_code),
                    onClick = onCode,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_BUTTON),
                )
            }
            GlassIconButton(
                icon = Icons.Outlined.Fullscreen,
                contentDescription = stringResource(R.string.demo_full_screen_cd),
                onClick = onFullScreen,
                modifier = Modifier.testTag(DemoScaffoldTestTags.FULL_SCREEN),
            )
        }
        // The ⋮ menu ends the row, where Android puts a screen's overflow (#4807).
        menu?.invoke()
    }
}

@Composable
private fun HomeIdentityWithTabs(
    badge: @Composable () -> Unit,
    tabs: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gapPx = with(LocalDensity.current) { SceneViewTokens.Space.sm.roundToPx() }
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.layoutId("badge")) { badge() }
            Box(Modifier.layoutId("tabs")) { tabs() }
            Box(Modifier.layoutId("trailing")) { trailing() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val trailingPlaceable = measurables.first { it.layoutId == "trailing" }.measure(loose)
        val maxTabsWidth = (constraints.maxWidth - trailingPlaceable.width - gapPx).coerceAtLeast(0)
        val tabsPlaceable = measurables.first { it.layoutId == "tabs" }
            .measure(loose.copy(maxWidth = maxTabsWidth))

        val idealTabsLeft = ((constraints.maxWidth - tabsPlaceable.width) / 2).coerceAtLeast(0)
        val maxTabsRight = constraints.maxWidth - trailingPlaceable.width -
            if (trailingPlaceable.width > 0) gapPx else 0
        val tabsLeft = minOf(idealTabsLeft, maxTabsRight - tabsPlaceable.width).coerceAtLeast(0)

        val availableBadgeWidth = (tabsLeft - gapPx).coerceAtLeast(0)
        val badgePlaceable = measurables.first { it.layoutId == "badge" }
            .measure(loose.copy(maxWidth = availableBadgeWidth))

        val height = maxOf(badgePlaceable.height, tabsPlaceable.height, trailingPlaceable.height)
        layout(constraints.maxWidth, height) {
            if (badgePlaceable.width > 0) {
                badgePlaceable.placeRelative(0, (height - badgePlaceable.height) / 2)
            }
            tabsPlaceable.placeRelative(tabsLeft, (height - tabsPlaceable.height) / 2)
            trailingPlaceable.placeRelative(
                constraints.maxWidth - trailingPlaceable.width,
                (height - trailingPlaceable.height) / 2,
            )
        }
    }
}

private const val MIN_LIVE_FPS_DISPLAY = 15

/**
 * Compact live-render telemetry badge for Home's top-start corner. Reads [liveFps] only inside
 * this leaf composable so periodic FPS updates never recompose the 3D scene or scaffold.
 */
@Composable
private fun HomeLiveBadge(
    liveFps: androidx.compose.runtime.State<Int>?,
    modifier: Modifier = Modifier,
) {
    val fps = if (DemoSettings.qaMode) 0 else (liveFps?.value ?: 0)
    // Large text on a narrow window: the badge says less, then leaves, rather than cut a word.
    var labelsCut by remember(LocalDensity.current.fontScale, LocalWindowInfo.current.containerSize) {
        mutableIntStateOf(0)
    }
    val cutBefore = labelsCut
    val label = when {
        cutBefore > 1 -> return
        cutBefore == 1 -> stringResource(R.string.home_live_badge_short)
        fps >= MIN_LIVE_FPS_DISPLAY -> stringResource(R.string.home_live_badge_fps, fps)
        else -> stringResource(R.string.home_live_badge_engine)
    }
    GlassPill(modifier = modifier.testTag("home-live-badge")) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(LocalStageChrome.current.liveAccent),
        )
        Spacer(Modifier.size(SceneViewTokens.Space.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = LocalStageChrome.current.onGlass,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow || it.isLineEllipsized(0)) labelsCut = cutBefore + 1 },
        )
    }
}

/** The current demo, with the code of the mode on screen. */
@Composable
private fun rememberShownDemo(): DemoEntry? {
    val sampleId = LocalSampleId.current
    val modeCode = LocalDemoModeCode.current
    return remember(sampleId, modeCode) { ALL_DEMOS.find { it.id == sampleId }?.showing(modeCode) }
}

/**
 * Shared by both app-action surfaces; the route supplies the canonical sample id. Null when the
 * demo's code sheet opens, since that sheet links the source itself.
 */
@Composable
private fun demoSourceAction(): (() -> Unit)? {
    val demo = rememberShownDemo()
    val uriHandler = LocalUriHandler.current
    if (DemoRecipes.forDemo(demo) != null) return null
    return demo?.sourceUrl?.let { { uriHandler.openUri(it) } }
}

/**
 * "Get the code": [showSheet] when the app carries the demo's recipe, else the recipe's page on the
 * site. Null when no recipe shows this demo, or the mode of it on screen ([DemoMode.recipe]).
 */
@Composable
private fun demoCodeAction(demo: DemoEntry?, showSheet: () -> Unit): (() -> Unit)? {
    val pageUrl = demo?.recipeUrl ?: return null
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    return {
        haptic.selection()
        if (DemoRecipes.forDemo(demo) != null) {
            logSampleInteraction(demo.id, "code")
            showSheet()
        } else {
            context.openAboutLink(pageUrl, demo.id)
        }
    }
}

/** "Get the code" for a screen that draws its own top bar instead of a [DemoScaffold]. */
@Composable
internal fun DemoRecipeButton() {
    val demo = rememberShownDemo()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val onGetCode = demoCodeAction(demo) { sheetOpen = true } ?: return
    IconButton(onClick = onGetCode, modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_BUTTON)) {
        Icon(Icons.Outlined.Code, stringResource(R.string.demo_get_code))
    }
    if (sheetOpen && demo != null) DemoCodeSheet(demo, onDismiss = { sheetOpen = false })
}

/**
 * The app-level actions as a standard overflow menu (#4807): a ⋮ glass button at the end of the
 * identity row, opening a Material menu — Take photo, Record video, Reset, Get the code,
 * View source, Send feedback, QA mode — in the order the settings sheet lists them. For a screen that owns the whole window (3D Scan's live
 * capture), where a Settings item in the dock took a dock's height for two rows.
 */
@Composable
private fun DemoActionsMenu(
    haptic: SceneViewHaptic,
    onReset: (() -> Unit)?,
    onRecord: (() -> Unit)?,
    recording: Boolean,
    onPhoto: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onGetCode: (() -> Unit)? = null,
) {
    val settingsLabel = stringResource(R.string.demo_settings_fab_cd)
    val onViewSource = demoSourceAction()
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(
            icon = Icons.Filled.MoreVert,
            contentDescription = stringResource(R.string.demo_more_options_cd),
            onClick = {
                haptic.selection()
                menuOpen = true
            },
            modifier = Modifier.testTag(DemoScaffoldTestTags.ACTIONS_MENU),
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (onSettings != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.demo_settings_title)) },
                    leadingIcon = { Icon(Icons.Outlined.Tune, null) },
                    onClick = { menuOpen = false; onSettings() },
                    modifier = Modifier.semantics {
                        contentDescription = settingsLabel
                    },
                )
            }
            if (onPhoto != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.demo_photo_action)) },
                    leadingIcon = { Icon(Icons.Filled.PhotoCamera, null) },
                    onClick = {
                        menuOpen = false
                        onPhoto()
                    },
                    modifier = Modifier.testTag(DemoScaffoldTestTags.PHOTO_ACTION),
                )
            }
            if (onRecord != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (recording) R.string.demo_record_stop_action else R.string.demo_record_action,
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, null)
                    },
                    onClick = {
                        menuOpen = false
                        onRecord()
                    },
                    modifier = Modifier.testTag(DemoScaffoldTestTags.RECORD_ACTION),
                )
            }
            if (onReset != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.demo_reset_action)) },
                    leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                    onClick = {
                        menuOpen = false
                        onReset()
                    },
                    modifier = Modifier.testTag(DemoScaffoldTestTags.RESET_ACTION),
                )
            }
            if (onGetCode != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.demo_get_code)) },
                    leadingIcon = { Icon(Icons.Outlined.Code, null) },
                    onClick = {
                        menuOpen = false
                        onGetCode()
                    },
                    modifier = Modifier.testTag(DemoScaffoldTestTags.GET_CODE_ACTION),
                )
            }
            if (onViewSource != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.demo_view_source)) },
                    leadingIcon = { Icon(Icons.Outlined.Code, null) },
                    onClick = {
                        menuOpen = false
                        haptic.selection()
                        onViewSource()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feedback_action_cd)) },
                leadingIcon = { Icon(Icons.Outlined.Feedback, null) },
                onClick = {
                    menuOpen = false
                    haptic.selection()
                    io.github.sceneview.demo.feedback.FeedbackOpenRequest.request()
                },
                modifier = Modifier.testTag(DemoScaffoldTestTags.FEEDBACK_ACTION),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.demo_menu_qa_mode)) },
                leadingIcon = { Icon(Icons.Outlined.Science, null) },
                // Decorative: the whole item is the toggle, one focus stop for TalkBack.
                trailingIcon = { Checkbox(checked = DemoSettings.qaMode, onCheckedChange = null) },
                onClick = {
                    menuOpen = false
                    haptic.medium()
                    DemoSettings.qaMode = !DemoSettings.qaMode
                },
                modifier = Modifier.testTag(DemoScaffoldTestTags.QA_MODE_ACTION),
            )
        }
    }
}

/**
 * Bottom dock: a glass [HorizontalFloatingToolbar] whose items are an icon over a
 * caption on a 48 dp-minimum touch target, and the optional accent as a filled
 * primary button carrying its own caption. The dock's shown height (toolbar +
 * gutter, after the navigation-bar inset) is reported so the bottom overlay slot
 * can stack above it — measured, never assumed, which is why growing the dock for
 * the captions (#3402) does not move a single call site.
 */
@Composable
private fun BoxScope.DemoDock(
    items: List<DockItem>,
    accent: DockItem?,
    controlsItem: DockItem?,
    onHeightChanged: (Int) -> Unit,
    onWidthChanged: (Int) -> Unit,
    side: Boolean,
    landscapeHomeCornerDock: Boolean,
) {
    Box(
        modifier = Modifier
            .align(if (landscapeHomeCornerDock) Alignment.BottomEnd else Alignment.BottomCenter)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .onSizeChanged {
                onHeightChanged(it.height)
                onWidthChanged(it.width)
            }
            // On Home the samples rail laps over the bottom of the scene.
            .padding(
                bottom = (if (side) SceneViewTokens.Space.sm else SceneViewTokens.Space.md) +
                    if (accent?.inlineLabel == true && homeLockupFits()) HomeRailLap else 0.dp,
            ),
    ) {
        if (accent?.inlineLabel == true) {
            HomeViewerDock(items, accent, landscape = landscapeHomeCornerDock)
            return@Box
        }
        // The dock had no edge at all: a 14 % white fill straight onto the camera frame,
        // which is 1.47:1 over a dark scene and vanishes entirely over a bright one. It is
        // the app's most-used control surface, so it gets the same `over-media-edge` as
        // every other floating element (WCAG 1.4.11, 3:1).
        val dockShape = RoundedCornerShape(SceneViewTokens.Radius.full)
        val chrome = LocalStageChrome.current
        val buttons: @Composable () -> Unit = {
            items.forEach { item ->
                DockIconButton(
                    item = item,
                    modifier = if (item === controlsItem) {
                        Modifier.testTag(DemoScaffoldTestTags.SETTINGS_FAB)
                    } else Modifier,
                )
            }
        }
        val accentButton: (@Composable () -> Unit)? = if (accent != null) {
            {
                // A 40 dp disc in a 48 dp touch target (#3835). The toolbar's own 8 dp
                // content padding is right for the labelled items, whose glyphs sit
                // 4 dp inside their 48 dp column — but a 48 dp *filled* disc has no
                // inset, so it ended 8 dp from the rounded end and read as touching
                // it, while the leading item had 12 dp of air. At `dockAccentSize`
                // the disc is 12 dp from the dock edge on every side, concentric
                // with the end cap, and both ends of the dock match.
                FilledIconButton(
                    onClick = accent.onClick,
                    enabled = accent.enabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(SceneViewTokens.Layout.dockAccentSize)
                        .testTag(DemoScaffoldTestTags.DOCK_ACCENT),
                    // Over-media palette, never `colorScheme` (#3726): the dock is
                    // theme-independent glass, and a light-theme `primary` disc changed
                    // tint on every theme flip while the dock around it stayed fixed.
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = chrome.accent,
                        contentColor = chrome.onAccent,
                    ),
                ) {
                    Icon(
                        imageVector = accent.icon,
                        contentDescription = accent.label,
                        modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize),
                    )
                }
            }
        } else null
        if (side) {
            // A second row keeps every label and 48 dp target intact at large text sizes.
            GlassChipBar(
                modifier = Modifier.testTag(DemoScaffoldTestTags.DOCK),
                contentPadding = PaddingValues(SceneViewTokens.Space.sm),
                spacing = DOCK_ITEM_GAP,
            ) {
                buttons()
                accentButton?.invoke()
            }
            return@Box
        }
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier
                .overMediaEdge(dockShape, chrome.edgeRing, chrome.edgeHalo)
                .background(LocalGlassGround.current, dockShape)
                // 64 dp is the baseline, not a clipping boundary. At large font scales the
                // icon + caption column needs more room; the measured dock band already moves
                // overlays and scene framing above whatever height results.
                .heightIn(min = SceneViewTokens.Layout.dockHeight)
                .testTag(DemoScaffoldTestTags.DOCK),
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = chrome.glass,
                toolbarContentColor = chrome.onGlass,
            ),
            shape = dockShape,
            trailingContent = if (accentButton != null) { { accentButton() } } else null,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(DOCK_ITEM_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                buttons()
            }
        }
    }
}

/**
 * One dock item: the icon over its [DockItem.caption], both in the same colour so a
 * selected toggle reads as one unit. The touch target stays at least
 * [SceneViewTokens.Layout.touchTarget] wide and tall; a caption wider than that grows
 * the item rather than being ellipsised — a truncated label is worse than the icon
 * alone, which is the defect this replaced (#3402).
 */
@Composable
internal fun DockIconButton(
    item: DockItem,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    horizontalPadding: Dp = SceneViewTokens.Space.xs,
) {
    val iconSize = if (compact) 18.dp else SceneViewTokens.Layout.dockIconSize
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !compact) SceneViewTokens.Motion.pressScale else 1f,
        animationSpec = SceneViewTokens.Motion.spring(),
        label = "dock-press",
    )
    // A selected toggle sits on a filled `dock-selected` pill — the **dark-scheme** primary
    // in both themes (#3421: never `colorScheme.primary`, the dock is media), with its own
    // dark foreground (#3727). Tinting only the glyphs could not pass: the caption lands on
    // the dock's 14 % white glass over its own `glass-ground`, which over the near-white
    // Contact Shadow studio composites to a mid grey, and pale #A4C1FF on it is 2.97:1 by
    // the token maths — no pale accent reaches 4.5:1 there, and darkening the ground until
    // one did would blacken the whole dock. On the pill the caption reads at 7.3:1 whatever
    // the scene is, and the pill itself still separates from the glass at > 3:1.
    val selectedFill = item.enabled && !item.dimmed && item.selected
    val chrome = LocalStageChrome.current
    val contentColor = when {
        !item.enabled || item.dimmed -> chrome.onGlass.copy(alpha = DOCK_DISABLED_ALPHA)
        selectedFill -> chrome.onAccent
        else -> chrome.onGlass
    }
    Column(
        modifier = modifier
            .widthIn(min = SceneViewTokens.Layout.touchTarget)
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .clip(RoundedCornerShape(if (compact) 14.dp else SceneViewTokens.Radius.md))
            .background(
                if (selectedFill) chrome.accent else Color.Transparent
            )
            .then(
                if (item.toggle) {
                    Modifier.toggleable(
                        value = item.selected,
                        interactionSource = interaction,
                        indication = ripple(),
                        enabled = item.enabled,
                        role = Role.Switch,
                        onValueChange = { item.onClick() },
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        enabled = item.enabled,
                        role = Role.Button,
                        onClick = item.onClick,
                    )
                },
            )
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .padding(horizontal = horizontalPadding)
            .semantics(mergeDescendants = true) {
                contentDescription = item.label
                // The pill says it to the eye. Only when it is lit: "not selected" on Reset would
                // be noise.
                if (selectedFill && !item.toggle) selected = true
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (item.loading) androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(iconSize),
            color = contentColor,
            strokeWidth = 2.dp,
        ) else Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
        Text(
            text = item.caption,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = if (compact) 0.dp else DOCK_CAPTION_GAP),
        )
    }
}

/** Content alpha of a disabled dock item (M3 `disabled` opacity). */
private const val DOCK_DISABLED_ALPHA = 0.38f

/** Gap between a dock icon and its caption. */
private val DOCK_CAPTION_GAP = 2.dp
internal val DOCK_ITEM_GAP = 6.dp

/**
 * Covers the 3D viewport until the SceneView presents its first Filament frame
 * (#1022): the stage colour, a progress indicator and the demo's own
 * [loadingLabel]. Cross-fades out over `motion-handover` (150 ms) once
 * [firstFrameRendered] flips. When it flips back — the demo opened another view that has not
 * drawn yet — the cover returns at once, with a timeout of its own.
 *
 * **The cover is not what makes a demo slow to open (#4160).** Traced on the
 * emulator, it lifts ~30 ms after Filament finishes executing frame 1 (second
 * accepted frame + one 16 ms drain poll) and has no minimum display time. Frame
 * 1 itself is the floor: its backend work — the first shader compile and link
 * for the scene's materials — is where the seconds go, and the cover only waits
 * for it honestly. What the cover did add was a 350 ms fade over a scene that
 * was already there; it now hands over in 150 ms.
 *
 * **This used to be the demo's preview image (#3402).** Full-bleed, cropped, and
 * lit nothing like the live scene — so opening the Model Viewer flashed a
 * white-field studio photo of a helmet, then cut to a dark stage showing a
 * differently framed model. Two pictures of the same demo, neither of them the
 * one the user asked for. An honest loading state says "loading" instead of
 * guessing at the frame that has not been rendered yet.
 *
 * After [FIRST_FRAME_SCRIM_TIMEOUT_MS] without a frame an explicit "Still
 * loading…" card replaces the indicator, with Retry wired to the demo's reset
 * when it has one. The cover stays behind it: what it hides is a black viewport.
 *
 * **[firstFrameRendered] means "pixels reached the surface" (#3444).** It is fed
 * by `SceneView(onFrame = …)`, which since #3444 fires only for a frame
 * `Renderer.beginFrame` actually accepted. Before that it fired on every tick,
 * including the ones Filament refused while it warmed a heavy material up — so
 * this cover lifted on frame 1 and the Materials demo showed a bare black
 * viewport for ~10 s with no spinner, no label and no stalled card. The cover is
 * the only thing standing between a slow first frame and a blank capture, so its
 * signal has to be the honest one.
 */
@Composable
internal fun BoxScope.FirstFrameCover(
    firstFrameRendered: androidx.compose.runtime.State<Boolean>,
    loadingLabel: String?,
    onRetry: (() -> Unit)?,
    contentMessage: String? = null,
    cardPadding: PaddingValues = PaddingValues(0.dp),
) {
    val rendered = firstFrameRendered.value
    var timedOut by remember { mutableStateOf(false) }
    // One timeout per wait, not one per screen (#4492). A scene that opens a second view — the
    // dollhouse's 3D view, another recorded room — waits for a frame again; the single timer of
    // the screen had long run out by then, so that wait had no cover at all: the stalled card
    // flashed at once and the new view's first frames were shown as they came.
    LaunchedEffect(rendered) {
        if (rendered) {
            timedOut = false
        } else {
            kotlinx.coroutines.delay(FIRST_FRAME_SCRIM_TIMEOUT_MS)
            timedOut = true
        }
    }
    // The cover's accessibility name. TalkBack announces it, and it is also the handle the
    // screenshot tests wait on: [FirstFrameState] waits for submitted frames, then for the GPU to
    // finish them (#3444), so "this node is gone and the stalled card is not up" is the app's own
    // statement that the viewport has real pixels.
    val loadingContentDescription = stringResource(R.string.demo_loading_scene_cd)
    val fade by animateFloatAsState(
        targetValue = if (rendered) 0f else 1f,
        // It hands over to the scene with a fade, and comes back at once: a cover that faded in
        // would show the frames it is there to hide.
        animationSpec = if (rendered) {
            tween(
                durationMillis = SceneViewTokens.Duration.handoverMillis,
                easing = FastOutSlowInEasing,
            )
        } else {
            snap()
        },
        label = "first-frame-cover",
    )
    // Opaque in the very composition that starts a wait — the one the unrendered view is composed
    // in — not a frame later, when the animation has taken its new target.
    val alpha = if (rendered) fade else 1f
    val showCard = !rendered && (timedOut || contentMessage != null)
    if (alpha > 0f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(alpha)
                // The viewport is media: the cover is the stage colour in both
                // themes so the white glass chrome stays readable over it. A themed
                // stage (#4080) covers with its own ground, which its chrome reads on.
                .background(LocalStageChrome.current.ground)
                // Swallow touches while the cover is opaque so a stray tap can't
                // reach the (not-yet-rendered) scene; lets them through once fading, and under
                // the stalled card: a touch can ask a parked scene for its frame.
                .then(
                    if (rendered || showCard) Modifier
                    else Modifier.pointerInput(Unit) { detectTapGestures { } }
                )
                .testTag(DemoScaffoldTestTags.FIRST_FRAME_SCRIM)
                // Not while the card says something else: a load that failed is not loading.
                .semantics { if (contentMessage == null) contentDescription = loadingContentDescription },
            contentAlignment = Alignment.Center,
        ) {
            if (!timedOut && contentMessage == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
                ) {
                    // M3 Expressive morphing-shape indicator at its spec size (48 dp), contrasting
                    // against LocalStageChrome.current.ground in both Light and Dark themes.
                    androidx.compose.material3.LoadingIndicator(
                        color = LocalStageChrome.current.onGlass,
                    )
                    if (loadingLabel != null) {
                        io.github.sceneview.demo.ui.NarrationText(
                            text = loadingLabel,
                            style = MaterialTheme.typography.labelLarge,
                            // The cover is the stage colour, so its text is the glass
                            // content colour, not an `onSurface` role.
                            color = LocalStageChrome.current.onGlassMuted,
                        )
                    }
                }
            }
        }
    }
    if (showCard) {
        Card(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(cardPadding)
                .padding(SceneViewTokens.Space.lg)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(DemoScaffoldTestTags.LOADING_STALLED),
            shape = RoundedCornerShape(SceneViewTokens.Radius.lg),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Column(
                modifier = Modifier.padding(SceneViewTokens.Space.lg),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                if (contentMessage == null) {
                    Text(
                        text = stringResource(R.string.demo_loading_stalled_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = contentMessage ?: stringResource(R.string.demo_loading_stalled_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.demo_loading_retry))
                    }
                }
            }
        }
    }
}

internal const val FIRST_FRAME_SCRIM_TIMEOUT_MS = 12_000L

/**
 * Stable test tags consumed by `DemoInteractionTest`, the band tests and any
 * future visual smoke tooling so the chrome can be driven deterministically
 * without relying on accessibility-tree heuristics.
 */
object DemoScaffoldTestTags {
    /** The identity row's full-screen button, and the one way back from full screen (#4558). */
    const val FULL_SCREEN = "demo-full-screen"
    const val FULL_SCREEN_EXIT = "demo-full-screen-exit"
    /** The dock's Controls item — historically the settings FAB; the name is the contract. */
    const val SETTINGS_FAB = "demo-settings-fab"
    const val SETTINGS_SHEET = "demo-settings-sheet"
    const val SETTINGS_RESET = "demo-settings-reset"
    /** The sheet's own close button — it has no scrim to tap (#3827). */
    const val SETTINGS_CLOSE = "demo-settings-close"
    /** Rows in the settings sheet's actions section — the overflow menu's heirs (#3328). */
    const val RESET_ACTION = "demo-reset-action"
    const val GET_CODE_ACTION = "demo-get-code-action"
    const val FEEDBACK_ACTION = "demo-feedback-action"

    /** The ⋮ button of a screen that keeps its app-level actions in a menu (#4807). */
    const val ACTIONS_MENU = "demo-actions-menu"
    const val QA_MODE_ACTION = "demo-qa-mode-action"
    /** The shared Record action: its sheet row and its bottom-band pill (samples step 0). */
    const val RECORD_ACTION = "demo-record-action"
    const val RECORD_PILL = "demo-record-pill"
    const val PHOTO_ACTION = "demo-photo-action"
    const val QA_PILL = "demo-qa-pill"
    /** The identity pill, tagged only when it carries an asset-source suffix. */
    const val ASSET_SOURCE_CHIP = "demo-asset-source-chip"
    const val IDENTITY_ROW = "demo-identity-row"
    const val DOCK = "demo-dock"
    const val DOCK_ACCENT = "demo-dock-accent"
    /** Glass pill carrying `peekHeader`, first child of the bottom band. */
    const val STATUS_PILL = "demo-status-pill"
    const val FIRST_FRAME_SCRIM = "demo-first-frame-scrim"
    const val LOADING_STALLED = "demo-loading-stalled"
    const val BOTTOM_OVERLAY = "demo-bottom-overlay"

    /** The snackbar's layout box: Material's container plus the 12 dp margin it carries. */
    const val SNACKBAR = "demo-snackbar"
    const val TOP_OVERLAY = "demo-top-overlay"
    /** In-app Compose recipe sheet entry and controls. */
    const val CODE_BUTTON = "demo-code-button"
    const val CODE_SHEET = "demo-code-sheet"
    const val CODE_CLOSE = "demo-code-close"
    const val CODE_DEPENDENCY = "demo-code-dependency"
    const val CODE_COPY_DEPENDENCY = "demo-code-copy-dependency"
    const val CODE_COPY = "demo-code-copy"
    const val CODE_IMPORTS = "demo-code-imports"
    const val CODE_SNIPPET = "demo-code-snippet"
    const val CODE_COPY_PROMPT = "demo-code-copy-prompt"
    const val CODE_OPEN_DOCS = "demo-code-open-docs"
    const val CODE_OPEN_SOURCE = "demo-code-open-source"
}

/**
 * Height of the band the dock reserves at the **bottom** of a demo's scene
 * area (#2779, now the dock band).
 *
 * 104 dp: a 64 dp toolbar, its 16 dp gutter, and 24 dp of breathing room so a
 * bottom overlay reads as stacked above the dock rather than resting on it.
 *
 * It is a floor, not the answer (#3229): [DemoScaffold] **measures** the real
 * dock band every composition and reserves `maxOf(this, measured)`. The
 * constant is what the first composition has to go on, before any measurement
 * has landed. Do **not** hard-code it in a demo — the `bottomOverlay` slot
 * already stacks above the band.
 */
val SETTINGS_FAB_RESERVED_SPACE = 104.dp

/**
 * Height of the identity row at the top of a demo, excluding the status-bar inset:
 * the 48 dp back button plus its `Space.md` gutter above and below — 80 dp.
 *
 * The top band's mirror of [SETTINGS_FAB_RESERVED_SPACE], and a floor for the same
 * reason (#3801): [DemoScaffold] measures the real row and reserves
 * `maxOf(this, measured)`, but the first frame is drawn before any measurement has
 * landed. At the default font scale this is exactly the measured row, so the top
 * overlay never moves when the measurement arrives.
 */
private val IDENTITY_ROW_MIN_HEIGHT =
    SceneViewTokens.Layout.touchTarget + SceneViewTokens.Space.md * 2

/**
 * Receiver of the [DemoScaffold] `bottomOverlay` slot.
 *
 * ## It is a [ColumnScope], and that is the point
 *
 * The slot lays its children out in a bottom-aligned [Column] that the scaffold
 * has already placed **above the dock band**, so a demo that needs a status
 * banner *and* an action bar *and* a legend writes all three and they
 * **stack**. They cannot be made to overlap, because siblings in a Column do not
 * share pixels — and they cannot land under the dock, because the Column's
 * bottom edge is the dock's measured top edge (#2779, #3229, #2957).
 */
@Stable
class DemoBottomOverlayScope internal constructor(
    private val columnScope: ColumnScope,
    /**
     * Width of the bottom-**end** band a demo overlay must keep clear: `0.dp`.
     *
     * This used to be the Settings FAB cluster. The scaffold now stacks the
     * whole `bottomOverlay` slot above the dock in both layouts, so
     * there is no corner left to clear and the documented idiom
     * (`padding(end = settingsFabReservedSpace)`) is a no-op. Kept so existing
     * call sites keep compiling and laying out identically.
     */
    val settingsFabReservedSpace: Dp,
    /**
     * The air the scaffold keeps between the slot's bottom edge and the dock: the reserve under
     * the slot is deliberately taller than the dock band, so a card reads as stacked above the
     * dock. A thin bar that belongs *with* the dock — a timeline, a scrubber — sinks by
     * `dockGap - Space.sm` (`Modifier.offset`) and rests one small gutter above it instead
     * (#4379). `0.dp` once a large font has grown the dock into the reserve.
     */
    val dockGap: Dp = 0.dp,
) : ColumnScope by columnScope

/**
 * Stacks the `bottomOverlay` slot above the dock, at full width or inside the side column.
 * In the column the dock follows in normal layout order, so its reserve and gap are zero.
 *
 * [onBandHeightChanged] reports the band's full height — content, the demo's
 * own gutter, the dock reserve, and the system-bar inset — which is what
 * `bottomOverlayReservesScene` insets the viewport by (#2957). `onSizeChanged`
 * sits *before* `windowInsetsPadding` in the chain on purpose: a size read
 * after it would exclude the inset and under-reserve by a navigation bar.
 *
 * [status] — the demo's short live status (`peekHeader`) — is the first child
 * of the Column, as a glass pill, so it stacks with the demo's own overlays.
 *
 * [faded] fades the band out while a glass sheet is open, as the dock does (#3985). Only
 * its alpha moves: the band stays composed and measured, so the viewport reserve it
 * reports does not jump while the sheet is up, and the demo's overlay state survives.
 */
@Composable
@Suppress("LongParameterList") // one private slot renderer, every argument named at its two call sites
private fun BoxScope.DemoBottomOverlay(
    reservedBottom: Dp,
    dockGap: Dp,
    faded: Boolean,
    shown: Boolean,
    onBandHeightChanged: (Int) -> Unit,
    status: String?,
    content: (@Composable DemoBottomOverlayScope.() -> Unit)?,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    onFooterWidthChanged: (Int) -> Unit = {},
    onContentHeightChanged: (Int) -> Unit = {},
) {
    val bandAlpha by animateFloatAsState(
        targetValue = if (faded) 0f else 1f,
        animationSpec = SceneViewTokens.Motion.fade(),
        label = "bottom-overlay-under-sheet",
    )
    // Hidden with the chrome (#4379), the band leaves the composition: nothing invisible takes a
    // tap. The scaffold keeps the last height it measured, so the scene does not reflow.
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(SceneViewTokens.Motion.fade()),
        exit = fadeOut(SceneViewTokens.Motion.fade()),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        DemoBottomOverlayBand(
            reservedBottom = reservedBottom,
            dockGap = dockGap,
            bandAlpha = { bandAlpha },
            onBandHeightChanged = onBandHeightChanged,
            status = status,
            content = content,
            footer = footer,
            onFooterWidthChanged = onFooterWidthChanged,
            onContentHeightChanged = onContentHeightChanged,
        )
    }
}

@Composable
@Suppress("LongParameterList") // the band of [DemoBottomOverlay], split off its visibility wrapper
private fun DemoBottomOverlayBand(
    reservedBottom: Dp,
    dockGap: Dp,
    bandAlpha: () -> Float,
    onBandHeightChanged: (Int) -> Unit,
    status: String?,
    content: (@Composable DemoBottomOverlayScope.() -> Unit)?,
    footer: (@Composable ColumnScope.() -> Unit)?,
    onFooterWidthChanged: (Int) -> Unit,
    onContentHeightChanged: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onBandHeightChanged(it.height) }
            .graphicsLayer { alpha = bandAlpha() }
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .padding(bottom = reservedBottom)
            .testTag(DemoScaffoldTestTags.BOTTOM_OVERLAY),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The band's content, apart from the dock reserve and the system bar padded under it:
        // measured on its own so an empty band reports nothing to the scene (#4509).
        val reportDrawnHeight by rememberUpdatedState(onContentHeightChanged)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = remember { DrawnHeightSpacing { reportDrawnHeight(it) } },
        ) {
            if (status != null) {
                GlassPill(modifier = Modifier.testTag(DemoScaffoldTestTags.STATUS_PILL)) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalStageChrome.current.onGlass,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            if (content != null) {
                DemoBottomOverlayScope(this, 0.dp, dockGap).content()
            }
            if (footer != null) {
                // A Column of its own only so the scaffold's pills can be measured apart from
                // the demo's overlay: same alignment and spacing as the band around it.
                Column(
                    modifier = Modifier.onSizeChanged { onFooterWidthChanged(it.width) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OVERLAY_STACK_SPACING),
                    content = footer,
                )
            }
        }
    }
}

/**
 * The shared Record action's pill in the bottom band: "Record" while idle, "Stop · m:ss"
 * while the scene is being recorded.
 */
@Composable
private fun RecordPill(recorder: SceneRecorder, onClick: () -> Unit) {
    val recording = recorder.isRecording
    GlassActionPill(
        icon = if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
        label = if (recording) {
            stringResource(R.string.demo_record_pill_stop, formatElapsed(recorder.elapsedMillis))
        } else {
            stringResource(R.string.demo_record_pill)
        },
        onClick = onClick,
        contentDescription = stringResource(
            if (recording) R.string.demo_record_stop_action else R.string.demo_record_action,
        ),
        modifier = Modifier.testTag(DemoScaffoldTestTags.RECORD_PILL),
    )
}

/** Gap between two elements stacked in an overlay slot. */
private val OVERLAY_STACK_SPACING = SceneViewTokens.Space.sm

/**
 * `Arrangement.spacedBy(OVERLAY_STACK_SPACING)` for the bottom band, which also reports how
 * tall what the band **draws** is: its children's heights and the gaps between the ones that
 * have a height.
 *
 * The band's own measured height will not do. A child with no height — a status banner with
 * nothing to say, an `AnimatedVisibility` that is hidden — still gets a gap, so two of them
 * measure 8 dp of nothing and the scaffold would report chrome where none is drawn (#4509).
 */
private class DrawnHeightSpacing(private val onDrawnHeight: (Int) -> Unit) : Arrangement.Vertical {
    private val spaced = Arrangement.spacedBy(OVERLAY_STACK_SPACING)

    override val spacing: Dp get() = spaced.spacing

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        with(spaced) { arrange(totalSize, sizes, outPositions) }
        val drawn = sizes.count { it > 0 }
        onDrawnHeight(
            if (drawn == 0) 0 else sizes.sum() + spacing.roundToPx() * (drawn - 1),
        )
    }
}

/**
 * Receiver of the [DemoScaffold] `topOverlay` slot — the mirror of
 * [DemoBottomOverlayScope]. The slot is a top-aligned [Column] that the
 * scaffold has already placed **below the identity row**, so children stack and
 * never cross the chrome (#3237).
 */
@Stable
class DemoTopOverlayScope internal constructor(
    private val columnScope: ColumnScope,
    /**
     * Width of the top-**end** band a demo overlay must keep clear: `0.dp`.
     *
     * The asset-source chip that used to occupy the top-end corner is now the
     * suffix of the identity pill, inside the identity row the whole slot sits
     * below. Kept so `padding(end = assetSourceChipReservedSpace)` call sites
     * keep compiling as a no-op.
     */
    val assetSourceChipReservedSpace: Dp,
    /**
     * Height of the band the dock covers at the bottom of the window, navigation-bar inset
     * included.
     *
     * The slot runs down to the bottom of the window, under the dock. An overlay that can grow
     * tall — a short window, large text — ends its content this far up, and scrolls what does
     * not fit, or its last rows sit under the settings button (#4036).
     */
    val dockReservedSpace: Dp,
) : ColumnScope by columnScope

/**
 * Renders the `topOverlay` slot: full scene width, pinned to the top of the
 * scene area, clear of the system bars and **below the identity row**
 * ([reservedTop], measured from the real row including its gutter).
 */
@Composable
private fun BoxScope.DemoTopOverlay(
    reservedTop: Dp,
    reservedBottom: Dp,
    shown: Boolean,
    onBandHeightChanged: (Int) -> Unit,
    content: @Composable DemoTopOverlayScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(SceneViewTokens.Motion.fade()),
        exit = fadeOut(SceneViewTokens.Motion.fade()),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onBandHeightChanged(it.height) }
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top
                    )
                )
                .padding(top = reservedTop)
                .testTag(DemoScaffoldTestTags.TOP_OVERLAY),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(OVERLAY_STACK_SPACING),
        ) {
            DemoTopOverlayScope(this, 0.dp, reservedBottom).content()
        }
    }
}

private val DEMO_SIDE_SHEET_TOP_INSET = IDENTITY_ROW_MIN_HEIGHT - SceneViewTokens.Space.md

/** Settings and Lighting replace the same controls. The scene beside them stays interactive. */
@Composable
internal fun DemoSideSheet(
    width: Dp,
    color: Color,
    topInset: Dp = DEMO_SIDE_SHEET_TOP_INSET,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = topInset),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Surface(
            modifier = Modifier.width(width).padding(SceneViewTokens.Space.md)
                .semantics { isTraversalGroup = true },
            shape = RoundedCornerShape(SceneViewTokens.Radius.xl),
            color = color,
            content = content,
        )
    }
}

/**
 * The one settings surface, opened from the dock's Controls item.
 *
 * There used to be two (#3328): this sheet for the demo's own controls, and a
 * top-right overflow [androidx.compose.material3.DropdownMenu] carrying Reset,
 * Reset settings, Send feedback and QA mode — with "Reset settings" present in
 * both. The menu is gone; its four actions live here, below the demo controls,
 * behind a divider. That is why [controlsContent] is nullable: a demo with no
 * controls of its own still needs the sheet for the app-level actions.
 *
 * `glass-sheet` (#3827): the theme's `surfaceContainer` at 88 % (light) / 90 %
 * (dark), 28 dp top radius, no scrim — the scene reads through it and stays live
 * above it. [DemoSideSheet] hosts it beside the scene on a sideways phone. Otherwise
 * it is hosted by [DemoScaffold]'s `BottomSheetScaffold`, which owns the
 * detents (peek ≈ a third of the window, then the full content height) and the
 * per-demo last-detent memory (#2084, [DemoSheetDetentStore]). This composable is
 * only the sheet's content; its height is capped by [modifier], and the controls
 * scroll inside that cap while the header stays pinned.
 */
@Composable
private fun DemoSettingsSheet(
    side: Boolean,
    controlsContent: (@Composable ColumnScope.() -> Unit)?,
    haptic: SceneViewHaptic,
    onReset: (() -> Unit)?,
    onResetSettings: (() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    recording: Boolean = false,
    onRecord: (() -> Unit)? = null,
    onPhoto: (() -> Unit)? = null,
    onGetCode: (() -> Unit)? = null,
) {
    // #4504: the sheet's glass runs down to the window's bottom edge at every detent, but its
    // content only ends above the navigation bar once the sheet is fully up (the
    // `navigationBarsPadding` below). At the low detent, or mid-drag, whatever row the window
    // edge happened to cut — a slider, a button row — sat on the gesture bar or under the
    // 3-button bar. So the content is clipped at the top of the navigation bar wherever the
    // sheet rests, and a guard over that strip takes the touches meant for the system: nothing
    // interactive lies in the inset, and the glass still reads as one sheet down to the edge.
    // With gesture navigation the band the system keeps for its swipe (mandatory gestures,
    // 32 dp on a Pixel) is taller than the bar it draws (24 dp): the taller of the two counts.
    val density = LocalDensity.current
    val navigationBarPx = maxOf(
        WindowInsets.navigationBars.getBottom(density),
        WindowInsets.mandatorySystemGestures.getBottom(density),
    )
    // Bottom of the part of the sheet above that band, in the sheet's own pixels.
    var clearBottomPx by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                val windowHeight = coordinates.findRootCoordinates().size.height
                clearBottomPx = windowHeight - coordinates.positionInRoot().y - navigationBarPx
            },
    ) {
        DemoSettingsSheetColumn(
            side = side,
            controlsContent = controlsContent,
            haptic = haptic,
            onReset = onReset,
            onResetSettings = onResetSettings,
            onClose = onClose,
            recording = recording,
            onRecord = onRecord,
            onPhoto = onPhoto,
            onGetCode = onGetCode,
            modifier = Modifier.drawWithContent {
                clipRect(bottom = clearBottomPx) { this@drawWithContent.drawContent() }
            },
        )
        if (navigationBarPx > 0) {
            Box(
                modifier = Modifier
                    // Until the first placement the bound is "no bound": keep the guard
                    // off-screen without overflowing an Int.
                    .offset { IntOffset(0, clearBottomPx.coerceAtMost(Short.MAX_VALUE.toFloat()).toInt()) }
                    .fillMaxWidth()
                    .height(with(density) { navigationBarPx.toDp() })
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    },
            )
        }
    }
}

@Composable
private fun DemoSettingsSheetColumn(
    side: Boolean,
    controlsContent: (@Composable ColumnScope.() -> Unit)?,
    haptic: SceneViewHaptic,
    onReset: (() -> Unit)?,
    onResetSettings: (() -> Unit)?,
    onClose: () -> Unit,
    recording: Boolean,
    onRecord: (() -> Unit)?,
    onPhoto: (() -> Unit)?,
    onGetCode: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(DemoScaffoldTestTags.SETTINGS_SHEET),
    ) {
        if (side) Spacer(Modifier.height(SceneViewTokens.Space.sm))
        else BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.CenterHorizontally))
        // Header row pinned above the scrolling controls — carries the sheet
        // title, when the demo opts in a "Reset" text button (#1154 Stage 3), and a
        // close button: without a scrim there is nothing to tap outside (#3827).
        // It sits OUTSIDE the verticalScroll so a long controls list never
        // scrolls these affordances offscreen.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = SceneViewTokens.Space.md,
                    end = SceneViewTokens.Space.xs,
                    bottom = SceneViewTokens.Space.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.demo_settings_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onResetSettings != null) {
                val resetCd = stringResource(R.string.demo_settings_reset_cd)
                TextButton(
                    onClick = {
                        haptic.selection()
                        onResetSettings()
                    },
                    modifier = Modifier
                        .semantics { contentDescription = resetCd }
                        .testTag(DemoScaffoldTestTags.SETTINGS_RESET),
                ) {
                    Text(stringResource(R.string.demo_settings_reset))
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag(DemoScaffoldTestTags.SETTINGS_CLOSE),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.demo_settings_close_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Takes what is left under the height cap, and no more: a short sheet
                // hugs its controls, a long one scrolls under a pinned header.
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                // The sheet reaches the true bottom edge — pad the *content* by the
                // navigation-bar inset, so the last row (the QA-mode switch) never
                // sits under the system bar, in 3-button nav and in gestures alike.
                .navigationBarsPadding()
                .padding(top = SceneViewTokens.Space.sm, bottom = SceneViewTokens.Space.lg),
        ) {
            if (controlsContent != null) {
                // A demo's controls grow and shrink on their own — a section expands,
                // a slider appears only once its toggle is on. Without this the sheet
                // snaps to the new height and everything below jumps under the thumb
                // that caused it; `motion-fade` makes the panel carry the change.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = motionFade())
                        .padding(horizontal = SceneViewTokens.Space.md),
                    content = controlsContent,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = SceneViewTokens.Space.md,
                        vertical = SceneViewTokens.Space.md,
                    ),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }

            // The shared capture actions (samples step 0) lead the app-level actions.
            if (onPhoto != null) {
                val photoLabel = stringResource(R.string.demo_photo_action)
                SheetActionRow(
                    icon = Icons.Filled.PhotoCamera,
                    label = photoLabel,
                    contentDescription = photoLabel,
                    onClick = onPhoto,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.PHOTO_ACTION),
                )
            }
            if (onRecord != null) {
                val recordLabel = stringResource(
                    if (recording) R.string.demo_record_stop_action else R.string.demo_record_action,
                )
                SheetActionRow(
                    icon = if (recording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                    label = recordLabel,
                    contentDescription = recordLabel,
                    onClick = onRecord,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.RECORD_ACTION),
                )
            }
            // The former overflow-menu actions (#3328), in the order they had there.
            if (onReset != null) {
                val resetCd = stringResource(R.string.demo_reset_cd)
                SheetActionRow(
                    icon = Icons.Filled.Refresh,
                    label = stringResource(R.string.demo_reset_action),
                    contentDescription = resetCd,
                    onClick = onReset,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.RESET_ACTION),
                )
            }
            if (onGetCode != null) {
                val codeLabel = stringResource(R.string.demo_get_code)
                SheetActionRow(
                    icon = Icons.Outlined.Code,
                    label = codeLabel,
                    contentDescription = codeLabel,
                    onClick = onGetCode,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.GET_CODE_ACTION),
                )
            }
            val onViewSource = demoSourceAction()
            if (onViewSource != null) {
                val sourceLabel = stringResource(R.string.demo_view_source)
                SheetActionRow(
                    icon = Icons.Outlined.Code,
                    label = sourceLabel,
                    contentDescription = sourceLabel,
                    onClick = {
                        haptic.selection()
                        onViewSource()
                    },
                )
            }
            val feedbackCd = stringResource(R.string.feedback_action_cd)
            SheetActionRow(
                icon = Icons.Outlined.Feedback,
                label = feedbackCd,
                contentDescription = feedbackCd,
                onClick = {
                    haptic.selection()
                    io.github.sceneview.demo.feedback.FeedbackOpenRequest.request()
                },
                modifier = Modifier.testTag(DemoScaffoldTestTags.FEEDBACK_ACTION),
            )
            SheetActionRow(
                icon = Icons.Outlined.Science,
                label = stringResource(R.string.demo_menu_qa_mode),
                contentDescription = stringResource(R.string.demo_menu_qa_mode),
                onClick = {
                    haptic.medium()
                    DemoSettings.qaMode = !DemoSettings.qaMode
                },
                modifier = Modifier.testTag(DemoScaffoldTestTags.QA_MODE_ACTION),
                trailing = {
                    // Decorative: the whole row is the toggle, so the switch must not
                    // take a second focus stop for TalkBack.
                    Switch(
                        checked = DemoSettings.qaMode,
                        onCheckedChange = null,
                    )
                },
            )
        }
    }
}

/**
 * One app-level action inside the settings sheet: leading icon, label, optional
 * trailing control. A full-width tap target — the whole row is the affordance,
 * so a trailing [Switch] stays decorative (`onCheckedChange = null`) instead of
 * competing for the same gesture and doubling the accessibility focus stops.
 */
@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(
                horizontal = SceneViewTokens.Space.md,
                vertical = SceneViewTokens.Space.sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/**
 * Isolates Home's palette-synchronised chrome overlay (top pills, gesture hint, dock, status bar
 * icons) inside [HomeChromeOverlayTheme] so releasing a light/dark switch recomposes only those
 * small chrome surfaces without touching the 3D scene slot underneath (#5867).
 */
@Composable
private fun HomeStageChromeOverlay(
    syncHomeTheme: Boolean,
    themedStage: Boolean,
    sceneChrome: StageChrome?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(stage: StageChrome) -> Unit,
) {
    if (syncHomeTheme) {
        HomeChromeOverlayTheme {
            val chrome = if (themedStage) themedStageChrome() else StageChrome.Media
            val stage = sceneChrome ?: chrome
            CompositionLocalProvider(
                LocalStageChrome provides chrome,
                LocalGlassGround provides chrome.scrimDock,
            ) {
                Box(modifier = modifier) { content(stage) }
            }
        }
    } else {
        val stage = sceneChrome ?: LocalStageChrome.current
        Box(modifier = modifier) { content(stage) }
    }
}
