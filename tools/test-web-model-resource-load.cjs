// Runs the production JS interop body, without Gradle, dependencies or WebGL.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '..');
const source = fs.readFileSync(path.join(root,
  'sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/ModelResourceLoad.kt'), 'utf8');
const body = source.match(/val create: dynamic = js\("""([\s\S]*?)"""\)/)[1]
  .replaceAll("${'$'}", '$');
const flush = () => new Promise(setImmediate);

function fixture(uris = [], {beginFails = false, decodeThrows = false, providerThrows = false} = {}) {
  const events = [], requests = new Map(), timers = new Map();
  let nextTimer = 0, progress = 0, loaderAlive = false, destroyed = 0, done = 0, failures = 0;
  const asset = {getResourceUris() { assert.equal(destroyed, 0); return uris; }};
  const alive = () => {
    assert.equal(destroyed, 0, 'native code must never access a destroyed asset');
    assert.ok(loaderAlive, 'native code must never access a deleted loader');
  };
  class Loader {
    constructor() { loaderAlive = true; events.push('loader:create'); }
    addStbProvider() {}
    addKtx2Provider() {}
    addResourceData(uri) { alive(); events.push(`resource:${uri}`); }
    asyncBeginLoad(a) { alive(); assert.equal(a, asset); events.push('begin'); return !beginFails; }
    asyncUpdateLoad() { alive(); events.push('decode'); if (decodeThrows) throw Error('decode failed'); }
    asyncGetLoadProgress() { alive(); return progress; }
    delete() { assert.ok(loaderAlive); loaderAlive = false; events.push('loader:cancel-and-delete'); }
  }
  const context = {
    AbortController, URL, Uint8Array, Promise,
    Filament: {
      assets: {},
      'gltfio$ResourceLoader': Loader,
      'gltfio$StbProvider': class {
        constructor() { if (providerThrows) throw Error('provider failed'); }
        delete() { assert.equal(loaderAlive, false); events.push('stb:delete'); }
      },
      'gltfio$Ktx2Provider': class {
        delete() { assert.equal(loaderAlive, false); events.push('ktx2:delete'); }
      },
      Buffer() { return {delete() { events.push('buffer:delete'); }}; },
    },
    fetch(url, {signal}) {
      return new Promise((resolve, reject) => requests.set(url, {resolve, reject, signal}));
    },
    setInterval(callback, ms) { assert.equal(ms, 30); timers.set(++nextTimer, callback); return nextTimer; },
    clearInterval(id) { timers.delete(id); events.push('timer:clear'); },
  };
  const create = vm.runInNewContext(body, context);
  const job = create({}, asset, 'https://example.test/models/',
    () => { done++; events.push('done'); },
    error => { assert.ok(error); failures++; events.push('error'); });
  const destroy = () => {
    assert.equal(loaderAlive, false, 'stop decoding before destroying the asset');
    assert.equal(timers.size, 0, 'stop the timer before destroying the asset');
    destroyed++;
    events.push('asset:destroy');
  };
  return {
    job, events, requests, timers, context,
    release() { job.release(destroy); },
    respond(uri, ok = true) {
      requests.get(`https://example.test/models/${uri}`).resolve({
        ok, arrayBuffer: () => Promise.resolve(new ArrayBuffer(4)),
      });
    },
    tick(value) { progress = value; for (const tick of [...timers.values()]) tick(); },
    counts: () => ({destroyed, done, failures}),
  };
}

test('destruction before external buffers arrive defers native release until decoding finishes once', async () => {
  const f = fixture(['mesh.bin', 'albedo.png']);
  f.job.start();
  // SceneView removes entities and render state immediately, then asks this
  // production job to release the asset (the ModelNode/parent destruction path).
  f.release();
  f.release();
  assert.equal(f.counts().destroyed, 0);
  f.respond('mesh.bin');
  await flush();
  assert.ok(f.events.includes('begin'), 'begin still safely uses the retained asset');
  f.tick(0.5);
  assert.equal(f.counts().destroyed, 0);
  f.respond('albedo.png');
  await flush();
  const staleTick = [...f.timers.values()][0];
  f.tick(1);
  assert.deepEqual(f.counts(), {destroyed: 1, done: 1, failures: 0});
  assert.ok(f.events.indexOf('ktx2:delete') < f.events.indexOf('asset:destroy'));
  staleTick();
  f.job.cancel();
  f.release();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 1, failures: 0});
});

test('destruction during native decoding retains the asset until the final tick', async () => {
  const f = fixture();
  f.job.start();
  await flush();
  f.tick(0.25);
  f.release();
  assert.equal(f.counts().destroyed, 0);
  f.tick(0.75);
  assert.equal(f.counts().destroyed, 0);
  f.tick(1);
  assert.deepEqual(f.counts(), {destroyed: 1, done: 1, failures: 0});
});

test('a live completed asset stays owned until its node is destroyed', async () => {
  const f = fixture();
  f.job.start();
  await flush();
  f.tick(1);
  assert.deepEqual(f.counts(), {destroyed: 0, done: 1, failures: 0});
  f.release();
  f.release();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 1, failures: 0});
});

test('a failed external buffer cancels the loader and releases a removed asset without a leak', async () => {
  const f = fixture(['mesh.bin', 'albedo.png']);
  f.job.start();
  f.release();
  f.respond('mesh.bin', false);
  await flush();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
  assert.ok([...f.requests.values()].every(r => r.signal.aborted));
  // A response already queued before abort must not touch the freed handles.
  f.respond('albedo.png');
  await flush();
  assert.equal(f.events.includes('begin'), false);
  assert.equal(f.events.some(e => e.startsWith('resource:')), false);
  f.job.cancel();
  f.release();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
});

test('a texture network rejection during decoding stops native work before freeing the asset', async () => {
  const f = fixture(['albedo.png']);
  f.job.start();
  await flush();
  const staleTick = [...f.timers.values()][0];
  f.release();
  f.requests.get('https://example.test/models/albedo.png').reject(Error('network failed'));
  await flush();
  staleTick();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
  assert.equal(f.timers.size, 0);
});

for (const options of [{beginFails: true}, {decodeThrows: true}, {providerThrows: true}]) {
  test(`native failure cleans up partial resources: ${JSON.stringify(options)}`, async () => {
    const f = fixture([], options);
    f.release();
    f.job.start();
    await flush();
    f.tick(1);
    f.release();
    f.job.cancel();
    assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
    assert.equal(f.timers.size, 0);
    assert.equal(f.events.filter(e => e === 'loader:cancel-and-delete').length, 1);
  });
}

test('viewer cancellation stops decoding before completing a deferred asset release', async () => {
  const f = fixture(['albedo.png']);
  f.job.start();
  await flush();
  const staleTick = [...f.timers.values()][0];
  f.release();
  f.job.cancel();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
  f.respond('albedo.png');
  await flush();
  staleTick();
  f.job.cancel();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
});

test('cached external resources use the same owned loader without refetching', async () => {
  const f = fixture(['mesh.bin', 'albedo.png']);
  for (const uri of ['mesh.bin', 'albedo.png']) {
    f.context.Filament.assets[`https://example.test/models/${uri}`] = new Uint8Array(4);
  }
  f.job.start();
  await flush();
  assert.equal(f.requests.size, 0);
  assert.equal(f.events.filter(e => e.startsWith('resource:')).length, 2);
  f.tick(1);
  f.release();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 1, failures: 0});
});

test('failure of a live load allows immediate, idempotent release by the error callback', async () => {
  const f = fixture(['mesh.bin']);
  f.job.start();
  f.respond('mesh.bin', false);
  await flush();
  // SceneView's onError releases the tracker slot after removing the finished job.
  f.release();
  f.release();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
});

test('replacement keeps the old job alive independently of its successor', async () => {
  const old = fixture(['mesh.bin']), current = fixture(['mesh.bin']);
  old.job.start();
  old.release();
  current.job.start();
  current.respond('mesh.bin');
  await flush();
  current.tick(1);
  assert.equal(old.counts().destroyed, 0);
  old.respond('mesh.bin');
  await flush();
  old.tick(1);
  assert.deepEqual(old.counts(), {destroyed: 1, done: 1, failures: 0});
  assert.deepEqual(current.counts(), {destroyed: 0, done: 1, failures: 0});
  current.release();
});

test('invalid resource URI cleans up partially started fetches without late native access', async () => {
  const f = fixture(['mesh.bin', 'http://[invalid']);
  f.job.start();
  f.release();
  f.requests.get('https://example.test/models/mesh.bin').reject(Error('aborted'));
  await flush();
  assert.deepEqual(f.counts(), {destroyed: 1, done: 0, failures: 1});
});

test('SceneView wires node removal, failure, replacement and teardown through the owned job', () => {
  const scene = fs.readFileSync(path.join(root,
    'sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/SceneView.kt'), 'utf8');
  const tracker = scene.slice(scene.indexOf('private val loadedAssets'), scene.indexOf('var autoCenterContent'));
  assert.match(tracker, /models\.removeAll[\s\S]*model\.superseded = true/);
  assert.match(tracker, /scene\.removeEntities[\s\S]*job\.release \{ assetLoader\?\.destroyAsset\(asset\) \}/);
  const load = scene.slice(scene.indexOf('internal fun loadModelInternal'), scene.indexOf('internal fun releaseModelAsset'));
  assert.match(load, /loadedAssets\.replaceWith\(assetKey, asset\)/);
  assert.match(load, /resourceLoads\[asset\] = job\s+job\.start\(\)/);
  assert.match(load, /onDone = \{[\s\S]*if \(!loadedModel\.superseded\) \{\s+asset\.releaseSourceData\(\)/);
  assert.match(load, /onError = \{[\s\S]*resourceLoads\.remove\(asset\)[\s\S]*if \(loadedAssets\.current\(assetKey\) == asset\) loadedAssets\.release\(assetKey\)/);
  assert.doesNotMatch(load, /asset\.loadResources\(/);
  const remove = scene.slice(scene.indexOf('internal fun releaseModelAsset'), scene.indexOf('internal fun loadSplatCloud'));
  assert.match(remove, /loadedAssets\.release\(node\)/);
  const teardown = scene.slice(scene.indexOf('fun destroy()'));
  assert.ok(teardown.indexOf('resourceLoads.values.toList().forEach { it.cancel() }') <
    teardown.indexOf('assetLoader?.delete()'));
});
