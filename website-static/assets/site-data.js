// Navigation stays available without third-party API requests.
(() => {
  document.addEventListener('click', event => {
    const button = event.target.closest('.nav-toggle');
    if (!button) return;
    const open = button.getAttribute('aria-expanded') !== 'true';
    button.setAttribute('aria-expanded', String(open));
    button.setAttribute('aria-label', open ? 'Close main navigation' : 'Open main navigation');
    button.closest('.nav-shell').classList.toggle('menu-open', open);
  });
})();

(async () => {
  const install = document.querySelector('[data-install]');
  if (install?.textContent.includes('{{SCENEVIEW_VERSION}}')) {
    const copy = install.closest('.code-block').querySelector('[data-copy]');
    copy.disabled = true;
    try {
      const response = await fetch('/version.json');
      if (!response.ok) throw new Error('Version unavailable');
      const {version} = await response.json();
      if (!/^\d+\.\d+\.\d+(?:[-+][\w.-]+)?$/.test(version)) throw new Error('Invalid version');
      install.textContent = install.textContent.replace('{{SCENEVIEW_VERSION}}', version);
      copy.disabled = false;
    } catch {
      install.textContent = 'Open the Android quickstart for the current dependency.';
    }
  }
})();
(async () => {
  const containers = [...document.querySelectorAll('[data-apps]')];
  if (!containers.length) return;
  try {
    const response = await fetch('/assets/data/apps.json');
    if (!response.ok) throw new Error('Adoption data unavailable');
    const apps = await response.json();
    for (const container of containers) {
      const rows = apps.map(app => {
        const row = document.createElement('article'); row.className = 'card app-card';
        const logos = document.createElement('div'); logos.className = 'app-logo';
        const destinations = document.createElement('div'); destinations.className = 'app-destinations';
        for (const item of app.links) {
          const image = document.createElement('img'); image.src = item.logo; image.alt = item.name; image.loading = 'lazy';
          logos.append(image);
          const link = document.createElement('a'); link.href = item.url;
          link.textContent = app.evidence.startsWith('Google Play') ? `${item.name} on Google Play` : `${item.name} dependency source`;
          destinations.append(link);
        }
        const title = document.createElement('h3'); title.textContent = app.name;
        const evidence = document.createElement('p'); evidence.className = 'note'; evidence.textContent = app.evidence;
        row.append(logos, title, evidence, destinations); return row;
      });
      container.replaceChildren(...rows);
    }
  } catch {} // The source-record link is the static fallback.
})();
