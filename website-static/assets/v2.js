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
