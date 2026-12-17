import { performance } from "node:perf_hooks";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { runWitness } from "./kotlin-witness.js";
import type { ToolResult } from "./tools/types.js";
import { sceneViewSymbols, validateCode } from "./validator.js";

interface Diagnostic {
  file: string;
  line: number;
  column: number;
  severity: "error" | "warning";
  message: string;
}

// Gradle prints file URIs or native paths, and older compilers put the
// coordinates in parentheses. Snippet.kt is written verbatim, with no prologue.
export function parseDiagnostics(output: string): Diagnostic[] {
  const diagnostics: Diagnostic[] = [];
  for (const line of output.split(/\r?\n/)) {
    const match = line
      .trim()
      .match(
        /^(?:([ew]):\s*)?(?:.*[/\\])?Snippet\.kt:\s*(?:\((\d+),\s*(\d+)\)|(\d+):(\d+)):?\s*(?:(error|warning):\s*)?(.+)$/
      );
    if (!match) continue;
    const [, prefix, oldLine, oldColumn, row, column, severity, message] = match;
    diagnostics.push({
      file: "Snippet.kt",
      line: Number(row ?? oldLine),
      column: Number(column ?? oldColumn),
      severity: prefix === "w" || severity === "warning" ? "warning" : "error",
      message,
    });
  }
  return diagnostics;
}

export async function compileKotlinSnippet(args?: Record<string, unknown>): Promise<ToolResult> {
  const start = performance.now();
  const {
    code,
    artifact = "sceneview",
    version = LATEST_SCENEVIEW_RELEASE,
    timeoutMs = 90_000,
  } = args ?? {};
  if (
    typeof code !== "string" ||
    !code.trim() ||
    code.length > 64_000 ||
    (artifact !== "sceneview" && artifact !== "arsceneview") ||
    typeof version !== "string" ||
    !/^4\.\d+\.\d+(?:-[a-zA-Z0-9][a-zA-Z0-9.-]*)?$/.test(version) ||
    typeof timeoutMs !== "number" ||
    !Number.isInteger(timeoutMs) ||
    timeoutMs < 1 ||
    timeoutMs > 300_000
  ) {
    return {
      isError: true,
      content: [
        {
          type: "text",
          text: "Provide a Kotlin file in code (1–64000 characters), artifact sceneview or arsceneview, an exact 4.x.y version and timeoutMs between 1 and 300000. Only code is required.",
        },
      ],
    };
  }
  const symbols = sceneViewSymbols(code);
  const result = await runWitness(code, artifact, version, start + timeoutMs);
  const diagnostics = result.status === "completed" ? parseDiagnostics(result.output) : [];
  const hasErrors = diagnostics.some((entry) => entry.severity === "error");
  const duration = () => Math.round(performance.now() - start);
  const base = { artifact, version, symbols, diagnostics };
  const lines = diagnostics.map(
    (d) => `${d.file}:${d.line}:${d.column} ${d.severity}: ${d.message}`
  );
  const summary = (status: string, durationMs: number) => [
    `${artifact} ${version} · ${status} (${durationMs} ms)`,
    `SceneView symbols: ${symbols.join(", ") || "none detected"}`,
    ...lines,
  ];

  if (result.status !== "completed" || (!result.success && !hasErrors)) {
    const status = result.status === "timeout" ? "timeout" : "unavailable";
    const reason =
      result.status === "completed"
        ? "Gradle failed without Kotlin source errors. Check the artifact version, Android toolchain and network access to Gradle, Google and Maven Central."
        : result.reason;
    const staticFindings = validateCode(code);
    const durationMs = duration();
    const text = [
      ...summary(status, durationMs),
      `Kotlin compilation not available here. ${reason}`,
      "Static checks only.",
      ...staticFindings.map(
        (f) => `${f.severity} ${f.rule}${f.line ? ` (line ${f.line})` : ""}: ${f.message}`
      ),
    ].join("\n");
    return {
      content: [{ type: "text", text }],
      structuredContent: { ...base, status, reason, staticFindings, durationMs },
    };
  }
  const status = hasErrors ? "fail" : "pass";
  const durationMs = duration();
  const text = [
    ...summary(status, durationMs),
    hasErrors
      ? "Correct once and compare symbols to preserve the requested feature."
      : "Check the requested behavior and compare symbols before handing over.",
  ].join("\n");
  return {
    content: [{ type: "text", text }],
    structuredContent: { ...base, status, durationMs },
  };
}
