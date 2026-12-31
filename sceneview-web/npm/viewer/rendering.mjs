// Exercise both standalone <script> viewers against their own Filament WASM.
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
  // Observe Filament directly. A subscription would itself keep the loop awake.
  const probe = await page.evaluateHandle(async main => {
    const canvas = document.querySelector("canvas");
    const p = { main, canvas, frames: 0, executions: 0, lights: 0, skies: 0, textures: new Set() };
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
      if (this.canvas === canvas && texture) p.textures.add(texture);
    });
    observe(gl, "deleteTexture", (_, texture) => p.textures.delete(texture));
    Filament.init([], () => observe(Filament.Engine, "create", engine => {
      if (engine.context.canvas !== canvas) return;
      observe(engine, "execute", () => p.executions++);
      observe(engine, "createCamera", camera => { p.camera = camera; });
      observe(engine, "createRenderer", renderer => {
        p.renderer = renderer;
        observe(renderer, "endFrame", () => {
          p.frames++;
          p.eye = [...p.camera.getPosition()];
          if (!p.firstEye) [p.firstEye, p.firstEyeAt] = [p.eye, performance.now()];
        });
      });
      observe(engine, "createScene", scene => {
        p.scene = scene;
        observe(scene, "setIndirectLight", () => p.lights++);
        observe(scene, "setSkybox", () => p.skies++);
      });
    }));
    const wait = p.wait = async n => { while (n--) await new Promise(requestAnimationFrame); };
    p.scroll = async away => { scrollTo(0, away ? innerHeight : 0); await wait(4); };
    p.sample = async (active, step) => {
      const { frames, executions } = p;
      for (let i = 0; i < 8; i++) {
        step?.(i);
        await wait(1);
      }
      const drawn = p.frames - frames, executed = p.executions - executions;
      if (active ? drawn < 2 || drawn > 8 : drawn || executed) {
        throw Error(`Expected ${active ? "one loop" : "no work"}, got ${drawn} draws and ${executed} executions`);
      }
      return drawn;
    };
    const viewer = p.viewer = main ? await sceneview.createViewer("model") : await SceneView.create("model");
    // Fail the replacement in the same task, before the neutral IBL can arrive.
    const fetch = window.fetch;
    window.fetch = async () => new Response(null, { status: 503 });
    if (main) viewer.setEnvironment("/offline.ktx");
    else viewer.loadEnvironment("/offline.ktx").catch(() => {});
    window.fetch = fetch;
    // Read a nonempty canvas below the fold before either observer has fired.
    scrollTo(0, innerHeight);
    canvas.style.height = "96px";
    viewer.setBackgroundColor(0, 0, 0, 1);
    const before = p.frames;
    canvas.toDataURL();
    p.early = p.frames - before;
    canvas.style.height = "0";
    scrollTo(0, 0);
    if (main) viewer.addCubeNode(1);
    else viewer.createBox([0, 0, 0], [1, 1, 1], [1, 0, 0, 1]);
    return p;
  }, main);
  const check = (name, sample, verify) => t.test(name, async t => {
    const result = await probe.evaluate(sample);
    t.diagnostic(JSON.stringify(result));
    verify?.(result);
  });
  await check("a snapshot before the first observer callback draws the new background",
    p => p.early, drawn => assert.equal(drawn, 1));
  await check("a canvas mounted at zero height follows its panel without scrolling", async p => {
    const samples = [];
    for (const height of [0, 96, 0]) {
      p.canvas.style.height = height + "px";
      await p.wait(4);
      if (!height) p.viewer.requestRender();
      samples.push(await p.sample(height > 0));
    }
    p.canvas.style.height = "96px";
    return samples;
  });
  if (main) assert.match(errors.shift() || "", /Error loading IBL from \/offline.ktx/);
  await page.waitForFunction(p => p.lights && p.scene.getRenderableCount() && p.frames >= 12, probe);
  await check("a failed replacement keeps the initial neutral light", p => p.lights, n => assert.equal(n, 1));

  const swap = async sky => {
    const { lights, skies } = await probe.evaluate(async ({ viewer, lights, skies, main }, sky) => {
      const url = "/neutral_ibl.ktx?" + lights;
      if (sky) viewer.setEnvironmentWithSkybox(url, "/neutral_skybox.ktx");
      if (main) viewer.setEnvironment(url);
      else await viewer.loadEnvironment(url);
      return { lights, skies };
    }, sky);
    // The light-only request must leave a pending skybox intact.
    await page.waitForFunction(({ p, lights, skies, sky }) =>
      p.lights > lights && (!sky || p.skies > skies), { p: probe, lights, skies, sky });
  };
  const checkSwaps = async (t, sky = false) => {
    const textures = () => probe.evaluate(async p => { await p.wait(6); return p.textures.size; });
    if (sky) await swap(true);
    const before = await textures();
    for (let i = 0; i < (sky ? 2 : 20); i++) await swap(sky);
    const after = await textures();
    t.diagnostic(`Live GL textures: ${before} -> ${after}`);
    assert.ok(before > 0);
    assert.equal(after, before);
  };
  await t.test("20 IBL swaps release their textures", t => checkSwaps(t));
  await check("removing a light takes it out of the Filament scene", ({ main, scene, viewer }) => {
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
  }, counts => assert.deepEqual(counts, [counts[0], counts[0] + 1, counts[0]]));

  await check("scrolling and tab visibility suspend the loop and preserve the pose", async p => {
    const tab = hidden => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: hidden ? "hidden" : "visible" });
      document.dispatchEvent(new Event("visibilitychange"));
      return p.sample(!hidden);
    };
    const visible = await p.sample(true);
    await p.scroll(true);
    const eye = p.eye, away = await p.sample(false);
    p.firstEye = null;
    const shownAt = performance.now();
    await p.scroll(false);
    // A slow machine draws its first frame late: the turntable (30 degrees a second) turns meanwhile, as it should.
    const turned = (p.firstEyeAt - shownAt) / 1000 * Math.PI / 6;
    const jump = Math.hypot(...eye.map((v, i) => v - p.firstEye[i])) / Math.hypot(...eye) - turned;
    return { visible, away, jump, back: await p.sample(true), hidden: await tab(true), shown: await tab(false) };
  }, ({ jump }) => assert.ok(jump < 0.02, "no catch-up rotation"));
  await check("driving the camera off-screen does not draw", async ({ viewer, scroll, sample, main }) => {
    await scroll(true);
    return sample(false, i => main ? viewer.setCameraOrbit(i, 1, 3) : viewer.setCameraOrbit({ angle: i }));
  });
  if (!main) await check("only the downloaded lighting primes a full-page screenshot", async p => {
    const bands = Array(27).fill(0.25);
    p.viewer.setEnvironmentSH(bands); // Flush the old KTX upload before counting engine.execute().
    await p.sample(false, i => p.viewer.setEnvironmentSH(bands, 40000 + i));
    const before = p.frames;
    await p.viewer.loadEnvironment("/neutral_ibl.ktx");
    await p.wait(12);
    return p.frames - before;
  }, drawn => assert.equal(drawn, 1));

  if (!main) await check("only the last unsubscribe parks an off-screen mirror", async ({ viewer, sample, wait }) => {
    let copies = 0;
    const first = viewer.onFrame(() => {});
    const second = viewer.onFrame(() => copies++);
    first();
    await wait(6);
    second();
    return { copies, after: await sample(false) };
  }, ({ copies }) => assert.ok(copies > 1));
  if (!main) await check("an ended video retries its last frame after a failed upload on resume", async p => {
    const { viewer, canvas, scroll } = p;
    const video = Object.assign(document.createElement("canvas"), { currentTime: 0, readyState: 4, pause() {} });
    const source = document.createElement("canvas");
    const entity = await viewer._createTexturedQuad(source, [0, 0, 0], [1, 1]);
    const texture = Filament.Texture.prototype, upload = texture.setImage, copies = [];
    let failures = 2, attemptsAtSix = 0;
    texture.setImage = function (...args) {
      // Each copy tries the existing texture, then a replacement. Only time 5 recovers.
      if (video.currentTime === 5 && failures-- > 0) throw Error("transient upload failure");
      if (video.currentTime === 6) {
        attemptsAtSix++;
        throw Error("persistent upload failure");
      }
      const result = upload.apply(this, args);
      copies.push(video.currentTime);
      return result;
    };
    viewer._videoElements.set(entity, { video, ctx: source.getContext("2d"), canvas: source, lastFrameTime: 0 });
    viewer._startVideoFrameLoop(entity);
    await p.wait(2);
    Object.assign(video, { paused: true, currentTime: 2 });
    canvas.toDataURL();
    Object.assign(video, { ended: true, currentTime: 5 });
    await scroll(false);
    await scroll(true);
    video.currentTime = 6;
    await scroll(false);
    const resumed = await p.sample(true);
    texture.setImage = upload;
    viewer.removeNode(entity);
    await scroll(true);
    return { copies, attemptsAtSix, resumed };
  }, ({ copies, attemptsAtSix }) => {
    assert.deepEqual(copies, [2, 5]);
    assert.equal(attemptsAtSix, 4, "one failed copy and one retry");
  });

  await check("a snapshot draws the model even when Filament suggests skipping", async p => {
    const { renderer, frames } = p;
    const begin = renderer.beginFrame;
    renderer.beginFrame = function (chain) { begin.call(this, chain); return false; };
    const image = new Image();
    image.src = p.canvas.toDataURL();
    renderer.beginFrame = begin;
    await image.decode();
    const ctx = document.createElement("canvas").getContext("2d");
    ctx.drawImage(image, 0, 0);
    const pixel = n => [...ctx.getImageData(n, n, 1, 1).data];
    return { drawn: p.frames - frames, center: pixel(48), corner: pixel(1), after: await p.sample(false) };
  }, ({ drawn, center, corner }) => {
    assert.equal(drawn, 1);
    assert.ok(center[3] && center[0] > corner[0] + 40);
  });

  await check("captureStream keeps the viewer rendering off-screen even after stop", async p => {
    const track = p.canvas.captureStream(30).getVideoTracks()[0];
    const reader = new MediaStreamTrackProcessor({ track }).readable.getReader();
    const timestamp = async () => {
      const { value } = await reader.read();
      const time = value?.timestamp;
      value?.close();
      return time;
    };
    const pair = Promise.all([timestamp(), timestamp()]);
    const [live, times] = await Promise.all([p.sample(true), Promise.race([pair, p.wait(60)])]);
    p.canvas.style.height = "0";
    p.viewer.setPixelRatio?.(1);
    const height = p.canvas.height;
    p.canvas.style.height = "96px";
    await reader.cancel();
    track.stop();
    await p.wait(3);
    return { live, times, height, after: await p.sample(true) };
  }, ({ times, height }) => {
    assert.ok(times[1] > times[0]);
    assert.equal(height, 96);
  });
  if (main) await t.test("a skybox survives a newer light and releases its texture", t => checkSwaps(t, true));
  if (main) await check("a manual stop survives scrolling and a second viewer", async ({ viewer, sample }) => {
    viewer.stopRendering();
    scrollTo(0, 0);
    document.body.appendChild(document.createElement("canvas")).id = "sibling";
    const sibling = await sceneview.createViewer("sibling");
    const stopped = await sample(false);
    sibling.dispose();
    viewer.startRendering();
    return { stopped, resumed: await sample(true) };
  });
  assert.ok(await probe.evaluate(({ canvas, viewer }) => {
    viewer.dispose();
    viewer.dispose();
    return ["toDataURL", "toBlob", "captureStream"].every(name => !Object.hasOwn(canvas, name));
  }), "disposing restores the native canvas methods");
  assert.deepEqual(errors, []);
}
