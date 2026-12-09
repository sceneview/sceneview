// The Gold tier (Open Collective, GitHub Sponsors) promises "your logo in the documentation sidebar"; Silver promises
// the home page and the demo apps' Sponsors screen, not the sidebar. The slot is docs/overrides/partials/sponsors.html, fed by website-static/assets/data/sponsors.json, which
// the demo app's Sponsors screen reads too. These tests keep the file honest (no invented logo,
// schema intact) and the slot's empty state in place. tools/test-site-consistency.cjs requires
// this file, so CI (ci.yml, docs.yml) runs it with the other site tests.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {join} = require('node:path');
const vm = require('node:vm');
const read = file => fs.readFileSync(file, 'utf8');
const DATA = 'website-static/assets/data/sponsors.json';
const PARTIAL = 'docs/overrides/partials/sponsors.html';
const SCRIPT = 'website-static/assets/sponsors-slot.js';
const SIDEBAR_TIERS = read(PARTIAL).match(/data-sponsors-tiers="([^"]*)"/)[1];

test('sponsors.json keeps its schema and lists only real sponsors with self-hosted logos', () => {
  const data = JSON.parse(read(DATA));
  // Format version 1, shared with the demo app's Sponsors screen (sceneview#5580).
  assert.equal(data.version, 1);
  assert.deepEqual(Object.keys(data).sort(), ['becomeSponsorUrl', 'source', 'sponsors', 'updated', 'version']);
  assert.match(data.becomeSponsorUrl, /^https:\/\/opencollective\.com\/sceneview\//);
  assert.match(data.updated, /^\d{4}-\d{2}-\d{2}$/);
  const updated = Date.parse(`${data.updated}T00:00:00Z`);
  assert.ok(Number.isFinite(updated) && new Date(updated).toISOString().startsWith(data.updated), 'updated is a real date');
  assert.ok(updated <= Date.now() + 86400000, 'updated is not in the future');
  assert.equal(data.source, 'https://opencollective.com/sceneview');
  assert.ok(Array.isArray(data.sponsors));
  // Open Collective: the Gold sponsor tier has maxQuantity 3 ("Three places").
  assert.ok(data.sponsors.filter(entry => entry.tier === 'gold').length <= 3, 'The Gold tier has three places');
  const names = new Set();
  for (const entry of data.sponsors) {
    const tier = entry.tier;
    assert.ok(['gold', 'silver'].includes(tier), `${entry.name}: tier is gold or silver`);
    assert.deepEqual(Object.keys(entry).sort(), ['logo', 'name', 'tier', 'url'], `${tier}: { name, tier, url, logo }`);
    assert.ok(typeof entry.name === 'string' && entry.name.trim() && !names.has(entry.name), `${tier}: one named entry per sponsor`);
    names.add(entry.name);
    const url = new URL(entry.url);
    assert.equal(url.protocol, 'https:', `${entry.name}: https website`);
    assert.doesNotMatch(url.hostname, /(?:^|\.)(?:opencollective\.com|sceneview\.dev)$/, `${entry.name}: url is the sponsor's own site`);
    // A logo is a file committed to the site: nothing invented, no third-party request from the docs.
    const logo = new URL(entry.logo);
    assert.equal(logo.origin, 'https://sceneview.dev', `${entry.name}: logo served by sceneview.dev`);
    // A raster file: the Android demo's Sponsors screen cannot decode SVG and would show the name alone.
    assert.match(logo.pathname, /\.(?:png|webp|jpe?g)$/i, `${entry.name}: logo is PNG, WebP or JPEG`);
    assert.ok(logo.pathname.startsWith('/assets/') && fs.existsSync(join('website-static', decodeURIComponent(logo.pathname))), `${entry.name}: ${entry.logo} is committed`);
  }
});

test('the documentation sidebar slot reads sponsors.json and ships an honest empty state', () => {
  const markup = read(PARTIAL).replace(/\{#[\s\S]*?#\}/g, '');
  // Gold only: the sidebar is a Gold placement (Open Collective tier descriptions).
  assert.match(markup, /<div class="sv-sponsors" data-sponsors-slot data-sponsors-src="\/assets\/data\/sponsors\.json" data-sponsors-tiers="gold"/);
  const empty = markup.match(/<a\b[^>]*\bdata-sponsors-empty\b[^>]*>([^<]*)<\/a>/);
  assert.ok(empty, 'the empty state is in the static markup, shown without JavaScript');
  assert.match(empty[0], /href="https:\/\/opencollective\.com\/sceneview\/contribute"/);
  assert.equal(empty[1], 'Your logo here — Become a sponsor');
  // CSP: same-origin script only, no inline script, style or handler.
  const scripts = [...markup.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/g)];
  assert.deepEqual(scripts.map(m => m[1].trim()), ['src="/assets/sponsors-slot.js" defer']);
  assert.ok(scripts.every(m => !m[2].trim()));
  assert.doesNotMatch(markup, /\sstyle=|<style\b|\son[a-z]+=/i);
  assert.ok(fs.existsSync(SCRIPT));
  // The slot closes the primary navigation, after its list.
  const nav = read('docs/overrides/partials/nav.html');
  const list = nav.indexOf('</ul>'), include = nav.indexOf('{% include "partials/sponsors.html" %}'), end = nav.lastIndexOf('</nav>');
  assert.ok(list > 0 && include > list && end > include);
  assert.match(read('docs/mkdocs.yml'), /custom_dir:\s*overrides/);
  assert.match(read('docs/docs/stylesheets/extra.css'), /\.sv-sponsors \{/);
});

// A minimal DOM: the slot, its empty-state link, and the elements the script creates.
function element(tag, attrs = {}) {
  return {
    tag, attrs: {...attrs}, dataset: {}, children: [], textContent: '',
    setAttribute(name, value) { this.attrs[name] = String(value); },
    getAttribute(name) { return name in this.attrs ? this.attrs[name] : null; },
    hasAttribute(name) { return name in this.attrs; },
    append(...nodes) { this.children.push(...nodes); },
    replaceWith(node) { this.replacedBy = node; },
    addEventListener() {},
  };
}
async function renderSlot(respond, attrs = {}) {
  const empty = element('a', {'data-sponsors-empty': ''});
  const slot = element('div', {'data-sponsors-slot': '', 'data-sponsors-src': '/assets/data/sponsors.json', 'data-sponsors-tiers': SIDEBAR_TIERS, ...attrs});
  slot.querySelector = selector => selector === '[data-sponsors-empty]' ? empty : null;
  const requests = [];
  const context = {
    URL, location: {origin: 'https://sceneview.dev'},
    fetch: url => { requests.push(url); return respond(); },
    document: {
      createElement: tag => element(tag),
      querySelectorAll: selector => [slot].filter(el => !selector.includes(':not([data-sponsors-ready])') || !el.hasAttribute('data-sponsors-ready')),
    },
  };
  vm.createContext(context);
  vm.runInContext(read(SCRIPT), context);
  vm.runInContext(read(SCRIPT), context); // Material's instant navigation runs it again.
  for (let i = 0; i < 5; i++) await new Promise(resolve => setImmediate(resolve));
  return {list: empty.replacedBy, requests};
}
const json = data => () => Promise.resolve({ok: true, json: () => Promise.resolve(data)});

test('the sidebar slot shows Gold logos only', async () => {
  const {list} = await renderSlot(json({version: 1, sponsors: [
    {name: 'Silver Co', tier: 'silver', url: 'https://silver.example', logo: 'https://sceneview.dev/assets/sponsors/silver.png'},
    {name: 'Gold Co', tier: 'gold', url: 'https://gold.example', logo: 'https://sceneview.dev/assets/sponsors/gold.png'},
  ]}));
  assert.deepEqual(list.children.map(item => item.dataset.tier), ['gold']);
  assert.equal(list.children[0].children[0].children[0].alt, 'Gold Co');
  // Silver sponsors alone leave the empty state.
  const silverOnly = await renderSlot(json({version: 1, sponsors: [{name: 'Silver Co', tier: 'silver', url: 'https://silver.example'}]}));
  assert.equal(silverOnly.list, undefined);
});

test('the slot keeps its empty state when the list is empty or unreachable', async () => {
  for (const respond of [
    json({version: 1, updated: '2026-12-09', source: 'https://opencollective.com/sceneview', becomeSponsorUrl: 'https://opencollective.com/sceneview/contribute', sponsors: []}),
    json({version: 1, sponsors: [{name: ' ', tier: 'gold'}, {name: 'No tier'}]}),
    json({version: 2, sponsors: [{name: 'Future format', tier: 'gold', url: 'https://f.example'}]}),
    json({gold: [{name: 'Old format', url: 'https://o.example'}]}),
    () => Promise.resolve({ok: false, json: () => Promise.reject(new Error('404'))}),
    () => Promise.reject(new TypeError('offline')),
  ]) {
    const {list, requests} = await renderSlot(respond);
    assert.deepEqual(requests, ['/assets/data/sponsors.json']);
    assert.equal(list, undefined);
  }
  const offsite = await renderSlot(json({version: 1, sponsors: [{name: 'A', tier: 'gold', url: 'https://a.example', logo: 'https://sceneview.dev/a.png'}]}), {'data-sponsors-src': 'https://example.com/sponsors.json'});
  assert.deepEqual(offsite.requests, []);
});

test('a slot with several tiers lists them in order, with safe links and self-hosted logos only', async () => {
  const {list} = await renderSlot(json({version: 1, sponsors: [
    {name: 'Silver Co', tier: 'silver', url: 'javascript:alert(1)', logo: 'https://tracker.example/pixel.png'},
    {name: 'Gold Co', tier: 'gold', url: 'https://gold.example', logo: 'https://sceneview.dev/assets/sponsors/gold.png'},
  ]}), {'data-sponsors-tiers': 'gold silver'});
  assert.equal(list.tag, 'ul');
  assert.deepEqual(list.children.map(item => item.dataset.tier), ['gold', 'silver']);
  const [gold, silver] = list.children.map(item => item.children[0]);
  assert.equal(gold.tag, 'a');
  assert.equal(gold.href, 'https://gold.example/');
  assert.match(gold.rel, /\bsponsored\b/);
  assert.equal(gold.children[0].tag, 'img');
  assert.equal(gold.children[0].src, 'https://sceneview.dev/assets/sponsors/gold.png');
  assert.equal(gold.children[0].alt, 'Gold Co');
  assert.equal(silver.tag, 'span');
  assert.equal(silver.href, undefined);
  assert.deepEqual(silver.children, []);
  assert.equal(silver.textContent, 'Silver Co');
});

test('the sponsors page keeps the anchor SPONSORS.md links to and leaves tier benefits to Open Collective', () => {
  const page = read('website-static/sponsors.html');
  const ids = new Set([...page.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]));
  for (const [, fragment] of read('.github/SPONSORS.md').matchAll(/sceneview\.dev\/sponsors\.html#([\w-]+)/g)) assert.ok(ids.has(fragment), `#${fragment}`);
  // Placements (home page, demo apps, docs sidebar, README) are written once, on Open Collective.
  const text = page.replace(/<script[\s\S]*?<\/script>/g, '').replace(/<[^>]+>/g, ' ');
  assert.doesNotMatch(text, /\b(?:gold|silver)\b|sidebar|home page/i);
  for (const plan of JSON.parse(read('website-static/funding.json')).funding.plans.filter(plan => /sponsor/.test(plan.guid)))
    assert.doesNotMatch(plan.description, /sidebar|home page|README|demo app/i, plan.guid);
});
