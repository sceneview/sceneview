#!/usr/bin/env node
// Public HTML and every local stylesheet it loads, including recursive @imports.
// Short refresh redirects and generated docs/api trees are the only exclusions.
import {readFileSync, readdirSync, statSync} from 'node:fs';
import {dirname, resolve, relative, sep} from 'node:path';
import {fileURLToPath} from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const errors = new Set();
const checkedCss = new Set();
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
function cssRules(file, source, css = source) {
  css = css.replace(/\/\*[\s\S]*?\*\//g, blank);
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
    const allowed = /^(?:Inter|JetBrains Mono|serif|sans-serif|monospace|system-ui|ui-serif|ui-sans-serif|ui-monospace|ui-rounded|cursive|fantasy|math|emoji|fangsong|inherit|initial|unset|revert|revert-layer)$/i;
    if (families.split(',').map(f => f.trim().replace(/^['"]|['"]$/g, '')).filter(Boolean).some(f => !allowed.test(f)))
      report(file, source, m.index, `unsupported font-family: ${m[1].trim()}`);
  }
  for (const m of css.matchAll(/@import\s+(?:url\(\s*)?["']?([^\s"');]+)["']?\s*\)?/gi)) {
    checkStylesheet(m[1], file, source, m.index);
  }
}
function checkStylesheet(url, from, source, offset) {
  if (/(?:^|\/)styles\.css(?:[?#]|$)/i.test(url)) report(from, source, offset, 'styles.css is forbidden');
  const file = localPath(url, from);
  if (!file || checkedCss.has(file)) return;
  checkedCss.add(file);
  try { cssRules(file, readFileSync(file, 'utf8')); }
  catch { report(from, source, offset, `missing stylesheet: ${url}`); }
}
function checkPage(file) {
  const source = readFileSync(file, 'utf8');
  const html = source.replace(/<!--[\s\S]*?-->/g, blank);
  if (Buffer.byteLength(source) < 2048 && [...html.matchAll(/<meta\b[^>]*>/gi)].some(m => attributes(m[0])['http-equiv']?.toLowerCase() === 'refresh')) return;
  pages++;
  let base = false;
  for (const m of html.matchAll(/<link\b[^>]*>/gi)) {
    const a = attributes(m[0]);
    if (!a.href) continue;
    if (/(?:^|\/)styles\.css(?:[?#]|$)/i.test(a.href)) report(file, source, m.index, 'styles.css is forbidden');
    if (a.rel?.toLowerCase().split(/\s+/).includes('stylesheet')) {
      if (a.href.split(/[?#]/)[0] === '/assets/v2.css') base = true;
      checkStylesheet(a.href, file, source, m.index);
    }
  }
  if (!base) report(file, source, 0, 'missing /assets/v2.css stylesheet');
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
  }
}
walk(root);
if (errors.size) { console.error([...errors].sort().join('\n')); process.exitCode = 1; }
else console.log(`Website coherence OK (${pages} public pages, ${checkedCss.size} stylesheets).`);
