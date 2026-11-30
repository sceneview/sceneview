/* The home page is one SceneView world. Five sets stand along a street of empty space,
 * each a job SceneView already does in production apps: a living room for online
 * furniture, a car on a rooftop car park, a product studio, a kitchen, a scooter on a
 * seafront. A fixed, transparent canvas covers the page; scrolling flies its camera
 * from set to set ([data-cam] keyframes). Each set brings its own light: a real HDRI
 * (Poly Haven, CC0) turned into a KTX image-based light for the models and a blurred
 * plate behind the canvas that pans with the camera. Sets load one after another
 * (SceneView.loadScene), the next one before you reach it. Without WebGL2 a still
 * frame stands in. Reduced motion: the camera cuts between chapters. */
(() => {
  'use strict';
  const root = document.documentElement;
  const body = document.body;
  const world = document.querySelector('.world');
  const canvas = document.getElementById('world-canvas');
  if (!world || !canvas) return;

  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const narrow = matchMedia('(max-width: 760px)');
  const finePointer = matchMedia('(hover: hover) and (pointer: fine)');
  const chapters = [...document.querySelectorAll('[data-cam]')];
  const plates = [...world.querySelectorAll('.plate')];
  const presets = [...document.querySelectorAll('[data-relight] [data-ibl]')];
  const relightStatus = document.querySelector('[data-relight] .relight-status');
  const placeLabel = document.querySelector('[data-hud=place]');
  const hud = {
    fps: document.querySelector('[data-hud=fps]'),
    angle: document.querySelector('[data-hud=angle]'),
    radius: document.querySelector('[data-hud=radius]'),
  };

  /* ---------- the places: one real HDRI each ---------- */
  const PLACES = {
    loft: { name: 'Photo studio loft', ibl: '/environments/places/loft_ibl.ktx', plate: '/assets/home/scene/plate-loft.webp', intensity: 26000 },
    rooftop: { name: 'Rooftop car park, night', ibl: '/environments/places/rooftop_ibl.ktx', plate: '/assets/home/scene/plate-rooftop.webp', intensity: 42000 },
    seafront: { name: 'Seafront at dusk', ibl: '/environments/places/seafront_ibl.ktx', plate: '/assets/home/scene/plate-seafront.webp', intensity: 46000 },
    garden: { name: 'Chinese garden, midday', ibl: '/environments/places/garden_ibl.ktx', plate: '/assets/home/scene/plate-garden.webp', intensity: 18000 },
    studio: { name: 'Product studio', ibl: '/environments/places/studio_ibl.ktx', plate: '/assets/home/scene/plate-studio.webp', intensity: 30000 },
  };

  /* ---------- the sets: real-scale models, pivot on the floor, facing +Z ---------- */
  const M = '/models/platforms/';
  const G = '/assets/home/scene/';
  const ROUND = G + 'contact-shadow-round.glb';
  const SQUARE = G + 'contact-shadow-square.glb';
  const shadow = (src, x, y, z, w, d, ry) => ({ src, position: [x, y + 0.002, z], scale: [w, 1, d], rotation: [0, ry || 0, 0], bytes: 6000 });
  // Each set stands on a real floor (Poly Haven, CC0) baked with the contact shadows of
  // its own models (tools/home-scene/ground.mjs), fading out into the place's plate.
  const ground = (id, x, z, bytes) => ({ id: `${id}-floor`, src: `${G}ground-${id}.glb`, position: [x, 0, z], bytes });
  const SETS = [
    { id: 'living', place: 'loft', plateYaw: 0.62, models: [
      ground('living', -0.2, 0.35, 441296),
      { id: 'sofa', src: M + 'rivet_sloane_sofa.glb', position: [0, 0, 0], rotation: [0, 0, 0], bytes: 2945016, role: 'primary' },
      { id: 'armchair', src: M + 'rivet_aiden_armchair_homepage_meshopt.glb', position: [-1.95, 0, 1.0], rotation: [0, 38, 0], bytes: 923752 },
      // The arc lamp stands behind the sofa and reaches over it: clear of the title on every screen.
      { id: 'lamp', src: M + 'rivet_arc_floor_lamp.glb', position: [-0.6, 0, -0.8], rotation: [0, 90, 0], bytes: 3150512 },
    ] },
    { id: 'car', place: 'rooftop', plateYaw: 0.1, models: [
      ground('car', 18, -4, 598144),
      { id: 'peugeot', src: M + 'peugeot_2008_homepage_meshopt.glb', position: [18, 0, -4], rotation: [0, 0, 0], bytes: 1513308, role: 'primary' },
    ] },
    { id: 'studio', place: 'studio', plateYaw: 0.25, models: [
      ground('studio', 33.9, 0.1, 64604),
      { id: 'jordan', src: M + 'air_jordan_1.glb', position: [34, 0, 0], rotation: [0, 28, 0], bytes: 3516852, role: 'primary' },
      { id: 'canon', src: M + 'canon_at1.glb', position: [33.66, 0, 0.3], rotation: [0, 24, 0], bytes: 3117736 },
    ] },
    { id: 'kitchen', place: 'loft', plateYaw: 0.08, models: [
      ground('kitchen', 48, 0.05, 314560),
      { id: 'table', src: M + 'rivet_anne_desk.glb', position: [48, 0, 0], rotation: [0, 0, 0], bytes: 2167048, role: 'primary' },
      { id: 'mixer', src: M + 'kitchenaid_stand_mixer.glb', position: [47.62, 0.762, 0.02], rotation: [0, -62, 0], bytes: 2802612 },
      { id: 'toaster', src: M + 'smeg_toaster_homepage_meshopt.glb', position: [48.28, 0.762, 0.06], rotation: [0, -18, 0], bytes: 518252 },
      shadow(ROUND, 47.62, 0.762, 0.02, 0.42, 0.5, -62),
      shadow(SQUARE, 48.28, 0.762, 0.06, 0.4, 0.24, -18),
    ] },
    // The scooter's paint is dark and worn: its set lifts the dusk light (the car keeps 46 k).
    { id: 'street', place: 'seafront', plateYaw: 0.5, intensity: 72000, models: [
      ground('street', 64, -2, 614828),
      { id: 'vespa', src: M + 'vespa_et3.glb', position: [64, 0, -2], rotation: [0, -55, 0], bytes: 2611440, role: 'primary' },
    ] },
  ];
  const SET = Object.fromEntries(SETS.map(s => [s.id, s]));
  const center = id => {
    for (const set of SETS) for (const m of set.models) if (m.id === id) return m.position;
    return [0, 0, 0];
  };

  const FOV = 30;
  let viewer = null;
  let anchors = [], vh = innerHeight, maxScroll = 1;
  let cam = null, frameHandle = 0, lastTime = 0, frames = 0, fpsClock = 0;
  let pointerX = 0, pointerY = 0, smoothX = 0, smoothY = 0;
  let placeNow = null, carPlace = 'rooftop', plateFront = 0, lastPlateCss = '', lastPose = '';
  const loaded = new Map();

  /* ---------- page-only behaviour: anchors, videos ---------- */
  function measure() {
    vh = innerHeight;
    maxScroll = Math.max(1, root.scrollHeight - vh);
    // A keyframe is reached when its element is centred, or, with data-cam-at="early",
    // as soon as its top passes 55% of the view.
    anchors = chapters.map(el => {
      const top = el.getBoundingClientRect().top + scrollY;
      // On a phone a stop opens with an empty top half for its set: the shot is held
      // while that space is on screen, before the copy card slides over it.
      const at = el.dataset.camAt === 'early' ? top - vh * 0.55
        : narrow.matches && el.classList.contains('stop') ? top - vh * 0.08
          : top + el.offsetHeight / 2 - vh / 2;
      return Math.min(maxScroll, Math.max(0, at));
    });
    for (let i = 1; i < anchors.length; i++) anchors[i] = Math.max(anchors[i], anchors[i - 1] + 1);
    anchors[0] = 0;
  }

  const videos = [...document.querySelectorAll('video[data-autoplay]')];
  function syncVideo(video, visible) {
    const shown = video.offsetParent !== null;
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

  /* ---------- hero universes: the scene stays, the colours and the copy change ---------- */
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
    hero.dataset.universe = tab.dataset.universe;
    if (focus) tab.focus();
    if (typeof window.gtag === 'function') window.gtag('event', 'tab_click', { tab_name: 'universe-' + tab.dataset.universe });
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

  /* ---------- camera keyframes ---------- */
  const lerp = (a, b, t) => a + (b - a) * t;
  const smooth = (e0, e1, x) => { const t = Math.min(1, Math.max(0, (x - e0) / (e1 - e0))); return t * t * (3 - 2 * t); };
  // Place `look` at screen offset (sx, sy) in [-1, 1] by moving the orbit target.
  function framed(o, aspect) {
    const fov = o.fov || FOV;
    // A portrait screen is narrower than the shot: back off until the width fits.
    const radius = o.radius * Math.max(1, (o.minAspect || 1.25) / aspect);
    const tan = Math.tan(fov * Math.PI / 360);
    const halfH = radius * tan, halfW = halfH * aspect;
    const right = [Math.cos(o.angle), 0, -Math.sin(o.angle)];
    const target = [
      o.look[0] - right[0] * (o.sx || 0) * halfW,
      o.look[1] - (o.sy || 0) * halfH,
      o.look[2] - right[2] * (o.sx || 0) * halfW,
    ];
    return { target, angle: o.angle, radius, height: target[1] + (o.lift || 0) * radius, fov, veil: o.veil || 0, set: o.set };
  }
  const add = (p, d) => [p[0] + d[0], p[1] + d[1], p[2] + d[2]];
  function shot(name, mobile) {
    const o = baseShot(name, mobile);
    // A phone backs the camera off to fit the width (framed): it also looks down a little
    // more, so the floor under the set reads as a floor and not as a disc seen edge-on.
    if (mobile && !o.veil) o.lift = Math.max(o.lift || 0, 0.17);
    return o;
  }
  function baseShot(name, mobile) {
    // desktop leaves room for the copy (sx); mobile keeps the model in the top half (sy)
    const side = (sx, sy) => mobile ? { sx: 0, sy } : { sx, sy: 0 };
    switch (name) {
      case 'hero': return mobile
        ? { set: 'living', look: [-0.6, 0.85, 0.3], angle: -0.12, radius: 7.9, lift: 0.12, sx: 0, sy: 0.05, minAspect: 1.12 }
        : { set: 'living', look: [-0.35, 0.85, 0.3], angle: -0.3, radius: 9.6, lift: 0.12, ...side(0.48, 0), minAspect: 1.4 };
      case 'compose': return mobile
        ? { set: 'living', look: add(center('armchair'), [0.35, 0.55, -0.35]), angle: -1.1, radius: 4.8, lift: 0.16, sx: 0, sy: 0.4, minAspect: 1.15 }
        : { set: 'living', look: add(center('armchair'), [-0.05, 0.55, 0]), angle: -1.05, radius: 4.8, lift: 0.16, ...side(0.56, 0.4), minAspect: 1.15 };
      case 'light': return { set: 'car', look: add(center('peugeot'), [0, 0.7, 0]), angle: 1.02, radius: 12.5, lift: 0.08, fov: 22, ...side(0.4, 0.4), minAspect: 1.1 };
      case 'paint': return mobile
        ? { set: 'car', look: add(center('peugeot'), [0, 0.7, 0]), angle: 1.78, radius: 7, lift: 0.1, fov: 34, sx: 0, sy: 0.4, minAspect: 1.2 }
        : { set: 'car', look: add(center('peugeot'), [0.2, 0.72, 0]), angle: 1.78, radius: 10.5, lift: 0.1, fov: 34, ...side(-0.44, 0.4), minAspect: 1.35 };
      case 'web': return mobile
        ? { set: 'studio', look: [33.92, 0.09, 0.1], angle: -0.3, radius: 1.75, lift: 0.22, fov: 24, sx: 0, sy: 0.4, minAspect: 1 }
        : { set: 'studio', look: [33.86, 0.09, 0.12], angle: -0.3, radius: 1.9, lift: 0.22, fov: 24, ...side(-0.42, 0.4), minAspect: 1.0 };
      case 'macro': return { set: 'studio', look: add(center('canon'), [mobile ? 0.15 : 0.08, 0.06, 0]), angle: -0.55, radius: mobile ? 1.45 : 1.3, lift: 0.12, fov: 20, ...side(-0.36, 0.4), minAspect: 0.9 };
      case 'kitchen': return { set: 'kitchen', look: [48, 0.9, 0.05], angle: 0.28, radius: 4.5, lift: 0.12, ...side(0.42, 0.4), minAspect: 1.3 };
      case 'reality': return { set: 'kitchen', look: [48, 0.95, 0.05], angle: -0.25, radius: 6.5, lift: 0.3, veil: 0.9 };
      case 'everywhere': return { set: 'street', look: add(center('vespa'), [0, 0.66, 0]), angle: 0.95, radius: 6.4, lift: 0.06, ...side(-0.4, 0.4), minAspect: 0.8 };
      case 'lineage': return { set: 'street', look: add(center('vespa'), [0, 0.66, 0]), angle: -0.4, radius: 6.2, lift: 0.08, fov: 26, ...side(0.36, 0.42), minAspect: 0.7 };
      default: return { set: 'living', look: [0, 0.7, 0], angle: 0.3, radius: 9, lift: 0.1 };
    }
  }
  function goal() {
    const aspect = Math.max(0.2, canvas.clientWidth / Math.max(1, canvas.clientHeight));
    const mobile = narrow.matches;
    const y = scrollY;
    let i = 0;
    while (i < anchors.length - 2 && y >= anchors[i + 1]) i++;
    const next = chapters[Math.min(i + 1, chapters.length - 1)];
    const a = framed(shot(chapters[i].dataset.cam, mobile), aspect);
    const b = framed(shot(next.dataset.cam, mobile), aspect);
    const span = Math.max(1, anchors[i + 1] - anchors[i]);
    const raw = Math.min(1, Math.max(0, (y - anchors[i]) / span));
    // Hold each framing while it is read, travel in between; reduced motion cuts.
    const t = reduced.matches ? (raw < 0.5 ? 0 : 1) : smooth(0.14, 0.86, raw);
    const travel = a.set !== b.set;
    // Between two sets the camera cranes up and back until both are in the shot, then
    // comes down on the next one: the street is seen, never an empty frame.
    const arc = travel && !reduced.matches ? Math.sin(Math.PI * t) : 0;
    const gap = Math.hypot(a.target[0] - b.target[0], a.target[2] - b.target[2]);
    const veilA = a.veil, veilB = b.veil;
    return {
      target: a.target.map((v, k) => lerp(v, b.target[k], t)),
      angle: lerp(a.angle, b.angle, t),
      radius: lerp(a.radius, b.radius, t) + arc * gap * 1.2,
      height: lerp(a.height, b.height, t) + arc * gap * 0.34,
      fov: lerp(a.fov, b.fov, t) + arc * 6,
      // The veil rises before the next text and falls after the previous one.
      veil: lerp(veilA, veilB, reduced.matches ? t : veilB > veilA ? smooth(0.05, 0.5, raw) : smooth(0.5, 0.95, raw)),
      set: t < 0.5 ? a.set : b.set,
      nextSet: b.set,
      // Only the set in view is in the world, plus the next one once the camera leaves:
      // it rises out of the distance instead of waiting in the back of every shot.
      shown: travel && t > 0.18 && t < 0.82 ? [a.set, b.set] : [t < 0.5 ? a.set : b.set],
      side: (t < 0.5 ? chapters[i] : next).dataset.side || 'left',
    };
  }

  /* ---------- plates: the HDRI behind the canvas, panned with the camera ---------- */
  function placeOf(setId) { return setId === 'car' ? carPlace : SET[setId].place; }
  function showPlace(setId) {
    const key = placeOf(setId);
    const intensity = (setId !== 'car' && SET[setId].intensity) || PLACES[key].intensity;
    if (key + intensity === placeNow) return;
    placeNow = key + intensity;
    const place = PLACES[key];
    viewer.loadEnvironment(place.ibl, intensity).catch(() => {});
    // crossfade: the back plate takes the new image, then comes to the front
    plateFront = 1 - plateFront;
    plates[plateFront].style.backgroundImage = `url("${place.plate}")`;
    plates[plateFront].classList.add('is-front');
    plates[1 - plateFront].classList.remove('is-front');
    if (placeLabel) placeLabel.textContent = place.name;
  }
  function panPlate(c) {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    // Equirectangular plate at half the true focal length across (a long lens, soft and
    // slow) and close to the true one down, so its horizon sits where the camera's is.
    const f = (h / 2) / Math.tan(c.fov * Math.PI / 360);
    const W = 0.5 * 2 * Math.PI * f, H = 0.9 * Math.PI * f;
    const yaw = SET[c.set].plateYaw;
    const x = w / 2 + (c.angle / (2 * Math.PI) - yaw) * W;
    const pitch = Math.atan2(c.height - c.target[1], c.radius);
    const y = h / 2 - 0.9 * f * Math.tan(pitch) - H / 2;
    const css = `${W.toFixed(0)}px ${H.toFixed(0)}px|${x.toFixed(1)}px ${y.toFixed(1)}px`;
    if (css === lastPlateCss) return;
    lastPlateCss = css;
    world.style.setProperty('--plate-size', `${W.toFixed(0)}px ${H.toFixed(0)}px`);
    world.style.setProperty('--plate-pos', `${x.toFixed(1)}px ${y.toFixed(1)}px`);
  }

  /* ---------- render loop: ease toward the scroll goal ---------- */
  // The loop runs only while the journey is on screen and the tab is visible.
  let running = false, journeyInView = true;
  function resume() {
    if (!running || frameHandle || document.hidden || !journeyInView) return;
    lastTime = 0;
    frameHandle = requestAnimationFrame(tick);
  }
  function pause() { if (frameHandle) cancelAnimationFrame(frameHandle); frameHandle = 0; }
  document.addEventListener('visibilitychange', () => (document.hidden ? pause() : resume()));
  if ('IntersectionObserver' in window) {
    const inView = new Set();
    const journey = new IntersectionObserver(entries => {
      entries.forEach(entry => (entry.isIntersecting ? inView.add(entry.target) : inView.delete(entry.target)));
      journeyInView = inView.size > 0;
      journeyInView ? resume() : pause();
    });
    chapters.forEach(chapter => journey.observe(chapter));
  }
  function tick(now) {
    frameHandle = requestAnimationFrame(tick);
    const g = goal();
    if (!cam) cam = JSON.parse(JSON.stringify(g));
    const k = reduced.matches ? 1 : 1 - Math.pow(0.002, Math.min(0.05, (now - lastTime || 16) / 1000));
    lastTime = now;
    for (let a = 0; a < 3; a++) cam.target[a] += (g.target[a] - cam.target[a]) * k;
    cam.angle += (g.angle - cam.angle) * k;
    cam.radius += (g.radius - cam.radius) * k;
    cam.height += (g.height - cam.height) * k;
    cam.fov += (g.fov - cam.fov) * k;
    cam.veil += (g.veil - cam.veil) * k;
    cam.set = g.set;
    if (finePointer.matches && !reduced.matches) {
      smoothX += (pointerX - smoothX) * 0.05; smoothY += (pointerY - smoothY) * 0.05;
    } else { smoothX = smoothY = 0; }

    ensureSet(g.set); ensureSet(g.nextSet);
    showSets(g.shown);
    showPlace(g.set);
    world.style.setProperty('--veil', cam.veil.toFixed(3));
    if (world.dataset.side !== g.side) world.dataset.side = g.side;
    const pose = {
      target: cam.target,
      angle: cam.angle + smoothX * 0.06,
      radius: cam.radius,
      height: cam.height - smoothY * 0.04 * cam.radius,
      fov: cam.fov,
    };
    // Draw only when the camera moved: the renderer parks while you read (onDemand).
    const key = [pose.target[0], pose.target[1], pose.target[2], pose.angle, pose.radius, pose.height, pose.fov].map(v => v.toFixed(4)).join();
    if (cam.veil < 0.995 && key !== lastPose) { lastPose = key; viewer.setCameraOrbit(pose); }
    panPlate({ ...pose, set: g.set });

    frames++;
    if (now - fpsClock > 600) {
      if (hud.fps) hud.fps.textContent = String(Math.round(frames * 1000 / (now - fpsClock)));
      if (hud.angle) hud.angle.textContent = (((cam.angle % 6.2832) + 6.2832) % 6.2832).toFixed(2);
      if (hud.radius) hud.radius.textContent = cam.radius.toFixed(1);
      frames = 0; fpsClock = now;
    }
  }

  /* ---------- sets load one after another, the next one ahead of the camera ---------- */
  let queue = Promise.resolve(), shownKey = '';
  const scenes = new Map();
  // A set out of view drops 400 m below the street: culled, and never in the back of a shot.
  function placeSet(id, visible) {
    const scene = scenes.get(id);
    if (!scene) return;
    scene.models.forEach(model => {
      if (!model._home) model._home = model.position.slice();
      const p = model._home;
      model.setTransform({ position: visible ? p : [p[0], p[1] - 400, p[2]] });
    });
  }
  function showSets(ids, force) {
    const key = ids.join(',');
    if (key === shownKey && !force) return;
    shownKey = key;
    scenes.forEach((_, id) => placeSet(id, ids.includes(id)));
  }
  function ensureSet(id) {
    if (!id || loaded.has(id) || !viewer) return loaded.get(id);
    const set = SET[id];
    const job = queue = queue.then(() => new Promise(resolve => {
      const scene = viewer.loadScene({
        camera: cam ? { target: cam.target, angle: cam.angle, radius: cam.radius, height: cam.height } : undefined,
        models: set.models.map((m, n) => ({ id: m.id || `${set.id}-shadow-${n}`, src: m.src, position: m.position, rotation: m.rotation, scale: m.scale, bytes: m.bytes, role: m.role })),
      }, {
        when: 'immediate',
        // The budget counts what is already in the world. Sets far from the camera are
        // culled, so the street holds more than one screen would: the car is 135 k.
        budget: narrow.matches ? { bytes: 26e6, triangles: 480000 } : { bytes: 40e6, triangles: 760000 },
        onProgress: event => {
          if (event.type === 'model') { scenes.set(id, scene); placeSet(id, shownKey.split(',').includes(id) || !cam); }
          if (event.type === 'complete') resolve(scene);
        },
      });
      scenes.set(id, scene);
      scene.complete.then(() => resolve(scene), () => resolve(scene));
    }));
    loaded.set(id, job);
    return job;
  }

  /* ---------- relight: the car's place, from the page ---------- */
  function wireRelight() {
    presets.forEach(button => {
      button.disabled = false;
      button.addEventListener('click', async () => {
        const key = button.dataset.environment;
        if (!PLACES[key]) return;
        const request = (wireRelight.generation = (wireRelight.generation || 0) + 1);
        relightStatus.textContent = `Loading ${button.textContent}…`;
        carPlace = key;
        presets.forEach(preset => preset.setAttribute('aria-pressed', String(preset === button)));
        if (cam && cam.set === 'car') showPlace('car');
        try {
          const response = await fetch(button.dataset.ibl, { cache: 'force-cache' });
          if (!response.ok) throw new Error(`HTTP ${response.status}`);
          if (request === wireRelight.generation) relightStatus.textContent = `${button.textContent}: the car is lit by this place now.`;
        } catch (reason) {
          if (request === wireRelight.generation) relightStatus.textContent = `Lighting could not load. ${reason.message}`;
        }
      });
    });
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

  async function start() {
    if (!hasWebGL2() || typeof SceneView === 'undefined') return fallback();
    try {
      viewer = await SceneView.create(canvas, {
        transparent: true, fov: FOV, autoRotate: false,
        iblUrl: PLACES.loft.ibl, iblIntensity: PLACES.loft.intensity,
        lightIntensity: 40000, renderMode: 'onDemand', initTimeoutMs: 20000,
      });
      viewer.setOrbitLimits({ minRadius: 0.05, maxRadius: 600, minHeight: null, maxHeight: null });
      placeNow = 'loft' + PLACES.loft.intensity;
      plates[0].style.backgroundImage = `url("${PLACES.loft.plate}")`;
      measure();
      cam = null;
      const first = goal();
      viewer.setCameraOrbit({ target: first.target, angle: first.angle, radius: first.radius, height: first.height, fov: first.fov });
      const home = await ensureSet(first.set);
      const primary = home && home.primary ? await home.primary.catch(() => null) : null;
      if (!primary) throw new Error('The first set could not load.');
      await viewer.whenReady();
      world.classList.add('is-live');
      root.classList.add('world-ready');
      wireRelight();
      running = true;
      resume();
      // The rest of the street, in scroll order, once the first set is on screen.
      if (!narrow.matches) SETS.forEach(set => ensureSet(set.id));
      // Warm the HTTP cache with every place's light, so a change of place never waits.
      Object.values(PLACES).forEach(place => fetch(place.ibl, { cache: 'force-cache' }).catch(() => {}));
      window.__world = { viewer, get cam() { return cam; }, get anchors() { return anchors; }, shot, goal, loaded };
      canvas.addEventListener('webglcontextlost', event => { event.preventDefault(); fallback(new Error('WebGL context lost')); });
      // Into the back/forward cache, the viewer stays alive: going back shows the scene again.
      window.addEventListener('pagehide', event => {
        pause();
        if (event.persisted) return;
        running = false;
        viewer.dispose();
      });
      window.addEventListener('pageshow', event => { if (event.persisted) resume(); });
    } catch (reason) { fallback(reason); }
  }

  /* ---------- wiring ---------- */
  addEventListener('resize', measure, { passive: true });
  addEventListener('load', measure);
  addEventListener('pointermove', event => {
    pointerX = event.clientX / innerWidth * 2 - 1;
    pointerY = event.clientY / innerHeight * 2 - 1;
  }, { passive: true });
  if ('ResizeObserver' in window) new ResizeObserver(measure).observe(body);
  measure();
  start();
})();
