package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.os.Handler
import android.util.Log
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.MeasureLabelRank
import io.github.sceneview.demo.demos.internal.MeasureLabelSpot
import io.github.sceneview.demo.demos.internal.MeasureProjectedSpot
import io.github.sceneview.demo.demos.internal.MeasureKeepOut
import io.github.sceneview.demo.demos.internal.measureScreenLabelLayout
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/*
 * Measure's screen, rebuilt on the system Measure apps (QA video 2026-11-29: 5/10, "trop petit",
 * "tout mélangé", "incompréhensible", "copier les apps qui font ça"):
 *
 * - the lines, the points and the lengths are drawn flat over the camera at one size whatever the
 *   distance ([MeasureOverlay]), the length being measured big on its own line;
 * - one big white shutter under the thumb adds a point, a long press ends the line; Undo on its
 *   left, Done (or the annotated capture) on its right — nothing else in the thumb's way;
 * - the modes are camera-app words above it, the measurements a list behind one button.
 *
 * Colours are SceneView's Cobalt over-media tokens (`plans/design-system-2026/da-commune`), kept
 * local to this screen.
 */

/** Cobalt over-media tokens for Measure (DA commune, SceneView dark). */
internal object MeasureInk {
    val accent = Color(0xFF6EA8FF)
    /** SceneView's family Cobalt: the length being measured, the one main action. */
    val cobalt = Color(0xFF1346D1)
    val onAccent = Color(0xFF061A3A)
    val glass = Color(0xCC121419)
    val sheet = Color(0xFF15181E)
    val text = Color(0xFFFFFFFF)
    val textMuted = Color(0xB8FFFFFF)
    val halo = Color(0x52000000)
    val shadow = Color(0x40000000)
    val guide = Color(0xFFF59E0B)
    val shutterInk = Color(0xFF0B0F17)
    val edgeInner = Color(0x5CFFFFFF)
    val edgeOuter = Color(0xBF000000)
    val tabShadow = Shadow(color = Color(0x99000000), offset = Offset(0f, 1f), blurRadius = 6f)

    val liveLabel = TextStyle(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val label = TextStyle(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
}

// ── The flat overlay: lines, points, lengths ─────────────────────────────────────────────────

/** One measured outline drawn flat: its points, joined, looping back when [closed]. */
internal class MeasureOverlayLine(val points: List<Position>, val closed: Boolean)

/** Everything the flat overlay draws this frame, in world space. */
internal class MeasureOverlayScene(
    val lines: List<MeasureOverlayLine>,
    /** The segment following the aim, from the last point to the reticle. */
    val live: Pair<Position, Position>?,
    /** A vertical or level guide the aim snapped to. */
    val guide: Pair<Position, Position>?,
    val labels: List<MeasureLabelSpot>,
    /**
     * The segment a length label measures, by the label's key: its pill goes to the middle of the
     * part of the segment on screen, so a line running off the edge keeps its length in sight.
     */
    val spans: Map<String, Pair<Position, Position>> = emptyMap(),
) {
    val isEmpty: Boolean get() = lines.isEmpty() && live == null && labels.isEmpty()

    companion object {
        val Empty = MeasureOverlayScene(emptyList(), null, null, emptyList())
    }
}

/** The part of the screen segment [a]–[b] inside the rectangle [0, w] x [0, h] (Liang–Barsky). */
internal fun measureClipToView(a: Offset, b: Offset, w: Float, h: Float): Pair<Offset, Offset>? {
    var t0 = 0f
    var t1 = 1f
    val dx = b.x - a.x
    val dy = b.y - a.y
    val p = floatArrayOf(-dx, dx, -dy, dy)
    val q = floatArrayOf(a.x, w - a.x, a.y, h - a.y)
    for (i in 0 until 4) {
        if (p[i] == 0f) {
            if (q[i] < 0f) return null
        } else {
            val t = q[i] / p[i]
            if (p[i] < 0f) {
                if (t > t1) return null
                if (t > t0) t0 = t
            } else {
                if (t < t0) return null
                if (t < t1) t1 = t
            }
        }
    }
    return Offset(a.x + t0 * dx, a.y + t0 * dy) to Offset(a.x + t1 * dx, a.y + t1 * dy)
}

/**
 * Projects world positions through [camera] onto a [width] x [height] view and clips segments at
 * the camera's near plane, so a line running behind the phone is drawn up to the screen's edge.
 */
internal class MeasureProjector(private val camera: CameraNode, private val width: Float, private val height: Float) {
    private val eye: Position = camera.worldPosition
    private val forward: Float3 = camera.worldTransform.let { t ->
        val axis = cross(t.up, t.right)
        if (length(axis) > 1e-6f) normalize(axis) else Float3(0f, 0f, -1f)
    }

    fun depth(p: Position): Float = dot(p - eye, forward)

    fun project(p: Position): Offset? {
        if (depth(p) < NEAR_M) return null
        val v = runCatching { camera.worldToView(p) }.getOrNull() ?: return null
        if (!v.x.isFinite() || !v.y.isFinite()) return null
        return Offset(v.x * width, (1f - v.y) * height)
    }

    fun segment(a: Position, b: Position): Pair<Offset, Offset>? {
        val da = depth(a)
        val db = depth(b)
        if (da < NEAR_M && db < NEAR_M) return null
        val ca = if (da < NEAR_M) lerp(a, b, (NEAR_M - da) / (db - da)) else a
        val cb = if (db < NEAR_M) lerp(b, a, (NEAR_M - db) / (da - db)) else b
        val pa = project(ca) ?: return null
        val pb = project(cb) ?: return null
        return pa to pb
    }

    private fun lerp(a: Position, b: Position, t: Float) =
        Position(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

    private companion object {
        const val NEAR_M = 0.06f
    }
}

/**
 * Draws [scene] through [projector]: white lines with a dark halo so they hold on a white wall,
 * white beads at the points, the length being measured in a big Cobalt pill and every settled
 * length in a smoked pill, laid out so none covers another.
 */
internal fun DrawScope.drawMeasureOverlay(
    scene: MeasureOverlayScene,
    projector: MeasureProjector,
    textMeasurer: TextMeasurer,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
) {
    val bandTop = safeTop
    val bandBottom = size.height - safeBottom
    // Under the header, never over it or the status bar.
    clipRect(top = (safeTop - 24.dp.toPx()).coerceAtLeast(0f)) { drawMeasureOverlayClipped(scene, projector, textMeasurer, bandTop, bandBottom) }
}

private fun DrawScope.drawMeasureOverlayClipped(
    scene: MeasureOverlayScene,
    projector: MeasureProjector,
    textMeasurer: TextMeasurer,
    bandTop: Float,
    bandBottom: Float,
) {
    val line = 3.dp.toPx()
    val bead = 5.dp.toPx()
    // A soft shade under every stroke so it reads on a white wall, not a black outline.
    val haloColor = MeasureInk.shadow

    fun stroke(a: Offset, b: Offset, color: Color, width: Float, dashed: Boolean = false) {
        drawLine(haloColor, a, b, strokeWidth = width + 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(
            color, a, b, strokeWidth = width, cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())) else null,
        )
    }

    scene.guide?.let { (a, b) -> projector.segment(a, b)?.let { (pa, pb) -> stroke(pa, pb, MeasureInk.text, 1.5.dp.toPx(), dashed = true) } }

    for (l in scene.lines) {
        val pts = l.points
        val count = if (l.closed && pts.size > 2) pts.size else pts.size - 1
        for (i in 0 until count) {
            projector.segment(pts[i], pts[(i + 1) % pts.size])?.let { (pa, pb) -> stroke(pa, pb, MeasureInk.text, line) }
        }
    }
    scene.live?.let { (a, b) ->
        // The length being measured is Cobalt; the ones already set are white.
        projector.segment(a, b)?.let { (pa, pb) -> stroke(pa, pb, MeasureInk.accent, line + 1.dp.toPx()) }
    }
    for (l in scene.lines) {
        for (p in l.points) {
            projector.project(p)?.let {
                drawCircle(haloColor, radius = bead + 2.dp.toPx(), center = it)
                drawCircle(MeasureInk.text, radius = bead, center = it)
            }
        }
    }
    scene.live?.let { (_, b) ->
        projector.project(b)?.let {
            drawCircle(haloColor, radius = bead + 2.dp.toPx(), center = it)
            drawCircle(MeasureInk.accent, radius = bead, center = it)
        }
    }

    // Lengths: measured once each, laid out on screen, then drawn.
    val padH = 12.dp.toPx()
    val padV = 6.dp.toPx()
    val measured = scene.labels.mapNotNull { spot ->
        val span = scene.spans[spot.key]
        val anchor = if (span != null) {
            val (pa, pb) = projector.segment(span.first, span.second) ?: return@mapNotNull null
            val margin = 24.dp.toPx()
            val shift = Offset(0f, bandTop)
            val (va, vb) = measureClipToView(pa - shift, pb - shift, size.width, bandBottom - bandTop) ?: return@mapNotNull null
            val mid = Offset((va.x + vb.x) / 2f, (va.y + vb.y) / 2f) + shift
            // Kept clear of the very edge so the pill fits.
            Offset(mid.x.coerceIn(margin, size.width - margin), mid.y.coerceIn(bandTop + margin, bandBottom - margin))
        } else {
            projector.project(spot.anchor) ?: return@mapNotNull null
        }
        val live = spot.rank == MeasureLabelRank.Live
        val layout = textMeasurer.measure(spot.text, if (live) MeasureInk.liveLabel else MeasureInk.label)
        val w = layout.size.width + padH * 2
        val h = layout.size.height + padV * 2
        // The live pill sits just above its line, not on the reticle.
        val y = if (live) anchor.y - h * 0.9f else anchor.y
        Triple(MeasureProjectedSpot(spot, anchor.x, y, w, h), layout, anchor)
    }
    // The reticle sits at the centre of the view; nothing may hide where the point goes.
    val reticle = MeasureKeepOut(size.width / 2f, size.height / 2f, RETICLE_KEEP_OUT.toPx(), RETICLE_KEEP_OUT.toPx())
    val placed = measureScreenLabelLayout(measured.map { it.first }, size.width, size.height, 6.dp.toPx(), bandTop, bandBottom, reticle)
    val byKey = measured.associateBy { it.first.spot.key }
    for (label in placed) {
        val (_, layout, anchor) = byKey[label.spot.key] ?: continue
        val live = label.spot.rank == MeasureLabelRank.Live
        val area = label.spot.rank == MeasureLabelRank.Area
        val topLeft = Offset(label.x - label.width / 2f, label.y - label.height / 2f)
        val radius = CornerRadius(label.height / 2f)
        if (label.leader && !live) {
            drawLine(MeasureInk.text.copy(alpha = 0.8f), anchor, Offset(label.x, label.y), strokeWidth = 1.5.dp.toPx())
        }
        // One grammar for every length, as Apple Mesure has it: a white pill, dark figures, a soft
        // shadow; the one being measured is bigger and Cobalt, like its line.
        drawRoundRect(
            MeasureInk.shadow, topLeft + Offset(0f, 1.5.dp.toPx()),
            Size(label.width, label.height), radius,
        )
        drawRoundRect(color = if (live) MeasureInk.accent else MeasureInk.text, topLeft = topLeft, size = Size(label.width, label.height), cornerRadius = radius)
        if (area) {
            drawRoundRect(MeasureInk.accent, topLeft, Size(label.width, label.height), radius, style = Stroke(2.dp.toPx()))
        }
        drawText(
            layout,
            color = if (live) MeasureInk.onAccent else MeasureInk.shutterInk,
            topLeft = Offset(topLeft.x + padH, topLeft.y + padV),
        )
    }
}

/**
 * The card at the foot of a shared photo: what was measured and its number, the way the list
 * shows it, so the picture says the total on its own (Gemini review, 2026-11-29).
 */
internal fun DrawScope.drawMeasureCaption(row: MeasureListRow, textMeasurer: TextMeasurer) {
    val pad = 18.dp.toPx()
    val gap = 16.dp.toPx()
    val maxW = size.width - 2 * pad
    val value = textMeasurer.measure(
        row.value,
        TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    )
    val leftMax = (maxW - 2 * pad - gap - value.size.width).toInt().coerceAtLeast(1)
    val small = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
    val kind = textMeasurer.measure(
        row.kind, small.copy(fontWeight = FontWeight.SemiBold),
        overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = leftMax),
    )
    val details = row.details?.let {
        textMeasurer.measure(it, small, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = leftMax))
    }
    val leftW = maxOf(kind.size.width, details?.size?.width ?: 0).toFloat()
    val leftH = kind.size.height + (details?.size?.height ?: 0).toFloat()
    val w = (2 * pad + leftW + gap + value.size.width).coerceAtMost(maxW)
    val h = 2 * pad * 0.8f + maxOf(value.size.height.toFloat(), leftH)
    val topLeft = Offset((size.width - w) / 2f, size.height - h - 40.dp.toPx())
    val radius = CornerRadius(22.dp.toPx())
    drawRoundRect(MeasureInk.shadow, topLeft + Offset(0f, 3.dp.toPx()), Size(w, h), radius)
    drawRoundRect(MeasureInk.sheet.copy(alpha = 0.94f), topLeft, Size(w, h), radius)
    val leftTop = topLeft.y + (h - leftH) / 2f
    drawText(kind, color = MeasureInk.accent, topLeft = Offset(topLeft.x + pad, leftTop))
    details?.let { drawText(it, color = MeasureInk.textMuted, topLeft = Offset(topLeft.x + pad, leftTop + kind.size.height)) }
    drawText(
        value, color = MeasureInk.text,
        topLeft = Offset(topLeft.x + w - pad - value.size.width, topLeft.y + (h - value.size.height) / 2f),
    )
}

/**
 * The overlay as a layer of the screen: redrawn on every camera frame ([frame] changes), without
 * recomposing anything around it.
 */
@Composable
internal fun MeasureOverlay(
    scene: MeasureOverlayScene,
    camera: CameraNode,
    frame: State<Long>,
    textMeasurer: TextMeasurer,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        frame.value
        if (scene.isEmpty) return@Canvas
        // Lengths stay out of the header and the thumb's controls.
        drawMeasureOverlay(
            scene, MeasureProjector(camera, size.width, size.height), textMeasurer,
            safeTop = LABEL_SAFE_TOP.toPx(), safeBottom = LABEL_SAFE_BOTTOM.toPx(),
        )
    }
}

private val LABEL_SAFE_TOP = 132.dp
private val RETICLE_KEEP_OUT = 40.dp
private val LABEL_SAFE_BOTTOM = 300.dp

// ── The centre reticle ───────────────────────────────────────────────────────────────────────

internal enum class MeasureCrosshairState { Searching, Surface, Locked, Guide, Raising, Refused }

/**
 * The centre of the screen, where the point goes. Searching, a dashed ring turns slowly: there
 * is no surface under it yet. On a surface the ring is the one lying on it in 3D
 * ([MeasureSurfaceLayer]): here only a sharp dot marks the exact spot, white, Cobalt once it
 * locks. Raising a wall, a level line. A chip under it names the lock or why a tap would fail.
 */
@Composable
internal fun MeasureCrosshair(
    state: MeasureCrosshairState,
    @StringRes chip: Int?,
    @StringRes description: Int,
    modifier: Modifier = Modifier,
) {
    val spin = rememberInfiniteTransition(label = "measure-search")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val dot by animateFloatAsState(
        targetValue = when (state) {
            MeasureCrosshairState.Locked, MeasureCrosshairState.Guide -> 1.35f
            MeasureCrosshairState.Searching -> 0.7f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "dot",
    )
    val desc = stringResource(description)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(72.dp).semantics { contentDescription = desc }) {
            val c = center
            val color = when (state) {
                MeasureCrosshairState.Locked -> MeasureInk.accent
                MeasureCrosshairState.Refused -> MeasureInk.guide
                else -> MeasureInk.text
            }
            when (state) {
                MeasureCrosshairState.Searching -> rotate(angle) {
                    val r = size.minDimension / 2f - 4.dp.toPx()
                    drawCircle(MeasureInk.halo, r, c, style = Stroke(4.dp.toPx()))
                    drawCircle(
                        MeasureInk.text.copy(alpha = 0.85f), r, c,
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx()))),
                    )
                }
                MeasureCrosshairState.Raising -> {
                    val arm = 26.dp.toPx()
                    drawLine(MeasureInk.halo, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 5.dp.toPx(), StrokeCap.Round)
                    drawLine(MeasureInk.text, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 2.5.dp.toPx(), StrokeCap.Round)
                }
                else -> Unit
            }
            drawCircle(MeasureInk.halo, (4.5.dp.toPx() + 2.dp.toPx()) * dot, c)
            drawCircle(color, 4.5.dp.toPx() * dot, c)
        }
        AnimatedVisibility(
            visible = chip != null,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f),
            // Under the coaching overlay's own "Surface found" note, not on it.
            modifier = Modifier.offset(y = 96.dp),
        ) {
            val last = remember { intArrayOf(R.string.demo_ar_measure_snap_point) }
            if (chip != null) last[0] = chip
            GlassPill {
                Text(
                    text = stringResource(last[0]),
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = if (state == MeasureCrosshairState.Refused) MeasureInk.guide else MeasureInk.text,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
internal fun GlassPill(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .overMediaEdge(CircleShape, ring = MeasureInk.edgeInner, halo = MeasureInk.edgeOuter)
            .clip(CircleShape)
            .background(MeasureInk.glass),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

// ── The thumb's controls ─────────────────────────────────────────────────────────────────────

/**
 * The shutter that measures: an 80 dp white disc, as Google Measure and Apple Mesure have it.
 * Tap adds a point; [onLongClick] (a long press) ends the line. Dimmed while a tap would be
 * refused — the tap still answers, with the reason under the reticle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MeasureShutter(
    icon: ImageVector,
    label: String,
    refused: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.9f, stiffness = 1200f), label = "press")
    val alpha = if (refused) 0.5f else 1f
    Box(
        modifier = modifier
            .size(84.dp)
            .scale(scale)
            .testTag(MEASURE_ADD_TAG)
            .semantics { contentDescription = label; role = Role.Button }
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(MeasureInk.halo, size.minDimension / 2f)
            drawCircle(MeasureInk.text.copy(alpha = alpha), size.minDimension / 2f - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
            drawCircle(MeasureInk.text.copy(alpha = alpha), size.minDimension / 2f - 9.dp.toPx())
        }
        Icon(icon, contentDescription = null, tint = MeasureInk.shutterInk.copy(alpha = alpha), modifier = Modifier.size(36.dp))
    }
}

/** A 56 dp round glass control beside the shutter, its name under it. */
@Composable
internal fun MeasureSideButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    tag: String? = null,
) {
    val alpha = if (enabled) 1f else 0.42f
    Column(
        modifier = modifier
            .widthIn(min = 72.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick, indication = null, interactionSource = remember { MutableInteractionSource() }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .overMediaEdge(CircleShape, ring = MeasureInk.edgeInner, halo = MeasureInk.edgeOuter)
                .clip(CircleShape)
                .background(MeasureInk.glass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null,
                tint = (if (accent && enabled) MeasureInk.accent else MeasureInk.text).copy(alpha = alpha),
                modifier = Modifier.size(if (accent) 30.dp else 26.dp),
            )
        }
        Text(
            text = label,
            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, shadow = MeasureInk.tabShadow),
            color = MeasureInk.text.copy(alpha = alpha),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * The modes as a camera app writes them: plain words over the image, the current one white and
 * marked by a Cobalt dot, the others dimmed. One tap switches.
 */
@Composable
internal fun <T> MeasureModeTabs(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    tag: (T) -> String,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { option ->
            val on = option == selected
            Column(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(tag(option))
                    .semantics { this.selected = on; role = Role.Tab }
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onSelect(option) }
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = label(option).uppercase(),
                    style = TextStyle(
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        shadow = MeasureInk.tabShadow,
                    ),
                    color = if (on) MeasureInk.text else MeasureInk.textMuted,
                )
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (on) MeasureInk.accent else Color.Transparent),
                )
            }
        }
    }
}

/** A contextual action above the controls: a glass pill with its icon and its name. */
@Composable
internal fun MeasureChip(icon: ImageVector, label: String, onClick: () -> Unit, selected: Boolean = false, dimmed: Boolean = false) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .overMediaEdge(CircleShape, ring = MeasureInk.edgeInner, halo = MeasureInk.edgeOuter)
            .clip(CircleShape)
            .background(if (selected) MeasureInk.accent else MeasureInk.glass)
            .semantics(mergeDescendants = true) { role = Role.Button; this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = (if (selected) MeasureInk.onAccent else MeasureInk.text).copy(alpha = if (dimmed) 0.5f else 1f)
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** The measurements button: a ruler and how many there are. */
@Composable
internal fun MeasureListButton(count: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(44.dp)
            .testTag(MEASURE_LIST_TAG)
            .overMediaEdge(CircleShape, ring = MeasureInk.edgeInner, halo = MeasureInk.edgeOuter)
            .clip(CircleShape)
            .background(MeasureInk.glass)
            .semantics(mergeDescendants = true) { contentDescription = "$label, $count"; role = Role.Button }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Straighten, contentDescription = null, tint = MeasureInk.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = count.toString(),
            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = MeasureInk.text,
        )
    }
}

/** One row of the measurements list. */
internal class MeasureListRow(val kind: String, val value: String, val details: String?)

/**
 * The measurements, the way Apple Mesure's history lists them: what each one is, its number big,
 * its other numbers under it; the units for the whole screen; Share sends them all as text and
 * Clear all starts over. Slides over the camera from the bottom; the camera runs on behind it.
 */
@Composable
internal fun MeasureListSheet(
    visible: Boolean,
    rows: List<MeasureListRow>,
    metric: Boolean,
    onMetric: (Boolean) -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(180)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onClose),
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 420f)) { it } + fadeIn(tween(150)),
        exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(150)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .clip(shape)
                    // Opaque: the mode words and buttons under it showed through the glass.
                    .background(MeasureInk.sheet)
                    .testTag(MEASURE_LIST_SHEET_TAG)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MeasureInk.edgeInner),
                )
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.demo_ar_measure_list_title),
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = MeasureInk.text,
                        modifier = Modifier.weight(1f),
                    )
                    UnitSwitch(metric = metric, onMetric = onMetric)
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0x1FFFFFFF))
                            .semantics { role = Role.Button }
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.demo_ar_measure_list_close), tint = MeasureInk.text)
                    }
                }
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    if (rows.isEmpty()) {
                        Text(
                            text = stringResource(R.string.demo_ar_measure_list_empty),
                            style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
                            color = MeasureInk.textMuted,
                            modifier = Modifier.padding(vertical = 20.dp),
                        )
                    }
                    rows.forEachIndexed { i, row ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {},
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(Color(0x1FFFFFFF)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${i + 1}",
                                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                    color = MeasureInk.text,
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(row.kind, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = MeasureInk.textMuted)
                                row.details?.let {
                                    Text(it, style = TextStyle(fontSize = 13.sp, fontFeatureSettings = "tnum"), color = MeasureInk.textMuted)
                                }
                            }
                            Text(
                                row.value,
                                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", textAlign = TextAlign.End),
                                color = MeasureInk.text,
                            )
                        }
                        if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1FFFFFFF)))
                    }
                }
                // Share leads; Clear all, which loses everything, stays a quiet word beside it.
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SheetButton(Icons.Rounded.DeleteSweep, stringResource(R.string.demo_ar_measure_list_clear), primary = false, enabled = rows.isNotEmpty(), onClick = onClear, modifier = Modifier)
                    SheetButton(Icons.Rounded.Share, stringResource(R.string.demo_ar_measure_action_share), primary = true, enabled = rows.isNotEmpty(), onClick = onShare, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun UnitSwitch(metric: Boolean, onMetric: (Boolean) -> Unit) {
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(true to "m", false to "ft").forEach { (isMetric, text) ->
            val on = isMetric == metric
            Box(
                Modifier
                    .fillMaxHeightCompat()
                    .clip(CircleShape)
                    .background(if (on) MeasureInk.text else Color.Transparent)
                    .testTag(if (isMetric) "measure_units_metric" else "measure_units_imperial")
                    .semantics { selected = on; role = Role.Tab }
                    .clickable { onMetric(isMetric) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = if (on) MeasureInk.shutterInk else MeasureInk.text)
            }
        }
    }
}

private fun Modifier.fillMaxHeightCompat(): Modifier = this.then(Modifier.height(30.dp))

@Composable
private fun SheetButton(icon: ImageVector, label: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val bg = when {
        !enabled && primary -> Color(0x14FFFFFF)
        primary -> MeasureInk.cobalt
        else -> Color.Transparent
    }
    val ink = when {
        !enabled -> MeasureInk.textMuted
        primary -> MeasureInk.text
        else -> MeasureInk.textMuted
    }
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(bg)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** The icons the thumb's row uses, named for the screen. */
internal object MeasureIcons {
    val add = Icons.Rounded.Add
    val done = Icons.Rounded.Check
    val undo = Icons.AutoMirrored.Rounded.Undo
}

internal const val MEASURE_ADD_TAG = "measure_add"
internal const val MEASURE_LIST_TAG = "measure_list"
internal const val MEASURE_LIST_SHEET_TAG = "measure_list_sheet"
internal const val MEASURE_CAPTURE_TAG = "measure_capture"
internal const val MEASURE_UNDO_TAG = "measure_undo"
internal const val MEASURE_DONE_TAG = "measure_done"

// ── The annotated capture ────────────────────────────────────────────────────────────────────

/**
 * The camera image with the measurements drawn on it, as Apple Mesure's capture: the AR surface
 * read back by `PixelCopy` (camera and 3D, no chrome), then [overlay] drawn over it at the
 * screen's density. `null` when the surface cannot be read.
 */
internal suspend fun captureMeasureImage(
    root: View,
    density: Density,
    overlay: DrawScope.() -> Unit,
): Bitmap? {
    val surface = root.findMeasureRenderView() ?: return null
    if (surface.width <= 0 || surface.height <= 0) return null
    val bitmap: Bitmap = when (surface) {
        is TextureView -> surface.bitmap ?: return null
        is SurfaceView -> copySurface(surface) ?: return null
        else -> return null
    }
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap())
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
        overlay()
    }
    return bitmap
}

private fun View.findMeasureRenderView(): View? {
    if (this is SurfaceView || this is TextureView) return this
    val group = this as? android.view.ViewGroup ?: return null
    for (i in 0 until group.childCount) group.getChildAt(i).findMeasureRenderView()?.let { return it }
    return null
}

private suspend fun copySurface(view: SurfaceView): Bitmap? {
    if (!view.holder.surface.isValid) return null
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(view, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) continuation.resume(bitmap) else {
                    bitmap.recycle()
                    continuation.resume(null)
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: IllegalArgumentException) {
            Log.w("MeasureCapture", "PixelCopy refused the surface", e)
            bitmap.recycle()
            continuation.resume(null)
        }
    }
}
