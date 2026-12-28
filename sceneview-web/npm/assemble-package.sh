#!/usr/bin/env bash
# assemble-package.sh — stage the `sceneview-web` npm package, file by file.
#
# The single source of truth for what the published tarball contains. Both
# `.github/workflows/release.yml` (before `npm publish`) and
# `npm/package.test.mjs` (before `npm pack`, on every web pull request) call
# it, so the package CI installs and imports is the package a release ships.
#
# Usage: assemble-package.sh <version> <out-dir> [bundle-dir]
#   version     the npm version to stamp in package.json
#   out-dir     created if needed; receives the complete package
#   bundle-dir  where `:sceneview-web:jsBrowserProductionWebpack` wrote
#               sceneview-web.js (default: build/kotlin-webpack/js/productionExecutable).
#               For a pre-built pair, put sceneview-mesh.mjs in the same folder.
# The matching Filament glue comes from the Kotlin/JS build's build/js/node_modules.
#
# It never publishes anything.
set -euo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO_ROOT="$(cd "$MODULE_DIR/.." && pwd)"

VERSION="${1:?usage: assemble-package.sh <version> <out-dir> [bundle-dir]}"
OUT_DIR="${2:?usage: assemble-package.sh <version> <out-dir> [bundle-dir]}"
BUNDLE_DIR="${3:-$MODULE_DIR/build/kotlin-webpack/js/productionExecutable}"

[[ -f "$BUNDLE_DIR/sceneview-web.js" ]] || {
  echo "assemble-package: no bundle at $BUNDLE_DIR/sceneview-web.js" >&2
  echo "  build it first: ./gradlew :sceneview-web:jsBrowserProductionWebpack" >&2
  exit 1
}

# The bundle keeps Filament external (webpack.config.d/filament-polyfills.js):
# under a bundler or Node it does `require("filament")`, so the package must
# depend on the exact version the bundle was compiled against.
FILAMENT_VERSION="$(sed -nE 's/.*npm\("filament", *"([^"]+)"\).*/\1/p' "$MODULE_DIR/build.gradle.kts" | head -n 1)"
[[ -n "$FILAMENT_VERSION" ]] || {
  echo "assemble-package: could not read the filament pin from build.gradle.kts" >&2
  exit 1
}

FILAMENT_DIR="$REPO_ROOT/build/js/node_modules/filament"
INSTALLED_VERSION="$(node -p 'require(process.argv[1]).version' "$FILAMENT_DIR/package.json")"
[[ "$INSTALLED_VERSION" == "$FILAMENT_VERSION" ]] || {
  echo "assemble-package: expected filament $FILAMENT_VERSION, found $INSTALLED_VERSION" >&2
  exit 1
}

mkdir -p "$OUT_DIR"
cp "$BUNDLE_DIR/sceneview-web.js" "$OUT_DIR/sceneview-web.js"
MESH_BUNDLE="$BUNDLE_DIR/sceneview-mesh.mjs"
if [[ ! -f "$MESH_BUNDLE" ]]; then
  MESH_BUNDLE="$MODULE_DIR/mesh/build/kotlin-webpack/js/productionExecutable/sceneview-mesh.mjs"
fi
cp "$MESH_BUNDLE" "$OUT_DIR/"
if [[ -f "$BUNDLE_DIR/sceneview-web.js.map" ]]; then
  cp "$BUNDLE_DIR/sceneview-web.js.map" "$OUT_DIR/sceneview-web.js.map"
fi
# The entry point that really exports the declared API (see npm/index.js).
cp "$MODULE_DIR/npm/index.js" "$OUT_DIR/index.js"
# The browser UMD has one CommonJS dependency. Supply it from the same
# scope in which Kotlin reads the live Filament binding after init.
cp "$MODULE_DIR/npm/filament-wasm-url.mjs" "$OUT_DIR/"
{
  cat "$FILAMENT_DIR/filament.js" "$MODULE_DIR/npm/filament-browser-footer.js"
  echo '(function (require) {'
  cat "$BUNDLE_DIR/sceneview-web.js"
  echo
  echo '})(requireFilament);'
} > "$OUT_DIR/sceneview-web-browser.js"
# `sceneview-web/viewer` and `sceneview-web/react`: the viewer of sceneview.dev.
node "$MODULE_DIR/npm/viewer/assemble-viewer.mjs" "$OUT_DIR"
# Hand-written TypeScript declarations — Kotlin/JS 2.x doesn't emit a `.d.ts`
# from `@JsExport` by default and the API surface is small enough that a
# hand-maintained file is cheaper than wiring dtsGenerator. See #946.
cp "$MODULE_DIR/sceneview-web.d.ts" "$OUT_DIR/sceneview-web.d.ts"
cp "$MODULE_DIR/README.md" "$OUT_DIR/README.md"
# Apache-2.0 §4(a)/(d): the tarball must carry the license and the NOTICE.
cp "$REPO_ROOT/LICENSE" "$REPO_ROOT/NOTICE" "$OUT_DIR/"

VERSION="$VERSION" FILAMENT_VERSION="$FILAMENT_VERSION" OUT_DIR="$OUT_DIR" node -e '
  const fs = require("fs");
  const path = require("path");
  const manifest = {
    name: "sceneview-web",
    version: process.env.VERSION,
    description: "3D model viewer for web pages and React, drawn by Filament.js (WebGL2, WebAssembly). Opens GLB and glTF. The main entry also opens STL, OBJ, PLY, 3MF and Gaussian splats.",
    // `index.js` re-exports the API by name for `import` / `require`.
    main: "index.js",
    browser: {
      "./sceneview-web.js": "./sceneview-web-browser.js",
      fs: false, path: false, crypto: false,
    },
    imports: {
      // Vite resolves the explicit asset import from this package even when
      // esbuild moves the surrounding code into its dependency cache.
      "#filament.wasm": {
        webpack: "./filament-wasm-url.mjs",
        default: "filament/filament.wasm?url",
      },
    },
    types: "sceneview-web.d.ts",
    exports: {
      ".": { types: "./sceneview-web.d.ts", default: "./index.js" },
      "./viewer": { types: "./viewer/index.d.mts", default: "./viewer/index.mjs" },
      "./react": { types: "./viewer/react.d.mts", default: "./viewer/react.mjs" },
      // Deep imports worked before this map existed, with or without the extension: "./*" serves
      // the full names, and each file imported by its short name needs its own line.
      "./index": "./index.js",
      "./package": "./package.json",
      "./sceneview-web-browser": "./sceneview-web-browser.js",
      "./sceneview-web.d": "./sceneview-web.d.ts",
      // Vite 6/7 and esbuild skip the `browser` field above for a file named here, so say again
      // that browsers take the build with Filament and the address of its .wasm.
      "./sceneview-web": {
        types: "./sceneview-web.d.ts", browser: "./sceneview-web-browser.js", default: "./sceneview-web.js",
      },
      "./sceneview-web.js": {
        types: "./sceneview-web.d.ts", browser: "./sceneview-web-browser.js", default: "./sceneview-web.js",
      },
      "./*": "./*",
    },
    // The same two entries for TypeScript projects that do not read `exports`.
    typesVersions: { "*": { viewer: ["viewer/index.d.mts"], react: ["viewer/react.d.mts"] } },
    // Only `sceneview-web/react` needs React, 18 or later (README). npm checks an optional peer as
    // soon as the app has React, so any range here refuses the whole package to an app on React 17
    // or on a 19 prerelease, even one that never imports the component.
    peerDependencies: { react: "*" },
    peerDependenciesMeta: { react: { optional: true } },
    // A bare CDN URL (`…/npm/sceneview-web@x`) serves the <script> bundle.
    jsdelivr: "sceneview-web.js",
    unpkg: "sceneview-web.js",
    dependencies: { filament: process.env.FILAMENT_VERSION },
    keywords: [
      "3d", "webgl", "filament", "sceneview", "gltf", "glb", "3mf", "stl", "obj", "ply", "gaussian-splatting", "model-viewer", "react", "wasm",
    ],
    homepage: "https://github.com/sceneview/sceneview",
    repository: {
      type: "git",
      url: "https://github.com/sceneview/sceneview.git",
      directory: "sceneview-web",
    },
    funding: [
      { type: "opencollective", url: "https://opencollective.com/sceneview" },
      { type: "github", url: "https://github.com/sponsors/sceneview" },
    ],
    license: "Apache-2.0",
  };
  fs.writeFileSync(
    path.join(process.env.OUT_DIR, "package.json"),
    JSON.stringify(manifest, null, 2) + "\n"
  );
'

echo "assemble-package: sceneview-web@$VERSION (filament $FILAMENT_VERSION) staged in $OUT_DIR"
