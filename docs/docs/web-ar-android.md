---
title: "Why doesn't “View in your space” open AR on Android?"
description: "Google's Scene Viewer closes as soon as it opens on Android (model-viewer issue 5210). What is affected (Shopify's built-in AR button, Scene Viewer links and intents), what still works (WebXR in Chrome), and how to route Android shoppers to it."
---

# Why doesn't “View in your space” open AR on Android?

## Answer

Since late October 2026 (first reported on **October 26, 2026**), Google's **Scene Viewer**
closes as soon as it opens on Android: the screen flashes, then the shopper is back on the page. Every button that hands Android to Scene
Viewer is affected. That covers Shopify's built-in “View in your space” button, `<model-viewer>`
pages that list `scene-viewer` first, `intent://arvr.google.com/scene-viewer/…` links, and the
Scene Viewer intent sent from an Android app. Google tracks it in
[model-viewer issue 5210](https://github.com/google/model-viewer/issues/5210). On November 12 a
Google engineer wrote there that the service had been turned down temporarily after a security
issue was found, and that the fix was not rolled out yet, with no date; there was still none on December 10, 2026.

**WebXR still works.** In Chrome on a phone that supports ARCore, a page that opens AR through
WebXR places the model in the room as before. The fix is to route Android to WebXR, and to keep
Apple's Quick Look (USDZ) for iPhone, which is not affected.

## What fails and what still works

| Entry point | Android route | State |
|---|---|---|
| Shopify theme “View in your space” button (`data-shopify-xr`, Shopify-XR) | Scene Viewer | Closes on open |
| `<model-viewer ar ar-modes="scene-viewer …">` | Scene Viewer | Closes on open |
| A link to `intent://arvr.google.com/scene-viewer/1.0?file=…` | Scene Viewer | Closes on open |
| Android app: `ACTION_VIEW` on `https://arvr.google.com/scene-viewer/1.0` with package `com.google.ar.core` | Scene Viewer | Closes on open |
| `<model-viewer ar>` with the default `ar-modes` (`webxr scene-viewer quick-look`), in Chrome on an ARCore phone | WebXR | Works |
| Any page on iPhone or iPad (Quick Look, USDZ) | Quick Look | Not affected |

The Android app intent result above was verified on a Pixel 4a (Google app 17.80, ARCore 1.57) on December 10, 2026.

`<model-viewer>` tries the modes in the order of `ar-modes` and uses the first one the browser
supports. Chrome on an ARCore phone supports WebXR, so the default order normally never reaches
Scene Viewer there. It still falls back to Scene Viewer when the WebXR session fails to start, or
when WebXR is unavailable, for example inside a third-party iframe without
`allow="xr-spatial-tracking"`. Pages break when they put `scene-viewer` first, or when they skip `<model-viewer>`
and launch Scene Viewer directly, which is what Shopify-XR does.

## Fix it on a web page

Put WebXR first and leave Scene Viewer out while it is down:

```html
<model-viewer
  src="chair.glb"
  ios-src="chair.usdz"
  alt="Oak armchair"
  ar
  ar-modes="webxr quick-look"
  ar-scale="fixed"
  camera-controls>
</model-viewer>
```

On an Android phone or browser without WebXR, `<model-viewer>` then hides its AR button instead
of showing one that closes. If the viewer sits in an iframe from another origin, add
`allow="xr-spatial-tracking"` to that iframe, or WebXR is unavailable there and the button
disappears. `ar-scale="fixed"` keeps the product at its authored size. Load
`<model-viewer>` itself as its [documentation](https://modelviewer.dev/) shows.

On Shopify, the theme's built-in button always uses Shopify-XR. To give Android shoppers working
AR, render the product's GLB and USDZ in a `<model-viewer>` element like the one above (for
example in a Custom Liquid block), or use an app that opens WebXR on Android.

## Check a Shopify product page

The free [Android AR check](https://sceneview.dev/shopify/check/) reads a public Shopify product
page and says whether its AR button goes through Scene Viewer. It then shows the store's own
model in Chrome WebXR on Android and in Quick Look on iPhone, with a QR code to open the test on
a phone. It needs no account. SceneView stores neither the product address nor the result;
Cloudflare caches the result and the model files for up to five minutes, and its request logs,
kept for a few days, may include the address.

## Fix it in an Android app

An app that sends the Scene Viewer intent gets the same closing screen. Place the product inside
the app instead with SceneView: load the GLB with `rememberModelInstance` and let
`AutoPlacementScene` with `AutoPlacementModel` place it at its authored size on the first floor
or tabletop it finds, with no hit-test code. See
[AR product viewer: Unity or native?](recipes/ar-product-viewer-unity-or-native.md) for the
complete composable, and [AR furniture placement](recipes/ar-furniture-placement-compose.md) for
a catalog with several pieces.

## What about SceneView on the web?

[SceneView Web](quickstart-web.md) renders glTF and GLB in the browser with Filament.js. Its WebXR
AR entry is not in the published package yet, so for AR from a web page today, use
`<model-viewer>` with WebXR as shown above.
