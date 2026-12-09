package io.github.sceneview.web

import io.github.sceneview.web.bindings.Engine
import io.github.sceneview.web.bindings.FilamentAsset

internal external interface ModelResourceLoad {
    fun start()
    fun release(destroyAsset: () -> Unit)
    fun cancel()
}

/**
 * Owns the JS resource loader, providers and decode timer that Filament's
 * `asset.loadResources` hides in a closure. `release` defers asset destruction
 * until completion; `cancel` stops native decoding before releasing the asset.
 *
 * Filament 1.52.3 does not bind `asyncCancelLoad`. ResourceLoader's destructor
 * cancels its providers' decoding, so delete the loader BEFORE the providers
 * and asset. Fetch failures and decode exceptions follow that same path.
 *
 * Kept as a JS interop function so its actual async implementation can also be
 * exercised by Node without a Kotlin build or WebGL context.
 */
internal fun createModelResourceLoad(
    engine: Engine,
    asset: FilamentAsset,
    basePath: String,
    onDone: () -> Unit,
    onError: (dynamic) -> Unit,
): ModelResourceLoad {
    val create: dynamic = js("""
        (function(engine, asset, basePath, onDone, onError) {
            var loader = null, stb = null, ktx2 = null, timer = null;
            var done = false, started = false, releaseAsset = null, released = false;
            var abort = new AbortController();

            function flushRelease() {
                if (done && releaseAsset && !released) {
                    released = true;
                    releaseAsset();
                }
            }

            function finish(error) {
                if (done) return;
                done = true;
                if (timer !== null) clearInterval(timer);
                abort.abort();
                // The native destructor cancels decoding, including worker jobs.
                if (loader) loader.delete();
                if (stb) stb.delete();
                if (ktx2) ktx2.delete();
                flushRelease();
                if (error) onError(error);
                else onDone();
            }

            function fetchResource(relativeUri) {
                var absoluteUri = '' + new URL(relativeUri, basePath);
                var cached = Filament.assets[absoluteUri];
                var bytes = cached ? Promise.resolve(cached) :
                    fetch(absoluteUri, {signal: abort.signal}).then(function(response) {
                        if (!response.ok) throw new Error('Failed to fetch ' + absoluteUri);
                        return response.arrayBuffer();
                    }).then(function(buffer) { return new Uint8Array(buffer); });
                return bytes.then(function(data) {
                    if (done) return;
                    var buffer = Filament.Buffer(data);
                    try { loader.addResourceData(relativeUri, buffer); }
                    finally { buffer.delete(); }
                });
            }

            function begin() {
                if (done) return;
                try {
                    if (!loader.asyncBeginLoad(asset)) throw new Error('Resource loading failed');
                    timer = setInterval(function() {
                        if (done) return;
                        var complete;
                        try {
                            loader.asyncUpdateLoad();
                            complete = loader.asyncGetLoadProgress() >= 1;
                        } catch (error) {
                            finish(error);
                            return;
                        }
                        if (complete) finish(null);
                    }, 30);
                } catch (error) { finish(error); }
            }

            return {
                start: function() {
                    if (started || done) return;
                    started = true;
                    try {
                        loader = new Filament['gltfio${'$'}ResourceLoader'](engine, true);
                        stb = new Filament['gltfio${'$'}StbProvider'](engine);
                        ktx2 = new Filament['gltfio${'$'}Ktx2Provider'](engine);
                        loader.addStbProvider('image/jpeg', stb);
                        loader.addStbProvider('image/png', stb);
                        loader.addKtx2Provider('image/ktx2', ktx2);
                        var buffers = [];
                        asset.getResourceUris().forEach(function(uri) {
                            var fetched = fetchResource(uri);
                            fetched.catch(finish);
                            // Same buffer-before-decode ordering as Filament.js.
                            if (!/\.(png|jpe?g|ktx2)$/.test(uri)) buffers.push(fetched);
                        });
                        Promise.all(buffers).then(begin).catch(finish);
                    } catch (error) { finish(error); }
                },
                release: function(destroyAsset) {
                    if (releaseAsset) return;
                    releaseAsset = destroyAsset;
                    flushRelease();
                },
                cancel: function() { finish(new Error('Resource loading cancelled')); }
            };
        })
    """)
    return create(engine, asset, basePath, onDone, onError)
}
