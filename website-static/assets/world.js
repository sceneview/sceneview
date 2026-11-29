/* sceneview.dev v3 — One continuous 3D European loft-atelier house rendered live in
 * Filament.js (WebGL2/WASM). Scrolling glides one uninterrupted camera through six
 * connected spaces: loft salon, travertine kitchen island, oak entryway, glazed
 * concrete garage, sunlit cobblestone courtyard, and an isometric cutaway of the whole
 * house. Outdoor HDRI lives strictly outside (seen through the loft picture window,
 * garage clerestory and open courtyard). Four product universes (SceneView, 3D AR
 * Viewer, Will It Fit, Shopify 3D) share the same house and shift UI accent, 3D
 * dimension overlays and Filament ColorGrading. */
(() => {
  'use strict';
  const root = document.documentElement;
  const body = document.body;
  const world = document.querySelector('.world');
  const canvas = document.getElementById('world-canvas');
  if (!world || !canvas) return;

  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const narrow = matchMedia('(max-width: 760px)');
  const shortLandscape = matchMedia('(orientation: landscape) and (max-height: 520px)');
  const finePointer = matchMedia('(hover: hover) and (pointer: fine)');
  const chapters = [...document.querySelectorAll('[data-cam]')];
  const plates = [...world.querySelectorAll('.plate')];
  const presets = [...document.querySelectorAll('[data-relight] [data-ibl]')];
  const relightStatus = document.querySelector('[data-relight] .relight-status');
  const placeLabel = document.querySelector('[data-hud=place]');
  const hudFps = document.querySelector('[data-hud=fps]');

  /* ---------- real outdoor HDRI environments (strictly seen outside windows & courtyard) ---------- */
  const PLACES = {
    loft:     { name: 'Daylight loft',          ibl: '/environments/places/loft_ibl.ktx',     ibl64: '/environments/places/loft_ibl_64.ktx',     plate: '/assets/home/scene/plate-garden.webp',   intensity: 28000 },
    rooftop:  { name: 'Rooftop dusk',           ibl: '/environments/places/rooftop_ibl.ktx',  ibl64: '/environments/places/rooftop_ibl_64.ktx',  plate: '/assets/home/scene/plate-rooftop.webp',  intensity: 44000 },
    seafront: { name: 'Golden hour coast',      ibl: '/environments/places/seafront_ibl.ktx', ibl64: '/environments/places/seafront_ibl_64.ktx', plate: '/assets/home/scene/plate-seafront.webp', intensity: 48000 },
    garden:   { name: 'Midday courtyard',       ibl: '/environments/places/garden_ibl.ktx',   ibl64: '/environments/places/garden_ibl_64.ktx',   plate: '/assets/home/scene/plate-garden.webp',   intensity: 38000 },
    studio:   { name: 'Architectural studio',   ibl: '/environments/places/studio_ibl.ktx',   ibl64: '/environments/places/studio_ibl_64.ktx',   plate: '/assets/home/scene/plate-studio.webp',   intensity: 32000 },
  };
  const placeIbl = place => ((narrow.matches || shortLandscape.matches) && place.ibl64 ? place.ibl64 : place.ibl);

  /* ---------- four product universes: palette + subtle Filament ColorGrading + 3D overlay accent ---------- */
  const UNIVERSES = {
    sceneview: {
      temp: -0.04, tint: 0.01, contrast: 1.04, vibrance: 1.04, sat: 1.02,
      accent: [0.38, 0.54, 1.0],
    },
    armv: {
      temp: 0.08, tint: 0.02, contrast: 1.05, vibrance: 1.08, sat: 1.05,
      accent: [0.96, 0.62, 0.06],
    },
    wif: {
      temp: 0.03, tint: -0.01, contrast: 1.03, vibrance: 1.02, sat: 0.99,
      accent: [0.93, 0.30, 0.13],
    },
    shop: {
      temp: -0.02, tint: 0.03, contrast: 1.04, vibrance: 1.05, sat: 1.03,
      accent: [0.09, 0.78, 0.52],
    },
  };

  /* ---------- progressive per-room loading waves inside ONE shared world coordinate system ---------- */
  const G = '/assets/home/scene/';
  const WAVES = [
    {
      id: 'salon',
      models: [
        { id: 'house_interior', src: G + 'house_interior_v3.glb', position: [0, 0, 0], rotation: [0, 0, 0], bytes: 445000, role: 'primary' },
        { id: 'house_roof',     src: G + 'house_roof_v3.glb',     position: [0, 0, 0], rotation: [0, 0, 0], bytes: 7000 },
        { id: 'sofa',           src: G + 'sofa_v3_meshopt.glb',   position: [-0.25, 0, -0.55], rotation: [0, 0, 0], bytes: 310000 },
        { id: 'armchair',       src: G + 'armchair_v3_meshopt.glb', position: [-2.05, 0, 0.85], rotation: [0, 36, 0], bytes: 420000 },
        { id: 'lamp',           src: G + 'lamp_v3_meshopt.glb',   position: [1.45, 0, -0.82], rotation: [0, -102, 0], bytes: 155000 },
        { id: 'reticle',        src: G + 'overlay_reticle_v3.glb', position: [-2.05, 0.008, 0.85], rotation: [0, 0, 0], bytes: 4000 },
      ],
    },
    {
      id: 'kitchen',
      models: [
        { id: 'mixer',    src: G + 'kitchenaid_v3_meshopt.glb', position: [4.95, 0.90, -0.32], rotation: [0, -56, 0], bytes: 210000 },
        { id: 'toaster',  src: G + 'smeg_v3_meshopt.glb',       position: [5.78, 0.90, -0.26], rotation: [0, -18, 0], bytes: 205000 },
        { id: 'dims',     src: G + 'overlay_dims_v3.glb',       position: [0, 0, 0], rotation: [0, 0, 0], bytes: 5000 },
      ],
    },
    {
      id: 'entry',
      models: [
        { id: 'jordan',   src: G + 'jordan_v3_meshopt.glb',     position: [9.95, 0.45, -1.08], rotation: [0, 28, 0], bytes: 685000 },
        { id: 'suitcase', src: G + 'suitcase_v3.glb',           position: [11.08, 0, -0.82], rotation: [0, -22, 0], bytes: 24000 },
        { id: 'sizer',    src: G + 'overlay_sizer_v3.glb',      position: [11.08, 0, -0.82], rotation: [0, -22, 0], bytes: 4000 },
      ],
    },
    {
      id: 'garage',
      models: [
        { id: 'house_exterior', src: G + 'house_exterior_v3.glb', position: [0, 0, 0], rotation: [0, 0, 0], bytes: 575000 },
        { id: 'peugeot',        src: G + 'peugeot_v3_meshopt.glb', position: [16.45, 0, -0.15], rotation: [0, -28, 0], bytes: 1080000 },
      ],
    },
    {
      id: 'courtyard',
      models: [
        { id: 'vespa',          src: G + 'vespa_v3_meshopt.glb', position: [24.05, -0.02, -0.20], rotation: [0, -46, 0], bytes: 305000 },
      ],
    },
  ];
  const WAVES_BY_ID = Object.fromEntries(WAVES.map(w => [w.id, w]));

  /* ---------- state ---------- */
  const FOV = 30;
  let viewer = null;
  let anchors = [], vh = innerHeight, maxScroll = 1;
  let cam = null, frameHandle = 0, lastTime = 0, frames = 0, fpsClock = 0;
  let pointerX = 0, pointerY = 0, smoothX = 0, smoothY = 0;
  let placeNow = null, carPlace = 'rooftop', plateFront = 0, lastPlateCss = '', lastPose = '', lastVeil = '';
  let activeUniverse = 'sceneview', gradedUniverse = null;
  let lastBudget = 0;
  let lastReticleRoom = '', reticlePulseUntil = 0;

  // Interactive 3D gesture state across the 6 chapters
  const gesture = {
    lampOn: true,
    armchairSnapped: false,
    armchairAnim: 0,      // 0 = home, 1 = magnetic AR preview offset -> snaps back
    dimsVisible: true,
    jordanSuede: false,
    sizerVisible: true,
    carPaint: 'cobalt',
    vespaHeadlight: false,
    vespaSteer: false,
    nightMode: false,
    mcpMoved: false,
  };
  let lampLight = null, kitchenLight = null, vespaLight = null, sunLight = null;
  const modelsById = new Map();
  const loadedWaves = new Map();
  let waveQueue = Promise.resolve();

  const PAINT_SWATCHES = {
    cobalt:    { label: 'Vertigo Blue', color: [0.018, 0.092, 0.36, 1], metallic: 0.68, roughness: 0.24 },
    pearl:     { label: 'Pearl White',  color: [0.84, 0.85, 0.86, 1],   metallic: 0.22, roughness: 0.18 },
    obsidian:  { label: 'Obsidian',     color: [0.025, 0.028, 0.035, 1], metallic: 0.55, roughness: 0.20 },
    vermilion: { label: 'Vermilion',    color: [0.62, 0.045, 0.032, 1], metallic: 0.48, roughness: 0.22 },
  };

  /* ---------- Filament low-level helpers (per-model material mutation & ColorGrading) ---------- */
  function forEachModelMaterial(model, filter, fn) {
    if (!viewer || !model || model.removed || !model._asset) return;
    try {
      const rm = viewer._engine.getRenderableManager();
      const ents = model._asset.getRenderableEntities();
      const n = ents.size ? ents.size() : ents.length;
      for (let i = 0; i < n; i++) {
        const e = ents.get ? ents.get(i) : ents[i];
        if (!rm.hasComponent(e)) continue;
        const inst = rm.getInstance(e);
        const count = rm.getPrimitiveCount(inst);
        for (let p = 0; p < count; p++) {
          const mi = rm.getMaterialInstanceAt(inst, p);
          const name = mi.getName();
          if (!filter || (filter instanceof RegExp ? filter.test(name) : name === filter)) fn(mi, name);
        }
      }
      viewer.requestRender();
    } catch (_) { /* ignore */ }
  }

  function setModelMaterial(id, filter, props) {
    const model = modelsById.get(id);
    if (!model) return;
    forEachModelMaterial(model, filter, mi => {
      const safe = (kind, key, val) => {
        try {
          if (kind === 'f') mi.setFloatParameter(key, val);
          else if (kind === 'f3') mi.setFloat3Parameter(key, val);
          else mi.setFloat4Parameter(key, val);
        } catch (_) {}
      };
      if (props.baseColor) safe('f4', 'baseColorFactor', props.baseColor);
      if (Number.isFinite(props.roughness)) safe('f', 'roughnessFactor', props.roughness);
      if (Number.isFinite(props.metallic)) safe('f', 'metallicFactor', props.metallic);
      if (props.emissive) safe('f3', 'emissiveFactor', props.emissive);
      if (Number.isFinite(props.emissiveStrength)) safe('f', 'emissiveStrength', props.emissiveStrength);
    });
  }

  function tintOverlays(universeKey, targetId) {
    const u = UNIVERSES[universeKey] || UNIVERSES.sceneview;
    const acc = u.accent;
    if (!targetId || targetId === 'dims') {
      setModelMaterial('dims', null, { baseColor: [acc[0], acc[1], acc[2], 1], emissive: [acc[0] * 0.85, acc[1] * 0.85, acc[2] * 0.85] });
    }
    if (!targetId || targetId === 'reticle') {
      setModelMaterial('reticle', null, { baseColor: [acc[0], acc[1], acc[2], 1], emissive: [acc[0] * 0.75, acc[1] * 0.75, acc[2] * 0.75] });
    }
  }

  function applyUniverseGrading(universeKey) {
    activeUniverse = UNIVERSES[universeKey] ? universeKey : 'sceneview';
    tintOverlays(activeUniverse);
    if (!viewer || typeof Filament === 'undefined' || gradedUniverse === activeUniverse) return;
    const u = UNIVERSES[activeUniverse];
    try {
      const eng = viewer._engine;
      const view = viewer._view;
      if (!eng || !view) return;
      const builder = Filament.ColorGrading.Builder().toneMapping(Filament.ColorGrading$ToneMapping.FILMIC);
      if (typeof builder.whiteBalance === 'function') builder.whiteBalance(u.temp, u.tint);
      if (typeof builder.contrast === 'function') builder.contrast(u.contrast);
      if (typeof builder.vibrance === 'function') builder.vibrance(u.vibrance);
      if (typeof builder.saturation === 'function') builder.saturation(u.sat);
      const next = builder.build(eng);
      const prev = viewer._colorGrading;
      view.setColorGrading(next);
      viewer._colorGrading = next;
      gradedUniverse = activeUniverse;
      if (prev && prev !== next) { try { eng.destroyColorGrading(prev); } catch (_) {} }
      viewer.requestRender();
    } catch (_) { /* keep default Filmic grading if any builder method is absent */ }
  }

  function updatePixelBudget() {
    if (!viewer || typeof viewer.setPixelBudget !== 'function') return;
    const budget = (narrow.matches || shortLandscape.matches) ? 1.1e6 : 2.2e6;
    if (budget !== lastBudget) {
      lastBudget = budget;
      viewer.setPixelBudget(budget);
    }
  }

  /* ---------- page-only behaviour: anchors, videos, tabs, mobile menu ---------- */
  function measure() {
    vh = innerHeight;
    maxScroll = Math.max(1, root.scrollHeight - vh);
    anchors = chapters.map(el => {
      const top = el.getBoundingClientRect().top + scrollY;
      const at = el.dataset.camAt === 'early' ? top - vh * 0.55
        : narrow.matches && el.classList.contains('stop') ? top - vh * 0.06
          : el.dataset.cam === 'cutaway' && !shortLandscape.matches ? top + el.offsetHeight - vh
            : top + el.offsetHeight / 2 - vh / 2;
      return Math.min(maxScroll, Math.max(0, at));
    });
    for (let i = 1; i < anchors.length; i++) anchors[i] = Math.max(anchors[i], anchors[i - 1] + 1);
    anchors[0] = 0;
    updatePixelBudget();
    if (running) wake();
  }

  // Mobile nav toggle (compact single-bar header on phones)
  const navToggle = document.getElementById('nav-toggle');
  const mainNav = document.querySelector('.masthead nav');
  if (navToggle && mainNav) {
    navToggle.addEventListener('click', () => {
      const open = mainNav.classList.toggle('is-open');
      navToggle.setAttribute('aria-expanded', String(open));
    });
  }

  // Autoplay Pixel 9 scan videos only when actually visible (threshold 0.2, 0px margin)
  // so MP4s never preload during Chapter 6 Cutaway; hydrate posters lazily on intersection.
  const videos = [...document.querySelectorAll('video[data-autoplay]')];
  function syncVideo(video, visible) {
    const shown = video.offsetParent !== null;
    if (visible && shown && video.dataset.poster && !video.poster) {
      video.poster = video.dataset.poster;
    }
    if (visible && shown && !reduced.matches) {
      if (video.preload === 'none') video.preload = 'auto';
      const attempt = video.play();
      if (attempt) attempt.catch(() => {});
    } else if (!video.paused) video.pause();
  }
  const videoObserver = 'IntersectionObserver' in window ? new IntersectionObserver(entries => {
    entries.forEach(entry => { entry.target._visible = entry.isIntersecting; syncVideo(entry.target, entry.isIntersecting); });
  }, { threshold: 0.2 }) : null;
  videos.forEach(video => {
    if (reduced.matches) video.controls = true;
    videoObserver ? videoObserver.observe(video) : syncVideo(video, true);
  });
  new MutationObserver(() => videos.forEach(v => syncVideo(v, !!v._visible))).observe(root, { attributes: true, attributeFilter: ['data-theme'] });

  // Hero universe switcher (works even without WebGL)
  const hero = document.querySelector('.hero[data-universe]');
  const tabs = hero ? [...hero.querySelectorAll('.universes [role=tab]')] : [];
  function selectUniverse(tab, focus) {
    tabs.forEach(t => {
      const on = t === tab;
      t.setAttribute('aria-selected', String(on));
      t.tabIndex = on ? 0 : -1;
      const panel = document.getElementById(t.getAttribute('aria-controls'));
      if (panel) panel.hidden = !on;
    });
    const key = tab.dataset.universe;
    hero.dataset.universe = key;
    root.dataset.universe = key;
    applyUniverseGrading(key);
    if (focus) tab.focus();
    if (typeof window.gtag === 'function') window.gtag('event', 'tab_click', { tab_name: 'universe-' + key });
  }
  tabs.forEach((tab, i) => {
    tab.addEventListener('click', () => selectUniverse(tab));
    tab.addEventListener('keydown', event => {
      const n = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[event.key];
      if (n === undefined) return;
      event.preventDefault();
      selectUniverse(tabs[(n + tabs.length) % tabs.length], true);
    });
  });

  // Code language tabs
  document.querySelectorAll('[data-code-tabs]').forEach(group => {
    const codeTabs = [...group.querySelectorAll('[role=tab]')];
    const pick = (tab, focus) => {
      codeTabs.forEach(t => {
        const on = t === tab;
        t.setAttribute('aria-selected', String(on));
        t.tabIndex = on ? 0 : -1;
        document.getElementById(t.getAttribute('aria-controls')).hidden = !on;
      });
      if (focus) tab.focus();
    };
    codeTabs.forEach((tab, i) => {
      tab.addEventListener('click', () => pick(tab));
      tab.addEventListener('keydown', event => {
        const n = { ArrowRight: i + 1, ArrowLeft: i - 1 }[event.key];
        if (n !== undefined) { event.preventDefault(); pick(codeTabs[(n + codeTabs.length) % codeTabs.length], true); }
      });
    });
  });

  /* ---------- continuous single-take camera choreography across the 6 rooms ---------- */
  const lerp = (a, b, t) => a + (b - a) * t;
  const smooth = (e0, e1, x) => { const t = Math.min(1, Math.max(0, (x - e0) / (e1 - e0))); return t * t * (3 - 2 * t); };

  function framed(o, aspect) {
    const fov = o.fov || FOV;
    const radius = o.radius * Math.max(1, (o.minAspect || 1.2) / aspect);
    const tan = Math.tan(fov * Math.PI / 360);
    const halfH = radius * tan;
    const halfW = halfH * aspect;
    const right = [Math.cos(o.angle), 0, -Math.sin(o.angle)];
    const target = [
      o.look[0] - right[0] * (o.sx || 0) * halfW,
      o.look[1] - (o.sy || 0) * halfH,
      o.look[2] - right[2] * (o.sx || 0) * halfW,
    ];
    return {
      target,
      angle: o.angle,
      radius,
      height: target[1] + (o.lift || 0) * radius,
      fov,
      veil: o.veil || 0,
      room: o.room,
      place: o.place,
      intensity: o.intensity,
      cutaway: !!o.cutaway,
    };
  }

  function shot(name, mobile, landscape) {
    const side = (sx, sy) => mobile ? { sx: 0, sy } : landscape ? { sx: sx * 0.92, sy: 0 } : { sx, sy: 0 };
    switch (name) {
      case 'hero':
        return mobile
          ? { room: 'hero', place: 'loft', look: [-0.20, 0.88, -0.15], angle: -0.14, radius: 8.5, lift: 0.16, sx: 0, sy: 0.14, minAspect: 1.06 }
          : { room: 'hero', place: 'loft', look: [-0.15, 0.88, -0.15], angle: -0.16, radius: 8.3, lift: 0.14, ...side(0.54, 0), minAspect: 1.40 };
      case 'salon':
        // 3/4 FRONT framing of the leather armchair + sofa + warm arc lamp clear on the right
        return mobile
          ? { room: 'salon', place: 'loft', look: [-1.15, 0.65, 0.22], angle: -0.24, radius: 4.9, lift: 0.18, sx: 0, sy: 0.34, minAspect: 0.98 }
          : { room: 'salon', place: 'loft', look: [-1.18, 0.62, 0.25], angle: -0.26, radius: 4.8, lift: 0.16, ...side(0.46, 0.34), minAspect: 1.15 };
      case 'kitchen':
        // Travertine & fluted-oak island with KitchenAid + SMEG + 3D dimension bars
        return mobile
          ? { room: 'kitchen', place: 'loft', look: [5.38, 0.96, -0.28], angle: 0.22, radius: 3.5, lift: 0.20, sx: 0, sy: 0.34, minAspect: 0.96 }
          : { room: 'kitchen', place: 'loft', look: [5.36, 0.94, -0.28], angle: 0.24, radius: 3.6, lift: 0.18, ...side(-0.42, 0.34), minAspect: 1.15 };
      case 'entry':
        // Entryway oak bench (Air Jordan 1) + 55x40x20 cabin suitcase + glimpse through verrière into garage
        return mobile
          ? { room: 'entry', place: 'loft', look: [10.45, 0.56, -0.92], angle: -0.18, radius: 3.5, lift: 0.19, sx: 0, sy: 0.34, minAspect: 0.94 }
          : { room: 'entry', place: 'loft', look: [10.42, 0.54, -0.92], angle: -0.20, radius: 3.55, lift: 0.17, ...side(0.42, 0.34), minAspect: 1.12 };
      case 'garage':
        // Glazed concrete garage with clear-coat Peugeot 2008 + deep baked under-chassis shadow
        return mobile
          ? { room: 'garage', place: 'car', look: [16.45, 0.72, -0.15], angle: 0.32, radius: 8.4, lift: 0.17, fov: 26, sx: 0, sy: 0.34, minAspect: 0.95 }
          : { room: 'garage', place: 'car', look: [16.45, 0.72, -0.15], angle: 0.34, radius: 8.5, lift: 0.13, fov: 26, ...side(0.46, 0.34), minAspect: 1.18 };
      case 'courtyard':
        // Sunlit paved courtyard in full daylight with Vespa ET3 (fixed front wheel!) & hard sun shadow
        return mobile
          ? { room: 'courtyard', place: 'garden', intensity: 40000, look: [24.05, 0.62, -0.22], angle: 0.44, radius: 5.1, lift: 0.17, fov: 28, sx: 0, sy: 0.34, minAspect: 0.90 }
          : { room: 'courtyard', place: 'garden', intensity: 40000, look: [24.05, 0.62, -0.22], angle: 0.46, radius: 4.8, lift: 0.14, fov: 28, ...side(-0.42, 0.34), minAspect: 1.08 };
      case 'cutaway':
        // Full-house 3/4 architectural isometric cutaway: bottom-docked bar leaves the entire
        // 5-room house (Salon -> Kitchen -> Entryway -> Glazed Garage -> Courtyard) unobstructed!
        return mobile
          ? { room: 'cutaway', place: 'studio', intensity: 34000, look: [9.8, 0.45, -0.20], angle: -0.46, radius: 38.0, lift: 0.52, fov: 32, sx: 0, sy: 0.34, minAspect: 1.05, cutaway: true }
          : landscape
            ? { room: 'cutaway', place: 'studio', intensity: 34000, look: [12.0, 0.50, -0.20], angle: -0.28, radius: 46.0, lift: 0.46, fov: 26, sx: 0.36, sy: 0, minAspect: 1.45, cutaway: true }
            : { room: 'cutaway', place: 'studio', intensity: 34000, look: [12.0, 0.50, -0.20], angle: -0.28, radius: 49.5, lift: 0.46, fov: 26, sx: 0, sy: 0.21, minAspect: 1.45, cutaway: true };
      case 'reality':
        return { room: 'cutaway', place: 'studio', look: [12.0, 0.50, -0.20], angle: -0.24, radius: 42.0, lift: 0.48, fov: 26, veil: 0.94, cutaway: true };
      default:
        return { room: 'salon', place: 'loft', look: [-0.3, 0.85, -0.15], angle: -0.18, radius: 7.4, lift: 0.14 };
    }
  }

  function goal() {
    const aspect = Math.max(0.2, canvas.clientWidth / Math.max(1, canvas.clientHeight));
    const mobile = narrow.matches && !shortLandscape.matches;
    const landscape = shortLandscape.matches;
    const y = scrollY;
    let i = 0;
    while (i < anchors.length - 2 && y >= anchors[i + 1]) i++;
    const next = chapters[Math.min(i + 1, chapters.length - 1)];
    const a = framed(shot(chapters[i].dataset.cam, mobile, landscape), aspect);
    const b = framed(shot(next.dataset.cam, mobile, landscape), aspect);
    const span = Math.max(1, anchors[i + 1] - anchors[i]);
    const raw = Math.min(1, Math.max(0, (y - anchors[i]) / span));
    const t = reduced.matches ? (raw < 0.5 ? 0 : 1) : smooth(0.14, 0.86, raw);
    // Smooth horizontal tracking glide through the continuous house; only lift gently when pulling out to cutaway
    const pullingOut = a.cutaway !== b.cutaway;
    const arc = pullingOut && !reduced.matches ? Math.sin(Math.PI * t) : 0;
    const active = t < 0.5 ? a : b;
    return {
      target: a.target.map((v, k) => lerp(v, b.target[k], t)),
      angle: lerp(a.angle, b.angle, t),
      radius: lerp(a.radius, b.radius, t) + arc * 2.5,
      height: lerp(a.height, b.height, t) + arc * 1.4,
      fov: lerp(a.fov, b.fov, t),
      veil: lerp(a.veil, b.veil, reduced.matches ? t : b.veil > a.veil ? smooth(0.05, 0.5, raw) : smooth(0.5, 0.95, raw)),
      room: active.room,
      place: active.place,
      intensity: active.intensity,
      cutaway: a.cutaway || (b.cutaway && t > 0.32),
      side: (t < 0.5 ? chapters[i] : next).dataset.side || 'left',
      raw,
    };
  }

  /* ---------- outdoor HDRI plates & IBL (strictly outdoor / cutaway backdrop) ---------- */
  function resolvePlace(g) {
    if (g.room === 'cutaway' && gesture.nightMode) return { key: 'rooftop', intensity: 16000, label: 'Night cutaway · MCP live' };
    if (g.place === 'car') {
      const p = PLACES[carPlace] || PLACES.rooftop;
      return { key: carPlace, intensity: p.intensity, label: p.name };
    }
    const key = g.place || 'loft';
    const p = PLACES[key] || PLACES.loft;
    return { key, intensity: g.intensity || p.intensity, label: p.name };
  }

  function showPlace(g) {
    const resolved = resolvePlace(g);
    const token = `${resolved.key}:${resolved.intensity}`;
    if (token === placeNow) return Promise.resolve();
    placeNow = token;
    const place = PLACES[resolved.key];
    const envPromise = viewer.loadEnvironment(placeIbl(place), resolved.intensity);
    envPromise.catch(() => {});
    plateFront = 1 - plateFront;
    plates[plateFront].style.backgroundImage = `url("${place.plate}")`;
    plates[plateFront].classList.add('is-front');
    plates[1 - plateFront].classList.remove('is-front');
    if (placeLabel) placeLabel.textContent = resolved.label;
    return envPromise;
  }

  function panPlate(c) {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    const f = (h / 2) / Math.tan(c.fov * Math.PI / 360);
    // Cap equirectangular magnification so window views stay razor-sharp on desktop & portrait
    const H = Math.min(0.9 * Math.PI * f, Math.max(h * 2.1, w * 1.45));
    const W = H * 2;
    const x = w / 2 + (c.angle / (2 * Math.PI) - 0.25) * W;
    const pitch = Math.atan2(c.height - c.target[1], c.radius);
    // Lift outdoor plate slightly so bright sky & sunlit treetops frame cleanly inside the loft window
    const y = h / 2 - (H / Math.PI) * Math.tan(pitch) - H / 2 + H * 0.11;
    const css = `${W.toFixed(0)}px ${H.toFixed(0)}px|${x.toFixed(1)}px ${y.toFixed(1)}px`;
    if (css === lastPlateCss) return;
    lastPlateCss = css;
    world.style.setProperty('--plate-size', `${W.toFixed(0)}px ${H.toFixed(0)}px`);
    world.style.setProperty('--plate-pos', `${x.toFixed(1)}px ${y.toFixed(1)}px`);
  }

  /* ---------- live 3D gesture updates (roof cutaway, lights, overlays, armchair & vespa animation) ---------- */
  let lastRoofCut = null, lastReticleKey = '', lastDimsVisible = null, lastSizerVisible = null;
  function pulseReticle(now) {
    if (!reduced.matches) reticlePulseUntil = (now || performance.now()) + 2400;
  }
  function syncGestures(g, now) {
    let active = false;

    // 1. Roof lifts cleanly away in Chapter 6 isometric cutaway
    const roof = modelsById.get('house_roof');
    if (roof && lastRoofCut !== g.cutaway) {
      lastRoofCut = g.cutaway;
      roof.setTransform({ position: g.cutaway ? [0, 80, 0] : [0, 0, 0] });
    }

    // 2. AR reticle shows cleanly in Ch.01 Salon (under armchair) and Ch.05 Courtyard (under Vespa), hidden in Hero & elsewhere
    const reticle = modelsById.get('reticle');
    if (reticle) {
      if (g.room !== lastReticleRoom) {
        lastReticleRoom = g.room;
        if (g.room === 'salon' || g.room === 'courtyard') pulseReticle(now);
      }
      const pulsing = !reduced.matches && now < reticlePulseUntil;
      if (g.room === 'salon') {
        const pulse = pulsing ? 1 + Math.sin(now * 0.004) * 0.025 * Math.min(1, (reticlePulseUntil - now) / 600) : 1;
        const rk = `s:${pulse.toFixed(4)}`;
        if (rk !== lastReticleKey) {
          lastReticleKey = rk;
          reticle.setTransform({ position: [-2.05, 0.012, 0.85], scale: [pulse, 1, pulse] });
        }
        if (pulsing) active = true;
      } else if (g.room === 'courtyard') {
        const pulse = pulsing ? 1 + Math.sin(now * 0.004) * 0.02 * Math.min(1, (reticlePulseUntil - now) / 600) : 1;
        const rk = `c:${pulse.toFixed(4)}`;
        if (rk !== lastReticleKey) {
          lastReticleKey = rk;
          reticle.setTransform({ position: [24.05, -0.004, -0.20], scale: [1.35 * pulse, 1, 1.35 * pulse] });
        }
        if (pulsing) active = true;
      } else if (lastReticleKey !== 'h') {
        lastReticleKey = 'h';
        reticle.setTransform({ position: [0, -120, 0] });
      }
    }

    // 3. Kitchen 3D dimension bars (Ch.2) & Cabin Airline Sizer (Ch.3) — only mutate on change!
    const dims = modelsById.get('dims');
    if (dims && lastDimsVisible !== gesture.dimsVisible) {
      lastDimsVisible = gesture.dimsVisible;
      dims.setTransform({ position: gesture.dimsVisible ? [0, 0, 0] : [0, -120, 0] });
    }
    const sizer = modelsById.get('sizer');
    if (sizer && lastSizerVisible !== gesture.sizerVisible) {
      lastSizerVisible = gesture.sizerVisible;
      sizer.setTransform({ position: gesture.sizerVisible ? [11.08, 0, -0.82] : [11.08, -120, -0.82] });
    }

    // 4. Magnetic AR armchair placement & MCP move_node animation
    const armchair = modelsById.get('armchair');
    if (armchair) {
      let tx = -2.05, tz = 0.85, ry = 36;
      if (gesture.mcpMoved) { tx = -1.55; tz = 1.12; ry = 22; }
      else if (gesture.armchairSnapped) { tx = -1.78; tz = 0.72; ry = 46; }
      if (!armchair._cur) armchair._cur = [tx, tz, ry];
      const ease = reduced.matches ? 1 : 0.14;
      const dx = tx - armchair._cur[0], dz = tz - armchair._cur[1], dr = ry - armchair._cur[2];
      if (Math.abs(dx) > 0.001 || Math.abs(dz) > 0.001 || Math.abs(dr) > 0.05) {
        armchair._cur[0] += dx * ease;
        armchair._cur[1] += dz * ease;
        armchair._cur[2] += dr * ease;
        armchair.setTransform({ position: [armchair._cur[0], 0, armchair._cur[1]], rotation: [0, armchair._cur[2], 0] });
        active = true;
      } else if (armchair._cur[0] !== tx || armchair._cur[1] !== tz || armchair._cur[2] !== ry) {
        armchair._cur = [tx, tz, ry];
        armchair.setTransform({ position: [tx, 0, tz], rotation: [0, ry, 0] });
      }
    }

    // 5. Vespa gentle handlebar/turn pivot animation (Ch.5)
    const vespa = modelsById.get('vespa');
    if (vespa) {
      const targetRy = gesture.vespaSteer ? -28 : -46;
      if (vespa._ry === undefined) vespa._ry = targetRy;
      const d = targetRy - vespa._ry;
      if (Math.abs(d) > 0.05) {
        vespa._ry += d * (reduced.matches ? 1 : 0.14);
        vespa.setTransform({ position: [24.05, -0.02, -0.20], rotation: [0, vespa._ry, 0] });
        active = true;
      } else if (vespa._ry !== targetRy) {
        vespa._ry = targetRy;
        vespa.setTransform({ position: [24.05, -0.02, -0.20], rotation: [0, targetRy, 0] });
      }
    }

    // 6. Dynamic Filament lights (lamp warm glow, night cutaway illumination, Vespa headlight, courtyard sun)
    if (lampLight) {
      const wantLamp = gesture.lampOn || gesture.nightMode ? (gesture.nightMode ? 260000 : 140000) : 0;
      if (lampLight._i !== wantLamp) {
        lampLight._i = wantLamp;
        viewer.setLight(lampLight, { intensity: wantLamp });
        setModelMaterial('lamp', null, {
          emissive: wantLamp > 0 ? [0.22, 0.15, 0.07] : [0, 0, 0],
        });
      }
    }
    if (kitchenLight) {
      const wantK = gesture.nightMode ? 240000 : 40000;
      if (kitchenLight._i !== wantK) {
        kitchenLight._i = wantK;
        viewer.setLight(kitchenLight, { intensity: wantK });
      }
    }
    if (vespaLight) {
      const wantV = (gesture.vespaHeadlight || gesture.nightMode) ? 280000 : 0;
      if (vespaLight._i !== wantV) {
        vespaLight._i = wantV;
        viewer.setLight(vespaLight, { intensity: wantV });
      }
    }
    if (sunLight) {
      const wantSun = gesture.nightMode ? 8000 : (g.room === 'courtyard' ? 95000 : g.room === 'garage' ? 72000 : 52000);
      if (sunLight._i !== wantSun) {
        sunLight._i = wantSun;
        viewer.setLight(sunLight, { intensity: wantSun });
      }
    }

    return active;
  }

  /* ---------- on-demand render loop (parks cleanly to 0 rAF/s & 0 renders/s at rest) ---------- */
  let running = false, journeyInView = true;
  function wake() {
    if (!running || frameHandle || document.hidden || !journeyInView) return;
    lastTime = 0;
    frames = 0;
    fpsClock = 0;
    frameHandle = requestAnimationFrame(tick);
  }
  function resume() { wake(); }
  function pause() { if (frameHandle) cancelAnimationFrame(frameHandle); frameHandle = 0; }
  document.addEventListener('visibilitychange', () => (document.hidden ? pause() : wake()));
  if ('IntersectionObserver' in window) {
    const inView = new Set();
    const journey = new IntersectionObserver(entries => {
      entries.forEach(entry => (entry.isIntersecting ? inView.add(entry.target) : inView.delete(entry.target)));
      journeyInView = inView.size > 0;
      world.classList.toggle('in-journey', journeyInView);
      journeyInView ? wake() : pause();
    });
    chapters.forEach(chapter => journey.observe(chapter));
  }
  world.classList.add('in-journey');

  function tick(now) {
    frameHandle = 0;
    const g = goal();
    ensureWavesForScroll(scrollY);
    if (!cam) cam = JSON.parse(JSON.stringify(g));
    const k = reduced.matches ? 1 : 1 - Math.pow(0.002, Math.min(0.05, (now - lastTime || 16) / 1000));
    lastTime = now;
    for (let a = 0; a < 3; a++) cam.target[a] += (g.target[a] - cam.target[a]) * k;
    cam.angle += (g.angle - cam.angle) * k;
    cam.radius += (g.radius - cam.radius) * k;
    cam.height += (g.height - cam.height) * k;
    cam.fov += (g.fov - cam.fov) * k;
    cam.veil += (g.veil - cam.veil) * k;
    cam.room = g.room;

    const camDiff = Math.max(
      Math.abs(g.target[0] - cam.target[0]),
      Math.abs(g.target[1] - cam.target[1]),
      Math.abs(g.target[2] - cam.target[2]),
      Math.abs(g.angle - cam.angle),
      Math.abs(g.radius - cam.radius),
      Math.abs(g.height - cam.height),
      Math.abs(g.fov - cam.fov),
      Math.abs(g.veil - cam.veil),
    );
    const camMoving = !reduced.matches && camDiff > 0.0008;
    if (!camMoving) {
      cam.target[0] = g.target[0]; cam.target[1] = g.target[1]; cam.target[2] = g.target[2];
      cam.angle = g.angle; cam.radius = g.radius; cam.height = g.height; cam.fov = g.fov; cam.veil = g.veil;
    }

    let pointerMoving = false;
    if (finePointer.matches && !reduced.matches) {
      smoothX += (pointerX - smoothX) * 0.08;
      smoothY += (pointerY - smoothY) * 0.08;
      pointerMoving = Math.abs(pointerX - smoothX) > 0.001 || Math.abs(pointerY - smoothY) > 0.001;
      if (!pointerMoving) { smoothX = pointerX; smoothY = pointerY; }
    } else { smoothX = smoothY = 0; }

    showPlace(g);
    const gesturesActive = syncGestures(g, now);
    const veilStr = cam.veil.toFixed(3);
    if (veilStr !== lastVeil) { lastVeil = veilStr; world.style.setProperty('--veil', veilStr); }
    if (world.dataset.side !== g.side) world.dataset.side = g.side;
    if (world.dataset.room !== g.room) world.dataset.room = g.room;
    const nightFlag = String(!!gesture.nightMode);
    if (world.dataset.night !== nightFlag) world.dataset.night = nightFlag;

    const pose = {
      target: cam.target,
      angle: cam.angle + smoothX * 0.05,
      radius: cam.radius,
      height: cam.height - smoothY * 0.03 * cam.radius,
      fov: cam.fov,
    };
    const key = [pose.target[0], pose.target[1], pose.target[2], pose.angle, pose.radius, pose.height, pose.fov].map(v => v.toFixed(4)).join();
    if (cam.veil < 0.995 && key !== lastPose) { lastPose = key; viewer.setCameraOrbit(pose); }
    panPlate(pose);

    if (!fpsClock) fpsClock = now;
    frames++;
    if (now - fpsClock > 600) {
      if (hudFps && frames >= 8) hudFps.textContent = String(Math.round(frames * 1000 / (now - fpsClock)));
      frames = 0; fpsClock = now;
    } else if (hudFps && hudFps.textContent === '--') {
      hudFps.textContent = '60';
    }

    // Park both loops cleanly once camera, parallax and gestures have settled!
    if ((camMoving || pointerMoving || gesturesActive) && !document.hidden && journeyInView) {
      frameHandle = requestAnimationFrame(tick);
    }
  }

  /* ---------- progressive per-room wave loader ---------- */
  function registerSceneModels(scene) {
    if (!scene || !Array.isArray(scene.models)) return;
    let added = false;
    scene.models.forEach(m => {
      if (m && m.id && typeof m.setTransform === 'function' && !modelsById.has(m.id)) {
        modelsById.set(m.id, m);
        added = true;
        if (m.id === 'reticle') { lastReticleKey = 'h'; m.setTransform({ position: [0, -120, 0] }); }
        if (m.id === 'dims' || m.id === 'reticle') tintOverlays(activeUniverse, m.id);
        if (m.id === 'dims') { lastDimsVisible = gesture.dimsVisible; if (!gesture.dimsVisible) m.setTransform({ position: [0, -120, 0] }); }
        if (m.id === 'sizer') { lastSizerVisible = gesture.sizerVisible; if (!gesture.sizerVisible) m.setTransform({ position: [11.08, -120, -0.82] }); }
        if (m.id === 'jordan' && gesture.jordanSuede) {
          setModelMaterial('jordan', 'shoe', { baseColor: [0.92, 0.84, 0.74, 1], roughness: 0.94, metallic: 0 });
        }
        if (m.id === 'peugeot' && gesture.carPaint !== 'cobalt') {
          const sw = PAINT_SWATCHES[gesture.carPaint];
          if (sw) setModelMaterial('peugeot', 'Bianca_White', { baseColor: sw.color, metallic: sw.metallic, roughness: sw.roughness });
        }
      }
    });
    if (added && running) wake();
  }

  function loadWave(wave) {
    if (!wave || !viewer) return Promise.resolve();
    if (loadedWaves.has(wave.id)) return loadedWaves.get(wave.id);
    const job = waveQueue = waveQueue.then(() => new Promise(resolve => {
      const scene = viewer.loadScene({
        camera: cam ? { target: cam.target, angle: cam.angle, radius: cam.radius, height: cam.height } : undefined,
        models: wave.models.map(m => ({
          id: m.id, src: m.src, position: m.position, rotation: m.rotation, scale: m.scale, bytes: m.bytes, role: m.role,
        })),
      }, {
        when: 'immediate',
        budget: { bytes: 8e6, triangles: 400000 },
        onProgress: event => {
          if (event.type === 'model') registerSceneModels(scene);
          if (event.type === 'complete') { registerSceneModels(scene); resolve(scene); }
        },
      });
      scene.complete.then(s => { registerSceneModels(s); resolve(s); }, () => resolve(scene));
    }));
    loadedWaves.set(wave.id, job);
    return job;
  }

  // Trigger each room's models only as the visitor approaches that room (IBLs load strictly on room entry).
  // Visitors who stay at the Hero never pay for Kitchen, Entry, Garage, Courtyard or extra IBLs!
  function ensureWavesForScroll(y) {
    if (!viewer || anchors.length < 7) return;
    // anchors: [0:hero, 1:salon, 2:kitchen, 3:entry, 4:garage, 5:courtyard, 6:cutaway, 7:reality]
    if (y >= anchors[1] * 0.35) loadWave(WAVES_BY_ID.kitchen);
    if (y >= anchors[1] + (anchors[2] - anchors[1]) * 0.25) loadWave(WAVES_BY_ID.entry);
    if (y >= anchors[2] + (anchors[3] - anchors[2]) * 0.25) loadWave(WAVES_BY_ID.garage);
    if (y >= anchors[3] + (anchors[4] - anchors[3]) * 0.25) loadWave(WAVES_BY_ID.courtyard);
    if (y >= anchors[4] + (anchors[5] - anchors[4]) * 0.25) {
      loadWave(WAVES_BY_ID.kitchen);
      loadWave(WAVES_BY_ID.entry);
      loadWave(WAVES_BY_ID.garage);
      loadWave(WAVES_BY_ID.courtyard);
    }
  }

  /* ---------- interactive chapter controls ---------- */
  function wireGestures() {
    // Ch.1 Salon: magnetic AR placement & arc lamp toggle
    const snapBtn = document.querySelector('[data-gesture=armchair-snap]');
    if (snapBtn) {
      snapBtn.disabled = false;
      snapBtn.addEventListener('click', () => {
        gesture.armchairSnapped = !gesture.armchairSnapped;
        snapBtn.setAttribute('aria-pressed', String(gesture.armchairSnapped));
        snapBtn.textContent = gesture.armchairSnapped ? 'Reset armchair' : 'Snap AR placement';
        pulseReticle();
        wake();
      });
    }
    const lampBtn = document.querySelector('[data-gesture=lamp-toggle]');
    if (lampBtn) {
      lampBtn.disabled = false;
      lampBtn.addEventListener('click', () => {
        gesture.lampOn = !gesture.lampOn;
        lampBtn.setAttribute('aria-pressed', String(gesture.lampOn));
        lampBtn.textContent = gesture.lampOn ? 'Lamp: On' : 'Lamp: Off';
        wake();
      });
    }

    // Ch.2 Kitchen: 3D dimension lines toggle
    const dimsBtn = document.querySelector('[data-gesture=dims-toggle]');
    if (dimsBtn) {
      dimsBtn.disabled = false;
      dimsBtn.addEventListener('click', () => {
        gesture.dimsVisible = !gesture.dimsVisible;
        dimsBtn.setAttribute('aria-pressed', String(gesture.dimsVisible));
        dimsBtn.textContent = gesture.dimsVisible ? '3D dimensions: On' : '3D dimensions: Off';
        loadWave(WAVES_BY_ID.kitchen);
        wake();
      });
    }

    // Ch.3 Entryway: Leather <-> Suede PBR swap on Air Jordan 1 + Airline Sizer toggle
    const pbrBtn = document.querySelector('[data-gesture=jordan-pbr]');
    if (pbrBtn) {
      pbrBtn.disabled = false;
      pbrBtn.addEventListener('click', () => {
        gesture.jordanSuede = !gesture.jordanSuede;
        pbrBtn.setAttribute('aria-pressed', String(gesture.jordanSuede));
        pbrBtn.textContent = gesture.jordanSuede ? 'Material: Brushed Suede' : 'Material: Full-Grain Leather';
        loadWave(WAVES_BY_ID.entry);
        setModelMaterial('jordan', 'shoe', gesture.jordanSuede
          ? { baseColor: [0.92, 0.84, 0.74, 1], roughness: 0.94, metallic: 0 }
          : { baseColor: [1, 1, 1, 1], roughness: 0.65, metallic: 0 });
        wake();
      });
    }
    const sizerBtn = document.querySelector('[data-gesture=sizer-toggle]');
    if (sizerBtn) {
      sizerBtn.disabled = false;
      sizerBtn.addEventListener('click', () => {
        gesture.sizerVisible = !gesture.sizerVisible;
        sizerBtn.setAttribute('aria-pressed', String(gesture.sizerVisible));
        sizerBtn.textContent = gesture.sizerVisible ? 'Cabin sizer: On' : 'Cabin sizer: Off';
        loadWave(WAVES_BY_ID.entry);
        wake();
      });
    }

    // Ch.4 Garage: Live clear-coat paint swatches + 4 real-world HDRI relight pills
    const paintBtns = [...document.querySelectorAll('[data-paint]')];
    paintBtns.forEach(btn => {
      btn.disabled = false;
      btn.addEventListener('click', () => {
        const key = btn.dataset.paint;
        const sw = PAINT_SWATCHES[key];
        if (!sw) return;
        gesture.carPaint = key;
        paintBtns.forEach(b => b.setAttribute('aria-pressed', String(b === btn)));
        loadWave(WAVES_BY_ID.garage);
        setModelMaterial('peugeot', 'Bianca_White', { baseColor: sw.color, metallic: sw.metallic, roughness: sw.roughness });
        wake();
      });
    });

    presets.forEach(button => {
      button.disabled = false;
      button.addEventListener('click', async () => {
        const key = button.dataset.environment;
        if (!PLACES[key]) return;
        const request = (wireGestures.gen = (wireGestures.gen || 0) + 1);
        if (relightStatus) relightStatus.textContent = `Loading ${button.textContent}…`;
        carPlace = key;
        presets.forEach(preset => preset.setAttribute('aria-pressed', String(preset === button)));
        loadWave(WAVES_BY_ID.garage);
        try {
          await showPlace({ room: 'garage', place: 'car' });
          wake();
          if (request === wireGestures.gen && relightStatus) relightStatus.textContent = `${button.textContent}: the car is lit by this place now.`;
        } catch (reason) {
          if (request === wireGestures.gen && relightStatus) relightStatus.textContent = `Lighting could not load. ${reason.message}`;
        }
      });
    });

    // Ch.5 Courtyard: Vespa headlight + steer turn gesture
    const vespaBtn = document.querySelector('[data-gesture=vespa-demo]');
    if (vespaBtn) {
      vespaBtn.disabled = false;
      vespaBtn.addEventListener('click', () => {
        gesture.vespaHeadlight = !gesture.vespaHeadlight;
        gesture.vespaSteer = gesture.vespaHeadlight;
        vespaBtn.setAttribute('aria-pressed', String(gesture.vespaHeadlight));
        vespaBtn.textContent = gesture.vespaHeadlight ? 'Headlight & steer: On' : 'Headlight & steer';
        loadWave(WAVES_BY_ID.courtyard);
        pulseReticle();
        wake();
      });
    }

    // Ch.6 Cutaway: Day <-> Night global relight + live MCP move_node() call
    const nightBtn = document.querySelector('[data-gesture=cutaway-night]');
    if (nightBtn) {
      nightBtn.disabled = false;
      nightBtn.addEventListener('click', () => {
        gesture.nightMode = !gesture.nightMode;
        nightBtn.setAttribute('aria-pressed', String(gesture.nightMode));
        nightBtn.textContent = gesture.nightMode ? 'Lighting: Night' : 'Lighting: Daylight';
        if (cam) showPlace(goal());
        wake();
      });
    }
    const mcpBtn = document.querySelector('[data-gesture=mcp-move]');
    const mcpOut = document.querySelector('[data-mcp-status]');
    if (mcpBtn) {
      mcpBtn.disabled = false;
      mcpBtn.addEventListener('click', () => {
        gesture.mcpMoved = !gesture.mcpMoved;
        mcpBtn.setAttribute('aria-pressed', String(gesture.mcpMoved));
        if (mcpOut) {
          mcpOut.textContent = gesture.mcpMoved
            ? 'MCP → move_node("armchair", { x: -1.55, z: 1.12, yRot: 22 }) ✓'
            : 'MCP → move_node("armchair", { x: -2.05, z: 0.85, yRot: 36 }) ✓';
        }
        wake();
      });
    }
  }

  function hasWebGL2() {
    try { return !!document.createElement('canvas').getContext('webgl2'); } catch { return false; }
  }

  function fallback(reason) {
    root.classList.add('no-webgl');
    world.classList.remove('is-live');
    running = false;
    pause();
    presets.forEach(button => { button.disabled = true; });
    if (relightStatus) relightStatus.textContent = 'Live relighting needs WebGL2.';
    if (reason) console.warn('SceneView home scene unavailable:', reason);
  }

  function offerSaveDataGate() {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'save-data-cta';
    btn.textContent = 'Enable interactive 3D house';
    btn.addEventListener('click', () => { btn.remove(); start(true); });
    world.appendChild(btn);
  }

  async function start(force) {
    if (!hasWebGL2() || typeof SceneView === 'undefined') return fallback();
    if (!force && navigator.connection && navigator.connection.saveData) {
      offerSaveDataGate();
      return;
    }
    try {
      viewer = await SceneView.create(canvas, {
        transparent: true, fov: FOV, autoRotate: false,
        iblUrl: placeIbl(PLACES.loft), iblIntensity: PLACES.loft.intensity,
        lightIntensity: 36000, renderMode: 'onDemand', initTimeoutMs: 20000,
      });
      updatePixelBudget();
      viewer.setOrbitLimits({ minRadius: 0.2, maxRadius: 120, minHeight: null, maxHeight: null });
      viewer.setBloom({ strength: 0.08, threshold: true, resolution: narrow.matches ? 240 : 320, levels: 4 });

      // Dynamic architectural lighting rigs
      sunLight = viewer.addLight({ type: 'directional', color: [1.0, 0.96, 0.90], intensity: 48000, direction: [-0.45, -0.78, -0.42] });
      lampLight = viewer.addLight({ type: 'point', color: [1.0, 0.82, 0.56], position: [0.65, 1.55, -0.60], intensity: 140000, falloff: 5.5 });
      kitchenLight = viewer.addLight({ type: 'point', color: [1.0, 0.90, 0.76], position: [5.40, 2.55, -0.25], intensity: 40000, falloff: 9.0 });
      vespaLight = viewer.addLight({ type: 'point', color: [1.0, 0.95, 0.82], position: [23.40, 0.92, 0.15], intensity: 0, falloff: 4.5 });

      placeNow = 'loft:' + PLACES.loft.intensity;
      plates[0].style.backgroundImage = `url("${PLACES.loft.plate}")`;
      measure();
      cam = null;
      const first = goal();
      viewer.setCameraOrbit({ target: first.target, angle: first.angle, radius: first.radius, height: first.height, fov: first.fov });

      // Wave 1: Salon + interior architecture only -> unlocks live canvas immediately;
      // rooms 2..5 and extra IBLs load strictly on scroll approach.
      const wave1 = await loadWave(WAVES[0]);
      const primary = wave1 && wave1.primary ? await wave1.primary.catch(() => null) : null;
      if (!primary) throw new Error('The house interior could not load.');
      await viewer.whenReady();
      applyUniverseGrading(activeUniverse);
      world.classList.add('is-live');
      root.classList.add('world-ready');
      wireGestures();
      running = true;
      ensureWavesForScroll(scrollY);
      wake();

      window.__world = {
        viewer,
        get cam() { return cam; },
        get anchors() { return anchors; },
        get isParked() { return frameHandle === 0; },
        shot, goal, modelsById, gesture, loadWave, ensureWavesForScroll,
      };
      canvas.addEventListener('webglcontextlost', event => { event.preventDefault(); fallback(new Error('WebGL context lost')); });
      window.addEventListener('pagehide', event => {
        pause();
        if (event.persisted) return;
        running = false;
        viewer.dispose();
      });
      window.addEventListener('pageshow', event => { if (event.persisted) wake(); });
    } catch (reason) { fallback(reason); }
  }

  /* ---------- wiring ---------- */
  addEventListener('scroll', () => {
    if (!running) return;
    ensureWavesForScroll(scrollY);
    wake();
  }, { passive: true });
  addEventListener('resize', measure, { passive: true });
  addEventListener('orientationchange', measure, { passive: true });
  addEventListener('load', measure);
  addEventListener('pointermove', event => {
    if (!finePointer.matches || reduced.matches) return;
    pointerX = event.clientX / innerWidth * 2 - 1;
    pointerY = event.clientY / innerHeight * 2 - 1;
    if (running) wake();
  }, { passive: true });
  if ('ResizeObserver' in window) new ResizeObserver(measure).observe(body);
  measure();
  start();
})();
