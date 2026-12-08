/* Desktop-only chronograph watch, in an ordinary hero frame. No scroll camera.
 * SceneView owns IntersectionObserver and tab-visibility render suspension. */
(async () => {
  const world = document.querySelector('.world');
  const canvas = document.getElementById('world-canvas');
  if (!world || !canvas) return;
  let viewer;
  try {
    viewer = await SceneView.create(canvas, {
      transparent: true, fov: 30, autoRotate: false, renderMode: 'onDemand',
      iblUrl: '/environments/neutral_ibl.ktx', iblIntensity: 26000,
      lightIntensity: 40000, initTimeoutMs: 20000,
    });
    viewer.setPixelRatio(1.5);
    viewer.setCameraOrbit({target: [0, 0.8, 0.3], angle: -0.3, radius: 8, height: 2});
    const scene = viewer.loadScene({models: [
      {id: 'chronograph', src: '/models/platforms/ChronographWatch.glb', role: 'primary'},
    ]}, {when: 'immediate'});
    if (!await scene.primary) throw new Error('The chronograph model could not load.');
    await viewer.whenReady();
    world.classList.add('is-live');
    canvas.addEventListener('webglcontextlost', event => {event.preventDefault(); world.classList.remove('is-live');});
    window.addEventListener('pagehide', event => {if (!event.persisted) viewer.dispose();});
  } catch (reason) {
    viewer?.dispose();
    world.classList.remove('is-live');
    console.warn('SceneView home scene unavailable:', reason);
  }
})();
