/**
 * migrate-code.ts
 *
 * Automatic migration of SceneView 2.x / 3.x and Sceneform Kotlin code to 4.x.
 *
 * Whatever a rule cannot translate, it replaces with a block comment: a line comment would also
 * remove the code after it on the same line, closing braces included.
 */

import {
  blankCommentsAndStrings,
  closingBracket,
  findCalls,
  LIGHT_BUILDER_CALL,
  lineOf,
} from "./kotlin-scan.js";
import { declareChildNodes } from "./migrate-child-nodes.js";

export interface MigrationChange {
  line: number;
  before: string;
  after: string;
  rule: string;
  explanation: string;
}

export interface MigrationResult {
  originalCode: string;
  migratedCode: string;
  changes: MigrationChange[];
  warnings: string[];
}

interface MigrationRule {
  id: string;
  pattern: RegExp;
  replacement: string | ((match: string, ...groups: string[]) => string);
  explanation: string;
  /** Skips the rule when the whole snippet does not need it. */
  onlyIf?: (code: string) => boolean;
}

const usesAr = (code: string) => /\bAr[A-Z]|\bAR[A-Z]|Anchor|hitPose/.test(code);
const usesCoroutines = (code: string) =>
  /\b(?:launch|async|withContext|LaunchedEffect)\b|\bsuspend\s+fun\b/.test(code);

/** The composable in a composable, the suspend function in a coroutine. */
const loadModelInstance = (_match: string, path: string, _offset: string, code: string) =>
  usesCoroutines(code)
    ? `modelLoader.loadModelInstance(${path})`
    : `rememberModelInstance(modelLoader, ${path})`;

const LOAD_MODEL_EXPLANATION =
  "`rememberModelInstance(modelLoader, path)` returns `null` while loading or after a failure. In a coroutine, check `modelLoader.loadModelInstance(path)` for `null` if the read fails. Use `awaitModelInstance` for the main file's `IOException`.";

/** Match the handlers of this try block only, including one after a cancellation handler. */
function caughtModelReadError(code: string): string | undefined {
  const text = blankCommentsAndStrings(code);
  for (const match of text.matchAll(/\btry\s*\{/g)) {
    const open = (match.index ?? 0) + match[0].length - 1;
    let close = closingBracket(text, open);
    if (
      close < 0 ||
      !/\b(loadModel|loadModelInstance|loadInstancedModel)\s*\(/.test(text.slice(open, close))
    ) {
      continue;
    }
    while (close >= 0) {
      const handler = /^\s*catch\s*\(\s*\w+\s*:\s*([\w.]+)\s*\)\s*\{/.exec(text.slice(close + 1));
      if (!handler) break;
      if (
        /(?:^|\.)(IOException|SecurityException|Resources\.NotFoundException)$/.test(handler[1])
      ) {
        return handler[1];
      }
      close = closingBracket(text, close + handler[0].length);
    }
  }
  return undefined;
}

const MIGRATION_RULES: MigrationRule[] = [
  // ── Composable renames ──────────────────────────────────────────────────
  {
    id: "rename-scene",
    // Not `: Scene {` (a function that returns Filament's Scene) nor `class Scene(`.
    pattern: /(?<![\w.]|:\s{0,4}|\bclass\s|\bfun\s)Scene(?=\s*[({])|(?<=\breturn@)Scene\b/g,
    replacement: "SceneView",
    explanation: "`Scene` is now `SceneView`. The old name is deprecated.",
  },
  {
    id: "rename-arscene",
    pattern: /(?<![\w.]|:\s{0,4}|\bclass\s|\bfun\s)ARScene(?=\s*[({])|(?<=\breturn@)ARScene\b/g,
    replacement: "ARSceneView",
    explanation: "`ARScene` is now `ARSceneView`. The old name is deprecated.",
  },
  {
    id: "rename-arsceneview-capitalization",
    pattern: /\bArSceneView\s*\(/g,
    replacement: "ARSceneView(",
    explanation: "`ArSceneView(...)` is now the `ARSceneView(...)` composable.",
  },
  {
    id: "rename-scene-import",
    pattern: /\bimport\s+io\.github\.sceneview\.Scene\b(?!\.)/g,
    replacement: "import io.github.sceneview.SceneView",
    explanation: "`Scene` is now `SceneView`.",
  },
  {
    id: "rename-arscene-import",
    pattern: /\bimport\s+io\.github\.sceneview\.ar\.(?:ARScene|ArSceneView)\b(?!\.)/g,
    replacement: "import io.github.sceneview.ar.ARSceneView",
    explanation: "`ARScene` and `ArSceneView` are now `ARSceneView`.",
  },

  // ── Model loading ──────────────────────────────────────────────────────
  {
    id: "replace-loadModelAsync",
    pattern: /modelLoader\.loadModelAsync\s*\(\s*("[^"]+")\s*\)(?!\s*\{)/g,
    replacement: loadModelInstance,
    explanation: LOAD_MODEL_EXPLANATION,
  },
  {
    id: "replace-loadModel",
    pattern: /modelLoader\.loadModel\s*\(\s*("[^"]+")\s*\)/g,
    replacement: loadModelInstance,
    explanation: LOAD_MODEL_EXPLANATION,
  },

  // ── Removed nodes ──────────────────────────────────────────────────────
  {
    id: "replace-transformable-node",
    pattern: /\bTransformableNode\s*\([^)]*\)\s*\.apply\s*\{[^}]*setParent\([^)]*\)[^}]*\}/g,
    replacement: "/* TransformableNode removed — use `isEditable = true` on ModelNode */",
    explanation:
      "`TransformableNode` removed. `isEditable = true` on `ModelNode` gives pinch to scale and two-finger twist to rotate. For a one-finger drag, set `apply = { isEditable = true }` on its `AnchorNode`; without an anchor, put the model in a `PlaneNode` and add `apply = { isPositionEditable = true }`.",
  },
  {
    id: "replace-transformable-node-simple",
    pattern: /\bTransformableNode\b(?! removed)/g,
    replacement: "/* TransformableNode removed — use ModelNode(isEditable = true) */",
    explanation: "`TransformableNode` removed. Set `isEditable = true` on `ModelNode`.",
  },
  {
    id: "replace-placement-node",
    pattern: /\bPlacementNode\b/g,
    replacement: "/* PlacementNode removed — use AutoPlacementScene, or AnchorNode */",
    explanation:
      "`PlacementNode` removed. Use `AutoPlacementScene` with `AutoPlacementModel`. To place by tap, use `AnchorNode(anchor = anchor)`, with `anchor` created by `latestFrame?.hitTest(event)?.firstOrNull { … }?.createAnchorOrNull()` in `rememberOnGestureListener(onSingleTapConfirmed = { event, node -> if (node == null) … })`.",
  },
  {
    id: "replace-view-renderable",
    pattern: /ViewRenderable\.builder\(\)/g,
    replacement: "/* ViewRenderable removed — use ViewNode with @Composable lambda */",
    explanation:
      "`ViewRenderable` removed. Use `ViewNode(windowManager = windowManager) { /* Compose content */ }`, with `val windowManager = rememberViewNodeManager()` also passed to `SceneView(viewNodeWindowManager = windowManager)`.",
  },

  // ── Engine lifecycle ──────────────────────────────────────────────────
  {
    id: "replace-engine-create",
    pattern: /val\s+(\w+)\s*=\s*Engine\.create\(\)/g,
    replacement: "val $1 = rememberEngine()",
    explanation:
      "`Engine.create()` replaced by `rememberEngine()` which ties lifecycle to composition.",
  },
  {
    id: "remove-engine-destroy",
    pattern: /\bengine\.(?:safeD|d)estroy\(\)/g,
    replacement: "/* engine.destroy() removed — rememberEngine() cleans up */",
    explanation:
      "Manual `engine.destroy()` removed. `rememberEngine()` destroys on composition disposal.",
  },

  // ── Environment loading ────────────────────────────────────────────────
  {
    id: "replace-loadEnvironment",
    pattern: /environmentLoader\.loadEnvironment\s*\(\s*("[^"]+")\s*\)/g,
    replacement: "environmentLoader.createHDREnvironment($1)",
    explanation:
      "`loadEnvironment` is now `createHDREnvironment`: `null` when it cannot decode the file, an exception when the file is missing. In a composable: `rememberHDREnvironment(environmentLoader, path) ?: rememberEnvironment(environmentLoader)`.",
  },

  // ── Imports ────────────────────────────────────────────────────────────
  {
    id: "replace-sceneform-import",
    pattern: /\bimport\s+(com\.google\.ar\.sceneform\.[\w.*]+)/g,
    replacement: "/* removed import: $1 */",
    explanation:
      "Sceneform is gone and SceneView has no class with the same import. Most nodes need no import inside `SceneView { }`. The entry points and their `remember…` helpers are in `io.github.sceneview` or `io.github.sceneview.ar`; `validate_code` names the imports that miss.",
  },

  // ── Camera manipulator ─────────────────────────────────────────────────
  {
    id: "replace-camera-manipulator",
    pattern: /(?:\w+\.)?setCameraManipulator\(([^)]*)\)/g,
    replacement:
      "/* setCameraManipulator removed — SceneView(cameraManipulator = rememberCameraManipulator()) */",
    explanation:
      "`setCameraManipulator` is now the `cameraManipulator` parameter of `SceneView`. The default one already orbits.",
  },

  // ── Material loading ──────────────────────────────────────────────────
  {
    id: "replace-materialLoader-loadMaterial",
    pattern: /materialLoader\.loadMaterial\s*\(\s*("[^"]+")\s*\)/g,
    replacement: "materialLoader.createMaterial($1)",
    explanation:
      "`createMaterial(assetFileLocation)` reads an asset. `loadMaterial(fileLocation)` still exists as a suspend function.",
    onlyIf: (code) => !usesCoroutines(code),
  },

  // ── Scene background ──────────────────────────────────────────────────
  {
    id: "replace-setBackground",
    // Not `view.setBackground(…)`, which is Android's.
    pattern: /\b\w*[sS]cene\w*\.setBackground\s*\(\s*([^)]+)\s*\)/g,
    replacement: "/* setBackground($1) removed — use SceneView(environment = ...) */",
    explanation: "Use the `environment` parameter of `SceneView` for backgrounds and skyboxes.",
  },

  // ── Node.setRenderable → ModelNode ──────────────────────────────────
  {
    id: "replace-setRenderable",
    pattern: /(\w+)\.setRenderable\(([^)]*)\)/g,
    replacement: "/* $1.setRenderable($2) — pass the model instance to ModelNode() */",
    explanation:
      "`setRenderable()` removed. Pass the model directly: `ModelNode(modelInstance = instance)`.",
  },

  // ── onUpdate → onFrame ──────────────────────────────────────────────
  {
    id: "replace-onUpdate",
    pattern: /\.onUpdate\s*=\s*\{/g,
    replacement: ".onFrame = {",
    explanation:
      "`Node.onFrame` receives the frame time in nanoseconds, as a `Long`. To drive a motion on a whole scene, use `SceneView(onAnimationFrame = { frameTimeNanos -> … })`.",
  },

  // ── Node.setParent → composable DSL ──────────────────────────────────
  {
    id: "replace-setParent",
    pattern: /(\w+)\.setParent\((\w+)\)/g,
    replacement: "/* $1.setParent($2) — nest nodes as composables in the parent's block */",
    explanation:
      "`setParent()` removed. Declare child nodes as composables inside the parent's trailing content block.",
  },

  // ── ArFragment → ARSceneView composable ──────────────────────────────
  {
    id: "replace-arfragment",
    pattern: /\bArFragment\b/g,
    replacement: "/* ArFragment removed — use ARSceneView composable in Jetpack Compose */",
    explanation:
      "`ArFragment` (Android View-based) removed. Use `ARSceneView(...)` composable in Jetpack Compose.",
  },
];

const ON_TAP_AR_PLANE_EXPLANATION =
  "`.onTapArPlane` removed. Keep the latest `Frame` from `onSessionUpdated`, then in `ARSceneView(onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { motionEvent, node -> if (node == null) ... }))` call `latestFrame?.hitTest(motionEvent)?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }?.createAnchorOrNull()`. Never place on a raw `ACTION_UP` in `onTouchEvent`: it also fires when a drag or a pinch ends. Imports: `com.google.ar.core.Plane`, `io.github.sceneview.ar.arcore.createAnchorOrNull`, `io.github.sceneview.rememberOnGestureListener`.";

/** `LightNode(…) { intensity(…) }` → `LightNode(…, apply = { intensity(…) })`. */
function moveLightNodeBlocks(code: string, changes: MigrationChange[]): string {
  let result = code;
  // Last call first, so that the offsets of the others stay valid.
  for (const call of findCalls(blankCommentsAndStrings(code), "LightNode").reverse()) {
    if (!call.lambda) continue;
    const args = result.slice(call.open + 1, call.close);
    const block = result.slice(call.lambda.open, call.lambda.close + 1);
    if (/\bapply\s*=/.test(args) || !LIGHT_BUILDER_CALL.test(block)) continue;
    const before = result.slice(call.start, call.lambda.close + 1);
    const separator = args.trim() ? `${args.trimEnd().replace(/,$/, "")}, ` : "";
    const after = `LightNode(${separator}apply = ${block})`;
    changes.push({
      line: lineOf(result, call.start),
      before,
      after,
      rule: "fix-lightnode-trailing-lambda",
      explanation:
        "The trailing lambda of the `LightNode` composable declares child nodes. Filament builder calls go in `apply = { }`.",
    });
    result = result.slice(0, call.start) + after + result.slice(call.lambda.close + 1);
  }
  return result;
}

/** Comments out the whole `.onTapArPlane { … }` call: its block cannot be translated. */
function removeOnTapArPlane(code: string, changes: MigrationChange[]): string {
  let result = code;
  for (;;) {
    const blanked = blankCommentsAndStrings(result);
    const match = /[\w.()?]*\.(?:setO|o)nTapArPlane(?:Listener)?\s*(?:=\s*)?\{/.exec(blanked);
    if (!match) return result;
    const end = closingBracket(blanked, match.index + match[0].length - 1);
    if (end < 0) return result;
    const before = result.slice(match.index, end + 1);
    const after =
      "/* onTapArPlane removed — use ARSceneView(onSessionUpdated = { _, frame -> latestFrame = frame }, onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { motionEvent, node -> if (node == null) latestFrame?.hitTest(motionEvent)?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }?.createAnchorOrNull()?.let { anchor = it } })) */";
    changes.push({
      line: lineOf(result, match.index),
      before,
      after,
      rule: "replace-onTapArPlane",
      explanation: ON_TAP_AR_PLANE_EXPLANATION,
    });
    result = result.slice(0, match.index) + after + result.slice(end + 1);
  }
}

export function migrateCode(code: string): MigrationResult {
  const changes: MigrationChange[] = [];
  const warnings: string[] = [];
  const declared = declareChildNodes(code, changes, warnings);
  let result = removeOnTapArPlane(moveLightNodeBlocks(declared.code, changes), changes);

  for (const rule of MIGRATION_RULES) {
    if (rule.onlyIf && !rule.onlyIf(code)) continue;
    if (declared.kept.has("Scene") && rule.id.startsWith("rename-scene")) continue;
    if (declared.kept.has("ARScene") && rule.id.startsWith("rename-arscene")) continue;
    const current = result;
    // A title or a comment that says "Scene (2026)" is not a call.
    const blanked = blankCommentsAndStrings(current);
    const single = new RegExp(rule.pattern.source, rule.pattern.flags);
    result = current.replace(single, (...args) => {
      // …groups, offset, string: there is no named group in the rules.
      const offset = args[args.length - 2] as number;
      const groups = args.slice(0, -2) as string[];
      if (blanked[offset] !== current[offset]) return groups[0];
      const after =
        typeof rule.replacement === "string"
          ? rule.replacement.replace(/\$(\d)/g, (_, index) => groups[Number(index)] ?? "")
          : rule.replacement(groups[0], ...groups.slice(1), String(offset), current);
      changes.push({
        line: lineOf(current, offset),
        before: groups[0].trim(),
        after: after.trim(),
        rule: rule.id,
        explanation: rule.explanation,
      });
      return after;
    });
  }

  // Add warnings for things that need manual attention
  const readError = caughtModelReadError(code);
  if (readError) {
    warnings.push(
      `Since 4.84, a failed read skips \`catch (${readError})\`. Check \`loadModel\` and \`loadModelInstance\` for \`null\`, or \`loadInstancedModel\` for an empty list.`
    );
  }
  if (code.includes("ModelRenderable.builder")) {
    warnings.push(
      "`ModelRenderable.builder()` has no direct equivalent. Use a GLB/glTF asset with `rememberModelInstance(modelLoader, path)` instead."
    );
  }
  if (/(?<![\w.])LightNode\s*\(\s*engine\s*=/.test(code)) {
    warnings.push(
      "Inside `SceneView { }`, the `LightNode` composable takes no `engine`: remove that argument. Only the `io.github.sceneview.node.LightNode` class has it."
    );
  }
  // These two still compile, so the code keeps them.
  if (/\.addChildNode\(/.test(code)) {
    warnings.push(
      "`parent.addChildNode(child)` still works between nodes that you create and attach yourself. In the declared form, nest the child instead: `AnchorNode(anchor = anchor) { ModelNode(modelInstance = instance) }`."
    );
  }
  if (usesAr(code) && /\.worldPosition\s*=(?!=)/.test(code)) {
    warnings.push(
      "A `worldPosition` set by hand drifts in AR. Use `AnchorNode(anchor = anchor)` instead, with `anchor` from `createAnchorOrNull()` on an in-polygon ARCore plane hit (`latestFrame?.hitTest(event)`)."
    );
  }
  if (/node\w*\.destroy\(\)/i.test(code)) {
    warnings.push(
      "Remove manual `node.destroy()` calls for nodes declared in `SceneView { }` — Compose manages their lifecycle."
    );
  }
  if (
    code.includes("Dispatchers.IO") &&
    (code.includes("modelLoader") || code.includes("materialLoader"))
  ) {
    warnings.push(
      "**CRITICAL**: the `create*` functions of `modelLoader` and `materialLoader` on `Dispatchers.IO` cause a SIGABRT: call them on the main thread. The suspend function `modelLoader.loadModelInstance(path)` switches threads by itself."
    );
  }

  return {
    originalCode: code,
    migratedCode: result,
    changes,
    warnings,
  };
}

export function formatMigrationResult(result: MigrationResult): string {
  if (result.changes.length === 0 && result.warnings.length === 0) {
    return "No 2.x or 3.x patterns detected. This is a pattern check, not a compiler: run `validate_code` to check the names against the current API, and see `get_migration_guide` for what it does not cover.";
  }

  const parts: string[] = [
    `## Migration Result\n`,
    `**${result.changes.length} change(s) applied**, ${result.warnings.length} warning(s).\n`,
  ];

  if (result.changes.length > 0) {
    parts.push(`### Changes Applied\n`);
    for (let i = 0; i < result.changes.length; i++) {
      const c = result.changes[i];
      parts.push(
        `**${i + 1}. \`${c.rule}\`** (line ${c.line})`,
        `- Before: \`${c.before}\``,
        `- After: \`${c.after}\``,
        `- ${c.explanation}`,
        ``
      );
    }
  }

  if (result.warnings.length > 0) {
    parts.push(`### Manual Attention Required\n`);
    result.warnings.forEach((w, i) => {
      parts.push(`${i + 1}. ${w}`);
    });
    parts.push("");
  }

  parts.push(`### Migrated Code\n`);
  parts.push("```kotlin");
  parts.push(result.migratedCode);
  parts.push("```");

  parts.push(`\n### Migration Checklist\n`);
  parts.push("- [ ] Review every `/* … removed */` comment and refactor manually");
  parts.push("- [ ] Add `val engine = rememberEngine()` if not present");
  parts.push("- [ ] Add `val modelLoader = rememberModelLoader(engine)` if loading models");
  parts.push("- [ ] Null-check every `rememberModelInstance` result");
  parts.push("- [ ] Test compilation and runtime");

  return parts.join("\n");
}
