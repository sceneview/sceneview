/**
 * The drawings of sceneview.dev/docs/recipes/: SVG files written next to the photos by
 * `tools/generate-recipes-index.mjs`, which also fails on drift with `--check`.
 *
 *   diagram-<id>-light.svg, diagram-<id>-dark.svg   the diagram of a page, one file per theme
 *   icon-<id>.svg                                   the wordless thumbnail of a page without a photo
 *
 * An image cannot read the theme of the page around it, hence the two files. It cannot load the
 * fonts of the site either: the text uses system fonts, and `fit` refuses a line that a wider font
 * would push out of its box.
 *
 * Every name and number in a diagram comes from the page it illustrates. Change both together.
 *
 * Pure Node, zero dependencies.
 */

export const IMAGES_DIR = 'docs/docs/assets/images/recipes';

/** Values of website-static/assets/design-tokens.css. */
const THEMES = {
  light: { page: '#FFFFFF', surface: '#F1F3F5', line: '#D6DAE0', text: '#1A1A2E', dim: '#3D4654', accent: '#1346D1', warning: '#805400' },
  dark: { page: '#0D1117', surface: '#1B212D', line: '#46516A', text: '#F3F4F6', dim: '#A4ABB7', accent: '#7D9BFF', warning: '#F59E0B' },
};
const SANS = 'system-ui, -apple-system, Segoe UI, Roboto, sans-serif';
const MONO = 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace';

/** Narrow on purpose: a phone shows the whole width with the text still readable. */
const WIDTH = 460;
const PAD = 16;

const escape = (text) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');

/** Styles of a line of text: size, line height, and the widest average character of the font. */
const STYLES = {
  title: { size: 15, height: 21, em: 0.6, weight: 600, family: SANS, color: 'text' },
  code: { size: 12.5, height: 19, em: 0.62, weight: 400, family: MONO, color: 'accent' },
  note: { size: 13, height: 19, em: 0.54, weight: 400, family: SANS, color: 'dim' },
  alert: { size: 13, height: 19, em: 0.54, weight: 600, family: SANS, color: 'warning' },
};

function fit(text, style, room) {
  const width = text.length * STYLES[style].size * STYLES[style].em;
  if (width > room) throw new Error(`recipe-diagrams: "${text}" needs ${Math.ceil(width)} px, the box has ${room}`);
}

function text(value, style, x, y, theme, { anchor = 'start', color } = {}) {
  const { size, weight, family, color: usual } = STYLES[style];
  return `<text x="${x}" y="${y}" font-family="${family}" font-size="${size}" font-weight="${weight}" fill="${theme[color ?? usual]}" text-anchor="${anchor}">${escape(value)}</text>`;
}

const arrowHead = (x, y, theme) => `<path d="M${x - 5} ${y - 7}L${x} ${y}L${x + 5} ${y - 7}" fill="none" stroke="${theme.dim}" stroke-width="1.6"/>`;

/** `lines` is a list of [style, text]. Returns the drawing and its height. */
function box(lines, x, y, width, theme, { strong = false } = {}) {
  const height = lines.reduce((sum, [style]) => sum + STYLES[style].height, 0) + 20;
  const out = [`<rect x="${x}" y="${y}" width="${width}" height="${height}" rx="10" fill="${theme.surface}" stroke="${strong ? theme.accent : theme.line}" stroke-width="${strong ? 1.6 : 1.2}"/>`];
  let baseline = y + 10;
  for (const [style, value] of lines) {
    fit(value, style, width - 2 * PAD);
    baseline += STYLES[style].height;
    out.push(text(value, style, x + PAD, baseline - 6, theme));
  }
  return { svg: out.join(''), height };
}

/** Boxes from top to bottom, with an arrow between two steps. */
function flow(steps, y, theme) {
  const out = [];
  steps.forEach((lines, i) => {
    if (i > 0) {
      out.push(`<path d="M${WIDTH / 2} ${y + 3}V${y + 19}" stroke="${theme.dim}" stroke-width="1.6"/>`, arrowHead(WIDTH / 2, y + 20, theme));
      y += 24;
    }
    const step = box(lines, PAD, y, WIDTH - 2 * PAD, theme, { strong: i === steps.length - 1 });
    out.push(step.svg);
    y += step.height;
  });
  return { svg: out.join(''), y };
}

/** One box, then the boxes it leads to: any of them, in no order. */
function tree(root, branches, y, theme) {
  const top = box(root, PAD, y, WIDTH - 2 * PAD, theme, { strong: true });
  const out = [top.svg];
  const trunk = PAD + 14;
  const start = y + top.height;
  y = start;
  let last = y;
  for (const lines of branches) {
    y += 12;
    const branch = box(lines, trunk + 26, y, WIDTH - PAD - trunk - 26, theme);
    last = y + branch.height / 2;
    out.push(`<path d="M${trunk} ${last}H${trunk + 24}" stroke="${theme.dim}" stroke-width="1.6"/>`, branch.svg);
    y += branch.height;
  }
  out.push(`<path d="M${trunk} ${start}V${last + 0.8}" stroke="${theme.dim}" stroke-width="1.6"/>`);
  return { svg: out.join(''), y };
}

/** A framed picture on a wall, seen from the front, with the origin of the recipe. */
function wall(theme) {
  const [left, top, right, bottom] = [100, 58, 320, 214];
  const middle = (left + right) / 2;
  const line = (d, color = theme.dim, width = 1.6) => `<path d="${d}" fill="none" stroke="${color}" stroke-width="${width}"/>`;
  return {
    svg: [
      `<rect x="${PAD}" y="${PAD}" width="${WIDTH - 2 * PAD}" height="264" rx="10" fill="${theme.surface}" stroke="${theme.line}" stroke-width="1.2"/>`,
      `<rect x="${left}" y="${top}" width="${right - left}" height="${bottom - top}" fill="#3B2A1E" stroke="${theme.text}"/>`,
      `<rect x="${left + 10}" y="${top + 10}" width="${right - left - 20}" height="${bottom - top - 20}" fill="${theme.page}"/>`,
      text('picture', 'title', middle, 116, theme, { anchor: 'middle' }),
      // Width of the frame.
      line(`M${left} 46V36M${right} 46V36M${left} 41H${right}`),
      text('width: 0.5 m', 'note', middle, 34, theme, { anchor: 'middle' }),
      // Border.
      line(`M${right - 5} ${top + 40}L${right + 24} ${top + 28}`),
      text('2 cm border', 'note', right + 28, top + 30, theme),
      // Origin and axes: +Z leaves the wall, toward the reader.
      line(`M${middle} ${bottom}V${bottom - 58}`, theme.accent, 2.4),
      `<path d="M${middle - 6} ${bottom - 52}L${middle} ${bottom - 62}L${middle + 6} ${bottom - 52}Z" fill="${theme.accent}"/>`,
      text('+Y up', 'title', middle + 12, bottom - 44, theme, { color: 'accent' }),
      `<circle cx="${middle}" cy="${bottom}" r="8" fill="${theme.surface}" stroke="${theme.accent}" stroke-width="2.4"/><circle cx="${middle}" cy="${bottom}" r="2.8" fill="${theme.accent}"/>`,
      text('Origin: bottom center of the back, on the wall', 'note', middle, bottom + 32, theme, { anchor: 'middle' }),
      text('+Z faces the room, toward you', 'title', middle, bottom + 54, theme, { anchor: 'middle', color: 'accent' }),
    ].join(''),
    y: 280,
  };
}

/** Each entry draws from `y = 16` and returns where it ends. */
const DIAGRAMS = {
  'ar-face': (theme) => flow([
    [['title', 'Open the front camera'], ['code', 'Session.Feature.FRONT_CAMERA'], ['code', 'sessionCameraConfig = ::frontCameraConfig']],
    [['title', 'Track each face'], ['code', 'Config.AugmentedFaceMode.MESH3D'], ['note', 'ARCore gives a 468-point mesh, a center pose and three'], ['note', 'regions: NOSE_TIP, FOREHEAD_LEFT, FOREHEAD_RIGHT']],
    [['title', 'Draw the mask'], ['code', 'AugmentedFaceNode(face, meshMaterialInstance)'], ['note', 'The mesh wears your material and follows the face']],
  ], PAD, theme),
  'ar-wall-placement': wall,
  'point-and-ask': (theme) => flow([
    [['title', 'The user taps'], ['note', 'The next tracked frame is captured']],
    [['title', 'Camera frame to bitmap'], ['code', 'frame.cameraImage()'], ['code', 'image.toArgbBitmap(rotationDegrees = 90)']],
    [['title', 'Ask Gemini Nano, on the device'], ['code', 'generateContentRequest(ImagePart, TextPart)'], ['note', 'No cloud: the frame never leaves the phone']],
    [['title', 'Show the answer'], ['note', 'A Compose card at the bottom of the screen']],
  ], PAD, theme),
  'arcore-geospatial-compose': (theme) => {
    const wait = flow([
      [['title', 'Turn the Geospatial API on'], ['code', 'Config.GeospatialMode.ENABLED']],
      [['title', 'Wait until ARCore knows where the phone is'], ['code', 'earth.trackingState == TrackingState.TRACKING'], ['code', 'cameraGeospatialPose.horizontalAccuracy <= 5.0'], ['note', 'In meters. Loosen or tighten it for your object']],
    ], PAD, theme);
    const anchors = tree([['title', 'Create one anchor, by the height you know']], [
      [['title', 'WGS84: height above the ellipsoid'], ['code', 'earth.createAnchor(…)']],
      [['title', 'Terrain: height above the ground'], ['code', 'TerrainAnchorNode.resolve(…)'], ['note', 'Billed Google Cloud request']],
      [['title', 'Rooftop: height above the building'], ['code', 'RooftopAnchorNode.resolve(…)'], ['note', 'Billed Google Cloud request']],
    ], wait.y + 24, theme);
    const x = WIDTH / 2;
    return { svg: `${wait.svg}<path d="M${x} ${wait.y + 3}V${wait.y + 19}" stroke="${theme.dim}" stroke-width="1.6"/>${arrowHead(x, wait.y + 20, theme)}${anchors.svg}`, y: anchors.y };
  },
  'measure-ar-funnel': (theme) => {
    const steps = flow([
      [['title', 'ar_session_created'], ['code', 'onSessionCreated']],
      [['title', 'ar_tracking_ready'], ['code', 'first onSessionUpdated with TRACKING']],
      [['title', 'ar_first_placement'], ['note', 'Your tap handler creates the first Anchor']],
    ], PAD, theme);
    const label = steps.y + 34;
    let y = label + 12;
    const out = [steps.svg, text('Outside the sequence, at any moment', 'title', PAD, label, theme)];
    for (const lines of [
      [['title', 'ar_tracking_lost'], ['code', 'onTrackingFailureChanged, with a reason']],
      [['title', 'ar_session_failed'], ['code', 'onSessionFailure']],
    ]) {
      const event = box(lines, PAD, y, WIDTH - 2 * PAD, theme);
      out.push(event.svg);
      y += event.height + 12;
    }
    return { svg: out.join(''), y: y - 12 };
  },
  'android-mobile-jetpack-xr-bridge': (theme) => tree([['title', 'One shared composable'], ['code', 'SceneScope.InspectionContent(modelPath)']], [
    [['title', 'Phone, 3D'], ['code', 'SceneView { … }'], ['note', 'Orbit camera']],
    [['title', 'Phone, AR'], ['code', 'PlacementScene { AnchorNode { … } }'], ['note', 'Phone ARCore session']],
    [['title', 'Jetpack XR, experimental preview'], ['code', 'SceneView { … at = toScenePosition(palm) }'], ['note', 'The app owns the XR session'], ['alert', 'Not tested on a headset']],
  ], PAD, theme),
  'blender-pipeline': (theme) => tree([['title', 'Blender'], ['note', 'File → Export → glTF 2.0, format: glTF Binary (.glb)'], ['note', 'One file, with its textures inside']], [
    [['title', 'Android'], ['note', 'Stable']],
    [['title', 'Android TV, web, desktop'], ['note', 'Alpha. Desktop is Compose Multiplatform']],
  ], PAD, theme),
  'ar-product-viewer-unity-or-native': (theme) => tree([['title', 'What do you need?']], [
    [['title', 'A product viewer in your Compose app'], ['code', 'SceneView: AutoPlacementScene']],
    [['title', 'Only a “View in your space” button'], ['code', 'SceneView: AutoPlacementScene'], ['alert', 'Scene Viewer closes on open since October 2026']],
    [['title', 'The same project on Android and iOS'], ['note', 'Or game mechanics'], ['code', 'Unity + AR Foundation']],
  ], PAD, theme),
};

/** Thumbnails without a word, legible on a light and on a dark card alike. */
const INK = '#4F74F0';
const icon = (body) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 240" width="320" height="240"><g fill="none" stroke="${INK}" stroke-width="6" stroke-linecap="round" stroke-linejoin="round">${body}</g></svg>\n`;
const ICONS = {
  'ar-face': '<path d="M160 42c-40 0-58 30-58 68 0 46 28 88 58 88s58-42 58-88c0-38-18-68-58-68Z"/><path d="M160 42V198M102 104H218M112 150H208M124 62L160 104L196 62M102 104L160 134L218 104M124 168L160 134L196 168" stroke-width="3"/>',
  'ar-wall-placement': '<path d="M50 200H270M50 200V44M270 200V44" stroke-width="3"/><rect x="100" y="56" width="120" height="96"/><path d="M116 136L146 98L166 122L180 108L204 136"/>',
  'point-and-ask': '<rect x="86" y="44" width="148" height="152" rx="18"/><path d="M112 164H208M112 142H176"/><circle cx="160" cy="92" r="13"/><circle cx="160" cy="92" r="28" stroke-width="3"/>',
  'camera-exposure': '<circle cx="160" cy="120" r="34"/><path d="M160 86A34 34 0 0 1 160 154Z" fill="#4F74F0"/><path d="M160 46V62M160 178V194M86 120H102M218 120H234M108 68L119 79M201 161L212 172M108 172L119 161M201 79L212 68"/>',
  'arcore-geospatial-compose': '<circle cx="148" cy="132" r="68"/><path d="M80 132H216M148 64C112 100 112 164 148 200C184 164 184 100 148 64" stroke-width="3"/><path d="M216 92C198 70 192 60 192 48A24 24 0 0 1 240 48C240 60 234 70 216 92Z" fill="#4F74F0"/>',
  'ar-product-viewer-unity-or-native': '<path d="M160 44V92M160 92C160 124 92 112 92 150M160 92C160 124 228 112 228 150"/><rect x="64" y="150" width="56" height="50" rx="8"/><rect x="200" y="150" width="56" height="50" rx="8"/>',
  'android-mobile-jetpack-xr-bridge': '<rect x="58" y="60" width="66" height="120" rx="12"/><path d="M176 96H262A12 12 0 0 1 274 108V138A12 12 0 0 1 262 150H240L228 136H210L198 150H176A12 12 0 0 1 164 138V108A12 12 0 0 1 176 96Z"/><path d="M80 164H102" stroke-width="3"/>',
  'blender-pipeline': '<path d="M96 82L136 104V150L96 172L56 150V104ZM56 104L96 126L136 104M96 126V172"/><path d="M160 126H204M190 110L206 126L190 142"/><rect x="226" y="72" width="46" height="106" rx="9"/>',
  'measure-ar-funnel': '<path d="M76 52H244L186 122V188L134 162V122Z"/><path d="M98 86H222" stroke-width="3"/>',
};

function render(id, name) {
  const theme = THEMES[name];
  const { svg, y } = DIAGRAMS[id](theme);
  const height = Math.ceil(y + PAD);
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${WIDTH} ${height}" width="${WIDTH}" height="${height}"><rect width="${WIDTH}" height="${height}" fill="${theme.page}"/>${svg}</svg>\n`;
}

/** File name to content, for every drawing. */
export function renderDiagrams() {
  const files = new Map();
  for (const id of Object.keys(DIAGRAMS)) {
    for (const name of Object.keys(THEMES)) files.set(`diagram-${id}-${name}.svg`, render(id, name));
  }
  for (const [id, body] of Object.entries(ICONS)) files.set(`icon-${id}.svg`, icon(body));
  return files;
}
