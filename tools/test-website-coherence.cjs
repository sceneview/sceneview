// Exercise CI diagnostics against isolated, disposable public-page fixtures.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {mkdtempSync, mkdirSync, writeFileSync, copyFileSync, rmSync} = require('node:fs');
const {tmpdir} = require('node:os');
const {join, resolve} = require('node:path');
const {spawnSync} = require('node:child_process');
const nav = ['/', '/demos/', '/docs/', '/production.html', '/teams.html'].map(href => `<a href="${href}">Link</a>`).join('');
function check({css = '', pageCss = '', tokens = '', copy = '', head = '', body = '', transform = html => html} = {}) {
  const dir = mkdtempSync(join(tmpdir(), 'sceneview-coherence-'));
  const site = join(dir, 'website-static');
  mkdirSync(site);
  try {
    writeFileSync(join(dir, 'llms.txt'), 'https://sceneview.dev/');
    writeFileSync(join(site, 'sitemap.xml'), '<urlset/>');
    writeFileSync(join(site, 'robots.txt'), 'Sitemap: https://sceneview.dev/sitemap.xml');
    mkdirSync(join(site, 'tools')); mkdirSync(join(site, 'assets'));
    copyFileSync(resolve('website-static/tools/check-coherence.mjs'), join(site, 'tools/check-coherence.mjs'));
    writeFileSync(join(site, 'assets/v2.css'), css);
    if (pageCss) writeFileSync(join(site, 'assets/page.css'), pageCss);
    if (tokens) writeFileSync(join(site, 'assets/design-tokens.css'), tokens);
    writeFileSync(join(site, 'index.html'), transform(`<html><head><link rel="canonical" href="https://sceneview.dev/"><meta property="og:url" content="https://sceneview.dev/"><link rel="stylesheet" href="/assets/v2.css">${head}</head><body><header><nav aria-label="Main navigation">${nav}</nav></header><main>${copy}${body}</main><footer>SceneView</footer></body></html>`));
    const result = spawnSync(process.execPath, [join(site, 'tools/check-coherence.mjs')], {encoding:'utf8'});
    return {code:result.status, output:result.stdout + result.stderr};
  } finally { rmSync(dir, {recursive:true, force:true}); }
}
test('coherence accepts semantic colours, calculated CSS mixes and code copy', () => {
  assert.equal(check({css:'p{color:var(--text);background:color-mix(in srgb,var(--page) 90%,transparent)}',copy:'<code>ModelNode()</code>'}).code, 0);
});
for (const [label, fixture, diagnostic] of [
  ['old public domain', {copy:'<a href="https://sceneview.github.io/docs/">Docs</a>'}, 'public URLs must use sceneview.dev'],
  ['legacy import', {css:'@import url("/assets/tokens.css");'}, 'legacy tokens.css/styles.css'],
  ['legacy link', {head:'<link rel="stylesheet" href="styles.css">'}, 'legacy tokens.css/styles.css'],
  ['second stylesheet', {head:'<link rel="stylesheet" href="/assets/v2.css">'}, 'load only'],
  ['manual version', {copy:'<code>sceneview:4.62.0</code>'}, 'handwritten version'],
  ['version beside an app check', {copy:'<small class="app-check">Hue 6.5.0</small><p>Since 4.62.0</p>'}, 'handwritten version'],
  ['version in another small', {copy:'<small class="note">sceneview 4.62.0</small>'}, 'handwritten version'],
  ['material symbols', {body:'<span class="material-symbols-outlined">gavel</span>'}, 'icon-font classes'],
  ['material icons', {body:"<span class='small material-icons'>devices</span>"}, 'icon-font classes'],
  ['two canvases', {body:'<canvas></canvas><canvas></canvas>'}, 'more than one eager viewer'],
  ['two model viewers', {body:'<model-viewer></model-viewer><model-viewer></model-viewer>'}, 'more than one eager viewer'],
  ['inline CSS', {body:'<p style="color:var(--text)">Text</p>'}, 'inline CSS'],
  ['style block', {head:'<style>p{color:var(--text)}</style>'}, 'inline CSS'],
]) test(`coherence rejects ${label}`, () => {
  const result = check(fixture);
  assert.equal(result.code, 1, result.output);
  assert.ok(result.output.includes(diagnostic), result.output);
});
test('coherence rejects a design token nobody defines, unless it has a fallback', () => {
  const tokens = ':root{--space-16:16px}';
  const missing = check({tokens, css:'.card p{padding:var(--space-16) var(--space-20)}'});
  assert.equal(missing.code, 1, missing.output);
  assert.ok(missing.output.includes('--space-20 is not defined'), missing.output);
  assert.equal(check({tokens, css:'.card p{padding:var(--space-16)}'}).code, 0);
  assert.equal(check({tokens, css:'.card p{padding:var(--space-20, 20px)}'}).code, 0);
});
test('coherence accepts the app build checked on an adoption card, written from apps.json', () => {
  assert.equal(check({copy:'<small class="app-check">Philips Hue 6.5.0, checked on 17 Nov 2026</small>'}).code, 0);
});
test('coherence allows fixed external AGP/Sceneform thresholds while still rejecting SceneView versions', () => {
  assert.equal(check({copy:'<p>Use Sceneform 1.24.1 and AGP 8.5.1+ (or AGP 8.9.1 for arsceneview) for 1.15–1.17.1.</p>'}).code, 0);
  assert.equal(check({copy:'<p>Upgrade to SceneView 4.82.0</p>'}).code, 1);
});
test('coherence ignores scripts, metadata and HTML comments when checking visible copy', () => {
  assert.equal(check({head:'<meta name="description" content="stunning 1.2.3">',body:'<!-- stunning 1.2.3 --><script>const text="stunning 1.2.3";</script>'}).code, 0);
});

test('coherence allows uppercase with tracking at the limit and normal mixed-case labels', () => {
  assert.equal(check({css:'.label{text-transform:uppercase;letter-spacing:.02em} .caption{letter-spacing:.1em}'}).code, 0);
});

for (const [label, css, diagnostic] of [
  ['code ligatures', 'pre{font:var(--web-code)}', 'code typography requires'],
  ['code family ligatures', 'code{font-family:var(--font-code)}', 'code typography requires'],
  ['flattened code', 'pre{white-space:normal}', 'pre must preserve'],
  ['wrapped code', '.snippet pre{white-space:pre-wrap}', 'pre must preserve'],
]) test(`coherence rejects ${label}`, () => {
  const result = check({css});
  assert.equal(result.code, 1, result.output);
  assert.ok(result.output.includes(diagnostic), result.output);
});
test('coherence accepts flat or token-shadowed cards, floating shadows, edge-to-edge frames and explicit code typography', () => {
  const result = check({css:'/* Components — START. */ .card{box-shadow: none;border-radius:var(--radius-card)} .card--featured:hover{box-shadow:var(--shadow-card)} /* Components — END. */ .toast{box-shadow:0 4px var(--outline)} .scene-frame{width:100vw;border-radius:0} pre{font:var(--web-code);font-variant-ligatures:none;white-space:pre;overflow-x:auto}'});
  assert.equal(result.code, 0, result.output);
});

for (const name of ['card', 'product-card', 'button', 'page-button', 'btn', 'vp-btn', 'field', 'url-field', 'vp-input', 'theme-button', 'cta', 'scene-activate']) {
  test(`coherence rejects local component definition .${name}`, () => {
    for (const fixture of [{css:`.${name}{padding:var(--space-12)}`}, {pageCss:`@media(max-width:820px){.${name}:hover{width:100%}}`}]) {
      const result = check(fixture);
      assert.equal(result.code, 1, result.output);
      assert.match(result.output, /must be defined in the Components section/);
    }
  });
}
test('coherence allows component definitions only inside entry Components section', () => {
  assert.equal(check({css:'/* Components — START. */ @layer components {.card{padding:var(--space-24)} .btn{width:auto} .field{border-radius:var(--radius-full)}} /* Components — END. */'}).code, 0);
  assert.equal(check({pageCss:'/* Components — START. */ .card{width:100%} /* Components — END. */'}).code, 1);
});
test('coherence allows documented unique controls and component child typography', () => {
  assert.equal(check({pageCss:'.btn-icon{color:var(--text)} .file-input{opacity:0} .product-card h2{color:var(--text)} .product-card__title{margin:0}'}).code, 0);
});

test('coherence checks all subjects of functional selector lists', () => {
  assert.equal(check({pageCss:':is(.new-card, .content){padding:var(--space-12)}'}).code, 1);
  assert.equal(check({pageCss:'.content:has(.card){display:grid}'}).code, 0);
});

 test('v3 permits expressive colour, fonts, typography and lighting', () => {
  const result = check({css:'/* Components — START. */ .card{color:#abcdef;background:rgb(10,20,30);box-shadow:0 4px 12px #2563eb;border-radius:0} /* Components — END. */ h1{background-clip:text;font-family:Georgia;text-transform:uppercase;letter-spacing:.1em}', copy:'A stunning model'});
  assert.equal(result.code, 0, result.output);
 });
 test('decorative hero canvas does not count as an eager viewer', () => {
  assert.equal(check({body:'<canvas data-hero-canvas aria-hidden="true"></canvas><canvas></canvas>'}).code, 0);
  assert.equal(check({body:'<canvas data-hero-canvas></canvas><canvas></canvas><model-viewer></model-viewer>'}).code, 1);
  assert.equal(check({body:'<model-viewer data-hero-canvas></model-viewer><canvas></canvas>'}).code, 1);
 });

for (const [label, transform, diagnostic] of [
  ['missing canonical', html => html.replace(/<link rel="canonical"[^>]+>/, ''), 'requires canonical and og:url'],
  ['missing og:url', html => html.replace(/<meta property="og:url"[^>]+>/, ''), 'requires canonical and og:url'],
  ['missing theme script', html => html.replace('<header>', '<header class="masthead">'), 'shared header requires'],
  ['extra header', html => html.replace('<main>', '<header></header><main>'), 'require one header'],
  ['missing footer', html => html.replace(/<footer>.*?<\/footer>/, ''), 'require one footer'],
  ['incomplete navigation', html => html.replace('<a href="/demos/">Link</a>', ''), 'five shared links'],
]) test(`coherence retains technical guard: ${label}`, () => {
  const result = check({transform});
  assert.equal(result.code, 1, result.output);
  assert.ok(result.output.includes(diagnostic), result.output);
});
