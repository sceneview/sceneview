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
const options = [...read('playground.html').match(/<select id="model-choice"[^>]*>([\s\S]*?)<\/select>/)[1].matchAll(/<option([^>]*)>(.*?)<\/option>/g)].map(m => ({...attrs(m[1]), label:plain(m[2])}));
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
    for (const tag of ['<script src="/assets/analytics.js"></script>', '<link rel="llms" href="/llms.txt"', '<link rel="llms-full" href="/llms-full.txt"', '<meta name="mcp-server" content="npx -y sceneview-mcp">', 'Content-Security-Policy', 'og:site_name', 'og:locale', 'og:url', 'twitter:title', 'twitter:description', 'apple-touch-icon']) assert.ok(head.includes(tag), `${file}: ${tag}`);
    const image = file==='index.html' ? 'assets/home/og-home-circuit.jpg' : 'og-image.png';
    assert.ok(fs.existsSync(path.join(root,image)));
    assert.ok(head.includes(`property="og:image" content="https://sceneview.dev/${image}"`));
    assert.ok(head.includes(`name="twitter:image" content="https://sceneview.dev/${image}"`));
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
  const expected = {'index.html': ['rooftop','seafront','garden','studio'], 'playground.html': ['neutral','studio','circuit','daylight']};
  for (const file of ['playground.html']) {
    const presets = [...read(file).matchAll(/<button([^>]*data-ibl[^>]*)>/g)].map(m=>attrs(m[1]));
    assert.deepEqual(presets.map(p=>p['data-environment']), expected[file]);
    for (const preset of presets) {
      assert.equal(preset.type, 'button');
      assert.equal(preset['aria-pressed'], preset['data-environment']===expected[file][0] ? 'true' : 'false');
      assert.equal(fs.readFileSync(path.join(root,preset['data-ibl'])).subarray(0,12).toString('hex'), 'ab4b5458203131bb0d0a1a0a');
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
  assert.match(read('index.html'), /rememberModelInstance\(\s*modelLoader, "models\/perseverance_rover\.glb"\s*\)/);
  assert.match(read('playground.html'), /id="playground-code"/);
  assert.match(read('assets/spatial.js'), /sceneCode.textContent =/);
  assert.match(css,/pre\{[^}]*overflow:auto/);
  assert.match(css,/\.compose-section>\*[^}]*min-width:0/);
});

// The real page script runs against methods borrowed from the real prototype.
// This catches a wrong entry point/options, missing ready state and UI wiring
// without claiming to validate Filament's GPU rendering.
function element(dataset={}) {
  return {dataset,hidden:false,disabled:false,textContent:'',href:'',listeners:{},attributes:{},
    addEventListener(type,callback){this.listeners[type]=callback;},
    setAttribute(name,value){this.attributes[name]=value;},
    async emit(type,event={}){await this.listeners[type]?.(event);},
  };
}
async function fixture() {
  const canvas=Object.assign(element(),{clientWidth:800,clientHeight:600});
  const credit=Object.assign(element(),{textContent:'Dragon · LasquetiSpice · CC BY 4.0',href:'https://sketchfab.com/dragon'});
  const search=element(), searchStatus=element(), poster=element(), sceneCode=element(), status=element(), error=element(), detail=element();error.querySelector=()=>detail;
  const motion=element(),reset=element(),retry=element(),relightStatus=element();
  const presets=['neutral','studio','circuit','daylight'].map((name,i)=>Object.assign(element({environment:name,ibl:['/environments/neutral_ibl.ktx','/environments/studio_showroom_dark_ibl.ktx','/environments/circuit_ibl.ktx','/environments/studio_showroom_light_ibl.ktx'][i]}),{textContent:name}));
  const pills=options.map(o=>element({model:o.value}));
  const domOptions=options.map(o=>({value:o.value,textContent:o.label,dataset:{src:o['data-src'],author:o['data-author'],license:o['data-license'],source:o['data-source']}}));
  const choice=Object.assign(element(),{options:domOptions,value:'dragon',replaceChildren(...options){this.options=options;},add(option){this.options.push(option);},querySelector(){return null;}});
  Object.defineProperty(choice,'selectedOptions',{get(){return this.options.filter(o=>o.value===this.value);}});
  const clip=Object.assign(element(),{options:[],replaceChildren(){this.options=[];},add(option){this.options.push(option);}});
  const classes=new Set();
  const stage=Object.assign(element({viewer:'playground',environment:'neutral'}),{
    classList:{add:name=>classes.add(name),remove:name=>classes.delete(name)},
    querySelector(selector){return {'canvas':canvas,'.scene-poster':poster,'.stage-status':status,'.scene-error':error,'[data-action="motion"]':motion,'[data-action="reset"]':reset,'[data-action="retry"]':retry,'[data-model-credit]':credit,'.relight-status':relightStatus}[selector];},
    querySelectorAll(){return presets;},
  });
  const calls=[],envRequests=[],pageEvents={};
  let modelFailure=false;
  const viewer=Object.create(sdk.Viewer.prototype);
  for (const method of ['setPixelRatio','setCameraOrbit','setOrbitLimits','setAutoRotate','stopAnimation','playAnimation','requestRender','dispose']) viewer[method]=(...args)=>{calls.push([method,...args]);return viewer;};
  viewer._assetBox=()=>({min:[-1,-1,-1],max:[1,1,1]});
  viewer._animator={getAnimationCount:()=>1,getAnimationName:()=> 'Flying'};
  viewer.loadModel=async url=>{calls.push(['loadModel',url]);if(modelFailure)throw new Error('HTTP 404');return viewer;};
  viewer.whenReady=async()=>{calls.push(['whenReady']);return viewer;};
  viewer.loadEnvironment=(...args)=>{calls.push(['loadEnvironment',...args]);return new Promise((resolve,reject)=>envRequests.push({resolve,reject}));};
  const win={addEventListener(type,callback){pageEvents[type]=callback;}};
  let resize, observed;
  const scope={window:win,document:{querySelector:()=>stage,querySelectorAll:()=>pills,getElementById:id=>({'model-choice':choice,'clip-choice':clip,'playground-code':sceneCode,'model-search':search,'model-search-status':searchStatus}[id] || null)},location:{origin:'https://sceneview.dev',search:''},matchMedia:()=>({matches:false,addEventListener(){}}),URL,URLSearchParams,Option:function(text,value){this.textContent=text;this.value=value;},ResizeObserver:class{constructor(callback){resize=callback;} observe(target){observed=target;} disconnect(){}},
    fetch:async()=>({ok:true,json:async()=>({min:[-3,0,-3],max:[3,5,3]})}),navigator:{},console:{error(){}},
    SceneView:{create:async(canvas,options)=>{calls.push(['create',options]);return viewer;}},SVModelInput:{prepare:async url=>url}};
  runInNewContext(read('assets/hero-fit.js'),scope);scope.SVHeroFit=win.SVHeroFit;
  await runInNewContext(read('assets/spatial.js'),scope);
  return {stage,canvas,credit,choice,sceneCode,search,searchStatus,poster,clip,pills,presets,relightStatus,detail,viewer,calls,envRequests,win,pageEvents,resize,observed,failModel(){modelFailure=true;}};
}

test('resize refits the observed canvas at its real size, including a tall mobile row',async()=>{
  const f=await fixture();
  assert.equal(f.observed,f.canvas);
  for (const [width,height] of [[775,420],[390,440],[342,440]]) {
    f.canvas.clientWidth=width; f.canvas.clientHeight=height; f.resize();
    const orbit=f.calls.filter(c=>c[0]==='setCameraOrbit').at(-1)[1];
    const expected=f.win.SVHeroFit.fit({min:[-3,0,-3],max:[3,5,3]},width/height);
    // The playground frames the dragon at 0.74x of the envelope fit (#5405).
    assert.equal(orbit.radius,expected.radius*0.74);
    assert.deepEqual(orbit.target,expected.target);
  }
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
  assert.equal(f.choice.value,'dragon');
  assert.ok(f.calls.findIndex(c=>c[0]==='loadModel')<f.calls.findIndex(c=>c[0]==='whenReady'));
  f.pageEvents.pagehide();assert.equal(f.calls.at(-1)[0],'dispose');
});

test('preset clicks call real environment API; latest wins and failures retain the active preset',async()=>{
  const f=await fixture();
  const studio=f.presets[1].emit('click'),circuit=f.presets[2].emit('click');
  assert.deepEqual(f.calls.filter(c=>c[0]==='loadEnvironment').map(c=>c.slice(1)),[['/environments/studio_showroom_dark_ibl.ktx',46000],['/environments/circuit_ibl.ktx',46000]]);
  f.envRequests[1].resolve();await circuit;
  f.envRequests[0].resolve();await studio;
  assert.equal(f.stage.dataset.environment,'circuit');
  assert.equal(f.presets[2].attributes['aria-pressed'],'true');
  assert.equal(f.presets[1].attributes['aria-pressed'],'false');
  const daylight=f.presets[3].emit('click');f.envRequests[2].reject(new Error('HTTP 404'));await daylight;
  assert.equal(f.stage.dataset.environment,'circuit');assert.match(f.relightStatus.textContent,/could not load/);
});

test('single gallery selector and shared model URLs update selection, code and attribution',async()=>{
  const f=await fixture();
  f.choice.value='canon';await f.choice.emit('change');await new Promise(setImmediate);
  assert.equal(f.choice.value,'canon');assert.match(f.credit.textContent,/fahadratul · CC BY 4.0/);
  f.choice.value='phoenix';await f.choice.emit('change');await new Promise(setImmediate);
  assert.equal(f.choice.value,'phoenix');assert.match(f.credit.textContent,/NORBERTO-3D/);
  assert.match(f.sceneCode.textContent, /phoenix_bird.glb/);
  assert.match(f.sceneCode.textContent, /viewer.setCameraOrbit/);
  assert.match(f.sceneCode.textContent, /sceneview.createViewer/);
  assert.match(f.sceneCode.textContent, /viewer\.dispose\(\)/);
  assert.doesNotMatch(f.sceneCode.textContent, /\d+\.\d{4,}|SceneView\.create|viewer.setOrbitLimits/);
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
  assert.ok(f.choice.options.some(option=>option.value==='dragon'));
  assert.equal(f.choice.value,'dragon');
  assert.ok(f.choice.options.length < 7);
  assert.match(f.sceneCode.textContent,/animated_dragon.glb/);
  await f.win.__spatial.load('/web-demo/models/canon_eos_rp_v2.glb');
  assert.equal(f.choice.value,'canon');
  assert.match(f.sceneCode.textContent,/canon_eos_rp_v2.glb/);
  assert.equal(f.clip.options[0].textContent,'Animation 1');
  await f.win.__spatial.load('https://example.com/custom.glb');
  await f.search.emit('input',{target:{value:'rover'}});
  assert.equal(f.choice.value,'custom');
  assert.ok(f.choice.options.some(option=>option.value==='custom'));
});

test('copyable Web examples use the actual package exports, with numeric orbit arguments', async () => {
  const {execFileSync} = require('node:child_process');
  const declaration = execFileSync('git', ['show', 'HEAD:sceneview-web/sceneview-web.d.ts'], {encoding:'utf8'});
  const entry = execFileSync('git', ['show', 'HEAD:sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/Main.kt'], {encoding:'utf8'});
  const exported = new Set([...entry.matchAll(/api\["(\w+)"\]/g)].map(m=>m[1]));
  // Only the SceneViewer interface: NodeHandle's destroy() is not a viewer method.
  const viewerDeclaration = declaration.match(/^export interface SceneViewer \{([\s\S]*?)^\}/m)[1];
  const methods = new Set([...viewerDeclaration.matchAll(/^  (\w+)\(/gm)].map(m=>m[1]));
  assert.ok(methods.has('dispose') && !methods.has('destroy'));
  const f = await fixture();
  const snippets = [f.sceneCode.textContent, plain(read('playground.html').match(/<code id="playground-code">([\s\S]*?)<\/code>/)[1])];
  const web = read('web.html');
  for (const [,html] of web.matchAll(/<code\b[^>]*>([\s\S]*?)<\/code>/g)) snippets.push(plain(html));
  snippets.push(plain(read('index.html').match(/<code id="home-web-code">([\s\S]*?)<\/code>/)[1]));
  for (const code of snippets) {
    assert.doesNotMatch(code, /src="…|"…\//, 'copyable code must not contain elided paths');
    assert.doesNotMatch(code, /\bSceneView\.(?:modelViewer|create)\(|viewer\.(?:destroy|setOrbitLimits)\(/);
    for (const [,name] of code.matchAll(/\bsceneview\.(\w+)\(/g)) assert.ok(exported.has(name), name);
    for (const [,name] of code.matchAll(/\bviewer\.(\w+)\(/g)) assert.ok(methods.has(name), name);
  }
  const calls = [];
  const viewer = Object.fromEntries([...methods].map(name=>[name,(...args)=>{calls.push([name,...args]);}]));
  await runInNewContext(`(async()=>{${f.sceneCode.textContent}})()`, {
    sceneview:{createViewer:async()=>viewer},window:{addEventListener(){}},
  });
  const orbit=calls.find(c=>c[0]==='setCameraOrbit');
  assert.equal(orbit.length, 4);
  assert.ok(orbit.slice(1).every(Number.isFinite));
  assert.doesNotMatch(f.sceneCode.textContent,/\d+\.\d{4,}/);
});
