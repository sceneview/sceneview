package io.github.sceneview.web

import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.Scene
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import kotlin.js.Promise

/** Recording native boundary: tests execute the real viewer, graph and resource jobs. */
internal class WebLifecycleFixture {
    private val filament: dynamic = js("Filament")
    private val saved: dynamic = js("Object").getOwnPropertyDescriptors(filament)
    private val originalFetch: dynamic = window.asDynamic().fetch
    private val originalWorker: dynamic = window.asDynamic().Worker
    val native: dynamic = js("""
        (function() {
            var nextId = 0;
            var f = { visible: new Set(), freed: [], assets: [], jobs: [], progress: 0,
                parseFails: false, resourceFails: false };
            f.entity = function() { return { id: ++nextId }; };
            var transforms = new Set();
            var tm = {
                hasComponent: function(e) { return transforms.has(e); },
                create: function(e) { transforms.add(e); },
                getInstance: function(e) { return e; },
                setTransform: function(e, matrix) { e.translationX = matrix[12]; },
                setParent: function(e, parent) { e.parent = parent; },
                destroy: function(e) { transforms.delete(e); }
            };
            var rm = { hasComponent: function() { return true; },
                destroy: function() { f.freed.push('renderable'); } };
            var loader = {
                createAsset: function() {
                    if (f.parseFails) return null;
                    var alive = true, root = f.entity(), mesh = f.entity();
                    var asset = {
                        getRoot: function() { if (!alive) throw Error('dead root'); return root; },
                        getEntities: function() { if (!alive) throw Error('dead entities'); return [mesh]; },
                        getResourceUris: function() { return []; },
                        getInstance: function() { throw Error('no animation'); },
                        bounds: {min: [-1,-1,-1], max: [1,1,1]}, boundsReads: 0,
                        getBoundingBox: function() { this.boundsReads++; return this.bounds; },
                        releaseSourceData: function() { if (!alive) throw Error('dead source'); },
                        free: function() { if (!alive) throw Error('double free'); alive = false; }
                    };
                    f.assets.push(asset);
                    return asset;
                },
                destroyAsset: function(a) { a.free(); f.freed.push('asset'); }, delete: function() {}
            };
            f.submittedFrames = 0;
            f.textureUploads = 0;
            f.renderer = {
                beginFrame: function() { return true; }, renderView: function() {},
                endFrame: function() { f.submittedFrames++; }
            };
            f.engine = {
                execute: function() {},
                getTransformManager: function() { return tm; },
                getRenderableManager: function() { return rm; },
                getLightManager: function() { return rm; },
                createAssetLoader: function() { return loader; },
                createMaterial: function() { return {createInstance: function() {
                    return {setTextureParameter: function() {}, setFloatParameter: function() {}};
                }}; }
            };
            ['Entity','Material','MaterialInstance','Texture','VertexBuffer','IndexBuffer',
             'Renderer','View','Scene','ColorGrading','CameraComponent','SwapChain'].forEach(function(kind) {
                f.engine['destroy' + kind] = function() { f.freed.push(kind); };
            });
            f.scene = {
                addEntities: function(es) { es.forEach(function(e) { f.visible.add(e); }); },
                removeEntities: function(es) { es.forEach(function(e) { f.visible.delete(e); }); }
            };
            function builder(kind) {
                var b = {};
                ['width','height','levels','sampler','format','bufferCount','vertexCount','attribute',
                 'indexCount','bufferType','boundingBox','geometry','material','instances','culling',
                 'castShadows','receiveShadows'].forEach(function(name) {
                    b[name] = function() { return b; };
                });
                b.build = function() {
                    return { setImage: function() { f.textureUploads++; },
                        setBufferAt: function() {}, setBuffer: function() {} };
                };
                return b;
            }
            function ResourceLoader() { f.jobs.push(this); this.deleted = false; }
            ResourceLoader.prototype.addStbProvider = function() {};
            ResourceLoader.prototype.addKtx2Provider = function() {};
            ResourceLoader.prototype.asyncBeginLoad = function() { return true; };
            ResourceLoader.prototype.asyncUpdateLoad = function() {
                if (f.resourceFails) throw Error('invalid resource');
            };
            ResourceLoader.prototype.asyncGetLoadProgress = function() { return f.progress; };
            ResourceLoader.prototype.delete = function() { this.deleted = true; };
            function Provider() { this.delete = function() {}; }
            f.bindings = {
                EntityManager: {get: function() { return {create: f.entity}; }},
                Engine: {destroy: function() {}}, assets: {},
                Texture: {Builder: builder}, VertexBuffer: {Builder: builder},
                IndexBuffer: {Builder: builder}, RenderableManager: {Builder: builder},
                TextureSampler: function() {}, PixelBuffer: function() {},
                MinFilter: {}, MagFilter: {}, WrapMode: {}, PixelDataFormat: {}, PixelDataType: {},
                VertexAttribute: {}
            };
            ['Texture${'$'}Sampler','Texture${'$'}InternalFormat','VertexBuffer${'$'}AttributeType',
             'IndexBuffer${'$'}IndexType','RenderableManager${'$'}PrimitiveType'].forEach(function(name) {
                f.bindings[name] = {};
            });
            f.bindings['driver${'$'}PixelBufferDescriptor'] = function(length) {
                this.getBytes = function() { return new Uint8Array(length); };
            };
            f.bindings['gltfio${'$'}ResourceLoader'] = ResourceLoader;
            f.bindings['gltfio${'$'}StbProvider'] = Provider;
            f.bindings['gltfio${'$'}Ktx2Provider'] = Provider;
            return f;
        })()
    """)

    init {
        val target: dynamic = filament
        val bindings: dynamic = native.bindings
        js("Object.assign(target, bindings)")
    }

    val sceneView = SceneView(
        canvas = document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
        engine = native.engine.unsafeCast<Engine>(),
        scene = native.scene.unsafeCast<Scene>(),
        renderer = native.renderer.unsafeCast<io.github.sceneview.web.bindings.Renderer>(),
        view = js("({})").unsafeCast<io.github.sceneview.web.bindings.View>(),
        camera = js("({})").unsafeCast<io.github.sceneview.web.bindings.Camera>(),
        swapChain = js("({})").unsafeCast<io.github.sceneview.web.bindings.SwapChain>(),
        cameraEntity = native.entity().unsafeCast<io.github.sceneview.web.bindings.Entity>(),
        colorGrading = js("({})"),
    )
    val viewer = SceneViewJS().also { it.attach(sceneView) }

    /** Queue replies so a test can deliver one even after its worker has been terminated. */
    fun holdSplatSorts(): dynamic {
        val workerConstructor: dynamic = js("""
            (function() {
                function Worker() {}
                Worker.sorts = [];
                Worker.prototype.postMessage = function(message) {
                    if (message.pixels) {
                        var reply = this.onmessage;
                        Worker.sorts.push({
                            worker: this,
                            finish: function() { reply({data: message.pixels}); }
                        });
                    }
                };
                Worker.prototype.terminate = function() { this.terminated = true; };
                return Worker;
            })()
        """)
        window.asDynamic().Worker = workerConstructor
        sceneView.camera.asDynamic().getPosition = { arrayOf(0.0, 0.0, 5.0) }
        return workerConstructor.sorts
    }

    fun respond(status: Int = 200) {
        window.asDynamic().fetch = { _: dynamic ->
            val response: dynamic = js("({})")
            response.ok = status in 200..299
            response.status = status
            // Invalid GLB bytes are handed to the recording AssetLoader.
            response.arrayBuffer = { -> Promise.resolve<dynamic>(js("new ArrayBuffer(16)")) }
            Promise.resolve<dynamic>(response)
        }
    }

    fun restore() {
        try {
            sceneView.destroy()
        } finally {
            window.asDynamic().fetch = originalFetch
            window.asDynamic().Worker = originalWorker
            val target: dynamic = filament
            val descriptors: dynamic = saved
            js("Object.keys(target).forEach(function(key) { delete target[key]; })")
            js("Object.defineProperties(target, descriptors)")
        }
    }

    fun visibleCount(): Int = native.visible.size.unsafeCast<Int>()
    val submittedFrames: Int get() = native.submittedFrames.unsafeCast<Int>()
    val textureUploads: Int get() = native.textureUploads.unsafeCast<Int>()

    fun withRenderLoop(block: (tick: () -> Unit) -> Unit) {
        val browser = window.asDynamic()
        val originalRaf = browser.requestAnimationFrame
        val originalCancel = browser.cancelAnimationFrame
        var nextFrame: ((Double) -> Unit)? = null
        var time = 0.0
        browser.requestAnimationFrame = { callback: (Double) -> Unit ->
            nextFrame = callback
            1
        }
        browser.cancelAnimationFrame = { _: Int -> Unit }
        try {
            sceneView.startRendering()
            block {
                time += 16.0
                checkNotNull(nextFrame)(time)
            }
        } finally {
            sceneView.stopRendering()
            browser.requestAnimationFrame = originalRaf
            browser.cancelAnimationFrame = originalCancel
        }
    }

    fun freed(kind: String): Int {
        val values = native.freed.unsafeCast<Array<String>>()
        return values.count { it == kind }
    }
}

internal fun lifecycleTick(): Promise<Unit> = Promise { resolve, _ ->
    window.setTimeout({ resolve(Unit) }, 60)
}
