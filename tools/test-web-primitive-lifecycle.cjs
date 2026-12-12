const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const { runInNewContext } = require('node:vm');

const source = readFileSync('website-static/js/sceneview.js', 'utf8');

function fixture() {
  const liveAssets = new Set();
  const entities = new Set();
  const timers = new Set();
  const errors = [];
  const warnings = [];
  const destroyFailures = new Map();
  const noop = () => {};
  const scene = {
    addEntity: entity => entities.add(entity),
    addEntities: items => items.forEach(entity => entities.add(entity)),
    remove: entity => entities.delete(entity),
    removeEntities: items => items.forEach(entity => entities.delete(entity)),
    setIndirectLight: noop,
  };
  const loader = {
    createAsset() {
      const root = { delete: noop }, mesh = { delete: noop };
      const asset = {
        getRoot: () => root,
        getEntities: () => [mesh],
        getRenderableEntities: () => [mesh],
        getResourceUris: () => [],
        delete() { assert.ok(!liveAssets.has(asset)); },
      };
      liveAssets.add(asset);
      return asset;
    },
    destroyAsset(asset) {
      assert.ok(!entities.has(asset.getRoot()), 'detach the root before destroying its asset');
      assert.ok(!entities.has(asset.getEntities()[0]), 'detach the mesh before destroying its asset');
      if (destroyFailures.has(asset)) throw destroyFailures.get(asset);
      assert.ok(liveAssets.delete(asset), 'each asset must be destroyed exactly once');
    },
    delete: noop,
  };
  const modelBytes = new TextEncoder().encode('{"asset":{"version":"2.0"}}').buffer;
  const context = {
    console: { warn: (...args) => warnings.push(args), error: (...args) => errors.push(args) },
    TextDecoder,
    fetch: async () => ({ ok: true, arrayBuffer: async () => modelBytes }),
    setInterval(callback) { timers.add(callback); return callback; },
    clearInterval: callback => timers.delete(callback),
    Filament: {
      gltfio$ResourceLoader: class {
        addStbProvider() {}
        addKtx2Provider() {}
        asyncBeginLoad() {}
        delete() {}
      },
      gltfio$StbProvider: class { delete() {} },
      gltfio$Ktx2Provider: class { delete() {} },
      fetch: noop,
      EntityManager: { get: () => ({ destroy: noop }) },
      Engine: { destroy: noop },
    },
  };
  // Use the production lifetime code with Filament and the browser shell stubbed.
  runInNewContext(source.replace('global.SceneView = {',
    'global.Viewer = SceneViewInstance; global.SceneView = {'), context);
  for (const hook of ['_setupControls', '_setupResizeObserver', '_setupVisibilityGating',
    '_startRenderLoop']) context.Viewer.prototype[hook] = noop;
  const engine = {
    destroyView: noop, destroyScene: noop, destroyRenderer: noop,
    destroyCameraComponent: noop, destroySwapChain: noop, execute: noop,
  };
  const viewer = new context.Viewer({ getContext: () => null }, engine, scene,
    null, null, null, null, null, loader);

  function addPrimitives() {
    const center = [0, 0, 0], color = [1, 0, 0, 1];
    const assets = [
      viewer.createBox(center, [1, 1, 1], color),
      viewer.createSphere(center, 1, color),
      viewer.createCylinder(center, 1, 2, color),
    ];
    assert.ok(assets.every(Boolean));
    return assets;
  }

  function addMediaNode() {
    const asset = viewer._createAsset(new Uint8Array(modelBytes));
    const root = asset.getRoot();
    scene.addEntity(root);
    scene.addEntities(asset.getRenderableEntities());
    viewer._mediaNodes.set(root, { asset });
  }

  function expectAssets(count, failedAsset) {
    assert.equal(viewer._assets.size, count, 'viewer should track only live assets');
    if (failedAsset) assert.ok(liveAssets.has(failedAsset), 'failed native destroy leaves the asset alive');
    assert.equal(liveAssets.size, count + (failedAsset ? 1 : 0), 'unexpected live native assets');
    assert.equal(entities.size, 2 * count, 'each live asset has one root and one mesh');
    assert.equal(timers.size, count, 'destroyed assets should have no resource load timers');
  }

  return { viewer, addPrimitives, addMediaNode, expectAssets, errors, warnings, destroyFailures };
}

test('clearScene releases every primitive on each create/clear cycle', () => {
  const { viewer, addPrimitives, expectAssets, errors, warnings } = fixture();
  for (let cycle = 0; cycle < 3; cycle++) {
    addPrimitives();
    expectAssets(3);
    viewer.clearScene();
    expectAssets(0);
    assert.equal(viewer._primitiveAssets.length, 0);
  }
  viewer.clearScene();
  viewer.dispose();
  expectAssets(0);
  assert.deepEqual(errors, [], 'dispose should not try to destroy cleared assets again');
  assert.deepEqual(warnings, []);
});

test('loadModel releases primitives while keeping the new model until dispose', async () => {
  const { viewer, addPrimitives, expectAssets, errors, warnings } = fixture();
  await viewer.loadModel('/first.gltf');
  const firstModel = viewer._asset;
  addPrimitives();
  expectAssets(4);
  await viewer.loadModel('/replacement.gltf');
  expectAssets(1);
  assert.equal(viewer._primitiveAssets.length, 0);
  assert.notEqual(viewer._asset, firstModel);
  assert.ok(viewer._assets.has(viewer._asset));
  viewer.dispose();
  expectAssets(0);
  assert.deepEqual(errors, [], 'dispose should release the model without destroying primitives again');
  assert.deepEqual(warnings, []);
});

test('clearScene releases other primitives and media after one primitive destroy fails', () => {
  const { viewer, addPrimitives, addMediaNode, expectAssets, warnings, destroyFailures } = fixture();
  const [failedAsset] = addPrimitives();
  addMediaNode();
  const error = new Error('native destroy failed');
  destroyFailures.set(failedAsset, error);

  viewer.clearScene();

  expectAssets(0, failedAsset);
  assert.equal(viewer._primitiveAssets.length, 0);
  assert.equal(viewer._mediaNodes.size, 0);
  assert.equal(warnings.length, 1);
  assert.equal(warnings[0][1], error);
});

test('loadModel replaces the model after one primitive destroy fails', async () => {
  const { viewer, addPrimitives, expectAssets, warnings, destroyFailures } = fixture();
  await viewer.loadModel('/first.gltf');
  const firstModel = viewer._asset;
  const [failedAsset] = addPrimitives();
  const error = new Error('native destroy failed');
  destroyFailures.set(failedAsset, error);

  await viewer.loadModel('/replacement.gltf');

  expectAssets(1, failedAsset);
  assert.equal(viewer._primitiveAssets.length, 0);
  assert.notEqual(viewer._asset, firstModel);
  assert.ok(viewer._assets.has(viewer._asset));
  assert.equal(warnings.length, 1);
  assert.equal(warnings[0][1], error);
});
