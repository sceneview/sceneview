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
test('home media and main-page static content satisfy the visitor contract', () => {
  for(const file of ['index.html','playground.html','docs.html','production.html','sponsors.html']) assert.doesNotMatch(read(file), /Shopify|Thomas Gorisse|pricing|1,300|500\+/i);
  const home=read('index.html'); assert.equal((home.match(/<canvas\b(?![^>]*data-hero-canvas)/g)||[]).length,1);
  assert.doesNotMatch(home,/data-universe|Move the car|Walk round it|Each set downloads|Will it fit on the|Sceneform stopped|apps.apple.com/);
  assert.match(home,/href="\/view.html"/);assert.match(home,/href="\/docs\/comparison\/"/);
  assert.doesNotMatch(home, /<video\b|60\s*fps|scan-terrace|scan-kitchen/i);
  assert.doesNotMatch(home, /armchair|android-ar-placement/i);
  assert.match(home, /google-play-badge-trimmed\.png/);
  const hero=home.split('<section class="hero-v4"')[1].split('id="code"')[0];
  assert.match(hero, /id="hero-cube-canvas" data-hero-canvas aria-hidden="true"/);
  assert.match(hero, /<h1[^>]*>3D &amp; AR, composed\.<\/h1>/);
  assert.match(hero, /Android Stable · Filament PBR · ARCore/);
  assert.match(hero, /class="btn btn--primary" href="\/docs\/quickstart\/">Get started/);
  assert.match(hero, /href="\/playground.html">Live Playground/);
  assert.match(hero, /SceneView\(modifier = Modifier.fillMaxSize\(\)\) \{\s*ModelNode\(modelInstance = model\)/);
  assert.match(hero, /data-copy>Copy/);
  assert.doesNotMatch(home, /Montage|sdk-phones|sdk-catalogue|sdk-ar-phone|home-journey\.js/i);
  for (const id of ['home-scene-code','home-model','home-scale','home-scale-value','home-demo','home-canvas','home-scene-status']) assert.ok(home.includes(`id="${id}"`));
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



function cubeFixture({reduced = false, light = false} = {}) {
  const raf = new Map(), events = {}, paths = [], fills = [], transforms = [];
  let next = 0, draws = 0, intersection, resized, themeChanged, motionChanged;
  const gradient = {addColorStop(){}};
  const context = {beginPath(){paths.push([]);},moveTo(x,y){paths.at(-1).push([x,y]);},lineTo(x,y){paths.at(-1).push([x,y]);},
    closePath(){},fill(){fills.push(this.fillStyle);},stroke(){},clearRect(){draws++;},fillRect(){},
    setTransform(...args){transforms.push(args);},createRadialGradient:()=>gradient,createLinearGradient:()=>gradient};
  const hero = element({getBoundingClientRect:()=>({left:0,top:0,width:390,height:760})});
  const canvas = {parentElement:hero,getContext:()=>context,getBoundingClientRect:()=>({width:390,height:760})};
  const root = {dataset:{theme:light?'light':'dark'}};
  const document = {getElementById:()=>canvas,documentElement:root,hidden:false,addEventListener:(name,cb)=>events[name]=cb,removeEventListener(){}};
  const motion = {matches:reduced,addEventListener:(name,cb)=>motionChanged=cb,removeEventListener(){}};
  vm.runInNewContext(read('assets/home-hero-cube.js'), {
    document,window:{addEventListener:(name,cb)=>events[name]=cb},devicePixelRatio:3,
    matchMedia:q=>q.includes('reduced-motion')?motion:{matches:true},
    requestAnimationFrame:cb=>{raf.set(++next,cb);return next;},cancelAnimationFrame:id=>raf.delete(id),
    ResizeObserver:class{constructor(cb){resized=cb;}observe(){}disconnect(){}},
    IntersectionObserver:class{constructor(cb){intersection=cb;}observe(){}disconnect(){}},
    MutationObserver:class{constructor(cb){themeChanged=cb;}observe(){}disconnect(){}}
  });
  return {canvas,hero,root,motion,document,raf,events,paths,fills,transforms,
    get draws(){return draws;},intersect:value=>intersection([{isIntersecting:value}]),resize:()=>resized(),
    theme:()=>themeChanged(),reduce:value=>{motion.matches=value;motionChanged();},
    tick:time=>{const [id,cb]=raf.entries().next().value;raf.delete(id);cb(time);}};
}
test('hero draws the three brand facets instantly, caps DPR, and renders reduced motion without RAF', () => {
  const f=cubeFixture({reduced:true});
  assert.equal(f.draws,1);assert.equal(f.raf.size,0);
  assert.equal(f.canvas.width,780);assert.equal(f.canvas.height,1520);
  assert.deepEqual(f.transforms[0],[2,0,0,2,0,0]);
  // Three polygons per facet: thickness, front face and inset bevel; a final edge stroke.
  assert.equal(f.paths.filter(p=>p.length===4).length,9);
  assert.ok(f.paths.flat().every(p=>p.every(Number.isFinite)));
  f.root.dataset.theme='light';f.theme();assert.ok(f.fills.includes('#142654'));
  assert.equal(f.raf.size,0);
});
test('hero suspends outside the viewport or hidden tab, resumes once, and handles motion changes and teardown', () => {
  const f=cubeFixture();assert.equal(f.raf.size,1);
  f.tick(100);assert.equal(f.raf.size,1);
  f.intersect(false);assert.equal(f.raf.size,0);
  const paused=f.draws;f.resize();assert.equal(f.draws,paused);
  f.intersect(true);assert.equal(f.raf.size,1);
  f.document.hidden=true;f.events.visibilitychange();assert.equal(f.raf.size,0);
  f.document.hidden=false;f.events.visibilitychange();assert.equal(f.raf.size,1);
  f.reduce(true);assert.equal(f.raf.size,0);
  f.hero.listeners.pointermove({clientX:0,clientY:0});assert.equal(f.raf.size,0);
  f.reduce(false);assert.equal(f.raf.size,1);
  f.events.pagehide({persisted:true});assert.equal(f.raf.size,0);
  f.events.pageshow();assert.equal(f.raf.size,1);
  f.events.pagehide({persisted:false});assert.equal(f.raf.size,0);
  f.events.pageshow();assert.equal(f.raf.size,0);
});
test('demo catalogue balances six interactive entries in its primary grid', () => {
  const demos=read('demos/index.html');
  const main=demos.split('<div class="app-grid demo-grid">')[1].split('</div></section>')[0];
  assert.equal((main.match(/<article\b/g)||[]).length,6);
  for(const name of ['playground','open-model','geometry','ar-viewer']) assert.ok(demos.includes(`/assets/demos-v4/thumb-${name}.webp`));
});
