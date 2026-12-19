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

export interface AnalysisResult {
  migration: MigrationEstimate;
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
 *   - API misuse: LightNode trailing-lambda bug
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

  // ─── API: LightNode(...) { ... } trailing-lambda bug ───────────────────────
  {
    id: "api/light-node-trailing-lambda",
    languages: new Set(["kotlin"]),
    pattern: /\bLightNode\s*\([^)]*\)\s*\{/,
    message:
      "`LightNode`'s configuration block is a **named parameter** `apply`, not a trailing " +
      "lambda. Write `LightNode(engine = engine, type = ..., apply = { intensity(100_000f) })`. " +
      "Without `apply =` the block is silently ignored.",
  },

  // ─── Deprecated 2.x APIs ───────────────────────────────────────────────────
  {
    id: "migration/ar-scene-view-rename",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bArSceneView\s*\(/,
    message:
      "`ArSceneView` was renamed to `ARSceneView` in SceneView 3.0. Update the call site " +
      "(capital R). Run `migrate_code` for an automatic rewrite.",
  },
  {
    id: "migration/transformable-node-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bTransformableNode\b/,
    message:
      "`TransformableNode` was removed in SceneView 3.0. Set `isEditable = true` on a " +
      "`ModelNode` or `GeometryNode` instead.",
  },
  {
    id: "migration/placement-node-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bPlacementNode\b/,
    message:
      "`PlacementNode` was removed in SceneView 3.0. Use `AnchorNode` + `HitResultNode` " +
      "inside an `ARSceneView` instead.",
  },
  {
    id: "migration/view-renderable-removed",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bViewRenderable\b/,
    message:
      "`ViewRenderable` was removed in SceneView 3.0. Use `ViewNode` with a `@Composable` " +
      "content lambda instead.",
  },
  {
    id: "migration/load-model-async",
    migration: "deprecated-api",
    languages: new Set(["kotlin"]),
    pattern: /\bmodelLoader\s*\.\s*loadModelAsync\s*\(/,
    message:
      "`modelLoader.loadModelAsync` was removed in SceneView 3.0. Use " +
      "`rememberModelInstance(modelLoader, path)` in composables, or " +
      "`modelLoader.loadModelInstanceAsync(path)` in imperative code.",
  },
  {
    id: "migration/sceneform-import",
    migration: "sceneform-import",
    languages: new Set(["kotlin", "java"]),
    pattern: SCENEFORM_IMPORT,
    message:
      "`com.google.ar.sceneform.*` was deprecated by Google in 2021. Replace with " +
      "`io.github.sceneview.*` imports — SceneView is the official successor.",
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

  // Visit manifests before source trees that could exhaust the scan budget.
  const isManifest = (name: string) =>
    GRADLE_FILES.has(name) || (depth === 0 && ROOT_MANIFESTS.has(name));
  entries.sort(
    (a, b) =>
      Number(isManifest(b.name)) - Number(isManifest(a.name)) || a.name.localeCompare(b.name)
  );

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

interface GradleDetection {
  sceneViewFile?: string;
  version?: string;
}

/** Inspect literal Maven coordinates without evaluating Gradle or resolving variables. */
function scanGradle(
  file: string,
  contents: string,
  gradle: GradleDetection,
  migration: MigrationEstimate
): void {
  const coordinates =
    /["'](com\.google\.ar\.sceneform(?:\.[\w.-]+)?:[\w.-]+|io\.github\.sceneview:[\w.-]+)(?::([^"'\s]+))?["']/g;
  const code = contents.replace(/\/\*[\s\S]*?\*\/|\/\/[^\n]*/g, "");
  for (const [, module, version] of code.matchAll(coordinates)) {
    const coordinate = version ? `${module}:${version}` : module;
    if (module.startsWith("com.google.ar.sceneform")) {
      migration.sceneformDependencies.push(coordinate);
    } else {
      gradle.sceneViewFile ??= file;
      if (version && /^\d+\.\d+\.\d+/.test(version)) gradle.version ??= version;
      if (version && /^[123]\./.test(version)) {
        migration.legacySceneViewDependencies.push(coordinate);
      }
    }
  }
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
  const gradle: GradleDetection = {};
  const manifests = new Map<string, { path: string; contents: string }>();
  for (const file of files) {
    const bytes = await readFileSafe(file, MAX_BYTES_SCANNED - result.bytesScanned);
    if (!bytes) continue;
    result.filesScanned++;
    result.bytesScanned += bytes.length;
    const contents = bytes.toString("utf8");
    const name = path.basename(file);
    if (GRADLE_FILES.has(name)) scanGradle(file, contents, gradle, migration);
    if (ROOT_MANIFESTS.has(name)) manifests.set(name, { path: file, contents });
    const lang = languageOf(file);
    if (lang) scanFileForAntiPatterns(file, lang, contents, result);
    if (result.bytesScanned >= MAX_BYTES_SCANNED) break;
  }
  result.truncated = files.length >= MAX_FILES_SCANNED || result.bytesScanned >= MAX_BYTES_SCANNED;
  migration.size = estimateMigration(migration);
  const detection = detectProject(manifests, gradle, migration);
  result.projectType = detection.projectType;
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
          "the 2.x → 3.x migration notes, or `migrate_code` for automatic Kotlin rewrites.",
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
        "files for an automatic rewrite to 3.x.",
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
