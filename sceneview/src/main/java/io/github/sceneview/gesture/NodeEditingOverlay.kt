package io.github.sceneview.gesture

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Box
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.ClippedViewports
import io.github.sceneview.R
import io.github.sceneview.ViewportCoordinates
import io.github.sceneview.components.RenderableComponent
import io.github.sceneview.math.Transform
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.SplatNode
import io.github.sceneview.utils.renderedCullingProjectionTransform
import io.github.sceneview.utils.viewTransform
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Opt-in on-model gesture feedback, drawn over the scene in Compose.
 *
 * Renders, anchored to [NodeEditingFeedbackState.node] by world→screen projection:
 * - **Selection** (when [selected] and no gesture is active): a white ring around the
 *   node's base, with no badge.
 * - **Rotate** (two-finger twist): a ring perpendicular to the edited node's local +Y axis,
 *   with a live arc and signed angle badge only while turning. The ring follows the
 *   pivot onto a wall or slope. A thin contrasting edge separates it from the camera image.
 * - **Scale** (pinch): a live percentage badge above the node that bounces and tints
 *   [NodeEditingOverlayColors.limit] when the pinch presses against
 *   [Node.editableScaleRange].
 * - **Move** (drag): a soft contact shadow following the node's base.
 *
 * Place it in a `Box` **over** the scene composable, sized to exactly cover it, and pass
 * the same Filament [view] the scene renders with:
 *
 * ```kotlin
 * val engine = rememberEngine()
 * val view = rememberView(engine)
 * Box {
 *     SceneView(modifier = Modifier.fillMaxSize(), engine = engine, view = view, …)
 *     modelNode?.let { node ->
 *         NodeEditingOverlay(
 *             state = rememberNodeEditingFeedback(node),
 *             view = view,
 *             modifier = Modifier.matchParentSize(),
 *             selected = isSelected,
 *         )
 *     }
 * }
 * ```
 *
 * Nothing is drawn while the node is behind the camera or nothing is active — the
 * overlay never intercepts touch input.
 */
@Composable
fun NodeEditingOverlay(
    state: NodeEditingFeedbackState,
    view: View,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    colors: NodeEditingOverlayColors = NodeEditingOverlayColors(),
) {
    val visible = selected || state.isEditing || state.isPressed
    val anchors = remember(state.node, view, visible) { NodeScreenAnchors() }

    // Re-project the node every displayed frame: the node moves under the gesture and
    // the camera moves in AR, so the anchors are only valid for one frame.
    LaunchedEffect(state, view, visible) {
        while (true) {
            state.refreshRotationFromNode()
            if (visible) anchors.update(state.node, view)
            withFrameNanos { }
        }
    }

    val showRotation = NodeEditingKind.Rotate in state.activeKinds
    val showScale = NodeEditingKind.Scale in state.activeKinds
    val showMove = NodeEditingKind.Move in state.activeKinds
    // "Grabbed, mode undecided" — shown from touch-down, so first contact is acknowledged
    // instead of waiting for a detector threshold.
    val showArmed = state.isArmed
    val showSelection = selected && !state.isEditing && !showArmed

    // Breathing halo on the armed ring. One infinite transition, only collected while the
    // armed state is actually on screen.
    val pulse = if (showArmed) {
        rememberInfiniteTransition(label = "armed").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(ARMED_PULSE_MILLIS, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "armedPulse",
        )
    } else {
        null
    }

    // Bounce re-triggered on every rejected pinch update while at a scale limit.
    val badgeBounce = remember { Animatable(1f) }
    LaunchedEffect(state.scaleLimitHits) {
        if (state.scaleLimitHits > 0) {
            badgeBounce.snapTo(1f)
            badgeBounce.animateTo(1.18f, spring(stiffness = Spring.StiffnessHigh))
            badgeBounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }

    Box(modifier = modifier) {
        var overlaySize by remember { mutableStateOf(Size.Zero) }

        val path = remember { Path() }
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .onSizeChanged { overlaySize = Size(it.width.toFloat(), it.height.toFloat()) }
        ) {
            val ring = anchors.baseInCanvas(size) ?: return@Canvas
            val armedPulse = pulse?.value ?: 0f
            val radius = ring.radius
            val track = 2.dp.toPx()
            val bold = 4.dp.toPx()
            val hairline = 1.5.dp.toPx()
            if (showMove || showArmed) {
                val spread = if (showMove) 1.25f else 1f
                val fill = if (showMove) colors.shadow else colors.accent.faded(0.18f + 0.06f * armedPulse)
                ring.trace(path, spread)
                drawPath(
                    path,
                    brush = Brush.radialGradient(
                        colors = listOf(fill, Color.Transparent),
                        center = ring.center,
                        radius = radius * spread,
                    ),
                )
            }

            // Pinch and twist can run together. They share one track.
            val tint = when {
                showSelection -> colors.selection
                showScale && state.scaleLimit != null -> colors.limit
                else -> colors.accent
            }
            ring.trace(path)
            strokeMark(path, tint, if (showSelection) hairline else track, if (showRotation) TRACK_ALPHA else 0.9f)
            if (showArmed) {
                ring.trace(path, 1f + ARMED_RING_SPREAD * armedPulse)
                strokeMark(path, tint.faded(0.45f * (1f - armedPulse)), hairline)
            }
            if (showMove || showScale) {
                val angles = if (showScale) DIAGONAL_ANGLES else AXIS_ANGLES
                for (angle in angles) {
                    val a = angle * PI.toFloat() / 180f
                    val point = ring.point(cos(a), sin(a))
                    val direction = (point - ring.center).unitOrNull() ?: continue
                    val outward = !showScale || state.isGrowing
                    val dir = if (outward) direction else -direction
                    val length = (radius * CHEVRON_RATIO).coerceAtMost(16.dp.toPx())
                    val tip = point + dir * (length * CHEVRON_GAP)
                    val back = tip - dir * (length * 0.6f)
                    val side = Offset(-dir.y, dir.x) * (length * 0.8f)
                    path.reset()
                    path.moveTo(back.x + side.x, back.y + side.y)
                    path.lineTo(tip.x, tip.y)
                    path.lineTo(back.x - side.x, back.y - side.y)
                    strokeMark(path, tint, if (showScale) bold else track)
                }
            }
            if (showRotation) {
                val delta = state.rotationDeltaDegrees
                if (delta != 0f) {
                    ring.sweep(path, delta)
                    strokeMark(path, colors.accent, bold)
                    if (abs(delta) > MIN_SWEEP_FOR_HEAD) {
                        drawSweepArrowHead(path, ring, delta, colors.accent)
                    }
                }
            }
        }

        // Only visibility affects composition. Camera motion just redraws the ring
        // and repositions the badges. A hidden badge also leaves the accessibility tree.
        val showBadges = (showRotation || showScale) && !overlaySize.isEmpty() && anchors.hasRing
        if (showRotation && showBadges) {
            RotationBadge(
                state = state,
                colors = colors,
                // From the left in every language: the ring is where the object is.
                modifier = Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset {
                    val ring = anchors.baseInCanvas(overlaySize) ?: return@absoluteOffset IntOffset.Zero
                    IntOffset(
                        ring.center.x.roundToInt(),
                        (ring.bottom + BADGE_GAP.toPx()).roundToInt(),
                    )
                },
            )
        }

        if (showScale && showBadges && anchors.hasTop) {
            val atLimit = state.scaleLimit != null
            // Composed only while the pinch lasts, so each pinch starts from no announced step.
            val announced = remember { AnnouncedStep() }
            FeedbackBadge(
                text = "${state.scalePercent.roundToInt()} %",
                description = stringResource(
                    R.string.sceneview_editing_scale_description,
                    announced.update(
                        scaleAnnouncementPercent(state.scalePercent, atLimit, announced.value),
                    ),
                ),
                textColor = if (atLimit) colors.limit else colors.badgeText,
                background = colors.badgeBackground,
                border = if (atLimit) colors.limit else colors.badgeBorder,
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        val ring = anchors.baseInCanvas(overlaySize) ?: return@absoluteOffset IntOffset.Zero
                        val badgeTop = anchors.topInCanvas(overlaySize) ?: return@absoluteOffset IntOffset.Zero
                        IntOffset(
                            badgeTop.x.roundToInt(),
                            (minOf(badgeTop.y, ring.top) - BADGE_GAP.toPx()).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        scaleX = badgeBounce.value
                        scaleY = badgeBounce.value
                    },
            )
        }

        EditingEndAnnouncement(state = state)
    }
}

/**
 * The signed rotation-delta badge, composed only while a rotate gesture is active.
 *
 * A selected node at rest gets its ring alone: an angle under a model nobody is turning
 * reads as noise and, as a polite live region, would be announced whenever the app
 * rotates the node. Leaving the composition when the twist ends removes the badge and
 * its live region together.
 */
@Composable
internal fun RotationBadge(
    state: NodeEditingFeedbackState,
    colors: NodeEditingOverlayColors,
    modifier: Modifier = Modifier,
) {
    if (NodeEditingKind.Rotate !in state.activeKinds) return
    // Left behind with the badge when the twist ends: each twist starts from no announced step.
    val announced = remember { AnnouncedStep() }
    FeedbackBadge(
        text = rotationBadgeText(state.rotationDeltaDegrees),
        description = stringResource(
            R.string.sceneview_editing_rotation_description,
            signedDegrees(
                announced.update(
                    rotationAnnouncementDegrees(state.rotationDeltaDegrees, announced.value),
                ),
            ),
        ),
        textColor = colors.badgeText,
        background = colors.badgeBackground,
        border = colors.badgeBorder,
        modifier = modifier,
    )
}

/**
 * The live angle: the signed delta since the twist began, never the absolute heading, so
 * it stays continuous across the heading's ±180° seam and each new twist starts at `0°`.
 */
internal fun rotationBadgeText(deltaDegrees: Float): String =
    "${signedDegrees(deltaDegrees.roundToInt())}°"

private fun signedDegrees(angle: Int): String = "${if (angle > 0) "+" else ""}$angle"

/*
 * The badges are polite live regions: every change of their content description is queued
 * for TalkBack. The visible text follows the gesture degree by degree, but the description
 * only moves in coarse steps, with hysteresis, so a twist or a pinch is announced a handful
 * of times rather than once per degree or percent, and a value held on a step boundary does
 * not flip back and forth. [EditingEndAnnouncement] then speaks the exact value once.
 */

/**
 * The last step a badge announced, kept across recompositions of that badge.
 *
 * Written from composition: [update] stores what the description shows, and recomposing with
 * the same input gives the same step, so a discarded or repeated composition changes nothing.
 */
internal class AnnouncedStep {
    var value: Int? = null
        private set

    fun update(step: Int): Int = step.also { value = it }
}

/**
 * The rotation the badge announces: the live delta truncated toward zero to a multiple of
 * [ROTATION_ANNOUNCE_STEP_DEGREES], i.e. the last step the twist has fully crossed. Given the
 * [previous] announcement, it only moves once the delta is [ANNOUNCE_HYSTERESIS] past a step.
 */
internal fun rotationAnnouncementDegrees(deltaDegrees: Float, previous: Int? = null): Int =
    steppedAnnouncement(
        value = deltaDegrees.roundToInt(),
        previous = previous,
        origin = 0,
        step = ROTATION_ANNOUNCE_STEP_DEGREES,
    )

/**
 * The scale the badge announces: the last [SCALE_ANNOUNCE_STEP_PERCENT] step the pinch has
 * fully crossed away from `100 %` (so `97 %` still reads `100`, `89 %` reads `90`), or the
 * exact value when the pinch presses against a limit. Rejected updates can happen near a
 * limit too, so exact limit-band values also need [ANNOUNCE_HYSTERESIS] of movement from
 * [previous]. Away from a limit, that margin applies at each step, including on the way off
 * a limit. The end announcement always gives the exact final value.
 */
internal fun scaleAnnouncementPercent(percent: Float, atLimit: Boolean, previous: Int? = null): Int {
    val exact = percent.roundToInt()
    if (atLimit) {
        return if (previous == null || abs(percent - previous) >= ANNOUNCE_HYSTERESIS) exact else previous
    }
    return steppedAnnouncement(
        value = exact,
        previous = previous,
        origin = BASELINE_PERCENT,
        step = SCALE_ANNOUNCE_STEP_PERCENT,
    )
}

/**
 * [value] truncated toward [origin] to a multiple of [step], with hysteresis around
 * [previous]: the announcement stays on [previous] until [value] has left its step by about
 * [margin], in either direction. [previous] need not be a step itself (an
 * exact scale limit): it holds while [value] stays in the step that contains it.
 */
internal fun steppedAnnouncement(
    value: Int,
    previous: Int?,
    origin: Int,
    step: Int,
    margin: Int = ANNOUNCE_HYSTERESIS,
): Int {
    // Integer division truncates toward zero, i.e. toward the origin.
    fun stepOf(v: Int) = origin + (v - origin) / step * step
    if (previous == null) return stepOf(value)
    val home = stepOf(previous)
    if (stepOf(value) == home) return previous
    // Pull the value back toward the last announcement by the margin: only a value that is
    // still outside the announced step after that has really left it.
    val pulled = if (previous > value) value + margin else value - margin
    val step2 = stepOf(pulled)
    return if (step2 == home) previous else step2
}

/**
 * Speaks the exact final value once, when a twist or a pinch ends.
 *
 * The badges announce coarse steps and leave with their gesture, so the last thing heard
 * would otherwise be a step behind the result (a 44° twist ending on "+30"). This node stays
 * composed with the overlay: it has no description at rest, takes the exact value of the
 * gestures that just ended, and drops it after three seconds or on the next gesture.
 * Keeping the live region exposed briefly lets TalkBack announce it without leaving stale
 * text. An application rotating or scaling the node at rest is never announced.
 */
@Composable
internal fun EditingEndAnnouncement(state: NodeEditingFeedbackState, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    var announcement by remember(state) { mutableStateOf<String?>(null) }
    val handledEnds = remember(state) { mutableMapOf<NodeEditingKind, NodeEditingFeedbackState.EndValue>() }
    val ends = state.endValues
    LaunchedEffect(state, resources, ends, state.gestureStarts) {
        // Prefer newly captured ends over a begin from the same MotionEvent.
        val parts = ends.values.filter { it !== handledEnds[it.kind] }.mapNotNull { end ->
            handledEnds[end.kind] = end
            when (end.kind) {
                NodeEditingKind.Rotate -> resources.getString(
                    R.string.sceneview_editing_rotation_description,
                    signedDegrees(end.value.roundToInt()),
                )
                NodeEditingKind.Scale -> resources.getString(
                    R.string.sceneview_editing_scale_description,
                    end.value.roundToInt(),
                )
                NodeEditingKind.Move -> null
            }
        }
        announcement = parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
    LaunchedEffect(announcement, ends) {
        if (announcement != null) {
            delay(END_ANNOUNCEMENT_MILLIS)
            announcement = null
        }
    }
    // 1 dp rather than 0: a node without bounds may be left out of the accessibility tree.
    Box(
        modifier = modifier
            .size(1.dp)
            .clearAndSetSemantics {
                announcement?.let { contentDescription = it }
                liveRegion = LiveRegionMode.Polite
            },
    )
}

/** Dark scrim pill with a hairline border — centered horizontally on its offset. */
@Composable
private fun FeedbackBadge(
    text: String,
    description: String,
    textColor: Color,
    background: Color,
    border: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        BasicText(
            text = text,
            style = TextStyle(
                color = textColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            modifier = Modifier
                .layout { measurable, constraints ->
                    val pill = measurable.measure(constraints)
                    layout(pill.width, pill.height) { pill.place(-pill.width / 2, -pill.height / 2) }
                }
                .background(background, RoundedCornerShape(50))
                .border(1.dp, border, RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clearAndSetSemantics {
                    contentDescription = description
                    liveRegion = LiveRegionMode.Polite
                },
        )
    }
}

/** One camera read per frame, shared by every point on the ring and both badges. */
internal class NodeScreenAnchors {
    private var base by mutableStateOf<ProjectedRing?>(null)
    private var top by mutableStateOf<Offset?>(null)
    private val boundsScratch = ContentBoundsScratch()

    val hasRing by derivedStateOf { base?.isDrawable == true }
    val hasTop by derivedStateOf { top != null }

    fun update(node: Node, view: View) {
        // The overlay can outlive the node or its model by a frame. Never read a released
        // transform, even if the view still has a camera.
        val alive = !node.isDestroyed && !(node is ModelNode && node.isModelDestroyed)
        val camera = if (alive) view.camera else null
        if (camera == null) {
            base = null
            top = null
            return
        }
        val viewport = ClippedViewports.get(view) ?: view.viewport.let {
            ViewportCoordinates(it.width, it.height, 0, 0, it.width, it.height)
        }
        val (center, halfExtent) = node.localBounds(boundsScratch)
        val clip = camera.renderedCullingProjectionTransform * camera.viewTransform * node.worldTransform
        val middle = clip * Float4(center, 1f)
        val height = clip.y * halfExtent.y
        // Scale the footprint, not the circle. Local scale precedes the gesture's rotation.
        val scale = node.scale
        val radius = hypot(halfExtent.x * scale.x, halfExtent.z * scale.z)
        base = if (scale.x == 0f || scale.z == 0f) null else projectRing(
            middle - height, clip.x * (radius / scale.x), clip.z * (radius / scale.z), viewport,
        )
        top = viewport.project(middle + height)
    }

    fun baseInCanvas(size: Size) = if (size.isEmpty()) null else base?.inCanvas(size)

    fun topInCanvas(size: Size) = if (size.isEmpty()) null else top?.scaledTo(size)
}

/** Clip coordinates to a fraction of the full surface, including any content padding. */
private fun ViewportCoordinates.project(p: Float4): Offset? {
    if (p.w <= 0f || surfaceWidth <= 0 || surfaceHeight <= 0) return null
    return Offset(
        (left + (1f + p.x / p.w) * width * 0.5f) / surfaceWidth,
        (top + (1f - p.y / p.w) * height * 0.5f) / surfaceHeight,
    ).takeIf { it.x.isFinite() && it.y.isFinite() }
}

/**
 * The gesture post-multiplies the pivot's quaternion by a turn about +Y. Its circle is
 * therefore in local XZ, even on a wall. Keep both projected directions and their change
 * in depth. Dropping either turns a diagonal ellipse into an axis-aligned one.
 */
internal fun projectRing(center: Float4, x: Float4, z: Float4, viewport: ViewportCoordinates): ProjectedRing? {
    // The nearest point can lie between the four cardinal points. Leave room for float rounding.
    if (center.w * 0.99999f <= hypot(x.w, z.w)) return null
    val origin = viewport.project(center) ?: return null
    fun axis(v: Float4) = Offset(
        (v.x - center.x * (v.w / center.w)) / center.w * 0.5f * viewport.width / viewport.surfaceWidth,
        (center.y * (v.w / center.w) - v.y) / center.w * 0.5f * viewport.height / viewport.surfaceHeight,
    )
    return ProjectedRing(origin, axis(x), axis(z), Offset(x.w / center.w, z.w / center.w))
}

private fun Offset.scaledTo(size: Size) = Offset(x * size.width, y * size.height)

internal data class ProjectedRing(
    val center: Offset,
    private val xAxis: Offset,
    private val zAxis: Offset,
    private val depth: Offset,
) {
    fun inCanvas(size: Size): ProjectedRing? =
        ProjectedRing(center.scaledTo(size), xAxis.scaledTo(size), zAxis.scaledTo(size), depth)
            .takeIf { it.isDrawable }

    fun point(x: Float, z: Float) =
        center + (xAxis * x + zAxis * z) / (1f + depth.x * x + depth.y * z)

    val radius get() = maxOf(hypot(xAxis.x, zAxis.x), hypot(xAxis.y, zAxis.y))
    val isDrawable get() = radius.let { it.isFinite() && it > 0f }
    val bottom get() = CIRCLE.maxOf { point(it.x, it.y).y }
    val top get() = CIRCLE.minOf { point(it.x, it.y).y }

    // At -Z a positive turn about Y moves toward -X. Project the tangent at that depth.
    fun sweepDirection(delta: Float): Offset? {
        val tangent = xAxis * (1f - depth.y) + zAxis * depth.x
        return (if (delta > 0f) -tangent else tangent).unitOrNull()
    }

    fun trace(path: Path, spread: Float = 1f) {
        path.reset()
        if (depth.getDistance() * spread >= 1f) return
        CIRCLE.forEachIndexed { index, unit ->
            val p = point(unit.x * spread, unit.y * spread)
            if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
    }

    fun sweep(path: Path, degrees: Float) {
        // The current transform already includes the twist. Walk from the current -Z back to
        // its starting direction in the pivot's frame, or the arrow would turn twice.
        path.reset()
        val end = point(0f, -1f)
        path.moveTo(end.x, end.y)
        val turn = degrees.coerceIn(-360f, 360f)
        val sign = if (turn < 0f) -1f else 1f
        for (i in 1 until CIRCLE.size) {
            if (i * 360f >= abs(turn) * CIRCLE.size) break
            val p = point(sign * CIRCLE[i].x, CIRCLE[i].y)
            path.lineTo(p.x, p.y)
        }
        val a = turn * PI.toFloat() / 180f
        val start = point(sin(a), -cos(a))
        path.lineTo(start.x, start.y)
    }
}

// One set of unit directions for all frames. Projecting one needs no JNI, trig or allocation.
private const val RING_SEGMENTS = 96
private val CIRCLE = Array(RING_SEGMENTS) { i ->
    val angle = (2 * PI * i / RING_SEGMENTS).toFloat()
    Offset(sin(angle), -cos(angle))
}

/**
 * Local-space content bounds, falling back to a small placeholder when there is no content.
 *
 * Runs on every displayed frame, at rest too, so it allocates as little as possible.
 *
 * A node with its own non-empty bounds (the common single [ModelNode]) returns them as is:
 * one box read, no corner loop, no matrix. A node without bounds of its own — a pivot, or a
 * [ModelNode] whose rest-pose box is empty — walks its subtree through the overlay-held
 * [scratch], skipping every model's glTF boxes (see [isGltfNodeOf]) while still walking
 * through glTF anchors to find application-attached descendants.
 *
 * Internal for `NodeEditingOverlayBoundsTest`.
 */
internal fun Node.localBounds(scratch: ContentBoundsScratch): Pair<Float3, Float3> {
    if (isDestroyed || (this is ModelNode && isModelDestroyed)) return defaultBounds()
    ownBoundingBox()?.takeIf { it.isNonEmpty() }?.let { box ->
        val c = box.center
        val e = box.halfExtent
        return Float3(c[0], c[1], c[2]) to Float3(e[0], e[1], e[2])
    }
    return scratch.contentBounds(this) ?: defaultBounds()
}

private fun defaultBounds() = Float3(0f) to Float3(DEFAULT_HALF_EXTENT)

/** The node's own local-space box, read once, or `null` for a node that draws nothing itself. */
private fun Node.ownBoundingBox(): Box? = when (this) {
    is ModelNode -> boundingBox
    is SplatNode -> measuredBox
    is RenderableComponent -> axisAlignedBoundingBox
    else -> null
}

/**
 * `true` for one of [model]'s own glTF nodes, `false` for a node the application attached.
 *
 * A model whose rest-pose box is empty (geometry not ready, or a mesh-less glTF used as a
 * container) is walked like a pivot. Its glTF nodes contribute no boxes, avoiding JNI
 * bounds reads from animated transforms that may be stale, but their application-attached
 * descendants still count.
 */
private fun Node.isGltfNodeOf(model: ModelNode): Boolean =
    this is ModelNode.ChildNode && modelInstance === model.modelInstance

private fun Box.isNonEmpty(): Boolean = halfExtent.let { it[0] > 0f || it[1] > 0f || it[2] > 0f }

/**
 * Union of a pivot's descendant content boxes in the pivot's local space.
 *
 * Box corners are transformed straight into pivot space through the full transform chain:
 * reboxing at intermediate groups would inflate the result even when their rotations cancel
 * out. The union lives in six floats and the chain in one matrix per depth level, both kept
 * across frames by the overlay: beyond each node's own box read, the walk allocates no
 * vector or matrix per corner, per box or per level.
 * Hidden descendants (e.g. the inactive variants under one pivot) are skipped.
 */
internal class ContentBoundsScratch {
    private var minX = 0f
    private var minY = 0f
    private var minZ = 0f
    private var maxX = 0f
    private var maxY = 0f
    private var maxZ = 0f
    private var hasContent = false
    private val chain = ArrayList<Transform>()

    fun contentBounds(pivot: Node): Pair<Float3, Float3>? {
        minX = Float.POSITIVE_INFINITY
        minY = Float.POSITIVE_INFINITY
        minZ = Float.POSITIVE_INFINITY
        maxX = Float.NEGATIVE_INFINITY
        maxY = Float.NEGATIVE_INFINITY
        maxZ = Float.NEGATIVE_INFINITY
        hasContent = false
        // `isVisible` folds in the ancestors: under a hidden pivot every child reads hidden,
        // so only filter when the pivot itself is shown.
        collectChildren(pivot, toPivot = null, depth = 0, skipHidden = pivot.isVisible)
        if (!hasContent) return null
        return Float3((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f) to
            Float3((maxX - minX) * 0.5f, (maxY - minY) * 0.5f, (maxZ - minZ) * 0.5f)
    }

    private fun collectChildren(
        parent: Node,
        toPivot: Transform?,
        depth: Int,
        skipHidden: Boolean,
        model: ModelNode? = parent as? ModelNode,
    ) {
        for (child in parent.childNodes) {
            if (child.isDestroyed || (child is ModelNode && child.isModelDestroyed)) continue
            if (skipHidden && !child.isVisible) continue
            // `child.transform` is the node's cached matrix: read it, never write it.
            val childToPivot = toPivot?.let { multiplyInto(slot(depth), it, child.contentTransform) }
                ?: child.contentTransform
            val box = if (model != null && child.isGltfNodeOf(model)) null else child.ownBoundingBox()
            if (box != null && box.isNonEmpty()) {
                // A node's own bounds take precedence over its children's.
                addBox(box, childToPivot)
            } else {
                collectChildren(child, childToPivot, depth + 1, skipHidden, child as? ModelNode ?: model)
            }
        }
    }

    private fun slot(depth: Int): Transform {
        while (chain.size <= depth) chain += Transform()
        return chain[depth]
    }

    private fun addBox(box: Box, m: Transform) {
        val c = box.center
        val e = box.halfExtent
        for (corner in 0 until 8) {
            val x = if ((corner and 1) == 0) c[0] - e[0] else c[0] + e[0]
            val y = if ((corner and 2) == 0) c[1] - e[1] else c[1] + e[1]
            val z = if ((corner and 4) == 0) c[2] - e[2] else c[2] + e[2]
            val px = m.x.x * x + m.y.x * y + m.z.x * z + m.w.x
            val py = m.x.y * x + m.y.y * y + m.z.y * z + m.w.y
            val pz = m.x.z * x + m.y.z * y + m.z.z * z + m.w.z
            if (px < minX) minX = px
            if (py < minY) minY = py
            if (pz < minZ) minZ = pz
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
            if (pz > maxZ) maxZ = pz
        }
        hasContent = true
    }

    /** `out = a × b` for column-major matrices, in place; [out] must alias neither input. */
    private fun multiplyInto(out: Transform, a: Transform, b: Transform): Transform {
        multiplyColumn(out.x, a, b.x)
        multiplyColumn(out.y, a, b.y)
        multiplyColumn(out.z, a, b.z)
        multiplyColumn(out.w, a, b.w)
        return out
    }

    private fun multiplyColumn(out: Float4, a: Transform, v: Float4) {
        out.x = a.x.x * v.x + a.y.x * v.y + a.z.x * v.z + a.w.x * v.w
        out.y = a.x.y * v.x + a.y.y * v.y + a.z.y * v.z + a.w.y * v.w
        out.z = a.x.z * v.x + a.y.z * v.y + a.z.z * v.z + a.w.z * v.w
        out.w = a.x.w * v.x + a.y.w * v.y + a.z.w * v.z + a.w.w * v.w
    }
}

private fun Offset.unitOrNull(): Offset? = getDistance().takeIf { it > 0.001f }?.let { this / it }

private fun Color.faded(factor: Float) = copy(alpha = alpha * factor)

// A narrow contrasting edge stays visible where the camera image matches the app's tint.
// Draw after projection so a grazing view never squeezes a stroke to zero pixels.
internal fun Color.ringEdge() =
    (if (luminance() > 0.18f) Color.Black else Color.White).copy(alpha = alpha * 0.8f)

private fun DrawScope.strokeMark(path: Path, tint: Color, width: Float, alpha: Float = 1f) {
    val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(path, tint.ringEdge(), style = Stroke(width + 2.dp.toPx(), cap = stroke.cap, join = stroke.join))
    drawPath(path, tint.faded(alpha), style = stroke)
}

private fun DrawScope.drawSweepArrowHead(path: Path, ring: ProjectedRing, delta: Float, color: Color) {
    val end = ring.point(0f, -1f)
    val direction = ring.sweepDirection(delta) ?: return
    val length = (ring.radius * ARROW_HEAD_RATIO).coerceIn(7.dp.toPx(), 14.dp.toPx())
    val tip = end + direction * length
    val side = Offset(-direction.y, direction.x) * (length * ARROW_HEAD_WIDTH)
    path.reset()
    path.moveTo(tip.x, tip.y)
    path.lineTo(end.x + side.x, end.y + side.y)
    path.lineTo(end.x - side.x, end.y - side.y)
    path.close()
    drawPath(path, color.ringEdge(), style = Stroke(2.dp.toPx()))
    drawPath(path, color)
}

internal const val TRACK_ALPHA = 0.82f

private const val DEFAULT_HALF_EXTENT = 0.25f

/** The rotation badge announces the twist in steps of this many degrees. */
internal const val ROTATION_ANNOUNCE_STEP_DEGREES = 15

/** The scale badge announces the pinch in steps of this many percent. */
internal const val SCALE_ANNOUNCE_STEP_PERCENT = 10

/** How far past a step boundary, in degrees or percent, a badge's announcement moves. */
internal const val ANNOUNCE_HYSTERESIS = 2

private const val BASELINE_PERCENT = 100

/** Ground-plane axes — the translate affordance. */
private val AXIS_ANGLES = floatArrayOf(0f, 90f, 180f, 270f)

/** Diagonals — the resize affordance, kept off the axes so the two never read alike. */
private val DIAGONAL_ANGLES = floatArrayOf(45f, 135f, 225f, 315f)

/** Chevron leg length as a fraction of the ring radius. */
private const val CHEVRON_RATIO = 0.20f

/** Gap between the ring and a chevron tip, as a fraction of the chevron size. */
private const val CHEVRON_GAP = 0.45f

/** Rotation arrowhead length as a fraction of the ring radius. */
private const val ARROW_HEAD_RATIO = 0.20f

/** Arrowhead half-base, as a fraction of its length. */
private const val ARROW_HEAD_WIDTH = 0.42f

/** How far the outer armed ring drifts out over one pulse. */
private const val ARMED_RING_SPREAD = 0.16f

/** Below this much twist the arrowhead would overlap the arc's own round cap. */
private const val MIN_SWEEP_FOR_HEAD = 6f

private const val ARMED_PULSE_MILLIS = 900

private val BADGE_GAP = 14.dp

/** Let the polite announcement be spoken, then remove its traversable text. */
private const val END_ANNOUNCEMENT_MILLIS = 3_000L
