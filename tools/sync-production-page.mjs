#!/usr/bin/env node
// Sync static fallback markup in website-static/production.html from website-static/assets/data/apps.json.
// Usage:
//   node tools/sync-production-page.mjs          # update production.html in place
//   node tools/sync-production-page.mjs --check  # exit 1 if production.html is out of sync
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const appsPath = resolve(repoRoot, 'website-static/assets/data/apps.json');
const pagePath = resolve(repoRoot, 'website-static/production.html');

const escape = (text) => String(text)
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;');
const escapeAttr = (text) => escape(text).replace(/"/g, '&quot;');

export function renderClip(app) {
  const v = app.video;
  const aspect = v.aspect === 'portrait' ? 'portrait' : 'landscape';
  const primary = app.links[0];
  const check = primary?.check || '';
  const playUrl = primary?.url || '';
  const playLabel = /^https:\/\/play\.google\.com\//.test(playUrl)
    ? `${primary.name} on Google Play`
    : app.evidence.startsWith('Public conference')
      ? `${primary.name} conference talk`
      : `${primary.name} dependency source`;

  let stageHtml = '';
  let extraLinks = '';
  if (v.type === 'youtube') {
    const label = `${app.name} ${v.feature} official video`;
    const duration = v.duration ? `<span class="prod-duration">${escape(v.duration)}</span>` : '';
    stageHtml = [
      `<button type="button" class="prod-play" data-yt-id="${escapeAttr(v.id)}" data-yt-title="${escapeAttr(label)}" aria-label="${escapeAttr(`Play ${label} from YouTube (no cookies before click)`)}">`,
      `<img class="prod-poster" src="${escapeAttr(v.poster)}" width="${v.posterWidth}" height="${v.posterHeight}" alt="${escapeAttr(v.posterAlt)}" decoding="async">`,
      `<span class="prod-scrim" aria-hidden="true"></span>`,
      `<span class="prod-stage-bar" aria-hidden="true">`,
      `<span class="prod-play-pill"><span class="prod-play-icon"><svg viewBox="0 0 24 24" fill="currentColor"><polygon points="6,4 20,12 6,20"/></svg></span><span>Play official video</span>${duration}</span>`,
      `<span class="prod-privacy-hint">youtube-nocookie.com · No cookies before click</span>`,
      `</span>`,
      `</button>`,
    ].join('\n');
    extraLinks = `\n<a class="prod-link prod-link--secondary" href="https://www.youtube.com/watch?v=${escapeAttr(v.id)}" target="_blank" rel="noopener">Watch on YouTube</a>\n<button type="button" class="prod-unload" hidden>Close video</button>`;
  } else if (v.type === 'video') {
    const sources = [];
    if (v.webm) sources.push(`<source src="${escapeAttr(v.webm)}" type="video/webm">`);
    if (v.src) sources.push(`<source src="${escapeAttr(v.src)}" type="video/mp4">`);
    stageHtml = [
      `<video class="prod-video" muted loop playsinline preload="none" poster="${escapeAttr(v.poster)}" width="${v.posterWidth}" height="${v.posterHeight}" aria-label="${escapeAttr(v.posterAlt)}">${sources.join('')}</video>`,
      `<button type="button" class="prod-loop-toggle" aria-pressed="false" aria-label="${escapeAttr(`Play ${app.name} app video`)}">Play</button>`,
    ].join('\n');
  } else {
    throw new Error(`Unsupported video type for ${app.name}: ${v.type}`);
  }

  const badges = [
    v.verification ? `<span class="prod-badge prod-badge--verified">${escape(v.verification)}</span>` : '',
    v.category ? `<span class="prod-badge">Android · ${escape(v.category)}</span>` : '',
  ].filter(Boolean).join('');

  const proofHtml = check ? `\n<div class="prod-proof"><small class="app-check">${escape(check)}</small></div>` : '';

  return [
    `<article class="prod-clip" id="clip-${escapeAttr(v.slug)}" data-video-type="${escapeAttr(v.type)}" data-aspect="${aspect}">`,
    `<div class="prod-stage">`,
    stageHtml,
    `</div>`,
    `<div class="prod-body">`,
    `<div class="prod-badges">${badges}</div>`,
    `<h3>${escape(app.name)}</h3>`,
    `<p class="prod-feature">${escape(v.feature)}</p>`,
    `<p class="prod-summary">${escape(v.summary)}</p>${proofHtml}`,
    `<div class="prod-links">`,
    `<a class="prod-link" href="${escapeAttr(playUrl)}">${escape(playLabel)}</a>${extraLinks}`,
    `</div>`,
    `</div>`,
    `</article>`,
  ].join('\n');
}

export function renderCard(app) {
  const logos = app.links.filter((link) => link.logo?.endsWith('.svg'));
  const logoSlot = logos.length
    ? `<div class="app-logo">${logos.map((logo) =>
        `<img src="${escapeAttr(logo.logo)}" width="${logo.logoWidth}" height="${logo.logoHeight}" alt="${escapeAttr(logo.name)}" loading="lazy">`
      ).join('')}</div>`
    : '';
  const destinations = app.links.map((item) => {
    const label = /^https:\/\/play\.google\.com\//.test(item.url)
      ? `${item.name} on Google Play`
      : app.evidence.startsWith('Public conference')
        ? `${item.name} conference talk`
        : `${item.name} dependency source`;
    const check = item.check ? `<small class="app-check">${escape(item.check)}</small>` : '';
    return `<a href="${escapeAttr(item.url)}">${escape(label)}</a>${check}`;
  });
  if (app.video?.slug) {
    const jumpLabel = app.video.feature ? `Watch ${app.video.feature} video` : `Watch ${app.name} in motion`;
    destinations.push(`<a class="app-video-jump" href="#clip-${escapeAttr(app.video.slug)}">${escape(jumpLabel)}</a>`);
  }
  return `<article class="card app-card">${logoSlot}<h3>${escape(app.name)}</h3><p class="note">${escape(app.evidence)}</p><div class="app-destinations">${destinations.join('')}</div></article>`;
}

export function syncProductionHtml(html, apps) {
  const publicApps = apps.filter((app) => !app.homeOnly);
  const videoApps = publicApps.filter((app) => app.video);
  const reelHtml = videoApps.map(renderClip).join('\n');
  const gridHtml = publicApps.map(renderCard).join('\n');

  let updated = html.replace(
    /(<div class="prod-reel" data-app-videos>)[\s\S]*?(<\/div>\n<\/section>)/,
    `$1\n${reelHtml}\n$2`
  );
  updated = updated.replace(
    /(<section class="app-grid" id="adoption" data-apps>)[\s\S]*?(<\/section>)/,
    `$1\n${gridHtml}\n$2`
  );
  updated = updated.replace(
    /Browse all \d+ entries/,
    `Browse all ${publicApps.length} entries`
  );
  return updated;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const check = process.argv.includes('--check');
  const apps = JSON.parse(readFileSync(appsPath, 'utf8'));
  const current = readFileSync(pagePath, 'utf8');
  const expected = syncProductionHtml(current, apps);
  if (check) {
    if (current !== expected) {
      console.error('website-static/production.html is out of sync with website-static/assets/data/apps.json. Run: node tools/sync-production-page.mjs');
      process.exit(1);
    }
    console.log(`production.html is in sync with apps.json (${apps.filter(a => !a.homeOnly && a.video).length} videos, ${apps.filter(a => !a.homeOnly).length} entries).`);
  } else {
    writeFileSync(pagePath, expected);
    console.log('Updated website-static/production.html from website-static/assets/data/apps.json.');
  }
}
