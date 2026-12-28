package io.github.sceneview.splat

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.Texture
import java.nio.ByteBuffer
import java.util.Locale
import java.util.WeakHashMap

/** Trial build only: where the time of a moving frame goes, one line per measure, written at once. */
object SplatQa {
    /** What a sort does with its order. Only the first is the library. */
    enum class Envoi { ANNEAU, PARTIEL_LIBRE, PARTIEL, ENTIER, SANS_ENVOI, SANS_TRI }

    const val TAG = "SplatTemps"
    @Volatile var envoi = Envoi.ANNEAU

    private val start = System.nanoTime()
    val pilote by lazy { Handler(HandlerThread("splat-qa").also { it.start() }.looper) }

    fun ms(nanos: Long): String = String.format(Locale.ROOT, "%.1f", nanos / 1e6)
    fun log(line: String) { Log.i(TAG, "${(System.nanoTime() - start) / 1_000_000} $line") }

    // ── The step under way ─────────────────────────────────────────────────────────────────

    private val series = LinkedHashMap<String, ArrayList<Double>>()
    private var step = ""
    private var stepStart = 0L
    private var frames = 0

    @Synchronized private fun add(name: String, nanos: Long) {
        if (nanos >= 0) series.getOrPut(name) { ArrayList() } += nanos / 1e6
    }

    @Synchronized fun begin(name: String) {
        series.clear(); step = name; stepStart = System.nanoTime(); frames = 0
        lastAccepted = 0L; refused = 0; node = 0L; sorts = 0
        log("ETAPE $name")
    }

    class Bilan(val name: String, val fps: Double, private val values: Map<String, List<Double>>) {
        fun median(name: String) = at(name, 0.5)
        fun at(name: String, share: Double) = values[name].orEmpty().sorted().let { v ->
            if (v.isEmpty()) -1.0 else v[(share * (v.size - 1)).toInt()]
        }
        val line get() = "BILAN $name i/s=%.1f ".format(Locale.ROOT, fps) + values.keys.joinToString(" ") {
            "%s=%.1f/%.1f/%.1f".format(Locale.ROOT, it, median(it), at(it, 0.9), at(it, 1.0))
        }
    }

    @Synchronized fun end(): Bilan {
        val seconds = (System.nanoTime() - stepStart) / 1e9
        heartbeat = 0L
        return Bilan(step, frames / seconds, series.mapValues { it.value.toList() }).also { log(it.line) }
    }

    // ── Frames, main thread ────────────────────────────────────────────────────────────────

    private var lastAccepted = 0L
    private var refused = 0
    private var refusedNanos = 0L
    private var node = 0L
    private var sorts = 0
    var count = 0
        private set
    @Volatile private var heartbeat = 0L
    /** When each of the last frames began: Filament numbers them its own way. */
    private val begins = LongArray(64)
    private val history = Array(8) { Renderer.FrameInfo() }
    private val seen = HashSet<Int>()

    fun nodeTook(nanos: Long) { node += nanos }

    fun tick() { heartbeat = System.nanoTime() }

    /** Filament refused the frame: the GPU is two behind. */
    fun refused(nanos: Long) { refused++; refusedNanos += nanos; heartbeat = System.nanoTime() }

    fun accepted(renderer: Renderer, scene: Long, begin: Long, render: Long, end: Long, done: Long) {
        heartbeat = done
        frames++; count++
        val interval = if (lastAccepted == 0L) -1L else begin - lastAccepted
        lastAccepted = begin
        val id = count
        begins[id % begins.size] = begin
        log(
            "IMAGE $id intervalle=${if (interval < 0) "-" else ms(interval)} refus=$refused attente_refus=${ms(refusedNanos)} " +
                "scene=${ms(begin - scene)} dont_noeud=${ms(node)} tris=$sorts begin=${ms(render - begin)} rendu=${ms(end - render)} soumission=${ms(done - end)}"
        )
        add("intervalle", interval); add("scene", begin - scene); add("noeud", node)
        add("begin", render - begin); add("rendu", end - render); add("soumission", done - end)
        refused = 0; refusedNanos = 0L; node = 0L; sorts = 0
        repeat(renderer.getFrameInfoHistory(history)) { i ->
            val frame = history[i]
            if (frame.gpuFrameDuration <= 0 || !seen.add(frame.frameId)) return@repeat
            val queue = frame.backendBeginFrame - frame.beginFrame
            val backend = frame.backendEndFrame - frame.backendBeginFrame
            val image = (count downTo maxOf(1, count - begins.size + 1)).firstOrNull { begins[it % begins.size] <= frame.beginFrame }
            log(
                "GPU $image file_pilote=${ms(queue)} pilote=${ms(backend)} dessin=${ms(frame.gpuFrameDuration)}" +
                    if (frame.gpuFrameComplete > 0) " debut_a_fin=${ms(frame.gpuFrameComplete - frame.beginFrame)}" else ""
            )
            add("file_pilote", queue); add("pilote", backend); add("dessin", frame.gpuFrameDuration)
        }
    }

    // ── Sorts and uploads ──────────────────────────────────────────────────────────────────

    fun sorted(level: Int, merge: Long, sort: Long, pack: Long, hop: Long) {
        sorts++
        log("TRI points=$level fusion=${ms(merge)} tri=${ms(sort)} copie=${ms(pack)} passage=${ms(hop)}")
        add("fusion", merge); add("tri", sort); add("copie", pack); add("passage", hop)
    }

    private val markers = WeakHashMap<Engine, Texture>()

    /** Calls [reached], off the main thread, when the driver thread gets here. */
    fun mark(engine: Engine, reached: (Long) -> Unit) {
        val texture = markers.getOrPut(engine) {
            Texture.Builder().width(1).height(1).levels(1).sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.R8).build(engine)
        }
        val descriptor = Texture.PixelBufferDescriptor(ByteBuffer.allocateDirect(4), Texture.Format.R, Texture.Type.UBYTE)
        descriptor.setCallback(pilote, Runnable { reached(System.nanoTime()) })
        texture.setImage(engine, 0, 0, 0, 1, 1, descriptor)
    }

    /** Times [write] on the main thread, and what the driver thread makes of it. */
    fun upload(engine: Engine, name: String, rows: Int, write: () -> Unit) {
        val asked = System.nanoTime()
        var reached = 0L
        mark(engine) { reached = it }
        write()
        val called = System.nanoTime()
        mark(engine) { done ->
            log("ENVOI $name lignes=$rows appel=${ms(called - asked)} file_pilote=${ms(reached - asked)} pilote=${ms(done - reached)}")
            add("${name}_appel", called - asked); add("${name}_file", reached - asked); add("${name}_pilote", done - reached)
        }
    }

    // ── The main thread, when it stops ─────────────────────────────────────────────────────

    /** Where the main thread is each time it leaves the scene for more than 100 ms. */
    fun watch() = Thread({
        val main = Looper.getMainLooper().thread
        var told = 0L
        while (true) {
            SystemClock.sleep(25)
            val last = heartbeat
            if (last == 0L || last == told || System.nanoTime() - last < 100_000_000L) continue
            told = last
            val stack = main.stackTrace.take(14).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            while (heartbeat == last && System.nanoTime() - last < 10_000_000_000L) SystemClock.sleep(5)
            log("BLOCAGE ${ms(System.nanoTime() - last)} dans $stack")
            synchronized(this) { series.getOrPut("blocage") { ArrayList() } += (System.nanoTime() - last) / 1e6 }
        }
    }, "splat-qa-watch").apply { isDaemon = true; start() }
}
