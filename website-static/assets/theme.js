// Shared by every site header and MkDocs. Apply the saved choice before CSS paints.

// sceneview.dev is the site's address. The GitHub Pages address serves the same files and has
// to keep serving them: the sceneview.dev worker reads them from there, iOS demo releases from
// before #5431 verify their Universal Links (`applinks:sceneview.github.io`) there, and older
// links point at it, so it cannot answer with a server redirect. A browser that lands there
// goes to the same page on sceneview.dev instead, which search engines treat as a redirect;
// every page's canonical link already names sceneview.dev. Files that are not pages
// (.well-known, llms.txt, models) are untouched.
// The page that sent the visitor to the old address would be lost on the way (sceneview.dev would
// name this one), so its origin (or an Android app's, android-app://package/) rides along in
// `sv_from`, which assets/analytics.js reports as the referrer and takes out of the address bar.
// A page shown inside another (an embed) stays put.
// samples/web-demo/site/index.html carries the same lines.
if (location.hostname === 'sceneview.github.io' && window.top === window.self) {
  let from = '';
  try { const referrer = new URL(document.referrer); if (/^(https?|android-app):$/.test(referrer.protocol) && referrer.host && referrer.hostname !== location.hostname) from = referrer.protocol + '//' + referrer.host + '/'; } catch {}
  location.replace('https://sceneview.dev' + location.pathname +
    (from ? (location.search ? location.search + '&' : '?') + 'sv_from=' + encodeURIComponent(from) : location.search) + location.hash);
}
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
