package io.github.sceneview.perf

import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES20
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.Fence
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.node.Node
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

/**
 * What the first display of a model costs the picture, from `rememberModelInstance` to the first
 * frame that shows it with its textures: how long the picture was held, and how many frames it
 * missed.
 *
 * - [swap]: the scene is already on screen, a cube turning in it, when the model is asked for.
 *   What is held then is a picture somebody is looking at.
 * - [firstScreen]: the model is asked for with the scene, as a first 3D screen does. Nothing was
 *   on screen when it was asked for: the loader builds nothing ahead there, and the two modes
 *   should not differ.
 *
 * A program is only built once per process, and the driver keeps it on disk: every trial needs
 * its own process and cleared app data. `tools/first-frame/trials.sh` does it with one
 * `am instrument` per trial; on Firebase Test Lab the orchestrator does (`--use-orchestrator`,
 * `clearPackageData=true`), each test of this class being one trial.
 *
 * Skipped without its arguments:
 * - `models`: assets of this test APK under `first-frame/`, without `.glb`, separated by `+`
 *   (`khronos_fox+khronos_toy_car`);
 * - `shaders`: `ahead` (the loader builds the programs before handing the model out), `atDraw`
 *   (the first draw builds them, as before 4.84.0), or both, the default: `atDraw+ahead`. And
 *   `aheadBackground`: `ahead` on an engine with Filament's own default, its compiler thread in
 *   the background, to tell what the thread's priority is worth.
 *
 * The result is one `FirstFrame` log line and the `firstFrame` instrumentation status, in JSON:
 * - `shownMs`, `completeMs`: from the request to the first frame with the model, then with its
 *   textures;
 * - `heldMs`, `missedFrames`: the longest stretch during which Filament's backend finished no
 *   frame, and the frames it did not finish, between the request and `completeMs`;
 * - `mainHeldMs`, `mainMissedFrames`: the same for the main thread (Choreographer callbacks).
 *
 * The backend is followed with one Filament fence per vsync: a fence is reached when the backend
 * thread has run every command queued before it, a frame's draws and the program builds they
 * waited for included.
 */
@RunWith(Parameterized::class)
class FirstFrameBenchmark(private val model: String?, private val shaders: String) {

    private val ahead: Boolean = shaders != "atDraw"
    private val backgroundCompiler: Boolean = shaders == "aheadBackground"

    @Test
    fun swap() = measure("swap", sceneFirst = true)

    @Test
    fun firstScreen() = measure("firstScreen", sceneFirst = false)

    private fun measure(scenario: String, sceneFirst: Boolean) {
        assumeTrue("Run by tools/first-frame/trials.sh, with -e models <names>", model != null)
        val asset = "first-frame/$model.glb"
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val probe = Probe()
        var location by mutableStateOf(if (sceneFirst) null else asset)
        val cube = arrayOfNulls<Node>(1)
        ActivityScenario.launch(ComponentActivity::class.java).use { host ->
            host.onActivity { activity ->
                @Suppress("DEPRECATION")
                probe.vsyncNanos = (1e9 / activity.windowManager.defaultDisplay.refreshRate).roundToLong()
                probe.start()
                if (!sceneFirst) probe.request()
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        val engine = if (backgroundCompiler) {
                            rememberEngine(engineCreator = ::engineWithBackgroundCompiler)
                        } else {
                            rememberEngine()
                        }
                        val modelLoader = rememberModelLoader(engine)
                        remember(modelLoader) {
                            modelLoader.compileShadersAhead = ahead
                            probe.attach(engine, modelLoader)
                            modelLoader
                        }
                        SceneView(
                            modifier = Modifier.fillMaxSize(),
                            engine = engine,
                            modelLoader = modelLoader,
                            frameRatePolicy = FrameRatePolicy.Continuous(),
                            onFrame = { nanos -> cube[0]?.rotation = Rotation(y = (nanos / 1e7 % 360.0).toFloat()) },
                        ) {
                            CubeNode(size = Size(0.3f), position = Position(x = -0.8f), apply = { cube[0] = this })
                            location?.let { path ->
                                rememberModelInstance(modelLoader, path)?.let { instance ->
                                    ModelNode(modelInstance = instance, scaleToUnits = 1f)
                                    SideEffect { probe.modelComposed() }
                                }
                            }
                        }
                    }
                })
            }
            try {
                if (sceneFirst) {
                    // The scene's own programs are built and its frames follow each other.
                    assertTrue("The scene never drew", probe.await(STARTUP_TIMEOUT_S) { probe.framesReached >= WARM_FRAMES })
                    instrumentation.runOnMainSync {
                        probe.request()
                        location = asset
                    }
                }
                val complete = probe.await(LOAD_TIMEOUT_S) { probe.isComplete }
                val result = JSONObject()
                instrumentation.runOnMainSync {
                    result.put("scenario", scenario)
                        .put("model", model)
                        .put("shaders", shaders)
                        .put("complete", complete)
                    probe.report(result)
                }
                Log.i(TAG, result.toString())
                instrumentation.sendStatus(0, Bundle().apply { putString("firstFrame", result.toString()) })
                assertTrue("The model was not on screen with its textures after $LOAD_TIMEOUT_S s: $result", complete)
            } finally {
                instrumentation.runOnMainSync { probe.stop() }
            }
        }
    }

    /** Follows the main thread and Filament's backend, one sample per vsync. Main thread only. */
    private class Probe : Choreographer.FrameCallback {

        var vsyncNanos = 16_666_667L

        private var engine: Engine? = null
        private var loader: ModelLoader? = null
        private var running = false

        // Fences not reached yet, oldest first, with the tick they were created on.
        private val pending = ArrayDeque<Pair<Long, Fence>>()
        private var tick = 0L
        private var reachedTick = -1L

        // When the main thread ran a frame callback, and when the backend was seen further on.
        private val mainNanos = ArrayList<Long>()
        private val backendNanos = ArrayList<Long>()

        private var requestNanos = 0L
        private var shownTick = -1L
        private var completeTick = -1L
        private var shownNanos = 0L
        private var completeNanos = 0L

        @Volatile
        var framesReached = 0
            private set

        @Volatile
        var isComplete = false
            private set

        fun start() {
            running = true
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun attach(engine: Engine, loader: ModelLoader) {
            this.engine = engine
            this.loader = loader
        }

        fun request() {
            requestNanos = System.nanoTime()
        }

        /** The model's node is in the scene: the frame after the next one has drawn it. */
        fun modelComposed() {
            if (shownTick < 0) shownTick = tick + 2
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val now = System.nanoTime()
            tick++
            mainNanos += now
            val engine = engine
            if (engine != null) {
                var further = false
                while (pending.isNotEmpty() &&
                    pending.first().second.wait(Fence.Mode.FLUSH, 0) == Fence.FenceStatus.CONDITION_SATISFIED
                ) {
                    val (created, fence) = pending.removeFirst()
                    engine.destroyFence(fence)
                    reachedTick = created
                    further = true
                }
                if (further) {
                    backendNanos += now
                    framesReached = backendNanos.size
                    if (shownTick in 0..reachedTick && shownNanos == 0L) shownNanos = now
                    if (completeTick in 0..reachedTick && completeNanos == 0L) {
                        completeNanos = now
                        isComplete = true
                    }
                }
                if (shownTick >= 0 && completeTick < 0 && loader?.isLoading == false) completeTick = tick + 2
                pending.addLast(tick to engine.createFence())
            }
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun stop() {
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
            pending.forEach { (_, fence) -> runCatching { engine?.destroyFence(fence) } }
            pending.clear()
        }

        /** Polls [condition] from the test thread. */
        fun await(timeoutSeconds: Long, condition: () -> Boolean): Boolean {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
            while (!condition()) {
                if (System.nanoTime() > deadline) return false
                Thread.sleep(20)
            }
            return true
        }

        fun report(result: JSONObject) {
            val end = if (completeNanos != 0L) completeNanos else System.nanoTime()
            val (held, missed) = stalls(backendNanos, end)
            val (mainHeld, mainMissed) = stalls(mainNanos, end)
            result.put("shownMs", if (shownNanos != 0L) millis(shownNanos - requestNanos) else -1)
                .put("completeMs", if (completeNanos != 0L) millis(completeNanos - requestNanos) else -1)
                .put("heldMs", millis(held))
                .put("missedFrames", missed)
                .put("mainHeldMs", millis(mainHeld))
                .put("mainMissedFrames", mainMissed)
                .put("vsyncMs", vsyncNanos / 1e6)
                .put("gpu", gpu())
        }

        /**
         * The longest gap between two [samples] and the vsyncs that passed without one, from the
         * request to [end]. The sample before the request opens the first gap.
         */
        private fun stalls(samples: List<Long>, end: Long): Pair<Long, Long> {
            var previous = samples.lastOrNull { it <= requestNanos } ?: requestNanos
            var longest = 0L
            var missed = 0L
            for (sample in samples) {
                if (sample <= requestNanos) continue
                if (sample > end) break
                val gap = sample - previous
                if (gap > longest) longest = gap
                missed += ((gap.toDouble() / vsyncNanos).roundToLong() - 1).coerceAtLeast(0)
                previous = sample
            }
            return longest to missed
        }

        private fun millis(nanos: Long): Long = TimeUnit.NANOSECONDS.toMillis(nanos)

        /**
         * The driver, and how Filament 1.77 compiles with it: on its own thread when the driver
         * has `EGL_KHR_surfaceless_context`, else by the driver's `GL_KHR_parallel_shader_compile`,
         * else only at the first draw (asking ahead then changes nothing).
         */
        private fun gpu(): JSONObject {
            val egl = EGL14.eglQueryString(EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY), EGL14.EGL_EXTENSIONS).orEmpty()
            val current = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
            val gl = if (current) GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty() else ""
            return JSONObject()
                .put("renderer", if (current) GLES20.glGetString(GLES20.GL_RENDERER) else "unknown")
                .put("compilerThread", "EGL_KHR_surfaceless_context" in egl)
                .put("driverParallel", "GL_KHR_parallel_shader_compile" in gl)
                .put("compilerNice", compilerNice())
        }

        /** The nice value of Filament's compiler thread: 10 in the background, -4 beside the render thread. */
        private fun compilerNice(): Any = runCatching {
            File("/proc/self/task").listFiles().orEmpty()
                .firstOrNull { File(it, "comm").readText().trim().startsWith("CompilerThread") }
                // The thread's name, in brackets, can hold spaces: the fields are counted after it.
                ?.let { File(it, "stat").readText().substringAfterLast(')').trim().split(' ')[16].toInt() }
        }.getOrNull() ?: "unknown"
    }

    companion object {
        /**
         * One trial per model and mode; a single skipped one without the `models` argument.
         * Named by their index (`swap[0]`): the runner's `-e class …#swap` and the orchestrator
         * only find a parameterized test under that name.
         */
        @JvmStatic
        @Parameterized.Parameters
        fun trials(): List<Array<Any?>> {
            val arguments = InstrumentationRegistry.getArguments()
            val separators = Regex("[+,: ]+")
            val models = arguments.getString("models")?.split(separators)?.filter { it.isNotEmpty() }
                ?: return listOf(arrayOf<Any?>(null, "ahead"))
            val shaders = (arguments.getString("shaders") ?: "atDraw+ahead").split(separators).filter { it.isNotEmpty() }
            return models.flatMap { model -> shaders.map { arrayOf<Any?>(model, it) } }
        }

        private const val TAG = "FirstFrame"
        private const val WARM_FRAMES = 90
        private const val STARTUP_TIMEOUT_S = 60L
        private const val LOAD_TIMEOUT_S = 90L
    }
}

/** As [io.github.sceneview.createEngine], with the compiler thread where Filament puts it by default. */
private fun engineWithBackgroundCompiler(eglContext: EGLContext): Engine =
    Engine.Builder()
        .sharedContext(eglContext)
        .feature("engine.frame_info.disable_gpu_complete_metric", true)
        .build()
