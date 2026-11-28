// Apply before CSS paints. Query overrides saved choice, then system preference.
(() => {
  const system = matchMedia('(prefers-color-scheme: dark)');
  const valid = value => value === 'light' || value === 'dark';
  const apply = () => {
    let saved; try { saved = localStorage.getItem('sceneview-theme'); } catch {}
    const query = new URLSearchParams(location.search).get('theme');
    document.documentElement.dataset.theme = valid(query) ? query : valid(saved) ? saved : system.matches ? 'dark' : 'light';
  };
  apply(); system.addEventListener('change', apply);
})();
