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
check(JSON.stringify(links) === JSON.stringify(['/', '/playground.html', '/docs/', '/production.html', '/sponsors.html']), 'Docs must use the five shared site links');
check(/href="\/docs\/" aria-current="page"/.test(header), 'Docs link must be active');
check(read('docs/overrides/main.html').includes('/assets/theme.js'), 'Docs must load the shared theme controller');
check(/text:\s*Inter\s*\n\s*code:\s*JetBrains Mono/.test(config), 'Only Inter and JetBrains Mono are allowed');
const exceptions = JSON.parse(read('tools/docs-version-exceptions.json'));
const expected = new Map();
const key = (file, version, context) => JSON.stringify([file,version,context]);
for (const item of exceptions) {
 check(!!item.reason, `${item.file}: version exception needs a reason`);
 const k = key(item.file,item.version,item.context); expected.set(k,(expected.get(k)||0)+1);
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
   check(!/text-transform:\s*uppercase|background-clip:\s*text/.test(css), `${name}: decorative eyebrow or gradient text`);
  }
  if(!entry.name.endsWith('.md') || ['changelog.md','contributing.md'].includes(entry.name))continue;
  pages++;
  check(!/DemoScaffold|DemoSettings|SketchfabAssetResolver|whoever writes the PR|(?:was|were) not compiled or run/i.test(source), `${name}: internal implementation or unverified snippet in public docs`);
  for (const block of source.matchAll(/^[ \t]*(`{3,}|~{3,})[^\n]*\n([\s\S]*?)^[ \t]*\1[ \t]*$/gm)) {
   check(!/(?:implementation|api|compileOnly)\s*\(\s*project\s*\(\s*["']?:sceneview-/.test(block[2]), `${name}: monorepo project dependency in installation block`);
  }
  let fence=false;
  for(const [i,line] of source.split('\n').entries()) {
   if(/^\s*(?:```|~~~)/.test(line))fence=!fence;
   if(!fence) {
    check(!/^\s*#\d{3,}\b/.test(line), `${name}:${i+1}: issue number parsed as a heading`);
    check(!/\b(stunning|seamless|next-gen|cutting-edge|unleash|ultimate|revolutionary|game-changer|world-class|haute couture|elevate)\b/i.test(line), `${name}:${i+1}: superlative in copy`);
    check(!/^#{1,6}\s+[\p{Extended_Pictographic}]/u.test(line), `${name}:${i+1}: emoji section marker`);
    check(!/class=["'][^"']*eyebrow/.test(line), `${name}:${i+1}: eyebrow`);
   }
   for(const m of line.matchAll(/(?<![\d.])\b\d+\.\d+\.\d+(?:-[\w.]+)?(?!\d|\.\d)/g)) {
    versions++; const k=key(name,m[0],line.trim()), count=expected.get(k)||0;
    check(count>0,`${name}:${i+1}: handwritten version ${m[0]} requires a token or a documented historical/external exception`);
    if(count)expected.set(k,count-1);
   }
  }
 }
}
walk(resolve(root,'docs/docs'));
for(const [k,count] of expected)check(!count,`Stale version exception: ${k}`);
if(errors.length){console.error(errors.join('\n'));process.exitCode=1;}
else console.log(`Docs coherence OK (${pages} Markdown pages; ${versions} documented historical/external version occurrences).`);
