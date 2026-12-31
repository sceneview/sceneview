package io.github.sceneview.utils

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.LocalFrameRateGate
import io.github.sceneview.LocalSceneFrameActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/**
 * One reading from [io.github.sceneview.SceneScope.DebugOverlay].
 *
 * @property fps Mean of the last completed group of 30 frame rates, or of the first frames before
 * that. 0 until two frames have been presented.
 * @property frameTimeMs Interval between the last two presented frames, in milliseconds.
 * @property nodeCount Content nodes, including descendants. The scene's own camera, lights,
 * centering pivot and stage are outside this count.
 * @property isIdle No presentation for over 1.2 seconds. Ignore both timing values while idle.
 */
@ExperimentalSceneViewApi
class DebugStats internal constructor(
    val fps: Float,
    val frameTimeMs: Float,
    val nodeCount: Int,
    val isIdle: Boolean,
)

// Longer than even the slowest permitted frame rate (1 fps).
private const val IDLE_AFTER_MS = 1_200L

/** Only installed while an overlay is present. All accesses are on the main thread. */
internal class DebugMeter {
    var observers = 0
    private var lastFrameNanos = 0L
    private var lastUptimeMs = -1L
    private var frameCount = 0
    private var fpsAccumulator = 0f
    private var fps = 0f
    private var frameTimeMs = 0f
    private var wake: CompletableDeferred<Unit>? = null

    // No snapshot writes or node walks in the render loop. Only the first frame after idle
    // has a waiter to wake. Skipped frames never reach FrameRateGate.didRender.
    fun presented(frameTimeNanos: Long, now: Long = SystemClock.uptimeMillis()) {
        if (!idle(now)) {
            frameTimeMs = (frameTimeNanos - lastFrameNanos) / 1_000_000f
            if (frameTimeMs > 0f) fpsAccumulator += 1000f / frameTimeMs
            if (++frameCount == 30) {
                fps = fpsAccumulator / frameCount
                frameCount = 0
                fpsAccumulator = 0f
            }
        } else {
            // The interval spent parked was not a slow frame.
            frameTimeMs = 0f
            frameCount = 0
            fpsAccumulator = 0f
        }
        lastFrameNanos = frameTimeNanos
        lastUptimeMs = now
        wake?.complete(Unit)
        wake = null
    }

    private fun idle(now: Long) = lastUptimeMs < 0L || now - lastUptimeMs > IDLE_AFTER_MS

    @OptIn(ExperimentalSceneViewApi::class)
    suspend fun collect(nodeCount: () -> Int, now: () -> Long, show: (DebugStats) -> Unit) {
        while (true) {
            val idle = idle(now())
            // Until a first group of 30 is complete, the mean of the frames there are.
            val mean = if (fps == 0f && frameCount > 0) fpsAccumulator / frameCount else fps
            show(DebugStats(mean, frameTimeMs, nodeCount(), idle))
            if (idle) {
                // No timer, polling or requestRender on a parked scene.
                (wake ?: CompletableDeferred<Unit>().also { wake = it }).await()
            } else {
                delay(250)
            }
        }
    }
}

@OptIn(ExperimentalSceneViewApi::class)
@Composable
internal fun SceneDebugOverlay(modifier: Modifier, content: (@Composable (DebugStats) -> Unit)?) {
    val gate = checkNotNull(LocalFrameRateGate.current) { "No scene" }
    val activity = LocalSceneFrameActivity.current
    var reading by remember(gate, activity) {
        mutableStateOf(DebugStats(0f, 0f, activity.nodeCount, isIdle = true))
    }
    LaunchedEffect(gate, activity) {
        val meter = gate.debugMeter ?: DebugMeter().also { gate.debugMeter = it }
        meter.observers++
        try {
            meter.collect({ activity.nodeCount }, SystemClock::uptimeMillis) { reading = it }
        } finally {
            if (--meter.observers == 0) gate.debugMeter = null
        }
    }

    if (content != null) {
        Box(modifier) { content(reading) }
        return
    }
    val stats = reading
    Column(modifier.background(Color(0xCC000000)).padding(8.dp)) {
        DebugLine(
            text = when {
                stats.isIdle -> "FPS: idle"
                stats.fps == 0f -> "FPS: …"
                else -> "FPS: %.1f".format(stats.fps)
            },
            color = when {
                stats.isIdle -> Color.Cyan
                stats.fps == 0f -> Color.White
                stats.fps >= 55f -> Color.Green
                stats.fps >= 30f -> Color.Yellow
                else -> Color(0xFFFF8888)
            }
        )
        DebugLine(
            text = if (stats.isIdle) "rendering on demand" else "Frame: %.1f ms".format(stats.frameTimeMs),
            color = if (stats.isIdle) Color.Cyan else Color.White
        )
        DebugLine(text = "Nodes: ${stats.nodeCount}", color = Color.White)
    }
}

@Composable
private fun DebugLine(text: String, color: Color) = BasicText(
    text = text,
    style = TextStyle(color = color, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
)

/** Gone in 4.88: the scene feeds its own overlay. */
@Deprecated(
    "Remove it with its onFrame call, and write DebugOverlay() inside SceneView { } or ARSceneView { }.",
    level = DeprecationLevel.ERROR,
)
@ExperimentalSceneViewApi
@Composable
fun rememberDebugStats(): DebugStats = error("Write DebugOverlay() inside the scene.")

/** Gone in 4.88: the scene feeds its own overlay. */
@Suppress("UNUSED_PARAMETER")
@Deprecated(
    "Write DebugOverlay(), without stats, inside SceneView { } or ARSceneView { }.",
    level = DeprecationLevel.ERROR,
)
@ExperimentalSceneViewApi
@Composable
fun DebugOverlay(stats: DebugStats, modifier: Modifier = Modifier): Unit =
    error("Write DebugOverlay() inside the scene.")
