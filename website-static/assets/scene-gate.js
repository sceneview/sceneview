/* Shared opt-in for mobile, reduced-motion and data-saving visitors.
 * Dependencies are fetched only after a gesture; desktop viewers start normally. */
(() => {
  'use strict';
  const still = () => matchMedia('(max-width: 820px), (pointer: coarse), (prefers-reduced-motion: reduce)').matches || !!navigator.connection?.saveData;
  const permissions = new WeakMap();
  let scripts;
  const canvasFor = target => typeof target === 'string' ? document.getElementById(target) : target;
  function wait(target) {
    const canvas = canvasFor(target);
    if (!canvas || !still()) return Promise.resolve();
    if (permissions.has(canvas)) return permissions.get(canvas);
    const permission = new Promise(resolve => {
      const parent = canvas.parentElement;
      parent.classList.add('scene-pending');
      const control = document.createElement('button');
      control.type = 'button'; control.className = 'scene-activate'; control.textContent = 'Voir en 3D';
      control.addEventListener('click', () => {
        parent.classList.remove('scene-pending'); control.remove(); resolve();
      }, {once: true});
      parent.append(control);
    });
    permissions.set(canvas, permission);
    return permission;
  }
  function load() {
    if (!scripts) scripts = (async () => {
      const pending = [...document.querySelectorAll('script[data-scene-src]')];
      for (const placeholder of pending) {
        await new Promise((resolve, reject) => {
          const script = document.createElement('script'); script.src = placeholder.dataset.sceneSrc;
          script.onload = resolve;
          script.onerror = () => reject(new Error('The 3D renderer could not load.'));
          document.head.append(script);
        });
      }
    })().catch(error => {scripts = null; throw error;});
    return scripts;
  }
  async function run(target, start) {await wait(target); await load(); return start();}
  async function modelViewer(target, url, options) {
    const canvas = canvasFor(target);
    // Reuse a still of the actual catalogue model when one is available.
    const posters = {ToyCar: 'ToyCar', SheenChair: 'SheenChair', WaterBottle: 'WaterBottle', MaterialsVariantsShoe: 'MaterialsVariantsShoe', Fox: 'Fox', SunglassesKhronos: 'SunglassesKhronos', MosquitoInAmber: 'MosquitoInAmber', CarConcept: 'CarConcept', GameBoyClassic: 'GameBoyClassic'};
    const name = new URL(url, location.href).pathname.split('/').pop().replace(/\.glb$/i, '');
    if (canvas && posters[name]) canvas.parentElement.style.setProperty('--scene-poster', `url("/models/platforms/thumbnails/${posters[name]}.webp")`);
    return run(target, async () => {
      const viewer = await SceneView.modelViewer(target, url, options);
      viewer.setPixelRatio(1.5);
      return viewer;
    });
  }
  window.SVSceneGate = {wait, load, run, modelViewer};
})();
