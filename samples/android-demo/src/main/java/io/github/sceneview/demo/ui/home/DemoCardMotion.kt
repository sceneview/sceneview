package io.github.sceneview.demo.ui.home

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.theme.LocalMotionEnabled
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Targeted, zero-scroll-cost GPU motion for at most three catalogue cards (#5759).
 *
 * Every other card stays completely static so the catalogue keeps a calm editorial rhythm
 * and holds 60 fps during scrolling on low-end hardware (Pixel 4a).
 */
/** How often a card re-reads a zero animator scale before resuming its motion. */
private const val MOTION_SCALE_POLL_MILLIS = 250L

internal enum class DemoCardMotionKind(val periodMillis: Int) {
    /** Content-independent aerial camera glide and soft atmospheric sheen. */
    CameraPathGlide(periodMillis = 6_400),

    /** Very slow orbital drift via GPU graphicsLayer scale, translation and rotation. */
    CosmosOrbitalDrift(periodMillis = 18_000),

    /** Subtle wingbeat levitation and soft chronophotographic shimmer sweep in Compose GPU. */
    AnimationWingbeat(periodMillis = 3_200),
}

/** The exact three cards allowed to animate in the catalogue (art direction cap: 3). */
internal val ANIMATED_CARD_MOTIONS: Map<String, DemoCardMotionKind> = mapOf(
    "camera-path" to DemoCardMotionKind.CameraPathGlide,
    "cosmos" to DemoCardMotionKind.CosmosOrbitalDrift,
    "animation-physics" to DemoCardMotionKind.AnimationWingbeat,
)

/** Evaluated GPU layer transform for a single phase sample in `[0, 1]`. */
internal data class DemoCardTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val rotationZ: Float,
)

/**
 * Pure gating rule for catalogue card motion:
 * - only the three curated demos animate;
 * - paused automatically while the grid is scrolling;
 * - paused when the card is off-screen or the host lifecycle is not resumed;
 * - disabled when Android system animations are off ([LocalMotionEnabled]), in inspection/test
 *   mode ([LocalInspectionMode]), or in QA mode.
 */
internal fun shouldAnimateDemoCard(
    demoId: String,
    motionEnabled: Boolean,
    isVisible: Boolean,
    isScrolling: Boolean,
    isLifecycleResumed: Boolean,
    isQaMode: Boolean = DemoSettings.qaMode,
    isInspectionMode: Boolean = false,
): Boolean = demoId in ANIMATED_CARD_MOTIONS &&
    motionEnabled &&
    isVisible &&
    !isScrolling &&
    isLifecycleResumed &&
    !isQaMode &&
    !isInspectionMode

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
 * three curated animated cards.
 *
 * Drives its phase with [withInfiniteAnimationFrameNanos] (honouring Compose's test-clock policy so
 * UI tests go idle cleanly), keeps that phase across pauses, and only runs while [active] and
 * motion are enabled. The animated phase is read exclusively inside the draw / layer phase, so
 * running animations trigger zero recompositions per frame and no frame work while paused.
 */
@Composable
internal fun Modifier.demoCardMotion(
    demoId: String,
    active: Boolean,
): Modifier {
    val kind = ANIMATED_CARD_MOTIONS[demoId] ?: return this
    val motionAllowed = LocalMotionEnabled.current &&
        !LocalInspectionMode.current &&
        !DemoSettings.qaMode
    if (!motionAllowed) return this

    // The phase survives a pause: scrolling or leaving the screen freezes the card where it is,
    // and the loop resumes from that phase instead of snapping back to zero.
    val phase = remember(demoId) { mutableFloatStateOf(0f) }
    if (active) {
        LaunchedEffect(demoId) {
            var last = Long.MIN_VALUE
            while (true) {
                // Android's live animator duration scale, as Compose animations apply it: 0 means
                // animations are off, so the card holds its phase and does no frame work.
                val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                if (scale <= 0f) {
                    last = Long.MIN_VALUE
                    delay(MOTION_SCALE_POLL_MILLIS)
                    continue
                }
                // Infinite-animation frames honour Compose's InfiniteAnimationPolicy, so UI tests
                // still go idle while a curated card is on screen.
                withInfiniteAnimationFrameNanos { now ->
                    if (last != Long.MIN_VALUE) {
                        val delta = (now - last) / 1_000_000f / (kind.periodMillis * scale)
                        phase.floatValue = (phase.floatValue + delta) % 1f
                    }
                    last = now
                }
            }
        }
    }
    val phaseState: State<Float> = phase

    return when (kind) {
        DemoCardMotionKind.CosmosOrbitalDrift -> this
            .clipToBounds()
            .gpuMotionLayer(kind, phaseState)

        DemoCardMotionKind.CameraPathGlide -> this
            .clipToBounds()
            .gpuMotionLayer(kind, phaseState)
            .diagonalShimmerOverlay(
                phaseState = phaseState,
                color = CAMERA_PATH_SHIMMER,
                peakAlpha = 0.09f,
            )

        DemoCardMotionKind.AnimationWingbeat -> this
            .clipToBounds()
            .gpuMotionLayer(kind, phaseState)
            .diagonalShimmerOverlay(
                phaseState = phaseState,
                color = WINGBEAT_SHIMMER,
                peakAlpha = 0.11f,
            )
    }
}

private fun Modifier.gpuMotionLayer(
    kind: DemoCardMotionKind,
    phaseState: State<Float>?,
): Modifier = graphicsLayer {
    if (size.width <= 0f || size.height <= 0f) return@graphicsLayer
    val phase = phaseState?.value ?: 0f
    val transform = evaluateDemoCardTransform(
        kind = kind,
        phase = phase,
        widthPx = size.width,
        heightPx = size.height,
        density = density,
    )
    scaleX = transform.scale
    scaleY = transform.scale
    translationX = transform.translationX
    translationY = transform.translationY
    rotationZ = transform.rotationZ
}

private fun Modifier.diagonalShimmerOverlay(
    phaseState: State<Float>?,
    color: Color,
    peakAlpha: Float,
): Modifier = drawWithContent {
    drawContent()
    val progress = phaseState?.value ?: return@drawWithContent
    if (size.width <= 0f || size.height <= 0f) return@drawWithContent
    // Fade smoothly in and out across the cycle so loop wrap never snaps.
    val envelope = sin(progress.coerceIn(0f, 1f) * PI).toFloat()
    val alpha = peakAlpha * envelope
    if (alpha <= 0.001f) return@drawWithContent
    val sweepX = size.width * (-0.3f + progress * 1.6f)
    val band = size.width * 0.28f
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                color.copy(alpha = alpha),
                Color.Transparent,
            ),
            start = Offset(sweepX - band, 0f),
            end = Offset(sweepX + band, size.height),
        ),
    )
}

/**
 * Computes the minimum uniform scale factor that guarantees a rectangle of [width] × [height]
 * completely covers its un-transformed bounds under any translation up to
 * ([maxTranslationX], [maxTranslationY]) and any rotation up to [maxRotationDegrees].
 */
internal fun minimumCoverScale(
    width: Float,
    height: Float,
    maxTranslationX: Float,
    maxTranslationY: Float,
    maxRotationDegrees: Float,
): Float {
    if (width <= 0f || height <= 0f) return 1f
    val halfW = width * 0.5f
    val halfH = height * 0.5f
    val radians = abs(maxRotationDegrees) * (PI / 180.0)
    val c = cos(radians).toFloat()
    val s = sin(radians).toFloat()
    val needX = ((halfW + abs(maxTranslationX)) * c + (halfH + abs(maxTranslationY)) * s) / halfW
    val needY = ((halfW + abs(maxTranslationX)) * s + (halfH + abs(maxTranslationY)) * c) / halfH
    return maxOf(1f, needX, needY)
}

/**
 * Evaluates a C∞ periodic GPU transform for [kind] at normalized [phase] in `[0, 1]`.
 *
 * Every curve starts and ends at zero translation/rotation with scale >= [minimumCoverScale] +
 * [OVERSCAN_EPSILON], so neither a loop wrap nor any card aspect ratio (116 dp Fused row, 2:1
 * banner, or 5:4 card) can ever expose the card background behind the image.
 */
internal fun evaluateDemoCardTransform(
    kind: DemoCardMotionKind,
    phase: Float,
    widthPx: Float,
    heightPx: Float,
    density: Float,
): DemoCardTransform {
    val angle = (phase.coerceIn(0f, 1f)) * TWO_PI
    val breath = (1f - cos(angle)) * 0.5f // smooth [0, 1] wave, 0 at phase 0 and 1
    return when (kind) {
        DemoCardMotionKind.CosmosOrbitalDrift -> {
            val maxTx = 2.5f * density
            val maxTy = 2.0f * density
            val maxRot = 0.9f
            val baseScale = minimumCoverScale(widthPx, heightPx, maxTx, maxTy, maxRot) + OVERSCAN_EPSILON
            DemoCardTransform(
                scale = baseScale + 0.014f * breath,
                translationX = sin(angle) * maxTx,
                translationY = sin(angle * 2f) * maxTy,
                rotationZ = sin(angle) * maxRot,
            )
        }

        DemoCardMotionKind.CameraPathGlide -> {
            val maxTx = 3.0f * density
            val maxTy = 1.5f * density
            val maxRot = 0.75f
            val baseScale = minimumCoverScale(widthPx, heightPx, maxTx, maxTy, maxRot) + OVERSCAN_EPSILON
            DemoCardTransform(
                scale = baseScale + 0.014f * breath,
                translationX = sin(angle) * maxTx,
                translationY = sin(angle * 2f) * maxTy,
                rotationZ = -sin(angle) * maxRot,
            )
        }

        DemoCardMotionKind.AnimationWingbeat -> {
            val maxTx = 0f
            val maxTy = 2.0f * density
            val maxRot = 0.7f
            val baseScale = minimumCoverScale(widthPx, heightPx, maxTx, maxTy, maxRot) + OVERSCAN_EPSILON
            DemoCardTransform(
                scale = baseScale + 0.016f * breath,
                translationX = 0f,
                translationY = -sin(angle) * maxTy,
                rotationZ = sin(angle) * maxRot,
            )
        }
    }
}

private const val TWO_PI = (2.0 * PI).toFloat()
private const val OVERSCAN_EPSILON = 0.005f

private val CAMERA_PATH_SHIMMER = Color(0xFF9BB6FF)
private val WINGBEAT_SHIMMER = Color(0xFFFFD699)
