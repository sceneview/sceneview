/* One live scene; constrained visitors explicitly opt in before any engine request. */
(() => {
  'use strict';
  const still = () => matchMedia('(max-width: 820px), (pointer: coarse), (prefers-reduced-motion: reduce)').matches || !!navigator.connection?.saveData;
  const permissions = new WeakMap();
  let scripts, active, queue = Promise.resolve(), catalogue = 0, claimed = false;
  const targetFor = target => typeof target === 'string' ? document.getElementById(target) : target;
  // A slot marked data-scene-in-view downloads nothing until it is on screen and the page
  // has stopped scrolling: no engine, model or lighting with the page, and the engine's
  // start-up never lands in the middle of a scroll. Once live, the viewer pauses itself
  // off-screen.
  function visible(target) {
    const node = targetFor(target);
    if (!node || typeof IntersectionObserver !== 'function') return Promise.resolve();
    return new Promise(resolve => {
      let seen = false, timer;
      const settle = () => {
        clearTimeout(timer);
        if (seen) timer = setTimeout(done, 300);
      };
      const observer = new IntersectionObserver(entries => {
        seen = entries[entries.length - 1].isIntersecting;
        settle();
      });
      function done() {
        observer.disconnect();
        window.removeEventListener?.('scroll', settle);
        resolve();
      }
      window.addEventListener?.('scroll', settle, {passive: true});
      observer.observe(node);
    });
  }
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
  // One true sentence per failure, as /view.html words it: reloading does not bring back a missing file.
  // The generic sentence shows at once. A GET, never awaited by the queue, then asks the host whether
  // the file exists (a link signed for GET can refuse a HEAD); only a 404 or 410 changes the sentence.
  const failed = 'The model could not load. Reload to try again.';
  function explainFailure(url, status) {
    let address;
    try { address = new URL(url, location.href); } catch { return; }
    if (!/^https?:$/.test(address.protocol) || typeof fetch !== 'function') return;
    const signal = typeof AbortSignal === 'function' && AbortSignal.timeout ? AbortSignal.timeout(8000) : undefined;
    fetch(address.href, {cache: 'no-store', signal}).then(response => {
      response.body?.cancel().catch(() => {});
      if ((response.status === 404 || response.status === 410) && status.parentElement && status.textContent === failed) {
        status.textContent = `File not found. The host answered HTTP ${response.status}: there is no file at this link.`;
      }
    }).catch(() => {});
  }
  async function modelViewer(target, url, options) {
    const node = targetFor(target);
    if (!node) return;
    const slot = node.matches?.('[data-scene-slot]') ? node : node.parentElement;
    const name = new URL(url, location.href).pathname.split('/').pop().replace(/\.glb$/i, '');
    const cataloguePosters = new Set(['WaterBottle','MaterialsVariantsShoe','SunglassesKhronos','MosquitoInAmber','ChronographWatch','canon_eos_rp_v2','GameBoyClassic']);
    if (cataloguePosters.has(name) && !slot.querySelector('.scene-poster')) {
      const poster = document.createElement('img');
      poster.className = 'scene-poster'; poster.src = `/models/platforms/thumbnails/${name}.webp`;
      poster.alt = `${name} rendered from the model`; poster.decoding = 'async';
      if (name === 'WaterBottle' && typeof ResizeObserver === 'function') {
        // #5687's 4:3 capture uses this viewer's default camera and lighting.
        // Its clear pixels carry alpha 9/255; remove that veil without recoloring the model.
        // Otherwise the capture's rectangle shows against the page, especially in dark mode.
        poster.style.filter = 'url(/assets/posters/waterbottle-alpha.svg#clear-background)';
        // _frameBox backs the camera away by 1 / clamp(aspect, .5, 1) on narrow frames.
        // Project that same frame here instead of scaling up a dark 256 px catalogue thumbnail.
        poster.src = '/assets/posters/waterbottle-ai3d.webp';
        const fitPoster = () => {
          const {width, height} = slot.getBoundingClientRect();
          if (!width || !height) return;
          const h = height * Math.max(.5, Math.min(1, width / height));
          // The global img max-width must not squeeze this 4:3 projection after centering it.
          Object.assign(poster.style, {objectFit: 'fill', maxWidth: 'none', width: `${h * 4 / 3}px`, height: `${h}px`,
            left: `${(width - h * 4 / 3) / 2}px`, top: `${(height - h) / 2}px`, background: 'none'});
        };
        const observer = new ResizeObserver(fitPoster);
        observer.observe(slot); fitPoster();
        window.addEventListener('pagehide', event => { if (!event.persisted) observer.disconnect(); });
      }
      slot.prepend(poster);
    }
    const needsGesture = catalogue++ > 0 || slot.hasAttribute('data-scene-manual');
    await wait(target, needsGesture);
    if (!needsGesture && slot.hasAttribute('data-scene-in-view')) {
      slot.classList.add('scene-waiting');
      await visible(slot);
      slot.classList.remove('scene-waiting');
      // A scene opened by hand while this one waited out of view keeps the stage.
      if (claimed) await wait(target, true);
    }
    claimed = true;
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
      const createOptions = (options && ('backgroundColor' in options || 'transparent' in options))
        ? options
        : Object.assign({transparent: true}, options);
      const viewer = await SceneView.create(canvas, createOptions);
      active = {viewer, canvas, slot, node, url, options};
      viewer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
      // A .gltf names its buffers and textures relative to itself. Packed into one GLB first (assets/model-input.js,
      // where the page loads it), a model hosted elsewhere does not look for them on this page. loadModel() has read
      // the whole file when it resolves, so the packed copy goes then.
      const address = new URL(url, location.href);
      const packed = /\.gltf$/i.test(address.pathname) && window.SVModelInput
        ? await window.SVModelInput.prepare(address.href) : null;
      try { await viewer.loadModel(packed || url); } finally { if (packed) URL.revokeObjectURL(packed); }
      slot.classList.add('scene-live');
      return viewer;
    }).catch(error => {
      slot.classList.remove('scene-live');
      slot.querySelector('canvas')?.remove();
      slot.querySelector('.scene-error')?.remove();
      const status = document.createElement('p'); status.className = 'scene-error';
      status.textContent = failed; slot.append(status);
      explainFailure(url, status);
      console.warn('SceneView preview:', error);
    });
    return queue;
  }
  window.addEventListener?.('pagehide', event => { if (!event.persisted) { active?.viewer.dispose(); active = null; } });
  // The page owns scrolling. A plain wheel turn over a 3D view inside a scrolling page scrolls the page;
  // Ctrl or ⌘ + wheel, and a trackpad pinch (which arrives with ctrlKey), still zoom. Without this, the
  // SDK's wheel zoom traps the page under a view that fills the screen (/web.html, /view). A page with
  // nothing to scroll (embeds, full-frame viewers) keeps the wheel for zoom. The Playground does the same.
  document.addEventListener?.('wheel', event => {
    if (event.ctrlKey || event.metaKey || !(event.target instanceof HTMLCanvasElement)) return;
    const root = document.scrollingElement || document.documentElement;
    if (root.scrollHeight <= innerHeight + 1) return;
    event.stopPropagation();
  }, {capture: true, passive: true});
  window.SVSceneGate = {still, wait, visible, load, run, modelViewer};
})();
