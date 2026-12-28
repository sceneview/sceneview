// Contract and page-runtime regressions; no browser, WebGL or dependencies.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {runInNewContext, Script} = require('node:vm');
const {isAnalyticsURL, monitorRequests} = require('./qa-site-v2.cjs');
const root = 'website-static';
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const sdkSource = read('js/sceneview.js');
const sdk = {};
runInNewContext(sdkSource.replace('global.SceneView = {', 'global.Viewer = SceneViewInstance; global.SceneView = {'), sdk);

function textureFixture({ oldFails = false, newFails = false, resized = false } = {}) {
  const uploads = [], created = [], destroyed = [], bound = [];
  const failure = new Error('Persistent setImage failure');
  let pixelReads = 0;
  const oldTexture = { setImage() { uploads.push(oldTexture); if (oldFails) throw failure; } };
  const filament = {
    Texture: { Builder() {
      const builder = {
        width() { return builder; }, height() { return builder; }, levels() { return builder; },
        sampler() { return builder; }, format() { return builder; },
        build() {
          const texture = { setImage() { uploads.push(texture); if (newFails) throw failure; } };
          created.push(texture);
          return texture;
        },
      };
      return builder;
    } },
    Texture$Sampler: { SAMPLER_2D: 0 }, Texture$InternalFormat: { SRGB8_A8: 0 },
    PixelBuffer: pixels => pixels, PixelDataFormat: { RGBA: 0 }, PixelDataType: { UBYTE: 0 },
    TextureSampler: function () {}, MinFilter: { LINEAR_MIPMAP_LINEAR: 0 },
    MagFilter: { LINEAR: 0 }, WrapMode: { CLAMP_TO_EDGE: 0 },
  };
  const context = { Filament: filament };
  runInNewContext(sdkSource.replace('global.SceneView = {', 'global.Viewer = SceneViewInstance; global.SceneView = {'), context);
  const material = { setTextureParameter(name, texture) { bound.push(texture); } };
  const nodeInfo = {
    asset: { getRenderableEntities: () => [1] }, texture: oldTexture,
    texWidth: resized ? 1 : 2, texHeight: 2,
  };
  const viewer = Object.assign(Object.create(context.Viewer.prototype), {
    _mediaNodes: new Map([[1, nodeInfo]]), requestRender() {},
    _engine: {
      destroyTexture(texture) { destroyed.push(texture); },
      getRenderableManager: () => ({ getInstance: entity => entity, getMaterialInstanceAt: () => material }),
    },
  });
  const canvas = { width: 2, height: 2, getContext: () => ({ getImageData() {
    pixelReads++;
    // Fail fast on recursion, keeping a regression from overflowing the test runner's stack.
    assert.ok(pixelReads <= 1, 'pixels must be read only once per update');
    return { data: new Uint8ClampedArray(16) };
  } }) };
  return { viewer, canvas, nodeInfo, oldTexture, failure, uploads, created, destroyed, bound, pixelReads: () => pixelReads };
}

test('persistent same-size texture upload failure tries at most twice and propagates the error', () => {
  const f = textureFixture({ oldFails: true, newFails: true });
  assert.throws(() => f.viewer.updateTexture(1, f.canvas), error => error === f.failure);
  assert.equal(f.uploads.length, 2);
  assert.equal(f.created.length, 1);
  assert.equal(f.pixelReads(), 1);
  assert.deepEqual(f.destroyed, f.created, 'the failed replacement must be freed');
  assert.equal(f.nodeInfo.texture, f.oldTexture, 'retain the original binding on failure');
  assert.deepEqual(f.bound, []);
});

test('same-size upload failure recovers by rebinding one new texture', () => {
  const f = textureFixture({ oldFails: true });
  f.viewer.updateTexture(1, f.canvas);
  assert.equal(f.uploads.length, 2);
  assert.equal(f.created.length, 1);
  assert.equal(f.pixelReads(), 1);
  assert.equal(f.nodeInfo.texture, f.created[0]);
  assert.deepEqual(f.bound, f.created);
  assert.deepEqual(f.destroyed, [f.oldTexture]);
});

test('successful same-size upload reuses the texture', () => {
  const f = textureFixture();
  f.viewer.updateTexture(1, f.canvas);
  assert.deepEqual(f.uploads, [f.oldTexture]);
  assert.deepEqual(f.created, []);
  assert.deepEqual(f.destroyed, []);
});

for (const newFails of [false, true]) {
  test(`resized texture upload ${newFails ? 'propagates failure without retrying' : 'rebinds the new dimensions'}`, () => {
    const f = textureFixture({ resized: true, newFails });
    if (newFails) assert.throws(() => f.viewer.updateTexture(1, f.canvas), error => error === f.failure);
    else f.viewer.updateTexture(1, f.canvas);
    assert.equal(f.created.length, 1);
    assert.deepEqual(f.uploads, f.created);
    assert.equal(f.pixelReads(), 1);
    assert.equal(f.nodeInfo.texWidth, newFails ? 1 : 2);
    assert.equal(f.nodeInfo.texture, newFails ? f.oldTexture : f.created[0]);
    assert.deepEqual(f.destroyed, newFails ? f.created : [f.oldTexture]);
  });
}

const pages = ['index.html','playground.html','docs.html','production.html','sponsors.html'];
const decode = text => text.replaceAll('&quot;', '"').replaceAll('&amp;', '&').replaceAll('&lt;', '<').replaceAll('&gt;', '>');
const plain = text => decode(text.replace(/<[^>]*>/g, ''));
const attrs = text => Object.fromEntries([...text.matchAll(/([\w-]+)="([^"]*)"/g)].map(m => [m[1], decode(m[2])]));
const options = [...read('playground.html').match(/<select id="model-choice"[^>]*>([\s\S]*?)<\/select>/)[1].matchAll(/<option([^>]*)>(.*?)<\/option>/g)].map(m => ({...attrs(m[1]), selected:/(?:^|\s)selected(?=\s|$)/.test(m[1]), label:plain(m[2])}));
function* scripts(dir) {
  for (const entry of fs.readdirSync(dir, {withFileTypes:true})) {
    if (entry.isDirectory()) yield* scripts(path.join(dir, entry.name));
    else if (entry.isFile() && /\.(js|html)$/.test(entry.name)) {
      const file = path.join(dir, entry.name), source = fs.readFileSync(file, 'utf8');
      // Strip highlighting spans before checking documented calls, too.
      const js = file.endsWith('.js') ? source : [...source.matchAll(/<(script|code)\b[^>]*>([\s\S]*?)<\/\1>/g)].map(m=>m[1]==='code' ? plain(m[2]) : m[2]).join('\n');
      yield [file,js];
    }
  }
}
function checkCalls(source, file, checkInstances=true) {
  let count = 0;
  for (const [,method] of source.matchAll(/\bSceneView\.(\w+)\s*\(/g)) {
    assert.equal(typeof sdk.SceneView[method], 'function', `${file}: SceneView.${method} is not exported`); count++;
  }
  for (const [,method] of checkInstances ? source.matchAll(/\b(?:viewer|sv)\.(\w+)\s*\(/g) : []) {
    assert.equal(typeof sdk.Viewer.prototype[method], 'function', `${file}: instance.${method} does not exist`); count++;
  }
  return count;
}
test('every site SceneView call and viewer method exists in the actual SDK', t => {
  let count=0;
  for (const [file,source] of scripts(root)) {
    // model-input's lowercase window.sceneview is the separate KMP converter.
    count += checkCalls(source.replace(/sceneCode\.textContent = `[\s\S]*?;\n\n  }/g, ''),file,/\bSceneView\.(?:create|modelViewer)\s*\(/.test(source));
  }
  assert.ok(count > 30, `Only ${count} calls checked`);
  t.diagnostic(`Checked ${count} namespace/instance calls against js/sceneview.js`);
  assert.throws(()=>checkCalls('SceneView.createViewer(canvas)', 'regression'), /not exported/);
  assert.throws(()=>checkCalls('viewer.setEnvironment(url)', 'regression'), /does not exist/);
});

test('all main pages retain discovery, analytics and correct production metadata', () => {
  for (const file of pages) {
    const html = read(file), head = html.split('</head>')[0];
    assert.match(head, /<script src="\/assets\/analytics\.js(?:\?v=[\w.]+)?"><\/script>/, file);
    for (const tag of ['<link rel="llms" href="/llms.txt"', '<link rel="llms-full" href="/llms-full.txt"', '<meta name="mcp-server" content="npx -y sceneview-mcp">', 'Content-Security-Policy', 'og:site_name', 'og:locale', 'og:url', 'twitter:title', 'twitter:description', 'apple-touch-icon']) assert.ok(head.includes(tag), `${file}: ${tag}`);
    const image = file==='index.html' ? 'assets/home/og-home-circuit.jpg' : 'og-image.png';
    assert.ok(fs.existsSync(path.join(root,image)));
    // docs.yml runs this file after prepare-site.py, which stamps the card ?v=<12 hex of its SHA-256>.
    const card = image.replace(/[.]/g, '\\.');
    assert.match(head, new RegExp(`property="og:image" content="https://sceneview\\.dev/${card}(?:\\?v=[0-9a-f]{12})?"`), file);
    assert.match(head, new RegExp(`name="twitter:image" content="https://sceneview\\.dev/${card}(?:\\?v=[0-9a-f]{12})?"`), file);
  }
  const schemas = [...read('index.html').matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)].map(m=>JSON.parse(m[1]));
  const app = schemas.find(schema=>schema['@type']==='SoftwareApplication');
  assert.ok([sdk.SceneView.version, '{{SCENEVIEW_VERSION}}'].includes(app.softwareVersion));
  assert.equal(app.operatingSystem, 'Android, Web, Desktop (Compose Multiplatform)');
  assert.equal(app.license, 'https://github.com/sceneview/sceneview/blob/main/LICENSE');
  assert.ok(!('offers' in app), 'Public structured data must contain no prices');
});

test('Playground relight controls reference existing KTX1 cubemaps', () => {
  // The home moves its car between four real places; the playground keeps its studio set.
  const expected = {'index.html': ['rooftop','seafront','garden','studio'], 'playground.html': ['neutral','dark-studio','circuit','light-studio']};
  // A studio preset stands the model before the wall color of the SDK studio theme that ships the same KTX.
  const walls = Object.fromEntries([...sdkSource.matchAll(/horizon: '(#[\da-fA-F]{6})'[^}]*?environment: '(\w+)'/g)].map(m=>[`/environments/${m[2]}_ibl.ktx`,m[1]]));
  assert.equal(Object.keys(walls).length, 2);
  for (const file of ['playground.html']) {
    const presets = [...read(file).matchAll(/<button([^>]*data-ibl[^>]*)>([^<]*)</g)].map(m=>({...attrs(m[1]), label:m[2]}));
    assert.deepEqual(presets.map(p=>p['data-environment']), expected[file]);
    // One word each, so the four pills still share one row at 390 px.
    assert.deepEqual(presets.map(p=>p.label), ['Neutral','Dark','Night','Light']);
    for (const preset of presets) {
      assert.equal(preset.type, 'button');
      assert.equal(preset['aria-pressed'], preset['data-environment']===expected[file][0] ? 'true' : 'false');
      assert.equal(fs.readFileSync(path.join(root,preset['data-ibl'])).subarray(0,12).toString('hex'), 'ab4b5458203131bb0d0a1a0a');
      assert.equal(preset['data-backdrop'], walls[preset['data-ibl']], preset.label);
    }
  }
});

test('gallery files, quick controls and attribution match manifest/catalogue', () => {
  const expected = ['animated_dragon.glb','perseverance_rover.glb','dji_mavic_3_v2.glb','vespa_et3.glb','canon_eos_rp_v2.glb','triceratops_skeleton.glb','phoenix_bird.glb'];
  assert.deepEqual(options.map(o=>o['data-src'].split('/').at(-1)), expected);
  const manifest=JSON.parse(fs.readFileSync(path.join(process.env.SITE_ASSET_ROOT || '.', 'assets/manifest.json'))).files;
  const catalogue=JSON.parse(fs.readFileSync(path.join(process.env.SITE_ASSET_ROOT || '.', 'assets/catalog.json'))).models;
  for (const option of options) {
    const url=option['data-src'];
    const source=url.startsWith('/web-demo/') ? 'samples/web-demo/site'+url.slice('/web-demo'.length) : root+url;
    const physicalSource = path.join(process.env.SITE_ASSET_ROOT || '.', source);
    assert.ok(fs.existsSync(physicalSource), physicalSource);
    if (source.endsWith('.glb')) assert.equal(fs.readFileSync(physicalSource).subarray(0,4).toString(), 'glTF', source);
    assert.doesNotMatch(read('playground.html'), /class="model-pills"/);
    const entry=manifest.find(e=>e.path===source) || catalogue.find(e=>e.id===path.basename(url,'.glb'));
    if (entry?.license.startsWith('CC-BY')) {
      assert.equal(option['data-author'], entry.author);
      assert.equal(option['data-license'],entry.license);
      assert.equal(option['data-source'],entry.sourceUrl || entry.source);
    }
  }
});

test('syntax tokens have AA contrast in both themes and code remains copyable', () => {
  const css=read('assets/v2.css');
  const luminance=hex=>{
    const rgb=hex.match(/\w\w/g).map(c=>parseInt(c,16)/255).map(c=>c<=0.04045?c/12.92:((c+0.055)/1.055)**2.4);
    return rgb[0]*0.2126+rgb[1]*0.7152+rgb[2]*0.0722;
  };
  const generated = read('assets/design-tokens.css');
  const dark = generated.split('@media')[0];
  const light = generated.split(':root[data-theme="light"]')[1];
  const aliases = [...css.matchAll(/--tok-(\w+):var\(--([\w-]+)\)/g)];
  assert.equal(aliases.length, 5);
  for (const [theme, palette] of [['dark', dark], ['light', light]]) {
    const role = name => palette.match(new RegExp('--' + name + ':\\s*#([\\da-fA-F]{6})'))[1];
    const background = luminance(role('surface'));
    for (const [, name, token] of aliases) {
      const foreground = luminance(role(token));
      const ratio = (Math.max(foreground, background)+0.05)/(Math.min(foreground, background)+0.05);
      assert.ok(ratio >= 4.5, `${theme} ${name}: ${ratio}`);
    }
  }
  assert.match(read('index.html'), /id="home-scene-code"/);
  assert.match(read('index.html'), /private const val MODEL =\s*"https:\/\/sceneview\.dev\/models\/platforms\/perseverance_rover\.glb"/);
  assert.match(read('index.html'), /rememberModelInstance\(modelLoader, MODEL\)/);
  assert.match(read('playground.html'), /id="playground-code"/);
  assert.match(read('assets/spatial.js'), /sceneCode.textContent =/);
  assert.match(css,/pre\{[^}]*overflow:auto/);
  assert.match(css,/\.compose-section>\*[^}]*min-width:0/);
});

// The real page script runs against methods borrowed from the real prototype.
// This catches a wrong entry point/options, missing ready state and UI wiring
// without claiming to validate Filament's GPU rendering.
function element(dataset={}) {
  const classes=new Set();
  return {dataset,hidden:false,disabled:false,textContent:'',href:'',listeners:{},attributes:{},
    classList:{add:name=>classes.add(name),remove:name=>classes.delete(name),contains:name=>classes.has(name),toggle:(name,force)=>{const on=force===undefined?!classes.has(name):Boolean(force);if(on)classes.add(name);else classes.delete(name);return on;}},
    addEventListener(type,callback){this.listeners[type]=callback;},
    setAttribute(name,value){this.attributes[name]=value;},
    async emit(type,event={}){await this.listeners[type]?.(event);},
  };
}
const relightButtons = [...read('playground.html').matchAll(/<button([^>]*data-ibl[^>]*)>([^<]*)</g)].map(m=>({...attrs(m[1]), label:m[2]}));
async function fixture({intersection, theme, initialChoice, stageBox = {width:800, height:400}, query = ''} = {}) {
  const canvas=Object.assign(element(),{clientWidth:800,clientHeight:600});
  const credit=Object.assign(element(),{textContent:'Animated Phoenix · NORBERTO-3D · CC BY 4.0',href:'https://sketchfab.com/phoenix'});
  const search=element(), searchStatus=element(), poster=element(), sceneCode=element(), status=element(), error=element(), detail=element();error.querySelector=()=>detail;
  const motion=element(),reset=element(),retry=element(),relightStatus=element();
  const modelUrl=Object.assign(element(),{value:'',form:element()}),submit=element();
  const kotlin=Object.assign(element(),{textContent:plain(read('playground.html').match(/<code id="playground-kotlin">([\s\S]*?)<\/code>/)[1])});
  const kotlinLit=Object.assign(element(),{textContent:plain(read('playground.html').match(/<code id="playground-kotlin-lit">([\s\S]*?)<\/code>/)[1])});
  const presets=relightButtons.map(b=>Object.assign(element(Object.fromEntries(Object.entries(b).filter(([k])=>k.startsWith('data-')).map(([k,v])=>[k.slice(5).replace(/-(\w)/g,(_,c)=>c.toUpperCase()),v]))),{textContent:b.label}));
  const pills=options.map(o=>element({model:o.value}));
  const domOptions=options.map(o=>({value:o.value,textContent:o.label,defaultSelected:o.selected,dataset:{src:o['data-src'],author:o['data-author'],license:o['data-license'],source:o['data-source']}}));
  if (initialChoice) { poster.src='/assets/posters/playground-phoenix.webp'; poster.classList.add('is-scene-frame'); }
  const choice=Object.assign(element(),{options:domOptions,value:initialChoice||'phoenix',replaceChildren(...options){this.options=options;},add(option){this.options.push(option);},querySelector(){return null;}});
  Object.defineProperty(choice,'selectedOptions',{get(){return this.options.filter(o=>o.value===this.value);}});
  const clip=Object.assign(element(),{options:[],replaceChildren(){this.options=[];},add(option){this.options.push(option);}});
  const classes=new Set();
  const stage=Object.assign(element({viewer:'playground',environment:'neutral'}),{
    classList:{add:name=>classes.add(name),remove:name=>classes.delete(name)},
    querySelector(selector){return {'canvas':canvas,'.scene-poster':poster,'.stage-status':status,'.scene-error':error,'[data-action="motion"]':motion,'[data-action="reset"]':reset,'[data-action="retry"]':retry,'[data-model-credit]':credit,'.relight-status':relightStatus,'.scene-viewport':{getBoundingClientRect:()=>stageBox}}[selector];},
    querySelectorAll(){return presets;},
  });
  const calls=[],envRequests=[],pageEvents={},fetches=[],revoked=[],failing=new Set();
  let modelFailure=false;
  const viewer=Object.create(sdk.Viewer.prototype);
  for (const method of ['setPixelRatio','setCameraOrbit','setOrbitLimits','setAutoRotate','stopAnimation','playAnimation','requestRender','setBackgroundColor','dispose']) viewer[method]=(...args)=>{calls.push([method,...args]);return viewer;};
  viewer._assetBox=()=>({min:[-1,-1,-1],max:[1,1,1]});
  viewer._animator={getAnimationCount:()=>1,getAnimationName:()=> 'Flying'};
  viewer.loadModel=async url=>{calls.push(['loadModel',url]);if(modelFailure)throw new Error('HTTP 404');return viewer;};
  viewer.whenReady=async()=>{calls.push(['whenReady']);return viewer;};
  viewer.loadEnvironment=(...args)=>{calls.push(['loadEnvironment',...args]);return new Promise((resolve,reject)=>envRequests.push({resolve,reject}));};
  const win={addEventListener(type,callback){pageEvents[type]=callback;}};
  let resize, observed;
  // Blob URLs name the file they hold, so the test can read which bytes went where.
  class PageURL extends URL { static createObjectURL(blob){return `blob:${blob.source}`;} static revokeObjectURL(url){revoked.push(url);} }
  const scope={window:win,document:{documentElement:{dataset:{theme}},querySelector:()=>stage,querySelectorAll:()=>pills,getElementById:id=>({'model-choice':choice,'clip-choice':clip,'playground-code':sceneCode,'playground-kotlin':kotlin,'playground-kotlin-lit':kotlinLit,'model-url':modelUrl,'load-model':submit,'model-search':search,'model-search-status':searchStatus}[id] || null)},location:{origin:'https://sceneview.dev',search:query,assign(url){calls.push(['navigate',url]);}},matchMedia:()=>({matches:false,addEventListener(){}}),URL:PageURL,URLSearchParams,Option:function(text,value){this.textContent=text;this.value=value;},ResizeObserver:class{constructor(callback){resize=callback;} observe(target){observed=target;} disconnect(){}},
    fetch:async url=>{fetches.push(url);return failing.has(url) ? {ok:false,status:503} : {ok:true,json:async()=>({min:[-3,0,-3],max:[3,5,3]}),blob:async()=>({source:url})};},navigator:{},console:{error(){}},
    SceneView:{create:async(canvas,options)=>{calls.push(['create',options]);return viewer;}},SVModelInput:{prepare:async url=>{calls.push(['prepare',url]);return url;}}};
  if (intersection) scope.IntersectionObserver=class{constructor(callback){intersection.callback=callback;} observe(target){intersection.target=target;} disconnect(){intersection.disconnected=true;}};
  runInNewContext(read('assets/hero-fit.js'),scope);scope.SVHeroFit=win.SVHeroFit;
  const started=runInNewContext(read('assets/spatial.js'),scope);
  if (!intersection) await started;
  return {stage,stageBox,canvas,credit,choice,sceneCode,kotlin,modelUrl,submit,search,searchStatus,poster,clip,pills,presets,relightStatus,detail,viewer,calls,envRequests,win,pageEvents,resize,observed,fetches,revoked,started,failFetch(url){failing.add(url);},heal(url){failing.delete(url);},failModel(){modelFailure=true;}};
}
const settle=async()=>{for(let i=0;i<10;i++) await new Promise(setImmediate);};

test('resize refits the observed canvas at its real size, including a tall mobile row',async()=>{
  const f=await fixture();
  assert.equal(f.observed,f.canvas);
  await f.win.__spatial.load('/web-demo/models/perseverance_rover.glb');
  for (const [width,height] of [[775,420],[390,440],[342,440]]) {
    f.canvas.clientWidth=width; f.canvas.clientHeight=height; f.resize();
    const orbit=f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)[1];
    const expected=f.win.SVHeroFit.fit({min:[-3,0,-3],max:[3,5,3]},width/height);
    // The playground frames every animated pose: the envelope fit itself, never a closer crop (0.78x cut the Vespa, the rover and the triceratops).
    assert.equal(orbit.radius,expected.radius);
    assert.deepEqual(orbit.target,expected.target);
  }
  // The two flying models come closer, as far as their wings stay in the frame: 0.74x cut the dragon's.
  const envelope=f.win.SVHeroFit.fit({min:[-3,0,-3],max:[3,5,3]},342/440).radius;
  for (const [model,closeUp] of [['animated_dragon',0.86],['phoenix_bird',0.78]]) {
    await f.win.__spatial.load(`/web-demo/models/${model}.glb`);
    const orbit=f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)[1];
    assert.equal(orbit.radius,envelope*closeUp);
  }
  assert.ok(f.fetches.includes('/assets/dragon-bounds.json'));
});

test('a temporarily hidden canvas defers camera fit until its width returns', async () => {
  const f=await fixture();
  const before=f.calls.filter(c=>c[0]==='setCameraOrbit').length;
  f.canvas.clientWidth=0;
  assert.doesNotThrow(()=>f.resize());
  assert.equal(f.calls.filter(c=>c[0]==='setCameraOrbit').length,before);
  f.canvas.clientWidth=375; f.resize();
  assert.equal(f.calls.filter(c=>c[0]==='setCameraOrbit').length,before+1);
});

test('QA analytics routing matches only the three analytics domains and their subdomains',()=>{
  for (const domain of ['google-analytics.com','googletagmanager.com','analytics.google.com']) {
    assert.equal(isAnalyticsURL(`https://${domain}/collect`),true);
    assert.equal(isAnalyticsURL(`https://region1.${domain}/collect`),true);
    assert.equal(isAnalyticsURL(`https://${domain}.example.com/collect`),false);
    assert.equal(isAnalyticsURL(`https://not${domain}/collect`),false);
  }
  assert.equal(isAnalyticsURL('https://sceneview.dev/assets/analytics.js'),false);
  assert.equal(isAnalyticsURL('https://example.com/?url=https://google-analytics.com'),false);
  assert.equal(isAnalyticsURL(''),false);
});

test('QA reports intentional analytics aborts separately while first-party failures still fail',async()=>{
  const {EventEmitter}=require('node:events');
  const page=new EventEmitter(),errors=[],blocked=[],entries=[];
  page.route=async(predicate,handler)=>{page.predicate=predicate;page.handler=handler;};
  await monitorRequests(page,'unit',errors,blocked,entries);
  const analytics='https://www.googletagmanager.com/gtag/js?id=test';
  assert.equal(page.predicate(new URL(analytics)),true);
  assert.equal(page.predicate(new URL('https://sceneview.dev/assets/analytics.js')),false);
  let aborted;
  const request={url:()=>analytics,method:()=>'GET',failure:()=>({errorText:'net::ERR_BLOCKED_BY_CLIENT'})};
  await page.handler({request:()=>request,abort:async reason=>{aborted=reason;}});
  page.emit('requestfailed',request);
  page.emit('console',{location:()=>({url:analytics}),type:()=>'error',text:()=>'Failed to load resource: net::ERR_BLOCKED_BY_CLIENT'});
  assert.equal(aborted,'blockedbyclient');
  assert.deepEqual(blocked,[{url:analytics,method:'GET'}]);
  assert.equal(entries[0].category,'blocked-analytics');
  assert.deepEqual(errors,[]);
  page.emit('requestfailed',{url:()=>'https://sceneview.dev/js/sceneview.js',failure:()=>({errorText:'net::ERR_CONNECTION_RESET'})});
  page.emit('console',{location:()=>({url:'https://sceneview.dev/'}),type:()=>'error',text:()=>'First-party error'});
  page.emit('response',{url:()=>'https://sceneview.dev/model.glb',status:()=>404});
  page.emit('pageerror',new Error('Runtime failure'));
  assert.deepEqual(errors,['net::ERR_CONNECTION_RESET https://sceneview.dev/js/sceneview.js','First-party error','HTTP 404 https://sceneview.dev/model.glb','Runtime failure']);
});

test('page creates the real API with supported options and reaches loaded after readiness',async()=>{
  const f=await fixture();
  const create=f.calls.find(c=>c[0]==='create')[1];
  assert.deepEqual(Object.keys(create).sort(),['transparent','fov','autoRotate','iblUrl','iblIntensity','lightIntensity','renderMode','initTimeoutMs'].sort());
  for(const key of Object.keys(create))assert.match(sdkSource,new RegExp(`options\\.${key}\\b`));
  assert.equal(create.transparent,true);assert.equal(create.fov,32);assert.equal(create.renderMode,'onDemand');
  assert.equal(f.stage.dataset.loaded,'true');
  assert.equal(f.stage.dataset.relightLoaded,'neutral');
  // The page opens on the 1.6 MB phoenix, framed on its baked envelope, never the 8 MB dragon.
  assert.equal(f.choice.value,'phoenix');
  assert.deepEqual(f.calls.filter(c=>c[0]==='loadModel').map(c=>c[1]),['https://sceneview.dev/web-demo/models/phoenix_bird.glb']);
  assert.ok(f.fetches.includes('/assets/phoenix-bounds.json'));
  assert.ok(!f.fetches.some(url=>/dragon/.test(url)));
  assert.equal(f.credit.hidden,false);assert.match(f.credit.textContent,/NORBERTO-3D/);
  // The first lighting is the neutral KTX the page already holds, so a return to Neutral costs nothing.
  assert.equal(create.iblUrl,'blob:/environments/neutral_ibl.ktx');
  // The model downloads alongside the renderer, before it exists.
  assert.ok(f.calls.findIndex(c=>c[0]==='prepare')<f.calls.findIndex(c=>c[0]==='create'));
  assert.ok(f.calls.findIndex(c=>c[0]==='loadModel')<f.calls.findIndex(c=>c[0]==='whenReady'));
  f.pageEvents.pagehide();assert.equal(f.calls.at(-1)[0],'dispose');
  await settle();
  assert.ok(f.revoked.includes('blob:/environments/neutral_ibl.ktx'));
});

test('nothing 3D downloads before the scene scrolls into view', async () => {
  const intersection={};
  const f=await fixture({intersection});
  await settle();
  assert.equal(intersection.target,f.stage);
  assert.deepEqual(f.fetches,[]);
  assert.ok(!f.calls.some(c=>['prepare','create','loadModel'].includes(c[0])));
  intersection.callback([{isIntersecting:false}]);
  await settle();
  assert.deepEqual(f.fetches,[]);
  intersection.callback([{isIntersecting:true}]);
  await f.started;
  assert.equal(intersection.disconnected,true);
  assert.ok(f.calls.some(c=>c[0]==='create'));
  assert.equal(f.stage.dataset.loaded,'true');
});

test('the playground only enables Load model for a nonempty URL', async () => {
  const {modelUrl, submit, calls} = await fixture();
  assert.equal(submit.disabled, true);
  modelUrl.value = 'https://example.com/chair.glb';
  await modelUrl.emit('input');
  assert.equal(submit.disabled, false);
  modelUrl.value = 'https://example.com/room.splat?part=1&frame=2';
  await modelUrl.emit('input');
  await modelUrl.form.emit('submit', {preventDefault() {}});
  assert.deepEqual(calls.at(-1), ['navigate', '/view.html?url=' + encodeURIComponent(modelUrl.value)]);
  modelUrl.value = '  ';
  await modelUrl.emit('input');
  assert.equal(submit.disabled, true);
});

test('preset clicks call real environment API; latest wins and failures retain the active preset',async()=>{
  const f=await fixture();
  const codeUses = preset => {
    const url = 'https://sceneview.dev' + preset.dataset.ibl;
    assert.ok(f.sceneCode.textContent.includes('iblUrl: "' + url + '"'));
    // Neutral is the studio stage of the SDK, one line; the other lights spell their environment out.
    if (url.endsWith('/neutral_ibl.ktx')) assert.match(f.kotlin.textContent, /SceneView\(stage = SceneStage\.Studio\)/);
    else assert.ok(f.kotlin.textContent.includes('loader, "' + url + '"'));
    assert.ok(f.kotlin.textContent.includes('phoenix_bird.glb'));
  };
  codeUses(f.presets[0]);
  const backdrop=()=>f.calls.filter(c=>c[0]==='setBackgroundColor').at(-1)?.slice(1);
  const studio=f.presets[1].emit('click');await settle();
  const circuit=f.presets[2].emit('click');await settle();
  assert.deepEqual(f.calls.filter(c=>c[0]==='loadEnvironment').map(c=>c.slice(1)),[['blob:/environments/studio_showroom_dark_ibl.ktx',46000],['blob:/environments/circuit_ibl.ktx',46000]]);
  f.envRequests[1].resolve();await circuit;
  f.envRequests[0].resolve();await studio;
  assert.equal(f.stage.dataset.environment,'circuit');
  codeUses(f.presets[2]);
  assert.equal(f.presets[2].attributes['aria-pressed'],'true');
  assert.equal(f.presets[1].attributes['aria-pressed'],'false');
  // Circuit has no wall: the canvas stays transparent; the stale studio click painted nothing.
  assert.deepEqual(f.calls.filter(c=>c[0]==='setBackgroundColor').map(c=>c.slice(1)),[[0,0,0,0]]);
  const light=f.presets[3].emit('click');await settle();f.envRequests[2].resolve();await light;
  assert.equal(f.stage.dataset.environment,'light-studio');
  codeUses(f.presets[3]);
  assert.match(f.kotlin.textContent,/Color\(0xFFE7EAEF\)/);
  assert.deepEqual(backdrop(),[0xE7/255,0xEA/255,0xEF/255,1]);
  // Going back to presets already seen reuses their bytes, and a click overtaken before
  // its bytes arrive never reaches the renderer.
  const skipped=f.presets[1].emit('click'),neutral=f.presets[0].emit('click');await settle();
  assert.equal(f.calls.filter(c=>c[0]==='loadEnvironment').at(-1)[1],'blob:/environments/neutral_ibl.ktx');
  assert.equal(f.envRequests.length,4);
  f.envRequests[3].resolve();await neutral;await skipped;
  assert.equal(f.stage.dataset.environment,'neutral');
  assert.deepEqual(backdrop(),[0,0,0,0]);
  const ktx=f.fetches.filter(url=>url.endsWith('.ktx'));
  assert.deepEqual(ktx,['/environments/neutral_ibl.ktx','/environments/studio_showroom_dark_ibl.ktx','/environments/circuit_ibl.ktx','/environments/studio_showroom_light_ibl.ktx']);
  const dark=f.presets[1].emit('click');await settle();f.envRequests[4].reject(new Error('HTTP 404'));await dark;
  codeUses(f.presets[0]);
  assert.equal(f.stage.dataset.environment,'neutral');assert.match(f.relightStatus.textContent,/could not load/);
});

test('each sample shows its own scene-frame poster, the same in both themes', async () => {
  // The posters are transparent first frames: one file for both themes, always shown whole.
  assert.equal((await fixture({theme:'light'})).poster.src,'/assets/posters/playground-phoenix.webp');
  const dark=await fixture({theme:'dark'});
  assert.equal(dark.poster.src,'/assets/posters/playground-phoenix.webp');
  for (const name of ['dragon','phoenix']) {
    dark.choice.value=name;await dark.choice.emit('change');
    assert.equal(dark.poster.src,`/assets/posters/playground-${name}.webp`);
    assert.equal(dark.poster.classList.contains('is-scene-frame'),true);
  }
  const light=await fixture({theme:'light'});
  light.choice.value='dragon';await light.choice.emit('change');
  assert.equal(light.poster.src,'/assets/posters/playground-dragon.webp');
  // A sample the browser restored before the script ran gets its own poster, its own credit, and is the one loaded.
  const restored=await fixture({theme:'light',initialChoice:'dragon'});
  assert.equal(restored.poster.src,'/assets/posters/playground-dragon.webp');
  assert.equal(restored.poster.classList.contains('is-scene-frame'),true);
  assert.match(restored.credit.textContent,/^Animated Dragon · /);
  assert.match(restored.calls.find(c=>c[0]==='loadModel')[1],/animated_dragon\.glb$/);
  // Before the scene starts (off screen, or before the tap on a phone), the credit already names it.
  assert.match((await fixture({initialChoice:'dragon',intersection:{}})).credit.textContent,/^Animated Dragon · /);
  // The default sample needs nothing restored.
  assert.match((await fixture()).calls.find(c=>c[0]==='loadModel')[1],/phoenix_bird\.glb$/);
  // A shared model link still wins over a restored pick, and the credit does not name the restored sample.
  const shared=await fixture({initialChoice:'dragon',query:'?url=https://models.example/robot.glb'});
  assert.match(shared.calls.find(c=>c[0]==='loadModel')[1],/models\.example\/robot\.glb$/);
  assert.doesNotMatch(shared.credit.textContent,/Animated Dragon/);
  // The drone's fit turns far wider than any stage: up to square, then up to 1.7, its own renders; wider, the turn's.
  const square='/assets/posters/playground-dji-square.webp', mid='/assets/posters/playground-dji-mid.webp', wide='/assets/posters/playground-dji.webp';
  for (const [box,src] of [[{width:356,height:429},square],[{width:430,height:430},square],[{width:440,height:430},mid],
                           [{width:645,height:430},mid],[{width:753,height:430},wide],[{width:908,height:436},wide],[{width:0,height:0},wide]]) {
    const f=await fixture({stageBox:box}); f.choice.value='dji'; await f.choice.emit('change');
    assert.equal(f.poster.src,src,JSON.stringify(box));
    f.choice.value='rover'; await f.choice.emit('change');
    assert.equal(f.poster.src,'/assets/posters/playground-rover.webp');
  }
  // A drone restored on a phone starts on its square render; turned on its side before the tap, it gets the 1.4 one.
  const turned=await fixture({initialChoice:'dji',intersection:{},stageBox:{width:356,height:429}});
  assert.equal(turned.poster.src,square);
  turned.stageBox.width=700; turned.stageBox.height=430; turned.pageEvents.resize();
  assert.equal(turned.poster.src,mid);
  // Once the scene draws, the poster is out of sight: a resize leaves it.
  const live=await fixture({stageBox:{width:356,height:429}}); live.choice.value='dji'; await live.choice.emit('change'); await settle();
  live.stageBox.width=908; live.stageBox.height=436; live.pageEvents.resize();
  assert.equal(live.poster.src,square);
});

test('the waiting stage names the picked sample, and the scene starts again from the poster frame', async () => {
  const f=await fixture();
  // The scene has not answered yet: the credit already names the picked sample, not the previous model.
  let release; f.viewer.whenReady=async()=>{f.calls.push(['whenReady']);await new Promise(resolve=>release=resolve);return f.viewer;};
  f.choice.value='rover'; const picked=f.choice.emit('change');
  assert.match(f.credit.textContent,/^NASA Perseverance Rover · NASA\/JPL-Caltech · /);
  assert.equal(f.credit.hidden,false);
  await settle();
  // The scene turned and played behind the poster while its textures loaded: the handover puts back the
  // fitted frame, then starts the motion again from the clip's first pose.
  const fitted=f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)[1];
  f.calls.length=0; release(); await picked; await settle();
  const motion=f.calls.findIndex(c=>c[0]==='playAnimation'||c[0]==='stopAnimation');
  assert.deepEqual(f.calls.find(c=>c[0]==='setCameraOrbit')?.[1],fitted);
  assert.ok(f.calls.findIndex(c=>c[0]==='setCameraOrbit')<motion && motion>=0);
  assert.equal(f.stage.dataset.loaded,'true');
  // A resize while the textures load refits at the angle the scene had turned to: the handover still starts from the
  // poster's angle.
  f.choice.value='canon'; const resized=f.choice.emit('change'); await settle();
  const orbitOf=f.viewer.getCameraOrbit; f.viewer.getCameraOrbit=()=>({...fitted,angle:0.85});
  f.canvas.clientWidth=780; f.resize(); f.viewer.getCameraOrbit=orbitOf;
  assert.equal(f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)[1].angle,0.85);
  f.calls.length=0; release(); await resized; await settle();
  assert.equal(f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)?.[1].angle,0.55);
  // A visitor who already turned the model keeps their own angle.
  await f.canvas.emit('mousedown');
  f.choice.value='dji'; const turned=f.choice.emit('change'); await settle();
  f.calls.length=0; release(); await turned; await settle();
  assert.equal(f.calls.some(c=>c[0]==='setCameraOrbit'),false);
  assert.match(f.credit.textContent,/^DJI Mavic 3 · /);
});

test('a failed animation envelope is not cached and the next load fetches it again', async () => {
  const f=await fixture();
  f.failFetch('/assets/dragon-bounds.json');
  await f.win.__spatial.load('/web-demo/models/animated_dragon.glb');
  assert.equal(f.stage.dataset.loaded,undefined);
  assert.equal(f.detail.textContent,'The animation envelope could not load.');
  f.heal('/assets/dragon-bounds.json');
  await f.win.__spatial.load('/web-demo/models/animated_dragon.glb');
  assert.equal(f.stage.dataset.loaded,'true');
  assert.equal(f.fetches.filter(url=>url==='/assets/dragon-bounds.json').length,2);
});

test('a model downloaded early but replaced before the renderer is ready is released', async () => {
  const intersection={};
  const f=await fixture({intersection});
  await settle();
  intersection.callback([{isIntersecting:true}]);
  // Bounded: a page that never prefetches must fail here, not spin forever.
  for (let i=0; i<1000 && !f.calls.some(c=>c[0]==='prepare'); i++) await Promise.resolve();
  assert.ok(f.calls.some(c=>c[0]==='prepare'));
  assert.ok(!f.calls.some(c=>c[0]==='create'));
  f.choice.value='canon';await f.choice.emit('change');
  await f.started;
  const phoenix='https://sceneview.dev/web-demo/models/phoenix_bird.glb';
  assert.ok(f.revoked.includes(phoenix));
  assert.deepEqual(f.calls.filter(c=>c[0]==='loadModel').map(c=>c[1]),['https://sceneview.dev/web-demo/models/canon_eos_rp_v2.glb']);
  assert.equal(f.choice.value,'canon');
});

test('a failed lighting download is not cached and the next click tries again', async () => {
  const f=await fixture();
  f.failFetch('/environments/circuit_ibl.ktx');
  await f.presets[2].emit('click');
  assert.match(f.relightStatus.textContent,/could not load/);
  assert.equal(f.stage.dataset.environment,'neutral');
  assert.ok(!f.calls.some(c=>c[0]==='loadEnvironment'));
  f.heal('/environments/circuit_ibl.ktx');
  const retry=f.presets[2].emit('click');await settle();f.envRequests[0].resolve();await retry;
  assert.equal(f.stage.dataset.environment,'circuit');
  assert.equal(f.fetches.filter(url=>url==='/environments/circuit_ibl.ktx').length,2);
});

test('single gallery selector and shared model URLs update selection, code and attribution',async()=>{
  const f=await fixture();
  f.choice.value='canon';await f.choice.emit('change');await new Promise(setImmediate);
  assert.equal(f.choice.value,'canon');assert.match(f.credit.textContent,/fahadratul · CC BY 4.0/);
  f.choice.value='phoenix';await f.choice.emit('change');await new Promise(setImmediate);
  assert.equal(f.choice.value,'phoenix');assert.match(f.credit.textContent,/NORBERTO-3D/);
  assert.match(f.sceneCode.textContent, /phoenix_bird.glb/);
  // The code shown is the code the page runs, and its numbers are readable.
  assert.match(f.sceneCode.textContent, /await SceneView\.create\("canvas", \{\s+autoRotate: (?:true|false), transparent: true, fov: 32,/);
  assert.match(f.sceneCode.textContent, /viewer\.setCameraOrbit\(\{ angle: [-\d.]+, height: [-\d.]+, radius: [\d.]+, target: \[[-\d., ]+\] \}\)/);
  assert.doesNotMatch(f.sceneCode.textContent, /\d+\.\d{4,}|createViewer|viewer.setOrbitLimits/);
  await f.win.__spatial.load('https://sceneview.dev/web-demo/models/vespa_et3.glb');
  assert.equal(f.choice.value,'vespa');assert.match(f.credit.textContent,/Nadia Ribitis/);
  await f.win.__spatial.load('/models/printed-icosahedron.3mf');
  assert.equal(f.choice.value,'custom');assert.equal(f.credit.hidden,true);
  f.failModel();await f.win.__spatial.load('/missing.glb');
  assert.equal(f.stage.dataset.loaded,undefined);assert.equal(f.detail.textContent,'HTTP 404');
});

test('search filters one selector while preserving the visible scene and custom selection', async()=>{
  const f=await fixture();
  await f.search.emit('input',{target:{value:'camera'}});
  assert.ok(f.choice.options.some(option=>option.value==='phoenix'));
  assert.equal(f.choice.value,'phoenix');
  assert.ok(f.choice.options.length < 7);
  assert.match(f.sceneCode.textContent,/phoenix_bird.glb/);
  await f.win.__spatial.load('/web-demo/models/canon_eos_rp_v2.glb');
  assert.equal(f.choice.value,'canon');
  assert.match(f.sceneCode.textContent,/canon_eos_rp_v2.glb/);
  assert.equal(f.clip.options[0].textContent,'Animation 1');
  await f.win.__spatial.load('https://example.com/custom.glb');
  await f.search.emit('input',{target:{value:'rover'}});
  assert.equal(f.choice.value,'custom');
  assert.ok(f.choice.options.some(option=>option.value==='custom'));
});

test('copyable Web examples run on the viewer their script tags load', async () => {
  const f = await fixture();
  const snippets = [f.sceneCode.textContent, plain(read('playground.html').match(/<code id="playground-code">([\s\S]*?)<\/code>/)[1])];
  for (const [,html] of read('web.html').matchAll(/<code\b[^>]*>([\s\S]*?)<\/code>/g)) snippets.push(plain(html));
  snippets.push(plain(read('index.html').match(/<code id="home-web-code">([\s\S]*?)<\/code>/)[1]));
  for (const code of snippets) {
    assert.doesNotMatch(code, /src="…|"…\//, 'copyable code must not contain elided paths');
    // `sceneview` is the global of the npm bundle, which these pages do not load.
    assert.doesNotMatch(code, /\bsceneview\.\w+\(|npm\/sceneview-web@/);
    checkCalls(code, 'copyable Web example');
  }
  const calls = [];
  const viewer = {loadModel: async url => { calls.push(['loadModel', url]); }, setCameraOrbit: orbit => { calls.push(['setCameraOrbit', orbit]); }};
  await runInNewContext(`(async()=>{${f.sceneCode.textContent}})()`, {SceneView: {create: async () => viewer}});
  assert.deepEqual(calls.map(([name]) => name), ['loadModel', 'setCameraOrbit']);
  const orbit = calls[1][1];
  assert.ok([orbit.angle, orbit.height, orbit.radius, ...orbit.target].every(Number.isFinite));
});

test('a plain wheel turn scrolls the page; Ctrl or Cmd with it zooms the scene, as the hint says', async () => {
  const f = await fixture();
  const turn = mods => {
    const event = {ctrlKey: false, metaKey: false, target: f.canvas, ...mods, stopped: false, prevented: false,
      stopPropagation() { this.stopped = true; }, preventDefault() { this.prevented = true; }};
    f.stage.listeners.wheel(event);
    return {reachesTheSdk: !event.stopped, pageZoomHeld: event.prevented};
  };
  // Plain: the SDK's wheel zoom (which calls preventDefault) never sees it, so the page scrolls under the pointer.
  assert.deepEqual(turn({}), {reachesTheSdk: false, pageZoomHeld: false});
  // Ctrl or Cmd over the scene: the SDK zooms, the browser does not zoom the page.
  assert.deepEqual(turn({ctrlKey: true}), {reachesTheSdk: true, pageZoomHeld: true});
  assert.deepEqual(turn({metaKey: true}), {reachesTheSdk: true, pageZoomHeld: true});
  // Over a button or caption on the stage the scene cannot zoom, so the browser keeps its page zoom.
  assert.deepEqual(turn({ctrlKey: true, target: f.credit}), {reachesTheSdk: false, pageZoomHeld: false});
  // Captured before the canvas, and not passive: a passive listener's preventDefault is ignored.
  const spatial = read('assets/spatial.js');
  assert.match(spatial, /\n    stage\.addEventListener\('wheel', event => \{ if \(\(event\.ctrlKey \|\| event\.metaKey\) && event\.target === canvas\) event\.preventDefault\(\); else event\.stopPropagation\(\); \}, \{ capture: true, passive: false \}\);\n/);
  // The words on screen name that gesture, and no other "scroll to zoom" is left on the page.
  assert.match(spatial, /hint\.textContent = coarse \? 'Drag to orbit · pinch to zoom' : 'Drag to orbit · Ctrl \+ scroll to zoom';/);
  assert.doesNotMatch(read('playground.html'), /scroll to zoom/i);
});
