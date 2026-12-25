import {
  checkDeprecatedApi,
  checkMissingSceneViewImports,
  type ValidationIssue,
} from "./deprecated-api-check.js";

export interface ValidationResult {
  valid: boolean;
  issues: ValidationIssue[];
  issueCount: { errors: number; warnings: number; info: number };
}

/**
 * Validates a Kotlin SceneView snippet for common gaming-app mistakes.
 * Checks: threading, null-safety, SceneView API misuse, gaming-specific patterns.
 */
export function validateGameCode(code: string): ValidationResult {
  const issues: ValidationIssue[] = [];
  const lines = code.split("\n");

  // ── Threading checks ─────────────────────────────────────────────────────
  if (/Dispatchers\.(IO|Default)/.test(code) && /modelLoader|materialLoader/.test(code)) {
    issues.push({
      severity: "error",
      message:
        "Filament JNI calls (modelLoader, materialLoader) must run on the main thread. Use `rememberModelInstance` in composables or `loadModelInstanceAsync` for imperative code.",
    });
  }

  if (/GlobalScope\.launch/.test(code)) {
    issues.push({
      severity: "warning",
      message:
        "Avoid GlobalScope in Android. Use viewModelScope, lifecycleScope, or rememberCoroutineScope().",
    });
  }

  // ── Null-safety checks ───────────────────────────────────────────────────
  if (/rememberModelInstance/.test(code) && !/\?\.|!!|null|let\s*\{/.test(code)) {
    issues.push({
      severity: "warning",
      message:
        "rememberModelInstance returns null while loading. Handle the null case (e.g., show a loading indicator).",
    });
  }

  // ── LightNode trailing-lambda bug ────────────────────────────────────────
  for (let i = 0; i < lines.length; i++) {
    if (/LightNode\s*\(/.test(lines[i]) && /\)\s*\{/.test(lines[i])) {
      issues.push({
        severity: "error",
        message: `Line ${i + 1}: LightNode's \`apply\` is a named parameter (apply = { ... }), not a trailing lambda. Use: LightNode(type = LightManager.Type.DIRECTIONAL, apply = { intensity(...) })`,
        line: i + 1,
      });
    }
  }

  issues.push(...checkDeprecatedApi(code));

  // ── Gaming-specific checks ───────────────────────────────────────────────
  if (/onFrame/.test(code) && /Thread\.sleep|delay\(/.test(code)) {
    issues.push({
      severity: "error",
      message:
        "Never use Thread.sleep or delay inside onFrame. onFrame runs on the render thread — blocking it freezes the game. Use elapsed time for timing.",
    });
  }

  if (/physics|collision|velocity/i.test(code) && /onFrame/.test(code) && !/dt|deltaTime|fixedTimestep|frameTime/i.test(code)) {
    issues.push({
      severity: "warning",
      message:
        "Physics simulation in onFrame should use a fixed timestep (dt) for deterministic results. Variable frame time causes inconsistent physics.",
    });
  }

  if (/for\s*\(.*in\s+.*particles/i.test(code) && !/\.take\(|\.filter|count\s*[<>]/i.test(code)) {
    issues.push({
      severity: "info",
      message:
        "Rendering many particles as individual SphereNode instances is expensive. For 500+ particles, consider Filament's particle system or instanced rendering.",
    });
  }

  if (/animator/i.test(code) && !/animationCount/i.test(code)) {
    issues.push({
      severity: "info",
      message:
        "Check animator.animationCount before accessing animations. Some models may have zero animations.",
    });
  }

  if (/Random\(\)/.test(code) && !/seed|Random\(\d/.test(code)) {
    issues.push({
      severity: "info",
      message:
        "Consider seeding Random for reproducible level generation. Use Random(seed) for deterministic procedural content.",
    });
  }

  issues.push(...checkMissingSceneViewImports(code));

  const errors = issues.filter((i) => i.severity === "error").length;
  const warnings = issues.filter((i) => i.severity === "warning").length;
  const info = issues.filter((i) => i.severity === "info").length;

  return {
    valid: errors === 0,
    issues,
    issueCount: { errors, warnings, info },
  };
}

export function formatValidationReport(result: ValidationResult): string {
  const { issues, issueCount } = result;

  if (issues.length === 0) {
    return "All checks passed. No issues found.";
  }

  const icon = (s: string) => (s === "error" ? "ERROR" : s === "warning" ? "WARN" : "INFO");
  const lines = issues.map((i) => `[${icon(i.severity)}] ${i.message}`);

  return [
    `## Validation Report`,
    ``,
    `**${issueCount.errors} errors, ${issueCount.warnings} warnings, ${issueCount.info} info**`,
    ``,
    ...lines,
    ``,
    result.valid ? "Code is valid (warnings/info are advisory)." : "Code has errors that must be fixed.",
  ].join("\n");
}
