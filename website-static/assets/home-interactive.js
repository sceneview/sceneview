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
            const fill = node => { node.nodeValue = node.nodeValue.replaceAll('{{SCENEVIEW_VERSION}}', version); };
            tokens.forEach(el => {
              const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
              while (walker.nextNode()) fill(walker.currentNode);
            });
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
    const stageShell = document.getElementById('hero-stage-shell');
    const stageViews = stageShell ? [...stageShell.querySelectorAll('[data-stage-view]')] : [];
    const stageCodes = stageShell ? [...stageShell.querySelectorAll('[data-stage-code]')] : [];
    const selectTab = (tab, focus) => {
      tabs.forEach(t => {
        const on = t === tab;
        t.setAttribute('aria-selected', String(on));
        t.tabIndex = on ? 0 : -1;
        const panel = document.getElementById(t.getAttribute('aria-controls'));
        if (panel) panel.hidden = !on;
      });
      const stage = tab.dataset.stage || 'android';
      if (stageShell) stageShell.dataset.stageMode = stage;
      stageViews.forEach(el => { el.hidden = el.dataset.stageView !== stage; });
      stageCodes.forEach(el => { el.hidden = el.dataset.stageCode !== stage; });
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

  /* 7. 3D Room Scan videos. The markup keeps preload="none", so nothing downloads with
     the page: a video's file is first requested when its own card has been on screen for
     a moment (a fast scroll past fetches nothing), only in the visible theme. Its source
     is never reassigned, and it pauses as soon as its card leaves the screen. */
  const scanWrap = document.querySelector('[data-scan]');
  if (scanWrap) {
    const videos = [...scanWrap.querySelectorAll('video')];
    const pauseBtn = scanWrap.querySelector('.scan-pause-btn');
    const onScreen = new Set();
    let userPaused = false;

    const syncVideos = () => {
      const theme = document.documentElement.dataset.theme === 'light' ? 'light' : 'dark';
      videos.forEach(v => {
        const matchesTheme = v.classList.contains(`scan-card__video--${theme}`);
        if (matchesTheme && onScreen.has(v.closest('.scan-card')) && !userPaused && !reducedMotion.matches) {
          v.play().catch(() => {});
        } else {
          v.pause();
        }
      });
    };

    const cards = [...scanWrap.querySelectorAll('.scan-card')];
    if ('IntersectionObserver' in window) {
      const dwell = new Map();
      const io = new IntersectionObserver(entries => {
        entries.forEach(({target, isIntersecting}) => {
          clearTimeout(dwell.get(target));
          if (isIntersecting) {
            dwell.set(target, setTimeout(() => { onScreen.add(target); syncVideos(); }, 300));
          } else if (onScreen.delete(target)) {
            syncVideos();
          }
        });
      }, {threshold: 0.15});
      cards.forEach(card => io.observe(card));
    } else {
      cards.forEach(card => onScreen.add(card));
      syncVideos();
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
