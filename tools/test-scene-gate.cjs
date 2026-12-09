const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {runInNewContext} = require('node:vm');
const boot = readFileSync('website-static/assets/scene-gate.js', 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));
function fixture(criterion = 'desktop') {
  const requests = [], calls = [], elements = []; let live = 0;
  function element(tag = 'div') {
    const node = {tag, children:[], events:{}, parentElement:null, className:'',
      classList:{add(){},remove(){}},
      hasAttribute(name){return name === 'data-scene-manual' && !!node.manual;},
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
  const window = {};
  runInNewContext(boot, {window,document,SceneView,URL,location:{href:'https://example.test/'},console,
    navigator:{connection:{saveData:criterion==='saveData'}},matchMedia:query=>({matches:criterion!=='desktop' && query.includes(criterion)})});
  const click = i => {const button=slots[i].children.find(n=>n.tag==='button');assert.ok(button); assert.equal(button.textContent,'View in 3D');button.events.click();};
  return {gate:window.SVSceneGate,slots,requests,calls,click, live:()=>live, canvases:()=>elements.filter(e=>e.tag==='canvas'&&e.parentElement).length};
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
test('Scene Lab completion distinguishes failure, partial failure, abort and success', () => {
  const html = readFileSync('website-static/scene-lab.html', 'utf8');
  const expression = html.match(/\$\('status'\)\.textContent = (stats\.aborted[^;]+);/)[1];
  for (const [stats, expected] of [
    [{aborted:false,failed:[1,2,3,4,5,6]},'Scene incomplete — 6 models failed'],
    [{aborted:false,failed:[1]},'Scene incomplete — 1 models failed'],
    [{aborted:true,failed:[]},'Aborted'],
    [{aborted:false,failed:[]},'Scene complete']
  ]) assert.equal(runInNewContext(expression, {stats}), expected);
});

test('AI previews retain their real poster on desktop until explicitly activated', async () => {
  const f=fixture();f.slots[0].manual=true;
  const pending=f.gate.modelViewer('a','/ChronographWatch.glb');
  await tick();assert.deepEqual(f.requests,[]);assert.equal(f.live(),0);
  assert.ok(f.slots[0].children.some(node=>node.tag==='img'));
  f.click(0);await pending;assert.equal(f.live(),1);
});
