const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {spawnSync} = require('node:child_process');
const root = path.resolve(process.env.SITE_ROOT || 'website-static');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const flush = () => new Promise(setImmediate);
function element(extra = {}) {
  const classes = new Set();
  return Object.assign({textContent:'', value:'', dataset:{}, listeners:{},
    addEventListener(type, cb, options) {this.listeners[type] = cb; (this.listenerOptions ||= {})[type] = options;},
    setAttribute(name, value) {this[name] = value;},
    classList:{add:name=>classes.add(name), remove:name=>classes.delete(name), contains:name=>classes.has(name)},
  }, extra);
}
test('release assembly resolves dependency and schema from VERSION_NAME and writes fallback JSON', () => {
  const dir = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'sceneview-version-test-'));
  try {
    fs.writeFileSync(path.join(dir,'index.html'), 'implementation("io.github.sceneview:sceneview:{{SCENEVIEW_VERSION}}") SDK EOL {{SCENEVIEW_EOL_VERSION}}; demo {{SCENEVIEW_APPLE_DEMO_VERSION}}');
    const result = spawnSync('python3',['tools/prepare-site.py','--source',dir,'--deprecation',path.join(process.env.SITE_ASSET_ROOT || '.', 'DEPRECATION.md')],{encoding:'utf8',env:{...process.env,GITHUB_STARS:'1312'}});
    assert.equal(result.status,0,result.stderr);
    const version = fs.readFileSync('gradle.properties','utf8').match(/^VERSION_NAME=(.+)$/m)[1];
    assert.equal(JSON.parse(fs.readFileSync(path.join(dir,'version.json'))).version,version);
    assert.ok(fs.readFileSync(path.join(dir,'index.html'),'utf8').includes(`sceneview:${version}`));
    assert.match(fs.readFileSync(path.join(dir,'index.html'),'utf8'), /SDK EOL 4\.68\.0; demo 4\.69\.7/);
    const workflow = fs.readFileSync(path.resolve(fs.realpathSync(__dirname), '../.github/workflows/docs.yml'),'utf8');
    assert.ok(workflow.indexOf('run: python3 tools/prepare-site.py') < workflow.indexOf('cp -r website-static/. site/'));
  } finally {fs.rmSync(dir,{recursive:true});}
});
async function dataFixture({count=2876,cached=null,fail=false,install=false}={}) {
  const star = element(), link = element({querySelector:()=>star}), copy = element();
  const dependency = install ? element({textContent:'implementation("io.github.sceneview:sceneview:{{SCENEVIEW_VERSION}}")',closest:()=>({querySelector:()=>copy})}) : null;
  const requests=[],storage=new Map(cached ? [['sceneview:stars',cached]] : []);
  vm.runInNewContext(read('assets/site-data.js'), {
    document:{addEventListener(){},querySelectorAll:selector=>selector==='[data-github]' ? [link] : [],querySelector:()=>dependency},
    sessionStorage:{getItem:key=>storage.get(key),setItem:(k,v)=>storage.set(k,v)},AbortSignal,Intl,
    fetch:async url=>{requests.push(url); if(fail) throw Error('offline');return {ok:true,json:async()=>url==='/version.json' ? {version:'9.8.7'} : {stargazers_count:count}};}
  });
  await flush(); return {star,link,requests,storage,dependency,copy};
}
test('public pages link to GitHub without quota-limited client requests', () => {
  assert.doesNotMatch(read('assets/site-data.js'), /api\.github\.com/);
  assert.match(read('index.html'), /data-github href="https:\/\/github.com\/sceneview\/sceneview"/);
});
test('an unresolved install placeholder uses version.json before enabling Copy', async () => {
  const f=await dataFixture({install:true}); assert.match(f.dependency.textContent,/sceneview:9.8.7/); assert.equal(f.copy.disabled,false);
  const failure=await dataFixture({install:true,fail:true}); assert.equal(failure.copy.disabled,true); assert.doesNotMatch(failure.dependency.textContent,/\{\{/);
});
async function homeFixture({constrained=false}={}) {
  const canvas=element({clientWidth:600,clientHeight:480}),poster=element();
  const slot=element({querySelector:selector=>selector==='canvas'?canvas:poster});
  const choice=element({value:'CarConcept'}),slider=element({value:'1'}),code=element(),output=element(),status=element();
  const nodes={'home-demo':slot,'home-model':choice,'home-scale':slider,'home-scene-code':code,'home-scale-value':output,'home-scene-status':status};
  let enter, consent, loads=0, engine=0;
  const transforms=[], removed=[], handles=[],events={};
  const viewer={setPixelRatio(){},setCameraOrbit(){},dispose(){this.disposed=true;},
    async addModel(url){const handle={url,boundingBox:{min:[-2,0,-1],max:[2,2,1]},ready:Promise.resolve(),setTransform:t=>transforms.push(t),remove(){removed.push(url);}};handles.push(handle);return handle;}
  };
  vm.runInNewContext(read('assets/home-demo.js'),{
    document:{getElementById:id=>nodes[id]},window:{addEventListener:(name,cb)=>events[name]=cb},
    SVSceneGate:{still:()=>constrained,wait:()=>constrained?new Promise(r=>consent=r):Promise.resolve(),load:async()=>loads++},
    SceneView:{create:async()=>{engine++;return viewer;}},
    IntersectionObserver:class{constructor(cb){enter=cb;}observe(){}disconnect(){}}, ResizeObserver:class{observe(){}disconnect(){}}
  });
  await flush();return {canvas,poster,slot,choice,slider,code,output,status,transforms,removed,handles,events,viewer,
    enter:async()=>{enter([{isIntersecting:true}]);await flush();},consent:async()=>{consent();await flush();},get loads(){return loads;},get engine(){return engine;}};
}
test('desktop scene waits for intersection; mobile scene waits for an explicit gesture', async () => {
  const desktop=await homeFixture();assert.equal(desktop.loads,0);await desktop.enter();assert.equal(desktop.engine,1);
  const mobile=await homeFixture({constrained:true});assert.equal(mobile.loads,0);assert.equal(mobile.engine,0);await mobile.consent();assert.equal(mobile.engine,1);
});
test('home canvas wheel capture leaves native page scrolling available', async () => {
  const f = await homeFixture();
  await f.enter();
  assert.equal(f.slot.listenerOptions.wheel.capture, true);
  assert.equal(f.slot.listenerOptions.wheel.passive, true);
  let stopped = false, prevented = false, canvasCalls = 0;
  f.canvas.addEventListener('wheel', event => {canvasCalls++; event.preventDefault();});
  const event = {target:f.canvas, stopPropagation(){stopped = true;}, preventDefault(){prevented = true;}};
  // Dispatch capture on the ancestor before the SDK's target listener.
  f.slot.listeners.wheel(event);
  if (!stopped) f.canvas.listeners.wheel(event);
  assert.equal(canvasCalls, 0);
  assert.equal(prevented, false);
});
test('model and scale changes update actual transforms and copyable Compose code; disposal removes the viewer', async () => {
  const f=await homeFixture();await f.enter();
  assert.equal(f.transforms.at(-1).scale,.25);
  f.slider.value='1.4';f.slider.listeners.input();assert.equal(f.transforms.at(-1).scale,.35);assert.match(f.code.textContent,/scaleToUnits = 1.4f/);
  f.choice.value='SunglassesKhronos';f.choice.listeners.change();await flush();assert.match(f.code.textContent,/models\/SunglassesKhronos.glb/);
  assert.match(f.handles.at(-1).url,/SunglassesKhronos.glb$/);assert.equal(f.removed.length,1);assert.match(f.poster.src,/SunglassesKhronos.webp$/);
  f.events.pagehide();assert.equal(f.viewer.disposed,true);
});
test('SDK controls change orbit for mouse drag and a horizontal touch gesture', () => {
  const source=read('js/sceneview.js');const match=source.match(/    _setupControls\(\) \{([\s\S]*?)\n    \}\n/);assert.ok(match);
  const setup=vm.runInNewContext(`(function(){${match[1]} })`,{setTimeout,clearTimeout,window:{getComputedStyle:()=>({touchAction:'pan-y'})},getComputedStyle:()=>({touchAction:'pan-y'})});
  const handlers={},viewer={_canvas:{style:{touchAction:'pan-y'}},_angle:0,_orbitHeight:0,_dragHeightScale:1,_wantsAutoRotate:false,
    _finishReveal(){},requestRender(){},_addListener:(target,name,cb)=>handlers[name]=cb};
  setup.call(viewer);
  handlers.mousedown({clientX:100,clientY:100});handlers.mousemove({clientX:150,clientY:100});assert.equal(viewer._angle,-.25);handlers.mouseup({});
  handlers.touchstart({touches:[{clientX:100,clientY:100}]});
  handlers.touchmove({touches:[{clientX:120,clientY:100}],cancelable:true,preventDefault(){}});
  handlers.touchmove({touches:[{clientX:150,clientY:100}],cancelable:true,preventDefault(){}});
  assert.ok(viewer._angle < -.25);
});
test('viewer coherence: real controls, orbit limits, home updates, compat mouse guard, wrap and 60/120Hz inertia', () => {
  const source = read('js/sceneview.js');
  const extract = (sig) => {
    const idx = source.indexOf(sig);
    assert.ok(idx !== -1, `Missing ${sig}`);
    const bodyStart = source.indexOf('{', idx);
    let depth = 0, i = bodyStart;
    for (; i < source.length; i++) {
      if (source[i] === '{') depth++;
      else if (source[i] === '}' && --depth === 0) break;
    }
    return source.slice(bodyStart + 1, i);
  };
  let now = 1000, autoTimerScheduled = false;
  const ctx = {
    Math, Number, Array, Object, Boolean, Infinity,
    _STUDIO_FOV: 30,
    _prefersReducedMotion: () => false,
    Date: { now: () => now },
    performance: { now: () => now },
    setTimeout: () => { autoTimerScheduled = true; return 1; },
    clearTimeout: () => {},
    window: { getComputedStyle: () => ({ touchAction: 'none' }), matchMedia: () => ({ matches: false }) },
    getComputedStyle: () => ({ touchAction: 'none' })
  };
  const fn = (sig, args) => vm.runInNewContext(`(function(${args}){${extract(sig)}})`, ctx);
  const setupControls = fn('    _setupControls() {', '');
  const setOrbitLimits = fn('    setOrbitLimits(limits) {', 'limits');
  const clampOrbit = fn('    _clampOrbit() {', '');
  const frameBox = fn('    _frameBox(bbox, fill) {', 'bbox, fill');
  const studioFrame = fn('    _studioFrame(withReveal) {', 'withReveal');
  const startCameraAnim = fn('    _startCameraAnim(goal, durationMs) {', 'goal, durationMs');
  const toggleDoubleTapZoom = fn('    _toggleDoubleTapZoom() {', '');

  const handlers = {};
  const makeViewer = () => ({
    _canvas: { style: { touchAction: 'none' }, clientWidth: 800, clientHeight: 600 },
    _angle: 0.5, _orbitHeight: 0.5, _orbitRadius: 4, _orbitTarget: [0, 0, 0],
    _minRadius: 0.5, _maxRadius: 20, _fov: 45, _dampingFactor: 0.95,
    _dragHeightScale: 1, _autoRotate: true, _wantsAutoRotate: true,
    _studioClampLimits() {}, _applyProjection() {},
    _finishReveal() {}, requestRender() { return this; },
    setOrbitLimits, _clampOrbit: clampOrbit, _frameBox: frameBox, _studioFrame: studioFrame,
    _startCameraAnim: startCameraAnim, _toggleDoubleTapZoom: toggleDoubleTapZoom,
    _addListener: (_t, name, cb) => { handlers[name] = cb; }
  });

  // 1. P1: _clampOrbit respects null limits and defaults undefined to ±85° (71.6° is not clipped)
  const v = makeViewer();
  v._orbitRadius = 1;
  v._orbitHeight = Math.tan((71.6 * Math.PI) / 180); // ~3.006 -> 71.6°
  v._clampOrbit();
  assert.ok(Math.abs(v._orbitHeight - Math.tan((71.6 * Math.PI) / 180)) < 1e-6);
  v.setOrbitLimits({ minHeight: null, maxHeight: null });
  v._orbitHeight = 2.228;
  v._orbitRadius = 0.5;
  v._clampOrbit();
  assert.equal(v._orbitHeight, 2.228);

  // 2. P1: _studioFrame & _frameBox always refresh _homeOrbit even after _userInteracted
  v._userInteracted = true;
  v._studioLayout = { target: [0, 1, 0], radius: 3.17, height: 1.2, L: 2, hx: 0.5, hz: 0.5, distance: 3.17 };
  v._studioFrame(true);
  assert.equal(v._homeOrbit.radius, 3.17);
  v._toggleDoubleTapZoom();
  assert.ok(v._cameraAnim && Math.abs(v._cameraAnim.to.radius - 3.17 * 0.5) < 0.01);
  // Simulate animation finish + model switch via _frameBox
  v._orbitRadius = v._cameraAnim.to.radius; v._cameraAnim = null;
  v._frameBox({ min: [-2, -2, -2], max: [2, 2, 2] }, 0.7);
  assert.ok(Math.abs(v._homeOrbit.radius - v._orbitRadius) < 1e-6);

  // 3. P1 & P2: Touch double-tap is NOT cancelled by compat mousedown or delayed dblclick; wraps >2pi angle
  const vt = makeViewer();
  setupControls.call(vt);
  vt._angle = 10 * Math.PI + 0.4; // after 5 full auto-rotations
  vt._homeOrbit = { target: [0, 0, 0], radius: 4, height: 0.5, angle: 0.4 };
  // Touch double-tap
  let prevented = false;
  now = 1000;
  handlers.touchstart({ touches: [{ clientX: 50, clientY: 50 }] });
  handlers.touchend({ touches: [], cancelable: true, preventDefault() { prevented = true; } });
  now = 1150;
  handlers.touchstart({ touches: [{ clientX: 52, clientY: 50 }] });
  handlers.touchend({ touches: [], cancelable: true, preventDefault() { prevented = true; } });
  assert.equal(prevented, true);
  assert.ok(vt._cameraAnim, 'touch double-tap started animation');
  const firstAnim = vt._cameraAnim;
  // Immediate compatibility mousedown + dblclick from mobile WebView must be ignored (<550ms)
  now = 1180;
  handlers.mousedown({ clientX: 52, clientY: 50 });
  handlers.mouseup({});
  handlers.dblclick({ preventDefault() {} });
  assert.equal(vt._cameraAnim, firstAnim, 'compat mousedown/dblclick did not cancel zoom');
  assert.equal(vt._autoRotate, false);
  assert.equal(autoTimerScheduled, false);

  // Return animation wraps shortest angular path into [-pi, pi]
  vt._orbitRadius = 2; vt._cameraAnim = null;
  vt._toggleDoubleTapZoom();
  const deltaAngle = Math.abs(vt._cameraAnim.to.angle - vt._cameraAnim.from.angle);
  assert.ok(deltaAngle <= Math.PI + 1e-6, `wrapped delta ${deltaAngle} <= pi`);

  // 4. P2: 60Hz vs 120Hz inertia coast yields matching distance
  function simulateCoast(stepMs, dragPxPerSec, steps) {
    const sv = makeViewer();
    setupControls.call(sv);
    now = 1000;
    handlers.mousedown({ clientX: 0, clientY: 0 });
    for (let i = 1; i <= steps; i++) {
      now += stepMs;
      handlers.mousemove({ clientX: dragPxPerSec * (now - 1000) / 1000, clientY: 0 });
    }
    const beforeCoast = sv._angle;
    handlers.mouseup({});
    const dt = stepMs / 1000;
    for (let t = 0; t < 1.5; t += dt) {
      const damp = Math.pow(sv._dampingFactor, dt * 60);
      sv._angle += sv._velocityAngle * dt;
      sv._velocityAngle *= damp;
    }
    return Math.abs(sv._angle - beforeCoast);
  }
  const coast60 = simulateCoast(1000 / 60, 300, 12);
  const coast120 = simulateCoast(1000 / 120, 300, 24);
  assert.ok(coast60 > 0.05 && Math.abs(coast60 - coast120) / coast60 < 0.05, `60Hz ${coast60} vs 120Hz ${coast120}`);

  // 5. Two-finger pinch-to-zoom
  const vp = makeViewer();
  setupControls.call(vp);
  handlers.touchstart({ touches: [{ clientX: 0, clientY: 0 }, { clientX: 100, clientY: 0 }] });
  handlers.touchmove({ touches: [{ clientX: 0, clientY: 0 }, { clientX: 200, clientY: 0 }], cancelable: true, preventDefault() {} });
  assert.equal(vp._orbitRadius, 2);
  handlers.touchend({ touches: [] });

  // 6. Real spatial.js fit source preserves zoom ratio on resize and resets angle on Reset view
  const spatialSource = read('assets/spatial.js');
  assert.match(spatialSource, /zoomRatio = \(!reset && !resetAngle && hasFittedOnce && lastBaseRadius > 0/);
  assert.match(spatialSource, /addEventListener\('click', \(\) => \{ userHasInteracted = false; fit\(true, \{ resetAngle: true \}\); \}\)/);
});
test('home media and main-page static content satisfy the visitor contract', () => {
  for(const file of ['index.html','playground.html','docs.html','production.html','sponsors.html']) assert.doesNotMatch(read(file), /Shopify|Thomas Gorisse|pricing|1,300|500\+/i);
  const home=read('index.html'); assert.equal((home.match(/<canvas\b/g)||[]).length,1);
  assert.doesNotMatch(home,/data-universe|Move the car|Walk round it|Each set downloads|Will it fit on the|Sceneform stopped|apps.apple.com/);
  assert.match(home,/href="\/view.html"/);assert.match(home,/href="\/docs\/comparison\/"/);
  assert.doesNotMatch(home, /<video\b|60\s*fps|scan-terrace|scan-kitchen/i);
  assert.match(home, /car-graphite-34\.webp" width="1500" height="1200"/);
  assert.doesNotMatch(home, /armchair|android-ar-placement/i);
  assert.match(home, /google-play-badge-trimmed\.png/);
  const hero=home.slice(home.indexOf('<section class="section sdk-intro">'),home.indexOf('id="code"'));
  assert.doesNotMatch(hero, /data-install|Android <b>Stable/);
  assert.match(hero, /Android Stable · Apache 2\.0 · Filament \+ ARCore/);
  assert.match(hero, /class="sdk-android-bar">[\s\S]*?Try 3D and AR on Android[\s\S]*?href="https:\/\/play\.google\.com\/store\/apps\/details\?id=io\.github\.sceneview\.demo">Play Store/);
  assert.ok(hero.indexOf('sdk-hero-caption') > hero.indexOf('class="actions"'));
  assert.match(home, /Filament PBR · glTF 2\.0 · Apache 2\.0/);
  assert.doesNotMatch(home, /Cropped from its Google Play listing capture/);
});

test('showcase pages exclude retired seating models', () => {
  // credits.html is generated from assets/catalog.json and lists every hosted file: it is a
  // licence record, not a showcase, so it is checked by generate-credits.py --check instead.
  for (const file of ['index.html', 'ai-3d.html']) {
    assert.doesNotMatch(read(file), /Sheen Chair|SheenChair|Aiden/i, file);
  }
  const home = read('index.html');
  assert.match(home, /models\/CarConcept\.glb/);
  for (const name of ['CarConcept', 'SunglassesKhronos', 'MaterialsVariantsShoe']) {
    assert.ok(home.includes(`value="${name}"`));
  }
  const featured = read('view.html').split('id="vp-featured"')[1].split('</section>')[0];
  assert.doesNotMatch(featured, /chair|sofa|aiden|wishbone/i);
  assert.ok(featured.indexOf('CarConcept') < featured.indexOf('SunglassesKhronos'));
  for (const file of ['assets/world.js', 'scene-lab.html']) {
    assert.doesNotMatch(read(file), /SheenChair|VelvetSofa|rivet_|Fox\.glb/);
    assert.match(read(file), /CarConcept-graphite\.glb/);
  }
});


test('hero A presents two Android screens, honest AR labelling and render-based variants', () => {
  const hero = read('index.html').split('<section class="section sdk-intro">')[1].split('<section class="section" id="code">')[0];
  assert.equal((hero.match(/<article class="sdk-phone /g) || []).length, 2);
  assert.match(hero, /sdk-catalogue/);
  assert.match(hero, /sdk-ar-phone/);
  assert.match(hero, /Scale · 1:1<\/span><span>Montage/);
  assert.match(hero, /Let people choose a finish, then place the model in their space without leaving your app/);
  for (const finish of ['graphite', 'pearl']) {
    assert.match(hero, new RegExp(`<button[^>]*data-finish="${finish}"[^>]*><img src="/assets/home/car-${finish}-34\\.webp"`));
    assert.ok(fs.statSync(path.join(root, `assets/home/car-${finish}-34.webp`)).size < 120000);
  }
  for (const finish of ['graphite', 'pearl']) {
    assert.ok(fs.statSync(path.join(root, `assets/home/ar-scene-${finish}.webp`)).size < 120000);
    assert.match(hero, new RegExp(`data-ar-image="${finish}" src="/assets/home/ar-scene-${finish}\\.webp"`));
  }
  assert.doesNotMatch(hero, /ar-scene\.webp/);
  const ar = hero.split('<div class="sdk-ar-content">')[1];
  assert.match(ar, /sdk-finishes sdk-ar-finishes/);
  assert.equal((ar.match(/data-finish="(?:graphite|pearl)"/g) || []).length, 2);
  assert.match(ar, /<span>Montage<\/span>/);
  assert.match(read('index.html'), /rel="preload" href="\/assets\/home\/car-graphite-34.webp" as="image"/);
  assert.doesNotMatch(hero, /<canvas|<video|<iframe/);
});

function journeyFixture({mobile = false, reduced = false, native = false} = {}) {
  const make = extra => element({style:{removeProperty(){},setProperty(){}}, ...extra});
  const buttons = ['graphite', 'pearl', 'graphite', 'pearl', 'graphite', 'pearl'].map(finish => make({dataset:{finish}}));
  const cars = buttons.slice(0, 2).map(b => make({dataset:{car:b.dataset.finish},getBoundingClientRect:()=>({x:0,y:0,width:200,height:200})}));
  const animations = [];
  const scenes = [false, true].map(isMobile => {
    const images = ['graphite', 'pearl'].map(finish => make({dataset:{arImage:finish}, animate(frames, options) {
      const animation = {frames, options, cancelled:false,cancel(){this.cancelled=true;}};
      animations.push(animation); return animation;
    }}));
    const light = make({animate:images[0].animate});
    return make({images,querySelectorAll:()=>images,querySelector:selector=>selector.includes('data-ar-image') ? images.find(img=>selector.includes(img.dataset.arImage)) : light,getBoundingClientRect:()=>({x:0,y:0,width:200,height:200})});
  });
  const code = make(), label = make(), status = make(), name = make(), open = make(), back = make();
  const mobileScreen = make({hidden:true,append(){},querySelector:()=>back});
  const nodes = {'.sdk-phones':make(),'.sdk-mobile-ar':mobileScreen,'.sdk-ar-content':{cloneNode:()=>({})},
    '[data-journey-code]':code,'[data-journey-label]':label,'.sdk-journey-status':status,'[data-finish-name]':name,
    '[data-open-ar]':open,'.sdk-mobile-ar [data-back-catalogue]':back,
    '.sdk-mobile-ar .sdk-ar-scene':scenes[1],'.sdk-ar-phone .sdk-ar-scene':scenes[0]};
  cars.forEach(car => nodes[`[data-car="${car.dataset.car}"]`] = car);
  const journey = make({dataset:{mode:'catalogue',finish:'graphite'},querySelector:s=>nodes[s],querySelectorAll:s=>({'[data-finish]':buttons,'[data-car]':cars,'[data-open-ar]':[open],'[data-back-catalogue]':[back],'[data-finish-name]':[name],'.sdk-ar-scene':scenes})[s] || []});
  let scheduled, nativeCalls = 0;
  const media = new Map();
  const document = {readyState:'complete',hidden:false,activeElement:null,documentElement:{style:{}},addEventListener(){},querySelector:()=>journey,querySelectorAll:()=>[]};
  if (native) document.startViewTransition = update => {nativeCalls++;update();return {ready:Promise.resolve(),finished:Promise.resolve()};};
  vm.runInNewContext(read('assets/home-journey.js'), {
    document,window:{addEventListener(){}},
    matchMedia:q=>{const m={matches:q.includes('reduced-motion')?reduced:q.includes('max-width')?mobile:!mobile,addEventListener(){}};media.set(q,m);return m;},
    setTimeout:cb=>{scheduled=()=>{scheduled=null;return cb();};return 1;},clearTimeout:()=>{scheduled=null;}
  });
  return {journey,buttons,cars,code,label,status,name,open,back,mobileScreen,media,
    scenes,animations,get scheduled(){return scheduled;},get nativeCalls(){return nativeCalls;}};
}
test('finish selection crossfades the catalogue and announces the actual selected render', () => {
  const f = journeyFixture();
  f.buttons[1].listeners.click();
  assert.equal(f.journey.dataset.finish, 'pearl');
  assert.equal(f.buttons[1]['aria-pressed'], 'true');
  assert.equal(f.buttons[0]['aria-pressed'], 'false');
  assert.equal(f.cars[1]['aria-hidden'], 'false');
  assert.equal(f.name.textContent, 'Pearl');
  assert.equal(f.scheduled, null);
});
test('mobile changes screens on tap and returns to catalogue with matching Compose code', async () => {
  const f = journeyFixture({mobile:true});
  assert.equal(f.scheduled, undefined);
  await f.open.listeners.click();
  assert.equal(f.journey.dataset.mode, 'ar');
  assert.equal(f.mobileScreen.hidden, false);
  assert.equal(f.code.textContent, 'ARSceneView { AnchorNode(anchor) { ModelNode(modelInstance = graphiteCar) } }');
  assert.match(f.status.textContent, /Montage|montage/);
  await f.back.listeners.click();
  assert.equal(f.mobileScreen.hidden, true);
  assert.match(f.code.textContent, /^SceneView/);
});
test('desktop autoplays once; reduced motion uses static screens even with native transitions', async () => {
  const desktop = journeyFixture({native:true});
  await desktop.scheduled();await flush();
  assert.equal(desktop.journey.dataset.mode, 'ar');
  assert.equal(desktop.nativeCalls, 1);
  assert.equal(typeof desktop.scheduled, 'function');
  desktop.scheduled();
  assert.equal(desktop.journey.dataset.finish, 'pearl');
  assert.match(desktop.code.textContent, /modelInstance = pearlCar/);
  desktop.scheduled();
  assert.equal(desktop.journey.dataset.finish, 'graphite');
  assert.equal(desktop.scheduled, null);
  const reduced = journeyFixture({reduced:true,native:true});
  assert.equal(reduced.scheduled, undefined);
  await reduced.open.listeners.click();await flush();
  assert.equal(reduced.journey.dataset.mode, 'ar');
  assert.equal(reduced.nativeCalls, 0);
  assert.match(read('assets/v2.css'), /transition:opacity 250ms linear/);
  assert.match(read('assets/v2.css'), /sdk-mobile-ar:not\(\[hidden\]\)\{display:block/);
});

test('AR and catalogue share finish controls, aligned reveals and AR Compose state', async () => {
  const f = journeyFixture({mobile:true});
  await f.open.listeners.click();
  f.buttons[5].listeners.click();
  assert.equal(f.journey.dataset.finish, 'pearl');
  for (const button of f.buttons) assert.equal(button['aria-pressed'], String(button.dataset.finish === 'pearl'));
  for (const scene of f.scenes) {
    assert.equal(scene.images[1]['aria-hidden'], 'false');
    assert.equal(scene.images[1].style.zIndex, '1');
  }
  assert.match(f.code.textContent, /ARSceneView.*modelInstance = pearlCar/);
  assert.match(f.status.textContent, /montage · Pearl/);
  assert.equal(f.animations.length, 4);
  assert.equal(f.animations[0].options.duration, 600);
  f.buttons[0].listeners.click();
  assert.ok(f.animations.slice(0,4).every(animation => animation.cancelled));
  assert.match(f.code.textContent, /modelInstance = graphiteCar/);
});
test('reduced motion changes material immediately; manual selection cancels autoplay', () => {
  const reduced = journeyFixture({reduced:true});
  reduced.buttons[3].listeners.click();
  assert.equal(reduced.journey.dataset.finish, 'pearl');
  assert.equal(reduced.animations.length, 0);
  const desktop = journeyFixture();
  desktop.buttons[1].listeners.click();
  assert.equal(desktop.scheduled, null);
});

test('native entry after choosing Pearl transitions the selected AR render', async () => {
  const f = journeyFixture({native:true});
  f.buttons[1].listeners.click();
  await f.open.listeners.click();
  assert.equal(f.nativeCalls, 1);
  assert.match(f.code.textContent, /ARSceneView.*pearlCar/);
  assert.equal(f.scenes[0].images[1].style.viewTransitionName, '');
});
