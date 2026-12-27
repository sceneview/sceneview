import test from 'node:test';
import assert from 'node:assert/strict';
import { cpSync, existsSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { fileURLToPath } from 'node:url';

import { readRecipes } from './generate-recipes-index.mjs';
import {
  APP_RECIPES,
  dropRetiredColumns,
  dropRetiredSections,
  HANDWRITTEN,
  FRAGMENTS_DIR,
  metaDescription,
  navLabel,
  readDemos,
  renderRecipePage,
  syncRecipePages,
  tableCells,
} from './recipe-pages.mjs';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const recipes = readRecipes(join(repoRoot, 'samples/recipes'));
const firstKotlin = (text) => text.match(/^```kotlin\n[\s\S]*?^```/m)?.[0];

/** A copy of what the generator reads and writes. */
function sandbox(run) {
  const root = mkdtempSync(join(tmpdir(), 'recipe-pages-'));
  try {
    for (const path of ['samples/recipes', 'docs/docs/recipes', 'docs/docs/recipes.md', 'docs/mkdocs.yml', 'website-static/open/index.html', 'gradle.properties', 'gradle/libs.versions.toml', APP_RECIPES, FRAGMENTS_DIR]) {
      cpSync(join(repoRoot, path), join(root, path), { recursive: true });
    }
    const sync = (check) => syncRecipePages({ repoRoot: root, recipes: readRecipes(join(root, 'samples/recipes')), check });
    sync(false);
    run(root, sync);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
}

const edit = (file, change) => writeFileSync(file, change(readFileSync(file, 'utf8')));

test('each recipe has a page with the very code that CI compiles, or a hand-written page', () => {
  for (const { id } of recipes) {
    const page = readFileSync(join(repoRoot, `docs/docs/recipes/${HANDWRITTEN[id] ?? id}.md`), 'utf8');
    if (HANDWRITTEN[id]) continue;
    assert.equal(firstKotlin(page), firstKotlin(readFileSync(join(repoRoot, `samples/recipes/${id}.md`), 'utf8')), id);
  }
});

test('the description of a recipe page fits in a search result', () => {
  for (const { id, intent } of recipes.filter((recipe) => !HANDWRITTEN[recipe.id])) {
    const shown = metaDescription(intent).replace('{{ sceneview_version }}', '4.84.0');
    assert.ok(shown.length <= 160, `${id}: ${shown.length} characters, shorten its Intent line`);
  }
});

/** What is wrong between "Get the code" in the Android demo and the recipes' `**Demo:**` lines. */
function recipeLinkErrors(demos, all) {
  const errors = [];
  for (const { id, recipe } of demos.filter((demo) => demo.recipe)) {
    const target = all.find((r) => r.id === recipe);
    if (!target) errors.push(`${id} links to samples/recipes/${recipe}.md, which does not exist`);
    else if (HANDWRITTEN[recipe]) errors.push(`${id} links to ${recipe}, which has no generated page`);
    else if (target.demo !== id) errors.push(`${id} links to ${recipe}, whose Demo line says ${target.demo ?? 'none'}`);
  }
  for (const { id, demo } of all.filter((r) => r.demo)) {
    const entry = demos.find((d) => d.id === demo);
    if (!entry) errors.push(`samples/recipes/${id}.md names the demo ${demo}, which the app does not have`);
    else if (!entry.recipe) errors.push(`${demo} has the recipe ${id} but no \`recipe\` in its fragment`);
  }
  return errors;
}

test('"Get the code" in each demo opens the recipe that names this demo', () => {
  assert.deepEqual(recipeLinkErrors(readDemos(repoRoot), recipes), []);
});

test('the code sheet of the Android demo carries the code and the prompt of each linked recipe', () => {
  const bundled = JSON.parse(readFileSync(join(repoRoot, APP_RECIPES), 'utf8'));
  assert.deepEqual(bundled.map((r) => r.slug), recipes.filter((r) => r.demo).map((r) => r.id).sort());
  const extras = bundled.filter((r) => r.extraDependencies.length).map((r) => [r.slug, ...r.extraDependencies]);
  assert.deepEqual(extras, [['point-and-ask', 'implementation("com.google.mlkit:genai-prompt:1.0.0")']]);
  for (const { slug, prompt, kotlinCode } of bundled) {
    const recipe = readFileSync(join(repoRoot, `samples/recipes/${slug}.md`), 'utf8');
    assert.equal(firstKotlin(recipe), `\`\`\`kotlin\n${kotlinCode}\n\`\`\``, slug);
    assert.equal(prompt, recipes.find((r) => r.id === slug).prompt, slug);
  }
});

test('a recipe enters the app when a demo links to it, and a malformed link stops the generator', () => {
  sandbox((root, sync) => {
    const slugs = () => JSON.parse(readFileSync(join(root, APP_RECIPES), 'utf8')).map((r) => r.slug);
    const fragment = join(root, FRAGMENTS_DIR, 'RollingBallsFragment.kt');
    assert.ok(slugs().includes('physics'));
    // The card's link and its mode's: a mode never keeps a recipe that its card does not have.
    edit(fragment, (s) => s.replace(', recipe = "physics")', ')').replace('recipe = "physics",', ''));
    assert.deepEqual(sync(true).drifted, [APP_RECIPES]);
    sync(false);
    assert.ok(!slugs().includes('physics'));
    edit(fragment, (s) => s.replace('id = "rolling-balls",', 'id = "rolling-balls",\n    recipe = RECIPE,'));
    assert.throws(() => sync(true), /RollingBallsFragment\.kt: write the link as/);
  });
});

test('a demo link to a missing recipe, to the wrong one, or none at all is an error', () => {
  const all = [{ id: 'physics', demo: 'rolling-balls' }];
  assert.deepEqual(recipeLinkErrors([{ id: 'rolling-balls', recipe: 'physics' }], all), []);
  assert.match(recipeLinkErrors([{ id: 'rolling-balls', recipe: 'fysics' }], all)[0], /does not exist/);
  assert.match(recipeLinkErrors([{ id: 'lighting', recipe: 'physics' }, { id: 'rolling-balls', recipe: 'physics' }], all)[0], /Demo line says rolling-balls/);
  assert.match(recipeLinkErrors([{ id: 'rolling-balls' }], all)[0], /no `recipe`/);
  assert.match(recipeLinkErrors([], all)[0], /the app does not have/);
});

test('an edited page, an edited recipe, a missing page and a page without a recipe all count as drift', () => {
  sandbox((root, sync) => {
    const page = 'docs/docs/recipes/model-viewer.md';
    assert.deepEqual(sync(true).drifted, []);

    edit(join(root, page), (s) => s.replace('scaleToUnits = 1f', 'scaleToUnits = 2f'));
    assert.deepEqual(sync(true).drifted, [page]);
    sync(false);

    edit(join(root, 'samples/recipes/model-viewer.md'), (s) => s.replace('scaleToUnits = 1f', 'scaleToUnits = 3f'));
    assert.deepEqual(sync(true).drifted, [page, APP_RECIPES]);
    sync(false);
    assert.match(readFileSync(join(root, page), 'utf8'), /scaleToUnits = 3f/);
    assert.match(readFileSync(join(root, APP_RECIPES), 'utf8'), /scaleToUnits = 3f/);

    rmSync(join(root, page));
    assert.deepEqual(sync(true).drifted, [page]);
    sync(false);

    rmSync(join(root, 'samples/recipes/model-viewer.md'));
    assert.deepEqual(sync(true).drifted, [APP_RECIPES, 'docs/docs/recipes.md', 'docs/mkdocs.yml', page]);
    assert.ok(existsSync(join(root, page)));
    sync(false);
    assert.ok(!existsSync(join(root, page)));
    assert.deepEqual(sync(true).drifted, []);
  });
});

test('a hand-written page is never overwritten', () => {
  sandbox((root, sync) => {
    cpSync(join(root, 'samples/recipes/model-viewer.md'), join(root, 'samples/recipes/measure-ar-funnel.md'));
    assert.throws(() => sync(false), /measure-ar-funnel\.md is written by hand/);
  });
});

test('a release does not change the pages', () => {
  sandbox((root, sync) => {
    const version = readFileSync(join(root, 'gradle.properties'), 'utf8').match(/^VERSION_NAME=(\S+)/m)[1];
    edit(join(root, 'gradle.properties'), (s) => s.replace(`VERSION_NAME=${version}`, 'VERSION_NAME=4.999.0'));
    edit(join(root, 'samples/recipes/multi-model.md'), (s) => s.replaceAll(`sceneview-web@${version}`, 'sceneview-web@4.999.0'));
    assert.deepEqual(sync(true).drifted, []);
  });
});

test('retired platforms: sections go with their sub-sections, columns go, anything else is an error', () => {
  const markdown = '## Android\na\n## iOS (SwiftUI)\n```swift\n## not a heading\n```\n### More\nb\n## Key Points\nc';
  assert.equal(dropRetiredSections(markdown), '## Android\na\n## Key Points\nc');
  assert.equal(
    dropRetiredColumns('| Need | Android | iOS |\n|---|---|---|\n| A | `a || b` | c |\n\n| x | y |\n|---|---|'),
    '| Need | Android |\n| --- | --- |\n| A | `a || b` |\n\n| x | y |\n|---|---|',
  );
  assert.deepEqual(tableCells('| `a | b` | c \\| d |'), ['`a | b`', 'c \\| d']);

  const recipe = { id: 'x', title: 'X', intent: 'Do x', prompt: 'Do x.', demo: null, url: 'u' };
  const context = { ids: ['x', 'y'], versions: { sceneview: '4.1.0', filamentWeb: '1.0.0' }, demoTitles: {} };
  const render = (body) => renderRecipePage(recipe, `# Recipe: X\n\n**Demo:** \`none\`\n\n${body}\n`, context);
  assert.throws(() => render('On iOS, do y.'), /names a retired platform/);
  assert.match(render('[y](y.md) [k](../android-demo/K.kt) [w](https://a.b/c.md)'),
    /\[y\]\(y\.md\) \[k\]\(https:\/\/github\.com\/sceneview\/sceneview\/blob\/main\/samples\/android-demo\/K\.kt\) \[w\]\(https:\/\/a\.b\/c\.md\)/);
  assert.match(render('```kotlin\nimport io.github.sceneview.ar.ARSceneView\n```'), /sceneview:arsceneview:\{\{/);
  assert.match(render('```kotlin\nimport io.github.sceneview.SceneView\n```'), /sceneview:sceneview:\{\{/);
  assert.throws(() => renderRecipePage({ ...recipe, demo: 'nope' }, '**Demo:** `nope`\n', context), /missing from DEMO_TITLES/);
});

test('what the generator cannot carry over is an error, never a silent loss', () => {
  const recipe = { id: 'x', title: 'X', intent: 'Do x', prompt: 'Do x.', demo: null, url: 'u' };
  const context = { ids: ['x'], versions: { sceneview: '4.1.0', filamentWeb: '1.0.0' }, demoTitles: {} };
  const render = (body, header = '') => renderRecipePage(recipe, `# Recipe: X\n\n${header}**Demo:** \`none\`\n\n${body}\n`, context);
  assert.throws(() => render('a', 'A note.\n\n'), /move this line below the Demo line/);
  assert.throws(() => render('![shot](shot.png)'), /links as \[text\]/);
  assert.throws(() => render('[a](y.kt "title")'), /links as \[text\]/);
  assert.throws(() => render('[a]: y.md'), /links as \[text\]/);
  assert.throws(() => render('filament@0.9.0/filament.js'), /pins filament@0\.9\.0, the repository is at 1\.0\.0/);
  assert.match(render('filament@1.0.0/filament.js'), /filament@\{\{ filament_web_version \}\}\/filament\.js/);
});

test('sidebar labels leave out what follows a dash or sits in parentheses', () => {
  assert.equal(navLabel('Contact Shadow (procedural, works on walls)'), 'Contact Shadow');
  assert.equal(navLabel('Point & Ask — explain what the camera sees (on-device AI)'), 'Point & Ask');
});

/** Width and height of an SVG or WebP file. */
function imageSize(file) {
  const bytes = readFileSync(file);
  if (file.endsWith('.svg')) {
    const [, w, h] = bytes.toString('utf8').match(/^<svg [^>]*\bwidth="(\d+)" height="(\d+)"/);
    return [Number(w), Number(h)];
  }
  const kind = bytes.toString('latin1', 12, 16);
  if (kind === 'VP8 ') return [bytes.readUInt16LE(26) & 0x3fff, bytes.readUInt16LE(28) & 0x3fff];
  if (kind === 'VP8L') {
    const bits = bytes.readUInt32LE(21);
    return [(bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1];
  }
  assert.equal(kind, 'VP8X', `${file} is not a WebP file`);
  return [bytes.readUIntLE(24, 3) + 1, bytes.readUIntLE(27, 3) + 1];
}

const docs = join(repoRoot, 'docs/docs');
const recipePages = ['recipes.md', ...readdirSync(join(docs, 'recipes')).filter((name) => name.endsWith('.md')).map((name) => `recipes/${name}`)];

test('each picture of the recipe pages exists, says what it shows and declares its real size', () => {
  for (const page of recipePages) {
    const markdown = readFileSync(join(docs, page), 'utf8').replace(/^```[\s\S]*?^```/gm, '');
    assert.doesNotMatch(markdown, /<img\b|<svg\b/, `${page}: write pictures in Markdown, so that mkdocs checks them`);
    for (const [, alt, target, attributes = ''] of markdown.matchAll(/!\[([^\]]*)\]\((?!https?:)([^)]+)\)(\{[^}]*\})?/g)) {
      const file = join(docs, dirname(page), target);
      assert.ok(existsSync(file), `${page}: ${target} does not exist`);
      assert.ok(alt.trim().length > 10, `${page}: ${target} needs a text that says what it shows`);
      const declared = ['width', 'height'].map((key) => Number(attributes.match(new RegExp(`\\b${key}=(\\d+)`))?.[1]));
      assert.deepEqual(declared, imageSize(file), `${page}: size of ${target}`);
    }
  }
});

test('the folder of the recipe pictures holds nothing that no page shows, and no heavy file', () => {
  const folder = join(docs, 'assets/images/recipes');
  const all = recipePages.map((page) => readFileSync(join(docs, page), 'utf8')).join('\n');
  for (const name of readdirSync(folder)) {
    assert.ok(all.includes(`recipes/${name}`), `${name} is not used`);
    assert.ok(statSync(join(folder, name)).size <= 80_000, `${name} is over 80 kB`);
  }
});
