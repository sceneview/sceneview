/* Desktop-only living room, in an ordinary hero frame. No scroll camera.
 * SceneView owns IntersectionObserver and tab-visibility render suspension. */
(async () => {
  const world = document.querySelector('.world');
  const canvas = document.getElementById('world-canvas');
  if (!world || !canvas) return;
  let viewer;
  try {
    viewer = await SceneView.create(canvas, {
      transparent: true, fov: 30, autoRotate: false, renderMode: 'onDemand',
      iblUrl: '/environments/places/loft_ibl.ktx', iblIntensity: 26000,
      lightIntensity: 40000, initTimeoutMs: 20000,
    });
    viewer.setPixelRatio(1.5);
    viewer.setCameraOrbit({target: [0, 0.8, 0.3], angle: -0.3, radius: 8, height: 2});
    const scene = viewer.loadScene({models: [
      {id: 'floor', src: '/assets/home/scene/ground-living.glb', position: [-0.2, 0, 0.35]},
      {id: 'sofa', src: '/models/platforms/rivet_sloane_sofa.glb', position: [0, 0, 0], role: 'primary'},
      {id: 'armchair', src: '/models/platforms/rivet_aiden_armchair_homepage_meshopt.glb', position: [-1.95, 0, 1], rotation: [0, 38, 0]},
      {id: 'lamp', src: '/models/platforms/rivet_arc_floor_lamp.glb', position: [-0.6, 0, -0.8], rotation: [0, 90, 0]},
    ]}, {when: 'immediate'});
    if (!await scene.primary) throw new Error('The living room could not load.');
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
