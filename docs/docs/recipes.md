---
title: Recipes — SceneView Cookbook
description: "Copy-paste code patterns for SceneView: model loading, animations, camera control, gestures, lighting, AR placement, Compose UI integration and materials."
---

# Recipes / Cookbook

Visual copy-paste patterns for **SceneView {{ sceneview_version }}** and Jetpack Compose — see what each recipe renders before copying the code. Blocks without explicit imports use packages listed in [`llms-full.txt`](https://sceneview.dev/llms-full.txt).

<div class="sv-chip-row">
  <span class="sv-chip">Android {{ sceneview_version }}</span>
  <span class="sv-chip">Jetpack Compose &amp; ARCore</span>
</div>

<div class="sv-jump-pills">
  <a class="sv-pill-link" href="#complete-samples">Complete samples</a>
  <a class="sv-pill-link" href="#standalone-recipes">AR &amp; pipeline guides</a>
  <a class="sv-pill-link" href="#loading--display">Loading</a>
  <a class="sv-pill-link" href="#animation">Animation</a>
  <a class="sv-pill-link" href="#camera">Camera</a>
  <a class="sv-pill-link" href="#interaction">Interaction</a>
  <a class="sv-pill-link" href="#lighting--environment">Lighting</a>
  <a class="sv-pill-link" href="#ar-patterns">AR patterns</a>
  <a class="sv-pill-link" href="#layout--composition">Layout &amp; ViewNode</a>
  <a class="sv-pill-link" href="#materials">Materials</a>
</div>

## Complete samples

One Kotlin file each, imports included, compiled against the current SDK. Shorter excerpts after it show variations. Each page also gives the prompt that asks a coding agent for the same screen.

<!-- recipe-pages:start -->

<p class="sv-gallery-heading">3D Models & Stage</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="/docs/recipes/model-viewer/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/model-node-light.webp" width="480" height="384" decoding="async" alt="3D statue model centered in studio lighting with SceneView ModelNode">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/model-node-dark.webp" width="480" height="384" loading="lazy" decoding="async" alt="3D statue model centered in studio lighting with SceneView ModelNode">
  </span>
  <span class="sv-gallery-card__intent">Orbit & auto-fit a GLB model</span>
  <span class="sv-gallery-card__node">Model Viewer</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/animated-model/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/animated-fox-card-light.webp" width="480" height="360" decoding="async" alt="Khronos Fox running mid-stride on a studio grid">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/animated-fox-card-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="Khronos Fox running mid-stride on a studio grid">
  </span>
  <span class="sv-gallery-card__intent">Play, loop, and scrub glTF clips</span>
  <span class="sv-gallery-card__node">Animated Model</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/multi-model/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/multi-model-studio-light.webp" width="1200" height="900" decoding="async" alt="Four independent GLB products arranged together in one SceneView stage">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/multi-model-studio-dark.webp" width="1200" height="900" loading="lazy" decoding="async" alt="Four independent GLB products arranged together in one SceneView stage">
  </span>
  <span class="sv-gallery-card__intent">Place several GLBs on one stage</span>
  <span class="sv-gallery-card__node">Multi-Model Scene</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/procedural-geometry/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/geometry-primitives-light.webp" width="800" height="640" loading="lazy" decoding="async" alt="Seven built-in SceneView geometry primitives on a studio backdrop">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/geometry-primitives-dark.webp" width="800" height="640" loading="lazy" decoding="async" alt="Seven built-in SceneView geometry primitives on a studio backdrop">
  </span>
  <span class="sv-gallery-card__intent">Cube, sphere, cone, cylinder & torus</span>
  <span class="sv-gallery-card__node">Procedural Geometry</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/physics/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/physics-balls-card-light.webp" width="480" height="360" loading="lazy" decoding="async" alt="Rubber, chrome, brass, and glass spheres rolling on a tiltable wooden tray">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/physics-balls-card-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="Rubber, chrome, brass, and glass spheres rolling on a tiltable wooden tray">
  </span>
  <span class="sv-gallery-card__intent">Gravity, collisions & frame updates</span>
  <span class="sv-gallery-card__node">Physics Simulation</span>
</a>

</div>

<p class="sv-gallery-heading">Interaction, Lighting & Commerce</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="/docs/recipes/product-configurator/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/product-configurator-watch-card-light.webp" width="480" height="384" loading="lazy" decoding="async" alt="Chronograph Watch configured with blue anodized accents in studio lighting">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/product-configurator-watch-card-dark.webp" width="480" height="384" loading="lazy" decoding="async" alt="Chronograph Watch configured with blue anodized accents in studio lighting">
  </span>
  <span class="sv-gallery-card__intent">Live color, metalness & roughness swatches</span>
  <span class="sv-gallery-card__node">Product Configurator</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/product-page/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/product-page-card-light.webp" width="480" height="360" loading="lazy" decoding="async" alt="3D sneaker product hero rendered with studio shadow in light and dark theme">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/product-page-card-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="3D sneaker product hero rendered with studio shadow in light and dark theme">
  </span>
  <span class="sv-gallery-card__intent">E-commerce 3D hero + AR CTA + variants</span>
  <span class="sv-gallery-card__node">Product Page</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/model-parts/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/picking-totem-light.webp" width="800" height="640" loading="lazy" decoding="async" alt="Sculptural Atelier Totem with individually pickable cobalt arch and terracotta parts">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/picking-totem-dark.webp" width="800" height="640" loading="lazy" decoding="async" alt="Sculptural Atelier Totem with individually pickable cobalt arch and terracotta parts">
  </span>
  <span class="sv-gallery-card__intent">Tap individual sub-meshes with onPartTap</span>
  <span class="sv-gallery-card__node">Tap a Part of a Model</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/editable-model/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/camera-gestures-card-light.webp" width="480" height="360" loading="lazy" decoding="async" alt="Living-room furniture set under interactive camera and object gesture controls">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/camera-gestures-card-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="Living-room furniture set under interactive camera and object gesture controls">
  </span>
  <span class="sv-gallery-card__intent">Drag, pinch to scale & two-finger twist</span>
  <span class="sv-gallery-card__node">Editable Model</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/text-labels/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/twod-in-3d-card-light.webp" width="480" height="360" loading="lazy" decoding="async" alt="Floating ImageNode, VideoNode, and interactive labels in a 3D Compose scene">
  </span>
  <span class="sv-gallery-card__intent">Floating ViewNode cards & billboards</span>
  <span class="sv-gallery-card__node">3D Text Labels</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/environment-lighting/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/lighting-panorama-card.webp" width="480" height="360" loading="lazy" decoding="async" alt="Lantern model illuminated by a 360-degree outdoor panorama HDR environment">
  </span>
  <span class="sv-gallery-card__intent">360° HDR skybox + image-based reflections</span>
  <span class="sv-gallery-card__node">Environment Lighting</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/contact-shadow/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/contact-shadow-wall-light.webp" width="688" height="520" loading="lazy" decoding="async" alt="Wall clock with procedural ContactShadow on the left compared with an unshadowed clock on the right">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/contact-shadow-wall-dark.webp" width="688" height="520" loading="lazy" decoding="async" alt="Wall clock with procedural ContactShadow on the left compared with an unshadowed clock on the right">
  </span>
  <span class="sv-gallery-card__intent">Procedural soft AO on floors & walls</span>
  <span class="sv-gallery-card__node">Contact Shadow</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/ground-shadow-catcher/">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/guides/chair-studio-light.webp" width="800" height="450" loading="lazy" decoding="async" alt="Armchair casting a soft directional ground shadow onto an invisible shadow catcher">
    <img class="sv-theme-dark" src="/docs/assets/images/guides/chair-studio-dark.webp" width="800" height="450" loading="lazy" decoding="async" alt="Armchair casting a soft directional ground shadow onto an invisible shadow catcher">
  </span>
  <span class="sv-gallery-card__intent">Invisible floor receiving directional sun shadow</span>
  <span class="sv-gallery-card__node">Ground Shadow Catcher</span>
</a>

</div>

<p class="sv-gallery-heading">AR, Camera & Device Support</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="/docs/recipes/ar-tap-to-place/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/ar-tap-to-place-card.webp" width="480" height="360" loading="lazy" decoding="async" alt="True-size Air Jordan sneaker placed on an indoor wood floor via AR hit-testing">
  </span>
  <span class="sv-gallery-card__intent">Automatic plane reticle & tap-to-anchor</span>
  <span class="sv-gallery-card__node">AR Placement</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/ar-wall-placement/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/ar-planes-room-card.webp" width="480" height="384" loading="lazy" decoding="async" alt="ARCore plane detection showing horizontal floor dots and dashed vertical wall contours">
  </span>
  <span class="sv-gallery-card__intent">Detect vertical walls & hang framed art</span>
  <span class="sv-gallery-card__node">AR Wall Placement</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/ar-without-arcore/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/ar-fallback-3d-card-light.webp" width="480" height="360" loading="lazy" decoding="async" alt="Model chooser showing 3D Lantern stage when ARCore is unavailable">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/ar-fallback-3d-card-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="Model chooser showing 3D Lantern stage when ARCore is unavailable">
  </span>
  <span class="sv-gallery-card__intent">Check ARCore availability & fall back to 3D</span>
  <span class="sv-gallery-card__node">AR Without ARCore</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/point-and-ask/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/point-and-ask-card.webp" width="480" height="360" loading="lazy" decoding="async" alt="Point and Ask AR spatial answer callout hovering beside furniture in a room">
  </span>
  <span class="sv-gallery-card__intent">On-device AI explanation anchored in AR</span>
  <span class="sv-gallery-card__node">Point & Ask</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/ar-face/">
  <span class="sv-gallery-card__thumb">
    <svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="468-point face mesh tracking diagram" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><ellipse cx="160" cy="116" rx="52" ry="66" fill="var(--surface)" stroke="var(--brand-sceneview-text)" stroke-width="1.6" stroke-dasharray="5 3"/><path d="M160 50v132M108 116h104M124 76l72 80M196 76l-72 80" stroke="var(--hairline)" stroke-width="1.1"/><circle cx="132" cy="84" r="4" fill="var(--brand-sceneview-text)"/><circle cx="188" cy="84" r="4" fill="var(--brand-sceneview-text)"/><circle cx="160" cy="124" r="4.5" fill="#f59e0b"/><text x="160" y="205" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">468-vertex AugmentedFaceNode</text></svg>
  </span>
  <span class="sv-gallery-card__intent">Front-camera 468-point mesh & nose anchors</span>
  <span class="sv-gallery-card__node">AR Face Filter</span>
</a>

<a class="sv-gallery-card" href="/docs/recipes/camera-exposure/">
  <span class="sv-gallery-card__thumb">
    <svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Aperture, shutter speed, and ISO exposure diagram" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="34" y="42" width="108" height="44" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="88" y="69" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">f/2.0</text><rect x="34" y="98" width="108" height="44" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="88" y="125" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">1/125 s</text><rect x="34" y="154" width="108" height="44" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="88" y="181" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">ISO 200</text><line x1="144" y1="120" x2="178" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="178,120 171.8,123.2 171.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="184" y="64" width="102" height="112" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="235" y="112" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">FILAMENT</text><text x="235" y="132" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">setExposure</text></svg>
  </span>
  <span class="sv-gallery-card__intent">Tune aperture, shutter speed & ISO to match EV</span>
  <span class="sv-gallery-card__node">AR Camera Exposure</span>
</a>

</div>

<!-- recipe-pages:end -->

## Standalone recipes

<div class="sv-gallery-grid">
<a class="sv-gallery-card" href="/docs/recipes/tap-to-place-ar-compose/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/ar-tap-to-place-card.webp" width="480" height="360" loading="lazy" decoding="async" alt="True-size sneaker anchored on a wood floor with ARCore">
  </span>
  <span class="sv-gallery-card__intent">Manual reticle tap-to-place with PlacementScene</span>
  <span class="sv-gallery-card__node">Tap to place in AR</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/ar-plane-detection-compose/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/ar-surfaces-grid.webp" width="800" height="640" loading="lazy" decoding="async" alt="Detected wood floor dot grid and hit-test ring in AR">
  </span>
  <span class="sv-gallery-card__intent">Track floor &amp; wall planes and custom markers</span>
  <span class="sv-gallery-card__node">ARCore Plane Detection</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/ar-furniture-placement-compose/">
  <span class="sv-gallery-card__thumb sv-gallery-card__thumb--cover">
    <img src="/docs/assets/images/recipes/ar-furniture-resize.webp" width="520" height="409" loading="lazy" decoding="async" alt="SheenChair placed on a room floor with ring scale overlay">
  </span>
  <span class="sv-gallery-card__intent">Real-size furniture catalog, drag &amp; shadows</span>
  <span class="sv-gallery-card__node">AR Furniture Placement</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/arcore-geospatial-compose/">
  <span class="sv-gallery-card__thumb"><svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Lat/Lon to VPS geospatial anchor diagram" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="34" y="36" width="252" height="44" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="160" y="63" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">lat · lon · alt (WGS84)</text><line x1="160" y1="80" x2="160" y2="104" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="160,104 156.8,97.8 163.2,97.8" fill="var(--brand-sceneview-text)"/><rect x="34" y="108" width="252" height="44" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="160" y="135" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">Earth + accuracy &lt;= 5 m</text><line x1="160" y1="152" x2="160" y2="176" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="160,176 156.8,169.8 163.2,169.8" fill="var(--brand-sceneview-text)"/><text x="160" y="198" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">AnchorNode in meter space</text></svg></span>
  <span class="sv-gallery-card__intent">WGS84 latitude, longitude &amp; Terrain anchors</span>
  <span class="sv-gallery-card__node">ARCore Geospatial API</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/ar-product-viewer-unity-or-native/">
  <span class="sv-gallery-card__thumb"><svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Native Compose SceneView vs embedded Unity runtime diagram" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="32" y="38" width="120" height="140" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="92" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">NATIVE</text><text x="92" y="112" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">AutoPlacement</text><text x="92" y="152" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">1 runtime</text><rect x="168" y="38" width="120" height="140" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="228" y="64" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">UNITY</text><text x="228" y="112" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">JNI bridge</text><text x="228" y="152" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">2 runtimes</text><text x="160" y="204" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">Kotlin state vs engine IPC</text></svg></span>
  <span class="sv-gallery-card__intent">Compare native Compose vs Unity AR Foundation</span>
  <span class="sv-gallery-card__node">Unity vs. Native AR</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/android-mobile-jetpack-xr-bridge/">
  <span class="sv-gallery-card__thumb"><svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Shared SceneScope composable across mobile SceneView and Jetpack XR" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="70" y="34" width="180" height="44" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="160" y="61" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">InspectionContent()</text><line x1="126" y1="78" x2="88" y2="122" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="88,122 89.6,115.2 94.5,119.4" fill="var(--brand-sceneview-text)"/><line x1="194" y1="78" x2="232" y2="122" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="232,122 225.5,119.4 230.4,115.2" fill="var(--brand-sceneview-text)"/><rect x="30" y="128" width="118" height="68" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="89" y="166" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Mobile Scene</text><rect x="172" y="128" width="118" height="68" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="231" y="166" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">XR Preview</text></svg></span>
  <span class="sv-gallery-card__intent">Reuse SceneScope content across mobile &amp; XR</span>
  <span class="sv-gallery-card__node">Mobile + Jetpack XR</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/blender-pipeline/">
  <span class="sv-gallery-card__thumb"><svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Blender to binary glTF GLB to SceneView pipeline" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="30" y="76" width="72" height="72" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="66" y="116" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Blender</text><line x1="102" y1="112" x2="122" y2="112" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="122,112 115.8,115.2 115.8,108.8" fill="var(--brand-sceneview-text)"/><rect x="126" y="76" width="68" height="72" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="160" y="116" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">.glb</text><line x1="194" y1="112" x2="214" y2="112" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="214,112 207.8,115.2 207.8,108.8" fill="var(--brand-sceneview-text)"/><rect x="218" y="76" width="72" height="72" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="254" y="116" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Scene</text><text x="160" y="188" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">Meters · +Y up · Baked PBR</text></svg></span>
  <span class="sv-gallery-card__intent">Export scale-accurate PBR GLBs from Blender</span>
  <span class="sv-gallery-card__node">Blender Asset Pipeline</span>
</a>
<a class="sv-gallery-card" href="/docs/recipes/measure-ar-funnel/">
  <span class="sv-gallery-card__thumb"><svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="Five-step AR funnel telemetry flow" xmlns="http://www.w3.org/2000/svg"><rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/><rect x="44" y="42" width="232" height="20" rx="5" fill="var(--brand-sceneview-text)" opacity="0.9"/><rect x="44" y="72" width="186" height="20" rx="5" fill="var(--brand-sceneview-text)" opacity="0.72"/><rect x="44" y="102" width="136" height="20" rx="5" fill="#16a34a" opacity="0.85"/><rect x="44" y="132" width="96" height="20" rx="5" fill="#f59e0b" opacity="0.85"/><rect x="44" y="162" width="58" height="20" rx="5" fill="#dc2626" opacity="0.8"/><text x="160" y="206" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">Created -&gt; Track -&gt; Placed · Guards</text></svg></span>
  <span class="sv-gallery-card__intent">Track session, plane &amp; placement drop-off</span>
  <span class="sv-gallery-card__node">Measure Your AR Funnel</span>
</a>
</div>


---

## Loading & Display

### Load a model from a URL

Use the HTTPS link to a downloadable model file from your asset provider.

`rememberModelInstance` accepts both **asset paths** and **https URLs**.
It returns `null` while the file downloads and if the load fails.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/nodes/model-node-light.webp" width="480" height="384" loading="lazy" decoding="async" alt="3D statue GLB rendered in studio stage lighting">
<img class="sv-theme-dark" src="/docs/assets/images/nodes/model-node-dark.webp" width="480" height="384" loading="lazy" decoding="async" alt="3D statue GLB rendered in studio stage lighting">
<p class="sv-shot-cap">Studio backdrop and soft ground shadow (<code>SceneStage.Studio</code>).</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun RemoteModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        stage = SceneStage.Studio,   // your screen behind the model, a soft shadow under it
    ) {
        val instance = rememberModelInstance(
            modelLoader,
            "https://example.com/models/robot.glb"
        )
        instance?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
```

</div>
</div>

### Load multiple models

Call `rememberModelInstance` once per model. Each loads independently and appears
when ready.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/recipes/multi-model-android-dark.webp" width="480" height="360" loading="lazy" decoding="async" alt="Multiple GLB models positioned side by side on a dark studio stage">
<p class="sv-shot-cap">Multiple <code>ModelNode</code> assets arranged on a single stage.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun MultiModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        val toyCar = rememberModelInstance(modelLoader, "models/toy_car.glb")
        val fox    = rememberModelInstance(modelLoader, "models/Fox.glb")

        toyCar?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = -1f, z = -2f)
            )
        }
        fox?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = 1f, z = -2f),
                autoAnimate = true
            )
        }
    }
}
```

</div>
</div>

### Show a loading indicator while model loads

`rememberModelInstance` returns `null` while loading and after a failure. The spinner below
stays visible if the file is missing. To show an error or offer a retry, use
[`rememberModelLoadState`](#show-load-progress-and-errors-for-large-models).

```kotlin
@Composable
fun ModelWithLoadingIndicator() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val instance = rememberModelInstance(modelLoader, "models/large_scene.glb")

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            instance?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f)
            }
        }

        // Overlay a spinner while the model is still null
        if (instance == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
```

### Show load progress and errors for large models

Generated or scanned models are often 5–60 MB with 4K textures. `rememberModelLoadState` reports
how far the load is (`Reading` the file, `Creating` the asset, decoding `Textures`) and why it
failed, instead of a bare `null`. `Ready` normally arrives once every texture is final, so the
model does not pop in untextured. The exception is a stall: if no texture makes progress for 10 s,
`Ready` arrives with a texture possibly still decoding, and the stall is logged.

```kotlin
@Composable
fun GeneratedModel(url: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    when (val state = rememberModelLoadState(modelLoader, url)) {
        is ModelLoadState.Loading -> LinearProgressIndicator(
            progress = { state.progress.fraction }
        )
        is ModelLoadState.Ready -> SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            ModelNode(modelInstance = state.instance, scaleToUnits = 1.0f)
        }
        is ModelLoadState.Failed -> Text(
            if (state.error is UnsupportedGltfExtensionException) "This model format is not supported"
            else "Could not load the model"
        )
    }
}
```

Outside Compose, `modelLoader.awaitModelInstance(location) { progress -> }` waits for textures
(or a stall) and rethrows the original exception if reading the main file fails.
A missing external `.bin` gives an `IllegalArgumentException`. A missing texture is skipped.

To load a fallback on a read error, check `loadModel` or `loadModelInstance` for `null`, or
`loadInstancedModel` for an empty list. The same checks cover a model Filament cannot parse.

### Switch between models dynamically

Change the asset path via Compose state. `rememberModelInstance` automatically
loads the new model when the path changes.

```kotlin
val models = listOf(
    "models/toy_car.glb" to 1.0f,
    "models/Fox.glb" to 1.0f,
)

@Composable
fun ModelSwitcherScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var selectedIndex by remember { mutableIntStateOf(0) }
    val (path, fitSize) = models[selectedIndex]
    val instance = rememberModelInstance(modelLoader, path)

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            instance?.let {
                ModelNode(modelInstance = it, scaleToUnits = fitSize)
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            models.forEachIndexed { index, (name, _) ->
                FilterChip(
                    selected = index == selectedIndex,
                    onClick = { selectedIndex = index },
                    label = { Text(name.substringAfterLast("/")) }
                )
            }
        }
    }
}
```

---

## Animation

### Auto-play all animations

Set `autoAnimate = true` on `ModelNode`. All glTF animations play simultaneously.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/recipes/animated-fox-light.webp" width="320" height="714" loading="lazy" decoding="async" alt="Khronos Fox running animation with Run clip scrubber">
<img class="sv-theme-dark" src="/docs/assets/images/recipes/animated-fox-dark.webp" width="320" height="714" loading="lazy" decoding="async" alt="Khronos Fox running animation with Run clip scrubber">
<p class="sv-shot-cap">Continuous glTF skeletal playback on <code>Fox.glb</code>.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = true
        )
    }
}
```

</div>
</div>

### Play a specific animation by name

Set `autoAnimate = false` and pass the animation name. The name must match one
defined in the glTF file.

```kotlin
var currentAnimation by remember { mutableStateOf("Walk") }

SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = false,
            animationName = currentAnimation,
            animationLoop = true,
            animationSpeed = 1f
        )
    }
}

// Change currentAnimation to "Idle", "Run", etc. to switch animations.
```

### Loop an animation

Set `animationLoop = true` (and `animationSpeed`) with a named animation (`animationName`). Note that `autoAnimate = true` ignores `animationLoop` and `animationSpeed` and always loops all clips at `1f` speed.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/Fox.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            autoAnimate = false,
            animationName = "Walk",
            animationLoop = true,
            animationSpeed = 1.5f  // 1.5x speed
        )
    }
}
```

### Orbit the camera around a model (turntable)

Use Compose's `rememberInfiniteTransition` with SceneView's `animateRotation`
extension (`import io.github.sceneview.animation.Transition.animateRotation`) to spin a
pivot node that carries the camera, then apply the rotation via `onAnimationFrame` with
`cameraManipulator = null` so the default manipulator does not overwrite the scripted camera.
The model stays still and the camera circles it, so the lighting on the model does not turn.

```kotlin
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import io.github.sceneview.animation.Transition.animateRotation

@Composable
fun TurntableScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val centerNode = rememberNode(engine)

    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = -0.5f, z = 2.0f)
        lookAt(centerNode)
        centerNode.addChildNode(this)
    }

    val transition = rememberInfiniteTransition(label = "Spin")
    val rotation by transition.animateRotation(
        initialValue = Rotation(y = 0f),
        targetValue = Rotation(y = 360f),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000)
        )
    )

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = null,
        onAnimationFrame = {
            centerNode.rotation = rotation
            cameraNode.lookAt(centerNode)
        }
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f)
        }
    }
}
```

### Animate position with Compose

Drive a node's `position` from standard Compose animation APIs.

```kotlin
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

@Composable
fun BouncingModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val transition = rememberInfiniteTransition(label = "Bounce")
    val yOffset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Y"
    )

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(y = yOffset, z = -2f)
            )
        }
    }
}
```

---

## Camera

### Orbit camera at a chosen distance

Use `rememberCameraManipulator` with `orbitRadius` — the camera starts that many meters from
the target, along the default 3/4 viewing angle (`orbitRadius = 2.78f` is the stock
framing). The user can orbit, pan, and zoom.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraManipulator = rememberCameraManipulator(orbitRadius = 4.5f)
) {
    // nodes here
}
```

To place the eye yourself, pass `orbitHomePosition` (the initial eye position) and
`targetPosition` instead:

```kotlin
val cameraManipulator = rememberCameraManipulator(
    // Absolute eye position. Targets the origin here, so |orbitHomePosition| ≈ 4.47 m
    // is the distance the subject is framed from.
    orbitHomePosition = Position(x = 0f, y = 2f, z = 4f),
    targetPosition = Position(x = 0f, y = 0f, z = 0f)
)
```

!!! warning "`orbitHomePosition` is an absolute eye position, and its **length** is your framing distance"

    Filament's `OrbitManipulator` uses `orbitHomePosition` verbatim as the eye
    (`mEye = mProps.orbitHomePosition`, default `(0, 0, 1)`); it is never re-based on
    `targetPosition`, which only sets the orbit pivot and the initial look direction.

    On top of that, `SceneView`'s default `autoCenterContent = true` translates the DSL
    content so its bounding-box center lands on the **world origin**. The distance your
    subject is framed from is therefore `|orbitHomePosition|` — the coordinates you gave
    your nodes do not survive, and `targetPosition` does not enter into it:

    ```kotlin
    // Frames from |(0, 0.2, 1.2)| ≈ 1.22 m — NOT the 2.7 m that
    // |orbitHomePosition − targetPosition| suggests.
    rememberCameraManipulator(
        orbitHomePosition = Position(0f, 0.2f, 1.2f),
        targetPosition = Position(0f, 0f, -1.5f)
    )
    ```

    Prefer `rememberCameraManipulator(orbitRadius = …)`, which takes the distance directly;
    otherwise pass a vector of that **length**, or set
    `autoCenterContent = false` so authored world positions survive (the framing distance
    then becomes `|orbitHomePosition − contentCenter|`). Both readings coincide when the
    target is the origin — which is why every example on this page looks fine and why the
    discrepancy is hidden in origin-centered examples.

    The built-in double-tap toggles close-up/home, returning to the initial framing
    on the second double-tap; `onDoubleTap` also reaches your callback.

### Fixed camera looking at a point

Use `rememberCameraNode` instead of a manipulator for a static viewpoint.

```kotlin
val cameraNode = rememberCameraNode(engine) {
    position = Position(x = 3f, y = 2f, z = 5f)
    lookAt(Position(0f, 0f, 0f))
}

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    cameraManipulator = null  // disable orbit gestures
) {
    // nodes here
}
```

### Smooth camera transition

Use `node.transform()` with `smooth = true` to animate the camera to a new
position. Disable the default manipulator (`cameraManipulator = null`) and tick
`cameraNode.onFrame(it)` in `onAnimationFrame` so the smooth interpolation runs:

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/recipes/camera-gestures-light.webp" width="540" height="1170" loading="lazy" decoding="async" alt="Android Camera and object controls screen showing Hero, Front, Side, Top, and Close-up camera presets">
<img class="sv-theme-dark" src="/docs/assets/images/recipes/camera-gestures-dark.webp" width="540" height="1170" loading="lazy" decoding="async" alt="Android Camera and object controls screen showing Hero, Front, Side, Top, and Close-up camera presets">
<p class="sv-shot-cap">Smooth camera viewpoints in the Camera &amp; Gestures demo.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val cameraNode = rememberCameraNode(engine) {
    position = Position(0f, 2f, 5f)
    lookAt(Position(0f, 0f, 0f))
}

// Call this from a button click or any event:
fun flyToPosition(target: Position) {
    cameraNode.transform(
        position = target,
        smooth = true,
        smoothSpeed = 3f
    )
}

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    cameraManipulator = null,
    onAnimationFrame = { frameTimeNanos -> cameraNode.onFrame(frameTimeNanos) }
) {
    // ...
}
```

</div>
</div>

### Limit zoom range

Pass a custom `creator` to `rememberCameraManipulator`. On the default orbit manipulator,
`minZoomDistanceFactor` and `maxZoomDistanceFactor` clamp the camera distance as multiples of
its starting distance, and `pinchZoomSpeed` tunes the zoom speed. Combine with
`editableScaleRange` on interactive nodes to limit pinch-to-scale on individual objects.

```kotlin
// On the scene level — clamp the orbit camera distance and tune the zoom speed
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraManipulator = rememberCameraManipulator(
        creator = {
            CameraGestureDetector.DefaultCameraManipulator(
                eyePosition = Position(0f, 1f, 3f),
                targetPosition = Position(0f, 0f, 0f),
                pinchZoomSpeed = 1f / 30f     // default 1/60; higher zooms faster
            ).apply {
                minZoomDistanceFactor = 0.5f  // no closer than half the starting distance
                maxZoomDistanceFactor = 2f    // no farther than twice the starting distance
            }
        }
    )
) {
    // On a per-node level — clamp pinch-to-scale range
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            isEditable = true,
            apply = { editableScaleRange = 0.5f..2.0f }
        )
    }
}
```

---

## Interaction

### Tap to select a node

Use `onGestureListener` with `onSingleTapConfirmed`. The `node` parameter is
the tapped node (or `null` if the user tapped empty space).

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/recipes/picking-totem-light.webp" width="800" height="640" loading="lazy" decoding="async" alt="Atelier Totem 3D model with distinct pickable geometric parts in light studio">
<img class="sv-theme-dark" src="/docs/assets/images/recipes/picking-totem-dark.webp" width="800" height="640" loading="lazy" decoding="async" alt="Atelier Totem 3D model with distinct pickable geometric parts in dark studio">
<p class="sv-shot-cap">Hit-testing individual scene nodes on tap (Studio Totem fixture).</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
var selectedNode by remember { mutableStateOf<String?>(null) }

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { event, node ->
            selectedNode = node?.name
        }
    )
) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            apply = { name = "toy_car" }
        )
    }
}
```

</div>
</div>

### Drag to move a node

`isEditable = true` enables pinch-to-scale and two-finger rotate; `isPositionEditable`
defaults to `false` on `ModelNode`. A drag slides a node over the collision shape of its
**parent**: enable `isPositionEditable = true` inside `apply` and place the model under a
`PlaneNode` (at the root of the scene it takes the drag and does not move). In AR, set
`apply = { isEditable = true }` on the `AnchorNode` instead: its drag follows the detected planes.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    PlaneNode(size = Size(x = 5f, z = 5f)) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                isEditable = true,
                apply = { isPositionEditable = true } // enables drag across parent surface
            )
        }
    }
}
```

### Pinch to scale

`isEditable = true` enables pinch-to-scale automatically. Use
`editableScaleRange` to clamp the allowed range.

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 0.5f,
            isEditable = true,
            apply = {
                editableScaleRange = 0.2f..2.0f
            }
        )
    }
}
```

### Double-tap to reset

Use the `onDoubleTap` gesture callback to reset a node's transform.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    onGestureListener = rememberOnGestureListener(
        onDoubleTap = { event, node ->
            node?.apply {
                position = Position(0f, 0f, -2f)
                rotation = Rotation(0f)
                scale = Scale(1f)
            }
        }
    )
) {
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(
            modelInstance = it,
            scaleToUnits = 1.0f,
            isEditable = true
        )
    }
}
```

### Long-press context menu

Combine `onLongPress` with Compose state to show a dropdown or bottom sheet.

```kotlin
var showMenu by remember { mutableStateOf(false) }
var menuNode by remember { mutableStateOf<String?>(null) }

Box(modifier = Modifier.fillMaxSize()) {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onGestureListener = rememberOnGestureListener(
            onLongPress = { event, node ->
                node?.let {
                    menuNode = it.name
                    showMenu = true
                }
            }
        )
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                apply = { name = "toy_car" }
            )
        }
    }

    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
        DropdownMenuItem(text = { Text("Delete ${menuNode}") }, onClick = { showMenu = false })
        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { showMenu = false })
    }
}
```

---

## Lighting & Environment

### HDR environment from assets

Place your `.hdr` file in the `assets/environments/` folder.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/recipes/lighting-panorama-card.webp" width="480" height="360" loading="lazy" decoding="async" alt="Outdoor 360-degree HDR panorama lighting with cast sun shadow">
<p class="sv-shot-cap">360° HDR environment supplying image-based reflections and background sky.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

val studioLight = rememberEnvironment(environmentLoader) // built in, no file
// null while it loads, or if the file is missing
val sky = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    environment = sky ?: studioLight,
    mainLightNode = rememberMainLightNode(engine) { intensity = 20_000f }
) {
    // nodes here
}
```

</div>
</div>

### Dynamic time-of-day lighting

Use `DynamicSkyNode` to simulate a sun that moves across the sky.

```kotlin
var timeOfDay by remember { mutableFloatStateOf(14f) } // 0-24

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    // DynamicSkyNode provides the sun; drop the default lights
    mainLightNode = null,
    fillLightNode = null
) {
    DynamicSkyNode(
        timeOfDay = timeOfDay,   // 0=midnight, 6=sunrise, 12=noon, 18=sunset
        turbidity = 2f,          // atmospheric haze [1-10]
        sunIntensity = 110_000f
    )

    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}

// Drive timeOfDay from a Slider, animation, or system clock.
```

### Add fog

Use `FogNode` with a `rememberView` reference.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/recipes/lighting-fog-dark.webp" width="426" height="923" loading="lazy" decoding="async" alt="Damaged Helmet in dark studio stage with Fog enabled">
<p class="sv-shot-cap">Depth-based atmospheric haze with <code>FogNode</code> toggled in the Lighting demo.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val view = rememberView(engine)

var fogEnabled by remember { mutableStateOf(true) }

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    view = view
) {
    FogNode(
        view = view,
        density = 0.05f,
        height = 1.0f,
        color = Color(0xFFCCDDFF),
        enabled = fogEnabled
    )

    // scene content...
}
```

</div>
</div>

### Multiple lights in a scene

Combine the main directional light with additional point or spot lights using
`LightNode`. Remember: `apply` is a **named parameter**, not a trailing lambda.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/nodes/light-node.webp" width="560" height="456" loading="lazy" decoding="async" alt="Chronograph watch lit by key and accent LightNode beams">
<p class="sv-shot-cap">Directional key plus accent lighting rig rendered on Android.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    mainLightNode = rememberMainLightNode(engine) { intensity = 50_000f }
) {
    // Warm point light on the left
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(x = -2f, y = 2f, z = 0f),
        apply = {
            color(1.0f, 0.8f, 0.6f)
            intensity(80_000f)
            falloff(10.0f)
        }
    )

    // Cool point light on the right
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(x = 2f, y = 2f, z = 0f),
        apply = {
            color(0.6f, 0.8f, 1.0f)
            intensity(80_000f)
            falloff(10.0f)
        }
    )

    // Spot light from above
    LightNode(
        type = LightManager.Type.FOCUSED_SPOT,
        position = Position(y = 3f),
        apply = {
            intensity(100_000f)
            falloff(8.0f)
            castShadows(true)
        }
    )

    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}
```

</div>
</div>

---

## AR Patterns

### Tap-to-place on a plane

Tap the screen to place a model on a detected AR plane.
For real-size product placement with a furniture catalog, see [AR furniture placement in Compose](recipes/ar-furniture-placement-compose.md).

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/recipes/ar-tap-to-place-placed.webp" width="500" height="1111" loading="lazy" decoding="async" alt="Sneaker anchored onto a wood floor with ARCore hit-testing and active Recenter control">
<p class="sv-shot-cap">Model anchored to an ARCore plane via <code>hitTest</code> and <code>AnchorNode</code>.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun TapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var frame by remember { mutableStateOf<Frame?>(null) }

    val instance = rememberModelInstance(modelLoader, "models/toy_car.glb")

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.depthMode = Config.DepthMode.AUTOMATIC
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) {
                    frame?.hitTest(event.x, event.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchor = it }
                }
            }
        )
    ) {
        anchor?.let { a ->
            key(a) { // before 4.83.1, the model disappears without it
                AnchorNode(anchor = a) {
                    instance?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = 0.5f,
                            isEditable = true
                        )
                    }
                }
            }
        }
    }
}
```

</div>
</div>

### Place multiple objects

Store a list of anchors. Each tap adds a new anchor with its own model.

```kotlin
@Composable
fun MultiPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    var anchors by remember { mutableStateOf(listOf<Anchor>()) }
    val latestFrame = remember { arrayOfNulls<Frame>(1) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, updatedFrame -> latestFrame[0] = updatedFrame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) {
                    latestFrame[0]?.hitTest(event.x, event.y)
                        ?.firstOrNull { it.isValid(depthPoint = false, point = false) }
                        ?.createAnchorOrNull()
                        ?.let { anchors = anchors + it }
                }
            }
        )
    ) {
        anchors.forEach { a ->
            key(a) {
                AnchorNode(anchor = a) {
                    // Each ModelNode must own its own ModelInstance
                    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = 0.3f,
                            isEditable = true
                        )
                    }
                }
            }
        }
    }
}
```

### Show a reticle cursor

Use `HitResultNode` with the screen center coordinates to show a cursor that
tracks the detected surface.

```kotlin
import androidx.compose.ui.platform.LocalView

@Composable
fun ReticleScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val view = LocalView.current

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        planeRenderer = true,
        sessionConfiguration = { _, config ->
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        }
    ) {
        HitResultNode(
            xPx = view.width / 2f,
            yPx = view.height / 2f
        ) {
            SphereNode(radius = 0.02f)
        }
    }
}
```

### Track a real-world image

Use `AugmentedImageNode` to overlay 3D content on a detected real-world image.

```kotlin
import android.graphics.BitmapFactory
import io.github.sceneview.ar.arcore.addAugmentedImage
import io.github.sceneview.ar.arcore.getUpdatedAugmentedImages

@Composable
fun ImageTrackingScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val context = LocalContext.current

    var augmentedImages by remember {
        mutableStateOf<Map<String, AugmentedImage>>(emptyMap())
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        sessionConfiguration = { session, config ->
            config.addAugmentedImage(
                session,
                "target",
                context.assets.open("augmentedimages/target.jpg")
                    .use(BitmapFactory::decodeStream)
            )
        },
        onSessionUpdated = { _, frame ->
            frame.getUpdatedAugmentedImages().forEach { image ->
                augmentedImages = augmentedImages.toMutableMap().apply {
                    this[image.name] = image
                }
            }
        }
    ) {
        augmentedImages.values.forEach { image ->
            key(image.name) {
                AugmentedImageNode(augmentedImage = image) {
                    rememberModelInstance(modelLoader, "models/rabbit.glb")?.let {
                        ModelNode(
                            modelInstance = it,
                            scaleToUnits = image.extentX
                        )
                    }
                }
            }
        }
    }
}
```

### Face filter with front camera

Use the front camera with `AugmentedFaceNode` for face mesh effects.

```kotlin
@Composable
fun FaceFilterScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    var trackedFaces by remember {
        mutableStateOf(listOf<AugmentedFace>())
    }

    val faceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            colorOf(r = 0.5f, g = 0.8f, b = 1.0f, a = 0.4f)
        )
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        onSessionUpdated = { session, _ ->
            trackedFaces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        }
    ) {
        trackedFaces.forEach { face ->
            AugmentedFaceNode(
                augmentedFace = face,
                meshMaterialInstance = faceMaterial
            )
        }
    }
}
```

---

## Layout & Composition

### 3D viewer in a scrollable list

Wrap the `SceneView` in a fixed-height container inside a `LazyColumn` (use `surfaceType = SurfaceType.TextureSurface` so it scrolls inline inside `Card`s).

Every live scene has its own surface, its own model and its own rendering. For more than a few products, show images from [`rememberModelThumbnail`](cheatsheet.md#thumbnails-off-screen-no-view) and open one live viewer on tap.

```kotlin
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

data class Product(val name: String, val modelPath: String)

@Composable
fun ProductListScreen(products: List<Product>) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(products) { product ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column {
                    val instance = rememberModelInstance(modelLoader, product.modelPath)
                    SceneView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                        surfaceType = SurfaceType.TextureSurface,
                        engine = engine,
                        modelLoader = modelLoader,
                        cameraManipulator = rememberCameraManipulator(
                            orbitHomePosition = Position(0f, 0.5f, 2f),
                            targetPosition = Position(0f)
                        )
                    ) {
                        instance?.let {
                            ModelNode(
                                modelInstance = it,
                                scaleToUnits = 1.0f
                            )
                        }
                    }
                    Text(
                        product.name,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
```

### Split screen: 3D + Compose UI

Use a `Column` or `Row` to place the 3D viewport alongside regular Compose UI.

```kotlin
@Composable
fun SplitScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var scale by remember { mutableFloatStateOf(1.0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top half: 3D scene
        SceneView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            engine = engine,
            modelLoader = modelLoader
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                // scaleToUnits is read once: the slider scales the parent.
                Node(scale = Scale(scale)) {
                    ModelNode(modelInstance = it, scaleToUnits = 1f)
                }
            }
        }

        // Bottom half: Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp)
        ) {
            Text("Scale: %.1f".format(scale))
            Slider(
                value = scale,
                onValueChange = { scale = it },
                valueRange = 0.1f..3.0f
            )
        }
    }
}
```

### Overlay Compose UI on 3D scene

Use a `Box` to layer Compose widgets on top of the `SceneView`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/recipes/select-objects-light.webp" width="550" height="1213" loading="lazy" decoding="async" alt="Compose top toolbar and bottom Reset Colors button overlaid over interactive 3D SceneView">
<img class="sv-theme-dark" src="/docs/assets/images/recipes/select-objects-dark.webp" width="550" height="1213" loading="lazy" decoding="async" alt="Compose top toolbar and bottom Reset Colors button overlaid over interactive 3D SceneView">
<p class="sv-shot-cap">Overlaying Compose pills and action buttons above a live <code>SceneView</code>.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
import androidx.compose.foundation.shape.RoundedCornerShape

@Composable
fun OverlayScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f)
            }
        }

        // Floating action button overlay
        FloatingActionButton(
            onClick = { /* action */ },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Text("+")
        }

        // Top status bar overlay
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp),
            color = Color.Black.copy(alpha = 0.5f),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                "Model Viewer",
                color = Color.White,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
    }
}
```

</div>
</div>

### ViewNode: Compose inside 3D space

Use `ViewNode` to render Compose UI as a texture mapped onto a plane in the 3D
scene.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img class="sv-theme-light" src="/docs/assets/images/nodes/view-node-light.webp" width="540" height="440" loading="lazy" decoding="async" alt="Live Compose Card floating inside a 3D scene above colored primitives">
<img class="sv-theme-dark" src="/docs/assets/images/nodes/view-node-dark.webp" width="540" height="440" loading="lazy" decoding="async" alt="Live Compose Card floating inside a 3D scene above colored primitives">
<p class="sv-shot-cap">Live Compose UI textured onto a quad inside the 3D scene.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun ViewNodeScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val windowManager = rememberViewNodeManager()

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        viewNodeWindowManager = windowManager
    ) {
        ViewNode(windowManager = windowManager) {
            Card(
                modifier = Modifier.padding(8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.White.copy(alpha = 0.9f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Hello 3D World!", style = MaterialTheme.typography.titleLarge)
                    Text("This is a Compose Card rendered in 3D space.")
                }
            }
        }

        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1.0f,
                position = Position(x = 1f)
            )
        }
    }
}
```

</div>
</div>

---

## Materials

### Create a solid color material

Use `materialLoader.createColorInstance()` to create a solid PBR color material
(or `createUnlitColorInstance()` for a flat, unlit color). Use `colorOf()` to convert from Compose `Color`.

```kotlin
val engine = rememberEngine()
val materialLoader = rememberMaterialLoader(engine)

val redMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(colorOf(Color.Red))
}

val customMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(
        colorOf(r = 0.2f, g = 0.6f, b = 1.0f, a = 1.0f)
    )
}
```

### Apply a material to geometry nodes

Pass the `materialInstance` to any geometry node: `CubeNode`, `SphereNode`,
`CylinderNode`, `PlaneNode`, `LineNode`, or `PathNode`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">
<img src="/docs/assets/images/recipes/materials-swatch-panel.webp" width="800" height="450" loading="lazy" decoding="async" alt="Live Compose Material color swatch picker recoloring a 3D rocket model">
<p class="sv-shot-cap">Live PBR color swatch updates applied cleanly on Filament materials.</p>
</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun MaterialDemoScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val redMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Red))
    }
    val blueMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Blue))
    }
    val greenMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(Color.Green))
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader
    ) {
        CubeNode(
            size = Size(0.5f, 0.5f, 0.5f),
            materialInstance = redMaterial,
            position = Position(x = -1f, z = -2f)
        )
        SphereNode(
            radius = 0.3f,
            materialInstance = blueMaterial,
            position = Position(x = 0f, z = -2f)
        )
        CylinderNode(
            radius = 0.2f,
            height = 0.8f,
            materialInstance = greenMaterial,
            position = Position(x = 1f, z = -2f)
        )
        PlaneNode(
            size = Size(x = 5f, z = 5f),
            materialInstance = remember(materialLoader) {
                materialLoader.createColorInstance(colorOf(rgb = 0.3f))
            },
            position = Position(y = -0.5f)
        )
    }
}
```

</div>
</div>
