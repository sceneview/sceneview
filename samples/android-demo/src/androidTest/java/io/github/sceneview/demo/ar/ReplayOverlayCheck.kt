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
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Sample
import io.github.sceneview.demo.ar.ReplayOverlaySamples.Step
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** #4493. Only grade the surface after BACKGROUND_TEXTURE and a nonblack pre-pause baseline. */
internal class ReplayOverlayCheck(private val probe: ReplayCameraProbe) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val monitor = ActivityLifecycleMonitorRegistry.getInstance()
    private val rows = mutableListOf<ReplayOverlaySamples>()
    var failure: String? = null
        private set

    private fun ReplayOverlaySamples.json() = JSONObject().put("overlay", index)
        .put("under", under).put("after", after).put("skipped", skipped)
        .put("firstAfterMs", firstAfterMs ?: JSONObject.NULL)
        .put("maxGapMs", if (after >= 2) maxGapMs else JSONObject.NULL)
        .put("blackUnder", blackUnder).put("blackAfter", blackAfter)
        .put("freshAfter", freshAfter).put("pausedMs", pausedMs)

    val measured get() = "${rows.size}/$REPEATS overlays attempted, black under=${rows.sumOf { it.blackUnder }}, " +
        "black after=${rows.sumOf { it.blackAfter }}, skipped=${rows.sumOf { it.skipped }}"

    val expected get() = with(ReplayOverlaySamples) {
        "$REPEATS overlays with no black frames, >= $MIN_UNDER valid copies under each overlay, " +
            ">= $MIN_AFTER in $AFTER_MS ms after resume (first <= $MAX_FIRST_AFTER_MS ms, " +
            "max gap <= $MAX_GAP_MS ms) and a fresh camera frame"
    }

    fun json() = JSONObject().put("blackBelow", ReplayOverlaySamples.BLACK_LUMA)
        .put("minUnder", ReplayOverlaySamples.MIN_UNDER).put("minAfter", ReplayOverlaySamples.MIN_AFTER)
        .put("maxFirstAfterMs", ReplayOverlaySamples.MAX_FIRST_AFTER_MS)
        .put("gapLimitMs", ReplayOverlaySamples.MAX_GAP_MS)
        .put("rows", JSONArray(rows.map { it.json() }))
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
                    val counts = ReplayOverlaySamples(index + 1, probe.freshFrames)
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

    private fun measure(sampler: SurfaceSampler, row: ReplayOverlaySamples, lifecycle: OverlayLifecycle) {
        val start = now()
        while (true) {
            val sample = sampler.next()
            lifecycle.invalidTransition?.let { error(it) }
            probe.discontinuity?.let { error(it) }
            check(now() - start < 20_000) {
                "Timed out, baseline=${row.baseline} pausedAt=${lifecycle.pausedAt} " +
                    "resumedAt=${lifecycle.resumedAt}"
            }
            if (sample.time < start) continue
            when (row.record(sample, lifecycle.pausedAt, lifecycle.resumedAt, lifecycle.freshAtResume)) {
                Step.LAUNCH -> lifecycle.launch()
                Step.DONE -> break
                Step.CONTINUE -> continue
            }
        }
        check(lifecycle.overlaySeen && row.pausedMs >= 1_000) { "No one-second translucent overlay" }
        check(DemoSettings.arSessionProbe === probe) { "Replay probe replaced" }
        row.checkCoverage()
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

    // The scene probe precedes GPU submission and stops ticking on pause. Use a separate
    // display clock, even while the main thread is in Session.pause/resume. Attribute each
    // copy to its request time so a delayed callback cannot cross the lifecycle boundary.
    private inner class SurfaceSampler(val surface: Surface, val bounds: Rect) {
        private val samples = LinkedBlockingQueue<Result<Sample>>()
        private val pixels = IntArray(SIZE * SIZE)
        private val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)

        fun start(handler: Handler) {
            handler.post {
                val clock = Choreographer.getInstance()
                clock.postFrameCallback(object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) = request(retry = false)

                    private fun request(retry: Boolean) {
                        val time = now()
                        val fresh = probe.freshFrames
                        try {
                            PixelCopy.request(surface, bounds, bitmap, { status ->
                                samples.offer(runCatching {
                                    val luma = if (status == PixelCopy.SUCCESS) {
                                        bitmap.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
                                        ARReplayMetrics.meanLuminance(pixels, SIZE, SIZE).toDouble()
                                    } else null
                                    Sample(time, fresh, status, luma)
                                })
                                // Keep one request in flight. Only the callback releases the bitmap,
                                // and no delayed black sample can be overtaken by the window boundary.
                                // Give an isolated timeout one retry without waiting for vsync.
                                if (status == PixelCopy.ERROR_TIMEOUT && !retry) {
                                    handler.post { request(retry = true) }
                                } else {
                                    clock.postFrameCallback(this)
                                }
                            }, handler)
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
        const val SIZE = 32
        fun now() = SystemClock.elapsedRealtime()
    }
}
