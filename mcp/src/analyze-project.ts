/**
 * analyze-project — local filesystem scan of a SceneView project.
 *
 * Because the SceneView MCP server runs on the user's machine, we can read
 * their project files directly: detect Android, Apple, Web, Flutter or React Native,
 * extract the SceneView dependency version, compare against the latest known
 * release, and scan source files for well-known anti-patterns (threading
 * violations, LightNode trailing-lambda bug, deprecated 2.x APIs, …).
 *
 * This is the first real *agentic* tool in the MCP — previous tools were
 * static getters, this one actually inspects the caller's filesystem to
 * produce a tailored report.
 *
 * Hard safety limits:
 *   - at most {@link MAX_FILES_SCANNED} files read, including manifests
 *   - at most {@link MAX_BYTES_SCANNED} bytes read in total
 *   - at most {@link MAX_DIR_DEPTH} directory levels traversed
 *
 * When any limit is hit we stop walking and return a warning so the caller
 * knows the scan was truncated — we never throw.
 */

import { constants, promises as fs, type Stats } from "node:fs";
import path from "node:path";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { blankCommentsAndStrings, findCalls, LIGHT_BUILDER_CALL, lineOf } from "./kotlin-scan.js";

// ─── Constants ───────────────────────────────────────────────────────────────

/**
 * The latest SceneView release known to this build of the MCP, snapshotted
 * from the root `gradle.properties:VERSION_NAME` at build time via
 * `scripts/generate-version.js`. See #941 — pre-fix this was hardcoded to
 * "4.0.0" and never bumped, so every install of every MCP version told the
 * LLM that "4.0.0" was current even when the real SDK was at 4.0.9.
 */
export const LATEST_SCENEVIEW_VERSION = LATEST_SCENEVIEW_RELEASE;
const LAST_RETIRED_PLATFORM_VERSION = "4.68.0";

/** Hard cap on the number of files inspected per call. */
export const MAX_FILES_SCANNED = 30;

/** Hard cap on total bytes read across all files per call (500 KB). */
export const MAX_BYTES_SCANNED = 500 * 1024;

/** Max directory tree depth traversed from the project root. */
export const MAX_DIR_DEPTH = 12;

/** Directories we never recurse into (build outputs, caches, vendored deps). */
const SKIP_DIRS = new Set<string>([
  "node_modules",
  ".git",
  "build",
  "dist",
  ".gradle",
  ".idea",
  ".vscode",
  ".claude",
  "Pods",
  "DerivedData",
  ".build",
  "out",
  "target",
]);

// ─── Public types ────────────────────────────────────────────────────────────

export type ProjectType = "android" | "ios" | "web" | "flutter" | "react-native" | "unknown";

export interface AnalysisWarning {
  /** Absolute file path the warning was found in, or a sentinel like `<scan>`. */
  file: string;
  /** 1-based line number, when the detector tracks it. */
  line?: number;
  /** Stable machine-readable warning id. */
  type: string;
  /** Human-readable explanation. */
  message: string;
}

export interface AnalysisSuggestion {
  /** Stable machine-readable suggestion id. */
  type: string;
  /** Human-readable recommendation. */
  message: string;
}

interface MigrationEstimate {
  size: "none" | "small" | "medium" | "large";
  sceneformDependencies: string[];
  legacySceneViewDependencies: string[];
  sceneformFiles: number;
  importLines: number;
  deprecatedApiFiles: number;
  affectedSourceFiles: number;
  sfa: number;
  sfb: number;
}

export interface PageSize16kbReport {
  /** Static Gradle scans never claim full-app compatibility — only binary checks can. */
  status: "incompatible" | "needs-check" | "not-applicable";
  agpVersion: string | null;
  blockers: string[];
  unresolved: string[];
  recommendedPath:
    | "none"
    | "sceneform-1.24-free"
    | "sceneview-2.3.5-free"
    | "migrate-sceneview-4x"
    | "upgrade-agp";
}

export interface AnalysisResult {
  migration: MigrationEstimate;
  /** Android 16 KB page-size readiness (Google Play deadline: Feb 1, 2027). */
  pageSize16kb: PageSize16kbReport;
  /** Detected project type, or `"unknown"` if nothing matched. */
  projectType: ProjectType;
  /** The extracted SceneView dependency version, or `null` if none found. */
  sceneViewVersion: string | null;
  /** Latest version for the detected platform; retired platforms stop at 4.68.0. */
  latestVersion: string;
  /** True when {@link sceneViewVersion} is strictly older than {@link latestVersion}. */
  isOutdated: boolean;
  /** Any anti-patterns or scan-level concerns found, in the order they were discovered. */
  warnings: AnalysisWarning[];
  /** Recommended follow-ups derived from the analysis (upgrade, run validator, …). */
  suggestions: AnalysisSuggestion[];
  /** The absolute path that was actually scanned (after resolution / default). */
  scannedPath: string;
  /** Number of files read during the project scan. */
  filesScanned: number;
  /** Total bytes read during the project scan. */
  bytesScanned: number;
  /** When `true`, the scan was truncated because a hard limit was reached. */
  truncated: boolean;
}

export interface AnalyzeProjectInput {
  /** Absolute or relative path to the project root. Defaults to `process.cwd()`. */
  path?: string;
}

// ─── Anti-pattern detectors ──────────────────────────────────────────────────

interface AntiPatternDetector {
  id: string;
  /** Which languages this detector applies to — others are skipped for speed. */
  languages: ReadonlySet<DetectedLanguage>;
  /** Only the general import rule counts Sceneform lines, even for ArFragment. */
  migration?: "sceneform-import" | "deprecated-api";
  /** Regex that, if matched, triggers the detector. */
  pattern: RegExp;
  /** Human-readable explanation returned in the warning. */
  message: string;
  /**
   * Optional extra guard: runs on the full file contents after the line
   * pattern matches. Used for cross-line context (e.g. "inside a `launch {`"
   * for the threading rule).
   */
  fileGuard?: (fileContents: string) => boolean;
}

const SCENEFORM_IMPORT = /^\s*import\s+(?:static\s+)?com\.google\.ar\.sceneform\./;

/**
 * The curated list of anti-patterns we scan for. This is a deliberately
 * smaller subset of the full `validator.ts` rules — the goal here is "fast
 * sanity check of an entire project", not a per-file lint pass.
 *
 * Covered:
 *   - threading: Filament/ModelLoader calls inside a background launch block
 *   - 2.x deprecated APIs: ArSceneView, TransformableNode, PlacementNode,
 *     ViewRenderable, loadModelAsync, Sceneform imports
 */
const ANTI_PATTERNS: AntiPatternDetector[] = [
  // ─── Threading: modelLoader.createModel* inside a non-main launch ──────────
  {
    id: "threading/filament-off-main-thread",
    languages: new Set(["kotlin"]),
    pattern: /modelLoader\s*\.\s*createModel\w*\s*\(/,
    message:
      "`modelLoader.createModel*` is called in a file that also uses a background coroutine " +
      "(`launch {` / `Dispatchers.IO` / `Dispatchers.Default`). Filament JNI calls must run on " +
      "the main thread. Use `rememberModelInstance(modelLoader, path)` in composables, or " +
      "`withContext(Dispatchers.Main)` in imperative code.",
    fileGuard: (contents) =>
      /\blaunch\s*\(?\s*Dispatchers\.(IO|Default)\b/.test(contents) ||
      /\blaunch\s*\{/.test(contents) ||
      /\bwithContext\s*\(\s*Dispatchers\.(IO|Default)\b/.test(contents),
  },

  // ─── Deprecated 2.x APIs ───────────────────────────────────────────────────
  {
    id: "migration/scene-composable-renamed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    // The import, not the call: other libraries have a `Scene` too.
    pattern: /^\s*import\s+io\.github\.sceneview\.(?:Scene|ar\.ARScene|rememberNodes)\s*$/,
    message:
      "2.x Compose API. `Scene` and `ARScene` are now `SceneView` and `ARSceneView`, and each node " +
      "is declared in their block, not added to a `rememberNodes` list. Run `migrate_code`.",
  },
  {
    id: "migration/ar-scene-view-rename",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bArSceneView\s*\(/,
    message:
      "`ArSceneView(…)` is now the `ARSceneView(…)` composable (capital R). Run `migrate_code` " +
      "for an automatic rewrite.",
  },
  {
    id: "migration/transformable-node-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bTransformableNode\b/,
    message: "`TransformableNode` was removed. Set `isEditable = true` on a `ModelNode` instead.",
  },
  {
    id: "migration/placement-node-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bPlacementNode\b/,
    message:
      "`PlacementNode` was removed. Use `AutoPlacementScene` with `AutoPlacementModel`, or " +
      "`AnchorNode` inside an `ARSceneView`.",
  },
  {
    id: "migration/view-renderable-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bViewRenderable\b/,
    message:
      "`ViewRenderable` was removed. Use `ViewNode` with a `@Composable` content lambda instead.",
  },
  {
    id: "migration/load-model-async",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bmodelLoader\s*\.\s*loadModelAsync\s*\(/,
    message:
      "`modelLoader.loadModelAsync(path) { model -> }` returns a model that still has to be " +
      "instantiated. Use `rememberModelInstance(modelLoader, path)` in composables, or the " +
      "suspend function `modelLoader.loadModelInstance(path)` in a coroutine.",
  },
  {
    id: "migration/sceneform-import",
    migration: "sceneform-import",
    languages: new Set(["kotlin", "java"]),
    pattern: SCENEFORM_IMPORT,
    message:
      "Google no longer maintains `com.google.ar.sceneform.*`. Replace with " +
      "`io.github.sceneview.*` imports: SceneView is its successor.",
  },
  {
    id: "migration/scene-view-renamed",
    languages: new Set(["kotlin", "java"]),
    pattern: /^\s*import\s+(?:static\s+)?com\.google\.ar\.sceneform\.ux\.ArFragment\b/,
    message:
      "`ArFragment` (Sceneform) removed. Replace with `ARSceneView { … }` composable from " +
      "`io.github.sceneview.ar`.",
  },
];

// ─── Core scanner ────────────────────────────────────────────────────────────

type DetectedLanguage = "kotlin" | "java" | "swift" | "js";

function languageOf(filePath: string): DetectedLanguage | null {
  const ext = path.extname(filePath).toLowerCase();
  if (ext === ".kt" || ext === ".kts") return "kotlin";
  if (ext === ".java") return "java";
  if (ext === ".swift") return "swift";
  if (ext === ".js" || ext === ".mjs" || ext === ".ts" || ext === ".tsx") return "js";
  return null;
}

const GRADLE_FILES = new Set(["build.gradle", "build.gradle.kts"]);
const isVersionCatalog = (name: string) => name.endsWith(".versions.toml");
const ROOT_MANIFESTS = new Set(["pubspec.yaml", "package.json", "Package.swift"]);

/** Count assets by name during the bounded walk. Never read their contents. */
async function collectProjectFiles(
  dir: string,
  depth: number,
  out: string[],
  migration: MigrationEstimate
): Promise<void> {
  if (depth > MAX_DIR_DEPTH) return;
  if (out.length >= MAX_FILES_SCANNED) return;

  let entries: { name: string; isDirectory: () => boolean; isFile: () => boolean }[];
  try {
    entries = await fs.readdir(dir, { withFileTypes: true });
  } catch {
    return;
  }

  // Visit manifests and `gradle/` (version catalogs) before source trees that could exhaust the scan budget.
  const isManifest = (name: string) =>
    GRADLE_FILES.has(name) || isVersionCatalog(name) || (depth === 0 && ROOT_MANIFESTS.has(name));
  const priority = (e: { name: string; isDirectory: () => boolean }) =>
    isManifest(e.name) ? 2 : e.isDirectory() && e.name === "gradle" ? 1 : 0;
  entries.sort((a, b) => priority(b) - priority(a) || a.name.localeCompare(b.name));

  for (const entry of entries) {
    if (out.length >= MAX_FILES_SCANNED) return;
    const abs = path.join(dir, entry.name);

    if (entry.isDirectory()) {
      if (SKIP_DIRS.has(entry.name) || entry.name.startsWith(".")) continue;
      await collectProjectFiles(abs, depth + 1, out, migration);
      continue;
    }

    if (!entry.isFile()) continue;
    const ext = path.extname(entry.name).toLowerCase();
    if (ext === ".sfa") migration.sfa++;
    else if (ext === ".sfb") migration.sfb++;
    else if (isManifest(entry.name) || languageOf(entry.name)) {
      out.push(abs);
    }
  }
}

// ─── Project type + version detection ────────────────────────────────────────

interface ProjectDetection {
  projectType: ProjectType;
  sceneViewVersion: string | null;
  /** The file the version was extracted from, for error reporting. */
  sourceFile: string | null;
}

/** A large file can use the remaining budget, never exceed it. */
async function readFileSafe(file: string, remaining: number): Promise<Buffer | null> {
  try {
    const handle = await fs.open(file, constants.O_RDONLY | constants.O_NOFOLLOW);
    try {
      const buffer = Buffer.alloc(Math.min((await handle.stat()).size, remaining));
      const { bytesRead } = await handle.read(buffer);
      return buffer.subarray(0, bytesRead);
    } finally {
      await handle.close();
    }
  } catch {
    return null;
  }
}

interface AppModulePackaging {
  file: string;
  useLegacyPackaging: boolean;
}

interface CatalogLibraryEntry {
  module: string;
  version?: string;
  rawVersion?: string;
}

interface CatalogPluginEntry {
  id: string;
  version?: string;
  rawVersion?: string;
}

interface VersionCatalog {
  libraries: Map<string, CatalogLibraryEntry>;
  plugins: Map<string, CatalogPluginEntry>;
  bundles: Map<string, string[]>;
}

interface GradleDetection {
  sceneViewFile?: string;
  version?: string;
  agpVersion?: string;
  appModules: AppModulePackaging[];
  legacyPackagingFiles: string[];
  unresolvedSceneViewCoords: string[];
}

const STRICT_SEMVER_RE = /^v?(\d+)\.(\d+)(?:\.(\d+))?(?:-[A-Za-z0-9.-]+)?(?:\+[A-Za-z0-9.-]+)?$/;

function normalizeCatalogAlias(alias: string): string {
  return alias.trim().replace(/[-_]+/g, ".");
}

function stripBuildComments(source: string, allowHash = false): string {
  let out = "";
  let i = 0;
  const n = source.length;
  let quote: string | null = null;
  while (i < n) {
    const ch = source[i];
    const next = i + 1 < n ? source[i + 1] : "";
    if (quote) {
      out += ch;
      if (ch === "\\" && i + 1 < n) {
        out += next;
        i += 2;
        continue;
      }
      if (ch === quote || ch === "\n") quote = null;
      i++;
      continue;
    }
    if (ch === '"' || ch === "'") {
      quote = ch;
      out += ch;
      i++;
      continue;
    }
    if (ch === "/" && next === "*") {
      i += 2;
      while (i < n && !(source[i] === "*" && i + 1 < n && source[i + 1] === "/")) {
        if (source[i] === "\n") out += "\n";
        i++;
      }
      i += 2;
      continue;
    }
    if ((ch === "/" && next === "/") || (allowHash && ch === "#")) {
      while (i < n && source[i] !== "\n") i++;
      continue;
    }
    out += ch;
    i++;
  }
  return out;
}

function compareSemverTriple(a: string, b: string): number | null {
  const parse = (v: string): [number, number, number] | null => {
    const m = v.trim().match(STRICT_SEMVER_RE);
    if (!m) return null;
    return [parseInt(m[1], 10), parseInt(m[2], 10), m[3] !== undefined ? parseInt(m[3], 10) : 0];
  };
  const pa = parse(a);
  const pb = parse(b);
  if (!pa || !pb) return null;
  for (let i = 0; i < 3; i++) {
    if (pa[i] !== pb[i]) return pa[i] - pb[i];
  }
  return 0;
}

/**
 * Record a dependency actually used in a Gradle build file.
 * Strict rule: never resolve variables across files. Only literal concrete semver
 * versions (written directly in the coordinate or resolved inside a referenced
 * version-catalog entry) can trigger a concrete version check.
 */
function recordUsedCoordinate(
  file: string,
  module: string,
  version: string | undefined,
  gradle: GradleDetection,
  migration: MigrationEstimate
): void {
  const trimmed = version?.trim();
  const concrete = trimmed && STRICT_SEMVER_RE.test(trimmed) ? trimmed : undefined;
  const coordinate = trimmed ? `${module}:${trimmed}` : module;
  if (
    module.startsWith("com.google.ar.sceneform") ||
    module.startsWith("com.gorisse.thomas.sceneform")
  ) {
    if (!migration.sceneformDependencies.includes(coordinate)) {
      migration.sceneformDependencies.push(coordinate);
    }
  } else if (module === "com.android.tools.build:gradle") {
    if (concrete) gradle.agpVersion ??= concrete;
  } else if (module.startsWith("io.github.sceneview:")) {
    gradle.sceneViewFile ??= file;
    if (concrete && /^\d+\.\d+\.\d+/.test(concrete)) gradle.version ??= concrete;
    else if (trimmed && !concrete && !gradle.unresolvedSceneViewCoords.includes(coordinate)) {
      gradle.unresolvedSceneViewCoords.push(coordinate);
    }
    const cmp4 = concrete ? compareSemverTriple(concrete, "4.0.0") : null;
    if (cmp4 !== null && cmp4 < 0) {
      if (!migration.legacySceneViewDependencies.includes(coordinate)) {
        migration.legacySceneViewDependencies.push(coordinate);
      }
    }
  }
}

/**
 * Parse a Gradle Version Catalog (`*.versions.toml`) into lookup tables ONLY.
 * Catalog entries are never treated as active dependencies unless a scanned
 * `build.gradle(.kts)` actually references their alias.
 */
function parseVersionCatalog(contents: string, catalog: VersionCatalog): void {
  const stripped = stripBuildComments(contents, true);
  const versions = new Map<string, string>();

  let section = "";
  // A bundle often spans several lines: keep its text until the closing bracket.
  let openBundle = "";
  for (const line of stripped.split("\n")) {
    const secM = line.match(/^\s*\[([\w.-]+)\]\s*$/);
    if (secM) {
      section = secM[1];
      openBundle = "";
      continue;
    }

    if (section === "versions") {
      const simple = line.match(/^\s*([\w.-]+)\s*=\s*["']([^"']+)["']/);
      if (simple) {
        versions.set(simple[1], simple[2]);
        continue;
      }
      const rich = line.match(
        /^\s*([\w.-]+)\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
      );
      if (rich) versions.set(rich[1], rich[2]);
      continue;
    }

    if (section === "libraries") {
      const aliasM = line.match(/^\s*([\w.-]+)\s*=/);
      if (!aliasM) continue;
      const key = normalizeCatalogAlias(aliasM[1]);

      // Shorthand form: alias = "group:artifact:version"
      const shortM = line.match(/^\s*[\w.-]+\s*=\s*["']([^:"']+:[^:"']+)(?::([^"'\s]+))?["']/);
      if (shortM) {
        const rawVer = shortM[2];
        catalog.libraries.set(key, {
          module: shortM[1],
          version: rawVer && STRICT_SEMVER_RE.test(rawVer) ? rawVer : undefined,
          rawVersion: rawVer,
        });
        continue;
      }

      // Table form: { module = "g:a", ... } or { group = "g", name = "a", ... }
      let module: string | null = null;
      const modM = line.match(/\bmodule\s*=\s*["']([^:"']+:[^"']+)["']/);
      if (modM) {
        module = modM[1];
      } else {
        const groupM = line.match(/\bgroup\s*=\s*["']([^"']+)["']/);
        const nameM = line.match(/\bname\s*=\s*["']([^"']+)["']/);
        if (groupM && nameM) module = `${groupM[1]}:${nameM[1]}`;
      }
      if (!module) continue;

      const refM = line.match(/\bversion\.ref\s*=\s*["']([^"']+)["']/);
      const valM = line.match(/\bversion\s*=\s*["']([^"']+)["']/);
      const richM = line.match(
        /\bversion\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
      );
      const rawVer = refM ? versions.get(refM[1]) : (valM?.[1] ?? richM?.[1]);
      catalog.libraries.set(key, {
        module,
        version: rawVer && STRICT_SEMVER_RE.test(rawVer) ? rawVer : undefined,
        rawVersion: rawVer,
      });
      continue;
    }

    if (section === "plugins") {
      const aliasM = line.match(/^\s*([\w.-]+)\s*=/);
      if (!aliasM) continue;
      const key = normalizeCatalogAlias(aliasM[1]);

      const shortM = line.match(/^\s*[\w.-]+\s*=\s*["']([^:"']+):([^"'\s]+)["']/);
      if (shortM) {
        const rawVer = shortM[2];
        catalog.plugins.set(key, {
          id: shortM[1],
          version: STRICT_SEMVER_RE.test(rawVer) ? rawVer : undefined,
          rawVersion: rawVer,
        });
        continue;
      }

      const idM = line.match(/\bid\s*=\s*["']([^"']+)["']/);
      if (!idM) continue;
      const refM = line.match(/\bversion\.ref\s*=\s*["']([^"']+)["']/);
      const valM = line.match(/\bversion\s*=\s*["']([^"']+)["']/);
      const richM = line.match(
        /\bversion\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
      );
      const rawVer = refM ? versions.get(refM[1]) : (valM?.[1] ?? richM?.[1]);
      catalog.plugins.set(key, {
        id: idM[1],
        version: rawVer && STRICT_SEMVER_RE.test(rawVer) ? rawVer : undefined,
        rawVersion: rawVer,
      });
      continue;
    }

    if (section === "bundles") {
      const text = openBundle ? `${openBundle}\n${line}` : line;
      const bundleM = text.match(/^\s*([\w.-]+)\s*=\s*\[([^\]]*)\]/);
      if (!bundleM) {
        openBundle = /^\s*[\w.-]+\s*=\s*\[[^\]]*$/.test(text) ? text : "";
        continue;
      }
      openBundle = "";
      const key = normalizeCatalogAlias(bundleM[1]);
      const items = [...bundleM[2].matchAll(/["']([^"']+)["']/g)].map((m) =>
        normalizeCatalogAlias(m[1])
      );
      catalog.bundles.set(key, items);
    }
  }
}

/** Inspect literal Maven coordinates, referenced catalog aliases, and AGP plugins. */
function scanGradle(
  file: string,
  contents: string,
  catalog: VersionCatalog,
  gradle: GradleDetection,
  migration: MigrationEstimate
): void {
  const code = stripBuildComments(contents, false);
  const hasLegacyPkg = /\buseLegacyPackaging\s*(?:=|\s)\s*true\b/i.test(code);
  if (hasLegacyPkg) gradle.legacyPackagingFiles.push(file);

  let isAppModule = false;
  for (const line of code.split("\n")) {
    const applyFalse = /\bapply\s*\(?\s*false\s*\)?/.test(line);

    // Direct plugin application: id("com.android.application"), apply plugin: 'com.android.application'
    if (
      /com\.android\.application/.test(line) &&
      !applyFalse &&
      (/\bid\b/.test(line) || /\bapply\s+plugin\b/.test(line))
    ) {
      isAppModule = true;
    }
    if (/\bapplicationId\s*(?:=|\s)\s*["']/.test(line)) {
      isAppModule = true;
    }

    // Catalog plugin application: alias(libs.plugins.android.application) [apply false]
    for (const m of line.matchAll(/\balias\s*\(\s*libs\.plugins\.([\w.]+)\s*\)/g)) {
      const pluginKey = normalizeCatalogAlias(m[1]);
      const entry = catalog.plugins.get(pluginKey);
      if (entry) {
        if (entry.id === "com.android.application" && !applyFalse) {
          isAppModule = true;
        }
        if (
          (entry.id === "com.android.application" || entry.id === "com.android.library") &&
          entry.version
        ) {
          gradle.agpVersion ??= entry.version;
        }
      }
    }
  }

  if (isAppModule) {
    gradle.appModules.push({ file, useLegacyPackaging: hasLegacyPkg });
  }

  // Direct Maven coordinates in this Gradle file
  const coordinates =
    /["']((?:com\.google\.ar\.sceneform(?:\.[\w.-]+)?|com\.gorisse\.thomas\.sceneform|io\.github\.sceneview|com\.android\.tools\.build):[\w.-]+)(?::([^"'\s]+))?["']/g;
  for (const [, module, version] of code.matchAll(coordinates)) {
    recordUsedCoordinate(file, module, version, gradle, migration);
  }

  // Direct AGP version in plugins DSL: id("com.android.application") version "8.3.2"
  if (!gradle.agpVersion) {
    const agpPlugin = code.match(
      /id\s*\(?\s*["']com\.android\.(?:application|library)["']\s*\)?\s*(?:version\s*\(?|apply\s+false\s+)?["']([^"'\s]+)["']/
    );
    if (agpPlugin && STRICT_SEMVER_RE.test(agpPlugin[1])) gradle.agpVersion = agpPlugin[1];
  }

  // Referenced version-catalog bundles: libs.bundles.<alias>
  for (const m of code.matchAll(/\blibs\.bundles\.([\w.]+)\b/g)) {
    const bundleLibs = catalog.bundles.get(normalizeCatalogAlias(m[1]));
    if (!bundleLibs) continue;
    for (const libKey of bundleLibs) {
      const entry = catalog.libraries.get(libKey);
      if (entry) {
        recordUsedCoordinate(file, entry.module, entry.rawVersion, gradle, migration);
      }
    }
  }

  // Referenced version-catalog libraries: libs.<alias> (skip libs.plugins.* / libs.versions.* / libs.bundles.*)
  for (const m of code.matchAll(/\blibs\.([\w.]+)\b/g)) {
    const rawPath = m[1];
    if (
      rawPath.startsWith("plugins.") ||
      rawPath.startsWith("versions.") ||
      rawPath.startsWith("bundles.")
    ) {
      continue;
    }
    const entry = catalog.libraries.get(normalizeCatalogAlias(rawPath));
    if (entry) {
      recordUsedCoordinate(file, entry.module, entry.rawVersion, gradle, migration);
    }
  }
}

function evaluatePageSize16kb(
  projectType: ProjectType,
  gradle: GradleDetection,
  migration: MigrationEstimate,
  truncated: boolean
): PageSize16kbReport {
  if (projectType !== "android") {
    return {
      status: "not-applicable",
      agpVersion: null,
      blockers: [],
      unresolved: [],
      recommendedPath: "none",
    };
  }

  const blockers: string[] = [];
  const unresolved: string[] = [];
  let hasGoogleSceneform = false;
  let hasSceneform123 = false;
  let hasSceneformOlder = false;
  let hasSceneView2x = false;
  let hasOlderSceneView = false;

  for (const dep of migration.sceneformDependencies) {
    if (dep.startsWith("com.google.ar.sceneform")) {
      hasGoogleSceneform = true;
      blockers.push(
        `\`${dep}\` bundles 4 KB-aligned native binaries (blocked from Feb 1, 2027). Free 16 KB upgrade: use \`com.gorisse.thomas.sceneform:sceneform:1.24.1\` and follow the upgrade list (https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171; packages keep their names, convert \`.sfb\` models to \`.glb\` with \`tools/sfb2glb.py\`, set \`minSdk\` 24, and use AGP 8.5.1+), or move to SceneView 4.x.`
      );
    } else if (dep.startsWith("com.gorisse.thomas.sceneform:")) {
      const ver = dep.split(":")[2];
      const cmp124 = ver ? compareSemverTriple(ver, "1.24.0") : null;
      if (cmp124 === null) {
        unresolved.push(
          `\`${dep}\` does not have a literal concrete version — check your built APK/AAB (Sceneform 1.24.0+ / 1.24.1 is 16 KB aligned; 1.23.0 and older are 4 KB).`
        );
      } else if (cmp124 < 0) {
        const cmp123 = compareSemverTriple(ver, "1.23.0");
        if (cmp123 !== null && cmp123 >= 0) {
          hasSceneform123 = true;
          blockers.push(
            `\`${dep}\` bundles 4 KB-aligned Filament/ARCore binaries; free 16 KB upgrade: change the version to \`com.gorisse.thomas.sceneform:sceneform:1.24.1\` (with AGP 8.5.1+, JDK 17, \`compileSdk\` 34+).`
          );
        } else {
          hasSceneformOlder = true;
          blockers.push(
            `\`${dep}\` bundles 4 KB-aligned binaries; free 16 KB upgrade to \`com.gorisse.thomas.sceneform:sceneform:1.24.1\` (note \`LightProbe\`, \`Sun\`, and \`Node.getParent()\` changes; AGP 8.5.1+), or move to SceneView 4.x.`
          );
        }
      }
    }
  }

  for (const dep of migration.legacySceneViewDependencies) {
    const ver = dep.split(":")[2];
    const cmp23 = ver ? compareSemverTriple(ver, "2.3.0") : null;
    if (cmp23 === null || cmp23 >= 0) continue;
    // 2.0.1 is the first release whose API 2.3.5 still has; 2.0.0 was closer to 1.x.
    const cmp201 = compareSemverTriple(ver, "2.0.1");
    if (cmp201 !== null && cmp201 >= 0) {
      hasSceneView2x = true;
      blockers.push(
        `\`${dep}\` pulls a 4 KB-aligned Filament library (blocked from Feb 1, 2027). Free 16 KB upgrade: change the version to \`${dep.split(":").slice(0, 2).join(":")}:2.3.5\`, which keeps the 2.x API (JVM target 21, Kotlin 2.1+; for AR, \`compileSdk\` 36 and AGP 8.9.1+). Steps: https://sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22. Move to SceneView 4.x for new features.`
      );
    } else {
      hasOlderSceneView = true;
      blockers.push(
        `\`${dep}\` bundles 4 KB-aligned native binaries (blocked from Feb 1, 2027). Its API is older than 2.0.1, so move to SceneView 4.x: https://sceneview.dev/docs/quickstart/.`
      );
    }
  }

  for (const coord of gradle.unresolvedSceneViewCoords) {
    unresolved.push(
      `\`${coord}\` does not have a literal concrete version — check your built APK/AAB (SceneView 2.3.0+ and 4.x are 16 KB aligned).`
    );
  }

  let hasAgpBlocker = false;
  if (gradle.agpVersion) {
    const cmpAgp = compareSemverTriple(gradle.agpVersion, "8.5.1");
    if (cmpAgp !== null && cmpAgp < 0) {
      const uncoveredAppModules = gradle.appModules.filter((m) => !m.useLegacyPackaging);
      if (uncoveredAppModules.length > 0) {
        hasAgpBlocker = true;
        const partialNote =
          gradle.legacyPackagingFiles.length > 0
            ? ` (\`useLegacyPackaging = true\` was seen elsewhere, but not in ${uncoveredAppModules.map((m) => `\`${path.basename(path.dirname(m.file))}/${path.basename(m.file)}\``).join(", ")})`
            : "";
        blockers.push(
          `AGP \`${gradle.agpVersion}\` is below \`8.5.1\`: uncompressed \`.so\` files stay 4 KB zip-aligned in APKs and AABs (\`PAGE_ALIGNMENT_4K\`) unless \`useLegacyPackaging = true\` is set on the application module${partialNote}.`
        );
      } else if (!truncated && gradle.appModules.length > 0) {
        unresolved.push(
          `AGP \`${gradle.agpVersion}\` with \`useLegacyPackaging = true\` compresses \`.so\` files (APK ZIP alignment not required, larger install size); verify the built release APK/AAB.`
        );
      } else {
        unresolved.push(
          `AGP \`${gradle.agpVersion}\` is below \`8.5.1\`; if this project builds an APK/AAB without \`useLegacyPackaging = true\`, upgrade AGP to \`8.5.1+\` and verify the built APK/AAB.`
        );
      }
    }
  }

  let recommendedPath: PageSize16kbReport["recommendedPath"] = "none";
  if (hasOlderSceneView) {
    recommendedPath = "migrate-sceneview-4x";
  } else if (hasSceneView2x) {
    recommendedPath = "sceneview-2.3.5-free";
  } else if (hasGoogleSceneform || hasSceneform123 || hasSceneformOlder) {
    recommendedPath = "sceneform-1.24-free";
  } else if (hasAgpBlocker) {
    recommendedPath = "upgrade-agp";
  }

  return {
    status: blockers.length > 0 ? "incompatible" : "needs-check",
    agpVersion: gradle.agpVersion ?? null,
    blockers,
    unresolved,
    recommendedPath,
  };
}

/** Extract `X.Y.Z` from a `Package.swift` `SceneViewSwift` dependency. */
function extractSwiftVersion(contents: string): string | null {
  // Matches `.package(url: ".../sceneview"..., from: "4.0.0-rc.1")` or `.upToNextMajor(from: "3.6.0")`.
  const fromMatch = contents.match(/sceneview[^"]*"[^)]*from:\s*"(\d+\.\d+\.\d+(?:-[\w.]+)?)"/i);
  if (fromMatch) return fromMatch[1];
  const exactMatch = contents.match(/sceneview[^"]*"[^)]*exact:\s*"(\d+\.\d+\.\d+(?:-[\w.]+)?)"/i);
  if (exactMatch) return exactMatch[1];
  const branchOrVersion = contents.match(/\.package\([^)]*sceneview[^)]*"(\d+\.\d+\.\d+)"/i);
  if (branchOrVersion) return branchOrVersion[1];
  return null;
}

/** Extract a supported dependency version from a `package.json`. */
function extractNpmVersion(
  contents: string,
  packageNames = ["sceneview-web", "@sceneview/sceneview-web"]
): string | null {
  try {
    const pkg = JSON.parse(contents) as {
      dependencies?: Record<string, string>;
      devDependencies?: Record<string, string>;
    };
    const deps = { ...pkg.dependencies, ...pkg.devDependencies };
    for (const [name, spec] of Object.entries(deps)) {
      if (packageNames.includes(name)) {
        // Strip leading ^ / ~ / >= etc.
        const cleaned = spec.replace(/^[^\d]*/, "");
        const match = cleaned.match(/\d+\.\d+\.\d+(?:-[\w.]+)?/);
        if (match) return match[0];
      }
    }
  } catch {
    // Not JSON — fall through.
  }
  return null;
}

function detectProject(
  manifests: Map<string, { path: string; contents: string }>,
  gradle: GradleDetection,
  migration: MigrationEstimate
): ProjectDetection {
  // Detect bridges before their native host projects so their package release
  // remains independent of the maintained Android SDK.
  const pubspec = manifests.get("pubspec.yaml");
  const flutterDependency = pubspec?.contents.match(
    /^([ \t]+)flutter_sceneview:[ \t]*([^\n]*)(?:\n((?:\1[ \t]+[^\n]*(?:\n|$))*))?/m
  );
  if (pubspec && flutterDependency) {
    const inline = flutterDependency[2].match(/^["']?[\^~>= \t]*(\d+\.\d+\.\d+(?:-[\w.]+)?)/);
    const nested = flutterDependency[3]?.match(
      /\b(?:ref|version):[ \t]*["']?v?(\d+\.\d+\.\d+(?:-[\w.]+)?)/
    );
    return {
      projectType: "flutter",
      sceneViewVersion: inline?.[1] ?? nested?.[1] ?? null,
      sourceFile: pubspec.path,
    };
  }
  const packageJson = manifests.get("package.json");
  if (packageJson && /"@sceneview-sdk\/react-native"\s*:/.test(packageJson.contents)) {
    return {
      projectType: "react-native",
      sceneViewVersion: extractNpmVersion(packageJson.contents, ["@sceneview-sdk/react-native"]),
      sourceFile: packageJson.path,
    };
  }

  if (
    gradle.sceneViewFile ||
    migration.sceneformDependencies.length ||
    migration.sceneformFiles ||
    migration.sfa ||
    migration.sfb
  ) {
    return {
      projectType: "android",
      sceneViewVersion: gradle.version ?? null,
      sourceFile: gradle.sceneViewFile ?? null,
    };
  }

  // iOS: Package.swift at root mentioning SceneViewSwift.
  const packageSwift = manifests.get("Package.swift");
  if (packageSwift && /SceneViewSwift|sceneview\/sceneview/i.test(packageSwift.contents)) {
    return {
      projectType: "ios",
      sceneViewVersion: extractSwiftVersion(packageSwift.contents),
      sourceFile: packageSwift.path,
    };
  }

  // Web: package.json referencing sceneview-web.
  if (packageJson && /"(?:@sceneview\/)?sceneview-web"/.test(packageJson.contents)) {
    return {
      projectType: "web",
      sceneViewVersion: extractNpmVersion(packageJson.contents),
      sourceFile: packageJson.path,
    };
  }

  return { projectType: "unknown", sceneViewVersion: null, sourceFile: null };
}

// ─── Semver comparison (simple X.Y.Z) ────────────────────────────────────────

/**
 * Returns `true` when `version` is strictly older than the platform's last release.
 * Falls back to `false` (don't flag) if either side fails to parse cleanly —
 * we'd rather underreport than harass a user with a pre-release build.
 */
function isVersionOutdated(version: string | null, latestVersion: string): boolean {
  if (!version) return false;
  const parse = (v: string): [number, number, number] | null => {
    const m = v.match(/^(\d+)\.(\d+)\.(\d+)/);
    if (!m) return null;
    return [parseInt(m[1], 10), parseInt(m[2], 10), parseInt(m[3], 10)];
  };
  const a = parse(version);
  const b = parse(latestVersion);
  if (!a || !b) return false;
  for (let i = 0; i < 3; i++) {
    if (a[i] < b[i]) return true;
    if (a[i] > b[i]) return false;
  }
  return false;
}

// ─── Public entrypoint ───────────────────────────────────────────────────────

/**
 * Scan a local SceneView project and return a structured analysis.
 *
 * Never throws for filesystem errors — missing directory, permission denied,
 * broken file: all surface as a warning in the returned result.
 */
export async function analyzeProject(input: AnalyzeProjectInput = {}): Promise<AnalysisResult> {
  const rawPath = input.path ?? process.cwd();
  const scannedPath = path.resolve(rawPath);

  const result: AnalysisResult = {
    migration: {
      size: "none",
      sceneformDependencies: [],
      legacySceneViewDependencies: [],
      sceneformFiles: 0,
      importLines: 0,
      deprecatedApiFiles: 0,
      affectedSourceFiles: 0,
      sfa: 0,
      sfb: 0,
    },
    pageSize16kb: {
      status: "not-applicable",
      agpVersion: null,
      blockers: [],
      unresolved: [],
      recommendedPath: "none",
    },
    projectType: "unknown",
    sceneViewVersion: null,
    latestVersion: LATEST_SCENEVIEW_VERSION,
    isOutdated: false,
    warnings: [],
    suggestions: [],
    scannedPath,
    filesScanned: 0,
    bytesScanned: 0,
    truncated: false,
  };

  // Verify the path exists and is a directory.
  let stat: Stats;
  try {
    stat = await fs.lstat(scannedPath);
  } catch (err) {
    result.warnings.push({
      file: scannedPath,
      type: "scan/path-not-found",
      message:
        `Could not stat project path: ${(err as Error).message}. ` +
        "Pass an existing directory in the `path` argument, or run the tool from inside your project.",
    });
    return result;
  }
  if (!stat.isDirectory()) {
    result.warnings.push({
      file: scannedPath,
      type: "scan/not-a-directory",
      message: `Project path exists but is not a directory: ${scannedPath}.`,
    });
    return result;
  }

  // Share one file and byte budget across dependency detection and source checks.
  const { migration } = result;
  const files: string[] = [];
  await collectProjectFiles(scannedPath, 0, files, migration);
  const catalog: VersionCatalog = {
    libraries: new Map(),
    plugins: new Map(),
    bundles: new Map(),
  };
  const gradle: GradleDetection = {
    appModules: [],
    legacyPackagingFiles: [],
    unresolvedSceneViewCoords: [],
  };
  const manifests = new Map<string, { path: string; contents: string }>();
  const gradleFilesToScan: Array<{ file: string; contents: string }> = [];
  for (const file of files) {
    const bytes = await readFileSafe(file, MAX_BYTES_SCANNED - result.bytesScanned);
    if (!bytes) continue;
    result.filesScanned++;
    result.bytesScanned += bytes.length;
    const contents = bytes.toString("utf8");
    const name = path.basename(file);
    if (isVersionCatalog(name)) parseVersionCatalog(contents, catalog);
    if (GRADLE_FILES.has(name)) gradleFilesToScan.push({ file, contents });
    if (ROOT_MANIFESTS.has(name)) manifests.set(name, { path: file, contents });
    const lang = languageOf(file);
    if (lang) scanFileForAntiPatterns(file, lang, contents, result);
    if (result.bytesScanned >= MAX_BYTES_SCANNED) break;
  }
  for (const item of gradleFilesToScan) {
    scanGradle(item.file, item.contents, catalog, gradle, migration);
  }
  result.truncated = files.length >= MAX_FILES_SCANNED || result.bytesScanned >= MAX_BYTES_SCANNED;
  migration.size = estimateMigration(migration);
  const detection = detectProject(manifests, gradle, migration);
  result.projectType = detection.projectType;
  result.pageSize16kb = evaluatePageSize16kb(
    detection.projectType,
    gradle,
    migration,
    result.truncated
  );
  result.sceneViewVersion = detection.sceneViewVersion;
  const retired = ["ios", "flutter", "react-native"].includes(detection.projectType);
  result.latestVersion = retired ? LAST_RETIRED_PLATFORM_VERSION : LATEST_SCENEVIEW_VERSION;
  result.isOutdated = isVersionOutdated(detection.sceneViewVersion, result.latestVersion);

  if (detection.projectType === "unknown") {
    result.warnings.push({
      file: scannedPath,
      type: "scan/no-sceneview-dependency",
      message:
        "No SceneView dependency was detected. Looked for `io.github.sceneview:sceneview` in " +
        "Gradle files, `SceneViewSwift` in `Package.swift`, `flutter_sceneview` in `pubspec.yaml`, " +
        "and `sceneview-web` or `@sceneview-sdk/react-native` in `package.json`.",
    });
  } else if (detection.sourceFile && !detection.sceneViewVersion) {
    result.warnings.push({
      file: detection.sourceFile,
      type: "scan/version-unresolved",
      message:
        "SceneView dependency was found but the version could not be extracted. This usually " +
        "means the version is declared through a variable or a version catalog — check your " +
        "`libs.versions.toml` or a shared `ext.sceneview_version` definition.",
    });
  }

  if (result.isOutdated && detection.sceneViewVersion) {
    result.suggestions.push({
      type: "suggestion/upgrade-sceneview",
      message: retired
        ? `You are on SceneView ${detection.sceneViewVersion}. The last release for this ` +
          `platform is ${result.latestVersion} (end of life; no new releases). ` +
          "Published versions remain available for existing projects."
        : `You are on SceneView ${detection.sceneViewVersion}. The latest known release is ` +
          `${result.latestVersion}. Consider upgrading — run \`get_migration_guide\` for ` +
          "the steps to 4.x, or `migrate_code` for automatic Kotlin rewrites.",
    });
  }

  if (result.truncated) {
    result.warnings.push({
      file: scannedPath,
      type: "scan/truncated",
      message:
        `Scan truncated at ${result.filesScanned} files / ${result.bytesScanned} bytes ` +
        `(limits: ${MAX_FILES_SCANNED} files, ${MAX_BYTES_SCANNED} bytes). Some files may ` +
        "not have been inspected — run `validate_code` on specific snippets for a deeper check.",
    });
  }

  if (migration.deprecatedApiFiles) {
    result.suggestions.push({
      type: "suggestion/run-migrate-code",
      message:
        "Deprecated 2.x APIs were detected. Run the `migrate_code` tool on the offending " +
        "files for an automatic rewrite to 4.x.",
    });
  }
  if (result.warnings.some((w) => w.type === "threading/filament-off-main-thread")) {
    result.suggestions.push({
      type: "suggestion/fix-threading",
      message:
        "Filament JNI calls were detected alongside background coroutines. Switch to " +
        "`rememberModelInstance` in composables, or wrap imperative loads in " +
        "`withContext(Dispatchers.Main)`.",
    });
  }
  if (
    migration.size === "none" &&
    result.projectType !== "unknown" &&
    result.warnings.filter((w) => !w.type.startsWith("scan/")).length === 0
  ) {
    result.suggestions.push({
      type: "suggestion/no-issues",
      message:
        "No known anti-patterns detected in the scanned files. Call `validate_code` on " +
        "individual snippets for a deeper per-file check.",
    });
  }

  return result;
}

/** Run every registered detector on one file and append findings in place. */
function scanFileForAntiPatterns(
  file: string,
  language: DetectedLanguage,
  contents: string,
  { warnings, migration }: AnalysisResult
): void {
  // A LightNode block may declare children. Only light builder calls are misplaced.
  if (language === "kotlin" && contents.includes("LightNode")) {
    const code = blankCommentsAndStrings(contents);
    for (const { start, lambda } of findCalls(code, "LightNode")) {
      if (!lambda || !LIGHT_BUILDER_CALL.test(code.slice(lambda.open, lambda.close))) continue;
      warnings.push({
        file,
        line: lineOf(code, start),
        type: "api/light-node-trailing-lambda",
        message:
          "The trailing lambda of `LightNode` declares child nodes. Pass light settings as " +
          "parameters such as `intensity = 10_000f` or use `apply = { castShadows(true) }`.",
      });
    }
  }
  let importLines = 0;
  let deprecated = false;
  const lines = contents.split("\n");
  for (const detector of ANTI_PATTERNS) {
    if (!detector.languages.has(language)) continue;
    if (detector.fileGuard && !detector.fileGuard(contents)) continue;
    for (let i = 0; i < lines.length; i++) {
      if (detector.pattern.test(lines[i])) {
        // Sceneform imports can mention names shared with old SceneView APIs.
        if (detector.migration === "deprecated-api" && SCENEFORM_IMPORT.test(lines[i])) continue;
        if (detector.migration === "sceneform-import") importLines++;
        if (detector.migration === "deprecated-api") deprecated = true;
        warnings.push({
          file,
          line: i + 1,
          type: detector.id,
          message: detector.message,
        });
      }
    }
  }
  migration.importLines += importLines;
  if (importLines) migration.sceneformFiles++;
  if (deprecated) migration.deprecatedApiFiles++;
  if (importLines || deprecated) migration.affectedSourceFiles++;
}

/**
 * Each affected source counts once, plus one file per asset to convert.
 * A legacy dependency alone is small. Otherwise 0 = none, 1–3 = small,
 * 4–15 = medium and 16+ = large.
 */
function estimateMigration(m: MigrationEstimate): MigrationEstimate["size"] {
  const files = m.affectedSourceFiles + m.sfa + m.sfb;
  if (files > 15) return "large";
  if (files > 3) return "medium";
  if (files || m.sceneformDependencies.length || m.legacySceneViewDependencies.length) {
    return "small";
  }
  return "none";
}

// ─── Formatting helper (used by the MCP handler) ────────────────────────────

/** Render an {@link AnalysisResult} as a Markdown report for MCP clients. */
export function formatAnalysisReport(result: AnalysisResult): string {
  const lines: string[] = [];
  lines.push(`## SceneView project analysis`);
  lines.push(``);
  lines.push(`**Path:** \`${result.scannedPath}\``);
  lines.push(`**Project type:** ${result.projectType}`);
  lines.push(
    `**SceneView version:** ${result.sceneViewVersion ?? "(not detected)"} — latest: ${result.latestVersion}${result.isOutdated ? " ⚠️ outdated" : ""}`
  );
  lines.push(
    `**Scan:** ${result.filesScanned} file(s), ${result.bytesScanned} byte(s)${result.truncated ? " (truncated)" : ""}`
  );
  lines.push(``);

  const m = result.migration;
  const count = (n: number, noun: string) => `${n} ${noun}${n === 1 ? "" : "s"}`;
  const coordinates = (deps: string[]) => deps.map((dep) => `\`${dep}\``).join(", ");
  lines.push("### Migration size");
  lines.push(
    `**Estimate for SceneView 4.x:** ${m.size}${result.truncated ? " (partial scan)" : ""}`
  );
  if (m.affectedSourceFiles || m.sfa || m.sfb) {
    lines.push(
      `The scan found ${count(m.affectedSourceFiles, "distinct source file")} to update and ${count(m.sfa + m.sfb, "asset")} to convert.`
    );
  }
  lines.push("");
  lines.push(
    `- Sceneform Gradle dependencies (${m.sceneformDependencies.length}): ${coordinates(m.sceneformDependencies) || "none"}`
  );
  lines.push(
    `- SceneView 1.x–3.x dependencies: ${coordinates(m.legacySceneViewDependencies) || "none"}`
  );
  lines.push(
    `- Sceneform imports: ${count(m.importLines, "line")} in ${count(m.sceneformFiles, "source file")}`
  );
  lines.push(`- Deprecated SceneView 2.x APIs: ${count(m.deprecatedApiFiles, "source file")}`);
  lines.push(`- Sceneform assets to convert to glTF/GLB: ${m.sfa} .sfa, ${m.sfb} .sfb`);
  lines.push("");

  if (result.pageSize16kb.status !== "not-applicable") {
    lines.push("### 16 KB page-size readiness (Google Play Feb 1, 2027)");
    if (result.pageSize16kb.status === "incompatible") {
      lines.push(
        `Google Play blocks updates targeting Android 15+ without 16 KB alignment starting February 1, 2027. Recommended path: \`${result.pageSize16kb.recommendedPath}\`.`
      );
      for (const blocker of result.pageSize16kb.blockers) {
        lines.push(`- ${blocker}`);
      }
    } else if (result.pageSize16kb.unresolved.length > 0) {
      lines.push(
        "Manual check required for 16 KB readiness (unresolved versions or legacy packaging):"
      );
    } else {
      lines.push(
        "No known 4 KB Sceneform, SceneView, or AGP versions were found in the scanned build files, but static build files cannot prove 16 KB readiness across all native SDKs or packaging."
      );
    }
    for (const note of result.pageSize16kb.unresolved) {
      lines.push(`- ${note}`);
    }
    lines.push(
      "- Verify your built release APK or AAB locally (zero upload) at https://sceneview.dev/16kb/."
    );
    lines.push("");
  }

  if (result.warnings.length === 0) {
    lines.push(`### Warnings`);
    lines.push(`No anti-patterns detected.`);
  } else {
    lines.push(`### Warnings (${result.warnings.length})`);
    for (const w of result.warnings) {
      const loc = w.line ? `${w.file}:${w.line}` : w.file;
      lines.push(`- **${w.type}** — \`${loc}\`: ${w.message}`);
    }
  }
  lines.push(``);

  if (result.suggestions.length > 0) {
    lines.push(`### Suggestions`);
    for (const s of result.suggestions) {
      lines.push(`- **${s.type}** — ${s.message}`);
    }
  }

  return lines.join("\n");
}
