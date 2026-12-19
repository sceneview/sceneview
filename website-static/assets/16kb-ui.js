/**
 * Interactive UI controller for https://sceneview.dev/16kb/
 * Runs 100% locally in the browser using window.SceneView16KB.
 */
(function () {
  "use strict";

  var api = window.SceneView16KB;
  if (!api) return;

  var OC_DIAGNOSTIC =
    "https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798?utm_source=16kb_checker&utm_medium=site";
  var OC_MIGRATION_PR =
    "https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802?utm_source=16kb_checker&utm_medium=site";

  var PRESETS = {
    "google-sceneform": [
      "plugins {",
      '    id("com.android.application") version "8.3.2"',
      "}",
      "",
      "android {",
      "    compileSdk = 35",
      "}",
      "",
      "dependencies {",
      '    implementation("com.google.ar.sceneform.ux:sceneform-ux:1.17.1")',
      '    implementation("com.google.ar.sceneform:assets:1.17.1")',
      "}",
    ].join("\n"),
    "sceneform-123": [
      "plugins {",
      '    id("com.android.application") version "8.4.2"',
      "}",
      "",
      "dependencies {",
      '    implementation("com.gorisse.thomas.sceneform:sceneform:1.23.0")',
      "}",
    ].join("\n"),
    "sceneview-22": [
      "[versions]",
      'agp = "8.7.2"',
      'sceneview = "2.2.1"',
      "",
      "[libraries]",
      'arsceneview = { group = "io.github.sceneview", name = "arsceneview", version.ref = "sceneview" }',
      "",
      "[plugins]",
      'android-application = { id = "com.android.application", version.ref = "agp" }',
    ].join("\n"),
  };

  var dropZone = document.getElementById("kb16-drop");
  var filePicker = document.getElementById("kb16-file");
  var gradleInput = document.getElementById("kb16-gradle-text");
  var gradleRunBtn = document.getElementById("kb16-gradle-run");
  var resultsHost = document.getElementById("kb16-results");
  var statusEl = document.getElementById("kb16-status");

  var lastResult = null;
  var activeRunId = 0;

  function plural(n, singular, pluralForm) {
    return n + " " + (n === 1 ? singular : pluralForm);
  }

  function track(eventName, params) {
    if (typeof window.gtag === "function") {
      window.gtag("event", eventName, params || {});
    }
  }

  function escapeHtml(str) {
    return String(str == null ? "" : str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function formatBytes(bytes) {
    if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(2) + " MB";
    if (bytes >= 1024) return (bytes / 1024).toFixed(1) + " KB";
    return bytes + " B";
  }

  function verdictBadge(verdict) {
    if (verdict === "pass") {
      return '<span class="kb16-badge kb16-badge--pass">16 KB binary checks passed</span>';
    }
    if (verdict === "no-native-64") {
      return '<span class="kb16-badge kb16-badge--pass">No native code (16 KB compatible)</span>';
    }
    if (verdict === "verify-apk") {
      return '<span class="kb16-badge kb16-badge--warn">Verify your APK or AAB</span>';
    }
    if (verdict === "fail") {
      return '<span class="kb16-badge kb16-badge--fail">Not 16 KB ready</span>';
    }
    return '<span class="kb16-badge kb16-badge--warn">Needs manual check</span>';
  }

  function statusBadge(status) {
    if (status === "pass") return '<span class="kb16-pill kb16-pill--pass">PASS</span>';
    if (status === "ok-dep") return '<span class="kb16-pill kb16-pill--pass">16 KB VERSION</span>';
    if (status === "fail" || status === "fail-elf") {
      return '<span class="kb16-pill kb16-pill--fail">FAIL (4 KB ELF)</span>';
    }
    if (status === "fail-relro") {
      return '<span class="kb16-pill kb16-pill--fail">FAIL (RELRO)</span>';
    }
    if (status === "fail-zip-align") {
      return '<span class="kb16-pill kb16-pill--fail">FAIL (ZIP align)</span>';
    }
    if (status === "exempt-32bit") {
      return '<span class="kb16-pill kb16-pill--muted">32-bit (exempt)</span>';
    }
    if (status === "parse-error") {
      return '<span class="kb16-pill kb16-pill--warn">UNREADABLE</span>';
    }
    return '<span class="kb16-pill kb16-pill--warn">' + escapeHtml(status.toUpperCase()) + "</span>";
  }

  function renderBundleConfigMeta(bc) {
    if (!bc) return "";
    if (!bc.ok) {
      return " · BundleConfig.pb: unreadable (" + escapeHtml(bc.error) + ")";
    }
    var detail =
      bc.status === "compressed"
        ? "compressed .so (extractNativeLibs=true)"
        : bc.effectiveAlignment;
    return (
      " · BundleConfig.pb: " +
      escapeHtml(detail) +
      (bc.bundletoolVersion ? " (bundletool " + escapeHtml(bc.bundletoolVersion) + ")" : "")
    );
  }

  function renderError(fileName, message) {
    lastResult = null;
    if (!resultsHost) return;
    resultsHost.innerHTML =
      '<div class="card kb16-result-panel">' +
      '<div class="kb16-result-head"><div>' +
      '<span class="kb16-badge kb16-badge--warn">Could not inspect archive</span>' +
      "<h3>" + escapeHtml(fileName) + " could not be read completely.</h3>" +
      '<p class="note">' + escapeHtml(message) + "</p>" +
      "</div></div>" +
      '<ul class="kb16-bullets">' +
      "<li>A truncated, corrupted, or encrypted archive cannot be trusted as 16 KB compatible.</li>" +
      "<li>Verify the build with Android Studio (Build &gt; Analyze APK), Google's <code>check_elf_alignment.sh</code>, or <code>zipalign -c -P 16 -v 4</code>.</li>" +
      "</ul></div>";
    resultsHost.hidden = false;
    resultsHost.scrollIntoView({ behavior: "smooth", block: "nearest" });
  }

  function renderResult(res) {
    lastResult = res;
    if (!resultsHost) return;

    var parts = [];
    parts.push('<div class="card kb16-result-panel">');
    parts.push('<div class="kb16-result-head">');
    parts.push("<div>");
    parts.push(verdictBadge(res.verdict));
    parts.push("<h3>" + escapeHtml(res.recommendations.headline) + "</h3>");
    if (res.mode === "archive") {
      parts.push(
        '<p class="note">' +
          escapeHtml(res.fileName) +
          " (" +
          escapeHtml(res.archiveKind.toUpperCase()) +
          ", " +
          escapeHtml(formatBytes(res.fileSize)) +
          ") · " +
          res.summary.passed64Count +
          "/" +
          plural(res.summary.libs64Count, "64-bit native library", "64-bit native libraries") +
          " passed" +
          (res.archiveKind === "aab" ? renderBundleConfigMeta(res.bundleConfig) : "") +
          (res.summary.sfbCount > 0 ? " · " + plural(res.summary.sfbCount, "legacy .sfb asset", "legacy .sfb assets") : "") +
          "</p>"
      );
    }
    parts.push("</div>");
    parts.push(
      '<div class="kb16-export-actions">' +
        '<button type="button" class="btn btn--secondary" id="kb16-copy-md">Copy Markdown report</button>' +
        '<button type="button" class="btn btn--secondary" id="kb16-download-md">Download .md</button>' +
        "</div>"
    );
    parts.push("</div>");

    if (res.recommendations.bullets.length > 0) {
      parts.push('<ul class="kb16-bullets">');
      for (var i = 0; i < res.recommendations.bullets.length; i++) {
        parts.push("<li>" + escapeHtml(res.recommendations.bullets[i]) + "</li>");
      }
      parts.push("</ul>");
    }

    if (res.recommendations.snippet) {
      parts.push("<pre><code>" + escapeHtml(res.recommendations.snippet) + "</code></pre>");
    }

    if (res.mode === "archive" && res.libraries.length > 0) {
      var sorted = res.libraries.slice().sort(function (a, b) {
        var rank = {
          "fail-elf": 0,
          "fail-relro": 1,
          "fail-zip-align": 2,
          "parse-error": 3,
          pass: 4,
          "exempt-32bit": 5,
        };
        return (rank[a.status] ?? 6) - (rank[b.status] ?? 6) || a.filename.localeCompare(b.filename);
      });
      parts.push('<div class="kb16-table-wrap"><table class="kb16-table kb16-table--libs"><thead><tr>');
      parts.push("<th>Library</th><th>ABI</th><th>ELF PT_LOAD</th><th>RELRO</th><th>Packaging</th><th>Attribution</th><th>Status</th>");
      parts.push("</tr></thead><tbody>");
      for (var j = 0; j < sorted.length; j++) {
        var lib = sorted[j];
        var elfCell = lib.minLoadAlign
          ? lib.minLoadAlign / 1024 + " KB (0x" + lib.minLoadAlign.toString(16) + ")"
          : lib.is64Bit
            ? escapeHtml(lib.error || "n/a")
            : "32-bit";
        var relroCell = !lib.is64Bit
          ? "—"
          : lib.relroAligned16k === null
            ? "n/a"
            : lib.relroAligned16k
              ? "OK"
              : "FAIL (0x" + lib.relroEnd.toString(16) + ")";
        var packCell = !lib.is64Bit
          ? "—"
          : lib.zipCheckApplies
            ? lib.zipAligned16k
              ? "16 KB ZIP OK"
              : "FAIL (%" + (lib.zipOffset % 16384) + ")"
            : lib.compressed
              ? "Compressed"
              : res.archiveKind === "aab"
                ? res.bundleConfig && res.bundleConfig.ok
                  ? res.bundleConfig.effectiveAlignment
                  : "Unknown (AAB)"
                : "AAR";
        var attrCell = lib.fingerprint ? lib.fingerprint.label : "App / third-party SDK";
        parts.push(
          "<tr>" +
            "<td><code>" + escapeHtml(lib.filename) + "</code></td>" +
            "<td><code>" + escapeHtml(lib.abi) + "</code></td>" +
            "<td>" + escapeHtml(elfCell) + "</td>" +
            "<td>" + escapeHtml(relroCell) + "</td>" +
            "<td>" + escapeHtml(packCell) + "</td>" +
            "<td>" + escapeHtml(attrCell) + "</td>" +
            "<td>" + statusBadge(lib.status) + "</td>" +
            "</tr>"
        );
      }
      parts.push("</tbody></table></div>");
    } else if (res.mode === "gradle" && res.findings.length > 0) {
      parts.push('<div class="kb16-table-wrap"><table class="kb16-table"><thead><tr>');
      parts.push("<th>Dependency / Plugin</th><th>Status</th><th>Details</th>");
      parts.push("</tr></thead><tbody>");
      for (var k = 0; k < res.findings.length; k++) {
        var f = res.findings[k];
        parts.push(
          "<tr>" +
            "<td><code>" + escapeHtml(f.coordinate) + "</code></td>" +
            "<td>" + statusBadge(f.status) + "</td>" +
            "<td>" + escapeHtml(f.reason) + "</td>" +
            "</tr>"
        );
      }
      parts.push("</tbody></table></div>");
    }

    if (res.recommendations.showPaidMigration) {
      parts.push('<div class="kb16-next-grid">');
      parts.push(
        '<div class="kb16-next-box">' +
          "<h4>Do it yourself (free, Apache 2.0)</h4>" +
          "<p>Follow the migration guides or run the free local MCP analyzer (<code>npx sceneview-mcp</code>) to map breaking changes across your codebase.</p>" +
          '<div class="actions">' +
          '<a class="btn btn--secondary" href="/docs/sceneform-replacement/">Sceneform guide</a>' +
          '<a class="btn btn--secondary" href="/docs/upgrading-from-2-3/">2.x to 4.x guide</a>' +
          "</div></div>"
      );
      parts.push(
        '<div class="kb16-next-box kb16-next-box--accent">' +
          "<h4>Have the SceneView maintainers do it</h4>" +
          "<p>Start with a fixed-price <strong>$500 Migration diagnostic</strong> (written plan in 10 business days, invoiced by Open Source Collective), then an optional <strong>$1,900 Migration PR</strong> with real ARCore device captures.</p>" +
          '<div class="actions">' +
          '<a class="btn btn--primary" href="' + OC_DIAGNOSTIC + '" data-oc-checkout="migration-diagnostic">Buy diagnostic — $500</a>' +
          '<a class="btn btn--secondary" href="/migration-diagnostic-sample.html">Read a sample report</a>' +
          "</div></div>"
      );
      parts.push("</div>");
    }

    parts.push("</div>");
    resultsHost.innerHTML = parts.join("");
    resultsHost.hidden = false;
    resultsHost.scrollIntoView({ behavior: "smooth", block: "nearest" });

    var copyBtn = document.getElementById("kb16-copy-md");
    if (copyBtn) {
      copyBtn.addEventListener("click", function () {
        var md = api.formatMarkdownReport(lastResult);
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(md).then(function () {
            copyBtn.textContent = "Copied!";
            setTimeout(function () {
              copyBtn.textContent = "Copy Markdown report";
            }, 2000);
          });
        }
        track("kb16_copy_report", { mode: lastResult.mode, verdict: lastResult.verdict });
      });
    }

    var dlBtn = document.getElementById("kb16-download-md");
    if (dlBtn) {
      dlBtn.addEventListener("click", function () {
        var md = api.formatMarkdownReport(lastResult);
        var blob = new Blob([md], { type: "text/markdown;charset=utf-8" });
        var url = URL.createObjectURL(blob);
        var a = document.createElement("a");
        a.href = url;
        a.download = "android-16kb-report.md";
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(function () {
          URL.revokeObjectURL(url);
        }, 1000);
        track("kb16_download_report", { mode: lastResult.mode, verdict: lastResult.verdict });
      });
    }
  }

  async function handleFile(file) {
    if (!file) return;
    var runId = ++activeRunId;
    if (statusEl) {
      statusEl.textContent =
        "Inspecting " + file.name + " (" + formatBytes(file.size) + ") locally in your browser…";
    }
    var started = Date.now();
    await new Promise(function (r) {
      setTimeout(r, 0);
    });
    if (runId !== activeRunId) return;
    try {
      var res = await api.analyzeArchive(file, { fileName: file.name });
      if (runId !== activeRunId) return;
      var elapsed = Date.now() - started;
      if (statusEl) {
        statusEl.textContent =
          "Finished locally in " +
          elapsed +
          " ms (" +
          plural(res.summary.libs64Count, "64-bit native library", "64-bit native libraries") +
          " inspected, 0 bytes uploaded).";
      }
      renderResult(res);
      track("kb16_archive_checked", {
        kind: res.archiveKind,
        verdict: res.verdict,
        elf_fails: res.summary.elfFailCount,
        relro_fails: res.summary.relroFailCount,
        zip_fails: res.summary.zipAlignFailCount,
        aab_fail: res.summary.aabAlignFail ? 1 : 0,
        sdks: res.detectedSdks.join(","),
      });
    } catch (err) {
      if (runId !== activeRunId) return;
      var msg = err instanceof Error ? err.message : String(err);
      if (statusEl) statusEl.textContent = "Could not inspect " + file.name + ": " + msg;
      renderError(file.name, msg);
    }
  }

  function handleGradle() {
    if (!gradleInput) return;
    var text = gradleInput.value.trim();
    if (!text) {
      if (statusEl) {
        statusEl.textContent = "Paste a build.gradle, build.gradle.kts, or libs.versions.toml snippet first.";
      }
      return;
    }
    activeRunId++;
    var res = api.analyzeGradleText(text);
    if (statusEl) {
      statusEl.textContent =
        "Checked " +
        plural(res.findings.length, "matching dependency or plugin entry", "matching dependency and plugin entries") +
        " locally.";
    }
    renderResult(res);
    track("kb16_gradle_checked", {
      verdict: res.verdict,
      path: res.recommendations.path,
      findings: res.findings.length,
    });
  }

  if (filePicker) {
    filePicker.addEventListener("change", function () {
      if (filePicker.files && filePicker.files[0]) {
        handleFile(filePicker.files[0]);
      }
    });
  }

  if (dropZone) {
    dropZone.addEventListener("dragover", function (e) {
      e.preventDefault();
      dropZone.classList.add("is-dragover");
    });
    dropZone.addEventListener("dragleave", function () {
      dropZone.classList.remove("is-dragover");
    });
    dropZone.addEventListener("drop", function (e) {
      e.preventDefault();
      dropZone.classList.remove("is-dragover");
      if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0]) {
        handleFile(e.dataTransfer.files[0]);
      }
    });
  }

  if (gradleRunBtn) {
    gradleRunBtn.addEventListener("click", handleGradle);
  }

  var presetButtons = document.querySelectorAll("[data-kb16-preset]");
  for (var p = 0; p < presetButtons.length; p++) {
    presetButtons[p].addEventListener("click", function (e) {
      var key = e.currentTarget.getAttribute("data-kb16-preset");
      if (PRESETS[key] && gradleInput) {
        gradleInput.value = PRESETS[key];
        handleGradle();
      }
    });
  }

  window.__sceneview16kbLinks = { diagnostic: OC_DIAGNOSTIC, migrationPr: OC_MIGRATION_PR };
})();
