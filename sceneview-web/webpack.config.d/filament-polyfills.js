// Filament.js is never bundled: it is an Emscripten module that fetches its own
// `filament.wasm` at runtime, so it stays an external and the consumer supplies it.
//
// How the external is reached depends on how the bundle is loaded, and the
// production bundle is a UMD library, so each branch gets its own request:
//   - <script> tag: the global `Filament`, defined by a `filament.js` <script>
//     loaded before the first viewer is created (see README.md).
//   - CommonJS / AMD (a bundler, Node — the `npm install sceneview-web` path):
//     the `filament` npm package, which the published package.json depends on at
//     the version pinned in build.gradle.kts (npm/assemble-package.sh).
// A plain string here made the CommonJS branch `require("Filament")` — a module
// that does not exist — so `import "sceneview-web"` could not even load.
//
// The Karma test bundle is not a library (no UMD wrapper): there the external
// can only be the global, which karma.config.d/filament-stub.js defines.
var sceneviewOutput = config.output || {};
var sceneviewIsUmd =
    sceneviewOutput.libraryTarget === "umd" ||
    (sceneviewOutput.library && sceneviewOutput.library.type === "umd");
var meshVersion = require("./package.json").version;
var meshPath = JSON.stringify("./sceneview-mesh.mjs?v=" + meshVersion);
config.externals = Object.assign(config.externals || {}, {
    // A cross-origin classic script without crossorigin has about:blank as its import base.
    // Capture its URL during evaluation. In CommonJS, currentScript may be the app bundle,
    // so keep the literal import for Node and for bundlers to split into a lazy chunk.
    "sceneview-mesh-loader": `var (() => {
        const script = typeof document !== "undefined" && document.currentScript;
        const src = script && script.src;
        const load = typeof exports === "object" || !src
            ? () => import(${meshPath})
            : () => {
                const url = new URL(${meshPath}, src).href;
                return import(url).catch(cause => {
                    throw new Error("Could not load the SceneView mesh reader at " + url +
                        ". Check that it is served as JavaScript and allows cross-origin requests.", { cause });
                });
            };
        return () => load().then(reader => {
            const expected = ${JSON.stringify(meshVersion)};
            if (reader.version !== expected) {
                throw new Error("SceneView " + expected + " requires a matching sceneview-mesh.mjs. " +
                    "Received " + (reader.version || "an unversioned reader") + ".");
            }
            return reader;
        });
    })()`,
    "filament": sceneviewIsUmd
        ? { commonjs: "filament", commonjs2: "filament", amd: "filament", root: "Filament" }
        : "Filament"
});

// Also provide Node.js polyfill fallbacks (in case any transitive dep references them)
config.resolve = config.resolve || {};
config.resolve.fallback = {
    ...config.resolve.fallback,
    "path": false,
    "fs": false,
    "crypto": false
};
