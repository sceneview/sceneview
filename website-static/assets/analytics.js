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
  var optedOut =
    navigator.doNotTrack === '1' || window.doNotTrack === '1' ||
    navigator.msDoNotTrack === '1' || navigator.globalPrivacyControl === true;
  if (optedOut) {
    window.gtag = function () {
      var params = arguments[2];
      if (params && typeof params.event_callback === 'function') params.event_callback();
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
  var clientId = Math.floor(1e9 * Math.random()) + '.' + Math.floor(1e9 * Math.random());
  var jar = typeof Document !== 'undefined' && Object.getOwnPropertyDescriptor(Document.prototype, 'cookie');
  if (jar && jar.get && jar.set) {
    Object.defineProperty(document, 'cookie', {
      configurable: true,
      get: function () {
        var cookies = jar.get.call(document);
        return (cookies.trim() ? cookies + '; ' : '') + '_ga=GA1.1.' + Math.floor(1e9 * Math.random()) + '.' + Math.floor(1e9 * Math.random());
      },
      set: function (value) {
        if (!/^\s*_ga/.test(String(value))) jar.set.call(document, value);
      }
    });
  }

  // Queue this before the library loads or any config/event can send measurement.
  // https://developers.google.com/tag-platform/security/guides/consent
  gtag('consent', 'default', {
    analytics_storage: 'granted',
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
  function contentGroup() {
    var path = window.location.pathname;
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
  var config = {
    content_group: contentGroup(),
    // First-party measurement only — no Google Signals, no ad personalisation. This is
    // what lets privacy.html say "no advertising features are enabled".
    allow_google_signals: false,
    allow_ad_personalization_signals: false,
    // The page's own id (see above); a `_ga` cookie that got through anyway lasts a second.
    client_id: clientId,
    cookie_expires: 1
  };
  // Strip query strings and fragments across every page so viewer `?url=` model links
  // (which may carry temporary signatures) or API tokens never leak into analytics hits.
  config.page_location = window.location.origin + window.location.pathname;

  gtag('js', new Date());
  gtag('config', MEASUREMENT_ID, config);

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
