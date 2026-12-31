"use strict";
// npm entry point of `sceneview-web` (the `main` of the published package).
//
// `sceneview-web.js` is the Kotlin/JS webpack bundle. Loading it runs
// `Main.kt#main()`, which assembles the public API on `globalThis.sceneview`
// — the bundle's own module exports are the Kotlin `@JsExport` classes
// (`io.github.sceneview.web.…`), NOT that API. So `main` used to point at a
// module whose `createViewer` was `undefined` while `sceneview-web.d.ts`
// declared it as a named export.
//
// This file is what makes the declarations true: it loads the bundle, then
// re-exports every `api[...]` key of Main.kt by name. The assignments are
// written out one by one on purpose — Node finds the named exports of a
// CommonJS module by static analysis, so `import { createViewer } from
// "sceneview-web"` only works for names spelled `exports.<name> =` here.
//
// KEEP IN SYNC with the `api[...]` registry in Main.kt and with
// `sceneview-web.d.ts`: `npm/package.test.mjs` fails on any difference.
require("./sceneview-web.js");

var api = globalThis.sceneview;
if (!api) {
  throw new Error(
    "sceneview-web: the bundle loaded but did not register its API on globalThis.sceneview"
  );
}

exports.version = api.version;
exports.createViewer = api.createViewer;
exports.createViewerAutoRotate = api.createViewerAutoRotate;
exports.createViewerFull = api.createViewerFull;
exports.modelViewer = api.modelViewer;
exports.modelViewerAutoRotate = api.modelViewerAutoRotate;
exports.isThreeMf = api.isThreeMf;
exports.threeMfToGlb = api.threeMfToGlb;
exports.convertMesh = api.convertMesh;
exports.haptic = api.haptic;
