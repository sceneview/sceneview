import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { test, expect, sampleCanvas, assertCanvasContextAlive } from './helpers';

/**
 * SceneView Web — 3MF (#3482) in-browser gate against the COMPILED Kotlin/JS
 * bundle.
 *
 * ChatGPT emits a `.3mf` when it turns a drawing into a printable model, and so
 * does every slicer. Nothing on the web opened one in 3D. `sceneview-web` now
 * converts it in `loadModel`, through the shared KMP `ThreeMfLoader` — the very
 * same code Android's `ModelLoader` runs — so there is no second parser and no
 * new API: a `.3mf` URL goes where a `.glb` URL goes.
 *
 * This is the BLOCKING web-leg coverage for that claim. It loads the real
 * `sceneview-web.js` artifact (not the hand-authored `js/sceneview.js`) exactly
 * as an npm/CDN consumer does, points it at two real 3MF files — a byte-identical
 * copy of the fixture the `sceneview-core` unit tests parse (a 20 mm cube, for the
 * byte-level surface) and a 150 mm print-scale part (the one rendered) — and asserts:
 *
 *   1. The byte surface works: `isThreeMf(bytes)` is `true` and
 *      `threeMfToGlb(bytes)` returns something starting with the `glTF` magic
 *      — i.e. the conversion survived `@JsExport` into the bundle and produces
 *      a GLB, not a truncated buffer.
 *   2. `loadModel('….3mf')` RESOLVES — the converted GLB is accepted by
 *      Filament.js `createAsset` on the WebGL2 backend.
 *   3. The part renders NON-BLANK once framed, and the WebGL context survives a
 *      camera orbit around it — at 0.5 m from a part the file declares as 150 mm,
 *      which is only the right distance if the mm→m unit scaling ran. An unscaled
 *      model would be 150 m across, with the camera sitting inside it.
 *
 * The bundle + a version-matched filament.js/.wasm are staged into
 * `site/kotlin-bundle/` by `.claude/scripts/web-bundle-smoke.sh`. When they are
 * NOT staged (a node-only run has no JDK)
 * the whole describe self-skips — the real gate runs in
 * `.github/checks/web.sh` (gradle + node) and locally via that script.
 */

const BUNDLE_PATH = join(__dirname, '..', 'site', 'kotlin-bundle', 'sceneview-web.js');
const BUNDLE_STAGED = existsSync(BUNDLE_PATH);

test.describe('SceneView Kotlin/JS bundle — 3MF (#3482)', () => {
  test.skip(
    !BUNDLE_STAGED,
    'Kotlin bundle not staged at site/kotlin-bundle/sceneview-web.js — ' +
      'run `bash .claude/scripts/web-bundle-smoke.sh` (builds ' +
      ':sceneview-web:jsBrowserProductionWebpack and stages the artifacts).',
  );

  test('view_3d_model previews a 3MF without Filament or WebAssembly', async ({ page }) => {
    const { WIDGET_3D_VIEWER_HTML } = await import('../../../mcp/src/widgets');
    await page.route('https://sceneview.dev/**', route => {
      switch (new URL(route.request().url()).pathname) {
        case '/widget': return route.fulfill({
          contentType: 'text/html', body: WIDGET_3D_VIEWER_HTML,
          headers: { 'Content-Security-Policy': "script-src 'self' 'unsafe-inline'" },
        });
        case '/cube.3mf': return route.fulfill({ path: join(__dirname, '../site/models/two-colour-cube.3mf') });
        case '/js/sceneview-web.js': return route.fulfill({ path: BUNDLE_PATH });
        case '/js/widget-fallback.js':
          return route.fulfill({ path: join(__dirname, '../../../website-static/js/widget-fallback.js') });
        default: return route.abort();
      }
    });
    await page.goto('https://sceneview.dev/widget');
    await page.evaluate(() => window.postMessage({
      jsonrpc: '2.0', method: 'ui/notifications/tool-result',
      params: { structuredContent: { modelUrl: 'https://sceneview.dev/cube.3mf', ar: false } },
    }, '*'));

    // The renderer measures the 20 mm cube in the converted GLB.
    await expect(page.locator('#real-size:visible, #error-detail:visible')).toHaveText('≈ 2 cm tall');
    await expect(page.locator('html')).toHaveAttribute('data-renderer', 'fallback');
    await expect(page.locator('#canvas')).toHaveCSS('opacity', '1');
    expect(await page.evaluate(() => 'Filament' in window)).toBe(false);
    const message = await page.evaluate(() =>
      (window as any).sceneview.createViewer('canvas').catch((error: Error) => error.message));
    expect(message).toBe('Load filament.js before creating a viewer.');
  });

  for (const helper of ['modelViewer', 'modelViewerAutoRotate'] as const) {
    test(`${helper} can retry on the same viewer after an oversized 3MF`, async ({ page }) => {
      const valid = readFileSync(join(__dirname, '../site/models/two-colour-cube.3mf'));
      const oversized = Buffer.from(valid);
      // Only the declared size changes. Detection succeeds without inflating a large fixture.
      const record = oversized.lastIndexOf('3D/3dmodel.model') - 46;
      expect(oversized.readUInt32LE(record)).toBe(0x02014b50);
      oversized.writeUInt32LE(128 * 1024 * 1024 + 1, record + 24);

      const pageErrors: string[] = [];
      page.on('pageerror', error => pageErrors.push(error.message));
      await page.route('**/factory.html', route => route.fulfill({
        contentType: 'text/html',
        body: '<canvas id="canvas"></canvas><script src="./sceneview-web.js"></script><script src="./filament.js"></script>',
      }));
      let requests = 0;
      await page.route('**/print.3mf', route => route.fulfill({
        contentType: 'application/octet-stream',
        body: ++requests === 1 ? oversized : valid,
      }));

      await page.goto('/kotlin-bundle/factory.html');
      const result = await page.evaluate(async method => {
        const api = (window as any).sceneview;
        const url = 'print.3mf';
        try {
          if (method === 'modelViewer') await api.modelViewer('canvas', url);
          else await api.modelViewerAutoRotate('canvas', url, false);
        } catch (error: any) {
          const viewer = error.viewer;
          if (!viewer) throw error;
          try {
            return { message: error.message, loaded: await viewer.loadModel(url) };
          } finally {
            viewer.dispose();
          }
        }
        throw new Error('The oversized 3MF unexpectedly loaded');
      }, helper);
      expect(result.message).toMatch(/134217728-byte limit/);
      expect(result.loaded).toBe('print.3mf');
      expect(requests).toBe(2);
      expect(pageErrors).toEqual([]);
    });
  }

  test('loadModel() takes a .3mf URL, converts it, and renders it', async ({ page }) => {
    const pageErrors: string[] = [];
    page.on('pageerror', (err) => pageErrors.push(err.message));

    await page.goto('/kotlin-bundle/threemf.html');

    // The bundle must register the global API.
    await expect
      .poll(() => page.evaluate(() => typeof (window as any).sceneview?.createViewer), {
        timeout: 15_000,
        message: 'window.sceneview.createViewer was never registered by the bundle',
      })
      .toBe('function');

    // (1) BYTE SURFACE — `isThreeMf` / `threeMfToGlb` reached the bundle and work.
    // Asserted first because it needs no GPU: if the whole WebGL leg is dead on
    // this host, this still tells you whether the converter shipped.
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.sniffed), {
        timeout: 20_000,
        message: 'sceneview.isThreeMf(bytes) never returned — is the export missing?',
      })
      .toBe(true);

    const convert = await page.evaluate(() => (window as any).__smoke);
    expect(
      convert.convertError,
      `sceneview.threeMfToGlb() threw: ${convert.convertError}`,
    ).toBeNull();
    expect(
      convert.glbMagic,
      `threeMfToGlb() returned bytes starting "${convert.glbMagic}" — expected the GLB magic.`,
    ).toBe('glTF');

    // (2) The viewer + model load must SETTLE (never hang).
    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.status), {
        timeout: 30_000,
        message: 'createViewer() never settled — the Promise hung',
      })
      .not.toBe('pending');

    const smoke = await page.evaluate(() => (window as any).__smoke);
    expect(
      smoke.status,
      `viewer settled as "${smoke.status}"${smoke.error ? ` (${smoke.error})` : ''} — ` +
        'expected "resolved".',
    ).toBe('resolved');

    await expect
      .poll(() => page.evaluate(() => (window as any).__smoke?.modelLoaded === true), {
        timeout: 30_000,
        message:
          "loadModel('printed-icosahedron.3mf') never resolved — the converted GLB " +
          'was not accepted by Filament.js',
      })
      .toBe(true);

    expect(pageErrors, `uncaught page errors: ${pageErrors.join(' | ')}`).toEqual([]);
    await assertCanvasContextAlive(page, '3mf bundle loadModel');

    // Let the framing settle and a few frames present.
    await page.waitForTimeout(1500);

    // (3) NON-BLANK. `'full'` rather than `'centre'`: the auto-centre pass frames
    // the part against its own bounding box while the camera keeps orbiting, so
    // the subject is not pinned to the canvas centre. Same variance methodology,
    // an equally hard blank-canvas signal — the choice the splat gate makes too.
    const first = await sampleCanvas(page, 'full');
    expect(
      first.hasContent,
      `the 3MF part rendered blank (luminance variance ${first.variance.toFixed(1)}) — ` +
        'the converted GLB produced no visible pixels on WebGL2.',
    ).toBe(true);

    // Orbit: every facet of the two-coloured part must keep drawing, and the
    // context must survive. 0.5 m frames a 150 mm print — a distance that only
    // works because the mm→m scaling ran; an unscaled part would be 150 m across
    // and the camera would sit inside it.
    const POSES = 4;
    const DISTANCE = 0.5;
    const PHI = 70 * (Math.PI / 180);
    const variances: number[] = [first.variance];
    for (let i = 1; i <= POSES; i++) {
      const theta = (i / POSES) * 2 * Math.PI;
      await page.evaluate(
        (args: { t: number; p: number; d: number }) =>
          (window as any).__orbitTo(args.t, args.p, args.d),
        { t: theta, p: PHI, d: DISTANCE },
      );
      await page.waitForTimeout(400);
      await assertCanvasContextAlive(page, `3mf orbit pose ${i}`);
      const s = await sampleCanvas(page, 'full');
      expect(
        s.hasContent,
        `the 3MF part went blank at orbit pose ${i}/${POSES} ` +
          `(theta=${theta.toFixed(2)} rad, variance ${s.variance.toFixed(1)}).`,
      ).toBe(true);
      variances.push(s.variance);
    }

    console.log(
      `[threemf-bundle] bundle v${smoke.version} · ${variances.length} poses rendered, ` +
        `variance = [${variances.map((v) => v.toFixed(0)).join(', ')}]`,
    );

    // Visual proof for the QA report.
    await page
      .locator('#scene-canvas')
      .screenshot({ path: 'test-results/threemf_bundle_canvas.png' });
  });
});
