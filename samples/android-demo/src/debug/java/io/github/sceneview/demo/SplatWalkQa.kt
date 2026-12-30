package io.github.sceneview.demo

import android.app.ActivityManager
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Renderer
import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.SplatNode
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.sqrt

/** Factory resolved reflectively from [MainActivity] in debug builds (`--ez qa_splat_walk true`). */
object SplatWalkQaFactory {
    @JvmStatic
    fun create(activity: ComponentActivity): Any = SplatWalkQaRunner(activity)
}

/**
 * Automates the PR #6265 30-second walk inside the real [SplatPreviewDemo]:
 * cold open -> brutal zoom until touching camera -> pull back + fast orbit -> detail slider
 * 100% -> 10% -> 0% -> 5% -> 100%, logging drawn frame counts and `SplatDetail` verboseness.
 */
private class SplatWalkQaRunner(private val activity: ComponentActivity) : SplatWalkQaHook {

    private data class StepStats(
        val name: String,
        val frames: Int,
        val seconds: Double,
        val medMs: Double,
        val maxMs: Double,
        val gpuMedMs: Double,
        val splatsMin: Int,
        val splatsMax: Int,
        val asked: Int,
        val distStart: Float,
        val distEnd: Float,
    ) {
        val fps: Double get() = if (seconds > 0) frames / seconds else 0.0
    }

    private data class Shot(val label: String, val bitmap: Bitmap)

    private val createdMs = SystemClock.elapsedRealtime()
    private val history = Array(8) { Renderer.FrameInfo() }
    private val seenGpuIds = HashSet<Int>()

    private var sceneBounds: Rect? = null
    private var settingsBounds: Rect? = null
    private var sliderBounds: Rect? = null
    private var totalPoints = 0
    private var decodeMillis = 0L
    private var askedPoints = 0

    private var lastNode: SplatNode? = null
    private var lastCamera: CameraNode? = null
    private var lastFirstFrame: FirstFrameState? = null
    private val targetEstimate = Position(0f, 0.39f, 0f)

    private var firstDrawnLogged = false
    private var scrimLiftedLogged = false
    private var sceneReadyLogged = false
    private var firstDrawnShotTaken = false

    // Active measurement window (main thread only).
    private var activeStep: String? = null
    private var stepStartNs = 0L
    private var lastFrameNs = 0L
    private var stepFrames = 0
    private val intervalsMs = ArrayList<Double>()
    private val gpuMs = ArrayList<Double>()
    private var splatsMin = Int.MAX_VALUE
    private var splatsMax = 0
    private var distStart = -1f
    private var distEnd = -1f

    private val stats = ArrayList<StepStats>()
    private val shots = ArrayList<Shot>()
    private var reportText by mutableStateOf<String?>(null)
    private var pendingOk = false
    private var walkError: String? = null
    private var started = false

    init {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val verbose = Log.isLoggable("SplatDetail", Log.VERBOSE)
        Log.i(TAG, "OUVERT ${Build.MODEL} android=${Build.VERSION.SDK_INT} SplatDetailVerbose=$verbose")
    }

    override fun onSceneBounds(bounds: Rect) {
        if (bounds.width > 40f && bounds.height > 40f) sceneBounds = bounds
    }

    override fun onSettingsButtonBounds(bounds: Rect) {
        if (bounds.width > 10f && bounds.height > 10f) settingsBounds = bounds
    }

    override fun onSliderBounds(bounds: Rect) {
        val h = activity.window.decorView.height.toFloat().coerceAtLeast(1f)
        if (bounds.width > 40f && bounds.height > 10f && bounds.top >= 0f && bounds.bottom <= h + 4f) {
            sliderBounds = bounds
        }
    }

    override fun onScanLoaded(totalPoints: Int, decodeMillis: Long) {
        this.totalPoints = totalPoints
        this.decodeMillis = decodeMillis
        Log.i(TAG, "DECODE points=$totalPoints en ${decodeMillis}ms t=${elapsedMs()}ms")
    }

    override fun onSliderValues(askedPoints: Int, totalPoints: Int) {
        this.askedPoints = askedPoints
        if (totalPoints > 0) this.totalPoints = totalPoints
    }

    override fun onFrame(
        frameTimeNanos: Long,
        node: SplatNode?,
        camera: CameraNode,
        renderer: Renderer,
        firstFrame: FirstFrameState,
        drawnPoints: Int,
    ) {
        lastNode = node
        lastCamera = camera
        lastFirstFrame = firstFrame
        askedPoints = drawnPoints
        val drawn = node?.drawnSplatCount ?: 0

        if (!firstDrawnLogged && drawn > 0) {
            firstDrawnLogged = true
            Log.i(TAG, "PREMIERS_POINTS drawn=$drawn/$totalPoints t=${elapsedMs()}ms")
            if (!firstDrawnShotTaken) {
                firstDrawnShotTaken = true
                grabShot("1_froid_init")
            }
        }
        if (!scrimLiftedLogged && firstFrame.rendered.value) {
            scrimLiftedLogged = true
            Log.i(TAG, "COUVERTURE_LEVEE drawn=$drawn t=${elapsedMs()}ms")
        }
        if (!sceneReadyLogged && firstFrame.sceneReady.value) {
            sceneReadyLogged = true
            Log.i(TAG, "SCENE_PRETE drawn=$drawn t=${elapsedMs()}ms")
        }

        if (activeStep == null) return
        stepFrames++
        if (lastFrameNs != 0L && frameTimeNanos > lastFrameNs) {
            intervalsMs += (frameTimeNanos - lastFrameNs) / 1e6
        }
        lastFrameNs = frameTimeNanos
        if (drawn < splatsMin) splatsMin = drawn
        if (drawn > splatsMax) splatsMax = drawn
        val dist = length(camera.worldPosition - targetEstimate)
        if (distStart < 0f) distStart = dist
        distEnd = dist
        repeat(renderer.getFrameInfoHistory(history)) { i ->
            val info = history[i]
            if (info.gpuFrameDuration > 0 && seenGpuIds.add(info.frameId)) {
                gpuMs += info.gpuFrameDuration / 1e6
            }
        }
    }

    private fun elapsedMs() = SystemClock.elapsedRealtime() - createdMs

    private fun beginStep(name: String) {
        activeStep = name
        stepStartNs = System.nanoTime()
        lastFrameNs = 0L
        stepFrames = 0
        intervalsMs.clear()
        gpuMs.clear()
        splatsMin = Int.MAX_VALUE
        splatsMax = 0
        distStart = lastCamera?.let { length(it.worldPosition - targetEstimate) } ?: -1f
        distEnd = distStart
    }

    private fun endStep(): StepStats {
        val name = activeStep ?: "?"
        activeStep = null
        val seconds = (System.nanoTime() - stepStartNs) / 1e9
        val sMin = if (splatsMin == Int.MAX_VALUE) (lastNode?.drawnSplatCount ?: 0) else splatsMin
        val sMax = splatsMax.coerceAtLeast(sMin)
        val sortedInt = intervalsMs.sorted()
        val med = if (sortedInt.isEmpty()) 0.0 else sortedInt[sortedInt.size / 2]
        val max = sortedInt.lastOrNull() ?: 0.0
        val sortedGpu = gpuMs.sorted()
        val gMed = if (sortedGpu.isEmpty()) 0.0 else sortedGpu[sortedGpu.size / 2]
        val st = StepStats(
            name = name,
            frames = stepFrames,
            seconds = seconds,
            medMs = med,
            maxMs = max,
            gpuMedMs = gMed,
            splatsMin = sMin,
            splatsMax = sMax,
            asked = askedPoints,
            distStart = distStart,
            distEnd = distEnd,
        )
        stats += st
        val status = if (st.frames > 0) "OK" else "NO_FRAMES_DRAWN"
        Log.i(
            TAG,
            String.format(
                Locale.ROOT,
                "ETAPE %-11s status=%s drawn=%d fps=%.1f med=%.0fms max=%.0fms gpu=%.0fms splats=%d..%d asked=%d dist=%.2f->%.2f",
                st.name, status, st.frames, st.fps, st.medMs, st.maxMs, st.gpuMedMs,
                st.splatsMin, st.splatsMax, st.asked, st.distStart, st.distEnd,
            ),
        )
        return st
    }

    private fun grabShot(label: String) {
        val tv = findTextureView(activity.window.decorView) ?: return
        val full = tv.getBitmap(tv.width, tv.height) ?: return
        val w = (full.width / 3).coerceAtLeast(180)
        val h = (full.height / 3).coerceAtLeast(320)
        val scaled = Bitmap.createScaledBitmap(full, w, h, true)
        full.recycle()
        shots += Shot(label, scaled)
    }

    private fun findTextureView(view: View): TextureView? = when (view) {
        is TextureView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findTextureView(view.getChildAt(it)) }
        else -> null
    }

    @Composable
    override fun Overlay() {
        LaunchedEffect(Unit) {
            if (started) return@LaunchedEffect
            started = true
            runWalk()
        }
        val text = reportText
        if (text != null) {
            LaunchedEffect(text) {
                androidx.compose.runtime.withFrameNanos { }
                delay(250)
                Log.i(TAG, "SPLAT-WALK-FIN ok=$pendingOk")
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .safeDrawingPadding()
                    .padding(6.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text,
                    Modifier.horizontalScroll(rememberScrollState()),
                    Color.Black,
                    fontSize = 8.5.sp,
                    lineHeight = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    softWrap = false,
                )
                Spacer(Modifier.height(6.dp))
                shots.chunked(4).forEach { rowShots ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        rowShots.forEach { shot ->
                            Column(Modifier.weight(1f)) {
                                Text(shot.label, color = Color.Black, fontSize = 8.sp, maxLines = 1)
                                Image(
                                    shot.bitmap.asImageBitmap(),
                                    shot.label,
                                    Modifier.fillMaxWidth(),
                                    contentScale = ContentScale.FillWidth,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    private suspend fun runWalk() {
        try {
            // 1. Cold open until sceneReady, then 2s rest.
            beginStep("froid")
            val waitLimit = SystemClock.elapsedRealtime() + 40_000L
            while (lastFirstFrame?.sceneReady?.value != true && SystemClock.elapsedRealtime() < waitLimit) {
                delay(50)
            }
            Log.i(
                TAG,
                "FROID_FIN ready=${lastFirstFrame?.sceneReady?.value} rendered=${lastFirstFrame?.rendered?.value} drawn=${lastNode?.drawnSplatCount}",
            )
            delay(2_000)
            grabShot("2_froid_pret")
            endStep()

            val scene = sceneBounds ?: Rect(0f, 150f, activity.window.decorView.width.toFloat(), activity.window.decorView.height * 0.8f)
            val cx = (scene.left + scene.right) * 0.5f
            val cy = (scene.top + scene.bottom) * 0.48f
            val minDim = minOf(scene.width, scene.height).coerceAtLeast(400f)

            // 2. Brutal zoom until touching camera.
            beginStep("zoom")
            pinch(cx, cy, fromGap = minDim * 0.14f, toGap = minDim * 0.78f, durationMs = 550L)
            delay(350)
            pinch(cx, cy, fromGap = minDim * 0.25f, toGap = minDim * 0.75f, durationMs = 400L)
            delay(500)
            grabShot("3_zoom")
            endStep()

            // 3. Pull back + fast orbit.
            beginStep("orbite")
            pinch(cx, cy, fromGap = minDim * 0.78f, toGap = minDim * 0.15f, durationMs = 450L)
            delay(120)
            swipe(scene.left + scene.width * 0.82f, cy, scene.left + scene.width * 0.18f, cy, 260L)
            delay(80)
            swipe(scene.left + scene.width * 0.18f, cy, scene.left + scene.width * 0.82f, cy, 260L)
            delay(80)
            swipe(scene.left + scene.width * 0.82f, cy, scene.left + scene.width * 0.18f, cy, 260L)
            delay(450)
            grabShot("4_orbite")
            endStep()

            // 4. Open Settings sheet and drag slider: 100% -> 10% -> 0% -> 5% -> 100%.
            val btn = settingsBounds
            if (btn != null) {
                sliderBounds = null
                tap(btn.center.x, btn.center.y)
                val sheetLimit = SystemClock.elapsedRealtime() + 5_000L
                while (sliderBounds == null && SystemClock.elapsedRealtime() < sheetLimit) delay(50)
                delay(700)
            } else {
                walkError = "SETTINGS_BTN_MISSING"
                Log.e(TAG, "SETTINGS_BTN_MISSING")
            }

            val sb = sliderBounds
            if (sb != null && sb.width > 40f && totalPoints > 0) {
                var curFrac = (askedPoints.toFloat() / totalPoints).coerceIn(0f, 1f)

                beginStep("10pct")
                curFrac = dragSlider(sliderBounds ?: sb, curFrac, targetFrac = 0.10f, tolerance = 0.02f)
                delay(1_800)
                grabShot("5_10pct")
                endStep()

                beginStep("0pct")
                curFrac = dragSlider(sliderBounds ?: sb, curFrac, targetFrac = 0.0f, tolerance = 0.001f)
                delay(1_200)
                grabShot("6_0pct")
                endStep()

                beginStep("5pct")
                curFrac = dragSlider(sliderBounds ?: sb, curFrac, targetFrac = 0.05f, tolerance = 0.02f)
                delay(1_800)
                grabShot("7_5pct")
                endStep()

                beginStep("100pct")
                dragSlider(sliderBounds ?: sb, curFrac, targetFrac = 1.0f, tolerance = 0.001f)
                delay(2_800)
                grabShot("8_100pct")
                endStep()
            } else {
                walkError = "SLIDER_MISSING bounds=$sb total=$totalPoints"
                Log.e(TAG, "SLIDER_MISSING bounds=$sb total=$totalPoints")
            }
        } catch (t: Throwable) {
            walkError = t.toString()
            Log.e(TAG, "WALK_ERROR", t)
        }

        val info = ActivityManager.MemoryInfo().also { activity.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val heat = if (Build.VERSION.SDK_INT >= 29) activity.getSystemService(PowerManager::class.java).currentThermalStatus else -1
        val anyZero = stats.any { it.frames == 0 } || stats.size < 7 || walkError != null
        val verbose = Log.isLoggable("SplatDetail", Log.VERBOSE)
        val table = buildString {
            append("${Build.MODEL} Android ${Build.VERSION.RELEASE} SplatDetailV=$verbose\n")
            append("decode=${decodeMillis}ms total=$totalPoints memAvail=${info.availMem shr 20}MB heat=$heat\n")
            if (walkError != null) append("err=$walkError\n")
            append("%-8s %4s %4s %4s %4s %4s %11s %7s\n".format(
                "etape", "img", "i/s", "med", "max", "gpu", "splats", "dist",
            ))
            stats.forEach { st ->
                append(
                    String.format(
                        Locale.ROOT,
                        "%-8s %4d %4.1f %4.0f %4.0f %4.0f %5d..%5d %.2f>%.2f\n",
                        st.name, st.frames, st.fps, st.medMs, st.maxMs, st.gpuMedMs,
                        st.splatsMin / 1000, st.splatsMax / 1000, st.distStart, st.distEnd,
                    ),
                )
            }
            append(if (anyZero) "VERDICT: ECHEC (etape sans image)\n" else "VERDICT: TOUTES ETAPES DESSINEES\n")
        }
        table.lines().forEach { Log.i(TAG, "TABLE $it") }
        pendingOk = !anyZero
        reportText = table
    }

    private suspend fun tap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        sendSingle(MotionEvent.ACTION_DOWN, down, down, x, y)
        delay(50)
        sendSingle(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), x, y)
    }

    private suspend fun swipe(x0: Float, y0: Float, x1: Float, y1: Float, durationMs: Long) {
        val down = SystemClock.uptimeMillis()
        sendSingle(MotionEvent.ACTION_DOWN, down, down, x0, y0)
        val steps = (durationMs / 16L).coerceAtLeast(4L).toInt()
        for (i in 1..steps) {
            delay(16)
            val f = i.toFloat() / steps
            sendSingle(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
        }
        sendSingle(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), x1, y1)
    }

    private suspend fun pinch(cx: Float, cy: Float, fromGap: Float, toGap: Float, durationMs: Long) {
        val invSqrt2 = 1f / sqrt(2f)
        fun pair(gap: Float): Pair<Pair<Float, Float>, Pair<Float, Float>> {
            val h = gap * 0.5f * invSqrt2
            return (cx - h to cy - h) to (cx + h to cy + h)
        }
        val down = SystemClock.uptimeMillis()
        val p0 = pair(fromGap)
        sendMulti(MotionEvent.ACTION_DOWN, down, down, listOf(p0.first))
        delay(20)
        sendMulti(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), down, SystemClock.uptimeMillis(), listOf(p0.first, p0.second))
        val steps = (durationMs / 16L).coerceAtLeast(4L).toInt()
        for (i in 1..steps) {
            delay(16)
            val f = i.toFloat() / steps
            val p = pair(fromGap + (toGap - fromGap) * f)
            sendMulti(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), listOf(p.first, p.second))
        }
        val pEnd = pair(toGap)
        delay(16)
        sendMulti(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), down, SystemClock.uptimeMillis(), listOf(pEnd.first, pEnd.second))
        delay(16)
        sendMulti(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), listOf(pEnd.first))
    }

    private suspend fun dragSlider(bounds: Rect, fromFrac: Float, targetFrac: Float, tolerance: Float): Float {
        if (bounds.width <= 8f) return fromFrac
        // Material 3 Slider reserves a thumb inset (~28% of slider height) on each side of the track.
        val pad = (bounds.height * 0.28f).coerceAtMost(bounds.width * 0.12f)
        val trackLeft = bounds.left + pad
        val trackWidth = (bounds.width - 2f * pad).coerceAtLeast(10f)
        val cy = bounds.center.y
        fun xFor(frac: Float): Float = when {
            frac <= 0.0001f -> bounds.left + 2f
            frac >= 0.9999f -> bounds.right - 2f
            else -> (trackLeft + trackWidth * frac).coerceIn(bounds.left + 2f, bounds.right - 2f)
        }
        val x0 = xFor(fromFrac)
        var xCur = xFor(targetFrac)
        val down = SystemClock.uptimeMillis()
        sendSingle(MotionEvent.ACTION_DOWN, down, down, x0, cy)
        val steps = 12
        for (i in 1..steps) {
            delay(20)
            val x = x0 + (xCur - x0) * (i.toFloat() / steps)
            sendSingle(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), x, cy)
        }
        delay(45)
        // Refine 10% and 5% against the actual Compose slider state so thumb inset never skews them.
        if (targetFrac > 0.001f && targetFrac < 0.999f && totalPoints > 0) {
            repeat(8) {
                val actualFrac = askedPoints.toFloat() / totalPoints
                val err = targetFrac - actualFrac
                if (kotlin.math.abs(err) <= tolerance) return@repeat
                xCur = (xCur + err * trackWidth * 0.75f).coerceIn(bounds.left + 2f, bounds.right - 2f)
                sendSingle(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), xCur, cy)
                delay(40)
            }
        }
        sendSingle(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), xCur, cy)
        return if (totalPoints > 0) askedPoints.toFloat() / totalPoints else targetFrac
    }

    private fun sendSingle(action: Int, downTime: Long, eventTime: Long, x: Float, y: Float) {
        val ev = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        activity.window.decorView.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private fun sendMulti(action: Int, downTime: Long, eventTime: Long, pts: List<Pair<Float, Float>>) {
        val props = Array(pts.size) { i ->
            MotionEvent.PointerProperties().apply {
                id = i
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(pts.size) { i ->
            MotionEvent.PointerCoords().apply {
                x = pts[i].first
                y = pts[i].second
                pressure = 1f
                size = 1f
            }
        }
        val ev = MotionEvent.obtain(
            downTime, eventTime, action, pts.size, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        activity.window.decorView.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private companion object {
        const val TAG = "SplatWalk"
    }
}
