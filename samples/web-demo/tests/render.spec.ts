import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { test, expect, sampleCanvas, assertCanvasContextAlive } from './helpers';

/**
 * SceneView Web Demo — visual regression / smoke tests.
 *
 * These tests load the web demo page, wait for the Filament engine to
 * initialize, and capture screenshots for visual comparison.
 *
 * Screenshots are stored in `tests/render.spec.ts-snapshots/` and compared
 * on subsequent runs. Update baselines with `--update-snapshots`.
 *
 * Full per-tab / per-demo catalog coverage lives in `catalog.spec.ts`
 * (issue #1564). This file stays as the lightweight load + branding +
 * tab-regression smoke layer.
 */

test.describe('SceneView Web Demo Rendering', () => {

  // The demo has no viewer of its own: `js/sceneview.js` is staged from
  // website-static/ by the webServer command (#4316). `reuseExistingServer`
  // skips that command when port 8080 is already bound, so a local run can
  // serve a viewer staged from an older checkout. Fail loudly instead.
  test('served viewer is the website viewer', async ({ request }) => {
    test.skip(!!process.env.WEB_DEMO_URL, 'a remote demo serves its own deployed viewer');
    const source = readFileSync(
      join(__dirname, '..', '..', '..', 'website-static', 'js', 'sceneview.js'), 'utf8');
    const response = await request.get('js/sceneview.js');
    expect(response.status()).toBe(200);
    expect(
      (await response.text()) === source,
      'samples/web-demo/site/js/sceneview.js is stale: re-run ' +
        '`cp ../../website-static/js/sceneview.js site/js/sceneview.js` from samples/web-demo',
    ).toBe(true);
  });

  test('page loads and shows canvas', async ({ page }) => {
    await page.goto('/?studio=false');
    await expect(page.locator('#studio-toggle')).not.toHaveClass(/active/);
    await expect(page.locator('#studio-toggle')).toHaveAttribute('aria-checked', 'false');

    // Wait for the canvas element to be present
    const canvas = page.locator('#scene-canvas');
    await expect(canvas).toBeVisible({ timeout: 30_000 });

    // The loading overlay should eventually disappear
    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });

    expect(await page.evaluate(() => (window as any).sceneViewInstance._studio)).toBeNull();

    // Capture full-page screenshot
    await page.screenshot({
      path: 'test-results/01_page_loaded.png',
      fullPage: false,
    });
  });

  // Keep the public default covered end to end; other specs isolate their features
  // from the studio's reflection and post-processing cost on software WebGL.
  test('default studio loads a model and renders non-blank content', async ({ page }) => {
    await page.goto('/');

    // Wait for loading to complete
    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });

    // Engine readiness alone does not guarantee that the default model loaded.
    await expect.poll(() => page.evaluate(() => {
      const viewer = (window as any).sceneViewInstance;
      return !!(viewer && viewer._asset && viewer._studio && viewer._studioParts.floor);
    }), { timeout: 30_000 }).toBe(true);
    await expect(page.locator('#studio-toggle')).toHaveClass(/active/);
    await expect(page.locator('#studio-toggle')).toHaveAttribute('aria-checked', 'true');

    // Give Filament a moment to render frames
    await page.waitForTimeout(2000);

    // Hard-assert the WebGL context is alive and the canvas shows pixels.
    // SwiftShader (`--enable-unsafe-swiftshader` in playwright.config.ts) gives
    // headless CI a real software-rasterised context, so this can be a true
    // failure signal — no more green-on-nothing (issues #1593, #1674).
    await assertCanvasContextAlive(page, 'canvas renders non-blank content');

    const { hasContent, headlessGpuOk } = await sampleCanvas(page);

    // Capture screenshot regardless of content check
    await page.screenshot({
      path: 'test-results/02_canvas_content.png',
      fullPage: false,
    });

    expect(headlessGpuOk, 'canvas element is missing or zero-sized').toBe(true);
    expect(
      hasContent,
      'canvas appears blank — Filament rendered nothing visible',
    ).toBe(true);
  });

  test('model results panel is visible', async ({ page }) => {
    await page.goto('/?studio=false');

    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });

    // The Models panel lists CDN model cards.
    const panel = page.locator('#panel-models');
    await expect(panel).toBeVisible();

    const cards = page.locator('#model-results .result-card');
    expect(await cards.count()).toBeGreaterThan(0);

    // Screenshot with UI visible
    await page.screenshot({
      path: 'test-results/03_model_results.png',
      fullPage: false,
    });
  });

  test('every tab activates its matching panel', async ({ page }) => {
    // 66 s on the slowest of 29 nightly runners, 26 s on the fastest (#5328).
    // A hung page still fails: 10 s per assertion, 180 s for the whole test.
    test.slow();
    await page.goto('/?studio=false');

    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });

    // Regression guard for issue #1503: switchTab() must toggle every
    // `panel-*` section, not just some of them. A blank side panel on Models /
    // Physics / Settings shipped because a hand-written list of panels drifted
    // from the `data-tab` attributes, so the tabs are read from the page here.
    const tabs = await page.locator('.tab-btn').evaluateAll((buttons) =>
      buttons.map((button) => button.getAttribute('data-tab') ?? ''));
    expect(tabs).toEqual(expect.arrayContaining(['models', 'audio', 'settings', 'credits']));

    for (const tab of tabs) {
      await page.locator(`.tab-btn[data-tab="${tab}"]`).click();

      // The clicked tab and its panel are active, and nothing else is. One
      // read covers them all: asking about each panel in turn cost 80 round
      // trips to a page whose main thread is busy rasterising in software.
      await expect.poll(() => page.evaluate(() => ({
        tabs: Array.from(document.querySelectorAll('.tab-btn.active'),
          (button) => button.getAttribute('data-tab')),
        panels: Array.from(document.querySelectorAll('.panel.active'), (panel) => panel.id),
      })), { message: `the ${tab} tab and only its panel are active` })
        .toEqual({ tabs: [tab], panels: [`panel-${tab}`] });
      await expect(page.locator(`#panel-${tab}`)).toBeVisible();
    }

    // The Credits tab says which models were modified, as CC-BY asks (#6243).
    await expect(page.locator('#credits-list .credit-card', { hasText: 'Vespa' })).toContainText('Modified derivative');

    await page.screenshot({
      path: 'test-results/06_tabs.png',
      fullPage: false,
    });
  });

  test('catalog tabs expose working controls (issue #1362)', async ({ page }) => {
    test.slow(); // up to 46 s on the slowest nightly runner (#5328)
    await page.goto('/?studio=false');

    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });

    // Lighting — add a directional light, then clear added lights.
    await page.locator('.tab-btn[data-tab="lighting"]').click();
    await page.locator('.geo-add-btn[data-light="directional"]').click();
    await page.locator('.geo-add-btn[data-light="point"]').click();
    await expect(page.locator('#light-clear')).toBeVisible();
    await page.locator('#light-clear').click();

    // Animation — model selector + Play/Stop controls present.
    await page.locator('.tab-btn[data-tab="animation"]').click();
    await expect(page.locator('#anim-model-select')).toBeVisible();
    await expect(page.locator('#anim-play')).toBeEnabled();
    await expect(page.locator('#anim-stop')).toBeEnabled();

    // Text — type and add a text node.
    await page.locator('.tab-btn[data-tab="text"]').click();
    await page.locator('#text-input').fill('Hello SceneView');
    await page.locator('#text-add').click();
    await expect(page.locator('#text-clear')).toBeVisible();

    // Environment — preset select, intensity and bloom controls present.
    await page.locator('.tab-btn[data-tab="environment"]').click();
    await expect(page.locator('#env-preset')).toBeVisible();
    await page.locator('#env-preset').selectOption('cool');
    await page.locator('#env-bloom-toggle').click();
    await expect(page.locator('#env-bloom-toggle')).toHaveClass(/active/);

    await page.screenshot({
      path: 'test-results/07_catalog_tabs.png',
      fullPage: false,
    });
  });

  test('switching models updates the scene', async ({ page }) => {
    await page.goto('/?studio=false');

    const overlay = page.locator('#loading-overlay');
    await expect(overlay).toHaveClass(/hidden/, { timeout: 45_000 });
    await page.waitForTimeout(1000);

    // The CDN gallery renders `.result-card` entries — the demo has no
    // `.model-chip` element (the old selector silently matched nothing).
    const cards = page.locator('#model-results .result-card');
    const count = await cards.count();
    expect(count, 'CDN model gallery should list models').toBeGreaterThan(1);

    // Click the second model card and wait for the model to load.
    await cards.nth(1).click();
    await page.waitForTimeout(3000);

    // Capture after switch
    await page.screenshot({
      path: 'test-results/04_model_switched.png',
      fullPage: false,
    });
  });

  test('top bar branding is correct', async ({ page }) => {
    await page.goto('/?studio=false');

    // Check logo text
    const logoText = page.locator('.logo-text');
    await expect(logoText).toHaveText('SceneView');
    await expect(page.locator('.page-title')).toContainText('Web demo');
    // The way into the docs, from the top bar.
    await expect(page.locator('#use-in-app')).toHaveAttribute('href', '/docs/quickstart-web/');

    // Check version badge
    const version = page.locator('.logo-version');
    await expect(version).toHaveText(/^v\d+\.\d+\.\d+$/);

    await page.screenshot({
      path: 'test-results/05_branding.png',
      fullPage: false,
    });
  });
});
