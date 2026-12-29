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
    val native: dynamic = js("""
        (function() {
            var nextId = 0;
            var f = { visible: new Set(), freed: [], assets: [], jobs: [], progress: 0,
                parseFails: false, resourceFails: false };
            f.entity = function() { return { id: ++nextId }; };
            var transforms = new Set();
            var tm = {
                hasComponent: function(e) { return transforms.has(e); },
                create: function(e) {
                    transforms.add(e);
                    e.matrix = new Float32Array([1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1]);
                },
                getInstance: function(e) { return transforms.has(e) ? e : null; },
                getTransform: function(e) { return e.matrix.slice(); },
                setTransform: function(e, matrix) { e.matrix = matrix.slice(); e.translationX = matrix[12]; },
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
                        bounds: f.bounds || {min: [-1,-1,-1], max: [1,1,1]}, boundsReads: 0,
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
            f.renderer = {
                beginFrame: function() { return true; }, renderView: function() {},
                endFrame: function() { f.submittedFrames++; }
            };
            function Ktx1Bundle() { this.delete = function() { f.freed.push('Ktx1Bundle'); }; }
            function cubemap() { return {}; }
            f.engine = {
                execute: function() {},
                getTransformManager: function() { return tm; },
                getRenderableManager: function() { return rm; },
                getLightManager: function() { return rm; },
                createAssetLoader: function() { return loader; },
                createIblFromKtx1: function(buffer, options) {
                    options.ktx = new Ktx1Bundle();
                    return {getReflectionsTexture: cubemap};
                },
                createSkyFromKtx1: function() { return {getTexture: cubemap}; },
                createMaterial: function() { return {createInstance: function() {
                    return {setTextureParameter: function() {}, setFloatParameter: function() {}};
                }}; }
            };
            ['Entity','Material','MaterialInstance','Texture','VertexBuffer','IndexBuffer',
             'Renderer','View','Scene','ColorGrading','CameraComponent','SwapChain',
             'IndirectLight','Skybox'].forEach(function(kind) {
                f.engine['destroy' + kind] = function() { f.freed.push(kind); };
            });
            f.scene = {
                addEntities: function(es) { es.forEach(function(e) { f.visible.add(e); }); },
                removeEntities: function(es) { es.forEach(function(e) { f.visible.delete(e); }); },
                setIndirectLight: function(light) { f.indirectLight = light; },
                setSkybox: function(sky) { f.skybox = sky; }
            };
            function builder(kind) {
                var b = {};
                ['width','height','levels','sampler','format','bufferCount','vertexCount','attribute',
                 'indexCount','bufferType','boundingBox','geometry','material','instances','culling',
                 'castShadows','receiveShadows'].forEach(function(name) {
                    b[name] = function() { return b; };
                });
                b.build = function() {
                    return { setImage: function() {}, setBufferAt: function() {}, setBuffer: function() {} };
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
                Buffer: function(bytes) { return bytes; }, Ktx1Bundle: Ktx1Bundle,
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
        // Keep the fixture in view across async loads. A detached canvas parks
        // the real loop before withRenderLoop can drive it with the test clock.
        canvas = document.createElement("canvas").unsafeCast<HTMLCanvasElement>().also {
            it.style.cssText = "position:fixed;top:0;left:0;width:300px;height:150px"
            document.body!!.appendChild(it)
        },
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

    fun respond(status: Int = 200) {
        window.asDynamic().fetch = { _: dynamic ->
            val response: dynamic = js("({})")
            response.ok = status in 200..299
            response.status = status
            response.headers = js("new Headers()")
            // The recording AssetLoader decides whether this GLB is valid.
            response.arrayBuffer = { -> Promise.resolve<dynamic>(js("new Uint8Array([103,108,84,70]).buffer")) }
            Promise.resolve<dynamic>(response)
        }
    }

    fun restore() {
        try {
            sceneView.destroy()
        } finally {
            sceneView.canvas.remove()
            window.asDynamic().fetch = originalFetch
            val target: dynamic = filament
            val descriptors: dynamic = saved
            js("Object.keys(target).forEach(function(key) { delete target[key]; })")
            js("Object.defineProperties(target, descriptors)")
        }
    }

    fun visibleCount(): Int = native.visible.size.unsafeCast<Int>()
    val submittedFrames: Int get() = native.submittedFrames.unsafeCast<Int>()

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
