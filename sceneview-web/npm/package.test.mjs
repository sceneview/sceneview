// Tests of the PUBLISHED shape of `sceneview-web` — what a consumer gets from
// `npm install sceneview-web` or from the CDN, as opposed to what the Kotlin
// sources compile to (jsTest) or what the bundle renders (web-bundle-smoke).
//
// Run with `npm test` from `sceneview-web/`, after
// `./gradlew :sceneview-web:jsBrowserProductionWebpack`. CI runs it in the
// `Build web targets` job, release.yml right before `npm publish`.
//
// SCENEVIEW_WEB_BUNDLE_DIR overrides where the webpack bundle is read from.
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

const moduleDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => fs.readFileSync(path.join(moduleDir, relative), "utf8");

const bundleDir =
  process.env.SCENEVIEW_WEB_BUNDLE_DIR ||
  path.join(moduleDir, "build/kotlin-webpack/js/productionExecutable");

/** The `api["name"] = …` registry of Main.kt — the runtime API surface. */
function mainKtApiKeys() {
  const source = read("src/jsMain/kotlin/io/github/sceneview/web/Main.kt");
  return [...source.matchAll(/^\s*api\["(\w+)"\]\s*=/gm)].map((m) => m[1]);
}

/** The names `npm/index.js` exports, as Node's static CJS analysis sees them. */
function entryExportNames() {
  return [...read("npm/index.js").matchAll(/^exports\.(\w+)\s*=/gm)].map((m) => m[1]);
}

/** Value-level named exports of the hand-written declarations. */
function dtsValueExports() {
  return [...read("sceneview-web.d.ts").matchAll(/^export (?:const|function) (\w+)/gm)].map(
    (m) => m[1]
  );
}

/** The filament version the bundle is compiled against. */
function filamentPin() {
  const match = read("build.gradle.kts").match(/npm\("filament",\s*"([^"]+)"\)/);
  assert.ok(match, "build.gradle.kts must pin filament with npm(\"filament\", \"<version>\")");
  return match[1];
}

test("the npm entry exports exactly the API Main.kt registers", () => {
  const registered = mainKtApiKeys();
  assert.ok(registered.includes("createViewer"), "Main.kt api[...] registry was not parsed");
  assert.deepEqual([...entryExportNames()].sort(), [...registered].sort());
});

test("the npm entry exports exactly the values sceneview-web.d.ts declares", () => {
  assert.deepEqual([...entryExportNames()].sort(), [...dtsValueExports()].sort());
});

test("the README CDN example loads the pinned Filament before the bundle", () => {
  const readme = read("README.md");
  const scripts = [...readme.matchAll(/<script src="(https:\/\/[^"]+)"><\/script>/g)].map(
    (m) => m[1]
  );
  const bundles = scripts.filter((url) => /\/npm\/sceneview-web@[^/]+\/sceneview-web\.js$/.test(url));
  assert.ok(bundles.length > 0, "README must keep a CDN <script> example for sceneview-web.js");
  const pinned = `https://cdn.jsdelivr.net/npm/filament@${filamentPin()}/filament.js`;
  for (const bundle of bundles) {
    // The bundle reads the global `Filament` as soon as a viewer is created
    // (webpack external), so the script that defines it comes right before.
    // filament.js fetches filament.wasm next to its own URL: same folder,
    // same version as the bundle was compiled against.
    assert.equal(scripts[scripts.indexOf(bundle) - 1], pinned, `before ${bundle}`);
  }
  // No Filament <script> anywhere in the README at another version.
  for (const url of scripts.filter((u) => /\/npm\/filament@/.test(u))) {
    assert.equal(url, pinned);
  }
});

test("the packed tarball installs and its named exports are real", (t) => {
  assert.ok(
    fs.existsSync(path.join(bundleDir, "sceneview-web.js")),
    `no bundle in ${bundleDir} — run ./gradlew :sceneview-web:jsBrowserProductionWebpack first`
  );

  const work = fs.mkdtempSync(path.join(os.tmpdir(), "sceneview-web-pack-"));
  t.after(() => fs.rmSync(work, { recursive: true, force: true }));
  const run = (cmd, args, cwd) =>
    execFileSync(cmd, args, { cwd, encoding: "utf8", stdio: ["ignore", "pipe", "inherit"] });

  // 1. Stage the package exactly as release.yml does, then pack it.
  const version = JSON.parse(read("package.json")).version;
  const staged = path.join(work, "package");
  run("bash", [path.join(moduleDir, "npm/assemble-package.sh"), version, staged, bundleDir], work);
  const manifest = JSON.parse(fs.readFileSync(path.join(staged, "package.json"), "utf8"));
  assert.equal(manifest.version, version);
  assert.equal(manifest.dependencies.filament, filamentPin());
  assert.ok(fs.existsSync(path.join(staged, manifest.main)), "main must exist in the package");
  assert.ok(fs.existsSync(path.join(staged, manifest.types)), "types must exist in the package");

  const tarball = run("npm", ["pack", "--silent", "--pack-destination", work], staged)
    .trim()
    .split("\n")
    .pop();

  // 2. Install the tarball in an empty project, the way a consumer does.
  const consumer = path.join(work, "consumer");
  fs.mkdirSync(consumer);
  fs.writeFileSync(
    path.join(consumer, "package.json"),
    JSON.stringify({ name: "consumer", version: "1.0.0", private: true })
  );
  run("npm", ["install", "--no-audit", "--no-fund", "--silent", path.join(work, tarball)], consumer);

  // 3. `import { createViewer } from "sceneview-web"` — a function, not `undefined`.
  const expected = mainKtApiKeys();
  fs.writeFileSync(
    path.join(consumer, "esm.mjs"),
    `import { ${expected.join(", ")} } from "sceneview-web";
import * as namespace from "sceneview-web";
const values = { ${expected.join(", ")} };
const kinds = Object.fromEntries(Object.entries(values).map(([k, v]) => [k, typeof v]));
console.log(JSON.stringify({ kinds, version, sameAsGlobal: createViewer === globalThis.sceneview.createViewer, namespaceKind: typeof namespace.createViewer }));
`
  );
  const esm = JSON.parse(run("node", ["esm.mjs"], consumer).trim().split("\n").pop());
  for (const name of expected) {
    const want = name === "version" ? "string" : name === "haptic" ? "object" : "function";
    assert.equal(esm.kinds[name], want, `import { ${name} } from "sceneview-web"`);
  }
  assert.equal(esm.version, version);
  assert.equal(esm.namespaceKind, "function");
  assert.equal(esm.sameAsGlobal, true);

  // 4. Same through require().
  fs.writeFileSync(
    path.join(consumer, "cjs.cjs"),
    `const sceneview = require("sceneview-web");
console.log(JSON.stringify({ createViewer: typeof sceneview.createViewer, isThreeMf: sceneview.isThreeMf(new Uint8Array(4)) }));
`
  );
  const cjs = JSON.parse(run("node", ["cjs.cjs"], consumer).trim().split("\n").pop());
  assert.deepEqual(cjs, { createViewer: "function", isThreeMf: false });
});
