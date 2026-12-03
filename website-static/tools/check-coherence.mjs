#!/usr/bin/env node
// Public HTML and every local stylesheet it loads, including recursive @imports.
// Short refresh redirects and generated docs/api trees are the only exclusions.
import {readFileSync, readdirSync} from 'node:fs';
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
  ['store-badge', 'Official store artwork link in the AR replay page.'],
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
  for (const m of css.matchAll(/#[\da-f]{3,8}\b|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\s*\([^)]*\)/gi))
    report(file, source, m.index, 'literal colour is forbidden; use a generated role');
  for (const m of css.matchAll(/[^{}]+\{([^{}]*)\}/g)) {
    const selector = m[0].slice(0, m[0].indexOf('{')).trim();
    const declarations = m[1];
    const shadow = declarations.match(/(?:^|;)\s*box-shadow\s*:\s*([^;}]+)/i)?.[1].trim();
    if (/\.[\w-]*card[\w-]*\b/i.test(selector) && shadow && !/^none(?:\s*!important)?$/i.test(shadow))
      report(file, source, m.index, 'cards must be flat; box-shadow is forbidden');
    const container = /\.[\w-]*(?:card|panel|frame|container|stage|preview|sheet|universes)[\w-]*\b/i.test(selector);
    const edgeToEdge = /(?:^|;)\s*width\s*:\s*100(?:vw|%)\s*(?:;|$)/i.test(declarations) && !/max-width\s*:/i.test(declarations);
    if (container && !edgeToEdge && /(?:^|;)\s*border-radius\s*:\s*0(?:px)?\s*(?:!important\s*)?(?:;|$)/i.test(declarations))
      report(file, source, m.index, 'non-full-width containers require a radius token');
    if (/font(?:-family)?\s*:[^;{}]*var\(\s*--(?:web-code|font-code)\s*\)/i.test(declarations) && !/font-variant-ligatures\s*:\s*none\b/i.test(declarations))
      report(file, source, m.index, 'code typography requires font-variant-ligatures: none');
    if (/(?:^|[\s,>])pre\b/.test(selector) && /white-space\s*:\s*(?:normal|pre-wrap)\b/i.test(declarations))
      report(file, source, m.index, 'pre must preserve lines and scroll horizontally');
    const tracking = m[1].match(/letter-spacing\s*:\s*([\d.]+)(em|rem|px)\b/i);
    const wide = tracking && Number(tracking[1]) / (tracking[2].toLowerCase() === 'px' ? 16 : 1) > 0.02;
    if (/text-transform\s*:\s*uppercase/i.test(m[1]) && wide)
      report(file, source, m.index, 'uppercase labels with letter-spacing > 0.02em are forbidden');
  }
  for (const m of css.matchAll(/(?:-webkit-)?background-clip\s*:\s*text\b/gi))
    report(file, source, m.index, 'gradient text is forbidden');
  if (file !== resolve(root, 'assets/v2.css')) {
    for (const m of css.matchAll(/@font-face\b/gi))
      report(file, source, m.index, '@font-face belongs in /assets/v2.css');
  }
  for (const m of css.matchAll(/font-family\s*:\s*([^;}"\n]*(?:"[^"\n]*"[^;}\n]*)?)/gi)) {
    // Remove complete var() expressions before splitting fallback family lists.
    let families = m[1].trim().replace(/\s*!important\s*$/i, '');
    while (/var\([^()]*\)/i.test(families)) families = families.replace(/var\(\s*--[^()]*\)/gi, '');
    const allowed = /^(?:Inter|JetBrains Mono|sans-serif|monospace|system-ui|ui-sans-serif|ui-monospace|inherit|initial|unset|revert|revert-layer)$/i;
    if (families.split(',').map(f => f.trim().replace(/^['"]|['"]$/g, '')).filter(Boolean).some(f => !allowed.test(f)))
      report(file, source, m.index, `unsupported font-family: ${m[1].trim()}`);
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
  if (source.includes('<header class="masthead"') && !source.includes('src="/assets/theme.js"'))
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
  for (const m of html.matchAll(/<style\b|<[a-z][^>]*\sstyle\s*=/gi)) report(file, source, m.index, 'move inline CSS into v2.css');
  const visible = html.replace(/<(script|style|template|head)\b[^>]*>[\s\S]*?<\/\1>/gi, blank)
    .replace(/<[^>]*>/g, blank);
  for (const m of visible.matchAll(/\b(?:stunning|seamless|next-gen|cutting-edge|unleash|elevate|ultimate(?! Ears)|revolutionary|game-changer|world-class|haute couture)\b/gi))
    report(file, source, m.index, 'superlative in visible copy');
  // No manual versions are exempt: installation snippets use build placeholders too.
  for (const m of visible.matchAll(/\b\d+\.\d+\.\d+\b/g)) report(file, source, m.index, 'handwritten version in visible copy');
  const canvases = [...html.matchAll(/<(?:canvas|model-viewer)\b/gi)];
  if (canvases.length > 1) report(file, source, canvases[1].index, 'more than one eager viewer');
  // The documented iframe endpoint deliberately has no site chrome.
  const iframe = relative(root, file).split(sep).join('/') === 'embed/index.html';
  for (const tag of ['header', 'footer']) if ([...html.matchAll(new RegExp('<' + tag + '\\b', 'gi'))].length !== (iframe ? 0 : 1))
    report(file, source, 0, iframe ? `iframe must omit ${tag}` : `public pages require one ${tag}`);
  const nav = html.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)?.[1];
  // /shopify/ is an app page: its own header (Plans, FAQ), never the SDK navigation.
  const appPage = relative(root, file).split(sep).join('/') === 'shopify/index.html';
  if (appPage && (nav || !/<nav aria-label="App navigation">/.test(html)))
    report(file, source, 0, 'the app page uses its own App navigation, not the SDK one');
  if (!iframe && !appPage && JSON.stringify([...nav?.matchAll(/href="([^"]+)"/g) || []].map(m => m[1])) !== JSON.stringify(['/', '/demos/', '/docs/', '/production.html', '/sponsors.html']))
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
for (const name of ['sitemap.xml', 'robots.txt', 'llms.txt']) {
  try { checkDomain(resolve(root, name), readFileSync(resolve(root, name), 'utf8')); }
  catch (error) { if (name !== 'llms.txt' || error.code !== 'ENOENT') throw error; }
}
checkDomain(resolve(root, '../llms.txt'), readFileSync(resolve(root, '../llms.txt'), 'utf8'));
if (errors.size) { console.error([...errors].sort().join('\n')); process.exitCode = 1; }
else console.log(`Website coherence OK (${pages} public pages, ${checkedCss.size} stylesheets).`);
