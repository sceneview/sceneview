#!/usr/bin/env node
/**
 * Extract the ```kotlin snippets embedded in the AI-first doc surfaces
 * (`llms.txt`, `README.md`, Android guides and agent references) into
 * per-snippet Kotlin source files that `:snippets-check` compiles in CI.
 *
 * WHY THIS EXISTS (issue #2759)
 * -----------------------------
 * `llms.txt` is the surface an AI reads to generate user code. It embeds
 * ~190 Kotlin snippets that NOTHING ever compiles: the existing guards are
 * an advisory grep (`check-doc-drift.sh`, exit 0) and a weekly LLM prose
 * audit — neither catches a renamed parameter deterministically. A drifted
 * snippet makes every AI assistant emit broken code (the `centerOrigin`
 * drift class, #2622/#2623). This script turns every documented snippet
 * into a compile-time invariant: an API change that breaks documented code
 * becomes a deterministic CI red.
 *
 * WHAT IT DOES
 * ------------
 * For samples/recipes, compile the first Kotlin block under ## Android as a
 * standalone file with its own imports, and each later block that is a complete
 * file. The other blocks are excerpts that illustrate variations.
 * The site pages generated from them (`recipe:` in the front matter) are the same
 * code, held to it by generate-recipes-index.mjs --check: they are left out.
 * On the pages of docs/docs that SOURCES does not name, compile the blocks that are
 * a complete file.
 * On the site's HTML pages, compile every Kotlin block and every Copy button's text as a
 * complete file.
 * For other sources, classify every Kotlin block:
 *
 *   - `compile`  — emitted as its own .kt file. All blocks on a docs recipe page
 *                  share one package so later steps can use earlier declarations.
 *                  Keep top-level names unique across the page. Declaring the
 *                  same class or function signature twice breaks compilation.
 *                  Other blocks get isolated packages. Fragments that are not top-level
 *                  declarations are wrapped in a `@Composable private fun`
 *                  whose body runs inside `with(arSceneScope)` — node
 *                  composables (ModelNode, HitResultNode, …) are
 *                  SceneScope/ARSceneScope members, so the wrapper reproduces
 *                  the documented trailing-lambda context. A CONTEXT_PRELUDE
 *                  injects the canonical names the doc's prose establishes
 *                  (engine, modelLoader, arSession, camera, frame, …) when a
 *                  fragment uses them without declaring them. Signature
 *                  listings are made compilable by stubbing: bodyless `fun`
 *                  gets ` = TODO()` (`: Unit = TODO()` when no return type),
 *                  uninitialized `val/var` gets ` = TODO()` (extension
 *                  properties get ` get() = TODO()`); interface blocks are
 *                  left alone (bodyless members are their legal form).
 *                  Leading `import` lines are hoisted above the wrapper and
 *                  evict a same-simple-name explicit preamble import.
 *                  A complete file (a `package` line, or imports followed by a
 *                  declaration that has its body) uses only its own imports.
 *   - `notest`   — explicitly opted out in the doc with ```kotlin notest
 *                  (for intentionally non-standalone fragments). Every
 *                  `notest` MUST carry a reason: ```kotlin notest <reason>.
 *                  In MkDocs, put <!-- notest reason --> above the fence.
 *   - `ellipsis` — contains a `...` or `…` placeholder outside comments and
 *                  strings: structural pseudo-code by convention, never
 *                  compilable. Skipped automatically so docs keep the freedom to
 *                  elide. Prefer a comment ("your nodes") where the reader's code
 *                  goes: it compiles, so the rest of the block stays checked.
 *   - `nonkotlin`— Gradle/Groovy blocks mistagged as kotlin (heuristic:
 *                  dependency/plugins DSL in the first lines).
 *   - `otherplatform` — blocks under the "SceneView Web" / "SceneViewSwift"
 *                  sections of llms.txt (or a `### Web (...)` sub-heading of a
 *                  cross-platform section): Kotlin/JS (@JsExport) or
 *                  Swift-bridge API that can never compile on this Android
 *                  classpath. A JS-side guard is an honest follow-up (#2759).
 *
 * A JSON manifest with per-category counts and per-block provenance
 * (source file + line) is written next to the generated sources, so a
 * compile error maps straight back to the doc line that caused it.
 *
 * USAGE
 * -----
 *   node tools/extract-doc-snippets.js                # write into tools/snippets-check/build/generated
 *   node tools/extract-doc-snippets.js --out <dir>    # custom output dir
 *   node tools/extract-doc-snippets.js --answers <dir> # also the MCP server's answers (emit-tool-answers.ts)
 *   node tools/extract-doc-snippets.js --list         # human-readable classification report, no writes
 *
 * Pure Node, zero dependencies. Deterministic: same inputs → same outputs.
 */

"use strict";

const { readdirSync, readFileSync, writeFileSync, mkdirSync, rmSync } = require("node:fs");
const { resolve, join } = require("node:path");

const toolsDir = __dirname;
const repoRoot = resolve(toolsDir, "..");

// ─── Sources ────────────────────────────────────────────────────────────────
// slug → repo-relative path. The slug becomes part of the generated package.
function markdownPages(dir, prefix, options) {
  return readdirSync(join(repoRoot, dir), { recursive: !options.sampleRecipe })
    .filter((name) => name.endsWith(".md"))
    .filter((name) => !readFileSync(join(repoRoot, dir, name), "utf8").startsWith("---\n# Generated from samples/recipes/"))
    .sort()
    .map((name) => ({
      slug: prefix + name.slice(0, -3).replace(/[^a-zA-Z0-9]/g, "_"),
      path: `${dir}/${name}`,
      ...options,
    }));
}

const SOURCES = [
  { slug: "llms", path: "llms.txt" },
  // Served as https://sceneview.dev/llms.txt, the first page an agent fetches.
  { slug: "index", path: "docs/docs/llms-full.txt" },
  { slug: "readme", path: "README.md" },
  { slug: "quickstart", path: "docs/docs/quickstart.md" },
  { slug: "nodes", path: "docs/docs/nodes.md" },
  { slug: "reference", path: "docs/docs/cheatsheet.md" },
  { slug: "cookbook", path: "docs/docs/recipes.md" },
  ...markdownPages("docs/docs/recipes", "recipe_", { sharedPackage: true }),
  ...markdownPages("samples/recipes", "sample_", { sampleRecipe: true }),
  { slug: "samples", path: "samples/README.md" },
  { slug: "cmp", path: "docs/docs/compose-multiplatform.md" },
  { slug: "androidxr", path: "docs/docs/android-xr.md" },
  // An assistant may have the skill and nothing else: its table of packages is all it knows.
  { slug: "skill", path: "agents/sceneview/SKILL.md", importTable: true },
  { slug: "cheatsheet", path: "agents/sceneview/references/cheatsheet.md", importTable: true },
  { slug: "migration", path: "agents/sceneview/references/migration.md", importTable: true },
  { slug: "recipes", path: "agents/sceneview/references/recipes.md", importTable: true },
  { slug: "cursorrule", path: "agents/cursor/sceneview.mdc" },
  { slug: "agentssnippet", path: "agents/AGENTS-snippet.md" },
];
// Every other page of the site: its fragments are excerpts of a longer example, but a
// complete file is pasted as it is.
for (const page of markdownPages("docs/docs", "page_", { completeFilesOnly: true })) {
  if (!SOURCES.some(({ path }) => path === page.path)) SOURCES.push(page);
}

// The site's own pages. What a visitor copies there is a whole file, whatever it looks like:
// a bare `SceneView { … }` after the imports does not compile once pasted. The home page and
// the playground rewrite the model name in these same blocks, so theirs is covered too.
for (const name of [
  "index.html", "playground.html", "ai-3d.html", "use-cases.html", "meshy/index.html",
  // The answer pages: an assistant quotes their code as it is.
  "android-stl-3mf-viewer.html", "product-configurator.html", "gaussian-splats.html",
]) {

  SOURCES.push({
    slug: `site_${name.slice(0, -5).replace(/[^a-zA-Z0-9]/g, "_")}`,
    path: `website-static/${name}`,
    html: true,
    wholeFile: true,
  });
}

// A block with imports and a declaration is pasted as a file, by a reader or by an assistant:
// it compiles with the imports it shows and nothing else, so a forgotten one fails here first.
// A block without imports, one that is only statements, and a list of signatures are excerpts.
function isCompleteFile(code) {
  if (/^(?:package\s|import androidx\.compose\.runtime\.Composable$)/m.test(code)) return true;
  if (!/^import\s/m.test(code)) return false;
  const body = code.split("\n").filter((line) => !/^import\s/.test(line));
  const firstCode = body.find((line) => line.trim() !== "" && !/^\s*(?:\/\/|\/\*|\*)/.test(line));
  return firstCode !== undefined && TOP_LEVEL_RE.test(firstCode.trim()) &&
    stubUninitializedProps(stubBodylessFuns(body)).join("\n") === body.join("\n");
}

// ─── Preamble imports ───────────────────────────────────────────────────────
// Documentation fragments omit imports, so the harness supplies the SDK
// surface wholesale. Complete files use only their own imports, and the skill the ones of its
// own table (skillPreamble).
// Wildcards keep this list short; a snippet's own explicit imports are hoisted
// AFTER these and win any ambiguity.
const PREAMBLE_IMPORTS = [
  "android.content.Context",
  "android.graphics.Bitmap",
  "android.media.Image",
  "android.media.MediaPlayer",
  "android.media.MediaRecorder",
  "android.net.Uri",
  "android.view.Display",
  "androidx.annotation.DrawableRes",
  "androidx.annotation.RawRes",
  "android.view.MotionEvent",
  "android.view.SurfaceView",
  "android.view.TextureView",
  "androidx.activity.ComponentActivity",
  "androidx.compose.foundation.*",
  "androidx.compose.foundation.layout.*",
  "androidx.compose.material3.*",
  "androidx.compose.runtime.*",
  "androidx.compose.ui.Alignment",
  "androidx.compose.ui.Modifier",
  "androidx.compose.ui.graphics.Color",
  "androidx.compose.ui.platform.LocalContext",
  "androidx.compose.ui.unit.dp",
  // The type, not just the builder: signature listings that document a Dp
  // parameter (PlacementScene's coachingBottomClearance, #3735) name it.
  "androidx.compose.ui.unit.Dp",
  "androidx.lifecycle.Lifecycle",
  "androidx.lifecycle.compose.LocalLifecycleOwner",
  "androidx.lifecycle.repeatOnLifecycle",
  "com.google.android.filament.*",
  // The bare names the signature listings use (MeshNode's boundingBox: Box,
  // SceneView's scene: Scene), ahead of every other wildcard. No `as` alias here:
  // the reader does not have it.
  "com.google.android.filament.Box",
  "com.google.android.filament.Scene",
  "com.google.ar.core.*",
  // Explicit: `Plane` alone is ambiguous (ar.core.* vs geometries.*) and the
  // AR usage dominates the doc. The one geometry block that means
  // io.github.sceneview.geometries.Plane hoists its own explicit import,
  // which evicts this one (same-simple-name rule in emit()).
  "com.google.ar.core.Plane",
  // Explicit: `Camera` is ambiguous (ar.core.* vs filament.*); the AR blocks
  // that spell the type out (ReticleNode's minCameraDistanceFromPlane) mean
  // ar.core — same import ARSceneScope.kt itself makes.
  "com.google.ar.core.Camera",
  // Nested enums spelled bare in the AR snippets.
  "com.google.ar.core.AugmentedImage.TrackingMethod",
  "com.google.ar.core.Anchor.TerrainAnchorState",
  "com.google.ar.core.Anchor.RooftopAnchorState",
  "dev.romainguy.kotlin.math.Float2",
  "dev.romainguy.kotlin.math.Float3",
  "dev.romainguy.kotlin.math.Float4",
  // CollisionSystem.hitTest(ray:) takes the kotlin-math Ray (the legacy
  // collision.Ray is a different, non-wildcarded type).
  "dev.romainguy.kotlin.math.Ray",
  // Explicit: bare `Quaternion` must resolve to kotlin-math (the SDK's math
  // type) — com.google.ar.core.* also ships a (package-private) Quaternion.
  "dev.romainguy.kotlin.math.Quaternion",
  "dev.romainguy.kotlin.math.RotationsOrder",
  "java.io.File",
  "java.nio.Buffer",
  "java.nio.ByteBuffer",
  "java.nio.FloatBuffer",
  "java.util.UUID",
  "io.github.sceneview.*",
  "io.github.sceneview.gesture.*",
  // A parameter of SceneView since 4.88.
  "io.github.sceneview.camera.CameraPathPlayer",
  "io.github.sceneview.animation.*",
  "io.github.sceneview.ar.*",
  "io.github.sceneview.ar.arcore.*",
  "io.github.sceneview.ar.collaborative.*",
  "io.github.sceneview.ar.camera.*",
  "io.github.sceneview.ar.node.*",
  "io.github.sceneview.ar.physics.*",
  "io.github.sceneview.ar.postprocessing.*",
  "io.github.sceneview.ar.recording.*",
  "io.github.sceneview.ar.rerun.*",
  // ARFallbackSceneView and its state (no ARCore): every simple name starts with Room.
  "io.github.sceneview.ar.fallback.*",
  "io.github.sceneview.ar.scene.*",
  "io.github.sceneview.audio.*",
  "io.github.sceneview.core.splat.*",
  // ModelFormat, ModelUnit, ModelConverter, UnsupportedModelFormat (#3489).
  "io.github.sceneview.core.model.*",
  // NOTE: io.github.sceneview.collision.* is deliberately NOT wildcarded —
  // collision.Sphere/Box/Plane/HitResult collide with geometries.* and
  // com.google.ar.core.*. Collision-system snippets carry their own explicit
  // imports in the doc (which also teaches the reader which type is meant).
  // CollisionSystem itself has a unique simple name — safe to import.
  "io.github.sceneview.collision.CollisionSystem",
  "io.github.sceneview.components.*",
  // The Compose Multiplatform façade. Safe to wildcard: none of its simple
  // names (SceneViewer, ModelSource, CameraState, Lighting, EnvironmentSource,
  // ModelHit) is declared anywhere else in sceneview/ or arsceneview/, so it
  // cannot make an existing doc snippet ambiguous.
  "io.github.sceneview.compose.*",
  "io.github.sceneview.environment.*",
  "io.github.sceneview.geometries.*",
  "io.github.sceneview.loaders.*",
  "io.github.sceneview.material.*",
  "io.github.sceneview.math.*",
  "io.github.sceneview.model.*",
  "io.github.sceneview.node.*",
  "io.github.sceneview.snapshot.ModelThumbnail",
  "io.github.sceneview.texture.*",
  "io.github.sceneview.utils.*",
  "kotlinx.coroutines.*",
  "kotlinx.coroutines.flow.*",
];

/**
 * The imports that the "Packages" table of the skill gives, with Compose and Android, which any
 * assistant knows. A name missing from the table, or in the wrong row, does not compile.
 */
function skillPreamble() {
  const table = readFileSync(join(repoRoot, "agents/sceneview/SKILL.md"), "utf8");
  const imports = [...table.matchAll(/^\| `([a-z][\w.]*)` \|(.*)\|$/gm)].flatMap(([, pkg, names]) =>
    [...names.matchAll(/`([A-Za-z]\w*)`/g)].map(([, name]) => `${pkg}.${name}`)
  );
  if (!imports.includes("io.github.sceneview.SceneView")) {
    throw new Error("agents/sceneview/SKILL.md: no table of packages found");
  }
  return [...PREAMBLE_IMPORTS.filter((name) => /^(android|androidx|java)\./.test(name)), ...imports];
}

// Suppressed diagnostics: snippets illustrate one API each — unused locals,
// shadowed names and missing usages are inherent, not defects.
const FILE_SUPPRESS =
  '@file:Suppress("unused", "UNUSED_VARIABLE", "UNUSED_PARAMETER", ' +
  '"UNUSED_ANONYMOUS_PARAMETER", "UNUSED_EXPRESSION", "RedundantSuppression", ' +
  // UNREACHABLE_CODE: the context prelude pins types with `TODO()` placeholders
  // (never executed — this module is compile-only), which marks the rest of the
  // wrapper body unreachable.
  '"LocalVariableName", "FunctionName", "SpellCheckingInspection", "UNREACHABLE_CODE")';

// A block whose first meaningful line starts a top-level declaration is
// emitted verbatim; anything else is a fragment and gets wrapped in a
// @Composable function body (composable context is a superset: plain
// statements compile there too, and most fragments use remember*/Composable
// APIs that REQUIRE it).
const TOP_LEVEL_RE =
  /^(@\w[\w.]*(\(.*\))?\s*$|(private\s+|internal\s+|public\s+|abstract\s+|sealed\s+|open\s+)*(fun|class|interface|object|enum\s+class|data\s+class|annotation\s+class|typealias|const\s+val)\b|@Composable\b)/;

// Heuristic for Gradle DSL blocks mistagged ```kotlin.
const GRADLE_RE =
  /^\s*(dependencies\s*\{|plugins\s*\{|android\s*\{|kotlin\s*\{|import\s+org\.jetbrains\.kotlin\.gradle\b|implementation\s*\(|api\s*\(|classpath\s*\(|dependencyResolutionManagement\s*\{|pluginManagement\s*\{)/m;

// ─── Fence parsing ──────────────────────────────────────────────────────────

// llms.txt is multi-platform: its "SceneView Web" section documents the
// Kotlin/JS API (@JsExport surface of sceneview-web) — those blocks can never
// compile on this module's Android classpath. They are classified out with
// their own manifest category so the gap stays visible (a JS-side compile
// guard is an honest follow-up, tracked on #2759).
const NON_ANDROID_SECTIONS = [
  { prefix: "## SceneView Web", platform: "web" },
  { prefix: "## SceneViewSwift", platform: "swift" },
];

/** @returns {{info:string, line:number, code:string, platform:string, section:string}[]} */
function parseKotlinBlocks(text) {
  const lines = text.split("\n");
  const blocks = [];
  let inBlock = false;
  let indent = 0;
  let info = "";
  let start = 0;
  let buf = [];
  let section = "";
  let sectionPlatform = "android"; // platform of the enclosing ## section
  let platform = "android"; // effective platform (a ### sub-heading can override)
  let i = 0;
  // Skip YAML frontmatter (used by SKILL.md and Cursor .mdc rules) while keeping
  // 1-indexed line numbers accurate for provenance.
  if (lines[0] !== undefined && lines[0].trim() === "---") {
    const closeIdx = lines.findIndex((l, idx) => idx > 0 && l.trim() === "---");
    if (closeIdx !== -1) i = closeIdx + 1;
  }
  for (; i < lines.length; i++) {
    const line = lines[i];
    if (!inBlock && line.startsWith("## ") && !line.startsWith("### ")) {
      section = line;
      const hit = NON_ANDROID_SECTIONS.find((s) => line.startsWith(s.prefix));
      sectionPlatform = hit ? hit.platform : "android";
      platform = sectionPlatform;
    } else if (!inBlock && line.startsWith("### ")) {
      // Cross-platform sections carry per-platform ### sub-headings; a
      // "### Web (...)" block is Kotlin/JS and can't compile on this classpath.
      platform = /^###\s+Web\b/.test(line) ? "web" : sectionPlatform;
    }
    if (!inBlock) {
      const m = line.match(/^([ \t]*)```kotlin\b(.*)$/);
      if (m) {
        inBlock = true;
        indent = m[1].length; // A fence inside a list item.
        // MkDocs SuperFences rejects free text after the language name.
        info = m[2].trim() || lines[i - 1]?.match(/^<!-- (notest\b.*?) -->$/)?.[1] || "";
        start = i + 2; // 1-indexed line of the first code line
        buf = [];
      }
    } else if (line.trimStart().startsWith("```")) {
      inBlock = false;
      blocks.push({ info, line: start, code: buf.join("\n"), platform, section });
    } else {
      buf.push(line.slice(Math.min(indent, line.length - line.trimStart().length)));
    }
  }
  return blocks;
}

/** The Kotlin files of an HTML page: code blocks, and the text a Copy button carries. */
function parseHtmlKotlinBlocks(text) {
  const decode = (html) =>
    html
      .replace(/&#10;/g, "\n")
      .replace(/&#39;/g, "'")
      .replace(/&quot;/g, '"')
      .replace(/&lt;/g, "<")
      .replace(/&gt;/g, ">")
      .replace(/&amp;/g, "&");
  return [...text.matchAll(/<code\b[^>]*>([\s\S]*?)<\/code>|data-copy-text="([^"]*)"/g)]
    .map((m) => ({
      info: "",
      line: text.slice(0, m.index).split("\n").length,
      code: decode(m[1] !== undefined ? m[1].replace(/<[^>]*>/g, "") : m[2]),
      platform: "android",
      section: "",
    }))
    .filter(({ code }) => /^import io\.github\.sceneview\./m.test(code));
}

// ─── Classification ─────────────────────────────────────────────────────────

function classify(block) {
  if (block.platform !== "android") {
    return { category: "otherplatform", reason: `${block.platform} API section` };
  }
  if (/^notest\b/.test(block.info)) {
    const reason = block.info.replace(/^notest\s*/, "").trim();
    return { category: "notest", reason: reason || "(MISSING REASON)" };
  }
  // Placeholder test ignores comments and strings: an ellipsis in prose commentary
  // or in `Text("Loading…")` doesn't make the code un-compilable. One pass, so a
  // `//` inside a string and a quote inside a comment each stay where they belong.
  // Both ASCII `...` and U+2026 `…` count.
  const codeOnly = block.code.replace(
    /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|\/\*[\s\S]*?\*\/|\/\/.*/g,
    ""
  );
  if (codeOnly.includes("...") || codeOnly.includes("…")) {
    return { category: "ellipsis", reason: "contains ellipsis placeholder" };
  }
  if (GRADLE_RE.test(block.code)) {
    return { category: "nonkotlin", reason: "Gradle DSL mistagged as kotlin" };
  }
  return { category: "compile" };
}

// ─── Emission ───────────────────────────────────────────────────────────────

// Signature-reference blocks reproduce API declarations without bodies
// (```kotlin\n@Composable fun SceneView(\n  modifier: Modifier = Modifier,\n…\n)```).
// Compiling them verifies every referenced TYPE and every documented DEFAULT
// EXPRESSION still exists (that the signature itself matches the real one is
// #2760's symbol-index job, not this harness's). A bodyless `fun` is not
// valid Kotlin, so append a `= TODO()` stub where the parens balance and no
// `{`/`=` body follows.
// Trailing `// …` prose must not count parens or swallow the appended stub.
function splitComment(line) {
  const at = line.indexOf("//");
  return at === -1
    ? { code: line, comment: "" }
    : { code: line.slice(0, at).replace(/\s+$/, ""), comment: " " + line.slice(at) };
}

function stubBodylessFuns(lines) {
  const out = [...lines];
  let i = 0;
  while (i < out.length) {
    if (/^\s*(@[\w.]+(\(.*\))?\s+)*((private|internal|public|protected|open|override|inline|suspend|operator|infix)\s+)*fun\s/.test(out[i])) {
      let depth = 0;
      let seenParen = false;
      let j = i;
      let closePos = -1; // index (in the closing line) of the paren that ends the PARAMETER LIST
      for (; j < out.length; j++) {
        const lineCode = splitComment(out[j]).code;
        for (let k = 0; k < lineCode.length; k++) {
          const ch = lineCode[k];
          if (ch === "(") { depth++; seenParen = true; }
          else if (ch === ")") {
            depth--;
            if (seenParen && depth === 0) { closePos = k; break; }
          }
        }
        if (closePos !== -1) break;
      }
      if (j < out.length && closePos !== -1) {
        const { code, comment } = splitComment(out[j]);
        // Everything after the param-list close is the return type — which may
        // itself contain parens (`: (Session) -> CameraConfig`), so never use
        // lastIndexOf(")") here.
        const tail = code.slice(closePos + 1);
        const next = out.slice(j + 1).find((l) => l.trim() !== "");
        const hasBody =
          /[{=]/.test(tail) || (next !== undefined && /^\s*[{=]/.test(next));
        // No declared return type → the stub must pin Unit explicitly,
        // otherwise `= TODO()` infers Nothing (a compile error top-level).
        const hasReturnType = /:\s*\S/.test(tail);
        if (!hasBody) out[j] = code + (hasReturnType ? " = TODO()" : ": Unit = TODO()") + comment;
        i = j + 1;
        continue;
      }
    }
    i++;
  }
  return out;
}

// Reference listings also show `val isAttached: Boolean` / `var onSurfaceReady:
// ((…) -> Unit)?` without initializers — legal in an interface, a compile error
// in a class or statement context. `= TODO()` is valid in all stub positions
// (member, local, even a data-class parameter default), so append it wherever a
// typed property has no initializer, no accessor, and no trailing comma.
// Interface listings are left alone (bodyless members are their legal form).
function stubUninitializedProps(lines) {
  if (lines.some((l) => /^\s*(public\s+|private\s+|internal\s+)?interface\s/.test(l))) return lines;
  let depth = 0; // of the parentheses opened on the lines above
  return lines.map((line) => {
    const { code, comment } = splitComment(line);
    const inParameters = depth > 0;
    depth += (code.match(/\(/g) || []).length - (code.match(/\)/g) || []).length;
    // The last parameter of a class header, or a property that Kotlin lets wait.
    if ((inParameters && depth === 0) || /\blateinit\b/.test(code)) return line;
    const isExtension =
      /^\s*((override|open|public|internal|protected|private|lateinit)\s+)*(val|var)\s+[\w`]+(<[^>]*>)?\.[\w`]+\s*:/.test(code);
    const isPlain =
      /^\s*((override|open|public|internal|protected|private|lateinit)\s+)*(val|var)\s+[\w`]+\s*:/.test(code);
    if (!isExtension && !isPlain) return line;
    if (/[=,{(]\s*$/.test(code) || /\bget\(|\bset\(/.test(code) || /=/.test(code)) return line;
    // A type annotation that hasn't closed its generics/parens yet continues on
    // the next line — don't stub mid-declaration.
    const opens = (code.match(/[<(]/g) || []).length;
    const closes = (code.match(/[>)]/g) || []).length;
    if (opens > closes) return line;
    // Extension properties cannot have initializers — stub the getter instead.
    return code + (isExtension ? " get() = TODO()" : " = TODO()") + comment;
  });
}

// The names a fragment may use without declaring them: the loaders of every page
// ("val engine = rememberEngine()" …), a node or a model the reader already holds,
// and the reader's own input. The wrapper gets the missing ones, in dependency
// order, and never shadows a declaration the fragment makes.
//
// Do not add a name to make a snippet pass: the reader does not have it. That list
// once held 40 of them, and the documented code read a `viewWidth` that exists
// nowhere, an `arSession` that no example declared as state, an `instance!!`. The
// fix is a clearer snippet (or a reasoned `notest`).
const CONTEXT_PRELUDE = [
  ["engine", "val engine = rememberEngine()"],
  ["modelLoader", "val modelLoader = rememberModelLoader(engine)"],
  ["materialLoader", "val materialLoader = rememberMaterialLoader(engine)"],
  ["environmentLoader", "val environmentLoader = rememberEnvironmentLoader(engine)"],
  ["node", "val node = io.github.sceneview.node.Node(engine)"],
  // Type-pinned placeholders, never executed (compile-only module).
  ["cameraNode", "val cameraNode: io.github.sceneview.node.CameraNode = placeholder()"],
  ["modelNode", "val modelNode: io.github.sceneview.node.ModelNode = placeholder()"],
  ["modelInstance", "val modelInstance: io.github.sceneview.model.ModelInstance = placeholder()"],
  ["context", "val context = LocalContext.current"],
  ["view", "val view = rememberView(engine)"],
  // The parameter of `onSessionUpdated`.
  ["frame", "val frame: com.google.ar.core.Frame = placeholder()"],
  // Declared by the block just above, in the same section.
  ["bridge", "val bridge = rememberRerunBridge()"],
  ["recorder", "val recorder = rememberARRecorder()"],
  ["depthCollider", "val depthCollider: DepthCollider = placeholder()"],
  // The reader's own picture, recording and geometry.
  ["bitmap", "val bitmap: Bitmap = placeholder()"],
  ["file", 'val file = File("session-recording.mp4")'],
  ["hull", "val hull: io.github.sceneview.geometries.Geometry = placeholder()"],
];

// Not a bare `TODO()`: what follows one is dead code, where Kotlin checks neither smart casts
// nor initialization.
const PLACEHOLDER_FUN = "private fun <T> placeholder(): T = TODO()";

function contextPrelude(bodyText) {
  const declares = (name) =>
    new RegExp(`\\b(val|var)\\s+${name}\\b`).test(bodyText);
  const uses = (name) => new RegExp(`\\b${name}\\b`).test(bodyText);
  const picked = CONTEXT_PRELUDE.filter(
    ([name]) => uses(name) && !declares(name)
  );
  // Also when the fragment has its own: that one is declared after these lines.
  if (picked.some(([name]) => name !== "engine") && !picked.some(([n]) => n === "engine")) {
    picked.unshift(CONTEXT_PRELUDE[0]);
  }
  return picked.map(([, decl]) => decl);
}

function emit(block, { slug, sharedPackage, sampleRecipe = false, ownImports = false, wholeFile = false, importTable = false }, index) {
  const suffix = String(index).padStart(3, "0");
  const pkg = sharedPackage ? `docsnippets.${slug}` : `docsnippets.${slug}.b${suffix}`;
  // Distinct filenames also keep Kotlin's generated JVM file classes unique.
  const filename = sharedPackage ? `Snippet${suffix}.kt` : "Snippet.kt";
  const codeLines = block.code.split("\n");

  // Hoist the block's own leading imports (they may appear anywhere in a
  // fragment's first lines, before any code; comments are not code).
  const hoisted = [];
  const body = [];
  const completeFile = sampleRecipe || wholeFile || ownImports || isCompleteFile(block.code);
  let inHeader = true;
  for (const l of codeLines) {
    if (inHeader && /^package\s+/.test(l.trim())) {
      // Complete-file examples keep their package in the doc; generated
      // sources use the package above to avoid collisions across documents.
      continue;
    } else if (inHeader && /^import\s+/.test(l.trim())) {
      hoisted.push(l.trim());
    } else {
      if (l.trim() !== "" && !/^(?:\/\/|\/\*|\*)/.test(l.trim())) inHeader = false;
      if (l.trim() !== "" || !inHeader) body.push(l);
    }
  }

  // Recipes must compile as pasted, without signature stubs or a synthetic scope.
  const stubbed = sampleRecipe || wholeFile ? body : stubUninitializedProps(stubBodylessFuns(body));
  const firstCode = stubbed.find((l) => l.trim() !== "" && !/^\/\//.test(l.trim()));
  const topLevel = sampleRecipe || wholeFile || (firstCode !== undefined && TOP_LEVEL_RE.test(firstCode.trim()));

  // A block's own explicit import evicts a same-simple-name explicit import
  // from the preamble (two explicit imports of one simple name is an error;
  // the doc's choice must win).
  const hoistedSimple = new Set(
    hoisted.map((h) =>
      h.replace(/^import\s+/, "").replace(/\/\/.*$/, "").trim().split(".").pop()
    )
  );
  // Complete files must supply every import themselves, so missing imports
  // fail compilation just as they would when copied from the documentation.
  const preambleImports = completeFile ? [] : (importTable ? skillPreamble() : PREAMBLE_IMPORTS).filter(
    (imp) => imp.endsWith("*") || !hoistedSimple.has(imp.split(".").pop())
  );

  const header = [
    FILE_SUPPRESS,
    "",
    `package ${pkg}`,
    "",
    ...preambleImports.map((i) => `import ${i}`),
    ...hoisted.map((h) => (h.startsWith("import") ? h : `import ${h}`)),
    "",
    `// GENERATED by tools/extract-doc-snippets.js — DO NOT EDIT.`,
    `// Source: ${block.sourcePath}:${block.line}`,
  ];

  const prelude = topLevel ? [] : contextPrelude(stubbed.join("\n"));
  // Node composables (ModelNode, CubeNode, HitResultNode, …) are MEMBERS of
  // SceneScope/ARSceneScope — llms.txt shows them as the caller writes them
  // inside a SceneView/ARSceneView trailing lambda. Wrapping every fragment in
  // `with(arSceneScope)` reproduces that documented context (ARSceneScope
  // extends SceneScope, so both families resolve). This module is compile-only,
  // nothing ever runs.
  const content = topLevel
    ? stubbed.join("\n")
    : [
        PLACEHOLDER_FUN,
        "",
        "@Composable",
        `private fun Snippet_${slug}_${index}() {`,
        "    val arSceneScope: io.github.sceneview.ar.ARSceneScope = placeholder()",
        ...prelude.map((l) => `    ${l}`),
        "    with(arSceneScope) {",
        ...stubbed.map((l) => (l === "" ? l : `        ${l}`)),
        "    }",
        "}",
      ].join("\n");

  return {
    file: `${pkg.replace(/\./g, "/")}/${filename}`,
    text: header.join("\n") + "\n" + content + "\n",
    wrapped: !topLevel,
  };
}

// ─── Main ───────────────────────────────────────────────────────────────────

function main() {
  const args = process.argv.slice(2);
  const listOnly = args.includes("--list");
  const outIdx = args.indexOf("--out");
  const outDir =
    outIdx !== -1
      ? resolve(args[outIdx + 1])
      : join(repoRoot, "tools/snippets-check/build/generated/snippets");

  const manifest = { generatedBy: "tools/extract-doc-snippets.js", sources: {}, counts: {} };
  const emitted = [];
  const report = [];

  const answersIdx = args.indexOf("--answers");
  const answersDir = answersIdx !== -1 ? resolve(args[answersIdx + 1]) : null;
  const answers = answersDir
    ? readdirSync(answersDir)
        .filter((name) => name.endsWith(".md"))
        .sort()
        .map((name) => ({
          slug: `mcp_${name.slice(0, -3)}`,
          path: name,
          dir: answersDir,
          // A sample is pasted as a file: it has to bring its imports.
          ownImports: /^(get_sample|generate_scene)_/.test(name),
        }))
    : [];
  if (answersDir && answers.length === 0) throw new Error(`${answersDir}: no MCP answer to compile`);

  for (const src of [...SOURCES, ...answers]) {
    const text = readFileSync(join(src.dir ?? repoRoot, src.path), "utf8");
    let blocks = src.html ? parseHtmlKotlinBlocks(text) : parseKotlinBlocks(text);
    if (src.html && blocks.length === 0) throw new Error(`${src.path}: no Kotlin example found`);
    if (src.sampleRecipe) {
      const sample = blocks.find((block) => /^## Android\b/.test(block.section));
      if (!sample?.code.trim()) {
        throw new Error(`${src.path}: expected a Kotlin example under ## Android`);
      }
      blocks = blocks.filter((block) => block === sample || isCompleteFile(block.code));
    }
    if (src.completeFilesOnly) blocks = blocks.filter(({ code }) => isCompleteFile(code));
    const perSource = { total: blocks.length, compile: 0, notest: 0, ellipsis: 0, nonkotlin: 0, otherplatform: 0, blocks: [] };

    blocks.forEach((block, i) => {
      block.sourcePath = src.path;
      // Never silently skip a sample through the doc fragment heuristics.
      const cls = src.sampleRecipe ? { category: "compile" } : classify(block);
      perSource[cls.category]++;
      perSource.blocks.push({ index: i, line: block.line, ...cls });
      report.push(
        `${src.path}:${block.line}\t${cls.category}${cls.reason ? `\t(${cls.reason})` : ""}`
      );
      if (cls.category === "compile") {
        emitted.push(emit(block, src, i));
      }
      if (cls.category === "notest" && cls.reason === "(MISSING REASON)") {
        console.error(
          `ERROR: ${src.path}:${block.line} — \`\`\`kotlin notest without a reason. ` +
            "Every opt-out must say why: ```kotlin notest <reason>"
        );
        process.exitCode = 1;
      }
    });
    manifest.sources[src.path] = perSource;
  }

  for (const cat of ["compile", "notest", "ellipsis", "nonkotlin", "otherplatform"]) {
    manifest.counts[cat] = Object.values(manifest.sources).reduce((a, s) => a + s[cat], 0);
  }

  if (listOnly) {
    console.log(report.join("\n"));
    console.log(`\nTotals: ${JSON.stringify(manifest.counts)}`);
    return;
  }

  if (manifest.counts.compile === 0) {
    console.error("ERROR: zero compilable snippets extracted — parser or docs broken.");
    process.exit(1);
  }

  rmSync(outDir, { recursive: true, force: true });
  for (const e of emitted) {
    const path = join(outDir, e.file);
    mkdirSync(resolve(path, ".."), { recursive: true });
    // Two recipe paths can normalize to the same slug. Never overwrite a snippet.
    writeFileSync(path, e.text, { flag: "wx" });
  }
  writeFileSync(join(outDir, "manifest.json"), JSON.stringify(manifest, null, 2) + "\n");
  console.log(
    `Extracted ${manifest.counts.compile} compilable snippets ` +
      `(${manifest.counts.ellipsis} ellipsis, ${manifest.counts.notest} notest, ` +
      `${manifest.counts.nonkotlin} non-kotlin, ` +
      `${manifest.counts.otherplatform} other-platform) → ${outDir}`
  );
}

main();
