// Checks that the validators of the vertical packages share. Each package links to this file from
// its own `src/`: see `../README.md`. The published packages answer with these messages.

export interface ValidationIssue {
  severity: "error" | "warning" | "info";
  message: string;
  line?: number;
}

/**
 * Detect usage of pre-v3.6 deprecated composable names and pre-3.0 Sceneform imports.
 *
 * `Scene { }` and `ARScene { }` still compile, as deprecated aliases.
 *
 * Returns an array of `error`-severity issues to merge into the caller's list.
 */
export function checkDeprecatedApi(code: string): ValidationIssue[] {
  const issues: ValidationIssue[] = [];

  const deprecated: [RegExp, string][] = [
    [/(?<![\w.])Scene\s*\(/, "`Scene { }` is deprecated since v3.6. Use `SceneView { }`."],
    [/(?<![\w.])ARScene\s*\(/, "`ARScene { }` is deprecated since v3.6. Use `ARSceneView { }`."],
    [/ArSceneView\s*\(/, "`ArSceneView()` is Sceneform 1.x. Use `ARSceneView { }` from io.github.sceneview."],
    [/loadModelAsync/, "`loadModelAsync` is Sceneform. Use `rememberModelInstance` in composables."],
    [/Engine\.create/, "`Engine.create` is imperative. Use `rememberEngine()` in composables."],
    [/import\s+.*sceneform/, "Sceneform imports are obsolete. SceneView 3.x does not use Sceneform."],
  ];

  for (const [pattern, msg] of deprecated) {
    if (pattern.test(code)) {
      issues.push({ severity: "error", message: msg });
    }
  }

  return issues;
}

/**
 * Detect usage of `SceneView { }` or `ARSceneView { }` without the corresponding
 * `import io.github.sceneview.SceneView` / `io.github.sceneview.ar.ARSceneView` import.
 *
 * Returns an array of `warning`-severity issues to merge into the caller's list.
 */
export function checkMissingSceneViewImports(code: string): ValidationIssue[] {
  const issues: ValidationIssue[] = [];

  // Detect usage of the `SceneView { }` composable without a corresponding import.
  if (
    /(?<![\w.])SceneView\s*[\(\{]/.test(code) &&
    !/import\s+io\.github\.sceneview\.SceneView\b/.test(code)
  ) {
    issues.push({
      severity: "warning",
      message: "Missing SceneView import. Add: import io.github.sceneview.SceneView",
    });
  }

  // Detect usage of the `ARSceneView { }` composable without a corresponding import.
  if (
    /(?<![\w.])ARSceneView\s*[\(\{]/.test(code) &&
    !/import\s+io\.github\.sceneview\.ar\.ARSceneView\b/.test(code)
  ) {
    issues.push({
      severity: "warning",
      message: "Missing ARSceneView import. Add: import io.github.sceneview.ar.ARSceneView",
    });
  }

  return issues;
}
