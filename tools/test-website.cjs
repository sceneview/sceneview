// Run from the repository root: node --test tools/test-website.cjs
// The static site has no bundler or test dependencies. Exercise its real stage
// lifecycle with a small DOM/viewer double, without starting Filament or a GPU.
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { test } = require('node:test');
const { runInNewContext } = require('node:vm');

const root = resolve(process.env.SITE_ROOT || 'website-static');
const read = (path) => readFileSync(resolve(root, path), 'utf8');
const source = read('assets/site.js');
const home = read('index.html');
const companies = read('companies.html');
const staticHtml = (html) => html.replace(/<!--[\s\S]*?-->|<script\b[^>]*>[\s\S]*?<\/script>/gi, '');

test('the five primary pages share one navigation and accurate platform labels', () => {
  const expected = ['/', '/playground.html', '/docs.html', '/production.html', '/sponsors.html'];
  for (const file of ['index.html', 'playground.html', 'docs.html', 'production.html', 'sponsors.html']) {
    const html = read(file);
    const nav = html.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)[1];
    assert.deepEqual([...nav.matchAll(/href="([^"]+)"/g)].map(m => m[1]), expected, file);
    assert.equal((nav.match(/aria-current="page"/g) || []).length, 1, file);
    // The home's universe switcher and the shared "Made with SceneView" footer list
    // name the apps built on SceneView, Shopify 3D included.
    const universes = /<!-- universes -->[\s\S]*?<!-- \/universes -->/;
    const footerApps = /<!-- footer-apps -->[\s\S]*?<!-- \/footer-apps -->/;
    assert.doesNotMatch(staticHtml(html.replace(universes, '').replace(footerApps, '')), /Shopify|Thomas Gorisse|pricing|1,300|500\+/i);
    assert.doesNotMatch(staticHtml(html), /Thomas Gorisse|pricing|1,300|500\+/i);
    assert.match(html, /<!-- footer-apps -->[\s\S]*href="\/shopify\/"[\s\S]*Shopify 3D[\s\S]*<!-- \/footer-apps -->/, file);
  }
  const universes = home.match(/<!-- universes -->([\s\S]*?)<!-- \/universes -->/)[1];
  assert.deepEqual([...universes.matchAll(/role="tab"[^>]*data-universe="(\w+)"/g)].map(m => m[1]), ['sceneview', 'armv', 'wif', 'shop']);
  assert.match(universes, /href="https:\/\/play\.google\.com\/store\/apps\/details\?id=com\.gorisse\.thomas\.arcamera/);
  assert.match(universes, /href="https:\/\/play\.google\.com\/store\/apps\/details\?id=com\.gorisse\.thomas\.willitfit/);
  assert.match(universes, /href="\/shopify\/"/);
  assert.ok((home.match(/<canvas\b/g) || []).length <= 2, 'the home draws at most two WebGL canvases');
  assert.match(home, /Android <b>Stable/);
  assert.match(home, /Web \+ Desktop <b>Alpha/);
});

test('the production evidence survives without JavaScript and remains dated', () => {
  const production = staticHtml(read('production.html'));
  for (const name of ['Volkswagen', 'myAudi', 'My Porsche', 'My CUPRA', 'Philips Hue', 'Medal', 'IKEA', 'Bitkey', 'Vocable']) {
    assert.ok(production.includes(name), name);
  }
  assert.match(production, /not endorsements/);
  assert.equal((production.match(/Public build dependency/g) || []).length, 2);
  assert.equal((production.match(/Google Play build/g) || []).length, 7);
  assert.match(production, /November 17, 2026/);
});

test('old viewer and showcase URLs redirect and preserve model queries and hashes', () => {
  for (const file of ['view.html', 'web.html', 'geometry-demo.html', 'scene-lab.html', 'platforms-showcase.html', 'open/index.html', 'preview/index.html', 'rerun/index.html', 'showcase.html', 'use-cases.html', 'companies.html']) {
    const html = read(file);
    const destination = /(?:showcase.html|use-cases.html|companies.html)/.test(file) && file !== 'platforms-showcase.html' ? '/production.html' : '/playground.html';
    assert.ok(html.includes('content="0;url=' + destination + '"'), file);
    assert.ok(html.includes('href="https://sceneview.github.io' + destination + '"'), file);
    const context = { location: { search: '?url=https%3A%2F%2Fexample.com%2Fm.glb', hash: '#model', replace(value) { this.value = value; } } };
    runInNewContext(html.match(/<script>([\s\S]*?)<\/script>/)[1], context);
    assert.equal(context.location.value, destination + context.location.search + context.location.hash, file);
  }
});

test('sponsor destinations are Open Collective first and GitHub Sponsors second', () => {
  const html = read('sponsors.html');
  const destinations = [...html.matchAll(/href="(https:\/\/(?:opencollective.com|github.com\/sponsors)[^"]+)"/g)].map(m => m[1]);
  assert.deepEqual(destinations, ['https://opencollective.com/sceneview', 'https://github.com/sponsors/sceneview']);
});

test('theme selection follows the query, saved choice and system in that order', () => {
  const system = { matches: true, addEventListener(event, callback) { this.change = callback; } };
  let saved = 'light';
  const context = { document: { documentElement: { dataset: {} } }, location: { search: '?theme=dark' }, localStorage: { getItem: () => saved }, matchMedia: () => system, URLSearchParams };
  runInNewContext(read('assets/theme.js'), context);
  assert.equal(context.document.documentElement.dataset.theme, 'dark');
  context.location.search = '?theme=light'; system.change();
  assert.equal(context.document.documentElement.dataset.theme, 'light');
  context.location.search = ''; saved = 'dark'; system.change();
  assert.equal(context.document.documentElement.dataset.theme, 'dark');
  saved = undefined; system.matches = false; system.change();
  assert.equal(context.document.documentElement.dataset.theme, 'light');
});

function fixture({ live = true, failure = new Error('HTTP 404') } = {}) {
  const classes = new Set(live ? ['is-live'] : ['is-loading']);
  const poster = { src: 'old.webp' };
  const style = new Map();
  const box = { style: { setProperty: (key, value) => style.set(key, value) } };
  const canvas = {
    replaced: false,
    cloneNode: () => ({ fresh: true }),
    replaceWith(fresh) { this.replaced = fresh.fresh; },
  };
  let disposed = 0, detached = 0;
  const sv = {
    loadModel: async () => { if (failure) throw failure; },
    dispose: () => { disposed++; },
    frameModel() {},
  };
  const stage = {
    dataset: {}, _sv: sv, _lock: {}, _scale: 1.2, _idle: 7,
    classList: {
      add: (...names) => names.forEach((name) => classes.add(name)),
      remove: (...names) => names.forEach((name) => classes.delete(name)),
      contains: (name) => classes.has(name),
    },
    querySelector: (selector) => ({ 'canvas': canvas, '.stage__poster': poster, '.stage__box': box })[selector],
  };
  const warnings = [];
  const window = {};
  // Expose only the private handler under test at the existing debug seam;
  // leave mount pending, as it would be before DOMContentLoaded.
  const seam = 'window.__sv = {';
  assert.ok(source.includes(seam));
  runInNewContext(source.replace(seam, 'window.__sv = { swapModel: swapModel,'), {
    window,
    document: { documentElement: {}, readyState: 'loading', addEventListener() {} },
    navigator: {}, location: { search: '?live=0' }, innerWidth: 1280,
    matchMedia: () => ({ matches: false }), URLSearchParams,
    clearTimeout() {}, setTimeout() {},
    console: { warn: (...args) => warnings.push(args) },
  });
  const api = window.__sv;
  api.live.push({ stage, sv, off: () => { detached++; } });
  return { api, stage, sv, classes, poster, canvas, style, warnings,
    disposed: () => disposed, detached: () => detached };
}

const chip = { dataset: { file: 'missing.glb', poster: 'selected.webp' } };
const settle = () => new Promise(setImmediate);

for (const live of [true, false]) {
  test(`a failed swap restores the selected poster (${live ? 'live' : 'initial load'})`, async () => {
    const f = fixture({ live });
    const other = { sv: {} };
    f.api.live.push(other);
    f.api.swapModel(f.stage, chip);
    await settle();
    assert.equal(f.stage._sv, null, 'a failed viewer must be parked');
    assert.equal(f.stage._lock, null);
    assert.equal(f.stage._idle, 0);
    assert.equal(f.disposed(), 1);
    assert.equal(f.detached(), 1);
    assert.equal(f.canvas.replaced, true, 'retry needs a fresh canvas');
    assert.equal(f.classes.has('is-live'), false, 'the poster must be visible');
    assert.equal(f.classes.has('is-loading'), false, 'the load button must return');
    assert.equal(f.poster.src, 'selected.webp');
    assert.equal(f.stage.dataset.src, '/models/platforms/missing.glb');
    assert.equal(f.style.get('--obj-scale'), 1.2);
    assert.equal(f.api.live.length, 1);
    assert.equal(f.api.live[0], other, 'another stage must stay live');
  });
}

test('a superseded swap does not park the viewer used by the next chip', async () => {
  const failure = new Error('replaced'); failure.name = 'AbortError';
  const f = fixture({ failure });
  f.api.swapModel(f.stage, chip);
  await settle();
  assert.equal(f.stage._sv, f.sv);
  assert.equal(f.disposed(), 0);
  assert.equal(f.classes.has('is-loading'), true);
  assert.equal(f.warnings.length, 0);
});

test('an older failure does not park a replacement viewer', async () => {
  const f = fixture();
  f.api.swapModel(f.stage, chip);
  const replacement = f.stage._sv = {};
  await settle();
  assert.equal(f.stage._sv, replacement);
  assert.equal(f.disposed(), 0);
  assert.equal(f.warnings.length, 0);
});

test('a successful swap keeps the live viewer', async () => {
  const f = fixture({ failure: null });
  f.api.swapModel(f.stage, chip);
  await settle();
  assert.equal(f.stage._sv, f.sv);
  assert.equal(f.disposed(), 0);
  assert.equal(f.classes.has('is-live'), true);
  assert.equal(f.classes.has('is-loading'), false);
});

// Exercise the real dispose/restore path without a GPU. Emscripten's registry
// keeps the same record as canvas.GLctxObject after Filament.Engine.destroy().
function contextFixture({ lost = false, extension = true, registered = true } = {}) {
  const viewerSource = read('js/sceneview.js');
  const seam = 'global.SceneView = {';
  assert.ok(viewerSource.includes(seam));
  const sandbox = { setTimeout, clearTimeout };
  runInNewContext(viewerSource.replace(seam,
    'global.contextTests = { Instance: SceneViewInstance, released: _releasedContexts, ' +
    'restore: _restoreContext }; ' + seam), sandbox);
  const api = sandbox.contextTests;
  const calls = [];
  const canvas = new EventTarget();
  const gl = { isContextLost: () => lost, getExtension: () => extension ? ext : null };
  gl.canvas = canvas;
  const ext = {
    loseContext() {
      calls.push('lose');
      lost = true;
      setImmediate(() => {
        const event = new Event('webglcontextlost', { cancelable: true });
        canvas.dispatchEvent(event);
        assert.equal(event.defaultPrevented, true, 'same-canvas reuse requires cancellation');
      });
    },
    restoreContext() {
      calls.push('restore');
      setImmediate(() => {
        lost = false;
        canvas.dispatchEvent(new Event('webglcontextrestored'));
      });
    },
  };
  canvas.getContext = () => gl;
  const record = { GLctx: gl };
  if (registered) canvas.GLctxObject = record;
  // The table survives for the page's lifetime, even when the canvas is detached.
  const registry = [record, { GLctx: { otherViewer: true } }];
  for (const hook of ['_setupControls', '_setupResizeObserver', '_setupVisibilityGating',
    '_startRenderLoop']) api.Instance.prototype[hook] = () => {};
  function viewer() {
    const instance = new api.Instance(canvas);
    instance._releaseNative = () => {
      assert.equal(record.GLctx, gl, 'native teardown must precede registry cleanup');
      calls.push('destroy');
    };
    return instance;
  }
  return { api, canvas, gl, record, registry, calls, viewer };
}

test('dispose severs the Emscripten registry reference after native teardown (#4443)', () => {
  const f = contextFixture();
  const instance = f.viewer();
  instance.dispose();
  assert.equal(f.registry[0].GLctx, null, 'the global registry must not retain the canvas/context');
  assert.equal(f.canvas.GLctxObject, undefined);
  assert.equal(f.registry[1].GLctx.otherViewer, true, 'another viewer must stay registered');
  assert.equal(f.gl.isContextLost(), true, 'Chromium still needs explicit context loss');
  instance.dispose();
  assert.deepEqual(f.calls, ['destroy', 'lose'], 'dispose must remain idempotent');
});

test('dispose leaves an unrecognised Emscripten record alone', () => {
  const f = contextFixture();
  const other = { GLctx: {} };
  f.canvas.GLctxObject = other;
  f.viewer().dispose();
  assert.equal(f.canvas.GLctxObject, other);
  assert.equal(f.record.GLctx, f.gl);
  assert.deepEqual(f.calls, ['destroy', 'lose']);
});

for (const options of [{ lost: true }, { extension: false }]) {
  test(`dispose drops the registry reference even with ${JSON.stringify(options)} (#4443)`, () => {
    const f = contextFixture(options);
    f.viewer().dispose();
    assert.equal(f.record.GLctx, null);
    assert.equal(f.canvas.GLctxObject, undefined);
    assert.deepEqual(f.calls, ['destroy']);
    assert.equal(f.api.released.has(f.canvas), false, 'no restore may wait for a loss event');
  });
}

for (const registered of [true, false]) {
  test(`a disposed canvas can restore its context (Emscripten record: ${registered})`, async () => {
    const f = contextFixture({ registered });
    f.viewer().dispose();
    await f.api.restore(f.canvas, f.api.released.get(f.canvas));
    assert.equal(f.gl.isContextLost(), false);
    assert.equal(f.api.released.has(f.canvas), false);
    assert.deepEqual(f.calls, ['destroy', 'lose', 'restore']);
  });
}

test('home 3D house uses per-room lazy waves, KTX2 textures, batched Porsche, and 64px mobile IBLs', () => {
  const worldJs = read('assets/world.js');
  assert.match(worldJs, /ensureWavesForScroll/, 'rooms must load on scroll approach');
  assert.doesNotMatch(worldJs, /setTimeout\s*\(\s*streamRest/, 'must not eagerly stream all rooms after 350ms');
  assert.match(worldJs, /saveData/, 'must respect Save-Data opt-in');
  assert.match(worldJs, /updatePixelBudget/, 'must cap pixel budget on desktop and mobile');

  for (const name of ['loft', 'rooftop', 'seafront', 'garden', 'studio']) {
    const buf = readFileSync(resolve(root, `environments/places/${name}_ibl_64.ktx`));
    assert.equal(buf.readUInt32LE(36), 64, `${name}_ibl_64.ktx width`);
    assert.equal(buf.readUInt32LE(40), 64, `${name}_ibl_64.ktx height`);
    assert.equal(buf.readUInt32LE(52), 6, `${name}_ibl_64.ktx cubemap faces`);
  }

  const car = readFileSync(resolve(root, 'assets/home/scene/porsche_v3_meshopt.glb'));
  const carJson = JSON.parse(car.subarray(20, 20 + car.readUInt32LE(12)).toString('utf8'));
  let carPrims = 0;
  for (const n of carJson.nodes || []) {
    if (n.mesh !== undefined) carPrims += (carJson.meshes[n.mesh].primitives || []).length;
  }
  assert.ok(carPrims <= 15, `expected batched Porsche <= 15 primitives, got ${carPrims}`);

  // All textured home scene GLBs must use GPU-compressed KTX2 (KHR_texture_basisu)
  for (const file of [
    'armchair_v3_meshopt.glb', 'sofa_v3_meshopt.glb', 'lamp_v3_meshopt.glb',
    'house_interior_v3.glb', 'house_exterior_v3.glb', 'jordan_v3_meshopt.glb',
    'mtb_v3_meshopt.glb', 'porsche_v3_meshopt.glb',
  ]) {
    const buf = readFileSync(resolve(root, 'assets/home/scene', file));
    const json = JSON.parse(buf.subarray(20, 20 + buf.readUInt32LE(12)).toString('utf8'));
    assert.ok((json.images || []).length > 0, `${file} has images`);
    for (const img of json.images) {
      assert.equal(img.mimeType, 'image/ktx2', `${file} texture must be KTX2`);
    }
  }
});
