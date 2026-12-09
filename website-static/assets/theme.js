// Shared by every site header and MkDocs. Apply the saved choice before CSS paints.
(() => {
  const system = matchMedia('(prefers-color-scheme: dark)');
  const valid = value => value === 'light' || value === 'dark';
  function sync(theme) {
    document.documentElement.dataset.theme = theme;
    if (document.body?.hasAttribute('data-md-color-scheme'))
      document.body.dataset.mdColorScheme = theme === 'dark' ? 'slate' : 'default';
    document.querySelectorAll('#theme-toggle, .theme-toggle').forEach(button =>
      button.setAttribute('aria-label', theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'));
  }
  function apply() {
    let saved; try { saved = localStorage.getItem('sceneview-theme'); } catch {}
    const query = new URLSearchParams(location.search).get('theme');
    sync(valid(query) ? query : valid(saved) ? saved : system.matches ? 'dark' : 'light');
  }
  apply();
  document.addEventListener('DOMContentLoaded', apply);
  system.addEventListener('change', apply);
  window.addEventListener('storage', event => { if (event.key === 'sceneview-theme') apply(); });
  document.addEventListener('click', event => {
    if (!event.target.closest('#theme-toggle, .theme-toggle')) return;
    const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
    try { localStorage.setItem('sceneview-theme', next); } catch {}
    const url = new URL(location.href);
    // Keep an explicit theme preview in sync without adding it to every URL.
    if (url.searchParams.has('theme')) { url.searchParams.set('theme', next); history.replaceState(null, '', url); }
    sync(next);
  });
})();
