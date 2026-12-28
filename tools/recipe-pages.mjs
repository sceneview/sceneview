/**
 * Generate the recipe pages of sceneview.dev/docs/recipes/ from
 * `samples/recipes/*.md`, the single source of the copyable samples.
 *
 * Writes, through `tools/generate-recipes-index.mjs`:
 *   - docs/docs/recipes/<id>.md   one page per recipe
 *   - docs/docs/recipes.md        the cards of these pages, between markers
 *   - docs/docs/assets/images/recipes/{diagram,icon}-*.svg   their drawings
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

import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { posix, resolve } from 'node:path';
import { IMAGES_DIR, renderDiagrams } from './recipe-diagrams.mjs';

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

const IMAGES = 'assets/images';
const DRAWINGS = renderDiagrams();

/**
 * The picture of each recipe, on its card and on its page.
 *
 * `image` is a capture of the recipe's own Kotlin file running on Android, unless `caption` says
 * otherwise: never the picture of another screen. `dark` tells that a `-dark` twin exists.
 * `icon` says what the drawing on the card of the recipe is, `diagram` the one on its page: both come
 * from tools/recipe-diagrams.mjs. A recipe without an entry gets a card and a page without a picture.
 */
export const RECIPE_MEDIA = {
  'model-viewer': {
    group: '3D models', file: 'recipes/model-viewer.webp', dark: true, w: 640, h: 480,
    alt: 'A toy car on a red velvet cloth, standing on a plain studio background',
    caption: 'A `ToyCar.glb` in `SceneStage.Studio`.',
  },
  'multi-model': {
    group: '3D models', file: 'recipes/multi-model.webp', dark: false, w: 640, h: 480,
    alt: 'An orange chair, a wooden desk and a floor lamp side by side in one scene',
    caption: 'Three GLB files in one `SceneView`.',
  },
  'animated-model': {
    group: '3D models', file: 'recipes/animated-model.webp', dark: false, w: 640, h: 825,
    alt: 'A low-poly fox seen from the front while it walks, above a Pause button',
    caption: 'The fox plays its walk clip until you tap Pause.',
  },
  'procedural-geometry': {
    group: '3D models', file: 'recipes/procedural-geometry.webp', dark: false, w: 640, h: 481,
    alt: 'A cylinder, a cube and a sphere in the same blue-gray, with their shadows on a light floor',
    caption: 'Three shapes and a floor, with no model file.',
  },
  'text-labels': {
    group: '3D models', file: 'recipes/text-labels.webp', dark: false, w: 640, h: 480,
    alt: 'The word SceneView in cyan italics above the words Hello 3D in white, on black',
    caption: 'Two `TextNode` labels that face the camera.',
  },
  'physics': {
    group: '3D models', file: 'recipes/physics.webp', dark: false, w: 640, h: 480,
    alt: 'Red balls bouncing on a gray floor',
    caption: 'Each tap drops one more ball.',
  },
  'product-page': {
    group: 'Interaction and lighting', file: 'recipes/product-page.webp', dark: true, w: 640, h: 757,
    alt: 'An orange lounge chair in 3D above its name, a sentence and a View in your space button',
    caption: 'The 3D hero turns as the page scrolls.',
  },
  'product-configurator': {
    group: 'Interaction and lighting', file: 'recipes/product-configurator.webp', dark: false, w: 640, h: 885,
    alt: 'A gold and black watch whose face is now blue, above buttons that change its colors',
    caption: 'After a tap on the watch face, then on Cobalt.',
  },
  'hotspots': { group: 'Interaction and lighting' },
  'model-parts': {
    group: 'Interaction and lighting', file: 'recipes/model-parts.webp', dark: true, w: 640, h: 480,
    alt: 'A chair whose fabric has turned blue while its wood keeps its color',
    caption: 'The fabric after a tap, tinted blue. The wood keeps its color.',
  },
  'two-d-in-three-d': {
    group: 'Interaction and lighting', file: 'nodes/view-node.webp', dark: true, w: 560, h: 420,
    alt: 'A Compose card with a Tap me button above spheres and cubes',
    caption: 'A button on a `ViewNode` above 3D shapes. The example below changes the finish of one sphere.',
  },
  'editable-model': {
    group: 'Interaction and lighting', file: 'recipes/editable-model.webp', dark: false, w: 640, h: 480,
    alt: 'An orange chair being turned, with a ring around its legs and a badge that reads minus 29 degrees',
    caption: 'During a two-finger twist, with the opt-in feedback shown at the end of this page.',
  },
  'environment-lighting': {
    group: 'Interaction and lighting', file: 'recipes/environment-lighting.webp', dark: false, w: 640, h: 480,
    alt: 'A toy car on a red cloth in front of a garden photo',
    caption: 'A garden photo used as the sky and the light.',
  },
  'ground-shadow-catcher': {
    group: 'Interaction and lighting', file: 'recipes/ground-shadow-catcher.webp', dark: false, w: 640, h: 480,
    alt: 'A brown motorcycle helmet on a white page, with only its shadow under it',
    caption: 'Compose draws the white page. The floor shows nothing but the shadow.',
  },
  'contact-shadow': {
    group: 'Interaction and lighting', file: 'nodes/contact-shadow-wall.webp', dark: true, w: 600, h: 433,
    alt: 'Two wall clocks: the left one has a soft shadow on the wall, the right one has none',
    caption: 'From the Contact Shadow demo of the Android app: with `ContactShadow` on the left, without it on the right.',
  },
  // Filmed with the code of ar-furniture-placement-compose.md: the same calls and model, resizing off.
  'ar-tap-to-place': {
    group: 'AR', file: 'recipes/ar-tap-to-place.webp', dark: false, w: 640, h: 640,
    alt: 'An orange chair on the wood floor of a real room, seen through an AR camera',
    caption: 'The chair on the floor of a real room, placed without a tap.',
  },
  'ar-without-arcore': {
    group: 'AR', file: 'recipes/ar-without-arcore.webp', dark: true, w: 640, h: 480,
    alt: 'An orange chair in 3D on a plain studio background',
    caption: 'What a phone without ARCore shows.',
  },
  // A frame of the demo's Room surfaces screen, replayed from its bundled recording.
  'ar-plane-node': {
    group: 'AR', file: 'recipes/ar-plane-node.webp', dark: false, w: 640, h: 604,
    alt: 'A street lamp on the wood floor of a real room, with a blue outline around the floor and a label that gives its size',
    caption: 'From the Room surfaces screen of the Android app: the outline grows as ARCore sees more of the floor.',
  },
  'ar-wall-placement': {
    group: 'AR',
    icon: 'Drawing of a framed picture on a wall',
    diagram: 'Front view of the framed picture: 0.5 m wide with a 2 cm border, its origin at the bottom center of the back, +Y up and +Z toward the room',
  },
  'point-and-ask': {
    group: 'AR',
    icon: 'Drawing of a camera view with an answer under it',
    diagram: 'The user taps, the camera frame becomes a bitmap, Gemini Nano answers on the device, and a Compose card shows the answer',
  },
  'ar-face': {
    group: 'AR',
    icon: 'Drawing of a face covered by a mesh',
    diagram: 'Open the front camera, track each face with MESH3D, then draw the mask with AugmentedFaceNode',
  },
  // Three copies of the last image of the bundled recording, the slider at -1, 0 and +1.
  'camera-exposure': {
    group: 'AR', file: 'recipes/camera-exposure.webp', dark: false, w: 1280, h: 477, wide: true,
    alt: 'The same orange chair in the same room three times: darker, as placed, then brighter, while the room looks the same',
    caption: 'One stop down, no change, one stop up: the chair changes, the room does not.',
  },
};

const GROUPS = ['3D models', 'Interaction and lighting', 'AR'];

/** One Markdown image, or two when the picture has a dark twin; `up` leads to docs/docs/. */
function picture({ file, dark, w, h, alt }, up, attributes = '') {
  const image = (suffix, theme) => `![${alt}](${up}${IMAGES}/${file.replace(/(\.\w+)$/, `${suffix}$1`)}){ ${theme}width=${w} height=${h}${attributes} }`;
  return dark ? image('-light', '.sv-theme-light ') + image('-dark', '.sv-theme-dark ') : image('', '');
}

function renderRecipeCard(recipe) {
  const media = RECIPE_MEDIA[recipe.id];
  const thumbnail = media?.icon ? { file: `recipes/icon-${recipe.id}.svg`, w: 320, h: 240, alt: media.icon } : media;
  const image = thumbnail?.file ? `${picture(thumbnail, '', ' loading=lazy')} ` : '';
  return `- [${image}**${navLabel(recipe.title)}**](recipes/${recipe.id}.md) ${sentence(recipe.intent)}`;
}

function renderRecipesGallery(generated) {
  const order = Object.keys(RECIPE_MEDIA);
  const rank = ({ id }) => (order.includes(id) ? order.indexOf(id) : order.length);
  const sorted = [...generated].sort((a, b) => rank(a) - rank(b));
  const lines = [''];
  for (const group of [...GROUPS, undefined]) {
    const cards = sorted.filter(({ id }) => RECIPE_MEDIA[id]?.group === group).map(renderRecipeCard);
    if (cards.length) lines.push(group ?? 'More recipes', '{ .sv-gallery-heading }', '', '<div class="sv-recipe-cards" markdown="1">', '', ...cards, '', '</div>', '');
  }
  return lines;
}

function renderRecipeLead(recipe, artifact, demo) {
  const media = RECIPE_MEDIA[recipe.id];
  const intro = [
    sentence(recipe.intent),
    '',
    `Add \`implementation("io.github.sceneview:${artifact}:{{ sceneview_version }}")\` to your app, then paste the Kotlin file below.${demo}`,
    '',
    '!!! example "Prompt for a coding agent"',
    `    ${recipe.prompt}`,
  ];
  if (!media?.file && !media?.diagram) return intro.join('\n');
  const caption = media.caption ? ['', media.caption, '{ .sv-shot-cap }'] : [];
  if (media.diagram) {
    const [, w, h] = DRAWINGS.get(`diagram-${recipe.id}-light.svg`).match(/width="(\d+)" height="(\d+)"/);
    const drawing = { file: `recipes/diagram-${recipe.id}.svg`, dark: true, w, h, alt: media.diagram };
    return [...intro, '', picture(drawing, '../'), '{ .sv-diagram }', ...caption].join('\n');
  }
  if (media.wide) return [...intro, '', picture(media, '../'), '{ .sv-shot-wide }', ...caption].join('\n');
  return [
    '<div class="sv-recipe-lead" markdown="1">',
    '<div class="sv-recipe-lead__meta" markdown="1">',
    '',
    ...intro,
    '',
    '</div>',
    '<div class="sv-recipe-lead__media" markdown="1">',
    '',
    picture(media, '../'),
    ...caption,
    '',
    '</div>',
    '</div>',
  ].join('\n');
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

${renderRecipeLead(recipe, artifact, demo)}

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
    replaceBlock(
      read('docs/docs/recipes.md'),
      'recipe-pages',
      ['<!-- ', ' -->'],
      renderRecipesGallery(generated),
      'docs/docs/recipes.md',
    ),
  );
  wanted.set(
    'docs/mkdocs.yml',
    replaceBlock(read('docs/mkdocs.yml'), 'recipe-pages', ['# ', ''],
      generated.map((r) => `- ${JSON.stringify(navLabel(r.title))}: recipes/${r.id}.md`), 'docs/mkdocs.yml'),
  );

  for (const [name, svg] of DRAWINGS) wanted.set(`${IMAGES_DIR}/${name}`, svg);

  const drifted = [];
  for (const [file, next] of wanted) {
    if (existsSync(resolve(repoRoot, file)) && read(file) === next) continue;
    drifted.push(file);
    if (check) continue;
    mkdirSync(resolve(repoRoot, posix.dirname(file)), { recursive: true });
    writeFileSync(resolve(repoRoot, file), next, 'utf8');
  }
  // A drawing that tools/recipe-diagrams.mjs no longer makes.
  for (const name of existsSync(resolve(repoRoot, IMAGES_DIR)) ? readdirSync(resolve(repoRoot, IMAGES_DIR)).sort() : []) {
    const file = `${IMAGES_DIR}/${name}`;
    if (!/^(?:diagram|icon)-.*\.svg$/.test(name) || wanted.has(file)) continue;
    drifted.push(file);
    if (!check) rmSync(resolve(repoRoot, file));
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
