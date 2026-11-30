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
