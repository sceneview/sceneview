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
config.externals = Object.assign(config.externals || {}, {
    // Keep import() in the published file. Its URL is relative to the script on
    // the CDN, or split into a lazy chunk by the app's bundler.
    "sceneview-mesh-loader": "var (() => import('./sceneview-mesh.mjs?v=" + require("./package.json").version + "'))",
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
