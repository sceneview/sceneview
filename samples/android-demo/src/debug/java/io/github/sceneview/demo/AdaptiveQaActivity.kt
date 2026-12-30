@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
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
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.LocalAdaptiveSavings
import io.github.sceneview.LocalRenderQuality
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParser
import io.github.sceneview.demo.demos.withoutHaze
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.SplatNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Measures PR #6160 (`RenderQuality.Adaptive`) on slow 3D scenes, an everyday Studio scene, and a
 * Gaussian splat scan (`#6265` interaction): touch-time FPS, 2-frame sharpness recovery without
 * flashes, and behavior when a scan shares the scene.
 */
class AdaptiveQaActivity : ComponentActivity() {

    private class Trial(
        val name: String,
        val isAdaptive: Boolean = true,
        val saving: AdaptiveSavings? = null,
        val drags: Int = 4,
        val isShot: Boolean = false,
        val scanAdaptiveDetail: Boolean = true,
        val withModel: Boolean = false,
    )

    private class Subject(
        val name: String,
        val model: String? = null,
        val splat: String? = null,
        val isStudio: Boolean = false,
        val orbitRadius: Float = 1.9f,
        val targetY: Float = 0.4f,
        val trials: List<Trial>,
    )

    private val modelTrials = listOf(
        Trial("normal", isAdaptive = false),
        Trial("67%", saving = AdaptiveSavings(resolutionScale = 0.67f)),
        Trial("50%", saving = AdaptiveSavings(resolutionScale = 0.50f), isShot = true),
        Trial("adaptatif", drags = 7, isShot = true),
        Trial("normal 2", isAdaptive = false),
    )

    private val scanTrials = listOf(
        Trial("scan norm", isAdaptive = false, scanAdaptiveDetail = true),
        Trial("scan ad", isAdaptive = true, drags = 6, isShot = true, scanAdaptiveDetail = true),
        Trial("scan fix", isAdaptive = true, drags = 6, isShot = true, scanAdaptiveDetail = false),
        Trial("scan+glb", isAdaptive = true, drags = 6, isShot = true, scanAdaptiveDetail = true, withModel = true),
    )

    private val subjects = listOf(
        Subject("car", model = "models/khronos_car_concept.glb", orbitRadius = 1.95f, targetY = 0.25f, trials = modelTrials),
        Subject("casque", model = "models/moto_helmet_v2.glb", isStudio = true, trials = modelTrials),
        Subject("oiseau", model = "models/phoenix_bird.glb", isStudio = true, trials = modelTrials),
        Subject("scan", splat = "splats/raccoon_family.spz", orbitRadius = 1.65f, targetY = 0.4f, trials = scanTrials),
    )

    private class Frame(val drag: Int, val afterUp: Int, val at: Long, val scale: Float)
    private class Strip(val label: String, val bitmap: Bitmap, val flashInfo: String)

    // Main thread only.
    private val frames = ArrayList<Frame>()
    private var drag = 0
    private var afterUp = LAST
    private var presented = 0L
    private var shotCount = 0
    private var anyZeroFrames = false
    private val table = StringBuilder()
    private val strips = ArrayList<Strip>()
    private var reportPage by mutableIntStateOf(0)
    private var pageReceiver: BroadcastReceiver? = null
    private var surfaceCopyHook: ((Int, Float) -> Unit)? = null
    private val copyThread = HandlerThread("AdaptiveCopy").apply { start() }
    private val copyHandler by lazy { Handler(copyThread.looper) }

    private fun log(line: String) = Log.i(TAG, line).let { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        log("OUVERT ${Build.MODEL} android=${Build.VERSION.SDK_INT} hz=${display?.refreshRate}")
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val pageCount = 1 + (strips.size + 1) / 2
                if (pageCount > 1) reportPage = (reportPage + 1) % pageCount
            }
        }
        pageReceiver = receiver
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter(ACTION_NEXT_PAGE), ContextCompat.RECEIVER_EXPORTED,
        )
        setContent {
            var report by remember { mutableStateOf<String?>(null) }
            var subject by remember { mutableIntStateOf(0) }
            Box(Modifier.fillMaxSize().background(Color(0xFFE9E9EC))) {
                report?.let { Report(it) } ?: key(subject) {
                    Scene(subjects[subject]) {
                        if (subject < subjects.lastIndex) subject++ else report = head() + table
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        pageReceiver?.let { runCatching { unregisterReceiver(it) } }
        copyThread.quitSafely()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_SPACE) {
            val pageCount = 1 + (strips.size + 1) / 2
            if (pageCount > 1) reportPage = (reportPage + 1) % pageCount
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun head() = "${Build.MODEL} Android ${Build.VERSION.RELEASE} ${display?.refreshRate?.toInt()} Hz\n" +
        "i/s sous le doigt, geste par geste ; (definition)\nretour = ms 1re/2e image apres doigt\n\n"

    @Composable
    private fun Report(report: String) {
        LaunchedEffect(Unit) {
            report.lines().forEach { log("TABLE $it") }
            androidx.compose.runtime.withFrameNanos { }
            delay(250)
            log("ADAPTATIF-FIN ok=${!anyZeroFrames} strips=${strips.size}")
        }
        val stripPages = strips.chunked(2)
        val totalPages = 1 + stripPages.size
        val page = reportPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        Column(Modifier.safeDrawingPadding().padding(6.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Page ${page + 1}/$totalPages", color = Color.Black, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                if (totalPages > 1) {
                    Button(onClick = { reportPage = (page + 1) % totalPages }) { Text("Suivant") }
                }
            }
            Spacer(Modifier.height(4.dp))
            if (page == 0) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        report,
                        Modifier.horizontalScroll(rememberScrollState()),
                        Color.Black,
                        fontSize = 8.5.sp,
                        lineHeight = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                    )
                }
            } else {
                val pair = stripPages.getOrNull(page - 1).orEmpty()
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { strip ->
                        Text("${strip.label}  [${strip.flashInfo}]", color = Color.Black, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Image(
                            strip.bitmap.asImageBitmap(),
                            strip.label,
                            Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Scene(subject: Subject, onDone: () -> Unit) {
        val engine = rememberEngine()
        val modelLoader = rememberModelLoader(engine)
        val view = rememberView(engine)
        val renderInvalidator = rememberRenderInvalidator()
        var index by remember { mutableIntStateOf(0) }
        val trial = subject.trials[index]
        val isReady = remember { booleanArrayOf(false) }
        var scanCloud by remember { mutableStateOf<SplatCloud?>(null) }
        val splatNodeRef = remember { arrayOfNulls<SplatNode>(1) }
        val opened = remember { SystemClock.elapsedRealtime() }

        LaunchedEffect(subject) {
            subject.splat?.let { path ->
                scanCloud = withContext(Dispatchers.Default) {
                    val bytes = assets.open(path).use { it.readBytes() }
                    SplatParser.parse(bytes).withoutHaze(0.01f)
                }
            }
        }

        LaunchedEffect(trial.scanAdaptiveDetail, splatNodeRef[0]) {
            splatNodeRef[0]?.adaptiveDetail = trial.scanAdaptiveDetail
        }

        CompositionLocalProvider(
            LocalRenderQuality provides if (trial.isAdaptive) RenderQuality.Adaptive else RenderQuality.Default,
            LocalAdaptiveSavings provides trial.saving,
        ) {
            val onTouch: (MotionEvent, Any?) -> Boolean = { event, _ ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { drag++; afterUp = 0 }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> afterUp = 1
                }
                false
            }
            val onFrame: (Long) -> Unit = { time ->
                presented++
                val options = view.dynamicResolutionOptions
                val scale = if (options.enabled) options.maxScale else 1f
                if (afterUp < LAST) {
                    frames += Frame(drag, afterUp, time, scale)
                    if (afterUp > 0) afterUp++
                }
                surfaceCopyHook?.invoke(afterUp, scale)
            }
            val content: @Composable SceneScope.() -> Unit = {
                if (!subject.isStudio) ContactShadow(size = Size(1.3f, 0f, 1.3f), intensity = 0.34f)
                subject.model?.let { path ->
                    rememberModelInstance(modelLoader, path)?.let {
                        ModelNode(
                            it, autoAnimate = false, scaleToUnits = 1f, centerOrigin = Position(y = -1f),
                            rotation = Rotation(y = 25f), apply = { isReady[0] = true },
                        )
                    }
                }
                scanCloud?.let { cloud ->
                    SplatNode(
                        splatCloud = cloud,
                        scaleToUnits = 1f,
                        centerOrigin = Position(y = -1f),
                        rotation = Rotation(y = -13f),
                        apply = {
                            splatNodeRef[0] = this
                            adaptiveDetail = trial.scanAdaptiveDetail
                            isReady[0] = true
                        },
                    )
                }
                if (trial.withModel) {
                    rememberModelInstance(modelLoader, "models/moto_helmet_v2.glb")?.let {
                        ModelNode(it, autoAnimate = false, scaleToUnits = 0.65f, position = Position(0.45f, 0.32f, 0.25f))
                    }
                }
            }
            if (subject.isStudio) SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                view = view,
                stage = SceneStage.Studio,
                renderInvalidator = renderInvalidator,
                onTouchEvent = onTouch,
                onFrame = onFrame,
                content = content,
            ) else SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                view = view,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = subject.splat == null,
                autoCenterContent = false,
                renderInvalidator = renderInvalidator,
                cameraManipulator = rememberCameraManipulator(
                    orbitRadius = subject.orbitRadius,
                    targetPosition = Position(0f, subject.targetY, 0f),
                ),
                onTouchEvent = onTouch,
                onFrame = onFrame,
                content = content,
            )
        }
        Text(
            "${subject.name} ${index + 1}/${subject.trials.size} ${trial.name}",
            Modifier.safeDrawingPadding().padding(8.dp),
            Color.Black,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
        LaunchedEffect(subject) {
            while (!isReady[0] && SystemClock.elapsedRealtime() - opened < 45_000) delay(20)
            // Kick OnDemand SurfaceView/TextureView once ready so still Studio scenes draw at once.
            val beforeWake = presented
            var kicks = 0
            while (presented == beforeWake && SystemClock.elapsedRealtime() - opened < 55_000) {
                renderInvalidator.requestRender()
                window.decorView.invalidate()
                kicks++
                delay(150)
            }
            log("PRET ${subject.name} ready=${isReady[0]} frames=$presented kicks=$kicks en ${SystemClock.elapsedRealtime() - opened}ms")
            table.append("${subject.name} (${SystemClock.elapsedRealtime() - opened} ms)\n")
            delay(800)
            for (i in subject.trials.indices) {
                index = i
                splatNodeRef[0]?.adaptiveDetail = subject.trials[i].scanAdaptiveDetail
                renderInvalidator.requestRender()
                delay(400)
                frames.clear()
                drag = 0
                val trialStart = SystemClock.elapsedRealtime()
                for (d in 0 until subject.trials[i].drags) {
                    swipe(toRight = d % 2 == 0, millis = 350L) {
                        // On ultra-slow software GPUs (>400ms/frame), hold drag 0 until one frame lands so slow trials never record 0 images.
                        if (d == 0 && frames.none { it.afterUp == 0 }) {
                            val holdLimit = SystemClock.elapsedRealtime() + 6_000L
                            while (frames.none { it.afterUp == 0 } && SystemClock.elapsedRealtime() < holdLimit) {
                                renderInvalidator.requestRender()
                                delay(40)
                            }
                        }
                    }
                    delay(550)
                    // Keep ultra-slow software emulator within CI rehearsal bounds without skewing A05s.
                    if (d >= 3 && SystemClock.elapsedRealtime() - trialStart > 18_000) break
                }
                write(subject, subject.trials[i])
                if (subject.trials[i].isShot) shoot(subject, subject.trials[i]) { renderInvalidator.requestRender() }
            }
            table.append('\n')
            onDone()
        }
    }

    private fun write(subject: Subject, trial: Trial) {
        if (frames.isEmpty()) anyZeroFrames = true
        val drags = frames.groupBy { it.drag }.toSortedMap().values.map { all ->
            val down = all.filter { it.afterUp == 0 }
            val held = all.filter { it.afterUp <= 1 }
            val gaps = held.zipWithNext { a, b -> (b.at - a.at) / 1e6 }
            val after = (1..2).map { n -> all.zipWithNext().firstOrNull { it.second.afterUp == n }?.let { (it.second.at - it.first.at) / 1e6 } }
            Triple(if (gaps.isEmpty()) null else 1_000 / gaps.average(), down.map { it.scale }.minOrNull() ?: all.minOf { it.scale }, after)
        }
        fun Double?.text(format: String = "%.0f") = if (this == null) "-" else format.format(Locale.ROOT, this)
        val kept = drags.drop(if (trial.isAdaptive && trial.saving == null && drags.size > 3) 3 else 1).mapNotNull { it.first }
        val row = "%-10s %5s | ret %-7s | %s".format(
            Locale.ROOT,
            trial.name,
            (if (kept.isEmpty()) null else kept.average()).text("%.1f"),
            (0..1).joinToString("/") { n -> drags.mapNotNull { it.third[n] }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }.text() },
            drags.joinToString(" ") { "${it.first.text()}(${"%.0f".format(Locale.ROOT, it.second * 100)})" },
        )
        val heat = if (Build.VERSION.SDK_INT >= 29) getSystemService(PowerManager::class.java).currentThermalStatus else -1
        val status = if (frames.isNotEmpty()) "OK" else "NO_FRAMES_DRAWN"
        log("BILAN ${subject.name} $row images=${frames.size} status=$status chaleur=$heat")
        table.append("  ").append(row).append(if (frames.isEmpty()) " [NO_DRAW]" else "").append('\n')
    }

    private suspend fun swipe(toRight: Boolean, millis: Long, holding: suspend () -> Unit = {}) {
        val view = window.decorView
        val from = view.width * if (toRight) 0.34f else 0.66f
        val by = view.width * if (toRight) 0.32f else -0.32f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, view.height * 0.62f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from)
        val moves = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                send(MotionEvent.ACTION_MOVE, from + by * ((SystemClock.uptimeMillis() - down) / millis.toFloat()).coerceAtMost(1f))
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        Choreographer.getInstance().postFrameCallback(moves)
        delay(millis)
        holding()
        Choreographer.getInstance().removeFrameCallback(moves)
        send(MotionEvent.ACTION_UP, from + by)
    }

    /**
     * One more untimed drag capturing 6 native-pixel crops (`avant`, `pendant`, `apres 1..3`,
     * `au repos`) from either [TextureView] or [SurfaceView] (`PixelCopy`), and checks for flashes.
     */
    private suspend fun shoot(subject: Subject, trial: Trial, requestRender: () -> Unit) {
        val texture = textureView(window.decorView)
        val surface = if (texture == null) surfaceView(window.decorView) else null
        if (texture == null && surface == null) {
            log("STRIP_SKIP ${subject.name} ${trial.name}: no render view")
            return
        }
        val shots = ArrayList<Pair<String, Bitmap>>()
        val pendingCopies = AtomicInteger(0)
        var phase = "avant"
        var afterCount = 0

        fun cropTile(full: Bitmap, name: String) {
            val side = minOf(full.width / 2, full.height / 2, 340)
            val x = ((full.width - side) / 2).coerceAtLeast(0)
            val y = (if (subject.isStudio) (full.height - side) / 2 else (full.height * 0.30f).toInt())
                .coerceIn(0, (full.height - side).coerceAtLeast(0))
            val tile = Bitmap.createBitmap(full, x, y, side, side)
            full.recycle()
            synchronized(shots) { shots += name to tile }
        }

        fun takeSync(name: String) {
            if (texture != null) {
                texture.getBitmap(texture.width, texture.height)?.let { cropTile(it, name) }
            } else if (surface != null && surface.width > 0 && surface.height > 0 && surface.holder.surface?.isValid == true) {
                val bmp = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
                pendingCopies.incrementAndGet()
                try {
                    PixelCopy.request(surface, bmp, { res ->
                        if (res == PixelCopy.SUCCESS) cropTile(bmp, name) else bmp.recycle()
                        pendingCopies.decrementAndGet()
                    }, copyHandler)
                } catch (_: IllegalArgumentException) {
                    bmp.recycle()
                    pendingCopies.decrementAndGet()
                }
            }
        }

        takeSync("avant")
        val listener = texture?.surfaceTextureListener
        if (texture != null) {
            texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { listener?.onSurfaceTextureAvailable(s, w, h) }
                override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) { listener?.onSurfaceTextureSizeChanged(s, w, h) }
                override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = listener?.onSurfaceTextureDestroyed(s) ?: true
                override fun onSurfaceTextureUpdated(s: SurfaceTexture) {
                    listener?.onSurfaceTextureUpdated(s)
                    if (phase == "apres" && afterCount < 3) {
                        afterCount++
                        takeSync("ap$afterCount")
                    }
                }
            }
        } else {
            surfaceCopyHook = { _, scale ->
                if (phase == "apres" && afterCount < 3) {
                    afterCount++
                    val label = "ap$afterCount(${(scale * 100).toInt()})"
                    window.decorView.post { takeSync(label) }
                }
            }
        }

        val before = presented
        swipe(toRight = shotCount++ % 2 == 0, millis = 350L) {
            val limit = SystemClock.elapsedRealtime() + 5_000L
            while (presented < before + 2 && SystemClock.elapsedRealtime() < limit) {
                requestRender()
                delay(20)
            }
            takeSync("pendant")
            phase = "apres"
        }
        delay(900)
        texture?.surfaceTextureListener = listener
        surfaceCopyHook = null
        takeSync("repos")

        val copyWait = SystemClock.elapsedRealtime() + 2_500L
        while (pendingCopies.get() > 0 && SystemClock.elapsedRealtime() < copyWait) delay(15)

        val ordered = synchronized(shots) { shots.toList() }
        if (ordered.isEmpty()) return
        val flash = analyzeFlash(ordered)
        log("ECLAIR ${subject.name} ${trial.name} $flash tiles=${ordered.size}")
        table.append("  [eclair ${trial.name}: $flash]\n")

        val grid = withContext(Dispatchers.IO) {
            val cols = 3
            val rows = (ordered.size + cols - 1) / cols
            val side = ordered.first().second.width
            val labelH = 30
            val cellH = side + labelH
            val out = Bitmap.createBitmap(side * cols, cellH * rows, Bitmap.Config.ARGB_8888)
            val ink = Paint().apply { color = 0xFF111111.toInt(); textSize = 22f; isAntiAlias = true }
            val tilePaint = if (subject.splat == null) Paint().apply {
                colorFilter = android.graphics.ColorMatrixColorFilter(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f, 0f,
                        0f, 0f, 1f, 0f, 0f,
                        0f, 0f, 0f, 0f, 255f,
                    ),
                )
            } else null
            Canvas(out).apply {
                drawColor(0xFFE9E9EC.toInt())
                ordered.forEachIndexed { idx, (name, tile) ->
                    val cx = (idx % cols) * side.toFloat()
                    val cy = (idx / cols) * cellH.toFloat()
                    drawBitmap(tile, cx, cy + labelH, tilePaint)
                    drawText(name, cx + 6f, cy + 22f, ink)
                }
            }
            val safeName = "adaptatif-${subject.name}-${trial.name.replace(' ', '-').replace("%", "")}.jpg"
            File(externalMediaDirs.first(), safeName).outputStream().use {
                out.compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
            out
        }
        ordered.forEach { it.second.recycle() }
        strips += Strip("${subject.name} ${trial.name}", grid, flash)
    }

    private fun analyzeFlash(tiles: List<Pair<String, Bitmap>>): String {
        val lumas = tiles.map { (name, bmp) ->
            var sum = 0.0
            var minL = 255.0
            var maxL = 0.0
            var n = 0
            val stepX = (bmp.width / 16).coerceAtLeast(1)
            val stepY = (bmp.height / 16).coerceAtLeast(1)
            var y = 0
            while (y < bmp.height) {
                var x = 0
                while (x < bmp.width) {
                    val p = bmp.getPixel(x, y)
                    val l = 0.299 * ((p ushr 16) and 0xFF) + 0.587 * ((p ushr 8) and 0xFF) + 0.114 * (p and 0xFF)
                    sum += l
                    if (l < minL) minL = l
                    if (l > maxL) maxL = l
                    n++
                    x += stepX
                }
                y += stepY
            }
            Triple(name, sum / n.coerceAtLeast(1), maxL - minL)
        }
        val base = lumas.first().second
        val maxJump = lumas.maxOf { abs(it.second - base) }
        val minSpan = lumas.minOf { it.third }
        val blank = minSpan < 6.0
        val status = if (blank || maxJump > 28.0) "ECLAIR!" else "OK"
        val vals = lumas.joinToString(",") { "${it.first}:${it.second.toInt()}" }
        return "$status dL=%.1f blank=%s span=%.0f [%s]".format(Locale.ROOT, maxJump, blank, minSpan, vals)
    }

    private fun textureView(view: View): TextureView? = when (view) {
        is TextureView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { textureView(view.getChildAt(it)) }
        else -> null
    }

    private fun surfaceView(view: View): SurfaceView? = when (view) {
        is SurfaceView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { surfaceView(view.getChildAt(it)) }
        else -> null
    }

    private companion object {
        const val TAG = "Adaptatif"
        const val ACTION_NEXT_PAGE = "io.github.sceneview.demo.QA_NEXT_PAGE"
        const val LAST = 4
    }
}
