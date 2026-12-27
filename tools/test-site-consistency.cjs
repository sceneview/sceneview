const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const read = file => fs.readFileSync(file, 'utf8');
// CI runs this file; the docs sidebar sponsors slot has its own (sponsors.json, partial, script).
require('./test-sponsors-slot.cjs');

test('AI discovery links distinguish the index from the full API reference', () => {
  const pages = fs.readdirSync('website-static', {recursive: true})
    .filter(file => file.endsWith('.html')).map(file => 'website-static/' + file);
  for (const file of ['docs/overrides/main.html', ...pages]) {
    const head = read(file).split('</head>')[0];
    if (file.startsWith('website-static/') && !head.includes('rel="llms')) continue;
    assert.match(head, /<link rel="llms" href="\/llms\.txt"[^>]*title="[^"]*Index"/i, file);
    assert.match(head, /<link rel="llms-full" href="\/llms-full\.txt"[^>]*title="[^"]*Full API Reference"/i, file);
  }
  assert.ok(read('docs/docs/llms-full.txt').includes('[Full API reference](https://sceneview.dev/llms-full.txt)'));
  assert.ok(read('llms.txt').includes('[API index](https://sceneview.dev/llms.txt)'));
});

test('documentation cannot instantiate the GitHub stats widget or copy stale chrome', () => {
  const source = read('docs/overrides/partials/source.html');
  assert.doesNotMatch(source, /data-md-component="source"/);
  assert.match(source, /href="https:\/\/github.com\/sceneview\/sceneview"/);
  const css = read('docs/docs/stylesheets/extra.css');
  assert.match(css, /@import url\("\/assets\/chrome.css"\)/);
  assert.match(css, /@import url\("\/assets\/design-tokens.css"\)/);
  assert.doesNotMatch(css, /--page:\s*#/);
});

test('deployed pages load every local stylesheet and script with the deploy version (prepare-site)', () => {
  // The CDN keeps CSS and JS for 4 h: without ?v=, a returning visitor got the new page with the old CSS or JS.
  const os = require('node:os'), path = require('node:path'), {spawnSync} = require('node:child_process');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'sceneview-asset-versions-'));
  try {
    const code = file => fs.statSync(file).isDirectory() || /\.(?:html|css|m?js)$/.test(file);
    fs.cpSync('website-static', path.join(dir, 'site'), {recursive: true, filter: code});
    fs.cpSync('samples/web-demo/site', path.join(dir, 'web-demo'), {recursive: true, filter: code});
    const run = spawnSync('python3', ['tools/prepare-site.py', '--source', path.join(dir, 'site'), '--web-demo', path.join(dir, 'web-demo')],
      {encoding: 'utf8', env: {...process.env, GITHUB_STARS: '', GITHUB_SHA: 'feedc0ffee12feedc0ffee12'}});
    assert.equal(run.status, 0, run.stderr);
    const local = url => !/^(?:[a-z][\w+.-]*:|\/\/)/i.test(url) && /\.(?:css|m?js)$/.test(url.split(/[?#]/)[0]);
    let count = 0;
    for (const tree of ['site', 'web-demo']) {
      for (const file of fs.readdirSync(path.join(dir, tree), {recursive: true}).map(String).filter(f => /\.(?:html|css)$/.test(f))) {
        const text = fs.readFileSync(path.join(dir, tree, file), 'utf8');
        const urls = file.endsWith('.css')
          ? [...text.matchAll(/@import\s+(?:url\()?\s*['"]?([^'")\s;]+)/g)].map(m => m[1])
          : [...text.matchAll(/<(?:script|link)\b[^>]*>/gi)].flatMap(tag => [...tag[0].matchAll(/\s(?:src|href|data-scene-src)=["']([^"']+)/g)].map(m => m[1]));
        for (const url of urls.filter(local)) {
          count++;
          assert.equal(new URL(url, 'https://sceneview.dev/').searchParams.get('v'), 'feedc0ffee12', `${tree}/${file}: ${url}`);
        }
      }
    }
    assert.ok(count > 200, `only ${count} stylesheet and script URLs checked`);
  } finally { fs.rmSync(dir, {recursive: true, force: true}); }
});

test('public footer exposes developer resources and the demo list', () => {
  const html = read('website-static/index.html').match(/<footer[\s\S]*?<\/footer>/)[0];
  for (const href of ['/docs/samples/','/api/sceneview/latest/sceneview/','/api/sceneview/latest/arsceneview/','/docs/migration/','/docs/contributing/','/docs/changelog/','/credits.html','/privacy.html','/production.html','/showcase.html','/view.html','/web-demo/','/web.html']) assert.ok(html.includes(`href="${href}"`),href);
  assert.doesNotMatch(html, /playground\.html|geometry-demo\.html|scene-lab|rerun\/|Made with SceneView|All demos/);
});

test('mobile navigation toggles its accessible expanded state', () => {
  let click, expanded='false', label, open;
  const button = {getAttribute:()=>expanded,setAttribute:(key,value)=>key==='aria-expanded'?expanded=value:label=value,closest:()=>({classList:{toggle:(key,value)=>{open=value;}}})};
  vm.runInNewContext(read('website-static/assets/site-data.js'), {
    document:{addEventListener:(event,fn)=>{if (event === 'click') click=fn;},querySelector:()=>null,querySelectorAll:()=>[]}
  });
  click({target:{closest:selector=>selector === '.nav-toggle' ? button : null}});
  assert.equal(expanded,'true');assert.equal(open,true);assert.equal(label,'Close main navigation');
  click({target:{closest:selector=>selector === '.nav-toggle' ? button : null}});
  assert.equal(expanded,'false');assert.equal(open,false);assert.equal(label,'Open main navigation');
});

test('Escape closes the open phone menu or docs drawer and gives focus back to its button', () => {
  let keydown, clicked = 0, focused = null, changed = false;
  const menu = {click:()=>{clicked++;},focus:()=>{focused='menu';}};
  const drawer = {checked:true,dispatchEvent:()=>{changed=true;}};
  let menuOpen = true;
  vm.runInNewContext(read('website-static/assets/site-data.js'), {
    Event: function(type) { this.type = type; },
    document:{addEventListener:(event,fn)=>{if (event === 'keydown') keydown=fn;},getElementById:id=>id === '__drawer' ? drawer : null,
      querySelector:selector=>selector.startsWith('.nav-toggle') ? (menuOpen ? menu : null) : selector.startsWith('[data-docs-toggle') ? {focus:()=>{focused='drawer';}} : null,querySelectorAll:()=>[]}
  });
  keydown({key:'Enter'}); assert.equal(clicked,0);
  keydown({key:'Escape'}); assert.equal(clicked,1); assert.equal(focused,'menu'); assert.equal(drawer.checked,true);
  menuOpen = false;
  keydown({key:'Escape'}); assert.equal(drawer.checked,false); assert.equal(changed,true); assert.equal(focused,'drawer');
});

test('Escape closes docs search first and returns focus to the actual desktop or phone opener', () => {
  for (const viewport of ['desktop', 'phone']) {
    const handlers = {}, changes = [];
    let focused = null, menuClicks = 0;
    const search = {id:'__search', checked:false, dispatchEvent:event=>changes.push(event)};
    const drawer = {checked:true};
    const opener = {dataset:{docsToggle:'__search'}, focus:()=>{focused=viewport;}};
    vm.runInNewContext(read('website-static/assets/site-data.js'), {
      Event: function(type, options) { this.type = type; this.bubbles = options.bubbles; },
      document:{addEventListener:(type,fn)=>{handlers[type]=fn;},
        getElementById:id=>id === '__search' ? search : drawer,
        querySelector:selector=>selector.includes('search-query') ? {focus:()=>{focused='query';}}
          : selector.startsWith('.nav-toggle') ? {click:()=>{menuClicks++;}} : null,
        querySelectorAll:()=>[]}
    });
    const click = () => handlers.click({target:{closest:selector=>selector === '[data-docs-toggle]' ? opener : null}});
    click();
    assert.equal(search.checked,true);
    assert.equal(focused,'query');
    handlers.keydown({key:'Enter'});
    handlers.keydown({key:'Escape',defaultPrevented:true});
    assert.equal(search.checked,true);
    handlers.keydown({key:'Escape'});
    assert.equal(search.checked,false);
    assert.equal(focused,viewport);
    assert.equal(drawer.checked,true);
    assert.equal(menuClicks,0);
    assert.equal(changes.length,2);
    assert.ok(changes.every(event=>event.type === 'change' && event.bubbles));
    click(); click();
    assert.equal(search.checked,false, 'click still closes search');
  }
});

test('docs pages agree with each other, with the code and with the site', () => {
  const {join} = require('node:path');
  const pages = [];
  const walk = dir => fs.readdirSync(dir, {withFileTypes: true}).forEach(entry => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) { if (entry.name !== 'internal') walk(path); }
    else if (entry.name.endsWith('.md') && !['changelog.md', 'contributing.md'].includes(entry.name)) pages.push(path);
  });
  walk('docs/docs');
  // Without front matter a page inherits mkdocs.yml's site_description, the same text on every page.
  const generic = pages.filter(file => !/^---\n[\s\S]*?^(?:description|redirect):/m.test(read(file).split(/\n---\n/)[0] + '\n'));
  assert.deepEqual(generic, [], 'docs pages need their own description');
  const stale = [
    /CodeLab/,                                    // "Codelab", as in the nav and the index
    /native renderers? per platform|uses its native renderer/i, // every maintained target renders with Filament
    /SIGABRT|SIGSEGV/,                            // no source names a signal; say "native crash (often in libfilament-jni.so)"
    /At least one light is required/i,            // SceneView adds a main light, a fill light and an IBL by default
    /Swift's `ARPlacementPhase`|all three platforms/, // the iOS package is end of life
    /thomas\.gorisse@gmail\.com/,                 // privacy.html's contact is hello@sceneview.dev
  ];
  const hits = [];
  for (const file of pages) for (const pattern of stale) if (pattern.test(read(file))) hits.push(`${file}: ${pattern}`);
  assert.deepEqual(hits, []);
  const mkdocs = read('docs/mkdocs.yml');
  assert.match(mkdocs, /API \(3D — sceneview\): https:\/\/sceneview\.dev\/api\/sceneview\/latest\/sceneview\//);
  assert.match(mkdocs, /API \(AR — arsceneview\): https:\/\/sceneview\.dev\/api\/sceneview\/latest\/arsceneview\//);
  // The docs home links both generated references, not the 3D module alone.
  assert.match(read('docs/docs/index.md'), /api\/sceneview\/latest\/arsceneview\//);
  // CONTRIBUTING.md (published as /docs/contributing/) points at the version catalog instead of
  // pinning an AGP patch release that Dependabot bumps every few weeks.
  assert.doesNotMatch(read('CONTRIBUTING.md'), /\b(?:AGP|Android Gradle Plugin) \d+\.\d+\.\d+/);
  assert.match(read('CONTRIBUTING.md'), /`agp` in\s+`gradle\/libs\.versions\.toml`/);
  // The quickstart's "entire app" passes every loader it creates.
  const quickstartApp = read('docs/docs/quickstart.md').match(/class MainActivity[\s\S]*?```/)[0];
  if (/val environmentLoader =/.test(quickstartApp)) assert.match(quickstartApp, /environmentLoader = environmentLoader/);
  // Google's Sceneform renders with Filament; only the open-source 1.16 reads glTF, 1.17.1 is identical to 1.15
  // (google-ar/sceneform-android-sdk README).
  assert.doesNotMatch(read('docs/docs/comparison.md'), /custom renderer|\.sfb \(deprecated\)|`\.sfb` format (?:is )?deprecated|glTF since 1\.16|after 1\.16 replaced/);
  // One name per advanced guide: the sidebar and the codelabs index use the same label.
  const index = read('docs/docs/codelabs/index.md');
  for (const [, label, file] of mkdocs.matchAll(/^\s*- ([^:\n]+): codelabs\/(guide-[\w-]+\.md)$/gm)) {
    assert.ok(index.includes(`[${label}](${file})`), `codelabs/index.md should link ${file} as "${label}"`);
  }
  // sceneview-compose is one target (Compose Multiplatform / desktop), not two rows.
  assert.equal(read('docs/docs/platforms.md').split('\n').filter(line => line.startsWith('|') && line.includes('`sceneview-compose`')).length, 1);
  assert.equal((read('website-static/companies.html').match(/<td data-label="Platform">[^<]*(?:Compose Multiplatform|Desktop)/g) || []).length, 1);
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

test('pages agree on platform maturity, product names and what each link leads to', () => {
  // One maturity line (README "Runs on", docs/platforms.md): Android Stable; Android TV,
  // web and desktop Alpha; Android XR an opt-in preview; Apple, Flutter, React Native EOL.
  const home = read('website-static/index.html');
  assert.doesNotMatch(home, /Web &amp; Desktop|Web \+ Desktop|plat-status--planned">Planned|Roadmap notes|detailed engine comparison/);
  assert.match(home, /<h3>Android XR<\/h3><span class="plat-status[^"]*">Preview, opt-in<\/span>[\s\S]*?href="\/docs\/android-xr\/"/);
  const companies = read('website-static/companies.html');
  assert.match(companies, /data-label="Platform">Android XR<\/td>/);
  assert.doesNotMatch(companies, /badge">end of life<|Android and iOS libraries/);
  assert.match(read('docs/docs/platforms.md'), /\| \*\*Android XR\*\* \|[^\n]*Preview, opt-in/);
  for (const file of ['website-static/go/ios/index.html', 'website-static/showcase.html', 'website-static/open/index.html', 'website-static/embed/index.html', 'website-static/preview/index.html']) {
    assert.doesNotMatch(read(file), /Android is Stable; web and desktop|Android TV, Web and Desktop|every maintained platform|for every platform|content="SceneView for iOS"|app on Android or iOS/, file);
  }
  // Hero Web tab: the viewer the site itself runs, after its Filament.js, and the visible line is what Copy copies.
  const webTab = home.match(/id="hp-web"[\s\S]*?<\/div>/)[0];
  assert.match(webTab, /<code[^>]*>[^<]*https:\/\/sceneview\.dev\/js\/filament\/filament\.js[^<]*https:\/\/sceneview\.dev\/js\/sceneview\.js/);
  // Names a reader finds in the app, on Google Play and in the setup guide.
  assert.doesNotMatch(read('website-static/view.html'), /3D AR Model Viewer/);
  const privacy = read('website-static/privacy.html');
  assert.doesNotMatch(privacy, /Report a bug|bug-report sheet|SceneView demo app/);
  assert.match(privacy, /&ldquo;Send feedback&rdquo; sheet/);
  for (const file of ['website-static/open/index.html', 'website-static/rerun/index.html']) assert.doesNotMatch(read(file), /APP_STORE_URL/, file);
  const options = [...home.matchAll(/<option value="[^"]+"[^>]*>([^<]+)/g)].map(m => m[1].replace(/&amp;/g, '&'));
  const named = read('website-static/ai-3d.html').match(/href="\/#ai-setup">([^<]+)<\/a>/)[1].replace(/&nbsp;/g, ' ').split(', ');
  for (const client of named) assert.ok(options.some(option => option.includes(client)), `${client} has no setup on the home page`);
  // Promises match the page they lead to.
  const production = read('website-static/production.html');
  assert.doesNotMatch(production, /custom features|Work with the maintainers/);
  assert.match(production, /href="\/teams.html"><b>Paid support<\/b>/);
  const funding = JSON.parse(read('website-static/funding.json'));
  assert.equal(funding.entity.email, 'hello@sceneview.dev');
  assert.doesNotMatch(JSON.stringify(funding.funding.plans), /listed nowhere/);
  const go = read('website-static/go/index.html');
  assert.doesNotMatch(go, /Download for your platform/);
  for (const short of ['chatgpt', 'claude', 'codex']) assert.match(go, new RegExp(`href="/go/${short}/"`), short);
  for (const file of ['website-static/404.html', 'website-static/ai-3d.html']) assert.doesNotMatch(read(file), /Back to Home/, file);
  assert.doesNotMatch(read('website-static/credits.html').split('BEGIN GENERATED CREDITS')[0], /licence|catalogue/);
  assert.doesNotMatch(read('website-static/use-cases.html'), /samples\/ios-demo|The iPhone demo/);
});

test('/open/ names each demo as the Android app titles the card it opens', () => {
  const app = 'samples/android-demo/src/main';
  const strings = {};
  for (const file of fs.readdirSync(`${app}/res/values`).filter(name => name.endsWith('.xml'))) {
    for (const [, key, value] of read(`${app}/res/values/${file}`).matchAll(/<string\s+name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)) {
      strings[key] = value.trim().replace(/\\'/g, "'").replace(/&amp;/g, '&');
    }
  }
  const live = {};
  const walk = dir => fs.readdirSync(dir, {withFileTypes: true}).forEach(entry => {
    const path = `${dir}/${entry.name}`;
    if (entry.isDirectory()) return walk(path);
    if (!entry.name.endsWith('.kt')) return;
    for (const [, body] of read(path).matchAll(/DemoEntry\(([\s\S]*?)\)/g)) {
      const id = body.match(/\bid\s*=\s*"([^"]+)"/), res = body.match(/titleRes\s*=\s*R\.string\.(\w+)/);
      if (id && res) live[id[1]] = strings[res[1]];
    }
  });
  walk(`${app}/java`);
  const router = read(`${app}/java/io/github/sceneview/demo/DeepLinkRouter.kt`);
  const aliasEntries = name => {
    const body = router.split(`val ${name}:`)[1].split(/^\s*\)/m)[0];
    return [...body.matchAll(/^\s*"([^"]+)"\s+to\s+"([^"]+)"/gm)].map(m => [m[1], m[2]]);
  };
  const aliases = Object.fromEntries([...aliasEntries('DEMO_ID_ALIASES'), ...aliasEntries('MATERIALS_REDIRECTS')]);
  const titles = Object.fromEntries([...read('website-static/open/index.html').split('const DEMO_TITLES = {')[1].split('};')[0].matchAll(/'([^']+)':\s*'([^']*)'/g)].map(m => [m[1], m[2]]));
  assert.ok(Object.keys(live).length > 20 && Object.keys(titles).length > 20);
  assert.equal(titles.materials, 'Model Viewer', 'keep the legacy ?demo=materials link');
  for (const [id, title] of Object.entries(titles)) assert.equal(title, live[aliases[id] || id], id);
});


test('documentation buttons toggle the Material drawer and focus search', () => {
  let click, focused = false;
  const toggles = {__drawer:{id:"__drawer",checked:false,dispatchEvent(){}},__search:{id:"__search",checked:false,dispatchEvent(){}}};
  vm.runInNewContext(read('website-static/assets/site-data.js'), {
    Event: function(type) { this.type = type; },
    document:{addEventListener:(event,fn)=>{if (event === 'click') click=fn;},getElementById:id=>toggles[id],querySelector:selector=>selector.includes('search-query') ? {focus:()=>{focused=true;}} : null,querySelectorAll:()=>[]}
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

test('copyable code on the site and in the docs only uses APIs and commands that exist', () => {
  const decode = text => text.replace(/<[^>]*>/g, '').replaceAll('&quot;', '"').replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&amp;', '&');
  // The Kotlin of these pages is compiled as it is pasted: tools/extract-doc-snippets.js, run by .github/checks/snippets.sh.
  // sceneview-web exposes dispose() on the viewer (destroy() belongs to NodeHandle); copyable paths are complete.
  const pages = fs.readdirSync('website-static', {recursive: true}).filter(file => /\.(?:html|js)$/.test(file) && !/^(?:api|docs|js)\//.test(file));
  for (const file of pages) {
    const source = read(`website-static/${file}`);
    assert.doesNotMatch(source, /viewer\.destroy\(/, file);
    for (const [, html] of source.matchAll(/<code\b[^>]*>([\s\S]*?)<\/code>/g)) assert.doesNotMatch(decode(html), /src="…/, file);
  }
  // The browser bundle needs the Filament.js global: every script tag loads it first.
  const docs = ['quickstart-web.md', '3d-ar-library.md'].map(file => read(`docs/docs/${file}`));
  for (const source of [...docs, read('website-static/web.html'), read('website-static/index.html')]) {
    for (const [line] of source.matchAll(/^.*sceneview-web@.*$/gm)) {
      const before = source.slice(0, source.indexOf(line));
      assert.match(before.split('\n').slice(-2).join('\n') + line.slice(0, line.indexOf('sceneview-web@')), /filament@(?:\{\{ filament_web_version \}\}|\{\{FILAMENT_WEB_VERSION\}\}|\d+\.\d+\.\d+)\/filament\.js/, line);
    }
  }
  assert.match(read('docs/hooks/markdown_pages.py'), /\{\{ filament_web_version \}\}/);
  // Up to 4.79.0 the npm entry is the UMD bundle, which requires an npm module named "Filament": bundlers cannot import it.
  const [major, minor] = read('gradle.properties').match(/^VERSION_NAME=(\d+)\.(\d+)/m).slice(1).map(Number);
  if (major === 4 && minor <= 79) for (const source of [read('website-static/web.html'), ...docs]) assert.doesNotMatch(source, /from (?:"|&quot;)sceneview-web/);
  // An MCP command alone connects nothing: the interstitials show the client command.
  assert.match(read('website-static/go/codex/index.html'), /codex mcp add sceneview -- npx -y sceneview-mcp/);
  assert.match(read('website-static/go/claude/index.html'), /claude mcp add (?:--transport stdio )?sceneview -- npx -y sceneview-mcp/);
  assert.doesNotMatch(read('website-static/go/chatgpt/index.html'), /<code>npx/);
  assert.doesNotMatch(read('website-static/go/mcp/index.html'), /npx<\/span> <span class="str">sceneview-mcp/);
  // Documentation: public types, valid parameters and working commands.
  assert.doesNotMatch(read('docs/docs/nodes.md'), /\w+NodeImpl\.\(\)|Direct access to \w+Impl/);
  const integrations = read('docs/docs/integrations.md');
  assert.doesNotMatch(integrations, /modelInstance = model!!/);
  if (integrations.includes('getProduct(productId)')) assert.match(integrations, /val productId: String = checkNotNull\(savedStateHandle\["productId"\]\)/);
  assert.doesNotMatch(read('docs/docs/sceneform-replacement.md') + read('docs/docs/showcase.md'), /plus `isPositionEditable = true`|when `isPositionEditable = true`/);
  assert.doesNotMatch(read('docs/docs/troubleshooting.md'), /--texture-compress png/);
  assert.doesNotMatch(read('docs/docs/performance.md'), /Enable \*\*Draco|Draco compressed,/);
  assert.doesNotMatch(read('website-static/embed/README.md'), /^\| `(?:ar|poster)`|ar=true|1a1a2e/m);
  const docPages = fs.readdirSync('docs/docs', {recursive: true}).filter(file => file.endsWith('.md') && !['changelog.md', 'contributing.md'].includes(file));
  for (const file of docPages) {
    const source = read(`docs/docs/${file}`);
    // 4.x SceneView / ARSceneView have no childNodes parameter: 2.x "Before" code calls Scene / ARScene.
    // The call may be indented (inside a function): its arguments end at the ")" aligned with it.
    for (const [, , args] of source.matchAll(/^([ \t]*)(?:AR)?SceneView\(\n((?:\1[ \t]+.*\n|\n)*?)\1\)/gm)) assert.doesNotMatch(args, /^[ \t]+childNodes\s*=/m, file);
    // DynamicSkyNode adds its own sun: the default main and fill lights would keep the scene lit at night.
    for (const [block] of source.matchAll(/^```[^\n]*\n[\s\S]*?^```/gm)) {
      if (/DynamicSkyNode\(/.test(block) && /SceneView\(/.test(block)) assert.match(block, /mainLightNode = null[\s\S]*fillLightNode = null/, file);
    }
    // onFrame observes presented frames; motion goes to onAnimationFrame, not onFrame + Continuous().
    assert.doesNotMatch(source, /Continuous\(\),\s*\n\s*onFrame =|`onFrame` → `FrameRatePolicy\.Continuous\(\)`/, file);
  }
  const recipes = read('docs/docs/recipes.md');
  const scrollable = recipes.slice(recipes.indexOf('### 3D viewer in a scrollable list'), recipes.indexOf('### Split screen'));
  assert.match(scrollable, /^\s+surfaceType = SurfaceType\.TextureSurface,$/m);
  // scaleToUnits is the size of the fitting cube in meters, not a scale factor: the model switcher's 0.012f made a
  // 1.2 cm model. Small sizes stay valid elsewhere (a 5 cm AR object), so the guard covers this recipe only.
  const switcherStart = recipes.indexOf('### Switch between models dynamically');
  assert.notEqual(switcherStart, -1);
  assert.doesNotMatch(recipes.slice(switcherStart, recipes.indexOf('\n## ', switcherStart)), /\.glb" to 0\.0\d|scaleToUnits\s*=\s*0\.0\d/);
});

test('documentation claims match their evidence', () => {
  const {join} = require('node:path');
  const files = [];
  const walk = (dir) => fs.readdirSync(dir, {withFileTypes: true}).forEach((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) { if (entry.name !== 'internal') walk(path); }
    else if (/\.(md|txt|json)$/.test(entry.name) && entry.name !== 'changelog.md') files.push(path);
  });
  walk('docs/docs');
  const unproven = [
    /archived (?:it )?(?:in )?2021|deprecated in 2021/i,        // Google's Sceneform README says "Archived" since May 2020
    /APK size impact|APK footprint|~5\s?MB footprint|adds (?:only )?~5\s?MB|Approximately \*\*5 MB|40–350 MB/i, // no published APK measurement
    /99%\+ of active devices|60fps on mid-range|60fps mobile/i,
    /Google Search and Google Play/i,
    /no hallucinated methods/i,
    /community fork has unresolved/i,                            // Sceneform Maintained 1.24.0 ships 16 KB support
    /pre-v3\.6 name/,                                            // the Scene → SceneView rename is v4.0.0
    /FaceID/,
    /Apple Quickstart|retained Apple API cheatsheet|retained \[Apple API Cheatsheet\]/i,
    /Jetpack XR itself is not stable yet|Project Moohan|SpatialPanel \(recommended\)/,
    /\/assets\/demos\/geometry\.webp/,                           // a Blender render, not a SceneView capture
    // Google's ARCore guide: playback "may produce different results", even between replays.
    /replay it deterministically|re-runs deterministically|deterministic replay (?:from|through)|for deterministic (?:emulator|\*\*replay)|looks identical to live|replay it 1:1/i, // not "No deterministic replay." (ARKit)
    /androidx\.xr\.(?:scenecore:scenecore|runtime:runtime|compose:compose):1\.0\.0-beta/, // 1.0.0 stable, Compose for XR 1.0.0-rc02
    /allocate\s+large bounding volumes/,                         // scaleToUnits only sets the node scale
    /FAST: read a cached value/,                                 // getUpdatedPlanes() queries ARCore on every call
    /30[–-]60 times per second|thousands of garbage objects per second/, // the frame loop runs at the display rate
    /For overdraw, use \*\*Developer options > Debug GPU overdraw|Quick debug overlay/, // HWUI tools do not see the Filament surface
    /billing event|measurable cost on cancel/i,                  // Google's Cloud Anchors guide lists request quotas, not a per-request charge
  ];
  const hits = [];
  for (const file of files) {
    const source = read(file);
    for (const pattern of unproven) if (pattern.test(source)) hits.push(`${file}: ${pattern}`);
  }
  assert.deepEqual(hits, []);
  // The root llms.txt (served as /llms-full.txt): no promise without a date, no unmeasured figure, no Apple pitch after end of life.
  assert.doesNotMatch(read('llms.txt'), /coming soon|Cold start\*\*: ~|\+3\.2MB|~25MB empty|Bloom ~1ms|adds ~0\.5ms|iOS via SwiftUI|archived Sceneform in 2021|Platform matrix: \*\*iOS\*\* —/i);
  assert.doesNotMatch(read('docs/docs/llms-full.txt'), /\*\*45 demos\*\*|six catalogue sections/);
  // nodes.md covers the most-used composables, not all of them: its title and intro must say so.
  assert.doesNotMatch(read('docs/docs/nodes.md').split('\n').slice(0, 10).join('\n'), /complete reference|every node (?:composable|type)/i);
  assert.doesNotMatch(read('docs/docs/cheatsheet.md'), /Complete API reference/);
  // The orphan web manifest and JSON-LD file (no page linked them; JSON-LD comes from docs/overrides/main.html) stay deleted.
  for (const file of ['docs/docs/manifest.json', 'docs/docs/structured-data.json', 'docs/docs/assets/javascripts/structured-data-loader.js']) assert.ok(!fs.existsSync(file), file);
  assert.doesNotMatch(read('website-static/showcase.html'), /space probe/);
  for (const file of ['docs/docs/privacy.md', 'docs/docs/ai-agents.md']) assert.match(read(file), /SCENEVIEW_TELEMETRY=0/, file);
});

test('sponsors.json lists only real Gold and Silver sponsors, read by the docs and the demo app', () => {
  // Served at https://sceneview.dev/assets/data/sponsors.json. The Android demo's Sponsors screen
  // and the docs sidebar read it at runtime; an empty list shows "Become a sponsor".
  const data = JSON.parse(read('website-static/assets/data/sponsors.json'));
  assert.equal(data.version, 1);
  assert.match(data.updated, /^\d{4}-\d{2}-\d{2}$/);
  assert.equal(data.source, 'https://opencollective.com/sceneview');
  assert.match(data.becomeSponsorUrl, /^https:\/\/opencollective\.com\/sceneview(\/|$)/);
  assert.ok(Array.isArray(data.sponsors));
  for (const sponsor of data.sponsors) {
    assert.equal(typeof sponsor.name, 'string');
    assert.ok(sponsor.name.trim().length > 0);
    assert.ok(['gold', 'silver'].includes(sponsor.tier), `${sponsor.name}: tier must be gold or silver`);
    assert.match(sponsor.url, /^https:\/\//, `${sponsor.name}: url must be https`);
    if (sponsor.logo !== undefined) assert.match(sponsor.logo, /^https:\/\//, `${sponsor.name}: logo must be https`);
  }
});

test('docs pages carry no maintainer notes, stray punctuation or redirect stubs in the sitemap', () => {
  const pages = fs.readdirSync('docs/docs', {recursive: true}).filter(file => file.endsWith('.md') && !['changelog.md', 'contributing.md'].includes(file));
  for (const file of pages) {
    const source = read(`docs/docs/${file}`);
    // Notes about moved guides, regression warnings, test files, audit dates and internal planning stay in the repository.
    assert.doesNotMatch(source, /The former [\w ]+ guide|This replaces the|there is no separate|Reverting this|Tested in `|\(checked \d{4}-\d{2}-\d{2}|blob\/main\/DESIGN\.md|Filament's built-in frame statistics|investor pitch|billion-dollar/i, file);
    // A period or semicolon left behind by a removed reference: "the switch ." or a line that starts with ".".
    assert.doesNotMatch(source, /[A-Za-z`)] [.;](?: |$)|^\s*\.(?: [A-Z]|$)/m, file);
    // A line that starts with ": " is a definition list for MkDocs (def_list): the paragraph renders as <dt>/<dd>.
    assert.doesNotMatch(source, /^ {0,3}: /m, file);
  }
  // "The retained Apple API cheatsheet" is the frozen copy at the last Apple release, linked from End of life.
  const frozen = 'https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md';
  if (read('docs/docs/cheatsheet.md').includes('[Apple API Cheatsheet](')) assert.ok(read('docs/docs/cheatsheet.md').includes(`[Apple API Cheatsheet](${frozen})`));
  assert.ok(read('docs/docs/end-of-life.md').includes(`](${frozen})`));
  // A redirect stub is noindex: it stays out of the sitemap and the search index, and its canonical has no fragment.
  assert.match(read('docs/overrides/sitemap.xml'), /not \(file\.page\.meta and file\.page\.meta\.redirect\)/);
  assert.match(read('docs/hooks/markdown_pages.py'), /if page\.meta\.get\("redirect"\):\s+page\.meta\["search"\] = \{"exclude": True\}/);
  assert.match(read('docs/overrides/main.html'), /rel="canonical" href="https:\/\/sceneview\.dev\{\{ page\.meta\.redirect\.split\('#'\)\[0\] \}\}"/);
});

test('public prose is written in American English', () => {
  // sceneview.dev and the docs read in US English. Only what a reader sees is
  // checked: code (<code>, <pre>, fenced blocks, `spans`), scripts, comments and URLs keep their identifiers
  // (depthMetersAt, two-colour-cube.3mf), and the generated model credits keep their authors' titles.
  const british = new RegExp('\\b(?:' + [
    'colour(?:s|ed|ing|ful|less)?', 'behaviour(?:s|al)?', 'favour(?:s|ed|ite|ites|able)?', 'honour(?:s|ed|ing)?',
    'neighbour(?:s|ing|hood)?', '(?:centi|milli|micro|kilo)?metres?', 'centre[sd]?', 'litres?', 'theatres?', 'grey',
    'catalogues?', 'licences?', 'travell(?:ed|ing|er)', 'cancell(?:ed|ing)', 'modell(?:ed|ing)', 'labell(?:ed|ing)',
    'levell(?:ed|ing)', 'marshall(?:ed|ing)', 'judgement', 'analogue', 'maths',
    '(?:organ|optim|normal|visual|recogn|custom|initial|serial|synchron|neutral|real|final|standard|minim|maxim|priorit|summar|util|local|memo|raster)is(?:e|es|ed|ing|ations?)',
    'analys(?:e|ed|ing)', '(?<!real[\\s-]+)estate agents?', 'car boots?', 'fortnights?',
  ].join('|') + ')\\b', 'gi');
  const html = source => {
    const shown = [];
    for (const [tag] of source.matchAll(/<meta\b[^>]*>/gi)) {
      if (/(?:name|property)="(?:description|(?:og|twitter):(?:title|description|image:alt))"/.test(tag)) shown.push(tag.match(/content="([^"]*)"/)?.[1] || '');
    }
    const body = source.replace(/<!--[\s\S]*?-->/g, ' ').replace(/<(script|style|code|pre)\b[\s\S]*?<\/\1>/gi, ' ');
    for (const [, text] of body.matchAll(/\s(?:alt|title|aria-label|placeholder)="([^"]*)"/g)) shown.push(text);
    return [body.replace(/<[^>]*>/g, ' '), ...shown].join('\n');
  };
  const markdown = source => {
    let fence = null;
    return source.split('\n').filter(line => {
      const open = line.match(/^\s*(`{3,}|~{3,})/);
      if (fence) { if (open && open[1][0] === fence[0] && open[1].length >= fence.length) fence = null; return false; }
      if (open) { fence = open[1]; return false; }
      return true;
    }).join('\n').replace(/<!--[\s\S]*?-->/g, ' ').replace(/<(code|pre)\b[\s\S]*?<\/\1>/gi, ' ')
      // Code spans pair across line breaks; link targets, reference definitions and raw HTML tags are not prose.
      .replace(/``[^`]+``|`[^`]*`/g, ' ').replace(/\]\([^)]*\)/g, ']').replace(/^ {0,3}\[[^\]]+\]:\s*\S+.*$/gm, ' ')
      .replace(/<[^>]*>/g, tag => ' ' + [...tag.matchAll(/\s(?:alt|title)="([^"]*)"/g)].map(m => m[1]).join(' ') + ' ');
  };
  const words = text => [...text.replace(/https?:\/\/\S+/g, ' ').matchAll(british)].map(m => m[0]);
  assert.deepEqual(words(html('<p title="Its colour">Its behaviour</p><code>centreOrigin</code><a href="/a/catalogue/">x</a>')), ['behaviour', 'colour']);
  assert.deepEqual(words(markdown('A `pixelsPerMetre` grey\n```kotlin\nval colour = 1\n```\n[metre](https://e.org/metre)')), ['grey', 'metre']);
  assert.deepEqual(words(markdown('A real-estate agent, a real\nestate agent, an estate agent. `a\ncentre` <img src="/web-catalogue.webp" alt="A grey sofa">\n[x]: https://e.org/catalogue')), ['estate agent', 'grey']);
  const {join} = require('node:path');
  const hits = [];
  const walk = (dir, ext, fn) => fs.readdirSync(dir, {withFileTypes: true}).forEach(entry => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) walk(path, ext, fn);
    else if (entry.name.endsWith(ext)) fn(path);
  });
  walk('website-static', '.html', file => {
    // credits.html: the hand-written part only; the generated list repeats each model's own title.
    const source = file.endsWith('credits.html') ? read(file).split('BEGIN GENERATED CREDITS')[0] : read(file);
    for (const word of words(html(source))) hits.push(`${file}: ${word}`);
  });
  walk('docs/docs', '.md', file => {
    if (['changelog.md', 'contributing.md'].includes(file.split('/').pop()) || /credits/i.test(file)) return;
    for (const word of words(markdown(read(file)))) hits.push(`${file}: ${word}`);
  });
  // Published as /docs/contributing/ and /llms.txt; ci.yml's website-coherence filter lists both,
  // so a pull request that changes them is checked before docs.yml runs this test at deploy.
  for (const file of ['CONTRIBUTING.md', 'llms.txt']) {
    for (const word of words(markdown(read(file)))) hits.push(`${file}: ${word}`);
  }
  assert.deepEqual(hits, [], 'US spelling: color, behavior, center, meter, gray, catalog, license (noun), canceled, -ize, apartment, elevator, car trunk');
});

// Older API reference versions: the 404 page sends their links to the current reference.
require('./test-api-archive.cjs');

test('docs search mounts: a [for=__search] label inside <header>, and its open state styled under .docs-tools', () => {
  // Material's bundle looks up "header [for=__search]" when it mounts search; without one it
  // sets .md-search hidden, and the Search buttons open nothing.
  const header = read('docs/overrides/partials/header.html');
  assert.match(header.slice(header.indexOf('<header'), header.indexOf('</header>')), /<label for="__search"/);
  const css = read('docs/docs/stylesheets/extra.css');
  assert.match(css, /\[data-md-toggle=search\]:checked ~ \.docs-tools \.md-search__output/);
  assert.match(css, /\[data-md-toggle=search\]:checked ~ \.docs-tools \.md-search__scrollwrap \{ max-height:75vh; \}/);
  assert.match(css, /\[data-md-toggle=search\]:checked ~ \.docs-tools \{ z-index:33;/);
  // The / and s shortcuts focus the field first: it must stay focusable (no visibility:hidden).
  assert.doesNotMatch(css, /\.docs-tools \.md-search:not\(:focus-within\) \{[^}]*visibility:hidden/);
});

// Pixel size of a WebP file (lossy, lossless or extended), or null for other formats.
function webpSize(buf) {
  if (buf.toString('ascii', 0, 4) !== 'RIFF' || buf.toString('ascii', 8, 12) !== 'WEBP') return null;
  const chunk = buf.toString('ascii', 12, 16);
  if (chunk === 'VP8X') return [1 + buf.readUIntLE(24, 3), 1 + buf.readUIntLE(27, 3)];
  if (chunk === 'VP8 ') return [buf.readUInt16LE(26) & 0x3fff, buf.readUInt16LE(28) & 0x3fff];
  if (chunk === 'VP8L') { const b = buf.readUInt32LE(21); return [1 + (b & 0x3fff), 1 + ((b >> 14) & 0x3fff)]; }
  return null;
}

test('demo cards show captures of what they open, and generated illustrations only as illustrations', () => {
  const pages = ['index.html', 'demos/index.html', 'showcase.html', 'geometry-demo.html'];
  // Generated stills that posed as renders (sphere and prism, wireframe chair, jewel, phone
  // projecting a prism, wireframe room, space probe); none of them may come back.
  const generated = /thumb-(?:playground|open-model|geometry|showcase|scene-lab|ar-viewer)\.webp|demos\/geometry\.webp|web-catalogue(?:-dark)?\.webp/;
  for (const page of pages) {
    const html = read(`website-static/${page}`);
    assert.doesNotMatch(html, generated, page);
    assert.doesNotMatch(html, /alt="Illustration of/, page);
    // Since 2026-12-13 the generated pictures of the Android demo app may show on the site, from
    // /assets/demos/app/ only, and never described as a capture or as rendered by SceneView.
    for (const [tag] of html.matchAll(/<img\b[^>]*\bsrc="\/assets\/demos\/app\/[^"]+"[^>]*>/g)) {
      assert.doesNotMatch(tag, /alt="[^"]*(?:captured|screenshot|rendered by SceneView)/i, `${page}: ${tag}`);
    }
    for (const [tag, src] of html.matchAll(/<img\b[^>]*\bsrc="(\/assets\/demos\/[^"]+)"[^>]*>/g)) {
      assert.ok(fs.existsSync(`website-static${src}`), `${page}: ${src}`);
      const size = webpSize(fs.readFileSync(`website-static${src}`));
      const attrs = [+(tag.match(/\bwidth="(\d+)"/) || [])[1], +(tag.match(/\bheight="(\d+)"/) || [])[1]];
      if (size) assert.deepEqual(attrs, size, `${page}: ${src} width/height match the file`);
    }
  }
  const demos = read('website-static/demos/index.html');
  const thumb = href => (demos.match(new RegExp(`<a href="${href}"><img[^>]*src="([^"]+)"`)) || [])[1];
  assert.equal(thumb('/web-demo/'), '/assets/demos/capture-web-demo.webp');
  assert.equal(thumb('/view.html'), '/assets/demos/capture-open-model.webp');
  assert.equal(thumb('/showcase.html'), '/assets/demos/capture-showcase.webp');
  // The Android demo app section: one generated illustration per card, each opening its demo,
  // and the page says they are illustrations, not screenshots.
  const titles = Object.fromEntries([...read('website-static/open/index.html').split('const DEMO_TITLES = {')[1].split('};')[0].matchAll(/'([^']+)':\s*'([^']*)'/g)].map(m => [m[1], m[2]]));
  const appCards = [...demos.matchAll(/<a class="bento-card__link" href="\/open\/\?demo=([\w-]+)"><img[^>]*src="\/assets\/demos\/app\/([\w-]+)\.webp"[\s\S]*?<h3>([^<]+)<\/h3>/g)];
  assert.ok(appCards.length >= 19, 'the Android demo app section lists its demos');
  // Object labels is Point & Ask's fallback, not a card in the app (ListedDemos.kt): no card here either.
  assert.ok(!appCards.some(([, id]) => id === 'ar-ml-object-label'), 'no card for a fallback-only demo');
  // The section opens the page, and its cards carry no pill: the group titles already say AR or 3D.
  const androidSection = demos.split('id="android-app"')[1].split('</section>')[0];
  assert.ok(demos.indexOf('id="android-app"') < demos.indexOf('id="browser-tools"'), 'the Android demos come first');
  assert.doesNotMatch(androidSection, /bento-tag/);
  for (const [, id, file, h3] of appCards) {
    assert.equal(file, id);
    // The site writes US English; the app titles one card in British spelling (Recognise).
    assert.equal(h3.replace(/&amp;/g, '&'), titles[id].replace(/\bRecognise\b/, 'Recognize'), id);
  }
  assert.match(demos, /illustrations of what each demo does, not screenshots/);
  for (const excluded of ['cosmos', 'contact-shadow-preview', 'animation', 'model-viewer']) {
    assert.ok(!fs.existsSync(`website-static/assets/demos/app/${excluded}.webp`), excluded);
  }
  assert.doesNotMatch(demos, /href="\/(?:playground|geometry-demo|scene-lab)\.html"/);
  // The AR session viewer's sample recording has no honest still yet: text only.
  assert.match(demos, /<a href="\/rerun\/"><h3>AR session viewer<\/h3><\/a>/);
  const showcase = read('website-static/showcase.html');
  assert.match(showcase, /src="\/assets\/demos\/web-demo-open-light\.webp"[^>]*alt="The SceneView web demo as it opens/);
  assert.match(showcase, /src="\/assets\/demos\/web-demo-open-dark\.webp"/);
  assert.doesNotMatch(showcase, /href="\/geometry-demo\.html"/);
  assert.match(read('website-static/geometry-demo.html'), /class="geometry-poster" src="\/assets\/demos\/geometry-demo-poster\.webp"/);
  // The live canvas is transparent on the stage colour; a transparent poster matches it in both themes.
  const poster = fs.readFileSync('website-static/assets/demos/geometry-demo-poster.webp');
  assert.equal(poster.toString('ascii', 12, 16), 'VP8X');
  assert.ok(poster[20] & 0x10, 'geometry poster has an alpha channel');
  assert.doesNotMatch(read('website-static/assets/v2.css'), /\.geometry-poster\{[^}]*transform:scale/);
});

test('home cards that open an Android demo name it and say where it opens', () => {
  const home = read('website-static/index.html');
  const titles = Object.fromEntries([...read('website-static/open/index.html').split('const DEMO_TITLES = {')[1].split('};')[0].matchAll(/'([^']+)':\s*'([^']*)'/g)].map(m => [m[1], m[2]]));
  const build = home.split('id="build-title"')[1].split('</section>')[0];
  const cards = [...build.matchAll(/<a class="bento-card__link" href="\/open\/\?demo=([\w-]+)">([\s\S]*?)<\/a>/g)];
  // Every card whose picture comes from the Android demo app opens that demo, not a docs page.
  assert.deepEqual(cards.map(m => m[1]), ['ar-image', 'ar-placement', 'geometry', 'two-d-in-three-d']);
  assert.doesNotMatch(build, /href="\/docs\/[^"]*">\s*<img[^>]*android-/);
  for (const [, id, card] of cards) {
    const h3 = card.match(/<h3>([\s\S]*?)<\/h3>/)[1].replace(/&amp;/g, '&');
    assert.ok(titles[id] && h3.startsWith(titles[id]), `${id}: "${h3}" vs "${titles[id]}"`);
    assert.match(card, /opens in the SceneView demo app on an Android phone/, id);
    assert.match(card, /src="\/assets\/demos\/(?:android-[\w-]+|app\/[\w-]+)\.webp"[^>]*alt="[^"]*on Android"/, id);
    if (card.includes('/assets/demos/app/')) assert.match(card, /alt="[^"]*an illustration of the [^"]+ demo/, id);
  }
  assert.match(home, /href="\/open\/\?demo=ar-rerun">Open 3D Scan on Android</);
  // Six demo tiles beside "Try 3D and AR on Android", none repeating a card of the build section.
  const androidDemo = home.split('id="android-demo"')[1].split('</section>')[0];
  const tiles = [...androidDemo.matchAll(/<a href="\/open\/\?demo=([\w-]+)"><img src="\/assets\/demos\/app\/([\w-]+)\.webp"[^>]*alt="[^"]*: an illustration of the [^"]+ demo"><span>([^<]+)<\/span>/g)];
  assert.equal(tiles.length, 6);
  for (const [, id, file, label] of tiles) {
    assert.equal(file, id);
    assert.ok(!cards.some(m => m[1] === id), `${id} is already in the build section`);
    assert.equal(label, titles[id].replace(/\bRecognise\b/, 'Recognize'), id);
  }
  assert.match(androidDemo, /Illustrations of demos in the Android app · <a href="\/demos\/#android-app">/);
  assert.doesNotMatch(home, /60,000-star Cosmos|Contact Shadows/);
  // On /open/?demo=<id> the illustration says what it is, and the desktop panel points to every demo.
  const open = read('website-static/open/index.html');
  assert.match(open, /<figcaption>Illustration of what this demo does in the Android app\.<\/figcaption>/);
  assert.match(open.split('id="content-desktop"')[1].split('id="content-viewer"')[0], /href="\/demos\/#android-app">All Android demos</);
  // Every image in the section is a capture of its destination, or a generated illustration of
  // the Android demo it opens that says so (2026-12-13); never an old generated still.
  assert.doesNotMatch(build, /demos-v4\/thumb-|Illustration of|cosmos-galaxy/);
  assert.ok(!fs.existsSync('website-static/assets/home/cosmos-galaxy.webp'), 'the generated galaxy still is gone');
  const desktop = read('website-static/open/index.html').match(/<div id="content-desktop"[\s\S]*?<\/div>/)[0];
  assert.doesNotMatch(desktop, /retired|Apple/);
  assert.match(desktop, /SceneView demo app on Android/);
});

test('on a phone the open docs drawer sits above the site header, so its back arrows can be reached', () => {
  const css = read('docs/docs/stylesheets/extra.css');
  const rule = css.match(/@media \(max-width:76\.234375em\) \{ \.md-sidebar--primary \{ z-index:(\d+); \} \.md-overlay \{ z-index:(\d+); \} \}/);
  assert.ok(rule, 'drawer and overlay z-index rule');
  const header = Number(read('website-static/assets/chrome.css').match(/\.masthead\{[^}]*z-index:(\d+)/)?.[1] ?? 30);
  assert.ok(Number(rule[2]) > header && Number(rule[1]) > Number(rule[2]), `drawer ${rule[1]} > overlay ${rule[2]} > header ${header}`);
  // The open search (opened with "/" while the drawer is open) and the share toast stay above the drawer.
  const search = Number(css.match(/\[data-md-toggle=search\]:checked ~ \.docs-tools \{ z-index:(\d+);/)[1]);
  const dialog = Number(css.match(/\.md-dialog \{ z-index:(\d+); \}/)[1]);
  assert.ok(dialog > search && search > Number(rule[1]), `toast ${dialog} > search ${search} > drawer ${rule[1]}`);
});

test('docs images that show a light capture have their dark twin', () => {
  const md = read('docs/docs/use-cases.md');
  for (const image of md.matchAll(/\]\(\/assets\/demos\/([\w-]+)-light\.jpg#only-light\)/g)) {
    assert.ok(md.includes(`/assets/demos/${image[1]}-dark.jpg#only-dark)`), image[1]);
    assert.ok(fs.existsSync(`website-static/assets/demos/${image[1]}-dark.jpg`), image[1]);
  }
  assert.doesNotMatch(md, /-light\.jpg\)/);
});

test('answer pages and shared comparison tables stay aligned and truthful', () => {
  const css = read('website-static/assets/v2.css');
  assert.match(
    css,
    /body:not\(\.sdk-home\)\s+\.sv-compare-wrap\s+\.comparison-table\s+:is\(th,td\)\{[^}]*text-align:left/,
    'non-home comparison tables must left-align headers above cell text on desktop'
  );

  const mkdocs = read('docs/mkdocs.yml');
  for (const page of [
    {
      html: 'website-static/android-stl-3mf-viewer.html',
      doc: 'docs/docs/stl-3mf-viewer.md',
      nav: 'stl-3mf-viewer.md',
      h1: /<h1>How do I preview STL and 3MF files in an Android app\?<\/h1>|id="answer-title">How do I preview STL and 3MF files in an Android app\?</,
      img: '/assets/demos/icosahedron-3mf-dark.webp',
    },
    {
      html: 'website-static/product-configurator.html',
      doc: 'docs/docs/product-configurator.md',
      nav: 'product-configurator.md',
      h1: /id="answer-title">How do I build a 3D product configurator on Android\?</,
      img: '/assets/demos/configurator-after-dark.webp',
      call: 'onPartTap = { hit ->',
    },
  ]) {
    const html = read(page.html);
    assert.match(html, page.h1, `${page.html} question heading`);
    assert.ok(html.includes(page.img), `${page.html} studio render ${page.img}`);
    const doc = read(page.doc);
    if (page.call) {
      const first = [html.match(/<pre[^>]*><code>([\s\S]*?)<\/code>/)[1], doc.match(/```kotlin\n([\s\S]*?)```/)[1]];
      for (const code of first) {
        assert.ok(code.replaceAll('&gt;', '>').includes(page.call), `${page.html}: the first example answers the question`);
      }
    }
    // `key(url)` around a scene builds the whole surface again at each product.
    for (const text of [html, doc]) assert.doesNotMatch(text, /^\s*key\((?:modelUrl|url)\) \{/m, page.html);
    assert.ok(mkdocs.includes(page.nav), `docs/mkdocs.yml must list ${page.nav}`);
  }
});
