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
    const assetRoot = process.env.SITE_ASSET_ROOT || '.';
    fs.writeFileSync(path.join(dir,'index.html'), 'implementation("io.github.sceneview:sceneview:{{SCENEVIEW_VERSION}}") SDK EOL {{SCENEVIEW_EOL_VERSION}}; demo {{SCENEVIEW_APPLE_DEMO_VERSION}}; filament@{{FILAMENT_WEB_VERSION}}');
    const result = spawnSync('python3',['tools/prepare-site.py','--source',dir,'--deprecation',path.join(assetRoot, 'DEPRECATION.md'),'--versions-toml',path.join(assetRoot, 'gradle/libs.versions.toml')],{encoding:'utf8',env:{...process.env,GITHUB_STARS:'1312'}});
    assert.equal(result.status,0,result.stderr);
    const version = fs.readFileSync('gradle.properties','utf8').match(/^VERSION_NAME=(.+)$/m)[1];
    const filamentWeb = fs.readFileSync(path.join(assetRoot, 'gradle/libs.versions.toml'),'utf8').match(/^filamentWeb\s*=\s*"([^"]+)"/m)[1];
    assert.equal(JSON.parse(fs.readFileSync(path.join(dir,'version.json'))).version,version);
    const html = fs.readFileSync(path.join(dir,'index.html'),'utf8');
    assert.ok(html.includes(`sceneview:${version}`));
    assert.ok(html.includes(`filament@${filamentWeb}`));
    assert.match(html, /SDK EOL 4\.68\.0; demo 4\.69\.10/);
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
// The page's own snippet, decoded: home-demo.js rewrites the model name and the scale in it.
const homeSceneCode = () => read('index.html').split('id="home-scene-code">')[1].split('</code>')[0].replaceAll('&gt;', '>');
async function homeFixture({constrained=false,reducedMotion=false}={}) {
  const canvas=element({clientWidth:600,clientHeight:480}),poster=element();
  const slot=element({querySelector:selector=>selector==='canvas'?canvas:poster});
  const choice=element({value:'perseverance_rover'}),slider=element({value:'1'}),code=element({textContent:homeSceneCode()}),output=element(),status=element();
  const nodes={'home-demo':slot,'home-model':choice,'home-scale':slider,'home-scene-code':code,'home-scale-value':output,'home-scene-status':status};
  let enter, consent, loads=0, engine=0;
  const transforms=[], removed=[], handles=[],events={};
  const viewer={setPixelRatio(){},setCameraOrbit(){},setOrbitLimits(){},dispose(){this.disposed=true;},
    async addModel(url,options){const handle={url,options,boundingBox:{min:[-2,0,-1],max:[2,2,1]},ready:Promise.resolve(),setTransform:t=>transforms.push(t),remove(){removed.push(url);}};handles.push(handle);return handle;}
  };
  vm.runInNewContext(read('assets/home-demo.js'),{
    document:{getElementById:id=>nodes[id]},window:{addEventListener:(name,cb)=>events[name]=cb},
    matchMedia:query=>({matches:query.includes('reduced-motion')&&reducedMotion}),
    SVSceneGate:{still:()=>constrained,wait:(target,force)=>constrained||force?new Promise(r=>consent=r):Promise.resolve(),load:async()=>loads++},
    SceneView:{create:async()=>{engine++;return viewer;}},
    IntersectionObserver:class{constructor(cb){enter=cb;}observe(){}disconnect(){}}, ResizeObserver:class{observe(){}disconnect(){}}
  });
  await flush();return {canvas,poster,slot,choice,slider,code,output,status,transforms,removed,handles,events,viewer,
    enter:async()=>{enter([{isIntersecting:true}]);await flush();},consent:async()=>{consent();await flush();},get loads(){return loads;},get engine(){return engine;}};
}
test('the home scene loads nothing before View in 3D, on desktop as on a phone', async () => {
  // Desktop: scrolling to the slot only puts up the button; the engine and the model wait for the click.
  const desktop=await homeFixture();assert.equal(desktop.loads,0);await desktop.enter();
  assert.equal(desktop.loads,0);assert.equal(desktop.engine,0);assert.equal(desktop.handles.length,0);
  await desktop.consent();assert.equal(desktop.loads,1);assert.equal(desktop.engine,1);assert.equal(desktop.handles.length,1);
  const mobile=await homeFixture({constrained:true});assert.equal(mobile.loads,0);assert.equal(mobile.engine,0);await mobile.consent();assert.equal(mobile.engine,1);
});
test('a chip picked before View in 3D swaps the poster and downloads nothing', async () => {
  const f=await homeFixture();await f.enter();
  f.choice.value='triceratops_skeleton';f.choice.listeners.change();await flush();
  assert.match(f.poster.src,/posters\/code-triceratops_skeleton\.webp$/);assert.match(f.code.textContent,/\/models\/platforms\/triceratops_skeleton\.glb"/);
  assert.equal(f.loads,0);assert.equal(f.engine,0);assert.equal(f.handles.length,0);
  await f.consent();assert.deepEqual(f.handles.map(h=>h.url),['/models/platforms/triceratops_skeleton.glb']);
});
test('only the Fox plays its clip, and only once View in 3D is clicked', async () => {
  const f=await homeFixture();await f.enter();
  f.choice.value='Fox';f.choice.listeners.change();await flush();
  assert.match(f.poster.src,/posters\/code-Fox\.webp$/);assert.equal(f.handles.length,0);assert.equal(f.engine,0);
  await f.consent();assert.deepEqual(f.handles.map(h=>[h.url,h.options.animation]),[['/models/platforms/Fox.glb',true]]);
  for (const name of ['perseverance_rover','triceratops_skeleton','mech_drone','dji_mavic_3_v2','moto_helmet_v2']) {
    f.choice.value=name;f.choice.listeners.change();await flush();
    assert.deepEqual([f.handles.at(-1).url,f.handles.at(-1).options.animation],[`/models/platforms/${name}.glb`,false]);
  }
  // The default Mars Rover has 23 clips: it stays still after the click too.
  const rover=await homeFixture();await rover.enter();await rover.consent();
  assert.deepEqual(rover.handles.map(h=>[h.url,h.options.animation]),[['/models/platforms/perseverance_rover.glb',false]]);
  const calm=await homeFixture({reducedMotion:true});await calm.enter();
  calm.choice.value='Fox';calm.choice.listeners.change();await flush();await calm.consent();
  assert.equal(calm.handles.at(-1).options.animation,false);
});
// The real scene-gate.js and home-demo.js in one context: every request either script makes is logged.
async function gatedHome({phone,reducedMotion}) {
  const requests=[],placeholders=[...read('index.html').matchAll(/<script type="text\/plain" data-scene-src="([^"]+)"/g)].map(m=>m[1]);
  let enter;
  const node=(tag,extra={})=>{const n=element({tag,children:[],parentElement:null,matches:()=>false,
    append(child){child.parentElement=n;n.children.push(child);},
    remove(){if(n.parentElement)n.parentElement.children=n.parentElement.children.filter(c=>c!==n);n.parentElement=null;},...extra});return n;};
  const canvas=node('canvas',{clientWidth:600,clientHeight:480}),poster=node('img'),slot=node('div',{querySelector:sel=>sel==='canvas'?canvas:poster});
  canvas.parentElement=slot;
  const nodes={'home-demo':slot,'home-model':node('select',{value:'perseverance_rover'}),'home-scale':node('input',{value:'1'}),
    'home-scene-code':node('code',{textContent:homeSceneCode()}),'home-scale-value':node('output'),'home-scene-status':node('p')};
  const viewer={setPixelRatio(){},setCameraOrbit(){},setOrbitLimits(){},dispose(){},
    async addModel(url,options){requests.push(url+(options.animation?' (animated)':''));return {boundingBox:{min:[-1,0,-1],max:[1,1,1]},ready:Promise.resolve(),setTransform(){},remove(){}};}};
  const context=vm.createContext({window:{addEventListener(){},removeEventListener(){}},navigator:{},URL,location:{href:'https://sceneview.dev/'},
    document:{getElementById:id=>nodes[id],createElement:tag=>node(tag),
      querySelectorAll:sel=>sel==='script[data-scene-src]'?placeholders.map(sceneSrc=>({dataset:{sceneSrc}})):[],
      head:{append(script){requests.push(script.src);queueMicrotask(()=>script.onload());}}},
    // A narrow screen and reduced motion are separate settings: scene-gate.js asks for either, home-demo.js for the second.
    matchMedia:query=>({matches:(query.includes('max-width')&&phone)||(query.includes('reduced-motion')&&reducedMotion)}),fetch:url=>{requests.push(url);return Promise.reject(new Error('offline'));},
    SceneView:{create:async(target,options)=>{requests.push(options.iblUrl);return viewer;}},
    IntersectionObserver:class{constructor(cb){enter=cb;}observe(){}disconnect(){}},ResizeObserver:class{observe(){}disconnect(){}}});
  vm.runInContext(read('assets/scene-gate.js'),context);context.SVSceneGate=context.window.SVSceneGate;
  vm.runInContext(read('assets/home-demo.js'),context);await flush();
  return {requests,slot,poster,choice:nodes['home-model'],enter:async()=>{enter?.([{isIntersecting:true}]);await flush();},
    button:()=>slot.children.find(c=>c.tag==='button')};
}
test('with the real scene gate, the home requests nothing until View in 3D, then only what it shows', async () => {
  // The deploy step adds ?v=<commit> to local script URLs (tools/prepare-site.py), and these tests also run on that tree.
  const unversioned=requests=>requests.map(url=>url.replace(/\?v=[\w.]+$/,''));
  for (const [phone,reducedMotion] of [[false,false],[true,false],[true,true],[false,true]]) {
    const label=`${phone?'phone':'desktop'}${reducedMotion?', reduced motion':''}`;
    const f=await gatedHome({phone,reducedMotion});assert.deepEqual(f.requests,[],`page load, ${label}`);
    await f.enter();assert.deepEqual(f.requests,[],`slot scrolled into view, ${label}`);
    f.choice.value='Fox';f.choice.listeners.change();await flush();
    assert.equal(f.poster.src,'/assets/posters/code-Fox.webp');assert.deepEqual(f.requests,[],`chip picked, ${label}`);
    assert.equal(f.button()?.textContent,'View in 3D',label);
    f.button().listeners.click();await flush();await flush();
    // The Fox plays its clip unless the visitor asks for reduced motion, on a phone as on a desktop.
    assert.deepEqual(unversioned(f.requests),['/js/filament/filament.js','/js/sceneview.js','/environments/neutral_ibl.ktx',`/models/platforms/Fox.glb${reducedMotion?'':' (animated)'}`],label);
  }
});
test('home canvas wheel capture leaves native page scrolling available', async () => {
  const f = await homeFixture();
  await f.enter(); await f.consent();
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
  const f=await homeFixture();await f.enter();await f.consent();
  assert.equal(f.transforms.at(-1).scale,.25);
  f.slider.value='1.4';f.slider.listeners.input();assert.equal(f.transforms.at(-1).scale,.35);assert.match(f.code.textContent,/scaleToUnits = 1.4f/);
  f.choice.value='mech_drone';f.choice.listeners.change();await flush();assert.match(f.code.textContent,/\/models\/platforms\/mech_drone\.glb"/);
  assert.match(f.handles.at(-1).url,/mech_drone.glb$/);assert.equal(f.removed.length,1);assert.match(f.poster.src,/mech_drone.webp$/);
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
    _animationTime: () => now,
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

  // A minimum radius inside the home tolerance still allows the second tap to return home.
  const near = makeViewer();
  near._minRadius = 3.8;
  near._toggleDoubleTapZoom();
  assert.equal(near._cameraAnim.to.radius, 3.8);
  near._orbitRadius = near._cameraAnim.to.radius;
  near._cameraAnim = null;
  near._toggleDoubleTapZoom();
  assert.equal(near._cameraAnim.to.radius, 4);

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
  // The floor wording is the only fixed star figure allowed; it never overstates the live count.
  for(const file of ['index.html','playground.html','docs.html','production.html','sponsors.html']) assert.doesNotMatch(read(file).replace(/more than 1,400 stars on GitHub/g,''), /Shopify|Thomas Gorisse|pricing|1,400|500\+/i);
  const home=read('index.html'); assert.equal((home.match(/<canvas\b(?![^>]*data-hero-canvas)/g)||[]).length,1);
  assert.doesNotMatch(home,/data-universe|Move the car|Walk round it|Each set downloads|Will it fit on the|Sceneform stopped|CarConcept/i);
  assert.match(home,/href="\/view.html"/);assert.match(home,/href="\/docs\/comparison\/"/);
  assert.match(home, /play\.google\.com\/store\/apps\/details\?id=io\.github\.sceneview\.demo/);
  assert.match(home, /Niantic Spatial builds its official Android SDK samples on SceneView/);
  for (const video of home.matchAll(/<video([^>]*)>/g)) {
    for (const attr of ['muted', 'playsinline', 'poster=']) assert.ok(video[1].includes(attr), attr);
  }
  const hero=home.split('<section class="hero-v5"')[1].split('</section>')[0];
  assert.match(hero, /<h1[^>]*>Declarative 3D/);
  assert.match(hero, /class="btn btn--primary" href="\/docs\/quickstart\/">Get started/);
  assert.match(hero, /data-hero-install/);
  assert.match(hero, /href="\/16kb\/"/);
  assert.match(hero, /href="\/production\.html"/);
  // The hero stage shows the real Android output of the SceneView Compose snippet right above it.
  assert.match(hero, /hero-sheen-chair-dark\.webp/);
  assert.match(hero, /hero-sheen-chair-light\.webp/);
  assert.match(hero, /https:\/\/sceneview\.dev\/models\/platforms\/SheenChair\.glb/);
  assert.match(hero, /Real Android output/);
  assert.match(hero, /hero-chair-ar\.webp/);
  assert.match(hero, /SceneView\.modelViewer\(/);
  assert.match(hero, /SceneViewer\(/);
  // Production adoption and Sceneform/16 KB paths sit immediately below the hero before #code.
  assert.ok(home.indexOf('id="in-production"') > 0 && home.indexOf('id="in-production"') < home.indexOf('id="code"'));
  assert.ok(home.indexOf('id="for-teams"') > 0 && home.indexOf('id="for-teams"') < home.indexOf('id="code"'));
  assert.match(home.split('id="for-teams"')[1].split('</section>')[0], /href="\/16kb\/"/);
  assert.match(home.split('id="for-teams"')[1].split('</section>')[0], /href="\/docs\/sceneform-replacement\/"/);
  // The still has no 3D link: /open/ framed NightCircuit.glb on its set, a sky dome over a grey
  // plane with the car lost at the origin, not the scene the still comes from.
  assert.doesNotMatch(hero, /NightCircuit|href="\/open\/\?url=/);
  assert.doesNotMatch(home, /NightCircuit\.glb/);
  assert.doesNotMatch(home, /dragon-hero\.mp4|dragon-showcase\.mp4|logo-da-boucle\.mp4|data-hero-relight|data-mood=|WIREFRAME/);
  assert.doesNotMatch(home, /Montage|sdk-phones|sdk-catalogue|sdk-ar-phone|home-journey\.js/i);
  for (const id of ['home-scene-code','home-model','home-scale','home-scale-value','home-demo','home-canvas','home-scene-status']) assert.ok(home.includes(`id="${id}"`));
  assert.doesNotMatch(home, /data-ar-compare|ar-compare-after/);
  assert.match(home, /scan-kitchen-dark\.mp4/);
  assert.match(home, /scan-terrace-dark\.mp4/);
  // Cosmos left the home page on 2026-12-13 (the maintainer no longer wants it shown).
  assert.doesNotMatch(home, /android-cosmos\.webp|demo=cosmos/);
  assert.match(home, /assets\/demos\/app\/ar-image\.webp/);
  assert.match(home, /id="mcp-pick"/);
  assert.match(home, /verified-logos-wall/);
  assert.match(home, /id="fund"/);
  assert.match(home, /<details>/);
  assert.match(home, /Google Filament/);
  assert.match(home, /Apache 2\.0/);
  assert.doesNotMatch(home, /Cropped from its Google Play listing capture/);
});

test('home model chips, picker and preview offer the same models, without the Astronaut frozen in its T-pose', () => {
  const home = read('index.html'), demo = read('assets/home-demo.js');
  const chips = [...home.matchAll(/data-model-chip="([^"]+)"/g)].map(m => m[1]);
  const picker = home.split('id="home-model"')[1].split('</select>')[0];
  const options = [...picker.matchAll(/<option value="([^"]+)"/g)].map(m => m[1]);
  const models = [...demo.split('const models = {')[1].split('};')[0].matchAll(/^\s+(\w+): \{/gm)].map(m => m[1]);
  assert.ok(chips.length >= 4, chips.join());
  assert.deepEqual(options, chips); assert.deepEqual(models, chips);
  // Every id is a hosted model with its catalogue thumbnail: a made-up id in all three lists fails here.
  const hosted = new Set(JSON.parse(fs.readFileSync(path.resolve('assets/manifest.json'), 'utf8')).files
    .filter(file => file.scope === 'web').map(file => file.path));
  for (const id of chips) {
    assert.ok(hosted.has(`website-static/models/platforms/${id}.glb`), `${id}.glb is not in assets/manifest.json`);
    assert.ok(fs.existsSync(path.join(root, `models/platforms/thumbnails/${id}.webp`)), `${id} thumbnail`);
    assert.match(home, new RegExp(`data-model-chip="${id}" aria-pressed="(true|false)"><img src="/models/platforms/thumbnails/${id}\\.webp"`));
  }
  // The Astronaut (20 MB) showed its rig's T-pose; the Fox (0.16 MB) is the animated one.
  assert.ok(chips.includes('Fox'));
  assert.doesNotMatch(home + demo, /AnimatedAstronaut|Astronaut \(Rigged\)/);
});

function webpSize(file) {
  const b = fs.readFileSync(file);
  assert.equal(b.toString('latin1', 0, 4) + b.toString('latin1', 8, 12), 'RIFFWEBP', file);
  const chunk = b.toString('latin1', 12, 16);
  if (chunk === 'VP8X') return [1 + b.readUIntLE(24, 3), 1 + b.readUIntLE(27, 3)];
  if (chunk === 'VP8L') { const bits = b.readUInt32LE(21); return [1 + (bits & 0x3fff), 1 + ((bits >> 14) & 0x3fff)]; }
  return [b.readUInt16LE(26) & 0x3fff, b.readUInt16LE(28) & 0x3fff];
}
test('each home model poster is a sharp preview render, not an upscaled thumbnail', () => {
  const home = read('index.html'), demo = read('assets/home-demo.js');
  const models = [...demo.split('const models = {')[1].split('};')[0].matchAll(/^\s+(\w+): \{/gm)].map(m => m[1]);
  assert.match(demo, /posterFor = name => `\/assets\/posters\/code-\$\{name\}\.webp`/);
  assert.doesNotMatch(demo, /thumbnails/);
  const stage = home.split('id="home-demo"')[1].split('</div>')[0];
  const [, posterWidth, posterHeight] = stage.match(/class="scene-poster" src="\/assets\/posters\/code-perseverance_rover\.webp" width="(\d+)" height="(\d+)"/);
  assert.deepEqual([+posterWidth, +posterHeight], webpSize(path.join(root, 'assets/posters/code-perseverance_rover.webp')));
  for (const name of models) {
    const file = path.join(root, `assets/posters/code-${name}.webp`);
    const [width, height] = webpSize(file);
    // At least 800 px across, in the 16:10 frame the poster fills before View in 3D.
    assert.ok(width >= 800, `${name} ${width}px`);
    assert.ok(Math.abs(width / height - 1.6) < 0.02, `${name} ${width}x${height}`);
    assert.ok(fs.statSync(file).size < 80 * 1024, `${name} ${fs.statSync(file).size} B`);
  }
});

test('showcase pages exclude retired seating models', () => {
  // credits.html is generated from assets/catalog.json and lists every hosted file: it is a
  // licence record, not a showcase, so it is checked by generate-credits.py --check instead.
  // The home hero renders SheenChair.glb live via SceneStage.Studio; legacy Aiden remains excluded
  // across showcase pages, and ai-3d.html excludes all retired seating examples.
  assert.doesNotMatch(read('index.html'), /\bAiden\b/i, 'index.html');
  assert.doesNotMatch(read('ai-3d.html'), /Sheen Chair|SheenChair|Aiden/i, 'ai-3d.html');
  const home = read('index.html');
  assert.match(home, /models\/platforms\/perseverance_rover\.glb/);
  for (const name of ['perseverance_rover', 'triceratops_skeleton']) {
    assert.ok(home.includes(`value="${name}"`));
  }
  const featured = read('view.html').split('id="vp-featured"')[1].split('</section>')[0];
  assert.doesNotMatch(featured, /CarConcept|chair|sofa|aiden|wishbone/i);
  // The first tile opens with its dimensions on screen: the Khronos watch is drawn 6 m wide.
  assert.doesNotMatch(featured, /ChronographWatch/);
  assert.ok(featured.indexOf('WaterBottle') < featured.indexOf('SunglassesKhronos') && featured.includes('WaterBottle'));
  for (const file of ['scene-lab.html', 'web.html', 'ai-3d.html', 'platforms-showcase.html']) {
    assert.doesNotMatch(read(file), /SheenChair|VelvetSofa|rivet_|Fox\.glb|Car ?Concept/i, file);
  }
  // The lab's products fit the lowest tier's budget: the 7 MB watch and shoe made it a 19.5 MB page.
  assert.match(read('scene-lab.html'), /reebok_fueltrain\.glb/);
  assert.doesNotMatch(read('scene-lab.html'), /ChronographWatch|MaterialsVariantsShoe/);
});



function parallaxFixture({reduced = false} = {}) {
  const raf = new Map(), events = {}, props = {};
  let next = 0, intersection, motionChanged;
  const stage = {style:{setProperty(k,v){props[k]=v;}}};
  const hero = element({
    style:{setProperty(k,v){props[k]=v;}},
    querySelector:s => s === '.hero-cube-stage' ? stage : null,
    getBoundingClientRect:()=>({left:0,top:0,width:1440,height:900})
  });
  hero.removeEventListener = type => { delete hero.listeners[type]; };
  const doc = {
    querySelector:s => s === '.hero-v4' ? hero : null,
    hidden:false,
    addEventListener:(name,cb)=>{events[name]=cb;},
    removeEventListener:(name)=>{delete events[name];}
  };
  const motion = {
    matches:reduced,
    addEventListener:(name,cb)=>{motionChanged=cb;},
    removeEventListener:()=>{motionChanged=null;}
  };
  const winListeners = {};
  vm.runInNewContext(read('assets/home-hero-cube.js'), {
    document:doc,
    window:{
      addEventListener:(name,cb)=>{winListeners[name]=cb;events[name]=cb;},
      removeEventListener:(name)=>{delete winListeners[name];}
    },
    matchMedia:q=>q.includes('reduced-motion')?motion:{matches:true},
    requestAnimationFrame:cb=>{raf.set(++next,cb);return next;},
    cancelAnimationFrame:id=>raf.delete(id),
    IntersectionObserver:class{constructor(cb){intersection=cb;}observe(){}disconnect(){}}
  });
  return {hero,stage,props,motion,document:doc,raf,events,winListeners,
    intersect:value=>intersection([{isIntersecting:value}]),
    reduce:value=>{motion.matches=value;motionChanged?.();},
    tick:()=>{const [id,cb]=raf.entries().next().value;raf.delete(id);cb();}};
}
test('hero parallax initializes centered CSS vars and skips RAF under reduced motion', () => {
  const f=parallaxFixture({reduced:true});
  assert.equal(f.props['--rx'],'0.000deg');
  assert.equal(f.props['--ry'],'0.000deg');
  assert.equal(f.props['--mx'],'50.00%');
  assert.equal(f.raf.size,0);
  f.hero.listeners.pointermove({clientX:1440,clientY:0});
  assert.equal(f.raf.size,0);
});
test('hero parallax animates on pointer move, pauses offscreen/hidden, and cleans up', () => {
  const f=parallaxFixture();
  assert.equal(f.raf.size,0);
  f.hero.listeners.pointermove({clientX:1440,clientY:900});
  assert.equal(f.raf.size,1);
  f.tick();
  assert.notEqual(f.props['--rx'],'0.000deg');
  f.intersect(false);assert.equal(f.raf.size,0);
  f.intersect(true);assert.equal(f.raf.size,1);
  f.document.hidden=true;f.events.visibilitychange();assert.equal(f.raf.size,0);
  f.document.hidden=false;f.events.visibilitychange();assert.equal(f.raf.size,1);
  f.reduce(true);assert.equal(f.raf.size,0);
  assert.equal(f.props['--rx'],'0.000deg');
  f.reduce(false);
  f.hero.listeners.pointermove({clientX:0,clientY:0});assert.equal(f.raf.size,1);
  f.events.pagehide({persisted:true});assert.equal(f.raf.size,0);
  f.events.pageshow();assert.equal(f.raf.size,1);
  f.events.pagehide({persisted:false});assert.equal(f.raf.size,0);
  assert.equal(f.hero.listeners.pointermove,undefined);
});
test('demo catalogue balances three core entries in its primary grid', () => {
  const demos=read('demos/index.html');
  const main=demos.split('<div class="app-grid demo-grid">')[1].split('</div></section>')[0];
  assert.equal((main.match(/<article\b/g)||[]).length,3);
  for(const name of ['web-demo','open-model','showcase']) assert.ok(demos.includes(`/assets/demos/capture-${name}.webp`),name);
  for(const pruned of ['/playground.html','/geometry-demo.html','/scene-lab.html']) assert.ok(!demos.includes(pruned),pruned);
  assert.doesNotMatch(demos,/demos-v4\/thumb-/);
});
test('home scene: the camera cannot climb over the model, and each model opens on the same framing', () => {
  const demo = fs.readFileSync(path.join(__dirname, '../website-static/assets/home-demo.js'), 'utf8');
  // A quick upward drag used to lift the eye several radii up; the next model inherited that pose.
  assert.match(demo, /viewer\.setOrbitLimits\(\{minHeight: -0\.25 \* radius, maxHeight: 0\.75 \* radius\}\);\n    viewer\.setCameraOrbit\(\{target: \[0, 0, 0\], radius, height: 0\.6\}\);/);
  assert.match(demo, /model\?\.remove\(\); model = undefined; baseBox = undefined;\n[^\n]*\n    fit\(\);/);
});
test('hero install tabs sync stage view, code panel, and quickstart link across all four targets', () => {
  const mk = (extra = {}) => element({hidden: false, dataset: {}, listeners: {}, ...extra});
  const specs = [
    ['android', 'ht-android', 'hp-android', 'Android', '/docs/quickstart/'],
    ['android-ar', 'ht-android-ar', 'hp-android-ar', 'Android AR', '/docs/quickstart/#ar-chair'],
    ['web', 'ht-web', 'hp-web', 'Web', '/docs/quickstart-web/'],
    ['desktop', 'ht-desktop', 'hp-desktop', 'Desktop', '/docs/compose-multiplatform/'],
  ];
  const tabs = specs.map(([stage, id, controls, label, href]) => mk({
    id, 'aria-controls': controls, 'aria-selected': String(stage === 'android'),
    dataset: {stage, label, href}, getAttribute: k => (k === 'aria-controls' ? controls : ''),
    focus() {},
  }));
  const panels = Object.fromEntries(specs.map(([s, , p]) => [p, mk({id: p, hidden: s !== 'android'})]));
  const views = specs.map(([stage]) => mk({hidden: stage !== 'android', dataset: {stageView: stage}}));
  const codes = specs.map(([stage]) => mk({hidden: stage !== 'android', dataset: {stageCode: stage}}));
  const stageShell = mk({
    dataset: {stageMode: 'android'},
    querySelectorAll: sel => sel === '[data-stage-view]' ? views : sel === '[data-stage-code]' ? codes : [],
  });
  const startLink = mk({href: '/docs/quickstart/'}), startLabel = mk({textContent: 'Android quickstart'});
  const dock = mk({querySelectorAll: sel => (sel === '[role=tab]' ? tabs : [])});
  vm.runInNewContext(read('assets/home-interactive.js'), {
    matchMedia: () => ({matches: true}),
    window: {addEventListener() {}, removeEventListener() {}},
    document: {
      querySelector: sel => sel === '[data-hero-install]' ? dock : sel === '[data-hero-quickstart]' ? startLink : sel === '[data-hero-quickstart-label]' ? startLabel : null,
      querySelectorAll: () => [],
      getElementById: id => id === 'hero-stage-shell' ? stageShell : panels[id] || null,
    },
  });
  for (const [stage, , panelId, label, href] of specs) {
    tabs.find(t => t.dataset.stage === stage).listeners.click();
    assert.equal(stageShell.dataset.stageMode, stage);
    assert.equal(startLink.href, href);
    assert.equal(startLabel.textContent, `${label} quickstart`);
    assert.equal(panels[panelId].hidden, false);
    assert.deepEqual(views.filter(v => !v.hidden).map(v => v.dataset.stageView), [stage]);
    assert.deepEqual(codes.filter(c => !c.hidden).map(c => c.dataset.stageCode), [stage]);
  }
});
