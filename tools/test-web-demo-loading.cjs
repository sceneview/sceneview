const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const vm = require('node:vm');
const html = readFileSync('samples/web-demo/site/index.html', 'utf8');
const init = html.slice(html.indexOf('      function engineLoaded('), html.indexOf('      // ---- Load model ----'));
const flush = () => new Promise(setImmediate);
const deferred = () => {let resolve; const promise = new Promise(done => {resolve = done;}); return {promise, resolve};};

// The engine's two script tags: settled already (loaded or failed before the page script ran),
// or still loading until the test fires their load or error event.
function engineTags(settled) {
  const tags = {};
  for (const id of ['filament-js', 'sceneview-js']) {
    const listeners = {};
    tags[id] = {dataset:settled ? {settled:'1'} : {}, addEventListener:(type, cb) => {listeners[type] = cb;}, fire:type => listeners[type]()};
  }
  return tags;
}

function fixture({engineFails = false, modelFails = false, tags = engineTags(true)} = {}) {
  const geometry = deferred(), textures = deferred(), events = [];
  const instance = {setAutoRotate(){}, setQuality(){}, whenReady(){events.push('textures'); return textures.promise;}};
  const context = {
    loadingModelName:{}, loadingOverlay:{classList:{add:name => events.push(name)}},
    SceneView:{create:async () => {if (engineFails) throw Error('engine unavailable'); return instance;}},
    window:{}, sceneViewInstance:null, studioOn:false, autoRotate:false, MODEL_BASE:'models/',
    currentTheme:() => 'light', loadModel:async () => {events.push('model'); await geometry.promise; if (modelFails) throw Error('model unavailable');},
    showChip:message => events.push(message), flushPendingUpdateSnackbar:() => events.push('snackbar'),
    flushPendingDeepLink:() => events.push('deep-link'), console:{error(){}},
    document:{getElementById:id => tags[id]}
  };
  vm.createContext(context);
  vm.runInContext(init, context);
  const done = context.initSceneView('car.glb', 'Car');
  return {geometry, textures, events, done};
}

test('web demo keeps its loading surface until initial geometry and textures are ready', async () => {
  const f = fixture();
  await flush();
  assert.deepEqual(f.events, ['model']);
  f.geometry.resolve(); await flush();
  assert.deepEqual(f.events, ['model', 'textures']);
  f.textures.resolve(); await f.done;
  assert.deepEqual(f.events, ['model', 'textures', 'hidden', 'snackbar', 'deep-link']);
  assert.match(html, /return sceneViewInstance\.loadModel\(url,/);
});

test('web demo always releases loading chrome on engine or model failure', async () => {
  for (const options of [{engineFails:true}, {modelFails:true}]) {
    const f = fixture(options); f.geometry.resolve(); f.textures.resolve(); await f.done;
    assert.ok(f.events.includes('hidden'));
    assert.ok(f.events.includes('snackbar'));
    assert.equal(f.events.includes('deep-link'), !options.engineFails);
  }
});

test('web demo waits for both engine scripts, and a failed one ends in the failure chip, not a stuck overlay', async () => {
  // Scripts still loading: nothing starts until both settle.
  const tags = engineTags(false);
  const waiting = fixture({tags});
  waiting.geometry.resolve(); waiting.textures.resolve();
  await flush();
  assert.deepEqual(waiting.events, []);
  tags['sceneview-js'].fire('load'); await flush();
  assert.deepEqual(waiting.events, []);
  tags['filament-js'].fire('load'); await waiting.done;
  assert.deepEqual(waiting.events, ['model', 'textures', 'hidden', 'snackbar', 'deep-link']);
  // A script that failed, before or after the page script ran: SceneView.create reports it as it
  // did with blocking tags, and the loading overlay goes.
  for (const early of [true, false]) {
    const failing = engineTags(early);
    const f = fixture({tags:failing, engineFails:true});
    if (!early) { failing['filament-js'].fire('error'); failing['sceneview-js'].fire('load'); }
    await f.done;
    assert.ok(f.events.includes('Failed to initialize: engine unavailable'), JSON.stringify(f.events));
    assert.ok(f.events.includes('hidden'));
  }
  // The tags mark themselves as they settle, so one that settled first is never waited for.
  for (const id of ['filament-js', 'sceneview-js']) {
    assert.match(html, new RegExp(`<script [^>]*id="${id}" onload="this\\.dataset\\.settled=1" onerror="this\\.dataset\\.settled=1"></script>`));
  }
});
