const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const read = file => fs.readFileSync(file, 'utf8');

test('documentation cannot instantiate the GitHub stats widget or copy stale chrome', () => {
  const source = read('docs/overrides/partials/source.html');
  assert.doesNotMatch(source, /data-md-component="source"/);
  assert.match(source, /href="https:\/\/github.com\/sceneview\/sceneview"/);
  const css = read('docs/docs/stylesheets/extra.css');
  assert.match(css, /@import url\("\/assets\/chrome.css"\)/);
  assert.match(css, /@import url\("\/assets\/design-tokens.css"\)/);
  assert.doesNotMatch(css, /--page:\s*#/);
});

test('public footer exposes developer resources and the demo list', () => {
  const html = read('website-static/index.html').match(/<footer[\s\S]*?<\/footer>/)[0];
  for (const href of ['/docs/samples/','/api/sceneview/latest/sceneview/','/docs/migration/','/docs/contributing/','/docs/changelog/','/credits.html','/privacy.html','/production.html','/playground.html','/view.html','/geometry-demo.html','/web.html']) assert.ok(html.includes(`href="${href}"`),href);
  assert.doesNotMatch(html, /scene-lab|rerun\/|Made with SceneView|All demos/);
});

test('mobile navigation toggles its accessible expanded state', () => {
  let click, expanded='false', label, open;
  const button = {getAttribute:()=>expanded,setAttribute:(key,value)=>key==='aria-expanded'?expanded=value:label=value,closest:()=>({classList:{toggle:(key,value)=>{open=value;}}})};
  vm.runInNewContext(read('website-static/assets/site-data.js'), {
    document:{addEventListener:(event,fn)=>{click=fn;},querySelector:()=>null,querySelectorAll:()=>[]}
  });
  click({target:{closest:selector=>selector === '.nav-toggle' ? button : null}});
  assert.equal(expanded,'true');assert.equal(open,true);assert.equal(label,'Close main navigation');
  click({target:{closest:selector=>selector === '.nav-toggle' ? button : null}});
  assert.equal(expanded,'false');assert.equal(open,false);assert.equal(label,'Open main navigation');
});

test('entry pages offer model input and platform choices', () => {
  assert.match(read('website-static/open/index.html'), /Choose a model or demo/);
  assert.match(read('website-static/open/index.html'), /Try sample models/);
  assert.match(read('website-static/view.html'), /if \(!rawUrl\) \{ showEmpty\(\); return; \}/);
  const go = read('website-static/go/index.html');
  assert.match(go, /<h1>Get SceneView<\/h1>/);
  assert.doesNotMatch(go, /Redirecting automatically|location\.(?:href|replace|assign)/);
  const ai = read('website-static/ai-3d.html');
  assert.doesNotMatch(ai, /correct on the first try|ai3d-msg__avatar|example-card__prompt-icon/);
  assert.match(ai,/data-scene-manual/);
  assert.doesNotMatch(go+ai, /assets\/support.js/);
});


test('documentation buttons toggle the Material drawer and focus search', () => {
  let click, focused = false;
  const toggles = {__drawer:{id:"__drawer",checked:false,dispatchEvent(){}},__search:{id:"__search",checked:false,dispatchEvent(){}}};
  vm.runInNewContext(read('website-static/assets/site-data.js'), {
    Event: function(type) { this.type = type; },
    document:{addEventListener:(event,fn)=>{click=fn;},getElementById:id=>toggles[id],querySelector:selector=>selector.includes('search-query') ? {focus:()=>{focused=true;}} : null,querySelectorAll:()=>[]}
  });
  for (const id of ['__drawer','__search']) {
    click({target:{closest:selector=>selector === '[data-docs-toggle]' ? {dataset:{docsToggle:id}} : null}});
    assert.equal(toggles[id].checked,true);
  }
  assert.equal(focused,true);
});

test('in-site and README anchors point at a real target', () => {
  const {readdirSync, existsSync, readFileSync} = fs;
  const root = 'website-static';
  const {join, dirname, extname} = require('node:path');
  const pages = [];
  const walk = (dir) => readdirSync(dir, {withFileTypes: true}).forEach((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) walk(path); else if (entry.name.endsWith('.html')) pages.push(path);
  });
  walk(root);
  const idCache = new Map();
  const idsOf = (file) => {
    if (!idCache.has(file)) idCache.set(file, new Set([...readFileSync(file, 'utf8').matchAll(/\b(?:id|name)="([^"]+)"/g)].map((m) => m[1])));
    return idCache.get(file);
  };
  const readme = 'README.md';
  const slug = (title) => title.trim().toLowerCase().replace(/[^\w\- ]/g, '').replace(/ /g, '-');
  const readmeIds = existsSync(readme) ? new Set([...readFileSync(readme, 'utf8').matchAll(/^#+ (.+)$/gm)].map((m) => slug(m[1]))) : null;
  const broken = [];
  for (const page of pages) {
    for (const [, href] of readFileSync(page, 'utf8').matchAll(/href="([^"]*#[^"]+)"/g)) {
      const [url, fragment] = href.replace(/&amp;/g, '&').split('#');
      if (!fragment || fragment.startsWith('/')) continue;
      if (/^https:\/\/github\.com\/sceneview\/sceneview\/?$/.test(url)) {
        if (readmeIds && !readmeIds.has(fragment)) broken.push(`${page}: ${href}`);
        continue;
      }
      if (/^[a-z]+:/i.test(url)) continue;
      let target = url === '' ? page : url.startsWith('/') ? join(root, url) : join(dirname(page), url);
      if (url.endsWith('/') || (existsSync(target) && !extname(target))) target = join(target, 'index.html');
      else if (!extname(target) && existsSync(`${target}.html`)) target = `${target}.html`;
      if (existsSync(target) && !idsOf(target).has(fragment)) broken.push(`${page}: ${href}`);
    }
  }
  assert.deepEqual(broken, []);
});
