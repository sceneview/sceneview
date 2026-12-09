// The site's 404 page sends links that lost their target somewhere real.
// Older API reference versions are no longer hosted on sceneview.dev: only `latest` and the last
// minor releases stay. GitHub Pages answers a missing page with this site's 404.html, which loads
// this script. A versioned page goes to the same page of the current reference. When the current
// reference has no such page, the 404 says so and links the current module reference and the
// version's own reference, published on Maven Central as a javadoc JAR (zipped HTML).
(function (root) {
  'use strict';
  var MODULES = /^(sceneview|arsceneview)$/;
  var VERSION = /^\d+\.\d+\.\d+$/;

  // Site assets removed because no page used them: a doc screenshot or illustration goes to the
  // docs, a home-page scene asset to the home page.
  var RETIRED = [
    [/^\/docs\/(screenshots|assets\/images)\//, '/docs/'],
    [/^\/(assets\/home\/scene|environments\/places|environments\/sky)\/|^\/assets\/demos\/materials\.webp$/, '/'],
  ];

  function target(pathname, search, hash) {
    for (var i = 0; i < RETIRED.length; i++) if (RETIRED[i][0].test(pathname)) return RETIRED[i][1];
    var m = /^\/api\/sceneview\/(\d+\.\d+\.\d+)(?:\/(sceneview|arsceneview))?(\/.*)?$/.exec(pathname);
    if (!m) return null;
    var mod = m[2] || 'sceneview';
    var rest = m[2] ? (m[3] || '/') : '/';
    return '/api/sceneview/latest/' + mod + rest + '?from=' + m[1] + (hash || '');
  }

  function archived(pathname, search) {
    var m = /^\/api\/sceneview\/latest\/(sceneview|arsceneview)(?:\/|$)/.exec(pathname);
    if (!m) return null;
    var from = new URLSearchParams(search || '').get('from');
    if (!from || !VERSION.test(from) || !MODULES.test(m[1])) return null;
    return {
      version: from,
      module: m[1],
      current: '/api/sceneview/latest/' + m[1] + '/',
      jar: 'https://repo1.maven.org/maven2/io/github/sceneview/' + m[1] + '/' + from + '/' + m[1] + '-' + from + '-javadoc.jar',
    };
  }

  function note(doc, info) {
    var p = doc.getElementById('api-archive-note');
    if (!p) return;
    var link = function (href, text) {
      var a = doc.createElement('a');
      a.href = href;
      a.textContent = text;
      return a;
    };
    p.textContent = '';
    p.append(
      'The API reference of SceneView ' + info.version + ' is no longer hosted here, and this page is not in the current reference. Open the ',
      link(info.current, 'current ' + info.module + ' API reference'),
      ', or download the ' + info.version + ' reference from Maven Central (',
      link(info.jar, 'javadoc JAR, HTML inside'),
      ').'
    );
    p.hidden = false;
  }

  function run(win) {
    var loc = win.location;
    var next = target(loc.pathname, loc.search, loc.hash);
    if (next) {
      loc.replace(next);
      return 'redirect';
    }
    var info = archived(loc.pathname, loc.search);
    if (!info) return null;
    var doc = win.document;
    if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', function () { note(doc, info); });
    else note(doc, info);
    return 'note';
  }

  if (typeof module === 'object' && module.exports) module.exports = { target: target, archived: archived, note: note, run: run };
  else run(root);
})(this);
