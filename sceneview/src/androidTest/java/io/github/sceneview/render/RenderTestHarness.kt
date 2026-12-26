package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.RenderQuality
import io.github.sceneview.applyRenderQualitySpec
import io.github.sceneview.createEglContext
import io.github.sceneview.createEngine
import io.github.sceneview.createRenderer
import io.github.sceneview.createView
import io.github.sceneview.safeDestroy
import io.github.sceneview.spec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Test harness for headless Filament rendering with pixel readback.
 *
 * Creates a Filament Engine, View, Scene, Renderer and an offscreen [SwapChain]
 * backed by a pbuffer (no window surface required). After rendering one or more
 * frames, call [capturePixels] to read back the framebuffer contents as a [Bitmap].
 *
 * **All Filament calls must run on the main thread.** Use [runOnMain] for convenience.
 * [capturePixels] makes its own hop there, so it can be called from inside [runOnMain], as
 * below, or from the test's own thread.
 *
 * **Two captures of a still scene are the same to the pixel**, so a test can compare them without
 * a tolerance. That is because [view] has no dithering, unlike an app's: Filament's is temporal,
 * it changes each frame by a level or two, which FXAA turns into up to a hundred on an edge.
 * A picture kept from another run still needs one: a few pixels round to the next level.
 *
 * Usage:
 * ```kotlin
 * val harness = RenderTestHarness(width = 64, height = 64)
 * harness.runOnMain {
 *     harness.scene.skybox = Skybox.Builder().color(1f, 0f, 0f, 1f).build(harness.engine)
 *     harness.renderFrames(3)
 *     val bitmap = harness.capturePixels()
 *     val centerColor = bitmap.getPixel(32, 32)
 *     // assert centerColor is red
 * }
 * harness.destroy()
 * ```
 */
class RenderTestHarness(
    val width: Int = 64,
    val height: Int = 64
) {
    lateinit var engine: Engine
        private set
    lateinit var renderer: Renderer
        private set
    lateinit var scene: Scene
        private set
    lateinit var view: View
        private set
    lateinit var swapChain: SwapChain
        private set

    private var destroyed = false

    init {
        runOnMain { setup() }
    }

    private fun setup() {
        val eglContext = createEglContext()
        engine = createEngine(eglContext)
        renderer = createRenderer(engine)
        scene = engine.createScene()
        view = createView(engine).apply {
            viewport = Viewport(0, 0, width, height)
            this.scene = this@RenderTestHarness.scene
            dithering = View.Dithering.NONE
        }
        // Headless swap chain with CONFIG_READABLE — required so readPixels() can read back the
        // swap-chain colour attachment. Without this flag, the Apple M3 Metal emulator
        // translator silently refuses the readback and the async callback never fires.
        swapChain = engine.createSwapChain(
            width, height,
            SwapChainFlags.CONFIG_DEFAULT or SwapChainFlags.CONFIG_READABLE
        )
    }

    /**
     * Renders [count] frames to allow Filament's pipeline to settle.
     *
     * Filament is a triple-buffered pipeline — rendering 3+ frames ensures
     * that geometry, materials and lights are fully resolved in the output.
     */
    fun renderFrames(count: Int = 3) {
        val frameTimeNanos = System.nanoTime()
        repeat(count) { i ->
            // beginFrame returns false to advise skipping a frame, most often here because the
            // frames are asked back to back. A test wants the frames it asked for: draw them all.
            renderer.beginFrame(swapChain, frameTimeNanos + i * 16_666_667L)
            renderer.render(view)
            renderer.endFrame()
        }
    }

    /**
     * Reads back the current framebuffer as an ARGB [Bitmap].
     *
     * Must be called after [renderFrames]. Blocks the calling thread until
     * the pixel data is available (typically < 100ms).
     *
     * @return a [Bitmap] of size [width]×[height] containing the rendered pixels.
     */
    fun capturePixels(): Bitmap {
        val buffer = ByteBuffer.allocateDirect(width * height * 4)
            .order(ByteOrder.nativeOrder())
        val latch = CountDownLatch(1)

        // readPixels MUST be called between beginFrame() and endFrame() — Filament asserts this
        // since (at least) 1.70.x. Previously this method called readPixels first and then
        // renderFrames(1) to flush, which aborts with
        //   "readPixels() on a SwapChain must be called after beginFrame() and before endFrame()"
        //
        // Threading: the frame and its readPixels are issued on the main thread, like every
        // other Filament call here. The pixels do not come back to it: Filament hands the
        // callback to the executor below on its own service thread. So this method works from
        // the test's thread and from inside runOnMain alike (both seen on a Pixel 4a).
        runOnMain {
            // The frame that carries the readback is drawn whatever beginFrame advises. It
            // returns false when Filament would rather skip a frame, which is its advice for
            // every frame asked right after renderFrames() on a Pixel 4a: guarded by that
            // result, readPixels was never issued and the latch below timed out.
            renderer.beginFrame(swapChain, System.nanoTime())
            renderer.render(view)
            renderer.readPixels(
                0, 0, width, height,
                Texture.PixelBufferDescriptor(
                    buffer,
                    Texture.Format.RGBA,
                    Texture.Type.UBYTE,
                    1, 0, 0, 0,
                    // Filament drops a callback whose handler is null: given none, the latch
                    // below was never counted down, even with the frame drawn. The inline
                    // executor runs it where Filament delivers it, on its service thread.
                    Executor { it.run() }, Runnable { latch.countDown() }
                )
            )
            renderer.endFrame()
        }

        // Hand the frame to the backend. The callback tends to arrive after this returns
        // (11 times out of 11 on a Pixel 4a): the latch is what waits for the pixels.
        engine.flushAndWait()

        check(latch.await(5, TimeUnit.SECONDS)) {
            "readPixels callback did not fire within 5 seconds"
        }

        // Filament has already put the top row first: no flip here, the images came out upside down.
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        val row = ByteArray(width * 4)
        for (y in 0 until height) {
            buffer.get(row)
            for (x in 0 until width) {
                val offset = x * 4
                val r = row[offset].toInt() and 0xFF
                val g = row[offset + 1].toInt() and 0xFF
                val b = row[offset + 2].toInt() and 0xFF
                val a = row[offset + 3].toInt() and 0xFF
                bitmap.setPixel(x, y, Color.argb(a, r, g, b))
            }
        }
        return bitmap
    }

    /**
     * Removes all entities and the skybox from the scene and puts fog, ambient occlusion and
     * anti-aliasing back to their defaults, preparing for the next test.
     *
     * Call this between tests when sharing a single harness across a test class
     * (via `@BeforeClass`/`@AfterClass`) to avoid cross-test contamination without
     * the expensive Engine create/destroy cycle that crashes SwiftShader CI (#803).
     */
    fun resetScene() {
        runOnMain {
            scene.removeAllEntities()
            view.fogOptions = View.FogOptions()
            view.applyRenderQualitySpec(RenderQuality.Default.spec())
            scene.skybox?.let { engine.destroySkybox(it) }
            scene.skybox = null
        }
    }

    /**
     * Destroys all Filament resources. Safe to call multiple times.
     */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        runOnMain {
            engine.destroySwapChain(swapChain)
            engine.destroyView(view)
            scene.skybox?.let { engine.destroySkybox(it) }
            engine.destroyScene(scene)
            engine.destroyRenderer(renderer)
            engine.safeDestroy()
        }
    }

    /**
     * Runs [block] on the main (instrumentation) thread and waits for completion.
     *
     * `Instrumentation.runOnMainSync` rejects calls that are already on the main thread
     * (it would deadlock waiting for itself). AGP 8 instrumentation tests on emulator run
     * on the main thread by default, while older orchestrations ran on the worker thread,
     * so this helper handles both: if we're already on main, run inline; otherwise
     * dispatch synchronously.
     */
    fun runOnMain(block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            block()
        } else {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
        }
    }

    companion object {
        /**
         * Filament's own default (f/16, 1/125 s, ISO 100), made for a sun of about 100 000 lux.
         * `setExposure(1.0f)` is not neutral: it is absolute and some 40 000 times brighter, so
         * a sunlit surface comes out white whatever its colour (#5100). Filament 1.77 also reads
         * that one-argument form upside down: 0.001f is brighter than 1f, not darker.
         */
        fun Camera.exposeForSunlight() = setExposure(16f, 1f / 125f, 100f)

        /**
         * Checks whether two colors are within [tolerance] per channel (0–255 scale).
         *
         * @param actual   the rendered pixel color.
         * @param expected the expected color.
         * @param tolerance max allowed absolute difference per R/G/B/A channel.
         * @return true if all channels are within tolerance.
         */
        fun colorsMatch(actual: Int, expected: Int, tolerance: Int = 10): Boolean {
            return kotlin.math.abs(Color.red(actual) - Color.red(expected)) <= tolerance &&
                    kotlin.math.abs(Color.green(actual) - Color.green(expected)) <= tolerance &&
                    kotlin.math.abs(Color.blue(actual) - Color.blue(expected)) <= tolerance
        }
    }
}
