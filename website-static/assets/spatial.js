/* One scene implementation shared by Home and the unified Playground. */
(async () => {
  const stage = document.querySelector('[data-viewer]');
  if (!stage) return;
  const canvas = stage.querySelector('canvas');
  const status = stage.querySelector('.stage-status');
  const error = stage.querySelector('.scene-error');
  const motion = stage.querySelector('[data-action="motion"]');
  const clipChoice = document.getElementById('clip-choice');
  const modelChoice = document.getElementById('model-choice');
  const heroModelBtns = [...stage.querySelectorAll('[data-hero-src]')].filter(el => el.dataset && el.dataset.heroSrc);
  const stageTitle = stage.querySelector('.stage-title');
  const presets = [...stage.querySelectorAll('[data-environment][data-ibl]')];
  const relightStatus = stage.querySelector('.relight-status');
  const credit = stage.querySelector('[data-model-credit]');
  const defaultCredit = { text: credit.textContent, href: credit.href };
  const dragonURL = '/web-demo/models/animated_dragon.glb';
  // The playground opens on the 1.6 MB phoenix: with the 8 MB dragon, the page weighed 12.5 MB at load.
  const defaultURL = stage.dataset.viewer === 'playground' ? '/web-demo/models/phoenix_bird.glb' : dragonURL;
  // Animated samples are framed on every pose they reach, baked by tools/generate-hero-bounds.mjs.
  const envelopes = {
    [dragonURL]: '/assets/dragon-bounds.json',
    '/web-demo/models/phoenix_bird.glb': '/assets/phoenix-bounds.json',
    '/web-demo/models/perseverance_rover.glb': '/assets/rover-bounds.json'
  };
  const envelopeCache = new Map();
  // Models read too dark on the playground's neutral studio: a brighter IBL there only.
  const IBL_INTENSITY = stage.dataset.viewer === 'playground' ? 46000 : 32000;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  let viewer, bounds, currentURL = defaultURL, clip = 0, paused = reduced.matches, objectURL, disposed = false, generation = 0;
  let resizeObserver, preparedURL, environmentGeneration = 0, pendingURL, sceneLoaded = false, fittedOrbit, fittedLimits, hasFittedOnce = false, userHasInteracted = false, lastBaseRadius = 0;
  const sceneCode = document.getElementById('playground-code');
  // The snippets in playground.html are the templates: CI compiles them as a reader pastes them.
  const kotlinCode = document.getElementById('playground-kotlin');
  const kotlinTemplate = kotlinCode?.textContent;
  const kotlinLitTemplate = document.getElementById('playground-kotlin-lit')?.textContent;
  function updateSceneCode() {
    if (!sceneCode || !sceneLoaded) return;
    const preset = presets.find(button => button.dataset.environment === stage.dataset.environment);
    const ibl = 'https://sceneview.dev' + preset.dataset.ibl;
    const wall = preset.dataset.backdrop || (stage.dataset.environment === 'circuit' && '#060A16');
    const source = currentURL.startsWith('blob:') ? 'URL.createObjectURL(file)' : JSON.stringify(currentURL);
    const converted = /\.(?:3mf|gltf)(?:[?#]|$)/i.test(currentURL) || currentURL.startsWith('blob:');
    if (kotlinCode) kotlinCode.textContent = (preset.dataset.environment === 'neutral' ? kotlinTemplate : kotlinLitTemplate)
      .replace('https://sceneview.dev/environments/neutral_ibl.ktx', ibl)
      .replace('Color.Transparent', wall ? `Color(0xFF${wall.slice(1)})` : 'Color.Transparent')
      .replace('autoAnimate = true', `autoAnimate = ${!paused}`)
      .replace(/val url = "https:[^"]*"/, () => converted
        ? '// Save the exported GLB in app/src/main/assets/models/.\n        val url = "models/model.glb"'
        : 'val url = ' + source.replaceAll('$', '\\$'));
    const round = value => Number(value.toFixed(3));
    const orbit = fittedOrbit;
    sceneCode.textContent = `// The two scripts to load first: sceneview.dev/docs/quickstart-web
${converted ? '// Export this file as GLB, then replace converted-model.glb with its URL.\n' : ''}const viewer = await SceneView.create("canvas", {
  autoRotate: ${!paused}, transparent: true, fov: 32,
  iblUrl: "${ibl}",${wall ? `\n  backgroundColor: [${rgba(wall).map(round).join(', ')}],` : ''}
  iblIntensity: ${IBL_INTENSITY}, lightIntensity: 90000
});
await viewer.loadModel(${converted ? '"converted-model.glb"' : source});${orbit ? `
viewer.setCameraOrbit({ angle: ${round(orbit.angle ?? 0.55)}, height: ${round(orbit.height)}, radius: ${round(orbit.radius)}, target: [${orbit.target.map(round).join(', ')}] });` : ''}`;
  }
  const poster = stage.querySelector('.scene-poster');
  const modelOptions = modelChoice ? [...modelChoice.options] : [];
  // Each sample's poster is the scene's first frame on a transparent background, rendered with the page's own framing
  // at the aspect where that framing turns from width to height: shown whole where the canvas draws, it hands over to
  // the scene without a jump or a crop, in either theme.
  const posters = Object.fromEntries(['phoenix', 'dragon', 'rover', 'dji', 'vespa', 'canon', 'triceratops']
    .map(name => [name, `/assets/posters/playground-${name}.webp`]));
  // The drone's fit turns at 2.9, far wider than any stage, and the narrower the stage the further back its camera
  // stands than in that frame: a stage up to square (a phone) and one up to 1.7 (a phone on its side, a narrow window)
  // get renders of their own, at 1 and 1.4, each shown whole and scaled by width as the fit is.
  const narrowPosters = {dji: [[1, '/assets/posters/playground-dji-square.webp'], [1.7, '/assets/posters/playground-dji-mid.webp']]};
  const scenePosters = new Set(Object.keys(posters));
  const stageAspect = () => { const box = stage.querySelector('.scene-viewport')?.getBoundingClientRect?.(); return box?.height ? box.width / box.height : 2; };
  const posterFor = value => { const aspect = stageAspect(); return narrowPosters[value]?.find(([limit]) => aspect <= limit)?.[1] || posters[value]; };
  const syncPoster = () => { const src = modelChoice && posterFor(modelChoice.value); if (modelChoice?.value) stage.dataset.model = modelChoice.value; if (poster && src && !String(poster.src || '').endsWith(src)) { poster.src = src; poster.classList.toggle('is-scene-frame', scenePosters.has(modelChoice.value)); } };
  syncPoster();
  // A phone turned before the tap, or a window resized while a model loads, changes the stage's aspect under the poster.
  window.addEventListener?.('resize', () => { if (!sceneLoaded) syncPoster(); });
  const params = new URLSearchParams(location.search);
  const sharedURL = params.get('url') || params.get('model') || params.get('src');
  document.getElementById('model-search')?.addEventListener('input', event => {
    const term = event.target.value.trim().toLowerCase();
    const selected = modelChoice.value, selectedOption = modelChoice.selectedOptions[0];
    const matches = modelOptions.filter(option => option.textContent.toLowerCase().includes(term));
    const visible = modelOptions.filter(option => option.value === selected || matches.includes(option));
    if (selectedOption && !visible.includes(selectedOption)) visible.unshift(selectedOption);
    modelChoice.replaceChildren(...visible);
    modelChoice.value = selected;
    const result = document.getElementById('model-search-status');
    if (result) result.textContent = `${matches.length} matching ${matches.length === 1 ? 'sample' : 'samples'}. The current model stays selected.`;
  });
  // The credit names the selected sample as soon as it is picked: under its poster while the scene loads, and before
  // the first tap on a phone, it never names the previous model (whose shorter line also changed the stage height).
  const creditSample = sample => {
    credit.hidden = false;
    credit.textContent = `${sample.textContent} · ${sample.dataset.author} · ${sample.dataset.license.replaceAll('-', ' ')}`;
    credit.href = sample.dataset.source;
  };
  // A sample the browser restored before the script ran is the one to load, under its own credit: the poster already
  // shows it. A shared model link (?url=) still wins.
  const restored = modelChoice?.selectedOptions[0];
  if (!sharedURL && restored && !restored.defaultSelected && restored.dataset?.src) {
    pendingURL = restored.dataset.src;
    if (restored.dataset.author) creditSample(restored);
  }
  modelChoice?.addEventListener('change', () => {
    const option = modelChoice.selectedOptions[0];
    pendingURL = option?.dataset.src;
    if (option?.value) stage.dataset.model = option.value;
    if (poster && posters[option?.value]) {poster.src = posterFor(option.value); poster.classList.toggle('is-scene-frame', scenePosters.has(option.value)); poster.alt = `${option.textContent}, selected sample model`;}
    if (option?.dataset.author) creditSample(option);
    if (viewer && pendingURL) load(pendingURL);
  });
  paused ||= params.get('rotate') === 'false' || params.get('autorotate') === 'false';
  stage.querySelector('[data-action="retry"]').addEventListener('click', () => location.reload());
  function message(text) { status.textContent = text; }
  function fail(reason) {
    sceneLoaded = false; stage.classList.remove('is-ready'); delete stage.dataset.loaded; message(''); error.hidden = false;
    if (sceneCode) sceneCode.textContent = 'The scene did not load. Choose a sample or retry to show its code.';
    if (clipChoice) { clipChoice.replaceChildren(new Option('No model loaded')); clipChoice.disabled = true; }
    error.querySelector('.error-detail').textContent = reason?.message || 'The scene could not load. Check WebGL2 support and the model URL.';
  }
  function fit(reset = false, options = {}) {
    if (!viewer || !bounds || !(canvas.clientWidth > 0) || !(canvas.clientHeight > 0)) return;
    const resetAngle = options === true || Boolean(options?.resetAngle);
    const isHero = stage.dataset.viewer === 'hero';
    const isDragon = new URL(currentURL, location.origin).pathname === dragonURL && new URL(currentURL, location.origin).origin === location.origin;
    const orbit = SVHeroFit.fit(bounds, canvas.clientWidth / canvas.clientHeight);
    // The envelope of a flying model is mostly air: measured over every clip, the dragon and the phoenix stay
    // inside the lens this close. Any other model, and any file a visitor opens, keeps the full envelope.
    const modelPath = new URL(currentURL, location.origin).origin === location.origin ? new URL(currentURL, location.origin).pathname : '';
    const closeUp = { [dragonURL]: 0.86, '/web-demo/models/phoenix_bird.glb': 0.78 }[modelPath] ?? 1;
    const baseRadius = isHero ? Math.max(0.5, orbit.radius * (isDragon ? 0.58 : 0.80)) : orbit.radius * closeUp;
    const currentOrbit = typeof viewer.getCameraOrbit === 'function' ? viewer.getCameraOrbit() : null;
    const preserveUser = !resetAngle && (userHasInteracted || (hasFittedOnce && !reset));
    const keepAngle = preserveUser && currentOrbit && Number.isFinite(currentOrbit.angle);
    const zoomRatio = (!reset && !resetAngle && hasFittedOnce && lastBaseRadius > 0 && currentOrbit && Number.isFinite(currentOrbit.radius))
      ? (currentOrbit.radius / lastBaseRadius) : 1;
    fittedLimits = { minHeight: orbit.height, maxHeight: orbit.height, minRadius: isHero ? baseRadius * 0.5 : baseRadius * 0.45, maxRadius: isHero ? baseRadius * 1.45 : baseRadius * 2.5 };
    const nextRadius = Math.max(fittedLimits.minRadius, Math.min(fittedLimits.maxRadius, baseRadius * zoomRatio));
    const angle = keepAngle ? currentOrbit.angle : (reset || resetAngle ? 0.55 : (currentOrbit?.angle ?? 0.55));
    fittedOrbit = { ...orbit, radius: nextRadius, angle };
    lastBaseRadius = baseRadius;
    hasFittedOnce = true;
    viewer.setCameraOrbit(fittedOrbit);
    viewer._homeOrbit = { target: orbit.target.slice(), radius: baseRadius, height: orbit.height, angle };
    viewer.setOrbitLimits(fittedLimits);
    updateSceneCode();
  }
  function motionState(explicitToggle = false) {
    if (!viewer) return;
    if (explicitToggle) userHasInteracted = false;
    if (!userHasInteracted || explicitToggle) viewer.setAutoRotate(!paused);
    if (paused) viewer.stopAnimation(); else viewer.playAnimation(clip, true);
    updateSceneCode();
    motion.setAttribute('aria-pressed', String(paused));
    motion.textContent = paused ? 'Resume motion' : 'Pause motion';
  }
  function safeURL(value) {
    const url = new URL(value, location.origin);
    if (url.username || url.password) throw new Error('Use a model URL without embedded credentials.');
    if (!['http:', 'https:', 'blob:'].includes(url.protocol)) throw new Error('Use an HTTP or HTTPS model URL.');
    return url.href;
  }
  const sameOriginPath = url => { const parsed = new URL(url, location.origin); return parsed.origin === location.origin ? parsed.pathname : null; };
  // The few hundred bytes that frame a sample's whole animation, fetched once.
  function envelopeFor(url) {
    const path = envelopes[sameOriginPath(url)];
    if (!path) return null;
    if (!envelopeCache.has(path)) {
      const request = fetch(path).then(response => {
        if (!response.ok) throw new Error('The animation envelope could not load.');
        return response.json();
      });
      request.catch(() => envelopeCache.delete(path));
      envelopeCache.set(path, request);
    }
    return envelopeCache.get(path);
  }
  // Each lighting preset downloads its 2 MB KTX once; going back to it reuses the bytes.
  const lightCache = new Map();
  function lightingURL(path) {
    if (!lightCache.has(path)) {
      const request = fetch(path).then(response => {
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        return response.blob();
      }).then(blob => URL.createObjectURL(blob));
      request.catch(() => lightCache.delete(path));
      lightCache.set(path, request);
    }
    return lightCache.get(path);
  }
  // The first model downloads alongside the renderer instead of after it.
  let early;
  function prefetch(url) {
    try {
      const href = safeURL(url);
      if (sameOriginPath(href) === dragonURL) return;
      early = { href, render: SVModelInput.prepare(href) };
      early.render.catch(() => {});
    } catch { /* load() reports the invalid URL */ }
  }
  function takeEarly(href) {
    const hit = early; early = null;
    if (!hit) return null;
    if (hit.href === href) return hit.render;
    hit.render.then(url => URL.revokeObjectURL(url), () => {});
    return null;
  }
  async function load(url) {
    const request = ++generation;
    sceneLoaded = false;
    try {
      currentURL = safeURL(url);
      if (sceneCode) sceneCode.textContent = 'Loading the selected scene…';
      error.hidden = true; stage.classList.remove('is-ready'); delete stage.dataset.loaded; message('Loading the scene…');
      if (clipChoice) { clipChoice.replaceChildren(new Option('Loading clips…')); clipChoice.disabled = true; }
      const isDragon = sameOriginPath(currentURL) === dragonURL;
      const isDefault = sameOriginPath(currentURL) === defaultURL;
      const envelope = envelopeFor(currentURL);
      viewer.setOrbitLimits({ minHeight: null, maxHeight: null, minRadius: 0.001, maxRadius: 10000 });
      const prepared = takeEarly(currentURL);
      const renderURL = isDragon ? currentURL : await (prepared || SVModelInput.prepare(currentURL));
      if (disposed || request !== generation) { if (renderURL.startsWith('blob:')) URL.revokeObjectURL(renderURL); return; }
      const previous = preparedURL;
      preparedURL = isDragon ? undefined : renderURL;
      try { await viewer.loadModel(renderURL); } finally { if (previous) URL.revokeObjectURL(previous); }
      if (disposed || request !== generation) return;
      const animated = envelope && await envelope;
      if (disposed || request !== generation) return;
      bounds = animated || viewer._assetBox(viewer._asset);
      fit(true);
      const animator = viewer._animator;
      const count = animator?.getAnimationCount() || 0;
      if (clipChoice) {
        clipChoice.replaceChildren();
        for (let i = 0; i < count; i++) clipChoice.add(new Option(`Animation ${i + 1}`, String(i)));
        if (!count) clipChoice.add(new Option('No animation clips', '0'));
        clipChoice.disabled = count === 0;
      }
      clip = 0; motionState();
      const sample = modelChoice && modelOptions.find(option => option.dataset.src && new URL(option.dataset.src, location.origin).href === currentURL);
      const heroSample = heroModelBtns.find(btn => new URL(btn.dataset.heroSrc, location.origin).href === currentURL);
      credit.hidden = !isDefault && !sample?.dataset.author && !heroSample?.dataset.author;
      if (sample?.dataset.author) creditSample(sample);
      else if (heroSample?.dataset.author) {
        credit.textContent = `${heroSample.dataset.label || heroSample.textContent} · ${heroSample.dataset.author} · ${heroSample.dataset.license}`;
        credit.href = heroSample.dataset.source;
      } else if (isDefault) { credit.textContent = defaultCredit.text; credit.href = defaultCredit.href; }
      if (stageTitle) stageTitle.textContent = heroSample?.dataset.title || 'ANIMATED DRAGON';
      heroModelBtns.forEach(btn => btn.setAttribute('aria-pressed', String(btn === heroSample || (isDragon && btn.dataset.heroSrc === dragonURL))));
      canvas.setAttribute('aria-label', `${sample?.textContent || heroSample?.dataset.label || (isDragon ? 'Animated dragon' : 'Your model')} rendered in 3D. Drag horizontally to orbit.`);
      await viewer.whenReady();
      if (disposed || request !== generation) return;
      // The scene turned and played behind the poster while its textures loaded: start it again from the poster's
      // frame (the fitted angle, the clip's first pose), so the handover shows no jump.
      if (!userHasInteracted) fit(true);
      motionState();
      sceneLoaded = true; stage.classList.add('is-ready'); stage.dataset.loaded = 'true';
      message('Scene ready'); updateSceneCode(); viewer.requestRender();
      if (modelChoice) {
        modelChoice.querySelector('[value="custom"]')?.remove();
        if (sample && ![...modelChoice.options].includes(sample)) modelChoice.add(sample);
        if (!sample) modelChoice.add(new Option('Your model', 'custom'));
        modelChoice.value = sample?.value || 'custom';
      }
    } catch (reason) { if (request === generation && !disposed) { fail(reason); console.error('SceneView scene failed', reason); } }
  }
  // Nothing 3D is fetched before the scene is on screen, as on the home page.
  const onScreen = target => new Promise(resolve => {
    if (typeof IntersectionObserver !== 'function') { resolve(); return; }
    const observer = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) { observer.disconnect(); resolve(); }
    });
    observer.observe(target);
  });
  // The two studio presets stand the model in front of the wall color of the SDK's own studio themes.
  function rgba(hex) {
    const match = /^#([\da-f]{6})$/i.exec(hex || '');
    if (!match) return [0, 0, 0, 0];
    const value = parseInt(match[1], 16);
    return [(value >> 16 & 255) / 255, (value >> 8 & 255) / 255, (value & 255) / 255, 1];
  }
  try {
    if (window.SVSceneGate) await SVSceneGate.wait(canvas);
    await onScreen(stage);
    const firstLight = presets[0]?.dataset.ibl || '/environments/neutral_ibl.ktx';
    prefetch(sharedURL || pendingURL || defaultURL);
    const light = lightingURL(firstLight).catch(() => firstLight);
    if (window.SVSceneGate) await SVSceneGate.load();
    viewer = await SceneView.create(canvas, {
      transparent: true, fov: 32, autoRotate: !paused,
      iblUrl: await light, iblIntensity: IBL_INTENSITY,
      lightIntensity: 90000, renderMode: 'onDemand', initTimeoutMs: 20000
    });
    const markUserInteracted = () => { userHasInteracted = true; };
    canvas.addEventListener('mousedown', markUserInteracted, { passive: true });
    canvas.addEventListener('touchstart', markUserInteracted, { passive: true });
    canvas.addEventListener('wheel', markUserInteracted, { passive: true });
    motion?.addEventListener('click', () => { userHasInteracted = false; });
    viewer.setPixelRatio(2);
    await load(sharedURL || pendingURL || defaultURL);
    stage.dataset.relightLoaded = 'neutral';
    presets.forEach(button => {
      button.disabled = false;
      button.addEventListener('click', async () => {
        const request = ++environmentGeneration;
        delete stage.dataset.relightLoaded;
        relightStatus.textContent = `Loading the ${button.textContent} preset…`;
        try {
          const light = await lightingURL(button.dataset.ibl);
          if (disposed || request !== environmentGeneration) return;
          await viewer.loadEnvironment(light, IBL_INTENSITY);
          if (disposed || request !== environmentGeneration) return;
          viewer.setBackgroundColor(...rgba(button.dataset.backdrop));
          stage.dataset.environment = button.dataset.environment;
          stage.dataset.relightLoaded = button.dataset.environment;
          presets.forEach(preset => preset.setAttribute('aria-pressed', String(preset === button)));
          relightStatus.textContent = `The ${button.textContent} preset is ready.`; updateSceneCode();
        } catch (reason) {
          if (!disposed && request === environmentGeneration) {
            stage.dataset.relightLoaded = stage.dataset.environment;
            relightStatus.textContent = `Lighting could not load. ${reason.message}`;
          }
        }
      });
    });
    resizeObserver = new ResizeObserver(() => fit()); resizeObserver.observe(canvas);
    // The page owns scrolling: a plain wheel turn scrolls the page and never reaches the SDK's wheel zoom. Ctrl or ⌘
    // with the wheel over the scene zooms it, and the browser's page zoom sits that turn out; over the stage's buttons
    // and captions the browser keeps it.
    stage.addEventListener('wheel', event => { if ((event.ctrlKey || event.metaKey) && event.target === canvas) event.preventDefault(); else event.stopPropagation(); }, { capture: true, passive: false });
    canvas.addEventListener('webglcontextlost', event => { event.preventDefault(); fail(new Error('The graphics context was lost. Try loading the scene again.')); });
    motion.addEventListener('click', () => { paused = !paused; motionState(); });
    reduced.addEventListener('change', event => { paused = event.matches; motionState(); });
    stage.querySelector('[data-action="reset"]').addEventListener('click', () => { userHasInteracted = false; fit(true, { resetAngle: true }); });
    clipChoice?.addEventListener('change', () => { clip = Number(clipChoice.value); viewer.playAnimation(clip, true); if (paused) { paused = false; motionState(); } updateSceneCode(); });

    heroModelBtns.forEach(button => {
      button.disabled = false;
      button.addEventListener('click', () => load(button.dataset.heroSrc));
    });
    const input = document.getElementById('model-url');
    const submit = document.getElementById('load-model');
    if (input && submit) {
      const refresh = () => { submit.disabled = !input.value.trim(); };
      input.addEventListener('input', refresh);
      refresh();
      input.form.addEventListener('submit', event => {
        event.preventDefault();
        if (submit.disabled) return;
        try {
          const url = safeURL(input.value);
          if (/\.splat$/i.test(new URL(url).pathname)) {
            location.assign('/view.html?url=' + encodeURIComponent(url));
          } else load(url);
        } catch (reason) { fail(reason); }
      });
    }
    const openFile = file => {
      if (!file) return;
      if (!/\.(glb|3mf)$/i.test(file.name)) { fail(new Error('Choose a local GLB or 3MF file. Use a URL for glTF with external resources.')); return; }
      if (objectURL) URL.revokeObjectURL(objectURL);
      objectURL = URL.createObjectURL(file); load(objectURL);
    };
    document.getElementById('model-file')?.addEventListener('change', event => openFile(event.target.files[0]));
    if (stage.dataset.viewer === 'playground') {
      stage.addEventListener('dragover', event => event.preventDefault());
      stage.addEventListener('drop', event => { event.preventDefault(); openFile(event.dataTransfer.files[0]); });
    }
    document.getElementById('share-scene')?.addEventListener('click', async () => {
      const output = document.getElementById('share-status');
      if (currentURL.startsWith('blob:')) { output.textContent = 'Local files cannot be shared by link. Host the file and load its URL first.'; return; }
      const url = new URL('/playground.html', location.origin); url.searchParams.set('url', currentURL);
      try { await navigator.clipboard.writeText(url.href); output.textContent = 'Scene link copied.'; } catch { output.textContent = url.href; }
    });
    for (const id of ['model-url','model-file','share-scene']) {
      const control = document.getElementById(id); if (control) control.disabled = false;
    }
    motion.disabled = false;
    stage.querySelector('[data-action="reset"]').disabled = false;
    const activationNote = document.getElementById('model-activation-note');
    if (activationNote) activationNote.hidden = true;
    // Gesture words only once the scene answers, in the device's own vocabulary.
    const coarse = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;
    const hint = stage.querySelector('[data-gesture-hint]');
    if (hint) hint.textContent = coarse ? 'Drag to orbit · pinch to zoom' : 'Drag to orbit · Ctrl + scroll to zoom';
    const dropNote = document.getElementById('drop-note');
    if (dropNote) dropNote.hidden = coarse;
    // Read-only seam for reproducible browser QA; no runtime dependency on it.
    window.__spatial = { viewer, get bounds() { return bounds; }, fit, load };
    const onPageHide = event => {
      if (disposed) return;
      if (event?.persisted) {
        if (!paused) { viewer.setAutoRotate(false); viewer.stopAnimation(); }
        return;
      }
      window.removeEventListener?.('pagehide', onPageHide);
      window.removeEventListener?.('pageshow', onPageShow);
      disposed = true; resizeObserver?.disconnect();
      if (preparedURL) URL.revokeObjectURL(preparedURL);
      if (objectURL) URL.revokeObjectURL(objectURL);
      lightCache.forEach(request => request.then(url => URL.revokeObjectURL(url), () => {}));
      viewer.dispose();
    };
    const onPageShow = event => {
      if (!event?.persisted || disposed) return;
      fit();
      motionState();
      viewer.requestRender();
    };
    window.addEventListener('pagehide', onPageHide);
    window.addEventListener('pageshow', onPageShow);
  } catch (reason) { fail(reason); console.error('SceneView initialization failed', reason); }
})();
