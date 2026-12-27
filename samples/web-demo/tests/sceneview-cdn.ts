import { join } from 'node:path';
import type { Page } from '@playwright/test';

const bundle = join(__dirname, '../site/kotlin-bundle');
const site = join(__dirname, '../../../website-static');
const assets: Record<string, string> = {
  '/js/filament-web/filament.js': join(bundle, 'filament.js'),
  '/js/filament-web/filament.wasm': join(bundle, 'filament.wasm'),
  '/js/sceneview-web.js': join(bundle, 'sceneview-web.js'),
  '/js/sceneview-mesh.mjs': join(bundle, 'sceneview-mesh.mjs'),
  '/js/widget-fallback.js': join(site, 'js/widget-fallback.js'),
  '/assets/environments/neutral_ibl.ktx': join(site, 'environments/neutral_ibl.ktx'),
};

/** Serve the staged files at their public URLs and record which SDK files the page asks for. */
export async function serveSceneViewCdn(page: Page) {
  const requests: string[] = [];
  await page.route('https://sceneview.dev/**', route => {
    const url = new URL(route.request().url());
    if (url.pathname.startsWith('/js/sceneview-')) requests.push(url.href);
    const path = assets[url.pathname];
    if (!path) return route.abort();
    return route.fulfill({
      path, contentType: path.endsWith('.mjs') ? 'text/javascript' : undefined,
      headers: { 'Access-Control-Allow-Origin': '*' },
    });
  });
  return requests;
}

/** The host supplies the HTML. Its policy allows the CDN scripts but blocks WebAssembly. */
export async function openModelWidget(page: Page) {
  const { WIDGET_3D_VIEWER_HTML } = await import('../../../mcp/src/widgets');
  const requests = await serveSceneViewCdn(page);
  const widget = 'https://mcp-host.test/widget';
  await page.route(widget, route => route.fulfill({
    contentType: 'text/html', body: WIDGET_3D_VIEWER_HTML,
    headers: { 'Content-Security-Policy': "script-src https://sceneview.dev 'unsafe-inline'" },
  }));
  await page.goto(widget);
  return requests;
}
