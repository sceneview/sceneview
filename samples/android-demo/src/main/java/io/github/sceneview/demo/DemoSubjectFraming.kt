package io.github.sceneview.demo

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.sceneview.Aabb
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.math.Position
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlin.math.cos

/**
 * What a demo whose scene runs edge to edge under the glass needs to keep its subject clear of
 * it (#4326).
 *
 * @property contentPadding Hand it to `SceneView(contentPadding = …)`: the chrome, the settings
 *   sheet where it is right now, and the window's side insets.
 * @property restingAspect Width over height of the area left free with the sheet closed — the
 *   aspect to fit the camera distance for. See [LocalDemoSceneRestingCover] for why the fit is
 *   made once, at rest, and not for the live padding.
 * @property compactHeight Whether the window is shorter than 480 dp.
 */
internal class DemoSceneFrame(
    val contentPadding: PaddingValues,
    val restingAspect: Float,
    val compactHeight: Boolean,
)

/** Material's compact height class. */
@Composable
@ReadOnlyComposable
internal fun isDemoCompactHeight(): Boolean =
    LocalConfiguration.current.screenHeightDp < DEMO_COMPACT_HEIGHT_DP

/** The scaffold can put controls beside the scene on a short, wide window. */
@Composable
@ReadOnlyComposable
internal fun isDemoSideLayout(): Boolean =
    isDemoCompactHeight() && LocalConfiguration.current.screenWidthDp >= DEMO_COMPACT_WIDTH_DP

/**
 * Landscape phones and wide short windows (`height < 600 dp`, `width >= 600 dp`) swap Home's
 * bottom navigation stack for floating top tabs and a corner dock.
 */
@Composable
@ReadOnlyComposable
internal fun isLandscapeHome(): Boolean =
    LocalConfiguration.current.screenHeightDp < HOME_LANDSCAPE_MAX_HEIGHT_DP &&
        LocalConfiguration.current.screenWidthDp >= DEMO_COMPACT_WIDTH_DP

/** A short split window still has to fit its controls below the scene. */
@Composable
@ReadOnlyComposable
internal fun isDemoShortAndNarrow(): Boolean = isDemoCompactHeight() && !isDemoSideLayout()

/**
 * One phone-width column for the controls and their sheets. Leave at least half the safe
 * width for the scene. A narrow split window needs the single-column layout even when short.
 */
@Composable
internal fun demoSideWidth(): Dp = if (isDemoSideLayout()) sideWidthFor(demoSafeSize().width) else 0.dp

private fun sideWidthFor(safeWidth: Dp): Dp = minOf(360.dp, safeWidth / 2)

@Composable
private fun demoSafeSize(): DpSize {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing
    val size = LocalWindowInfo.current.containerSize
    val width = size.width - safe.getLeft(density, direction) - safe.getRight(density, direction)
    val height = size.height - safe.getTop(density) - safe.getBottom(density)
    return with(density) { DpSize(width.coerceAtLeast(0).toDp(), height.coerceAtLeast(0).toDp()) }
}

/**
 * The [DemoSceneFrame] of a scene that fills this box, itself filling the scaffold's `scene` slot.
 *
 * It reads the sheet's live position, so the calling scope recomposes on every frame of a sheet
 * drag: keep what is derived from [DemoSceneFrame.restingAspect] in a `remember` keyed on it.
 */
@Composable
internal fun BoxWithConstraintsScope.demoSceneFrame(
    cover: PaddingValues = LocalDemoSceneCover.current,
    floatTitle: Boolean = isDemoCompactHeight(),
): DemoSceneFrame {
    val resting = demoScenePadding(LocalDemoSceneRestingCover.current, maxHeight, floatTitle)
    return DemoSceneFrame(
        contentPadding = demoScenePadding(cover, maxHeight, floatTitle),
        restingAspect = demoFreeAspect(maxWidth, maxHeight, resting),
        compactHeight = isDemoCompactHeight(),
    )
}

/** Some cameras already compose the shot for the bottom dock. Only shift them for a side column. */
@Composable
internal fun demoSideScenePadding(): PaddingValues {
    if (!isDemoSideLayout()) return PaddingValues(0.dp)
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return demoScenePadding(LocalDemoSceneCover.current, height, floatTitle = true)
}

@Composable
private fun demoScenePadding(cover: PaddingValues, height: Dp, floatTitle: Boolean): PaddingValues {
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val left = safe.calculateLeftPadding(direction)
    val right = safe.calculateRightPadding(direction)
    val statusBar = if (demoChromeEndInset() > 0.dp) {
        safe.calculateTopPadding()
    } else {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    }
    return demoContentPadding(cover, height, left, right, statusBar, floatTitle, direction)
}

/**
 * What a demo hands to `contentPadding`, from what the scaffold reports as covering its scene.
 *
 * The bottom is taken as it is: the controls and the settings sheet are where the subject must
 * not be. Add the controls on the logical end to the physical insets. A cutout stays on the
 * same side of the glass when the controls move to the left in RTL.
 *
 * The top is a row of glass chips over a live stage. It gives way in two cases.
 *
 * - In a short window ([compactHeight]) the title floats over a corner. Keep only the
 *   [statusBar] clear unless the scaffold has already inset the scene.
 * - **A sheet dragged all the way up**: what is left under the title row is thinner than the tenth
 *   of the view the SDK keeps visible ([DEMO_MIN_VISIBLE_FRACTION]), and the SDK takes the
 *   difference from both edges in proportion — most of it from the sheet's side, which puts the
 *   subject under the glass. The top yields the whole difference instead, and the band above the
 *   sheet stays whole for as long as the sheet alone leaves a tenth of the view.
 */
internal fun demoContentPadding(
    cover: PaddingValues,
    sceneHeight: Dp,
    left: Dp = 0.dp,
    right: Dp = 0.dp,
    statusBar: Dp = 0.dp,
    compactHeight: Boolean = false,
    direction: LayoutDirection = LayoutDirection.Ltr,
): PaddingValues {
    val bottom = cover.calculateBottomPadding()
    val room = sceneHeight * (1f - DEMO_MIN_VISIBLE_FRACTION) - bottom
    val chromeTop = cover.calculateTopPadding()
    val wanted = if (compactHeight) minOf(chromeTop, statusBar) else chromeTop
    val top = minOf(wanted, room.coerceAtLeast(0.dp))
    return PaddingValues.Absolute(
        left = left + cover.calculateLeftPadding(direction),
        top = top,
        right = right + cover.calculateRightPadding(direction),
        bottom = bottom,
    )
}

/**
 * Width over height of the area [padding] leaves free in a scene of [sceneWidth] × [sceneHeight],
 * with the SDK's own floor on each axis so the fit and the projection agree. `1` for a scene that
 * has not been measured yet.
 */
internal fun demoFreeAspect(sceneWidth: Dp, sceneHeight: Dp, padding: PaddingValues): Float {
    if (sceneWidth <= 0.dp || sceneHeight <= 0.dp) return 1f
    // The direction only matters for start/end padding; [demoContentPadding]'s sides are absolute.
    val sides = padding.calculateLeftPadding(LayoutDirection.Ltr) +
        padding.calculateRightPadding(LayoutDirection.Ltr)
    val bands = padding.calculateTopPadding() + padding.calculateBottomPadding()
    val width = (sceneWidth - sides).coerceAtLeast(sceneWidth * DEMO_MIN_VISIBLE_FRACTION)
    val height = (sceneHeight - bands).coerceAtLeast(sceneHeight * DEMO_MIN_VISIBLE_FRACTION)
    return width / height
}

/** The floor the SDK applies to `contentPadding`: a tenth of the view stays visible on each axis. */
internal const val DEMO_MIN_VISIBLE_FRACTION = 0.1f

/** The light follows the subject while its radius stays fixed to the window's short edge. */
internal data class DemoStudioBackdropLayout(
    val center: Offset,
    val radius: Float,
)

/**
 * Places the studio radial spotlight at the center of the area left free by [leftPx], [topPx],
 * [rightPx], [bottomPx] — the same visible rectangle `ContentPadding` shifts the camera into.
 */
internal fun demoStudioBackdropLayout(
    widthPx: Float,
    heightPx: Float,
    leftPx: Float,
    topPx: Float,
    rightPx: Float,
    bottomPx: Float,
): DemoStudioBackdropLayout {
    if (widthPx <= 0f || heightPx <= 0f) {
        return DemoStudioBackdropLayout(Offset.Zero, 1f)
    }
    val (left, right) = fitOppositeBackdropPadding(leftPx, rightPx, widthPx)
    val (top, bottom) = fitOppositeBackdropPadding(topPx, bottomPx, heightPx)
    return DemoStudioBackdropLayout(
        center = Offset((widthPx + left - right) / 2f, (heightPx + top - bottom) / 2f),
        radius = minOf(widthPx, heightPx) / 2f,
    )
}

private fun fitOppositeBackdropPadding(near: Float, far: Float, size: Float): Pair<Float, Float> {
    val cleanNear = if (near.isFinite() && near > 0f) near else 0f
    val cleanFar = if (far.isFinite() && far > 0f) far else 0f
    val total = cleanNear + cleanFar
    val limit = size * (1f - DEMO_MIN_VISIBLE_FRACTION)
    if (total <= limit || total <= 0f) return cleanNear to cleanFar
    val factor = limit / total
    return cleanNear * factor to cleanFar * factor
}

/**
 * Draws behind a transparent `SceneView` using the camera's exact [padding], including any
 * demo-specific choice about how much space to leave for the title.
 */
@Composable
internal fun Modifier.demoStudioBackdrop(
    padding: PaddingValues,
    centerColor: Color? = null,
    edgeColor: Color? = null,
): Modifier {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val resolvedCenter = centerColor ?: if (isDark) Atelier.InkSurfaceHigh else Color.White
    val resolvedEdge = edgeColor ?: LocalStageChrome.current.ground
    val direction = LocalLayoutDirection.current
    return drawWithCache {
        val layout = demoStudioBackdropLayout(
            widthPx = size.width,
            heightPx = size.height,
            leftPx = padding.calculateLeftPadding(direction).toPx(),
            topPx = padding.calculateTopPadding().toPx(),
            rightPx = padding.calculateRightPadding(direction).toPx(),
            bottomPx = padding.calculateBottomPadding().toPx(),
        )
        val brush = Brush.radialGradient(
            colors = listOf(resolvedCenter, resolvedEdge),
            center = layout.center,
            radius = layout.radius,
        )
        onDrawBehind {
            drawRect(brush)
        }
    }
}

/**
 * Below this window height, in dp, a window is a phone held sideways — Material's compact height
 * class. Read through [isDemoCompactHeight].
 */
internal const val DEMO_COMPACT_HEIGHT_DP = 480

/**
 * Below this window width, in dp, a window is compact — Material's compact width class: a phone
 * in portrait, or one half of a split screen. A window both short ([DEMO_COMPACT_HEIGHT_DP]) and
 * this narrow is not a phone held sideways and has no room for two columns side by side.
 * Read through [isDemoSideLayout].
 */
internal const val DEMO_COMPACT_WIDTH_DP = 600

private const val HOME_LANDSCAPE_MAX_HEIGHT_DP = 600

/**
 * Fraction of the frame a demo's subject should span, the Model Viewer's own framing
 * (`DemoMath.VIEWER_HORIZONTAL_FILL`): on a portrait phone the *horizontal* axis is what binds an
 * orbiting subject, and anything tighter than ~0.9 there reads as a small object in a large
 * empty frame.
 */
const val DEMO_FRAMING_FILL: Float = 0.92f

/**
 * How far the camera has to stand to frame a subject of these world-space extents (full sizes) on
 * this window. Camera & gestures builds its rig before the scaffold, so use the same safe width
 * as the column to fit the shot before the first frame.
 *
 * @param elevationDegrees Camera elevation above the content centre; projected height shrinks as
 *   it rises.
 * @param fill Share of the binding axis the subject spans.
 */
@Composable
fun rememberFitOrbitRadius(
    extentX: Float,
    extentY: Float,
    extentZ: Float,
    elevationDegrees: Float,
    fill: Float = DEMO_FRAMING_FILL,
): Float {
    val configuration = LocalConfiguration.current
    val aspect = if (isDemoSideLayout()) {
        val safe = demoSafeSize()
        if (safe.height > 0.dp) (safe.width - sideWidthFor(safe.width)) / safe.height else 1f
    } else {
        val width = configuration.screenWidthDp.toFloat()
        val height = configuration.screenHeightDp.toFloat()
        if (width > 0f && height > 0f) width / height else 0.47f
    }
    return remember(extentX, extentY, extentZ, elevationDegrees, fill, aspect) {
        fitOrbitRadius(extentX, extentY, extentZ, aspect, elevationDegrees, fill)
    }
}

/**
 * Elevation of the eye the library's `orbitRadius` overloads place the camera at
 * (`io.github.sceneview.gesture.DEFAULT_ORBIT_DIRECTION`, `asin(0.4 / 2.7789)`). Pass it to
 * [rememberFitOrbitRadius] when the result feeds `rememberCameraManipulator(orbitRadius = …)`, so
 * the fit knows the pose it is fitting for.
 */
const val DEFAULT_ORBIT_ELEVATION_DEGREES: Float = 8.27f

/**
 * Non-Compose form of [rememberFitOrbitRadius], for a caller that knows its viewport.
 *
 * @param azimuthInvariant `true` when the camera orbits and the subject must not clip as it turns
 *   broadside; `false` for a fixed head-on shot.
 * @param focalLengthMm Lens of the demo's camera. SceneView's default is 28 mm.
 */
fun fitOrbitRadius(
    extentX: Float,
    extentY: Float,
    extentZ: Float,
    aspect: Float,
    elevationDegrees: Float = 0f,
    fill: Float = DEMO_FRAMING_FILL,
    azimuthInvariant: Boolean = true,
    focalLengthMm: Double = 28.0,
): Float {
    val safeFill = if (fill.isFinite() && fill > 0f) fill else DEMO_FRAMING_FILL
    val radius = fitDistanceForBounds(
        bounds = Aabb(
            halfExtent = Position(
                x = maxOf(extentX, 0f) / 2f,
                y = maxOf(extentY, 0f) / 2f,
                z = maxOf(extentZ, 0f) / 2f,
            )
        ),
        verticalFovDegrees = verticalFovDegreesForFocalLength(focalLengthMm),
        aspect = aspect.toDouble(),
        padding = 1f / safeFill - 1f,
        elevationDegrees = elevationDegrees.toDouble(),
        azimuthInvariant = azimuthInvariant,
    )
    // A degenerate content box must not put the camera on the subject; fall back to the library's
    // stock 2.78 m pose rather than 0.
    return if (radius.isFinite() && radius > 0f) radius.coerceIn(0.2f, 900f) else 2.78f
}

/** Closest the Model Viewer's pinch may take the camera, as a fraction of the auto-fit distance. */
const val VIEWER_MIN_ZOOM_FACTOR: Float = 0.25f

/** Furthest the Model Viewer's pinch may take the camera, as a multiple of the auto-fit distance. */
const val VIEWER_MAX_ZOOM_FACTOR: Float = 4f

/**
 * Diameter of the disc a double pendulum can reach around its hinge: both arms in line, out to
 * the far side of the tip bob. The tip's centre alone stops a bob's radius short of what is drawn.
 */
internal fun pendulumSwingExtent(length1: Float, length2: Float, bobRadius: Float): Float =
    2f * (length1 + length2 + bobRadius)

/**
 * How far above its hinge a double pendulum let go at rest can be drawn, in metres: the top of
 * whichever bob can climb higher.
 *
 * Nothing adds energy after the release — the damping only takes some away — so the weighted sum
 * of the two bobs' heights never passes its value at the release, whatever the gravity. Each bob
 * is highest when the other is as low as the arms allow: the joint with the tip hanging straight
 * under it, the tip with the joint straight under it. That is a ceiling, not a trajectory — the
 * motion is chaotic — and it moves with the arm lengths, which is why it is computed.
 *
 * Angles are measured from the downward vertical, as in `DoublePendulumLink`.
 */
internal fun pendulumCeiling(
    length1: Float,
    length2: Float,
    mass1: Float,
    mass2: Float,
    releaseAngle1: Float,
    releaseAngle2: Float,
    jointBobRadius: Float,
    tipBobRadius: Float,
): Float {
    // Heights above the hinge.
    val releasedJoint = -length1 * cos(releaseAngle1)
    val releasedTip = releasedJoint - length2 * cos(releaseAngle2)
    val budget = mass1 * releasedJoint + mass2 * releasedTip
    val total = mass1 + mass2
    val joint = (budget + mass2 * length2) / total
    // The tip straight above the joint — unless that asks the joint to hang lower than its arm.
    val balanced = (budget + mass1 * length2) / total
    val tip = if (balanced - length2 >= -length1) balanced else (budget + mass1 * length1) / mass2
    val jointCeiling = minOf(joint + PENDULUM_INTEGRATION_ALLOWANCE, length1)
    val tipCeiling = minOf(tip + PENDULUM_INTEGRATION_ALLOWANCE, length1 + length2)
    return maxOf(jointCeiling + jointBobRadius, tipCeiling + tipBobRadius)
}

/**
 * What the stepped simulation may add to the exact ceiling, in metres. The integrator is
 * semi-implicit Euler: its energy oscillates around the true one instead of drifting, by a few
 * millimetres of height at the strongest gravity and the longest lead arm.
 */
private const val PENDULUM_INTEGRATION_ALLOWANCE = 0.03f

/**
 * What the pendulum's camera fits upright and where it aims.
 *
 * @property extentY Height to fit, in metres.
 * @property centerY Height of the aim point above the floor, in metres.
 */
internal class PendulumSubject(val extentY: Float, val centerY: Float)

/**
 * The upright span the pendulum's camera fits.
 *
 * [includeStand] fits the span from the floor to [ceiling] above the hinge.
 * Otherwise the frame is centered on the hinge.
 */
internal fun pendulumSubject(
    pivotHeight: Float,
    swingExtent: Float,
    ceiling: Float,
    includeStand: Boolean,
): PendulumSubject {
    val reach = swingExtent / 2f
    if (!includeStand) return PendulumSubject(extentY = swingExtent, centerY = pivotHeight)
    // Never below the hinge itself, never past what the arms can reach.
    val top = pivotHeight + ceiling.coerceIn(0f, reach)
    val foot = minOf(0f, pivotHeight - reach)
    return PendulumSubject(extentY = top - foot, centerY = (top + foot) / 2f)
}

/**
 * Height a modal sheet covers from the bottom edge once it settles.
 *
 * Material rests a sheet taller than half its window at half of it, the rest below the edge, until
 * it is dragged up: its measured size then says more than what is on screen. [expanded] is whether
 * the sheet is heading for its full height.
 */
internal fun settledSheetCover(measured: Dp, windowHeight: Dp, expanded: Boolean): Dp =
    if (expanded || windowHeight <= 0.dp) measured else minOf(measured, windowHeight / 2)
