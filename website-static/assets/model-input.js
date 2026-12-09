/* Preserve the former /view link's glTF resource packing and 3MF conversion.
 * Filament is the renderer; the KMP bundle is loaded only for the 3MF parser.
 */
(function () {
  'use strict';
  var threeMfScript;
  var THREEMF_SCRIPT = '/js/sceneview-web.js?v=4.79.0';
  function fail(code, detail) { return new Error(detail || 'Could not prepare the model (' + code + ').'); }
  function fileNameOf(url) { return url.pathname.split('/').pop() || url.hostname; }
  function blobUrl(bytes, type) { return URL.createObjectURL(new Blob([bytes], { type: type })); }
  function loadScript(src) { return new Promise((resolve, reject) => {
    const script = document.createElement('script'); script.src = src;
    script.onload = resolve; script.onerror = () => reject(new Error('Could not load the 3MF converter.'));
    document.head.append(script);
  }); }
  async function download(url) {
    const response = await fetch(url, { credentials: 'omit', referrerPolicy: 'no-referrer' });
    if (!response.ok) throw new Error('The model host returned HTTP ' + response.status + '.');
    return response.arrayBuffer();
  }
    function decodeDataUri(uri) {
      var m = /^data:([^;,]*)((?:;[^;,]*)*?)(;base64)?,(.*)$/i.exec(uri);
      if (!m) throw fail('parse');
      if (!m[3]) return new TextEncoder().encode(decodeURIComponent(m[4]));
      var bin;
      try { bin = atob(m[4]); } catch (e) { throw fail('parse'); }
      var out = new Uint8Array(bin.length);
      for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
      return out;
    }

    function fetchResource(uri, baseUrl) {
      if (/^data:/i.test(uri)) return Promise.resolve(decodeDataUri(uri));
      var abs;
      try { abs = new URL(uri, baseUrl); } catch (e) { return Promise.reject(fail('parse')); }
      if (abs.protocol !== 'https:' && abs.origin !== location.origin) return Promise.reject(fail('insecure-resource'));
      return download(abs.href, function () {})
        .then(function (buf) { return new Uint8Array(buf); })
        .catch(function (e) {
          var err = fail('resource', fileNameOf(abs));
          err.cause = e;
          throw err;
        });
    }

    function imageMime(bytes, fallback) {
      if (bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47) return 'image/png';
      if (bytes[0] === 0xff && bytes[1] === 0xd8) return 'image/jpeg';
      if (bytes[0] === 0xab && bytes[1] === 0x4b && bytes[2] === 0x54 && bytes[3] === 0x58) return 'image/ktx2';
      return fallback || 'image/png';
    }

    function gltfToBlobUrl(buffer, baseUrl) {
      var json;
      try {
        json = JSON.parse(new TextDecoder('utf-8').decode(buffer));
      } catch (e) {
        return Promise.reject(fail('parse'));
      }
      if (!json || typeof json !== 'object' || !json.asset) return Promise.reject(fail('parse'));
      var buffers = Array.isArray(json.buffers) ? json.buffers : [];
      var images = Array.isArray(json.images) ? json.images : [];
      var imagesToPack = images.filter(function (img) { return img && typeof img.uri === 'string'; });

      return Promise.all([
        Promise.all(buffers.map(function (b) {
          if (!b || typeof b.uri !== 'string') return Promise.reject(fail('parse'));
          return fetchResource(b.uri, baseUrl);
        })),
        Promise.all(imagesToPack.map(function (img) { return fetchResource(img.uri, baseUrl); }))
      ]).then(function (fetched) {
        var bufferBytes = fetched[0];
        var imageBytes = fetched[1];
        var pad4 = function (n) { return (n + 3) & ~3; };
        var total = 0;
        var bufferOffsets = bufferBytes.map(function (bytes) { var at = total; total = pad4(total + bytes.length); return at; });
        var imageOffsets = imageBytes.map(function (bytes) { var at = total; total = pad4(total + bytes.length); return at; });
        var bin = new Uint8Array(total);
        bufferBytes.forEach(function (bytes, i) { bin.set(bytes, bufferOffsets[i]); });
        imageBytes.forEach(function (bytes, i) { bin.set(bytes, imageOffsets[i]); });

        (json.bufferViews || []).forEach(function (view) {
          if (!view || typeof view.buffer !== 'number' || view.buffer >= bufferOffsets.length) return;
          view.byteOffset = (view.byteOffset || 0) + bufferOffsets[view.buffer];
          view.buffer = 0;
        });
        json.bufferViews = json.bufferViews || [];
        imagesToPack.forEach(function (img, i) {
          var bytes = imageBytes[i];
          json.bufferViews.push({ buffer: 0, byteOffset: imageOffsets[i], byteLength: bytes.length });
          img.bufferView = json.bufferViews.length - 1;
          img.mimeType = imageMime(bytes, img.mimeType);
          delete img.uri;
        });
        if (total > 0) json.buffers = [{ byteLength: total }];
        else delete json.buffers;

        var jsonBytes = new TextEncoder().encode(JSON.stringify(json));
        var jsonLen = pad4(jsonBytes.length);
        var glbLen = 12 + 8 + jsonLen + (total > 0 ? 8 + total : 0);
        var glb = new Uint8Array(glbLen);
        var dv = new DataView(glb.buffer);
        dv.setUint32(0, 0x46546c67, true);   // 'glTF'
        dv.setUint32(4, 2, true);
        dv.setUint32(8, glbLen, true);
        dv.setUint32(12, jsonLen, true);
        dv.setUint32(16, 0x4e4f534a, true);  // 'JSON'
        glb.fill(0x20, 20, 20 + jsonLen);
        glb.set(jsonBytes, 20);
        if (total > 0) {
          dv.setUint32(20 + jsonLen, total, true);
          dv.setUint32(24 + jsonLen, 0x004e4942, true);  // 'BIN\0'
          glb.set(bin, 28 + jsonLen);
        }
        return blobUrl(glb, 'model/gltf-binary');
      });
    }

    function threeMfToBlobUrl(buffer) {
      if (!threeMfScript) threeMfScript = loadScript(THREEMF_SCRIPT);
      return threeMfScript.then(function () {
        var sv = window.sceneview;
        if (!sv || typeof sv.threeMfToGlb !== 'function') throw fail('converter');
        if (!sv.isThreeMf(buffer)) throw fail('parse');
        var glb;
        try { glb = sv.threeMfToGlb(buffer); } catch (e) { throw fail('parse'); }
        return blobUrl(glb, 'model/gltf-binary');
      });
    }


  window.SVModelInput = { async prepare(url, bytes) {
    const buffer = bytes || await download(url);
    const magic = new Uint8Array(buffer, 0, Math.min(4, buffer.byteLength));
    if (magic[0] === 0x50 && magic[1] === 0x4b) return threeMfToBlobUrl(buffer);
    if (magic[0] === 0x67 && magic[1] === 0x6c && magic[2] === 0x54 && magic[3] === 0x46) return blobUrl(buffer, 'model/gltf-binary');
    return gltfToBlobUrl(buffer, url);
  } };
})();
