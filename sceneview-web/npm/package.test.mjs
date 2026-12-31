// Tests of the PUBLISHED shape of `sceneview-web` — what a consumer gets from
// `npm install sceneview-web` or from the CDN, as opposed to what the Kotlin
// sources compile to (jsTest) or what the bundle renders (web-bundle-smoke).
//
// Run with `npm ci --ignore-scripts && npm test` from `sceneview-web/`, with Chrome and
// the output of `:sceneview-web:jsBrowserProductionWebpack` available.
//
// SCENEVIEW_WEB_BUNDLE_DIR overrides where the webpack bundle is read from.
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { runInNewContext } from "node:vm";
import { gzipSync } from "node:zlib";
import { checkScriptViewer } from "./viewer/rendering.mjs";

const moduleDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => fs.readFileSync(path.join(moduleDir, relative), "utf8");

const bundleDir =
  process.env.SCENEVIEW_WEB_BUNDLE_DIR ||
  path.join(moduleDir, "build/kotlin-webpack/js/productionExecutable");

test("createViewer renders only for a visible canvas or a capture", t =>
  checkScriptViewer(t, path.join(bundleDir, "sceneview-web.js"), path.join(moduleDir, "../build/js/node_modules/filament")));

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

test("each README script example loads the pinned Filament before its SceneView bundle", () => {
  const blocks = [...read("README.md").matchAll(/^```html[^\S\n]*\n([\s\S]*?)^```\s*$/gm)];
  const pinned = `https://cdn.jsdelivr.net/npm/filament@${filamentPin()}/filament.js`;
  let hasCdnExample = false;
  for (const [, html] of blocks) {
    const scripts = [...html.matchAll(/<script\b[^>]*?\ssrc\s*=\s*(["'])(.*?)\1/gi)].map((m) => m[2]);
    for (const [index, url] of scripts.entries()) {
      if (url.includes("/npm/filament@")) assert.equal(url, pinned);
      if (/(?:^|\/)sceneview-web\.js(?:[?#].*)?$/.test(url)) {
        assert.equal(scripts[index - 1], pinned, `missing pinned Filament before ${url} in its HTML block`);
        if (url.startsWith("https://cdn.jsdelivr.net/npm/sceneview-web@")) hasCdnExample = true;
      }
    }
  }
  assert.ok(hasCdnExample, "README must keep a CDN example for sceneview-web.js");
});

test("the web 3MF byte example handles conversion errors after successful detection", async () => {
  const examples = [...read("../llms.txt").matchAll(/^```js\n([\s\S]*?)^```/gm)];
  const example = examples.find(([, code]) => code.includes("sceneview.threeMfToGlb(buffer)"));
  assert.ok(example, "expected the 3MF byte conversion example in llms.txt");
  const sizeError = new Error("model part exceeds the web conversion limit");
  const errors = [];
  await runInNewContext(`(async () => {\n${example[1]}\n})()`, {
    file: new Blob([]),
    sceneview: {
      isThreeMf: () => true,
      threeMfToGlb() { throw sizeError; },
    },
    console: { error: (...args) => errors.push(...args) },
  });
  assert.ok(errors.includes(sizeError), "the example reports the original conversion error");
});

test("the print picker keeps the last good part and releases every blob URL", async () => {
  const block = read("../docs/docs/quickstart-web.md").split("## Open a print from your computer")[1];
  const script = block.match(/<script type="module">\s*import .*?;([\s\S]*?)<\/script>/)[1];
  const elements = { part: { disabled: true }, message: {} };
  const events = [];
  const viewer = {
    async addModelNode(url) {
      if (url === "broken.stl") throw new Error("Truncated STL binary header");
      return { destroy: () => events.push("destroy " + url) };
    },
    fitToModels: () => events.push("fit"),
  };
  await runInNewContext(`(async () => {${script}})()`, {
    document: { getElementById: id => elements[id] },
    createViewer: async () => viewer,
    URL: { createObjectURL: file => file.name, revokeObjectURL: url => events.push("release " + url) },
  });
  for (const name of ["plate.stl", "broken.stl", "part.obj"]) {
    assert.equal(elements.part.disabled, false);
    elements.part.files = [{ name }];
    await elements.part.onchange();
    assert.equal(elements.message.textContent, name === "broken.stl" ? "Truncated STL binary header" : name);
  }
  assert.deepEqual(events, [
    "fit", "release plate.stl", "release broken.stl", "destroy plate.stl", "fit", "release part.obj",
  ]);
});

test("the packed tarball works in consumer projects", async (t) => {
  assert.ok(
    fs.existsSync(path.join(bundleDir, "sceneview-web.js")),
    `no bundle in ${bundleDir} — run ./gradlew :sceneview-web:jsBrowserProductionWebpack first`
  );

  const work = fs.mkdtempSync(path.join(fs.realpathSync(os.tmpdir()), "sceneview-web-pack-"));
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
  for (const file of ["sceneview-web.js", "sceneview-web-browser.js", "sceneview-mesh.mjs", "viewer/index.mjs", "viewer/react.mjs"]) {
    const bytes = fs.readFileSync(path.join(staged, file));
    // Check the converters' glTF generator IDs, independent of minified function names.
    if (file.startsWith("sceneview-")) {
      for (const format of ["STL", "OBJ", "PLY"]) {
        assert.equal(bytes.includes(`SceneView ${format} loader`), file === "sceneview-mesh.mjs", `${format} in ${file}`);
      }
    }
    t.diagnostic(`[bundle-size] ${file}: ${bytes.length} bytes, ${gzipSync(bytes, { level: 9 }).length} gzip`);
  }
  t.diagnostic(`[bundle-size] npm pack: ${fs.statSync(path.join(work, tarball)).size} bytes`);

  // 2. Install the tarball in an empty project, the way a consumer does.
  const consumer = path.join(work, "consumer");
  fs.mkdirSync(consumer);
  fs.writeFileSync(
    path.join(consumer, "package.json"),
    JSON.stringify({ name: "consumer", version: "1.0.0", private: true })
  );
  run("npm", [
    "install", "--install-strategy=nested", "--ignore-scripts", "--no-audit", "--no-fund", "--silent", path.join(work, tarball),
  ], consumer);
  const filamentDir = path.join(consumer, "node_modules/sceneview-web/node_modules/filament");
  assert.ok(fs.existsSync(path.join(filamentDir, "filament.wasm")));
  assert.ok(!fs.existsSync(path.join(consumer, "node_modules/filament")));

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

  // 4. Exercise the lazy import without a browser. A view can start halfway through a Node Buffer.
  const sceneview = createRequire(path.join(consumer, "package.json"))("sceneview-web");
  assert.equal(typeof sceneview.createViewer, "function");
  assert.equal(sceneview.isThreeMf(new Uint8Array(4)), false);
  const header = ["skip!ply", "format binary_little_endian 1.0", "element vertex 3",
    ...["x", "y", "z", "red", "green", "blue"].map(key => "property uchar " + key),
    "element face 1", "property list uchar uchar vertex_indices", "end_header", ""].join("\n");
  const ply = Buffer.concat([Buffer.from(header), Buffer.from([
    0, 0, 0, 255, 0, 0,  100, 0, 0, 0, 255, 0,  0, 100, 0, 0, 0, 255,  3, 0, 1, 2,
  ])]);
  function documentOf(glb) {
    const bytes = Buffer.from(glb);
    assert.equal(bytes.toString("ascii", 0, 4), "glTF");
    return JSON.parse(bytes.toString("utf8", 20, 20 + bytes.readUInt32LE(12)));
  }
  const mesh = await sceneview.convertMesh(ply.subarray(5));
  assert.equal(mesh.format, "PLY");
  assert.ok("COLOR_0" in documentOf(mesh.glb).meshes[0].primitives[0].attributes);
  const triangle = Buffer.from("solid plate\nfacet normal 0 0 1\nouter loop\n" +
    "vertex 0 0 0\nvertex 100 0 0\nvertex 0 100 0\nendloop\nendfacet\nendsolid plate");
  const load = new AbortController();
  const cancelled = sceneview.convertMesh(triangle, "mm", load.signal);
  load.abort(); // The import is still pending, even when the module is cached.
  await assert.rejects(cancelled, /cancelled/i);
  for (const [unit, width] of [[undefined, 0.1], ["mm", 0.1], ["cm", 1], ["m", 100], ["in", 2.54]]) {
    const { format, glb } = await sceneview.convertMesh(triangle, unit);
    assert.equal(format, "STL");
    const doc = documentOf(glb);
    const position = doc.meshes[0].primitives[0].attributes.POSITION;
    assert.ok(Math.abs(doc.accessors[position].max[0] - width) < 1e-5, String(unit));
  }
  await assert.rejects(sceneview.convertMesh(triangle, "yards"), /mm, cm, m or in/);
  await assert.rejects(sceneview.convertMesh(Buffer.from("invalid")), /damaged/);

  // Deep imports of the bundle, with and without the extension: browser bundlers read the
  // `browser` condition of `exports` and get the build that knows its .wasm, Node the plain one.
  for (const specifier of ["sceneview-web/sceneview-web", "sceneview-web/sceneview-web.js"]) {
    for (const [condition, file] of [["browser", "sceneview-web-browser.js"], ["node", "sceneview-web.js"]]) {
      const resolved = run(
        "node", [`--conditions=${condition}`, "-p", `require.resolve("${specifier}")`], consumer
      );
      assert.equal(path.basename(resolved.trim()), file, `${specifier} under "${condition}"`);
    }
  }

  // Every file at the root answers to its full name and, as before `exports`, to its short one.
  const names = fs.readdirSync(staged)
    .filter((file) => /\.(js|json|d\.ts)$/.test(file))
    .flatMap((file) => [file, file.replace(/\.(js|json|ts)$/, "")]);
  assert.ok(names.includes("sceneview-web-browser") && names.includes("package"), names.join(", "));
  run("node", ["-e", names.map((name) => `require.resolve("sceneview-web/${name}");`).join("\n")], consumer);

  // The main entry never asks for React: an app on any version of it still installs the package.
  for (const react of ["16.14.0", "17.0.2", "19.0.0-rc.1"]) {
    const app = path.join(work, `react-${react}`);
    fs.mkdirSync(path.join(app, "react"), { recursive: true });
    fs.writeFileSync(path.join(app, "react/package.json"), JSON.stringify({ name: "react", version: react }));
    fs.writeFileSync(path.join(app, "package.json"), JSON.stringify({
      name: "app", version: "1.0.0", private: true,
      dependencies: { react: "file:./react", "sceneview-web": `file:${path.join(work, tarball)}` },
    }));
    // The lockfile alone is enough: npm refuses a peer conflict before it downloads anything.
    run("npm", ["install", "--package-lock-only", "--ignore-scripts", "--no-audit", "--no-fund"], app);
  }

  // Exercise the named import from a consumer served under a non-root base.
  const { build, createServer, preview } = await import("vite");
  const { chromium } = await import("playwright-core");
  const config = { root: consumer, configFile: false, base: "/shop/", logLevel: "warn" };
  const html = '<!doctype html><title>Viewer</title><canvas id="viewer" width="64" height="64"></canvas>';
  fs.writeFileSync(path.join(consumer, "app.js"), `
import { createViewer } from "sceneview-web";
createViewer("viewer").then(viewer => {
  window.viewer = viewer;
  window.viewerResult = "ready";
}).catch(error => { window.viewerResult = String(error); });
`);
  const listenOptions = { host: "127.0.0.1", port: 0 };
  async function checkViewer(t, server) {
    t.after(() => server.close());
    const browser = await chromium.launch({ channel: "chrome", args: ["--enable-unsafe-swiftshader"] });
    t.after(() => browser.close());
    const url = server.resolvedUrls.local[0];
    async function openViewer(t, route, setup) {
      const page = await browser.newPage();
      t.after(() => page.close());
      if (setup) await page.addInitScript(setup);
      // The viewer also fetches its default environment in the background.
      await page.route("**/*", req => req.request().url().startsWith(url) ? req.continue() : req.abort());
      page.on("pageerror", error => t.diagnostic(error.message));
      await page.goto(new URL(route, url).href);
      const result = await page.waitForFunction(() => window.viewerResult, null, { timeout: 30_000 });
      assert.equal(await result.jsonValue(), "ready");
      return page;
    }
    await t.test("the npm viewer runs without a Filament global", async t => {
      const page = await openViewer(t, "");
      assert.equal(await page.evaluate(() => "Filament" in window), false);
      // The app may live under /shop/ and Vite may have moved the package into its cache.
      const loaded = await page.evaluate(async () => {
        const part = new Blob(["v 0 0 0\nv 100 0 0\nv 0 100 0\nf 1 2 3"]);
        const url = URL.createObjectURL(part);
        try { return await window.viewer.loadModel(url) === url; }
        finally { URL.revokeObjectURL(url); }
      });
      assert.equal(loaded, true);
    });
    await t.test("a direct nested visit preserves the host's Filament factory", async t => {
      const page = await openViewer(t, "products/item", {
        content: fs.readFileSync(path.join(filamentDir, "filament.js"), "utf8") +
          "\nwindow.existingFilament = window.Filament = Filament;",
      });
      assert.ok(await page.evaluate(() => window.Filament === window.existingFilament && !window.Filament.initialized));
    });
  }

  fs.writeFileSync(path.join(consumer, "index.html"), html + '<script type="module" src="/app.js"></script>');
  await t.test("Vite dev serves the nested Filament WASM after prebundling", async (t) => {
    const server = await createServer({ ...config, server: listenOptions });
    await server.listen();
    await checkViewer(t, server);
  });

  await t.test("Vite builds the packed npm entry for browsers", async (t) => {
    const outDir = path.join(consumer, "dist-vite");
    await build({ ...config, build: { outDir } });
    await checkViewer(t, await preview({ ...config, build: { outDir }, preview: listenOptions }));
  });

  await t.test("Vite builds a direct import of the bundle with its Filament WASM", async (t) => {
    const outDir = path.join(consumer, "dist-vite-deep");
    fs.writeFileSync(path.join(consumer, "deep.js"), fs.readFileSync(path.join(consumer, "app.js"), "utf8").replace(
      'import { createViewer } from "sceneview-web";',
      'import "sceneview-web/sceneview-web.js";\nconst { createViewer } = globalThis.sceneview;'
    ));
    const page = path.join(consumer, "deep/index.html");
    fs.mkdirSync(path.dirname(page));
    fs.writeFileSync(page, html + '<script type="module" src="/deep.js"></script>');
    await build({ ...config, build: { outDir, rollupOptions: { input: page } } });
    fs.copyFileSync(path.join(outDir, "deep/index.html"), path.join(outDir, "index.html"));
    await checkViewer(t, await preview({ ...config, build: { outDir }, preview: listenOptions }));
  });

  await t.test("webpack 5 keeps the npm viewer's runtime when the app externalizes filament", async (t) => {
    const outDir = path.join(consumer, "dist-webpack");
    const scripts = path.join(outDir, "js");
    const webpackTools = createRequire(path.join(moduleDir, "../build/js/package.json"));
    fs.writeFileSync(path.join(consumer, "webpack.config.cjs"), 'module.exports = { externals: { filament: "Filament" } };');
    execFileSync(process.execPath, [
      webpackTools.resolve("webpack-cli/bin/cli.js"),
      "--mode=production", "--entry", "./app.js", "--output-path", scripts, "--output-filename", "bundle.js",
    ], { cwd: consumer, stdio: "inherit" });
    fs.writeFileSync(path.join(outDir, "index.html"), html + '<script src="/shop/js/bundle.js"></script>');
    await checkViewer(t, await preview({ ...config, build: { outDir }, preview: listenOptions }));
  });
});
