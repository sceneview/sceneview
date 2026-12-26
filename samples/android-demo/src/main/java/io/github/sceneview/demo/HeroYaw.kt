package io.github.sceneview.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** [yaw] to give the model, [onUserGesture] to call from the scene's gesture listener. */
data class HeroYawController(val yaw: Float, val onUserGesture: () -> Unit)

/**
 * The yaw of a model turning on itself that stops when the user touches the scene (a spinning
 * model fights their gesture) and carries on from the same angle once they have been idle for
 * [idleResumeMillis]. Frozen at [staticYaw] in [DemoSettings.qaMode].
 *
 * @param durationMillis One full turn.
 */
@Composable
fun rememberPausableHeroYaw(
    trigger: Boolean,
    durationMillis: Int,
    staticYaw: Float,
    idleResumeMillis: Long,
): HeroYawController {
    var paused by remember { mutableStateOf(false) }
    // Bumped by every gesture, so that each one restarts the idle countdown.
    var gestures by remember { mutableIntStateOf(0) }
    val yaw = remember { Animatable(0f) }
    LaunchedEffect(gestures, DemoSettings.qaMode) {
        if (paused && !DemoSettings.qaMode) {
            delay(idleResumeMillis)
            paused = false
        }
    }
    LaunchedEffect(trigger, DemoSettings.qaMode, paused) {
        if (trigger && !DemoSettings.qaMode && !paused) yaw.turnForever(durationMillis)
    }
    return HeroYawController(
        yaw = if (DemoSettings.qaMode) staticYaw else yaw.value,
        onUserGesture = {
            paused = true
            gestures++
        },
    )
}

/**
 * The yaw of a model turning on itself, starting from 0° **when [trigger] becomes true**: pass
 * "is the model loaded?", so that its first frame and the first animated one show the same angle
 * (an infinite transition would already be part-way round). [staticYaw] in [DemoSettings.qaMode].
 *
 * @param durationMillis One full turn.
 */
@Composable
fun rememberHeroYaw(trigger: Boolean, durationMillis: Int, staticYaw: Float): Float =
    rememberHeroYawState(trigger, durationMillis, staticYaw).value

/**
 * [rememberHeroYaw] as a [State]. The yaw changes on every frame: read it inside the scene's
 * content, so that only the scene recomposes, not the screen around it.
 *
 * @param resumePhase Carry on from the current yaw each time [trigger] comes back, instead of 0°.
 * @param initialYaw Where the first turn starts, for a screen that restores the yaw it left.
 */
@Composable
fun rememberHeroYawState(
    trigger: Boolean,
    durationMillis: Int,
    staticYaw: Float,
    resumePhase: Boolean = false,
    initialYaw: Float = 0f,
): State<Float> {
    val yaw = remember { Animatable(initialYaw) }
    LaunchedEffect(trigger, DemoSettings.qaMode) {
        if (trigger && !DemoSettings.qaMode) {
            if (!resumePhase) yaw.snapTo(0f)
            yaw.turnForever(durationMillis)
        }
    }
    return remember(staticYaw) {
        derivedStateOf { if (DemoSettings.qaMode) staticYaw else yaw.value }
    }
}

/** Turns from the current angle to 360° and round again, at one turn per [durationMillis]. */
private suspend fun Animatable<Float, AnimationVector1D>.turnForever(durationMillis: Int) {
    while (true) {
        if (value >= 360f) snapTo(0f)
        val remainingMillis = (durationMillis * (360f - value) / 360f).toInt().coerceAtLeast(1)
        animateTo(360f, tween(remainingMillis, easing = LinearEasing))
    }
}
