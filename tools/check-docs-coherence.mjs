#!/usr/bin/env node
import {readFileSync, readdirSync, existsSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve, dirname, relative} from 'node:path';
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const read = file => readFileSync(resolve(root, file), 'utf8');
const errors = [];
const check = (condition, message) => { if (!condition) errors.push(message); };
const config = read('docs/mkdocs.yml');
check(/^site_url:\s*https:\/\/sceneview\.dev\/docs\/\s*$/m.test(config), 'MkDocs site_url must be https://sceneview.dev/docs/');
check(/custom_dir:\s*overrides/.test(config), 'MkDocs must load overrides');
check(!/^[ \t]*-[ \t]*navigation\.tabs(?:\.sticky)?\s*$/m.test(config), 'Documentation sections belong in the sidebar, not navigation.tabs');
for (const part of ['header', 'footer']) {
 const file = `docs/overrides/partials/${part}.html`;
 check(existsSync(resolve(root,file)), `Missing ${file}`);
 if (existsSync(resolve(root,file))) check(read(file).includes(part === 'header' ? 'class="masthead"' : 'class="site-footer"'), `${file}: shared chrome missing`);
}
const header = read('docs/overrides/partials/header.html');
check(header.includes('"partials/search.html"'), 'Material search must remain available');
const links = [...header.match(/<nav aria-label="Main navigation">([\s\S]*?)<\/nav>/)?.[1].matchAll(/href="([^"]+)"/g) || []].map(m=>m[1]);
check(JSON.stringify(links) === JSON.stringify(['/', '/demos/', '/docs/', '/production.html', '/teams.html']), 'Docs must use the five shared site links');
check(/href="\/docs\/" aria-current="page"/.test(header), 'Docs link must be active');
check(read('docs/overrides/main.html').includes('/assets/theme.js'), 'Docs must load the shared theme controller');
check(/text:\s*Inter\s*\n\s*code:\s*JetBrains Mono/.test(config), 'Only Inter and JetBrains Mono are allowed');
// {page: {reason: [line, ...]}}: the only lines that may spell out a version. Repeat a line the page repeats.
const expected = new Map();
const key = (file, line) => JSON.stringify([file,line]);
for (const [file, reasons] of Object.entries(JSON.parse(read('tools/docs-version-exceptions.json')))) {
 for (const [reason, lines] of Object.entries(reasons)) {
  check(!!reason, `${file}: version exception needs a reason`);
  for (const line of lines) expected.set(key(file,line),(expected.get(key(file,line))||0)+1);
 }
}
// GitHub renders these guides without the MkDocs hook. Only accept the
// release labels and coordinates managed by sync-versions.sh. Normalize
// them before matching historical versions elsewhere on the same line.
function normalizeRelease(name, source) {
 if (!['docs/docs/quickstart.md','docs/docs/upgrading-from-2-3.md'].includes(name)) return source;
 const version = read('gradle.properties').match(/^VERSION_NAME=(\S+)/m)?.[1];
 check(!!version, 'Missing VERSION_NAME in gradle.properties');
 return source.replaceAll(`**SceneView ${version}**`, '{{ sceneview_version }}')
  .replaceAll(`io.github.sceneview:sceneview:${version}"`, 'io.github.sceneview:sceneview:{{ sceneview_version }}"')
  .replaceAll(`io.github.sceneview:arsceneview:${version}"`, 'io.github.sceneview:arsceneview:{{ sceneview_version }}"');
}
let pages=0, versions=0;
function walk(dir) {
 for (const entry of readdirSync(dir,{withFileTypes:true})) {
  const file=resolve(dir,entry.name);
  if(entry.isDirectory()) { if(entry.name !== 'internal') walk(file); continue; }
  const name=relative(root,file).split('\\').join('/'), source=readFileSync(file,'utf8');
  if(entry.name.endsWith('.css')) {
   const css=source.replace(/\/\*[\s\S]*?\*\//g,'');
   for(const m of css.matchAll(/(?:font-family|--(?:font-[\w-]+|md-(?:text|code)-font))\s*:\s*([^;}]+)/g)) {
    const families=m[1].replace(/var\([^)]*\)/g,'').split(',').map(f=>f.trim().replace(/^['"]|['"]$/g,''));
    check(families.every(f=>!f || /^(Inter|JetBrains Mono|sans-serif|monospace|system-ui|ui-sans-serif|ui-monospace|inherit)$/.test(f)), `${name}: unsupported font ${m[1]}`);
   }
   // Expressive CSS styling (gradient text, uppercase labels) is permitted under DESIGN.md v3.
  }
  if(!entry.name.endsWith('.md') || ['changelog.md','contributing.md'].includes(entry.name))continue;
  pages++;
  check(!/DemoScaffold|DemoSettings|SketchfabAssetResolver|whoever writes the PR|(?:was|were) not compiled or run/i.test(source), `${name}: internal implementation or unverified snippet in public docs`);
  for (const block of source.matchAll(/^[ \t]*(`{3,}|~{3,})[^\n]*\n([\s\S]*?)^[ \t]*\1[ \t]*$/gm)) {
   check(!/(?:implementation|api|compileOnly)\s*\(\s*project\s*\(\s*["']?:sceneview-/.test(block[2]), `${name}: monorepo project dependency in installation block`);
  }
  let fence=false;
  for(const [i,line] of normalizeRelease(name, source).split('\n').entries()) {
   if(/^\s*(?:```|~~~)/.test(line))fence=!fence;
   if(!fence) {
    check(!/^\s*#\d{3,}\b/.test(line), `${name}:${i+1}: issue number parsed as a heading`);
   }
   const found=line.match(/(?<![\d.])\b\d+\.\d+\.\d+(?:-[\w.]+)?(?!\d|\.\d)/g);
   if(found) {
    versions+=found.length; const k=key(name,line.trim()), count=expected.get(k)||0;
    check(count>0,`${name}:${i+1}: handwritten version ${found.join(', ')} requires a token or a documented historical/external exception`);
    if(count)expected.set(k,count-1);
   }
  }
 }
}
walk(resolve(root,'docs/docs'));
for(const [k,count] of expected)check(!count,`Stale version exception: ${k}`);
// Compatibility pages may receive old external URLs, never authored internal links.
const docsRoot = resolve(root, 'docs/docs');
const redirects = new Map();
const sources = [];
function collect(dir) {
 if (!existsSync(dir)) return;
 for (const entry of readdirSync(dir, {withFileTypes:true})) {
  const file = resolve(dir, entry.name);
  if (entry.isDirectory()) { if (entry.name !== 'internal') collect(file); continue; }
  if (!/\.(?:md|html)$/.test(entry.name)) continue;
  const source = readFileSync(file, 'utf8');
  sources.push({file, source});
  if (file.startsWith(docsRoot + '/') && /^---\r?\n/.test(source)) {
   const front = source.split(/^---\s*$/m)[1] || '';
   const target = front.match(/^redirect:\s*["']?([^"'\s]+)["']?\s*$/m)?.[1];
   if (target) {
    const route = '/docs/' + relative(docsRoot, file).replace(/\.md$/, '').replace(/\/index$/, '') + '/';
    check(target.startsWith('/docs/'), `${relative(root,file)}: redirect must use an absolute /docs/ target`);
    redirects.set(route, target);
   }
  }
 }
}
collect(docsRoot); collect(resolve(root,'docs/overrides')); collect(resolve(root,'website-static'));
function routeFor(target, file) {
 const base = file.startsWith(docsRoot + '/')
  ? 'https://sceneview.dev/docs/' + relative(docsRoot,file).replace(/\.md$/, '/') : 'https://sceneview.dev/';
 // Markdown links resolve relative to the source directory, HTML URLs to the page directory.
 const sourceBase = target.split(/[?#]/)[0].endsWith('.md') && file.startsWith(docsRoot + '/')
  ? new URL('.', 'https://sceneview.dev/docs/' + relative(docsRoot,file)).href : base;
 let url; try { url = new URL(target, sourceBase); } catch { return ''; }
 if (url.origin !== 'https://sceneview.dev') return '';
 return decodeURIComponent(url.pathname).replace(/\.md$/, '/').replace(/index\.html$/, '').replace(/\/?$/, '/');
}
for (const [route,target] of redirects) {
 check(!redirects.has(routeFor(target,'')), `${route}: redirect chains are forbidden`);
 const path = target.split(/[?#]/)[0].replace(/^\/docs\//,'').replace(/\/$/,'');
 check(existsSync(resolve(docsRoot,path+'.md')) || existsSync(resolve(docsRoot,path,'index.md')), `${route}: redirect target does not exist: ${target}`);
}
for (const {file,source} of sources) {
 const prose = source.replace(/^[ \t]*(`{3,}|~{3,})[^\n]*\n[\s\S]*?^[ \t]*\1[ \t]*$/gm, '');
 const targets = [...prose.matchAll(/!?\[[^\]]*\]\(([^\s)]+)(?:\s+[^)]*)?\)|href=["']([^"']+)["']|^\s*\[[^\]]+\]:\s*(\S+)/gm)].map(m=>m[1]||m[2]||m[3]);
 for (const target of targets) check(!redirects.has(routeFor(target,file)), `${relative(root,file)}: internal link to redirect page: ${target}`);
}
for (const match of config.matchAll(/:\s*([^\s]+\.md)\s*$/gm))
 check(!redirects.has(routeFor(match[1],resolve(docsRoot,'index.md'))), `docs/mkdocs.yml: internal link to redirect page: ${match[1]}`);
if(errors.length){console.error(errors.join('\n'));process.exitCode=1;}
else console.log(`Docs coherence OK (${pages} Markdown pages; ${versions} documented historical/external version occurrences).`);
