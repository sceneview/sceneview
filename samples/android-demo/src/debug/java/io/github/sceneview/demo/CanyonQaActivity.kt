package io.github.sceneview.demo

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.filament.Renderer
import com.google.android.filament.View as FilamentView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.demo.demos.CameraPathDemo
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Measures Canyon Flight (`5ddb2cb143`) on device from a true cold launch in either Day
 * (`--ez dark false`) or Dusk (`--ez dark true`): cold time-to-first-frame, 16 s cadence & GPU
 * frame times, memory PSS/heap, and paused full-screen rock & shadow photos verified via PixelCopy.
 */
class CanyonQaActivity : ComponentActivity(), CanyonQaObserver {

    private enum class Phase { STARTUP, MEASURE, DONE }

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

    private class PhotoCheck(
        val label: String,
        val seconds: Float,
        val drawn: Int,
        val blank: Boolean,
        val span: Int,
        val bitmap: Bitmap?,
    ) {
        val ok: Boolean get() = drawn > 0 && !blank
    }

    private var darkMode = false
    private var stepWait = false
    private var dayPackArg: String? = null

    private var startedMs = 0L
    private var canyonMs = -1L
    private var skyMs = -1L
    private var droneMs = -1L
    private var firstFrameMs = -1L
    private var coverLiftedMs = -1L
    private var sceneReadyMs = -1L

    private var currentSkyDark = false
    private var isSceneReady = false
    private var attachedPlayer: CameraPathPlayer? = null

    private var activePhase = Phase.STARTUP
    private var measuring = false
    private var phaseStartNs = 0L
    private var lastFrameNs = 0L
    private var phaseFrames = 0
    private var totalFrames = 0
    private val intervalsMs = ArrayList<Double>()
    private val gpuMs = ArrayList<Double>()
    private val history = Array(8) { Renderer.FrameInfo() }
    private val seenGpu = HashSet<Int>()

    private var reportText by mutableStateOf<String?>(null)
    private var pendingOk = false
    private var reportShots by mutableStateOf<List<Pair<String, Bitmap>>>(emptyList())
    private val copyThread = HandlerThread("CanyonCopy").apply { start() }
    private val copyHandler by lazy { Handler(copyThread.looper) }
    private val pendingCopies = AtomicInteger(0)

    private var nextReceiver: BroadcastReceiver? = null
    @Volatile
    private var nextSignal: CompletableDeferred<Unit>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        darkMode = intent?.getBooleanExtra("dark", false) == true
        stepWait = intent?.getBooleanExtra("qa_step_wait", false) == true
        dayPackArg = intent?.getStringExtra("day_pack")?.takeIf { it.isNotBlank() }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                nextSignal?.complete(Unit)
            }
        }
        nextReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(ACTION_NEXT),
            ContextCompat.RECEIVER_EXPORTED,
        )

        startedMs = SystemClock.elapsedRealtime()
        val lookLabel = if (darkMode) "nuit" else "jour"
        Log.i(TAG, "OUVERT look=$lookLabel ${Build.MODEL} android=${Build.VERSION.SDK_INT} hz=${display?.refreshRate}")
        val memStart = snapshotMem("${lookLabel}_depart")

        setContent {
            val report = reportText
            if (report != null) {
                ReportScreen(report)
            } else {
                SceneViewDemoTheme(darkTheme = darkMode) {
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
        nextReceiver?.let { runCatching { unregisterReceiver(it) } }
        copyThread.quitSafely()
        super.onDestroy()
    }

    override fun onPlayerAttached(player: CameraPathPlayer) {
        attachedPlayer = player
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
        if (hasSky && skyMs < 0) {
            skyMs = t; Log.i(TAG, "SKY_LOADED ${t}ms dark=$skyDark")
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
        totalFrames++
        if (firstFrameMs < 0) {
            firstFrameMs = SystemClock.elapsedRealtime() - startedMs
            Log.i(TAG, "FIRST_FRAME ${firstFrameMs}ms")
        }
        if (!measuring) return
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
        val look = if (darkMode) "nuit" else "jour"
        val waitLimit = SystemClock.elapsedRealtime() + 50_000L
        while (!isSceneReady && SystemClock.elapsedRealtime() < waitLimit) delay(30)
        val memReady = snapshotMem("${look}_pret")
        delay(2_000)

        // 16 s live flight cadence window (extend up to +10 s only if 0 frames arrived on slow software GPU)
        activePhase = Phase.MEASURE
        beginWindow()
        val endAt = SystemClock.elapsedRealtime() + 16_000L
        while (SystemClock.elapsedRealtime() < endAt || (phaseFrames == 0 && SystemClock.elapsedRealtime() < endAt + 10_000L)) {
            delay(200)
        }
        val cadence = endWindow(look)
        val memEnd = snapshotMem("${look}_fin")

        // Paused rock & shadow photos at explicit gorge/wall timestamps
        val shotTargets = if (darkMode) {
            listOf("03_crepuscule_gorge" to 1.3f, "04_crepuscule_mur" to 3.8f)
        } else {
            listOf("01_jour_gorge" to 1.3f, "02_jour_mur" to 9.8f)
        }
        val photos = ArrayList<PhotoCheck>(shotTargets.size)
        for ((name, sec) in shotTargets) {
            photos += capturePausedShot(name, sec)
        }

        val copyWait = SystemClock.elapsedRealtime() + 2_500L
        while (pendingCopies.get() > 0 && SystemClock.elapsedRealtime() < copyWait) delay(20)
        activePhase = Phase.DONE

        val mems = listOf(memStart, memReady, memEnd)
        val heat = if (Build.VERSION.SDK_INT >= 29) getSystemService(PowerManager::class.java).currentThermalStatus else -1
        val allPhotosOk = photos.all { it.ok }
        val thisOk = cadence.frames > 0 && cadence.validSurface && allPhotosOk
        val memSummary = mems.joinToString(" | ") {
            "${it.stage}:${fmt1(it.totalPssMb)}/${fmt1(it.graphicsMb)}/${fmt1(it.nativeHeapMb)}/${it.sysAvailMb}"
        }
        val photoSummary = photos.joinToString(" ") {
            "${it.label}=${it.drawn}f(span=${it.span},blank=${it.blank})"
        }
        val pack = String.format(
            Locale.ROOT,
            "look=%s;canyon=%d;sky=%d;drone=%d;f1=%d;cov=%d;rdy=%d;img=%d;fps=%.1f;med=%.1f;p90=%.1f;max=%.1f;gmed=%.1f;gp90=%.1f;gmax=%.1f;o33=%d;o50=%d;o100=%d;surf=%s;pss=%.1f->%.1f;gfx=%.1f->%.1f;heap=%.1f->%.1f;free=%d->%d;photos=%s;ok=%s",
            look, canyonMs, skyMs, droneMs, firstFrameMs, coverLiftedMs, sceneReadyMs,
            cadence.frames, cadence.fps, cadence.medMs, cadence.p90Ms, cadence.maxMs,
            cadence.gpuMedMs, cadence.gpuP90Ms, cadence.gpuMaxMs,
            cadence.over33, cadence.over50, cadence.over100, cadence.validSurface,
            memStart.totalPssMb, memEnd.totalPssMb,
            memReady.graphicsMb, memEnd.graphicsMb,
            memReady.nativeHeapMb, memEnd.nativeHeapMb,
            memStart.sysAvailMb, memEnd.sysAvailMb,
            photos.joinToString(",") { "${it.label}:${it.drawn}:${it.span}:${it.blank}" },
            thisOk,
        )

        if (!darkMode) {
            Log.i(TAG, "JOUR_PACK=$pack")
        }

        val dayMap = dayPackArg?.let(::parsePack)
        val bothOk = thisOk && (dayMap == null || dayMap["ok"] == "true")
        val table = buildReportTable(look, cadence, mems, photos, memSummary, photoSummary, heat, thisOk, dayMap, bothOk)
        table.lines().forEach { Log.i(TAG, "TABLE $it") }

        reportShots = photos.mapNotNull { p -> p.bitmap?.let { p.label to it } }
        pendingOk = if (darkMode) bothOk else thisOk
        reportText = table
        if (!darkMode) {
            Log.i(TAG, "CANYON-JOUR-FIN ok=$thisOk")
        }
    }

    private suspend fun capturePausedShot(label: String, seconds: Float): PhotoCheck {
        val player = attachedPlayer
        val framesBefore = totalFrames
        if (player != null) {
            player.pause()
            player.seekTo(seconds)
        }
        val frameWaitEnd = SystemClock.elapsedRealtime() + 4_000L
        while (totalFrames - framesBefore < 3 && SystemClock.elapsedRealtime() < frameWaitEnd) {
            delay(40)
        }
        delay(500)
        val drawnInStep = totalFrames - framesBefore
        val copyResult = grabPixelCopy()
        val blank = copyResult == null || copyResult.span < 6
        val span = copyResult?.span ?: 0
        val status = if (drawnInStep > 0 && !blank) "OK" else "NO_FRAMES_DRAWN"
        Log.i(
            TAG,
            "PHOTO $label status=$status t=${seconds}s drawn=$drawnInStep blank=$blank span=$span",
        )
        if (stepWait) {
            val gate = CompletableDeferred<Unit>()
            nextSignal = gate
            Log.i(TAG, "SHOT_READY $label")
            withTimeoutOrNull(12_000L) { gate.await() }
            nextSignal = null
        }
        return PhotoCheck(label, seconds, drawnInStep, blank, span, copyResult?.bitmap)
    }

    private class CopyResult(val bitmap: Bitmap, val span: Int)

    private suspend fun grabPixelCopy(): CopyResult? {
        val sv = surfaceViews(window.decorView).firstOrNull {
            it.holder.surface?.isValid == true && it.width > 0 && it.height > 0
        } ?: return null
        val full = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        val result = CompletableDeferred<CopyResult?>()
        pendingCopies.incrementAndGet()
        try {
            PixelCopy.request(sv, full, { res ->
                if (res == PixelCopy.SUCCESS) {
                    val span = computeLumaSpan(full)
                    val scaled = Bitmap.createScaledBitmap(
                        full,
                        (full.width / 2).coerceAtLeast(240),
                        (full.height / 2).coerceAtLeast(480),
                        true,
                    )
                    full.recycle()
                    result.complete(CopyResult(scaled, span))
                } else {
                    full.recycle()
                    result.complete(null)
                }
                pendingCopies.decrementAndGet()
            }, copyHandler)
        } catch (_: IllegalArgumentException) {
            full.recycle()
            pendingCopies.decrementAndGet()
            result.complete(null)
        }
        return withTimeoutOrNull(3_000L) { result.await() }
    }

    private fun computeLumaSpan(bmp: Bitmap): Int {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return 0
        val stepX = (w / 32).coerceAtLeast(1)
        val stepY = (h / 32).coerceAtLeast(1)
        var minL = 255
        var maxL = 0
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xff
                val g = (p shr 8) and 0xff
                val b = p and 0xff
                val l = (r * 30 + g * 59 + b * 11) / 100
                if (l < minL) minL = l
                if (l > maxL) maxL = l
                x += stepX
            }
            y += stepY
        }
        return maxL - minL
    }

    private fun beginWindow() {
        phaseFrames = 0
        lastFrameNs = 0L
        intervalsMs.clear()
        gpuMs.clear()
        seenGpu.clear()
        phaseStartNs = System.nanoTime()
        measuring = true
    }

    private fun endWindow(label: String): CadenceStats {
        measuring = false
        val seconds = (System.nanoTime() - phaseStartNs) / 1e9
        val sInt = intervalsMs.sorted()
        val sGpu = gpuMs.sorted()
        fun pct(xs: List<Double>, q: Double): Double =
            if (xs.isEmpty()) 0.0 else xs[((xs.size - 1) * q).toInt().coerceIn(0, xs.lastIndex)]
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

    private fun parsePack(raw: String): Map<String, String> =
        raw.split(';').mapNotNull { kv ->
            val idx = kv.indexOf('=')
            if (idx > 0) kv.substring(0, idx) to kv.substring(idx + 1) else null
        }.toMap()

    private fun fmt1(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    private fun buildReportTable(
        look: String,
        st: CadenceStats,
        mems: List<MemSnap>,
        photos: List<PhotoCheck>,
        memSummary: String,
        photoSummary: String,
        heat: Int,
        thisOk: Boolean,
        dayMap: Map<String, String>?,
        bothOk: Boolean,
    ): String = buildString {
        append("${Build.MODEL} Android ${Build.VERSION.RELEASE} ${display?.refreshRate?.toInt()} Hz heat=$heat\n")
        append("A froid (ms):\n")
        append("look  canyon   sky drone frame1 cover ready\n")
        if (dayMap != null) {
            append(
                String.format(
                    Locale.ROOT,
                    "%-5s %6s %5s %5s %6s %5s %5s\n",
                    "jour", dayMap["canyon"] ?: "?", dayMap["sky"] ?: "?", dayMap["drone"] ?: "?",
                    dayMap["f1"] ?: "?", dayMap["cov"] ?: "?", dayMap["rdy"] ?: "?",
                ),
            )
        }
        append(
            String.format(
                Locale.ROOT,
                "%-5s %6d %5d %5d %6d %5d %5d\n",
                look, canyonMs, skyMs, droneMs, firstFrameMs, coverLiftedMs, sceneReadyMs,
            ),
        )
        append("\nCadence (16 s):\n")
        append("look   img  i/s   med   p90   max gpuMed gpu90 gpuMax >33 >50 >100 surf\n")
        if (dayMap != null) {
            append(
                String.format(
                    Locale.ROOT,
                    "%-5s %4s %4s %5s %5s %5s %6s %5s %6s %3s %3s %4s %s\n",
                    "jour", dayMap["img"] ?: "?", dayMap["fps"] ?: "?",
                    dayMap["med"] ?: "?", dayMap["p90"] ?: "?", dayMap["max"] ?: "?",
                    dayMap["gmed"] ?: "?", dayMap["gp90"] ?: "?", dayMap["gmax"] ?: "?",
                    dayMap["o33"] ?: "?", dayMap["o50"] ?: "?", dayMap["o100"] ?: "?",
                    dayMap["surf"] ?: "?",
                ),
            )
        }
        append(
            String.format(
                Locale.ROOT,
                "%-5s %4d %4.1f %5.1f %5.1f %5.1f %6.1f %5.1f %6.1f %3d %3d %4d %s\n",
                st.label, st.frames, st.fps, st.medMs, st.p90Ms, st.maxMs,
                st.gpuMedMs, st.gpuP90Ms, st.gpuMaxMs, st.over33, st.over50, st.over100, st.validSurface,
            ),
        )
        append("\nMemoire (Mo):\n")
        if (dayMap != null) {
            append("jour  PSS=${dayMap["pss"]} gfx=${dayMap["gfx"]} heap=${dayMap["heap"]} free=${dayMap["free"]}\n")
        }
        append("moment      totPSS  natPSS  artPSS  gfxPSS natHeap sysFree\n")
        mems.forEach { m ->
            append(
                String.format(
                    Locale.ROOT,
                    "%-11s %6.1f  %6.1f  %6.1f  %6.1f  %6.1f  %6d\n",
                    m.stage, m.totalPssMb, m.nativePssMb, m.dalvikPssMb, m.graphicsMb, m.nativeHeapMb, m.sysAvailMb,
                ),
            )
        }
        append("Photos: $photoSummary\n")
        append("Mem($look): $memSummary\n")
        val finalOk = if (darkMode) bothOk else thisOk
        append(if (finalOk) "VERDICT: JOUR ET NUIT A FROID DESSINES\n" else "VERDICT: ECHEC (phase sans image)\n")
    }

    private fun surfaceViews(view: View): List<SurfaceView> = when (view) {
        is SurfaceView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { surfaceViews(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Composable
    private fun ReportScreen(report: String) {
        LaunchedEffect(report) {
            withFrameNanos { }
            withFrameNanos { }
            delay(3_200)
            if (darkMode) Log.i(TAG, "CANYON-FIN ok=$pendingOk")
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
                reportShots.forEach { (label, bmp) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Color.Black, fontSize = 9.sp)
                        Image(bmp.asImageBitmap(), label, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "CanyonQa"
        const val ACTION_NEXT = "io.github.sceneview.demo.QA_NEXT"
    }
}
