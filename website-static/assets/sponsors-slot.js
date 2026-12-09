// Sponsor logos for every [data-sponsors-slot], for the tiers in its data-sponsors-tiers, in that order.
// The documentation sidebar lists "gold" only: Silver promises the home page and the demo apps' Sponsors screen.
// The list is /assets/data/sponsors.json, curated by hand from Open Collective and GitHub Sponsors. The slot's
// static markup is the empty state ("Your logo here — Become a sponsor"); it stays when the
// list is empty, malformed or unreachable, so no logo is ever invented.
// Same-origin script and request only: it runs under `script-src 'self'; connect-src 'self'`.
// Material's instant navigation re-runs this file with each new sidebar; done slots are marked.
(() => {
  const https = value => {
    try { const url = new URL(value); return url.protocol === 'https:' ? url : null; }
    catch { return null; }
  };
  // Logos are files served by the site itself: no third-party request from a docs page.
  const logoUrl = value => {
    const url = https(value);
    return url && (url.origin === 'https://sceneview.dev' || url.origin === location.origin) ? url.href : null;
  };
  for (const slot of document.querySelectorAll('[data-sponsors-slot]:not([data-sponsors-ready])')) {
    slot.setAttribute('data-sponsors-ready', '');
    const src = slot.getAttribute('data-sponsors-src') || '';
    if (!/^\/(?!\/)/.test(src)) continue;
    const tiers = (slot.getAttribute('data-sponsors-tiers') || 'gold').split(/\s+/).filter(Boolean);
    fetch(src).then(response => {
      if (!response.ok) throw new Error('Sponsors unavailable');
      return response.json();
    }).then(data => {
      // Format version 1: { version, updated, source, becomeSponsorUrl, sponsors: [{ name, tier, url, logo? }] }.
      const sponsors = data?.version === 1 && Array.isArray(data.sponsors) ? data.sponsors : [];
      const items = tiers.flatMap(tier => sponsors.filter(entry => entry?.tier === tier &&
        typeof entry?.name === 'string' && entry.name.trim()).map(entry => {
        const name = entry.name.trim(), href = https(entry.url)?.href, logo = logoUrl(entry.logo);
        const item = document.createElement('li'); item.className = 'sv-sponsors__item'; item.dataset.tier = tier;
        const target = document.createElement(href ? 'a' : 'span');
        if (href) { target.href = href; target.rel = 'sponsored nofollow noopener'; }
        if (logo) {
          const image = document.createElement('img'); image.src = logo; image.alt = name; image.loading = 'lazy'; image.decoding = 'async';
          image.addEventListener('error', () => image.replaceWith(name), {once: true}); target.append(image);
        } else target.textContent = name;
        item.append(target); return item;
      }));
      const empty = slot.querySelector('[data-sponsors-empty]');
      if (!items.length || !empty) return;
      const list = document.createElement('ul'); list.className = 'sv-sponsors__list'; list.append(...items);
      empty.replaceWith(list);
    }).catch(() => {}); // Keep the empty state.
  }
})();
