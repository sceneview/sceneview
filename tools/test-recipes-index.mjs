import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import {
  END_MARKER,
  GITHUB_BLOB_BASE,
  START_MARKER,
  formatRecipeEntry,
  parseRecipe,
  replaceBetweenMarkers,
  syncNextCalls,
  syncRecipesIndex,
} from './generate-recipes-index.mjs';

test('parseRecipe extracts title, prompt, demo, and GitHub link', () => {
  const md = [
    '# Recipe: Model Viewer',
    '',
    '**Intent:** "Show a 3D model that the user can orbit around"',
    '',
    '**Prompt:** "Build a Jetpack Compose screen that displays a 3D GLB model."',
    '',
    '**Demo:** `model-viewer`',
  ].join('\n');

  const recipe = parseRecipe(md, 'model-viewer');
  assert.deepEqual(recipe, {
    id: 'model-viewer',
    title: 'Model Viewer',
    prompt: 'Build a Jetpack Compose screen that displays a 3D GLB model.',
    intent: 'Show a 3D model that the user can orbit around',
    demo: 'model-viewer',
    url: `${GITHUB_BLOB_BASE}/model-viewer.md`,
  });
  assert.equal(
    formatRecipeEntry(recipe),
    `- [Model Viewer](${GITHUB_BLOB_BASE}/model-viewer.md): Build a Jetpack Compose screen that displays a 3D GLB model. (demo: \`model-viewer\`)`,
  );
});

test('parseRecipe omits demo when Demo is none or absent', () => {
  const withNone = [
    '# Recipe: AR Camera Exposure',
    '',
    '**Prompt:** "Adjust camera preview exposure at runtime."',
    '',
    '**Demo:** `none`',
  ].join('\n');

  const parsedNone = parseRecipe(withNone, 'camera-exposure');
  assert.equal(parsedNone.demo, null);
  assert.equal(
    formatRecipeEntry(parsedNone),
    `- [AR Camera Exposure](${GITHUB_BLOB_BASE}/camera-exposure.md): Adjust camera preview exposure at runtime.`,
  );

  const withoutDemoLine = [
    '# Recipe: Custom Shader',
    '',
    '**Prompt:** "Apply a custom shader to a mesh."',
  ].join('\n');

  const parsedMissing = parseRecipe(withoutDemoLine, 'custom-shader');
  assert.equal(parsedMissing.demo, null);
  assert.equal(
    formatRecipeEntry(parsedMissing),
    `- [Custom Shader](${GITHUB_BLOB_BASE}/custom-shader.md): Apply a custom shader to a mesh.`,
  );
});

test('parseRecipe handles a recipe without a prompt', () => {
  const withoutPromptOrIntent = [
    '# Recipe: Minimal Sample',
    '',
    '**Demo:** `minimal`',
  ].join('\n');

  const parsedBare = parseRecipe(withoutPromptOrIntent, 'minimal-sample');
  assert.equal(parsedBare.prompt, null);
  assert.equal(parsedBare.intent, null);
  assert.equal(
    formatRecipeEntry(parsedBare),
    `- [Minimal Sample](${GITHUB_BLOB_BASE}/minimal-sample.md) (demo: \`minimal\`)`,
  );

  const withoutPromptWithIntent = [
    '# Recipe: Legacy Sample',
    '',
    '**Intent:** "Fallback description from intent"',
    '',
    '**Demo:** `none`',
  ].join('\n');

  const parsedIntent = parseRecipe(withoutPromptWithIntent, 'legacy-sample');
  assert.equal(parsedIntent.prompt, null);
  assert.equal(parsedIntent.intent, 'Fallback description from intent');
  assert.equal(
    formatRecipeEntry(parsedIntent),
    `- [Legacy Sample](${GITHUB_BLOB_BASE}/legacy-sample.md): Fallback description from intent`,
  );
});

test('replaceBetweenMarkers preserves surrounding bytes and respects indentation', () => {
  const before = [
    '- [Recipes](https://sceneview.dev/docs/recipes/): overview',
    '- Copyable samples (compiled in CI):',
    `  ${START_MARKER}`,
    '  - stale entry',
    `  ${END_MARKER}`,
    '- [Next](https://sceneview.dev/docs/next/): untouched',
    '',
  ].join('\n');

  const after = replaceBetweenMarkers(before, ['- [A](https://example.com/a.md): First'], 'llms.txt');
  assert.equal(
    after,
    [
      '- [Recipes](https://sceneview.dev/docs/recipes/): overview',
      '- Copyable samples (compiled in CI):',
      `  ${START_MARKER}`,
      '  - [A](https://example.com/a.md): First',
      `  ${END_MARKER}`,
      '- [Next](https://sceneview.dev/docs/next/): untouched',
      '',
    ].join('\n'),
  );
});

test('syncNextCalls copies the README block and only reports drift in check mode', () => {
  const root = mkdtempSync(join(tmpdir(), 'sceneview-next-calls-'));
  try {
    const page = (body) => ['next-calls', 'next-calls-ar']
      .map((name) => `before\n<!-- ${name}:start -->\n${body}<!-- ${name}:end -->\nafter\n`).join('');
    const block = '**The next calls.**\n\n```kotlin\nNode {\n    Hotspot()\n}\n```\n';
    writeFileSync(join(root, 'README.md'), page(block));
    writeFileSync(join(root, 'copy.txt'), page('stale\n'));
    writeFileSync(join(root, 'Screen.kt'), '');
    const options = { repoRoot: root, targets: ['copy.txt'], file: 'Screen.kt' };
    assert.deepEqual(syncNextCalls({ ...options, check: true }), ['copy.txt', 'Screen.kt']);
    assert.equal(readFileSync(join(root, 'copy.txt'), 'utf8'), page('stale\n'));
    assert.deepEqual(syncNextCalls(options), ['copy.txt', 'Screen.kt']);
    assert.equal(readFileSync(join(root, 'copy.txt'), 'utf8'), page(block));
    assert.match(readFileSync(join(root, 'Screen.kt'), 'utf8'), /\npackage [\w.]+\n\nNode \{\n {4}Hotspot\(\)\n\}\n$/);
    assert.deepEqual(syncNextCalls({ ...options, check: true }), []);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

test('the next calls of the README are whole files, so nothing they need is hidden from the reader', () => {
  const readme = readFileSync(new URL('../README.md', import.meta.url), 'utf8');
  for (const [name, ar] of [['next-calls', false], ['next-calls-ar', true]]) {
    const block = readme.split(`<!-- ${name}:start -->`)[1].split(`<!-- ${name}:end -->`)[0];
    const files = [...block.matchAll(/```kotlin\n([\s\S]*?)```/g)].map(([, code]) => code);
    assert.equal(files.length, 1);
    // tools/extract-doc-snippets.js gives such a file no import of its own.
    assert.match(files[0], /^import [\s\S]*\n\n@Composable\nfun \w+\(/);
    assert.equal(/io\.github\.sceneview\.ar\.|com\.google\.ar\./.test(files[0]), ar);
  }
});

test('syncRecipesIndex sorts by file name and detects drift without writing in check mode', () => {
  const root = mkdtempSync(join(tmpdir(), 'sceneview-recipes-index-'));
  try {
    mkdirSync(join(root, 'samples/recipes'), { recursive: true });
    mkdirSync(join(root, 'agents/sceneview/references'), { recursive: true });

    writeFileSync(
      join(root, 'samples/recipes/z-last.md'),
      '# Recipe: Zebra\n\n**Prompt:** "Last alphabetically."\n\n**Demo:** `none`\n',
    );
    writeFileSync(
      join(root, 'samples/recipes/a-first.md'),
      '# Recipe: Alpha\n\n**Prompt:** "First alphabetically."\n\n**Demo:** `alpha`\n',
    );

    const initialRef = `Header\n\n${START_MARKER}\n${END_MARKER}\n\nFooter\n`;
    const initialLlms = `- Copyable samples (compiled in CI):\n  ${START_MARKER}\n  ${END_MARKER}\n`;
    writeFileSync(join(root, 'agents/sceneview/references/recipes.md'), initialRef);
    writeFileSync(join(root, 'llms.txt'), initialLlms);

    const checkBefore = syncRecipesIndex({ repoRoot: root, check: true });
    assert.deepEqual(checkBefore.drifted, [
      'agents/sceneview/references/recipes.md',
      'llms.txt',
    ]);
    assert.equal(
      readFileSync(join(root, 'agents/sceneview/references/recipes.md'), 'utf8'),
      initialRef,
      'check mode must not modify files',
    );

    const writeResult = syncRecipesIndex({ repoRoot: root, check: false });
    assert.deepEqual(
      writeResult.recipes.map((r) => r.id),
      ['a-first', 'z-last'],
    );
    assert.deepEqual(writeResult.updated, [
      'agents/sceneview/references/recipes.md',
      'llms.txt',
    ]);

    const checkAfter = syncRecipesIndex({ repoRoot: root, check: true });
    assert.deepEqual(checkAfter.drifted, []);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
