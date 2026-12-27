package io.github.sceneview.sample.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Colours of a [StudioSlider] across active, inactive and disabled states.
 */
@Immutable
class StudioSliderColors(
    val thumbColor: Color,
    val activeTrackColor: Color,
    val inactiveTrackColor: Color,
    val disabledThumbColor: Color,
    val disabledActiveTrackColor: Color,
    val disabledInactiveTrackColor: Color,
)

/** Theme-level override so host themes can supply brand accent slider colours. */
val LocalStudioSliderColors = compositionLocalOf<StudioSliderColors?> { null }

object StudioSliderDefaults {
    @Composable
    fun colors(
        thumbColor: Color = MaterialTheme.colorScheme.primary,
        activeTrackColor: Color = thumbColor,
        inactiveTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
        disabledThumbColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        disabledActiveTrackColor: Color = disabledThumbColor,
        disabledInactiveTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    ): StudioSliderColors = StudioSliderColors(
        thumbColor = thumbColor,
        activeTrackColor = activeTrackColor,
        inactiveTrackColor = inactiveTrackColor,
        disabledThumbColor = disabledThumbColor,
        disabledActiveTrackColor = disabledActiveTrackColor,
        disabledInactiveTrackColor = disabledInactiveTrackColor,
    )

    @Composable
    internal fun resolved(): StudioSliderColors = LocalStudioSliderColors.current ?: colors()
}

/**
 * Shared studio slider: a continuous 4 dp pill track with a 12 dp circular thumb, zero
 * thumb-track gap, and no end-stop dot. Preserves a 48 dp touch target, full TalkBack
 * `ProgressBarRangeInfo` / `SetProgress` semantics, RTL direction, and haptic end/step detents.
 */
@Composable
fun StudioSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: StudioSliderColors = StudioSliderDefaults.resolved(),
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val coercedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((coercedValue - valueRange.start) / span).coerceIn(0f, 1f)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    var isInteracting by remember { mutableStateOf(false) }
    var lastStop by remember(steps, valueRange) {
        mutableIntStateOf(sliderHapticStop(coercedValue, valueRange, steps))
    }
    if (!isInteracting) {
        SideEffect {
            val stop = sliderHapticStop(coercedValue, valueRange, steps)
            if (lastStop != stop) lastStop = stop
        }
    }

    fun emitInteractiveValue(next: Float) {
        val stop = sliderHapticStop(next, valueRange, steps)
        if (stop != lastStop) {
            if (steps > 0 || stop != 0) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            lastStop = stop
        }
        currentOnValueChange(next)
    }

    val thumbRadius by animateDpAsState(
        targetValue = if (isInteracting && enabled) THUMB_ACTIVE_RADIUS else THUMB_RADIUS,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
        label = "studio-slider-thumb",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TOUCH_TARGET_HEIGHT)
            .semantics(mergeDescendants = true) {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = coercedValue,
                    range = valueRange,
                    steps = steps,
                )
                setProgress { targetValue ->
                    if (!enabled) return@setProgress false
                    val clamped = targetValue.coerceIn(valueRange.start, valueRange.endInclusive)
                    val targetFraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
                    val snapped = snapSliderValue(targetFraction, valueRange, steps)
                    if (snapped == coercedValue) return@setProgress false
                    currentOnValueChange(snapped)
                    currentOnValueChangeFinished?.invoke()
                    true
                }
            }
            .pointerInput(enabled, valueRange, steps, isRtl) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val radiusPx = THUMB_RADIUS.toPx()
                    val trackStart = radiusPx
                    val trackEnd = (size.width - radiusPx).coerceAtLeast(trackStart + 1f)
                    fun valueForX(x: Float): Float {
                        val raw = ((x - trackStart) / (trackEnd - trackStart)).coerceIn(0f, 1f)
                        val directional = if (isRtl) 1f - raw else raw
                        return snapSliderValue(directional, valueRange, steps)
                    }
                    val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (dragStart != null) {
                        isInteracting = true
                        try {
                            emitInteractiveValue(valueForX(dragStart.position.x))
                            val completed = horizontalDrag(dragStart.id) { change ->
                                change.consume()
                                emitInteractiveValue(valueForX(change.position.x))
                            }
                            if (completed) currentOnValueChangeFinished?.invoke()
                        } finally {
                            isInteracting = false
                        }
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed &&
                            (up.position - down.position).getDistance() <= viewConfiguration.touchSlop
                        ) {
                            up.consume()
                            emitInteractiveValue(valueForX(up.position.x))
                            currentOnValueChangeFinished?.invoke()
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val restRadiusPx = THUMB_RADIUS.toPx()
            val drawnRadiusPx = thumbRadius.toPx()
            val trackStart = restRadiusPx
            val trackEnd = (size.width - restRadiusPx).coerceAtLeast(trackStart + 1f)
            val trackWidth = trackEnd - trackStart
            val trackHeightPx = TRACK_HEIGHT.toPx()
            val centerY = size.height / 2f
            val trackTop = centerY - trackHeightPx / 2f
            val corner = CornerRadius(trackHeightPx / 2f)

            val inactiveColor = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
            val activeColor = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
            val thumbColor = if (enabled) colors.thumbColor else colors.disabledThumbColor

            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(trackStart, trackTop),
                size = Size(trackWidth, trackHeightPx),
                cornerRadius = corner,
            )

            val thumbX = if (isRtl) {
                trackEnd - trackWidth * fraction
            } else {
                trackStart + trackWidth * fraction
            }
            val activeLeft = if (isRtl) thumbX else trackStart
            val activeWidth = if (isRtl) trackEnd - thumbX else thumbX - trackStart
            if (activeWidth > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(activeLeft, trackTop),
                    size = Size(activeWidth, trackHeightPx),
                    cornerRadius = corner,
                )
            }

            if (isInteracting && enabled) {
                drawCircle(
                    color = thumbColor.copy(alpha = 0.16f),
                    radius = THUMB_HALO_RADIUS.toPx(),
                    center = Offset(thumbX, centerY),
                )
            }
            drawCircle(
                color = thumbColor,
                radius = drawnRadiusPx,
                center = Offset(thumbX, centerY),
            )
        }
    }
}

private fun snapSliderValue(
    fraction: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
): Float {
    val clamped = fraction.coerceIn(0f, 1f)
    val stepped = if (steps > 0) {
        val intervals = steps + 1
        (clamped * intervals).roundToInt().toFloat() / intervals
    } else {
        clamped
    }
    return valueRange.start + (valueRange.endInclusive - valueRange.start) * stepped
}

private val TOUCH_TARGET_HEIGHT = 48.dp
private val TRACK_HEIGHT = 4.dp
private val THUMB_RADIUS = 6.dp
private val THUMB_ACTIVE_RADIUS = 7.dp
private val THUMB_HALO_RADIUS = 13.dp
