// Run from the repository root: node --test tools/test-website.cjs
// The static site has no bundler or test dependencies. Exercise its real stage
// lifecycle with a small DOM/viewer double, without starting Filament or a GPU.
const assert = require('node:assert/strict');
const { readFileSync, existsSync, readdirSync } = require('node:fs');
const { resolve } = require('node:path');
const { test } = require('node:test');
const { runInNewContext } = require('node:vm');

const root = resolve(process.env.SITE_ROOT || 'website-static');
const read = (path) => readFileSync(resolve(root, path), 'utf8');
const source = read('assets/site.js');
const home = read('index.html');
const companies = read('companies.html');
const staticHtml = (html) => html.replace(/<!--[\s\S]*?-->|<script\b[^>]*>[\s\S]*?<\/script>/gi, '');
// The declarations of the one rule written exactly as `selector{…}` in a stylesheet.
const rule = (css, selector) => {
  const at = css.indexOf(selector + '{');
  assert.ok(at >= 0, `missing rule ${selector}`);
  const body = css.slice(at + selector.length + 1, css.indexOf('}', at));
  return Object.fromEntries(body.split(';').filter(Boolean).map(d => d.split(/:(.*)/s).slice(0, 2).map(s => s.trim())));
};

test('the five primary pages share one navigation and accurate platform labels', () => {
  const expected = ['/', '/demos/', '/docs/', '/production.html', '/teams.html'];
  for (const file of ['index.html', 'playground.html', 'docs.html', 'production.html', 'teams.html']) {
    const html = read(file);
    const nav = html.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)[1];
    assert.deepEqual([...nav.matchAll(/href="([^"]+)"/g)].map(m => m[1]), expected, file);
    assert.equal((nav.match(/aria-current="page"/g) || []).length, 1, file);
    // The only fixed star figure allowed is the floor wording; everything else stays dynamic.
    assert.doesNotMatch(staticHtml(html).replace(/more than 1,400 stars on GitHub/g, ''), /Shopify|Thomas Gorisse|pricing|1,400|500\+/i);
  }
  assert.doesNotMatch(home, /data-universe|Move the car|Walk round it|Each set downloads/);
  assert.match(home, /href="\/docs\/quickstart\/">Get started/);
  assert.equal((home.match(/<canvas\b(?![^>]*data-hero-canvas)/g) || []).length, 1);
  assert.match(home, /Android <b>Stable/);
  assert.match(home, /Android TV, web and desktop <b>Alpha/);
});

test('all adoption pages read one evidence catalogue and retain a source fallback', () => {
  const apps = JSON.parse(read('assets/data/apps.json'));
  assert.deepEqual(apps.filter(app => !app.homeOnly).map(app => app.name), ['Volkswagen Group apps','Philips Hue','IKEA','Medal','Wikiloc','Forty','Safie Viewer','Bitkey','Vocable','Meshtastic','GeneXus Augmented Reality','TruVideo camera SDK']);
  assert.equal(apps[0].links.length, 4);
  assert.match(read('production.html'), /data-apps/);
  // The cards are also written in the page, as site-data.js renders them: the grid no longer pushes the
  // proofs down when the catalogue arrives (CLS 0.41 on desktop), and they read without JavaScript.
  const adoption = read('production.html').match(/<section class="app-grid" id="adoption" data-apps>([\s\S]*?)<\/section>/)[1];
  const escape = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  assert.deepEqual([...adoption.matchAll(/<h3>([^<]*)<\/h3>/g)].map(m => m[1]), apps.filter(app => !app.homeOnly).map(app => escape(app.name)));
  const cards = [...adoption.matchAll(/<article class="card app-card">([\s\S]*?)<\/article>/g)].map(match => match[1]);
  for (const app of apps.filter(app => !app.homeOnly)) {
    const title = `<h3>${escape(app.name)}</h3>`;
    const card = cards.find(card => card.includes(title));
    const logos = app.links.filter(link => link.logo);
    for (const logo of logos) assert.match(logo.logo, /\.svg$/, logo.name);
    const logoSlot = logos.length ? `<div class="app-logo">${logos.map(logo =>
      `<img src="${logo.logo}" width="${logo.logoWidth}" height="${logo.logoHeight}" alt="${escape(logo.name)}" loading="lazy">`
    ).join('')}</div>` : '';
    assert.ok(card.startsWith(logoSlot + title), app.name);
    assert.ok(adoption.includes(`<p class="note">${escape(app.evidence)}</p>`), app.name);
    for (const link of app.links) {
      assert.ok(adoption.includes(`href="${escape(link.url).replace(/"/g, '&quot;')}"`), link.name);
      if (link.check) assert.ok(adoption.includes(`<small class="app-check">${escape(link.check)}</small>`), link.name);
    }
  }
  for (const file of ['index.html','companies.html']) {
    assert.doesNotMatch(read(file), /data-apps/);
    assert.match(read(file), /href="\/production.html"/);
  }
  assert.match(read('index.html'), /class="production-logos"/);
  assert.equal((read('index.html').match(/class="production-logos">([\s\S]*?)<\/div>/)[1].match(/<img /g) || []).length, 4);
  assert.match(read('production.html'), /not endorsements/);
  // Every store entry says which build was checked, when, and what was found.
  for (const app of apps.filter(app => (app.evidence || '').startsWith('Google Play'))) for (const link of app.links) assert.match(link.check || '', /checked (on|in) .*20\d\d/, link.name);
  assert.ok(apps.every(app => !('record' in app)));
  // AR claims that were false on the live site stay out: Scene Viewer's intent closes on open
  // (google/model-viewer#5210), and WebXR is not in the published web package or the web demo.
  assert.doesNotMatch(read('view.html'), /arvr\.google\.com|googlequicksearchbox/);
  const repo = (path) => readFileSync(resolve(root, '..', path), 'utf8');
  for (const text of [home, repo('llms.txt'), repo('docs/docs/llms-full.txt'), repo('docs/docs/sceneform-replacement.md')]) {
    assert.doesNotMatch(text, /WebXR is experimental|Safari iOS 18\+|Firefox Reality/);
  }
  // A store link reads "on Google Play" only when it goes to Google Play.
  assert.match(read('assets/site-data.js'), /\/\^https:\\\/\\\/play\\\.google\\\.com\\\/\/\.test\(item\.url\)/);
  // Forty rests on its developer's word, and the entry names that source and its date.
  const forty = apps.find(app => app.name === 'Forty');
  assert.equal(forty.evidence, 'Confirmed by its developer');
  assert.match(forty.links[0].check, /the Forty team confirmed in .*20\d\d/);
  for (const name of ['Wikiloc', 'Forty', 'Vocable']) {
    assert.ok(apps.find(app => app.name === name).links.every(link => !link.logo), name);
  }
  // Safie rests on a public talk only: no Google Play build is claimed until one is checked.
  const safie = apps.find(app => app.name === 'Safie Viewer');
  assert.equal(safie.evidence, 'Public conference talk');
  assert.doesNotMatch(JSON.stringify(safie), /play\.google\.com|Play build/);
  assert.match(read('assets/site-data.js'), /startsWith\('Public conference'\) \? `\$\{item\.name\} conference talk`/);
});

test('public pages carry no working notes, dead fallbacks or links that hide their destination', () => {
  const { readdirSync } = require('node:fs');
  const pages = (dir) => readdirSync(resolve(root, dir), { withFileTypes: true }).flatMap(entry => {
    const rel = dir ? dir + '/' + entry.name : entry.name;
    if (entry.isDirectory()) return ['api', 'node_modules', 'js'].includes(rel) ? [] : pages(rel);
    return entry.name.endsWith('.html') ? [rel] : [];
  });
  for (const file of pages('')) {
    const html = read(file);
    // Maintainer notes and a link text that says nothing about where it goes.
    for (const [, note] of html.matchAll(/<!--([\s\S]*?)-->/g)) {
      assert.doesNotMatch(note, /uncomment once|not yet published|gh api |edit the three together/i, file);
    }
    assert.doesNotMatch(html, />\s*Click here\s*</i, file);
    // A footer that links the 3D API reference links the AR one next to it.
    if (html.includes('href="/api/sceneview/latest/sceneview/">API reference</a>')) assert.match(html, /href="\/api\/sceneview\/latest\/arsceneview\/">AR API reference</, file);
    // The submit handlers build the mailto link; a mailto form action only triggers Chrome's insecure-form warning.
    assert.doesNotMatch(html, /<form\b[^>]*action="mailto:/i, file);
    // A preload must name a file the page uses: in the page, or a font face of the shared stylesheet.
    for (const [, href] of html.matchAll(/<link\b[^>]*rel="preload"[^>]*href="([^"]+)"/g)) {
      const font = /\.woff2$/.test(href) && read('assets/v2.css').includes('url(' + href + ')');
      // A font preload without crossorigin is fetched twice.
      if (font) assert.match(html, new RegExp('<link\\b[^>]*href="' + href.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '"[^>]*\\scrossorigin\\b'), file + ' preloads a font without crossorigin');
      assert.ok(html.split(href).length > 2 || font, file + ' preloads ' + href + ' without using it');
    }
  }
  // "Dependency source" links open the build file that declares SceneView, not a repository root.
  for (const app of JSON.parse(read('assets/data/apps.json')).filter(app => app.evidence === 'Public build dependency')) {
    assert.match(app.links[0].url, /\/blob\/[^/]+\/.+\.(?:toml|kts)$/, app.name);
  }
  // Short links land on what they announce.
  const goWeb = read('go/web/index.html');
  assert.doesNotMatch(goWeb, /sceneview\.dev\/preview\//);
  assert.equal(goWeb.match(/https:\/\/sceneview\.dev\/web-demo\//g).length, 4);
  assert.doesNotMatch(read('go/codex/index.html'), /href="\/go\/">Pick another assistant/);
  assert.match(read('ai-3d.html'), /<a href="\/docs\/ai-agents\/" class="ai3d-cta__btn ai3d-cta__btn--white/);
  // Private vulnerability reporting is enabled on the repository: the link is live, not commented out.
  assert.match(staticHtml(companies), /href="https:\/\/github\.com\/sceneview\/sceneview\/security\/advisories\/new"/);
  // Draft text and dead viewer calls on the platforms page.
  const platforms = read('platforms-showcase.html');
  assert.doesNotMatch(platforms, /in one paragraph|SVSceneGate|data-scene-src/);
  assert.match(platforms, /<h1>Maintained and retired platforms<\/h1>/);
  // web.html: no interface note or implementation aside in the product copy.
  assert.doesNotMatch(read('web.html'), /Long code lines scroll|separate internal helper/);
  // The scene lab clears to a color token that exists.
  const lab = read('scene-lab.html');
  assert.doesNotMatch(lab, /--lab-stage/);
  assert.match(read('assets/v2.css'), /--stage:#/);
  // The embed preview accepts only what sceneview.js renders.
  assert.doesNotMatch(read('preview/embed.html'), /usdz\)/);
  // Catalogue tiles keep their full product name, and the viewer titles a catalogue model with it.
  const view = read('view.html');
  assert.doesNotMatch(view, /<span> /);
  assert.match(view, /<span>Ultimate Ears BOOM speaker<small>/);
  assert.match(view, /var fileName = catalogueLabel\(modelUrl\) \|\| fileNameOf\(modelUrl\);/);
  // The two-column /shopify/ layout is not overridden by the one-column base rule placed after it.
  const css = read('assets/v2.css');
  const base = css.indexOf('body[data-sheet-shopify] :is(.workflow,.faq,.shopify-concierge) { display:grid;');
  const wide = css.indexOf('body[data-sheet-shopify] .shopify-concierge,body[data-sheet-shopify] .workflow,body[data-sheet-shopify] .faq {');
  assert.ok(base > 0 && wide > base, 'the one-column base rule must precede the 900px two-column rule');
  // Bordered intro cards keep an inner padding.
  assert.doesNotMatch(css, /\.vp-container>\.page-intro\{padding:var\(--space-24\) 0;\}|\.recording-page>\.page-intro\{padding-inline:0;\}/);
});

test('the demo and reference pages are real pages again, reachable from the current site', () => {
  // #5335 had turned these into redirects; the app, the MCP and shared links still open
  // /open?demo=, /view?url= and /rerun/?url=, and the demos had no equivalent elsewhere.
  const restored = ['view.html', 'web.html', 'geometry-demo.html', 'scene-lab.html', 'platforms-showcase.html',
    'open/index.html', 'preview/index.html', 'rerun/index.html', 'showcase.html', 'use-cases.html',
    'companies.html', 'ai-3d.html'];
  for (const file of restored) {
    const html = read(file);
    assert.doesNotMatch(html, /http-equiv="refresh"/, file);
    assert.ok(html.length > 5000, file);
  }
  // The pages with the old header lead to the five current entries, nothing retired.
  for (const file of ['view.html', 'web.html', 'platforms-showcase.html', 'showcase.html', 'use-cases.html', 'companies.html', 'ai-3d.html']) {
    const nav = read(file).match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)[1];
    assert.deepEqual([...nav.matchAll(/href="([^"]+)"/g)].map(m => m[1]), ['/', '/demos/', '/docs/', '/production.html', '/teams.html'], file);
  }
  // Every main page's footer links the core demos and developer docs cleanly.
  for (const file of ['index.html', 'playground.html', 'docs.html', 'production.html', 'sponsors.html', 'teams.html']) {
    const footer = read(file).match(/<footer\b[^>]*>([\s\S]*?)<\/footer>/)[1];
    for (const href of ['/showcase.html', '/view.html', '/web-demo/', '/web.html', '/docs/samples/', '/docs/migration/', '/docs/contributing/', '/docs/changelog/', '/production.html']) {
      assert.ok(footer.includes('href="' + href + '"'), file + ' ' + href);
    }
    assert.doesNotMatch(footer, /href="\/(?:playground|geometry-demo)\.html"/, file);
  }
  // The viewers read the link they were opened with.
  assert.match(read('view.html'), /searchParams|URLSearchParams/);
  assert.match(read('rerun/index.html'), /URLSearchParams/);
  assert.match(read('open/index.html'), /URLSearchParams|location\.search/);
});

test('sponsor destinations are Open Collective first and GitHub Sponsors second', () => {
  const html = read('sponsors.html');
  const destinations = [...html.matchAll(/href="(https:\/\/(?:opencollective.com|github.com\/sponsors)[^"]+)"/g)].map(m => m[1]);
  assert.deepEqual(destinations.slice(0, 2), ['https://opencollective.com/sceneview', 'https://github.com/sponsors/sceneview']);
});

test('shared theme persists across site and Material and follows query, saved choice, system', () => {
  const system = { matches: true, addEventListener(event, callback) { this.change = callback; } };
  let saved = 'light'; const events = {}, windowEvents = {}, button = {setAttribute(name,value){this[name]=value;}};
  const document = {documentElement:{dataset:{}}, body:{dataset:{},hasAttribute:()=>true},
    querySelectorAll:()=>[button], addEventListener:(name,cb)=>events[name]=cb};
  const location = {search:'?theme=dark',href:'https://example.test/docs/?theme=dark'};
  const context = {document, location, window:{addEventListener:(name,cb)=>windowEvents[name]=cb},
    localStorage:{getItem:()=>saved,setItem:(key,value)=>{assert.equal(key,'sceneview-theme');saved=value;}},
    history:{replaceState(a,b,url){location.search=url.search;location.href=url.href;}}, matchMedia:()=>system, URLSearchParams, URL};
  runInNewContext(read('assets/theme.js'), context);
  assert.equal(document.documentElement.dataset.theme, 'dark');
  assert.equal(document.body.dataset.mdColorScheme, 'slate');
  events.click({target:{closest:()=>button}});
  assert.equal(saved, 'light'); assert.equal(location.search, '?theme=light');
  assert.equal(document.body.dataset.mdColorScheme, 'default');
  events.DOMContentLoaded(); assert.equal(document.documentElement.dataset.theme, 'light');
  location.search=''; saved='dark'; windowEvents.storage({key:'sceneview-theme'});
  assert.equal(document.documentElement.dataset.theme, 'dark');
  saved=undefined; system.matches=false; system.change();
  assert.equal(document.documentElement.dataset.theme, 'light');
});

test('pages opened on the GitHub Pages address go to the same page on sceneview.dev', () => {
  // The web demo does not load theme.js: it carries the same lines at the top of its <head>.
  const demo = readFileSync(resolve('samples/web-demo/site/index.html'), 'utf8');
  const demoRedirect = demo.slice(0, demo.indexOf('/assets/analytics.js')).match(/<script>(if \(location\.hostname === 'sceneview\.github\.io'[\s\S]*?)<\/script>/)[1];
  for (const [name, source] of [['theme.js', read('assets/theme.js')], ['the web demo', demoRedirect]]) {
    const open = (hostname, {referrer = '', search = '?q=1', framed = false} = {}) => {
      const replaced = [], system = {matches:false, addEventListener() {}};
      const location = {hostname, pathname:'/docs/nodes/', search, hash:'#lights', href:'https://' + hostname + '/docs/nodes/' + search + '#lights',
        replace:url => replaced.push(url)};
      const window = {addEventListener() {}};
      window.self = window;
      window.top = framed ? {} : window;
      runInNewContext(source, {document:{documentElement:{dataset:{}}, body:null, querySelectorAll:()=>[], addEventListener() {}, referrer},
        location, window, localStorage:{getItem:()=>null, setItem() {}}, history:{replaceState() {}},
        matchMedia:()=>system, URLSearchParams, URL, encodeURIComponent});
      return replaced;
    };
    assert.deepEqual(open('sceneview.github.io'), ['https://sceneview.dev/docs/nodes/?q=1#lights'], name);
    // The page that sent the visitor rides along as an origin, for analytics.js to report.
    assert.deepEqual(open('sceneview.github.io', {referrer:'https://www.google.com/search?q=sceneview'}),
      ['https://sceneview.dev/docs/nodes/?q=1&sv_from=https%3A%2F%2Fwww.google.com%2F#lights'], name);
    assert.deepEqual(open('sceneview.github.io', {referrer:'https://chatgpt.com/', search:''}),
      ['https://sceneview.dev/docs/nodes/?sv_from=https%3A%2F%2Fchatgpt.com%2F#lights'], name);
    // Sent back here by the 301 sceneview.dev served until 3 December, still in the browser's cache:
    // the address has to differ from the one it keeps, or the two would loop.
    assert.deepEqual(open('sceneview.github.io', {referrer:'https://sceneview.github.io/'}), ['https://sceneview.dev/docs/nodes/?q=1&sv_from=#lights'], name);
    assert.deepEqual(open('sceneview.github.io', {referrer:'https://sceneview.github.io/', search:''}), ['https://sceneview.dev/docs/nodes/?sv_from=#lights'], name);
    // An Android app that opened the link (Gmail, Discord…) is named as such; other schemes are not carried.
    assert.deepEqual(open('sceneview.github.io', {referrer:'android-app://com.google.android.gm/', search:''}),
      ['https://sceneview.dev/docs/nodes/?sv_from=android-app%3A%2F%2Fcom.google.android.gm%2F#lights'], name);
    assert.deepEqual(open('sceneview.github.io', {referrer:'file:///tmp/a.html'}), ['https://sceneview.dev/docs/nodes/?q=1#lights'], name);
    // A page shown inside another (an embed) stays where it is.
    assert.deepEqual(open('sceneview.github.io', {framed:true}), [], name);
    assert.deepEqual(open('sceneview.dev'), [], name);
    assert.deepEqual(open('localhost'), [], name);
  }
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

test('home defers rendering dependencies to its single gated scene', () => {
  assert.doesNotMatch(home, /<script\b[^>]*\ssrc="[^\"]*(?:filament|sceneview\.js|world\.js)/);
  assert.match(home, /data-scene-src="\/js\/filament\/filament.js(?:\?v=[\w.]+)?"/);
  assert.doesNotMatch(read('assets/v2.js'), /world\.js|SceneView\.create/);
});

test('mobile scene consent is per canvas and dependencies load once after the first gesture', async () => {
  const requests = [], started = [], window = {};
  function canvas() {
    const classes = new Set(), children = [];
    return {parentElement: {classList: {add: name => classes.add(name), remove: name => classes.delete(name)},
      append: control => children.push(control), children}};
  }
  const a = canvas(), b = canvas();
  const document = {
    querySelectorAll: () => ['/js/filament/filament.js','/js/sceneview.js'].map(src => ({dataset: {sceneSrc: src}})),
    createElement: () => ({addEventListener(type, callback) {this[type] = callback;}, remove() {}}),
    head: {append(script) {requests.push(script.src); queueMicrotask(() => script.onload());}},
  };
  runInNewContext(read('assets/scene-gate.js'), {window, document, navigator: {}, matchMedia: () => ({matches: true})});
  const first = window.SVSceneGate.run(a, () => started.push('a'));
  const second = window.SVSceneGate.run(b, () => started.push('b'));
  assert.deepEqual(requests, []);
  assert.deepEqual(started, []);
  assert.equal(a.parentElement.children[0].textContent, 'View in 3D');
  a.parentElement.children[0].click(); await first;
  assert.deepEqual(requests, ['/js/filament/filament.js','/js/sceneview.js']);
  assert.deepEqual(started, ['a']);
  b.parentElement.children[0].click(); await second;
  assert.equal(requests.length, 2);
  assert.deepEqual(started, ['a','b']);
});

test('both site generations share static chrome and every home poster fits the byte budget', () => {
  const {statSync, readdirSync} = require('node:fs');
  const pages = ['index.html','docs.html','playground.html','production.html','sponsors.html','teams.html','404.html','view.html','web.html','companies.html'];
  const footer = home.match(/<footer\b[^>]*>[\s\S]*?<\/footer>/)[0];
  for (const file of pages) {
    const html = read(file);
    assert.equal(html.match(/<footer\b[^>]*>[\s\S]*?<\/footer>/)[0], footer, file);
    assert.deepEqual([...html.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)[1].matchAll(/href="([^"]+)"/g)].map(m => m[1]), ['/', '/demos/', '/docs/', '/production.html', '/teams.html'], file);
    assert.doesNotMatch(html, /mona-sans|instrument-serif|plus-jakarta|fonts\.googleapis/);
  }
  for (const name of readdirSync(resolve(root, 'assets/posters'))) assert.ok(statSync(resolve(root, 'assets/posters', name)).size <= 150000, name);
  assert.match(read('assets/v2.css'), /@import url\('\/assets\/design-tokens.css(?:\?v=[\w.]+)?'\)/);
  assert.match(read('assets/v2.css'), /@import url\('\/assets\/chrome.css(?:\?v=[\w.]+)?'\)/);
  assert.doesNotMatch(read('assets/v2.css'), /url\(['"]?[^)]*\/tokens\.css/);

});

test('demo dependency placeholders and resource hints cannot fetch the renderer before consent', () => {
  for (const file of ['web.html','ai-3d.html','platforms-showcase.html','scene-lab.html','embed/index.html','preview/index.html','preview/embed.html']) {
    const html = read(file);
    assert.doesNotMatch(html, /<link\b[^>]*(?:preload|prefetch)[^>]*(?:filament|sceneview\.js)/, file);
    const scripts = [...html.matchAll(/<script\b([^>]*)>/g)].map(m => m[1]);
    for (const attributes of scripts.filter(s => /filament|sceneview\.js/.test(s))) {
      assert.match(attributes, /type="text\/plain"/, file);
      assert.match(attributes, /data-scene-src=/, file);
      assert.doesNotMatch(attributes, /(?:^|\s)src=/, file);
    }
  }
  for (const file of ['view.html','open/index.html']) assert.match(read(file), /async function loadViewerScripts\(\) \{\s*await SVSceneGate.wait\(/, file);
});

test('sponsors read live tier terms and deduplicate active backers safely', async () => {
  const element = () => ({children: [], append(...items) {this.children.push(...items);}, replaceChildren(...items) {this.children = items;}, addEventListener() {}});
  const tiers = element(), members = element(), status = element();
  const responses = [
    {data: {collective: {tiers: {nodes: [{name: 'Backer', slug: 'backer', legacyId: 42, description: 'Current benefits', amount: {value: 5, currency: 'USD'}, interval: 'month'}]}}}},
    [{role: 'BACKER', name: ' Guest '}, {role: 'BACKER', name: 'SceneView for Android'}, {role: 'BACKER', name: 'SceneView project', profile: 'https://opencollective.com/sceneview/'}, {role: 'ADMIN', name: 'Admin'}, {role: 'BACKER', name: 'Backer', profile: 'https://opencollective.com/backer', image: 'javascript:alert(1)'}, {role: 'BACKER', name: 'Backer', profile: 'https://opencollective.com/backer'}, {role: 'BACKER', name: 'Inactive', isActive: false}]
  ];
  await runInNewContext(read('assets/sponsors.js'), {
    URL, Intl, AbortSignal,
    document: {createElement: element, querySelector: selector => ({'[data-oc-tiers]': tiers, '[data-oc-members]': members, '[data-oc-tier-status]': status}[selector])},
    fetch: async () => ({ok: true, json: async () => responses.shift()})
  });
  assert.equal(tiers.children.length, 1);
  assert.equal(tiers.children[0].children[1].textContent, '$5.00 / month');
  assert.equal(tiers.children[0].children[2].textContent, 'Current benefits');
  assert.equal(tiers.children[0].children[3].href, 'https://opencollective.com/sceneview/contribute/backer-42', 'Open Collective tier pages need slug-legacyId');
  assert.match(status.textContent, /does not buy support, private features or priority on issues/, 'live tiers replace the static note, so the status line must keep what a sponsorship does not buy');
  assert.equal(members.children.length, 1);
  assert.equal(members.children[0].children.length, 1, 'unsafe image URL must be omitted');
  assert.equal(members.children[0].children[0].textContent, 'Backer');
});

test('sponsor API failures retain the static fallback without stale terms or faces', async () => {
  let mutations = 0;
  await runInNewContext(read('assets/sponsors.js'), {
    URL, Intl, AbortSignal,
    document: {createElement() {mutations++;}, querySelector() {mutations++;}},
    fetch: async () => {throw new Error('Offline');}
  });
  assert.equal(mutations, 0);
  const fallback = staticHtml(read('sponsors.html'));
  assert.doesNotMatch(fallback, /\$\d|images\.opencollective\.com/);
});

test('one Demos entry leads to a focused index of core demos, and company pages are in every footer', () => {
  const index = read('demos/index.html');
  assert.doesNotMatch(index, /http-equiv="refresh"/);
  for (const href of ['/showcase.html', '/view.html', '/web-demo/', '/rerun/', '/true-size/'])
    assert.ok(index.includes('href="' + href + '"'), 'demos index ' + href);
  assert.doesNotMatch(index, /href="\/(?:playground|geometry-demo|scene-lab)\.html"/);
  for (const file of ['playground.html', 'view.html', 'showcase.html', 'geometry-demo.html', 'scene-lab.html', 'rerun/index.html']) {
    assert.match(read(file), /<a href="\/demos\/">All demos<\/a>/, file);
    assert.match(read(file).match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)[1], /href="\/demos\/" aria-current="page"/, file);
  }
  for (const file of ['index.html', 'docs.html', 'teams.html', 'companies.html', 'ai-3d.html', 'demos/index.html', 'shopify/index.html']) {
    const footer = read(file).match(/<footer\b[^>]*>([\s\S]*?)<\/footer>/)[1];
    for (const href of ['/demos/', '/companies.html', '/teams.html', '/ai-3d.html']) assert.ok(footer.includes('href="' + href + '"'), file + ' ' + href);
  }
  const shopify = read('shopify/index.html');
  assert.doesNotMatch(shopify, /aria-label="Main navigation"/);
  assert.match(shopify, /<nav aria-label="App navigation"><a href="#plans">Plans<\/a><a href="#faq">FAQ<\/a><\/nav>/);
  assert.match(shopify, /An app by the SceneView maintainers/);
});


test('the playground code tabs reuse the site pill tabs and its poster shows the model it opens on', () => {
  const playground = read('playground.html'), css = read('assets/v2.css');
  const tablist = playground.match(/<div class="([^"]*)" role="tablist" aria-label="Code language">([\s\S]*?)<\/div>/);
  // The bare .code-tablist fell through to chrome.css: 17 px text on a flat blue block.
  assert.equal(tablist[1], 'code-tabs-inline');
  const tabs = [...tablist[2].matchAll(/<button([^>]*)>/g)].map(m => m[1]);
  assert.equal(tabs.length, 2);
  for (const tab of tabs) assert.match(tab, /type="button" class="code-tab-btn"[^>]*role="tab"/);
  assert.match(css, /\n\.code-tabs-inline\{display:flex;[^}]*\}\n\.code-tab-btn\{[^}]*\}\n\.code-tab-btn\[aria-selected="true"\]\{/);
  // The gesture words appear once the scene answers: until then their place is kept, so the credit beside them wraps
  // the same way and a narrow stage does not grow when the scene appears.
  assert.match(playground, /<div class="stage-bottom"><span data-gesture-hint><\/span>/);
  // The place kept is the very text the device will show, fine or coarse pointer, as spatial.js picks it.
  const reserve = css.match(/\n\.stage-bottom>\[data-gesture-hint\]:empty::before\{content:"([^"]+)";visibility:hidden;\}\n@media\(pointer:coarse\)\{\.stage-bottom>\[data-gesture-hint\]:empty::before\{content:"([^"]+)";\}\}\n\.stage-bottom a\{text-align:right;/);
  const fine = reserve && [, reserve[1]], coarse = reserve && [, reserve[2]];
  assert.ok(fine && coarse, 'the hint keeps its place before the scene answers');
  const hint = read('assets/spatial.js').match(/matchMedia\('\(pointer: coarse\)'\)[\s\S]*?hint\.textContent = coarse \? '([^']+)' : '([^']+)';/);
  assert.deepEqual([coarse[1], fine[1]], [hint[1], hint[2]]);
  // Up to 1000 px the stage is narrow: the credit takes its own row under them, not a column beside them.
  const narrow = css.slice(css.indexOf('\n@media(max-width:1000px){'), css.indexOf('\n@media(max-width:760px){'));
  assert.match(narrow, /\n\.stage-bottom\{flex-wrap:wrap;\}\n\.stage-bottom a\{max-width:none;margin-left:auto;\}\}\n?$/);
  assert.match(css, /\.playground-code \.code-tabs-inline\{margin-bottom:var\(--space-12\);\}/);
  // The page opens on the phoenix; its poster, credit and canvas label say so.
  assert.match(playground, /<option value="phoenix" selected data-src="\/web-demo\/models\/phoenix_bird\.glb"/);
  assert.match(playground, /class="scene-poster playground-poster is-scene-frame" src="\/assets\/posters\/playground-phoenix\.webp"/);
  assert.match(playground, /<a data-model-credit href="https:\/\/sketchfab\.com\/3d-models\/phoenix-bird-844ba0cf144a413ea92c779f18912042">Animated Phoenix · NORBERTO-3D · CC BY 4\.0<\/a>/);
  assert.match(playground, /aria-label="Animated Phoenix rendered in 3D\./);
  assert.doesNotMatch(playground, /animated_dragon\.glb"\);|"https:\/\/sceneview\.dev\/web-demo\/models\/animated_dragon\.glb"\)/);
  // Every sample's poster is the scene's first frame with alpha, one file for both themes, shown whole where the
  // canvas draws (the old cover-cropped thumbnails and studio posters were cut and jumped to another size). Each is
  // rendered at the ratio where the fit turns from width-bound to height-bound: shown with contain, a wider stage
  // scales it by height as the fit does, a narrower one by width.
  const fitBox = {};
  require('node:vm').runInNewContext(read('assets/hero-fit.js'), fitBox);
  const turn = bounds => {
    const fitRadius = aspect => fitBox.SVHeroFit.fit(bounds, aspect).radius;
    let lo = 0.2, hi = 40;
    for (let i = 0; i < 60; i++) { const mid = (lo + hi) / 2; if (fitRadius(mid) > fitRadius(100) * (1 + 1e-9)) lo = mid; else hi = mid; }
    return hi;
  };
  // The animated samples' envelopes are baked; the others are framed on the loaded model's box.
  const envelopes = {phoenix: 'phoenix-bounds.json', dragon: 'dragon-bounds.json', rover: 'rover-bounds.json'};
  for (const name of ['phoenix', 'dragon', 'rover', 'dji', 'vespa', 'canon', 'triceratops']) {
    const webp = readFileSync(resolve(root, `assets/posters/playground-${name}.webp`));
    assert.equal(webp.toString('ascii', 12, 16), 'VP8X', name);
    assert.ok(webp[20] & 0x10, `the ${name} poster keeps its alpha`);
    const width = webp.readUIntLE(24, 3) + 1, height = webp.readUIntLE(27, 3) + 1;
    assert.equal(height, 960, `the ${name} poster is 960 px tall, like the others`);
    if (envelopes[name]) {
      const ratio = turn(JSON.parse(read(`assets/${envelopes[name]}`)));
      assert.ok(Math.abs(width / height / ratio - 1) < 0.01, `the ${name} poster ratio ${(width / height).toFixed(4)} is the fit's turn ${ratio.toFixed(4)}: re-render it if the bounds change`);
    }
  }
  const spatial = read('assets/spatial.js');
  assert.match(spatial, /const posters = Object\.fromEntries\(\['phoenix', 'dragon', 'rover', 'dji', 'vespa', 'canon', 'triceratops'\]\n\s+\.map\(name => \[name, `\/assets\/posters\/playground-\$\{name\}\.webp`\]\)\);/);
  assert.match(spatial, /const narrowPosters = \{dji: \[\[1, '\/assets\/posters\/playground-dji-square\.webp'\], \[1\.7, '\/assets\/posters\/playground-dji-mid\.webp'\]\]\};/);
  // The drone's renders for narrower stages, at 1 and 1.4: alpha, 960 px tall.
  for (const [file, width] of [['playground-dji-square.webp', 960], ['playground-dji-mid.webp', 1344]]) {
    const webp = readFileSync(resolve(root, 'assets/posters', file));
    assert.equal(webp.toString('ascii', 12, 16), 'VP8X', file);
    assert.ok(webp[20] & 0x10, `${file} keeps its alpha`);
    assert.deepEqual([webp.readUIntLE(24, 3) + 1, webp.readUIntLE(27, 3) + 1], [width, 960], file);
  }
  // Every <option> of the sample list has its poster.
  for (const value of [...playground.matchAll(/<option value="([a-z]+)"[^>]*data-src=/g)].map(match => match[1])) {
    assert.ok(existsSync(resolve(root, `assets/posters/playground-${value}.webp`)), `the ${value} sample has a scene-frame poster`);
  }
  assert.equal(existsSync(resolve(root, 'assets/posters/phoenix-web-light.webp')), false);
  assert.match(read('assets/chrome.css'), /body \.playground-poster\.is-scene-frame\{object-fit:contain;\}/);
  const v2 = read('assets/v2.css');
  // Without :has() the frame cannot keep its height: the poster then stays in the flow.
  assert.match(v2, /@supports selector\(:has\(\*\)\)\{\n\.lab-stage \.scene-viewport\.scene-pending>\.playground-poster\.is-scene-frame\{/);
  assert.match(v2, /\.lab-stage \.scene-viewport\.scene-pending>\.playground-poster\.is-scene-frame\{position:absolute;inset:0;width:100%;height:100%;object-fit:contain;\}/);
  assert.match(v2, /\.lab-stage \.scene-viewport\.scene-pending:has\(>\.playground-poster\.is-scene-frame\)>\.scene-activate\{position:absolute;bottom:/);
  assert.match(v2, /@media\(max-width:760px\)\{\.lab-stage \.scene-viewport\.scene-pending:has\(>\.playground-poster\.is-scene-frame\)\{height:min\(110vw,460px\)!important;\}\}/);
  // Neutral and Circuit leave the canvas transparent: the frame behind it is their backdrop, Neutral's following the
  // theme, Circuit's on its own night base. Dark and Light paint their wall in the canvas (data-backdrop).
  for (const env of ['neutral', 'circuit']) {
    assert.match(playground, new RegExp(`<button type="button" data-environment="${env}" data-ibl="[^"]+" aria-pressed`), `${env} sets no canvas backdrop`);
  }
  // The frame and a sample's poster (over the whole frame while its model loads) carry the same backdrop; while the
  // frame waits for "View in 3D", the poster lets the frame show through. scene-gate.css paints every poster with
  // --page in the lower "pages" layer.
  const poster = '.scene-viewport>.playground-poster';
  const rule = (prefix, env, body) => `\n${prefix}.lab-stage[data-environment="${env}"] .scene-viewport,${prefix}.lab-stage[data-environment="${env}"] ${poster}{background:${body};}`;
  const backdrops = [
    rule('', 'neutral', 'radial-gradient(ellipse 72% 65% at 50% 48%,#283044 0%,#151A26 68%,#0E121C 100%)'),
    rule('[data-theme=light] ', 'neutral', 'radial-gradient(ellipse 72% 65% at 50% 48%,#F3F6FB 0%,#E1E7F0 75%,#D3DCE8 100%)'),
    rule('', 'circuit', 'radial-gradient(ellipse 75% 60% at 50% 62%,rgba(37,99,235,.34) 0%,rgba(14,165,233,.12) 42%,#060A16 80%) #060A16'),
  ];
  // Dark and Light: the poster waits on the wall the canvas paints.
  for (const env of ['dark-studio', 'light-studio']) {
    const wall = playground.match(new RegExp(`data-environment="${env}" data-ibl="[^"]+" data-backdrop="(#[0-9A-F]{6})"`, 'i'))[1];
    backdrops.push(`\n.lab-stage[data-environment="${env}"] ${poster}{background:${wall};}`);
  }
  const waiting = '\n.lab-stage[data-environment] .scene-viewport.scene-pending>.playground-poster{background:none;}';
  for (const text of [...backdrops, waiting]) assert.ok(v2.includes(text), text.trim().slice(0, 90));
  // The waiting rule ties with the most specific backdrop ([data-theme=light] … neutral, 0-5-0): it must come after them.
  assert.ok(backdrops.every(text => v2.indexOf(text) < v2.indexOf(waiting)), 'the waiting frame shows through its poster');
  // All of them sit at the top of @layer components, above scene-gate.css (version_tree may add ?v= to its URL).
  assert.match(v2, /@import url\('\/assets\/scene-gate\.css(?:\?v=[\w.]+)?'\) layer\(pages\);/);
  const blank = source => source.replace(/\/\*[\s\S]*?\*\/|"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)*'/g, match => ' '.repeat(match.length));
  const blocksAround = (source, at) => {
    const stack = [];
    for (let i = 0, head = 0; i < at; i++) {
      if (source[i] === '{') { stack.push(source.slice(head, i).trim()); head = i + 1; }
      else if (source[i] === '}') { stack.pop(); head = i + 1; }
      else if (source[i] === ';') head = i + 1;
    }
    return stack;
  };
  const bare = blank(v2);
  for (const text of [...backdrops, waiting]) {
    assert.deepEqual(blocksAround(bare, v2.indexOf(text) + 1), ['@layer components'], `${text.trim().slice(0, 60)} sits in @layer components`);
  }
  assert.match(read('assets/scene-gate.css'), /\.scene-poster\{[^}]*background:var\(--page\)/);
});

test('product catalogue copy matches its unique sample cards', () => {
  const viewer = read('view.html');
  const cards = [...viewer.matchAll(/<[^>]*class="[^"]*\bvp-sample\b[^"]*"[^>]*data-sample="([^"]+)"/g)];
  assert.equal(cards.length, 63);
  assert.equal(new Set(cards.map(match => match[1])).size, cards.length);
  for (const html of [viewer, read('playground.html')]) {
    assert.match(html, new RegExp(`\\b${cards.length} models\\b`));
    // The count includes samples, museum pieces and a sci-fi drone: never call all of them real products.
    assert.doesNotMatch(html, /\b\d+ real products\b/);
  }
  // Catalogue tiles carry no USDZ, so AR is promised on Android only.
  assert.doesNotMatch(viewer, /in AR on your phone/);
});

test('public claims stay within what ships and what is measured', () => {
  const ai3d = read('ai-3d.html'), web = read('web.html'), geometry = read('geometry-demo.html');
  // The MCP terminal shows the server's real stderr banner, never an invented tool count.
  assert.doesNotMatch(ai3d, /tools available|MCP server started/);
  const banner = ai3d.match(/\[sceneview-mcp\] ([^<]+)</)[1];
  const mcpSource = readFileSync(resolve(__dirname, '../mcp/src/index.ts'), 'utf8').replace(/`\s*\+\s*`/g, '');
  assert.ok(mcpSource.includes('`[sceneview-mcp] ' + banner + '`'), banner);
  assert.doesNotMatch(ai3d, /Live demos of AI-powered 3D model generation/);
  // sceneview-web on npm has no WebXR and no Kotlin/JS artifact on Maven Central.
  for (const html of [web, home]) assert.doesNotMatch(html, /Kotlin\/JS package|WebXR placement/);
  assert.doesNotMatch(web, /~210 KB|~50 lines|One Line 3D|Fully supported/);
  // Geometry is a hand-written WebGL2 sketch: it must not claim SceneView.
  assert.doesNotMatch(geometry, /Powered by <a href="https:\/\/sceneview\.dev"|SceneView procedural 3D geometry renderer/);
  assert.match(geometry, /Standalone WebGL2 sketch/);
  assert.doesNotMatch(read('showcase.html'), /KMP geometry API/);
  // Home: no AR physics, the allowed star wording, and only two donation buttons.
  assert.doesNotMatch(home, /ARCore physics|hallucinating/);
  assert.match(home, /more than 1,400 stars on GitHub/);
  const fund = home.match(/<div class="fund-actions">([\s\S]*?)<\/div>/)[1];
  assert.deepEqual([...fund.matchAll(/<a\b[^>]*href="([^"]+)"/g)].map(m => m[1]), ['https://opencollective.com/sceneview', 'https://github.com/sponsors/sceneview']);
  // Open Collective backers are people only.
  assert.doesNotMatch(read('sponsors.html'), /people and companies/);
  assert.match(read('js/sceneview.js'), /@license Apache-2\.0/);
});

test('SDK telemetry and public website analytics are disclosed separately', () => {
  assert.match(companies, /Zero SDK telemetry/);
  assert.match(companies, /SDK libraries collect nothing; the web package fetches its default lighting from the SceneView website \(its GitHub Pages address or sceneview\.dev, depending on the release\)[\s\S]*?href="#data"[\s\S]*?cookie-free, ad-free Google Analytics 4 page counts[\s\S]*?DNT\/GPC[\s\S]*?class="text-link" href="\/privacy\.html"/);
  assert.match(read('privacy.html'), /id="website"[\s\S]*?Public pages on this website use Google Analytics 4/);
});

test('website GA4 counts each page view without storing anything and respects browser opt-outs', () => {
  function analyticsFixture(signals = {}, {referrer = '', href = 'https://sceneview.dev/', cookieJar = true, sent, framed = false} = {}) {
    // A document whose cookie jar lives on the prototype, like a browser's, holding the
    // two-year `_ga` cookies a visitor from before 6 December may still have.
    class Document {}
    const jar = new Map([['_ga', 'GA1.1.111.222'], ['theme', 'dark'], ['_ga_HX1JWGSMTH', 'GS2.1.s1']]);
    if (cookieJar) Object.defineProperty(Document.prototype, 'cookie', {configurable:true,
      get() { return [...jar].map(([name, value]) => `${name}=${value}`).join('; '); },
      set(value) {
        const [pair, ...attributes] = String(value).split(';');
        const name = pair.split('=')[0].trim();
        if (attributes.some(a => /^\s*max-age=0\s*$/i.test(a))) jar.delete(name);
        else jar.set(name, pair.slice(pair.indexOf('=') + 1));
      }});
    const url = new URL(href);
    const appended = [], events = {}, replaced = [], window = {location:{pathname:url.pathname, origin:url.origin, href, hostname:url.hostname, search:url.search, hash:url.hash},
      history:{state:null, replaceState:(state, title, address) => replaced.push(address)}};
    window.self = window; window.top = framed ? {} : window;
    const document = Object.assign(new Document(), {
      head:{appendChild:node => appended.push(node)}, createElement:() => ({}), referrer,
      addEventListener:(type, cb) => {events[type] = cb;}, querySelectorAll:() => []
    });
    if (sent) {
      window.fetch = (resource, init) => sent.push({url:resource, body:init && init.body});
      signals = {...signals, sendBeacon:(url, data) => sent.push({url, body:data})};
    }
    runInNewContext(read('assets/analytics.js'), {window, document, navigator:signals, location:window.location, URL, URLSearchParams, Date, Document, setTimeout, clearTimeout, encodeURIComponent, decodeURIComponent});
    return {window, appended, document, replaced, navigator:signals, stored:() => [...jar].map(([name, value]) => `${name}=${value}`).join('; ')};
  }
  const active = analyticsFixture();
  assert.equal(active.appended.length, 1);
  const calls = active.window.dataLayer.map(args => Array.from(args));
  assert.deepEqual(calls[0].slice(0, 2), ['consent', 'default']);
  assert.deepEqual({...calls[0][2]}, {analytics_storage:'granted', ad_storage:'denied', ad_user_data:'denied', ad_personalization:'denied'});
  const config = calls.find(args => args[0] === 'config');
  assert.ok(calls.indexOf(config) > 0);
  assert.match(config[2].client_id, /^\d+\.\d+$/);
  assert.equal(config[2].cookie_expires, 1);
  assert.equal(config[2].allow_google_signals, false);
  assert.equal(config[2].page_location, 'https://sceneview.dev/');
  assert.equal(config[2].page_referrer, '', 'no referrer: an empty one, so the tag does not read document.referrer itself');
  // Old `_ga` cookies are expired on load; the tag's writes go nowhere and its reads get a
  // fresh random `_ga`, never an old one; other cookies pass.
  assert.equal(active.stored(), 'theme=dark');
  active.document.cookie = '_ga=GA1.1.1.2; max-age=63072000';
  active.document.cookie = '_ga_HX1JWGSMTH=GS2.1.s1; max-age=63072000';
  active.document.cookie = 'lang=en';
  assert.equal(active.stored(), 'theme=dark; lang=en');
  assert.match(active.document.cookie, /^theme=dark; lang=en; _ga=GA1\.1\.\d+\.\d+$/);
  assert.notEqual(active.document.cookie, active.document.cookie);
  assert.notEqual(analyticsFixture().window.dataLayer.find(args => args[0] === 'config')[2].client_id, config[2].client_id);
  // Neither the page's nor the referring page's query string or fragment is sent.
  const fromViewer = analyticsFixture({}, {href:'https://sceneview.dev/docs/?q=token#install', referrer:'https://sceneview.dev/view.html?url=https%3A%2F%2Fsigned.example%2Fm.glb%3Fsig%3D1#top'});
  const viewerConfig = fromViewer.window.dataLayer.find(args => args[0] === 'config')[2];
  assert.equal(viewerConfig.page_location, 'https://sceneview.dev/docs/');
  assert.equal(viewerConfig.page_referrer, 'https://sceneview.dev/view.html');
  // Hits leave with no query string or fragment in any page or referrer address, whether GA4
  // put them in the request URL or batched them in its body; other requests are untouched.
  const sent = [];
  const transport = analyticsFixture({}, {sent});
  const collect = 'https://region1.google-analytics.com/g/collect?v=2&tid=G-HX1JWGSMTH&dl=' + encodeURIComponent('https://sceneview.dev/view.html?url=https://signed.example/m.glb?sig=1#top') + '&dr=' + encodeURIComponent('https://sceneview.dev/docs/?h=term') + '&en=page_view';
  transport.window.fetch(collect, {method:'POST', body:'en=page_view&dl=' + encodeURIComponent('https://sceneview.dev/docs/b/?h=secret+term') + '&dr=' + encodeURIComponent('https://sceneview.dev/docs/a/#x') + '\nen=scroll&epn.percent_scrolled=90'});
  transport.navigator.sendBeacon(collect, 'en=page_view&dl=' + encodeURIComponent('https://sceneview.dev/embed/?url=a&theme=dark'));
  transport.window.fetch('https://sceneview.dev/api/?token=1');
  // GA4's own site search lifts `q` and the like from the address: its term is dropped too.
  transport.window.fetch('https://region1.google-analytics.com/g/collect?v=2&en=view_search_results&ep.search_term=findme&dl=' + encodeURIComponent('https://sceneview.dev/docs/?q=findme'), {body:'en=page_view\nen=view_search_results&ep.search_term=findme&epn.x=1'});
  assert.doesNotMatch(sent[3].url + '\n' + sent[3].body, /findme/);
  assert.match(sent[3].url, /[?&]en=view_search_results(&|$)/);
  assert.match(sent[3].body, /\nen=view_search_results&epn\.x=1$/);
  const addresses = hit => [...new URL(hit.url).searchParams, ...String(hit.body || '').split('\n').flatMap(line => [...new URLSearchParams(line)])].filter(([k]) => k === 'dl' || k === 'dr').map(([, v]) => v);
  assert.deepEqual(addresses(sent[0]), ['https://sceneview.dev/view.html', 'https://sceneview.dev/docs/', 'https://sceneview.dev/docs/b/', 'https://sceneview.dev/docs/a/']);
  assert.deepEqual(addresses(sent[1]), ['https://sceneview.dev/view.html', 'https://sceneview.dev/docs/', 'https://sceneview.dev/embed/']);
  assert.match(sent[0].url, /&en=page_view$/);
  assert.match(sent[0].body, /\nen=scroll&epn\.percent_scrolled=90$/);
  assert.equal(sent[2].url, 'https://sceneview.dev/api/?token=1');
  // An outbound click reports the link it followed: a model's address and name stay out of it,
  // and other links keep the query their reports rely on.
  const store = 'https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera&referrer=utm_source%3Dsceneview';
  for (const link of ['https://ar.sceneview.dev/open?url=https%3A%2F%2Fsigned.example%2Fsecret.stl&unit=mm&name=Secret', 'https://sceneview.dev/view?model=secret', store]) {
    transport.window.fetch('https://region1.google-analytics.com/g/collect?v=2&en=click&ep.link_url=' + encodeURIComponent(link) + '&ep.outbound=true', {});
  }
  assert.deepEqual(sent.slice(4).map(hit => new URL(hit.url).searchParams.get('ep.link_url')), ['https://ar.sceneview.dev/open', 'https://sceneview.dev/view', store]);
  assert.match(sent[4].url, /&ep\.outbound=true$/);
  // Without a cookie jar to guard, analytics storage stays denied.
  const unguarded = analyticsFixture({}, {cookieJar:false});
  assert.equal(unguarded.window.dataLayer.find(args => args[0] === 'consent')[2].analytics_storage, 'denied');
  for (const signals of [{doNotTrack:'1'}, {globalPrivacyControl:true}, {msDoNotTrack:'1'}]) {
    const optedOut = analyticsFixture(signals);
    assert.equal(optedOut.appended.length, 0);
    assert.equal(optedOut.window.dataLayer, undefined);
  }
  // A visitor sent on from the old address (theme.js) brings the origin of the page that sent
  // them: it is reported as the referrer, and leaves the address bar before anything reads it.
  const carriedFrom = (href, referrer, signals = {}) => {
    const run = analyticsFixture(signals, {href, referrer});
    const config = (run.window.dataLayer || []).find(args => args[0] === 'config');
    return {replaced:run.replaced, referrer:config && config[2].page_referrer, location:config && config[2].page_location};
  };
  assert.deepEqual(carriedFrom('https://sceneview.dev/docs/?sv_from=https%3A%2F%2Fwww.google.com%2F#install', 'https://sceneview.github.io/'),
    {replaced:['/docs/#install'], referrer:'https://www.google.com/', location:'https://sceneview.dev/docs/'});
  assert.deepEqual(carriedFrom('https://sceneview.dev/view.html?url=a.glb&sv_from=https%3A%2F%2Fchatgpt.com%2F', 'https://sceneview.github.io/'),
    {replaced:['/view.html?url=a.glb'], referrer:'https://chatgpt.com/', location:'https://sceneview.dev/view.html'});
  assert.deepEqual(carriedFrom('https://sceneview.dev/docs/?sv_from=android-app%3A%2F%2Fcom.google.android.gm%2F', 'https://sceneview.github.io/'),
    {replaced:['/docs/'], referrer:'android-app://com.google.android.gm/', location:'https://sceneview.dev/docs/'});
  // The rest of the address is kept exactly as it was.
  assert.deepEqual(carriedFrom('https://sceneview.dev/view.html?a=b%20c&sv_from=https%3A%2F%2Fwww.google.com%2F&debug#x', 'https://sceneview.github.io/').replaced,
    ['/view.html?a=b%20c&debug#x']);
  // Anything but a bare origin is dropped, and the old address sent nobody: a direct visit.
  for (const value of ['', 'https%3A%2F%2Fevil.example%2Fpage%3Fx%3D1', 'https%3A%2F%2Fx%5Cspam%2F', 'javascript%3Aalert(1)%2F', 'https%3A%2F%2Fuser%40evil.example%2F', '%E0%A4%A']) {
    assert.deepEqual(carriedFrom('https://sceneview.dev/?sv_from=' + value, 'https://sceneview.github.io/'),
      {replaced:['/'], referrer:'', location:'https://sceneview.dev/'}, value);
  }
  assert.deepEqual(carriedFrom('https://sceneview.dev/docs/', 'https://sceneview.github.io/docs/'),
    {replaced:[], referrer:'', location:'https://sceneview.dev/docs/'});
  // Only believed on arrival from the old address (or with no referrer): a link elsewhere that
  // carries it does not change who sent the visitor.
  assert.deepEqual(carriedFrom('https://sceneview.dev/?sv_from=https%3A%2F%2Fspam.example%2F', 'https://news.example/item?id=1'),
    {replaced:['/'], referrer:'https://news.example/item', location:'https://sceneview.dev/'});
  assert.deepEqual(carriedFrom('https://sceneview.dev/?sv_from=https%3A%2F%2Fwww.google.com%2F', ''),
    {replaced:['/'], referrer:'https://www.google.com/', location:'https://sceneview.dev/'});
  assert.deepEqual(carriedFrom('https://sceneview.dev/', 'https://news.example/item?id=1'),
    {replaced:[], referrer:'https://news.example/item', location:'https://sceneview.dev/'});
  // No referrer is passed as an empty one: left out, the tag would read document.referrer.
  assert.deepEqual(carriedFrom('https://sceneview.dev/', ''), {replaced:[], referrer:'', location:'https://sceneview.dev/'});
  assert.deepEqual(carriedFrom('https://sceneview.dev/', 'android-app://com.discord/'), {replaced:[], referrer:'android-app://com.discord/', location:'https://sceneview.dev/'});
  // Opted out, the address is still cleaned, and nothing is sent.
  assert.deepEqual(carriedFrom('https://sceneview.dev/?sv_from=https%3A%2F%2Fwww.google.com%2F', '', {doNotTrack:'1'}), {replaced:['/'], referrer:undefined, location:undefined});
  // On the old address the page is about to leave for sceneview.dev, which counts it: nothing
  // here. A page of the old address shown in a frame stays where it is, and is counted.
  const leaving = analyticsFixture({}, {href:'https://sceneview.github.io/docs/'});
  assert.equal(leaving.appended.length, 0);
  assert.equal(leaving.window.dataLayer, undefined);
  // A /go/* page there does not move on by itself: it is already on its way to sceneview.dev,
  // whose /go/* page counts the visit and moves on. Opted out, the callback still runs.
  let movedOn = 0;
  leaving.window.gtag('event', 'go_redirect', {event_callback:() => movedOn++});
  assert.equal(movedOn, 0);
  analyticsFixture({doNotTrack:'1'}).window.gtag('event', 'go_redirect', {event_callback:() => movedOn++});
  assert.equal(movedOn, 1);
  const framedOld = analyticsFixture({}, {href:'https://sceneview.github.io/view.html', framed:true});
  assert.equal(framedOld.appended.length, 1);
  assert.equal(framedOld.window.dataLayer.find(args => args[0] === 'config')[2].page_location, 'https://sceneview.github.io/view.html');
});

test('MkDocs analytics partial honours DNT/GPC, keeps feedback and search, and leaves instant nav to GA4', () => {
  const partial = readFileSync(resolve('docs/overrides/partials/integrations/analytics/google.html'), 'utf8');
  assert.match(partial, /<script src="\/assets\/analytics\.js"><\/script>/);
  assert.doesNotMatch(partial, /googletagmanager\.com\/gtag\/js/);
  assert.match(readFileSync(resolve('docs/mkdocs.yml'), 'utf8'), /feedback:\s*\n\s*title: Was this page helpful\?/);
  const inline = partial.match(/<script id="__analytics">([\s\S]*?)<\/script>/)[1]
    .replace('{{ config.extra.analytics.property }}', 'G-HX1JWGSMTH');
  function docsFixture(signals = {}) {
    const appended = [], domListeners = {}, notes = {'1':{hidden:true},'0':{hidden:true}}, feedbackBtns = [0,1].map(i => {
      const b = {attributes:{'data-md-value':String(i)}, listeners:{}, addEventListener(t, cb){this.listeners[t]=cb;}, getAttribute(k){return this.attributes[k];}};
      return b;
    });
    const feedbackForm = {hidden:true, firstElementChild:{disabled:false}, querySelectorAll:()=>feedbackBtns, querySelector:s=>notes[s.match(/'(\d)'/)[1]]};
    const searchQuery = {value:'anchor', listeners:{}, addEventListener(t, cb){this.listeners[t]=cb;}};
    const doc = {
      head:{appendChild:n=>appended.push(n)}, createElement:()=>({}),
      addEventListener:(t, cb)=>{domListeners[t]=cb;}, querySelectorAll:()=>[],
      location:{pathname:'/docs/nodes/'}, forms:{feedback:feedbackForm, search:{query:searchQuery}}
    };
    const win = {location:{pathname:'/docs/', origin:'https://sceneview.dev', href:'https://sceneview.dev/docs/'}};
    let docSub;
    runInNewContext(read('assets/analytics.js'), {window:win, document:doc, navigator:signals, location:win.location, URL, Date, setTimeout, clearTimeout});
    runInNewContext(inline + '\n__md_analytics();', {
      window:win, document:doc,
      document$:{subscribe:cb=>{docSub=cb;}},
      location$:{subscribe:()=>assert.fail('the partial sends nothing per navigation: GA4 counts history changes itself')}
    });
    domListeners.DOMContentLoaded();
    docSub();
    assert.equal(feedbackForm.hidden, false);
    feedbackBtns[0].listeners.click.call(feedbackBtns[0], {preventDefault(){}});
    assert.equal(feedbackForm.firstElementChild.disabled, true);
    assert.equal(notes['0'].hidden, false);
    searchQuery.listeners.blur.call(searchQuery);
    return {win, appended};
  }
  const optedOut = docsFixture({doNotTrack:'1'});
  assert.equal(optedOut.appended.length, 0);
  assert.equal(optedOut.win.dataLayer, undefined);
  const active = docsFixture();
  assert.equal(active.appended.length, 1);
  const calls = active.win.dataLayer.map(a => Array.from(a));
  assert.ok(calls.some(c => c[0] === 'event' && c[1] === 'feedback' && c[2].data === '0'));
  assert.ok(calls.some(c => c[0] === 'event' && c[1] === 'search' && c[2].search_term === 'anchor'));
  // One `config`, from the loader: GA4 counts instant-navigation pages itself on each history
  // change, and a second `config` would send nothing (checked in Chrome).
  assert.equal(calls.filter(c => c[0] === 'config').length, 1);
});

test('/open/ initializes route without TDZ, shares one viewer across drops and guards stale rejections', async () => {
  const html = read('open/index.html');
  const script = html.match(/<script type="module">([\s\S]*?)<\/script>/)[1];
  const makeEl = () => ({hidden:false, textContent:'', innerHTML:'', className:'', classList:{add(){}, remove(){}}, setAttribute(){}, querySelector:()=>({hidden:false})});
  const elements = new Map();
  const getEl = id => { if (!elements.has(id)) elements.set(id, makeEl()); return elements.get(id); };
  const winEvents = {}, created = [], loaded = [], revoked = [];
  let blobN = 0, resolveCreate;
  const viewer = {async loadModel(u){loaded.push(u); if (u.includes('bad')) throw new Error('broken');}};
  const scope = {
    location:{search:'?url=https%3A%2F%2Fexample.com%2Ffirst.glb', href:'https://sceneview.dev/open/?url=https%3A%2F%2Fexample.com%2Ffirst.glb', hash:'', replace(){}},
    navigator:{userAgent:'Desktop', platform:'MacIntel', maxTouchPoints:0},
    URL:Object.assign(function(u, b){return new URL(u, b);}, {createObjectURL:()=>`blob:${++blobN}`, revokeObjectURL:u=>revoked.push(u)}),
    Blob:class{}, URLSearchParams, Set, Map, Uint8Array, TextDecoder, Promise, Error, console:{error(){}, warn(){}},
    setTimeout, clearTimeout, atob, btoa,
    window:{addEventListener(t, cb){winEvents[t]=cb;}},
    document:{hidden:false, getElementById:getEl, querySelectorAll:()=>[], head:{appendChild(){}}, createElement:()=>({onload:null, onerror:null})},
    SVSceneGate:{async wait(){}},
    SceneView:{create(id, opts){created.push([id, opts]); return new Promise(r => {resolveCreate = r;});}},
    fetch:async u => ({ok:true, arrayBuffer:async () => new Uint8Array([0x67,0x6c,0x54,0x46]).buffer})
  };
  scope.window.SVSceneGate = scope.SVSceneGate;
  scope.window.SceneView = scope.SceneView;
  // Execute the module script with static import replaced by a no-op stub: no TDZ throw on ?url=.
  const runnable = script.replace("await import('../js/qrcode-min.js')", "Promise.resolve({renderQrSvg:()=>''})");
  // Load viewer scripts immediately in stub.
  scope.document.createElement = () => { const el = {}; queueMicrotask(() => el.onload?.()); return el; };
  runInNewContext(`(async () => {\n${runnable}\n})()`, scope);
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(created.length, 1);
  // Overlapping drop B while create() is still pending shares the single create() call.
  let resolveBufA, resolveBufB;
  winEvents.drop({preventDefault(){}, dataTransfer:{files:[{name:'bad.glb', arrayBuffer:()=>new Promise(r=>{resolveBufA=r;})}]}});
  winEvents.drop({preventDefault(){}, dataTransfer:{files:[{name:'good.glb', arrayBuffer:()=>new Promise(r=>{resolveBufB=r;})}]}});
  resolveCreate(viewer);
  resolveBufB(new Uint8Array([0x67,0x6c,0x54,0x46]).buffer);
  await new Promise(setImmediate); await new Promise(setImmediate);
  resolveBufA(new Uint8Array([0x67,0x6c,0x54,0x46]).buffer);
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(created.length, 1, 'overlapping drops must reuse single SceneView.create');
  assert.deepEqual(loaded, ['blob:1']);
  assert.equal(getEl('viewer-status').hidden, true, 'superseded drop A must not show an error over B');
  // Second subsequent drop reuses activeViewer and revokes blob:1.
  winEvents.drop({preventDefault(){}, dataTransfer:{files:[{name:'next.glb', arrayBuffer:async()=>new Uint8Array([0x67,0x6c,0x54,0x46]).buffer}]}});
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(created.length, 1);
  assert.deepEqual(loaded, ['blob:1', 'blob:2']);
  assert.ok(revoked.includes('blob:1'));
});

test('/open/ downloads a linked model once, and a phone opts in before the download', async () => {
  const script = read('open/index.html').match(/<script type="module">([\s\S]*?)<\/script>/)[1]
    .replace("await import('../js/qrcode-min.js')", "Promise.resolve({renderQrSvg:()=>''})");
  // A minimal GLB: 12-byte header, then the JSON chunk.
  const glb = gltf => {
    let json = new TextEncoder().encode(JSON.stringify(gltf));
    const pad = (4 - json.length % 4) % 4, out = new Uint8Array(20 + json.length + pad), view = new DataView(out.buffer);
    view.setUint32(0, 0x46546C67, true); view.setUint32(4, 2, true); view.setUint32(8, out.length, true);
    view.setUint32(12, json.length + pad, true); view.setUint32(16, 0x4E4F534A, true);
    out.set(json, 20); out.fill(0x20, 20 + json.length);
    return out.buffer;
  };
  async function open(buffer, {still = false, gate = async () => {}} = {}) {
    const makeEl = () => ({hidden:false, textContent:'', innerHTML:'', className:'', classList:{add(){}, remove(){}}, setAttribute(){}, querySelector:()=>({hidden:false})});
    const elements = new Map(), getEl = id => { if (!elements.has(id)) elements.set(id, makeEl()); return elements.get(id); };
    const order = [], loaded = [], winEvents = {};
    let blobN = 0;
    const scope = {
      location:{search:'?url=https%3A%2F%2Fexample.com%2Fcar.glb', href:'https://sceneview.dev/open/?url=https%3A%2F%2Fexample.com%2Fcar.glb', hash:'', replace(){}},
      navigator:{userAgent:'Desktop', platform:'MacIntel', maxTouchPoints:0},
      URL:Object.assign(function(u, b){return new URL(u, b);}, {createObjectURL:()=>`blob:${++blobN}`, revokeObjectURL(){}}),
      Blob:class{}, URLSearchParams, Set, Map, Uint8Array, TextDecoder, Promise, Error, console:{error(){}, warn(){}},
      setTimeout, clearTimeout, atob, btoa,
      window:{addEventListener(t, cb){ winEvents[t] = cb; }},
      document:{hidden:false, getElementById:getEl, querySelectorAll:()=>[], head:{appendChild(){}}, createElement:() => { const el = {}; queueMicrotask(() => el.onload?.()); return el; }},
      SVSceneGate:{still:() => still, wait(){ order.push('gate'); return gate(); }},
      SceneView:{async create(){ return {async loadModel(u){ loaded.push(u); }}; }},
      fetch:async u => { order.push('fetch ' + u); return {ok:true, arrayBuffer:async () => buffer}; }
    };
    scope.window.SVSceneGate = scope.SVSceneGate; scope.window.SceneView = scope.SceneView;
    runInNewContext(`(async () => {\n${script}\n})()`, scope);
    for (let i = 0; i < 6; i++) await new Promise(setImmediate);
    return {order, loaded, winEvents, status: getEl('viewer-status-text').textContent, source: () => getEl('viewer-source').textContent};
  }
  // Self-contained GLB: one download, and the viewer gets those bytes.
  let run = await open(glb({asset:{version:'2.0'}, buffers:[{byteLength:0}]}));
  assert.deepEqual(run.order.filter(o => o.startsWith('fetch')), ['fetch https://example.com/car.glb']);
  assert.deepEqual(run.loaded, ['blob:1']);
  assert.doesNotMatch(run.source(), /3MF/, 'a GLB is not labelled as a converted 3MF');
  // A GLB that points at an external texture keeps its URL, so the texture still resolves.
  run = await open(glb({asset:{version:'2.0'}, images:[{uri:'paint.png'}]}));
  assert.deepEqual(run.loaded, ['https://example.com/car.glb']);
  // A phone: the opt-in comes before the download.
  run = await open(glb({asset:{version:'2.0'}}), {still: true});
  assert.equal(run.order[0], 'gate');
  assert.equal(run.order[1], 'fetch https://example.com/car.glb');
  // A file dropped while the link waits on the opt-in: after the tap, only the file loads.
  let openGate;
  const pending = new Promise(r => { openGate = r; });
  run = await open(glb({asset:{version:'2.0'}}), {still: true, gate: () => pending});
  assert.match(run.status, /Select View in 3D/);
  const dropped = glb({asset:{version:'2.0'}});
  run.winEvents.drop({preventDefault(){}, dataTransfer:{files:[{name:'dropped.glb', arrayBuffer:async () => dropped}]}});
  for (let i = 0; i < 4; i++) await new Promise(setImmediate);
  openGate();
  for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  assert.equal(run.order.filter(o => o.startsWith('fetch')).length, 0, 'the superseded link never downloads');
  assert.deepEqual(run.loaded, ['blob:1']);
  assert.match(read('assets/v2.css'), /:is\(#viewer-stage,#vp-stage\)\.scene-pending>\.scene-activate\{position:absolute;top:50%/);
  assert.match(read('assets/v2.css'), /#viewer-stage\.scene-pending #viewer-status\{justify-content:flex-end;/);
});

test('/view: the View in 3D button sits on the stage, not under the canvas it clips', () => {
  // Shared /view links on a phone wait for the tap: the button is appended to the canvas's parent.
  const page = read('view.html'), css = read('assets/v2.css'), sheet = read('assets/pages/view.css');
  assert.match(page, /<div class="vp-stage" id="vp-stage">\s*<canvas id="vp-canvas"/);
  assert.match(page, /SVSceneGate\.wait\(["']vp-canvas["']\)/);
  // The stage clips its overflow and the canvas fills it: a button left in the flow is invisible.
  assert.match(sheet, /\.vp-stage\{[^}]*overflow:hidden/);
  const rule = css.match(/:is\(([^)]*#vp-stage[^)]*)\)\.scene-pending>\.scene-activate\{([^}]*)\}/);
  assert.ok(rule && rule[1].split(',').includes('#vp-stage'), 'the stage of /view positions the opt-in');
  assert.match(rule[2], /position:absolute;top:50%;left:50%;transform:translate\(-50%,-50%\)/);
  assert.match(rule[2], /z-index:2/);
});

test('pages that open a model from a visitor\'s URL let the browser fetch it from any https host', () => {
  // /preview/embed accepted any https model URL, but its connect-src listed only sceneview.dev, jsDelivr and Sketchfab:
  // a model on another host was blocked and the page said it could not load. Every policy a page declares counts.
  for (const file of ['preview/embed.html', 'preview/index.html', 'embed/index.html', 'view.html', 'open/index.html', 'playground.html']) {
    const policies = [...read(file).matchAll(/<meta\b(?=[^>]*\bhttp-equiv="Content-Security-Policy")[^>]*\bcontent="([^"]+)"/gi)];
    assert.ok(policies.length > 0, `${file} declares its policy`);
    for (const [, policy] of policies) {
      const connect = policy.split(';').map(part => part.trim().split(/\s+/)).find(([name]) => name === 'connect-src');
      assert.ok(connect && connect.includes('https:') && connect.includes('blob:'), `${file}: connect-src allows https: and blob:`);
    }
  }
  // The embed opens an https link to a .glb or .gltf, or one on its own origin (a dev server over http).
  const embed = read('preview/embed.html');
  const script = embed.match(/<script>\s*(var params = new URLSearchParams[\s\S]*?)<\/script>/)[1];
  const opens = (search, origin = 'https://sceneview.dev') => {
    const shown = [], nodes = {'missing-model': {hidden: false}, 'viewer-frame': {hidden: true}};
    const location = {search, origin};
    require('node:vm').runInNewContext(script, {URL, URLSearchParams, location, window: {location},
      document: {getElementById: id => nodes[id]}, SVSceneGate: {modelViewer: (id, url) => shown.push(url)}});
    assert.equal(nodes['viewer-frame'].hidden, shown.length === 0);
    return shown[0] || null;
  };
  const duck = 'https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/Duck/glTF-Binary/Duck.glb';
  assert.equal(opens(`?model=${encodeURIComponent(duck)}`), duck);
  assert.equal(opens('?url=https://models.example/Duck.gltf?v=2'), 'https://models.example/Duck.gltf?v=2');
  assert.equal(opens('?model=http://models.example/Duck.glb'), null);
  assert.equal(opens('?model=https://models.example/Duck.usdz'), null);
  assert.equal(opens('?model=/models/Duck.glb'), null);
  assert.equal(opens('?model=https://models.example/Duck.GLTF'), 'https://models.example/Duck.GLTF');
  assert.equal(opens('?model=blob:https://sceneview.dev/Duck.glb'), null);
  assert.equal(opens('?model=javascript:alert(1)//x.glb'), null);
  assert.equal(opens('?model=http://localhost:8000/models/Duck.glb', 'http://localhost:8000'), 'http://localhost:8000/models/Duck.glb');
  assert.match(embed, /Supply a valid https model URL/);
  // A .gltf from another host keeps its own buffers and textures: the scene gate packs it with model-input.js.
  assert.match(embed, /<script src="\/assets\/scene-gate\.js(?:\?v=[\w.]+)?"><\/script><script src="\/assets\/model-input\.js(?:\?v=[\w.]+)?"><\/script>/);
});

test('/preview/embed: the View in 3D button sits on the canvas frame, not after a full-screen hidden canvas', () => {
  // The button and a catalogue poster go to the canvas's parent. With the canvas straight in
  // <body>, the button landed below a 100vh hidden canvas, past the first screen of a phone.
  const page = read('preview/embed.html'), css = read('assets/v2.css'), sheet = read('assets/pages/preview-embed.css');
  assert.match(page, /<div id="viewer-frame" hidden><canvas id="viewer"><\/canvas><\/div>/);
  assert.match(page, /getElementById\('viewer-frame'\)\.hidden = false;\s*SVSceneGate\.modelViewer\('viewer',/);
  const rule = css.match(/:is\(([^)]*#viewer-frame[^)]*)\)\.scene-pending>\.scene-activate\{([^}]*)\}/);
  assert.ok(rule && rule[1].split(',').includes('body[data-sheet-preview-embed] #viewer-frame'), 'the frame of /preview/embed positions the opt-in');
  assert.match(rule[2], /position:absolute;top:50%;left:50%;transform:translate\(-50%,-50%\)/);
  // The poster lies over the canvas, and the frame keeps its height if the canvas is removed on an error.
  // It keeps the page color once the scene runs, as before: a transparent frame showed the browser's dark gray.
  assert.match(sheet, /#viewer-frame\{position:relative;min-height:100vh;background:var\(--page\);\}/);
  // An iframe viewer: no site header or footer around the 100vh canvas.
  assert.doesNotMatch(page, /class="masthead"|class="site-footer"/);
  assert.match(sheet, /#viewer-frame>\.scene-poster\{position:absolute;inset:0;/);
});

test('/embed/ and /preview/: the poster and the View in 3D button sit on the 3D frame, the canvas keeps the frame', () => {
  // scene-gate.js prepends a static <img class="scene-poster"> to the canvas's parent. In the flow it
  // took the whole frame and pushed the canvas a frame's height down, out of sight.
  for (const [sheet, frame] of [['assets/pages/embed.css', '#viewer-container'], ['assets/pages/preview.css', '.viewer-frame'], ['assets/pages/preview-embed.css', '#viewer-frame']]) {
    const poster = rule(read(sheet), `${frame}>.scene-poster`);
    assert.equal(poster.position, 'absolute', sheet);
    assert.equal(poster.inset, '0', sheet);
    assert.equal(poster['object-fit'], 'scale-down', `${sheet}: the 256 px poster is never enlarged`);
  }
  // The button rule sits next to `.scene-activate` in v2.css: in the page sheets an earlier layer loses to it.
  const v2 = read('assets/v2.css');
  const button = ':is(body[data-sheet-embed] #viewer-container,body[data-sheet-preview] .viewer-frame,body[data-sheet-preview-embed] #viewer-frame).scene-pending>.scene-activate';
  assert.deepEqual(rule(v2, button), {position:'absolute', top:'50%', left:'50%', transform:'translate(-50%,-50%)', margin:'0'});
  assert.ok(v2.indexOf(button) > v2.indexOf('.scene-activate{position:relative;'), 'the frame rule follows the base button rule');
  // The preview canvas lives in a frame of its own size, the first screen under the header.
  const preview = read('preview/index.html');
  assert.match(preview, /<div class="viewer-frame"><canvas id="viewer"><\/canvas><\/div>/);
  const frame = rule(read('assets/pages/preview.css'), '.viewer-frame');
  assert.equal(frame.position, 'relative');
  assert.match(frame.height, /^calc\(100svh - /);
  // The no-model help is hidden unless the script finds no model.
  assert.equal(rule(read('assets/pages/preview.css'), '.empty').display, 'none');
  assert.match(preview, /\} else \{\s*viewerContainer\.hidden = true;\s*empty\.classList\.add\('is-flex-visible'\);/);
  assert.match(read('assets/chrome.css'), /\.is-flex-visible\{display:flex!important\}/);
});

// Runs the inline script of /embed/ with a small DOM double: what it hands to scene-gate.js, what it
// sets on the page, and what the visitor reads when the model fails.
async function runEmbed(search, viewer = { whenReady: async () => {}, dispose() {} }) {
  const script = [...read('embed/index.html').matchAll(/<script>([\s\S]*?)<\/script>/g)].pop()[1];
  const element = () => {
    const classes = new Set();
    return { hidden: false, div: { textContent: '' }, classList: { add: c => classes.add(c), contains: c => classes.has(c) },
      querySelector() { return this.div; } };
  };
  const els = { loading: element(), error: element(), footer: element(), viewer: element() };
  const run = { props: {}, dataset: {}, replaced: null, calls: [], els };
  const location = new URL('https://sceneview.dev/embed/' + search);
  runInNewContext(script, {
    URL, URLSearchParams, location,
    window: { location, addEventListener() {} },
    history: { state: null, replaceState(state, title, url) { run.replaced = String(url); } },
    document: { getElementById: id => els[id], body: { style: { setProperty(k, v) { run.props[k] = v; } } },
      documentElement: { dataset: run.dataset } },
    SVSceneGate: { modelViewer(id, url, options) { run.calls.push(JSON.parse(JSON.stringify({ id, url, options }))); return Promise.resolve(viewer); } },
  });
  for (let i = 0; i < 5; i++) await new Promise(r => setImmediate(r));
  return run;
}

test('/embed/ ?bg= colors the page, the waiting frame, the loading panel and the 3D, on /embed/ only', async () => {
  const red = await runEmbed('?model=m.glb&bg=ff0000');
  assert.deepEqual(red.calls, [{ id: 'viewer', url: 'm.glb', options: { autoRotate: true, backgroundColor: [1, 0, 0, 1] } }]);
  assert.deepEqual(red.props, { '--embed-background': '#ff0000' });
  // Text stays readable: a light color takes the light theme through ?theme=, which theme.js re-reads.
  assert.equal(red.dataset.theme, 'light');
  assert.equal(new URL(red.replaced).searchParams.get('theme'), 'light');
  const short = await runEmbed('?model=m.glb&bg=%23123&autorotate=false');
  assert.deepEqual(short.calls[0].options, { autoRotate: false, backgroundColor: [0x11 / 255, 0x22 / 255, 0x33 / 255, 1] });
  assert.deepEqual(short.props, { '--embed-background': '#112233' });
  assert.equal(short.dataset.theme, 'dark');
  // An explicit ?theme= wins, and anything but a hex color is ignored rather than injected into CSS.
  const themed = await runEmbed('?model=m.glb&bg=fff&theme=dark');
  assert.equal(themed.replaced, null);
  assert.equal(themed.dataset.theme, undefined);
  const junk = await runEmbed('?model=m.glb&bg=red;color:blue');
  assert.deepEqual(junk.props, {});
  assert.deepEqual(junk.calls[0].options, { autoRotate: true });
  assert.equal(junk.replaced, null);

  // scene-gate.css paints every .scene-pending frame and poster with --page: /embed/ overrides it in its own sheet.
  const embed = read('assets/pages/embed.css');
  const color = 'var(--embed-background,var(--page))';
  assert.equal(rule(embed, '#viewer-container')['background-color'], color, 'the frame, waiting or live');
  assert.equal(rule(embed, '.loading-overlay').background, color, 'the loading panel');
  assert.equal(rule(embed, '#viewer-container>.scene-poster').background, 'none', 'the poster shows the frame color');
  assert.doesNotMatch(read('assets/scene-gate.css'), /embed-background/, 'scene-gate.css serves every page');
  assert.match(read('embed/README.md'), /\| `bg` .*3D/);
});

test('/embed/ and /preview/: a failed model says so once, small iframes keep their footer and their text', async () => {
  const failed = await runEmbed('?model=missing.glb', null);
  assert.ok(failed.els.error.classList.contains('visible'), 'the page explains the failure');
  assert.ok(failed.els.loading.classList.contains('hidden'));
  assert.match(failed.els.error.div.textContent, /could not load/);
  const embed = read('assets/pages/embed.css');
  // scene-gate.js's notice and sceneview.js's "3D preview unavailable" overlay would repeat it.
  assert.equal(rule(embed, '#viewer-container>:is(.scene-error,.sceneview-fallback)').display, 'none!important');
  assert.equal(rule(embed, '#viewer-container:has(>.error-message.visible)>:is(.scene-poster,.loading-overlay)').display, 'none');
  // /preview/ keeps scene-gate.js's notice, over the whole frame, and drops the overlay under it.
  const preview = read('assets/pages/preview.css');
  assert.equal(rule(preview, '.viewer-frame>.sceneview-fallback').display, 'none!important');
  assert.equal(rule(preview, '.viewer-frame>.scene-error').inset, '0');
  // In a 160×100 iframe the footer wrapped to 73 px; in a 300×150 one the help ran under the footer.
  const footer = rule(embed, '.footer');
  assert.equal(footer['white-space'], 'nowrap');
  assert.equal(footer['text-overflow'], 'ellipsis');
  const error = rule(embed, '.error-message');
  assert.equal(error.overflow, 'auto');
  assert.equal(error.padding, 'var(--space-12)');
  assert.equal(rule(embed, '.error-message div').margin, 'auto', 'the top of the text stays reachable when it scrolls');
});

test('home-demo re-observes on persisted pageshow if user left before scrolling', async () => {
  const el = () => ({value:'perseverance_rover', textContent:'', hidden:false, classList:{add(){}, remove(){}}, addEventListener(){}, setAttribute(){}, querySelector:()=>el()});
  const canvas = Object.assign(el(), {clientWidth:400, clientHeight:300});
  const slot = Object.assign(el(), {querySelector:s => s === 'canvas' ? canvas : el()});
  const winEvents = {};
  let observed = 0, disconnected = 0, created = 0, observerCb;
  class IO { constructor(cb){observerCb=cb;} observe(){observed++;} disconnect(){disconnected++;} }
  const scope = {
    document:{getElementById:id => id === 'home-demo' ? slot : el()},
    window:{addEventListener(t, cb){winEvents[t]=cb;}},
    IntersectionObserver:IO, ResizeObserver:class{observe(){} disconnect(){}},
    SVSceneGate:{still:()=>false, async wait(){}, async load(){}},
    SceneView:{async create(){created++; return {setPixelRatio(){}, setCameraOrbit(){}, setOrbitLimits(){}, setAutoRotate(){}, async addModel(){return {remove(){}, boundingBox:{min:[0,0,0],max:[1,1,1]}, setTransform(){}, ready:Promise.resolve()};}};}}
  };
  runInNewContext(read('assets/home-demo.js'), scope);
  assert.equal(observed, 1);
  winEvents.pagehide({persisted:true});
  assert.equal(disconnected, 1);
  winEvents.pageshow({persisted:true});
  assert.equal(observed, 2);
  observerCb([{isIntersecting:true}]);
  await new Promise(setImmediate); await new Promise(setImmediate);
  assert.equal(created, 1);
});

test('scene-lab retries steady frame sampling after an empty window without throwing', () => {
  const html = read('scene-lab.html');
  const trackSrc = html.slice(html.indexOf('function trackFrames(sv)'), html.indexOf("window.addEventListener('DOMContentLoaded'"));
  let timeoutCb;
  const ctx = {
    performance:{now:()=>100}, setInterval:()=>{}, setTimeout:cb=>{timeoutCb=cb;},
    document:{hidden:false, addEventListener(){}, removeEventListener(){}},
    lab:{}, set:()=>{}, frameCb:null
  };
  runInNewContext(trackSrc + '\nvar startSteady = trackFrames({ onFrame: cb => { frameCb = cb; } }); startSteady();', ctx);
  assert.doesNotThrow(() => timeoutCb());
  assert.deepEqual({...ctx.lab.frames}, {windowMs:0, frames:0, fps:null, medianMs:null, p95Ms:null});
  // Next drawn frame on a visible tab re-arms the 5s steady window.
  ctx.frameCb();
  ctx.frameCb();
  timeoutCb();
  assert.equal(ctx.lab.frames.frames, 1);
});

test('view.html gates model download behind SVSceneGate.wait before fetching under Save-Data', async () => {
  const html = read('view.html');
  const script = html.match(/<!-- 3D viewer by link[\s\S]*?<script>([\s\S]*?)<\/script>/)[1];
  const fetches = [];
  let activate;
  const el = () => ({hidden:false, textContent:'', value:'', classList:{add(){}, remove(){}}, setAttribute(){}, removeAttribute(){}, addEventListener(){}, querySelectorAll:()=>[], appendChild(){}});
  const elements = new Map();
  const getEl = id => { if (!elements.has(id)) elements.set(id, el()); return elements.get(id); };
  const scope = {
    location:{search:'?url=https%3A%2F%2Fexample.com%2Fsofa.glb', origin:'https://sceneview.dev', hostname:'sceneview.dev', pathname:'/view.html', href:'https://sceneview.dev/view.html?url=https%3A%2F%2Fexample.com%2Fsofa.glb'},
    navigator:{userAgent:'Mozilla/5.0 (Linux; Android 14)', maxTouchPoints:5, connection:{saveData:true}},
    document:{documentElement:{getAttribute:()=>'dark'}, getElementById:getEl, querySelectorAll:()=>[], createElement:()=>el(), title:''},
    SVSceneGate:{wait:()=>new Promise(r => {activate = r;})},
    fetch:url => { fetches.push(url); return new Promise(()=>{}); },
    URL, URLSearchParams, Promise, Error, Uint8Array, DataView, TextDecoder, TextEncoder, Blob:class{}, console:{warn(){}, error(){}},
    setTimeout, clearTimeout, matchMedia:()=>({matches:false}), getComputedStyle:()=>({getPropertyValue:()=>'#f2f4f7'})
  };
  runInNewContext(script, scope);
  await new Promise(setImmediate);
  assert.deepEqual(fetches, [], 'model must not be fetched before activation');
  activate();
  await new Promise(setImmediate);
  assert.deepEqual(fetches, ['https://example.com/sofa.glb']);
});

test('/shopify/ shows the listed plans and install link, with live 3D/QR, concierge CTA and free AR tool links', () => {
  const shopify = read('shopify/index.html');
  assert.match(shopify, /<meta name="robots" content="index, follow">/);
  assert.match(shopify, /<script src="\/assets\/scene-gate\.js(?:\?v=[\w.]+)?" defer><\/script>/);
  assert.match(shopify, /<script src="\/shopify\/shopify-demo\.js(?:\?v=[\w.]+)?" defer><\/script>/);
  assert.equal((shopify.match(/<canvas\b/gi) || []).length, 1);
  for (const needle of ['href="/shopify/check/"', 'href="/shopify/flat/"', 'href="#free-preview"', 'mailto:hello@sceneview.dev', 'data-plan="fix"', 'data-plan="pro"', 'data-plan="pack"', '$0', '$19']) {
    assert.ok(shopify.includes(needle), `missing ${needle}`);
  }
  // The grid of the public listing (https://apps.shopify.com/sceneview-3d): Free with 3 credits once per shop,
  // Pro at $19 with 25 credits every 30 days and no trial, packs of 20 credits at $19.
  const visible = shopify.replace(/<script[\s\S]*?<\/script>/g, '');
  const plan = id => visible.match(new RegExp(`data-plan="${id}"[\\s\\S]*?</article>`))[0];
  for (const [id, price, credits] of [['fix', '$0', '3'], ['pro', '$19', '25'], ['pack', '$19', '20']]) {
    assert.ok(plan(id).includes(`data-field="price">${price}<`), `${id} price`);
    assert.ok(plan(id).includes(`data-field="credits">${credits}<`), `${id} credits`);
  }
  assert.ok((shopify.match(/href="https:\/\/apps\.shopify\.com\/sceneview-3d"/g) || []).length >= 4);
  const guides = readdirSync(resolve(__dirname, '../website-static/shopify/guides'), { recursive: true })
    .filter(file => file.endsWith('.html')).map(file => read(`shopify/guides/${file}`));
  assert.equal(guides.length, 4);
  for (const page of [visible, ...guides]) {
    assert.doesNotMatch(page, /not on the Shopify App Store|isn’t on the Shopify App Store|App Store review|awaits listing|cannot be installed|\$49|free trial|7-day/i);
  }
});

test('/shopify/ only promises what its targets do', () => {
  const shopify = read('shopify/index.html');
  const demo = read('shopify/shopify-demo.js');
  // The stage QR opens /open/?url=, a 3D viewer with no AR: no AR wording on it.
  const stage = shopify.match(/<aside class="shopify-stage[\s\S]*?<\/aside>/)[0];
  assert.doesNotMatch(stage, /1:1|in your room|Open AR link|AR placement/i);
  assert.match(stage, /href="\/shopify\/demo\/"/, 'true-size AR points at the /shopify/demo/ product, which runs WebXR and Quick Look');
  assert.doesNotMatch(demo, /1:1 AR|AR link ready/);
  // Sample sizes are the served GLBs' bounding boxes; the static label matches the script.
  const dims = [...demo.matchAll(/dims: '([^']+)'/g)].map(m => m[1]);
  assert.deepEqual(dims, ['93 × 77 × 80 cm (W × H × D)', '219 × 79 × 102 cm (W × H × D)', '83 × 69 × 57 cm (W × H × D)']);
  assert.ok(shopify.includes(`id="shopify-demo-dims">${dims[0]}</span>`));
  // One product name, no paid app under a person's name, no private paths, no unmeasured durations or review forecasts.
  assert.doesNotMatch(shopify, /SceneView Shopify 3D|SceneView for Shopify/);
  assert.doesNotMatch(shopify.match(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/)[1], /"Person"/);
  assert.doesNotMatch(shopify, /<!--[\s\S]*?-->/);
  assert.doesNotMatch(shopify, /in 10 s\b|in 2 minutes|in minutes|in seconds|wrapping up|review completes/i);
  // /open/ shows the ?title= the QR carries, as text, before the file name.
  assert.match(read('open/index.html'), /viewModel\(modelUrl, titleParam \|\| lastPathSegment\(modelUrl\)\)/);
  assert.match(shopify, /href="https:\/\/sceneview\.dev\/open\/\?url=[^"]+&amp;title=Aiden%20Armchair"/);
  assert.match(shopify, /<a href="https:\/\/github\.com\/google\/model-viewer\/issues\/5210">model-viewer #5210<\/a>/);
  assert.match(shopify, /href="https:\/\/3d\.sceneview\.dev\/support" aria-label="Pro plan details/);
  // Link labels say what the destination gives, not a bare domain.
  assert.doesNotMatch(shopify, />\s*Open 3d\.sceneview\.dev\s*</);
});

test('published notes carry no local machine paths', () => {
  const { readdirSync } = require('node:fs');
  const walk = dir => readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = resolve(dir, entry.name);
    return entry.isDirectory() ? walk(path) : /\.(html|md|css)$/.test(entry.name) ? [path] : [];
  });
  for (const file of walk(root)) assert.doesNotMatch(readFileSync(file, 'utf8'), /\/Users\/[a-z]/, file);
});

test('shopify-demo initializes QR, switches products, handles bfcache, and builds concierge mailto', async () => {
  const mkEl = (init = {}) => {
    const events = {};
    const attrs = {};
    return Object.assign({
      value: '', textContent: '', innerHTML: '', src: '', alt: '', clientWidth: 480, clientHeight: 360,
      dataset: {},
      classList: { add(){}, remove(){} },
      setAttribute(k, v) { attrs[k] = String(v); },
      getAttribute(k) { return attrs[k]; },
      addEventListener(type, cb) { events[type] = cb; },
      querySelector: sel => sel === 'canvas' ? canvas : poster,
      events, attrs,
    }, init);
  };
  const poster = mkEl();
  const canvas = mkEl();
  const slot = mkEl();
  const dims = mkEl();
  const status = mkEl();
  const qrBox = mkEl();
  const arLink = mkEl();
  const conciergeStatus = mkEl();
  const form = mkEl();
  const inputs = {
    'concierge-store': mkEl({ value: 'https://artwall.example' }),
    'concierge-product': mkEl({ value: 'https://artwall.example/products/print' }),
    'concierge-category': mkEl({ value: 'Wall art & framed prints' }),
    'concierge-dims': mkEl({ value: '60 x 90 cm' }),
  };
  const pills = ['armchair', 'sofa', 'chair'].map((model, i) => mkEl({ dataset: { model }, attrs: { 'aria-pressed': String(i === 0) } }));
  const byId = {
    'shopify-demo': slot, 'shopify-concierge-form': form, 'shopify-concierge-status': conciergeStatus,
    'shopify-demo-dims': dims, 'shopify-demo-status': status, 'shopify-qr-box': qrBox, 'shopify-ar-link': arLink,
    ...inputs,
  };
  const winEvents = {};
  let observed = 0, disconnected = 0, observerCb;
  class IO { constructor(cb) { observerCb = cb; } observe() { observed++; } disconnect() { disconnected++; } }
  const win = { location: { href: '' }, addEventListener(t, cb) { winEvents[t] = cb; }, matchMedia: () => ({ matches: false }) };
  const gate = { still: () => false, async wait(){}, async load(){} };
  win.SVSceneGate = gate;
  win.SceneView = { async create() { return { setPixelRatio(){}, setCameraOrbit(){}, setOrbitLimits(){}, setAutoRotate(){}, requestRender(){}, dispose(){}, async addModel() { return { remove(){}, boundingBox: { min: [0,0,0], max: [1,1,1] }, setTransform(){}, ready: Promise.resolve() }; } }; } };
  runInNewContext(read('shopify/shopify-demo.js'), {
    document: { getElementById: id => byId[id] || null, querySelectorAll: sel => sel.includes('shopify-pill') ? pills : [] },
    window: win, SVSceneGate: gate, IntersectionObserver: IO, ResizeObserver: class { observe(){} disconnect(){} },
    encodeURIComponent, Promise, Boolean, String, Math, Array,
  });
  assert.equal(observed, 1);
  assert.equal(dims.textContent, '93 × 77 × 80 cm (W × H × D)');
  assert.match(arLink.getAttribute('href'), /rivet_aiden_armchair_homepage_meshopt\.glb/);
  // The phone page titles the product, not the raw file name.
  assert.match(arLink.getAttribute('href'), /&title=Aiden%20Armchair$/);
  pills[1].events.click();
  assert.equal(dims.textContent, '219 × 79 × 102 cm (W × H × D)');
  assert.equal(pills[1].getAttribute('aria-pressed'), 'true');
  assert.equal(pills[0].getAttribute('aria-pressed'), 'false');
  assert.match(arLink.getAttribute('href'), /VelvetSofa\.glb/);
  form.events.submit({ preventDefault(){} });
  assert.match(win.location.href, /^mailto:hello@sceneview\.dev\?/);
  assert.match(win.location.href, /artwall\.example/);
  assert.match(conciergeStatus.textContent, /email app should open/i);
  winEvents.pagehide({ persisted: true });
  assert.equal(disconnected, 1);
  winEvents.pageshow({ persisted: true });
  assert.equal(observed, 2);
  observerCb([{ isIntersecting: true }]);
  await new Promise(setImmediate); await new Promise(setImmediate);
});

// Home 3D Scan videos: a file is requested only by play() on a card that stays on screen.
function scanHome() {
  const timers = [], observers = [], calls = [];
  const card = name => {
    const node = {name, videos: []};
    for (const theme of ['light', 'dark']) node.videos.push({
      theme, card: node, classList: {contains: c => c === `scan-card__video--${theme}`},
      closest: () => node, play() {calls.push(`play ${name}-${theme}`); return Promise.resolve();}, pause() {calls.push(`pause ${name}-${theme}`);},
    });
    return node;
  };
  const cards = [card('kitchen'), card('terrace')];
  const wrap = {
    querySelector: () => null,
    querySelectorAll: selector => selector === 'video' ? cards.flatMap(c => c.videos) : selector === '.scan-card' ? cards : [],
  };
  const html = {dataset: {theme: 'dark'}};
  const document = {documentElement: html, querySelector: s => s === '[data-scan]' ? wrap : null, querySelectorAll: () => [], getElementById: () => null};
  class IntersectionObserver {constructor(cb) {this.cb = cb; this.nodes = []; observers.push(this);} observe(n) {this.nodes.push(n);} disconnect() {}}
  class MutationObserver {constructor(cb) {this.cb = cb;} observe() {} disconnect() {}}
  const window = {addEventListener() {}, IntersectionObserver};
  runInNewContext(read('assets/home-interactive.js'), {
    window, document, IntersectionObserver, MutationObserver, matchMedia: () => ({matches: false}),
    setTimeout: (fn, ms) => {timers.push({fn, ms}); return timers.length;}, clearTimeout: id => {if (timers[id - 1]) timers[id - 1].fn = null;},
    fetch: async () => ({ok: false}), navigator: {}, console,
  });
  const scan = observers.find(o => o.nodes.includes(cards[0]));
  const show = (c, isIntersecting) => scan.cb([{target: c, isIntersecting}]);
  const flush = () => timers.splice(0).forEach(t => t.fn && t.fn());
  return {cards, calls, show, flush, html, observers: scan.nodes};
}
test('home scan videos: nothing plays (so nothing downloads) until a card stays on screen, then only that card in the visible theme', () => {
  const f = scanHome();
  assert.deepEqual(f.observers.map(c => c.name), ['kitchen', 'terrace']);
  assert.ok(!f.calls.some(c => c.startsWith('play')));
  // Flown past during a fast scroll: the card left before the dwell ended.
  f.show(f.cards[0], true); f.show(f.cards[0], false); f.flush();
  assert.ok(!f.calls.some(c => c.startsWith('play')), f.calls.join());
  // Seen: the kitchen's dark video plays; the terrace below it stays untouched.
  f.show(f.cards[0], true); f.flush();
  assert.deepEqual(f.calls.filter(c => c.startsWith('play')), ['play kitchen-dark']);
  // Scrolled away: it pauses.
  f.calls.length = 0; f.show(f.cards[0], false);
  assert.ok(f.calls.includes('pause kitchen-dark'));
  assert.ok(!f.calls.some(c => c.startsWith('play')));
});
test('home scan videos keep preload="none" and one source each in the markup', () => {
  const home = read('index.html');
  const scanStart = home.indexOf('data-scan');
  const media = home.slice(scanStart, home.indexOf('</section>', scanStart));
  const videos = media.match(/<video\b[^>]*>/g);
  assert.equal(videos.length, 4);
  for (const tag of videos) assert.match(tag, /preload="none"/);
  assert.equal((media.match(/<source\b/g) || []).length, 4);
  assert.doesNotMatch(media, /\bautoplay\b/);
});

// /web-demo/ is built from samples/web-demo/site (docs.yml copies it to /web-demo/).
const webDemo = () => readFileSync(resolve(__dirname, '../samples/web-demo/site/index.html'), 'utf8');
test('/web-demo/ loads the engine, viewer and lighting from the URLs every other page uses', () => {
  const html = webDemo();
  // Paths without the ?v= the deploy adds to every page alike (tools/prepare-site.py).
  const scripts = [...html.matchAll(/<script\b[^>]*\bsrc="([^"]+)"/g)].map(m => m[1].split('?')[0]);
  assert.ok(scripts.includes('/js/filament/filament.js'), scripts.join());
  assert.ok(scripts.includes('/js/sceneview.js'), scripts.join());
  assert.ok(!scripts.some(src => /^(?:\.\/)?js\/(?:filament|sceneview)/.test(src)), scripts.join());
  // The viewer's default IBL is /environments/neutral_ibl.ktx: no page-relative copy.
  assert.doesNotMatch(html, /iblUrl:\s*'(?!\/)/);
  assert.match(read('index.html'), /data-scene-src="\/js\/filament\/filament\.js(?:\?v=\w+)?"/);
  assert.match(read('index.html'), /data-scene-src="\/js\/sceneview\.js(?:\?v=\w+)?"/);
  // The copy local runs and the Playwright server use is the same engine, byte for byte.
  for (const file of ['filament.js', 'filament.wasm']) {
    assert.ok(readFileSync(resolve(__dirname, '../samples/web-demo/site/js/filament', file))
      .equals(readFileSync(resolve(root, 'js/filament', file))), file);
  }
});
test('/web-demo/ Physics tab stages the pendulum on the page stage, in the theme colours', () => {
  const html = webDemo();
  const vm = require('node:vm');
  const block = re => (html.match(re) || [])[1] || '';
  const token = (css, name) => (css.match(new RegExp(`${name}:\\s*(#[0-9A-Fa-f]{6})`)) || [])[1];
  const light = block(/:root\s*\{([^}]*--stage-color[^}]*)\}/), dark = block(/:root\[data-theme="dark"\]\s*\{([^}]*)\}/);
  // The system's dark mode and the dark theme picked on the page use the same stage.
  const systemDark = block(/@media \(prefers-color-scheme: dark\)\s*\{\s*:root:not\(\[data-theme="light"\]\)\s*\{([^}]*)\}/);
  for (const name of ['--stage-color', '--md-sys-color-outline-variant']) assert.equal(token(systemDark, name), token(dark, name), name);
  const code = html.slice(html.indexOf('      function dpLinear(hex) {'), html.indexOf('      function dpApplyTheme() {'));
  for (const [theme, css, grid] of [['light', light, '--md-sys-color-outline'], ['dark', dark, '--md-sys-color-outline-variant']]) {
    const box = {currentTheme: () => theme};
    vm.runInNewContext(code + ';this.colors = dpThemeColors(); this.lin = dpLinear("#FFFFFF");', box);
    assert.equal(box.colors.stage.toUpperCase(), token(css, '--stage-color').toUpperCase(), `${theme}: the stage colour is the page's`);
    assert.equal(box.colors.grid.toUpperCase(), token(css, grid).toUpperCase(), `${theme}: grid lines in ${grid}`);
    assert.deepEqual(Array.from(box.lin), [1, 1, 1, 1]);
  }
  const start = html.slice(html.indexOf('      function startDoublePendulum('), html.indexOf('      function stopDoublePendulum('));
  const stop = html.slice(html.indexOf('      function stopDoublePendulum('), html.indexOf('      function dpReset('));
  assert.match(start, /dpBuildStage\(dpState\)/, 'the stand and the grid are built');
  assert.match(start, /dpApplyTheme\(\)/, 'the stage colour is set when the pendulum starts');
  assert.match(start, /dpSavedBackground = \(sceneViewInstance\._pageBackground \|\| \[0x33 \/ 255, 0x3C \/ 255, 0x57 \/ 255, 1\]\)\.slice\(\)/,
    'the background before the pendulum is kept, the viewer default when none was set');
  assert.match(read('js/sceneview.js'), /_DEFAULT_BACKGROUND = \[0x33 \/ 255, 0x3C \/ 255, 0x57 \/ 255, 1\.0\]/, 'that default is the viewer\'s');
  assert.match(stop, /\n\s+sceneViewInstance\.setBackgroundColor\.apply\(sceneViewInstance, dpSavedBackground\);/, 'and always given back when it stops');
  assert.match(start, /if \(dpRestoring\) \{ dpRestoring\.then\(function\(\) \{ if \(dpWanted\) startDoublePendulum\(\); \}\); return; \}/,
    'reopening the tab before the default model lands builds after it');
  assert.match(html, /var onThemeChange = function\(\) \{ if \(dpRunning\) dpApplyTheme\(\);/, 'a theme switch recolours the running stage');
});
test('/web-demo/ Animation tab frames the dragon on its whole flight, then the rest pose again', async () => {
  const html = webDemo();
  const {createHash} = require('node:crypto');
  const baked = JSON.parse(read('assets/dragon-bounds.json'));
  const glb = readFileSync(resolve(__dirname, '../samples/web-demo/site/models/animated_dragon.glb'));
  assert.equal(createHash('sha256').update(glb).digest('hex'), baked.sha256, 'dragon-bounds.json is baked from this GLB');
  const entry = html.match(/file: 'animated_dragon\.glb'[^}]*,\s*animationBounds: \{ min: (\[[^\]]+\]), max: (\[[^\]]+\]) \} \}/);
  assert.ok(entry, 'the dragon entry carries its animation bounds');
  const box = {min: JSON.parse(entry[1]), max: JSON.parse(entry[2])};
  for (const k of ['min', 'max']) box[k].forEach((v, i) => assert.ok(Math.abs(v - baked[k][i]) < 1e-3, `${k}[${i}]`));
  const code = html.slice(html.indexOf('      function frameAnimationBounds('), html.indexOf('      // ---- Text (issue #1362)'))
    + html.slice(html.indexOf('      function loadModel(url, name, credit) {'), html.indexOf('      // ---- Credits (#3214)'))
    + html.slice(html.indexOf('      function applyStudio() {'), html.indexOf('      function setStudioOn('));
  const events = {}, calls = [];
  const elements = {
    'anim-model-select': {value: 'animated_dragon.glb', selectedIndex: 0, options: [{text: 'Animated dragon'}]},
    'anim-status': {}, 'anim-loop': {checked: true},
    'anim-play': {addEventListener: (t, cb) => { events.play = cb; }}, 'anim-stop': {addEventListener: (t, cb) => { events.stop = cb; }},
  };
  const viewer = {
    loadModel: async url => { calls.push(['loadModel', url]); }, setAutoRotate() {},
    playAnimation: () => calls.push(['playAnimation']), stopAnimation: () => calls.push(['stopAnimation']),
    getCameraOrbit: () => ({angle: 0.8, height: 2.9, radius: 15.8, target: [0, 0.4, -1], fov: 30}),
    setCameraOrbit: orbit => calls.push(['setCameraOrbit', orbit]), frameModel: () => calls.push(['frameModel']),
    setStudio: theme => calls.push(['setStudio', theme]),
  };
  const context = {document: {getElementById: id => elements[id]}, sceneViewInstance: viewer, MODEL_BASE: 'models/',
    canvas: {clientWidth: 1090, clientHeight: 800}, setCaption() {}, currentModelName: '', console, Math,
    framedOnClip: null, showChip() {}, hideChip() {}, curatedFrontYaw() {}, autoRotate: true, setTimeout,
    studioOn: true, studioSuspended: false, currentTheme: () => 'light',
    curatedEntry: url => url === 'models/animated_dragon.glb' ? {name: 'Animated dragon', author: 'a', license: 'l', animationBounds: box} : {name: 'Butterfly', author: 'a', license: 'l'}};
  runInNewContext(code + '\nsetupAnimation();', context);
  events.play(); await new Promise(setImmediate);
  const orbit = calls.find(c => c[0] === 'setCameraOrbit')?.[1];
  assert.ok(orbit, calls.map(c => c[0]).join());
  const centre = [0, 1, 2].map(i => (box.min[i] + box.max[i]) / 2);
  orbit.target.forEach((v, i) => assert.ok(Math.abs(v - centre[i]) < 1e-9));
  assert.equal(orbit.height, centre[1]);
  // From the nearest point of the swept cylinder, the whole height is inside the 30° view.
  const sweep = Math.hypot(box.max[0] - box.min[0], box.max[2] - box.min[2]) / 2;
  const halfHeight = (box.max[1] - box.min[1]) / 2;
  assert.ok(halfHeight / (orbit.radius - sweep) <= Math.tan(15 * Math.PI / 180) + 1e-9, String(orbit.radius));
  // The Studio switch frames the rest pose again: the flight keeps its framing.
  calls.length = 0; context.studioOn = false; context.applyStudio();
  assert.deepEqual(calls.map(c => c[0]), ['setStudio', 'setCameraOrbit']);
  assert.deepEqual(calls[1][1], orbit);
  events.stop();
  assert.deepEqual(calls.slice(-2).map(c => c[0]), ['stopAnimation', 'frameModel']);
  calls.length = 0; context.applyStudio();
  assert.deepEqual(calls.map(c => c[0]), ['setStudio']);
  // A clip that stays in place (the butterfly) keeps the viewer's own framing.
  calls.length = 0; elements['anim-model-select'].value = 'animated_butterfly.glb';
  events.play(); await new Promise(setImmediate);
  assert.ok(!calls.some(c => c[0] === 'setCameraOrbit'));
  events.stop();
  assert.ok(!calls.some(c => c[0] === 'frameModel'));
  // A model loaded from another tab after the dragon frames its own rest pose: Stop leaves it alone.
  elements['anim-model-select'].value = 'animated_dragon.glb';
  events.play(); await new Promise(setImmediate);
  assert.ok(calls.some(c => c[0] === 'setCameraOrbit'));
  calls.length = 0;
  await context.loadModel('models/kitchenaid_stand_mixer.glb', 'KitchenAid stand mixer');
  events.stop();
  assert.deepEqual(calls.map(c => c[0]), ['loadModel', 'stopAnimation']);
});

test('scene-lab loads models that fit the lowest budget it shows, with hints that match the files', () => {
  const html = read('scene-lab.html');
  const manifest = JSON.parse(readFileSync(resolve(root, '..', 'assets/manifest.json'), 'utf8'));
  const sizeOf = Object.fromEntries(manifest.files.map(f => [f.path.split('/').pop(), f.size]));
  const entries = [...html.matchAll(/\{ id: [^}]*?src: M \+ '([\w-]+\.glb)', bytes: (\d+), triangles: (\d+)[^}]*\}/g)]
    .map(m => ({ file: m[1], bytes: +m[2], triangles: +m[3], optional: /optional: true/.test(m[0]) }));
  assert.equal(entries.length, 4);
  for (const e of entries) assert.equal(e.bytes, sizeOf[e.file], `${e.file}: the bytes hint is the hosted file's size`);
  const low = read('js/sceneview.js').match(/low: \{ bytes: ([\de.]+), triangles: (\d+)/);
  const sum = (list, key) => list.reduce((total, e) => total + e[key], 0);
  // The whole scene, optional entries included, fits the low tier: no tier downloads a model it then skips.
  assert.ok(sum(entries, 'bytes') <= Number(low[1]), `${sum(entries, 'bytes')} bytes`);
  assert.ok(sum(entries, 'triangles') <= Number(low[2]), `${sum(entries, 'triangles')} triangles`);
  assert.doesNotMatch(html, /ChronographWatch|MaterialsVariantsShoe|demos-v4|thumb-ai-3d|Illustration/);
  // The budget is the models' alone; the total names the engine and the environment beside them.
  assert.match(html, /'models only · textures ≤ '/);
  assert.match(html, /<dt>Total<\/dt><dd id="l-page">/);
});

// Runs Scene Lab's main script against a stub DOM and engine. `gate` and `create` stand in for
// SVSceneGate.run and SceneView.create; the default scene is the low tier with the primary over
// budget, the case where the still stayed up over "Scene complete".
async function runSceneLab({ gate = (target, start) => Promise.resolve().then(start), create } = {}) {
  const html = read('scene-lab.html');
  const main = html.match(/<script>\s*(\(function \(\) \{\s*var params = new URLSearchParams[\s\S]*?)<\/script>/)[1];
  const elements = new Map();
  const element = () => ({ textContent: '', innerHTML: '', hidden: false, clientWidth: 756, clientHeight: 567, children: [],
    classes: new Set(), get classList() { const c = this.classes; return { add: n => c.add(n), contains: n => c.has(n) }; },
    appendChild(child) { this.children.push(child); }, setAttribute() {} });
  const byId = id => { if (!elements.has(id)) elements.set(id, element()); return elements.get(id); };
  const stats = { tier: 'low', detectedTier: 'high', reasons: [],
    budget: { bytes: 5e6, triangles: 1e5, textureSize: 1024, pixelRatio: 1.25, optional: false },
    firstModelAt: null, primaryReadyAt: null, environmentAt: 10, modelsAt: 20, completeAt: 30, bytes: 371188, triangles: 13396,
    models: [{ id: 'Sunglasses', lod: 'src', bytes: 371188, triangles: 13396, textures: {}, at: 20 }],
    skipped: [{ id: 'Running shoe', reason: 'bytes' }, { id: 'Headphones', reason: 'optional' }], failed: [], aborted: false };
  let onReady;
  const context = {
    URLSearchParams, URL, Promise, Math, Number, String,
    location: { search: '?tier=low' },
    performance: { now: () => 0, getEntriesByType: () => [] },
    document: { getElementById: byId, querySelectorAll: () => [], createElement: () => element(),
      documentElement: { dataset: { theme: 'dark' } } },
    getComputedStyle: () => ({ getPropertyValue: () => '#080D1C' }),
    setInterval: () => 0, clearInterval() {}, setTimeout() {},
    SVSceneGate: { still: () => false, run: gate },
    SceneView: {
      deviceTier: () => ({ tier: 'low' }),
      create: create || (() => Promise.resolve({ onFrame() {}, loadScene: () => ({ stats, primary: Promise.resolve(null), complete: Promise.resolve(stats) }) }))
    },
  };
  context.window = { addEventListener: (type, cb) => { if (type === 'DOMContentLoaded') onReady = cb; } };
  runInNewContext(main, context);
  onReady();
  for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  return byId;
}

test('scene-lab shows a still of its own render, and clears it and reports skips on every tier', async () => {
  const html = read('scene-lab.html');
  const { statSync } = require('node:fs');
  for (const theme of ['dark', 'light']) assert.ok(statSync(resolve(root, `assets/demos/scene-lab-${theme}.webp`)).size > 1000, theme);
  assert.match(html, /<img class="poster" id="poster" alt="A still frame of this scene, rendered by SceneView Web on this page/);
  // Two columns: the stage stays in view beside the measurements instead of leaving an empty column.
  assert.match(read('assets/pages/scene-lab.css'), /@media \(min-width: 821px\) \{\.stage\{position:sticky;/);

  const byId = await runSceneLab();
  assert.ok(byId('poster').classList.contains('gone'), 'the still frame goes when the primary is skipped');
  assert.equal(byId('status').textContent, 'Scene complete — 1 of 3 models, 2 skipped on this tier');
  assert.equal(byId('t-first').children[0].textContent, 'Running shoe skipped: bytes');
  assert.equal(byId('lab-hint').hidden, true, 'no "Tap View in 3D" hint where there is no tap');
});

test('scene-lab clears its still and says so when the engine does not load or start', async () => {
  // The engine's scripts never arrive: SVSceneGate.run rejects before the page's start runs.
  let byId = await runSceneLab({ gate: () => Promise.reject(new Error('The 3D renderer could not load.')) });
  assert.ok(byId('poster').classList.contains('gone'), 'no still frame posing as a scene that never comes');
  assert.equal(byId('status').textContent, 'The engine did not load');
  // The scripts arrive but the engine fails to start.
  byId = await runSceneLab({ create: () => Promise.reject(new Error('WebGL2 unavailable')) });
  assert.ok(byId('poster').classList.contains('gone'));
  assert.equal(byId('status').textContent, 'The engine did not start');
});

test('the AR session viewer sample is a real scan, described on the page', () => {
  const page = read('rerun/index.html');
  const meta = JSON.parse(read('assets/demos/garden-scan.json'));
  const rrd = readFileSync(resolve(root, 'assets/demos/garden-scan.rrd'));
  assert.equal(rrd.subarray(0, 4).toString('latin1'), 'RRF2');
  // The garden scan's camera, photos, planes and dense cloud, not a placeholder of a few KB.
  for (const entity of ['world/dense', 'world/camera', 'world/camera_path', 'world/planes', 'EncodedImage', 'Pinhole']) {
    assert.ok(rrd.includes(entity), `the sample logs ${entity}`);
  }
  assert.ok(rrd.length > 2e6 && rrd.length < 8e6, `the sample weighs ${rrd.length} bytes`);
  // One outline per plane that ended with a polygon, as the Android export writes them: a plane
  // merged into another ends with no vertex and has no outline to draw.
  const logged = [...new Set(rrd.toString('latin1').match(/world\/planes\/\d+/g))].sort();
  assert.equal(logged.length, 5);
  assert.match(page, /href="\/rerun\/\?url=\/assets\/demos\/garden-scan\.rrd&amp;m=\/assets\/demos\/garden-scan\.json"/);
  assert.equal(meta.title, 'Garden scan');
  // The empty state, sample button included, is a template in the page's script.
  const said = page.replace(/\s+/g, ' ');
  assert.match(said, /The sample is a real garden scan from the 3D Scan demo on a Pixel 9/);
  assert.ok(said.includes(`${meta.frameCount} photos`), 'the page counts the photos the recording holds');
  assert.ok(said.includes(`${(rrd.length / 1e6).toFixed(1)}&nbsp;MB`), 'the page states the sample\'s real size');
});

test('the AR session viewer asks a same-site recording whether it is there, without downloading it', async () => {
  const page = read('rerun/index.html');
  const fn = (name) => page.match(new RegExp(`async function ${name}\\([^)]*\\) \\{[\\s\\S]*?\\n    \\}\\n`))[0];
  const calls = [];
  let reads = 0;
  const answer = (status, head) => ({
    ok: status >= 200 && status < 300,
    status,
    body: { getReader() { reads++; let sent = false; return { read: async () => (sent ? { done: true } : (sent = true, { done: false, value: new TextEncoder().encode(head) })) }; } },
  });
  let next = () => answer(200, 'RRF2rest');
  const context = {
    URL, AbortController, TextEncoder, setTimeout, START_PAGE: 'this page',
    location: { origin: 'https://sceneview.dev', href: 'https://sceneview.dev/rerun/' },
    document: { addEventListener() {}, removeEventListener() {} },
    fetch: async (url, init = {}) => { calls.push([url, init.method || 'GET', init.mode]); return next(); },
  };
  runInNewContext(`${fn('startsWithRrdHeader')}${fn('checkReachable')}globalThis.checkReachable = checkReachable;`, context);

  await context.checkReachable('https://sceneview.dev/assets/demos/garden-scan.rrd');
  assert.deepEqual(calls, [['https://sceneview.dev/assets/demos/garden-scan.rrd', 'HEAD', undefined]]);
  assert.equal(reads, 0, 'no byte of the sample before the viewer downloads it, once');

  next = () => answer(404, '');
  await assert.rejects(context.checkReachable('https://sceneview.dev/assets/demos/missing.rrd'), /There is no file at this link/);

  // Another host keeps the GET and the RRF2 check: a link signed for GET can refuse a HEAD.
  calls.length = 0;
  next = () => answer(200, 'RRF2rest');
  await context.checkReachable('https://example.com/session.rrd');
  assert.deepEqual(calls, [['https://example.com/session.rrd', 'GET', undefined]]);
  assert.equal(reads, 1);
  next = () => answer(200, '<!do');
  await assert.rejects(context.checkReachable('https://example.com/page.rrd'), /not a Rerun recording/);
});

test('narrow screens keep the page gutter, whole words in the comparison and one header row', () => {
  const css = read('assets/v2.css'), chrome = read('assets/chrome.css');
  // Rules land where they win: the last components block of v2.css, or unlayered after the rule they override.
  const components = css.slice(css.lastIndexOf('\n@layer components {'));
  // /production.html: the adoption cards line up with the intro card above them, at every width (its own formula).
  assert.equal(rule(css, '[data-apps].app-grid').padding, 'var(--space-24) 0');
  assert.equal(rule(css, '[data-apps].app-grid')['max-width'], rule(css, 'main>.page-intro')['max-width']);
  // The /go/ pages: an intro card that is the page itself keeps the gutter around it.
  assert.equal(rule(components, 'body:has(> .masthead)>.page.page-intro').width, 'calc(100% - 2 * var(--gutter))');
  // The home comparison: a column is never narrower than its longest word ("anywhere" squeezed Unity to 71 px and
  // cut "embedd|ed"); the columns keep a gap, and up to 480 px each capability is the title of its two answers.
  assert.equal(rule(components, '.sdk-home .comparison-table :is(th,td)')['overflow-wrap'], 'break-word');
  assert.equal(rule(components, '.sdk-home .comparison-table td:not(:last-child)')['padding-right'], 'var(--space-12)');
  const stacked = components.slice(components.indexOf('@media(max-width:480px){'));
  assert.equal(rule(stacked, '.sdk-home .comparison-table tr').display, 'grid');
  assert.equal(rule(stacked, '.sdk-home .comparison-table tbody tr>th')['grid-column'], '1/-1');
  // Stacked, the column gap is the only space between the two answers: every cell drops its side padding.
  assert.equal(rule(stacked, '.sdk-home .comparison-table :is(th,td),.sdk-home .comparison-table td:not(:last-child)')['padding-right'], '0');
  // The Capability title leaves the screen but stays in the table for screen readers.
  const hidden = rule(stacked, '.sdk-home .comparison-table thead tr>th:first-child');
  assert.equal(hidden['clip-path'], 'inset(50%)'); assert.equal(hidden.display, undefined);
  assert.match(home, /Apple\/<wbr>RN\/<wbr>Flutter EOL/);
  assert.match(home, /<div class="sv-compare-wrap" data-vs-wrap data-vs="unity">\n<table class="comparison-table comparison-table--full">\n<thead><tr><th scope="col">Capability<\/th><th scope="col">SceneView<\/th>/);
  // /shopify/: below 406 px the app header keeps one row (brand, the way back to sceneview.dev, theme); the in-page
  // Plans and FAQ links give way. Unlayered, after the unlayered rule that shows them.
  const appNav = css.indexOf('\n.masthead--app nav{display:flex;');
  assert.ok(appNav > 0 && css.indexOf('\n@media(max-width:405px){.masthead--app nav{display:none;}}', appNav) > appNav);
  const depth = at => [...css.slice(0, at)].reduce((d, c) => d + (c === '{') - (c === '}'), 0);
  assert.equal(depth(css.indexOf('@media(max-width:405px){.masthead--app nav')), 0);
  assert.equal(depth(appNav), 0);
  // Below 360 px the site header keeps one row (the GitHub button keeps its icon) and the open menu one row of links.
  // After the 820 px block it narrows, so it wins at the same specificity.
  assert.ok(chrome.indexOf('@media(max-width:359px){') > chrome.lastIndexOf('@media(max-width:820px)'));
  const tiny = chrome.slice(chrome.indexOf('@media(max-width:359px){'));
  assert.equal(rule(tiny, 'body .masthead .header-github [data-github-stars]').display, 'none');
  assert.equal(rule(tiny, 'body .masthead .menu-open nav[aria-label="Main navigation"]')['justify-content'], 'space-between');
});

test('a scene behind "View in 3D" keeps the frame it will draw in, with a poster taken from that scene', () => {
  const css = read('assets/v2.css');
  // The rules sit in a components block, after the page rules they replace.
  const at = css.indexOf('/* A scene behind "View in 3D" keeps the frame it will draw in');
  assert.ok(at > 0 && css.lastIndexOf('\n@layer components {', at) > css.lastIndexOf('\n@layer base {', at));
  const block = css.slice(at);
  // The waiting frame has the live frame's ratio, declared once (the live rule says 4/3 too).
  assert.equal(rule(css, '.scene-slot.scene-pending')['aspect-ratio'], rule(css, '.scene-slot.scene-live')['aspect-ratio']);
  assert.equal(css.split('\n.scene-slot.scene-pending{').length, 2, 'one waiting scene-slot rule');
  const web = rule(block, '.web-demo__canvas-wrap.scene-pending');
  assert.equal(web['min-height'], '0'); assert.equal(web['background-color'], 'var(--surface)');
  const fill = rule(block, ':is(.scene-slot,.web-demo__canvas-wrap).scene-pending>.scene-poster');
  assert.equal(fill.position, 'absolute'); assert.equal(fill.inset, '0'); assert.equal(fill.height, '100%');
  // /geometry-demo: the still takes the live canvas's box, and the stage is that tall at every width (one rule,
  // no media override, the same floor in v2.css): a taller stage left the scene cut by a straight line above an
  // empty band. The loading panel covers the stage itself, not the controls above it.
  const still = rule(block, '.geometry-stage.scene-pending>.geometry-poster-frame');
  const canvasHeight = rule(css, '.geometry-stage canvas').height;
  assert.equal(still.inset, '0 0 auto'); assert.equal(still.height, canvasHeight);
  const chrome = read('assets/chrome.css');
  assert.equal(rule(chrome, 'body[data-sheet-geometry-demo] .geometry-stage').height, canvasHeight);
  assert.equal(chrome.split('body[data-sheet-geometry-demo] .geometry-stage{').length, 2, 'one geometry stage rule in chrome.css');
  assert.equal(rule(css, '\n.geometry-stage')['min-height'], canvasHeight);
  assert.deepEqual(rule(chrome, 'body[data-sheet-geometry-demo] .geometry-stage>#loading'), {position: 'absolute', inset: '0', height: 'auto', padding: 'var(--space-24)', 'text-align': 'center'});
  assert.equal(rule(read('assets/pages/geometry-demo.css'), '.geometry-stage:not(.geometry-live)>#loading').display, 'none');
  const page = read('geometry-demo.html');
  const stageHtml = page.slice(page.indexOf('<div class="geometry-stage'), page.indexOf('<div class="info">'));
  assert.match(stageHtml, /<div id="loading">/);
  // Home: its 16:10 still stays in flow, centred as before; the badge is lifted, not moved.
  assert.equal(rule(css, '.sdk-demo-stage.scene-slot.scene-pending>.scene-poster').position, 'static');
  assert.equal(rule(block, '.scene-slot.scene-pending>.ai3d-preview__badge').inset, 'auto');
  // Scene lab: no 240 px floor at 320 px, and the desktop stage stays sticky while it waits.
  assert.equal(rule(block, 'body[data-sheet-scene-lab] .stage.scene-pending')['min-height'], '0');
  assert.match(read('assets/pages/scene-lab.css'), /@media \(min-width: 821px\) \{body\[data-sheet-scene-lab\] \.stage\.scene-pending\{position:sticky!important;\}\}/);
  assert.equal(rule(block, ':is(.scene-slot,.geometry-stage,body[data-sheet-scene-lab] .stage).scene-pending>.scene-activate').position, 'absolute');
  // AI 3D frames on a phone: a compact pill, with the waiting still kept clear above it.
  const ai3dPhone = block.slice(block.indexOf('@media(max-width:560px){'));
  assert.equal(rule(ai3dPhone, ':is(.ai3d-preview,.ai3d-examples) .scene-slot.scene-pending>.scene-activate')['min-height'], '32px');
  assert.equal(rule(ai3dPhone, ':is(.ai3d-preview,.ai3d-examples) .scene-slot.scene-pending>.scene-poster')['padding-bottom'], '24px');
  // /web.html: the button waits at the foot, and at the top on a phone, where the badge takes the foot.
  const webButton = rule(block, '.web-demo__canvas-wrap.scene-pending>.scene-activate');
  assert.equal(webButton.position, 'absolute'); assert.equal(webButton.bottom, 'var(--space-16)');
  assert.match(block, /@media\(max-width:480px\)\{\.web-demo__canvas-wrap\.scene-pending>\.scene-activate\{top:var\(--space-16\);bottom:auto;\}\}/);
  // What shrank the waiting frames to their poster is gone (the playground keeps its own frame rule).
  assert.doesNotMatch(css, /padding-top:62\.5%|\.stage\.scene-pending>img\.poster|shopify-stage__viewport\.scene-pending \{ aspect-ratio:auto|\.scene-slot\.scene-pending\{min-height:0;aspect-ratio:auto;\}/);
  assert.doesNotMatch(css, /:is\(\.geometry-stage,\.stage,/);
  // /geometry-demo: the shape count keeps its line before the scene fills it in, at every width.
  const geometry = read('assets/pages/geometry-demo.css');
  const reserve = geometry.indexOf('.demo-frame .shape-count:empty::before{content:"0 shapes";visibility:hidden;}');
  assert.ok(reserve > 0 && reserve < geometry.indexOf('@media(max-width:820px)'), 'shape-count reserve outside the phone query');
  // The posters of the transparent scenes are transparent captures of them, so the frame does not flash dark in light mode.
  for (const [page, poster] of [['ai-3d.html', 'perseverance-ai3d.webp'], ['ai-3d.html', 'phoenix-ai3d.webp'], ['ai-3d.html', 'waterbottle-ai3d.webp'],
    ['ai-3d.html', 'shoe-ai3d.webp'], ['ai-3d.html', 'canon-ai3d.webp'], ['web.html', 'perseverance-web.webp']]) {
    assert.ok(read(page).includes(`class="scene-poster" src="/assets/posters/${poster}"`), `${page}: ${poster}`);
    const file = readFileSync(resolve(root, 'assets/posters', poster));
    assert.equal(file.toString('latin1', 12, 16), 'VP8X', poster);
    assert.ok(file[20] & 0x10, `${poster} has an alpha channel`);
  }
  assert.doesNotMatch(read('ai-3d.html') + read('web.html'), /thumb-web-demo\.webp|posters\/phoenix-web\.webp/);
  // The posters these pages used before stay served while a visitor's cached HTML (4 h at the edge) may still ask for them.
  for (const old of ['assets/demos-v4/thumb-web-demo.webp', 'assets/posters/phoenix-web.webp']) assert.ok(existsSync(resolve(root, old)), old);
});

test('the hero install lines break only at their hints and copy the exact Gradle line', () => {
  const html = read('index.html');
  for (const artifact of ['sceneview', 'sceneview-compose']) {
    // The source carries the placeholder; the deploy runs these tests again once prepare-site.py has put the version in.
    const version = String.raw`(?:\{\{SCENEVIEW_VERSION\}\}|\d+\.\d+\.\d+(?:-[\w.]+)?)`;
    const shown = new RegExp(`<code data-version-text>implementation\\(<wbr>"io\\.github\\.<wbr>sceneview:<wbr>${artifact === 'sceneview' ? 'sceneview:' : '<span>sceneview-compose:</span>'}<wbr><span>${version}"\\)</span></code>`);
    assert.match(html, shown, `${artifact}: hints and unbreakable segments`);
    assert.match(html, new RegExp(`data-copy-text='implementation\\("io\\.github\\.sceneview:${artifact}:${version}"\\)'`), `${artifact}: copy text`);
  }
  const css = read('assets/v2.css');
  assert.ok(css.includes('.hero-install-panel code:has(wbr){white-space:normal;overflow-wrap:normal;}'));
  assert.ok(css.includes('.hero-install-panel code>span{white-space:nowrap;}'));
  // The local-dev fill rewrites text nodes, so the hints survive it.
  assert.match(read('assets/home-interactive.js'), /createTreeWalker\([^)]*SHOW_TEXT/);
});

// The loader in a real Chrome, with Google's live gtag.js. A gtag release that starts storing
// anything on the device, or stops sending once it cannot, fails this test and the deploy with it.
// Hits are caught in the page and never reach Google. CI (ubuntu-latest) has Google Chrome;
// a machine without Chrome skips, except in CI where that is a failure.
test('a link to a section lands below the fixed header, on every page', () => {
  const css = read('assets/v2.css');
  assert.equal(rule(css, 'html')['scroll-padding-top'], 'calc(var(--header-h) + var(--space-16))');
  // A second offset would add up with this one.
  for (const sheet of [css, ...readdirSync(resolve(root, 'assets/pages')).map(f => read(`assets/pages/${f}`))]) {
    assert.doesNotMatch(sheet, /scroll-margin-top/);
  }
});

test('GA4 loader counts page views and stores nothing, in a real browser with live gtag.js', {timeout: 120000}, async t => {
  const { spawn } = require('node:child_process');
  const { mkdtempSync, rmSync } = require('node:fs');
  const { tmpdir } = require('node:os');
  const http = require('node:http');
  const chromePath = [process.env.CHROME_PATH, '/usr/bin/google-chrome', '/usr/bin/google-chrome-stable', '/usr/bin/chromium',
    '/usr/bin/chromium-browser', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'].find(p => p && existsSync(p));
  if (!chromePath) {
    if (process.env.CI) assert.fail('no Chrome found to check that the GA4 loader stores nothing');
    t.skip('no Chrome on this machine');
    return;
  }
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const page = '<!doctype html><html><head><title>GA4 storage check</title><script src="/assets/analytics.js"></script></head><body><p>check</p></body></html>';
  const server = http.createServer((req, res) => {
    if (req.url.startsWith('/assets/analytics.js')) { res.writeHead(200, {'content-type': 'text/javascript'}); res.end(read('assets/analytics.js')); return; }
    res.writeHead(200, {'content-type': 'text/html; charset=utf-8'}); res.end(page);
  });
  await new Promise(r => server.listen(0, '127.0.0.1', r));
  const profile = mkdtempSync(resolve(tmpdir(), 'ga4-check-'));
  let ws;
  const chrome = spawn(chromePath, ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + profile, '--no-first-run',
    '--no-default-browser-check', '--disable-extensions', ...(process.platform === 'linux' ? ['--no-sandbox'] : []), 'about:blank'], {stdio: 'ignore'});
  // On a timeout, stop Chrome and the server so the test process can exit.
  t.signal.addEventListener('abort', () => { chrome.kill('SIGKILL'); server.closeAllConnections(); server.close(); if (ws) ws.close(); });
  try {
    let port;
    for (let i = 0; i < 150 && !port; i++) { await sleep(200); try { port = readFileSync(resolve(profile, 'DevToolsActivePort'), 'utf8').split('\n')[0]; } catch {} }
    assert.ok(port, 'Chrome did not start');
    const target = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, {method: 'PUT'})).json();
    ws = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
    let id = 0; const pending = new Map();
    const requests = [];
    ws.onmessage = m => {
      const d = JSON.parse(m.data);
      if (d.id && pending.has(d.id)) { pending.get(d.id)(d); pending.delete(d.id); }
      if (d.method === 'Network.requestWillBeSent') requests.push(d.params.request);
    };
    ws.onclose = () => { for (const settle of pending.values()) settle({error: {message: 'Chrome closed the connection'}}); pending.clear(); };
    const send = (method, params = {}) => new Promise((r, j) => { const n = ++id; pending.set(n, d => d.error ? j(new Error(method + ': ' + d.error.message)) : r(d.result)); ws.send(JSON.stringify({id: n, method, params})); });
    const evaluate = async expression => (await send('Runtime.evaluate', {expression, returnByValue: true, awaitPromise: true})).result.value;
    await send('Page.enable'); await send('Network.enable');
    // Catch measurement requests in the page: they are recorded and answered locally, never sent.
    await send('Page.addScriptToEvaluateOnNewDocument', {source: `window.__hits = []; (() => {
      const isHit = u => /google-analytics\\.com|analytics\\.google\\.com/.test(String(u));
      const record = (u, body) => window.__hits.push({url: String(u), body: typeof body === 'string' ? body : ''});
      const f = window.fetch.bind(window); window.fetch = (u, o) => isHit(u) ? (record(u, o && o.body), Promise.resolve(new Response('', {status: 204}))) : f(u, o);
      const b = navigator.sendBeacon && navigator.sendBeacon.bind(navigator); if (b) navigator.sendBeacon = (u, d) => isHit(u) ? (record(u, d), true) : b(u, d);
    })();`});
    const origin = `http://localhost:${server.address().port}`;
    // A visitor from before 6 December still holds the tag's two-year cookies.
    for (const name of ['_ga', '_ga_HX1JWGSMTH']) {
      await send('Network.setCookie', {name, value: name === '_ga' ? 'GA1.1.111.222' : 'GS2.1.s1', url: origin + '/', expires: Date.now() / 1000 + 3e7});
    }
    // Every event sent so far, each reading its own parameters first, then its request's
    // (GA4 batches events in the request body).
    const sentEvents = async () => ((await evaluate('window.__hits || []')) || []).flatMap(hit => {
      const shared = new URL(hit.url).searchParams;
      const lines = hit.body ? hit.body.split('\n').filter(Boolean) : [''];
      return lines.map(line => { const own = new URLSearchParams(line); return {get: k => own.has(k) ? own.get(k) : shared.get(k)}; });
    });
    // The first page_view sent for `page`.
    const pageView = async (page, label) => {
      let event;
      for (let i = 0; i < 100 && !event; i++) {
        await sleep(200);
        event = (await sentEvents()).find(e => e.get('en') === 'page_view' && e.get('dl') === page);
      }
      if (!event) await noQueries();
      assert.ok(event, `no GA4 page_view for ${label}: gtag.js stopped sending (or did not load)`);
      return event;
    };
    const noQueries = async () => {
      for (const e of await sentEvents()) for (const k of ['dl', 'dr']) {
        assert.doesNotMatch(e.get(k) || '', /[?#]/, `${k} of a ${e.get('en')} keeps a query string or fragment`);
      }
    };
    const storesNothing = async () => {
      const {cookies} = await send('Network.getAllCookies');
      assert.deepEqual(cookies.map(c => c.name), [], 'no cookie is stored, and old ones are gone');
      assert.deepEqual(await evaluate('[Object.keys(localStorage), Object.keys(sessionStorage)]'), [[], []], 'nothing in localStorage or sessionStorage');
    };
    const ids = [];
    // A page opened with a query string, then a link from it: neither query string is sent.
    for (const [path, expected, referrer] of [['/?token=abc&q=findme#top', '/', null], ['/second/', '/second/', '/']]) {
      if (referrer) await evaluate(`location.href = ${JSON.stringify(path)}`);
      else await send('Page.navigate', {url: origin + path});
      const hit = await pageView(origin + expected, path);
      assert.equal(hit.get('gcs'), 'G101', 'analytics storage granted, advertising denied');
      assert.match(hit.get('cid'), /^\d+\.\d+$/);
      assert.notEqual(hit.get('cid'), '111.222', 'an old _ga cookie is never reused');
      if (referrer) assert.equal(hit.get('dr'), origin + referrer);
      ids.push(hit.get('cid'));
      await storesNothing();
      await noQueries();
    }
    assert.notEqual(ids[0], ids[1], 'each page load has its own id');
    // A page changed without a load, as the docs' instant navigation does: GA4 counts it on the
    // history change (privacy.html describes this), still storing nothing.
    await evaluate(`history.pushState({}, '', '/third/?h=searched+words#part')`);
    const nav = await pageView(origin + '/third/', 'an instant navigation');
    assert.equal(nav.get('dr'), origin + '/second/');
    assert.equal(nav.get('cid'), ids[1], 'held in memory for the tab, as privacy.html says');
    await storesNothing();
    await noQueries();
    assert.doesNotMatch(JSON.stringify(await evaluate('window.__hits')), /findme|searched/, 'no search words from an address');
    // Where neither fetch nor sendBeacon works, the tag sends an image request: its addresses
    // are cleaned too. Seen at the network layer, where the analytics hosts are blocked.
    await send('Network.setBlockedURLs', {urls: ['*google-analytics.com*', '*analytics.google.com*']});
    await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => {
      const isHit = u => /google-analytics\\.com|analytics\\.google\\.com/.test(String(u));
      const f = window.fetch; window.fetch = (u, o) => { if (isHit(u)) throw new TypeError('no fetch'); return f(u, o); };
      const b = navigator.sendBeacon && navigator.sendBeacon.bind(navigator); if (b) navigator.sendBeacon = (u, d) => isHit(u) ? false : b(u, d);
    })();`});
    await send('Page.navigate', {url: origin + '/fallback/?token=abc'});
    await sleep(3000);
    // An image request to the collector, as the tag's fallback makes it, leaves cleaned.
    await evaluate(`new Image().src = 'https://region1.google-analytics.com/g/collect?v=2&en=page_view&dl=' + encodeURIComponent(location.origin + '/fallback/next/?h=searched+words') + '&dr=' + encodeURIComponent(location.origin + '/view.html?url=signed')`);
    let images = [];
    for (let i = 0; i < 50 && !images.some(r => /fallback%2Fnext/.test(r.url)); i++) {
      await sleep(200);
      images = requests.filter(r => /\/g\/collect/.test(r.url) && r.method === 'GET');
    }
    assert.ok(images.some(r => new URL(r.url).searchParams.get('dl') === origin + '/fallback/next/'), 'an image hit leaves with its address cleaned');
    for (const r of images) {
      const q = new URL(r.url).searchParams;
      for (const k of ['dl', 'dr']) assert.doesNotMatch(q.get(k) || '', /[?#]/, `${k} of an image hit keeps a query string`);
    }
    await storesNothing();
  } finally {
    if (ws) ws.close();
    chrome.kill('SIGKILL');
    server.closeAllConnections();
    server.close();
    await sleep(300);
    try { rmSync(profile, {recursive: true, force: true, maxRetries: 10, retryDelay: 200}); } catch {}
  }
});

test('True Size uses the same dimensions for the camera, credits and downloadable models', async () => {
  const { objects, measurement } = await import(resolve(root, 'true-size/scale.mjs'));
  const html = read('true-size/index.html');
  for (const item of objects) {
    const glb = readFileSync(resolve(root, 'true-size/models', item.id + '.glb'));
    assert.equal(glb.toString('ascii', 0, 4), 'glTF');
    const doc = JSON.parse(glb.toString('utf8', 20, 20 + glb.readUInt32LE(12)));
    const bounds = doc.meshes[0].primitives.map(p => doc.accessors[p.attributes.POSITION]);
    for (const [k, size] of item.size.entries()) {
      const extent = Math.max(...bounds.map(b => b.max[k])) - Math.min(...bounds.map(b => b.min[k]));
      assert.ok(Math.abs(extent - size) < 0.00001, item.id);
    }
    const row = html.split('<li id="' + item.id + '">')[1].split('</li>')[0];
    assert.ok(row.includes(measurement(item.value).join(' ')), item.id);
    assert.ok(row.includes(doc.asset.extras.source), item.id);
    assert.ok(row.includes('creativecommons.org/'), item.id);
    assert.ok(existsSync(resolve(root, 'true-size/prints', item.id + '.webp')), item.id);
  }
  assert.ok(html.includes('utm_campaign%3Dtrue_size'));
  assert.ok(existsSync(resolve(root, 'true-size/og.jpg')));
});

test('True Size keeps a continuous zoom and a 1.70 m figure while crossing the row', async () => {
  const { objects, layout, tick, positionAt, last } = await import(resolve(root, 'true-size/scale.mjs'));
  for (const [width, height] of [[320, 568], [390, 844], [844, 390], [768, 1024], [1440, 900]]) {
    const view = layout(width, height);
    let previous, before;
    for (let i = 0; i <= last * 200; i++) {
      const v = view(i / 200);
      assert.ok(Math.abs(v.figure.height * v.span / height - 1.70) < 1e-8);
      assert.ok(Math.abs(positionAt(tick(v.value)) - v.position) < 0.0001);
      if (i % 200 === 0) assert.ok(Math.abs(v.value - objects[i / 200].value) < 1e-8);
      if (previous) {
        assert.ok(v.value > previous.value && v.x >= previous.x && v.span >= previous.span);
        assert.ok(Math.abs(v.figure.foot - previous.figure.foot) < 2);
        assert.ok(Math.abs(v.figure.opacity - previous.figure.opacity) < 0.01);
      }
      // A sharp change of log zoom speed at a stop feels like a cut.
      if (before) assert.ok(Math.abs(Math.log(v.span * before.span / previous.span ** 2)) < 0.0003);
      before = previous;
      previous = v;
    }
  }
});

test('/production.html loads YouTube only on click via youtube-nocookie, keeps a tight CSP and stays in sync with apps.json', () => {
  const html = read('production.html');
  const apps = JSON.parse(read('assets/data/apps.json')).filter(app => !app.homeOnly);

  // Tight CSP: only youtube-nocookie.com for frames and same-origin media for self-hosted screen recordings.
  const policy = html.match(/<meta\b[^>]*http-equiv="Content-Security-Policy"[^>]*content="([^"]+)"/i)[1];
  const directives = Object.fromEntries(policy.split(';').map(part => part.trim()).filter(Boolean).map(part => {
    const [name, ...values] = part.split(/\s+/);
    return [name, values];
  }));
  assert.deepEqual(directives['frame-src'], ['https://www.youtube-nocookie.com']);
  assert.deepEqual(directives['media-src'], ["'self'"]);

  // Zero iframes and zero third-party YouTube image/embed requests in initial markup.
  assert.doesNotMatch(html, /<iframe\b/i);
  assert.doesNotMatch(html, /i\.ytimg\.com|youtube-nocookie\.com\/embed/);

  // Only proven apps carry videos; unproven apps stay text-only until verified on device.
  for (const name of ['IKEA', 'Philips Hue', 'Bitkey']) {
    assert.equal(apps.find(app => app.name === name).video, undefined, `${name} must not have an unproven video`);
  }
  const videos = apps.filter(app => app.video);
  assert.ok(videos.length >= 1, 'at least one verified app video is showcased');
  for (const app of videos) {
    const v = app.video;
    assert.match(html, new RegExp(`id="clip-${v.slug}"`), app.name);
    assert.match(html, new RegExp(`href="#clip-${v.slug}"`), `${app.name} catalog card links to its clip`);
    assert.ok(v.poster.startsWith('/assets/apps/') && v.poster.endsWith('.webp'), `${app.name} poster is self-hosted WebP`);
    assert.ok(existsSync(resolve(root, v.poster.slice(1))), `${app.name} poster file exists`);
    if (v.type === 'youtube') {
      assert.match(v.id, /^[A-Za-z0-9_-]{11}$/, app.name);
      assert.match(html, new RegExp(`data-yt-id="${v.id}"`), app.name);
    } else if (v.type === 'video') {
      assert.ok(v.src.startsWith('/assets/apps/'), `${app.name} self-hosted video is local`);
      assert.ok(existsSync(resolve(root, v.src.slice(1))), `${app.name} video file exists`);
    }
  }

  // Exercise assets/production-videos.js click-to-load, Escape close, and reduced-motion gating.
  const handlers = {};
  let focused = null;
  let embed = null;
  const playBtn = {
    hidden: false,
    dataset: { ytId: 'F2HbihZP8z0', ytTitle: 'Wikiloc AR Peak Identifier official video' },
    focus() { focused = 'play'; },
    closest: (sel) => sel === '.prod-clip' ? clip : sel === '.prod-stage' ? stage : null,
  };
  const unloadBtn = {
    hidden: true,
    closest: (sel) => sel === '.prod-clip' ? clip : null,
  };
  const stage = {
    querySelector: (sel) => sel === 'iframe.prod-embed' ? embed : null,
    append(el) { embed = el; },
  };
  const clip = {
    id: 'clip-wikiloc',
    dataset: {},
    querySelector: (sel) => sel === 'iframe.prod-embed' ? embed : sel === '.prod-play' ? playBtn : sel === '.prod-unload' ? unloadBtn : null,
    closest: (sel) => sel === '.prod-clip' ? clip : null,
  };
  const videoState = { paused: true, plays: 0, pauses: 0 };
  const selfVideo = {
    get paused() { return videoState.paused; },
    play() { videoState.paused = false; videoState.plays++; return Promise.resolve(); },
    pause() { videoState.paused = true; videoState.pauses++; },
  };
  const loopToggle = {
    attrs: {},
    textContent: 'Play',
    setAttribute(k, v) { this.attrs[k] = v; },
    closest: (sel) => sel === '.prod-clip' ? selfClip : null,
  };
  const selfClip = {
    dataset: {},
    querySelector: (sel) => sel === 'video.prod-video' ? selfVideo : sel === '.prod-loop-toggle' ? loopToggle : null,
  };
  let ioCallback = null;
  const gtagCalls = [];
  const doc = {
    activeElement: null,
    addEventListener(type, fn) { handlers[type] = fn; },
    querySelector: (sel) => sel === '[data-app-videos]' ? { querySelectorAll: () => [selfClip] } : null,
    createElement(tag) {
      return {
        tagName: tag.toUpperCase(),
        focus() { focused = tag; },
        remove() { embed = null; },
      };
    },
  };
  const win = {
    matchMedia: () => ({ matches: true, addEventListener() {} }),
    gtag: (...args) => gtagCalls.push(args),
  };
  runInNewContext(read('assets/production-videos.js'), {
    document: doc,
    window: win,
    IntersectionObserver: function(cb) { ioCallback = cb; return { observe() {} }; },
  });

  // Under prefers-reduced-motion: reduce, a self-hosted clip entering view stays paused.
  ioCallback([{ target: selfClip, isIntersecting: true }]);
  assert.equal(videoState.plays, 0);
  assert.equal(loopToggle.attrs['aria-pressed'], 'false');

  // Manual toggle plays and pauses the self-hosted clip.
  handlers.click({ target: { closest: (sel) => sel === '.prod-loop-toggle' ? loopToggle : null } });
  assert.equal(videoState.plays, 1);
  assert.equal(loopToggle.attrs['aria-pressed'], 'true');
  handlers.click({ target: { closest: (sel) => sel === '.prod-loop-toggle' ? loopToggle : null } });
  assert.equal(videoState.pauses, 2);
  assert.equal(selfClip.dataset.userPaused, 'true');

  // Clicking the YouTube facade mounts youtube-nocookie.com only on demand.
  handlers.click({ target: { closest: (sel) => sel === '.prod-play[data-yt-id]' ? playBtn : null } });
  assert.ok(embed);
  assert.equal(embed.src, 'https://www.youtube-nocookie.com/embed/F2HbihZP8z0?autoplay=1&rel=0');
  assert.equal(playBtn.hidden, true);
  assert.equal(unloadBtn.hidden, false);
  assert.equal(focused, 'iframe');
  assert.equal(gtagCalls[0][1], 'production_video_play');

  // Escape while focused inside the clip removes the iframe and restores focus to Play.
  doc.activeElement = clip;
  handlers.keydown({ key: 'Escape', defaultPrevented: false });
  assert.equal(embed, null);
  assert.equal(playBtn.hidden, false);
  assert.equal(unloadBtn.hidden, true);
  assert.equal(focused, 'play');
});
