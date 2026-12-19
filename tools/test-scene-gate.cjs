const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {runInNewContext} = require('node:vm');
const boot = readFileSync('website-static/assets/scene-gate.js', 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));
function fixture(criterion = 'desktop', globals = {}) {
  const requests = [], calls = [], elements = []; let live = 0;
  function element(tag = 'div') {
    const node = {tag, children:[], events:{}, parentElement:null, className:'',
      classes:new Set(), classList:{add(name){node.classes.add(name);},remove(name){node.classes.delete(name);}},
      hasAttribute(name){return name === 'data-scene-manual' ? !!node.manual : name === 'data-scene-in-view' && !!node.inView;},
      matches(selector){return selector === 'canvas' ? tag === 'canvas' : selector === '[data-scene-slot]' && node.slot;},
      querySelector(selector){return node.children.find(child => selector === '.' + child.className);},
      append(child){child.remove(); child.parentElement=node; node.children.push(child);},
      prepend(child){child.remove(); child.parentElement=node; node.children.unshift(child);},
      remove(){if(node.parentElement) node.parentElement.children=node.parentElement.children.filter(child=>child!==node); node.parentElement=null;},
      addEventListener(type, cb){node.events[type]=cb;},setAttribute(){},
    }; elements.push(node); return node;
  }
  const slots = ['a','b'].map(() => Object.assign(element(), {slot:true}));
  const document = {getElementById:id=>slots[id==='a'?0:1], createElement:element,
    querySelectorAll:()=>['/filament.js','/sceneview.js'].map(sceneSrc=>({dataset:{sceneSrc}})),
    head:{append(script){requests.push(script.src); queueMicrotask(()=>script.onload());}},
  };
  const SceneView = {async create(canvas) {
    live++; assert.ok(live <= 1, 'Only one renderer may be alive'); calls.push('create');
    return {setPixelRatio(){}, async loadModel(url){calls.push(url);}, dispose(){live--;calls.push('dispose');}};
  }};
  const listeners = {};
  const window = {addEventListener(type, cb) { (listeners[type] ||= []).push(cb); },
    removeEventListener(type, cb) { listeners[type] = (listeners[type] || []).filter(l => l !== cb); }};
  runInNewContext(boot, {window,document,SceneView,URL,location:{href:'https://example.test/'},console,...globals,
    navigator:{connection:{saveData:criterion==='saveData'}},matchMedia:query=>({matches:criterion!=='desktop' && query.includes(criterion)})});
  const click = i => {const button=slots[i].children.find(n=>n.tag==='button');assert.ok(button); assert.equal(button.textContent,'View in 3D');button.events.click();};
  return {gate:window.SVSceneGate,window,slots,requests,calls,click, live:()=>live, canvases:()=>elements.filter(e=>e.tag==='canvas'&&e.parentElement).length,
    scroll:()=>(listeners.scroll || []).forEach(cb=>cb())};
}
for (const criterion of ['max-width: 820px','pointer: coarse','prefers-reduced-motion: reduce','saveData']) {
  test(`${criterion}: poster and explicit gesture precede all engine requests`, async () => {
    const f=fixture(criterion), pending=f.gate.modelViewer('a','/ChronographWatch.glb');
    await tick(); assert.deepEqual(f.requests,[]); assert.equal(f.live(),0);
    assert.ok(f.slots[0].children.some(n=>n.tag==='img'));
    f.click(0); await pending;
    assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
  });
}
test('desktop gallery disposes the first scene before creating the next and can reopen a stopped scene', async () => {
  const f=fixture();
  const first=f.gate.modelViewer('a','/ChronographWatch.glb');
  const second=f.gate.modelViewer('b','/SunglassesKhronos.glb');
  await first;
  assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
  assert.deepEqual(f.calls,['create','/ChronographWatch.glb']);
  f.click(1); await second;
  assert.deepEqual(f.calls,['create','/ChronographWatch.glb','dispose','create','/SunglassesKhronos.glb']);
  assert.equal(f.canvases(),1);
  f.click(0); await tick(); await tick();
  assert.deepEqual(f.calls.slice(-3),['dispose','create','/ChronographWatch.glb']);
  assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
});

// IntersectionObserver stand-in: the test decides when a slot scrolls into view.
function viewport() {
  const observers = [];
  class IntersectionObserver {
    constructor(callback) { this.callback = callback; this.nodes = []; this.connected = true; observers.push(this); }
    observe(node) { this.nodes.push(node); }
    disconnect() { this.connected = false; }
  }
  const show = (node, isIntersecting = true) => observers.filter(o => o.connected && o.nodes.includes(node))
    .forEach(o => o.callback([{target: node, isIntersecting}]));
  // A manual clock: `elapse()` runs the timers that are due.
  let now = 0, timers = [];
  const setTimeout = (fn, ms) => { timers.push({fn, at: now + ms}); return timers.length; };
  const clearTimeout = id => { if (timers[id - 1]) timers[id - 1].fn = null; };
  const elapse = ms => { now += ms; timers.filter(t => t.fn && t.at <= now).forEach(t => { const fn = t.fn; t.fn = null; fn(); }); };
  return {IntersectionObserver, observers, show, elapse, globals: {IntersectionObserver, setTimeout, clearTimeout}};
}
test('desktop: a data-scene-in-view slot requests nothing until it is on screen and the scroll has settled', async () => {
  const view = viewport(), f = fixture('desktop', view.globals);
  f.slots[0].inView = true;
  const pending = f.gate.modelViewer('a', '/perseverance_rover.glb');
  await tick(); await tick();
  assert.deepEqual(f.requests, []); assert.equal(f.live(), 0); assert.deepEqual(f.calls, []);
  // While it waits, the slot says so, so the page can keep its still instead of a loading status.
  assert.ok(f.slots[0].classes.has('scene-waiting'));
  assert.equal(view.observers.length, 1); assert.deepEqual(view.observers[0].nodes, [f.slots[0]]);
  view.show(f.slots[0], false); view.elapse(1000); await tick();
  assert.deepEqual(f.requests, []);
  // On screen, but the page is still scrolling: the engine waits for the scroll to settle.
  view.show(f.slots[0]); view.elapse(250); f.scroll(); view.elapse(250); f.scroll(); view.elapse(250); await tick();
  assert.deepEqual(f.requests, []);
  // Scrolled past before it settled: still nothing.
  view.show(f.slots[0], false); view.elapse(1000); await tick();
  assert.deepEqual(f.requests, []);
  view.show(f.slots[0]); view.elapse(300); await pending;
  assert.deepEqual(f.requests, ['/filament.js', '/sceneview.js']);
  assert.deepEqual(f.calls, ['create', '/perseverance_rover.glb']);
  assert.equal(view.observers[0].connected, false);
  assert.ok(!f.slots[0].classes.has('scene-waiting'));
  // No button on desktop: the scene starts on its own once seen.
  assert.ok(!f.slots[0].children.some(n => n.tag === 'button'));
});
test('desktop: a scene opened by hand keeps the stage when the first one scrolls into view later', async () => {
  const view = viewport(), f = fixture('desktop', view.globals);
  f.slots[0].inView = true;
  const first = f.gate.modelViewer('a', '/perseverance_rover.glb');
  const second = f.gate.modelViewer('b', '/SunglassesKhronos.glb');
  await tick();
  f.click(1); await second;
  assert.deepEqual(f.calls, ['create', '/SunglassesKhronos.glb']);
  view.show(f.slots[0]); view.elapse(300); await tick(); await tick();
  assert.deepEqual(f.calls, ['create', '/SunglassesKhronos.glb']);
  f.click(0); await first;
  assert.deepEqual(f.calls, ['create', '/SunglassesKhronos.glb', 'dispose', 'create', '/perseverance_rover.glb']);
  assert.equal(f.live(), 1); assert.equal(f.canvases(), 1);
});
test('a .gltf is packed into one GLB after the gesture, so its buffers and textures load from its own host', async () => {
  const revoked = [];
  class PageURL extends URL { static revokeObjectURL(url) { revoked.push(url); } }
  const f = fixture('max-width: 820px', {URL: PageURL}), prepared = [];
  f.window.SVModelInput = {async prepare(url) { prepared.push(url); return 'blob:packed-' + prepared.length; }};
  const first = f.gate.modelViewer('a', 'https://models.example/duck/Duck.gltf?v=2');
  await tick(); assert.deepEqual(prepared, [], 'nothing is downloaded before the tap');
  f.click(0); await first;
  assert.deepEqual(prepared, ['https://models.example/duck/Duck.gltf?v=2']);
  assert.deepEqual(f.calls, ['create', 'blob:packed-1']);
  // The viewer has read the whole file once loadModel() resolves: the packed copy goes then.
  assert.deepEqual(revoked, ['blob:packed-1']);
  // A .glb goes to the viewer as it is; a relative .GLTF is packed from its full address.
  const second = f.gate.modelViewer('b', '/SunglassesKhronos.glb');
  await tick(); f.click(1); await second;
  assert.deepEqual(f.calls.slice(-3), ['dispose', 'create', '/SunglassesKhronos.glb']);
  assert.equal(prepared.length, 1);
  const relative = f.gate.modelViewer('a', 'models/Duck.GLTF');
  await tick(); f.click(0); await relative;
  assert.ok(prepared.includes('https://example.test/models/Duck.GLTF'), prepared.join());
  assert.match(f.calls.at(-1), /^blob:packed-\d$/);
  // A .gltf whose files cannot be fetched says so instead of leaving an empty frame.
  f.window.SVModelInput.prepare = async () => { throw new Error('The model host returned HTTP 404.'); };
  const broken = f.gate.modelViewer('a', 'https://models.example/missing.gltf');
  await tick(); f.click(0); await broken;
  assert.equal(f.slots[0].children.find(n => n.className === 'scene-error')?.textContent, 'The model could not load. Reload to try again.');
});
test('a failed model says so at once, then "File not found" only when a GET to the host answers 404 or 410', async () => {
  const asked = [], answer = [];
  const answers = {'https://models.example/gone.glb': 404, 'https://models.example/broken.glb': 200};
  const fetch = (url, options) => { asked.push([url, options.cache]); return new Promise(resolve => answer.push(() => resolve({status: answers[url], body: {cancel: () => Promise.resolve()}}))); };
  const failing = {async create() { return {setPixelRatio(){}, async loadModel() { throw new Error('parse'); }, dispose(){}}; }};
  for (const [url, text] of [
    ['https://models.example/gone.glb', 'File not found. The host answered HTTP 404: there is no file at this link.'],
    ['https://models.example/broken.glb', 'The model could not load. Reload to try again.'],
  ]) {
    const f = fixture('desktop', {SceneView: failing, fetch, console: {warn() {}}});
    await f.gate.modelViewer('a', url);
    assert.equal(f.slots[0].children.find(n => n.className === 'scene-error')?.textContent, 'The model could not load. Reload to try again.');
    answer.shift()(); await tick(); await tick();
    assert.equal(f.slots[0].children.find(n => n.className === 'scene-error')?.textContent, text, url);
  }
  // A GET, never a HEAD: a link signed for GET can refuse a HEAD.
  assert.deepEqual(asked, [['https://models.example/gone.glb', 'no-store'], ['https://models.example/broken.glb', 'no-store']]);
});
test('a host that never answers does not hold the queue, and a blob: model asks no host', async () => {
  const asked = [];
  const failing = {async create() { return {setPixelRatio(){}, async loadModel() { throw new Error('webgl'); }, dispose(){}}; }};
  for (const url of ['https://models.example/slow.glb', 'blob:https://example.test/1234']) {
    const f = fixture('desktop', {SceneView: failing, fetch: address => { asked.push(address); return new Promise(() => {}); }, console: {warn() {}}});
    await f.gate.modelViewer('a', url);
    assert.equal(f.slots[0].children.find(n => n.className === 'scene-error')?.textContent, 'The model could not load. Reload to try again.');
  }
  assert.deepEqual(asked, ['https://models.example/slow.glb']);
});
test('a page without model-input.js hands a .gltf to the viewer as it is', async () => {
  const f = fixture();
  await f.gate.modelViewer('a', 'https://models.example/Duck.gltf');
  assert.deepEqual(f.calls, ['create', 'https://models.example/Duck.gltf']);
  assert.ok(!f.slots[0].children.some(n => n.className === 'scene-error'));
});
test('desktop: a slot without data-scene-in-view (embed, preview, AI 3D) starts at once', async () => {
  const view = viewport(), f = fixture('desktop', view.globals);
  await f.gate.modelViewer('a', '/ChronographWatch.glb');
  assert.deepEqual(f.requests, ['/filament.js', '/sceneview.js']);
  assert.deepEqual(f.calls, ['create', '/ChronographWatch.glb']);
  assert.equal(view.observers.length, 0);
  assert.ok(!f.slots[0].classes.has('scene-waiting'));
});
test('web.html: the live demo goes through the gate that waits for the canvas to be seen', () => {
  const html = readFileSync('website-static/web.html', 'utf8');
  assert.match(html, /SVSceneGate\.modelViewer\('demoCanvas',/);
  assert.doesNotMatch(html, /data-scene-manual/);
  // Only the Web page asks to wait: an embed or preview the host page already shows starts at once.
  assert.match(html, /<div class="web-demo__canvas-wrap media" data-scene-in-view>\s*<div class="web-demo__loading" id="demoLoading">/);
  assert.deepEqual(pagesIn('website-static').filter(file => readFileSync(file, 'utf8').includes('data-scene-in-view')), ['website-static/web.html']);
  // Nothing loads while it waits, so the loading status gives way to the still.
  assert.match(readFileSync('website-static/assets/scene-gate.css', 'utf8'), /^\.scene-waiting>#demoLoading\{display:none\}$/m);
  // The engine URLs the home page and the web demo use, so the browser cache carries them
  // (the deploy gives them all the same ?v=, tools/prepare-site.py).
  assert.match(html, /data-scene-src="\/js\/filament\/filament\.js(?:\?v=\w+)?"/);
  assert.match(html, /data-scene-src="\/js\/sceneview\.js(?:\?v=\w+)?"/);
});

// A stronger contract than checking global names: page event attributes may only
// use `this` and its members. Free identifiers belong in lexical event listeners,
// where delaying scene startup cannot silently change their scope.
function unsafeHandlers(html) {
  const markup = (html.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, '').replace(/<!--[\s\S]*?-->/g, '').match(/<[A-Za-z][^>]*>/g) || []).join('\n');
  return [...markup.matchAll(/\bon[a-z]+\s*=\s*(?:(["'])([\s\S]*?)\1|([^\s>]+))/gi)]
    .filter(([, , quoted, unquoted]) => !/^this(?:\.[A-Za-z_$][\w$]*)+\((?:'[^']*'|"[^"]*")?\);?$/.test((quoted ?? unquoted).trim()));
}
function pagesIn(directory) {
  return require('node:fs').readdirSync(directory, {withFileTypes:true}).flatMap(entry => {
    const file = require('node:path').join(directory, entry.name);
    return entry.isDirectory() ? pagesIn(file) : file.endsWith('.html') ? [file] : [];
  });
}
test('every page: event attributes cannot call identifiers outside global scope', () => {
  const pages = pagesIn('website-static');
  assert.ok(pages.length >= 39);
  for (const file of pages) assert.deepEqual(unsafeHandlers(readFileSync(file, 'utf8')), [], file);
});
test('scope guard rejects the original Geometry handlers inside a deferred callback', () => {
  const html = `<button onclick="addUserShape()">Add</button><button onclick="loadScene(currentPreset)">Reset</button><script>SVSceneGate.run('c', () => { function addUserShape() {} function loadScene() {} let currentPreset; });</script>`;
  assert.equal(unsafeHandlers(html).length, 2);
  assert.equal(unsafeHandlers('<button onclick=addUserShape()>Add</button>').length, 1);
  assert.equal(unsafeHandlers(`<button onclick="this.nextElementSibling.classList.toggle('open')">Code</button>`).length, 0);
});
test('Geometry scene controls use the callback scope, including the current preset on Reset', () => {
  const html = readFileSync('website-static/geometry-demo.html', 'utf8');
  const wiring = html.slice(html.indexOf("document.querySelectorAll('[data-scene]')"), html.indexOf('// ── Camera orbit controls'));
  assert.ok(wiring.length > 0);
  const events = {}, calls = [];
  const presets = ['architecture','product','dataviz','landscape'].map(scene => ({dataset:{scene}, addEventListener(type, cb){events[scene] = cb;}}));
  const context = {document:{querySelectorAll:()=>presets, querySelector:selector=>({addEventListener(type, cb){events[selector] = cb;}})},
    addUserShape:()=>calls.push('add'), loadScene:name=>calls.push(name), currentPreset:'product'};
  runInNewContext(wiring, context);
  events.product(); events['.add-btn'](); events['.reset-btn']();
  context.currentPreset = 'landscape'; events['.reset-btn']();
  assert.deepEqual(calls, ['architecture','product','add','product','landscape']);
});
test('Scene Lab completion distinguishes failure, partial failure, skips, abort and success', () => {
  const html = readFileSync('website-static/scene-lab.html', 'utf8');
  assert.match(html, /\$\('status'\)\.textContent = summary\(stats\);/);
  const summary = html.match(/function summary\(stats\) \{[\s\S]*?\n    \}/)[0];
  const two = [{id:'a'}, {id:'b'}];
  const failures = (...ids) => ids.map(id => ({ id, error: 'HTTP 404' }));
  for (const [stats, expected] of [
    [{aborted:false,failed:failures('a','b','c','d','e','f'),models:[],skipped:[]},'Scene incomplete — 6 models failed'],
    [{aborted:false,failed:failures('c'),models:two,skipped:[]},'Scene incomplete — 1 model failed'],
    // loadScene() lists the environment and a scene-wide error with the failures: neither is a model.
    [{aborted:false,failed:failures('environment'),models:two,skipped:[]},'Scene incomplete — the environment failed'],
    [{aborted:false,failed:failures('c','scene'),models:two,skipped:[]},'Scene incomplete — 1 model failed, the scene stopped on an error'],
    [{aborted:true,failed:[],models:[],skipped:[]},'Aborted'],
    // A tier that leaves entries out says so: "Scene complete" alone read as the whole scene.
    [{aborted:false,failed:[],models:two,skipped:[{id:'c',reason:'optional'}]},'Scene complete — 2 of 3 models, 1 skipped on this tier'],
    [{aborted:false,failed:[],models:[],skipped:[{id:'a'},{id:'b'}]},'No model loaded — all 2 skipped on this tier'],
    [{aborted:false,failed:[],models:two,skipped:[]},'Scene complete']
  ]) assert.equal(runInNewContext(summary + '\nsummary(stats)', {stats}), expected);
});

test('AI previews retain their real poster on desktop until explicitly activated', async () => {
  const f=fixture();f.slots[0].manual=true;
  const pending=f.gate.modelViewer('a','/ChronographWatch.glb');
  await tick();assert.deepEqual(f.requests,[]);assert.equal(f.live(),0);
  assert.ok(f.slots[0].children.some(node=>node.tag==='img'));
  f.click(0);await pending;assert.equal(f.live(),1);
});
test('the page owns the wheel over a 3D view; Ctrl or ⌘ + wheel zooms; a page with nothing to scroll keeps the wheel', () => {
  // /web.html and /view put a view nearly as tall as the screen in a long page: the SDK's wheel zoom
  // (preventDefault on every turn) left the page stuck under it.
  class HTMLCanvasElement {}
  const listeners = {}, root = {scrollHeight: 4000};
  const document = {scrollingElement: root, documentElement: root,
    addEventListener(type, cb, options) { listeners[type] = {cb, options}; }};
  runInNewContext(boot, {window: {addEventListener() {}}, document, HTMLCanvasElement, innerHeight: 800,
    matchMedia: () => ({matches: false}), navigator: {}, console});
  assert.deepEqual({...listeners.wheel.options}, {capture: true, passive: true});
  const turn = mods => {
    const event = {ctrlKey: false, metaKey: false, target: new HTMLCanvasElement(), ...mods, stopped: false,
      stopPropagation() { this.stopped = true; }};
    listeners.wheel.cb(event);
    return event.stopped ? 'page scrolls' : 'view zooms';
  };
  assert.equal(turn({}), 'page scrolls');
  assert.equal(turn({ctrlKey: true}), 'view zooms');
  assert.equal(turn({metaKey: true}), 'view zooms');
  assert.equal(turn({target: {}}), 'view zooms', 'only a canvas is concerned');
  root.scrollHeight = 800;
  assert.equal(turn({}), 'view zooms', 'an embed or a full-frame viewer keeps wheel zoom');
  // The words on screen name the gesture.
  const page = file => readFileSync(`website-static/${file}`, 'utf8');
  for (const file of ['web.html', 'view.html', 'ai-3d.html', 'geometry-demo.html']) assert.doesNotMatch(page(file), /(?<!Ctrl \+ )\bscroll to zoom/i, file);
});
