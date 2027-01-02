// Navigation stays available without third-party API requests.
(() => {
  let searchOpener;
  document.addEventListener('click', event => {
    const checkoutLink = event.target.closest('a[data-oc-checkout]');
    if (checkoutLink && typeof window !== 'undefined' && typeof window.gtag === 'function') {
      window.gtag('event', 'oc_checkout_click', {
        tier: checkoutLink.dataset.ocCheckout,
        source_page: typeof location !== 'undefined' ? location.pathname : '',
      });
    }
    const docsButton = event.target.closest('[data-docs-toggle]');
    if (docsButton) {
      const toggle = document.getElementById(docsButton.dataset.docsToggle);
      if (toggle) { toggle.checked = !toggle.checked; toggle.dispatchEvent(new Event('change', { bubbles: true })); }
      if (toggle?.checked && toggle.id === '__search') {
        searchOpener = docsButton;
        document.querySelector('[data-md-component="search-query"]')?.focus();
      }
      return;
    }
    const button = event.target.closest('.nav-toggle');
    if (!button) return;
    const open = button.getAttribute('aria-expanded') !== 'true';
    button.setAttribute('aria-expanded', String(open));
    button.setAttribute('aria-label', open ? 'Close main navigation' : 'Open main navigation');
    button.closest('.nav-shell').classList.toggle('menu-open', open);
  });
  // Escape closes search first, then navigation, and returns focus to the opening button.
  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape' || event.defaultPrevented) return;
    const search = document.getElementById('__search');
    if (search?.checked) {
      search.checked = false;
      search.dispatchEvent(new Event('change', { bubbles: true }));
      searchOpener?.focus();
      return;
    }
    const menu = document.querySelector('.nav-toggle[aria-expanded="true"]');
    if (menu) {
      menu.click();
      menu.focus();
      return;
    }
    const drawer = document.getElementById('__drawer');
    if (drawer?.checked) {
      drawer.checked = false;
      drawer.dispatchEvent(new Event('change', { bubbles: true }));
      document.querySelector('[data-docs-toggle="__drawer"]')?.focus();
    }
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
(() => {
  for (const el of document.querySelectorAll('[data-github-stars]')) {
    if (el.textContent.includes('{{')) el.textContent = '1.4k';
  }
})();

(async () => {
  const containers = [...document.querySelectorAll('[data-apps], [data-built-apps]')];
  if (!containers.length) return;
  try {
    const response = await fetch('/assets/data/apps.json');
    if (!response.ok) throw new Error('Adoption data unavailable');
    const apps = await response.json();
    for (const container of containers) {
      const gallery = container.hasAttribute('data-built-apps');
      const rows = apps.filter(app => gallery ? app.homeOnly : !app.homeOnly).map(app => {
        const row = document.createElement('article'); row.className = 'card app-card';
        if (gallery) {
          const image = document.createElement('img'); image.src = app.screenshot; image.alt = app.name + ' app capture'; image.decoding = 'async'; image.className = 'app-shot';
          const title = document.createElement('h3'); title.textContent = app.name;
          const description = document.createElement('p'); description.textContent = app.description;
          const link = document.createElement('a'); link.href = app.links[0].url; link.textContent = 'Get ' + app.name + ' on Google Play';
          const shots = [image];
          if (app.screenshotDark) {
            // The capture follows the theme: a dark app screen on the dark site.
            const dark = document.createElement('img'); dark.src = app.screenshotDark; dark.alt = image.alt; dark.decoding = 'async';
            image.className += ' theme-light-only'; dark.className = 'app-shot theme-dark-only'; shots.push(dark);
          }
          row.append(...shots, title, description, link); return row;
        }
        let logos;
        const destinations = document.createElement('div'); destinations.className = 'app-destinations';
        for (const item of app.links) {
          if (item.logo?.endsWith('.svg')) {
            if (!logos) {
              logos = document.createElement('div'); logos.className = 'app-logo';
              row.append(logos);
            }
            const image = document.createElement('img'); image.src = item.logo; image.width = item.logoWidth; image.height = item.logoHeight; image.alt = item.name; image.loading = 'lazy';
            logos.append(image);
          }
          const link = document.createElement('a'); link.href = item.url;
          link.textContent = /^https:\/\/play\.google\.com\//.test(item.url) ? `${item.name} on Google Play` : app.evidence.startsWith('Public conference') ? `${item.name} conference talk` : `${item.name} dependency source`;
          destinations.append(link);
          if (item.check) {
            // What was checked, in which build and when: the claim can be repeated by anyone.
            const check = document.createElement('small'); check.className = 'app-check'; check.textContent = item.check;
            destinations.append(check);
          }
        }
        if (app.video?.slug) {
          const jump = document.createElement('a');
          jump.className = 'app-video-jump';
          jump.href = `#clip-${app.video.slug}`;
          jump.textContent = app.video.feature ? `Watch ${app.video.feature} video` : `Watch ${app.name} in motion`;
          destinations.append(jump);
        }
        const title = document.createElement('h3'); title.textContent = app.name;
        const evidence = document.createElement('p'); evidence.className = 'note'; evidence.textContent = app.evidence;
        row.append(title, evidence, destinations);
        return row;
      });
      container.replaceChildren(...rows);
    }
  } catch {} // The cards written in the page stay as they are.
})();
