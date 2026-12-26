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
      <style>body { height: 300vh }</style><canvas id="model" width="96" height="96"></canvas>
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
    const gl = WebGL2RenderingContext.prototype;
    const create = gl.createTexture, destroy = gl.deleteTexture;
    gl.createTexture = function () {
      const texture = create.call(this);
      if (this.canvas === canvas && texture) probe.textures.add(texture);
      return texture;
    };
    gl.deleteTexture = function (texture) {
      probe.textures.delete(texture);
      return destroy.call(this, texture);
    };
    function observe(object, name, after) {
      const original = object[name];
      object[name] = function (...args) {
        const result = original.apply(this, args);
        after(result, ...args);
        return result;
      };
    }
    Filament.init([], () => {
      observe(Filament.Engine, "create", engine => {
        if (engine.context.canvas !== canvas) return;
        observe(engine, "execute", () => probe.executions++);
        observe(engine, "createRenderer", renderer => {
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
    probe.replace = async (url, sky) => {
      const { lights, skies, viewer } = probe;
      if (!main) return viewer.loadEnvironment(url);
      if (sky) viewer.setEnvironmentWithSkybox(url, sky);
      else viewer.setEnvironment(url);
      for (let i = 0; i < 180; i++) {
        if (probe.lights > lights && (!sky || probe.skies > skies)) return;
        await probe.wait(1);
      }
      throw new Error("Lighting did not load: " + url);
    };
    probe.count = async n => {
      const { frames, executions } = probe;
      await probe.wait(n);
      return { drawn: probe.frames - frames, executions: probe.executions - executions };
    };
  }, main);
  await page.waitForFunction(() => probe.lights && probe.scene.getRenderableCount() && probe.frames >= 12,
    null, { timeout: 90_000 }).catch(error => assert.fail([error.message, ...errors].join("\n")));

  await t.test("replacing lighting releases the GL textures", async t => {
    const [before, after] = await page.evaluate(async () => {
      const { replace, textures, wait } = probe;
      const settled = async () => { await wait(6); return textures.size; };
      const before = await settled();
      for (let i = 0; i < 20; i++) await replace("/neutral_ibl.ktx?" + i);
      return [before, await settled()];
    });
    t.diagnostic(`Live GL textures before and after 20 environments: ${before} -> ${after}`);
    assert.ok(before > 0);
    assert.equal(after, before);
  });

  if (main) await t.test("a skybox releases its own texture on replacement", async () => {
    const sizes = await page.evaluate(async () => {
      const sizes = [];
      for (let i = 0; i < 3; i++) {
        await probe.replace("/neutral_ibl.ktx", "/neutral_skybox.ktx");
        await probe.wait(6);
        sizes.push(probe.textures.size);
      }
      return sizes;
    });
    assert.equal(sizes[0], sizes.at(-1), JSON.stringify(sizes));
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

  const parked = { drawn: 0, executions: 0 };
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

  await t.test("an off-screen snapshot has pixels and leaves the loop asleep", async () => {
    const snapshot = await page.evaluate(async () => {
      const image = new Image();
      image.src = probe.canvas.toDataURL();
      await image.decode();
      const ctx = document.createElement("canvas").getContext("2d");
      ctx.drawImage(image, 0, 0);
      return { pixel: [...ctx.getImageData(1, 1, 1, 1).data], after: await probe.count(6) };
    });
    assert.ok(snapshot.pixel[3] && snapshot.pixel[2], JSON.stringify(snapshot.pixel));
    assert.deepEqual(snapshot.after, parked);
  });

  await t.test("off-screen capture lasts until the final track stops", async () => {
    const result = await page.evaluate(async () => {
      const { canvas, wait, count } = probe;
      const first = canvas.captureStream(30).getVideoTracks()[0];
      const second = canvas.captureStream().getVideoTracks()[0];
      first.stop();
      const reader = new MediaStreamTrackProcessor({ track: second }).readable.getReader();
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
      second.stop();
      await wait(3);
      return { live, times, after: await count(6) };
    });
    assert.ok(result.live.drawn > 1, JSON.stringify(result));
    assert.ok(result.times[1] > result.times[0], JSON.stringify(result));
    assert.deepEqual(result.after, parked);
  });

  await t.test("a recording still advances when a hidden tab suspends rAF", async () => {
    const result = await page.evaluate(async () => {
      const raf = window.requestAnimationFrame;
      const track = probe.canvas.captureStream(30).getVideoTracks()[0];
      const start = probe.frames;
      try {
        window.requestAnimationFrame = () => 0;
        probe.hideTab(true);
        for (let i = 0; i < 60 && probe.frames < start + 3; i++) {
          await new Promise(resolve => setTimeout(resolve, 50));
        }
      } finally {
        track.stop();
        window.requestAnimationFrame = raf;
        probe.hideTab(false);
      }
      return { drawn: probe.frames - start, after: await probe.count(6) };
    });
    assert.ok(result.drawn >= 3, JSON.stringify(result));
    assert.deepEqual(result.after, parked);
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
