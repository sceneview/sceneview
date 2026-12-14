package io.github.sceneview.demo.ar

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.sceneview.ar.replay.ARReplayMetrics
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.MainActivity
import io.github.sceneview.demo.ReplayCameraProbe
import io.github.sceneview.demo.ReplayOverlayActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** #4493. Only grade the surface after BACKGROUND_TEXTURE and a nonblack pre-pause baseline. */
internal class ReplayOverlayCheck(private val probe: ReplayCameraProbe) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val monitor = ActivityLifecycleMonitorRegistry.getInstance()
    private val rows = mutableListOf<Counts>()
    var failure: String? = null
        private set

    private class Counts(val index: Int) {
        var under = 0
        var after = 0
        var blackUnder = 0
        var blackAfter = 0
        var freshAfter = 0
        var pausedMs = 0L

        fun json() = JSONObject().put("overlay", index)
            .put("under", under).put("after", after)
            .put("blackUnder", blackUnder).put("blackAfter", blackAfter)
            .put("freshAfter", freshAfter).put("pausedMs", pausedMs)
    }

    val measured get() = "${rows.size}/$REPEATS overlays attempted, black under=${rows.sumOf { it.blackUnder }}, " +
        "black after=${rows.sumOf { it.blackAfter }}"

    fun json() = JSONObject().put("blackBelow", BLACK_LUMA).put("rows", JSONArray(rows.map { it.json() }))
        .put("failure", failure)

    fun run(): ReplayOverlayCheck {
        val thread = HandlerThread("AR overlay PixelCopy")
        try {
            val host = onMain {
                monitor.getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().single()
            }
            val sampler = onMain {
                val view = checkNotNull(host.window.decorView.arSurface()) { "No AR SurfaceView" }
                val bounds = Rect(view.holder.surfaceFrame)
                bounds.inset(bounds.width() / 5, bounds.height() / 5)
                SurfaceSampler(view.holder.surface, bounds)
            }
            val lifecycle = OverlayLifecycle(host)
            probe.checkContinuity = true
            host.application.registerActivityLifecycleCallbacks(lifecycle)
            try {
                thread.start()
                sampler.start(Handler(thread.looper))
                repeat(REPEATS) { index ->
                    val counts = Counts(index + 1)
                    rows += counts
                    try {
                        measure(sampler, counts, lifecycle)
                    } finally {
                        Log.i(TAG, counts.json().toString())
                    }
                }
                if (rows.any { it.blackUnder + it.blackAfter > 0 }) failure = measured
            } finally {
                probe.checkContinuity = false
                host.application.unregisterActivityLifecycleCallbacks(lifecycle)
            }
        } catch (e: Exception) {
            failure = "Incomplete overlay ${rows.size}: ${e.message}, fresh=${probe.freshFrames}, $measured"
        } finally {
            thread.quitSafely()
        }
        Log.i(TAG, failure ?: measured)
        return this
    }

    // API 30 bench. Mark the beginning of each transition, before ARCore can block the UI
    // thread. Counting from the end of onResume would charge that delay to the overlay.
    private inner class OverlayLifecycle(val host: MainActivity) : Application.ActivityLifecycleCallbacks {
        @Volatile var pausedAt = 0L
        @Volatile var resumedAt = 0L
        @Volatile var overlaySeen = false
        @Volatile var invalidTransition: String? = null
        var freshAtResume = 0

        fun launch() = onMain {
            check(DemoSettings.arSessionProbe === probe) { "Replay probe replaced" }
            pausedAt = 0
            resumedAt = 0
            overlaySeen = false
            host.startActivity(Intent(host, ReplayOverlayActivity::class.java))
        }

        override fun onActivityPrePaused(activity: Activity) {
            if (activity === host) {
                if (pausedAt != 0L) invalidTransition = "Unexpected second pause"
                pausedAt = now()
            }
        }

        override fun onActivityPreResumed(activity: Activity) {
            if (activity === host) {
                freshAtResume = probe.freshFrames
                resumedAt = now()
            }
        }

        override fun onActivityResumed(activity: Activity) {
            if (activity is ReplayOverlayActivity) overlaySeen = true
        }

        override fun onActivityStopped(activity: Activity) {
            if (activity === host) invalidTransition = "Host stopped"
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private fun measure(sampler: SurfaceSampler, row: Counts, lifecycle: OverlayLifecycle) {
        val start = now()
        val initialFresh = probe.freshFrames
        var baseline = 0
        while (true) {
            val sample = sampler.next()
            lifecycle.invalidTransition?.let { error(it) }
            probe.discontinuity?.let { error(it) }
            check(now() - start < 20_000) {
                "Timed out, baseline=$baseline pausedAt=${lifecycle.pausedAt} resumedAt=${lifecycle.resumedAt}"
            }
            if (sample.time < start) continue
            val black = sample.luma < BLACK_LUMA
            if (baseline < 2) {
                baseline = if (black || sample.fresh <= initialFresh) 0 else baseline + 1
                if (baseline == 2) lifecycle.launch()
                continue
            }
            val pause = lifecycle.pausedAt
            val resume = lifecycle.resumedAt
            if (pause == 0L || sample.time < pause) continue
            if (resume == 0L || sample.time < resume) {
                row.under++
                if (black) row.blackUnder++
            } else {
                row.pausedMs = resume - pause
                if (sample.time - resume >= AFTER_MS) break
                row.freshAfter = sample.fresh - lifecycle.freshAtResume
                row.after++
                if (black) row.blackAfter++
            }
        }
        check(lifecycle.overlaySeen && row.pausedMs >= 1_000) { "No one-second translucent overlay" }
        check(DemoSettings.arSessionProbe === probe) { "Replay probe replaced" }
        check(row.under > 0 && row.after > 0) { "Missing surface samples" }
        check(row.freshAfter > 0) { "No fresh camera frame after resume within $AFTER_MS ms" }
    }

    private fun <T> onMain(block: () -> T): T {
        val task = FutureTask<T> { block() }
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private fun View.arSurface(): SurfaceView? = when (this) {
        is SurfaceView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).arSurface() }
        else -> null
    }

    private data class Sample(val time: Long, val fresh: Int, val luma: Double)

    // The scene probe precedes GPU submission and stops ticking on pause. Use a separate
    // display clock, even while the main thread is in Session.pause/resume. Attribute each
    // copy to its request time so a delayed callback cannot cross the lifecycle boundary.
    private inner class SurfaceSampler(val surface: Surface, val bounds: Rect) {
        private val samples = LinkedBlockingQueue<Result<Sample>>()
        private val pixels = IntArray(SIZE * SIZE)
        private val available = ArrayDeque<Bitmap>()

        fun start(handler: Handler) {
            handler.post {
                val clock = Choreographer.getInstance()
                clock.postFrameCallback(object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) {
                        val bitmap = available.removeFirstOrNull()
                            ?: Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                        val time = now()
                        val fresh = probe.freshFrames
                        try {
                            PixelCopy.request(surface, bounds, bitmap, { status ->
                                samples.offer(runCatching {
                                    check(status == PixelCopy.SUCCESS) { "PixelCopy status=$status" }
                                    bitmap.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
                                    Sample(time, fresh, ARReplayMetrics.meanLuminance(pixels, SIZE, SIZE).toDouble())
                                })
                                available.addLast(bitmap)
                            }, handler)
                            clock.postFrameCallback(this)
                        } catch (e: Exception) {
                            samples.offer(Result.failure(e))
                        }
                    }
                })
            }
        }

        fun next(): Sample = samples.poll(5, TimeUnit.SECONDS)?.getOrThrow()
            ?: error("No PixelCopy callback for 5 s")
    }

    private companion object {
        const val TAG = "ARReplayOverlay"
        const val REPEATS = 10
        const val AFTER_MS = 3_000L
        const val SIZE = 32
        // Rec. 709 luma in [0,1]. Allow ~5 levels of 8-bit noise around the black clear
        // colour, well below an ordinary dim image in the lit indoor recording.
        const val BLACK_LUMA = 0.02
        fun now() = SystemClock.elapsedRealtime()
    }
}
