import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { Page } from '@playwright/test';
import { test, expect, sampleCanvas, assertCanvasContextAlive } from './helpers';
import { openModelWidget, serveSceneViewCdn } from './sceneview-cdn';

/**
 * SceneView Web — COMPILED Kotlin/JS bundle in-browser smoke test (#2410).
 *
 * The rest of the web-demo (render.spec / catalog.spec) drives the
 * hand-authored plain-JS `js/sceneview.js`. That left the actual published
 * artifact — the Kotlin/JS bundle shipped to npm + the CDN as
 * `sceneview-web@<v>/sceneview-web.js` — with ZERO in-browser coverage: the
 * `jsTest` (Karma) suite stubs the Filament externals, so an init-path crash
 * that only happens against the real Filament WASM module is invisible to CI.
 *
 * That gap hid a hard init crash: `SceneView.create()` did
 * `js("Filament.EntityManager.get().create()") as Entity`, and the Kotlin `as`
 * cast against the `external class Entity` compiled to `tmp instanceof Entity`.
 * `Entity` is not a runtime constructor in Filament.js (entities are integers),
 * so the right-hand side was `undefined` → `TypeError: Right-hand side of
 * 'instanceof' is not an object`. `SceneView.create()` swallowed it into a
 * `console.error`, so `createViewer().then(...)` never settled and every
 * consumer of the bundle hung forever on a blank canvas.
 *
 * This spec loads the bundle the way a real consumer does (a bare page with
 * `filament.js` + `sceneview-web.js`, see `site/kotlin-bundle/index.html`) and
 * asserts the viewer Promise actually RESOLVES and renders.
 *
 * The bundle + a version-matched filament.js/.wasm are staged into
 * `site/kotlin-bundle/` by `.claude/scripts/web-bundle-smoke.sh` (build
 * `:sceneview-web:jsBrowserProductionWebpack` + copy). When they are NOT staged
 * — e.g. a node-only run that has no JDK —
 * the whole describe self-skips so it never red-blocks a context that simply
 * could not produce the artifact. The real gate runs in
 * `.github/checks/web.sh` (gradle + node) and locally via that script.
 */

const BUNDLE_PATH = join(__dirname, '..', 'site', 'kotlin-bundle', 'sceneview-web.js');
const BUNDLE_STAGED = existsSync(BUNDLE_PATH);

/**
 * A UV-sphere GLB of `radius` metres centred on `center`, flat orange. On the optical axis a
 * sphere's silhouette is a circle whatever the orbit angle, so the bounding box of its pixels
 * measures centring and on-screen size without perspective bias (#3880).
 */
function sphereGlb(center: number[], radius: number, seg = 24, rings = 16): Buffer {
  const pos: number[] = [];
  const nor: number[] = [];
  const idx: number[] = [];
  for (let r = 0; r <= rings; r++) {
    const phi = (Math.PI * r) / rings;
    for (let s = 0; s <= seg; s++) {
      const th = (2 * Math.PI * s) / seg;
      const n = [Math.sin(phi) * Math.cos(th), Math.cos(phi), Math.sin(phi) * Math.sin(th)];
      nor.push(...n);
      pos.push(center[0] + radius * n[0], center[1] + radius * n[1], center[2] + radius * n[2]);
    }
  }
  for (let r = 0; r < rings; r++) {
    for (let s = 0; s < seg; s++) {
      const a = r * (seg + 1) + s;
      const b = a + seg + 1;
      idx.push(a, a + 1, b, b, a + 1, b + 1);
    }
  }
  return meshGlb(pos, nor, idx, center, radius, [0.9, 0.35, 0.1, 1], 0.8);
}

function meshGlb(pos: number[], nor: number[], idx: number[], center: number[], radius: number,
                 baseColorFactor: number[], roughnessFactor: number): Buffer {
  const count = pos.length / 3;
  const posBuf = Buffer.from(new Float32Array(pos).buffer);
  const norBuf = Buffer.from(new Float32Array(nor).buffer);
  const idxBuf = Buffer.from(new Uint16Array(idx).buffer);
  const bin = Buffer.concat([posBuf, norBuf, idxBuf, Buffer.alloc((4 - (idxBuf.length % 4)) % 4)]);
  const json = {
    asset: { version: '2.0', generator: 'kotlin-bundle.spec' },
    scene: 0,
    scenes: [{ nodes: [0] }],
    nodes: [{ mesh: 0 }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0, NORMAL: 1 }, indices: 2, material: 0 }] }],
    materials: [
      { pbrMetallicRoughness: { baseColorFactor, metallicFactor: 0, roughnessFactor } },
    ],
    buffers: [{ byteLength: bin.length }],
    bufferViews: [
      { buffer: 0, byteOffset: 0, byteLength: posBuf.length, target: 34962 },
      { buffer: 0, byteOffset: posBuf.length, byteLength: norBuf.length, target: 34962 },
      { buffer: 0, byteOffset: posBuf.length + norBuf.length, byteLength: idxBuf.length, target: 34963 },
    ],
    accessors: [
      {
        bufferView: 0,
        componentType: 5126,
        count,
        type: 'VEC3',
        min: center.map((c) => c - radius),
        max: center.map((c) => c + radius),
      },
      { bufferView: 1, componentType: 5126, count, type: 'VEC3' },
      { bufferView: 2, componentType: 5123, count: idx.length, type: 'SCALAR' },
    ],
  };
  let jsonBuf = Buffer.from(JSON.stringify(json));
  jsonBuf = Buffer.concat([jsonBuf, Buffer.alloc((4 - (jsonBuf.length % 4)) % 4, 0x20)]);
  const chunk = (len: number, type: number) => {
    const b = Buffer.alloc(8);
    b.writeUInt32LE(len, 0);
    b.writeUInt32LE(type, 4);
    return b;
  };
  const header = Buffer.alloc(12);
  header.writeUInt32LE(0x46546c67, 0); // "glTF"
  header.writeUInt32LE(2, 4);
  header.writeUInt32LE(12 + 8 + jsonBuf.length + 8 + bin.length, 8);
  return Buffer.concat([header, chunk(jsonBuf.length, 0x4e4f534a), jsonBuf, chunk(bin.length, 0x004e4942), bin]);
}

// The same 100 mm cube in four independent encodings. Each face has its own normal.
function cubeFiles(withObjNormals = false) {
  const corners = [[0, 0, 0], [100, 0, 0], [100, 100, 0], [0, 100, 0],
                   [0, 0, 100], [100, 0, 100], [100, 100, 100], [0, 100, 100]];
  const faces = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 4, 7, 3], [1, 2, 6, 5], [0, 1, 5, 4], [3, 7, 6, 2]];
  const normals = [[0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0], [0, -1, 0], [0, 1, 0]];
  const points = faces.flatMap(face => face.map(i => corners[i]));
  const indices = faces.flatMap((_, i) => [0, 1, 2, 0, 2, 3].map(j => 4 * i + j));
  const GLB = meshGlb(points.flat().map(n => n / 1000), normals.flatMap(n => [...n, ...n, ...n, ...n]),
    indices, [0.05, 0.05, 0.05], 0.05, [0.18, 0.18, 0.18, 1], 0.55);
  const STL = Buffer.alloc(84 + 50 * 12);
  STL.write('solid binary'); // The size and count win over this misleading ASCII header.
  STL.writeUInt32LE(12, 80);
  for (let i = 0; i < 12; i++) {
    const values = [...normals[i >> 1], ...indices.slice(3 * i, 3 * i + 3).flatMap(j => points[j])];
    values.forEach((v, j) => STL.writeFloatLE(v, 84 + 50 * i + 4 * j));
  }
  const OBJ = Buffer.from(['# cube', ...points.map(p => 'v ' + p.join(' ')),
    ...(withObjNormals ? normals.map(n => 'vn ' + n.join(' ')) : []),
    ...faces.map((_, i) => 'f ' + [1, 2, 3, 4].map(j =>
      4 * i + j + (withObjNormals ? '//' + (i + 1) : '')).join(' '))].join('\n'));
  const PLY = Buffer.from(['ply', 'format ascii 1.0', 'element vertex 24', 'property float x',
    'property float y', 'property float z', 'element face 6', 'property list uchar int vertex_indices',
    'end_header', ...points.map(p => p.join(' ')),
    ...faces.map((_, i) => '4 ' + [0, 1, 2, 3].map(j => 4 * i + j).join(' '))].join('\n'));
  return { GLB, STL, OBJ, PLY };
}

/**
 * The box around the pixels that differ from the top-left background pixel. Edges are fractions of
 * the canvas from its centre: -0.5 is the left or top edge.
 */
async function drawnBox(page: Page) {
  const clip = await page.locator('#scene-canvas').boundingBox();
  expect(clip, 'canvas has no layout box').not.toBeNull();
  const png = await page.screenshot({ type: 'png', clip: clip! });
  const uri = 'data:image/png;base64,' + png.toString('base64');
  const bounds = await page.evaluate(async (u: string) => {
    const img = new Image();
    await new Promise<void>((resolve, reject) => {
      img.onload = () => resolve();
      img.onerror = () => reject(new Error('decode failed'));
      img.src = u;
    });
    const c = document.createElement('canvas');
    c.width = img.width;
    c.height = img.height;
    const ctx = c.getContext('2d')!;
    ctx.drawImage(img, 0, 0);
    const { data, width: W, height: H } = ctx.getImageData(0, 0, c.width, c.height);
    const bg = [data[0], data[1], data[2]];
    let minX = W;
    let minY = H;
    let maxX = -1;
    let maxY = -1;
    let count = 0;
    for (let y = 0; y < H; y++) {
      for (let x = 0; x < W; x++) {
        const i = (y * W + x) * 4;
        const d = Math.max(
          Math.abs(data[i] - bg[0]),
          Math.abs(data[i + 1] - bg[1]),
          Math.abs(data[i + 2] - bg[2]),
        );
        if (d > 16) {
          count++;
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxY) maxY = y;
        }
      }
    }
    const [left, right] = [minX / W - 0.5, (maxX + 1) / W - 0.5];
    const [top, bottom] = [minY / H - 0.5, (maxY + 1) / H - 0.5];
    const green = (y: number) => data[4 * (Math.round(y * H) * W + Math.round(0.45 * W)) + 1];
    return { count, left, right, top, bottom, dx: (left + right) / 2, dy: (top + bottom) / 2, height: bottom - top,
      topLight: green(0.30), frontLight: green(0.60) };
  }, uri);
  return { ...bounds, uri };
}

test.describe('SceneView Kotlin/JS bundle — browser init', () => {
  test.skip(
    !BUNDLE_STAGED,
    'Kotlin bundle not staged at site/kotlin-bundle/sceneview-web.js — ' +
      'run `bash .claude/scripts/web-bundle-smoke.sh` (builds ' +
      ':sceneview-web:jsBrowserProductionWebpack and stages the artifacts).',
  );

  test('the first quickstart example draws piece.stl beside the page', async ({ page }) => {
    const guide = readFileSync(join(__dirname, '../../../docs/docs/quickstart-web.md'), 'utf8');
    const html = guide.split('```html\n')[1].split('```')[0];
    const requests = await serveSceneViewCdn(page);
    await page.route('https://shop.test/parts/index.html', route => route.fulfill({ contentType: 'text/html', body: html }));
    await page.route('https://shop.test/parts/piece.stl', route => route.fulfill({ body: cubeFiles().STL }));
    await page.goto('https://shop.test/parts/index.html');
    await expect.poll(async () => (await drawnBox(page)).count).toBeGreaterThan(20_000);
    const version = await page.evaluate(() => (window as any).sceneview.version);
    expect(requests).toEqual([
      'https://sceneview.dev/js/sceneview-web.js',
      `https://sceneview.dev/js/sceneview-mesh.mjs?v=${version}`,
    ]);
  });

  for (const response of ['available', 'unavailable', 'out of date'] as const) {
    test(`the README jsDelivr tag requests one matching reader when it is ${response}`, async ({ page }) => {
      const readme = readFileSync(join(__dirname, '../../../sceneview-web/README.md'), 'utf8');
      const [tag, src, version] = readme.match(
        /<script src="(https:\/\/cdn\.jsdelivr\.net\/npm\/sceneview-web@([^/]+)\/sceneview-web\.js)"><\/script>/,
      )!;
      const reader = new URL(`sceneview-mesh.mjs?v=${version}`, src).href;
      const requests: string[] = [];
      await page.route('https://shop.test/parts/', route => route.fulfill({ contentType: 'text/html', body: tag }));
      await page.route('**/sceneview-mesh.mjs*', route => {
        requests.push(route.request().url());
        const headers = { 'Access-Control-Allow-Origin': '*' };
        if (response === 'unavailable') return route.fulfill({ status: 503, headers });
        if (response === 'out of date') return route.fulfill({
          contentType: 'text/javascript', headers, body: 'export const version = "0.0.1";',
        });
        return route.fulfill({
          path: join(__dirname, '../site/kotlin-bundle/sceneview-mesh.mjs'), contentType: 'text/javascript', headers,
        });
      });
      await page.route(src, route => route.fulfill({ path: BUNDLE_PATH }));
      await page.goto('https://shop.test/parts/');
      expect(requests).toEqual([]);
      const result = await page.evaluate(async () => {
        const obj = new TextEncoder().encode('v 0 0 0\nv 100 0 0\nv 0 100 0\nf 1 2 3');
        try { return (await (window as any).sceneview.convertMesh(obj)).format; }
        catch (error: any) { return error.message; }
      });
      expect(requests).toEqual([reader]);
      if (response === 'unavailable') expect(result).toContain(reader);
      else if (response === 'out of date') expect(result).toContain(`SceneView ${version}`);
      else expect(result).toBe('OBJ');
    });
  }

  test('loadModel draws the same 0.1 m cube from GLB, STL, OBJ and PLY (#3491)', async ({ page }) => {
    const files = cubeFiles();
    let readerRequests = 0;
    page.on('request', request => {
      if (new URL(request.url()).pathname.endsWith('/sceneview-mesh.mjs')) readerRequests++;
    });
    // Keep the URL constant to replace the previous model. Neither extension nor MIME is reliable.
    let body = files.GLB;
    await page.route('**/cube.glb', route => route.fulfill({ contentType: 'application/octet-stream', body }));
    await page.route('**/neutral_ibl.ktx', route => route.fulfill({
      path: join(__dirname, '../../../website-static/environments/neutral_ibl.ktx'),
      headers: { 'Access-Control-Allow-Origin': '*' },
    }));
    await page.route('**/mesh.html', route => route.fulfill({
      contentType: 'text/html',
      body: '<canvas id="scene-canvas" width="480" height="480"></canvas>' +
        '<script src="./filament.js"></script><script src="./sceneview-web.js"></script>',
    }));
    await page.goto('/kotlin-bundle/mesh.html');
    await page.evaluate(async () => {
      const w = window as any;
      w.sv = await w.sceneview.createViewerAutoRotate('scene-canvas', false);
      w.sv.setCameraOrbit(0.65, 1.03, 1);
      // Measure what Filament actually loaded. Auto-framing would hide a 1000x unit error.
      const loader = w.Filament.gltfio$AssetLoader.prototype;
      const create = loader.createAsset;
      loader.createAsset = function (bytes: Uint8Array) {
        w.asset = create.call(this, bytes);
        return w.asset;
      };
      w.size = () => {
        const box = w.asset.getBoundingBox();
        return [0, 1, 2].map(i => box.max[i] - box.min[i]);
      };
    });

    const pictures: string[] = [];
    let reference: Awaited<ReturnType<typeof drawnBox>> | undefined;
    for (const [format, bytes] of Object.entries(files)) {
      body = bytes;
      const size = await page.evaluate(async () => {
        const w = window as any;
        w.asset = null;
        await w.sv.loadModel('cube.glb');
        // Let the new model replace the last frame before inspecting its pixels.
        await new Promise<void>(done => requestAnimationFrame(() => requestAnimationFrame(() => done())));
        return w.size();
      });
      expect(readerRequests).toBe(format === 'GLB' ? 0 : 1);
      for (const edge of size) expect(edge, format).toBeCloseTo(0.1, 5);
      await expect.poll(async () => (await drawnBox(page)).count).toBeGreaterThan(20_000);
      const box = await drawnBox(page);
      reference ??= box;
      expect.soft(box.height, format).toBeCloseTo(reference.height, 2);
      expect.soft(box.topLight - box.frontLight, format).toBeGreaterThan(8);
      pictures.push(`<div><img width="300" src="${box.uri}"><br>${format} · 100 mm</div>`);
    }

    body = files.STL;
    await page.route('**/part.STL?*', route => route.fulfill({ body: files.STL.subarray(0, -1) }));
    const result = await page.evaluate(async () => {
      const w = window as any;
      const messages = [];
      for (const text of ['solid print\nfacet normal 0 1 0', 'v 0 0 0\nf 1 2 3', 'ply\nformat ascii 1.0\n']) {
        const url = URL.createObjectURL(new Blob([text]));
        try { await w.sv.loadModel(url); } catch (error: any) { messages.push(error.message); }
        finally { URL.revokeObjectURL(url); }
      }
      try { await w.sv.addModelNode('part.STL?version=1#piece'); }
      catch (error: any) { messages.push(error.message); }
      try { await w.sv.loadModel('../models/splats/rainbow_sphere.ply'); }
      catch (error: any) { messages.push(error.message); }
      const url = URL.createObjectURL(await (await fetch('cube.glb')).blob());
      try {
        await w.sv.loadModel(url, 'in');
        const width = w.size()[0];
        await w.sv.addModelNode(url, 'cm');
        return { messages, width, nodeWidth: w.size()[0] };
      } finally { URL.revokeObjectURL(url); w.sv.dispose(); }
    });
    await page.setContent('<main style="display:flex;width:max-content;background:#333443;color:white;text-align:center;' +
      'font:18px system-ui;padding-bottom:16px">' + pictures.join('') + '</main>');
    await page.evaluate(() => Promise.all(Array.from(document.images, img => img.decode())));
    await page.locator('main').screenshot({ path: 'test-results/mesh-cubes.png' });
    expect(result.messages).toEqual([
      expect.stringMatching(/Expected STL/), expect.stringMatching(/OBJ line .*out of range/),
      expect.stringMatching(/PLY end_header/), expect.stringMatching(/STL binary size mismatch/),
      expect.stringMatching(/addSplatNode/),
    ]);
    expect(result.width).toBeCloseTo(2.54, 5); // 100 inches
    expect(result.nodeWidth).toBeCloseTo(1, 5); // 100 cm
  });

  test('view_3d_model opens nameless meshes in the WASM-free widget (#3491)', async ({ page }) => {
    const files = cubeFiles(true); // Explicit OBJ normals here, generated normals in the Filament test.
    let body = files.GLB;
    const requests = await openModelWidget(page);
    await page.route('https://sceneview.dev/download?*', route => route.fulfill({
      contentType: 'application/octet-stream', body, headers: { 'Access-Control-Allow-Origin': '*' },
    }));
    for (const [format, bytes] of Object.entries(files)) {
      body = bytes;
      await page.evaluate(modelUrl => window.postMessage({
        jsonrpc: '2.0', method: 'ui/notifications/tool-result',
        params: { structuredContent: { modelUrl, ar: false } },
      }, '*'), 'https://sceneview.dev/download?id=' + bytes.length);
      await expect(page.locator('#format')).toHaveText(format === 'GLB' ? format : format + ' · assumed mm');
      await expect(page.locator('#canvas')).toHaveCSS('opacity', '1');
      await expect(page.locator('#real-size')).toHaveText('≈ 10 cm tall');
      expect(requests).toHaveLength(format === 'GLB' ? 0 : 2);
    }
    const version = await page.evaluate(() => (window as any).sceneview.version);
    expect(requests).toEqual([
      `https://sceneview.dev/js/sceneview-web.js?v=${version}`,
      `https://sceneview.dev/js/sceneview-mesh.mjs?v=${version}`,
    ]);
    await expect(page.locator('html')).toHaveAttribute('data-renderer', 'fallback');
  });

  test('createViewer() resolves, renders, and never throws during init', async ({ page }) => {
    const consoleErrors: string[] = [];
    page.on('console', (msg) => {
      if (msg.type() === 'error') consoleErrors.push(msg.text());
    });
    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/kotlin-bundle/index.html');

    // The global API must be registered by the bundle (`window.sceneview`).
    await expect
      .poll(() => page.evaluate(() => typeof (window as any).sceneview?.createViewer), {
        timeout: 15_000,
        message: 'window.sceneview.createViewer was never registered by the bundle',
      })
      .toBe('function');

    // CORE REGRESSION: the viewer Promise must SETTLE. The bug left it
    // 'pending' forever (createViewer().then() hung), so this poll timing out
    // *is* the reproduction of the hang — surface it with a clear message
    // rather than a bare assertion timeout.
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), {
        timeout: 30_000,
        message:
          'createViewer() never settled — the Promise hung (init crash swallowed ' +
          'into console.error). This is the `as Entity` → `instanceof undefined` regression.',
      })
      .not.toBe('pending');

    const smoke = await page.evaluate(() => (window as any).__smoke);

    // It must RESOLVE — not reject, and not fail to expose the API.
    expect(
      smoke.status,
      `createViewer() settled as "${smoke.status}"${smoke.error ? ` (${smoke.error})` : ''} ` +
        '— expected "resolved".',
    ).toBe('resolved');

    // The init-crash signature must never have been logged.
    const initErrors: string[] = await page.evaluate(() => (window as any).__initErrors ?? []);
    expect(
      initErrors,
      'SceneView.create() logged a Filament init failure — the bundle cannot ' +
        'initialise in a browser.',
    ).toEqual([]);

    // No uncaught page error escaped either.
    expect(pageErrors, `uncaught page errors: ${pageErrors.join(' | ')}`).toEqual([]);

    // The WebGL2 context the engine created must be live.
    await assertCanvasContextAlive(page, 'kotlin bundle createViewer');

    // Wait for the local model to finish loading, then let a few frames render.
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.modelLoaded === true), {
        timeout: 30_000,
        message: 'local model never finished loading through the bundle',
      })
      .toBe(true);
    await page.waitForTimeout(1500);

    // Hard blank-canvas signal — a real lit model has wide luminance variance.
    // `--enable-unsafe-swiftshader` (playwright.config.ts) gives headless CI a
    // genuine software-rasterised context, so this is a true signal. Sample the
    // FULL canvas (not the centre block): this smoke test guards "the bundle
    // initialised and rendered visible content", and a bare 640×480 fixture
    // without the demo's full framing setup does not guarantee the subject is
    // dead-centre. Per `sampleCanvas`'s own docs, 'full' is an equally hard
    // blank signal, just framing-agnostic.
    const canvas = page.locator('#scene-canvas');
    await canvas.screenshot({ path: 'test-results/kotlin_bundle_canvas.png' });
    const { hasContent, headlessGpuOk } = await sampleCanvas(page, 'full');
    expect(headlessGpuOk, 'canvas element is missing or zero-sized').toBe(true);
    expect(hasContent, 'canvas is blank — the Kotlin bundle rendered nothing').toBe(true);
  });

  /**
   * #3880: `fitToModels(margin)` frames the model where it is drawn, keeps the margin through
   * the automatic re-framing that follows a load, and the clip planes follow the model size.
   * The page's model is swapped for a 2 cm sphere authored off the origin: on 4.31 it drew
   * nothing (wholly in front of the fixed 0.1 m near plane), and a margin passed from the
   * load promise was overwritten by the auto-centre pass's own `1.0` fit.
   */
  test('fitToModels centres a 2 cm model with the requested margin (#3880)', async ({ page }) => {
    const glb = sphereGlb([0.05, 0.03, 0.02], 0.01);
    await page.route('**/models/phoenix_bird.glb', (route) =>
      route.fulfill({ status: 200, contentType: 'model/gltf-binary', body: glb }),
    );
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.modelLoaded), { timeout: 30_000 })
      .toBe(true);

    // The consumer pattern from the report: frame with a margin as soon as the load resolves.
    // The auto-centre pass keeps re-framing for a few frames after that; the margin must stick.
    await page.evaluate(() => (window as any).__sv.fitToModels(1.3));
    await page.waitForTimeout(1500);
    const loose = await drawnBox(page);
    expect(loose.count, 'the 2 cm model rendered no pixels (near-plane clipping)').toBeGreaterThan(1000);
    expect(Math.abs(loose.dx), `off-centre horizontally by ${loose.dx}`).toBeLessThan(0.03);
    expect(Math.abs(loose.dy), `off-centre vertically by ${loose.dy}`).toBeLessThan(0.03);

    await page.evaluate(() => (window as any).__sv.fitToModels(1.0));
    await page.waitForTimeout(500);
    const tight = await drawnBox(page);
    expect(Math.abs(tight.dx), `off-centre horizontally by ${tight.dx}`).toBeLessThan(0.03);
    expect(Math.abs(tight.dy), `off-centre vertically by ${tight.dy}`).toBeLessThan(0.03);
    // Distance scales with the margin, so on-screen size scales with its inverse.
    const ratio = tight.height / loose.height;
    expect(ratio, `margin 1.0 vs 1.3 size ratio ${ratio}`).toBeGreaterThan(1.2);
    expect(ratio).toBeLessThan(1.4);
  });

  /**
   * The camera looks straight at the node. A sphere whose bottom is the origin of the node touches
   * the centre of the canvas, and still touches it once turned, scaled or asked again.
   */
  test('centerOrigin makes the bottom of a model the point it turns and scales around (#6208)', async ({ page }) => {
    // The model of the page never arrives: only the node is on screen.
    await page.route('**/models/phoenix_bird.glb', () => {});
    await page.route('**/models/off_origin.glb', (route) =>
      route.fulfill({ status: 200, contentType: 'model/gltf-binary', body: sphereGlb([0.4, 0.3, 0.2], 0.25) }),
    );
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');
    await page.evaluate(async () => {
      const sv = (window as any).__sv;
      sv.setAutoRotate(false);
      sv.setCameraTarget(0, 0, 0);
      sv.setCameraOrbit(0, Math.PI / 2, 3);
      const node = await sv.addModelNode('../models/off_origin.glb');
      node.centerOrigin(0, -1, 0);
      (window as any).__node = node;
    });

    const shown = async (change: (node: any) => void) => {
      await page.evaluate(`(${change})(window.__node)`);
      await page.waitForTimeout(500);
      const box = await drawnBox(page);
      expect(box.count, 'the model rendered no pixels').toBeGreaterThan(1000);
      return box;
    };
    const touches = (edge: number, what: string) =>
      expect(Math.abs(edge), `${what} is ${edge} of the canvas away from the node`).toBeLessThan(0.01);

    const upright = await shown(() => {});
    touches(upright.bottom, 'the bottom of the model');
    touches(upright.dx, 'the middle of the model');

    const upsideDown = await shown((node) => node.setRotation(0, 0, 180));
    touches(upsideDown.top, 'the bottom of the model, upside down');
    touches(upsideDown.dx, 'the middle of the model, upside down');

    const onItsSide = await shown((node) => node.setRotation(0, 0, 90));
    touches(onItsSide.right, 'the bottom of the model, on its side');
    touches(onItsSide.dy, 'the middle of the model, on its side');

    const larger = await shown((node) => {
      node.setRotation(0, 0, 0);
      node.setScaleUniform(2);
    });
    touches(larger.bottom, 'the bottom of the model, twice as large');
    expect(larger.height / upright.height).toBeGreaterThan(1.9);

    const askedAgain = await shown((node) => node.centerOrigin(0, -1, 0));
    touches(askedAgain.bottom, 'the bottom of the model, asked again');
  });

  /**
   * #2024 P1 in-browser proof: `TransformManager.setParent` exists on the
   * pinned Filament.js WASM and composes `world = parentWorld * local`.
   *
   * This is the design doc's §7 risk mitigation ("P1 unit-test asserts a
   * 2-entity composition before any node code depends on it") that Karma
   * could never run (no WASM). The node graph (`Node`, `ModelNode`,
   * `GeometryNode`, the delegating `model{}`/`geometry{}` DSL — slices 1+2)
   * re-parents every asset root through this exact call, so this spec is
   * the release gate's early tripwire for a Filament.js version bump that
   * drops or changes it.
   */
  test('TransformManager.setParent composes world transforms (#2024 P1)', async ({ page }) => {
    await page.goto('/kotlin-bundle/index.html');

    // Wait for the bundle's own init to finish so `window.Filament` is the
    // fully-initialised WASM module (not the pre-init loader shim).
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');

    const result = await page.evaluate(() => {
      const F = (window as any).Filament;
      if (!F?.Engine?.create) return { error: 'Filament global not initialised' };

      // A tiny second engine on an offscreen canvas — independent of the
      // viewer's, so this probe can't disturb the rendering assertions above.
      const probeCanvas = document.createElement('canvas');
      probeCanvas.width = 8;
      probeCanvas.height = 8;
      document.body.appendChild(probeCanvas);
      let step = 'Engine.create';
      try {
        const engine = F.Engine.create(probeCanvas);
        step = 'getTransformManager';
        const tm = engine.getTransformManager();
        if (typeof tm.setParent !== 'function') return { error: 'setParent missing' };

        step = 'EntityManager.create';
        const em = F.EntityManager.get();
        const parent = em.create();
        const child = em.create();
        step = 'tm.create';
        tm.create(parent);
        tm.create(child);

        // Parent FIRST, then write both locals — each out-of-transaction
        // setTransform updates the subtree's world transforms immediately.
        step = 'setParent(child, parent)';
        tm.setParent(tm.getInstance(child), tm.getInstance(parent));
        step = 'setTransform(parent)';
        tm.setTransform(tm.getInstance(parent), [1,0,0,0, 0,1,0,0, 0,0,1,0, 2,0,0,1]);
        step = 'setTransform(child)';
        tm.setTransform(tm.getInstance(child),  [1,0,0,0, 0,1,0,0, 0,0,1,0, 3,0,0,1]);
        step = 'getWorldTransform(child)';
        const worldX = tm.getWorldTransform(tm.getInstance(child))[12];

        // Detach. embind REJECTS a JS `null` parent ("null is not a valid
        // TransformManager$Instance") and raw ints are not Entities — the
        // working null INSTANCE is `getInstance()` of an entity that has NO
        // transform component (native instance 0), exactly Android's
        // `setParent(i, 0)`.
        step = 'null-instance via component-less entity';
        const detachSentinel = em.create();
        const nullInstance = tm.getInstance(detachSentinel);
        step = 'setParent(child, nullInstance)';
        tm.setParent(tm.getInstance(child), nullInstance);
        step = 'getWorldTransform(detached)';
        const detachedWorldX = tm.getWorldTransform(tm.getInstance(child))[12];

        // The invariant `nullParentInstance()` depends on: the sentinel entity
        // must NEVER be granted a transform component, or `getInstance(sentinel)`
        // stops being native instance 0 and the detach silently re-parents to a
        // real node instead. Using it as a null parent above must not have
        // materialised a component on it. (#2613)
        step = 'hasComponent(detachSentinel)';
        const sentinelHasComponent = tm.hasComponent(detachSentinel);

        return { worldX, detachedWorldX, sentinelHasComponent };
      } catch (e: any) {
        return { error: `${step}: ${e?.name ?? ''} ${e?.message ?? String(e)}` };
      }
    });

    expect((result as any).error, `setParent probe failed: ${(result as any).error}`).toBeUndefined();
    // world = parentWorld(x+2) * local(x+3) → x = 5
    expect((result as any).worldX).toBeCloseTo(5, 3);
    // detached → world = local → x = 3
    expect((result as any).detachedWorldX).toBeCloseTo(3, 3);
    // The detach sentinel must stay component-less — the invariant that keeps
    // its instance native-0 (the null parent). (#2613)
    expect(
      (result as any).sentinelHasComponent,
      'detach sentinel gained a transform component — nullParentInstance() invariant broken',
    ).toBe(false);
  });

  /**
   * #2024 P1 in-browser proof (slice 2b): the `LightManager` instance mutators
   * that `LightNode` pushes its config through — `getInstance`, `setIntensity`,
   * `setColor`, `setDirection`, `setPosition` — exist on the pinned Filament.js
   * WASM and round-trip a value.
   *
   * embind REJECTS `null` and raw ints as instances (BindingError), and Karma
   * stubs the Filament externals, so `jsTest` can NEVER validate a
   * `LightManager` binding — only the real WASM module can. `LightNode`'s
   * setters (`nodes/LightNode.kt`) call these on `getInstance(entity)` of a
   * real light entity, so this spec is the gate that proves the binding design
   * BEFORE the node code depends on it (the mandatory embind probe-first rule).
   */
  test('LightManager instance mutators round-trip (#2024 P1 slice 2b)', async ({ page }) => {
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');

    const result = await page.evaluate(() => {
      const F = (window as any).Filament;
      if (!F?.Engine?.create) return { error: 'Filament global not initialised' };

      const probeCanvas = document.createElement('canvas');
      probeCanvas.width = 8;
      probeCanvas.height = 8;
      document.body.appendChild(probeCanvas);
      let step = 'Engine.create';
      try {
        const engine = F.Engine.create(probeCanvas);
        step = 'getLightManager';
        const lm = engine.getLightManager();
        for (const m of ['getInstance', 'setIntensity', 'getIntensity', 'setColor',
                         'getColor', 'setDirection', 'getDirection', 'setPosition']) {
          if (typeof lm[m] !== 'function') return { error: `LightManager.${m} missing` };
        }

        step = 'EntityManager.create';
        const entity = F.EntityManager.get().create();

        // Build a directional light the exact way SceneView.addLight /
        // LightNode does — enum TYPE object (not a raw int), then build(engine,
        // entity). A bare int for the type throws a BindingError.
        step = 'LightManager.Builder(DIRECTIONAL).build';
        F.LightManager.Builder(F.LightManager$Type.DIRECTIONAL)
          .intensity(50000.0)
          .direction([0.0, -1.0, -0.5])
          .color([1.0, 1.0, 1.0])
          .castShadows(true)
          .build(engine, entity);

        step = 'getInstance';
        const inst = lm.getInstance(entity);

        // Mutate through the SAME instance bindings LightNode's setters use,
        // then read back — proving each embind method accepts the instance and
        // its argument shape (Double for intensity, float3 array for the rest).
        step = 'setIntensity';
        lm.setIntensity(inst, 12345.0);
        const intensity = lm.getIntensity(inst);
        step = 'setColor';
        lm.setColor(inst, [0.25, 0.5, 0.75]);
        const color = lm.getColor(inst);
        step = 'setDirection';
        lm.setDirection(inst, [1.0, 0.0, 0.0]);
        const direction = lm.getDirection(inst);

        return { intensity, color, direction };
      } catch (e: any) {
        return { error: `${step}: ${e?.name ?? ''} ${e?.message ?? String(e)}` };
      }
    });

    expect((result as any).error, `LightManager probe failed: ${(result as any).error}`).toBeUndefined();
    expect((result as any).intensity).toBeCloseTo(12345, 0);
    // color round-trips as a float3 [r,g,b].
    expect((result as any).color[0]).toBeCloseTo(0.25, 2);
    expect((result as any).color[1]).toBeCloseTo(0.5, 2);
    expect((result as any).color[2]).toBeCloseTo(0.75, 2);
    // direction is normalised by Filament; the +x unit vector stays [1,0,0].
    expect((result as any).direction[0]).toBeCloseTo(1, 2);
  });

  /**
   * #2024 P1 in-browser proof (slice 2b): `Camera.setModelMatrix` accepts a
   * column-major flat 16-number mat4 and round-trips through `getModelMatrix`.
   *
   * `CameraNode` (`nodes/CameraNode.kt`) syncs the camera from its node
   * `worldTransform` every frame via this exact call (Android's
   * `camera.setModelMatrix(worldTransform)` pattern). Karma stubs `Camera`, so
   * only the real WASM module proves the binding — the embind probe-first rule.
   */
  test('Camera.setModelMatrix round-trips a mat4 (#2024 P1 slice 2b)', async ({ page }) => {
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');

    const result = await page.evaluate(() => {
      const F = (window as any).Filament;
      if (!F?.Engine?.create) return { error: 'Filament global not initialised' };

      const probeCanvas = document.createElement('canvas');
      probeCanvas.width = 8;
      probeCanvas.height = 8;
      document.body.appendChild(probeCanvas);
      let step = 'Engine.create';
      try {
        const engine = F.Engine.create(probeCanvas);
        step = 'createCamera';
        const cameraEntity = F.EntityManager.get().create();
        const camera = engine.createCamera(cameraEntity);
        if (typeof camera.setModelMatrix !== 'function') return { error: 'setModelMatrix missing' };

        // A pure translation to (2,3,4) — the same column-major layout
        // Transform.copyColumnsInto produces (translation in elements 12/13/14).
        step = 'setModelMatrix';
        camera.setModelMatrix([1,0,0,0, 0,1,0,0, 0,0,1,0, 2,3,4,1]);
        step = 'getPosition';
        const pos = camera.getPosition();
        return { px: pos[0], py: pos[1], pz: pos[2] };
      } catch (e: any) {
        return { error: `${step}: ${e?.name ?? ''} ${e?.message ?? String(e)}` };
      }
    });

    expect((result as any).error, `setModelMatrix probe failed: ${(result as any).error}`).toBeUndefined();
    expect((result as any).px).toBeCloseTo(2, 3);
    expect((result as any).py).toBeCloseTo(3, 3);
    expect((result as any).pz).toBeCloseTo(4, 3);
  });

  test('Camera projection & model matrices are READABLE as mat4 (#2024 P5c probe)', async ({ page }) => {
    // Screen-ray picking (sv.hitTest) unprojects through the INVERSE of
    // getProjectionMatrix() and re-bases through getModelMatrix(). Both
    // bindings exist in Filament.kt but had zero call sites before P5c —
    // per the embind probe-first rule (#2611), prove them in-browser BEFORE
    // node code depends on them.
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');

    const result = await page.evaluate(() => {
      const F = (window as any).Filament;
      if (!F?.Engine?.create) return { error: 'Filament global not initialised' };

      const probeCanvas = document.createElement('canvas');
      probeCanvas.width = 8;
      probeCanvas.height = 8;
      document.body.appendChild(probeCanvas);
      let step = 'Engine.create';
      try {
        const engine = F.Engine.create(probeCanvas);
        step = 'createCamera';
        const cameraEntity = F.EntityManager.get().create();
        const camera = engine.createCamera(cameraEntity);
        if (typeof camera.getProjectionMatrix !== 'function') return { error: 'getProjectionMatrix missing' };
        if (typeof camera.getModelMatrix !== 'function') return { error: 'getModelMatrix missing' };

        // fov 90° vertical + aspect 1 → projection [0][0] = [1][1] = 1/tan(45°) = 1.
        step = 'setProjectionFov';
        camera.setProjectionFov(90.0, 1.0, 0.1, 100.0, F.Camera$Fov.VERTICAL);
        step = 'getProjectionMatrix';
        const proj = camera.getProjectionMatrix();
        step = 'setModelMatrix';
        camera.setModelMatrix([1,0,0,0, 0,1,0,0, 0,0,1,0, 2,3,4,1]);
        step = 'getModelMatrix';
        const model = camera.getModelMatrix();
        return {
          projLen: proj?.length ?? -1,
          p0: Number(proj[0]), p5: Number(proj[5]), p10: Number(proj[10]),
          modelLen: model?.length ?? -1,
          m12: Number(model[12]), m13: Number(model[13]), m14: Number(model[14]),
        };
      } catch (e: any) {
        return { error: `${step}: ${e?.name ?? ''} ${e?.message ?? String(e)}` };
      }
    });

    expect((result as any).error, `matrix-read probe failed: ${(result as any).error}`).toBeUndefined();
    expect((result as any).projLen).toBe(16);
    expect((result as any).p0).toBeCloseTo(1, 3);
    expect((result as any).p5).toBeCloseTo(1, 3);
    // getProjectionMatrix() returns the RENDERING projection, which uses an
    // INFINITE far plane regardless of the finite far passed to
    // setProjectionFov (the finite far only feeds the culling matrix):
    // [2][2] is exactly -1 (infinite far), not -(f+n)/(f-n) = -1.002 for the
    // finite far=100/near=0.1 set above. This is the premise ScreenRay.kt's
    // mid-volume sampling relies on — NDC z = +1 is a point at infinity.
    expect(Math.abs((result as any).p10 + 1)).toBeLessThan(1e-4);
    expect((result as any).modelLen).toBe(16);
    expect((result as any).m12).toBeCloseTo(2, 3);
    expect((result as any).m13).toBeCloseTo(3, 3);
    expect((result as any).m14).toBeCloseTo(4, 3);
  });

  test('sv.hitTest picks the cube under the screen centre (#2024 P5c)', async ({ page }) => {
    // End-to-end screen-point picking through the REAL camera: unproject via
    // getProjectionMatrix()/getModelMatrix() (probed above), analytic cube
    // bounds (pickable immediately — no post-load gate), handle identity via
    // the Node → NodeHandle registry.
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');

    const result = await page.evaluate(() => {
      const sv = (window as any).__sv;
      if (!sv) return { error: 'viewer not exposed on window.__sv' };
      if (typeof sv.hitTest !== 'function') return { error: 'hitTest missing on the exported viewer' };
      try {
        // The default orbit camera targets the world origin — a cube at the
        // default (0,0,0) sits dead under the canvas centre. The model the
        // page loads has no collision shape (surface-A loadModel), so the
        // cube is the only pickable node.
        const cube = sv.addCubeNode(0.5);
        const hits = sv.hitTest(320, 240);   // canvas centre (640x480 backing store)
        const miss = sv.hitTest(2, 2);       // top-left corner — nothing there
        const sameInstance = hits.length > 0 && hits[0] === cube;
        sv.removeNode(cube);
        return { hitCount: hits.length, missCount: miss.length, sameInstance };
      } catch (e: any) {
        return { error: `${e?.name ?? ''} ${e?.message ?? String(e)}` };
      }
    });

    expect((result as any).error, `hitTest e2e failed: ${(result as any).error}`).toBeUndefined();
    expect((result as any).hitCount).toBe(1);
    expect((result as any).sameInstance, 'hitTest must return the SAME handle instance addCubeNode returned').toBe(true);
    expect((result as any).missCount).toBe(0);
  });

  /**
   * #3879: the background colour is the colour on screen. The view used to clear inside
   * the HDR pass, so ACES tone-mapped `#FFFFFF` to beige `(230, 225, 219)` and an embed
   * could never match its page. The view is now TRANSLUCENT over a raw canvas clear.
   *
   * The page behind the canvas is magenta, so a canvas that painted nothing (or painted
   * transparent) fails the opaque cases, and `a = 0` must show that magenta through.
   * The corner block is empty (the model is framed at the centre); `±1` absorbs the
   * post-process dithering.
   */
  test('setBackgroundColor lands on screen exactly, not tone-mapped (#3879)', async ({ page }) => {
    await page.goto('/kotlin-bundle/index.html');
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), { timeout: 30_000 })
      .toBe('resolved');
    await page.evaluate(() => {
      document.body.style.background = '#ff00ff';
    });

    const box = await page.locator('#scene-canvas').boundingBox();
    expect(box, 'canvas has no layout box').not.toBeNull();
    const clip = { x: box!.x + 4, y: box!.y + 4, width: 48, height: 48 };

    // Largest per-channel distance between every pixel of the corner block and `want`.
    const cornerError = async (want: number[]) => {
      const png = await page.screenshot({ type: 'png', clip });
      const uri = 'data:image/png;base64,' + png.toString('base64');
      return page.evaluate(
        async (args: { uri: string; want: number[] }) => {
          const img = new Image();
          await new Promise<void>((resolve, reject) => {
            img.onload = () => resolve();
            img.onerror = () => reject(new Error('decode failed'));
            img.src = args.uri;
          });
          const c = document.createElement('canvas');
          c.width = img.width;
          c.height = img.height;
          const ctx = c.getContext('2d')!;
          ctx.drawImage(img, 0, 0);
          const { data } = ctx.getImageData(0, 0, c.width, c.height);
          let worst = 0;
          let sample: number[] = [];
          for (let i = 0; i < data.length; i += 4) {
            const d = Math.max(
              Math.abs(data[i] - args.want[0]),
              Math.abs(data[i + 1] - args.want[1]),
              Math.abs(data[i + 2] - args.want[2]),
            );
            if (d >= worst) {
              worst = d;
              sample = [data[i], data[i + 1], data[i + 2]];
            }
          }
          return { worst, sample };
        },
        { uri, want },
      );
    };

    // Default background, never set by the page: the historical dark slate #333443.
    await page.waitForTimeout(500);
    const byDefault = await cornerError([0x33, 0x34, 0x43]);
    expect(byDefault.worst, `default background rendered ${byDefault.sample}`).toBeLessThanOrEqual(1);

    const cases: { name: string; rgba: number[]; want: number[] }[] = [
      { name: '#FFFFFF', rgba: [1, 1, 1, 1], want: [255, 255, 255] },
      { name: '#EEF0F3', rgba: [0xee / 255, 0xf0 / 255, 0xf3 / 255, 1], want: [0xee, 0xf0, 0xf3] },
      { name: '#0E1218', rgba: [0x0e / 255, 0x12 / 255, 0x18 / 255, 1], want: [0x0e, 0x12, 0x18] },
      // Transparent canvas: the magenta page shows through.
      { name: 'alpha 0', rgba: [1, 1, 1, 0], want: [255, 0, 255] },
    ];
    for (const c of cases) {
      await page.evaluate((rgba: number[]) => {
        (window as any).__sv.setBackgroundColor(rgba[0], rgba[1], rgba[2], rgba[3]);
      }, c.rgba);
      await page.waitForTimeout(500);
      const got = await cornerError(c.want);
      expect(got.worst, `${c.name} background rendered ${got.sample}, want ${c.want}`).toBeLessThanOrEqual(1);
    }
  });
});
