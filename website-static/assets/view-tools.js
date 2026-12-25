/**
 * Shared UI controller for SceneView browser 3D tools:
 * /view.html, /stl-viewer/, and /convert/
 *
 * All parsing, inspection, rendering, and conversion run 100% locally in the
 * browser. Dropped files never leave the visitor's device.
 */
(function () {
  'use strict';

  var TOOLS = window.SVModelTools;
  if (!TOOLS) return;

  var VIEWER_SCRIPTS = ['/js/filament/filament.js', '/js/sceneview.js?v=4.82.1'];
  var THREEMF_SCRIPT = '/js/sceneview-web.js?v=4.79.0';
  var ARMV_PACKAGE = 'com.gorisse.thomas.arcamera';
  var ARMV_LINK_HOST = 'ar.sceneview.dev';
  var ARMV_PLAY_URL =
    'https://play.google.com/store/apps/details?id=' +
    ARMV_PACKAGE +
    '&referrer=utm_source%3Dsceneview%26utm_medium%3Dweb_tools%26utm_campaign%3Dchristmas_tools';
  var ARMV_APPSTORE_URL = 'https://apps.apple.com/app/id6790808866';

  var $ = function (id) { return document.getElementById(id); };

  var mode = (document.body && document.body.getAttribute('data-tool-mode')) || 'view';
  var currentState = null;
  var currentSourceType = 'local'; // 'local' | 'url' | 'sample'
  var currentRemoteUrl = null;
  var currentArchiveFiles = null;
  var currentArchiveModels = null;
  var currentBlobUrl = null;
  var currentUnit = 'mm';
  var currentScalePct = 100;
  var currentPlateId = 'bambu-p1s';
  var autoRotating = !(typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches);
  var loadGen = 0;

  var scriptState = {
    viewerPromise: null,
    threeMfPromise: null,
  };

  function trackToolEvent(name, params) {
    // Privacy guarantee: only count tool action and format category; never send file names, URLs, or dimensions.
    if (typeof window.gtag === 'function') {
      window.gtag('event', name, params || {});
    }
  }

  function loadScript(src) {
    return new Promise(function (resolve, reject) {
      var existing = document.querySelector('script[data-sv-src="' + src + '"]');
      if (existing && existing.dataset.loaded === '1') { resolve(); return; }
      var el = document.createElement('script');
      el.src = src;
      el.dataset.svSrc = src;
      el.onload = function () { el.dataset.loaded = '1'; resolve(); };
      el.onerror = function () { reject(new Error('Failed to load ' + src)); };
      document.head.appendChild(el);
    });
  }

  function ensureViewerScripts() {
    if (window.SceneView && typeof window.SceneView.create === 'function') {
      return Promise.resolve();
    }
    if (!scriptState.viewerPromise) {
      scriptState.viewerPromise = VIEWER_SCRIPTS.reduce(function (chain, src) {
        return chain.then(function () { return loadScript(src); });
      }, Promise.resolve());
    }
    return scriptState.viewerPromise;
  }

  function ensureThreeMfConverter() {
    if (window.sceneview && typeof window.sceneview.threeMfToGlb === 'function') {
      return Promise.resolve(window.sceneview);
    }
    if (!scriptState.threeMfPromise) {
      // filament.js must load first because sceneview-web.js expects global Filament.
      scriptState.threeMfPromise = ensureViewerScripts()
        .then(function () { return loadScript(THREEMF_SCRIPT); })
        .then(function () {
          if (!window.sceneview || typeof window.sceneview.threeMfToGlb !== 'function') {
            throw new Error('Could not initialize the 3MF converter.');
          }
          return window.sceneview;
        });
    }
    return scriptState.threeMfPromise;
  }

  function stageStudio() {
    return document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
  }

  function stageClearColor() {
    var hex = getComputedStyle(document.documentElement).getPropertyValue('--vp-studio-horizon');
    var m = /#([0-9a-f]{6})/i.exec(hex || '');
    var n = parseInt(m ? m[1] : 'f2f4f7', 16);
    return [(n >> 16 & 255) / 255, (n >> 8 & 255) / 255, (n & 255) / 255, 1.0];
  }

  function ensureSharedViewer() {
    if (window.__SVActiveViewerPromise) return window.__SVActiveViewerPromise;
    window.__SVActiveViewerPromise = ensureViewerScripts().then(function () {
      return window.SceneView.create('vp-canvas', {
        autoRotate: autoRotating,
        backgroundColor: stageClearColor(),
        studio: stageStudio(),
      });
    }).then(function (viewer) {
      new MutationObserver(function () {
        var c = stageClearColor();
        viewer.setBackgroundColor(c[0], c[1], c[2], c[3]);
        if (typeof viewer.setStudio === 'function') viewer.setStudio(stageStudio());
      }).observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
      return viewer;
    }).catch(function (err) {
      window.__SVActiveViewerPromise = null;
      throw err;
    });
    return window.__SVActiveViewerPromise;
  }

  function formatBytes(bytes) {
    if (!Number.isFinite(bytes)) return '';
    if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
    if (bytes >= 1024) return (bytes / 1024).toFixed(1) + ' KB';
    return bytes + ' B';
  }

  function formatDimValue(val, unit) {
    if (!Number.isFinite(val)) return '—';
    if (unit === 'm') return val >= 10 ? val.toFixed(2) : val.toFixed(3);
    if (unit === 'in') return val >= 100 ? val.toFixed(1) : val.toFixed(2);
    if (unit === 'cm') return val >= 100 ? val.toFixed(1) : val.toFixed(2);
    return val >= 1000 ? val.toFixed(0) : val >= 10 ? val.toFixed(1) : val.toFixed(2);
  }

  function toast(text) {
    var el = $('vp-toast');
    if (!el) return;
    el.textContent = text;
    el.classList.add('is-shown');
    clearTimeout(toast._t);
    toast._t = setTimeout(function () { el.classList.remove('is-shown'); }, 2200);
  }

  function showLoadingVeil(text) {
    var veil = $('vp-loading');
    var label = $('vp-loading-text');
    var err = $('vp-error');
    if (err) err.hidden = true;
    if (label && text) label.textContent = text;
    if (veil) {
      veil.classList.remove('is-leaving');
      veil.hidden = false;
    }
  }

  function hideLoadingVeil() {
    var veil = $('vp-loading');
    if (!veil || veil.hidden) return;
    veil.classList.add('is-leaving');
    setTimeout(function () {
      veil.hidden = true;
      veil.classList.remove('is-leaving');
    }, 320);
  }

  function clearModelStateAndUi() {
    currentState = null;
    currentRemoteUrl = null;
    currentArchiveModels = null;
    if (currentBlobUrl) {
      URL.revokeObjectURL(currentBlobUrl);
      currentBlobUrl = null;
    }
    var hideIds = [
      'vt-workbench',
      'vt-stage-tools',
      'vt-archive-bar',
      'vp-actions',
      'vp-qr',
      'vp-ar-note',
      'vp-hint',
      'vt-armv-qr-wrap',
    ];
    hideIds.forEach(function (id) {
      var el = $(id);
      if (el) el.hidden = true;
    });
    if ($('vt-format-pill')) {
      $('vt-format-pill').textContent = '';
      $('vt-format-pill').hidden = true;
    }
    if ($('vt-size-pill')) {
      $('vt-size-pill').textContent = '';
      $('vt-size-pill').hidden = true;
    }
    var canvas = $('vp-canvas');
    if (canvas) canvas.classList.remove('is-drawn');
  }

  function showErrorPanel(title, text, detail) {
    clearModelStateAndUi();
    var loading = $('vp-loading');
    var err = $('vp-error');
    if (loading) loading.hidden = true;
    if ($('vp-source')) $('vp-source').textContent = '';
    if ($('vp-error-title')) $('vp-error-title').textContent = title || 'Could not open this 3D file';
    if ($('vp-error-text')) $('vp-error-text').textContent = text || '';
    if ($('vp-error-url')) {
      $('vp-error-url').textContent = detail || '';
      $('vp-error-url').hidden = !detail;
    }
    if (err) err.hidden = false;
  }

  function framesDrawn(viewer, count) {
    if (!viewer || typeof viewer.onFrame !== 'function') return Promise.resolve();
    return new Promise(function (resolve) {
      var seen = 0, off = null;
      var done = function () { if (off) off(); resolve(); };
      off = viewer.onFrame(function () { if (++seen >= count) done(); });
      if (typeof viewer.requestRender === 'function') viewer.requestRender();
      setTimeout(done, 1000);
    });
  }

  function renderInspector() {
    var panel = $('vt-workbench');
    if (!panel || !currentState) return;
    panel.hidden = false;

    var m = TOOLS.computeMeasurements(currentState, currentUnit, currentScalePct);
    var activeDims = m[currentUnit] || m.mm;
    var uLabel = currentUnit;

    if ($('vt-format-pill')) {
      $('vt-format-pill').textContent = currentState.format;
      $('vt-format-pill').hidden = false;
    }
    if ($('vt-size-pill')) {
      $('vt-size-pill').textContent = formatBytes(currentState.bytes);
      $('vt-size-pill').hidden = !currentState.bytes;
    }
    if ($('vt-unit-note')) $('vt-unit-note').textContent = currentState.unitNote || '';

    if ($('vt-dim-w')) $('vt-dim-w').textContent = formatDimValue(activeDims.w, uLabel) + ' ' + uLabel;
    if ($('vt-dim-d')) $('vt-dim-d').textContent = formatDimValue(activeDims.d, uLabel) + ' ' + uLabel;
    if ($('vt-dim-h')) $('vt-dim-h').textContent = formatDimValue(activeDims.h, uLabel) + ' ' + uLabel;

    var dimsAlt = $('vt-dims-alt');
    if (dimsAlt) {
      if (currentUnit === 'mm') {
        dimsAlt.textContent = formatDimValue(m.in.w, 'in') + ' × ' + formatDimValue(m.in.d, 'in') + ' × ' + formatDimValue(m.in.h, 'in') + ' in';
      } else {
        dimsAlt.textContent = formatDimValue(m.mm.w, 'mm') + ' × ' + formatDimValue(m.mm.d, 'mm') + ' × ' + formatDimValue(m.mm.h, 'mm') + ' mm';
      }
    }

    var a = currentState.analysis;
    if ($('vt-tris')) $('vt-tris').textContent = (a.triangles || 0).toLocaleString('en-US');
    if ($('vt-verts')) {
      $('vt-verts').textContent = a.uniqueVertices !== null
        ? a.uniqueVertices.toLocaleString('en-US')
        : (currentState.materialsCount ? currentState.materialsCount + ' materials' : '—');
    }
    if ($('vt-volume')) {
      $('vt-volume').textContent = m.volumeCm3 !== null
        ? (m.volumeCm3 >= 100 ? m.volumeCm3.toFixed(1) : m.volumeCm3.toFixed(2)) + ' cm³'
        : 'Closed mesh needed';
    }
    if ($('vt-area')) {
      $('vt-area').textContent = m.areaCm2 !== null
        ? (m.areaCm2 >= 100 ? m.areaCm2.toFixed(1) : m.areaCm2.toFixed(2)) + ' cm²'
        : '—';
    }

    // Watertight / topology badge
    var topoPill = $('vt-topo-pill');
    var topoNote = $('vt-topo-note');
    if (topoPill) {
      topoPill.className = 'kb16-pill ' + (
        currentState.compressed ? 'kb16-pill--muted' :
        a.watertight ? 'kb16-pill--pass' :
        !a.topologyChecked ? 'kb16-pill--warn' : 'kb16-pill--warn'
      );
      topoPill.textContent = currentState.compressed
        ? 'Compressed mesh (Draco/Meshopt)'
        : a.watertight
          ? 'Watertight closed mesh'
          : a.topologyChecked
            ? 'Open edges / non-manifold'
            : 'Large mesh (topology skipped)';
    }
    if (topoNote) {
      topoNote.textContent = (currentState.notes || []).join(' ');
    }

    // Unit chips
    document.querySelectorAll('[data-vt-unit]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-vt-unit') === currentUnit));
    });

    // Build plate readiness
    var fit = TOOLS.evaluatePrintReadiness(m.mm, currentPlateId);
    var plateVerdict = $('vt-plate-verdict');
    var plateSub = $('vt-plate-sub');
    var fitBtn = $('vt-apply-fit');
    if (plateVerdict) {
      plateVerdict.className = 'kb16-pill ' + (fit.fits ? 'kb16-pill--pass' : 'kb16-pill--fail');
      plateVerdict.textContent = fit.fits
        ? 'Fits ' + fit.plate.name + (fit.rotatedToFit ? ' (rotated 90°)' : '')
        : 'Exceeds ' + fit.plate.name + ' (' + fit.plate.x + '×' + fit.plate.y + '×' + fit.plate.z + ' mm)';
    }
    if (plateSub) {
      plateSub.textContent = fit.fits
        ? 'Minimum clearance: ' + fit.minMarginMm.toFixed(1) + ' mm (' + formatDimValue(m.mm.w, 'mm') + ' × ' + formatDimValue(m.mm.d, 'mm') + ' × ' + formatDimValue(m.mm.h, 'mm') + ' mm).'
        : 'Max uniform scale to fit this build volume: ' + fit.maxScalePctToFit + '%.';
    }
    if (fitBtn) {
      fitBtn.hidden = fit.fits || !(fit.maxScalePctToFit > 0 && fit.maxScalePctToFit < 100);
      if (!fitBtn.hidden) {
        fitBtn.textContent = 'Scale export to ' + fit.maxScalePctToFit + '% to fit';
        fitBtn.dataset.fitPct = String(fit.maxScalePctToFit);
      }
    }

    // Converter controls
    var scaleInput = $('vt-scale-pct');
    if (scaleInput && document.activeElement !== scaleInput) {
      scaleInput.value = String(currentScalePct);
    }
    var stlBtn = $('vt-export-stl');
    var exportNote = $('vt-export-note');
    var centerWrap = $('vt-glb-center-wrap');
    if (centerWrap) {
      centerWrap.hidden = !['stl', 'obj', 'ply'].includes(currentState.formatId);
    }
    if (stlBtn) {
      var canStl = !currentState.compressed && !!currentState.rawPositions;
      stlBtn.disabled = !canStl;
      if (exportNote) {
        exportNote.textContent = canStl
          ? 'Exports are generated locally in memory — zero server upload. STL exports in millimeters (Z-up).'
          : 'STL export requires uncompressed geometry; this GLB uses Draco or Meshopt compression. GLB export stays available.';
      }
    }

    renderArmvBridge();
  }

  function renderArmvBridge() {
    var box = $('vt-armv-bridge');
    if (!box) return;
    box.hidden = false;

    var ua = navigator.userAgent || '';
    var isAndroid = /Android/i.test(ua);
    var isIOS = /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
    var playBtn = $('vt-armv-play');
    var iosBtn = $('vt-armv-ios');
    var openLinkBtn = $('vt-armv-open-url');
    var qrBtn = $('vt-armv-qr-toggle');
    var qrWrap = $('vt-armv-qr-wrap');
    var bridgeLead = $('vt-armv-lead');

    if (playBtn) playBtn.href = ARMV_PLAY_URL;
    if (iosBtn) iosBtn.href = ARMV_APPSTORE_URL;

    if (currentRemoteUrl && /^https:/i.test(currentRemoteUrl)) {
      var arUrl = 'https://' + ARMV_LINK_HOST + '/open?url=' + encodeURIComponent(currentRemoteUrl) +
        '&unit=' + encodeURIComponent(currentUnit) +
        '&name=' + encodeURIComponent(currentState ? currentState.name : '');
      var androidIntent = 'intent://' + ARMV_LINK_HOST + '/open?url=' + encodeURIComponent(currentRemoteUrl) +
        '&unit=' + encodeURIComponent(currentUnit) +
        '#Intent;scheme=https;package=' + ARMV_PACKAGE +
        ';S.browser_fallback_url=' + encodeURIComponent(ARMV_PLAY_URL) + ';end';

      if (openLinkBtn) {
        openLinkBtn.hidden = false;
        openLinkBtn.href = isAndroid ? androidIntent : arUrl;
        openLinkBtn.textContent = (isAndroid || isIOS)
          ? 'Open this model in 3D AR Viewer'
          : 'Open model link in 3D AR Viewer';
      }
      if (bridgeLead) {
        bridgeLead.textContent = 'Open this model on Android or iPhone in 3D AR Viewer to place it at true 1:1 scale in your room in AR, prepare it for 3D printing, export formats, or generate a 3D model from text or a photo.';
      }
      if (qrBtn) qrBtn.hidden = isAndroid || isIOS;
      if (qrWrap && !qrWrap.hidden) renderArmvQr(arUrl);
    } else {
      if (openLinkBtn) openLinkBtn.hidden = true;
      if (bridgeLead) {
        bridgeLead.textContent = 'Your browser inspects and converts the file here. On Android and iPhone, 3D AR Viewer opens GLB and STL files locally, places them at true 1:1 scale in AR, prepares models for 3D printing, exports formats, and creates 3D models from text or a photo.';
      }
      if (qrBtn) qrBtn.hidden = isAndroid || isIOS;
      if (qrWrap && !qrWrap.hidden) renderArmvQr(ARMV_PLAY_URL);
    }
  }

  function renderArmvQr(targetUrl) {
    var codeHost = $('vt-armv-qr-code');
    var labelHost = $('vt-armv-qr-caption');
    if (!codeHost) return;
    if (labelHost) {
      labelHost.textContent = currentRemoteUrl
        ? 'Scan with Android or iPhone to open this model in 3D AR Viewer.'
        : 'Scan with your phone to get 3D AR Viewer (local files stay private on this device).';
    }
    import('/js/qrcode-min.js')
      .then(function (mod) { return mod.renderQrSvg(targetUrl, { size: 128, padding: 0 }); })
      .then(function (svg) { codeHost.innerHTML = svg; })
      .catch(function () { codeHost.textContent = 'QR unavailable'; });
  }

  function populateArchiveSelector(models, selected) {
    var wrap = $('vt-archive-bar');
    var sel = $('vt-archive-select');
    if (!wrap || !sel) return;
    if (!models || models.length <= 1) {
      wrap.hidden = true;
      sel.replaceChildren();
      return;
    }
    wrap.hidden = false;
    sel.replaceChildren();
    models.forEach(function (entry) {
      var opt = document.createElement('option');
      opt.value = entry;
      opt.textContent = entry;
      if (entry === selected) opt.selected = true;
      sel.appendChild(opt);
    });
  }

  function pickInitialDisplayUnit(state) {
    if (!state) return 'mm';
    if (!state.unitFixed) return state.defaultUnit || 'mm';
    if (state.formatId === '3mf') return 'mm';
    var m = TOOLS.computeMeasurements(state, 'm', 100);
    var maxDimMm = Math.max(m.mm.w, m.mm.d, m.mm.h);
    return maxDimMm > 0 && maxDimMm < 1000 ? 'mm' : 'm';
  }

  async function showPreparedResult(res, sourceType, remoteUrl) {
    var myGen = ++loadGen;
    currentState = res.modelState;
    currentSourceType = sourceType;
    currentRemoteUrl = remoteUrl || null;
    currentArchiveModels = res.archiveModels || null;
    currentUnit = pickInitialDisplayUnit(currentState);
    currentScalePct = 100;

    if ($('vp-empty')) $('vp-empty').hidden = true;
    if ($('vp-viewer')) $('vp-viewer').hidden = false;
    window.scrollTo(0, 0);
    if ($('vp-name')) $('vp-name').textContent = currentState.name;
    if ($('vp-source')) {
      $('vp-source').textContent = sourceType === 'url' && remoteUrl
        ? new URL(remoteUrl).hostname
        : 'Loaded locally in your browser · zero upload';
    }
    if ($('vp-host')) {
      $('vp-host').textContent = sourceType === 'url' && remoteUrl ? new URL(remoteUrl).hostname : 'this device';
    }
    document.title = currentState.name + ' — SceneView 3D';

    populateArchiveSelector(res.archiveModels, res.selectedEntry);
    renderInspector();

    // Update share/copy actions visibility
    if ($('vp-actions')) $('vp-actions').hidden = false;
    if ($('vp-copy')) $('vp-copy').hidden = !(sourceType === 'url' && remoteUrl);
    if ($('vp-ar')) $('vp-ar').hidden = !(sourceType === 'url' && remoteUrl);
    if ($('vp-armv')) $('vp-armv').hidden = true; // unified in the ARMV bridge & toolbar

    showLoadingVeil('Starting the 3D preview…');
    try {
      var viewer = await ensureSharedViewer();
      if (myGen !== loadGen) return;

      var nextBlobUrl = URL.createObjectURL(new Blob([res.previewGlbBytes], { type: 'model/gltf-binary' }));
      if (currentBlobUrl) URL.revokeObjectURL(currentBlobUrl);
      currentBlobUrl = nextBlobUrl;

      await viewer.loadModel(nextBlobUrl);
      if (myGen !== loadGen) return;

      var dressed = typeof viewer.whenReady === 'function' ? viewer.whenReady() : null;
      var cap = new Promise(function (resolve) { setTimeout(resolve, 4000); });
      await Promise.race([dressed || Promise.resolve(), cap]);
      if (myGen !== loadGen) return;

      await framesDrawn(viewer, 2);
      if (myGen !== loadGen) return;

      var canvas = $('vp-canvas');
      if (canvas) canvas.classList.add('is-drawn');
      hideLoadingVeil();

      var hint = $('vp-hint');
      if (hint) {
        hint.textContent = ('ontouchstart' in window) ? 'Drag to orbit · pinch to zoom' : 'Drag to orbit · Ctrl + scroll to zoom';
        hint.hidden = false;
        hint.classList.remove('is-faded');
        if (canvas) canvas.addEventListener('pointerdown', function () { hint.classList.add('is-faded'); }, { once: true });
        setTimeout(function () { hint.classList.add('is-faded'); }, 4000);
      }

      if ($('vt-stage-tools')) $('vt-stage-tools').hidden = false;
      trackToolEvent('tool_file_opened', { format: currentState.formatId, source: sourceType });
    } catch (err) {
      if (myGen !== loadGen) return;
      console.warn('view-tools: preview error', err);
      showErrorPanel(
        'Could not render 3D preview',
        err && err.message ? err.message : 'Your browser could not start WebGL 2 or read this geometry.',
        currentState.name
      );
    }
  }

  async function openLocalFiles(fileList, selectedEntry) {
    var arr = Array.prototype.slice.call(fileList || []);
    if (!arr.length) return;
    ++loadGen;
    clearModelStateAndUi();
    if ($('vp-empty')) $('vp-empty').hidden = true;
    if ($('vp-viewer')) $('vp-viewer').hidden = false;
    window.scrollTo(0, 0);
    if ($('vp-name')) $('vp-name').textContent = arr[0].name;
    if ($('vp-source')) $('vp-source').textContent = 'Reading locally in your browser…';
    showLoadingVeil('Inspecting file locally…');

    try {
      var fileEntries = await Promise.all(arr.map(async function (f) {
        return { name: f.name, buffer: await f.arrayBuffer() };
      }));
      currentArchiveFiles = fileEntries;
      var res = await TOOLS.inspectAndPrepare(
        { files: fileEntries, selectedEntry: selectedEntry },
        {
          threeMfToGlb: function (buf) {
            // Will only be invoked if a .3mf is opened
            throw new Error('__NEEDS_3MF__');
          },
        }
      ).catch(async function (err) {
        if (err && err.message === '__NEEDS_3MF__') {
          var kmp = await ensureThreeMfConverter();
          return TOOLS.inspectAndPrepare(
            { files: fileEntries, selectedEntry: selectedEntry },
            { threeMfToGlb: function (b) { return kmp.threeMfToGlb(b); } }
          );
        }
        throw err;
      });
      await showPreparedResult(res, 'local', null);
    } catch (err) {
      console.warn('view-tools: local file open failed', err);
      showErrorPanel(
        'Could not read this 3D file',
        err && err.message ? err.message : 'Supported formats: .stl, .3mf, .obj, .ply, .glb, .gltf, and .zip.',
        arr[0].name
      );
    }
  }

  async function openSample(sampleId) {
    ++loadGen;
    clearModelStateAndUi();
    if ($('vp-empty')) $('vp-empty').hidden = true;
    if ($('vp-viewer')) $('vp-viewer').hidden = false;
    window.scrollTo(0, 0);
    showLoadingVeil('Preparing sample model…');

    try {
      if (sampleId === 'bracket-stl') {
        var stlBuf = TOOLS.createSampleBracketStl();
        var res = await TOOLS.inspectAndPrepare({ name: 'calibration-bracket-40mm.stl', buffer: stlBuf });
        await showPreparedResult(res, 'sample', null);
        return;
      }
      var url = sampleId === 'icosahedron-3mf'
        ? new URL('/models/printed-icosahedron.3mf', location.origin).href
        : new URL('/models/platforms/desktop_3d_printer.glb', location.origin).href;
      var response = await fetch(url);
      if (!response.ok) throw new Error('HTTP ' + response.status);
      var buf = await response.arrayBuffer();
      var name = url.split('/').pop();
      var res2;
      if (name.endsWith('.3mf')) {
        var kmp = await ensureThreeMfConverter();
        res2 = await TOOLS.inspectAndPrepare({ name: name, buffer: buf }, { threeMfToGlb: function (b) { return kmp.threeMfToGlb(b); } });
      } else {
        res2 = await TOOLS.inspectAndPrepare({ name: name, buffer: buf });
      }
      await showPreparedResult(res2, 'sample', url);
    } catch (err) {
      showErrorPanel('Could not open sample', err && err.message ? err.message : 'Reload and try again.', '');
    }
  }

  function downloadBlob(bytes, fileName, mime) {
    var blob = new Blob([bytes], { type: mime });
    var url = URL.createObjectURL(blob);
    var a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(function () { URL.revokeObjectURL(url); }, 2500);
  }

  function baseStem(name) {
    return String(name || 'model').replace(/\.[^.]+$/, '') || 'model';
  }

  function wireControls() {
    var fileInput = $('vt-file');
    var dropZone = $('vt-drop');
    var overlay = $('vt-drop-overlay');
    var dragDepth = 0;

    if (fileInput) {
      fileInput.addEventListener('change', function () {
        if (this.files && this.files.length) openLocalFiles(this.files);
        this.value = '';
      });
    }

    if (dropZone) {
      dropZone.addEventListener('dragover', function (e) {
        e.preventDefault();
        dropZone.classList.add('is-dragover');
      });
      dropZone.addEventListener('dragleave', function () {
        dropZone.classList.remove('is-dragover');
      });
      dropZone.addEventListener('drop', function (e) {
        e.preventDefault();
        dropZone.classList.remove('is-dragover');
        if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length) {
          openLocalFiles(e.dataTransfer.files);
        }
      });
    }

    window.addEventListener('dragenter', function (e) {
      if (!e.dataTransfer || !Array.prototype.includes.call(e.dataTransfer.types || [], 'Files')) return;
      e.preventDefault();
      dragDepth++;
      if (overlay) overlay.hidden = false;
    });
    window.addEventListener('dragover', function (e) {
      if (e.dataTransfer && Array.prototype.includes.call(e.dataTransfer.types || [], 'Files')) e.preventDefault();
    });
    window.addEventListener('dragleave', function () {
      if (--dragDepth <= 0) {
        dragDepth = 0;
        if (overlay) overlay.hidden = true;
      }
    });
    window.addEventListener('drop', function (e) {
      if (overlay) overlay.hidden = true;
      dragDepth = 0;
      if (e.target && dropZone && dropZone.contains(e.target)) return;
      if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length) {
        e.preventDefault();
        openLocalFiles(e.dataTransfer.files);
      }
    });

    document.querySelectorAll('[data-vt-sample]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        openSample(btn.getAttribute('data-vt-sample'));
      });
    });

    document.querySelectorAll('[data-vt-unit]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        currentUnit = btn.getAttribute('data-vt-unit') || 'mm';
        renderInspector();
      });
    });

    var plateSel = $('vt-plate');
    if (plateSel) {
      plateSel.addEventListener('change', function () {
        currentPlateId = this.value;
        renderInspector();
      });
    }

    var scaleInput = $('vt-scale-pct');
    if (scaleInput) {
      scaleInput.addEventListener('input', function () {
        var val = parseFloat(this.value);
        if (Number.isFinite(val) && val > 0 && val <= 10000) {
          currentScalePct = val;
          renderInspector();
        }
      });
    }

    document.querySelectorAll('[data-vt-scale]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var pct = parseFloat(btn.getAttribute('data-vt-scale'));
        if (Number.isFinite(pct) && pct > 0) {
          currentScalePct = pct;
          renderInspector();
        }
      });
    });

    var fitBtn = $('vt-apply-fit');
    if (fitBtn) {
      fitBtn.addEventListener('click', function () {
        var pct = parseFloat(this.dataset.fitPct);
        if (Number.isFinite(pct) && pct > 0) {
          currentScalePct = pct;
          renderInspector();
          toast('Scale set to ' + pct + '%');
        }
      });
    }

    var exportGlbBtn = $('vt-export-glb');
    if (exportGlbBtn) {
      exportGlbBtn.addEventListener('click', function () {
        if (!currentState) return;
        try {
          var centerFloor = $('vt-glb-center') ? $('vt-glb-center').checked : true;
          var glbBytes = TOOLS.exportGlbBytes(currentState, {
            sourceUnit: currentState.unitFixed ? (currentState.defaultUnit || 'm') : currentUnit,
            scaleFactor: currentScalePct / 100,
            centerAndGround: centerFloor,
          });
          downloadBlob(glbBytes, baseStem(currentState.name) + '.glb', 'model/gltf-binary');
          trackToolEvent('tool_export_glb', { from: currentState.formatId });
          toast('Downloaded ' + baseStem(currentState.name) + '.glb');
        } catch (err) {
          toast(err && err.message ? err.message : 'GLB export failed');
        }
      });
    }

    var exportStlBtn = $('vt-export-stl');
    if (exportStlBtn) {
      exportStlBtn.addEventListener('click', function () {
        if (!currentState) return;
        try {
          var stlBytes = TOOLS.exportBinaryStlBytes(currentState, {
            sourceUnit: currentState.unitFixed ? (currentState.defaultUnit || 'm') : currentUnit,
            scaleFactor: currentScalePct / 100,
            outputInMillimeters: true,
          });
          downloadBlob(stlBytes, baseStem(currentState.name) + '.stl', 'application/octet-stream');
          trackToolEvent('tool_export_stl', { from: currentState.formatId });
          toast('Downloaded ' + baseStem(currentState.name) + '.stl');
        } catch (err) {
          toast(err && err.message ? err.message : 'STL export failed');
        }
      });
    }

    var archiveSel = $('vt-archive-select');
    if (archiveSel) {
      archiveSel.addEventListener('change', function () {
        if (currentArchiveFiles && this.value) {
          openLocalFiles(currentArchiveFiles.map(function (f) {
            return { name: f.name, arrayBuffer: function () { return Promise.resolve(f.buffer); } };
          }), this.value);
        }
      });
    }

    var resetBtn = $('vt-reset-view');
    if (resetBtn) {
      resetBtn.addEventListener('click', function () {
        ensureSharedViewer().then(function (viewer) {
          if (typeof viewer.frameModel === 'function') viewer.frameModel();
          if (typeof viewer.requestRender === 'function') viewer.requestRender();
        }).catch(function () {});
      });
    }

    var rotateBtn = $('vt-toggle-rotate');
    if (rotateBtn) {
      rotateBtn.addEventListener('click', function () {
        autoRotating = !autoRotating;
        rotateBtn.setAttribute('aria-pressed', String(autoRotating));
        rotateBtn.textContent = autoRotating ? 'Pause rotation' : 'Resume rotation';
        ensureSharedViewer().then(function (viewer) {
          if (typeof viewer.setAutoRotate === 'function') viewer.setAutoRotate(autoRotating);
        }).catch(function () {});
      });
    }

    var switchBtn = $('vt-switch-file');
    if (switchBtn) {
      switchBtn.addEventListener('click', function () {
        if (currentRemoteUrl && location.search) {
          location.href = location.pathname;
          return;
        }
        if ($('vp-viewer')) $('vp-viewer').hidden = true;
        if ($('vp-empty')) $('vp-empty').hidden = false;
        window.scrollTo({ top: 0, behavior: 'smooth' });
      });
    }

    var qrBtn = $('vt-armv-qr-toggle');
    var qrWrap = $('vt-armv-qr-wrap');
    if (qrBtn && qrWrap) {
      qrBtn.addEventListener('click', function () {
        qrWrap.hidden = !qrWrap.hidden;
        if (!qrWrap.hidden) renderArmvBridge();
      });
    }

    document.querySelectorAll('[data-vt-armv-track]').forEach(function (el) {
      el.addEventListener('click', function () {
        trackToolEvent('armv_bridge_click', {
          target: el.getAttribute('data-vt-armv-track'),
          page: mode,
        });
      });
    });

    // Dedicated URL form on /stl-viewer/ and /convert/ (view.html keeps #vp-form in its inline script)
    var toolUrlForm = $('vt-url-form');
    if (toolUrlForm) {
      toolUrlForm.addEventListener('submit', function (e) {
        e.preventDefault();
        var input = $('vt-url-input');
        var errEl = $('vt-url-error');
        var raw = input ? input.value.trim() : '';
        if (!raw) {
          if (errEl) { errEl.textContent = 'Paste an https:// link to a 3D model.'; errEl.hidden = false; }
          return;
        }
        if (!/^[a-z][a-z0-9+.-]*:/i.test(raw)) raw = 'https://' + raw;
        var parsed;
        try { parsed = new URL(raw); } catch (_) { parsed = null; }
        if (!parsed || (parsed.protocol !== 'https:' && parsed.origin !== location.origin)) {
          if (errEl) { errEl.textContent = 'Only secure https:// links can be opened.'; errEl.hidden = false; }
          return;
        }
        if (errEl) errEl.hidden = true;
        location.href = '/view.html?url=' + encodeURIComponent(parsed.href);
      });
    }
  }

  // Called by view.html inline script once a remote URL has been downloaded.
  function renderMetricsForUrlBuffer(opts) {
    if (!opts || !opts.buffer) return;
    currentSourceType = 'url';
    currentRemoteUrl = opts.url || null;
    try {
      var fmt = opts.format || TOOLS.sniffFormat(opts.buffer, opts.fileName);
      if (fmt === 'glb' || fmt === '3mf' || fmt === 'gltf') {
        var glbBuf = opts.viewableBuffer || opts.buffer;
        currentState = TOOLS.inspectGlb(glbBuf, opts.fileName || 'model.glb', {
          format: fmt.toUpperCase(),
          formatId: fmt,
          bytes: opts.buffer.byteLength,
        });
      } else if (fmt === 'stl') {
        currentState = TOOLS.parseStl(opts.buffer, opts.fileName);
      } else if (fmt === 'obj') {
        currentState = TOOLS.parseObj(opts.buffer, opts.fileName);
      } else if (fmt === 'ply') {
        currentState = TOOLS.parsePly(opts.buffer, opts.fileName);
      } else {
        return;
      }
      currentUnit = pickInitialDisplayUnit(currentState);
      currentScalePct = 100;
      renderInspector();
      if ($('vt-stage-tools')) $('vt-stage-tools').hidden = false;
    } catch (_) {
      // Non-fatal: keep viewer open even if extra inspection fails (e.g. external .gltf buffers).
    }
  }

  wireControls();

  window.SVViewTools = {
    openLocalFiles: openLocalFiles,
    openSample: openSample,
    renderMetricsForUrlBuffer: renderMetricsForUrlBuffer,
    ensureThreeMfConverter: ensureThreeMfConverter,
  };
})();
