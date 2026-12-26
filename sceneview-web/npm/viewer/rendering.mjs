// Exercise both standalone <script> viewers against their own Filament WASM.
// Counting onFrame subscriptions here would itself keep an off-screen viewer awake.
import assert from "node:assert/strict";
import path from "node:path";
import { fileURLToPath } from "node:url";

const site = fileURLToPath(new URL("../../../website-static/", import.meta.url));

export async function checkScriptViewer(t, bundle, filament = path.join(site, "js/filament")) {
  const { chromium } = await import("playwright-core");
  const main = !!bundle;
  const browser = await chromium.launch({ channel: "chrome", args: ["--enable-unsafe-swiftshader"] });
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 320, height: 240 } });
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  page.on("console", m => { if (m.type() === "error" || /INVALID_OPERATION/.test(m.text())) errors.push(m.text()); });
  await page.route("**/*", route => {
    const file = path.basename(new URL(route.request().url()).pathname);
    if (!file) return route.fulfill({ contentType: "text/html", body: `<!doctype html>
      <style>body { height: 300vh } #model { display: block; width: 96px; height: 0 }</style>
      <canvas id="model" width="96" height="96"></canvas>
      <script src="/filament.js"></script><script src="/viewer.js"></script>` });
    const files = {
      "viewer.js": bundle || path.join(site, "js/sceneview.js"),
      "filament.js": path.join(filament, "filament.js"),
      "filament.wasm": path.join(filament, "filament.wasm"),
      "neutral_ibl.ktx": path.join(site, "environments/neutral_ibl.ktx"),
      "neutral_skybox.ktx": path.join(site, "assets/environments/neutral_skybox.ktx"),
    };
    return files[file] ? route.fulfill({ path: files[file], headers: { "Access-Control-Allow-Origin": "*" } }) : route.abort();
  });
  await page.goto("http://localhost/");
  await page.evaluate(async main => {
    const canvas = document.querySelector("canvas");
    const probe = window.probe = { canvas, frames: 0, executions: 0, textures: new Set(), lights: 0, skies: 0 };
    function observe(object, name, after) {
      const original = object[name];
      object[name] = function (...args) {
        const result = original.apply(this, args);
        after.call(this, result, ...args);
        return result;
      };
    }
    const gl = WebGL2RenderingContext.prototype;
    observe(gl, "createTexture", function (texture) {
      if (this.canvas === canvas && texture) probe.textures.add(texture);
    });
    observe(gl, "deleteTexture", (_, texture) => probe.textures.delete(texture));
    Filament.init([], () => {
      observe(Filament.Engine, "create", engine => {
        if (engine.context.canvas !== canvas) return;
        observe(engine, "execute", () => probe.executions++);
        observe(engine, "createRenderer", renderer => {
          probe.renderer = renderer;
          observe(renderer, "endFrame", () => {
            probe.frames++;
            probe.eye = [...probe.camera.getPosition()];
            probe.firstEye ??= probe.eye;
          });
        });
        observe(engine, "createCamera", camera => { probe.camera = camera; });
        observe(engine, "createScene", scene => {
          probe.scene = scene;
          observe(scene, "setIndirectLight", () => probe.lights++);
          observe(scene, "setSkybox", () => probe.skies++);
        });
      });
    });
    probe.viewer = main ? await sceneview.createViewer("model") : await SceneView.create("model");
    if (main) probe.viewer.addCubeNode(1);
    else probe.viewer.createBox([0, 0, 0], [1, 1, 1], [1, 0, 0, 1]);
    probe.wait = async n => { while (n--) await new Promise(requestAnimationFrame); };
    // Headless tabs stay foregrounded. Drive the document signal independently
    // of rAF, so browser throttling alone cannot make the idle test pass.
    probe.hideTab = hidden => {
      if (hidden) Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
      else delete document.visibilityState;
      document.dispatchEvent(new Event("visibilitychange"));
    };
    probe.replace = async sky => {
      const { lights, skies, viewer } = probe;
      const url = "/neutral_ibl.ktx?" + lights;
      if (!main) return viewer.loadEnvironment(url);
      if (sky) viewer.setEnvironmentWithSkybox("/neutral_ibl.ktx", sky);
      // Replacing only the light must leave the pending skybox intact.
      viewer.setEnvironment(url);
      for (let i = 0; i < 180; i++) {
        if (probe.lights > lights && (!sky || probe.skies > skies)) return;
        await probe.wait(1);
      }
      throw new Error("Missing environment for " + (sky || url));
    };
    probe.count = async n => {
      const { frames, executions } = probe;
      await probe.wait(n);
      return { drawn: probe.frames - frames, executions: probe.executions - executions };
    };
  }, main);
  const parked = { drawn: 0, executions: 0 };
  await t.test("a canvas mounted at zero height follows its panel without scrolling", async t => {
    const samples = await page.evaluate(async () => {
      const sample = async height => {
        probe.canvas.style.height = height + "px";
        await probe.wait(3);
        if (!height) probe.viewer.requestRender(); // A load can finish while collapsed.
        return probe.count(8);
      };
      return [await sample(0), await sample(96), await sample(0)];
    });
    t.diagnostic(`CSS heights 0, 96, 0: ${JSON.stringify(samples)}`);
    assert.deepEqual(samples[0], parked);
    assert.ok(samples[1].drawn > 1);
    assert.deepEqual(samples[2], parked);
  });
  await page.evaluate(() => { probe.canvas.style.height = "96px"; });
  await page.waitForFunction(() => probe.lights && probe.scene.getRenderableCount() && probe.frames >= 12,
    null, { timeout: 90_000 }).catch(error => assert.fail([error.message, ...errors].join("\n")));

  await t.test("replacing lighting releases the GL textures", async t => {
    const [before, after] = await page.evaluate(async () => {
      const { replace, textures, wait } = probe;
      const settled = async () => { await wait(6); return textures.size; };
      const before = await settled();
      for (let i = 0; i < 20; i++) await replace();
      return [before, await settled()];
    });
    t.diagnostic(`Live GL textures before and after 20 environments: ${before} -> ${after}`);
    assert.ok(before > 0);
    assert.equal(after, before);
  });

  await t.test("removing a light takes it out of the Filament scene", async t => {
    const counts = await page.evaluate(main => {
      const { scene, viewer } = probe;
      const before = scene.getLightCount();
      const light = main ? viewer.addLightNode("point") : viewer.addLight({ type: "point" });
      const added = scene.getLightCount();
      viewer.removeNode(light);
      if (main) {
        light.destroy();
        const group = viewer.addNode();
        group.addChild(viewer.addLightNode("spot"));
        viewer.removeNode(group);
      }
      return [before, added, scene.getLightCount()];
    }, main);
    t.diagnostic(`Filament lights before, added, removed: ${counts.join(" -> ")}`);
    assert.deepEqual(counts, [counts[0], counts[0] + 1, counts[0]]);
  });

  await t.test("scrolling and tab visibility suspend the loop and preserve the pose", async t => {
    const counts = await page.evaluate(async () => {
      const { wait, count } = probe;
      const visible = await count(12);
      scrollTo(0, innerHeight);
      await wait(4);
      const eye = probe.eye;
      const away = await count(12);
      probe.firstEye = null;
      scrollTo(0, 0);
      const back = await count(12);
      const jump = Math.hypot(...eye.map((v, i) => v - probe.firstEye[i])) / Math.hypot(...eye);
      probe.hideTab(true);
      const hidden = await count(12);
      probe.hideTab(false);
      const shown = await count(12);
      return { visible, away, back, jump, hidden, shown };
    });
    t.diagnostic(`12 animation frames per sample: ${JSON.stringify(counts)}`);
    for (const sample of [counts.visible, counts.back, counts.shown]) {
      assert.ok(sample.drawn > 1 && sample.drawn <= 12, "one active render loop");
    }
    assert.deepEqual(counts.away, parked);
    assert.deepEqual(counts.hidden, parked);
    assert.ok(counts.jump < 0.02, "no catch-up rotation on the first frame back");
  });
  await page.evaluate(async () => { scrollTo(0, innerHeight); await probe.wait(4); });

  if (!main) await t.test("only the last unsubscribe parks an off-screen mirror", async () => {
    const result = await page.evaluate(async () => {
      let copies = 0;
      const first = probe.viewer.onFrame(() => {});
      const second = probe.viewer.onFrame(() => copies++);
      first();
      await probe.wait(6);
      second();
      return { copies, after: await probe.count(6) };
    });
    assert.ok(result.copies > 1);
    assert.deepEqual(result.after, parked);
  });

  if (!main) await t.test("snapshots and resuming copy a video that paused or ended off-screen", async () => {
    const copies = await page.evaluate(async () => {
      const { viewer, canvas, wait } = probe;
      const video = { currentTime: 0, readyState: 4 }, copies = [];
      const ctx = { drawImage: () => copies.push(video.currentTime) };
      viewer._videoElements.set(1, { video, ctx, canvas, lastFrameTime: 0 });
      viewer._startVideoFrameLoop(1);
      await wait(2);
      Object.assign(video, { paused: true, currentTime: 2 });
      canvas.toDataURL();
      Object.assign(video, { ended: true, currentTime: 5 });
      scrollTo(0, 0);
      await wait(5);
      viewer._videoElements.delete(1);
      scrollTo(0, innerHeight);
      await wait(4);
      return copies;
    });
    assert.deepEqual(copies, [2, 5]);
  });

  await t.test("an off-screen snapshot draws the model even when Filament suggests skipping", async t => {
    const snapshot = await page.evaluate(async () => {
      const { renderer, frames } = probe;
      const begin = renderer.beginFrame;
      renderer.beginFrame = function (chain) { begin.call(this, chain); return false; };
      const image = new Image();
      image.src = probe.canvas.toDataURL();
      renderer.beginFrame = begin;
      const drawn = probe.frames - frames;
      await image.decode();
      const ctx = document.createElement("canvas").getContext("2d");
      ctx.drawImage(image, 0, 0);
      const pixel = n => [...ctx.getImageData(n, n, 1, 1).data];
      return { drawn, center: pixel(48), corner: pixel(1), after: await probe.count(6) };
    });
    t.diagnostic(JSON.stringify(snapshot));
    assert.equal(snapshot.drawn, 1);
    assert.ok(snapshot.center[3]);
    // Both the white cube and the red box have a brighter red channel than the backdrop.
    assert.ok(snapshot.center[0] > snapshot.corner[0] + 40);
    assert.deepEqual(snapshot.after, parked);
  });

  await t.test("captureStream keeps the viewer rendering off-screen even after stop", async () => {
    const result = await page.evaluate(async () => {
      const { canvas, wait, count } = probe;
      const track = canvas.captureStream(30).getVideoTracks()[0];
      const reader = new MediaStreamTrackProcessor({ track }).readable.getReader();
      const times = [];
      async function readFrames() {
        while (times.length < 2) {
          const { value } = await reader.read();
          if (!value) return;
          times.push(value.timestamp);
          value.close();
        }
      }
      const [live] = await Promise.all([count(8), Promise.race([readFrames(), wait(60)])]);
      await reader.cancel();
      track.stop();
      await wait(3);
      return { live, times, after: await count(6) };
    });
    assert.ok(result.live.drawn > 1, JSON.stringify(result));
    assert.ok(result.times[1] > result.times[0], JSON.stringify(result));
    assert.ok(result.after.drawn > 1, JSON.stringify(result));
  });

  if (main) await t.test("a skybox survives a newer light and releases its texture on replacement", async () => {
    const sizes = await page.evaluate(async () => {
      const sizes = [];
      for (let i = 0; i < 3; i++) {
        await probe.replace("/neutral_skybox.ktx");
        await probe.wait(6);
        sizes.push(probe.textures.size);
      }
      return sizes;
    });
    assert.equal(sizes[0], sizes.at(-1), JSON.stringify(sizes));
  });

  if (main) await t.test("a manual stop survives scrolling and a second viewer", async () => {
    const result = await page.evaluate(async () => {
      probe.viewer.stopRendering();
      scrollTo(0, 0);
      const canvas = document.body.appendChild(document.createElement("canvas"));
      canvas.id = "sibling";
      canvas.width = canvas.height = 64;
      const sibling = await sceneview.createViewer("sibling");
      const stopped = await probe.count(6);
      sibling.dispose();
      probe.viewer.startRendering();
      return { stopped, resumed: await probe.count(6) };
    });
    assert.deepEqual(result.stopped, parked);
    assert.ok(result.resumed.drawn);
  });
  assert.ok(await page.evaluate(async () => {
    const { canvas, viewer, wait } = probe;
    viewer.dispose();
    viewer.dispose();
    scrollTo(0, 0);
    await wait(3);
    return ["toDataURL", "toBlob", "captureStream"].every(name => !Object.hasOwn(canvas, name));
  }), "disposing restores the native canvas methods");
  assert.deepEqual(errors, []);
}
