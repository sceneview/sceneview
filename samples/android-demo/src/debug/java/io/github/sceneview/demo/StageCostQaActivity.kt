package io.github.sceneview.demo

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Renderer
import com.google.android.filament.View
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberView
import kotlinx.coroutines.delay
import java.util.Collections

/**
 * What the stage of a `SceneView` costs on a phone, with one model that turns all the time.
 *
 * ```
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.StageCostQaActivity
 * adb logcat -s StageCost
 * ```
 *
 * The screen runs by itself: each [Variant] for 5 s of warm-up and 15 s of measure, three rounds in
 * a rotating order so the heat of the phone is not always on the same one. The table stays on the
 * screen at the end. `--ei rounds 1 --ei seconds 5` is shorter. `--es look true` shows the variants together.
 *
 * - `fps`: frames of the scene per second.
 * - `scene GPU`: median and 90th percentile of Filament's own GPU time, in milliseconds.
 * - `UI frames`, `UI GPU`: what the app draws again because of the scene. A `TextureView` is a layer
 *   of the app, so its cost is here and not in `scene GPU`. A `SurfaceView` has none.
 * - `CPU`: time of all the threads of the app, in percent of one core.
 */
class StageCostQaActivity : ComponentActivity() {

    enum class Variant(val label: String, val stage: SceneStage) {
        NONE("None", SceneStage.None),
        /** [NONE] with the camera of the others: as many pixels of the model on the screen. */
        NONE_FRAMED("None, framed", SceneStage(transparentBackground = false, groundShadow = false)),
        WINDOW("Window", SceneStage.Window),
        STUDIO("Studio", SceneStage.Studio),
        /** [WINDOW] without the four samples per pixel a see-through view needs for its edges. */
        WINDOW_FXAA("Window, FXAA", SceneStage.Window),
    }

    private class Sample(val variant: Variant) {
        var frames = 0
        val sceneGpu = ArrayList<Long>()
        val uiGpu: MutableList<Long> = Collections.synchronizedList(ArrayList())
        @Volatile var uiFrames = 0
        var seconds = 0.0
        var cpuMillis = 0L
    }

    private var measureMillis = 0L
    private var sample by mutableStateOf<Sample?>(null)
    private val metricsThread = HandlerThread("StageCost")
    private val metrics = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
        sample?.let {
            it.uiFrames++
            if (Build.VERSION.SDK_INT >= 31) {
                frame.getMetric(FrameMetrics.GPU_DURATION).takeIf { ns -> ns > 0 }?.let(it.uiGpu::add)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        metricsThread.start()
        window.addOnFrameMetricsAvailableListener(metrics, Handler(metricsThread.looper))
        val rounds = intent.getIntExtra("rounds", 3)
        measureMillis = intent.getIntExtra("seconds", 15) * 1_000L
        val look = intent.getStringExtra("look") != null
        setContent { SceneViewDemoTheme { Surface(Modifier.fillMaxSize()) { if (look) Look() else Measure(rounds) } } }
    }

    override fun onDestroy() {
        window.removeOnFrameMetricsAvailableListener(metrics)
        metricsThread.quitSafely()
        super.onDestroy()
    }

    @Composable
    private fun Look() {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        Column(Modifier.safeDrawingPadding()) {
            for (variant in Variant.entries) {
                Text(variant.label, Modifier.padding(horizontal = 16.dp))
                Scene(variant, modelLoader, turns = false, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    @Composable
    private fun Measure(rounds: Int) {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val all = Variant.entries
        val order = remember { List(rounds) { round -> all.indices.map { all[(it + round) % all.size] } }.flatten() }
        var step by remember { mutableStateOf(0) }
        var report by remember { mutableStateOf("") }
        val variant = order.getOrNull(step)
        Column(Modifier.safeDrawingPadding()) {
            if (variant == null) {
                Text(report, Modifier.padding(16.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                return@Column
            }
            Text("${step + 1}/${order.size}  ${variant.label}", Modifier.padding(16.dp))
            Box(Modifier.weight(1f)) {
                key(step) { Scene(variant, modelLoader, turns = true, Modifier.fillMaxSize()) }
            }
        }
        LaunchedEffect(step) {
            if (variant == null) return@LaunchedEffect
            delay(WARM_UP_MILLIS)
            val measured = Sample(variant)
            val start = SystemClock.elapsedRealtimeNanos()
            val cpu = Process.getElapsedCpuTime()
            sample = measured
            delay(measureMillis)
            sample = null
            measured.seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1e9
            measured.cpuMillis = Process.getElapsedCpuTime() - cpu
            val line = measured.line()
            Log.i("StageCost", line)
            report += line.replace("  scene GPU", "\n  scene GPU").replace("  UI frames", "\n  UI frames") + "\n\n"
            step++
        }
    }

    @Composable
    private fun Scene(variant: Variant, modelLoader: ModelLoader, turns: Boolean, modifier: Modifier) {
        val engine = modelLoader.engine
        val renderer = rememberRenderer(engine)
        val view = rememberView(engine)
        val history = remember { Array(8) { Renderer.FrameInfo() } }
        val seen = remember { LinkedHashSet<Int>() }
        var node by remember { mutableStateOf<ModelNode?>(null) }
        SceneView(
            modifier = modifier,
            engine = engine,
            modelLoader = modelLoader,
            renderer = renderer,
            view = view,
            stage = variant.stage,
            onAnimationFrame = if (turns) { nanos -> node?.rotation = Rotation(y = nanos / 1e9f * 40f % 360f) } else null,
            onFrame = {
                sample?.let { sample ->
                    sample.frames++
                    repeat(renderer.getFrameInfoHistory(history)) { i ->
                        val frame = history[i]
                        if (frame.gpuFrameDuration > 0 && seen.add(frame.frameId)) sample.sceneGpu += frame.gpuFrameDuration
                    }
                }
            },
        ) {
            rememberModelInstance(modelLoader, MODEL)?.let { ModelNode(it, scaleToUnits = 1f, apply = { node = this }) }
        }
        if (variant == Variant.WINDOW_FXAA) {
            // After the stage wrote its own.
            LaunchedEffect(view) {
                delay(500)
                view.multiSampleAntiAliasingOptions =
                    view.multiSampleAntiAliasingOptions.apply { enabled = false }
                view.antiAliasing = View.AntiAliasing.FXAA
            }
        }
    }

    private fun Sample.line(): String {
        fun List<Long>.ms(share: Double) =
            if (isEmpty()) "  -  " else "%5.2f".format(sorted()[((size - 1) * share).toInt()] / 1e6)
        val ui = synchronized(uiGpu) { uiGpu.toList() }
        return "%-13s fps %4.1f  scene GPU %s / %s  UI frames %4.1f  UI GPU %s  CPU %3.0f%%".format(
            variant.label, frames / seconds, sceneGpu.ms(0.5), sceneGpu.ms(0.9),
            uiFrames / seconds, ui.ms(0.5), cpuMillis / seconds / 10,
        )
    }

    private companion object {
        const val WARM_UP_MILLIS = 5_000L
        const val MODEL = "models/moto_helmet_v2.glb"
    }
}
