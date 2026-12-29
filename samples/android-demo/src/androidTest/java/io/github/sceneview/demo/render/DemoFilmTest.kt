@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.render

import android.content.Intent
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Engine
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.demos.CameraPathDemo
import io.github.sceneview.demo.demos.DemoFilm
import io.github.sceneview.demo.demos.LocalDemoFilm
import io.github.sceneview.demo.filamentBackendDrainWait
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.destroyRendererWhenBackendIdle
import io.github.sceneview.node.CameraNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Opt-in only. tools/demo-film/film.py installs both APKs and collects one part of a lap. */
@RunWith(AndroidJUnit4::class)
class DemoFilmTest {
    @Test
    fun record() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.containsKey("filmLook"))
        val dusk = when (args.getString("filmLook")) {
            "day" -> false
            "dusk" -> true
            else -> error("Expected day or dusk")
        }
        fun number(key: String) = requireNotNull(args.getString(key)).toInt()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val part = FilmPart(
            context.filesDir, number("part"), number("parts"),
            number("width"), number("height"), number("fps"),
        )
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Result<Unit>>()
        val film = object : DemoFilm {
            override suspend fun record(
                engine: Engine,
                view: View,
                camera: CameraNode,
                player: CameraPathPlayer,
                animate: (seconds: Float) -> Unit,
            ) {
                started.complete(Unit)
                finished.complete(runCatching { part.record(engine, view, camera, player, animate) })
            }

            override fun fail(error: Throwable) {
                started.complete(Unit)
                finished.complete(Result.failure(error))
            }
        }
        val activity = instrumentation.startActivitySync(
            Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        val previous = DemoSettings.qaMode
        try {
            instrumentation.runOnMainSync {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                DemoSettings.qaMode = true
                activity.setContent {
                    SceneViewDemoTheme(darkTheme = dusk) {
                        CompositionLocalProvider(LocalDemoFilm provides film) {
                            CameraPathDemo(onBack = {})
                        }
                    }
                }
            }
            // Only the instrumentation thread blocks. A missing model or sky must fail the take.
            runBlocking {
                withTimeout(240_000) { started.await() }
                finished.await().getOrThrow()
            }
        } finally {
            instrumentation.runOnMainSync {
                activity.finish()
                DemoSettings.qaMode = previous
            }
        }
    }
}

/** The same Filament view as the window, with a second swap chain as in SceneView's mirroring. */
private class FilmPart(
    private val directory: File,
    private val part: Int,
    private val parts: Int,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
) : DemoFilm {
    override suspend fun record(
        engine: Engine,
        view: View,
        camera: CameraNode,
        player: CameraPathPlayer,
        animate: (Float) -> Unit,
    ) {
        check(!player.isPlaying)
        val total = (player.durationSeconds * fps).roundToInt()
        require(part in 0 until parts && parts <= total)
        val first = part * total / parts
        val end = (part + 1) * total / parts
        val viewport = Viewport(0, 0, width, height)
        val pixels = ByteBuffer.allocateDirect(width * height * 4)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val ready = Channel<Unit>(Channel.CONFLATED)
        reader.setOnImageAvailableListener({ ready.trySend(Unit) }, Handler(Looper.getMainLooper()))
        val swapChain = engine.createSwapChain(reader.surface, SwapChainFlags.CONFIG_TRANSPARENT)
        val renderer = engine.createRenderer()
        try {
            File(directory, "film.rgba").outputStream().channel.use { output ->
                // Half-open intervals, including at the seam. Never accumulate a float time step.
                for (index in first until end) {
                    if (index % fps == 0) Log.i("DemoFilm", "Rendering frame $index of $total")
                    player.seekTo(index.toFloat() / fps)
                    // Apply both halves of a paused seek synchronously. The window's snapshotFlow
                    // and camera path would otherwise catch up on different vsyncs.
                    animate(player.seconds)
                    camera.worldTransform = player.pose.transform()
                    withTimeout(120_000) {
                        while (!renderer.beginFrame(swapChain, System.nanoTime())) delay(16)
                        val window = view.viewport
                        try {
                            view.viewport = viewport
                            camera.updateProjection()
                            renderer.render(view)
                        } finally {
                            renderer.endFrame()
                            view.viewport = window
                            camera.updateProjection()
                        }
                        // Only one image can be in flight. A submitted frame is not a readback.
                        ready.receive()
                    }
                    withContext(Dispatchers.IO) {
                        checkNotNull(reader.acquireNextImage()).use { it.copyRgbaTo(pixels) }
                        while (pixels.hasRemaining()) output.write(pixels)
                    }
                }
            }
            withContext(Dispatchers.IO) {
                File(directory, "film.txt").writeText("$first $end $total\n")
            }
        } finally {
            engine.destroySwapChain(swapChain)
            engine.destroyRendererWhenBackendIdle(renderer)
            filamentBackendDrainWait(engine).start { reader.close() }
        }
    }
}

/** ImageReader rows can have padding, even when the last row has none. */
private fun Image.copyRgbaTo(target: ByteBuffer) {
    val plane = planes.single()
    check(plane.pixelStride == 4 && width * height * 4 == target.capacity())
    val source = plane.buffer
    target.clear()
    for (row in 0 until height) {
        val start = row * plane.rowStride
        source.limit(start + width * 4)
        source.position(start)
        target.put(source)
    }
    target.flip()
}
