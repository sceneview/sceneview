/* Interactive merchant 3D preview, QR to open it in 3D on a phone, and zero-storage concierge form for /shopify/. */
(() => {
  'use strict';

  // dims: bounding box of each served GLB (node transforms included), rounded to
  // the centimetre, width (X) × height (Y) × depth (Z).
  const MODELS = {
    armchair: {
      file: 'rivet_aiden_armchair_homepage_meshopt.glb',
      poster: '/models/platforms/thumbnails/rivet_aiden_armchair.webp',
      label: 'Aiden Armchair',
      dims: '93 × 77 × 80 cm (W × H × D)',
    },
    sofa: {
      file: 'VelvetSofa.glb',
      poster: '/models/platforms/thumbnails/VelvetSofa.webp',
      label: 'Velvet Sofa',
      dims: '219 × 79 × 102 cm (W × H × D)',
    },
    chair: {
      file: 'SheenChair.glb',
      poster: '/models/platforms/thumbnails/SheenChair.webp',
      label: 'Accent Chair',
      dims: '83 × 69 × 57 cm (W × H × D)',
    },
  };

  const slot = document.getElementById('shopify-demo');
  const conciergeForm = document.getElementById('shopify-concierge-form');

  function initConciergeForm(form) {
    if (!form) return;
    const status = document.getElementById('shopify-concierge-status');
    form.addEventListener('submit', event => {
      event.preventDefault();
      const val = id => (document.getElementById(id)?.value || '').trim();
      const store = val('concierge-store');
      const product = val('concierge-product');
      const category = val('concierge-category');
      const size = val('concierge-dims');
      const subject = `Free Shopify 3D/AR preview${store ? ` — ${store}` : ''}`;
      const body = [
        `Store URL: ${store || '(not provided)'}`,
        `Product page or photo URL: ${product || '(not provided)'}`,
        `Category: ${category || 'Product'}`,
        `Target dimensions: ${size || '(let us check from your listing)'}`,
        '',
        'Sent from https://sceneview.dev/shopify/#free-preview',
      ].join('\n');
      const href = `mailto:hello@sceneview.dev?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
      window.location.href = href;
      if (status) {
        status.textContent =
          'Your email app should open now. If it did not, write directly to hello@sceneview.dev with your store and product link.';
      }
    });
  }

  initConciergeForm(conciergeForm);

  if (!slot) return;

  const canvas = slot.querySelector('canvas');
  const poster = slot.querySelector('.scene-poster');
  const dimsOut = document.getElementById('shopify-demo-dims');
  const statusEl = document.getElementById('shopify-demo-status');
  const qrBox = document.getElementById('shopify-qr-box');
  const arLink = document.getElementById('shopify-ar-link');
  const pills = Array.from(document.querySelectorAll('.shopify-pill[data-model]'));
  const reducedMotion = Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches);

  // Let vertical page scroll glide smoothly past the 3D stage.
  slot.addEventListener('wheel', event => event.stopPropagation(), { capture: true, passive: true });

  let selectedKey = 'armchair';
  let viewer;
  let model;
  let baseBox;
  let loadGeneration = 0;
  let qrGeneration = 0;
  let disposed = false;
  let started = false;
  let resize;
  let observer;

  function arUrlFor(entry) {
    return `https://sceneview.dev/open/?url=${encodeURIComponent(`https://sceneview.dev/models/platforms/${entry.file}`)}&title=${encodeURIComponent(entry.label)}`;
  }

  function updateQrAndMeta(entry) {
    if (dimsOut) dimsOut.textContent = entry.dims;
    const arUrl = arUrlFor(entry);
    if (arLink) arLink.setAttribute('href', arUrl);
    if (!qrBox) return;

    const req = ++qrGeneration;
    import('/js/qrcode-min.js')
      .then(mod => mod.renderQrSvg(arUrl, { size: 112, padding: 1 }))
      .then(svg => {
        if (disposed || req !== qrGeneration) return;
        qrBox.innerHTML = svg;
      })
      .catch(() => {
        if (disposed || req !== qrGeneration) return;
        qrBox.textContent = '3D link ready';
      });
  }

  function fit() {
    if (!viewer || !canvas || !(canvas.clientWidth > 0) || !(canvas.clientHeight > 0)) return;
    const aspect = canvas.clientWidth / canvas.clientHeight;
    const radius = 2.35 / Math.min(1, aspect);
    viewer.setCameraOrbit({ target: [0, 0, 0], radius, height: 0.52 });
  }

  function frameModel() {
    if (!model || !baseBox) return;
    const size = Math.max(...baseBox.max.map((v, i) => v - baseBox.min[i]));
    if (!(size > 0)) return;
    const scale = 1.35 / size;
    const position = baseBox.min.map((v, i) => (-(v + baseBox.max[i]) / 2) * scale);
    model.setTransform({ scale, position });
  }

  async function loadSelectedModel() {
    if (!viewer) return;
    const entry = MODELS[selectedKey] || MODELS.armchair;
    const req = ++loadGeneration;
    model?.remove();
    model = undefined;
    baseBox = undefined;
    slot.classList.remove('scene-live');
    if (statusEl) statusEl.textContent = `Loading ${entry.label}…`;

    try {
      const next = await viewer.addModel(`/models/platforms/${entry.file}`, { animation: false });
      if (disposed || req !== loadGeneration) {
        next.remove();
        return;
      }
      model = next;
      baseBox = model.boundingBox;
      frameModel();
      await model.ready;
      if (disposed || req !== loadGeneration) return;
      slot.classList.add('scene-live');
      if (statusEl) {
        statusEl.textContent = `${entry.label} · ${entry.dims}. Drag to orbit or scan the QR to open it in 3D on your phone.`;
      }
    } catch {
      if (!disposed && req === loadGeneration && statusEl) {
        statusEl.textContent = `${entry.label} poster shown. Scan the QR code to open it in 3D on your phone.`;
      }
    }
  }

  function selectProduct(key) {
    if (!MODELS[key]) return;
    selectedKey = key;
    const entry = MODELS[key];
    for (const pill of pills) {
      pill.setAttribute('aria-pressed', String(pill.dataset.model === key));
    }
    if (poster) {
      poster.src = entry.poster;
      poster.alt = `${entry.label} 3D product preview`;
    }
    if (canvas) {
      canvas.setAttribute('aria-label', `${entry.label} in 3D. Drag to orbit.`);
    }
    updateQrAndMeta(entry);
    if (viewer) loadSelectedModel();
    else if (statusEl) {
      // scene-gate.js adds the "View in 3D" button only on small, touch or reduced-motion screens.
      const tapHint = slot.querySelector('.scene-activate') ? ' or tap View in 3D' : '';
      statusEl.textContent = `${entry.label} · ${entry.dims}. Scan the QR code to open it in 3D on your phone${tapHint}.`;
    }
  }

  for (const pill of pills) {
    pill.addEventListener('click', () => {
      if (pill.dataset.model && pill.dataset.model !== selectedKey) {
        selectProduct(pill.dataset.model);
      }
    });
  }

  async function start() {
    if (started || !canvas || !window.SVSceneGate) return;
    started = true;
    try {
      await window.SVSceneGate.wait(canvas);
      await window.SVSceneGate.load();
      if (disposed) return;
      viewer = await window.SceneView.create(canvas, {
        transparent: true,
        autoRotate: !reducedMotion,
        fov: 32,
        renderMode: 'onDemand',
        iblUrl: '/environments/neutral_ibl.ktx',
      });
      if (disposed) {
        viewer.dispose();
        return;
      }
      viewer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
      fit();
      if (typeof ResizeObserver === 'function') {
        resize = new ResizeObserver(fit);
        resize.observe(canvas);
      }
      await loadSelectedModel();
    } catch {
      if (statusEl) {
        statusEl.textContent = '3D preview unavailable in this browser; scan the QR code to open it in 3D on your phone.';
      }
    }
  }

  function observeEntry() {
    if (started || disposed || observer || typeof IntersectionObserver !== 'function') return;
    observer = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) {
        observer.disconnect();
        observer = null;
        start();
      }
    });
    observer.observe(slot);
  }

  updateQrAndMeta(MODELS[selectedKey]);

  if (window.SVSceneGate?.still()) start();
  else observeEntry();

  const onPageHide = event => {
    if (disposed) return;
    if (observer) {
      observer.disconnect();
      observer = null;
    }
    if (event?.persisted) {
      if (viewer && typeof viewer.setAutoRotate === 'function') viewer.setAutoRotate(false);
      return;
    }
    window.removeEventListener?.('pagehide', onPageHide);
    window.removeEventListener?.('pageshow', onPageShow);
    disposed = true;
    loadGeneration++;
    qrGeneration++;
    resize?.disconnect();
    viewer?.dispose();
  };

  const onPageShow = event => {
    if (!event?.persisted || disposed) return;
    if (viewer) {
      fit();
      if (!reducedMotion && typeof viewer.setAutoRotate === 'function') viewer.setAutoRotate(true);
      if (typeof viewer.requestRender === 'function') viewer.requestRender();
    } else if (!started) {
      if (window.SVSceneGate?.still()) start();
      else observeEntry();
    }
  };

  window.addEventListener('pagehide', onPageHide);
  window.addEventListener('pageshow', onPageShow);
})();
