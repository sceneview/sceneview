/**
 * The web answers: the published `sceneview-web` npm package, in plain JavaScript.
 *
 * The Kotlin/JS classes behind it are on no registry, so no answer shows them: an agent could not
 * resolve the dependency. packages/shared/published-js.test.ts checks every name used here against
 * the declarations that ship with the package.
 */
import { FILAMENT_WEB_NPM_VERSION, LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";

/** Filament first: the bundle reads the `Filament` global, at the version it was built against. */
export const WEB_SCRIPTS = `<script src="https://cdn.jsdelivr.net/npm/filament@${FILAMENT_WEB_NPM_VERSION}/filament.js"></script>
    <script src="https://cdn.jsdelivr.net/npm/sceneview-web@${LATEST_SCENEVIEW_RELEASE}/sceneview-web.js"></script>`;

const page = (script: string) => `<!DOCTYPE html>
<html>
  <body style="margin:0">
    <canvas id="viewer" style="display:block;width:100%;height:100vh"></canvas>
    ${WEB_SCRIPTS}
    <script>
${script.replace(/^(?=.)/gm, "      ")}
    </script>
  </body>
</html>`;

// Motorcycle Helmet by sayedgamal655, CC-BY 4.0.
export const WEB_MODEL_VIEWER_PAGE =
  page(`// Orbit, zoom and auto-rotation are on by default. Motorcycle Helmet by sayedgamal655, CC-BY 4.0.
sceneview
  .modelViewer("viewer", "https://sceneview.dev/models/platforms/moto_helmet_v2.glb")
  .then((viewer) => viewer.setBackgroundColor(0.05, 0.05, 0.08, 1))
  .catch((error) => console.error(error));`);

export const WEB_ENVIRONMENT_PAGE = page(`sceneview.createViewer("viewer").then(async (viewer) => {
  // KTX1 files made by Filament's cmgen. Without a call, a neutral environment is used.
  viewer.setEnvironmentWithSkybox(
    "https://sceneview.dev/assets/environments/neutral_ibl.ktx",
    "https://sceneview.dev/assets/environments/neutral_skybox.ktx"
  );
  // Motorcycle Helmet by sayedgamal655, CC-BY 4.0.
  await viewer.loadModel("https://sceneview.dev/models/platforms/moto_helmet_v2.glb");
  viewer.fitToModels(1.1);
});`);

export const WEB_SETUP = `## SceneView Web — Browser 3D Setup

SceneView Web draws with **Filament.js**, the rendering engine of SceneView Android compiled to WebAssembly (WebGL2). It is a JavaScript package. The Kotlin/JS classes behind it are published nowhere, so do not write Kotlin for the web.

### 1. A page without a bundler

\`\`\`html
${WEB_MODEL_VIEWER_PAGE}
\`\`\`

Keep both scripts, in this order and at these versions: without Filament, or with another version of it, the viewer fails.

### 2. With Vite or webpack

\`\`\`bash
npm install sceneview-web
\`\`\`

\`\`\`js
import { modelViewer } from "sceneview-web";

// The first argument is the id of a <canvas> that is already in the page and has a size.
const viewer = await modelViewer("viewer", "https://sceneview.dev/models/platforms/moto_helmet_v2.glb");
\`\`\`

The package brings \`filament\` with it and ships TypeScript declarations. Serve \`.wasm\` files as \`application/wasm\`. Call \`viewer.dispose()\` when the canvas leaves the page.

### 3. What it does

- Loads glTF, GLB and 3MF (\`loadModel\`, \`addModelNode\`), and Gaussian splats in PLY or SPZ (\`addSplatNode\`)
- Orbit, pinch and zoom on mouse and touch, auto-rotation, automatic framing
- Image-based lighting and skybox from KTX files, plus one directional light
- A node tree: move, rotate, scale, show, hide, pick

### 4. Limits

- No AR and no VR: the package has no such function
- WebGL2 is required
- No setter for a material, a color, or the intensity of a light added with \`addLightNode\`; no control over model animations`;
