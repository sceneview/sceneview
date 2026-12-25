/**
 * Shared UI controller for SceneView browser 3D tools:
 * /view.html, /stl-viewer/, and /convert/
 *
 * All parsing, inspection, rendering, and conversion run 100% locally in the
 * browser. Dropped files never leave the visitor's device: no request is made because of
 * one, and neither its name nor its numbers reach the page title or analytics.
 */
(function () {
  'use strict';

  var TOOLS = window.SVModelTools;
  if (!TOOLS) return;

  var VIEWER_SCRIPTS = ['/js/filament/filament.js', '/js/sceneview.js?v=4.82.1'];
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
  var currentRemoteUrl = null;
  var currentJob = null; // what is open, so the archive selector can open its neighbour
  var currentBlobUrl = null;
  var currentDisplayUnit = 'mm'; // how lengths are written; never changes the part
  var currentSourceUnit = 'mm'; // what one unit of an STL, OBJ or PLY is worth
  var currentScalePct = 100; // the last valid scale of the field: see readScaleField()
  var scaleIsValid = true;
  var stageTurn = 0; // which preview is on its way: a newer one replaces it
  var autoRotating = !(typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches);
  var viewerScripts = null;

  // One number for every way to open something, shared with the link viewer inside /view.html:
  // whatever finishes late checks it, and steps aside for the file opened after it.
  function beginOpen() {
    window.__SVOpenGeneration = (window.__SVOpenGeneration || 0) + 1;
    return window.__SVOpenGeneration;
  }
  function isStale(generation) {
    return generation !== window.__SVOpenGeneration;
  }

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
      el.onerror = function () { el.remove(); reject(new Error('Failed to load ' + src)); };
      document.head.appendChild(el);
    });
  }

  function ensureViewerScripts() {
    if (window.SceneView && typeof window.SceneView.create === 'function') {
      return Promise.resolve();
    }
    if (!viewerScripts) {
      viewerScripts = VIEWER_SCRIPTS.reduce(function (chain, src) {
        return chain.then(function () { return loadScript(src); });
      }, Promise.resolve()).catch(function (err) {
        viewerScripts = null; // the next file tries again
        throw err;
      });
    }
    return viewerScripts;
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
    var shared = window.__SVActiveViewerPromise;
    if (shared) {
      return shared.catch(function () {
        // It failed for an earlier file: forget it and start again.
        if (window.__SVActiveViewerPromise === shared) window.__SVActiveViewerPromise = null;
        return ensureSharedViewer();
      });
    }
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

  // The 3D preview failed: the numbers and downloads of a file that was read stay. The engine that
  // cannot start and the model the engine refuses are two different things to do about it.
  function showPreviewError(err) {
    var refused = !!(err && err.modelRefused);
    var measured = TOOLS.isMeasured(currentState);
    if ($('vp-loading')) $('vp-loading').hidden = true;
    if ($('vt-stage-tools')) $('vt-stage-tools').hidden = true;
    if ($('vp-error-title')) $('vp-error-title').textContent = refused ? 'This model could not be drawn' : 'The 3D preview could not start';
    if ($('vp-error-text')) {
      $('vp-error-text').textContent = (measured ? 'The file was read: its dimensions and downloads work. ' : '') + (refused
        ? 'The 3D engine could not draw it, so the file may be damaged. Download it again, or export it again.'
        : 'The preview needs WebGL 2 and a connection for the 3D engine. Open the file again to retry.');
    }
    if ($('vp-error-url')) $('vp-error-url').hidden = true;
    if ($('vp-error')) $('vp-error').hidden = false;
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

  function setText(id, text) {
    if ($(id)) $(id).textContent = text;
  }

  function sizeText(m, unit) {
    return ['w', 'd', 'h'].map(function (k) { return TOOLS.formatLength(m[unit][k], unit); }).join(' × ') + ' ' + unit;
  }

  function cubicText(value, unit) {
    return (value >= 100 ? value.toFixed(1) : value >= 0.1 || value === 0 ? value.toFixed(2) : String(Number(value.toPrecision(2)))) + ' ' + unit;
  }

  // The browser fills the fields again after "Back" without telling the page, so what is on
  // screen is read at the moment it is used, never remembered.
  function readScaleField() {
    var field = $('vt-scale-pct');
    if (!field) return;
    var val = Number(field.value);
    scaleIsValid = field.value !== '' && val >= 0.1 && val <= 10000;
    if (scaleIsValid) currentScalePct = val;
  }

  function setScale(pct) {
    currentScalePct = pct;
    scaleIsValid = true;
    if ($('vt-scale-pct')) $('vt-scale-pct').value = String(pct);
  }

  function renderInspector() {
    var panel = $('vt-workbench');
    if (!panel || !currentState) return;
    panel.hidden = false;
    readScaleField();

    var unit = currentDisplayUnit;
    var m = TOOLS.computeMeasurements(currentState, currentSourceUnit, currentScalePct);
    var measured = m.measured;
    var wholeMesh = measured && !!currentState.rawPositions;

    if ($('vt-format-pill')) {
      $('vt-format-pill').textContent = currentState.format;
      $('vt-format-pill').hidden = false;
    }
    if ($('vt-size-pill')) {
      $('vt-size-pill').textContent = formatBytes(currentState.bytes);
      $('vt-size-pill').hidden = !currentState.bytes;
    }
    var turned = currentState.upAxisOpen && currentState.upAxis === 'y';
    setText('vt-unit-note', !turned ? (currentState.unitNote || '') + (currentState.upAxisOpen && measured ? ' If the model lies down here, choose Y.' : '')
      : 'Read with Y up. A slicer still opens this ' + currentState.formatId.toUpperCase() + ' lying down: download the STL from this page to keep it standing.');
    if ($('vt-source-row')) $('vt-source-row').hidden = !!currentState.unitFixed || !measured;
    if ($('vt-up-row')) $('vt-up-row').hidden = !currentState.upAxisOpen || !wholeMesh;

    ['w', 'd', 'h'].forEach(function (k) {
      setText('vt-dim-' + k, measured ? TOOLS.formatLength(m[unit][k], unit) + ' ' + unit : '—');
    });
    setText('vt-dims-alt', !measured ? '' : sizeText(m, unit === 'mm' ? 'in' : 'mm') + (currentScalePct === 100 ? '' : ' · at ' + currentScalePct + '% scale'));

    var a = currentState.analysis;
    setText('vt-tris', a.triangles ? a.triangles.toLocaleString('en-US') : '—');
    setText('vt-verts', a.uniqueVertices !== null
      ? a.uniqueVertices.toLocaleString('en-US')
      : (currentState.materialsCount ? currentState.materialsCount + ' materials' : '—'));
    setText('vt-volume', m.volumeCm3 !== null ? cubicText(m.volumeCm3, 'cm³') : a.topologyChecked ? 'Closed mesh needed' : '—');
    setText('vt-area', m.areaCm2 !== null ? cubicText(m.areaCm2, 'cm²') : '—');

    // Mesh check: what was looked at, and what was not
    var topoPill = $('vt-topo-pill');
    if (topoPill) {
      topoPill.className = 'kb16-pill ' + (a.watertight ? 'kb16-pill--pass' : a.topologyChecked ? 'kb16-pill--warn' : 'kb16-pill--muted');
      topoPill.textContent = !measured ? 'Preview only'
        : currentState.compressed ? 'Compressed mesh (Draco/Meshopt)'
        : a.watertight ? (a.shells > 1 ? 'Closed mesh, ' + a.shells.toLocaleString('en-US') + ' shells' : 'Closed mesh')
        : a.topologyChecked ? 'Not a closed mesh'
        : 'Large mesh (edges not checked)';
    }
    setText('vt-topo-note', (currentState.notes || []).join(' ') + (measured ? ''
      : ' Dimensions, the printer check and downloads are off for this file: they could be wrong.' +
        (currentState.formatId === '3mf' ? ' To measure it here, export the part as STL from your slicer.' : '')));

    document.querySelectorAll('[data-vt-unit]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-vt-unit') === unit));
    });
    document.querySelectorAll('[data-vt-source-unit]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-vt-source-unit') === currentSourceUnit));
    });
    document.querySelectorAll('[data-vt-up]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-vt-up') === currentState.upAxis));
    });

    renderPlate(m, wholeMesh);
    renderExports(measured, wholeMesh);
    renderArmvBridge();
  }

  // Overall size against the build volume. Nothing is said about a shape this page did not read.
  function renderPlate(m, wholeMesh) {
    var verdict = $('vt-plate-verdict');
    var fitBtn = $('vt-apply-fit');
    if (!wholeMesh || !scaleIsValid) {
      if (verdict) { verdict.className = 'kb16-pill kb16-pill--muted'; verdict.textContent = 'Not checked'; }
      setText('vt-plate-sub', wholeMesh ? 'Enter a valid export scale to check the size.' : 'The printer check needs the whole mesh, uncompressed.');
      if (fitBtn) fitBtn.hidden = true;
      return;
    }
    var fit = TOOLS.evaluatePrintReadiness(m.mm, $('vt-plate') ? $('vt-plate').value : '', currentScalePct);
    if (fit.suspiciouslySmall) {
      if (verdict) { verdict.className = 'kb16-pill kb16-pill--warn'; verdict.textContent = currentState.unitFixed ? 'Check the size' : 'Check the unit'; }
      setText('vt-plate-sub', 'The longest side is only ' + TOOLS.formatLength(Math.max(m.mm.w, m.mm.d, m.mm.h), 'mm') + ' mm. ' + (currentState.unitFixed
        ? 'If that is too small, check the scale in the app that made this file.'
        : 'If that is too small, change “Unit of the file” above: it may be drawn in inches, centimeters or meters.'));
      if (fitBtn) fitBtn.hidden = true;
      return;
    }
    var plate = fit.plate;
    var volume = plate.x + ' × ' + plate.y + ' × ' + plate.z + ' mm';
    var corner = plate.reserved ? plate.reserved.x + ' × ' + plate.reserved.y + ' mm' : '';
    if (verdict) {
      verdict.className = 'kb16-pill ' + (fit.fits ? 'kb16-pill--pass' : fit.cornerConflict ? 'kb16-pill--warn' : 'kb16-pill--fail');
      verdict.textContent = fit.fits ? 'Size fits' + (fit.rotatedToFit ? ', turned 90°' : '')
        : fit.cornerConflict ? 'Overlaps the reserved corner' : 'Too big';
    }
    setText('vt-plate-sub', fit.fits
      ? 'Overall size against ' + volume + ', with ' + fit.minMarginMm.toFixed(1) + ' mm to spare on the tightest side. Your slicer still decides on supports, brim and position.'
      : (fit.cornerConflict
        ? 'It fits in ' + volume + ', but Bambu Studio keeps a ' + corner + ' corner of this bed free. '
        : 'Overall size against ' + volume + '. ') + 'It fits as it stands at ' + fit.maxScalePctToFit + '% of the original size.');
    if (fitBtn) {
      fitBtn.hidden = fit.fits || !(fit.maxScalePctToFit >= 0.1);
      fitBtn.textContent = 'Scale export to ' + fit.maxScalePctToFit + '%';
      fitBtn.dataset.fitPct = String(fit.maxScalePctToFit);
    }
  }

  function renderExports(measured, wholeMesh) {
    var scaleInput = $('vt-scale-pct');
    if (scaleInput) {
      scaleInput.setAttribute('aria-invalid', String(!scaleIsValid));
      scaleInput.disabled = !measured;
    }
    if ($('vt-scale-error')) $('vt-scale-error').hidden = scaleIsValid;
    // Centering rebuilds the file, which only happens for the formats this page converts itself.
    if ($('vt-glb-center-wrap')) $('vt-glb-center-wrap').hidden = !measured || !!currentState.glbBuffer;
    if ($('vt-export-glb')) $('vt-export-glb').disabled = !measured || !scaleIsValid;
    if ($('vt-export-stl')) $('vt-export-stl').disabled = !wholeMesh || !scaleIsValid;
    setText('vt-export-note', !measured
      ? 'Downloads are off: this page cannot rebuild the whole shape of this model.'
      : wholeMesh
        ? 'Files are made in your browser; nothing is uploaded. STL is written in millimeters with Z up, GLB in meters with Y up.'
        : currentState.compressed
          ? 'STL needs an uncompressed mesh, and this GLB uses Draco or Meshopt. The GLB download still works.'
          : 'This mesh is too large to write as STL here. The GLB download still works.');
  }

  // The app versions on sale open GLB and STL from a link. Anything else is converted here first.
  function appOpensDirectly() {
    return !!currentRemoteUrl && /^https:/i.test(currentRemoteUrl) && !!currentState &&
      (currentState.formatId === 'glb' || currentState.formatId === 'stl') && !(currentJob && currentJob.archive);
  }

  function renderArmvBridge() {
    var box = $('vt-armv-bridge');
    if (!box) return;
    box.hidden = false;

    var ua = navigator.userAgent || '';
    var isAndroid = /Android/i.test(ua);
    var isIOS = /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
    var openLinkBtn = $('vt-armv-open-url');
    var qrBtn = $('vt-armv-qr-toggle');
    var qrWrap = $('vt-armv-qr-wrap');

    if ($('vt-armv-play')) $('vt-armv-play').href = ARMV_PLAY_URL;
    if ($('vt-armv-ios')) $('vt-armv-ios').href = ARMV_APPSTORE_URL;
    if (qrBtn) qrBtn.hidden = isAndroid || isIOS;

    var direct = appOpensDirectly();
    if (openLinkBtn) openLinkBtn.hidden = !direct;
    if (direct) {
      var query = '/open?url=' + encodeURIComponent(currentRemoteUrl) +
        (currentState.formatId === 'stl' ? '&unit=' + encodeURIComponent(currentSourceUnit) : '');
      var arUrl = 'https://' + ARMV_LINK_HOST + query + '&name=' + encodeURIComponent(currentState.name);
      if (openLinkBtn) {
        openLinkBtn.href = isAndroid
          ? 'intent://' + ARMV_LINK_HOST + query + '#Intent;scheme=https;package=' + ARMV_PACKAGE +
            ';S.browser_fallback_url=' + encodeURIComponent(ARMV_PLAY_URL) + ';end'
          : arUrl;
        openLinkBtn.textContent = (isAndroid || isIOS)
          ? 'Open this model in 3D AR Viewer'
          : 'Open model link in 3D AR Viewer';
      }
      setText('vt-armv-lead', 'Open this model on Android or iPhone in 3D AR Viewer to place it at true 1:1 scale in your room in AR, prepare it for 3D printing, export formats, or generate a 3D model from text or a photo.');
      if (qrWrap && !qrWrap.hidden) renderArmvQr(arUrl);
    } else {
      var converts = currentState && currentState.formatId !== 'glb' && currentState.formatId !== 'stl' && TOOLS.isMeasured(currentState);
      setText('vt-armv-lead', (converts
        ? 'Download this model as .glb above, then open that file on Android or iPhone. '
        : 'Your browser reads the file here. ') +
        '3D AR Viewer opens GLB and STL files on the phone, places them at true 1:1 scale in AR, prepares models for 3D printing, exports formats, and creates 3D models from text or a photo.');
      if (qrWrap && !qrWrap.hidden) renderArmvQr(ARMV_PLAY_URL);
    }
  }

  function renderArmvQr(targetUrl) {
    var codeHost = $('vt-armv-qr-code');
    var labelHost = $('vt-armv-qr-caption');
    if (!codeHost) return;
    if (labelHost) {
      labelHost.textContent = targetUrl !== ARMV_PLAY_URL
        ? 'Scan with Android or iPhone to open this model in 3D AR Viewer.'
        : 'Scan with an Android phone to get 3D AR Viewer on Google Play. On iPhone, use the App Store button. Your file stays on this device.';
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

  // Show what was read: name, numbers, downloads. The 3D preview comes after, on its own.
  function adoptResult(job, res) {
    currentState = res.modelState;
    currentRemoteUrl = job.remoteUrl || null;
    currentJob = job;
    job.archive = !!res.archiveModels;
    if (job.displayName && !res.archiveModels) currentState.name = job.displayName;
    currentSourceUnit = currentState.unitFixed ? 'mm' : (currentState.defaultUnit || 'mm');
    var size = TOOLS.computeMeasurements(currentState, currentSourceUnit, 100);
    currentDisplayUnit = size.measured ? TOOLS.displayUnitFor(size) : 'mm';
    setScale(100);

    setText('vp-name', currentState.name);
    populateArchiveSelector(res.archiveModels, res.selectedEntry);
    renderInspector();
    trackToolEvent('tool_file_opened', { format: currentState.formatId, source: job.source });
  }

  // The turntable stops by itself when the visitor takes the model in hand, and never starts for a
  // visitor who asked for less motion: the button says what the model does, not what it was told.
  function showRotation(viewer) {
    var btn = $('vt-toggle-rotate');
    if (!btn) return;
    if (viewer && typeof viewer._autoRotate === 'boolean') autoRotating = viewer._autoRotate;
    btn.setAttribute('aria-pressed', String(autoRotating));
    btn.textContent = autoRotating ? 'Pause rotation' : 'Start rotation';
  }

  // Put a GLB on the stage. Resolves to the viewer, or null when another file took over.
  async function preview(glbBytes, generation, options) {
    var turn = ++stageTurn;
    var replaced = function () { return turn !== stageTurn || isStale(generation); };
    var viewer;
    try {
      viewer = await ensureSharedViewer();
    } catch (err) {
      if (replaced()) return null;
      throw err;
    }
    if (replaced()) return null;
    var url = URL.createObjectURL(new Blob([glbBytes], { type: 'model/gltf-binary' }));
    if (currentBlobUrl) URL.revokeObjectURL(currentBlobUrl);
    currentBlobUrl = url;
    try {
      await viewer.loadModel(url, options);
    } catch (err) {
      if (replaced()) return null; // the engine drops a load that another one replaced
      var refusal = err instanceof Error ? err : new Error(String(err));
      refusal.modelRefused = true;
      throw refusal;
    }
    if (replaced()) return null;
    var dressed = typeof viewer.whenReady === 'function' ? viewer.whenReady() : null;
    var cap = new Promise(function (resolve) { setTimeout(resolve, 4000); });
    await Promise.race([dressed || Promise.resolve(), cap]);
    if (replaced()) return null;
    await framesDrawn(viewer, 2);
    if (replaced()) return null;

    var canvas = $('vp-canvas');
    if (canvas) canvas.classList.add('is-drawn');
    hideLoadingVeil();
    if ($('vp-error')) $('vp-error').hidden = true;
    if ($('vt-stage-tools')) $('vt-stage-tools').hidden = false;
    showRotation(viewer);
    var hint = $('vp-hint');
    if (hint) {
      hint.textContent = ('ontouchstart' in window) ? 'Drag to orbit · pinch to zoom' : 'Drag to orbit · Ctrl + scroll to zoom';
      hint.hidden = false;
      hint.classList.remove('is-faded');
      if (canvas) canvas.addEventListener('pointerdown', function () { hint.classList.add('is-faded'); }, { once: true });
      setTimeout(function () { hint.classList.add('is-faded'); }, 4000);
    }
    return viewer;
  }

  // One file of an archive that cannot be read says nothing about the others: the choice stays.
  function showUnreadable(job, err) {
    console.warn('view-tools: could not read the file', err);
    showErrorPanel(
      'Could not read this 3D file',
      err && err.forVisitor ? err.message : 'Supported formats: .stl, .3mf, .obj, .ply, .glb, .gltf, and .zip.',
      (err && err.selectedEntry) || job.name
    );
    currentJob = job;
    populateArchiveSelector(err && err.archiveModels, err && err.selectedEntry);
  }

  /**
   * Open a dropped file, a sample or one entry of an archive. `job.input` is what
   * SVModelTools.openModel() takes. Every step after a wait asks whether another file was opened.
   */
  async function openJob(job, selectedEntry) {
    var generation = beginOpen();
    clearModelStateAndUi();
    if ($('vp-empty')) $('vp-empty').hidden = true;
    if ($('vp-viewer')) $('vp-viewer').hidden = false;
    window.scrollTo(0, 0);
    setText('vp-name', job.name);
    setText('vp-source', job.remoteUrl ? new URL(job.remoteUrl).hostname : 'Read in your browser · nothing uploaded');
    setText('vp-host', job.remoteUrl ? new URL(job.remoteUrl).hostname : 'this device');
    showLoadingVeil('Reading the file in your browser…');
    // Choosing a file is asking for 3D: a link still waiting for "View in 3D" must not hold it back.
    var gate = document.querySelector('.scene-activate');
    if (gate) gate.click();

    var res;
    try {
      if (job.load) job.input = await job.load();
      if (isStale(generation)) return;
      res = await TOOLS.openModel(Object.assign({}, job.input, { selectedEntry: selectedEntry })).promise;
      if (isStale(generation)) return;
      adoptResult(job, res);
    } catch (err) {
      if (isStale(generation)) return;
      showUnreadable(job, err);
      return;
    }

    showLoadingVeil('Starting the 3D preview…');
    await previewOrExplain(res.previewGlbBytes, generation);
  }

  function openLocalFiles(fileList) {
    var files = Array.prototype.slice.call(fileList || []);
    if (!files.length) return Promise.resolve();
    return openJob({ input: { files: files }, name: files[0].name, source: 'local' });
  }

  function openSample(sampleId) {
    if (sampleId === 'bracket-stl') {
      var name = 'calibration-bracket-40mm.stl';
      return openJob({ input: { files: [{ name: name, buffer: TOOLS.createSampleBracketStl() }] }, name: name, source: 'sample' });
    }
    var path = sampleId === 'icosahedron-3mf' ? '/models/printed-icosahedron.3mf' : '/models/platforms/desktop_3d_printer.glb';
    var url = new URL(path, location.origin).href;
    var fileName = path.split('/').pop();
    return openJob({
      name: fileName,
      source: 'sample',
      remoteUrl: url,
      load: async function () {
        var response = await fetch(url).catch(function () { return null; });
        if (!response || !response.ok) {
          var err = new Error('The sample could not be downloaded. Check the connection and try again.');
          err.forVisitor = true;
          throw err;
        }
        return { files: [{ name: fileName, buffer: await response.arrayBuffer() }] };
      },
    });
  }

  // The file is read; the stage may still refuse it. Then the numbers and downloads stay.
  async function previewOrExplain(glbBytes, generation, options) {
    try {
      await preview(glbBytes, generation, options);
    } catch (err) {
      if (isStale(generation)) return;
      console.warn('view-tools: preview error', err);
      showPreviewError(err);
    }
  }

  /**
   * The link viewer in /view.html hands over what it downloaded. A GLB with everything inside goes
   * on stage at once, while it is measured; any other format is read first. Resolves to the format
   * once something is shown, or to null when another file took over; rejects when the file can be
   * neither read nor shown.
   */
  async function openDownloaded(opts) {
    var generation = opts.generation;
    var job = {
      input: { files: [{ name: opts.fileName, buffer: opts.buffer }] },
      name: opts.displayName,
      displayName: opts.displayName,
      remoteUrl: opts.url,
      source: 'url',
    };
    var reading = TOOLS.openModel(job.input, { baseUrl: opts.url }).promise.then(function (res) {
      if (!isStale(generation)) adoptResult(job, res);
      return res;
    });
    if (TOOLS.isSelfContainedGlb(opts.buffer)) {
      var refusal;
      reading.catch(function () {}); // looked at below
      try {
        await preview(opts.buffer, generation, opts.view);
        return isStale(generation) ? null : 'glb';
      } catch (err) {
        if (isStale(generation)) return null;
        console.warn('view-tools: preview error', err);
        refusal = err;
      }
      var numbers = await reading; // not readable either: this is the error to show
      if (isStale(generation)) return null;
      showPreviewError(refusal);
      return numbers.modelState.formatId;
    }
    var res;
    try {
      res = await reading;
    } catch (err) {
      if (isStale(generation)) return null;
      if (!err || !err.archiveModels || err.archiveModels.length < 2) throw err;
      showUnreadable(job, err);
      return null;
    }
    if (isStale(generation)) return null;
    await previewOrExplain(res.previewGlbBytes, generation, opts.view);
    return isStale(generation) ? null : res.archiveModels ? 'zip' : res.modelState.formatId;
  }

  function downloadBlob(bytes, fileName, mime) {
    var blob = new Blob([bytes], { type: mime });
    var url = URL.createObjectURL(blob);
    var a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    // Not in the page: a click there reaches the analytics tag, which reports link addresses.
    a.click();
    // A phone may ask where to save before it reads the file: a minute costs nothing.
    setTimeout(function () { URL.revokeObjectURL(url); }, 60000);
  }

  // "parts/left arm.stl" is saved as "left arm.glb".
  function baseStem(name) {
    return String(name || '').split('/').pop().replace(/\.(?:glb|gltf|3mf|stl|obj|ply|zip)$/i, '') || 'model';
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
        currentDisplayUnit = btn.getAttribute('data-vt-unit') || 'mm';
        renderInspector();
      });
    });

    document.querySelectorAll('[data-vt-source-unit]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        currentSourceUnit = btn.getAttribute('data-vt-source-unit') || 'mm';
        renderInspector();
      });
    });

    // Standing or lying: the numbers, the exports and the picture turn together.
    document.querySelectorAll('[data-vt-up]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var axis = btn.getAttribute('data-vt-up');
        if (!currentState || !currentState.upAxisOpen || !currentState.rawPositions || currentState.upAxis === axis) return;
        currentState.upAxis = axis;
        renderInspector();
        previewOrExplain(TOOLS.buildPreview(currentState), window.__SVOpenGeneration);
      });
    });

    if ($('vt-plate')) $('vt-plate').addEventListener('change', renderInspector);
    if ($('vt-scale-pct')) $('vt-scale-pct').addEventListener('input', renderInspector);

    document.querySelectorAll('[data-vt-scale]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var pct = parseFloat(btn.getAttribute('data-vt-scale'));
        if (Number.isFinite(pct) && pct > 0) {
          setScale(pct);
          renderInspector();
        }
      });
    });

    var fitBtn = $('vt-apply-fit');
    if (fitBtn) {
      fitBtn.addEventListener('click', function () {
        var pct = parseFloat(this.dataset.fitPct);
        if (Number.isFinite(pct) && pct > 0) {
          setScale(pct);
          renderInspector();
          toast('Scale set to ' + pct + '%');
        }
      });
    }

    var exportGlbBtn = $('vt-export-glb');
    if (exportGlbBtn) {
      exportGlbBtn.addEventListener('click', function () {
        readScaleField();
        if (!currentState || !scaleIsValid) return;
        try {
          var centerFloor = $('vt-glb-center') ? $('vt-glb-center').checked : true;
          var glbBytes = TOOLS.exportGlbBytes(currentState, {
            sourceUnit: currentState.unitFixed ? currentState.defaultUnit : currentSourceUnit,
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
        readScaleField();
        if (!currentState || !scaleIsValid) return;
        try {
          var stlBytes = TOOLS.exportBinaryStlBytes(currentState, {
            sourceUnit: currentState.unitFixed ? currentState.defaultUnit : currentSourceUnit,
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
        if (currentJob && this.value) openJob(currentJob, this.value);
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
        ensureSharedViewer().then(function (viewer) {
          if (typeof viewer.setAutoRotate === 'function') viewer.setAutoRotate(!autoRotating);
          autoRotating = !autoRotating;
          showRotation(viewer);
        }).catch(function () {});
      });
      // The engine listens to the same gestures: look once it has answered them.
      ['pointerdown', 'touchstart', 'wheel', 'keydown'].forEach(function (type) {
        if ($('vp-canvas')) $('vp-canvas').addEventListener(type, function () {
          setTimeout(function () {
            if (!$('vt-stage-tools').hidden) ensureSharedViewer().then(showRotation).catch(function () {});
          }, 0);
        }, { passive: true });
      });
    }

    var switchBtn = $('vt-switch-file');
    if (switchBtn) {
      switchBtn.addEventListener('click', function () {
        if (location.search) {
          location.href = location.pathname;
          return;
        }
        beginOpen(); // whatever is still loading must not come back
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

  wireControls();

  window.SVViewTools = {
    openLocalFiles: openLocalFiles,
    openSample: openSample,
    openDownloaded: openDownloaded,
  };
})();
