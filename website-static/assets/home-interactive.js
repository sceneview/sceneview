/* Home page interactive studio controls (Hero Stage, Relight, AR Compare, 3D Scans, MCP Picker, Comparison). */
(() => {
  const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');

  /* 1. Copy helper for dynamically inserted or data-copy-text controls not covered by v2.js */
  function attachCopyFeedback(button, getText) {
    if (!button || button.dataset.copyBound === '1') return;
    button.dataset.copyBound = '1';
    button.addEventListener('click', async () => {
      const text = typeof getText === 'function' ? getText() : (button.dataset.copyText || '');
      if (!text) return;
      const original = button.textContent;
      try {
        await navigator.clipboard.writeText(text);
        if (button.querySelector('svg')) {
          button.classList.add('is-copied');
          setTimeout(() => button.classList.remove('is-copied'), 1400);
        } else {
          button.textContent = 'Copied';
          setTimeout(() => { button.textContent = original; }, 1400);
        }
      } catch {
        if (!button.querySelector('svg')) button.textContent = 'Select text';
      }
    });
  }

  /* 2. Hero 3D Cube mouse parallax & scroll-reactive depth */
  const hero = document.querySelector('.hero-v5');
  if (hero && !reducedMotion.matches) {
    let raf = 0;
    let targetX = 50, targetY = 42, rotX = 0, rotY = 0, scrollP = 0;
    const apply = () => {
      raf = 0;
      hero.style.setProperty('--mx', `${targetX.toFixed(1)}%`);
      hero.style.setProperty('--my', `${targetY.toFixed(1)}%`);
      hero.style.setProperty('--rx', `${rotX.toFixed(2)}deg`);
      hero.style.setProperty('--ry', `${rotY.toFixed(2)}deg`);
      hero.style.setProperty('--scroll-p', scrollP.toFixed(3));
    };
    const updateScroll = () => {
      const h = Math.max(hero.offsetHeight || 720, 480);
      scrollP = Math.min(1, Math.max(0, window.scrollY / h));
      if (!raf) raf = requestAnimationFrame(apply);
    };
    window.addEventListener('scroll', updateScroll, {passive: true});
    hero.addEventListener('pointermove', event => {
      if (event.pointerType === 'touch') return;
      const rect = hero.getBoundingClientRect();
      if (!rect.width || !rect.height) return;
      const nx = (event.clientX - rect.left) / rect.width - 0.5;
      const ny = (event.clientY - rect.top) / rect.height - 0.5;
      targetX = 50 + nx * 24;
      targetY = 42 + ny * 18;
      rotX = nx * 4.5;
      rotY = -ny * 3.5;
      if (!raf) raf = requestAnimationFrame(apply);
    }, {passive: true});
    hero.addEventListener('pointerleave', () => {
      targetX = 50; targetY = 42; rotX = 0; rotY = 0;
      if (!raf) raf = requestAnimationFrame(apply);
    }, {passive: true});
    window.addEventListener('pagehide', () => window.removeEventListener('scroll', updateScroll), {once: true});
    updateScroll();
  }

  /* 3. Resolve {{SCENEVIEW_VERSION}} in hero install tabs on local dev and wire quick install tabs */
  (async () => {
    const tokens = [...document.querySelectorAll('[data-version-text]')];
    const unresolved = tokens.some(el => el.textContent.includes('{{SCENEVIEW_VERSION}}'));
    if (unresolved) {
      try {
        const res = await fetch('/version.json');
        if (res.ok) {
          const {version} = await res.json();
          if (/^\d+\.\d+\.\d+(?:[-+][\w.-]+)?$/.test(version)) {
            tokens.forEach(el => { el.textContent = el.textContent.replaceAll('{{SCENEVIEW_VERSION}}', version); });
            document.querySelectorAll('[data-copy-text]').forEach(btn => {
              if (btn.dataset.copyText?.includes('{{SCENEVIEW_VERSION}}')) {
                btn.dataset.copyText = btn.dataset.copyText.replaceAll('{{SCENEVIEW_VERSION}}', version);
              }
            });
          }
        }
      } catch { /* Static build replaces tokens via prepare-site.py */ }
    }
    document.querySelectorAll('[data-eol-text]').forEach(el => {
      if (el.textContent.includes('{{SCENEVIEW_EOL_VERSION}}')) {
        el.textContent = el.textContent.replaceAll('{{SCENEVIEW_EOL_VERSION}}', '4.68.0');
      }
    });
  })();

  const installTabs = document.querySelector('[data-hero-install]');
  if (installTabs) {
    const tabs = [...installTabs.querySelectorAll('[role=tab]')];
    const startLink = document.querySelector('[data-hero-quickstart]');
    const startLabel = document.querySelector('[data-hero-quickstart-label]');
    const selectTab = (tab, focus) => {
      tabs.forEach(t => {
        const on = t === tab;
        t.setAttribute('aria-selected', String(on));
        t.tabIndex = on ? 0 : -1;
        const panel = document.getElementById(t.getAttribute('aria-controls'));
        if (panel) panel.hidden = !on;
      });
      if (startLink && tab.dataset.href) startLink.href = tab.dataset.href;
      if (startLabel && tab.dataset.label) startLabel.textContent = `${tab.dataset.label} quickstart`;
      if (focus) tab.focus();
    };
    tabs.forEach((tab, idx) => {
      tab.addEventListener('click', () => selectTab(tab, false));
      tab.addEventListener('keydown', event => {
        const next = {ArrowRight: idx + 1, ArrowLeft: idx - 1}[event.key];
        if (next !== undefined) {
          event.preventDefault();
          selectTab(tabs[(next + tabs.length) % tabs.length], true);
        }
      });
    });
  }

  /* 4. Hero Showcase Stage (AR Dragon / Studio Cube + Sound + Studio Relight + Wireframe) */
  const stageShell = document.getElementById('hero-stage-shell');
  if (stageShell) {
    const modeTabs = [...stageShell.querySelectorAll('[data-hero-mode] [role=tab]')];
    const video = document.getElementById('dragon-hero-video');
    const cubeVideo = document.getElementById('cube-hero-video');
    const soundBtn = document.getElementById('dragon-sound-btn');
    const hudLabel = stageShell.querySelector('[data-hero-hud-label]');
    const wireBtn = stageShell.querySelector('[data-relight-wireframe]');
    const playBtn = stageShell.querySelector('[data-relight-play]');
    const moodButtons = [...stageShell.querySelectorAll('[data-mood]')];
    const envEl = stageShell.querySelector('[data-relight-env]');
    const lightEl = stageShell.querySelector('[data-relight-light]');
    const qualityEl = stageShell.querySelector('[data-relight-quality]');
    const wireComment = stageShell.querySelector('[data-relight-wire]');
    const copyBtn = stageShell.querySelector('[data-relight-copy]');

    const moodConfig = {
      neutral: {label: 'Studio Neutral', env: '"environments/studio_neutral.hdr"', light: 'intensity = 90_000f', quality: 'Default'},
      golden:  {label: 'Golden Hour',    env: '"environments/golden_hour.hdr"',    light: 'intensity = 115_000f, color = Color(0xFFFFD8A6)', quality: 'High'},
      neon:    {label: 'Cyber Neon',     env: '"environments/cyber_neon.hdr"',     light: 'intensity = 82_000f, color = Color(0xFF38BDF8)',  quality: 'Ultra'},
      gallery: {label: 'Gallery Spot',   env: '"environments/gallery_spot.hdr"',   light: 'intensity = 105_000f', quality: 'High'}
    };

    let currentMode = 'dragon';
    let currentMood = 'neutral';
    let wireframe = false;
    let playing = !reducedMotion.matches;

    function syncHudAndCode() {
      const cfg = moodConfig[currentMood] || moodConfig.neutral;
      const engineLabel = currentMode === 'cube'
        ? 'SceneView 3D Cube'
        : currentMode === 'circuit'
          ? 'Night Circuit Rain'
          : 'ARCore + Filament';
      if (hudLabel) hudLabel.textContent = `${engineLabel} · ${cfg.label}${wireframe ? ' · Wireframe' : ''}`;
      if (envEl) envEl.textContent = cfg.env;
      if (lightEl) lightEl.textContent = cfg.light;
      if (qualityEl) qualityEl.textContent = cfg.quality;
      if (wireComment) wireComment.hidden = !wireframe;
      if (copyBtn) {
        const nodeLine = currentMode === 'cube'
          ? `ModelNode(modelInstance = sceneviewCube, autoRotate = ${playing})${wireframe ? ' // PrimitiveType.LINES' : ''}`
          : currentMode === 'circuit'
            ? `ModelNode(modelInstance = nightCircuit, autoRotate = ${playing})${wireframe ? ' // PrimitiveType.LINES' : ''}`
            : `ModelNode(modelInstance = dragon, autoAnimate = ${playing})${wireframe ? ' // PrimitiveType.LINES' : ''}`;
        copyBtn.dataset.copyText =
          `SceneView(\n` +
          `    environment = rememberHDREnvironment(environmentLoader, ${cfg.env}),\n` +
          `    mainLightNode = rememberMainLightNode(engine) { ${cfg.light} },\n` +
          `    renderQuality = RenderQuality.${cfg.quality}\n` +
          `) {\n` +
          `    ${nodeLine}\n` +
          `}`;
      }
    }

    modeTabs.forEach((tab, idx) => {
      tab.addEventListener('click', () => {
        currentMode = tab.dataset.key === 'cube' ? 'cube' : tab.dataset.key === 'circuit' ? 'circuit' : 'dragon';
        stageShell.dataset.stageMode = currentMode;
        modeTabs.forEach(t => {
          const on = t === tab;
          t.setAttribute('aria-selected', String(on));
          t.tabIndex = on ? 0 : -1;
          const panel = document.getElementById(t.getAttribute('aria-controls'));
          if (panel) panel.hidden = !on;
        });
        [video, cubeVideo].forEach(v => {
          if (!v) return;
          const active = v.closest('.hero-stage-viewport')?.hidden === false;
          if (active && playing) v.play().catch(() => {});
          else if (!active) v.pause();
        });
        syncHudAndCode();
      });
      tab.addEventListener('keydown', event => {
        const next = {ArrowRight: idx + 1, ArrowLeft: idx - 1}[event.key];
        if (next !== undefined) {
          event.preventDefault();
          modeTabs[(next + modeTabs.length) % modeTabs.length].click();
          modeTabs[(next + modeTabs.length) % modeTabs.length].focus();
        }
      });
    });

    moodButtons.forEach(btn => btn.addEventListener('click', () => {
      currentMood = btn.dataset.mood || 'neutral';
      stageShell.dataset.mood = currentMood;
      moodButtons.forEach(b => b.setAttribute('aria-checked', String(b === btn)));
      syncHudAndCode();
    }));

    if (wireBtn) {
      wireBtn.addEventListener('click', () => {
        wireframe = !wireframe;
        stageShell.dataset.wireframe = String(wireframe);
        wireBtn.setAttribute('aria-pressed', String(wireframe));
        syncHudAndCode();
      });
    }

    if (playBtn) {
      playBtn.addEventListener('click', () => {
        playing = !playing;
        stageShell.dataset.playing = String(playing);
        playBtn.setAttribute('aria-pressed', String(playing));
        const label = playBtn.querySelector('span');
        if (label) label.textContent = playing ? 'Pause' : 'Play';
        [video, cubeVideo].forEach(v => {
          if (!v) return;
          const active = v.closest('.hero-stage-viewport')?.hidden === false;
          if (playing && active) v.play().catch(() => {});
          else v.pause();
        });
        syncHudAndCode();
      });
    }

    if (soundBtn && video) {
      soundBtn.addEventListener('click', async () => {
        const unmuting = soundBtn.getAttribute('aria-pressed') !== 'true';
        const soundSrc = video.dataset.soundSrc;
        if (unmuting) {
          if (soundSrc && !video.currentSrc.endsWith(soundSrc.replace(/^\//, ''))) {
            const t = video.currentTime || 0;
            video.src = soundSrc;
            video.currentTime = t;
          }
          video.muted = false;
          try { await video.play(); } catch { video.muted = true; }
          soundBtn.setAttribute('aria-pressed', String(!video.muted));
          soundBtn.textContent = video.muted ? '🔇 Muted' : '🔊 Sound on';
        } else {
          video.muted = true;
          soundBtn.setAttribute('aria-pressed', 'false');
          soundBtn.textContent = '🔊 Sound';
        }
      });
    }
    syncHudAndCode();
  }

  /* 5. #code visual model selector chips */
  const modelSelect = document.getElementById('home-model');
  const modelChips = [...document.querySelectorAll('[data-model-chip]')];
  if (modelSelect && modelChips.length) {
    const syncChips = value => {
      modelChips.forEach(chip => {
        const active = chip.dataset.modelChip === value;
        chip.setAttribute('aria-pressed', String(active));
      });
    };
    modelChips.forEach(chip => chip.addEventListener('click', () => {
      const value = chip.dataset.modelChip;
      if (!value || modelSelect.value === value) return;
      modelSelect.value = value;
      syncChips(value);
      modelSelect.dispatchEvent(new Event('change', {bubbles: true}));
    }));
    modelSelect.addEventListener('change', () => syncChips(modelSelect.value));
    syncChips(modelSelect.value);
  }

  /* 6. Interactive AR Realism Before/After split slider */
  const compare = document.querySelector('[data-ar-compare]');
  if (compare) {
    const handle = compare.querySelector('[data-ar-handle]');
    const presets = [...document.querySelectorAll('[data-ar-preset]')];
    let split = 52;
    const setSplit = pct => {
      split = Math.min(92, Math.max(8, Math.round(pct)));
      compare.style.setProperty('--split', `${split}%`);
      if (handle) {
        handle.setAttribute('aria-valuenow', String(split));
        handle.setAttribute('aria-valuetext', `${split}% Raw AR Placement, ${100 - split}% SceneView AR Engine`);
      }
      presets.forEach(btn => btn.classList.toggle('is-active', Number(btn.dataset.arPreset) === split));
    };
    const updateFromClientX = clientX => {
      const rect = compare.getBoundingClientRect();
      if (!rect.width) return;
      setSplit(((clientX - rect.left) / rect.width) * 100);
    };
    let dragging = false;
    compare.addEventListener('pointerdown', event => {
      dragging = true;
      compare.setPointerCapture?.(event.pointerId);
      updateFromClientX(event.clientX);
    });
    compare.addEventListener('pointermove', event => {
      if (dragging) updateFromClientX(event.clientX);
    });
    const endDrag = () => { dragging = false; };
    compare.addEventListener('pointerup', endDrag);
    compare.addEventListener('pointercancel', endDrag);
    if (handle) {
      handle.addEventListener('keydown', event => {
        const delta = {ArrowLeft: -5, ArrowRight: 5, PageDown: -15, PageUp: 15}[event.key];
        if (delta !== undefined) { event.preventDefault(); setSplit(split + delta); }
        else if (event.key === 'Home') { event.preventDefault(); setSplit(8); }
        else if (event.key === 'End') { event.preventDefault(); setSplit(92); }
      });
    }
    presets.forEach(btn => btn.addEventListener('click', () => setSplit(Number(btn.dataset.arPreset))));
    setSplit(52);
  }

  /* 7. Theme-aware 3D Room Scan videos (plays only visible theme video when in viewport) */
  const scanWrap = document.querySelector('[data-scan]');
  if (scanWrap) {
    const videos = [...scanWrap.querySelectorAll('video')];
    const pauseBtn = scanWrap.querySelector('.scan-pause-btn');
    let userPaused = false;
    let inView = false;

    const syncVideos = () => {
      const theme = document.documentElement.dataset.theme === 'light' ? 'light' : 'dark';
      const allowPlay = inView && !userPaused && !reducedMotion.matches;
      videos.forEach(v => {
        const matchesTheme = theme === 'light' ? v.classList.contains('scan-card__video--light') : v.classList.contains('scan-card__video--dark');
        if (allowPlay && matchesTheme) {
          v.play().catch(() => {});
        } else {
          v.pause();
        }
      });
    };

    if ('IntersectionObserver' in window) {
      const io = new IntersectionObserver(entries => {
        inView = entries.some(e => e.isIntersecting);
        syncVideos();
      }, {threshold: 0.15});
      io.observe(scanWrap);
    } else {
      inView = true;
    }

    const mo = new MutationObserver(syncVideos);
    mo.observe(document.documentElement, {attributes: true, attributeFilter: ['data-theme']});

    if (pauseBtn) {
      pauseBtn.addEventListener('click', () => {
        userPaused = !userPaused;
        pauseBtn.setAttribute('aria-pressed', String(userPaused));
        pauseBtn.textContent = userPaused ? '▶ Play scans' : '⏸ Pause scans';
        syncVideos();
      });
    }
    window.addEventListener('pagehide', () => {
      mo.disconnect();
      videos.forEach(v => v.pause());
    }, {once: true});
  }

  /* 8. MCP Client picker */
  const mcpSelect = document.getElementById('mcp-pick');
  const mcpOut = document.getElementById('mcp-out');
  if (mcpSelect && mcpOut) {
    const renderMcp = () => {
      const tpl = document.getElementById(`mcp-${mcpSelect.value}`);
      if (!tpl) return;
      const box = document.createElement('div');
      box.className = 'mcp-setup';
      box.append(tpl.content.cloneNode(true));
      mcpOut.replaceChildren(box);
      const btn = mcpOut.querySelector('[data-copy-text]');
      attachCopyFeedback(btn);
    };
    mcpSelect.addEventListener('change', renderMcp);
    renderMcp();
  }

  /* 9. Mobile comparison table switcher */
  const vsWrap = document.querySelector('[data-vs-wrap]');
  const vsRadios = [...document.querySelectorAll('input[name="vs"]')];
  if (vsWrap && vsRadios.length) {
    const syncVs = () => {
      const checked = vsRadios.find(r => r.checked);
      if (checked) vsWrap.dataset.vs = checked.value;
    };
    vsRadios.forEach(r => r.addEventListener('change', syncVs));
    syncVs();
  }
})();
