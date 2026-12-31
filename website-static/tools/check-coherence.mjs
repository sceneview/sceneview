#!/usr/bin/env node
// Public HTML and every local stylesheet it loads, including recursive @imports.
// Short refresh redirects and generated docs/api trees are the only exclusions.
import {existsSync, readFileSync, readdirSync} from 'node:fs';
import {dirname, resolve, relative, sep} from 'node:path';
import {fileURLToPath} from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const errors = new Set();
const checkedCss = new Set();
function checkDomain(file, source) {
  for (const match of source.matchAll(/sceneview\.github\.io/gi))
    report(file, source, match.index, 'public URLs must use sceneview.dev');
}
let pages = 0;
function report(file, source, offset, message) {
  const line = source.slice(0, offset).split('\n').length;
  errors.add(`${relative(dirname(root), file).split(sep).join('/')}:${line}: ${message}`);
}
function blank(match) { return match.replace(/[^\n]/g, ' '); }
function attributes(tag) {
  return Object.fromEntries([...tag.matchAll(/([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/g)]
    .map(m => [m[1].toLowerCase(), m[2] ?? m[3] ?? m[4]]));
}
function localPath(url, from) {
  if (/^(?:[a-z][\w+.-]*:|\/\/|#)/i.test(url)) return null;
  const path = resolve(url.startsWith('/') ? root : dirname(from), `.${url.startsWith('/') ? url : '/' + url}`.split(/[?#]/)[0]);
  return path.startsWith(root + sep) ? path : null;
}
// Only these page-specific controls are exempt from the shared CTA contract.
const componentExceptions = new Map([
  ['file-input', 'Visually hidden file-upload trigger in Playground; never a text field.'],
  ['icon-btn', 'Icon-only control in the legacy scene toolbar; no text CTA equivalent.'],
  ['btn-icon', 'AR replay toolbar icon; distinct from labelled page actions.'],
  ['sc-badge', 'Official app-store artwork in the sample-app catalogue.'],
  ['sc-badge--browser', 'Browser-platform artwork in that same catalogue.'],
]);
function subjectCompound(selector) {
  selector = selector.replace(/:(?:not|has)\([^()]*\)/g, '');
  let depth = 0, start = 0;
  for (let i = 0; i < selector.length; i++) {
    if ('(['.includes(selector[i])) depth++;
    else if (')]'.includes(selector[i])) depth--;
    else if (!depth && /[\s>+~]/.test(selector[i])) start = i + 1;
  }
  return selector.slice(start);
}
function isComponentClass(name) {
  return ['scene-activate','platform','app-sdk','sc-testers','ai3d-step','ai3d-cta__terminal','tip','pkg','qr-section','controls','chapter-copy','plan','cta','quick-link','cta-mobile'].includes(name) || /(?:^|[-_])(?:card|btn|button|field|input)(?:--[\w-]+|-primary|-share)?$/.test(name) || ['card','btn','button','field'].includes(name);
}
function componentDefinitions(file, source) {
  const start = source.indexOf('/* Components — START.');
  const end = source.indexOf('/* Components — END.');
  const inEntry = file === resolve(root, 'assets/v2.css');
  const css = source.replace(/\/\*[\s\S]*?\*\//g, blank);
  for (const m of css.matchAll(/[^{}]+\{([^{}]*)\}/g)) {
    const selector = m[0].slice(0, m[0].indexOf('{'));
    if (inEntry && start >= 0 && end > start && m.index >= start && m.index < end) continue;
    // Only the subject compound defines a component; .card h2 styles content.
    for (const part of selector.split(/,(?![^()]*\))/)) {
      const subject = subjectCompound(part.trim());
      for (const c of subject.matchAll(/\.([\w-]+)/g)) {
        if (isComponentClass(c[1]) && !componentExceptions.has(c[1]))
          report(file, source, m.index, `component .${c[1]} must be defined in the Components section of v2.css`);
      }
    }
  }
}
function cssRules(file, source, css = source) {
  componentDefinitions(file, css);
  css = css.replace(/\/\*[\s\S]*?\*\//g, blank);
  if (file === resolve(root, 'assets/design-tokens.css')) return;
  for (const m of css.matchAll(/[^{}]+\{([^{}]*)\}/g)) {
    const selector = m[0].slice(0, m[0].indexOf('{')).trim();
    const declarations = m[1];
    if (/font(?:-family)?\s*:[^;{}]*var\(\s*--(?:web-code|font-code)\s*\)/i.test(declarations) && !/font-variant-ligatures\s*:\s*none\b/i.test(declarations))
      report(file, source, m.index, 'code typography requires font-variant-ligatures: none');
    if (/(?:^|[\s,>])pre\b/.test(selector) && /white-space\s*:\s*(?:normal|pre-wrap)\b/i.test(declarations))
      report(file, source, m.index, 'pre must preserve lines and scroll horizontally');
  }
  if (file !== resolve(root, 'assets/v2.css')) {
    for (const m of css.matchAll(/@font-face\b/gi))
      report(file, source, m.index, '@font-face belongs in /assets/v2.css');
  }
  for (const m of css.matchAll(/@import\s+(?:url\(\s*)?["']?([^\s"');]+)["']?\s*\)?/gi)) {
    checkStylesheet(m[1], file, source, m.index);
  }
}
function checkStylesheet(url, from, source, offset) {
  if (/(?:^|\/)(?:tokens|styles)\.css(?:[?#]|$)/i.test(url)) report(from, source, offset, 'legacy tokens.css/styles.css is forbidden');
  const file = localPath(url, from);
  if (!file || checkedCss.has(file)) return;
  checkedCss.add(file);
  try { cssRules(file, readFileSync(file, 'utf8')); }
  catch { report(from, source, offset, `missing stylesheet: ${url}`); }
}
function checkPage(file) {
  const source = readFileSync(file, 'utf8');
  checkDomain(file, source);
  for (const pattern of [/rel=["']canonical["']/, /property=["']og:url["']/])
    if (!pattern.test(source)) report(file, source, 0, 'public page requires canonical and og:url');
  if (source.includes('<header class="masthead"') && !/src="\/assets\/theme\.js(?:\?v=[\w.]+)?"/.test(source))
    report(file, source, 0, 'shared header requires /assets/theme.js');
  const html = source.replace(/<!--[\s\S]*?-->/g, blank);
  if (Buffer.byteLength(source) < 2048 && [...html.matchAll(/<meta\b[^>]*>/gi)].some(m => attributes(m[0])['http-equiv']?.toLowerCase() === 'refresh')) return;
  pages++;
  for (const m of html.matchAll(/<[a-z][^>]*>/gi)) {
    if (/material-(?:symbols|icons)/i.test(attributes(m[0]).class || ''))
      report(file, source, m.index, 'icon-font classes are forbidden; use inline SVG');
  }
  let base = false, sheets = 0;
  for (const m of html.matchAll(/<link\b[^>]*>/gi)) {
    const a = attributes(m[0]);
    if (!a.href) continue;
    if (/(?:^|\/)(?:tokens|styles)\.css(?:[?#]|$)/i.test(a.href)) report(file, source, m.index, 'legacy tokens.css/styles.css is forbidden');
    if (a.rel?.toLowerCase().split(/\s+/).includes('stylesheet')) {
      sheets++;
      if (a.href.split(/[?#]/)[0] === '/assets/v2.css') base = true;
      checkStylesheet(a.href, file, source, m.index);
    }
  }
  if (sheets !== 1) report(file, source, 0, 'public pages must load only /assets/v2.css');
  if (!base) report(file, source, 0, 'missing /assets/v2.css stylesheet');
  for (const m of html.matchAll(/<style\b|<[a-z][^>]*\sstyle\s*=(?!\s*&quot;)/gi)) report(file, source, m.index, 'move inline CSS into v2.css');
  const visible = html.replace(/<(script|style|template|head)\b[^>]*>[\s\S]*?<\/\1>/gi, blank)
    // The adoption cards' app checks are written from assets/data/apps.json (tools/test-website.cjs keeps them
    // equal): they name the checked third-party app build, not a SceneView version.
    .replace(/<small class="app-check">[^<]*<\/small>/g, blank)
    // Fixed non-SceneView build/predecessor thresholds (never a SceneView version):
    // - AGP 8.5.1 (16 KB ZIP/AAB alignment floor; 8.5.0 is non-compliant)
    // - AGP 8.9.1 (arsceneview 4.x minimum AGP floor)
    // - Sceneform 1.24.1 (free 16 KB release restoring Google Sceneform 1.15–1.17.1 APIs)
    // - SceneView 2.3.5 (last 2.x release, the free 16 KB upgrade from 2.0.1–2.2.1; never the current version)
    // - "4.83.1 and later" (the release a feature came out in: it keeps its number when the site moves to the next one)
    .replace(/\b(?:AGP|Android Gradle Plugin)\b[^.\n]{0,25}\b(?:8\.5\.1|8\.9\.1)\+?/g, blank)
    .replace(/\b(?:Sceneform(?:\s+Maintained)?|com\.gorisse\.thomas\.sceneform(?::sceneform)?|use|to)\b[^.\n]{0,25}\b1\.24\.1\b/gi, blank)
    .replace(/\b1\.15[–-]1\.17\.1\b/g, blank)
    .replace(/\b(?:SceneView|to)\b[^.\n]{0,25}\b2\.3\.5\b/g, blank)
    .replace(/\b2\.0\.(?:0|1[–-]2\.2\.1|1)\b/g, blank)
    .replace(/\b4\.83\.1 and later\b/g, blank)
    .replace(/<[^>]*>/g, blank);
  // No other manual versions are exempt: installation snippets use build placeholders too.
  for (const m of visible.matchAll(/\b\d+\.\d+\.\d+\b/g)) report(file, source, m.index, 'handwritten version in visible copy');
  const canvases = [...html.matchAll(/<(canvas|model-viewer)\b[^>]*>/gi)]
    .filter(m => m[1].toLowerCase() !== 'canvas' || !/\sdata-hero-canvas(?:\s|=|>)/i.test(m[0]));
  if (canvases.length > 1) report(file, source, canvases[1].index, 'more than one eager viewer');
  // The iframe endpoints deliberately have no site chrome.
  const iframe = ['embed/index.html', 'preview/embed.html'].includes(relative(root, file).split(sep).join('/'));
  for (const tag of ['header', 'footer']) if ([...html.matchAll(new RegExp('<' + tag + '\\b', 'gi'))].length !== (iframe ? 0 : 1))
    report(file, source, 0, iframe ? `iframe must omit ${tag}` : `public pages require one ${tag}`);
  const nav = html.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)?.[1];
  // /shopify/ is an app page: its own header (Plans, FAQ), never the SDK navigation.
  const appPage = relative(root, file).split(sep).join('/') === 'shopify/index.html';
  if (appPage && (nav || !/<nav aria-label="App navigation">/.test(html)))
    report(file, source, 0, 'the app page uses its own App navigation, not the SDK one');
  if (!iframe && !appPage && JSON.stringify([...nav?.matchAll(/href="([^"]+)"/g) || []].map(m => m[1])) !== JSON.stringify(['/', '/demos/', '/docs/', '/production.html', '/teams.html']))
    report(file, source, 0, 'main navigation must contain the five shared links');
  // Mask markup, preserving offsets for exact file:line diagnostics. Include
  // inline declarations as well as CSS in script-generated UI templates.
  const embedded = html.replace(/<style\b[^>]*>([\s\S]*?)<\/style>/gi, (whole, css, offset) => {
    cssRules(file, source, blank(html.slice(0, offset + whole.indexOf(css))) + css);
    return blank(whole);
  });
  for (const m of embedded.matchAll(/\bstyle\s*=\s*(?:"([^"]*)"|'([^']*)')/gi)) {
    const css = m[1] ?? m[2];
    cssRules(file, source, blank(html.slice(0, m.index + m[0].indexOf(css))) + css);
  }
}
function walk(dir) {
  for (const entry of readdirSync(dir, {withFileTypes: true}).sort((a,b) => a.name.localeCompare(b.name))) {
    if (['docs', 'api', 'node_modules', '.git'].includes(entry.name) && entry.isDirectory()) continue;
    const file = resolve(dir, entry.name);
    if (entry.isDirectory()) walk(file);
    else if (entry.name.endsWith('.html')) checkPage(file);
    else if (entry.name.endsWith('.css') && !checkedCss.has(file)) {
      checkedCss.add(file); cssRules(file, readFileSync(file, 'utf8'));
    }
  }
}
walk(root);
// A custom property nobody defines voids its whole declaration: the box just loses its padding, and nothing says so.
const defined = new Set(), used = [];
function collectTokens(dir) {
  for (const entry of readdirSync(dir, {withFileTypes: true})) {
    if (['docs', 'api', 'node_modules', '.git', 'tools'].includes(entry.name) && entry.isDirectory()) continue;
    const file = resolve(dir, entry.name);
    if (entry.isDirectory()) { collectTokens(file); continue; }
    if (!/\.(?:css|html|js)$/.test(entry.name)) continue;
    const source = readFileSync(file, 'utf8');
    for (const m of source.matchAll(/(--[a-z][\w-]*)\s*:|setProperty\(\s*['"`](--[\w-]+)/gi)) defined.add(m[1] ?? m[2]);
    for (const m of source.matchAll(/var\(\s*(--[\w-]+)\s*\)/g)) used.push([m[1], file, source, m.index]);
  }
}
if (existsSync(resolve(root, 'assets/design-tokens.css'))) collectTokens(root);
for (const [name, file, source, offset] of used)
  if (!defined.has(name)) report(file, source, offset, `${name} is not defined, so this declaration does nothing`);
for (const name of ['sitemap.xml', 'robots.txt', 'llms.txt']) {
  try { checkDomain(resolve(root, name), readFileSync(resolve(root, name), 'utf8')); }
  catch (error) { if (name !== 'llms.txt' || error.code !== 'ENOENT') throw error; }
}
checkDomain(resolve(root, '../llms.txt'), readFileSync(resolve(root, '../llms.txt'), 'utf8'));
if (errors.size) { console.error([...errors].sort().join('\n')); process.exitCode = 1; }
else console.log(`Website coherence OK (${pages} public pages, ${checkedCss.size} stylesheets).`);
