(() => {
  document.getElementById('theme-toggle')?.addEventListener('click', () => {
    const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
    document.documentElement.dataset.theme = next;
    try { localStorage.setItem('sceneview-theme', next); } catch {}
    const url = new URL(location.href); url.searchParams.set('theme', next); history.replaceState(null, '', url);
  });
  document.querySelectorAll('[data-copy]').forEach(button => button.addEventListener('click', async () => {
    try { await navigator.clipboard.writeText(button.closest('.code-block').querySelector('code').textContent); button.textContent = 'Copied'; }
    catch { button.textContent = 'Select code to copy'; }
  }));
  document.querySelectorAll('[data-copy-text]').forEach(button => button.addEventListener('click', async () => {
    try { await navigator.clipboard.writeText(button.dataset.copyText); button.textContent = 'Copied'; }
    catch { button.textContent = button.dataset.copyText; }
  }));
})();

/* Page navigation works independently of the optional desktop scene. */
(() => {
  const hero = document.querySelector('.hero[data-universe]');
  const tabs = [...document.querySelectorAll('.universes [role=tab]')];
  function select(tab, focus) {
    tabs.forEach(item => {
      const active = item === tab;
      item.setAttribute('aria-selected', String(active)); item.tabIndex = active ? 0 : -1;
      document.getElementById(item.getAttribute('aria-controls')).hidden = !active;
    });
    hero.dataset.universe = tab.dataset.universe;
    if (focus) tab.focus();
  }
  tabs.forEach((tab, i) => {
    tab.addEventListener('click', () => select(tab));
    tab.addEventListener('keydown', event => {
      const next = {ArrowRight:i+1, ArrowLeft:i-1, Home:0, End:tabs.length-1}[event.key];
      if (next === undefined) return;
      event.preventDefault(); select(tabs[(next+tabs.length)%tabs.length], true);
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

  if (!document.querySelector('.world')) return;
  const still = matchMedia('(max-width: 820px), (pointer: coarse), (prefers-reduced-motion: reduce)').matches || navigator.connection?.saveData;
  const start = () => (async () => {
    for (const src of ['/js/filament/filament.js', '/js/sceneview.js?v=4.79.0', '/assets/world.js']) {
      await new Promise((resolve, reject) => {
        const script = document.createElement('script'); script.src = src;
        script.onload = resolve; script.onerror = reject; document.head.append(script);
      });
    }
  })().catch(() => {}); // The still remains visible if loading fails.
  const activate = document.querySelector('.home-activate');
  if (still) {
    if (activate) { activate.hidden = false; activate.addEventListener('click', () => { activate.hidden = true; document.querySelector('.world').classList.add('scene-opted-in'); start(); }, {once:true}); }
    return;
  }
  start();
})();
