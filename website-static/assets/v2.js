(() => {
  document.querySelectorAll('[data-copy]').forEach(button => button.addEventListener('click', async () => {
    const card = button.closest('.code-block, .code-card');
    const activeTab = card && card.querySelector('[role=tab][aria-selected="true"]');
    const panel = activeTab && document.getElementById(activeTab.getAttribute('aria-controls'));
    const codeEl = (panel && panel.querySelector('code')) || (card && card.querySelector('code'));
    try { await navigator.clipboard.writeText(codeEl ? codeEl.textContent : ''); button.textContent = 'Copied'; }
    catch { button.textContent = 'Select code to copy'; }
  }));
  document.querySelectorAll('[data-copy-text]').forEach(button => button.addEventListener('click', async () => {
    try { await navigator.clipboard.writeText(button.dataset.copyText); button.textContent = 'Copied'; }
    catch { button.textContent = button.dataset.copyText; }
  }));
})();

/* Page navigation works independently of the optional desktop scene. */
(() => {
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

})();

/* A code line that runs past its block fades out at the edge it goes on from. The marks follow
   scrolling, the block's size (window, tabs) and its text (the demos rewrite their snippets). */
(() => {
  const pres = document.querySelectorAll(':is(.code-block, .code-card, .hero-relight-code) pre');
  if (!pres.length) return;
  const mark = pre => {
    pre.toggleAttribute('data-scroll-more', pre.scrollWidth - pre.clientWidth - pre.scrollLeft > 2);
    pre.toggleAttribute('data-scroll-prev', pre.scrollLeft > 2);
  };
  const sized = new ResizeObserver(entries => entries.forEach(entry => mark(entry.target)));
  pres.forEach(pre => {
    mark(pre);
    pre.addEventListener('scroll', () => mark(pre), { passive: true });
    sized.observe(pre);
    new MutationObserver(() => mark(pre)).observe(pre, { childList: true, characterData: true, subtree: true });
  });
  if (document.fonts) document.fonts.ready.then(() => pres.forEach(mark));
})();
