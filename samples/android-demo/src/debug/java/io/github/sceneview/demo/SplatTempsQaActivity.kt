package io.github.sceneview.demo

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.SplatNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberRenderer
import io.github.sceneview.splat.SplatQa
import io.github.sceneview.splat.SplatQa.Envoi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Where the time of a moving frame goes on this phone: opens, runs its steps, writes each measure in the log. */
class SplatTempsQaActivity : ComponentActivity() {

    private enum class Move { ORBIT, CLOSE, TURN, STILL }

    /** [splats] `null` lets the node adapt; 0 draws the scene alone. */
    private class Step(val name: String, val move: Move, val splats: Int?, val envoi: Envoi, val seconds: Int, val isShot: Boolean = false)

    private val steps = listOf(
        Step("orbite", Move.ORBIT, null, Envoi.ANNEAU, 14, isShot = true),
        Step("8k_ancien", Move.ORBIT, 8_192, Envoi.PARTIEL_LIBRE, 6),
        Step("8k", Move.ORBIT, 8_192, Envoi.ANNEAU, 6, isShot = true),
        Step("8k_entier", Move.ORBIT, 8_192, Envoi.ENTIER, 5),
        Step("8k_partiel", Move.ORBIT, 8_192, Envoi.PARTIEL, 5),
        Step("8k_ss_envoi", Move.ORBIT, 8_192, Envoi.SANS_ENVOI, 5),
        Step("8k_ss_tri", Move.ORBIT, 8_192, Envoi.SANS_TRI, 5),
        Step("gros_plan", Move.CLOSE, null, Envoi.ANNEAU, 9, isShot = true),
        Step("33k", Move.ORBIT, 32_768, Envoi.ANNEAU, 5),
        Step("tout", Move.ORBIT, Int.MAX_VALUE, Envoi.ANNEAU, 5),
        Step("vide", Move.ORBIT, 0, Envoi.ANNEAU, 4),
        Step("demi_tour", Move.TURN, null, Envoi.ANNEAU, 6),
        Step("repos", Move.STILL, null, Envoi.ANNEAU, 6),
    )

    private val saved by lazy { getSharedPreferences("splat-temps", Context.MODE_PRIVATE) }
    private val shots = ArrayList<Pair<String, Bitmap>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        SplatQa.watch()
        // The step that was running when the process ended: go on after it, without anyone's help.
        val stopped = saved.getInt("running", -1)
        if (stopped < 0) saved.edit().clear().apply()
        SplatQa.log("OUVERT ${Build.MODEL} android=${Build.VERSION.SDK_INT} hz=${display?.refreshRate} reprise=${if (stopped < 0) "non" else steps[stopped].name}")
        if (stopped >= 0) saved.edit().putString("table", saved.getString("table", "") + "%-11s ARRET DU PROCESSUS\n".format(steps[stopped].name)).apply()
        setContent {
            var table by remember { mutableStateOf<String?>(null) }
            Box(Modifier.fillMaxSize().background(Color.White)) {
                table?.let { Report(it) } ?: Scene(stopped + 1) {
                    saved.edit().putInt("running", -1).apply()
                    table = it
                }
            }
        }
    }

    @Composable
    private fun Report(table: String) {
        LaunchedEffect(Unit) {
            table.lines().forEach { SplatQa.log("TABLE $it") }
            SplatQa.log("SPLAT-TEMPS-FIN")
        }
        Column(Modifier.safeDrawingPadding().padding(6.dp).verticalScroll(rememberScrollState())) {
            Text(table, Modifier.horizontalScroll(rememberScrollState()), Color.Black, fontSize = 8.5.sp, lineHeight = 12.sp, fontFamily = FontFamily.Monospace, softWrap = false)
            Row(Modifier.fillMaxWidth()) {
                shots.forEach { (name, bitmap) ->
                    Column(Modifier.weight(1f).padding(2.dp)) {
                        Text(name, color = Color.Black, fontSize = 9.sp)
                        Image(bitmap.asImageBitmap(), name, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    }
                }
            }
        }
    }

    @Composable
    private fun Scene(first: Int, onDone: (String) -> Unit) {
        val engine = rememberEngine()
        val renderer = rememberRenderer(engine)
        val cameraNode = rememberCameraNode(engine) { focalLength = 37.0 }
        val node = remember { arrayOfNulls<SplatNode>(1) }
        var cloud by remember { mutableStateOf<SplatCloud?>(null) }
        var index by remember { mutableIntStateOf(first) }
        // Through the composable: it hands the node its own count each time it recomposes.
        var asked by remember { mutableStateOf<Int?>(null) }
        // Start of the step, and 1 while the camera must hold still. Main thread only.
        val clock = remember { longArrayOf(SystemClock.elapsedRealtime(), 0) }
        LaunchedEffect(Unit) {
            cloud = withContext(Dispatchers.Default) {
                val from = System.nanoTime()
                val parsed = SplatParser.parse(assets.open("splats/raccoon_family.spz").use { it.readBytes() }).withoutHaze(0.01f)
                SplatQa.log("LU points=${parsed.count} en ${SplatQa.ms(System.nanoTime() - from)}")
                parsed
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = remember { bundledScanFit(maxWidth.value / maxHeight.value) }
            SceneView(
                modifier = Modifier.fillMaxSize(),
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                engine = engine,
                renderer = renderer,
                frameRatePolicy = FrameRatePolicy.Continuous(),
                cameraNode = cameraNode,
                cameraManipulator = null,
                autoCenterContent = false,
                onAnimationFrame = {
                    if (clock[1] == 0L && index < steps.size) {
                        pose(cameraNode, steps[index].move, fit.eye, fit.target, (SystemClock.elapsedRealtime() - clock[0]) / 1000f)
                    }
                },
            ) {
                cloud?.let {
                    ContactShadow(size = Size(1.6f, 0f, 1.6f), intensity = 0.34f)
                    SplatNode(
                        splatCloud = it, scaleToUnits = 1f, centerOrigin = Position(y = -1f), rotation = Rotation(y = -13f),
                        splatCount = asked ?: it.count,
                        apply = { node[0] = this },
                    )
                }
            }
            if (index < steps.size) Text(
                "${index + 1}/${steps.size} ${steps[index].name}", Modifier.safeDrawingPadding().padding(8.dp),
                Color.Black, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            )
        }
        LaunchedEffect(cloud != null) {
            val scan = cloud ?: return@LaunchedEffect
            while (node[0] == null) delay(20)
            val splats = node[0]!!
            for (i in first until steps.size) {
                index = i
                // Never both the whole scan and no adaptation on the way from one step to the next.
                if (steps[i].splats == null) splats.adaptiveDetail = true
                asked = steps[i].splats?.coerceAtMost(scan.count)
                while (splats.splatCount != (asked ?: scan.count)) delay(10)
                run(i, splats, scan.count, clock)
            }
            val head = "${Build.MODEL} Android ${Build.VERSION.RELEASE}\n%-11s %4s %4s %4s %4s %4s %4s %4s %5s %4s %4s %4s %4s\n"
                .format("etape", "i/s", "med", "9/10", "GPU", "pil", "main", "tri", "envoi", "bloc", "kpts", "Mpx", "sig")
            onDone(head + saved.getString("table", "").orEmpty() + verdict())
        }
    }

    private suspend fun run(i: Int, node: SplatNode, count: Int, clock: LongArray) {
        val step = steps[i]
        saved.edit().putInt("running", i).apply()
        val asked = step.splats?.coerceAtMost(count)
        SplatQa.envoi = step.envoi
        node.adaptiveDetail = step.splats == null
        node.qaReset()
        clock[0] = SystemClock.elapsedRealtime()
        clock[1] = 0
        if (step.move != Move.TURN) {
            // Time the splats asked for, not the ones before them. The first step is the opening itself.
            val patience = SystemClock.elapsedRealtime() + if (i == 0) 20_000 else 6_000
            while (SystemClock.elapsedRealtime() < patience && if (asked == null) node.drawnSplatCount == 0 else node.drawnSplatCount != asked) delay(20)
            if (i == 0) SplatQa.log("PREMIERS_POINTS ${told(node.qaState())}")
            val landed = SplatQa.count
            delay(700)
            while (SplatQa.count < landed + 3 && SystemClock.elapsedRealtime() < patience) delay(20)
        }
        SplatQa.begin(step.name)
        memory()
        repeat(step.seconds) {
            delay(1_000)
            SplatQa.log("ETAT ${step.name} ${told(node.qaState())}")
        }
        val state = node.qaState()
        val bilan = SplatQa.end()
        clock[1] = 1
        saved.edit().putString("table", saved.getString("table", "") + row(bilan, state) + "\n").putFloat(step.name, bilan.median("intervalle").toFloat()).apply()
        if (step.isShot) {
            // What a finger leaves on the screen, before a rest brings the detail back.
            delay(120)
            textureView(window.decorView)?.let { view ->
                view.getBitmap(view.width / 3, view.height / 3)?.let { shots += step.name to it }
            }
        }
    }

    private fun told(state: DoubleArray) = "points=%.0f mpx=%.1f portee=%.2f".format(Locale.ROOT, state[0], state[1], state[2])

    private fun row(b: SplatQa.Bilan, state: DoubleArray): String {
        fun Double.or() = if (this < 0) "-" else "%.0f".format(Locale.ROOT, this)
        val main = listOf("scene", "begin", "rendu", "soumission").sumOf { b.median(it).coerceAtLeast(0.0) }
        val sort = listOf("fusion", "tri", "copie").sumOf { b.median(it).coerceAtLeast(0.0) }
        return "%-11s %4.1f %4s %4s %4s %4s %4.0f %4.0f %5s %4s %4.0f %4.1f %4.2f".format(
            Locale.ROOT, b.name, b.fps, b.median("intervalle").or(), b.at("intervalle", 0.9).or(), b.median("dessin").or(),
            b.median("pilote").or(), main, sort, b.median("ordre_pilote").or(), b.at("blocage", 1.0).or(), state[0] / 1e3, state[1], state[2],
        )
    }

    /** The one thing the steps are there to tell. */
    private fun verdict(): String {
        // The usual frame of the four steps, in milliseconds: one hiccup must not decide.
        fun time(name: String) = saved.getFloat(name, -1f)
        val old = time("8k_ancien"); val now = time("8k"); val without = time("8k_ss_envoi"); val still = time("8k_ss_tri")
        val legend = "\ni/s ; en ms : med et 9/10 = entre deux images, GPU = dessin,\npil = fil du pilote, main = fil principal, tri, envoi (pilote),\nbloc = pire blocage ; kpts, Mpx melanges, portee en sigmas\n"
        if (minOf(old, now, without, still) <= 0) return legend + "VERDICT : mesures incompletes\n"
        val lines = ArrayList<String>()
        if (now > 1.4f * without) lines += "L'ENVOI DE L'ORDRE RALENTIT ENCORE"
        else if (old > 1.4f * now) lines += "L'ANCIEN ENVOI BLOQUAIT, LE NOUVEAU NON"
        if (without > 1.4f * still) lines += "LE TRI RALENTIT"
        if (lines.isEmpty()) lines += "NI LE TRI NI L'ENVOI : LE DESSIN"
        return legend + "VERDICT : " + lines.joinToString(" + ") + "\n"
    }

    private fun memory() {
        val info = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val heat = if (Build.VERSION.SDK_INT >= 29) getSystemService(PowerManager::class.java).currentThermalStatus else -1
        SplatQa.log("TELEPHONE memoire_libre=${info.availMem shr 20}Mo basse=${info.lowMemory} chaleur=$heat")
    }

    private fun textureView(view: View): TextureView? = when (view) {
        is TextureView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { textureView(view.getChildAt(it)) }
        else -> null
    }

    private fun pose(camera: CameraNode, move: Move, eye: Position, target: Position, t: Float) {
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
