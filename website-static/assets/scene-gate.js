/* One live scene; constrained visitors explicitly opt in before any engine request. */
(() => {
  'use strict';
  const still = () => matchMedia('(max-width: 820px), (pointer: coarse), (prefers-reduced-motion: reduce)').matches || !!navigator.connection?.saveData;
  const permissions = new WeakMap();
  let scripts, active, queue = Promise.resolve(), catalogue = 0;
  const targetFor = target => typeof target === 'string' ? document.getElementById(target) : target;
  function wait(target, force = false) {
    const node = targetFor(target);
    if (!node || (!force && !still())) return Promise.resolve();
    if (permissions.has(node)) return permissions.get(node);
    const permission = new Promise(resolve => {
      const parent = node.matches?.('[data-scene-slot]') ? node : node.parentElement;
      parent.classList.add('scene-pending');
      const control = document.createElement('button');
      control.type = 'button'; control.className = 'scene-activate'; control.textContent = 'View in 3D';
      control.addEventListener('click', () => {
        parent.classList.remove('scene-pending'); control.remove(); resolve();
      }, {once: true});
      parent.append(control);
    });
    permissions.set(node, permission);
    return permission;
  }
  function load() {
    if (!scripts) scripts = (async () => {
      for (const placeholder of document.querySelectorAll('script[data-scene-src]')) {
        await new Promise((resolve, reject) => {
          const script = document.createElement('script'); script.src = placeholder.dataset.sceneSrc;
          script.onload = resolve;
          script.onerror = () => { script.remove(); reject(new Error('The 3D renderer could not load.')); };
          document.head.append(script);
        });
      }
    })().catch(error => {scripts = null; throw error;});
    return scripts;
  }
  async function run(target, start) {await wait(target); await load(); return start();}
  async function modelViewer(target, url, options) {
    const node = targetFor(target);
    if (!node) return;
    const slot = node.matches?.('[data-scene-slot]') ? node : node.parentElement;
    const name = new URL(url, location.href).pathname.split('/').pop().replace(/\.glb$/i, '');
    const cataloguePosters = new Set(['ToyCar','SheenChair','WaterBottle','MaterialsVariantsShoe','Fox','SunglassesKhronos','MosquitoInAmber','CarConcept','GameBoyClassic']);
    if (cataloguePosters.has(name)) {
      const poster = slot.querySelector('.scene-poster') || document.createElement('img');
      poster.className = 'scene-poster'; poster.src = `/models/platforms/thumbnails/${name}.webp`;
      poster.alt = `${name} rendered from the model`; poster.decoding = 'async';
      slot.prepend(poster);
    }
    const needsGesture = catalogue++ > 0 || slot.hasAttribute('data-scene-manual');
    await wait(target, needsGesture);
    queue = queue.catch(() => {}).then(async () => {
      if (active) {
        active.viewer.dispose();
        if (active.canvas !== active.node) active.canvas.remove();
        active.slot.classList.remove('scene-live');
        // A stopped gallery entry can be opened again by the same explicit action.
        permissions.delete(active.node);
        const previous = active; active = null;
        modelViewer(previous.node, previous.url, previous.options);
      }
      await load();
      const canvas = node.matches('canvas') ? node : document.createElement('canvas');
      if (canvas !== node) { canvas.setAttribute('aria-label', `${name} in 3D. Drag to orbit.`); slot.append(canvas); }
      const viewer = await SceneView.create(canvas, options);
      active = {viewer, canvas, slot, node, url, options};
      viewer.setPixelRatio(1.5);
      await viewer.loadModel(url);
      slot.classList.add('scene-live');
      return viewer;
    }).catch(error => {
      slot.classList.remove('scene-live');
      slot.querySelector('canvas')?.remove();
      slot.querySelector('.scene-error')?.remove();
      const status = document.createElement('p'); status.className = 'scene-error';
      status.textContent = 'The model could not load. Reload to try again.'; slot.append(status);
      console.warn('SceneView preview:', error);
    });
    return queue;
  }
  window.addEventListener?.('pagehide', event => { if (!event.persisted) { active?.viewer.dispose(); active = null; } });
  window.SVSceneGate = {still, wait, load, run, modelViewer};
})();
