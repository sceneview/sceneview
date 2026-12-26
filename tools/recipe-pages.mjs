/**
 * Generate the recipe pages of sceneview.dev/docs/recipes/ from
 * `samples/recipes/*.md`, the single source of the copyable samples.
 *
 * Writes, through `tools/generate-recipes-index.mjs`:
 *   - docs/docs/recipes/<id>.md   one page per recipe
 *   - docs/docs/recipes.md        the table of these pages, between markers
 *   - docs/mkdocs.yml             their sidebar entries, between markers
 *
 * A generated page carries `recipe: samples/recipes/<id>.md` in its front
 * matter. The other pages of docs/docs/recipes/ are written by hand and are
 * never touched.
 *
 * The site covers the maintained platforms only: the Apple sections and table
 * columns of a recipe stay in the repository (end of life since 4.68.0).
 *
 * Pure Node, zero dependencies.
 */

import { existsSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { posix, resolve } from 'node:path';

export const PAGES_DIR = 'docs/docs/recipes';
export const APP_RECIPES = 'samples/android-demo/src/main/resources/demo_recipes.json';
export const FRAGMENTS_DIR = 'samples/android-demo/src/main/java/io/github/sceneview/demo/fragments';
/** Opens a demo of the Android app from its id, and knows the demo's title. */
const OPEN_PAGE = 'website-static/open/index.html';
const BLOB = 'https://github.com/sceneview/sceneview/blob/main';

/** Recipes that a hand-written page of the site already covers: linked to, not generated. */
export const HANDWRITTEN = { 'blender-to-sceneview': 'blender-pipeline' };

/** First line of a generated page; tools/extract-doc-snippets.js reads it too. */
const GENERATED = '# Generated from';

const RETIRED_HEADING = /^(?:iOS|macOS|visionOS|Apple|Swift)\b/;
const RETIRED = /\b(?:iOS|macOS|visionOS|Swift|SwiftUI|SceneViewSwift|RealityKit|ARKit|Apple|Xcode|iPhone|iPad|Vision Pro|USDZ)\b|\.usdz\b|```swift/;

/** Calls `visit(line, inFence)` for each line; a null result drops the line. */
function mapLines(markdown, visit) {
  let fence = null;
  const out = [];
  for (const line of markdown.split('\n')) {
    const mark = line.match(/^\s*(`{3,}|~{3,})/)?.[1];
    const inFence = fence !== null || mark !== undefined;
    if (mark && fence === null) fence = mark;
    else if (mark && mark.startsWith(fence)) fence = null;
    const next = visit(line, inFence);
    if (next !== null) out.push(next);
  }
  return out.join('\n');
}

/** Drops each section on a retired platform, with its sub-sections. */
export function dropRetiredSections(markdown) {
  let droppedLevel = 0;
  return mapLines(markdown, (line, inFence) => {
    const heading = inFence ? null : line.match(/^(#{2,6})\s+(.*)$/);
    if (heading && (!droppedLevel || heading[1].length <= droppedLevel)) {
      droppedLevel = RETIRED_HEADING.test(heading[2]) ? heading[1].length : 0;
    }
    return droppedLevel ? null : line;
  });
}

/** Cells of a table row. A `|` inside a code span or after a backslash is text. */
export function tableCells(row) {
  const cells = [''];
  let code = false;
  const text = row.trim().replace(/^\|/, '').replace(/\|$/, '');
  for (let i = 0; i < text.length; i++) {
    if (text[i] === '\\' && text[i + 1] === '|') {
      cells[cells.length - 1] += '\\|';
      i++;
    } else if (text[i] === '|' && !code) {
      cells.push('');
    } else {
      if (text[i] === '`') code = !code;
      cells[cells.length - 1] += text[i];
    }
  }
  return cells.map((cell) => cell.trim());
}

/** Drops the columns of a table whose header names a retired platform. */
export function dropRetiredColumns(markdown) {
  let dropped = null;
  return mapLines(markdown, (line, inFence) => {
    if (inFence || !line.startsWith('|')) {
      dropped = null;
      return line;
    }
    const cells = tableCells(line);
    dropped ??= cells.flatMap((cell, i) => (RETIRED_HEADING.test(cell) ? [i] : []));
    if (dropped.length === 0) return line;
    return `| ${cells.filter((_, i) => !dropped.includes(i)).join(' | ')} |`;
  });
}

/** Only inline links without a title are rewritten: any other relative link would break on the site. */
function checkLinks(line) {
  if (/!\[[^\]]*\]\((?!https?:)|\]\((?!https?:|#)[^)\s]+\s|^\s*\[[^\]]+\]:\s+(?!https?:)/.test(line)) {
    throw new Error(`A recipe links as [text](target) and uses absolute image URLs: "${line.trim()}"`);
  }
  return line;
}

/** Links work from the page's own folder: a recipe to its page, a repository file to GitHub. */
function rewriteLinks(markdown, ids) {
  return mapLines(markdown, (line, inFence) =>
    inFence
      ? line
      : checkLinks(line).replace(/\]\((?![a-z][\w+.-]*:|[/#])([^)\s#]+)(#[^)\s]*)?\)/g, (_, target, hash = '') => {
          const id = target.match(/^([\w-]+)\.md$/)?.[1];
          if (id && ids.includes(id)) return `](${HANDWRITTEN[id] ?? id}.md${hash})`;
          return `](${BLOB}/${posix.normalize(`samples/recipes/${target}`)}${hash})`;
        }),
  );
}

/** Current release numbers become the tokens that docs/hooks/markdown_pages.py resolves. */
function tokenizeVersions(markdown, { sceneview, filamentWeb }, file) {
  const pins = { 'sceneview-web': [sceneview, 'sceneview_version'], filament: [filamentWeb, 'filament_web_version'] };
  return markdown.replace(/\b(sceneview-web|filament)@([\w.-]+)/g, (_, name, version) => {
    const [current, token] = pins[name];
    if (version !== current) throw new Error(`${file} pins ${name}@${version}, the repository is at ${current}: update the recipe`);
    return `${name}@{{ ${token} }}`;
  });
}

/** "Contact Shadow (procedural, works on walls)" is "Contact Shadow" in the sidebar. */
export function navLabel(title) {
  return title.replace(/\s+\(.*\)$/, '').replace(/\s+—\s.*$/, '');
}

const sentence = (text) => (/[.!?]$/.test(text) ? text : `${text}.`);

/** What a search engine shows under the title. It cuts near 160 characters, so the version comes when it fits. */
export function metaDescription(intent) {
  const version = '{{ sceneview_version }}';
  const text = sentence(intent).replaceAll('`', '');
  const long = `${text} Jetpack Compose code for SceneView ${version}, imports included.`;
  return long.length - version.length + '4.84.0'.length <= 160 ? long : text;
}

/** The Kotlin file of a recipe, and the SceneView library it needs. */
function kotlinSample(markdown) {
  const code = markdown.match(/^```kotlin\n([\s\S]*?)^```/m)?.[1] ?? '';
  // plane_renderer*.filamat ship in arsceneview's assets.
  const artifact = /materials\/plane_renderer|^import io\.github\.sceneview\.ar\./m.test(code) ? 'arsceneview' : 'sceneview';
  return { code: code.trimEnd(), artifact };
}

/** What the Kotlin file needs beside SceneView: the `implementation(...)` lines of the Gradle block. */
function extraDependencies(markdown) {
  const gradle = [...markdown.matchAll(/^```gradle\n([\s\S]*?)^```/gm)].map(([, block]) => block).join('');
  return [...gradle.matchAll(/^\s*(implementation\(.+\))\s*$/gm)]
    .map(([, line]) => line)
    .filter((line) => !line.includes('io.github.sceneview:'));
}

/** Each demo of the Android app, with the recipe that its "Get the code" opens. */
export function readDemos(repoRoot) {
  const dir = resolve(repoRoot, FRAGMENTS_DIR);
  return readdirSync(dir).filter((name) => name.endsWith('Fragment.kt') && name !== 'DemoFragment.kt').map((name) => {
    const source = readFileSync(resolve(dir, name), 'utf8');
    const field = (key) => source.match(new RegExp(`^\\s*${key} = "([^"]+)",$`, 'm'))?.[1];
    if (!field('id')) throw new Error(`${name} declares no id`);
    if (!field('recipe') && /\brecipe\s*=/.test(source)) throw new Error(`${name}: write the link as recipe = "<id>",`);
    return { id: field('id'), recipe: field('recipe') };
  });
}

/** The recipes that the Android demo shows in its own code sheet: those of the demos with a link, one per mode at most. */
function renderAppRecipes(repoRoot, recipes, readRecipe) {
  const linked = new Set(readDemos(repoRoot).filter((demo) => demo.recipe).map((demo) => demo.id));
  const entries = recipes.filter(({ demo }) => linked.has(demo)).map(({ id, prompt }) => {
    const markdown = readRecipe(id).replace(/\r\n/g, '\n');
    const { code, artifact } = kotlinSample(markdown);
    if (!code) throw new Error(`samples/recipes/${id}.md is linked from a demo but has no Kotlin file`);
    return { slug: id, artifact, extraDependencies: extraDependencies(markdown), prompt, kotlinCode: code };
  });
  return `${JSON.stringify(entries, null, 2)}\n`;
}

export function renderRecipePage(recipe, markdown, { ids, versions, demoTitles }) {
  const source = markdown.replace(/\r\n/g, '\n');
  const start = source.match(/^\*\*Demo:\*\*.*$/m);
  if (!start || !recipe.intent || !recipe.prompt) {
    throw new Error(`samples/recipes/${recipe.id}.md needs Intent, Prompt and Demo lines, in this order`);
  }
  const header = source.slice(0, start.index).split('\n');
  const extra = header.find((line) => line.trim() && !/^(?:# |\*\*(?:Intent|Prompt):\*\* )/.test(line));
  if (extra) throw new Error(`samples/recipes/${recipe.id}.md: move this line below the Demo line: "${extra}"`);
  let body = source.slice(start.index + start[0].length).trim();
  body = dropRetiredColumns(dropRetiredSections(body));
  body = tokenizeVersions(rewriteLinks(body, ids), versions, `samples/recipes/${recipe.id}.md`).trim();

  const retired = body.split('\n').find((line) => RETIRED.test(line));
  if (retired) {
    throw new Error(
      `samples/recipes/${recipe.id}.md names a retired platform outside its own section or column: "${retired.trim()}"`,
    );
  }

  const { artifact } = kotlinSample(body);
  if (recipe.demo && !demoTitles[recipe.demo]) {
    throw new Error(`Demo \`${recipe.demo}\` of samples/recipes/${recipe.id}.md is missing from DEMO_TITLES in ${OPEN_PAGE}`);
  }
  const demo = recipe.demo
    ? ` To see it running, open [${demoTitles[recipe.demo]}](https://sceneview.dev/open/?demo=${recipe.demo}) in the Android demo app.`
    : '';

  return `---
${GENERATED} samples/recipes/${recipe.id}.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/${recipe.id}.md
title: ${JSON.stringify(recipe.title)}
description: ${JSON.stringify(metaDescription(recipe.intent))}
---

# ${recipe.title}

${sentence(recipe.intent)}

Add \`implementation("io.github.sceneview:${artifact}:{{ sceneview_version }}")\` to your app, then paste the Kotlin file below.${demo}

!!! example "Prompt for a coding agent"
    ${recipe.prompt}

${body}

---

[All recipes](../recipes.md) · [This recipe on GitHub](${recipe.url})
`;
}

function replaceBlock(content, name, comment, lines, file) {
  const [open, close] = comment;
  const start = `${open}${name}:start${close}`;
  const end = `${open}${name}:end${close}`;
  const from = content.indexOf(start);
  const to = content.indexOf(end);
  if (from < 0 || to < from || content.indexOf(start, from + 1) >= 0 || content.indexOf(end, to + 1) >= 0) {
    throw new Error(`${file} needs one ${start} … ${end} block`);
  }
  const indent = content.slice(content.lastIndexOf('\n', from) + 1, from);
  return `${content.slice(0, from + start.length)}\n${lines.map((l) => (l ? indent + l : '')).join('\n')}\n${indent}${content.slice(to)}`;
}

/** Writes the pages, or with `check` only lists what is out of date. */
export function syncRecipePages({ repoRoot, recipes, check = false }) {
  const read = (file) => readFileSync(resolve(repoRoot, file), 'utf8');
  const version = (file, pattern) => {
    const match = read(file).match(pattern);
    if (!match) throw new Error(`No version matches ${pattern} in ${file}`);
    return match[1];
  };
  const versions = {
    sceneview: version('gradle.properties', /^VERSION_NAME\s*=\s*(\S+)/m),
    filamentWeb: version('gradle/libs.versions.toml', /^filamentWeb\s*=\s*"([^"]+)"/m),
  };
  const titles = read(OPEN_PAGE).split('const DEMO_TITLES = {')[1]?.split('};')[0] ?? '';
  const demoTitles = Object.fromEntries([...titles.matchAll(/'([^']+)':\s*'([^']*)'/g)].map((m) => [m[1], m[2]]));
  const ids = recipes.map((recipe) => recipe.id);
  const generated = recipes.filter((recipe) => !HANDWRITTEN[recipe.id]);
  const isGenerated = (file) =>
    read(file).startsWith(`---\n${GENERATED}`) && read(file).includes(`\nrecipe: samples/recipes/${posix.basename(file)}\n`);

  const wanted = new Map();
  for (const recipe of generated) {
    const file = `${PAGES_DIR}/${recipe.id}.md`;
    if (existsSync(resolve(repoRoot, file)) && !isGenerated(file)) {
      throw new Error(`${file} is written by hand: rename the recipe, or list it in HANDWRITTEN`);
    }
    wanted.set(file, renderRecipePage(recipe, read(`samples/recipes/${recipe.id}.md`), { ids, versions, demoTitles }));
  }
  wanted.set(APP_RECIPES, renderAppRecipes(repoRoot, recipes, (id) => read(`samples/recipes/${id}.md`)));
  wanted.set(
    'docs/docs/recipes.md',
    replaceBlock(read('docs/docs/recipes.md'), 'recipe-pages', ['<!-- ', ' -->'], [
      '',
      '| Recipe | What it does |',
      '|---|---|',
      ...generated.map((r) => `| [${r.title}](recipes/${r.id}.md) | ${sentence(r.intent)} |`),
      '',
    ], 'docs/docs/recipes.md'),
  );
  wanted.set(
    'docs/mkdocs.yml',
    replaceBlock(read('docs/mkdocs.yml'), 'recipe-pages', ['# ', ''],
      generated.map((r) => `- ${JSON.stringify(navLabel(r.title))}: recipes/${r.id}.md`), 'docs/mkdocs.yml'),
  );

  const drifted = [];
  for (const [file, next] of wanted) {
    if (existsSync(resolve(repoRoot, file)) && read(file) === next) continue;
    drifted.push(file);
    if (!check) writeFileSync(resolve(repoRoot, file), next, 'utf8');
  }
  // The page of a recipe that no longer exists.
  for (const name of readdirSync(resolve(repoRoot, PAGES_DIR)).sort()) {
    const file = `${PAGES_DIR}/${name}`;
    if (!name.endsWith('.md') || wanted.has(file) || !isGenerated(file)) continue;
    drifted.push(file);
    if (!check) rmSync(resolve(repoRoot, file));
  }
  return { pages: generated.length, drifted };
}
