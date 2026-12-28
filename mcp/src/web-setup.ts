/**
 * The web answers: SceneView's viewer for web pages, in plain JavaScript or React.
 *
 * The Kotlin/JS classes in the repository are on no registry, so no answer shows them: an agent
 * could not resolve the dependency. packages/shared/published-js.test.ts type-checks every block
 * against the declarations that ship with the npm package.
 */

/** Filament first. The two files go together: another Filament.js version does not load the viewer. */
const WEB_SCRIPTS = `<script src="https://sceneview.dev/js/filament/filament.js"></script>
    <script src="https://sceneview.dev/js/sceneview.js"></script>`;

const page = (script: string) => `<!DOCTYPE html>
<html lang="en">
  <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width">
    <title>3D viewer</title>
  </head>
  <body style="margin:0">
    <canvas id="viewer" style="display:block;width:100%;height:100vh"></canvas>
    ${WEB_SCRIPTS}
    <script>
${script.replace(/^(?=.)/gm, "      ")}
    </script>
  </body>
</html>`;

export const WEB_MODEL_VIEWER_PAGE = page(`// Orbit, zoom and auto-rotation are on by default.
SceneView
  .modelViewer("viewer", "https://sceneview.dev/models/platforms/ToyCar.glb", { studio: "light" })
  .catch((error) => console.error(error));`);

export const WEB_ENVIRONMENT_PAGE = page(`SceneView.create("viewer", {
  // A KTX1 file made by Filament's cmgen. Without it, a neutral environment is used.
  iblUrl: "https://sceneview.dev/environments/studio_showroom_light_ibl.ktx",
  iblIntensity: 40000,
  backgroundColor: [0.05, 0.06, 0.1, 1], // sRGB, 0 to 1
}).then((viewer) => viewer.loadModel("https://sceneview.dev/models/platforms/ToyCar.glb"))
  .catch((error) => console.error(error));`);

export const WEB_CONFIGURATOR_PAGE =
  page(`const color = Object.assign(document.createElement("input"), { type: "color", value: "#e8d9b5" });
color.style.cssText = "position:fixed;top:16px;left:16px";
document.body.append(color);

SceneView
  .modelViewer("viewer", "https://sceneview.dev/models/platforms/SheenChair.glb", { studio: "light" })
  .then((viewer) => {
    console.log(viewer.getMaterialNames()); // the names setMaterial takes: read them, never guess
    color.addEventListener("input", () => viewer.setMaterial("wood Brown", { baseColor: color.value }));
  })
  .catch((error) => console.error(error));`);

export const WEB_REACT_VIEWER = `"use client"; // Next.js: the viewer runs in the browser
// npm install sceneview-web   (4.83 or later: \`npm view sceneview-web version\`)
import { useRef } from "react";
import { ModelViewer } from "sceneview-web/react";
import type { SceneView } from "sceneview-web/viewer";

export function Product() {
  const viewer = useRef<SceneView>(null);
  return (
    <>
      <ModelViewer
        ref={viewer}
        src="https://sceneview.dev/models/platforms/SheenChair.glb"
        alt="Velvet armchair"
        studio="light"
        style={{ height: 480 }}
        loading="Loading…"
        error="This model cannot be shown."
      />
      <input
        type="color"
        aria-label="Wood color"
        onChange={(e) => viewer.current?.setMaterial("wood Brown", { baseColor: e.target.value })}
      />
    </>
  );
}`;

export const WEB_SETUP = `## SceneView Web — Browser 3D Setup

SceneView Web draws with **Filament.js**, the rendering engine of SceneView Android compiled to WebAssembly (WebGL2). Write JavaScript or TypeScript: the Kotlin/JS classes in the repository are published nowhere.

### 1. A page without a bundler

\`\`\`html
${WEB_MODEL_VIEWER_PAGE}
\`\`\`

Keep both scripts, in this order: with another version of Filament.js the viewer fails.

### 2. React and Next.js

\`sceneview-web/react\` and \`sceneview-web/viewer\` exist from version 4.83 of the npm package. Check with \`npm view sceneview-web version\`; before 4.83, load the two scripts above from the app.

\`\`\`tsx
${WEB_REACT_VIEWER}
\`\`\`

The element needs a height. A new \`src\` replaces the model; unmounting releases the viewer. Write no effect, no canvas and no \`dispose()\`.

### 3. Any other framework, with a bundler

\`\`\`js
import { modelViewer } from "sceneview-web/viewer";

const viewer = await modelViewer(document.querySelector("canvas"), "/models/chair.glb", { studio: "light" });
// When the canvas leaves the page: viewer.dispose();
\`\`\`

Vite, webpack 5 and Next.js emit \`filament.wasm\` and the lighting. For another bundler, serve the \`.wasm\` and \`.ktx\` files of \`node_modules/sceneview-web/viewer/\` from one folder and call \`setAssetsUrl("/folder/")\` first.

### 4. What the viewer does

The same methods in the three cases:

\`\`\`js
await viewer.loadModel("/models/table.glb");                  // replaces the model
await viewer.addModel("/models/lamp.glb", { position: [1, 0, 0] }); // next to it, meters
viewer.getMaterialNames();
viewer.setMaterial("wood Brown", { baseColor: "#E8D9B5", roughness: 0.6 }); // recolor a part
viewer.getAnimationNames();
viewer.playAnimation("Walk");                                 // also pauseAnimation(), resumeAnimation()
viewer.setStudio("dark");                                     // "light", "dark" or false
viewer.setCameraOrbit({ angle: 0.6, height: 1.2, radius: 3 }); // radians, meters, meters
viewer.setRenderMode("onDemand");                             // draw only while something moves
\`\`\`

### 5. Limits

- No AR and no VR. For "view in your space" from a page, use \`<model-viewer ar ar-modes="webxr quick-look">\`: leave out \`scene-viewer\`, which closes on open since late October 2026
- WebGL2 is required, and the canvas needs a CSS size
- Use the main entry, \`import { createViewer } from "sceneview-web"\`, for 3MF, picking and Gaussian splats (\`viewer.addSplatNode(url)\`).
- From 4.86, that entry also reads STL, OBJ and PLY meshes with \`await viewer.loadModel(url)\`. The default is millimeters. Pass \`"mm"\`, \`"cm"\`, \`"m"\` or \`"in"\` as the second argument to \`loadModel\` or \`addModelNode\`. A new URL adds a model. See \`sceneview-web.d.ts\`.`;
