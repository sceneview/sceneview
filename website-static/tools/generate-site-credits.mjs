// Generate website-only credits from the shared catalogue and actual page assets.
// Run after changing models: SITE_ASSET_ROOT=<full checkout> node website-static/tools/generate-site-credits.mjs
import {readFileSync, writeFileSync, readdirSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const catalogue = JSON.parse(readFileSync(path.resolve(process.env.SITE_ASSET_ROOT || '.', 'assets/catalog.json'), 'utf8'));
function sources(dir) {
  return readdirSync(dir, {withFileTypes: true}).flatMap(entry => {
    const file = path.join(dir, entry.name);
    if (entry.isDirectory()) return ['assets', 'open', 'embed', 'preview'].includes(entry.name) ? sources(file) : [];
    return /\.(html|js)$/.test(entry.name) && !['credits.html', 'scene-gate.js'].includes(entry.name) ? [file] : [];
  });
}
const text = sources(root).map(file => readFileSync(file, 'utf8')).join('\n');
const referenced = new Set([...text.matchAll(/([\w-]+\.glb)\b/g)].map(match => match[1]));
const escape = value => String(value).replace(/[&<>"']/g, char => ({'&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'}[char]));
const models = catalogue.models.flatMap(model => {
  const files = [...new Set([...(model.shippedAs || []), ...Object.values(model.formats || {}).filter(format => format.file).map(format => path.basename(format.file))])].filter(file => referenced.has(file));
  return files.length ? [{...model, files}] : [];
}).sort((a, b) => a.name.localeCompare(b.name, 'en'));
const licenses = {
  'CC-BY-4.0': 'https://creativecommons.org/licenses/by/4.0/',
  'CC0-1.0': 'https://creativecommons.org/publicdomain/zero/1.0/',
};
// Phoenix: an existing real-model render supplied with the approved selection.
const posters = {phoenix_bird: '/assets/posters/phoenix-web.webp', animated_dragon: '/assets/posters/dragon-web.webp'};
const cards = models.map(model => {
  const filename = model.files[0].replace(/\.glb$/, '');
  const poster = posters[filename] || `/models/platforms/thumbnails/${filename}.webp`;
  const car = model.files.includes('CarConcept.glb');
  const author = car ? 'Khronos Group (CC0) and Darmstadt Graphics Group (CC BY 4.0)' : model.author;
  const license = car ? 'CC0 + CC-BY-4.0' : model.license;
  const licenseUrl = licenses[model.license] || model.sourceUrl;
  return `        <li class="credits-card app-card card">
          <img class="credits-card__thumb" src="${escape(poster)}" alt="" width="256" height="256" loading="lazy" decoding="async">
          <div class="credits-card__body">
            <h3 class="credits-card__name"><a href="${escape(model.sourceUrl)}" target="_blank" rel="noopener">${escape(model.name)}</a></h3>
            <p class="credits-card__author">by ${escape(author)}</p>
            <a class="credits-card__license badge" href="${escape(licenseUrl)}" target="_blank" rel="noopener license">${escape(license)}</a>
            <p class="credits-card__files">${model.files.map(file => `<code>${escape(file)}</code>`).join(', ')}</p>
          </div>
        </li>`;
}).join('\n');
const file = path.join(root, 'credits.html');
const html = readFileSync(file, 'utf8');
const block = `<!-- BEGIN GENERATED CREDITS: node website-static/tools/generate-site-credits.mjs. Do not edit by hand. -->
      <p class="credits-summary"><strong>${models.length} models</strong> shown on this website</p>
      <ul class="credits-grid app-grid">
${cards}
      </ul>
      <!-- END GENERATED CREDITS -->`;
const next = html.replace(/<!-- BEGIN GENERATED CREDITS:[\s\S]*?<!-- END GENERATED CREDITS -->/, block);
if (next === html && !html.includes(block)) throw new Error('Missing credits region');
if (process.argv.includes('--check')) {
  if (next !== html) throw new Error('Website credits are stale; run generate-site-credits.mjs');
} else writeFileSync(file, next);
console.log(`Generated credits for ${models.length} displayed models.`);
