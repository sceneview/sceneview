/**
 * The "open a 3D file" part of the widget served at `ui://widget/3d-file.html`.
 *
 * `widgets.ts` keeps the renderer, the theme, the host handshake and the phone link. This file adds
 * what a file from the user needs: getting its bytes, reading them, and writing its real size.
 * `widget-file-look.ts` holds the style, the markup and the studio of the view.
 *
 * The bytes come from one of three places, never through this server:
 *
 *  - the file viewer of ChatGPT desktop (`open_3d_file`, OpenAI's file entrypoint). The host passes
 *    a name and an opaque `resourceUri`, and answers `resources/read` on it by itself;
 *  - a file attached to a ChatGPT conversation (`view_3d_file`, `openai/fileParams`), read from the
 *    temporary address that ChatGPT gives;
 *  - the file picker, or a drop on the view, in every host.
 *
 * Reading is `SVModelTools` (`website-static/assets/model-tools.js`), the code of the viewer on
 * sceneview.dev: one parser, one set of numbers, tested by `tools/test-model-tools.cjs`.
 *
 * The strings are `String.raw`: a backslash reaches the browser as written.
 */

import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";

/** What the picker and the ChatGPT desktop file viewer offer to open. */
export const OPENABLE_EXTENSIONS = [".stl", ".3mf", ".glb", ".obj", ".ply"] as const;

export const MODEL_TOOLS_JS_URL = `https://sceneview.dev/assets/model-tools.js?v=${LATEST_SCENEVIEW_RELEASE}`;

/** Where a person gets the phone app that opens an STL or a GLB in AR. */
const PHONE_APP_URL = "https://ar.sceneview.dev/";

export const FILE_JS = String.raw`
      // ── A file from the user ─────────────────────────────────────────────
      //
      // Whatever finishes late compares its turn with fileTurn and steps aside for the file opened
      // after it.

      var MODEL_TOOLS_URL = "${MODEL_TOOLS_JS_URL}";
      var PHONE_APP_URL = "${PHONE_APP_URL}";
      var TRIES_AFTER_CHANGE_MS = 300;

      var fileTurn = 0;
      var file = null;          // { name, state, blobUrl, glb } of the model on screen
      var hostFile = null;      // { name, uri, etag } while the host is the one that reads the file
      var attachmentId = null;  // the ChatGPT attachment on screen, to open it once
      var shownUnit = "mm";     // how lengths are written; never changes the model
      var sourceUnit = "mm";    // what one unit of an STL, OBJ or PLY is worth
      var unitChosen = false;   // the person confirmed the unit of the file
      var dimsVisible = true;
      var stageEl = document.getElementById("stage");
      var dimsEl = document.getElementById("dims");
      var picker = document.getElementById("picker");
      var pickNote = document.getElementById("pick-note");
      var pickInput = document.getElementById("pick");
      var facts = document.getElementById("facts");
      var saveGlb = document.getElementById("save-glb");
      var stageTools = document.getElementById("stage-tools");
      var toggleDimsBtn = document.getElementById("toggle-dims");
      var toggleSpinBtn = document.getElementById("toggle-spin");
      var resetViewBtn = document.getElementById("reset-view");
      var hintEl = document.getElementById("hint");

      // Requests whose answer matters, next to the yes/no ones of request(). Separate ids.
      var nextCallId = 100000;
      var calls = {};
      function hostCall(method, params, ms) {
        return new Promise(function (resolve, reject) {
          var id = nextCallId++;
          var timer = setTimeout(function () {
            delete calls[id];
            reject(new Error("The app did not answer."));
          }, ms || 10000);
          calls[id] = function (msg) {
            clearTimeout(timer);
            delete calls[id];
            if (msg.error) reject(new Error(msg.error.message || "The app refused."));
            else resolve(msg.result || {});
          };
          post({ jsonrpc: "2.0", id: id, method: method, params: params });
        });
      }

      window.addEventListener("message", function (event) {
        if (event.source !== window.parent) return;
        var msg = event.data;
        if (!msg || typeof msg !== "object" || msg.jsonrpc !== "2.0" || disposed) return;
        if (msg.method === "ui/notifications/tool-input" && msg.params) openFromHost(msg.params.arguments, true);
        else if (msg.method === "ui/notifications/tool-result" && msg.params) openFromHost(msg.params.structuredContent, false);
        else if (msg.method === "notifications/resources/updated" && msg.params) hostFileChanged(msg.params.uri);
        else if (msg.method === "ui/notifications/host-context-changed") keepClear(msg.params);
        else if (msg.id === INIT_ID && msg.result) {
          keepClear(msg.result.hostContext);
          // What the host can do decides what is offered: a file may already be open.
          if (file) showFacts();
        }
        else if (!msg.method && calls[msg.id]) calls[msg.id](msg);
      });
      window.addEventListener("openai:set_globals", function () {
        try { if (window.openai && window.openai.toolInput) openFromHost(window.openai.toolInput, true); } catch (e) { /* no host */ }
      });

      // A change of context carries only what changed.
      var insets = { top: 0, bottom: 0 }, composer = 0;
      function keepClear(context) {
        if (!context) return;
        if (context.safeAreaInsets) insets = { top: Number(context.safeAreaInsets.top) || 0, bottom: Number(context.safeAreaInsets.bottom) || 0 };
        var rects = context["openai/occludingRects"];
        if (Array.isArray(rects)) composer = rects.reduce(function (most, rect) {
          // Only what sits on the lower half: a banner at the top is not a composer.
          return rect && rect.y > innerHeight / 2 ? Math.max(most, innerHeight - rect.y + 8) : most;
        }, 0);
        var style = document.documentElement.style;
        style.setProperty("--sv-covered-top", insets.top + "px");
        style.setProperty("--sv-covered-bottom", Math.max(insets.bottom, composer) + "px");
      }

      // The same file is announced twice, by the tool's input and by its result.
      function openFromHost(args, isInput) {
        var given = args && args.file;
        if (given && typeof given.resourceUri === "string" && given.resourceUri) {
          if (hostFile && hostFile.uri === given.resourceUri) return;
          if (hostFile) hostCall("resources/unsubscribe", { uri: hostFile.uri }).catch(function () { /* host cleans up */ });
          hostFile = { name: String(given.name || "model"), uri: given.resourceUri, etag: null };
          openHostFile(hostFile, false);
        } else if (given && (given.file_id || given.download_url)) {
          var id = given.file_id || given.download_url;
          if (attachmentId === id) return;
          attachmentId = id;
          openAttachment(given);
        } else if (isInput && !file && !hostFile && !attachmentId) {
          showPicker();
        }
      }

      function decodeBase64(text) {
        if (typeof Uint8Array.fromBase64 === "function") return Uint8Array.fromBase64(text);
        var raw = atob(text), bytes = new Uint8Array(raw.length);
        for (var i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
        return bytes;
      }

      function encodeBase64(bytes) {
        if (typeof bytes.toBase64 === "function") return bytes.toBase64();
        var parts = [];
        for (var i = 0; i < bytes.length; i += 32768) parts.push(String.fromCharCode.apply(null, bytes.subarray(i, i + 32768)));
        return btoa(parts.join(""));
      }

      // ChatGPT desktop answers for this address itself; the bytes do not go through a server.
      async function openHostFile(target, again) {
        var turn = ++fileTurn;
        if (!again) showWaiting(target.name);
        try {
          var result = await hostCall("resources/read", {
            uri: target.uri, _meta: { "openai/resource": { representation: "blob" } },
          }, 60000);
          if (turn !== fileTurn) return;
          var contents = result.contents || [];
          var content = contents.find(function (c) { return c.uri === target.uri; }) || contents[0];
          if (!content) throw new Error("The app returned no file.");
          var details = (content._meta && content._meta["openai/resource"]) || {};
          if (again && details.etag && details.etag === target.etag) return;
          target.etag = details.etag || null;
          var bytes = typeof content.blob === "string" ? decodeBase64(content.blob) : new TextEncoder().encode(content.text || "");
          await readFiles({ name: target.name, buffer: bytes.buffer }, turn, again);
          if (!again) hostCall("resources/subscribe", { uri: target.uri }).catch(function () { /* shown once, not followed */ });
        } catch (error) {
          if (turn !== fileTurn) return;
          // A program that writes the file again leaves it unreadable for a moment: keep what is shown.
          if (again) return;
          hostFile = null;
          var canRead = hostCapabilities && hostCapabilities.experimental && hostCapabilities.experimental["openai/resource"];
          showPicker(error.forVisitor ? error.message : canRead
            ? "The app could not read this file. Choose it here instead."
            : "This version of the app cannot hand over the file. Update it, or choose the file here.");
        }
      }

      // A slicer, a CAD tool or the assistant wrote the file again: show the new shape, same camera.
      var changeTimer = null;
      function hostFileChanged(uri) {
        if (!hostFile || hostFile.uri !== uri) return;
        clearTimeout(changeTimer);
        changeTimer = setTimeout(function () { if (hostFile && hostFile.uri === uri) openHostFile(hostFile, true); }, TRIES_AFTER_CHANGE_MS);
      }

      async function openAttachment(given) {
        var turn = ++fileTurn;
        var name = String(given.file_name || "attached file");
        showWaiting(name);
        try {
          var url = given.download_url;
          var openai = window.openai;
          if (given.file_id && openai && typeof openai.getFileDownloadUrl === "function") {
            try { url = (await openai.getFileDownloadUrl({ fileId: given.file_id })).downloadUrl || url; } catch (e) { /* the given address may still work */ }
          }
          var response = await deadline(fetch(url, { credentials: "omit", referrerPolicy: "no-referrer" }), 60000, "The download timed out.");
          if (!response.ok) throw new Error("HTTP " + response.status);
          var buffer = await response.arrayBuffer();
          if (turn === fileTurn) await readFiles({ name: name, buffer: buffer }, turn, false);
        } catch (error) {
          if (turn !== fileTurn) return;
          attachmentId = null;
          showPicker(error.forVisitor ? error.message : "The app did not let this view read the attached file. Choose the same file here.");
        }
      }

      function openPicked(list) {
        var picked = list && list[0];
        if (!picked) return;
        var turn = ++fileTurn;
        hostFile = null;
        showWaiting(picked.name);
        readFiles(picked, turn, false).catch(function (error) {
          if (turn === fileTurn) showPicker(error.forVisitor ? error.message : "This file could not be read.");
        });
      }
      pickInput.addEventListener("change", function () { openPicked(pickInput.files); pickInput.value = ""; });
      document.addEventListener("dragover", function (event) { event.preventDefault(); picker.classList.add("over"); });
      document.addEventListener("dragleave", function (event) { if (!event.relatedTarget) picker.classList.remove("over"); });
      document.addEventListener("drop", function (event) {
        event.preventDefault();
        picker.classList.remove("over");
        openPicked(event.dataTransfer && event.dataTransfer.files);
      });
      document.getElementById("open-other").addEventListener("click", function () { pickInput.click(); });

      if (toggleDimsBtn) {
        toggleDimsBtn.addEventListener("click", function () {
          dimsVisible = !dimsVisible;
          toggleDimsBtn.setAttribute("aria-pressed", String(dimsVisible));
          if (dimsVisible) drawDims(); else clearDims();
        });
      }
      if (toggleSpinBtn) {
        toggleSpinBtn.addEventListener("click", function () {
          if (!viewer || !viewer.setAutoRotate) return;
          var next = toggleSpinBtn.getAttribute("aria-pressed") !== "true";
          interacted = false;
          viewer.setAutoRotate(next);
          toggleSpinBtn.setAttribute("aria-pressed", String(next));
        });
      }
      if (resetViewBtn) {
        resetViewBtn.addEventListener("click", function () {
          if (!viewer) return;
          interacted = false;
          if (file) file.camera = null;
          if (viewer.setAutoRotate) viewer.setAutoRotate(false);
          if (toggleSpinBtn) toggleSpinBtn.setAttribute("aria-pressed", "false");
          framePreview();
          drawDims();
        });
      }

      // When user drags/zooms on canvas, reflect turntable off in the Spin button.
      canvasWrap.addEventListener("pointerdown", function () {
        if (toggleSpinBtn) toggleSpinBtn.setAttribute("aria-pressed", "false");
      }, { capture: true, passive: true });
      canvasWrap.addEventListener("wheel", function () {
        if (toggleSpinBtn) toggleSpinBtn.setAttribute("aria-pressed", "false");
      }, { capture: true, passive: true });

      var toolsPromise = null;
      function loadModelTools() {
        if (!toolsPromise) toolsPromise = loadScript(MODEL_TOOLS_URL).then(function () {
          if (!window.SVModelTools) throw new Error("The file reader did not start.");
          return window.SVModelTools;
        }).catch(function (error) { toolsPromise = null; throw error; });
        return toolsPromise;
      }

      async function readFiles(input, turn, again) {
        var tools = await loadModelTools();
        // The reader runs in this page, since a worker cannot start from another origin, and it then
        // keeps to a phone's limits. A computer takes the reader's full ones.
        var limits = matchMedia("(pointer: fine)").matches ? { maxFileBytes: 300 * 1048576, maxTriangles: 3000000 } : null;
        var read = await tools.openModel(input, { limits: limits }).promise;
        if (turn !== fileTurn || disposed) return;
        var previous = file;
        var camera = again && interacted && viewer && viewer.getCameraOrbit ? viewer.getCameraOrbit() : null;
        file = {
          name: read.selectedEntry || read.modelState.name,
          state: read.modelState,
          glb: read.previewGlbBytes,
          camera: camera,
          blobUrl: URL.createObjectURL(new Blob([read.previewGlbBytes], { type: "model/gltf-binary" })),
        };
        if (previous) URL.revokeObjectURL(previous.blobUrl);
        if (!again) {
          sourceUnit = read.modelState.defaultUnit || "mm";
          unitChosen = false;
          interacted = false;
          document.getElementById("source-unit").value = sourceUnit;
          var size = tools.computeMeasurements(read.modelState, sourceUnit, 100);
          shownUnit = size.measured && tools.displayUnitFor(size) === "m" ? "cm" : "mm";
          if (toggleSpinBtn) toggleSpinBtn.setAttribute("aria-pressed", "false");
        }
        picker.hidden = true;
        // The numbers come from the file, so they are there before the picture and without it.
        showFacts();
        // Still: a part is easier to measure when it does not turn by itself.
        render({ modelUrl: file.blobUrl, title: file.name, alt: "3D view of " + file.name, autoRotate: false });
        formatEl.textContent = file.state.format;
      }

      function forgetFile() {
        // The assistant must not go on answering about a part that left the screen.
        if (file && hostCapabilities && hostCapabilities.updateModelContext)
          hostCall("ui/update-model-context", { content: [] }).catch(function () { /* the host said no */ });
        if (file) URL.revokeObjectURL(file.blobUrl);
        file = null;
        formatEl.textContent = "3D";
        clearDims();
      }

      function showWaiting(name) {
        if (loadController) { loadController.abort(); loadController = null; }
        pending = null;
        rendered = null;
        picker.hidden = true;
        placeholder.hidden = true;
        errorEl.hidden = true;
        facts.hidden = true;
        arEl.hidden = true;
        forgetFile();
        canvas.style.opacity = "0";
        loader.hidden = false;
        titleEl.textContent = cleanTitle(name);
        syncStageState("loading");
      }

      function showPicker(note) {
        loader.hidden = true;
        placeholder.hidden = true;
        errorEl.hidden = true;
        facts.hidden = true;
        arEl.hidden = true;
        forgetFile();
        pickNote.textContent = note || "";
        pickNote.hidden = !note;
        titleEl.textContent = "3D file viewer";
        picker.hidden = false;
        syncStageState("empty");
        notifyReady();
      }

      function measurements() {
        return window.SVModelTools.computeMeasurements(file.state, sourceUnit, 100);
      }

      function lengthText(m, axis) {
        return window.SVModelTools.formatLength(m[shownUnit][axis], shownUnit) + " " + shownUnit;
      }

      function showFacts() {
        var state = file.state, m = measurements(), mesh = state.analysis;
        facts.hidden = false;
        document.getElementById("fact-size").textContent = m.measured
          ? ["w", "d", "h"].map(function (axis) { return window.SVModelTools.formatLength(m[shownUnit][axis], shownUnit); }).join(" × ") + " " + shownUnit
          : "Size not measured";
        facts.querySelectorAll("[data-unit]").forEach(function (button) {
          button.setAttribute("aria-pressed", String(button.getAttribute("data-unit") === shownUnit));
        });
        document.getElementById("fact-source").hidden = !!state.unitFixed || !m.measured;
        var parts = [];
        if (mesh.triangles) parts.push(mesh.triangles.toLocaleString("en-US") + " triangles");
        if (m.volumeCm3 !== null) parts.push(Number(m.volumeCm3.toPrecision(3)).toLocaleString("en-US") + " cm³");
        if (mesh.topologyChecked) parts.push(mesh.watertight ? "closed mesh" : "open mesh");
        document.getElementById("fact-mesh").textContent = parts.join(" · ");
        document.getElementById("fact-note").textContent = !m.measured ? state.notes.join(" ")
          : state.unitFixed ? "Width × depth × height, as written in the file."
          : unitChosen ? "Width × depth × height, with the unit you chose."
          : "Width × depth × height. " + state.formatId.toUpperCase() + " files do not say their unit: read as millimeters.";
        showPhonePath(m);
        saveGlb.hidden = !(hostCapabilities && hostCapabilities.downloadFile) || state.formatId === "glb" || !m.measured;
        syncStageState(pending ? "loading" : "ready");
        tellAssistant(m);
        if (viewer && !pending) drawDims();
      }

      document.getElementById("source-unit").addEventListener("change", function (event) {
        sourceUnit = event.target.value;
        unitChosen = true;
        if (file) showFacts();
      });
      facts.addEventListener("click", function (event) {
        var unit = event.target.getAttribute && event.target.getAttribute("data-unit");
        if (unit && file) { shownUnit = unit; showFacts(); }
      });

      // ── The way to the phone ─────────────────────────────────────────────
      //
      // The file stays on this device, so no link can carry the model. What a link can carry is
      // its size: the SceneView app then draws a box of that size in the room. For the model
      // itself, the person sends the file to the phone.
      function sizeLink(m) {
        if (!m.measured) return null;
        var size = [m.m.w, m.m.h, m.m.d].map(function (v) { return Number(v.toFixed(4)); });
        // The limits of the app: more than 1 cm and at most 10 m on each side.
        if (size.some(function (v) { return !(v > 0.01 && v <= 10); })) return null;
        var answer = {
          v: 1, object: { kind: "box", sizeM: size },
          dimensionSource: file.state.unitFixed || unitChosen ? "measured" : "estimated",
          placement: Math.max.apply(null, size) <= 0.6 ? "table" : "floor",
          // Not the file's name: the link leaves this device.
          label: file.state.formatId.toUpperCase() + " model",
        };
        return "https://sceneview.dev/open?demo=spatial-answer&answer=" +
          btoa(JSON.stringify(answer)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
      }

      function showPhonePath(m) {
        // The app that draws the size exists on Android only: an iPhone gets no link that ends nowhere.
        var iPhone = /iPhone|iPad|iPod/.test(navigator.userAgent);
        updateArAction({ url: iPhone ? null : sizeLink(m) });
        var note = document.getElementById("phone-note");
        var what = file.state.formatId === "glb" || file.state.formatId === "stl" ? "this file" : "a GLB or STL of it";
        note.textContent = "To place the model itself in AR, " + (matchMedia("(pointer: coarse)").matches
          ? "open " + what + " in "
          : "send " + what + " to your phone and open it in ");
        var link = document.createElement("a");
        link.href = PHONE_APP_URL;
        link.target = "_blank";
        link.rel = "noopener";
        link.textContent = "3D AR Viewer";
        link.addEventListener("click", function (event) { openLink(event, PHONE_APP_URL); });
        note.append(link, ".");
      }

      saveGlb.addEventListener("click", function () {
        if (!file) return;
        var bytes = new Uint8Array(window.SVModelTools.exportGlbBytes(file.state, { sourceUnit: sourceUnit, scalePct: 100 }));
        var name = file.name.replace(/^.*[\\/]/, "").replace(/\.[^.]+$/, "") + ".glb";
        hostCall("ui/download-file", { contents: [{ type: "resource", resource: {
          uri: "file:///" + encodeURIComponent(name), mimeType: "model/gltf-binary", blob: encodeBase64(bytes),
        } }] }, 120000).catch(function () { /* the person said no, or the host did */ });
      });

      // "Will it fit my printer?" is a question for the conversation: give it the numbers on screen.
      function tellAssistant(m) {
        var can = hostCapabilities && hostCapabilities.updateModelContext;
        if (!can) return;
        var mm = function (v) { return Number(v.toFixed(3)); };
        var state = file.state, mesh = state.analysis;
        var seen = {
          file: file.name, format: state.format,
          sizeMm: m.measured ? { width: mm(m.mm.w), depth: mm(m.mm.d), height: mm(m.mm.h) } : null,
          unit: state.unitFixed ? "stated by the file" : unitChosen ? "chosen by the user: " + sourceUnit : "not in the file, assumed " + sourceUnit,
          triangles: mesh.triangles || null,
          volumeCm3: m.volumeCm3 === null ? null : Number(m.volumeCm3.toPrecision(4)),
          closedMesh: mesh.topologyChecked ? mesh.watertight : null,
        };
        var params = typeof can === "object" && Object.keys(can).length && !can.structuredContent
          ? { content: [{ type: "text", text: "3D file on screen: " + JSON.stringify(seen) }] }
          : { structuredContent: { openModel: seen } };
        hostCall("ui/update-model-context", params).catch(function () { /* optional */ });
      }

      // ── Dimension lines ──────────────────────────────────────────────────
      //
      // Drawn in SVG over the canvas, from the camera of the last frame. Both renderers describe
      // their camera the same way.
      var followed = null;
      function fileShown() {
        if (file && file.camera && viewer.setCameraOrbit) viewer.setCameraOrbit(file.camera);
        if (viewer.onFrame && viewer !== followed) { followed = viewer; viewer.onFrame(drawDims); }
        syncStageState("ready");
        drawDims();
      }

      function clearDims() { dimsEl.replaceChildren(); }

      function modelBounds() {
        if (viewer.getModelBounds) return viewer.getModelBounds();
        return viewer._asset && viewer._assetBox ? viewer._assetBox(viewer._asset) : null;
      }

      function projector(orbit, width, height) {
        var t = orbit.target;
        var eye = [t[0] + Math.sin(orbit.angle) * orbit.radius, orbit.height, t[2] + Math.cos(orbit.angle) * orbit.radius];
        var f = [t[0] - eye[0], t[1] - eye[1], t[2] - eye[2]], n = Math.hypot(f[0], f[1], f[2]) || 1;
        f = [f[0] / n, f[1] / n, f[2] / n];
        var side = Math.hypot(f[0], f[2]) || 1;
        var right = [-f[2] / side, 0, f[0] / side];
        var up = [-right[2] * f[1], right[2] * f[0] - right[0] * f[2], right[0] * f[1]];
        var scale = height / 2 / Math.tan(orbit.fov * Math.PI / 360);
        var project = function (p) {
          var d = [p[0] - eye[0], p[1] - eye[1], p[2] - eye[2]];
          var depth = d[0] * f[0] + d[1] * f[1] + d[2] * f[2];
          if (!(depth > 0)) return null;
          return [
            width / 2 + (d[0] * right[0] + d[2] * right[2]) / depth * scale,
            height / 2 - (d[0] * up[0] + d[1] * up[1] + d[2] * up[2]) / depth * scale,
          ];
        };
        project.eye = eye;
        return project;
      }

      function svgEl(tag, attrs) {
        var el = document.createElementNS("http://www.w3.org/2000/svg", tag);
        for (var k in attrs) el.setAttribute(k, attrs[k]);
        return el;
      }

      function drawDims() {
        if (!dimsVisible || !file || pending || disposed || !viewer || !viewer.getCameraOrbit) { clearDims(); return; }
        var m = measurements(), box = modelBounds();
        if (!m.measured || !box) { clearDims(); return; }
        var lo = box.min, hi = box.max;
        var width = canvas.clientWidth, height = canvas.clientHeight;
        if (width < 40 || height < 40) { clearDims(); return; }
        var project = projector(viewer.getCameraOrbit(), width, height), eye = project.eye;
        var extent = Math.max(hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2]), gap = extent * 0.09;
        var center3 = [(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2];
        var center2 = project(center3) || [width / 2, height / 2];

        var sx = eye[0] > center3[0] ? 1 : -1, sz = eye[2] > center3[2] ? 1 : -1;
        var nearX = sx > 0 ? hi[0] : lo[0], farX = sx > 0 ? lo[0] : hi[0];
        var nearZ = sz > 0 ? hi[2] : lo[2], farZ = sz > 0 ? lo[2] : hi[2];
        var a = project([nearX, lo[1], farZ]), b = project([farX, lo[1], nearZ]);
        var first = a && b && a[0] < b[0];
        var hx = first ? nearX + sx * gap : farX - sx * gap;
        var hz = first ? farZ - sz * gap : nearZ + sz * gap;
        var hxCorner = first ? nearX : farX;
        var hzCorner = first ? farZ : nearZ;

        // Each spec: [axisKey, axisTag, start3D, end3D, extStart3D, extEnd3D]
        var specs = [
          ["w", "W", [lo[0], lo[1], nearZ + sz * gap], [hi[0], lo[1], nearZ + sz * gap], [lo[0], lo[1], nearZ], [hi[0], lo[1], nearZ]],
          ["d", "D", [nearX + sx * gap, lo[1], lo[2]], [nearX + sx * gap, lo[1], hi[2]], [nearX, lo[1], lo[2]], [nearX, lo[1], hi[2]]],
          ["h", "H", [hx, lo[1], hz], [hx, hi[1], hz], [hxCorner, lo[1], hzCorner], [hxCorner, hi[1], hzCorner]],
        ];

        var shapes = [];
        var pills = [];
        specs.forEach(function (spec) {
          var p = project(spec[2]), q = project(spec[3]);
          if (!p || !q) return;
          var length = Math.hypot(q[0] - p[0], q[1] - p[1]);
          if (length < 28) return;

          // Subtle dashed witness lines tying measurement endpoints to the part's real bounds.
          var ep = project(spec[4]), eq = project(spec[5]);
          if (ep) shapes.push(svgEl("line", { class: "dim-ext", x1: ep[0].toFixed(1), y1: ep[1].toFixed(1), x2: p[0].toFixed(1), y2: p[1].toFixed(1) }));
          if (eq) shapes.push(svgEl("line", { class: "dim-ext", x1: eq[0].toFixed(1), y1: eq[1].toFixed(1), x2: q[0].toFixed(1), y2: q[1].toFixed(1) }));

          // Main dimension line + crisp end caps.
          var nx = -(q[1] - p[1]) / length, ny = (q[0] - p[0]) / length;
          var tick = 4.5;
          shapes.push(svgEl("line", { class: "dim-line", x1: p[0].toFixed(1), y1: p[1].toFixed(1), x2: q[0].toFixed(1), y2: q[1].toFixed(1) }));
          shapes.push(svgEl("line", { class: "dim-tick", x1: (p[0] - nx * tick).toFixed(1), y1: (p[1] - ny * tick).toFixed(1), x2: (p[0] + nx * tick).toFixed(1), y2: (p[1] + ny * tick).toFixed(1) }));
          shapes.push(svgEl("line", { class: "dim-tick", x1: (q[0] - nx * tick).toFixed(1), y1: (q[1] - ny * tick).toFixed(1), x2: (q[0] + nx * tick).toFixed(1), y2: (q[1] + ny * tick).toFixed(1) }));

          // Push the pill cleanly outward from the projected model center so it never covers the mesh or line.
          var midX = (p[0] + q[0]) / 2, midY = (p[1] + q[1]) / 2;
          var sign = (midX - center2[0]) * nx + (midY - center2[1]) * ny >= 0 ? 1 : -1;
          var ox = nx * sign, oy = ny * sign;
          var offsetDist = 17;
          var valStr = lengthText(m, spec[0]);
          var pillW = Math.round(valStr.length * 7.2 + 28);
          var pillH = 22;
          var rawX = midX + ox * offsetDist;
          var rawY = midY + oy * offsetDist;
          // If pushing outward on a narrow screen would slam the pill back onto the model,
          // keep it centered cleanly on the dimension line itself.
          if (rawX < pillW / 2 + 6 && midX > rawX) rawX = midX;
          if (rawX > width - pillW / 2 - 6 && midX < rawX) rawX = midX;
          var cx = Math.min(width - pillW / 2 - 6, Math.max(pillW / 2 + 6, rawX));
          var cy = Math.min(height - pillH / 2 - 6, Math.max(pillH / 2 + 6, rawY));
          pills.push({ axis: spec[1], val: valStr, x: cx, y: cy, w: pillW, h: pillH });
        });

        // De-overlap pills vertically if two sit close on narrow viewports.
        for (var i = 0; i < pills.length; i++) {
          for (var j = 0; j < i; j++) {
            var aPill = pills[i], bPill = pills[j];
            if (Math.abs(aPill.x - bPill.x) < (aPill.w + bPill.w) / 2 + 4 && Math.abs(aPill.y - bPill.y) < (aPill.h + bPill.h) / 2 + 4) {
              var push = (aPill.y >= bPill.y ? 1 : -1) * (aPill.h + 5);
              aPill.y = Math.min(height - aPill.h / 2 - 6, Math.max(aPill.h / 2 + 6, aPill.y + push));
            }
          }
        }

        pills.forEach(function (pill) {
          var g = svgEl("g", {});
          var left = pill.x - pill.w / 2;
          var top = pill.y - pill.h / 2;
          g.appendChild(svgEl("rect", {
            class: "dim-pill-bg",
            x: left.toFixed(1),
            y: top.toFixed(1),
            width: pill.w,
            height: pill.h,
            rx: 6,
          }));
          var labelEl = svgEl("text", {
            class: "dim-label",
            x: pill.x.toFixed(1),
            y: pill.y.toFixed(1),
          });
          var axisSpan = svgEl("tspan", { class: "dim-axis" });
          axisSpan.textContent = pill.axis + " ";
          var valSpan = svgEl("tspan", { class: "dim-val" });
          valSpan.textContent = pill.val;
          labelEl.appendChild(axisSpan);
          labelEl.appendChild(valSpan);
          g.appendChild(labelEl);
          shapes.push(g);
        });

        dimsEl.replaceChildren.apply(dimsEl, shapes);
      }
`;

/** Runs last: a file may already be waiting; otherwise the host gets a moment to announce one. */
export const FILE_BOOT_JS = String.raw`
      try { if (window.openai && window.openai.toolInput) openFromHost(window.openai.toolInput, true); } catch (e) { /* no host */ }
      if (window.parent === window) showPicker();
      else setTimeout(function () {
        if (!file && !hostFile && !attachmentId && picker.hidden && !fileTurn) showPicker();
      }, 4000);
`;
