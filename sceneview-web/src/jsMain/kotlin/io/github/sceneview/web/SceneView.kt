package io.github.sceneview.web

import io.github.sceneview.collision.Ray
import io.github.sceneview.collision.TransformProvider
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
import kotlinx.browser.window
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event
import kotlin.coroutines.cancellation.CancellationException

/**
 * SceneView for Web -- Filament.js based 3D viewer.
 *
 * Uses the same Filament rendering engine as SceneView Android,
 * compiled to WebAssembly for browser execution.
 *
 * This class actually initializes the Filament WASM module, creates a real
 * WebGL2 rendering context, and renders 3D content using the GPU.
 *
 * Basic usage:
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

    /**
     * On-demand render gate (#2332). The render loop runs every animation frame
     * for input/animation/upload bookkeeping, but only submits a GPU frame when
     * something actually changed — see [RenderGate]. An idle static scene then
     * costs ~one near-empty rAF callback instead of a full SSAO+bloom+TAA
     * pipeline pass every frame. Starts dirty so the first frame always paints.
     */
    private val renderGate = RenderGate()

    /**
     * Count of asynchronous resource loads currently in flight — a model fetch
     * + `loadResources`, a geometry build, or an environment KTX fetch. While
     * `> 0` the gate treats the scene as active so streamed geometry/textures
     * paint smoothly as they upload, then settle once every load terminates.
     * Each load increments exactly once on entry and decrements exactly once on
     * its first terminal outcome (success, supersession, or error).
     */
    private var pendingLoads = 0

    /**
     * #1597 (Tier-2): set as the FIRST statement of [destroy] so any in-flight
     * async callback that lands after teardown — e.g. a [loadEnvironment] KTX
     * fetch resolving after the WASM Engine is freed — can bail out instead of
     * calling into a destroyed engine/scene (use-after-free). Callbacks that
     * bail MUST still run their settle helper so [pendingLoads] never leaks.
     */
    private var destroyed = false

    /**
     * Stored bound reference to [renderLoop] so the per-frame
     * `requestAnimationFrame` reschedule reuses one function object instead of
     * allocating a fresh member-reference wrapper every tick (#2332).
     */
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

    /** Monotonic counter for synthesising unique tracker keys for un-keyed
     *  (procedural geometry) assets — see [loadedAssets]. */
    private var assetKeySeq = 0

    private val models = mutableListOf<LoadedModel>()
    /** Flat assets whose resource uploads have completed and whose bounds are readable. */
    private val flatModels = mutableListOf<LoadedModel>()
    private var assetLoader: AssetLoader? = null
    // Includes initial fetch/transcode work, before an asset or resource job exists.
    private val modelLoadCancellations = mutableMapOf<Any, (Throwable) -> Unit>()
    private val lightEntities = mutableListOf<Entity>()

    /**
     * Retained-mode node tree (#2024, slice 1). Holds the [Node]s added via
     * [addNode] — the `sceneview-core` [SceneGraph] tracks membership
     * (roots, recursive removal, per-frame dispatch) while transform
     * inheritance itself is composed by Filament's `TransformManager`
     * parent tree, mirroring Android.
     *
     * Slice 1 ships the pure transform graph (empty pivot nodes); the
     * concrete `ModelNode`/`GeometryNode`/`LightNode` subtypes and the
     * `@JsExport` handles arrive in later slices — see
     * `.claude/plans/v5-web-node-graph.md`.
     */
    val sceneGraph = SceneGraph()

    /**
     * The single content-root pivot [Node] the auto-centre pass translates
     * (#2024 slice 3 / P4). Replaces the pre-slice-3 whole-scene design where
     * `refreshContentCentering` offset every flat asset's *own* root entity
     * transform individually: now every flat asset's root is re-parented under
     * this one node, and centring the union is a single node translation —
     * exactly the iOS `contentRoot` Entity approach (the doc at the old
     * `refreshContentCentering` said this was the ideal but impossible without a
     * root node; slice 1's `Node` makes it possible). Lazily created on the
     * first centring pass so a scene with `autoCenterContent = false` never
     * allocates it. Node-owned content (`addModelNode`/…) is framed through its
     * own pivot and is excluded from this pass.
     */
    private var contentRoot: Node? = null

    // Keep the Ktx1Bundle alive for the asynchronous cubemap upload.
    private class Environment<T>(val handle: T, val bundle: dynamic)
    private var iblRequest = 0
    private var skyboxRequest = 0
    private var defaultIblRequested = false

    /**
     * Tracks the Filament `IndirectLight` (IBL) handle currently bound to the
     * scene and its separately owned cubemap. [loadEnvironment] replaces both
     * after binding the next light, and [destroy] releases the last pair (#1496).
     */
    private val indirectLight = EnvironmentResourceTracker<Environment<IndirectLight>> {
        val texture = it.handle.getReflectionsTexture()
        engine.destroyIndirectLight(it.handle)
        releaseCubemap(texture, it.bundle)
    }

    /**
     * Tracks the Filament `Skybox` handle currently bound to the scene, for the
     * same leak-free replacement / teardown reason as [indirectLight]
     * (issue #1496).
     */
    private val skybox = EnvironmentResourceTracker<Environment<Skybox>> {
        val texture = it.handle.getTexture()
        engine.destroySkybox(it.handle)
        releaseCubemap(texture, it.bundle)
    }

    private fun releaseCubemap(texture: Texture?, bundle: dynamic) {
        texture?.let { engine.destroyTexture(it) }
        // A replacement can arrive before the first frame, even while parked.
        engine.execute()
        bundle.delete()
    }

    /** Resource jobs also retain assets detached while loading. */
    private val resourceLoads = mutableMapOf<FilamentAsset, ModelResourceLoad>()

    /**
     * Single owner of every gltfio [FilamentAsset] live in the scene: URL-loaded
     * models ([loadModel], keyed by URL), model nodes (keyed by node), and
     * procedural geometry ([addGeometry], keyed by node or a synthetic id). Destroying
     * a replaced asset once its resource loader stops prevents both the #1597
     * GPU leak and native access to freed assets. Releasing the tracker tears
     * down everything still held at [destroy] time. Mirrors the
     * [indirectLight] / [skybox] leak-free-swap pattern of #1496.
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
     * When `true` (default), the first render frame where the loaded content's
     * union bounding box becomes non-degenerate triggers a one-time translation
     * of every loaded asset's root entity so the scene's centroid lands at the
     * world origin — i.e. at the orbit-camera target.
     *
     * Library-level port of the iOS `autoCenterContent` (issue #1026): demos
     * that place models at non-origin positions (e.g. `z = -2`) then render
     * visually centred in the canvas without each demo having to re-centre
     * itself. Set to `false` for narrative scenes that rely on intentional
     * off-centre placement. Cross-platform parity with iOS #1026 and the
     * Android sibling #1051. Closes #1052.
     */
    var autoCenterContent: Boolean = true
        set(value) {
            if (value && !field) contentRoot?.let(::adoptFlatRoots)
            field = value
            requestRender()
        }

    /**
     * Union-diagonal-stability gate for [refreshContentCentering]: re-frames
     * the scene on every union-bounds growth (so a deferred async model still
     * re-centres — #1540), and latches only once the union diagonal has
     * settled across consecutive frames. Mirrors iOS's `lastFramedDiagonal` +
     * `framingStabilityEpsilon` logic (#1391).
     */
    private val autoCenterGate = AutoCenterGate()

    /**
     * The margin of the last [fitToModels] call, reused by every later automatic fit
     * ([refreshContentCentering]). Without it, the auto-centre pass that runs on the frames
     * after a load re-framed at the default margin and discarded the caller's (#3880).
     */
    private var framingMargin: Double = 1.0

    /**
     * Current near/far clip planes. They follow the fitted content — see
     * [ContentCentering.clipPlanes] — and [resize] re-applies them, so a resize never resets
     * a fitted tiny or huge model back to the metre-scale defaults (#3747, #3880).
     */
    private var clipNear: Double = ContentCentering.DEFAULT_NEAR
    private var clipFar: Double = ContentCentering.DEFAULT_FAR
    private var explicitFov: Double? = null
    private var explicitNear: Double? = null
    private var explicitFar: Double? = null

    /**
     * The engine's [TransformManager], resolved once at construction instead of
     * per model per frame. `engine.getTransformManager()` crosses the WASM↔JS
     * boundary; the auto-center pass ([refreshContentCentering]) ran it inside
     * its per-model loop, paying that marshalling cost N times every non-latched
     * frame for no reason — the handle never changes (#2268).
     */
    private val transformManager: TransformManager = engine.getTransformManager()

    /** Tracks a loaded glTF asset with its animation state. */
    private class LoadedModel(
        val asset: FilamentAsset,
        val animator: Animator?,
        val nodeOwned: Boolean,
        var animationTime: Double = 0.0,
        /**
         * When `true` (the Android `ModelNode` default) the render loop plays
         * the model's animation 0 every frame; when `false` the model renders
         * static — gates the `animator.applyAnimation(0, …)` call in
         * [renderLoop] so `model { autoAnimate(false) }` actually stops playback
         * (#2432).
         */
        val autoAnimate: Boolean = true,
        /**
         * Uniform local scale applied to the asset's root entity at load time
         * (mirrors Android `ModelNode(scale = Scale(value))` — *raw* uniform
         * scale, not `scaleToUnits` normalisation). Baked into the root
         * transform once entities are in the scene, and used to scale this
         * model's asset-space `getBoundingBox()` so the auto-centre / auto-dolly
         * pass frames the *rendered* (scaled) extent (#2432).
         */
        val scale: Float = 1f,
    ) {
        /**
         * `false` until `loadResources` has finished populating this asset's
         * renderable buffers/textures. While `false` the model's
         * `getBoundingBox()` reports a degenerate/wrong box, so the auto-center
         * pass ([refreshContentCentering] via [contentBoxes]) must exclude it —
         * otherwise it frames the scene on an unreadable diagonal (#1597).
         */
        var loaded: Boolean = false

        /**
         * `true` once this model has been removed from rendering — either
         * replaced by a 2nd `loadModel` of the same URL, or torn down by
         * [destroy]. Native destruction waits for resource loading to stop.
         * Set immediately so the still-pending
         * `loadResources(onDone=...)` callback can detect it: a stale `onDone`
         * for a superseded model must become a safe no-op and never touch the
         * freed `FilamentAsset` (`releaseSourceData()`), never flip [loaded],
         * and never re-arm the auto-center gate. Without this guard a quick
         * `loadModel(url)` → `loadModel(url)` (or `destroy()`) before the
         * first load's resources finish is a use-after-free on the WASM
         * heap (#1597 Tier-2 review).
         */
        var superseded: Boolean = false

        /**
         * `true` once this asset's root entity has been re-parented under the
         * shared [contentRoot] pivot (#2024 slice 3 / P4 root-node centering) —
         * done as soon as both the asset and the pivot exist.
         * After that the model no longer carries a per-asset `baseTransform`
         * offset: the single `contentRoot` node translation centres the whole
         * union, exactly like the iOS `contentRoot` Entity. Nodes created
         * through the node factories (`addModelNode`/…) already own their asset
         * root under a pivot, so those are excluded from the flat-content
         * centering pass.
         */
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
        // Streaming roots can inherit the pivot before their bounds are readable.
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
            val clearColor = js("[]")
            clearColor.push(color[0], color[1], color[2], color[3])
            val options = js("{}")
            options["clearColor"] = clearColor
            options["clear"] = true
            return options
        }

        /**
         * Initialize Filament WASM and create a SceneView instance.
         *
         * This is the main entry point. It:
         * 1. Calls Filament.init() to load and compile the WASM module
         * 2. Creates a Filament Engine with a WebGL2 context on the canvas
         * 3. Sets up Scene, View, Camera, Renderer, and SwapChain
         * 4. Applies the user's configuration (camera, lights, models)
         * 5. Calls onReady with the fully initialized SceneView
         *
         * @param canvas The HTML canvas element to render into
         * @param assets List of asset URLs to preload (IBL, skybox KTX files)
         * @param configure DSL block to configure the scene
         * @param onError Callback invoked if initialization fails. Init runs
         *   asynchronously inside the Filament `init` callback, so a thrown
         *   error cannot propagate to the caller's stack — without this hook a
         *   failure is only `console.error`-ed and any Promise wrapping
         *   [create] (e.g. `createViewer`) hangs forever. Wire it to your
         *   reject path so callers see a failed Promise instead of a silent
         *   hang.
         * @param onReady Callback when the SceneView is fully initialized
         */
        fun create(
            canvas: HTMLCanvasElement,
            assets: Array<String> = emptyArray(),
            configure: SceneViewBuilder.() -> Unit = {},
            onError: ((Throwable) -> Unit)? = null,
            onReady: (SceneView) -> Unit
        ) {
            // Step 1: Initialize Filament WASM module and preload any assets
            val initialize: () -> Unit = {
                try {
                    // Step 2: Create the Filament engine with WebGL2 context
                    // Use dynamic call because webpack externals + Kotlin companion objects
                    // don't resolve correctly for Filament's static Engine.create()
                    val filament: dynamic = js("Filament")
                    // `alpha: true` (premultiplied, the WebGL default) so a background
                    // with alpha < 1 lets the page show through the canvas (#3879).
                    // Filament.js merges this over its own defaults (WebGL2, depth on).
                    val engine: Engine = filament.Engine.create(canvas, js("({alpha: true})"))
                        .unsafeCast<Engine>()
                    val renderer = engine.createRenderer()
                    val scene = engine.createScene()
                    val swapChain = engine.createSwapChain()
                    val view = engine.createView()

                    // Step 3: Create camera entity and camera
                    // `unsafeCast`, NOT `as Entity`: a Kotlin `as` against the
                    // `external class Entity` compiles to `tmp instanceof Entity`,
                    // but `Entity` is not a runtime constructor in Filament.js
                    // (entities are integers) — the right-hand side is `undefined`,
                    // so the cast throws `TypeError: Right-hand side of 'instanceof'
                    // is not an object` and the whole init hangs. Same reason the
                    // `Engine.create()` above goes through `js("Filament")` +
                    // `unsafeCast`.
                    val cameraEntity = js("Filament.EntityManager.get().create()").unsafeCast<Entity>()
                    val camera = engine.createCamera(cameraEntity)

                    // Step 4: Connect view to camera and scene
                    view.setCamera(camera)
                    view.setScene(scene)

                    // Step 5: Set viewport to canvas pixel dimensions
                    val width = canvas.width
                    val height = canvas.height
                    view.setViewport(viewport(0, 0, width, height))

                    // Step 6: Default camera setup -- perspective projection
                    val aspect = if (height > 0) width.toDouble() / height.toDouble() else 1.0
                    val projection = ContentCentering.resolveProjection(
                        explicitFov = null,
                        explicitNear = null,
                        explicitFar = null,
                        autoNear = ContentCentering.DEFAULT_NEAR,
                        autoFar = ContentCentering.DEFAULT_FAR,
                    )
                    camera.setProjectionFov(
                        fovInDegrees = projection.fovDegrees,
                        aspect = aspect,
                        // Metre-scale defaults until a fit derives them from the
                        // content (ContentCentering.clipPlanes, #3747).
                        near = projection.nearPlane,
                        far = projection.farPlane,
                        // Required — embind enforces strict arity 5. See fovVertical().
                        fov = fovVertical()
                    )

                    // Default camera position: slightly above and back, looking at origin
                    camera.lookAt(
                        float3(0.0, 1.5, 5.0),   // eye
                        float3(0.0, 0.0, 0.0),   // center
                        float3(0.0, 1.0, 0.0)    // up
                    )

                    // Default exposure: physically-based, mirroring Android's
                    // SceneFactories default camera (f/12, 1/200s, ISO 200).
                    // Filament's camera is PHOTOMETRIC. The previous
                    // `setExposureDirect(1.1)` blew bright albedos out to a
                    // clipped white blob (the shared /view Duck bug): in
                    // Filament.js `setExposureDirect` over-exposes for any
                    // reasonable value, so the physical `setExposure` is the
                    // correct, tested path. See CameraConfig / Android Camera.kt.
                    camera.setExposure(12.0, 1.0 / 200.0, 200.0)

                    // Background: the view is TRANSLUCENT, so the scene is tone-mapped
                    // in its own buffer and composited over the canvas, which the
                    // renderer clears with the raw clear colour. An OPAQUE view clears
                    // inside the HDR pass instead, and ACES turned #FFFFFF into beige
                    // (#3879). See BackgroundColor.
                    view.setBlendMode(viewBlendModeTranslucent())
                    renderer.setClearOptions(backgroundClearOptions(BackgroundColor.DEFAULT))

                    // Tone mapping: Filmic, as on Android (SceneFactories.createView).
                    // Filament's default is ACES (legacy); with Filmic the same model
                    // grades the same on both platforms.
                    val colorGrading = filmicColorGrading(engine)
                    view.setColorGrading(colorGrading)

                    // --- Quality defaults for PBR rendering ---
                    // Screen-space ambient occlusion (soft contact shadows)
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

                    // Step 7: Apply user configuration (camera, lights, models, environment)
                    val builder = SceneViewBuilder(sceneView)
                    builder.configure()
                    builder.apply()

                    onReady(sceneView)
                } catch (e: Throwable) {
                    // Keep the log for the browser console, but ALSO signal the
                    // failure to [onError] — this callback fires inside the async
                    // `init` continuation, so a bare throw is swallowed here and a
                    // Promise wrapping create() would otherwise never settle.
                    console.error("SceneView: Failed to initialize Filament engine", e)
                    onError?.invoke(e)
                }
            }
            // Filament 1.52.3 only drains init callbacks once. A second script
            // viewer created after the first one resolved can use the live module.
            if (assets.isEmpty() && js("Filament.isReady") == true) initialize()
            else init(assets, initialize)
        }
    }

    /** Resize the viewport to match the canvas dimensions. Call on window resize. */
    fun resize(width: Int = canvas.clientWidth, height: Int = canvas.clientHeight) {
        if (width <= 0 || height <= 0) return
        canvas.width = width
        canvas.height = height
        view.setViewport(viewport(0, 0, width, height))
        applyProjection()
        // A new viewport / projection changes every pixel — repaint (#2332).
        requestRender()
    }

    /**
     * Re-apply the perspective projection for the canvas' current aspect,
     * automatic clip planes, and explicit camera DSL overrides — the
     * single place outside init that sets it, so a fit and a resize can never
     * disagree on the projection (#3747, #3896).
     */
    private fun applyProjection() {
        val width = canvas.width
        val height = canvas.height
        if (width <= 0 || height <= 0) return
        val projection = ContentCentering.resolveProjection(
            explicitFov,
            explicitNear,
            explicitFar,
            autoNear = clipNear,
            autoFar = clipFar,
        )
        camera.setProjectionFov(
            fovInDegrees = projection.fovDegrees,
            aspect = width.toDouble() / height.toDouble(),
            near = projection.nearPlane,
            far = projection.farPlane,
            // Required — embind enforces strict arity 5. See fovVertical().
            fov = fovVertical()
        )
    }

    /** Retain camera DSL projection overrides and apply them before the first content fit. */
    internal fun applyProjection(config: CameraConfig) {
        explicitFov = config.explicitFovDegrees
        explicitNear = config.explicitNearPlane
        explicitFar = config.explicitFarPlane
        applyProjection()
    }

    /**
     * Set the background shown wherever the scene draws nothing, as straight sRGB
     * components `0..1` — the exact colour on screen, never tone-mapped (#3879). An
     * [a] below `1` lets the page behind the canvas show through; `a = 0` is a fully
     * transparent canvas. A skybox, when set, covers it.
     */
    fun setBackgroundColor(r: Double, g: Double, b: Double, a: Double = 1.0) {
        renderer.setClearOptions(backgroundClearOptions(BackgroundColor.clearColor(r, g, b, a)))
        // The clear color is not a camera move, so the on-demand gate cannot
        // infer it — request a repaint explicitly (#2332).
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
     * Load a glTF/GLB — or a **3MF** (`.3mf`) — model from a URL and add it to the scene.
     * On the web, a 3MF model part may occupy up to 128 MiB after decompression,
     * regardless of the downloaded archive size.
     *
     * This performs the full loading pipeline:
     * 1. Fetch the .glb/.gltf/.3mf file as an ArrayBuffer
     * 1b. Convert it to GLB when it is a 3MF (#3482), through the shared KMP
     *    `ThreeMfLoader` — the same conversion Android runs, so no second parser
     * 2. Create a FilamentAsset via the AssetLoader
     * 3. Add all renderable entities to the scene
     * 4. Call loadResources() to fetch external textures/buffers
     * 5. Release source data to free memory
     *
     * Loading the same URL again replaces the previous direct load. Use
     * [addModelNode] for independent instances of the same model.
     *
     * @param url URL to the .glb, .gltf or .3mf file — including a `blob:` URL, which is how a
     *   file the user dropped on the page is loaded
     * @param onLoaded Optional callback when the model is fully loaded (with resources)
     * @param autoAnimate When `true` (default, matching Android `ModelNode`) the
     *   render loop plays the model's animation 0; `false` renders it static (#2432).
     * @param scale Uniform local scale applied to the model's root entity —
     *   *raw* uniform scale like Android `ModelNode(scale = Scale(value))`, not
     *   `scaleToUnits` normalisation. The default `1f` leaves the model at its
     *   authored size (#2432).
     */
    fun loadModel(
        url: String,
        onLoaded: ((FilamentAsset) -> Unit)? = null,
        autoAnimate: Boolean = true,
        scale: Float = 1f,
    ) = loadModelInternal(url, onLoaded, autoAnimate, scale, onAssetCreated = null)

    /** The asset's animation player, `null` when it has no animations. */
    private fun assetAnimatorOrNull(asset: FilamentAsset): Animator? =
        @Suppress("SwallowedException")
        try {
            asset.getInstance().getAnimator()
        } catch (e: Throwable) {
            null
        }

    /**
     * The actual pipeline behind [loadModel]. [onAssetCreated] is the node
     * adoption hook (#2024 slice 2): it fires synchronously right after the
     * asset's entities enter the scene (and the root scale is baked) but
     * BEFORE the first frame can render them — so `addModelNode` re-parents
     * the asset root under its pivot with no one-frame visual jump — and
     * before the async `loadResources` completes ([onLoaded] keeps firing at
     * resources-done, as always).
     */
    internal fun loadModelInternal(
        url: String,
        onLoaded: ((FilamentAsset) -> Unit)? = null,
        autoAnimate: Boolean = true,
        scale: Float = 1f,
        modelNode: ModelNode? = null,
        onAssetCreated: ((FilamentAsset) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        if (destroyed) {
            onError?.invoke(CancellationException("SceneView has been destroyed"))
            return
        }
        val assetKey: Any = modelNode ?: url
        modelLoadCancellations[assetKey]?.invoke(CancellationException("Model load replaced: $url"))
        val loader = assetLoader ?: engine.createAssetLoader().also { assetLoader = it }

        // Derive the base path for resolving relative resource URIs
        val basePath = url.substringBeforeLast('/') + "/"

        // #2332: keep the render gate "active" for the whole async load so the
        // model streams in smoothly, then settles. Decrement exactly once on the
        // first terminal outcome (loaded, superseded, parse failure, or fetch
        // error) so the count can never under- or over-shoot.
        pendingLoads++
        var loadSettled = false
        var createdAsset: FilamentAsset? = null
        fun settleLoad(error: Throwable? = null): Boolean {
            if (loadSettled) return false
            loadSettled = true
            modelLoadCancellations.remove(assetKey)
            pendingLoads--
            requestRender()
            if (error != null) onError?.invoke(error)
            return true
        }
        modelLoadCancellations[assetKey] = { error ->
            createdAsset?.let { asset ->
                if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
            }
            settleLoad(error)
        }

        window.fetch(url).then { response ->
            if (!response.ok) error("Failed to fetch model from $url (HTTP ${response.status})")
            response.arrayBuffer()
        }.then { buffer ->
            // #1597 (Tier-2): if destroy() ran while this initial GLB fetch was
            // in flight, the loader/engine/scene are freed WASM handles — bail
            // out before createAsset/addEntities touch them (use-after-free),
            // but still settle so pendingLoads never leaks. The `superseded`
            // guard below only covers the late loadResources/onDone step, NOT
            // this initial continuation. Mirrors loadEnvironment's KTX guard
            // (#2687) — same `destroyed` flag, checked before the first engine
            // call.
            if (loadSettled || destroyed || modelNode?.isDestroyed == true) {
                console.log(
                    "SceneView: dropped stale model load for $url " +
                        "(SceneView or ModelNode destroyed before fetch resolved)",
                )
                settleLoad(CancellationException("Model load cancelled: $url"))
                return@then null
            }
            // #3482: a `.3mf` — what ChatGPT emits for a printable model, and what every slicer
            // writes — is converted to GLB here, so the rest of this pipeline is unchanged and
            // every caller of `loadModel` accepts the format with no new API. Anything that is
            // not a ZIP costs a 4-byte comparison and is passed through as the same instance.
            val payload = ThreeMfConverter.convert(buffer.unsafeCast<ArrayBuffer>())
            // #3085: Filament.js registers no `image/webp` texture provider, so a glTF using
            // EXT_texture_webp renders untextured. Re-encode its embedded WebP images to PNG
            // BEFORE createAsset — the browser decode is async, hence the extra `then` hop.
            // A model without WebP resolves the very same ArrayBuffer instance, untouched.
            WebPTextureTranscoder.transcode(payload)
        }.then { transcoded ->
            // `null` is the destroyed-before-fetch bail-out above, already settled.
            val modelBytes = transcoded.unsafeCast<ArrayBuffer?>() ?: return@then
            // destroy() can also land DURING the async WebP transcode — same use-after-free
            // hazard as the fetch above, so the guard is repeated on this continuation.
            if (loadSettled || destroyed || modelNode?.isDestroyed == true) {
                console.log(
                    "SceneView: dropped stale model load for $url " +
                        "(SceneView or ModelNode destroyed during WebP transcode)",
                )
                settleLoad(CancellationException("Model load cancelled: $url"))
                return@then
            }
            // Filament.js gltfio `createAsset` expects a typed-array VIEW
            // (Uint8Array), NOT a raw ArrayBuffer — passing the ArrayBuffer
            // throws an embind BindingError. Mirrors the conversion the
            // hand-authored sceneview.js does after `response.arrayBuffer()`.
            val asset = loader.createAsset(Uint8Array(modelBytes))
            if (asset != null) {
                createdAsset = asset
                // Adopt before any subsequent setup can fail. The tracker removes
                // the prior render state immediately and defers native destruction
                // while that asset's resource loader still uses it.
                loadedAssets.replaceWith(assetKey, asset)

                // Add all entities to the scene so they become visible
                val entities = asset.getEntities()
                scene.addEntities(entities)

                // #2432: bake the consumer's uniform `scale` into the root
                // entity transform now that the entities are in the scene. Done
                // before any render/auto-centre frame can run on this model so
                // the asset's local transform is already scaled when the pass
                // re-parents it under the content-root pivot (#2024 P4) and never
                // has to special-case scale. A no-op for the default `scale == 1f`.
                applyRootScale(asset, scale)

                // #2024 slice 2: let a ModelNode pivot adopt the asset root
                // before the first frame can paint the untransformed asset.
                onAssetCreated?.invoke(asset)

                // The scene graph just changed — paint it (#2332).
                requestRender()

                val loadedModel = LoadedModel(
                    asset, assetAnimatorOrNull(asset), nodeOwned = modelNode != null,
                    autoAnimate = autoAnimate, scale = scale,
                )
                registerModel(loadedModel)

                // Load external resources (textures, buffers) referenced by the glTF.
                // This is REQUIRED for models to render with correct materials.
                val job = createModelResourceLoad(
                    engine, asset, basePath,
                    onDone = {
                        resourceLoads.remove(asset)
                        try {
                            // The loader has stopped and any deferred destruction
                            // has run. A removed model must never touch its asset.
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
            createdAsset?.let { asset ->
                if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
            }
            console.error("SceneView: Error fetching model from $url", error)
            settleLoad(error)
        }
    }

    /** Release node-owned model/geometry content; native destruction waits for its loader. */
    internal fun releaseModelAsset(node: Node) {
        modelLoadCancellations[node]?.invoke(CancellationException("Model node destroyed"))
        loadedAssets.release(node)
        requestRender()
    }

    /**
     * Fetches + parses a Gaussian Splatting file (`.ply` INRIA / `.spz` Niantic) through
     * the shared KMP `sceneview-core` parsers — the exact bytes-in contract of Android's
     * `SplatParser` (#2646 P2). [onLoaded] fires with the parsed cloud, or `null` on
     * fetch/parse failure (already `console.error`-ed; [onError] gets the cause).
     *
     * Follows `loadModel`'s async discipline: the render gate stays active for the whole
     * load ([pendingLoads]), settles exactly once, and the `destroyed` guard drops a
     * stale continuation instead of touching freed WASM handles (#1597 Tier-2).
     */
    internal fun loadSplatCloud(
        url: String,
        onError: ((Throwable) -> Unit)? = null,
        onLoaded: (io.github.sceneview.core.splat.SplatCloud?) -> Unit,
    ) {
        pendingLoads++
        var splatSettled = false
        fun settleSplat() {
            if (!splatSettled) { splatSettled = true; pendingLoads--; requestRender() }
        }

        window.fetch(url).then { it.arrayBuffer() }.then { buffer ->
            if (destroyed) {
                console.log(
                    "SceneView: dropped stale splat load for $url " +
                        "(SceneView destroyed before fetch resolved)",
                )
                settleSplat()
                return@then
            }
            // Kotlin/JS ByteArray IS an Int8Array — view the fetched buffer directly,
            // no copy, and hand it to the shared KMP parser.
            val bytes = org.khronos.webgl.Int8Array(buffer.unsafeCast<ArrayBuffer>())
                .unsafeCast<ByteArray>()
            val cloud = try {
                io.github.sceneview.core.splat.SplatParser.parse(bytes)
            } catch (e: Throwable) {
                console.error("SceneView: failed to parse splat file from $url", e)
                onError?.invoke(e)
                settleSplat()
                onLoaded(null)
                return@then
            }
            console.log("SceneView: splat cloud loaded from $url (${cloud.count} splats)")
            onLoaded(cloud)
            settleSplat()
        }.catch { error ->
            console.error("SceneView: Error fetching splat file from $url", error)
            onError?.invoke(Throwable("fetch failed for $url: $error"))
            settleSplat()
            onLoaded(null)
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
        // #2332: each KTX fetch is an in-flight load — keep the gate active until
        // it lands, decrementing exactly once on success or error.
        pendingLoads++
        var iblSettled = false
        fun settleIbl() {
            if (!iblSettled) { iblSettled = true; pendingLoads--; requestRender() }
        }

        // Fetch and create IBL (indirect lighting) from a KTX1 file
        window.fetch(iblUrl).then {
            if (!it.ok) error("Failed to fetch IBL (HTTP ${it.status})")
            it.arrayBuffer()
        }.then { buffer ->
            // #1597 (Tier-2): if destroy() ran while the fetch was in flight,
            // the engine/scene are freed WASM handles — bail out before
            // touching them, but still settle so pendingLoads never leaks.
            // Same pattern as loadModel's `superseded` guard.
            if (destroyed || lightRequest != iblRequest) {
                settleIbl()
                return@then
            }
            // Uint8Array view, not the raw ArrayBuffer — see loadModel (embind
            // BindingError otherwise).
            val options = js("({})")
            val ibl = engine.createIblFromKtx1(Uint8Array(buffer.unsafeCast<ArrayBuffer>()), options)
            // Detach the old light before its tracker frees it.
            scene.setIndirectLight(ibl)
            indirectLight.replaceWith(Environment(ibl, options.ktx))
            console.log("SceneView: IBL loaded from $iblUrl")
            settleIbl()
        }.catch { error ->
            console.error("SceneView: Error loading IBL from $iblUrl", error)
            settleIbl()
            // Only retry a displaced default. Self-hosted scenes never opt into it.
            if (!destroyed && lightRequest == iblRequest && indirectLight.current == null &&
                defaultIblRequested && iblUrl != DEFAULT_IBL_URL
            ) loadDefaultEnvironment()
        }

        // Optionally load a skybox from a separate KTX file
        skyboxUrl?.let { url ->
            val skyRequest = ++skyboxRequest
            pendingLoads++
            var skySettled = false
            fun settleSky() {
                if (!skySettled) { skySettled = true; pendingLoads--; requestRender() }
            }
            window.fetch(url).then {
                if (!it.ok) error("Failed to fetch skybox (HTTP ${it.status})")
                it.arrayBuffer()
            }.then { buffer ->
                // #1597 (Tier-2): same destroy() guard as the IBL above — never
                // touch a freed engine/scene, but always settle the counter.
                if (destroyed || skyRequest != skyboxRequest) {
                    settleSky()
                    return@then
                }
                // createSkyFromKtx1 consumes the descriptor and accepts an existing
                // bundle, but unlike the IBL helper it never hands a new bundle back.
                val descriptor = js("Filament").Buffer(Uint8Array(buffer.unsafeCast<ArrayBuffer>()))
                val options = js("({ktx: new Filament.Ktx1Bundle(descriptor)})")
                val sky = engine.createSkyFromKtx1(descriptor, options)
                scene.setSkybox(sky)
                skybox.replaceWith(Environment(sky, options.ktx))
                console.log("SceneView: Skybox loaded from $url")
                settleSky()
            }.catch { error ->
                console.error("SceneView: Error loading skybox from $url", error)
                settleSky()
            }
        }
    }

    /**
     * Adds a [node] to the retained node tree (#2024).
     *
     * @param node The node to add.
     * @param parent Optional parent — when non-null, [node] is attached as a
     *   child (Filament composes `world = parentWorld * local` for it); when
     *   null it becomes a root node. Mirrors Android's `SceneScope` attach.
     */
    fun addNode(node: Node, parent: Node? = null) {
        sceneGraph.addNode(node, parent)
        // Wire the repaint hook on the whole subtree so per-frame animation
        // (Node.smoothTransform, SplatNode re-sorts) keeps the on-demand
        // render gate alive (#2024 P5b).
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
     * Picks the retained nodes under a screen point (#2024 P5c) — the web
     * mirror of Android's screen-point node picking.
     *
     * The point is unprojected through the live camera (its projection and
     * model matrices — the engine reads proven by the `kotlin-bundle.spec.ts`
     * P5c probe) into a world ray, each node's **local** [Node.collisionShape]
     * (real per-node bounds: asset AABB for models/geometry, cloud bounds for
     * splats) is transformed by its current `worldTransform`, and the ray is
     * tested against all of them.
     *
     * @param x Horizontal coordinate in **canvas pixels** (0 = left). For a
     *   pointer event on the canvas use `event.offsetX * (canvas.width /
     *   canvas.clientWidth)` when the backing store is scaled
     *   (devicePixelRatio canvases).
     * @param y Vertical coordinate in canvas pixels (0 = top).
     * @return Hits sorted nearest-first; empty when nothing is under the
     *   point. Invisible ([Node.isVisible]), non-hittable ([Node.isHittable])
     *   and shape-less nodes are skipped.
     */
    fun hitTest(x: Float, y: Float): List<HitResult> {
        // The engine reads (proven by the kotlin-bundle.spec.ts P5c probe,
        // #2611 probe-first) — column-major mat4s converted to core math.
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
     * Picks the retained nodes intersected by a world-space [ray] — the
     * lower-level twin of the screen-point [hitTest] overload (use it with an
     * externally sourced ray, e.g. an XR controller pose).
     */
    fun hitTest(ray: Ray): List<HitResult> {
        refreshCollisionShapes()
        return sceneGraph.hitTest(ray)
    }

    /**
     * Re-derives every in-graph node's **world-space** collision shape from
     * its local [Node.collisionShape] and current `worldTransform`. Runs per
     * hit test (event-frequency, not per-frame) — the Sceneform
     * shape-transform pattern, so bounds always follow the node with no
     * manual upkeep.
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
                    // Honors the documented opt-out: a nulled collisionShape
                    // must also drop the previously derived world shape, or
                    // the node would keep getting hit at its stale bounds.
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
     * Creates a fresh Filament entity through the runtime `Filament` global.
     *
     * `unsafeCast`, NOT the `external EntityManager.get()` companion: the
     * `external class EntityManager` captures `$module$filament.EntityManager`
     * at MODULE-LOAD — before `Filament.init()` attaches the embind classes —
     * so `EntityManager.get()` is `undefined` during `create()`
     * (→ "Cannot read properties of undefined (reading 'get')"). The `js(...)`
     * global resolves lazily, the same fix `create()`'s camera-entity and
     * [buildLightEntity]'s light-entity use. The retained node factories
     * ([io.github.sceneview.web.addLightNode] / `addCameraNode`) go through
     * this so a node built during init never trips the module-load hole
     * (#2024 slice 2b).
     */
    internal fun newEntity(): Entity =
        js("Filament.EntityManager.get().create()").unsafeCast<Entity>()

    /**
     * Builds a Filament light from [config], adds its entity to the scene, and
     * tracks it in [lightEntities] for leak-free teardown (#1700) — the shared
     * body of [addLight] and the retained `addLightNode` factory (#2024 slice
     * 2b). Returns the built light entity so `addLightNode` can re-parent it
     * under a [io.github.sceneview.web.nodes.LightNode] pivot and mutate it
     * through the `LightManager` instance bindings afterwards.
     */
    internal fun buildLightEntity(config: LightConfig): Entity {
        // `unsafeCast`, NOT `as Entity` — see the create() camera-entity note:
        // `as` against the external `Entity` class emits `instanceof Entity`,
        // and `Filament.Entity` is `undefined` at runtime, which throws. This
        // path runs inside create() via the default 3-point lighting, so the
        // same crash fires here too.
        val entity = js("Filament.EntityManager.get().create()").unsafeCast<Entity>()

        // Map our LightType to Filament's `LightManager$Type` embind ENUM
        // values — NOT raw ints. `LightManager.Builder(type)` is an embind
        // method whose `type` arg is the enum object; passing a bare integer
        // throws a BindingError. (`\$` escapes Kotlin string interpolation.)
        val lightType: dynamic = when (config.type) {
            LightType.DIRECTIONAL -> js("Filament.LightManager\$Type.DIRECTIONAL")
            LightType.POINT -> js("Filament.LightManager\$Type.POINT")
            LightType.SPOT -> js("Filament.LightManager\$Type.SPOT")
        }

        // Resolve LightManager off the runtime `Filament` global. The
        // `external class LightManager` binding captures
        // `$module$filament.LightManager` at MODULE-LOAD — before
        // `Filament.init()` attaches the embind classes — so it is `undefined`
        // (→ "Cannot read properties of undefined (reading 'Builder')"). Same
        // lazy `js("Filament")` resolution `Engine.create()` above uses.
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
        // A new light re-lights every pixel — repaint (#2332).
        requestRender()
        return entity
    }

    /**
     * Add a procedural geometry primitive to the scene.
     *
     * Generates an in-memory GLB from the KMP core geometry generators
     * and loads it through the gltfio pipeline, giving geometry nodes
     * the same PBR material system as loaded glTF models.
     *
     * @param config Geometry configuration (type, size, color, position, scale)
     * @param nodeOwned `true` when the primitive is created through a node
     *   factory (`addGeometryNode`/typed factories, #2024) — its [LoadedModel]
     *   is then marked node-owned and excluded from the flat-content
     *   auto-centre pass, since it is framed via its own pivot (P4). Flat
     *   `addGeometry` callers leave it `false` (the default).
     * @return The created gltfio asset (its buffers still uploading async), or
     *   `null` if the geometry build failed. Callers that don't need the
     *   handle can keep ignoring it — the return is additive (#2024 slice 2).
     */
    fun addGeometry(config: GeometryConfig, nodeOwned: Boolean = false): FilamentAsset? =
        addGeometryInternal(config, nodeOwned)

    internal fun addGeometryInternal(
        config: GeometryConfig,
        nodeOwned: Boolean,
        assetKey: Any = "geometry#${assetKeySeq++}",
    ): FilamentAsset? {
        val glbBuffer = GeometryGLBBuilder.buildGLB(config)
        val loader = assetLoader ?: engine.createAssetLoader().also { assetLoader = it }

        // #2332: a geometry build + GPU upload is an in-flight load — keep the
        // gate active until its buffers land, decrementing exactly once.
        pendingLoads++
        var geomSettled = false
        fun settleGeometry() {
            if (!geomSettled) { geomSettled = true; pendingLoads--; requestRender() }
        }

        var createdAsset: FilamentAsset? = null
        try {
            // Uint8Array view, not the raw ArrayBuffer `buildGLB` returns —
            // gltfio's createAsset throws an embind BindingError on a bare
            // ArrayBuffer (see loadModel).
            val asset = loader.createAsset(Uint8Array(glbBuffer))
            if (asset != null) {
                createdAsset = asset
                loadedAssets.replaceWith(assetKey, asset)
                val entities = asset.getEntities()
                scene.addEntities(entities)

                val loadedModel = LoadedModel(asset, assetAnimatorOrNull(asset), nodeOwned)
                registerModel(loadedModel)
                // Finalize the asset — loadResources uploads vertex/index buffers to GPU.
                // Even for self-contained GLBs (no external resources), this step is required.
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
                // The scene graph just changed — paint it (#2332).
                requestRender()
                console.log("SceneView: Geometry '${config.geometryType.name.lowercase()}' added")
                // A synchronous resource-loader failure already released the asset.
                return asset.takeIf { loadedAssets.current(assetKey) == it }
            } else {
                console.error("SceneView: Failed to create geometry asset for ${config.geometryType}")
                settleGeometry()
                return null
            }
        } catch (e: Throwable) {
            createdAsset?.let { asset ->
                if (loadedAssets.current(assetKey) == asset) loadedAssets.release(assetKey)
            }
            console.error("SceneView: Error creating geometry ${config.geometryType}", e)
            settleGeometry()
            return null
        }
    }

    /**
     * Fit the camera to frame all loaded models.
     *
     * @param margin Multiplier on the fit distance, iOS `framingMargin`
     *   convention: `1.0` (default) keeps the historical `2.5 × radius` fit,
     *   `< 1` frames tighter, `> 1` leaves more air. Clamped to `0.2…10`
     *   (#2946). **Not** Android's additive `padding` fraction —
     *   `margin == 1 + padding`. The margin is kept for the automatic
     *   re-framing that follows a load, so calling this from the `loadModel`
     *   promise sticks (#3880).
     *
     * Models are framed where they are drawn (world space, after auto-centring),
     * and the clip planes follow their size, so a 2 cm part and a 40 m building
     * both land centred and unclipped (#3880, #3747).
     */
    fun fitToModels(margin: Double = 1.0) {
        framingMargin = margin
        if (models.isEmpty()) return
        fitToBounds(ContentCentering.union(worldContentBoxes()), margin)
        // The camera dolly/target moved — repaint (#2332). The orbit controller
        // also detects the move on its next tick, but request explicitly so a
        // fit on an otherwise-idle scene paints immediately.
        requestRender()
    }

    /** Asset-space bounds of the flat models ready for automatic centering. */
    private fun contentBoxes(): List<ContentCentering.Aabb> = flatModels.mapNotNull { model ->
        // #2432: `getBoundingBox()` is asset-space (unscaled). Scale the box
        // by the model's uniform `scale` so the centring offset and
        // auto-dolly use the box the geometry actually renders at — the root
        // transform was scaled by the same factor in `applyRootScale`.
        assetBox(model)?.let { ContentCentering.scale(it, model.scale.toDouble()) }
    }

    /**
     * Every fully loaded model's box **where it is drawn**: the asset-space box
     * transformed by the asset root's world transform, which carries the #2432
     * root scale, the content-root centring pivot and any node transform.
     * [fitToModels] frames these; [contentBoxes] stays pre-centring because the
     * auto-centre pass computes an absolute pivot offset from it (#3880).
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

    /**
     * [model]'s asset-space `getBoundingBox()`, or `null` while it is not readable.
     *
     * `getBoundingBox()` reports a degenerate/wrong box until `loadResources()`
     * has populated the renderables, so a model whose [LoadedModel.loaded] flag
     * is still `false` is excluded entirely (#1597). The `try/catch` stays as a
     * second guard.
     */
    private fun assetBox(model: LoadedModel): ContentCentering.Aabb? {
        // #1597: skip models whose resources are still in flight — their box is
        // not yet readable, so including them would frame on a wrong diagonal.
        if (!model.loaded) return null
        return try {
            val aabb = model.asset.getBoundingBox()
            val mn: dynamic = aabb.min
            val mx: dynamic = aabb.max
            ContentCentering.Aabb(
                doubleArrayOf(
                    (mn[0] as Number).toDouble(),
                    (mn[1] as Number).toDouble(),
                    (mn[2] as Number).toDouble(),
                ),
                doubleArrayOf(
                    (mx[0] as Number).toDouble(),
                    (mx[1] as Number).toDouble(),
                    (mx[2] as Number).toDouble(),
                ),
            )
        } catch (e: Throwable) {
            // The asset's bounds are not readable yet (resources still loading) — skip
            // this model for now. Surface it once so a genuine failure is not invisible;
            // the pass re-runs on later frames until the framing has settled.
            console.warn("SceneView: skipping a model in auto-center (bounds not ready)", e)
            null
        }
    }

    /**
     * Dolly the orbit controller so [bounds] (the union AABB of all content)
     * fits the frustum. A no-op when [bounds] is `null` (nothing loaded) or
     * camera controls are disabled. Extracted so [fitToModels] and the
     * auto-centre path ([refreshContentCentering]) share one implementation
     * and one union-AABB read.
     *
     * The clip planes follow the content: a 2 cm model framed at a few
     * centimetres sat wholly in front of the fixed 0.1 m near plane and drew
     * nothing (#3880, #3747) — see [ContentCentering.clipPlanes].
     */
    private fun fitToBounds(bounds: ContentCentering.Aabb?, margin: Double) {
        if (bounds == null) return
        val controller = cameraController ?: return
        val center = ContentCentering.center(bounds)
        val radius = ContentCentering.diagonal(bounds) / 2.0
        if (!(radius > 0.0) || !radius.isFinite()) return

        // `margin` is the iOS `framingMargin` multiplier (1.0 = the historical
        // 2.5 × radius fit) — see ContentCentering.fitDistance (#2946).
        val projection = ContentCentering.resolveProjection(
            explicitFov,
            explicitNear,
            explicitFar,
            autoNear = clipNear,
            autoFar = clipFar,
        )
        val distance = ContentCentering.fitDistance(radius, margin, projection.fovDegrees)
        // The zoom limits must admit the fit distance, or the controller clamps
        // it away and a requested margin silently has no effect (#3880).
        controller.minDistance = minOf(radius * 0.5, distance)
        controller.maxDistance = maxOf(radius * 10.0, distance)
        controller.target(center[0], center[1], center[2])
        controller.distance = distance

        val planes = ContentCentering.clipPlanes(radius, controller.maxDistance)
        clipNear = planes[0]
        clipFar = planes[1]
        applyProjection()
        requestRender()
    }

    /**
     * Translate the single content-root pivot so the union bounding box of all
     * flat content lands centred on the world origin (the orbit-camera target),
     * then dolly the orbit camera so that union fits the frustum.
     *
     * Runs every render frame until the content's union diagonal has settled
     * across consecutive frames — see [AutoCenterGate]. A no-op once the gate
     * has latched, and a no-op entirely when [autoCenterContent] is `false`.
     *
     * ## #1540: deferred async models re-frame
     *
     * The previous design latched on the **first** non-degenerate frame, so an
     * async model that finished *after* a sibling had already centred never
     * re-centred — the multi-model "bunched-in-the-corner" bug #1391 fixed on
     * iOS. This port mirrors that fix: every frame the union diagonal is
     * measured and the pass re-frames whenever it grew (a streamed model just
     * landed), latching only once the diagonal is stable. So a 2nd model
     * loaded async always pulls the framing back to the combined extent.
     *
     * ## #1540: auto-dolly, not just auto-centre
     *
     * The pass now also calls [fitToBounds] with the same union AABB so the
     * web viewer auto-DOLLIES the orbit camera to fit content size — small and
     * large models were previously mis-framed because only auto-centring ran.
     *
     * Library-level port of the iOS `refreshContentCentering` (#1026 / #1391):
     * on iOS an intermediate `contentRoot` Entity is translated. Slice 3 / P4
     * brings the web port to the same design — a single real [contentRoot]
     * [Node] pivot is translated, and every flat asset's root entity is
     * re-parented under it (once), so centring the whole union collapses to one
     * node translation instead of the pre-slice-3 per-asset offset bookkeeping.
     * The visual result is identical (the pivot is a pure translation, so each
     * asset's world transform is `contentRoot(offset) * assetLocal`, i.e. the
     * same `base + offset` the old path wrote per asset). Closes #1052, #1540.
     *
     * ## Node-owned content is excluded
     *
     * Content created through the node factories (`addModelNode` /
     * `addGeometryNode` / typed primitives) already owns its asset root under
     * its own scene-graph pivot; its framing is the caller's responsibility
     * through the node transform, so those models are
     * skipped here. Only flat `loadModel` / `addGeometry` world-space content is
     * centred — the exact set the pre-slice-3 pass touched.
     */
    private fun refreshContentCentering(): Boolean {
        if (!autoCenterGate.shouldRun(autoCenterContent, flatModels.isNotEmpty())) return false

        // Single union-AABB read, shared with the dolly fit below (#1540 de-dup).
        val union = ContentCentering.union(contentBoxes())
        val offset = ContentCentering.centeringOffset(union) ?: return false

        // Skip frames where the union diagonal has not moved since the last
        // framed pass — the scene is already settled and the gate will latch.
        // A freshly streamed model grows the diagonal and forces a re-frame.
        val diagonal = ContentCentering.diagonal(union)
        if (!autoCenterGate.shouldFrame(diagonal)) {
            autoCenterGate.recordFraming(diagonal)
            return true
        }

        // Re-parent every flat asset root under the single content-root pivot
        // (once per model), then translate that one node by the centring offset.
        // Re-parenting keeps each asset's own local transform (including the
        // #2432 root-scale bake), so the world transform stays
        // `contentRoot(offset) * assetLocal` — byte-identical to the old
        // per-asset `base + offset`, but with one node translation instead of N
        // writes. The `TransformManager.setParent` call is the same one the node
        // graph uses everywhere else (proven in the kotlin-bundle probe).
        // The shared content-root pivot, created lazily and registered as a
        // scene-graph root so `destroy`'s node teardown frees its entity. See
        // the `contentRoot` field.
        val root = contentRoot ?: Node(engine, newEntity()).also {
            it.name = "content-root"
            contentRoot = it
            addNode(it)
        }
        adoptFlatRoots(root)
        // The offset is the translation that centres the union on the origin;
        // set it directly as the pivot's position (the pivot starts at origin,
        // so this is absolute, and re-runs on a grown union simply overwrite it —
        // no accumulation, replacing the old per-asset base bookkeeping).
        root.position = io.github.sceneview.math.Position(
            offset[0].toFloat(),
            offset[1].toFloat(),
            offset[2].toFloat(),
        )

        // Auto-dolly: fit the orbit camera to the content size (#1540). Fit the
        // union AS MOVED by the pivot above — `union` was measured before the
        // translation, so passing it raw aims the camera at where the content
        // *used to be*. Harmless for a model authored around the origin (offset
        // ≈ 0), which is why it went unnoticed; a **3MF** is authored in the
        // positive octant by definition, so its centroid is a third of a frame
        // off and the part rendered visibly off-centre (#3482).
        // The margin is the one the caller last asked `fitToModels` for, so this
        // automatic re-framing does not undo it (#3880).
        fitToBounds(ContentCentering.translated(union, offset), framingMargin)

        // Record this framing — latches the gate once the diagonal stabilises.
        autoCenterGate.recordFraming(diagonal)
        console.log(
            "SceneView: auto-centered content (offset ${offset[0]}, ${offset[1]}, " +
                "${offset[2]}, diagonal $diagonal)",
        )
        return true
    }

    /**
     * Read the column-major 4x4 [mat] (a Filament.js flat 16-element JS
     * `number[]`) into a fresh primitive [DoubleArray] of 16 un-boxed `double`s.
     * Used by [applyRootScale] to read the asset root's current transform before
     * multiplying in the #2432 uniform scale. Allocates one [DoubleArray] per
     * call — fine, it runs once per load, not per frame.
     */
    private fun readMat4(mat: dynamic): DoubleArray {
        val out = DoubleArray(16)
        for (i in 0 until 16) {
            out[i] = (mat[i] as Number).toDouble()
        }
        return out
    }

    /**
     * Bake a uniform [scale] into the root entity of [asset] (#2432).
     *
     * Multiplies the linear (rotation/scale) 3×3 block of the root's current
     * column-major transform by [scale] while leaving the translation column
     * (indices 12, 13, 14) and the homogeneous row untouched — so the model
     * grows/shrinks about its own root origin, exactly like Android
     * `ModelNode(scale = Scale(value))`. Composing onto the *current* transform
     * (rather than overwriting) preserves any glTF-authored root transform.
     *
     * A no-op for the default `scale == 1f`. Runs on the main/render thread
     * (called from [loadModel]'s resolved `then`), never from a worker, so the
     * Filament JNI/WASM call is safe. Failures are logged, not thrown, so a
     * malformed asset cannot break the load pipeline.
     */
    private fun applyRootScale(asset: FilamentAsset, scale: Float) {
        if (scale == 1f) return
        try {
            val tm = transformManager
            val root = asset.getRoot()
            if (!tm.hasComponent(root)) tm.create(root)
            val instance = tm.getInstance(root)
            val current = readMat4(tm.getTransform(instance))
            val s = scale.toDouble()
            // Filament.js `setTransform` expects a plain JS `number[]`, not a
            // Kotlin `DoubleArray` (which lowers to a Float64Array) — build a
            // plain JS array and write into it. This runs once per load, so the
            // one allocation is immaterial (no need for a reused scratch here).
            val out: dynamic = js("new Array(16)")
            for (i in 0 until 16) out[i] = current[i]
            // Scale the 3×3 linear block (columns 0,1,2 → indices 0,1,2,4,5,6,8,9,10),
            // preserving translation (12,13,14) and the homogeneous row (3,7,11,15).
            for (col in 0 until 3) {
                val o = col * 4
                out[o] = current[o] * s
                out[o + 1] = current[o + 1] * s
                out[o + 2] = current[o + 2] * s
            }
            tm.setTransform(instance, out)
        } catch (e: Throwable) {
            console.error("SceneView: failed to apply root scale $scale", e)
        }
    }

    /** Clean up all Filament resources. */
    fun destroy() {
        if (destroyed) return
        // #1597 (Tier-2): flag FIRST so any async callback still in flight
        // (loadEnvironment's KTX fetches) bails out instead of calling into
        // the freed engine/scene below.
        destroyed = true
        modelLoadCancellations.values.toList().forEach {
            it(CancellationException("SceneView destroyed"))
        }
        stopRendering()
        activity.dispose()
        canvas.removeEventListener(CONTEXT_LOST_EVENT, contextLostListener)
        canvas.removeEventListener(CONTEXT_RESTORED_EVENT, contextRestoredListener)
        removeContextLostNotice()
        cameraController?.dispose()

        // Tear down the retained node tree (#2024). Snapshot every tracked
        // node FIRST, then drop the graph's tracking (which detaches each
        // child from its parent — Filament setParent(null) on live entities),
        // then destroy each node exactly once (isDestroyed-guarded) so every
        // transform component + entity is freed — the same
        // component-then-entity rule as the light teardown below.
        val graphNodes = sceneGraph.findAllNodes { true }
        sceneGraph.rootNodes.toList().forEach { sceneGraph.removeNode(it) }
        graphNodes.forEach { (it as? Node)?.destroy() }

        // Stop every loader/timer before freeing the asset loader or engine.
        // This includes jobs for nodes already removed from loadedAssets.
        models.forEach { it.superseded = true }
        resourceLoads.values.toList().forEach { it.cancel() }

        // Destroy every loaded gltfio asset (#1597). The tracker is the single
        // owner of all live FilamentAssets — URL models and geometry alike —
        // so this releases each exactly once, including any not yet covered by
        // the per-replace destroy. The `models` list is then purely render
        // state and just needs clearing.
        loadedAssets.release()
        assetLoader?.delete()
        models.clear()

        // Filament.js destroyEntity releases all attached components, including the light.
        lightEntities.toList().forEach(::releaseLight)

        // Destroy the environment GPU resources — IBL + skybox (issue #1496).
        // Detach from the scene first so the engine never holds a dangling
        // reference, then destroy the handles.
        if (indirectLight.current != null) scene.setIndirectLight(null)
        indirectLight.release()
        if (skybox.current != null) scene.setSkybox(null)
        skybox.release()

        // Destroy core Filament objects
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyColorGrading(colorGrading)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        // Destroys the camera component. NOTE: the integer entity slot is NOT reclaimed here,
        // and cannot be with the pinned filament.js 1.52.3 — its bound EntityManager.destroy()
        // is a no-op on the id pool (probed: 2000 create→destroy→create yields zero id reuse,
        // ids climb unbounded) and isAlive() is not bound at all. This is the web side of
        // #2859: Android's EntityManager.destroy() (filament 1.72.1 JNI) reclaims the id, the
        // JS binding does not. Web id-recycle parity needs a filament.js pin bump, which drags
        // the .filamat ABI invariant — tracked separately, not a rider here. destroyEntity()
        // frees engine-side component bookkeeping only.
        engine.destroyEntity(cameraEntity)
        engine.destroySwapChain(swapChain)
        val filament: dynamic = js("Filament")
        filament.Engine.destroy(engine)
    }

    /**
     * The render loop -- called every frame via requestAnimationFrame.
     *
     * Each active frame:
     * 1. Auto-resizes viewport if CSS size changed
     * 2. Updates orbit camera controller (rotation, damping)
     * 3. Advances glTF animations
     * 4. Calls engine.execute() to process pending async operations
     *
     * …then submits a GPU frame (beginFrame/renderView/endFrame) **only when the
     * scene is dirty** — the camera moved, an animation is playing, an async
     * load is in flight, the auto-center pass is still running, a resize was
     * just applied, or a mutation called [requestRender] (#2332). A stream
     * keeps the scene active. A snapshot draws once even if the loop is parked.
     */
    private fun renderLoop(timestamp: Double) {
        if (!isRunning || !activity.active) return
        renderFrame(timestamp)
        if (isRunning) animationFrameId = window.requestAnimationFrame(renderLoopRef)
    }

    private fun renderFrame(timestamp: Double, force: Boolean = false) {
        // Auto-resize viewport if canvas CSS size changed. resize() marks the
        // scene dirty, so a resize while otherwise idle still repaints.
        if (autoResize) {
            val w = canvas.clientWidth
            val h = canvas.clientHeight
            val needsResize = w > 0 && h > 0 && (w != canvas.width || h != canvas.height)
            if (needsResize) {
                resize(w, h)
            }
        }

        // A final framing pass still paints on the tick that latches the gate.
        val autoCenterActive = refreshContentCentering()

        // Track animation time. Resolved BEFORE the camera update, which needs
        // the same step: driving the orbit camera off the frame count instead
        // made auto-rotation and inertia run at the display's refresh rate —
        // twice too fast on a 120 Hz panel (#3711).
        val deltaSeconds = if (lastTimestamp > 0) (timestamp - lastTimestamp) / 1000.0 else 0.0
        lastTimestamp = timestamp

        // Update orbit camera — reports whether the eye/target actually moved
        // this frame (auto-rotate, damping tail, or a fresh drag/zoom/pan).
        val cameraMoved = cameraController?.update(deltaSeconds) ?: false

        // Fan the frame tick out through the retained node tree (#2024) so
        // Node.onFrame overrides can animate. The empty-graph guard keeps the
        // idle rAF tick as lean as #2332 left it — a scene with no nodes pays
        // one list-isEmpty check. Transform writes invalidate through the node hook.
        if (sceneGraph.rootNodes.isNotEmpty()) {
            sceneGraph.dispatchFrame(deltaSeconds.toFloat())
        }

        // Update glTF animations for all loaded models. Indexed loop (not
        // forEach) so the per-frame closure + iterator allocation is gone — this
        // runs every tick, including idle ones (#2332). `animating` keeps the
        // gate live for as long as any animation is actually playing.
        var animating = false
        for (i in models.indices) {
            val model = models[i]
            // #2432: honour `model { autoAnimate(false) }` — a static model
            // neither advances animation 0 nor keeps the render gate live.
            if (!model.autoAnimate) continue
            val animator = model.animator ?: continue
            val count = animator.getAnimationCount()
            if (count > 0) {
                animating = true
                model.animationTime += deltaSeconds
                val duration = animator.getAnimationDuration(0)
                if (duration > 0) {
                    // Loop the animation
                    model.animationTime = model.animationTime % duration
                }
                // Apply animation 0 at the accumulated (looped) time so
                // skeletal/keyframe animations actually advance. The time
                // argument is mandatory — without it the animator re-applies
                // every frame at t=0 and the model renders frozen (#1697).
                animator.applyAnimation(0, model.animationTime)
                animator.updateBoneMatrices()
            }
        }

        // Process any pending async Filament operations (texture uploads, etc.).
        // Always runs so streamed uploads progress even on gated frames.
        engine.execute()

        // Render frame — only when something changed (#2332). `pendingLoads > 0`
        // keeps streaming content painting; the gate's settle tail flushes the
        // final uploads after activity stops.
        val active = activity.streamRequested || cameraMoved || animating || pendingLoads > 0 || autoCenterActive
        if (force || renderGate.shouldRender(active)) {
            // Only a synchronous readback cannot wait for the next frame.
            if (renderer.beginFrame(swapChain) || force) {
                renderer.renderView(view)
                renderer.endFrame()
                // Consume one owed settle frame only on an actual submit — a
                // frame Filament skipped for pacing must not burn the budget.
                renderGate.didRender()
            }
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
     * Auto-centre loaded content on the world origin once it has finished
     * loading. Enabled by default — pass `false` for narrative scenes that
     * rely on intentional off-centre placement.
     *
     * Library-level port of iOS `autoCenterContent` (#1026). Closes #1052.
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
            // #2024 slice 2b: an explicit light{} becomes a retained LightNode
            // (identity pivot over the same built light entity, so the lit
            // result is byte-identical to the flat path) and is addressable via
            // sceneView.sceneGraph afterwards. The default 3-point fill below
            // stays flat — it is an implementation default, not user content.
            sceneView.addLightNode(lightConfig!!)
        } else {
            // 3-point lighting, in lux — mirrors Android's SceneFactories
            // (main 10_000, fill 3_000 ≈ 30 %). Read under the physically-based
            // default camera exposure; the previous 50k/25k/30k over-exposed.
            // Key light — same steep studio direction as Android's DEFAULT_MAIN_LIGHT_DIRECTION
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
            // Fetch the neutral IBL from sceneview.dev (DEFAULT_IBL_URL — NOT bundled in
            // the package), the same environment as the Android default. Call
            // environment(iblUrl) to self-host it, or noEnvironment() to skip the request.
            sceneView.loadDefaultEnvironment()
        }

        // #2024 slice 2: the DSL delegates to the retained node tree — each
        // model{}/geometry{} becomes a real Node (identity pivot over the
        // asset root, so the visual result is byte-identical to the flat
        // path) and is addressable via sceneView.sceneGraph afterwards.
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
            val cam = cameraConfig
            sceneView.enableCameraControls(
                distance = cam?.eyeZ ?: 5.0,
                targetX = cam?.targetX ?: 0.0,
                targetY = cam?.targetY ?: 0.0,
                targetZ = cam?.targetZ ?: 0.0,
                autoRotate = autoRotateEnabled
            )
        }
    }
}
