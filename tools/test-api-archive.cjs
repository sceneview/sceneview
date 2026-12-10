'use strict';
// Older API reference versions leave sceneview.dev (only `latest` and the last minor releases stay
// hosted). The site's 404 page must send every versioned API link somewhere real.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const root = path.join(__dirname, '..');
const read = (p) => fs.readFileSync(path.join(root, p), 'utf8');
const archive = require(path.join(root, 'website-static/assets/api-archive.js'));

function stubWindow(href) {
  const url = new URL(href);
  const replaced = [];
  const note = { hidden: true, textContent: '', children: [], append(...parts) { this.children.push(...parts); } };
  const document = {
    readyState: 'complete',
    getElementById: (id) => (id === 'api-archive-note' ? note : null),
    createElement: () => ({ href: '', textContent: '' }),
    addEventListener() { throw new Error('DOM already loaded'); },
  };
  return {
    replaced,
    note,
    win: { document, location: { pathname: url.pathname, search: url.search, hash: url.hash, replace: (to) => replaced.push(to) } },
  };
}

test('a versioned API page goes to the same page of the current reference', () => {
  const cases = [
    ['/api/sceneview/4.10.0/sceneview/sceneview/io.github.sceneview.node/-model-node/index.html',
      '/api/sceneview/latest/sceneview/sceneview/io.github.sceneview.node/-model-node/index.html?from=4.10.0'],
    ['/api/sceneview/4.55.0/arsceneview/arsceneview/io.github.sceneview.ar/-a-r-scene-view.html',
      '/api/sceneview/latest/arsceneview/arsceneview/io.github.sceneview.ar/-a-r-scene-view.html?from=4.55.0'],
    ['/api/sceneview/4.16.10/sceneview/', '/api/sceneview/latest/sceneview/?from=4.16.10'],
    ['/api/sceneview/4.16.10/sceneview', '/api/sceneview/latest/sceneview/?from=4.16.10'],
    ['/api/sceneview/4.8.0/', '/api/sceneview/latest/sceneview/?from=4.8.0'],
    ['/api/sceneview/4.8.0', '/api/sceneview/latest/sceneview/?from=4.8.0'],
  ];
  for (const [from, to] of cases) {
    const w = stubWindow(`https://sceneview.dev${from}`);
    assert.equal(archive.run(w.win), 'redirect', from);
    assert.deepEqual(w.replaced, [to], from);
  }
  const anchored = stubWindow('https://sceneview.dev/api/sceneview/4.10.0/sceneview/sceneview/io.github.sceneview/-scene-view.html#123');
  archive.run(anchored.win);
  assert.deepEqual(anchored.replaced, ['/api/sceneview/latest/sceneview/sceneview/io.github.sceneview/-scene-view.html?from=4.10.0#123']);
});

test('a page missing from the current reference says why and links the version archive', () => {
  const w = stubWindow('https://sceneview.dev/api/sceneview/latest/arsceneview/arsceneview/io.github.sceneview.ar.node/-gone.html?from=4.10.0');
  assert.equal(archive.run(w.win), 'note');
  assert.deepEqual(w.replaced, [], 'no second redirect, so no loop');
  assert.equal(w.note.hidden, false);
  const text = w.note.children.map((c) => (typeof c === 'string' ? c : c.textContent)).join('');
  assert.match(text, /^The API reference of SceneView 4\.10\.0 is no longer hosted here, and this page is not in the current reference\./);
  const links = w.note.children.filter((c) => typeof c !== 'string').map((c) => c.href);
  assert.deepEqual(links, [
    '/api/sceneview/latest/arsceneview/',
    'https://repo1.maven.org/maven2/io/github/sceneview/arsceneview/4.10.0/arsceneview-4.10.0-javadoc.jar',
  ]);
});

test('anything else on the 404 page is left alone', () => {
  for (const href of [
    'https://sceneview.dev/not-a-page',
    'https://sceneview.dev/api/sceneview/latest/sceneview/missing.html',
    'https://sceneview.dev/api/sceneview/latest/sceneview/missing.html?from=<script>',
    'https://sceneview.dev/api/sceneview/latest/sceneview/missing.html?from=4.10',
    'https://sceneview.dev/api/sceneview/latest/other/missing.html?from=4.10.0',
    'https://sceneview.dev/api/sceneview/v4.10.0/sceneview/',
    'https://sceneview.dev/docs/api/sceneview/4.10.0/',
  ]) {
    const w = stubWindow(href);
    assert.equal(archive.run(w.win), null, href);
    assert.deepEqual(w.replaced, [], href);
    assert.equal(w.note.hidden, true, href);
  }
});

test('the 404 page loads the archive script first and has the hidden note', () => {
  const page = read('website-static/404.html');
  // docs.yml prepares website-static in place before this runs: the deploy's ?v= is on both URLs there.
  assert.match(page, /<script src="\/assets\/api-archive\.js(?:\?v=[\w.]+)?"><\/script>\s*<script src="\/assets\/theme\.js(?:\?v=[\w.]+)?"><\/script>/);
  assert.match(page, /<p class="api-archive-note" id="api-archive-note" hidden><\/p>/);
  const script = read('website-static/assets/api-archive.js');
  assert.doesNotMatch(script, /innerHTML|eval\(|document\.write/);
});

test('a removed site asset goes to the docs or the home page', () => {
  const cases = [
    ['/docs/screenshots/camera-manipulator.png', '/docs/'],
    ['/docs/assets/images/v4-architecture.svg', '/docs/'],
    ['/assets/home/scene/ground-car.glb', '/'],
    ['/assets/demos/materials.webp', '/'],
    ['/environments/places/garden_ibl.ktx', '/'],
    ['/environments/sky/citrus_2k.jpg', '/'],
  ];
  for (const [from, to] of cases) {
    const w = stubWindow(`https://sceneview.dev${from}`);
    assert.equal(archive.run(w.win), 'redirect', from);
    assert.deepEqual(w.replaced, [to], from);
  }
  for (const other of ['/assets/demos/typo.webp', '/docs/quickstart/missing', '/environments/neutral_ibl.ktx.bak', '/assets/brand/x.png']) {
    const w = stubWindow(`https://sceneview.dev${other}`);
    assert.equal(archive.run(w.win), null, other);
  }
});
