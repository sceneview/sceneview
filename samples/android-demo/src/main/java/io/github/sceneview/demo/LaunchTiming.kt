package io.github.sceneview.demo

import android.app.Activity
import android.app.ActivityManager
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight cold-launch timing probe for both release (R8) and debug builds.
 * Measures kernel process start -> Application -> Activity -> first UI frame -> GL probe ->
 * live 3D Home screen ready (and main-thread frame stalls in between) with minimal overhead.
 */
internal object LaunchTiming {

    private const val TAG = "LaunchQa"
    private const val STALL_THRESHOLD_MS = 100L
    private const val BIG_STALL_THRESHOLD_MS = 500L
    private const val MAX_STALL_LOGS = 15
    private const val MAX_TRACK_MS = 35_000L

    private val launchCounter = AtomicInteger(0)

    @Volatile
    private var procStartMs: Long = runCatching { Process.getStartElapsedRealtime() }.getOrElse { SystemClock.elapsedRealtime() }

    @Volatile
    private var appCreateMs: Long = -1L

    @Volatile
    private var activeId: Int = 0

    @Volatile
    private var actCreateMs: Long = -1L

    @Volatile
    private var uiDrawnMs: Long = -1L

    @Volatile
    private var homeReadyLoggedId: Int = 0

    @Volatile
    private var homeErrorLoggedId: Int = 0

    @Volatile
    private var homeErrorAtMs: Long = -1L

    @Volatile
    private var glProbeLoggedId: Int = 0

    private var trackedActivityRef: WeakReference<Activity>? = null
    private var trackingActive = false
    private var lastFrameMs = -1L
    private var maxStallMs = 0L
    private var stalls100 = 0
    private var stalls500 = 0
    private var stallLogs = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!trackingActive) return
            val now = SystemClock.elapsedRealtime()
            val prev = lastFrameMs
            if (prev > 0L) {
                val gap = now - prev
                if (gap > STALL_THRESHOLD_MS) {
                    stalls100++
                    if (gap > BIG_STALL_THRESHOLD_MS) stalls500++
                    if (gap > maxStallMs) maxStallMs = gap
                    if (stallLogs < MAX_STALL_LOGS) {
                        stallLogs++
                        Log.i(TAG, "LAUNCH_STALL id=$activeId atProcMs=${now - procStartMs}ms gapMs=${gap}ms")
                    }
                }
            }
            lastFrameMs = now
            if (now - actCreateMs < MAX_TRACK_MS) {
                runCatching { Choreographer.getInstance().postFrameCallback(this) }
            } else {
                trackingActive = false
            }
        }
    }

    fun onAppCreate() {
        procStartMs = runCatching { Process.getStartElapsedRealtime() }.getOrElse { SystemClock.elapsedRealtime() }
        if (appCreateMs < 0L) {
            appCreateMs = SystemClock.elapsedRealtime()
        }
    }

    fun beginColdHome(activity: Activity) {
        val now = SystemClock.elapsedRealtime()
        if (appCreateMs < 0L) appCreateMs = now
        val id = launchCounter.incrementAndGet()
        activeId = id
        actCreateMs = now
        uiDrawnMs = -1L
        homeReadyLoggedId = 0
        homeErrorLoggedId = 0
        homeErrorAtMs = -1L
        glProbeLoggedId = 0
        lastFrameMs = -1L
        maxStallMs = 0L
        stalls100 = 0
        stalls500 = 0
        stallLogs = 0
        trackingActive = true
        trackedActivityRef = WeakReference(activity)

        val debuggable = (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val procToApp = (appCreateMs - procStartMs).coerceAtLeast(0L)
        val procToAct = (now - procStartMs).coerceAtLeast(0L)
        Log.i(
            TAG,
            "LAUNCH_START id=$id pid=${Process.myPid()} procToApp=${procToApp}ms procToAct=${procToAct}ms " +
                "pkg=${activity.packageName} debuggable=$debuggable ver=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                "model=${Build.MODEL} sdk=${Build.VERSION.SDK_INT}",
        )

        val decor = runCatching { activity.window?.decorView }.getOrNull() ?: return
        var listener: ViewTreeObserver.OnDrawListener? = null
        listener = ViewTreeObserver.OnDrawListener {
            if (activeId != id || uiDrawnMs >= 0L) return@OnDrawListener
            val drawNow = SystemClock.elapsedRealtime()
            uiDrawnMs = drawNow
            lastFrameMs = drawNow
            Log.i(
                TAG,
                "LAUNCH_UI_DRAWN id=$id procMs=${drawNow - procStartMs}ms actMs=${drawNow - actCreateMs}ms",
            )
            val l = listener
            if (l != null) {
                decor.post {
                    runCatching {
                        if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnDrawListener(l)
                    }
                }
            }
            if (trackingActive) {
                runCatching { Choreographer.getInstance().postFrameCallback(frameCallback) }
            }
        }
        runCatching {
            if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.addOnDrawListener(listener)
        }
    }

    fun onGlProbe(canRender: Boolean, renderer: String) {
        val id = activeId
        if (id <= 0 || glProbeLoggedId == id) return
        glProbeLoggedId = id
        val now = SystemClock.elapsedRealtime()
        Log.i(
            TAG,
            "LAUNCH_GL_PROBE id=$id procMs=${now - procStartMs}ms actMs=${now - actCreateMs}ms " +
                "canRender=$canRender renderer=$renderer",
        )
    }

    fun onHome3dReady(activity: Activity?) {
        val id = activeId
        if (id <= 0 || homeReadyLoggedId == id) return
        homeReadyLoggedId = id
        trackingActive = false
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }

        val now = SystemClock.elapsedRealtime()
        val uiTo3d = if (uiDrawnMs >= 0L) now - uiDrawnMs else -1L
        val afterErr = if (homeErrorLoggedId == id && homeErrorAtMs >= 0L) "${now - homeErrorAtMs}ms" else "no"
        Log.i(
            TAG,
            "LAUNCH_HOME_3D_READY id=$id procMs=${now - procStartMs}ms actMs=${now - actCreateMs}ms " +
                "uiTo3d=${uiTo3d}ms maxStall=${maxStallMs}ms stalls100=$stalls100 stalls500=$stalls500 afterErr=$afterErr",
        )
        runCatching {
            val target = activity ?: trackedActivityRef?.get()
            if (target != null) {
                val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
                val am = ActivityManager.MemoryInfo().also {
                    target.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it)
                }
                val gfxKb = mi.getMemoryStat("summary.graphics")?.toDoubleOrNull() ?: 0.0
                Log.i(
                    TAG,
                    String.format(
                        Locale.ROOT,
                        "LAUNCH_MEM id=%d totalPSS=%.1fMB nativePSS=%.1fMB dalvikPSS=%.1fMB gfx=%.1fMB nativeHeap=%.1fMB sysAvail=%dMB",
                        id,
                        mi.totalPss / 1024.0,
                        mi.nativePss / 1024.0,
                        mi.dalvikPss / 1024.0,
                        gfxKb / 1024.0,
                        Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0),
                        am.availMem shr 20,
                    ),
                )
                target.reportFullyDrawn()
            }
        }
    }

    fun onHomeError(reason: String) {
        val id = activeId
        if (id <= 0 || homeErrorLoggedId == id || homeReadyLoggedId == id) return
        homeErrorLoggedId = id
        val now = SystemClock.elapsedRealtime()
        homeErrorAtMs = now
        if (reason != "timeout") {
            trackingActive = false
            runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
        }
        Log.w(TAG, "LAUNCH_HOME_ERROR id=$id reason=$reason procMs=${now - procStartMs}ms actMs=${now - actCreateMs}ms")
    }

    fun onActivityDestroyed(activity: Activity) {
        if (trackedActivityRef?.get() === activity) {
            trackingActive = false
            runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
            trackedActivityRef = null
        }
    }
}
