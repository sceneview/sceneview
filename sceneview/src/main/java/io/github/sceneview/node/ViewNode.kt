package io.github.sceneview.node

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewParent
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.setViewTreeFullyDrawnReporterOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.annotation.LayoutRes
import androidx.annotation.RequiresApi
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Stream
import com.google.android.filament.android.StreamHelper
import com.google.android.filament.Texture
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.collision.HitResult
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.worldToLocalDirection
import io.github.sceneview.math.worldToLocalPosition
import io.github.sceneview.node.ViewNode.WindowManager
import io.github.sceneview.utils.detachedSurfaceTexture

/**
 * A Node that can display an Android [View]
 *
 * This node contains a View for the rendering engine to render.
 *
 * Manages a [FrameLayout] that is attached directly to a [WindowManager] that other views can be
 * added and removed from.
 *
 * To render a [View], the [View] must be attached to a [WindowManager] so that it can be properly
 * drawn. This class encapsulates a [FrameLayout] that is attached to a [WindowManager] that other
 * views can be added to as children. This allows us to safely and correctly draw the [View]
 * associated with a [RenderableManager] [Entity] and a [MaterialInstance] while keeping them
 * isolated from the rest of the activities View hierarchy.
 *
 * Additionally, this manages the lifecycle of the window to help ensure that the window is
 * added/removed from the WindowManager at the appropriate times.
 *
 * ## The rendered view IS interactive
 *
 * A [ViewNode] renders its [View] into a texture; it does not put that view on screen, so Android
 * never dispatches touches to it (the hosting window is attached with `FLAG_NOT_TOUCHABLE`).
 * Instead the node forwards the events the scene's picking ray lands on it: the world hit point is
 * converted to a view pixel and the whole `DOWN → MOVE → UP` stream is dispatched into the
 * embedded hierarchy, so `Button.onClick`, press states, ripples and inner scrolling all work
 * (#2845).
 *
 * The stream follows Android's touch-target rule: once the embedded view consumes the `DOWN` it
 * owns the gesture — the scene gesture detectors and the camera manipulator do not see it — and a
 * pointer dragged off the quad gets an `ACTION_CANCEL` instead of a stuck press. An event the
 * embedded view does **not** consume falls through to the scene untouched, so picking a
 * non-interactive [ViewNode] still works:
 *
 * ```kotlin
 * SceneView(
 *     onGestureListener = rememberOnGestureListener(
 *         onSingleTapUp = { _, node -> if (node is ViewNode) doSomething() }
 *     ),
 *     // …
 * )
 * ```
 *
 * Set [isTouchForwardingEnabled] to `false` to opt out and always get the scene-level behaviour.
 *
 * ## Facing the camera
 *
 * Give the node a [cameraPositionProvider] and the quad turns to face the camera, exactly as a
 * [BillboardNode] or a [TextNode] does (#4387): a full look-at — front toward the camera position,
 * top toward world `+Y`, so it yaws and pitches and never rolls. Touches keep landing on the right
 * pixel, because the mapping above works from the quad's own transform.
 *
 * ```kotlin
 * // The Compose DSL supplies the scene camera when you omit rotation and windowManager.
 * SceneView {
 *     ViewNode { Card { Text("Always readable") } }
 * }
 * ```
 *
 * @param view The 2D Android [View] that is rendered by this [ViewNode]
 * @param unlit True to disable all lights influences on the rendered view
 * @param invertFrontFaceWinding Inverts the winding order of front faces.
 * Inverting the winding order of front faces is useful when rendering mirrored reflections
 * (water, mirror surfaces, front camera in AR, etc.).
 * True to invert front faces, false otherwise
 * @param cameraPositionProvider Initial value of [ViewNode.cameraPositionProvider]: the camera world
 * position to face, read every frame. `null` (default) leaves the orientation alone.
 */
class ViewNode(
    engine: Engine,
    val windowManager: WindowManager,
    private val materialLoader: MaterialLoader,
    view: View,
    unlit: Boolean = false,
    private val invertFrontFaceWinding: Boolean = false,
    cameraPositionProvider: (() -> Position)? = null,
) : PlaneNode(engine = engine) {

    private var defaultPixelsPerUnit = VIEW_PIXELS_PER_UNIT
    private var customPixelsPerUnit: Float? = null

    /** An explicit number of pixels per meter overrides the Compose density, even if equal today. */
    var pxPerUnits: Float
        get() = customPixelsPerUnit ?: defaultPixelsPerUnit
        set(value) {
            customPixelsPerUnit = value
            updateGeometrySize()
        }

    internal fun updateDefaultPixelsPerUnit(pixelsPerUnit: Float) {
        if (customPixelsPerUnit != null || defaultPixelsPerUnit == pixelsPerUnit) return
        defaultPixelsPerUnit = pixelsPerUnit
        updateGeometrySize()
    }

    var viewSize = Size(0.0f)
        set(value) {
            field = value
            updateGeometrySize()
        }

    val layout: Layout = Layout(view.context).apply {
        addView(view)
    }

    /**
     * Whether picked touch events are forwarded into the embedded [View] hierarchy (#2845).
     *
     * `true` (default) makes the rendered content behave like a real view: a `Button` inside it
     * clicks, ripples and press states animate, an inner list scrolls — and any gesture the view
     * consumes is **not** seen by the scene gesture detectors or the camera manipulator, exactly
     * like a view on screen.
     *
     * Set it to `false` for a purely decorative overlay whose quad must never steal a gesture: the
     * node then only reports hits through the usual picking path
     * (`onGestureListener` / `Node.onTouch`) — the behaviour of every release before #2845.
     */
    var isTouchForwardingEnabled: Boolean = true

    private val cameraFacing = CameraFacing(NodeCameraFacingTarget(this), cameraPositionProvider)

    internal var updateRootPlacement: (() -> Unit)? = null

    /**
     * Where the camera is, in world space. The quad turns to face it; `null` (default) leaves the
     * orientation alone.
     *
     * The same parameter, with the same meaning, as on [BillboardNode] and [TextNode]: a full
     * look-at — the front of the quad points at the camera position and its top edge stays toward
     * world `+Y`, so it yaws and pitches and never rolls. For an upright panel that only turns
     * about the vertical axis, level the position you report with the node:
     * `{ cameraNode.worldPosition.copy(y = panelHeight) }`.
     *
     * While it is set the node owns its orientation: a [rotation] or [quaternion] written by hand
     * is overwritten the next time the camera, the node or its parent moves. Clearing it stops the
     * re-orientation and leaves the quad as it was last turned.
     *
     * Read every frame, settable at any time, and free while nothing moves — the scene still parks
     * under [io.github.sceneview.FrameRatePolicy.OnDemand].
     */
    var cameraPositionProvider: (() -> Position)?
        get() = cameraFacing.cameraPositionProvider
        set(value) {
            cameraFacing.cameraPositionProvider = value
        }

    private val touchForwarder = ViewTouchForwarder(layout, onPressChanged = layout::refreshPress)

    // internal, not private: read by ViewNodeTest to assert the release ordering fixed by #3734.
    internal val surfaceTexture = detachedSurfaceTexture()
    internal val surface = Surface(surfaceTexture)

    /**
     * Bridges "the hosted view drew something" to the render gate. Delivered on the main thread
     * (see the [Handler] below) because the gate it marks is the render loop's own state.
     */
    private val frameSignal = SurfaceFrameSignal(::requestRender)

    val stream: Stream = StreamHelper.setStreamSource(Stream.Builder(), surfaceTexture)
        .build(engine)

    val texture: Texture = Texture.Builder()
        .sampler(Texture.Sampler.SAMPLER_EXTERNAL)
        .format(Texture.InternalFormat.RGB8)
        .build(engine)
        .apply {
            setExternalStream(engine, stream)
        }

    override var materialInstance: MaterialInstance = materialLoader.createViewInstance(viewTexture = texture,
        unlit = unlit,
        invertFrontFaceWinding = invertFrontFaceWinding
    ).also {
        setMaterialInstanceAt(0, it)
    }
        set(value) {
            if (value === field) return
            // Bind the new instance before destroying the old one: the other way round, the
            // renderable points at a freed instance between the two calls.
            val old = field
            field = value
            setMaterialInstanceAt(0, value)
            materialLoader.destroyMaterialInstance(old)
        }

    init {
        // Every buffer the hosted view hierarchy queues — a ripple, a spinner tick, a blinking
        // cursor, a recomposition, the very first layout pass — wakes the render loop. Dispatched
        // on the main looper so `requestRender()` reaches the gate from the thread that owns it.
        surfaceTexture.setOnFrameAvailableListener(
            { frameSignal.onFrameAvailable() },
            Handler(Looper.getMainLooper())
        )
        // The library's own frame hook, not the public `onFrame`: that one pins the render loop.
        // The activity provider below answers for the activity instead.
        internalOnFrame = {
            updateRootPlacement?.invoke()
            cameraFacing.onFrame()
        }
        // The view draws and the camera moves without telling this node, so the scene asks on
        // every tick (#3724). A view that has finished drawing lets the scene park.
        addFrameActivityProvider { frameSignal.isActive() || cameraFacing.isPending }
    }

    constructor(
        engine: Engine,
        windowManager: WindowManager,
        materialLoader: MaterialLoader,
        @LayoutRes viewLayoutRes: Int,
        unlit: Boolean = false,
        invertFrontFaceWinding: Boolean = false,
        cameraPositionProvider: (() -> Position)? = null
    ) : this(
        engine = engine,
        windowManager = windowManager,
        materialLoader = materialLoader,
        view = LayoutInflater.from(materialLoader.context).inflate(viewLayoutRes, null, false),
        unlit = unlit,
        invertFrontFaceWinding = invertFrontFaceWinding,
        cameraPositionProvider = cameraPositionProvider
    )

    /**
     * Set the Jetpack Compose UI content for this view.
     * Initial composition will occur when the view becomes attached to a window or when
     * createComposition is called, whichever comes first.
     *
     * @param content the themed composable.
     * E.g.
     * ```
     * MaterialTheme {
     *     // In Compose world
     *     Text("Hello Compose!")
     * }
     */
    constructor(
        engine: Engine,
        windowManager: WindowManager,
        materialLoader: MaterialLoader,
        unlit: Boolean = false,
        invertFrontFaceWinding: Boolean = false,
        cameraPositionProvider: (() -> Position)? = null,
        content: @Composable () -> Unit
    ) : this(
        engine = engine,
        windowManager = windowManager,
        materialLoader = materialLoader,
        view = ownedComposeView(materialLoader.context, content = content),
        unlit = unlit,
        invertFrontFaceWinding = invertFrontFaceWinding,
        cameraPositionProvider = cameraPositionProvider
    )

    fun updateGeometrySize() {
        // The collider follows on its own: a geometry change re-derives `collisionShape` from the
        // new bounding box, unless the app assigned one (#3194).
        updateGeometry(size = viewSize / pxPerUnits)
    }

    override fun onAddedToScene(scene: Scene) {
        super.onAddedToScene(scene)

        windowManager.addView(layout)
    }

    override fun onRemovedFromScene(scene: Scene) {
        super.onRemovedFromScene(scene)

        windowManager.removeView(layout)
    }

    /**
     * Forwards the picked event into the embedded view hierarchy before the scene sees it (#2845).
     *
     * Falls back to the regular [Node] behaviour when forwarding is disabled, when the quad or the
     * view is not measured yet, or when the embedded view simply does not want the gesture — so a
     * non-interactive [ViewNode] keeps behaving as a plain pickable node.
     *
     * Also gated on [isVisible]: a hidden node keeps its collider, and
     * [io.github.sceneview.collision.CollisionSystem.hitTest] filters on `isHittable` alone, so a
     * tap on apparently empty space would otherwise click a control the user cannot see.
     *
     * A gate that turns `false` mid-gesture closes the open stream here, not in
     * [onCapturedTouchEvent], which only gets the events whose ray *misses* the node. Left open,
     * the stream would keep the embedded view pressed.
     *
     * The mapping is **facing-aware** (#3329): the material is double-sided and un-mirrors its UVs
     * on the back face, so a quad orbited past edge-on keeps reading correctly on screen and the
     * touch mapping has to mirror with it. The facing comes from the picking ray — carried on the
     * [HitResult] by [io.github.sceneview.collision.CollisionSystem.hitTest] — not from the camera,
     * which this callback does not receive.
     */
    override fun onTouchEvent(e: MotionEvent, hitResult: HitResult): Boolean {
        if (isTouchForwardingEnabled && isVisible) {
            val worldToLocal = worldToLocal
            val point = viewTouchPixels(
                localPosition = worldToLocalPosition(hitResult.getWorldPosition(), worldToLocal),
                center = geometry.center,
                size = geometry.size,
                widthPx = layout.width,
                heightPx = layout.height,
                mirrorX = shouldMirrorX(
                    invertFrontFaceWinding = invertFrontFaceWinding,
                    localRayDirection = worldToLocalDirection(
                        hitResult.getWorldDirection(),
                        worldToLocal
                    )
                )
            )
            if (point != null && touchForwarder.onHit(e, point.x, point.y)) {
                return true
            }
        } else if (touchForwarder.onExit(e) && e.actionMasked != MotionEvent.ACTION_DOWN) {
            // `onExit` returns true for an `ACTION_DOWN` too, but a fresh gesture belongs to
            // whatever it hits: consumed here, its MOVE/UP would reach the scene's detectors
            // without their DOWN.
            return true
        }
        return super.onTouchEvent(e, hitResult)
    }

    /**
     * Continues a stream the embedded view captured on `ACTION_DOWN` once the picking ray leaves
     * the quad: the view gets a single `ACTION_CANCEL` (no stuck press, no phantom click) and the
     * rest of the gesture is swallowed.
     */
    override fun onCapturedTouchEvent(e: MotionEvent): Boolean = touchForwarder.onExit(e)

    /**
     * A drag that starts on the quad belongs to the scene (#4033): once the pointer passes the
     * touch slop — or a second finger comes down — and nothing inside the embedded view has
     * claimed the gesture (an inner list scrolling, a slider being dragged), the view gets an
     * `ACTION_CANCEL` and the stream goes back to the scene gesture and camera detectors. A tap
     * still clicks; a drag started on a card orbits the camera like a drag started beside it.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
    override fun takeTouchStreamHandBack(): Boolean = touchForwarder.takeHandBack()

    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        surfaceTexture.setOnFrameAvailableListener(null)
        windowManager.removeView(layout)
        // The composition of a `content` lambda ends with its node, not with the activity.
        layout.getChildAt(0)?.let(::releaseOwnedComposeView)
        // Order: renderable (via super) → MI → texture → stream → surface/surfaceTexture. From the
        // texture on, EngineDestroyQueue runs them in that order a few frames later: another
        // instance may still sample the texture (#874), and the stream reads from the
        // SurfaceTexture until it is destroyed, so the surface is released after it (#3734).
        super.destroy()
        materialLoader.destroyMaterialInstance(materialInstance)
        EngineDestroyQueue.of(engine).apply {
            enqueueTexture(texture)
            enqueueStream(stream)
            enqueueAction {
                surface.release()
                surfaceTexture.release()
            }
        }
    }

    /**
     * Used to render an Android view to a native open GL texture that can then be rendered by
     * Filament.
     *
     * To correctly draw a hardware accelerated animated view to a surface texture, the view MUST be
     * attached to a window and drawn to a real DisplayListCanvas, which is a hidden class.
     * To achieve this, the following is done:
     *
     *  - Attach [Layout] to the [WindowManager], so the hierarchy is really attached, measured and
     *  drawn.
     *  - Override [Layout.dispatchDraw] and run the hosted hierarchy's draw into a canvas locked on
     *  the node's `Surface`, clearing it first so nothing of the previous copy shows through.
     *  - Copy the hierarchy to that `Surface` **on every change of the hosted views** rather than on
     *  every rendered frame: a hardware-accelerated child that invalidates only re-records its own
     *  display list and never re-runs this layout's `dispatchDraw`, so the copy is driven by
     *  [Layout.onDescendantInvalidated] (API 26+) / [Layout.invalidateChildInParent] (24–25), which
     *  mark this layout dirty for the next traversal (#3718).
     *  - A ripple can animate without invalidating the child. [Layout.refreshPress] keeps the
     *  copy running briefly after each press, release or cancellation.
     *
     * Redrawing on change, not per frame, is what lets the scene park under
     * [io.github.sceneview.FrameRatePolicy.OnDemand] while still showing a current picture of the
     * hosted view.
     */
    inner class Layout @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
        defStyleRes: Int = 0
    ) : FrameLayout(context, attrs, defStyleAttr, defStyleRes) {

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)

            // Only called when we first get View size
            surfaceTexture.setDefaultBufferSize(width, height)

        }

        override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
            super.onSizeChanged(width, height, oldWidth, oldHeight)

            viewSize = Size(width.toFloat(), height.toFloat())
        }

        /**
         * A descendant asked to be redrawn — mark **this** layout dirty too (#3718).
         *
         * [dispatchDraw] is the only place the hosted hierarchy is copied into the node's
         * `Surface`, and a hardware-accelerated child that invalidates only re-records its own
         * display list: without this call, this layout's `dispatchDraw` is not re-run and the quad
         * keeps the pixels of the first draw.
         */
        @RequiresApi(Build.VERSION_CODES.O)
        override fun onDescendantInvalidated(child: View, target: View) {
            super.onDescendantInvalidated(child, target)
            invalidate()
        }

        /**
         * The pre-API-26 half of [onDescendantInvalidated] — same reason, older walk (#3718).
         *
         * `super` runs FIRST: the framework's implementation reads `location` and `dirty` (which
         * the caller passes as the shared `mTmpInvalRect` scratch) and rewrites them in place for
         * the next parent up the chain. Invalidating this view before that read would re-enter
         * `ViewGroup`'s invalidation on the same scratch rectangle and hand `super` a dirty region
         * that is no longer the child's.
         */
        @Suppress("DEPRECATION")
        override fun invalidateChildInParent(location: IntArray?, dirty: Rect?): ViewParent? {
            val parent = super.invalidateChildInParent(location, dirty)
            invalidate()
            return parent
        }

        /**
         * A descendant wants the current gesture for itself — a list that started scrolling, a
         * slider being dragged (#4033). Compose reports it here for any pointer input that consumed
         * movement. The forwarder then keeps the stream instead of handing the drag back to the
         * scene's camera.
         */
        override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
            super.requestDisallowInterceptTouchEvent(disallowIntercept)
            touchForwarder.onContentClaimedGesture(disallowIntercept)
        }

        private var copyPressUntilMs = 0L

        internal fun refreshPress() {
            copyPressUntilMs = SystemClock.uptimeMillis() + PRESS_FEEDBACK_MS
            invalidate()
        }

        override fun dispatchDraw(canvas: Canvas) {
            if (!isAttachedToWindow) return

            // Sanity that the surface is valid.
            val viewSurface = surface.takeIf { it.isValid } ?: return
            viewSurface.drawSoftware { surfaceCanvas ->
                surfaceCanvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                super.dispatchDraw(surfaceCanvas)
            }
            // Ask for another copy only after drawing this one. The last copy includes the
            // settled state, even if a slow frame takes us past the deadline.
            if (SystemClock.uptimeMillis() < copyPressUntilMs) postInvalidateOnAnimation()
        }
    }

    class WindowManager(context: Context) {

        private val windowManager =
            context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager

        private var destroyed = false
        private var resumeGeneration = 0

        // The owner View we are currently waiting on to become attached to a window so we can
        // retry the off-screen attach. Non-null only between a failed `resume()` and the moment
        // the owner View finally attaches (or `pause()`/`destroy()` cancels the wait).
        private var pendingAttachOwner: View? = null

        // The resumed scenes that share this window, each with the view it attaches with.
        private val hosts = LinkedHashMap<Any, View>()

        // Attaches the window as soon as the owner View is attached to one. On a background →
        // foreground cycle the SurfaceView/TextureView re-attaches *after* `onResume`, so
        // `resume()` finds it detached; without this the ViewNode would stay black (#984).
        private val onOwnerAttachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!destroyed) tryAttachingView()
            }

            override fun onViewDetachedFromWindow(v: View) {
                // Owner window is gone — drop the off-screen window so it is not leaked, and keep
                // waiting on this owner for the next attach.
                tryDetachingView()
            }
        }

        val layout by lazy {
            FrameLayout(context).also {
                context.findActivity()?.let { activity ->
                    it.setViewTreeLifecycleOwner(activity)
                    it.setViewTreeSavedStateRegistryOwner(activity)
                    it.setViewTreeViewModelStoreOwner(activity)
                    it.setViewTreeFullyDrawnReporterOwner(activity)
                    it.setViewTreeOnBackPressedDispatcherOwner(activity)
                }
            }
        }

        fun addView(view: View) = layout.addView(view)
        fun addView(view: View, params: FrameLayout.LayoutParams) = layout.addView(view, params)

        fun removeView(view: View) = layout.removeView(view)

        /**
         * An owner View can only be added to the WindowManager after the activity has finished
         * resuming **and** the owner View itself is attached to a window.
         *
         * If the owner View is not yet attached when `resume()` is called (common on a
         * background → foreground cycle, where the SurfaceView re-attaches after `onResume`), an
         * [View.OnAttachStateChangeListener] retries as soon as it is (#984). It is registered
         * **synchronously**: a detached View only runs its `post()`ed blocks once it is attached,
         * when there is no attach left to wait for.
         */
        fun resume(ownerView: View) {
            if (destroyed) return
            val generation = ++resumeGeneration
            if (ownerView.isAttachedToWindow) {
                // Owner already attached. The window can only be added to the system WindowManager
                // after the activity has finished resuming, so defer the attach via post().
                ownerView.post {
                    // A pause, a new owner or the scene leaving can beat this post.
                    if (destroyed || generation != resumeGeneration) return@post
                    if (ownerView.isAttachedToWindow) {
                        clearPendingAttach()
                        tryAttachingView()
                    } else {
                        // Owner detached between resume() and now — wait for it to re-attach.
                        awaitOwnerAttach(ownerView)
                    }
                }
            } else {
                awaitOwnerAttach(ownerView)
            }
        }

        /** [resume] for a scene. The window then stays attached until every such scene pauses. */
        internal fun resume(host: Any, ownerView: View) {
            if (destroyed) return
            hosts[host] = ownerView
            resume(ownerView)
        }

        /** [host] paused or left. Only the last scene detaches the window. */
        internal fun pause(host: Any) {
            if (hosts.remove(host) == null) return
            // An attach can still be waiting on the view that leaves: wait on a remaining one.
            val remaining = hosts.values.lastOrNull()
            if (remaining != null) resume(remaining) else pause()
        }

        /**
         * The [layout] must be removed from the [windowManager] before the activity is destroyed, or
         * the window will be leaked. Therefore we add/remove the ownerView in resume/pause.
         */
        fun pause() {
            resumeGeneration++
            clearPendingAttach()
            tryDetachingView()
        }

        fun destroy() {
            destroyed = true
            hosts.clear()
            clearPendingAttach()
            tryDetachingView()
        }

        /** Registers [onOwnerAttachListener] on [ownerView] so the attach retries once it attaches. */
        private fun awaitOwnerAttach(ownerView: View) {
            if (pendingAttachOwner === ownerView) return
            clearPendingAttach()
            pendingAttachOwner = ownerView
            ownerView.addOnAttachStateChangeListener(onOwnerAttachListener)
        }

        /** Stops waiting on the pending owner View, if any. */
        private fun clearPendingAttach() {
            pendingAttachOwner?.removeOnAttachStateChangeListener(onOwnerAttachListener)
            pendingAttachOwner = null
        }

        private fun tryAttachingView() {
            if (destroyed) return
            // Another scene's view attached it first. This one must not detach it on its way out.
            if (layout.parent != null) return clearPendingAttach()
            try {
                windowManager.addView(layout, LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.TYPE_APPLICATION_PANEL,
                    LayoutParams.FLAG_NOT_FOCUSABLE
                            or LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            or LayoutParams.FLAG_NOT_TOUCHABLE
                            or LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    title = "ViewNodeWindowManager"
                })
                // Attached successfully — stop waiting on any pending owner View.
                clearPendingAttach()
            } catch (t: Throwable) {
                // Attach failed despite the owner View being attached (e.g. a transient bad
                // window token). This is the rare retry path, hence Log.w rather than Log.e:
                // the attach is retried on the next resume()/owner-attach callback rather than
                // leaving the ViewNode permanently black.
                Log.w(
                    "ViewNode",
                    "ViewNode layout attach to system WindowManager failed — will retry on next resume",
                    t
                )
            }
        }


        private fun tryDetachingView() {
            try {
                if (layout.parent != null) {
                    windowManager.removeView(layout)
                }
            } catch (t: Throwable) {
                Log.e(
                    "ViewNode",
                    "Failed to detach ViewNode layout from system WindowManager — window may leak",
                    t
                )
            }
        }
    }
}


internal const val VIEW_PIXELS_PER_UNIT = 250f
private const val PRESS_FEEDBACK_MS = 700L

internal fun Context.findActivity(): ComponentActivity? {
    return generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<ComponentActivity>()
        .firstOrNull()
}

/**
 * The `ComposeView`s that [ViewNode] made for a `content` lambda and has to end itself. A view
 * handed to the node by its caller is not in it, and is left as it is.
 */
private val ownedComposeViews: MutableSet<View> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

/** The view of a `ViewNode(content = …)`, whose composition [releaseOwnedComposeView] ends. */
@androidx.annotation.MainThread
internal fun ownedComposeView(
    context: Context,
    parent: CompositionContext? = null,
    content: @Composable () -> Unit,
): ComposeView = ComposeView(context).apply {
    // Set the parent before attachment so the first composition already has the caller's theme.
    if (parent != null) setParentCompositionContext(parent)
    // Kept across the window detach of a paused activity, and ended with the activity at the
    // latest; the node ends it sooner, when it is destroyed.
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent(content)
    ownedComposeViews += this
}

/**
 * Ends the composition of a view made by [ownedComposeView]; does nothing for any other view.
 *
 * `DisposeOnViewTreeLifecycleDestroyed` waits for the activity, and registers an observer on its
 * lifecycle that holds the view. Without this, each node destroyed while the activity lives (a
 * screen left in a single-activity app, a card switched off) kept its view, its node and what the
 * lambda captured, and its effects and animations kept running.
 *
 * @return whether [view] was one of them.
 */
@androidx.annotation.MainThread
internal fun releaseOwnedComposeView(view: View): Boolean {
    if (!ownedComposeViews.remove(view)) return false
    (view as ComposeView).disposeComposition()
    view.setParentCompositionContext(null)
    // Replacing the strategy unregisters the observer the previous one left on the activity.
    view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    return true
}

/**
 * Draws on a software canvas of this surface and posts it, whatever [draw] does.
 *
 * A hardware bitmap cannot be drawn on a software canvas: Android throws, from inside the window
 * traversal, which ends the app. Image loaders (Coil, Glide) decode to hardware bitmaps by default,
 * so an `AsyncImage` in a `ViewNode` did exactly that when its picture arrived. That one refusal is
 * logged, once per process, and the frame is posted with what was drawn before it: the drawing
 * stops at the image, so what the view draws after it is missing too until the loader is told to
 * decode in software. A surface locked this way cannot be switched to a hardware canvas.
 *
 * @return `false` when the content could not be drawn in full.
 */
internal inline fun Surface.drawSoftware(draw: (Canvas) -> Unit): Boolean {
    val canvas = lockCanvas(null)
    try {
        draw(canvas)
        return true
    } catch (refused: RuntimeException) {
        if (!refused.isHardwareBitmapRefusal()) throw refused
        warnHardwareBitmapOnce(refused)
        return false
    } finally {
        unlockCanvasAndPost(canvas)
    }
}

/**
 * The exception of `BaseCanvas` for a hardware bitmap on a software canvas: an
 * `IllegalStateException` on Android 8.0 and 8.1, an `IllegalArgumentException` since Android 9,
 * with the same message.
 */
internal fun RuntimeException.isHardwareBitmapRefusal(): Boolean =
    (this is IllegalArgumentException || this is IllegalStateException) &&
        message?.contains("hardware bitmaps") == true

private var warnedHardwareBitmap = false

internal fun warnHardwareBitmapOnce(refused: RuntimeException) {
    if (warnedHardwareBitmap) return
    warnedHardwareBitmap = true
    Log.w(
        "ViewNode",
        "A hardware bitmap cannot be drawn in a ViewNode, which draws its view in software. " +
            "Ask the image loader for a software bitmap: allowHardware(false) with Coil, " +
            "disallowHardwareConfig() with Glide.",
        refused
    )
}
