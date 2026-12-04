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
    addEventListener(type, cb) {this.listeners[type] = cb;},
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
  const home=read('index.html'); assert.equal((home.match(/<canvas\b/g)||[]).length,1);
  assert.doesNotMatch(home,/data-universe|Move the car|Walk round it|Each set downloads|Will it fit on the|Sceneform stopped|apps.apple.com/);
  assert.match(home,/href="\/view.html"/);assert.match(home,/href="\/docs\/comparison\/"/);
  assert.doesNotMatch(home, /<video\b|60\s*fps|scan-terrace|scan-kitchen/i);
  assert.match(home, /hero-car-concept\.webp" width="900" height="900"/);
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
