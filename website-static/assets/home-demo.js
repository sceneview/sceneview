/* Sample models (Mars Rover, Fox, Triceratops, Mech Drone, Mavic 3 Drone, Moto Helmet) with one gated canvas.
   Nothing loads before View in 3D. The preview loads every model still except the Fox, which
   plays its first clip once it is in (not under prefers-reduced-motion). Each poster is the
   preview's own render of its model, at the default scaleToUnits. */
(() => {
  const slot = document.getElementById('home-demo');
  if (!slot) return;
  const canvas = slot.querySelector('canvas'), poster = slot.querySelector('.scene-poster');
  // Keep the SDK's canvas wheel handler from cancelling vertical page scroll.
  slot.addEventListener('wheel', event => event.stopPropagation(), {capture: true, passive: true});
  const choice = document.getElementById('home-model'), slider = document.getElementById('home-scale');
  const code = document.getElementById('home-scene-code'), output = document.getElementById('home-scale-value');
  const webCode = document.getElementById('home-web-code');
  // The deploy step resolves the CDN versions in index.html only, so keep its snippet as the template.
  const webTemplate = webCode?.textContent;
  const status = document.getElementById('home-scene-status');
  const models = {
    perseverance_rover: {label: 'Mars Perseverance Rover'},
    Fox: {label: 'Fox (animated)', animation: true},
    triceratops_skeleton: {label: 'Triceratops Skeleton'},
    mech_drone: {label: 'Mech Drone'},
    dji_mavic_3_v2: {label: 'DJI Mavic 3 Drone'},
    moto_helmet_v2: {label: 'PBR Moto Helmet'}
  };
  const posterFor = name => `/assets/posters/code-${name}.webp`;
  const reducedMotion = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  let viewer, model, baseBox, generation = 0, disposed = false, started = false, resize;
  function updateCode() {
    const value = Number(slider.value).toFixed(1);
    output.value = `${value}f`;
    code.textContent = `import androidx.compose.foundation.layout.fillMaxSize\nimport androidx.compose.ui.Modifier\nimport io.github.sceneview.SceneView\nimport io.github.sceneview.math.Position\nimport io.github.sceneview.rememberModelInstance\n\nSceneView(modifier = Modifier.fillMaxSize()) {\n    // engine and modelLoader come\n    // from the SceneView scope\n    rememberModelInstance(\n        modelLoader, "models/${choice.value}.glb"\n    )?.let { model ->\n        ModelNode(
            modelInstance = model,
            scaleToUnits = ${value}f,
            centerOrigin = Position(0f, 0f, 0f)
        )\n    }\n}`;
    if (webCode) {
      webCode.textContent = webTemplate.replace('/perseverance_rover.glb', `/${choice.value}.glb`);
    }
  }
  function transform() {
    if (!model || !baseBox) return;
    const size = Math.max(...baseBox.max.map((v, i) => v - baseBox.min[i]));
    const scale = Number(slider.value) / size;
    // Match Android's scaleToUnits with an explicitly centered origin.
    const position = baseBox.min.map((v, i) => -(v + baseBox.max[i]) / 2 * scale);
    model.setTransform({scale, position});
  }
  function fit() {
    if (!viewer || !(canvas.clientWidth > 0) || !(canvas.clientHeight > 0)) return;
    const aspect = canvas.clientWidth / canvas.clientHeight;
    const radius = 2.4 / Math.min(1, aspect);
    // Keep the eye between a little under the model and about 37° above it. Without a ceiling a quick
    // upward drag (plus its inertia) lifts the camera several radii up: the view looks straight down
    // from far away, and the next model inherits that pose (a fox seen as a thin stripe).
    viewer.setOrbitLimits({minHeight: -0.25 * radius, maxHeight: 0.75 * radius});
    viewer.setCameraOrbit({target: [0, 0, 0], radius, height: 0.6});
  }
  async function load() {
    const request = ++generation, selected = choice.value;
    model?.remove(); model = undefined; baseBox = undefined;
    // Each model opens on the same framing, whatever the visitor did to the previous one.
    fit();
    slot.classList.remove('scene-live');
    status.textContent = 'Loading the selected model…';
    try {
      const next = await viewer.addModel(`/models/platforms/${selected}.glb`, {animation: !reducedMotion && models[selected]?.animation === true});
      if (disposed || request !== generation) { next.remove(); return; }
      model = next; baseBox = model.boundingBox; transform();
      await model.ready;
      if (disposed || request !== generation) return;
      slot.classList.add('scene-live'); status.textContent = 'Drag to orbit. Change scaleToUnits to resize the model.';
    } catch { if (!disposed && request === generation) status.textContent = 'The preview could not load. The code and Playground link remain available. Reload to try again.'; }
  }
  choice.addEventListener('change', () => {
    const selected = models[choice.value];
    poster.src = posterFor(choice.value); poster.alt = `${selected.label}, the selected sample model`;
    canvas.setAttribute('aria-label', `${selected.label} in 3D. Drag to orbit.`);
    updateCode(); if (viewer) load();
  });
  slider.addEventListener('input', () => {updateCode(); transform();});
  async function start() {
    if (started) return; started = true;
    try {
      await SVSceneGate.wait(canvas, true); await SVSceneGate.load();
      if (disposed) return;
      viewer = await SceneView.create(canvas, {transparent: true, autoRotate: false, fov: 32, renderMode: 'onDemand', iblUrl: '/environments/neutral_ibl.ktx'});
      if (disposed) {viewer.dispose(); return;}
      viewer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2)); fit();
      resize = new ResizeObserver(fit); resize.observe(canvas);
      await load();
      window.__homeDemo = {viewer, get model() {return model;}};
    } catch {status.textContent = 'The 3D preview is unavailable. Try the Android demo on Google Play.';}
  }
  let observer;
  function observeEntry() {
    if (started || disposed || observer) return;
    observer = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) {
        observer.disconnect();
        observer = null;
        start();
      }
    });
    observer.observe(slot);
  }
  // Both desktop and constrained devices wait for explicit View in 3D opt-in before loading WebGL2.
  if (SVSceneGate.still()) start();
  else observeEntry();
  const onPageHide = event => {
    if (disposed) return;
    if (observer) { observer.disconnect(); observer = null; }
    if (event?.persisted) {
      if (viewer && typeof viewer.setAutoRotate === 'function') viewer.setAutoRotate(false);
      return;
    }
    window.removeEventListener?.('pagehide', onPageHide);
    window.removeEventListener?.('pageshow', onPageShow);
    disposed = true; generation++; resize?.disconnect(); viewer?.dispose();
  };
  const onPageShow = event => {
    if (!event?.persisted || disposed) return;
    if (viewer) {
      fit();
      if (typeof viewer.requestRender === 'function') viewer.requestRender();
    } else if (!started) {
      if (SVSceneGate.still()) start();
      else observeEntry();
    }
  };
  window.addEventListener('pagehide', onPageHide);
  window.addEventListener('pageshow', onPageShow);
})();
