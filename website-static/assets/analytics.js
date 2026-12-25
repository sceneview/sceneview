/*
 * SceneView website analytics — the ONE GA4 loader for every static page.
 *
 * GA4 Property: SceneView Website | Stream ID: 14357002837 | Measurement ID: G-HX1JWGSMTH
 *
 * Why a shared file instead of a copy-pasted inline snippet: the tag used to live inline
 * in `index.html` only, so 15 of the 16 static pages — playground, showcase, docs, web,
 * privacy, the /preview/ viewer, the /go/ hub — reported nothing at all. One file means
 * one measurement id, one event vocabulary, and no page can drift out of the funnel.
 *
 * Load it SYNCHRONOUSLY (`<script src="/assets/analytics.js"></script>`, no `defer`,
 * no `async`) from every page's `<head>`. The `/go/*` redirect interstitials call
 * `gtag()` from their own inline script right after this one, so `gtag` must already be
 * defined when their script runs. The gtag *library* is still fetched asynchronously —
 * only the tiny dataLayer shim is synchronous.
 *
 * CSP: every static page ships `script-src 'self' 'unsafe-inline' …
 * https://www.googletagmanager.com`, so both this 'self' file and the googletagmanager
 * library it injects are allowed. `connect-src` already lists google-analytics.com.
 *
 * This file instruments the WEBSITE only. The SceneView SDK itself ships no telemetry —
 * never import analytics into a library module. The demo apps measure through their own
 * Firebase project, disclosed separately in privacy.html; nothing here is shared with it.
 */
(function () {
  'use strict';

  var MEASUREMENT_ID = 'G-HX1JWGSMTH';

  // Honour the browser's opt-out signals BEFORE anything is fetched — privacy.html
  // promises it, so it has to be true in code: Do Not Track (`navigator.doNotTrack`,
  // legacy `window.doNotTrack` / `navigator.msDoNotTrack`) and Global Privacy Control.
  // When opted out, `gtag` stays a stub that still runs `event_callback` so the /go/*
  // interstitials redirect immediately instead of waiting for their timeout.
  // A visitor sent on from the old address (sceneview.github.io, see theme.js) carries the
  // origin of the page that sent them in `sv_from`: it becomes the referrer reported below, and
  // leaves the address bar before anything reads it, opted out or not. The browser's own
  // referrer is then the old address, which sent nobody: with no `sv_from`, the visit is direct.
  var OLD_HOST = 'sceneview.github.io';
  var referrerHost = '';
  try { referrerHost = document.referrer ? new URL(document.referrer).hostname : ''; } catch (e) { /* not a URL */ }
  var cameThroughOldHost = referrerHost === OLD_HOST;
  var carriedReferrer = '';
  try {
    if (/(^\?|&)sv_from=/.test(window.location.search)) {
      var kept = [], carried = null;
      window.location.search.slice(1).split('&').forEach(function (part) {
        if (part.indexOf('sv_from=') === 0) { if (carried === null) carried = part.slice(8); }
        else if (part) kept.push(part);
      });
      window.history.replaceState(window.history.state, '', window.location.pathname + (kept.length ? '?' + kept.join('&') : '') + window.location.hash);
      // Believed only on arrival from the old address (or with no referrer at all), and only
      // as a bare origin: scheme, host, and a single slash.
      if (cameThroughOldHost || !referrerHost) {
        var value = decodeURIComponent(carried);
        var from = new URL(value);
        if (/^(https?|android-app):$/.test(from.protocol) && from.host && !from.username && !from.password &&
            from.protocol + '//' + from.host + '/' === value) carriedReferrer = value;
      }
    }
  } catch (e) { /* no history, or a value that is not a URL: nothing is carried */ }

  var optedOut =
    navigator.doNotTrack === '1' || window.doNotTrack === '1' ||
    navigator.msDoNotTrack === '1' || navigator.globalPrivacyControl === true;
  // On the old address the page is about to leave for sceneview.dev (theme.js), which counts
  // it: counting it here as well would count it twice.
  var leaving = window.location.hostname === 'sceneview.github.io' && window.top === window.self;
  if (optedOut || leaving) {
    window.gtag = function () {
      var params = arguments[2];
      // Leaving, the page is already on its way to sceneview.dev, where a /go/* page counts
      // its visit and moves on: moving on from here as well would race that.
      if (!leaving && params && typeof params.event_callback === 'function') params.event_callback();
    };
    return;
  }

  window.dataLayer = window.dataLayer || [];
  function gtag() { window.dataLayer.push(arguments); }
  window.gtag = gtag;

  // Cookie-free counting. With analytics storage denied (as from #5456), GA4 receives
  // cookieless pings but leaves them out of every report unless the property qualifies for
  // consent modeling, which a site this size never does: from 6 December the site's pages
  // reported no session at all. So analytics storage is granted, and nothing is stored:
  // each page draws a random client id that is never written anywhere and is passed to the
  // tag, the tag's `_ga` cookie writes are dropped, and each of its `_ga` reads gets a fresh
  // random value (a fixed one makes the tag send nothing, checked in Chrome). Every page view is
  // counted on its own; GA4's users and sessions then mean page views. Advertising storage
  // and signals stay denied. The approach is mySociety's (github.com/mysociety/cookieless_ga4).
  // `client_storage: 'none'` would be simpler, but GA4 ignores it and still sets `_ga`.
  // Visitors from before 6 December may still hold the tag's two-year `_ga` cookies: they are
  // hidden from the tag (it would reuse them) and expired, on every domain the tag may have used.
  function randomId() { return Math.floor(1e9 * Math.random()) + '.' + Math.floor(1e9 * Math.random()); }
  var jar = typeof Document !== 'undefined' && Object.getOwnPropertyDescriptor(Document.prototype, 'cookie');
  var cookieFree = !!(jar && jar.get && jar.set);
  // A sandboxed frame without allow-same-origin cannot read cookies: analytics storage stays denied.
  try { if (cookieFree) jar.get.call(document); } catch (e) { cookieFree = false; }
  if (cookieFree) {
    var withoutGa = function () {
      return jar.get.call(document).split(';').filter(function (pair) {
        return pair.trim() && !/^\s*_ga/.test(pair);
      }).join(';');
    };
    jar.get.call(document).split(';').forEach(function (pair) {
      var name = pair.split('=')[0].trim();
      if (!/^_ga/.test(name)) return;
      var labels = location.hostname.split('.');
      jar.set.call(document, name + '=; Max-Age=0; path=/');
      for (var i = 0; i < labels.length - 1; i++) {
        jar.set.call(document, name + '=; Max-Age=0; path=/; domain=' + labels.slice(i).join('.'));
      }
    });
    Object.defineProperty(document, 'cookie', {
      configurable: true,
      get: function () {
        var cookies = withoutGa();
        return (cookies.trim() ? cookies + '; ' : '') + '_ga=GA1.1.' + randomId();
      },
      set: function (value) {
        if (!/^\s*_ga/.test(String(value))) jar.set.call(document, value);
      }
    });
  }

  // GA4 also sends a page view when a page changes its address without reloading (the docs'
  // instant navigation; a theme switch on a page whose address carries `?theme=`), with the
  // address as it is, and names the page before as the referrer. So its requests are rewritten
  // on their way out: no page or referrer address in them keeps a query string or fragment,
  // since viewer `?url=` model links may carry temporary signatures. The deploy's real-browser
  // test checks it against the live tag.
  function bare(address) {
    var cut = address.search(/[?#]/);
    return cut < 0 ? address : address.slice(0, cut);
  }
  // GA4's site search also reads `q` and the like from the real address and sends it as
  // `view_search_results`; its term goes too (the docs count searches with their own event).
  // An outbound click reports the link it followed: one that hands a model to an app or another
  // viewer (`?url=…&name=…`) names that model, so its query goes as well.
  function withoutQueries(params) {
    var cleaned = params.replace(/(^|&)(dl|dr|ep\.link_url)=([^&\n]*)/g, function (all, lead, key, value) {
      try {
        var address = decodeURIComponent(value);
        if (key === 'ep.link_url' && !/[?&](url|model|name|usdz)=/.test(address)) return all;
        return lead + key + '=' + encodeURIComponent(bare(address));
      } catch (e) { return lead + key + '='; }
    });
    if (!/(^|&)en=view_search_results(&|$)/.test(cleaned)) return cleaned;
    return cleaned.replace(/(^|&)ep\.search_term=[^&\n]*/g, '').replace(/^&/, '');
  }
  function isHit(url) {
    return typeof url === 'string' && /^https:\/\/([a-z0-9-]+\.)*(google-analytics\.com|analytics\.google\.com)\/g\/collect/.test(url);
  }
  function cleanHit(url) {
    var query = url.indexOf('?');
    return query < 0 ? url : url.slice(0, query + 1) + withoutQueries(url.slice(query + 1));
  }
  function cleanBody(body) {
    return typeof body === 'string' ? body.split('\n').map(withoutQueries).join('\n') : body;
  }
  if (navigator.sendBeacon) {
    var beacon = navigator.sendBeacon;
    navigator.sendBeacon = function (url, data) {
      if (isHit(url)) return beacon.call(navigator, cleanHit(url), cleanBody(data));
      return beacon.apply(navigator, arguments);
    };
  }
  // Where neither transport works, the tag falls back to an image request.
  var imageSrc = typeof HTMLImageElement !== 'undefined' && Object.getOwnPropertyDescriptor(HTMLImageElement.prototype, 'src');
  if (imageSrc && imageSrc.set) {
    Object.defineProperty(HTMLImageElement.prototype, 'src', {
      configurable: true,
      enumerable: imageSrc.enumerable,
      get: imageSrc.get,
      set: function (value) { imageSrc.set.call(this, isHit(value) ? cleanHit(value) : value); }
    });
  }
  if (window.fetch) {
    var fetchFirst = window.fetch;
    window.fetch = function (resource, init) {
      if (isHit(resource)) {
        if (init && typeof init.body === 'string') init = Object.assign({}, init, {body: cleanBody(init.body)});
        return fetchFirst.call(window, cleanHit(resource), init);
      }
      return fetchFirst.apply(window, arguments);
    };
  }

  // Queue this before the library loads or any config/event can send measurement.
  // https://developers.google.com/tag-platform/security/guides/consent
  // Analytics storage is granted only where the cookie guard above is in place; elsewhere it
  // stays denied, so the tag can never store anything.
  gtag('consent', 'default', {
    analytics_storage: cookieFree ? 'granted' : 'denied',
    ad_storage: 'denied',
    ad_user_data: 'denied',
    ad_personalization: 'denied'
  });

  // Fetch the tag library. `async` keeps it off the critical path; queued dataLayer
  // calls are replayed once it lands.
  var tag = document.createElement('script');
  tag.async = true;
  tag.src = 'https://www.googletagmanager.com/gtag/js?id=' + MEASUREMENT_ID;
  (document.head || document.documentElement).appendChild(tag);

  // Coarse content grouping so the funnel can be read per surface in GA4 without
  // hand-maintaining a page list.
  function contentGroup(path) {
    if (path.indexOf('/go/') === 0) return 'go';
    if (path.indexOf('/preview/') === 0 ||
        path.indexOf('/embed/') === 0 ||
        path.indexOf('/open/') === 0 ||
        path === '/view' || path === '/view.html' ||
        path.indexOf('/rerun/') === 0) return 'viewer';
    return 'website';
  }

  // No `page_title` here, on purpose. This file runs from a synchronous <script> that
  // sits ABOVE <title> in every page's <head>, so `document.title` is still empty at this
  // point, and passing it pinned an empty title on every hit (#4552). Left alone, the tag
  // library reads the title itself when it sends the hit, after the document has one.
  //
  // Each page view's settings: a fresh id that is never stored (see above), and the page's
  // and the referring page's addresses without query string or fragment, so viewer `?url=`
  // model links (which may carry temporary signatures) or API tokens never reach analytics.
  // The tag reads `document.referrer` itself otherwise, query string included.
  function pageConfig(referrer) {
    var here = new URL(window.location.href);
    var page = {
      content_group: contentGroup(here.pathname),
      // First-party measurement only — no Google Signals, no ad personalisation. This is
      // what lets privacy.html say "no advertising features are enabled".
      allow_google_signals: false,
      allow_ad_personalization_signals: false,
      client_id: randomId(),
      // A `_ga` cookie that got past the guard anyway would last a second.
      cookie_expires: 1,
      page_location: here.origin + here.pathname
    };
    // Always set: left out or empty, the tag would read `document.referrer` itself, query
    // string included. An empty one is sent as no referrer, a direct visit (checked in Chrome).
    page.page_referrer = '';
    try {
      if (referrer) {
        var from = new URL(referrer);
        // Not `origin`: an app referrer (android-app://package/) has none.
        page.page_referrer = from.protocol + '//' + from.host + from.pathname;
      }
    } catch (e) { /* not a URL: no referrer */ }
    return page;
  }

  gtag('js', new Date());
  gtag('config', MEASUREMENT_ID, pageConfig(carriedReferrer || (cameThroughOldHost ? '' : document.referrer)));
  // Pages that change without a load (the docs' instant navigation) are counted by GA4's
  // enhanced measurement on each history change, checked in Chrome: with this page's id, held
  // in memory only (privacy.html says so), and the new address, cleaned as above. A second
  // `config` sends nothing, so there is no per-navigation call here.

  function onReady(fn) {
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', fn);
    } else {
      fn();
    }
  }

  function each(selector, fn) {
    var nodes = document.querySelectorAll(selector);
    Array.prototype.forEach.call(nodes, fn);
  }

  onReady(function () {
    // Tab switches on the landing page.
    each('[data-tab]', function (tab) {
      tab.addEventListener('click', function () {
        gtag('event', 'tab_click', { tab_name: this.dataset.tab });
      });
    });

    // Adoption CTAs: repo, MCP install links, Discord, npm, and the web demo (the site's
    // "try it in the browser" destination since the playground was retired; an internal
    // link, so GA4's outbound-click measurement never sees it).
    each('a[href*="github.com/sceneview"], a[href*="cursor://"], a[href*="vscode:mcp"], a[href*="discord"], a[href*="npmjs"], ' +
         'a[href^="/web-demo/"], a[href^="https://sceneview.dev/web-demo/"]',
      function (link) {
        link.addEventListener('click', function () {
          gtag('event', 'cta_click', {
            link_url: this.href,
            link_text: (this.textContent || '').trim()
          });
        });
      });

    // Donation funnel. `github.com/sponsors/sceneview` does NOT match the
    // `github.com/sceneview` selector above, so the donation CTAs were the links
    // on the site with zero attribution. Open Collective is listed first because
    // it is where the site now sends people, GitHub Sponsors second, and there
    // is no third destination — a `polar.sh` selector sat here for a platform
    // no page has linked to for a long time. These selectors are disjoint from
    // the `cta_click` ones: no double counting.
    each('a[href*="opencollective.com"], a[href*="github.com/sponsors"]', function (link) {
      link.addEventListener('click', function () {
        gtag('event', 'outbound_click', {
          link_url: this.href,
          link_text: (this.textContent || '').trim(),
          link_domain: this.hostname,
          transport_type: 'beacon'
        });
      });
    });

    // Named calls to action (data-track): the home's quickstart, playground, the apps built
    // on SceneView and SceneView for teams. Disjoint from the selectors above: none of
    // those links carries data-track.
    each('a[data-track]', function (link) {
      link.addEventListener('click', function () {
        gtag('event', 'cta_click', {
          cta_name: this.dataset.track,
          link_url: this.href,
          link_text: (this.textContent || '').trim(),
          transport_type: 'beacon'
        });
      });
    });

    // Install-command copies.
    each('.code-block', function (block) {
      block.addEventListener('click', function () {
        gtag('event', 'code_copy', {
          code_snippet: (this.textContent || '').substring(0, 100)
        });
      });
    });
  });
})();
