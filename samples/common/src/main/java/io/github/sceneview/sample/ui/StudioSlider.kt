package io.github.sceneview.sample.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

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
    // The caller owns the value. Keep the same interaction while a playing timeline advances.
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value
    val interactions = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    var lastStop by remember(steps, valueRange) { mutableIntStateOf(sliderHapticStop(value, valueRange, steps)) }
    if (!state.isDragging) {
        SideEffect { lastStop = sliderHapticStop(value, valueRange, steps) }
    }

    Slider(
        state = state,
        modifier = modifier.fillMaxWidth().semantics {
            // Material marks the slider disabled but still accepts a direct SetProgress call.
            if (!enabled) setProgress { false }
        },
        enabled = enabled,
        interactionSource = interactions,
        onValueChange = { next ->
            val stop = sliderHapticStop(next, valueRange, steps)
            if (stop != lastStop && (steps > 0 || stop != 0)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            lastStop = stop
            onValueChange(next)
        },
        onValueChangeFinished = onValueChangeFinished,
        thumb = {
            val pressed by interactions.collectIsPressedAsState()
            val focused by interactions.collectIsFocusedAsState()
            val active = enabled && (pressed || it.isDragging)
            val radius by animateDpAsState(
                targetValue = if (active) THUMB_ACTIVE_RADIUS else THUMB_RADIUS,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                label = "studio-slider-thumb",
            )
            val color = if (enabled) colors.thumbColor else colors.disabledThumbColor
            // Material top-aligns a small thumb inside its minimum slot. Give both canvases
            // the same height and keep the thumb width fixed as its drawn radius animates.
            Canvas(Modifier.size(width = THUMB_RADIUS * 2, height = TOUCH_TARGET_HEIGHT)) {
                if (active) drawCircle(color.copy(alpha = 0.16f), THUMB_HALO_RADIUS.toPx())
                if (enabled && focused) {
                    drawCircle(color, THUMB_HALO_RADIUS.toPx(), style = Stroke(2.dp.toPx()))
                }
                drawCircle(color, radius.toPx())
            }
        },
        track = { slider ->
            Canvas(Modifier.fillMaxWidth().height(TOUCH_TARGET_HEIGHT)) {
                val height = TRACK_HEIGHT.toPx()
                val top = center.y - height / 2f
                val corner = CornerRadius(height / 2f)
                drawRoundRect(
                    color = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, height),
                    cornerRadius = corner,
                )
                val width = size.width * slider.coercedValueAsFraction
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(
                    color = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor,
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = corner,
                )
            }
        },
    )
}

private val TOUCH_TARGET_HEIGHT = 48.dp
private val TRACK_HEIGHT = 4.dp
private val THUMB_RADIUS = 6.dp
private val THUMB_ACTIVE_RADIUS = 7.dp
private val THUMB_HALO_RADIUS = 13.dp
