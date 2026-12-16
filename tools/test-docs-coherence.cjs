const {test}=require('node:test');
const assert=require('node:assert/strict');
const {mkdtempSync,mkdirSync,writeFileSync,readFileSync,copyFileSync,rmSync}=require('node:fs');
const {tmpdir}=require('node:os');
const {join,resolve,dirname}=require('node:path');
const {spawnSync}=require('node:child_process');
function check(mutate=()=>{}) {
 const dir=mkdtempSync(join(tmpdir(),'sceneview-docs-'));
 const write=(file,source)=>{mkdirSync(dirname(join(dir,file)),{recursive:true});writeFileSync(join(dir,file),source);};
 try {
  for(const file of ['tools/check-docs-coherence.mjs','docs/mkdocs.yml','docs/overrides/partials/header.html','docs/overrides/partials/footer.html','docs/overrides/main.html','docs/docs/stylesheets/extra.css'])write(file,readFileSync(resolve(file),'utf8'));
  write('tools/docs-version-exceptions.json','[]');write('docs/docs/example.md','# Example\nUse {{ sceneview_version }}.\n');
  mutate(write,dir);
  const run=spawnSync(process.execPath,[join(dir,'tools/check-docs-coherence.mjs')],{encoding:'utf8'});
  return {code:run.status,output:run.stdout+run.stderr};
 } finally {rmSync(dir,{recursive:true,force:true});}
}
test('documentation accepts build versions and shared chrome',()=>assert.equal(check().code,0));
for(const [name,file,source,diagnostic] of [
 ['tabs','docs/mkdocs.yml','theme:\n  features:\n    - navigation.tabs\n','navigation.tabs'],
 ['current release','docs/docs/example.md','Use sceneview:4.79.0','handwritten version'],
 ['stale release','docs/docs/example.md','Use sceneview:4.63.0','handwritten version'],
 ['font','docs/docs/stylesheets/extra.css','p{font-family:Georgia}','unsupported font'],
])test(`documentation checker rejects ${name}`,()=>{const r=check(write=>write(file,source));assert.equal(r.code,1);assert.ok(r.output.includes(diagnostic),r.output);});
test('documentation v3 permits expressive CSS and prose',()=>{
 const r=check(write=>{
  write('docs/docs/stylesheets/extra.css','h1{background-clip:text;text-transform:uppercase;}');
  write('docs/docs/example.md','# 🚀 Seamless Setup\n<p class="eyebrow">Guide</p>');
 });
 assert.equal(r.code,0,r.output);
});
for (const guide of ['quickstart','upgrading-from-2-3']) {
 test(`${guide} allows only synchronized release literals`,()=>{
  const run = text => check(write=>{
   write('gradle.properties','VERSION_NAME=4.80.0\n');
   write(`docs/docs/${guide}.md`,text);
  });
  assert.equal(run('**SceneView 4.80.0**\nimplementation("io.github.sceneview:sceneview:4.80.0")').code,0);
  for (const text of ['**SceneView 4.78.0**','Use 4.80.0','implementation("io.github.sceneview:arsceneview:4.80.0-rc.1")'])
   assert.match(run(text).output,/handwritten version/);
 });
}
test('historical versions require an exact context and a reason',()=>{
 const entry={file:'docs/docs/example.md',line:1,version:'4.2.0',context:'Since 4.2.0.',reason:'Historical API introduction.'};
 const r=check(write=>{write(entry.file,entry.context);write('tools/docs-version-exceptions.json',JSON.stringify([entry]));});
 assert.equal(r.code,0,r.output);
});
test('missing chrome override fails',()=>{const r=check((write,dir)=>rmSync(join(dir,'docs/overrides/partials/footer.html')));assert.equal(r.code,1);assert.match(r.output,/Missing/);});

for(const text of ['DemoScaffold','DemoSettings.qaMode','SketchfabAssetResolver','Integration notes for whoever writes the PR','This was not compiled or run','These were not compiled or run']) {
 test(`public docs reject internal prose: ${text}`,()=>{const r=check(write=>write('docs/docs/example.md',text));assert.equal(r.code,1);assert.match(r.output,/internal implementation/);});
}
test('issue-shaped headings fail outside code',()=>{const r=check(write=>write('docs/docs/example.md','#3229 causes a heading'));assert.equal(r.code,1);assert.match(r.output,/issue number parsed/);});
test('issue examples are allowed inside fenced code',()=>assert.equal(check(write=>write('docs/docs/example.md','```text\n#3229\n```')).code,0));
for(const fence of ['```','~~~']) test(`monorepo install dependency fails in ${fence} fences`,()=>{const r=check(write=>write('docs/docs/example.md',fence+'kotlin\nimplementation(project(":sceneview-web"))\n'+fence));assert.equal(r.code,1);assert.match(r.output,/monorepo project dependency/);});
test('published installation dependency is accepted',()=>assert.equal(check(write=>write('docs/docs/example.md','```kotlin\nimplementation("io.github.sceneview:sceneview:{{ sceneview_version }}")\n```')).code,0));
test('internal docs are excluded from public checks',()=>assert.equal(check(write=>write('docs/docs/internal/decision.md','DemoScaffold\n#3229')).code,0));
for (const target of ['old.md','/docs/old/','https://sceneview.dev/docs/old/','old.md#section']) {
 test(`internal link to redirect fails: ${target}`,()=>{
  const r=check(write=>{write('docs/docs/old.md','---\nredirect: /docs/example/\n---\nMoved.');write('docs/docs/example.md',`# Example\n[Old guide](${target})`);});
  assert.equal(r.code,1);assert.match(r.output,/internal link to redirect page/);
 });
}
test('nested links to redirect fail',()=>{
 const r=check(write=>{write('docs/docs/old.md','---\nredirect: /docs/example/\n---\nMoved.');write('docs/docs/recipes/guide.md','[Old](../old.md)');});
 assert.equal(r.code,1);assert.match(r.output,/internal link to redirect page/);
});
test('site HTML links to redirect fail',()=>{
 const r=check(write=>{write('docs/docs/old.md','---\nredirect: /docs/example/\n---\nMoved.');write('website-static/index.html','<a href="/docs/old/">Old</a>');});
 assert.equal(r.code,1);assert.match(r.output,/internal link to redirect page/);
});
test('navigation links to redirect fail',()=>{
 const r=check((write,dir)=>{write('docs/docs/old.md','---\nredirect: /docs/example/\n---\nMoved.');write('docs/mkdocs.yml',readFileSync(join(dir,'docs/mkdocs.yml'),'utf8')+'\nnav:\n  - Old: old.md\n');});
 assert.equal(r.code,1);assert.match(r.output,/internal link to redirect page/);
});
test('redirect chains fail',()=>{
 const r=check(write=>{write('docs/docs/old.md','---\nredirect: /docs/other/\n---\nMoved.');write('docs/docs/other.md','---\nredirect: /docs/example/\n---\nMoved.');});
 assert.equal(r.code,1);assert.match(r.output,/redirect chains/);
});
test('missing redirect destination fails',()=>{
 const r=check(write=>write('docs/docs/old.md','---\nredirect: /docs/missing/\n---\nMoved.'));
 assert.equal(r.code,1);assert.match(r.output,/redirect target does not exist/);
});
