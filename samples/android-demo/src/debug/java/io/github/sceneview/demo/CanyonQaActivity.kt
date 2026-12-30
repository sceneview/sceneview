package io.github.sceneview.demo

import android.app.ActivityManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.filament.Renderer
import com.google.android.filament.View as FilamentView
import io.github.sceneview.demo.demos.CameraPathDemo
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Measures PR #6323 (Canyon Flight) on device: cold time-to-first-frame, day and dusk/night frame
 * rates & GPU frame times, and process/graphics memory across both looks.
 */
class CanyonQaActivity : ComponentActivity(), CanyonQaObserver {

    private enum class Phase { STARTUP, DAY, NIGHT, DONE }

    private class CadenceStats(
        val label: String,
        val frames: Int,
        val seconds: Double,
        val medMs: Double,
        val p90Ms: Double,
        val maxMs: Double,
        val gpuMedMs: Double,
        val gpuP90Ms: Double,
        val gpuMaxMs: Double,
        val over33: Int,
        val over50: Int,
        val over100: Int,
        val validSurface: Boolean,
    ) {
        val fps: Double get() = if (seconds > 0) frames / seconds else 0.0
    }

    private class MemSnap(
        val stage: String,
        val totalPssMb: Double,
        val nativePssMb: Double,
        val dalvikPssMb: Double,
        val graphicsMb: Double,
        val nativeHeapMb: Double,
        val sysAvailMb: Long,
    )

    private var startedMs = 0L
    private var canyonMs = -1L
    private var skyDayMs = -1L
    private var droneMs = -1L
    private var firstFrameMs = -1L
    private var coverLiftedMs = -1L
    private var sceneReadyMs = -1L
    private var duskSwapMs = -1L

    private var isDarkTheme by mutableStateOf(false)
    private var currentSkyDark = false
    private var isSceneReady = false

    private var activePhase = Phase.STARTUP
    private var measurePhase: Phase? = null
    private var phaseStartNs = 0L
    private var lastFrameNs = 0L
    private var phaseFrames = 0
    private val intervalsMs = ArrayList<Double>()
    private val gpuMs = ArrayList<Double>()
    private val history = Array(8) { Renderer.FrameInfo() }
    private val seenGpu = HashSet<Int>()

    private var reportText by mutableStateOf<String?>(null)
    private var pendingOk = false
    private var dayShot by mutableStateOf<Bitmap?>(null)
    private var nightShot by mutableStateOf<Bitmap?>(null)
    private val copyThread = HandlerThread("CanyonCopy").apply { start() }
    private val copyHandler by lazy { Handler(copyThread.looper) }
    private val pendingCopies = AtomicInteger(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        startedMs = SystemClock.elapsedRealtime()
        Log.i(TAG, "OUVERT ${Build.MODEL} android=${Build.VERSION.SDK_INT} hz=${display?.refreshRate}")
        val memStart = snapshotMem("depart")

        setContent {
            val report = reportText
            if (report != null) {
                ReportScreen(report)
            } else {
                SceneViewDemoTheme(darkTheme = isDarkTheme) {
                    CompositionLocalProvider(LocalCanyonQaObserver provides this) {
                        Box(Modifier.fillMaxSize()) {
                            CameraPathDemo(onBack = { finish() })
                        }
                    }
                }
                LaunchedEffect(Unit) { runMeasure(memStart) }
            }
        }
    }

    override fun onDestroy() {
        copyThread.quitSafely()
        super.onDestroy()
    }

    override fun onMilestones(
        hasCanyon: Boolean,
        hasSky: Boolean,
        hasDrone: Boolean,
        skyDark: Boolean,
        rendered: Boolean,
        sceneReady: Boolean,
    ) {
        val t = SystemClock.elapsedRealtime() - startedMs
        if (hasCanyon && canyonMs < 0) {
            canyonMs = t; Log.i(TAG, "CANYON_BUILT ${t}ms")
        }
        if (hasSky && skyDayMs < 0) {
            skyDayMs = t; Log.i(TAG, "SKY_DAY ${t}ms")
        }
        if (hasDrone && droneMs < 0) {
            droneMs = t; Log.i(TAG, "DRONE_LOADED ${t}ms")
        }
        if (rendered && coverLiftedMs < 0) {
            coverLiftedMs = t; Log.i(TAG, "COVER_LIFTED ${t}ms")
        }
        if (sceneReady && sceneReadyMs < 0) {
            sceneReadyMs = t; Log.i(TAG, "SCENE_READY ${t}ms")
        }
        isSceneReady = sceneReady
        currentSkyDark = skyDark
    }

    override fun onFrame(frameTimeNanos: Long, view: FilamentView, renderer: Renderer, skyDark: Boolean) {
        currentSkyDark = skyDark
        if (firstFrameMs < 0) {
            firstFrameMs = SystemClock.elapsedRealtime() - startedMs
            Log.i(TAG, "FIRST_FRAME ${firstFrameMs}ms")
        }
        if (measurePhase != activePhase) return
        phaseFrames++
        if (lastFrameNs != 0L && frameTimeNanos > lastFrameNs) {
            intervalsMs += (frameTimeNanos - lastFrameNs) / 1e6
        }
        lastFrameNs = frameTimeNanos
        repeat(renderer.getFrameInfoHistory(history)) { i ->
            val info = history[i]
            if (info.gpuFrameDuration > 0 && seenGpu.add(info.frameId)) {
                gpuMs += info.gpuFrameDuration / 1e6
            }
        }
    }

    private suspend fun runMeasure(memStart: MemSnap) {
        val waitLimit = SystemClock.elapsedRealtime() + 45_000L
        while (!isSceneReady && SystemClock.elapsedRealtime() < waitLimit) delay(30)
        val memDayReady = snapshotMem("jour_pret")
        delay(2_000)

        // Day cadence (16 s)
        activePhase = Phase.DAY
        beginWindow(Phase.DAY)
        delay(6_000)
        captureSurface { dayShot = it }
        delay(10_000)
        val day = endWindow("jour")
        val memDayEnd = snapshotMem("jour_fin")

        // Switch live to dusk / night
        val swapStart = SystemClock.elapsedRealtime()
        isDarkTheme = true
        val swapLimit = swapStart + 20_000L
        while (!currentSkyDark && SystemClock.elapsedRealtime() < swapLimit) delay(30)
        duskSwapMs = SystemClock.elapsedRealtime() - swapStart
        Log.i(TAG, "DUSK_SWAP ${duskSwapMs}ms skyDark=$currentSkyDark")
        val memNightReady = snapshotMem("nuit_pret")
        delay(2_000)

        // Night cadence (16 s; extend up to +10 s only if 0 frames landed yet on software GPU)
        activePhase = Phase.NIGHT
        beginWindow(Phase.NIGHT)
        delay(6_000)
        captureSurface { nightShot = it }
        val nightEnd = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < nightEnd || (phaseFrames == 0 && SystemClock.elapsedRealtime() < nightEnd + 10_000L)) {
            delay(200)
        }
        val night = endWindow("nuit")
        val memNightEnd = snapshotMem("nuit_fin")

        val copyWait = SystemClock.elapsedRealtime() + 2_500L
        while (pendingCopies.get() > 0 && SystemClock.elapsedRealtime() < copyWait) delay(20)
        activePhase = Phase.DONE

        val mems = listOf(memStart, memDayReady, memDayEnd, memNightReady, memNightEnd)
        val heat = if (Build.VERSION.SDK_INT >= 29) getSystemService(PowerManager::class.java).currentThermalStatus else -1
        val ok = day.frames > 0 && night.frames > 0 && day.validSurface && night.validSurface

        val table = buildString {
            append("${Build.MODEL} Android ${Build.VERSION.RELEASE} ${display?.refreshRate?.toInt()} Hz heat=$heat\n")
            append("Premiere image (ms): canyon=$canyonMs sky=$skyDayMs drone=$droneMs frame1=$firstFrameMs cover=$coverLiftedMs ready=$sceneReadyMs duskSwap=$duskSwapMs\n\n")
            append("%-6s %4s %5s %5s %5s %5s %6s %6s %6s %4s %4s %4s %s\n".format(
                "look", "img", "i/s", "med", "p90", "max", "gpuMed", "gpu90", "gpuMax", ">33", ">50", ">100", "surf",
            ))
            listOf(day, night).forEach { s ->
                append(
                    String.format(
                        Locale.ROOT,
                        "%-6s %4d %5.1f %5.1f %5.1f %5.1f %6.1f %6.1f %6.1f %4d %4d %4d %s\n",
                        s.label, s.frames, s.fps, s.medMs, s.p90Ms, s.maxMs,
                        s.gpuMedMs, s.gpuP90Ms, s.gpuMaxMs, s.over33, s.over50, s.over100, s.validSurface,
                    ),
                )
            }
            append("\nMemoire (Mo):\n")
            append("%-10s %7s %7s %7s %7s %7s %7s\n".format("moment", "totPSS", "natPSS", "artPSS", "gfxPSS", "natHeap", "sysFree"))
            mems.forEach { m ->
                append(
                    String.format(
                        Locale.ROOT,
                        "%-10s %7.1f %7.1f %7.1f %7.1f %7.1f %7d\n",
                        m.stage, m.totalPssMb, m.nativePssMb, m.dalvikPssMb, m.graphicsMb, m.nativeHeapMb, m.sysAvailMb,
                    ),
                )
            }
            append(if (ok) "\nVERDICT: JOUR ET NUIT DESSINES\n" else "\nVERDICT: ECHEC (aucune image sur un look)\n")
        }
        table.lines().forEach { Log.i(TAG, "TABLE $it") }
        pendingOk = ok
        reportText = table
    }

    private fun beginWindow(phase: Phase) {
        intervalsMs.clear()
        gpuMs.clear()
        phaseFrames = 0
        lastFrameNs = 0L
        phaseStartNs = System.nanoTime()
        measurePhase = phase
    }

    private fun endWindow(label: String): CadenceStats {
        measurePhase = null
        val seconds = (System.nanoTime() - phaseStartNs) / 1e9
        val sInt = intervalsMs.sorted()
        val sGpu = gpuMs.sorted()
        fun pct(list: List<Double>, p: Double) =
            if (list.isEmpty()) 0.0 else list[((list.size - 1) * p).toInt()]
        val valid = surfaceViews(window.decorView).any { it.holder.surface?.isValid == true && it.width > 0 && it.height > 0 }
        val st = CadenceStats(
            label = label,
            frames = phaseFrames,
            seconds = seconds,
            medMs = pct(sInt, 0.5),
            p90Ms = pct(sInt, 0.9),
            maxMs = sInt.lastOrNull() ?: 0.0,
            gpuMedMs = pct(sGpu, 0.5),
            gpuP90Ms = pct(sGpu, 0.9),
            gpuMaxMs = sGpu.lastOrNull() ?: 0.0,
            over33 = sInt.count { it > 33.4 },
            over50 = sInt.count { it > 50.0 },
            over100 = sInt.count { it > 100.0 },
            validSurface = valid,
        )
        Log.i(
            TAG,
            String.format(
                Locale.ROOT,
                "CADENCE %s status=%s drawn=%d fps=%.1f med=%.1fms p90=%.1fms max=%.1fms gpuMed=%.1fms valid=%s",
                st.label, if (st.frames > 0) "OK" else "NO_FRAMES_DRAWN", st.frames, st.fps,
                st.medMs, st.p90Ms, st.maxMs, st.gpuMedMs, st.validSurface,
            ),
        )
        return st
    }

    private fun snapshotMem(stage: String): MemSnap {
        val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val am = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val gfxKb = mi.getMemoryStat("summary.graphics")?.toDoubleOrNull() ?: 0.0
        val snap = MemSnap(
            stage = stage,
            totalPssMb = mi.totalPss / 1024.0,
            nativePssMb = mi.nativePss / 1024.0,
            dalvikPssMb = mi.dalvikPss / 1024.0,
            graphicsMb = gfxKb / 1024.0,
            nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0),
            sysAvailMb = am.availMem shr 20,
        )
        Log.i(
            TAG,
            String.format(
                Locale.ROOT,
                "MEM %s totalPSS=%.1fMB nativePSS=%.1fMB gfx=%.1fMB nativeHeap=%.1fMB sysAvail=%dMB",
                snap.stage, snap.totalPssMb, snap.nativePssMb, snap.graphicsMb, snap.nativeHeapMb, snap.sysAvailMb,
            ),
        )
        return snap
    }

    private fun captureSurface(onBitmap: (Bitmap) -> Unit) {
        val sv = surfaceViews(window.decorView).firstOrNull {
            it.holder.surface?.isValid == true && it.width > 0 && it.height > 0
        } ?: return
        val full = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        pendingCopies.incrementAndGet()
        try {
            PixelCopy.request(sv, full, { res ->
                if (res == PixelCopy.SUCCESS) {
                    val scaled = Bitmap.createScaledBitmap(full, (full.width / 2).coerceAtLeast(240), (full.height / 2).coerceAtLeast(480), true)
                    full.recycle()
                    onBitmap(scaled)
                } else {
                    full.recycle()
                }
                pendingCopies.decrementAndGet()
            }, copyHandler)
        } catch (_: IllegalArgumentException) {
            full.recycle()
            pendingCopies.decrementAndGet()
        }
    }

    private fun surfaceViews(view: View): List<SurfaceView> = when (view) {
        is SurfaceView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { surfaceViews(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Composable
    private fun ReportScreen(report: String) {
        LaunchedEffect(report) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            kotlinx.coroutines.delay(3_200)
            Log.i(TAG, "CANYON-FIN ok=$pendingOk")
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
                report,
                Modifier.horizontalScroll(rememberScrollState()),
                Color.Black,
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                fontFamily = FontFamily.Monospace,
                softWrap = false,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                dayShot?.let { bmp ->
                    Column(Modifier.weight(1f)) {
                        Text("Jour", color = Color.Black, fontSize = 10.sp)
                        Image(bmp.asImageBitmap(), "Jour", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    }
                }
                nightShot?.let { bmp ->
                    Column(Modifier.weight(1f)) {
                        Text("Nuit", color = Color.Black, fontSize = 10.sp)
                        Image(bmp.asImageBitmap(), "Nuit", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "CanyonQa"
    }
}
