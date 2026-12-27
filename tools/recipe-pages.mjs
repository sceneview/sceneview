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
import { DETAIL_DIAGRAMS, THUMB_DIAGRAMS } from './recipe-diagrams.mjs';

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

const IMG_BASE = '/docs/assets/images';

/**
 * Curated visual preview metadata per generated recipe id.
 * Every photo asset is a verified Android / Studio WebP capture; diagram entries
 * use crisp theme-adaptive SVGs from tools/recipe-diagrams.mjs instead of fake screenshots.
 */
const RECIPE_MEDIA = {
  'model-viewer': {
    group: '3D Models & Stage',
    cardTitle: 'Model Viewer',
    cardIntent: 'Orbit & auto-fit a GLB model',
    card: { light: `${IMG_BASE}/nodes/model-node-light.webp`, dark: `${IMG_BASE}/nodes/model-node-dark.webp`, w: 480, h: 384, alt: '3D statue model centered in studio lighting with SceneView ModelNode' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/model-viewer-android-light.webp`, dark: `${IMG_BASE}/recipes/model-viewer-android-dark.webp`, w: 540, h: 1200, alt: 'Statue glTF model rendered in the Android Model Viewer demo in light and dark themes', caption: 'Live Android Model Viewer demo in light and dark studio presets (the recipe snippet below loads ToyCar.glb).' },
  },
  'animated-model': {
    group: '3D Models & Stage',
    cardTitle: 'Animated Model',
    cardIntent: 'Play, loop, and scrub glTF clips',
    card: { cover: true, light: `${IMG_BASE}/recipes/animated-fox-card-light.webp`, dark: `${IMG_BASE}/recipes/animated-fox-card-dark.webp`, w: 480, h: 360, alt: 'Khronos Fox running mid-stride on a studio grid' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/animated-fox-light.webp`, dark: `${IMG_BASE}/recipes/animated-fox-dark.webp`, w: 320, h: 714, alt: 'Khronos Fox glTF skeletal animation with Run timeline slider on Android', caption: 'Skeletal glTF animation playback with live clip selection and timeline scrubbing in light and dark themes.' },
  },
  'multi-model': {
    group: '3D Models & Stage',
    cardTitle: 'Multi-Model Scene',
    cardIntent: 'Place several GLBs on one stage',
    card: { cover: true, light: `${IMG_BASE}/recipes/multi-model-studio-light.webp`, dark: `${IMG_BASE}/recipes/multi-model-studio-dark.webp`, w: 1200, h: 900, alt: 'Four independent GLB products arranged together in one SceneView stage' },
    hero: { layout: 'wide', light: `${IMG_BASE}/recipes/multi-model-studio-light.webp`, dark: `${IMG_BASE}/recipes/multi-model-studio-dark.webp`, w: 1200, h: 900, alt: 'Multiple GLB products rendered on a shared light and dark studio stage', caption: 'Independent ModelNode instances sharing one Filament lighting environment and camera rig.' },
  },
  'procedural-geometry': {
    group: '3D Models & Stage',
    cardTitle: 'Procedural Geometry',
    cardIntent: 'Cube, sphere, cone, cylinder & torus',
    card: { light: `${IMG_BASE}/recipes/geometry-primitives-light.webp`, dark: `${IMG_BASE}/recipes/geometry-primitives-dark.webp`, w: 800, h: 640, alt: 'Seven built-in SceneView geometry primitives on a studio backdrop' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/geometry-android-dark.webp`, w: 540, h: 1152, alt: 'All seven Geometry Primitives rendered live on Android with shape filter pills', caption: 'All seven built-in primitives (Cube, Sphere, Cylinder, Cone, Torus, Capsule, Plane) sharing PBR materials.' },
  },
  'physics': {
    group: '3D Models & Stage',
    cardTitle: 'Physics Simulation',
    cardIntent: 'Gravity, collisions & frame updates',
    card: { cover: true, light: `${IMG_BASE}/recipes/physics-balls-card-light.webp`, dark: `${IMG_BASE}/recipes/physics-balls-card-dark.webp`, w: 480, h: 360, alt: 'Rubber, chrome, brass, and glass spheres rolling on a tiltable wooden tray' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/physics-balls-light.webp`, dark: `${IMG_BASE}/recipes/physics-balls-dark.webp`, w: 540, h: 1200, alt: 'Rolling balls physics demo on Android with material pills and Burst or Tilt controls', caption: 'Real-time gravity and collisions driven inside onAnimationFrame using Rubber, Chrome, Brass, and Glass materials.' },
  },
  'product-configurator': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Product Configurator',
    cardIntent: 'Live color, metalness & roughness swatches',
    card: { light: `${IMG_BASE}/recipes/product-configurator-watch-card-light.webp`, dark: `${IMG_BASE}/recipes/product-configurator-watch-card-dark.webp`, w: 480, h: 384, alt: 'Chronograph Watch configured with blue anodized accents in studio lighting' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/product-configurator-android-light.webp`, dark: `${IMG_BASE}/recipes/product-configurator-android-dark.webp`, w: 540, h: 1200, alt: 'ChronographWatch.glb inside the Android Product Configurator demo with Case and Brushed Titanium material swatches', caption: 'ChronographWatch.glb configured in real time via per-part material swatches, metallic finishes, and glTF editions.' },
  },
  'product-page': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Product Page',
    cardIntent: 'E-commerce 3D hero + AR CTA + variants',
    card: { light: `${IMG_BASE}/recipes/product-page-card-light.webp`, dark: `${IMG_BASE}/recipes/product-page-card-dark.webp`, w: 480, h: 360, alt: '3D sneaker product hero rendered with studio shadow in light and dark theme' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/product-page-light.webp`, dark: `${IMG_BASE}/recipes/product-page-dark.webp`, w: 420, h: 933, alt: 'Android Product page demo showing Materials Variants Shoe with color swatches and dimensions toggle', caption: 'E-commerce product detail layout pairing an interactive 360° viewer with glTF variant chips and real dimensions.' },
  },
  'model-parts': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Tap a Part of a Model',
    cardIntent: 'Tap individual sub-meshes with onPartTap',
    card: { light: `${IMG_BASE}/recipes/picking-totem-light.webp`, dark: `${IMG_BASE}/recipes/picking-totem-dark.webp`, w: 800, h: 640, alt: 'Sculptural Atelier Totem with individually pickable cobalt arch and terracotta parts' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/picking-totem-phone-light.webp`, w: 540, h: 1152, alt: 'Select objects Android demo highlighting tapped Atelier Totem Cobalt arch part', caption: 'Sub-mesh part picking on Android (Atelier Totem demo); the Kotlin sample below applies onPartTap to SheenChair.glb.' },
  },
  'editable-model': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Editable Model',
    cardIntent: 'Drag, pinch to scale & two-finger twist',
    card: { cover: true, light: `${IMG_BASE}/recipes/camera-gestures-card-light.webp`, dark: `${IMG_BASE}/recipes/camera-gestures-card-dark.webp`, w: 480, h: 360, alt: 'Living-room furniture set under interactive camera and object gesture controls' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/camera-gestures-light.webp`, dark: `${IMG_BASE}/recipes/camera-gestures-dark.webp`, w: 540, h: 1170, alt: 'Camera and object controls screen on Android showing Sofa with Move mode and preset viewpoints', caption: 'Object transform gestures and camera preset framing captured from the Camera & Gestures demo.' },
  },
  'text-labels': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: '3D Text Labels',
    cardIntent: 'Floating ViewNode cards & billboards',
    card: { cover: true, light: `${IMG_BASE}/recipes/twod-in-3d-card-light.webp`, w: 480, h: 360, alt: 'Floating ImageNode, VideoNode, and interactive labels in a 3D Compose scene' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/twod-in-3d-light.webp`, w: 540, h: 1152, alt: '2D in 3D demo screen combining 2D Compose surfaces, cards, and interactive rocket model', caption: 'Billboarded Compose cards and 2D surfaces projected in 3D space above an interactive model.' },
  },
  'environment-lighting': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Environment Lighting',
    cardIntent: '360° HDR skybox + image-based reflections',
    card: { cover: true, light: `${IMG_BASE}/recipes/lighting-panorama-card.webp`, w: 480, h: 360, alt: 'Lantern model illuminated by a 360-degree outdoor panorama HDR environment' },
    hero: { layout: 'wide', light: `${IMG_BASE}/recipes/lighting-panorama.webp`, w: 960, h: 540, alt: '3D Lantern standing inside an outdoor 360-degree HDR environment with cast sun shadow', caption: '360° environment lighting and aligned directional sunlight grounding the model in outdoor reflections.' },
  },
  'contact-shadow': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Contact Shadow',
    cardIntent: 'Procedural soft AO on floors & walls',
    card: { cover: true, light: `${IMG_BASE}/nodes/contact-shadow-wall-light.webp`, dark: `${IMG_BASE}/nodes/contact-shadow-wall-dark.webp`, w: 688, h: 520, alt: 'Wall clock with procedural ContactShadow on the left compared with an unshadowed clock on the right' },
    hero: { layout: 'wide', light: `${IMG_BASE}/nodes/contact-shadow-wall-light.webp`, dark: `${IMG_BASE}/nodes/contact-shadow-wall-dark.webp`, w: 688, h: 520, alt: 'Wall clock with procedural ContactShadow enabled vs disabled', caption: 'Procedural ContactShadow on a vertical wall (left) vs no shadow (right) — works without custom shaders or directional lights.' },
  },
  'ground-shadow-catcher': {
    group: 'Interaction, Lighting & Commerce',
    cardTitle: 'Ground Shadow Catcher',
    cardIntent: 'Invisible floor receiving directional sun shadow',
    card: { light: `${IMG_BASE}/guides/chair-studio-light.webp`, dark: `${IMG_BASE}/guides/chair-studio-dark.webp`, w: 800, h: 450, alt: 'Armchair casting a soft directional ground shadow onto an invisible shadow catcher' },
    hero: { layout: 'wide', light: `${IMG_BASE}/guides/chair-studio-light.webp`, dark: `${IMG_BASE}/guides/chair-studio-dark.webp`, w: 800, h: 450, alt: 'Armchair casting directional shadow onto a transparent studio ground catcher', caption: 'Soft directional light casting onto an invisible shadow-catcher floor plane (demonstrated with SheenChair).' },
  },
  'ar-tap-to-place': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'AR Placement',
    cardIntent: 'Automatic plane reticle & tap-to-anchor',
    card: { cover: true, light: `${IMG_BASE}/recipes/ar-tap-to-place-card.webp`, w: 480, h: 360, alt: 'True-size Air Jordan sneaker placed on an indoor wood floor via AR hit-testing' },
    hero: { layout: 'wide', light: `${IMG_BASE}/recipes/ar-tap-to-place-ready-placed.webp`, w: 1000, h: 1111, alt: 'AR Placement flow from Getting ready floor scan on the left to anchored sneaker on the right', caption: 'AR plane coaching ("Getting ready") transitioning to an anchored true-scale model with Recenter active.' },
  },
  'ar-wall-placement': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'AR Wall Placement',
    cardIntent: 'Detect vertical walls & hang framed art',
    card: { cover: true, light: `${IMG_BASE}/recipes/ar-planes-room-card.webp`, w: 480, h: 384, alt: 'ARCore plane detection showing horizontal floor dots and dashed vertical wall contours' },
    hero: { layout: 'wide', light: `${IMG_BASE}/recipes/ar-planes-room.webp`, w: 800, h: 640, alt: 'Room scan showing both floor dots and vertical wall plane contours', caption: 'ARCore plane classification detecting horizontal floor surfaces (dots) and vertical walls (dashed contours).' },
  },
  'ar-without-arcore': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'AR Without ARCore',
    cardIntent: 'Check ARCore availability & fall back to 3D',
    card: { cover: true, light: `${IMG_BASE}/recipes/ar-fallback-3d-card-light.webp`, dark: `${IMG_BASE}/recipes/ar-fallback-3d-card-dark.webp`, w: 480, h: 360, alt: 'Model chooser showing 3D Lantern stage when ARCore is unavailable' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/ar-fallback-3d-light.webp`, dark: `${IMG_BASE}/recipes/ar-fallback-3d-dark.webp`, w: 500, h: 1111, alt: 'Android screen falling back to interactive 3D Lantern preview with AR unsupported notice', caption: 'Graceful non-AR fallback: interactive 3D preview stays live while "Place in AR" disables with an availability note.' },
  },
  'point-and-ask': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'Point & Ask',
    cardIntent: 'On-device AI explanation anchored in AR',
    card: { cover: true, light: `${IMG_BASE}/recipes/point-and-ask-card.webp`, w: 480, h: 360, alt: 'Point and Ask AR spatial answer callout hovering beside furniture in a room' },
    hero: { layout: 'split', light: `${IMG_BASE}/recipes/point-and-ask-ar.webp`, w: 540, h: 1200, alt: 'Ask in AR demo answering "How far is that wall?" with spatial arrow and 2.5 m distance bubble', caption: 'AR spatial question-and-answer overlay pairing camera distance estimation with an anchored room callout.' },
  },
  'ar-face': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'AR Face Filter',
    cardIntent: 'Front-camera 468-point mesh & nose anchors',
    card: { diagram: 'ar-face' },
    hero: { diagram: 'ar-face', caption: 'ARCore front-camera face tracking attaches nodes directly to nose tip, forehead, and 468 mesh vertices.' },
  },
  'camera-exposure': {
    group: 'AR, Camera & Device Support',
    cardTitle: 'AR Camera Exposure',
    cardIntent: 'Tune aperture, shutter speed & ISO to match EV',
    card: { diagram: 'camera-exposure' },
    hero: { diagram: 'camera-exposure', caption: 'Filament physical exposure matches CG model luminance to bright outdoor or dim indoor AR camera feeds.' },
  },
};

function renderImgTag(media, eager = false) {
  const eagerAttr = eager ? '' : ' loading="lazy"';
  const attrs = `width="${media.w}" height="${media.h}"`;
  if (media.dark) {
    // Hidden theme twins stay lazy so inactive CSS `display: none` assets do not fetch on initial paint.
    return [
      `    <img class="sv-theme-light" src="${media.light}" ${attrs}${eagerAttr} decoding="async" alt="${media.alt}">`,
      `    <img class="sv-theme-dark" src="${media.dark}" ${attrs} loading="lazy" decoding="async" alt="${media.alt}">`,
    ].join('\n');
  }
  return `    <img src="${media.light}" ${attrs}${eagerAttr} decoding="async" alt="${media.alt}">`;
}

function renderRecipeCard(recipe, idx) {
  const meta = RECIPE_MEDIA[recipe.id];
  const eager = idx < 3;
  const href = `/docs/recipes/${recipe.id}/`;
  const title = meta?.cardTitle ?? navLabel(recipe.title);
  const intent = meta?.cardIntent ?? sentence(recipe.intent).replace(/\.$/, '');
  if (!meta?.card) {
    return [
      `<a class="sv-gallery-card sv-gallery-card--text" href="${href}">`,
      `  <span class="sv-gallery-card__intent">${intent}</span>`,
      `  <span class="sv-gallery-card__node">${title}</span>`,
      `  <span class="sv-gallery-card__note">Kotlin sample · Ready to copy</span>`,
      `</a>`,
    ].join('\n');
  }
  const c = meta.card;
  const thumbClass = c.cover ? 'sv-gallery-card__thumb sv-gallery-card__thumb--cover' : 'sv-gallery-card__thumb';
  const inner = c.diagram ? `    ${THUMB_DIAGRAMS[c.diagram]}` : renderImgTag(c, eager);
  return [
    `<a class="sv-gallery-card" href="${href}">`,
    `  <span class="${thumbClass}">`,
    inner,
    `  </span>`,
    `  <span class="sv-gallery-card__intent">${intent}</span>`,
    `  <span class="sv-gallery-card__node">${title}</span>`,
    `</a>`,
  ].join('\n');
}

function renderRecipesGallery(generated) {
  const groups = ['3D Models & Stage', 'Interaction, Lighting & Commerce', 'AR, Camera & Device Support'];
  const byId = new Map(generated.map((r) => [r.id, r]));
  const rendered = new Set();
  const lines = [''];
  let idx = 0;

  for (const group of groups) {
    const items = Object.entries(RECIPE_MEDIA)
      .filter(([, meta]) => meta.group === group)
      .map(([id]) => byId.get(id))
      .filter(Boolean);
    if (!items.length) continue;
    lines.push(`<p class="sv-gallery-heading">${group}</p>`, '', '<div class="sv-gallery-grid">', '');
    for (const r of items) {
      rendered.add(r.id);
      lines.push(renderRecipeCard(r, idx++), '');
    }
    lines.push('</div>', '');
  }

  const remaining = generated.filter((r) => !rendered.has(r.id));
  if (remaining.length) {
    lines.push('<p class="sv-gallery-heading">More recipes</p>', '', '<div class="sv-gallery-grid">', '');
    for (const r of remaining) lines.push(renderRecipeCard(r, idx++), '');
    lines.push('</div>', '');
  }
  return lines;
}

function renderRecipeLead(recipe, artifact, demo) {
  const media = RECIPE_MEDIA[recipe.id]?.hero;
  const intro = [
    sentence(recipe.intent),
    '',
    `Add \`implementation("io.github.sceneview:${artifact}:{{ sceneview_version }}")\` to your app, then paste the Kotlin file below.${demo}`,
    '',
    '!!! example "Prompt for a coding agent"',
    `    ${recipe.prompt}`,
  ];
  if (!media) return intro.join('\n');

  if (media.diagram) {
    return [
      ...intro,
      '',
      '<div class="sv-diagram-box">',
      DETAIL_DIAGRAMS[media.diagram],
      `<p class="sv-shot-cap">${media.caption}</p>`,
      '</div>',
    ].join('\n');
  }

  if (media.layout === 'wide') {
    return [
      ...intro,
      '',
      '<figure class="sv-recipe-lead__media sv-recipe-lead__media--wide">',
      renderImgTag(media, true),
      `<figcaption class="sv-shot-cap">${media.caption}</figcaption>`,
      '</figure>',
    ].join('\n');
  }

  return [
    '<div class="sv-recipe-lead" markdown="1">',
    '<div class="sv-recipe-lead__meta" markdown="1">',
    ...intro,
    '</div>',
    '<figure class="sv-recipe-lead__media">',
    renderImgTag(media, true),
    `<figcaption class="sv-shot-cap">${media.caption}</figcaption>`,
    '</figure>',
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
