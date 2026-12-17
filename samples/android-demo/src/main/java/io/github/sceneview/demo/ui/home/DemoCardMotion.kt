package io.github.sceneview.demo.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.theme.LocalMotionEnabled
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Targeted, zero-scroll-cost GPU motion for at most three catalogue cards (#5759).
 *
 * Every other card stays completely static so the catalogue keeps a calm editorial rhythm
 * and holds 60 fps during scrolling on low-end hardware (Pixel 4a).
 */
internal enum class DemoCardMotionKind {
    /** Discreet luminous point travelling along the camera trajectory spline in Canvas. */
    CameraPathSpline,

    /** Very slow orbital drift via GPU graphicsLayer scale, translation and rotation. */
    CosmosOrbitalDrift,

    /** Subtle wingbeat levitation and soft chronophotographic shimmer sweep in Compose GPU. */
    AnimationWingbeat,
}

/** The exact three cards allowed to animate in the catalogue (art direction cap: 3). */
internal val ANIMATED_CARD_MOTIONS: Map<String, DemoCardMotionKind> = mapOf(
    "camera-path" to DemoCardMotionKind.CameraPathSpline,
    "cosmos" to DemoCardMotionKind.CosmosOrbitalDrift,
    "animation-physics" to DemoCardMotionKind.AnimationWingbeat,
)

/**
 * Pure gating rule for catalogue card motion:
 * - only the three curated demos animate;
 * - paused automatically while the grid is scrolling;
 * - paused when the card is off-screen or the host lifecycle is not resumed;
 * - disabled when Android system animations are off ([LocalMotionEnabled]) or in QA mode.
 */
internal fun shouldAnimateDemoCard(
    demoId: String,
    motionEnabled: Boolean,
    isVisible: Boolean,
    isScrolling: Boolean,
    isLifecycleResumed: Boolean,
    isQaMode: Boolean = DemoSettings.qaMode,
): Boolean = demoId in ANIMATED_CARD_MOTIONS &&
    motionEnabled &&
    isVisible &&
    !isScrolling &&
    isLifecycleResumed &&
    !isQaMode

/** Tracks whether the current [LocalLifecycleOwner] is at least [Lifecycle.State.RESUMED]. */
@Composable
internal fun rememberLifecycleResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return resumed
}

/**
 * Applies the card's 100% Compose GPU motion when [active] is true and [demoId] is one of the
 * three curated animated cards. Reads the clock exclusively during the draw/layer phase so
 * running animations trigger zero recompositions per frame and zero work while paused.
 */
@Composable
internal fun Modifier.demoCardMotion(
    demoId: String,
    active: Boolean,
): Modifier {
    val kind = ANIMATED_CARD_MOTIONS[demoId] ?: return this
    val motionAllowed = LocalMotionEnabled.current && !DemoSettings.qaMode
    val runMotion = active && motionAllowed
    val elapsedSeconds = remember(demoId) { mutableFloatStateOf(0f) }

    LaunchedEffect(runMotion, motionAllowed) {
        if (!motionAllowed) {
            elapsedSeconds.floatValue = 0f
            return@LaunchedEffect
        }
        if (!runMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSeconds = ((frameNanos - lastNanos) / 1_000_000_000f)
                        .coerceIn(0f, MAX_FRAME_DELTA_SECONDS)
                    elapsedSeconds.floatValue = (elapsedSeconds.floatValue + deltaSeconds) % WRAP_SECONDS
                }
                lastNanos = frameNanos
            }
        }
    }

    return when (kind) {
        DemoCardMotionKind.CosmosOrbitalDrift -> this
            .clipToBounds()
            .cosmosOrbitalLayer(elapsedSeconds, motionAllowed)

        DemoCardMotionKind.CameraPathSpline -> this
            .clipToBounds()
            .cameraPathSplineOverlay(elapsedSeconds, motionAllowed)

        DemoCardMotionKind.AnimationWingbeat -> this
            .clipToBounds()
            .animationWingbeatLayer(elapsedSeconds, motionAllowed)
    }
}

private fun Modifier.cosmosOrbitalLayer(
    elapsedSeconds: MutableFloatState,
    motionAllowed: Boolean,
): Modifier = graphicsLayer {
    if (!motionAllowed) return@graphicsLayer
    val angle = (elapsedSeconds.floatValue / COSMOS_PERIOD_SECONDS) * TWO_PI
    // Subtle overscan (1.045f) prevents any card edge from showing during micro-drift.
    val driftScale = 1.045f + 0.008f * sin(angle * 0.5f)
    scaleX = driftScale
    scaleY = driftScale
    translationX = sin(angle) * 3.5f * density
    translationY = cos(angle * 0.75f) * 2.5f * density
    rotationZ = sin(angle * 0.5f) * 1.1f
}

private fun Modifier.cameraPathSplineOverlay(
    elapsedSeconds: MutableFloatState,
    motionAllowed: Boolean,
): Modifier = drawWithContent {
    drawContent()
    if (!motionAllowed || size.width <= 0f || size.height <= 0f) return@drawWithContent

    val rawT = (elapsedSeconds.floatValue % CAMERA_PATH_PERIOD_SECONDS) / CAMERA_PATH_PERIOD_SECONDS
    val t = smoothstep(rawT)

    // Soft fading comet dots behind the leading spline traveler.
    val trailSteps = 4
    for (i in trailSteps downTo 1) {
        val trailT = (t - i * 0.025f).coerceAtLeast(0f)
        if (trailT <= 0f) continue
        val pos = cameraPathRibbonPoint(size.width, size.height, trailT)
        val fraction = 1f - (i.toFloat() / (trailSteps + 1))
        drawCircle(
            color = SPLINE_ACCENT.copy(alpha = 0.30f * fraction),
            radius = (2.6f + 1.2f * fraction) * density,
            center = pos,
        )
    }

    val head = cameraPathRibbonPoint(size.width, size.height, t)
    val glowRadius = 11f * density
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f),
                SPLINE_ACCENT.copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = head,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = head,
    )
    drawCircle(
        color = Color.White,
        radius = 3.2f * density,
        center = head,
    )
}

private fun Modifier.animationWingbeatLayer(
    elapsedSeconds: MutableFloatState,
    motionAllowed: Boolean,
): Modifier = this
    .graphicsLayer {
        if (!motionAllowed) return@graphicsLayer
        val cycle = (elapsedSeconds.floatValue / WINGBEAT_PERIOD_SECONDS) * TWO_PI
        val lift = sin(cycle)
        val breathScale = 1.035f + 0.014f * lift
        scaleX = breathScale
        scaleY = breathScale
        translationY = -lift * 2.5f * density
        rotationZ = sin(cycle * 0.5f) * 0.9f
    }
    .drawWithContent {
        drawContent()
        if (!motionAllowed || size.width <= 0f || size.height <= 0f) return@drawWithContent
        val progress = (elapsedSeconds.floatValue % WINGBEAT_PERIOD_SECONDS) / WINGBEAT_PERIOD_SECONDS
        // Subtle warm chronophotographic shimmer gliding diagonally across the frame.
        val sweepX = size.width * (-0.3f + progress * 1.6f)
        val band = size.width * 0.28f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    WINGBEAT_SHIMMER.copy(alpha = 0.11f),
                    Color.Transparent,
                ),
                start = Offset(sweepX - band, 0f),
                end = Offset(sweepX + band, size.height),
            ),
        )
    }

/**
 * Two-segment cubic Bézier tracing the luminous flight ribbon rendered in `preview_camera_path_*`
 * (sweeping from the lower-right foreground around the left arc behind the quadcopter toward the
 * upper-right skyline).
 */
internal fun cameraPathRibbonPoint(width: Float, height: Float, t: Float): Offset {
    val clamped = t.coerceIn(0f, 1f)
    return if (clamped < 0.5f) {
        val u = clamped * 2f
        cubicBezier(
            p0 = Offset(width * 0.76f, height * 0.95f),
            p1 = Offset(width * 0.16f, height * 0.86f),
            p2 = Offset(width * 0.08f, height * 0.54f),
            p3 = Offset(width * 0.44f, height * 0.46f),
            t = u,
        )
    } else {
        val u = (clamped - 0.5f) * 2f
        cubicBezier(
            p0 = Offset(width * 0.44f, height * 0.46f),
            p1 = Offset(width * 0.78f, height * 0.38f),
            p2 = Offset(width * 0.92f, height * 0.22f),
            p3 = Offset(width * 0.50f, height * 0.14f),
            t = u,
        )
    }
}

/** Evaluates a cubic Bézier curve at parameter [t] in `[0, 1]`. */
internal fun cubicBezier(p0: Offset, p1: Offset, p2: Offset, p3: Offset, t: Float): Offset {
    val clamped = t.coerceIn(0f, 1f)
    val u = 1f - clamped
    val tt = clamped * clamped
    val uu = u * u
    val uuu = uu * u
    val ttt = tt * clamped
    return Offset(
        x = uuu * p0.x + 3f * uu * clamped * p1.x + 3f * u * tt * p2.x + ttt * p3.x,
        y = uuu * p0.y + 3f * uu * clamped * p1.y + 3f * u * tt * p2.y + ttt * p3.y,
    )
}

private fun smoothstep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private const val TWO_PI = (2.0 * PI).toFloat()
private const val COSMOS_PERIOD_SECONDS = 18f
private const val CAMERA_PATH_PERIOD_SECONDS = 5.5f
private const val WINGBEAT_PERIOD_SECONDS = 3.2f
private const val MAX_FRAME_DELTA_SECONDS = 0.1f
private const val WRAP_SECONDS = 3600f

private val SPLINE_ACCENT = Color(0xFF7D9BFF)
private val WINGBEAT_SHIMMER = Color(0xFFFFD699)
