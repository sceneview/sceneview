package io.github.sceneview

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceView
import android.view.TextureView
import androidx.annotation.MainThread
import androidx.annotation.RestrictTo
import androidx.compose.runtime.mutableStateOf
import androidx.core.os.HandlerCompat
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import io.github.sceneview.audio.SpatialAudioEngine
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.PartFrames
import io.github.sceneview.managers.getTransform
import io.github.sceneview.managers.setTransform
import io.github.sceneview.math.copyColumnsInto
import io.github.sceneview.math.toTransform
import io.github.sceneview.node.ModelNode
import io.github.sceneview.utils.SurfaceMirrorer
import io.github.sceneview.utils.readUnscaledPose
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicReference

private interface TextureInvalidationListener {
    fun onTextureInvalidated()
}

/**
 * TextureView's frame-available listener calls invalidate on the UI thread, even while
 * the render loop is parked. Let Compose place the buttons in that same traversal.
 */
internal class SceneTextureView(context: Context) : TextureView(context) {
    override fun invalidate() {
        (surfaceTextureListener as? TextureInvalidationListener)?.onTextureInvalidated()
        super.invalidate()
    }
}

/**
 * Encapsulates the Filament surface lifecycle and render-frame pipeline.
 *
 * Both [SceneView] (3D) and [ARSceneView][io.github.sceneview.ar.ARSceneView] (AR) share the
 * identical surface-management and frame-presentation code:
 * - [UiHelper] ↔ SurfaceView / TextureView hookup
 * - [SwapChain] creation / destruction (thread-safe via [AtomicReference])
 * - `beginFrame` → `render` → `endFrame` pipeline
 * - Viewport resize
 * - [DisplayHelper] attachment for frame pacing
 *
 * Extracting this into a standalone class removes ~120 lines of duplication between the two
 * composables and makes the render loop independently testable.
 *
 * ### Usage from a composable
 * ```kotlin
 * val sceneRenderer = remember(engine, view, renderer) {
 *     SceneRenderer(engine, view, renderer)
 * }
 * DisposableEffect(sceneRenderer) { onDispose { sceneRenderer.destroy() } }
 * ```
 *
 * @param engine   The Filament [Engine] that owns native resources.
 * @param view     The Filament [View] to render into.
 * @param renderer The Filament [Renderer] bound to the OS window.
 */
class SceneRenderer(
    private val engine: Engine,
    val view: View,
    private val renderer: Renderer
) {
    internal var spatialAudio: SpatialAudioEngine? = null

    // ── Surface / SwapChain state ────────────────────────────────────────────────────────────────

    /** Current swap chain — set when the surface is ready, cleared when destroyed. */
    private val swapChainRef = AtomicReference<SwapChain?>(null)

    /** Filament's UiHelper that manages the native surface lifecycle. */
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

    /** Display helper for frame pacing (vsync). */
    private var displayHelper: DisplayHelper? = null

    /** Display used for frame pacing — captured during surface attachment. */
    private var display: Display? = null

    private val attached = mutableStateOf(false)

    /** Whether a swap chain exists. Observable so both Compose loops can wait for a surface. */
    val isAttached: Boolean get() = attached.value

    /**
     * The SurfaceView's native window, kept for swap chain resizes and frame rate votes.
     * `null` on a [TextureView], which renders through a `SurfaceTexture` the view system owns —
     * there is no surface whose frame rate this library may vote on.
     */
    private val votableSurfaceRef = AtomicReference<Surface?>(null)

    /** Last frame rate voted, so an unchanged vote is not re-sent every frame. */
    private var votedFrameRate: Float = 0f

    /**
     * The highest refresh rate the current display can run at, or `null` before attachment.
     *
     * This is what [FrameRatePolicy.OnDemand] and [FrameRatePolicy.Continuous] vote for while the
     * scene is moving: asking for the panel's maximum is what makes a 120 Hz device actually run a
     * gesture at 120 Hz instead of the 60 Hz an idle-looking surface is often given.
     */
    @Suppress("DEPRECATION")
    val maxRefreshRate: Float?
        get() = display?.supportedModes?.maxOfOrNull { it.refreshRate }

    /**
     * The refresh rate the display is running at **right now**, or `null` before attachment.
     *
     * Distinct from [maxRefreshRate], which is the panel's ceiling: on a variable-refresh-rate
     * device the current mode is what the Choreographer's vsyncs actually land on, and that period
     * — not a compile-time constant — is the only honest tolerance for
     * the [FrameRatePolicy.maxFps] phase lock. See [shouldPresentAtCap].
     */
    val refreshRate: Float?
        get() = display?.refreshRate?.takeIf { it > 0f }

    // ── Surface mirroring ───────────────────────────────────────────────────────────────────────

    /**
     * Optional [SurfaceMirrorer] that mirrors every rendered frame to additional [Surface]s —
     * e.g. a [android.media.MediaRecorder] input surface for clean in-app video recording
     * (no MediaProjection consent dialog, no foreground service, no overlay UI in the frame).
     *
     * Wired automatically by the `SceneView` / `ARSceneView` composables from their
     * `surfaceMirrorer` parameter. Mirroring runs **after** the scene's `Renderer.endFrame()`:
     * each mirrored surface gets its own swap chain and its own render pass, so the live view's
     * frame is complete and presented before any mirror work starts. Wiring a mirrorer changes
     * nothing about the window swap chain — it can be attached and detached at any time.
     *
     * The mirrorer is told which view this renderer draws into and how to wake its render loop,
     * which is what lets a [io.github.sceneview.capture.SceneRecorder] size its video, copy a
     * photo and start a recording on a still scene.
     */
    var surfaceMirrorer: SurfaceMirrorer? = null
        set(value) {
            if (field !== value) field?.let { if (it.host === mirrorHost) it.host = null }
            field = value
            value?.host = mirrorHost
        }

    /** The `SurfaceView` / `TextureView` this renderer is attached to — weak, the view owns us. */
    private var renderViewRef: WeakReference<android.view.View>? = null

    /** Our wrapper around UiHelper's listener, so teardown never notifies a replacement. */
    private var textureViewListenerRef: WeakReference<TextureView.SurfaceTextureListener>? = null

    private val mirrorHost = object : SurfaceMirrorer.Host {
        override val renderView: android.view.View?
            get() = renderViewRef?.get()

        override fun requestRender() = this@SceneRenderer.requestRender()
    }

    // `View.getScene` is a cached Java field, no JNI.
    internal fun requestRender() {
        view.scene?.let { SceneRenderInvalidators.requestRender(it) }
    }

    // ── Resize callback ─────────────────────────────────────────────────────────────────────────

    /**
     * Called whenever the surface is resized. Consumers should update the viewport, camera
     * projection, and any AR display geometry here.
     */
    var onSurfaceResized: ((width: Int, height: Int) -> Unit)? = null

    /**
     * Called when the first surface is ready (swap chain created). Useful for one-time setup
     * like creating a [CameraGestureDetector][io.github.sceneview.gesture.CameraGestureDetector].
     *
     * @param viewHeight a lambda returning the current view height (for gesture calculations).
     */
    var onSurfaceReady: ((viewHeight: () -> Int) -> Unit)? = null

    /**
     * Called when the surface is destroyed. Useful for cleanup of gesture detectors etc.
     */
    var onSurfaceDestroyed: (() -> Unit)? = null

    // Read on DOWN so recomposition does not change ownership partway through a touch stream.
    internal var disallowParentIntercept: Boolean = false

    private val partFrames = PartFrames()

    /** Both Android scene types pick parts against the image this renderer draws. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    @set:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    var collisionSystem: CollisionSystem? = null
        set(value) {
            if (field === value) return
            if (field?.partFrames === partFrames) field?.partFrames = null
            partFrames.clear()
            field = value
            value?.partFrames = partFrames
        }

    internal var hotspots: HotspotLayer? = null
        set(value) {
            if (field !== value) field?.clear()
            field = value
        }

    /**
     * The number of the first image submitted with each model that has hotspots, then 0 once that
     * image is on screen. Kept while a button or the camera is replaced, not when the surface goes.
     */
    internal val modelArrivals = WeakHashMap<ModelNode, Long>()

    // ── Surface attachment ───────────────────────────────────────────────────────────────────────

    /**
     * Attaches this renderer to a [SurfaceView].
     *
     * Creates the UiHelper callbacks, wires the touch listener, and begins swap chain management.
     *
     * @param surfaceView  The SurfaceView to render into.
     * @param isOpaque     Whether the surface is opaque (true) or translucent (false).
     * @param context      Android context for the DisplayHelper.
     * @param display      Display for frame pacing.
     * @param onTouch      Touch event dispatcher.
     */
    fun attachToSurfaceView(
        surfaceView: SurfaceView,
        isOpaque: Boolean,
        context: Context,
        display: Display,
        onTouch: ((MotionEvent) -> Unit)? = null
    ) {
        this.display = display
        this.displayHelper = DisplayHelper(context)

        if (!isOpaque) surfaceView.holder.setFormat(PixelFormat.TRANSLUCENT)
        // Wire UiHelper.isOpaque BEFORE `attachTo`. Without this the swap chain
        // is built with `CONFIG_DEFAULT` (opaque) regardless of the SurfaceView's
        // PixelFormat — fragments are rendered opaque + nothing under the SurfaceView
        // shows through. Pre-#1077 the only "transparency" was the α=0 skybox at
        // `SceneFactories.kt:206` which is itself rendered opaque. Pair with the
        // `view.blendMode = BlendMode.TRANSLUCENT` set in `SceneView.kt`.
        uiHelper.isOpaque = isOpaque

        uiHelper.renderCallback =
            makeRendererCallback(viewHeight = { surfaceView.height }, votable = true)
        uiHelper.attachTo(surfaceView)
        renderViewRef = WeakReference(surfaceView)
        surfaceView.addOnLayoutChangeListener(SurfaceOnStillPage)

        onTouch?.let { dispatch ->
            surfaceView.setOnTouchListener(makeTouchListener(dispatch))
        }
    }

    /**
     * Attaches this renderer to a [TextureView].
     *
     * @param textureView  The TextureView to render into.
     * @param isOpaque     Whether the surface is opaque.
     * @param context      Android context for the DisplayHelper.
     * @param display      Display for frame pacing.
     * @param onTouch      Touch event dispatcher.
     */
    fun attachToTextureView(
        textureView: TextureView,
        isOpaque: Boolean,
        context: Context,
        display: Display,
        onTouch: ((MotionEvent) -> Unit)? = null
    ) {
        this.display = display
        this.displayHelper = DisplayHelper(context)

        textureView.isOpaque = isOpaque
        uiHelper.isOpaque = isOpaque  // Pair with view.blendMode in SceneView.kt (#1077).

        // `votable = false`: a TextureView draws through a SurfaceTexture owned by the view
        // system, so there is no surface of ours to vote a frame rate on.
        uiHelper.renderCallback =
            makeRendererCallback(viewHeight = { textureView.height }, votable = false)
        val listenerBefore = textureView.surfaceTextureListener
        uiHelper.attachTo(textureView)
        // Only the listener UiHelper just installed: a no-op attach must not capture a foreign one.
        val listener = textureView.surfaceTextureListener
        if (listener != null && listener !== listenerBefore) {
            val wrapper = object : TextureView.SurfaceTextureListener by listener, TextureInvalidationListener {
                override fun onTextureInvalidated() {
                    hotspots?.preview()
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                    listener.onSurfaceTextureUpdated(surface)
                    val layer = hotspots?.takeIf { it.waiting }
                    if (layer == null && partFrames.pending.isEmpty()) return
                    val chain = swapChainRef.get() ?: return
                    // TextureView calls us during draw. Read the timestamp after traversal, once
                    // RenderThread has updated the texture, even if this was the very last buffer.
                    frameHandler.post {
                        if (swapChainRef.get() === chain && textureView.surfaceTexture === surface) {
                            val timestamp = surface.timestamp
                            partFrames.shown(timestamp)
                            if (layer != null && hotspots === layer) {
                                layer.shown(timestamp)
                                // Another frame can invalidate the view between draw and this post.
                                layer.previewIfDirty(textureView)
                            }
                        }
                    }
                }
            }
            textureView.surfaceTextureListener = wrapper
            textureViewListenerRef = WeakReference(wrapper)
        }
        renderViewRef = WeakReference(textureView)

        onTouch?.let { dispatch ->
            textureView.setOnTouchListener(makeTouchListener(dispatch))
        }
    }

    /** Keep the live texture and its touch stream. Only the swap chain needs new alpha flags. */
    internal fun updateTextureOpacity(textureView: TextureView, isOpaque: Boolean) {
        if (uiHelper.isOpaque == isOpaque) return
        textureView.isOpaque = isOpaque
        uiHelper.isOpaque = isOpaque
        // As on a TextureView resize, rebuild on the same Surface. If it has yet to arrive,
        // UiHelper will use the new flags when it does.
        val surface = swapChainRef.get()?.nativeWindow as? Surface ?: return
        uiHelper.renderCallback?.onNativeWindowChanged(surface)
    }

    private fun HotspotLayer.previewIfDirty(texture: TextureView) {
        if (!waiting) return
        val listener = textureViewListenerRef?.get() ?: return
        if (texture.surfaceTextureListener === listener && texture.isDirty) preview()
    }

    // ── Render frame ────────────────────────────────────────────────────────────────────────────

    /**
     * Frames submitted to the swap chain. `endFrame` hands the frame to the backend.
     * The GPU and the display can still be working on earlier frames.
     *
     * [SceneView]'s render loop needs to tell "I asked for a frame" apart from "I submitted
     * a frame" (#3109). A loop that is about to park must not clear its owed-frame debt on an
     * attempt that presented nothing, or a freshly created swap chain stays blank until something
     * unrelated wakes the loop. `internal` because it is a render-loop implementation detail, not
     * a metric — it adds no public surface and no `.api` entry.
     */
    internal val presentedFrameCount: Long get() = frames.submitted

    /** The same count, for the nodes drawn in [view]. */
    private val frames = RenderedFrames(renderer).also { RenderedFrames.register(view, it) }

    // The first button can arrive after the loop parked. Never project it onto a new blank surface.
    private var countAtAttach = 0L
    internal val submittedView: View? get() = view.takeIf { isAttached && presentedFrameCount > countAtAttach }

    /**
     * The identity this renderer reports its frames under to the engine's [EngineDestroyQueue],
     * which is how the queue tells two renderers on one engine from one renderer rendering twice
     * (sceneview/sceneview#4359).
     *
     * A bare token rather than `this`: the queue keeps it until its counter next advances, and it
     * is reachable from a static map for as long as the engine lives — holding the renderer there
     * would keep its surface callbacks alive after [destroy] on an engine nobody renders any more.
     */
    private val frameSource = Any()

    /**
     * Submits a single frame if a swap chain is available.
     *
     * Call this from a `withFrameNanos` block. The [onBeforeRender] callback is invoked
     * after the swap chain check but before `beginFrame`, giving the caller a chance to
     * run per-frame logic (model loading, node updates, camera manipulator, AR frame, etc.).
     * Pending resource destroys advance even when no swap chain is available.
     *
     * Returns `true` after `Renderer.endFrame` submits the frame. The image may appear later.
     * Returns `false` if there is no swap chain yet, [shouldPresent] declined, or
     * `Renderer.beginFrame` refused the frame for pacing.
     *
     * @param frameTimeNanos The choreographer timestamp for this frame.
     * @param onBeforeRender Pre-render callback; skipped if no swap chain is ready.
     * @param shouldPresent Consulted **after** [onBeforeRender] and before `beginFrame`: return
     * `false` to run the tick's CPU work without submitting anything to the GPU. This is where
     * [FrameRatePolicy.OnDemand] skips a frame, and the ordering is the whole point — the ARCore
     * session update, the async-load pump and the node ticks inside [onBeforeRender] have already
     * run, so a skipped frame costs the scene no progress, only pixels. `null` (the default) always
     * presents.
     */
    fun renderFrame(
        frameTimeNanos: Long,
        shouldPresent: (() -> Boolean)? = null,
        onBeforeRender: () -> Unit
    ): Boolean {
        val sc = swapChainRef.get() ?: run {
            // Pending destroys keep an OnDemand loop awake even while its surface is absent.
            // Advance their grace period so the loop can finish draining and park again.
            EngineDestroyQueue.of(engine).drainFrame(frameSource)
            return false
        }

        onBeforeRender()
        spatialAudio?.updateListener()

        val layer = hotspots
        val picking = collisionSystem?.takeIf { it.hasPartListeners }
        val surface = if (layer != null || picking != null) renderViewRef?.get() else null
        // An app's own TextureView has no invalidate hook. Sample it before layout even on
        // a skipped tick. Without another tick the posted timestamp still settles the buttons.
        if (surface is TextureView && surface !is SceneTextureView) layer?.previewIfDirty(surface)

        if (shouldPresent?.invoke() == false) {
            // Still drain: the queue's grace periods are counted in frames of the engine, and a
            // scene that settles into on-demand would otherwise hold destroyed GPU resources until
            // something happened to wake it.
            EngineDestroyQueue.of(engine).drainFrame(frameSource)
            return false
        }

        // Filament 1.77.3 consumes this at beginFrame and bypasses its normal pacing check
        // when a timestamp is set. Keep the check, including the regular skip path when busy.
        if (surface is TextureView && renderer.shouldRenderFrame()) renderer.setPresentationTime(frameTimeNanos)
        var presented = false
        if (renderer.beginFrame(sc, frameTimeNanos)) {
            // Only the first accepted frame. endFrame submits work and the display can lag behind.
            if (frames.submitted == 0L) {
                traceScene("SceneView.firstSubmit") { submitFrame() }
            } else {
                submitFrame()
            }
            frames.submitted++
            partFrames.submit(picking?.partFrame(frameTimeNanos), surface is TextureView)
            // Also while no button follows it: one that returns with its model waits for it again.
            if (modelArrivals.isNotEmpty()) modelArrivals.keys.removeAll { !it.isDrawn }
            layer?.submitted(frameTimeNanos, if (surface is SurfaceView) renderer else null)
            // Mirror the scene onto any mirrored surfaces (in-app video recording), as a second
            // render pass on its own renderer. Deliberately AFTER endFrame: mirroring must never
            // touch the window swap chain's frame — `Renderer.copyFrame`, which ran between
            // render() and endFrame(), left the window's colour buffer undefined on drivers that
            // discard it once it leaves the EGL draw slot, blacking both the recording and the
            // live view (#3602).
            surfaceMirrorer?.onFrame(engine, view, frameTimeNanos)
            presented = true
        } else {
            frames.refused++
        }

        // Destroy GPU resources whose grace period has elapsed, after endFrame on the main (render)
        // thread — see EngineDestroyQueue (sceneview/sceneview#874). Driven here rather than from
        // a Choreographer callback so it advances with render-loop ticks, including attempts that
        // cannot present while the surface is absent. Reported under this renderer's identity:
        // the queue belongs to the engine, and counts one frame per pass of
        // the renderers sharing it, not one per renderer (sceneview/sceneview#4359).
        EngineDestroyQueue.of(engine).drainFrame(frameSource)

        return presented
    }

    private fun submitFrame() {
        renderer.renderUnscaled(view)
        renderer.endFrame()
    }

    // ── Frame rate vote ─────────────────────────────────────────────────────────────────────────

    /**
     * Tells the platform what refresh rate this surface would like, so a variable-refresh-rate panel
     * can follow the scene instead of guessing.
     *
     * Votes on the [SurfaceView]'s own [Surface] — never on the host `Window`. A library has no
     * business deciding the refresh rate of an app's window: the app may be showing a video, a list
     * and this scene at once, and only the app can arbitrate. `Surface.setFrameRate` is the
     * per-surface mechanism built for exactly this, and the compositor does the arbitration.
     *
     * Silently does nothing below API 30, and on a [TextureView] (no surface of our own to vote on).
     * On API 31+ the vote is `CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS`, so a device that would have to
     * blank the screen to switch mode simply keeps its current rate rather than flashing mid-gesture.
     *
     * @param fps the wanted frame rate, or `0f` to withdraw the vote and let the platform decide —
     * which is what an idle on-demand scene does.
     */
    fun setFrameRateVote(fps: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (votedFrameRate == fps) return
        val surface = votableSurfaceRef.get() ?: return
        // A surface can be destroyed between the last frame and this call; voting on it throws.
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    fps,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                )
            } else {
                surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        }.onSuccess {
            votedFrameRate = fps
        }.onFailure { e ->
            android.util.Log.w("SceneRenderer", "Frame rate vote of $fps rejected", e)
        }
    }

    // ── Viewport ────────────────────────────────────────────────────────────────────────────────

    /**
     * Updates the Filament viewport and notifies the resize callback.
     */
    internal var viewportCamera: io.github.sceneview.node.CameraNode? = null

    fun applyResize(width: Int, height: Int) {
        // Only the camera drawn by *this* view may size it: a CameraNode hoisted into two
        // SceneViews is bound to the last one, and must not receive the other's resize.
        val camera = viewportCamera?.takeIf { it.view === view }
        if (camera != null) camera.resizeViewport(width, height)
        else view.viewport = Viewport(0, 0, width, height)
        onSurfaceResized?.invoke(width, height)
    }

    // ── Cleanup ─────────────────────────────────────────────────────────────────────────────────

    // Compose removes the view before onDispose, in the same main-thread message (#3799).
    // Keep its wait budget until the queue advances so destroy() cannot start a second one.
    private var surfaceDetachBudget: SurfaceDetachBudget? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    // Asynchronous: a view invalidated during the same draw would otherwise hold the frame's timestamp
    // back until the next one, and the buttons with it.
    private val frameHandler = HandlerCompat.createAsync(Looper.getMainLooper())

    /**
     * Detaches from the current surface and releases all native resources.
     *
     * Safe to call multiple times.
     */
    fun destroy() {
        collisionSystem = null
        // Surface teardown invokes onDetachedFromSurface synchronously. Its wait shares the
        // mirror wait's budget, excluding time spent in onHostLost.
        val budget = surfaceDetachBudget ?: SurfaceDetachBudget()
        surfaceDetachBudget = budget
        try {
            // Release mirror swap chains first — they were created on the engine the mirrorer
            // bound at its first mirrored frame.
            surfaceMirrorer?.destroy(budget)
            surfaceMirrorer = null
            val textureView = renderViewRef?.get() as? TextureView
            val listener = textureView?.surfaceTextureListener
            if (listener != null && listener === textureViewListenerRef?.get()) {
                // UiHelper.detach() removes the listener without releasing its Surface (#4337).
                // Deliver the normal release callback first. Ignore its return value: TextureView
                // still owns the SurfaceTexture and releases it after detach clears the listener.
                textureView.surfaceTexture?.let { listener.onSurfaceTextureDestroyed(it) }
            }
            textureViewListenerRef = null
            renderViewRef = null
            votableSurfaceRef.set(null)
            votedFrameRate = 0f
            uiHelper.detach()
            attached.value = false
            swapChainRef.getAndSet(null)?.let {
                runCatching { engine.destroySwapChain(it) }
                    .onFailure { e -> android.util.Log.w("SceneRenderer", "Failed to destroy SwapChain", e) }
            }
            displayHelper?.detach()
            displayHelper = null
            display = null
        } finally {
            RenderedFrames.unregister(view, frames)
            surfaceDetachBudget = null
        }
    }

    // ── Internal ────────────────────────────────────────────────────────────────────────────────

    private fun makeTouchListener(dispatch: (MotionEvent) -> Unit): android.view.View.OnTouchListener {
        var interceptDisallowed = false
        return android.view.View.OnTouchListener { touchView, event ->
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                interceptDisallowed = disallowParentIntercept
                if (interceptDisallowed) {
                    // AndroidView's interop filter then consumes the moves it delivers in
                    // Initial, so a Compose parent's draggable/scrollable cannot take them
                    // in Main (#3898).
                    touchView.parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            try {
                dispatch(event)
            } finally {
                if (interceptDisallowed &&
                    (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                ) {
                    touchView.parent?.requestDisallowInterceptTouchEvent(false)
                    interceptDisallowed = false
                }
            }
            true
        }
    }

    /**
     * Builds the [UiHelper.RendererCallback] that manages swap chain creation, destruction
     * and resize for both SurfaceView and TextureView paths.
     */
    private fun makeRendererCallback(
        viewHeight: () -> Int,
        votable: Boolean
    ) = object : UiHelper.RendererCallback {
        private var surfaceSize: Size? = null

        private fun replaceSwapChain(surface: Surface) {
            // During a resize the last image, its buttons and any open note are still visible.
            hotspots?.discardPending()
            partFrames.pending.clear()
            // Destroy the old swap chain BEFORE creating the new one (#3944). This also runs
            // on a live surface: UiHelper answers every TextureView resize by handing back
            // the SAME Surface so the swap chain is rebuilt at the new buffer size. A window
            // accepts one producer at a time, so creating first made the new EGL surface's
            // connect fail (`BufferQueueProducer: connect: already connected` → EGL_BAD_ALLOC)
            // and then destroyed the only working one — the view froze on its last frame.
            //
            // No wait is needed between the two: both calls are commands on the same in-order
            // backend stream, so the old surface is released (made non-current, then
            // disconnected) after every frame already submitted to it and before the new one
            // connects. Clearing the reference first means renderFrame — which runs on this same
            // main thread — can never pick up the destroyed swap chain.
            swapChainRef.getAndSet(null)?.let { engine.destroySwapChain(it) }
            swapChainRef.set(traceScene("SceneView.createSwapChain") {
                engine.createSwapChain(surface, uiHelper.swapChainFlags)
            })
            countAtAttach = presentedFrameCount
            attached.value = true
        }

        override fun onNativeWindowChanged(surface: Surface) {
            surfaceSize = null
            replaceSwapChain(surface)
            if (votable) votableSurfaceRef.set(surface)

            displayHelper?.let { dh ->
                display?.let { d -> dh.attach(renderer, d) }
            }

            onSurfaceReady?.invoke(viewHeight)
        }

        override fun onDetachedFromSurface() {
            attached.value = false
            // Drop the vote target before the surface goes away: a vote on a destroyed surface
            // throws, and the next surface starts from no vote at all.
            votableSurfaceRef.set(null)
            votedFrameRate = 0f
            hotspots?.clear()
            partFrames.clear()
            modelArrivals.clear()
            onSurfaceDestroyed?.invoke()
            // Surface teardown can trigger a refresh-rate change. Unregister the display listener
            // before destroying the swap chain and waiting for the engine, so the queued
            // display-changed event never reaches a detached DisplayHelper (#2709,
            // google/filament#9352).
            displayHelper?.detach()
            // UiHelper calls this twice when a TextureView leaves: once from
            // onSurfaceTextureDestroyed, then again from detach() when the scene is disposed.
            // The second call has no swap chain left to destroy and so nothing to wait for —
            // but it used to wait anyway, a second bounded stall (up to the full second on a
            // backend still compiling) on the same navigation (Home → Models stall).
            val swapChain = swapChainRef.getAndSet(null) ?: return
            engine.destroySwapChain(swapChain)
            // UiHelper's contract: do not return before the backend has run destroySwapChain,
            // or Android releases the surface under it. But flushAndWait() cannot jump the
            // queue — it waits for every command already submitted, including the lazy GL
            // program compiles of a scene that has only just appeared. That is how #3799 went
            // ANR: the main thread parked here while `FEngine::loop` was still linking programs.
            // Bound the wait. If it expires, the swap chain is still destroyed, in order, once
            // the backlog reaches it; frames queued before it meet an abandoned surface, which
            // PlatformEGL tolerates (a failed eglMakeCurrent is logged, eglSwapBuffers' result
            // is ignored) and which drops those frames — nothing is on screen any more anyway.
            val budget = surfaceDetachBudget ?: SurfaceDetachBudget().also {
                surfaceDetachBudget = it
            }
            mainHandler.post {
                if (surfaceDetachBudget === budget) surfaceDetachBudget = null
            }
            // Reserve 250 ms of the shared second for mirror destruction before onHostLost
            // releases the recorder Surface. A zero-time mirror flush risks the native abort
            // in #4860. Window detach may drop queued frames safely (#3799); mirrors must get
            // a chance to finish first. This is a bounded opportunity, not a completion guarantee.
            val mirrorReserve = if (surfaceMirrorer != null) MIRROR_RELEASE_RESERVE_NANOS else 0L
            if (!budget.waitFor(reservedNanos = mirrorReserve) { engine.flushAndWait(it) }) {
                android.util.Log.w(
                    "SceneRenderer",
                    "Surface detached, backend still busy after " +
                        "${budget.lastWaitNanos / 1_000_000} ms " +
                        "(cumulative wait ${budget.totalWaitNanos / 1_000_000} ms); " +
                        "not waiting longer (#3799)"
                )
            }
        }

        override fun onResized(width: Int, height: Int) {
            // SurfaceView keeps the same window across rotation. EGL can still have a buffer
            // dequeued at the previous size, even after a pipeline drain. Release it before
            // drawing with the new projection (#5809). UiHelper already replaces the chain
            // for TextureView. Track the full surface size since the viewport may be clipped.
            val surface = votableSurfaceRef.get()
            if (surface != null && width > 0 && height > 0) {
                val size = Size(width, height)
                if (surfaceSize != null && surfaceSize != size) replaceSwapChain(surface)
                surfaceSize = size
            }
            applyResize(width, height)
            // The drain only keeps an in-flight frame from landing at the old size — a one-frame
            // cosmetic glitch at worst — so it gets a short bound, not WAIT_FOR_EVER (#3799).
            val drained = traceScene("SceneView.resizeFence") {
                engine.drainFramePipeline(SURFACE_RESIZE_WAIT_NANOS)
            }
            if (!drained) {
                android.util.Log.w(
                    "SceneRenderer",
                    "Surface resized, backend still busy after " +
                        "${SURFACE_RESIZE_WAIT_NANOS / 1_000_000} ms; not waiting longer (#3799)"
                )
            }
        }
    }
}

/**
 * Gets a [SurfaceView] its surface on a page where nothing else moves.
 *
 * A [SurfaceView] creates its surface before the window draws, once it has a size. In a parent of
 * fixed size, Compose lays a new view out while the window is drawing: too late for that draw, and
 * nothing asks for another one. The view stayed blank until a touch, a scroll or an animation.
 * A modifier with a layer, such as the clip of [SceneView], happens to ask for that other draw.
 *
 * The check is posted, so it runs after the draw in progress. A view that has its surface by then,
 * as on most pages, costs no redraw. Only a layout leads to a check, and a redraw is not one.
 */
private object SurfaceOnStillPage : android.view.View.OnLayoutChangeListener {

    override fun onLayoutChange(
        v: android.view.View, left: Int, top: Int, right: Int, bottom: Int,
        oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
    ) {
        if (!lacksSurface(v)) return
        // The root of the view's own window, which is a dialog's or a sheet's when it is in one.
        // Compose does not pass on the `invalidate()` of a view it hosts.
        v.post { if (lacksSurface(v)) v.rootView.invalidate() }
    }

    private fun lacksSurface(v: android.view.View): Boolean =
        v is SurfaceView && v.isAttachedToWindow && v.width > 0 && v.height > 0 &&
            v.windowVisibility == android.view.View.VISIBLE && v.isShown &&
            v.holder.surface?.isValid != true
}

/**
 * Upper bound on the main-thread wait for the swap chain's destruction when the surface goes away.
 * The backend normally gets there in a frame or two; the bound only matters when it is still
 * compiling a new scene's shaders, and it keeps a detach — plus the resize and teardown that often
 * share its main-thread message — far below Android's 5 s input-dispatch ANR threshold (#3799).
 */
internal const val SURFACE_DETACH_WAIT_NANOS = 1_000_000_000L

/** Upper bound on the main-thread frame-pipeline drain after a surface resize (#3799). */
internal const val SURFACE_RESIZE_WAIT_NANOS = 250_000_000L

/** Reserved within the shared second for mirror release before the recorder surface (#4860). */
internal const val MIRROR_RELEASE_RESERVE_NANOS = 250_000_000L

/** Scratch for [renderUnscaled]. Main thread only, shared across frames and scenes. */
private val cameraMatrix = DoubleArray(16)
private var cameraChildren = IntArray(0)
private var childLocals = emptyArray<FloatArray>()
private val childCorrection = FloatArray(16)
private val correctedLocal = FloatArray(16)

/**
 * Renders [view] from where its camera stands, without the scale of the nodes that carry it.
 *
 * glTF leaves that scale out of the view ("View Matrix"). Filament asks for a rigid camera and takes the
 * matrix as it is: under a scale of 0.01 the far plane comes a hundred times closer, and the scene can
 * lose its point lights.
 */
@MainThread
internal fun Renderer.renderUnscaled(view: View) {
    val camera = view.camera ?: return render(view)
    val pose = camera.readUnscaledPose(cameraMatrix) ?: return render(view)
    val transforms = engine.transformManager
    val instance = transforms.getInstance(camera.entity)
    if (instance == 0) return render(view)
    val local = transforms.getTransform(instance)
    val correction = cameraMatrix.toTransform() * pose
    // Cancel the camera's correction at each direct child. Its whole branch then keeps
    // its authored world transform, including meshes and lights below the camera.
    val count = transforms.getChildCount(instance)
    if (count > cameraChildren.size) {
        cameraChildren = IntArray(count)
        childLocals = Array(count) { FloatArray(16) }
    }
    val children = if (count == 0) 0 else transforms.getChildren(instance, cameraChildren, count)
    if (children > 0) {
        if (!Matrix.invertM(childCorrection, 0, correction.copyColumnsInto(correctedLocal), 0)) return render(view)
        for (i in 0 until children) {
            cameraChildren[i] = transforms.getInstance(cameraChildren[i])
            transforms.getTransform(cameraChildren[i], childLocals[i])
        }
    }
    try {
        transforms.setTransform(instance, local * correction)
        for (i in 0 until children) {
            Matrix.multiplyMM(correctedLocal, 0, childCorrection, 0, childLocals[i], 0)
            transforms.setTransform(cameraChildren[i], correctedLocal)
        }
        render(view)
    } finally {
        transforms.setTransform(instance, local)
        for (i in 0 until children) transforms.setTransform(cameraChildren[i], childLocals[i])
    }
}
