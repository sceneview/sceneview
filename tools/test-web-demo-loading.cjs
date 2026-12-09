const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const vm = require('node:vm');
const html = readFileSync('samples/web-demo/site/index.html', 'utf8');
const init = html.slice(html.indexOf('      async function initSceneView('), html.indexOf('      // ---- Load model ----'));
const flush = () => new Promise(setImmediate);
const deferred = () => {let resolve; const promise = new Promise(done => {resolve = done;}); return {promise, resolve};};

function fixture({engineFails = false, modelFails = false} = {}) {
  const geometry = deferred(), textures = deferred(), events = [];
  const instance = {setAutoRotate(){}, setQuality(){}, whenReady(){events.push('textures'); return textures.promise;}};
  const context = {
    loadingModelName:{}, loadingOverlay:{classList:{add:name => events.push(name)}},
    SceneView:{create:async () => {if (engineFails) throw Error('engine unavailable'); return instance;}},
    window:{}, sceneViewInstance:null, studioOn:false, autoRotate:false, MODEL_BASE:'models/',
    currentTheme:() => 'light', loadModel:async () => {events.push('model'); await geometry.promise; if (modelFails) throw Error('model unavailable');},
    showChip:message => events.push(message), flushPendingUpdateSnackbar:() => events.push('snackbar'),
    flushPendingDeepLink:() => events.push('deep-link'), console:{error(){}}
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
