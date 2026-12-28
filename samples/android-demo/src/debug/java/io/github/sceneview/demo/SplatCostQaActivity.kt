package io.github.sceneview.demo

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Renderer
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParser
import io.github.sceneview.demo.demos.bundledScanFit
import io.github.sceneview.demo.demos.withoutHaze
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.node.SplatNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What a Gaussian splat costs a phone, measured by the phone itself: open the app, wait, read.
 *
 * Every result is saved before the next step starts, so a driver that ends the process loses one line.
 */
class SplatCostQaActivity : ComponentActivity() {

    private enum class Move { ORBIT, CLOSE, TURN, STILL }

    /** [splats] `null` lets the node adapt; 0 draws the scene alone. [half] halves both sides of the image. */
    private class Step(val name: String, val move: Move, val splats: Int?, val half: Boolean = false, val seconds: Int = 3, val reach: Float = 0f, val settle: Long = 1_000)

    private val steps by lazy {
        if (getString(R.string.splat_cost_name).endsWith("APRES")) {
            common.take(4) + Step("repos", Move.STILL, null, seconds = 20, settle = 4_000) + common.drop(4).dropLast(1) + shorter + common.last()
        } else common
    }
    private val common = listOf(
        Step("a froid", Move.ORBIT, null, seconds = 10),
        Step("orbite", Move.ORBIT, null, seconds = 6),
        Step("gros plan", Move.CLOSE, null, seconds = 6),
        Step("demi-tour", Move.TURN, null, seconds = 6),
        Step("orbite 1/2", Move.ORBIT, null, half = true, seconds = 6),
        Step("vide", Move.ORBIT, 0),
        Step("vide 1/2", Move.ORBIT, 0, half = true),
        Step("8k 1/2", Move.ORBIT, 8_192, half = true),
        Step("8k", Move.ORBIT, 8_192),
        Step("33k 1/2", Move.ORBIT, 32_768, half = true),
        Step("33k", Move.ORBIT, 32_768),
        Step("8k pres", Move.CLOSE, 8_192),
        Step("116k 1/2", Move.ORBIT, 116_000, half = true),
        Step("116k", Move.ORBIT, 116_000),
        Step("tout 1/2", Move.ORBIT, Int.MAX_VALUE, half = true),
        Step("tout", Move.ORBIT, Int.MAX_VALUE),
    )

    /** The same splats over fewer pixels: what the phone lacks shows here with nothing else changing. */
    private val shorter = listOf(
        Step("8k 1.3s", Move.ORBIT, 8_192, reach = 1.3f),
        Step("tout 1s", Move.ORBIT, Int.MAX_VALUE, reach = 1f),
        Step("tout 1.3s", Move.ORBIT, Int.MAX_VALUE, reach = 1.3f),
        Step("tout 2.2s", Move.ORBIT, Int.MAX_VALUE, reach = 2.2f),
    )

    private class Result(
        val name: String, val gpu: Double, val worst: Double, val fps: Double, val drawn: Int, val megapixels: Double, val bound: Double,
        /** Shortest reach in sigmas, changes of either budget per minute, and what the node itself measured, in ms. */
        val reach: Double, val changes: Double, val probe: Double,
    ) {
        fun save() = listOf(name, gpu, worst, fps, drawn, megapixels, bound, reach, changes, probe).joinToString(";")
    }

    private fun read(line: String) = line.split(";").let {
        Result(it[0], it[1].toDouble(), it[2].toDouble(), it[3].toDouble(), it[4].toInt(), it[5].toDouble(), it[6].toDouble(), it[7].toDouble(), it[8].toDouble(), it[9].toDouble())
    }

    private val saved by lazy { getSharedPreferences("splat-cost", Context.MODE_PRIVATE) }
    private var results: List<Result>
        get() = saved.getString("lines", "").orEmpty().lines().filter { it.isNotBlank() }.map(::read)
        set(value) { saved.edit().putString("lines", value.joinToString("\n") { it.save() }).commit() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // A step that was running when the process ended: the driver, or someone who left the app.
        val stoppedIn = saved.getInt("running", -1)
        setContent {
            var step by remember { mutableStateOf(if (stoppedIn < 0 && results.isEmpty()) 0 else steps.size) }
            Box(Modifier.fillMaxSize().background(Color.White)) {
                if (step < steps.size) Scene(step) { step++ } else Column(Modifier.safeDrawingPadding().padding(8.dp)) {
                    Report(stoppedIn)
                    Row {
                        Button(onClick = { results = emptyList(); saved.edit().putInt("running", -1).commit(); recreate() }) { Text("Tout refaire") }
                        if (stoppedIn >= 0) Button(
                            onClick = { saved.edit().putInt("running", -1).commit(); step = stoppedIn + 1 },
                            modifier = Modifier.padding(start = 8.dp),
                        ) { Text("Continuer apres") }
                    }
                }
            }
        }
    }

    @Composable
    private fun Report(stoppedIn: Int) {
        val lines = results
        val text = buildString {
            appendLine("${getString(R.string.splat_cost_name)}  ${android.os.Build.MODEL}")
            appendLine("%-10s %5s %5s %4s %6s %5s %5s %4s".format("etape", "GPU", "pire", "i/s", "points", "Mpx", "borne", "sig"))
            for (r in lines) appendLine(
                "%-10s %5.0f %5.0f %4.1f %6d %5.1f %5s %4.2f".format(
                    r.name, r.gpu, r.worst, r.fps, r.drawn, r.megapixels, if (r.bound > 0) "%.0f".format(r.bound) else "-", r.reach,
                )
            )
            append(verdict(lines))
            append(thresholds(lines))
            if (stoppedIn >= 0) appendLine("ARRETE PENDANT : ${steps[stoppedIn].name}")
        }
        LaunchedEffect(text) { Log.i("SplatCost", "\n$text\nSPLAT-COST-FIN") }
        Text(text, Modifier.horizontalScroll(rememberScrollState()), Color.Black, fontSize = 11.sp, fontFamily = FontFamily.Monospace, softWrap = false)
    }

    /** What the reviewer of the change wants to see before it is merged. */
    private fun thresholds(lines: List<Result>): String {
        val own = lines.filter { line -> steps.any { it.name == line.name && it.splats == null } }
        if (own.isEmpty() || own.all { it.probe == 0.0 }) return ""
        return buildString {
            fun line(isGood: Boolean, text: String) = appendLine((if (isGood) "OK   " else "NON  ") + text)
            own.maxOf { it.worst }.let { line(it < 500, "pire image %.0f ms (< 500)".format(it)) }
            for ((name, what) in listOf("orbite" to "au cadrage", "gros plan" to "de pres")) own.find { it.name == name }?.let {
                line(it.probe < 140, "sonde %s %.0f ms (< 140)".format(what, it.probe))
                // The node believes in short frames that the screen does not show: nothing holds.
                line(it.probe > 66 || it.fps >= 10, "sonde %.0f ms pour %.1f i/s".format(it.probe, it.fps))
            }
            own.find { it.name == "repos" }?.let { line(it.changes < 10, "repos %.0f changements/min (< 10)".format(it.changes)) }
            // 0.5 sigma at twice as close; the half turn is at 0.35 of the distance.
            own.minOf { it.reach }.let { line(it > 0.35, "portee mini %.2f sigma (> 0.35)".format(it)) }
        }
    }

    /** Milliseconds of the frame past the empty scene = a·points + b·pixels, by least squares. */
    private fun verdict(lines: List<Result>): String {
        fun of(name: String) = lines.find { it.name == name }
        fun time(r: Result) = if (r.gpu > 0) r.gpu else 1000 / r.fps
        val empty = of("vide") ?: return ""
        val emptyHalf = of("vide 1/2") ?: return ""
        var pp = 0.0; var pq = 0.0; var qq = 0.0; var pt = 0.0; var qt = 0.0
        var used = 0
        for (step in steps) {
            if (step.splats == null || step.splats == 0) continue
            val r = of(step.name) ?: continue
            if (r.gpu <= 0 && r.fps <= 0) continue
            val t = time(r) - time(if (step.half) emptyHalf else empty)
            // Relative errors: a frame of a second must not decide alone.
            val w = 1 / maxOf(time(r), 1.0).let { it * it }
            val p = r.drawn / 1e3
            val q = r.megapixels
            pp += w * p * p; pq += w * p * q; qq += w * q * q; pt += w * p * t; qt += w * q * t
            used++
        }
        val det = pp * qq - pq * pq
        if (used < 3 || det <= 0) return "Pas assez de mesures pour conclure.\n"
        val perThousand = (pt * qq - qt * pq) / det
        val perMegapixel = (qt * pp - pt * pq) / det
        val all = of("tout") ?: of("116k") ?: of("33k") ?: return ""
        val points = perThousand * all.drawn / 1e3
        val pixels = perMegapixel * all.megapixels
        return "1000 points = %.2f ms   1 Mpx = %.2f ms\n%s : points %.0f ms, pixels %.0f ms\nLIMITE PAR LES %s\n".format(
            perThousand, perMegapixel, all.name, points, pixels,
            if (pixels > 2 * points) "PIXELS" else if (points > 2 * pixels) "POINTS" else "DEUX",
        )
    }

    @Composable
    private fun Scene(index: Int, onDone: () -> Unit) {
        val step = steps[index]
        val engine = rememberEngine()
        val renderer = rememberRenderer(engine)
        val history = remember { Array(8) { Renderer.FrameInfo() } }
        val seen = remember { HashSet<Int>() }
        val cameraNode = rememberCameraNode(engine) { focalLength = 37.0 }
        val node = remember { arrayOfNulls<SplatNode>(1) }
        val gpu = remember { ArrayList<Double>() }
        val frames = remember { longArrayOf(0, 0, 0) } // count, last frame, longest gap
        var cloud by remember { mutableStateOf<SplatCloud?>(null) }
        // Written on the main thread, read by the frame callbacks on it too.
        val clock = remember { longArrayOf(0, 0) } // start of the step, 1 once the camera must hold still
        LaunchedEffect(Unit) {
            cloud = withContext(Dispatchers.Default) {
                SplatParser.parse(assets.open("splats/raccoon_family.spz").use { it.readBytes() }).withoutHaze(0.01f)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = remember { bundledScanFit(maxWidth.value / maxHeight.value) }
            val size = if (step.half) Modifier.size(maxWidth / 2, maxHeight / 2) else Modifier.fillMaxSize()
            SceneView(
                modifier = size.align(Alignment.Center),
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                engine = engine,
                renderer = renderer,
                frameRatePolicy = FrameRatePolicy.Continuous(),
                cameraNode = cameraNode,
                cameraManipulator = null,
                autoCenterContent = false,
                onAnimationFrame = {
                    if (clock[1] == 0L) pose(cameraNode, steps[index].move, fit.eye, fit.target, (SystemClock.elapsedRealtime() - clock[0]) / 1000f)
                },
                onFrame = {
                    val now = SystemClock.elapsedRealtimeNanos()
                    if (frames[1] != 0L) frames[2] = maxOf(frames[2], now - frames[1])
                    frames[1] = now
                    frames[0]++
                    repeat(renderer.getFrameInfoHistory(history)) { i ->
                        val frame = history[i]
                        if (frame.gpuFrameDuration > 0 && seen.add(frame.frameId)) gpu += frame.gpuFrameDuration / 1e6
                    }
                },
            ) {
                cloud?.let {
                    ContactShadow(size = Size(1.6f, 0f, 1.6f), intensity = 0.34f)
                    SplatNode(
                        splatCloud = it, scaleToUnits = 1f, centerOrigin = Position(y = -1f), rotation = Rotation(y = -13f),
                        splatCount = minOf(step.splats ?: it.count, it.count),
                        apply = { node[0] = this },
                    )
                }
            }
            // The figures so far, for a session that is cut short.
            Text(
                "${index + 1}/${steps.size}  ${step.name}\n" + remember(index) {
                    results.joinToString("\n") { "%-10s %4.0f ms %6d pts %5.1f Mpx".format(it.name, it.gpu, it.drawn, it.megapixels) }
                },
                Modifier.safeDrawingPadding().padding(8.dp), Color.Black, fontSize = 8.sp, lineHeight = 9.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        LaunchedEffect(index, cloud != null) {
            if (cloud == null) return@LaunchedEffect
            saved.edit().putInt("running", index).commit()
            clock[0] = SystemClock.elapsedRealtime()
            clock[1] = 0
            fun restart() { node[0]?.qaRestart(); gpu.clear(); frames[0] = 0; frames[1] = 0; frames[2] = 0 }
            if (step.splats != null) node[0]?.adaptiveDetail = false
            node[0]?.qaReach = step.reach
            // The first step is the cold start itself, and the half turn is all about its first frames.
            if (index > 0 && step.move != Move.TURN) {
                // Time the splats asked for, not the ones before them: they come a few frames later.
                val asked = minOf(step.splats ?: 0, cloud!!.count)
                val patience = SystemClock.elapsedRealtime() + 15_000
                while (step.splats != null && node[0]?.drawnSplatCount != asked && SystemClock.elapsedRealtime() < patience) delay(50)
                val landed = frames[0]
                delay(step.settle)
                while (frames[0] < landed + 3 && SystemClock.elapsedRealtime() < patience) delay(50)
            }
            restart()
            val start = SystemClock.elapsedRealtimeNanos()
            delay(step.seconds * 1_000L)
            // A very slow phone: a few frames at least, but not for ever.
            while (gpu.size < 3 && SystemClock.elapsedRealtimeNanos() - start < 12e9) delay(50)
            val seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1e9
            val count = frames[0]
            // The worst frame may still be on its way.
            val times = gpu.toList()
            val gap = frames[2] / 1e6
            val state = node[0]?.qaState() ?: DoubleArray(7)
            clock[1] = 1
            delay(700)
            val late = gpu.drop(times.size)
            results = results + Result(
                step.name,
                gpu = times.sorted().getOrElse(times.size / 2) { 0.0 },
                worst = maxOf((times + late).maxOrNull() ?: 0.0, if (index == 0) 0.0 else gap),
                fps = count / seconds,
                drawn = if (step.splats == 0) 0 else state[0].toInt(),
                megapixels = if (step.splats == 0) 0.0 else state[1] / 1e6,
                bound = if (step.splats == null) state[3] / 1e6 else 0.0,
                reach = if (step.splats == 0) 0.0 else state.getOrElse(4) { 0.0 },
                changes = state.getOrElse(5) { 0.0 } * 60 / seconds,
                probe = state.getOrElse(6) { 0.0 },
            )
            Log.i("SplatCost", results.last().save())
            saved.edit().putInt("running", -1).commit()
            onDone()
        }
    }

    private fun pose(camera: io.github.sceneview.node.CameraNode, move: Move, eye: Position, target: Position, t: Float) {
        val away = eye - target
        fun turned(v: Position, radians: Double) = Position(
            (v.x * cos(radians) + v.z * sin(radians)).toFloat(), v.y, (v.z * cos(radians) - v.x * sin(radians)).toFloat(),
        )
        when (move) {
            Move.ORBIT, Move.CLOSE -> {
                camera.position = target + turned(away, 0.6 * sin(t * 0.9)) * (if (move == Move.CLOSE) 0.4f else 1f)
                camera.lookAt(target)
            }
            Move.STILL -> {
                camera.position = eye
                camera.lookAt(target)
            }
            // Its back to the scan for a second and a half, then around in one second, without a step aside.
            Move.TURN -> {
                val turn = ((t - 1.5f) / 1f).coerceIn(0f, 1f)
                camera.position = target + away * 0.35f
                camera.lookAt(camera.position - turned(away, PI * (1 - turn)))
            }
        }
    }
}
