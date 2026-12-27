package io.github.sceneview.web

import io.github.sceneview.collision.Ray
import io.github.sceneview.collision.TransformProvider
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.splat.SplatParser
import io.github.sceneview.math.toMatrix
import io.github.sceneview.math.toTransform
import io.github.sceneview.rendering.SceneNode
import io.github.sceneview.scene.HitResult
import io.github.sceneview.scene.SceneGraph
import io.github.sceneview.web.bindings.*
import io.github.sceneview.web.nodes.CameraConfig
import io.github.sceneview.web.nodes.GeometryConfig
import io.github.sceneview.web.nodes.GeometryNode
import io.github.sceneview.web.nodes.LightConfig
import io.github.sceneview.web.nodes.LightType
import io.github.sceneview.web.nodes.ModelConfig
import io.github.sceneview.web.nodes.ModelNode
import io.github.sceneview.web.nodes.Node
import io.github.sceneview.web.nodes.defaultMainLightConfig
import io.github.sceneview.web.splat.SplatWebBuffers
import kotlinx.browser.window
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event
import kotlin.coroutines.cancellation.CancellationException

/**
 * SceneView for Web -- Filament.js based 3D viewer, on the same Filament engine as SceneView
 * Android, compiled to WebAssembly.
 *
 * ```kotlin
 * SceneView.create(canvas) {
 *     camera {
 *         eye(0.0, 1.5, 5.0)
 *         target(0.0, 0.0, 0.0)
 *     }
 *     light {
 *         directional()
 *         intensity(10_000.0)
 *     }
 *     model("models/moto_helmet.glb")
 * }
 * ```
 */
class SceneView internal constructor(
    val canvas: HTMLCanvasElement,
    val engine: Engine,
    val renderer: Renderer,
    val scene: Scene,
    val view: View,
    val camera: Camera,
    val swapChain: SwapChain,
    private val cameraEntity: Entity,
    /** The view's Filmic `ColorGrading`, owned here and destroyed with the view. */
    private val colorGrading: dynamic,
) {
    private var animationFrameId: Int? = null
    private var isRunning = false
    private var lastTimestamp = 0.0
    private val activity = CanvasActivity(canvas, ::updateLoop, ::snapshot)

    /** Submits a GPU frame only when something changed. Starts dirty, so the first frame paints. */
    private val renderGate = RenderGate()

    /**
     * Fetches and resource uploads in flight. While `> 0` the scene counts as active, so streamed
     * content paints as it lands. Each load counts once and is released on its first terminal
     * outcome.
     */
    private var pendingLoads = 0

    /**
     * Set first in [destroy]: a late callback must not touch the freed engine or scene, but must
     * still settle its [pendingLoads] count.
     */
    private var destroyed = false

    /** One function object for every `requestAnimationFrame` call. */
    private val renderLoopRef: (Double) -> Unit = ::renderLoop

    /**
     * Request a repaint on the next tick of the running render loop. Call this after
     * changing Filament state directly, for example after `camera.setExposure(...)`
     * or a change to [view]. Repeated requests before the next tick coalesce.
     * If rendering is stopped, the request takes effect on [startRendering].
     */
    fun requestRender() {
        renderGate.requestRender()
    }

    private val models = mutableListOf<LoadedModel>()
    /** Flat assets whose resource uploads have completed and whose bounds are readable. */
    private val flatModels = mutableListOf<LoadedModel>()
    private var assetLoader: AssetLoader? = null
    // Includes initial fetch/transcode work, before an asset or resource job exists.
    private val loadCancellations = mutableMapOf<Any, (Throwable) -> Unit>()
    private val lightEntities = mutableListOf<Entity>()

    /**
     * Tracks the [Node]s added via [addNode]: roots, recursive removal, per-frame dispatch.
     * Filament's `TransformManager` parent tree composes the transforms, as on Android.
     */
    val sceneGraph = SceneGraph()

    /**
     * The pivot that [refreshContentCentering] moves, parent of every flat asset root. Created on
     * the first centring pass. Node-owned content keeps its own pivot.
     */
    private var contentRoot: Node? = null

    // Keep each Ktx1Bundle alive through the async upload. Release the handle and cubemap
    // together, after binding the next environment or detaching this one from the scene.
    private var releaseIbl: (() -> Unit)? = null
    private var releaseSkybox: (() -> Unit)? = null
    private var iblRequest = 0
    private var skyboxRequest = 0
    private var defaultIblRequested = false

    private fun releaseCubemap(texture: Texture?, bundle: dynamic) {
        texture?.let { engine.destroyTexture(it) }
        // A replacement can arrive before the first frame, even while parked.
        engine.execute()
        bundle.delete()
    }

    /** Resource jobs also retain assets detached while loading. */
    private val resourceLoads = mutableMapOf<FilamentAsset, ModelResourceLoad>()

    /**
     * Single owner of every live gltfio [FilamentAsset]: [loadModel] assets keyed by URL, the
     * others by node or by a synthetic id. Its native destruction waits for the resource loader to
     * stop.
     */
    private val loadedAssets = AssetResourceTracker<FilamentAsset> { asset ->
        models.removeAll { model ->
            (model.asset == asset).also { if (it) model.superseded = true }
        }
        if (flatModels.removeAll { it.asset == asset }) autoCenterGate.reset()
        scene.removeEntities(asset.getEntities())
        val job = resourceLoads[asset]
        if (job != null) {
            job.release { assetLoader?.destroyAsset(asset) }
        } else {
            assetLoader?.destroyAsset(asset)
        }
    }

    /**
     * Moves flat content so that its union bounding box is centred on the world origin, and re-fits
     * the orbit camera, as models land. `false` keeps the authored placement. Node content is never
     * moved. Same as `autoCenterContent` on iOS.
     */
    var autoCenterContent: Boolean = true
        set(value) {
            if (value && !field) contentRoot?.let(::adoptFlatRoots)
            field = value
            requestRender()
        }

    private val autoCenterGate = AutoCenterGate()

    /** The margin of the last [fitToModels] call, reused by every later automatic fit. */
    private var framingMargin: Double = 1.0

    /** Clip planes of the last fit, re-applied by [resize]. See [ContentCentering.clipPlanes]. */
    private var clipNear: Double = ContentCentering.DEFAULT_NEAR
    private var clipFar: Double = ContentCentering.DEFAULT_FAR
    private var explicitFov: Double? = null
    private var explicitNear: Double? = null
    private var explicitFar: Double? = null

    /** Resolved once: each `getTransformManager()` call crosses the WASM boundary. */
    private val transformManager: TransformManager = engine.getTransformManager()

    /** Tracks a loaded glTF asset with its animation state. */
    private class LoadedModel(
        val asset: FilamentAsset,
        val animator: Animator?,
        val nodeOwned: Boolean,
        var animationTime: Double = 0.0,
        /** `false` leaves the model static: the render loop skips its animation 0. */
        val autoAnimate: Boolean = true,
        /** Baked into the root transform by [applyRootScale]; `getBoundingBox()` ignores it. */
        val scale: Float = 1f,
    ) {
        /** `false` until the resources are uploaded: the bounding box is wrong before that. */
        var loaded: Boolean = false

        /**
         * Set as soon as the model is replaced or destroyed: a pending `onDone` must then leave the
         * freed asset alone.
         */
        var superseded: Boolean = false

        private var adoptedByContentRoot: Boolean = false

        fun adoptFlatRoot(pivot: Node) {
            if (nodeOwned || adoptedByContentRoot) return
            try {
                pivot.adoptChildEntity(asset.getRoot())
                adoptedByContentRoot = true
            } catch (e: Throwable) {
                console.error("SceneView: failed to adopt a model under the content root", e)
            }
        }
    }

    private fun registerModel(model: LoadedModel) {
        models.add(model)
        if (autoCenterContent) contentRoot?.let(model::adoptFlatRoot)
    }

    private fun adoptFlatRoots(pivot: Node) {
        for (model in models) model.adoptFlatRoot(pivot)
    }

    private fun markModelLoaded(model: LoadedModel) {
        model.loaded = true
        if (!model.nodeOwned) {
            flatModels.add(model)
            autoCenterGate.reset()
        }
    }

    /** Orbit camera controller -- initialized when cameraControls is enabled. */
    var cameraController: OrbitCameraController? = null
        private set

    /** Enable orbit camera controls (mouse drag to orbit, scroll to zoom, touch support). */
    fun enableCameraControls(
        distance: Double = 5.0,
        targetX: Double = 0.0,
        targetY: Double = 0.0,
        targetZ: Double = 0.0,
        autoRotate: Boolean = false
    ): OrbitCameraController {
        val controller = OrbitCameraController(canvas, camera).apply {
            this.distance = distance
            target(targetX, targetY, targetZ)
            this.autoRotate = autoRotate
        }
        cameraController = controller
        return controller
    }

    companion object {
        /**
         * Default IBL URL — same "neutral" environment as SceneView Android. It is fetched from
         * sceneview.dev at runtime, not bundled in the package.
         */
        const val DEFAULT_IBL_URL = "https://sceneview.dev/assets/environments/neutral_ibl.ktx"
        const val DEFAULT_SKYBOX_URL = "https://sceneview.dev/assets/environments/neutral_skybox.ktx"

        /** `Renderer.setClearOptions` payload for an already-premultiplied [color]. */
        private fun backgroundClearOptions(color: DoubleArray): dynamic {
            val options = js("{}")
            options["clearColor"] = color.toTypedArray()
            options["clear"] = true
            return options
        }

        /**
         * Initializes the Filament WASM module, creates the engine and its scene on [canvas],
         * applies [configure], then calls [onReady].
         *
         * @param canvas The HTML canvas element to render into
         * @param assets List of asset URLs to preload (IBL, skybox KTX files)
         * @param configure DSL block to configure the scene
         * @param onError Called if initialization fails. It runs inside Filament's `init` callback,
         *   so a thrown error cannot reach the caller: wire this to your reject path, or the
         *   failure is only logged and a Promise around [create] never settles.
         * @param onReady Callback when the SceneView is fully initialized
         */
        fun create(
            canvas: HTMLCanvasElement,
            assets: Array<String> = emptyArray(),
            configure: SceneViewBuilder.() -> Unit = {},
            onError: ((Throwable) -> Unit)? = null,
            onReady: (SceneView) -> Unit
        ) {
            val start: () -> Unit = {
                try {
                    // The runtime global, see newEntity().
                    val filament: dynamic = js("Filament")
                    // `alpha: true` (premultiplied) lets the page show through a background with
                    // alpha < 1.
                    val engine: Engine = filament.Engine.create(canvas, js("({alpha: true})"))
                        .unsafeCast<Engine>()
                    val renderer = engine.createRenderer()
                    val scene = engine.createScene()
                    val swapChain = engine.createSwapChain()
                    val view = engine.createView()

                    val cameraEntity = newEntity()
                    val camera = engine.createCamera(cameraEntity)

                    view.setCamera(camera)
                    view.setScene(scene)

                    val width = canvas.width
                    val height = canvas.height
                    view.setViewport(viewport(0, 0, width, height))

                    // The defaults, until a fit derives the clip planes from the content.
                    val aspect = if (height > 0) width.toDouble() / height.toDouble() else 1.0
                    val defaults = CameraConfig()
                    camera.setProjectionFov(
                        defaults.fovDegrees, aspect, defaults.nearPlane, defaults.farPlane, fovVertical(),
                    )
                    defaults.applyTo(camera)

                    // TRANSLUCENT, so the scene is composited over the raw clear colour. An OPAQUE
                    // view clears inside the HDR pass, and the tone mapper then changes the
                    // background (#3879).
                    view.setBlendMode(viewBlendModeTranslucent())
                    renderer.setClearOptions(backgroundClearOptions(BackgroundColor.DEFAULT))

                    val colorGrading = filmicColorGrading(engine)
                    view.setColorGrading(colorGrading)

                    // Soft contact shadows
                    view.setAmbientOcclusionOptions(js("""({
                        enabled: true,
                        radius: 0.3,
                        bias: 0.0005,
                        intensity: 1.0,
                        quality: 1
                    })"""))

                    // Subtle bloom for emissive/bright highlights
                    view.setBloomOptions(js("""({
                        enabled: true,
                        strength: 0.1,
                        threshold: true,
                        levels: 4
                    })"""))

                    // Temporal anti-aliasing for smooth edges
                    view.setTemporalAntiAliasingOptions(js("""({
                        enabled: true
                    })"""))

                    val sceneView = SceneView(
                        canvas, engine, renderer, scene, view, camera, swapChain, cameraEntity,
                        colorGrading,
                    )

                    val builder = SceneViewBuilder(sceneView)
                    builder.configure()
                    builder.apply()

                    onReady(sceneView)
                } catch (e: Throwable) {
                    console.error("SceneView: Failed to initialize Filament engine", e)
                    onError?.invoke(e)
                }
            }
            // The Kotlin import of init reads Filament.init at bundle load, even for converters.
            if (assets.isEmpty() && filamentIsReady()) start() else js("Filament").init(assets, start)
        }

        /**
         * Whether Filament's module is loaded already, by an earlier viewer.
         *
         * `Filament.init` calls back only the listeners it holds when the module becomes ready. One
         * handed over after that is stored and never called: with filament.js loaded from a
         * `<script>` tag, a viewer created once another was up (a second tab of the page, a dialog)
         * never resolved and its canvas stayed blank, with no error. The npm bundle wraps `init`
         * for the same reason (`npm/filament-browser-footer.js`).
         */
        private fun filamentIsReady(): Boolean =
            js("typeof Filament !== 'undefined' && Filament.isReady === true").unsafeCast<Boolean>()
    }

    /** Resize the viewport to match the canvas dimensions. Call on window resize. */
    fun resize(width: Int = canvas.clientWidth, height: Int = canvas.clientHeight) {
        if (width <= 0 || height <= 0) return
        canvas.width = width
        canvas.height = height
        view.setViewport(viewport(0, 0, width, height))
        applyProjection()
        requestRender()
    }

    /**
     * Applies the perspective projection for the canvas aspect, the fitted clip planes and the
     * explicit camera overrides. Outside init, the only place that sets it.
     */
    private fun applyProjection() {
        val width = canvas.width
        val height = canvas.height
        if (width <= 0 || height <= 0) return
        val projection = resolveProjection()
        camera.setProjectionFov(
            fovInDegrees = projection.fovDegrees,
            aspect = width.toDouble() / height.toDouble(),
            near = projection.nearPlane,
            far = projection.farPlane,
            fov = fovVertical()
        )
    }

    private fun resolveProjection() =
        ContentCentering.resolveProjection(explicitFov, explicitNear, explicitFar, clipNear, clipFar)

    /** Retain camera DSL projection overrides and apply them before the first content fit. */
    internal fun applyProjection(config: CameraConfig) {
        explicitFov = config.explicitFovDegrees
        explicitNear = config.explicitNearPlane
        explicitFar = config.explicitFarPlane
        applyProjection()
    }

    /**
     * Set the background shown wherever the scene draws nothing, as straight sRGB components
     * `0..1`: the exact colour on screen, never tone-mapped. An [a] below `1` lets the page behind
     * the canvas show through; `a = 0` is a fully transparent canvas. A skybox, when set, covers
     * it.
     */
    fun setBackgroundColor(r: Double, g: Double, b: Double, a: Double = 1.0) {
        renderer.setClearOptions(backgroundClearOptions(BackgroundColor.clearColor(r, g, b, a)))
        requestRender()
    }

    /** Enable automatic viewport resizing when the canvas CSS size changes. */
    var autoResize = true

    /**
     * `true` once the browser has taken this canvas's WebGL context away — graphics memory
     * ran out, the GPU process restarted, or too many contexts are open. Filament cannot
     * resume on a restored context, so nothing is drawn from then on, and this stays `true`
     * even if the browser restores the context: the page has to build a new viewer (in
     * practice, reload).
     */
    var isContextLost: Boolean = false
        private set

    /**
     * Called once when the WebGL context is lost ([isContextLost]). Set it to tell the visitor
     * your own way, or to rebuild the viewer. While it is `null` the view says so itself: a
     * short notice with a Reload button covers the canvas and follows its size, so the page is
     * never left with a blank rectangle and no explanation.
     *
     * The notice also stays away from a page that handles the loss without this property: one
     * whose own `webglcontextlost` listener calls `preventDefault()`, or whose canvas carries
     * `data-sceneview-context-notice="off"`. It is removed if the context is restored.
     */
    var onContextLost: (() -> Unit)? = null

    private var contextLostNotice: ContextLostNotice? = null

    private val contextLostListener: (Event) -> Unit = { handleContextLost(it) }
    private val contextRestoredListener: (Event) -> Unit = { removeContextLostNotice() }

    init {
        canvas.addEventListener(CONTEXT_LOST_EVENT, contextLostListener)
        canvas.addEventListener(CONTEXT_RESTORED_EVENT, contextRestoredListener)
    }

    private fun removeContextLostNotice() {
        contextLostNotice?.remove()
        contextLostNotice = null
    }

    private fun handleContextLost(event: Event) {
        if (isContextLost || destroyed) return
        isContextLost = true
        // Every draw would be an error on a lost context, for ever: stop asking for frames.
        stopRendering()
        console.error(
            "SceneView: the browser took the WebGL context of this canvas away " +
                "(graphics memory ran out, or the GPU process restarted). The view has " +
                "stopped; create a new viewer or reload the page. See SceneView.onContextLost."
        )
        val handler = onContextLost
        if (handler != null) {
            handler()
            return
        }
        // Once every listener of the event has run: a page that calls preventDefault() in its
        // own, registered after this one, is handling the loss and wants no notice from here.
        window.setTimeout({
            if (!destroyed && !event.defaultPrevented &&
                canvas.getAttribute(CONTEXT_NOTICE_ATTRIBUTE) != "off"
            ) {
                removeContextLostNotice()
                contextLostNotice = ContextLostNotice(canvas).also { it.show() }
            }
        }, 0)
    }

    /** Start the render loop using requestAnimationFrame. */
    fun startRendering() {
        if (isRunning || destroyed || isContextLost) return
        isRunning = true
        requestRender()
        renderLoop(0.0)
    }

    /** Stop the render loop. */
    fun stopRendering() {
        isRunning = false
        updateLoop()
    }

    private fun updateLoop() {
        if (!isRunning || !activity.active) {
            animationFrameId?.let { window.cancelAnimationFrame(it) }
            animationFrameId = null
            // A background tab alone keeps the browser's animation clock.
            if (!isRunning || !activity.inViewport) lastTimestamp = 0.0
        } else if (animationFrameId == null) {
            requestRender()
            animationFrameId = window.requestAnimationFrame(renderLoopRef)
        }
    }

    private fun snapshot() {
        // Redraw the discarded WebGL buffer without advancing the clock or scheduling a tick.
        if (isRunning && activity.needsSnapshot) renderFrame(lastTimestamp, force = true)
    }

    /**
     * Load a glTF/GLB, or a **3MF** (`.3mf`), model from a URL and add it to the scene. On the web,
     * a 3MF model part may occupy up to 128 MiB after decompression, whatever the archive size.
     *
     * Loading the same URL again replaces the previous direct load. Use [addModelNode] for
     * independent instances of the same model.
     *
     * @param url URL to the .glb, .gltf or .3mf file, including a `blob:` URL (a file dropped on
     *   the page)
     * @param onLoaded Optional callback when the model is fully loaded (with resources)
     * @param autoAnimate When `true` (default) the render loop plays the model's animation 0;
     *   `false` renders it static.
     * @param scale Uniform local scale of the root entity, like Android
     *   `ModelNode(scale = Scale(value))`; it does not normalize the size (`scaleToUnits`).
     */
    fun loadModel(
        url: String,
        onLoaded: ((FilamentAsset) -> Unit)? = null,
        autoAnimate: Boolean = true,
        scale: Float = 1f,
    ) = loadModelInternal(url, onLoaded, autoAnimate, scale)

    /** The asset's animation player, `null` when it has no animations. */
    private fun assetAnimatorOrNull(asset: FilamentAsset): Animator? =
        @Suppress("SwallowedException")
        try {
            asset.getInstance().getAnimator()
        } catch (e: Throwable) {
            null
        }

    /**
     * [loadModel] for a [modelNode], which owns the asset and adopts its root before the first
     * frame.
     */
    internal fun loadModelInternal(
        url: String,
        onLoaded: ((FilamentAsset) -> Unit)? = null,
        autoAnimate: Boolean = true,
        scale: Float = 1f,
        modelNode: ModelNode? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        if (destroyed) {
            onError?.invoke(CancellationException("SceneView has been destroyed"))
            return
        }
        val assetKey: Any = modelNode ?: url
        loadCancellations[assetKey]?.invoke(CancellationException("Model load replaced: $url"))
        val loader = assetLoader ?: engine.createAssetLoader().also { assetLoader = it }

        // The folder of the model, to resolve the files a `.gltf` names. Absolute: the loader
        // resolves each of them with `new URL(name, basePath)`, which throws on a relative base,
        // so `loadModel("models/chair.gltf")` was rejected while the same `.glb` loaded.
        val basePath = absoluteUrl(url).substringBeforeLast('/') + "/"

        pendingLoads++
        var loadSettled = false
        var createdAsset: FilamentAsset? = null
        fun settleLoad(error: Throwable? = null): Boolean {
            if (loadSettled) return false
            loadSettled = true
            loadCancellations.remove(assetKey)
            pendingLoads--
            requestRender()
            if (error != null) onError?.invoke(error)
            return true
        }
        loadCancellations[assetKey] = { error ->
            if (loadedAssets.current(assetKey) == createdAsset) loadedAssets.release(assetKey)
            settleLoad(error)
        }

        window.fetch(url).then { response ->
            if (!response.ok) error("Failed to fetch model from $url (HTTP ${response.status})")
            response.arrayBuffer()
        }.then { buffer ->
            // See [destroyed]. `superseded` only covers the later loadResources step.
            if (loadSettled || destroyed || modelNode?.isDestroyed == true) {
                console.log(
                    "SceneView: dropped stale model load for $url " +
                        "(SceneView or ModelNode destroyed before fetch resolved)",
                )
                settleLoad(CancellationException("Model load cancelled: $url"))
                return@then null
            }
            // A `.3mf` becomes a GLB here; anything else passes through as the same instance.
            val payload = ThreeMfConverter.convert(buffer.unsafeCast<ArrayBuffer>())
            // Filament.js has no `image/webp` texture provider: re-encode embedded WebP images to
            // PNG. A model without WebP passes through as the same instance.
            WebPTextureTranscoder.transcode(payload)
        }.then { transcoded ->
            // `null` is the destroyed-before-fetch bail-out above, already settled.
            val modelBytes = transcoded.unsafeCast<ArrayBuffer?>() ?: return@then
            // The transcode is async too: same guard as above.
            if (loadSettled || destroyed || modelNode?.isDestroyed == true) {
                console.log(
                    "SceneView: dropped stale model load for $url " +
                        "(SceneView or ModelNode destroyed during WebP transcode)",
                )
                settleLoad(CancellationException("Model load cancelled: $url"))
                return@then
            }
            // A Uint8Array view: embind rejects a raw ArrayBuffer.
            val asset = loader.createAsset(Uint8Array(modelBytes))
            if (asset != null) {
                createdAsset = asset
                // Before anything else can fail: the tracker hides the replaced asset now, and
                // frees it once its resource loader has stopped.
                loadedAssets.replaceWith(assetKey, asset)

                val entities = asset.getEntities()
                scene.addEntities(entities)

                applyRootScale(asset, scale)
                // Before the first frame can paint the untransformed asset.
                modelNode?.adoptChildEntity(asset.getRoot())

                val loadedModel = LoadedModel(
                    asset, assetAnimatorOrNull(asset), nodeOwned = modelNode != null,
                    autoAnimate = autoAnimate, scale = scale,
                )
                registerModel(loadedModel)

                val job = createModelResourceLoad(
                    engine, asset, basePath,
                    onDone = {
                        resourceLoads.remove(asset)
                        try {
                            // The loader has stopped and any deferred destruction has run: a
                            // removed model must never touch its asset.
                            if (!loadedModel.superseded) {
                                asset.releaseSourceData()
                                markModelLoaded(loadedModel)
                                console.log("SceneView: Model loaded from $url (${entities.size} entities)")
                                if (settleLoad()) onLoaded?.invoke(asset)
                            } else {
                                settleLoad(CancellationException("Model load cancelled: $url"))
                            }
                        } catch (error: Throwable) {
                            if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
                            settleLoad(error)
                        }
                    },
                    onError = { error ->
                        resourceLoads.remove(asset)
                        // Only release this load's slot; a replacement may already
                        // own the key. Removed assets were freed by the job itself.
                        if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
                        if (!destroyed) console.error("SceneView: Error loading resources from $url", error)
                        settleLoad(Throwable("Error loading model resources from $url: $error"))
                    },
                )
                resourceLoads[asset] = job
                job.start()
            } else {
                val error = IllegalArgumentException("AssetLoader failed to parse model from $url")
                console.error("SceneView: ${error.message}")
                settleLoad(error)
            }
        }.catch { error ->
            if (loadedAssets.current(assetKey) == createdAsset) loadedAssets.release(assetKey)
            console.error("SceneView: Error fetching model from $url", error)
            settleLoad(error)
        }
    }

    /** Release node-owned model/geometry content; native destruction waits for its loader. */
    internal fun releaseModelAsset(node: Node) {
        loadCancellations[node]?.invoke(CancellationException("Model node destroyed"))
        loadedAssets.release(node)
        requestRender()
    }

    /**
     * Fetches and parses a Gaussian Splatting file (INRIA `.ply`, Niantic `.spz`, or `.splat`) with the shared
     * parsers. [onError] gets a failed fetch or parse, already logged.
     */
    internal fun loadSplatCloud(
        url: String,
        onError: ((Throwable) -> Unit)? = null,
        onLoaded: (io.github.sceneview.core.splat.SplatCloud) -> Unit,
    ) = fetchBytes(
        "splat", url,
        onCancel = onError,
        onError = { error ->
            console.error("SceneView: Error fetching splat file from $url", error)
            onError?.invoke(Throwable("fetch failed for $url: $error"))
        },
    ) { buffer ->
        // A Kotlin/JS ByteArray is an Int8Array: no copy.
        val bytes = org.khronos.webgl.Int8Array(buffer).unsafeCast<ByteArray>()
        val cloud = try {
            // A relative URL can also carry a query or fragment. Only its path names the format.
            val path = url.substringBefore('?').substringBefore('#')
            val count = buffer.byteLength / 32
            if (count > SplatWebBuffers.MAX_SPLATS && path.endsWith(".splat", ignoreCase = true)) {
                // A PLY or SPZ signature still wins over a misleading extension.
                val head = bytes.copyOf(minOf(bytes.size, 4097))
                if (ModelFormat.sniff(path, head) == ModelFormat.SPLAT) {
                    SplatWebBuffers.requireSupportedCount(count)
                }
            }
            SplatParser.parse(bytes, path)
        } catch (e: Throwable) {
            console.error("SceneView: failed to parse splat file from $url", e)
            onError?.invoke(e)
            return@fetchBytes
        }
        console.log("SceneView: splat cloud loaded from $url (${cloud.count} splats)")
        onLoaded(cloud)
    }

    /**
     * Fetches [url] and hands its bytes to [use], unless [destroy] ran meanwhile. [onError] gets a
     * failed fetch or a throwing [use].
     */
    private fun fetchBytes(
        kind: String,
        url: String,
        onError: (Throwable) -> Unit,
        onCancel: ((Throwable) -> Unit)? = null,
        use: (ArrayBuffer) -> Unit,
    ) {
        if (destroyed) {
            onCancel?.invoke(CancellationException("SceneView has been destroyed"))
            return
        }
        // Each request owns a slot, even when two nodes load the same URL. Settle it
        // before calling user code, which may itself dispose the viewer.
        val key = Any()
        pendingLoads++
        fun finish() {
            if (loadCancellations.remove(key) == null) return
            pendingLoads--
            requestRender()
        }
        loadCancellations[key] = { error ->
            finish()
            onCancel?.invoke(error)
        }
        window.fetch(url).then {
            if (!it.ok) error("Failed to fetch $kind (HTTP ${it.status})")
            if (destroyed) null else it.arrayBuffer()
        }.then { buffer ->
            if (!destroyed) {
                finish()
                use(buffer.unsafeCast<ArrayBuffer>())
            }
        }.catch { error ->
            if (!destroyed) {
                finish()
                onError(error)
            }
        }
    }

    /**
     * Load the default neutral IBL environment.
     * Provides physically-correct PBR reflections without a visible skybox —
     * models look like they're in a photography studio.
     */
    fun loadDefaultEnvironment() {
        defaultIblRequested = true
        loadEnvironment(DEFAULT_IBL_URL)
    }

    /** Load an IBL (Image-Based Lighting) from a KTX file URL. */
    fun loadEnvironment(iblUrl: String, skyboxUrl: String? = null) {
        val lightRequest = ++iblRequest
        fetchBytes(
            "IBL", iblUrl,
            onError = {
                console.error("SceneView: Error loading IBL from $iblUrl", it)
                // Only retry a displaced default. Self-hosted scenes never opt into it.
                if (!destroyed && lightRequest == iblRequest && releaseIbl == null &&
                    defaultIblRequested && iblUrl != DEFAULT_IBL_URL
                ) loadDefaultEnvironment()
            },
        ) { buffer ->
            if (lightRequest != iblRequest) return@fetchBytes
            val options = js("({})")
            val ibl = engine.createIblFromKtx1(Uint8Array(buffer), options)
            scene.setIndirectLight(ibl)
            releaseIbl?.invoke()
            releaseIbl = {
                val texture = ibl.getReflectionsTexture()
                engine.destroyIndirectLight(ibl)
                releaseCubemap(texture, options.ktx)
            }
            console.log("SceneView: IBL loaded from $iblUrl")
        }

        // Optionally load a skybox from a separate KTX file
        skyboxUrl?.let { url ->
            val skyRequest = ++skyboxRequest
            fetchBytes(
                "skybox", url,
                onError = { console.error("SceneView: Error loading skybox from $url", it) },
            ) { buffer ->
                if (skyRequest != skyboxRequest) return@fetchBytes
                // The skybox helper accepts a bundle but does not return one.
                val descriptor = js("Filament").Buffer(Uint8Array(buffer))
                val options = js("({ktx: new Filament.Ktx1Bundle(descriptor)})")
                val sky = engine.createSkyFromKtx1(descriptor, options)
                scene.setSkybox(sky)
                releaseSkybox?.invoke()
                releaseSkybox = {
                    val texture = sky.getTexture()
                    engine.destroySkybox(sky)
                    releaseCubemap(texture, options.ktx)
                }
                console.log("SceneView: Skybox loaded from $url")
            }
        }
    }

    /**
     * Adds a [node] to the retained node tree: under [parent] when given (Filament then composes
     * `world = parentWorld * local`), else as a root node.
     */
    fun addNode(node: Node, parent: Node? = null) {
        sceneGraph.addNode(node, parent)
        // On the whole subtree, so animated nodes keep the on-demand renderer awake.
        node.propagateInvalidate(renderGate::requestRender)
        requestRender()
    }

    /**
     * Removes a [node] (and its whole subtree) from the node tree.
     *
     * Filament content stays in the scene and transform changes still repaint it.
     * Re-add the node to resume graph updates, or call [Node.destroy] to free it.
     */
    fun removeNode(node: Node) {
        sceneGraph.removeNode(node)
        requestRender()
    }

    /**
     * Picks the retained nodes under a screen point, as Android's node picking does: the ray
     * through that point is tested against each node's [Node.collisionShape] where the node is now.
     *
     * @param x Horizontal coordinate in **canvas pixels** (0 = left). For a pointer event on the
     *   canvas use `event.offsetX * (canvas.width / canvas.clientWidth)` when the backing store is
     *   scaled (devicePixelRatio canvases).
     * @param y Vertical coordinate in canvas pixels (0 = top).
     * @return Hits sorted nearest-first; empty when nothing is under the point. Invisible
     *   ([Node.isVisible]), non-hittable ([Node.isHittable]) and shape-less nodes are skipped.
     */
    fun hitTest(x: Float, y: Float): List<HitResult> {
        val ray = screenPointToRay(
            x = x,
            y = y,
            viewportWidth = canvas.width.toFloat(),
            viewportHeight = canvas.height.toFloat(),
            projection = readMat4(camera.getProjectionMatrix()).toTransform(),
            cameraModel = readMat4(camera.getModelMatrix()).toTransform(),
        )
        return hitTest(ray)
    }

    /**
     * Picks the retained nodes intersected by a world-space [ray], for example an XR controller
     * pose.
     */
    fun hitTest(ray: Ray): List<HitResult> {
        refreshCollisionShapes()
        return sceneGraph.hitTest(ray)
    }

    /**
     * Re-derives every node's world-space shape from its local [Node.collisionShape]. Runs per hit
     * test, not per frame.
     */
    private fun refreshCollisionShapes() {
        fun visit(sceneNode: SceneNode) {
            (sceneNode as? Node)?.let { node ->
                val local = node.collisionShape
                if (local != null) {
                    sceneGraph.setCollisionShape(
                        node,
                        local.transform(TransformProvider { node.worldTransform.toMatrix() }),
                    )
                } else {
                    // A nulled shape must also drop the world shape derived earlier.
                    sceneGraph.removeCollisionShape(node)
                }
            }
            sceneNode.childNodes.forEach { visit(it) }
        }
        sceneGraph.rootNodes.forEach { visit(it) }
    }

    fun addLight(config: LightConfig) {
        buildLightEntity(config)
    }

    internal fun releaseLight(entity: Entity) {
        if (!lightEntities.remove(entity)) return
        scene.remove(entity)
        engine.destroyEntity(entity)
        requestRender()
    }

    /**
     * Builds a Filament light from [config], adds it to the scene and tracks its entity, which
     * [destroy] frees.
     */
    internal fun buildLightEntity(config: LightConfig): Entity {
        val entity = newEntity()

        // Embind enum values: a raw int throws a BindingError. `\$` escapes string interpolation.
        val lightType: dynamic = when (config.type) {
            LightType.DIRECTIONAL -> js("Filament.LightManager\$Type.DIRECTIONAL")
            LightType.POINT -> js("Filament.LightManager\$Type.POINT")
            LightType.SPOT -> js("Filament.LightManager\$Type.SPOT")
        }

        // The runtime global, see newEntity().
        val filament: dynamic = js("Filament")
        val builder = filament.LightManager.Builder(lightType).unsafeCast<LightManagerBuilder>()
        builder.intensity(config.intensity)
        builder.color(float3(
            config.colorR.toDouble(),
            config.colorG.toDouble(),
            config.colorB.toDouble()
        ))
        builder.castShadows(true)

        if (config.type == LightType.DIRECTIONAL) {
            builder.direction(float3(
                config.directionX.toDouble(),
                config.directionY.toDouble(),
                config.directionZ.toDouble()
            ))
        } else {
            builder.position(float3(
                config.positionX.toDouble(),
                config.positionY.toDouble(),
                config.positionZ.toDouble()
            ))
            builder.falloff(10.0)
        }

        builder.build(engine, entity)
        scene.addEntity(entity)
        lightEntities.add(entity)
        requestRender()
        return entity
    }

    /**
     * Add a procedural geometry primitive to the scene. The shared geometry generators feed an
     * in-memory GLB, so primitives get the same PBR materials as loaded models.
     *
     * @param config Geometry configuration (type, size, color, position, scale)
     * @param nodeOwned `true` when the caller frames the primitive itself through a node: the
     *   auto-centre pass then leaves it alone.
     * @return The created asset, its buffers still uploading, or `null` if the build failed.
     */
    fun addGeometry(config: GeometryConfig, nodeOwned: Boolean = false): FilamentAsset? =
        addGeometryInternal(config, nodeOwned)

    internal fun addGeometryInternal(
        config: GeometryConfig,
        nodeOwned: Boolean,
        assetKey: Any = Any(),
    ): FilamentAsset? {
        val glbBuffer = GeometryGLBBuilder.buildGLB(config)
        val loader = assetLoader ?: engine.createAssetLoader().also { assetLoader = it }

        pendingLoads++
        var geomSettled = false
        fun settleGeometry() {
            if (!geomSettled) { geomSettled = true; pendingLoads--; requestRender() }
        }
        var createdAsset: FilamentAsset? = null
        try {
            val asset = loader.createAsset(Uint8Array(glbBuffer))
            if (asset != null) {
                createdAsset = asset
                loadedAssets.replaceWith(assetKey, asset)
                val entities = asset.getEntities()
                scene.addEntities(entities)

                val loadedModel = LoadedModel(asset, assetAnimatorOrNull(asset), nodeOwned)
                registerModel(loadedModel)
                // Uploads the vertex and index buffers: needed even without external resources.
                val job = createModelResourceLoad(
                    engine, asset, "",
                    onDone = {
                        resourceLoads.remove(asset)
                        try {
                            if (!loadedModel.superseded) {
                                asset.releaseSourceData()
                                markModelLoaded(loadedModel)
                            }
                        } finally {
                            settleGeometry()
                        }
                    },
                    onError = { error ->
                        resourceLoads.remove(asset)
                        if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
                        (assetKey as? GeometryNode)?.let { node ->
                            node.asset = null
                            node.collisionShape = null
                        }
                        if (!destroyed) console.error("SceneView: Error loading geometry resources", error)
                        settleGeometry()
                    },
                )
                resourceLoads[asset] = job
                job.start()
                console.log("SceneView: Geometry '${config.geometryType.name.lowercase()}' added")
                // A synchronous resource-loader failure already released the asset.
                return asset.takeIf { loadedAssets.current(assetKey) == it }
            } else {
                console.error("SceneView: Failed to create geometry asset for ${config.geometryType}")
                settleGeometry()
                return null
            }
        } catch (e: Throwable) {
            if (loadedAssets.current(assetKey) == createdAsset) loadedAssets.release(assetKey)
            console.error("SceneView: Error creating geometry ${config.geometryType}", e)
            settleGeometry()
            return null
        }
    }

    /**
     * Fit the camera to frame all loaded models where they are drawn; the clip planes follow their
     * size.
     *
     * @param margin Multiplier on the fit distance, as iOS `framingMargin`: `1.0` (default) is a
     *   `2.5 × radius` fit, `< 1` frames tighter, `> 1` leaves more air. Clamped to `0.2…10`.
     *   **Not** Android's additive `padding` fraction: `margin == 1 + padding`. It is kept for the
     *   automatic re-framing that follows a load.
     */
    fun fitToModels(margin: Double = 1.0) {
        framingMargin = margin
        if (models.isEmpty()) return
        fitToBounds(ContentCentering.union(worldContentBoxes()), margin)
        requestRender()
    }

    /**
     * Scaled bounds of the flat models, before centring: [refreshContentCentering] needs an
     * absolute offset.
     */
    private fun contentBoxes(): List<ContentCentering.Aabb> = flatModels.mapNotNull { model ->
        assetBox(model)?.let { ContentCentering.scale(it, model.scale.toDouble()) }
    }

    /**
     * Every fully loaded model's box where it is drawn: transformed by the root's world transform,
     * which carries the scale, the centring pivot and any node transform.
     */
    private fun worldContentBoxes(): List<ContentCentering.Aabb> = models.mapNotNull { model ->
        val box = assetBox(model) ?: return@mapNotNull null
        try {
            val tm = transformManager
            val root = model.asset.getRoot()
            if (!tm.hasComponent(root)) return@mapNotNull ContentCentering.scale(box, model.scale.toDouble())
            ContentCentering.transformed(box, readMat4(tm.getWorldTransform(tm.getInstance(root))))
        } catch (e: Throwable) {
            console.warn("SceneView: framing a model on its asset-space bounds (no world transform)", e)
            ContentCentering.scale(box, model.scale.toDouble())
        }
    }

    /** [model]'s asset-space `getBoundingBox()`, or `null` while it is not readable. */
    private fun assetBox(model: LoadedModel): ContentCentering.Aabb? {
        if (!model.loaded) return null
        return try {
            val aabb = model.asset.getBoundingBox()
            ContentCentering.Aabb(readNumbers(aabb.min, 3), readNumbers(aabb.max, 3))
        } catch (e: Throwable) {
            // The pass re-runs on later frames until the framing has settled.
            console.warn("SceneView: skipping a model in auto-center (bounds not ready)", e)
            null
        }
    }

    /**
     * Moves the orbit camera so that [bounds] fits the frustum, and the clip planes with it: a 2 cm
     * model sits in front of a fixed 0.1 m near plane.
     */
    private fun fitToBounds(bounds: ContentCentering.Aabb?, margin: Double) {
        if (bounds == null) return
        val controller = cameraController ?: return
        val center = ContentCentering.center(bounds)
        val radius = ContentCentering.diagonal(bounds) / 2.0
        if (!(radius > 0.0) || !radius.isFinite()) return

        val distance = ContentCentering.fitDistance(radius, margin, resolveProjection().fovDegrees)
        // The zoom limits must admit the fit distance, or the controller clamps it away.
        controller.minDistance = minOf(radius * 0.5, distance)
        controller.maxDistance = maxOf(radius * 10.0, distance)
        controller.target(center[0], center[1], center[2])
        controller.distance = distance

        val planes = ContentCentering.clipPlanes(radius, controller.maxDistance)
        clipNear = planes[0]
        clipFar = planes[1]
        applyProjection()
    }

    /**
     * Centres the flat content on the world origin through [contentRoot], then fits the orbit
     * camera to it. Runs every frame until the union diagonal has settled, see [AutoCenterGate]: a
     * model that lands later re-frames the whole scene.
     *
     * @return `true` while the pass is active, so the frame is painted.
     */
    private fun refreshContentCentering(): Boolean {
        if (!autoCenterGate.shouldRun(autoCenterContent, flatModels.isNotEmpty())) return false

        val union = ContentCentering.union(contentBoxes())
        val offset = ContentCentering.centeringOffset(union) ?: return false

        val diagonal = ContentCentering.diagonal(union)
        if (!autoCenterGate.shouldFrame(diagonal)) {
            autoCenterGate.recordFraming(diagonal)
            return true
        }

        val root = contentRoot ?: Node(engine, newEntity()).also {
            it.name = "content-root"
            contentRoot = it
            addNode(it)
        }
        adoptFlatRoots(root)
        // Absolute: the pivot starts at the origin, so a re-run overwrites it.
        root.position = io.github.sceneview.math.Position(
            offset[0].toFloat(),
            offset[1].toFloat(),
            offset[2].toFloat(),
        )

        // The union as the pivot moved it, at the margin that the caller last asked for.
        fitToBounds(ContentCentering.translated(union, offset), framingMargin)

        autoCenterGate.recordFraming(diagonal)
        console.log(
            "SceneView: auto-centered content (offset ${offset[0]}, ${offset[1]}, " +
                "${offset[2]}, diagonal $diagonal)",
        )
        return true
    }

    /** Reads a column-major 4x4 matrix, a flat JS `number[]`. */
    private fun readMat4(mat: dynamic) = readNumbers(mat, 16)

    private fun readNumbers(values: dynamic, size: Int) =
        DoubleArray(size) { (values[it] as Number).toDouble() }

    /**
     * Multiplies the current root transform of [asset] by [scale], translation left as is: the
     * model grows about its own root, like Android `ModelNode(scale = Scale(value))`. A failure is
     * only logged, so a malformed asset cannot break the load.
     */
    private fun applyRootScale(asset: FilamentAsset, scale: Float) {
        if (scale == 1f) return
        try {
            val tm = transformManager
            val root = asset.getRoot()
            if (!tm.hasComponent(root)) tm.create(root)
            val instance = tm.getInstance(root)
            val matrix: dynamic = tm.getTransform(instance)
            // The 3×3 linear block only: neither the translation (12, 13, 14) nor the last row.
            for (i in 0 until 12) if (i % 4 != 3) matrix[i] = matrix[i] * scale.toDouble()
            tm.setTransform(instance, matrix)
        } catch (e: Throwable) {
            console.error("SceneView: failed to apply root scale $scale", e)
        }
    }

    /** Clean up all Filament resources. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        loadCancellations.values.toList().forEach {
            it(CancellationException("SceneView destroyed"))
        }
        stopRendering()
        activity.dispose()
        canvas.removeEventListener(CONTEXT_LOST_EVENT, contextLostListener)
        canvas.removeEventListener(CONTEXT_RESTORED_EVENT, contextRestoredListener)
        removeContextLostNotice()
        cameraController?.dispose()

        // Snapshot first: removing a root detaches its children. Then free each node exactly once.
        val graphNodes = sceneGraph.findAllNodes { true }
        sceneGraph.rootNodes.toList().forEach { sceneGraph.removeNode(it) }
        graphNodes.forEach { (it as? Node)?.destroy() }

        // Stop every loader before freeing the asset loader or the engine, including those of nodes
        // already removed from loadedAssets.
        models.forEach { it.superseded = true }
        resourceLoads.values.toList().forEach { it.cancel() }

        loadedAssets.release()
        assetLoader?.delete()
        models.clear()

        // Filament.js destroyEntity releases all attached components, including the light.
        lightEntities.toList().forEach(::releaseLight)

        // Detach from the scene first, so that it never holds a freed handle.
        releaseIbl?.let {
            scene.setIndirectLight(null)
            it()
            releaseIbl = null
        }
        releaseSkybox?.let {
            scene.setSkybox(null)
            it()
            releaseSkybox = null
        }

        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyColorGrading(colorGrading)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        // Does not recycle the entity id: with filament.js 1.52.3 `EntityManager.destroy()` is a
        // no-op on the id pool, unlike Android's.
        engine.destroyEntity(cameraEntity)
        engine.destroySwapChain(swapChain)
        // Run the destroy commands on this engine's own WebGL context before it goes. Filament.js
        // makes a context current in `execute()` only, so without this `Engine.destroy` flushed
        // them into the context of whichever viewer drew last: the other viewer of the page.
        engine.execute()
        val filament: dynamic = js("Filament")
        filament.Engine.destroy(engine)
    }

    /**
     * One `requestAnimationFrame` tick: resize, camera, node and glTF animations, then the pending
     * async Filament work. The GPU frame itself is submitted only when something changed, see
     * [RenderGate].
     */
    private fun renderLoop(timestamp: Double) {
        if (!isRunning || !activity.active) return
        renderFrame(timestamp)
        if (isRunning) animationFrameId = window.requestAnimationFrame(renderLoopRef)
    }

    private fun renderFrame(timestamp: Double, force: Boolean = false) {
        if (autoResize) {
            val w = canvas.clientWidth
            val h = canvas.clientHeight
            if (w != canvas.width || h != canvas.height) resize(w, h)
        }

        // A final framing pass still paints on the tick that latches the gate.
        val autoCenterActive = refreshContentCentering()

        // The camera moves by elapsed time, not per frame: same speed at any refresh rate.
        val deltaSeconds = if (lastTimestamp > 0) (timestamp - lastTimestamp) / 1000.0 else 0.0
        lastTimestamp = timestamp
        val cameraMoved = cameraController?.update(deltaSeconds) ?: false

        if (sceneGraph.rootNodes.isNotEmpty()) {
            sceneGraph.dispatchFrame(deltaSeconds.toFloat())
        }

        // Indexed loop: no iterator allocated per frame.
        var animating = false
        for (i in models.indices) {
            val model = models[i]
            if (!model.autoAnimate) continue
            val animator = model.animator ?: continue
            val count = animator.getAnimationCount()
            if (count > 0) {
                animating = true
                model.animationTime += deltaSeconds
                val duration = animator.getAnimationDuration(0)
                if (duration > 0) model.animationTime %= duration
                animator.applyAnimation(0, model.animationTime)
                animator.updateBoneMatrices()
            }
        }

        // Always, so streamed uploads progress on skipped frames too.
        engine.execute()

        val active = activity.streamRequested || cameraMoved || animating || pendingLoads > 0 || autoCenterActive
        // A synchronous readback cannot wait for the next frame.
        if ((force || renderGate.shouldRender(active)) && (renderer.beginFrame(swapChain) || force)) {
            renderer.renderView(view)
            renderer.endFrame()
            // Only after a real submit: a frame Filament skipped for pacing must not count.
            renderGate.didRender()
        }
    }
}

private const val CONTEXT_LOST_EVENT = "webglcontextlost"
private const val CONTEXT_RESTORED_EVENT = "webglcontextrestored"
private const val CONTEXT_NOTICE_ATTRIBUTE = "data-sceneview-context-notice"

/**
 * DSL builder for SceneView configuration.
 */
class SceneViewBuilder(private val sceneView: SceneView) {
    private var cameraConfig: CameraConfig? = null
    private var lightConfig: LightConfig? = null
    private val modelConfigs = mutableListOf<ModelConfig>()
    private val geometryConfigs = mutableListOf<GeometryConfig>()
    private var iblUrl: String? = null
    private var skyboxUrl: String? = null
    private var cameraControlsEnabled = true
    private var autoRotateEnabled = false
    private var useDefaultEnvironment = true
    private var autoCenterContentEnabled = true

    /** Configure the camera. */
    fun camera(block: CameraConfig.() -> Unit) {
        cameraConfig = CameraConfig().apply(block)
    }

    /** Configure a directional light. */
    fun light(block: LightConfig.() -> Unit) {
        lightConfig = LightConfig().apply(block)
    }

    internal fun light(config: LightConfig) {
        lightConfig = config
    }

    /** Add a glTF/GLB model by URL. */
    fun model(url: String, block: ModelConfig.() -> Unit = {}) {
        modelConfigs.add(ModelConfig(url).apply(block))
    }

    /** Add a procedural geometry primitive (cube, sphere, cylinder, plane). */
    fun geometry(block: GeometryConfig.() -> Unit) {
        geometryConfigs.add(GeometryConfig().apply(block))
    }

    /** Set environment lighting from KTX IBL files. */
    fun environment(iblUrl: String, skyboxUrl: String? = null) {
        this.iblUrl = iblUrl
        this.skyboxUrl = skyboxUrl
        this.useDefaultEnvironment = false
    }

    /** Disable the default neutral IBL environment. */
    fun noEnvironment() {
        this.useDefaultEnvironment = false
    }

    /** Enable orbit camera controls (drag to orbit, scroll to zoom, touch). Enabled by default. */
    fun cameraControls(enabled: Boolean = true) {
        cameraControlsEnabled = enabled
    }

    /** Enable auto-rotation of the camera around the target. */
    fun autoRotate(enabled: Boolean = true) {
        autoRotateEnabled = enabled
    }

    /**
     * Auto-centre loaded content on the world origin once it has finished loading. Enabled by
     * default; pass `false` for narrative scenes that rely on intentional off-centre placement.
     */
    fun autoCenterContent(enabled: Boolean = true) {
        autoCenterContentEnabled = enabled
    }

    internal fun apply() {
        sceneView.autoCenterContent = autoCenterContentEnabled
        cameraConfig?.let { config ->
            config.applyTo(sceneView.camera)
            sceneView.applyProjection(config)
        }

        // If no explicit light was configured, add model-viewer-like 3-point lighting
        if (lightConfig != null) {
            // Addressable through `sceneGraph`, unlike the default lights below.
            sceneView.addLightNode(lightConfig!!)
        } else {
            // 3-point lighting, in lux, as Android's SceneFactories. Key light first, with
            // Android's DEFAULT_MAIN_LIGHT_DIRECTION.
            sceneView.addLight(defaultMainLightConfig())

            // Fill light — softer, from the opposite side
            val fillLight = LightConfig().apply {
                directional()
                intensity(3_000.0)
                direction(-0.6f, -0.5f, 0.8f)
            }
            sceneView.addLight(fillLight)

            // Rim/back light — highlights edges, cool tint
            val rimLight = LightConfig().apply {
                directional()
                intensity(3_000.0)
                color(0.85f, 0.9f, 1.0f) // slight cool tint
                direction(0.0f, -0.3f, 1.0f)
            }
            sceneView.addLight(rimLight)
        }

        // Load IBL environment for physically-correct PBR reflections
        if (iblUrl != null) {
            sceneView.loadEnvironment(iblUrl!!, skyboxUrl)
        } else if (useDefaultEnvironment) {
            sceneView.loadDefaultEnvironment()
        }

        modelConfigs.forEach { config ->
            sceneView.addModelNode(
                config.url,
                autoAnimate = config.autoAnimate,
                scale = config.scale,
                onLoaded = config.onLoaded,
            )
        }
        geometryConfigs.forEach { config ->
            sceneView.addGeometryNode(config)
        }
        if (cameraControlsEnabled) {
            val cam = cameraConfig ?: CameraConfig()
            sceneView.enableCameraControls(
                distance = cam.eyeZ,
                targetX = cam.targetX,
                targetY = cam.targetY,
                targetZ = cam.targetZ,
                autoRotate = autoRotateEnabled
            )
        }
    }
}

/**
 * [url] resolved against the page, as `fetch` resolves it. A string the browser cannot resolve is
 * returned as it is, and fails where it is fetched.
 */
internal fun absoluteUrl(url: String): String = try {
    js("new URL(url, document.baseURI).href").unsafeCast<String>()
} catch (_: Throwable) {
    url
}
