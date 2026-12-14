// Open Collective remains the source of tier terms and supporter identities.
(async () => {
  const origin = 'https://opencollective.com/sceneview';
  const safeUrl = value => {
    try { const url = new URL(value); return url.protocol === 'https:' ? url.href : null; }
    catch { return null; }
  };
  const text = (tag, value) => { const el = document.createElement(tag); el.textContent = value; return el; };
  try {
    const response = await fetch('https://api.opencollective.com/graphql/v2', {
      method: 'POST', headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({query: '{ collective(slug: "sceneview") { tiers { nodes { name description slug legacyId amount { value currency } interval } } } }'}),
      signal: AbortSignal.timeout(10000)
    });
    if (!response.ok) throw new Error('Tiers unavailable');
    const payload = await response.json();
    const tiers = payload.data?.collective?.tiers?.nodes;
    if (!Array.isArray(tiers) || !tiers.length) throw new Error('No tiers');
    const cards = tiers.filter(tier => tier.name && tier.slug && Number.isFinite(tier.amount?.value)).map(tier => {
      const card = document.createElement('article'); card.className = 'card';
      const amount = new Intl.NumberFormat('en-US', {style: 'currency', currency: tier.amount.currency, maximumFractionDigits: 2}).format(tier.amount.value);
      card.append(text('h3', tier.name), text('p', amount + (tier.interval ? ' / ' + tier.interval : ' once')), text('p', tier.description || 'Support SceneView on Open Collective.'));
      const link = text('a', 'Choose on Open Collective'); link.className = 'btn btn--secondary';
      link.href = origin + '/contribute/' + encodeURIComponent(tier.slug + (tier.legacyId ? '-' + tier.legacyId : '')); card.append(link); return card;
    });
    if (cards.length) {
      document.querySelector('[data-oc-tiers]').replaceChildren(...cards);
      document.querySelector('[data-oc-tier-status]').textContent = 'Current tiers and benefits from Open Collective. Invoices are issued by Open Source Collective. Sponsorship funds shared maintenance. It does not buy support, private features or priority on issues.';
    }
  } catch {} // Keep the static ledger link, with no stale amounts.
  try {
    const response = await fetch(origin + '/members/all.json', {signal: AbortSignal.timeout(10000)});
    if (!response.ok) throw new Error('Supporters unavailable');
    const members = await response.json();
    if (!Array.isArray(members)) throw new Error('Invalid supporters');
    const seen = new Set();
    const cards = members.filter(row => {
      const key = row.profile || row.name;
      if (['guest', 'sceneview for android', 'sceneview'].includes(row.name?.trim().toLowerCase()) || row.profile?.replace(/\/$/, '') === origin || row.role !== 'BACKER' || row.isActive === false || !row.name || seen.has(key)) return false;
      seen.add(key); return true;
    }).map(row => {
      const card = document.createElement('article'); card.className = 'card';
      const imageUrl = safeUrl(row.image);
      if (imageUrl) {
        const image = document.createElement('img'); image.src = imageUrl; image.alt = ''; image.width = 56; image.height = 56; image.loading = 'lazy';
        image.addEventListener('error', () => image.remove(), {once: true}); card.append(image);
      }
      const href = safeUrl(row.website) || safeUrl(row.profile);
      const name = text(href ? 'a' : 'span', row.name);
      if (href) { name.href = href; name.rel = 'sponsored nofollow noopener'; }
      card.append(name); return card;
    });
    if (cards.length) document.querySelector('[data-oc-members]').replaceChildren(...cards);
  } catch {} // No hardcoded identities or portraits on failure.
})();
