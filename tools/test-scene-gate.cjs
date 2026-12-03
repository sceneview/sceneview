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
    const f=fixture(criterion), pending=f.gate.modelViewer('a','/ToyCar.glb');
    await tick(); assert.deepEqual(f.requests,[]); assert.equal(f.live(),0);
    assert.ok(f.slots[0].children.some(n=>n.tag==='img'));
    f.click(0); await pending;
    assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
  });
}
test('desktop gallery disposes the first scene before creating the next and can reopen a stopped scene', async () => {
  const f=fixture();
  const first=f.gate.modelViewer('a','/ToyCar.glb');
  const second=f.gate.modelViewer('b','/Fox.glb');
  await first;
  assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
  assert.deepEqual(f.calls,['create','/ToyCar.glb']);
  f.click(1); await second;
  assert.deepEqual(f.calls,['create','/ToyCar.glb','dispose','create','/Fox.glb']);
  assert.equal(f.canvases(),1);
  f.click(0); await tick(); await tick();
  assert.deepEqual(f.calls.slice(-3),['dispose','create','/ToyCar.glb']);
  assert.equal(f.live(),1); assert.equal(f.canvases(),1); assert.equal(f.requests.length,2);
});
