// Tests of `sceneview-web/viewer` and `sceneview-web/react`, as a consumer gets them.
//
// Run with `npm ci --ignore-scripts && npm run test:viewer` from `sceneview-web/`, with Chrome
// installed. No Gradle build is needed: these two entries are assembled from website-static/js.
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { runInNewContext } from "node:vm";
import { checkScriptViewer } from "./rendering.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const moduleDir = path.resolve(here, "../..");
const source = fs.readFileSync(path.join(moduleDir, "../website-static/js/sceneview.js"), "utf8");
const types = fs.readFileSync(path.join(here, "index.d.mts"), "utf8");

test("the script viewer renders only for a visible canvas or a capture", t => checkScriptViewer(t));

/** Run sceneview.js in a context of its own and return what it registers. */
function evaluate(globals = {}) {
  const context = { console, URL, ...globals };
  runInNewContext(
    source.replace("global.SceneView = {", "global.internals = { SceneViewInstance, _environmentUrl }; global.SceneView = {"),
    context
  );
  return { ...context.internals, SceneView: context.SceneView };
}

/** Public members of a class of sceneview.js: neither the constructor nor `_private`. */
function classMembers(name) {
  const start = source.indexOf(`  class ${name} {`);
  assert.ok(start >= 0, `class ${name} not found`);
  const body = source.slice(start, source.indexOf("\n  }\n", start));
  return [...body.matchAll(/^ {4}(?:get )?([a-zA-Z]\w*)\([^)]*\) \{$/gm)].map((m) => m[1]).filter((n) => n !== "constructor");
}

function interfaceMembers(name) {
  const body = types.match(new RegExp(`export interface ${name} \\{\\n([\\s\\S]*?)\\n\\}`))[1];
  return [...body.matchAll(/^ {2}(?:readonly )?(\w+)[(?:]/gm)].map((m) => m[1]);
}

test("the declarations list exactly the public methods of the viewer", () => {
  assert.deepEqual([...new Set(interfaceMembers("SceneView"))].sort(), classMembers("SceneViewInstance").sort());
  for (const member of classMembers("SceneModel")) assert.ok(interfaceMembers("SceneModel").includes(member), member);
});

test("the environments come from the site that serves the script", () => {
  const page = (src, origin) => ({ document: { currentScript: { src } }, location: { origin } });
  const url = (globals) => evaluate(globals)._environmentUrl("neutral");
  assert.equal(url(page("https://sceneview.dev/js/sceneview.js?v=4", "https://sceneview.dev")), "/environments/neutral_ibl.ktx");
  assert.equal(url(page("https://sceneview.dev/js/sceneview.js", "https://shop.example")), "https://sceneview.dev/environments/neutral_ibl.ktx");
  const cdn = "https://cdn.jsdelivr.net/gh/sceneview/sceneview@v4.82.1/website-static/";
  assert.equal(url(page(`${cdn}js/sceneview.js`, "https://shop.example")), `${cdn}environments/neutral_ibl.ktx`);
  assert.ok(fs.existsSync(path.join(moduleDir, "../website-static/environments/neutral_ibl.ktx")));
  assert.equal(url({ SCENEVIEW_ASSET_BASE: "/3d/" }), "/3d/environments/neutral_ibl.ktx");
  assert.equal(url({ SCENEVIEW_ASSET_BASE: "/3d" }), "/3d/environments/neutral_ibl.ktx");
  assert.equal(url({}), "/environments/neutral_ibl.ktx");
});

/** A viewer without an engine, on a clock the test moves. */
function animatedViewer() {
  const clock = { now: 0 };
  const warnings = [], poses = [];
  const { SceneViewInstance } = evaluate({ performance: { now: () => clock.now }, console: { warn: (m) => warnings.push(m) } });
  const viewer = Object.assign(Object.create(SceneViewInstance.prototype), {
    _animationIndex: -1, _animationPauseTime: -1,
    _pausedAt: null, _pausedMs: 0,
    _animator: {
      getAnimationCount: () => 3,
      getAnimationName: (i) => ["Survey", "Walk", "Run"][i],
      getAnimationDuration: () => 2,
      applyAnimation: (index, time) => poses.push([index, time]),
      updateBoneMatrices() {},
    },
    requestRender() { return this; },
  });
  const poseAt = (ms) => { clock.now = ms; viewer._updateAnimator(); return poses.at(-1); };
  return { viewer, warnings, poses, poseAt };
}

test("setAssetsUrl moves the lighting of the studio too", async (t) => {
  const work = fs.mkdtempSync(path.join(os.tmpdir(), "sceneview-assets-"));
  t.after(() => fs.rmSync(work, { recursive: true, force: true }));
  execFileSync(process.execPath, [path.join(here, "assemble-viewer.mjs"), work], { stdio: "ignore" });
  const file = path.join(work, "viewer/index.mjs");
  const source = fs.readFileSync(file, "utf8").replace("global.SceneView = {", "global.studioOf = _studioConfig; global.SceneView = {");
  fs.writeFileSync(file, source);
  const { setAssetsUrl } = await import(file);
  const { studioOf } = globalThis;
  delete globalThis.studioOf;
  assert.match(studioOf("dark").environment, /^file:.*viewer\/studio_showroom_dark_ibl\.ktx$/);
  setAssetsUrl("/3d");
  assert.equal(studioOf("light").environment, "/3d/studio_showroom_light_ibl.ktx");
});

test("an animation plays by name, pauses on its pose and goes on from there", () => {
  const { viewer, poseAt, poses, warnings } = animatedViewer();
  assert.deepEqual([...viewer.getAnimationNames()], ["Survey", "Walk", "Run"]);
  viewer.playAnimation("Walk");
  assert.deepEqual(poseAt(500), [1, 0.5]);
  viewer.pauseAnimation();
  assert.deepEqual(poseAt(9000), [1, 0.5], "a redraw does not move a paused clip");
  viewer.pauseAnimation();
  viewer.resumeAnimation();
  assert.deepEqual(poseAt(9250), [1, 0.75]);
  viewer.stopAnimation();
  const count = poses.length;
  poseAt(9500);
  viewer.resumeAnimation();
  poseAt(9600);
  assert.equal(poses.length, count, "a stopped clip does not resume");
  viewer.playAnimation("Fly");
  assert.match(warnings[0], /no animation "Fly".*Survey/);
});

test("a hidden interval advances neither a playing clip nor an explicit pause", () => {
  const { viewer, poseAt } = animatedViewer();
  Object.assign(viewer, {
    _running: true, _onScreen: true, _hasSize: true, _tabVisible: true, _rafId: null,
    _frameCallbacks: new Set(), _videoElements: new Map(),
    _startRenderLoop() {},
  });
  function show(onScreen, tabVisible = true) {
    Object.assign(viewer, { _onScreen: onScreen, _tabVisible: tabVisible });
    viewer._syncActivity();
  }
  viewer.playAnimation("Walk");
  assert.deepEqual(poseAt(250), [1, 0.25]);
  show(false);
  assert.deepEqual(poseAt(9500), [1, 0.25]);
  show(true, false);
  assert.deepEqual(poseAt(10600), [1, 0.25]);
  show(true);
  assert.deepEqual(poseAt(10850), [1, 0.5]);
  viewer.pauseAnimation();
  show(true, false);
  poseAt(15000);
  show(true);
  assert.deepEqual(poseAt(16000), [1, 0.5]);
  viewer.resumeAnimation();
  assert.deepEqual(poseAt(16250), [1, 0.75]);
});

test("a material takes the #RRGGBB of a color picker, and a wrong name says so once", () => {
  const warnings = [], calls = [];
  const { SceneViewInstance } = evaluate({ console: { warn: (m) => warnings.push(m) } });
  const instance = { setFloat4Parameter: (name, value) => calls.push([name, [...value]]), setFloat3Parameter: (name, value) => calls.push([name, [...value]]) };
  const viewer = Object.assign(Object.create(SceneViewInstance.prototype), {
    _asset: {}, _materialIndex: () => ({ Fabric: [instance] }), requestRender() { return this; },
  });
  viewer.setMaterial("Fabric", { baseColor: "#ff8000", emissive: [0.1, 0.2, 0.3] });
  assert.deepEqual(calls[0], ["emissiveFactor", [0.1, 0.2, 0.3]]);
  assert.deepEqual(calls[1][1].map((v) => +v.toFixed(3)), [1, 0.216, 0, 1]);
  viewer.setMaterial("Fabric", { baseColor: [0.5, 0.5, 0.5] });
  assert.deepEqual(calls[2][1], [0.5, 0.5, 0.5, 1]);
  viewer.setMaterial("Fabrik", { baseColor: "#ff8000" });
  viewer.setMaterial("Fabrik", { baseColor: "#ff8000" });
  assert.equal(warnings.length, 1);
  assert.match(warnings[0], /no material "Fabrik".*Fabric/);
});

/** A 1 m cube with one white material named "Paint". */
function cubeGlb() {
  const positions = [], normals = [];
  for (const axis of [0, 1, 2]) for (const side of [-1, 1]) {
    const corners = [[-1, -1], [1, -1], [1, 1], [-1, -1], [1, 1], [-1, 1]];
    for (const [a, b] of side > 0 ? corners : corners.toReversed()) {
      const p = [0, 0, 0], n = [0, 0, 0];
      p[axis] = side / 2; p[(axis + 1) % 3] = a / 2; p[(axis + 2) % 3] = b / 2; n[axis] = side;
      positions.push(...p); normals.push(...n);
    }
  }
  const bin = Buffer.from(new Float32Array([...positions, ...normals]).buffer);
  const view = (byteOffset) => ({ buffer: 0, byteOffset, byteLength: 432 });
  const accessor = (bufferView) => ({ bufferView, componentType: 5126, count: 36, type: "VEC3", min: [-0.5, -0.5, -0.5], max: [0.5, 0.5, 0.5] });
  let json = JSON.stringify({
    asset: { version: "2.0" }, scene: 0, scenes: [{ nodes: [0] }], nodes: [{ mesh: 0 }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0, NORMAL: 1 }, material: 0 }] }],
    materials: [{ name: "Paint", pbrMetallicRoughness: { metallicFactor: 0, roughnessFactor: 1 } }],
    accessors: [accessor(0), { ...accessor(1), min: [-1, -1, -1], max: [1, 1, 1] }], bufferViews: [view(0), view(432)], buffers: [{ byteLength: bin.length }],
  });
  json = json.padEnd(Math.ceil(json.length / 4) * 4);
  const header = Buffer.alloc(20), chunk = Buffer.alloc(8);
  header.write("glTF"); header.writeUInt32LE(2, 4); header.writeUInt32LE(28 + json.length + bin.length, 8);
  header.writeUInt32LE(json.length, 12); header.write("JSON", 16);
  chunk.writeUInt32LE(bin.length, 0); chunk.write("BIN\0", 4);
  return Buffer.concat([header, Buffer.from(json), chunk, bin]);
}

const APP = `
import { StrictMode, useState } from "react";
import { createRoot } from "react-dom/client";
import { ModelViewer } from "sceneview-web/react";
const size = { width: 80, height: 80 };
const viewers = (window.viewers = {});
window.errors = [];
const env = { iblUrl: "/none.ktx", transparent: true };
function App() {
  const [state, set] = useState({ first: "/cube.glb?a", second: true });
  window.set = (next) => set((old) => ({ ...old, ...next }));
  return <>
    <ModelViewer id="first" src={state.first} alt="Cube" style={size} {...env} iblUrl={undefined} background={state.background} studio={state.studio} onError={(e) => window.errors.push(e.message)} loading="Loading" error={(e) => "Failed: " + e.message}
      ref={(v) => { viewers.first = v; }} />
    {state.second && <ModelViewer id="second" src="/cube.glb?b" style={size} {...env} ref={(v) => { viewers.second = v; }} />}
  </>;
}
createRoot(document.getElementById("root")).render(<StrictMode><App /></StrictMode>);
`;

test("the packed React component runs in Vite, dev and build", async (t) => {
  const work = fs.mkdtempSync(path.join(fs.realpathSync(os.tmpdir()), "sceneview-viewer-"));
  t.after(() => fs.rmSync(work, { recursive: true, force: true }));
  const modules = path.join(work, "node_modules");
  const pkg = path.join(modules, "sceneview-web");
  fs.mkdirSync(pkg, { recursive: true });
  // The manifest assemble-package.sh writes, and the two entries it stages.
  execFileSync(process.execPath, [path.join(here, "assemble-viewer.mjs"), pkg], { stdio: "ignore" });
  const manifest = fs.readFileSync(path.join(here, "../assemble-package.sh"), "utf8").match(/const manifest = (\{[\s\S]*?\n  \});/)[1];
  fs.writeFileSync(path.join(pkg, "package.json"), JSON.stringify(
    runInNewContext(`(${manifest})`, { process: { env: { VERSION: "0.0.0", FILAMENT_VERSION: "0.0.0" } } })
  ));
  for (const name of ["react", "react-dom", "scheduler"]) {
    fs.cpSync(path.join(moduleDir, "node_modules", name), path.join(modules, name), { recursive: true });
  }
  fs.writeFileSync(path.join(work, "package.json"), '{"private":true}');
  fs.mkdirSync(path.join(work, "public"));
  fs.writeFileSync(path.join(work, "public/cube.glb"), cubeGlb());
  fs.writeFileSync(path.join(work, "main.jsx"), APP);
  fs.writeFileSync(path.join(work, "index.html"), '<!doctype html><div id="root"></div><script type="module" src="/main.jsx"></script>');

  const { build, createServer, preview } = await import("vite");
  const { chromium } = await import("playwright-core");
  // Nx nests the dependency cache like this.
  const config = { root: work, cacheDir: path.join(modules, ".vite/apps/shop"), configFile: false, logLevel: "error", esbuild: { jsx: "automatic" } };
  const listen = { host: "127.0.0.1", port: 0 };
  const browser = await chromium.launch({ channel: "chrome", args: ["--enable-unsafe-swiftshader"] });
  t.after(() => browser.close());

  /** Vite answers 504 for the viewer's file: it bundled again, and is about to reload the page. */
  async function outdatedBundle(server) {
    try {
      const page = await browser.newPage();
      const status = (value) => page.waitForFunction((value) => document.getElementById("first")?.dataset.status === value, value, { timeout: 45_000 });
      let outdated = true;
      await page.route(/\/deps\/viewer-[^/]*\.js/, (route) =>
        outdated ? route.fulfill({ status: 504, body: "Outdated Optimize Dep" }) : route.continue());
      const refused = page.waitForResponse((response) => response.status() === 504, { timeout: 45_000 });
      await page.goto(server.resolvedUrls.local[0]);
      await refused;
      await page.waitForTimeout(500);
      assert.equal(await page.locator("#first").getAttribute("data-status"), "loading", "the page is about to reload");
      assert.deepEqual(await page.evaluate(() => window.errors), []);

      // No reload came: the error is real.
      await status("error");
      assert.match(await page.evaluate(() => window.errors[0]), /\/deps\/viewer-/);

      outdated = false;
      await page.reload();
      await status("ready");
      await page.close();
    } finally {
      await server.close();
    }
  }

  async function check(server) {
    try {
      const page = await browser.newPage({ deviceScaleFactor: 2 });
      const problems = [], log = [], requests = [];
      page.on("request", (request) => { if (request.url().startsWith("http")) requests.push(request.url()); });
      page.on("pageerror", (error) => problems.push(error.message));
      page.on("console", (message) => log.push(message.text()));
      page.on("response", (response) => { if (!response.ok()) log.push(`${response.status()} ${response.url()}`); });
      page.on("console", (message) => { if (/INVALID_OPERATION|Too many active/.test(message.text())) problems.push(message.text()); });
      await page.goto(server.resolvedUrls.local[0]);
      const status = (id, value) => page.waitForFunction(
        ([id, value]) => { const now = document.getElementById(id)?.dataset.status; return now === value || (now === "error" && "failed"); },
        [id, value], { timeout: 45_000 }
      ).then(async (result) => assert.notEqual(await result.jsonValue(), "failed")).catch(async () => assert.fail(`#${id} is not "${value}": ${JSON.stringify(log)} ${await page.locator("#root").innerHTML()}`));
      // The pixel at the middle of the canvas, read in the frame that drew it.
      const center = (id) => page.evaluate((id) => new Promise((resolve) => {
        const off = window.viewers[id].onFrame((canvas) => {
          const copy = Object.assign(document.createElement("canvas"), { width: canvas.width, height: canvas.height });
          const context = copy.getContext("2d");
          context.drawImage(canvas, 0, 0);
          off();
          resolve([...context.getImageData(canvas.width / 2, canvas.height / 2, 1, 1).data, canvas.width]);
        });
        window.viewers[id].requestRender();
      }), id);

      await status("first", "ready");
      await status("second", "ready");
      const before = await center("first");
      assert.equal(before[3], 255, "the cube covers the middle of a transparent canvas");
      assert.equal(before[4], 160, "80 CSS pixels at 2x are 160 pixels");

      // Only the second viewer leaves the viewport. A mirror subscribes to it
      // while it is parked, copies one frame and unsubscribes inside the draw.
      const counts = await page.evaluate(async () => {
        const { first, second } = window.viewers;
        const frames = [0, 0];
        [first, second].forEach((viewer, i) => {
          const renderer = viewer._renderer;
          const submit = renderer.endFrame.bind(renderer);
          renderer.endFrame = () => { submit(); frames[i]++; };
        });
        async function sample() {
          for (let i = 0; i < 3; i++) await new Promise(requestAnimationFrame);
          frames.fill(0);
          for (let i = 0; i < 8; i++) await new Promise(requestAnimationFrame);
          return frames.slice();
        }
        const visible = await sample();
        const host = document.getElementById("second");
        host.style.transform = "translateY(200vh)";
        const away = await sample();
        let copies = 0;
        const off = second.onFrame(canvas => {
          if (canvas.toDataURL().startsWith("data:image/png")) copies++;
          off();
        });
        const after = await sample();
        host.style.transform = "";
        const back = await sample();
        return { visible, away, copies, after, back };
      });
      t.diagnostic(`Two React viewers over 8 animation frames: ${JSON.stringify(counts)}`);
      assert.ok(counts.visible.every(Boolean) && counts.back.every(Boolean));
      assert.ok(counts.away[0] && counts.after[0], "the other viewer keeps drawing");
      assert.equal(counts.away[1], 0);
      assert.equal(counts.copies, 1);
      assert.equal(counts.after[1], 0);

      // The published 4.82.1 package blacks out one viewer when another is disposed.
      await page.evaluate(() => window.set({ second: false }));
      await page.waitForFunction(() => !document.getElementById("second"));
      // Watched from before the change: the cube can load between two polls.
      await page.evaluate(() => new Promise((loading) => {
        const first = document.getElementById("first");
        new MutationObserver(() => first.dataset.status === "loading" && loading()).observe(first, { attributes: true });
        window.set({ first: "/cube.glb?c" });
      }));
      await status("first", "ready");
      assert.equal(await page.locator("canvas").count(), 1);
      await page.evaluate(() => window.viewers.first.setMaterial("Paint", { baseColor: "#ff0000" }));
      const [red, green, blue, alpha] = await center("first");
      assert.ok(alpha === 255 && red > 60 && red > 3 * green && red > 3 * blue, `red after setMaterial: ${[red, green, blue, alpha]}`);

      // Bad input reaches onError: thrown in an effect, it would unmount the whole page.
      const canvas = await page.locator("#first canvas").elementHandle();
      await page.evaluate(() => window.set({ background: "tomato" }));
      await page.waitForFunction(() => window.errors.some((message) => message.includes("tomato")));
      assert.equal(await page.locator("#first").getAttribute("data-status"), "ready", "the model is still there");
      await page.evaluate(() => window.set({ background: "#0f0" }));
      await page.evaluate(() => window.set({ background: undefined }));
      assert.ok(await canvas.evaluate((element) => element.isConnected), "a background does not rebuild the viewer");
      assert.deepEqual(await page.evaluate(() => window.errors.length), 1);
      await page.evaluate(() => window.set({ background: "#f80", studio: "dark" }));
      await page.waitForFunction(() => performance.getEntriesByType("resource").some((entry) => entry.name.includes("studio_showroom_dark")));
      await status("first", "ready");
      // The lighting is in the package: an app asks nobody else for it.
      const own = new URL(server.resolvedUrls.local[0]).origin;
      assert.deepEqual(requests.filter((url) => !url.startsWith(own)), []);
      assert.ok(requests.some((url) => url.includes("neutral_ibl")), "the default lighting is loaded");
      assert.ok(!log.some((line) => line.includes("_ibl")), JSON.stringify(log));

      await page.evaluate(() => window.set({ first: "/missing/cube.glb" }));
      await status("first", "error");
      assert.match(await page.locator("#first [role=alert]").textContent(), /^Failed: /);
      assert.deepEqual(problems, []);
      assert.deepEqual(await page.evaluate(() => [typeof window.SceneView, typeof window.Filament]), ["undefined", "undefined"]);
      await page.close();
    } finally {
      await server.close();
    }
  }

  // As @vitejs/plugin-react does: Vite's scan does not see the import that JSX compiles to. Found
  // while the page loads, it makes Vite bundle again, drop the first files and reload the page.
  const optimizeDeps = { include: ["react/jsx-dev-runtime"] };
  await t.test("vite dev", async () => check(await (await createServer({ ...config, optimizeDeps, server: listen })).listen()));
  await t.test("vite dev, while Vite bundles again", async () =>
    outdatedBundle(await (await createServer({ ...config, optimizeDeps, server: listen })).listen()));
  await t.test("vite build", async () => {
    await build(config);
    await check(await preview({ ...config, preview: listen }));
  });
});
